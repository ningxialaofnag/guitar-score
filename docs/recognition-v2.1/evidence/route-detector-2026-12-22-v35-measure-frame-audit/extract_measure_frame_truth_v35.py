#!/usr/bin/env python3
"""Extract independent staff extents and normalize v23 physical measure frames."""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path

import fitz

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V21_TRUTH = EV / "route-detector-2026-12-22-v21-measure-boundary-audit/sor-measure-truth.json"
V22_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V23_TRUTH = EV / "route-detector-2026-12-22-v23-notation-marks-audit/measure-event-columns-v23.json"
SCHEMA = "guitar-score.recognition.v35.measure-frame-truth/1"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, default=Path("/tmp/v12-sor-final-src.pdf"))
    ap.add_argument("--v21-truth", type=Path, default=V21_TRUTH)
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--v23-truth", type=Path, default=V23_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "sor-measure-frame-truth-v35.json")
    args = ap.parse_args()
    v21 = json.loads(args.v21_truth.read_text())
    v22 = json.loads(args.v22_truth.read_text())
    v23 = json.loads(args.v23_truth.read_text())
    if v21.get("schema") != "guitar-score.recognition.v21.measure-truth/1":
        raise SystemExit("wrong v21 truth schema")
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if v23.get("schema") != "guitar-score.recognition.v23.measure-event-columns/1":
        raise SystemExit("wrong v23 truth schema")
    pdf = fitz.open(args.pdf)
    if len(pdf) != 6:
        raise SystemExit("expected six-page Sor PDF")
    v22_by = {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}
    v23_by = {(int(s["page"]), int(s["system"])): s for s in v23["systems"]}
    if set(v22_by) != set(v23_by) or len(v22_by) != 35:
        raise SystemExit("v22/v23 system sets differ")

    systems_out = []
    for key in sorted(v23_by):
        page_no, sysno = key
        page = pdf[page_no - 1]
        top = float(v22_by[key]["staff_top_pt"])
        bottom = float(v22_by[key]["staff_bottom_pt"])
        staff_hits = []
        for di, drawing in enumerate(page.get_drawings()):
            if drawing.get("type") != "s" or abs(float(drawing.get("width") or 0.0) - 0.25) > 1e-6:
                continue
            items = drawing.get("items", [])
            if len(items) != 5 or not all(it[0] == "l" for it in items):
                continue
            ys = sorted(float(it[1].y) for it in items)
            xs0 = min(min(float(it[1].x), float(it[2].x)) for it in items)
            xs1 = max(max(float(it[1].x), float(it[2].x)) for it in items)
            if abs(ys[0] - top) <= 0.01 and abs(ys[-1] - bottom) <= 0.01:
                staff_hits.append((di, xs0, xs1, ys))
        if len(staff_hits) != 1:
            raise SystemExit(f"expected one staff-line drawing for {key}, got {len(staff_hits)}")
        di, staff_x0, staff_x1, ys = staff_hits[0]
        s23 = v23_by[key]
        measures = []
        for m in s23["measures"]:
            left = m.get("left_boundary_x_pt")
            right = float(m["right_boundary_x_pt"])
            if left is None:
                left_x = staff_x0
                left_source = "staff_horizontal_rule_left_substitute_for_open_v23_interval"
            else:
                left_x = float(left)
                left_source = "v23_left_boundary_x_pt"
            note_cols = [
                float(e["column_x_pt"]) for e in m.get("events", [])
                if e.get("event_kind") == "note_column"
            ]
            rests = [
                float(e["x_pt"]) for e in m.get("events", [])
                if e.get("event_kind") == "rest_glyph"
            ]
            measures.append({
                "measure_id": f"p{page_no:03d}-s{sysno:02d}-m{int(m['measure_index_in_system_0based']):02d}",
                "measure_index_in_system_0based": int(m["measure_index_in_system_0based"]),
                "left_boundary_x_pt": r4(left_x),
                "right_boundary_x_pt": r4(right),
                "width_pt": r4(right - left_x),
                "left_source": left_source,
                "interval_rule": m.get("interval_rule"),
                "note_column_x_pt": [r4(x) for x in note_cols],
                "rest_glyph_x_pt": [r4(x) for x in rests],
                "note_columns_count": len(note_cols),
                "rest_glyphs_count": len(rests),
            })
        if len(measures) != int(s23["measure_count"]):
            raise SystemExit(f"measure count mismatch {key}")
        systems_out.append({
            "page": page_no,
            "system": sysno,
            "staff_top_pt": r4(top),
            "staff_bottom_pt": r4(bottom),
            "staff_line_drawing_index": di,
            "staff_line_x_min_pt": r4(staff_x0),
            "staff_line_x_max_pt": r4(staff_x1),
            "staff_line_y_pt": [r4(y) for y in ys],
            "first_group_is_opening_system_barline": bool(s23["first_group_is_opening_system_barline"]),
            "barline_group_representative_x_pt": [r4(x) for x in s23["barline_group_representative_x_pt"]],
            "truth_barline_groups": int(s23["truth_barline_groups"]),
            "truth_vertical_barline_strokes": int(s23["truth_vertical_barline_strokes"]),
            "measure_count": len(measures),
            "measures": measures,
        })

    all_measures = [m for s in systems_out for m in s["measures"]]
    counts = {
        "systems": len(systems_out),
        "measures": len(all_measures),
        "systems_with_opening_system_barline": sum(
            s["first_group_is_opening_system_barline"] for s in systems_out),
        "truth_barline_groups": sum(s["truth_barline_groups"] for s in systems_out),
        "truth_vertical_barline_strokes": sum(s["truth_vertical_barline_strokes"] for s in systems_out),
        "open_left_intervals_substituted_by_staff_left": sum(
            m["left_source"] == "staff_horizontal_rule_left_substitute_for_open_v23_interval"
            for m in all_measures
        ),
        "measures_with_zero_note_columns": sum(m["note_columns_count"] == 0 for m in all_measures),
        "measures_with_zero_events": sum(m["note_columns_count"] + m["rest_glyphs_count"] == 0 for m in all_measures),
        "note_columns_total": sum(m["note_columns_count"] for m in all_measures),
        "rest_glyphs_total": sum(m["rest_glyphs_count"] for m in all_measures),
    }
    if (counts["systems"], counts["measures"], counts["truth_barline_groups"]) != (35, 151, 159):
        raise SystemExit(f"unexpected v35 truth counts: {counts}")
    if counts["note_columns_total"] != 629 or counts["rest_glyphs_total"] != 85:
        raise SystemExit("v23 event totals changed")
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only normalized physical-measure geometry for the six already-seen "
            "Sor pages: PDF staff horizontal extents + v21/v23 vector-barline physical "
            "interval boundaries + v23 visible event x positions. Not a Score/LineResult."
        ),
        "inputs": {
            "pdf": str(args.pdf), "pdf_sha256": sha(args.pdf),
            "v21_truth": str(args.v21_truth.resolve()), "v21_truth_sha256": sha(args.v21_truth),
            "v22_truth": str(args.v22_truth.resolve()), "v22_truth_sha256": sha(args.v22_truth),
            "v23_truth": str(args.v23_truth.resolve()), "v23_truth_sha256": sha(args.v23_truth),
        },
        "method": {
            "staff_extent": "One non-dashed 0.25-pt five-horizontal-line drawing matching v22 staff_top/bottom; x min/max is the visible staff rule extent.",
            "measure_intervals": "Each v23 physical measure with non-null left uses it; null-left (open before first closing barline) uses the staff rule left as a geometric substitute for measuring boxes. Right is v23 vector-boundary representative. Raw bars never shape the truth.",
            "event_x": "Copied from v23 truth note_column column_x_pt and rest_glyph x_pt for zero-event box diagnosis; no new detection.",
        },
        "counts": counts,
        "systems": systems_out,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "The measure interval truth is vector barline x + staff rule extent; it does not prove printed measure numbers, durations, voice or tick.",
            "For 8 opening-barline systems and 2 multi-stroke boundary groups the representative/outer geometry follows v23/v21; no new musical boundary is invented.",
            "Raw-confidence comparison or threshold suggestions are diagnostic only and do not change detector or bridge.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, threshold, bridge, contract, model or product code is written.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"out": str(args.out), "counts": counts}, ensure_ascii=False))


if __name__ == "__main__":
    main()
