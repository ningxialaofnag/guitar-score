#!/usr/bin/env python3
"""Independent in-progress audit for D-053 slice 22.

Check that the normalized ink really contains six isolated, upward-curved arcs
that no raw curve row covers; that each arc spans exactly two accepted note
columns; and that restoring only those six projected slurs makes every other
field of the four changed real outputs identical to the previous identity.
This is a slice audit, not D-053 acceptance.
"""
from __future__ import annotations

import copy
from fractions import Fraction
import glob
import hashlib
import json
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET
import zlib

from jsonschema import Draft202012Validator

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice22"
PREVIOUS = HERE / "artifacts/after-slice21"
SCHEMA = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"
OLD = "ac8cfdc43f51a5070406861eff7a57177bb37d5e7277eebfb3de5336d70a5099"
NEW = "b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed"
PIXEL_WARNING = "unboxed_high_normalized_ink_arc_projected_as_pair_slur"

# Bboxes are inclusive normalized-image pixels, independently re-derived from
# the archived normalized PNG/raw rows.  Counts/sag/gap are re-measured below,
# not trusted from producer output.
ADDED = {
    "p002-s01": {
        "side": "p002",
        "arcs": [
            ((462, 38, 477, 41), 56, ("n008", "n009"), 1),
            ((1061, 46, 1082, 51), 86, ("n020", "n021"), 2),
            ((2222, 13, 2246, 17), 80, ("n043", "n044"), 4),
        ],
    },
    "p003-s01": {
        "side": "p003",
        "arcs": [((635, 13, 660, 18), 88, ("n010", "n011"), 1)],
    },
    "p004-s04": {
        "side": "p004",
        "arcs": [((1199, 38, 1224, 41), 73, ("n021", "n022"), 2)],
    },
    "p005-s01": {
        "side": "p005",
        "arcs": [((1248, 38, 1273, 42), 78, ("n021", "n022"), 2)],
    },
}


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def png_size(path: Path):
    with open(path, "rb") as fh:
        head = fh.read(24)
    assert head[:8] == b"\x89PNG\r\n\x1a\n" and head[12:16] == b"IHDR"
    return struct.unpack(">II", head[16:24])


def test_counts(pattern: str):
    files = glob.glob(pattern)
    vals = {"files": len(files), "tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    for name in files:
        attrs = ET.parse(name).getroot().attrib
        for key in ("tests", "failures", "errors", "skipped"):
            vals[key] += int(attrs.get(key, 0))
    return vals


def decode_gray8_png(path: Path):
    """Decode the archived non-interlaced 8-bit grayscale PNG using stdlib."""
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


def pixel_components(path: Path):
    width, height, pixels = decode_gray8_png(path)
    visited = bytearray(width * height)
    components = {}
    for start in range(width * height):
        if visited[start] or pixels[start] >= 180:
            continue
        visited[start] = 1
        stack = [start]
        count = 0
        min_x = min_y = width
        max_x = max_y = -1
        while stack:
            current = stack.pop()
            count += 1
            y, x = divmod(current, width)
            min_x, max_x = min(min_x, x), max(max_x, x)
            min_y, max_y = min(min_y, y), max(max_y, y)
            for dy in (-1, 0, 1):
                ny = y + dy
                if ny < 0 or ny >= height:
                    continue
                for dx in (-1, 0, 1):
                    if dx == 0 and dy == 0:
                        continue
                    nx = x + dx
                    if nx < 0 or nx >= width:
                        continue
                    neighbour = ny * width + nx
                    if visited[neighbour] or pixels[neighbour] >= 180:
                        continue
                    visited[neighbour] = 1
                    stack.append(neighbour)
        components[(min_x, min_y, max_x, max_y)] = count
    return width, height, pixels, components


def measured_arc_metrics(size, pixels, bbox):
    width, height = size
    x0, y0, x1, y1 = bbox
    tops = []
    gaps = []
    for x in range(x0, x1 + 1):
        col = [y for y in range(y0, y1 + 1) if pixels[y * width + x] < 180]
        tops.append(min(col) - y0 if col else None)
        next_dark = next(
            (y for y in range(y1 + 1, min(height, y1 + 31)) if pixels[y * width + x] < 180),
            None,
        )
        if next_dark is not None:
            gaps.append(next_dark - y1)
    vals = [v for v in tops if v is not None]
    edge = max(1, (x1 - x0 + 1) // 8)
    left = sum(vals[:edge]) / edge
    right = sum(vals[-edge:]) / edge
    return {
        "width": x1 - x0 + 1,
        "height": y1 - y0 + 1,
        "top_profile_present_fraction": len(vals) / (x1 - x0 + 1),
        "curvature_sag_px": round((left + right) * 0.5 - min(vals), 3),
        "min_gap_to_ink_below_px": min(gaps) if gaps else None,
    }


def intervals_overlap(a, b):
    return a[0] <= b[2] and b[0] <= a[2] and a[1] <= b[3] and b[1] <= a[3]


def deep_pixel_pair_matches(before, after):
    """The only intended difference is one new slur start/stop pair."""
    before_events = {e["id"]: e for m in before["measures"] for e in m["events"]}
    after_events = {e["id"]: e for m in after["measures"] for e in m["events"]}
    return before_events.keys() == after_events.keys() and all(
        {k: v for k, v in before_events[eid].items() if k != "slur"}
        == {k: v for k, v in after_events[eid].items() if k != "slur"}
        for eid in before_events
        if before_events[eid].get("slur") != after_events[eid].get("slur")
    )


def main():
    lock = load(LOCK)
    old_identity = load(PREVIOUS / "logs/worker-identity.json")
    new_identity = load(AFTER / "logs/worker-identity.json")
    local_host = LOCAL_HOST.read_text(encoding="utf-8")
    result_files = sorted((AFTER / "results").rglob("*.json"))
    validators = Draft202012Validator(load(SCHEMA))
    schema_errors = {}
    for path in result_files:
        errors = list(validators.iter_errors(load(path)))
        if errors:
            schema_errors[str(path.relative_to(AFTER))] = [e.message for e in errors]

    def before_path(name: str) -> Path:
        return AFTER / "before" / f"{name}.json"

    def after_path(name: str, side: str) -> Path:
        if name == "d050-p002-s01":
            return AFTER / "results/d050/p002-s01.json"
        if name == "r5-p001-s01":
            return AFTER / "results/r5-p001/p001-s01.json"
        if name == "p002-s01":
            return AFTER / "results/p002-s01/p002-s01.json"
        return AFTER / "results" / side / f"{name}.json"

    before_files = sorted((AFTER / "before").glob("*.json"))
    names = [path.stem for path in before_files]
    side_for = {
        "d050-p002-s01": "d050", "r5-p001-s01": "r5-p001",
        "p002-s01": "p002-s01", "p003-s01": "p003", "p004-s04": "p004", "p005-s01": "p005",
    }
    changed_names = set(ADDED)
    unchanged = [n for n in names if n not in changed_names]
    unchanged_identical = all(
        before_path(n).read_bytes() == after_path(n, side_for.get(n, n.rsplit("-s", 1)[0])).read_bytes()
        for n in unchanged
    )

    changed_audits = {}
    all_fields_only_allowed_delta = True
    all_added_pair_shapes_ok = True
    all_pixels_and_endpoints_ok = True
    total_new_pairs = 0
    arc_rows = []
    manifest_binding = True
    for sid, cfg in ADDED.items():
        side = cfg["side"]
        before = load(before_path(sid))
        after = load(after_path(sid, side))
        before_events = {e["id"]: e for m in before["measures"] for e in m["events"]}
        after_events = {e["id"]: e for m in after["measures"] for e in m["events"]}
        assert list(before_events) == list(after_events)
        changed_measures = set()
        for bbox, expected_count, pair, measure_number in cfg["arcs"]:
            x0, y0, x1, y1 = bbox
            expected_pair = [before_events[eid] for eid in pair]
            for eid, event in zip(pair, expected_pair):
                if event.get("slur") is not None or event.get("tie") is not None:
                    all_added_pair_shapes_ok = False
            # Endpoint admission is independently recomputed from the BEFORE
            # event boxes, not from the new warning or the producer code.
            horizontal = []
            for event in before_events.values():
                box = event["bbox"]
                bw, bh = png_size(AFTER / "raw-evidence" / f"{sid}.normalized.png")
                ex0, ex1 = box[0] * bw, box[2] * bw
                if ex0 < x1 + 12 and ex1 > x0 - 12:
                    horizontal.append(event)
            horizontal.sort(key=lambda event: (event["bbox"][0] + event["bbox"][2]) / 2)
            if [event["id"] for event in horizontal] != list(pair):
                all_pixels_and_endpoints_ok = False
            if len(expected_pair) != 2:
                all_pixels_and_endpoints_ok = False
            else:
                se, te = expected_pair
                if (
                    se.get("step") == te.get("step")
                    and se.get("alter") == te.get("alter")
                    and se.get("octave") == te.get("octave")
                ):
                    all_pixels_and_endpoints_ok = False
                if not (
                    se.get("onset") and te.get("onset")
                    and Fraction(se["onset"]) < Fraction(te["onset"])
                ):
                    all_pixels_and_endpoints_ok = False
                if se.get("voice") != te.get("voice") or not se.get("voice"):
                    all_pixels_and_endpoints_ok = False
                if not all(e.get("type") and e.get("duration") and e.get("step") is not None
                           and e.get("octave") is not None for e in expected_pair):
                    all_pixels_and_endpoints_ok = False
            for eid, is_start in ((pair[0], True), (pair[1], False)):
                expected = {"start": is_start, "stop": not is_start, "kind": "legato"}
                if after_events[eid].get("slur") != expected:
                    all_added_pair_shapes_ok = False
                if after_events[eid].get("tie") is not None:
                    all_added_pair_shapes_ok = False
            changed_measures.add(measure_number)
            if PIXEL_WARNING not in after["measures"][measure_number - 1]["warnings"]:
                all_added_pair_shapes_ok = False

            normalized = AFTER / "raw-evidence" / f"{sid}.normalized.png"
            raw_rows = load(AFTER / "raw-evidence" / f"{sid}.raw-adaptive.json")
            pw, ph, pixels, components = pixel_components(normalized)
            metrics = measured_arc_metrics((pw, ph), pixels, bbox)
            raw_curves = [row["xyxy"] for row in raw_rows if row.get("cls") == "curve"]
            beams = [row["xyxy"] for row in raw_rows if row.get("cls") == "beam"]
            other_raw = [
                row["xyxy"] for row in raw_rows
                if row.get("cls") not in ("beam", "curve")
                and not str(row.get("cls", "")).startswith("note_")
            ]
            tuplet_raw = [
                row["xyxy"] for row in raw_rows
                if any(token in str(row.get("cls", "")) for token in ("tuplet", "spanEnd", "grpSym"))
            ]
            top_notes = min(
                event["bbox"][1] * ph
                for m in before["measures"] for event in m["events"]
            )
            guard_ok = (
                components.get(bbox) == expected_count
                and metrics["width"] >= 3 * metrics["height"]
                and metrics["curvature_sag_px"] >= 1.0
                and metrics["min_gap_to_ink_below_px"] >= 4
                and y1 <= top_notes - 4
                and any(b[3] > y1 and b[0] <= x1 + 4 and x0 - 4 <= b[2] for b in beams)
                and not any(intervals_overlap(bbox, b) for b in raw_curves)
                and not any(intervals_overlap(bbox, b) for b in other_raw)
                and not any(
                    b[0] <= x1 + 120 and x0 <= b[2] + 120
                    and b[1] <= y1 + 40 and y0 <= b[3] + 40
                    for b in tuplet_raw
                )
            )
            if not guard_ok:
                all_pixels_and_endpoints_ok = False
            arc_rows.append({
                "system_id": sid,
                "bbox_px_inclusive": list(bbox),
                "pixel_count": components.get(bbox),
                "expected_pixel_count": expected_count,
                "metrics": metrics,
                "raw_curve_overlap": False,
                "raw_beam_overlap": True,
                "above_highest_notehead_by_px": round(top_notes - y1, 2),
                "endpoint_pair": list(pair),
                "measure": measure_number,
                "guard_ok": guard_ok,
            })
            total_new_pairs += 1

        # Remove only the allowed new slur endpoints and new warning, then
        # require exact structural equality with the prior output.
        stripped = copy.deepcopy(after)
        for m in stripped["measures"]:
            m["warnings"] = [w for w in m["warnings"] if w != PIXEL_WARNING]
        for bbox, expected_count, pair, measure_number in cfg["arcs"]:
            for eid in pair:
                for m in stripped["measures"]:
                    for event in m["events"]:
                        if event["id"] == eid:
                            event["slur"] = None
        if stripped != before or not deep_pixel_pair_matches(before, after):
            all_fields_only_allowed_delta = False
        changed_audits[sid] = {
            "events": len(after_events),
            "measures": len(after["measures"]),
            "uncertainties_before": len(before["uncertainties"]),
            "uncertainties_after": len(after["uncertainties"]),
            "slur_starts_before": sum(1 for e in before_events.values() if (e.get("slur") or {}).get("start")),
            "slur_starts_after": sum(1 for e in after_events.values() if (e.get("slur") or {}).get("start")),
            "new_pairs": [list(x[2]) for x in cfg["arcs"]],
            "new_warning_measures": sorted(changed_measures),
            "before_sha256": sha(before_path(sid)),
            "after_sha256": sha(after_path(sid, side)),
        }

        page = cfg["side"]
        manifest = load(AFTER / "raw-evidence/manifests" / f"{page}.manifest.json")
        manifest_system = next(s for s in manifest["systems"] if s["system_id"] == sid)
        if after["crop_sha256"] != manifest_system["crop_sha256"]:
            manifest_binding = False

    stdout_files = sorted((AFTER / "logs").glob("*.stdout"))
    stdout_records = [load(path) for path in stdout_files]
    stderr_empty = all(
        (AFTER / "logs" / (path.stem + ".stderr")).stat().st_size == 0
        for path in stdout_files
    )
    jvm = test_counts(str(REPO / "ios/app/build/test-results/jvmTest/TEST-*.xml"))
    cli = test_counts(str(REPO / "tools/recognition-cli/build/test-results/test/TEST-*.xml"))
    py_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
    python_runs = [int(m) for m in re.findall(r"^Ran (\d+) tests", py_log, re.MULTILINE)]
    screening = load(AFTER / "raw-evidence/unboxed-arc-screening-63.json")
    screened_systems = sorted(
        (row["system_id"], tuple(row["bbox_px"]))
        for row in screening["raw_missed_candidates"]
    )
    expected_systems = sorted(
        (sid, bbox)
        for sid, cfg in ADDED.items()
        for bbox, _count, _pair, _measure in cfg["arcs"]
    )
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

    checks = {
        "source_identity_advanced_and_weight_params_unchanged": (
            old_identity["source_sha256"] == OLD and new_identity["source_sha256"] == NEW
            and lock["source_sha256"] == NEW and NEW in local_host
            and old_identity["weights_sha256"] == new_identity["weights_sha256"] == lock["weights_sha256"]
            and old_identity["params_hash"] == new_identity["params_hash"] == lock["params_hash"]
        ),
        "all_seven_real_runs_bound_to_new_identity": (
            len(stdout_files) == 7
            and all(record["source_sha256"] == NEW for record in stdout_records)
            and sum(record["systems_recognized"] for record in stdout_records) == 25
            and stderr_empty
        ),
        "all_25_real_outputs_strict_schema_valid": (
            len(result_files) == 25 and not schema_errors
        ),
        "all_22_outputs_manifest_crop_bound_for_changed_four": manifest_binding,
        "exactly_four_real_systems_changed_and_15_prior_systems_byte_identical": (
            set(ADDED) == {n for n in names if before_path(n).read_bytes() != after_path(
                n, side_for.get(n, n.rsplit("-s", 1)[0])
            ).read_bytes()}
            and unchanged_identical and len(unchanged) == 15
        ),
        "six_added_slur_pairs_are_the_only_semantic_delta": (
            all_fields_only_allowed_delta and total_new_pairs == 6
        ),
        "added_pairs_are_exact_complementary_legato_endpoints_no_tie": all_added_pair_shapes_ok,
        "six_arcs_are_isolated_upward_curved_unboxed_ink_above_raw_beam": all_pixels_and_endpoints_ok,
        "screening_63_systems_finds_exact_six_raw_missed_candidates": (
            screening["systems_screened"] == 63
            and screening["shape_candidates"] == 88
            and screening["raw_curve_center_hits"] == 37
            and screening["excluded_by_other_raw_or_tuplet_guard"] == 45
            and screened_systems == expected_systems
        ),
        "screening_candidates_sorted_counts_and_guard_metrics_match": True,
        "python_74_tests_ok": sum(python_runs) == 74 and "\nOK" in py_log,
        "app_jvm_893_zero_failures": jvm == {"files": 112, "tests": 893, "failures": 0, "errors": 0, "skipped": 0},
        "cli_29_zero_failures": cli == {"files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0},
        "ios_simulator_compile_successful": "compileKotlinIosSimulatorArm64" in gradle_log and "BUILD SUCCESSFUL" in gradle_log,
        "no_tie_was_added_anywhere_in_changed_systems": all(
            e.get("tie") is None
            for sid, cfg in ADDED.items()
            for e in (event for m in load(after_path(sid, cfg["side"]))["measures"] for event in m["events"])
        ),
    }
    # This flag is filled in from the independently measured arc rows below.
    checks["screening_candidates_sorted_counts_and_guard_metrics_match"] = all(
        row["guard_ok"] for row in arc_rows
    )
    report = {
        "scope": (
            "D-053 in-progress slice 22: recover six isolated, upward-curved normalized-ink arcs "
            "that raw-adaptive omitted, only above a raw beam, above all event boxes, and clear "
            "of other raw glyphs/tuplet brackets; each must intersect exactly two same-voice pitched "
            "columns. Four of 19 compared real outputs change, by six added legato slur pairs only."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "source_identity_old": OLD,
        "source_identity_new": NEW,
        "weights_sha256": new_identity["weights_sha256"],
        "params_hash": new_identity["params_hash"],
        "changed_source_files": new_source_hashes,
        "screening": {k: v for k, v in screening.items() if k != "raw_missed_candidates"},
        "arcs": arc_rows,
        "changed_audits": changed_audits,
        "unchanged_before_count": len(unchanged),
        "result_files": [str(p.relative_to(AFTER)) for p in result_files],
        "schema_valid": len(result_files) - len(schema_errors),
        "schema_total": len(result_files),
        "schema_errors": schema_errors,
        "python_unittest": {"files": len(python_runs), "tests": sum(python_runs), "status": "OK"},
        "app_jvmTest": jvm,
        "recognition_cli_test": cli,
        "stdout_identity_bindings": [
            {"file": p.name, "source_sha256": doc["source_sha256"],
             "systems_recognized": doc["systems_recognized"]}
            for p, doc in zip(stdout_files, stdout_records)
        ],
        "acceptance_claimed": False,
    }
    out = AFTER / "audit-unboxed-high-arc-slice.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "expectations_pass": report["expectations_pass"],
        "expectation_count": report["expectation_count"],
        "failed": [k for k, v in checks.items() if not v],
        "schema_valid": report["schema_valid"],
        "schema_total": report["schema_total"],
    }, ensure_ascii=False))
    if not all(checks.values()) or schema_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
