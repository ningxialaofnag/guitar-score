#!/usr/bin/env python3
"""Read-only v69 audit: composed gate shape, JUnit counts, hashes and host call sites."""
from __future__ import annotations

import hashlib
import json
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SOURCE = ROOT / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateComposition.kt"
RECOGNITION_XML = ROOT / "core/recognition/build/test-results/jvmTest"
CLI_XML = ROOT / "tools/recognition-cli/build/test-results/test"

EXPECTED_SUITE = "S5ProductCandidateCompositionTest"
EXPECTED_TESTS = 10
EXPECTED_RECOGNITION = (25, 311)
EXPECTED_CLI = (7, 26)

EXPECTED_HASHES = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateComposition.kt": "e88e54511f1ebd7b9caefb7ebbd586569a002ad93ad980e51bbbbb8739e527a4",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateCompositionTest.kt": "f1c249d1a51c74e6cb0443322bc5c7f932f0b7438fd0e27576cc1db9c559276b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapter.kt": "107256f04ba73c1192941b3508389172d7832561b407022d4ad4a8a866171fde",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamSupplements.kt": "37d40b0361976c05f18a33541906f81e28173ea8d901b6be03afd44ac7ab79c4",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamProjection.kt": "1867c8b72de5c2fd122b6e2123cf6ac4d675c0f33481033055ff1ac4614c40f9",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreContext.kt": "9670347fa3e9734fda321ccdc63fe182c8dea715c27faf6652ba9ccfcdc2289b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreAssembly.kt": "a30d9fce31e8ae472b8a8888e4c4302f998525d1941b445f4339891186f85a8e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5PageSemantics.kt": "1a3b41b2bd11a5d02f907faef041878fb7d0e90769f9cf84946b1a213cb4d7ab",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5RelationSemantics.kt": "99127670f41057a94fe38dc76995e5349c58d8aac9c3e2a6dab90ba02f398295",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScopeSemantics.kt": "3d7f379c9917283d5f669c01185a9f71553d1058acadecb8887bbd94f52ede1e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5EventProperties.kt": "a864b8619d88c34ac9f1585e92b1953e6a785a54e24d7b21c34d047c92608258",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreJson.kt": "cfe32d0760b1f66be1e1e344a1b34b12dbb246f1fd9870e313e2d4bfe290751f",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/FailClosedScoreAssembler.kt": "e4261a35972fd59720b9439f2e84eacd6ab4299a6a8814c6322a8b20e220078a",
    "contracts/idl/Model.kt": "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
    "contracts/schema/score.schema.json": "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
    "contracts/schema/event.schema.json": "667b41a6feca91f3c0be0c12e4a231bd1b2e13f4a272a8137635b63062ab985d",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookMerger.kt": "35c83c8b9e06f36a516a5f93dcaaca93d981511ea27344577d341285bb352548",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookPersistence.kt": "7898ab94f7835302ab14bfbe1fb25b62544144c2f0bd007406666b69268af7f8",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/UserLibrary.kt": "d5272ca039194b2132cda0586bda397f25faa7bb7f6934b410043f8e71b3bd3e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt": "a530458053f56dd86ac5e7bacc16a911a8290f2366c51b2b0d4b3c5eda87c60f",
    "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlParser.kt": "858713a78bb431c6c5fb591291b3362c866e8a18081f062021a60cb2ba577c17",
    "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlExporter.kt": "661e8da49730ae4e6e01bcf0a232a4094376fb8567e3372435a878243863c486",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt": "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt": "88812c6d7f61bf853fbb6997cb9cc4b154a4076f34703dabf4db69a1111754ad",
}

# Read-only anchors for the product call-site inventory in the v69 report. The audit only checks
# that these existing code points are still present; it does not call or change product code.
HOST_ANCHORS = {
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt": [
        "suspend fun recognizePickedFile",
        "val score: Score get() = proof.page.score",
    ],
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt": [
        "fun toProofreadingPage(",
        "provenance = SourceProvenance.OMR",
        "return RecognitionProofreadingPage(page = result)",
    ],
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt": [
        "suspend fun runQueueJob",
        "val model = recognizePickedFile",
        "library.writeRecognitionPage(originalId, job.pageIndex, model.score)",
        "finalizeBookIfComplete(originalId)",
    ],
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/UserLibrary.kt": [
        "fun writeRecognitionPage",
        "MusicXmlWriter.write(score.copy",
        "fun readRecognitionPage",
        "return runCatching { parse(bytes) }.getOrNull()",
    ],
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookPersistence.kt": [
        "library.readRecognitionPage(originalId, page)",
        "OmrBookMerger.merge(",
        "library.importScore(MusicXmlWriter.write(published)",
    ],
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookMerger.kt": [
        "fun merge(originalId",
    ],
}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v69 audit failed: " + message)


def totals(directory: Path) -> tuple[int, int, int, int, int]:
    files = sorted(directory.glob("TEST-*.xml"))
    require(bool(files), f"no JUnit XML in {directory}")
    tests = failures = errors = skipped = 0
    for file in files:
        root = ET.parse(file).getroot()
        tests += int(root.attrib["tests"])
        failures += int(root.attrib["failures"])
        errors += int(root.attrib["errors"])
        skipped += int(root.attrib["skipped"])
    return len(files), tests, failures, errors, skipped


def main() -> None:
    source = SOURCE.read_text(encoding="utf-8")
    require("import java." not in source and "import kotlinx." not in source, "composition must stay pure KMP")
    require("import com.guitarscore.contract.Score" in source, "composition must consume the frozen Score")
    require("import com.guitarscore.app" not in source, "composition must not depend on product code")
    require("S5ProductContextAdapter.adapt(score, contextEvidence)" in source, "v68 adapter is not called")
    require("S5UpstreamCandidateEntry.assemble(context, verifiedPages, supplements)" in source, "v67 entry is not called")
    require(source.count("S5UpstreamCandidateEntry.assemble") == 1, "upstream must have one guarded call site")
    guard = source.index("if (!adaptation.admitted || context == null)")
    upstream = source.index("S5UpstreamCandidateEntry.assemble")
    require(guard < upstream, "adapter rejection guard must precede upstream call")
    require("S5CandidateScoreAssembler" not in source, "composition must use the v67 entry, not resynthesize")
    require("if (admitted) candidate.score else null" in source, "exposed score must be guarded by admitted")
    require("upstream.gaps.isEmpty()" in source and "candidate.score != null" in source, "admitted must require all layers")

    for rel in (
        "ios/app/src",
        "tools/recognition-cli/src",
    ):
        for file in (ROOT / rel).rglob("*"):
            if file.is_file() and file.suffix in {".kt", ".kts", ".java"}:
                require(
                    "S5ProductCandidateEntry" not in file.read_text(encoding="utf-8", errors="ignore"),
                    f"composition unexpectedly referenced by product/CLI path: {file}",
                )

    suite = RECOGNITION_XML / f"TEST-com.guitarscore.core.recognition.assemble.{EXPECTED_SUITE}.xml"
    require(suite.exists(), "run :core:recognition:jvmTest first")
    root = ET.parse(suite).getroot()
    require(int(root.attrib["tests"]) == EXPECTED_TESTS, "composition tests count is not 10")
    require(int(root.attrib["failures"]) == 0 and int(root.attrib["errors"]) == 0, "composition tests failed")
    require(int(root.attrib["skipped"]) == 0, "composition tests skipped")
    names = sorted(case.attrib["name"] for case in root.findall("testcase"))

    rec = totals(RECOGNITION_XML)
    cli = totals(CLI_XML)
    require(rec[:2] == EXPECTED_RECOGNITION and rec[2:] == (0, 0, 0), "recognition totals differ")
    require(cli[:2] == EXPECTED_CLI and cli[2:] == (0, 0, 0), "CLI totals differ")

    hashes = {rel: sha(ROOT / rel) for rel in EXPECTED_HASHES}
    require(hashes == EXPECTED_HASHES, "a composed layer, frozen contract or audited product source changed")

    anchors: dict[str, list[dict[str, object]]] = {}
    for rel, needles in HOST_ANCHORS.items():
        lines = (ROOT / rel).read_text(encoding="utf-8").splitlines()
        anchors[rel] = []
        for needle in needles:
            hits = [i + 1 for i, line in enumerate(lines) if needle in line]
            require(bool(hits), f"host anchor missing: {rel}: {needle}")
            anchors[rel].append({"needle": needle, "lines": hits[:6]})

    report = {
        "audit_id": "v21.203.s5.product-candidate-composition/69",
        "date": "2026-12-22",
        "composition": {
            "file": "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductCandidateComposition.kt",
            "pure_kmp": True,
            "consumes_frozen_score": True,
            "calls_unchanged_v68_adapter": True,
            "calls_unchanged_v67_upstream_entry": True,
            "adapter_rejection_guard_precedes_upstream_call": True,
            "admitted_requires_adapter_upstream_and_candidate": True,
            "exposed_score_is_null_unless_admitted": True,
            "product_or_cli_caller_count": 0,
            "old_fail_closed_source_unchanged": True,
        },
        "tests": {
            "composition_suite": EXPECTED_SUITE,
            "composition_tests": EXPECTED_TESTS,
            "composition_test_names": names,
            "recognition_suites": rec[0],
            "recognition_tests": rec[1],
            "recognition_failures": rec[2],
            "recognition_errors": rec[3],
            "recognition_skipped": rec[4],
            "cli_suites": cli[0],
            "cli_tests": cli[1],
            "cli_failures": cli[2],
            "cli_errors": cli[3],
            "cli_skipped": cli[4],
        },
        "host_call_site_anchors": anchors,
        "unchanged_source_sha256": hashes,
        "acceptance_scope": "internal explicit-fixture composition only; no product call, model output, real scan, accuracy, speed or K1-K6",
    }
    print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
