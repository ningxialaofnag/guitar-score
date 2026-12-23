#!/usr/bin/env python3
"""Independent audit for D-053 slice 31 (two real short high pair slurs).

This audit does not import the semantic producer.  It rereads the archived
real detector rows, normalized image headers, strict LineResult outputs,
prior outputs, run logs, JUnit reports and identity locks, then independently
recomputes the narrow raw-box geometry and the observed deltas.  It does not
claim D-053 acceptance or either product hard metric.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice31"
OLD = "22d9db5b346e19235824afa0f50ea918c0c0dd02d852695c7ef6af958629d9cc"
NEW = "d56f4029449da3ad2950c230ca13a2b2488cffa2c583bf6e6a50939d6bc2a1ad"
SLUR_WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"
CASES = [
    {
        "system": "p003-s01",
        "relative": "p003/p003-s01.json",
        "page": "p003",
        "curve": [1693.1, 22.5, 1725.8, 30.9],
        "conf": 0.596,
        "ids": ["n031", "n032", "n033"],
        "new_pair": ("n031", "n032"),
        "events": 47,
        "curve_count": 3,
        "beam": [1694.4, 36.2, 1890.3, 77.9],
        "warning_added": True,
    },
    {
        "system": "p004-s04",
        "relative": "p004/p004-s04.json",
        "page": "p004",
        "curve": [1839.7, 42.8, 1868.1, 51.1],
        "conf": 0.167,
        "ids": ["n033", "n034", "n035"],
        "new_pair": ("n033", "n034"),
        "events": 46,
        "curve_count": 4,
        "beam": [1700.4, 43.6, 1910.8, 96.7],
        "warning_added": False,
    },
]


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


old_results = HERE / "artifacts/after-slice30/results"
old_files = sorted(
    p.relative_to(old_results).as_posix() for p in old_results.rglob("*.json")
)
new_files = sorted(
    p.relative_to(AFTER / "results").as_posix()
    for p in (AFTER / "results").rglob("*.json")
)
check(
    "25_real_line_result_files_and_prior_set_are_complete",
    len(old_files) == 25 and new_files == old_files,
    {"count": len(new_files)},
)

before_files = sorted(
    p.relative_to(AFTER / "before").as_posix()
    for p in (AFTER / "before").rglob("*.json")
)
check(
    "archived_before_is_byte_identical_to_slice30_real_results",
    before_files == old_files and all(
        (AFTER / "before" / rel).read_bytes() == (old_results / rel).read_bytes()
        for rel in old_files
    ),
)

log_keys = {
    "p000": "p000", "p001": "r5-p001", "p002": "p002",
    "p003": "p003", "p004": "p004", "p005": "p005", "d050": "d050",
}
exit_lines = (AFTER / "logs/run-exit-codes.txt").read_text(
    encoding="utf-8",
).splitlines()
check(
    "all_seven_real_batches_exit_zero_and_have_empty_stderr",
    exit_lines == [f"{name} exit=0" for name in log_keys]
    and all(
        (AFTER / "logs" / f"{name}.stderr").stat().st_size == 0
        for name in log_keys
    ),
    exit_lines,
)

records = []
stdout_ok = True
for name, subdir in log_keys.items():
    run = read(AFTER / "logs" / f"{name}.stdout")
    stdout_ok = stdout_ok and run["source_sha256"] == NEW
    stdout_ok = stdout_ok and run["weights_sha256"] == (
        "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
    )
    stdout_ok = stdout_ok and run["params_hash"] == (
        "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
    )
    stdout_ok = stdout_ok and run["systems_recognized"] == len(run["systems"])
    for record in run["systems"]:
        file = AFTER / "results" / subdir / f"{record['system_id']}.json"
        doc = read(file)
        stdout_ok = stdout_ok and sha(file) == record["result_sha256"]
        stdout_ok = stdout_ok and record["events"] == sum(
            len(measure["events"]) for measure in doc["measures"]
        )
        stdout_ok = stdout_ok and record["measures"] == len(doc["measures"])
        stdout_ok = stdout_ok and record["uncertainties"] == len(doc["uncertainties"])
        records.append((subdir, record["system_id"]))
check(
    "25_real_outputs_are_bound_to_final_identity_weights_params_and_stdout_hashes",
    stdout_ok and len(records) == 25,
    {"records": len(records), "source_sha256": NEW},
)

schema = read(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
validator = jsonschema.Draft202012Validator(schema)
schema_errors = {}
for rel in new_files:
    errors = list(validator.iter_errors(read(AFTER / "results" / rel)))
    if errors:
        schema_errors[rel] = [error.message for error in errors]
check(
    "all_25_real_outputs_pass_strict_line_result_1_1_schema",
    not schema_errors,
    {"valid": len(new_files) - len(schema_errors), "total": len(new_files)},
)

identical = [
    rel for rel in old_files
    if (old_results / rel).read_bytes() == (AFTER / "results" / rel).read_bytes()
]
changed = sorted(set(old_files) - set(identical))
check(
    "23_real_outputs_are_byte_identical_and_only_p003_s01_p004_s04_changed",
    len(identical) == 23
    and changed == ["p003/p003-s01.json", "p004/p004-s04.json"],
    {"byte_identical": len(identical), "changed": changed},
)

independent_geometry: dict[str, object] = {}
real_delta: dict[str, object] = {}
for case in CASES:
    name = case["system"]
    rel = case["relative"]
    old_doc = read(old_results / rel)
    new_doc = read(AFTER / "results" / rel)
    old_events = [event for measure in old_doc["measures"] for event in measure["events"]]
    new_events = [event for measure in new_doc["measures"] for event in measure["events"]]
    old_by_id = {event["id"]: event for event in old_events}
    new_by_id = {event["id"]: event for event in new_events}
    start_id, stop_id = case["new_pair"]
    check(
        f"{name}_top_level_identity_counts_and_event_ids_are_preserved",
        all(
            old_doc[key] == new_doc[key]
            for key in old_doc if key not in ("measures", "uncertainties")
        )
        and len(old_doc["measures"]) == len(new_doc["measures"]) == 4
        and len(old_events) == len(new_events) == case["events"]
        and [event["id"] for event in old_events] == [
            event["id"] for event in new_events
        ],
        {"events": case["events"], "measures": 4},
    )

    event_deltas = []
    other_events_equal = True
    for event_id, old_event in old_by_id.items():
        new_event = new_by_id[event_id]
        if event_id in (start_id, stop_id):
            left = dict(old_event)
            right = dict(new_event)
            left.pop("slur")
            right.pop("slur")
            other_events_equal = other_events_equal and left == right
        else:
            other_events_equal = other_events_equal and old_event == new_event
    for event_id in (start_id, stop_id):
        event_deltas.append({
            "id": event_id,
            "before": old_by_id[event_id]["slur"],
            "after": new_by_id[event_id]["slur"],
        })
    outside_id = case["ids"][2]
    check(
        f"{name}_only_{start_id}_{stop_id}_slur_fields_change_no_other_field_changes",
        other_events_equal
        and new_by_id[start_id]["slur"]
        == {"start": True, "stop": False, "kind": "legato"}
        and new_by_id[stop_id]["slur"]
        == {"start": False, "stop": True, "kind": "legato"}
        and new_by_id[outside_id]["slur"] is None
        and old_by_id[start_id]["slur"] is None
        and old_by_id[stop_id]["slur"] is None
        and all(old_by_id[event_id]["tie"] is None for event_id in case["ids"]),
        event_deltas,
    )

    other_measures_equal = all(
        old_doc["measures"][index]["events"] == new_doc["measures"][index]["events"]
        and old_doc["measures"][index]["warnings"]
        == new_doc["measures"][index]["warnings"]
        for index in (0, 1, 3)
    )
    old_warnings = old_doc["measures"][2]["warnings"]
    new_warnings = new_doc["measures"][2]["warnings"]
    warnings_ok = (
        Counter(new_warnings) == Counter(old_warnings) + Counter([SLUR_WARNING])
        if case["warning_added"]
        else new_warnings == old_warnings and SLUR_WARNING in old_warnings
    )
    check(
        f"{name}_other_measures_are_unchanged_and_m3_warning_matches_existing_set",
        other_measures_equal and warnings_ok,
        {"old_m3_warnings": old_warnings, "new_m3_warnings": new_warnings},
    )

    old_uncertainties = old_doc["uncertainties"]
    new_uncertainties = new_doc["uncertainties"]
    removed = old_uncertainties[0]
    check(
        f"{name}_only_the_m3_zero_hit_uncertainty_is_removed_and_others_are_preserved",
        len(old_uncertainties) == 3
        and len(new_uncertainties) == 2
        and new_uncertainties == old_uncertainties[1:]
        and removed["id"] == "sem-curve-unresolved-001"
        and removed["measure"] == 3
        and "admits 0 vertically proximate events" in removed["reason"],
        {"removed": removed, "remaining": [item["id"] for item in new_uncertainties]},
    )

    raw = read(AFTER / "raw-evidence" / f"{name}.raw-adaptive.json")
    curves = [row for row in raw if row.get("cls") == "curve"]
    target_rows = [
        row for row in curves
        if abs(row["conf"] - case["conf"]) < 1e-9
        and row["xyxy"] == case["curve"]
    ]
    image = (AFTER / "raw-evidence" / f"{name}.normalized.png").read_bytes()
    width, height = struct.unpack(">II", image[16:24])
    prior_image = (
        HERE
        / "artifacts/after-slice22/raw-evidence"
        / f"{name}.normalized.png"
    ).read_bytes()
    check(
        f"{name}_raw_capture_has_expected_curve_and_same_2380x{height}_image",
        len(curves) == case["curve_count"]
        and len(target_rows) == 1
        and target_rows[0]["xyxy"] == case["curve"]
        and width == 2380 and image == prior_image,
        {
            "image": [width, height],
            "curve_count": len(curves),
            "curve_conf": target_rows[0]["conf"],
        },
    )
    curve = target_rows[0]["xyxy"]
    expected_bbox = [
        round(value, 6) for value in (
            curve[0] / width, curve[1] / height,
            curve[2] / width, curve[3] / height,
        )
    ]
    check(
        f"{name}_old_sem_curve_unresolved_bbox_equals_raw_curve_normalized_box",
        removed["bbox"] == expected_bbox,
        {"normalized_bbox": expected_bbox},
    )

    horizontal = []
    vertical = []
    for measure_index, measure in enumerate(old_doc["measures"]):
        for event in measure["events"]:
            box = event["bbox"]
            x0, y0 = box[0] * width, box[1] * height
            x1, y1 = box[2] * width, box[3] * height
            if x1 > curve[0] - 12.0 and x0 < curve[2] + 12.0:
                horizontal.append((measure_index + 1, event["id"]))
                if y1 >= curve[1] - 8.0 and y0 <= curve[3] + 8.0:
                    vertical.append(event["id"])
    check(
        f"{name}_zero_vertical_hits_and_exactly_three_horizontal_columns_in_m3",
        horizontal == [(3, event_id) for event_id in case["ids"]]
        and vertical == [],
        {"horizontal": horizontal, "vertical_hits": vertical},
    )

    triple = [old_by_id[event_id] for event_id in case["ids"]]
    pitch_names = [event["step"] + str(event["octave"]) for event in triple]
    onsets = [Fraction(event["onset"]) for event in triple]
    durations = [Fraction(event["duration"]) for event in triple]
    centers = [
        (event["bbox"][0] + event["bbox"][2]) * width / 2.0 for event in triple
    ]
    box_widths = [
        (event["bbox"][2] - event["bbox"][0]) * width for event in triple
    ]
    boxes = [
        [
            event["bbox"][0] * width, event["bbox"][1] * height,
            event["bbox"][2] * width, event["bbox"][3] * height,
        ]
        for event in triple
    ]
    expected_onsets = {
        "p003-s01": [Fraction("1"), Fraction("9/8"), Fraction("5/4")],
        "p004-s04": [Fraction("11/8"), Fraction("3/2"), Fraction("13/8")],
    }[name]
    check(
        f"{name}_three_ordered_concrete_single_voice_notes_are_not_a_same_pitch_tie",
        all(
            event["kind"] == "note" and not event["rest"] and not event["grace"]
            for event in triple
        )
        and all(
            event["voice"] == "1" and event["tie"] is None for event in triple
        )
        and [event["type"] for event in triple] == ["32nd", "32nd", "16th"]
        and [event["duration"] for event in triple] == ["1/8", "1/8", "1/4"]
        and onsets == expected_onsets
        and all(duration > 0 for duration in durations)
        and len(set(onsets)) == 3
        and pitch_names[0] != pitch_names[1]
        and centers[0] < centers[1] < centers[2],
        {"pitches": pitch_names, "onsets": [str(value) for value in onsets]},
    )

    attached = [
        box[0] <= curve[2] + 2.0 and box[2] >= curve[0] - 2.0 for box in boxes
    ]
    curve_width = curve[2] - curve[0]
    combined_first_two_width = box_widths[0] + box_widths[1]
    clearance = min(box[1] for box in boxes) - curve[3]
    check(
        f"{name}_raw_box_attaches_exactly_first_two_boxes_not_third_and_is_not_oversized",
        attached == [True, True, False]
        and curve_width <= combined_first_two_width
        and clearance > 8.0,
        {
            "attached_within_2px": attached,
            "curve_width": round(curve_width, 6),
            "first_two_box_widths": round(combined_first_two_width, 6),
            "min_clearance_px": round(clearance, 6),
        },
    )

    beam_rows = [
        row["xyxy"] for row in raw
        if row.get("cls") == "beam"
        and row["xyxy"][0] <= boxes[0][2]
        and row["xyxy"][2] >= boxes[1][0]
        and row["xyxy"][3] > curve[3]
    ]
    check(
        f"{name}_one_raw_beam_spans_the_two_selected_boxes_and_extends_below_arc",
        beam_rows == [case["beam"]],
        {"beam_rows": beam_rows},
    )

    manifest = read(AFTER / "raw-evidence" / f"{case['page']}.manifest.json")
    manifest_system = next(
        system for system in manifest["systems"]
        if system["system_id"] == name
    )
    check(
        f"{name}_manifest_and_both_outputs_bind_the_same_real_crop_sha",
        old_doc["crop_sha256"] == new_doc["crop_sha256"]
        == manifest_system["crop_sha256"],
        {"crop_sha256": new_doc["crop_sha256"]},
    )

    independent_geometry[name] = {
        "image": [width, height],
        "curve_xyxy": curve,
        "curve_conf": target_rows[0]["conf"],
        "horizontal_columns": horizontal,
        "vertical_hits": vertical,
        "pitches": pitch_names,
        "onsets": [str(value) for value in onsets],
        "centres": centers,
        "box_widths": box_widths,
        "curve_width": curve_width,
        "combined_first_two_box_width": combined_first_two_width,
        "attached_within_2px": attached,
        "centre_coverage_outer_three": curve_width / (centers[2] - centers[0]),
        "centre_coverage_selected_pair": curve_width / (centers[1] - centers[0]),
        "min_clearance_px": clearance,
        "spanning_beams": beam_rows,
    }
    real_delta[name] = {
        "event_deltas": event_deltas,
        "removed_uncertainty": removed,
        "warning_added": case["warning_added"],
    }

worker_identity = read(AFTER / "logs/worker-identity.json")
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_text = (
    ROOT
    / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
).read_text(encoding="utf-8")
old_summary = read(HERE / "artifacts/after-slice30/validation-summary.json")
check(
    "final_source_identity_is_in_worker_log_lock_and_app_and_old_summary_names_previous",
    worker_identity["source_sha256"] == NEW == lock["source_sha256"]
    and f'sourceSha256 = "{NEW}"' in host_text
    and old_summary["source_identity_after"] == OLD
    and worker_identity["weights_sha256"] == old_summary["weights_sha256"]
    and worker_identity["params_hash"] == old_summary["params_hash"],
    {"before": OLD, "after": NEW},
)

python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
python_count = int(re.search(r"Ran (\d+) tests", python_log).group(1))
check(
    "full_python_suite_is_78_tests_ok",
    python_count == 78 and "\nOK\n" in python_log and "FAILED" not in python_log,
    {"tests": python_count},
)


def junit_counts(directory: Path):
    files = list(directory.glob("TEST-*.xml"))
    totals = Counter()
    for file in files:
        root = ET.parse(file).getroot()
        for key in ("tests", "failures", "errors", "skipped"):
            totals[key] += int(root.attrib.get(key, 0))
    return len(files), dict(totals)


app_files, app = junit_counts(ROOT / "ios/app/build/test-results/jvmTest")
cli_files, cli = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check(
    "final_app_jvm_897_cli_29_all_pass_and_ios_simulator_target_compiles",
    app_files == 112
    and app == {"tests": 897, "failures": 0, "errors": 0, "skipped": 0}
    and cli_files == 8
    and cli == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0}
    and "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
    {"app": app, "cli": cli},
)

real_input_test_text = (
    ROOT
    / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/"
    "NewRecognitionRealInputTest.kt"
).read_text(encoding="utf-8")
check(
    "real_input_jvm_regression_covers_both_archived_outputs",
    "realShortHighPairSlursEnterProofreadingScore" in real_input_test_text
    and "artifacts/after-slice31/results/p003/p003-s01.json"
    in real_input_test_text
    and "artifacts/after-slice31/results/p004/p004-s04.json"
    in real_input_test_text,
)

report = {
    "schema_version": "d053-two-of-three-slur-audit/1",
    "scope": (
        "D-053 slice 31: two real short high raw arcs attach to the first "
        "two boxes of a three-column group; no acceptance claim"
    ),
    "acceptance_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "checks_total": len(checks),
    "checks_passed": sum(1 for item in checks if item["pass"]),
    "all_checks_pass": all(item["pass"] for item in checks),
    "checks": checks,
    "real_delta": real_delta,
    "byte_identical_prior_outputs": len(identical),
    "independent_geometry": independent_geometry,
    "artifact_sha256": {
        name: {
            "normalized_png": sha(
                AFTER / "raw-evidence" / f"{name}.normalized.png"
            ),
            "raw_adaptive": sha(
                AFTER / "raw-evidence" / f"{name}.raw-adaptive.json"
            ),
            "result": sha(AFTER / "results" / name.split("-")[0] / f"{name}.json"),
        }
        for name in ("p003-s01", "p004-s04")
    },
}
out = HERE / "artifacts/after-slice31/audit-two-of-three-slur-slice.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({
    "checks_passed": report["checks_passed"],
    "checks_total": report["checks_total"],
    "all_checks_pass": report["all_checks_pass"],
    "output": str(out),
}, ensure_ascii=False))
if not report["all_checks_pass"]:
    raise SystemExit(1)
