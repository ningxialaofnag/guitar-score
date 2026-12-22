#!/usr/bin/env python3
"""Read-only v66 audit: JUnit counts, frozen/source hashes and the gap-code inventory.

No network, model, Gradle or file writes. The only inputs are repository files and the JUnit XML
already produced by the documented Gradle command.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
PROJECTION = ROOT / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamProjection.kt"
RECOGNITION_XML = ROOT / "core/recognition/build/test-results/jvmTest"
CLI_XML = ROOT / "tools/recognition-cli/build/test-results/test"

EXPECTED_HASHES = {
    "contracts/schema/score.schema.json": "f5c7e153db6a238d79ffa894d0ed8b77c32098291e2a668cb0b3f9d88fbc26dc",
    "contracts/schema/event.schema.json": "667b41a6feca91f3c0be0c12e4a231bd1b2e13f4a272a8137635b63062ab985d",
    "contracts/idl/Model.kt": "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
    "contracts/recognition/schema/line-result-1.1.schema.json": "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt": "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt": "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt": "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
}

EXPECTED_GAP_CODES = [
    "missing_verified_pages", "verified_pages_required", "page_identity_mismatch",
    "missing_manifest_sha256", "page_order_gap_or_duplicate", "systems_required",
    "manifest_result_line_count_mismatch", "manifest_result_line_mismatch",
    "manifest_warning_not_mapped", "observation_not_mapped", "measures_required",
    "missing_measure_duration", "missing_voice_bindings", "invalid_event_id",
    "duplicate_event_id", "invalid_voice_source", "missing_voice_binding",
    "event_kind_rest_mismatch", "invalid_event_step", "rest_has_pitch_fields",
    "missing_event_step", "missing_event_alter", "missing_event_octave",
    "invalid_upstream_rational", "missing_accidental_display", "invalid_event_dots",
    "missing_grace_type", "missing_chord_group", "missing_beam_group",
    "missing_grace_slash", "missing_grace_steal_time", "missing_articulations",
    "missing_ornaments", "missing_techniques", "missing_dynamics", "missing_velocity",
    "missing_stem_direction", "missing_fingering", "missing_review_status",
    "tech_text_not_structured", "fingering_text_not_assignable", "tuplet_not_mapped",
    "notehead_not_mapped", "tie_group_and_pair_not_available",
    "slur_group_and_pair_not_available", "upstream_text_not_mapped",
    "upstream_unknown_symbol_not_mapped", "upstream_measure_warning_not_mapped",
    "upstream_uncertainty_present", "upstream_pending_present", "upstream_violation_present",
]

EXPECTED_TESTS = 17
EXPECTED_RECOGNITION = (22, 275)
EXPECTED_CLI = (7, 26)


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v66 audit failed: " + message)


def xml_totals(directory: Path) -> tuple[int, int, int, int, int]:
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
    source = PROJECTION.read_text(encoding="utf-8")
    codes = []
    for match in re.finditer(r'gap\(\s*\n?\s*"([a-z0-9_]+)"', source):
        if match.group(1) not in codes:
            codes.append(match.group(1))
    require(codes == EXPECTED_GAP_CODES, "gap-code inventory differs from the reviewed list")
    require("import java." not in source and "import kotlinx." not in source, "projection must stay pure KMP")
    require("S5ScoreEvidence(" not in source, "projection must not construct S5ScoreEvidence")
    require("S5CandidateScoreAssembler.assemble" not in source, "projection must not assemble a Score")

    suite = ROOT / "core/recognition/build/test-results/jvmTest/TEST-com.guitarscore.core.recognition.assemble.S5UpstreamProjectionTest.xml"
    require(suite.exists(), "run :core:recognition:jvmTest first")
    root = ET.parse(suite).getroot()
    require(int(root.attrib["tests"]) == EXPECTED_TESTS, "projection test count is not 17")
    require(int(root.attrib["failures"]) == 0 and int(root.attrib["errors"]) == 0, "projection tests failed")
    require(int(root.attrib["skipped"]) == 0, "projection tests skipped")
    test_names = sorted(case.attrib["name"] for case in root.findall("testcase"))

    rec = xml_totals(RECOGNITION_XML)
    cli = xml_totals(CLI_XML)
    require(rec[:2] == EXPECTED_RECOGNITION and rec[2:] == (0, 0, 0), "recognition totals differ")
    require(cli[:2] == EXPECTED_CLI and cli[2:] == (0, 0, 0), "CLI totals differ")

    actual_hashes = {rel: sha(ROOT / rel) for rel in EXPECTED_HASHES}
    require(actual_hashes == EXPECTED_HASHES, "frozen contracts or upstream recognition source changed")

    report = {
        "audit_id": "v21.203.s5.upstream-projection/66",
        "date": "2026-12-22",
        "projection": {
            "file": "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamProjection.kt",
            "gap_code_count": len(codes),
            "gap_codes": codes,
            "context_not_established": [
                "score_id", "score_revision", "meta", "source", "revision_history", "tuning", "capo",
                "ticks_per_quarter", "parts", "written_to_sounding_semitones_by_part", "playback_map",
                "slurs", "tempo_map", "key_signatures", "time_signatures", "rehearsal_marks",
                "unparsed_nodes", "harmonies",
            ],
            "pure_kmp_no_score_assembly_imports": True,
        },
        "tests": {
            "projection_suite": "S5UpstreamProjectionTest",
            "projection_tests": EXPECTED_TESTS,
            "projection_test_names": test_names,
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
        "unchanged_source_sha256": actual_hashes,
        "acceptance_claimed": False,
        "product_path_changed": False,
        "grade": "internal read-only projection audit; no Score, no real model output",
    }
    print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
