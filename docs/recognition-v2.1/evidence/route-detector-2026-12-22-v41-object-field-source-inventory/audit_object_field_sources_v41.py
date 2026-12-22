#!/usr/bin/env python3
"""Read-only v41 inventory of Q-01 observation field sources on six seen Sor pages.

Consumes existing audit/truth JSON only. Does not read a PDF, run a detector,
change a contract, or emit LineResult/Score/MusicXML/RecognitionEvidence.
"""
import hashlib
import json
import os
import sys
from pathlib import Path

ROOT = (Path(os.environ["V41_ROOT"]).resolve() if os.environ.get("V41_ROOT")
        else Path(__file__).resolve().parents[4])
EVID = ROOT / "docs/recognition-v2.1/evidence"
OUT = (Path(sys.argv[1]).resolve() if len(sys.argv) > 1
       else Path(__file__).resolve().parent / "q01-object-field-sources-v41.json")
INPUTS = {
    "v37_schema": "docs/recognition-v2.1/proposals/line-result-1.1.proposal.schema.json",
    "v38_preflight": "route-detector-2026-12-22-v38-observation-preflight/observations-preflight-v38.json",
    "v39_correction": "route-detector-2026-12-22-v39-aring-flat-correction/aring-flat-correction-v39.json",
    "v40_targets": "route-detector-2026-12-22-v40-accidental-target-association/accidental-target-association-v40.json",
    "v24_truth": "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json",
    "v25_audit": "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json",
    "v25_truth": "route-detector-2026-12-22-v25-rhythm-reconciliation/sor-rhythm-reconciliation-truth-v25.json",
    "v26_audit": "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json",
    "v31_truth": "route-detector-2026-12-22-v31-remaining-symbols-audit/sor-remaining-symbols-truth-v31.json",
    "v31_audit": "route-detector-2026-12-22-v31-remaining-symbols-audit/remaining-symbols-audit-v31.json",
    "v33_truth": "route-detector-2026-12-22-v33-articulation-fermata-audit/sor-articulation-vector-truth-v33.json",
    "v34_truth": "route-detector-2026-12-22-v34-accidental-glyph-audit/sor-accidental-glyph-truth-v34.json",
    "v34_audit": "route-detector-2026-12-22-v34-accidental-glyph-audit/accidental-glyph-audit-v34.json",
}


def path_for(key):
    p = INPUTS[key]
    return ROOT / p if p.startswith("docs/") else EVID / p


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(key):
    return json.loads(path_for(key).read_text(encoding="utf-8"))


v37, v38, v39, v40 = (load(k) for k in
                      ("v37_schema", "v38_preflight", "v39_correction", "v40_targets"))
v24t, v25, v25t = load("v24_truth"), load("v25_audit"), load("v25_truth")
v26 = load("v26_audit")
v31t, v31, v33t, v34t, v34 = (load(k) for k in
                             ("v31_truth", "v31_audit", "v33_truth", "v34_truth", "v34_audit"))

# v37 schema is a draft, used only to read the field names it would require.
schema_defs = {
    "accidental": "accidentalObservation",
    "stem": "stemObservation",
    "finger_left": "fingerLeftObservation",
    "finger_right": "fingerRightObservation",
    "barre": "barreObservation",
    "volta": "voltaObservation",
    "tuplet_group": "tupletGroupObservation",
    "octave_shift": "octaveShiftObservation",
}
specific = {
    "accidental": ["glyph"], "stem": ["direction"], "finger_left": ["value"],
    "finger_right": ["value"], "barre": ["fret", "from_string", "to_string", "position_label"],
    "volta": ["ending_number"], "tuplet_group": ["actual", "normal"],
    "octave_shift": ["direction", "octaves"],
}
common = ["id", "kind", "bbox", "confidence", "event_ids"]
required = {}
for kind, name in schema_defs.items():
    req = v37["$defs"][name]["required"]
    assert req == common + specific[kind], (kind, req)
    required[kind] = req
assert len(required) == 8 and v38["summary"]["observation_kinds"] == 8
assert v38["summary"]["kinds_with_complete_object_from_existing_evidence"] == 0
assert v38["summary"]["total_complete_objects_claimable"] == 0

# Post-v39 accidentals: 56 truth glyphs, only 50 have same-kind raw_score/box.
acc_truth = v39["evidence"]["corrected_inline_accidental_truth"]
acc_metrics = v39["corrected_raw_metrics"]
assert acc_truth["total"] == 56 and acc_truth["by_kind"] == {
    "double_sharp_x": 7, "flat": 0, "natural": 8, "sharp": 41}
assert acc_metrics["raw_rows_matched_to_true_inline_glyph"] == 50
assert acc_metrics["missed_true_inline_glyphs"] == 6
assert v40["summary"]["raw_same_class_bound"] == len(v40["associations"]) - 6
assert v40["summary"]["raw_same_class_bound"] == 50
assert v40["summary"]["formal_event_ids_available"] == 0
assert v40["summary"]["candidate_bindings_claimable_as_formal_event_ids"] == 0
assert v40["summary"]["true_inline_accidentals_examined"] == 56
assert v34["summary"]["raw_rows_matched_to_real_inline_accidental"] == 50
assert v34["summary"]["inline_truth_glyphs_total"] == 71  # historical pre-v39

# Stem/rhythm counts are independent PDF evidence, not a producer for all stems.
nh = v25["notehead_resolution_summary"]
assert (nh["after_v25_single_definite_duration_positions"],
        nh["coincident_unison_two_duration_positions"],
        nh["small_grace_ornament_head_positions"]) == (1088, 2, 17)
assert nh["ordinary_positions_with_definite_visible_stem_evidence"] == 1090
assert v25t["counts"]["small_grace_heads_with_exactly_one_short_stem"] == 17

# Fingering-like glyph geometry exists, but no typed left/right hand semantics.
finger_one = v33t["digit_one_glyphs"]
finger_circle = v33t["circle_digit_annotations"]
assert len(finger_one) == 118 and len(finger_circle) == 23
assert all("glyph_font_bbox_pt" in x for x in finger_one)
assert all("bbox_pt" in x for x in finger_circle)

# Barre/volta geometry: distinguish stroke/label from whole span.
barres = v31t["barre_spans"]
assert len(barres) == 24
height_counts = {}
for b in barres:
    h = round(b["bbox_pt"][3] - b["bbox_pt"][1], 4)
    height_counts[str(h)] = height_counts.get(str(h), 0) + 1
assert height_counts["0.0"] == 11 and sum(height_counts.values()) == 24
assert sum(1 for b in barres if b.get("roman_label")) == 21
assert len(v31["raw_octave_rows"]) == 23
assert sum(1 for r in v31["raw_octave_rows"] if r.get("matched_barre_id")) == 23
assert len(v31t["volta_brackets"]) == len(v31t["ending_labels"]) == 2
assert len(v31["raw_ending_rows"]) == 2
volta_pair = []
for br in v31t["volta_brackets"]:
    label = next(x for x in v31t["ending_labels"]
                 if x["ending_label_id"] == br["ending_label_id"])
    volta_pair.append({"ending_number": br["ending_number"],
                       "bracket_bbox_pt": br["bbox_pt"],
                       "label_bbox_pt": label["span_bbox_pt"]})
assert all(p["bracket_bbox_pt"] != p["label_bbox_pt"] for p in volta_pair)
assert all(r["raw_box_inside_printed_text_span_bbox"] for r in v31["raw_ending_rows"])

# Tuplet group candidates and their membership; not ratio/tick/event truth.
groups = [g for s in v24t["systems"] for g in s.get("tuplet_groups", [])]
assert len(groups) == v25["tuplet_summary"]["candidate_groups"] == 20
assert v25["tuplet_summary"]["candidate_group_extent_kinds"] == {
    "beam_only": 17, "bracket_with_inner_beam": 3}
assert all(g.get("extent_bbox_pt") is not None for g in groups)
assert v25["tuplet_summary"]["all_ratio_scope_onset_tick_semantics_unresolved"] is True
tup = v26["summary"]["tuplets"]
assert tup["raw_tupletNum_matched_numeral_glyphs"] == 18
assert tup["v25_numeral_glyphs_without_raw_tupletNum"] == 2
assert tup["raw_tuplet_3_rows_intersecting_any_group_extent_bbox"] == 0

# Octave-shift has no positive truth object; all octave_8a rows are barre strokes.
assert len(v31t["octave_abbreviation_text_hits"]) == 0
assert len(v31["raw_octave_rows"]) == 23


def fld(field, state, source, counts=None, note=None):
    row = {"field": field, "state": state, "source": source}
    if counts is not None:
        row["counts"] = counts
    if note:
        row["note"] = note
    return row


fields = {}
fields["accidental"] = [
    fld("id", "audit_id_only", "v34 accidental_glyph_id / v40 per-glyph association",
        {"truth_objects": 56, "formal_observation_ids": 0}),
    fld("kind", "truth_label_only", "v39 corrected glyph kind",
        {"truth_objects": 56, "emitted_observations": 0}),
    fld("bbox", "truth_geometry_and_partial_raw",
        "v34 font_bbox_pt for 56 true glyphs; v34 matched raw boxes for 50",
        {"truth_bboxes": 56, "same_kind_raw_boxes": 50, "raw_missing": 6},
        "Raw box is a detector candidate; 6 double_sharp glyphs lack a same-kind raw row."),
    fld("confidence", "partial_same_kind_candidate_only",
        "v34 matched raw rows carry accid_* raw_conf; v40 binds 50 of 56",
        {"objects_with_same_kind_score": 50, "objects_without": 6},
        "Candidate score, not calibrated probability; cannot fill 1.0 from geometry."),
    fld("event_ids", "missing_required",
        "v40 gives 56 geometric note-position candidates; none is an accepted event ID",
        {"formal_event_ids_available": 0, "claimable_geometric_candidates": 0}),
    fld("glyph", "corrected_truth", "v39 Type3 aring cross-check",
        {"sharp": 41, "natural": 8, "double_sharp": 7, "flat": 0}),
]
fields["stem"] = [
    fld("id", "audit_id_only", "v25 stem contexts / v26 note-position audit",
        {"single_duration_positions": 1088, "coincident_positions": 2,
         "grace_short_stems": 17, "formal_observation_ids": 0}),
    fld("kind", "truth_label_only", "v25 visible stem evidence",
        {"emitted_observations": 0}),
    fld("bbox", "missing_for_object",
        "v25 preserves some stem geometry; raw note-row xyxy is a note-candidate box",
        {"uniform_complete_stem_bboxes": 0},
        "A note-head candidate box cannot stand in for a physical stem bbox."),
    fld("confidence", "subpart_score_only",
        "raw note-row score belongs to the note candidate, not a stem object",
        {"stem_specific_scores": 0},
        "No stem/same-direction producer score exists."),
    fld("event_ids", "missing_required",
        "v25/v26 map visible notehead positions, not accepted event IDs",
        {"formal_event_ids_available": 0}),
    fld("direction", "truth_partial_raw_note_attr",
        "v25/v26 stem evidence; raw stem_dir lives on note rows",
        {"single_positions_with_correct_raw_direction": 637,
         "single_positions_missing_raw_direction": 451,
         "coincident_contexts": 4, "raw_dir_both_contexts": 2},
        "Raw 'both' must split into two observations; grace short stems are separate."),
]
for k in ("finger_left", "finger_right"):
    fields[k] = [
        fld("id", "audit_id_only", "v33 digit_one_id / circle_digit_id",
            {"digit_one_glyphs": 118, "circle_digit_glyphs": 23,
             "formal_observation_ids": 0}),
        fld("kind", "unproven_semantics", "v33 records glyph geometry only",
            {"typed_hand_observations": 0}),
        fld("bbox", "glyph_geometry_only",
            "v33 glyph_font_bbox_pt (118) and circle bbox_pt (23)",
            {"glyph_bboxes": 141, "typed_finger_object_bboxes": 0},
            "Geometry exists, but typed left/right finger objects are not established."),
        fld("confidence", "missing", "v33 has no finger-class detector score",
            {"same_kind_scores": 0}),
        fld("event_ids", "missing_required", "v33 binds no event",
            {"formal_event_ids_available": 0}),
        fld("value", "missing_semantics",
            "v33 literal glyph digits; no proven left/right or string semantics",
            {"digit_one": 118, "circle_literals": {"2": 2, "3": 13, "4": 6, "5": 2}},
            "Circle 5 is outside draft value 1..4; no hand signature was extracted."),
    ]
fields["barre"] = [
    fld("id", "audit_id_only", "v31 barre_id", {"true_spans": 24, "formal_observation_ids": 0}),
    fld("kind", "truth_label_only", "v31 barre_spans", {"emitted_observations": 0}),
    fld("bbox", "truth_whole_span_with_O-02_boundary",
        "v31 barre bbox_pt (dot-dash span and attached right hook when present)",
        {"true_spans": 24, "bbox_height_pt_histogram": height_counts},
        "11/24 are zero-height horizontal strokes; O-02 must define whether whole object includes hook extent."),
    fld("confidence", "wrong_class_only",
        "23 raw octave_8a rows match barre strokes; no raw barre class",
        {"wrong_class_scores": 23, "same_kind_scores": 0,
         "true_barres_without_raw_octave_box": 1},
        "octave_8a confidence is not a barre observation score."),
    fld("event_ids", "optional_but_no_association_source",
        "v31 geometry; draft allows empty array",
        {"associated_event_ids": 0},
        "Empty means unassociated, not that the barre has no effected events."),
    fld("fret", "nullable_not_established", "no independently proven conversion",
        {"proven_values": 0}, "null is allowed, not proof of a fret."),
    fld("from_string", "nullable_not_established", "string extent not established",
        {"proven_values": 0}),
    fld("to_string", "nullable_not_established", "string extent not established",
        {"proven_values": 0}),
    fld("position_label", "truth_partial", "v31 local Roman numeral literal label",
        {"literal_labels": 21, "without_local_label": 3}),
]
fields["volta"] = [
    fld("id", "audit_id_only", "v31 volta_bracket_id / ending_label_id",
        {"brackets": 2, "labels": 2, "formal_observation_ids": 0}),
    fld("kind", "truth_label_only", "v31 volta_brackets", {"emitted_observations": 0}),
    fld("bbox", "truth_whole_bracket_vs_raw_label_only",
        "v31 bracket bbox_pt; raw ending_* boxes are inside label span_bbox_pt",
        {"truth_bracket_bboxes": 2, "label_bboxes": 2,
         "raw_boxes_matching_labels": 2, "raw_whole_bracket_boxes": 0},
        "A label box cannot stand in for the whole volta bracket; O-02 subject must be explicit."),
    fld("confidence", "subpart_score_only",
        "2 raw ending_1/2 scores cover the label, not whole bracket",
        {"label_scores": 2, "whole_bracket_scores": 0}),
    fld("event_ids", "optional_but_no_association_source",
        "v31 bracket geometry; draft allows empty array",
        {"associated_event_ids": 0},
        "Volta playback route and event scope are not established."),
    fld("ending_number", "truth_literal", "v31 printed ending labels",
        {"numbers": [1, 2], "raw_same_label_rows": 2}),
]
fields["tuplet_group"] = [
    fld("id", "audit_id_only", "v24 tuplet_group_id", {"group_candidates": 20, "formal_observation_ids": 0}),
    fld("kind", "truth_label_only", "v24 geometry", {"emitted_observations": 0}),
    fld("bbox", "candidate_extent_geometry",
        "v24 group extent_bbox_pt from beam/bracket geometry",
        {"group_candidates": 20, "extent_kinds": {"beam_only": 17, "bracket_with_inner_beam": 3}},
        "Candidate extents, not accepted group bboxes; numeral box is not the group extent."),
    fld("confidence", "subpart_score_only",
        "raw tupletNum scores a numeral; raw tuplet_3 does not intersect group extents",
        {"numeral_scores_matched": 18, "numerals_missed": 2,
         "tuplet_3_rows_intersecting_group": 0, "whole_group_scores": 0}),
    fld("event_ids", "missing_required",
        "v24 60 member positions include 3 rests; no accepted event IDs",
        {"member_positions": 60, "member_rests": 3, "formal_event_ids_available": 0}),
    fld("actual", "truth_partial", "v24/v25 printed numeral 3",
        {"truth_numerals": 20, "raw_numeral_matches": 18}),
    fld("normal", "missing_inference_only", "3:2 normal=2 is notation inference, not a printed glyph",
        {"independently_proven_values": 0}),
]
fields["octave_shift"] = [
    fld("id", "no_positive_object", "no true octave-shift object in six seen pages", {"formal_observation_ids": 0}),
    fld("kind", "no_positive_object", "no true octave-shift object", {"establishable_objects": 0}),
    fld("bbox", "no_positive_object", "zero true objects; no positive bbox source", {"true_bboxes": 0}),
    fld("confidence", "wrong_class_only", "23 raw octave_8a rows all match barre strokes",
        {"wrong_class_scores": 23, "same_kind_scores": 0}),
    fld("event_ids", "no_positive_object", "no accepted event association", {"formal_event_ids_available": 0}),
    fld("direction", "no_positive_object", "no true object to establish up/down", {"true_values": 0}),
    fld("octaves", "no_positive_object", "no true object; 1..2 cannot be exercised", {"true_values": 0}),
]
assert list(fields) == list(schema_defs)
field_count = sum(len(v) for v in fields.values())
assert field_count == 53, field_count

summary_rows = {
    "accidental": {"true_glyphs": 56, "same_kind_whole_object_score": "50/56 same-kind glyph rows",
                   "whole_object_bbox": "56 truth bboxes; 50 same-kind raw boxes",
                   "accepted_event_refs": 0, "complete_observations_now": 0},
    "stem": {"visible_positions": 1088, "coincident_positions": 2, "grace_short_stems": 17,
             "same_kind_whole_object_score": "none; note-row score is wrong object",
             "whole_object_bbox": "no uniform stem bbox", "accepted_event_refs": 0, "complete_observations_now": 0},
    "finger_left": {"typed_true_objects": 0, "finger_like_glyphs": 141, "same_kind_whole_object_score": "none",
                    "whole_object_bbox": "glyph geometry only, typed finger semantics missing",
                    "accepted_event_refs": 0, "complete_observations_now": 0},
    "finger_right": {"typed_true_objects": 0, "finger_like_glyphs": 141, "same_kind_whole_object_score": "none",
                     "whole_object_bbox": "glyph geometry only, typed finger semantics missing",
                     "accepted_event_refs": 0, "complete_observations_now": 0},
    "barre": {"true_spans": 24, "same_kind_whole_object_score": "none; octave_8a is wrong class",
              "whole_object_bbox": "24 span bboxes, 11 zero-height; O-02 whole-object subject open",
              "accepted_event_refs": 0, "complete_observations_now": 0},
    "volta": {"true_brackets": 2, "labels": 2, "same_kind_whole_object_score": "none; raw score is label-only",
              "whole_object_bbox": "2 bracket bboxes; raw boxes cover labels only",
              "accepted_event_refs": 0, "complete_observations_now": 0},
    "tuplet_group": {"candidate_groups": 20, "same_kind_whole_object_score": "none; tupletNum is numeral-only",
                     "whole_object_bbox": "20 candidate extents; ratio normal unproven",
                     "accepted_event_refs": 0, "complete_observations_now": 0},
    "octave_shift": {"true_objects": 0, "same_kind_whole_object_score": "none; 23 octave_8a are wrong-class barres",
                     "whole_object_bbox": "no positive object", "accepted_event_refs": 0,
                     "complete_observations_now": 0},
}

report = {
    "schema": "guitar-score.recognition.q01-object-field-source-inventory/1",
    "scope": "Read-only inventory of Q-01 draft observation field sources for O-01 confidence and O-02 whole-object bbox/event_ids on six seen Sor pages. Field-presence/source audit only; not a contract change, recognition run, accuracy metric or product acceptance.",
    "inputs_sha256": {k: digest(path_for(k)) for k in INPUTS},
    "schema_required_fields": required,
    "summary": {
        "observation_kinds": 8, "required_field_instances_checked": field_count,
        "kinds_with_complete_honest_observation": 0,
        "complete_observations_claimable": 0,
        "formal_event_ids_available": 0,
        "accidental_geometric_candidates_not_ids": v40["summary"]["distinct_target_note_positions"],
        "kinds_with_any_same_kind_whole_object_score": ["accidental (50/56 glyph rows only)"],
        "kinds_with_no_positive_truth_object": ["octave_shift"],
        "interpretation": "Most scalar/geometric values have truth or partial same-kind candidate evidence. No kind has all of its schema-required fields honestly fillable; confidence is missing/wrong-class for most object kinds, complete span bbox is ambiguous for barre/volta/tuplet, and accepted event IDs are unavailable for every kind. Approval of Q-01 enables contract/parser work; it does not itself create missing detector scores, semantic links or accepted event IDs.",
    },
    "object_sources": summary_rows,
    "field_inventory": fields,
    "O-01_confidence": {
        "present_same_kind_candidate_only": ["accidental: 50/56 same-class raw rows (not calibrated probability)"],
        "present_wrong_class_or_subpart_only": [
            "stem: raw note-row score belongs to note candidate",
            "barre: 23 barre strokes mislabeled octave_8a; 1 barre has no raw box",
            "volta: 2 ending label scores, not whole bracket",
            "tuplet_group: 18/20 numeral scores, not group object",
            "octave_shift: 23 octave_8a rows belong to barres; zero true objects",
        ],
        "absent": ["finger_left: zero finger classes/scores", "finger_right: zero finger classes/scores"],
        "rule_for_formal_emission": "confidence must come from a producer score for exactly that observation kind/object; if unavailable, omit the observation. Never reuse wrong-class/subpart score or copy geometric truth as 1.0.",
    },
    "O-02_bbox_event_ids": {
        "bbox_subject_evidence": {
            "accidental": "single glyph font bbox; 56 truth, 50 same-kind raw boxes",
            "stem": "no uniform physical stem bbox; note candidate boxes are not substitutes",
            "finger_left/right": "glyph geometry only; typed semantic object not established",
            "barre": "24 true spans; 11 zero-height line-only, 13 include vertical extent/hook; draft must declare whole-object subject",
            "volta": "2 true whole bracket bboxes distinct from 2 label bboxes; raw covers labels only",
            "tuplet_group": "20 candidate extents (17 beam-only, 3 bracket-with-inner-beam); numeral box is not extent",
            "octave_shift": "no true object; no positive bbox",
        },
        "event_ids": {
            "required_and_missing": ["accidental", "stem", "finger_left", "finger_right", "tuplet_group"],
            "optional_but_unassociated": ["barre", "volta"],
            "no_positive_object": ["octave_shift"],
            "formal_event_ids_available": 0,
        },
        "rule_for_formal_emission": "bbox describes the complete observed object chosen for the kind, never a nearby label/numeral/endpoint. Empty event_ids on span kinds means unassociated, not no effect. Accepted event IDs must exist before non-empty references can be written.",
    },
    "post_approval_only": {
        "unlocked_by_Q-01_implementation": [
            "A0 contract version/schema, KMP DTO and strict dual-version parser",
            "formally named observations and schema-validated emission path",
            "references to accepted LineResult event IDs, once those events exist",
        ],
        "not_created_by_parser_or_approval": [
            "same-kind detector/calibrated confidence scores",
            "stem physical bbox and whole-object score",
            "typed left/right finger semantics and confidence",
            "barre detector class/score and whole-object bbox definition",
            "volta whole-bracket producer score",
            "tuplet whole-group score, proven normal ratio and true event membership",
            "positive octave-shift truth object",
        ],
        "requires_formal_producer_work": "A formal detector/postprocessor or verified consumer must produce missing object geometry/scores/semantics; parser must not invent them.",
    },
    "boundary": {
        "contract_or_draft_changed": False, "kmp_product_changed": False,
        "detector_or_threshold_changed": False, "line_result_written": False,
        "score_or_musicxml_written": False, "evidence_bundle_written": False,
        "Q-01_approved": False, "Q-02_approved": False,
        "defects_closed": 0,
    },
}

OUT.write_text(json.dumps(report, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
print(json.dumps({"report": OUT.name, "report_sha256": digest(OUT),
                  "script_sha256": digest(Path(__file__)),
                  "fields_checked": field_count}, ensure_ascii=False))
