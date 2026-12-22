#!/usr/bin/env python3
"""v38: can Q-01's proposed observations be populated from existing evidence?

Read-only preflight over the v37 non-authoritative LineResult 1.1 draft and
existing v16/v20/v25/v26/v31/v33/v34 evidence. Writes one JSON report beside
this file. Never writes a LineResult, Score, MusicXML, AcceptedPage or
RecognitionEvidence, and never edits contracts/, KMP or product code.
"""
from __future__ import annotations

import collections
import hashlib
import json
import os
import sys
from pathlib import Path

ROOT = (Path(os.environ["V38_ROOT"]).resolve() if os.environ.get("V38_ROOT")
        else Path(__file__).resolve().parents[4])
EVID = ROOT / "docs/recognition-v2.1/evidence"
REPORT = (Path(sys.argv[1]).resolve() if len(sys.argv) > 1
          else Path(__file__).resolve().parent / "observations-preflight-v38.json")
PROPOSAL = ROOT / "docs/recognition-v2.1/proposals/line-result-1.1.proposal.schema.json"

INPUTS = {
    "v37_proposal_schema": PROPOSAL,
    "v16_confidence_audit": EVID / "route-detector-2026-12-22-v16-confidence-audit/confidence-audit.json",
    "v20_raw_snapshot": EVID / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json",
    "v24_notation_truth": EVID / "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json",
    "v25_rhythm_audit": EVID / "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json",
    "v25_rhythm_truth": EVID / "route-detector-2026-12-22-v25-rhythm-reconciliation/sor-rhythm-reconciliation-truth-v25.json",
    "v26_raw_reconciliation": EVID / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json",
    "v31_symbols_truth": EVID / "route-detector-2026-12-22-v31-remaining-symbols-audit/sor-remaining-symbols-truth-v31.json",
    "v31_symbols_audit": EVID / "route-detector-2026-12-22-v31-remaining-symbols-audit/remaining-symbols-audit-v31.json",
    "v33_articulation_truth": EVID / "route-detector-2026-12-22-v33-articulation-fermata-audit/sor-articulation-vector-truth-v33.json",
    "v34_accidental_audit": EVID / "route-detector-2026-12-22-v34-accidental-glyph-audit/accidental-glyph-audit-v34.json",
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(key: str):
    return json.loads(INPUTS[key].read_text(encoding="utf-8"))


schema = load("v37_proposal_schema")
v16 = load("v16_confidence_audit")
v20 = load("v20_raw_snapshot")
v24t = load("v24_notation_truth")
v25 = load("v25_rhythm_audit")
v25t = load("v25_rhythm_truth")
v26 = load("v26_raw_reconciliation")
v31t = load("v31_symbols_truth")
v31 = load("v31_symbols_audit")
v33t = load("v33_articulation_truth")
v34 = load("v34_accidental_audit")

COMMON = ["id", "kind", "bbox", "confidence", "event_ids"]
DEFS = {
    "accidental": ("accidentalObservation", ["glyph"]),
    "stem": ("stemObservation", ["direction"]),
    "finger_left": ("fingerLeftObservation", ["value"]),
    "finger_right": ("fingerRightObservation", ["value"]),
    "barre": ("barreObservation", ["fret", "from_string", "to_string", "position_label"]),
    "volta": ("voltaObservation", ["ending_number"]),
    "tuplet_group": ("tupletGroupObservation", ["actual", "normal"]),
    "octave_shift": ("octaveShiftObservation", ["direction", "octaves"]),
}
for kind, (def_name, extra) in DEFS.items():
    required = schema["$defs"][def_name]["required"]
    assert required == COMMON + extra, (kind, required)

# Confirm the v37 draft is still the proposal used by this preflight (not a
# silently edited contract) and all observations are disjoint by oneOf const.
assert schema["properties"]["schema_version"]["const"] == "recognition.line_result/1.1"
assert len(schema["$defs"]["observation"]["oneOf"]) == len(DEFS) == 8

raw_classes = collections.Counter()
raw_stem_dir = collections.Counter()
for system in v20["systems"]:
    for det in system["detections"]:
        raw_classes[det["cls"]] += 1
        if det["cls"].startswith("note_"):
            raw_stem_dir[det.get("attrs", {}).get("stem_dir", "<missing>")] += 1
assert sum(raw_classes.values()) == 2281 and len(raw_classes) == 40
assert not any("stem" in cls.lower() for cls in raw_classes)
assert not any("finger" in cls.lower() for cls in raw_classes)
assert not any("barre" in cls.lower() for cls in raw_classes)
assert not any("volta" in cls.lower() for cls in raw_classes)

acc = v34["summary"]
matched_acc = v34["matched_raw_rows"]
assert len(matched_acc) == acc["raw_rows_matched_to_real_inline_accidental"] == 50
assert len(v34["false_raw_rows"]) == acc["false_raw_rows_total"] == 15
assert acc["inline_truth_glyphs_total"] == 71
assert all(row["raw_cls_matches_glyph_kind"] for row in matched_acc)
assert all(all(k in row for k in ("raw_bbox_pdf_pt", "raw_conf", "glyph_kind", "raw_row_id"))
           for row in matched_acc)
assert not any("event_ids" in row or "target_event_id" in row for row in matched_acc)

stem_truth_counts = v25t["counts"]
assert stem_truth_counts["coincident_unison_stem_contexts"] == 4
assert stem_truth_counts["small_grace_heads_with_exactly_one_short_stem"] == 17
assert v25["notehead_resolution_summary"]["ordinary_positions_with_one_single_duration"] == 1088
assert raw_stem_dir == {"up": 468, "down": 192, "<na>": 443, "both": 2}
stem_summary = v26["summary"]["stem_dir"]
assert stem_summary["single_raw_present_correct"] == 637
assert stem_summary["single_missing_total"] == 451
unmapped_stem_rows = sum(1 for x in v26["summary"]["unmapped_raw_note_rows"]["rows"]
                         if x["attrs"].get("stem_dir") in ("up", "down"))
assert unmapped_stem_rows == 6
assert stem_summary["single_confusion_raw_then_truth"] == {
    "<na>__down": 310, "<na>__up": 129, "down__down": 191, "no_raw_note_row__down": 4,
    "no_raw_note_row__up": 8, "up__up": 446,
}

digit_one = len(v33t["digit_one_glyphs"])
circle_digits = len(v33t["circle_digit_annotations"])
circle_hist = collections.Counter(x["contained_digit"]["char"] for x in v33t["circle_digit_annotations"])
assert digit_one == 118 and circle_digits == 23
assert circle_hist == {"2": 2, "3": 13, "4": 6, "5": 2}

barre_truth = v31t["barre_spans"]
barre_summary = v31["summary"]
assert len(barre_truth) == 24
assert sum(1 for x in barre_truth if x["label_status"] == "printed_roman_numeral_at_start") == 21
assert v31t["counts"]["barre_spans_with_right_hook"] == 13
assert len(v31["raw_octave_rows"]) == 23
assert barre_summary["octave"]["rows_supported_as_octave_8a"] == 0
assert barre_summary["octave"]["matched_to_visible_barre_stroke"] == 23
assert barre_summary["octave"]["truth_barre_spans_without_any_raw_octave_row"] == 1

assert len(v31t["volta_brackets"]) == len(v31t["ending_labels"]) == 2
assert sorted(x["ending_number"] for x in v31t["volta_brackets"]) == [1, 2]
assert barre_summary["ending"]["raw_rows"] == 2
assert barre_summary["ending"]["unmatched_raw_rows"] == 0
assert barre_summary["ending"]["raw_rows_with_parent_link_field"] == 0
assert all(x["raw_box_inside_printed_text_span_bbox"] for x in v31["raw_ending_rows"])
assert sum(1 for x in v31["raw_span_end_rows"] if x["parent_type"] == "volta_ending_bracket") == 4
assert v31t["counts"]["hook_endpoints_by_parent"]["volta_ending_bracket"] == 4

assert v25["tuplet_summary"]["candidate_groups"] == 20
assert v25["tuplet_summary"]["numerals_3"] == 20
assert v25["tuplet_summary"]["candidate_group_extent_kinds"] == {"beam_only": 17, "bracket_with_inner_beam": 3}
assert v25["tuplet_summary"]["all_ratio_scope_onset_tick_semantics_unresolved"] is True
assert v24t["counts"]["tuplet_groups"] == 20
assert v24t["counts"]["tuplet_group_rests"] == 3
assert v24t["counts"]["tuplet_group_positions"] == 60
assert sum(len(g.get("rests", [])) for s in v24t["systems"] for g in s.get("tuplet_groups", [])) == 3
assert all(r["kind"] == "rest_sixteenth_two_hooks"
           for s in v24t["systems"] for g in s.get("tuplet_groups", []) for r in g.get("rests", []))
tup_summary = v26["summary"]["tuplets"]
assert tup_summary["raw_tupletNum_matched_numeral_glyphs"] == 18
assert tup_summary["raw_tupletNum_rows"] == 25
assert tup_summary["v25_numeral_glyphs_without_raw_tupletNum"] == 2
assert tup_summary["raw_tuplet_3_rows"] == 8
assert tup_summary["raw_tuplet_3_rows_intersecting_any_group_extent_bbox"] == 0

assert barre_summary["octave"]["independent_octave_abbreviation_text_spans"] == 0
assert barre_summary["independent_truth_available"]["barre_spans"] == 24


def entry(kind: str, **body):
    def_name, extra = DEFS[kind]
    required = schema["$defs"][def_name]["required"]
    return {
        "kind": kind,
        "draft_required_fields": required,
        "draft_specific_fields": extra,
        **body,
    }


kinds = [
    entry(
        "accidental",
        observed_truth={
            "inline_glyphs_total": acc["inline_truth_glyphs_total"],
            "by_kind": acc["inline_truth_by_kind"],
            "mapping_to_draft_glyph_enum": {
                "sharp": "sharp", "natural": "natural", "flat": "flat",
                "double_sharp_x": "double_sharp",
            },
            "double_flat_instances_in_audit": 0,
        },
        existing_raw={
            "rows": acc["raw_rows_total"], "matched_true_inline": 50,
            "false_rows": 15, "missed_true_inline": 21,
            "matched_row_fields_for_object": ["raw_row_id", "raw_bbox_pdf_pt", "raw_conf", "glyph_kind"],
            "event_association_field_in_audit": None,
            "field_status_on_matched_rows": {
                "id": "assignable", "kind": "fixed", "bbox": "raw_bbox_pdf_pt",
                "confidence": "raw_conf (same-class candidate)",
                "glyph": "glyph_kind -> draft enum", "event_ids": "missing: audit binds glyph only",
            },
        },
        schema_domain_fits_observed_truth=True,
        complete_objects_from_existing_evidence=0,
        blocking_fields=["event_ids"],
        block_reason="v34 proves glyph identity/location but establishes no target event scope; draft requires >=1 event id.",
    ),
    entry(
        "stem",
        observed_truth={
            "v25_single_duration_positions": 1088,
            "v25_coincident_positions_each_with_up_and_down": 2,
            "v25_coincident_stem_contexts": 4,
            "v25_grace_short_stems": 17,
            "v26_raw_note_rows_with_stem_dir_attr": dict(raw_stem_dir),
            "v26_single_positions_with_correct_raw_direction": 637,
            "v26_single_positions_missing_direction": 451,
            "v26_unmapped_raw_note_rows_with_a_direction": unmapped_stem_rows,
        },
        existing_raw={
            "separate_stem_class_or_bbox": False,
            "direction_attr_lives_on_note_rows": True,
            "note_row_xyxy_is_note_candidate_box_not_stem_box": True,
            "raw_conf_is_note_class_candidate_score_not_verified_stem_score": True,
            "field_status_on_single_mapped_rows_with_direction": {
                "id": "assignable", "kind": "fixed",
                "bbox": "missing: no stem bbox in raw snapshot",
                "confidence": "ambiguous: note-row score, not stem/direction score",
                "direction": "up/down; raw both is outside enum and needs two observations",
                "event_ids": "missing: v26 maps to visible position, not to accepted event id",
            },
        },
        schema_domain_fits_observed_truth="partial: up/down fit; raw both must become two observations and needs two event ids",
        complete_objects_from_existing_evidence=0,
        blocking_fields=["bbox", "confidence", "event_ids"],
        block_reason="Only a note-row direction attribute exists; no stem bbox, no class-specific score, no accepted event mapping. 451/1088 singles lack direction.",
    ),
    entry(
        "finger_left",
        observed_truth={
            "raw_finger_classes": 0,
            "printed_digit_one_glyphs": digit_one,
            "printed_circle_digit_annotations": circle_digits,
            "circle_digits_by_literal_value": dict(circle_hist),
            "independent_hand_semantics_established": False,
            "draft_allowed_values": schema["$defs"]["fingerLeftObservation"]["properties"]["value"]["enum"],
        },
        existing_raw={"rows": 0},
        schema_domain_fits_observed_truth="not testable by semantics: only literal '1' and circles 2..5 exist; circle 5 is outside 1..4 and no left-hand label was proven",
        complete_objects_from_existing_evidence=0,
        blocking_fields=["value", "confidence", "event_ids"],
        block_reason="v33 counts glyphs only; it assigns no left-hand finger or event. raw has no fingering class.",
    ),
    entry(
        "finger_right",
        observed_truth={
            "raw_finger_classes": 0,
            "printed_digit_one_glyphs": digit_one,
            "printed_circle_digit_annotations": circle_digits,
            "independent_right_hand_semantics_established": False,
            "draft_allowed_values": schema["$defs"]["fingerRightObservation"]["properties"]["value"]["enum"],
        },
        existing_raw={"rows": 0},
        schema_domain_fits_observed_truth="not testable by semantics: no printed p/i/m/a assignment was established",
        complete_objects_from_existing_evidence=0,
        blocking_fields=["value", "confidence", "event_ids"],
        block_reason="raw has no fingering class; no verified right-hand letter glyph mapped to a value or event.",
    ),
    entry(
        "barre",
        observed_truth={
            "true_barre_spans": 24, "with_local_roman_label": 21, "without_local_label": 3,
            "with_right_hook": 13, "printed_roman_labels": dict(collections.Counter(
                (x.get("roman_label") or {}).get("text") for x in barre_truth if x.get("roman_label"))),
            "bbox_height_pt_histogram": dict(collections.Counter(
                round(x["bbox_pt"][3] - x["bbox_pt"][1], 3) for x in barre_truth)),
            "from_string_to_string_established": 0,
        },
        existing_raw={
            "no_raw_barre_class": True,
            "wrong_class_octave_rows_matching_barre": 23,
            "octave_rows_supported_as_octave": 0,
            "true_barre_without_any_raw_octave_box": 1,
            "raw_octave_conf_range": barre_summary["octave"]["raw_conf_range"],
            "raw_attached_barre_right_hooks": 13,
            "field_status_from_true_spans": {
                "id": "assignable", "kind": "fixed", "bbox": "PDF span geometry",
                "confidence": "missing: raw octave scores belong to a wrong class",
                "event_ids": "optional in schema; empty would mean unassociated, not no effect",
                "fret": "null allowed; no independently proven fret conversion",
                "from_string": "null", "to_string": "null",
                "position_label": "21 literal Roman labels; 3 null",
            },
        },
        schema_domain_fits_observed_truth=True,
        complete_objects_from_existing_evidence=0,
        blocking_fields=["confidence", "producer_detection_class"],
        block_reason="No raw barre class. 23 octave_8a rows are geometrically barres but their score is for the wrong class; 1 true barre has no raw box.",
    ),
    entry(
        "volta",
        observed_truth={
            "printed_brackets": 2, "printed_ending_labels": 2, "ending_numbers": [1, 2],
            "attached_vector_hook_endpoints": 4,
        },
        existing_raw={
            "raw_ending_label_rows": 2, "raw_ending_unmatched": 0,
            "raw_ending_conf_by_class": barre_summary["ending"]["raw_conf_by_class"],
            "raw_ending_rows_with_parent_link_field": 0,
            "raw_span_end_hooks_on_volta": 4,
            "raw_span_end_hooks_mixed_with_other_parents": True,
            "raw_span_end_rows_with_attrs": 0,
            "no_raw_bracket_class": True,
            "field_status_from_raw": {
                "id": "assignable", "kind": "fixed",
                "bbox": "ambiguous: raw ending_* boxes cover label glyph, not whole bracket",
                "confidence": "raw ending_* conf is label score, not whole volta score",
                "event_ids": "optional; unassociated empty semantics need definition",
                "ending_number": "literal 1/2 from ending_1/ending_2",
            },
        },
        schema_domain_fits_observed_truth="ending_number 1/2 fit; bracket bbox/whole-object confidence absent from raw",
        complete_objects_from_existing_evidence=0,
        blocking_fields=["bbox_semantics", "confidence"],
        block_reason="Only 2 label rows and 4 mixed-parent hook endpoints exist in raw; no bracket box/parent association and no whole-object score.",
    ),
    entry(
        "tuplet_group",
        observed_truth={
            "printed_numeral_3": 20, "group_candidates": 20,
            "candidate_extent_kinds": v25["tuplet_summary"]["candidate_group_extent_kinds"],
            "ratio_scope_onset_tick_resolved": False,
            "normal_independently_proven": False,
            "group_candidate_spans": v24t["counts"]["tuplet_groups"],
            "group_member_positions": v24t["counts"]["tuplet_group_positions"],
            "group_members_include_sixteenth_rests": v24t["counts"]["tuplet_group_rests"],
        },
        existing_raw={
            "raw_tupletNum_rows": 25, "matched_true_numerals": 18, "missed_true_numerals": 2,
            "raw_tupletNum_rows_with_group_or_ratio_attr": tup_summary["raw_rows_with_ratio_or_group_scope_attr"],
            "raw_tuplet_3_rows": 8, "raw_tuplet_3_rows_intersecting_group_extent": 0,
            "field_status_from_raw": {
                "id": "assignable", "kind": "fixed",
                "bbox": "missing: matched numeral box is not group extent",
                "confidence": "matched tupletNum score is numeral score, not group score",
                "actual": "printed numeral 3 literal, but only 18/20 raw rows",
                "normal": "missing: no independent proof from numeral/group geometry",
                "event_ids": "missing: raw has no group membership; 3 group members are rests not events",
            },
        },
        schema_domain_fits_observed_truth="partial: actual=3 literal fits; required normal is not printed/proven; event_ids >=1 not available",
        complete_objects_from_existing_evidence=0,
        blocking_fields=["actual_coverage", "normal", "bbox", "confidence", "event_ids"],
        block_reason="20 group candidates are geometry only; ratio/normal unresolved. raw tupletNum misses 2/20 and tuplet_3 is not a group extent.",
    ),
    entry(
        "octave_shift",
        observed_truth={
            "established_true_octave_shift_objects": 0,
            "independent_octave_abbreviation_text_spans": 0,
        },
        existing_raw={
            "raw_octave_8a_rows": 23, "rows_supported_as_octave_8a": 0,
            "rows_actually_matching_barre_strokes": 23,
        },
        schema_domain_fits_observed_truth="no positive instance exists in the six-page evidence; cannot exercise direction/octaves on real truth",
        complete_objects_from_existing_evidence=0,
        blocking_fields=["positive_truth_object"],
        block_reason="All 23 raw octave_8a rows match barre strokes; zero true octave-shift objects in this evidence.",
    ),
]

assert [x["kind"] for x in kinds] == list(DEFS)
assert all(x["complete_objects_from_existing_evidence"] == 0 for x in kinds)
assert all(x["blocking_fields"] for x in kinds)

findings = [
    {
        "id": "O-01", "topic": "confidence provenance / class-specificity",
        "evidence": ["v37 draft requires confidence 0..1 for every observation",
                     "accidental matched raw rows carry same-class raw_conf",
                     "raw octave_8a scores (.053-.743) belong to the wrong class for 23 true barres",
                     "tupletNum (.931-.999) scores the numeral, not the group; ending scores label, not bracket; stem direction is a note-row attr",
                     "v16: 7/9 pitch-candidate mismatches have det_conf>=.95; det_conf not calibrated probability"],
        "implication": "A required number is unavailable for most whole-object kinds. Reusing a wrong-class/subpart score would misrepresent provenance; emitting 1.0 would conflate geometric truth with detector confidence.",
        "recommended_draft_clarification": "Define confidence as producer score for exactly that observation kind/object; if no such score exists, do not emit the observation. Do not synthesize a number from name/truth.",
    },
    {
        "id": "O-02", "topic": "bbox subject and optional event_ids semantics for span objects",
        "evidence": ["11/24 true barre bbox_pt have zero height (stroke only); the other 13 include vertical extent; label is separate",
                     "true volta bracket bbox differs from ending label span_bbox_pt; raw ending_* covers label only",
                     "true tuplet bracket bbox is an extent, raw tupletNum is numeral box and tuplet_3 is not an extent",
                     "barre/volta event_ids may be empty"],
        "implication": "The same field name can refer to stroke, label, endpoint, or whole group; empty event_ids could mean unassociated or applies to no event.",
        "recommended_draft_clarification": "Say bbox covers the whole observed object chosen for that kind; do not substitute a nearby label/numeral box. Define empty event_ids as unassociated geometry, not evidence of no effect.",
    },
    {
        "id": "O-03", "topic": "tuplet_group forces an inferred ratio into an observation",
        "evidence": ["v25: 20 printed numeral 3 / group candidates; all_ratio_scope_onset_tick_semantics_unresolved=true",
                     "v37 draft requires actual and normal integers"],
        "implication": "actual=3 is literal; normal=2 (3:2) is a notation inference not established by geometry. Filling it would exceed printed-observation boundary.",
        "recommended_draft_clarification": "Before implementation decide whether to keep tuplets out until ratio is independently proven, or change the proposal to store printed numeral and inferred ratio separately (ratio nullable/unknown).",
    },
    {
        "id": "O-04", "topic": "glyphs outside the eight typed kinds remain unaddressed",
        "evidence": ["v33: 118 printed digit-one glyphs and 23 circle-digit annotations (2..5) with no hand semantics",
                     "12 accent '>' glyphs and other printed annotations are not one of Q-01's eight kinds",
                     "v37 observations oneOf has exactly 8 typed kinds"],
        "implication": "absence of a typed observation must not be read as absence of printed markings; unknown_symbols exists but is not a substitute for proven typed facts.",
        "recommended_draft_clarification": "Keep scope explicit: eight kinds are not a complete inventory; do not invent finger/string/accent semantics in this RFC.",
    },
]

report = {
    "schema": "guitar-score.recognition.q01-observation-preflight/1",
    "scope": "Read-only preflight of v37 non-authoritative LineResult 1.1 observations against v16/v20/v25/v26/v31/v33/v34 evidence on six seen Sor pages. Not a contract change, recognition result, accuracy result or product acceptance.",
    "inputs": {key: {"path": str(path.relative_to(ROOT)), "sha256": sha256(path)} for key, path in INPUTS.items()},
    "draft_schema_sha256": sha256(PROPOSAL),
    "summary": {
        "observation_kinds": 8,
        "draft_required_fields_match_v37_schema": True,
        "kinds_with_complete_object_from_existing_evidence": 0,
        "total_complete_objects_claimable": 0,
        "interpretation": "Draft types cover many observed scalar values, but zero of eight kinds has a complete honest object from existing raw + verified evidence. Q-01 approval would unlock implementation; it would not by itself produce populated observations.",
        "clear_reason": "Required event refs (accidental), stem bbox (stem), typed finger values (left/right), barre/volta detector classes and whole-object scores, tuplet ratio/group scope, and a positive true octave-shift object are absent.",
    },
    "kinds": kinds,
    "findings_for_Q-01_review": findings,
    "boundary": {
        "contract_changed": False, "proposal_schema_changed": False, "kmp_or_product_changed": False,
        "line_result_written": False, "score_written": False, "musicxml_written": False,
        "accepted_page_or_recognition_evidence_written": False, "threshold_or_model_changed": False,
        "Q-01_approved": False, "Q-02_approved": False,
    },
}
REPORT.write_text(json.dumps(report, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
print(json.dumps({"report": REPORT.name, "report_sha256": sha256(REPORT),
                  "kinds": len(kinds), "complete_objects": 0, "findings": len(findings)}, ensure_ascii=False))
