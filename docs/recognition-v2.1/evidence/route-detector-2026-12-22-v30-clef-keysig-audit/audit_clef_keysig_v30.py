#!/usr/bin/env python3
"""Reconcile raw clef_G2/keySig_* rows with v30 independent PDF glyph groups."""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import re
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
TRUTH = HERE / "sor-clef-keysig-truth-v30.json"
V26 = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
SCHEMA = "guitar-score.recognition.v30.clef-keysig-audit/1"
IOU_MIN = 0.2
SCALE = 4.0


def load(p: Path) -> dict:
    return json.loads(p.read_text())


def sha(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def rel(p: Path) -> str:
    try:
        return str(p.resolve().relative_to(REPO))
    except ValueError:
        return str(p.resolve())


def r4(x: float) -> float:
    return round(float(x), 4)


def iou(a: list[float], b: list[float]) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = ((a[2] - a[0]) * (a[3] - a[1])
             + (b[2] - b[0]) * (b[3] - b[1]) - inter)
    return inter / union if union else 0.0


def inside(pt: list[float], box: list[float]) -> bool:
    return box[0] <= pt[0] <= box[2] and box[1] <= pt[1] <= box[3]


def class_count(raw_cls: str) -> int | None:
    m = re.fullmatch(r"keySig_(\d+)s", raw_cls)
    return int(m.group(1)) if m else None


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--v26-audit", type=Path, default=V26)
    ap.add_argument("--out", type=Path, default=HERE / "clef-keysig-audit-v30.json")
    args = ap.parse_args()
    snap = load(args.snapshot)
    truth = load(args.truth)
    v26 = load(args.v26_audit)
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw schema")
    if truth.get("schema") != "guitar-score.recognition.v30.clef-key-truth/1":
        raise SystemExit("wrong truth schema")
    if v26.get("schema") != "guitar-score.recognition.v26.raw-v25-reconciliation/1":
        raise SystemExit("wrong v26 schema")
    tops = {
        (int(x["page"]), int(x["system"])): int(x["coordinate_top_px"])
        for x in v26["per_system"]
    }
    snap_by = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    truth_by = {(int(s["page"]), int(s["system"])): s for s in truth["systems"]}
    if set(snap_by) != set(truth_by) or set(tops) != set(snap_by):
        raise SystemExit("system sets differ")
    raw_clefs = []
    raw_keys = []
    for key in sorted(snap_by):
        for di, row in enumerate(snap_by[key]["detections"]):
            if row["cls"] == "clef_G2":
                raw_clefs.append((key, di, row))
            elif str(row["cls"]).startswith("keySig_"):
                raw_keys.append((key, di, row))
    if len(raw_clefs) != 35 or len(raw_keys) != 38:
        raise SystemExit(f"unexpected raw counts: {len(raw_clefs)}/{len(raw_keys)}")

    def bbox_of(row: tuple) -> list[float]:
        key, _di, d = row
        top = tops[key]
        x0, y0, x1, y1 = map(float, d["xyxy"])
        return [r4(x0 / SCALE), r4((y0 - top) / SCALE),
                r4(x1 / SCALE), r4((y1 - top) / SCALE)]

    # Clefs
    truth_clefs = []
    for key in sorted(truth_by):
        t = truth_by[key]["clef"]
        truth_clefs.append((key, t))
    clef_pairs = []
    for key, di, row in raw_clefs:
        rb = bbox_of((key, di, row))
        t = truth_by[key]["clef"]
        score = iou(rb, t["bbox_pt"])
        if score >= IOU_MIN:
            clef_pairs.append((score, key, di, rb, t))
    matched_clef = set()
    clef_matches = []
    for score, key, di, rb, t in sorted(clef_pairs, key=lambda x: (-x[0], x[1], x[2])):
        if key in matched_clef:
            continue
        matched_clef.add(key)
        clef_matches.append({
            "page": key[0], "system": key[1], "system_detection_index": di,
            "raw_row_id": f"p{key[0]:03d}-s{key[1]:02d}-det-{di:04d}",
            "raw_cls": snap_by[key]["detections"][di]["cls"],
            "raw_conf": snap_by[key]["detections"][di]["conf"],
            "raw_bbox_pdf_pt": rb,
            "truth_clef_id": t["clef_id"],
            "truth_bbox_pt": t["bbox_pt"],
            "truth_glyph_char": t["glyph_char"],
            "iou": r4(score),
        })
    unmatched_clef_raw = [
        (key, di) for key, di, _ in raw_clefs
        if not any(m["page"] == key[0] and m["system"] == key[1] and m["system_detection_index"] == di for m in clef_matches)
    ]
    unmatched_clef_truth = [
        key for key, _ in truth_clefs
        if key not in matched_clef
    ]

    # Key signatures
    raw_key_lookup = {}
    for key, di, row in raw_keys:
        raw = {
            "key": key, "system_detection_index": di, "cls": row["cls"],
            "conf": row["conf"], "xyxy": row["xyxy"],
            "raw_row_id": f"p{key[0]:03d}-s{key[1]:02d}-det-{di:04d}",
            "bbox_pdf_pt": bbox_of((key, di, row)),
        }
        raw_key_lookup[(key, di)] = raw
        raw_key_lookup[raw["raw_row_id"]] = raw
    truth_groups = []
    for key in sorted(truth_by):
        for g in truth_by[key]["key_signatures"]:
            truth_groups.append((key, g))
    key_pairs = []
    for key, di, row in raw_keys:
        raw = raw_key_lookup[(key, di)]
        for ti, (tkey, g) in enumerate(truth_groups):
            if tkey != key:
                continue
            score = iou(raw["bbox_pdf_pt"], g["bbox_pt"])
            if score >= IOU_MIN:
                key_pairs.append((score, raw["raw_row_id"], g["key_signature_group_id"], di, ti, raw, g))
    used_raw = set()
    used_truth = set()
    key_matches = []
    for score, raw_id, gid, di, ti, raw, g in sorted(
        key_pairs, key=lambda x: (-x[0], x[1], x[2])
    ):
        if raw_id in used_raw or gid in used_truth:
            continue
        used_raw.add(raw_id)
        used_truth.add(gid)
        inter_x = max(0.0, min(raw["bbox_pdf_pt"][2], g["bbox_pt"][2]) - max(raw["bbox_pdf_pt"][0], g["bbox_pt"][0]))
        inter_y = max(0.0, min(raw["bbox_pdf_pt"][3], g["bbox_pt"][3]) - max(raw["bbox_pdf_pt"][1], g["bbox_pt"][1]))
        inter = inter_x * inter_y
        truth_area = (g["bbox_pt"][2] - g["bbox_pt"][0]) * (g["bbox_pt"][3] - g["bbox_pt"][1])
        all_origins = all(inside(x["origin_pt"], raw["bbox_pdf_pt"]) for x in g["glyphs"])
        reported = class_count(raw["cls"])
        key_matches.append({
            "raw_row_id": raw["raw_row_id"],
            "page": raw["key"][0], "system": raw["key"][1],
            "system_detection_index": raw["system_detection_index"],
            "raw_cls": raw["cls"], "raw_conf": raw["conf"],
            "raw_bbox_pdf_pt": raw["bbox_pdf_pt"],
            "truth_key_signature_group_id": g["key_signature_group_id"],
            "truth_placement": g["placement"],
            "truth_glyph_sequence": g["glyph_sequence"],
            "truth_active_sharp_count": g["active_sharp_count"],
            "raw_reported_count": reported,
            "reported_count_matches_active_sharp_count": reported == g["active_sharp_count"],
            "truth_bbox_pt": g["bbox_pt"],
            "iou": r4(score),
            "raw_box_intersection_fraction_of_truth_bbox": r4(inter / truth_area if truth_area else 0.0),
            "raw_box_contains_all_glyph_origins": all_origins,
            "raw_box_contains_sharp_origin_count": sum(
                1 for x in g["glyphs"] if x["glyph_char"] == "#" and inside(x["origin_pt"], raw["bbox_pdf_pt"])
            ),
            "truth_trailing_matches_next_header": g["trailing_matches_next_header"],
            "truth_notes_after_group_x": g["notes_after_group_x"],
            "truth_next_system_header_active_sharp_count": g["next_system_header_active_sharp_count"],
        })
    unmatched_key_raw = [
        raw_key_lookup[(key, di)] for key, di, _ in raw_keys
        if raw_key_lookup[(key, di)]["raw_row_id"] not in used_raw
    ]
    unmatched_key_truth = [
        g for key, g in truth_groups if g["key_signature_group_id"] not in used_truth
    ]
    by_placement = collections.Counter(
        m["truth_placement"] for m in key_matches
    )
    count_mismatch = [
        m for m in key_matches if not m["reported_count_matches_active_sharp_count"]
    ]
    trailing = [m for m in key_matches if m["truth_placement"] == "trailing_after_last_barline"]
    per_system = []
    for key in sorted(snap_by):
        rs = [m for m in clef_matches if (m["page"], m["system"]) == key]
        ks = [m for m in key_matches if (m["page"], m["system"]) == key]
        tg = truth_by[key]["key_signatures"]
        per_system.append({
            "page": key[0], "system": key[1],
            "coordinate_top_px": tops[key],
            "raw_clef_G2_rows": sum(1 for k, d, r in raw_clefs if k == key),
            "v30_truth_clefs": 1,
            "clef_matches": len(rs),
            "raw_keySig_rows": sum(1 for k, d, r in raw_keys if k == key),
            "v30_truth_key_signature_groups": len(tg),
            "key_matches": len(ks),
            "truth_header_key_groups": sum(1 for g in tg if g["placement"] == "header_after_clef"),
            "truth_trailing_key_groups": sum(1 for g in tg if g["placement"] == "trailing_after_last_barline"),
        })
    all_matched_key_iou = [m["iou"] for m in key_matches]
    all_matched_key_area = [m["raw_box_intersection_fraction_of_truth_bbox"] for m in key_matches]
    clef_iou = [m["iou"] for m in clef_matches]
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 reconciliation of raw clef_G2/keySig_* rows against "
            "v30 independent PDF Type3 clef and key-signature glyph groups on the "
            "six already-seen Sor pages. Not key/mode/meter/tick truth or product "
            "accuracy."
        ),
        "inputs": {
            "raw_snapshot": rel(args.snapshot),
            "raw_snapshot_sha256": sha(args.snapshot),
            "v30_truth": rel(args.truth),
            "v30_truth_sha256": sha(args.truth),
            "v26_audit": rel(args.v26_audit),
            "v26_audit_sha256": sha(args.v26_audit),
        },
        "method": {
            "clefs": "Same-system raw-clef box IoU with v30 PDF Type3 '&' clef bbox, one-to-one, IoU>=0.2.",
            "keys": (
                "Same-system raw-keySig box IoU with v30 union bbox of each key-"
                "signature glyph group, one-to-one, IoU>=0.2. Then compare raw "
                "class count keySig_<n>s with v30 active_sharp_count ('#' glyphs; "
                "the 'n' key-slot glyph is not counted as sharp) and test origin/area coverage."
            ),
        },
        "summary": {
            "systems": len(per_system),
            "clef": {
                "raw_clef_G2_rows": len(raw_clefs),
                "v30_truth_clefs": len(truth_clefs),
                "matched_rows": len(clef_matches),
                "unmatched_raw_rows": len(unmatched_clef_raw),
                "unmatched_truth_clefs": len(unmatched_clef_truth),
                "matched_iou_range": [min(clef_iou), max(clef_iou)],
                "raw_conf_range": [min(snap_by[k]["detections"][di]["conf"] for k, di, _ in raw_clefs),
                                   max(snap_by[k]["detections"][di]["conf"] for k, di, _ in raw_clefs)],
                "statement": (
                    "35 raw clef_G2 rows match exactly 35 independent PDF clef '&' "
                    "glyphs, one per system, with no extra or missing system. This "
                    "is a glyph-location match, not pitch/clef accuracy; raw class "
                    "does not express octave change or other clef types."
                ),
            },
            "key_signature": {
                "raw_keySig_rows": len(raw_keys),
                "v30_truth_key_groups": len(truth_groups),
                "matched_rows": len(key_matches),
                "unmatched_raw_rows": len(unmatched_key_raw),
                "unmatched_truth_groups": len(unmatched_key_truth),
                "truth_placement_counts": dict(sorted(by_placement.items())),
                "raw_class_counts": dict(sorted(collections.Counter(
                    snap_by[k]["detections"][di]["cls"] for k, di, _ in raw_keys
                ).items())),
                "truth_active_sharp_count_histogram": dict(sorted(collections.Counter(
                    g["active_sharp_count"] for _, g in truth_groups
                ).items())),
                "matched_iou_range": [min(all_matched_key_iou), max(all_matched_key_iou)],
                "raw_box_intersection_fraction_of_truth_bbox_range": [
                    min(all_matched_key_area), max(all_matched_key_area)
                ],
                "raw_boxes_containing_all_glyph_origins": sum(
                    1 for m in key_matches if m["raw_box_contains_all_glyph_origins"]
                ),
                "raw_box_contains_sharp_origin_count_histogram": dict(sorted(collections.Counter(
                    m["raw_box_contains_sharp_origin_count"] for m in key_matches
                ).items())),
                "reported_count_matches_active_sharp_count": sum(
                    1 for m in key_matches if m["reported_count_matches_active_sharp_count"]
                ),
                "reported_count_mismatches": count_mismatch,
                "trailing_after_last_barline": trailing,
                "trailing_all_match_next_header": all(
                    m["truth_trailing_matches_next_header"] for m in trailing
                ),
                "trailing_all_have_zero_notes_after": all(
                    m["truth_notes_after_group_x"] == 0 for m in trailing
                ),
                "statement": (
                    "35 header groups plus 3 trailing groups = 38 independent key "
                    "glyph groups, exactly matching 38 raw keySig rows. The 35 "
                    "header groups have raw classes whose counts equal active "
                    "sharps; 3 trailing groups sit after the last v21 barline with "
                    "0 noteheads after and their active-sharp counts equal the next "
                    "system header (2/3/4). They are end-of-system courtesy key "
                    "signatures, not measure-start changes. One trailing group at "
                    "p002-s04 has glyph sequence '##n' (2 sharps plus n) but raw "
                    "class keySig_3s reports 3; the other two trailing groups "
                    "match. Raw key boxes also only cover part of the complete "
                    "glyph-group bbox (see IoU/area and origin counts)."
                ),
            },
        },
        "per_system": per_system,
        "raw_clef_rows": [
            {
                "raw_row_id": f"p{k[0]:03d}-s{k[1]:02d}-det-{di:04d}",
                "page": k[0], "system": k[1],
                "system_detection_index": di,
                "cls": d["cls"], "conf": d["conf"], "xyxy": d["xyxy"],
                "attrs": d.get("attrs"), "bbox_pdf_pt": bbox_of((k, di, d)),
            } for k, di, d in raw_clefs
        ],
        "raw_key_rows": [
            {
                "raw_row_id": f"p{k[0]:03d}-s{k[1]:02d}-det-{di:04d}",
                "page": k[0], "system": k[1],
                "system_detection_index": di,
                "cls": d["cls"], "conf": d["conf"], "xyxy": d["xyxy"],
                "attrs": d.get("attrs"), "bbox_pdf_pt": bbox_of((k, di, d)),
            } for k, di, d in raw_keys
        ],
        "clef_matches": clef_matches,
        "key_signature_matches": key_matches,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "PDF glyph extraction is independent of raw rows; system attribution uses v22 staff bands and v21 barlines.",
            "The 'n' key-slot glyph is retained as a printed char distinct from '#'; this audit does not assign key names/modes or tick.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, threshold, bridge, contract, model or product code was written.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({
        "out": str(args.out),
        "clef_matches": len(clef_matches),
        "key_matches": len(key_matches),
        "key_count_mismatches": len(count_mismatch),
        "trailing_groups": len(trailing),
        "key_iou_range": [min(all_matched_key_iou), max(all_matched_key_iou)],
        "key_area_range": [min(all_matched_key_area), max(all_matched_key_area)],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
