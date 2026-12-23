#!/usr/bin/env python3
"""Independent audit for D-053 slice 37: highres blank-gap ghost drop.

This script does not import the semantic producer.  It rereads the archived
candidate/raw rows and independently decodes the normalized grayscale PNG,
checks the new real p001-s04 LineResult, compares all 29 real outputs with
slice 36, and verifies identity locks, strict schema, real-run bindings and
the new App JVM regression.  It makes no D-053 acceptance or G-A/G-B claim.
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
AFTER = HERE / "artifacts/after-slice37"
BEFORE = HERE / "artifacts/after-slice36/results"
OLD = "6fdbcfd43ede9349800e908129407adad43a324a33cc3cae2621a7242cb0809c"
NEW = "2004a5a8344e51205b2cc68737e1a1878a32d2f3a492bfbd0f0ee2d0f043fd83"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
DROPPED_ID = "sem-dropped-highres-blank-gap-001"
DROPPED_WARNING = "highres_only_blank_gap_candidate_not_asserted_as_note"
TIME_DERIVED = "time_signature_derived_from_uniform_detected_durations_not_printed"
TIME_FALLBACK = "time_signature_not_observed_in_this_crop_retained_line_default"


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


def box_iou(a, b):
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    area = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1])
    return inter / (area - inter) if area > inter else 0.0


def center_distance(a, b):
    return math.hypot(
        (a[0] + a[2]) * 0.5 - (b[0] + b[2]) * 0.5,
        (a[1] + a[3]) * 0.5 - (b[1] + b[3]) * 0.5,
    )


def best_raw_match(candidate_box, raw_rows):
    matches = []
    for index, row in enumerate(raw_rows):
        if not str(row.get("cls", "")).startswith("note"):
            continue
        raw_box = row["xyxy"]
        iou = box_iou(candidate_box, raw_box)
        distance = center_distance(candidate_box, raw_box)
        if iou >= 0.5 or distance <= 3.0:
            matches.append((iou if iou >= 0.5 else 0.5 - distance / 10.0,
                            iou, distance, index, row))
    return max(matches, key=lambda item: item[0]) if matches else None


# ---------------------------------------------------------------------------
# 1. Identity, weights/params and exact before/after membership
# ---------------------------------------------------------------------------
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_text = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
).read_text(encoding="utf-8")
check("lock uses new source identity", lock["source_sha256"] == NEW, lock["source_sha256"])
check("App host constant uses new source identity",
      f'sourceSha256 = "{NEW}"' in host_text and f'sourceSha256 = "{OLD}"' not in host_text)
check("weights and params unchanged",
      lock["weights_sha256"] == WEIGHTS and lock["params_hash"] == PARAMS)

old_files = result_files(BEFORE)
new_files = result_files(AFTER / "results")
check("both result sets contain 29 real systems",
      len(old_files) == 29 and len(new_files) == 29,
      {"before": len(old_files), "after": len(new_files)})
check("same relative result paths before and after", set(old_files) == set(new_files))
changed = sorted(
    rel for rel in new_files
    if new_files[rel].read_bytes() != old_files[rel].read_bytes()
)
check("exactly one real system changed", changed == ["p001/p001-s04.json"], changed)
check("other 28 real outputs are byte-identical",
      len(new_files) - len(changed) == 28)

# ---------------------------------------------------------------------------
# 2. Real-run logs, identity binding, strict schema and stderr
# ---------------------------------------------------------------------------
pages = ["p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"]
bindings = []
for page in pages:
    stdout_path = AFTER / "logs" / f"{page}.stdout"
    stderr_path = AFTER / "logs" / f"{page}.stderr"
    exit_path = AFTER / "logs" / f"{page}.exit"
    stdout = read(stdout_path)
    bindings.append({
        "page": page,
        "exit": exit_path.read_text().strip(),
        "stderr_bytes": stderr_path.stat().st_size,
        "recognized": stdout["systems_recognized"],
        "source": stdout["source_sha256"],
    })
    check(f"{page} exit 0, stderr empty", exit_path.read_text().strip() == "0"
          and stderr_path.stat().st_size == 0)
    check(f"{page} source identity is new", stdout["source_sha256"] == NEW)
    check(f"{page} weights/params unchanged",
          stdout["weights_sha256"] == WEIGHTS and stdout["params_hash"] == PARAMS)
    check(f"{page} reports four systems except D-050 one",
          stdout["systems_recognized"] == (1 if page == "d050" else 4))
    for summary in stdout["systems"]:
        target = AFTER / "results" / page / f"{summary['system_id']}.json"
        doc = read(target)
        flat = events(doc)
        check(
            f"{page}/{summary['system_id']} bound to stdout and byte hash",
            target.is_file()
            and sha(target) == summary["result_sha256"]
            and doc["system_id"] == summary["system_id"]
            and len(flat) == summary["events"]
            and len(doc["measures"]) == summary["measures"]
            and len(doc["uncertainties"]) == summary["uncertainties"],
        )
check("29 real systems across 8 invocations bound",
      sum(row["recognized"] for row in bindings) == 29)

schema_path = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
schema = read(schema_path)
schema_report = read(AFTER / "schema-validation.json")
validator_cls = jsonschema.validators.validator_for(schema)
validator = validator_cls(schema)
valid = 0
for rel, path in sorted(new_files.items()):
    doc = read(path)
    if not list(validator.iter_errors(doc)):
        valid += 1
check("strict line-result 1.1 schema 29/29",
      valid == 29 and schema_report["valid"] == 29 and schema_report["total"] == 29,
      {"valid": valid})
check("schema report binds source schema hash",
      schema_report["schema_sha256"] == sha(schema_path))

# ---------------------------------------------------------------------------
# 3. Independent raw/candidate/pixel evidence for the dropped ghost
# ---------------------------------------------------------------------------
raw_dir = AFTER / "raw-evidence"
manifest = read(raw_dir / "p001.manifest.json")
manifest_system = next(item for item in manifest["systems"]
                       if item["system_id"] == "p001-s04")
candidate_slice = read(raw_dir / "p001-s04.candidates-sys4.json")
candidates = candidate_slice["candidates"]
raw_rows = read(raw_dir / "p001-s04.raw-adaptive.json")
check("candidate slice bound to real manifest/crop",
      candidate_slice["system_id"] == "p001-s04"
      and candidate_slice["crop_sha256"] == manifest_system["crop_sha256"])

by_index = {item["index"]: item for item in candidates}
ghost = by_index[211]
upper = by_index[210]
lower = by_index[212]
check("ghost provenance is hi/highres_only with only S vote",
      ghost["source"] == "hi"
      and ghost["flags"] == ["highres_only"]
      and ghost["in_staff"] is None
      and [key for key in ("S", "G", "A", "R", "T", "C")
           if ghost["votes"].get(key) is not None] == ["S"])
check("ghost has exactly two same-group high-confidence siblings",
      ghost["group"] == 2 and ghost["group_size"] == 3
      and upper["group"] == 2 and lower["group"] == 2
      and upper["source"] == "base" and lower["source"] == "base"
      and upper["det_conf"] >= 0.5 and lower["det_conf"] >= 0.5)

upper_match = best_raw_match(upper["bbox"], raw_rows)
lower_match = best_raw_match(lower["bbox"], raw_rows)
ghost_match = best_raw_match(ghost["bbox"], raw_rows)
check("upper sibling is raw-backed 16th with IoU 1.0",
      upper_match is not None and upper_match[1] == 1.0
      and upper_match[4]["cls"] == "note_16th"
      and upper_match[4]["attrs"]["voice_slot"] == "1")
check("lower sibling is raw-backed 16th with IoU 1.0",
      lower_match is not None and lower_match[1] == 1.0
      and lower_match[4]["cls"] == "note_16th"
      and lower_match[4]["attrs"]["voice_slot"] == "1")
check("ghost has no raw note match under IoU>=0.5 or centre<=3px",
      ghost_match is None)
check("raw siblings are distinct rows",
      upper_match is not None and lower_match is not None
      and upper_match[3] != lower_match[3])

width, height, pixels = load_gray_png(raw_dir / "p001-s04.normalized.png")
check("normalized image matches real 2380x287 detector view",
      (width, height) == (2380, 287))
ghost_box = ghost["bbox"]
sibling_boxes = [upper_match[4]["xyxy"], lower_match[4]["xyxy"]]
x0 = max(0, int(math.floor(ghost_box[0])))
y0 = max(0, int(math.floor(ghost_box[1])))
x1 = min(width, int(math.ceil(ghost_box[2])))
y1 = min(height, int(math.ceil(ghost_box[3])))
dark_by_row: dict[int, int] = {}
unexplained = 0
for y in range(y0, y1):
    for x in range(x0, x1):
        if pixels[y * width + x] >= 128:
            continue
        dark_by_row[y] = dark_by_row.get(y, 0) + 1
        px, py = x + 0.5, y + 0.5
        if not any(box[0] <= px <= box[2] and box[1] <= py <= box[3]
                   for box in sibling_boxes):
            unexplained += 1
dark_rows = sorted(dark_by_row)
blank_rows = [y for y in range(dark_rows[0], dark_rows[-1] + 1)
              if y not in dark_by_row]
check("all 86 dark candidate-box pixels belong to two sibling boxes",
      sum(dark_by_row.values()) == 86 and unexplained == 0,
      {"dark": sum(dark_by_row.values()), "unexplained": unexplained,
       "dark_by_row": dark_by_row})
check("eight fully blank rows separate the top and bottom ink fragments",
      blank_rows == list(range(207, 215)), blank_rows)
check("ghost spans two real raw sibling boxes above and below",
      upper_match[4]["xyxy"][1] < ghost_box[1]
      and upper_match[4]["xyxy"][3] < ghost_box[3]
      and lower_match[4]["xyxy"][1] > ghost_box[1]
      and lower_match[4]["xyxy"][3] > ghost_box[3])

# ---------------------------------------------------------------------------
# 4. Real LineResult before/after: exact event and clock delta
# ---------------------------------------------------------------------------
old_doc = read(BEFORE / "p001/p001-s04.json")
new_doc = read(AFTER / "results/p001/p001-s04.json")
old_events = events(old_doc)
new_events = events(new_doc)
old_by_id = by_id(old_doc)
new_by_id = by_id(new_doc)
check("real p001-s04 60 -> 59 events",
      len(old_events) == 60 and len(new_events) == 59)
check("only n006 is removed, none added",
      set(old_by_id) - set(new_by_id) == {"n006"}
      and set(new_by_id) - set(old_by_id) == set())
check("all remaining events have concrete type/duration/onset/voice",
      all(event.get("type") and event.get("duration")
          and event.get("onset") is not None
          and event.get("voice") not in (None, "", "unassigned", "unspecified")
          for event in new_events))
field_diffs = Counter()
for eid in sorted(set(old_by_id) & set(new_by_id)):
    before_event, after_event = old_by_id[eid], new_by_id[eid]
    for field in set(before_event) | set(after_event):
        if before_event.get(field) != after_event.get(field):
            field_diffs[field] += 1
check("per-ID field delta is exactly ten previously-null onsets",
      dict(field_diffs) == {"onset": 10}, dict(field_diffs))
changed_ids = sorted(
    eid for eid in set(old_by_id) & set(new_by_id)
    if old_by_id[eid] != new_by_id[eid]
)
check("changed onset IDs are n008..n017", changed_ids == [f"n{i:03d}" for i in range(8, 18)])
check("pitch/bbox/confidence/voice/type/duration unchanged for all common IDs",
      all(
          all(old_by_id[eid].get(field) == new_by_id[eid].get(field)
              for field in ("step", "alter", "octave", "bbox", "confidence",
                            "voice", "type", "duration", "dots", "grace",
                            "tie", "slur", "tuplet"))
          for eid in set(old_by_id) & set(new_by_id)
      ))

measure_ends = []
for measure in new_doc["measures"]:
    ends = {}
    for event in measure["events"]:
        onset = Fraction(event["onset"])
        end = onset + Fraction(event["duration"])
        ends[event["voice"]] = max(ends.get(event["voice"], Fraction(0)), end)
    measure_ends.append({voice: str(end) for voice, end in sorted(ends.items())})
check("every complete measure voice ends at 2 quarters",
      all(end == "2" for ends in measure_ends for end in ends.values()),
      measure_ends)
check("top time changes 4/4 fallback -> 2/4 derived",
      old_doc["time"] == {"beats": 4, "beat_type": 4}
      and new_doc["time"] == {"beats": 2, "beat_type": 4})
check("all measures carry derived warning and no fallback",
      all(TIME_DERIVED in measure["warnings"]
          and TIME_FALLBACK not in measure["warnings"]
          for measure in new_doc["measures"]))
check("ghost-drop warning only on measure 1",
      [DROPPED_WARNING in measure["warnings"] for measure in new_doc["measures"]]
      == [True, False, False, False])
check("event type/duration/voice totals are 56x16th, 2x eighth, 1x half",
      Counter((event["type"], event["duration"], event["voice"])
              for event in new_events)
      == Counter({("16th", "1/4", "1"): 56, ("eighth", "1/2", "1"): 2,
                  ("half", "2", "2"): 1}))

old_unc = {item["id"]: item for item in old_doc["uncertainties"]}
new_unc = {item["id"]: item for item in new_doc["uncertainties"]}
check("old missing-row uncertainty removed in favor of explicit drop record",
      "sem-missing-001" not in new_unc and DROPPED_ID in new_unc)
dropped = new_unc[DROPPED_ID]
check("drop record names n006, measure 1 and ambiguous kind",
      dropped["event_id"] == "n006" and dropped["measure"] == 1
      and dropped["kind"] == "ambiguous")
check("time fallback uncertainty becomes derived",
      "sem-time-fallback-001" not in new_unc and "sem-time-derived-001" in new_unc)
check("curve and key uncertainties preserved",
      all(old_unc[key] == new_unc[key]
          for key in ("sem-curve-unresolved-001", "sem-curve-ambiguous-001",
                      "sem-key-fallback-001")))

# ---------------------------------------------------------------------------
# 5. App/CLI/Python runs
# ---------------------------------------------------------------------------
def junit_totals(directory: str):
    files = sorted(glob.glob(str(ROOT / directory / "TEST-*.xml")))
    totals = Counter()
    cases = []
    for filename in files:
        root = ET.parse(filename).getroot()
        for key in ("tests", "failures", "errors", "skipped"):
            totals[key] += int(root.attrib.get(key, 0))
        cases.extend(root.findall("testcase"))
    return len(files), totals, cases


app_files, app_totals, app_cases = junit_totals("ios/app/build/test-results/jvmTest")
cli_files, cli_totals, _ = junit_totals("tools/recognition-cli/build/test-results/test")
check("App JVM 905/905 across 112 files",
      app_files == 112 and app_totals["tests"] == 905
      and app_totals["failures"] == 0 and app_totals["errors"] == 0
      and app_totals["skipped"] == 0, {"files": app_files, **app_totals})
check("CLI 29/29 across 8 files",
      cli_files == 8 and cli_totals["tests"] == 29
      and cli_totals["failures"] == 0 and cli_totals["errors"] == 0
      and cli_totals["skipped"] == 0, {"files": cli_files, **cli_totals})
new_case = [case for case in app_cases
            if "realP001S04BlankGapGhostDroppedAndWholeLineDerivesTwoFour" in case.attrib.get("name", "")]
check("new real-input App regression executed without failure",
      len(new_case) == 1 and new_case[0].find("failure") is None
      and new_case[0].find("error") is None)
python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
check("Python full detector suite 86 tests OK",
      "Ran 86 tests" in python_log and "\nOK" in python_log
      and "FAILED" not in python_log)
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check("Gradle App/CLI/iOS simulator compile completed successfully",
      "BUILD SUCCESSFUL" in gradle_log
      and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
      and ":tools:recognition-cli:test" in gradle_log
      and ":ios:app:jvmTest" in gradle_log)
check("artifact directories contain raw, results, logs, schema and audit",
      all((AFTER / name).exists()
          for name in ("raw-evidence", "results", "logs", "schema-validation.json")))

changed_sources = [
    "tools/local-pitch-detector/semantic_producer.py",
    "tools/local-pitch-detector/test_semantic_producer.py",
    "tools/local-pitch-detector/lock.json",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt",
    "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt",
]
report = {
    "scope": (
        "D-053 slice 37: real p001-s04 highres-only blank-gap pitch ghost "
        "n006 is dropped only with two raw-backed same-group siblings and "
        "pixel proof that all 86 dark candidate-box pixels belong to them; "
        "m1 onsets complete, all four measures total 2 and existing uniform "
        "rule emits derived 2/4. D-053 remains running and is not accepted."
    ),
    "expectations_pass": all(item["pass"] for item in checks),
    "passed": sum(bool(item["pass"]) for item in checks),
    "total": len(checks),
    "acceptance_claimed": False,
    "GA_G_B_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "weights_sha256": WEIGHTS,
    "params_hash": PARAMS,
    "changed_source_files": {path: sha(ROOT / path) for path in changed_sources},
    "evidence": {
        "real_manifest_crop_sha256": manifest_system["crop_sha256"],
        "candidate_slice_sha256": sha(raw_dir / "p001-s04.candidates-sys4.json"),
        "raw_sha256": sha(raw_dir / "p001-s04.raw-adaptive.json"),
        "normalized_png_sha256": sha(raw_dir / "p001-s04.normalized.png"),
        "ghost": {key: ghost[key] for key in (
            "index", "pitch", "source", "det_conf", "bbox", "group",
            "group_size", "flags", "votes", "in_staff",
        )},
        "raw_sibling_boxes": sibling_boxes,
        "ghost_bbox_integer_pixels": [x0, y0, x1, y1],
        "dark_by_row": {str(key): value for key, value in sorted(dark_by_row.items())},
        "blank_rows": blank_rows,
        "measure_ends": measure_ends,
        "old_uncertainty_ids": sorted(old_unc),
        "new_uncertainty_ids": sorted(new_unc),
        "app_test": new_case[0].attrib if len(new_case) == 1 else None,
        "python_log_sha256": sha(AFTER / "logs/python-unittest.log"),
        "gradle_log_sha256": sha(AFTER / "logs/gradle-app-cli-ios.log"),
        "schema_report_sha256": sha(AFTER / "schema-validation.json"),
    },
    "checks": checks,
}
print(json.dumps(report, ensure_ascii=False, indent=2))
