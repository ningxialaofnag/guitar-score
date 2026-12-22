#!/usr/bin/env python3
"""Read-only raw meterSig audit against v25 printed-glyph evidence.

Python standard library only.  Consumes the v20 raw snapshot, v25's independent
stacked-digit pairs and per-measure printed-meter ledger, and v26's per-system
coordinate offsets.  It does not modify detector, bridge, contract, threshold,
model or product code and writes no LineResult, Score, MusicXML, AcceptedPage
or recognition evidence pack.
"""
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
V25_AUDIT = EV / "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json"
V26_AUDIT = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
SCHEMA = "guitar-score.recognition.v28.meter-signature-audit/1"

SCALE = 4.0
PAIR_IOU_MIN = 0.2


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def relpath(path: Path) -> str:
    try:
        return str(path.resolve().relative_to(REPO))
    except ValueError:
        return str(path.resolve())


def r4(x: float) -> float:
    return round(float(x), 4)


def iou(a: list[float], b: list[float]) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = ((a[2] - a[0]) * (a[3] - a[1])
             + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def inside(point: list[float], box: list[float]) -> bool:
    return box[0] <= point[0] <= box[2] and box[1] <= point[1] <= box[3]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v25-audit", type=Path, default=V25_AUDIT)
    ap.add_argument("--v26-audit", type=Path, default=V26_AUDIT)
    ap.add_argument("--out", type=Path, default=HERE / "meter-signature-audit-v28.json")
    args = ap.parse_args()

    snap = load(args.snapshot)
    v25 = load(args.v25_audit)
    v26 = load(args.v26_audit)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if v25.get("schema") != "guitar-score.recognition.v25.rhythm-reconciliation-audit/1":
        raise SystemExit("wrong v25 audit schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 audit schema")

    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    tops = {
        (int(x["page"]), int(x["system"])): int(x["coordinate_top_px"])
        for x in v26["per_system"]
    }
    if set(tops) != set(snap_by):
        raise SystemExit("top-offset system set differs from raw snapshot")

    truth_pairs = []
    for t in v25["time_signatures"]:
        truth_pairs.append({
            "time_signature_id": t["time_signature_id"],
            "page": int(t["page"]),
            "system": int(t["system"]),
            "display_text": t["display_text"],
            "combined_glyph_bbox_pt": t["combined_glyph_bbox_pt"],
            "numerator_origin_pt": t["numerator_origin_pt"],
            "denominator_origin_pt": t["denominator_origin_pt"],
            "first_note_column_x_pt": t["first_note_column_x_pt"],
            "font": t["font"],
            "font_size": t["font_size"],
            "matched_raw_row_id": None,
            "iou": None,
            "raw_box_intersection_fraction_of_truth_bbox": None,
            "raw_box_contains_numerator_origin": None,
            "raw_box_contains_denominator_origin": None,
        })
    if len(truth_pairs) != 2 or {t["display_text"] for t in truth_pairs} != {"3/8"}:
        raise SystemExit("unexpected v25 printed meter pair inventory")
    truth_by_system = {(t["page"], t["system"]): t for t in truth_pairs}

    raw_meters = []
    for key in sorted(snap_by):
        page, sysno = key
        for di, row in enumerate(snap_by[key]["detections"]):
            cls = str(row["cls"])
            if not cls.startswith("meterSig"):
                continue
            x0, y0, x1, y1 = map(float, row["xyxy"])
            raw_meters.append({
                "raw_row_id": f"p{page:03d}-s{sysno:02d}-det-{di:04d}",
                "page": page,
                "system": sysno,
                "system_detection_index": di,
                "cls": cls,
                "conf": row["conf"],
                "xyxy": row["xyxy"],
                "attrs": row.get("attrs"),
                "bbox_pdf_pt": [
                    r4(x0 / SCALE), r4((y0 - tops[key]) / SCALE),
                    r4(x1 / SCALE), r4((y1 - tops[key]) / SCALE),
                ],
            })
    if len(raw_meters) != 4 or collections.Counter(r["cls"] for r in raw_meters) != {
        "meterSig_3_8": 2, "meterSig_3_4": 1, "meterSig_4_4": 1,
    }:
        raise SystemExit("unexpected raw meterSig inventory")

    # Association is same-system geometry only.  There is at most one v25 pair
    # per system, and no pair shares the two extra systems.
    raw_pairs: list[tuple] = []
    for ri, raw in enumerate(raw_meters):
        for ti, truth in enumerate(truth_pairs):
            if (raw["page"], raw["system"]) != (truth["page"], truth["system"]):
                continue
            score = iou(raw["bbox_pdf_pt"], truth["combined_glyph_bbox_pt"])
            if score >= PAIR_IOU_MIN:
                raw_pairs.append((score, raw["raw_row_id"], truth["time_signature_id"], ri, ti))
    matched_raw: set[int] = set()
    matched_truth: set[int] = set()
    for score, raw_id, truth_id, ri, ti in sorted(raw_pairs, key=lambda x: (-x[0], x[1], x[2])):
        if ri in matched_raw or ti in matched_truth:
            continue
        matched_raw.add(ri)
        matched_truth.add(ti)
        raw = raw_meters[ri]
        truth = truth_pairs[ti]
        tb = truth["combined_glyph_bbox_pt"]
        rb = raw["bbox_pdf_pt"]
        inter_x = max(0.0, min(tb[2], rb[2]) - max(tb[0], rb[0]))
        inter_y = max(0.0, min(tb[3], rb[3]) - max(tb[1], rb[1]))
        inter = inter_x * inter_y
        truth_area = (tb[2] - tb[0]) * (tb[3] - tb[1])
        truth["matched_raw_row_id"] = raw["raw_row_id"]
        truth["iou"] = r4(score)
        truth["raw_box_intersection_fraction_of_truth_bbox"] = r4(inter / truth_area if truth_area else 0.0)
        truth["raw_box_contains_numerator_origin"] = inside(truth["numerator_origin_pt"], rb)
        truth["raw_box_contains_denominator_origin"] = inside(truth["denominator_origin_pt"], rb)
        raw["matched_v25_meter_pair"] = {
            "time_signature_id": truth["time_signature_id"],
            "display_text": truth["display_text"],
            "combined_glyph_bbox_pt": tb,
            "iou": r4(score),
            "raw_box_intersection_fraction_of_truth_bbox": truth["raw_box_intersection_fraction_of_truth_bbox"],
            "raw_box_contains_numerator_origin": truth["raw_box_contains_numerator_origin"],
            "raw_box_contains_denominator_origin": truth["raw_box_contains_denominator_origin"],
            "class_label_matches_display": raw["cls"] == "meterSig_" + truth["display_text"].replace("/", "_"),
        }

    for ri, raw in enumerate(raw_meters):
        raw.setdefault("matched_v25_meter_pair", None)
    matched_raw_rows = [r for r in raw_meters if r["matched_v25_meter_pair"]]
    extra_raw_rows = [r for r in raw_meters if not r["matched_v25_meter_pair"]]
    missing_truth_pairs = [t for t in truth_pairs if t["matched_raw_row_id"] is None]

    # v25 per-measure ledger: coverage/inheritance boundary.
    measures = v25["measures"]
    measures_with_own_pair = [m for m in measures if m.get("printed_time_signature_glyph_ids")]
    measures_in_pair_system = [m for m in measures if m.get("system_printed_time_signature_glyph_ids")]
    explicit_system_keys = {(t["page"], t["system"]) for t in truth_pairs}
    systems_without_pair = [
        key for key in sorted(snap_by) if key not in explicit_system_keys
    ]
    raw_meter_systems = {(r["page"], r["system"]) for r in raw_meters}
    systems_without_pair_with_raw = [k for k in systems_without_pair if k in raw_meter_systems]
    systems_without_pair_no_raw = [k for k in systems_without_pair if k not in raw_meter_systems]
    raw_extra_systems = sorted({(r["page"], r["system"]) for r in extra_raw_rows})

    per_system = []
    for key in sorted(snap_by):
        page, sysno = key
        ms = [m for m in measures if (int(m["page"]), int(m["system"])) == key]
        ts = [t for t in truth_pairs if (t["page"], t["system"]) == key]
        rs = [r for r in raw_meters if (r["page"], r["system"]) == key]
        per_system.append({
            "page": page,
            "system": sysno,
            "v25_measures": len(ms),
            "v25_printed_meter_pairs": len(ts),
            "v25_measures_with_own_immediate_pair": sum(
                1 for m in ms if m.get("printed_time_signature_glyph_ids")
            ),
            "v25_measures_in_system_with_printed_pair": sum(
                1 for m in ms if m.get("system_printed_time_signature_glyph_ids")
            ),
            "raw_meterSig_rows": len(rs),
            "raw_rows_matched": sum(1 for r in rs if r["matched_v25_meter_pair"]),
            "raw_rows_without_printed_pair": sum(1 for r in rs if not r["matched_v25_meter_pair"]),
        })

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 reconciliation of raw meterSig rows against v25's "
            "two independently observed printed stacked-digit 3/8 pairs and the "
            "151-measure printed-meter coverage ledger. It is not time-signature "
            "inheritance, beat grouping, tick or product accuracy truth."
        ),
        "inputs": {
            "raw_snapshot": relpath(args.snapshot),
            "raw_snapshot_sha256": sha(args.snapshot),
            "raw_snapshot_prediction_sha256": snap["prediction_sha256"],
            "v25_audit": relpath(args.v25_audit),
            "v25_audit_sha256": sha(args.v25_audit),
            "v26_audit": relpath(args.v26_audit),
            "v26_audit_sha256": sha(args.v26_audit),
            "source_pdf_sha256": v25["source_pdf_sha256"],
        },
        "method": {
            "coordinate_conversion": (
                "Raw boxes /4 with v26 per-system coordinate_top_px subtracted "
                "from y. Same PDF point frame as v25."
            ),
            "pair_match": (
                "Same-system bbox IoU between raw meterSig box and v25's "
                "combined_glyph_bbox_pt, one-to-one, IoU>=0.2. Raw class names "
                "are not used for association; they are checked separately after "
                "matching for meeting the printed display string."
            ),
            "origin_coverage": (
                "v25 numerator_origin_pt and denominator_origin_pt are checked "
                "for containment in the raw box. Intersection fraction is "
                "raw-vs-truth bbox intersection area divided by v25 combined "
                "glyph bbox area."
            ),
            "inheritance_boundary": (
                "No inherited meter is inferred. v25 measures with an explicit "
                "own immediate pair, in a system whose start has a pair, and in "
                "systems with no pair are counted separately; raw meterSig row "
                "presence is counted only as a detector candidate."
            ),
        },
        "summary": {
            "systems": len(per_system),
            "v25_explicit_printed_pair_count": len(truth_pairs),
            "v25_explicit_printed_pairs": truth_pairs,
            "v25_measures_total": len(measures),
            "v25_measures_with_own_immediately_preceding_pair": len(measures_with_own_pair),
            "v25_measures_in_system_with_explicit_pair": len(measures_in_pair_system),
            "v25_measures_without_own_pair": len(measures) - len(measures_with_own_pair),
            "v25_measures_in_systems_without_explicit_pair": len(measures) - len(measures_in_pair_system),
            "v25_systems_without_explicit_pair": len(systems_without_pair),
            "raw_meterSig_rows_total": len(raw_meters),
            "raw_meterSig_class_counts": dict(sorted(collections.Counter(
                r["cls"] for r in raw_meters
            ).items())),
            "raw_meterSig_rows_with_attrs": sum(1 for r in raw_meters if r.get("attrs")),
            "raw_rows_matched_to_printed_pair": len(matched_raw_rows),
            "raw_rows_without_printed_pair": len(extra_raw_rows),
            "v25_printed_pairs_with_raw_row": len(truth_pairs) - len(missing_truth_pairs),
            "v25_printed_pairs_without_raw_row": len(missing_truth_pairs),
            "matched_iou_range": [
                min(t["iou"] for t in truth_pairs if t["matched_raw_row_id"]),
                max(t["iou"] for t in truth_pairs if t["matched_raw_row_id"]),
            ],
            "matched_raw_box_intersection_fraction_of_truth_bbox_range": [
                min(t["raw_box_intersection_fraction_of_truth_bbox"]
                    for t in truth_pairs if t["matched_raw_row_id"]),
                max(t["raw_box_intersection_fraction_of_truth_bbox"]
                    for t in truth_pairs if t["matched_raw_row_id"]),
            ],
            "matched_denominator_origin_inside_raw_box": sum(
                1 for t in truth_pairs if t["raw_box_contains_denominator_origin"]
            ),
            "matched_numerator_origin_inside_raw_box": sum(
                1 for t in truth_pairs if t["raw_box_contains_numerator_origin"]
            ),
            "matched_raw_class_matches_display": sum(
                1 for r in matched_raw_rows
                if r["matched_v25_meter_pair"]["class_label_matches_display"]
            ),
            "matched_raw_conf_range": [
                min(r["conf"] for r in matched_raw_rows),
                max(r["conf"] for r in matched_raw_rows),
            ],
            "unmatched_raw_conf_range": [
                min(r["conf"] for r in extra_raw_rows),
                max(r["conf"] for r in extra_raw_rows),
            ],
            "unmatched_raw_rows": extra_raw_rows,
            "systems_without_explicit_pair": len(systems_without_pair),
            "systems_without_explicit_pair_with_any_raw_meterSig": len(systems_without_pair_with_raw),
            "systems_without_explicit_pair_with_raw_meterSig_keys": systems_without_pair_with_raw,
            "systems_without_explicit_pair_without_raw_meterSig": len(systems_without_pair_no_raw),
            "extra_or_unmatched_raw_system_keys": raw_extra_systems,
            "statement": (
                "v25 has exactly two printed 3/8 pairs (p002-s01, p005-s01) and "
                "nine measures in those systems; only two measures have their own "
                "immediately preceding pair. Raw has four meterSig rows: two "
                "meterSig_3_8 rows match those two pairs with IoU 0.3932 and "
                "0.4262; their intersection covers 40.95% and 43.72% of the "
                "truth-bbox area, and at p002-s01 the denominator origin is "
                "0.14 pt outside the raw box. The other two raw rows "
                "(meterSig_3_4 conf=.358, meterSig_4_4 conf=.282) are on systems "
                "with no v25 printed pair and have no independent print support. "
                "33 systems have no printed pair; raw offers only two unsupported "
                "candidates among them and no rows in the other 31, so inherited "
                "meter cannot be supplied from raw. No beat grouping or tick is "
                "derived."
            ),
        },
        "per_system": per_system,
        "raw_meter_rows": raw_meters,
        "limits": [
            "Six already-seen Sor pages only; no blind holdout, full-book or product accuracy claim.",
            "v25 explicitly observes two printed 3/8 glyph pairs; absence of a printed pair is not proof of time-signature change or 3/8 inheritance.",
            "Raw box overlap is a localization check, not a new threshold; no detector/classifier configuration was changed.",
            "Raw meterSig rows have no attrs; class labels do not prove an unprinted/inherited meter, beat grouping, tempo or tick.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, contract, bridge, model, rule/engine or product code was written.",
        ],
    }

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "out": str(args.out),
        "truth_pairs": len(truth_pairs),
        "raw_rows": len(raw_meters),
        "matched_raw_rows": len(matched_raw_rows),
        "unmatched_raw_rows": len(extra_raw_rows),
        "iou": [t["iou"] for t in truth_pairs],
        "area_coverage": [t["raw_box_intersection_fraction_of_truth_bbox"] for t in truth_pairs],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
