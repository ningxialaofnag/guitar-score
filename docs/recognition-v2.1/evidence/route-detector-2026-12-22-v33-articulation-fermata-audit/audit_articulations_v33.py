#!/usr/bin/env python3
"""Reconcile raw artic_acc/artic_stacciss/artic_ten/fermata rows with v33 PDF truth."""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import math
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
V26 = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
TRUTH = HERE / "sor-articulation-vector-truth-v33.json"
SCHEMA = "guitar-score.recognition.v33.articulation-vector-audit/1"
SCALE = 4.0
TARGET = ("artic_acc", "artic_stacciss", "artic_ten", "fermata")


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def interval_overlap(a0: float, a1: float, b0: float, b1: float) -> float:
    return max(0.0, min(a1, b1) - max(a0, b0))


def iou(a: list[float], b: list[float]) -> float:
    inter = interval_overlap(a[0], a[2], b[0], b[2]) * interval_overlap(a[1], a[3], b[1], b[3])
    union = ((a[2] - a[0]) * (a[3] - a[1])
             + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def stats(values: list[float]) -> dict:
    return {"count": len(values), "min": r4(min(values)) if values else None,
            "max": r4(max(values)) if values else None}


def origin_in_box(box: list[float], origin: list[float], tol: float) -> bool:
    return (box[0] - tol <= origin[0] <= box[2] + tol
            and box[1] - tol <= origin[1] <= box[3] + tol)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v26-audit", type=Path, default=V26)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "articulation-vector-audit-v33.json")
    args = ap.parse_args()
    snap = load(args.snapshot)
    v26 = load(args.v26_audit)
    truth = load(args.truth)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 schema")
    if truth.get("schema") != "guitar-score.recognition.v33.articulation-vector-truth/1":
        raise SystemExit("wrong v33 truth schema")
    tops = {
        (int(x["page"]), int(x["system"])): int(x["coordinate_top_px"])
        for x in v26["per_system"]
    }
    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    if set(tops) != set(snap_by) or len(snap_by) != 35:
        raise SystemExit("system sets differ")

    def raw_base(key: tuple[int, int], di: int, d: dict) -> dict:
        top = tops[key]
        x0, y0, x1, y1 = map(float, d["xyxy"])
        return {
            "page": key[0], "system": key[1], "system_detection_index": di,
            "raw_row_id": f"p{key[0]:03d}-s{key[1]:02d}-det-{di:04d}",
            "raw_cls": d["cls"], "raw_conf": d["conf"], "raw_xyxy": d["xyxy"],
            "raw_bbox_pdf_pt": [r4(x0 / SCALE), r4((y0 - top) / SCALE),
                                r4(x1 / SCALE), r4((y1 - top) / SCALE)],
            "raw_attrs": d.get("attrs"), "has_attrs": bool(d.get("attrs")),
        }

    raw_by_cls = collections.defaultdict(list)
    for key in sorted(snap_by):
        for di, d in enumerate(snap_by[key]["detections"]):
            if d["cls"] in TARGET:
                raw_by_cls[d["cls"]].append(raw_base(key, di, d))
    if tuple(len(raw_by_cls[k]) for k in TARGET) != (12, 4, 1, 1):
        raise SystemExit(f"unexpected raw counts {dict((k, len(raw_by_cls[k])) for k in TARGET)}")

    # ------------------------------------------------------------- accent
    accent_matches = []
    used_accents = set()
    for raw in raw_by_cls["artic_acc"]:
        key = (raw["page"], raw["system"])
        rb = raw["raw_bbox_pdf_pt"]
        options = [
            a for a in truth["accent_glyphs"]
            if (int(a["page"]), int(a["system"])) == key
            and origin_in_box(rb, a["origin_pt"], 0.5)
        ]
        if len(options) != 1:
            raise SystemExit(f"accent match not unique at {raw['raw_row_id']}: {len(options)}")
        a = options[0]
        if a["accent_id"] in used_accents:
            raise SystemExit("accent matched twice")
        used_accents.add(a["accent_id"])
        accent_matches.append({
            **raw,
            "matched_accent_id": a["accent_id"],
            "printed_glyph_char": a["glyph_char"],
            "glyph_font": a["font"],
            "glyph_origin_pt": a["origin_pt"],
            "glyph_font_bbox_pt": a["glyph_font_bbox_pt"],
            "glyph_origin_inside_raw_box_0_5pt_tolerance": True,
            "origin_minus_raw_left_pt": r4(a["origin_pt"][0] - rb[0]),
            "origin_minus_raw_bottom_pt": r4(a["origin_pt"][1] - rb[3]),
            "classification": "printed_music_font_accent_greater_than_glyph",
        })
    accent_unmatched_raw = [r["raw_row_id"] for r in raw_by_cls["artic_acc"]
                            if not any(m["raw_row_id"] == r["raw_row_id"] for m in accent_matches)]
    accents_unmatched_truth = [a for a in truth["accent_glyphs"]
                              if a["accent_id"] not in used_accents]

    # ---------------------------------------------------------- stacciss
    stacc_matches = []
    used_ones = set()
    for raw in raw_by_cls["artic_stacciss"]:
        key = (raw["page"], raw["system"])
        rb = raw["raw_bbox_pdf_pt"]
        options = [
            o for o in truth["digit_one_glyphs"]
            if (int(o["page"]), int(o["system"])) == key
            and (rb[0] <= o["origin_pt"][0] <= rb[2]
                 and rb[1] <= o["origin_pt"][1] <= rb[3])
        ]
        if len(options) != 1:
            raise SystemExit(f"digit-one match not unique at {raw['raw_row_id']}: {len(options)}")
        o = options[0]
        if o["digit_one_id"] in used_ones:
            raise SystemExit("digit-one glyph matched twice")
        used_ones.add(o["digit_one_id"])
        stacc_matches.append({
            **raw,
            "matched_digit_one_id": o["digit_one_id"],
            "printed_glyph_char": o["glyph_char"],
            "glyph_font": o["font"],
            "glyph_origin_pt": o["origin_pt"],
            "glyph_origin_inside_raw_box": True,
            "glyph_font_bbox_pt": o["glyph_font_bbox_pt"],
            "classification": "printed_digit_one_glyph_not_staccatissimo_wedge",
        })
    stacc_unmatched_raw = [r["raw_row_id"] for r in raw_by_cls["artic_stacciss"]
                           if not any(m["raw_row_id"] == r["raw_row_id"] for m in stacc_matches)]

    # --------------------------------------------------------------- ten
    ten_matches = []
    for raw in raw_by_cls["artic_ten"]:
        key = (raw["page"], raw["system"])
        rb = raw["raw_bbox_pdf_pt"]
        options = []
        for seg in truth["short_oblique_segments"]:
            if (int(seg["page"]), int(seg["system"])) != key:
                continue
            p0, p1 = seg["endpoints_pt"]
            if all(rb[0] - 0.5 <= p[0] <= rb[2] + 0.5 and rb[1] - 0.5 <= p[1] <= rb[3] + 0.5
                   for p in (p0, p1)):
                options.append(seg)
        if len(options) != 1:
            raise SystemExit(f"short-oblique match not unique at {raw['raw_row_id']}: {len(options)}")
        seg = options[0]
        p0, p1 = seg["endpoints_pt"]
        ten_matches.append({
            **raw,
            "matched_oblique_segment_id": seg["oblique_segment_id"],
            "drawing_index": seg["drawing_index"],
            "item_index": seg["item_index"],
            "endpoints_pt": seg["endpoints_pt"],
            "raw_box_contains_both_endpoints": True,
            "segment_length_pt": seg["length_pt"],
            "absolute_slope": seg["absolute_slope"],
            "signed_angle_deg": seg["signed_angle_deg"],
            "stroke_width_pt": seg["stroke_width_pt"],
            "classification": "short_oblique_straight_stroke_not_horizontal_tenuto",
        })
    if len(ten_matches) != 1:
        raise SystemExit("expected one matched tenuto candidate")

    # ----------------------------------------------------------- fermata
    fermata_matches = []
    used_circles = set()
    for raw in raw_by_cls["fermata"]:
        key = (raw["page"], raw["system"])
        rb = raw["raw_bbox_pdf_pt"]
        rc = [(rb[0] + rb[2]) / 2.0, (rb[1] + rb[3]) / 2.0]
        options = []
        for c in truth["circle_digit_annotations"]:
            if (int(c["page"]), int(c["system"])) != key:
                continue
            cx, cy = c["center_pt"]
            d = math.hypot(cx - rc[0], cy - rc[1])
            if d <= 1.0 and c["bbox_pt"][0] <= rc[0] <= c["bbox_pt"][2] and c["bbox_pt"][1] <= rc[1] <= c["bbox_pt"][3]:
                options.append((d, c))
        if len(options) != 1:
            raise SystemExit(f"circle-digit match not unique at {raw['raw_row_id']}: {len(options)}")
        d, c = options[0]
        used_circles.add(c["circle_digit_id"])
        digit = c["contained_digit"]
        fermata_matches.append({
            **raw,
            "matched_circle_digit_id": c["circle_digit_id"],
            "circle_bbox_pt": c["bbox_pt"],
            "circle_center_pt": c["center_pt"],
            "raw_box_center_pt": [r4(rc[0]), r4(rc[1])],
            "center_offset_pt": r4(d),
            "raw_box_contains_circle_center": True,
            "iou_raw_box_with_circle_bbox": r4(iou(rb, c["bbox_pt"])),
            "contained_digit_char": digit["char"],
            "contained_digit_font": digit["font"],
            "contained_digit_origin_pt": digit["origin_pt"],
            "raw_box_contains_digit_origin": (
                rb[0] <= digit["origin_pt"][0] <= rb[2]
                and rb[1] <= digit["origin_pt"][1] <= rb[3]
            ),
            "all_circle_digit_annotations_in_pdf": truth["counts"]["circle_digit_annotations"],
            "classification": "circle_digit_annotation_not_fermata_symbol",
        })
    if len(fermata_matches) != 1:
        raise SystemExit("expected one matched fermata candidate")

    all_classes = accent_matches + stacc_matches + ten_matches + fermata_matches
    summary = {
        "raw_rows_checked_total": len(all_classes),
        "raw_rows_by_class": {k: len(raw_by_cls[k]) for k in TARGET},
        "raw_rows_with_any_attrs": sum(r["has_attrs"] for r in all_classes),
        "accent": {
            "raw_rows": len(raw_by_cls["artic_acc"]),
            "raw_rows_matched_to_pdf_accent_glyph": len(accent_matches),
            "unmatched_raw_rows": len(accent_unmatched_raw),
            "truth_accent_glyphs_total": truth["counts"]["music_font_accent_greater_than_glyphs"],
            "truth_accent_glyphs_without_raw": len(accents_unmatched_truth),
            "raw_conf_range": [min(r["raw_conf"] for r in accent_matches),
                               max(r["raw_conf"] for r in accent_matches)],
            "origin_minus_raw_bottom_range_pt": stats(
                [m["origin_minus_raw_bottom_pt"] for m in accent_matches]),
            "origin_minus_raw_left_range_pt": stats(
                [m["origin_minus_raw_left_pt"] for m in accent_matches]),
            "classification": "12/12 raw accent rows match printed Type3 '>' glyphs; PDF has exactly 12 such glyphs.",
        },
        "staccatissimo": {
            "raw_rows": len(raw_by_cls["artic_stacciss"]),
            "raw_rows_matched_to_printed_digit_one": len(stacc_matches),
            "unmatched_raw_rows": len(stacc_unmatched_raw),
            "distinct_digit_one_glyphs_matched": len(used_ones),
            "raw_conf_range": [min(r["raw_conf"] for r in stacc_matches),
                               max(r["raw_conf"] for r in stacc_matches)],
            "all_digit_one_glyphs_in_pdf_music_fonts": truth["counts"]["music_font_digit_one_glyphs"],
            "classification": "4/4 raw artic_stacciss rows match printed Type3 numeral '1' glyphs, not a wedge-shaped staccatissimo.",
        },
        "tenuto": {
            "raw_rows": len(raw_by_cls["artic_ten"]),
            "raw_rows_matched_to_short_oblique_vector": len(ten_matches),
            "all_short_oblique_segments_in_pdf": truth["counts"]["short_oblique_straight_segments"],
            "matched_length_pt": ten_matches[0]["segment_length_pt"],
            "matched_absolute_slope": ten_matches[0]["absolute_slope"],
            "matched_signed_angle_deg": ten_matches[0]["signed_angle_deg"],
            "raw_conf": ten_matches[0]["raw_conf"],
            "classification": "1/1 raw artic_ten row contains the only short nonhorizontal vector segment; not a horizontal tenuto stroke.",
        },
        "fermata": {
            "raw_rows": len(raw_by_cls["fermata"]),
            "raw_rows_matched_to_circle_digit_annotation": len(fermata_matches),
            "all_circle_digit_annotations_in_pdf": truth["counts"]["circle_digit_annotations"],
            "circle_digit_histogram": truth["counts"]["circle_digit_histogram"],
            "matched_contained_digit": fermata_matches[0]["contained_digit_char"],
            "matched_center_offset_pt": fermata_matches[0]["center_offset_pt"],
            "matched_iou_with_circle_bbox": fermata_matches[0]["iou_raw_box_with_circle_bbox"],
            "raw_conf": fermata_matches[0]["raw_conf"],
            "classification": "1/1 raw fermata row is centered on a closed circle stroke plus centered Type3 digit '4'; not a fermata arc.",
        },
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 audit of raw artic_acc / artic_stacciss / artic_ten / "
            "fermata rows against independent v33 PDF glyph/vector truth on six "
            "already-seen Sor pages."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.resolve().relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "v26_audit": str(args.v26_audit.resolve().relative_to(REPO)),
            "v26_audit_sha256": sha(args.v26_audit),
            "v33_truth": str(args.truth.resolve().relative_to(REPO)),
            "v33_truth_sha256": sha(args.truth),
        },
        "method": {
            "accent": "Same page/system raw box (0.5 pt tolerance) contains the origin of one Type3 '>' glyph; one-to-one.",
            "staccatissimo": "Same page/system raw box contains the origin of one Type3 '1' glyph; one-to-one.",
            "tenuto": "Same page/system short nonhorizontal 0.5-pt stroke segment has both endpoints inside raw box (+0.5 pt); unique; compare angle/geometry.",
            "fermata": "Same page/system raw center lies within one closed 0.5-pt two-cubic circle and circle center is within 1 pt; compare centered Type3 digit and bbox IoU. Geometry does not itself assign string-number semantics.",
        },
        "summary": summary,
        "raw_accent_rows": accent_matches,
        "raw_staccatissimo_rows": stacc_matches,
        "raw_tenuto_rows": ten_matches,
        "raw_fermata_rows": fermata_matches,
        "unmatched_raw_ids": {
            "artic_acc": accent_unmatched_raw,
            "artic_stacciss": stacc_unmatched_raw,
            "artic_ten": [],
            "fermata": [],
        },
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "Type3 glyph origins are anchored against raw boxes; page-point vs pixel geometry only, no Score/LineResult is produced.",
            "The 118 digit-one glyph inventory is typographic, not a claim that every occurrence is a confirmed finger assignment; no fingering semantic field is filled.",
            "The 23 circle-digit annotations are glyph/vector geometry; the audit does not claim every circle is a specific string instruction in the product.",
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
        "raw_rows": summary["raw_rows_checked_total"],
        "accent": [summary["accent"]["raw_rows_matched_to_pdf_accent_glyph"], summary["accent"]["truth_accent_glyphs_total"]],
        "staccatissimo_to_digit_one": [summary["staccatissimo"]["raw_rows_matched_to_printed_digit_one"], summary["staccatissimo"]["raw_rows"]],
        "tenuto_segment": [summary["tenuto"]["matched_absolute_slope"], summary["tenuto"]["matched_signed_angle_deg"]],
        "fermata_center_digit_iou": [summary["fermata"]["matched_contained_digit"], summary["fermata"]["matched_center_offset_pt"], summary["fermata"]["matched_iou_with_circle_bbox"]],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
