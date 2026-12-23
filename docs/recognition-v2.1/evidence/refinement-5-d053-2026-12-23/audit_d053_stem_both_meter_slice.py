#!/usr/bin/env python3
"""Independent audit for D-053 slice 36 (stem=both two-bar notes and derived 2/4).

This script does not import the semantic producer. It rereads archived raw
detector rows, independently decodes the normalized grayscale PNG, compares
the prior and current real LineResult outputs, and checks the real-run logs,
strict schema, JUnit XML and identity locks. It makes no D-053 acceptance or
G-A/G-B claim.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
import math
from pathlib import Path
import struct
import xml.etree.ElementTree as ET
import zlib

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice36"
BEFORE = HERE / "artifacts/after-slice35/results"
OLD = "4765005a5a0f9508fa0041056e426248714196331b9ba66b002c785241023561"
NEW = "6fdbcfd43ede9349800e908129407adad43a324a33cc3cae2621a7242cb0809c"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
BEAM_WARNING = "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd"
TIME_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def events(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def by_id(doc):
    return {event["id"]: event for event in events(doc)}


def load_gray_png(path: Path):
    """Decode one non-interlaced 8-bit grayscale PNG with the stdlib only."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG")
    offset = 8
    width = height = None
    compressed = bytearray()
    while offset < len(data):
        length = struct.unpack(">I", data[offset:offset + 4])[0]
        kind = data[offset + 4:offset + 8]
        payload = data[offset + 8:offset + 8 + length]
        offset += 12 + length
        if kind == b"IHDR":
            width, height, depth, color, comp, filt, interlace = struct.unpack(">IIBBBBB", payload)
            if (depth, color, comp, filt, interlace) != (8, 0, 0, 0, 0):
                raise ValueError("audit decoder expects non-interlaced 8-bit grayscale PNG")
        elif kind == b"IDAT":
            compressed.extend(payload)
        elif kind == b"IEND":
            break
    raw = zlib.decompress(bytes(compressed))
    if width is None or height is None or len(raw) != height * (width + 1):
        raise ValueError("unexpected PNG payload size")
    out = bytearray()
    previous = bytearray(width)
    for y in range(height):
        start = y * (width + 1)
        mode = raw[start]
        row = bytearray(raw[start + 1:start + 1 + width])
        if mode == 1:
            for x in range(1, width):
                row[x] = (row[x] + row[x - 1]) & 255
        elif mode == 2:
            for x in range(width):
                row[x] = (row[x] + previous[x]) & 255
        elif mode == 3:
            for x in range(width):
                left = row[x - 1] if x else 0
                row[x] = (row[x] + ((left + previous[x]) // 2)) & 255
        elif mode == 4:
            for x in range(width):
                left = row[x - 1] if x else 0
                up = previous[x]
                upper_left = previous[x - 1] if x else 0
                p = left + up - upper_left
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - upper_left)
                predictor = left if pa <= pb and pa <= pc else (
                    up if pb <= pc else upper_left
                )
                row[x] = (row[x] + predictor) & 255
        elif mode != 0:
            raise ValueError(f"unsupported PNG filter {mode}")
        out.extend(row)
        previous = row
    return width, height, bytes(out)


def max_measure_end(doc, measure_index):
    ends = [
        Fraction(event["onset"]) + Fraction(event["duration"])
        for event in doc["measures"][measure_index]["events"]
        if isinstance(event.get("onset"), str)
        and isinstance(event.get("duration"), str)
        and not event.get("grace")
    ]
    return max(ends) if ends else None


# ---------------------------------------------------------------------------
# Outputs, strict schema, identities, real-run logs and test evidence.
# ---------------------------------------------------------------------------
old_files = sorted(p.relative_to(BEFORE).as_posix() for p in BEFORE.rglob("*.json"))
new_files = sorted(
    p.relative_to(AFTER / "results").as_posix()
    for p in (AFTER / "results").rglob("*.json")
)
identical = sorted(
    rel for rel in new_files
    if rel in old_files and (BEFORE / rel).read_bytes() == (AFTER / "results" / rel).read_bytes()
)
changed = sorted(set(new_files) - set(identical))
expected_changed = [
    "p002/p002-s01.json",
    "p002/p002-s02.json",
    "p003/p003-s01.json",
    "p004/p004-s04.json",
    "p005/p005-s01.json",
]
check(
    "24_of_29_prior_real_outputs_byte_identical_and_exact_five_changed",
    len(old_files) == 29 and len(new_files) == 29
    and len(identical) == 24 and changed == expected_changed,
    {"byte_identical": len(identical), "changed": changed},
)

schema = read(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
validator = jsonschema.Draft202012Validator(schema)
schema_errors = {}
for rel in new_files:
    errors = list(validator.iter_errors(read(AFTER / "results" / rel)))
    if errors:
        schema_errors[rel] = [error.message for error in errors]
check(
    "29_of_29_real_outputs_pass_strict_line_result_1_1_schema",
    not schema_errors and len(new_files) == 29,
    {"valid": len(new_files) - len(schema_errors), "total": len(new_files)},
)

run_names = ["p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"]
bound_ok = True
bound_records = 0
for name in run_names:
    bound_ok = bound_ok and (AFTER / "logs" / f"{name}.exit").read_text().strip() == "0"
    bound_ok = bound_ok and (AFTER / "logs" / f"{name}.stderr").stat().st_size == 0
    run = read(AFTER / "logs" / f"{name}.stdout")
    bound_ok = bound_ok and run["source_sha256"] == NEW
    bound_ok = bound_ok and run["weights_sha256"] == WEIGHTS
    bound_ok = bound_ok and run["params_hash"] == PARAMS
    bound_ok = bound_ok and run["systems_recognized"] == len(run["systems"])
    for record in run["systems"]:
        file = AFTER / "results" / name / f"{record['system_id']}.json"
        doc = read(file)
        bound_ok = bound_ok and sha(file) == record["result_sha256"]
        bound_ok = bound_ok and record["events"] == len(events(doc))
        bound_ok = bound_ok and record["measures"] == len(doc["measures"])
        bound_ok = bound_ok and record["uncertainties"] == len(doc["uncertainties"])
        bound_records += 1
check(
    "8_real_runs_29_systems_exit_zero_empty_stderr_new_identity_and_hash_bound",
    bound_ok and bound_records == 29,
    {"runs": len(run_names), "systems": bound_records, "source_sha256": NEW},
)

lock = read(ROOT / "tools/local-pitch-detector/lock.json")
kotlin = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"
).read_text(encoding="utf-8")
check(
    "identity_lock_and_app_host_match_new_source_and_weights_params_unchanged",
    lock["source_sha256"] == NEW
    and f'sourceSha256 = "{NEW}"' in kotlin
    and lock["weights_sha256"] == WEIGHTS
    and lock["params_hash"] == PARAMS,
    {"source": NEW, "weights": WEIGHTS, "params": PARAMS},
)

python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
test_source = (
    ROOT / "tools/local-pitch-detector/test_semantic_producer.py"
).read_text(encoding="utf-8")
check(
    "python_85_tests_pass_and_include_stem_both_two_bar_positive_and_negative_cases",
    "Ran 85 tests" in python_log and "\nOK\n" in python_log
    and "test_two_visible_beam_bars_reconcile_raw_32nd_to_16th_only" in python_log
    and 'run(stem_dir="both")' in test_source
    and '"both_one_bar": {"bars": 1, "stem_dir": "both"}' in test_source
    and '"both_three_bars": {"bars": 3, "stem_dir": "both"}' in test_source,
    python_log.splitlines()[-1] if python_log.splitlines() else "",
)


def junit_counts(directory: Path):
    files = sorted(directory.glob("*.xml"))
    totals = Counter()
    for path in files:
        root = ET.parse(path).getroot()
        for key in ("tests", "failures", "errors", "skipped"):
            totals[key] += int(root.get(key, 0))
    return len(files), dict(totals)


app_files, app = junit_counts(ROOT / "ios/app/build/test-results/jvmTest")
cli_files, cli = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check(
    "app_jvm_904_cli_29_pass_and_ios_simulator_compile_succeeds",
    app_files == 112
    and app == {"tests": 904, "failures": 0, "errors": 0, "skipped": 0}
    and cli_files == 8
    and cli == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0}
    and "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
    {"app_files": app_files, "app": app, "cli_files": cli_files, "cli": cli},
)

real_input_xml = (
    ROOT / "ios/app/build/test-results/jvmTest/TEST-com.guitarscore.app.omr.NewRecognitionRealInputTest.xml"
).read_text(encoding="utf-8")
real_input_source = (
    ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
).read_text(encoding="utf-8")
test_name = "realP004S04StemBothTwoBarLowNotesDeriveTwoFourForAllMeasures"
real_input_root = ET.fromstring(real_input_xml)
new_testcases = [
    testcase for testcase in real_input_root.iter("testcase")
    if (testcase.get("name") or "").startswith(test_name + "[")
    or testcase.get("name") == test_name
]
new_testcase_passes = (
    len(new_testcases) == 1
    and new_testcases[0].find("failure") is None
    and new_testcases[0].find("error") is None
    and new_testcases[0].find("skipped") is None
)
check(
    "new_real_input_jvm_regression_reads_slice36_and_passes",
    test_name in real_input_source
    and "artifacts/after-slice36/results/p004/p004-s04.json" in real_input_source
    and new_testcase_passes,
)

# ---------------------------------------------------------------------------
# Real raw and normalized pixels for the three targeted p004-s04 notes.
# ---------------------------------------------------------------------------
old_p004 = read(BEFORE / "p004/p004-s04.json")
new_p004 = read(AFTER / "results/p004/p004-s04.json")
raw_path = AFTER / "raw-evidence/p004-s04.raw-adaptive.json"
img_path = AFTER / "raw-evidence/p004-s04.normalized.png"
manifest_path = AFTER / "raw-evidence/p004.manifest.json"
raw = read(raw_path)
gray_width, gray_height, pixels = load_gray_png(img_path)
check(
    "raw_normalized_and_crop_manifest_are_hash_bound_for_p004_s04",
    sha(raw_path) == "beb3ca17c686558a869e58d2810c6affdfa0a723a03363b503386de02d91d004"
    and sha(img_path) == "09603a39bf0d680e0457fb4d277280dfd30165f0fe1af0d78607359bbe199308"
    and (gray_width, gray_height) == (2380, 286)
    and new_p004["crop_sha256"] == "b2e3007063364efe70185085bf9eda22fdbb27664eeee2e88f7150ff59c412a7"
    and read(manifest_path)["systems"][3]["crop_sha256"] == new_p004["crop_sha256"],
    {"raw": sha(raw_path), "normalized": sha(img_path), "size": [gray_width, gray_height]},
)

raw_rows_by_event = {}
for note_id in ("n013", "n024", "n036"):
    event = by_id(new_p004)[note_id]
    matches = []
    for row in raw:
        if row.get("cls") != "note_32nd":
            continue
        x0, y0, x1, y1 = row["xyxy"]
        if (
            abs(x0 - event["bbox"][0] * gray_width) < 1.0
            and abs(y0 - event["bbox"][1] * gray_height) < 1.0
            and abs(row["conf"] - event["confidence"]) < 1e-9
        ):
            matches.append(row)
    check(
        f"{note_id}_maps_to_one_raw_note_32nd",
        len(matches) == 1,
        {"matches": len(matches)},
    )
    raw_rows_by_event[note_id] = matches[0]

beams = [row for row in raw if row.get("cls") == "beam"]
dark_evidence = []
pixel_ok = True
for note_id, row in raw_rows_by_event.items():
    box = row["xyxy"]
    attrs = row.get("attrs") or {}
    x = int(round(box[2]))
    covering = [
        beam for beam in beams
        if beam["xyxy"][0] <= x <= beam["xyxy"][2] and beam["xyxy"][3] < box[1]
    ]
    runs = []
    current = 0
    start = None
    if len(covering) == 1:
        beam = covering[0]["xyxy"]
        for y in range(max(0, int(math.floor(beam[1])) - 1), min(gray_height, int(math.ceil(beam[3])) + 1)):
            dark = sum(1 for xx in range(x - 2, x + 3) if pixels[y * gray_width + xx] < 128) >= 3
            if dark:
                if current == 0:
                    start = y
                current += 1
            elif current:
                runs.append({"first_row": start, "last_row": y - 1, "height_px": current})
                current = 0
        if current:
            runs.append({
                "first_row": start,
                "last_row": min(gray_height, int(math.ceil(beam[3])) + 1) - 1,
                "height_px": current,
            })
    ok = (
        row.get("cls") == "note_32nd"
        and attrs.get("stem_dir") == "both"
        and len(covering) == 1
        and covering[0]["conf"] >= 0.6
        and len(runs) == 2
        and all(run["height_px"] >= 2 for run in runs)
        and all(run["height_px"] <= 12 for run in runs)
    )
    pixel_ok = pixel_ok and ok
    dark_evidence.append({
        "event_id": note_id,
        "raw_bbox": box,
        "raw_confidence": row["conf"],
        "stem_dir": attrs.get("stem_dir"),
        "right_stem_column_x": x,
        "covering_beam_count": len(covering),
        "covering_beam": covering[0]["xyxy"] if len(covering) == 1 else None,
        "dark_runs": runs,
    })
check(
    "three_low_stem_both_raw_32nds_each_have_one_above_beam_and_exactly_two_pixel_bars",
    pixel_ok and len(dark_evidence) == 3
    and [item["right_stem_column_x"] for item in dark_evidence] == [888, 1466, 2043],
    dark_evidence,
)

# ---------------------------------------------------------------------------
# Exact event deltas for p004-s04 and for every other changed system.
# ---------------------------------------------------------------------------
old_by, new_by = by_id(old_p004), by_id(new_p004)
check(
    "p004_s04_keeps_four_measures_46_events_and_same_ids",
    [len(m["events"]) for m in old_p004["measures"]] == [12, 11, 12, 11]
    and [len(m["events"]) for m in new_p004["measures"]] == [12, 11, 12, 11]
    and set(old_by) == set(new_by) and len(new_by) == 46,
    {"event_counts": [12, 11, 12, 11]},
)

changed_fields = Counter()
changed_by_field = {}
for event_id in sorted(new_by):
    before, after = old_by[event_id], new_by[event_id]
    for field in sorted(set(before) | set(after)):
        if before.get(field) != after.get(field):
            changed_fields[field] += 1
            changed_by_field.setdefault(field, []).append(event_id)
check(
    "p004_s04_only_type_duration_and_onset_change",
    dict(changed_fields) == {"type": 3, "duration": 3, "onset": 31}
    and changed_by_field["type"] == ["n013", "n024", "n036"]
    and changed_by_field["duration"] == ["n013", "n024", "n036"],
    dict(changed_fields),
)
check(
    "three_corrected_notes_change_only_32nd_1_8_to_16th_1_4",
    all(
        old_by[note_id]["type"] == "32nd" and old_by[note_id]["duration"] == "1/8"
        and new_by[note_id]["type"] == "16th" and new_by[note_id]["duration"] == "1/4"
        for note_id in ("n013", "n024", "n036")
    ),
)
expected_onset_ids = (
    [f"n{i:03d}" for i in range(14, 24)]
    + [f"n{i:03d}" for i in range(25, 36)]
    + [f"n{i:03d}" for i in range(37, 47)]
)
check(
    "31_later_p004_s04_onsets_move_by_exactly_one_eighth_quarter_note",
    changed_by_field["onset"] == expected_onset_ids
    and all(
        Fraction(new_by[event_id]["onset"]) == Fraction(old_by[event_id]["onset"]) + Fraction(1, 8)
        for event_id in expected_onset_ids
    ),
    {"count": len(expected_onset_ids), "shift_quarters": "1/8"},
)
check(
    "all_four_p004_s04_measures_now_end_at_two_quarters",
    [max_measure_end(old_p004, i) for i in range(4)]
    == [Fraction(2), Fraction(15, 8), Fraction(15, 8), Fraction(15, 8)]
    and [max_measure_end(new_p004, i) for i in range(4)] == [Fraction(2)] * 4,
    {
        "before": [str(max_measure_end(old_p004, i)) for i in range(4)],
        "after": [str(max_measure_end(new_p004, i)) for i in range(4)],
    },
)
check(
    "p004_s04_meter_changes_from_explicit_fallback_to_explicit_derived_two_four",
    old_p004["time"] == {"beats": 4, "beat_type": 4}
    and new_p004["time"] == {"beats": 2, "beat_type": 4}
    and new_p004["measures"][0]["attributes"]["time"] == {"beats": 2, "beat_type": 4}
    and all(
        TIME_FALLBACK in measure["warnings"] and TIME_DERIVED not in measure["warnings"]
        for measure in old_p004["measures"]
    )
    and all(
        TIME_DERIVED in measure["warnings"] and TIME_FALLBACK not in measure["warnings"]
        for measure in new_p004["measures"]
    ),
    {"before": old_p004["time"], "after": new_p004["time"]},
)
check(
    "p004_s04_derived_meter_warnings_are_added_only_to_affected_measures",
    all(BEAM_WARNING in new_p004["measures"][i]["warnings"] for i in (1, 2, 3))
    and BEAM_WARNING not in old_p004["measures"][1]["warnings"]
    and BEAM_WARNING not in old_p004["measures"][2]["warnings"]
    and BEAM_WARNING not in old_p004["measures"][3]["warnings"],
)
old_u = {u["id"]: u for u in old_p004["uncertainties"]}
new_u = {u["id"]: u for u in new_p004["uncertainties"]}
check(
    "p004_s04_replaces_only_time_fallback_uncertainty_with_derived_uncertainty",
    len(old_u) == len(new_u) == 2
    and "sem-time-fallback-001" in old_u and "sem-time-fallback-001" not in new_u
    and "sem-time-derived-001" not in old_u and "sem-time-derived-001" in new_u
    and old_u["sem-key-fallback-001"] == new_u["sem-key-fallback-001"]
    and new_u["sem-time-derived-001"]["kind"] == "ambiguous",
)

expected_real_delta = {
    "p002/p002-s01.json": {"n023": ("32nd", "1/8", "16th", "1/4")},
    "p002/p002-s02.json": {
        "n001": ("32nd", "1/8", "16th", "1/4"),
        "n024": ("32nd", "1/8", "16th", "1/4"),
    },
    "p003/p003-s01.json": {"n013": ("32nd", "1/8", "16th", "1/4")},
    "p004/p004-s04.json": {
        "n013": ("32nd", "1/8", "16th", "1/4"),
        "n024": ("32nd", "1/8", "16th", "1/4"),
        "n036": ("32nd", "1/8", "16th", "1/4"),
    },
    "p005/p005-s01.json": {"n013": ("32nd", "1/8", "16th", "1/4")},
}
all_delta_ok = True
delta_report = {}
for rel, expected_notes in expected_real_delta.items():
    before_doc, after_doc = read(BEFORE / rel), read(AFTER / "results" / rel)
    before_by, after_by = by_id(before_doc), by_id(after_doc)
    field_counts = Counter()
    for event_id in after_by:
        for field in set(before_by[event_id]) | set(after_by[event_id]):
            if before_by[event_id].get(field) != after_by[event_id].get(field):
                field_counts[field] += 1
    expected_onset_count = {
        "p002/p002-s01.json": 10,
        "p002/p002-s02.json": 21,
        "p003/p003-s01.json": 10,
        "p004/p004-s04.json": 31,
        "p005/p005-s01.json": 10,
    }[rel]
    notes_ok = all(
        before_by[note_id]["type"] == old_type
        and before_by[note_id]["duration"] == old_duration
        and after_by[note_id]["type"] == new_type
        and after_by[note_id]["duration"] == new_duration
        for note_id, (old_type, old_duration, new_type, new_duration) in expected_notes.items()
    )
    other_fields_ok = True
    for event_id in after_by:
        for field in set(before_by[event_id]) | set(after_by[event_id]):
            if field in ("type", "duration", "onset"):
                continue
            if before_by[event_id].get(field) != after_by[event_id].get(field):
                other_fields_ok = False
    changed_onset_ids = {
        event_id for event_id in after_by
        if before_by[event_id]["onset"] != after_by[event_id]["onset"]
    }
    unchanged_events_ok = all(
        before_by[event_id]["type"] == after_by[event_id]["type"]
        and before_by[event_id]["duration"] == after_by[event_id]["duration"]
        and before_by[event_id]["onset"] == after_by[event_id]["onset"]
        for event_id in after_by
        if event_id not in expected_notes and event_id not in changed_onset_ids
    )
    corrected_onsets_ok = all(
        before_by[event_id]["onset"] == after_by[event_id]["onset"]
        for event_id in expected_notes
    )
    onset_shift_ok = all(
        Fraction(after_by[event_id]["onset"])
        == Fraction(before_by[event_id]["onset"]) + Fraction(1, 8)
        for event_id in changed_onset_ids
    )
    all_delta_ok = all_delta_ok and notes_ok and other_fields_ok and unchanged_events_ok and corrected_onsets_ok and onset_shift_ok and field_counts == {
        "type": len(expected_notes),
        "duration": len(expected_notes),
        "onset": expected_onset_count,
    }
    delta_report[rel] = {
        "corrected_notes": sorted(expected_notes),
        "changed_fields": dict(field_counts),
        "time_before": before_doc["time"],
        "time_after": after_doc["time"],
    }
check(
    "all_five_changed_systems_only_reconcile_their_two_bar_notes_and_later_onsets",
    all_delta_ok,
    delta_report,
)

report = {
    "schema_version": "d053-stem-both-meter-slice-audit/1",
    "scope": (
        "D-053 slice 36: confident raw note_32nd rows labelled stem_dir=both whose "
        "right stem column crosses exactly two separated horizontal pixel bars are "
        "projected as 16th only under the existing one-covering-beam gate. On real "
        "p004-s04 this corrects n013/n024/n036, all four measures total two quarters, "
        "and the existing uniform-total derivation emits 2/4 with its explicit derived "
        "warning and uncertainty; no printed meter claim is made. Other changed real "
        "systems use the same gate. D-053 remains running."
    ),
    "acceptance_claimed": False,
    "GA_G_B_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "weights_and_params_unchanged": True,
    "checks_total": len(checks),
    "checks_passed": sum(1 for item in checks if item["pass"]),
    "all_checks_pass": all(item["pass"] for item in checks),
    "checks": checks,
    "byte_identical_prior_outputs": len(identical),
    "real_delta": delta_report,
    "p004_s04": {
        "events": 46,
        "measures": 4,
        "changed_fields": dict(changed_fields),
        "time_before": old_p004["time"],
        "time_after": new_p004["time"],
        "measure_ends_before": [str(max_measure_end(old_p004, i)) for i in range(4)],
        "measure_ends_after": [str(max_measure_end(new_p004, i)) for i in range(4)],
        "stem_both_pixel_evidence": dark_evidence,
        "uncertainties_before": len(old_p004["uncertainties"]),
        "uncertainties_after": len(new_p004["uncertainties"]),
    },
    "artifact_sha256": {
        "p004_raw": sha(raw_path),
        "p004_normalized": sha(img_path),
        "p004_manifest": sha(manifest_path),
        "p004_s04_result": sha(AFTER / "results/p004/p004-s04.json"),
        "semantic_producer": sha(ROOT / "tools/local-pitch-detector/semantic_producer.py"),
        "semantic_producer_test": sha(ROOT / "tools/local-pitch-detector/test_semantic_producer.py"),
        "jvm_real_input_test": sha(
            ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
        ),
        "python_unittest_log": sha(AFTER / "logs/python-unittest.log"),
        "gradle_log": sha(AFTER / "logs/gradle-app-cli-ios.log"),
    },
}
print(json.dumps(report, ensure_ascii=False, indent=2))
