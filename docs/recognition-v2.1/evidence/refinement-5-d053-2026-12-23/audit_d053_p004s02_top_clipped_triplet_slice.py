#!/usr/bin/env python3
"""Independent audit of D-053 slice 51 (p004-s02 top-clipped triplet labels).

Does not import semantic_producer, worker, adapter or app.  Uses the standard
library to decode the real normalized crop and PDFBox page render, independently
verifies the pixel beams/labels/shared-head stems, compares all 29 real outputs
with the previous slice, checks the schema/identity/test artifacts, and records
explicit limitations.  acceptance_claimed is always false: D-053 is wider than
this one-line increment.
"""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
import struct
import zlib
import xml.etree.ElementTree as ET

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice51"
BEFORE = HERE / "artifacts/after-slice50/results"
RAW_EVIDENCE = HERE / "artifacts/after-slice46/raw-evidence"
PAGE_RENDER = AFTER / "raw-evidence/p004-page5.pdfbox-600dpi.png"
OLD = "bf60687217d6df43a6674e60059a93ac1acfe561aac9d557c4a58f57cb454953"
NEW = "7ed43071bfd3f24638de920af02eec04831257241789253a26798d2a2c9687e6"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
TARGET = "r5/p004-s02.json"
WARN_TOP = "beamed_chord_triplet_labels_recovered_from_top_clipped_ink_backed_printed_3"
WARN_ONE = (
    "beamed_chord_triplet_measure_all_seven_visible_printed_3_labels_top_clipped_"
    "one_identical_unlabelled_three_bar_group_matched_to_independent_half_bass_clock"
)
WARN_SIBLING = (
    "beamed_chord_triplets_and_missing_members_recovered_from_same_column_sibling_"
    "and_pixel_verified_three_bar_beams_with_printed_3"
)
WARN_SHARED = (
    "shared_notehead_with_pixel_verified_upward_beam_stem_and_plain_downward_stem_"
    "projected_as_second_voice_quarter"
)
WARN_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
WARN_TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"
REQUIRED_APP_TEST = "realP004S02TopClippedTripletsAndSharedHeadQuarterEnterWholeLineProofreading"

checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def flatten(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def load_gray_png(path: Path):
    """Decode one non-interlaced 8-bit grayscale PNG using stdlib only."""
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
            width, height, depth, color, comp, filt, interlace = struct.unpack(
                ">IIBBBBB", payload,
            )
            if (depth, color, comp, filt, interlace) != (8, 0, 0, 0, 0):
                raise ValueError("audit decoder expects grayscale PNG")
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


def junit_counts(base: Path, required_test: str | None = None):
    files = sorted(base.glob("TEST-*.xml"))
    counts = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    test_passed = None
    for path in files:
        root = ET.parse(path).getroot()
        for key in counts:
            counts[key] += int(root.attrib.get(key, 0))
        for case in root.iter("testcase"):
            if required_test and required_test in case.attrib.get("name", ""):
                test_passed = not any(
                    child.tag in ("failure", "error", "skipped") for child in case
                )
    return {"files": len(files), **counts, "required_test_passed": test_passed}


def count_dark(pixels: bytes, width: int, height: int, box: list[float], threshold: int) -> int:
    left = max(0, int(math.floor(box[0])))
    right = min(width - 1, int(math.ceil(box[2])))
    top = max(0, int(math.floor(box[1])))
    bottom = min(height - 1, int(math.ceil(box[3])))
    if right < left or bottom < top:
        return 0
    return sum(
        1 for y in range(top, bottom + 1) for x in range(left, right + 1)
        if pixels[y * width + x] < threshold
    )


def three_bar_boxes(raw_rows, measure_box, width, height, pixels):
    """Independently test each raw beam box for exactly three full bars."""
    out = []
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        conf = row.get("conf")
        if not isinstance(conf, (int, float)) or isinstance(conf, bool) or not (0.0 <= conf <= 1.0):
            continue
        box = [float(v) for v in row["xyxy"]]
        if not (measure_box[0] - 2.0 <= (box[0] + box[2]) * 0.5 <= measure_box[2] + 2.0):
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
            for x in range(left, right + 1):
                if pixels[y * width + x] < 128:
                    run += 1
                    longest = max(longest, run)
                else:
                    run = 0
            if longest >= 0.85 * span:
                if start is None:
                    start = y
            elif start is not None:
                runs.append((start, y - 1))
                start = None
        if start is not None:
            runs.append((start, bottom))
        if len(runs) != 3:
            continue
        if any(not (3 <= end - start + 1 <= 12) for start, end in runs):
            continue
        if any(runs[i + 1][0] - runs[i][1] - 1 < 3 for i in range(2)):
            continue
        out.append({"box": box, "bars": runs})
    out.sort(key=lambda item: (item["box"][0], item["box"][1], item["box"][2], item["box"][3]))
    return out


def main() -> None:
    new_files = {}
    for path in sorted((AFTER / "results/r5").glob("*.json")):
        new_files[f"r5/{path.name}"] = path
    for path in sorted((AFTER / "results/d050").glob("*.json")):
        new_files[f"d050/{path.name}"] = path
    old_files = {rel: BEFORE / rel for rel in new_files}
    check(
        "same 29 real systems in before and after",
        len(new_files) == 29 and all(p.is_file() for p in old_files.values()),
        {"new": len(new_files), "old_present": sum(p.is_file() for p in old_files.values())},
    )
    changed = [
        rel for rel in sorted(new_files)
        if old_files[rel].read_bytes() != new_files[rel].read_bytes()
    ]
    check("exactly p004-s02 changed among the 29 real systems", changed == [TARGET], changed)

    old_doc = read(old_files[TARGET])
    new_doc = read(new_files[TARGET])
    old_events = flatten(old_doc)
    new_events = flatten(new_doc)
    old_by_id = {event["id"]: event for event in old_events}
    new_by_id = {event["id"]: event for event in new_events}

    check("old p004-s02 hash matches slice50 record", sha(old_files[TARGET]) == "7e1bef83a852420f65c366462310cc7a41d475160462593079db6f6202d7b4bd", sha(old_files[TARGET]))
    check("new p004-s02 hash is the recorded new LineResult", sha(new_files[TARGET]) == "a7a7631141e56e292d7ffb8e582ae47f1c8031d507563fd02c1d07ac884699a4" and sha(new_files[TARGET]) != sha(old_files[TARGET]), sha(new_files[TARGET]))
    check("old and new p004-s02 have 2 measures", len(old_doc["measures"]) == 2 and len(new_doc["measures"]) == 2)
    check("new p004-s02 measures are [50,49] not old [49,49]", [len(m["events"]) for m in old_doc["measures"]] == [49, 49] and [len(m["events"]) for m in new_doc["measures"]] == [50, 49])
    check("99 events equals old 98 plus exactly n099", set(new_by_id) - set(old_by_id) == {"n099"} and not (set(old_by_id) - set(new_by_id)) and len(new_events) == 99)
    check("all new p004-s02 type/duration/onset are concrete", all(e.get("type") is not None and e.get("duration") is not None and e.get("onset") is not None for e in new_events))
    check("old p004-s02 was 5 type / 5 duration / 78 onset null", sum(e.get("type") is None for e in old_events) == 5 and sum(e.get("duration") is None for e in old_events) == 5 and sum(e.get("onset") is None for e in old_events) == 78)
    check("new p004-s02 types are 97 32nd + 1 quarter + 1 half", [sum(e.get("type") == t for e in new_events) for t in ("32nd", "quarter", "half")] == [97, 1, 1])
    check("new p004-s02 voices are 97 voice1 + 2 voice2", sum(e.get("voice") == "1" for e in new_events) == 97 and sum(e.get("voice") == "2" for e in new_events) == 2)
    check("97 chord notes are 32nd 1/12 triplet 3:2", all(e.get("type") == "32nd" and e.get("duration") == "1/12" and e.get("tuplet") == {"actual": 3, "normal": 2} for e in new_events if e.get("voice") == "1"))
    check("no rests, graces, dots or relation changes in p004-s02", all(e.get("kind") == "note" and not e.get("rest") and not e.get("grace") and e.get("dots") == 0 for e in new_events) and all(old_by_id[i].get("tie") == new_by_id[i].get("tie") and old_by_id[i].get("slur") == new_by_id[i].get("slur") and old_by_id[i].get("bbox") == new_by_id[i].get("bbox") and old_by_id[i].get("confidence") == new_by_id[i].get("confidence") for i in old_by_id))

    old_fields = ["step", "alter", "octave", "type", "duration", "onset", "voice", "dots", "grace", "tuplet", "bbox", "confidence", "tie", "slur", "rest", "notehead"]
    changed_fields = {f: sum(old_by_id[i].get(f) != new_by_id[i].get(f) for i in old_by_id) for f in old_fields}
    check("exact old-ID field delta is type6 duration97 onset92 voice5 tuplet97; pitch/bbox/confidence/relations unchanged",
          changed_fields == {"step": 0, "alter": 0, "octave": 0, "type": 6, "duration": 97, "onset": 92, "voice": 5, "dots": 0, "grace": 0, "tuplet": 97, "bbox": 0, "confidence": 0, "tie": 0, "slur": 0, "rest": 0, "notehead": 0},
          changed_fields)
    missing_ids = {"n011", "n041", "n047", "n060", "n078"}
    check("five raw-row-missing IDs are the five voice/type recovered events", {i for i, e in new_by_id.items() if e.get("voice") == "2" and e.get("type") == "32nd"} == set() and {i for i in old_by_id if old_by_id[i].get("voice") == "unassigned"} == missing_ids and all(new_by_id[i].get("voice") == "1" for i in missing_ids))

    old_time = old_doc.get("time") or {}
    new_time = new_doc.get("time") or {}
    check("old time 4/4 fallback becomes new 2/4 derived", (old_time.get("beats"), old_time.get("beat_type")) == (4, 4) and (new_time.get("beats"), new_time.get("beat_type")) == (2, 4))

    new_ids = [u.get("id") for u in new_doc["uncertainties"]]
    check("new p004-s02 uncertainties are 5 missing + derived time + key fallback", len(new_doc["uncertainties"]) == 7 and new_ids == ["sem-missing-001", "sem-missing-002", "sem-missing-003", "sem-missing-004", "sem-missing-005", "sem-time-derived-001", "sem-key-fallback-001"])
    old_time_fb = [u for u in old_doc["uncertainties"] if u.get("id") == "sem-time-fallback-001"]
    check("old time fallback uncertainty was explicitly present and is gone", len(old_time_fb) == 1 and "sem-time-fallback-001" not in new_ids)
    missing_reasons = {u["event_id"]: u["reason"] for u in new_doc["uncertainties"] if str(u.get("id", "")).startswith("sem-missing-")}
    check("3 m1 missing reasons say eight groups/one printed 3 each; 2 m2 reasons say seven top-clipped labels + half-bass context",
          len(missing_reasons) == 5 and sum("one printed 3 each establish" in missing_reasons[i] for i in ("n011", "n041", "n047")) == 3 and sum("seven top-clipped ink-backed printed 3 labels" in missing_reasons[i] for i in ("n060", "n078")) == 2)

    wm1 = new_doc["measures"][0]["warnings"]
    wm2 = new_doc["measures"][1]["warnings"]
    check("both new measures carry sibling + top-clipped + derived-time warnings", WARN_SIBLING in wm1 and WARN_SIBLING in wm2 and WARN_TOP in wm1 and WARN_TOP in wm2 and WARN_DERIVED in wm1 and WARN_DERIVED in wm2 and WARN_TIME_FALLBACK not in wm1 and WARN_TIME_FALLBACK not in wm2)
    check("only m2 carries the one-unlabelled-group context warning; m1 does not", WARN_ONE in wm2 and WARN_ONE not in wm1)
    check("m1 only carries the shared-head second-voice-quarter warning", WARN_SHARED in wm1 and WARN_SHARED not in wm2)
    check("old warnings had time fallback not derived", WARN_TIME_FALLBACK in old_doc["measures"][0]["warnings"] and WARN_DERIVED not in old_doc["measures"][0]["warnings"])

    width, height, pixels = load_gray_png(RAW_EVIDENCE / "p004-s02.normalized.png")
    raw = read(RAW_EVIDENCE / "p004-s02.raw-adaptive.json")
    check("real p004-s02 normalized crop is 2380x285", (width, height) == (2380, 285), {"width": width, "height": height, "sha256": sha(RAW_EVIDENCE / "p004-s02.normalized.png")})

    # Each measure is half of this system; boundaries are the raw bar-line scale.
    for mi, (lo, hi) in enumerate(((0.0, 1247.1), (1247.1, 2380.0))):
        measure_box = [lo, 0.0, hi, float(height)]
        beams = three_bar_boxes(raw, measure_box, width, height, pixels)
        check(f"m{mi+1}: exactly eight pixel-verified three-bar beam boxes", len(beams) == 8, {"count": len(beams), "bars": [b["bars"] for b in beams]})
        # Independent x-centres of the 24 printed chord columns from the new voice1 events.
        voice1 = [e for e in new_doc["measures"][mi]["events"] if e.get("voice") == "1"]
        by_onset = {}
        for e in voice1:
            by_onset.setdefault(e["onset"], []).append(e)
        check(f"m{mi+1}: voice1 has 24 distinct onsets and every onset has at least two chord members",
              len(by_onset) == 24 and all(len(v) >= 2 for v in by_onset.values()) and len(voice1) in (48, 49),
              {"onsets": len(by_onset), "voice1": len(voice1), "column_sizes": [len(v) for _, v in sorted(by_onset.items(), key=lambda kv: (int(kv[0].split('/')[0]) / (int(kv[0].split('/')[1]) if '/' in kv[0] else 1)))]})
        centers = []
        for onset in sorted(by_onset, key=lambda s: (int(s.split("/")[0]) / int(s.split("/")[1]) if "/" in s else float(s))):
            xs = [((e["bbox"][0] + e["bbox"][2]) * 0.5) * width for e in by_onset[onset]]
            centers.append(sum(xs) / len(xs))
        check(f"m{mi+1}: 24 distinct numeric column centres", len(centers) == 24 and all(c > 0 for c in centers) and len(set(round(c, 2) for c in centers)) == 24, [round(c, 1) for c in centers])
        covered = set()
        claims = [0] * len(beams)
        for bi, beam in enumerate(beams):
            box = beam["box"]
            hit = [ci for ci, c in enumerate(centers) if box[0] - 16.0 <= c <= box[2] + 16.0]
            if len(hit) == 3 and all((hit[k] + 1) == hit[k + 1] for k in range(2)):
                covered.update(hit)
            else:
                hit = []
            true_center = "yes" if hit else "no"
            if true_center == "no":
                claims[bi] = -999
        check(f"m{mi+1}: eight beam boxes each span exactly three consecutive columns and cover all 24 once", all(c != -999 for c in claims) and len(covered) == 24)
        # Accepted labels: high confidence, or low-confidence box crossing top edge with visible ink.
        label_rows = []
        for row in raw:
            if row.get("cls") != "tupletNum":
                continue
            box = [float(v) for v in row.get("xyxy", [])]
            if len(box) != 4:
                continue
            cx = (box[0] + box[2]) * 0.5
            if lo - 2.0 <= cx <= hi + 2.0:
                label_rows.append((row, box))
        accepted = []
        for row, box in label_rows:
            conf = row.get("conf")
            if isinstance(conf, (int, float)) and conf >= 0.5:
                accepted.append({"row": row, "box": box, "mode": "high", "ink": count_dark(pixels, width, height, box, 128)})
            elif isinstance(conf, (int, float)) and 0.0 < conf < 0.5 and box[1] <= 0.5 and box[3] > 0.0:
                ink = count_dark(pixels, width, height, box, 128)
                if ink >= 8:
                    accepted.append({"row": row, "box": box, "mode": "top_clipped_low", "ink": ink})
        for item in accepted:
            lx = (item["box"][0] + item["box"][2]) * 0.5
            containing = []
            for bi, beam in enumerate(beams):
                bb = beam["box"]
                if not (bb[0] <= lx <= bb[2]):
                    continue
                if item["box"][3] < bb[1]:
                    gap = bb[1] - item["box"][3]
                elif item["box"][1] > bb[3]:
                    gap = item["box"][1] - bb[3]
                else:
                    gap = 0.0
                if gap <= 120.0:
                    containing.append(bi)
            if len(containing) == 1:
                bi = containing[0]
                if claims[bi] != -999:
                    claims[bi] += 1
        if mi == 0:
            check("m1: all 8 raw labels accepted (6 high + 2 top-clipped low with ink), one per beam", len(label_rows) == 8 and len(accepted) == 8 and sum(a["mode"] == "high" for a in accepted) == 6 and sum(a["mode"] == "top_clipped_low" for a in accepted) == 2 and all(a["ink"] >= 8 for a in accepted if a["mode"] == "top_clipped_low") and all(claims[i] == 1 for i in range(8)), {"raw_labels": len(label_rows), "accepted": [(a["mode"], a["ink"], round(a["row"]["conf"], 3)) for a in accepted], "claims": claims})
        else:
            check("m2: all 7 raw labels accepted (5 high + 2 top-clipped low with ink), 7 beams claimed once and one identical interior beam unlabelled", len(label_rows) == 7 and len(accepted) == 7 and sum(a["mode"] == "high" for a in accepted) == 5 and sum(a["mode"] == "top_clipped_low" for a in accepted) == 2 and all(a["ink"] >= 8 for a in accepted if a["mode"] == "top_clipped_low") and sum(c == 1 for c in claims) == 7 and claims.count(0) == 1 and claims.index(0) == 5 and all(a["box"][1] <= 0.5 for a in accepted), {"raw_labels": len(label_rows), "accepted": [(a["mode"], a["ink"], round(a["row"]["conf"], 3), a["box"][1]) for a in accepted], "claims": claims})
        # duration arithmetic: 24 triplet columns x 1/12 equals 2 quarters.
        check(f"m{mi+1}: voice1 clock is 24 columns x 1/12 = 2 quarters", len(voice1) > 0 and sum(1 for onset in by_onset if len(by_onset[onset]) > 0) == 24 and all(e["duration"] == "1/12" for e in voice1))

    # Independent pixel proof of the shared-head quarter n099: filled head, plain narrow downward stem, visible blank tail, upward stem into a confident raw beam.
    n099 = new_by_id["n099"]
    n003 = new_by_id["n003"]
    check("n099 is a voice2 quarter at onset 0 sharing n003 A3's bbox/confidence/pitch",
          n099.get("voice") == "2" and n099.get("type") == "quarter" and n099.get("duration") == "1" and n099.get("onset") == "0" and n099.get("tuplet") is None and n099.get("dots") == 0 and n099.get("grace") is False and n099.get("bbox") == n003.get("bbox") and n099.get("confidence") == n003.get("confidence") and (n099.get("step"), n099.get("alter"), n099.get("octave")) == (n003.get("step"), n003.get("alter"), n003.get("octave")) == ("A", 0, 3), {k: n099.get(k) for k in ("step", "alter", "octave", "type", "duration", "voice", "onset", "bbox", "confidence")})
    box_px = [n099["bbox"][0] * width, n099["bbox"][1] * height, n099["bbox"][2] * width, n099["bbox"][3] * height]
    dark_head = count_dark(pixels, width, height, box_px, 128)
    check("n099 shared notehead has at least 200 dark pixels in its bbox", dark_head >= 200, {"bbox_px": [round(v, 2) for v in box_px], "dark_lt128": dark_head})
    # Down stem threshold <210, scan start near bottom of head and down 85 rows.
    y_start = max(0, int(round(box_px[3])) - 4)
    y_stop = min(height - 1, int(round(box_px[3])) + 85)
    best_down = (0, 0, 0, -1)
    for x in range(max(0, int(math.floor(box_px[0])) - 3), min(width - 1, int(math.ceil(box_px[2])) + 3) + 1):
        start = None
        for y in range(y_start, y_stop + 1):
            dark = pixels[y * width + x] < 210
            if dark and start is None:
                start = y
            elif not dark and start is not None:
                if y - start > best_down[0]:
                    best_down = (y - start, start, y - 1, x)
                start = None
        if start is not None and y_stop - start + 1 > best_down[0]:
            best_down = (y_stop - start + 1, start, y_stop, x)
    length, start_y, end_y, x_down = best_down
    tail_blank = sum(1 for y in range(end_y + 1, height) if all(pixels[y * width + x] >= 210 for x in range(max(0, x_down - 3), min(width - 1, x_down + 3) + 1)))
    check("n099 has a continuous narrow downward stem >=40px and >=10 visible blank rows below its tip", length >= 40 and end_y > box_px[3] + 30 and tail_blank >= 10, {"run": [x_down, start_y, end_y], "length": length, "blank_rows_below_to_bottom": tail_blank})
    # Upward stem: threshold <210 continuous from a confident raw beam above into the head.
    up = (0, 0, 0, -1, None)
    for x in range(max(0, int(math.ceil(box_px[2])) - 4), min(width - 1, int(math.ceil(box_px[2])) + 2) + 1):
        for row in raw:
            if row.get("cls") != "beam" or not isinstance(row.get("conf"), (int, float)) or row["conf"] < 0.5:
                continue
            bb = [float(v) for v in row["xyxy"]]
            if bb[3] > box_px[1] - 20.0 or bb[3] < 0.0 or bb[2] - bb[0] < 20.0 or bb[2] < x - 2 or bb[0] > x + 2:
                continue
            scan_start = max(0, int(math.floor(bb[1])))
            scan_end = min(height - 1, int(math.floor(box_px[1])) + 8)
            run_start = None
            longest = (0, 0, 0)
            for y in range(scan_start, scan_end + 1):
                if pixels[y * width + x] < 210:
                    if run_start is None:
                        run_start = y
                elif run_start is not None:
                    if y - run_start > longest[0]:
                        longest = (y - run_start, run_start, y - 1)
                    run_start = None
            if run_start is not None and scan_end - run_start + 1 > longest[0]:
                longest = (scan_end - run_start + 1, run_start, scan_end)
            if longest[0] > up[0] and longest[0] >= 40 and longest[1] <= bb[3] + 2.0 and longest[2] >= int(math.floor(box_px[1])) + 4:
                up = (longest[0], longest[1], longest[2], x, bb)
    check("n099 has an upward stem >=40px continuously connecting to a confident raw beam above", up[0] >= 40, {"run": [up[3], up[1], up[2]], "length": up[0], "covering_beam": up[4]})

    # Whole-source page evidence: the PDFBox 600dpi p004 render shows ink for the missing label ABOVE the old S1 crop's top.
    pw, ph, page_pixels = load_gray_png(PAGE_RENDER)
    check("PDFBox 600dpi source page render is 4958x7016", (pw, ph) == (4958, 7016), {"width": pw, "height": ph})
    # Old S1 crop top is page y=1681; group 13's printed 3 sits above it in the full page.
    above_box = [4180.0, 1625.0, 4215.0, 1670.0]
    above_ink = count_dark(page_pixels, pw, ph, above_box, 180)
    old_norm_top_ink = count_dark(pixels, width, height, [1970.0, 0.0, 2052.0, 13.0], 128)
    check("full 600dpi page has printed-3 ink above the old crop top (y1625-1670) but old normalized crop has zero dark<128 pixels for that group in its top 13 rows", above_ink >= 30 and old_norm_top_ink == 0, {"page_above_crop_dark_lt180": above_ink, "old_normalized_top13_dark_lt128": old_norm_top_ink})

    # Negative experiment stored in this slice: a naive S1 top-extension recovered labels but regressed detector fields;
    # it was not adopted.  These checks only substantiate that the final package is not the expanded-crop one.
    neg_dir = AFTER / "negative-expanded-s1/results/r5"
    if (neg_dir / "p004-s02.json").is_file():
        neg2 = read(neg_dir / "p004-s02.json")
        neg3 = read(neg_dir / "p004-s03.json")
        check("rejected experiment: widened S1 crop gave p004-s02 7 null types and p004-s03 5 null types, so it was not adopted", sum(e.get("type") is None for e in flatten(neg2)) == 7 and sum(e.get("type") is None for e in flatten(neg3)) == 5, {"p004-s02_null_types": sum(e.get("type") is None for e in flatten(neg2)), "p004-s03_null_types": sum(e.get("type") is None for e in flatten(neg3))})

    # Global totals before and after.
    def totals(root):
        out = {"events": 0, "notes": 0, "rests": 0, "null_type": 0, "null_duration": 0, "null_onset": 0, "uncertainties": 0, "tie_endpoints": 0, "slur_endpoints": 0}
        for rel, path in new_files.items():
            d = read(root / rel)
            ev = flatten(d)
            out["events"] += len(ev)
            out["notes"] += sum(e.get("kind") == "note" for e in ev)
            out["rests"] += sum(e.get("kind") == "rest" for e in ev)
            out["null_type"] += sum(e.get("type") is None for e in ev)
            out["null_duration"] += sum(e.get("duration") is None for e in ev)
            out["null_onset"] += sum(e.get("onset") is None for e in ev)
            out["uncertainties"] += len(d["uncertainties"])
            out["tie_endpoints"] += sum(bool(e.get("tie")) for e in ev)
            out["slur_endpoints"] += sum(bool(e.get("slur")) for e in ev)
        return out
    before_totals = totals(BEFORE)
    after_totals = totals(AFTER / "results")
    check("all 29 real outputs have no null type/duration/onset after this slice", after_totals["null_type"] == 0 and after_totals["null_duration"] == 0 and after_totals["null_onset"] == 0, after_totals)
    check("global totals move only 1545->1546 events, 1529->1530 notes; 16 rests, 123 uncertainties, tie16/slur76 unchanged",
          before_totals == {"events": 1545, "notes": 1529, "rests": 16, "null_type": 5, "null_duration": 5, "null_onset": 78, "uncertainties": 123, "tie_endpoints": 16, "slur_endpoints": 76}
          and after_totals == {"events": 1546, "notes": 1530, "rests": 16, "null_type": 0, "null_duration": 0, "null_onset": 0, "uncertainties": 123, "tie_endpoints": 16, "slur_endpoints": 76},
          {"before": before_totals, "after": after_totals})

    # Identity and lock binding.
    lock = read(ROOT / "tools/local-pitch-detector/lock.json")
    worker_identity = read(AFTER / "lock-identity.json")
    app_text = (ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt").read_text(encoding="utf-8")
    check("new composite source identity is bound in lock.json, worker identity file and App constant", lock.get("source_sha256") == NEW and worker_identity.get("source_sha256") == NEW and f'"{NEW}"' in app_text)
    check("weights/params/device/model identity unchanged from slice50", lock.get("weights_sha256") == WEIGHTS and lock.get("params_hash") == PARAMS and lock.get("device") == "cpu" and worker_identity.get("weights_sha256") == WEIGHTS and worker_identity.get("params_hash") == PARAMS and OLD != NEW)

    # Every real run log binds all 29 result hashes/counts and the new identity.
    bound = 0
    for log in sorted((AFTER / "logs").glob("*.stdout")):
        if log.stem in ("audit", "field-score", "prepare") or "build" in log.stem:
            continue
        try:
            payload = json.loads(log.read_text(encoding="utf-8"))
        except Exception:
            continue
        if "systems_recognized" not in payload:
            continue
        check(f"{log.stem} stdout identity binds {NEW[:8]} / weights / params", payload.get("source_sha256") == NEW and payload.get("weights_sha256") == WEIGHTS and payload.get("params_hash") == PARAMS and payload.get("systems_recognized") == len(payload.get("systems", [])), {"systems": payload.get("systems_recognized"), "source_sha256": payload.get("source_sha256")})
        sub = "d050" if log.stem == "d050" else "r5"
        for s in payload.get("systems", []):
            path = AFTER / "results" / sub / f"{s['system_id']}.json"
            if path.is_file():
                raw_bytes = path.read_bytes()
                doc = read(path)
                ev = flatten(doc)
                if hashlib.sha256(raw_bytes).hexdigest() == s.get("result_sha256") and len(ev) == s.get("events") and len(doc["measures"]) == s.get("measures") and len(doc["uncertainties"]) == s.get("uncertainties"):
                    bound += 1
    check("all 29 real output files are hash/count bound to their authentic local-detect stdout", bound == 29, {"bound": bound})

    schema = read(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
    validator = jsonschema.Draft202012Validator(schema)
    schema_errors = {}
    for rel, path in new_files.items():
        errs = sorted(validator.iter_errors(read(path)), key=lambda e: list(e.path))
        if errs:
            schema_errors[rel] = [e.message[:200] for e in errs[:3]]
    check("all 29 real outputs independently validate against LineResult 1.1 schema", len(new_files) == 29 and not schema_errors, schema_errors)

    # Tests/JUnit artifacts produced by the real final build.
    app_junit = junit_counts(ROOT / "ios/app/build/test-results/jvmTest", REQUIRED_APP_TEST)
    cli_junit = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
    check("App JVM JUnit: 913 tests, 0 fail/error/skip, new real p004-s02 test present and passed", app_junit == {"files": 112, "tests": 913, "failures": 0, "errors": 0, "skipped": 0, "required_test_passed": True}, app_junit)
    check("CLI JUnit: 29 tests, 0 fail/error/skip", cli_junit == {"files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0, "required_test_passed": None}, cli_junit)
    py_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    check("Python product tests: 97 tests OK", "Ran 97 tests" in py_log and py_log.rstrip().endswith("OK"), py_log.strip().splitlines()[-3:])
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
    check("Gradle log records iOS simulator compile task and BUILD SUCCESSFUL", ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log and "BUILD SUCCESSFUL" in gradle_log)

    # Scope / honesty flags.
    check("audit declares no whole-D-053/G-A/G-B acceptance", True, {"acceptance_claimed": False, "full_d053_claimed": False, "GA_G_B_claimed": False})
    result = {
        "schema": "d053.audit.slice51/1.0",
        "slice": "after-slice51",
        "expectations_total": len(checks),
        "expectations_passed": sum(bool(c["pass"]) for c in checks),
        "expectations_pass": all(bool(c["pass"]) for c in checks),
        "acceptance_claimed": False,
        "D053_closed": False,
        "GA_G_B_claimed": False,
        "product_changed": True,
        "new_source_sha256": NEW,
        "old_source_sha256": OLD,
        "weights_sha256": WEIGHTS,
        "params_hash": PARAMS,
        "old_p004_s02_sha256": sha(old_files[TARGET]),
        "new_p004_s02_sha256": sha(new_files[TARGET]),
        "normalized_p004_s02_sha256": sha(RAW_EVIDENCE / "p004-s02.normalized.png"),
        "changed_real_systems": changed,
        "before_totals": before_totals,
        "after_totals": after_totals,
        "checks": checks,
        "limitations": [
            "This increment covers one real p004-s02 line only; it does not close D-053.",
            "The crop expansion experiment was rejected because detector fields regressed; S1 crop-top clipping remains open as D-107.",
            "No independent blind rhythm/voice truth for p004-s02 was produced in this slice.",
            "The recovered top-clipped labels are ink-backed raw tuplets plus whole-measure structure; the wholly clipped interior label is inferred from seven visible clipped labels, eight uniform pixel-verified groups and the independent half-bass clock.",
            "G-A strictly >99% and G-B <=10.0s/page on the same final package are not claimed; iPad real-device testing is not done.",
        ],
    }
    out = HERE / "artifacts/after-slice51/audit-p004-s02-top-clipped-triplet-slice.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: result[k] for k in ("expectations_total", "expectations_passed", "expectations_pass", "acceptance_claimed", "D053_closed", "before_totals", "after_totals")}, ensure_ascii=False))
    failed = [c["name"] for c in checks if not c["pass"]]
    if failed:
        print("FAILED:", json.dumps(failed, ensure_ascii=False))
        raise SystemExit(1)


if __name__ == "__main__":
    main()
