#!/usr/bin/env python3
"""Audit D-053 slice 19: real p001-s01 reaches complete notation fields.

This is an in-progress slice audit, not D-053 acceptance or an accuracy/score
claim.  It independently recomputes the morph-only ghost/accidental overlap
and the two trailing raw barline boundaries from the preserved raw evidence,
checks the exact p001-s01 field delta, verifies the 21-output no-regression
set, validates strict schema, and checks the recorded tests and identity.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import struct
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice17"
AFTER = HERE / "artifacts/after-slice19"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = (
    REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
OLD_SOURCE = "6a0852c29bcf2c58d4336a3f25ee87542d54fee1becb2ef87419b7d0abf817b8"
NEW_SOURCE = "e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b"
IDENTITY_KEYS = (
    "protocol_version", "model_id", "model_version", "prompt_version",
    "source_sha256", "weights_sha256", "params_hash", "device",
)
SINGLE_RUNS = (
    ("p000", 4), ("d050", 1), ("r160-p000", 4), ("r160-p001", 4),
    ("r5-p001", 1),
)
SINGLE_RELS = [
    "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json",
    "p000/p000-s04.json", "d050/p002-s01.json",
    *[f"r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"r160-p001/p001-s0{i}.json" for i in range(1, 5)],
    "r5-p001/p001-s01.json",
]
ORDERED_RELS = [
    *[f"ordered-host/r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"ordered-host/r160-p001/p001-s0{i}.json" for i in range(1, 5)],
]
REGRESSION_RELS = [rel for rel in SINGLE_RELS if rel != "r5-p001/p001-s01.json"] + ORDERED_RELS


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def png_size(path: Path):
    with open(path, "rb") as fh:
        head = fh.read(24)
    return struct.unpack(">II", head[16:24])


def box_area(box):
    return (box[2] - box[0]) * (box[3] - box[1])


def intersection(a, b):
    return (
        max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
        * max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    )


def iou(a, b):
    overlap = intersection(a, b)
    return overlap / (box_area(a) + box_area(b) - overlap)


def all_events(result):
    return [e for m in result["measures"] for e in m["events"]]


def by_id(result):
    return {e["id"]: (mi, e) for mi, m in enumerate(result["measures"]) for e in m["events"]}


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(OLD / "logs/worker-identity.json")
    validation = load(AFTER / "validation-summary.json")
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
    targeted_log = (AFTER / "logs/targeted-test.log").read_text(encoding="utf-8")

    run_checks = {}
    for run, expected_count in SINGLE_RUNS:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(
                stdout.get(key) == lock.get(key) for key in IDENTITY_KEYS
            ),
            "all_result_hashes_match_stdout": all(
                sha(AFTER / run / f"{system['system_id']}.json")
                == system["result_sha256"]
                for system in stdout["systems"]
            ),
            "systems": stdout.get("systems_recognized"),
            "expected_systems": expected_count,
        }

    ordered = load(AFTER / "ordered-host/summary.json")
    ordered_rows_ok = all(
        sha(
            AFTER / "ordered-host" / f"r160-{row['system_id'].split('-')[0]}"
            / f"{row['system_id']}.json"
        ) == row["result_sha256"]
        for row in ordered["systems"]
    )
    expected_ids = [
        "p000-s01", "p000-s02", "p000-s03", "p000-s04",
        "p001-s01", "p001-s02", "p001-s03", "p001-s04",
    ]
    ordered_ids = [row["system_id"] for row in ordered["systems"]]

    all_real_rels = [*SINGLE_RELS, *ORDERED_RELS]
    changed_regression = [
        rel for rel in REGRESSION_RELS
        if (AFTER / rel).read_bytes() != (OLD / rel).read_bytes()
    ]
    schema_errors = []
    for rel in all_real_rels:
        for error in validator.iter_errors(load(AFTER / rel)):
            schema_errors.append({"path": rel, "message": error.message})
            break

    old_p001 = load(OLD / "p001-s01-single/p001-s01.json")
    new_p001 = load(AFTER / "r5-p001/p001-s01.json")
    old_events = all_events(old_p001)
    new_events = all_events(new_p001)
    old_by_id = by_id(old_p001)
    new_by_id = by_id(new_p001)
    removed = sorted(set(old_by_id) - set(new_by_id))
    added = sorted(set(new_by_id) - set(old_by_id))
    field_changes = {}
    for eid in sorted(set(old_by_id) & set(new_by_id), key=lambda value: int(value[1:])):
        old_event, new_event = old_by_id[eid][1], new_by_id[eid][1]
        if old_event != new_event:
            field_changes[eid] = sorted(
                key for key in set(old_event) | set(new_event)
                if old_event.get(key) != new_event.get(key)
            )
    m3m4_ids = [
        e["id"] for mi in (2, 3) for e in new_p001["measures"][mi]["events"]
    ]
    old_m3_ids = [e["id"] for e in old_p001["measures"][2]["events"] if e["id"] != "n019"]
    old_uncen = {u["id"]: u for u in old_p001["uncertainties"]}
    new_uncen = {u["id"]: u for u in new_p001["uncertainties"]}
    expected_uncen_ids = (
        (set(old_uncen) - {"u019", "sem-missing-001"})
        | {"sem-dropped-morph-accidental-001"}
    )
    dropped_uncen = new_uncen.get("sem-dropped-morph-accidental-001", {})
    m1m2_unchanged = all(
        old_by_id[eid][0] == new_by_id[eid][0] and old_by_id[eid][1] == new_by_id[eid][1]
        for eid in old_by_id if old_by_id[eid][0] < 2
    )

    raw = load(AFTER / "raw-evidence/p001-s01.raw-adaptive.json")
    candidates_doc = load(AFTER / "raw-evidence/p001-s01.candidates-sys1.json")
    candidates = candidates_doc["candidates"]
    ghost = next(c for c in candidates if c["index"] == 18)
    ghost_box = ghost["bbox"]
    accidental_rows = [
        row for row in raw
        if str(row.get("cls", "")).startswith("accid") and
        iou(ghost_box, row["xyxy"]) >= 0.5 and
        intersection(ghost_box, row["xyxy"]) / box_area(ghost_box) >= 0.8
    ]
    accidental = accidental_rows[0] if len(accidental_rows) == 1 else None
    raw_notes = [row for row in raw if str(row.get("cls", "")).startswith("note_")]
    max_note_iou = max((iou(ghost_box, row["xyxy"]) for row in raw_notes), default=0.0)
    frames = sorted(
        (row["xyxy"] for row in raw if row.get("cls") == "measure"),
        key=lambda box: box[0],
    )
    barline_centers = sorted(
        (row["xyxy"][0] + row["xyxy"][2]) * 0.5
        for row in raw
        if row.get("cls") in {
            "barLine_single", "barLine_double", "barLine_final",
            "barLine_repeat_end", "barLine_repeat_start",
        }
    )
    rightmost_frame = max(frames, key=lambda box: box[2])
    trailing = [x for x in barline_centers if x > rightmost_frame[2] + 4.0]
    normalized_size = png_size(AFTER / "raw-evidence/p001-s01.normalized.png")

    source_sha = sha(REPO / "tools/local-pitch-detector/semantic_producer.py")

    test_result = ET.parse(
        AFTER / "test-results/TEST-com.guitarscore.app.omr.NewRecognitionRealInputTest.xml"
    ).getroot()
    new_real_test_names = [
        case.attrib["name"] for case in test_result.findall("testcase")
        if "realRecoveredP001PageEntersScoreAndPairsItsA3WithThePreviousPage" in case.attrib.get("name", "")
    ]

    valid_summary = {
        "app_tests_891": (
            validation["app_jvmTest"]["files"] == 112
            and validation["app_jvmTest"]["tests"] == 891
            and validation["app_jvmTest"]["failures"] == 0
            and validation["app_jvmTest"]["errors"] == 0
            and validation["app_jvmTest"]["skipped"] == 0
        ),
        "cli_tests_29": (
            validation["recognition_cli_test"]["files"] == 8
            and validation["recognition_cli_test"]["tests"] == 29
            and validation["recognition_cli_test"]["failures"] == 0
            and validation["recognition_cli_test"]["errors"] == 0
            and validation["recognition_cli_test"]["skipped"] == 0
        ),
        "python_tests_72": (
            validation["python_unittest"] == {"ran": 72, "status": "OK"}
            and "Ran 72 tests" in python_log and python_log.rstrip().endswith("OK")
        ),
        "ios_compile": (
            validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
            and "BUILD SUCCESSFUL" in gradle_log
            and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
        ),
        "new_real_test_ran_in_targeted_log": (
            len(new_real_test_names) == 1
            and "BUILD SUCCESSFUL" in targeted_log
        ),
        "new_python_tests_ran": (
            "test_missing_trailing_measure_frame_is_recovered_only_from_two_raw_barlines" in python_log
            and "test_morph_only_pitch_ghost_on_raw_accidental_is_dropped_without_blocking_clock" in python_log
        ),
    }

    checks = {
        "new_identity_matches_lock": all(
            identity.get(key) == lock.get(key) for key in IDENTITY_KEYS
        ),
        "source_identity_is_new": lock["source_sha256"] == NEW_SOURCE == identity["source_sha256"],
        "source_identity_changed_from_old": old_identity["source_sha256"] == OLD_SOURCE != NEW_SOURCE,
        "weights_and_params_unchanged": all(
            identity[key] == old_identity[key] for key in ("weights_sha256", "params_hash")
        ),
        "app_identity_constant_matches_lock_once": (
            LOCAL_HOST.read_text(encoding="utf-8").count(NEW_SOURCE) == 1
            and LOCAL_HOST.read_text(encoding="utf-8").count(OLD_SOURCE) == 0
        ),
        "all_single_runs_have_empty_stderr": all(
            item["stderr_empty"] for item in run_checks.values()
        ),
        "all_single_runs_match_lock_identity": all(
            item["identity_matches_lock"] for item in run_checks.values()
        ),
        "all_single_result_hashes_match_stdout": all(
            item["all_result_hashes_match_stdout"] for item in run_checks.values()
        ),
        "single_runs_recognized_4_1_4_4_1_systems": [
            run_checks[name]["systems"] for name, _ in SINGLE_RUNS
        ] == [4, 1, 4, 4, 1],
        "ordered_host_stderr_empty": (
            (AFTER / "logs/host-sequence.stderr").stat().st_size == 0
            and (AFTER / "logs/host-run.stderr").stat().st_size == 0
        ),
        "ordered_host_identity_matches_lock": all(
            ordered.get(key) == lock.get(key) for key in IDENTITY_KEYS
        ),
        "ordered_host_recognized_exact_physical_order": (
            ordered.get("systems_recognized") == 8 and ordered_ids == expected_ids
        ),
        "all_ordered_result_hashes_match_summary": ordered_rows_ok,
        "all_21_tracked_regression_outputs_byte_identical": (
            len(REGRESSION_RELS) == 21 and changed_regression == []
        ),
        "strict_schema_22_of_22": not schema_errors,
        "p001_old_3_measures_64_events_new_4_measures_63_events": (
            len(old_p001["measures"]) == 3
            and len(old_events) == 64 and len(new_p001["measures"]) == 4
            and len(new_events) == 63
        ),
        "p001_only_n019_removed": removed == ["n019"] and added == [],
        "p001_kind_counts_64_to_63_keep_one_rest": (
            Counter(e["kind"] for e in old_events) == Counter({"note": 63, "rest": 1})
            and Counter(e["kind"] for e in new_events) == Counter({"note": 62, "rest": 1})
        ),
        "p001_m1_m2_measure_and_events_exactly_unchanged": m1m2_unchanged,
        "p001_44_surviving_m3_events_only_onset_changed": (
            len(field_changes) == 44
            and all(paths == ["onset"] for paths in field_changes.values())
        ),
        "p001_m3_20_m4_24_partition_old_m3_ids_without_ghost": (
            len(new_p001["measures"][2]["events"]) == 20
            and len(new_p001["measures"][3]["events"]) == 24
            and sorted(m3m4_ids) == sorted(old_m3_ids)
            and len(m3m4_ids) == len(old_m3_ids) == 44
        ),
        "p001_all_63_events_have_concrete_required_notation_fields": (
            len(new_events) == 63
            and all(
                isinstance(e.get("type"), str) and e["type"]
                and isinstance(e.get("duration"), str) and e["duration"]
                and isinstance(e.get("onset"), str) and e["onset"]
                and e.get("voice") not in (None, "", "unspecified", "unassigned")
                for e in new_events
            )
            and all(
                e.get("step") is not None and e.get("octave") is not None
                for e in new_events if e["kind"] == "note"
            )
        ),
        "p001_grace_notes_keep_notation_and_do_not_consume_clock": (
            [(e["id"], e["type"], e["duration"], e["onset"]) for e in new_events if e.get("grace")]
            == [
                ("n002", "16th", "1/4", "0"),
                ("n020", "eighth", "1/2", "0"),
                ("n025", "16th", "1/4", "1/2"),
                ("n030", "16th", "1/4", "1"),
                ("n035", "16th", "1/4", "3/2"),
            ]
        ),
        "p001_m3_clock_end_2_m4_clock_end_3": (
            max(
                Fraction(e["onset"]) + Fraction(e["duration"])
                for e in new_p001["measures"][2]["events"] if not e.get("grace")
            ) == Fraction(2)
            and max(
                Fraction(e["onset"]) + Fraction(e["duration"])
                for e in new_p001["measures"][3]["events"] if not e.get("grace")
            ) == Fraction(3)
            and all(
                Fraction(e["onset"]) + Fraction(e["duration"]) <= Fraction(2)
                for e in new_p001["measures"][2]["events"] if not e.get("grace")
            )
            and all(
                Fraction(e["onset"]) + Fraction(e["duration"]) <= Fraction(3)
                for e in new_p001["measures"][3]["events"] if not e.get("grace")
            )
        ),
        "p001_old_u019_and_sem_missing_replaced_by_transparent_drop": (
            expected_uncen_ids == set(new_uncen)
            and "u019" not in new_uncen and "sem-missing-001" not in new_uncen
            and len(new_p001["uncertainties"]) == 11
            and dropped_uncen.get("event_id") == "n019"
            and dropped_uncen.get("measure") == 3
            and "raw accidental glyph" in dropped_uncen.get("reason", "")
            and "not asserted as a note event" in dropped_uncen.get("reason", "")
            and all(new_uncen[k] == v for k, v in old_uncen.items() if k not in {"u019", "sem-missing-001"})
        ),
        "p001_new_m4_recovery_warning_only_on_m4": (
            "missing_trailing_measure_frame_recovered_from_two_raw_barlines"
            in new_p001["measures"][3]["warnings"]
            and all(
                "missing_trailing_measure_frame_recovered_from_two_raw_barlines"
                not in new_p001["measures"][mi]["warnings"] for mi in range(3)
            )
        ),
        "p001_single_page_has_no_invented_tie_or_slur": (
            all(e.get("tie") is None and e.get("slur") is None for e in new_events)
            and any(u["id"] == "sem-curve-unresolved-001" and u.get("event_id") == "n001"
                    for u in new_p001["uncertainties"])
        ),
        "ghost_candidate_is_explicit_morph_only": (
            ghost["pitch"] == "D4" and ghost["source"] == "morph"
            and ghost["det_conf"] is None
            and "morph_only" in ghost["flags"] and "low_conf" in ghost["flags"]
            and ghost_box == [1008.0, 115.0, 1024.0, 134.0]
        ),
        "ghost_box_is_covered_by_exactly_one_raw_sharp_and_no_raw_note": (
            accidental is not None
            and accidental["cls"] == "accid_sharp" and accidental["conf"] == 0.984
            and accidental["xyxy"] == [1008.9, 107.8, 1023.5, 140.0]
            and iou(ghost_box, accidental["xyxy"]) >= 0.5
            and intersection(ghost_box, accidental["xyxy"]) / box_area(ghost_box) >= 0.8
            and max_note_iou < 0.25
            and len(accidental_rows) == 1
        ),
        "raw_measure_frames_only_3_and_two_trailing_barlines_bound_m4": (
            [box for box in frames] == [
                [27.5, 58.9, 359.3, 120.8], [361.9, 59.2, 954.7, 118.9],
                [961.8, 59.8, 1663.7, 118.1],
            ]
            and trailing == [1672.85, 2365.1]
            and 0 < trailing[0] - rightmost_frame[2] <= 20.0
            and trailing[1] - trailing[0] >= 24.0
            and trailing[1] <= 2380 + 4.0
            and normalized_size == (2380, 268)
        ),
        "p001_candidate_evidence_source_and_hashes_recorded": (
            candidates_doc["candidate_count"] == len(candidates) == 63
            and len([c for c in candidates if c.get("system") == 1]) == 63
            and sha(AFTER / "raw-evidence/p001-s01.raw-adaptive.json")
            == sha(OLD / "raw-evidence/p001-s01.raw-adaptive.json")
            and sha(AFTER / "raw-evidence/p001-s01.normalized.png")
            == sha(OLD / "raw-evidence/p001-s01.normalized.png")
        ),
        "tests_and_compile_recorded": all(valid_summary.values()),
        "validation_summary_hash_matches_semantic_source": (
            source_sha == validation["changed_source_files"][
                "tools/local-pitch-detector/semantic_producer.py"
            ]
        ),
    }
    result = {
        "scope": (
            "D-053 in-progress slice 19: recover real p001-s01 printed final measure "
            "from two trailing raw barline boundaries, omit the morph-only pitch ghost "
            "covered by the raw sharp glyph, and project all 63 surviving events with "
            "concrete notation fields. Real p001-s01 passes NewRecognitionAdapter, yields "
            "4 Score measures/62 recognized notes (5 grace notes + 1 rest), and pairs its "
            "incoming A3 with outgoing p000-s04 A3 via the existing adjacent-page resolver. "
            "Still running, not D-053 acceptance."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": len(all_real_rels) - len(schema_errors),
        "schema_total": len(all_real_rels),
        "schema_errors": schema_errors,
        "source_identity_old": old_identity["source_sha256"],
        "source_identity_new": identity["source_sha256"],
        "single_run_checks": run_checks,
        "changed_regression_outputs": changed_regression,
        "unchanged_regression_outputs": len(REGRESSION_RELS),
        "p001_before_after": {
            "old": {"measures": 3, "events": 64, "kinds": dict(Counter(e["kind"] for e in old_events))},
            "new": {"measures": 4, "events": 63, "kinds": dict(Counter(e["kind"] for e in new_events)),
                    "measure_event_counts": [len(m["events"]) for m in new_p001["measures"]]},
            "removed_ids": removed,
            "added_ids": added,
            "changed_surviving_events": len(field_changes),
            "changed_fields": sorted({field for paths in field_changes.values() for field in paths}),
            "m3_clock_end_quarters": "2", "m4_clock_end_quarters": "3",
            "uncertainties_old": len(old_p001["uncertainties"]),
            "uncertainties_new": len(new_p001["uncertainties"]),
            "dropped_uncertainty": dropped_uncen,
        },
        "ghost_geometry": {
            "candidate": ghost,
            "raw_accidental": accidental,
            "iou": round(iou(ghost_box, accidental["xyxy"]), 6),
            "candidate_coverage": round(intersection(ghost_box, accidental["xyxy"]) / box_area(ghost_box), 6),
            "max_iou_with_any_raw_note": max_note_iou,
            "raw_note_rows": len(raw_notes),
        },
        "measure_boundary_geometry": {
            "raw_frames": frames, "all_barline_centers": barline_centers,
            "trailing_after_last_raw_frame": trailing,
            "recovered_m4_interval": [trailing[0], trailing[1]] if len(trailing) == 2 else None,
            "gap_from_last_frame_px": round(trailing[0] - rightmost_frame[2], 3) if trailing else None,
            "normalized_size": list(normalized_size),
        },
        "validation_checks": valid_summary,
        "ordered_host": {
            "systems_recognized": ordered.get("systems_recognized"),
            "elapsed_ms": ordered.get("elapsed_ms"),
            "system_order": ordered_ids,
        },
        "app_jvm_new_test_cases": new_real_test_names,
        "acceptance_claimed": False,
    }
    result["computed_evidence"] = {
        "semantic_producer_source_hash": source_sha,
        "validation_summary_semantic_source_hash": validation["changed_source_files"][
            "tools/local-pitch-detector/semantic_producer.py"
        ],
    }
    (AFTER / "audit-p001-fields-slice.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": result["expectations_pass"],
        "expectation_count": result["expectation_count"],
        "failed": [k for k, v in checks.items() if not v],
        "schema_valid": result["schema_valid"], "schema_total": result["schema_total"],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
