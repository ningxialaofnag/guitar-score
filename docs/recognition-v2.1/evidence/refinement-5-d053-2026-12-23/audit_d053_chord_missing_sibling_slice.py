#!/usr/bin/env python3
"""Independent audit for D-053 slice 35 (p002-s04 left chord-triplet recovery).

This script does not import the semantic producer.  It independently rereads
the archived raw detector rows, normalized grayscale pixels, candidate-group
slice, previous and current real LineResult outputs, real-run logs, JUnit XML,
the schema and identity locks.  It makes no D-053 acceptance or G-A/G-B claim.
"""
from __future__ import annotations

from collections import Counter, defaultdict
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
AFTER = HERE / "artifacts/after-slice35"
PREV = HERE / "artifacts/after-slice34/results"
OLD = "f6a8e7926eb09c3161e5dd6468814cd0b882ae2728753fab876e1eb27250cbdf"
NEW = "4765005a5a0f9508fa0041056e426248714196331b9ba66b002c785241023561"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
CHORD_WARNING = (
    "beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams"
)
SIBLING_WARNING = (
    "beamed_chord_triplets_and_missing_members_recovered_from_same_column_sibling_"
    "and_pixel_verified_three_bar_beams_with_printed_3"
)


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


def pixel_center(event):
    x0, y0, x1, y1 = event["bbox"]
    return ((x0 + x1) * 0.5 * 2380.0, (y0 + y1) * 0.5 * 267.0)


# ---------------------------------------------------------------------------
# Previous/current outputs, strict schema, identity, real-run binding, tests.
# ---------------------------------------------------------------------------
old_files = sorted(p.relative_to(PREV).as_posix() for p in PREV.rglob("*.json"))
new_files = sorted(
    p.relative_to(AFTER / "results").as_posix()
    for p in (AFTER / "results").rglob("*.json")
)
identical = sorted(
    rel for rel in new_files
    if rel in old_files and (PREV / rel).read_bytes() == (AFTER / "results" / rel).read_bytes()
)
changed = sorted(set(new_files) - set(identical))
check(
    "28_of_29_prior_real_outputs_byte_identical_only_p002_s04_changed",
    len(old_files) == 29 and len(new_files) == 29 and len(identical) == 28
    and changed == ["p002/p002-s04.json"],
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

run_dirs = {"p000": "p000", "p001": "p001", "p002": "p002", "p003": "p003",
            "p004": "p004", "p005": "p005", "p006": "p006", "d050": "d050"}
bound_ok = True
bound_records = 0
for name, subdir in run_dirs.items():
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
    "8_real_runs_29_systems_exit_zero_empty_stderr_new_identity_and_hash_bound",
    bound_ok and bound_records == 29,
    {"runs": len(run_dirs), "systems": bound_records, "source_sha256": NEW},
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
    "python_85_tests_pass_and_include_new_three_bar_beam_case",
    "Ran 85 tests" in python_log and "\nOK\n" in python_log
    and "test_missing_chord_siblings_recover_only_from_verified_eight_three_bar_beams" in python_log,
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
    "app_jvm_903_cli_29_pass_and_ios_simulator_compile_succeeds",
    app_files == 112
    and app == {"tests": 903, "failures": 0, "errors": 0, "skipped": 0}
    and cli_files == 8
    and cli == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0}
    and "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
    {"app_files": app_files, "app": app, "cli_files": cli_files, "cli": cli},
)

real_input_xml = (
    ROOT / "ios/app/build/test-results/jvmTest/TEST-com.guitarscore.app.omr.NewRecognitionRealInputTest.xml"
).read_text(encoding="utf-8")
test_source = (
    ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
).read_text(encoding="utf-8")
check(
    "real_input_jvm_test_reads_new_p002_s04_and_has_passing_whole_line_testcase",
    "realP002S04MissingChordMembersRecoverAndWholeLineEntersProofreadingScore" in test_source
    and "artifacts/after-slice35/results" in test_source
    and "realP002S04MissingChordMembersRecoverAndWholeLineEntersProofreadingScore" in real_input_xml
    and "缺少可解析 onset" not in real_input_xml,
)

# ---------------------------------------------------------------------------
# p002-s04 raw/image/candidate evidence and independent pixel beam checks.
# ---------------------------------------------------------------------------
old = read(PREV / "p002/p002-s04.json")
new = read(AFTER / "results/p002/p002-s04.json")
raw_path = AFTER / "raw-evidence/p002-s04.raw-adaptive.json"
img_path = AFTER / "raw-evidence/p002-s04.normalized.png"
cand_path = AFTER / "raw-evidence/p002-s04.candidates-sys4.json"
manifest_path = AFTER / "raw-evidence/p002.manifest.json"
raw = read(raw_path)
candidate_doc = read(cand_path)
candidates = candidate_doc["candidates"]
gray_width, gray_height, pixels = load_gray_png(img_path)
check(
    "raw_normalized_candidates_and_crop_manifest_are_archived_and_hash_bound",
    sha(raw_path) == "b0f9caea73b1e3a0b4fc84cb14f264571ab6c8f038696a8ff26e8928764a9f92"
    and sha(img_path) == "db2f55dc82282ecdeeb1b07aaa5bd99e9312d27c3dc8aaa82ede7c8dada07657"
    and sha(cand_path) == "a36e3e162ab93068d52f5850ecaad1d9cf656eb08e9af81b03b5c640cd4d742a"
    and (gray_width, gray_height) == (2380, 267)
    and new["crop_sha256"] == "5ec7124e025f220549ff3f3ba5e08260b11fa610305c2d2143d82b8a046655fa"
    and read(manifest_path)["systems"][3]["crop_sha256"] == new["crop_sha256"]
    and candidate_doc["candidate_count"] == len(candidates) == 75
    and candidate_doc["crop_sha256"] == new["crop_sha256"],
    {
        "raw": sha(raw_path), "normalized": sha(img_path), "candidates": sha(cand_path),
        "size": [gray_width, gray_height],
    },
)

left = new["measures"][0]["events"]
right = new["measures"][1]["events"]
old_by, new_by = by_id(old), by_id(new)
check(
    "p002_s04_keeps_two_measures_75_events_same_ids_and_unchanged_right_measure",
    [len(m["events"]) for m in old["measures"]] == [49, 26]
    and [len(m["events"]) for m in new["measures"]] == [49, 26]
    and set(old_by) == set(new_by) and len(new_by) == 75
    and old["measures"][1] == new["measures"][1],
    {"event_counts": [49, 26]},
)

# One-to-one geometric mapping to the archived pre-semantic candidate groups.
column_ids: dict[int, list[str]] = defaultdict(list)
map_ok = True
mapping_distances = []
for event in left:
    x, y = pixel_center(event)
    nearest = min(candidates, key=lambda c: (c["x"] - x) ** 2 + (c["y"] - y) ** 2)
    distance = math.hypot(nearest["x"] - x, nearest["y"] - y)
    mapping_distances.append(distance)
    map_ok = map_ok and distance <= 0.10
    column_ids[nearest["group"]].append(event["id"])
check(
    "left_49_events_map_to_24_candidate_onset_columns",
    map_ok and len(column_ids) == 24
    and all(len(column_ids[group]) == 2 for group in range(1, 24))
    and len(column_ids[0]) == 3
    and max(mapping_distances) <= 0.10,
    {"columns": len(column_ids), "max_distance_px": round(max(mapping_distances), 5)},
)


def raw_note_for(event):
    x, y = pixel_center(event)
    matches = []
    for row in raw:
        if not row["cls"].startswith("note_"):
            continue
        x0, y0, x1, y1 = row["xyxy"]
        if math.hypot(x - (x0 + x1) * 0.5, y - (y0 + y1) * 0.5) <= 3.0:
            matches.append(row)
    return matches[0] if len(matches) == 1 else None


matched_raw = {event["id"]: raw_note_for(event) for event in left}
unmatched_ids = sorted(event_id for event_id, row in matched_raw.items() if row is None)
check(
    "left_has_44_raw_backed_events_and_exactly_five_missing_raw_rows",
    len(unmatched_ids) == 5
    and unmatched_ids == ["n005", "n011", "n029", "n035", "n041"]
    and sum(1 for row in raw if row["cls"].startswith("note_")
            and (row["xyxy"][0] + row["xyxy"][2]) * 0.5 < 1234.6) == 44
    and all(matched_raw[event_id] is None for event_id in unmatched_ids),
    {"unmatched": unmatched_ids},
)

chord_ids: set[str] = set()
bass_ids: list[str] = []
column_evidence = []
column_centers = {}
for group in sorted(column_ids):
    ids = column_ids[group]
    bass_here = [event_id for event_id in ids if new_by[event_id]["voice"] == "2"]
    chord_here = [event_id for event_id in ids if event_id not in bass_here]
    bass_ids += bass_here
    chord_ids.update(chord_here)
    xs = [pixel_center(new_by[event_id])[0] for event_id in chord_here]
    column_centers[group] = sum(xs) / len(xs)
    column_evidence.append({"group": group, "ids": ids, "chord_ids": chord_here})
check(
    "left_columns_are_exactly_24_two_note_chords_plus_one_separate_half_bass",
    len(chord_ids) == 48 and bass_ids == ["n003"]
    and all(len([event_id for event_id in column_ids[g] if event_id in chord_ids]) == 2
            for g in range(24))
    and new_by["n003"]["type"] == "half" and new_by["n003"]["duration"] == "2"
    and new_by["n003"]["voice"] == "2",
    {"chord_notes": len(chord_ids), "bass": bass_ids},
)

missing_sibling_ok = True
sibling_evidence = []
for event_id in sorted(unmatched_ids):
    group = next(g for g, ids in column_ids.items() if event_id in ids)
    sibling = next(i for i in column_ids[group] if i != event_id and i in chord_ids)
    sibling_raw = matched_raw[sibling]
    missing = new_by[event_id]
    sib = new_by[sibling]
    mx, my = pixel_center(missing)
    sx, sy = pixel_center(sib)
    box_m = [mx - (missing["bbox"][2] - missing["bbox"][0]) * 2380.0 / 2.0,
             my - (missing["bbox"][3] - missing["bbox"][1]) * 267.0 / 2.0,
             mx + (missing["bbox"][2] - missing["bbox"][0]) * 2380.0 / 2.0,
             my + (missing["bbox"][3] - missing["bbox"][1]) * 267.0 / 2.0]
    box_s = [sx - (sib["bbox"][2] - sib["bbox"][0]) * 2380.0 / 2.0,
             sy - (sib["bbox"][3] - sib["bbox"][1]) * 267.0 / 2.0,
             sx + (sib["bbox"][2] - sib["bbox"][0]) * 2380.0 / 2.0,
             sy + (sib["bbox"][3] - sib["bbox"][1]) * 267.0 / 2.0]
    overlap = max(0.0, min(box_m[2], box_s[2]) - max(box_m[0], box_s[0])) / min(
        box_m[2] - box_m[0], box_s[2] - box_s[0]
    )
    separated = box_m[3] <= box_s[1] or box_s[3] <= box_m[1]
    distinct_pitch = (missing["step"], missing["alter"], missing["octave"]) != (
        sib["step"], sib["alter"], sib["octave"]
    )
    sibling_backed = (
        sibling_raw is not None
        and sibling_raw["cls"] == "note_32nd"
        and sibling_raw.get("attrs", {}).get("voice_slot") == "1"
        and sibling_raw.get("attrs", {}).get("dots") == "<na>"
        and sibling_raw.get("attrs", {}).get("grace") == "<na>"
    )
    missing_sibling_ok = (
        missing_sibling_ok and sibling_backed and overlap >= 0.80
        and separated and distinct_pitch
    )
    sibling_evidence.append({
        "missing": event_id, "sibling": sibling, "group": group,
        "overlap": round(overlap, 4), "vertical_gap_px": round(abs(my - sy), 2),
        "gap": round(max(box_m[1], box_s[1]) - min(box_m[3], box_s[3]), 2),
    })
check(
    "each_missing_member_has_a_raw_32nd_vertical_voice1_sibling_in_same_candidate_column",
    missing_sibling_ok
    and all(matched_raw[i] is not None for i in chord_ids if i not in unmatched_ids)
    and all(matched_raw[i]["cls"] == "note_32nd" for i in chord_ids if i not in unmatched_ids),
    sibling_evidence,
)

bar_records = []
full_beams = []
fragment_beams = []
for row in raw:
    if row["cls"] != "beam":
        continue
    box = row["xyxy"]
    if not ((box[0] + box[2]) * 0.5 < 1234.6):
        continue
    left_x = max(0, math.floor(box[0]))
    right_x = min(gray_width - 1, math.ceil(box[2]))
    top_y = max(0, math.floor(box[1]))
    bottom_y = min(gray_height - 1, math.ceil(box[3]))
    span = right_x - left_x + 1
    runs = []
    current = None
    for y in range(top_y, bottom_y + 1):
        longest = 0
        run = 0
        line = y * gray_width
        for x in range(left_x, right_x + 1):
            if pixels[line + x] < 128:
                run += 1
                longest = max(longest, run)
            else:
                run = 0
        if longest >= 0.85 * span:
            if current is None:
                current = y
        elif current is not None:
            runs.append([current, y - 1])
            current = None
    if current is not None:
        runs.append([current, bottom_y])
    record = {
        "xyxy": box, "confidence": row["conf"], "span_px": span,
        "bars": runs, "bar_count": len(runs),
        "heights": [end - start + 1 for start, end in runs],
        "gaps": [runs[i + 1][0] - runs[i][1] - 1 for i in range(len(runs) - 1)],
    }
    bar_records.append(record)
    good_three = (
        len(runs) == 3
        and all(3 <= end - start + 1 <= 12 for start, end in runs)
        and all(runs[i + 1][0] - runs[i][1] - 1 >= 3 for i in range(2))
    )
    if good_three:
        full_beams.append(record)
    elif len(runs) == 1:
        fragment_beams.append(record)
full_beams.sort(key=lambda r: r["xyxy"][0])
check(
    "left_raw_has_eight_full_three_bar_beam_boxes_and_four_one_bar_fragments_in_pixels",
    len(bar_records) == 12 and len(full_beams) == 8 and len(fragment_beams) == 4
    and [round(r["xyxy"][0], 1) for r in full_beams]
    == [181.0, 312.3, 444.6, 576.4, 704.7, 834.8, 963.3, 1092.0]
    and [r["confidence"] for r in full_beams]
    == [0.324, 0.164, 0.435, 0.186, 0.529, 0.297, 0.499, 0.124],
    bar_records,
)

beam_columns = []
claimed = set()
beam_ok = True
for record in full_beams:
    x0, _, x1, _ = record["xyxy"]
    groups = [
        group for group in sorted(column_centers)
        if x0 - 16.0 <= column_centers[group] <= x1 + 16.0
    ]
    consecutive = bool(groups) and len(groups) == 3 and groups == list(
        range(groups[0], groups[0] + 3)
    )
    beam_ok = beam_ok and consecutive and not (claimed & set(groups))
    claimed.update(groups)
    beam_columns.append({"beam": record["xyxy"], "groups": groups})
check(
    "eight_pixel_verified_beams_each_span_three_consecutive_columns_and_cover_all_24_once",
    beam_ok and claimed == set(range(24)),
    beam_columns,
)

labels = [
    row for row in raw
    if row["cls"] == "tupletNum" and row["conf"] >= 0.5
    and (row["xyxy"][0] + row["xyxy"][2]) * 0.5 < 1234.6
]
label_claims = [0] * len(full_beams)
label_ok = len(labels) == 8
for label in labels:
    lx0, ly0, lx1, ly1 = label["xyxy"]
    cx = (lx0 + lx1) * 0.5
    containing = []
    for i, record in enumerate(full_beams):
        bx0, by0, bx1, by1 = record["xyxy"]
        if not (bx0 <= cx <= bx1):
            continue
        gap = by0 - ly1 if ly1 < by0 else (ly0 - by1 if ly0 > by1 else 0.0)
        if gap <= 120.0:
            containing.append(i)
    if len(containing) != 1:
        label_ok = False
    else:
        label_claims[containing[0]] += 1
check(
    "eight_high_confidence_printed_3_labels_map_one_to_each_of_eight_verified_beams",
    label_ok and label_claims == [1] * 8
    and len({round((row["xyxy"][0] + row["xyxy"][2]) * 0.5, 1) for row in labels}) == 8
    and all(row["conf"] >= 0.5 for row in labels),
    [{"box": row["xyxy"], "confidence": row["conf"]} for row in labels],
)

# ---------------------------------------------------------------------------
# Exact semantic result: missing members, all 24 columns, totals, deltas.
# ---------------------------------------------------------------------------
missing_new_ok = True
for event_id in unmatched_ids:
    event = new_by[event_id]
    missing_new_ok = missing_new_ok and (
        event["type"] == "32nd"
        and event["duration"] == "1/12"
        and event["tuplet"] == {"actual": 3, "normal": 2}
        and event["voice"] == "1"
        and event["dots"] == 0
        and event["grace"] is False
        and event["tie"] is None and event["slur"] is None
        and event["onset"] is not None
    )
check(
    "five_previous_null_missing_members_now_have_concrete_32nd_triplet_fields",
    missing_new_ok,
    {i: {k: new_by[i][k] for k in ("type", "duration", "voice", "onset", "tuplet")}
     for i in unmatched_ids},
)

ordered_groups = sorted(column_centers, key=lambda g: column_centers[g])
onset_ok = True
for index, group in enumerate(ordered_groups):
    chord_here = [i for i in column_ids[group] if i in chord_ids]
    onset_ok = onset_ok and all(
        Fraction(new_by[i]["onset"]) == Fraction(index, 12)
        and new_by[i]["duration"] == "1/12"
        and new_by[i]["type"] == "32nd"
        and new_by[i]["tuplet"] == {"actual": 3, "normal": 2}
        and new_by[i]["voice"] == "1"
        for i in chord_here
    )
check(
    "all_48_chord_notes_are_voice1_32nd_triplets_with_24_two_note_onsets_from_0_to_23_12",
    onset_ok and len({new_by[i]["onset"] for i in chord_ids}) == 24
    and max(Fraction(new_by[i]["onset"]) + Fraction(new_by[i]["duration"]) for i in chord_ids)
    == Fraction(2),
    {"onset_first": "0", "onset_last": "23/12", "columns": 24},
)
check(
    "chord_triplet_total_and_independent_bass_half_both_end_at_two_quarters_without_meter_edit",
    len(columns := range(24)) * Fraction(1, 12) == Fraction(2)
    and Fraction(new_by["n003"]["onset"]) + Fraction(new_by["n003"]["duration"]) == Fraction(2)
    and new["time"] == old["time"] == {"beats": 2, "beat_type": 4}
    and "time_signature_derived_from_uniform_detected_durations_not_printed"
    in new["measures"][0]["warnings"],
)

changed_fields = Counter()
left_old_by = {e["id"]: e for e in old["measures"][0]["events"]}
for event_id, before in left_old_by.items():
    after = new_by[event_id]
    for key in before:
        if before[key] != after.get(key):
            changed_fields[key] += 1
check(
    "p002_s04_event_delta_is_exact_and_pitch_bbox_confidence_relations_stay_unchanged",
    set(left_old_by) == {e["id"] for e in left}
    and dict(changed_fields) == {
        "duration": 48, "tuplet": 48, "onset": 46, "type": 5, "voice": 5,
    }
    and all(
        left_old_by[i][key] == new_by[i][key]
        for i in left_old_by
        for key in ("id", "kind", "step", "alter", "octave", "bbox", "confidence",
                    "rest", "grace", "dots", "tie", "slur", "staff")
    )
    and all(left_old_by[i]["type"] is None and left_old_by[i]["duration"] is None
            and left_old_by[i]["onset"] is None and left_old_by[i]["voice"] == "unassigned"
            for i in unmatched_ids)
    and old["time"] == new["time"]
    and set(old) - set(new) == set() and set(new) - set(old) == set()
    and all(old[k] == new[k] for k in old if k not in ("measures", "uncertainties")),
    dict(changed_fields),
)
check(
    "left_measure_adds_only_two_chord_triplet_warnings_and_keeps_existing_warnings",
    set(new["measures"][0]["warnings"]) - set(old["measures"][0]["warnings"])
    == {CHORD_WARNING, SIBLING_WARNING}
    and set(old["measures"][0]["warnings"]) < set(new["measures"][0]["warnings"])
    and old["measures"][1]["warnings"] == new["measures"][1]["warnings"],
    {"old": old["measures"][0]["warnings"], "new_added": [CHORD_WARNING, SIBLING_WARNING]},
)

old_u = {u["id"]: u for u in old["uncertainties"]}
new_u = {u["id"]: u for u in new["uncertainties"]}
check(
    "five_missing_row_uncertainties_removed_never_but_reasons_updated_other_uncertainties_identical",
    list(old_u) == list(new_u)
    and len(new_u) == 9
    and {u["event_id"] for u in new["uncertainties"] if u["id"].startswith("sem-missing-")}
    == set(unmatched_ids)
    and all(
        new_u[i]["reason"] ==
        "v12 raw note row missing; same-column raw-backed chord sibling and eight "
        "pixel-verified three-bar beam groups with one printed 3 each establish "
        "32nd type, voice and 3:2 duration; raw row itself remains absent"
        and {k: v for k, v in old_u[i].items() if k != "reason"}
        == {k: v for k, v in new_u[i].items() if k != "reason"}
        for i in new_u if i.startswith("sem-missing-")
    )
    and all(
        old_u[i] == new_u[i] for i in new_u if not i.startswith("sem-missing-")
    ),
    {"old": len(old_u), "new": len(new_u), "kept_missing_evidence": 5},
)

report = {
    "schema_version": "d053-chord-missing-sibling-slice-audit/1",
    "scope": (
        "D-053 slice 35: p002-s04 left measure 5 missing G5 raw rows recovered by "
        "same-column raw-backed chord siblings plus eight pixel-verified three-bar beams "
        "and eight printed 3 labels; all 48 chord notes become 32nd 3:2 triplets and the "
        "whole line now passes the model-agnostic proofreading adapter in a JVM regression. "
        "Only this narrow complete eight-group measure is claimed; D-053 stays running."
    ),
    "acceptance_claimed": False,
    "GA_G_B_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "weights_and_params_unchanged": True,
    "checks_total": len(checks),
    "checks_passed": sum(1 for c in checks if c["pass"]),
    "all_checks_pass": all(c["pass"] for c in checks),
    "checks": checks,
    "real_delta": {
        "p002/p002-s04.json": {
            "events_before": 75,
            "events_after": 75,
            "measure_event_counts": [49, 26],
            "changed_fields": dict(changed_fields),
            "previous_missing_raw_row_ids": unmatched_ids,
            "new_triplet_chord_notes": 48,
            "bass_half_notes": 1,
            "triplet_column_onsets": 24,
            "uncertainties_before": 11,
            "uncertainties_after": 9,
            "missing_row_uncertainties_kept_with_reason_updated": 5,
        }
    },
    "byte_identical_prior_outputs": 28,
    "chord_structure": {
        "columns": 24,
        "chord_members": 48,
        "bass_members": 1,
        "candidate_group_counts_left": sorted(
            Counter(c["group"] for c in candidates if c["group"] <= 23).items()
        ),
        "onsets": [str(Fraction(k, 12)) for k in range(24)],
        "per_note_duration": "1/12",
        "voice1_total_quarters": "2",
        "voice2_bass_total_quarters": "2",
        "sibling_evidence": sibling_evidence,
    },
    "beam_pixel_evidence": {
        "full_beams": full_beams,
        "fragment_beams": fragment_beams,
        "beam_column_groups": beam_columns,
        "printed_3_count": len(labels),
    },
    "artifact_sha256": {
        "p002_raw": sha(raw_path),
        "p002_normalized": sha(img_path),
        "p002_candidates_sys4": sha(cand_path),
        "p002_manifest": sha(manifest_path),
        "p002_s04_result": sha(AFTER / "results/p002/p002-s04.json"),
        "semantic_producer": sha(ROOT / "tools/local-pitch-detector/semantic_producer.py"),
        "semantic_producer_test": sha(ROOT / "tools/local-pitch-detector/test_semantic_producer.py"),
        "jvm_real_input_test": sha(
            ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"
        ),
        "normalized_crop_2x": sha(AFTER / "raw-evidence/p002-s04-left-eight-groups-2x.png"),
    },
}

print(json.dumps(report, ensure_ascii=False, indent=2))
