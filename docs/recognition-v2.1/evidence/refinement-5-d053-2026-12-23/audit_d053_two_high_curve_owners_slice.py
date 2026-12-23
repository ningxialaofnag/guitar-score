#!/usr/bin/env python3
"""Independent audit for D-053 slice 47: two high p001-s04 curve owners.

This script never imports the semantic producer.  It independently decodes
the archived normalized grayscale PNG, masks every non-curve raw glyph box,
recomputes the residual connected arcs and their raw-box ownership, rereads
the before/after real LineResult outputs, and checks the exact delta, schema,
real-run bindings, unit tests and frozen rhythm/voice score.

It makes no D-053 acceptance, full-field-accuracy, G-A or G-B claim.
"""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
import struct
import zlib

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice47"
BEFORE = HERE / "artifacts/after-slice45"
RAW = AFTER / "raw-evidence"
SCHEMA = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
JVM_DIR = ROOT / "ios/app/build/test-results/jvmTest"
CLI_DIR = ROOT / "tools/recognition-cli/build/test-results/test"
OLD_SOURCE = "26464a0913ddff8accbb1e23003a4b381844e59c293b256133dd052141150343"
NEW_SOURCE = "0cc2d174cde618913122bc27d204b948caea257757a948c0cc513896b3b2ec4f"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
PIXEL_WARNING = (
    "overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels"
)
SLUR_WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"
AMBIGUOUS_ID = "sem-curve-ambiguous-001"
EXPECTED_DIFF_PATHS = {
    "/measures[3]/events[7]/slur",
    "/measures[3]/events[8]/slur",
    "/measures[3]/events[9]/slur",
    "/measures[3]/events[10]/slur",
    "/measures[3]/warnings/length",
    "/uncertainties/length",
}

checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_gray_png(path: Path):
    """Decode one non-interlaced 8-bit grayscale PNG with the stdlib."""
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
                raise ValueError("expected non-interlaced 8-bit grayscale PNG")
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
        base = y * (width + 1)
        filter_type = raw[base]
        row = bytearray(raw[base + 1:base + 1 + width])
        if filter_type == 1:
            for i in range(1, width):
                row[i] = (row[i] + row[i - 1]) & 255
        elif filter_type == 2:
            for i in range(width):
                row[i] = (row[i] + previous[i]) & 255
        elif filter_type == 3:
            for i in range(width):
                left = row[i - 1] if i else 0
                row[i] = (row[i] + ((left + previous[i]) // 2)) & 255
        elif filter_type == 4:
            for i in range(width):
                left = row[i - 1] if i else 0
                up = previous[i]
                upper_left = previous[i - 1] if i else 0
                estimate = left + up - upper_left
                pa = abs(estimate - left)
                pb = abs(estimate - up)
                pc = abs(estimate - upper_left)
                predictor = left if pa <= pb and pa <= pc else (
                    up if pb <= pc else upper_left
                )
                row[i] = (row[i] + predictor) & 255
        elif filter_type != 0:
            raise ValueError(f"unsupported PNG filter {filter_type}")
        out.extend(row)
        previous = row
    return width, height, bytes(out)


def overlap(a, b):
    return a[0] < b[2] and b[0] < a[2] and a[1] < b[3] and b[1] < a[3]


def diff_paths(left, right, path=""):
    out = set()
    if type(left) is not type(right):
        out.add(path)
    elif isinstance(left, dict):
        for key in sorted(set(left) | set(right)):
            child = f"{path}/{key}"
            if key not in left or key not in right:
                out.add(child)
            else:
                out |= diff_paths(left[key], right[key], child)
    elif isinstance(left, list):
        if len(left) != len(right):
            out.add(f"{path}/length")
        else:
            for index, (a, b) in enumerate(zip(left, right)):
                out |= diff_paths(a, b, f"{path}[{index}]")
    elif left != right:
        out.add(path)
    return out


def residual_arcs(pixels, width, x0, y0, x1, y1, blocked):
    visited = set()
    arcs = []
    for yy in range(y0, y1 + 1):
        for xx in range(x0, x1 + 1):
            if (xx, yy) in visited or (xx, yy) in blocked:
                continue
            if pixels[yy * width + xx] >= 180:
                continue
            stack = [(xx, yy)]
            visited.add((xx, yy))
            points = []
            while stack:
                a, b = stack.pop()
                points.append((a, b))
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        q = (a + dx, b + dy)
                        if not (x0 <= q[0] <= x1 and y0 <= q[1] <= y1):
                            continue
                        if q in visited or q in blocked:
                            continue
                        if pixels[q[1] * width + q[0]] >= 180:
                            continue
                        visited.add(q)
                        stack.append(q)
            xs = [p[0] for p in points]
            ys = [p[1] for p in points]
            cw = max(xs) - min(xs) + 1
            ch = max(ys) - min(ys) + 1
            if len(points) >= 24 and cw >= 12 and ch >= 2 and cw >= 2 * ch:
                arcs.append({
                    "pixel_count": len(points),
                    "bbox_inclusive": [min(xs), min(ys), max(xs), max(ys)],
                    "width": cw,
                    "height": ch,
                })
    return sorted(arcs, key=lambda item: item["bbox_inclusive"][0])


def contains(box, arc, tolerance=0.0):
    return (
        box[0] - tolerance <= arc[0]
        and box[1] - tolerance <= arc[1]
        and arc[2] <= box[2] + tolerance
        and arc[3] <= box[3] + tolerance
    )


def excursion(box, arc):
    return max(
        0.0,
        box[0] - arc[0], box[1] - arc[1],
        arc[2] - box[2], arc[3] - box[3],
    )


def aggregate_junit(directory: Path, suffix: str):
    files = sorted(directory.glob("TEST-*.xml"))
    total = failures = errors = skipped = 0
    matching = []
    import xml.etree.ElementTree as ET

    for path in files:
        root = ET.parse(path).getroot()
        total += int(root.attrib.get("tests", "0"))
        failures += int(root.attrib.get("failures", "0"))
        errors += int(root.attrib.get("errors", "0"))
        skipped += int(root.attrib.get("skipped", "0"))
        for case in root.iter("testcase"):
            if suffix in case.attrib.get("name", ""):
                matching.append({
                    "classname": case.attrib.get("classname"),
                    "name": case.attrib.get("name"),
                    "failure": case.find("failure") is not None,
                    "error": case.find("error") is not None,
                    "skipped": case.find("skipped") is not None,
                })
    return {
        "files": len(files),
        "tests": total,
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "matching": matching,
    }


def main() -> None:
    old = load(BEFORE / "results/p001/p001-s04.json")
    new = load(AFTER / "results/p001/p001-s04.json")
    old_raw = load(RAW / "p001-s04.raw-adaptive.json")
    candidate_file = load(RAW / "p001-s04.candidates-sys4.json")
    before_identity = load(BEFORE / "lock-identity.json")
    worker_identity = load(AFTER / "lock-identity.json")
    lock = load(ROOT / "tools/local-pitch-detector/lock.json")
    old_identity = load(BEFORE / "lock-identity.json")
    old_source = old_identity["source_sha256"]

    check("old source is slice45 source", old_source == OLD_SOURCE, old_source)
    check("new worker identity equals slice47 lock", worker_identity == lock)
    check("new source differs from slice45 source", lock["source_sha256"] == NEW_SOURCE)
    check("weights unchanged", lock["weights_sha256"] == WEIGHTS == old_identity["weights_sha256"])
    check("params unchanged", lock["params_hash"] == PARAMS == old_identity["params_hash"])
    check("device still cpu", lock["device"] == "cpu")

    image_path = RAW / "p001-s04.normalized.png"
    width, height, pixels = load_gray_png(image_path)
    check("normalized image is 2380x287", (width, height) == (2380, 287), [width, height])
    check(
        "normalized image is the slice37 source",
        sha(image_path) == sha(HERE / "artifacts/after-slice37/raw-evidence/p001-s04.normalized.png"),
    )
    check(
        "raw rows are the slice37 source",
        sha(RAW / "p001-s04.raw-adaptive.json")
        == sha(HERE / "artifacts/after-slice37/raw-evidence/p001-s04.raw-adaptive.json"),
    )
    check("raw has 83 rows", len(old_raw) == 83, len(old_raw))
    curves = [row["xyxy"] for row in old_raw if row["cls"] == "curve"]
    check("raw has exactly four curve rows", len(curves) == 4, len(curves))

    # Independently recompute the overlap cluster: raw74, raw75 and their
    # low-confidence union raw82.  raw81 (the separate m1 incoming curve) is
    # not part of this cluster.
    curve_indices = [index for index, row in enumerate(old_raw) if row["cls"] == "curve"]
    clusters = []
    unseen = set(curve_indices)
    while unseen:
        start = min(unseen)
        unseen.remove(start)
        cluster = [start]
        changed = True
        while changed:
            changed = False
            for candidate in list(unseen):
                if any(overlap(old_raw[candidate]["xyxy"], old_raw[other]["xyxy"])
                       for other in cluster):
                    unseen.remove(candidate)
                    cluster.append(candidate)
                    changed = True
        clusters.append(sorted(cluster))
    check("one three-row overlap cluster and one isolated m1 curve",
          clusters == [[74, 75, 82], [81]], clusters)
    cluster = [74, 75, 82]
    cluster_boxes = [old_raw[index]["xyxy"] for index in cluster]
    union = [
        min(box[0] for box in cluster_boxes), min(box[1] for box in cluster_boxes),
        max(box[2] for box in cluster_boxes), max(box[3] for box in cluster_boxes),
    ]
    x0, y0 = max(0, math.floor(union[0])), max(0, math.floor(union[1]))
    x1, y1 = min(width - 1, math.ceil(union[2])), min(height - 1, math.ceil(union[3]))
    check("overlap cluster ROI", [x0, y0, x1, y1] == [2122, 20, 2306, 42],
          [x0, y0, x1, y1])

    blocked = set()
    intersecting_noncurve = []
    for index, row in enumerate(old_raw):
        if row["cls"] == "curve":
            continue
        box = row["xyxy"]
        if box[0] <= x1 and box[2] >= x0 and box[1] <= y1 and box[3] >= y0:
            intersecting_noncurve.append(index)
        for yy in range(max(y0, math.floor(box[1])), min(y1, math.ceil(box[3])) + 1):
            for xx in range(max(x0, math.floor(box[0])), min(x1, math.ceil(box[2])) + 1):
                blocked.add((xx, yy))
    check("no non-curve raw glyph box intersects the high m4 ROI",
          intersecting_noncurve == [], intersecting_noncurve)
    check(
        "mask touches only the bottom beam-contact row y42, not the high arc band",
        len(blocked) == 170 and sorted({yy for _, yy in blocked}) == [42],
        {"cells": len(blocked), "rows": sorted({yy for _, yy in blocked})},
    )

    arcs = residual_arcs(pixels, width, x0, y0, x1, y1, blocked)
    check("masked ROI has exactly two qualifying connected arcs", len(arcs) == 2,
          arcs)
    check(
        "two arcs are the measured separated ink strokes",
        [arc["bbox_inclusive"] for arc in arcs] == [
            [2141, 26, 2179, 31], [2247, 24, 2292, 31],
        ],
        arcs,
    )
    check("left arc has 125 pixels", arcs[0]["pixel_count"] == 125, arcs[0])
    check("right arc has 122 pixels", arcs[1]["pixel_count"] == 122, arcs[1])
    check("arcs are horizontally disjoint", arcs[0]["bbox_inclusive"][2] < arcs[1]["bbox_inclusive"][0])

    arc_rects = [arc["bbox_inclusive"] for arc in arcs]
    exact_owners = [
        [index for index in cluster if contains(old_raw[index]["xyxy"], arc)]
        for arc in arc_rects
    ]
    check("each arc is exactly contained only by the wide duplicate",
          exact_owners == [[82], [82]], exact_owners)
    tol_owners = [
        [index for index in cluster if contains(old_raw[index]["xyxy"], arc, 2.0)]
        for arc in arc_rects
    ]
    check("2px tolerance admits the two partial boxes and the spanning duplicate",
          tol_owners == [[75, 82], [74, 82]], tol_owners)
    selected = []
    for index, arc in enumerate(arc_rects):
        other = arc_rects[1 - index]
        owners = [
            index_raw for index_raw in cluster
            if contains(old_raw[index_raw]["xyxy"], arc, 2.0)
            and not contains(old_raw[index_raw]["xyxy"], other, 2.0)
        ]
        check(f"arc {index} has one non-spanning 2px owner", len(owners) == 1, owners)
        selected.extend(owners)
    check("selected owner rows are raw75 then raw74", selected == [75, 74], selected)
    check("wide duplicate contains both arcs", all(
        contains(old_raw[82]["xyxy"], arc, 2.0) for arc in arc_rects
    ))
    check("candidate payload retains the 60 pre-projection pitch candidates",
          candidate_file["candidate_count"] == 60
          and len(candidate_file["candidates"]) == 60,
          [candidate_file["candidate_count"], len(candidate_file["candidates"])])
    excursion_values = [excursion(old_raw[selected[i]]["xyxy"], arc_rects[i])
                        for i in range(2)]
    check("selected boxes miss visible arc edges by only sub-2px quantization",
          all(0.0 < value <= 2.0 for value in excursion_values),
          excursion_values)

    # The selected raw box text/bbox comes from the real archived raw file.
    check("raw75 owns n057/n058", old_raw[75]["cls"] == "curve"
          and old_raw[75]["xyxy"] == [2133.4, 26.4, 2186.9, 41.3])
    check("raw74 owns n059/n060", old_raw[74]["cls"] == "curve"
          and old_raw[74]["xyxy"] == [2242.8, 25.6, 2300.4, 38.1])
    check("spanning duplicate is low confidence .076",
          old_raw[82]["conf"] == 0.076, old_raw[82]["conf"])

    # Independent endpoint count for each selected raw box: horizontal
    # tolerance is the frozen 12px value, vertical notehead boxes are far
    # below these high arcs, so only the 2-column horizontal rule applies.
    def endpoint_hits(curve):
        hits = []
        vertical_hits = 0
        for measure_index, measure in enumerate(new["measures"]):
            for event in measure["events"]:
                bx0 = event["bbox"][0] * width
                bx1 = event["bbox"][2] * width
                if bx0 < curve[2] + 12.0 and bx1 > curve[0] - 12.0:
                    hits.append((measure_index, event["id"], event["onset"],
                                 event["step"], event["octave"], event["voice"]))
                    by0 = event["bbox"][1] * height
                    by1 = event["bbox"][3] * height
                    if by1 >= curve[1] - 8.0 and by0 <= curve[3] + 8.0:
                        vertical_hits += 1
        return hits, vertical_hits

    for raw_index, expected in (
        (75, [("n057", "1", "C", 6), ("n058", "5/4", "D", 6)]),
        (74, [("n059", "3/2", "D", 6), ("n060", "7/4", "C", 6)]),
    ):
        hits, vertical_hits = endpoint_hits(old_raw[raw_index]["xyxy"])
        check(f"raw{raw_index} horizontal endpoints are exactly the pair",
              [h[1:5] for h in hits] == expected, hits)
        check(f"raw{raw_index} vertical hits are zero (high-register horizontal admission)",
              vertical_hits == 0, vertical_hits)
        check(f"raw{raw_index} endpoints are in measure 4 voice 1",
              all(h[0] == 3 and h[5] == "1" for h in hits))
        check(f"raw{raw_index} endpoints have distinct written pitches",
              hits[0][3:5] != hits[1][3:5])

    # Before result: same 59 events but no slur/tie and the ambiguous record.
    old_events = {event["id"]: event for measure in old["measures"] for event in measure["events"]}
    new_events = {event["id"]: event for measure in new["measures"] for event in measure["events"]}
    check("new p001-s04 still has 59 events and 4 measures",
          len(new_events) == 59 and len(new["measures"]) == 4,
          [len(measure["events"]) for measure in new["measures"]])
    check("measure event counts are exactly 16/16/16/11",
          [len(measure["events"]) for measure in new["measures"]] == [16, 16, 16, 11])
    check("no p001-s04 event was added or dropped", set(old_events) == set(new_events))
    check("old p001-s04 had no projected slur or tie",
          all(event["slur"] is None and event["tie"] is None for event in old_events.values()))
    expected_slurs = {
        "n057": {"start": True, "stop": False, "kind": "legato"},
        "n058": {"start": False, "stop": True, "kind": "legato"},
        "n059": {"start": True, "stop": False, "kind": "legato"},
        "n060": {"start": False, "stop": True, "kind": "legato"},
    }
    check("exactly the four endpoints carry the two legato slurs",
          {event["id"]: event["slur"] for event in new_events.values()
           if event["slur"] is not None} == expected_slurs,
          {event["id"]: event["slur"] for event in new_events.values()
           if event["slur"] is not None})
    check("all new p001-s04 ties remain null",
          all(event["tie"] is None for event in new_events.values()))
    check("all other event fields stay equal",
          all(
              {key: value for key, value in new_events[eid].items() if key != "slur"}
              == {key: value for key, value in old_events[eid].items() if key != "slur"}
              for eid in old_events
          ))
    diffs = diff_paths(old, new)
    check("exact p001-s04 JSON delta is only four slurs, one warning pair and one uncertainty removal",
          diffs == EXPECTED_DIFF_PATHS, sorted(diffs))

    old_m4_warnings = old["measures"][3]["warnings"]
    new_m4_warnings = new["measures"][3]["warnings"]
    check("m4 warnings retain their old prefix",
          new_m4_warnings[:len(old_m4_warnings)] == old_m4_warnings,
          new_m4_warnings)
    check("m4 appends the slur-projected and overlapping-pixel-owner warnings once",
          new_m4_warnings[len(old_m4_warnings):] == [SLUR_WARNING, PIXEL_WARNING],
          new_m4_warnings[len(old_m4_warnings):])
    check("no other measure warnings change",
          all(new["measures"][i]["warnings"] == old["measures"][i]["warnings"]
              for i in range(3)))
    removed = [item for item in old["uncertainties"] if item["id"] == AMBIGUOUS_ID]
    check("the removed uncertainty is the three-overlap ambiguous record",
          len(removed) == 1 and removed[0]["measure"] == 4
          and removed[0]["kind"] == "ambiguous", removed)
    check("new uncertainties equal old uncertainties minus that one record",
          new["uncertainties"] == [item for item in old["uncertainties"]
                                   if item["id"] != AMBIGUOUS_ID])
    check("all non-curve uncertainties stay in place",
          [item["id"] for item in new["uncertainties"]] == [
              "sem-dropped-highres-blank-gap-001",
              "sem-curve-unresolved-001",
              "sem-time-derived-001",
              "sem-key-fallback-001",
          ], [item["id"] for item in new["uncertainties"]])
    check("uncertainties count drops 5 to 4",
          (len(old["uncertainties"]), len(new["uncertainties"])) == (5, 4))

    # Compare all 29 real outputs between slice45 and slice47.
    old_files = {path.relative_to(BEFORE / "results").as_posix(): path
                 for path in sorted((BEFORE / "results").glob("*/*.json"))}
    new_files = {path.relative_to(AFTER / "results").as_posix(): path
                 for path in sorted((AFTER / "results").glob("*/*.json"))}
    check("29 old and 29 new real results are present",
          len(old_files) == 29 and len(new_files) == 29 and set(old_files) == set(new_files),
          [len(old_files), len(new_files)])
    changed = [name for name in old_files if old_files[name].read_bytes() != new_files[name].read_bytes()]
    check("28 of 29 real outputs are byte-identical; only p001-s04 changes",
          changed == ["p001/p001-s04.json"], changed)

    def global_counts(root):
        docs = [load(path) for path in sorted(root.glob("*/*.json"))]
        events = [event for doc in docs for measure in doc["measures"] for event in measure["events"]]
        return {
            "systems": len(docs),
            "events": len(events),
            "null_type": sum(event["type"] is None for event in events),
            "null_duration": sum(event["duration"] is None for event in events),
            "null_onset": sum(event["onset"] is None for event in events),
            "slur_endpoint_events": sum(event["slur"] is not None for event in events),
            "tie_endpoint_events": sum(event["tie"] is not None for event in events),
            "uncertainties": sum(len(doc["uncertainties"]) for doc in docs),
        }

    before_counts = global_counts(BEFORE / "results")
    after_counts = global_counts(AFTER / "results")
    check("global event count remains 1543", after_counts["events"] == 1543, after_counts)
    check("global null type/duration/onset remain 5/5/78",
          [after_counts["null_type"], after_counts["null_duration"], after_counts["null_onset"]]
          == [5, 5, 78], after_counts)
    check("global slur endpoint events rise 72 to 76, only from p001-s04",
          (before_counts["slur_endpoint_events"], after_counts["slur_endpoint_events"])
          == (72, 76))
    check("global tie endpoint events remain 16",
          after_counts["tie_endpoint_events"] == 16, after_counts)
    check("global uncertainty count drops 124 to 123",
          (before_counts["uncertainties"], after_counts["uncertainties"]) == (124, 123))

    # Real host run logs and identity/hash bindings.
    run_names = ["p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"]
    exit_zero = all((AFTER / f"logs/{name}.exit").read_text().strip() == "0" for name in run_names)
    stderr_empty = all((AFTER / f"logs/{name}.stderr").stat().st_size == 0 for name in run_names)
    check("all eight real host runs exit zero", exit_zero)
    check("all eight real host runs have empty stderr", stderr_empty)
    run_summaries = [load(AFTER / f"logs/{name}.stdout") for name in run_names]
    check("all eight run summaries carry the new source identity",
          all(summary["source_sha256"] == NEW_SOURCE for summary in run_summaries))
    check("all eight run summaries bind the unchanged weights and params",
          all(summary["weights_sha256"] == WEIGHTS and summary["params_hash"] == PARAMS
              for summary in run_summaries))
    bound = []
    for name, summary in zip(run_names, run_summaries):
        for system in summary["systems"]:
            path = AFTER / "results" / name / f"{system['system_id']}.json"
            doc = load(path)
            ok = (
                sha(path) == system["result_sha256"]
                and len([event for measure in doc["measures"] for event in measure["events"]])
                == system["events"]
                and len(doc["measures"]) == system["measures"]
                and len(doc["uncertainties"]) == system["uncertainties"]
            )
            bound.append({"path": path.relative_to(AFTER).as_posix(), "ok": bool(ok)})
    check("all 29 result hashes and counts are bound to their stdout summaries",
          len(bound) == 29 and all(item["ok"] for item in bound), [len(bound), sum(item["ok"] for item in bound)])
    schema = load(SCHEMA)
    validator = jsonschema.Draft202012Validator(schema)
    schema_errors = []
    for path in sorted((AFTER / "results").glob("*/*.json")):
        errors = sorted(validator.iter_errors(load(path)), key=lambda error: list(error.path))
        if errors:
            schema_errors.append({"path": path.relative_to(AFTER).as_posix(),
                                  "errors": [error.message for error in errors[:3]]})
    check("all 29 new results validate against strict LineResult 1.1",
          len(schema_errors) == 0, schema_errors)

    # Evidence that this slice did not rely on guesses outside the owner proof.
    check("raw81 remains outside the m4 cluster and its m1 unresolved uncertainty remains",
          old_raw[81]["cls"] == "curve" and 81 not in cluster
          and any(item["id"] == "sem-curve-unresolved-001" for item in new["uncertainties"]))
    check("no raw curve row changed", old_raw == load(RAW / "p001-s04.raw-adaptive.json"))
    check("weights file not in this slice", not (AFTER / "weights").exists())

    # Tests and frozen scorer evidence.
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    check("Python product unit tests are 95/95 OK",
          "Ran 95 tests" in python_log and python_log.rstrip().endswith("OK"), python_log[-200:])
    scorer_log = (AFTER / "logs/scorer-unit-tests.log").read_text(encoding="utf-8")
    check("frozen scorer unit tests are 10/10 OK",
          "Ran 10 tests" in scorer_log and scorer_log.rstrip().endswith("OK"))
    scorer = load(AFTER / "field-score-p003-s01-rhythm-voice.json")
    check("frozen p003-s01 rhythm/voice scorer still gives 51/51 exact",
          scorer["summary"]["matched_expected_events"] == 51
          and scorer["summary"]["missing_expected_events"] == 0
          and scorer["summary"]["extra_actual_events"] == 0
          and scorer["summary"]["all_adjudicated_fields_exact"] == 51,
          scorer["summary"])
    check("frozen scorer candidate is the new run's p003-s01",
          scorer["result_sha256"] == sha(AFTER / "results/p003/p003-s01.json"),
          scorer.get("result_sha256"))
    app_junit = aggregate_junit(JVM_DIR, "realP001S04TwoHighCurvesResolveFromSeparatePartialRawOwners")
    check("App JVM suite has zero failures/errors",
          app_junit["failures"] == 0 and app_junit["errors"] == 0
          and app_junit["files"] == 112 and app_junit["tests"] == 912,
          app_junit)
    check("new real-input App regression is present and passed",
          len(app_junit["matching"]) == 1
          and not app_junit["matching"][0]["failure"]
          and not app_junit["matching"][0]["error"]
          and not app_junit["matching"][0]["skipped"],
          app_junit["matching"])
    cli_junit = aggregate_junit(CLI_DIR, "__none__")
    check("recognition-cli suite has zero failures/errors",
          cli_junit["failures"] == 0 and cli_junit["errors"] == 0
          and cli_junit["files"] == 8 and cli_junit["tests"] == 29,
          cli_junit)
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
    check("iOS simulator target compile is BUILD SUCCESSFUL",
          "BUILD SUCCESSFUL" in gradle_log
          and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log)

    passed = sum(item["pass"] for item in checks)
    report = {
        "scope": (
            "D-053 slice 47 independent audit: p001-s04 three overlapping raw curves, "
            "two separated pixel arcs with one spanning duplicate, two legato slurs"
        ),
        "old_source_sha256": old_source,
        "new_source_sha256": NEW_SOURCE,
        "weights_sha256": WEIGHTS,
        "params_hash": PARAMS,
        "acceptance_claimed": False,
        "product_changed": True,
        "passed": passed,
        "total": len(checks),
        "all_passed": passed == len(checks),
        "arc_evidence": arcs,
        "selected_raw_curve_rows": selected,
        "selected_raw_boxes": [old_raw[index]["xyxy"] for index in selected],
        "selected_endpoint_pairs": ["n057->n058", "n059->n060"],
        "png_sha256": sha(image_path),
        "raw_sha256": sha(RAW / "p001-s04.raw-adaptive.json"),
        "old_result_sha256": sha(BEFORE / "results/p001/p001-s04.json"),
        "new_result_sha256": sha(AFTER / "results/p001/p001-s04.json"),
        "old_global_counts": before_counts,
        "new_global_counts": after_counts,
        "checks": checks,
    }
    output = AFTER / "audit-two-high-curve-owners-slice.json"
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "passed": passed,
        "total": len(checks),
        "all_passed": report["all_passed"],
        "acceptance_claimed": False,
        "arcs": arcs,
        "selected_rows": selected,
        "report": output.name,
    }, ensure_ascii=False, sort_keys=True))
    if not report["all_passed"]:
        for item in checks:
            if not item["pass"]:
                print("FAILED:", item)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
