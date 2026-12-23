#!/usr/bin/env python3
"""Independent audit of D-053 slice 39 (highres-only four-beam 64ths).

The script does not import the semantic producer.  It rereads the retained
real outputs, prior outputs, raw rows, candidate slice and normalized PNG;
decodes the PNG with the Python standard library; recomputes the candidate
and raw-neighbour pixel evidence; and verifies identity, schema, test counts
and real-run bindings.  This remains an in-progress D-053 slice, not a
defect closure, accuracy result or G-A/G-B claim.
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
AFTER = HERE / "artifacts/after-slice39"
BEFORE = HERE / "artifacts/after-slice38/results"
OLD = "94b397c47b38ac39a3444f9f943a52397cb96ca7f99690b586c4d966c0bd276a"
NEW = "0096a6509bc09f26137fb14ca9e9cb0a779c7a8a86f379e72a6085ff58d70ef0"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
WARNING = (
    "highres_only_missing_note_recovered_from_four_pixel_beam_bars_and_"
    "raw_backed_same_height_64th_voice"
)
TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"
RECOVERED = {
    "n048": {"index": 94, "onset": "17/16"},
    "n055": {"index": 101, "onset": "13/8"},
    "n064": {"index": 110, "onset": "9/4"},
}


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def flatten(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def result_files(base: Path):
    return {
        path.relative_to(base).as_posix(): path
        for path in sorted(base.glob("*/*.json"))
    }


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
            width, height, depth, color, comp, filt, interlace = struct.unpack(
                ">IIBBBBB", payload,
            )
            if (depth, color, comp, filt, interlace) != (8, 0, 0, 0, 0):
                raise ValueError(
                    "audit decoder expects non-interlaced 8-bit grayscale PNG"
                )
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


def four_bar_solutions(box, pixels: bytes, width: int, height: int):
    """Read stem-connected beams directly; independent of producer code."""
    x0, y0, x1, y1 = box
    head_y = math.floor(y0) - 1
    beam_last = math.floor(y0) - 2
    ink = sum(
        pixels[y * width + x] < 128
        for y in range(math.floor(y0), math.ceil(y1))
        for x in range(math.floor(x0), math.ceil(x1))
    )
    minimum_stem = max(8, round((y1 - y0) * 4))
    solutions = []
    for stem_x in range(max(0, math.floor(x1) - 4), min(width - 1, math.ceil(x1) + 1) + 1):
        if pixels[head_y * width + stem_x] >= 210:
            continue
        top = head_y
        while top > 0 and pixels[(top - 1) * width + stem_x] < 210:
            top -= 1
        if head_y - top + 1 < minimum_stem:
            continue
        for offset in (-2, 2, -3, 3):
            reference_x = stem_x + offset
            if not (0 <= reference_x < width):
                continue
            runs, start = [], None
            for y in range(top, beam_last + 1):
                dark = pixels[y * width + reference_x] < 128
                if dark and start is None:
                    start = y
                if not dark and start is not None:
                    runs.append((start, y - 1, y - start))
                    start = None
            if start is not None:
                runs.append((start, beam_last, beam_last - start + 1))
            bars = [run for run in runs if run[2] >= 3]
            if len(bars) != 4:
                continue
            if any(bars[i + 1][0] - bars[i][1] - 1 < 2 for i in range(3)):
                continue
            if abs(bars[0][0] - top) > 3:
                continue
            solutions.append({
                "stem_x": stem_x, "reference_x": reference_x,
                "top": top, "head_y": head_y, "bars": bars,
            })
    return ink, solutions


def junit_totals(directory: str):
    files = sorted((ROOT / directory).glob("TEST-*.xml"))
    totals = Counter()
    cases = []
    for path in files:
        root = ET.parse(path).getroot()
        for key in ("tests", "failures", "errors", "skipped"):
            totals[key] += int(root.attrib.get(key, 0))
        cases.extend(root.findall("testcase"))
    return len(files), totals, cases


# 1. Identity and raw evidence binding.
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_path = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
host_text = host_path.read_text(encoding="utf-8")
check("lock uses new source identity", lock["source_sha256"] == NEW, lock["source_sha256"])
check(
    "App host constant uses new identity and not the prior one",
    f'sourceSha256 = "{NEW}"' in host_text and OLD not in host_text,
)
check(
    "weights and params unchanged",
    lock["weights_sha256"] == WEIGHTS and lock["params_hash"] == PARAMS,
)
identity = read(AFTER / "lock-identity.json")
check(
    "archived worker identity equals lock identity",
    all(identity[key] == lock[key] for key in lock),
    identity["source_sha256"],
)

raw_dir = AFTER / "raw-evidence"
manifest = read(raw_dir / "p003.manifest.json")
manifest_system = next(s for s in manifest["systems"] if s["system_id"] == "p003-s02")
raw = read(raw_dir / "p003-s02.raw-adaptive.json")
candidates_doc = read(raw_dir / "p003-s02.candidates-sys2.json")
width, height, pixels = load_gray_png(raw_dir / "p003-s02.normalized.png")
check("normalized PNG is 2380x346 gray8", (width, height) == (2380, 346), [width, height])
check(
    "raw evidence matches prior slice byte-for-byte",
    sha(raw_dir / "p003-s02.raw-adaptive.json")
    == sha(HERE / "artifacts/after-slice38/raw-evidence/p003-s02.raw-adaptive.json")
    and sha(raw_dir / "p003-s02.normalized.png")
    == sha(HERE / "artifacts/after-slice38/raw-evidence/p003-s02.normalized.png"),
)
check(
    "candidate slice is bound to real p003-s02 manifest",
    candidates_doc["system_id"] == "p003-s02"
    and candidates_doc["page_key"] == 1
    and candidates_doc["candidate_count"] == 64
    and candidates_doc["crop_sha256"] == manifest_system["crop_sha256"]
    and len(candidates_doc["candidates"]) == 64,
    {"crop": candidates_doc["crop_sha256"]},
)

# 2. Strict schema and all real-run output bindings.
schema_path = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
schema = read(schema_path)
validator = jsonschema.Draft202012Validator(schema)
new_files = result_files(AFTER / "results")
valid = 0
invalid = []
for rel, path in sorted(new_files.items()):
    errors = sorted(error.message for error in validator.iter_errors(read(path)))
    if errors:
        invalid.append([rel, errors])
    else:
        valid += 1
schema_report = read(AFTER / "schema-validation.json")
check("strict LineResult 1.1 schema independently valid 29/29",
      valid == 29 and len(new_files) == 29 and not invalid,
      {"valid": valid, "invalid": invalid})
check("schema report records the same contract and totals",
      schema_report["valid"] == 29 and schema_report["total"] == 29
      and schema_report["schema_sha256"] == sha(schema_path)
      and schema_report["invalid"] == [])

run_names = ["p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"]
exit_files = sorted((AFTER / "logs").glob("*.exit"))
stderr_files = [AFTER / "logs" / f"{name}.stderr" for name in run_names]
check("eight real runs exited zero", len(exit_files) == 8 and all(
    path.read_text().strip() == "0" for path in exit_files
), [path.name for path in exit_files])
check("eight real runs have empty stderr", len(stderr_files) == 8 and all(
    path.stat().st_size == 0 for path in stderr_files
), [path.name for path in stderr_files])
stdout_records = {}
seen_systems = []
for name in run_names:
    record = read(AFTER / "logs" / f"{name}.stdout")
    stdout_records[name] = record
    check(
        f"{name} stdout identity is the new detector identity",
        record["source_sha256"] == NEW and record["weights_sha256"] == WEIGHTS
        and record["params_hash"] == PARAMS,
    )
    check(
        f"{name} stdout system count",
        record["systems_recognized"] == len(record["systems"]),
        record["systems_recognized"],
    )
    for system in record["systems"]:
        sid = system["system_id"]
        seen_systems.append(sid)
        path = AFTER / "results" / name / f"{sid}.json"
        doc = read(path)
        check(
            f"{sid} stdout result hash/counts match the retained file",
            path.is_file() and sha(path) == system["result_sha256"]
            and sum(len(m["events"]) for m in doc["measures"]) == system["events"]
            and len(doc["measures"]) == system["measures"]
            and len(doc["uncertainties"]) == system["uncertainties"]
            and doc["crop_sha256"] == system["source_crop_sha256"] if "source_crop_sha256" in system
            else path.is_file() and sha(path) == system["result_sha256"]
            and sum(len(m["events"]) for m in doc["measures"]) == system["events"]
            and len(doc["measures"]) == system["measures"]
            and len(doc["uncertainties"]) == system["uncertainties"],
            {"sha256": sha(path), "events": system["events"]},
        )
check("real runs cover exactly 29 systems",
      len(seen_systems) == 29, len(seen_systems))

# 3. Exact global diff against slice 38.
before_files = result_files(BEFORE)
check("same 29 relative result paths before and after",
      len(before_files) == 29 and set(before_files) == set(new_files))
changed_rel = [
    rel for rel in sorted(new_files)
    if new_files[rel].read_bytes() != before_files[rel].read_bytes()
]
check("exactly one real system changed; other 28 are byte-identical",
      changed_rel == ["p003/p003-s02.json"],
      {"identical": 28, "changed": changed_rel})

old = read(BEFORE / "p003/p003-s02.json")
new = read(AFTER / "results/p003/p003-s02.json")
old_events, new_events = flatten(old), flatten(new)
old_by_id = {event["id"]: event for event in old_events}
new_by_id = {event["id"]: event for event in new_events}
check("target still has 64 events, 2 measures and the same event ID set",
      len(new_events) == 64 and [m["number"] for m in new["measures"]] == [1, 2]
      and [len(m["events"]) for m in new["measures"]] == [32, 32]
      and set(old_by_id) == set(new_by_id),
      {
          "ids_unchanged": set(old_by_id) == set(new_by_id),
          "order_changed_with_concrete_onsets": [e["id"] for e in old_events] != [e["id"] for e in new_events],
      })

changed_fields = Counter()
changed_ids_by_field: dict[str, list[str]] = {}
for eid, old_event in old_by_id.items():
    new_event = new_by_id[eid]
    for field in sorted(set(old_event) | set(new_event)):
        if old_event.get(field) != new_event.get(field):
            changed_fields[field] += 1
            changed_ids_by_field.setdefault(field, []).append(eid)
check(
    "only type/duration/voice for 3 notes and onsets for 17 events changed",
    dict(changed_fields) == {"onset": 17, "duration": 3, "type": 3, "voice": 3}
    and set(changed_ids_by_field["type"]) == set(RECOVERED)
    and changed_ids_by_field["duration"] == changed_ids_by_field["type"]
    and changed_ids_by_field["voice"] == changed_ids_by_field["type"]
    and sorted(changed_ids_by_field["onset"]) == [f"n{number:03d}" for number in range(48, 65)],
    {"counts": dict(changed_fields), "onset_ids": changed_ids_by_field["onset"]},
)
check("type/duration null counts fall 3->0; null onsets 17->0",
      sum(e["type"] is None for e in old_events) == 3
      and sum(e["type"] is None for e in new_events) == 0
      and sum(e["duration"] is None for e in old_events) == 3
      and sum(e["duration"] is None for e in new_events) == 0
      and sum(e["onset"] is None for e in old_events) == 17
      and sum(e["onset"] is None for e in new_events) == 0)

recovered_details = {}
for eid, expected in RECOVERED.items():
    event = new_by_id[eid]
    recovered_details[eid] = {
        key: event[key] for key in (
            "type", "duration", "voice", "onset", "dots", "grace",
            "tuplet", "tie", "slur", "step", "alter", "octave",
        )
    }
check("three recovered notes have 64th/1-16/voice1 at claimed onsets",
      all(
          new_by_id[eid]["type"] == "64th"
          and new_by_id[eid]["duration"] == "1/16"
          and new_by_id[eid]["voice"] == "1"
          and new_by_id[eid]["onset"] == spec["onset"]
          and new_by_id[eid]["dots"] == 0
          and new_by_id[eid]["grace"] is False
          for eid, spec in RECOVERED.items()
      ), recovered_details)
check("only measure 2 gains the new warning; no warning removed",
      [old["measures"][i]["warnings"] for i in (0, 1)]
      != [new["measures"][i]["warnings"] for i in (0, 1)]
      and old["measures"][0]["warnings"] == new["measures"][0]["warnings"]
      and set(new["measures"][1]["warnings"]) - set(old["measures"][1]["warnings"]) == {WARNING}
      and set(old["measures"][1]["warnings"]) - set(new["measures"][1]["warnings"]) == set(),
      new["measures"][1]["warnings"])
old_unc = old["uncertainties"]
new_unc = new["uncertainties"]
check("all seven uncertainty IDs/order remain",
      [u["id"] for u in old_unc] == [u["id"] for u in new_unc]
      and len(new_unc) == 7)
unc_reason_changes = []
unc_other_changes = []
for old_u, new_u in zip(old_unc, new_unc):
    if old_u != new_u:
        if old_u.get("reason") != new_u.get("reason"):
            unc_reason_changes.append(new_u["event_id"])
        if {k: v for k, v in old_u.items() if k != "reason"} != {
            k: v for k, v in new_u.items() if k != "reason"
        }:
            unc_other_changes.append(new_u["id"])
check("only the three missing-row reasons change; kind/bbox/measure stay",
      unc_reason_changes == ["n048", "n055", "n064"] and not unc_other_changes)
check("three missing-row uncertainties remain explicit missing_evidence",
      all(
          new_u["kind"] == "missing_evidence"
          and "four pixel-verified beam bars" in new_u["reason"]
          and "raw row itself remains absent" in new_u["reason"]
          for new_u in new_unc if new_u.get("event_id") in RECOVERED
      ), [new_u for new_u in new_unc if new_u.get("event_id") in RECOVERED])
check("meter and attributes are unchanged; fallback is still not claimed recognized",
      old["time"] == new["time"] == {"beats": 4, "beat_type": 4}
      and old["measures"][0]["attributes"] == new["measures"][0]["attributes"]
      and old["measures"][1]["attributes"] == new["measures"][1]["attributes"]
      and TIME_FALLBACK in new["measures"][1]["warnings"]
      and any(u["id"] == "sem-time-fallback-001" for u in new_unc))

def measure_total(doc, index):
    return sum(
        Fraction(event["duration"])
        for event in doc["measures"][index]["events"]
        if event.get("duration") is not None and not event.get("grace")
    )

m1_total, m2_total = measure_total(new, 0), measure_total(new, 1)
check("measure totals remain uneven after only the three missing 64ths recover",
      m1_total == Fraction(21, 8) and m2_total == Fraction(37, 16)
      and m1_total != m2_total,
      {"m1_quarter_units": str(m1_total), "m2_quarter_units": str(m2_total)})
all_before = [event for rel in sorted(before_files) for event in flatten(read(before_files[rel]))]
all_after = [event for rel in sorted(new_files) for event in flatten(read(new_files[rel]))]
check("global 1533 events unchanged; null type 16->13 and null onset 155->138",
      len(all_before) == len(all_after) == 1533
      and sum(e["type"] is None for e in all_before) == 16
      and sum(e["type"] is None for e in all_after) == 13
      and sum(e["onset"] is None for e in all_before) == 155
      and sum(e["onset"] is None for e in all_after) == 138,
      {"events": len(all_after), "null_type": [16, 13], "null_onset": [155, 138]})

# 4. Independently recompute the candidate provenance and pixel evidence.
candidates = [
    candidate for candidate in candidates_doc["candidates"]
    if candidate.get("system") == 2
]
highres = [candidate for candidate in candidates if candidate.get("source") == "hi"]
check("system 2 has exactly the three highres-only candidates",
      [candidate["index"] for candidate in highres]
      == [RECOVERED[eid]["index"] for eid in RECOVERED],
      [candidate["index"] for candidate in highres])

raw_note_rows = [
    row for row in raw
    if str(row.get("cls", "")).startswith("note") and row.get("xyxy")
]
def raw_match(candidate):
    matched = []
    cbox = candidate["bbox"]
    ccx, ccy = (cbox[0] + cbox[2]) * 0.5, (cbox[1] + cbox[3]) * 0.5
    for index, row in enumerate(raw_note_rows):
        rbox = row["xyxy"]
        inter_x = max(0.0, min(cbox[2], rbox[2]) - max(cbox[0], rbox[0]))
        inter_y = max(0.0, min(cbox[3], rbox[3]) - max(cbox[1], rbox[1]))
        intersection = inter_x * inter_y
        area = ((cbox[2] - cbox[0]) * (cbox[3] - cbox[1])
                + (rbox[2] - rbox[0]) * (rbox[3] - rbox[1]) - intersection)
        iou = intersection / area if area > 0 else 0.0
        distance = math.hypot(
            ccx - (rbox[0] + rbox[2]) * 0.5,
            ccy - (rbox[1] + rbox[3]) * 0.5,
        )
        if iou >= 0.5 or distance <= 3.0:
            matched.append({"raw_index": index, "iou": iou, "distance": distance})
    return matched

raw_bar_data = []
for row in raw_note_rows:
    if (
        row.get("cls") != "note_64th"
        or row.get("conf", 0) < 0.5
        or (row.get("attrs") or {}).get("stem_dir") != "up"
        or (row.get("attrs") or {}).get("voice_slot") not in {"1", "2"}
        or (row.get("attrs") or {}).get("dots") not in {"<na>", None}
        or (row.get("attrs") or {}).get("grace") not in {"<na>", None}
    ):
        continue
    ink, solutions = four_bar_solutions(row["xyxy"], pixels, width, height)
    if solutions:
        site = solutions[0]
        raw_bar_data.append({
            "box": row["xyxy"],
            "conf": row["conf"],
            "voice": row["attrs"]["voice_slot"],
            "ink": ink,
            "site": site,
        })

pixel_evidence = {}
for eid, spec in RECOVERED.items():
    candidate = next(c for c in highres if c["index"] == spec["index"])
    box = candidate["bbox"]
    votes = candidate.get("votes", {})
    peer_count = sum(
        1 for peer in candidates
        if peer.get("group") == candidate.get("group") and peer is not candidate
    )
    ink, solutions = four_bar_solutions(box, pixels, width, height)
    site = solutions[0]
    cx, cy = (box[0] + box[2]) * 0.5, (box[1] + box[3]) * 0.5
    compatible = []
    for raw_data in raw_bar_data:
        rbox = raw_data["box"]
        rcx, rcy = (rbox[0] + rbox[2]) * 0.5, (rbox[1] + rbox[3]) * 0.5
        dx = abs(rcx - cx)
        if dx > 80.0 or abs(rcy - cy) > max(4.0, (box[3] - box[1]) * 0.25):
            continue
        bars = raw_data["site"]["bars"]
        if abs(bars[0][0] - site["bars"][0][0]) > 12:
            continue
        if abs(bars[-1][1] - site["bars"][-1][1]) > 12:
            continue
        compatible.append({
            "x0": rbox[0], "x_center": rcx, "y_center": rcy,
            "dx": dx, "raw_conf": raw_data["conf"], "voice": raw_data["voice"],
            "bars_y": [[a, b] for a, b, _ in bars],
        })
    check(f"{eid} has highres-only singleton provenance and no raw note row",
          candidate.get("flags") == ["highres_only"]
          and candidate.get("in_staff") is None
          and candidate.get("group_size") == 1
          and peer_count == 0
          and [key for key in ("S", "G", "A", "R", "T", "C") if votes.get(key) is not None] == ["S"]
          and not raw_match(candidate),
          {"index": candidate["index"], "bbox": box, "group": candidate.get("group"),
           "votes": votes, "raw_matches": raw_match(candidate)})
    check(f"{eid} candidate-box ink and stem-connected four bars",
          ink >= 8 and len(solutions) >= 1
          and len(site["bars"]) == 4
          and all(end - start + 1 >= 3 for start, end, _ in site["bars"])
          and all(site["bars"][i + 1][0] - site["bars"][i][1] - 1 >= 2 for i in range(3)),
          {"ink": ink, "solution_count": len(solutions), "site": site})
    check(f"{eid} has at least two aligned raw-backed same-height 64th neighbours of one voice",
          len(compatible) >= 2
          and len({n["voice"] for n in compatible}) == 1
          and next(iter({n["voice"] for n in compatible})) == "1"
          and min(n["dx"] for n in compatible) <= 45.0,
          compatible)
    pixel_evidence[eid] = {
        "candidate_index": candidate["index"],
        "candidate_bbox": box,
        "candidate_group": candidate["group"],
        "candidate_flags": candidate["flags"],
        "candidate_det_conf": candidate["det_conf"],
        "candidate_raw_matches": raw_match(candidate),
        "candidate_box_dark_pixels_lt128": ink,
        "candidate_stem_x": site["stem_x"],
        "candidate_reference_x": site["reference_x"],
        "candidate_head_y": site["head_y"],
        "candidate_beam_bars_y_span": [[start, end] for start, end, _ in site["bars"]],
        "compatible_raw_backed_neighbours": compatible,
    }

# 5. Source/tests/evidence bookkeeping.
changed_sources = [
    "tools/local-pitch-detector/semantic_producer.py",
    "tools/local-pitch-detector/test_semantic_producer.py",
    "tools/local-pitch-detector/lock.json",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt",
    "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt",
]
app_files, app_totals, app_cases = junit_totals("ios/app/build/test-results/jvmTest")
cli_files, cli_totals, _ = junit_totals("tools/recognition-cli/build/test-results/test")
check("App JVM 907/907 across 112 files",
      app_files == 112 and app_totals["tests"] == 907
      and app_totals["failures"] == 0 and app_totals["errors"] == 0
      and app_totals["skipped"] == 0, {"files": app_files, **app_totals})
check("CLI 29/29 across 8 files",
      cli_files == 8 and cli_totals["tests"] == 29
      and cli_totals["failures"] == 0 and cli_totals["errors"] == 0
      and cli_totals["skipped"] == 0, {"files": cli_files, **cli_totals})
new_case = [
    case for case in app_cases
    if "realP003S02MissingHighres64thsUnblockWholeLineProofreading"
    in case.attrib.get("name", "")
]
old_case = [
    case for case in app_cases
    if "realP003S02CrossedRawMeasureFramesFollowPrintedBarlineBoundaries"
    in case.attrib.get("name", "")
]
check("new and prior p003-s02 real-input App regressions executed without failure",
      len(new_case) == 1 and len(old_case) == 1
      and all(case.find("failure") is None and case.find("error") is None
              for case in new_case + old_case),
      {"new": new_case[0].attrib if new_case else None,
       "prior": old_case[0].attrib if old_case else None})
python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
check("Python full detector suite 88 tests OK",
      "Ran 88 tests" in python_log and "\nOK" in python_log
      and "FAILED" not in python_log)
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check("Gradle App/CLI/iOS simulator compile completed successfully",
      "BUILD SUCCESSFUL" in gradle_log
      and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
      and ":tools:recognition-cli:test" in gradle_log
      and ":ios:app:jvmTest" in gradle_log)

report = {
    "scope": (
        "D-053 slice 39: three unmatched hi/highres_only singleton candidates "
        "in p003-s02 m2 are recovered as 64th/1-16/voice1 only from their own "
        "four pixel beam bars and at least two raw-backed aligned same-height "
        "note_64th neighbours of one concrete voice; 17 null onsets clear. "
        "The raw rows remain missing and marked; measure totals stay uneven "
        "and the time signature stays an explicit fallback. D-053 remains "
        "running and is not accepted."
    ),
    "expectations_pass": all(bool(item["pass"]) for item in checks),
    "passed": sum(bool(item["pass"]) for item in checks),
    "total": len(checks),
    "acceptance_claimed": False,
    "GA_G_B_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "weights_sha256": WEIGHTS,
    "params_hash": PARAMS,
    "changed_source_files": {path: sha(ROOT / path) for path in changed_sources},
    "changed_fields": dict(changed_fields),
    "recovered_events": recovered_details,
    "pixel_evidence": pixel_evidence,
    "measure_totals_after": {
        "m1_quarter_units": str(m1_total),
        "m2_quarter_units": str(m2_total),
        "time_signature": new["time"],
        "time_fallback_retained": TIME_FALLBACK in new["measures"][1]["warnings"],
    },
    "global_counts": {
        "events": len(all_after),
        "null_type_before": 16,
        "null_type_after": 13,
        "null_onset_before": 155,
        "null_onset_after": 138,
    },
    "evidence": {
        "manifest_crop_sha256": manifest_system["crop_sha256"],
        "candidate_slice_sha256": sha(raw_dir / "p003-s02.candidates-sys2.json"),
        "candidate_slice_source_workfile": candidates_doc["source_workfile"],
        "raw_sha256": sha(raw_dir / "p003-s02.raw-adaptive.json"),
        "normalized_png_sha256": sha(raw_dir / "p003-s02.normalized.png"),
        "normalized_png_decoded_gray_sha256": hashlib.sha256(pixels).hexdigest(),
        "schema_report_sha256": sha(AFTER / "schema-validation.json"),
        "python_log_sha256": sha(AFTER / "logs/python-unittest.log"),
        "gradle_log_sha256": sha(AFTER / "logs/gradle-app-cli-ios.log"),
    },
    "checks": checks,
}
print(json.dumps(report, ensure_ascii=False, indent=2))
