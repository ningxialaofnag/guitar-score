#!/usr/bin/env python3
"""Independent audit for D-053 slice 28: chord-member tie projection.

This script does not import the semantic producer.  It independently reads the
archived real raw rows, normalized image, previous/new real LineResults and
test reports, then recomputes the two chord columns, curve gaps and the exact
delta.  It is a slice audit, not D-053 acceptance.
"""
from __future__ import annotations

import glob
import hashlib
import json
from fractions import Fraction
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET
import zlib

from jsonschema import Draft202012Validator


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice28"
PREVIOUS = HERE / "artifacts/after-slice22"
SCHEMA = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"
OLD = "b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed"
NEW = "1ba37dedea6660cf58f52b7d3185491d67597581c2e9429dba4a5875bd7388e7"
WIDTH, HEIGHT = 2380, 253
TOL_X, TOL_Y = 12.0, 8.0
LINKS = (("A", "n052", "n054"), ("E", "n053", "n055"))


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


def curve_geometry(events, curves):
    """Return hit sets and immediate-above gaps for the two raw curves."""
    flat = []
    for event in events:
        box = event["bbox"]
        x0, x1 = box[0] * WIDTH, box[2] * WIDTH
        top = box[1] * HEIGHT
        flat.append({"id": event["id"], "x0": x0, "x1": x1, "top": top, "event": event})
    out = {}
    for label, curve in curves.items():
        x0, y0, x1, y1 = curve
        horizontal = [
            item for item in flat
            if item["x0"] < x1 + TOL_X and item["x1"] > x0 - TOL_X
        ]
        admitted = []
        for item in horizontal:
            box = item["event"]["bbox"]
            event_top, event_bottom = box[1] * HEIGHT, box[3] * HEIGHT
            if event_bottom >= y0 - TOL_Y and event_top <= y1 + TOL_Y:
                candidate = dict(item)
                candidate["gap"] = event_top - y1
                admitted.append(candidate)
        admitted.sort(key=lambda item: (item["x0"] + item["x1"]) * 0.5)
        out[label] = {"horizontal": horizontal, "admitted": admitted}
    return out


def x_overlap(a, b):
    return a["x0"] < b["x1"] and b["x0"] < a["x1"]


def two_columns(admitted):
    columns = []
    for item in sorted(admitted, key=lambda item: (item["x0"] + item["x1"]) * 0.5):
        overlapping = [i for i, column in enumerate(columns) if any(x_overlap(item, member) for member in column)]
        if len(overlapping) > 1:
            return None
        if overlapping:
            columns[overlapping[0]].append(item)
        else:
            columns.append([item])
    return columns


def main():
    lock = load(LOCK)
    old_identity = load(PREVIOUS / "logs/worker-identity.json")
    new_identity = load(AFTER / "logs/worker-identity.json")
    local_host = LOCAL_HOST.read_text(encoding="utf-8")
    result_files = sorted((AFTER / "results").rglob("*.json"))
    before_files = sorted((AFTER / "before").glob("*.json"))
    after_by_id = {
        ("d050-p002-s01" if path.parent.name == "d050" else path.stem): path
        for path in result_files
    }
    before_by_id = {path.stem: path for path in before_files}
    validator = Draft202012Validator(load(SCHEMA))
    schema_errors = {}
    for path in result_files:
        errors = list(validator.iter_errors(load(path)))
        if errors:
            schema_errors[str(path.relative_to(AFTER))] = [error.message for error in errors]

    changed = [
        name for name in before_by_id
        if before_by_id[name].read_bytes() != after_by_id[name].read_bytes()
    ]
    changed.sort()
    unchanged = sorted(set(before_by_id) - set(changed))
    after_p004 = load(after_by_id["p004-s03"])
    before_p004 = load(before_by_id["p004-s03"])
    be = {event["id"]: event for measure in before_p004["measures"] for event in measure["events"]}
    ae = {event["id"]: event for measure in after_p004["measures"] for event in measure["events"]}
    event_delta = {}
    for eid in be:
        if be[eid] != ae[eid]:
            event_delta[eid] = {
                key: [be[eid].get(key), ae[eid].get(key)]
                for key in sorted(set(be[eid]) | set(ae[eid]))
                if be[eid].get(key) != ae[eid].get(key)
            }
    expected_delta = {
        "n053": {"tie": [None, {"start": True, "stop": False}]},
        "n055": {"tie": [None, {"start": False, "stop": True}]},
    }
    before_uncertainties = {u["id"]: u for u in before_p004["uncertainties"]}
    after_uncertainties = {u["id"]: u for u in after_p004["uncertainties"]}
    removed_curve = before_uncertainties.get("sem-curve-unresolved-001")
    only_curve_uncertainty_removed = (
        set(before_uncertainties) - set(after_uncertainties) == {"sem-curve-unresolved-001"}
        and set(after_uncertainties) <= set(before_uncertainties)
        and all(before_uncertainties[key] == after_uncertainties[key] for key in after_uncertainties)
        and removed_curve is not None
        and removed_curve.get("measure") == 2
        and "admits 4 vertically proximate events" in removed_curve.get("reason", "")
    )
    stripped = json.loads(json.dumps(after_p004))
    for measure in stripped["measures"]:
        for event in measure["events"]:
            if event["id"] in ("n053", "n055"):
                event["tie"] = None
    stripped["uncertainties"] = before_p004["uncertainties"]
    only_allowed_delta = stripped == before_p004

    raw_path = AFTER / "raw-evidence/p004-s03.raw-adaptive.json"
    raw_rows = load(raw_path)
    raw_curves = [row for row in raw_rows if row.get("cls") == "curve"]
    target_raw = {
        "upper": next(row for row in raw_curves if row["xyxy"] == [2096.8, 53.0, 2125.4, 62.0]),
        "lower": next(row for row in raw_curves if row["xyxy"] == [2096.6, 75.0, 2126.1, 85.2]),
    }
    raw_curves_by_label = {label: row["xyxy"] for label, row in target_raw.items()}
    geometry = curve_geometry(list(ae.values()), raw_curves_by_label)
    upper = geometry["upper"]
    lower = geometry["lower"]
    upper_cols = two_columns(upper["admitted"])
    lower_cols = two_columns(lower["admitted"])
    def immediate_items(columns):
        if columns is None:
            return []
        selected = []
        for column in columns:
            immediate = [item for item in column if 0.0 <= item["gap"] <= TOL_Y]
            if len(immediate) != 1:
                return []
            selected.append(immediate[0])
        return selected

    upper_selected = immediate_items(upper_cols)
    lower_selected = immediate_items(lower_cols)
    upper_immediate_ok = (
        upper_cols is not None and len(upper_cols) == 2
        and all(len(column) == 1 for column in upper_cols)
        and [item["id"] for item in upper_selected] == ["n052", "n054"]
    )
    lower_immediate_ok = (
        lower_cols is not None and len(lower_cols) == 2
        and all(len(column) == 2 for column in lower_cols)
        and [item["id"] for item in lower_selected] == ["n053", "n055"]
        and all(
            sum(1 for item in column if 0.0 <= item["gap"] <= TOL_Y) == 1
            for column in lower_cols
        )
    )
    normalized_path = AFTER / "raw-evidence/p004-s03.normalized.png"
    pw, ph, pixels = decode_gray8_png(normalized_path)
    dark_counts = {}
    for label, curve in raw_curves_by_label.items():
        x0, y0, x1, y1 = curve
        count = 0
        for y in range(int(y0), int(y1) + 1):
            for x in range(int(x0), int(x1) + 1):
                if pixels[y * pw + x] < 180:
                    count += 1
        dark_counts[label] = count
    endpoints_ok = True
    for pitch, start_id, stop_id in LINKS:
        first, second = ae[start_id], ae[stop_id]
        if (
            first.get("step") != pitch or second.get("step") != pitch
            or first.get("alter") != 0 or second.get("alter") != 0
            or first.get("octave") != 5 or second.get("octave") != 5
            or first.get("voice") != "1" or second.get("voice") != "1"
            or first.get("type") != "32nd" or second.get("type") != "quarter"
            or first.get("duration") != "1/8" or second.get("duration") != "1"
            or Fraction(first["onset"]) + Fraction(first["duration"]) != Fraction(second["onset"])
            or first["tie"] != {"start": True, "stop": False}
            or second["tie"] != {"start": False, "stop": True}
            or first.get("slur") is not None or second.get("slur") is not None
        ):
            endpoints_ok = False
    p004_manifest = load(AFTER / "raw-evidence/p004.manifest.json")
    manifest_system = next(s for s in p004_manifest["systems"] if s["system_id"] == "p004-s03")
    stdout_files = sorted((AFTER / "logs").glob("*.stdout"))
    stdout_records = [load(path) for path in stdout_files]
    stderr_empty = all((AFTER / "logs" / (path.stem + ".stderr")).stat().st_size == 0 for path in stdout_files)
    exit_lines = (AFTER / "logs/run-exit-codes.txt").read_text(encoding="utf-8").splitlines()
    exit_zero = len(exit_lines) == 7 and all(line.endswith("exit=0") for line in exit_lines)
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
    jvm_case = "realChordMemberTiesEnterProofreadingScoreAsTwoDistinctPairs[jvm]"
    checks = {
        "source_identity_advanced_and_weights_params_unchanged": (
            old_identity["source_sha256"] == OLD
            and new_identity["source_sha256"] == NEW
            and lock["source_sha256"] == NEW and NEW in local_host
            and old_identity["weights_sha256"] == new_identity["weights_sha256"] == lock["weights_sha256"]
            and old_identity["params_hash"] == new_identity["params_hash"] == lock["params_hash"]
        ),
        "seven_real_runs_exit_zero_stderr_empty_and_bound_to_new_identity": (
            len(stdout_files) == 7 and len(stdout_records) == 7
            and all(record["source_sha256"] == NEW for record in stdout_records)
            and sum(record["systems_recognized"] for record in stdout_records) == 25
            and stderr_empty and exit_zero
        ),
        "all_25_real_outputs_strict_schema_valid": len(result_files) == 25 and not schema_errors,
        "exactly_one_of_25_real_systems_changed_p004_s03": (
            changed == ["p004-s03"] and len(unchanged) == 24
            and len(before_by_id) == len(after_by_id) == 25
        ),
        "changed_pair_is_only_n053_and_n055_tie": (
            event_delta == expected_delta and list(be) == list(ae)
            and len(be) == 55 and len(after_p004["measures"]) == 2
            and only_allowed_delta
        ),
        "only_removed_uncertainty_is_the_four_event_curve": only_curve_uncertainty_removed,
        "raw_has_three_curves_and_two_high_confidence_target_curves": (
            len(raw_curves) == 3
            and target_raw["upper"]["conf"] == 0.994
            and target_raw["lower"]["conf"] == 0.997
            and raw_curves_by_label["upper"][3] < raw_curves_by_label["lower"][1]
        ),
        "upper_curve_strict_band_selects_exactly_n052_n054": (
            [item["id"] for item in upper["admitted"]] == ["n052", "n054"]
            and upper_immediate_ok
            and abs(upper_selected[0]["gap"] - (65.6 - 62.0)) < 0.11
            and abs(upper_selected[1]["gap"] - (65.9 - 62.0)) < 0.11
        ),
        "lower_curve_old_band_admits_four_events_in_two_chord_columns": (
            len(lower["admitted"]) == 4
            and {item["id"] for item in lower["admitted"]} == {"n052", "n053", "n054", "n055"}
            and lower_cols is not None and [len(c) for c in lower_cols] == [2, 2]
        ),
        "lower_curve_immediate_above_gap_selects_only_n053_n055": (
            lower_immediate_ok
            and abs(lower_selected[0]["gap"] - (88.3 - 85.2)) < 0.11
            and abs(lower_selected[1]["gap"] - (88.2 - 85.2)) < 0.11
            and all(
                item["gap"] < 0.0 for column in lower_cols for item in column
                if item["id"] not in ("n053", "n055")
            )
        ),
        "both_selected_pairs_are_matching_A5_and_E5_contiguous_quarter_in_voice1": endpoints_ok,
        "normalized_gray8_pixels_and_manifest_bind_real_crop": (
            (pw, ph) == (WIDTH, HEIGHT)
            and dark_counts["upper"] >= 100 and dark_counts["lower"] >= 100
            and after_p004["crop_sha256"] == manifest_system["crop_sha256"]
        ),
        "python_75_tests_ok": sum(python_runs) == 75 and "\nOK" in python_log and len(python_runs) == 5,
        "app_jvm_894_zero_failures": jvm == {
            "files": 112, "tests": 894, "failures": 0, "errors": 0, "skipped": 0,
        },
        "new_real_chord_tie_app_regression_present": test_case_present(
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
            "D-053 in-progress slice 28: in the real p004-s03 chord columns, narrow the "
            "four-event vertical band of the lower raw curve to its unique immediately-below "
            "same-pitch member pair and project E5 tie n053->n055; preserve every other real "
            "output byte-for-byte. Slice evidence only, not D-053 acceptance."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "source_identity_old": OLD,
        "source_identity_new": NEW,
        "weights_sha256": new_identity["weights_sha256"],
        "params_hash": new_identity["params_hash"],
        "changed_source_files": new_source_hashes,
        "raw_evidence": {
            "file": sha(raw_path),
            "normalized_png": sha(normalized_path),
            "width": pw,
            "height": ph,
            "raw_curve_rows_total": len(raw_curves),
            "upper_curve_xyxy": raw_curves_by_label["upper"],
            "upper_curve_conf": target_raw["upper"]["conf"],
            "lower_curve_xyxy": raw_curves_by_label["lower"],
            "lower_curve_conf": target_raw["lower"]["conf"],
            "dark_pixels_lt180_in_upper_box": dark_counts["upper"],
            "dark_pixels_lt180_in_lower_box": dark_counts["lower"],
        },
        "geometry": {
            "upper_admitted": [
                {"id": item["id"], "gap_event_top_minus_curve_bottom_px": round(item["gap"], 3)}
                for item in upper["admitted"]
            ],
            "lower_admitted": [
                {"id": item["id"], "gap_event_top_minus_curve_bottom_px": round(item["gap"], 3)}
                for item in lower["admitted"]
            ],
            "lower_columns": [
                [member["id"] for member in column] for column in (lower_cols or [])
            ],
            "selected_pairs": [["n052", "n054"], ["n053", "n055"]],
        },
        "event_delta": event_delta,
        "uncertainty_removed": removed_curve,
        "unchanged_before_count": len(unchanged),
        "changed_systems": changed,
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
    output = AFTER / "audit-chord-tie-slice.json"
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
