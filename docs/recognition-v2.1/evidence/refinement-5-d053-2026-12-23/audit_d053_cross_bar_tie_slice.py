#!/usr/bin/env python3
"""Independent audit for D-053 slice 29: adjacent-measure same-pitch ties.

This script does not import the semantic producer.  It reads the archived
real raw detector rows, real normalized PNGs, previous/new LineResults,
validation logs and reports, then independently recomputes the geometry,
measure-clock constraints and before/after delta.  It is slice evidence,
not D-053 acceptance.
"""
from __future__ import annotations

import copy
import glob
import hashlib
import json
from collections import Counter
from fractions import Fraction
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET
import zlib

from jsonschema import Draft202012Validator


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice29"
PREVIOUS = HERE / "artifacts/after-slice28"
SCHEMA = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"
OLD = "1ba37dedea6660cf58f52b7d3185491d67597581c2e9429dba4a5875bd7388e7"
NEW = "64bea6e1310a870792a9fbf1f95e62ba85e3e44513abd731726b10919d54b09a"
TIE_WARNING = "tie_endpoints_projected_from_isolated_raw_curve_geometry"
TOL_X, TOL_Y = 12.0, 8.0
WIDTHS_HEIGHTS = {
    "p005-s02": (2380, 251),
    "p005-s03": (2380, 267),
    "p005-s04": (2380, 293),
}

# system -> (raw xyxy, confidence, endpoints in left-to-right order, start measure 1-based)
TARGETS = {
    "p005-s02": [
        (
            [553.5, 192.5, 1060.3, 207.5], 0.924,
            ("n009", "n015"), 2,
        ),
        (
            [1413.4, 191.7, 1920.5, 207.9], 0.94,
            ("n022", "n028"), 4,
        ),
    ],
    "p005-s03": [
        (
            [1026.2, 207.0, 1482.9, 224.7], 0.959,
            ("n017", "n023"), 3,
        ),
    ],
    "p005-s04": [
        (
            [574.6, 235.9, 1136.0, 249.5], 0.849,
            ("n008", "n016"), 2,
        ),
    ],
}
EXPECTED_PITCH = {
    ("n009", "n015"): ("A", 3),
    ("n022", "n028"): ("A", 3),
    ("n017", "n023"): ("A", 3),
    ("n008", "n016"): ("E", 3),
}


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def test_counts(pattern: str):
    files = glob.glob(pattern)
    values = {"files": len(files), "tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    for name in files:
        attrs = ET.parse(name).getroot().attrib
        for key in ("tests", "failures", "errors", "skipped"):
            values[key] += int(attrs.get(key, 0))
    return values


def test_case_present(pattern: str, name: str) -> bool:
    for filename in glob.glob(pattern):
        root = ET.parse(filename).getroot()
        for case in root.iter("testcase"):
            if case.attrib.get("name") == name:
                return not any(child.tag in ("failure", "error") for child in case)
    return False


def decode_gray8_png(path: Path):
    """Decode an archived non-interlaced 8-bit grayscale PNG with stdlib."""
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    pos = 8
    width = height = depth = color_type = interlace = None
    compressed = bytearray()
    while pos < len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        kind = data[pos + 4:pos + 8]
        payload = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if kind == b"IHDR":
            width, height, depth, color_type, _comp, _filter, interlace = struct.unpack(
                ">IIBBBBB", payload,
            )
        elif kind == b"IDAT":
            compressed.extend(payload)
    assert depth == 8 and color_type == 0 and interlace == 0
    packed = zlib.decompress(bytes(compressed))
    assert len(packed) == height * (width + 1)
    pixels = bytearray()
    previous = bytearray(width)
    cursor = 0
    for _ in range(height):
        filter_type = packed[cursor]
        cursor += 1
        row = bytearray(packed[cursor:cursor + width])
        cursor += width
        for x in range(width):
            left = row[x - 1] if x > 0 else 0
            above = previous[x]
            upper_left = previous[x - 1] if x > 0 else 0
            if filter_type == 1:
                row[x] = (row[x] + left) & 0xFF
            elif filter_type == 2:
                row[x] = (row[x] + above) & 0xFF
            elif filter_type == 3:
                row[x] = (row[x] + ((left + above) // 2)) & 0xFF
            elif filter_type == 4:
                p = left + above - upper_left
                pa, pb, pc = abs(p - left), abs(p - above), abs(p - upper_left)
                predictor = left if pa <= pb and pa <= pc else (above if pb <= pc else upper_left)
                row[x] = (row[x] + predictor) & 0xFF
            elif filter_type != 0:
                raise AssertionError(f"unsupported PNG filter {filter_type}")
        pixels.extend(row)
        previous = row
    assert len(pixels) == width * height
    return width, height, bytes(pixels)


def normalized_events(document):
    out = []
    for mi, measure in enumerate(document["measures"]):
        for event in measure["events"]:
            out.append((mi, event))
    return out


def vertical_hits(document, curve, width, height):
    cx0, cy0, cx1, cy1 = curve
    horizontal = []
    admitted = []
    for mi, event in normalized_events(document):
        box = event["bbox"]
        ex0, ey0 = box[0] * width, box[1] * height
        ex1, ey1 = box[2] * width, box[3] * height
        if ex0 < cx1 + TOL_X and ex1 > cx0 - TOL_X:
            item = {
                "measure_index": mi, "measure_number": mi + 1,
                "id": event["id"], "x0": ex0, "x1": ex1,
                "xmid": (ex0 + ex1) * 0.5,
                "ey0": ey0, "ey1": ey1,
            }
            horizontal.append(item)
            if ey1 >= cy0 - TOL_Y and ey0 <= cy1 + TOL_Y:
                admitted.append(item)
    admitted.sort(key=lambda item: (item["xmid"], item["measure_index"], item["id"]))
    return horizontal, admitted


def complete_measure_end(measure):
    ends = []
    for event in measure["events"]:
        if event.get("grace"):
            continue
        onset = event.get("onset")
        duration = event.get("duration")
        if not isinstance(onset, str) or not isinstance(duration, str):
            return None
        try:
            value = Fraction(onset), Fraction(duration)
        except (ValueError, ZeroDivisionError):
            return None
        if value[0] < 0 or value[1] <= 0:
            return None
        ends.append(value[0] + value[1])
    return max(ends) if ends else None


def uncertainty_without_id(item):
    return json.dumps(
        {key: value for key, value in item.items() if key != "id"},
        ensure_ascii=False, sort_keys=True,
    )


def main():
    lock = load(LOCK)
    old_identity = load(PREVIOUS / "logs/worker-identity.json")
    new_identity = load(AFTER / "logs/worker-identity.json")
    local_host = LOCAL_HOST.read_text(encoding="utf-8")
    result_files = sorted((AFTER / "results").rglob("*.json"))
    before_files = sorted((AFTER / "before").rglob("*.json"))

    def key_for(path: Path) -> str:
        group = path.parent.name
        if group == "p002-s01":
            group = "p002"
        return f"{group}/{path.name}"

    after_by_key = {key_for(path): path for path in result_files}
    before_by_key = {key_for(path): path for path in before_files}
    validator = Draft202012Validator(load(SCHEMA))
    schema_errors = {}
    for path in result_files:
        errors = list(validator.iter_errors(load(path)))
        if errors:
            schema_errors[str(path.relative_to(AFTER))] = [error.message for error in errors]

    changed = sorted(
        key for key in before_by_key
        if before_by_key[key].read_bytes() != after_by_key[key].read_bytes()
    )
    unchanged = sorted(set(before_by_key) - set(changed))

    expected_deltas = {}
    expected_removed_uncertainties = {}
    expected_warning_measures = {}
    all_pair_details = []
    raw_evidence_report = {}
    geometry_report = {}
    all_geometry_ok = True
    raw_ok = True
    pixels_ok = True
    manifest = load(AFTER / "raw-evidence/p005.manifest.json")
    manifest_by_id = {system["system_id"]: system for system in manifest["systems"]}

    for system_id, targets in TARGETS.items():
        group = "p005"
        before = load(before_by_key[f"{group}/{system_id}.json"])
        after = load(after_by_key[f"{group}/{system_id}.json"])
        before_events = {
            event["id"]: event
            for _, event in normalized_events(before)
        }
        after_events = {
            event["id"]: event
            for _, event in normalized_events(after)
        }
        if (
            [event["id"] for _, event in normalized_events(before)]
            != [event["id"] for _, event in normalized_events(after)]
            or len(after["measures"]) != len(before["measures"])
            or [len(m["events"]) for m in after["measures"]]
            != [len(m["events"]) for m in before["measures"]]
        ):
            all_geometry_ok = False
        expected_deltas[system_id] = {}
        expected_removed_uncertainties[system_id] = []
        expected_warning_measures[system_id] = set()
        raw_rows = load(AFTER / f"raw-evidence/{system_id}.raw-adaptive.json")
        curves = [row for row in raw_rows if row.get("cls") == "curve"]
        raw_curves = {tuple(row["xyxy"]): row for row in curves}
        for curve, conf, pair, start_measure in targets:
            row = raw_curves.get(tuple(curve))
            if row is None or row.get("conf") != conf:
                raw_ok = False
            before_uncertainties = [
                item for item in before["uncertainties"]
                if "raw curve spans more than one measure" in item.get("reason", "")
            ]
            if len(before_uncertainties) < len(targets):
                raw_ok = False
            expected_removed_uncertainties[system_id].append(
                "raw curve spans more than one measure; the raw curve is not asserted as a slur or tie"
            )
            expected_deltas[system_id][pair[0]] = {
                "tie": [None, {"start": True, "stop": False}],
            }
            expected_deltas[system_id][pair[1]] = {
                "tie": [None, {"start": False, "stop": True}],
            }
            expected_warning_measures[system_id].update(
                {start_measure - 1, start_measure}
            )
            width, height = WIDTHS_HEIGHTS[system_id]
            horizontal, admitted = vertical_hits(after, curve, width, height)
            ids = [item["id"] for item in admitted]
            first, second = after_events[pair[0]], after_events[pair[1]]
            first_mi = admitted[0]["measure_index"] if len(admitted) == 2 else -1
            second_mi = admitted[1]["measure_index"] if len(admitted) == 2 else -2
            pitch = EXPECTED_PITCH[pair]
            if (
                ids != list(pair)
                or len(admitted) != 2
                or not (0 <= first_mi < second_mi < len(after["measures"]))
                or second_mi != first_mi + 1
                or first_mi + 1 != start_measure
                or first.get("step") != pitch[0]
                or second.get("step") != pitch[0]
                or first.get("octave") != pitch[1]
                or second.get("octave") != pitch[1]
                or first.get("alter") != 0 or second.get("alter") != 0
                or first.get("type") != "half" or second.get("type") != "half"
                or first.get("duration") != "2" or second.get("duration") != "2"
                or first.get("onset") != "0" or second.get("onset") != "0"
                or first.get("voice") != "2" or second.get("voice") != "2"
                or first.get("tie") != {"start": True, "stop": False}
                or second.get("tie") != {"start": False, "stop": True}
                or first.get("slur") is not None or second.get("slur") is not None
            ):
                all_geometry_ok = False
            first_end = complete_measure_end(after["measures"][first_mi]) if first_mi >= 0 else None
            if (
                first_end is None
                or Fraction(first["onset"]) + Fraction(first["duration"]) != first_end
                or Fraction(second["onset"]) != 0
            ):
                all_geometry_ok = False
            geometry_report[system_id] = geometry_report.get(system_id, [])
            geometry_report[system_id].append({
                "curve_xyxy": curve,
                "confidence": conf,
                "horizontal_candidate_count": len(horizontal),
                "vertical_admitted_ids": ids,
                "start_measure": first_mi + 1,
                "stop_measure": second_mi + 1,
                "start_pitch": f"{first['step']}{first['octave']}",
                "stop_pitch": f"{second['step']}{second['octave']}",
                "start_onset_duration": [first["onset"], first["duration"]],
                "start_completed_measure_end": str(first_end),
                "stop_onset": second["onset"],
                "same_voice": first["voice"],
                "raw_curve_count_in_system": len(curves),
            })
            all_pair_details.append({
                "system_id": system_id, "start": pair[0], "stop": pair[1],
                "step": pitch[0], "octave": pitch[1],
                "start_measure": first_mi + 1, "stop_measure": second_mi + 1,
            })

        # Only the intended tie fields may differ inside the changed system.
        for eid in before_events:
            if before_events[eid] != after_events[eid]:
                actual = {
                    key: [before_events[eid].get(key), after_events[eid].get(key)]
                    for key in sorted(set(before_events[eid]) | set(after_events[eid]))
                    if before_events[eid].get(key) != after_events[eid].get(key)
                }
                if expected_deltas[system_id].get(eid) != actual:
                    all_geometry_ok = False

        # Uncertainty IDs are sequential diagnostics; compare content without id.
        before_unc = Counter(uncertainty_without_id(item) for item in before["uncertainties"])
        after_unc = Counter(uncertainty_without_id(item) for item in after["uncertainties"])
        removed_expected = Counter()
        for item in before["uncertainties"]:
            if item.get("reason") in expected_removed_uncertainties[system_id]:
                removed_expected[uncertainty_without_id(item)] += 1
        if after_unc != before_unc - removed_expected:
            all_geometry_ok = False

        # New warnings are confined to both measures touched by each tie.
        for mi, (bm, am) in enumerate(zip(before["measures"], after["measures"])):
            added = [w for w in am["warnings"] if w not in bm["warnings"]]
            removed = [w for w in bm["warnings"] if w not in am["warnings"]]
            if removed:
                all_geometry_ok = False
            if mi in expected_warning_measures[system_id]:
                if added != [TIE_WARNING]:
                    all_geometry_ok = False
            elif added:
                all_geometry_ok = False

        icon_path = AFTER / f"raw-evidence/{system_id}.normalized.png"
        width, height, pixels = decode_gray8_png(icon_path)
        if (width, height) != WIDTHS_HEIGHTS[system_id]:
            pixels_ok = False
        dark_counts = []
        for curve, _conf, _pair, _start in targets:
            x0, y0, x1, y1 = curve
            count = 0
            for y in range(int(y0), int(y1) + 1):
                for x in range(int(x0), int(x1) + 1):
                    if pixels[y * width + x] < 180:
                        count += 1
            dark_counts.append(count)
            if count < 100:
                pixels_ok = False
        if after["crop_sha256"] != manifest_by_id[system_id]["crop_sha256"]:
            pixels_ok = False
        raw_evidence_report[system_id] = {
            "raw_file": sha(AFTER / f"raw-evidence/{system_id}.raw-adaptive.json"),
            "normalized_png": sha(icon_path),
            "width": width,
            "height": height,
            "raw_curve_count": len(curves),
            "dark_pixels_lt180_in_target_boxes": dark_counts,
        }

    # No warnings may be added in the 22 unchanged systems; bytes already prove this.
    stdout_files = sorted((AFTER / "logs").glob("*.stdout"))
    stdout_records = [load(path) for path in stdout_files]
    stderr_empty = all(
        (AFTER / "logs" / (path.stem + ".stderr")).stat().st_size == 0
        for path in stdout_files
    )
    exit_lines = (AFTER / "logs/run-exit-codes.txt").read_text(encoding="utf-8").splitlines()
    exit_zero = len(exit_lines) == 7 and all(line.endswith("exit=0") for line in exit_lines)
    stdout_hashes_ok = True
    for path, record in zip(stdout_files, stdout_records):
        for item in record.get("systems", []):
            result = AFTER / "results" / path.stem / f"{item['system_id']}.json"
            if not result.is_file() or sha(result) != item.get("result_sha256"):
                stdout_hashes_ok = False
    identity_bound = (
        len(stdout_files) == 7 and len(stdout_records) == 7
        and all(record["source_sha256"] == NEW for record in stdout_records)
        and all(record["weights_sha256"] == new_identity["weights_sha256"] for record in stdout_records)
        and all(record["params_hash"] == new_identity["params_hash"] for record in stdout_records)
        and sum(record["systems_recognized"] for record in stdout_records) == 25
    )

    jvm = test_counts(str(REPO / "ios/app/build/test-results/jvmTest/TEST-*.xml"))
    cli = test_counts(str(REPO / "tools/recognition-cli/build/test-results/test/TEST-*.xml"))
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
    python_runs = [int(value) for value in re.findall(r"^Ran (\d+) tests", python_log, re.MULTILINE)]
    new_source_hashes = {
        str(path.relative_to(REPO)): sha(path)
        for path in (
            REPO / "tools/local-pitch-detector/semantic_producer.py",
            REPO / "tools/local-pitch-detector/test_semantic_producer.py",
            LOCK,
            LOCAL_HOST,
            REPO / "ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt",
        )
    }
    jvm_case = "realCrossBarlineTiesEnterProofreadingScoreAsAdjacentMeasurePairs[jvm]"
    target_systems = set(TARGETS)
    changed_systems = {key.split("/")[-1].removesuffix(".json") for key in changed}
    checks = {
        "source_identity_advanced_and_weights_params_unchanged": (
            old_identity["source_sha256"] == OLD
            and new_identity["source_sha256"] == NEW
            and lock["source_sha256"] == NEW and NEW in local_host
            and old_identity["weights_sha256"] == new_identity["weights_sha256"] == lock["weights_sha256"]
            and old_identity["params_hash"] == new_identity["params_hash"] == lock["params_hash"]
        ),
        "seven_real_runs_exit_zero_stderr_empty_and_bound_to_new_identity": (
            exit_zero and stderr_empty and identity_bound and stdout_hashes_ok
        ),
        "all_25_real_outputs_strict_schema_valid": len(result_files) == 25 and not schema_errors,
        "exactly_three_p005_systems_changed_22_byte_identical": (
            len(before_by_key) == len(after_by_key) == 25
            and changed_systems == target_systems
            and len(unchanged) == 22
        ),
        "only_four_adjacent_measure_same_pitch_tie_pairs_added": (
            len(all_pair_details) == 4
            and all(
                item["start_measure"] + 1 == item["stop_measure"]
                and item["step"] in ("A", "E") and item["octave"] == 3
                for item in all_pair_details
            )
            and all(
                load(after_by_key[f"p005/{sid}.json"])["uncertainties"]
                != load(before_by_key[f"p005/{sid}.json"])["uncertainties"]
                for sid in target_systems
            )
        ),
        "changed_systems_cover_exactly_expected_event_ids_and_only_tie_fields": (
            all_geometry_ok
            and sorted(expected_deltas["p005-s02"]) == ["n009", "n015", "n022", "n028"]
            and sorted(expected_deltas["p005-s03"]) == ["n017", "n023"]
            and sorted(expected_deltas["p005-s04"]) == ["n008", "n016"]
            and all(
                all(list(fields) == ["tie"] for fields in expected_deltas[sid].values())
                for sid in target_systems
            )
        ),
        "every_new_tie_has_start_and_stop_adjacent_measures_with_full_clock": all_geometry_ok,
        "only_cross_measure_curve_uncertainties_removed_and_warning_on_both_measures": all_geometry_ok,
        "raw_adaptives_have_expected_four_curves_and_confidence": raw_ok,
        "normalized_images_manifest_and_dark_ink_bind_real_crops": pixels_ok,
        "python_76_tests_ok": sum(python_runs) == 76 and "\nOK" in python_log and len(python_runs) == 5,
        "app_jvm_895_zero_failures": jvm == {
            "files": 112, "tests": 895, "failures": 0, "errors": 0, "skipped": 0,
        },
        "new_real_cross_barline_tie_app_regression_present": test_case_present(
            str(REPO / "ios/app/build/test-results/jvmTest/TEST-*.xml"), jvm_case,
        ),
        "cli_29_zero_failures": cli == {
            "files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0,
        },
        "ios_simulator_compile_listed_and_build_successful": (
            "compileKotlinIosSimulatorArm64" in gradle_log and "BUILD SUCCESSFUL" in gradle_log
        ),
    }
    report = {
        "scope": (
            "D-053 in-progress slice 29: project four same-pitch half-note ties across "
            "adjacent barlines in real p005-s02/s03/s04 from their isolated raw curves "
            "when the first note reaches its completed measure end and the second starts "
            "at the next measure's onset zero; preserve every other real output. "
            "Slice evidence only, not D-053 acceptance or G-A/G-B."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "source_identity_old": OLD,
        "source_identity_new": NEW,
        "weights_sha256": new_identity["weights_sha256"],
        "params_hash": new_identity["params_hash"],
        "changed_source_files": new_source_hashes,
        "raw_evidence": raw_evidence_report,
        "geometry": geometry_report,
        "new_tie_pairs": all_pair_details,
        "changed_systems": changed,
        "unchanged_before_count": len(unchanged),
        "event_deltas": expected_deltas,
        "expected_warning_measures_1_based": {
            sid: sorted(index + 1 for index in values)
            for sid, values in expected_warning_measures.items()
        },
        "removed_uncertainty_reasons": {
            sid: sorted(removed)
            for sid, removed in expected_removed_uncertainties.items()
        },
        "schema_valid": len(result_files) - len(schema_errors),
        "schema_total": len(result_files),
        "schema_errors": schema_errors,
        "python_unittest": {"files": len(python_runs), "tests": sum(python_runs), "status": "OK"},
        "app_jvmTest": jvm,
        "recognition_cli_test": cli,
        "stdout_identity_bindings": [
            {
                "file": path.name,
                "source_sha256": doc["source_sha256"],
                "systems_recognized": doc["systems_recognized"],
            }
            for path, doc in zip(stdout_files, stdout_records)
        ],
        "acceptance_claimed": False,
    }
    output = AFTER / "audit-cross-bar-tie-slice.json"
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    summary = {
        "expectations_pass": report["expectations_pass"],
        "expectation_count": report["expectation_count"],
        "failed": [key for key, value in checks.items() if not value],
        "schema_valid": report["schema_valid"],
        "schema_total": report["schema_total"],
    }
    print(json.dumps(summary, ensure_ascii=False))
    if not all(checks.values()) or schema_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
