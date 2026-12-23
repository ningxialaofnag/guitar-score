#!/usr/bin/env python3
"""Independent audit of D-053 slice 41 (adjacent beam-layer classes).

No semantic-producer import is used.  This script decodes the real normalized
grayscale PNG with the standard library, measures the stem and thick solid
bar layers at its own printed pixels, maps raw boxes to real LineResult
events, and independently checks every changed field, warning, uncertainty,
schema and test count.  It is an in-progress D-053 slice, not a closure or
an accuracy claim.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import glob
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
AFTER = HERE / "artifacts/after-slice41"
BEFORE = HERE / "artifacts/after-slice40/results"
OLD = "1c4beb8edee4417d1cca7a235286f8972c1fd1d0f2617d9e119a273a58905fc3"
NEW = "03c1cefba7f5b863480bd9a7ceec39b84dc53156f3b88809ed6d87b542ee37ec"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
FOUR = "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem"
THREE = "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_64th"
TWO = "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd"
TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"
TIME_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
CHANGED = "p004/p004-s01.json"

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
                predictor = left if pa <= pb and pa <= pc else (
                    up if pb <= pc else upper_left
                )
                row[x] = (row[x] + predictor) & 255
        elif mode != 0:
            raise ValueError(f"unsupported PNG filter {mode}")
        out.extend(row)
        previous = row
    return width, height, bytes(out)


def ink_in_box(box, pixels: bytes, width: int, height: int) -> int:
    x0, y0, x1, y1 = box
    return sum(
        pixels[y * width + x] < 128
        for y in range(max(0, math.floor(y0)), min(height, math.ceil(y1)))
        for x in range(max(0, math.floor(x0)), min(width, math.ceil(x1)))
    )


def stem_top(pixels: bytes, width: int, x: int, head_y: int, inclusive: bool):
    max_gray = 210 if inclusive else 209
    if pixels[head_y * width + x] > max_gray:
        return None
    top = head_y
    while top > 0 and pixels[(top - 1) * width + x] <= max_gray:
        top -= 1
    return top


def measurements(box, pixels: bytes, width: int, height: int, *, factor, inclusive):
    """Return every short-stem side-column measurement above the notehead."""
    x0, y0, x1, y1 = box
    note_height = y1 - y0
    head_y = math.floor(y0) - 1
    beam_last = math.floor(y0) - 2
    minimum_stem = max(8, round(note_height * factor))
    found = []
    for stem_x in range(
        max(0, math.floor(x1) - 4), min(width - 1, math.ceil(x1) + 1) + 1,
    ):
        top = stem_top(pixels, width, stem_x, head_y, inclusive)
        if top is None or head_y - top + 1 < minimum_stem:
            continue
        for offset in (-2, 2, -3, 3):
            reference_x = stem_x + offset
            if not 0 <= reference_x < width:
                continue
            runs = []
            start = None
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
            if not bars or abs(bars[0][0] - top) > 3:
                continue
            if any(
                bars[index + 1][0] - bars[index][1] - 1 < 2
                for index in range(len(bars) - 1)
            ):
                continue
            found.append({
                "stem_x": stem_x, "reference_x": reference_x,
                "top": top, "head_y": head_y,
                "stem_length": head_y - top + 1,
                "minimum_stem": minimum_stem,
                "bars": [list(bar) for bar in bars],
            })
    return found


def qualifying(
    box, pixels: bytes, width: int, height: int, *,
    expected_bars: int, factor: float, inclusive: bool,
    reject_more_than_expected: bool,
):
    found = measurements(
        box, pixels, width, height, factor=factor, inclusive=inclusive,
    )
    if reject_more_than_expected and any(
        len(item["bars"]) > expected_bars for item in found
    ):
        return []
    return [item for item in found if len(item["bars"]) == expected_bars]


def event_for_raw(row, events, width: int, height: int):
    x0, y0, x1, y1 = row["xyxy"]
    box = [x0 / width, y0 / height, x1 / width, y1 / height]
    hits = [
        event for event in events
        if max(abs(a - b) for a, b in zip(event["bbox"], box)) < 3e-6
    ]
    return (hits[0] if len(hits) == 1 else None), box


def clock_ends(doc):
    ends = []
    for measure in doc["measures"]:
        concrete = [
            Fraction(event["onset"]) + Fraction(event["duration"])
            for event in measure["events"]
            if event.get("onset") is not None
            and event.get("duration") is not None
            and not event.get("grace")
        ]
        ends.append(max(concrete) if concrete else None)
    return ends


def voice_ends(doc):
    per_voice = {}
    for measure in doc["measures"]:
        ends = {}
        for event in measure["events"]:
            if event.get("onset") is None or event.get("duration") is None:
                continue
            if event.get("grace"):
                continue
            voice = str(event["voice"])
            end = Fraction(event["onset"]) + Fraction(event["duration"])
            ends[voice] = max(ends.get(voice, Fraction(0)), end)
        per_voice[str(measure["number"])] = {
            voice: str(end) for voice, end in sorted(ends.items())
        }
    return per_voice


def junit_totals(pattern: str):
    files = sorted(glob.glob(pattern))
    totals = Counter()
    cases = []
    for filename in files:
        root = ET.parse(filename).getroot()
        for key in ("tests", "failures", "errors", "skipped"):
            totals[key] += int(root.attrib.get(key, 0))
        cases.extend(case.attrib.get("name", "") for case in root.findall("testcase"))
    return len(files), totals, cases


# 1. Identity, source, raw image and manifest binding.
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_path = ROOT / (
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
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

source_files = [
    "tools/local-pitch-detector/semantic_producer.py",
    "tools/local-pitch-detector/test_semantic_producer.py",
    "tools/local-pitch-detector/lock.json",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt",
    "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt",
]
source_hashes = {name: sha(ROOT / name) for name in source_files}

raw_dir = AFTER / "raw-evidence"
prior_raw_dir = HERE / "artifacts/after-slice40/raw-evidence"
manifest = read(raw_dir / "p004.manifest.json")
manifest_system = next(
    system for system in manifest["systems"] if system["system_id"] == "p004-s01"
)
width, height, pixels = load_gray_png(raw_dir / "p004-s01.normalized.png")
check(
    "real p004-s01 normalized image is 2380x287 and retained bytes equal slice 40",
    (width, height) == (2380, 287)
    and sha(raw_dir / "p004-s01.normalized.png")
    == sha(prior_raw_dir / "p004-s01.normalized.png"),
    [width, height],
)
check(
    "real p004-s01 raw rows equal slice 40 and manifest bind the 4885-wide crop",
    sha(raw_dir / "p004-s01.raw-adaptive.json")
    == sha(prior_raw_dir / "p004-s01.raw-adaptive.json")
    and manifest_system["crop_size_px"][0] == 4885,
    manifest_system["crop_sha256"],
)
raw_rows = read(raw_dir / "p004-s01.raw-adaptive.json")
new_doc = read(AFTER / "results" / CHANGED)
new_events = flatten(new_doc)
check(
    "result crop hash equals the real manifest crop hash",
    new_doc["crop_sha256"] == manifest_system["crop_sha256"],
    new_doc["crop_sha256"],
)

# 2. Independently bind both changed raw rows to real events and measure pixels.
raw_by_event = {}
for row in raw_rows:
    if not str(row.get("cls", "")).startswith("note_"):
        continue
    event, _ = event_for_raw(row, new_events, width, height)
    if event is not None:
        raw_by_event[event["id"]] = (row, row["xyxy"])
check(
    "all 53 real raw note rows map one-to-one to the 53 p004-s01 note events",
    len(raw_by_event) == 53
    and len([e for e in new_events if e["kind"] == "note"]) == 53,
    len(raw_by_event),
)

row18, box18 = raw_by_event["n018"]
attrs18 = row18["attrs"]
valid18 = qualifying(
    box18, pixels, width, height,
    expected_bars=3, factor=3.0, inclusive=False,
    reject_more_than_expected=True,
)
check(
    "n018 is raw note_64th with up stem, no dot/grace, and real pixels show only three attached bars",
    row18["cls"] == "note_64th"
    and attrs18.get("stem_dir") == "up"
    and attrs18.get("dots") in ("<na>", None)
    and attrs18.get("grace") in ("<na>", None)
    and 0.0 <= float(row18["conf"]) <= 1.0
    and ink_in_box(box18, pixels, width, height) >= 8
    and bool(valid18),
    valid18[:4],
)

row37, box37 = raw_by_event["n037"]
attrs37 = row37["attrs"]
strict37 = qualifying(
    box37, pixels, width, height,
    expected_bars=4, factor=4.0, inclusive=False,
    reject_more_than_expected=False,
)
inclusive37 = qualifying(
    box37, pixels, width, height,
    expected_bars=4, factor=4.0, inclusive=True,
    reject_more_than_expected=False,
)
strict_top = stem_top(pixels, width, 1800, math.floor(box37[1]) - 1, False)
inclusive_top = stem_top(pixels, width, 1800, math.floor(box37[1]) - 1, True)
check(
    "n037 is raw note_32nd with up stem, no dot/grace and four real four-head-height attached bars",
    row37["cls"] == "note_32nd"
    and attrs37.get("stem_dir") == "up"
    and attrs37.get("dots") in ("<na>", None)
    and attrs37.get("grace") in ("<na>", None)
    and 0.0 <= float(row37["conf"]) <= 1.0
    and ink_in_box(box37, pixels, width, height) >= 8
    and bool(inclusive37),
    inclusive37[:4],
)
check(
    "n037 strict stem threshold stops below the upper beams, while inclusive gray 210 connects all four",
    not strict37
    and strict_top == 56 and inclusive_top == 28
    and pixels[55 * width + 1800] == 210
    and pixels[55 * width + 1801] == 210
    and inclusive37[0]["stem_length"] == 81
    and inclusive37[0]["minimum_stem"] == 65,
    {
        "strict_top": strict_top,
        "inclusive_top": inclusive_top,
        "gray_at_y55": [pixels[55 * width + 1800], pixels[55 * width + 1801]],
        "inclusive_stem_length": inclusive37[0]["stem_length"],
        "minimum_stem": inclusive37[0]["minimum_stem"],
    },
)

# Verify the two branches are narrow across all real raw notes in this image.
three_bar64 = []
inclusive_four32 = []
for row in raw_rows:
    cls = str(row.get("cls", ""))
    attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
    if cls not in ("note_64th", "note_32nd"):
        continue
    event, _ = event_for_raw(row, new_events, width, height)
    if event is None:
        continue
    raw_box = row["xyxy"]
    if (
        cls == "note_64th" and attrs.get("stem_dir") == "up"
        and attrs.get("dots") in ("<na>", None)
        and attrs.get("grace") in ("<na>", None)
        and qualifying(
            raw_box, pixels, width, height,
            expected_bars=3, factor=3.0, inclusive=False,
            reject_more_than_expected=True,
        )
    ):
        three_bar64.append(event["id"])
    if (
        cls == "note_32nd" and attrs.get("stem_dir") == "up"
        and attrs.get("dots") in ("<na>", None)
        and attrs.get("grace") in ("<na>", None)
        and qualifying(
            raw_box, pixels, width, height,
            expected_bars=4, factor=4.0, inclusive=True,
            reject_more_than_expected=False,
        )
    ):
        inclusive_four32.append(event["id"])
check(
    "the real three-bar raw-64th branch selects only n018",
    three_bar64 == ["n018"],
    three_bar64,
)
check(
    "the real inclusive-four-bar raw-32nd branch selects only n037 among up stems",
    inclusive_four32 == ["n037"],
    inclusive_four32,
)

# 3. Strict schema and all eight real runs are independently rebound.
schema_path = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
validator = jsonschema.Draft202012Validator(read(schema_path))
new_files = result_files(AFTER / "results")
invalid = []
for rel, path in sorted(new_files.items()):
    errors = sorted(error.message for error in validator.iter_errors(read(path)))
    if errors:
        invalid.append([rel, errors])
schema_report = read(AFTER / "schema-validation.json")
check(
    "strict LineResult 1.1 schema independently valid 29/29",
    len(new_files) == 29 and not invalid,
    {"valid": 29 - len(invalid), "invalid": invalid},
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

# 4. Byte-level before/after diff, exact fields and meter derivation.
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
    "exactly one real system changed; the other 28 are byte-identical",
    changed_rel == [CHANGED],
    {"identical": 28, "changed": changed_rel},
)

all_before = {
    (rel, event["id"]): event
    for rel in sorted(before_files)
    for event in flatten(read(before_files[rel]))
}
all_after = {
    (rel, event["id"]): event
    for rel in sorted(new_files)
    for event in flatten(read(new_files[rel]))
}
check(
    "global 1533 event keys remain identical",
    len(all_before) == len(all_after) == 1533 and set(all_before) == set(all_after),
    len(all_after),
)
changed_fields = Counter()
changed_ids = {}
for key in all_before:
    for field in sorted(set(all_before[key]) | set(all_after[key])):
        if all_before[key].get(field) != all_after[key].get(field):
            changed_fields[field] += 1
            changed_ids.setdefault(field, []).append(key)
check(
    "globally only 2 type, 2 duration and 19 onset values change",
    dict(changed_fields) == {"type": 2, "duration": 2, "onset": 19},
    dict(changed_fields),
)
check(
    "type/duration changes are exactly n018,n037 and only in p004-s01",
    sorted(k[1] for k in changed_ids.get("type", [])) == ["n018", "n037"]
    and all(k[0] == CHANGED for k in changed_ids.get("type", []) + changed_ids.get("duration", [])),
    changed_ids.get("type", []),
)
check(
    "global null type 13 and null onset 138 remain unchanged",
    sum(e.get("type") is None for e in all_before.values()) == 13
    and sum(e.get("type") is None for e in all_after.values()) == 13
    and sum(e.get("onset") is None for e in all_before.values()) == 138
    and sum(e.get("onset") is None for e in all_after.values()) == 138,
)
check(
    "p004-s01 has 54 events with all type/duration/onset/voice concrete",
    len(new_events) == 54
    and all(
        e.get("type") is not None and e.get("duration") is not None
        and e.get("onset") is not None and e.get("voice") != "unspecified"
        for e in new_events
    ),
)
old_doc = read(BEFORE / CHANGED)
old_events = flatten(old_doc)
old_by_id = {event["id"]: event for event in old_events}
new_by_id = {event["id"]: event for event in new_events}
expected_changes = {
    "n018": ("64th", "1/16", "32nd", "1/8"),
    "n037": ("32nd", "1/8", "64th", "1/16"),
}
for eid, (ot, od, nt, nd) in expected_changes.items():
    check(
        f"{eid} changes only its raw-contradicted class and duration",
        old_by_id[eid]["type"] == ot and old_by_id[eid]["duration"] == od
        and new_by_id[eid]["type"] == nt and new_by_id[eid]["duration"] == nd
        and old_by_id[eid]["onset"] == new_by_id[eid]["onset"]
        and old_by_id[eid]["voice"] == new_by_id[eid]["voice"]
        and old_by_id[eid]["tuplet"] is None and new_by_id[eid]["tuplet"] is None,
        {
            "type": [ot, nt], "duration": [od, nd],
            "onset": [old_by_id[eid]["onset"], new_by_id[eid]["onset"]],
        },
    )
onset_ids = sorted(k[1] for k in changed_ids.get("onset", []))
check(
    "19 changed onsets are exactly n019,n020,n021,n038 through n053",
    onset_ids == ["n019", "n020", "n021"] + [f"n{i:03d}" for i in range(38, 54)],
    onset_ids,
)
for eid, before_value, after_value in [
    ("n019", "21/16", "11/8"),
    ("n020", "23/16", "3/2"),
    ("n021", "27/16", "7/4"),
    ("n038", "17/16", "1"),
    ("n053", "2", "31/16"),
]:
    check(
        f"{eid} onset {before_value} -> {after_value}",
        old_by_id[eid]["onset"] == before_value
        and new_by_id[eid]["onset"] == after_value,
    )

old_ends = clock_ends(old_doc)
new_ends = clock_ends(new_doc)
old_voice_ends = voice_ends(old_doc)
new_voice_ends = voice_ends(new_doc)
check(
    "independent measure-clock endpoints before were 31/16 and 33/16, after both 2",
    old_ends == [Fraction(31, 16), Fraction(33, 16)]
    and new_ends == [Fraction(2), Fraction(2)],
    {
        "before": [str(v) for v in old_ends],
        "after": [str(v) for v in new_ends],
        "before_voice_ends": old_voice_ends,
        "after_voice_ends": new_voice_ends,
    },
)
check(
    "p004-s01 opening meter changes 4/4 fallback to explicit derived 2/4",
    old_doc["time"] == {"beats": 4, "beat_type": 4}
    and new_doc["time"] == {"beats": 2, "beat_type": 4}
    and all(TIME_DERIVED in m["warnings"] for m in new_doc["measures"])
    and all(TIME_FALLBACK not in m["warnings"] for m in new_doc["measures"])
    and TWO not in [w for m in new_doc["measures"] for w in m["warnings"]]
    and new_doc["key"] == old_doc["key"] == {"fifths": 0, "mode": None},
    new_doc["time"],
)
check(
    "derived meter is not claimed as printed; key fallback remains explicit",
    any(u["id"] == "sem-time-derived-001" and u["kind"] == "ambiguous" for u in new_doc["uncertainties"])
    and any(u["id"] == "sem-key-fallback-001" and u["kind"] == "missing_evidence" for u in new_doc["uncertainties"])
    and not any(u["id"] == "sem-time-fallback-001" for u in new_doc["uncertainties"]),
    [u["id"] for u in new_doc["uncertainties"]],
)
for index, (old_m, new_m) in enumerate(zip(old_doc["measures"], new_doc["measures"])):
    added = set(new_m["warnings"]) - set(old_m["warnings"])
    removed = set(old_m["warnings"]) - set(new_m["warnings"])
    expected_added = {THREE, TIME_DERIVED} if index == 0 else {TIME_DERIVED}
    check(
        f"p004-s01 m{index + 1} adds only the evidence-backed warning(s), removes only time fallback",
        added == expected_added and removed == {TIME_FALLBACK},
        {"added": sorted(added), "removed": sorted(removed)},
    )
check(
    "THREE warning is present only in measure 1; FOUR remains in both measures",
    THREE in new_doc["measures"][0]["warnings"]
    and THREE not in new_doc["measures"][1]["warnings"]
    and all(FOUR in m["warnings"] for m in new_doc["measures"]),
)

# 5. Independent test/log counts and evidence integrity.
app_files, app_totals, app_cases = junit_totals(
    str(ROOT / "ios/app/build/test-results/jvmTest/TEST-*.xml"),
)
cli_files, cli_totals, cli_cases = junit_totals(
    str(ROOT / "tools/recognition-cli/build/test-results/test/TEST-*.xml"),
)
check(
    "App JVM 909 tests from 112 files pass with zero failures/errors/skips",
    app_files == 112 and dict(app_totals) == {"tests": 909, "failures": 0, "errors": 0, "skipped": 0},
    {"files": app_files, "totals": dict(app_totals)},
)
check(
    "new real p004-s01 App regression ran",
    "realP004S01ThreeBar64thAndGrayBoundaryFourBar32ndReconcileWholeLineToTwoFour[jvm]" in app_cases,
)
check(
    "CLI 29 tests from 8 files pass with zero failures/errors/skips",
    cli_files == 8 and dict(cli_totals) == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0},
    {"files": cli_files, "totals": dict(cli_totals)},
)
python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
check(
    "Python 90 tests pass",
    "Ran 90 tests" in python_log and python_log.rstrip().endswith("OK"),
)
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check(
    "Gradle App/CLI/iOS command succeeded and iOS simulator compile task executed",
    "BUILD SUCCESSFUL" in gradle_log
    and "> Task :ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
)
cli_log = (AFTER / "logs/cli-fresh-rerun.log").read_text(encoding="utf-8")
check(
    "fresh CLI rerun executed the test task and succeeded",
    "BUILD SUCCESSFUL" in cli_log and "> Task :tools:recognition-cli:test" in cli_log,
)

passed = sum(item["pass"] for item in checks)
report = {
    "scope": "D-053 slice 41: p004-s01 raw64 three-bar ->32nd and raw32 inclusive-gray four-bar ->64th; 28 other real outputs byte-identical; D-053 remains running and unaccepted",
    "passed": passed,
    "total": len(checks),
    "acceptance_claimed": False,
    "GA_G_B_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "source_hashes": source_hashes,
    "raw_evidence": {
        "n018": {
            "raw_cls": row18["cls"], "raw_conf": row18["conf"],
            "stem_dir": attrs18.get("stem_dir"), "box": box18,
            "ink_lt128": ink_in_box(box18, pixels, width, height),
            "solutions": valid18[:8],
        },
        "n037": {
            "raw_cls": row37["cls"], "raw_conf": row37["conf"],
            "stem_dir": attrs37.get("stem_dir"), "box": box37,
            "ink_lt128": ink_in_box(box37, pixels, width, height),
            "strict_top": strict_top, "inclusive_top": inclusive_top,
            "gray_at_x1800_x1801_y55": [
                pixels[55 * width + 1800], pixels[55 * width + 1801],
            ],
            "solutions": inclusive37[:8],
        },
        "all_real_three_bar_raw64_ids": three_bar64,
        "all_real_inclusive_four_bar_raw32_up_ids": inclusive_four32,
    },
    "measure_clock_endpoints": {
        "before": [str(v) for v in old_ends],
        "after": [str(v) for v in new_ends],
    },
    "voice_clock_endpoints": {
        "before": old_voice_ends,
        "after": new_voice_ends,
        "limitation": "voice2 has only one explicit quarter rest ending at 1 while voice1 ends at 2; derived meter does not mean every voice is fully written out",
    },
    "changed_global_fields": dict(changed_fields),
    "changed_onset_ids": onset_ids,
    "app_junit": {"files": app_files, **dict(app_totals)},
    "cli_junit": {"files": cli_files, **dict(cli_totals)},
    "checks": checks,
}
out = AFTER / "audit-adjacent-beam-layers-slice.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({
    "passed": passed, "total": len(checks),
    "failed": [item["name"] for item in checks if not item["pass"]],
    "report_sha256": sha(out),
}, ensure_ascii=False, indent=2))
raise SystemExit(0 if passed == len(checks) else 1)
