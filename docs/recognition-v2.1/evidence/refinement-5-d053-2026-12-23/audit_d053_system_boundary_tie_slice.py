#!/usr/bin/env python3
"""Independent audit for D-053 slice 32 (two same-page system-boundary ties).

This audit does not import the semantic producer.  It rereads archived raw
detector rows, normalized image headers, LineResult outputs before/after,
run logs, JUnit reports and identity locks, then independently recomputes
the boundary geometry and checks the exact deltas.  It never claims D-053
acceptance or either product hard metric.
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
AFTER = HERE / "artifacts/after-slice32"
PREVIOUS = HERE / "artifacts/after-slice31"
OLD = "d56f4029449da3ad2950c230ca13a2b2488cffa2c583bf6e6a50939d6bc2a1ad"
NEW = "e7c9eb6047d399cd7b025eb08b2ecfed5dd9d935194fe720f56d6253c69759da"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
OUTGOING_PHRASE = "leaves the system at the right boundary"
INCOMING_PHRASE = "enters the first measure from the left"

OUTGOING = [
    {
        "system": "p005-s01",
        "relative": "p005/p005-s01.json",
        "curve": [2010.1, 228.7, 2362.7, 245.2],
        "conf": 0.98,
        "image": [2380, 340],
        "measure": 4,
        "event": "n042",
        "pitch": ("A", 0, 3),
        "duration": "2",
        "type": "half",
        "gap_after_head": 0.19952,
        "events": 46,
        "curve_count": 3,
        "old_hit_phrase": "admits 1 vertically proximate events",
    },
    {
        "system": "p005-s03",
        "relative": "p005/p005-s03.json",
        "curve": [1977.6, 205.3, 2359.6, 226.8],
        "conf": 0.974,
        "image": [2380, 267],
        "measure": 5,
        "event": "n031",
        "pitch": ("A", 0, 3),
        "duration": "2",
        "type": "half",
        "gap_after_head": 12.40068,
        "events": 35,
        "curve_count": 2,
        "old_hit_phrase": "admits 0 vertically proximate events",
    },
]
INCOMING = [
    {
        "system": "p005-s02",
        "relative": "p005/p005-s02.json",
        "curve": [100.9, 163.2, 170.1, 174.3],
        "conf": 0.99,
        "image": [2380, 251],
        "measure": 1,
        "event": "n002",
        "pitch": ("A", 0, 3),
        "duration": "2",
        "type": "half",
        "events": 32,
        "left": "p005-s01",
    },
    {
        "system": "p005-s04",
        "relative": "p005/p005-s04.json",
        "curve": [100.6, 186.2, 171.0, 196.2],
        "conf": 0.989,
        "image": [2380, 293],
        "measure": 1,
        "event": "n002",
        "pitch": ("A", 0, 3),
        "duration": "2",
        "type": "half",
        "events": 29,
        "left": "p005-s03",
    },
]


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def event_vertical_band(curve, event, height):
    box = event["bbox"]
    return (
        box[3] * height >= curve[1] - 8.0
        and box[1] * height <= curve[3] + 8.0
    )


def complete_measure_end(measure):
    ends = []
    for event in measure["events"]:
        if event.get("grace"):
            continue
        onset, duration = event.get("onset"), event.get("duration")
        if not isinstance(onset, str) or not isinstance(duration, str):
            return None
        try:
            start, length = Fraction(onset), Fraction(duration)
        except (ValueError, ZeroDivisionError):
            return None
        if start < 0 or length <= 0:
            return None
        ends.append(start + length)
    return max(ends) if ends else None


checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


old_results = PREVIOUS / "results"
old_files = sorted(
    path.relative_to(old_results).as_posix()
    for path in old_results.rglob("*.json")
)
new_files = sorted(
    path.relative_to(AFTER / "results").as_posix()
    for path in (AFTER / "results").rglob("*.json")
)
check(
    "25_real_line_result_files_and_prior_set_are_complete",
    len(old_files) == 25 and new_files == old_files,
    {"count": len(new_files)},
)

before_files = sorted(
    path.relative_to(AFTER / "before").as_posix()
    for path in (AFTER / "before").rglob("*.json")
)
check(
    "archived_before_is_byte_identical_to_slice31_real_results",
    before_files == old_files
    and all(
        (AFTER / "before" / rel).read_bytes()
        == (old_results / rel).read_bytes()
        for rel in old_files
    ),
)

log_keys = {
    "p000": "p000",
    "p001": "r5-p001",
    "p002": "p002",
    "p003": "p003",
    "p004": "p004",
    "p005": "p005",
    "d050": "d050",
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
    stdout_ok = stdout_ok and run["weights_sha256"] == WEIGHTS
    stdout_ok = stdout_ok and run["params_hash"] == PARAMS
    stdout_ok = stdout_ok and run["systems_recognized"] == len(run["systems"])
    for record in run["systems"]:
        path = AFTER / "results" / subdir / f"{record['system_id']}.json"
        doc = read(path)
        stdout_ok = stdout_ok and sha(path) == record["result_sha256"]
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
    "23_real_outputs_are_byte_identical_and_only_p005_s01_p005_s03_changed",
    len(identical) == 23
    and changed == ["p005/p005-s01.json", "p005/p005-s03.json"],
    {"byte_identical": len(identical), "changed": changed},
)

outgoing_geometry = {}
real_delta = {}
curves_by_system = {}
events_by_system = {}
for case in OUTGOING:
    name = case["system"]
    rel = case["relative"]
    old_doc = read(old_results / rel)
    new_doc = read(AFTER / "results" / rel)
    old_events = [event for measure in old_doc["measures"] for event in measure["events"]]
    new_events = [event for measure in new_doc["measures"] for event in measure["events"]]
    old_by_id = {event["id"]: event for event in old_events}
    new_by_id = {event["id"]: event for event in new_events}
    events_by_system[name] = new_by_id
    old_measure = old_doc["measures"][case["measure"] - 1]
    new_measure = new_doc["measures"][case["measure"] - 1]
    old_unc = [
        item for item in old_doc["uncertainties"]
        if item["id"].startswith("sem-curve-unresolved-")
    ]
    new_unc = [
        item for item in new_doc["uncertainties"]
        if item["id"].startswith("sem-curve-unresolved-")
    ]
    old_other_unc = [
        item for item in old_doc["uncertainties"]
        if not item["id"].startswith("sem-curve-unresolved-")
    ]
    new_other_unc = [
        item for item in new_doc["uncertainties"]
        if not item["id"].startswith("sem-curve-unresolved-")
    ]
    check(
        f"{name}_only_last_measure_curve_uncertainty_changes_and_every_event_is_preserved",
        all(
            old_doc[key] == new_doc[key]
            for key in old_doc
            if key not in ("measures", "uncertainties")
        )
        and old_doc["measures"] == new_doc["measures"]
        and len(old_events) == len(new_events) == case["events"]
        and len(old_doc["measures"]) == len(new_doc["measures"])
        and len(old_unc) == len(new_unc) == 1
        and old_other_unc == new_other_unc
        and old_unc[0]["id"] == new_unc[0]["id"] == "sem-curve-unresolved-001"
        and old_unc[0]["measure"] == new_unc[0]["measure"] == case["measure"]
        and old_unc[0]["bbox"] == new_unc[0]["bbox"]
        and old_unc[0]["kind"] == new_unc[0]["kind"] == "missing_evidence"
        and old_unc[0]["event_id"] is None
        and new_unc[0]["event_id"] == case["event"]
        and case["old_hit_phrase"] in old_unc[0]["reason"]
        and f"pitched note {case['event']}" in new_unc[0]["reason"]
        and OUTGOING_PHRASE in new_unc[0]["reason"]
        and "not asserted as a slur or tie" in new_unc[0]["reason"],
        {
            "events": len(new_events),
            "measure": case["measure"],
            "before": old_unc[0],
            "after": new_unc[0],
        },
    )
    event = new_by_id[case["event"]]
    check(
        f"{name}_named_endpoint_is_the_one_complete_pitched_voice2_note_without_relation",
        event["kind"] == "note"
        and not event["rest"]
        and not event["grace"]
        and (event["step"], event["alter"], event["octave"]) == case["pitch"]
        and event["voice"] == "2"
        and event["onset"] == "0"
        and event["duration"] == case["duration"]
        and event["type"] == case["type"]
        and event["tie"] is None
        and event["slur"] is None,
        {
            "pitch": [event["step"], event["alter"], event["octave"]],
            "voice": event["voice"],
            "onset": event["onset"],
            "duration": event["duration"],
            "type": event["type"],
        },
    )

    raw = read(AFTER / "raw-evidence" / f"{name}.raw-adaptive.json")
    curves = [row for row in raw if row.get("cls") == "curve"]
    target_rows = [
        row for row in curves
        if abs(row["conf"] - case["conf"]) < 1e-9
        and row["xyxy"] == case["curve"]
    ]
    image_bytes = (AFTER / "raw-evidence" / f"{name}.normalized.png").read_bytes()
    width, height = struct.unpack(">II", image_bytes[16:24])
    check(
        f"{name}_raw_capture_has_target_curve_and_expected_2380x{case['image'][1]}_image",
        len(curves) == case["curve_count"]
        and len(target_rows) == 1
        and [width, height] == case["image"]
        and image_bytes
        == (HERE / "artifacts/after-slice29/raw-evidence" / f"{name}.normalized.png").read_bytes(),
        {
            "image": [width, height],
            "curve_count": len(curves),
            "curve_conf": target_rows[0]["conf"],
        },
    )
    curve = target_rows[0]["xyxy"]
    curves_by_system[name] = curve
    measure_boxes = sorted(
        [row["xyxy"] for row in raw if row.get("cls") == "measure"],
        key=lambda box: (box[0], box[2]),
    )
    measure_count = len(new_doc["measures"])
    last_box = measure_boxes[-1] if len(measure_boxes) == measure_count else None
    check(
        f"{name}_curve_is_below_last_measure_frame_and_reaches_right_boundary",
        last_box is not None
        and curve[1] > last_box[3]
        and curve[2] >= last_box[2] - 4.0
        and curve[0] >= last_box[0],
        {
            "last_measure_box": last_box,
            "right_boundary_gap_px": (
                round(last_box[2] - curve[2], 6) if last_box else None
            ),
        },
    )
    vertical_all = [
        item["id"]
        for item in new_measure["events"]
        if event_vertical_band(curve, item, height)
    ]
    check(
        f"{name}_single_vertical_note_in_the_last_measure_is_{case['event']}",
        vertical_all == [case["event"]],
        {"vertical_hits_in_last_measure": vertical_all},
    )
    measure_end = complete_measure_end(new_measure)
    onset = Fraction(event["onset"])
    duration = Fraction(event["duration"])
    check(
        f"{name}_named_note_fills_the_completed_last_measure_clock",
        measure_end is not None
        and onset + duration == measure_end
        and onset == 0
        and duration > 0,
        {"measure_end": str(measure_end), "note_end": str(onset + duration)},
    )
    note_box = [
        event["bbox"][0] * width,
        event["bbox"][1] * height,
        event["bbox"][2] * width,
        event["bbox"][3] * height,
    ]
    gap = curve[0] - note_box[2]
    check(
        f"{name}_raw_curve_begins_0_to_14px_after_named_note_right_edge",
        abs(gap - case["gap_after_head"]) < 1e-6
        and -2.0 <= gap <= 14.0,
        {"curve_start_minus_note_box_right_px": round(gap, 6)},
    )
    normalized_bbox = [
        round(curve[0] / width, 6),
        round(curve[1] / height, 6),
        round(curve[2] / width, 6),
        round(curve[3] / height, 6),
    ]
    manifest = read(AFTER / "raw-evidence/p005.manifest.json")
    manifest_system = next(
        item for item in manifest["systems"] if item["system_id"] == name
    )
    check(
        f"{name}_manifest_and_both_outputs_bind_one_real_crop_and_curve_bbox",
        old_doc["crop_sha256"] == new_doc["crop_sha256"] == manifest_system["crop_sha256"]
        and normalized_bbox == new_unc[0]["bbox"],
        {"crop_sha256": new_doc["crop_sha256"], "normalized_bbox": normalized_bbox},
    )
    outgoing_geometry[name] = {
        "image": [width, height],
        "curve_xyxy": curve,
        "curve_conf": target_rows[0]["conf"],
        "last_measure_box": last_box,
        "vertical_hits_in_last_measure": vertical_all,
        "note_box_px": note_box,
        "curve_start_minus_note_box_right_px": round(gap, 6),
        "measure_end": str(measure_end),
        "note_end": str(onset + duration),
    }
    real_delta[name] = {"before": old_unc[0], "after": new_unc[0]}

incoming_geometry = {}
for case in INCOMING:
    name = case["system"]
    rel = case["relative"]
    old_doc = read(old_results / rel)
    new_doc = read(AFTER / "results" / rel)
    replacement_notices = [
        item for item in new_doc["uncertainties"]
        if item.get("event_id") == case["event"]
        and INCOMING_PHRASE in item["reason"]
    ]
    check(
        f"{name}_incoming_output_is_byte_identical_and_keeps_real_open_hint",
        (old_results / rel).read_bytes() == (AFTER / "results" / rel).read_bytes()
        and len(replacement_notices) == 1
        and replacement_notices[0]["measure"] == 1,
    )
    raw = read(AFTER / "raw-evidence" / f"{name}.raw-adaptive.json")
    target_rows = [
        row for row in raw
        if row.get("cls") == "curve"
        and abs(row["conf"] - case["conf"]) < 1e-9
        and row["xyxy"] == case["curve"]
    ]
    image_bytes = (AFTER / "raw-evidence" / f"{name}.normalized.png").read_bytes()
    width, height = struct.unpack(">II", image_bytes[16:24])
    measure = new_doc["measures"][0]
    event = next(item for item in measure["events"] if item["id"] == case["event"])
    box = event["bbox"]
    vertical_all = [
        item["id"]
        for item in measure["events"]
        if event_vertical_band(case["curve"], item, height)
    ]
    check(
        f"{name}_single_vertical_first_measure_note_is_{case['event']}_with_expected_pitch_voice_clock",
        len(target_rows) == 1
        and [width, height] == case["image"]
        and vertical_all == [case["event"]]
        and (event["step"], event["alter"], event["octave"]) == case["pitch"]
        and event["voice"] == "2"
        and event["onset"] == "0"
        and event["duration"] == case["duration"]
        and event["type"] == case["type"]
        and event["tie"] is None
        and event["slur"] is None,
        {
            "image": [width, height],
            "vertical_hits_in_first_measure": vertical_all,
            "pitch": [event["step"], event["alter"], event["octave"]],
            "voice": event["voice"],
            "onset": event["onset"],
            "duration": event["duration"],
        },
    )
    check(
        f"{name}_incoming_curve_enters_from_left_and_ends_at_the_same_note_column",
        case["curve"][0] < box[0] * width
        and case["curve"][2] <= box[2] * width + 12.0
        and case["curve"][2] > box[0] * width,
        {
            "note_x0_px": round(box[0] * width, 6),
            "note_x1_px": round(box[2] * width, 6),
            "curve_x0_x2": [case["curve"][0], case["curve"][2]],
        },
    )
    counterpart = events_by_system[case["left"]]
    left_event = counterpart[{"p005-s01": "n042", "p005-s03": "n031"}[case["left"]]]
    check(
        f"{name}_pairs_with_{case['left']}_by_same_written_pitch_concrete_voice_and_half_clock",
        (left_event["step"], left_event["alter"], left_event["octave"])
        == (event["step"], event["alter"], event["octave"])
        == case["pitch"]
        and left_event["voice"] == event["voice"] == "2"
        and left_event["duration"] == event["duration"] == "2"
        and left_event["type"] == event["type"] == "half"
        and left_event["onset"] == "0"
        and event["onset"] == "0",
        {
            "left": case["left"],
            "right": name,
            "pitch": [event["step"], event["alter"], event["octave"]],
            "voice": event["voice"],
        },
    )
    manifest = read(AFTER / "raw-evidence/p005.manifest.json")
    manifest_system = next(
        item for item in manifest["systems"] if item["system_id"] == name
    )
    check(
        f"{name}_manifest_and_output_bind_one_real_crop",
        old_doc["crop_sha256"] == new_doc["crop_sha256"] == manifest_system["crop_sha256"],
        {"crop_sha256": new_doc["crop_sha256"]},
    )
    incoming_geometry[name] = {
        "image": [width, height],
        "curve_xyxy": case["curve"],
        "curve_conf": case["conf"],
        "vertical_hits_in_first_measure": vertical_all,
        "pitch": [event["step"], event["alter"], event["octave"]],
        "voice": event["voice"],
        "onset": event["onset"],
        "duration": event["duration"],
    }

p005_prefix = AFTER / "results/p005"
open_hints = []
for path in sorted(p005_prefix.glob("*.json")):
    doc = read(path)
    for uncertainty in doc["uncertainties"]:
        reason = uncertainty["reason"]
        if OUTGOING_PHRASE in reason:
            open_hints.append((path.stem, uncertainty["measure"], uncertainty["event_id"], "out"))
        elif INCOMING_PHRASE in reason:
            open_hints.append((path.stem, uncertainty["measure"], uncertainty["event_id"], "in"))
check(
    "p005_has_exactly_two_outgoing_and_two_incoming_boundary_hints_and_no_python_tie",
    open_hints == [
        ("p005-s01", 4, "n042", "out"),
        ("p005-s02", 1, "n002", "in"),
        ("p005-s03", 5, "n031", "out"),
        ("p005-s04", 1, "n002", "in"),
    ]
    and all(
        event["tie"] is None and event["slur"] is None
        for event_id in ("n042", "n031", "n002")
        for system in ("p005-s01", "p005-s03", "p005-s02", "p005-s04")
        for event in [events_by_system.get(system, {}).get(event_id)]
        if event is not None
    ),
    open_hints,
)

s04_doc = read(AFTER / "results/p005/p005-s04.json")
s04_high = [
    item for item in s04_doc["uncertainties"]
    if item["id"] == "sem-curve-unresolved-002"
]
check(
    "p005_s04_high_last_arc_stays_unresolved_beside_the_two_real_incoming_notes",
    len(s04_high) == 1
    and s04_high[0]["event_id"] is None
    and "admits 1 vertically proximate events" in s04_high[0]["reason"],
    s04_high,
)

copied_names = [
    "p005.manifest.json",
    "p005-s01.normalized.png", "p005-s01.raw-adaptive.json",
    "p005-s02.normalized.png", "p005-s02.raw-adaptive.json",
    "p005-s03.normalized.png", "p005-s03.raw-adaptive.json",
    "p005-s04.normalized.png", "p005-s04.raw-adaptive.json",
]
check(
    "archived_raw_evidence_is_byte_identical_to_slice29_real_capture",
    all(
        (AFTER / "raw-evidence" / name).read_bytes()
        == (HERE / "artifacts/after-slice29/raw-evidence" / name).read_bytes()
        for name in copied_names
    ),
)

worker_identity = read(AFTER / "logs/worker-identity.json")
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_text = (
    ROOT
    / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
).read_text(encoding="utf-8")
old_summary = read(PREVIOUS / "validation-summary.json")
check(
    "final_source_identity_is_in_worker_log_lock_and_app_and_previous_summary_names_old",
    worker_identity["source_sha256"] == NEW == lock["source_sha256"]
    and f'sourceSha256 = "{NEW}"' in host_text
    and old_summary["source_identity_after"] == OLD
    and worker_identity["weights_sha256"] == old_summary["weights_sha256"] == WEIGHTS
    and worker_identity["params_hash"] == old_summary["params_hash"] == PARAMS,
    {"before": OLD, "after": NEW},
)

python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
python_count = int(re.search(r"Ran (\d+) tests", python_log).group(1))
check(
    "full_python_suite_is_79_tests_ok",
    python_count == 79 and "\nOK\n" in python_log and "FAILED" not in python_log,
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


def passed_case(directory: Path, classname: str, name: str) -> bool:
    for file in directory.glob("TEST-*.xml"):
        root = ET.parse(file).getroot()
        for case in root.iter("testcase"):
            if case.attrib.get("classname") == classname and case.attrib.get("name") == name:
                return not any(
                    child.tag in ("failure", "error", "skipped") for child in case
                )
    return False


app_files, app = junit_counts(ROOT / "ios/app/build/test-results/jvmTest")
cli_files, cli = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check(
    "final_app_jvm_899_cli_29_all_pass_and_ios_simulator_target_compiles",
    app_files == 112
    and app == {"tests": 899, "failures": 0, "errors": 0, "skipped": 0}
    and cli_files == 8
    and cli == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0}
    and "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
    {"app": app, "cli": cli},
)
check(
    "junit_records_new_same_page_tie_unit_and_real_input_tests_as_passed",
    passed_case(
        ROOT / "ios/app/build/test-results/jvmTest",
        "com.guitarscore.app.OmrCrossPageTiesTest",
        "adjacentSystemsOnOnePagePairOnceOnlyWithUniqueReversedBoundaryEvidence[jvm]",
    )
    and passed_case(
        ROOT / "ios/app/build/test-results/jvmTest",
        "com.guitarscore.app.omr.NewRecognitionRealInputTest",
        "realP005FourSystemsPairTwoSamePageBoundaryTiesWithoutLeakingInnerHints[jvm]",
    ),
)

resolver_text = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrCrossPageTies.kt"
).read_text(encoding="utf-8")
adapter_text = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/NewRecognitionAdapter.kt"
).read_text(encoding="utf-8")
real_test_text = (
    ROOT
    / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/"
    "NewRecognitionRealInputTest.kt"
).read_text(encoding="utf-8")
check(
    "app_wires_same_page_resolver_before_page_cache_and_real_test_reads_archived_slice32",
    "SYSTEM_TIE_GROUP_PREFIX = \"xsys-tie-\"" in resolver_text
    and "fun resolveWithinPage(" in resolver_text
    and "resolveWithinPage(" in adapter_text
    and "artifacts/after-slice32/results/p005" in real_test_text
    and "realP005FourSystemsPairTwoSamePageBoundaryTiesWithoutLeakingInnerHints"
    in real_test_text,
)

report = {
    "schema_version": "d053-system-boundary-tie-audit/1",
    "scope": (
        "D-053 slice 32: two real same-page adjacent-system low A3 ties; "
        "only outgoing boundary naming changes, pairing is tested in the app; "
        "no acceptance claim"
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
    "changed_systems": changed,
    "outgoing_geometry": outgoing_geometry,
    "incoming_geometry": incoming_geometry,
    "boundary_hints": open_hints,
    "artifact_sha256": {
        name: {
            "normalized_png": sha(AFTER / "raw-evidence" / f"{name}.normalized.png"),
            "raw_adaptive": sha(AFTER / "raw-evidence" / f"{name}.raw-adaptive.json"),
            "result": sha(AFTER / "results/p005" / f"{name}.json"),
        }
        for name in ("p005-s01", "p005-s02", "p005-s03", "p005-s04")
    },
}
out = AFTER / "audit-system-boundary-tie-slice.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({
    "checks_passed": report["checks_passed"],
    "checks_total": report["checks_total"],
    "all_checks_pass": report["all_checks_pass"],
    "output": str(out),
}, ensure_ascii=False))
if not report["all_checks_pass"]:
    raise SystemExit(1)
