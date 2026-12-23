#!/usr/bin/env python3
"""Independent audit of D-053 slice 50 (beamed-triplet shared-head lower voice).

Does not import the semantic producer, worker, adapter or app.  It decodes the
archived real grayscale PNG with the standard library, independently measures
the two stems of each shared notehead, checks the raw rows and the one changed
real LineResult, and verifies schema, real-run bindings, tests and the frozen
truth score.  This is one increment of D-053, not D-053 closure or G-A/G-B.
"""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
import zlib

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice50"
BEFORE = HERE / "artifacts/after-slice47/results"
OLD = "0cc2d174cde618913122bc27d204b948caea257757a948c0cc513896b3b2ec4f"
NEW = "bf60687217d6df43a6674e60059a93ac1acfe561aac9d557c4a58f57cb454953"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
WARNING = (
    "shared_notehead_with_pixel_verified_upward_beam_stem_and_plain_downward_stem_"
    "projected_as_second_voice_quarter"
)
TARGET = "p002/p002-s03.json"
TRUTH = "truth-p002-s03-rhythm-voice.json"
REAL_WORKER_PYTHON = Path("/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python")

checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def flatten(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def multiset_delta(left, right):
    """Items present more often in right than in left."""
    remaining = list(left)
    delta = []
    for item in right:
        if item in remaining:
            remaining.remove(item)
        else:
            delta.append(item)
    return delta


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


def measure_plain_down_stem(box, pixels, width, height):
    """Independent measurement of notehead ink, plain down stem and crop tail."""
    x0, y0, x1, y1 = box
    ix0, ix1 = math.floor(x0), math.ceil(x1)
    iy0, iy1 = math.floor(y0), math.ceil(y1)
    dark_notehead = sum(
        1
        for y in range(iy0, iy1)
        for x in range(ix0, ix1)
        if pixels[y * width + x] < 128
    )
    y_start = round(y1) - 4
    y_stop = min(height - 1, round(y1) + 85)
    candidates = []
    for x in range(max(0, ix0 - 3), min(width - 1, ix1 + 3) + 1):
        start = None
        longest = None
        for y in range(y_start, y_stop + 1):
            dark = pixels[y * width + x] < 210
            if dark and start is None:
                start = y
            elif not dark and start is not None:
                candidate = (y - start, start, y - 1, x)
                if longest is None or candidate[0] > longest[0]:
                    longest = candidate
                start = None
        if start is not None:
            candidate = (y_stop - start + 1, start, y_stop, x)
            if longest is None or candidate[0] > longest[0]:
                longest = candidate
        if longest is not None:
            candidates.append(longest)
    if not candidates:
        return None
    run_length, run_start, run_end, x_down = sorted(candidates, reverse=True)[0]
    widths = []
    rows_without_stem = 0
    for y in range(run_start + 7, max(run_start + 8, run_end - 4)):
        xs = [
            x for x in range(max(0, x_down - 20), min(width, x_down + 21))
            if pixels[y * width + x] < 210
        ]
        runs = []
        current = []
        for x in xs:
            if current and x != current[-1] + 1:
                runs.append(current)
                current = []
            current.append(x)
        if current:
            runs.append(current)
        containing = [run for run in runs if run[0] <= x_down <= run[-1]]
        if not containing:
            rows_without_stem += 1
            continue
        widths.append(max(len(run) for run in containing))
    below_start = run_end + 2
    below_end = min(height, below_start + 18)
    below_count = sum(
        1
        for y in range(below_start, below_end)
        for x in range(max(0, x_down - 12), min(width, x_down + 13))
        if pixels[y * width + x] < 210
    )
    visible_rows_below = below_end - below_start
    return {
        "notehead_dark_pixels_lt128": dark_notehead,
        "downward_stem_x": x_down,
        "downward_stem_run_px": [run_start, run_end],
        "downward_stem_length_px": run_length,
        "stem_body_max_width_px": max(widths) if widths else None,
        "stem_rows_without_containing_run": rows_without_stem,
        "dark_pixels_below_tip_visible_rows": below_count,
        "visible_rows_below_tip": visible_rows_below,
        "pure_plain_downward_unflagged_shape": (
            dark_notehead >= 200 and run_length >= 40
            and iy0 <= run_start <= iy1 + 2 and run_end > iy1 + 30
            and not rows_without_stem and widths and max(widths) <= 6
            and visible_rows_below >= 10 and below_count == 0
        ),
    }


def measure_upward_stem_to_beam(box, raw_rows, pixels, width, height):
    """Independent measurement of the right-edge upward stem into a raw beam."""
    x0, y0, x1, y1 = box
    ix1 = min(width, math.ceil(x1))
    iy0 = max(0, math.floor(y0))
    x_start, x_stop = max(0, ix1 - 4), min(width - 1, ix1 + 2)
    best = None
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        conf = row.get("conf")
        if not isinstance(conf, (int, float)) or isinstance(conf, bool) or not (0.5 <= conf <= 1.0):
            continue
        bx0, by0, bx1, by1 = row["xyxy"]
        if (
            by1 > y0 - 20.0 or by1 < 0.0 or bx1 - bx0 < 20.0
            or bx1 < x_start or bx0 > x_stop
        ):
            continue
        scan_start = max(0, math.floor(by0))
        scan_end = min(height - 1, iy0 + 8)
        for x in range(x_start, x_stop + 1):
            if x < bx0 - 2.0 or x > bx1 + 2.0:
                continue
            start = None
            longest = None
            for y in range(scan_start, scan_end + 1):
                dark = pixels[y * width + x] < 210
                if dark and start is None:
                    start = y
                elif not dark and start is not None:
                    candidate = (y - start, start, y - 1, x, row)
                    if longest is None or candidate[0] > longest[0]:
                        longest = candidate
                    start = None
            if start is not None:
                candidate = (scan_end - start + 1, start, scan_end, x, row)
                if longest is None or candidate[0] > longest[0]:
                    longest = candidate
            if longest is None:
                continue
            length, start_y, end_y, x_up, beam = longest
            if (
                length < 40 or start_y > by1 + 2.0 or end_y < iy0 + 4
                or (best is not None and length <= best[0])
            ):
                continue
            best = (length, x_up, start_y, end_y, beam)
    if best is None:
        return None
    length, x_up, start_y, end_y, beam = best
    return {
        "upward_stem_x": x_up,
        "upward_stem_run_px": [start_y, end_y],
        "upward_stem_length_px": length,
        "covering_raw_beam": {"conf": beam["conf"], "xyxy": beam["xyxy"]},
    }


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


def main() -> None:
    new_files = {}
    for path in sorted((AFTER / "results/r5").glob("*.json")):
        system_id = path.stem
        new_files[f"{system_id[:4]}/{system_id}.json"] = path
    for path in sorted((AFTER / "results/d050").glob("*.json")):
        new_files[f"d050/{path.name}"] = path
    old_files = {rel: BEFORE / rel for rel in new_files}
    check(
        "same 29 real systems have old and new LineResults",
        len(new_files) == 29 and all(path.is_file() for path in old_files.values()),
        {"new": len(new_files), "old_present": sum(path.is_file() for path in old_files.values())},
    )
    changed = [
        rel for rel in sorted(new_files)
        if old_files[rel].read_bytes() != new_files[rel].read_bytes()
    ]
    check("exactly p002-s03 changed among the 29 real systems", changed == [TARGET], changed)

    old_doc = read(old_files[TARGET])
    new_doc = read(new_files[TARGET])
    old_events = flatten(old_doc)
    new_events = flatten(new_doc)
    check(
        "p002-s03 grows from 98 to 100 events and each measure from 49 to 50",
        [len(m["events"]) for m in old_doc["measures"]] == [49, 49]
        and [len(m["events"]) for m in new_doc["measures"]] == [50, 50]
        and len(old_events) == 98 and len(new_events) == 100,
    )
    check(
        "every old p002-s03 event is preserved exactly by id and in its original measure order",
        all(
            old_m["events"] == new_m["events"][:len(old_m["events"])]
            for old_m, new_m in zip(old_doc["measures"], new_doc["measures"])
        ),
    )
    check(
        "all non-measure root fields and all 10 uncertainties are unchanged",
        {k: v for k, v in old_doc.items() if k != "measures"}
        == {k: v for k, v in new_doc.items() if k != "measures"},
        {"uncertainties": len(new_doc["uncertainties"])},
    )
    deltas = []
    for mi, (old_m, new_m) in enumerate(zip(old_doc["measures"], new_doc["measures"])):
        added = new_m["events"][len(old_m["events"]):]
        upper = next(e for e in old_m["events"] if e["id"] == ("n003" if mi == 0 else "n052"))
        check(
            f"m{mi + 1} appends exactly one quarter at onset zero on voice 2",
            len(added) == 1 and added[0]["id"] == ("n099" if mi == 0 else "n100")
            and added[0]["kind"] == "note" and not added[0]["rest"]
            and added[0]["type"] == "quarter" and added[0]["duration"] == "1"
            and added[0]["voice"] == "2" and added[0]["onset"] == "0"
            and added[0]["dots"] == 0 and added[0]["grace"] is False
            and added[0]["tuplet"] is None and added[0]["tie"] is None
            and added[0]["slur"] is None and added[0]["finger_left"] is None
            and added[0]["finger_right"] is None and added[0]["tech"] is None,
            added,
        )
        check(
            f"m{mi + 1} lower quarter shares the upper printed head's pitch, bbox and confidence",
            all(
                added[0][field] == upper[field]
                for field in (
                    "step", "alter", "octave", "staff", "bbox", "confidence",
                )
            ) and upper["type"] == "32nd" and upper["voice"] == "1"
            and upper["tuplet"] == {"actual": 3, "normal": 2}
            and upper["onset"] == "0",
        )
        added_warnings = multiset_delta(old_m["warnings"], new_m["warnings"])
        removed_warnings = multiset_delta(new_m["warnings"], old_m["warnings"])
        check(
            f"m{mi + 1} only the explicit triplet-shared-head warning is appended",
            added_warnings == [WARNING] and removed_warnings == [],
            {"added": added_warnings, "removed": removed_warnings},
        )
        deltas.append({
            "measure": mi + 1, "upper_id": upper["id"], "lower_id": added[0]["id"],
            "bbox": added[0]["bbox"], "confidence": added[0]["confidence"],
        })

    raw = read(AFTER / "raw-evidence/p002-s03.raw-adaptive.json")
    width, height, pixels = load_gray_png(
        AFTER / "raw-evidence/p002-s03.normalized.png",
    )
    check(
        "archived real normalized grayscale PNG is the expected 2380x292 source",
        (width, height) == (2380, 292),
        {"size": [width, height], "sha256": sha(AFTER / "raw-evidence/p002-s03.normalized.png")},
    )
    low_rows = [
        (index, row) for index, row in enumerate(raw)
        if row.get("cls", "").startswith("note_")
        and row["xyxy"][1] > 215.0
        and (row.get("attrs") or {}).get("voice_slot") == "1"
        and (row.get("attrs") or {}).get("stem_dir") == "<na>"
    ]
    low_rows.sort(key=lambda pair: pair[1]["xyxy"][0])
    check("raw has exactly the two real low note_32nd rows with stem_dir <na>", len(low_rows) == 2, [row["xyxy"] for _, row in low_rows])
    pixel_rows = []
    for mi, (raw_index, row) in enumerate(low_rows):
        box = row["xyxy"]
        attrs = row.get("attrs") or {}
        down = measure_plain_down_stem(box, pixels, width, height)
        up = measure_upward_stem_to_beam(box, raw, pixels, width, height)
        lower = new_doc["measures"][mi]["events"][-1]
        norm = [box[0] / width, box[1] / height, box[2] / width, box[3] / height]
        beam_ok = up is not None
        shape_ok = (
            row["cls"] == "note_32nd" and 0.5 <= row["conf"] <= 1.0
            and attrs.get("voice_slot") == "1"
            and attrs.get("stem_dir") == "<na>"
            and attrs.get("dots") in ("<na>", None, "")
            and attrs.get("grace") in ("<na>", None, "")
            and max(abs(a - b) for a, b in zip(lower["bbox"], norm)) < 2e-5
        )
        check(
            f"m{mi + 1} raw low 32nd row is bound to appended lower voice and has a plain down-stem pixel proof",
            shape_ok and down is not None and down["pure_plain_downward_unflagged_shape"],
            {"raw_index": raw_index, "raw_conf": row["conf"], "raw_box": box, "down": down},
        )
        check(
            f"m{mi + 1} the same low notehead has a continuous upward stem joining a confident raw beam",
            beam_ok and up is not None and up["covering_raw_beam"]["xyxy"][3] < box[1] - 20.0,
            up,
        )
        pixel_rows.append({
            "measure": mi + 1, "raw_index": raw_index, "raw_box": box,
            "raw_conf": row["conf"], "raw_attrs": attrs,
            "downward": down, "upward": up,
            "upper_id": "n003" if mi == 0 else "n052",
            "lower_id": lower["id"], "lower_bbox": lower["bbox"],
            "raw_box_normalized_equals_lower_bbox": shape_ok,
        })

    old_total = new_total = old_notes = new_notes = old_rests = new_rests = 0
    null_old = {"type": 0, "duration": 0, "onset": 0}
    null_new = {"type": 0, "duration": 0, "onset": 0}
    old_unc = new_unc = old_tie = new_tie = old_slur = new_slur = 0
    warnings_new = 0
    for rel in sorted(new_files):
        old, new = read(old_files[rel]), read(new_files[rel])
        old_total += len(flatten(old))
        new_total += len(flatten(new))
        old_unc += len(old["uncertainties"])
        new_unc += len(new["uncertainties"])
        for event in flatten(old):
            old_notes += event.get("kind") == "note"
            old_rests += bool(event.get("rest"))
            for field in null_old:
                null_old[field] += event.get(field) is None
            if isinstance(event.get("tie"), dict):
                old_tie += bool(event["tie"].get("start")) + bool(event["tie"].get("stop"))
            if isinstance(event.get("slur"), dict):
                old_slur += bool(event["slur"].get("start")) + bool(event["slur"].get("stop"))
        for event in flatten(new):
            new_notes += event.get("kind") == "note"
            new_rests += bool(event.get("rest"))
            for field in null_new:
                null_new[field] += event.get(field) is None
            if isinstance(event.get("tie"), dict):
                new_tie += bool(event["tie"].get("start")) + bool(event["tie"].get("stop"))
            if isinstance(event.get("slur"), dict):
                new_slur += bool(event["slur"].get("start")) + bool(event["slur"].get("stop"))
        for measure in new["measures"]:
            warnings_new += measure.get("warnings", []).count(WARNING)
    check(
        "global real events 1543 -> 1545 and notes 1527 -> 1529; rests stay 16",
        (old_total, new_total, old_notes, new_notes, old_rests, new_rests)
        == (1543, 1545, 1527, 1529, 16, 16),
        {"old": old_total, "new": new_total},
    )
    check(
        "global null type/duration/onset counts stay 5/5/78",
        null_old == {"type": 5, "duration": 5, "onset": 78}
        and null_new == null_old,
        {"old": null_old, "new": null_new},
    )
    check(
        "global uncertainty/tie/slur endpoint counts stay 123/16/76",
        (old_unc, new_unc, old_tie, new_tie, old_slur, new_slur)
        == (123, 123, 16, 16, 76, 76),
        {"old": [old_unc, old_tie, old_slur], "new": [new_unc, new_tie, new_slur]},
    )
    check("the new warning appears exactly twice, once in each p002-s03 measure", warnings_new == 2, warnings_new)
    p004s02 = read(new_files["p004/p004-s02.json"])
    check(
        "p004-s02 also has a downstem pixel candidate but remains fail-closed and unchanged",
        old_files["p004/p004-s02.json"].read_bytes() == new_files["p004/p004-s02.json"].read_bytes()
        and all(WARNING not in m["warnings"] for m in p004s02["measures"])
        and sum(e.get("type") is None for e in flatten(p004s02)) == 5,
    )

    score = read(AFTER / "field-score-p002-s03-rhythm-voice.json")
    summary = score["summary"]
    fields = ("type", "duration", "dots", "onset", "voice", "grace", "tuplet")
    check(
        "frozen blind p002-s03 truth now scores 100/100 with zero missing or extra events",
        summary["truth_note_events_total"] == 100 and summary["actual_note_events_total"] == 100
        and summary["matched_expected_events"] == 100
        and summary["missing_expected_events"] == 0
        and summary["extra_actual_events"] == 0
        and summary["matched_expected_events_by_voice"] == {"1": 98, "2": 2},
        summary,
    )
    check(
        "all seven adjudicated p002-s03 rhythm/voice fields are 100/100 and scope stays partial",
        all(summary[f"{field}_exact"] == 100 for field in fields)
        and summary["all_adjudicated_fields_exact"] == 100
        and summary["full_field_accuracy_claim"] is False
        and score["GA_G_B_claimed"] is False and score["acceptance_claimed"] is False,
    )
    check(
        "score report binds the new real p002-s03 output and unchanged frozen truth",
        score["result_sha256"] == sha(new_files[TARGET])
        and score["truth_file_sha256"] == sha(HERE / TRUTH)
        and score["source_image_sha256"] == sha(AFTER / "raw-evidence/p002-s03.normalized.png"),
    )

    lock = read(ROOT / "tools/local-pitch-detector/lock.json")
    host = (
        ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
        "LocalRecognitionHost.kt"
    ).read_text()
    check(
        "lock and app constant both equal the new worker composite source identity",
        lock["source_sha256"] == NEW and lock["source_sha256"] != OLD
        and f'sourceSha256 = "{NEW}"' in host and f'sourceSha256 = "{OLD}"' not in host,
    )
    check(
        "weights and params remain unchanged",
        lock["weights_sha256"] == WEIGHTS and lock["params_hash"] == PARAMS,
    )
    check(
        "archived lock copy equals live lock",
        (AFTER / "lock-identity.json").read_bytes()
        == (ROOT / "tools/local-pitch-detector/lock.json").read_bytes(),
    )
    check(
        "the recorded real-run interpreter still exists for an independent identity probe",
        REAL_WORKER_PYTHON.is_file(),
        str(REAL_WORKER_PYTHON),
    )
    identity_proc = subprocess.run(
        [str(REAL_WORKER_PYTHON), str(ROOT / "tools/local-pitch-detector/worker.py"), "--print-identity"],
        capture_output=True, text=True, cwd=ROOT, check=True,
    )
    identity = json.loads(identity_proc.stdout)
    check(
        "live worker --print-identity reports the same source/weights/params",
        identity["source_sha256"] == NEW and identity["weights_sha256"] == WEIGHTS
        and identity["params_hash"] == PARAMS,
        identity,
    )

    bound = []
    run_rows = []
    for page in ("p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"):
        stdout = (AFTER / "logs" / f"{page}.stdout").read_text()
        summary_obj = json.loads(stdout)
        exit_doc = (AFTER / "logs" / f"{page}.exit").read_text().strip()
        stderr_empty = (AFTER / "logs" / f"{page}.stderr").stat().st_size == 0
        identity_ok = (
            summary_obj["source_sha256"] == NEW
            and summary_obj["weights_sha256"] == WEIGHTS
            and summary_obj["params_hash"] == PARAMS
            and summary_obj["systems_recognized"] == len(summary_obj["systems"])
        )
        run_rows.append({
            "page": page, "exit": exit_doc, "stderr_empty": stderr_empty,
            "systems": len(summary_obj["systems"]), "identity_ok": identity_ok,
        })
        for row in summary_obj["systems"]:
            system_id = row["system_id"]
            if page == "d050":
                path = AFTER / "results/d050" / f"{system_id}.json"
            else:
                path = AFTER / "results/r5" / f"{system_id}.json"
            doc = read(path)
            ok = (
                sha(path) == row["result_sha256"]
                and len(flatten(doc)) == row["events"]
                and len(doc["measures"]) == row["measures"]
                and len(doc["uncertainties"]) == row["uncertainties"]
            )
            bound.append({
                "page": page, "system_id": system_id,
                "result_sha256": row["result_sha256"], "bound": ok,
            })
    check(
        "all eight real local-detect runs exit 0, stderr empty and new identity",
        len(run_rows) == 8
        and all(r["exit"] == "0" and r["stderr_empty"] and r["identity_ok"] for r in run_rows),
        run_rows,
    )
    check(
        "all eight stdout summaries bind 29 real result files and their counts/hashes",
        len(bound) == 29 and all(row["bound"] for row in bound),
        {"systems": len(bound)},
    )

    schema = read(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
    validator = jsonschema.Draft202012Validator(schema)
    invalid = []
    for rel, path in sorted(new_files.items()):
        for error in validator.iter_errors(read(path)):
            invalid.append({"file": rel, "path": list(error.absolute_path), "message": error.message})
    saved_schema = read(AFTER / "schema-validation.json")
    check(
        "all 29 new real results pass strict line-result/1.1 schema",
        not invalid and saved_schema["total"] == 29 and saved_schema["valid"] == 29
        and saved_schema["invalid"] == [],
        invalid,
    )

    app = junit_counts(
        ROOT / "ios/app/build/test-results/jvmTest",
        "realP002S03HighresChordTripletsAndSharedHeadLowerVoicesEnterWholeLineProofreading",
    )
    cli = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
    check(
        "App JVM and CLI suites are green with the new real p002-s03 test present",
        app["failures"] == app["errors"] == app["skipped"] == 0
        and app["required_test_passed"] is True
        and cli["failures"] == cli["errors"] == cli["skipped"] == 0,
        {"app": app, "cli": cli},
    )
    python_log = (AFTER / "logs/python-unittest.log").read_text()
    scorer_log = (AFTER / "logs/scorer-unit-tests.log").read_text()
    check(
        "fresh Python product suite ran 96 tests OK and both fixed-truth scorer suites ran 21 tests OK",
        "Ran 96 tests" in python_log and python_log.rstrip().endswith("OK")
        and "Ran 21 tests" in scorer_log and scorer_log.rstrip().endswith("OK"),
    )
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text()
    check(
        "Gradle App JVM, CLI tests/installDist and iOS simulator compile all completed successfully",
        "BUILD SUCCESSFUL" in gradle_log
        and ":ios:app:jvmTest" in gradle_log
        and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
        and ":tools:recognition-cli:test" in gradle_log,
    )

    report = {
        "slice": 50,
        "scope": (
            "D-053: recover two separate voice-2 quarter events for the low "
            "p002-s03 printed notehead proven to carry both an upward beamed "
            "triplet stem and a plain unflagged downward stem"
        ),
        "acceptance_claimed": False,
        "D053_closed": False,
        "GA_G_B_claimed": False,
        "checks_total": len(checks),
        "checks_passed": sum(bool(item["pass"]) for item in checks),
        "all_passed": all(bool(item["pass"]) for item in checks),
        "checks": checks,
        "p002_s03_deltas": deltas,
        "low_shared_note_pixel_evidence": pixel_rows,
        "global_counts": {
            "old": {"events": old_total, "notes": old_notes, "rests": old_rests, **null_old,
                    "uncertainties": old_unc, "tie_endpoints": old_tie, "slur_endpoints": old_slur},
            "new": {"events": new_total, "notes": new_notes, "rests": new_rests, **null_new,
                    "uncertainties": new_unc, "tie_endpoints": new_tie, "slur_endpoints": new_slur},
        },
        "real_score_summary": summary,
        "real_runs": run_rows,
        "source_identity": NEW,
        "weights_sha256": WEIGHTS,
        "params_hash": PARAMS,
        "junit": {"app": app, "cli": cli},
    }
    report["checks_total"] = len(checks)
    report["checks_passed"] = sum(bool(item["pass"]) for item in checks)
    report["all_passed"] = all(bool(item["pass"]) for item in checks)
    output = AFTER / "audit-p002-s03-triplet-shared-head-slice.json"
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "checks_passed": report["checks_passed"],
        "checks_total": report["checks_total"],
        "all_passed": report["all_passed"],
        "acceptance_claimed": False,
        "report": str(output.relative_to(HERE)),
    }, ensure_ascii=False, sort_keys=True))
    if not report["all_passed"]:
        for item in checks:
            if not item["pass"]:
                print("FAIL:", item["name"], json.dumps(item["detail"], ensure_ascii=False)[:500], file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
