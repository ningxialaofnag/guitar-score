#!/usr/bin/env python3
"""Audit D-053 slice 16: resolve a raw curve overlap from visible ink only.

This is an in-progress slice audit, not D-053 acceptance.  It independently
recomputes the normalized-image ink residual and confirms that exactly one
printed connected arc is fully contained by exactly one raw curve candidate
(raw57 -> visible n023 D6 to n024 C6 slur); the other raw box (raw59) is only
a partial duplicate covering the arc's left tip.  It also rechecks all 21 real
outputs, the source identity, schema, tests, and exact allowed changes.
"""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
import struct
import zlib
from xml.etree import ElementTree as ET

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice15"
AFTER = HERE / "artifacts/after-slice16"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = (
    REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
JVM_REPORT = (
    REPO / "ios/app/build/test-results/jvmTest/"
    "TEST-com.guitarscore.app.omr.NewRecognitionRealInputTest.xml"
)
OLD_SOURCE = "2352125ecd8f0c95232dcf1f34fdb4bf4f8de4987045864f678bc88df2411a05"
NEW_SOURCE = "28d1cc914c721f6314c329c893f0f18335ee5754f2b35144623c578c40faac50"
IDENTITY_KEYS = (
    "protocol_version", "model_id", "model_version", "prompt_version",
    "source_sha256", "weights_sha256", "params_hash", "device",
)
SINGLE_RUNS = (("p000", 4), ("d050", 1), ("r160-p000", 4), ("r160-p001", 4))
SINGLE_RELS = [
    "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json",
    "p000/p000-s04.json", "d050/p002-s01.json",
    *[f"r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"r160-p001/p001-s0{i}.json" for i in range(1, 5)],
]
ORDERED_RELS = [
    *[f"ordered-host/r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"ordered-host/r160-p001/p001-s0{i}.json" for i in range(1, 5)],
]
PIXEL_WARNING = (
    "overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels"
)
SLUR_WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"
EXPECTED_DIFF_PATHS = {
    "/measures[2]/events[2]/slur",
    "/measures[2]/events[3]/slur",
    "/measures[2]/warnings",
    "/uncertainties",
}


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def png_size(path: Path):
    with open(path, "rb") as fh:
        head = fh.read(24)
    return struct.unpack(">II", head[16:24])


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
            out.add(path)
        else:
            for index, (a, b) in enumerate(zip(left, right)):
                out |= diff_paths(a, b, f"{path}[{index}]")
    elif left != right:
        out.add(path)
    return out


def decode_gray8_png(path: Path):
    """Decode the normalized 8-bit grayscale non-interlaced PNG with stdlib."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not PNG")
    offset = 8
    width = height = bit_depth = color_type = interlace = None
    idat = []
    while offset + 12 <= len(data):
        length = struct.unpack(">I", data[offset:offset + 4])[0]
        kind = data[offset + 4:offset + 8]
        payload = data[offset + 8:offset + 8 + length]
        offset += 12 + length
        if kind == b"IHDR":
            width, height, bit_depth, color_type, _, _, interlace = struct.unpack(
                ">IIBBBBB", payload,
            )
        elif kind == b"IDAT":
            idat.append(payload)
        elif kind == b"IEND":
            break
    if bit_depth != 8 or color_type != 0 or interlace != 0:
        raise ValueError("expected 8-bit grayscale non-interlaced PNG")
    raw = zlib.decompress(b"".join(idat))
    stride = width
    rows = []
    previous = bytearray(stride)
    cursor = 0
    for _ in range(height):
        filter_type = raw[cursor]
        cursor += 1
        row = bytearray(raw[cursor:cursor + stride])
        cursor += stride
        if filter_type == 1:
            for i in range(1, stride):
                row[i] = (row[i] + row[i - 1]) & 255
        elif filter_type == 2:
            for i in range(stride):
                row[i] = (row[i] + previous[i]) & 255
        elif filter_type == 3:
            for i in range(stride):
                left = row[i - 1] if i else 0
                row[i] = (row[i] + ((left + previous[i]) // 2)) & 255
        elif filter_type == 4:
            for i in range(stride):
                left = row[i - 1] if i else 0
                up = previous[i]
                upper_left = previous[i - 1] if i else 0
                estimate = left + up - upper_left
                pa = abs(estimate - left)
                pb = abs(estimate - up)
                pc = abs(estimate - upper_left)
                predictor = left if pa <= pb and pa <= pc else (up if pb <= pc else upper_left)
                row[i] = (row[i] + predictor) & 255
        elif filter_type != 0:
            raise ValueError(f"unsupported PNG filter {filter_type}")
        rows.append(bytes(row))
        previous = row
    return width, height, b"".join(rows)


def residual_arcs(image_path: Path, raw_rows, cluster_boxes):
    """Independent grayscale connected-component calculation at 180 threshold."""
    width, height, pixels = decode_gray8_png(image_path)
    x0 = max(0, math.floor(min(b[0] for b in cluster_boxes)))
    y0 = max(0, math.floor(min(b[1] for b in cluster_boxes)))
    x1 = min(width - 1, math.ceil(max(b[2] for b in cluster_boxes)))
    y1 = min(height - 1, math.ceil(max(b[3] for b in cluster_boxes)))
    rw, rh = x1 - x0 + 1, y1 - y0 + 1
    blocked = set()
    for row in raw_rows:
        if row.get("cls") == "curve":
            continue
        b = row["xyxy"]
        for yy in range(max(y0, math.floor(b[1])), min(y1, math.ceil(b[3])) + 1):
            for xx in range(max(x0, math.floor(b[0])), min(x1, math.ceil(b[2])) + 1):
                blocked.add((xx, yy))
    visited = set()
    components = []
    for yy in range(y0, y1 + 1):
        for xx in range(x0, x1 + 1):
            if (xx, yy) in visited or (xx, yy) in blocked:
                continue
            if pixels[yy * width + xx] >= 180:
                continue
            stack = [(xx, yy)]
            visited.add((xx, yy))
            pts = []
            while stack:
                a, b = stack.pop()
                pts.append((a, b))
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
            cw = max(a for a, _ in pts) - min(a for a, _ in pts) + 1
            ch = max(b for _, b in pts) - min(b for _, b in pts) + 1
            qualifies = len(pts) >= 24 and cw >= 12 and ch >= 2 and cw >= 2 * ch
            components.append({
                "pixel_count": len(pts),
                "bbox_inclusive": [
                    min(a for a, _ in pts), min(b for _, b in pts),
                    max(a for a, _ in pts), max(b for _, b in pts),
                ],
                "width": cw, "height": ch, "qualifies_as_arc": qualifies,
            })
    return components, [c for c in components if c["qualifies_as_arc"]], [x0, y0, x1, y1]


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(OLD / "logs/worker-identity.json")
    validation = load(AFTER / "validation-summary.json")
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")

    run_checks = {}
    for run, expected_count in SINGLE_RUNS:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(
                stdout.get(key) == lock.get(key) for key in IDENTITY_KEYS
            ),
            "all_result_hashes_match_stdout": all(
                sha(AFTER / run / f"{system['system_id']}.json")
                == system["result_sha256"]
                for system in stdout["systems"]
            ),
            "systems": stdout.get("systems_recognized"),
            "expected_systems": expected_count,
        }

    ordered = load(AFTER / "ordered-host/summary.json")
    ordered_rows_ok = all(
        sha(
            AFTER / "ordered-host" / f"r160-{row['system_id'].split('-')[0]}"
            / f"{row['system_id']}.json"
        ) == row["result_sha256"]
        for row in ordered["systems"]
    )
    expected_ids = [
        "p000-s01", "p000-s02", "p000-s03", "p000-s04",
        "p001-s01", "p001-s02", "p001-s03", "p001-s04",
    ]
    ordered_ids = [row["system_id"] for row in ordered["systems"]]

    all_real_rels = [*SINGLE_RELS, *ORDERED_RELS]
    changed_real = [
        rel for rel in all_real_rels
        if (AFTER / rel).read_bytes() != (OLD / rel).read_bytes()
    ]
    unchanged_real = [rel for rel in all_real_rels if rel not in changed_real]
    schema_errors = []
    for rel in all_real_rels:
        for error in validator.iter_errors(load(AFTER / rel)):
            schema_errors.append({"path": rel, "message": error.message})
            break

    old_s02 = load(OLD / "p000/p000-s02.json")
    new_s02 = load(AFTER / "p000/p000-s02.json")
    actual_diff_paths = diff_paths(old_s02, new_s02)
    old_m3, new_m3 = old_s02["measures"][2], new_s02["measures"][2]
    by_id = {e["id"]: e for e in new_m3["events"]}
    all_events = [e for m in new_s02["measures"] for e in m["events"]]
    old_ids = [e["id"] for m in old_s02["measures"] for e in m["events"]]
    new_ids = [e["id"] for e in all_events]

    raw = load(AFTER / "raw-evidence/p000-s02.raw-adaptive.json")
    old_raw = load(HERE / "artifacts/after-slice15/raw-evidence/p000-s02.raw-adaptive.json")
    curves = [
        (index, row) for index, row in enumerate(raw)
        if row.get("cls") == "curve" and 1600 < row["xyxy"][0] < 1750
    ]
    cluster_boxes = [row["xyxy"] for _, row in curves]
    components, arcs, roi = residual_arcs(
        AFTER / "raw-evidence/p000-s02.normalized.png", raw, cluster_boxes,
    )
    owner_ids = []
    if len(arcs) == 1:
        ax0, ay0, ax1, ay1 = arcs[0]["bbox_inclusive"]
        owner_ids = [
            index for index, row in curves
            if row["xyxy"][0] <= ax0 and row["xyxy"][1] <= ay0
            and ax1 <= row["xyxy"][2] and ay1 <= row["xyxy"][3]
        ]

    # What the wrong partial box would geometrically admit, for the record.
    def horizontally_admitted(box):
        lo, hi = box[0] - 12.0, box[2] + 12.0
        return [
            e["id"] for e in new_m3["events"]
            if e["bbox"][0] * 2380 < hi and e["bbox"][2] * 2380 > lo
        ]
    order = [i for i, _ in curves]
    raw57_admitted = horizontally_admitted(curves[order.index(57)][1]["xyxy"]) if 57 in order else []
    raw59_admitted = horizontally_admitted(curves[order.index(59)][1]["xyxy"]) if 59 in order else []

    evidence_meta = load(AFTER / "raw-evidence/curve-overlap-pixel-evidence.json")
    evidence_highres = AFTER / "raw-evidence/p000-s02-m3-overlap-source-fullres.png"
    evidence_norm = AFTER / "raw-evidence/p000-s02.normalized.png"
    evidence_raw = AFTER / "raw-evidence/p000-s02.raw-adaptive.json"

    jvm_cases = ET.parse(JVM_REPORT).getroot().findall("testcase")
    jvm_new = [
        case for case in jvm_cases
        if case.attrib["name"].startswith("realUniquePixelResolvedSlurEntersProofreadingScore")
    ]
    jvm_new_passed = (
        len(jvm_new) == 1
        and jvm_new[0].find("failure") is None
        and jvm_new[0].find("error") is None
    )
    valid_summary = {
        "app_tests_887": (
            validation["app_jvmTest"]["tests"] == 887
            and validation["app_jvmTest"]["failures"] == 0
            and validation["app_jvmTest"]["errors"] == 0
            and validation["app_jvmTest"]["skipped"] == 0
        ),
        "cli_tests_29": (
            validation["recognition_cli_test"]["tests"] == 29
            and validation["recognition_cli_test"]["failures"] == 0
            and validation["recognition_cli_test"]["errors"] == 0
            and validation["recognition_cli_test"]["skipped"] == 0
        ),
        "python_tests_69": (
            validation["python_unittest"] == {"ran": 69, "status": "OK"}
            and "Ran 69 tests" in python_log and python_log.rstrip().endswith("OK")
        ),
        "ios_compile": (
            validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
            and "BUILD SUCCESSFUL" in gradle_log
        ),
        "new_jvm_positive_test_passed": jvm_new_passed,
    }

    checks = {
        "new_identity_matches_lock": all(
            identity.get(key) == lock.get(key) for key in IDENTITY_KEYS
        ),
        "source_identity_is_new": (
            lock["source_sha256"] == NEW_SOURCE == identity["source_sha256"]
        ),
        "source_identity_changed_from_old": (
            old_identity["source_sha256"] == OLD_SOURCE != NEW_SOURCE
        ),
        "weights_and_params_unchanged": all(
            identity[key] == old_identity[key]
            for key in ("weights_sha256", "params_hash")
        ),
        "app_identity_constant_matches_lock_once": (
            LOCAL_HOST.read_text(encoding="utf-8").count(NEW_SOURCE) == 1
            and LOCAL_HOST.read_text(encoding="utf-8").count(OLD_SOURCE) == 0
        ),
        "all_single_runs_have_empty_stderr": all(
            item["stderr_empty"] for item in run_checks.values()
        ),
        "all_single_runs_match_lock_identity": all(
            item["identity_matches_lock"] for item in run_checks.values()
        ),
        "all_single_result_hashes_match_stdout": all(
            item["all_result_hashes_match_stdout"] for item in run_checks.values()
        ),
        "single_runs_recognized_4_1_4_4_systems": [
            run_checks[name]["systems"] for name, _ in SINGLE_RUNS
        ] == [4, 1, 4, 4],
        "ordered_host_stderr_empty": (
            AFTER / "logs/host-sequence.stderr"
        ).stat().st_size == 0,
        "ordered_host_identity_matches_lock": all(
            ordered.get(key) == lock.get(key) for key in IDENTITY_KEYS
        ),
        "ordered_host_recognized_exact_physical_order": (
            ordered.get("systems_recognized") == 8 and ordered_ids == expected_ids
        ),
        "all_ordered_result_hashes_match_summary": ordered_rows_ok,
        "only_p000_s02_changed_among_21_real_outputs": (
            changed_real == ["p000/p000-s02.json"] and len(unchanged_real) == 20
        ),
        "strict_schema_21_of_21": not schema_errors,
        "s02_event_ids_and_order_unchanged": (
            old_ids == new_ids and len(new_ids) == 34
        ),
        "s02_exact_changed_paths_only": actual_diff_paths == EXPECTED_DIFF_PATHS,
        "s02_n023_to_n024_projected_as_legato_slur": (
            by_id["n023"]["slur"] == {"start": True, "stop": False, "kind": "legato"}
            and by_id["n024"]["slur"] == {"start": False, "stop": True, "kind": "legato"}
            and by_id["n023"]["tie"] is None and by_id["n024"]["tie"] is None
            and sum((e.get("slur") or {}).get("start") is True for e in all_events) == 7
            and sum((e.get("slur") or {}).get("stop") is True for e in all_events) == 7
            and sum(e.get("slur") is not None for e in all_events) == 14
        ),
        "s02_all_other_events_equal_old_exactly": (
            [e for e in old_m3["events"] if e["id"] not in {"n023", "n024"}]
            == [e for e in new_m3["events"] if e["id"] not in {"n023", "n024"}]
            and old_s02["measures"][:2] == new_s02["measures"][:2]
        ),
        "s02_m3_only_expected_warning_appended": (
            new_m3["warnings"] == [*old_m3["warnings"], PIXEL_WARNING]
            and new_m3["warnings"].count(PIXEL_WARNING) == 1
            and SLUR_WARNING in new_m3["warnings"]
            and all(w == PIXEL_WARNING for w in set(new_m3["warnings"]) - set(old_m3["warnings"]))
        ),
        "s02_only_curve_ambiguity_uncertainty_removed": (
            [u["id"] for u in old_s02["uncertainties"]]
            == ["sem-curve-ambiguous-001", "sem-time-inherited-001", "sem-key-inherited-001"]
            and [u["id"] for u in new_s02["uncertainties"]]
            == ["sem-time-inherited-001", "sem-key-inherited-001"]
            and new_s02["time"] == {"beats": 2, "beat_type": 4}
            and new_s02["key"] == {"fifths": 0, "mode": None}
        ),
        "raw_rows_exactly_unchanged": (
            raw == old_raw
            and sha(evidence_raw) == sha(
                HERE / "artifacts/after-slice15/raw-evidence/p000-s02.raw-adaptive.json"
            )
        ),
        "normalized_image_exactly_unchanged": (
            evidence_norm.read_bytes()
            == (HERE / "artifacts/after-slice15/raw-evidence/p000-s02.normalized.png").read_bytes()
            and evidence_meta["normalized_sha256"] == sha(evidence_norm)
        ),
        "raw_curve_rows_match_exact_overlap_geometry": (
            [i for i, _ in curves] == [57, 59]
            and curves[0][1]["xyxy"] == [1650.3, 49.7, 1708.4, 67.2]
            and curves[1][1]["xyxy"] == [1607.6, 45.2, 1670.2, 60.5]
        ),
        "pixel_residual_has_exactly_one_qualifying_connected_arc": (
            roi == [1607, 45, 1709, 68]
            and len(arcs) == 1
            and len(components) == 1
            and arcs[0]["pixel_count"] == 122
            and arcs[0]["bbox_inclusive"] == [1658, 50, 1694, 57]
            and arcs[0]["width"] == 37 and arcs[0]["height"] == 8
        ),
        "unique_pixel_owner_is_raw57_not_raw59": (
            owner_ids == [57]
            and raw57_admitted == ["n023", "n024"]
            and raw59_admitted == ["n022", "n023"]
            and evidence_meta["unique_owner_raw_index"] == 57
        ),
        "independent_highres_crop_bound_to_original_crop_sha": (
            evidence_meta["source_crop_sha256"] == new_s02["crop_sha256"]
            and evidence_meta["source_crop_sha256"]
            == "19574e2827f6c5870f95887f80b8332284d2452c4865c4013d21cb01d390d473"
            and list(png_size(evidence_highres)) == [616, 219]
            and sha(evidence_highres) == evidence_meta["highres_crop_sha256"]
        ),
        "tests_and_compile_recorded": all(valid_summary.values()),
    }
    result = {
        "scope": (
            "D-053 in-progress slice 16: on p000-s02 m3, two raw curve boxes "
            "overlap but independent normalized-image ink shows exactly one "
            "printed connected arc. Only raw57 fully contains that arc "
            "(n023 D6 -> n024 C6), so only it projects a legato slur. raw59 is "
            "a partial duplicate covering the arc's left tip and blank space, "
            "and if wrongly accepted would map n022->n023 as a tie. Still "
            "running, not D-053 acceptance."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": len(all_real_rels) - len(schema_errors),
        "schema_total": len(all_real_rels),
        "schema_errors": schema_errors,
        "source_identity_old": old_identity["source_sha256"],
        "source_identity_new": identity["source_sha256"],
        "single_run_checks": run_checks,
        "changed_real_outputs": changed_real,
        "unchanged_real_outputs": len(unchanged_real),
        "raw_curve_overlap_analysis": {
            "raw_indices_in_m3_region": [i for i, _ in curves],
            "raw_boxes": {str(i): row["xyxy"] for i, row in curves},
            "roi_inclusive": roi,
            "residual_components": components,
            "qualifying_arc_count": len(arcs),
            "unique_owner_raw_index": owner_ids[0] if len(owner_ids) == 1 else None,
            "owner_admitted_event_ids": raw57_admitted,
            "rejected_partial_admitted_event_ids": raw59_admitted,
            "visible_arc_bbox_inclusive": arcs[0]["bbox_inclusive"] if len(arcs) == 1 else None,
        },
        "p000_s02_n023": by_id["n023"],
        "p000_s02_n024": by_id["n024"],
        "p000_s02_m3_warnings_after": new_m3["warnings"],
        "p000_s02_uncertainty_ids_after": [u["id"] for u in new_s02["uncertainties"]],
        "validation_checks": valid_summary,
        "ordered_host": {
            "systems_recognized": ordered.get("systems_recognized"),
            "elapsed_ms": ordered.get("elapsed_ms"),
            "system_order": ordered_ids,
        },
        "acceptance_claimed": False,
    }
    (AFTER / "audit-overlap-curve-slice.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": result["expectations_pass"],
        "expectation_count": result["expectation_count"],
        "failed": [key for key, value in checks.items() if not value],
        "schema_valid": result["schema_valid"],
        "schema_total": result["schema_total"],
    }, ensure_ascii=False))
    if not all(checks.values()) or schema_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
