#!/usr/bin/env python3
"""Read-only reconciliation of remaining raw symbol rows against v31 PDF truth."""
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
V26 = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
TRUTH = HERE / "sor-remaining-symbols-truth-v31.json"
SCHEMA = "guitar-score.recognition.v31.remaining-symbols-audit/1"
SCALE = 4.0
TARGET = {"octave_8a", "spanEnd_tr", "spanEnd_tl", "ending_1", "ending_2"}


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def interval_overlap(a0: float, a1: float, b0: float, b1: float) -> float:
    return max(0.0, min(a1, b1) - max(a0, b0))


def iou(a: list[float], b: list[float]) -> float:
    ox = interval_overlap(a[0], a[2], b[0], b[2])
    oy = interval_overlap(a[1], a[3], b[1], b[3])
    inter = ox * oy
    union = ((a[2] - a[0]) * (a[3] - a[1])
             + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def contains_point(box: list[float], x: float, y: float) -> bool:
    return box[0] <= x <= box[2] and box[1] <= y <= box[3]


def stats(values: list[float]) -> dict:
    return {
        "count": len(values),
        "min": r4(min(values)) if values else None,
        "max": r4(max(values)) if values else None,
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v26-audit", type=Path, default=V26)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "remaining-symbols-audit-v31.json")
    args = ap.parse_args()
    snap = load(args.snapshot)
    v26 = load(args.v26_audit)
    truth = load(args.truth)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 audit schema")
    if truth.get("schema") != "guitar-score.recognition.v31.remaining-symbol-truth/1":
        raise SystemExit("wrong v31 truth schema")
    tops = {
        (int(x["page"]), int(x["system"])): int(x["coordinate_top_px"])
        for x in v26["per_system"]
    }
    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    if set(tops) != set(snap_by) or len(snap_by) != 35:
        raise SystemExit("system sets differ")

    def bbox_points(key: tuple[int, int], row: dict) -> list[float]:
        top = tops[key]
        x0, y0, x1, y1 = map(float, row["xyxy"])
        return [r4(x0 / SCALE), r4((y0 - top) / SCALE),
                r4(x1 / SCALE), r4((y1 - top) / SCALE)]

    def raw_base(key: tuple[int, int], di: int, d: dict) -> dict:
        return {
            "page": key[0],
            "system": key[1],
            "system_detection_index": di,
            "raw_row_id": f"p{key[0]:03d}-s{key[1]:02d}-det-{di:04d}",
            "raw_cls": d["cls"],
            "raw_conf": d["conf"],
            "raw_xyxy": d["xyxy"],
            "raw_bbox_pdf_pt": bbox_points(key, d),
            "raw_attrs": d.get("attrs"),
            "has_attrs": bool(d.get("attrs")),
        }

    raw_octave = []
    raw_span = []
    raw_ending = []
    for key in sorted(snap_by):
        for di, d in enumerate(snap_by[key]["detections"]):
            if d["cls"] == "octave_8a":
                raw_octave.append(raw_base(key, di, d))
            elif d["cls"] in ("spanEnd_tl", "spanEnd_tr"):
                raw_span.append(raw_base(key, di, d))
            elif d["cls"] in ("ending_1", "ending_2"):
                raw_ending.append(raw_base(key, di, d))
    if len(raw_octave) != 23 or len(raw_span) != 23 or len(raw_ending) != 2:
        raise SystemExit(
            f"unexpected raw counts {len(raw_octave)}/{len(raw_span)}/{len(raw_ending)}"
        )

    # ------------------------------------------------------------------ octave
    octave_matches = []
    used_barres = set()
    for raw in raw_octave:
        key = (raw["page"], raw["system"])
        rb = raw["raw_bbox_pdf_pt"]
        candidates = []
        for b in truth["barre_spans"]:
            if (int(b["page"]), int(b["system"])) != key:
                continue
            lx0, ly = map(float, b["horizontal_line_pt"][0])
            lx1 = float(b["horizontal_line_pt"][1][0])
            if not (rb[1] <= ly <= rb[3]):
                continue
            ox = interval_overlap(lx0, lx1, rb[0], rb[2])
            if ox <= 0:
                continue
            candidates.append((b, lx0, lx1, ly, ox))
        if len(candidates) != 1:
            raise SystemExit(
                f"octave match not unique at {raw['raw_row_id']}: {len(candidates)}"
            )
        b, lx0, lx1, ly, ox = candidates[0]
        bid = b["barre_id"]
        if bid in used_barres:
            raise SystemExit(f"barre matched by multiple octave rows: {bid}")
        used_barres.add(bid)
        length = lx1 - lx0
        raw_width = rb[2] - rb[0]
        label = b.get("roman_label")
        match = {
            **raw,
            "matched_barre_id": bid,
            "matched_system_truth": {"page": b["page"], "system": b["system"]},
            "barre_label_status": b["label_status"],
            "barre_label_text": label["text"] if label else None,
            "barre_line_pt": b["horizontal_line_pt"],
            "barre_has_right_hook": b["right_hook_pt"] is not None,
            "barre_bbox_pt": b["bbox_pt"],
            "barre_line_length_pt": r4(length),
            "barre_y_inside_raw_box": True,
            "horizontal_overlap_pt": r4(ox),
            "coverage_of_barre_horizontal_stroke": r4(ox / length),
            "raw_horizontal_span_on_barre_stroke": r4(ox / raw_width),
            "raw_box_contains_barre_start": rb[0] <= lx0 <= rb[2],
            "raw_box_contains_barre_end": rb[0] <= lx1 <= rb[2],
            "raw_box_contains_barre_right_hook_x": (
                b["right_hook_pt"] is not None
                and rb[0] <= b["right_hook_pt"][0][0] <= rb[2]
            ),
            "classification": "visible_barre_stroke_not_octave_abbreviation",
        }
        octave_matches.append(match)

    octave_unmatched_raw = [
        r["raw_row_id"] for r in raw_octave
        if not any(m["raw_row_id"] == r["raw_row_id"] for m in octave_matches)
    ]
    barre_unmatched = [
        {"barre_id": b["barre_id"], "page": b["page"], "system": b["system"],
         "label_status": b["label_status"],
         "roman_label_text": b["roman_label"]["text"] if b.get("roman_label") else None,
         "horizontal_line_pt": b["horizontal_line_pt"], "bbox_pt": b["bbox_pt"]}
        for b in truth["barre_spans"] if b["barre_id"] not in used_barres
    ]
    matched_label_counts = collections.Counter(m["barre_label_status"] for m in octave_matches)
    truth_label_counts = collections.Counter(b["label_status"] for b in truth["barre_spans"])
    oct_conf = [float(m["raw_conf"]) for m in octave_matches]

    # --------------------------------------------------------------- span ends
    truth_ep_by_id = {h["hook_endpoint_id"]: h for h in truth["hook_endpoints"]}
    used_endpoints = set()
    span_matches = []
    for raw in raw_span:
        key = (raw["page"], raw["system"])
        rb = raw["raw_bbox_pdf_pt"]
        expected_side = "left" if raw["raw_cls"] == "spanEnd_tl" else "right"
        candidates = []
        for h in truth["hook_endpoints"]:
            if (int(h["page"]), int(h["system"])) != key:
                continue
            if h["side"] != expected_side:
                continue
            p0, p1 = h["vertical_line_pt"]
            x = float(p0[0])
            y0, y1 = sorted([float(p0[1]), float(p1[1])])
            gap = max(0.0, rb[0] - x, x - rb[2])
            overlap = interval_overlap(y0, y1, rb[1], rb[3])
            if gap <= 1.0 and overlap > 0:
                candidates.append((h, x, y0, y1, gap, overlap))
        if len(candidates) != 1:
            raise SystemExit(
                f"spanEnd match not unique at {raw['raw_row_id']}: {len(candidates)}"
            )
        h, x, y0, y1, gap, overlap = candidates[0]
        hid = h["hook_endpoint_id"]
        if hid in used_endpoints:
            raise SystemExit(f"endpoint matched by multiple raw rows: {hid}")
        used_endpoints.add(hid)
        width = float(h["stroke_width_pt"])
        thin_bbox = [x - width / 2, y0, x + width / 2, y1]
        mid_x, mid_y = x, (y0 + y1) / 2.0
        match = {
            **raw,
            "matched_hook_endpoint_id": hid,
            "parent_type": h["parent_type"],
            "parent_id": h["parent_id"],
            "expected_side_from_raw_class": expected_side,
            "truth_side": h["side"],
            "vertical_line_pt": h["vertical_line_pt"],
            "stroke_width_pt": width,
            "horizontal_gap_to_vertical_hook_pt": r4(gap),
            "vertical_overlap_pt": r4(overlap),
            "vertical_coverage_of_hook": r4(overlap / (y1 - y0)),
            "raw_box_contains_hook_midpoint": contains_point(rb, mid_x, mid_y),
            "raw_box_covers_full_vertical_hook": (
                rb[0] <= x - width / 2 and rb[2] >= x + width / 2
                and rb[1] <= y0 and rb[3] >= y1
            ),
            "iou_with_thin_hook_bbox": r4(iou(rb, thin_bbox)),
            "classification": "visible_attached_vector_hook_endpoint",
        }
        span_matches.append(match)
    span_unmatched_raw = [
        r["raw_row_id"] for r in raw_span
        if not any(m["raw_row_id"] == r["raw_row_id"] for m in span_matches)
    ]
    endpoints_unmatched = [
        h for h in truth["hook_endpoints"] if h["hook_endpoint_id"] not in used_endpoints
    ]
    span_parent_counts = collections.Counter(m["parent_type"] for m in span_matches)
    span_class_counts = collections.Counter(m["raw_cls"] for m in span_matches)
    span_side_correct = sum(m["truth_side"] == m["expected_side_from_raw_class"] for m in span_matches)
    span_conf = [float(m["raw_conf"]) for m in span_matches]

    # ----------------------------------------------------------------- endings
    ending_matches = []
    used_labels = set()
    for raw in raw_ending:
        key = (raw["page"], raw["system"])
        want_number = 1 if raw["raw_cls"] == "ending_1" else 2
        options = [
            e for e in truth["ending_labels"]
            if (int(e["page"]), int(e["system"])) == key and int(e["number"]) == want_number
        ]
        if len(options) != 1:
            raise SystemExit(f"ending label match not unique for {raw['raw_row_id']}")
        e = options[0]
        if e["ending_label_id"] in used_labels:
            raise SystemExit("ending label matched twice")
        used_labels.add(e["ending_label_id"])
        rb = raw["raw_bbox_pdf_pt"]
        tb = e["span_bbox_pt"]
        inter = interval_overlap(rb[0], rb[2], tb[0], tb[2]) * interval_overlap(rb[1], rb[3], tb[1], tb[3])
        raw_area = (rb[2] - rb[0]) * (rb[3] - rb[1])
        truth_area = (tb[2] - tb[0]) * (tb[3] - tb[1])
        ending_matches.append({
            **raw,
            "matched_ending_label_id": e["ending_label_id"],
            "parent_volta_bracket_id": e["parent_volta_bracket_id"],
            "printed_label": e["text"],
            "printed_label_font": e["font"],
            "printed_label_bbox_pt": tb,
            "printed_label_origin_pt": e["origin_pt"],
            "iou_with_printed_text_span_bbox": r4(iou(rb, tb)),
            "raw_box_inside_printed_text_span_bbox": (
                rb[0] >= tb[0] and rb[1] >= tb[1] and rb[2] <= tb[2] and rb[3] <= tb[3]
            ),
            "raw_box_fraction_inside_text_span_bbox": r4(inter / raw_area),
            "intersection_fraction_of_text_span_bbox": r4(inter / truth_area),
            "classification": "printed_ending_label_text",
        })
    ending_unmatched_raw = [
        r["raw_row_id"] for r in raw_ending
        if not any(m["raw_row_id"] == r["raw_row_id"] for m in ending_matches)
    ]
    labels_unmatched = [
        e["ending_label_id"] for e in truth["ending_labels"]
        if e["ending_label_id"] not in used_labels
    ]

    # ------------------------------------------------------------- summary
    summary = {
        "raw_rows_checked_total": len(raw_octave) + len(raw_span) + len(raw_ending),
        "raw_rows_by_class": dict(sorted(collections.Counter(
            [r["raw_cls"] for r in raw_octave + raw_span + raw_ending]
        ).items())),
        "raw_rows_with_any_attrs": sum(
            r["has_attrs"] for r in raw_octave + raw_span + raw_ending
        ),
        "octave": {
            "raw_rows": len(raw_octave),
            "matched_to_visible_barre_stroke": len(octave_matches),
            "unmatched_raw_rows": len(octave_unmatched_raw),
            "raw_conf_range": [min(oct_conf), max(oct_conf)],
            "matched_rows_conf_ge_0_5": sum(c >= 0.5 for c in oct_conf),
            "matched_rows_conf_ge_0_85": sum(c >= 0.85 for c in oct_conf),
            "matched_by_barre_label_status": dict(sorted(matched_label_counts.items())),
            "truth_barre_spans_total": len(truth["barre_spans"]),
            "truth_barre_spans_with_a_raw_octave_row": len(used_barres),
            "truth_barre_spans_without_any_raw_octave_row": len(barre_unmatched),
            "truth_barre_label_status": dict(sorted(truth_label_counts.items())),
            "barre_horizontal_coverage_range": stats(
                [m["coverage_of_barre_horizontal_stroke"] for m in octave_matches]
            ),
            "raw_horizontal_span_on_barre_range": stats(
                [m["raw_horizontal_span_on_barre_stroke"] for m in octave_matches]
            ),
            "raw_boxes_containing_barre_start": sum(
                m["raw_box_contains_barre_start"] for m in octave_matches
            ),
            "raw_boxes_containing_barre_end": sum(
                m["raw_box_contains_barre_end"] for m in octave_matches
            ),
            "independent_octave_abbreviation_text_spans": truth["counts"]["octave_abbreviation_text_spans"],
            "independent_octave_abbreviation_text_hits": truth["octave_abbreviation_text_hits"],
            "rows_supported_as_octave_8a": 0,
            "unmatched_truth_barre_spans": barre_unmatched,
        },
        "span_end": {
            "raw_rows": len(raw_span),
            "raw_rows_by_class": dict(sorted(span_class_counts.items())),
            "matched_visible_hook_endpoints": len(span_matches),
            "unmatched_raw_rows": len(span_unmatched_raw),
            "matched_by_parent_type": dict(sorted(span_parent_counts.items())),
            "raw_side_matches_truth_endpoint_side": span_side_correct,
            "raw_conf_range": [min(span_conf), max(span_conf)],
            "horizontal_gap_range_pt": stats(
                [m["horizontal_gap_to_vertical_hook_pt"] for m in span_matches]
            ),
            "vertical_coverage_range": stats(
                [m["vertical_coverage_of_hook"] for m in span_matches]
            ),
            "raw_boxes_containing_hook_midpoint": sum(
                m["raw_box_contains_hook_midpoint"] for m in span_matches
            ),
            "raw_boxes_covering_full_vertical_hook": sum(
                m["raw_box_covers_full_vertical_hook"] for m in span_matches
            ),
            "truth_hook_endpoints_total": len(truth["hook_endpoints"]),
            "truth_hook_endpoints_without_raw_row": len(endpoints_unmatched),
            "raw_rows_with_parent_type_or_id_field": 0,
            "distinct_parent_types_mixed_without_raw_link": len(span_parent_counts),
        },
        "ending": {
            "raw_rows": len(raw_ending),
            "matched_printed_text_labels": len(ending_matches),
            "unmatched_raw_rows": len(ending_unmatched_raw),
            "truth_labels_without_raw_row": len(labels_unmatched),
            "raw_conf_by_class": {
                m["raw_cls"]: m["raw_conf"] for m in sorted(ending_matches, key=lambda x: x["raw_cls"])
            },
            "iou_with_span_bbox_range": stats(
                [m["iou_with_printed_text_span_bbox"] for m in ending_matches]
            ),
            "rows_inside_printed_span_bbox": sum(
                m["raw_box_inside_printed_text_span_bbox"] for m in ending_matches
            ),
            "printed_volta_brackets": truth["counts"]["volta_ending_brackets_total"],
            "raw_rows_with_parent_link_field": 0,
        },
        "independent_truth_available": {
            "barre_spans": len(truth["barre_spans"]),
            "tuplet_brackets": len(truth["tuplet_brackets"]),
            "volta_ending_brackets": len(truth["volta_brackets"]),
            "ending_text_labels": len(truth["ending_labels"]),
            "attached_vector_hook_endpoints": len(truth["hook_endpoints"]),
        },
        "not_established_by_this_audit": [
            "No valid octave-8a displacement indication is established; all 23 raw octave_8a rows geometrically match visible dashed barre strokes.",
            "The three unlabelled barre strokes have no local Roman numeral; fret-number inheritance across systems is not asserted.",
            "No raw parent id/type exists on spanEnd rows; grouping a tuplet/volta bracket or assigning its semantics needs external geometry or a future contract, not the raw class alone.",
            "Tuplet bracket geometry does not establish ratio, onset/duration, voice or tick.",
            "Volta 1./2. labels and brackets do not establish playback order/repeat count; barre indications do not establish duration.",
            "No LineResult/Score/MusicXML/AcceptedPage/evidence pack, accuracy rate or product acceptance was produced.",
        ],
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 audit of the remaining raw octave_8a / spanEnd_tr / "
            "spanEnd_tl / ending_1 / ending_2 candidates against independent v31 "
            "PDF vector/text geometry on six already-seen Sor pages."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.resolve().relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "v26_audit": str(args.v26_audit.resolve().relative_to(REPO)),
            "v26_audit_sha256": sha(args.v26_audit),
            "v31_truth": str(args.truth.resolve().relative_to(REPO)),
            "v31_truth_sha256": sha(args.truth),
        },
        "method": {
            "octave": (
                "Same page/system raw octave_8a box must contain the dashed barre "
                "stroke's y coordinate and have positive x overlap with that horizontal "
                "stroke. Each raw row and each barre stroke can match at most once. "
                "Coverage/fractions are reported; no confidence threshold is used."
            ),
            "span_end": (
                "spanEnd_tl requires a visible left vertical hook and spanEnd_tr a right "
                "vertical hook in the same page/system, with raw-box horizontal gap to "
                "the hook x <=1 pt and positive vertical overlap. Each raw row and truth "
                "hook can match at most once. Matches all mixed visible parent types."
            ),
            "ending": (
                "Same page/system ending_1/2 requires the corresponding printed Times "
                "'1.'/'2.' span. IoU/containment are measured against the font-advance "
                "span bbox; it is not an ink-outline or product-score comparison."
            ),
        },
        "summary": summary,
        "raw_octave_rows": octave_matches,
        "raw_span_end_rows": span_matches,
        "raw_ending_rows": ending_matches,
        "unmatched_raw_ids": {
            "octave_8a": octave_unmatched_raw,
            "spanEnd_tl_tr": span_unmatched_raw,
            "ending": ending_unmatched_raw,
        },
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "Raw rows are candidate boxes, not product LineResult fields; PDF matching geometry is independent of raw rows.",
            "The source PDF is the same already-seen clean six-page slice, not a new scanned or unseen sample.",
            "Font-advance span bbox for ending labels is not a pixel-ink bbox; no sub-glyph cutoff defect is asserted from it.",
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
        "raw_rows_checked": summary["raw_rows_checked_total"],
        "octave_matches": summary["octave"]["matched_to_visible_barre_stroke"],
        "octave_unmatched_truth_barre": summary["octave"]["truth_barre_spans_without_any_raw_octave_row"],
        "octave_coverage_range": [
            summary["octave"]["barre_horizontal_coverage_range"]["min"],
            summary["octave"]["barre_horizontal_coverage_range"]["max"],
        ],
        "span_matches": summary["span_end"]["matched_visible_hook_endpoints"],
        "span_by_parent": summary["span_end"]["matched_by_parent_type"],
        "ending_matches": summary["ending"]["matched_printed_text_labels"],
        "ending_iou": [
            summary["ending"]["iou_with_span_bbox_range"]["min"],
            summary["ending"]["iou_with_span_bbox_range"]["max"],
        ],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
