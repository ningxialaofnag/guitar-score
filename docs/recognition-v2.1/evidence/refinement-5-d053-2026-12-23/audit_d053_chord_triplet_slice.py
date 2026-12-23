#!/usr/bin/env python3
"""Independent audit for D-053 slice 34 (chord-beam triplets and p002-s04 ties).

This audit does not import the semantic producer. It rereads archived raw
detector rows, normalized grayscale images, strict real outputs, the previous
outputs, logs, JUnit XML, schema and identity locks. It recomputes geometry
and deltas independently, and makes no D-053 acceptance or hard-metric claim.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
import math
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET
import zlib

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice34"
OLD = "dafa3953f99921523a33fec3182a95eb5c5edab6806784f8748119e7b562d02a"
NEW = "f6a8e7926eb09c3161e5dd6468814cd0b882ae2728753fab876e1eb27250cbdf"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
CHORD_WARNING = (
    "beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams"
)
OVERSHOOT_WARNING = "missing_trailing_measure_frame_recovered_after_raw_frame_overshoot"
TIE_WARNING = "tie_endpoints_projected_from_isolated_raw_curve_geometry"
TIME_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"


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


def event_pixels(event, width=2380.0, height=267.0):
    x0, y0, x1, y1 = event["bbox"]
    return [x0 * width, y0 * height, x1 * width, y1 * height]


def center_x(event):
    return (event["bbox"][0] + event["bbox"][2]) * 0.5 * 2380.0


def load_gray_png(path: Path):
    """Decode one non-interlaced 8-bit grayscale PNG with the standard library."""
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
                predictor = left if pa <= pb and pa <= pc else (up if pb <= pc else upper_left)
                row[x] = (row[x] + predictor) & 255
        elif mode != 0:
            raise ValueError(f"unsupported PNG filter {mode}")
        out.extend(row)
        previous = row
    return width, height, bytes(out)


# ---------------------------------------------------------------------------
# Evidence set, real runs, schema, identity and tests.
# ---------------------------------------------------------------------------
old_dir = HERE / "artifacts/after-slice33/results"
old_files = sorted(p.relative_to(old_dir).as_posix() for p in old_dir.rglob("*.json"))
new_files = sorted(
    p.relative_to(AFTER / "results").as_posix()
    for p in (AFTER / "results").rglob("*.json")
)


def normalized_old(rel: str) -> str:
    return "p001/" + rel.split("/", 1)[1] if rel.startswith("r5-p001/") else rel


check(
    "before_is_byte_copy_of_previous_29_real_outputs_and_new_has_29",
    len(old_files) == 29
    and len(new_files) == 29
    and all(
        (AFTER / "before" / rel).read_bytes() == (old_dir / rel).read_bytes()
        for rel in old_files
    ),
    {"old": len(old_files), "new": len(new_files)},
)
old_map = {normalized_old(rel): rel for rel in old_files}
identical = sorted(
    rel for rel in new_files
    if rel in old_map and (old_dir / old_map[rel]).read_bytes() == (AFTER / "results" / rel).read_bytes()
)
changed = sorted(set(new_files) - set(identical))
check(
    "27_real_outputs_byte_identical_and_only_p001_s01_p002_s04_changed",
    len(identical) == 27
    and changed == ["p001/p001-s01.json", "p002/p002-s04.json"],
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

log_keys = {
    "p000": "p000", "p001": "p001", "p002": "p002", "p003": "p003",
    "p004": "p004", "p005": "p005", "p006": "p006", "d050": "d050",
}
bound_ok = True
bound_records = 0
for name, subdir in log_keys.items():
    bound_ok = bound_ok and (AFTER / "logs" / f"{name}.exit").read_text().strip() == "0"
    bound_ok = bound_ok and (AFTER / "logs" / f"{name}.stderr").stat().st_size == 0
    run = read(AFTER / "logs" / f"{name}.stdout")
    bound_ok = bound_ok and run["source_sha256"] == NEW
    bound_ok = bound_ok and run["weights_sha256"] == WEIGHTS
    bound_ok = bound_ok and run["params_hash"] == PARAMS
    bound_ok = bound_ok and run["systems_recognized"] == len(run["systems"])
    for record in run["systems"]:
        file = AFTER / "results" / subdir / f"{record['system_id']}.json"
        doc = read(file)
        bound_ok = bound_ok and sha(file) == record["result_sha256"]
        bound_ok = bound_ok and record["events"] == len(events(doc))
        bound_ok = bound_ok and record["measures"] == len(doc["measures"])
        bound_ok = bound_ok and record["uncertainties"] == len(doc["uncertainties"])
        bound_records += 1
check(
    "8_real_runs_29_systems_zero_stderr_exit_zero_identity_and_hash_bound",
    bound_ok and bound_records == 29,
    {"runs": len(log_keys), "systems": bound_records, "source_sha256": NEW},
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
check(
    "python_84_tests_pass_in_log",
    "Ran 84 tests" in python_log and "\nOK\n" in python_log,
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
    "app_jvm_902_cli_29_pass_and_ios_simulator_compile_succeeds",
    app_files == 112
    and app == {"tests": 902, "failures": 0, "errors": 0, "skipped": 0}
    and cli_files == 8
    and cli == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0}
    and "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
    {"app_files": app_files, "app": app, "cli_files": cli_files, "cli": cli},
)

test_source = (
    ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
).read_text(encoding="utf-8")
check(
    "real_input_jvm_test_reads_both_new_outputs_and_keeps_p002_fail_closed",
    "realP001BeamedChordTripletsEnterProofreadingAndP002S04SourceEndsInTwoTies" in test_source
    and "artifacts/after-slice34/results" in test_source
    and '"p002/p002-s04.json"' in test_source
    and '"p001/p001-s01.json"' in test_source
    and "缺少可解析 onset" in test_source,
)

# ---------------------------------------------------------------------------
# p002-s04 raw evidence, single-frame recovery, chord columns and ties.
# ---------------------------------------------------------------------------
p002_old = read(old_dir / "p002/p002-s04.json")
p002_new = read(AFTER / "results/p002/p002-s04.json")
p002_old_by = by_id(p002_old)
p002_new_by = by_id(p002_new)
p002_raw_path = AFTER / "raw-evidence/p002-s04.raw-adaptive.json"
p002_raw = read(p002_raw_path)
p002_img_path = AFTER / "raw-evidence/p002-s04.normalized.png"
p002_w, p002_h, p002_pixels = load_gray_png(p002_img_path)
p002_size = (p002_w, p002_h)
check(
    "p002_s04_raw_and_normalized_artifacts_are_hash_bound_to_crop",
    sha(p002_raw_path) == "b0f9caea73b1e3a0b4fc84cb14f264571ab6c8f038696a8ff26e8928764a9f92"
    and sha(p002_img_path) == "db2f55dc82282ecdeeb1b07aaa5bd99e9312d27c3dc8aaa82ede7c8dada07657"
    and p002_size == (2380, 267)
    and p002_new["crop_sha256"] == "5ec7124e025f220549ff3f3ba5e08260b11fa610305c2d2143d82b8a046655fa"
    and read(AFTER / "raw-evidence/p002.manifest.json")["systems"][3]["crop_sha256"]
    == p002_new["crop_sha256"],
    {"raw": sha(p002_raw_path), "image": sha(p002_img_path), "size": p002_size},
)

raw_measures = [row["xyxy"] for row in p002_raw if row["cls"] == "measure"]
raw_barlines = sorted(
    (row["xyxy"][0] + row["xyxy"][2]) * 0.5
    for row in p002_raw if row["cls"].startswith("barLine")
)
check(
    "p002_s04_raw_has_one_overshooting_frame_and_three_barlines",
    len(raw_measures) == 1 and len(raw_barlines) == 3
    and raw_measures[0] == [-49.3, 132.2, 1313.1, 197.0]
    and [round(x, 2) for x in raw_barlines] == [30.3, 1234.6, 2364.8]
    and raw_measures[0][2] - raw_barlines[1] >= 4
    and raw_measures[0][2] - raw_barlines[1] < 0.25 * (raw_barlines[2] - raw_barlines[1]),
    {"frame": raw_measures[0], "barlines": raw_barlines},
)
expected_m2_box = [1234.6, 132.2, 2364.8, 197.0]
check(
    "p002_s04_new_has_two_measures_and_right_events_are_in_the_recovered_frame",
    len(p002_old["measures"]) == 1 and len(p002_new["measures"]) == 2
    and [len(m["events"]) for m in p002_new["measures"]] == [49, 26]
    and all(
        expected_m2_box[0] <= center_x(event) <= expected_m2_box[2]
        for event in p002_new["measures"][1]["events"]
    )
    and all(
        not (expected_m2_box[0] <= center_x(event) <= expected_m2_box[2])
        for event in p002_new["measures"][0]["events"]
        if event["id"] != "n003"  # low half D4 at the shared first column belongs to voice 2
    ),
    {"counts": [len(m["events"]) for m in p002_new["measures"]], "recovered": expected_m2_box},
)

m2_events = p002_new["measures"][1]["events"]
raw_beams_m2 = [
    row for row in p002_raw
    if row["cls"] == "beam" and row["conf"] >= 0.5
    and expected_m2_box[0] <= (row["xyxy"][0] + row["xyxy"][2]) * 0.5 <= expected_m2_box[2]
]
raw_labels_m2 = [
    row for row in p002_raw
    if row["cls"] == "tupletNum" and row["conf"] >= 0.5
    and expected_m2_box[0] <= (row["xyxy"][0] + row["xyxy"][2]) * 0.5 <= expected_m2_box[2]
]
beam_summaries = []
triplet_members = set()
for row in sorted(raw_beams_m2, key=lambda item: item["xyxy"][0]):
    x0, y0, x1, y1 = row["xyxy"]
    members = [
        event for event in m2_events
        if x0 - 16.0 <= center_x(event) <= x1 + 16.0
    ]
    columns = []
    for event in sorted(members, key=lambda item: event_pixels(item)[0]):
        box = event_pixels(event)
        overlaps = [c for c in columns if box[0] < c[1] and c[0] < box[2]]
        if overlaps:
            overlaps[0][0] = min(overlaps[0][0], box[0])
            overlaps[0][1] = max(overlaps[0][1], box[2])
            overlaps[0][2].append(event["id"])
        else:
            columns.append([box[0], box[2], [event["id"]]])
    labels = [
        label for label in raw_labels_m2
        if x0 <= (label["xyxy"][0] + label["xyxy"][2]) * 0.5 <= x1
    ]
    beam_summaries.append({
        "beam": [x0, y0, x1, y1], "confidence": row["conf"],
        "members": len(members), "columns": len(columns), "labels": len(labels),
    })
    if len(members) == 6 and len(columns) == 3 and len(labels) == 1:
        triplet_members.update(event["id"] for event in members)
check(
    "p002_s04_m2_has_four_confident_three_column_chord_beams_each_with_one_printed_3",
    len(raw_beams_m2) == 4 and len(raw_labels_m2) == 4
    and all(summary["members"] == 6 and summary["columns"] == 3 and summary["labels"] == 1
            for summary in beam_summaries)
    and len(triplet_members) == 24,
    beam_summaries,
)
check(
    "p002_s04_m2_24_triplet_noteheads_have_3_2_and_exact_1_12_durations",
    len(m2_events) == 26
    and all(
        event["id"] in triplet_members
        and event["type"] == "32nd"
        and event["duration"] == "1/12"
        and event["tuplet"] == {"actual": 3, "normal": 2}
        and event["voice"] == "1" and event["dots"] == 0 and event["grace"] is False
        for event in m2_events if event["id"] in triplet_members
    )
    and sorted(Fraction(event["onset"]) for event in m2_events if event["id"] in triplet_members)
    == sorted(Fraction(k, 12) for k in range(12) for _ in range(2)),
    {"triplets": len(triplet_members)},
)
quarter_events = [event for event in m2_events if event["id"] not in triplet_members]
check(
    "p002_s04_m2_final_E6_G5_quarter_chord_starts_at_one_and_completes_two_quarters",
    [(event["id"], event["step"], event["octave"]) for event in quarter_events]
    == [("n074", "E", 6), ("n075", "G", 5)]
    and all(
        event["type"] == "quarter" and event["duration"] == "1"
        and event["onset"] == "1" and event["voice"] == "1"
        and event["tuplet"] is None
        for event in quarter_events
    )
    and max(
        Fraction(event["onset"]) + Fraction(event["duration"]) for event in m2_events
    ) == Fraction(2),
    {"final": [(event["id"], event["onset"], event["duration"]) for event in quarter_events]},
)

tied_ids = ("n072", "n073", "n074", "n075")
check(
    "p002_s04_m2_has_exactly_two_complementary_ties_E6_and_G5",
    [(event["id"], event["step"], event["octave"], event["onset"], event["type"],
      event["duration"], event["tie"]) for event in m2_events if event["tie"] is not None]
    == [
        ("n072", "E", 6, "11/12", "32nd", "1/12", {"start": True, "stop": False}),
        ("n073", "G", 5, "11/12", "32nd", "1/12", {"start": True, "stop": False}),
        ("n074", "E", 6, "1", "quarter", "1", {"start": False, "stop": True}),
        ("n075", "G", 5, "1", "quarter", "1", {"start": False, "stop": True}),
    ]
    and Fraction(p002_new_by["n072"]["onset"]) + Fraction(p002_new_by["n072"]["duration"])
    == Fraction(p002_new_by["n074"]["onset"])
    and Fraction(p002_new_by["n073"]["onset"]) + Fraction(p002_new_by["n073"]["duration"])
    == Fraction(p002_new_by["n075"]["onset"]),
    {"tied": tied_ids, "starts": 2, "stops": 2},
)


def bow_bias(path: Path, curve: list[float]):
    width, height, pixels = load_gray_png(path)
    x0, x1 = max(0, math.floor(curve[0])), min(width - 1, math.ceil(curve[2]))
    y0, y1 = max(0, math.floor(curve[1])), min(height - 1, math.ceil(curve[3]))
    profile = []
    for x in range(x0, x1 + 1):
        ys = [y for y in range(y0, y1 + 1) if pixels[y * width + x] < 128]
        if ys:
            profile.append(sum(ys) / len(ys))
    third = len(profile) // 3
    left = sum(profile[:third]) / third
    middle = sum(profile[third:2 * third]) / third
    right = sum(profile[2 * third:]) / (len(profile) - 2 * third)
    return {
        "columns": len(profile),
        "left_mean_y": round(left, 3),
        "middle_mean_y": round(middle, 3),
        "right_mean_y": round(right, 3),
        "center_minus_edges": round(middle - (left + right) * 0.5, 3),
    }


top_curve = [1788.0, 106.8, 1819.6, 117.1]
bottom_curve = [1787.1, 141.5, 1820.5, 153.5]
top_bow = bow_bias(p002_img_path, top_curve)
bottom_bow = bow_bias(p002_img_path, bottom_curve)
check(
    "p002_s04_both_true_curves_bow_downward_in_normalized_ink",
    top_bow["columns"] == 33 and bottom_bow["columns"] == 35
    and top_bow["center_minus_edges"] >= 0.5
    and bottom_bow["center_minus_edges"] >= 0.5,
    {"top": top_bow, "bottom": bottom_bow},
)

gap_records = {}
for curve_name, curve, selected_ids in (
    ("top", top_curve, ("n072", "n074")),
    ("bottom", bottom_curve, ("n073", "n075")),
):
    records = {}
    for event_id in ("n072", "n073", "n074", "n075"):
        box = event_pixels(p002_new_by[event_id])
        records[event_id] = round(curve[1] - box[3], 2)
    gap_records[curve_name] = records
    check(
        f"p002_s04_{curve_name}_curve_uniquely_selects_notehead_bottoms_0_to_8px_above_it",
        all(0.0 <= records[event_id] <= 8.0 for event_id in selected_ids)
        and all(not (0.0 <= records[event_id] <= 8.0)
                for event_id in records if event_id not in selected_ids),
        records,
    )

all_old, all_new = by_id(p002_old), by_id(p002_new)
changed_fields = Counter()
for event_id in all_old:
    for key in all_old[event_id]:
        if all_old[event_id][key] != all_new[event_id][key]:
            changed_fields[key] += 1
check(
    "p002_s04_ids_pitches_bboxes_confidence_voice_and_other_events_unchanged",
    set(all_old) == set(all_new)
    and all(all_old[eid][key] == all_new[eid][key]
            for eid in all_old for key in ("id", "step", "alter", "octave", "bbox", "confidence", "voice"))
    and dict(changed_fields) == {"duration": 24, "onset": 26, "tuplet": 24, "tie": 4},
    dict(changed_fields),
)
check(
    "p002_s04_only_two_curve_uncertainties_removed_other_uncertainties_kept",
    [u["id"] for u in p002_new["uncertainties"]] == [
        u["id"] for u in p002_old["uncertainties"] if u["id"] not in
        ("sem-curve-unresolved-001", "sem-curve-unresolved-002")
    ],
    {"old": len(p002_old["uncertainties"]), "new": len(p002_new["uncertainties"])},
)
check(
    "p002_s04_left_measure_remains_explicitly_unresolved_not_claimed_usable",
    [event["id"] for event in p002_new["measures"][0]["events"] if event["onset"] is None]
    and sum(event["onset"] is None for event in p002_new["measures"][0]["events"]) == 45
    and sorted(event["id"] for event in p002_new["measures"][0]["events"] if event["type"] is None)
    == ["n005", "n011", "n029", "n035", "n041"]
    and all(event["onset"] is not None for event in p002_new["measures"][1]["events"]),
    {"left_null_onsets": 45, "left_missing_duration": 5},
)

# ---------------------------------------------------------------------------
# p001-s01 last-measure correction.
# ---------------------------------------------------------------------------
p001_old = read(old_dir / "r5-p001/p001-s01.json")
p001_new = read(AFTER / "results/p001/p001-s01.json")
p001_old_by, p001_new_by = by_id(p001_old), by_id(p001_new)
p001_last = p001_new["measures"][3]
p001_raw_path = AFTER / "raw-evidence/p001-s01.raw-adaptive.json"
p001_img_path = AFTER / "raw-evidence/p001-s01.normalized.png"
p001_last_ids = [event["id"] for event in p001_last["events"]]
p001_raw = read(p001_raw_path)
p001_w, p001_h, _ = load_gray_png(p001_img_path)
p001_size = (p001_w, p001_h)
check(
    "p001_s01_raw_normalized_archived_and_m4_has_24_complete_3_2_sixteenth_triplets",
    p001_size == (2380, 268)
    and sha(p001_img_path) == "950389994047c2fa3675d212a7a54abefc469f892664fd965997b30a72f3f5c9"
    and sha(p001_raw_path) == "a506ad7b16257a0d798d1222760a7c83c508dc3d5908027715bc2b556e3efc44"
    and len(p001_last["events"]) == 24
    and all(
        event["type"] == "16th" and event["duration"] == "1/6"
        and event["tuplet"] == {"actual": 3, "normal": 2} and event["voice"] == "1"
        and event["tie"] is None and event["slur"] is None
        for event in p001_last["events"]
    )
    and sorted(Fraction(event["onset"]) for event in p001_last["events"])
    == sorted(Fraction(k, 6) for k in range(12) for _ in range(2))
    and max(Fraction(event["onset"]) + Fraction(event["duration"])
            for event in p001_last["events"]) == Fraction(2),
    {"m4_events": len(p001_last_ids), "tuplets": 24},
)
p001_changed = Counter()
for event_id in p001_old_by:
    for key in p001_old_by[event_id]:
        if p001_old_by[event_id][key] != p001_new_by[event_id][key]:
            p001_changed[key] += 1
check(
    "p001_s01_only_m4_rhythm_duration_tuplet_and_derived_meter_changed",
    set(p001_old_by) == set(p001_new_by)
    and dict(p001_changed) == {"duration": 24, "onset": 22, "tuplet": 24}
    and set(p001_last_ids) == {event["id"] for event in events(p001_old)
                              if int(event["id"][1:]) >= 40}
    and p001_old["time"] == {"beats": 4, "beat_type": 4}
    and p001_new["time"] == {"beats": 2, "beat_type": 4}
    and p001_old["measures"][3]["warnings"][2:4] == [
        "missing_trailing_measure_frame_recovered_from_two_raw_barlines",
        "time_signature_not_observed_in_this_crop_retained_line_default",
    ]
    and CHORD_WARNING in p001_new["measures"][3]["warnings"]
    and TIME_DERIVED in p001_new["measures"][3]["warnings"],
    dict(p001_changed),
)
check(
    "p001_s01_preexisting_missing_rest_and_curve_uncertainties_survive_unchanged_fields",
    [u["id"] for u in p001_new["uncertainties"]]
    == [
        "u002", "u020", "u025", "u030", "u035",
        "sem-dropped-morph-accidental-001",
        "sem-rest-low-confidence-001",
        "sem-rest-outside-measure-frame-002",
        "sem-curve-unresolved-001",
        "sem-time-derived-001",
        "sem-key-fallback-001",
    ]
    and all(
        p001_old_by[eid][key] == p001_new_by[eid][key]
        for eid in p001_old_by if int(eid[1:]) < 40 for key in p001_old_by[eid]
    ),
    {"new_count": len(p001_new["uncertainties"])},
)

# Warnings on p002 m2 are additive; m1 warnings remain exactly unchanged.
check(
    "p002_s04_m2_adds_chord_triplet_recovery_tie_warning_only_and_m1_unchanged",
    p002_new["measures"][1]["warnings"] == [
        "v12_raw_field_projection",
        "rhythm_semantics_detector_candidates",
        CHORD_WARNING,
        OVERSHOOT_WARNING,
        TIME_DERIVED,
        "key_signature_not_observed_in_this_crop_retained_line_default",
        TIE_WARNING,
    ]
    and p002_new["measures"][0]["warnings"] == p002_old["measures"][0]["warnings"],
    {"m2_warnings": p002_new["measures"][1]["warnings"]},
)

report = {
    "schema_version": "d053-chord-triplet-slice-audit/1",
    "scope": (
        "D-053 slice 34: p002-s04 one overshooting frame -> two measures; "
        "right measure four chord-beam triplets -> two E6/G5 ties; same complete "
        "chord-beam pattern corrects p001-s01 m4; p002-s04 m1 remains unresolved"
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
    "real_delta": {
        "p002/p002-s04.json": {
            "before_measures": 1, "after_measures": 2,
            "events_before": 75, "events_after": 75,
            "changed_fields": dict(changed_fields),
            "ties": ["n072→n074 E6", "n073→n075 G5"],
            "still_unresolved": {"left_null_onsets": 45, "left_missing_duration_rows": 5},
        },
        "p001/p001-s01.json": {
            "before_time": p001_old["time"], "after_time": p001_new["time"],
            "changed_fields": dict(p001_changed),
            "last_measure_24_notes": "16th triplet 1/6, 3:2, voice 1",
        },
    },
    "byte_identical_prior_outputs": len(identical),
    "p002_curve_geometry": {"top": top_bow, "bottom": bottom_bow, "bottom_gaps": gap_records},
    "artifact_sha256": {
        "p002_raw": sha(p002_raw_path),
        "p002_normalized": sha(p002_img_path),
        "p002_result": sha(AFTER / "results/p002/p002-s04.json"),
        "p001_raw": sha(p001_raw_path),
        "p001_normalized": sha(p001_img_path),
        "p001_result": sha(AFTER / "results/p001/p001-s01.json"),
        "semantic_producer": sha(ROOT / "tools/local-pitch-detector/semantic_producer.py"),
        "python_test": sha(ROOT / "tools/local-pitch-detector/test_semantic_producer.py"),
        "jvm_real_input_test": sha(
            ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
        ),
    },
}
out = AFTER / "audit-chord-triplet-slice.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({
    "checks_passed": report["checks_passed"],
    "checks_total": report["checks_total"],
    "all_checks_pass": report["all_checks_pass"],
    "failed": [item["name"] for item in checks if not item["pass"]],
    "output": str(out),
}, ensure_ascii=False))
if not report["all_checks_pass"]:
    raise SystemExit(1)
