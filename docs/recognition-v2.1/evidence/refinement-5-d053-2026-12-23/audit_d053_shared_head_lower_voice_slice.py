#!/usr/bin/env python3
"""Independent audit of D-053 slice 44 (unflagged shared-head down-stem voice).

Does not import the producer, worker or app.  It decodes the real normalized
grayscale PNGs with the standard library, independently measures each reported
filled notehead/downward stem/no-flag region, checks the raw rows and the
three real LineResult deltas, and verifies tests, schema, truth score and
identity.  This is one in-progress D-053 slice, not D-053 closure or G-A/G-B.
"""
from __future__ import annotations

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
AFTER = HERE / "artifacts/after-slice44"
BEFORE = HERE / "artifacts/after-slice42/results"
OLD = "32cb4dac811dc846cda3bc3da460620340411308e9c3dc727a65b4a474d2ce4d"
NEW = "f5482e83dd10b197e9ef9bde1650ad6245afa10bfa77a4bc4ede69c722fbdf3b"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
WARNING = "shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter"
TARGETS = {
    "p002/p002-s02.json": {
        "system_id": "p002-s02",
        "page": "p002",
        "raw": "p002-s02.raw-adaptive.json",
        "png": "p002-s02.normalized.png",
        "manifest": "p002.manifest.json",
        "old_counts": [11, 12, 12],
        "new_counts": [12, 13, 13],
    },
    "p003/p003-s01.json": {
        "system_id": "p003-s01",
        "page": "p003",
        "raw": "p003-s01.raw-adaptive.json",
        "png": "p003-s01.normalized.png",
        "manifest": "p003.manifest.json",
        "old_counts": [12, 11, 12, 12],
        "new_counts": [13, 12, 13, 13],
    },
    "p005/p005-s01.json": {
        "system_id": "p005-s01",
        "page": "p005",
        "raw": "p005-s01.raw-adaptive.json",
        "png": "p005-s01.normalized.png",
        "manifest": "p005.manifest.json",
        "old_counts": [12, 11, 15, 8],
        "new_counts": [13, 12, 16, 8],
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


def measure_plain_down_stem(box, pixels: bytes, width: int, height: int):
    """Independent measurement of notehead ink, continuous downward stem,
    lateral body width and blank rows below the tip."""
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
        xs = [x for x in range(max(0, x_down - 20), min(width, x_down + 21))
              if pixels[y * width + x] < 210]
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
    below_count = sum(
        1
        for y in range(run_end + 2, min(height, run_end + 20))
        for x in range(max(0, x_down - 12), min(width, x_down + 13))
        if pixels[y * width + x] < 210
    )
    return {
        "notehead_dark_pixels_lt128": dark_notehead,
        "downward_stem_x": x_down,
        "downward_stem_run_px": [run_start, run_end],
        "downward_stem_length_px": run_length,
        "stem_body_max_width_px": max(widths) if widths else None,
        "stem_rows_without_containing_run": rows_without_stem,
        "dark_pixels_below_tip_next18rows": below_count,
        "pure_plain_downward_unflagged_shape": (
            dark_notehead >= 200 and run_length >= 40
            and iy0 <= run_start <= iy1 + 2 and run_end > iy1 + 30
            and not rows_without_stem and widths and max(widths) <= 6
            and below_count == 0
        ),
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
    old_files = {p.relative_to(BEFORE).as_posix(): p for p in sorted(BEFORE.glob("*/*.json"))}
    new_files = {
        p.relative_to(AFTER / "results").as_posix(): p
        for p in sorted((AFTER / "results").glob("*/*.json"))
    }
    check("same 29 prior and new real systems are present", len(old_files) == 29 and set(old_files) == set(new_files), {"old": len(old_files), "new": len(new_files)})
    changed = [
        rel for rel in sorted(new_files)
        if old_files[rel].read_bytes() != new_files[rel].read_bytes()
    ]
    check("exactly three real systems changed", changed == sorted(TARGETS), changed)

    deltas = {}
    old_total = new_total = 0
    all_prefixes_preserved = True
    all_root_other_equal = True
    all_uncertainties_equal = True
    extras_total = []
    for rel in sorted(new_files):
        old_doc, new_doc = read(old_files[rel]), read(new_files[rel])
        old_events, new_events = flatten(old_doc), flatten(new_doc)
        old_total += len(old_events)
        new_total += len(new_events)
        if rel not in TARGETS:
            continue
        spec = TARGETS[rel]
        system_id = spec["system_id"]
        check(f"{system_id}: event and per-measure counts match expected increments", [len(m["events"]) for m in old_doc["measures"]] == spec["old_counts"] and [len(m["events"]) for m in new_doc["measures"]] == spec["new_counts"] and len(new_events) - len(old_events) == sum(b - a for a, b in zip(spec["old_counts"], spec["new_counts"])), {"old": spec["old_counts"], "new": spec["new_counts"]})
        all_root_other_equal &= {
            key: value for key, value in old_doc.items() if key != "measures"
        } == {
            key: value for key, value in new_doc.items() if key != "measures"
        }
        all_uncertainties_equal &= old_doc["uncertainties"] == new_doc["uncertainties"]
        extra_rows = []
        for mi, (old_m, new_m) in enumerate(zip(old_doc["measures"], new_doc["measures"])):
            old_es, new_es = old_m["events"], new_m["events"]
            all_prefixes_preserved &= new_es[:len(old_es)] == old_es
            added = new_es[len(old_es):]
            if len(added) == 1:
                extra = added[0]
                upper = next(
                    (event for event in old_es if event["onset"] == "0"),
                    None,
                )
                checks_one = (
                    upper is not None
                    and upper["kind"] == "note" and not upper["rest"]
                    and upper["voice"] == "1" and upper["type"] == "16th"
                    and upper["duration"] == "1/4"
                    and sum(1 for event in old_es if event["onset"] == "0") == 1
                    and extra["id"] not in {event["id"] for event in old_es}
                    and extra["kind"] == "note" and not extra["rest"]
                    and extra["step"] == upper["step"] and extra["alter"] == upper["alter"]
                    and extra["octave"] == upper["octave"]
                    and extra["bbox"] == upper["bbox"]
                    and extra["confidence"] == upper["confidence"]
                    and extra["type"] == "quarter" and extra["duration"] == "1"
                    and extra["voice"] == "2" and extra["onset"] == "0"
                    and extra["dots"] == 0 and extra["grace"] is False
                    and extra["tie"] is None and extra["slur"] is None
                    and extra["tuplet"] is None
                    and extra["finger_left"] is None and extra["finger_right"] is None
                    and extra["tech"] is None
                )
                check(f"{system_id} m{mi + 1}: one appended lower quarter shares only the upper printed head", checks_one, extra)
                warnings_added = _multiset_delta(old_m["warnings"], new_m["warnings"])
                check(f"{system_id} m{mi + 1}: only the explicit shared-head warning was added", warnings_added == [WARNING], {"added": warnings_added, "removed": _multiset_delta(new_m["warnings"], old_m["warnings"])})
                extra_rows.append({"id": extra["id"], "upper_id": upper["id"] if upper else None, "measure": mi + 1, "bbox": extra["bbox"], "voice": extra["voice"], "type": extra["type"], "duration": extra["duration"], "onset": extra["onset"]})
            else:
                check(f"{system_id} m{mi + 1}: event list and warnings are unchanged", old_es == new_es and old_m["warnings"] == new_m["warnings"], {"old": len(old_es), "new": len(new_es)})
        extras_total.extend(extra_rows)
        deltas[system_id] = {"changed_system": True, "extra_lower_events": extra_rows, "event_delta": len(new_events) - len(old_events), "old_result_sha256": sha(old_files[rel]), "new_result_sha256": sha(new_files[rel])}
    check("all previous real events remain exact per-system prefixes in original order", all_prefixes_preserved)
    check("changed systems retain every root field except measures", all_root_other_equal)
    check("changed systems retain all uncertainties exactly", all_uncertainties_equal)
    check("global real event count grows 1533 -> 1543 with ten new lower quarter events", (old_total, new_total, len(extras_total)) == (1533, 1543, 10), {"old": old_total, "new": new_total, "extras": len(extras_total)})

    pixel_rows = []
    for rel in sorted(TARGETS):
        spec = TARGETS[rel]
        raw = read(AFTER / "raw-evidence" / spec["raw"])
        png_path = AFTER / "raw-evidence" / spec["png"]
        width, height, pixels = load_gray_png(png_path)
        new_doc = read(new_files[rel])
        live_extras = {
            (mi + 1, event["id"]): event
            for mi, measure in enumerate(new_doc["measures"])
            for event in measure["events"][len(read(old_files[rel])["measures"][mi]["events"]):]
        }
        both_rows = [
            (index, row) for index, row in enumerate(raw)
            if row.get("cls", "").startswith("note_")
            and (row.get("attrs") or {}).get("stem_dir") == "both"
        ]
        check(f"{spec['system_id']}: raw stem_dir=both count equals added lower events", len(both_rows) == len(live_extras), {"raw_both": len(both_rows), "added": len(live_extras)})
        for raw_index, row in both_rows:
            box = row["xyxy"]
            norm = [box[0] / width, box[1] / height, box[2] / width, box[3] / height]
            matched = [
                (key, event) for key, event in live_extras.items()
                if max(abs(a - b) for a, b in zip(event["bbox"], norm)) < 2e-5
            ]
            if len(matched) != 1:
                check(f"{spec['system_id']} raw[{raw_index}] maps to exactly one added lower event", False, matched)
                continue
            (mi, lower_id), lower = matched[0]
            old_m = read(old_files[rel])["measures"][mi - 1]
            upper = next(event for event in old_m["events"] if event["onset"] == "0")
            attrs = row.get("attrs") or {}
            pixel = measure_plain_down_stem(box, pixels, width, height)
            beams = [
                candidate for candidate in raw
                if candidate.get("cls") == "beam"
                and 0.0 <= candidate.get("conf", -1) <= 1.0
                and candidate["xyxy"][0] <= box[2] + 2.0
                and candidate["xyxy"][2] >= box[2] - 2.0
                and candidate["xyxy"][3] < box[1]
            ]
            raw_ok = (
                row["cls"] in ("note_16th", "note_32nd")
                and 0.5 <= row["conf"] <= 1.0
                and attrs.get("voice_slot") == "1"
                and attrs.get("dots") not in ("0", "1", "2", "3")
                and attrs.get("grace") in ("<na>", None, "")
                and len(beams) == 1
            )
            event_ok = (
                upper["step"] == lower["step"] and upper["alter"] == lower["alter"]
                and upper["octave"] == lower["octave"]
                and upper["type"] == "16th" and upper["duration"] == "1/4"
                and upper["voice"] == "1" and upper["onset"] == "0"
                and lower["type"] == "quarter" and lower["duration"] == "1"
                and lower["voice"] == "2" and lower["onset"] == "0"
                and lower["id"] == lower_id
                and lower["bbox"] == upper["bbox"]
                and lower["confidence"] == upper["confidence"]
            )
            pixel_ok = pixel is not None and pixel["pure_plain_downward_unflagged_shape"]
            check(f"{spec['system_id']} {lower_id} m{mi}: real printed plain down-stem and one upper beam prove the separate lower quarter", raw_ok and event_ok and pixel_ok, {"raw_index": raw_index, "raw_cls": row["cls"], "raw_conf": row["conf"], "raw_box": box, "upper_id": upper["id"], "lower_id": lower_id, "pixel": pixel, "covering_confident_raw_beams": [beam["xyxy"] for beam in beams]})
            pixel_rows.append({"system_id": spec["system_id"], "measure": mi, "raw_index": raw_index, "raw_cls": row["cls"], "raw_conf": row["conf"], "raw_box": box, "upper_id": upper["id"], "lower_id": lower_id, "pixel": pixel, "covering_confident_raw_beams": [{"conf": beam["conf"], "box": beam["xyxy"]} for beam in beams], "raw_ok": raw_ok, "event_ok": event_ok, "pixel_ok": pixel_ok})
        check(f"{spec['system_id']}: normalized PNG size matches LineResult coordinate normalization and is archived", (width, height) == ((2380, 332) if spec["system_id"] == "p002-s02" else (2380, 340)), [width, height])

    score = read(AFTER / "field-score-p003-s01-rhythm-voice.json")
    summary = score["summary"]
    check("frozen blind p003-s01 truth now scores 51/51 exact without missing or extras", summary["truth_note_events_total"] == 51 and summary["actual_note_events_total"] == 51 and summary["matched_expected_events"] == 51 and summary["missing_expected_events"] == 0 and summary["extra_actual_events"] == 0 and summary["matched_expected_events_by_voice"] == {"1": 47, "2": 4}, summary)
    check("all seven adjudicated p003-s01 fields are 51/51, scope remains partial", all(summary[f"{field}_exact"] == 51 for field in ("type", "duration", "dots", "onset", "voice", "grace", "tuplet")) and summary["all_adjudicated_fields_exact"] == 51 and summary["full_field_accuracy_claim"] is False and score["GA_G_B_claimed"] is False and score["acceptance_claimed"] is False, summary)
    check("score report is bound to the current real output and frozen truth", score["result_sha256"] == sha(new_files["p003/p003-s01.json"]) and score["truth_file_sha256"] == sha(HERE / "truth-p003-s01-rhythm-voice.json"))

    lock = read(ROOT / "tools/local-pitch-detector/lock.json")
    host = (ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt").read_text()
    check("lock and app constant are both the new worker composite source identity", lock["source_sha256"] == NEW and lock["source_sha256"] != OLD and f'sourceSha256 = "{NEW}"' in host and f'sourceSha256 = "{OLD}"' not in host)
    check("weights and params remain unchanged", lock["weights_sha256"] == WEIGHTS and lock["params_hash"] == PARAMS)
    check("archived lock copy equals the live lock", (AFTER / "lock-identity.json").read_bytes() == (ROOT / "tools/local-pitch-detector/lock.json").read_bytes())

    observed_runs = []
    bound_systems = []
    run_ok = True
    for page in ("p000", "p001", "p002", "p003", "p004", "p005", "p006", "d050"):
        stdout = (AFTER / "logs" / f"{page}.stdout").read_text()
        summary_obj = json.loads(stdout)
        exit_text = (AFTER / "logs" / f"{page}.exit").read_text().strip()
        stderr_empty = (AFTER / "logs" / f"{page}.stderr").stat().st_size == 0
        identity_ok = (
            summary_obj["source_sha256"] == NEW and summary_obj["weights_sha256"] == WEIGHTS
            and summary_obj["params_hash"] == PARAMS
            and summary_obj["systems_recognized"] == len(summary_obj["systems"])
        )
        observed_runs.append({"page": page, "exit": exit_text, "stderr_empty": stderr_empty, "systems": len(summary_obj["systems"]), "identity_ok": identity_ok})
        run_ok &= exit_text == "0" and stderr_empty and identity_ok
        for row in summary_obj["systems"]:
            path = AFTER / "results" / page / f"{row['system_id']}.json"
            if not path.is_file():
                path = AFTER / "results" / page / f"{row['system_id']}.json"
            doc = read(path)
            ok = (
                sha(path) == row["result_sha256"]
                and len(flatten(doc)) == row["events"]
                and len(doc["measures"]) == row["measures"]
                and len(doc["uncertainties"]) == row["uncertainties"]
            )
            run_ok &= ok
            bound_systems.append({"page": page, "system_id": row["system_id"], "result_sha256": row["result_sha256"], "bound": ok})
    check("all eight real local-detect runs exit 0 with empty stderr and new identity", run_ok and len(observed_runs) == 8 and all(item["exit"] == "0" and item["stderr_empty"] and item["identity_ok"] for item in observed_runs), observed_runs)
    check("all eight stdout summaries bind 29 real result files, event/measure/uncertainty counts", len(bound_systems) == 29 and all(item["bound"] for item in bound_systems), {"systems": len(bound_systems)})

    schema_path = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
    schema = read(schema_path)
    validator = jsonschema.Draft202012Validator(schema)
    invalid = []
    for rel, path in new_files.items():
        for error in validator.iter_errors(read(path)):
            invalid.append({"file": rel, "path": list(error.path), "message": error.message})
    saved_schema = read(AFTER / "schema-validation.json")
    check("all 29 real LineResults pass strict line-result/1.1 schema independently", len(new_files) == 29 and not invalid and saved_schema["valid"] == 29 and saved_schema["total"] == 29 and saved_schema["invalid"] == [], invalid)

    app = junit_counts(ROOT / "ios/app/build/test-results/jvmTest", "realP003S01SharedHeadUnflaggedDownStemAddsLowerVoiceQuarters")
    cli = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
    check("App JVM: 112 files, 910 tests, zero failures/errors/skips and new real p003 regression passed", app["files"] == 112 and app["tests"] == 910 and app["failures"] == app["errors"] == app["skipped"] == 0 and app["required_test_passed"] is True, app)
    check("CLI: 8 files, 29 tests, zero failures/errors/skips", cli["files"] == 8 and cli["tests"] == 29 and cli["failures"] == cli["errors"] == cli["skipped"] == 0, cli)
    py_log = (AFTER / "logs/python-unittest.log").read_text()
    py_score_log = (AFTER / "logs/scorer-unit-tests.log").read_text()
    check("Python real detector suites: 93 tests OK (includes two new shared-head tests)", "Ran 93 tests" in py_log and "\nOK" in py_log, "Ran 93 tests OK")
    check("Frozen truth scorer unit suite: 10 tests OK", "Ran 10 tests" in py_score_log and "\nOK" in py_score_log)
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text()
    cli_log = (AFTER / "logs/cli-fresh-rerun.log").read_text()
    check("Combined Gradle run executed fresh and succeeded for App JVM, CLI, installDist and iOS simulator compile", all(marker in gradle_log for marker in ("> Task :ios:app:jvmTest", "> Task :tools:recognition-cli:test", "> Task :tools:recognition-cli:installDist", "> Task :ios:app:compileKotlinIosSimulatorArm64", "BUILD SUCCESSFUL", "96 actionable tasks: 96 executed")))
    check("Standalone CLI fresh rerun succeeded with 16/16 tasks", "> Task :tools:recognition-cli:test" in cli_log and "BUILD SUCCESSFUL" in cli_log and "16 actionable tasks: 16 executed" in cli_log)

    passed = sum(1 for item in checks if item["pass"])
    report = {
        "scope": "D-053 slice 44: exact unflagged downward-stem voice-2 quarter projection on ten real shared noteheads across p002-s02, p003-s01 and p005-s01; frozen p003-s01 blind rhythm/voice score 51/51; D-053 remains running and is not accepted or a G-A/G-B claim",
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
        "changed_real_systems": deltas,
        "changed_real_system_count": len(changed),
        "unchanged_real_systems": sorted(set(new_files) - set(changed)),
        "global_event_count": {"before": old_total, "after": new_total, "delta": new_total - old_total},
        "pixel_rows": pixel_rows,
        "raw_evidence_sha256": {
            name: sha(AFTER / "raw-evidence" / name)
            for name in (
                "p002-s02.raw-adaptive.json", "p002-s02.normalized.png", "p002.manifest.json",
                "p003-s01.raw-adaptive.json", "p003-s01.normalized.png", "p003.manifest.json",
                "p005-s01.raw-adaptive.json", "p005-s01.normalized.png", "p005.manifest.json",
            )
        },
        "p003_s01_blind_score": summary,
        "real_runs": observed_runs,
        "bound_systems": bound_systems,
        "app_junit": app,
        "cli_junit": cli,
        "checks": checks,
    }
    output = AFTER / "audit-shared-notehead-lower-voice-slice.json"
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"passed": passed, "total": len(checks), "report": str(output)}, ensure_ascii=False))
    if passed != len(checks):
        for item in checks:
            if not item["pass"]:
                print("FAIL", item)
        raise SystemExit(1)


def _multiset_delta(left, right):
    left_copy = list(left)
    delta = []
    for item in right:
        if item in left_copy:
            left_copy.remove(item)
        else:
            delta.append(item)
    return delta


if __name__ == "__main__":
    main()
