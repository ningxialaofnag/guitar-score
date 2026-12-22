#!/usr/bin/env python3
"""Compare raw rest/tuplet/curve candidates with independent v23 truth.

Python standard library only.  Read-only V21-203 research audit: it does not
change detector scores, thresholds, bridge code, contracts or product code and
writes no LineResult/Score/MusicXML/AcceptedPage/RecognitionEvidence.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import importlib.util
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
RHYTHM_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
RHYTHM_AUDIT = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/audit_rhythm_fields_v22.py"
TRUTH = HERE / "sor-notation-marks-truth-v23.json"
SCHEMA = "guitar-score.recognition.v23.notation-marks-audit/1"

REST_ANCHOR = (2.64, 1.0)
REST_MATCH_MAX_PT = 3.0
TUPLET_ANCHOR = (2.4, -3.2)
TUPLET_MATCH_MAX_PT = 3.0
ARC_MIN_IOU = 0.35


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_rhythm_audit():
    spec = importlib.util.spec_from_file_location("v22_audit", RHYTHM_AUDIT)
    if spec is None or spec.loader is None:
        raise SystemExit("cannot load v22 audit helpers")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def iou_and_cover(a: list[float], b: list[float]) -> tuple[float, float]:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    aa = (a[2] - a[0]) * (a[3] - a[1])
    bb = (b[2] - b[0]) * (b[3] - b[1])
    union = aa + bb - inter
    return (inter / union if union else 0.0), (inter / min(aa, bb) if min(aa, bb) else 0.0)


def best_one_to_one(
    raw_points: list[dict],
    truth_points: list[dict],
    distance_limit: float,
):
    candidates = []
    for ri, r in enumerate(raw_points):
        for ti, t in enumerate(truth_points):
            d = ((r["anchor_pt"][0] - t["anchor_pt"][0]) ** 2 + (r["anchor_pt"][1] - t["anchor_pt"][1]) ** 2) ** 0.5
            if d <= distance_limit:
                candidates.append((d, ri, ti))
    used_r: set[int] = set()
    used_t: set[int] = set()
    matches = []
    for d, ri, ti in sorted(candidates):
        if ri in used_r or ti in used_t:
            continue
        used_r.add(ri)
        used_t.add(ti)
        matches.append({"raw_index": ri, "truth_index": ti, "anchor_distance_pt": round(d, 3)})
    return matches, used_r, used_t


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--truth", type=Path, default=TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "notation-marks-audit.json")
    args = ap.parse_args()

    snap = json.loads(args.snapshot.read_text())
    truth = json.loads(args.truth.read_text())
    rhythm = json.loads(RHYTHM_TRUTH.read_text())
    if snap.get("schema") != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")
    if truth.get("schema") != "guitar-score.recognition.v23.notation-marks-truth/1":
        raise SystemExit("wrong v23 truth schema")
    if rhythm.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 rhythm truth schema")
    v22 = load_rhythm_audit()

    snap_by_key = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    truth_by_key = {(int(s["page"]), int(s["system"])): s for s in truth["systems"]}
    rhythm_by_key = {(int(s["page"]), int(s["system"])): s for s in rhythm["systems"]}
    if not (set(snap_by_key) == set(truth_by_key) == set(rhythm_by_key)):
        raise SystemExit("system sets differ")

    rest_rows: list[dict] = []
    rest_truth: list[dict] = []
    tuplet_rows: list[dict] = []
    tuplet_truth: list[dict] = []
    curve_rows: list[dict] = []
    arc_truth: list[dict] = []
    raw_tuplet3_stats = []
    per_system = []

    for key in sorted(snap_by_key):
        page, system_no = key
        rs = snap_by_key[key]
        ts = truth_by_key[key]
        rhythm_system = rhythm_by_key[key]
        cols, _, _ = v22.note_truth(rhythm_system)
        note_rows = [d for d in rs["detections"] if str(d["cls"]).startswith("note_")]
        top_px, top_votes = v22.estimate_top_px(note_rows, cols, 4.0)
        scale = 4.0

        raw_rest = [d for d in rs["detections"] if str(d["cls"]).startswith("rest_") or d["cls"] == "mRest_measure"]
        truth_rest = [m for m in ts["marks"] if str(m["kind"]).startswith("rest_")]
        for d in raw_rest:
            x0, y0, x1, y1 = d["xyxy"]
            rest_rows.append({
                "page": page, "system": system_no,
                "raw_box": [x0, y0, x1, y1],
                "raw_class": d["cls"], "raw_conf": d["conf"],
                "anchor_pt": [
                    round((x0 + x1) / 2.0 / scale, 4),
                    round(((y0 + y1) / 2.0 - top_px) / scale, 4),
                ],
            })
        for m in truth_rest:
            rest_truth.append({
                "page": page, "system": system_no, "mark_id": m["mark_id"],
                "kind": m["kind"], "glyph_name": m["glyph_name"],
                "anchor_pt": [round(m["x_pt"] + REST_ANCHOR[0], 4), round(m["y_pt"] + REST_ANCHOR[1], 4)],
            })

        raw_tuplet = [d for d in rs["detections"] if d["cls"] == "tupletNum"]
        truth_tuplet = [m for m in ts["marks"] if m["kind"] == "tuplet_numeral_3"]
        for d in raw_tuplet:
            x0, y0, x1, y1 = d["xyxy"]
            tuplet_rows.append({
                "page": page, "system": system_no,
                "raw_box": [x0, y0, x1, y1],
                "raw_class": d["cls"], "raw_conf": d["conf"],
                "anchor_pt": [
                    round((x0 + x1) / 2.0 / scale, 4),
                    round(((y0 + y1) / 2.0 - top_px) / scale, 4),
                ],
            })
        for m in truth_tuplet:
            tuplet_truth.append({
                "page": page, "system": system_no, "mark_id": m["mark_id"],
                "kind": m["kind"], "glyph_name": m["glyph_name"],
                "anchor_pt": [round(m["x_pt"] + TUPLET_ANCHOR[0], 4), round(m["y_pt"] + TUPLET_ANCHOR[1], 4)],
            })

        for row in [d for d in rs["detections"] if d["cls"] == "curve"]:
            x0, y0, x1, y1 = row["xyxy"]
            curve_rows.append({
                "page": page, "system": system_no, "raw_conf": row["conf"],
                "raw_box_pdf_pt": [
                    round(x0 / scale, 4),
                    round((y0 - top_px) / scale, 4),
                    round(x1 / scale, 4),
                    round((y1 - top_px) / scale, 4),
                ],
            })
        for arc in ts["crescent_arcs"]:
            arc_truth.append({"page": page, "system": system_no, **arc})

        # Descriptive only: raw tuplet_3 is not accepted as group truth.
        for row in [d for d in rs["detections"] if d["cls"] == "tuplet_3"]:
            x0, y0, x1, y1 = row["xyxy"]
            hit_noteheads = 0
            for n in rhythm_system["noteheads"]:
                nx = scale * (float(n["x_pt"]) + 3.1)
                ny = top_px + scale * float(n["y_pt"])
                if x0 - 2.0 <= nx <= x1 + 2.0 and y0 - 2.0 <= ny <= y1 + 2.0:
                    hit_noteheads += 1
            raw_tuplet3_stats.append({
                "page": page, "system": system_no,
                "raw_conf": row["conf"],
                "width_pt": round((x1 - x0) / scale, 3),
                "height_pt": round((y1 - y0) / scale, 3),
                "pdf_noteheads_inside_box_plus_2px": hit_noteheads,
            })

        per_system.append({
            "page": page, "system": system_no,
            "coordinate_top_px": top_px, "coordinate_top_mode_votes": top_votes,
            "raw_rest_rows": len(raw_rest),
            "truth_rest_glyphs": len(truth_rest),
            "raw_tuplet_num_rows": len(raw_tuplet),
            "truth_tuplet_numeral_3_glyphs": len(truth_tuplet),
            "raw_curve_rows": sum(1 for d in rs["detections"] if d["cls"] == "curve"),
            "truth_crescent_arcs": len(ts["crescent_arcs"]),
        })

    rest_matches, used_rr, used_rt = best_one_to_one(rest_rows, rest_truth, REST_MATCH_MAX_PT)
    for m in rest_matches:
        rest_rows[m["raw_index"]]["matched_truth_mark_id"] = rest_truth[m["truth_index"]]["mark_id"]
        rest_rows[m["raw_index"]]["matched_truth_kind"] = rest_truth[m["truth_index"]]["kind"]
        rest_rows[m["raw_index"]]["anchor_distance_pt"] = m["anchor_distance_pt"]
    rest_confusion: collections.Counter[tuple[str, str]] = collections.Counter()
    for ri, row in enumerate(rest_rows):
        tk = row.get("matched_truth_kind", "<no_rest_match>")
        rest_confusion[(row["raw_class"], tk)] += 1
    rest_tp = len(rest_matches)
    rest_fp_rows = [r for ri, r in enumerate(rest_rows) if ri not in used_rr]
    rest_fn_marks = [r for ti, r in enumerate(rest_truth) if ti not in used_rt]

    tuplet_matches, used_tr, used_tt = best_one_to_one(tuplet_rows, tuplet_truth, TUPLET_MATCH_MAX_PT)
    for m in tuplet_matches:
        tuplet_rows[m["raw_index"]]["matched_truth_mark_id"] = tuplet_truth[m["truth_index"]]["mark_id"]
        tuplet_rows[m["raw_index"]]["anchor_distance_pt"] = m["anchor_distance_pt"]
    tuplet_fp_rows = [r for ri, r in enumerate(tuplet_rows) if ri not in used_tr]
    tuplet_fn_marks = [r for ti, r in enumerate(tuplet_truth) if ti not in used_tt]

    # One-to-one greedy IoU matching for raw curve candidates vs printed crescent geometry.
    arc_pairs = []
    for ri, r in enumerate(curve_rows):
        for ti, t in enumerate(arc_truth):
            if r["page"] != t["page"] or r["system"] != t["system"]:
                continue
            ov, cover = iou_and_cover(r["raw_box_pdf_pt"], t["bbox_pt"])
            if ov >= ARC_MIN_IOU:
                arc_pairs.append((ov, cover, ri, ti))
    used_cr: set[int] = set()
    used_ct: set[int] = set()
    curve_matches = []
    for ov, cover, ri, ti in sorted(arc_pairs, reverse=True):
        if ri in used_cr or ti in used_ct:
            continue
        used_cr.add(ri)
        used_ct.add(ti)
        curve_matches.append({"raw_index": ri, "truth_index": ti, "iou": round(ov, 4), "raw_box_cover": round(cover, 4)})
    curve_unmatched_raw = [r for ri, r in enumerate(curve_rows) if ri not in used_cr]
    curve_unmatched_truth = [r for ti, r in enumerate(arc_truth) if ti not in used_ct]

    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only audit of raw rest / tupletNum / curve candidates against "
            "independent v23 PDF glyph/vector geometry on six already-seen Sor "
            "pages. Research evidence only; not full rhythm or K1-K6 acceptance."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "marks_truth": str(args.truth.relative_to(REPO)),
            "marks_truth_sha256": sha(args.truth),
            "rhythm_truth_sha256": sha(RHYTHM_TRUTH),
            "v22_audit_helper_sha256": sha(RHYTHM_AUDIT),
            "raw_snapshot_prediction_sha256": snap["prediction_sha256"],
            "source_pdf_sha256": truth["source_pdf_sha256"],
        },
        "method": {
            "coordinate_association": (
                "Per-system top offset is the v22 mode of raw-note-centre-y minus "
                "4*PDF-note-y (needed only to compare detector geometry with PDF). "
                "Raw boxes are converted to PDF points at 4 px/pt."
            ),
            "rest_match": (
                "One-to-one nearest anchor; expected raw centre=(PDF glyph origin "
                "+ [2.64,1.00] pt), Euclidean <=3.0 pt. Association uses geometry "
                "only, never raw class names."
            ),
            "tuplet_numeral_match": (
                "One-to-one nearest anchor; expected raw centre=(PDF glyph origin "
                "+ [2.40,-3.20] pt), Euclidean <=3.0 pt; no raw class names."
            ),
            "curve_arc_match": (
                "One-to-one greedy PDF-space box IoU >=0.35 between raw curve "
                "boxes and filled 3-cubic-Bezier crescent arc drawing boxes."
            ),
        },
        "summary": {
            "rests": {
                "truth_glyphs_total": len(rest_truth),
                "truth_by_kind": dict(sorted(collections.Counter(r["kind"] for r in rest_truth).items())),
                "raw_rows_total": len(rest_rows),
                "matched_true_positive_rows": rest_tp,
                "raw_false_positive_rows": len(rest_fp_rows),
                "truth_false_negative_glyphs": len(rest_fn_marks),
                "recall_pct": round(100.0 * rest_tp / len(rest_truth), 3),
                "precision_pct": round(100.0 * rest_tp / len(rest_rows), 3),
                "confusion_raw_class_then_truth_kind": {
                    f"{rk}__{tk}": v for (rk, tk), v in sorted(rest_confusion.items())
                },
                "true_match_anchor_distance_pt_range": [
                    min((r["anchor_distance_pt"] for r in rest_rows if "anchor_distance_pt" in r), default=None),
                    max((r["anchor_distance_pt"] for r in rest_rows if "anchor_distance_pt" in r), default=None),
                ],
                "true_match_raw_conf_range": [
                    min((r["raw_conf"] for r in rest_rows if "matched_truth_mark_id" in r), default=None),
                    max((r["raw_conf"] for r in rest_rows if "matched_truth_mark_id" in r), default=None),
                ],
                "false_positive_raw_conf_range": [
                    min((r["raw_conf"] for r in rest_fp_rows), default=None),
                    max((r["raw_conf"] for r in rest_fp_rows), default=None),
                ],
                "false_positive_rows": rest_fp_rows,
                "false_negative_glyphs": rest_fn_marks,
            },
            "tuplet_numeral_3": {
                "truth_glyphs_total": len(tuplet_truth),
                "raw_rows_total": len(tuplet_rows),
                "matched_true_positive_rows": len(tuplet_matches),
                "raw_false_positive_rows": len(tuplet_fp_rows),
                "truth_false_negative_glyphs": len(tuplet_fn_marks),
                "recall_pct": round(100.0 * len(tuplet_matches) / len(tuplet_truth), 3),
                "precision_pct": round(100.0 * len(tuplet_matches) / len(tuplet_rows), 3),
                "matched_true_positive_conf_range": [
                    min((tuplet_rows[m["raw_index"]]["raw_conf"] for m in tuplet_matches), default=None),
                    max((tuplet_rows[m["raw_index"]]["raw_conf"] for m in tuplet_matches), default=None),
                ],
                "false_positive_rows": tuplet_fp_rows,
                "false_negative_glyphs": tuplet_fn_marks,
                "raw_tuplet_3_not_group_truth": raw_tuplet3_stats,
                "raw_tuplet_3_statement": (
                    "The eight raw class tuplet_3 boxes are not a one-to-one "
                    "representation of the twenty printed numeral marks: six are "
                    "sub-notehead size and two are wide boxes spanning noteheads. "
                    "They are not used as tuplet group-extent truth."
                ),
            },
            "crescent_arcs": {
                "truth_arcs_total": len(arc_truth),
                "raw_curve_rows_total": len(curve_rows),
                "matched_true_positive_rows": len(curve_matches),
                "raw_rows_without_arc_match": len(curve_unmatched_raw),
                "truth_arcs_without_raw_match": len(curve_unmatched_truth),
                "recall_pct": round(100.0 * len(curve_matches) / len(arc_truth), 3),
                "raw_curve_match_rate_pct": round(100.0 * len(curve_matches) / len(curve_rows), 3),
                "raw_rows_without_arc_match_conf_range": [
                    min((r["raw_conf"] for r in curve_unmatched_raw), default=None),
                    max((r["raw_conf"] for r in curve_unmatched_raw), default=None),
                ],
                "raw_rows_without_arc_match_with_conf_ge_0_5": [
                    r for r in curve_unmatched_raw if float(r["raw_conf"]) >= 0.5
                ],
                "truth_arcs_without_raw_match_boxes_pt": [r["bbox_pt"] for r in curve_unmatched_truth],
                "semantic_limit": (
                    "The 75 printed crescents are arc geometry only. This audit "
                    "does not label them tie vs slur and does not classify raw "
                    "curve as either; no pitch/voice-based semantic inference is used."
                ),
            },
        },
        "per_system": per_system,
        "limits": [
            "Six already-seen Sor pages, not a new blind set.",
            "Truth is independent of raw detector but shares the original Sibelius PDF with v12/v22 truth.",
            "The source has no printed quarter-rest glyph and no hollow-notehead glyph in these six pages; no wider inventory is claimed.",
            "Solid block rest is not assigned whole/measure-rest duration here; it coexists with other pitched notes in the same measure on this sample.",
            "Numeral 3 marks are verified as printed numeral glyphs; tuplet ratio, group extent and onset/duration remain unclaimed.",
            "Crescent arcs are geometry only; tie vs slur semantics are not asserted.",
            "No threshold, detector, bridge, frozen contract, product code, LineResult, Score, evidence pack or model was changed; D-046..D-058 remain unfixed by this round.",
        ],
    }
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    s = result["summary"]
    print(
        f"rests={s['rests']['matched_true_positive_rows']}/{s['rests']['truth_glyphs_total']} "
        f"raw={s['rests']['raw_rows_total']} "
        f"tuplet_num={s['tuplet_numeral_3']['matched_true_positive_rows']}/{s['tuplet_numeral_3']['truth_glyphs_total']} "
        f"raw_curve_arcs={s['crescent_arcs']['matched_true_positive_rows']}/{s['crescent_arcs']['truth_arcs_total']} "
        f"raw_curves={s['crescent_arcs']['raw_curve_rows_total']}"
    )


if __name__ == "__main__":
    main()
