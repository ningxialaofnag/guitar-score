#!/usr/bin/env python3
"""Read-only v67 audit: JUnit counts, unchanged S5/contracts hashes and host-gap inventory."""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SOURCE = ROOT / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamSupplements.kt"
RECOGNITION_XML = ROOT / "core/recognition/build/test-results/jvmTest"
CLI_XML = ROOT / "tools/recognition-cli/build/test-results/test"

EXPECTED_GAP_CODES = [
    "missing_projection", "missing_projection_pages", "missing_host_supplements",
    "host_event_accidental_display_conflict", "missing_host_accidental_display",
    "unproven_host_accidental_display", "duplicate_projected_measure",
    "missing_host_measure_duration", "host_measure_duration_conflict",
    "missing_host_measure_voices", "host_measure_voices_conflict",
    "unknown_measure_supplement", "invalid_event_id", "host_event_voice_conflict",
    "missing_host_event_voice", "host_event_property_conflict",
    "missing_host_event_property_field", "unproven_host_event_property_field",
    "unproven_host_empty_list", "host_event_property_ref_mismatch",
    "host_event_fingering_source_conflict", "host_event_group_conflict", "host_event_voice_not_in_measure",
    "unknown_event_supplement", "missing_host_tie_evidence", "missing_host_slur_evidence",
    "missing_host_unresolved_evidence", "unproven_empty_host_unresolved",
]

EXPECTED_HASHES = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamProjection.kt": "1867c8b72de5c2fd122b6e2123cf6ac4d675c0f33481033055ff1ac4614c40f9",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreAssembly.kt": "a30d9fce31e8ae472b8a8888e4c4302f998525d1941b445f4339891186f85a8e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreContext.kt": "9670347fa3e9734fda321ccdc63fe182c8dea715c27faf6652ba9ccfcdc2289b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5PageSemantics.kt": "1a3b41b2bd11a5d02f907faef041878fb7d0e90769f9cf84946b1a213cb4d7ab",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5EventProperties.kt": "a864b8619d88c34ac9f1585e92b1953e6a785a54e24d7b21c34d047c92608258",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5RelationSemantics.kt": "99127670f41057a94fe38dc76995e5349c58d8aac9c3e2a6dab90ba02f398295",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScopeSemantics.kt": "3d7f379c9917283d5f669c01185a9f71553d1058acadecb8887bbd94f52ede1e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreJson.kt": "cfe32d0760b1f66be1e1e344a1b34b12dbb246f1fd9870e313e2d4bfe290751f",
    "contracts/schema/score.schema.json": "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
    "contracts/schema/event.schema.json": "667b41a6feca91f3c0be0c12e4a231bd1b2e13f4a272a8137635b63062ab985d",
    "contracts/idl/Model.kt": "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
}

EXPECTED_TESTS = 17
EXPECTED_RECOGNITION = (23, 292)
EXPECTED_CLI = (7, 26)


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v67 audit failed: " + message)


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
    codes = []
    for match in re.finditer(r'gap\(\s*\n?\s*"([a-z0-9_]+)"', source):
        if match.group(1) not in codes:
            codes.append(match.group(1))
    require(codes == EXPECTED_GAP_CODES, "host-gap inventory differs from the reviewed list")
    require("import java." not in source and "import kotlinx." not in source, "merger must stay pure KMP")
    require("S5CandidateScoreAssembler.assemble(context, evidence)" in source, "bridge must call unchanged S5 assembler")
    require("S5ScoreEvidence(" in source, "merger must construct explicit S5 evidence")
    require("score == null" not in source, "audit only: score nullability must stay in existing assembler")

    suite = RECOGNITION_XML / "TEST-com.guitarscore.core.recognition.assemble.S5UpstreamSupplementsTest.xml"
    require(suite.exists(), "run :core:recognition:jvmTest first")
    root = ET.parse(suite).getroot()
    require(int(root.attrib["tests"]) == EXPECTED_TESTS, "supplement tests count is not 17")
    require(int(root.attrib["failures"]) == 0 and int(root.attrib["errors"]) == 0, "supplement tests failed")
    require(int(root.attrib["skipped"]) == 0, "supplement tests skipped")
    names = sorted(case.attrib["name"] for case in root.findall("testcase"))

    rec = totals(RECOGNITION_XML)
    cli = totals(CLI_XML)
    require(rec[:2] == EXPECTED_RECOGNITION and rec[2:] == (0, 0, 0), "recognition totals differ")
    require(cli[:2] == EXPECTED_CLI and cli[2:] == (0, 0, 0), "CLI totals differ")

    hashes = {rel: sha(ROOT / rel) for rel in EXPECTED_HASHES}
    require(hashes == EXPECTED_HASHES, "prior S5 source or frozen contract changed")

    report = {
        "audit_id": "v21.203.s5.upstream-host-supplements/67",
        "date": "2026-12-22",
        "entry": {
            "file": "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamSupplements.kt",
            "host_gap_code_count": len(codes),
            "host_gap_codes": codes,
            "pure_kmp": True,
            "calls_unchanged_s5_candidate_assembler": True,
            "existing_s5_sources_unchanged": True,
        },
        "tests": {
            "supplement_suite": "S5UpstreamSupplementsTest",
            "supplement_tests": EXPECTED_TESTS,
            "supplement_test_names": names,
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
        "unchanged_source_sha256": hashes,
        "acceptance_scope": "explicit synthetic host supplements through unchanged S5 gates; no model output, no product acceptance",
        "product_path_changed": False,
    }
    print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
