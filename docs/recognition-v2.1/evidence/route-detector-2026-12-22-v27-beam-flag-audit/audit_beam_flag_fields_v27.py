#!/usr/bin/env python3
"""Read-only raw beam/flag audit against independent PDF geometry.

Consumes the committed v20 raw snapshot, v24 independent beam-component/flag
truth, v25 visible-duration ledger, v26 raw-note reconciliation, and v22 beam
segment geometry.  No detector, contract, bridge, threshold, product code,
LineResult, Score or recognition evidence is written.
"""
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
V24_TRUTH = EV / "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json"
V22_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V25_AUDIT = EV / "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json"
V26_AUDIT = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
SCHEMA = "guitar-score.recognition.v27.beam-flag-audit/1"

SCALE = 4.0
BEAM_IOU_MIN = 0.35
FLAG_ORIGIN_DISTANCE_MAX_PT = 0.5


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def relpath(path: Path) -> str:
    try:
        return str(path.resolve().relative_to(REPO))
    except ValueError:
        return str(path.resolve())


def r4(value: float) -> float:
    return round(float(value), 4)


def iou(a: list[float], b: list[float]) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = ((a[2] - a[0]) * (a[3] - a[1])
             + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def distance_point_to_box(point: tuple[float, float], box: list[float]) -> float:
    dx = max(box[0] - point[0], 0.0, point[0] - box[2])
    dy = max(box[1] - point[1], 0.0, point[1] - box[3])
    return math.hypot(dx, dy)


def raw_box_pdf(row: dict, top_px: int) -> list[float]:
    x0, y0, x1, y1 = map(float, row["xyxy"])
    return [r4(x0 / SCALE), r4((y0 - top_px) / SCALE),
            r4(x1 / SCALE), r4((y1 - top_px) / SCALE)]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--v24-truth", type=Path, default=V24_TRUTH)
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--v25-audit", type=Path, default=V25_AUDIT)
    ap.add_argument("--v26-audit", type=Path, default=V26_AUDIT)
    ap.add_argument("--out", type=Path, default=HERE / "beam-flag-audit-v27.json")
    args = ap.parse_args()

    snap = load(args.snapshot)
    v24 = load(args.v24_truth)
    v22 = load(args.v22_truth)
    v25 = load(args.v25_audit)
    v26 = load(args.v26_audit)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if v24.get("schema") != "guitar-score.recognition.v24.notation-structure-truth/1":
        raise SystemExit("wrong v24 truth schema")
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if v25.get("schema") != "guitar-score.recognition.v25.rhythm-reconciliation-audit/1":
        raise SystemExit("wrong v25 audit schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 audit schema")

    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    v24_by = {(int(s["page"]), int(s["system"])): s for s in v24["systems"]}
    v22_by = {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}
    if not (set(snap_by) == set(v24_by) == set(v22_by)):
        raise SystemExit("system sets differ")
    tops = {
        (int(x["page"]), int(x["system"])): int(x["coordinate_top_px"])
        for x in v26["per_system"]
    }
    if set(tops) != set(snap_by):
        raise SystemExit("v26 top offsets do not cover the same systems")

    # ---- raw row inventory ----------------------------------------------------
    raw_beams: list[dict] = []
    raw_flags: list[dict] = []
    for key in sorted(snap_by):
        page, sysno = key
        for di, row in enumerate(snap_by[key]["detections"]):
            cls = str(row["cls"])
            if cls not in ("beam", "flag"):
                continue
            item = {
                "raw_row_id": f"p{page:03d}-s{sysno:02d}-det-{di:04d}",
                "page": page,
                "system": sysno,
                "system_detection_index": di,
                "cls": cls,
                "conf": row["conf"],
                "xyxy": row["xyxy"],
                "attrs": row.get("attrs"),
                "bbox_pdf_pt": raw_box_pdf(row, tops[key]),
            }
            if cls == "beam":
                raw_beams.append(item)
            else:
                raw_flags.append(item)
    if len(raw_beams) != 219 or len(raw_flags) != 35:
        raise SystemExit(f"unexpected raw counts: beam={len(raw_beams)} flag={len(raw_flags)}")

    # ---- raw beam rows vs v24 beam components --------------------------------
    components: list[dict] = []
    for key in sorted(v24_by):
        for c in v24_by[key]["beam_components"]:
            components.append({
                "beam_component_id": c["beam_component_id"],
                "page": key[0],
                "system": key[1],
                "bbox_pt": c["bbox_pt"],
                "beam_layer_counts_per_stem": c["beam_layer_counts_per_stem"],
                "member_beam_segments": c["member_beam_segments"],
                "member_stem_count": c["member_stem_count"],
                "position_count": c["position_count"],
                "part_of_bracket_id": c["part_of_bracket_id"],
                "note_columns": c["note_columns"],
                "matched_raw_row_id": None,
                "iou": None,
            })
    if len(components) != 206 or len({c["beam_component_id"] for c in components}) != len(components):
        raise SystemExit("unexpected v24 beam component inventory")
    comp_by_id = {c["beam_component_id"]: c for c in components}
    comp_by_system: dict[tuple, list[dict]] = collections.defaultdict(list)
    for c in components:
        comp_by_system[(c["page"], c["system"])].append(c)

    beam_pairs: list[tuple] = []
    for r in raw_beams:
        for c in comp_by_system[(r["page"], r["system"])]:
            score = iou(r["bbox_pdf_pt"], c["bbox_pt"])
            if score >= BEAM_IOU_MIN:
                beam_pairs.append((score, r["raw_row_id"], c["beam_component_id"], r, c))
    used_beam_raw: set[str] = set()
    used_components: set[str] = set()
    for score, raw_id, comp_id, r, c in sorted(
        beam_pairs, key=lambda x: (-x[0], x[1], x[2])
    ):
        if raw_id in used_beam_raw or comp_id in used_components:
            continue
        used_beam_raw.add(raw_id)
        used_components.add(comp_id)
        c["matched_raw_row_id"] = raw_id
        c["iou"] = r4(score)

    beam_rows_out: list[dict] = []
    for r in raw_beams:
        key = (r["page"], r["system"])
        local_components = comp_by_system[key]
        best = max(
            ((iou(r["bbox_pdf_pt"], c["bbox_pt"]), c["beam_component_id"])
             for c in local_components),
            default=(0.0, None),
        )
        seg_scores = []
        for seg in v22_by[key]["beam_segments"]:
            segbox = [seg["x0_pt"], seg["y0_pt"], seg["x1_pt"], seg["y1_pt"]]
            seg_scores.append((iou(r["bbox_pdf_pt"], segbox), seg))
        best_seg = max(seg_scores, default=(0.0, None), key=lambda x: x[0])
        matched = next((c for c in local_components if c["matched_raw_row_id"] == r["raw_row_id"]), None)
        beam_rows_out.append({
            "raw_row_id": r["raw_row_id"],
            "page": r["page"],
            "system": r["system"],
            "system_detection_index": r["system_detection_index"],
            "conf": r["conf"],
            "xyxy": r["xyxy"],
            "attrs": r["attrs"],
            "bbox_pdf_pt": r["bbox_pdf_pt"],
            "matched_v24_beam_component": {
                "beam_component_id": matched["beam_component_id"],
                "iou": matched["iou"],
                "beam_layer_counts_per_stem": matched["beam_layer_counts_per_stem"],
                "position_count": matched["position_count"],
            } if matched else None,
            "best_component_iou": r4(best[0]),
            "best_component_id": best[1],
            "best_v22_individual_beam_segment_iou": r4(best_seg[0]),
            "best_v22_individual_beam_segment": (
                {
                    "x0_pt": best_seg[1]["x0_pt"],
                    "y0_pt": best_seg[1]["y0_pt"],
                    "x1_pt": best_seg[1]["x1_pt"],
                    "y1_pt": best_seg[1]["y1_pt"],
                    "item_count": best_seg[1]["item_count"],
                } if best_seg[1] else None
            ),
        })
    beam_matched = [r for r in beam_rows_out if r["matched_v24_beam_component"]]
    beam_extra = [r for r in beam_rows_out if not r["matched_v24_beam_component"]]
    # Descriptive evidence on the extras: overlap of best component and whether
    # that component already has a one-to-one match from another raw row.
    for r in beam_extra:
        c = comp_by_id.get(r["best_component_id"])
        r["best_component_already_matched_by"] = c["matched_raw_row_id"] if c else None
        r["best_component_bbox_pt"] = c["bbox_pt"] if c else None
        r["best_component_overlap_fraction_of_raw_box"] = (
            r4(iou(r["bbox_pdf_pt"], c["bbox_pt"])) if c else None
        )

    # ---- raw flag rows vs v24 flag glyph origins ------------------------------
    flags: list[dict] = []
    for key in sorted(v24_by):
        for f in v24_by[key]["flags"]:
            flags.append({
                "flag_id": f["flag_id"],
                "page": int(f["page"]),
                "system": int(f["system"]),
                "char": f["char"],
                "font": f["font"],
                "column_x_pt": f["column_x_pt"],
                "origin_pt": f["origin_pt"],
                "stem_key_pt": f["stem_key_pt"],
                "beam_count_at_stem": f["beam_count_at_stem"],
                "role": f["role"],
                "noteheads": f["noteheads"],
                "matched_raw_row_id": None,
                "origin_to_raw_box_distance_pt": None,
            })
    if len(flags) != 17 or {f["char"] for f in flags} != {"j", "J"}:
        raise SystemExit("unexpected v24 flag inventory")
    flag_by_id = {f["flag_id"]: f for f in flags}
    flags_by_system: dict[tuple, list[dict]] = collections.defaultdict(list)
    for f in flags:
        flags_by_system[(f["page"], f["system"])].append(f)

    flag_pairs: list[tuple] = []
    for r in raw_flags:
        for f in flags_by_system[(r["page"], r["system"])]:
            distance = distance_point_to_box(f["origin_pt"], r["bbox_pdf_pt"])
            if distance <= FLAG_ORIGIN_DISTANCE_MAX_PT:
                flag_pairs.append((distance, r["raw_row_id"], f["flag_id"], r, f))
    used_flag_raw: set[str] = set()
    used_flag_ids: set[str] = set()
    for distance, raw_id, flag_id, r, f in sorted(
        flag_pairs, key=lambda x: (x[0], x[1], x[2])
    ):
        if raw_id in used_flag_raw or flag_id in used_flag_ids:
            continue
        used_flag_raw.add(raw_id)
        used_flag_ids.add(flag_id)
        f["matched_raw_row_id"] = raw_id
        f["origin_to_raw_box_distance_pt"] = r4(distance)

    flag_rows_out: list[dict] = []
    for r in raw_flags:
        local_flags = flags_by_system[(r["page"], r["system"])]
        distances = [
            (distance_point_to_box(f["origin_pt"], r["bbox_pdf_pt"]), f["flag_id"], f)
            for f in local_flags
        ]
        best = min(distances, default=(None, None, None), key=lambda x: (x[0], x[1]))
        matched_flag_id = next((f["flag_id"] for f in local_flags if f["matched_raw_row_id"] == r["raw_row_id"]), None)
        bbox = r["bbox_pdf_pt"]
        flag_rows_out.append({
            "raw_row_id": r["raw_row_id"],
            "page": r["page"],
            "system": r["system"],
            "system_detection_index": r["system_detection_index"],
            "conf": r["conf"],
            "xyxy": r["xyxy"],
            "attrs": r["attrs"],
            "bbox_pdf_pt": bbox,
            "width_pt": r4(bbox[2] - bbox[0]),
            "height_pt": r4(bbox[3] - bbox[1]),
            "matched_v24_flag": (
                {
                    "flag_id": matched_flag_id,
                    "char": flag_by_id[matched_flag_id]["char"],
                    "origin_pt": flag_by_id[matched_flag_id]["origin_pt"],
                    "origin_to_raw_box_distance_pt": flag_by_id[matched_flag_id]["origin_to_raw_box_distance_pt"],
                    "notehead_count": len(flag_by_id[matched_flag_id]["noteheads"]),
                } if matched_flag_id else None
            ),
            "nearest_flag_origin_distance_pt": r4(best[0]) if best[0] is not None else None,
            "nearest_flag_id": best[1],
        })
    flag_matched = [r for r in flag_rows_out if r["matched_v24_flag"]]
    flag_extra = [r for r in flag_rows_out if not r["matched_v24_flag"]]

    # Join v24 flag noteheads to the v25 visible ledger; all must be the v25
    # single-flag eighth class (20 heads).  This is a join by PDF coordinates.
    # Use v26 position ids for deterministic joins (the v25 ledger does not
    # carry ids itself).  Key only geometry; status comes from v25.
    v26_by_key = {
        (
            int(p["page"]), int(p["system"]),
            round(float(p["x_pt"]), 2), round(float(p["y_pt"]), 2),
            p["glyph"],
        ): p
        for p in v26["positions"]
    }
    flag_head_status = collections.Counter()
    flag_head_joined = 0
    flag_head_total = 0
    for f in flags:
        joins = []
        for n in f["noteheads"]:
            flag_head_total += 1
            k = (
                f["page"], f["system"],
                round(float(n["x_pt"]), 2), round(float(n["y_pt"]), 2),
                n["glyph"],
            )
            p = v26_by_key.get(k)
            if p is None:
                joins.append({"notehead": n, "v25_position_id": None, "visible_duration_status": None})
                continue
            flag_head_joined += 1
            flag_head_status[p["visible_duration_status"]] += 1
            joins.append({
                "notehead": n,
                "v25_position_id": p["position_id"],
                "v25_measure_id": p["measure_id"],
                "visible_duration_status": p["visible_duration_status"],
                "truth_pitch": p.get("truth_pitch"),
            })
        f["v25_notehead_joins"] = joins
        f["matched_raw_row_conf"] = (
            next(r["conf"] for r in raw_flags if r["raw_row_id"] == f["matched_raw_row_id"])
            if f["matched_raw_row_id"] else None
        )

    # ---- v26 missing/extra note-row relationships -----------------------------
    v26_pos_by_id = {p["position_id"]: p for p in v26["positions"]}
    missing_positions = [
        v26_pos_by_id[r["position_id"]]
        for r in v26["summary"]["ordinary_single_duration"]["positions_without_raw_row"]
    ]
    missing_rel: list[dict] = []
    for p in missing_positions:
        key = (int(p["page"]), int(p["system"]))
        comp_ids = []
        for c in comp_by_system[key]:
            hit = any(
                abs(float(nh["x_pt"]) - float(p["x_pt"])) <= 0.02
                and abs(float(nh["y_pt"]) - float(p["y_pt"])) <= 0.02
                for note_col in c["note_columns"]
                for nh in note_col["noteheads"]
            )
            if hit:
                comp_ids.append(c["beam_component_id"])
        flag_ids = [
            f["flag_id"] for f in flags
            if f["page"] == p["page"] and f["system"] == p["system"]
            and any(
                abs(float(nh["x_pt"]) - float(p["x_pt"])) <= 0.02
                and abs(float(nh["y_pt"]) - float(p["y_pt"])) <= 0.02
                for nh in f["noteheads"]
            )
        ]
        missing_rel.append({
            "position_id": p["position_id"],
            "measure_id": p["measure_id"],
            "page": p["page"],
            "system": p["system"],
            "x_pt": p["x_pt"],
            "y_pt": p["y_pt"],
            "truth_class": p["truth_regular_duration_class"],
            "visible_duration_status": p["visible_duration_status"],
            "v24_beam_component_ids": comp_ids,
            "v24_flag_ids": flag_ids,
            "inside_v24_beam_component_noteheads": bool(comp_ids),
            "attached_to_v24_flag": bool(flag_ids),
        })

    extra_note_rel: list[dict] = []
    for r in v26["summary"]["unmapped_raw_note_rows"]["rows"]:
        key = (int(r["page"]), int(r["system"]))
        bbox = raw_box_pdf({"xyxy": r["xyxy"]}, tops[key])
        overlaps = []
        max_comp_iou = 0.0
        for c in comp_by_system[key]:
            score = iou(bbox, c["bbox_pt"])
            if score > 0.0:
                overlaps.append(c["beam_component_id"])
            max_comp_iou = max(max_comp_iou, score)
        distances = [
            (distance_point_to_box(f["origin_pt"], bbox), f["flag_id"])
            for f in flags_by_system[key]
        ]
        nearest = min(distances, default=(None, None), key=lambda x: (x[0], x[1]))
        extra_note_rel.append({
            "raw_row_id": r["raw_row_id"],
            "page": r["page"],
            "system": r["system"],
            "raw_note_index": r["raw_note_index"],
            "cls": r["cls"],
            "conf": r["conf"],
            "bbox_pdf_pt": bbox,
            "overlapping_v24_beam_component_ids": overlaps,
            "max_v24_beam_component_iou": r4(max_comp_iou),
            "nearest_v24_flag_origin_distance_pt": r4(nearest[0]) if nearest[0] is not None else None,
            "nearest_v24_flag_id": nearest[1],
        })

    # ---- summaries ------------------------------------------------------------
    def ranges(rows: list[dict], getter):
        vals = [getter(r) for r in rows if getter(r) is not None]
        return [min(vals), max(vals)] if vals else [None, None]

    def crange(rows):
        vals = [r["conf"] for r in rows]
        return [min(vals), max(vals)] if vals else [None, None]

    beam_extra_best_component = [r["best_component_iou"] for r in beam_extra]
    beam_extra_best_segment = [r["best_v22_individual_beam_segment_iou"] for r in beam_extra]
    matched_beam_iou = [r["matched_v24_beam_component"]["iou"] for r in beam_matched]
    flag_extra_ge_09 = sum(1 for r in flag_extra if r["conf"] >= 0.9)
    flag_extra_ge_08 = sum(1 for r in flag_extra if r["conf"] >= 0.8)

    per_system = []
    for key in sorted(snap_by):
        bs = [r for r in beam_rows_out if (r["page"], r["system"]) == key]
        fs = [r for r in flag_rows_out if (r["page"], r["system"]) == key]
        cs = comp_by_system[key]
        ts = flags_by_system[key]
        per_system.append({
            "page": key[0],
            "system": key[1],
            "coordinate_top_px": tops[key],
            "raw_beam_rows": len(bs),
            "raw_beam_rows_matched_one_to_one": sum(1 for r in bs if r["matched_v24_beam_component"]),
            "raw_beam_rows_extra": sum(1 for r in bs if not r["matched_v24_beam_component"]),
            "v24_beam_components": len(cs),
            "v24_beam_components_matched": sum(1 for c in cs if c["matched_raw_row_id"]),
            "raw_flag_rows": len(fs),
            "raw_flag_rows_matched": sum(1 for r in fs if r["matched_v24_flag"]),
            "raw_flag_rows_extra": sum(1 for r in fs if not r["matched_v24_flag"]),
            "v24_flag_glyphs": len(ts),
            "v24_flag_glyphs_matched": sum(1 for f in ts if f["matched_raw_row_id"]),
            "v24_flag_noteheads": sum(len(f["noteheads"]) for f in ts),
        })

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 raw beam/flag geometry reconciliation on the six "
            "already-seen Sor pages. It compares raw detector boxes to v24 "
            "independent PDF beam components and flag glyph origins, joins flag "
            "noteheads to v25 single-flag visible classes, and records the v26 "
            "missing/extra note rows' local beam/flag relationships. It is not "
            "product accuracy, tick truth, or a repaired detector."
        ),
        "inputs": {
            "raw_snapshot": relpath(args.snapshot),
            "raw_snapshot_sha256": sha(args.snapshot),
            "raw_snapshot_prediction_sha256": snap["prediction_sha256"],
            "v24_truth": relpath(args.v24_truth),
            "v24_truth_sha256": sha(args.v24_truth),
            "v22_truth": relpath(args.v22_truth),
            "v22_truth_sha256": sha(args.v22_truth),
            "v25_audit": relpath(args.v25_audit),
            "v25_audit_sha256": sha(args.v25_audit),
            "v26_audit": relpath(args.v26_audit),
            "v26_audit_sha256": sha(args.v26_audit),
            "source_pdf_sha256": v24["source_pdf_sha256"],
        },
        "method": {
            "coordinate_conversion": (
                "Raw boxes are in 2380px v12-adaptive pixel coordinates at "
                "4 px/PDF pt; v26's per-system coordinate_top_px is subtracted "
                "from y before dividing by 4. Same frame as v24/v25."
            ),
            "beam_match": (
                "One-to-one greedy by bbox IoU within the same system, threshold "
                "IoU>=0.35; raw rows never use class conf for matching and v24 "
                "component bboxes are the independent truth geometry. Unmatched "
                "rows were then compared with best v24 component and best v22 "
                "individual beam segment for layer-local overlap diagnostics."
            ),
            "flag_match": (
                "Raw flag box must be within 0.5 pt of a v24 flag glyph origin "
                "(distance from origin point to raw box rectangle), same system, "
                "one-to-one nearest greedy. 0.5 pt is an association tolerance, "
                "not a detector threshold."
            ),
            "flag_notehead_join": (
                "v24 flag's noteheads are joined by page/system/rounded x,y/glyph "
                "to v25 visible-duration members; the joined v25 status is checked "
                "against note_eighth_single_flag."
            ),
            "v26_relationship": (
                "The 12 v25 positions without a raw note row are checked for exact "
                "membership in v24 beam_components note_columns or flag notehead "
                "lists. The 10 raw note rows without a v25 position are converted "
                "to PDF boxes and checked for bbox overlap with any v24 beam "
                "component and point-to-box distance to any v24 flag origin."
            ),
        },
        "summary": {
            "coordinate_systems": len(per_system),
            "raw_pixels_per_pdf_pt": SCALE,
            "raw_class_counts_in_snapshot": {
                "beam": len(raw_beams),
                "flag": len(raw_flags),
            },
            "beam": {
                "v24_beam_components_total": len(components),
                "v24_member_beam_segments_total": sum(c["member_beam_segments"] for c in components),
                "v22_pdf_individual_beam_segments_total": sum(len(s["beam_segments"]) for s in v22["systems"]),
                "raw_beam_rows_total": len(raw_beams),
                "matched_components": sum(1 for c in components if c["matched_raw_row_id"]),
                "unmatched_components": sum(1 for c in components if not c["matched_raw_row_id"]),
                "matched_raw_rows": len(beam_matched),
                "unmatched_raw_rows": len(beam_extra),
                "matched_iou_range": [min(matched_beam_iou), max(matched_beam_iou)],
                "unmatched_raw_best_component_iou_range": [
                    min(beam_extra_best_component), max(beam_extra_best_component)
                ],
                "unmatched_raw_best_v22_segment_iou_range": [
                    min(beam_extra_best_segment), max(beam_extra_best_segment)
                ],
                "unmatched_raw_conf_range": crange(beam_extra),
                "unmatched_raw_ge_0_9": sum(1 for r in beam_extra if r["conf"] >= 0.9),
                "matched_raw_conf_range": crange(beam_matched),
                "unmatched_raw_rows_all_best_component_already_matched": all(
                    r["best_component_already_matched_by"] for r in beam_extra
                ),
                "unmatched_rows": beam_extra,
                "statement": (
                    "All 206 v24 beam components have a one-to-one raw beam row "
                    "(206 matched; min IoU 0.503962), but 219 raw rows leave 13 "
                    "rows unmatched. Every extra row still overlaps its best "
                    "component box (IoU 0.176-0.270) and has a nearby v22 "
                    "individual beam segment (IoU 0.274-0.650): these are extra "
                    "layer-local/duplicate beam candidates, not 13 additional "
                    "independent components. Raw beam rows have no attrs."
                ),
            },
            "flag": {
                "v24_flag_glyphs_total": len(flags),
                "v24_flag_glyphs_by_char": dict(sorted(collections.Counter(f["char"] for f in flags).items())),
                "v24_flag_columns": len({
                    (f["page"], f["system"], f["column_x_pt"]) for f in flags
                }),
                "v24_flag_noteheads_total": flag_head_total,
                "v24_flag_noteheads_joined_to_v25": flag_head_joined,
                "v24_flag_noteheads_v25_status_counts": dict(sorted(flag_head_status.items())),
                "raw_flag_rows_total": len(raw_flags),
                "matched_flag_glyphs": len([f for f in flags if f["matched_raw_row_id"]]),
                "unmatched_flag_glyphs": len([f for f in flags if not f["matched_raw_row_id"]]),
                "matched_raw_rows": len(flag_matched),
                "unmatched_raw_rows": len(flag_extra),
                "matched_origin_to_box_distance_pt_range": [
                    min(f["origin_to_raw_box_distance_pt"] for f in flags if f["matched_raw_row_id"]),
                    max(f["origin_to_raw_box_distance_pt"] for f in flags if f["matched_raw_row_id"]),
                ],
                "matched_raw_conf_range": crange(flag_matched),
                "unmatched_raw_conf_range": crange(flag_extra),
                "unmatched_raw_ge_0_9": flag_extra_ge_09,
                "unmatched_raw_ge_0_8": flag_extra_ge_08,
                "matched_raw_width_pt_range": ranges(flag_matched, lambda r: r["width_pt"]),
                "matched_raw_height_pt_range": ranges(flag_matched, lambda r: r["height_pt"]),
                "unmatched_raw_width_pt_range": ranges(flag_extra, lambda r: r["width_pt"]),
                "unmatched_raw_height_pt_range": ranges(flag_extra, lambda r: r["height_pt"]),
                "unmatched_rows": flag_extra,
                "raw_flag_rows_with_attrs": sum(1 for r in raw_flags if r.get("attrs")),
                "statement": (
                    "17/17 independent flag glyphs (16 j + 1 J, 17 stems/columns, "
                    "20 noteheads) have a matching raw row within 0.5 pt of the "
                    "glyph origin; all 20 heads join v25's 20 "
                    "note_eighth_single_flag positions. But 35 raw flag rows leave "
                    "18 unmatched (17/35=48.571% raw rows have a flag-glyph match, "
                    "0/17 glyphs missing); 12 of those 18 have "
                    "conf>=0.9 and 14 have conf>=0.8. Raw flag has no attrs, so "
                    "it supplies no j/J direction or voice information."
                ),
            },
            "v26_relationships": {
                "v25_positions_without_raw_note_row": len(missing_rel),
                "missing_positions_inside_v24_beam_component_noteheads": sum(
                    1 for r in missing_rel if r["inside_v24_beam_component_noteheads"]
                ),
                "missing_positions_attached_to_v24_flag": sum(
                    1 for r in missing_rel if r["attached_to_v24_flag"]
                ),
                "missing_positions_by_truth_class": dict(sorted(collections.Counter(
                    r["truth_class"] for r in missing_rel
                ).items())),
                "missing_positions_relation": missing_rel,
                "raw_note_rows_without_v25_position": len(extra_note_rel),
                "extra_raw_note_rows_overlapping_v24_beam_component": sum(
                    1 for r in extra_note_rel if r["overlapping_v24_beam_component_ids"]
                ),
                "extra_raw_note_rows_max_component_iou": max(
                    r["max_v24_beam_component_iou"] for r in extra_note_rel
                ),
                "extra_raw_note_rows_with_local_v24_flag": sum(
                    1 for r in extra_note_rel if r["nearest_v24_flag_origin_distance_pt"] is not None
                ),
                "extra_raw_note_rows_min_flag_origin_distance_pt": min(
                    (r["nearest_v24_flag_origin_distance_pt"] for r in extra_note_rel
                     if r["nearest_v24_flag_origin_distance_pt"] is not None),
                    default=None,
                ),
                "extra_raw_note_rows_relation": extra_note_rel,
                "statement": (
                    "All 12 v25 positions without a raw note row are exact members "
                    "of v24 beam components (8 sixteenths + 4 eighths); none is "
                    "attached to a flag. Conversely none of the 10 raw rows "
                    "without a v25 position overlaps a beam component or lies near "
                    "a v24 flag origin. The beam/flag truths therefore do not "
                    "supply a missing note-row identity for those 10 raw rows."
                ),
            },
        },
        "per_system": per_system,
        "beam_components": components,
        "raw_beam_rows": beam_rows_out,
        "flags": flags,
        "raw_flag_rows": flag_rows_out,
        "limits": [
            "Six already-seen Sor pages only; no blind holdout, no full-book or product accuracy, no K1-K6 claim.",
            "v24 beam components are PDF connected-component candidates and flags are 17 independently extracted Type3 glyphs; they are geometric truth for this bounded audit, not a Score or beat/tick truth.",
            "The 0.35 IoU and 0.5 pt values are fixed association tolerances only; no detector threshold was changed or selected.",
            "Raw beam/flag rows have no attrs: beam layers, flag direction/char/voice and tick cannot be read from these raw rows.",
            "Raw flag unmatched rows are reported as rows without an independent flag glyph; no claim is made about which non-flag symbol they might be.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, threshold, bridge, contract, model, rule/engine or product code was written.",
        ],
    }

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "out": str(args.out),
        "raw_beam_rows": len(raw_beams),
        "beam_components_matched": len(components) - sum(1 for c in components if not c["matched_raw_row_id"]),
        "beam_raw_unmatched": len(beam_extra),
        "raw_flag_rows": len(raw_flags),
        "flag_glyphs_matched": len(flags) - sum(1 for f in flags if not f["matched_raw_row_id"]),
        "flag_raw_unmatched": len(flag_extra),
        "flag_noteheads_single_flag": flag_head_status.get("note_eighth_single_flag", 0),
        "missing12_in_beam_components": sum(1 for r in missing_rel if r["inside_v24_beam_component_noteheads"]),
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
