#!/usr/bin/env python3
"""Audit D-053 slice 20: the real adjacent-page tie survives persistence.

This is an in-progress evidence check, not D-053 acceptance and not an
accuracy or timing claim.  It checks that the real p000-s04 / p001-s01
LineResults are unchanged, that the new JVM regression passed in the saved
XML, that no product source changed from slice 19, and that the test itself
covers hints -> whole-book merge -> page-cache writeback -> cold no-hint
rebuild -> MusicXML reopen.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER19 = HERE / "artifacts/after-slice19"
AFTER = HERE / "artifacts/after-slice20"
TEST_SOURCE = (
    REPO / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/"
    "NewRecognitionRealInputTest.kt"
)
TEST_FILE = TEST_SOURCE.name
TEST_NAME = "realP001CrossPageTieSurvivesWholeBookCacheWritebackColdRebuildAndReopen"
SOURCE_IDENTITY = "e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(result):
    return [e for m in result["measures"] for e in m["events"]]


def main() -> None:
    validation = load(AFTER / "validation-summary.json")
    old_validation = load(AFTER19 / "validation-summary.json")
    counts = load(AFTER / "test-results/junit-counts.json")
    old_real = load(AFTER19 / "audit-p001-fields-slice.json")
    left = load(AFTER19 / "p000/p000-s04.json")
    right = load(AFTER19 / "r5-p001/p001-s01.json")
    source = TEST_SOURCE.read_text(encoding="utf-8")
    targeted_log = (AFTER / "logs/targeted-test.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")

    xml = ET.parse(
        AFTER / "test-results/TEST-com.guitarscore.app.omr.NewRecognitionRealInputTest.xml"
    ).getroot()
    new_case = [c for c in xml.findall("testcase") if TEST_NAME in c.attrib.get("name", "")]
    new_case_ok = (
        len(new_case) == 1
        and float(new_case[0].attrib.get("time", "0")) > 0
        and new_case[0].find("failure") is None
        and new_case[0].find("error") is None
        and new_case[0].find("skipped") is None
    )

    old_hashes = old_validation["changed_source_files"]
    product_unchanged = all(
        sha(REPO / relative) == digest
        for relative, digest in old_hashes.items()
        if not relative.endswith("/" + TEST_FILE)
    )
    left_events = events(left)
    right_events = events(right)
    left_unc = next(u for u in left["uncertainties"] if u["id"] == "sem-curve-unresolved-001")
    right_unc = next(u for u in right["uncertainties"] if u["id"] == "sem-curve-unresolved-001")

    checks = {
        "validation_claims_slice20_not_acceptance": (
            validation["acceptance_claimed"] is False
            and validation["product_source_changed"] is False
            and validation["python_semantic_source_changed"] is False
            and validation["source_identity_unchanged"] == SOURCE_IDENTITY
        ),
        "only_real_input_regression_test_source_changed": (
            set(validation["changed_source_files"]) == {
                "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
            }
            and sha(TEST_SOURCE) == validation["changed_source_files"][
                "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
            ]
        ),
        "all_other_slice19_product_sources_byte_unchanged": product_unchanged,
        "source_identity_remains_slice19": (
            sha(REPO / "tools/local-pitch-detector/semantic_producer.py")
            == old_hashes["tools/local-pitch-detector/semantic_producer.py"]
            and load(REPO / "tools/local-pitch-detector/lock.json")["source_sha256"]
            == SOURCE_IDENTITY
        ),
        "real_p000_s04_input_unchanged_from_slice19": (
            sha(AFTER19 / "p000/p000-s04.json")
            == "05f3d5e1bd7ffd98edfe72d9561bf970c63adae583859c806a980cbc519a0ff7"
            and len(left["measures"]) == 3
            and len(left_events) == 61
        ),
        "real_p001_s01_input_unchanged_from_slice19": (
            sha(AFTER19 / "r5-p001/p001-s01.json")
            == "7477206cf6f03616be2cf14cc6041ffe974b2df6e8cdd7d4754d0edace2e8708"
            and len(right["measures"]) == 4
            and len(right_events) == 63
            and all(
                e.get("type") and e.get("duration") and e.get("onset")
                and e.get("voice") not in (None, "", "unspecified", "unassigned")
                for e in right_events
            )
        ),
        "real_boundary_evidence_is_outgoing_n046_and_incoming_n001": (
            left_unc.get("event_id") == "n046" and left_unc.get("measure") == 3
            and "leaves the system at the right boundary" in left_unc.get("reason", "")
            and right_unc.get("event_id") == "n001" and right_unc.get("measure") == 1
            and "enters the first measure from the left" in right_unc.get("reason", "")
            and all(e.get("tie") is None for e in left_events + right_events)
            and old_real["expectations_pass"] is True
        ),
        "real_test_runs_and_passes_in_targeted_log": (
            new_case_ok and "BUILD SUCCESSFUL" in targeted_log
            and "1 test completed" not in targeted_log
        ),
        "real_test_calls_actual_app_persistence_entry": (
            "writeRecognitionPage(originalId, 0, leftProof.page.score)" in source
            and "writeRecognitionPage(originalId, 1, rightProof.page.score)" in source
            and "rebuildRecognitionBookInLibrary(" in source
            and "boundaryCurveHints = hints" in source
            and "val cold = UserLibrary(restartedStore)" in source
            and "rebuildRecognitionBookInLibrary(cold, originalId, 2, title)" in source
            and "MusicXmlScoreParser().parse(" in source
            and "ScoreSemantics.validate(book)" in source
        ),
        "real_test_checks_whole_book_pair_not_only_adapter": (
            "assertEquals(7, book.measures.size)" in source
            and "assertEquals(1, starts.size)" in source
            and "assertEquals(1, stops.size)" in source
            and "assertEquals(start.tie?.tie_group_id, stop.tie?.tie_group_id)" in source
            and "assertEquals(2, start.measure_index)" in source
            and "assertEquals(3, stop.measure_index)" in source
            and "assertEquals(cacheTies[0].tie?.tie_group_id" not in source
            and "assertEquals(true, cacheTies[0].tie?.is_tie_start)" in source
            and "assertEquals(true, cacheTies[1].tie?.is_tie_stop)" in source
        ),
        "full_app_jvm_counts_892_with_new_real_case": (
            counts["app_jvmTest"] == {
                "files": 112, "tests": 892, "failures": 0, "errors": 0, "skipped": 0,
            }
            and validation["app_jvmTest"] == {
                **counts["app_jvmTest"], "status": "0 failures/0 errors/0 skips",
            }
            and len(xml.findall("testcase")) == 10
        ),
        "cli_counts_29_no_regression": (
            counts["recognition_cli_test"] == {
                "files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0,
            }
            and validation["recognition_cli_test"] == {
                **counts["recognition_cli_test"], "status": "0 failures/0 errors/0 skips",
            }
        ),
        "python_tests_72_unchanged": (
            validation["python_unittest"] == {"ran": 72, "status": "OK"}
            and "Ran 72 tests" in python_log and python_log.rstrip().endswith("OK")
        ),
        "gradle_full_build_and_ios_compile_ok": (
            validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
            and "BUILD SUCCESSFUL" in gradle_log
            and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
        ),
        "prior_slice19_audit_still_passes": old_real["expectations_pass"] is True,
        "flow_scope_does_not_claim_simulator_or_accuracy": (
            "not final simulator/iPad UI acceptance" in validation["notes"][1]
            and "not fixed-truth accuracy" in validation["notes"][1]
            and "D-053 remains open" in validation["notes"][1]
        ),
    }

    result = {
        "scope": (
            "D-053 in-progress slice 20: real p000-s04 -> p001-s01 scores, produced "
            "by NewRecognitionAdapter, are written as page caches, pass the adjacent-"
            "page tie resolver, are written back to cache, merge into one 7-measure "
            "book, and survive a cold no-hint rebuild plus MusicXML reopen. Test-only "
            "regression; D-053 remains running and not accepted."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "source_identity": SOURCE_IDENTITY,
        "changed_source_files": validation["changed_source_files"],
        "real_inputs": {
            "left_sha256": sha(AFTER19 / "p000/p000-s04.json"),
            "right_sha256": sha(AFTER19 / "r5-p001/p001-s01.json"),
            "left_measures": len(left["measures"]),
            "left_events": len(left_events),
            "right_measures": len(right["measures"]),
            "right_events": len(right_events),
            "left_boundary": {"measure": left_unc["measure"], "event_id": left_unc["event_id"]},
            "right_boundary": {"measure": right_unc["measure"], "event_id": right_unc["event_id"]},
        },
        "test_cases": [c.attrib for c in new_case],
        "counts": counts,
        "acceptance_claimed": False,
    }
    (AFTER / "audit-persistence-slice.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": result["expectations_pass"],
        "expectation_count": result["expectation_count"],
        "failed": [key for key, value in checks.items() if not value],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
