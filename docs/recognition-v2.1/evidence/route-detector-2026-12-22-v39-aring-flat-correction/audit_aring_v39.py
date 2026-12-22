#!/usr/bin/env python3
"""v39: cross-check v34's "inline flat" glyphs against v25's aring ornaments.

Read-only audit over two already-persisted PDF truth snapshots. Writes one JSON
report; never edits v25/v34/v38 files, contracts, KMP, or product code.
"""
from __future__ import annotations

import collections
import hashlib
import json
import os
import sys
from pathlib import Path

ROOT = (Path(os.environ["V39_ROOT"]).resolve() if os.environ.get("V39_ROOT")
        else Path(__file__).resolve().parents[4])
EV = ROOT / "docs/recognition-v2.1/evidence"
INPUTS = {
    "v25_rhythm_truth": EV / "route-detector-2026-12-22-v25-rhythm-reconciliation/sor-rhythm-reconciliation-truth-v25.json",
    "v34_accidental_truth": EV / "route-detector-2026-12-22-v34-accidental-glyph-audit/sor-accidental-glyph-truth-v34.json",
    "v34_accidental_audit": EV / "route-detector-2026-12-22-v34-accidental-glyph-audit/accidental-glyph-audit-v34.json",
    "v38_preflight": EV / "route-detector-2026-12-22-v38-observation-preflight/observations-preflight-v38.json",
}
OUT = (Path(sys.argv[1]).resolve() if len(sys.argv) > 1
       else Path(__file__).resolve().parent / "aring-flat-correction-v39.json")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(value: float) -> float:
    return round(float(value), 4)


def pct(num: int, den: int):
    return None if den == 0 else r4(100.0 * num / den)


data = {k: json.loads(p.read_text(encoding="utf-8")) for k, p in INPUTS.items()}
v25 = data["v25_rhythm_truth"]
v34t = data["v34_accidental_truth"]
v34a = data["v34_accidental_audit"]
v38 = data["v38_preflight"]

# v34's shape-only classification: every inline "flat" is Type3 å /aring.
all_v34 = v34t["accidental_like_glyphs"]
inline = [g for g in all_v34 if g["context"] == "inline_note_area_glyph"]
key_sig = [g for g in all_v34 if g["context"] == "key_signature_group_glyph"]
v34_flats = [g for g in inline if g["glyph_kind"] == "flat"]
assert len(all_v34) == 174 and len(inline) == 71 and len(key_sig) == 103
assert collections.Counter(g["glyph_kind"] for g in inline) == {
    "sharp": 41, "natural": 8, "flat": 15, "double_sharp_x": 7,
}
assert len(v34_flats) == 15
assert all(g["glyph_char"] == "å" and g["glyph_name"] == "aring" for g in v34_flats)
assert sum(1 for g in all_v34 if g["glyph_char"] == "å") == 15
assert not any(g["glyph_char"] == "å" for g in key_sig)

# v25, independently extracted from the PDF, already accounts for every å:
# 15 aring glyphs, one at the top of each of 15 single-head grace short stems.
grace_heads = v25["small_grace_heads"]
grace_groups = v25["small_grace_groups"]
aring_rows = []
for head in grace_heads:
    for glyph in head["aring_glyphs"]:
        aring_rows.append((head, glyph))
assert len(grace_heads) == 17 and len(aring_rows) == 15
assert collections.Counter(len(h["aring_glyphs"]) for h in grace_heads) == {0: 2, 1: 15}
assert collections.Counter(g["head_count"] for g in grace_groups) == {1: 15, 2: 1}
assert collections.Counter(g["aring_glyph_count"] for g in grace_groups) == {0: 1, 1: 15}
assert all(h["visible_head_role"] == "small_grace_ornament_head_with_visible_short_stem"
           for h, _ in aring_rows)
assert all(g["char"] == "å" for _, g in aring_rows)

# Exact origin/font identity makes the overlap bijective; bboxes differ only by
# stored decimal precision. Each v25 aring has a stem whose top is its origin.
def origin_key(page, system, font, origin) -> tuple:
    return (int(page), int(system), str(font), round(float(origin[0]), 2),
            round(float(origin[1]), 2))


v34_by_key = {
    origin_key(g["page"], g["system"], g["font"], g["origin_pt"]): g
    for g in v34_flats
}
v25_by_key = {
    origin_key(h["page"], h["system"], g["font"], g["origin_pt"]): (h, g)
    for h, g in aring_rows
}
assert len(v34_by_key) == len(v25_by_key) == 15
assert set(v34_by_key) == set(v25_by_key)
max_bbox_delta = 0.0
for key, fg in v34_by_key.items():
    ag = v25_by_key[key][1]
    assert fg["glyph_char"] == ag["char"] == "å" and fg["font"] == ag["font"]
    max_bbox_delta = max(max_bbox_delta, max(
        abs(float(a) - float(b)) for a, b in zip(fg["font_bbox_pt"], ag["bbox_pt"])
    ))
assert max_bbox_delta < 0.001

alignment = []
for head, glyph in aring_rows:
    stem = head["short_stem"]
    dx = r4(float(glyph["origin_pt"][0]) - float(stem["x_pt"]))
    dy = r4(float(glyph["origin_pt"][1]) - float(stem["y0_pt"]))
    dy_head = r4(float(head["head_y_pt"]) - float(stem["y1_pt"]))
    offset = r4(float(stem["x_pt"]) - float(head["head_x_pt"]))
    assert dx == 0.0 and dy == 0.0 and dy_head == 0.0
    assert 3.0 < offset < 4.0 and r4(stem["length_pt"]) == 10.0
    assert head["stem_beam_count"] == 0
    assert head["visible_grace_mark_kind"] == \
        "single_aring_music_glyph_adjacent_to_stem_top_no_beam"
    alignment.append({
        "page": head["page"], "system": head["system"],
        "origin_pt": glyph["origin_pt"], "font": glyph["font"],
        "stem_x_pt": stem["x_pt"], "stem_y0_pt": stem["y0_pt"],
        "stem_y1_pt": stem["y1_pt"], "grace_head_pt": [head["head_x_pt"], head["head_y_pt"]],
        "aring_origin_minus_stem_top_pt": [dx, dy],
        "stem_x_minus_grace_head_x_pt": offset,
        "stem_length_pt": stem["length_pt"],
        "stem_beam_count": head["stem_beam_count"],
    })
offsets = [x["stem_x_minus_grace_head_x_pt"] for x in alignment]
assert all(x["aring_origin_minus_stem_top_pt"] == [0.0, 0.0] for x in alignment)
assert len({x["stem_length_pt"] for x in alignment}) == 1

# Recompute raw metrics after removing the 15 non-accidentals from truth.
matched = v34a["matched_raw_rows"]
false_rows = v34a["false_raw_rows"]
missed = v34a["missed_inline_accidental_glyphs"]
assert len(matched) == 50 and len(false_rows) == 15 and len(missed) == 21
assert not any(r["glyph_kind"] == "flat" for r in matched)
assert sum(1 for g in missed if g["glyph_kind"] == "flat") == 15
assert collections.Counter(g["glyph_kind"] for g in missed) == {
    "flat": 15, "double_sharp_x": 6,
}
raw_counts = collections.Counter(r["raw_cls"] for r in matched + false_rows)
matched_counts = collections.Counter(r["glyph_kind"] for r in matched)
missed_counts = collections.Counter(g["glyph_kind"] for g in missed
                                    if g["glyph_kind"] != "flat")
assert dict(raw_counts) == {
    "accid_sharp": 48, "accid_natural": 9, "accid_flat": 5, "accid_dsharp": 3,
}
assert dict(matched_counts) == {"sharp": 41, "natural": 8, "double_sharp_x": 1}
assert dict(missed_counts) == {"double_sharp_x": 6}

truth_corrected = {"sharp": 41, "natural": 8, "flat": 0, "double_sharp_x": 7}
class_map = {
    "sharp": "accid_sharp", "natural": "accid_natural",
    "flat": "accid_flat", "double_sharp_x": "accid_dsharp",
}
per_class = {}
for kind, raw_cls in class_map.items():
    rr = raw_counts[raw_cls]
    tt = truth_corrected[kind]
    mm = matched_counts.get(kind, 0)
    per_class[raw_cls] = {
        "truth_glyph_kind": kind,
        "raw_rows": rr, "corrected_true_inline_glyphs": tt,
        "raw_rows_matched_to_true_glyph": mm,
        "false_raw_rows": rr - mm, "missed_true_inline_glyphs": tt - mm,
        "raw_precision_pct": pct(mm, rr),
        "inline_glyph_recall_pct": pct(mm, tt),
    }
assert sum(v["raw_rows"] for v in per_class.values()) == 65
assert sum(v["corrected_true_inline_glyphs"] for v in per_class.values()) == 56
assert sum(v["raw_rows_matched_to_true_glyph"] for v in per_class.values()) == 50

raw_flat_false = [r for r in false_rows if r["raw_cls"] == "accid_flat"]
assert len(raw_flat_false) == 5
raw_truth = v38["kinds"][0]["observed_truth"]
assert v38["kinds"][0]["kind"] == "accidental"
assert raw_truth["inline_glyphs_total"] == 71 and raw_truth["by_kind"]["flat"] == 15
assert v38["summary"]["observation_kinds"] == 8
assert v38["summary"]["kinds_with_complete_object_from_existing_evidence"] == 0

report = {
    "schema": "guitar-score.recognition.v39.aring-flat-correction/1",
    "scope": "Six already-seen Sor pages; read-only truth cross-check, not a new blind run or product accuracy.",
    "method": "Require bijective match of v34 inline flat-shaped glyphs to v25 aring ornaments by page/system/font/origin, verify aring coincides with the top of each 10pt grace short stem, then recompute v34 raw metrics with corrected truth.",
    "inputs_sha256": {k: sha256(p) for k, p in INPUTS.items()},
    "evidence": {
        "v34_shape_classification": {
            "accidental_like_glyphs_total": 174, "key_signature_glyphs": 103,
            "inline_glyphs_total": 71, "inline_flat_shaped_glyphs": 15,
            "all_inline_flat_shaped_char": "å", "all_inline_flat_shaped_font_glyph_name": "aring",
        },
        "v25_geometry": {
            "small_grace_heads": 17, "aring_glyphs": 15,
            "heads_with_one_aring": 15, "heads_without_aring": 2,
            "grace_groups": {"single_head": 15, "beamed_pair": 1},
            "aring_groups": {"one_each_single_head_group": 15, "beamed_pair_group": 0},
        },
        "crosswalk": {
            "matched_v34_flat_shaped_to_v25_aring": 15,
            "bijection_by_page_system_font_origin": True,
            "max_stored_bbox_delta_pt": r4(max_bbox_delta),
        },
        "aring_stem_alignment": {
            "count": len(alignment),
            "all_origin_x_equals_stem_x": True,
            "all_origin_y_equals_stem_y0": True,
            "all_stem_y1_equals_grace_head_y": True,
            "all_stems_length_pt": alignment[0]["stem_length_pt"],
            "all_stems_beam_count_zero": True,
            "stem_x_minus_grace_head_x_pt_range": [min(offsets), max(offsets)],
            "rows": alignment,
        },
        "corrected_inline_accidental_truth": {
            "total": 56, "by_kind": truth_corrected,
            "flat_instances": 0,
            "withdrawn_from_accidental_truth": 15,
            "withdrawn_reason": "all 15 are å/aring ornament glyphs at the top of grace-note short stems, not flat accidentals",
        },
    },
    "corrected_raw_metrics": {
        "raw_rows_total": 65, "raw_rows_matched_to_true_inline_glyph": 50,
        "false_raw_rows": 15, "missed_true_inline_glyphs": 6,
        "raw_precision_pct": pct(50, 65), "inline_glyph_recall_pct": pct(50, 56),
        "per_raw_class": per_class,
        "raw_accid_flat": {
            "raw_rows": 5, "matched_to_true_flat": 0, "false_positive_rows": 5,
            "precision_pct": 0.0, "recall_pct": None,
            "recall_reason": "corrected true inline flat count is zero; recall has no denominator",
            "false_row_details": [
                {"raw_row_id": r["raw_row_id"], "raw_conf": r["raw_conf"],
                 "classification": r["classification"]} for r in raw_flat_false
            ],
        },
    },
    "downstream_claims_superseded": {
        "v34_audit": {
            "old_inline_truth_glyphs_total": 71, "old_inline_truth_by_kind": raw_truth["by_kind"],
            "old_missed_inline_truth_glyphs_total": 21,
            "old_overall_recall_pct": v34a["summary"]["candidate_level_on_six_seen_pages_only"]["recall_pct_inline_glyphs"],
            "corrected_inline_truth_glyphs_total": 56,
            "corrected_inline_truth_by_kind": truth_corrected,
            "corrected_missed_true_inline_glyphs": 6,
            "corrected_overall_recall_pct": pct(50, 56),
        },
        "v38_accidental_observed_truth": {
            "old_inline_glyphs_total": raw_truth["inline_glyphs_total"],
            "old_by_kind": raw_truth["by_kind"],
            "old_existing_raw_missed_true_inline": 21,
            "corrected_inline_glyphs_total": 56,
            "corrected_by_kind": truth_corrected,
            "corrected_existing_raw_missed_true_inline": 6,
            "zero_of_eight_complete_objects_still_holds": bool(
                v38["summary"]["kinds_with_complete_object_from_existing_evidence"] == 0
            ),
            "reason": "event_ids remains missing for every true accidental; there are no flat glyphs to emit.",
        },
        "D-079": {
            "unchanged": "raw accid_flat 5/5 false; precision 0/5",
            "withdrawn": "15 true inline flats missed; recall 0/15",
            "corrected": "0 true inline flats in the six pages; recall not defined",
        },
    },
    "boundary": "No defects fixed, thresholds changed, draft schema edited, or LineResult/Score/evidence produced. D-046–D-085 remain; this audit records evidence defect D-086 and a correction to D-079's recalled-truth premise.",
}
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n",
               encoding="utf-8")
print(f"wrote {OUT} ({sha256(OUT)})")
