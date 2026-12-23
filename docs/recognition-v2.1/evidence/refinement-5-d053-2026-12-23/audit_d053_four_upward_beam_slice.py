#!/usr/bin/env python3
"""Independent audit of D-053 slice 40 (four upward pixel beams).

This audit does not import the semantic producer.  It decodes the retained
normalized grayscale PNGs with the Python standard library, maps raw boxes
to real LineResult events by geometry, independently counts the four
upward-stem beam bars, and checks every delta against the prior real run.
It is an in-progress D-053 slice, not a defect closure or accuracy claim.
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
AFTER = HERE / "artifacts/after-slice40"
BEFORE = HERE / "artifacts/after-slice39/results"
OLD = "0096a6509bc09f26137fb14ca9e9cb0a779c7a8a86f379e72a6085ff58d70ef0"
NEW = "1c4beb8edee4417d1cca7a235286f8972c1fd1d0f2617d9e119a273a58905fc3"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
WARNING = "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem"
TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"
TIME_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
EXPECTED = {
    "p003/p003-s02.json": {
        "system_id": "p003-s02", "targets": 13, "onset_changes": 62,
        "old_totals": [Fraction(21, 8), Fraction(37, 16)],
        "new_totals": [Fraction(2), Fraction(2)], "derived": True,
    },
    "p003/p003-s03.json": {
        "system_id": "p003-s03", "targets": 15, "onset_changes": 58,
        "old_totals": [Fraction(5, 2), Fraction(39, 16)],
        "new_totals": [Fraction(2), Fraction(2)], "derived": True,
    },
    "p003/p003-s04.json": {
        "system_id": "p003-s04", "targets": 18, "onset_changes": 62,
        "old_totals": [Fraction(21, 8), Fraction(5, 2)],
        "new_totals": [Fraction(2), Fraction(2)], "derived": True,
    },
    "p004/p004-s01.json": {
        "system_id": "p004-s01", "targets": 6, "onset_changes": 35,
        "old_totals": [Fraction(51, 16), Fraction(35, 16)],
        "new_totals": [Fraction(47, 16), Fraction(33, 16)], "derived": False,
    },
}

checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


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
    """Independently read an upward stem and exactly four thick beam runs.

    The 5 px bar-height floor is intentional: low notes cross 3-4 px staff
    and ledger rules, which must not be counted as beams.  The stem itself
    is followed with the lighter anti-aliased threshold <210.
    """
    x0, y0, x1, y1 = box
    head_y = math.floor(y0) - 1
    beam_last = math.floor(y0) - 2
    ink = sum(
        pixels[y * width + x] < 128
        for y in range(max(0, math.floor(y0)), min(height, math.ceil(y1)))
        for x in range(max(0, math.floor(x0)), min(width, math.ceil(x1)))
    )
    minimum_stem = max(8, round((y1 - y0) * 4))
    solutions = []
    for stem_x in range(
        max(0, math.floor(x1) - 4), min(width - 1, math.ceil(x1) + 1) + 1,
    ):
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
            bars = [run for run in runs if run[2] >= 5]
            if len(bars) != 4:
                continue
            if any(bars[i + 1][0] - bars[i][1] - 1 < 2 for i in range(3)):
                continue
            if abs(bars[0][0] - top) > 3:
                continue
            solutions.append({
                "stem_x": stem_x, "reference_x": reference_x,
                "top": top, "head_y": head_y,
                "bars": [[start, end, length] for start, end, length in bars],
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


def measure_total(doc, index):
    return sum(
        Fraction(event["duration"])
        for event in doc["measures"][index]["events"]
        if event.get("duration") is not None and not event.get("grace")
    )


# 1. Identity, source binding and raw evidence.
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_path = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
host_text = host_path.read_text(encoding="utf-8")
check("lock uses the new source identity", lock["source_sha256"] == NEW, lock["source_sha256"])
check(
    "App host constant uses the new identity and not the prior one",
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
audit_raw = {}
for rel, spec in EXPECTED.items():
    sid = spec["system_id"]
    page = sid.split("-")[0]
    manifest = read(raw_dir / f"{page}.manifest.json")
    manifest_system = next(s for s in manifest["systems"] if s["system_id"] == sid)
    width, height, pixels = load_gray_png(raw_dir / f"{sid}.normalized.png")
    check(
        f"{sid} normalized grayscale PNG is 2380 wide and bounds match the manifest crop",
        width == 2380 and height > 0
        and manifest_system["crop_size_px"][0] == 4885,
        [width, height, manifest_system["crop_size_px"]],
    )
    prior = (
        HERE / "artifacts/after-slice39/raw-evidence"
        if sid == "p003-s02"
        else HERE / "artifacts/after-slice38/raw-evidence"
    )
    check(
        f"{sid} raw and normalized bytes match the already-retained real evidence",
        sha(raw_dir / f"{sid}.raw-adaptive.json")
        == sha(prior / f"{sid}.raw-adaptive.json")
        and sha(raw_dir / f"{sid}.normalized.png")
        == sha(prior / f"{sid}.normalized.png"),
    )
    audit_raw[rel] = {
        "spec": spec, "sid": sid, "page": page,
        "manifest_system": manifest_system,
        "raw": read(raw_dir / f"{sid}.raw-adaptive.json"),
        "width": width, "height": height, "pixels": pixels,
        "decoded_gray_sha": hashlib.sha256(pixels).hexdigest(),
    }

# 2. Independent strict schema validation and run/stdout binding.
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
check(
    "strict LineResult 1.1 schema independently valid 29/29",
    valid == 29 and len(new_files) == 29 and not invalid,
    {"valid": valid, "invalid": invalid},
)
check(
    "schema report records the same contract and totals",
    schema_report["valid"] == 29 and schema_report["total"] == 29
    and schema_report["schema_sha256"] == sha(schema_path)
    and schema_report["invalid"] == [],
)

run_names = ["p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"]
exit_files = sorted((AFTER / "logs").glob("*.exit"))
check(
    "eight real runs exited zero",
    len(exit_files) == 8
    and all(path.read_text().strip() == "0" for path in exit_files),
    [path.name for path in exit_files],
)
check(
    "eight real runs have empty stderr",
    all((AFTER / "logs" / f"{name}.stderr").stat().st_size == 0 for name in run_names),
)
seen_systems = []
for name in run_names:
    record = read(AFTER / "logs" / f"{name}.stdout")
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
            and len(doc["uncertainties"]) == system["uncertainties"],
            {"sha256": sha(path), "events": system["events"]},
        )
check("real runs cover exactly 29 systems", len(seen_systems) == 29, len(seen_systems))

# 3. Exact global diff against slice 39.
before_files = result_files(BEFORE)
check(
    "same 29 relative result paths before and after",
    len(before_files) == 29 and set(before_files) == set(new_files),
)
changed_rel = [
    rel for rel in sorted(new_files)
    if new_files[rel].read_bytes() != before_files[rel].read_bytes()
]
check(
    "exactly four real systems changed; the other 25 are byte-identical",
    changed_rel == sorted(EXPECTED),
    {"identical": 25, "changed": changed_rel},
)

all_before = [event for rel in sorted(before_files) for event in flatten(read(before_files[rel]))]
all_after = [event for rel in sorted(new_files) for event in flatten(read(new_files[rel]))]
check(
    "global 1533 events unchanged; null type 13 and null onset 138 stay unchanged",
    len(all_before) == len(all_after) == 1533
    and sum(e["type"] is None for e in all_before) == 13
    and sum(e["type"] is None for e in all_after) == 13
    and sum(e["onset"] is None for e in all_before) == 138
    and sum(e["onset"] is None for e in all_after) == 138,
    {
        "events": len(all_after),
        "null_type": [
            sum(e["type"] is None for e in all_before),
            sum(e["type"] is None for e in all_after),
        ],
        "null_onset": [
            sum(e["onset"] is None for e in all_before),
            sum(e["onset"] is None for e in all_after),
        ],
    },
)

# 4. Recompute the printed four-bar evidence and every per-event delta.
system_reports = {}
global_changed_fields = Counter()
for rel, spec in EXPECTED.items():
    sid = spec["system_id"]
    evidence = audit_raw[rel]
    raw, width, height, pixels = (
        evidence["raw"], evidence["width"], evidence["height"], evidence["pixels"],
    )
    old = read(BEFORE / rel)
    new = read(AFTER / "results" / rel)
    check(
        f"{sid} output crop hash matches its real manifest",
        new["crop_sha256"] == evidence["manifest_system"]["crop_sha256"],
        new["crop_sha256"],
    )
    old_events, new_events = flatten(old), flatten(new)
    old_by_id = {event["id"]: event for event in old_events}
    new_by_id = {event["id"]: event for event in new_events}
    check(
        f"{sid} keeps both measures, event counts, ID set and rendered order",
        len(new_events) == len(old_events)
        and [e["id"] for e in old_events] == [e["id"] for e in new_events]
        and [len(m["events"]) for m in old["measures"]]
        == [len(m["events"]) for m in new["measures"]],
        [len(m["events"]) for m in new["measures"]],
    )
    changed_fields = Counter()
    changed_ids_by_field: dict[str, list[str]] = {}
    for eid, old_event in old_by_id.items():
        new_event = new_by_id[eid]
        for field in sorted(set(old_event) | set(new_event)):
            if old_event.get(field) != new_event.get(field):
                changed_fields[field] += 1
                changed_ids_by_field.setdefault(field, []).append(eid)
    global_changed_fields.update(changed_fields)
    check(
        f"{sid} changes only type/duration/onset with exact counts",
        dict(changed_fields) == {
            "type": spec["targets"],
            "duration": spec["targets"],
            "onset": spec["onset_changes"],
        }
        and changed_ids_by_field['duration'] == changed_ids_by_field['type'],
        dict(changed_fields),
    )

    raw_short = []
    for raw_index, row in enumerate(raw):
        if str(row.get("cls", "")) not in {"note_32nd", "note_16th"}:
            continue
        box = row["xyxy"]
        attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
        normalized = [
            box[0] / width, box[1] / height, box[2] / width, box[3] / height,
        ]
        hits = [
            event for event in new_events
            if max(abs(a - b) for a, b in zip(event["bbox"], normalized)) < 3e-6
        ]
        check(
            f"{sid} raw short-note row {raw_index} maps to one real event",
            len(hits) == 1,
            {"box": box, "hits": [e["id"] for e in hits]},
        )
        if len(hits) != 1:
            continue
        ink, solutions = four_bar_solutions(box, pixels, width, height)
        raw_short.append({
            "raw_index": raw_index, "event_id": hits[0]["id"], "cls": row["cls"],
            "conf": row.get("conf"), "stem_dir": attrs.get("stem_dir"),
            "dots": attrs.get("dots"), "grace": attrs.get("grace"),
            "raw_box": box, "ink": ink, "solutions": solutions,
        })
    four_bar_targets = [row for row in raw_short if row["solutions"]]
    check(
        f"{sid} exactly the expected raw short rows carry four upward pixel beams",
        len(four_bar_targets) == spec["targets"],
        [{"raw_index": r["raw_index"], "event_id": r["event_id"], "solutions": len(r["solutions"])} for r in four_bar_targets],
    )
    target_ids = {row["event_id"] for row in four_bar_targets}
    check(
        f"{sid} type-changed IDs are exactly the four-beam raw rows",
        set(changed_ids_by_field["type"]) == target_ids,
        {
            "changed": sorted(changed_ids_by_field["type"]),
            "four_bar": sorted(target_ids),
        },
    )
    target_details = []
    for row in four_bar_targets:
        attrs = row
        site = row["solutions"][0]
        eid = row["event_id"]
        old_type = "32nd" if attrs["cls"] == "note_32nd" else "16th"
        old_duration = "1/8" if attrs["cls"] == "note_32nd" else "1/4"
        old_event, new_event = old_by_id[eid], new_by_id[eid]
        check(
            f"{sid}/{eid} raw class {attrs['cls']} with upward/both stem, no dots/grace, four valid bars",
            attrs["stem_dir"] in {"up", "both"}
            and attrs["dots"] in {"<na>", None}
            and attrs["grace"] in {"<na>", None}
            and row["ink"] >= 8
            and len(site["bars"]) == 4
            and all(bar[2] >= 5 for bar in site["bars"])
            and all(site["bars"][i + 1][0] - site["bars"][i][1] - 1 >= 2 for i in range(3))
            and abs(site["bars"][0][0] - site["top"]) <= 3,
            {
                "stem_x": site["stem_x"], "reference_x": site["reference_x"],
                "ink": row["ink"], "bars": site["bars"], "top": site["top"],
            },
        )
        check(
            f"{sid}/{eid} is raw {old_type}/{old_duration} and becomes 64th/1/16",
            old_event["type"] == old_type and old_event["duration"] == old_duration
            and old_event["voice"] == "1"
            and new_event["type"] == "64th" and new_event["duration"] == "1/16"
            and new_event["voice"] == "1"
            and new_event["dots"] == 0 and new_event["grace"] is False
            and new_event["tuplet"] is None,
            {
                "type": [old_event["type"], new_event["type"]],
                "duration": [old_event["duration"], new_event["duration"]],
                "onset": [old_event["onset"], new_event["onset"]],
                "voice": new_event["voice"], "pitch": [
                    new_event["step"], new_event["alter"], new_event["octave"],
                ],
            },
        )
        target_details.append({
            "raw_index": row["raw_index"], "event_id": eid,
            "raw_cls": row["cls"], "raw_confidence": row["conf"],
            "stem_dir": row["stem_dir"], "raw_box": row["raw_box"],
            "raw_box_ink_lt128": row["ink"], "solution_count": len(row["solutions"]),
            "stem_x": site["stem_x"], "reference_x": site["reference_x"],
            "head_y": site["head_y"], "top": site["top"], "bars": site["bars"],
            "old_type": old_event["type"], "old_duration": old_event["duration"],
            "new_type": new_event["type"], "new_duration": new_event["duration"],
            "old_onset": old_event["onset"], "new_onset": new_event["onset"],
        })

    old_totals = [measure_total(old, i) for i in range(len(old["measures"]))]
    new_totals = [measure_total(new, i) for i in range(len(new["measures"]))]
    check(
        f"{sid} quarter-note totals {spec['old_totals']} -> {spec['new_totals']}",
        old_totals == spec["old_totals"] and new_totals == spec["new_totals"],
        {
            "before": [str(v) for v in old_totals],
            "after": [str(v) for v in new_totals],
        },
    )
    if spec["derived"]:
        check(
            f"{sid} uniformly totals 2 and derives 2/4 without claiming a printed meter",
            old["time"] == {"beats": 4, "beat_type": 4}
            and new["time"] == {"beats": 2, "beat_type": 4}
            and new_totals == [Fraction(2), Fraction(2)]
            and all(TIME_DERIVED in m["warnings"] for m in new["measures"])
            and all(TIME_FALLBACK not in m["warnings"] for m in new["measures"]),
            new["time"],
        )
    else:
        check(
            f"{sid} remains uneven and keeps the fallback meter and warning",
            new["time"] == {"beats": 4, "beat_type": 4}
            and new_totals[0] != new_totals[1]
            and all(TIME_FALLBACK in m["warnings"] for m in new["measures"])
            and all(TIME_DERIVED not in m["warnings"] for m in new["measures"]),
            new["time"],
        )
    for mi, (old_m, new_m) in enumerate(zip(old["measures"], new["measures"])):
        added = set(new_m["warnings"]) - set(old_m["warnings"])
        removed = set(old_m["warnings"]) - set(new_m["warnings"])
        expected_added = {WARNING}
        expected_removed = set()
        if spec["derived"]:
            expected_added.add(TIME_DERIVED)
            expected_removed.add(TIME_FALLBACK)
        check(
            f"{sid} m{mi + 1} changes only the explicit four-bar/derived warnings",
            added == expected_added and removed == expected_removed,
            {"added": sorted(added), "removed": sorted(removed)},
        )
        check(
            f"{sid} m{mi + 1} non-time attributes, texts and unknown symbols stay unchanged",
            {k: v for k, v in old_m.items() if k not in {"events", "warnings", "attributes"}}
            == {k: v for k, v in new_m.items() if k not in {"events", "warnings", "attributes"}}
            and (
                old_m["attributes"] == new_m["attributes"]
                or (
                    spec["derived"]
                    and {k: v for k, v in (old_m["attributes"] or {}).items() if k != "time"}
                    == {k: v for k, v in (new_m["attributes"] or {}).items() if k != "time"}
                    and (old_m["attributes"] or {}).get("time") == {"beats": 4, "beat_type": 4}
                    and (new_m["attributes"] or {}).get("time") == {"beats": 2, "beat_type": 4}
                )
            ),
        )
    if spec["derived"]:
        old_unc, new_unc = old["uncertainties"], new["uncertainties"]
        old_ids = [u["id"] for u in old_unc]
        new_ids = [u["id"] for u in new_unc]
        expected_ids = [
            "sem-time-derived-001" if item == "sem-time-fallback-001" else item
            for item in old_ids
        ]
        check(
            f"{sid} only time-fallback uncertainty becomes time-derived; all other uncertainty records stay",
            len(old_unc) == len(new_unc) and new_ids == expected_ids
            and all(
                old_item == new_item
                for old_item, new_item in zip(old_unc, new_unc)
                if old_item["id"] != "sem-time-fallback-001"
            )
            and old_ids.count("sem-time-fallback-001") == 1
            and new_ids.count("sem-time-derived-001") == 1,
            {"before": old_ids, "after": new_ids},
        )
    else:
        check(
            f"{sid} uncertainty records stay identical",
            old["uncertainties"] == new["uncertainties"],
        )
    check(
        f"{sid} top-level keys other than measures/time/uncertainties stay unchanged",
        {k: v for k, v in old.items() if k not in {"measures", "time", "uncertainties"}}
        == {k: v for k, v in new.items() if k not in {"measures", "time", "uncertainties"}},
    )
    system_reports[rel] = {
        "system_id": sid,
        "changed_fields": dict(changed_fields),
        "targets": target_details,
        "other_raw_short_rows_not_reconciled": [
            {
                "raw_index": row["raw_index"], "event_id": row["event_id"],
                "cls": row["cls"], "stem_dir": row["stem_dir"],
                "solution_count": len(row["solutions"]),
                "current_type": new_by_id[row["event_id"]]["type"],
            }
            for row in raw_short if not row["solutions"]
        ],
        "quarter_units": {
            "before": [str(v) for v in old_totals],
            "after": [str(v) for v in new_totals],
        },
        "time": {"before": old["time"], "after": new["time"]},
        "derived_2_4": spec["derived"],
        "uncertainty_ids": [u["id"] for u in new["uncertainties"]],
        "raw_evidence": {
            "raw_sha256": sha(raw_dir / f"{sid}.raw-adaptive.json"),
            "normalized_png_sha256": sha(raw_dir / f"{sid}.normalized.png"),
            "decoded_gray_sha256": evidence["decoded_gray_sha"],
            "normalized_size": [width, height],
        },
    }

check(
    "global field deltas are 52 type, 52 duration and 217 onset changes; nothing else",
    dict(global_changed_fields) == {"type": 52, "duration": 52, "onset": 217},
    dict(global_changed_fields),
)

# 5. Tests, compiler, and artifact bookkeeping.
changed_sources = [
    "tools/local-pitch-detector/semantic_producer.py",
    "tools/local-pitch-detector/test_semantic_producer.py",
    "tools/local-pitch-detector/lock.json",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt",
    "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt",
]
app_files, app_totals, app_cases = junit_totals("ios/app/build/test-results/jvmTest")
cli_files, cli_totals, _ = junit_totals("tools/recognition-cli/build/test-results/test")
check(
    "App JVM 908/908 across 112 files",
    app_files == 112 and app_totals["tests"] == 908
    and app_totals["failures"] == 0 and app_totals["errors"] == 0
    and app_totals["skipped"] == 0,
    {"files": app_files, **app_totals},
)
check(
    "CLI 29/29 across 8 files",
    cli_files == 8 and cli_totals["tests"] == 29
    and cli_totals["failures"] == 0 and cli_totals["errors"] == 0
    and cli_totals["skipped"] == 0,
    {"files": cli_files, **cli_totals},
)
for test_name in (
    "realP003S02FourUpwardPixelBeamsReconcileAllSixtyFourNotesToTwoFour",
    "realP003S02MissingHighres64thsUnblockWholeLineProofreading",
):
    selected = [
        case for case in app_cases
        if test_name in case.attrib.get("name", "")
    ]
    check(
        f"App real-input regression {test_name} executed without failure",
        len(selected) == 1
        and selected[0].find("failure") is None
        and selected[0].find("error") is None,
        selected[0].attrib if selected else None,
    )
python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
check(
    "Python full detector suite 89 tests OK",
    "Ran 89 tests" in python_log and "\nOK" in python_log and "FAILED" not in python_log,
)
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check(
    "Gradle App/CLI/iOS simulator compile completed successfully",
    "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
    and ":tools:recognition-cli:test" in gradle_log
    and ":ios:app:jvmTest" in gradle_log,
)
install_log = (AFTER / "logs/install-dist.log").read_text(encoding="utf-8")
check(
    "recognition-cli installDist completed successfully",
    "BUILD SUCCESSFUL" in install_log,
)

report = {
    "scope": (
        "D-053 slice 40: 52 raw 32nd/16th notes in four real systems have an "
        "upward stem connected to exactly four 5px+ solid beam bars; they are "
        "projected as 64th/1-16 while preserving every other event field. "
        "Three systems then total 2 quarter units in both measures and derive "
        "2/4 with an explicit warning; p004-s01 remains uneven and keeps time "
        "fallback. Raw rows are not edited. D-053 remains running, not accepted."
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
    "changed_systems": changed_rel,
    "byte_identical_results": 25,
    "global": {
        "events_before": len(all_before),
        "events_after": len(all_after),
        "changed_fields": dict(global_changed_fields),
        "null_type_before": 13,
        "null_type_after": 13,
        "null_onset_before": 138,
        "null_onset_after": 138,
    },
    "systems": system_reports,
    "tests": {
        "python": {"tests": 89, "status": "OK"},
        "app_jvm": {"files": app_files, **dict(app_totals)},
        "cli": {"files": cli_files, **dict(cli_totals)},
        "ios_simulator_compile": "BUILD SUCCESSFUL",
    },
    "evidence": {
        "schema_report_sha256": sha(AFTER / "schema-validation.json"),
        "python_log_sha256": sha(AFTER / "logs/python-unittest.log"),
        "gradle_log_sha256": sha(AFTER / "logs/gradle-app-cli-ios.log"),
    },
    "checks": checks,
}
print(json.dumps(report, ensure_ascii=False, indent=2))
