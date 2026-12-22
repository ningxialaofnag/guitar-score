#!/usr/bin/env python3
"""Read-only v71 audit: K-A same-snapshot handoff guard, its tests, and untouched boundaries."""
from __future__ import annotations

import glob
import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SOURCE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5SnapshotBinding.kt"
TEST = "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/assemble/S5SnapshotBindingTest.kt"
RECOGNITION_XML = ROOT / "core/recognition/build/test-results/jvmTest"
CLI_XML = ROOT / "tools/recognition-cli/build/test-results/test"

EXPECTED_NEW = {
    SOURCE: "58538a02ee9da786151ab5175a0ccfca434072cee2ecc9bf615a4ca99901b548",
    TEST: "94c6fdd13d0bb53498476f4b617873ad360b8e90940ad693ff3a6db8a3a7d33c",
}

EXPECTED_UNCHANGED = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateComposition.kt": "e88e54511f1ebd7b9caefb7ebbd586569a002ad93ad980e51bbbbb8739e527a4",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapter.kt": "107256f04ba73c1192941b3508389172d7832561b407022d4ad4a8a866171fde",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamSupplements.kt": "37d40b0361976c05f18a33541906f81e28173ea8d901b6be03afd44ac7ab79c4",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreContext.kt": "9670347fa3e9734fda321ccdc63fe182c8dea715c27faf6652ba9ccfcdc2289b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreAssembly.kt": "a30d9fce31e8ae472b8a8888e4c4302f998525d1941b445f4339891186f85a8e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt": "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    "contracts/idl/Model.kt": "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
    "contracts/schema/score.schema.json": "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
}

EXPECTED_PAGE_FIELDS = [
    "pageIndex", "pageId", "sourceHash", "preprocessVersion",
    "manifestSha256", "resultSha256", "evidenceSha256",
]
EXPECTED_CODES = [
    "snapshot_binding_missing", "snapshot_id_missing", "snapshot_page_count_mismatch",
    "snapshot_page_hash_invalid", "snapshot_page_hash_mismatch", "snapshot_page_identity_mismatch",
    "snapshot_page_identity_missing", "snapshot_page_internal_mismatch",
    "snapshot_page_order_or_duplicate", "snapshot_page_source_mismatch",
    "snapshot_page_unhashable", "snapshot_pages_required", "snapshot_score_id_mismatch",
    "snapshot_score_id_missing", "snapshot_score_missing", "snapshot_score_revision_invalid",
    "snapshot_score_revision_mismatch", "snapshot_verified_pages_missing",
    "snapshot_verified_pages_required",
]


def text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def digest(rel: str) -> str:
    return hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v71 audit failed: " + message)


def constructor_fields(source: str, name: str) -> list[str]:
    start = source.index("data class " + name + "(")
    match = re.search(r"^\s*\)", source[start:], re.MULTILINE)
    require(match is not None, f"unterminated constructor: {name}")
    return re.findall(r"^\s*val\s+(\w+)\s*:", source[start:start + match.start()], re.MULTILINE)


def suite_counts(pattern: str) -> dict[str, int]:
    paths = glob.glob(pattern)
    require(bool(paths), f"missing test XML: {pattern}")
    total = dict(suites=0, tests=0, failures=0, errors=0, skipped=0)
    for path in paths:
        root = ET.parse(path).getroot()
        total["suites"] += 1
        for key in ("tests", "failures", "errors", "skipped"):
            total[key] += int(root.attrib.get(key, 0))
    return total


def main() -> None:
    source = text(SOURCE)
    test = text(TEST)
    for rel, expected in {**EXPECTED_NEW, **EXPECTED_UNCHANGED}.items():
        require(digest(rel) == expected, f"SHA-256 changed: {rel}")

    page_fields = constructor_fields(source, "S5SnapshotPageBinding")
    binding_fields = constructor_fields(source, "S5SnapshotBinding")
    admitted_fields = constructor_fields(source, "Admitted")
    bound_fields = constructor_fields(source, "S5SnapshotBoundCandidateResult")
    require(page_fields == EXPECTED_PAGE_FIELDS, f"page binding fields: {page_fields}")
    require(binding_fields == ["snapshotId", "scoreId", "scoreRevision", "pages"], f"binding fields: {binding_fields}")
    require(admitted_fields == ["snapshotId", "scoreId", "scoreRevision", "verifiedPages"], f"admitted fields: {admitted_fields}")
    require(bound_fields == ["binding", "candidate"], f"bound result fields: {bound_fields}")

    codes = sorted(set(re.findall(r'"(snapshot_[a-z_]+)"', source)))
    require(codes == EXPECTED_CODES, f"rejection codes changed: {codes}")
    imports = re.findall(r"^import\s+([\w.]+)", source, re.MULTILINE)
    require(imports == [
        "com.guitarscore.contract.Score",
        "com.guitarscore.core.recognition.page.PageBundleVerificationResult",
        "com.guitarscore.core.recognition.page.PageCanonical",
        "com.guitarscore.core.recognition.page.RecognitionPageEvidenceJson",
        "com.guitarscore.core.recognition.page.RecognitionPageResultJson",
    ], f"new source imports changed: {imports}")

    entry = source[source.index("object S5SnapshotBoundCandidateEntry"):]
    guard_pos = entry.index("val binding = S5SnapshotBindingGuard.check")
    requires_v69 = entry.index("if (binding !is S5SnapshotBindingResult.Admitted)")
    null_then_return = entry.index("S5SnapshotBoundCandidateResult(binding, candidate = null)")
    v69_pos = entry.index("val candidate = S5ProductCandidateEntry.assemble(")
    require(guard_pos < requires_v69 < null_then_return < v69_pos, "guard must stop before v69 call")
    score_getter = source[source.index("    val score: Score?"):source.index("    val rejections: List<ScoreAssemblyRejection>")]
    require("if (admitted) candidate?.score else null" in score_getter, "score must be gated by admitted")
    guard = source[source.index("object S5SnapshotBindingGuard"):source.index("data class S5SnapshotBoundCandidateResult")]
    require("manifest.source.fileHash != result.sourceHash" in guard, "manifest/result source recheck missing")
    require("manifest.pageIndex != result.pageIndex" in guard, "manifest/result identity recheck missing")
    require("evidence.resultJsonSha256 != resultSha" in guard, "evidence/result hash link recheck missing")
    require('Triple("resultSha256", expected.resultSha256, resultSha)' in guard, "declared result hash compare missing")
    require("RecognitionPageEvidenceJson.sha256(evidence)" in guard, "evidence hash is not recomputed")
    require("RecognitionPageResultJson.sha256(result)" in guard, "result hash is not recomputed")
    require("verifiedPages.size != snapshot.pages.size" in guard, "page count compare missing")
    require('"snapshot_page_order_or_duplicate"' in guard and "page.pageIndex != index" in guard, "declared page order compare missing")
    v69 = text("core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateComposition.kt")
    require("snapshot" not in v69 and "S5Snapshot" not in v69, "v69 source unexpectedly references the new guard")
    require("fun assemble(\n        score: Score?,\n        contextEvidence: S5ProductContextEvidence,\n        verifiedPages: List<PageBundleVerificationResult.Verified>?,\n        supplements: S5UpstreamSupplements?,\n    ): S5ProductCandidateResult" in v69, "v69 entry signature changed")

    callers: dict[str, list[str]] = {}
    markers = ("S5SnapshotBindingGuard", "S5SnapshotBoundCandidateEntry", "S5SnapshotBinding")
    for base in ("ios/app/src", "tools/recognition-cli/src", "android"):
        directory = ROOT / base
        if not directory.exists():
            continue
        hits = []
        for path in sorted(directory.rglob("*.kt")):
            body = path.read_text(encoding="utf-8")
            if any(marker in body for marker in markers):
                hits.append(str(path.relative_to(ROOT)))
        callers[base] = hits
        require(not hits, f"unexpected product/CLI caller in {base}: {hits}")

    recognition = suite_counts(str(RECOGNITION_XML / "TEST-*.xml"))
    cli = suite_counts(str(CLI_XML / "TEST-*.xml"))
    require(recognition == {"suites": 26, "tests": 327, "failures": 0, "errors": 0, "skipped": 0}, f"recognition totals: {recognition}")
    require(cli == {"suites": 7, "tests": 26, "failures": 0, "errors": 0, "skipped": 0}, f"CLI totals: {cli}")
    new_suite = ET.parse(RECOGNITION_XML / "TEST-com.guitarscore.core.recognition.assemble.S5SnapshotBindingTest.xml").getroot()
    new_counts = {key: int(new_suite.attrib.get(key, 0)) for key in ("tests", "failures", "errors", "skipped")}
    require(new_counts == {"tests": 16, "failures": 0, "errors": 0, "skipped": 0}, f"new suite counts: {new_counts}")
    require(len(re.findall(r"^    @Test$", test, re.MULTILINE)) == 16, "new test method count changed")

    report = {
        "audit": "v71-k-a-snapshot-binding",
        "date": "2026-12-22",
        "status": "pure_kmp_guard_and_wrapper_implemented_not_product_wired",
        "new_files": {rel: {"sha256": digest(rel), "lines": len(text(rel).splitlines())} for rel in EXPECTED_NEW},
        "unchanged_files": {rel: digest(rel) for rel in EXPECTED_UNCHANGED},
        "api_fields": {
            "S5SnapshotPageBinding": page_fields,
            "S5SnapshotBinding": binding_fields,
            "S5SnapshotBindingResult.Admitted": admitted_fields,
            "S5SnapshotBoundCandidateResult": bound_fields,
        },
        "rejection_codes": codes,
        "invariants": {
            "guard_before_v69": True,
            "candidate_null_when_binding_rejected": True,
            "score_only_when_admitted": True,
            "v69_entry_and_signature_unchanged": True,
            "new_source_imports_are_common_main_only": True,
            "manifest_result_evidence_identity_rechecked": True,
            "manifest_result_evidence_hashes_recomputed_or_declared": True,
            "no_product_or_cli_callers": True,
            "manifest_raw_bytes_not_reconstructed": True,
            "snapshot_id_is_not_authenticated": True,
        },
        "tests": {
            "recognition": recognition,
            "recognition_delta_vs_v70": {"suites": 1, "tests": 16},
            "new_class": {"name": "S5SnapshotBindingTest", **new_counts},
            "cli": cli,
        },
        "caller_hits": callers,
        "boundary": "synthetic fixtures only; no product wiring, model call, persisted snapshot, acceptance or accuracy claim",
    }
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))


if __name__ == "__main__":
    main()
