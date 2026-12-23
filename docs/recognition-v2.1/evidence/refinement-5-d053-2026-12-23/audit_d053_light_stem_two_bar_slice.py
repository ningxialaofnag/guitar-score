#!/usr/bin/env python3
"""Independent audit of D-053 slice 42 (light-stem two-bar raw32 correction).

Does not import semantic_producer or worker.  Decodes the real normalized
grayscale PNG with the standard library, remeasures the printed stem and
stacked solid bars, maps the raw note box to the real LineResult event, and
checks every delta, warning, uncertainty, schema, test count and identity.
This is one in-progress slice of D-053, not a D-053 closure or a GA claim.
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
AFTER = HERE / "artifacts/after-slice42"
BEFORE = HERE / "artifacts/after-slice41/results"
OLD = "03c1cefba7f5b863480bd9a7ceec39b84dc53156f3b88809ed6d87b542ee37ec"
NEW = "32cb4dac811dc846cda3bc3da460620340411308e9c3dc727a65b4a474d2ce4d"
SEMANTIC_SHA = "f7313a06bbdb6d35d306f1d31f4696b6aa9c34d6f4339a90c6f19cde80f518d8"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
TWO = "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd"
FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"
DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
CHANGED = "p003/p003-s01.json"
BEFORE_ID = "p003-s01.raw-adaptive.json"
PNG_NAME = "p003-s01.normalized.png"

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
    return {path.relative_to(base).as_posix(): path for path in sorted(base.glob("*/*.json"))}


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
            width, height, depth, color, comp, filt, interlace = struct.unpack(">IIBBBBB", payload)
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


def runs_at(pixels: bytes, width: int, x: int, top: int, bottom: int, threshold: int):
    runs = []
    start = None
    for y in range(top, bottom + 1):
        dark = pixels[y * width + x] < threshold
        if dark and start is None:
            start = y
        elif not dark and start is not None:
            runs.append((start, y - 1, y - start))
            start = None
    if start is not None:
        runs.append((start, bottom, bottom - start + 1))
    return runs


def measure_stem(box, pixels: bytes, width: int, height: int):
    """Independent measurement of upward stem and >=5px stacked solid bars."""
    x0, y0, x1, y1 = box
    note_height = y1 - y0
    head_y = math.floor(y0) - 1
    beam_last = math.floor(y0) - 2
    minimum_stem = max(8, round(note_height * 3.0))
    stems, qualifying, counts = [], [], []
    for stem_x in range(max(0, math.floor(x1) - 4), min(width - 1, math.ceil(x1) + 1) + 1):
        if pixels[head_y * width + stem_x] > 209:
            continue
        top = head_y
        while top > 0 and pixels[(top - 1) * width + stem_x] <= 209:
            top -= 1
        length = head_y - top + 1
        if length < minimum_stem:
            continue
        stems.append({"stem_x": stem_x, "top": top, "head_y": head_y, "length": length})
        for offset in (-2, 2, -3, 3):
            reference_x = stem_x + offset
            if not 0 <= reference_x < width:
                continue
            bars = [run for run in runs_at(pixels, width, reference_x, top, beam_last, 128)
                    if run[2] >= 5]
            if not bars or abs(bars[0][0] - top) > 3:
                continue
            if any(bars[i + 1][0] - bars[i][1] - 1 < 2 for i in range(len(bars) - 1)):
                continue
            counts.append(len(bars))
            if len(bars) == 2:
                qualifying.append({
                    "stem_x": stem_x, "reference_x": reference_x, "top": top,
                    "head_y": head_y, "stem_length": length,
                    "minimum_stem": minimum_stem,
                    "bars": [list(bar) for bar in bars],
                })
    return stems, qualifying, sorted(set(counts))


def covering_beams(raw_rows, box):
    x0, y0, x1, y1 = box
    return [
        row["xyxy"] for row in raw_rows
        if row.get("cls") == "beam" and 0.0 <= row.get("conf", -1) <= 1.0
        and row["xyxy"][0] <= x1 <= row["xyxy"][2] and row["xyxy"][3] < y0
    ]


def raw_event_matches(row, doc, width, height):
    x0, y0, x1, y1 = row["xyxy"]
    box = [x0 / width, y0 / height, x1 / width, y1 / height]
    return [e for e in flatten(doc) if max(abs(a - b) for a, b in zip(e["bbox"], box)) < 3e-6]


def clock_endpoints(doc):
    endpoints = []
    for measure in doc["measures"]:
        by_voice = {}
        for event in measure["events"]:
            assert event["onset"] is not None and event["duration"] is not None
            end = Fraction(event["onset"]) + Fraction(event["duration"])
            voice = event["voice"]
            by_voice[voice] = max(by_voice.get(voice, Fraction(0)), end)
        endpoints.append({voice: str(end) for voice, end in by_voice.items()})
    return endpoints


def junit_counts(base: Path):
    files = sorted(base.glob("*.xml"))
    counts = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    new_passed = False
    for path in files:
        root = ET.parse(path).getroot()
        for key in counts:
            counts[key] += int(root.attrib.get(key, 0))
        for case in root.iter("testcase"):
            if "realP003S01LightStemTwoBarRaw32ReconcilesWholeLineToTwoFour" in case.attrib.get("name", ""):
                new_passed = not any(child.tag in ("failure", "error", "skipped") for child in case)
    return {"files": len(files), **counts, "new_passed": new_passed}


# Identity / source / immutable data boundaries --------------------------------
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host = (ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt").read_text()
check("lock uses the new composite source identity", lock["source_sha256"] == NEW, lock["source_sha256"])
check("lock does not use the previous identity", lock["source_sha256"] != OLD)
check("App host constant uses the new identity and old is absent", f'sourceSha256 = "{NEW}"' in host and OLD not in host)
check("real semantic_producer.py bytes are f7313a06...", sha(ROOT / "tools/local-pitch-detector/semantic_producer.py") == SEMANTIC_SHA)
check("weights hash unchanged", lock["weights_sha256"] == WEIGHTS)
check("params hash unchanged", lock["params_hash"] == PARAMS)

old_files = result_files(BEFORE)
new_files = result_files(AFTER / "results")
check("29 prior and 29 current real LineResult paths match", len(old_files) == 29 and set(old_files) == set(new_files), {"before": len(old_files), "after": len(new_files)})

schema_path = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
schema = read(schema_path)
validator = jsonschema.Draft202012Validator(schema)
schema_bad = []
for rel, path in new_files.items():
    for error in validator.iter_errors(read(path)):
        schema_bad.append([rel, error.message])
check("all 29 current real outputs pass the strict LineResult 1.1 schema", not schema_bad, {"valid": 29 - len(schema_bad), "invalid": schema_bad[:3]})

# Real runs: exits, stderr, stdout result hashes/counts, source/weights/params --
run_names = ["p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"]
run_systems = 0
for name in run_names:
    logdir = AFTER / "logs"
    check(f"{name}: exit file is exactly 0", (logdir / f"{name}.exit").read_text().strip() == "0")
    check(f"{name}: stderr is empty", (logdir / f"{name}.stderr").stat().st_size == 0)
    summary = json.loads((logdir / f"{name}.stdout").read_text())
    check(f"{name}: stdout is bound to new source/weights/params", summary["source_sha256"] == NEW and summary["weights_sha256"] == WEIGHTS and summary["params_hash"] == PARAMS)
    check(f"{name}: stdout systems count matches", summary["systems_recognized"] == len(summary["systems"]))
    for row in summary["systems"]:
        path = AFTER / "results" / (name if name == "d050" else name) / f'{row["system_id"]}.json'
        if name == "d050":
            path = AFTER / "results/d050/p002-s01.json"
        doc = read(path)
        events = flatten(doc)
        checks_ok = (
            row["result_sha256"] == hashlib.sha256(path.read_bytes()).hexdigest()
            and row["events"] == len(events)
            and row["measures"] == len(doc["measures"])
            and row["uncertainties"] == len(doc["uncertainties"])
        )
        check(f'{row["system_id"]}: stdout result SHA and counts equal file', checks_ok, {"path": str(path.relative_to(HERE)), "events": len(events)})
        run_systems += 1
check("eight real runs covered exactly 29 systems", run_systems == 29)

# Whole 29-system before/after delta ------------------------------------------
identical, changed = [], []
field_counts = Counter()
changed_by_id = {}
old_event_count = new_event_count = 0
nulls = [Counter(), Counter()]
ids_same_all = True
field_deltas = []
for rel in sorted(old_files):
    old_path, new_path = old_files[rel], new_files[rel]
    old_bytes, new_bytes = old_path.read_bytes(), new_path.read_bytes()
    if old_bytes == new_bytes:
        identical.append(rel)
    else:
        changed.append(rel)
    old_doc, new_doc = read(old_path), read(new_path)
    old_events, new_events = flatten(old_doc), flatten(new_doc)
    old_event_count += len(old_events)
    new_event_count += len(new_events)
    for index, (old_event, new_event) in enumerate(zip(old_events, new_events)):
        for key in ("type", "duration", "onset"):
            nulls[0][key] += old_event.get(key) is None
            nulls[1][key] += new_event.get(key) is None
    old_by_id, new_by_id = {e["id"]: e for e in old_events}, {e["id"]: e for e in new_events}
    if set(old_by_id) != set(new_by_id):
        ids_same_all = False
    if old_bytes == new_bytes:
        continue
    for event_id in old_by_id:
        for key in sorted(set(old_by_id[event_id]) | set(new_by_id[event_id])):
            if old_by_id[event_id].get(key) != new_by_id[event_id].get(key):
                field_counts[key] += 1
                changed_by_id.setdefault(event_id, {})[key] = [old_by_id[event_id].get(key), new_by_id[event_id].get(key)]
                field_deltas.append({"id": event_id, "field": key, "before": old_by_id[event_id].get(key), "after": new_by_id[event_id].get(key)})

check("28 of 29 real outputs are byte-identical to slice 41", len(identical) == 28, identical)
check("exactly p003/p003-s01 is changed", changed == [CHANGED], changed)
check("all 29 systems preserve event IDs", ids_same_all)
check("global event count is 1533 before and after", old_event_count == new_event_count == 1533, [old_event_count, new_event_count])
check("global null type/duration/onset counts are unchanged at 13/13/138", nulls[0] == nulls[1] and nulls[1] == Counter({"type": 13, "duration": 13, "onset": 138}), [dict(nulls[0]), dict(nulls[1])])
check("only type/duration/onset event fields changed", set(field_counts) == {"type", "duration", "onset"}, dict(field_counts))
check("global field delta is exactly 1 type, 1 duration, 4 onset", field_counts == Counter({"onset": 4, "type": 1, "duration": 1}), dict(field_counts))
check("exactly n008,n009,n010,n011,n012 event IDs changed", set(changed_by_id) == {"n008", "n009", "n010", "n011", "n012"}, dict(changed_by_id))

old_doc = read(old_files[CHANGED])
new_doc = read(new_files[CHANGED])
old_events = flatten(old_doc)
new_events = flatten(new_doc)
old_by_id = {e["id"]: e for e in old_events}
new_by_id = {e["id"]: e for e in new_events}
check("p003-s01 retains 47 events and measure counts [12,11,12,12]", len(new_events) == 47 and [len(m["events"]) for m in new_doc["measures"]] == [12, 11, 12, 12])
check("p003-s01 event IDs and order are unchanged", [e["id"] for e in old_events] == [e["id"] for e in new_events])
check("n008 raw32 becomes 16th/1/4", new_by_id["n008"]["type"] == "16th" and new_by_id["n008"]["duration"] == "1/4")
check("n008 onset remains 1", new_by_id["n008"]["onset"] == old_by_id["n008"]["onset"] == "1")
for eid, onset in {"n009": "5/4", "n010": "3/2", "n011": "13/8", "n012": "7/4"}.items():
    check(f"{eid} onset advances to {onset}", new_by_id[eid]["onset"] == onset)
check("n010/n011 remain true 32nds and n012 remains 16th", new_by_id["n010"]["type"] == "32nd" and new_by_id["n011"]["type"] == "32nd" and new_by_id["n012"]["type"] == "16th")
check("only n008 type/duration and four following onsets changed in p003-s01", field_counts == Counter({"onset": 4, "type": 1, "duration": 1}))
check("all non-target event fields stay identical", all(
    old_by_id[eid].get(k) == new_by_id[eid].get(k)
    for eid in old_by_id for k in set(old_by_id[eid]) | set(new_by_id[eid])
    if not (eid == "n008" and k in ("type", "duration")) and not (eid in ("n009", "n010", "n011", "n012") and k == "onset")
))

# Meter, warnings, uncertainty and clocks ------------------------------------
check("top time changes from 4/4 fallback to 2/4 derived", old_doc["time"] == {"beats": 4, "beat_type": 4} and new_doc["time"] == {"beats": 2, "beat_type": 4})
check("measure-1 printed-attribute time also changes 4/4 to 2/4", old_doc["measures"][0]["attributes"]["time"] == {"beats": 4, "beat_type": 4} and new_doc["measures"][0]["attributes"]["time"] == {"beats": 2, "beat_type": 4})
check("later measure attribute placeholders stay None", [m["attributes"] for m in new_doc["measures"][1:]] == [None, None, None])
check("m1 gains the two-bar warning, which was absent before", TWO not in old_doc["measures"][0]["warnings"] and TWO in new_doc["measures"][0]["warnings"])
check("m2 two-bar warning already present, unchanged", TWO in old_doc["measures"][1]["warnings"] and TWO in new_doc["measures"][1]["warnings"])
check("m1..m4 drop fallback time warnings and all gain derived warnings", all(FALLBACK in m["warnings"] and DERIVED not in m["warnings"] for m in old_doc["measures"]) and all(DERIVED in m["warnings"] and FALLBACK not in m["warnings"] for m in new_doc["measures"]), {"derived_all": True, "fallback_removed_all": True})
check("slur/curve warnings remain untouched on m1..m3", all(
    [w for w in old_doc["measures"][i]["warnings"] if "slur" in w or "curve" in w] ==
    [w for w in new_doc["measures"][i]["warnings"] if "slur" in w or "curve" in w]
    for i in range(3)
))
check("new p003-s01 uncertainties are derived-time and key fallback", [u["id"] for u in new_doc["uncertainties"]] == ["sem-time-derived-001", "sem-key-fallback-001"])
check("derived time uncertainty is an explicit ambiguity and key remains missing evidence", new_doc["uncertainties"][0]["kind"] == "ambiguous" and new_doc["uncertainties"][1]["kind"] == "missing_evidence")
clock_before = clock_endpoints(old_doc)
clock_after = clock_endpoints(new_doc)
check("p003-s01 measure clock endpoints were 15/8,2,2,2 and become 2,2,2,2", clock_before == [{"1": "15/8"}, {"1": "2"}, {"1": "2"}, {"1": "2"}] and clock_after == [{"1": "2"}] * 4, {"before": clock_before, "after": clock_after})

# Real raw + independent pixel measurement ------------------------------------
raw_path = AFTER / "raw-evidence" / BEFORE_ID
png_path = AFTER / "raw-evidence" / PNG_NAME
manifest_path = AFTER / "raw-evidence/p003.manifest.json"
raw = read(raw_path)
width, height, pixels = load_gray_png(png_path)
check("real normalized PNG is 2380x340 and hash equals archived evidence", (width, height) == (2380, 340) and sha(png_path) == "4df665f03abd598986b1e7c3e999df5df2bd1d46029e67638a756e93e9080985", {"width": width, "height": height})
check("raw-adaptive SHA equals archived evidence", sha(raw_path) == "53060cf34d8e0c9ce59e8d913c7dcc878f2b25acae3752c3ac9213578f1d42e7")
manifest = read(manifest_path)
source_system = next(s for s in manifest["systems"] if s["system_id"] == "p003-s01")
check("manifest crop SHA equals p003-s01 LineResult crop SHA", source_system["crop_sha256"] == new_doc["crop_sha256"])
raw_classes = Counter(row.get("cls") for row in raw)
check("raw has 47 note rows (38 16th, 8 32nd, 1 eighth) plus 8 beam, 4 measure, 5 single barlines", raw_classes == Counter({"note_16th": 38, "note_32nd": 8, "note_eighth": 1, "beam": 8, "measure": 4, "barLine_single": 5, "curve": 3, "clef_G2": 1, "spanEnd_tl": 1, "dynam_mf": 1, "grpSym_bracket": 1, "dynam_f": 1, "accid_sharp": 1}), dict(raw_classes))
raw32 = [(index, row) for index, row in enumerate(raw) if row.get("cls") == "note_32nd"]
check("eight raw 32nd rows exist", len(raw32) == 8)
target_index, target_row = next((i, r) for i, r in raw32 if r["xyxy"] == [458.7, 87.4, 480.9, 104.0])
check("target is raw index69, note_32nd conf0.487, stem_dir up, no dots/grace", target_index == 69 and target_row["conf"] == 0.487 and target_row["attrs"] == {"staff_position": "9", "stem_dir": "up", "dots": "<na>", "grace": "<na>", "voice_slot": "1"}, target_row.get("attrs"))
matches = raw_event_matches(target_row, new_doc, width, height)
check("target raw box maps uniquely to LineResult n008", len(matches) == 1 and matches[0]["id"] == "n008")
ink = sum(pixels[y * width + x] < 128 for y in range(math.floor(87.4), math.ceil(104.0)) for x in range(math.floor(458.7), math.ceil(480.9)))
stems, solutions, observed_counts = measure_stem(target_row["xyxy"], pixels, width, height)
check("target has continuous light upward stems at x478/479 from y20 to head (67 px, min 50)", [(s["stem_x"], s["top"], s["length"]) for s in stems] == [(478, 20, 67), (479, 20, 67)], stems)
check("all qualifying stem-free reference columns show exactly two thick solid bars", observed_counts == [2], observed_counts)
check("reference x481 gives two bars [21..29](9px) and [36..43](8px), top alignment 1px", any(sol["reference_x"] == 481 and sol["bars"] == [[21, 29, 9], [36, 43, 8]] and sol["top"] == 20 for sol in solutions), solutions[:4])
check("target ink count in its raw notehead box is 261", ink == 261, ink)
cover = covering_beams(raw, target_row["xyxy"])
check("exactly one confident raw beam covers target right edge and sits above the notehead", cover == [[478.8, 17.8, 705.1, 65.4]], cover)

# Scan every real raw 32nd upward stem; only one passes this narrow two-bar gate.
gate_hits = []
for index, row in raw32:
    if row.get("attrs", {}).get("stem_dir") != "up":
        continue
    box = row["xyxy"]
    st, sols, counts = measure_stem(box, pixels, width, height)
    covers = covering_beams(raw, box)
    gate = bool(st) and counts == [2] and len(covers) == 1
    if gate:
        evs = raw_event_matches(row, new_doc, width, height)
        gate_hits.append(evs[0]["id"] if len(evs) == 1 else None)
check("only n008 passes the real two-bar/one-covering-beam/stem-up gate among all eight raw32", gate_hits == ["n008"], gate_hits)
# The other two m1 raw32 notes have measurable third bars on some stem-free refs.
for index, expected_id, expected_counts in ((24, "n011", [1, 2, 3]), (50, "n010", [2, 3])):
    row = raw[index]
    st, sols, counts = measure_stem(row["xyxy"], pixels, width, height)
    events = raw_event_matches(row, new_doc, width, height)
    check(f"{expected_id} raw32 remains because third-bar evidence exists on other stem-free refs", [e["id"] for e in events] == [expected_id] and 3 in counts and new_by_id[expected_id]["type"] == "32nd", counts)

# Verification logs and JUnit counts -----------------------------------------
python_log = (AFTER / "logs/python-unittest.log").read_text()
check("Python has 91 passing tests including the new light-stem gate test", "Ran 91 tests" in python_log and "\nOK" in python_log and "test_light_stem_two_thick_bars_with_one_covering_raw_beam_is_16th_only" in python_log and "FAILED" not in python_log)
app_junit = junit_counts(ROOT / "ios/app/build/test-results/jvmTest")
check("App JVM JUnit has 112 files, 910 tests, 0 failures/errors/skips", app_junit["files"] == 112 and app_junit["tests"] == 910 and app_junit["failures"] == app_junit["errors"] == app_junit["skipped"] == 0, app_junit)
check("new real p003-s01 App JVM regression passed", app_junit["new_passed"])
cli_junit = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
check("CLI JUnit has 8 files, 29 tests, 0 failures/errors/skips", cli_junit["files"] == 8 and cli_junit["tests"] == 29 and cli_junit["failures"] == cli_junit["errors"] == cli_junit["skipped"] == 0, cli_junit)
app_log = (AFTER / "logs/gradle-app-ios.log").read_text()
cli_log = (AFTER / "logs/cli-fresh-rerun.log").read_text()
check("App jvmTest and iOS simulator compile executed and command succeeded", "> Task :ios:app:jvmTest" in app_log and "> Task :ios:app:compileKotlinIosSimulatorArm64" in app_log and "BUILD SUCCESSFUL" in app_log and "90 actionable tasks: 90 executed" in app_log)
check("CLI tests executed fresh (16/16 tasks) and succeeded", "> Task :tools:recognition-cli:test" in cli_log and "BUILD SUCCESSFUL" in cli_log and "16 actionable tasks: 16 executed" in cli_log)

passed = sum(1 for item in checks if item["pass"])
report = {
    "scope": "D-053 slice 42: real p003-s01 n008 raw 32nd connected to exactly two thick printed bars by a light continuous stem, with one covering confident raw beam; 28 other real outputs byte-identical; D-053 remains running and is not accepted",
    "passed": passed,
    "total": len(checks),
    "acceptance_claimed": False,
    "GA_G_B_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "source_hashes": {
        "tools/local-pitch-detector/semantic_producer.py": sha(ROOT / "tools/local-pitch-detector/semantic_producer.py"),
        "tools/local-pitch-detector/test_semantic_producer.py": sha(ROOT / "tools/local-pitch-detector/test_semantic_producer.py"),
        "tools/local-pitch-detector/lock.json": sha(ROOT / "tools/local-pitch-detector/lock.json"),
        "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt": sha(ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"),
        "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt": sha(ROOT / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt"),
    },
    "raw_evidence": {
        "n008": {
            "raw_index": target_index, "raw_cls": target_row["cls"], "raw_conf": target_row["conf"],
            "stem_dir": target_row["attrs"]["stem_dir"], "box": target_row["xyxy"],
            "ink_lt128": ink, "continuous_stems": stems,
            "observed_bar_counts_at_qualifying_references": observed_counts,
            "solutions": solutions,
            "covering_raw_beams": cover,
        },
        "all_real_raw32_up_two_bar_one_beam_gate_hits": gate_hits,
        "residual_true_32nd_with_third_bar": {
            "n010": {"raw_index": 50, "observed_bar_counts": measure_stem(raw[50]["xyxy"], pixels, width, height)[2]},
            "n011": {"raw_index": 24, "observed_bar_counts": measure_stem(raw[24]["xyxy"], pixels, width, height)[2]},
        },
        "normalized_png_sha256": sha(png_path),
        "raw_adaptive_sha256": sha(raw_path),
        "manifest_sha256": sha(manifest_path),
        "normalized_size": [width, height],
    },
    "changed_global_fields": dict(field_counts),
    "changed_onset_ids": ["n009", "n010", "n011", "n012"],
    "changed_event_ids": sorted(changed_by_id),
    "field_deltas": field_deltas,
    "p003_s01_event_counts": [12, 11, 12, 12],
    "measure_clock_endpoints": {"before": ["15/8", "2", "2", "2"], "after": ["2", "2", "2", "2"]},
    "time_before_after": {"before": old_doc["time"], "after": new_doc["time"]},
    "app_junit": app_junit,
    "cli_junit": cli_junit,
    "checks": checks,
}
output = AFTER / "audit-light-stem-two-bar-slice.json"
output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({"passed": passed, "total": len(checks), "report": str(output)}, ensure_ascii=False))
if passed != len(checks):
    for item in checks:
        if not item["pass"]:
            print("FAIL", item)
    raise SystemExit(1)
