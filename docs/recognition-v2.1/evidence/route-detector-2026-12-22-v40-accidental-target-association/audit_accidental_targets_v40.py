#!/usr/bin/env python3
"""v40: read-only geometric target association for the 56 true accidentals.

Uses the corrected truth from v39 and v25 notehead-position truth. Writes one
JSON report. Candidate note-position keys are audit coordinates, NOT formal
LineResult event IDs; no LineResult/Score/evidence is produced.
"""
from __future__ import annotations

import collections
import hashlib
import json
import os
import sys
from pathlib import Path

ROOT = (Path(os.environ["V40_ROOT"]).resolve() if os.environ.get("V40_ROOT")
        else Path(__file__).resolve().parents[4])
EV = ROOT / "docs/recognition-v2.1/evidence"
INPUTS = {
    "v25_rhythm_audit": EV / "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json",
    "v34_accidental_truth": EV / "route-detector-2026-12-22-v34-accidental-glyph-audit/sor-accidental-glyph-truth-v34.json",
    "v34_accidental_audit": EV / "route-detector-2026-12-22-v34-accidental-glyph-audit/accidental-glyph-audit-v34.json",
    "v39_correction": EV / "route-detector-2026-12-22-v39-aring-flat-correction/aring-flat-correction-v39.json",
}
OUT = (Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else
       Path(__file__).resolve().parent / "accidental-target-association-v40.json")
Y_EPS = 0.0001
X_EPS = 0.0001


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(v: float) -> float:
    return round(float(v), 4)


data = {k: json.loads(p.read_text(encoding="utf-8")) for k, p in INPUTS.items()}
v25 = data["v25_rhythm_audit"]
v34t = data["v34_accidental_truth"]
v34a = data["v34_accidental_audit"]
v39 = data["v39_correction"]

# Verify the corrected truth is exactly the non-flat inline set.
corrected = v39["evidence"]["corrected_inline_accidental_truth"]
assert corrected["total"] == 56
assert corrected["by_kind"] == {
    "sharp": 41, "natural": 8, "flat": 0, "double_sharp_x": 7,
}
inline = [g for g in v34t["accidental_like_glyphs"]
          if g["context"] == "inline_note_area_glyph"]
glyphs = [g for g in inline if g["glyph_kind"] != "flat"]
assert len(glyphs) == 56
assert collections.Counter(g["glyph_kind"] for g in glyphs) == {
    "sharp": 41, "natural": 8, "double_sharp_x": 7,
}
assert all(g["glyph_char"] != "å" and g["glyph_name"] != "aring" for g in glyphs)
assert len(inline) - len(glyphs) == 15
glyph_ids = {g["accidental_glyph_id"] for g in glyphs}
assert len(glyph_ids) == 56

# v25 has 151 measures / 714 visible slots / 1107 distinct notehead positions.
measures = v25["measures"]
assert len(measures) == 151
assert sum(len(m["visible_slots_in_x_order"]) for m in measures) == 714
heads = []
systems = collections.defaultdict(list)
for m in measures:
    systems[(m["page"], m["system"])].append(m)
    for slot in m["visible_slots_in_x_order"]:
        for member in slot.get("members", []):
            heads.append({**member, "page": m["page"], "system": m["system"],
                          "measure_id": m["measure_id"]})
assert len(heads) == 1107
position_keys = {(h["page"], h["system"], h["x_pt"], h["y_pt"]) for h in heads}
assert len(position_keys) == 1107
assert collections.Counter(h["evidence_role"] for h in heads) == {
    "ordinary_regular_notehead": 1088, "small_grace_ornament": 17,
    "ordinary_coincident_unison": 2,
}
for rows in systems.values():
    rows.sort(key=lambda m: m["right_boundary_x_pt"])

# Raw same-class candidate per true glyph: 50/56 exist; no raw row has attrs.
matched_rows = {r["matched_inline_accidental_id"]: r
                for r in v34a["matched_raw_rows"]}
assert len(matched_rows) == 50 and set(matched_rows) <= glyph_ids
assert all(r["raw_cls_matches_glyph_kind"] and not r["has_attrs"]
           for r in matched_rows.values())


def enclosing_measure(g):
    rows = systems[(g["page"], g["system"])]
    x = g["origin_pt"][0]
    previous = None
    for m in rows:
        left = previous["right_boundary_x_pt"] if previous else float("-inf")
        right = m["right_boundary_x_pt"]
        if left <= x < right:
            return m
        previous = m
    raise AssertionError(f"no measure encloses glyph origin x={x}: {g['accidental_glyph_id']}")


rows_out = []
dy_values, dx_origin, dx_bbox, margins_to_measure_right = [], [], [], []
second_gaps = []
same_y_count_hist = collections.Counter()
target_keys = []
for g in glyphs:
    ox, oy = g["origin_pt"]
    bbox_right = g["font_bbox_pt"][2]
    same_staff = [h for h in heads
                  if h["page"] == g["page"] and h["system"] == g["system"]]
    aligned_right = [h for h in same_staff
                     if h["x_pt"] > ox and abs(h["y_pt"] - oy) <= Y_EPS]
    assert aligned_right, g["accidental_glyph_id"]
    min_x = min(h["x_pt"] for h in aligned_right)
    nearest = [h for h in aligned_right if abs(h["x_pt"] - min_x) <= X_EPS]
    assert len(nearest) == 1, (g["accidental_glyph_id"], nearest)
    target = nearest[0]
    assert bbox_right < target["x_pt"]
    second_xs = sorted(h["x_pt"] for h in aligned_right
                       if h["x_pt"] > min_x + X_EPS)
    second_gap = r4(second_xs[0] - min_x) if second_xs else None
    if second_gap is not None:
        second_gaps.append(second_gap)
    owner = enclosing_measure(g)
    assert owner["measure_id"] == target["measure_id"]
    raw = matched_rows.get(g["accidental_glyph_id"])
    target_key = f"{target['measure_id']}:x={target['x_pt']:.2f}:y={target['y_pt']:.2f}"
    target_keys.append((target["measure_id"], target["x_pt"], target["y_pt"]))
    dy = abs(target["y_pt"] - oy)
    dxo = target["x_pt"] - ox
    dxb = target["x_pt"] - bbox_right
    right_margin = owner["right_boundary_x_pt"] - ox
    dy_values.append(dy)
    dx_origin.append(dxo)
    dx_bbox.append(dxb)
    margins_to_measure_right.append(right_margin)
    same_y_count_hist[len(aligned_right)] += 1
    rows_out.append({
        "accidental_glyph_id": g["accidental_glyph_id"],
        "glyph_kind": g["glyph_kind"], "glyph_char": g["glyph_char"],
        "page": g["page"], "system": g["system"], "font": g["font"],
        "origin_pt": [ox, oy], "font_bbox_pt": g["font_bbox_pt"],
        "same_y_note_positions_to_right_count": len(aligned_right),
        "nearest_same_y_note_position_key": target_key,
        "candidate_target": {
            "measure_id": target["measure_id"], "x_pt": target["x_pt"],
            "y_pt": target["y_pt"], "truth_pitch": target["truth_pitch"],
            "evidence_role": target["evidence_role"],
        },
        "target_minus_origin_dx_pt": r4(dxo),
        "target_minus_font_bbox_right_dx_pt": r4(dxb),
        "target_y_minus_origin_y_pt": r4(target["y_pt"] - oy),
        "next_same_y_position_gap_pt": second_gap,
        "target_in_same_measure_interval_as_origin": True,
        "origin_to_measure_right_boundary_pt": r4(right_margin),
        "raw_same_class_binding": None if raw is None else {
            "raw_row_id": raw["raw_row_id"], "raw_cls": raw["raw_cls"],
            "raw_conf": raw["raw_conf"], "raw_bbox_pdf_pt": raw["raw_bbox_pdf_pt"],
        },
        "formal_event_id": None,
    })

assert len(set(target_keys)) == 56, "each true accidental has a distinct target position"
assert max(dy_values) <= Y_EPS
assert all(t["evidence_role"] == "ordinary_regular_notehead" for t in
           [r["candidate_target"] for r in rows_out])
assert all(r["target_minus_origin_dx_pt"] > 0 for r in rows_out)

raw_bound = sum(1 for r in rows_out if r["raw_same_class_binding"])
by_kind = {}
for kind in ("sharp", "natural", "double_sharp_x"):
    subset = [r for r in rows_out if r["glyph_kind"] == kind]
    by_kind[kind] = {
        "glyphs": len(subset),
        "unique_geometric_targets": sum(
            1 for r in subset if r["nearest_same_y_note_position_key"]),
        "raw_same_class_bound": sum(1 for r in subset if r["raw_same_class_binding"]),
        "without_raw_same_class_binding": sum(
            1 for r in subset if not r["raw_same_class_binding"]),
    }
assert by_kind["sharp"]["raw_same_class_bound"] == 41
assert by_kind["natural"]["raw_same_class_bound"] == 8
assert by_kind["double_sharp_x"]["raw_same_class_bound"] == 1
assert by_kind["double_sharp_x"]["without_raw_same_class_binding"] == 6

report = {
    "schema": "guitar-score.recognition.v40.accidental-target-association/1",
    "scope": "Six already-seen Sor pages; read-only geometric association, not a blind test or acceptance.",
    "method": "After v39 removed 15 aring glyphs, search v25 notehead truth in the same staff for positions to the right of each true accidental at the same recorded y; take the unique nearest x. Candidate keys are audit coordinates, not formal LineResult event IDs.",
    "inputs_sha256": {k: sha256(p) for k, p in INPUTS.items()},
    "summary": {
        "true_inline_accidentals_examined": 56,
        "with_at_least_one_same_y_position_to_right": 56,
        "unique_nearest_same_y_position": 56,
        "nearest_tie": 0,
        "unassociated": 0,
        "distinct_target_note_positions": len(set(target_keys)),
        "targets_shared_by_multiple_accidentals": 0,
        "target_in_same_measure_interval": 56,
        "target_evidence_roles": {"ordinary_regular_notehead": 56},
        "max_abs_target_y_minus_origin_y_pt": r4(max(dy_values)),
        "dx_origin_to_target_pt_range": [r4(min(dx_origin)), r4(max(dx_origin))],
        "dx_font_bbox_right_to_target_pt_range": [r4(min(dx_bbox)), r4(max(dx_bbox))],
        "origin_to_measure_right_boundary_pt_range": [
            r4(min(margins_to_measure_right)), r4(max(margins_to_measure_right))],
        "same_y_positions_to_right_count_histogram": dict(sorted(same_y_count_hist.items())),
        "next_same_y_position_gap_when_present_pt_range": [
            r4(min(second_gaps)), r4(max(second_gaps))],
        "raw_same_class_bound": raw_bound,
        "without_raw_same_class_binding": 56 - raw_bound,
        "formal_event_ids_available": 0,
        "candidate_bindings_claimable_as_formal_event_ids": 0,
    },
    "by_glyph_kind": by_kind,
    "associations": rows_out,
    "limitations": [
        "Nearest same-staff, same-y note position to the right is a geometric candidate, not proof of pitch alteration, accidental scope, or final pitch.",
        "The 56 targets come from v25/v22 PDF truth positions and are not accepted LineResult events; no event ID is assigned or fabricated.",
        "50 glyphs have a same-class raw row (attached confidence); 6 double-sharp glyphs have none. Raw conf is uncalibrated and only that 50-row subset has a detector score.",
        "A formal accidental observation also needs a contract-admitted full-object bbox and event reference; v37/Q-01 and O-01–O-04 remain undecided.",
        "Six already-seen pages only; no general accuracy, blind test, K1–K6, or product claim.",
    ],
    "boundary": "No contract/draft/schema/parser/KMP/product/threshold/model change; no LineResult, Score, MusicXML, AcceptedPage or evidence produced; D-046–D-086 remain untriaged/unfixed.",
}
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True,
                          separators=(",", ":")) + "\n", encoding="utf-8")
print(f"wrote {OUT} ({sha256(OUT)})")
