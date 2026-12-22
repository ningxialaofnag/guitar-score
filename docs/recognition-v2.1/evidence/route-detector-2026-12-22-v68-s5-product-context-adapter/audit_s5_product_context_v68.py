#!/usr/bin/env python3
"""Read-only v68 audit: adapter shape, JUnit counts and unchanged audited sources."""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SOURCE = ROOT / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapter.kt"
RECOGNITION_XML = ROOT / "core/recognition/build/test-results/jvmTest"
CLI_XML = ROOT / "tools/recognition-cli/build/test-results/test"

EXPECTED_EMPTY_COLLECTIONS = [
    "revision_history", "playback_map", "slurs", "tempo_map", "key_signatures",
    "time_signatures", "rehearsal_marks", "unparsed_nodes", "harmonies",
]

EXPECTED_HASHES = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapter.kt": "107256f04ba73c1192941b3508389172d7832561b407022d4ad4a8a866171fde",
    "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapterTest.kt": "bed845c457a51410f5a54f34e43efa1da3ad2fa137aecc0fe7cd42f318d9c463",
    "contracts/idl/Model.kt": "790d7b0dd4923442215d6627c3edb28e7a155aed0419683e2035bfc50769b67f",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreContext.kt": "9670347fa3e9734fda321ccdc63fe182c8dea715c27faf6652ba9ccfcdc2289b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamProjection.kt": "1867c8b72de5c2fd122b6e2123cf6ac4d675c0f33481033055ff1ac4614c40f9",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5UpstreamSupplements.kt": "37d40b0361976c05f18a33541906f81e28173ea8d901b6be03afd44ac7ab79c4",
    "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlParser.kt": "858713a78bb431c6c5fb591291b3362c866e8a18081f062021a60cb2ba577c17",
    "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlExporter.kt": "661e8da49730ae4e6e01bcf0a232a4094376fb8567e3372435a878243863c486",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/UserLibrary.kt": "d5272ca039194b2132cda0586bda397f25faa7bb7f6934b410043f8e71b3bd3e",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt": "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/ScoreMetadataOverrides.kt": "545fcfe627a32f3aa2e557a52608307380dacf09d64bec7d70c7cf800f1b3f6a",
}

EXPECTED_SUITE = "S5ProductContextAdapterTest"
EXPECTED_TESTS = 9
EXPECTED_RECOGNITION = (24, 301)
EXPECTED_CLI = (7, 26)


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v68 audit failed: " + message)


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
    require("import java." not in source and "import kotlinx." not in source, "adapter must stay pure KMP")
    require("import com.guitarscore.contract.Score" in source, "adapter must consume the frozen Score")
    require("S5ContextAdmission.check(context)" in source, "adapter must hand off to unchanged Phase A")
    require("S5CandidateScoreAssembler" not in source, "adapter must not produce a candidate Score")
    require("FailClosedScoreAssembler" not in source, "adapter must not alter the old product boundary")
    require("unsupported_product_state_scope" in source, "page-cache scope guard missing")
    require("product_score_tuning_conflict" in source, "tuning consistency guard missing")
    collections = re.findall(r'^    ([A-Z_]+)\("([a-z_]+)"\),$', source, re.MULTILINE)
    require([field for _, field in collections] == EXPECTED_EMPTY_COLLECTIONS, "empty-collection inventory differs")

    suite = RECOGNITION_XML / f"TEST-com.guitarscore.core.recognition.assemble.{EXPECTED_SUITE}.xml"
    require(suite.exists(), "run :core:recognition:jvmTest first")
    root = ET.parse(suite).getroot()
    require(int(root.attrib["tests"]) == EXPECTED_TESTS, "adapter tests count is not 9")
    require(int(root.attrib["failures"]) == 0 and int(root.attrib["errors"]) == 0, "adapter tests failed")
    require(int(root.attrib["skipped"]) == 0, "adapter tests skipped")
    names = sorted(case.attrib["name"] for case in root.findall("testcase"))

    rec = totals(RECOGNITION_XML)
    cli = totals(CLI_XML)
    require(rec[:2] == EXPECTED_RECOGNITION and rec[2:] == (0, 0, 0), "recognition totals differ")
    require(cli[:2] == EXPECTED_CLI and cli[2:] == (0, 0, 0), "CLI totals differ")

    hashes = {rel: sha(ROOT / rel) for rel in EXPECTED_HASHES}
    require(hashes == EXPECTED_HASHES, "adapter, prior S5 source, audited product source or frozen contract changed")

    report = {
        "audit_id": "v21.203.s5.product-context-adapter/68",
        "date": "2026-12-22",
        "adapter": {
            "file": "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ProductContextAdapter.kt",
            "pure_kmp": True,
            "consumes_frozen_score": True,
            "hands_off_to_unchanged_phase_a": True,
            "produces_candidate_score": False,
            "product_boundary_changed": False,
            "explicit_state_scopes": ["WHOLE_SCORE", "RECOGNITION_PAGE_CACHE", "UNKNOWN"],
            "explicit_empty_collection_count": len(collections),
            "explicit_empty_collections": [field for _, field in collections],
            "adapter_rejection_codes": ["unsupported_product_state_scope", "product_score_tuning_conflict"],
        },
        "tests": {
            "adapter_suite": EXPECTED_SUITE,
            "adapter_tests": EXPECTED_TESTS,
            "adapter_test_names": names,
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
        "acceptance_scope": "explicit whole-score context carrier and Phase-A admission only; synthetic fixture Score; no model output or product acceptance",
    }
    print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
