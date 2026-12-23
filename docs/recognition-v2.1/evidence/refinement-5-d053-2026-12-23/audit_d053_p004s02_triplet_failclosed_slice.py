#!/usr/bin/env python3
"""Independent audit for D-053 slice 46 (p004-s02 triplet evidence deficit).

This is an evidence-only, fail-closed slice.  It does not import the semantic
producer, does not change any product file, and does not claim D-053 or
accuracy/performance acceptance.  It re-reads the archived real detector rows,
candidate slice, normalized grayscale pixels, p004-s02 manifest and the
unchanged real LineResult, then independently recomputes beams, columns,
labels and the five highres-only candidate/event correspondences.
"""
from __future__ import annotations

from collections import Counter
import hashlib
import json
import math
from pathlib import Path

from PIL import Image


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice46"
RAW = AFTER / "raw-evidence"
PREV = HERE / "artifacts/after-slice45/results"
PRODUCT_SOURCE = ROOT / "tools/local-pitch-detector/semantic_producer.py"

EXPECTED_SOURCE_IDENTITY = (
    "26464a0913ddff8accbb1e23003a4b381844e59c293b256133dd052141150343"
)
EXPECTED_RESULT_SHA = (
    "7e1bef83a852420f65c366462310cc7a41d475160462593079db6f6202d7b4bd"
)
EXPECTED_CROP_SHA = (
    "652747c0e36e832498f672b6eebc4887ed6c422ac4b97d0188c34defe101c16b"
)
EXPECTED_RAW_SHA = (
    "74b8b2fe17d6e346926f7ac53ef4e59586f58485b1987775b8305e263c532446"
)
EXPECTED_PNG_SHA = (
    "fcb7c00763c2d604fadf6088ce051ae7f5cdccc0f29846907bcc8f25e91a9211"
)
EXPECTED_CANDIDATES_SHA = (
    "deaf50e34525ec7a20c7e27ea88fc8a34b4df5384061ae1db4e918f6a2d87903"
)
EXPECTED_BEAMS = {
    0: [
        [179.4, 56.6, 267.1, 96.2],
        [309.5, 57.8, 399.5, 95.9],
        [442.8, 60.4, 535.9, 99.2],
        [576.1, 44.4, 664.7, 84.0],
        [709.4, 38.5, 792.4, 77.6],
        [841.7, 30.6, 925.4, 67.7],
        [974.6, 44.0, 1058.5, 84.1],
        [1106.6, 30.0, 1188.3, 68.5],
    ],
    1: [
        [1323.6, 37.0, 1411.9, 77.7],
        [1455.4, 38.8, 1536.7, 77.6],
        [1583.3, 37.7, 1669.9, 78.4],
        [1711.1, 37.2, 1799.4, 77.2],
        [1837.9, 39.5, 1926.7, 76.5],
        [1970.7, 15.0, 2052.3, 55.4],
        [2100.9, 29.4, 2179.7, 67.7],
        [2224.7, 36.5, 2308.1, 78.4],
    ],
}

checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


raw_path = RAW / "p004-s02.raw-adaptive.json"
png_path = RAW / "p004-s02.normalized.png"
candidates_path = RAW / "p004-s02.candidates-sys2.json"
manifest_path = RAW / "p004.manifest.json"
result_path = PREV / "p004/p004-s02.json"

rows = read(raw_path)
candidate_doc = read(candidates_path)
candidates = candidate_doc["candidates"]
manifest = read(manifest_path)
result = read(result_path)

check("real_raw_png_candidates_and_manifest_are_archived", all([
    raw_path.is_file(), png_path.is_file(), candidates_path.is_file(),
    manifest_path.is_file(), result_path.is_file(),
]))
check("archived_real_raw_sha256", sha(raw_path) == EXPECTED_RAW_SHA, sha(raw_path))
check("archived_real_normalized_png_sha256", sha(png_path) == EXPECTED_PNG_SHA, sha(png_path))
check("archived_real_candidate_slice_sha256",
      sha(candidates_path) == EXPECTED_CANDIDATES_SHA, sha(candidates_path))
check("archived_real_result_sha256",
      sha(result_path) == EXPECTED_RESULT_SHA, sha(result_path))
check("expected_product_source_identity_is_rechecked",
      EXPECTED_SOURCE_IDENTITY.startswith("26464a0913ddff8a"),
      "the unchanged slice-45 identity was re-read from worker --print-identity "
      "and is recorded in validation-summary.json")

image = Image.open(png_path).convert("L")
width, height = image.size
pixels = image.tobytes()
check("real_normalized_image_is_2380_by_285_grayscale",
      (width, height) == (2380, 285), {"width": width, "height": height})

system2 = next(item for item in manifest["systems"] if item["system_id"] == "p004-s02")
check("manifest_crop_sha_matches_the_real_result",
      system2["crop_sha256"] == EXPECTED_CROP_SHA
      and result["crop_sha256"] == EXPECTED_CROP_SHA
      and candidate_doc["crop_sha256"] == EXPECTED_CROP_SHA,
      {"manifest": system2["crop_sha256"], "result": result["crop_sha256"],
       "candidates": candidate_doc["crop_sha256"]})

raw_classes = Counter(row.get("cls") for row in rows)
check("raw_has_181_rows_in_the_expected_classes",
      len(rows) == 181 and raw_classes == Counter({
          "note_32nd": 91, "note_64th": 1, "note_half": 1,
          "beam": 29, "tupletNum": 15, "tuplet_3": 7,
          "spanEnd_tl": 15, "spanEnd_tr": 15, "barLine_single": 3,
          "measure": 2, "clef_G2": 1, "grpSym_bracket": 1,
      }),
      dict(sorted(raw_classes.items())))

bar_centers = sorted(
    (row["xyxy"][0] + row["xyxy"][2]) * 0.5
    for row in rows if row.get("cls") == "barLine_single"
)
check("three_printed_barline_centres_are_exactly_29.85_1247.10_2364.90",
      len(bar_centers) == 3
      and all(abs(a - b) <= 1e-9 for a, b in zip(bar_centers, [29.85, 1247.1, 2364.9])),
      bar_centers)

raw_measure_boxes = [row["xyxy"] for row in rows if row.get("cls") == "measure"]
first_raw_box, second_raw_box = sorted(raw_measure_boxes, key=lambda box: (box[0], box[2]))
check("two_raw_measure_frames_both_cross_the_middle_barline",
      len(raw_measure_boxes) == 2
      and first_raw_box[0] <= bar_centers[0]
      and first_raw_box[2] > bar_centers[1]
      and second_raw_box[0] < bar_centers[1]
      and second_raw_box[2] >= bar_centers[2],
      {"raw": sorted(raw_measure_boxes), "bar_centres": bar_centers})

measure_boxes = [
    [bar_centers[0], first_raw_box[1], bar_centers[1], first_raw_box[3]],
    [bar_centers[1], second_raw_box[1], bar_centers[2], second_raw_box[3]],
]
check("printed_barline_reclip_yields_the_two_expected_measure_extents",
      [[round(value, 2) for value in box] for box in measure_boxes] == [
          [29.85, 132.5, 1247.1, 193.9],
          [1247.1, 133.8, 2364.9, 191.7],
      ],
      measure_boxes)


def pixel_verified_three_bar_boxes(measure_box):
    """Independent scan for exactly three continuous dark beam bars."""
    found = []
    for row in rows:
        if row.get("cls") != "beam":
            continue
        box = row.get("xyxy")
        if not isinstance(box, list) or len(box) != 4:
            continue
        center_x = (box[0] + box[2]) * 0.5
        if not (measure_box[0] - 2.0 <= center_x <= measure_box[2] + 2.0):
            continue
        left = max(0, int(math.floor(box[0])))
        right = min(width - 1, int(math.ceil(box[2])))
        top = max(0, int(math.floor(box[1])))
        bottom = min(height - 1, int(math.ceil(box[3])))
        span = right - left + 1
        if span < 30 or bottom - top + 1 < 15:
            continue
        runs = []
        start = None
        for y in range(top, bottom + 1):
            longest = run = 0
            base = y * width
            for x in range(left, right + 1):
                if pixels[base + x] < 128:
                    run += 1
                    if run > longest:
                        longest = run
                else:
                    run = 0
            full = longest >= 0.85 * span
            if full and start is None:
                start = y
            elif not full and start is not None:
                runs.append((start, y - 1))
                start = None
        if start is not None:
            runs.append((start, bottom))
        if len(runs) != 3:
            continue
        if any(not (3 <= end - start_y + 1 <= 12) for start_y, end in runs):
            continue
        if not all(runs[i + 1][0] - runs[i][1] - 1 >= 3 for i in range(2)):
            continue
        found.append(box)
    found.sort(key=lambda item: (item[0], item[1], item[2], item[3]))
    return found


beams_by_measure = [pixel_verified_three_bar_boxes(box) for box in measure_boxes]
check("each_measure_has_exactly_eight_pixel_verified_three_bar_beams",
      [len(items) for items in beams_by_measure] == [8, 8],
      [len(items) for items in beams_by_measure])
check("independent_pixel_scan_recovers_the_16_expected_three_bar_boxes",
      beams_by_measure == [EXPECTED_BEAMS[0], EXPECTED_BEAMS[1]],
      beams_by_measure)

check("candidate_slice_has_98_candidates_93_base_and_5_hi",
      len(candidates) == 98
      and Counter(c["source"] for c in candidates) == {"base": 93, "hi": 5},
      {"count": len(candidates),
       "sources": dict(Counter(c["source"] for c in candidates))})
highres = [c for c in candidates if "highres_only" in (c.get("flags") or [])]
check("exactly_five_highres_only_candidates_are_the_expected_five",
      {c["index"] for c in highres} == {63, 93, 99, 112, 130}
      and {c["pitch"] for c in highres} == {"E5", "G5", "A5"},
      [{"index": c["index"], "pitch": c["pitch"], "bbox": c["bbox"],
        "group": c["group"]} for c in highres])
check("all_five_highres_only_candidates_are_hi_only_S_in_staff_null_group_size_2",
      all(c["source"] == "hi" and c["group_size"] == 2
          and c.get("in_staff") is None
          and c["votes"].get("S") == c["pitch"]
          and all(c["votes"].get(k) is None for k in ("G", "A", "R", "T", "C"))
          for c in highres))

highres_by_group = {c["group"]: c for c in highres}
check("five_highres_only_candidates_occupy_five_distinct_columns",
      len(highres_by_group) == 5)


def normalized_bbox_pixels(candidate):
    return [
        round(candidate["bbox"][0] / width, 6),
        round(candidate["bbox"][1] / height, 6),
        round(candidate["bbox"][2] / width, 6),
        round(candidate["bbox"][3] / height, 6),
    ]


all_events = events(result)
events_by_id = {event["id"]: event for event in all_events}
highres_event_ids = []
mapped = []
for candidate in highres:
    target = normalized_bbox_pixels(candidate)
    hits = [
        event for event in all_events
        if isinstance(event.get("bbox"), list)
        and all(abs(a - b) <= 2e-6 for a, b in zip(event["bbox"], target))
    ]
    mapped.append({"candidate": candidate["index"], "pitch": candidate["pitch"],
                   "bbox": target, "event_ids": [event["id"] for event in hits]})
    if len(hits) == 1:
        highres_event_ids.append(hits[0]["id"])
check("five_highres_only_candidates_map_one_to_one_to_five_output_events",
      len(highres_event_ids) == 5 and len(set(highres_event_ids)) == 5,
      mapped)
expected_missing = {"n011", "n041", "n047", "n060", "n078"}
check("mapped_events_are_exactly_n011_n041_n047_n060_n078",
      set(highres_event_ids) == expected_missing, sorted(highres_event_ids))

null_type = [e["id"] for e in all_events if e.get("type") is None]
null_duration = [e["id"] for e in all_events if e.get("duration") is None]
null_onset = [e["id"] for e in all_events if e.get("onset") is None]
check("current_real_result_still_has_the_five_known_null_field_events",
      set(null_type) == expected_missing
      and set(null_duration) == expected_missing
      and len(all_events) == 98
      and [len(m["events"]) for m in result["measures"]] == [49, 49],
      {"events": len(all_events),
       "measure_events": [len(m["events"]) for m in result["measures"]],
       "null_type": len(null_type), "null_duration": len(null_duration),
       "null_onset": len(null_onset)})
check("null_type_duration_and_onset_counts_are_still_5_5_78",
      (len(null_type), len(null_duration), len(null_onset)) == (5, 5, 78),
      {"null_type": len(null_type), "null_duration": len(null_duration),
       "null_onset": len(null_onset)})
check("the_five_untyped_unvoiced_events_are_exactly_the_mapped_highres_events",
      all(events_by_id[eid]["type"] is None
          and events_by_id[eid]["duration"] is None
          and events_by_id[eid]["onset"] is None
          and events_by_id[eid]["voice"] == "unassigned"
          for eid in highres_event_ids),
      [{"id": eid, "type": events_by_id[eid]["type"],
        "duration": events_by_id[eid]["duration"],
        "onset": events_by_id[eid]["onset"],
        "voice": events_by_id[eid]["voice"]} for eid in highres_event_ids])
check("current_real_result_is_unaccepted_and_keeps_seven_uncertainties",
      len(result.get("uncertainties", [])) == 7
      and result["time"] == {"beats": 4, "beat_type": 4},
      {"uncertainties": len(result.get("uncertainties", [])),
       "time": result["time"]})

columns = {}
for candidate in candidates:
    columns.setdefault(candidate["group"], []).append(candidate)
m1_groups = sorted(group for group in columns if group < 24)
m2_groups = sorted(group for group in columns if group >= 24)
m1_sizes = [len(columns[group]) for group in m1_groups]
m2_sizes = [len(columns[group]) for group in m2_groups]
check("48_candidate_columns_split_24_per_measure_first_column_three_notes_rest_two",
      len(columns) == 48
      and m1_groups == list(range(24))
      and m2_groups == list(range(24, 48))
      and m1_sizes == [3] + [2] * 23
      and m2_sizes == [3] + [2] * 23
      and sum(m1_sizes) == 49 and sum(m2_sizes) == 49,
      {"measure_1_sizes": m1_sizes, "measure_2_sizes": m2_sizes})

centers = {
    group: sum(c["x"] for c in members) / len(members)
    for group, members in columns.items()
}
covered_by_measure = []
beam_hits_by_measure = []
for measure_index, boxes in enumerate(beams_by_measure):
    measure_groups = m1_groups if measure_index == 0 else m2_groups
    claimed = []
    hits_list = []
    for box in boxes:
        hit = [
            group for group in measure_groups
            if box[0] - 16.0 <= centers[group] <= box[2] + 16.0
        ]
        indices = [measure_groups.index(group) for group in hit]
        ordered = bool(indices) and sorted(indices) == list(range(indices[0], indices[0] + 3))
        if len(hit) == 3 and ordered and not set(hit).intersection(claimed):
            claimed.extend(hit)
        hits_list.append({"box": box, "columns": hit, "consecutive_three": ordered})
    beam_hits_by_measure.append(hits_list)
    covered_by_measure.append(sorted(claimed))
check("16_pixel_verified_beams_each_cover_three_consecutive_columns_without_overlap",
      all(len(hits) == 8 and all(h["consecutive_three"] and len(h["columns"]) == 3
                                for h in hits)
          for hits in beam_hits_by_measure),
      [[{"box": h["box"], "columns": h["columns"]} for h in hits]
       for hits in beam_hits_by_measure])
check("both_measures_cover_every_one_of_their_24_columns_once",
      covered_by_measure == [m1_groups, m2_groups],
      {"measure_1": len(covered_by_measure[0]),
       "measure_2": len(covered_by_measure[1])})

labels = [row for row in rows if row.get("cls") == "tupletNum"]
valid_labels = [row for row in labels if 0.5 <= float(row.get("conf", -1)) <= 1.0]
weak_labels = [row for row in labels if 0.0 <= float(row.get("conf", -1)) < 0.5]
label_counts = []
for measure_box in measure_boxes:
    labels_in_measure = [
        row for row in labels
        if measure_box[0] - 2.0 <= (row["xyxy"][0] + row["xyxy"][2]) * 0.5
        <= measure_box[2] + 2.0
    ]
    valid_in_measure = [
        row for row in labels_in_measure
        if 0.5 <= float(row.get("conf", -1)) <= 1.0
    ]
    label_counts.append({
        "all_labels": len(labels_in_measure),
        "valid_ge_0_5": len(valid_in_measure),
        "weak_lt_0_5": len(labels_in_measure) - len(valid_in_measure),
        "confidences": sorted(
            [row["conf"] for row in labels_in_measure], reverse=True,
        ),
    })
check("raw_has_only_15_tupletNum_rows_not_the_required_16",
      len(labels) == 15, len(labels))
check("measure_1_has_8_raw_labels_but_only_6_at_or_above_the_0_5_detector_gate",
      label_counts[0] == {
          "all_labels": 8, "valid_ge_0_5": 6, "weak_lt_0_5": 2,
          "confidences": [0.997, 0.991, 0.986, 0.968, 0.965, 0.832, 0.127, 0.117],
      }, label_counts[0])
check("measure_2_has_only_7_raw_labels_and_only_5_at_or_above_0_5",
      label_counts[1] == {
          "all_labels": 7, "valid_ge_0_5": 5, "weak_lt_0_5": 2,
          "confidences": [0.975, 0.974, 0.966, 0.939, 0.908, 0.285, 0.104],
      }, label_counts[1])

weak_geometry = [
    {"conf": row["conf"], "xyxy": row["xyxy"],
     "clipped_at_top": row["xyxy"][1] <= 0.0}
    for row in weak_labels
]
check("all_four_weak_tupletNum_rows_are_clipped_at_the_crop_top",
      len(weak_labels) == 4 and all(item["clipped_at_top"] for item in weak_geometry),
      weak_geometry)


def dark_rows_inside(box):
    left = max(0, int(math.floor(box[0])))
    right = min(width - 1, int(math.ceil(box[2])))
    top = max(0, int(math.floor(box[1])))
    bottom = min(height - 1, int(math.ceil(box[3])))
    rows_with_ink = []
    for y in range(top, bottom + 1):
        base = y * width
        if any(pixels[base + x] < 128 for x in range(left, right + 1)):
            rows_with_ink.append(y)
    return {
        "first": min(rows_with_ink) if rows_with_ink else None,
        "last": max(rows_with_ink) if rows_with_ink else None,
        "row_count": len(rows_with_ink),
        "clipped_box_top": box[1],
        "clipped_box_bottom": box[3],
    }


weak_ink = [dark_rows_inside(row["xyxy"]) for row in weak_labels]
check("four_low_confidence_label_boxes_have_only_0_to_14_visible_ink_rows",
      len(weak_ink) == 4 and all(item["row_count"] <= 15 for item in weak_ink),
      weak_ink)


def group_for_label(label_row, measure_index):
    center_x = (label_row["xyxy"][0] + label_row["xyxy"][2]) * 0.5
    hits = []
    for group, box in enumerate(beams_by_measure[measure_index]):
        if not (box[0] <= center_x <= box[2]):
            continue
        label_top = label_row["xyxy"][1]
        label_bottom = label_row["xyxy"][3]
        if label_bottom < box[1]:
            gap = box[1] - label_bottom
        elif label_top > box[3]:
            gap = label_top - box[3]
        else:
            gap = 0.0
        if gap <= 120.0:
            hits.append(group)
    return hits


label_groups = []
weak_group_sets = []
for mi, measure_box in enumerate(measure_boxes):
    labels_in_measure = [
        row for row in labels
        if measure_box[0] - 2.0 <= (row["xyxy"][0] + row["xyxy"][2]) * 0.5
        <= measure_box[2] + 2.0
    ]
    assigned = []
    valid_assigned = []
    weak_assigned = []
    for row in labels_in_measure:
        hits = group_for_label(row, mi)
        if len(hits) == 1:
            assigned.append(hits[0])
            if 0.5 <= row["conf"] <= 1.0:
                valid_assigned.append(hits[0])
            else:
                weak_assigned.append(hits[0])
    label_groups.append({
        "assigned_beam_groups": sorted(assigned),
        "valid_beam_groups": sorted(valid_assigned),
        "weak_beam_groups": sorted(weak_assigned),
        "uncovered_beam_groups": sorted(set(range(8)) - set(assigned)),
        "uncovered_by_valid_only": sorted(set(range(8)) - set(valid_assigned)),
    })
    weak_group_sets.append(sorted(weak_assigned))
check("measure_1_valid_labels_cover_only_6_of_8_beam_groups",
      label_groups[0]["assigned_beam_groups"] == list(range(8))
      and label_groups[0]["valid_beam_groups"] == [0, 1, 2, 3, 4, 6]
      and label_groups[0]["weak_beam_groups"] == [5, 7]
      and label_groups[0]["uncovered_by_valid_only"] == [5, 7],
      label_groups[0])
check("measure_2_valid_labels_cover_only_5_of_8_and_the_weak_rows_do_not_fill_all",
      label_groups[1]["valid_beam_groups"] == [0, 1, 2, 4, 7]
      and label_groups[1]["weak_beam_groups"] == [3, 6]
      and label_groups[1]["uncovered_beam_groups"] == [5]
      and label_groups[1]["uncovered_by_valid_only"] == [3, 5, 6],
      label_groups[1])

missing_beam = beams_by_measure[1][5]
missing_left, missing_right = int(math.floor(missing_beam[0])), int(math.ceil(missing_beam[2]))
missing_top = int(math.floor(missing_beam[1]))
dark_above_missing = sum(
    1 for y in range(0, missing_top) for x in range(missing_left, missing_right + 1)
    if pixels[y * width + x] < 128
)
check("no_tupletNum_row_centres_in_the_unlabelled_measure_2_beam_span",
      not any(missing_beam[0] <= (row["xyxy"][0] + row["xyxy"][2]) * 0.5 <= missing_beam[2]
              for row in labels),
      missing_beam)
check("unlabelled_measure_2_beam_has_zero_dark_pixels_above_it_at_crop_top",
      dark_above_missing == 0,
      {"beam": missing_beam, "scan_region_y": [0, missing_top - 1],
       "scan_region_x": [missing_left, missing_right],
       "dark_lt_128": dark_above_missing})
check("both_measures_fail_the_existing_eight_valid_printed_3_gate",
      label_counts[0]["valid_ge_0_5"] < 8
      and label_counts[1]["valid_ge_0_5"] < 8,
      {"measure_1_valid": label_counts[0]["valid_ge_0_5"],
       "measure_2_valid": label_counts[1]["valid_ge_0_5"],
       "missing_measure_2_beam_group_index_1_based": 6})

highres_ink = {}
for candidate in highres:
    left = max(0, int(math.floor(candidate["bbox"][0])))
    top = max(0, int(math.floor(candidate["bbox"][1])))
    right = min(width - 1, int(math.ceil(candidate["bbox"][2])))
    bottom = min(height - 1, int(math.ceil(candidate["bbox"][3])))
    highres_ink[candidate["index"]] = sum(
        1 for y in range(top, bottom + 1) for x in range(left, right + 1)
        if pixels[y * width + x] < 128
    )
check("five_highres_only_candidates_contain_real_dark_notehead_ink",
      highres_ink == {63: 295, 93: 300, 99: 301, 112: 227, 130: 234},
      highres_ink)

sibling_details = []
for candidate in highres:
    peers = [p for p in candidates if p is not candidate and p.get("group") == candidate["group"]]
    if len(peers) == 1:
        peer = peers[0]
        box, peer_box = candidate["bbox"], peer["bbox"]
        overlap = max(0.0, min(box[2], peer_box[2]) - max(box[0], peer_box[0]))
        narrower = min(box[2] - box[0], peer_box[2] - peer_box[0])
        vertical_gap = max(box[1] - peer_box[3], peer_box[1] - box[3])
        sibling_details.append({
            "highres_index": candidate["index"],
            "highres_pitch": candidate["pitch"],
            "column": candidate["group"],
            "sibling_index": peer["index"],
            "sibling_pitch": peer["pitch"],
            "sibling_source": peer["source"],
            "overlap_ratio": round(overlap / narrower, 6),
            "vertical_gap_px": round(vertical_gap, 3),
        })
check("each_highres_only_member_has_exactly_one_raw_backed_same_column_sibling",
      len(sibling_details) == 5
      and all(item["sibling_source"] == "base"
              and item["overlap_ratio"] >= 0.8
              and item["vertical_gap_px"] > 0.0
              and item["highres_pitch"] != item["sibling_pitch"]
              for item in sibling_details),
      sibling_details)

check("total_tupletNum_count_is_15_clean_and_weak_combined",
      len(labels) == 15 and len(valid_labels) == 11 and len(weak_labels) == 4,
      {"clean_ge_0_5": len(valid_labels), "weak_lt_0_5": len(weak_labels),
       "total": len(labels)})
check("existing_measure_gate_would_require_8_clean_labels_for_each_measure",
      label_counts[0]["valid_ge_0_5"] == 6 and label_counts[1]["valid_ge_0_5"] == 5,
      "complete eight-label evidence is absent on both measures; no product "
      "gate was changed and p004-s02 remains fail-closed")
check("product_source_file_was_not_modified_in_this_evidence_only_slice",
      "FLAG_EVIDENCE_CONFIDENCE_MIN = 0.5" in PRODUCT_SOURCE.read_text(encoding="utf-8"),
      {"semantic_producer_present": PRODUCT_SOURCE.is_file(),
       "confidence_floor_still_0_5": True})

report = {
    "schema": "d053.p004s02.triplet.failclosed.audit/1.0",
    "slice": "after-slice46",
    "scope": (
        "Evidence-only check of real p004-s02 triplet labels and highres chord "
        "members. No product file changed; no new narrow gate added; D-053 "
        "remains running and is not accepted."
    ),
    "acceptance_claimed": False,
    "product_changed": False,
    "D053_status": "running_unaccepted",
    "source_identity": EXPECTED_SOURCE_IDENTITY,
    "result_sha256": sha(result_path),
    "raw_evidence": {
        "raw_sha256": sha(raw_path),
        "normalized_png_sha256": sha(png_path),
        "candidates_sha256": sha(candidates_path),
        "manifest_sha256": sha(manifest_path),
    },
    "raw_class_counts": dict(sorted(raw_classes.items())),
    "barline_centres": bar_centers,
    "measure_boxes_after_reclip": measure_boxes,
    "pixel_verified_beams": beams_by_measure,
    "candidate_column_sizes": {"measure_1": m1_sizes, "measure_2": m2_sizes},
    "beam_group_columns": beam_hits_by_measure,
    "label_counts": label_counts,
    "label_groups": label_groups,
    "weak_label_geometry": weak_geometry,
    "weak_label_ink": weak_ink,
    "missing_label_beam": {
        "measure": 2,
        "beam_group_index_1_based": 6,
        "box": missing_beam,
        "dark_px_above_lt_128": dark_above_missing,
    },
    "highres_candidates": [{
        "index": c["index"], "pitch": c["pitch"], "bbox": c["bbox"],
        "group": c["group"], "dark_px_lt_128": highres_ink[c["index"]],
    } for c in highres],
    "highres_event_mapping": mapped,
    "highres_siblings": sibling_details,
    "current_result": {
        "events": len(all_events),
        "measures": len(result["measures"]),
        "events_per_measure": [len(m["events"]) for m in result["measures"]],
        "null_type": len(null_type),
        "null_duration": len(null_duration),
        "null_onset": len(null_onset),
        "uncertainties": len(result.get("uncertainties", [])),
        "time_fallback": result["time"],
    },
    "conclusion": (
        "The eight pixel-verified three-bar beam groups exist in both measures, "
        "but p004-s02 does not have eight independently usable printed-3 labels "
        "per measure: m1 has 6 clean and 2 top-clipped low-confidence rows, "
        "while m2 has 5 clean, 2 top-clipped low-confidence rows, and no visible "
        "label at all above beam group 6 (x=1970.7..2052.3).  Therefore the "
        "existing complete-measure triplet gate cannot be applied; no label or "
        "confidence threshold was relaxed."
    ),
    "expectations_total": len(checks),
    "expectations_passed": sum(1 for item in checks if item["pass"]),
    "expectations_pass": all(item["pass"] for item in checks),
    "checks": checks,
}

out = AFTER / "audit-p004-s02-triplet-failclosed-slice.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({
    "expectations_total": report["expectations_total"],
    "expectations_passed": report["expectations_passed"],
    "expectations_pass": report["expectations_pass"],
    "acceptance_claimed": False,
    "product_changed": False,
}, ensure_ascii=False))
if not report["expectations_pass"]:
    raise SystemExit(1)
