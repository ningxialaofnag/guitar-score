#!/usr/bin/env python3
"""Read-only audit of raw measure boxes against v35 independent measure intervals."""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
V21_AUDIT = EV / "route-detector-2026-12-22-v21-measure-boundary-audit/measure-feasibility-audit.json"
V26 = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
TRUTH = HERE / "sor-measure-frame-truth-v35.json"
SCHEMA = "guitar-score.recognition.v35.measure-frame-audit/1"
SCALE = 4.0
COVERAGE_BINS = [
    ("0_to_lt_0_25", 0.0, 0.25),
    ("0_25_to_lt_0_5", 0.25, 0.5),
    ("0_5_to_lt_0_75", 0.5, 0.75),
    ("0_75_to_lt_0_9", 0.75, 0.9),
    ("0_9_to_lt_0_95", 0.9, 0.95),
    ("0_95_to_lt_0_99", 0.95, 0.99),
    ("0_99_to_1", 0.99, 1.0000001),
]


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def overlap(a0: float, a1: float, b0: float, b1: float) -> float:
    return max(0.0, min(a1, b1) - max(a0, b0))


def stats(values: list[float]) -> dict:
    return {"count": len(values), "min": r4(min(values)) if values else None,
            "max": r4(max(values)) if values else None}


def histogram(values: list[float], bins) -> dict:
    return {name: sum(lo <= v < hi for v in values) for name, lo, hi in bins}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v21-audit", type=Path, default=V21_AUDIT)
    ap.add_argument("--v26-audit", type=Path, default=V26)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "measure-frame-audit-v35.json")
    args = ap.parse_args()
    snap = load(args.snapshot)
    v21a = load(args.v21_audit)
    v26 = load(args.v26_audit)
    truth = load(args.truth)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw schema")
    if v21a.get("schema") != "guitar-score.recognition.v21.measure-feasibility-audit/1":
        raise SystemExit("wrong v21 audit schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 schema")
    if truth.get("schema") != "guitar-score.recognition.v35.measure-frame-truth/1":
        raise SystemExit("wrong v35 truth schema")
    tops = {(int(x["page"]), int(x["system"])): int(x["coordinate_top_px"]) for x in v26["per_system"]}
    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    truth_by = {(int(s["page"]), int(s["system"])): s for s in truth["systems"]}
    if set(tops) != set(snap_by) or set(snap_by) != set(truth_by) or len(snap_by) != 35:
        raise SystemExit("system sets differ")
    if sum(len(s["measures"]) for s in truth["systems"]) != 151:
        raise SystemExit("unexpected truth measure count")

    raw_rows = []
    for key in sorted(snap_by):
        top = tops[key]
        ts = truth_by[key]
        for di, d in enumerate(snap_by[key]["detections"]):
            if d["cls"] != "measure":
                continue
            x0, y0, x1, y1 = map(float, d["xyxy"])
            rb = [r4(x0 / SCALE), r4((y0 - top) / SCALE), r4(x1 / SCALE), r4((y1 - top) / SCALE)]
            raw_rows.append({
                "page": key[0], "system": key[1], "system_detection_index": di,
                "raw_row_id": f"p{key[0]:03d}-s{key[1]:02d}-det-{di:04d}",
                "raw_cls": "measure", "raw_conf": d["conf"], "raw_xyxy": d["xyxy"],
                "raw_bbox_pdf_pt": rb, "raw_width_pt": r4(rb[2] - rb[0]),
                "raw_height_pt": r4(rb[3] - rb[1]),
                "raw_attrs": d.get("attrs"), "has_attrs": bool(d.get("attrs")),
                "_key": key,
            })
    if len(raw_rows) != 151:
        raise SystemExit(f"unexpected raw measure rows {len(raw_rows)}")

    # Attach raw boxes to truth measures by maximum horizontal overlap.
    for raw in raw_rows:
        ts = truth_by[raw["_key"]]
        rb = raw["raw_bbox_pdf_pt"]
        positive = []
        for m in ts["measures"]:
            ox = overlap(rb[0], rb[2], m["left_boundary_x_pt"], m["right_boundary_x_pt"])
            if ox > 0:
                tw = m["width_pt"]
                rw = raw["raw_width_pt"]
                iou = ox / (tw + rw - ox) if (tw + rw - ox) > 0 else 0.0
                positive.append({
                    "measure_id": m["measure_id"],
                    "overlap_pt": r4(ox),
                    "overlap_fraction_of_truth_width": r4(ox / tw),
                    "overlap_fraction_of_raw_width": r4(ox / rw),
                    "iou_x": r4(iou),
                })
        positive.sort(key=lambda x: (-x["overlap_pt"], x["measure_id"]))
        if positive:
            best = positive[0]
            assigned = truth_measure = next(m for m in ts["measures"] if m["measure_id"] == best["measure_id"])
            raw["assigned_measure_id"] = best["measure_id"]
            raw["assigned_truth"] = {
                "left_boundary_x_pt": truth_measure["left_boundary_x_pt"],
                "right_boundary_x_pt": truth_measure["right_boundary_x_pt"],
                "width_pt": truth_measure["width_pt"],
                "overlap_pt": best["overlap_pt"],
                "overlap_fraction_of_truth_width": best["overlap_fraction_of_truth_width"],
                "overlap_fraction_of_raw_width": best["overlap_fraction_of_raw_width"],
                "iou_x": best["iou_x"],
                "left_edge_minus_truth_left_pt": r4(rb[0] - truth_measure["left_boundary_x_pt"]),
                "right_edge_minus_truth_right_pt": r4(rb[2] - truth_measure["right_boundary_x_pt"]),
            }
            raw["horizontal_overlap_measures"] = positive
            raw["horizontal_overlap_measure_count"] = len(positive)
            second = positive[1]["overlap_pt"] if len(positive) > 1 else 0.0
            raw["second_best_measure_overlap_pt"] = second
        else:
            raw["assigned_measure_id"] = None
            raw["assigned_truth"] = None
            raw["horizontal_overlap_measures"] = []
            raw["horizontal_overlap_measure_count"] = 0
            raw["second_best_measure_overlap_pt"] = 0.0
        st = ts["staff_top_pt"]; sb = ts["staff_bottom_pt"]
        raw["vertical_staff_overlap_pt"] = r4(overlap(rb[1], rb[3], st, sb))
        raw["vertical_staff_coverage_fraction"] = r4(overlap(rb[1], rb[3], st, sb) / (sb - st))
        raw["top_edge_minus_staff_top_pt"] = r4(rb[1] - st)
        raw["bottom_edge_minus_staff_bottom_pt"] = r4(rb[3] - sb)
        # Zero-event diagnostics use all visible v23 note columns/rest glyphs within raw x.
        raw["truth_note_columns_inside_raw_x"] = sum(
            rb[0] <= x <= rb[2] for m in ts["measures"] for x in m["note_column_x_pt"]
        )
        raw["truth_rest_glyphs_inside_raw_x"] = sum(
            rb[0] <= x <= rb[2] for m in ts["measures"] for x in m["rest_glyph_x_pt"]
        )

    # One primary raw per assigned truth measure: max x-IoU; tie break overlap then raw id.
    by_assigned = collections.defaultdict(list)
    outside = []
    for raw in raw_rows:
        if raw["assigned_measure_id"] is None:
            outside.append(raw)
        else:
            by_assigned[raw["assigned_measure_id"]].append(raw)
    primary_by_measure = {}
    for mid, rs in by_assigned.items():
        primary = max(rs, key=lambda r: (
            r["assigned_truth"]["iou_x"],
            r["assigned_truth"]["overlap_pt"],
            -int(r["system_detection_index"]),
        ))
        primary_by_measure[mid] = primary
    extra_duplicate_rows = []
    for raw in raw_rows:
        if raw["assigned_measure_id"] is None:
            raw["frame_status"] = "outside_all_true_measure_intervals"
        elif primary_by_measure[raw["assigned_measure_id"]] is raw:
            raw["frame_status"] = "primary_for_assigned_truth_measure"
        else:
            raw["frame_status"] = "extra_duplicate_or_fragment_for_assigned_truth_measure"
            extra_duplicate_rows.append(raw)

    measures_out = []
    for key in sorted(truth_by):
        ts = truth_by[key]
        for m in ts["measures"]:
            mid = m["measure_id"]
            primary = primary_by_measure.get(mid)
            assigned_raw = [r["raw_row_id"] for r in by_assigned.get(mid, [])]
            measures_out.append({
                "measure_id": mid, "page": key[0], "system": key[1],
                "measure_index": m["measure_index_in_system_0based"],
                "left_boundary_x_pt": m["left_boundary_x_pt"],
                "right_boundary_x_pt": m["right_boundary_x_pt"],
                "width_pt": m["width_pt"],
                "assigned_raw_row_ids": assigned_raw,
                "primary_raw_row_id": primary["raw_row_id"] if primary else None,
                "has_any_raw_overlap": bool(assigned_raw),
                "primary_coverage_fraction_of_truth_width": (
                    primary["assigned_truth"]["overlap_fraction_of_truth_width"] if primary else None
                ),
                "primary_iou_x": primary["assigned_truth"]["iou_x"] if primary else None,
                "primary_left_edge_error_pt": (
                    primary["assigned_truth"]["left_edge_minus_truth_left_pt"] if primary else None
                ),
                "primary_right_edge_error_pt": (
                    primary["assigned_truth"]["right_edge_minus_truth_right_pt"] if primary else None
                ),
            })

    primaries = [primary_by_measure[m["measure_id"]] for m in measures_out if m["measure_id"] in primary_by_measure]
    missing_measures = [m["measure_id"] for m in measures_out if not m["has_any_raw_overlap"]]
    coverage_values = [p["assigned_truth"]["overlap_fraction_of_truth_width"] for p in primaries]
    iou_values = [p["assigned_truth"]["iou_x"] for p in primaries]
    left_abs = [abs(p["assigned_truth"]["left_edge_minus_truth_left_pt"]) for p in primaries]
    right_abs = [abs(p["assigned_truth"]["right_edge_minus_truth_right_pt"]) for p in primaries]
    both_abs = [max(a, b) for a, b in zip(left_abs, right_abs)]
    vertical_values = [p["vertical_staff_coverage_fraction"] for p in primaries]
    thresholds = [1.0, 2.0, 3.0, 5.0, 8.0]
    edge_counts = {
        f"abs_error_le_{int(t)}pt": {
            "left": sum(x <= t for x in left_abs),
            "right": sum(x <= t for x in right_abs),
            "both": sum(x <= t for x in both_abs),
        } for t in thresholds
    }
    weird_primary = [
        {
            "measure_id": m["measure_id"], "raw_row_id": m["primary_raw_row_id"],
            "coverage_fraction": m["primary_coverage_fraction_of_truth_width"],
            "iou_x": m["primary_iou_x"],
            "left_edge_error_pt": m["primary_left_edge_error_pt"],
            "right_edge_error_pt": m["primary_right_edge_error_pt"],
        }
        for m in measures_out
        if m["has_any_raw_overlap"] and (
            m["primary_coverage_fraction_of_truth_width"] < 0.5
            or m["primary_iou_x"] < 0.75
            or m["primary_coverage_fraction_of_truth_width"] < 0.9
        )
    ]

    outside_ids = [r["raw_row_id"] for r in outside]
    duplicate_ids = [r["raw_row_id"] for r in extra_duplicate_rows]
    empty_rows = [r for r in raw_rows
                  if r["truth_note_columns_inside_raw_x"] == 0
                  and r["truth_rest_glyphs_inside_raw_x"] == 0]
    cross_any = [r for r in raw_rows if r["horizontal_overlap_measure_count"] > 1]
    cross_ge1 = [r for r in raw_rows if r["second_best_measure_overlap_pt"] >= 1.0]
    cross_sorted = sorted(cross_any, key=lambda r: -r["second_best_measure_overlap_pt"])[:12]

    # Per-system accounting.
    per_system = []
    for key in sorted(truth_by):
        ts = truth_by[key]
        rr = [r for r in raw_rows if r["_key"] == key]
        mids = [m["measure_id"] for m in ts["measures"]]
        missing_here = [mid for mid in mids if mid not in primary_by_measure]
        duplicates_here = [r["raw_row_id"] for r in extra_duplicate_rows if r["_key"] == key]
        outside_here = [r["raw_row_id"] for r in outside if r["_key"] == key]
        per_system.append({
            "page": key[0], "system": key[1],
            "truth_measures": len(mids), "raw_measure_rows": len(rr),
            "raw_minus_truth_count": len(rr) - len(mids),
            "truth_measures_with_any_raw_overlap": sum(mid in by_assigned for mid in mids),
            "missing_truth_measure_ids": missing_here,
            "extra_duplicate_or_fragment_raw_ids": duplicates_here,
            "outside_all_truth_measure_raw_ids": outside_here,
            "has_any_mismatch": bool(missing_here or duplicates_here or outside_here
                                     or len(rr) != len(mids)),
        })

    # D-054 false barline relation (diagnostic only, existing defect root).
    d054_false = []
    for s in v21a["per_system"]:
        truth_groups = [float(x) for x in s.get("truth_boundary_group_min_x_pt", [])]
        for x in s.get("raw_barline_centers_pt_all", []):
            x = float(x)
            if not any(abs(x - y) <= 8.0 for y in truth_groups):
                d054_false.append({"page": s["page"], "system": s["system"], "x_pt": r4(x)})
    d054_related = []
    for f in d054_false:
        for raw in raw_rows:
            if (raw["page"], raw["system"]) != (f["page"], f["system"]):
                continue
            dleft = abs(raw["raw_bbox_pdf_pt"][0] - f["x_pt"])
            dright = abs(raw["raw_bbox_pdf_pt"][2] - f["x_pt"])
            if min(dleft, dright) <= 2.5:
                d054_related.append({
                    "false_barline_x_pt": f["x_pt"], "raw_row_id": raw["raw_row_id"],
                    "raw_box_x_pt": [raw["raw_bbox_pdf_pt"][0], raw["raw_bbox_pdf_pt"][2]],
                    "left_edge_distance_pt": r4(dleft), "right_edge_distance_pt": r4(dright),
                    "nearer_edge": "left" if dleft <= dright else "right",
                    "assigned_measure_id": raw["assigned_measure_id"],
                    "frame_status": raw["frame_status"], "raw_conf": raw["raw_conf"],
                })

    # Clean internal key before serialization.
    for r in raw_rows:
        r.pop("_key", None)
    systems_count_mismatch = [s for s in per_system if s["raw_minus_truth_count"] != 0]
    systems_any_mismatch = [s for s in per_system if s["has_any_mismatch"]]
    summary = {
        "systems": len(truth_by),
        "truth_measures": len(measures_out),
        "raw_measure_rows": len(raw_rows),
        "raw_rows_with_any_attrs": sum(r["has_attrs"] for r in raw_rows),
        "systems_raw_count_equals_truth_count": len(per_system) - len(systems_count_mismatch),
        "systems_raw_count_differs_from_truth_count": len(systems_count_mismatch),
        "count_mismatch_systems": [
            {"page": s["page"], "system": s["system"], "truth": s["truth_measures"],
             "raw": s["raw_measure_rows"], "delta": s["raw_minus_truth_count"]}
            for s in systems_count_mismatch
        ],
        "systems_with_any_missing_duplicate_or_outside": len(systems_any_mismatch),
        "truth_measures_with_any_raw_overlap": len(primaries),
        "truth_measures_missing_any_raw_overlap": len(missing_measures),
        "missing_measure_ids": missing_measures,
        "outside_all_truth_measure_raw_rows": len(outside_ids),
        "outside_all_truth_raw_ids": outside_ids,
        "extra_duplicate_or_fragment_raw_rows": len(duplicate_ids),
        "extra_duplicate_or_fragment_raw_ids": duplicate_ids,
        "total_extra_duplicate_or_outside_raw_rows": len(duplicate_ids) + len(outside_ids),
        "raw_rows_with_zero_truth_note_columns_and_zero_rest_glyphs": len(empty_rows),
        "empty_raw_row_ids": [r["raw_row_id"] for r in empty_rows],
        "are_all_empty_raw_rows_outside_all_truth_measures": all(r["assigned_measure_id"] is None for r in empty_rows),
        "primary_coverage_histogram": histogram(coverage_values, COVERAGE_BINS),
        "primary_iou_histogram": histogram(iou_values, COVERAGE_BINS),
        "primary_coverage_of_truth_range": stats(coverage_values),
        "primary_iou_range": stats(iou_values),
        "primary_vertical_staff_coverage_range": stats(vertical_values),
        "primary_vertical_staff_coverage_lt_0_9_count": sum(v < 0.9 for v in vertical_values),
        "primary_left_edge_abs_error_range_pt": stats(left_abs),
        "primary_right_edge_abs_error_range_pt": stats(right_abs),
        "primary_both_edge_abs_error_range_pt": stats(both_abs),
        "primary_edge_abs_error_counts": edge_counts,
        "primary_boxes_with_coverage_lt_0_9_or_iou_lt_0_75": len(weird_primary),
        "worst_primary_boxes": weird_primary,
        "raw_boxes_overlapping_more_than_one_truth_measure": len(cross_any),
        "raw_boxes_overlapping_second_truth_measure_by_at_least_1pt": len(cross_ge1),
        "largest_second_measure_overlap_pt": r4(max(r["second_best_measure_overlap_pt"] for r in raw_rows)),
        "top_cross_boundary_examples": [
            {"raw_row_id": r["raw_row_id"], "raw_conf": r["raw_conf"],
             "assigned_measure_id": r["assigned_measure_id"],
             "second_measure_overlap_pt": r["second_best_measure_overlap_pt"],
             "raw_box_x_pt": [r["raw_bbox_pdf_pt"][0], r["raw_bbox_pdf_pt"][2]],
             "frame_status": r["frame_status"]}
            for r in cross_sorted
        ],
        "d054_known_false_barline_x_pt": d054_false,
        "d054_related_raw_measure_boxes_within_2_5pt_edge": d054_related,
        "d054_related_box_count": len(d054_related),
        "d054_related_extra_fragment_count": sum(
            x["frame_status"] != "primary_for_assigned_truth_measure" for x in d054_related),
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 audit of all 151 raw measure boxes against v35 independent "
            "measure intervals (v21 vector-barline groups + PDF staff extents) on six "
            "already-seen Sor pages."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.resolve().relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "v21_audit": str(args.v21_audit.resolve().relative_to(REPO)),
            "v21_audit_sha256": sha(args.v21_audit),
            "v26_audit": str(args.v26_audit.resolve().relative_to(REPO)),
            "v26_audit_sha256": sha(args.v26_audit),
            "v35_truth": str(args.truth.resolve().relative_to(REPO)),
            "v35_truth_sha256": sha(args.truth),
        },
        "method": {
            "assignment": (
                "Raw measure box converted to PDF pt (x/4; y=(raw-y_top)/4). For each box, the "
                "same-system truth interval with maximum positive horizontal overlap is its "
                "assigned measure; zero overlap means outside all."
            ),
            "primary": (
                "For each assigned truth measure choose one primary raw box by maximum x-interval "
                "IoU, then overlap, then lower raw index. Other overlapping raw boxes are extra "
                "duplicate/fragment candidates. A truth measure with no positive-overlap raw is missing."
            ),
            "geometry_metrics": (
                "coverage_of_truth = horizontal intersection / truth interval width; IoU_x uses "
                "raw horizontal interval and truth interval; edge error = raw x edge minus truth x edge; "
                "vertical coverage = raw y overlap / 20-pt staff band. No confidence threshold is applied."
            ),
            "cross_boundary_and_empty": (
                "Count positive overlap against >1 true intervals; second-best overlap also counted. "
                "A raw box is empty for this audit when no v23 visible note-column or rest-glyph x lies "
                "inside raw x on its system."
            ),
            "d054_relation": (
                "False raw barline x reconstructed from v21 audit rows whose raw centers do not fall "
                "within 8 pt of a vector boundary group. A raw measure box is related if one of its x "
                "edges lies within 2.5 pt of such a known D-054 false barline x. Diagnostic only; root "
                "cause remains D-054."
            ),
        },
        "summary": summary,
        "raw_measure_rows": raw_rows,
        "truth_measure_assignments": measures_out,
        "per_system": per_system,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "Truth is x geometry from vector barlines/staff rules + visible event x from v23; no printed measure numbers/duration/voice/tick are solved.",
            "The 8 opening-barline measures use v23 opening-boundary semantics; 27 open-left intervals use PDF staff-left extent as geometric substitute. Multi-stroke boundary geometry retains v23 representative x.",
            "IoU/coverage/edge thresholds are descriptive buckets only; no raw confidence gate, detector or bridge threshold was changed.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, threshold, bridge, contract, model or product code was written.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "out": str(args.out),
        "truth_measures": summary["truth_measures"],
        "raw_rows": summary["raw_measure_rows"],
        "truth_with_any_raw_overlap": summary["truth_measures_with_any_raw_overlap"],
        "missing": summary["truth_measures_missing_any_raw_overlap"],
        "outside": summary["outside_all_truth_measure_raw_rows"],
        "extra_duplicates": summary["extra_duplicate_or_fragment_raw_rows"],
        "zero_event_raw_boxes": summary["raw_rows_with_zero_truth_note_columns_and_zero_rest_glyphs"],
        "count_mismatch_systems": summary["systems_raw_count_differs_from_truth_count"],
        "systems_any_mismatch": summary["systems_with_any_missing_duplicate_or_outside"],
        "primary_coverage_hist": summary["primary_coverage_histogram"],
        "primary_iou_hist": summary["primary_iou_histogram"],
        "cross>1": summary["raw_boxes_overlapping_more_than_one_truth_measure"],
        "cross_second>=1": summary["raw_boxes_overlapping_second_truth_measure_by_at_least_1pt"],
        "d054_related_boxes": summary["d054_related_box_count"],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
