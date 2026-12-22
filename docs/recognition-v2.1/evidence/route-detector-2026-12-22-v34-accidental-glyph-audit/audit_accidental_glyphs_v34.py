#!/usr/bin/env python3
"""Read-only one-to-one audit of raw accid_* rows against v34 inline legal glyphs."""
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
TRUTH = HERE / "sor-accidental-glyph-truth-v34.json"
SCHEMA = "guitar-score.recognition.v34.accidental-glyph-audit/1"
SCALE = 4.0
RAW_KIND = {
    "accid_sharp": "sharp",
    "accid_natural": "natural",
    "accid_flat": "flat",
    "accid_dsharp": "double_sharp_x",
}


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
    union = ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def stats(values: list[float]) -> dict:
    return {"count": len(values), "min": r4(min(values)) if values else None,
            "max": r4(max(values)) if values else None}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v26-audit", type=Path, default=V26)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "accidental-glyph-audit-v34.json")
    args = ap.parse_args()
    snap = load(args.snapshot)
    v26 = load(args.v26_audit)
    truth = load(args.truth)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 schema")
    if truth.get("schema") != "guitar-score.recognition.v34.accidental-glyph-truth/1":
        raise SystemExit("wrong v34 truth schema")
    tops = {(int(x["page"]), int(x["system"])): int(x["coordinate_top_px"]) for x in v26["per_system"]}
    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    if set(tops) != set(snap_by) or len(snap_by) != 35:
        raise SystemExit("system sets differ")
    inline = [g for g in truth["accidental_like_glyphs"] if g["context"] == "inline_note_area_glyph"]
    if len(inline) != 71:
        raise SystemExit("unexpected inline count")

    raw_rows = []
    for key in sorted(snap_by):
        top = tops[key]
        for di, d in enumerate(snap_by[key]["detections"]):
            if d["cls"] not in RAW_KIND:
                continue
            x0, y0, x1, y1 = map(float, d["xyxy"])
            raw_rows.append({
                "page": key[0], "system": key[1], "system_detection_index": di,
                "raw_row_id": f"p{key[0]:03d}-s{key[1]:02d}-det-{di:04d}",
                "raw_cls": d["cls"], "raw_conf": d["conf"], "raw_xyxy": d["xyxy"],
                "raw_bbox_pdf_pt": [r4(x0 / SCALE), r4((y0 - top) / SCALE),
                                    r4(x1 / SCALE), r4((y1 - top) / SCALE)],
                "raw_attrs": d.get("attrs"), "has_attrs": bool(d.get("attrs")),
            })
    if len(raw_rows) != 65:
        raise SystemExit(f"unexpected raw rows {len(raw_rows)}")

    def origin_outside(box: list[float], origin: list[float]) -> float:
        return max(0.0, box[0] - origin[0], origin[0] - box[2],
                   box[1] - origin[1], origin[1] - box[3])

    # Candidate pairing uses <=1 pt around raw box, then unique greedy by
    # distance-from-inside. This prevents a local digit box near a real sharp
    # from stealing the sharp already owned by a better-contained raw box.
    candidate_pairs = []
    for ri, raw in enumerate(raw_rows):
        for gi, glyph in enumerate(inline):
            if (glyph["page"], glyph["system"]) != (raw["page"], raw["system"]):
                continue
            outside = origin_outside(raw["raw_bbox_pdf_pt"], glyph["origin_pt"])
            if outside <= 1.0:
                candidate_pairs.append((r4(outside), ri, gi))
    candidate_pairs.sort(key=lambda x: (x[0], x[1], x[2]))
    used_raw = set()
    used_glyph = set()
    matched_by_raw = {}
    for outside, ri, gi in candidate_pairs:
        if ri in used_raw or gi in used_glyph:
            continue
        used_raw.add(ri)
        used_glyph.add(gi)
        matched_by_raw[ri] = (gi, outside)

    def describe_index_match(outside: float) -> float:
        return r4(outside)

    matched_rows = []
    false_rows = []
    for ri, raw in enumerate(raw_rows):
        if ri in matched_by_raw:
            gi, outside = matched_by_raw[ri]
            g = inline[gi]
            matched_rows.append({
                **raw,
                "matched_inline_accidental_id": g["accidental_glyph_id"],
                "glyph_kind": g["glyph_kind"],
                "glyph_name": g["glyph_name"],
                "glyph_char": g["glyph_char"],
                "glyph_font": g["font"],
                "glyph_origin_pt": g["origin_pt"],
                "glyph_font_bbox_pt": g["font_bbox_pt"],
                "glyph_origin_outside_raw_box_pt": describe_index_match(outside),
                "raw_cls_matches_glyph_kind": RAW_KIND[raw["raw_cls"]] == g["glyph_kind"],
                "classification": "real_inline_accidental_glyph",
            })
        else:
            rb = raw["raw_bbox_pdf_pt"]
            key = (raw["page"], raw["system"])
            # Nearby printed numeral-origin glyphs when raw box includes origin +/-0.75 pt.
            digits = []
            for n in truth["numeral_glyphs"]:
                if (n["page"], n["system"]) != key:
                    continue
                ox, oy = n["origin_pt"]
                if rb[0] - 0.75 <= ox <= rb[2] + 0.75 and rb[1] - 0.75 <= oy <= rb[3] + 0.75:
                    digits.append({
                        "numeral_glyph_id": n["numeral_glyph_id"],
                        "char": n["glyph_char"], "font": n["font"],
                        "origin_pt": n["origin_pt"],
                        "origin_outside_raw_box_pt": r4(origin_outside(rb, n["origin_pt"])),
                    })
            digits.sort(key=lambda x: (x["origin_outside_raw_box_pt"], x["char"], x["origin_pt"]))
            obliques = []
            for s in truth["short_oblique_segments"]:
                if (s["page"], s["system"]) != key:
                    continue
                if all(rb[0] - 0.5 <= p[0] <= rb[2] + 0.5 and rb[1] - 0.5 <= p[1] <= rb[3] + 0.5
                       for p in s["endpoints_pt"]):
                    obliques.append({
                        "short_oblique_id": s["short_oblique_id"],
                        "drawing_index": s["drawing_index"], "item_index": s["item_index"],
                        "endpoints_pt": s["endpoints_pt"], "length_pt": s["length_pt"],
                        "absolute_slope": s["absolute_slope"], "stroke_width_pt": s["stroke_width_pt"],
                    })
            arcs = []
            for a in truth["curved_arc_paths"]:
                if (a["page"], a["system"]) != key:
                    continue
                inter = interval_overlap(rb[0], rb[2], a["bbox_pt"][0], a["bbox_pt"][2]) * interval_overlap(
                    rb[1], rb[3], a["bbox_pt"][1], a["bbox_pt"][3])
                if inter > 0.05:
                    arcs.append({
                        "curved_arc_id": a["curved_arc_id"],
                        "drawing_index": a["drawing_index"], "bbox_pt": a["bbox_pt"],
                        "intersection_area_pt2": r4(inter), "iou_with_raw_box": r4(iou(rb, a["bbox_pt"])),
                    })
            arcs.sort(key=lambda x: -x["intersection_area_pt2"])
            if digits:
                cls = "printed_numeral_glyph_region_not_accidental"
            elif obliques:
                cls = "short_oblique_straight_stroke_not_accidental"
            elif arcs:
                cls = "curved_arc_path_not_accidental"
            else:
                cls = "unclassified_false_candidate"
            false_rows.append({
                **raw,
                "matched_inline_accidental_id": None,
                "nearby_numeral_glyphs_origin_within_0_75pt": digits,
                "contained_short_oblique_segments": obliques,
                "overlapping_curved_arc_paths": arcs,
                "classification": cls,
            })

    if any(not r["raw_cls_matches_glyph_kind"] for r in matched_rows):
        raise SystemExit("a raw class matched a different accidental glyph kind")

    matched_ids = {r["matched_inline_accidental_id"] for r in matched_rows}
    missed = [g for g in inline if g["accidental_glyph_id"] not in matched_ids]
    by_class = {}
    for raw_cls, kind in RAW_KIND.items():
        rr = [r for r in raw_rows if r["raw_cls"] == raw_cls]
        tm = [r for r in matched_rows if r["raw_cls"] == raw_cls]
        fm = [r for r in false_rows if r["raw_cls"] == raw_cls]
        truth_kind = [g for g in inline if g["glyph_kind"] == kind]
        by_class[raw_cls] = {
            "raw_rows": len(rr),
            "matched_real_inline_glyphs": len(tm),
            "false_raw_rows": len(fm),
            "inline_truth_glyphs": len(truth_kind),
            "missed_inline_truth_glyphs": len(truth_kind) - len(tm),
            "raw_conf_range": [min(r["raw_conf"] for r in rr), max(r["raw_conf"] for r in rr)],
            "true_raw_conf_range": [min(r["raw_conf"] for r in tm), max(r["raw_conf"] for r in tm)] if tm else None,
            "false_raw_conf_range": [min(r["raw_conf"] for r in fm), max(r["raw_conf"] for r in fm)] if fm else None,
        }
    false_kinds = collections.Counter(r["classification"] for r in false_rows)
    false_conf = [r["raw_conf"] for r in false_rows]
    true_conf = [r["raw_conf"] for r in matched_rows]
    precision = 100.0 * len(matched_rows) / len(raw_rows)
    recall = 100.0 * len(matched_rows) / len(inline)
    summary = {
        "raw_rows_total": len(raw_rows),
        "raw_rows_matched_to_real_inline_accidental": len(matched_rows),
        "false_raw_rows_total": len(false_rows),
        "inline_truth_glyphs_total": len(inline),
        "missed_inline_truth_glyphs_total": len(missed),
        "inline_truth_by_kind": truth["counts"]["inline_glyphs_by_kind"],
        "missed_inline_by_kind": dict(sorted(collections.Counter(g["glyph_kind"] for g in missed).items())),
        "false_raw_by_classification": dict(sorted(false_kinds.items())),
        "false_raw_conf_ge_0_5": sum(c >= 0.5 for c in false_conf),
        "false_raw_conf_range": stats(false_conf),
        "true_raw_conf_range": stats(true_conf),
        "candidate_level_on_six_seen_pages_only": {
            "precision_pct_raw_rows": r4(precision),
            "recall_pct_inline_glyphs": r4(recall),
            "warning": "Not whole-book/product accuracy; raw candidate-vs-PDF glyph geometry only.",
        },
        "raw_rows_with_any_attrs": sum(r["has_attrs"] for r in raw_rows),
        "per_raw_class": by_class,
        "all_inline_glyphs": len(inline),
        "key_signature_like_glyphs_excluded": truth["counts"]["key_signature_group_glyphs_total"],
        "music_font_numeral_glyphs_available_as_nearby_evidence": truth["counts"]["music_font_numeral_glyphs_total"],
        "short_oblique_segments_available": truth["counts"]["short_oblique_straight_segments"],
        "curved_arcs_available": truth["counts"]["filled_stroked_three_cubic_curved_arcs"],
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 audit of all raw accid_sharp/accid_natural/accid_flat/"
            "accid_dsharp candidate boxes against v34 independent inline PDF glyphs "
            "on six already-seen Sor pages."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.resolve().relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "v26_audit": str(args.v26_audit.resolve().relative_to(REPO)),
            "v26_audit_sha256": sha(args.v26_audit),
            "v34_truth": str(args.truth.resolve().relative_to(REPO)),
            "v34_truth_sha256": sha(args.truth),
        },
        "method": {
            "real_match": (
                "One-to-one greedy by origin-outside-raw gap <=1.0 pt, same page/system, against "
                "only context=inline_note_area_glyph from v34 truth. A used glyph cannot be matched twice; "
                "better-contained raw box gets priority. All accepted rows additionally must have same glyph kind "
                "as their raw class (asserted)."
            ),
            "false_source_diagnosis": (
                "For unmatched raw boxes: Type3 numeral origins inside raw box +/-0.75 pt; short oblique "
                "0.5-pt segment with both endpoints inside raw +/-0.5 pt; curved fs path bbox intersection "
                ">0.05 sq pt. First available category is reported; all nearby lists retained."
            ),
            "not_solved": "No pitch alteration, accidental scope, duration, voice or tick is computed.",
        },
        "summary": summary,
        "matched_raw_rows": matched_rows,
        "false_raw_rows": false_rows,
        "missed_inline_accidental_glyphs": missed,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "Counts are candidate-versus-PDF-glyph geometry; no pitch/Key/Score/LineResult is produced.",
            "Context separation only excludes v30 system key-signature glyph groups; no claim about mid-measure key changes.",
            "Numeral origin/near-arc inventories are typographic/geometric, not semantic proof of every fingering/slur or tie.",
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
        "raw": len(raw_rows), "matched": len(matched_rows), "false": len(false_rows),
        "inline_truth": len(inline), "missed": len(missed),
        "precision_pct": r4(precision), "recall_pct": r4(recall),
        "by_class": by_class,
        "false_sources": dict(sorted(false_kinds.items())),
        "false_ge_0_5": summary["false_raw_conf_ge_0_5"],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
