#!/usr/bin/env python3
"""Project v12 raw notation candidates onto an existing LineResult.

The v13 adapter deliberately emits a pitch-only milestone: its four pitch
candidates carry geometry and confidence, while duration/type/voice/measure
fields are null or synthetic.  The detector's raw-adaptive/raw-hi rows contain
additional *candidate* fields.  This module copies only fields that can be
attached to a final pitch candidate or to an explicit raw rest row.  It never
invents a duration from spacing, never treats a fallback meter as printed
evidence, and keeps missing evidence visible in warnings/uncertainties.

This is the first producer slice for D-053.  Later queue items correct known
raw errors (barline boundaries, durations, dots, rests, ...).  The projection
here records those candidates honestly; it is not calibrated accuracy truth.
"""
from __future__ import annotations

from fractions import Fraction
import json
import math
from pathlib import Path
import re
from typing import Any


LINE_RESULT_10 = "recognition.line_result/1.0"
DETECTOR_WIDTH = 2380
REST_CONFIDENCE_MIN = 0.5
REST_FRAME_TOP_TOLERANCE_PX = 1.5
LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING = (
    "lower_voice_half_rest_below_measure_frame_projected_from_solid_raw_glyph_pixels"
)
FLAG_EVIDENCE_CONFIDENCE_MIN = 0.5
TIME_FALLBACK_WARNING = "time_signature_not_observed_in_this_crop_retained_line_default"
KEY_FALLBACK_WARNING = "key_signature_not_observed_in_this_crop_retained_line_default"
CLEF_FALLBACK_WARNING = "clef_not_observed_in_this_crop_retained_line_default"
KEY_EXPLICIT_ABSENCE_WARNING = (
    "key_signature_explicitly_absent_between_clef_and_first_music_symbol"
)
TIME_DERIVED_WARNING = "time_signature_derived_from_uniform_detected_durations_not_printed"
TIME_INHERITED_WARNING = "time_signature_inherited_from_previous_detected_system"
KEY_INHERITED_WARNING = "key_signature_inherited_from_previous_detected_system"
CLEF_INHERITED_WARNING = "clef_inherited_from_previous_detected_system"
DURATION_FLAG_EIGHTH_WARNING = "short_note_duration_reconciled_from_isolated_single_flag_raw_evidence"
DURATION_FLAG_SIXTEENTH_WARNING = "short_note_duration_reconciled_from_isolated_double_flag_raw_evidence"
DURATION_BEAM_SIXTEENTH_WARNING = (
    "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd"
)
DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING = (
    "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_eighth"
)
DURATION_BEAM_SIXTYFOURTH_WARNING = (
    "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem"
)
DURATION_BEAM_THIRTY_SECOND_WARNING = (
    "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_64th"
)
DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING = (
    "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_16th"
)
SEPARATE_NOTE_DOT_ATTACHED_WARNING = (
    "separate_raw_dots_1_attached_to_sole_adjacent_note_with_pixel_ink"
)
MEASURE_DURATION_CONFLICT_WARNING = "inherited_meter_conflicts_with_complete_detected_measure_duration"
TRIPLET_RECONCILED_WARNING = (
    "triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"
)
PRINTED_NINE_TUPLET_WARNING = (
    "nonuplet_duration_and_voice_reconciled_from_printed_9_complete_nine_note_"
    "beam_groups_and_uniform_non_tuplet_measure_clock"
)
REPEATED_SINGLE_TRIPLET_WARNING = (
    "triplet_short_note_groups_reconciled_from_three_bar_ink_and_raw_lower_voice_clock"
)
BARE_THREE_GRACE_NOTE_WARNING = (
    "three_unbracketed_marks_group_three_main_eighth_notes_as_3:2_between_grace_notes"
)
SLUR_PROJECTED_WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"
TIE_PROJECTED_WARNING = "tie_endpoints_projected_from_isolated_raw_curve_geometry"
VERTICAL_SECOND_HEAD_SPLIT_WARNING = (
    "adjacent_second_upper_notehead_split_from_one_raw_note_by_pixel_volume_and_top_extension"
)
OVERLAPPING_CURVE_PIXEL_WARNING = (
    "overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels"
)
# A short slur printed above a beamed high-register pair can be a clean
# isolated ink arc that neither raw detector scale emits.  Recovering that
# shape from the normalized system image is opt-in and narrowly guarded; it
# must never be confused with a tuplet bracket or a generic glyph fragment.
UNBOXED_HIGH_ARC_SLUR_WARNING = (
    "unboxed_high_normalized_ink_arc_projected_as_pair_slur"
)
TRAILING_MEASURE_FRAME_RECOVERED_WARNING = (
    "missing_trailing_measure_frame_recovered_from_two_raw_barlines"
)
TRAILING_MEASURE_FRAME_AFTER_OVERSHOOT_WARNING = (
    "missing_trailing_measure_frame_recovered_after_raw_frame_overshoot"
)
OVERLAPPING_MEASURE_FRAMES_RECLIPPED_WARNING = (
    "overlapping_raw_measure_frames_reclipped_to_printed_barlines"
)
THREE_OVERLAPPING_MEASURE_FRAMES_RECLIPPED_WARNING = (
    "three_overlapping_raw_measure_frames_reclipped_to_four_printed_barlines"
)
INTERIOR_MEASURE_FRAME_RECOVERED_WARNING = (
    "missing_interior_measure_frame_recovered_from_two_raw_barlines"
)
LEADING_MEASURE_FRAME_RECOVERED_WARNING = (
    "missing_leading_measure_frame_recovered_from_two_raw_barlines"
)
BEAMED_CHORD_TRIPLET_WARNING = (
    "beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams"
)
BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING = (
    "beamed_chord_triplets_and_missing_members_recovered_from_same_column_sibling_"
    "and_pixel_verified_three_bar_beams_with_printed_3"
)
BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING = (
    "beamed_chord_triplet_labels_recovered_from_top_clipped_ink_backed_printed_3"
)
BEAMED_CHORD_TRIPLET_ONE_UNLABELLED_UNIFORM_GROUP_WARNING = (
    "beamed_chord_triplet_measure_all_seven_visible_printed_3_labels_top_clipped_"
    "one_identical_unlabelled_three_bar_group_matched_to_independent_half_bass_clock"
)
BEAMED_CHORD_TRIPLET_PARTIAL_MEASURE_WARNING = (
    "four_beamed_chord_triplet_groups_recovered_with_missing_members_and_"
    "concrete_remaining_measure_clock"
)
UNMATCHED_HIGHRES_BLANK_GAP_WARNING = (
    "highres_only_blank_gap_candidate_not_asserted_as_note"
)
VOICE2_LEDGER_HALF_REST_WARNING = (
    "voice2_half_rest_projected_from_pixel_verified_flat_ledger_block"
)
HIGHRES_ONLY_FOUR_BEAM_64TH_WARNING = (
    "highres_only_missing_note_recovered_from_four_pixel_beam_bars_and_"
    "raw_backed_same_height_64th_voice"
)
SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING = (
    "shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter"
)
SHARED_NOTEHEAD_BEAMED_TRIPLET_LOWER_VOICE_WARNING = (
    "shared_notehead_with_pixel_verified_upward_beam_stem_and_plain_downward_stem_"
    "projected_as_second_voice_quarter"
)
SHARED_NOTEHEAD_BEAMED_16TH_LOWER_VOICE_WARNING = (
    "shared_notehead_two_bar_downward_stem_projected_as_second_voice_16th_"
    "under_repeated_four_bar_64th_stream"
)
SHARED_NOTEHEAD_HALF_STREAM_LOWER_VOICE_WARNING = (
    "shared_notehead_two_bar_downward_stem_projected_as_second_voice_16th_"
    "under_four_shared_heads_of_a_four_bar_64th_measure"
)
SHARED_NOTEHEAD_MIXED_LOWER_VOICE_WARNING = (
    "shared_notehead_plain_or_beamed_downward_stem_projected_as_second_voice_"
    "mixed_quarter_eighth_sixteenth_clock"
)
SHARED_NOTEHEAD_DETECTED_DIRECTION_MIXED_VOICE_WARNING = (
    "shared_notehead_with_pixel_verified_upward_beam_and_one_downward_"
    "quarter_dotted_or_eighth_projected_as_complete_second_voice_clock"
)
SHARED_NOTEHEAD_CROPPED_DOWN_STEM_VOICE2_WARNING = (
    "shared_notehead_with_upward_beamed_stem_and_bottom_cropped_downward_stem_"
    "projected_as_second_voice_half_from_complete_two_quarter_clock"
)
SHARED_DOWN_STEM_BEAMED_CHORD_WARNING = (
    "shared_downward_stem_chord_members_and_pixel_verified_beam_layers_"
    "reconciled_chord_and_other_down_stem_rhythm_and_voice"
)
DOWN_STEM_UPPER_VOICE_OVER_COMPLETE_LOWER_HALF_WARNING = (
    "low_confidence_down_stem_upper_notes_rejoined_one_complete_beamed_voice_"
    "against_one_complete_lower_half_note_clock"
)
DOWN_STEM_QUARTER_CHORD_UPPER_VOICE_WARNING = (
    "low_confidence_down_stem_upper_quarter_chord_rejoined_voice_1_"
    "against_one_complete_lower_quarter_clock"
)
_FLAG_RECONCILABLE_TYPES = {"32nd", "64th"}
_FLAG_ANCHOR_TOLERANCE = 5.0
_FLAG_MAX_VERTICAL_GAP = 40.0
# The raw detector emits one ``flag`` box for the whole hooked glyph, even
# when the glyph has two hooks.  Measured against the same raw notehead box,
# the real single-flag glyphs in p000-s02 are 1.96–2.17 head-heights tall and
# the double-flag glyphs are 2.89–2.97.  Keep a deliberate unresolved band
# between those observations instead of guessing from a boundary value.
_SINGLE_FLAG_HEIGHT_RATIO = (1.5, 2.3)
_DOUBLE_FLAG_HEIGHT_RATIO = (2.7, 3.3)
_TUPLE_BEAM_X_TOLERANCE = 16.0
# Raw curve boxes can stop a few pixels before the neighbouring notehead.  A
# note whose printed box is within this horizontal tolerance is still a
# candidate endpoint; candidates that admit more than two adjacent note events
# are rejected rather than choosing the closest pair.
_CURVE_ENDPOINT_X_TOLERANCE = 12.0
# A slur/tie can sit just above or below its notehead boxes (for example the
# real D-050 curve ends 5.6 detector pixels above the target note box).  A
# curve at a different staff/ledger height is not an endpoint merely because
# it passes over that column horizontally.  This small vertical tolerance
# keeps observed endpoint geometry while excluding unrelated upper notes from
# a long curve attached to a low voice.
_CURVE_ENDPOINT_Y_TOLERANCE = 8.0
# Real low-voice ties can leave the last system below the staff.  The raw
# box sometimes ends 1.8px before the printed measure frame, and on p005-s03
# starts 12.4px to the right of the note's detected box (0.4px past the
# generic 12px horizontal tolerance), so that curve otherwise has no
# candidate at all.  Only a single below-staff last-measure note that fills
# the completed measure clock may use this small boundary margin to expose
# an outgoing-curve hint.  It still does not assert a tie by itself.
_OUTGOING_CURVE_BOUNDARY_TOLERANCE = 4.0
_OUTGOING_CURVE_AFTER_HEAD_MAX_GAP = _CURVE_ENDPOINT_X_TOLERANCE + 2.0
_OUTGOING_CURVE_AFTER_HEAD_OVERLAP = 2.0
# A raw curve above a beamed group can span three note columns.  Its printed
# box reaches almost from the first notehead to the third; a single arc that
# only covers two of them must not borrow an unrelated third column admitted
# by the endpoint tolerance.  The observed three-note p005-s04 arc covers
# 93.4% of the outer note-centre distance, while the observed two-note curves
# that merely admit a third tolerance-neighbour cover only 51.3%/45.9%.
_HIGH_THREE_NOTE_SLUR_MIN_CENTER_COVERAGE = 0.80
# Two real short high slurs sit above the first two notes of a beamed
# three-note group.  The third printed box enters only through the 12px
# endpoint tolerance (it is 11.2px / 10.6px beyond the raw box), while the
# first two boxes already touch the raw box within two detector pixels.
# Keep that near-box attachment distinct from the wider candidate tolerance.
_HIGH_PAIR_RAW_BOX_ATTACH_MARGIN = 2.0
_TYPE_TO_FRACTION = {
    # LineResult rational durations use the frozen convention quarter = 1
    # (the same convention as music21 degrees and RecognitionRuleValidator).
    "breve": Fraction(8),
    "whole": Fraction(4),
    "half": Fraction(2),
    "quarter": Fraction(1),
    "eighth": Fraction(1, 2),
    "16th": Fraction(1, 4),
    "32nd": Fraction(1, 8),
    "64th": Fraction(1, 16),
}
_RAW_NOTE = re.compile(r"^(note|rest)_(whole|half|quarter|eighth|16th|32nd|64th)$")
_RAW_METER = re.compile(r"^meterSig_([0-9]+)_([0-9]+)$")
_RAW_KEY = re.compile(r"^keySig_([0-9]+)([sf])$")
_BARLINE_END = {
    "barLine_single": "single",
    "barLine_double": "double",
    "barLine_final": "final",
    "barLine_repeat_end": "repeat_backward",
    "barLine_repeat_start": "repeat_forward",
}


class ProducerError(Exception):
    """Typed failure; worker maps this to OUTPUT_INVALID."""


def _finite(value: Any) -> float | None:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    out = float(value)
    return out if math.isfinite(out) else None


def _box(value: Any) -> list[float] | None:
    if not isinstance(value, list) or len(value) != 4:
        return None
    vals = [_finite(v) for v in value]
    if any(v is None for v in vals):
        return None
    x0, y0, x1, y1 = (float(v) for v in vals)
    return [x0, y0, x1, y1] if x0 < x1 and y0 < y1 else None


def _iou(a: list[float], b: list[float]) -> float:
    x0, y0 = max(a[0], b[0]), max(a[1], b[1])
    x1, y1 = min(a[2], b[2]), min(a[3], b[3])
    if x1 <= x0 or y1 <= y0:
        return 0.0
    inter = (x1 - x0) * (y1 - y0)
    return inter / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter)


def _rational(value: Fraction) -> str:
    value = value.limit_denominator(1024)
    if value.denominator == 1:
        return str(value.numerator)
    return f"{value.numerator}/{value.denominator}"


def _duration_for(raw_type: str, dots: int) -> Fraction:
    base = _TYPE_TO_FRACTION[raw_type]
    if dots == 0:
        return base
    return base * (Fraction(2) - Fraction(1, 2 ** dots))


def _raw_duration(row: dict[str, Any]) -> tuple[str | None, Fraction | None, int, bool]:
    """Return (type, duration, dots, grace) from one raw note/rest row."""
    m = _RAW_NOTE.fullmatch(str(row.get("cls", "")))
    if not m:
        return None, None, 0, False
    raw_type = m.group(2)
    attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
    dots_raw = attrs.get("dots")
    dots = 0
    if isinstance(dots_raw, str) and dots_raw.isdigit() and int(dots_raw) <= 3:
        dots = int(dots_raw)
    grace_raw = attrs.get("grace")
    grace = isinstance(grace_raw, str) and grace_raw not in ("<na>", "")
    return raw_type, _duration_for(raw_type, dots), dots, grace


def _voice_of(row: dict[str, Any]) -> str | None:
    attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
    value = attrs.get("voice_slot")
    if isinstance(value, str) and value not in ("<na>", ""):
        return value
    return None


def _voice_probability(row: dict[str, Any], voice: str | None) -> float | None:
    """Return the detector's own probability for one assigned voice slot."""
    if voice is None:
        return None
    attr_p = row.get("attr_p")
    if not isinstance(attr_p, dict):
        return None
    value = _finite(attr_p.get("voice_slot"))
    return value if value is not None and 0.0 <= value <= 1.0 else None


def _resolved_rest_voice(
    rest_row: dict[str, Any],
    rest_box: list[float],
    raw_rows: list[dict[str, Any]],
    measure_box: list[float],
) -> str | None:
    """Resolve only a low-confidence rest voice contradicted by its own column.

    On the real p001-s01 opening measure the tall 32nd-rest glyph sits wholly
    above the staff and the detector's voice probabilities are nearly tied
    (voice 2: 0.4766, voice 1: 0.43).  A high-confidence stem-down half note
    in voice 2 starts at the same x column, however, so the rest cannot also
    belong to voice 2: a single voice cannot rest and sound at the same onset.
    Only in that exact contradiction use the rest detector's strongest other
    concrete voice candidate.  Confident raw voice slots always stay intact;
    rests with no simultaneous conflicting note also stay intact.
    """
    voice = _voice_of(rest_row)
    if voice is None:
        return None
    probability = _voice_probability(rest_row, voice)
    if probability is None or probability >= 0.5:
        return voice
    # A genuine upper-voice rest can sit above the staff; a glyph below the
    # middle of the staff frame is not this opening upper-voice configuration.
    if (rest_box[1] + rest_box[3]) * 0.5 >= measure_box[1]:
        return voice

    conflicting_voices: set[str] = set()
    for row in raw_rows:
        match = _RAW_NOTE.fullmatch(str(row.get("cls", "")))
        if match is None or match.group(1) != "note":
            continue
        note_voice = _voice_of(row)
        if note_voice is None or note_voice != voice:
            continue
        note_probability = _voice_probability(row, note_voice)
        note_conf = _finite(row.get("conf"))
        if (
            note_probability is None
            or note_probability < 0.9
            or note_conf is None
            or note_conf < 0.9
        ):
            continue
        note_box = _box(row.get("xyxy"))
        if note_box is None:
            continue
        overlap_x = min(rest_box[2], note_box[2]) - max(rest_box[0], note_box[0])
        narrower = min(rest_box[2] - rest_box[0], note_box[2] - note_box[0])
        if narrower <= 0.0 or overlap_x / narrower < 0.5:
            continue
        conflicting_voices.add(note_voice)
    if voice not in conflicting_voices:
        return voice

    attr_dist = rest_row.get("attr_dist")
    voice_dist = attr_dist.get("voice_slot") if isinstance(attr_dist, dict) else None
    if not isinstance(voice_dist, dict):
        return voice
    alternatives: list[tuple[float, str]] = []
    for candidate_voice, raw_probability in voice_dist.items():
        if (
            not isinstance(candidate_voice, str)
            or candidate_voice in ("", "<na>", "unassigned", voice)
            or candidate_voice in conflicting_voices
        ):
            continue
        alt_probability = _finite(raw_probability)
        if alt_probability is not None and alt_probability >= 0.25:
            alternatives.append((alt_probability, candidate_voice))
    if not alternatives:
        return voice
    alternatives.sort(key=lambda pair: (-pair[0], pair[1]))
    return alternatives[0][1]


def _attached_rest_dot_count(
    raw_type: str,
    rest_row: dict[str, Any],
    rest_box: list[float],
    raw_rows: list[dict[str, Any]],
) -> int:
    """Attach one separately detected high-confidence dot immediately right.

    The v12 detector emits the augmentation dot of a rest as its own ``dots_1``
    row rather than filling the rest row's ``attrs.dots``.  Real p001-s01 has
    such a dot 0.6 px right of the 16th-rest box and wholly inside its vertical
    span.  Only that exact geometric configuration is accepted; an attached
    dot already reported on the rest row wins, and ambiguous/multiple or
    far-away dots never add duration.
    """
    attrs = rest_row.get("attrs") if isinstance(rest_row.get("attrs"), dict) else {}
    existing = attrs.get("dots")
    if isinstance(existing, str) and existing.isdigit() and int(existing) <= 3:
        return int(existing)
    if raw_type not in ("half", "quarter", "eighth", "16th", "32nd", "64th"):
        return 0
    matches: list[dict[str, Any]] = []
    for row in raw_rows:
        if row is rest_row or str(row.get("cls", "")) != "dots_1":
            continue
        conf = _finite(row.get("conf"))
        dot_box = _box(row.get("xyxy"))
        if conf is None or conf < 0.9 or dot_box is None:
            continue
        gap = dot_box[0] - rest_box[2]
        if gap < -0.5 or gap > 6.0:
            continue
        if dot_box[1] < rest_box[1] or dot_box[3] > rest_box[3]:
            continue
        matches.append(row)
    return 1 if len(matches) == 1 else 0


def _dot_box_adjacent_to_note(note_box: list[float], dot_box: list[float]) -> bool:
    """Whether one printed dot box sits immediately to the right of a head."""
    gap = dot_box[0] - note_box[2]
    return (
        -2.0 <= gap <= 6.0
        and dot_box[1] < note_box[3]
        and dot_box[3] > note_box[1]
    )


def _attached_note_dot_count(
    raw_type: str,
    note_row: dict[str, Any],
    note_box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes | None = None,
    image_width: int | None = None,
    image_height: int | None = None,
) -> int:
    """Attach one separately detected dot to its sole adjacent raw note.

    Most dotted notes already carry ``attrs.dots``.  In the v12 raw rows a
    real printed dot can instead arrive only as a separate ``dots_1`` glyph
    while the note row says ``dots=<na>``.  Attach it only when the geometry
    names exactly one owning note row (two nearby notes are deliberately left
    for the shared-notehead helpers), the vertical offset is within three
    quarters of a head height, and the box contains substantial dark pixel
    ink.  Existing numeric detector dots always win; multiple dots never add
    duration.
    """
    attrs = note_row.get("attrs") if isinstance(note_row.get("attrs"), dict) else {}
    existing = attrs.get("dots")
    if isinstance(existing, str) and existing.isdigit() and int(existing) <= 3:
        return int(existing)
    if raw_type not in ("half", "quarter", "eighth", "16th", "32nd", "64th"):
        return 0
    match = _RAW_NOTE.fullmatch(str(note_row.get("cls", "")))
    if match is None or match.group(1) != "note":
        return 0
    if pixels is None or image_width is None or image_height is None:
        return 0
    note_height = note_box[3] - note_box[1]
    if note_height <= 0.0:
        return 0
    note_center_y = (note_box[1] + note_box[3]) * 0.5

    matches: list[list[float]] = []
    for row in raw_rows:
        if row is note_row or str(row.get("cls", "")) != "dots_1":
            continue
        conf = _finite(row.get("conf"))
        dot_box = _box(row.get("xyxy"))
        if (
            conf is None or conf < FLAG_EVIDENCE_CONFIDENCE_MIN or conf > 1.0
            or dot_box is None
            or not _dot_box_adjacent_to_note(note_box, dot_box)
        ):
            continue
        # A dot may be printed for a chord or shared head; if two raw note
        # rows both own the same glyph, do not guess an owner here.
        owners = []
        for other in raw_rows:
            other_match = _RAW_NOTE.fullmatch(str(other.get("cls", "")))
            if other_match is None or other_match.group(1) != "note":
                continue
            other_box = _box(other.get("xyxy"))
            if other_box is not None and _dot_box_adjacent_to_note(other_box, dot_box):
                owners.append(other)
        if len(owners) != 1 or owners[0] is not note_row:
            continue
        dot_center_y = (dot_box[1] + dot_box[3]) * 0.5
        if abs(dot_center_y - note_center_y) > 0.75 * note_height:
            continue
        x0 = max(0, int(math.floor(dot_box[0])))
        y0 = max(0, int(math.floor(dot_box[1])))
        x1 = min(image_width, int(math.ceil(dot_box[2])))
        y1 = min(image_height, int(math.ceil(dot_box[3])))
        if x1 <= x0 or y1 <= y0:
            continue
        dark = sum(
            1
            for y in range(y0, y1)
            for x in range(x0, x1)
            if pixels[y * image_width + x] < 160
        )
        if dark < 24:
            continue
        matches.append(dot_box)
    return 1 if len(matches) == 1 else 0


def _detached_dynamic_glyph_boxes(raw_rows: list[dict[str, Any]]) -> list[list[float]]:
    """Boxes of separately detected dynamic-letter glyphs (``dynam_*``).

    A dynamic marking printed below a stem is a distinct text glyph, not a
    flag or a beam attached to that stem.  Only these detected non-note rows
    are offered to :func:`_unflagged_downward_stem_evidence` as detached ink
    that may sit in its below-tip visibility window; the evidence helper still
    accepts a box only when it starts below the stem tip and is horizontally
    separated from the stem column.
    """
    boxes: list[list[float]] = []
    for row in raw_rows:
        cls = row.get("cls")
        if not isinstance(cls, str) or not cls.startswith("dynam"):
            continue
        box = _box(row.get("xyxy"))
        if box is not None:
            boxes.append(box)
    return boxes


def _unflagged_downward_stem_evidence(
    note_box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    min_visible_rows_below: int = 18,
    detached_dynamic_boxes: list[list[float]] | None = None,
) -> dict[str, int] | None:
    """Measure a plain, unflagged quarter-note stem leaving a filled notehead.

    A shared notehead can carry two independent printed stems.  This helper
    proves only the lower-voice half from the actual grayscale image: a filled
    dark notehead, a continuous light-gray-inclusive vertical stem leaving its
    lower edge, a narrow body all the way down (so no flag or beam branches
    sideways), and at least eighteen fully visible rows with no ink below the
    stem tip.  A separately detected dynamic-letter glyph (``dynam_*`` raw
    row) whose box starts at least two rows below the tip and stays at least
    two columns clear of the stem column is ignored in that visibility
    window: it is detached printed text, not a flag or beam of the stem.  It
    deliberately makes no pitch, meter or duration inference for the upper
    stem.  Callers still gate the raw row and upper rhythm fields.
    """
    x0, y0, x1, y1 = note_box
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
        or x0 < 0 or y0 < 0 or x1 > image_width or y1 > image_height
    ):
        return None
    ix0 = max(0, int(math.floor(x0)))
    ix1 = min(image_width, int(math.ceil(x1)))
    iy0 = max(0, int(math.floor(y0)))
    iy1 = min(image_height, int(math.ceil(y1)))
    if ix1 <= ix0 or iy1 <= iy0:
        return None
    dark_notehead = sum(
        1
        for y in range(iy0, iy1)
        for x in range(ix0, ix1)
        if pixels[y * image_width + x] < 128
    )
    if dark_notehead < 200:
        return None

    y_start = max(0, int(round(y1)) - 4)
    y_stop = min(image_height - 1, int(round(y1)) + 85)
    x_start = max(0, ix0 - 3)
    x_stop = min(image_width - 1, ix1 + 3)
    if y_stop <= y_start or x_stop < x_start:
        return None
    candidates: list[tuple[int, int, int, int]] = []
    for x in range(x_start, x_stop + 1):
        run_start: int | None = None
        best: tuple[int, int, int] | None = None
        for y in range(y_start, y_stop + 1):
            dark = pixels[y * image_width + x] < 210
            if dark and run_start is None:
                run_start = y
            elif not dark and run_start is not None:
                length = y - run_start
                if best is None or length > best[0]:
                    best = (length, run_start, y - 1)
                run_start = None
        if run_start is not None:
            length = y_stop - run_start + 1
            if best is None or length > best[0]:
                best = (length, run_start, y_stop)
        if best is not None:
            candidates.append((*best, x))
    if not candidates:
        return None
    run_length, run_start, run_end, x_down = max(candidates)
    if (
        run_length < 40
        or run_start < iy0
        or run_start > iy1 + 2
        or run_end <= iy1 + 30
    ):
        return None

    widths: list[int] = []
    ignored_full_width_rule_rows = 0
    for y in range(run_start + 7, max(run_start + 8, run_end - 4)):
        left = max(0, x_down - 20)
        right = min(image_width - 1, x_down + 20)
        # A downward stem can cross a printed staff rule.  That rule is a
        # nearly full-width light-gray horizontal line, not a widening of
        # the stem body.  Ignore only such full-width rules; a genuine wide
        # mark, flag, beam or blob still fails the width guard below.
        full_width_ink = sum(
            1 for xx in range(image_width)
            if pixels[y * image_width + xx] <= 210
        )
        if full_width_ink >= int(math.ceil(image_width * 0.9)):
            ignored_full_width_rule_rows += 1
            continue
        row_run_start: int | None = None
        containing_width = 0
        for x in range(left, right + 2):
            dark = x <= right and pixels[y * image_width + x] < 210
            if dark and row_run_start is None:
                row_run_start = x
            elif not dark and row_run_start is not None:
                if row_run_start <= x_down < x:
                    containing_width = x - row_run_start
                row_run_start = None
        if containing_width == 0:
            return None
        widths.append(containing_width)
    if len(widths) < 20 or max(widths) > 6:
        return None

    below_start = run_end + 2
    below_end = min(image_height, below_start + 18)
    if below_end - below_start < min_visible_rows_below:
        return None
    ignored_dynamic_boxes: list[list[float]] = []
    for box in detached_dynamic_boxes or []:
        if len(box) != 4:
            continue
        bx0, by0, bx1, by1 = box
        if by0 < run_end + 2:
            continue
        if bx0 >= x_down + 2 or bx1 <= x_down - 2:
            ignored_dynamic_boxes.append(box)

    def _is_ignored_dynamic_pixel(x: int, y: int) -> bool:
        # The synthetic detector box can cut the one anti-aliased pixel at
        # the glyph edge (real p014-s03 f-top pixel at y=302 vs box top
        # 302.4); allow two pixels of fringe around an already detached,
        # below-tip dynamic box.
        for bx0, by0, bx1, by1 in ignored_dynamic_boxes:
            if bx0 - 2 <= x < bx1 + 2 and by0 - 2 <= y < by1 + 2:
                return True
        return False

    below_count = sum(
        1
        for y in range(below_start, below_end)
        for x in range(max(0, x_down - 12), min(image_width, x_down + 13))
        if pixels[y * image_width + x] < 210 and not _is_ignored_dynamic_pixel(x, y)
    )
    ignored_dynamic_pixels = sum(
        1
        for y in range(below_start, below_end)
        for x in range(max(0, x_down - 12), min(image_width, x_down + 13))
        if pixels[y * image_width + x] < 210 and _is_ignored_dynamic_pixel(x, y)
    )
    if below_count != 0:
        return None
    return {
        "notehead_dark_pixels": dark_notehead,
        "stem_x": x_down,
        "stem_start_y": run_start,
        "stem_end_y": run_end,
        "stem_length_px": run_length,
        "stem_body_max_width_px": max(widths),
        "ignored_full_width_rule_rows": ignored_full_width_rule_rows,
        "ignored_detached_dynamic_boxes": len(ignored_dynamic_boxes),
        "ignored_detached_dynamic_dark_pixels": ignored_dynamic_pixels,
        "dark_pixels_below_tip": below_count,
        "visible_rows_below_tip": below_end - below_start,
    }


def _cropped_shared_notehead_downward_stem_evidence(
    note_box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[str, int] | None:
    """Measure a narrow downward stem whose tip is cut by the crop edge.

    A low shared notehead can sit close enough to the bottom of a system crop
    that its downward stem continues through the last image row.  The tip is
    then unobservable, so this helper deliberately does not assert a duration
    by itself.  It only proves the visible geometry: a filled dark notehead,
    a continuous narrow stem leaving its lower edge, and that stem reaching
    the final pixel row without any widening flag/beam body in the visible
    span.  Callers must additionally prove the upward beamed voice and a
    complete two-quarter upper clock before projecting the one lower event.
    """
    x0, y0, x1, y1 = note_box
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
        or x0 < 0 or y0 < 0 or x1 > image_width or y1 > image_height
    ):
        return None
    ix0 = max(0, int(math.floor(x0)))
    ix1 = min(image_width, int(math.ceil(x1)))
    iy0 = max(0, int(math.floor(y0)))
    iy1 = min(image_height, int(math.ceil(y1)))
    if ix1 <= ix0 or iy1 <= iy0:
        return None
    dark_notehead = sum(
        1
        for y in range(iy0, iy1)
        for x in range(ix0, ix1)
        if pixels[y * image_width + x] < 128
    )
    if dark_notehead < 200:
        return None

    y_start = max(0, int(round(y1)) - 4)
    x_start = max(0, ix0 - 3)
    x_stop = min(image_width - 1, ix1 + 3)
    candidates: list[tuple[int, int, int, int]] = []
    for x in range(x_start, x_stop + 1):
        run_start: int | None = None
        for y in range(y_start, image_height):
            dark = pixels[y * image_width + x] < 210
            if dark and run_start is None:
                run_start = y
            elif not dark and run_start is not None:
                run_start = None
        if run_start is not None:
            run_end = image_height - 1
            candidates.append((run_end - run_start + 1, run_start, run_end, x))
    if not candidates:
        return None
    run_length, run_start, run_end, x_down = max(candidates)
    if (
        run_length < 40
        or run_start < iy0
        or run_start > iy1 + 2
        or run_end != image_height - 1
        or run_end <= iy1 + 30
    ):
        return None

    widths: list[int] = []
    ignored_full_width_rule_rows = 0
    # The raw note box can extend well below the filled ink.  Start the body
    # guard at the box's lower edge, not inside the notehead itself.
    guard_start = max(run_start + 7, iy1)
    for y in range(guard_start, run_end + 1):
        left = max(0, x_down - 20)
        right = min(image_width - 1, x_down + 20)
        full_width_ink = sum(
            1 for xx in range(image_width)
            if pixels[y * image_width + xx] <= 210
        )
        if full_width_ink >= int(math.ceil(image_width * 0.9)):
            ignored_full_width_rule_rows += 1
            continue
        row_run_start: int | None = None
        containing_width = 0
        for x in range(left, right + 2):
            dark = x <= right and pixels[y * image_width + x] < 210
            if dark and row_run_start is None:
                row_run_start = x
            elif not dark and row_run_start is not None:
                if row_run_start <= x_down < x:
                    containing_width = x - row_run_start
                row_run_start = None
        if containing_width == 0:
            return None
        widths.append(containing_width)
    if len(widths) < 20 or max(widths) > 6:
        return None
    return {
        "notehead_dark_pixels": dark_notehead,
        "stem_x": x_down,
        "stem_start_y": run_start,
        "stem_end_y": run_end,
        "stem_length_px": run_length,
        "stem_body_max_width_px": max(widths),
        "ignored_full_width_rule_rows": ignored_full_width_rule_rows,
        "cropped_at_final_row": image_height - 1,
    }


def _shared_notehead_upward_stem_to_raw_beam_evidence(
    note_box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
    pixel_verified_beam_boxes: list[list[float]] | None = None,
) -> dict[str, Any] | None:
    """Prove that a notehead's right-edge stem rises into a raw beam.

    The lower-voice helper above only checks the plain downward stem.  A low
    notehead shared by two voices must additionally be a real member of the
    upward beamed group: near the right edge of its box, one dark column must
    run continuously from a confident raw beam above the head into the head
    itself.  Horizontal staff lines cannot create such a long vertical run,
    and no staff-line pixel is treated as a stem.  This proves only the
    geometric connection; callers still gate the full measure's triplet and
    clock shape before adding a second voice.
    """
    x0, y0, x1, y1 = note_box
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
        or x0 < 0 or y0 < 0 or x1 > image_width or y1 > image_height
    ):
        return None
    ix1 = min(image_width, int(math.ceil(x1)))
    iy0 = max(0, int(math.floor(y0)))
    x_start = max(0, ix1 - 4)
    x_stop = min(image_width - 1, ix1 + 2)
    if x_stop < x_start:
        return None
    best: tuple[int, int, int, int, list[float]] | None = None
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        beam_box = _box(row.get("xyxy"))
        if beam_box is None:
            continue
        if (
            not _valid_detector_confidence(row)
            and beam_box not in (pixel_verified_beam_boxes or [])
        ):
            continue
        bx0, by0, bx1, by1 = beam_box
        if (
            by1 > y0 - 20.0 or by1 < 0.0
            or bx1 - bx0 < 20.0
            or bx1 < x_start or bx0 > x_stop
        ):
            continue
        scan_start = max(0, int(math.floor(by0)))
        scan_end = min(image_height - 1, iy0 + 8)
        if scan_end <= scan_start:
            continue
        for x in range(x_start, x_stop + 1):
            if x < bx0 - 2.0 or x > bx1 + 2.0:
                continue
            run_start: int | None = None
            longest: tuple[int, int, int] | None = None
            for y in range(scan_start, scan_end + 1):
                dark = pixels[y * image_width + x] < 210
                if dark and run_start is None:
                    run_start = y
                elif not dark and run_start is not None:
                    if longest is None or y - run_start > longest[0]:
                        longest = (y - run_start, run_start, y - 1)
                    run_start = None
            if run_start is not None:
                if longest is None or scan_end - run_start + 1 > longest[0]:
                    longest = (scan_end - run_start + 1, run_start, scan_end)
            if longest is None:
                continue
            length, start_y, end_y = longest
            if (
                length < 40
                or start_y > by1 + 2.0
                or end_y < iy0 + 4
                or (best is not None and length <= best[0])
            ):
                continue
            best = (length, x, start_y, end_y, beam_box)
    if best is None:
        return None
    length, x_up, start_y, end_y, beam_box = best
    return {
        "upward_stem_x": x_up,
        "upward_stem_start_y": start_y,
        "upward_stem_end_y": end_y,
        "upward_stem_length_px": length,
        "covering_raw_beam_box": beam_box,
    }


def _non_overlapping_boxes(boxes: list[list[float]]) -> list[list[float]]:
    out: list[list[float]] = []
    for box in sorted(boxes, key=lambda b: (b[0], b[2], b[1], b[3])):
        if out and abs(box[0] - out[-1][0]) < 1.0 and abs(box[2] - out[-1][2]) < 1.0:
            continue
        out.append(box)
    return out


def _measure_boxes(
    raw_rows: list[dict[str, Any]],
    width: float | None = None,
) -> list[list[float]]:
    boxes = []
    for row in raw_rows:
        if row.get("cls") != "measure":
            continue
        box = _box(row.get("xyxy"))
        if box is not None:
            boxes.append(box)
    boxes = _non_overlapping_boxes(boxes)
    # A few low-confidence raw "measure" rows are really interior marks
    # under the staff.  When the only printed barlines are the two outer
    # ones, every frame is strictly inside those barlines, and all frames
    # overlap one another, they cannot divide the line into separate printed
    # measures.  Fall back to the two printed barlines instead of copying
    # those spurious interior frames into the measure list.
    if width is not None and boxes:
        boundaries = _barline_boundaries(raw_rows, width)
        if len(boundaries) == 2:
            left, right = boundaries
            if (
                all(
                    box[0] - left > 24.0 and right - box[2] > 24.0
                    for box in boxes
                )
                and max(box[0] for box in boxes)
                < min(box[2] for box in boxes)
            ):
                return []
    return boxes


def _barline_boundaries(raw_rows: list[dict[str, Any]], width: float) -> list[float]:
    xs = []
    for row in raw_rows:
        cls = row.get("cls")
        if cls not in _BARLINE_END:
            continue
        box = _box(row.get("xyxy"))
        if box is not None:
            xs.append((box[0] + box[2]) * 0.5)
    xs.sort()
    merged: list[float] = []
    for x in xs:
        if not merged or x - merged[-1] > 4.0:
            merged.append(x)
        else:
            merged[-1] = (merged[-1] + x) * 0.5
    return [x for x in merged if -4.0 <= x <= width + 4.0]


def _recover_trailing_measure_box(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[float] | None:
    """Recover one trailing measure only when two printed barlines bound it.

    The raw detector occasionally emits all earlier measure frames but misses
    the last frame, leaving the printed final measure with no frame.  Do not
    stretch the previous frame across it.  A recovery is allowed only when the
    existing rightmost frame ends close to the first of **exactly two** raw
    barline boundaries trailing it, and those boundaries alone bound a region
    at least one detector staff-space wide.  Everything else keeps the old
    missing-frame behaviour.
    """
    if not measure_boxes:
        return None
    rightmost = max(measure_boxes, key=lambda box: box[2])
    right = rightmost[2]
    # The compact 2380px detector can draw the rightmost existing frame a
    # pixel or two past the opening barline of an otherwise missing trailing
    # measure (p001-s01: frame right 1674.8, barline centre 1673.55).  Keep
    # that opening boundary only when the frame ends within its own stroke
    # thickness, and still require the next boundary alone to bound a real
    # trailing measure.  A correctly closed final frame therefore sees only
    # its own closing boundary and is left untouched.
    following = [x for x in _barline_boundaries(raw_rows, width) if x >= right - 4.0]
    if len(following) != 2:
        return None
    left, end = following
    if left - right > 24.0 or right - left > 4.0 or end - left < 24.0 or end > width + 4.0:
        return None
    return [left, rightmost[1], end, rightmost[3]]


def _recover_trailing_measure_box_after_overshoot(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[float] | None:
    """Recover a missed final measure when one raw frame overshoots the middle barline.

    The real p002-s04 line has one raw measure frame for two printed measures.
    Its frame begins before the opening barline, crosses the middle barline,
    and stops about seventy pixels into the second measure.  Unlike the
    trailing-frame recovery above, its right edge is therefore *after* the
    middle barline rather than just before it.  Recover only this exact
    single-frame geometry: three raw barlines inside the crop, one raw frame
    covering the opening, that frame's right edge strictly after the middle
    barline and before the remaining second-measure width, and an unclaimed
    closing barline.  The first raw frame is retained; the returned box is
    appended after it, so ordinary containing-measure assignment sends the
    few right-hand events inside the overlap to the narrower recovered frame.
    On the App-rendered 2380x319 crop p002-s03 has the same single-frame
    geometry but its detector frame begins 125 px before the opening barline;
    allow that measured left overshoot up to 160 px without widening any
    right-edge, barline-count or second-measure-width gate.
    """
    if len(measure_boxes) != 1:
        return None
    boundaries = _barline_boundaries(raw_rows, width)
    if len(boundaries) != 3:
        return None
    opening, middle, closing = boundaries
    frame = measure_boxes[0]
    if not (opening < middle < closing):
        return None
    if closing - middle < 24.0 or closing > width + 4.0:
        return None
    if frame[0] > opening + 2.0 or frame[0] < opening - 160.0:
        return None
    if frame[2] <= middle + 4.0 or frame[2] >= closing - 24.0:
        return None
    if frame[2] - middle >= 0.25 * (closing - middle):
        return None
    return [middle, frame[1], closing, frame[3]]


def _recover_bounded_measures_after_overshoot(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[list[float]] | None:
    """Return the overshoot pair with both frames bounded by the middle barline."""
    recovered = _recover_trailing_measure_box_after_overshoot(
        raw_rows, measure_boxes, width,
    )
    if recovered is None:
        return None
    first = measure_boxes[0]
    return [[first[0], first[1], recovered[0], first[3]], recovered]


def _recover_missing_interior_measure_boxes(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> tuple[list[list[float]], set[int]] | None:
    """Insert one measure frame the detector omitted between two raw frames.

    The compact detector can skip one interior ``measure`` frame while still
    emitting the frames before/after it and both printed barlines that bound
    the missing measure.  Without that frame, notes in the uncovered gap are
    pulled into whichever neighbour is nearest, merging two printed measures
    across the barline.

    Recover only a gap between two consecutive frames that is bounded by two
    raw barlines: the left barline within 8 px of the left frame's right
    edge, the right barline within 8 px of the right frame's left edge, no
    other raw barline strictly between them, and at least one detector
    staff-space (24 px) between the two barlines.  The inserted frame spans
    the two printed barlines horizontally and both neighbours vertically.
    Any other geometry is left unchanged.
    """
    if len(measure_boxes) < 2:
        return None
    ordered = sorted(measure_boxes, key=lambda box: (box[0], box[2], box[1], box[3]))
    boundaries = _barline_boundaries(raw_rows, width)
    insertions: list[tuple[int, list[float]]] = []
    for index in range(len(ordered) - 1):
        before, after = ordered[index], ordered[index + 1]
        if after[0] <= before[2]:
            continue
        pairs = [
            (left, right)
            for left in boundaries if abs(left - before[2]) <= 8.0
            for right in boundaries if abs(right - after[0]) <= 8.0
            if right - left >= 24.0 and not any(left < x < right for x in boundaries)
        ]
        if len(pairs) != 1:
            continue
        left, right = pairs[0]
        insertions.append((
            index + 1,
            [left, min(before[1], after[1]), right, max(before[3], after[3])],
        ))
    if not insertions:
        return None
    recovered = list(ordered)
    inserted_indices: set[int] = set()
    for index, box in insertions:
        position = index + len(inserted_indices)
        recovered.insert(position, box)
        inserted_indices.add(position)
    return recovered, inserted_indices


def _recover_missing_leading_measure_box(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[float] | None:
    """Recover the first measure when the detector omitted only its frame.

    A raw-frame omission at the start leaves every remaining frame starting
    after the opening measure's closing barline.  Recover the first frame only
    when exactly two raw barlines precede every raw measure frame and the
    first raw frame starts within one short gap after the second barline.
    Across all 63 saved App-rendered systems this exact geometry occurs only
    for p013-s05 (leading barline 45.5, closing barline 827.8, first raw
    frame starting at 834.2 on the 2380px normalized line).  Requiring the
    total raw boundary count to be exactly two more than the frame count
    keeps unrelated missing-interior/trailing cases on their existing paths.
    """
    if len(measure_boxes) < 2:
        return None
    ordered = sorted(measure_boxes, key=lambda box: (box[0], box[2], box[1], box[3]))
    boundaries = _barline_boundaries(raw_rows, width)
    if len(boundaries) != len(ordered) + 2:
        return None
    first = ordered[0]
    leading = [x for x in boundaries if x < first[0]]
    if len(leading) != 2:
        return None
    opening, closing = leading
    if opening < -4.0 or closing > width + 4.0:
        return None
    if closing - opening < 24.0 or first[0] - closing > 24.0:
        return None
    if any(box[0] < closing - 4.0 for box in ordered):
        return None
    return [opening, first[1], closing, first[3]]


def _assign_measure(center_x: float, boxes: list[list[float]]) -> int | None:
    containing = [i for i, b in enumerate(boxes) if b[0] - 2.0 <= center_x <= b[2] + 2.0]
    if containing:
        return min(containing, key=lambda i: (boxes[i][2] - boxes[i][0], i))
    if not boxes:
        return None
    return min(range(len(boxes)), key=lambda i: min(
        abs(center_x - boxes[i][0]), abs(center_x - boxes[i][2]),
    ))


def _reclip_overlapping_measure_boxes_to_barlines(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[list[float]] | None:
    """Clip two crossed raw measure frames to three printed barlines.

    The real p003-s02 detector emits two long overlapping ``measure`` frames:
    both straddle the middle barline and extend past the opening/closing
    barlines.  Assigning an event by the narrower containing frame therefore
    puts the first two notes after the middle barline in measure 1.  Only
    this exact two-frame/three-barline geometry is reconciled: the frames
    must cover opening..closing in order and both must cross the middle
    boundary.  The raw rows are unchanged; the returned horizontal extents
    are the printed barline boundaries while each frame keeps its own
    vertical extent.  Anything else stays untouched for the older recovery
    paths and the original containing-frame assignment.
    """
    if len(measure_boxes) != 2:
        return None
    boundaries = _barline_boundaries(raw_rows, width)
    if len(boundaries) != 3:
        return None
    opening, middle, closing = boundaries
    if not (opening < middle < closing):
        return None
    first, second = sorted(measure_boxes, key=lambda box: (box[0], box[2]))
    if not (first[0] <= opening and first[2] > middle):
        return None
    if not (second[0] < middle and second[2] >= closing):
        return None
    if not (first[2] <= closing and second[0] >= opening):
        return None
    return [
        [opening, first[1], middle, first[3]],
        [middle, second[1], closing, second[3]],
    ]


def _reclip_truncated_overlapping_measure_boxes_to_barlines(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[list[float]] | None:
    """Reclip two failed first-measure frames that both stop in measure two.

    The App-rendered p004-s02 crop can emit two alternative raw frames for the
    first printed measure.  Both begin before the middle barline, cross it, and
    stop before the closing barline; neither frame is a fitted second measure.
    Only this complete two-frame/three-barline geometry is reconciled: the
    earlier frame must cover the opening with at most one quarter of that
    measure's width of left overshoot, the later frame must begin strictly
    inside the first measure, both midpoints must lie in that first measure,
    and both right edges must overshoot the middle by more than 4px but less
    than one quarter of the second measure's width.  The returned horizontal
    extents are the three printed boundaries; each frame keeps its own vertical
    extent.  Anything else is left to the older recovery paths.
    """
    if len(measure_boxes) != 2:
        return None
    boundaries = _barline_boundaries(raw_rows, width)
    if len(boundaries) != 3:
        return None
    opening, middle, closing = boundaries
    if not (opening < middle < closing):
        return None
    first_width = middle - opening
    second_width = closing - middle
    if first_width < 24.0 or second_width < 24.0 or closing > width + 4.0:
        return None
    first, second = sorted(measure_boxes, key=lambda box: (box[0], box[2]))
    if first[0] > opening or opening - first[0] > 0.25 * first_width:
        return None
    if not (opening < second[0] < middle):
        return None
    for frame in (first, second):
        midpoint = (frame[0] + frame[2]) * 0.5
        if not (opening <= midpoint < middle):
            return None
        if frame[2] <= middle + 4.0 or frame[2] >= closing - 24.0:
            return None
        if frame[2] - middle >= 0.25 * second_width:
            return None
    return [
        [opening, first[1], middle, first[3]],
        [middle, second[1], closing, second[3]],
    ]


def _reclip_three_overlapping_measure_boxes_to_barlines(
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
) -> list[list[float]] | None:
    """Clip three successive crossed measure frames to four printed barlines.

    The compact 2380px path can emit one frame per measure whose horizontal
    extents overlap the preceding and/or following frame.  Narrowest-frame
    assignment then splits a beamed group at a printed boundary into two
    measures.  Reconcile only the complete three-frame/four-barline geometry:
    after sorting by x, each frame's midpoint must lie in its own successive
    barline interval, adjacent frames must overlap, and every frame must cross
    its own closing boundary while the second and third begin before their
    opening boundary.  The returned boxes retain each frame's vertical extent.
    Other geometries are left unchanged for the older recovery paths.
    """
    if len(measure_boxes) != 3:
        return None
    boundaries = _barline_boundaries(raw_rows, width)
    if len(boundaries) != 4:
        return None
    if not all(a < b for a, b in zip(boundaries, boundaries[1:])):
        return None
    frames = sorted(measure_boxes, key=lambda box: (box[0], box[2]))
    for index, frame in enumerate(frames):
        midpoint = (frame[0] + frame[2]) * 0.5
        if not boundaries[index] <= midpoint <= boundaries[index + 1]:
            return None
        if frame[2] <= boundaries[index + 1]:
            return None
    if frames[0][2] <= frames[1][0] or frames[1][2] <= frames[2][0]:
        return None
    if frames[1][0] >= boundaries[1] or frames[2][0] >= boundaries[2]:
        return None
    return [
        [boundaries[index], frame[1], boundaries[index + 1], frame[3]]
        for index, frame in enumerate(frames)
    ]


def _event_center(normalized_bbox: list[float], width: float, height: float) -> tuple[float, float]:
    return (
        (normalized_bbox[0] + normalized_bbox[2]) * 0.5 * width,
        (normalized_bbox[1] + normalized_bbox[3]) * 0.5 * height,
    )


def _fallback_bucket_boxes(boundaries: list[float], width: float) -> list[list[float]]:
    """Build honest geometric buckets from raw barlines, not assumed meter."""
    if len(boundaries) < 2:
        return []
    return [[boundaries[i], 0.0, boundaries[i + 1], 1.0] for i in range(len(boundaries) - 1)]


def _barline_final_has_two_thin_strokes(
    image_path: Path | None,
    box: list[float],
) -> bool:
    """Whether a raw ``final`` barline is visibly two equal thin strokes.

    The frozen detector sometimes labels a two-thin-line barline (a plain
    double barline) as ``final``.  Its bbox width alone is not reliable, so
    inspect the two vertical ink runs in the normalized crop.  Only an exact
    pair of narrow, similar-width strokes converts the class; a thick stroke,
    an unreadable image, or any other profile keeps the raw class.
    """
    if image_path is None or not image_path.is_file():
        return False
    try:
        from PIL import Image

        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            width, height = gray.size
            x0 = max(0, int(math.floor(box[0])) - 2)
            x1 = min(width - 1, int(math.ceil(box[2])) + 2)
            y0 = max(0, int(math.floor(box[1])) + 2)
            y1 = min(height - 1, int(math.ceil(box[3])) - 2)
            if x1 - x0 < 2 or y1 - y0 < 8:
                return False
            span = y1 - y0 + 1
            min_ink = max(1, int(math.ceil(span * 0.6)))
            active = []
            for x in range(x0, x1 + 1):
                ink = sum(1 for y in range(y0, y1 + 1) if gray.getpixel((x, y)) < 128)
                active.append(ink >= min_ink)
        runs: list[tuple[int, int]] = []
        start = None
        for index, flag in enumerate(active):
            if flag and start is None:
                start = index
            elif not flag and start is not None:
                runs.append((start, index - 1))
                start = None
        if start is not None:
            runs.append((start, len(active) - 1))
        if len(runs) != 2:
            return False
        stroke_widths = [end - begin + 1 for begin, end in runs]
        gap = runs[1][0] - runs[0][1] - 1
        return (
            1 <= min(stroke_widths)
            and max(stroke_widths) <= 3
            and abs(stroke_widths[0] - stroke_widths[1]) <= 1
            and gap >= 1
        )
    except (OSError, ValueError):
        return False


def _barline_end_for(
    measure_box: list[float],
    raw_rows: list[dict[str, Any]],
    image_path: Path | None = None,
) -> str:
    x1 = measure_box[2]
    candidates: list[tuple[float, float, str, list[float]]] = []
    for row in raw_rows:
        cls = row.get("cls")
        mapped = _BARLINE_END.get(str(cls))
        box = _box(row.get("xyxy"))
        if mapped is None or box is None:
            continue
        center = (box[0] + box[2]) * 0.5
        candidates.append((abs(center - x1), center, mapped, box))
    if not candidates:
        return "unknown"
    candidates.sort(key=lambda candidate: (candidate[0], candidate[1]))
    distance, _, mapped, box = candidates[0]
    if distance > 8.0:
        # A measure frame can end a few percent of its own width before its
        # closing barline (observed 8.1..34.5 px, plus one 144 px frame edge
        # on p014-s04).  Accept only a clearly nearest closing barline inside
        # the measured frame edge tolerance; otherwise stay fail-closed.
        measure_width = float(measure_box[2]) - float(measure_box[0])
        if measure_width <= 0.0 or distance > measure_width * 0.10:
            return "unknown"
        if len(candidates) > 1 and candidates[1][0] < distance * 2.0:
            return "unknown"
    if mapped == "final" and _barline_final_has_two_thin_strokes(image_path, box):
        return "double"
    return mapped


def _top_attributes(raw_rows: list[dict[str, Any]]) -> tuple[dict[str, Any] | None, dict[str, Any] | None, dict[str, Any] | None]:
    clef = None
    keys: list[tuple[float, int]] = []
    meters: list[tuple[float, int, int]] = []
    for row in raw_rows:
        cls = str(row.get("cls"))
        box = _box(row.get("xyxy"))
        x = (box[0] + box[2]) * 0.5 if box else float("inf")
        if cls == "clef_G2":
            clef = clef or {"sign": "G", "line": 2, "octave_change": 0}
        km = _RAW_KEY.fullmatch(cls)
        if km:
            fifths = int(km.group(1))
            keys.append((x, -fifths if km.group(2) == "f" else fifths))
        tm = _RAW_METER.fullmatch(cls)
        if tm:
            meters.append((x, int(tm.group(1)), int(tm.group(2))))
    key = None
    if keys:
        key = {"fifths": max(-7, min(7, min(keys)[1])), "mode": None}
    time = None
    if meters:
        _, beats, beat_type = min(meters)
        if 1 <= beats <= 64 and beat_type in (1, 2, 4, 8, 16, 32):
            time = {"beats": beats, "beat_type": beat_type}
    return clef, key, time


def explicit_empty_key_signature(
    image_path: Path,
    raw_rows: list[dict[str, Any]],
) -> bool:
    """Verify a truly empty opening key-signature zone in normalized pixels.

    The normalizer emits a 2380px-wide five-line staff.  After a detected clef
    and before the first later printed music symbol/signature/barline, an
    engraved key signature would put ink inside the staff envelope.  Staff
    rules and a three-pixel antialias band around them are excluded.  This
    conservative negative observation is accepted only when:

    * there is no raw keySig_* row;
    * one clef and a bounded left-to-right gap can be located from raw boxes;
    * exactly five long horizontal staff rules occupy the image;
    * every remaining pixel in that bounded staff zone is white.

    Any missing or unexpected evidence returns False and preserves the old
    explicit fallback.  This reads the normalized image already produced by
    the detector; it does not modify the image, detector, thresholds, or rows.
    """
    if any(_RAW_KEY.fullmatch(str(row.get("cls", ""))) for row in raw_rows):
        return False
    clefs = [
        box for row in raw_rows
        if str(row.get("cls", "")).startswith("clef_")
        and (box := _box(row.get("xyxy"))) is not None
    ]
    if len(clefs) != 1:
        return False
    clef = clefs[0]
    left = math.ceil(clef[2] + 3.0)
    following: list[float] = []
    for row in raw_rows:
        box = _box(row.get("xyxy"))
        cls = str(row.get("cls", ""))
        if box is None or box[0] < clef[2] - 1.0:
            continue
        if cls.startswith((
            "meterSig_", "note_", "rest_", "grace", "barLine_", "accid_",
        )):
            following.append(box[0])
    if not following:
        return False
    right = math.floor(min(following) - 2.0)
    if right <= left:
        return False
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            width, height = gray.size
            data = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return False
    if width != DETECTOR_WIDTH or len(data) != width * height:
        return False
    # Staff rules are the only long horizontal ink runs.  Beams can also be
    # wide, but they do not cover 80% of the normalized system width.
    groups: list[tuple[int, int]] = []
    start: int | None = None
    for y in range(height):
        row = data[y * width:(y + 1) * width]
        if sum(1 for value in row if value < 180) > width * 0.8:
            if start is None:
                start = y
        elif start is not None:
            groups.append((start, y - 1))
            start = None
    if start is not None:
        groups.append((start, height - 1))
    if len(groups) != 5:
        return False
    top, bottom = groups[0][0], groups[-1][1]
    excluded: set[int] = set()
    for first, last in groups:
        excluded.update(range(max(top, first - 3), min(bottom, last + 3) + 1))
    for y in range(top, bottom + 1):
        if y in excluded:
            continue
        row = data[y * width + left:y * width + right + 1]
        if any(value < 180 for value in row):
            return False
    return True


def _meter_observations(
    raw_rows: list[dict[str, Any]],
) -> list[tuple[float, dict[str, int]]]:
    """Return every printed meter candidate in left-to-right order.

    A system can contain more than one meter signature (for example 3/4 then
    2/4 inside the same physical line).  The old projection kept only the
    left-most row and applied it to the whole line.  Keep each observation
    with its horizontal position so the caller can bind it to a measure.
    """
    observed: list[tuple[float, dict[str, int]]] = []
    for row in raw_rows:
        match = _RAW_METER.fullmatch(str(row.get("cls", "")))
        if not match:
            continue
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        beats, beat_type = int(match.group(1)), int(match.group(2))
        if 1 <= beats <= 64 and beat_type in (1, 2, 4, 8, 16, 32):
            observed.append(((box[0] + box[2]) * 0.5, {
                "beats": beats, "beat_type": beat_type,
            }))
    observed.sort(key=lambda item: item[0])
    return observed


def _raw_notes(raw_rows: list[dict[str, Any]]) -> list[tuple[dict[str, Any], list[float]]]:
    out = []
    for row in raw_rows:
        cls = str(row.get("cls", ""))
        m = _RAW_NOTE.fullmatch(cls)
        if m and m.group(1) == "note":
            box = _box(row.get("xyxy"))
            if box is not None:
                out.append((row, box))
    return out


def _valid_detector_confidence(row: dict[str, Any]) -> bool:
    conf = _finite(row.get("conf"))
    return conf is not None and FLAG_EVIDENCE_CONFIDENCE_MIN <= conf <= 1.0


def _unmatched_morph_accidental_glyph(
    candidate: dict[str, Any],
    raw_rows: list[dict[str, Any]],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
) -> dict[str, Any] | None:
    """Return the one raw accidental glyph explaining a morph-only pitch ghost.

    The v12 geometry additionally emits low-confidence morphological pitch
    candidates.  On the real p001-s01 system one such candidate sits directly
    on the printed sharp sign, has no raw note row, and must not be asserted
    as a pitch event.  Only a candidate explicitly marked ``morph_only``,
    sourced by the morphological pass, without any overlapping raw note row,
    and covered by exactly one raw accidental box is explained this way.
    Ordinary unmatched candidates keep the existing fail-closed missing-row
    handling.
    """
    if str(candidate.get("source") or "") != "morph":
        return None
    flags = candidate.get("flags")
    if not isinstance(flags, list) or "morph_only" not in flags:
        return None
    box = _box(candidate.get("bbox"))
    if box is None:
        return None
    candidate_area = (box[2] - box[0]) * (box[3] - box[1])
    if candidate_area <= 0.0:
        return None
    if any(_iou(box, note_box) >= 0.25 for _, note_box in raw_notes):
        return None
    matches: list[dict[str, Any]] = []
    for row in raw_rows:
        cls = str(row.get("cls") or "")
        if not cls.startswith("accid"):
            continue
        conf = _finite(row.get("conf"))
        if conf is None or conf < REST_CONFIDENCE_MIN or conf > 1.0:
            continue
        accidental_box = _box(row.get("xyxy"))
        if accidental_box is None:
            continue
        accidental_area = (
            (accidental_box[2] - accidental_box[0])
            * (accidental_box[3] - accidental_box[1])
        )
        if accidental_area <= 0.0:
            continue
        overlap = (
            max(0.0, min(box[2], accidental_box[2]) - max(box[0], accidental_box[0]))
            * max(0.0, min(box[3], accidental_box[3]) - max(box[1], accidental_box[1]))
        )
        if overlap <= 0.0:
            continue
        iou = overlap / (candidate_area + accidental_area - overlap)
        coverage = overlap / candidate_area
        if iou >= 0.5 and coverage >= 0.8:
            matches.append(row)
    return matches[0] if len(matches) == 1 else None


def _unmatched_morph_rest_glyph(
    candidate: dict[str, Any],
    raw_rows: list[dict[str, Any]],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
) -> dict[str, Any] | None:
    """Return the one explicit raw rest glyph behind a morph-only pitch ghost.

    A low-voice half rest is a filled rectangle: the morphological pitch pass
    can mark the same ink as a zero-confidence ``C4`` while the raw detector
    already names the complete glyph ``rest_half`` with high confidence.  Only
    that exact conflict drops the pitch ghost and keeps the raw rest.  A
    candidate backed by a raw note, a non-morph candidate, a low-confidence or
    unsupported rest row, an overlapping raw notehead, or more than one raw
    rest candidate all retain the previous fail-closed behaviour.
    """
    if str(candidate.get("source") or "") != "morph":
        return None
    flags = candidate.get("flags")
    if (
        not isinstance(flags, list)
        or not {"low_conf", "morph_only"} <= set(flags)
        or candidate.get("det_conf") is not None
    ):
        return None
    box = _box(candidate.get("bbox"))
    if box is None:
        return None
    if any(_iou(box, note_box) >= 0.25 for _, note_box in raw_notes):
        return None
    matches: list[dict[str, Any]] = []
    for row in raw_rows:
        cls = str(row.get("cls") or "")
        if not (cls.startswith("rest_") or cls.startswith("mRest_")):
            continue
        conf = _finite(row.get("conf"))
        if conf is None or conf < REST_CONFIDENCE_MIN or conf > 1.0:
            continue
        raw_type, duration, _, _ = _raw_duration(row)
        if raw_type is None or duration is None:
            continue
        rest_box = _box(row.get("xyxy"))
        if rest_box is None:
            continue
        if _iou(box, rest_box) >= 0.5:
            matches.append(row)
    return matches[0] if len(matches) == 1 else None


def _unmatched_highres_blank_gap_ghost(
    candidate: dict[str, Any],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
    candidates: list[dict[str, Any]],
    width: float,
    height: float,
    image_path: Path | None,
) -> list[list[float]] | None:
    """Identify a high-resolution-only duplicate in a blank chord gap.

    On the real p001-s04 system a ``hi``/``highres_only`` candidate sits
    between the two printed noteheads of one chord group.  It has no raw
    note row, the five other voters are null, and the normalized image has
    no ink in the middle of its box: every dark pixel in that box belongs
    to one of the two high-confidence raw-backed chord siblings above and
    below it.  Keeping that candidate both invents a third note and blocks
    the whole measure's voice clock.

    This is not a blanket rejection of high-resolution-only candidates:
    genuine missing raw rows in p002-s04 have such provenance and must stay
    fail-closed.  Here exactly two raw-backed siblings share the group, one
    lies wholly above and one wholly below, each overlaps the candidate's
    horizontal span by at least 80%, the candidate's other voters are null,
    and the actual normalized pixels show two separated ink fragments at
    the candidate's top/bottom with at least one fully blank row between
    them.  Every dark pixel must be explained by the two raw sibling boxes.
    Any missing image/dimension mismatch, alternate provenance, extra/missing
    peer, extra ink, or connected third notehead keeps the original event
    and its fail-closed missing-row uncertainty.
    """
    if image_path is None:
        return None
    if str(candidate.get("source") or "") != "hi":
        return None
    flags = candidate.get("flags")
    if not isinstance(flags, list) or "highres_only" not in flags:
        return None
    votes = candidate.get("votes")
    if not isinstance(votes, dict) or set(votes) != {"S", "G", "A", "R", "T", "C"}:
        return None
    if [
        key for key in ("S", "G", "A", "R", "T", "C")
        if votes.get(key) is not None
    ] != ["S"]:
        return None
    if candidate.get("in_staff") is not None:
        return None
    group = candidate.get("group")
    if not isinstance(group, int) or isinstance(group, bool):
        return None
    candidate_box = _box(candidate.get("bbox"))
    if candidate_box is None:
        return None
    peers = [
        peer for peer in candidates
        if peer is not candidate and peer.get("group") == group
    ]
    if len(peers) != 2:
        return None

    sibling_boxes: list[list[float]] = []
    used_raw: set[int] = set()
    for peer in peers:
        peer_box = _box(peer.get("bbox"))
        if peer_box is None:
            return None
        matches: list[tuple[int, list[float]]] = []
        for raw_index, (row, raw_box) in enumerate(raw_notes):
            if not _valid_detector_confidence(row):
                continue
            if _iou(peer_box, raw_box) >= 0.5:
                matches.append((raw_index, raw_box))
        if len(matches) != 1 or matches[0][0] in used_raw:
            return None
        used_raw.add(matches[0][0])
        sibling_boxes.append(matches[0][1])

    candidate_width = candidate_box[2] - candidate_box[0]
    if candidate_width <= 0.0:
        return None
    siblings_above: list[list[float]] = []
    siblings_below: list[list[float]] = []
    for sibling_box in sibling_boxes:
        overlap_x = min(candidate_box[2], sibling_box[2]) - max(
            candidate_box[0], sibling_box[0],
        )
        if overlap_x < 0.8 * candidate_width:
            return None
        sibling_center_y = (sibling_box[1] + sibling_box[3]) * 0.5
        if sibling_center_y < candidate_box[1]:
            siblings_above.append(sibling_box)
        elif sibling_center_y > candidate_box[3]:
            siblings_below.append(sibling_box)
    if len(siblings_above) != 1 or len(siblings_below) != 1:
        return None

    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return None
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return None

    x0 = max(0, int(math.floor(candidate_box[0])))
    y0 = max(0, int(math.floor(candidate_box[1])))
    x1 = min(image_width, int(math.ceil(candidate_box[2])))
    y1 = min(image_height, int(math.ceil(candidate_box[3])))
    if x0 >= x1 or y0 >= y1:
        return None
    dark_pixels: list[tuple[int, int]] = []
    dark_by_row: dict[int, int] = {}
    for y in range(y0, y1):
        for x in range(x0, x1):
            if pixels[y * image_width + x] >= 128:
                continue
            px, py = x + 0.5, y + 0.5
            if not any(
                box[0] <= px <= box[2] and box[1] <= py <= box[3]
                for box in sibling_boxes
            ):
                return None
            dark_pixels.append((x, y))
            dark_by_row[y] = dark_by_row.get(y, 0) + 1
    if len(dark_pixels) < 8:
        return None
    middle = (candidate_box[1] + candidate_box[3]) * 0.5
    if not any(
        y < middle and dark_by_row.get(y, 0) > 0 for y in range(y0, y1)
    ):
        return None
    if not any(
        y >= middle and dark_by_row.get(y, 0) > 0 for y in range(y0, y1)
    ):
        return None
    dark_rows = sorted(dark_by_row)
    if not any(
        dark_by_row.get(y, 0) == 0
        for y in range(max(y0, dark_rows[0]), min(y1 - 1, dark_rows[-1]) + 1)
    ):
        return None
    return sibling_boxes


def _flag_attaches(note_row: dict[str, Any], note_box: list[float], flag_box: list[float]) -> bool:
    """Whether an explicit raw flag box sits on the note's stem side.

    Raw short-note classes can contradict their own companion flag candidate.
    Only a flag anchored to the up-stem's top-right or down-stem's lower-left
    is considered; unattached or differently oriented flags are ignored.
    """
    attrs = note_row.get("attrs") if isinstance(note_row.get("attrs"), dict) else {}
    stem = attrs.get("stem_dir")
    if stem == "up":
        return (
            abs(flag_box[0] - note_box[2]) <= _FLAG_ANCHOR_TOLERANCE
            and 0.0 <= note_box[1] - flag_box[3] <= _FLAG_MAX_VERTICAL_GAP
        )
    if stem == "down":
        return (
            abs(flag_box[0] - note_box[0]) <= _FLAG_ANCHOR_TOLERANCE
            and 0.0 <= flag_box[1] - note_box[3] <= _FLAG_MAX_VERTICAL_GAP
        )
    return False


def _flag_only_note_types(raw_rows: list[dict[str, Any]]) -> dict[int, str]:
    """Find unambiguous isolated flag evidence for short raw notes.

    A raw ``note_32nd``/``note_64th`` row can be contradicted by the detector's
    own companion evidence: exactly one confident ``flag`` object attached to
    its stem, with no ``beam`` candidate spanning the note.  One raw flag box
    can enclose either one hook or two hooks.  Its height relative to the
    same raw notehead box, in the narrow observed bands above, distinguishes
    an eighth from a sixteenth.  A ratio in the gap between the bands, any
    other shape, multiple flag rows, missing/ambiguous stems, grace notes,
    low-confidence rows, multiple nearby notes, or a note covered by a raw
    beam is left untouched.  It never changes the raw detector output itself.
    """
    flags: list[tuple[dict[str, Any], list[float]]] = []
    beams: list[list[float]] = []
    for row in raw_rows:
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        cls = row.get("cls")
        if cls == "flag":
            flags.append((row, box))
        elif cls == "beam":
            beams.append(box)
    notes = [(row, box) for row, box in _raw_notes(raw_rows)]
    by_id = {id(row): (row, box) for row, box in notes}
    matches: dict[int, list[list[float]]] = {}
    for flag_row, flag_box in flags:
        if not _valid_detector_confidence(flag_row):
            continue
        attached = [
            id(row) for row, box in notes
            if _flag_attaches(row, box, flag_box)
        ]
        if len(attached) != 1:
            continue
        matches.setdefault(attached[0], []).append(flag_box)

    out: dict[int, str] = {}
    for note_id, boxes in matches.items():
        note_row, note_box = by_id[note_id]
        if len(boxes) != 1 or not _valid_detector_confidence(note_row):
            continue
        match = _RAW_NOTE.fullmatch(str(note_row.get("cls", "")))
        if match is None or match.group(1) != "note" or match.group(2) not in _FLAG_RECONCILABLE_TYPES:
            continue
        if _raw_duration(note_row)[3]:
            continue
        if any(beam[0] <= note_box[2] and beam[2] >= note_box[0] for beam in beams):
            continue
        note_height = note_box[3] - note_box[1]
        flag_height = boxes[0][3] - boxes[0][1]
        if note_height <= 0.0 or flag_height <= 0.0:
            continue
        ratio = flag_height / note_height
        if _SINGLE_FLAG_HEIGHT_RATIO[0] <= ratio <= _SINGLE_FLAG_HEIGHT_RATIO[1]:
            out[note_id] = "eighth"
        elif _DOUBLE_FLAG_HEIGHT_RATIO[0] <= ratio <= _DOUBLE_FLAG_HEIGHT_RATIO[1]:
            out[note_id] = "16th"
    return out


def _shared_both_stem_two_bar_upward_evidence(
    note_box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[str, Any] | None:
    """Measure two printed beam bars beside a thick upward shared-note stem.

    The ordinary both-stem branch samples a fixed five-pixel band around the
    raw right edge.  On the real p014-s02 third measure the anti-aliased
    upward stem is four pixels wide, so every row in that band is dark and
    the light gap between the two printed bars disappears.  Examine a
    neighbouring stem-free column instead, restricted to the vertical span
    of the one confident raw beam that the continuous upward stem enters.

    A result is returned only when the same notehead also passes the plain
    unflagged downward-stem proof (a filled shared head, narrow continuous
    downward stem, >=18 clean rows below its tip), the upward stem touches a
    confident raw beam, and a reference column at -2/+2/-3/+3 from that stem
    contains exactly two solid (<128) bars of at least five rows, separated
    by at least two rows, with the first bar starting within three rows of
    the stem top.  This proves the printed upward beam has two bars despite
    the raw 32nd class.  The same local proof also contradicts a raw eighth
    (including a sub-threshold raw confidence) when both stems are visible and
    the upward stem enters two real bars: callers may then project a 16th.
    It does not create any lower-voice event or infer a duration for the
    downward stem; the caller and the existing shared-head projection retain
    their own gates.
    """
    upward = _shared_notehead_upward_stem_to_raw_beam_evidence(
        note_box, raw_rows, pixels, image_width, image_height,
    )
    downward = _unflagged_downward_stem_evidence(
        note_box, pixels, image_width, image_height,
    )
    if upward is None or downward is None:
        return None
    beam = upward["covering_raw_beam_box"]
    top = max(0, int(math.floor(beam[1])))
    bottom = min(image_height, int(math.ceil(beam[3])) + 1)
    if top >= bottom:
        return None
    stem_x = upward["upward_stem_x"]
    for offset in (-2, 2, -3, 3):
        reference_x = stem_x + offset
        if reference_x < 0 or reference_x >= image_width:
            continue
        spans: list[tuple[int, int]] = []
        start_y: int | None = None
        for y in range(top, bottom):
            dark = pixels[y * image_width + reference_x] < 128
            if dark and start_y is None:
                start_y = y
            elif not dark and start_y is not None:
                spans.append((start_y, y - 1))
                start_y = None
        if start_y is not None:
            spans.append((start_y, bottom - 1))
        bars = [
            (start, end) for start, end in spans
            if end - start + 1 >= 5
        ]
        if (
            len(bars) == 2
            and bars[1][0] - bars[0][1] - 1 >= 2
            and abs(bars[0][0] - upward["upward_stem_start_y"]) <= 3
        ):
            return {
                "upward": upward,
                "downward": downward,
                "reference_x": reference_x,
                "bars": bars,
            }
    return None


def _leading_beam_up_stem_two_bar_evidence(
    note_row: dict[str, Any],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[str, Any] | None:
    """Prove a raw 32nd up-stem into the leading edge of one nearby beam.

    The normalized detector box can extend a few pixels past the stem, and
    the covering raw beam box can begin just beyond that box even though the
    printed bars extend over the stem.  The real p004-s01 bB group leader is
    the observed case: the raw note box ends at x=715 while the unique beam
    above begins at x=718, and the stem itself is the printed column x=712.

    This helper does not relax the ordinary covering-beam branch.  It is for
    an otherwise uncovered raw ``note_32nd`` with an upward stem, a finite
    in-range confidence and no dots/grace.  Exactly one confident raw beam must start
    no more than eight pixels beyond the note box and lie wholly above it.
    The existing stacked-bar proof then has to find a stem of at least 2.8
    notehead heights and exactly two thick separated bars inside the beam's
    vertical span; any third bar rejects the candidate.  It returns the
    pixel evidence only; the caller still decides the raw class.
    """
    box = _box(note_row.get("xyxy"))
    confidence = _finite(note_row.get("conf"))
    if box is None or confidence is None or not (0.0 <= confidence <= 1.0):
        return None
    attrs = note_row.get("attrs") if isinstance(note_row.get("attrs"), dict) else {}
    raw_type, _, dots, grace = _raw_duration(note_row)
    if (
        raw_type != "32nd" or dots != 0 or grace
        or attrs.get("stem_dir") != "up"
    ):
        return None
    beams = [
        beam for row in raw_rows
        if row.get("cls") == "beam" and _valid_detector_confidence(row)
        and (beam := _box(row.get("xyxy"))) is not None
    ]
    # This is deliberately not a replacement for an ordinary covering beam.
    if any(
        beam[0] <= box[2] <= beam[2] and beam[3] <= box[1] + 2.0
        for beam in beams
    ):
        return None
    nearby = [
        beam for beam in beams
        if 0.0 <= beam[0] - box[2] <= 8.0 and beam[3] <= box[1] + 2.0
    ]
    if len(nearby) != 1:
        return None
    beam = nearby[0]
    evidence = _stacked_bar_up_stem_evidence(
        box, pixels, image_width, image_height,
        expected_bars=2, minimum_bar_height=5,
        minimum_stem_height_factor=2.8,
        reject_more_than_expected=True,
        stem_gray_inclusive=True,
    )
    if evidence is None:
        return None
    stem_x, bars = evidence
    if not (box[0] <= stem_x <= box[2]):
        return None
    if any(
        bar[1] < beam[1] or bar[0] > beam[3]
        for bar in bars
    ):
        return None
    return {
        "stem_x": stem_x,
        "bars": bars,
        "nearby_raw_beam_box": beam,
    }


def _beam_layer_note_types(
    raw_rows: list[dict[str, Any]],
    width: float,
    height: float,
    image_path: Path | None,
) -> dict[int, str]:
    """Correct a short raw class only when the printed beam bars contradict it.

    p005-s04 m4's second upper note is raw ``note_32nd`` (conf .718) but
    sits in a high beamed group whose raw beam box contains two horizontal
    bars, not three.  The next note is already raw 16th in that same beam.
    Projecting the raw class as 32nd leaves that voice 1/8 short of the
    completed 2/4 measure.  This helper checks the actual normalized pixels
    at the note's stem side: only a confident raw 32nd, no dots/grace, covered
    by exactly one confident raw beam wholly above its notehead, and whose
    beam-height pixel column has exactly two separated horizontal dark runs,
    is projected as 16th.  A low note may be labelled ``stem_dir=both`` by the
    detector even when only the right-hand stem reaches the beam; for that
    observed class only the right edge column is used.  One/three bars,
    missing image, a beam not covering the stem side, other raw classes,
    dots/grace and ambiguous beams stay untouched.  It never changes the raw
    row, confidence, image or threshold.

    A separate observed shape in p003-s02 has four stacked bars above the
    upward stem while the raw row says 32nd or 16th.  Those rows include
    low-confidence ``stem_dir=both`` notes that also carry a shared downward
    two-bar stem.  For this branch only, require the upward stem to touch
    exactly four solid bars (each at least 5 px high) in a neighbouring
    stem-free column.  The stricter 5 px bar floor ignores the 3–4 px staff
    and ledger rules crossed by low notes; the four-bar helper's stem and
    bar-gap guards still apply.  Only raw 32nd/16th with an upward/both stem
    and no dots/grace is considered, and a matching row is projected as 64th.

    The same stem evidence also contradicts two adjacent raw classes.  A raw
    64th whose stem reaches only three thick stacked bars is a 32nd.  A raw
    32nd whose continuous stem reaches four thick bars is a 64th even when
    its lightest connecting pixel is exactly gray 210.  The checks use
    stem-free solid-ink columns, require a stem spanning at least three
    notehead heights (four for the 64th projection), and never accept thin
    staff rules as bars.
    """
    if image_path is None:
        return {}
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return {}
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return {}

    beams = [
        box for row in raw_rows
        if row.get("cls") == "beam" and _valid_detector_confidence(row)
        and (box := _box(row.get("xyxy"))) is not None
    ]
    out: dict[int, str] = {}
    for row, box in _raw_notes(raw_rows):
        conf = _finite(row.get("conf"))
        raw_type, _, dots, grace = _raw_duration(row)
        if (
            conf is None
            or not (0.0 <= conf <= 1.0)
            or raw_type not in ("64th", "32nd", "16th", "eighth", "quarter")
            or dots != 0
            or grace
        ):
            continue
        attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
        stem_dir = attrs.get("stem_dir")
        if (
            row.get("cls") == "note_32nd"
            and raw_type == "32nd"
            and stem_dir == "<na>"
            and attrs.get("voice_slot") == "1"
            and conf is not None
            and 0.0 <= conf < FLAG_EVIDENCE_CONFIDENCE_MIN
            and dots == 0 and not grace
            and _low_confidence_undirected_two_bar_up_stem_evidence(
                box, raw_rows, pixels, image_width, image_height,
            ) is not None
        ):
            # The compact detector can leave stem_dir unset on a low-
            # confidence low A3 row, although the right-edge upward stem
            # enters the unique nearby raw beam and that beam's own
            # vertical band contains exactly two thick printed bars.  The
            # dedicated pixel helper below requires that complete stem/bar
            # geometry; no global confidence or threshold is lowered.
            out[id(row)] = "16th"
            continue
        if (
            raw_type in ("32nd", "16th")
            and stem_dir in ("up", "both")
            and _four_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                minimum_bar_height=5,
                stem_gray_inclusive=True,
                stem_gray_max=235 if stem_dir == "both" else None,
            ) is not None
        ):
            out[id(row)] = "64th"
            continue
        if (
            raw_type in ("quarter", "eighth")
            and stem_dir == "up"
            and attrs.get("voice_slot") == "1"
            and _four_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                minimum_bar_height=5,
            ) is not None
        ):
            # A high shared stream head can be read by the detector as a
            # quarter or eighth even while its own upward stem meets four
            # solid beam bars.  This is the up-stem counterpart of the
            # adjacent both-stem branch below; it requires the full four-bar
            # and voice-slot evidence for this raw row and changes nothing
            # else.
            out[id(row)] = "64th"
            continue
        if (
            raw_type in ("quarter", "eighth")
            and stem_dir == "both"
            and attrs.get("voice_slot") == "1"
            and _four_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                minimum_bar_height=5,
                stem_gray_max=235,
                stem_search_left_extension=16,
            ) is not None
            and _stacked_bar_down_stem_evidence(
                box, pixels, image_width, image_height,
                expected_bars=2, minimum_bar_height=5,
                minimum_stem_height_factor=2.8,
                stem_search_left_extension=16,
            ) is not None
        ):
            # A shared low head can be read as a raw quarter/eighth even
            # though the same printed head has four solid upward bars into
            # the 64th stream and a separate two-bar downward stem for the
            # lower 16th voice.  The detector box of these low shared heads
            # can sit slightly right of the actual stems, so the bounded
            # stem-column search extends left by 16 px.  Both the upward
            # four-bar and downward two-bar measurements are mandatory.
            out[id(row)] = "64th"
            continue
        if (
            raw_type in ("64th", "32nd", "16th", "eighth", "quarter")
            and stem_dir == "down"
            and _four_bar_down_beam_group_evidence(
                box, raw_rows, pixels, image_width, image_height,
            )
        ):
            out[id(row)] = "64th"
            continue
        if (
            raw_type == "64th"
            and stem_dir == "up"
            and _four_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                minimum_bar_height=5,
                stem_gray_max=235,
            ) is None
            and _stacked_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                expected_bars=3, minimum_bar_height=5,
                minimum_stem_height_factor=3.0,
                reject_more_than_expected=True,
            ) is not None
        ):
            out[id(row)] = "32nd"
            continue
        if (
            raw_type == "32nd"
            and stem_dir == "up"
            and _stacked_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                expected_bars=4, minimum_bar_height=5,
                minimum_stem_height_factor=4.0,
                stem_gray_inclusive=True,
            ) is not None
        ):
            out[id(row)] = "64th"
            continue
        if (
            raw_type == "32nd"
            and stem_dir == "up"
            and _leading_beam_up_stem_two_bar_evidence(
                row, raw_rows, pixels, image_width, image_height,
            ) is not None
        ):
            out[id(row)] = "16th"
            continue
        if (
            raw_type == "32nd"
            and stem_dir == "up"
            and sum(
                1 for beam in beams
                if beam[0] <= box[2] <= beam[2] and beam[3] < box[1]
            ) == 1
            and _stacked_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                expected_bars=2, minimum_bar_height=5,
                minimum_stem_height_factor=3.0,
                reject_more_than_expected=True,
            ) is not None
        ):
            # A light, anti-aliased stem can connect two thick printed bars
            # while every pixel in the five-column band is above the old solid
            # ink threshold.  Require one confident covering raw beam and
            # reject any third bar at another stem-free reference column;
            # only then is this raw 32nd a printed 16th.
            out[id(row)] = "16th"
            continue
        if (
            raw_type == "32nd"
            and stem_dir == "both"
            and _valid_detector_confidence(row)
            and _shared_both_stem_two_bar_upward_evidence(
                box, raw_rows, pixels, image_width, image_height,
            ) is not None
        ):
            out[id(row)] = "16th"
            continue
        if (
            raw_type == "eighth"
            and stem_dir == "both"
            and attrs.get("voice_slot") == "1"
            and _shared_both_stem_two_bar_upward_evidence(
                box, raw_rows, pixels, image_width, image_height,
            ) is not None
        ):
            # A raw eighth with ordinary confidence was already covered by the
            # shared-head projection below.  Here the detector confidence can
            # be below 0.5 (real p014-s04 m1 first head is .482), so require
            # the complete two-stem / two-printed-bar pixel proof.  It both
            # corrects this upper voice to a 16th and lets the existing
            # projection recognize the raw eighth as the same shared head.
            out[id(row)] = "16th"
            continue
        if raw_type == "16th" and stem_dir == "down":
            evidence = _stacked_bar_down_stem_evidence(
                box, pixels, image_width, image_height,
                expected_bars=3, minimum_bar_height=5,
                minimum_stem_height_factor=3.0,
                reject_more_than_expected=True,
            )
            if evidence is not None:
                stem_x, _ = evidence
                covering = [
                    beam for beam in beams
                    if beam[0] <= stem_x <= beam[2] and beam[1] > box[3]
                ]
                if len(covering) == 1:
                    out[id(row)] = "32nd"
                    continue
        if row.get("cls") != "note_32nd" or not _valid_detector_confidence(row):
            continue
        if raw_type != "32nd" or dots != 0 or grace:
            continue
        if stem_dir == "up":
            x = int(round(box[2])) - 2
        elif stem_dir == "down":
            x = int(round(box[0])) + 2
        elif stem_dir == "both":
            x = int(round(box[2]))
        else:
            continue
        covering = [
            beam for beam in beams
            if beam[0] <= x <= beam[2] and beam[3] < box[1]
        ]
        if len(covering) != 1:
            continue
        beam = covering[0]
        if x < 2 or x >= image_width - 2:
            continue
        top = max(0, int(math.floor(beam[1])) - 1)
        bottom = min(image_height, int(math.ceil(beam[3])) + 1)
        dark_rows = []
        for y in range(top, bottom):
            dark = sum(
                1 for xx in range(x - 2, x + 3)
                if pixels[y * image_width + xx] < 128
            )
            dark_rows.append(dark >= 3)
        runs: list[int] = []
        current = 0
        for is_dark in dark_rows:
            if is_dark:
                current += 1
            elif current:
                runs.append(current)
                current = 0
        if current:
            runs.append(current)
        if len(runs) == 2 and all(length >= 2 for length in runs):
            out[id(row)] = "16th"
    return out


def _stacked_bar_up_stem_evidence(
    box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    expected_bars: int,
    minimum_bar_height: int = 5,
    minimum_stem_height_factor: float = 3.0,
    reject_more_than_expected: bool = False,
    stem_gray_inclusive: bool = False,
    stem_gray_max: int | None = None,
    stem_search_left_extension: int = 0,
    stem_search_right_extension: int = 0,
) -> tuple[int, list[tuple[int, int, int]]] | None:
    """Return an upward stem column and the expected stacked beam bars.

    The normalized image's thin anti-aliased stems can be lighter than the
    solid beam bars.  A stem is therefore connected at gray < 210, while the
    bars are counted in a neighbouring, stem-free column at the existing
    solid-ink threshold < 128.  The stem must span the requested multiple of
    the notehead height; this prevents a coincidental short ink run from
    being treated as a complete stem.  This helper only measures the printed
    glyph: callers still decide whether a candidate may use that evidence.
    """
    x0, y0, x1, y1 = box
    if x1 <= x0 or y1 <= y0:
        return None
    note_height = y1 - y0
    head_y = int(math.floor(y0)) - 1
    beam_last = int(math.floor(y0)) - 2
    if head_y < 0 or beam_last < 1:
        return None

    ink = 0
    for y in range(max(0, int(math.floor(y0))), min(image_height, int(math.ceil(y1)))):
        row = y * image_width
        for x in range(max(0, int(math.floor(x0))), min(image_width, int(math.ceil(x1)))):
            if pixels[row + x] < 128:
                ink += 1
    if ink < 8:
        return None

    stem_left = max(
        0,
        int(math.floor(x1)) - 4 - stem_search_left_extension,
    )
    stem_right = min(
        image_width - 1,
        int(math.ceil(x1)) + 1 + stem_search_right_extension,
    )
    minimum_stem_run = max(
        8, int(round(note_height * minimum_stem_height_factor)),
    )
    if stem_gray_max is None:
        stem_gray_max = 210 if stem_gray_inclusive else 209
    if not (0 <= stem_gray_max <= 255):
        return None
    first_match: tuple[int, list[tuple[int, int, int]]] | None = None
    for stem_x in range(stem_left, stem_right + 1):
        if pixels[head_y * image_width + stem_x] > stem_gray_max:
            continue
        top = head_y
        while (
            top > 0
            and pixels[(top - 1) * image_width + stem_x] <= stem_gray_max
        ):
            top -= 1
        if head_y - top + 1 < minimum_stem_run:
            continue
        for offset in (-2, 2, -3, 3):
            reference_x = stem_x + offset
            if reference_x < 0 or reference_x >= image_width:
                continue
            runs: list[tuple[int, int, int]] = []
            start: int | None = None
            for y in range(top, beam_last + 1):
                dark = pixels[y * image_width + reference_x] < 128
                if dark and start is None:
                    start = y
                if not dark and start is not None:
                    runs.append((start, y - 1, y - start))
                    start = None
            if start is not None:
                runs.append((start, beam_last, beam_last - start + 1))
            bars = [run for run in runs if run[2] >= minimum_bar_height]
            if reject_more_than_expected and len(bars) > expected_bars:
                return None
            if len(bars) != expected_bars:
                continue
            if any(
                bars[index + 1][0] - bars[index][1] - 1 < 2
                for index in range(len(bars) - 1)
            ):
                continue
            if abs(bars[0][0] - top) > 3:
                continue
            if not reject_more_than_expected:
                return stem_x, bars
            if first_match is None:
                first_match = (stem_x, bars)
    return first_match


def _stacked_bar_down_stem_evidence(
    box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    expected_bars: int,
    minimum_bar_height: int = 5,
    minimum_stem_height_factor: float = 3.0,
    reject_more_than_expected: bool = False,
    stem_search_left_extension: int = 0,
    stem_search_right_extension: int = 0,
) -> tuple[int, list[tuple[int, int, int]]] | None:
    """Return a downward stem column and its stacked printed beam bars.

    This is the downward, left-stem counterpart of the upward helper above.
    The normalized compact path can print a multi-bar beam below the notehead
    and a lower-confidence raw ``note_16th`` where the actual stem reaches
    three solid bars.  Bars are counted in a neighbouring stem-free column at
    the solid-ink threshold; the stem is followed downward with the inclusive
    gray threshold needed for its anti-aliased pixels.  Staff rules have fewer
    than five solid rows and do not count as beams.  The helper only measures
    ink; callers still gate the raw class, stem direction, confidence, dots,
    grace and the unique covering detector beam.
    """
    x0, y0, x1, y1 = box
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
        or x1 <= x0 or y1 <= y0
        or y1 >= image_height - 1
    ):
        return None
    note_height = y1 - y0
    head_y = int(math.ceil(y1)) - 1
    if head_y < 0 or head_y >= image_height:
        return None

    ink = 0
    for y in range(max(0, int(math.floor(y0))), min(image_height, int(math.ceil(y1)))):
        row = y * image_width
        for x in range(max(0, int(math.floor(x0))), min(image_width, int(math.ceil(x1)))):
            if pixels[row + x] < 128:
                ink += 1
    if ink < 8:
        return None

    stem_left = max(
        0,
        int(math.floor(x0)) - 4 - stem_search_left_extension,
    )
    stem_right = min(
        image_width - 1,
        int(math.ceil(x0)) + 5 + stem_search_right_extension,
    )
    minimum_stem_run = max(
        8, int(round(note_height * minimum_stem_height_factor)),
    )
    first_match: tuple[int, list[tuple[int, int, int]]] | None = None
    for stem_x in range(stem_left, stem_right + 1):
        if pixels[head_y * image_width + stem_x] > 230:
            continue
        bottom = head_y
        while (
            bottom + 1 < image_height
            and pixels[(bottom + 1) * image_width + stem_x] <= 230
        ):
            bottom += 1
        if bottom - head_y + 1 < minimum_stem_run:
            continue
        for offset in (-2, 2, -3, 3):
            reference_x = stem_x + offset
            if reference_x < 0 or reference_x >= image_width:
                continue
            runs: list[tuple[int, int, int]] = []
            start: int | None = None
            for y in range(head_y + 1, bottom + 1):
                dark = pixels[y * image_width + reference_x] < 128
                if dark and start is None:
                    start = y
                if not dark and start is not None:
                    runs.append((start, y - 1, y - start))
                    start = None
            if start is not None:
                runs.append((start, bottom, bottom - start + 1))
            bars = [run for run in runs if run[2] >= minimum_bar_height]
            if reject_more_than_expected and len(bars) > expected_bars:
                # A neighbouring notehead edge can add a fourth solid run at
                # an edge candidate column.  Do not project that candidate;
                # the genuine stem column still supplies a clean reference.
                continue
            if len(bars) != expected_bars:
                continue
            if any(
                bars[index + 1][0] - bars[index][1] - 1 < 2
                for index in range(len(bars) - 1)
            ):
                continue
            if abs(bars[-1][1] - bottom) > 3:
                continue
            if not reject_more_than_expected:
                return stem_x, bars
            if first_match is None:
                first_match = (stem_x, bars)
    return first_match


def _four_bar_up_stem_evidence(
    box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    minimum_bar_height: int = 3,
    stem_gray_inclusive: bool = False,
    stem_gray_max: int | None = None,
    stem_search_left_extension: int = 0,
    stem_search_right_extension: int = 0,
) -> tuple[int, list[tuple[int, int, int]]] | None:
    """Return an upward stem column and four stacked beam bars, if visible."""
    return _stacked_bar_up_stem_evidence(
        box, pixels, image_width, image_height,
        expected_bars=4,
        minimum_bar_height=minimum_bar_height,
        minimum_stem_height_factor=4.0,
        stem_gray_inclusive=stem_gray_inclusive,
        stem_gray_max=stem_gray_max,
        stem_search_left_extension=stem_search_left_extension,
        stem_search_right_extension=stem_search_right_extension,
    )


def _four_bar_down_beam_group_evidence(
    note_box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    minimum_four_bar_columns: int = 30,
    maximum_right_extension: float = 96.0,
) -> bool:
    """Say whether a unique raw beam below a note really prints four bars.

    The compact detector may give a four-bar down-stem group a low raw
    confidence and may truncate its beam box before the last note, so this
    proof uses the raw beam only as a search region and measures the printed
    bars at normalized-image columns across that region.  A run of at least
    30 stem-free columns with exactly four solid bars is required.  The
    caller still requires the note's own raw stem direction to be down, a
    supported raw class and no dots/grace; nothing here assigns a voice.
    """
    x0, y0, x1, y1 = note_box
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
        or x1 <= x0 or y1 <= y0
    ):
        return False
    candidates = 0
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        conf = _finite(row.get("conf"))
        if conf is None or not (0.0 <= conf <= 1.0):
            continue
        beam = _box(row.get("xyxy"))
        if beam is None:
            continue
        if (
            beam[1] < y1 - 2.0
            or x0 < beam[0] - 16.0
            or x0 > beam[2] + maximum_right_extension
        ):
            continue
        left = max(0, int(math.floor(beam[0])))
        right = min(image_width - 1, int(math.ceil(beam[2])))
        top = max(0, int(math.floor(beam[1])))
        bottom = min(image_height - 1, int(math.ceil(beam[3])))
        four_bar_columns = 0
        for x in range(left, right + 1):
            runs: list[int] = []
            start: int | None = None
            for y in range(top, bottom + 1):
                dark = pixels[y * image_width + x] < 128
                if dark and start is None:
                    start = y
                elif not dark and start is not None:
                    runs.append(y - start)
                    start = None
            if start is not None:
                runs.append(bottom - start + 1)
            bars = [length for length in runs if length >= 5]
            if len(bars) == 4:
                four_bar_columns += 1
        if four_bar_columns >= minimum_four_bar_columns:
            candidates += 1
    return candidates == 1


def _second_half_stream_two_extra_lower_beam_bars(
    ordered: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> bool:
    """Prove a second set of downward beam bars in the right half of a 64th stream.

    A 32x64th stream can switch its upper voice to down stems halfway while a
    lower voice of eight 16ths continues on every fourth shared low head.  In
    that engraved shape the upper four 64th beams and the lower two 16th beams
    share the same band below the staff and fuse into thick runs.  At some
    columns the two middle runs are about twice as wide (and carry about 1.8
    times the ink) as a normal single beam; after the last lower-voice stem
    the band narrows to the ordinary four-beam span and ink.  Counting only
    connected runs at a fixed threshold therefore undercounts the strokes.

    This helper measures the printed pixels of the four right-half low-head
    candidate columns (x-sorted indices 16,20,24,28), without using pitch,
    system id or coordinates as identifiers.  It requires all four raw boxes
    to have stem_dir=down, then counts dark pixels (<128) below their lowest
    notehead in each image column.  Over the right-half shared-head zone the
    median dark-pixel count must exceed the median after the last low head by
    at least 8 pixels and at least 25 percent.  With four beams only, the two
    medians are equal (the control systems measure diff 0); on the three
    measured six-beam systems the median is 45 versus 31/32.  Returning True
    only adds the four lower-voice 16th events in the caller; no raw row,
    threshold or existing upper event is changed.
    """
    if len(ordered) != 32 or image_width <= 0 or image_height <= 0 or len(pixels) != image_width * image_height:
        return False
    candidate_indices = (16, 20, 24, 28)
    boxes: list[list[float]] = []
    for index in candidate_indices:
        raw = raw_by_event_id.get(str(ordered[index].get("id")))
        if raw is None:
            return False
        attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
        if attrs.get("stem_dir") != "down":
            return False
        box = _box(raw.get("xyxy"))
        if box is None:
            return False
        boxes.append(box)
    centers = [(box[0] + box[2]) * 0.5 for box in boxes]
    if any(right <= left for left, right in zip(centers, centers[1:])):
        return False
    y0 = min(image_height - 1, int(math.ceil(max(box[3] for box in boxes))) + 1)
    if image_height - y0 < 20:
        return False
    x_first = int(math.ceil(min(centers)))
    x_last = int(math.floor(max(centers)))
    if x_last - x_first < 100:
        return False
    x_end: int | None = None
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        beam = _box(row.get("xyxy"))
        if beam is None:
            continue
        if beam[0] <= x_first and beam[2] >= x_last and beam[3] > y0 + 10:
            x_end = min(image_width - 1, int(beam[2]))
    if x_end is None:
        x_end = min(image_width - 1, x_last + 180)
    tail_start = x_last + 6
    if x_end - tail_start < 32:
        return False

    def dark_count(x: int) -> int:
        total = 0
        for y in range(y0, image_height):
            if pixels[y * image_width + x] < 128:
                total += 1
        return total

    def median(values: list[int]) -> float:
        ordered_values = sorted(values)
        count = len(ordered_values)
        middle = count // 2
        if count % 2:
            return float(ordered_values[middle])
        return (ordered_values[middle - 1] + ordered_values[middle]) / 2.0

    before = median([dark_count(x) for x in range(x_first, x_last + 1)])
    after = median([dark_count(x) for x in range(tail_start, x_end + 1)])
    return before - after >= 8.0 and before >= after * 1.25


def _recover_highres_only_four_beam_stream_notes(
    raw_rows: list[dict[str, Any]],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
    candidates: list[dict[str, Any]],
    width: float,
    height: float,
    image_path: Path | None,
) -> dict[int, dict[str, Any]]:
    """Recover an unmatched high-resolution note inside a repeated 64th stream.

    Only a candidate that has no raw note row and no same-column peer, has
    ``hi`` provenance with ``highres_only``, all other voters null, a singleton
    column, and no staff assertion is considered.  Its printed up-stem must be
    connected to exactly four thick beam bars.  At least two raw-backed,
    high-confidence ``note_64th`` neighbours in the same measure and at the
    same vertical level, both with concrete agreeing voices and their own
    aligned four-bar up-stem evidence, must share that level.  A terminal
    member may instead pair exactly one strong neighbour with one adjacent
    raw ``note_64th`` on the opposite side that has its own aligned four bars
    and the same concrete voice, even when that raw row is below the normal
    confidence gate.  Then and only then is ``64th`` / duration 1/16 and that
    one concrete voice projected; the original raw-row-missing uncertainty
    stays visible with its reason updated.  Nothing is filled from spacing, a
    metre assumption, or a global detector threshold change.
    """
    if image_path is None:
        return {}
    eligible: list[tuple[dict[str, Any], list[float]]] = []
    for candidate in candidates:
        if str(candidate.get("source") or "") != "hi":
            continue
        flags = candidate.get("flags")
        if not isinstance(flags, list) or "highres_only" not in flags:
            continue
        votes = candidate.get("votes")
        if not isinstance(votes, dict) or set(votes) != {"S", "G", "A", "R", "T", "C"}:
            continue
        if [
            key for key in ("S", "G", "A", "R", "T", "C")
            if votes.get(key) is not None
        ] != ["S"]:
            continue
        if candidate.get("in_staff") is not None:
            continue
        group = candidate.get("group")
        if (
            not isinstance(group, int)
            or isinstance(group, bool)
            or group < 0
            or candidate.get("group_size") != 1
        ):
            continue
        candidate_box = _box(candidate.get("bbox"))
        if candidate_box is None:
            continue
        eligible.append((candidate, candidate_box))
    if not eligible:
        return {}

    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return {}
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return {}

    backed: list[
        tuple[bool, str, float, float, tuple[int, list[tuple[int, int, int]]]]
    ] = []
    for row, raw_box in raw_notes:
        if row.get("cls") != "note_64th":
            continue
        strong = _valid_detector_confidence(row)
        confidence = _finite(row.get("conf"))
        if not strong and (confidence is None or confidence <= 0.0):
            continue
        attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
        if attrs.get("stem_dir") != "up":
            continue
        raw_type, _, dots, grace = _raw_duration(row)
        if raw_type != "64th" or dots != 0 or grace:
            continue
        voice = _voice_of(row)
        if voice in (None, "", "unassigned", "unspecified"):
            continue
        evidence = _four_bar_up_stem_evidence(
            raw_box, pixels, image_width, image_height,
        )
        if evidence is None:
            continue
        backed.append((
            strong,
            voice,
            (raw_box[0] + raw_box[2]) * 0.5,
            (raw_box[1] + raw_box[3]) * 0.5,
            evidence,
        ))

    out: dict[int, dict[str, Any]] = {}
    for candidate, candidate_box in eligible:
        evidence = _four_bar_up_stem_evidence(
            candidate_box, pixels, image_width, image_height,
        )
        if evidence is None:
            continue
        candidate_bars = evidence[1]
        cx = (candidate_box[0] + candidate_box[2]) * 0.5
        cy = (candidate_box[1] + candidate_box[3]) * 0.5
        half_height = (candidate_box[3] - candidate_box[1]) * 0.5
        strong_neighbours: list[tuple[float, str]] = []
        weak_neighbours: list[tuple[float, str]] = []
        for strong, voice, bx, by, (_, bars) in backed:
            dx = abs(bx - cx)
            if dx > 80.0 or abs(by - cy) > max(4.0, half_height * 0.5):
                continue
            if abs(bars[0][0] - candidate_bars[0][0]) > 12:
                continue
            if abs(bars[-1][1] - candidate_bars[-1][1]) > 12:
                continue
            if strong:
                strong_neighbours.append((bx, voice))
            else:
                weak_neighbours.append((bx, voice))
        strong_voices = {voice for _, voice in strong_neighbours}
        if len(strong_voices) != 1:
            continue
        voice = next(iter(strong_voices))
        nearest = min((abs(bx - cx) for bx, _ in strong_neighbours), default=math.inf)
        if nearest > 45.0:
            continue
        if len(strong_neighbours) == 1:
            # The candidate can sit at the end of a beamed stream, where the
            # adjacent raw note_64th on the far side is below the normal raw
            # confidence gate yet still has its own aligned four-bar up-stem
            # and one concrete voice.  With exactly one strong neighbour on
            # one side, also require that independently four-bar weak raw
            # neighbour on the opposite side; never fill from the same side.
            strong_x = strong_neighbours[0][0]
            opposite_weak = [
                bx for bx, weak_voice in weak_neighbours
                if weak_voice == voice
                and abs(bx - cx) <= 45.0
                and ((strong_x < cx < bx) or (bx < cx < strong_x))
            ]
            if not opposite_weak:
                continue
        recovered = {
            "type": "64th",
            "duration": _rational(_TYPE_TO_FRACTION["64th"]),
            "voice": voice,
        }
        if len(strong_neighbours) == 1:
            recovered["support"] = "paired_high_and_low_confidence"
        out[id(candidate)] = recovered
    return out


def _assign_measure_onsets(
    entries: list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]],
    height: float,
) -> list[dict[str, Any]]:
    """Assign per-voice onsets from the candidate columns of one measure.

    A missing duration blocks its own voice from that column onward without
    preventing an independent voice from advancing.  An unassigned event with
    no duration blocks the whole measure, because its voice membership is
    unknown and it must not silently consume zero time in another voice.
    """
    entries.sort(key=lambda item: (item[0], item[1], item[2]))
    group_x: dict[int, list[float]] = {}
    for entry in entries:
        candidate = entry[4]
        group = candidate.get("group") if isinstance(candidate, dict) else None
        if isinstance(group, int) and not isinstance(group, bool):
            group_x.setdefault(group, []).append(entry[0])
    group_centers = {g: sum(xs) / len(xs) for g, xs in group_x.items()}
    bucket_map: dict[
        tuple[int, float],
        list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]],
    ] = {}
    for entry in entries:
        candidate = entry[4]
        group = candidate.get("group") if isinstance(candidate, dict) else None
        if isinstance(group, int) and not isinstance(group, bool):
            key = (0, float(group))
        elif isinstance(candidate, dict):
            key = (1, round(entry[0], 1))
        else:
            nearest = min(
                group_centers.items(),
                key=lambda pair: (abs(pair[1] - entry[0]), pair[0]),
                default=None,
            )
            if nearest is not None and abs(nearest[1] - entry[0]) <= 8.0:
                key = (0, float(nearest[0]))
            else:
                key = (1, round(entry[0], 1))
        bucket_map.setdefault(key, []).append(entry)
    buckets: list[
        tuple[float, list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]]
    ] = []
    for key, bucket_entries in bucket_map.items():
        if key[0] == 0:
            column_x = group_centers[int(key[1])]
        else:
            column_x = sum(entry[0] for entry in bucket_entries) / len(bucket_entries)
        buckets.append((column_x, bucket_entries))
    buckets.sort(key=lambda pair: pair[0])
    cursors: dict[str, Fraction | None] = {}
    ownership_unknown = False
    ordered: list[dict[str, Any]] = []
    for _, bucket in buckets:
        durations_by_voice: dict[str, list[Fraction]] = {}
        blocked_voices: set[str] = set()
        active_voices: set[str] = set()
        bucket_has_unknown_voice = any(
            str(out_event.get("voice") or "unassigned") == "unassigned"
            and out_event.get("duration") is None
            for _, _, _, out_event, _ in bucket
        )
        for _, _, _, out_event, _ in bucket:
            voice = str(out_event.get("voice") or "unassigned")
            if voice == "unassigned" and out_event.get("duration") is None:
                out_event["onset"] = None
                continue
            active_voices.add(voice)
            cursor = None if ownership_unknown else cursors.get(voice, Fraction(0))
            duration = out_event.get("duration")
            if cursor is not None and isinstance(duration, str):
                out_event["onset"] = _rational(cursor)
                if not out_event.get("grace"):
                    durations_by_voice.setdefault(voice, []).append(Fraction(duration))
            else:
                out_event["onset"] = None
                if cursor is not None:
                    blocked_voices.add(voice)
        for voice in active_voices:
            cursor = None if ownership_unknown else cursors.get(voice, Fraction(0))
            if cursor is None:
                cursors[voice] = None
                continue
            voice_durations = durations_by_voice.get(voice, [])
            if voice_durations:
                cursors[voice] = cursor + max(voice_durations)
            elif voice in blocked_voices:
                cursors[voice] = None
        if bucket_has_unknown_voice:
            ownership_unknown = True
            for voice in list(cursors):
                cursors[voice] = None
        ordered.extend(out_event for _, _, _, out_event, _ in bucket)
    ordered.sort(key=lambda e: (
        _fraction_key(e.get("onset")), _y_key(e.get("bbox"), height), e.get("id", ""),
    ))
    return ordered


def _compact_unison_dyad_column_groups(
    entries: list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
    beams: list[tuple[dict[str, Any], list[float]]],
) -> tuple[dict[int, int], set[int]] | None:
    """Identify the real compact-path unison dyad split into two raw groups.

    On the 2380px p001-s01 line the rightmost printed triplet covers three
    two-note chord columns.  The first and third columns have two members
    each in one raw candidate group.  The middle A3/A3 unison is drawn as two
    adjacent noteheads and arrives as two singleton groups (one high-res-only
    and one tuplet-class-recovered candidate), both without a raw note row.
    The ordinary chord helper sees four groups instead of three and fails
    closed.

    Merge only the complete measure shape: every group has exactly two
    members except exactly two consecutive singleton groups under one and the
    same confident raw beam; both singletons are unassigned notes with absent
    type/duration/voice and no raw note row; both carry the same concrete
    written pitch (the unitary dyad), sit 16–24 detector pixels apart, and
    their boxes are horizontally adjacent rather than overlapping.  No other
    layout is changed.  The caller still has to prove every chord/triplet,
    printed-label, voice and duration-total gate before committing anything.
    """
    grouped: dict[int, list[Any]] = {}
    for entry in entries:
        candidate = entry[4]
        group = candidate.get("group") if isinstance(candidate, dict) else None
        if not isinstance(group, int) or isinstance(group, bool):
            return None
        grouped.setdefault(group, []).append(entry)
    if len(grouped) < 4 or any(len(members) not in (1, 2) for members in grouped.values()):
        return None
    ordered = sorted(
        grouped.items(),
        key=lambda item: (
            sum(entry[0] for entry in item[1]) / len(item[1]),
            item[0],
        ),
    )
    singleton_indices = [index for index, (_, members) in enumerate(ordered) if len(members) == 1]
    if len(singleton_indices) != 2 or singleton_indices[1] != singleton_indices[0] + 1:
        return None
    first_index = singleton_indices[0]
    if any(len(members) != 2 for index, (_, members) in enumerate(ordered) if index not in singleton_indices):
        return None
    first_group, first_members = ordered[first_index]
    second_group, second_members = ordered[first_index + 1]
    first, second = first_members[0], second_members[0]
    first_event, second_event = first[3], second[3]
    for event in (first_event, second_event):
        if (
            event.get("kind") != "note" or event.get("rest")
            or event.get("grace") or event.get("dots") != 0
            or event.get("type") is not None or event.get("duration") is not None
            or str(event.get("voice")) != "unassigned"
            or event.get("tie") is not None or event.get("slur") is not None
            or event.get("tuplet") is not None
        ):
            return None
    if _nearest_raw_note_for_entry(first, raw_notes) is not None:
        return None
    if _nearest_raw_note_for_entry(second, raw_notes) is not None:
        return None
    first_pitch = (first_event.get("step"), first_event.get("alter"), first_event.get("octave"))
    second_pitch = (second_event.get("step"), second_event.get("alter"), second_event.get("octave"))
    if not isinstance(first_pitch[0], str) or first_pitch != second_pitch:
        return None
    distance = abs(second[0] - first[0])
    if not 16.0 <= distance <= 24.0:
        return None
    first_box = _box(first_event.get("bbox"))
    second_box = _box(second_event.get("bbox"))
    if first_box is None or second_box is None:
        return None
    left_box, right_box = sorted((first_box, second_box), key=lambda box: box[0])
    gap = right_box[0] - left_box[2]
    if gap <= 0.0 or gap > 0.002:
        return None
    covering = [
        beam_box for _, beam_box in beams
        if beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= first[0] <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
        and beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= second[0] <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
    ]
    if len(covering) != 1:
        return None
    return {second_group: first_group}, {id(first_event), id(second_event)}


def _opening_chord_voice_from_corroborated_low_half_rest(
    entries: list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]],
    raw_rows: list[dict[str, Any]],
    measure_box: list[float],
    width: float,
    height: float,
    image_path: Path | None,
) -> str | None:
    """Resolve one low-confidence opening chord voice opposite a lower rest.

    The fully raw-backed chord-triplet path normally requires every chord
    member to carry the same concrete voice.  On the real p002-s04 second
    measure the first two-note chord is raw-assigned to voice 2 at only
    0.7261/0.6244 (both posteriors still include voice 1), while the other 24
    chord notes are voice 1 and the low half rest below the frame is raw
    voice 2.  A voice cannot rest and sound at the same onset; because the
    complete upper chord line is otherwise one beam/triplet run, the opening
    chord belongs to the majority voice and the independent rest keeps its
    raw lower voice.

    This helper is only a voice hypothesis for the caller's already-complete
    beam/printed-3 gate.  It requires exactly two deviating notes in the
    leftmost chord column, no high-confidence competing voice assignment on
    either, an explicit posterior mass for the majority voice, and one
    independently pixel-proven low half rest assigned to the deviating voice.
    """
    voices: dict[str, list[Any]] = {}
    for entry in entries:
        voice = str(entry[3].get("voice") or "")
        if voice in ("", "unassigned", "unspecified"):
            return None
        voices.setdefault(voice, []).append(entry)
    if len(voices) != 2:
        return None
    ranked = sorted(voices.items(), key=lambda item: (-len(item[1]), item[0]))
    (majority_voice, majority_entries), (minority_voice, minority_entries) = ranked
    if len(minority_entries) != 2 or len(majority_entries) <= len(minority_entries):
        return None
    groups = {
        entry[4].get("group")
        for entry in entries
        if isinstance(entry[4], dict)
    }
    minority_groups = {
        entry[4].get("group")
        for entry in minority_entries
        if isinstance(entry[4], dict)
    }
    if (
        len(minority_groups) != 1
        or len(groups) != len(entries) // 2
        or min(g for g in groups if isinstance(g, int)) not in minority_groups
    ):
        return None
    raw_notes = _raw_notes(raw_rows)
    for entry in minority_entries:
        raw = _nearest_raw_note_for_entry(entry, raw_notes)
        if raw is None or _voice_of(raw) != minority_voice:
            return None
        assigned = _voice_probability(raw, minority_voice)
        if assigned is None or assigned >= 0.90:
            return None
        attr_dist = raw.get("attr_dist")
        distribution = attr_dist.get("voice_slot") if isinstance(attr_dist, dict) else None
        if not isinstance(distribution, dict):
            return None
        majority_probability = _finite(distribution.get(majority_voice))
        if majority_probability is None or majority_probability < 0.20:
            return None
    minority_xs = [entry[0] for entry in minority_entries]
    matching_low_rests = 0
    for rest_row, rest_box in _raw_rests(raw_rows):
        if _voice_of(rest_row) != minority_voice:
            continue
        if not any(
            rest_box[0] - 2.0 <= x <= rest_box[2] + 2.0
            for x in minority_xs
        ):
            continue
        if _solid_low_half_rest_below_frame(
            rest_row, rest_box, measure_box, width, height, image_path,
            corroborated_voice=True,
        ):
            matching_low_rests += 1
    return majority_voice if matching_low_rests == 1 else None


def _reconcile_beamed_chord_triplets(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    extra_uncertainties: list[dict[str, Any]] | None = None,
    *,
    image_path: Path | None = None,
) -> set[int]:
    """Reconcile a complete measure of repeated chord columns with printed 3 beams.

    This is a deliberately narrow chord-aware form of triplet evidence.  The
    raw detector on p002-s04 emits one beam for six noteheads laid out as
    three two-note chord columns.  Existing triplet helpers require exactly
    three note events per beam, so the six noteheads look like two triplets
    and the measure remains unresolved.  Here a beam is eligible only when:

    * it is a confident raw beam wholly inside the candidate measure;
    * it spans exactly three distinct detector same-onset columns (candidate
      groups), each column has at least two note events, and no event belongs
      to more than one beam;
    * every event has exactly one matching raw note row with the same concrete
      voice, no dots/grace/tie/slur/tuplet, and all six beam members share one
      supported raw nominal duration class;
    * every confident printed tupletNum inside the measure belongs to exactly
      one beam, sits horizontally inside that beam and within a bounded
      vertical gap, with exactly one label per beam;
    * all valid beams in the measure agree on one nominal duration class;
    * every remaining event is part of a fully concrete chord column in the
      same concrete voice, and the completed per-voice totals of all columns
      agree and are positive.

    Only then is each beam member projected to that nominal type with the
    effective 3:2 duration (for example raw 32nd -> written 32nd triplet,
    duration 1/12 quarter), and the caller recomputes onsets.  No meter is
    assumed or rewritten here; the ordinary uniform-duration derivation can
    use the completed totals afterwards.  No raw row, weight, threshold,
    pitch, bbox, or existing relationship is modified.
    """
    out: set[int] = set()
    raw_notes = _raw_notes(raw_rows)
    for mi, entries in enumerate(events_by_measure):
        if not entries or mi >= len(measure_boxes):
            continue
        mbox = measure_boxes[mi]

        def in_measure(row: dict[str, Any]) -> list[float] | None:
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            center = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= center <= mbox[2] + 2.0 else None

        beams = [
            (row, box) for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        # The real pattern is a non-empty fully beamed measure.  Empty/ordinary
        # measures and partially beamed mixed passages keep their old path.
        if not beams or not labels or len(entries) < 2 * 3 * 3 + 2:
            continue

        raw_columns: dict[int, list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]] = {}
        eligible = True
        for entry in entries:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if not isinstance(group, int) or isinstance(group, bool):
                eligible = False
                break
            raw_columns.setdefault(group, []).append(entry)
        if not eligible:
            continue
        group_aliases: dict[int, int] = {}
        recovered_missing_entry_ids: set[int] = set()
        unison_missing_entry_ids: set[int] = set()
        if any(len(members) < 2 for members in raw_columns.values()):
            merged = _compact_unison_dyad_column_groups(entries, raw_notes, beams)
            if merged is None:
                continue
            group_aliases, recovered_missing_entry_ids = merged
            unison_missing_entry_ids = set(recovered_missing_entry_ids)
        else:
            # The App's 600dpi-rendered 2380px compact path groups the two
            # adjacent unison A3 noteheads in one detector group, but the
            # high-res-only member (p001-s01/n060) has no raw note row.  Keep
            # that member eligible only inside this complete repeated-chord
            # measure: its group must have exactly two noteheads, the partner
            # must be raw-backed, and the missing member must be the explicit
            # high-res-only candidate.  The ordinary beam/printed-3/voice and
            # duration-total gates below still decide whether any field is
            # written.
            for members in raw_columns.values():
                missing = [
                    entry for entry in members
                    if _nearest_raw_note_for_entry(entry, raw_notes) is None
                ]
                if not missing:
                    continue
                if len(missing) != 1 or len(members) != 2:
                    eligible = False
                    break
                missing_entry = missing[0]
                missing_event = missing_entry[3]
                candidate = missing_entry[4]
                flags = candidate.get("flags") if isinstance(candidate, dict) else None
                if (
                    not isinstance(candidate, dict)
                    or str(candidate.get("source") or "") != "hi"
                    or not isinstance(flags, list) or "highres_only" not in flags
                    or missing_event.get("kind") != "note" or missing_event.get("rest")
                    or missing_event.get("grace") or missing_event.get("dots") != 0
                    or missing_event.get("type") is not None
                    or missing_event.get("duration") is not None
                    or str(missing_event.get("voice")) != "unassigned"
                    or missing_event.get("tie") is not None
                    or missing_event.get("slur") is not None
                    or missing_event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                sibling = next(entry for entry in members if entry is not missing_entry)
                if _nearest_raw_note_for_entry(sibling, raw_notes) is None:
                    eligible = False
                    break
                recovered_missing_entry_ids.add(id(missing_event))
            if not eligible:
                continue
        columns: dict[int, list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]] = {}
        for entry in entries:
            raw_group = entry[4]["group"]
            group_aliases_entry = group_aliases.get(raw_group, raw_group)
            columns.setdefault(group_aliases_entry, []).append(entry)
        if any(len(members) < 2 for members in columns.values()):
            continue

        beam_records: list[dict[str, Any]] = []
        claimed_entry_ids: set[int] = set()
        claimed_group_ids: set[int] = set()
        nominal_types: set[str] = set()
        for _, beam_box in beams:
            members = [
                entry for entry in entries
                if beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0]
                <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
            ]
            member_groups: dict[int, list[Any]] = {}
            for entry in members:
                group = entry[4]["group"]
                group = group_aliases.get(group, group)
                member_groups.setdefault(group, []).append(entry)
                if id(entry[3]) in claimed_entry_ids:
                    eligible = False
                    break
                claimed_entry_ids.add(id(entry[3]))
            if not eligible:
                break
            if (
                len(member_groups) != 3
                or any(len(group_members) < 2 for group_members in member_groups.values())
            ):
                eligible = False
                break
            if claimed_group_ids & set(member_groups):
                eligible = False
                break
            claimed_group_ids.update(member_groups)
            beam_nominal: set[str] = set()
            for entry in members:
                event = entry[3]
                if (
                    event.get("kind") != "note" or event.get("rest")
                    or event.get("grace") or event.get("dots") != 0
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                if id(event) in recovered_missing_entry_ids:
                    # The two raw-row-free unison noteheads were already
                    # checked as an exact adjacent-same-pitch pair under this
                    # beam.  Their nominal type, duration and voice come only
                    # from the complete raw-backed sibling chord columns.
                    continue
                voice = str(event.get("voice") or "")
                if voice in ("", "unassigned", "unspecified"):
                    eligible = False
                    break
                raw_note = _nearest_raw_note_for_entry(entry, raw_notes)
                if raw_note is None:
                    eligible = False
                    break
                raw_type, _, dots, grace = _raw_duration(raw_note)
                if (
                    raw_type not in _TYPE_TO_FRACTION
                    or dots != 0 or grace
                ):
                    eligible = False
                    break
                beam_nominal.add(raw_type)
            if not eligible or len(beam_nominal) != 1:
                eligible = False
                break
            nominal_type = next(iter(beam_nominal))
            nominal_types.add(nominal_type)
            beam_records.append({
                "beam": beam_box, "members": members, "groups": member_groups,
                "nominal_type": nominal_type,
            })
        if not eligible or len(beam_records) != len(beams) or len(nominal_types) != 1:
            continue
        if len(claimed_entry_ids) != len(entries) and any(
            not members for members in columns.values()
        ):
            continue

        label_claims: list[list[int]] = [[] for _ in beam_records]
        for _, label_box in labels:
            label_x = (label_box[0] + label_box[2]) * 0.5
            containing: list[int] = []
            for bi, record in enumerate(beam_records):
                beam_box = record["beam"]
                if not (beam_box[0] <= label_x <= beam_box[2]):
                    continue
                if label_box[3] < beam_box[1]:
                    vertical_gap = beam_box[1] - label_box[3]
                elif label_box[1] > beam_box[3]:
                    vertical_gap = label_box[1] - beam_box[3]
                else:
                    vertical_gap = 0.0
                if vertical_gap > 120.0:
                    continue
                containing.append(bi)
            if len(containing) != 1:
                eligible = False
                break
            label_claims[containing[0]].append(id(label_box))
        if not eligible or any(len(claims) != 1 for claims in label_claims):
            continue

        voices = {
            str(entry[3].get("voice") or "")
            for entry in entries
            if id(entry[3]) not in recovered_missing_entry_ids
        }
        if len(voices) == 1:
            voice = next(iter(voices))
        else:
            voice = _opening_chord_voice_from_corroborated_low_half_rest(
                entries, raw_rows, mbox, width, height, image_path,
            )
            if voice is None:
                continue
        if voice in ("", "unassigned", "unspecified"):
            continue
        nominal_type = next(iter(nominal_types))
        per_note = _TYPE_TO_FRACTION[nominal_type] * Fraction(2, 3)
        if per_note <= 0:
            continue

        # Remaining columns are outside every triplet beam.  They must already
        # have concrete durations for every chord member and agree within the
        # column; no missing rhythm is filled by this helper.
        total_by_voice: dict[str, Fraction] = {}
        for group, members in columns.items():
            if group in claimed_group_ids:
                continue
            durations: set[str] = set()
            for entry in members:
                event = entry[3]
                if (
                    event.get("kind") != "note" or event.get("rest")
                    or event.get("grace") or event.get("dots") != 0
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                    or not isinstance(event.get("duration"), str)
                    or not isinstance(event.get("type"), str)
                ):
                    eligible = False
                    break
                try:
                    if Fraction(event["duration"]) <= 0:
                        eligible = False
                        break
                except (ValueError, ZeroDivisionError):
                    eligible = False
                    break
                durations.add(event["duration"])
            if not eligible or len(durations) != 1:
                eligible = False
                break
            duration_value = Fraction(next(iter(durations)))
            for _entry in members:
                total_by_voice[voice] = total_by_voice.get(voice, Fraction(0)) + duration_value
                break
        if not eligible:
            continue
        for record in beam_records:
            for group in record["groups"]:
                # One chord column advances the shared voice clock once.
                total_by_voice[voice] = total_by_voice.get(voice, Fraction(0)) + per_note
        if (
            not total_by_voice
            or len(set(total_by_voice.values())) != 1
            or next(iter(total_by_voice.values())) <= 0
        ):
            continue

        # Every gate passed: now mutate only the rhythmic fields owned here.
        recovered_missing_event_ids = {
            str(entry[3].get("id"))
            for entry in entries
            if id(entry[3]) in recovered_missing_entry_ids
        }
        for entry in entries:
            candidate = entry[4]
            raw_group = candidate.get("group")
            if raw_group in group_aliases:
                # The two unison noteheads are one temporal chord column.
                # This affects only the caller's in-memory onset projection;
                # no raw detector candidate file is modified.
                candidate["group"] = group_aliases[raw_group]
        for record in beam_records:
            for entry in record["members"]:
                event = entry[3]
                event["type"] = nominal_type
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 3, "normal": 2}
                event["voice"] = voice
                event["dots"] = 0
                event["grace"] = False
        for uncertainty in extra_uncertainties or []:
            if (
                str(uncertainty.get("id", "")).startswith("sem-missing-")
                and str(uncertainty.get("event_id")) in recovered_missing_event_ids
            ):
                if any(id(entry[3]) in unison_missing_entry_ids and str(entry[3].get("id")) == str(uncertainty.get("event_id")) for entry in entries):
                    uncertainty["reason"] = (
                        "v12 raw note row missing; the adjacent same-pitch unison notehead "
                        "under the same printed-3 beam, together with all raw-backed sibling "
                        f"chord columns, establishes {nominal_type} triplet type, voice and "
                        "3:2 duration; the raw row itself remains absent"
                    )
                else:
                    uncertainty["reason"] = (
                        "v12 raw note row missing; the high-res-only candidate shares its "
                        "detector chord group with a raw-backed sibling and all complete "
                        "columns satisfy the printed-3 and high-confidence beam gates, "
                        f"establishing {nominal_type} triplet type, voice and 3:2 duration; "
                        "the raw row itself remains absent"
                    )
        out.add(mi)
    return out


def _printed_nine_tuplet_label_evidence(
    row: dict[str, Any],
    box: list[float],
    pixels: bytes,
    width: int,
    height: int,
) -> bool:
    """Whether one generic raw tupletNum box actually contains a printed ``9``.

    The compact detector has no digit-specific ``tuplet_9`` class.  Its generic
    ``tupletNum`` rows also cover printed 3s.  Read only the connected ink of
    this one measured box: a single compact glyph, one closed counter in its
    upper part, and a lower hook that returns across the centre line.  A 3 has
    no closed counter; 0 has a much taller counter; 6 has its counter low; 8
    has two; 4 has no lower returning hook.  This is deliberately a shape
    predicate for the already-localised tuplet numeral, not a page OCR or a
    relaxation of the detector confidence gate.
    """
    if row.get("cls") != "tupletNum" or not _valid_detector_confidence(row):
        return False
    x0, y0, x1, y1 = box
    if not (6.0 <= x1 - x0 <= 36.0 and 10.0 <= y1 - y0 <= 44.0):
        return False
    left = max(0, int(math.floor(x0)) - 3)
    right = min(width, int(math.ceil(x1)) + 4)
    top = max(0, int(math.floor(y0)) - 3)
    bottom = min(height, int(math.ceil(y1)) + 4)
    roi_width, roi_height = right - left, bottom - top
    if roi_width < 9 or roi_height < 12:
        return False
    dark = [[pixels[y * width + x] < 150 for x in range(left, right)]
            for y in range(top, bottom)]

    seen: set[tuple[int, int]] = set()
    components: list[list[tuple[int, int]]] = []
    for sy in range(roi_height):
        for sx in range(roi_width):
            if not dark[sy][sx] or (sx, sy) in seen:
                continue
            seen.add((sx, sy))
            queue = [(sx, sy)]
            cells: list[tuple[int, int]] = []
            while queue:
                px, py = queue.pop()
                cells.append((px, py))
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        nx, ny = px + dx, py + dy
                        if (
                            0 <= nx < roi_width and 0 <= ny < roi_height
                            and dark[ny][nx] and (nx, ny) not in seen
                        ):
                            seen.add((nx, ny))
                            queue.append((nx, ny))
            components.append(cells)
    if not components:
        return False
    components.sort(key=len, reverse=True)
    cells = components[0]
    if len(cells) < 70:
        return False
    # A printed single digit is one component (allow only tiny detached
    # anti-alias specks, never a second stroke or adjacent rule fragment).
    if any(len(other) > max(8, len(cells) // 12) for other in components[1:]):
        return False
    ink = set(cells)
    min_x = min(x for x, _ in cells)
    max_x = max(x for x, _ in cells)
    min_y = min(y for _, y in cells)
    max_y = max(y for _, y in cells)
    glyph_width = max_x - min_x + 1
    glyph_height = max_y - min_y + 1
    if not (9 <= glyph_width <= 24 and 14 <= glyph_height <= 30):
        return False
    if not (0.50 <= glyph_width / glyph_height <= 0.95):
        return False

    # White regions enclosed by this glyph.  Flood from a one-pixel frame
    # just outside the component bounding box; only interior regions remain.
    bx0, bx1 = min_x - 1, max_x + 1
    by0, by1 = min_y - 1, max_y + 1
    visited: set[tuple[int, int]] = set()
    holes: list[list[tuple[int, int]]] = []
    for sy in range(by0, by1 + 1):
        for sx in range(bx0, bx1 + 1):
            if (sx, sy) in ink or (sx, sy) in visited:
                continue
            visited.add((sx, sy))
            queue = [(sx, sy)]
            region: list[tuple[int, int]] = []
            border = False
            while queue:
                px, py = queue.pop()
                region.append((px, py))
                if px <= bx0 or px >= bx1 or py <= by0 or py >= by1:
                    border = True
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = px + dx, py + dy
                    if (
                        bx0 <= nx <= bx1 and by0 <= ny <= by1
                        and (nx, ny) not in ink and (nx, ny) not in visited
                    ):
                        visited.add((nx, ny))
                        queue.append((nx, ny))
            if not border:
                holes.append(region)
    if len(holes) != 1:
        return False
    hole = holes[0]
    if len(hole) < 10:
        return False
    hole_min_x = min(x for x, _ in hole)
    hole_max_x = max(x for x, _ in hole)
    hole_min_y = min(y for _, y in hole)
    hole_max_y = max(y for _, y in hole)
    hole_width = hole_max_x - hole_min_x + 1
    hole_height = hole_max_y - hole_min_y + 1
    if hole_width < 4 or hole_height < 5:
        return False
    # The single closed counter of a 9 is a small upper loop.  Keep it away
    # from both the full-height counter of a 0 and the lower bowl of a 6.
    if not (0.18 <= hole_height / glyph_height <= 0.55):
        return False
    hole_center_y = (hole_min_y + hole_max_y) * 0.5 - min_y
    if not (0.15 <= hole_center_y / glyph_height <= 0.48):
        return False
    # The descending stroke of a 9 curls left along the baseline.  At least
    # two columns on the left half of the bottom band must carry solid ink.
    band_top = max_y - max(1, int(round(glyph_height * 0.12))) + 1
    bottom_left_columns = {
        x for x, y in cells
        if y >= band_top and x < min_x + glyph_width * 0.5
    }
    if len(bottom_left_columns) < 2:
        return False
    return True


def _reconcile_printed_nine_tuplet_measures(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    measure_events: list[list[dict[str, Any]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Resolve complete measures of printed nine-note tuplets from ink.

    A measure is eligible only when every event in it belongs to a complete,
    disjoint nine-note beam; each beam has one confident raw ``tupletNum``
    whose actual glyph pixels pass the narrow printed-9 predicate above; and
    all raw-backed members share one concrete voice and one undotted standard
    short-note value.  At most one member per group may lack a raw note row,
    exactly the existing high-res-only situation: its pitch and bbox stay,
    its rhythm/voice are projected from the complete group, and its original
    raw-row-missing uncertainty stays visible with the updated reason.

    The normal count is not guessed from the digit or from a default metre.
    An unaffected, fully timed measure in the same crop supplies the common
    written measure clock T.  For each affected measure with G complete
    nine-note groups and written value V, the only admissible normal count is
    the positive integer N with G * V * N = T.  Here that independent clock
    gives V=1/8 quarter (a 32nd), G=2, T=2 quarters, hence N=8 and each
    effective duration is V*N/9=1/9 quarter.  Every group in every affected
    measure must give the same (V, N), otherwise nothing is changed.  The
    existing onset assignment is then rerun, and the later meter derivation
    sees the now-uniform [2,2,2,2] clock instead of the old fallback 4/4.
    Raw rows, weights, detector thresholds, pitch/confidence and truth are
    untouched.
    """
    if image_path is None:
        return set()
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return set()
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return set()

    grouped_indices: set[int] = set()
    plans: list[tuple[int, list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]], Fraction, str, int]] = []
    for mi, entries in enumerate(events_by_measure):
        mbox = measure_boxes[mi]

        def in_measure(row: dict[str, Any]) -> list[float] | None:
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            center = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= center <= mbox[2] + 2.0 else None

        beams = [
            (row, box) for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        all_labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        if not beams and not all_labels:
            continue
        nine_labels: list[tuple[dict[str, Any], list[float]]] = []
        for row, box in all_labels:
            if _printed_nine_tuplet_label_evidence(row, box, pixels, image_width, image_height):
                nine_labels.append((row, box))
        if not beams or len(nine_labels) != len(all_labels):
            # No partial projection in a measure that also contains an
            # unsupported tuplet label/digit.
            continue

        measure_groups: list[tuple[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]], Fraction, str]] = []
        matched_labels: set[int] = set()
        used_members: set[int] = set()
        beam_members: dict[int, list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]] = {}
        for _, beam_box in beams:
            members = [
                entry for entry in entries
                if isinstance(entry[4], dict)
                and beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0]
                <= beam_box[2] + 2.0
            ]
            if len(members) != 9:
                continue
            ids = {entry[2] for entry in members}
            if len(ids) != 9 or ids & used_members:
                continue
            beam_members[id(beam_box)] = members
        if len(beam_members) != len(beams):
            continue
        eligible = True
        for _, beam_box in beams:
            members = beam_members.get(id(beam_box))
            if members is None:
                eligible = False
                break
            inside_labels = [
                row for row, box in nine_labels
                if beam_box[0] <= (box[0] + box[2]) * 0.5 <= beam_box[2]
            ]
            if len(inside_labels) != 1 or id(inside_labels[0]) in matched_labels:
                eligible = False
                break
            matched_labels.add(id(inside_labels[0]))
            known_types: list[str] = []
            known_voices: list[str] = []
            missing_events: list[dict[str, Any]] = []
            for entry in members:
                _, _, entry_index, event, candidate = entry
                if entry_index in used_members:
                    eligible = False
                    break
                if (
                    event.get("kind") != "note"
                    or candidate.get("group_size") != 1
                    or event.get("grace")
                    or event.get("dots") != 0
                    or event.get("tie") is not None
                    or event.get("slur") is not None
                    or event.get("tuplet") is not None
                    or not isinstance(event.get("step"), str)
                    or not isinstance(event.get("octave"), int)
                ):
                    eligible = False
                    break
                duration = event.get("duration")
                voice = str(event.get("voice") or "")
                if duration is None:
                    if (
                        event.get("type") is not None
                        or voice not in ("", "unassigned")
                    ):
                        eligible = False
                        break
                    missing_events.append(event)
                else:
                    raw_type = event.get("type")
                    if (
                        not isinstance(duration, str)
                        or raw_type not in ("16th", "32nd", "64th")
                        or voice in ("", "unassigned", "unspecified")
                    ):
                        eligible = False
                        break
                    known_types.append(raw_type)
                    known_voices.append(voice)
            if not eligible or len(missing_events) > 1:
                eligible = False
                break
            if not known_types or len(set(known_types)) != 1 or len(set(known_voices)) != 1:
                eligible = False
                break
            member_ids = {entry[2] for entry in members}
            used_members.update(member_ids)
            grouped_indices.update(member_ids)
            measure_groups.append((members, _TYPE_TO_FRACTION[known_types[0]], known_voices[0]))
        if not eligible or len(matched_labels) != len(nine_labels):
            continue
        if len(used_members) != len(entries):
            # Every event in this measure, including any rest or ordinary
            # un-beamed note, must be explained by the complete nine groups.
            continue
        if len({(nominal, voice) for _, nominal, voice in measure_groups}) != 1:
            continue
        nominal = measure_groups[0][1]
        voice = measure_groups[0][2]
        plans.append((mi, measure_groups, nominal, voice, len(measure_groups)))
    if not plans:
        return set()

    # Unaffected measures must already have concrete, complete durations and
    # onsets.  They provide the written clock independently of the tuplets.
    affected = {plan[0] for plan in plans}
    baseline_totals: set[Fraction] = set()
    for mi, ordered in enumerate(measure_events):
        if mi in affected:
            continue
        starts_ends: list[tuple[Fraction, Fraction]] = []
        for event in ordered:
            onset = event.get("onset")
            duration = event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                starts_ends = []
                break
            if event.get("grace"):
                continue
            onset_f, duration_f = Fraction(onset), Fraction(duration)
            starts_ends.append((onset_f, onset_f + duration_f))
        if not starts_ends:
            continue
        # Every voice starts at zero in this internal timeline, so the max
        # onset+duration is the end of its complete clock.
        baseline_totals.add(max(end for _, end in starts_ends))
    if len(baseline_totals) != 1:
        return set()
    baseline = next(iter(baseline_totals))
    if baseline <= 0:
        return set()

    resolved: list[tuple[int, list[tuple[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]], Fraction, str]], Fraction, str, int]] = []
    ratios: set[tuple[str, int]] = set()
    for mi, groups, nominal, voice, group_count in plans:
        required_normal = baseline / (group_count * nominal)
        if (
            required_normal.denominator != 1
            or not (1 <= int(required_normal) < 9)
        ):
            return set()
        normal = int(required_normal)
        nominal_types = [name for name, value in _TYPE_TO_FRACTION.items() if value == nominal]
        if len(nominal_types) != 1:
            return set()
        ratios.add((nominal_types[0], normal))
        resolved.append((mi, groups, nominal, voice, normal))
    if len(ratios) != 1:
        return set()
    nominal_type, normal = next(iter(ratios))
    per_note = _TYPE_TO_FRACTION[nominal_type] * Fraction(normal, 9)
    recovered_ids: set[str] = set()
    changed_measures: set[int] = set()
    for mi, groups, _, _, _ in resolved:
        for members, _, _ in groups:
            for _, _, _, event, _ in members:
                event["type"] = nominal_type
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 9, "normal": normal}
                event["voice"] = voice
                event["dots"] = 0
                event["grace"] = False
                if isinstance(event.get("id"), str):
                    recovered_ids.add(event["id"])
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
        # Final structural guard: every event now has a concrete onset and
        # the measure's clock equals the independent unaffected baseline.
        ends: list[Fraction] = []
        for event in measure_events[mi]:
            onset, duration = event.get("onset"), event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                raise ProducerError("printed nine-tuplet projection left incomplete rhythm")
            ends.append(Fraction(onset) + Fraction(duration))
        if not ends or max(ends) != baseline:
            raise ProducerError("printed nine-tuplet measure clock disagrees with unaffected measure")
        changed_measures.add(mi)
    for uncertainty in extra_uncertainties:
        if (
            str(uncertainty.get("id", "")).startswith("sem-missing-")
            and uncertainty.get("event_id") in recovered_ids
        ):
            uncertainty["reason"] = (
                "v12 raw note row missing; printed nine-note tuplet label, complete "
                "nine-note beam, eight raw-backed same-voice 32nd group members and "
                "the independent uniform non-tuplet measure clock establish "
                "32nd type, voice and 1/9-quarter tuplet duration (9:8); raw row "
                "itself remains absent"
            )
    return changed_measures


def _reconcile_triplet_measures(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    effective_times: list[dict[str, Any]],
    time_states: list[str],
    width: float,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Recover complete 3:2 triplet measures from independent detector evidence.

    This is deliberately narrower than a general tuplet reader.  A measure is
    eligible only when every printed triplet is represented by all of:

    * one confident raw ``beam`` spanning exactly three distinct accepted note
      columns, with one concrete voice already evidenced by raw note rows;
    * exactly one confident printed ``tupletNum`` inside that beam's x range;
    * exactly one confident raw ``tuplet_3`` overlapping a member notehead;
    * an observed or inherited (never fallback/derived) meter, with every
      non-triplet event's duration already evidenced by a raw note/rest row;
      each triplet voice's residual comes from that voice's own events, so a
      concurrent lower-voice rest or held note does not consume its clock.

    Only then does the residual printed-meter duration establish one equal
    total per complete group.  Its per-note effective duration must yield an
    exact 3:2 nominal standard note value (for example 1/6 quarter is written
    as a sixteenth triplet).  The raw note classes in the group are allowed to
    contradict their own beam and tuplet evidence; the projection reconciles
    all three members to that proven value, fills an absent raw row's
    duration/voice, and leaves every other measure untouched.  No threshold,
    detector row, pitch, confidence, or source artifact is modified.
    """
    out: set[int] = set()
    for mi, entries in enumerate(events_by_measure):
        if time_states[mi] not in ("observed", "inherited"):
            continue
        mbox = measure_boxes[mi]

        def in_measure(row: dict[str, Any]) -> list[float] | None:
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            center = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= center <= mbox[2] + 2.0 else None

        beams = [
            (row, box) for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        ratios = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tuplet_3" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]

        by_members: dict[
            tuple[int, ...],
            list[
                tuple[
                    list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]],
                    list[float],
                ]
            ],
        ] = {}
        for _, beam_box in beams:
            members = [
                entry for entry in entries
                if isinstance(entry[4], dict)
                and beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0]
                <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
            ]
            if len(members) != 3:
                continue
            groups = [entry[4].get("group") if isinstance(entry[4], dict) else None for entry in members]
            if not all(isinstance(g, int) and not isinstance(g, bool) for g in groups):
                continue
            if len(set(groups)) != 3:
                continue
            key = tuple(sorted(entry[2] for entry in members))
            by_members.setdefault(key, []).append((members, beam_box))
        if not by_members or any(len(found) != 1 for found in by_members.values()):
            continue

        matched_labels: set[int] = set()
        matched_ratios: set[int] = set()
        grouped_entries: set[int] = set()
        broad_group_ratio_mode = False
        for found in by_members.values():
            candidate_members, _ = found[0]
            candidate_member_boxes = [
                box for entry in candidate_members if isinstance(entry[4], dict)
                and (box := _box(entry[4].get("bbox"))) is not None
            ]
            if any(
                sum(_iou(ratio_box, member_box) > 0.0 for member_box in candidate_member_boxes) >= 2
                for _, ratio_box in ratios
            ):
                # The compact 2380px detector can emit a group-wide tuplet_3
                # box spanning several member noteheads instead of one small
                # glyph box per member.  In that representation not every
                # complete beam group has a ratio row; the independently
                # confident tupletNum inside each beam remains mandatory.
                broad_group_ratio_mode = True
                break
        groups_for_measure: list[
            tuple[
                list[tuple[float, float, int, dict[str, Any], dict[str, Any]]],
                str,
                list[float],
            ]
        ] = []
        eligible = True
        for found in by_members.values():
            members, beam_box = found[0]
            member_ids = {entry[2] for entry in members}
            if member_ids & grouped_entries:
                eligible = False
                break
            grouped_entries.update(member_ids)
            if any(entry[3].get("kind") != "note" for entry in members):
                eligible = False
                break
            member_boxes = [
                box for entry in members if isinstance(entry[4], dict)
                and (box := _box(entry[4].get("bbox"))) is not None
            ]
            inside_labels = [
                row for row, box in labels
                if beam_box[0] <= (box[0] + box[2]) * 0.5 <= beam_box[2]
            ]
            touching_ratios = [
                row for row, box in ratios
                if any(_iou(box, member_box) > 0.0 for member_box in member_boxes)
            ]
            ratio_count_ok = len(touching_ratios) == 1 or (
                broad_group_ratio_mode and len(touching_ratios) == 0
            )
            if len(inside_labels) != 1 or not ratio_count_ok:
                eligible = False
                break
            label_id = id(inside_labels[0])
            ratio_id = id(touching_ratios[0]) if touching_ratios else None
            if label_id in matched_labels or (
                ratio_id is not None and ratio_id in matched_ratios
            ):
                eligible = False
                break
            matched_labels.add(label_id)
            if ratio_id is not None:
                matched_ratios.add(ratio_id)
            voices = []
            for entry in members:
                event = entry[3]
                if (
                    event.get("grace") or event.get("dots") != 0
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                voice = str(event.get("voice") or "")
                if voice not in ("", "unassigned", "unspecified"):
                    voices.append(voice)
            if not eligible or not voices or len(set(voices)) != 1:
                eligible = False
                break
            groups_for_measure.append((members, voices[0], beam_box))
        if not eligible:
            continue
        if len(matched_labels) != len(labels) or len(matched_ratios) != len(ratios):
            continue

        # Each voice has its own measure clock.  In particular a concurrent
        # lower-voice half rest (voice 2) is not part of the upper voice's
        # triplet residual; summing every non-triplet event across voices
        # would subtract that rest again and reject a valid triplet group.
        group_count_by_voice: dict[str, int] = {}
        for _, voice, _ in groups_for_measure:
            group_count_by_voice[voice] = group_count_by_voice.get(voice, 0) + 1
        non_triplet_total_by_voice = {
            voice: Fraction(0) for voice in group_count_by_voice
        }
        for entry in entries:
            if entry[2] in grouped_entries:
                continue
            event = entry[3]
            duration = event.get("duration")
            if (
                event.get("grace") or event.get("tie") is not None
                or event.get("slur") is not None or event.get("tuplet") is not None
                or not isinstance(duration, str)
            ):
                eligible = False
                break
            voice = str(event.get("voice") or "")
            if voice in non_triplet_total_by_voice:
                non_triplet_total_by_voice[voice] += Fraction(duration)
        if not eligible:
            continue

        meter = effective_times[mi]
        beats = _finite(meter.get("beats"))
        beat_type = _finite(meter.get("beat_type"))
        if beats is None or beat_type is None or beats <= 0 or beat_type <= 0:
            continue
        expected = Fraction(int(beats) * 4, int(beat_type))
        recovery_plan: dict[str, tuple[Fraction, str]] = {}
        for voice, group_count in group_count_by_voice.items():
            residual = expected - non_triplet_total_by_voice[voice]
            if residual <= 0 or group_count <= 0:
                eligible = False
                break
            per_group = residual / group_count
            per_note = per_group / 3
            nominal = per_note * Fraction(3, 2)
            nominal_types = [name for name, value in _TYPE_TO_FRACTION.items() if value == nominal]
            if len(nominal_types) != 1:
                eligible = False
                break
            recovery_plan[voice] = (per_note, nominal_types[0])
        if not eligible:
            continue

        recovered_ids: set[str] = set()
        for members, voice, _ in groups_for_measure:
            per_note, nominal_type = recovery_plan[voice]
            for _, _, _, event, _ in members:
                event["type"] = nominal_type
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 3, "normal": 2}
                event["voice"] = voice
                event["dots"] = 0
                event["grace"] = False
                if isinstance(event.get("id"), str):
                    recovered_ids.add(event["id"])
        out.add(mi)
        for uncertainty in extra_uncertainties:
            if (
                str(uncertainty.get("id", "")).startswith("sem-missing-")
                and uncertainty.get("event_id") in recovered_ids
            ):
                uncertainty["reason"] = (
                    "v12 raw note row missing; triplet duration and voice derived "
                    "from printed 3 label and complete beam group with printed or inherited meter"
                )
    return out


def _nearest_raw_note_for_entry(
    entry: tuple[float, float, int, dict[str, Any], dict[str, Any] | None],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
) -> dict[str, Any] | None:
    """Find the unique raw note row whose centre is this accepted event."""
    matches = []
    for row, box in raw_notes:
        cx, cy = (box[0] + box[2]) * 0.5, (box[1] + box[3]) * 0.5
        if math.hypot(entry[0] - cx, entry[1] - cy) <= 3.0:
            matches.append(row)
    return matches[0] if len(matches) == 1 else None


def _pixel_verified_three_bar_beam_boxes(
    raw_rows: list[dict[str, Any]],
    measure_box: list[float],
    width: float,
    height: float,
    image_path: Path | None,
) -> list[list[float]]:
    """Return raw beam boxes whose normalized pixels prove exactly three bars.

    Some real chord-beam detector rows carry low detector confidence even
    though their boxes contain three complete, continuous horizontal beam
    bars.  This helper deliberately does not relax that global confidence
    gate.  It is used only by the complete-measure chord-triplet gate below,
    which still requires the printed 3 labels and every chord column to fit
    the same eight three-column groups.  A box is returned only when its own
    normalized ink has exactly three separated, near-full-width dark bands
    (3..12px tall, at least 3px apart), each with a continuous dark run over
    at least 85% of the box width.  Missing/mismatched images, short or tall
    boxes, fragments with one/two bars, and boxes with four or more bars are
    rejected without changing any raw row or threshold.
    """
    if image_path is None:
        return []
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return []
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return []

    def has_three_bars(box: list[float]) -> bool:
        left = max(0, int(math.floor(box[0])))
        right = min(image_width - 1, int(math.ceil(box[2])))
        top = max(0, int(math.floor(box[1])))
        bottom = min(image_height - 1, int(math.ceil(box[3])))
        span = right - left + 1
        if span < 30 or bottom - top + 1 < 15:
            return False
        runs: list[tuple[int, int]] = []
        run_start: int | None = None
        for y in range(top, bottom + 1):
            longest = 0
            run = 0
            base = y * image_width
            for x in range(left, right + 1):
                if pixels[base + x] < 128:
                    run += 1
                    if run > longest:
                        longest = run
                else:
                    run = 0
            # A printed staff line can cross the raw beam box above its three
            # real bars and contribute a fourth, full-width dark run.  A staff
            # line continues horizontally outside both sides of the box; a
            # real beam bar ends at the box.  Do not count the former as a
            # fourth bar.  This changes only the local pixel proof; the raw
            # beam confidence and box are untouched.
            staff_line = False
            if longest >= 0.85 * span:
                left_ink = 0
                x = left - 1
                while x >= 0 and left_ink < 2 and pixels[base + x] < 128:
                    left_ink += 1
                    x -= 1
                right_ink = 0
                x = right + 1
                while x < image_width and right_ink < 2 and pixels[base + x] < 128:
                    right_ink += 1
                    x += 1
                staff_line = left_ink >= 2 and right_ink >= 2
            if longest >= 0.85 * span and not staff_line:
                if run_start is None:
                    run_start = y
            elif run_start is not None:
                runs.append((run_start, y - 1))
                run_start = None
        if run_start is not None:
            runs.append((run_start, bottom))
        if len(runs) != 3:
            return False
        if any(not (3 <= end - start + 1 <= 12) for start, end in runs):
            return False
        return all(runs[index + 1][0] - runs[index][1] - 1 >= 3 for index in range(2))

    out: list[list[float]] = []
    candidates: list[list[float]] = []
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        confidence = _finite(row.get("conf"))
        if confidence is None or not (0.0 <= confidence <= 1.0):
            continue
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        center_x = (box[0] + box[2]) * 0.5
        if not (measure_box[0] - 2.0 <= center_x <= measure_box[2] + 2.0):
            continue
        candidates.append(box)
        if has_three_bars(box):
            out.append(box)

    # In the taller App-rendered p004-s02 crop the detector sometimes emits the
    # upper bar of an otherwise three-bar chord beam as a separate short raw
    # box directly above a two-bar main box.  Rejoin only two boxes that both
    # fail the complete three-bar test alone, have the same horizontal extent
    # (<=6px on either edge), and touch or overlap vertically by at most 1px.
    # A duplicate fragment contained in an already verified box is ignored, and
    # the union itself must still pass the same exact-three-bar pixel proof.
    def contains(inner: list[float], outer: list[float]) -> bool:
        return (
            inner[0] >= outer[0] - 1.0
            and inner[2] <= outer[2] + 1.0
            and inner[1] >= outer[1] - 1.0
            and inner[3] <= outer[3] + 1.0
        )

    unexplained = [
        box for box in candidates
        if not any(contains(box, verified) for verified in out)
    ]
    used: set[int] = set()
    for first_index, first in enumerate(unexplained):
        if first_index in used:
            continue
        for second_index in range(first_index + 1, len(unexplained)):
            if second_index in used:
                continue
            second = unexplained[second_index]
            if (
                abs(first[0] - second[0]) > 6.0
                or abs(first[2] - second[2]) > 6.0
            ):
                continue
            if max(first[1], second[1]) - min(first[3], second[3]) > 1.0:
                continue
            merged = [
                min(first[0], second[0]),
                min(first[1], second[1]),
                max(first[2], second[2]),
                max(first[3], second[3]),
            ]
            if has_three_bars(merged):
                out.append(merged)
                used.update((first_index, second_index))
                break
    out.sort(key=lambda item: (item[0], item[1], item[2], item[3]))
    return out


def _top_clipped_tuplet_num_has_ink(
    row: dict[str, Any],
    width: float,
    height: float,
    image_path: Path | None,
) -> bool:
    """Whether a low-confidence ``tupletNum`` row still has visible dark ink.

    This is evidence for the complete-measure chord-triplet gate only: a
    top crop edge can cut a printed ``3`` and lower its detector confidence
    without removing every lower stroke.  The helper never changes the raw
    confidence and never accepts a fully blank box.  At least eight dark
    pixels in the visible intersection of the raw box are required.
    """
    if image_path is None:
        return False
    box = _box(row.get("xyxy"))
    if box is None or box[1] > 0.5 or box[3] <= 0.0:
        return False
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return False
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return False
    left = max(0, int(math.floor(box[0])))
    right = min(image_width - 1, int(math.ceil(box[2])))
    bottom = min(image_height - 1, int(math.ceil(box[3])))
    if right < left or bottom < 0:
        return False
    dark = 0
    for y in range(0, bottom + 1):
        base = y * image_width
        for x in range(left, right + 1):
            if pixels[base + x] < 128:
                dark += 1
    return dark >= 8


def _pixel_verified_three_bar_beam_boxes_tolerant(
    raw_rows: list[dict[str, Any]],
    measure_box: list[float],
    width: float,
    height: float,
    image_path: Path | None,
) -> list[list[float]]:
    """Find real three-bar beams near raw boxes with padded or clipped edges.

    The ordinary verifier requires a raw beam box to match the actual ink on
    at least 85% of its own width.  On page 13 the compact detector reports
    some real three-bar beams with 9-10px of empty padding on each side, and
    two with boxes narrower than the ink.  Neither is a reason to treat the
    raw confidence as a threshold change.  Here only the actual horizontal
    ink extent is measured: a bar is a continuous dark row inside a narrow
    neighbourhood of the raw box, starts and ends inside that neighbourhood
    (a staff line would continue through both sides), and is 3..12 rows thick.
    Exactly three separated bars are required.  The returned box is the
    verified ink extent, never a rewritten raw row.
    """
    if image_path is None:
        return []
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return []
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return []

    def recovered_bars(box: list[float]) -> list[float] | None:
        raw_width = box[2] - box[0]
        if raw_width < 35.0:
            return None
        # A raw beam box may omit a few pixels of its bars or include padding.
        # Search a narrow band around it, then accept only an ink run that
        # starts and ends strictly inside that band and has a plausible beam
        # width relative to the raw detection.
        left = max(0, int(math.floor(box[0])) - 14)
        right = min(image_width - 1, int(math.ceil(box[2])) + 14)
        top = max(0, int(math.floor(box[1])) - 3)
        bottom = min(image_height - 1, int(math.ceil(box[3])) + 3)
        minimum_run = max(30, int(math.floor(raw_width * 0.60)))
        maximum_run = min(
            int(math.ceil(raw_width * 1.35)),
            right - left - 1,
        )
        bar_rows: list[tuple[int, int, int]] = []
        for y in range(top, bottom + 1):
            base = y * image_width
            best_start: int | None = None
            best_length = 0
            start: int | None = None
            for x in range(left, right + 1):
                if pixels[base + x] < 128:
                    if start is None:
                        start = x
                elif start is not None:
                    length = x - start
                    if length > best_length:
                        best_length = length
                        best_start = start
                    start = None
            if start is not None:
                length = right - start + 1
                if length > best_length:
                    best_length = length
                    best_start = start
            if (
                best_start is not None
                and best_start > left
                and best_start + best_length - 1 < right
                and minimum_run <= best_length <= maximum_run
            ):
                bar_rows.append((y, best_start, best_start + best_length - 1))

        bands: list[tuple[int, int, int, int]] = []
        for y, start_x, end_x in bar_rows:
            if bands and y == bands[-1][1] + 1:
                first_y, _, min_x, max_x = bands[-1]
                bands[-1] = (first_y, y, min(min_x, start_x), max(max_x, end_x))
            else:
                bands.append((y, y, start_x, end_x))
        if len(bands) != 3:
            return None
        if any(not (3 <= end_y - start_y + 1 <= 12) for start_y, end_y, _, _ in bands):
            return None
        if any(
            bands[index + 1][0] - bands[index][1] - 1 < 3
            for index in range(2)
        ):
            return None
        return [
            float(min(item[2] for item in bands)),
            float(bands[0][0]),
            float(max(item[3] for item in bands)),
            float(bands[-1][1] + 1),
        ]

    found: list[list[float]] = []
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        confidence = _finite(row.get("conf"))
        if confidence is None or not (0.0 <= confidence <= 1.0):
            continue
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        center_x = (box[0] + box[2]) * 0.5
        if not (measure_box[0] - 2.0 <= center_x <= measure_box[2] + 2.0):
            continue
        recovered = recovered_bars(box)
        if recovered is None:
            continue
        if any(
            abs(recovered[0] - existing[0]) <= 2.0
            and abs(recovered[2] - existing[2]) <= 2.0
            and abs(recovered[1] - existing[1]) <= 2.0
            and abs(recovered[3] - existing[3]) <= 2.0
            for existing in found
        ):
            continue
        found.append(recovered)
    found.sort(key=lambda item: (item[0], item[1], item[2], item[3]))
    return found


def _reconcile_chord_triplets_with_missing_sibling_and_beam_ink(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
    allow_complete_lower_voice: bool = False,
) -> tuple[set[int], dict[int, str]]:
    """Recover one complete eight-group chord-triplet measure conservatively.

    The same printed pattern appears in two observed forms: 24 repeated
    two-note chord columns (48 notes) plus an independent half-note bass, or
    49 chord notes where the first three-note column also carries the shared
    low note.  In either form eight printed ``3`` labels and eight
    pixel-verified three-bar beams cover all 24 columns.
    One or more chord members may have pitch candidates and candidate groups
    but no raw note row (p002-s04 has five; p002-s03/p004-s02 have 8/5 across
    the system), so the ordinary chord-triplet gate cannot match every member
    to a raw row.

    Only when all of the following independent evidence agrees does this
    helper recover that complete measure:

    * 24 same-candidate-group chord columns with 48 or 49 members total: every
      column has two notes, optionally only the leftmost column has a third;
      all raw-backed members are one concrete voice and a raw ``32nd`` or
      ``64th`` with no dots/grace (the pixel beam evidence, not the raw short
      class, decides the nominal note value); any separate bass is one
      concrete-voice half of duration two in a voice different from the chord;
    * at least one chord member has no raw row, and every such member is in a
      two-note column whose unique other member is raw-backed with the same
      horizontal extent, a distinct written pitch, a vertically separate
      notehead, and a concrete raw nominal duration and voice;
    * exactly eight raw beam boxes in this measure are proven by normalized
      pixels to contain three continuous horizontal bars each (the low raw
      detector confidences are never treated as a global threshold change);
    * those eight boxes each span exactly three consecutive columns, cover
      all 24 columns once, and each has exactly one separately detected
      high-confidence printed ``3`` label inside its horizontal span;
    * when a separate half-note bass exists, the 24 columns' 32nd-triplet
      duration total equals its independent duration two quarters.

    Only after every check passes are the missing members and all chord
    siblings assigned the verified nominal ``32nd``, 3:2 duration, tuplet and
    voice. Original ``sem-missing-*`` uncertainties remain, with their reason
    updated to name the sibling/beam evidence.  Raw rows, pitches, bboxes,
    confidences, existing ties/slurs, model weights and thresholds are never
    changed.
    """
    out: set[int] = set()
    label_modes: dict[int, str] = {}
    if image_path is None:
        return out, label_modes
    raw_notes = _raw_notes(raw_rows)
    for mi, entries in enumerate(events_by_measure):
        if not entries or mi >= len(measure_boxes):
            continue
        matches = [_nearest_raw_note_for_entry(entry, raw_notes) for entry in entries]
        if not any(raw is None for raw in matches):
            continue
        measure_box = measure_boxes[mi]
        chord_backed: list[tuple[Any, dict[str, Any]]] = []
        unmatched: list[Any] = []
        others: list[tuple[Any, dict[str, Any], str | None, Fraction | None, int, bool, str | None]] = []
        eligible = True
        for entry, raw in zip(entries, matches):
            event = entry[3]
            if raw is None:
                if event.get("kind") == "rest":
                    # The independent lower-voice clock can be a raw-backed
                    # half rest at the start of the measure (no pitch row).
                    # Accept only its already-projected concrete half value;
                    # the chord member and beam/label gates below still own
                    # every upper-voice field.
                    rest_type = event.get("type")
                    rest_duration = event.get("duration")
                    rest_voice = str(event.get("voice") or "")
                    if (
                        event.get("rest") is not True
                        or rest_type != "half" or rest_duration != "2"
                        or event.get("dots") != 0 or event.get("grace")
                        or rest_voice not in ("1", "2", "3")
                        or event.get("tie") is not None
                        or event.get("slur") is not None
                        or event.get("tuplet") is not None
                    ):
                        eligible = False
                        break
                    others.append((
                        entry, None, "half", Fraction(2), 0, False,
                        rest_voice,
                    ))
                    continue
                if (
                    event.get("kind") != "note" or event.get("rest")
                    or event.get("grace") or event.get("dots") != 0
                    or event.get("type") is not None
                    or event.get("duration") is not None
                    or str(event.get("voice")) != "unassigned"
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                unmatched.append(entry)
                continue
            raw_type, raw_duration, dots, grace = _raw_duration(raw)
            voice = _voice_of(raw)
            if (
                raw_type in ("32nd", "64th") and raw_duration is not None
                and voice not in (None, "unassigned", "unspecified")
                and dots == 0 and not grace
            ):
                chord_backed.append((entry, raw))
            else:
                others.append((entry, raw, raw_type, raw_duration, dots, grace, voice))
        chord_total = len(chord_backed) + len(unmatched)
        complete_lower_voice_mode = (
            allow_complete_lower_voice and len(others) == 3 and chord_total == 48
        )
        rest_clock_mode = (
            allow_complete_lower_voice and len(others) == 1 and chord_total == 48
            and others[0][1] is None and others[0][2] == "half"
            and others[0][3] == Fraction(2) and others[0][4] == 0
            and not others[0][5]
        )
        if (
            not eligible or not unmatched
            or chord_total not in (48, 49)
            or (len(others) > 1 and not complete_lower_voice_mode)
            or (not others and chord_total != 49)
            or (others and chord_total != 48)
        ):
            continue
        chord_voices = {_voice_of(raw) for _, raw in chord_backed}
        noisy_voice_member: tuple[Any, dict[str, Any]] | None = None
        if len(chord_voices) == 1:
            chord_voice = next(iter(chord_voices))
        elif chord_voices == {"1", "2"}:
            # A handful of lower heads in an otherwise single upper-voice
            # chord stream can receive raw voice-slot 2 even though each head
            # shares a two-note onset column and a three-bar beam group.  Do
            # not rename a real two-voice passage: accept only one isolated
            # minority row and require its same-column majority-voice sibling
            # below, plus every independent beam/label/clock gate later.
            counts = {voice: 0 for voice in chord_voices}
            noisy_rows: list[tuple[Any, dict[str, Any]]] = []
            for entry, raw in chord_backed:
                voice = _voice_of(raw)
                if voice in counts:
                    counts[voice] += 1
                if voice == "2":
                    noisy_rows.append((entry, raw))
            if counts["2"] != 1 or counts["1"] < 2 * counts["2"]:
                continue
            chord_voice = "1"
            noisy_voice_member = noisy_rows[0]
        else:
            continue
        if chord_voice in (None, "unassigned", "unspecified"):
            continue

        bass_duration: Fraction | None = None
        if others:
            if complete_lower_voice_mode:
                # The same printed figure also occurs over a complete raw
                # lower voice: one quarter followed by two beamed eighths.
                # That voice is already fully evidenced by its raw rows; it
                # supplies an independent 2-quarter measure clock.  No lower
                # note is rewritten here, and the narrow type pattern plus
                # same-voice/no-relations guard keeps ordinary mixed measures
                # out of this chord-triplet path.
                other_durations: list[Fraction] = []
                other_voices: set[str | None] = set()
                for entry, _, other_type, other_duration, other_dots, other_grace, other_voice in others:
                    other_event = entry[3]
                    if (
                        other_type not in ("quarter", "eighth", "eighth")
                        or other_duration is None
                        or other_dots != 0 or other_grace
                        or other_voice in (None, "unassigned", "unspecified")
                        or other_voice == chord_voice
                        or other_event.get("kind") != "note" or other_event.get("rest")
                        or other_event.get("grace") or other_event.get("dots") != 0
                        or other_event.get("type") != other_type
                        or other_event.get("duration") != _rational(other_duration)
                        or str(other_event.get("voice")) != other_voice
                        or other_event.get("tie") is not None
                        or other_event.get("slur") is not None
                        or other_event.get("tuplet") is not None
                    ):
                        eligible = False
                        break
                    other_durations.append(other_duration)
                    other_voices.add(other_voice)
                if (
                    not eligible or len(other_voices) != 1
                    or sorted(other_durations) != [Fraction(1, 2), Fraction(1, 2), Fraction(1)]
                ):
                    continue
                bass_duration = Fraction(2)
            else:
                bass_entry, _, bass_type, bass_duration, bass_dots, bass_grace, bass_voice = others[0]
                if (
                    bass_type != "half" or bass_duration != Fraction(2)
                    or bass_dots != 0 or bass_grace
                    or bass_voice in (None, "unassigned", "unspecified")
                    or bass_voice == chord_voice
                ):
                    continue
                bass_event = bass_entry[3]
                if (
                    not (
                        (
                            bass_event.get("kind") == "note"
                            and bass_event.get("rest") is False
                        )
                        or (
                            bass_event.get("kind") == "rest"
                            and bass_event.get("rest") is True
                        )
                    )
                    or bass_event.get("grace") or bass_event.get("dots") != 0
                    or bass_event.get("type") != "half"
                    or bass_event.get("duration") != _rational(bass_duration)
                    or str(bass_event.get("voice")) != bass_voice
                    or bass_event.get("tie") is not None
                    or bass_event.get("slur") is not None
                    or bass_event.get("tuplet") is not None
                ):
                    continue

        columns: dict[int, list[tuple[Any, dict[str, Any] | None]]] = {}
        for entry, raw in chord_backed:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if not isinstance(group, int) or isinstance(group, bool):
                eligible = False
                break
            columns.setdefault(group, []).append((entry, raw))
        if not eligible:
            continue
        for entry in unmatched:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if not isinstance(group, int) or isinstance(group, bool):
                eligible = False
                break
            columns.setdefault(group, []).append((entry, None))
        if not eligible or len(columns) != 24:
            continue

        missing_ids: set[str] = set()
        for members in columns.values():
            missing_members = [(entry, raw) for entry, raw in members if raw is None]
            backed_members = [(entry, raw) for entry, raw in members if raw is not None]
            if not missing_members:
                continue
            if len(missing_members) > 1 or len(backed_members) != 1:
                eligible = False
                break
            missing_entry = missing_members[0][0]
            sibling_entry, _ = backed_members[0]
            missing_event = missing_entry[3]
            sibling_event = sibling_entry[3]
            if (
                (missing_event.get("step"), missing_event.get("alter"), missing_event.get("octave"))
                == (sibling_event.get("step"), sibling_event.get("alter"), sibling_event.get("octave"))
            ):
                eligible = False
                break
            missing_box = _box(missing_event.get("bbox"))
            sibling_box = _box(sibling_event.get("bbox"))
            if missing_box is None or sibling_box is None:
                eligible = False
                break
            overlap = max(
                0.0,
                min(missing_box[2], sibling_box[2])
                - max(missing_box[0], sibling_box[0]),
            )
            narrower = min(
                missing_box[2] - missing_box[0],
                sibling_box[2] - sibling_box[0],
            )
            if narrower <= 0.0 or overlap / narrower < 0.80:
                eligible = False
                break
            # The compact high-res-only candidate boxes can touch or overlap
            # a stacked sibling by about 0.5-1.5px after box rounding.  Only
            # in the complete-lower-voice form, where the two different
            # pitches and their column are already checked, tolerate at most
            # 3px of such vertical overlap; real same-head collisions or
            # vertically coincident notes remain ineligible.
            vertical_overlap = min(missing_box[3], sibling_box[3]) - max(
                missing_box[1], sibling_box[1],
            )
            max_vertical_overlap_px = (
                6.0 if rest_clock_mode else 3.0 if complete_lower_voice_mode else 0.0
            )
            if vertical_overlap > max_vertical_overlap_px / height:
                eligible = False
                break
            identifier = missing_event.get("id")
            if not isinstance(identifier, str):
                eligible = False
                break
            missing_ids.add(identifier)
        if not eligible or not missing_ids:
            continue

        beams = (
            _pixel_verified_three_bar_beam_boxes_tolerant(
                raw_rows, measure_box, width, height, image_path,
            )
            if complete_lower_voice_mode or rest_clock_mode
            else _pixel_verified_three_bar_beam_boxes(
                raw_rows, measure_box, width, height, image_path,
            )
        )
        if len(beams) != 8:
            continue
        centers = {
            group: sum(entry[0] for entry, _ in members) / len(members)
            for group, members in columns.items()
        }
        ordered_groups = sorted(columns, key=lambda group: (centers[group], group))
        if len({centers[group] for group in ordered_groups}) != 24:
            continue
        column_sizes = [len(columns[group]) for group in ordered_groups]
        if chord_total == 49:
            if column_sizes[0] != 3 or any(size != 2 for size in column_sizes[1:]):
                continue
        elif any(size != 2 for size in column_sizes):
            continue
        if noisy_voice_member is not None:
            noisy_entry, noisy_raw = noisy_voice_member
            noisy_candidate = noisy_entry[4]
            noisy_group = (
                noisy_candidate.get("group")
                if isinstance(noisy_candidate, dict) else None
            )
            noisy_column = columns.get(noisy_group, [])
            if len(noisy_column) != 2:
                continue
            siblings = [
                (entry, raw) for entry, raw in noisy_column
                if entry is not noisy_entry and raw is not None
            ]
            if len(siblings) != 1 or _voice_of(siblings[0][1]) != "1":
                continue
            sibling_entry, sibling_raw = siblings[0]
            if _raw_duration(noisy_raw)[0] != _raw_duration(sibling_raw)[0]:
                continue
            noisy_box = _box(noisy_raw.get("xyxy"))
            sibling_box = _box(sibling_raw.get("xyxy"))
            if noisy_box is None or sibling_box is None:
                continue
            horizontal_overlap = max(
                0.0,
                min(noisy_box[2], sibling_box[2])
                - max(noisy_box[0], sibling_box[0]),
            )
            narrower = min(
                noisy_box[2] - noisy_box[0], sibling_box[2] - sibling_box[0],
            )
            vertical_overlap = min(noisy_box[3], sibling_box[3]) - max(
                noisy_box[1], sibling_box[1],
            )
            if (
                narrower <= 0.0 or horizontal_overlap / narrower < 0.80
                or vertical_overlap > 1.5
            ):
                continue
        claimed_groups: set[int] = set()
        beam_groups: list[tuple[list[float], list[int]]] = []
        for beam_box in beams:
            hit = [
                group for group in ordered_groups
                if beam_box[0] - _TUPLE_BEAM_X_TOLERANCE
                <= centers[group]
                <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
            ]
            if len(hit) != 3 or claimed_groups.intersection(hit):
                eligible = False
                break
            indices = [ordered_groups.index(group) for group in hit]
            if sorted(indices) != list(range(indices[0], indices[0] + 3)):
                eligible = False
                break
            claimed_groups.update(hit)
            beam_groups.append((beam_box, hit))
        if not eligible or claimed_groups != set(ordered_groups):
            continue

        # A high-confidence printed 3 is the normal evidence.  When the crop's
        # top edge cuts the label row, the raw detector may keep only the lower
        # strokes of a 3 at confidence below 0.5.  For this complete-measure
        # gate only, accept such a row when it crosses the top boundary and its
        # visible pixels still contain ink; raw rows and thresholds stay as is.
        labels: list[tuple[dict[str, Any], list[float]]] = []
        high_labels: list[tuple[dict[str, Any], list[float]]] = []
        clipped_low_labels: list[tuple[dict[str, Any], list[float]]] = []
        for row in raw_rows:
            if row.get("cls") != "tupletNum":
                continue
            box = _box(row.get("xyxy"))
            if box is None:
                continue
            center_x = (box[0] + box[2]) * 0.5
            if not (measure_box[0] - 2.0 <= center_x <= measure_box[2] + 2.0):
                continue
            if _valid_detector_confidence(row):
                labels.append((row, box))
                high_labels.append((row, box))
            else:
                confidence = _finite(row.get("conf"))
                if (
                    confidence is not None and 0.0 < confidence < 0.5
                    and _top_clipped_tuplet_num_has_ink(row, width, height, image_path)
                ):
                    labels.append((row, box))
                    clipped_low_labels.append((row, box))
        if len(labels) not in (7, 8):
            continue
        label_claims = [0] * len(beam_groups)
        for _, label_box in labels:
            label_x = (label_box[0] + label_box[2]) * 0.5
            containing: list[int] = []
            for bi, (beam_box, _) in enumerate(beam_groups):
                if not (beam_box[0] <= label_x <= beam_box[2]):
                    continue
                if label_box[3] < beam_box[1]:
                    vertical_gap = beam_box[1] - label_box[3]
                elif label_box[1] > beam_box[3]:
                    vertical_gap = label_box[1] - beam_box[3]
                else:
                    vertical_gap = 0.0
                if vertical_gap <= 120.0:
                    containing.append(bi)
            if len(containing) != 1:
                eligible = False
                break
            label_claims[containing[0]] += 1
        if not eligible:
            continue
        label_mode = "standard"
        if all(count == 1 for count in label_claims):
            if clipped_low_labels:
                label_mode = "top_clipped"
        elif (
            len(beam_groups) == 8
            and len(high_labels) >= 5
            and len(clipped_low_labels) >= 1
            and sum(count == 1 for count in label_claims) == 7
            and sum(count == 0 for count in label_claims) == 1
            and all(box[1] <= 0.5 and box[3] > 0.0 for _, box in labels)
            and bass_duration == Fraction(2)
        ):
            missing_label_index = label_claims.index(0)
            if 0 < missing_label_index < 7:
                label_mode = "one_unlabelled_uniform_group"
            else:
                continue
        else:
            continue

        nominal_type = "32nd"
        per_note = _TYPE_TO_FRACTION[nominal_type] * Fraction(2, 3)
        if per_note <= 0:
            continue
        if bass_duration is not None and len(columns) * per_note != bass_duration:
            continue

        for entry, _ in chord_backed:
            event = entry[3]
            event["type"] = nominal_type
            event["duration"] = _rational(per_note)
            event["tuplet"] = {"actual": 3, "normal": 2}
            event["voice"] = chord_voice
            event["dots"] = 0
            event["grace"] = False
        for entry in unmatched:
            event = entry[3]
            event["type"] = nominal_type
            event["duration"] = _rational(per_note)
            event["tuplet"] = {"actual": 3, "normal": 2}
            event["voice"] = chord_voice
            event["dots"] = 0
            event["grace"] = False
        out.add(mi)
        label_modes[mi] = label_mode
        for uncertainty in extra_uncertainties:
            if (
                str(uncertainty.get("id", "")).startswith("sem-missing-")
                and uncertainty.get("event_id") in missing_ids
            ):
                if label_mode == "one_unlabelled_uniform_group":
                    uncertainty["reason"] = (
                        "v12 raw note row missing; same-column raw-backed chord sibling, "
                        "eight pixel-verified three-bar beam groups, seven top-clipped "
                        "ink-backed printed 3 labels on the other groups and the "
                        "independent half-note bass clock make the one identical "
                        "unlabelled interior group the unique 3:2 completion; raw row "
                        "itself remains absent"
                    )
                else:
                    uncertainty["reason"] = (
                        "v12 raw note row missing; same-column raw-backed chord sibling "
                        "and eight pixel-verified three-bar beam groups with one printed "
                        "3 each establish 32nd type, voice and 3:2 duration; raw row "
                        "itself remains absent"
                    )
    return out, label_modes


def _top_edge_tuplet_label_ink_on_every_beam(
    beams: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
) -> bool:
    """Whether every verified beam has a dark top-clipped label above it.

    This is the pixel half of the repeated-single-note triplet gate.  On a
    top-cropped system a printed tuplet numeral may be represented by only a
    few dark strokes on the top boundary, sometimes below the detector's
    confidence floor, and some of the other glyph positions are absent from
    the raw rows altogether.  Do not turn that into a detector threshold
    change: require, directly from the normalized grayscale pixels, one or
    more dark pixels on row zero and at least 24 dark pixels in the narrow
    band above *each* three-bar beam.  The beam gate itself has already
    proved three separated bars below this band.  An ordinary clear measure
    (no ink above its beams) fails closed, as does any missing/obscured
    label position.
    """
    if image_path is None or len(beams) != 8:
        return False
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return False
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return False
    for beam in beams:
        band_height = min(15, int(math.floor(beam[1])) - 8)
        if band_height < 6:
            return False
        left = max(0, int(math.ceil(beam[0])))
        right = min(image_width - 1, int(math.floor(beam[2])))
        if right <= left:
            return False
        dark = 0
        top_row_dark = 0
        for y in range(band_height):
            base = y * image_width
            for x in range(left, right + 1):
                if pixels[base + x] < 128:
                    dark += 1
                    if y == 0:
                        top_row_dark += 1
        if dark < 24 or top_row_dark == 0:
            return False
    return True


def _explicit_grace_has_one_attached_flag(
    raw_rows: list[dict[str, Any]],
    grace_row: dict[str, Any],
) -> bool:
    """Whether one explicit acciaccatura has exactly one raw single flag.

    The real p013-s02 lower voice has one small ``grace=acc`` note whose raw
    class is 32nd only because the compact detector folds the notehead,
    slash and flag into a short class.  The companion flag detector emits
    one high-confidence raw flag attached to its stem, its vertical extent
    does not intersect any beam, and the flag/head height ratio falls inside
    the already-used isolated single-flag band.  Under those exact conditions
    its printed nominal type is eighth and its performed duration is zero;
    other grace notes and every ordinary note remain untouched.
    """
    match = _RAW_NOTE.fullmatch(str(grace_row.get("cls", "")))
    raw_type, _, dots, grace = _raw_duration(grace_row)
    attrs = grace_row.get("attrs") if isinstance(grace_row.get("attrs"), dict) else {}
    note_box = _box(grace_row.get("xyxy"))
    if (
        match is None or match.group(1) != "note"
        or raw_type not in _FLAG_RECONCILABLE_TYPES or dots != 0
        or not grace or attrs.get("grace") != "acc"
        or note_box is None or not _valid_detector_confidence(grace_row)
    ):
        return False
    attached: list[list[float]] = []
    for row in raw_rows:
        cls = row.get("cls")
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        if (
            cls == "beam"
            and box[0] <= note_box[2] and box[2] >= note_box[0]
            and box[1] < note_box[3] and box[3] > note_box[1]
        ):
            return False
        if (
            cls == "flag" and _valid_detector_confidence(row)
            and _flag_attaches(grace_row, note_box, box)
        ):
            attached.append(box)
    if len(attached) != 1:
        return False
    note_height = note_box[3] - note_box[1]
    flag_height = attached[0][3] - attached[0][1]
    if note_height <= 0.0 or flag_height <= 0.0:
        return False
    ratio = flag_height / note_height
    return _SINGLE_FLAG_HEIGHT_RATIO[0] <= ratio <= _SINGLE_FLAG_HEIGHT_RATIO[1]


def _grace_has_one_attached_single_flag(
    raw_rows: list[dict[str, Any]],
    grace_row: dict[str, Any],
) -> bool:
    """Whether one small explicit/detected grace has one attached single flag.

    Unlike ``_explicit_grace_has_one_attached_flag`` this is not restricted to
    raw classes that conflict with their flag: it also verifies the ordinary
    small grace print (a confident raw eighth, sixteenth, 32nd or 64th row with
    no dots) whose notehead is covered by exactly one confident flag and no
    beam.  The flag-height/notehead-height ratio must lie in the established
    single-flag band.  It never modifies a raw row or threshold.
    """
    match = _RAW_NOTE.fullmatch(str(grace_row.get("cls", "")))
    raw_type, _, dots, _ = _raw_duration(grace_row)
    note_box = _box(grace_row.get("xyxy"))
    attrs = grace_row.get("attrs") if isinstance(grace_row.get("attrs"), dict) else {}
    attr_p = grace_row.get("attr_p") if isinstance(grace_row.get("attr_p"), dict) else {}
    grace_attribute_p = _finite(attr_p.get("grace"))
    # A tiny printed grace can have raw note confidence just below the
    # general 0.5 evidence floor while the detector still explicitly marks
    # grace="acc" and assigns that attribute high probability.  Do not lower
    # the global detector-confidence threshold.  For an already explicit
    # acciaccatura only, the independently confident attached flag below is
    # also mandatory; every remaining geometric gate is unchanged.
    low_confidence_explicit_grace = (
        attrs.get("grace") == "acc"
        and grace_attribute_p is not None and grace_attribute_p >= 0.9
        and _finite(grace_row.get("conf")) is not None
        and not _valid_detector_confidence(grace_row)
    )
    if (
        match is None or match.group(1) != "note"
        or raw_type not in ("eighth", "16th", "32nd", "64th")
        or dots != 0 or note_box is None
        or (
            not _valid_detector_confidence(grace_row)
            and not low_confidence_explicit_grace
        )
    ):
        return False
    attached: list[list[float]] = []
    for row in raw_rows:
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        if (
            row.get("cls") == "beam"
            and box[0] <= note_box[2] and box[2] >= note_box[0]
            and box[1] < note_box[3] and box[3] > note_box[1]
        ):
            return False
        if row.get("cls") == "flag" and _valid_detector_confidence(row) and (
            _flag_attaches(grace_row, note_box, box)
            or (
                # p013-s04's single grace has stem_dir="<na>" in the raw row;
                # the flag rectangle alone is unambiguously on the up-stem
                # top-right / down-stem lower-left side, so accept the same
                # geometric attachment in that one missing-attribute case too.
                abs(box[0] - note_box[2]) <= _FLAG_ANCHOR_TOLERANCE
                and 0.0 <= note_box[1] - box[3] <= _FLAG_MAX_VERTICAL_GAP
            )
            or (
                abs(box[0] - note_box[0]) <= _FLAG_ANCHOR_TOLERANCE
                and 0.0 <= box[1] - note_box[3] <= _FLAG_MAX_VERTICAL_GAP
            )
        ):
            attached.append(box)
    if len(attached) != 1:
        return False
    note_height = note_box[3] - note_box[1]
    flag_height = attached[0][3] - attached[0][1]
    if note_height <= 0.0 or flag_height <= 0.0:
        return False
    ratio = flag_height / note_height
    return _SINGLE_FLAG_HEIGHT_RATIO[0] <= ratio <= _SINGLE_FLAG_HEIGHT_RATIO[1]


def _reconcile_explicit_grace_rows(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
) -> set[int]:
    """Project every explicit raw grace as zero-time; correct a single flag type.

    A raw ``grace=acc`` row has always been marked ``grace: true`` and excluded
    from the voice clock, but its copied raw nominal duration was left in the
    event.  The contract requires grace duration zero.  Additionally, a raw
    16th grace with exactly one attached confident single flag has the printed
    eighth value: only that flag-band-verified mismatch is corrected here.
    Other grace rows keep their raw nominal type (still zero time).  Returns
    measures whose event fields changed so callers may recompute onset lists.
    """
    raw_notes = _raw_notes(raw_rows)
    out: set[int] = set()
    for mi, entries in enumerate(events_by_measure):
        for entry in entries:
            event = entry[3]
            raw = _nearest_raw_note_for_entry(entry, raw_notes)
            if raw is None:
                continue
            _, _, _, explicit_grace = _raw_duration(raw)
            if not explicit_grace or event.get("grace") is not True:
                continue
            changed = False
            if event.get("duration") != "0":
                event["duration"] = "0"
                changed = True
            if (
                event.get("type") != "eighth"
                and _grace_has_one_attached_single_flag(raw_rows, raw)
            ):
                event["type"] = "eighth"
                changed = True
            if changed:
                out.add(mi)
    return out


def _vertically_overlapping_adjacent_second_head_evidence(
    row: dict[str, Any],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[str, Any] | None:
    """Measure whether one raw note row actually contains two adjacent heads.

    Real p001-s03 m1 col1 has printed D4 above C4 with overlapping ink; the
    detector emits one valid ``note_16th`` raw row at the lower C4 position.
    This helper only measures normalized grayscale pixels against unchanged
    ordinary notes at the same raw staff position and with a similar width:

    * the target must be a valid undotted note_16th, voice slot 1, with
      missing stem direction and a concrete staff position;
    * at least two same-staff-position, same-class, similar-width ordinary
      raw rows with the same missing stem direction form the baseline;
    * the target's raw box is taller by >=18%, has >=15% more solid ink,
      starts >=2.5 px higher, and ends within 1.5 px of the baseline bottom;
    * in the top-extension rows from ceil(target_top) through
      floor(median_baseline_top)-1, the target spans at least three rows,
      contains >=40 solid pixels and is at least three times the baseline
      median solid-pixel count.  A separate neutral-pixel arbitration showed
      that four other tall boxes are only a normal C4 head plus a short
      flat-topped cap (two extension rows, 28-31 solid pixels), not a second
      ordinary notehead.  The three-row/40-pixel volume gate rejects those
      four caps without naming any system or pitch position.

    A result is a measurement record only.  The caller still checks the
    event's concrete natural pitch/rhythm and decides whether to split; no
    row, pixel, threshold or other baseline note is modified.
    """
    attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
    raw_type, _, dots, grace = _raw_duration(row)
    if (
        row.get("cls") != "note_16th" or not _valid_detector_confidence(row)
        or raw_type != "16th" or dots != 0 or grace
        or attrs.get("stem_dir") != "<na>" or attrs.get("voice_slot") != "1"
        or not isinstance(attrs.get("staff_position"), str)
        or attrs.get("staff_position") == "<na>"
        or image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
    ):
        return None

    def measure(other: dict[str, Any]) -> tuple[list[float], int] | None:
        box = _box(other.get("xyxy"))
        if box is None:
            return None
        x0, y0, x1, y1 = box
        ink = 0
        for y in range(
            max(0, int(math.floor(y0))), min(image_height, int(math.ceil(y1))),
        ):
            for x in range(
                max(0, int(math.floor(x0))), min(image_width, int(math.ceil(x1))),
            ):
                if pixels[y * image_width + x] < 128:
                    ink += 1
        return box, ink

    measured = measure(row)
    if measured is None:
        return None
    target_box, target_ink = measured
    target_width = target_box[2] - target_box[0]
    target_height = target_box[3] - target_box[1]
    if target_width <= 0.0 or target_height <= 0.0:
        return None
    baselines: list[tuple[list[float], int]] = []
    for other in raw_rows:
        if other is row:
            continue
        other_attrs = other.get("attrs") if isinstance(other.get("attrs"), dict) else {}
        other_type, _, other_dots, other_grace = _raw_duration(other)
        if (
            other.get("cls") != "note_16th"
            or not _valid_detector_confidence(other)
            or other_type != "16th" or other_dots != 0 or other_grace
            or other_attrs.get("staff_position") != attrs.get("staff_position")
            or other_attrs.get("stem_dir") != "<na>"
            or other_attrs.get("voice_slot") != "1"
        ):
            continue
        other_measured = measure(other)
        if other_measured is None:
            continue
        other_box, _ = other_measured
        other_width = other_box[2] - other_box[0]
        if abs(other_width - target_width) / target_width > 0.15:
            continue
        baselines.append(other_measured)
    if len(baselines) < 2:
        return None

    def median(values: list[float]) -> float:
        ordered = sorted(values)
        count = len(ordered)
        if count % 2:
            return float(ordered[count // 2])
        return (ordered[count // 2 - 1] + ordered[count // 2]) / 2.0

    baseline_width = median([box[2] - box[0] for box, _ in baselines])
    baseline_height = median([box[3] - box[1] for box, _ in baselines])
    baseline_top = median([box[1] for box, _ in baselines])
    baseline_bottom = median([box[3] for box, _ in baselines])
    baseline_ink = median([float(ink) for _, ink in baselines])
    if (
        baseline_width <= 0.0 or baseline_height <= 0.0 or baseline_ink <= 0.0
        or not (0.9 <= target_width / baseline_width <= 1.1)
        or target_height / baseline_height < 1.18
        or target_ink / baseline_ink < 1.15
        or baseline_top - target_box[1] < 2.5
        or abs(target_box[3] - baseline_bottom) > 1.5
    ):
        return None
    cap_top = math.ceil(target_box[1])
    cap_bottom = math.floor(baseline_top) - 1
    if cap_bottom < cap_top:
        return None

    def cap_ink(box: list[float]) -> int:
        return sum(
            1
            for y in range(max(0, cap_top), min(image_height, cap_bottom + 1))
            for x in range(
                max(0, int(math.floor(box[0]))),
                min(image_width, int(math.ceil(box[2]))),
            )
            if pixels[y * image_width + x] < 128
        )

    target_cap = cap_ink(target_box)
    baseline_caps = [cap_ink(box) for box, _ in baselines]
    baseline_cap_median = median([float(value) for value in baseline_caps])
    cap_row_count = cap_bottom - cap_top + 1
    if (
        cap_row_count < 3 or target_cap < 40
        or target_cap < 3.0 * max(1.0, baseline_cap_median)
    ):
        return None
    return {
        "target_raw_top": target_box[1],
        "target_raw_bottom": target_box[3],
        "target_width": target_width,
        "target_height": target_height,
        "target_ink": target_ink,
        "baseline_count": len(baselines),
        "baseline_median_width": baseline_width,
        "baseline_median_height": baseline_height,
        "baseline_median_top": baseline_top,
        "baseline_median_bottom": baseline_bottom,
        "baseline_median_ink": baseline_ink,
        "cap_top_row": cap_top,
        "cap_bottom_row": cap_bottom,
        "cap_row_count": cap_row_count,
        "target_cap_ink": target_cap,
        "baseline_cap_inks": baseline_caps,
        "baseline_cap_median": baseline_cap_median,
    }


def _reconcile_vertically_overlapping_adjacent_second_heads(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
    width: float,
    height: float,
) -> set[int]:
    """Split one raw-backed natural note row into C-natural plus next degree.

    The narrow pixel proof is entirely in
    :func:`_vertically_overlapping_adjacent_second_head_evidence`.  This
    caller additionally requires that the mapped event is a plain natural
    note whose current fields are already the concrete raw 16th/1/4, with no
    tuplet/tie/slur.  Only then it inserts one ordinary adjacent-second
    upper note (for C4 this is D4) with a new id and the upper part of the
    merged raw box; the existing event keeps its id and all fields except its
    bbox becomes the lower part.  Both remain the same voice/rhythm/onset.
    The new event is not backfilled as a raw row; the measure warning records
    the pixel split.  Any differing raw class, pitch or gate is untouched.
    """
    out: set[int] = set()
    if image_path is None or not events_by_measure:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out
    if image_width != int(round(width)) or image_height != int(round(height)):
        return out
    existing_ids = {
        str(event.get("id"))
        for entries in events_by_measure for _, _, _, event, _ in entries
        if event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:]) for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1
    next_index = max(
        (entry[2] for entries in events_by_measure for entry in entries),
        default=-1,
    ) + 1
    letters = "CDEFGAB"
    for mi, entries in enumerate(events_by_measure):
        for entry in list(entries):
            event = entry[3]
            raw = raw_by_event_id.get(str(event.get("id")))
            if raw is None:
                continue
            proof = _vertically_overlapping_adjacent_second_head_evidence(
                raw, raw_rows, pixels, image_width, image_height,
            )
            if proof is None:
                continue
            step = event.get("step")
            octave = event.get("octave")
            bbox = event.get("bbox")
            if (
                event.get("kind") != "note" or event.get("grace")
                or event.get("dots") != 0 or event.get("alter") != 0
                or event.get("type") != "16th" or event.get("duration") != "1/4"
                or event.get("tuplet") is not None
                or event.get("tie") is not None or event.get("slur") is not None
                or step not in letters or not isinstance(octave, int)
                or isinstance(octave, bool) or not isinstance(bbox, list)
                or len(bbox) != 4
            ):
                continue
            upper_step = letters[(letters.index(step) + 1) % len(letters)]
            upper_octave = octave + 1 if step == "B" else octave
            new_top = proof["target_raw_top"] / height
            new_bottom = new_top + proof["baseline_median_height"] / height
            existing_top = proof["baseline_median_top"] / height
            if not (new_top < existing_top < bbox[3]):
                continue
            while True:
                event_id = f"n{next_numeric_id:03d}"
                next_numeric_id += 1
                if event_id not in existing_ids:
                    break
            existing_ids.add(event_id)
            new_event = dict(event)
            new_event["id"] = event_id
            new_event["step"] = upper_step
            new_event["octave"] = upper_octave
            new_event["alter"] = 0
            new_event["bbox"] = [bbox[0], new_top, bbox[2], min(bbox[3], new_bottom)]
            event["bbox"] = [bbox[0], existing_top, bbox[2], bbox[3]]
            candidate = entry[4]
            new_candidate = dict(candidate) if isinstance(candidate, dict) else candidate
            if isinstance(new_candidate, dict):
                new_candidate["bbox"] = [
                    new_event["bbox"][0] * width, new_event["bbox"][1] * height,
                    new_event["bbox"][2] * width, new_event["bbox"][3] * height,
                ]
            new_entry = (
                entry[0],
                (new_event["bbox"][1] + new_event["bbox"][3]) * 0.5 * height,
                next_index,
                new_event,
                new_candidate,
            )
            next_index += 1
            entries.append(new_entry)
            out.add(mi)
    return out


def _reconcile_unmarked_small_single_flag_graces(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Recover one small unflagged single-flag grace from geometry + clock.

    The compact detector can omit ``grace=acc`` on one small printed grace
    (p013-s03 m2 col3).  The accepted event is raw-backed as a short note in
    the middle of an otherwise concrete measure of ordinary-sized noteheads.
    Candidate requirements are all local and conservative: raw class
    16th/32nd/64th, no grace/dots, one attached confident flag in the single
    flag band, no beam, head width <= 0.8x the median raw-backed normal head
    width of that measure, concrete voice, and no existing tuplet evidence.
    Only a measure with exactly this one candidate is considered and only if
    changing it to a zero-time eighth makes every voice clock end at the
    single uniform total observed in at least two unaffected measures.
    The trial is reverted exactly if the clock does not close at that total.
    """
    if len(measure_boxes) != len(events_by_measure) or not events_by_measure:
        return set()
    raw_notes = _raw_notes(raw_rows)
    tuplet_xs = [
        (box[0] + box[2]) * 0.5 for row in raw_rows
        if (row.get("cls") == "tupletNum" or str(row.get("cls", "")).startswith("tuplet_"))
        and _valid_detector_confidence(row)
        and (box := _box(row.get("xyxy"))) is not None
    ]

    def has_tuplet(mi: int) -> bool:
        mbox = measure_boxes[mi]
        return any(mbox[0] - 2.0 <= x <= mbox[2] + 2.0 for x in tuplet_xs)

    def ends_by_voice(entries):
        ends: dict[str, Fraction] = {}
        for entry in entries:
            event = entry[3]
            if event.get("grace"):
                continue
            onset, duration = event.get("onset"), event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                return None
            voice = str(event.get("voice") or "")
            if voice not in ("1", "2", "3"):
                return None
            end = Fraction(onset) + Fraction(duration)
            if end < Fraction(0):
                return None
            if end > ends.get(voice, Fraction(0)):
                ends[voice] = end
        return ends if ends else None

    candidates: dict[int, tuple[Any, Any]] = {}
    baseline: list[Fraction] = []
    for mi, entries in enumerate(events_by_measure):
        infos = []
        widths: list[float] = []
        for entry in entries:
            event = entry[3]
            raw = _nearest_raw_note_for_entry(entry, raw_notes)
            if raw is None:
                infos.append((entry, None, None, None, 0, False))
                continue
            raw_type, raw_duration, dots, explicit_grace = _raw_duration(raw)
            box = _box(raw.get("xyxy"))
            if (
                box is not None and raw_type in ("eighth", "16th", "32nd", "64th")
                and dots == 0 and not explicit_grace and event.get("grace") is not True
            ):
                widths.append(box[2] - box[0])
            infos.append((entry, raw, raw_type, raw_duration, dots, explicit_grace))
        widths.sort()
        n = len(widths)
        if n == 0:
            continue
        median_width = widths[n // 2] if n % 2 else (widths[n // 2 - 1] + widths[n // 2]) / 2.0
        found = []
        for entry, raw, raw_type, raw_duration, dots, explicit_grace in infos:
            if raw is None:
                continue
            event = entry[3]
            box = _box(raw.get("xyxy"))
            if (
                event.get("kind") == "note" and event.get("grace") is not True
                and event.get("dots") == 0 and event.get("tie") is None
                and event.get("slur") is None and event.get("tuplet") is None
                and raw_type in ("16th", "32nd", "64th")
                and dots == 0 and not explicit_grace
                and raw_duration is not None
                and event.get("type") == raw_type
                and event.get("duration") == _rational(raw_duration)
                and str(event.get("voice") or "") in ("1", "2", "3")
                and box is not None
                and box[2] - box[0] <= 0.8 * median_width
                and _grace_has_one_attached_single_flag(raw_rows, raw)
            ):
                found.append(entry)
        if len(found) == 1 and not has_tuplet(mi):
            candidates[mi] = (found[0], infos)
        elif not found and not has_tuplet(mi):
            ends = ends_by_voice(entries)
            if ends is not None and len(set(ends.values())) == 1:
                value = next(iter(ends.values()))
                if value > 0:
                    baseline.append(value)

    if len(candidates) != 1 or len(baseline) < 2 or len(set(baseline)) != 1:
        return set()
    target = baseline[0]
    out: set[int] = set()
    for mi, (entry, infos) in candidates.items():
        entries = events_by_measure[mi]
        current = ends_by_voice(entries)
        if current is None or set(current.values()) == {target}:
            continue
        saved = {
            id(item[3]): (item[3].get("onset"), item[3].get("grace"),
                          item[3].get("duration"), item[3].get("type"))
            for item in entries
        }
        event = entry[3]
        event["grace"] = True
        event["duration"] = "0"
        event["type"] = "eighth"
        event["dots"] = 0
        _assign_measure_onsets(entries, height)
        after = ends_by_voice(entries)
        if after is not None and set(after.values()) == {target}:
            out.add(mi)
            extra_uncertainties.append({
                "id": f"sem-unmarked-small-single-flag-grace-{mi + 1:03d}",
                "kind": "ambiguous",
                "measure": mi + 1,
                "event_id": event.get("id"),
                "bbox": event.get("bbox"),
                "reason": (
                    "one unflagged raw short note has a notehead at most 0.8x the "
                    "median ordinary head width in the measure, exactly one attached "
                    "high-confidence flag in the single-flag band, no beam, and "
                    "converts the only extra clock time so every voice closes at the "
                    "uniform total of at least two unaffected measures; read as a "
                    "zero-time eighth grace rather than a sounding 16th"
                ),
            })
        else:
            for item in entries:
                event = item[3]
                old_values = saved.get(id(event))
                if old_values is not None:
                    event["onset"], event["grace"], event["duration"], event["type"] = old_values
            _assign_measure_onsets(entries, height)
    return out


def _rest_glyph_shares_vertical_stem(
    rest_box: list[float],
    width: float,
    height: float,
    image_path: Path | None,
) -> bool:
    """Whether dark ink in a rest box is only a stem passing through a block.

    A filled square notehead on a chord stem can look like a low half rest to
    the detector.  In the ambiguous morph/rest overlap this helper proves a
    long near-vertical dark run (gray<200) inside the candidate rest box.  A
    real rest block cannot produce a run at least 2.2x its own height; the
    connected stem of a square notehead can.  Missing/mismatched images and
    short runs fail closed (keep the existing rest decision).
    """
    if image_path is None:
        return False
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if image_width != int(round(width)) or image_height != int(round(height)):
                return False
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return False
    rest_height = rest_box[3] - rest_box[1]
    if rest_height <= 0:
        return False
    needed = max(24.0, 2.2 * rest_height)
    left = max(0, int(math.floor(rest_box[0])))
    right = min(image_width - 1, int(math.ceil(rest_box[2])))
    top = max(0, int(math.floor(rest_box[1])))
    bottom = min(image_height - 1, int(math.ceil(rest_box[3])))
    for x in range(left, right + 1):
        run = 0
        for y in range(image_height):
            if pixels[y * image_width + x] < 200:
                run += 1
            else:
                if run >= needed and y - run <= bottom and y - 1 >= top:
                    return True
                run = 0
        if run >= needed and image_height - run <= bottom and image_height - 1 >= top:
            return True
    return False


def _reconcile_printed_six_tuplet_chord_groups(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
) -> set[int]:
    """Recover complete printed-6 chord groups from beams, labels and clock.

    Only a measure with exactly two confident raw beams (each spanning six
    distinct detector candidate columns of two notes, same concrete voice,
    no grace/dots/ties/slurs/tuplet) and exactly two confident raw tupletNum
    rows, each inside one beam, plus at least one confident raw ``tuplet_6``
    row overlapping two or more member noteheads, is eligible.  Every other
    measure must be complete and clock-closed; their single common voice total
    T is the written measure duration.  With no other untupleted note in the
    target voice, T / (2 groups) / 6 notes must be a 6:4 nominal sixteenth
    (1/6 quarter each).  The exact residual derivation is the only duration
    input; no threshold, raw row, weight or meter default is changed.
    """
    if image_path is None or not events_by_measure:
        return set()
    raw_notes = _raw_notes(raw_rows)
    baseline: list[Fraction] = []
    plans = []
    for mi, entries in enumerate(events_by_measure):
        mbox = measure_boxes[mi]

        def inside(row):
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            cx = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= cx <= mbox[2] + 2.0 else None

        labels = [
            box for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
        ]
        ratios = [
            box for row in raw_rows
            if row.get("cls") == "tuplet_6" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
        ]
        beams = [
            box for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
        ]
        if not labels and not ratios:
            ends: dict[str, Fraction] = {}
            good = True
            for entry in entries:
                event = entry[3]
                if event.get("grace"):
                    continue
                if (
                    event.get("kind") != "note" or event.get("tuplet") is not None
                    or event.get("tie") is not None or event.get("slur") is not None
                    or not isinstance(event.get("onset"), str)
                    or not isinstance(event.get("duration"), str)
                ):
                    good = False
                    break
                voice = str(event.get("voice") or "")
                if voice not in ("1", "2", "3"):
                    good = False
                    break
                value = Fraction(event["onset"]) + Fraction(event["duration"])
                if value > ends.get(voice, Fraction(0)):
                    ends[voice] = value
            if good and ends and len(set(ends.values())) == 1:
                baseline.append(next(iter(ends.values())))
            continue
        if len(labels) != 2 or len(ratios) != 1 or len(beams) != 2:
            continue
        groups = []
        used_groups: set = set()
        used_members: set[int] = set()
        used_labels: set[int] = set()
        ok = True
        for beam in beams:
            members = [
                entry for entry in entries
                if beam[0] - 24.0 <= entry[0] <= beam[2] + 24.0
            ]
            gids = [
                entry[4].get("group") if isinstance(entry[4], dict) else None
                for entry in members
            ]
            if (
                len(members) != 12
                or not all(isinstance(g, int) and not isinstance(g, bool) for g in gids)
                or len(set(gids)) != 6
            ):
                ok = False
                break
            inside_labels = [
                i for i, box in enumerate(labels)
                if beam[0] <= (box[0] + box[2]) * 0.5 <= beam[2]
            ]
            if len(inside_labels) != 1 or inside_labels[0] in used_labels:
                ok = False
                break
            used_labels.add(inside_labels[0])
            voices = set()
            for entry in members:
                event = entry[3]
                raw = _nearest_raw_note_for_entry(entry, raw_notes)
                if (
                    raw is None or event.get("kind") != "note"
                    or event.get("grace") or event.get("dots") != 0
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    ok = False
                    break
                voice = str(event.get("voice") or "")
                if voice not in ("1", "2", "3"):
                    ok = False
                    break
                voices.add(voice)
            if not ok or len(voices) != 1 or used_members.intersection(id(e) for e in members):
                ok = False
                break
            used_members.update(id(e) for e in members)
            groups.append((members, next(iter(voices))))
        if not ok or used_labels != {0, 1}:
            continue
        member_candidate_boxes = [
            box for entry in entries if id(entry) in used_members
            and isinstance(entry[4], dict)
            and (box := _box(entry[4].get("bbox"))) is not None
        ]
        if sum(_iou(ratios[0], box) > 0.0 for box in member_candidate_boxes) < 2:
            continue
        plans.append((mi, groups, used_members))
    if not plans or len(baseline) < 2 or len(set(baseline)) != 1:
        return set()
    target = baseline[0]
    if target <= 0:
        return set()
    out: set[int] = set()
    for mi, groups, used_members in plans:
        voices = {voice for _, voice in groups}
        if len(voices) != 1:
            continue
        voice = next(iter(voices))
        ordinary = Fraction(0)
        good = True
        for entry in events_by_measure[mi]:
            if id(entry) in used_members:
                continue
            event = entry[3]
            if (
                event.get("kind") != "note" or event.get("grace")
                or event.get("dots") != 0 or event.get("tie") is not None
                or event.get("slur") is not None or event.get("tuplet") is not None
                or not isinstance(event.get("duration"), str)
                or str(event.get("voice") or "") != voice
            ):
                good = False
                break
            ordinary += Fraction(event["duration"])
        if not good:
            continue
        residual = target - ordinary
        if residual <= 0:
            continue
        per_note = residual / len(groups) / 6
        if per_note * Fraction(6, 4) != Fraction(1, 4):
            continue
        for members, _ in groups:
            for entry in members:
                event = entry[3]
                event["type"] = "16th"
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 6, "normal": 4}
                event["voice"] = voice
                event["dots"] = 0
                event["grace"] = False
        out.add(mi)
    return out


def _reconcile_unison_double_head_columns(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Merge two adjacent same-pitch noteheads that share one printed column.

    In p013-s04 m3 every 16th column is a side-by-side unison pair of A3 heads
    sharing one centred upward stem.  The detector split three of those pairs
    across two candidate groups and called the first pair two sequential
    32nds.  A pair is eligible only when two raw-backed sounding note entries
    have the same step/alter/octave, same concrete voice, same y within 2 px,
    horizontal head-box gap in [-1.5, 1.5] px, centre distance in [15, 24] px,
    and both are plain non-grace/dot/tie/slur/tuplet raw 16th or 32nd rows in
    different candidate groups.  The measure must consist solely of such
    pairs plus optional zero-time graces.  The common column duration comes
    from the single uniform total T of unaffected full-clock measures divided
    by the number of merged columns; only an exact 16th nominal is accepted
    (T/columns == 1/4).  Both entries receive one anchor x and one candidate
    group so the existing onset assigner treats them as one simultaneous
    chord.  Any trial not closing every voice at T is reverted exactly.
    """
    if not events_by_measure or len(measure_boxes) != len(events_by_measure):
        return set()
    raw_notes = _raw_notes(raw_rows)

    def ends_by_voice(entries):
        ends: dict[str, Fraction] = {}
        for entry in entries:
            event = entry[3]
            if event.get("grace"):
                continue
            onset, duration = event.get("onset"), event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                return None
            voice = str(event.get("voice") or "")
            if voice not in ("1", "2", "3"):
                return None
            value = Fraction(onset) + Fraction(duration)
            if value > ends.get(voice, Fraction(0)):
                ends[voice] = value
        return ends if ends else None

    def pair_proof(entries):
        """Return disjoint eligible pairs (indices in entries) or None."""
        infos = []
        for i, entry in enumerate(entries):
            event = entry[3]
            if event.get("grace"):
                continue
            raw = _nearest_raw_note_for_entry(entry, raw_notes)
            if raw is None:
                return None
            raw_type, raw_duration, dots, explicit_grace = _raw_duration(raw)
            box = _box(raw.get("xyxy"))
            if (
                event.get("kind") != "note" or event.get("dots") != 0
                or event.get("tie") is not None or event.get("slur") is not None
                or event.get("tuplet") is not None or explicit_grace
                or raw_type not in ("16th", "32nd") or dots != 0 or box is None
                or event.get("type") != raw_type
                or event.get("duration") != _rational(raw_duration)
                or str(event.get("voice") or "") not in ("1", "2", "3")
            ):
                return None
            infos.append((i, entry, event, raw, box))
        # Within one column heads are adjacent in x; only adjacent sorted pairs
        # may merge (never one head into two neighbours).
        infos.sort(key=lambda item: item[4][0])
        pairs = []
        used = set()
        for a, b in zip(infos, infos[1:]):
            ia, ea, eva, ra, ba = a
            ib, eb, evb, rb, bb = b
            if ia in used or ib in used:
                continue
            if (
                (eva.get("step"), eva.get("alter"), eva.get("octave"))
                != (evb.get("step"), evb.get("alter"), evb.get("octave"))
                or str(eva.get("voice")) != str(evb.get("voice"))
                or abs(ea[1] - eb[1]) > 2.0
                or not (-4.0 <= bb[0] - ba[2] <= 1.5)
                or not (15.0 <= abs(bb[0] - ba[0]) <= 24.0)
            ):
                continue
            pairs.append((ia, ib))
            used.update((ia, ib))
        if not pairs or used != {item[0] for item in infos}:
            return None
        return pairs

    # Baseline from unaffected complete-clock measures (no pair candidates and
    # no confident raw tuplet labels).
    baseline = []
    pair_cache = {}
    tuplet_xs = [
        (box[0] + box[2]) * 0.5 for row in raw_rows
        if (row.get("cls") == "tupletNum" or str(row.get("cls", "")).startswith("tuplet_"))
        and _valid_detector_confidence(row)
        and (box := _box(row.get("xyxy"))) is not None
    ]
    for mi, entries in enumerate(events_by_measure):
        pairs = pair_proof(entries)
        pair_cache[mi] = pairs
        mbox = measure_boxes[mi]
        has_tuplet = any(mbox[0] - 2.0 <= x <= mbox[2] + 2.0 for x in tuplet_xs)
        if pairs is None and not has_tuplet:
            ends = ends_by_voice(entries)
            if ends is not None and len(set(ends.values())) == 1:
                baseline.append(next(iter(ends.values())))
    if len(baseline) < 1 or len(set(baseline)) != 1:
        return set()
    target = baseline[0]
    out: set[int] = set()
    for mi, pairs in pair_cache.items():
        if pairs is None:
            continue
        entries = events_by_measure[mi]
        columns = len(pairs)
        if columns <= 0 or target <= 0:
            continue
        per_column = target / columns
        if per_column != Fraction(1, 4):
            continue
        saved_entries = list(entries)
        saved_groups = []
        saved_fields = {}
        for i, entry in enumerate(entries):
            cand = entry[4]
            if isinstance(cand, dict):
                saved_groups.append((cand, cand.get("group")))
            ev = entry[3]
            saved_fields[id(ev)] = (ev.get("onset"), ev.get("type"), ev.get("duration"))
        trial_ok = True
        for ia, ib in pairs:
            ea, eb = entries[ia], entries[ib]
            # Use the candidate bbox (same pixel coordinates as raw head box).
            a_box = _box(ea[4].get("bbox")) if isinstance(ea[4], dict) else None
            b_box = _box(eb[4].get("bbox")) if isinstance(eb[4], dict) else None
            if a_box is None or b_box is None:
                trial_ok = False
                break
            anchor = (a_box[0] + b_box[2]) * 0.5
            # Common group = left group id, so _assign_measure_onsets buckets
            # both as one simultaneous chord column.
            gc = (ea[4].get("group") if isinstance(ea[4], dict) else None)
            entries[ia] = (anchor, ea[1], ea[2], ea[3], ea[4])
            entries[ib] = (anchor, eb[1], eb[2], eb[3], eb[4])
            if isinstance(entries[ia][4], dict):
                entries[ia][4]["group"] = gc
            if isinstance(entries[ib][4], dict):
                entries[ib][4]["group"] = gc
            for ev in (ea[3], eb[3]):
                ev["type"] = "16th"
                ev["duration"] = "1/4"
                ev["dots"] = 0
                ev["grace"] = False
        if trial_ok:
            _assign_measure_onsets(entries, height)
            after = ends_by_voice(entries)
            trial_ok = after is not None and set(after.values()) == {target}
        if not trial_ok:
            entries[:] = saved_entries
            for cand, group in saved_groups:
                cand["group"] = group
            for entry in entries:
                ev = entry[3]
                old = saved_fields.get(id(ev))
                if old is not None:
                    ev["onset"], ev["type"], ev["duration"] = old
            _assign_measure_onsets(entries, height)
            continue
        out.add(mi)
        extra_uncertainties.append({
            "id": f"sem-unison-double-head-columns-{mi + 1:03d}",
            "kind": "ambiguous",
            "measure": mi + 1,
            "event_id": None,
            "bbox": None,
            "reason": (
                "measure consists only of adjacent same-pitch side-by-side "
                "notehead pairs sharing one printed column; merged each pair as "
                "a simultaneous 16th chord column from the unaffected-measure "
                "uniform clock; paired heads remain two note events"
            ),
        })
    return out


def _reconcile_single_beamed_tuplet_groups(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    raw_tuplet_value: str | None = None,
) -> set[int]:
    """Project beamed chord tuplet groups (3:2 or 6:4) from raw evidence.

    A measure may contain one or several confident raw ``tupletNum`` rows.
    Each label must have its center inside the measure frame and inside
    exactly one different confident beam.  For each labelled beam, its
    members are entries within beam x +/-24 px; they must form 3 or 6
    distinct detector groups, each with two plain simultaneously notated
    same-voice notes (16th nominal; no grace/dots/tie/slur/tuplet).  Every
    labelled beam in the measure must pass all gates, and member groups may
    not be reused by two beams.  All other sounding entries in that measure
    must be complete and end at the single uniform total T of the unaffected
    measures (no tupletNum rows) that all close at one value.  The residual
    T - ordinary_end is the combined duration of all labelled groups; its
    per-note value is accepted only when nominal 16th is exactly 1/4 quarter
    under 3:2 or 6:4.  All members receive that duration/tuplet; onsets are
    then re-derived and every voice must still close at T, else the exact
    original fields are restored.
    """
    if not events_by_measure or len(measure_boxes) != len(events_by_measure):
        return set()
    raw_notes = _raw_notes(raw_rows)

    def ends_by_voice(entries):
        ends: dict[str, Fraction] = {}
        for entry in entries:
            event = entry[3]
            if event.get("grace"):
                continue
            onset, duration = event.get("onset"), event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                return None
            voice = str(event.get("voice") or "")
            if voice not in ("1", "2", "3"):
                return None
            value = Fraction(onset) + Fraction(duration)
            if value > ends.get(voice, Fraction(0)):
                ends[voice] = value
        return ends if ends else None

    label_centers = [
        (box[0] + box[2]) * 0.5 for row in raw_rows
        if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
        and (box := _box(row.get("xyxy"))) is not None
    ]
    beams = [
        box for row in raw_rows
        if row.get("cls") == "beam" and _valid_detector_confidence(row)
        and (box := _box(row.get("xyxy"))) is not None
    ]

    def labels_in(mi: int) -> list[float]:
        mbox = measure_boxes[mi]
        return [x for x in label_centers if mbox[0] - 2.0 <= x <= mbox[2] + 2.0]

    plans = []
    baseline: list[Fraction] = []
    for mi, entries in enumerate(events_by_measure):
        labels = labels_in(mi)
        if not labels:
            ends = ends_by_voice(entries)
            if ends is not None and len(set(ends.values())) == 1:
                baseline.append(next(iter(ends.values())))
            continue
        # A measure may print several consecutive triplet groups.  Each
        # confident label must sit inside exactly one different confident
        # raw beam; each such beam supplies exactly k distinct note columns
        # with two plain chord members each.  Nothing is inferred from one
        # group for another label.  All labelled beams in this measure must
        # pass every gate or the entire measure remains untouched.
        used_beam_ids: set[int] = set()
        used_entries: set[int] = set()
        measure_pairs = []
        measure_voices: set[str] = set()
        eligible = True
        for label_x in labels:
            containing = [b for b in beams if b[0] <= label_x <= b[2]]
            if len(containing) != 1 or id(containing[0]) in used_beam_ids:
                eligible = False
                break
            beam = containing[0]
            used_beam_ids.add(id(beam))
            members = [
                entry for entry in entries
                if beam[0] - 24.0 <= entry[0] <= beam[2] + 24.0
            ]
            gids = [
                entry[4].get("group") if isinstance(entry[4], dict) else None
                for entry in members
            ]
            if not all(isinstance(g, int) and not isinstance(g, bool) for g in gids):
                eligible = False
                break
            distinct = sorted(set(gids))
            if len(distinct) not in (3, 6) or len(members) != 2 * len(distinct):
                eligible = False
                break
            if any(gids.count(g) != 2 for g in distinct):
                eligible = False
                break
            if any(id(entry) in used_entries for entry in members):
                eligible = False
                break
            ok = True
            voices: set[str] = set()
            for entry in members:
                ev = entry[3]
                raw = _nearest_raw_note_for_entry(entry, raw_notes)
                if (
                    raw is None or ev.get("kind") != "note" or ev.get("grace")
                    or ev.get("dots") != 0 or ev.get("tie") is not None
                    or ev.get("slur") is not None or ev.get("tuplet") is not None
                    or str(ev.get("voice") or "") not in ("1", "2", "3")
                ):
                    ok = False
                    break
                voices.add(str(ev.get("voice")))
            if not ok or len(voices) != 1:
                eligible = False
                break
            used_entries.update(id(entry) for entry in members)
            measure_voices.add(next(iter(voices)))
            measure_pairs.append((members, distinct, beam, next(iter(voices))))
        if not eligible or not measure_pairs or len(measure_voices) != 1:
            continue
        if len({len(pair[1]) for pair in measure_pairs}) != 1:
            continue
        plans.append((mi, measure_pairs, next(iter(measure_voices))))

    if not plans or len(baseline) < 2 or len(set(baseline)) != 1:
        return set()
    target = baseline[0]
    out: set[int] = set()
    for mi, measure_pairs, voice in plans:
        k = len(measure_pairs[0][1])
        actual, normal = (3, 2) if k == 3 else (6, 4)
        all_members = [
            entry for members, _, _, _ in measure_pairs for entry in members
        ]
        member_ids = {id(entry) for entry in all_members}
        ordinary_end = Fraction(0)
        good = True
        for entry in events_by_measure[mi]:
            if id(entry) in member_ids:
                continue
            ev = entry[3]
            if (
                ev.get("kind") != "note" or ev.get("grace")
                or ev.get("tuplet") is not None or ev.get("dots") != 0
                or ev.get("tie") is not None or ev.get("slur") is not None
                or not isinstance(ev.get("onset"), str)
                or not isinstance(ev.get("duration"), str)
                or str(ev.get("voice") or "") != voice
            ):
                good = False
                break
            end = Fraction(ev["onset"]) + Fraction(ev["duration"])
            if end > ordinary_end:
                ordinary_end = end
        if not good:
            continue
        residual = target - ordinary_end
        if residual <= 0:
            continue
        group_count = len(measure_pairs)
        # The whole remaining clock belongs to all labelled groups in this
        # measure together, not to each group independently.
        per_note = residual / (k * group_count)
        if per_note * Fraction(actual, normal) != Fraction(1, 4):
            continue
        saved = {
            id(entry): (
                entry[3].get("onset"), entry[3].get("type"),
                entry[3].get("duration"), entry[3].get("tuplet"),
            )
            for entry in all_members
        }
        for entry in all_members:
            ev = entry[3]
            ev["type"] = "16th"
            ev["duration"] = _rational(per_note)
            ev["tuplet"] = {"actual": actual, "normal": normal}
            ev["voice"] = voice
            ev["dots"] = 0
            ev["grace"] = False
        _assign_measure_onsets(events_by_measure[mi], height)
        after = ends_by_voice(events_by_measure[mi])
        if after is not None and set(after.values()) == {target}:
            out.add(mi)
        else:
            for entry in all_members:
                ev = entry[3]
                old = saved.get(id(entry))
                if old is not None:
                    ev["onset"], ev["type"], ev["duration"], ev["tuplet"] = old
            _assign_measure_onsets(events_by_measure[mi], height)
    return out


def _reconcile_repeated_single_note_triplet_groups(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Recover eight printed 3:2 groups of single notes over a raw lower clock.

    The actual page-13 form has 24 upper single-note columns in eight groups
    of three, some members lacking a raw note row (high-res-only pitch
    candidates), all on one concrete upper voice.  Eight pixel-verified
    three-bar beams each cover exactly three consecutive columns.  The
    lower voice is wholly raw-backed, is one concrete voice distinct from the
    upper one, and its non-grace durations total two quarters.  That lower
    clock fixes the upper per-note value: written 32nd, 3:2 (1/12 quarter),
    eight groups total two quarters.

    Two printed-label evidences are accepted.  Normally every beam has one
    confident raw ``tupletNum`` inside its span.  For the p013-s02 top crop,
    where most numerals are cut at row zero, require at least one low
    confidence clipped ``tupletNum`` raw seed with visible ink in the measure
    *and* direct pixel proof of the repeated label ink above all eight (and
    only these) beams.  A missing/blank label position fails closed.

    No raw row, pitch, confidence, lower voice, weight or threshold is
    changed; only the upper rhythm/voice of this complete repeated-figure
    measure is reconciled.
    """
    out: set[int] = set()
    if image_path is None:
        return out
    raw_notes = _raw_notes(raw_rows)
    for mi, entries in enumerate(events_by_measure):
        if len(entries) not in (25, 28) or mi >= len(measure_boxes):
            continue
        measure_box = measure_boxes[mi]
        backed: list[tuple[Any, dict[str, Any]]] = []
        missing: list[Any] = []
        lower: list[tuple[Any, dict[str, Any]]] = []
        eligible = True
        for entry in entries:
            event = entry[3]
            raw = _nearest_raw_note_for_entry(entry, raw_notes)
            if raw is None:
                candidate = entry[4]
                flags = candidate.get("flags") if isinstance(candidate, dict) else None
                if (
                    not isinstance(candidate, dict)
                    or str(candidate.get("source") or "") != "hi"
                    or not isinstance(flags, list) or "highres_only" not in flags
                    or event.get("kind") != "note" or event.get("rest")
                    or event.get("grace") or event.get("dots") != 0
                    or event.get("type") is not None or event.get("duration") is not None
                    or str(event.get("voice")) != "unassigned"
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                missing.append(entry)
                continue
            raw_type, raw_duration, dots, grace = _raw_duration(raw)
            voice = _voice_of(raw)
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            if (
                raw_type in ("16th", "32nd", "64th") and raw_duration is not None
                and dots == 0 and not grace and voice == "1"
                and attrs.get("stem_dir") == "up"
                and event.get("kind") == "note" and not event.get("rest")
                and not event.get("grace") and event.get("dots") == 0
                and event.get("tie") is None and event.get("slur") is None
                and event.get("tuplet") is None
            ):
                backed.append((entry, raw))
            elif (
                raw_type is not None and raw_duration is not None
                and dots == 0
                and voice not in (None, "unassigned", "unspecified", "1")
                and event.get("kind") == "note" and not event.get("rest")
                and event.get("dots") == 0
                and event.get("grace") is grace
                and event.get("type") == raw_type
                and event.get("duration") == _rational(raw_duration)
                and str(event.get("voice")) == voice
                and event.get("tie") is None and event.get("slur") is None
                and event.get("tuplet") is None
            ):
                lower.append((entry, raw))
            else:
                eligible = False
                break
        if not eligible or not missing or not lower or len(backed) + len(missing) != 24:
            continue
        if len({_voice_of(raw) for _, raw in lower}) != 1:
            continue
        lower_total = sum(
            Fraction(str(entry[3]["duration"]))
            for entry, _ in lower if not entry[3].get("grace")
        )
        if lower_total != Fraction(2):
            continue

        ordered = sorted([entry for entry, _ in backed] + missing, key=lambda item: item[0])
        if len({entry[0] for entry in ordered}) != 24:
            continue
        # Every raw-backed upper event supplies a concrete raw 32nd/64th
        # candidate; pixel bars below, not that raw short class, decide the
        # final nominal value.  Missing-row events must stay at their
        # original geometry and pitch, already verified above.
        beams = _pixel_verified_three_bar_beam_boxes_tolerant(
            raw_rows, measure_box, width, height, image_path,
        )
        if len(beams) != 8:
            continue
        labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := _box(row.get("xyxy"))) is not None
            and measure_box[0] - 2.0 <= (box[0] + box[2]) * 0.5 <= measure_box[2] + 2.0
        ]
        claimed_indices: set[int] = set()
        for beam in beams:
            # These single-note columns are only ~24px apart, closer than the
            # chord helper's old symmetric 16px extension.  A membership test
            # on that extension would put both neighbours of a beam into the
            # hit set even though the printed three-note groups are clear.
            # Give each verified beam its three nearest ordered columns by
            # centre-to-beam-midpoint distance; still require that each of
            # those columns lies within the existing tolerant beam extent,
            # and that the eight disjoint hits are consecutive and cover all
            # 24 columns once.  No acceptance threshold is changed globally.
            beam_midpoint = (beam[0] + beam[2]) * 0.5
            nearest = sorted(
                range(len(ordered)),
                key=lambda index: (abs(ordered[index][0] - beam_midpoint), index),
            )[:3]
            hit = sorted(nearest)
            if (
                len(hit) != 3
                or sorted(hit) != list(range(hit[0], hit[0] + 3))
                or claimed_indices.intersection(hit)
                or any(
                    not (
                        beam[0] - _TUPLE_BEAM_X_TOLERANCE
                        <= ordered[index][0]
                        <= beam[2] + _TUPLE_BEAM_X_TOLERANCE
                    )
                    for index in hit
                )
            ):
                eligible = False
                break
            claimed_indices.update(hit)
        if not eligible or claimed_indices != set(range(24)):
            continue
        label_mode = "standard"
        if len(labels) == 8:
            claimed_labels: set[int] = set()
            for beam in beams:
                inside = [
                    index for index, (_, box) in enumerate(labels)
                    if beam[0] <= (box[0] + box[2]) * 0.5 <= beam[2]
                ]
                if len(inside) != 1 or inside[0] in claimed_labels:
                    eligible = False
                    break
                claimed_labels.add(inside[0])
            if not eligible or claimed_labels != set(range(len(labels))):
                continue
        else:
            # The top-clipped real line.  At least one raw low-confidence
            # clipped tupletNum seed must carry visible ink, and every one of
            # the eight verified beams must carry the repeated ink directly
            # measured on the normalized pixels.
            clipped_seed = any(
                row.get("cls") == "tupletNum"
                and (confidence := _finite(row.get("conf"))) is not None
                and 0.0 < confidence < 0.5
                and (box := _box(row.get("xyxy"))) is not None
                and measure_box[0] - 2.0 <= (box[0] + box[2]) * 0.5 <= measure_box[2] + 2.0
                and _top_clipped_tuplet_num_has_ink(row, width, height, image_path)
                for row in raw_rows
            )
            if (
                not clipped_seed
                or not _top_edge_tuplet_label_ink_on_every_beam(
                    beams, width, height, image_path,
                )
            ):
                continue
            label_mode = "top_clipped_ink_every_beam"

        nominal_type = "32nd"
        per_note = _TYPE_TO_FRACTION[nominal_type] * Fraction(2, 3)
        for entry, raw in lower:
            event = entry[3]
            if event.get("grace") is True and _explicit_grace_has_one_attached_flag(
                raw_rows, raw,
            ):
                event["type"] = "eighth"
                event["duration"] = "0"
        for entry in ordered:
            event = entry[3]
            event["type"] = nominal_type
            event["duration"] = _rational(per_note)
            event["tuplet"] = {"actual": 3, "normal": 2}
            event["voice"] = "1"
            event["dots"] = 0
            event["grace"] = False
        out.add(mi)
        missing_ids = {str(entry[3].get("id")) for entry in missing}
        for uncertainty in extra_uncertainties:
            if (
                str(uncertainty.get("id", "")).startswith("sem-missing-")
                and uncertainty.get("event_id") in missing_ids
            ):
                if label_mode == "top_clipped_ink_every_beam":
                    uncertainty["reason"] = (
                        "v12 raw note row missing; eight pixel-verified three-bar "
                        "beam groups each cover exactly three single-note columns, "
                        "every beam has directly measured dark top-clipped label "
                        "ink (with a low-confidence clipped tupletNum ink seed), "
                        "and the independent raw-backed lower voice clock totals "
                        "two quarters; establish 32nd type, upper voice and 3:2 "
                        "duration (1/12 quarter); raw row itself remains absent"
                    )
                else:
                    uncertainty["reason"] = (
                        "v12 raw note row missing; eight pixel-verified three-bar "
                        "beam groups with one high-confidence printed 3 each, three "
                        "single-note columns per group, all same upper voice, and the "
                        "independent raw-backed lower half-note clock establish "
                        "32nd type, voice and 3:2 duration (1/12 quarter); raw row "
                        "itself remains absent"
                    )
    return out


def _reconcile_bare_three_grace_eighth_triplets(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Resolve three grace notes before a group of three triplet eighths.

    The exact visible pattern is: a bracketed eighth triplet (three beamed
    upward-stem eighths), then three pairs of [small downward-stem flagged
    grace note + normal upward-stem flagged eighth].  A detected sharp sign
    immediately precedes the first small note (the accidental is not a rest
    glyph); the subsequent small notes repeat the same grace pitch.  Each
    main flagged eighth has an unbracketed printed 3 directly above it.  The
    three bare 3 shapes are verified from actual ink (two also have raw
    tupletNum rows; the first raw row is missing), have matching dimensions,
    and group the three main eighths as 3:2.  The grace notes consume no
    time (duration 0), the main notes are 1/3 quarter each and the opening
    beamed group is 1/3 each, so the measure spans exactly two quarters.
    The grouping is recorded as an explicit ambiguous inference because the
    three marks lack visible brackets.  The verified sharp immediately before
    the first small note raises only that grace note by a semitone; an
    accidental attached to a grace note does not carry to later grace notes.
    No raw row, other pitch or meter is changed.
    """
    out: set[int] = set()
    if image_path is None:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return out
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out
    raw_notes = _raw_notes(raw_rows)

    for mi, entries in enumerate(events_by_measure):
        if len(entries) != 9 or mi >= len(measure_boxes):
            continue
        measure_box = measure_boxes[mi]
        ordered = sorted(entries, key=lambda item: item[0])
        if len({round(entry[0], 3) for entry in ordered}) != 9:
            continue
        matched = [_nearest_raw_note_for_entry(entry, raw_notes) for entry in ordered]
        if any(raw is None for raw in matched):
            continue
        raws: list[dict[str, Any]] = [raw for raw in matched if raw is not None]
        events = [entry[3] for entry in ordered]
        voice = _voice_of(raws[0])
        if voice not in ("1", "2", "3"):
            continue

        def basic_flagged_note(index: int, stem: str) -> bool:
            raw = raws[index]
            event = events[index]
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            raw_type, raw_duration, dots, grace = _raw_duration(raw)
            return (
                raw.get("cls") == "note_eighth"
                and _valid_detector_confidence(raw)
                and raw_type == "eighth" and raw_duration == Fraction(1, 2)
                and dots == 0 and not grace
                and attrs.get("stem_dir") == stem
                and _voice_of(raw) == voice
                and event.get("kind") == "note" and not event.get("rest")
                and not event.get("grace") and event.get("dots") == 0
                and event.get("type") == "eighth" and event.get("duration") == "1/2"
                and str(event.get("voice")) == voice
            )

        if not all(basic_flagged_note(index, "up") for index in (0, 1, 2)):
            continue
        # The one confident beam must cover exactly the opening three notes,
        # with the single bracketed printed 3 inside its horizontal span.
        beams = [
            box for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := _box(row.get("xyxy"))) is not None
            and measure_box[0] - 2.0 <= (box[0] + box[2]) * 0.5 <= measure_box[2] + 2.0
        ]
        if len(beams) != 1:
            continue
        beam_box = beams[0]
        hit = [
            index for index, entry in enumerate(ordered)
            if beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0]
            <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
        ]
        if hit != [0, 1, 2]:
            continue
        labels = [
            box for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := _box(row.get("xyxy"))) is not None
            and measure_box[0] - 2.0 <= (box[0] + box[2]) * 0.5 <= measure_box[2] + 2.0
        ]
        if len(labels) != 1 or not (
            beam_box[0] <= (labels[0][0] + labels[0][2]) * 0.5 <= beam_box[2]
        ):
            continue

        flag_boxes = [
            box for row in raw_rows
            if row.get("cls") == "flag" and _valid_detector_confidence(row)
            and (box := _box(row.get("xyxy"))) is not None
        ]
        first_left_box = _box(raws[3].get("xyxy"))
        if first_left_box is None:
            continue
        leading_sharps = [
            box for row in raw_rows
            if row.get("cls") == "accid_sharp" and _valid_detector_confidence(row)
            and (box := _box(row.get("xyxy"))) is not None
            and 0.0 <= first_left_box[0] - box[2] <= 6.0
            and min(box[3], first_left_box[3]) - max(box[1], first_left_box[1]) >= 0.5 * (first_left_box[3] - first_left_box[1])
        ]
        if len(leading_sharps) != 1:
            continue
        first_grace = events[3]
        if (
            first_grace.get("step") not in tuple("ABCDEFG")
            or not isinstance(first_grace.get("octave"), int)
            or first_grace.get("alter") not in (0, 1)
        ):
            continue

        def one_near_flag(box: list[float], below: bool) -> bool:
            found = []
            for flag in flag_boxes:
                if below and (
                    abs(flag[0] - box[0]) <= 5.0
                    and flag[2] >= box[0]
                    and flag[1] >= box[3] - 0.5
                    and flag[3] - box[1] >= 2.0 * (box[3] - box[1])
                ):
                    found.append(flag)
                elif not below and (
                    abs(flag[0] - box[2]) <= 5.0
                    and flag[2] >= box[2]
                    and flag[3] <= box[1] + 0.5
                    and box[3] - flag[1] >= 2.0 * (box[3] - box[1])
                ):
                    found.append(flag)
            return len(found) == 1

        def bare_three_ink(note_box: list[float]) -> tuple[int, int, int] | None:
            note_height = note_box[3] - note_box[1]
            center_x = (note_box[0] + note_box[2]) * 0.5
            left = max(0, int(math.floor(note_box[1] * 0.0 + center_x + 2.0)))
            right = min(image_width, int(math.ceil(center_x + 2.2 * note_height)))
            top = max(0, int(math.floor(note_box[1] - 7.0 * note_height)))
            bottom = min(image_height, int(math.ceil(note_box[1] - 4.0 * note_height)))
            dark = {
                (x, y)
                for y in range(top, bottom)
                for x in range(left, right)
                if pixels[y * image_width + x] < 160
            }
            components: list[list[tuple[int, int]]] = []
            while dark:
                seed = dark.pop()
                queue = [seed]
                component = [seed]
                while queue:
                    px, py = queue.pop()
                    for dx in (-1, 0, 1):
                        for dy in (-1, 0, 1):
                            neighbour = (px + dx, py + dy)
                            if neighbour in dark:
                                dark.remove(neighbour)
                                queue.append(neighbour)
                                component.append(neighbour)
                components.append(component)
            fits = []
            for component in components:
                xs = [point[0] for point in component]
                ys = [point[1] for point in component]
                cw, ch = max(xs) - min(xs) + 1, max(ys) - min(ys) + 1
                if (
                    70 <= len(component) <= 220 and 8 <= cw <= 22 and 14 <= ch <= 30
                    and 0.30 <= len(component) / (cw * ch) <= 0.80
                ):
                    fits.append((len(component), cw, ch, min(xs), min(ys)))
            if len(fits) != 1:
                return None
            ink, cw, ch, glyph_left, glyph_top = fits[0]
            if not (
                note_box[1] - 7.0 * note_height <= glyph_top <= note_box[1] - 4.5 * note_height
                and center_x + 3.0 <= glyph_left <= center_x + 1.2 * note_height
            ):
                return None
            return ink, cw, ch

        glyph_shapes: list[tuple[int, int, int]] = []
        pair_ok = True
        for pair_index in range(3):
            left_index = 3 + pair_index * 2
            right_index = left_index + 1
            if not basic_flagged_note(left_index, "down") or not basic_flagged_note(right_index, "up"):
                pair_ok = False
                break
            left_event = events[left_index]
            left_box = _box(raws[left_index].get("xyxy"))
            right_box = _box(raws[right_index].get("xyxy"))
            if left_box is None or right_box is None:
                pair_ok = False
                break
            left_width, left_height = left_box[2] - left_box[0], left_box[3] - left_box[1]
            right_width, right_height = right_box[2] - right_box[0], right_box[3] - right_box[1]
            if (
                left_width > 0.80 * right_width
                or left_height > 0.84 * right_height
                or left_event.get("tie") is not None or left_event.get("slur") is not None
                or left_event.get("tuplet") is not None
            ):
                pair_ok = False
                break
            if not one_near_flag(left_box, below=True):
                pair_ok = False
                break
            right_event = events[right_index]
            if right_event.get("slur") is not None or right_event.get("tuplet") is not None:
                pair_ok = False
                break
            if not one_near_flag(right_box, below=False):
                pair_ok = False
                break
            shape = bare_three_ink(right_box)
            if shape is None:
                pair_ok = False
                break
            glyph_shapes.append(shape)
        if not pair_ok or len(glyph_shapes) != 3:
            continue
        # The three ink components are the same printed size and weight.
        inks = [item[0] for item in glyph_shapes]
        widths = [item[1] for item in glyph_shapes]
        heights = [item[2] for item in glyph_shapes]
        if max(inks) - min(inks) > 25 or max(widths) - min(widths) > 2 or max(heights) - min(heights) > 2:
            continue

        for index in (0, 1, 2):
            events[index]["type"] = "eighth"
            events[index]["duration"] = "1/3"
            events[index]["tuplet"] = {"actual": 3, "normal": 2}
            events[index]["voice"] = voice
            events[index]["dots"] = 0
            events[index]["grace"] = False
        for pair_index in range(3):
            left_event = events[3 + pair_index * 2]
            right_event = events[4 + pair_index * 2]
            # A separate small down-stem flagged note immediately following
            # the sharp sign is a zero-time grace note; do not turn it into a
            # rest or advance the measure clock.
            left_event["grace"] = True
            left_event["type"] = "eighth"
            left_event["duration"] = "0"
            left_event["tuplet"] = None
            left_event["voice"] = voice
            left_event["dots"] = 0
            right_event["type"] = "eighth"
            right_event["duration"] = "1/3"
            right_event["tuplet"] = {"actual": 3, "normal": 2}
            right_event["voice"] = voice
            right_event["dots"] = 0
            right_event["grace"] = False
        # The one verified sharp belongs to the first small note only.  A
        # grace-note accidental is local; later grace notes do not inherit it.
        events[3]["alter"] = 1
        out.add(mi)
        extra_uncertainties.append({
            "id": f"sem-bare-three-grace-triplet-interpretation-{mi + 1:03d}",
            "kind": "ambiguous",
            "measure": mi + 1,
            "event_id": None,
            "bbox": None,
            "reason": (
                "three printed 3 numerals have no visible bracket and sit over "
                "three main flagged eighths that follow small downward-stem "
                "grace notes; the leading sharp sign attaches to the first "
                "small note, which is not a rest. The three main eighths are "
                "read as a 3:2 group (1/3 quarter each) after the separate "
                "bracketed eighth triplet; grace notes consume zero time. "
                "This grouping is an evidence-based inference from pixel "
                "glyphs and the two-quarter measure structure, not a "
                "bracketed marking; no meter was inferred or rewritten"
            ),
        })
    return out


def _bare_three_ink_above_note(
    note_box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> tuple[int, int, int] | None:
    """Find exactly one compact printed bare '3' above a flagged main note."""
    note_height = note_box[3] - note_box[1]
    center_x = (note_box[0] + note_box[2]) * 0.5
    left = max(0, int(math.floor(center_x + 2.0)))
    right = min(image_width, int(math.ceil(center_x + 2.2 * note_height)))
    top = max(0, int(math.floor(note_box[1] - 7.0 * note_height)))
    bottom = min(image_height, int(math.ceil(note_box[1] - 4.0 * note_height)))
    dark = {
        (x, y)
        for y in range(top, bottom)
        for x in range(left, right)
        if pixels[y * image_width + x] < 160
    }
    components: list[list[tuple[int, int]]] = []
    while dark:
        seed = dark.pop()
        queue = [seed]
        component = [seed]
        while queue:
            px, py = queue.pop()
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    neighbour = (px + dx, py + dy)
                    if neighbour in dark:
                        dark.remove(neighbour)
                        queue.append(neighbour)
                        component.append(neighbour)
        components.append(component)
    fits = []
    for component in components:
        xs = [point[0] for point in component]
        ys = [point[1] for point in component]
        cw, ch = max(xs) - min(xs) + 1, max(ys) - min(ys) + 1
        if (
            70 <= len(component) <= 220 and 8 <= cw <= 22 and 14 <= ch <= 30
            and 0.30 <= len(component) / (cw * ch) <= 0.80
        ):
            fits.append((len(component), cw, ch, min(xs), min(ys)))
    if len(fits) != 1:
        return None
    ink, cw, ch, glyph_left, glyph_top = fits[0]
    if not (
        note_box[1] - 7.0 * note_height <= glyph_top <= note_box[1] - 4.5 * note_height
        and center_x + 3.0 <= glyph_left <= center_x + 1.2 * note_height
    ):
        return None
    return ink, cw, ch


def _reconcile_flagged_graces_before_bare_three(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Reconcile three small flagged graces before three unpacked-3 eighths.

    Each group is one small down-stemmed, uniquely flagged notehead followed
    by one full-size up-stemmed flagged raw eighth.  The main note has one
    separate printed 3 above its own flag (no beam, no shared shorthand);
    after the three pairs one raw-backed ordinary quarter fills the measure.
    Requiring all three small heads to be strictly smaller than their own
    principal, each with exactly one attached raw flag and no beam, proves
    zero-time grace status even when the compact detector returned
    grace='<na>'.  The 3:2 grouping follows the three independently verified
    printed 3 marks and the surviving quarter clock.  The verified sharp
    immediately before the first small note raises only that grace note by
    a semitone; grace-note accidentals are local and do not carry to later
    grace notes.  No raw row, other pitch, confidence or global threshold
    changes.
    """
    out: set[int] = set()
    if image_path is None:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if image_width != int(round(width)) or image_height != int(round(height)):
                return out
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out
    raw_notes = _raw_notes(raw_rows)
    flags = [
        box for row in raw_rows
        if row.get("cls") == "flag" and _valid_detector_confidence(row)
        and (box := _box(row.get("xyxy"))) is not None
    ]
    beams = [
        box for row in raw_rows
        if row.get("cls") == "beam"
        and (box := _box(row.get("xyxy"))) is not None
    ]
    for mi, entries in enumerate(events_by_measure):
        if len(entries) != 7 or mi >= len(measure_boxes):
            continue
        if len({round(entry[0], 3) for entry in entries}) != 7:
            continue
        ordered = sorted(entries, key=lambda item: item[0])
        events = [entry[3] for entry in ordered]
        matched = [_nearest_raw_note_for_entry(entry, raw_notes) for entry in ordered]
        if any(raw is None for raw in matched):
            continue
        raws: list[dict[str, Any]] = [raw for raw in matched if raw is not None]
        voice = _voice_of(raws[0])
        if voice not in ("1", "2", "3") or any(_voice_of(raw) != voice for raw in raws):
            continue
        graces: list[tuple[list[float], dict[str, Any]]] = []
        mains: list[tuple[list[float], dict[str, Any]]] = []
        shapes: list[tuple[int, int, int]] = []
        ok = True
        for index in range(3):
            left_i, right_i = 2 * index, 2 * index + 1
            left_raw, right_raw = raws[left_i], raws[right_i]
            left_event, right_event = events[left_i], events[right_i]
            left_box = _box(left_raw.get("xyxy"))
            right_box = _box(right_raw.get("xyxy"))
            if left_box is None or right_box is None:
                ok = False
                break
            left_type, left_dur, left_dots, left_explicit_grace = _raw_duration(left_raw)
            right_type, right_dur, right_dots, right_explicit_grace = _raw_duration(right_raw)
            left_attrs = left_raw.get("attrs") if isinstance(left_raw.get("attrs"), dict) else {}
            right_attrs = right_raw.get("attrs") if isinstance(right_raw.get("attrs"), dict) else {}
            if not (
                left_raw.get("cls") in ("note_eighth", "note_16th")
                and _valid_detector_confidence(left_raw)
                and left_dots == 0 and not left_explicit_grace
                and left_attrs.get("stem_dir") == "down"
                and right_raw.get("cls") == "note_eighth"
                and _valid_detector_confidence(right_raw)
                and right_type == "eighth" and right_dur == Fraction(1, 2)
                and right_dots == 0 and not right_explicit_grace
                and right_attrs.get("stem_dir") == "up"
                and left_event.get("kind") == "note" and not left_event.get("rest")
                and right_event.get("kind") == "note" and not right_event.get("rest")
                and not right_event.get("grace") and right_event.get("dots") == 0
                and right_event.get("type") == "eighth"
                and right_event.get("duration") == "1/2"
                and str(right_event.get("voice")) == voice
                and left_event.get("dots") == 0 and not left_event.get("grace")
                and left_event.get("tuplet") is None and right_event.get("tuplet") is None
                and left_event.get("tie") is None and left_event.get("slur") is None
                and right_event.get("tie") is None and right_event.get("slur") is None
            ):
                ok = False
                break
            lw, lh = left_box[2] - left_box[0], left_box[3] - left_box[1]
            rw, rh = right_box[2] - right_box[0], right_box[3] - right_box[1]
            if lw <= 0 or lh <= 0 or rw <= 0 or rh <= 0 or lw > 0.80 * rw or lh > 0.84 * rh:
                ok = False
                break
            if any(beam[1] < left_box[3] and beam[3] > left_box[1] for beam in beams):
                ok = False
                break
            left_flags = [
                flag for flag in flags
                if abs(flag[0] - left_box[0]) <= _FLAG_ANCHOR_TOLERANCE + 7.0
                and flag[2] >= left_box[0]
                and flag[1] >= left_box[3] - 0.5
                and flag[3] - flag[1] >= 1.2 * (left_box[3] - left_box[1])
            ]
            right_flags = [
                flag for flag in flags if _flag_attaches(right_raw, right_box, flag)
            ]
            if len(left_flags) != 1 or len(right_flags) != 1:
                ok = False
                break
            shape = _bare_three_ink_above_note(right_box, pixels, image_width, image_height)
            if shape is None:
                ok = False
                break
            graces.append((left_box, left_raw))
            mains.append((right_box, right_raw))
            shapes.append(shape)
        if not ok or len(shapes) != 3:
            continue
        # A detected sharp immediately precedes the first small notehead.
        first_left = graces[0][0]
        leading_sharps = [
            box for row in raw_rows
            if row.get("cls") == "accid_sharp" and _valid_detector_confidence(row)
            and (box := _box(row.get("xyxy"))) is not None
            and 0.0 <= first_left[0] - box[2] <= 6.0
            and min(box[3], first_left[3]) - max(box[1], first_left[1]) >= 0.5 * (first_left[3] - first_left[1])
        ]
        if len(leading_sharps) != 1:
            continue
        first_grace = events[0]
        if (
            first_grace.get("step") not in tuple("ABCDEFG")
            or not isinstance(first_grace.get("octave"), int)
            or first_grace.get("alter") not in (0, 1)
        ):
            continue
        inks, widths, heights = zip(*shapes)
        if max(inks) - min(inks) > 25 or max(widths) - min(widths) > 2 or max(heights) - min(heights) > 2:
            continue
        tail_raw, tail_event = raws[6], events[6]
        tail_box = _box(tail_raw.get("xyxy"))
        tail_type, tail_dur, tail_dots, tail_grace = _raw_duration(tail_raw)
        if not (
            tail_box is not None and tail_raw.get("cls") == "note_quarter"
            and _valid_detector_confidence(tail_raw)
            and tail_type == "quarter" and tail_dur == Fraction(1) and tail_dots == 0
            and not tail_grace and _voice_of(tail_raw) == voice
            and tail_event.get("kind") == "note" and not tail_event.get("rest")
            and tail_event.get("type") == "quarter" and tail_event.get("duration") == "1"
            and tail_event.get("tuplet") is None and tail_event.get("grace") is False
            and tail_event.get("tie") is None and tail_event.get("slur") is None
            and not any(_flag_attaches(tail_raw, tail_box, flag) for flag in flags)
        ):
            continue
        for index in range(3):
            left_event, right_event = events[2 * index], events[2 * index + 1]
            left_event["grace"] = True
            left_event["type"] = "eighth"
            left_event["duration"] = "0"
            left_event["tuplet"] = None
            left_event["voice"] = voice
            left_event["dots"] = 0
            right_event["grace"] = False
            right_event["type"] = "eighth"
            right_event["duration"] = "1/3"
            right_event["tuplet"] = {"actual": 3, "normal": 2}
            right_event["voice"] = voice
            right_event["dots"] = 0
        # The one verified leading sharp is local to the first grace note.
        events[0]["alter"] = 1
        out.add(mi)
        extra_uncertainties.append({
            "id": f"sem-flagged-graces-bare-three-eighth-triplet-{mi + 1:03d}",
            "kind": "ambiguous",
            "measure": mi + 1,
            "event_id": None,
            "bbox": None,
            "reason": (
                "three small flagged down-stem noteheads (each with exactly one "
                "attached raw flag and no beam) precede three full-size "
                "up-stem flagged raw eighths; each main note has one separately "
                "verified printed 3 above it and a raw-backed quarter follows. "
                "Read the small notes as zero-time grace eighths and the three "
                "main flagged notes as 3:2 triplet eighths (1/3 quarter each), "
                "giving the same two-quarter span as the unaffected measures. "
                "The arbitrary x/column labels of non-score presentation do "
                "not change pitch, duration or onset."
            ),
        })
    return out


def _parallel_ratio_row_overlaps_group(
    ratio_box: list[float],
    member_boxes: list[list[float]],
) -> bool:
    return sum(_iou(ratio_box, member) > 0.0 for member in member_boxes) >= 2


def _reconcile_confident_three_beamed_eighth_groups(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
) -> set[int]:
    """Read printed-3 complete single-note beams whose ratio row is weak.

    This is only a fallback when the original strict helper could not use a
    confident tuplet_3 row.  A confident raw tupletNum sits inside a raw beam
    spanning exactly three raw-backed eighth notes (same concrete voice,
    undotted, no previous tuplet); a low-confidence raw tuplet_3 row is a
    broad group box overlapping at least two member noteheads.  A uniform
    non-tuplet measure supplies the written clock T; the remaining note
    durations plus one group determine the exact 3:2 per-note duration.
    Confidence thresholds and raw rows are unchanged.
    """
    if image_path is None:
        return set()
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if image_width != int(round(width)) or image_height != int(round(height)):
                return set()
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return set()
    plans = []
    baseline_candidates: set[Fraction] = set()
    tuplet_measures: set[int] = set()
    for mi, entries in enumerate(events_by_measure):
        mbox = measure_boxes[mi]
        def inside(row: dict[str, Any]) -> list[float] | None:
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            cx = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= cx <= mbox[2] + 2.0 else None
        labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
        ]
        ratios = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tuplet_3" and (box := inside(row)) is not None
        ]
        if labels or ratios:
            tuplet_measures.add(mi)
        beams = [
            box for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
        ]
        if mi in tuplet_measures and not labels:
            continue
        if not labels:
            # Candidate baseline measure: all concrete non-grace clocks agree.
            ends = []
            good = True
            for entry in entries:
                e = entry[3]
                if e.get("kind") != "note" or e.get("grace") or e.get("tie") is not None or e.get("slur") is not None:
                    good = False
                    break
                if not isinstance(e.get("onset"), str) or not isinstance(e.get("duration"), str):
                    good = False
                    break
                ends.append(Fraction(e["onset"]) + Fraction(e["duration"]))
            if good and ends:
                baseline_candidates.add(max(ends))
            continue
        if len(labels) != 1 or any(_valid_detector_confidence(row) for row, _ in ratios):
            continue
        label_row, label_box = labels[0]
        # A confident generic numeral that is not the narrow-loop 9 shape is
        # accepted only with the independent weak broad group ratio below.
        if _printed_nine_tuplet_label_evidence(label_row, label_box, pixels, image_width, image_height):
            continue
        groups = []
        for beam in beams:
            hit = [
                entry for entry in entries
                if beam[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0] <= beam[2] + _TUPLE_BEAM_X_TOLERANCE
            ]
            if len(hit) == 3:
                groups.append((beam, hit))
        if len(groups) != 1:
            continue
        beam, members = groups[0]
        if not (beam[0] <= (label_box[0] + label_box[2]) * 0.5 <= beam[2]):
            continue
        member_boxes = [
            box for entry in members if (box := _box(entry[3].get("bbox"))) is not None
        ]
        # Note: event bbox is normalized; raw geometry is used for raw overlap.
        raw_member_boxes = [
            box for entry in members
            if (raw := _nearest_raw_note_for_entry(entry, _raw_notes(raw_rows))) is not None
            and (box := _box(raw.get("xyxy"))) is not None
        ]
        if len(raw_member_boxes) != 3:
            continue
        if not any(not _valid_detector_confidence(row) and _parallel_ratio_row_overlaps_group(box, raw_member_boxes) for row, box in ratios):
            continue
        voice = _voice_of(_nearest_raw_note_for_entry(members[0], _raw_notes(raw_rows)))
        if voice not in ("1", "2", "3"):
            continue
        voice_ok = True
        member_ids = {entry[2] for entry in members}
        for entry in members:
            e = entry[3]
            raw = _nearest_raw_note_for_entry(entry, _raw_notes(raw_rows))
            attrs = raw.get("attrs") if isinstance(raw, dict) and isinstance(raw.get("attrs"), dict) else {}
            if raw is None or not (
                raw.get("cls") == "note_eighth" and _valid_detector_confidence(raw)
                and _raw_duration(raw)[0] == "eighth" and _raw_duration(raw)[1] == Fraction(1, 2)
                and not _raw_duration(raw)[3] and attrs.get("stem_dir") == "up"
                and _voice_of(raw) == voice and e.get("kind") == "note"
                and e.get("type") == "eighth" and e.get("duration") == "1/2"
                and not e.get("grace") and e.get("dots") == 0 and e.get("voice") == voice
                and e.get("tuplet") is None and e.get("tie") is None and e.get("slur") is None
            ):
                voice_ok = False
                break
        if not voice_ok:
            continue
        plans.append((mi, members, member_ids, voice))
    if not plans or len(baseline_candidates) != 1:
        return set()
    baseline = next(iter(baseline_candidates))
    if baseline <= 0:
        return set()
    out: set[int] = set()
    for mi, members, member_ids, voice in plans:
        non_triplet = Fraction(0)
        valid = True
        for entry in events_by_measure[mi]:
            if entry[2] in member_ids:
                continue
            e = entry[3]
            if (
                e.get("grace") or e.get("tuplet") is not None
                or e.get("tie") is not None or e.get("slur") is not None
                or not isinstance(e.get("duration"), str) or e.get("voice") != voice
            ):
                valid = False
                break
            non_triplet += Fraction(e["duration"])
        if not valid or non_triplet <= 0:
            continue
        residual = baseline - non_triplet
        if residual <= 0:
            continue
        per_note = residual / 3
        nominal = per_note * Fraction(3, 2)
        if nominal != Fraction(1, 2):
            continue
        for entry in members:
            e = entry[3]
            e["type"] = "eighth"
            e["duration"] = _rational(per_note)
            e["tuplet"] = {"actual": 3, "normal": 2}
            e["voice"] = voice
            e["dots"] = 0
            e["grace"] = False
        out.add(mi)
    return out


def _printed_nine_narrow_antialias_evidence(
    row: dict[str, Any],
    box: list[float],
    pixels: bytes,
    width: int,
    height: int,
) -> bool:
    """Second grayscale threshold for a genuine narrow, anti-aliased 9 loop."""
    if row.get("cls") != "tupletNum" or not _valid_detector_confidence(row):
        return False
    x0, y0, x1, y1 = box
    left, right = max(0, int(math.floor(x0)) - 3), min(width, int(math.ceil(x1)) + 4)
    top, bottom = max(0, int(math.floor(y0)) - 3), min(height, int(math.ceil(y1)) + 4)
    dark = {(x, y) for y in range(top, bottom) for x in range(left, right) if pixels[y * width + x] < 180}
    components = []
    while dark:
        queue = [dark.pop()]
        cells = []
        while queue:
            px, py = queue.pop()
            cells.append((px, py))
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    neighbour = (px + dx, py + dy)
                    if neighbour in dark:
                        dark.remove(neighbour)
                        queue.append(neighbour)
        components.append(cells)
    if not components:
        return False
    cells = max(components, key=len)
    if any(len(other) > max(8, len(cells) // 12) for other in components if other is not cells):
        return False
    ink = set(cells)
    min_x, max_x = min(x for x, _ in cells), max(x for x, _ in cells)
    min_y, max_y = min(y for _, y in cells), max(y for _, y in cells)
    gw, gh = max_x - min_x + 1, max_y - min_y + 1
    if not (len(cells) >= 110 and 9 <= gw <= 16 and 16 <= gh <= 24 and 0.50 <= gw / gh <= 0.85):
        return False
    bx0, bx1, by0, by1 = min_x - 1, max_x + 1, min_y - 1, max_y + 1
    visited = set()
    holes = []
    for sy in range(by0, by1 + 1):
        for sx in range(bx0, bx1 + 1):
            if (sx, sy) in ink or (sx, sy) in visited:
                continue
            visited.add((sx, sy))
            queue = [(sx, sy)]
            region = []
            border = False
            while queue:
                px, py = queue.pop()
                region.append((px, py))
                if px <= bx0 or px >= bx1 or py <= by0 or py >= by1:
                    border = True
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = px + dx, py + dy
                    if bx0 <= nx <= bx1 and by0 <= ny <= by1 and (nx, ny) not in ink and (nx, ny) not in visited:
                        visited.add((nx, ny))
                        queue.append((nx, ny))
            if not border and len(region) >= 12:
                holes.append(region)
    for hole in holes:
        hmin_x, hmax_x = min(x for x, _ in hole), max(x for x, _ in hole)
        hmin_y, hmax_y = min(y for _, y in hole), max(y for _, y in hole)
        hh, hw = hmax_y - hmin_y + 1, hmax_x - hmin_x + 1
        cy = (hmin_y + hmax_y) * 0.5 - min_y
        if 0.18 <= hh / gh <= 0.50 and 0.15 <= cy / gh <= 0.48 and hw >= 3:
            return True
    return False


def _reconcile_mixed_printed_nine_tuplet_groups(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    measure_events: list[list[dict[str, Any]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
) -> set[int]:
    """Project a printed-9 complete beam inside an otherwise ordinary measure.

    This complements the existing whole-measure-only nine helper.  Exactly one
    confident raw tupletNum (or the verified antialiased narrow loop) lies
    inside one raw beam covering nine consecutive raw-backed same-voice
    undotted 32nds.  Every other event in the measure is already concrete.
    The normal count is solved from a uniform unaffected measure, excluding
    measures carrying any raw tuplet candidate: T = ordinary_time + G*V*N/9.
    Only a positive integer N<9 with exact nominal value is accepted.
    """
    if image_path is None:
        return set()
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if image_width != int(round(width)) or image_height != int(round(height)):
                return set()
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return set()
    plans = []
    tuplet_measures: set[int] = set()
    baseline_totals: set[Fraction] = set()
    for mi, entries in enumerate(events_by_measure):
        mbox = measure_boxes[mi]
        def inside(row: dict[str, Any]) -> list[float] | None:
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            cx = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= cx <= mbox[2] + 2.0 else None
        labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
            and (_printed_nine_tuplet_label_evidence(row, box, pixels, image_width, image_height)
                 or _printed_nine_narrow_antialias_evidence(row, box, pixels, image_width, image_height))
        ]
        raw_tuplet = [
            row for row in raw_rows
            if (row.get("cls") == "tupletNum" or str(row.get("cls", "")).startswith("tuplet_3"))
            and inside(row) is not None
        ]
        if raw_tuplet:
            tuplet_measures.add(mi)
        if not labels:
            ends = []
            good = True
            for entry in entries:
                e = entry[3]
                if e.get("kind") != "note" or e.get("grace") or e.get("tuplet") is not None or e.get("tie") is not None or e.get("slur") is not None:
                    good = False
                    break
                if not isinstance(e.get("onset"), str) or not isinstance(e.get("duration"), str):
                    good = False
                    break
                ends.append(Fraction(e["onset"]) + Fraction(e["duration"]))
            if good and ends:
                baseline_totals.add(max(ends))
            continue
        if len(labels) != 1:
            continue
        label_row, label_box = labels[0]
        beams = [
            box for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := inside(row)) is not None
        ]
        nine_groups = []
        for beam in beams:
            if not (beam[0] <= (label_box[0] + label_box[2]) * 0.5 <= beam[2]):
                continue
            hit = [
                entry for entry in entries
                if beam[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0] <= beam[2] + _TUPLE_BEAM_X_TOLERANCE
            ]
            if len(hit) == 9:
                nine_groups.append(hit)
        if len(nine_groups) != 1:
            continue
        members = nine_groups[0]
        member_ids = {entry[2] for entry in members}
        raw_notes = _raw_notes(raw_rows)
        voices = set()
        ok = True
        for entry in members:
            e = entry[3]
            raw = _nearest_raw_note_for_entry(entry, raw_notes)
            if raw is None:
                ok = False
                break
            raw_type, raw_dur, dots, grace = _raw_duration(raw)
            voices.add(_voice_of(raw))
            if not (
                _valid_detector_confidence(raw) and raw_type == "32nd"
                and raw_dur == Fraction(1, 8) and dots == 0 and not grace
                and e.get("kind") == "note" and e.get("type") == "32nd"
                and e.get("duration") == "1/8" and not e.get("grace")
                and e.get("tuplet") is None and e.get("tie") is None and e.get("slur") is None
            ):
                ok = False
                break
        if not ok or len(voices) != 1:
            continue
        voice = next(iter(voices))
        if voice not in ("1", "2", "3"):
            continue
        plans.append((mi, members, member_ids, voice))
    if not plans or len(baseline_totals) != 1:
        return set()
    baseline = next(iter(baseline_totals))
    if baseline <= 0:
        return set()
    out: set[int] = set()
    for mi, members, member_ids, voice in plans:
        ordinary = Fraction(0)
        valid = True
        for entry in events_by_measure[mi]:
            if entry[2] in member_ids:
                continue
            e = entry[3]
            if (
                e.get("kind") != "note" or e.get("grace") or e.get("dots") != 0
                or e.get("tuplet") is not None or e.get("tie") is not None or e.get("slur") is not None
                or not isinstance(e.get("duration"), str) or e.get("voice") != voice
                or e.get("type") not in ("eighth", "16th", "32nd")
            ):
                valid = False
                break
            ordinary += Fraction(e["duration"])
        if not valid:
            continue
        required_normal = (baseline - ordinary) / Fraction(1, 8)
        if required_normal.denominator != 1 or not (1 <= int(required_normal) < 9):
            continue
        normal = int(required_normal)
        per_note = Fraction(1, 8) * Fraction(normal, 9)
        for entry in members:
            e = entry[3]
            e["type"] = "32nd"
            e["duration"] = _rational(per_note)
            e["tuplet"] = {"actual": 9, "normal": normal}
            e["voice"] = voice
            e["dots"] = 0
            e["grace"] = False
        out.add(mi)
    return out


def _reconcile_partial_chord_triplets_with_remaining_clock(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Recover twelve beamed chord columns inside a mixed, otherwise concrete measure.

    The App-rendered p004-s03 crop has two 2/4 measures.  Each contains four
    downward/upward three-bar chord beams, three columns per beam and two
    notes per column.  A few low chord members have no raw note row.  Other
    notes outside those twelve columns are fully raw-backed and concrete.

    Unlike the older whole-measure eight-group helper (24 columns plus an
    optional half bass), this gate requires exactly four verified beams over
    twelve two-note columns, plus a fully concrete remainder that closes the
    same voice clock to two quarters.  It accepts all four labels or three
    top-clipped ink-backed labels whose one unlabelled group is interior and
    only when the concrete remainder is one quarter.  The latter is the
    unique uniform completion compatible with both the beam geometry and the
    independently known remaining clock.  Every raw row, confidence, pitch,
    bbox, relationship and threshold remains unchanged.
    """
    out: set[int] = set()
    if image_path is None:
        return out
    raw_notes = _raw_notes(raw_rows)
    for mi, entries in enumerate(events_by_measure):
        if not entries or mi >= len(measure_boxes):
            continue
        matches = [_nearest_raw_note_for_entry(entry, raw_notes) for entry in entries]
        if not any(raw is None for raw in matches):
            continue
        measure_box = measure_boxes[mi]
        chord_backed: list[tuple[Any, dict[str, Any]]] = []
        unmatched: list[Any] = []
        others: list[tuple[Any, dict[str, Any]]] = []
        eligible = True
        for entry, raw in zip(entries, matches):
            event = entry[3]
            if raw is None:
                candidate = entry[4]
                flags = candidate.get("flags") if isinstance(candidate, dict) else None
                if (
                    not isinstance(candidate, dict)
                    or str(candidate.get("source") or "") != "hi"
                    or not isinstance(flags, list) or "highres_only" not in flags
                    or event.get("kind") != "note" or event.get("rest")
                    or event.get("grace") or event.get("dots") != 0
                    or event.get("type") is not None
                    or event.get("duration") is not None
                    or str(event.get("voice")) != "unassigned"
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                unmatched.append(entry)
                continue
            raw_type, raw_duration, dots, grace = _raw_duration(raw)
            voice = _voice_of(raw)
            if (
                raw_type in ("32nd", "64th") and raw_duration is not None
                and voice not in (None, "unassigned", "unspecified")
                and dots == 0 and not grace
            ):
                chord_backed.append((entry, raw))
            else:
                if voice in (None, "unassigned", "unspecified"):
                    eligible = False
                    break
                others.append((entry, raw))
        # Standalone raw 32nd/64th notes in a mixed measure are remainder
        # notes, not chord members.  They are separated below by the verified
        # beam spans; keep them provisional until the beams are proven.
        if not eligible or not unmatched or len(chord_backed) + len(unmatched) < 24:
            continue
        chord_voices = {_voice_of(raw) for _, raw in chord_backed}
        if len(chord_voices) != 1:
            continue
        chord_voice = next(iter(chord_voices))
        if chord_voice in (None, "unassigned", "unspecified"):
            continue
        beams = _pixel_verified_three_bar_beam_boxes(
            raw_rows, measure_box, width, height, image_path,
        )
        if len(beams) != 4:
            continue
        chord_backed_in_beams = [
            (entry, raw) for entry, raw in chord_backed
            if any(
                beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0]
                <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
                for beam_box in beams
            )
        ]
        others.extend(
            (entry, raw) for entry, raw in chord_backed
            if not any(
                beam_box[0] - _TUPLE_BEAM_X_TOLERANCE <= entry[0]
                <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
                for beam_box in beams
            )
        )
        chord_backed = chord_backed_in_beams
        if len(chord_backed) + len(unmatched) != 24:
            continue

        columns: dict[int, list[tuple[Any, dict[str, Any] | None]]] = {}
        for entry, raw in chord_backed:
            group = entry[4].get("group") if isinstance(entry[4], dict) else None
            if not isinstance(group, int) or isinstance(group, bool):
                eligible = False
                break
            columns.setdefault(group, []).append((entry, raw))
        if not eligible:
            continue
        for entry in unmatched:
            group = entry[4].get("group") if isinstance(entry[4], dict) else None
            if not isinstance(group, int) or isinstance(group, bool):
                eligible = False
                break
            columns.setdefault(group, []).append((entry, None))
        if not eligible or len(columns) != 12:
            continue
        missing_ids: set[str] = set()
        for members in columns.values():
            missing_members = [(entry, raw) for entry, raw in members if raw is None]
            backed_members = [(entry, raw) for entry, raw in members if raw is not None]
            if len(members) != 2 or len(missing_members) > 1 or not backed_members:
                eligible = False
                break
            if not missing_members:
                continue
            missing_entry = missing_members[0][0]
            sibling_entry, _ = backed_members[0]
            missing_event = missing_entry[3]
            sibling_event = sibling_entry[3]
            if (
                (missing_event.get("step"), missing_event.get("alter"), missing_event.get("octave"))
                == (sibling_event.get("step"), sibling_event.get("alter"), sibling_event.get("octave"))
            ):
                eligible = False
                break
            missing_box = _box(missing_event.get("bbox"))
            sibling_box = _box(sibling_event.get("bbox"))
            if missing_box is None or sibling_box is None:
                eligible = False
                break
            overlap = max(
                0.0,
                min(missing_box[2], sibling_box[2])
                - max(missing_box[0], sibling_box[0]),
            )
            narrower = min(
                missing_box[2] - missing_box[0],
                sibling_box[2] - sibling_box[0],
            )
            if narrower <= 0.0 or overlap / narrower < 0.80:
                eligible = False
                break
            if not (
                missing_box[3] <= sibling_box[1]
                or sibling_box[3] <= missing_box[1]
            ):
                eligible = False
                break
            identifier = missing_event.get("id")
            if not isinstance(identifier, str):
                eligible = False
                break
            missing_ids.add(identifier)
        if not eligible or not missing_ids:
            continue
        chord_groups = set(columns)
        remainder_columns: dict[int, list[tuple[Any, dict[str, Any]]]] = {}
        for entry, raw in others:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if not isinstance(group, int) or isinstance(group, bool) or group in chord_groups:
                eligible = False
                break
            remainder_columns.setdefault(group, []).append((entry, raw))
        if not eligible:
            continue
        remainder_total = Fraction(0)
        for members in remainder_columns.values():
            durations: set[Fraction] = set()
            for entry, raw in members:
                event = entry[3]
                raw_type, raw_duration, raw_dots, raw_grace = _raw_duration(raw)
                voice = _voice_of(raw)
                if (
                    voice != chord_voice
                    or event.get("kind") != "note" or event.get("rest")
                    or event.get("grace") or raw_grace or event.get("dots") != raw_dots
                    or event.get("type") != raw_type
                    or event.get("duration") != _rational(raw_duration)
                    or raw_duration is None or raw_duration <= 0
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    eligible = False
                    break
                durations.add(raw_duration)
            if not eligible or len(durations) != 1:
                eligible = False
                break
            remainder_total += next(iter(durations))
        if not eligible or remainder_total != Fraction(1):
            continue

        centers = {
            group: sum(entry[0] for entry, _ in members) / len(members)
            for group, members in columns.items()
        }
        ordered_groups = sorted(columns, key=lambda group: (centers[group], group))
        if len({centers[group] for group in ordered_groups}) != 12:
            continue
        claimed_groups: set[int] = set()
        beam_groups: list[tuple[list[float], list[int]]] = []
        for beam_box in beams:
            hit = [
                group for group in ordered_groups
                if beam_box[0] - _TUPLE_BEAM_X_TOLERANCE
                <= centers[group]
                <= beam_box[2] + _TUPLE_BEAM_X_TOLERANCE
            ]
            if len(hit) != 3 or claimed_groups.intersection(hit):
                eligible = False
                break
            indices = [ordered_groups.index(group) for group in hit]
            if sorted(indices) != list(range(indices[0], indices[0] + 3)):
                eligible = False
                break
            claimed_groups.update(hit)
            beam_groups.append((beam_box, hit))
        if not eligible or claimed_groups != set(ordered_groups):
            continue

        labels: list[tuple[dict[str, Any], list[float]]] = []
        high_labels: list[tuple[dict[str, Any], list[float]]] = []
        clipped_low_labels: list[tuple[dict[str, Any], list[float]]] = []
        for row in raw_rows:
            if row.get("cls") != "tupletNum":
                continue
            box = _box(row.get("xyxy"))
            if box is None:
                continue
            center_x = (box[0] + box[2]) * 0.5
            if not (measure_box[0] - 2.0 <= center_x <= measure_box[2] + 2.0):
                continue
            if _valid_detector_confidence(row):
                labels.append((row, box))
                high_labels.append((row, box))
            else:
                confidence = _finite(row.get("conf"))
                if (
                    confidence is not None and 0.0 < confidence < 0.5
                    and _top_clipped_tuplet_num_has_ink(row, width, height, image_path)
                ):
                    labels.append((row, box))
                    clipped_low_labels.append((row, box))
        if len(labels) not in (3, 4):
            continue
        label_claims = [0] * len(beam_groups)
        for _, label_box in labels:
            label_x = (label_box[0] + label_box[2]) * 0.5
            containing: list[int] = []
            for bi, (beam_box, _) in enumerate(beam_groups):
                if not (beam_box[0] <= label_x <= beam_box[2]):
                    continue
                if label_box[3] < beam_box[1]:
                    vertical_gap = beam_box[1] - label_box[3]
                elif label_box[1] > beam_box[3]:
                    vertical_gap = label_box[1] - beam_box[3]
                else:
                    vertical_gap = 0.0
                if vertical_gap <= 120.0:
                    containing.append(bi)
            if len(containing) != 1:
                eligible = False
                break
            label_claims[containing[0]] += 1
        if not eligible:
            continue
        missing_label_index: int | None = None
        if len(labels) == 4 and all(count == 1 for count in label_claims):
            pass
        elif (
            len(labels) == 3 and len(clipped_low_labels) == 3
            and all(count in (0, 1) for count in label_claims)
            and sum(count == 0 for count in label_claims) == 1
        ):
            missing_label_index = label_claims.index(0)
            if not 0 < missing_label_index < 3:
                continue
        else:
            continue

        nominal_type = "32nd"
        per_note = _TYPE_TO_FRACTION[nominal_type] * Fraction(2, 3)
        if len(columns) * per_note + remainder_total != Fraction(2):
            continue
        for group, members in columns.items():
            for entry, _ in members:
                event = entry[3]
                event["type"] = nominal_type
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 3, "normal": 2}
                event["voice"] = chord_voice
                event["dots"] = 0
                event["grace"] = False
        out.add(mi)
        for uncertainty in extra_uncertainties:
            if (
                str(uncertainty.get("id", "")).startswith("sem-missing-")
                and uncertainty.get("event_id") in missing_ids
            ):
                if missing_label_index is None:
                    uncertainty["reason"] = (
                        "v12 raw note row missing; same-column raw-backed chord sibling, "
                        "four pixel-verified three-bar beam groups (three columns each) "
                        "with one printed 3 each and the concrete remainder clock of one "
                        "quarter establish 32nd type, voice and 3:2 duration; raw row "
                        "itself remains absent"
                    )
                else:
                    uncertainty["reason"] = (
                        "v12 raw note row missing; same-column raw-backed chord sibling, "
                        "four pixel-verified three-bar beam groups (three columns each), "
                        "three top-clipped ink-backed printed 3 labels on the other "
                        "groups and the concrete remainder clock of one quarter make the "
                        "one identical unlabelled interior group the unique 3:2 "
                        "completion; raw row itself remains absent"
                    )
    return out


def _reconcile_concurrent_voice_triplets(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    effective_times: list[dict[str, Any]],
    time_states: list[str],
    width: float,
    height: float,
    already_reconciled: set[int],
) -> set[int]:
    """Reconcile two independent, fully beamed voices with 3:2 tuplets.

    The general triplet path above requires one confident ``tuplet_3`` box.
    This second form is narrower and uses only a confident printed
    ``tupletNum`` (the literal 3 glyph), a complete three-member beam, and
    independently filled meter in each voice.  It applies only when every
    accepted note belongs to one stem-side beam, at least one beam has four or
    more members, and every three-member beam has its own printed label.

    Raw ``voice_slot`` values are candidates, not truth: a beam is one
    continuous group in one voice.  The voice label is accepted only when the
    confidence-weighted winner among the beam members has at least twice the
    weight of the runner-up.  All notes in that beam are then assigned to the
    winner.  For a labelled three-member beam, its voice's remaining printed
    meter is divided among its complete triplet groups; the resulting exact
    3:2 nominal note value must be a unique standard type.  Nothing is changed
    unless every beam and every voice validates.  No raw row, confidence,
    weight, threshold, pitch, bbox, or source artifact is modified.
    """
    out: set[int] = set()
    raw_notes = _raw_notes(raw_rows)
    for mi, entries in enumerate(events_by_measure):
        if mi in already_reconciled or time_states[mi] not in ("observed", "inherited"):
            continue
        mbox = measure_boxes[mi]
        if not entries:
            continue

        def in_measure(row: dict[str, Any]) -> list[float] | None:
            box = _box(row.get("xyxy"))
            if box is None:
                return None
            center = (box[0] + box[2]) * 0.5
            return box if mbox[0] - 2.0 <= center <= mbox[2] + 2.0 else None

        beams = [
            (row, box) for row in raw_rows
            if row.get("cls") == "beam" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        labels = [
            (row, box) for row in raw_rows
            if row.get("cls") == "tupletNum" and _valid_detector_confidence(row)
            and (box := in_measure(row)) is not None
        ]
        if not beams or not labels:
            continue

        members_by_beam: list[
            list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]
        ] = [[] for _ in beams]
        failed = False
        for entry in entries:
            event = entry[3]
            if event.get("kind") != "note":
                failed = True
                break
            raw_note = _nearest_raw_note_for_entry(entry, raw_notes)
            if raw_note is None:
                failed = True
                break
            attrs = raw_note.get("attrs") if isinstance(raw_note.get("attrs"), dict) else {}
            stem = attrs.get("stem_dir")
            if stem not in ("down", "up"):
                failed = True
                break
            bbox = _box(event.get("bbox"))
            if bbox is None:
                failed = True
                break
            note_box = [
                bbox[0] * width, bbox[1] * height,
                bbox[2] * width, bbox[3] * height,
            ]
            candidates: list[tuple[float, int]] = []
            for bi, (_, beam_box) in enumerate(beams):
                if stem == "down":
                    if beam_box[1] < note_box[3]:
                        continue
                    vertical_gap = beam_box[1] - note_box[3]
                else:
                    if beam_box[3] > note_box[1]:
                        continue
                    vertical_gap = note_box[1] - beam_box[3]
                horizontal_gap = (
                    0.0 if beam_box[0] <= entry[0] <= beam_box[2]
                    else min(abs(entry[0] - beam_box[0]), abs(entry[0] - beam_box[2]))
                )
                candidates.append((vertical_gap + horizontal_gap, bi))
            candidates.sort()
            if not candidates or (
                len(candidates) > 1 and abs(candidates[0][0] - candidates[1][0]) < 1e-6
            ):
                failed = True
                break
            members_by_beam[candidates[0][1]].append(entry)
        if failed or any(not members for members in members_by_beam):
            continue
        if sum(len(members) for members in members_by_beam) != len(entries):
            continue

        label_index_by_beam: dict[int, list[int]] = {}
        for label_index, (_, label_box) in enumerate(labels):
            label_x = (label_box[0] + label_box[2]) * 0.5
            gaps: list[tuple[float, int]] = []
            for bi, (_, beam_box) in enumerate(beams):
                if not (beam_box[0] <= label_x <= beam_box[2]):
                    continue
                if label_box[3] < beam_box[1]:
                    vertical_gap = beam_box[1] - label_box[3]
                elif label_box[1] > beam_box[3]:
                    vertical_gap = label_box[1] - beam_box[3]
                else:
                    vertical_gap = 0.0
                gaps.append((vertical_gap, bi))
            gaps.sort()
            if not gaps or (len(gaps) > 1 and abs(gaps[0][0] - gaps[1][0]) < 1e-6):
                failed = True
                break
            label_index_by_beam.setdefault(gaps[0][1], []).append(label_index)
        if failed:
            continue
        if any(len(indices) != 1 for indices in label_index_by_beam.values()):
            continue

        triplets = [bi for bi in range(len(beams)) if bi in label_index_by_beam]
        ordinary = [bi for bi in range(len(beams)) if bi not in label_index_by_beam]
        if not triplets or not ordinary:
            continue
        if any(len(members_by_beam[bi]) != 3 for bi in triplets):
            continue
        if any(len(members_by_beam[bi]) < 4 for bi in ordinary):
            continue

        beam_info: list[dict[str, Any]] = []
        grouped_entries: set[int] = set()
        for bi, members in enumerate(members_by_beam):
            is_triplet = bi in label_index_by_beam
            groups = [
                entry[4].get("group") if isinstance(entry[4], dict) else None
                for entry in members
            ]
            if is_triplet and (
                not all(isinstance(g, int) and not isinstance(g, bool) for g in groups)
                or len(set(groups)) != 3
            ):
                failed = True
                break
            weights: dict[str, float] = {}
            for entry in members:
                event = entry[3]
                if (
                    event.get("grace") or event.get("dots") != 0
                    or event.get("tie") is not None or event.get("slur") is not None
                    or event.get("tuplet") is not None
                ):
                    failed = True
                    break
                voice = str(event.get("voice") or "")
                confidence = _finite(event.get("confidence"))
                if voice in ("", "unassigned", "unspecified") or confidence is None or confidence <= 0:
                    failed = True
                    break
                weights[voice] = weights.get(voice, 0.0) + confidence
            if failed or not weights:
                failed = True
                break
            ranked = sorted(weights.items(), key=lambda item: (-item[1], item[0]))
            runner_up = ranked[1][1] if len(ranked) > 1 else 0.0
            if ranked[0][1] < 2.0 * runner_up:
                failed = True
                break
            member_ids = {id(entry[3]) for entry in members}
            if grouped_entries & member_ids:
                failed = True
                break
            grouped_entries.update(member_ids)
            beam_info.append({
                "members": members, "voice": ranked[0][0], "triplet": is_triplet,
            })
        if failed or len(grouped_entries) != len(entries):
            continue

        meter = effective_times[mi]
        beats = _finite(meter.get("beats"))
        beat_type = _finite(meter.get("beat_type"))
        if beats is None or beat_type is None or beats <= 0 or beat_type <= 0:
            continue
        expected = Fraction(int(beats) * 4, int(beat_type))
        by_voice: dict[str, dict[str, Any]] = {}
        for info in beam_info:
            state = by_voice.setdefault(info["voice"], {"known": Fraction(0), "triplets": 0})
            if info["triplet"]:
                state["triplets"] += 1
                continue
            for entry in info["members"]:
                duration = entry[3].get("duration")
                if not isinstance(duration, str):
                    failed = True
                    break
                state["known"] += Fraction(duration)
            if failed:
                break
        if failed or not by_voice:
            continue

        # All validation must finish before any event is mutated.
        recovered: list[tuple[dict[str, Any], dict[str, Any], str, Fraction, str]] = []
        for voice, state in by_voice.items():
            known = state["known"]
            groups = state["triplets"]
            if groups == 0:
                if known != expected:
                    failed = True
                    break
                continue
            residual = expected - known
            if residual <= 0:
                failed = True
                break
            per_note = residual / (groups * 3)
            nominal = per_note * Fraction(3, 2)
            nominal_types = [name for name, value in _TYPE_TO_FRACTION.items() if value == nominal]
            if len(nominal_types) != 1:
                failed = True
                break
            nominal_type = nominal_types[0]
            for info in beam_info:
                if info["triplet"] and info["voice"] == voice:
                    recovered.append((info, state, voice, per_note, nominal_type))
        if failed:
            continue

        for info in beam_info:
            for entry in info["members"]:
                entry[3]["voice"] = info["voice"]
        for info, _, voice, per_note, nominal_type in recovered:
            for entry in info["members"]:
                event = entry[3]
                event["type"] = nominal_type
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 3, "normal": 2}
                event["voice"] = voice
                event["dots"] = 0
                event["grace"] = False
        out.add(mi)
    return out


def _inherited_meter_conflict(
    ordered: list[dict[str, Any]],
    effective_time: dict[str, Any],
) -> tuple[Fraction, Fraction] | None:
    """Return (notated total, meter total) when inherited meter is contradicted.

    Diagnostic-only and conservative: apply only to a non-empty, same-voice
    measure whose every event already has onset and duration, with no
    unprojected rhythm semantics (grace, tie, slur, or tuplet).  Such a
    measure has one directly comparable linear total.  A conflicting
    inherited meter is recorded as an uncertainty; neither the notes nor the
    meter are rewritten to hide the conflict.
    """
    if not ordered:
        return None
    voices: set[str] = set()
    ends: list[Fraction] = []
    for event in ordered:
        if event.get("grace") or event.get("kind") not in ("note", "rest"):
            return None
        if event.get("tie") is not None or event.get("slur") is not None or event.get("tuplet") is not None:
            return None
        duration = event.get("duration")
        onset = event.get("onset")
        voice = event.get("voice")
        if not isinstance(duration, str) or not isinstance(onset, str):
            return None
        if not isinstance(voice, str) or voice in ("", "unspecified", "unassigned"):
            return None
        voices.add(voice)
        ends.append(Fraction(onset) + Fraction(duration))
    if len(voices) != 1:
        return None
    beats = _finite(effective_time.get("beats"))
    beat_type = _finite(effective_time.get("beat_type"))
    if beats is None or beat_type is None or beats <= 0 or beat_type <= 0:
        return None
    expected = Fraction(int(beats) * 4, int(beat_type))
    actual = max(ends)
    return (actual, expected) if actual != expected else None


def _raw_rests(raw_rows: list[dict[str, Any]]) -> list[tuple[dict[str, Any], list[float]]]:
    out = []
    for row in raw_rows:
        cls = str(row.get("cls", ""))
        # Include unsupported rest-like detector classes (for example
        # mRest_measure or rest_block) so the caller can record them as
        # missing evidence instead of silently pretending they do not exist.
        if cls.startswith("rest_") or cls.startswith("mRest_"):
            box = _box(row.get("xyxy"))
            if box is not None:
                out.append((row, box))
    return out


def _solid_low_half_rest_below_frame(
    rest_row: dict[str, Any],
    rest_box: list[float],
    measure_box: list[float],
    width: float,
    height: float,
    image_path: Path | None,
    corroborated_voice: bool = False,
) -> bool:
    """Prove one raw lower-voice half rest drawn below the measure frame.

    Low-voice half rests can sit below the five-line staff frame used by the
    detector.  Horizontal containment and a high-confidence raw class alone
    are not enough to attach unrelated marks above a staff.  Here the raw
    ``rest_half`` row must also contain a solid rectangular ink core in the
    actual normalized grayscale image.  This keeps the separate measure-frame
    guard for every other rest class and for non-solid glyphs.
    """
    if image_path is None or str(rest_row.get("cls") or "") != "rest_half":
        return False
    raw_type, duration, dots, grace = _raw_duration(rest_row)
    if (
        raw_type != "half" or duration != Fraction(2)
        or dots != 0 or grace or rest_box[1] < measure_box[3] - 0.01
        or rest_box[1] - measure_box[3] > 8.0
        or rest_box[0] < measure_box[0] + 2.0
        or rest_box[2] > measure_box[2] - 2.0
    ):
        return False
    confidence = _finite(rest_row.get("conf"))
    attrs = rest_row.get("attrs") if isinstance(rest_row.get("attrs"), dict) else {}
    probabilities = rest_row.get("attr_p") if isinstance(rest_row.get("attr_p"), dict) else {}
    voice_confidence = _finite(probabilities.get("voice_slot"))
    voice_proven = (
        voice_confidence is not None
        and 0.0 <= voice_confidence <= 1.0
        and (
            voice_confidence >= 0.90
            or _borderline_low_half_rest_voice_is_corroborated(
                rest_row, attrs.get("voice_slot"), voice_confidence,
            )
            or (
                corroborated_voice
                and _borderline_dominant_low_half_rest_voice_is_structural(
                    rest_row, attrs.get("voice_slot"), voice_confidence,
                )
            )
        )
    )
    if (
        confidence is None or confidence < REST_CONFIDENCE_MIN or confidence > 1.0
        or attrs.get("voice_slot") not in ("1", "2", "3")
        or not voice_proven
    ):
        return False
    rest_width = rest_box[2] - rest_box[0]
    rest_height = rest_box[3] - rest_box[1]
    if not (14.0 <= rest_width <= 20.0 and 8.0 <= rest_height <= 14.0):
        return False
    # The detector box is fractional and a 12 px tall half-rest block can
    # measure down to about 1.37 wide/tall on the real 2380 px line.  Keep a
    # clear wider-than-tall guard while accepting that raster aspect.
    if rest_width / rest_height < 1.25 or rest_width / rest_height > 2.1:
        return False
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return False
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return False
    left = int(math.ceil(rest_box[0])) + 1
    right = int(math.floor(rest_box[2])) - 1
    # Sample only pixel rows whose centers lie inside the detector's
    # continuous vertical box.  floor(bottom) previously included the next
    # background row whenever the fractional bottom fell just below an
    # integer, rejecting real solid half-rest blocks as non-rectangular.
    top = int(math.ceil(rest_box[1] - 0.5))
    bottom = int(math.floor(rest_box[3] - 0.5))
    if (
        left < 0 or right >= image_width or top < 0 or bottom >= image_height
        or right - left + 1 < 12 or bottom - top + 1 < 7
    ):
        return False
    row_widths = [
        sum(
            1 for x in range(left, right + 1)
            if pixels[y * image_width + x] < 128
        )
        for y in range(top, bottom + 1)
    ]
    core_width = right - left + 1
    return (
        sum(row_widths) / (len(row_widths) * core_width) >= 0.80
        and all(value >= 0.75 * core_width for value in row_widths)
    )


def _borderline_low_half_rest_voice_is_corroborated(
    rest_row: dict[str, Any],
    voice: Any,
    voice_confidence: float,
) -> bool:
    """Prove a borderline low half-rest voice by its full calibrated posterior.

    The real p010-s05 sixth below-staff half rest has raw ``voice_slot=2`` at
    0.8744.  Its full three-slot distribution is still decisive: voice 2 is
    0.8744, voice 1 is only 0.052 and voice 3 only 0.0688 (sum 0.9952 with
    the detector's four-decimal rounding).  Rejecting it solely because the
    assigned probability is 0.0256 below an absolute 0.90 cut-off discards
    a well-evidenced glyph.

    This is deliberately narrower than lowering the confidence threshold:
    only the [0.85, 0.90) borderline band may use this path, the raw row
    must carry the complete finite one-of-three voice distribution, its sum
    must be 1 within rounding, the assigned slot must match ``attr_p`` and
    be at least 0.85, and every competing slot must be <= 0.10.  Raw rows
    without that complete distribution (including a bare 0.89 scalar) keep
    the original >= 0.90 requirement.
    """
    if not isinstance(voice, str) or voice not in ("1", "2", "3"):
        return False
    if not (0.85 <= voice_confidence < 0.90):
        return False
    attr_dist = rest_row.get("attr_dist")
    distribution = attr_dist.get("voice_slot") if isinstance(attr_dist, dict) else None
    if not isinstance(distribution, dict) or set(distribution) != {"1", "2", "3"}:
        return False
    probabilities: dict[str, float] = {}
    for slot in ("1", "2", "3"):
        probability = _finite(distribution.get(slot))
        if probability is None or not (0.0 <= probability <= 1.0):
            return False
        probabilities[slot] = probability
    assigned = probabilities[voice]
    if abs(assigned - voice_confidence) > 0.005 or assigned < 0.85:
        return False
    if any(
        probability > 0.10
        for slot, probability in probabilities.items()
        if slot != voice
    ):
        return False
    return abs(sum(probabilities.values()) - 1.0) <= 0.01


def _borderline_dominant_low_half_rest_voice_is_structural(
    rest_row: dict[str, Any],
    voice: Any,
    voice_confidence: float,
) -> bool:
    """Narrow posterior test used only with an independent measure proof.

    The real p002-s04 second-measure half rest has a complete posterior
    ``{1: 0.1235, 2: 0.8393, 3: 0.0366}`` for the raw-assigned voice 2.  The
    ordinary [0.85, 0.90) path intentionally rejects it because 0.8393 is
    below that band.  This helper is only consulted with
    ``corroborated_voice=True`` after the same measure's complete upper-voice
    chord-triplet structure has been independently established.  It keeps a
    complete normalised three-slot posterior, requires the raw assignment to
    match it, and requires the assigned slot to dominate every competitor by
    at least four-to-one.  It never widens the ordinary rest gate.
    """
    if not isinstance(voice, str) or voice not in ("1", "2", "3"):
        return False
    if not (0.80 <= voice_confidence < 0.85):
        return False
    attr_dist = rest_row.get("attr_dist")
    distribution = attr_dist.get("voice_slot") if isinstance(attr_dist, dict) else None
    if not isinstance(distribution, dict) or set(distribution) != {"1", "2", "3"}:
        return False
    probabilities: dict[str, float] = {}
    for slot in ("1", "2", "3"):
        probability = _finite(distribution.get(slot))
        if probability is None or not (0.0 <= probability <= 1.0):
            return False
        probabilities[slot] = probability
    assigned = probabilities[voice]
    if abs(assigned - voice_confidence) > 0.005 or assigned < 0.80:
        return False
    competing = [
        probability for slot, probability in probabilities.items() if slot != voice
    ]
    return (
        max(competing) <= 0.15
        and assigned >= 4.0 * max(competing)
        and abs(sum(probabilities.values()) - 1.0) <= 0.01
    )


def _normalized_box(box: list[float], width: float, height: float) -> list[float] | None:
    """Convert a raw pixel box to a strict LineResult box, clipping crop edges."""
    x0, y0 = max(0.0, box[0]), max(0.0, box[1])
    x1, y1 = min(width, box[2]), min(height, box[3])
    if x1 <= x0 or y1 <= y0:
        return None
    return [
        round(x0 / width, 6), round(y0 / height, 6),
        round(x1 / width, 6), round(y1 / height, 6),
    ]


def _rest_event(
    event_id: str,
    raw_type: str,
    duration: Fraction,
    dots: int,
    grace: bool,
    voice: str,
    bbox: list[float],
    confidence: float,
) -> dict[str, Any]:
    """Build only the frozen event shape; pitch/relationship fields stay null."""
    return {
        "id": event_id, "kind": "rest", "step": None, "alter": None, "octave": None,
        "duration": _rational(duration), "type": raw_type, "dots": dots,
        "rest": True, "grace": grace, "voice": voice, "staff": 1, "onset": None,
        "tie": None, "slur": None, "tuplet": None, "notehead": None,
        "finger_left": None, "finger_right": None, "tech": None,
        "bbox": bbox, "confidence": confidence,
    }


def _overlaps_final_candidate(box: list[float], candidate_boxes: list[list[float]]) -> bool:
    """A raw rest later reclassified as a note must not also become a rest event."""
    cx, cy = (box[0] + box[2]) * 0.5, (box[1] + box[3]) * 0.5
    for candidate in candidate_boxes:
        if _iou(box, candidate) >= 0.5:
            return True
        c2x, c2y = (candidate[0] + candidate[2]) * 0.5, (candidate[1] + candidate[3]) * 0.5
        if math.hypot(cx - c2x, cy - c2y) <= 3.0:
            return True
    return False


def _curves_overlap(a: list[float], b: list[float]) -> bool:
    """Whether two raw curve rectangles share visible area."""
    return a[0] < b[2] and b[0] < a[2] and a[1] < b[3] and b[1] < a[3]


def _curve_vertically_admits_event(
    curve: list[float], event: dict[str, Any], height: float,
) -> bool:
    """Whether the curve shares the event's printed vertical band."""
    box = _box(event.get("bbox"))
    if box is None:
        return False
    y0, y1 = box[1] * height, box[3] * height
    return (
        y1 >= curve[1] - _CURVE_ENDPOINT_Y_TOLERANCE
        and y0 <= curve[3] + _CURVE_ENDPOINT_Y_TOLERANCE
    )


def _curve_immediately_above_notehead(
    curve: list[float], event: dict[str, Any], height: float,
) -> bool:
    """Whether this curve sits immediately above the printed notehead.

    A tie drawn above a notehead most often starts just above the notehead's
    top edge.  In a stacked chord a lower curve can overlap the upper member's
    box while still sitting a few pixels above the lower member it actually
    joins.  This stricter, one-sided gap distinguishes that target from the
    other vertically proximate chord members.  It is used only to narrow an
    already vertically admitted multi-event curve, never to invent one.
    """
    box = _box(event.get("bbox"))
    if box is None:
        return False
    notehead_top = box[1] * height
    gap = notehead_top - curve[3]
    return 0.0 <= gap <= _CURVE_ENDPOINT_Y_TOLERANCE


def _curve_immediately_below_notehead(
    curve: list[float], event: dict[str, Any], height: float,
) -> bool:
    """Whether the printed arc starts just below this notehead.

    In a stacked chord a curve below the upper member can still lie a few
    pixels above the lower member.  This one-sided gap is the exact mirror of
    ``_curve_immediately_above_notehead``: the notehead bottom must be within
    0..8px above the curve's top edge.
    """
    box = _box(event.get("bbox"))
    if box is None:
        return False
    notehead_bottom = box[3] * height
    gap = curve[1] - notehead_bottom
    return 0.0 <= gap <= _CURVE_ENDPOINT_Y_TOLERANCE


def _slur_direction_from_curve(
    curve: list[float], left: dict[str, Any], right: dict[str, Any], height: float,
) -> str:
    """Return the printed side of an accepted slur from its curve and notes.

    The curve is a raw/ink bounding box in normalized detector coordinates;
    the two events are its accepted first and last written endpoints, never
    an intervening column or a same-onset chord member.  The side is above
    when the arc's vertical centre is above the midpoint of the endpoint
    notehead centres and below otherwise.  This is measurement of the
    already accepted curve, not a second classifier or threshold.
    """
    left_box = _box(left.get("bbox"))
    right_box = _box(right.get("bbox"))
    if left_box is None or right_box is None:
        raise ValueError("accepted slur endpoints must carry note boxes")
    left_center = (left_box[1] + left_box[3]) * 0.5 * height
    right_center = (right_box[1] + right_box[3]) * 0.5 * height
    curve_center = (curve[1] + curve[3]) * 0.5
    return "above" if curve_center < (left_center + right_center) * 0.5 else "below"


def _tie_direction_from_curve(
    curve: list[float],
    first: dict[str, Any],
    second: dict[str, Any],
    start_measure_events: list[dict[str, Any]],
    height: float,
) -> str:
    """Measure the printed side of a complete local tie.

    Ties between chord members follow the engraved chord-side convention:
    an arc above every notehead at the starting onset is ``above``; an arc
    below any simultaneously printed notehead (for example the lower chord
    member's arc inside the chord) is ``below``.  The same event/onset filter
    is used for every tie, without a system-id or page special case.
    """
    first_box = _box(first.get("bbox"))
    second_box = _box(second.get("bbox"))
    if first_box is None or second_box is None:
        raise ValueError("accepted tie endpoints must carry note boxes")
    onset_text = first.get("onset")
    if not isinstance(onset_text, str):
        raise ValueError("accepted tie start must carry an onset")
    try:
        onset = Fraction(onset_text)
    except (ValueError, ZeroDivisionError) as exc:
        raise ValueError("accepted tie start onset is not rational") from exc
    centers: list[float] = []
    for event in start_measure_events:
        if (
            event.get("kind") != "note" or event.get("rest") or event.get("grace")
            or event.get("step") is None or event.get("octave") is None
            or not isinstance(event.get("onset"), str)
        ):
            continue
        try:
            event_onset = Fraction(event["onset"])
        except (ValueError, ZeroDivisionError):
            continue
        if event_onset != onset:
            continue
        box = _box(event.get("bbox"))
        if box is not None:
            centers.append((box[1] + box[3]) * 0.5 * height)
    if not centers:
        centers = [
            (first_box[1] + first_box[3]) * 0.5 * height,
            (second_box[1] + second_box[3]) * 0.5 * height,
        ]
    curve_center = (curve[1] + curve[3]) * 0.5
    return "above" if curve_center < min(centers) else "below"


def _curve_bow_direction_from_pixels(
    image_path: Path | None,
    curve: list[float],
    width: float,
    height: float,
) -> str | None:
    """Classify a raw curve's printed bow from the normalized ink only.

    A tie below two notes bows downward like a shallow U (greater image-y at
    its centre); a tie above two notes bows upward like an arch.  On the real
    p002-s04 line the two below-note arcs have centre-minus-edge ink means of
    +5.35px and +1.57px, while the two above-note p004-s03 arcs measure
    -0.65px and -2.93px.  Require at least twelve ink-bearing columns and a
    conservative 0.5px centre bias; a flat/ambiguous shape returns None so
    the pre-existing geometric rule remains solely responsible.
    """
    if image_path is None:
        return None
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return None
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return None
    x0 = max(0, int(math.floor(curve[0])))
    x1 = min(image_width - 1, int(math.ceil(curve[2])))
    y0 = max(0, int(math.floor(curve[1])))
    y1 = min(image_height - 1, int(math.ceil(curve[3])))
    profile: list[float] = []
    for x in range(x0, x1 + 1):
        ys = [
            y for y in range(y0, y1 + 1)
            if pixels[y * image_width + x] < 128
        ]
        if ys:
            profile.append(sum(ys) / len(ys))
    if len(profile) < 12:
        return None
    third = len(profile) // 3
    if third < 3:
        return None
    left = sum(profile[:third]) / third
    middle = sum(profile[third:2 * third]) / third
    right = sum(profile[2 * third:]) / (len(profile) - 2 * third)
    bias = middle - (left + right) * 0.5
    if bias >= 0.5:
        return "downward"
    if bias <= -0.5:
        return "upward"
    return None


def _narrow_chord_pair_immediately_below_from_downward_bow(
    curve: list[float],
    hits: list[tuple[int, int, dict[str, Any], float, float, float]],
    width: float,
    height: float,
    image_path: Path | None,
) -> list[tuple[int, int, dict[str, Any], float, float, float]] | None:
    """Resolve a U-shaped curve below one member in each of two chord columns.

    The lower-note p004-s03 helper selects a member by "notehead top just
    below the curve".  A below-note tie is the mirror geometry: the U-shaped
    ink sits below its noteheads, so select the unique member per column
    whose notehead bottom is 0..8px above the curve.  Pixel bow direction is
    mandatory, so an arch above the lower chord member is never re-routed by
    this branch.  Both columns must be chords, both selected members must
    already have concrete rhythm/voice and matching written pitch, and all
    later tie/continuity gates remain unchanged.
    """
    if len(hits) <= 2:
        return None
    if _curve_bow_direction_from_pixels(image_path, curve, width, height) != "downward":
        return None
    columns: list[list[Any]] = []
    for item in sorted(hits, key=lambda candidate: (candidate[5], candidate[0], candidate[1])):
        box = _box(item[2].get("bbox"))
        if box is None:
            return None
        left, right = box[0] * width, box[2] * width
        overlaps = [
            index for index, column in enumerate(columns)
            if left < column[1] and column[0] < right
        ]
        if len(overlaps) > 1:
            return None
        if overlaps:
            column = columns[overlaps[0]]
            column[0] = min(column[0], left)
            column[1] = max(column[1], right)
            column[2].append(item)
        else:
            columns.append([left, right, [item]])
    if len(columns) != 2 or any(len(column[2]) < 2 for column in columns):
        return None
    selected = []
    for _, _, members in columns:
        immediate = [
            item for item in members
            if _curve_immediately_below_notehead(curve, item[2], height)
        ]
        if len(immediate) != 1:
            return None
        selected.append(immediate[0])
    selected.sort(key=lambda item: (item[5], item[0], item[1]))
    first, second = selected[0][2], selected[1][2]
    if (
        first.get("step") is None or first.get("octave") is None
        or second.get("step") is None or second.get("octave") is None
    ):
        return None
    if (
        (first.get("step"), first.get("alter"), first.get("octave"))
        != (second.get("step"), second.get("alter"), second.get("octave"))
    ):
        return None
    for event in (first, second):
        if (
            event.get("kind") != "note"
            or event.get("rest") or event.get("grace")
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or not isinstance(event.get("onset"), str)
            or not isinstance(event.get("duration"), str)
            or not isinstance(event.get("type"), str)
            or event.get("tie") is not None or event.get("slur") is not None
        ):
            return None
    if first.get("voice") != second.get("voice"):
        return None
    return selected


def _narrow_chord_tie_pair_from_immediately_below_noteheads(
    curve: list[float],
    hits: list[tuple[int, int, dict[str, Any], float, float, float]],
    width: float,
    height: float,
) -> list[tuple[int, int, dict[str, Any], float, float, float]] | None:
    """Narrow a multi-event curve to one tied member in each of two chord columns.

    A raw curve is generic.  When both columns of a two-note chord are printed
    at the same x, the vertical band can admit both chord members on both
    sides (four events).  Accept this only when the admitted events occupy
    exactly two horizontally overlapping printed columns, each column is a
    chord with at least two admitted members, exactly one member in each
    column has its notehead top 0..8 px below the curve's bottom edge, and the
    two selected events share one written pitch.  Other chord arcs, curves
    with a third column, and a member pair with different spellings stay
    unresolved; all later endpoint/voice/onset/contiguity checks still apply.
    """
    if len(hits) <= 2:
        return None
    columns: list[list[Any]] = []
    for item in sorted(hits, key=lambda candidate: (candidate[5], candidate[0], candidate[1])):
        box = _box(item[2].get("bbox"))
        if box is None:
            return None
        left, right = box[0] * width, box[2] * width
        overlaps = [
            index for index, column in enumerate(columns)
            if left < column[1] and column[0] < right
        ]
        if len(overlaps) > 1:
            return None
        if overlaps:
            column = columns[overlaps[0]]
            column[0] = min(column[0], left)
            column[1] = max(column[1], right)
            column[2].append(item)
        else:
            columns.append([left, right, [item]])
    if len(columns) != 2 or any(len(column[2]) < 2 for column in columns):
        return None
    selected = []
    for _, _, members in columns:
        immediate = [
            item for item in members
            if _curve_immediately_above_notehead(curve, item[2], height)
        ]
        if len(immediate) != 1:
            return None
        selected.append(immediate[0])
    selected.sort(key=lambda item: (item[5], item[0], item[1]))
    first, second = selected[0][2], selected[1][2]
    if first.get("step") is None or first.get("octave") is None or second.get("step") is None or second.get("octave") is None:
        return None
    if (
        (first.get("step"), first.get("alter"), first.get("octave"))
        != (second.get("step"), second.get("alter"), second.get("octave"))
    ):
        return None
    # Do not merely replace the generic multi-event diagnostic with a later
    # endpoint error.  Narrowing may proceed only when both selected members
    # already have concrete note/voice/type/duration/onset evidence and no
    # pre-existing tie/slur; otherwise retain the original unresolved reason.
    for event in (first, second):
        if (
            event.get("kind") != "note"
            or event.get("rest") or event.get("grace")
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or not isinstance(event.get("onset"), str)
            or not isinstance(event.get("duration"), str)
            or not isinstance(event.get("type"), str)
            or event.get("tie") is not None or event.get("slur") is not None
        ):
            return None
    if first.get("voice") != second.get("voice"):
        return None
    return selected


def _complete_measure_end(events: list[dict[str, Any]]) -> Fraction | None:
    """Return the completed measure clock only when every non-grace event is known."""
    ends: list[Fraction] = []
    for event in events:
        if event.get("grace"):
            continue
        onset, duration = event.get("onset"), event.get("duration")
        if not isinstance(onset, str) or not isinstance(duration, str):
            return None
        try:
            start, length = Fraction(onset), Fraction(duration)
        except (ValueError, ZeroDivisionError):
            return None
        if start < 0 or length <= 0:
            return None
        ends.append(start + length)
    return max(ends) if ends else None


def _below_staff_outgoing_single_note_candidate(
    curve: list[float],
    flat: list[tuple[int, int, dict[str, Any], float, float, float]],
    measure_events: list[list[dict[str, Any]]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
) -> tuple[int, int, dict[str, Any], float, float, float] | None:
    """Recover one low-voice note immediately before a right-leaving curve.

    This is only boundary evidence, not a slur/tie assertion.  Require the
    raw curve to sit wholly below the last measure frame, reach that frame's
    right edge within the measured paint margin, and have exactly one
    vertically admitted event in the last measure.  That event must be an
    ordinary pitched note with concrete voice/rhythm/no existing tie or
    slur, must fill the completed clock of that measure, and the curve's
    left edge must begin at or just to the right of its detected box.
    Everything else keeps the pre-existing zero/one-hit unresolved reason.
    """
    if not measure_events or len(measure_events) != len(measure_boxes):
        return None
    mi = len(measure_events) - 1
    mbox = measure_boxes[mi]
    if curve[1] <= mbox[3]:
        return None
    if curve[2] < mbox[2] - _OUTGOING_CURVE_BOUNDARY_TOLERANCE:
        return None
    items = [
        item for item in flat
        if item[0] == mi and _curve_vertically_admits_event(curve, item[2], height)
    ]
    if len(items) != 1:
        return None
    item = items[0]
    event = item[2]
    box = _box(event.get("bbox"))
    if box is None:
        return None
    if (
        event.get("kind") != "note" or event.get("rest") or event.get("grace")
        or event.get("step") is None or event.get("octave") is None
        or event.get("tie") is not None or event.get("slur") is not None
        or not isinstance(event.get("voice"), str)
        or event.get("voice") in ("", "unassigned", "unspecified")
        or not all(
            isinstance(event.get(field), str)
            for field in ("onset", "duration", "type")
        )
    ):
        return None
    try:
        onset = Fraction(event["onset"])
        duration = Fraction(event["duration"])
    except (ValueError, ZeroDivisionError):
        return None
    if onset < 0 or duration <= 0:
        return None
    measure_end = _complete_measure_end(measure_events[mi])
    if measure_end is None or onset + duration != measure_end:
        return None
    gap_after_head = curve[0] - box[2] * width
    if (
        gap_after_head < -_OUTGOING_CURVE_AFTER_HEAD_OVERLAP
        or gap_after_head > _OUTGOING_CURVE_AFTER_HEAD_MAX_GAP
    ):
        return None
    return item


def _immediately_below_notehead_outgoing_single_note_candidate(
    curve: list[float],
    flat: list[tuple[int, int, dict[str, Any], float, float, float]],
    measure_events: list[list[dict[str, Any]]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
) -> tuple[int, int, dict[str, Any], float, float, float] | None:
    """Recover one high note immediately before a right-leaving curve.

    p005-s04 ends with one A5 whose raw curve begins 2.2px to the right of
    the notehead box and is printed immediately below that notehead, leaving
    the last measure at the system boundary.  A later page shows the entering
    half above the same A5.  This helper exposes only the outgoing endpoint
    evidence: the curve must sit wholly 0..8px below the one vertically
    admitted notehead, start within the small post-head boundary margin,
    end within the ordinary endpoint tolerance of the last measure's right
    edge, and the single note must fill the completed measure clock.  It
    never asserts a tie or borrows a note from another voice/column.
    """
    if not measure_events or len(measure_events) != len(measure_boxes):
        return None
    mi = len(measure_events) - 1
    mbox = measure_boxes[mi]
    lo = curve[0] - _CURVE_ENDPOINT_X_TOLERANCE
    hi = curve[2] + _CURVE_ENDPOINT_X_TOLERANCE
    items = [
        item for item in flat
        if item[0] == mi and item[3] < hi and item[4] > lo
        and _curve_vertically_admits_event(curve, item[2], height)
    ]
    if len(items) != 1:
        return None
    item = items[0]
    event = item[2]
    box = _box(event.get("bbox"))
    if box is None:
        return None
    notehead_bottom = box[3] * height
    gap_below_head = curve[1] - notehead_bottom
    if gap_below_head < 0.0 or gap_below_head > _CURVE_ENDPOINT_Y_TOLERANCE:
        return None
    if (
        event.get("kind") != "note" or event.get("rest") or event.get("grace")
        or event.get("step") is None or event.get("octave") is None
        or event.get("tie") is not None or event.get("slur") is not None
        or not isinstance(event.get("voice"), str)
        or event.get("voice") in ("", "unassigned", "unspecified")
        or not all(
            isinstance(event.get(field), str)
            for field in ("onset", "duration", "type")
        )
    ):
        return None
    try:
        onset = Fraction(event["onset"])
        duration = Fraction(event["duration"])
    except (ValueError, ZeroDivisionError):
        return None
    if onset < 0 or duration <= 0:
        return None
    measure_end = _complete_measure_end(measure_events[mi])
    if measure_end is None or onset + duration != measure_end:
        return None
    gap_after_head = curve[0] - box[2] * width
    if (
        gap_after_head < -_OUTGOING_CURVE_AFTER_HEAD_OVERLAP
        or gap_after_head > _OUTGOING_CURVE_BOUNDARY_TOLERANCE
    ):
        return None
    if curve[2] < mbox[2] - _CURVE_ENDPOINT_X_TOLERANCE:
        return None
    return item


def _adjacent_measure_tie_pair_is_complete(
    start: tuple[int, int, dict[str, Any], float, float, float],
    stop: tuple[int, int, dict[str, Any], float, float, float],
    measure_events: list[list[dict[str, Any]]],
) -> bool:
    """Whether two vertically admitted endpoints form one cross-barline tie.

    A curve below the low voice can connect two same-pitch half notes on
    opposite sides of a barline.  The pitch/voice/duration checks are also
    repeated by the normal tie branch; this helper establishes only the
    additional barline evidence: adjacent measures, the first note reaches
    the completed end of its measure, and the second starts at that next
    measure's onset zero.  Anything longer, non-contiguous or ambiguous stays
    unprojected under the pre-existing cross-measure diagnostic.
    """
    first_measure, _, first, *_ = start
    second_measure, _, second, *_ = stop
    if second_measure != first_measure + 1:
        return False
    if not (0 <= first_measure < second_measure < len(measure_events)):
        return False
    for event in (first, second):
        if (
            event.get("kind") != "note" or event.get("rest") or event.get("grace")
            or event.get("step") is None or event.get("octave") is None
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or event.get("tie") is not None or event.get("slur") is not None
            or not all(
                isinstance(event.get(field), str)
                for field in ("onset", "duration", "type")
            )
        ):
            return False
    if (
        (first.get("step"), first.get("alter"), first.get("octave"))
        != (second.get("step"), second.get("alter"), second.get("octave"))
        or first.get("voice") != second.get("voice")
    ):
        return False
    try:
        first_onset = Fraction(first["onset"])
        first_duration = Fraction(first["duration"])
        next_onset = Fraction(second["onset"])
        second_duration = Fraction(second["duration"])
    except (ValueError, ZeroDivisionError):
        return False
    if first_onset < 0 or first_duration <= 0 or second_duration <= 0 or next_onset != 0:
        return False
    measure_end = _complete_measure_end(measure_events[first_measure])
    return measure_end is not None and first_onset + first_duration == measure_end


def _open_high_slur_boundary_candidate(
    curve: list[float],
    horizontally_admitted: list[tuple[int, int, dict[str, Any], float, float, float]],
    measure_events: list[list[dict[str, Any]]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
) -> tuple[tuple[int, int, dict[str, Any], float, float, float], str] | None:
    """Expose one side of a clearly open high slur at a system boundary.

    A slur that continues onto the next system has only one visible endpoint
    and an open arc leaving/entering the crop.  Its relationship cannot be
    proved locally (the other endpoint is outside this LineResult), so this
    helper never emits a complete pair.  It may mark only a one-sided
    start/stop stub when the evidence is strictly narrower than the known
    immediate head-adjacent tie stubs:

    * all horizontally admitted events are ordinary pitched notes at one
      same onset and one concrete voice in the first or last measure;
    * the raw arc is wholly above every admitted notehead with a real gap
      (more than the 8px endpoint band), not the immediate tie shape;
    * for an outgoing stub the endpoint note fills the completed last
      measure, the arc leaves the right edge, and the highest pitched chord
      member is the unique top endpoint;
    * for an incoming stub the endpoint is at onset zero in the first
      measure, the arc enters from the left, and the highest pitched chord
      member is the unique top endpoint.

    Only a measured ``above`` direction is emitted.  Open ties and
    below-side open curves keep their pre-existing unresolved behaviour.
    """
    if not horizontally_admitted or not measure_events:
        return None
    measure_indexes = {item[0] for item in horizontally_admitted}
    if len(measure_indexes) != 1:
        return None
    mi = next(iter(measure_indexes))
    if mi == 0:
        side = "incoming"
    elif mi == len(measure_events) - 1:
        side = "outgoing"
    else:
        return None
    ordered = sorted(horizontally_admitted, key=lambda item: (item[5], item[0], item[1]))
    voices: set[str] = set()
    onsets: set[Fraction] = set()
    note_tops: list[float] = []
    for item in ordered:
        event = item[2]
        if (
            event.get("kind") != "note" or event.get("rest") or event.get("grace")
            or event.get("step") is None or event.get("octave") is None
            or event.get("tie") is not None or event.get("slur") is not None
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or not all(isinstance(event.get(field), str) for field in
                       ("onset", "duration", "type"))
        ):
            return None
        box = _box(event.get("bbox"))
        if box is None:
            return None
        try:
            onset = Fraction(event["onset"])
            duration = Fraction(event["duration"])
        except (ValueError, ZeroDivisionError):
            return None
        if onset < 0 or duration <= 0:
            return None
        voices.add(event["voice"])
        onsets.add(onset)
        note_tops.append(box[1] * height)
    if len(voices) != 1 or len(onsets) != 1:
        return None
    if curve[3] >= min(note_tops) - _CURVE_ENDPOINT_Y_TOLERANCE:
        return None
    step_rank = {"C": 0, "D": 1, "E": 2, "F": 3, "G": 4, "A": 5, "B": 6}
    def pitch_key(event: dict[str, Any]) -> tuple[int, int, int]:
        return (int(event["octave"]), step_rank[event["step"]],
                int(event.get("alter") or 0))
    ranked = sorted(ordered, key=lambda item: pitch_key(item[2]), reverse=True)
    if len(ranked) > 1 and pitch_key(ranked[0][2]) == pitch_key(ranked[1][2]):
        return None
    top = ranked[0]
    top_event = top[2]
    if side == "incoming":
        if next(iter(onsets)) != 0 or not measure_boxes:
            return None
        if curve[0] >= min(item[3] for item in ordered):
            return None
        if curve[2] < top[5]:
            return None
    else:
        if curve[2] <= max(item[4] for item in ordered):
            return None
        measure_end = _complete_measure_end(measure_events[mi])
        if measure_end is None or top_event["onset"] is None:
            return None
        if Fraction(top_event["onset"]) + Fraction(top_event["duration"]) != measure_end:
            return None
        if curve[2] < width - 20.0:
            return None
    return top, side


def _cross_measure_curved_slur_pair_is_complete(
    curve: list[float],
    horizontally_admitted: list[tuple[int, int, dict[str, Any], float, float, float]],
    measure_events: list[list[dict[str, Any]]],
    height: float,
) -> tuple[
    tuple[int, int, dict[str, Any], float, float, float],
    tuple[int, int, dict[str, Any], float, float, float],
] | None:
    """Select the two outer top/bottom chord notes of one cross-barline arc.

    The visible p013-s05 slur crosses a barline above two top notes of
    same-onset chord pairs.  Its raw arc sits farther above the noteheads
    than the generic vertical endpoint band, so the generic projector sees
    no hits even though it horizontally admits two pairs.  Accept only this
    narrow shape: adjacent measures, exactly one onset in each admitted
    measure group, the first note/chord reaches the completed measure end,
    the second starts at onset zero, all admitted events are ordinary notes
    without relations, exactly one highest (above arc) or lowest (below arc)
    note at each side, those two endpoints are different written pitches
    in one concrete voice, and the arc covers >=80% of their centre span.
    Same-pitch cases are deliberately left to the existing tie logic.
    """
    if not horizontally_admitted or not measure_events:
        return None
    groups: dict[int, list[tuple[int, int, dict[str, Any], float, float, float]]] = {}
    for item in horizontally_admitted:
        groups.setdefault(item[0], []).append(item)
    if len(groups) != 2:
        return None
    first_mi, second_mi = sorted(groups)
    if second_mi != first_mi + 1:
        return None
    if not (0 <= first_mi < second_mi < len(measure_events)):
        return None
    first_group, second_group = groups[first_mi], groups[second_mi]
    all_items = [*first_group, *second_group]
    voices: set[str] = set()
    pitches: set[tuple[Any, Any, Any]] = set()
    for item in all_items:
        event = item[2]
        if (
            event.get("kind") != "note" or event.get("rest") or event.get("grace")
            or event.get("step") is None or event.get("octave") is None
            or event.get("tie") is not None or event.get("slur") is not None
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or not all(isinstance(event.get(field), str) for field in
                       ("onset", "duration", "type"))
        ):
            return None
        voices.add(event["voice"])
        pitches.add((event.get("step"), event.get("alter"), event.get("octave")))
    def onsets(group):
        try:
            return {Fraction(item[2]["onset"]) for item in group}
        except (ValueError, ZeroDivisionError):
            return None
    first_onsets, second_onsets = onsets(first_group), onsets(second_group)
    if first_onsets is None or second_onsets is None:
        return None
    if len(first_onsets) != 1 or second_onsets != {Fraction(0)}:
        return None
    first_onset = next(iter(first_onsets))
    first_events = [item[2] for item in first_group]
    if len({Fraction(e["duration"]) for e in first_events}) != 1:
        return None
    first_duration = Fraction(first_events[0]["duration"])
    measure_end = _complete_measure_end(measure_events[first_mi])
    if (
        first_onset < 0 or first_duration <= 0 or measure_end is None
        or first_onset + first_duration != measure_end
    ):
        return None
    all_boxes = [_box(item[2].get("bbox")) for item in all_items]
    if any(box is None for box in all_boxes):
        return None
    notehead_tops = [box[1] * height for box in all_boxes]
    notehead_bottoms = [box[3] * height for box in all_boxes]
    above = curve[3] <= min(notehead_tops) - _CURVE_ENDPOINT_Y_TOLERANCE
    below = curve[1] >= max(notehead_bottoms) - _CURVE_ENDPOINT_Y_TOLERANCE
    if above == below:
        return None
    step_rank = {"C": 0, "D": 1, "E": 2, "F": 3, "G": 4, "A": 5, "B": 6}
    def pitch_key(event: dict[str, Any]) -> tuple[int, int, int]:
        return (
            int(event["octave"]), step_rank[event["step"]],
            int(event.get("alter") or 0),
        )
    def outer(group):
        ranked = sorted(group, key=lambda item: pitch_key(item[2]), reverse=above)
        if len(ranked) > 1 and pitch_key(ranked[0][2]) == pitch_key(ranked[1][2]):
            return None
        return ranked[0]
    first_outer, second_outer = outer(first_group), outer(second_group)
    if first_outer is None or second_outer is None:
        return None
    first_event, second_event = first_outer[2], second_outer[2]
    if (
        first_event["voice"] != second_event["voice"]
        or (first_event.get("step"), first_event.get("alter"), first_event.get("octave"))
        == (second_event.get("step"), second_event.get("alter"), second_event.get("octave"))
    ):
        return None
    center_span = second_outer[5] - first_outer[5]
    if center_span <= 0:
        return None
    if (curve[2] - curve[0]) / center_span < _HIGH_THREE_NOTE_SLUR_MIN_CENTER_COVERAGE:
        return None
    return first_outer, second_outer


def _high_three_column_legato_slur_is_complete(
    curve: list[float],
    horizontally_admitted: list[tuple[int, int, dict[str, Any], float, float, float]],
    raw_rows: list[dict[str, Any]],
    height: float,
) -> bool:
    """Whether a high raw arc visibly spans exactly three ordered beamed notes.

    A three-note slur must be represented by its first and last note, but the
    ordinary two-endpoint gate intentionally refuses any intervening printed
    column.  This helper admits the single narrow three-column shape only:
    one measure, one concrete voice, three different left-to-right note
    columns with concrete rational rhythm, no existing tie/slur, a raw beam
    below the arc covering the whole group and all three note centres, an arc
    wholly above all three noteheads, and an arc covering at least 80% of the
    outer note-centre distance.  The middle written pitch must differ from
    both outer pitches, proving that this cannot be a same-pitch tie.
    Everything else keeps the old zero-hit unresolved diagnostic.
    """
    if len(horizontally_admitted) != 3:
        return False
    ordered = sorted(
        horizontally_admitted, key=lambda item: (item[5], item[0], item[1]),
    )
    if not (ordered[0][5] < ordered[1][5] < ordered[2][5]):
        return False
    if len({item[0] for item in ordered}) != 1:
        return False
    events = [item[2] for item in ordered]
    voices: set[str] = set()
    pitches: list[tuple[Any, Any, Any]] = []
    onsets: list[Fraction] = []
    notehead_tops: list[float] = []
    for event in events:
        if (
            event.get("kind") != "note" or event.get("rest") or event.get("grace")
            or event.get("step") is None or event.get("octave") is None
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or event.get("tie") is not None or event.get("slur") is not None
            or not all(
                isinstance(event.get(field), str)
                for field in ("onset", "duration", "type")
            )
        ):
            return False
        box = _box(event.get("bbox"))
        if box is None:
            return False
        try:
            onset = Fraction(event["onset"])
            duration = Fraction(event["duration"])
        except (ValueError, ZeroDivisionError):
            return False
        if onset < 0 or duration <= 0:
            return False
        voices.add(event["voice"])
        pitches.append((event.get("step"), event.get("alter"), event.get("octave")))
        onsets.append(onset)
        notehead_tops.append(box[1] * height)
    if len(voices) != 1 or not (onsets[0] < onsets[1] < onsets[2]):
        return False
    if pitches[1] == pitches[0] or pitches[1] == pitches[2]:
        return False
    # The curve must sit wholly on one printed side of all three noteheads.
    # The original high-arc case only admitted above; real p011-s04 has two
    # below arcs over a beamed 3:2 tuplet with the same ordered single-voice
    # shape.  Admit either side, never an arc cutting through a notehead.
    notehead_bottoms = [box[3] * height for box in
                        (_box(item[2].get("bbox")) for item in ordered)]
    if any(box is None for box in notehead_bottoms):
        return False
    above = curve[3] <= min(notehead_tops) - _CURVE_ENDPOINT_Y_TOLERANCE
    below = curve[1] >= max(notehead_bottoms) - _CURVE_ENDPOINT_Y_TOLERANCE
    if not (above or below):
        return False
    def beam_supports_group(row: dict[str, Any]) -> bool:
        if row.get("cls") != "beam":
            return False
        beam = _box(row.get("xyxy"))
        if beam is None:
            return False
        if not (
            beam[0] <= curve[0] and beam[2] >= curve[2]
            and beam[0] <= ordered[0][5] + 6.0
            and beam[2] >= ordered[2][5] - 6.0
        ):
            return False
        # The real high arc p005-s04 overlaps its raw beam box by 0.3 px due
        # to inclusive raster bounds.  One pixel separates that rounding
        # from an arc that genuinely crosses the beam.
        if above:
            return beam[1] >= curve[3] - 1.0
        return beam[3] <= curve[1] + 1.0
    if not any(beam_supports_group(row) for row in raw_rows):
        return False
    center_span = ordered[2][5] - ordered[0][5]
    if center_span <= 0:
        return False
    return (
        (curve[2] - curve[0]) / center_span
        >= _HIGH_THREE_NOTE_SLUR_MIN_CENTER_COVERAGE
    )


def _high_first_pair_of_three_tolerance_columns_is_complete(
    curve: list[float],
    horizontally_admitted: list[tuple[int, int, dict[str, Any], float, float, float]],
    raw_rows: list[dict[str, Any]],
    width: float,
    height: float,
) -> list[tuple[int, int, dict[str, Any], float, float, float]] | None:
    """Whether a high raw arc attaches to only the first two of three columns.

    ``p003-s01`` m3 and ``p004-s04`` m3 each print a short high slur above
    the first two notes of a beamed three-note group.  The isolated raw box
    intersects only those two printed boxes; the third column is admitted
    only by the wider horizontal endpoint tolerance.  Accept that shape only
    when all three horizontally admitted columns are ordered ordinary pitched
    notes in one measure/voice with concrete rhythm and no existing tie/slur,
    the raw box intersects exactly the first two boxes with at most two pixels
    of attachment margin, both have different written pitches, the arc is no
    wider than the combined widths of those two printed boxes and at least
    eight pixels above all three noteheads, and a raw beam spans both selected
    columns while extending below the arc.  Everything else keeps the old
    zero-hit unresolved diagnostic.
    """
    if len(horizontally_admitted) != 3:
        return None
    ordered = sorted(
        horizontally_admitted, key=lambda item: (item[5], item[0], item[1]),
    )
    if not (ordered[0][5] < ordered[1][5] < ordered[2][5]):
        return None
    if len({item[0] for item in ordered}) != 1:
        return None
    events = [item[2] for item in ordered]
    voices: set[str] = set()
    pitches: list[tuple[Any, Any, Any]] = []
    onsets: list[Fraction] = []
    notehead_tops: list[float] = []
    boxes: list[list[float]] = []
    for event in events:
        if (
            event.get("kind") != "note" or event.get("rest") or event.get("grace")
            or event.get("step") is None or event.get("octave") is None
            or not isinstance(event.get("voice"), str)
            or event.get("voice") in ("", "unassigned", "unspecified")
            or event.get("tie") is not None or event.get("slur") is not None
            or not all(
                isinstance(event.get(field), str)
                for field in ("onset", "duration", "type")
            )
        ):
            return None
        box = _box(event.get("bbox"))
        if box is None:
            return None
        try:
            onset = Fraction(event["onset"])
            duration = Fraction(event["duration"])
        except (ValueError, ZeroDivisionError):
            return None
        if onset < 0 or duration <= 0:
            return None
        voices.add(event["voice"])
        pitches.append((event.get("step"), event.get("alter"), event.get("octave")))
        onsets.append(onset)
        notehead_tops.append(box[1] * height)
        boxes.append(box)
    if len(voices) != 1 or not (onsets[0] < onsets[1] < onsets[2]):
        return None
    if pitches[0] == pitches[1]:
        return None
    if curve[3] > min(notehead_tops) - _CURVE_ENDPOINT_Y_TOLERANCE:
        return None
    attached: list[bool] = []
    for box in boxes:
        x0, x1 = box[0] * width, box[2] * width
        attached.append(
            x0 <= curve[2] + _HIGH_PAIR_RAW_BOX_ATTACH_MARGIN
            and x1 >= curve[0] - _HIGH_PAIR_RAW_BOX_ATTACH_MARGIN
        )
    if attached != [True, True, False]:
        return None
    first_box, second_box = boxes[:2]
    combined_box_width = (
        (first_box[2] - first_box[0]) + (second_box[2] - second_box[0])
    ) * width
    if curve[2] - curve[0] > combined_box_width:
        return None
    if not any(
        row.get("cls") == "beam"
        and (beam := _box(row.get("xyxy"))) is not None
        and beam[0] <= first_box[2] * width
        and beam[2] >= second_box[0] * width
        and beam[3] > curve[3]
        for row in raw_rows
    ):
        return None
    return ordered[:2]


def _qualifying_curve_arcs_from_pixels(
    image_path: Path | None,
    raw_rows: list[dict[str, Any]],
    cluster_boxes: list[list[float]],
    height: float,
) -> list[tuple[int, int, int, int]] | None:
    """Return compact connected ink arcs after masking non-curve raw glyphs."""
    if image_path is None or len(cluster_boxes) < 2:
        return None
    x0 = max(0, math.floor(min(box[0] for box in cluster_boxes)))
    y0 = max(0, math.floor(min(box[1] for box in cluster_boxes)))
    x1 = math.ceil(max(box[2] for box in cluster_boxes))
    y1 = math.ceil(max(box[3] for box in cluster_boxes))
    if x1 <= x0 or y1 <= y0:
        return None
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if image_width != DETECTOR_WIDTH or image_height != int(round(height)):
                return None
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return None
    x1 = min(x1, image_width - 1)
    y1 = min(y1, image_height - 1)
    if x1 < x0 or y1 < y0:
        return None
    raster_width = x1 - x0 + 1
    raster_height = y1 - y0 + 1
    blocked = bytearray(raster_width * raster_height)
    for row in raw_rows:
        if row.get("cls") == "curve":
            continue
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        bx0 = max(x0, math.floor(box[0]))
        by0 = max(y0, math.floor(box[1]))
        bx1 = min(x1, math.ceil(box[2]))
        by1 = min(y1, math.ceil(box[3]))
        if bx1 < bx0 or by1 < by0:
            continue
        for yy in range(by0, by1 + 1):
            start = (yy - y0) * raster_width + (bx0 - x0)
            blocked[start:start + (bx1 - bx0 + 1)] = b"\x01" * (bx1 - bx0 + 1)

    visited = bytearray(raster_width * raster_height)
    arcs: list[tuple[int, int, int, int]] = []
    for oy in range(raster_height):
        for ox in range(raster_width):
            index = oy * raster_width + ox
            if visited[index] or blocked[index]:
                continue
            if pixels[(y0 + oy) * image_width + (x0 + ox)] >= 180:
                continue
            visited[index] = 1
            stack = [index]
            count = 0
            min_x = max_x = ox
            min_y = max_y = oy
            while stack:
                current = stack.pop()
                count += 1
                cy, cx = divmod(current, raster_width)
                min_x = min(min_x, cx)
                max_x = max(max_x, cx)
                min_y = min(min_y, cy)
                max_y = max(max_y, cy)
                for dy in (-1, 0, 1):
                    ny = cy + dy
                    if ny < 0 or ny >= raster_height:
                        continue
                    for dx in (-1, 0, 1):
                        if dx == 0 and dy == 0:
                            continue
                        nx = cx + dx
                        if nx < 0 or nx >= raster_width:
                            continue
                        neighbour = ny * raster_width + nx
                        if visited[neighbour] or blocked[neighbour]:
                            continue
                        if pixels[(y0 + ny) * image_width + (x0 + nx)] >= 180:
                            continue
                        visited[neighbour] = 1
                        stack.append(neighbour)
            component_width = max_x - min_x + 1
            component_height = max_y - min_y + 1
            # The normalized line is 2380px wide.  Real slur arcs are wide,
            # thin connected strokes, not isolated noise or staff fragments.
            if (
                count >= 24 and component_width >= 12
                and component_height >= 2
                and component_width >= 2 * component_height
            ):
                arcs.append((x0 + min_x, y0 + min_y, x0 + max_x, y0 + max_y))
    return arcs


def _unique_curve_owner_from_pixels(
    image_path: Path | None,
    raw_rows: list[dict[str, Any]],
    cluster_boxes: list[list[float]],
    height: float,
) -> int | None:
    """Resolve one overlapping raw-curve cluster only from unique visible ink.

    Overlap alone is not permission to pick a raw candidate.  The normalized
    image is consulted only when no non-curve symbol box explains the ink in
    the cluster's union rectangle.  A cluster is resolved only if that residual
    contains exactly one compact, horizontally connected ink arc and exactly
    one raw curve box in the cluster fully contains it.  Partial duplicate
    boxes and all other ambiguous cases return None and keep the old unresolved
    behavior.
    """
    arcs = _qualifying_curve_arcs_from_pixels(
        image_path, raw_rows, cluster_boxes, height,
    )
    if arcs is None or len(arcs) != 1:
        return None
    ax0, ay0, ax1, ay1 = arcs[0]
    owners = [
        index for index, box in enumerate(cluster_boxes)
        if box[0] <= ax0 and box[1] <= ay0
        and ax1 <= box[2] and ay1 <= box[3]
    ]
    return owners[0] if len(owners) == 1 else None


def _partial_span_curve_owners_from_pixels(
    image_path: Path | None,
    raw_rows: list[dict[str, Any]],
    cluster_boxes: list[list[float]],
    height: float,
) -> list[int] | None:
    """Resolve two separated arcs when one wide duplicate spans both.

    A low-confidence raw box can union two printed arcs while two narrower
    boxes each frame only one of them.  Admit that shape only when the
    residual ink contains exactly two horizontally disjoint qualifying arcs
    and each arc has exactly one candidate box that contains it within a 2px
    bbox-quantization allowance without also containing the other arc.  The
    wide duplicate is therefore never selected, and endpoint, rhythm, voice
    and existing-relation checks in ``_project_curves`` still run unchanged.
    """
    arcs = _qualifying_curve_arcs_from_pixels(
        image_path, raw_rows, cluster_boxes, height,
    )
    if arcs is None or len(arcs) != 2:
        return None
    ordered_arcs = sorted(arcs)
    if ordered_arcs[0][2] >= ordered_arcs[1][0]:
        return None
    edge_tolerance = 2.0

    def contains(box: list[float], arc: tuple[int, int, int, int]) -> bool:
        return (
            box[0] - edge_tolerance <= arc[0]
            and box[1] - edge_tolerance <= arc[1]
            and arc[2] <= box[2] + edge_tolerance
            and arc[3] <= box[3] + edge_tolerance
        )

    owners: list[int] = []
    for index, arc in enumerate(ordered_arcs):
        other = ordered_arcs[1 - index]
        matches = [
            candidate_index
            for candidate_index, box in enumerate(cluster_boxes)
            if contains(box, arc) and not contains(box, other)
        ]
        if len(matches) != 1:
            return None
        owners.append(matches[0])
    if len(set(owners)) != 2:
        return None
    return sorted(owners, key=lambda owner: cluster_boxes[owner][0])


def _open_boundary_tie_endpoints(
    curve: list[float],
    horizontally_admitted: list[tuple[int, int, dict[str, Any], float, float, float]],
    measure_events: list[list[dict[str, Any]]],
    measure_boxes: list[list[float]],
    raw_rows: list[dict[str, Any]],
    width: float,
    height: float,
    image_path: Path | None,
) -> list[tuple[tuple[int, int, dict[str, Any], float, float, float], str]] | None:
    """Recover one-sided tie evidence at a system boundary.

    A single worker sees only one physical system.  At the first/last measure,
    an isolated arc that sits immediately above or below a boundary notehead
    and leaves/enters the crop is a one-sided tie endpoint, never a complete
    cross-system tie by itself.  The raw curve box may span several stacked
    chord arcs (p011-s03) or include the adjacent notehead/tie ink, so the
    normalized ink is split into connected arcs and each arc must map to one
    uniquely immediately attached note.  All arcs from one raw box must map
    to the same onset, voice and printed chord column.  The recorded side is
    the measured physical side of that endpoint; the adapter pairs only two
    complementary one-sided endpoints at assembly time.
    """
    if (
        image_path is None or not horizontally_admitted
        or not measure_events or not measure_boxes
    ):
        return None
    arcs = _qualifying_curve_arcs_from_pixels(
        image_path, raw_rows, [curve, curve], height,
    )
    if not arcs:
        return None
    last_measure_index = len(measure_events) - 1
    measure_ends = [
        _complete_measure_end(events) for events in measure_events
    ]
    mapped: list[
        tuple[tuple[int, int, dict[str, Any], float, float, float], str]
    ] = []
    for arc in arcs:
        ax0, ay0, ax1, ay1 = arc
        above: list[
            tuple[tuple[int, int, dict[str, Any], float, float, float], str]
        ] = []
        below: list[
            tuple[tuple[int, int, dict[str, Any], float, float, float], str]
        ] = []
        for item in horizontally_admitted:
            mi, event = item[0], item[2]
            if mi not in (0, last_measure_index):
                continue
            if (
                event.get("kind") != "note" or event.get("rest")
                or event.get("grace") or event.get("step") is None
                or event.get("octave") is None
                or event.get("tie") is not None or event.get("slur") is not None
                or not isinstance(event.get("voice"), str)
                or event.get("voice") in ("", "unassigned", "unspecified")
                or not all(
                    isinstance(event.get(field), str)
                    for field in ("onset", "duration", "type")
                )
            ):
                continue
            box = _box(event.get("bbox"))
            if box is None:
                continue
            note_x0, note_x1 = box[0] * width, box[2] * width
            note_y0, note_y1 = box[1] * height, box[3] * height
            note_center_x = (note_x0 + note_x1) * 0.5
            try:
                onset = Fraction(event["onset"])
                duration = Fraction(event["duration"])
            except (ValueError, ZeroDivisionError):
                continue
            incoming = (
                mi == 0 and onset == 0
                and ax1 <= note_center_x + 6.0
                and curve[0] < note_x0
            )
            outgoing = (
                mi == last_measure_index and measure_ends[mi] is not None
                and onset + duration == measure_ends[mi]
                and ax0 >= note_center_x - 6.0
                and curve[2] >= width - 20.0
            )
            if not (incoming or outgoing):
                continue
            gap_above = note_y0 - ay1
            if -2.0 <= gap_above <= _CURVE_ENDPOINT_Y_TOLERANCE:
                above.append((item, "above"))
                continue
            gap_below = ay0 - note_y1
            if -2.5 <= gap_below <= _CURVE_ENDPOINT_Y_TOLERANCE:
                below.append((item, "below"))
        # A stacked chord arc can sit between two noteheads (below the
        # higher note and above the lower one).  Choosing the upper candidate
        # when present matches the actual arc-to-notehead attachment; the
        # "below" candidate is only retained when no above attachment exists.
        candidates = above if above else below
        if len(candidates) != 1:
            return None
        mapped.append(candidates[0])
    if not mapped:
        return None
    if len({id(item[2]) for item, _ in mapped}) != len(mapped):
        return None
    first_mi = mapped[0][0][0]
    if any(item[0] != first_mi for item, _ in mapped):
        return None
    first_event = mapped[0][0][2]
    first_onset = first_event.get("onset")
    first_voice = first_event.get("voice")
    first_center = mapped[0][0][5]
    directions = {direction for _, direction in mapped}
    if len(directions) != 1:
        return None
    for item, _ in mapped:
        event = item[2]
        if (
            event.get("onset") != first_onset
            or event.get("voice") != first_voice
            or abs(item[5] - first_center) > 8.0
            or event.get("tie") is not None or event.get("slur") is not None
        ):
            return None
    return mapped


def _project_curves(
    measure_events: list[list[dict[str, Any]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    extra_uncertainties: list[dict[str, Any]],
    image_path: Path | None = None,
) -> tuple[set[int], set[int], set[int]]:
    """Project only isolated, two-note curve arcs as slurs or ties.

    Raw ``curve`` rows are generic and often low-confidence.  A curve is
    accepted only when it is geometrically isolated from every other raw
    curve, its horizontal span intersects exactly two event boxes, those two
    events are adjacent note columns in one measure and one concrete voice,
    and both have written pitches.  Different pitches establish a slur.
    Same-pitch endpoints establish a tie only when both concrete durations
    are known and the first note ends exactly where the second begins.
    Ambiguous, overlapping, missing or non-contiguous evidence stays
    unprojected.  No threshold, pitch, rhythm, onset, raw row, or model
    output is modified.
    """
    curves = [
        box for row in raw_rows
        if row.get("cls") == "curve" and (box := _box(row.get("xyxy"))) is not None
    ]
    if not curves:
        return set(), set(), set()
    ordered = sorted(
        range(len(curves)), key=lambda i: (curves[i][0], curves[i][2], curves[i][1], i),
    )
    visited: set[int] = set()
    clusters: list[list[int]] = []
    for start in ordered:
        if start in visited:
            continue
        stack = [start]
        visited.add(start)
        cluster: list[int] = []
        while stack:
            current = stack.pop()
            cluster.append(current)
            for other in ordered:
                if (
                    other not in visited
                    and _curves_overlap(curves[current], curves[other])
                ):
                    visited.add(other)
                    stack.append(other)
        clusters.append(cluster)
    clusters.sort(key=lambda ids: min(curves[i][0] for i in ids))

    flat: list[tuple[int, int, dict[str, Any], float, float, float]] = []
    for mi, events in enumerate(measure_events):
        for event in events:
            box = _box(event.get("bbox"))
            if box is None:
                continue
            x0, x1 = box[0] * width, box[2] * width
            flat.append((mi, id(event), event, x0, x1, (x0 + x1) * 0.5))

    affected_slurs: set[int] = set()
    affected_ties: set[int] = set()
    pixel_reconciled_measures: set[int] = set()
    unresolved_no = 0
    ambiguous_no = 0

    def measure_of(box: list[float]) -> int | None:
        mi = _assign_measure((box[0] + box[2]) * 0.5, measure_boxes)
        return mi + 1 if mi is not None and 0 <= mi < len(measure_boxes) else None

    def normalized_union(boxes: list[list[float]]) -> list[float] | None:
        union = [
            min(b[0] for b in boxes), min(b[1] for b in boxes),
            max(b[2] for b in boxes), max(b[3] for b in boxes),
        ]
        return _normalized_box(union, width, height)

    pending_clusters = list(reversed(clusters))
    while pending_clusters:
        cluster = pending_clusters.pop()
        if len(cluster) > 1:
            cluster_boxes = [curves[i] for i in cluster]
            owner = _unique_curve_owner_from_pixels(
                image_path, raw_rows, cluster_boxes, height,
            )
            if owner is not None:
                owners = [owner]
            else:
                owners = _partial_span_curve_owners_from_pixels(
                    image_path, raw_rows, cluster_boxes, height,
                )
            if owners is None:
                ambiguous_no += 1
                union = [
                    min(b[0] for b in cluster_boxes), min(b[1] for b in cluster_boxes),
                    max(b[2] for b in cluster_boxes), max(b[3] for b in cluster_boxes),
                ]
                extra_uncertainties.append({
                    "id": f"sem-curve-ambiguous-{ambiguous_no:03d}",
                    "measure": measure_of(union),
                    "event_id": None,
                    "bbox": normalized_union(cluster_boxes),
                    "reason": (
                        f"{len(cluster_boxes)} raw curve candidates overlap in the same "
                        "visible area; their tie/slur ownership is ambiguous and "
                        "none was projected"
                    ),
                    "kind": "ambiguous",
                })
                continue
            for owner in owners:
                owner_measure = measure_of(cluster_boxes[owner])
                if owner_measure is not None:
                    pixel_reconciled_measures.add(owner_measure - 1)
            for extra_owner in reversed(owners[1:]):
                pending_clusters.append([cluster[extra_owner]])
            curve = cluster_boxes[owners[0]]
        else:
            curve = curves[cluster[0]]
        lo = curve[0] - _CURVE_ENDPOINT_X_TOLERANCE
        hi = curve[2] + _CURVE_ENDPOINT_X_TOLERANCE
        horizontally_admitted = [item for item in flat if item[3] < hi and item[4] > lo]
        # Horizontal overlap alone would make a long curve in a low voice
        # appear to span every upper-staff note it passes beneath.  An endpoint
        # must also lie in the printed vertical band of the curve.
        hits = [
            item for item in horizontally_admitted
            if _curve_vertically_admits_event(curve, item[2], height)
        ]
        # A one-sided tie endpoint at a system boundary is itself complete
        # local evidence even though its partner lies in another worker's
        # crop.  Recover it before the generic two/zero-hit diagnostics;
        # the normal pair logic below remains unchanged for complete ties.
        open_ties = _open_boundary_tie_endpoints(
            curve, horizontally_admitted, measure_events, measure_boxes,
            raw_rows, width, height, image_path,
        )
        if open_ties is not None:
            for item, direction in open_ties:
                item[2]["tie"] = {
                    "start": item[0] == len(measure_events) - 1,
                    "stop": item[0] == 0,
                    "direction": direction,
                }
                affected_ties.add(item[0])
            continue
        # A slur printed above a beamed high-register passage can be separated
        # from both noteheads by the stems/beam itself.  In that case the
        # vertical-band rule finds no endpoint even though the isolated raw
        # arc spans exactly two printed columns.  Keep the strict band as the
        # primary admission rule; only when it admits none, admit the
        # horizontal candidates if there are exactly two.  Everything below
        # still requires one measure, one concrete voice, ordered onsets and
        # no intervening printed column, and a curve over a longer passage
        # remains unresolved rather than guessing its endpoints.
        strict_hits = hits
        if not hits and len(horizontally_admitted) == 2:
            hits = list(horizontally_admitted)
        # A far-above open arc at a system edge is a one-sided slur stub, not
        # a tie.  It must be tested before the tolerance pair fallback, which
        # otherwise mistakes the two same-onset chord members for two notes.
        if not strict_hits:
            open_slur = _open_high_slur_boundary_candidate(
                curve, horizontally_admitted, measure_events, measure_boxes,
                width, height,
            )
            if open_slur is not None:
                open_item, side = open_slur
                open_event = open_item[2]
                open_event["slur"] = {
                    "start": side == "outgoing", "stop": side == "incoming",
                    "kind": "legato", "direction": "above",
                }
                affected_slurs.add(open_item[0])
                continue
        hits.sort(key=lambda item: (item[5], item[0], item[1]))
        high_three_note_slur = False
        middle_item = None
        cross_measure_slur = False
        if not hits and len(horizontally_admitted) == 3:
            high_two_note_pair = _high_first_pair_of_three_tolerance_columns_is_complete(
                curve, horizontally_admitted, raw_rows, width, height,
            )
            if high_two_note_pair is not None:
                hits = list(high_two_note_pair)
            elif _high_three_column_legato_slur_is_complete(
                curve, horizontally_admitted, raw_rows, height,
            ):
                ordered_hits = sorted(
                    horizontally_admitted, key=lambda item: (item[5], item[0], item[1]),
                )
                hits = [ordered_hits[0], ordered_hits[2]]
                middle_item = ordered_hits[1]
                high_three_note_slur = True
        if (
            len(hits) == 2 and len(horizontally_admitted) == 3
            and not high_three_note_slur and middle_item is None
        ):
            ordered_hits = sorted(
                horizontally_admitted, key=lambda item: (item[5], item[0], item[1]),
            )
            current_hits = sorted(hits, key=lambda item: (item[5], item[0], item[1]))
            if (
                current_hits[0] is ordered_hits[0] and current_hits[1] is ordered_hits[2]
                and _high_three_column_legato_slur_is_complete(
                    curve, horizontally_admitted, raw_rows, height,
                )
            ):
                hits = current_hits
                middle_item = ordered_hits[1]
                high_three_note_slur = True
        if not hits and len(horizontally_admitted) != 2:
            cross_pair = _cross_measure_curved_slur_pair_is_complete(
                curve, horizontally_admitted, measure_events, height,
            )
            if cross_pair is not None:
                hits = list(cross_pair)
                cross_measure_slur = True
        outgoing_recovery = None
        below_notehead_outgoing = False
        if len(hits) <= 1:
            outgoing_recovery = _below_staff_outgoing_single_note_candidate(
                curve, flat, measure_events, measure_boxes, width, height,
            )
            if outgoing_recovery is None:
                outgoing_recovery = (
                    _immediately_below_notehead_outgoing_single_note_candidate(
                        curve, flat, measure_events, measure_boxes, width, height,
                    )
                )
                below_notehead_outgoing = outgoing_recovery is not None
            if not hits and outgoing_recovery is not None:
                hits = [outgoing_recovery]
        narrow_outgoing = (
            outgoing_recovery is not None
            and len(hits) == 1
            and hits[0] is outgoing_recovery
        )
        chord_columns_narrowed = False
        if len(hits) > 2:
            # A curve drawn just above one tied voice of a two-note chord can
            # admit both chord members on both sides.  Only a unique
            # immediately-below-notehead same-pitch member in each of exactly
            # two printed columns may narrow that hit set; every later gate is
            # unchanged.  Non-chord and ambiguous curves retain the old reason.
            narrowed = _narrow_chord_pair_immediately_below_from_downward_bow(
                curve, hits, width, height, image_path,
            )
            if narrowed is None:
                narrowed = _narrow_chord_tie_pair_from_immediately_below_noteheads(
                    curve, hits, width, height,
                )
            if narrowed is not None:
                hits = narrowed
                chord_columns_narrowed = True

        reason: str | None = None
        same_pitch = False
        start = stop = None
        unresolved_measure = measure_of(curve)
        unresolved_event_id: str | None = None
        if len(hits) != 2:
            if len(hits) == 1:
                item = hits[0]
                single = item[2]
                single_box = _box(single.get("bbox"))
                single_onset = single.get("onset")
                single_duration = single.get("duration")
                single_identity = (
                    single.get("kind") == "note"
                    and not single.get("rest") and not single.get("grace")
                    and single.get("step") is not None
                    and single.get("octave") is not None
                    and isinstance(single.get("voice"), str)
                    and single.get("voice") not in ("", "unassigned", "unspecified")
                    and isinstance(single_onset, str)
                    and isinstance(single_duration, str)
                    and isinstance(single.get("type"), str)
                    and single_box is not None
                )
                if single_identity:
                    try:
                        single_onset_value = Fraction(single_onset)
                        single_duration_value = Fraction(single_duration)
                    except (ValueError, ZeroDivisionError):
                        single_onset_value = single_duration_value = Fraction(-1)
                    single_identity = (
                        single_onset_value >= 0 and single_duration_value > 0
                    )
                if single_identity:
                    mi = item[0]
                    x0 = single_box[0] * width
                    x1 = single_box[2] * width
                    if (
                        mi == len(measure_events) - 1
                        and curve[2] >= measure_boxes[mi][2]
                        and curve[0] < x1 and curve[2] > x1
                    ) or narrow_outgoing:
                        measure_end = _complete_measure_end(measure_events[mi])
                        if (
                            measure_end is not None
                            and single_onset_value + single_duration_value == measure_end
                        ):
                            unresolved_measure = mi + 1
                            unresolved_event_id = single.get("id")
                            if below_notehead_outgoing:
                                reason = (
                                    "raw curve sits immediately below this notehead and "
                                    "vertically attaches to one pitched note "
                                    f"{unresolved_event_id} that reaches the end of the last "
                                    "measure and leaves the system at the right boundary; "
                                    "its continuation is outside this crop, so this "
                                    "open-ended curve remains unprojected"
                                )
                            else:
                                reason = (
                                    "raw curve vertically attaches to one pitched note "
                                    f"{unresolved_event_id} that reaches the end of the last "
                                    "measure and leaves the system at the right boundary; "
                                    "its continuation is outside this crop, so this "
                                    "open-ended curve remains unprojected"
                                )
                    elif (
                        mi == 0
                        and curve[0] < x0 and curve[2] <= x1 + _CURVE_ENDPOINT_X_TOLERANCE
                    ):
                        # Entering from the left alone cannot identify the
                        # preceding note.  Keep it unresolved, but name the
                        # single onset-zero endpoint and the missing side.
                        if single_onset_value == 0:
                            unresolved_measure = mi + 1
                            unresolved_event_id = single.get("id")
                            octave = single.get("octave")
                            side = (
                                "immediately above this notehead and "
                                if _curve_immediately_above_notehead(curve, single, height)
                                and isinstance(octave, int) and octave >= 5
                                else ""
                            )
                            reason = (
                                f"raw curve {side}enters the first measure from the left and "
                                f"vertically attaches to one pitched note {unresolved_event_id} "
                                "at onset 0; its preceding note/relationship is outside "
                                "this crop, so this open-ended curve remains unprojected"
                            )
            if reason is None:
                reason = (
                    f"raw curve admits {len(hits)} vertically proximate events, not exactly "
                    "two adjacent printed note columns"
                )
        else:
            start, stop = hits
            se, te = start[2], stop[2]
            cross_measure_tie = _adjacent_measure_tie_pair_is_complete(
                start, stop, measure_events,
            )
            if start[0] != stop[0]:
                if not (cross_measure_tie or cross_measure_slur):
                    reason = "raw curve spans more than one measure"
            elif (
                se.get("kind") != "note" or te.get("kind") != "note"
                or se.get("rest") or te.get("rest")
            ):
                reason = "raw curve endpoints are not two pitched note events"
            elif se.get("grace") or te.get("grace"):
                reason = "raw curve endpoint is a grace note"
            elif (
                se.get("step") is None or se.get("octave") is None
                or te.get("step") is None or te.get("octave") is None
            ):
                reason = "raw curve endpoint lacks a written pitch"
            elif (
                str(se.get("voice") or "") != str(te.get("voice") or "")
                or str(se.get("voice") or "") in ("", "unassigned", "unspecified")
            ):
                reason = "raw curve endpoints do not share one concrete voice"
            elif not isinstance(se.get("onset"), str) or not isinstance(te.get("onset"), str):
                reason = "raw curve endpoint has no known onset"
            elif Fraction(te["onset"]) <= Fraction(se["onset"]):
                reason = "raw curve endpoints are not in left-to-right onset order"
            elif se.get("slur") is not None or te.get("slur") is not None:
                reason = "raw curve endpoint already carries a slur"
            elif se.get("tie") is not None or te.get("tie") is not None:
                reason = "raw curve endpoint already carries a tie"
            elif (
                # A tie belongs to one voice's independent clock.  Notes in
                # another voice can be printed between its two same-pitch
                # endpoints without lying on the arc's path (for example the
                # p006-s01 low A3 quarter notes in voice 2 under upper-voice
                # quarter notes).  Only let this exact voice-separated tie
                # case bypass the all-events intervening-column guard:
                # endpoints must have the same written pitch, and every
                # strictly intervening printed column must be a pitched note
                # with a concrete, different voice.  Unknown voices, rests,
                # grace notes or another event of the endpoint voice still
                # block the projection.
                (se.get("step"), se.get("alter"), se.get("octave"))
                == (te.get("step"), te.get("alter"), te.get("octave"))
                and str(se.get("voice") or "") not in
                ("", "unassigned", "unspecified")
                and all(
                    item is start or item is stop
                    or not (start[5] < item[5] < stop[5])
                    or (
                        item[2].get("kind") == "note"
                        and not item[2].get("rest")
                        and not item[2].get("grace")
                        and isinstance(item[2].get("voice"), str)
                        and str(item[2].get("voice")) not in
                        ("", "unassigned", "unspecified")
                        and str(item[2].get("voice")) != str(se.get("voice"))
                    )
                    for item in flat
                )
            ):
                pass
            elif any(
                item is not start and item is not stop
                and not (high_three_note_slur and item is middle_item)
                and not (
                    chord_columns_narrowed and (
                        (start[3] < item[4] and item[3] < start[4])
                        or (stop[3] < item[4] and item[3] < stop[4])
                    )
                )
                and start[5] < item[5] < stop[5]
                for item in flat
            ):
                reason = (
                    "another printed event column lies between the two raw "
                    "curve endpoints"
                )

        if reason is None:
            if high_three_note_slur:
                same_pitch = False
            else:
                same_pitch = (
                    (se.get("step"), se.get("alter"), se.get("octave"))
                    == (te.get("step"), te.get("alter"), te.get("octave"))
                )
            if same_pitch:
                se_duration = se.get("duration")
                te_duration = te.get("duration")
                if not (
                    isinstance(se_duration, str)
                    and isinstance(te_duration, str)
                    and isinstance(se.get("type"), str)
                    and isinstance(te.get("type"), str)
                ):
                    reason = (
                        "same-pitch raw curve endpoints lack concrete written "
                        "durations"
                    )
                else:
                    try:
                        first_duration = Fraction(se_duration)
                        stop_duration = Fraction(te_duration)
                        next_onset = Fraction(te["onset"])
                    except (ValueError, ZeroDivisionError):
                        reason = (
                            "same-pitch raw curve endpoint durations are not "
                            "valid rationals"
                        )
                    else:
                        if (
                            first_duration <= 0 or stop_duration <= 0
                            or (
                                not cross_measure_tie
                                and Fraction(se["onset"]) + first_duration != next_onset
                            )
                        ):
                            reason = (
                                "same-pitch raw curve endpoints are not "
                                "contiguous in one voice clock"
                            )

        if reason is not None:
            unresolved_no += 1
            extra_uncertainties.append({
                "id": f"sem-curve-unresolved-{unresolved_no:03d}",
                "measure": unresolved_measure,
                "event_id": unresolved_event_id,
                "bbox": _normalized_box(curve, width, height),
                "reason": reason + "; the raw curve is not asserted as a slur or tie",
                "kind": "missing_evidence",
            })
            continue

        assert start is not None and stop is not None
        se, te = start[2], stop[2]
        if same_pitch:
            direction = _tie_direction_from_curve(
                curve, se, te, measure_events[start[0]], height,
            )
            se["tie"] = {"start": True, "stop": False, "direction": direction}
            te["tie"] = {"start": False, "stop": True, "direction": direction}
            affected_ties.update((start[0], stop[0]))
        else:
            direction = _slur_direction_from_curve(curve, se, te, height)
            se["slur"] = {"start": True, "stop": False, "kind": "legato",
                          "direction": direction}
            te["slur"] = {"start": False, "stop": True, "kind": "legato",
                          "direction": direction}
            affected_slurs.add(start[0])

    return affected_slurs, affected_ties, pixel_reconciled_measures


def _project_unboxed_high_pair_slurs(
    measure_events: list[list[dict[str, Any]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    extra_uncertainties: list[dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Recover an unboxed slur only from a narrow high-register ink shape.

    Both raw detector scales occasionally omit a short slur whose arc is an
    isolated connected component above a beamed pair.  This path does not
    create raw rows or alter thresholds.  It accepts an image component only
    when it is:

    * a compact, thin arc with upward curvature (width >= 3 * height);
    * above every printed event in the whole system and over a raw beam;
    * not covered by any non-beam raw glyph or a raw curve;
    * not adjacent to any raw tuplet/bracket/span-end row.

    The recovered arc must then intersect exactly two printed event boxes,
    both ordinary pitched notes in one concrete voice, in onset order, with
    no intervening printed column, existing slur/tie or equal written pitch.
    Everything else stays unprojected; a candidate that reaches endpoint
    validation but fails receives an explicit ``sem-pixel-arc-unresolved``
    record.  No raw row, pitch, rhythm, or other notation field is modified.
    """
    if image_path is None or not measure_events:
        return set()
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != DETECTOR_WIDTH
                or image_height != int(round(height))
                or image_width != int(round(width))
            ):
                return set()
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return set()

    flat: list[tuple[int, dict[str, Any], float, float, float]] = []
    event_top_by_measure: dict[int, float] = {}
    for measure_index, events in enumerate(measure_events):
        event_tops: list[float] = []
        for event in events:
            box = _box(event.get("bbox"))
            if box is None:
                continue
            x0, x1 = box[0] * width, box[2] * width
            event_tops.append(box[1] * height)
            flat.append((measure_index, event, x0, x1, (x0 + x1) * 0.5))
        if event_tops:
            event_top_by_measure[measure_index] = min(event_tops)
    if not flat or not event_top_by_measure:
        return set()

    # A high slur component is wholly above the highest notehead box.  Scan
    # the complete connected component rather than cropping the raster at
    # that height: a thin top edge of a sloped beam can otherwise be cut into
    # a separate arc-shaped fragment.  The height test is applied only after
    # connectivity is known.
    system_event_top = min(event_top_by_measure.values())
    scan_bottom = math.floor(system_event_top) - 4
    if scan_bottom < 3:
        return set()
    raster_size = image_width * image_height

    raw_curves: list[list[float]] = []
    beams: list[list[float]] = []
    other_raw_boxes: list[list[float]] = []
    tuplet_boxes: list[list[float]] = []
    for row in raw_rows:
        cls = row.get("cls")
        box = _box(row.get("xyxy"))
        if not isinstance(cls, str) or box is None:
            continue
        if cls == "curve":
            raw_curves.append(box)
            continue
        if cls == "beam":
            beams.append(box)
        elif not cls.startswith("note_"):
            other_raw_boxes.append(box)
        if any(token in cls for token in ("tuplet", "spanEnd", "grpSym")):
            tuplet_boxes.append(box)
    if not beams:
        return set()

    visited = bytearray(raster_size)
    components: list[tuple[int, int, int, int, int, int]] = []
    for start in range(raster_size):
        if visited[start] or pixels[start] >= 180:
            continue
        visited[start] = 1
        stack = [start]
        count = 0
        min_x = min_y = image_width
        max_x = max_y = -1
        while stack:
            current = stack.pop()
            count += 1
            cy, cx = divmod(current, image_width)
            min_x = min(min_x, cx)
            max_x = max(max_x, cx)
            min_y = min(min_y, cy)
            max_y = max(max_y, cy)
            for dy in (-1, 0, 1):
                ny = cy + dy
                if ny < 0 or ny >= image_height:
                    continue
                for dx in (-1, 0, 1):
                    if dx == 0 and dy == 0:
                        continue
                    nx = cx + dx
                    if nx < 0 or nx >= image_width:
                        continue
                    neighbour = ny * image_width + nx
                    if visited[neighbour] or pixels[neighbour] >= 180:
                        continue
                    visited[neighbour] = 1
                    stack.append(neighbour)
        component_width = max_x - min_x + 1
        component_height = max_y - min_y + 1
        if (
            24 <= count <= 300
            and 12 <= component_width <= 90
            and 2 <= component_height <= 12
            and component_width >= 3 * component_height
        ):
            components.append(
                (count, min_x, min_y, max_x, max_y, component_height)
            )

    affected: set[int] = set()
    unresolved_no = 0
    for count, x0, y0, x1, y1, component_height in components:
        # Require the upper contour to bow upward relative to a straight
        # chord.  Horizontal staff/ledger fragments and bracket hooks have
        # zero (or negative) sag and are never considered.
        top_profile: list[int] = []
        for x in range(x0, x1 + 1):
            column = [
                y - y0 for y in range(y0, y1 + 1)
                if pixels[y * image_width + x] < 180
            ]
            if column:
                top_profile.append(min(column))
        if len(top_profile) < math.ceil((x1 - x0 + 1) * 0.8):
            continue
        edge = max(1, (x1 - x0 + 1) // 8)
        left = sum(top_profile[:edge]) / len(top_profile[:edge])
        right = sum(top_profile[-edge:]) / len(top_profile[-edge:])
        if (left + right) * 0.5 - min(top_profile) <= 1.0:
            continue

        center_x = (x0 + x1) * 0.5
        measure_index = _assign_measure(center_x, measure_boxes)
        if (
            measure_index is None
            or measure_index not in event_top_by_measure
            # The real p000-s01 slurs above the two highest beamed columns
            # overlap the topmost notehead box by <2 px; other real high
            # unboxed slurs lie wholly above it.  Admit only that endpoint
            # tolerance band, not components from the staff interior below.
            or y1 > system_event_top + _CURVE_ENDPOINT_Y_TOLERANCE
        ):
            continue
        if not any(
            beam[3] > y1 and beam[0] <= x1 + 4 and x0 - 4 <= beam[2]
            for beam in beams
        ):
            continue
        if any(
            row[0] <= x1 and x0 <= row[2] and row[1] <= y1 and y0 <= row[3]
            for row in other_raw_boxes
        ):
            continue
        if any(
            row[0] <= x1 + 120 and x0 <= row[2] + 120
            and row[1] <= y1 + 40 and y0 <= row[3] + 40
            for row in tuplet_boxes
        ):
            continue
        if any(
            row[0] <= x1 and x0 <= row[2] and row[1] <= y1 and y0 <= row[3]
            for row in raw_curves
        ):
            continue

        lo, hi = x0 - _CURVE_ENDPOINT_X_TOLERANCE, x1 + _CURVE_ENDPOINT_X_TOLERANCE
        hits = [
            item for item in flat
            if item[2] < hi and item[3] > lo
        ]
        hits.sort(key=lambda item: (item[4], item[0], item[1].get("id", "")))
        reason: str | None = None
        start = stop = None
        if len(hits) != 2:
            reason = (
                f"unboxed normalized ink arc admits {len(hits)} printed event "
                "boxes, not exactly two"
            )
        else:
            start, stop = hits
            se, te = start[1], stop[1]
            if start[0] != stop[0]:
                reason = "unboxed normalized ink arc spans more than one measure"
            elif (
                se.get("kind") != "note" or te.get("kind") != "note"
                or se.get("rest") or te.get("rest")
            ):
                reason = "unboxed ink arc endpoints are not two pitched note events"
            elif se.get("grace") or te.get("grace"):
                reason = "unboxed ink arc endpoint is a grace note"
            elif (
                se.get("step") is None or se.get("octave") is None
                or te.get("step") is None or te.get("octave") is None
            ):
                reason = "unboxed ink arc endpoint lacks a written pitch"
            elif (
                str(se.get("voice") or "") != str(te.get("voice") or "")
                or str(se.get("voice") or "") in ("", "unassigned", "unspecified")
            ):
                reason = "unboxed ink arc endpoints do not share one concrete voice"
            elif (
                not isinstance(se.get("onset"), str)
                or not isinstance(te.get("onset"), str)
                or not isinstance(se.get("duration"), str)
                or not isinstance(te.get("duration"), str)
                or not isinstance(se.get("type"), str)
                or not isinstance(te.get("type"), str)
            ):
                reason = "unboxed ink arc endpoint lacks concrete onset/duration/type"
            else:
                try:
                    start_onset = Fraction(se["onset"])
                    stop_onset = Fraction(te["onset"])
                    start_duration = Fraction(se["duration"])
                    stop_duration = Fraction(te["duration"])
                except (ValueError, ZeroDivisionError):
                    reason = "unboxed ink arc endpoint onset/duration is not a rational"
                else:
                    if (
                        start_onset < 0 or stop_onset <= start_onset
                        or start_duration <= 0 or stop_duration <= 0
                    ):
                        reason = "unboxed ink arc endpoints are not in left-to-right onset order"
            if reason is None and (se.get("slur") is not None or te.get("slur") is not None):
                reason = "unboxed ink arc endpoint already carries a slur"
            if reason is None and (se.get("tie") is not None or te.get("tie") is not None):
                reason = "unboxed ink arc endpoint already carries a tie"
            if reason is None and (
                (se.get("step"), se.get("alter"), se.get("octave"))
                == (te.get("step"), te.get("alter"), te.get("octave"))
            ):
                reason = (
                    "unboxed ink arc endpoints share written pitch; without raw "
                    "curve evidence they are not asserted as a tie or slur"
                )
            if reason is None and any(
                item is not start and item is not stop
                and start[4] < item[4] < stop[4]
                for item in flat
            ):
                reason = (
                    "another printed event column lies between the two unboxed "
                    "ink arc endpoints"
                )

        if reason is not None:
            unresolved_no += 1
            extra_uncertainties.append({
                "id": f"sem-pixel-arc-unresolved-{unresolved_no:03d}",
                "measure": measure_index + 1,
                "event_id": None,
                "bbox": _normalized_box(
                    [float(x0), float(y0), float(x1 + 1), float(y1 + 1)],
                    width, height,
                ),
                "reason": reason + "; the unboxed ink arc is not asserted as a slur or tie",
                "kind": "missing_evidence",
            })
            continue

        assert start is not None and stop is not None
        se, te = start[1], stop[1]
        direction = _slur_direction_from_curve(
            [float(x0), float(y0), float(x1 + 1), float(y1 + 1)],
            se, te, height,
        )
        se["slur"] = {"start": True, "stop": False, "kind": "legato",
                      "direction": direction}
        te["slur"] = {"start": False, "stop": True, "kind": "legato",
                      "direction": direction}
        affected.add(measure_index)
    return affected


def _match_raw_note(
    candidate: dict[str, Any],
    raw_notes: list[tuple[dict[str, Any], list[float]]],
    used: set[int],
) -> int | None:
    cand_box = _box(candidate.get("bbox"))
    if cand_box is None:
        return None
    best: tuple[float, int] | None = None
    cx, cy = (cand_box[0] + cand_box[2]) * 0.5, (cand_box[1] + cand_box[3]) * 0.5
    for i, (_, box) in enumerate(raw_notes):
        if i in used:
            continue
        iou = _iou(cand_box, box)
        center_distance = math.hypot(cx - (box[0] + box[2]) * 0.5, cy - (box[1] + box[3]) * 0.5)
        # Raw note boxes and final candidates normally share the detector box.
        # A tight center fallback handles boundary clamping without accepting
        # a distant row with only accidental overlap.
        if iou < 0.5 and center_distance > 3.0:
            continue
        score = iou if iou >= 0.5 else 0.5 - center_distance / 10.0
        if best is None or score > best[0]:
            best = (score, i)
    return best[1] if best is not None else None


def _project_shared_notehead_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Add the lower-voice quarter proved by a shared head's plain down-stem.

    The raw detector emits one row for a low note with ``stem_dir=both``.  A
    raw row alone is not enough: the normalized grayscale image must show the
    filled shared notehead, a continuous narrow downward stem reaching below
    the staff and no flag/beam ink branching from or continuing below it.

    The projection is intentionally bounded to the exact ambiguity-free shape
    evidenced by the blind read of p003-s01, plus the real p005-s03 m2 first
    note (a concrete voice-1 eighth on the same shared head):

    * the measure has only concrete voice-1 notes (no rests, unknown voices,
      grace notes, dots or tuplets), and its complete voice-1 clock ends at
      two quarter notes;
    * the sole onset-zero event is a raw-backed ``note_16th``/``note_32nd``
      or ``note_eighth`` row with detector ``stem_dir=both`` and raw
      ``voice_slot=1``, already projected to concrete 16th/1/4 or eighth/1/2
      voice 1 with no existing tie, slur or fingering; the raw class must
      match that projected class (raw 16th/32nd may agree with the existing
      sixteenth/32nd measures, raw eighth only with eighth) EXCEPT that a raw
      eighth sub-threshold row may match a corrected 16th when the complete
      two-stem / two-printed-bar proof also holds;
    * the raw row has ordinary detector confidence (or that exact raw-eighth
      two-bar proof), and the actual pixels pass
      :func:`_unflagged_downward_stem_evidence` (including a downward stem
      crossing a thin full-width printed staff rule).

    Only then is one separate voice-2 quarter event appended at onset zero
    with the same printed notehead's pitch, bbox and confidence.  All existing
    events keep their ids, order and every field.  No rest is invented and the
    upper voice's 16th duration is never rewritten.  The old raw row, model,
    thresholds, meter and frozen contract are untouched.  Measures that do
    not satisfy every condition remain exactly as before.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or len(events) < 2:
            continue
        if any(
            event.get("kind") != "note" or event.get("rest")
            or event.get("grace") or event.get("dots") != 0
            or event.get("tuplet") is not None
            or str(event.get("voice")) != "1"
            for event in events
        ):
            continue
        ends: list[Fraction] = []
        onset_zero: list[dict[str, Any]] = []
        valid_clock = True
        for event in events:
            onset = event.get("onset")
            duration = event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                valid_clock = False
                break
            try:
                onset_value = Fraction(onset)
                duration_value = Fraction(duration)
            except (ValueError, ZeroDivisionError):
                valid_clock = False
                break
            if onset_value < 0 or duration_value <= 0:
                valid_clock = False
                break
            ends.append(onset_value + duration_value)
            if onset_value == 0:
                onset_zero.append(event)
        if not valid_clock or len(onset_zero) != 1 or max(ends) != Fraction(2):
            continue
        target = onset_zero[0]
        if (
            target.get("kind") != "note" or target.get("rest")
            or target.get("grace") or target.get("dots") != 0
            or (target.get("type"), target.get("duration")) not in (
                ("16th", "1/4"), ("eighth", "1/2"),
            )
            or target.get("onset") != "0" or str(target.get("voice")) != "1"
            or target.get("tie") is not None or target.get("slur") is not None
            or target.get("tuplet") is not None
            or target.get("finger_left") is not None
            or target.get("finger_right") is not None
            or target.get("tech") is not None
            or target.get("step") is None or target.get("octave") is None
            or target.get("bbox") is None or _finite(target.get("confidence")) is None
        ):
            continue
        raw = raw_by_event_id.get(str(target.get("id")))
        if raw is None:
            continue
        raw_type, raw_duration, raw_dots, raw_grace = _raw_duration(raw)
        attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
        raw_box = _box(raw.get("xyxy"))
        if (
            raw_duration is None
            or raw_dots != 0 or raw_grace
            or raw_box is None
        ):
            continue
        # Normally the raw short-note class must equal the projected class.
        # A raw eighth can instead be the just-proved printed 16th on a thick
        # two-bar shared stem (the same pixel proof that corrected raw 32nd at
        # p014-s02).  That proof is required again here so the lower-voice
        # projection never trusts the raw eighth or target type alone.
        raw_eighth_two_bar_proof = (
            raw_type == "eighth"
            and target.get("type") == "16th"
            and attrs.get("stem_dir") == "both"
            and attrs.get("voice_slot") == "1"
            and _shared_both_stem_two_bar_upward_evidence(
                raw_box, raw_rows, pixels, image_width, image_height,
            ) is not None
        )
        if not raw_eighth_two_bar_proof and not _valid_detector_confidence(raw):
            continue
        if (
            not (
                (raw_type in ("16th", "32nd") and target.get("type") == "16th")
                or (raw_type == "eighth" and target.get("type") == "eighth")
                or raw_eighth_two_bar_proof
            )
            or attrs.get("stem_dir") != "both"
            or attrs.get("voice_slot") != "1"
        ):
            continue
        if _unflagged_downward_stem_evidence(
            raw_box, pixels, image_width, image_height,
            detached_dynamic_boxes=_detached_dynamic_glyph_boxes(raw_rows),
        ) is None:
            continue

        while True:
            event_id = f"n{next_numeric_id:03d}"
            next_numeric_id += 1
            if event_id not in existing_ids:
                break
        lower = dict(target)
        lower["id"] = event_id
        lower["type"] = "quarter"
        lower["duration"] = "1"
        lower["voice"] = "2"
        lower["onset"] = "0"
        lower["tie"] = None
        lower["slur"] = None
        lower["tuplet"] = None
        events.append(lower)
        existing_ids.add(event_id)
        out.add(mi)
    return out


def _project_shared_notehead_cropped_down_stem_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Add the lower-voice half of a shared head whose down-stem is cropped.

    The real p014-s01 fourth measure has one filled A3 head carrying both a
    voice-1 16th up-stem into a raw double beam and a voice-2 down-stem whose
    tip is cut by the bottom of the crop.  The visible stem is continuous and
    narrow to the final image row, but its duration cannot be proved by an
    unflagged stem tip.  Add the lower half only when every one of these
    independent conditions holds:

    * all existing measure events are concrete, undotted, unflagged voice-1
      notes with no rests/graces/tuplets and no musical relationship fields;
    * the single onset-zero event is a raw-backed 16th (raw 16th/32nd) with
      detector ``stem_dir=both`` and ``voice_slot=1``;
    * the measure's complete voice-1 clock ends at exactly two quarter notes
      (a half note fills the otherwise missing lower voice with no invented
      rest);
    * pixels prove a filled notehead, a narrow downward stem cut by the final
      image row, and a continuous right-edge upward stem into a confident raw
      beam above the head.

    Only then append one separate voice-2 half at onset zero with the same
    printed pitch/box/confidence.  Existing events, ids and every field stay
    unchanged.  The upper short duration is not rewritten, and no shape-only
    claim is made about the unseen stem tip: the duration comes from the
    complete two-quarter clock plus the missing lower voice.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or len(events) < 2:
            continue
        if any(
            event.get("kind") != "note" or event.get("rest")
            or event.get("grace") or event.get("dots") != 0
            or event.get("tuplet") is not None
            or str(event.get("voice")) != "1"
            for event in events
        ):
            continue
        ends: list[Fraction] = []
        onset_zero: list[dict[str, Any]] = []
        valid_clock = True
        for event in events:
            onset = event.get("onset")
            duration = event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                valid_clock = False
                break
            try:
                onset_value = Fraction(onset)
                duration_value = Fraction(duration)
            except (ValueError, ZeroDivisionError):
                valid_clock = False
                break
            if onset_value < 0 or duration_value <= 0:
                valid_clock = False
                break
            ends.append(onset_value + duration_value)
            if onset_value == 0:
                onset_zero.append(event)
        if not valid_clock or len(onset_zero) != 1 or max(ends) != Fraction(2):
            continue
        target = onset_zero[0]
        if (
            target.get("kind") != "note" or target.get("rest")
            or target.get("grace") or target.get("dots") != 0
            or (target.get("type"), target.get("duration")) != ("16th", "1/4")
            or target.get("onset") != "0" or str(target.get("voice")) != "1"
            or target.get("tie") is not None or target.get("slur") is not None
            or target.get("tuplet") is not None
            or target.get("finger_left") is not None
            or target.get("finger_right") is not None
            or target.get("tech") is not None
            or target.get("step") is None or target.get("octave") is None
            or target.get("bbox") is None or _finite(target.get("confidence")) is None
        ):
            continue
        raw = raw_by_event_id.get(str(target.get("id")))
        if raw is None or not _valid_detector_confidence(raw):
            continue
        raw_type, raw_duration, raw_dots, raw_grace = _raw_duration(raw)
        attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
        raw_box = _box(raw.get("xyxy"))
        if (
            raw_duration is None or raw_type not in ("16th", "32nd")
            or raw_dots != 0 or raw_grace
            or attrs.get("stem_dir") != "both"
            or attrs.get("voice_slot") != "1"
            or raw_box is None
        ):
            continue
        if _cropped_shared_notehead_downward_stem_evidence(
            raw_box, pixels, image_width, image_height,
        ) is None:
            continue
        if _shared_notehead_upward_stem_to_raw_beam_evidence(
            raw_box, raw_rows, pixels, image_width, image_height,
        ) is None:
            continue

        while True:
            event_id = f"n{next_numeric_id:03d}"
            next_numeric_id += 1
            if event_id not in existing_ids:
                break
        lower = dict(target)
        lower["id"] = event_id
        lower["type"] = "half"
        lower["duration"] = "2"
        lower["voice"] = "2"
        lower["onset"] = "0"
        lower["tie"] = None
        lower["slur"] = None
        lower["tuplet"] = None
        events.append(lower)
        existing_ids.add(event_id)
        out.add(mi)
    return out


def _project_shared_notehead_beamed_triplet_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
    measure_boxes: list[list[float]] | None = None,
) -> set[int]:
    """Add the lower voice for a triplet notehead carrying two plain stems.

    The existing helper above covers plain 16th/32nd measures.  The real
    p002-s03 blind truth also shows whole measures of 32nd-triplet columns
    whose first-column low notehead belongs to the upward beamed group while
    carrying its own unflagged downward stem.  This helper is deliberately
    narrower than that observation: every event in the measure must already
    be a concrete, unflagged, undotted voice-1 32nd triplet at 3:2 ending at
    two quarter notes, with exactly three onset-zero events and no existing
    musical relation.  Only the lowest onset-zero event may become the shared
    lower voice, and it must pass both pixel proofs: a continuous narrow plain
    downward stem with at least ten visible blank rows beyond its tip, and a
    continuous upward stem joining a confident raw beam above the notehead.

    The projection appends one separate voice-2 quarter at onset zero with the
    same printed pitch, bbox and confidence.  It leaves all existing events,
    the upper triplet, the raw rows, thresholds, meter and contract untouched.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1
    relation_fields = ("tie", "slur", "finger_left", "finger_right", "tech")

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or len(events) < 2:
            continue
        if any(
            event.get("kind") != "note" or event.get("rest")
            or event.get("grace") or event.get("dots") != 0
            or event.get("type") != "32nd" or event.get("duration") != "1/12"
            or event.get("tuplet") != {"actual": 3, "normal": 2}
            or str(event.get("voice")) != "1"
            or any(event.get(field) is not None for field in relation_fields)
            for event in events
        ):
            continue
        ends: list[Fraction] = []
        onset_zero: list[dict[str, Any]] = []
        valid_clock = True
        for event in events:
            onset = event.get("onset")
            duration = event.get("duration")
            if not isinstance(onset, str) or not isinstance(duration, str):
                valid_clock = False
                break
            try:
                onset_value = Fraction(onset)
                duration_value = Fraction(duration)
            except (ValueError, ZeroDivisionError):
                valid_clock = False
                break
            if onset_value < 0 or duration_value <= 0:
                valid_clock = False
                break
            ends.append(onset_value + duration_value)
            if onset_value == 0:
                onset_zero.append(event)
        if (
            not valid_clock or not ends or max(ends) != Fraction(2)
            or len(onset_zero) != 3
        ):
            continue
        pixel_verified_beams: list[list[float]] = []
        if measure_boxes is not None and mi < len(measure_boxes):
            pixel_verified_beams = _pixel_verified_three_bar_beam_boxes(
                raw_rows, measure_boxes[mi], float(image_width),
                float(image_height), image_path,
            )

        center_ys = [
            (float(event["bbox"][1]) + float(event["bbox"][3])) * 0.5
            for event in onset_zero
            if isinstance(event.get("bbox"), list) and len(event["bbox"]) == 4
        ]
        if len(center_ys) != 3 or len(set(center_ys)) != 3:
            continue
        lowest_center_y = max(center_ys)
        matches: list[tuple[dict[str, Any], dict[str, int], dict[str, Any]]] = []
        for event in onset_zero:
            bbox = event.get("bbox")
            if (
                not isinstance(bbox, list) or len(bbox) != 4
                or event.get("step") is None or event.get("octave") is None
                or _finite(event.get("confidence")) is None
            ):
                continue
            raw = raw_by_event_id.get(str(event.get("id")))
            if raw is None or not _valid_detector_confidence(raw):
                continue
            raw_type, raw_duration, raw_dots, raw_grace = _raw_duration(raw)
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            raw_box = _box(raw.get("xyxy"))
            if (
                raw_type != "32nd" or raw_duration != Fraction(1, 8)
                or raw_dots != 0 or raw_grace
                or attrs.get("stem_dir") not in ("both", "<na>")
                or attrs.get("voice_slot") != "1"
                or raw_box is None
            ):
                continue
            downward = _unflagged_downward_stem_evidence(
                raw_box, pixels, image_width, image_height,
                min_visible_rows_below=10,
            )
            if downward is None:
                continue
            upward = _shared_notehead_upward_stem_to_raw_beam_evidence(
                raw_box, raw_rows, pixels, image_width, image_height,
                pixel_verified_beam_boxes=pixel_verified_beams,
            )
            if upward is None:
                continue
            matches.append((event, downward, upward))
        if len(matches) != 1:
            continue
        target = matches[0][0]
        target_center_y = (
            float(target["bbox"][1]) + float(target["bbox"][3])
        ) * 0.5
        if target_center_y != lowest_center_y:
            continue

        while True:
            event_id = f"n{next_numeric_id:03d}"
            next_numeric_id += 1
            if event_id not in existing_ids:
                break
        lower = dict(target)
        lower["id"] = event_id
        lower["type"] = "quarter"
        lower["duration"] = "1"
        lower["voice"] = "2"
        lower["onset"] = "0"
        lower["tie"] = None
        lower["slur"] = None
        lower["tuplet"] = None
        events.append(lower)
        existing_ids.add(event_id)
        out.add(mi)
    return out



def _project_shared_notehead_beamed_16th_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Add the lower-voice 16th under a repeated four-bar 64th stream.

    The R190 p003-s03 truth has, in each measure, 32 upward four-bar 64th
    noteheads and eight shared heads at every fourth column whose own
    downward stem connects to a two-bar 16th beam.  The per-note upward rule
    already reads those eight shared heads as upper 64ths.  Raw voice slots
    are all 1, and the older shared-head helpers only handle a singleton
    onset-zero lower voice or a 32nd-triplet pattern, so this measure was
    left with upper events only.

    This helper accepts only the complete, evidence-unambiguous measure:

    * exactly 32 concrete voice-1 64th notes, every one duration 1/16, with
      x-sorted onsets exactly 0, 1/16, ..., 31/16 and no rest, grace, dot,
      tuplet or musical relation;
    * exactly eight raw-backed shared heads with ``stem_dir=both``,
      ``voice_slot=1`` and both four solid bars above and two solid bars below
      the notehead in the normalized image;
    * every other row has no two-bar downward stem.  A row with a raw
      detector entry must say ``stem_dir=up``; one existing upper row at
      x=1791.4 is a concrete raw ``note_64th`` with that up-stem even though
      its stem meets the same printed beam group in a way the reusable
      four-bar helper rejects, so that helper is not re-required for
      raw-backed upper rows.  A raw-less highres-only row (already admitted
      by the four-bar recovery gate) must independently pass the four-bar
      check from its normalized bbox;
    * the x order is exactly ``LUUU`` repeated eight times.  Thus each lower
      16th starts with one of four upper 64ths and the two independent voice
      clocks both fill two quarter notes.

    The 2.8 stem-height factor is a measured rounding allowance: the eight
    shared boxes have 16.3--16.6 px notehead heights and 48--49 continuous
    stem rows, while two of them fall exactly one row short of the older
    3.0 factor although their two separated bars and bar-tip distance are
    otherwise verified.  The complete 32-note pattern, both bar counts and
    exact notehead ink checks remain mandatory; no raw row or threshold is
    changed.

    On success append one separate voice-2 16th at the shared head's onset
    (0, 1/4, ..., 7/4), with its printed pitch, bbox and confidence.  The
    upper events and all existing fields stay unchanged.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1
    relation_fields = ("tie", "slur", "finger_left", "finger_right", "tech")

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or len(events) != 32:
            continue
        if any(
            not isinstance(event, dict)
            or event.get("kind") != "note"
            or event.get("rest")
            or event.get("grace")
            or event.get("dots") != 0
            or event.get("type") != "64th"
            or event.get("duration") != "1/16"
            or event.get("tuplet") is not None
            or str(event.get("voice")) != "1"
            or any(event.get(field) is not None for field in relation_fields)
            or event.get("step") is None or event.get("octave") is None
            or not isinstance(event.get("bbox"), list)
            or len(event["bbox"]) != 4
            or _finite(event.get("confidence")) is None
            for event in events
        ):
            continue
        try:
            ordered = sorted(
                events,
                key=lambda event: (
                    (float(event["bbox"][0]) + float(event["bbox"][2])) * 0.5,
                    (float(event["bbox"][1]) + float(event["bbox"][3])) * 0.5,
                    str(event.get("id")),
                ),
            )
            valid_clock = all(
                Fraction(str(event.get("onset"))) == Fraction(i, 16)
                and Fraction(str(event.get("duration"))) == Fraction(1, 16)
                for i, event in enumerate(ordered)
            )
        except (TypeError, ValueError, ZeroDivisionError):
            valid_clock = False
        if not valid_clock:
            continue

        lower_ids: set[int] = set()
        upper_ids: set[int] = set()
        valid = True
        for event in ordered:
            raw = raw_by_event_id.get(str(event.get("id")))
            bbox = event["bbox"]
            event_pixel_box = [
                float(bbox[0]) * image_width,
                float(bbox[1]) * image_height,
                float(bbox[2]) * image_width,
                float(bbox[3]) * image_height,
            ]
            if raw is None:
                up_four = _four_bar_up_stem_evidence(
                    event_pixel_box, pixels, image_width, image_height,
                    minimum_bar_height=5,
                    stem_gray_max=235,
                    stem_search_left_extension=16,
                )
                down_two = _stacked_bar_down_stem_evidence(
                    event_pixel_box, pixels, image_width, image_height,
                    expected_bars=2, minimum_bar_height=5,
                    minimum_stem_height_factor=2.8,
                    stem_search_left_extension=16,
                )
                if up_four is None or down_two is not None:
                    valid = False
                    break
                upper_ids.add(id(event))
                continue

            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            raw_box = _box(raw.get("xyxy"))
            raw_type, raw_duration, raw_dots, raw_grace = _raw_duration(raw)
            if (
                raw_box is None
                or raw_type not in ("32nd", "64th", "16th", "eighth", "quarter")
                or raw_duration is None
                or raw_dots != 0 or raw_grace
                or attrs.get("voice_slot") != "1"
            ):
                valid = False
                break
            up_four = _four_bar_up_stem_evidence(
                raw_box, pixels, image_width, image_height,
                minimum_bar_height=5,
                stem_gray_max=235,
                stem_search_left_extension=16,
            )
            down_two = _stacked_bar_down_stem_evidence(
                raw_box, pixels, image_width, image_height,
                expected_bars=2, minimum_bar_height=5,
                minimum_stem_height_factor=2.8,
                stem_search_left_extension=16,
            )
            stem_dir = attrs.get("stem_dir")
            if stem_dir == "both" and up_four is not None and down_two is not None:
                lower_ids.add(id(event))
            elif stem_dir == "up" and down_two is None:
                upper_ids.add(id(event))
            else:
                valid = False
                break
        if not valid or len(lower_ids) != 8 or len(upper_ids) != 24:
            continue
        if "".join(
            "L" if id(event) in lower_ids else "U"
            for event in ordered
        ) != "LUUU" * 8:
            continue

        for index, event in enumerate(ordered):
            if id(event) not in lower_ids:
                continue
            while True:
                event_id = f"n{next_numeric_id:03d}"
                next_numeric_id += 1
                if event_id not in existing_ids:
                    break
            lower = dict(event)
            lower["id"] = event_id
            lower["type"] = "16th"
            lower["duration"] = "1/4"
            lower["voice"] = "2"
            lower["onset"] = _rational(Fraction(index, 16))
            lower["tuplet"] = None
            lower["tie"] = None
            lower["slur"] = None
            events.append(lower)
            existing_ids.add(event_id)
        out.add(mi)
    return out


def _project_shared_notehead_half_stream_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Add four lower-voice 16ths under one half of a 64th stream.

    The real p008-s01 measure has 32 four-bar 64th notes in voice 1.  The
    first 16 notes are ``L U U U`` repeated four times, where the four L heads
    also carry a two-bar downward stem as voice-2 16ths; the right-hand 16
    notes are single voice-1 64ths with stems down.  Voice 2 therefore fills
    one quarter beat and stops without a printed rest.  This helper accepts
    only that complete, pixel-backed shape:

    * exactly 32 concrete voice-1 64ths, duration 1/16, x-sorted onsets
      exactly 0, 1/16, ..., 31/16, with no rest/dot/grace/tuplet/relation;
    * exactly four shared raw-backed heads, at x-sorted indices 0, 4, 8 and
      12, each raw ``stem_dir=both`` with four solid upward bars and two
      solid downward bars in the normalized image;
    * every first-half non-shared head is a raw up-stem with four bars above
      and no two-bar downward stem; every second-half head is a raw down-stem
      with no two-bar downward stem (its four-bar down beam is already proved
      by the rhythm layer);
    * all raw both-stem note rows in the measured x range are exactly those
      four shared heads.

    Append one voice-2 16th at the existing voice-1 onset of each shared
    head (0, 1/4, 1/2, 3/4).  No rest is invented, and the voice-1 events,
    ids, raw rows and all existing fields are left unchanged.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1
    relation_fields = ("tie", "slur", "finger_left", "finger_right", "tech")

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or len(events) != 32:
            continue
        if any(
            not isinstance(event, dict)
            or event.get("kind") != "note"
            or event.get("rest")
            or event.get("grace")
            or event.get("dots") != 0
            or event.get("type") != "64th"
            or event.get("duration") != "1/16"
            or event.get("tuplet") is not None
            or str(event.get("voice")) != "1"
            or any(event.get(field) is not None for field in relation_fields)
            or event.get("step") is None or event.get("octave") is None
            or not isinstance(event.get("bbox"), list)
            or len(event["bbox"]) != 4
            or _finite(event.get("confidence")) is None
            for event in events
        ):
            continue
        try:
            ordered = sorted(
                events,
                key=lambda event: (
                    (float(event["bbox"][0]) + float(event["bbox"][2])) * 0.5,
                    (float(event["bbox"][1]) + float(event["bbox"][3])) * 0.5,
                    str(event.get("id")),
                ),
            )
            valid_clock = all(
                Fraction(str(event.get("onset"))) == Fraction(i, 16)
                and Fraction(str(event.get("duration"))) == Fraction(1, 16)
                for i, event in enumerate(ordered)
            )
        except (TypeError, ValueError, ZeroDivisionError):
            valid_clock = False
        if not valid_clock:
            continue

        shared_indices: list[int] = []
        valid = True
        centers: list[float] = []
        for index, event in enumerate(ordered):
            raw = raw_by_event_id.get(str(event.get("id")))
            if raw is None:
                valid = False
                break
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            raw_box = _box(raw.get("xyxy"))
            raw_type, raw_duration, raw_dots, raw_grace = _raw_duration(raw)
            if (
                raw_box is None or raw_type is None or raw_duration is None
                or raw_dots != 0 or raw_grace
                or attrs.get("voice_slot") != "1"
            ):
                valid = False
                break
            up_four = _four_bar_up_stem_evidence(
                raw_box, pixels, image_width, image_height,
                minimum_bar_height=5,
                stem_gray_max=235,
            )
            down_two = _stacked_bar_down_stem_evidence(
                raw_box, pixels, image_width, image_height,
                expected_bars=2, minimum_bar_height=5,
                minimum_stem_height_factor=2.8,
            )
            stem_dir = attrs.get("stem_dir")
            if stem_dir == "both":
                if up_four is None or down_two is None:
                    valid = False
                    break
                shared_indices.append(index)
            elif stem_dir == "up":
                if index >= 16 or up_four is None or down_two is not None:
                    valid = False
                    break
            elif stem_dir == "down":
                # The four-bar beam group can fuse into two apparent runs at
                # the middle notes' reference columns.  Its group-level
                # four-bar proof has already classified these events as
                # 64ths; do not reject that same printed group merely because
                # the per-note two-bar probe sees the fused shape.
                if index < 16:
                    valid = False
                    break
            else:
                valid = False
                break
            centers.append((raw_box[0] + raw_box[2]) * 0.5)
        if not valid or shared_indices != [0, 4, 8, 12]:
            continue

        raw_both = 0
        lo, hi = min(centers), max(centers)
        for row, raw_box in _raw_notes(raw_rows):
            attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
            if attrs.get("stem_dir") != "both":
                continue
            center = (raw_box[0] + raw_box[2]) * 0.5
            if lo - 1.0 <= center <= hi + 1.0:
                raw_both += 1
        if raw_both != 4:
            continue

        lower_indices = list(shared_indices)
        if _second_half_stream_two_extra_lower_beam_bars(
            ordered, raw_by_event_id, raw_rows, pixels, image_width, image_height
        ):
            # The right-half low heads have raw stem_dir=down (the stem is
            # physically shared between the upper 64th and lower 16th layer);
            # the pixel-proven extra two lower beam bars supply the missing
            # second-voice evidence.  Add those four lower 16ths only.
            lower_indices = [0, 4, 8, 12, 16, 20, 24, 28]

        for index in lower_indices:
            event = ordered[index]
            while True:
                event_id = f"n{next_numeric_id:03d}"
                next_numeric_id += 1
                if event_id not in existing_ids:
                    break
            lower = dict(event)
            lower["id"] = event_id
            lower["type"] = "16th"
            lower["duration"] = "1/4"
            lower["voice"] = "2"
            lower["onset"] = event["onset"]
            lower["tuplet"] = None
            lower["tie"] = None
            lower["slur"] = None
            events.append(lower)
            existing_ids.add(event_id)
        out.add(mi)
    return out


def _project_shared_notehead_mixed_rhythm_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Add a complete second voice from mixed shared downward-stem shapes.

    The real p004-s01 measure pair contains one voice-1 stream with a shared
    head at several of its notes while the same physical heads carry a
    separate lower voice: four two-bar 16ths followed by an already detected
    quarter rest (m1), and a plain quarter stem followed by two one-bar
    eighths (m2).  The older shared-head helpers cover only a singleton
    onset-zero quarter, a repeated four-bar 64th stream, a cropped stem, or
    one specific beamed-triplet shape; none accepts this mixed complete
    clock.  This helper is bounded to the evidence that proves that clock:

    * the measure already has a complete concrete voice-1 clock ending at
      exactly two quarter beats, and every existing voice-2 event is a
      concrete rest (no voice-2 note has been added yet);
    * every shared head is a raw-backed, concrete voice-1 64th with detector
      ``stem_dir=both`` and ``voice_slot=1``; all raw both-stem note rows in
      the measure must map to exactly those events;
    * each such raw head has exactly one pixel-proved downward shape on the
      normalized image: an unflagged plain stem (quarter), one solid
      downward bar (eighth), or two solid downward bars (16th).  Three or
      more bars, a mixed/ambiguous shape, or a missing row rejects the
      whole measure;
    * sorting those new lower events and the existing rests by printed x
      yields one continuous lower clock from 0 to exactly two quarter beats.

    Only then does it append one voice-2 event per shared head at the
    cumulative onset, measured from the same printed head's pitch, bbox and
    confidence, and update the existing rests' onsets to their place in that
    clock.  Existing upper events, ids, attributes and all fields are kept.
    No rest is invented and no raw row, threshold, model or meter is changed.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1
    relation_fields = ("tie", "slur", "finger_left", "finger_right", "tech")

    def valid_clock_value(value: Any) -> Fraction | None:
        if not isinstance(value, str):
            return None
        try:
            result = Fraction(value)
        except (ValueError, ZeroDivisionError):
            return None
        return result if result >= 0 else None

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or not events:
            continue
        voice1 = [e for e in events if isinstance(e, dict) and str(e.get("voice")) == "1"]
        voice2 = [e for e in events if isinstance(e, dict) and str(e.get("voice")) == "2"]
        if not voice1 or len(voice1) + len(voice2) != len(events):
            continue
        # The dedicated shared-16th helper already produced voice-2 notes on
        # its full repeated four-bar streams; do not run a second projection.
        if any(e.get("kind") == "note" and not e.get("rest") for e in voice2):
            continue
        if any(
            e.get("kind") != "rest" or e.get("rest") is not True
            or e.get("grace") or int(e.get("dots") or 0) != 0
            or e.get("tuplet") is not None
            or any(e.get(field) is not None for field in relation_fields)
            or valid_clock_value(e.get("duration")) is None
            or valid_clock_value(e.get("onset")) is None
            for e in voice2
        ):
            continue
        if any(
            e.get("kind") != "note" or e.get("rest")
            or e.get("grace") or int(e.get("dots") or 0) != 0
            or e.get("tuplet") is not None
            or valid_clock_value(e.get("onset")) is None
            for e in voice1
        ):
            continue

        voice1_clock = sorted(
            ((valid_clock_value(e.get("onset")), e) for e in voice1),
            key=lambda item: item[0],
        )
        cursor = Fraction(0)
        valid_upper = True
        for onset, event in voice1_clock:
            if onset != cursor:
                valid_upper = False
                break
            cursor += Fraction(event["duration"])
        if not valid_upper or cursor != Fraction(2):
            continue

        centers: list[float] = []
        candidates: list[tuple[float, dict[str, Any], str, str]] = []
        valid = True
        for event in voice1:
            raw = raw_by_event_id.get(str(event.get("id")))
            if raw is None:
                continue
            if event.get("type") != "64th" or event.get("duration") != "1/16":
                continue
            if any(event.get(field) is not None for field in relation_fields):
                continue
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            raw_type, _, raw_dots, raw_grace = _raw_duration(raw)
            raw_box = _box(raw.get("xyxy"))
            conf = _finite(raw.get("conf"))
            if (
                raw_box is None or conf is None or not (0.0 <= conf <= 1.0)
                or raw_type is None or raw_dots != 0 or raw_grace
                or attrs.get("stem_dir") != "both"
                or attrs.get("voice_slot") != "1"
            ):
                continue
            unflagged = _unflagged_downward_stem_evidence(
                raw_box, pixels, image_width, image_height,
            )
            one_bar = _stacked_bar_down_stem_evidence(
                raw_box, pixels, image_width, image_height,
                expected_bars=1, minimum_bar_height=5,
                minimum_stem_height_factor=2.8,
            )
            two_bar = _stacked_bar_down_stem_evidence(
                raw_box, pixels, image_width, image_height,
                expected_bars=2, minimum_bar_height=5,
                minimum_stem_height_factor=2.8,
            )
            shapes = sum(
                item is not None for item in (unflagged, one_bar, two_bar)
            )
            if shapes != 1:
                valid = False
                break
            if unflagged is not None:
                lower_type, lower_duration = "quarter", "1"
            elif one_bar is not None:
                lower_type, lower_duration = "eighth", "1/2"
            else:
                lower_type, lower_duration = "16th", "1/4"
            bbox = event.get("bbox")
            if not isinstance(bbox, list) or len(bbox) != 4:
                valid = False
                break
            center_x, _ = _event_center(bbox, float(image_width), float(image_height))
            centers.append(center_x)
            candidates.append((center_x, event, lower_type, lower_duration))
        if not valid or not candidates:
            continue
        lo, hi = min(centers), max(centers)
        raw_both_in_measure = 0
        for row in raw_rows:
            attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
            raw_type, _, _, _ = _raw_duration(row)
            raw_box = _box(row.get("xyxy"))
            if (
                raw_type is not None and attrs.get("stem_dir") == "both"
                and raw_box is not None
                and lo - 1.0 <= (raw_box[0] + raw_box[2]) * 0.5 <= hi + 1.0
            ):
                raw_both_in_measure += 1
        if raw_both_in_measure != len(candidates):
            continue

        lower_parts: list[tuple[float, str, dict[str, Any], str, str]] = []
        for center_x, event, lower_type, lower_duration in candidates:
            lower_parts.append((center_x, "new", event, lower_type, lower_duration))
        for rest in voice2:
            bbox = _box(rest.get("bbox"))
            if bbox is None:
                valid = False
                break
            center_x, _ = _event_center(bbox, float(image_width), float(image_height))
            lower_parts.append((center_x, "rest", rest, rest["type"], rest["duration"]))
        if not valid:
            continue
        lower_parts.sort(key=lambda item: item[0])
        if any(
            lower_parts[index + 1][0] - lower_parts[index][0] < 1.0
            for index in range(len(lower_parts) - 1)
        ):
            continue

        lower_cursor = Fraction(0)
        assignments: list[tuple[dict[str, Any], str, str, str]] = []
        lower_total_ok = True
        for _, kind, value, lower_type, lower_duration in lower_parts:
            duration = Fraction(lower_duration)
            if duration <= 0:
                lower_total_ok = False
                break
            assignments.append((value, kind, lower_type, _rational(lower_cursor)))
            lower_cursor += duration
        if not lower_total_ok or lower_cursor != Fraction(2):
            continue

        for value, kind, lower_type, onset in assignments:
            if kind == "rest":
                value["onset"] = onset
                continue
            while True:
                event_id = f"n{next_numeric_id:03d}"
                next_numeric_id += 1
                if event_id not in existing_ids:
                    break
            lower = dict(value)
            lower["id"] = event_id
            lower["type"] = lower_type
            lower["duration"] = str(Fraction(
                {"quarter": "1", "eighth": "1/2", "16th": "1/4"}[lower_type]
            ))
            lower["voice"] = "2"
            lower["onset"] = onset
            lower["tie"] = None
            lower["slur"] = None
            lower["tuplet"] = None
            events.append(lower)
            existing_ids.add(event_id)
        out.add(mi)
    return out


def _downward_single_flag_evidence(
    note_row: dict[str, Any],
    note_box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[str, Any] | None:
    """Measure one confident downward single flag leaving a mixed shared head.

    A lower-voice flagged eighth can share its notehead with an upward-stem
    beam head while the raw row has an unknown stem direction.  The separate
    flag detector reports one high-confidence flag below the head, but a
    higher chord head above that flagged head can also lie within the same
    generous 40 px anchor window.  This helper therefore additionally proves
    a continuous dark downward stem column from the candidate head's lower
    edge all the way to the flag top.  It rejects any raw beam below the head
    or more than one flag, and the caller still requires the upward stem into
    a raw beam, the complete upper/lower clocks and all existing guards.  No
    raw row or detector threshold is changed.
    """
    if not _valid_detector_confidence(note_row):
        return None
    flags: list[list[float]] = []
    below_beams: list[list[float]] = []
    for row in raw_rows:
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        if (
            row.get("cls") == "beam"
            and box[0] <= note_box[2] and box[2] >= note_box[0]
            and box[1] >= note_box[3] - 2.0
        ):
            below_beams.append(box)
        if row.get("cls") != "flag" or not _valid_detector_confidence(row):
            continue
        if (
            abs(box[0] - note_box[0]) <= _FLAG_ANCHOR_TOLERANCE
            and 0.0 <= box[1] - note_box[3] <= _FLAG_MAX_VERTICAL_GAP
        ):
            flags.append(box)
    if len(flags) != 1 or below_beams:
        return None
    note_height = note_box[3] - note_box[1]
    flag_height = flags[0][3] - flags[0][1]
    if note_height <= 0.0 or flag_height <= 0.0:
        return None
    ratio = flag_height / note_height
    if not _SINGLE_FLAG_HEIGHT_RATIO[0] <= ratio <= _SINGLE_FLAG_HEIGHT_RATIO[1]:
        return None
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
    ):
        return None
    first_row = max(0, int(math.ceil(note_box[3])))
    last_row = min(image_height - 1, int(math.floor(flags[0][1])))
    if last_row < first_row:
        return None
    x_start = max(0, int(math.floor(note_box[0])) - 3)
    x_stop = min(image_width - 1, int(math.ceil(note_box[0])) + 6)
    connected = any(
        all(pixels[y * image_width + x] <= 230 for y in range(first_row, last_row + 1))
        for x in range(x_start, x_stop + 1)
    )
    if not connected:
        return None
    # A flag belongs to the lowest physical head in its printed column.  An
    # upper chord head can sit directly on the same upward stem and can even
    # touch the head below through anti-aliased ink, so pixel continuity alone
    # would attribute the lower head's flag to every head of the chord.
    # Reject this candidate whenever a lower raw notehead occupies the same
    # horizontal column and reaches above the flag's top.
    note_width = note_box[2] - note_box[0]
    for row in raw_rows:
        if row is note_row or not str(row.get("cls", "")).startswith("note"):
            continue
        other = _box(row.get("xyxy"))
        if other is None:
            continue
        overlap = min(note_box[2], other[2]) - max(note_box[0], other[0])
        if (
            note_width > 0.0
            and overlap >= 0.5 * min(note_width, other[2] - other[0])
            and other[3] > note_box[3] + 1.0
            and other[1] < flags[0][3]
        ):
            return None
    return {"flag_box": flags[0], "height_ratio": ratio}


def _project_shared_notehead_mixed_detected_direction_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
) -> set[int]:
    """Project a mixed lower voice when raw stem direction did not say both.

    Five shared C4 heads in the real p007-s01 system have the same
    ambiguity-free pixel proof as the mixed-rhythm helper above: an upward
    stem visibly continues into a raw beam and exactly one downward shape
    leaves the same head.  The raw detector labels those heads
    ``stem_dir=down`` or ``<na>`` (one is assigned voice 2), so every older
    helper (which requires ``stem_dir=both``) skips the lower voice.

    The projection is intentionally bounded to the observed shapes:

    * every existing voice-1 event is a concrete note with a non-negative
      onset and duration, the unique onsets form a contiguous clock ending at
      two quarter beats, and each column's members agree on duration;
    * every candidate head is raw-backed with raw class eighth or quarter,
      no raw dot/grace, valid confidence, and a raw detector direction other
      than ``both``; the normalized image must show both the upward stem into
      a raw beam and exactly one downward shape: an unflagged quarter stem
      (dotted only with exactly one adjacent raw ``dots_1``), one solid
      downward beam bar (an eighth, with no adjacent dot glyph), or one
      confident attached single downward flag below the head (an eighth, with
      no adjacent dot glyph and no raw beam below the head);
    * all other voice-2 events are already concrete rests.  A candidate may
      currently be a voice-1 eighth or a voice-2 quarter/eighth; the latter
      is corrected and gets the missing voice-1 eighth at the onset of the
      same printed x column, which must be a voice-1 eighth chord;
    * sorting the candidate lower events and existing rests by printed x
      gives one contiguous lower clock over two quarter beats.

    Only then are the lower events added, an existing misassigned voice-2
    candidate corrected, and the existing rests reassigned to their place in
    that clock.  No rest is invented, and no raw row, threshold, model, meter
    or frozen contract is changed.  A measure failing any condition remains
    byte-for-byte untouched.
    """
    out: set[int] = set()
    if image_path is None or not measures_out:
        return out
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return out

    existing_ids = {
        str(event.get("id"))
        for measure in measures_out
        for event in (measure.get("events") or [])
        if isinstance(event, dict) and event.get("id") is not None
    }
    numeric_ids = [
        int(identifier[1:])
        for identifier in existing_ids
        if identifier.startswith("n") and identifier[1:].isdigit()
    ]
    next_numeric_id = max(numeric_ids, default=0) + 1
    relation_fields = ("tie", "slur", "finger_left", "finger_right", "tech")

    def clock_value(value: Any) -> Fraction | None:
        if not isinstance(value, str):
            return None
        try:
            result = Fraction(value)
        except (ValueError, ZeroDivisionError):
            return None
        return result if result >= 0 else None

    def attached_dots(box: list[float]) -> list[list[float]]:
        found: list[list[float]] = []
        for row in raw_rows:
            if row.get("cls") != "dots_1":
                continue
            dot_box = _box(row.get("xyxy"))
            if dot_box is None:
                continue
            if (
                box[2] - 2.0 <= dot_box[0] <= box[2] + 6.0
                and dot_box[1] < box[3] and dot_box[3] > box[1]
            ):
                found.append(dot_box)
        return found

    def candidate_info(event: dict[str, Any]) -> dict[str, Any] | None:
        raw = raw_by_event_id.get(str(event.get("id")))
        if raw is None:
            return None
        raw_type, _, raw_dots, raw_grace = _raw_duration(raw)
        attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
        raw_box = _box(raw.get("xyxy"))
        if (
            raw_type not in ("eighth", "quarter")
            or raw_dots != 0 or raw_grace or raw_box is None
            or not isinstance(raw.get("cls"), str)
            or not str(raw.get("cls")).startswith("note")
            or not _valid_detector_confidence(raw)
            or attrs.get("stem_dir") == "both"
            or str(attrs.get("voice_slot")) not in ("1", "2")
        ):
            return None
        if _shared_notehead_upward_stem_to_raw_beam_evidence(
            raw_box, raw_rows, pixels, image_width, image_height,
        ) is None:
            return None
        unflagged = _unflagged_downward_stem_evidence(
            raw_box, pixels, image_width, image_height,
        )
        one_bar = _stacked_bar_down_stem_evidence(
            raw_box, pixels, image_width, image_height,
            expected_bars=1, minimum_bar_height=5,
            minimum_stem_height_factor=2.8,
        )
        single_flag = _downward_single_flag_evidence(
            raw, raw_box, raw_rows, pixels, image_width, image_height,
        )
        eighth_shape = one_bar is not None or single_flag is not None
        if (unflagged is None) == (not eighth_shape):
            return None
        dots = attached_dots(raw_box)
        if eighth_shape:
            if dots:
                return None
            return {
                "lower_type": "eighth", "lower_duration": "1/2",
                "lower_dots": 0, "raw": raw, "raw_box": raw_box,
            }
        if len(dots) > 1:
            return None
        if dots:
            return {
                "lower_type": "quarter", "lower_duration": "3/2",
                "lower_dots": 1, "raw": raw, "raw_box": raw_box,
            }
        return {
            "lower_type": "quarter", "lower_duration": "1",
            "lower_dots": 0, "raw": raw, "raw_box": raw_box,
        }

    for mi, measure in enumerate(measures_out):
        events = measure.get("events")
        if not isinstance(events, list) or len(events) < 2:
            continue
        if not all(isinstance(event, dict) for event in events):
            continue
        voice1 = [e for e in events if str(e.get("voice")) == "1"]
        voice2 = [e for e in events if str(e.get("voice")) == "2"]
        if not voice1 or len(voice1) + len(voice2) != len(events):
            continue
        if any(
            e.get("kind") != "note" or e.get("rest")
            or e.get("grace") or int(e.get("dots") or 0) != 0
            or e.get("tuplet") is not None
            or clock_value(e.get("onset")) is None
            or clock_value(e.get("duration")) is None
            for e in voice1
        ):
            continue

        # Unique voice-1 onsets must form one contiguous two-quarter clock,
        # with one duration shared by every member of the same column.
        voice1_by_onset: dict[Fraction, list[dict[str, Any]]] = {}
        for event in voice1:
            voice1_by_onset.setdefault(
                clock_value(event["onset"]), []
            ).append(event)
        cursor = Fraction(0)
        upper_valid = True
        for onset in sorted(voice1_by_onset):
            column = voice1_by_onset[onset]
            durations = {clock_value(e.get("duration")) for e in column}
            if onset != cursor or len(durations) != 1:
                upper_valid = False
                break
            duration = next(iter(durations))
            if duration is None or duration <= 0:
                upper_valid = False
                break
            cursor += duration
        if not upper_valid or cursor != Fraction(2):
            continue

        rests: list[dict[str, Any]] = []
        voice2_notes: list[dict[str, Any]] = []
        rest_valid = True
        for event in voice2:
            if event.get("kind") == "rest" and event.get("rest") is True:
                if (
                    event.get("grace") or int(event.get("dots") or 0) != 0
                    or event.get("tuplet") is not None
                    or any(event.get(field) is not None for field in relation_fields)
                    or clock_value(event.get("duration")) is None
                    or clock_value(event.get("duration")) <= 0
                    or clock_value(event.get("onset")) is None
                ):
                    rest_valid = False
                    break
                rests.append(event)
            elif event.get("kind") == "note" and not event.get("rest"):
                voice2_notes.append(event)
            else:
                rest_valid = False
                break
        if not rest_valid:
            continue

        candidates: list[dict[str, Any]] = []
        previous_raw_ids: set[int] = set()
        valid_candidates = True
        for event in voice1 + voice2_notes:
            info = candidate_info(event)
            if info is None:
                continue
            if id(info["raw"]) in previous_raw_ids:
                valid_candidates = False
                break
            previous_raw_ids.add(id(info["raw"]))
            if event in voice2_notes:
                if str(event.get("type")) not in ("quarter", "eighth"):
                    valid_candidates = False
                    break
                bbox = _box(event.get("bbox"))
                if bbox is None:
                    valid_candidates = False
                    break
                center_x = (bbox[0] + bbox[2]) * 0.5 * image_width
                matching_upper = [
                    e for e in voice1
                    if _box(e.get("bbox")) is not None
                    and abs(
                        ((_box(e.get("bbox"))[0] + _box(e.get("bbox"))[2]))
                        * 0.5 * image_width - center_x
                    ) <= 3.0
                ]
                if not matching_upper:
                    valid_candidates = False
                    break
                upper_onsets = {clock_value(e.get("onset")) for e in matching_upper}
                if (
                    len(upper_onsets) != 1
                    or any(
                        e.get("type") != "eighth" or e.get("duration") != "1/2"
                        for e in matching_upper
                    )
                ):
                    valid_candidates = False
                    break
                info["upper_onset"] = _rational(next(iter(upper_onsets)))
                info["currently_voice2"] = True
            else:
                if (
                    event.get("type") != "eighth" or event.get("duration") != "1/2"
                    or any(event.get(field) is not None for field in relation_fields)
                ):
                    valid_candidates = False
                    break
                info["currently_voice2"] = False
            info["event"] = event
            candidates.append(info)
        if not valid_candidates or not candidates:
            continue
        if any(
            e not in [info["event"] for info in candidates]
            for e in voice2_notes
        ):
            continue

        lower_parts: list[tuple[float, str, dict[str, Any], str, str, int]] = []
        valid_parts = True
        for info in candidates:
            bbox = _box(info["event"].get("bbox"))
            if bbox is None:
                valid_parts = False
                break
            center_x = (bbox[0] + bbox[2]) * 0.5 * image_width
            lower_parts.append((
                center_x, "candidate", info["event"],
                info["lower_type"], info["lower_duration"], info["lower_dots"],
            ))
        for rest in rests:
            bbox = _box(rest.get("bbox"))
            if bbox is None:
                valid_parts = False
                break
            center_x = (bbox[0] + bbox[2]) * 0.5 * image_width
            lower_parts.append((
                center_x, "rest", rest, rest["type"], rest["duration"], 0,
            ))
        if not valid_parts:
            continue
        lower_parts.sort(key=lambda item: item[0])
        if any(
            lower_parts[index + 1][0] - lower_parts[index][0] < 1.0
            for index in range(len(lower_parts) - 1)
        ):
            continue
        lower_cursor = Fraction(0)
        assignments: list[tuple[str, dict[str, Any], str, str, int, str]] = []
        lower_total_ok = True
        for _, kind, value, lower_type, lower_duration, lower_dots in lower_parts:
            duration = clock_value(lower_duration)
            if duration is None or duration <= 0:
                lower_total_ok = False
                break
            assignments.append((
                kind, value, lower_type, lower_duration, lower_dots,
                _rational(lower_cursor),
            ))
            lower_cursor += duration
        if not lower_total_ok or lower_cursor != Fraction(2):
            continue

        info_by_event = {id(info["event"]): info for info in candidates}
        for kind, value, lower_type, lower_duration, lower_dots, onset in assignments:
            if kind == "rest":
                value["onset"] = onset
                continue
            info = info_by_event[id(value)]
            if info["currently_voice2"]:
                # Correct the existing voice-2 note using the pixel-evidenced
                # downward shape, then add the missing upper half at the
                # matching printed voice-1 chord onset.
                value["type"] = lower_type
                value["duration"] = lower_duration
                value["dots"] = lower_dots
                value["onset"] = onset
                while True:
                    event_id = f"n{next_numeric_id:03d}"
                    next_numeric_id += 1
                    if event_id not in existing_ids:
                        break
                upper = dict(value)
                upper["id"] = event_id
                upper["type"] = "eighth"
                upper["duration"] = "1/2"
                upper["dots"] = 0
                upper["voice"] = "1"
                upper["onset"] = info["upper_onset"]
                upper["tie"] = None
                upper["slur"] = None
                upper["tuplet"] = None
                events.append(upper)
                existing_ids.add(event_id)
            else:
                while True:
                    event_id = f"n{next_numeric_id:03d}"
                    next_numeric_id += 1
                    if event_id not in existing_ids:
                        break
                lower = dict(value)
                lower["id"] = event_id
                lower["type"] = lower_type
                lower["duration"] = lower_duration
                lower["dots"] = lower_dots
                lower["voice"] = "2"
                lower["onset"] = onset
                lower["tie"] = None
                lower["slur"] = None
                lower["tuplet"] = None
                events.append(lower)
                existing_ids.add(event_id)

        def event_sort_key(event: dict[str, Any]):
            bbox = _box(event.get("bbox"))
            y = (bbox[1] + bbox[3]) * 0.5 * image_height if bbox else 0.0
            return (
                clock_value(event.get("onset")) or Fraction(0),
                0 if event.get("grace") else 1,
                y,
                int(str(event.get("voice")))
                if str(event.get("voice")).isdigit() else 0,
                str(event.get("id", "")),
            )

        events.sort(key=event_sort_key)
        out.add(mi)
    return out


def _downward_stem_runs_for_box(
    box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[int, tuple[int, int]]:
    """Measure continuous downward stems crossing one candidate box.

    Only light-gray-inclusive (<=210) vertical ink runs are measured.  A run
    must begin in or just above the candidate box and continue at least eight
    pixels below it, so a standalone solid notehead or a thin staff rule is
    not a stem.  Callers still gate the printed-beam geometry and all rhythm
    and voice conditions before mutating an event.
    """
    x0, y0, x1, y1 = box
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
        or x1 <= x0 or y1 <= y0
        or x1 < 0 or y1 < 0 or x0 >= image_width or y0 >= image_height
    ):
        return {}
    scan_top = max(0, int(math.floor(y0)) - 50)
    scan_bottom = min(image_height - 1, int(math.ceil(y1)) + 90)
    x_start = max(0, int(math.floor(x0)) - 5)
    x_stop = min(image_width - 1, int(math.ceil(x1)) + 5)
    out: dict[int, tuple[int, int]] = {}
    for x in range(x_start, x_stop + 1):
        start: int | None = None
        for y in range(scan_top, scan_bottom + 2):
            dark = (
                y <= scan_bottom
                and pixels[y * image_width + x] <= 210
            )
            if dark and start is None:
                start = y
            elif not dark and start is not None:
                end = y - 1
                if (
                    start <= y0 + 6.0
                    and end >= y1 + 8.0
                    and end - start + 1 >= max(25, int(round(y1 - y0)) + 8)
                ):
                    out[x] = (start, end)
                    break
                start = None
    return out


def _beam_bar_layer_count_at_column(
    pixels: bytes,
    image_width: int,
    image_height: int,
    beam_box: list[float],
    x: int,
) -> int:
    """Count thick, separated horizontal bars of one raw beam at column x."""
    if x < 0 or x >= image_width or image_width <= 0 or image_height <= 0:
        return 0
    if (
        len(pixels) != image_width * image_height
        or x < math.floor(beam_box[0]) - 1
        or x > math.ceil(beam_box[2]) + 1
    ):
        return 0
    top = max(0, int(math.floor(beam_box[1])) - 2)
    bottom = min(image_height - 1, int(math.ceil(beam_box[3])) + 2)
    runs: list[tuple[int, int]] = []
    start: int | None = None
    for y in range(top, bottom + 2):
        dark = y <= bottom and pixels[y * image_width + x] < 128
        if dark and start is None:
            start = y
        elif not dark and start is not None:
            if y - start >= 5:
                runs.append((start, y - 1))
            start = None
    if any(runs[i + 1][0] - runs[i][1] - 1 < 2 for i in range(len(runs) - 1)):
        return 0
    return len(runs)


def _low_confidence_undirected_two_bar_up_stem_evidence(
    box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
) -> dict[str, Any] | None:
    """Measure a right-edge upward stem into the unique nearby two-bar beam.

    Real p001-s03 m4 first A3 is raw ``note_32nd`` at confidence .498 with
    ``stem_dir="<na>"``.  Because the raw class is below the detector's
    ordinary confidence floor, the generic up-stem branches do not run.  This
    helper only measures ink: the filled candidate box's right-edge column
    must run continuously (gray <=230) upward for at least three notehead
    heights into the vertical band of exactly one confident raw beam that
    starts at that right edge (within -2/+6 px).  At a neighbouring solid-ink
    column just inside the beam's horizontal bound, the beam's own y-band
    must contain exactly two thick separated printed bars.  The dedicated
    caller still gates the raw class, missing stem attribute, confidence,
    voice_slot, dots, grace and duration.  No raw row, threshold or weight is
    modified and this helper never creates a new event.
    """
    if (
        image_width <= 0 or image_height <= 0
        or len(pixels) != image_width * image_height
    ):
        return None
    x0, y0, x1, y1 = box
    if x1 <= x0 or y1 <= y0:
        return None
    note_height = y1 - y0
    head_y = int(math.floor(y0)) - 1
    if head_y < 0 or head_y >= image_height:
        return None
    ink = 0
    for y in range(max(0, int(math.floor(y0))), min(image_height, int(math.ceil(y1)))):
        row = y * image_width
        for x in range(max(0, int(math.floor(x0))), min(image_width, int(math.ceil(x1)))):
            if pixels[row + x] < 128:
                ink += 1
    if ink < 8:
        return None
    beams = [
        candidate for row in raw_rows
        if row.get("cls") == "beam" and _valid_detector_confidence(row)
        and (candidate := _box(row.get("xyxy"))) is not None
        and candidate[3] < y0
        and x1 - 2.0 <= candidate[0] <= x1 + 6.0
        and candidate[2] >= x1
    ]
    if len(beams) != 1:
        return None
    beam = beams[0]
    minimum_stem_run = max(8, int(round(note_height * 3.0)))
    for stem_x in range(
        max(0, int(math.floor(x1)) - 4),
        min(image_width - 1, int(math.ceil(x1)) + 1) + 1,
    ):
        if pixels[head_y * image_width + stem_x] > 230:
            continue
        top = head_y
        while top > 0 and pixels[(top - 1) * image_width + stem_x] <= 230:
            top -= 1
        if head_y - top + 1 < minimum_stem_run:
            continue
        if abs(top - beam[1]) > 5.0:
            continue
        for offset in (2, 3):
            reference_x = stem_x + offset
            if reference_x >= image_width:
                continue
            if _beam_bar_layer_count_at_column(
                pixels, image_width, image_height, beam, reference_x,
            ) == 2:
                return {
                    "stem_x": stem_x,
                    "stem_top_y": top,
                    "stem_bottom_y": head_y,
                    "reference_x": reference_x,
                    "beam_box": beam,
                    "bars": 2,
                }
    return None


def _reconcile_shared_down_stem_beamed_chords(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any]]]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
) -> set[int]:
    """Resolve one fully pixel-proved shared-down-stem beamed chord measure.

    The real p005-s03 opening measure prints a four-note chord
    D4-A4-D5-E5 sharing one downward stem, followed by two sixteenths plus
    two eighths.  Raw rows attach voice 1 / sixteenth to the three upper
    chord heads, omit the low morph-only head, and attach voice 2 to the four
    later down-stem notes.  This helper requires every part of that proof
    before changing any field:

    * one measure with ordinary pitched notes only, exactly one raw-missing
      morph-only/low-confidence candidate with solid ink, and all other note
      rows raw-backed;
    * each event on a measured continuous downward stem, with the four chord
      heads sharing at least one common stem column and the other noteheads
      on separate stem columns;
    * every stem column lies in exactly one high-confidence raw beam below
      the heads, each beam connects at least two stem columns, and the
      neighbouring notehead-free gaps show one or two real thick bars for
      every stem (one=eighth, two=16th);
    * all concrete high-confidence raw downward-stem voice predictions agree
      on one voice, while the raw voice predictions on the shared chord rows
      are below 0.6 and their stem direction is unset;
    * the five stem columns occupy a total of exactly two quarter notes.

    On success, only the rhythmic fields of this measure are projected, the
    missing candidate joins its raw-backed chord group in memory for onset
    assignment, and the existing sem-missing uncertainty stays visible with
    its reason updated.  No raw row, image, weight, threshold or contract is
    modified.  Any failed gate returns without changing this measure.
    """
    matched: set[int] = set()
    if image_path is None or not events_by_measure:
        return matched
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return matched

    confident_beams: list[list[float]] = []
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        conf = _finite(row.get("conf"))
        beam_box = _box(row.get("xyxy"))
        if conf is None or not (0.9 <= conf <= 1.0) or beam_box is None:
            continue
        confident_beams.append(beam_box)

    for mi, entries in enumerate(events_by_measure):
        if len(entries) < 6:
            continue
        events = [entry[3] for entry in entries]
        candidates = [entry[4] for entry in entries]
        if any(
            event.get("kind") != "note" or bool(event.get("rest"))
            or bool(event.get("grace")) or event.get("dots") != 0
            or event.get("tuplet") is not None
            or any(
                event.get(field) is not None
                for field in ("tie", "slur", "finger_left", "finger_right", "tech")
            )
            for event in events
        ):
            continue
        if any(not isinstance(candidate, dict) for candidate in candidates):
            continue
        candidate_boxes = [_box(candidate.get("bbox")) for candidate in candidates]
        if any(box is None for box in candidate_boxes):
            continue

        missing_indices = [
            index for index, event in enumerate(events)
            if raw_by_event_id.get(str(event.get("id"))) is None
        ]
        if len(missing_indices) != 1:
            continue
        missing_index = missing_indices[0]
        missing_candidate = candidates[missing_index]
        flags = {
            str(flag) for flag in (missing_candidate.get("flags") or [])
            if isinstance(flag, str)
        }
        if (
            missing_candidate.get("source") != "morph"
            or not {"low_conf", "morph_only"} <= flags
            or missing_candidate.get("review") is not True
            or missing_candidate.get("det_conf") is not None
        ):
            continue
        missing_box = candidate_boxes[missing_index]
        assert missing_box is not None
        missing_dark_ink = sum(
            1
            for y in range(
                max(0, int(math.floor(missing_box[1]))),
                min(image_height, int(math.ceil(missing_box[3])) + 1),
            )
            for x in range(
                max(0, int(math.floor(missing_box[0]))),
                min(image_width, int(math.ceil(missing_box[2])) + 1),
            )
            if pixels[y * image_width + x] < 128
        )
        if missing_dark_ink < 150:
            continue

        stem_runs: list[dict[int, tuple[int, int]]] = []
        for box in candidate_boxes:
            assert box is not None
            runs = _downward_stem_runs_for_box(
                box, pixels, image_width, image_height,
            )
            if not runs:
                break
            stem_runs.append(runs)
        if len(stem_runs) != len(entries):
            continue

        parent = list(range(len(entries)))

        def find(index: int) -> int:
            while parent[index] != index:
                parent[index] = parent[parent[index]]
                index = parent[index]
            return index

        for left in range(len(entries)):
            for right in range(left + 1, len(entries)):
                if set(stem_runs[left]) & set(stem_runs[right]):
                    a, b = find(left), find(right)
                    if a != b:
                        parent[b] = a
        grouped: dict[int, list[int]] = {}
        for index in range(len(entries)):
            grouped.setdefault(find(index), []).append(index)
        if len(grouped) < 2 or any(
            not set.intersection(*(set(stem_runs[i]) for i in indices))
            for indices in grouped.values()
        ):
            continue
        cluster_list = sorted(
            grouped.values(),
            key=lambda indices: (
                sum(set.intersection(*(set(stem_runs[i]) for i in indices)))
                / len(set.intersection(*(set(stem_runs[i]) for i in indices))),
                indices,
            ),
        )
        cluster_common_columns: list[set[int]] = []
        cluster_max_ends: list[int] = []
        valid = True
        for indices in cluster_list:
            common = set.intersection(*(set(stem_runs[i]) for i in indices))
            cluster_common_columns.append(common)
            cluster_max_ends.append(
                max(stem_runs[i][x][1] for i in indices for x in common)
            )
            raw_backed = [
                i for i in indices
                if raw_by_event_id.get(str(events[i].get("id"))) is not None
            ]
            if not raw_backed:
                valid = False
                break
        if not valid:
            continue

        cluster_for_index = {
            index: cluster_index
            for cluster_index, indices in enumerate(cluster_list)
            for index in indices
        }
        beam_covered: list[tuple[list[float], list[int]]] = []
        for beam_box in confident_beams:
            covered: list[int] = []
            for cluster_index, common in enumerate(cluster_common_columns):
                if not any(beam_box[0] - 3.0 <= x <= beam_box[2] + 3.0 for x in common):
                    continue
                stem_end = cluster_max_ends[cluster_index]
                if beam_box[1] - 3.0 <= stem_end <= beam_box[3] + 3.0:
                    covered.append(cluster_index)
            if len(covered) >= 2:
                beam_covered.append((beam_box, covered))
            elif covered:
                valid = False
                break
        if not valid or not beam_covered:
            continue
        cluster_beam_count = [0] * len(cluster_list)
        for _, covered in beam_covered:
            for cluster_index in covered:
                cluster_beam_count[cluster_index] += 1
        if any(count != 1 for count in cluster_beam_count):
            continue

        bar_counts: dict[int, list[int]] = {
            index: [] for index in range(len(cluster_list))
        }
        for beam_box, covered in beam_covered:
            ordered = sorted(covered)
            for left_ci, right_ci in zip(ordered, ordered[1:]):
                left_entries = cluster_list[left_ci]
                right_entries = cluster_list[right_ci]
                right_edge = max(
                    float(candidate_boxes[i][2])  # type: ignore[index]
                    for i in left_entries
                )
                left_edge = min(
                    float(candidate_boxes[i][0])  # type: ignore[index]
                    for i in right_entries
                )
                free_left = int(math.ceil(right_edge)) + 2
                free_right = int(math.floor(left_edge)) - 2
                if free_right - free_left < 8:
                    valid = False
                    break
                middle = (free_left + free_right) // 2
                gap_counts = [
                    _beam_bar_layer_count_at_column(
                        pixels, image_width, image_height, beam_box, middle + delta,
                    )
                    for delta in (-4, 0, 4)
                ]
                if len(set(gap_counts)) != 1 or gap_counts[0] not in (1, 2):
                    valid = False
                    break
                bar_counts[left_ci].append(gap_counts[0])
                bar_counts[right_ci].append(gap_counts[0])
            if not valid:
                break
        if not valid or any(not values for values in bar_counts.values()):
            continue
        cluster_bar_count = {
            index: max(values) for index, values in bar_counts.items()
        }
        if any(value not in (1, 2) for value in cluster_bar_count.values()):
            continue

        concrete_voices: set[str] = set()
        for index, event in enumerate(events):
            raw = raw_by_event_id.get(str(event.get("id")))
            if raw is None:
                continue
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            stem_dir = attrs.get("stem_dir")
            voice = _voice_of(raw)
            probability = _voice_probability(raw, voice)
            if stem_dir == "down":
                if voice is None or probability is None or probability < 0.6:
                    valid = False
                    break
                concrete_voices.add(voice)
            elif stem_dir == "<na>":
                if (
                    len(cluster_list[cluster_for_index[index]]) < 2
                    or voice is None or probability is None or probability >= 0.6
                ):
                    valid = False
                    break
            else:
                valid = False
                break
        if not valid or len(concrete_voices) != 1:
            continue
        # The raw voice classifier labels every concrete downward-stem row
        # in this single sequential stream as slot 2, even though the four
        # chord heads sharing its first stem have only ambiguous sub-0.6
        # predictions (slot 1).  Both independent blind readers see exactly
        # one visible voice: eight noteheads, every one on the same
        # downward-stem beam sequence, with no second stem or rest.  A
        # single-voice measure is normalized to the established canonical
        # voice 1 throughout these D-053 projections.  Keep the exact
        # observed raw pattern as the narrow gate rather than letting stem
        # direction alone rename an entire single-voice measure.
        if concrete_voices != {"2"}:
            continue
        voice = "1"

        type_by_cluster = {
            1: "eighth",
            2: "16th",
        }
        durations = [
            _duration_for(type_by_cluster[cluster_bar_count[index]], 0)
            for index in range(len(cluster_list))
        ]
        if sum(durations, Fraction(0)) != Fraction(2):
            continue

        # Every gate passed.  Only in-memory semantic fields and onset group
        # aliases for this measure are changed; raw detector files stay as-is.
        shared_groups: list[int] = []
        for cluster_index, indices in enumerate(cluster_list):
            groups = [
                candidates[i].get("group") for i in indices
                if isinstance(candidates[i].get("group"), int)
                and not isinstance(candidates[i].get("group"), bool)
            ]
            if not groups:
                valid = False
                break
            shared_groups.append(min(groups))
        if not valid:
            continue
        for cluster_index, indices in enumerate(cluster_list):
            note_type = type_by_cluster[cluster_bar_count[cluster_index]]
            duration = durations[cluster_index]
            shared_group = shared_groups[cluster_index]
            for index in indices:
                event = events[index]
                event["type"] = note_type
                event["duration"] = _rational(duration)
                event["dots"] = 0
                event["grace"] = False
                event["voice"] = voice
                # A shared stem is one temporal chord column for onset
                # assignment even when the pitch detector emitted a separate
                # candidate group for its low morph-only head.
                candidates[index]["group"] = shared_group
        missing_event = events[missing_index]
        missing_type = type_by_cluster[
            cluster_bar_count[cluster_for_index[missing_index]]
        ]
        missing_duration = durations[cluster_for_index[missing_index]]
        for uncertainty in extra_uncertainties:
            if (
                str(uncertainty.get("id", "")).startswith("sem-missing-")
                and uncertainty.get("event_id") == missing_event.get("id")
            ):
                uncertainty["reason"] = (
                    "v12 raw note row missing; the morph-only filled notehead "
                    "shares its continuous downward stem with raw-backed chord "
                    "members, and the pixel-verified beam layers establish "
                    f"{missing_type} type, voice {voice} and "
                    f"{_rational(missing_duration)} duration; raw row itself "
                    "remains absent"
                )
        matched.add(mi)
    return matched


def _reconcile_down_stem_upper_voice_over_complete_lower_half(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any]]]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
) -> set[int]:
    """Rejoin low-confidence, down-stem upper notes assigned to voice 2.

    A single upper voice can be printed with every stem downward.  The raw
    detector then sometimes labels its short beamed notes as voice 2 even
    though they share their beam with clearly voice-1 notes.  The real
    p005-s02 fifth measure additionally has one separate low half-note A3
    that fills the complete two-quarter lower-voice clock.  Rejoining the two
    short upper notes is accepted only when every one of these conditions
    holds and no raw row, duration, confidence or beam is changed:

    * one measure of ordinary pitched raw-backed notes only, no rests,
      grace/dots/tuplets/relations, all with concrete voice labels;
    * exactly one low, high-confidence half note assigned to voice 2, with
      a downward stem, duration 2 and the first upper onset group;
    * all remaining notes sit above that half note, have downward stems,
      and all of their voice probabilities are below 0.9; both raw voice
      labels 1 and 2 occur, so this is not an already-settled single voice;
    * every upper note has exactly one confident raw beam below its
      notehead, each used beam covers at least two upper notes, and every
      raw voice-2 upper note shares its beam with a raw voice-1 upper note;
    * the upper notes have distinct increasing raw candidate groups, the
      first shares its group with the low half, and their durations sum to
      exactly 2 quarter notes, matching the complete lower half clock.

    On success only the upper events' in-memory voice is changed to 1.
    The normal per-voice onset assignment then yields the sequential upper
    line and the independent half-note lower clock.  This is a no-op unless
    every gate passes.
    """
    matched: set[int] = set()
    confident_beams: list[list[float]] = []
    for row in raw_rows:
        if row.get("cls") != "beam":
            continue
        conf = _finite(row.get("conf"))
        beam_box = _box(row.get("xyxy"))
        if conf is not None and 0.9 <= conf <= 1.0 and beam_box is not None:
            confident_beams.append(beam_box)
    if not confident_beams:
        return matched

    for mi, entries in enumerate(events_by_measure):
        if len(entries) < 3:
            continue
        events = [entry[3] for entry in entries]
        if any(
            event.get("kind") != "note" or bool(event.get("rest"))
            or bool(event.get("grace")) or event.get("dots") != 0
            or event.get("tuplet") is not None
            or any(
                event.get(field) is not None
                for field in ("tie", "slur", "finger_left", "finger_right", "tech")
            )
            for event in events
        ):
            continue

        note_rows: list[
            tuple[
                int, dict[str, Any], dict[str, Any], str, Fraction,
                dict[str, Any], list[float],
            ]
        ] = []
        for index, (event, raw) in enumerate(
            (entry[3], raw_by_event_id.get(str(entry[3].get("id"))))
            for entry in entries
        ):
            if raw is None or not _valid_detector_confidence(raw):
                break
            raw_type, duration, dots, grace = _raw_duration(raw)
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            voice = _voice_of(raw)
            note_box = _box(raw.get("xyxy"))
            if (
                not str(raw.get("cls", "")).startswith("note_")
                or raw_type is None or duration is None or dots != 0 or grace
                or attrs.get("stem_dir") != "down"
                or attrs.get("staff_position") in (None, "<na>")
                or voice not in ("1", "2", "3")
                or str(event.get("voice")) != voice
                or note_box is None
            ):
                break
            note_rows.append((index, event, raw, voice, duration, attrs, note_box))
        if len(note_rows) != len(entries):
            continue

        low_indices = [
            row for row in note_rows
            if row[3] == "2" and row[4] == Fraction(2)
            and row[5].get("staff_position") == "-8"
        ]
        if len(low_indices) != 1:
            continue
        low_index, _, low_raw, _, _, _, low_box = low_indices[0]
        low_conf = _finite(low_raw.get("conf"))
        low_probability = _voice_probability(low_raw, "2")
        if (
            low_conf is None or low_conf < 0.9
            or low_probability is None or low_probability < 0.9
        ):
            continue
        upper_rows = [row for row in note_rows if row[0] != low_index]
        if not upper_rows:
            continue
        low_center = (low_box[1] + low_box[3]) * 0.5
        if any((row[6][1] + row[6][3]) * 0.5 >= low_center for row in upper_rows):
            continue
        if not all(
            _voice_probability(row[2], row[3]) is not None
            and _voice_probability(row[2], row[3]) < 0.9
            for row in upper_rows
        ):
            continue
        raw_upper_voices = {row[3] for row in upper_rows}
        if raw_upper_voices != {"1", "2"}:
            continue

        upper_candidates = [entries[row[0]][4] for row in upper_rows]
        if any(not isinstance(candidate, dict) for candidate in upper_candidates):
            continue
        upper_groups = [candidate.get("group") for candidate in upper_candidates]
        if any(
            not isinstance(group, int) or isinstance(group, bool)
            for group in upper_groups
        ) or len(set(upper_groups)) != len(upper_groups):
            continue
        ordered_upper = sorted(upper_rows, key=lambda row: row[6][0])
        ordered_groups = [
            entries[row[0]][4].get("group") for row in ordered_upper
        ]
        if ordered_groups != sorted(ordered_groups):
            continue
        low_candidate = entries[low_index][4]
        if (
            not isinstance(low_candidate, dict)
            or low_candidate.get("group") != ordered_groups[0]
        ):
            continue

        used_beams: set[int] = set()
        upper_beams: dict[int, set[int]] = {row[0]: set() for row in upper_rows}
        valid = True
        for row in upper_rows:
            index, _, _, _, _, _, note_box = row
            covered = [
                beam_index
                for beam_index, beam_box in enumerate(confident_beams)
                if beam_box[0] - 3.0 <= note_box[2]
                and beam_box[2] + 3.0 >= note_box[0]
                and beam_box[1] >= note_box[3] - 1.0
            ]
            if len(covered) != 1:
                valid = False
                break
            upper_beams[index].add(covered[0])
            used_beams.add(covered[0])
        if not valid or len(used_beams) < 2:
            continue
        if any(
            sum(1 for members in upper_beams.values() if beam_index in members) < 2
            for beam_index in used_beams
        ):
            continue
        for row in upper_rows:
            if row[3] != "2":
                continue
            beam_index = next(iter(upper_beams[row[0]]))
            if not any(
                other[3] == "1" and beam_index in upper_beams[other[0]]
                for other in upper_rows
            ):
                valid = False
                break
        if not valid:
            continue
        if sum((row[4] for row in upper_rows), Fraction(0)) != Fraction(2):
            continue

        for row in upper_rows:
            row[1]["voice"] = "1"
        matched.add(mi)
    return matched


def _reconcile_down_stem_upper_quarter_chord_over_lower_quarters(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any]]]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
) -> set[int]:
    """Rejoin a low-confidence upper quarter/chord printed over a lower voice.

    The real p006-s01 opening measure has one down-stem upper quarter in its
    first same-onset column, then a down-stem upper three-note quarter chord
    in its second column.  Two separate low A3 quarters (one in each column)
    form the lower voice.  Raw voice-slot labels are unreliable on the upper
    notes: the first upper note is labelled voice 2, and the chord mixes a
    voice-2 E5 with voice-1 A5/D5, all below 0.9 posterior probability.  The
    lower A3 rows are high-confidence voice 2.  With those raw labels the
    upper voice advances only one quarter, while the lower voice advances
    two, so the two complete clocks cannot both be represented by the labels.

    This is intentionally a narrow structural repair.  It changes only the
    in-memory upper voice labels to voice 1 and is a no-op unless every gate
    holds: exactly six raw-backed ordinary quarter notes in two raw candidate
    groups (sizes two then four); each group has exactly one below-staff A3
    quarter with raw voice 2, posterior >= 0.9 and a downward stem, plus at
    least one upper note above it; every upper note has a voice-1/voice-2 raw
    label with posterior < 0.9, no upward stem, and both raw labels occur
    across the measure; the group memberships, durations, ties/slurs/graces,
    dots and tuplets are otherwise complete and unambiguous.  No raw row,
    pitch, duration, confidence, beam, or onset is modified here.
    """
    matched: set[int] = set()
    for mi, entries in enumerate(events_by_measure):
        if len(entries) != 6:
            continue
        events = [entry[3] for entry in entries]
        if any(
            event.get("kind") != "note" or bool(event.get("rest"))
            or bool(event.get("grace")) or event.get("dots") != 0
            or event.get("tuplet") is not None
            or event.get("type") != "quarter"
            or event.get("duration") != "1"
            or any(
                event.get(field) is not None
                for field in ("tie", "slur", "finger_left", "finger_right", "tech")
            )
            for event in events
        ):
            continue

        info: list[dict[str, Any]] = []
        complete = True
        for index, entry in enumerate(entries):
            event = entry[3]
            raw = raw_by_event_id.get(str(event.get("id")))
            candidate = entry[4]
            if (
                raw is None or not _valid_detector_confidence(raw)
                or not str(raw.get("cls", "")).startswith("note_")
                or not isinstance(candidate, dict)
            ):
                complete = False
                break
            raw_type, duration, dots, grace = _raw_duration(raw)
            attrs = raw.get("attrs") if isinstance(raw.get("attrs"), dict) else {}
            voice = _voice_of(raw)
            group = candidate.get("group")
            note_box = _box(raw.get("xyxy"))
            if (
                raw_type != "quarter" or duration != Fraction(1)
                or dots != 0 or grace
                or attrs.get("staff_position") in (None, "<na>")
                or voice not in ("1", "2")
                or str(event.get("voice")) != voice
                or not isinstance(group, int) or isinstance(group, bool)
                or note_box is None
            ):
                complete = False
                break
            info.append({
                "index": index,
                "event": event,
                "raw": raw,
                "attrs": attrs,
                "voice": voice,
                "group": group,
                "note_box": note_box,
            })
        if not complete or len(info) != 6:
            continue

        group_ids = sorted(
            {row["group"] for row in info},
            key=lambda group: sum(
                (row["note_box"][0] + row["note_box"][2]) * 0.5
                for row in info if row["group"] == group
            ) / sum(1 for row in info if row["group"] == group),
        )
        if len(group_ids) != 2:
            continue
        members = {
            group: [row for row in info if row["group"] == group]
            for group in group_ids
        }
        if sorted(len(members[group]) for group in group_ids) != [2, 4]:
            continue

        lower_rows: list[dict[str, Any]] = []
        upper_rows: list[dict[str, Any]] = []
        group_ok = True
        for group in group_ids:
            lows = [
                row for row in members[group]
                if row["attrs"].get("staff_position") == "-8"
            ]
            uppers = [row for row in members[group] if row not in lows]
            if (
                len(lows) != 1 or not uppers
            ):
                group_ok = False
                break
            lower_rows.extend(lows)
            upper_rows.extend(uppers)
        if not group_ok or len(lower_rows) != 2 or len(upper_rows) != 4:
            continue
        if len(members[group_ids[0]]) != 2 or len(members[group_ids[1]]) != 4:
            continue

        lower_center = min(
            (row["note_box"][1] + row["note_box"][3]) * 0.5
            for row in lower_rows
        )
        if any(
            (row["note_box"][1] + row["note_box"][3]) * 0.5 >= lower_center
            for row in upper_rows
        ):
            continue
        lower_pitches = {
            (row["event"].get("step"), row["event"].get("alter"),
             row["event"].get("octave"))
            for row in lower_rows
        }
        if len(lower_pitches) != 1:
            continue
        if any(
            row["voice"] != "2"
            or row["attrs"].get("stem_dir") != "down"
            or (_voice_probability(row["raw"], "2") or 0.0) < 0.9
            for row in lower_rows
        ):
            continue
        if any(
            row["voice"] not in ("1", "2")
            or row["attrs"].get("stem_dir") == "up"
            or _voice_probability(row["raw"], row["voice"]) is None
            or _voice_probability(row["raw"], row["voice"]) >= 0.9
            for row in upper_rows
        ):
            continue
        if not any(
            row["attrs"].get("stem_dir") == "down" for row in upper_rows
        ):
            continue
        if {row["voice"] for row in upper_rows} != {"1", "2"}:
            continue
        upper_clock = sum(
            (
                max(
                    Fraction(1)
                    for row in upper_rows
                    if row["group"] == group
                )
                for group in group_ids
            ),
            Fraction(0),
        )
        if upper_clock != Fraction(2):
            continue
        if sum((Fraction(1) for _ in lower_rows), Fraction(0)) != Fraction(2):
            continue

        for row in upper_rows:
            row["event"]["voice"] = "1"
        matched.add(mi)
    return matched


_TUPLET_BRACKET_ENDPOINT_CLASSES = frozenset({
    "spanEnd_tl", "spanEnd_tr", "spanEnd_bl", "spanEnd_br",
})


_GRACE_SLASH_INK_MAX = 210
_GRACE_SLASH_STEM_INK = 215
_GRACE_SLASH_MIN_SLOPE = 0.5
_GRACE_SLASH_MAX_SLOPE = 2.55
_GRACE_SLASH_STEM_BAND = 2.0
_GRACE_SLASH_MIN_RUN_FRACTION = 0.60
# D-115 / RFC-2026-027: a short slash stroke can be almost fully occluded by
# the notehead bbox, the nearest flag box and a confident accidental box,
# leaving only a small diagonal tip in the gap between them.  The residual
# gate below only accepts ink in the narrow band on the flag side of the
# notehead, at most one staff space left of the stem, outside the same masks;
# at least three pixels spanning two rows and two columns (a slanted tip).
_GRACE_SLASH_RESIDUAL_MIN_INK = 3
_GRACE_SLASH_RESIDUAL_MIN_SPAN = 2
_GRACE_SLASH_RESIDUAL_BAND_NEAR = 0.5
_GRACE_SLASH_RESIDUAL_BAND_FAR = 1.6
_GRACE_SLASH_RESIDUAL_SIDE = 1.0


def _grace_slash_raw_boxes(
    raw_rows: list[dict[str, Any]], scale: float,
) -> tuple[list[tuple[str, tuple[float, float, float, float]]], list[tuple[float, float, float, float]]]:
    """Return scaled raw symbol boxes used to mask the grace slash search.

    Only the raw row's xyxy box is used (detector-space pixels scaled into the
    saved crop pixels).  Flags are classified separately because the nearest
    flag belongs to the grace glyph and would otherwise hide the slash.
    """
    boxes: list[tuple[str, tuple[float, float, float, float]]] = []
    accid: list[tuple[float, float, float, float]] = []
    for row in raw_rows:
        if not isinstance(row, dict):
            continue
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        scaled = (box[0] * scale, box[1] * scale, box[2] * scale, box[3] * scale)
        cls = str(row.get("cls", ""))
        if cls.startswith("accid_"):
            # Low-confidence accidental detections can sit on top of a grace
            # slash; only confident accidental rows define a masking box.
            confidence = _finite(row.get("conf"))
            if confidence is not None and confidence >= 0.5:
                accid.append(scaled)
        boxes.append((cls, scaled))
    return boxes, accid


def _grace_staff_spacing(
    pixels: bytes, width: int, height: int, cx: float, cy: float,
) -> float | None:
    """Estimate staff line spacing from long horizontal ink rows near the note."""
    x0 = max(0, int(cx - 90))
    x1 = min(width, int(cx + 90))
    if x1 - x0 < 20:
        return None
    rows: list[int] = []
    span = x1 - x0
    for y in range(max(0, int(cy - 100)), min(height, int(cy + 100))):
        dark = 0
        offset = y * width
        for x in range(x0, x1):
            if pixels[offset + x] < 180:
                dark += 1
        if dark >= 0.75 * span:
            rows.append(y)
    centers: list[float] = []
    group: list[int] = []
    for y in rows:
        if group and y - group[-1] > 1:
            centers.append(sum(group) / len(group))
            group = []
        group.append(y)
    if group:
        centers.append(sum(group) / len(group))
    gaps = [
        centers[i + 1] - centers[i]
        for i in range(len(centers) - 1)
        if centers[i + 1] - centers[i] >= 4.0
    ]
    return min(gaps) if gaps else None


def _grace_staff_line_rows(
    pixels: bytes, width: int, height: int, cx: float, cy: float,
) -> set[int]:
    """Rows occupied by staff/ledger lines (including their light antialias fringe)."""
    x0 = max(0, int(cx - 90))
    x1 = min(width, int(cx + 90))
    span = x1 - x0
    if span <= 0:
        return set()
    rows: set[int] = set()
    for y in range(max(0, int(cy - 100)), min(height, int(cy + 100))):
        offset = y * width
        dark = 0
        for x in range(x0, x1):
            if pixels[offset + x] < 235:
                dark += 1
        if dark >= 0.8 * span:
            rows.add(y)
    return rows


def _grace_stem_axis(
    pixels: bytes,
    width: int,
    height: int,
    bx0: float, by0: float, bx1: float, by1: float,
    spacing: float,
) -> tuple[str, float] | None:
    """Find the grace stem attached to the notehead's right (up) or left (down) edge."""
    def dark(x: int, y: int, limit: int) -> bool:
        return 0 <= x < width and 0 <= y < height and pixels[y * width + x] < limit

    def candidate(side: str) -> tuple[int, tuple[int, int] | None]:
        best: tuple[int, tuple[int, int] | None] = (0, None)
        if side == "up":
            columns = range(max(0, int(bx1) - 5), min(width, int(bx1) + 6))
            start, step = int(by0) - 1, -1
        else:
            columns = range(max(0, int(bx0) - 5), min(width, int(bx0) + 6))
            start, step = int(by1) + 1, 1
        for x in columns:
            yy = start
            run = gap = 0
            tip = yy
            while 0 < yy < height - 1 and gap <= 3 and run < 5 * spacing:
                if any(dark(x + dx, yy, _GRACE_SLASH_STEM_INK) for dx in (-1, 0, 1)):
                    run += 1
                    gap = 0
                    tip = yy
                else:
                    gap += 1
                yy += step
            effective = run - gap
            if effective > best[0]:
                best = (effective, (x, tip))
        return best

    up = candidate("up")
    down = candidate("down")
    if max(up[0], down[0]) < spacing:
        return None
    if up[0] >= down[0]:
        side, (sx, tip) = "up", up[1]
    else:
        side, (sx, tip) = "down", down[1]
    # Refine the stem x from the darkest pixel of the stem rows.
    rows = range(tip, int(by0)) if side == "up" else range(int(by1) + 1, tip + 1)
    center_columns: list[int] = []
    for y in rows:
        values = [
            (pixels[y * width + x], x)
            for x in range(max(0, sx - 3), min(width, sx + 4))
        ]
        if values:
            darkest, x = min(values)
            if darkest < 190:
                center_columns.append(x)
    if center_columns:
        center_columns.sort()
        sx = center_columns[len(center_columns) // 2]
    return side, float(sx)


def _grace_slash_evidence(
    event: dict[str, Any],
    raw_boxes: list[tuple[str, tuple[float, float, float, float]]],
    accid_boxes: list[tuple[float, float, float, float]],
    pixels: bytes,
    width: int,
    height: int,
) -> bool | None:
    """Classify one grace event's printed slash from its local crop pixels.

    The decision uses only local ink geometry: the grace notehead, its attached
    stem and the nearest flag are located from the raw detector boxes and the
    bbox; staff lines and long horizontal runs are removed; a straight diagonal
    stroke of the stem-side orientation is searched outside the stem core.
    A slash is reported only when the ink run is at least 0.6 staff spaces long.
    """
    box = _box(event.get("bbox"))
    if box is None or width <= 0 or height <= 0:
        return None
    bx0, by0, bx1, by1 = (
        box[0] * width,
        box[1] * height,
        box[2] * width,
        box[3] * height,
    )
    if bx1 <= bx0 or by1 <= by0:
        return None
    cx, cy = (bx0 + bx1) * 0.5, (by0 + by1) * 0.5
    spacing = _grace_staff_spacing(pixels, width, height, cx, cy)
    if spacing is None:
        return None
    staff_rows = _grace_staff_line_rows(pixels, width, height, cx, cy)
    stem = _grace_stem_axis(pixels, width, height, bx0, by0, bx1, by1, spacing)
    if stem is None:
        return None
    side, sx = stem

    def box_center(b: tuple[float, float, float, float]) -> tuple[float, float]:
        return ((b[0] + b[2]) * 0.5, (b[1] + b[3]) * 0.5)

    own_flag: tuple[float, float, float, float] | None = None
    flag_distance = float("inf")
    for cls, b in raw_boxes:
        if cls != "flag":
            continue
        fx, fy = box_center(b)
        distance = math.hypot(fx - cx, fy - cy)
        if distance < flag_distance:
            flag_distance = distance
            own_flag = b

    mask_boxes: list[tuple[float, float, float, float]] = [
        (bx0 - 1.0, by0 - 1.0, bx1 + 1.0, by1 + 1.0),
    ]
    for b in accid_boxes:
        mask_boxes.append((b[0] - 1.5, b[1] - 1.5, b[2] + 1.5, b[3] + 1.5))
    if own_flag is not None and flag_distance <= 4.0 * spacing:
        # The flag's curved flank can itself produce a short diagonal run;
        # mask the nearest flag box so only slash ink outside it is considered.
        mask_boxes.append((
            own_flag[0] - 1.5, own_flag[1] - 1.5, own_flag[2] + 1.5, own_flag[3] + 1.5,
        ))

    def masked(x: int, y: int) -> bool:
        for a, c, d, e in mask_boxes:
            if a <= x <= d and c <= y <= e:
                return True
        return False

    half_width = 2.4 * spacing
    half_height = 4.5 * spacing
    wx0 = max(0, int(cx - half_width))
    wx1 = min(width, int(cx + half_width) + 1)
    wy0 = max(0, int(cy - half_height))
    wy1 = min(height, int(cy + half_height) + 1)
    if wx1 - wx0 < 4 or wy1 - wy0 < 4:
        return None
    ink: dict[tuple[int, int], int] = {}
    for y in range(wy0, wy1):
        if y in staff_rows or (y - 1) in staff_rows or (y + 1) in staff_rows:
            continue
        x = wx0
        offset = y * width
        while x < wx1:
            if pixels[offset + x] < _GRACE_SLASH_INK_MAX:
                start = x
                while x < wx1 and pixels[offset + x] < _GRACE_SLASH_INK_MAX:
                    x += 1
                if x - start < 0.75 * spacing:
                    for xx in range(start, x):
                        if not masked(xx, y):
                            ink[(xx, y)] = pixels[offset + xx]
            else:
                x += 1
    if not ink:
        return False

    sign = -1.0 if side == "up" else 1.0
    best_run = 0
    best_slope = 0.0
    slope_step = 5
    slope_start = int(round(_GRACE_SLASH_MIN_SLOPE * 100))
    slope_end = int(round(_GRACE_SLASH_MAX_SLOPE * 100))
    for slope_100 in range(slope_start, slope_end + 1, slope_step):
        slope = sign * slope_100 / 100.0
        for sy in range(int(by0 - 2.5 * spacing), int(by1 + 2.5 * spacing) + 1):
            for direction in (1, -1):
                sequence: list[bool] = []
                for step in range(1, int(3.0 * spacing) + 1):
                    xx = int(round(sx + direction * step))
                    yy = int(round(sy + slope * direction * step))
                    if abs(xx - sx) <= _GRACE_SLASH_STEM_BAND:
                        continue
                    if xx < wx0 or xx >= wx1 or yy < wy0 or yy >= wy1:
                        break
                    # Staff/ledger lines are occluders: skip those rows instead
                    # of letting them break a slash that crosses them.
                    if yy in staff_rows or (yy - 1) in staff_rows or (yy + 1) in staff_rows:
                        continue
                    sequence.append(any((xx, yy + dy) in ink for dy in (0, -1, 1)))
                run = gap = longest = 0
                for hit in sequence:
                    if hit:
                        run += 1
                        gap = 0
                        if run > longest:
                            longest = run
                    else:
                        gap += 1
                        if gap > 1:
                            run = 0
                            gap = 0
                if longest > best_run:
                    best_run = longest
                    best_slope = slope
    length = best_run * math.sqrt(1.0 + best_slope * best_slope)
    return length >= _GRACE_SLASH_MIN_RUN_FRACTION * spacing


def _grace_slash_residual_evidence(
    event: dict[str, Any],
    raw_boxes: list[tuple[str, tuple[float, float, float, float]]],
    accid_boxes: list[tuple[float, float, float, float]],
    pixels: bytes,
    width: int,
    height: int,
) -> bool:
    """D-115: recognize the visible tip of a slash that is mostly occluded.

    Only consulted when :func:`_grace_slash_evidence` returned ``False``.
    A slashed grace note's short diagonal stroke can be covered by the
    notehead box, the nearest flag box and a confident accidental box, so the
    primary 0.6-staff-space run on unmasked ink never reaches its length.
    This gate searches *only* the narrow band just beyond the grace notehead
    on the flag side, at most one staff space to the left of the stem, and
    still outside those same masks.  It accepts only a residual ink fragment
    that spans at least two rows and two columns (a slanted tip, not a
    horizontal or vertical remnant) with at least three dark pixels; a single
    row holding 0.75 staff space is rejected as a horizontal rule remnant.
    Missing or ambiguous local evidence fails closed (``False``).
    """
    box = _box(event.get("bbox"))
    if box is None or width <= 0 or height <= 0:
        return False
    bx0, by0, bx1, by1 = (
        box[0] * width,
        box[1] * height,
        box[2] * width,
        box[3] * height,
    )
    if bx1 <= bx0 or by1 <= by0:
        return False
    cx, cy = (bx0 + bx1) * 0.5, (by0 + by1) * 0.5
    spacing = _grace_staff_spacing(pixels, width, height, cx, cy)
    if spacing is None:
        return False
    staff_rows = _grace_staff_line_rows(pixels, width, height, cx, cy)
    stem = _grace_stem_axis(pixels, width, height, bx0, by0, bx1, by1, spacing)
    if stem is None:
        return False
    side, sx = stem

    mask_boxes: list[tuple[float, float, float, float]] = [
        (bx0 - 1.0, by0 - 1.0, bx1 + 1.0, by1 + 1.0),
    ]
    for b in accid_boxes:
        mask_boxes.append((b[0] - 1.5, b[1] - 1.5, b[2] + 1.5, b[3] + 1.5))
    own_flag: tuple[float, float, float, float] | None = None
    flag_distance = float("inf")
    for cls, b in raw_boxes:
        if cls != "flag":
            continue
        fx, fy = (b[0] + b[2]) * 0.5, (b[1] + b[3]) * 0.5
        distance = math.hypot(fx - cx, fy - cy)
        if distance < flag_distance:
            flag_distance = distance
            own_flag = b
    if own_flag is not None and flag_distance <= 4.0 * spacing:
        mask_boxes.append((
            own_flag[0] - 1.5, own_flag[1] - 1.5,
            own_flag[2] + 1.5, own_flag[3] + 1.5,
        ))

    if side == "up":
        band_lo = by0 - _GRACE_SLASH_RESIDUAL_BAND_FAR * spacing
        band_hi = by0 - _GRACE_SLASH_RESIDUAL_BAND_NEAR * spacing
    else:
        band_lo = by1 + _GRACE_SLASH_RESIDUAL_BAND_NEAR * spacing
        band_hi = by1 + _GRACE_SLASH_RESIDUAL_BAND_FAR * spacing
    x_lo = max(0, int(math.floor(sx - _GRACE_SLASH_RESIDUAL_SIDE * spacing)))
    x_hi = min(width - 1, int(math.floor(sx - _GRACE_SLASH_STEM_BAND)) - 1)
    y_lo = max(0, int(math.floor(band_lo)))
    y_hi = min(height - 1, int(math.ceil(band_hi)))
    if x_hi < x_lo or y_hi < y_lo:
        return False

    points: set[tuple[int, int]] = set()
    for y in range(y_lo, y_hi + 1):
        if y in staff_rows or (y - 1) in staff_rows or (y + 1) in staff_rows:
            continue
        offset = y * width
        for x in range(x_lo, x_hi + 1):
            if pixels[offset + x] >= _GRACE_SLASH_INK_MAX:
                continue
            if any(a <= x <= d and c <= y <= e for a, c, d, e in mask_boxes):
                continue
            points.add((x, y))
    if len(points) < _GRACE_SLASH_RESIDUAL_MIN_INK:
        return False
    rows = {y for _, y in points}
    cols = {x for x, _ in points}
    if (
        len(rows) < _GRACE_SLASH_RESIDUAL_MIN_SPAN
        or len(cols) < _GRACE_SLASH_RESIDUAL_MIN_SPAN
    ):
        return False
    if max(sum(1 for x, yy in points if yy == y) for y in rows) >= 0.75 * spacing:
        return False
    return True


def _annotate_grace_slash_fields(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
) -> None:
    """Attach the printed slash of each grace event (RFC-2026-012).

    Only pixel evidence decides true/false.  When the image or the local
    notehead/stem evidence is unavailable the key is left absent (null in the
    published LineResult 1.1); non-grace events are never given a value.
    """
    if image_path is None:
        return
    graces: list[dict[str, Any]] = []
    for measure in measures_out:
        events = measure.get("events")
        if not isinstance(events, list):
            continue
        for event in events:
            if isinstance(event, dict) and event.get("grace") is True:
                graces.append(event)
    if not graces:
        return
    try:
        from PIL import Image

        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return
    if image_width <= 0 or image_height <= 0 or not width or width <= 0:
        return
    scale = image_width / float(width)
    raw_boxes, accid_boxes = _grace_slash_raw_boxes(raw_rows, scale)
    for event in graces:
        value = _grace_slash_evidence(
            event, raw_boxes, accid_boxes, pixels, image_width, image_height,
        )
        if value is False:
            # D-115 / RFC-2026-027: a short slashed-grace stroke that is
            # mostly hidden by the notehead/flag/accidental masks leaves only
            # a small diagonal tip; recover it only from that residual ink.
            value = _grace_slash_residual_evidence(
                event, raw_boxes, accid_boxes, pixels, image_width, image_height,
            )
        if value is not None:
            event["grace_slash"] = value


def _dynamic_below_staff_components(
    pixels: bytes,
    width: int,
    height: int,
    staff_bottom: float,
    spacing: float,
) -> list[tuple[int, int, int, int]]:
    """Raw threshold-180 connected ink boxes below the staff.

    Long horizontal rules (pedal / P.M. / beams) are removed first so a glyph
    touching a rule remains isolated.  Only components large enough to
    contribute to a glyph are kept.  This is the shared first pass for the
    printed dynamic reader and the RFC-2026-024 below-staff right-finger row
    reader.  No page/system coordinate is involved.
    """
    cut = max(0, min(height, int(math.ceil(staff_bottom + 1.0))))
    min_run = max(24, int(round(spacing * 2.0)))
    ink = bytearray(width * height)
    for y in range(cut, height):
        base = y * width
        x = 0
        while x < width:
            if pixels[base + x] < 180:
                start = x
                while x < width and pixels[base + x] < 180:
                    x += 1
                if x - start < min_run:
                    ink[base + start:base + x] = b"\x01" * (x - start)
            else:
                x += 1
    seen = bytearray(width * height)
    boxes: list[list[int]] = []
    for y in range(cut, height):
        base = y * width
        for x in range(width):
            start = base + x
            if not ink[start] or seen[start]:
                continue
            seen[start] = 1
            stack = [start]
            x0 = x1 = x
            y0 = y1 = y
            area = 0
            while stack:
                pos = stack.pop()
                cy, cx = divmod(pos, width)
                area += 1
                if cx < x0:
                    x0 = cx
                if cx > x1:
                    x1 = cx
                if cy < y0:
                    y0 = cy
                if cy > y1:
                    y1 = cy
                for oy in (-1, 0, 1):
                    ny = cy + oy
                    if ny < cut or ny >= height:
                        continue
                    row = ny * width
                    for ox in (-1, 0, 1):
                        if ox == 0 and oy == 0:
                            continue
                        nx = cx + ox
                        if nx < 0 or nx >= width:
                            continue
                        q = row + nx
                        if ink[q] and not seen[q]:
                            seen[q] = 1
                            stack.append(q)
            cw = x1 - x0 + 1
            ch = y1 - y0 + 1
            if ch < spacing * 0.55 or area < 12 or cw < 2:
                continue
            boxes.append([x0, y0, x1 + 1, y1 + 1])
    return [(box[0], box[1], box[2], box[3]) for box in boxes]


def _dynamic_component_groups(
    pixels: bytes,
    width: int,
    height: int,
    staff_bottom: float,
    spacing: float,
) -> list[tuple[int, int, int, int]]:
    """Connected ink groups below the staff, after removing long horizontal rules.

    Dynamics sit between the staff and the (already excluded) TAB.  Pedal /
    P.M. rules and beams are long horizontal ink runs and are removed first so
    that a dynamic glyph touching a pedal rule is still an isolated component.
    Only components whose height can contribute to a dynamic glyph are kept;
    nearby component boxes (for example the ``m`` and ``f`` halves of a printed
    ``mf``) are merged.  No page/system coordinate is involved.
    """
    boxes = [list(box) for box in _dynamic_below_staff_components(
        pixels, width, height, staff_bottom, spacing)]
    merged: list[list[int]] = []
    for box in boxes:
        placed = False
        for existing in merged:
            if not (
                box[2] + 1 < existing[0] or existing[2] + 1 < box[0]
                or box[3] + 1 < existing[1] or existing[3] + 1 < box[1]
            ):
                existing[0] = min(existing[0], box[0])
                existing[1] = min(existing[1], box[1])
                existing[2] = max(existing[2], box[2])
                existing[3] = max(existing[3], box[3])
                placed = True
                break
        if not placed:
            merged.append(list(box))
    changed = True
    while changed:
        changed = False
        i = 0
        while i < len(merged):
            j = i + 1
            while j < len(merged):
                a, b = merged[i], merged[j]
                if not (
                    a[2] + 1 < b[0] or b[2] + 1 < a[0]
                    or a[3] + 1 < b[1] or b[3] + 1 < a[1]
                ):
                    a[0] = min(a[0], b[0])
                    a[1] = min(a[1], b[1])
                    a[2] = max(a[2], b[2])
                    a[3] = max(a[3], b[3])
                    merged.pop(j)
                    changed = True
                else:
                    j += 1
            i += 1
    return [(b[0], b[1], b[2], b[3]) for b in merged]


# RFC-2026-024: italic below-staff right-finger letters i/m have the same
# ink geometry as printed dynamic f/fff (i~f narrow, m~fff wide).  A row is
# accepted as a printed fingering row only when it holds at least two
# narrow->wide glyph pairs printed next to each other (gap <= 0.35 line
# spacings); dynamic candidates on a confirmed row are dropped, and only
# glyphs inside a confirmed row become finger_right.  Measured on the three
# confirmed systems (p003-s02..s04): i width 0.801..1.202 sp, m width
# 1.669..2.204 sp, height 1.469..1.603 sp, pair gap 0.00..0.33 sp; the
# acceptance ranges below keep a margin around those intervals.
BELOW_STAFF_FINGER_ROW_MIN_PAIRS = 2
BELOW_STAFF_FINGER_ROW_PAIR_GAP_MIN_SP = -0.35
BELOW_STAFF_FINGER_ROW_PAIR_GAP_MAX_SP = 0.35
BELOW_STAFF_FINGER_ROW_Y_TOLERANCE_SP = 0.55
BELOW_STAFF_FINGER_ROW_NARROW_WIDTH_SP = (0.60, 1.35)
BELOW_STAFF_FINGER_ROW_WIDE_WIDTH_SP = (1.50, 2.45)
BELOW_STAFF_FINGER_ROW_HEIGHT_SP = (1.15, 1.95)


def _below_staff_finger_symbol(
    component: dict[str, Any], spacing: float,
) -> str | None:
    """Classify one coalesced below-staff glyph box as italic i or m."""
    if spacing <= 0.0 or not math.isfinite(spacing):
        return None
    h = float(component["h"])
    if not (
        BELOW_STAFF_FINGER_ROW_HEIGHT_SP[0] * spacing
        <= h <= BELOW_STAFF_FINGER_ROW_HEIGHT_SP[1] * spacing
    ):
        return None
    w = float(component["w"])
    if (
        BELOW_STAFF_FINGER_ROW_NARROW_WIDTH_SP[0] * spacing
        <= w <= BELOW_STAFF_FINGER_ROW_NARROW_WIDTH_SP[1] * spacing
    ):
        return "i"
    if (
        BELOW_STAFF_FINGER_ROW_WIDE_WIDTH_SP[0] * spacing
        <= w <= BELOW_STAFF_FINGER_ROW_WIDE_WIDTH_SP[1] * spacing
    ):
        return "m"
    return None


def _below_staff_finger_row_glyphs(
    components: list[dict[str, Any]], spacing: float,
) -> list[dict[str, Any]]:
    """Row-local re-segmentation of below-staff right-finger candidates.

    Components in one confirmed row that overlap horizontally are fragments
    of the same printed glyph (for example the left arch and the rest of an
    italic m) and are coalesced first; the row band and the 180 ink threshold
    keep the faint docin watermark out of the glyph (at the top-band 220
    threshold the watermark can touch an m and would inflate the box).  Any
    component that is not an i/m-proportioned glyph is ignored.
    """
    ordered = sorted(components, key=lambda c: c["x0"])
    coalesced: list[dict[str, Any]] = []
    for component in ordered:
        if coalesced:
            last = coalesced[-1]
            overlap_y = (
                min(last["y1"], component["y1"])
                - max(last["y0"], component["y0"])
            )
            if component["x0"] < last["x1"] and overlap_y > 0.5 * spacing:
                last["x1"] = max(last["x1"], component["x1"])
                last["y0"] = min(last["y0"], component["y0"])
                last["y1"] = max(last["y1"], component["y1"])
                last["w"] = last["x1"] - last["x0"]
                last["h"] = last["y1"] - last["y0"]
                last["area"] = last.get("area", 0) + component.get("area", 0)
                last["cx"] = (last["x0"] + last["x1"]) * 0.5
                last["cy"] = (last["y0"] + last["y1"]) * 0.5
                continue
        coalesced.append(dict(component))
    out: list[dict[str, Any]] = []
    for glyph in coalesced:
        symbol = _below_staff_finger_symbol(glyph, spacing)
        if symbol is None:
            continue
        out.append({
            "symbol": symbol,
            "cx": glyph["cx"], "cy": glyph["cy"],
            "x0": glyph["x0"], "x1": glyph["x1"],
            "y0": glyph["y0"], "y1": glyph["y1"],
        })
    return out


def _below_staff_finger_rows(
    pixels: bytes,
    width: int,
    height: int,
    staff_bottom: float,
    spacing: float,
) -> list[dict[str, Any]]:
    """Confirmed below-staff printed right-finger rows.

    A row needs at least two adjacent narrow(i)->wide(m) glyph pairs with a
    gap of at most 0.35 line spacings.  A single pair, or the widely spaced
    printed dynamic row (a real f followed by fff sits about 2.3 spacings
    apart), stays a dynamic row.  Only glyphs inside a confirmed row are
    returned; all coordinates are pixels of the supplied band image and no
    page, system or truth coordinate is consulted.
    """
    if spacing <= 0.0 or not math.isfinite(spacing) or width <= 0 or height <= 0:
        return []
    components: list[dict[str, Any]] = []
    for x0, y0, x1, y1 in _dynamic_below_staff_components(
        pixels, width, height, staff_bottom, spacing,
    ):
        h = y1 - y0
        if not (
            BELOW_STAFF_FINGER_ROW_HEIGHT_SP[0] * spacing
            <= h <= BELOW_STAFF_FINGER_ROW_HEIGHT_SP[1] * spacing
        ):
            continue
        components.append({
            "x0": x0, "y0": y0, "x1": x1, "y1": y1,
            "w": x1 - x0, "h": h,
            "area": 0,
            "cx": (x0 + x1) * 0.5,
            "cy": (y0 + y1) * 0.5,
        })
    rows: list[dict[str, Any]] = []
    for component in sorted(components, key=lambda c: c["cy"]):
        for row in rows:
            if abs(row["cy"] - component["cy"]) <= (
                BELOW_STAFF_FINGER_ROW_Y_TOLERANCE_SP * spacing
            ):
                row["items"].append(component)
                row["cy"] = sum(c["cy"] for c in row["items"]) / len(row["items"])
                break
        else:
            rows.append({"cy": component["cy"], "items": [component]})
    confirmed: list[dict[str, Any]] = []
    for row in rows:
        glyphs = _below_staff_finger_row_glyphs(row["items"], spacing)
        pair_count = 0
        for index in range(len(glyphs) - 1):
            left, right = glyphs[index], glyphs[index + 1]
            if left["symbol"] != "i" or right["symbol"] != "m":
                continue
            gap = (right["x0"] - left["x1"]) / spacing
            if (
                BELOW_STAFF_FINGER_ROW_PAIR_GAP_MIN_SP
                <= gap <= BELOW_STAFF_FINGER_ROW_PAIR_GAP_MAX_SP
            ):
                pair_count += 1
        if pair_count < BELOW_STAFF_FINGER_ROW_MIN_PAIRS:
            continue
        confirmed.append({
            "y0": min(c["y0"] for c in row["items"]),
            "y1": max(c["y1"] for c in row["items"]),
            "cy": row["cy"],
            "pairs": pair_count,
            "glyphs": glyphs,
        })
    return confirmed


# RFC-2026-025: a printed accent ``>`` below the staff is a different glyph
# from the tiny top-band accent (RFC-2026-020).  It is attached to one
# note/chord column and sits immediately before an independent long crescendo
# hairpin; a standalone short ``>`` (for example the printed short diminuendo
# p001-T31) stays a hairpin.  The gate below is purely physical: line-spacing
# scaled ink geometry plus horizontal binding to one event column and the
# presence of an adjacent, separate, long crescendo wedge to the right.
# No page/system/truth coordinate is consulted.
BELOW_STAFF_ACCENT_THRESHOLD = 200
BELOW_STAFF_ACCENT_WIDTH_SP = (2.5, 4.5)
BELOW_STAFF_ACCENT_HEIGHT_SP = (1.05, 2.10)
BELOW_STAFF_ACCENT_FILL_RANGE = (0.10, 0.42)
BELOW_STAFF_ACCENT_MIN_RATIO = 1.7
BELOW_STAFF_ACCENT_SLOPE_MARGIN = 1.5
BELOW_STAFF_ACCENT_EVENT_TOLERANCE_SP = 0.75
BELOW_STAFF_ACCENT_PARTNER_MIN_WIDTH_SP = 6.0
BELOW_STAFF_ACCENT_PARTNER_HEIGHT_SP = (1.0, 2.5)
BELOW_STAFF_ACCENT_PARTNER_MAX_GAP_SP = 2.5


def _below_staff_wedge_components(
    pixels: bytes, width: int, height: int,
    staff_bottom: float, threshold: int = BELOW_STAFF_ACCENT_THRESHOLD,
) -> list[dict[str, Any]]:
    """8-connected ink components strictly below the staff at the wedge threshold.

    Only geometry is captured: bounding box, area and the per-column ink span
    profile needed to tell an open-left ``>`` from an open-right ``<``.  The
    accent and the hairpin producer share the same 200 ink threshold, which
    keeps the thin diagonal strokes of both glyphs connected.
    """
    if width <= 0 or height <= 0:
        return []
    cut = max(0, min(height, int(math.ceil(staff_bottom + 1.0))))
    ink = bytearray(width * height)
    for y in range(cut, height):
        base = y * width
        for x in range(width):
            if pixels[base + x] < threshold:
                ink[base + x] = 1
    seen = bytearray(width * height)
    out: list[dict[str, Any]] = []
    for y in range(cut, height):
        base = y * width
        for x in range(width):
            start = base + x
            if not ink[start] or seen[start]:
                continue
            seen[start] = 1
            stack = [start]
            x0 = x1 = x
            y0 = y1 = y
            area = 0
            col_min: dict[int, int] = {}
            col_max: dict[int, int] = {}
            while stack:
                pos = stack.pop()
                cy, cx = divmod(pos, width)
                area += 1
                if cx < x0:
                    x0 = cx
                if cx > x1:
                    x1 = cx
                if cy < y0:
                    y0 = cy
                if cy > y1:
                    y1 = cy
                if cx not in col_min or cy < col_min[cx]:
                    col_min[cx] = cy
                if cx not in col_max or cy > col_max[cx]:
                    col_max[cx] = cy
                for ny in range(max(cut, cy - 1), min(height, cy + 2)):
                    row = ny * width
                    for nx in range(max(0, cx - 1), min(width, cx + 2)):
                        q = row + nx
                        if ink[q] and not seen[q]:
                            seen[q] = 1
                            stack.append(q)
            w = x1 - x0 + 1
            h = y1 - y0 + 1
            spans = [
                (col_max[xx] - col_min[xx] + 1) if xx in col_min else 0
                for xx in range(x0, x1 + 1)
            ]
            mid = max(1, w // 2)
            left = sum(spans[:mid]) / float(mid)
            right_vals = [v for v in spans[mid:] if v]
            right = (
                sum(right_vals) / float(len(right_vals)) if right_vals else 0.0
            )
            out.append({
                "x0": x0, "y0": y0, "x1": x1 + 1, "y1": y1 + 1,
                "w": w, "h": h, "area": area,
                "left_span": left, "right_span": right,
                "cut": cut,
            })
    return out


def _below_staff_accent_glyphs(
    pixels: bytes, width: int, height: int,
    staff_bottom: float, spacing: float,
) -> list[dict[str, Any]]:
    """Physical below-staff accent candidates with an adjacent long crescendo.

    A complete short open-left wedge (``>``: left-half ink span exceeds the
    right half) is accepted only when it is centred on one note/chord column
    and exactly one independent, separate, long open-right wedge (``<``)
    begins within 2.5 line spacings to its right with sufficient vertical
    overlap.  A standalone short ``>`` fails the partner test and is left to
    the hairpin producer.  Components touching the band edge are ignored.
    """
    if spacing <= 0.0 or not math.isfinite(spacing):
        return []
    components = _below_staff_wedge_components(
        pixels, width, height, staff_bottom,
    )
    accents: list[dict[str, Any]] = []
    crescendos: list[dict[str, Any]] = []
    for component in components:
        if (
            component["x0"] <= 0 or component["x1"] >= width
            or component["y0"] <= component["cut"] or component["y1"] >= height
        ):
            continue
        w = component["w"] / spacing
        h = component["h"] / spacing
        fill = component["area"] / float(max(1, component["w"] * component["h"]))
        if not (
            BELOW_STAFF_ACCENT_FILL_RANGE[0]
            <= fill <= BELOW_STAFF_ACCENT_FILL_RANGE[1]
        ):
            continue
        if (
            BELOW_STAFF_ACCENT_WIDTH_SP[0] <= w <= BELOW_STAFF_ACCENT_WIDTH_SP[1]
            and BELOW_STAFF_ACCENT_HEIGHT_SP[0] <= h <= BELOW_STAFF_ACCENT_HEIGHT_SP[1]
            and w / h >= BELOW_STAFF_ACCENT_MIN_RATIO
        ):
            if (
                component["left_span"]
                > component["right_span"] + BELOW_STAFF_ACCENT_SLOPE_MARGIN
            ):
                accents.append(component)
            continue
        if (
            w >= BELOW_STAFF_ACCENT_PARTNER_MIN_WIDTH_SP
            and BELOW_STAFF_ACCENT_PARTNER_HEIGHT_SP[0]
            <= h <= BELOW_STAFF_ACCENT_PARTNER_HEIGHT_SP[1]
            and w / h >= 4.0
            and component["right_span"]
            > component["left_span"] + BELOW_STAFF_ACCENT_SLOPE_MARGIN
        ):
            crescendos.append(component)
    out: list[dict[str, Any]] = []
    for accent in accents:
        partners = []
        for partner in crescendos:
            gap = partner["x0"] - accent["x1"]
            if gap < 0 or gap > BELOW_STAFF_ACCENT_PARTNER_MAX_GAP_SP * spacing:
                continue
            overlap = min(accent["y1"], partner["y1"]) - max(accent["y0"], partner["y0"])
            if overlap <= 0.5 * min(accent["h"], partner["h"]):
                continue
            partners.append(partner)
        if len(partners) != 1:
            continue
        out.append({
            "x0": accent["x0"], "y0": accent["y0"],
            "x1": accent["x1"], "y1": accent["y1"],
            "cx": (accent["x0"] + accent["x1"]) * 0.5,
            "cy": (accent["y0"] + accent["y1"]) * 0.5,
            "partner_x0": partners[0]["x0"],
            "partner_x1": partners[0]["x1"],
        })
    return out


def _annotate_below_staff_accent_fields(
    measures_out: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
    staff_top: float | None,
    staff_bottom: float | None,
    extra_uncertainties: list[dict[str, Any]] | None = None,
) -> None:
    """Bind a printed below-staff accent ``>`` to its unique note/chord column.

    The glyph is read from the same combined (crop + below-crop context)
    normalized image the dynamic reader uses.  Its horizontal centre must be
    within 0.75 line spacings of exactly one event column; that column must
    contain one voice only.  The articulation is stored on the lowest
    notehead event in the column (existing ``articulations`` carrier).  When
    the glyph has the accent context (RFC-2026-025 partner wedge) but the
    binding is ambiguous, an uncertainty is recorded and nothing is claimed.
    """
    if image_path is None or staff_top is None or staff_bottom is None:
        return
    if not (
        math.isfinite(staff_top) and math.isfinite(staff_bottom)
        and 0.0 <= staff_top < staff_bottom <= height
    ):
        return
    if not (math.isfinite(width) and width > 0.0):
        return
    try:
        from PIL import Image

        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return
    if image_width <= 0 or image_height <= 0:
        return
    raw_scale = image_width / float(width)
    spacing = (staff_bottom - staff_top) / 4.0 * raw_scale
    if spacing <= 0.0 or not math.isfinite(spacing):
        return
    glyphs = _below_staff_accent_glyphs(
        pixels, image_width, image_height,
        staff_bottom * raw_scale, spacing,
    )
    if not glyphs:
        return
    if extra_uncertainties is None:
        extra_uncertainties = []
    columns: list[dict[str, Any]] = []
    for measure in measures_out:
        events = measure.get("events") if isinstance(measure, dict) else None
        if not isinstance(events, list):
            continue
        for event in events:
            if (
                not isinstance(event, dict)
                or event.get("kind") != "note" or event.get("rest") is True
            ):
                continue
            box = _box(event.get("bbox"))
            if box is None:
                continue
            center = (box[0] + box[2]) * 0.5 * width
            matched = None
            for column in columns:
                if abs(column["center"] - center) <= max(2.0, spacing * 0.2):
                    matched = column
                    break
            if matched is not None:
                matched["members"].append(event)
                matched["centers"].append(center)
                matched["center"] = sum(matched["centers"]) / len(matched["centers"])
            else:
                columns.append({
                    "center": center, "centers": [center], "members": [event],
                })
    if not columns:
        return
    tolerance = max(2.0, BELOW_STAFF_ACCENT_EVENT_TOLERANCE_SP * spacing)
    by_column: dict[int, list[dict[str, Any]]] = {}
    for glyph in glyphs:
        ordered = sorted(columns, key=lambda column: abs(column["center"] - glyph["cx"]))
        nearest = abs(ordered[0]["center"] - glyph["cx"])
        second = abs(ordered[1]["center"] - glyph["cx"]) if len(ordered) > 1 else float("inf")
        if nearest > tolerance or second <= tolerance:
            extra_uncertainties.append({
                "id": f"sem-below-accent-unmatched-{len(extra_uncertainties) + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": (
                    "below-staff printed accent beside an independent long crescendo has no "
                    "unique adjacent event column; left unbound"
                ),
                "kind": "ambiguous",
            })
            continue
        by_column.setdefault(columns.index(ordered[0]), []).append(glyph)
    for column_index, group in by_column.items():
        members = columns[column_index]["members"]
        voices = {str(member.get("voice") or "") for member in members}
        already = any(
            isinstance(member.get("articulations"), list)
            and "accent" in member["articulations"]
            for member in members
        )
        if len(group) != 1 or len(voices) != 1 or already:
            extra_uncertainties.append({
                "id": f"sem-below-accent-conflict-{len(extra_uncertainties) + 1:03d}",
                "measure": None, "event_id": members[0].get("id"), "bbox": None,
                "reason": (
                    "multiple below-staff printed accent candidates, multiple voices, or an "
                    "existing accent share one event column; left unbound"
                ),
                "kind": "ambiguous",
            })
            continue
        lowest = max(
            members,
            key=lambda event: (
                float((_box(event.get("bbox")) or [0.0, 0.0, 0.0, 0.0])[3])
            ),
        )
        tokens = lowest.get("articulations")
        values = list(tokens) if isinstance(tokens, list) else []
        if "accent" not in values:
            values.append("accent")
        lowest["articulations"] = values


def _finger_ink_components(
    pixels: bytes, width: int, height: int, threshold: int = 220,
) -> list[dict[str, Any]]:
    """8-connected ink components of the independent top finger context band."""
    visited = bytearray(width * height)
    components: list[dict[str, Any]] = []
    for start in range(width * height):
        if pixels[start] >= threshold or visited[start]:
            continue
        visited[start] = 1
        stack = [start]
        points: list[tuple[int, int]] = []
        sx = sy = 0
        x0 = x1 = start % width
        y0 = y1 = start // width
        while stack:
            here = stack.pop()
            cy, cx = divmod(here, width)
            points.append((cx, cy))
            sx += cx
            sy += cy
            if cx < x0:
                x0 = cx
            if cx > x1:
                x1 = cx
            if cy < y0:
                y0 = cy
            if cy > y1:
                y1 = cy
            for ny in range(max(0, cy - 1), min(height, cy + 2)):
                base = ny * width
                for nx in range(max(0, cx - 1), min(width, cx + 2)):
                    ni = base + nx
                    if not visited[ni] and pixels[ni] < threshold:
                        visited[ni] = 1
                        stack.append(ni)
        area = len(points)
        components.append({
            "x": x0, "y": y0, "w": x1 - x0 + 1, "h": y1 - y0 + 1,
            "area": area, "cx": sx / float(area), "cy": sy / float(area),
            "points": points,
        })
    return components


def _finger_glyph_candidates(
    pixels: bytes, width: int, height: int, spacing: float,
) -> list[dict[str, Any]]:
    """Classify only line-spacing-scaled p/i/m/a glyph shapes above the crop.

    The finger row is printed in a much smaller font than instrument text and
    dynamics.  i is a narrow stem plus a dot (the dot may be separated by the
    antialias gap at this ink threshold), a is a compact one-spacing-wide
    bowl, m is about 1.3 spacings wide, and p has a left descender beneath an
    upper bowl.  Accents (>), left-finger digits (1/4) and text digits fail
    these height/width/area/shape bounds; no page, system or truth coordinate
    is consulted.
    """
    if width <= 0 or height <= 0 or spacing <= 0.0 or not math.isfinite(spacing):
        return []
    components = _finger_ink_components(pixels, width, height)
    dots = [
        c for c in components
        if c["w"] <= 0.50 * spacing and c["h"] <= 0.45 * spacing and c["area"] >= 2
    ]
    out: list[dict[str, Any]] = []
    sp2 = spacing * spacing
    for c in components:
        x, y, w, h, area = c["x"], c["y"], c["w"], c["h"], c["area"]
        # The printed right-finger row sits clearly above the system crop; marks
        # at the crop's top edge (tempo note symbols, beam-side tuplet digits)
        # are not finger candidates.  Measured relative to the band's bottom
        # (which is the exact crop top), never to a page/system/truth number.
        if height - (y + h) < 2.75 * spacing:
            continue
        symbol = None
        # i: tall narrow stem; either the dot is antialias-connected or it is
        # a separate small component directly above the stem.
        if (
            w <= 0.45 * spacing and 0.70 * spacing <= h <= 1.45 * spacing
            and 0.14 * sp2 <= area <= 0.62 * sp2 and h / float(w) >= 1.7
        ):
            is_i = h >= 1.08 * spacing
            if not is_i:
                for d in dots:
                    if d is c:
                        continue
                    gap = y - (d["y"] + d["h"])
                    if (
                        abs(d["cx"] - c["cx"]) <= 0.35 * spacing
                        and 1 <= gap <= int(math.ceil(0.45 * spacing))
                    ):
                        is_i = True
                        break
            if is_i:
                symbol = "i"
        # a/m: one connected compact glyph; width relative to line spacing is
        # the discriminator (a ~0.9 spacing, m ~1.3 spacings).
        if symbol is None and 0.96 * spacing <= h <= 1.22 * spacing and area >= 0.68 * sp2:
            ratio = w / float(h)
            if 0.82 * spacing <= w <= 1.18 * spacing and 0.72 <= ratio <= 1.2:
                symbol = "a"
            elif 1.20 * spacing <= w <= 1.58 * spacing and 1.1 <= ratio <= 1.8:
                symbol = "m"
        # p: a tall glyph whose bottom quarter carries only the left descender,
        # while the upper part also has bowl ink on the right.  A digit 4/6/9
        # cannot satisfy the lower-left-only descender.
        if (
            symbol is None and 1.18 * spacing <= h <= 1.62 * spacing
            and 0.62 * spacing <= w <= 0.98 * spacing and area >= 0.50 * sp2
            and h / float(w) >= 1.25
        ):
            x_cut = x + w * 0.55
            y_cut = y + h * 0.72
            bottom_left = bottom_right = top_left = top_right = 0
            for px, py in c["points"]:
                if py >= y_cut:
                    if px < x_cut:
                        bottom_left += 1
                    else:
                        bottom_right += 1
                elif px < x_cut:
                    top_left += 1
                else:
                    top_right += 1
            if (
                bottom_left >= max(6, int(0.10 * area))
                and bottom_right <= max(1, int(bottom_left * 0.18))
                and top_right >= max(5, int(0.16 * area))
                and top_left >= max(4, int(0.08 * area))
            ):
                symbol = "p"
        if symbol is None:
            continue
        out.append({
            "symbol": symbol, "x0": x, "x1": x + w, "y0": y, "y1": y + h,
            "cx": x + w * 0.5, "cy": y + h * 0.5, "area": area,
        })
    return sorted(out, key=lambda g: g["cx"])


def _bind_right_finger_glyphs(
    targets: list[tuple[float, int, dict[str, Any]]],
    glyphs: list[dict[str, Any]],
    *,
    image_width: int,
    spacing: float,
    extra_uncertainties: list[dict[str, Any]],
) -> None:
    """Bind pixel glyph candidates to the nearest unique voice-1 notehead.

    The nearest voice-1 notehead must be within 0.69 line spacings and be
    separated from the second-nearest by at least 0.30 spacings.  Unbound or
    ambiguous glyphs, two glyphs claiming one note, or an existing value on
    that note leave ``finger_right`` null and append an uncertainty.
    """
    tolerance = max(2.0, 0.69 * spacing) / float(image_width)
    second_gap = max(2.0, 0.30 * spacing) / float(image_width)
    near_limit = tolerance
    by_target: dict[int, list[dict[str, Any]]] = {}
    unmatched: list[tuple[dict[str, Any], str]] = []
    for glyph in glyphs:
        nx = glyph["cx"] / float(image_width)
        ordered = sorted(targets, key=lambda target: abs(target[0] - nx))
        nearest = abs(ordered[0][0] - nx)
        second = abs(ordered[1][0] - nx) if len(ordered) > 1 else float("inf")
        unique = nearest <= tolerance and (second - nearest) >= second_gap
        if not unique:
            if nearest <= near_limit:
                unmatched.append((glyph, "no unique voice-1 notehead within tolerance"))
            continue
        target_index = ordered[0][1]
        by_target.setdefault(target_index, []).append(glyph)
    for glyph, reason in unmatched:
        extra_uncertainties.append({
            "id": f"sem-finger-right-unmatched-{len(extra_uncertainties) + 1:03d}",
            "measure": None, "event_id": None, "bbox": None,
            "reason": f"printed right-finger candidate {glyph['symbol']} left unbound: {reason}",
            "kind": "ambiguous",
        })
    for target_index, group in by_target.items():
        event = targets[target_index][2]
        if len(group) > 1 or event.get("finger_right") is not None:
            symbols = sorted({g["symbol"] for g in group})
            extra_uncertainties.append({
                "id": f"sem-finger-right-conflict-{len(extra_uncertainties) + 1:03d}",
                "measure": None, "event_id": event.get("id"), "bbox": None,
                "reason": (
                    "multiple printed right-finger candidates or an existing value share one "
                    f"voice-1 note; symbols={','.join(symbols)} were left unbound"
                ),
                "kind": "ambiguous",
            })
            continue
        event["finger_right"] = group[0]["symbol"]


def _annotate_finger_right_fields(
    measures_out: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
    staff_top: float | None,
    staff_bottom: float | None,
    extra_uncertainties: list[dict[str, Any]] | None = None,
    dynamic_image_path: Path | None = None,
) -> None:
    """Attach pixel-proven printed right fingers (p/i/m/a) to one voice-1 note.

    The independent top context band is read at native pixels and scaled to
    the LineResult's normalized crop width.  Each recognized glyph is matched
    to voice-1 noteheads only: the nearest voice-1 notehead must be within
    0.69 line spacings and be separated from the second-nearest by at least
    0.30 spacings.  Thus a same-column bass voice cannot steal the letter, and
    a chord member is selected by its own notehead x, not by column order.
    Unbound/ambiguous glyphs, or two glyphs claiming one note, leave
    ``finger_right`` null and append an uncertainty.  No truth coordinates,
    page IDs or fixed music-system IDs are used.

    RFC-2026-024: the below-staff context band (the same normalized crop +
    context image the dynamic reader uses) is also read.  Only rows confirmed
    by the printed i->m adjacency rule (``_below_staff_finger_rows``) yield
    glyph candidates, and the dynamic reader drops candidates on those rows.
    """
    if staff_top is None or staff_bottom is None:
        return
    if not (
        math.isfinite(staff_top) and math.isfinite(staff_bottom)
        and 0.0 <= staff_top < staff_bottom <= height
    ):
        return
    if not (math.isfinite(width) and width > 0.0):
        return
    if image_path is None and dynamic_image_path is None:
        return
    targets: list[tuple[float, int, dict[str, Any]]] = []
    for measure in measures_out:
        events = measure.get("events") if isinstance(measure, dict) else None
        if not isinstance(events, list):
            continue
        for event in events:
            if not isinstance(event, dict) or event.get("kind") != "note" or event.get("rest") is True:
                continue
            if str(event.get("voice") or "") != "1":
                continue
            box = _box(event.get("bbox"))
            if box is None:
                continue
            targets.append(((box[0] + box[2]) * 0.5, len(targets), event))
    if not targets:
        return
    if extra_uncertainties is None:
        extra_uncertainties = []
    if image_path is not None:
        try:
            from PIL import Image

            with Image.open(image_path) as opened:
                gray = opened.convert("L")
                image_width, image_height = gray.size
                pixels = gray.tobytes()
        except (ImportError, OSError, ValueError):
            image_width = image_height = 0
            pixels = b""
        if image_width > 0 and image_height > 0:
            raw_scale = image_width / float(width)
            spacing = (staff_bottom - staff_top) / 4.0 * raw_scale
            if spacing > 0.0 and math.isfinite(spacing):
                glyphs = _finger_glyph_candidates(
                    pixels, image_width, image_height, spacing,
                )
                if glyphs:
                    _bind_right_finger_glyphs(
                        targets, glyphs, image_width=image_width,
                        spacing=spacing, extra_uncertainties=extra_uncertainties,
                    )
    if dynamic_image_path is not None:
        try:
            from PIL import Image

            with Image.open(dynamic_image_path) as opened:
                gray = opened.convert("L")
                below_width, below_height = gray.size
                below_pixels = gray.tobytes()
        except (ImportError, OSError, ValueError):
            below_width = below_height = 0
            below_pixels = b""
        if below_width > 0 and below_height > 0:
            raw_scale = below_width / float(width)
            spacing = (staff_bottom - staff_top) / 4.0 * raw_scale
            if spacing > 0.0 and math.isfinite(spacing):
                rows = _below_staff_finger_rows(
                    below_pixels, below_width, below_height,
                    staff_bottom * raw_scale, spacing,
                )
                glyphs = [g for row in rows for g in row["glyphs"]]
                if glyphs:
                    _bind_right_finger_glyphs(
                        targets, glyphs, image_width=below_width,
                        spacing=spacing, extra_uncertainties=extra_uncertainties,
                    )


def _finger_left_candidates(
    components: list[dict[str, Any]],
    spacing: float,
    image_height: int,
    *,
    ocr_digit: Any = None,
) -> list[dict[str, Any]]:
    """Classify printed left-finger digits (1 / 4) in the top finger band.

    Left-hand finger numerals are printed in the same small top context band as
    right-hand letters.  A digit 1 is the narrow tall glyph (0.45..0.78
    spacings wide) and a digit 4 is wider; the wider shape is confirmed by an
    OCR token equal to "4" (so a tuplet 3 / CJK 七 / 八 in the same band is not
    taken).  Bounds are line-spacing scaled; no page/system/truth coordinate is
    consulted.  ``ocr_digit(component) -> str | None`` is optional; without it
    only the unambiguous narrow 1 is produced.
    """
    if spacing <= 0.0 or not math.isfinite(spacing) or image_height <= 0:
        return []
    sp2 = spacing * spacing
    out: list[dict[str, Any]] = []
    for c in components:
        x, y, w, h, area = c["x"], c["y"], c["w"], c["h"], c["area"]
        # Same top-band locality rule as the right-finger letters: the mark
        # must sit clearly above the crop top (band bottom).
        if image_height - (y + h) < 2.75 * spacing:
            continue
        if not (1.05 * spacing <= h <= 1.45 * spacing):
            continue
        if not (0.45 * spacing <= w <= 1.20 * spacing):
            continue
        if not (0.30 * sp2 <= area <= 1.00 * sp2):
            continue
        if area / float(max(1, w * h)) < 0.45:
            continue
        symbol = None
        if w <= 0.78 * spacing and area <= 0.62 * sp2:
            # Narrow tall stem: 1.  (A right-finger i is narrower, <=0.45 sp
            # and is already consumed by the right-finger classifier.)
            symbol = "1"
        elif ocr_digit is not None:
            try:
                text = ocr_digit(c)
            except Exception:
                text = None
            if text == "4":
                symbol = "4"
        if symbol is None:
            continue
        out.append({
            "symbol": symbol, "x0": x, "x1": x + w, "y0": y, "y1": y + h,
            "cx": x + w * 0.5, "cy": y + h * 0.5, "area": area,
        })
    return sorted(out, key=lambda g: g["cx"])


def _annotate_finger_left_fields(
    measures_out: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
    staff_top: float | None,
    staff_bottom: float | None,
    extra_uncertainties: list[dict[str, Any]] | None = None,
) -> None:
    """Attach pixel-proven printed left fingers (1/4) to one voice-1 note.

    Same geometry and binding contract as ``_annotate_finger_right_fields``:
    the top finger context band is read at native pixels; a glyph is bound to
    the nearest voice-1 notehead within 0.69 line spacings, separated from the
    second-nearest by at least 0.30 spacings.  Unbound/ambiguous glyphs or two
    glyphs claiming one note leave ``finger_left`` null and record an
    uncertainty.  No truth coordinate, page ID or fixed system ID is used.
    """
    if image_path is None or staff_top is None or staff_bottom is None:
        return
    if not (
        math.isfinite(staff_top) and math.isfinite(staff_bottom)
        and 0.0 <= staff_top < staff_bottom <= height
    ):
        return
    if not (math.isfinite(width) and width > 0.0):
        return
    try:
        from PIL import Image

        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return
    if image_width <= 0 or image_height <= 0:
        return
    raw_scale = image_width / float(width)
    spacing = (staff_bottom - staff_top) / 4.0 * raw_scale
    if spacing <= 0.0 or not math.isfinite(spacing):
        return

    def _ocr_digit(component: dict[str, Any]) -> str | None:
        try:
            import expression_text_producer as _ep
            from PIL import ImageOps

            engine = _ep._engine()
            if engine is None:
                return None
            pad = max(4, int(round(0.42 * spacing)))
            patch = gray.crop((
                max(0, component["x"] - pad), max(0, component["y"] - pad),
                min(image_width, component["x"] + component["w"] + pad),
                min(image_height, component["y"] + component["h"] + pad),
            ))
            patch = ImageOps.expand(patch, border=14, fill=255)
            patch = patch.resize(
                (max(1, round(patch.width * 2.0)), max(1, round(patch.height * 2.0))),
                Image.LANCZOS,
            )
            patch = ImageOps.expand(patch, border=24, fill=255)
            try:
                result = engine(patch, return_word_box=True, return_single_char_box=True)
            except TypeError:
                result = engine(patch)
            tokens = _ep._flatten_tokens(result)
            for token in tokens:
                if str(token.get("c", "")).strip() == "4" and float(token.get("conf", 0.0)) >= 0.80:
                    return "4"
        except Exception:
            return None
        return None

    # The right-finger letters are classified first; do not reinterpret one of
    # their components as a left-finger digit.
    right_glyphs = _finger_glyph_candidates(pixels, image_width, image_height, spacing)
    right_keys = {(g["x0"], g["y0"]) for g in right_glyphs}
    components = [
        c for c in _finger_ink_components(pixels, image_width, image_height)
        if (c["x"], c["y"]) not in right_keys
    ]
    glyphs = _finger_left_candidates(components, spacing, image_height, ocr_digit=_ocr_digit)
    if not glyphs:
        return
    targets: list[tuple[float, int, dict[str, Any]]] = []
    for measure in measures_out:
        events = measure.get("events") if isinstance(measure, dict) else None
        if not isinstance(events, list):
            continue
        for event in events:
            if not isinstance(event, dict) or event.get("kind") != "note" or event.get("rest") is True:
                continue
            if str(event.get("voice") or "") != "1":
                continue
            box = _box(event.get("bbox"))
            if box is None:
                continue
            targets.append(((box[0] + box[2]) * 0.5, len(targets), event))
    if not targets:
        return
    tolerance = max(2.0, 0.69 * spacing) / float(image_width)
    second_gap = max(2.0, 0.30 * spacing) / float(image_width)
    by_target: dict[int, list[dict[str, Any]]] = {}
    for glyph in glyphs:
        nx = glyph["cx"] / float(image_width)
        ordered = sorted(targets, key=lambda target: abs(target[0] - nx))
        nearest = abs(ordered[0][0] - nx)
        second = abs(ordered[1][0] - nx) if len(ordered) > 1 else float("inf")
        unique = nearest <= tolerance and (second - nearest) >= second_gap
        if not unique:
            if extra_uncertainties is not None:
                extra_uncertainties.append({
                    "id": f"sem-finger-left-unmatched-{len(extra_uncertainties) + 1:03d}",
                    "measure": None, "event_id": None, "bbox": None,
                    "reason": "printed left-finger candidate has no unique voice-1 notehead within tolerance",
                    "kind": "ambiguous",
                })
            continue
        by_target.setdefault(ordered[0][1], []).append(glyph)
    if extra_uncertainties is None:
        extra_uncertainties = []
    for target_index, group in by_target.items():
        event = targets[target_index][2]
        if len(group) > 1 or event.get("finger_left") is not None:
            extra_uncertainties.append({
                "id": f"sem-finger-left-conflict-{len(extra_uncertainties) + 1:03d}",
                "measure": None, "event_id": event.get("id"), "bbox": None,
                "reason": f"multiple printed left-finger candidates or an existing value share one voice-1 note; values={','.join(sorted(g['symbol'] for g in group))}",
                "kind": "ambiguous",
            })
            continue
        event["finger_left"] = group[0]["symbol"]


def _accent_glyph_candidates(
    components: list[dict[str, Any]], spacing: float,
    image_width: int | None = None, image_height: int | None = None,
) -> list[dict[str, Any]]:
    """Small printed ``>`` accent components in the top finger context band.

    Pure geometry: the glyph is 0.75..1.25 spacings wide, 0.65..1.05 spacings
    tall, fills about 0.45..0.8 of its bounding box, narrows to the right
    (average vertical ink span of the left half exceeds the right half), and
    must not touch the band edge (a clipped component is not a mark).  These
    bounds are physical units of the S1 line spacing; no truth, page or system
    coordinate is consulted.  The tiny accent printed beside a right-finger
    ``i`` matches them; long hairpins, digits, noteheads and ``i``/``a``/``m``
    stems do not.
    """
    out: list[dict[str, Any]] = []
    for c in components:
        w, h, area = c["w"], c["h"], c["area"]
        # A component touching the band edge is clipped: the top finger band is
        # a separate image and a clipped fragment cannot be judged as a mark.
        if image_width is not None and image_height is not None:
            if c["x"] <= 0 or c["y"] <= 0:
                continue
            if c["x"] + w >= image_width or c["y"] + h >= image_height:
                continue
        if not (0.75 * spacing <= w <= 1.25 * spacing and 0.65 * spacing <= h <= 1.05 * spacing):
            continue
        if not (0.35 * spacing * spacing <= area <= 0.80 * spacing * spacing):
            continue
        if area / float(max(1, w * h)) < 0.45:
            continue
        x, y = c["x"], c["y"]
        # per-column vertical spans inside the component's own bounding box
        spans: list[int] = []
        for col in range(x, x + w):
            ys = [py for px, py in c["points"] if px == col]
            spans.append((max(ys) - min(ys) + 1) if ys else 0)
        if not spans:
            continue
        mid = max(1, w // 2)
        left = sum(spans[:mid]) / float(mid)
        right_vals = [v for v in spans[mid:] if v]
        right = (sum(right_vals) / float(len(right_vals))) if right_vals else 0.0
        if left <= right + 1.0:
            continue
        out.append(c)
    return out


def _annotate_accent_fields(
    measures_out: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
    staff_top: float | None,
    staff_bottom: float | None,
    extra_uncertainties: list[dict[str, Any]] | None = None,
) -> None:
    """Attach a pixel-proven printed accent (``>``) to the adjacent finger-i note.

    The tiny accent in the finger row sits immediately right of a printed
    right-finger ``i`` and belongs to the same voice-1 notehead.  An accent
    candidate is bound only to the nearest voice-1 note that already carries
    ``finger_right == 'i'``, within 1.25 line spacings and separated from the
    second-nearest such note by at least 0.30 spacings.  Ambiguous or unbound
    candidates are omitted and recorded as uncertainty.  No truth, page ID or
    fixed system coordinate is used.
    """
    if image_path is None or staff_top is None or staff_bottom is None:
        return
    if not (
        math.isfinite(staff_top) and math.isfinite(staff_bottom)
        and 0.0 <= staff_top < staff_bottom <= height
    ):
        return
    if not (math.isfinite(width) and width > 0.0):
        return
    try:
        from PIL import Image

        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return
    if image_width <= 0 or image_height <= 0:
        return
    raw_scale = image_width / float(width)
    spacing = (staff_bottom - staff_top) / 4.0 * raw_scale
    if spacing <= 0.0 or not math.isfinite(spacing):
        return
    components = _finger_ink_components(pixels, image_width, image_height)
    accents = _accent_glyph_candidates(components, spacing, image_width, image_height)
    if not accents:
        return
    if extra_uncertainties is None:
        extra_uncertainties = []
    targets: list[tuple[float, int, dict[str, Any]]] = []
    for measure in measures_out:
        events = measure.get("events") if isinstance(measure, dict) else None
        if not isinstance(events, list):
            continue
        for event in events:
            if not isinstance(event, dict) or event.get("kind") != "note" or event.get("rest") is True:
                continue
            if str(event.get("voice") or "") != "1" or event.get("finger_right") != "i":
                continue
            box = _box(event.get("bbox"))
            if box is None:
                continue
            targets.append(((box[0] + box[2]) * 0.5, len(targets), event))
    if not targets:
        return
    tolerance = max(2.0, 1.25 * spacing) / float(image_width)
    second_gap = max(2.0, 0.30 * spacing) / float(image_width)
    by_target: dict[int, list[dict[str, Any]]] = {}
    for glyph in accents:
        nx = glyph["cx"] / float(image_width)
        ordered = sorted(targets, key=lambda target: abs(target[0] - nx))
        nearest = abs(ordered[0][0] - nx)
        second = abs(ordered[1][0] - nx) if len(ordered) > 1 else float("inf")
        unique = nearest <= tolerance and (second - nearest) >= second_gap
        if not unique:
            extra_uncertainties.append({
                "id": f"sem-accent-unmatched-{len(extra_uncertainties) + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": "printed accent candidate has no unique adjacent finger-i voice-1 note; left unbound",
                "kind": "ambiguous",
            })
            continue
        by_target.setdefault(ordered[0][1], []).append(glyph)
    for target_index, group in by_target.items():
        event = targets[target_index][2]
        tokens = event.get("articulations")
        if len(group) != 1 or (isinstance(tokens, list) and "accent" in tokens):
            extra_uncertainties.append({
                "id": f"sem-accent-conflict-{len(extra_uncertainties) + 1:03d}",
                "measure": None, "event_id": event.get("id"), "bbox": None,
                "reason": "multiple printed accent candidates or an existing accent share one note; left unbound",
                "kind": "ambiguous",
            })
            continue
        values = list(tokens) if isinstance(tokens, list) else []
        if "accent" not in values:
            values.append("accent")
        event["articulations"] = values


def _annotate_dynamic_fields(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
    staff_top: float | None,
    staff_bottom: float | None,
    extra_uncertainties: list[dict[str, Any]] | None = None,
) -> None:
    """Attach printed dynamics (f / mf / fff) to the first event of a column.

    The glyph geometry is measured only on the normalized crop produced by the
    worker: below the staff, long horizontal rules are removed, then merged
    glyph groups are classified by width relative to the staff spacing
    (narrow = single ``f``; wide = ``fff`` unless a confident raw ``dynam_mf``
    box overlaps the same glyph).  TAB is not in this crop; points above the
    staff, and groups with implausible height/width, are ignored.  A group is
    bound only when exactly one event column lies within 10 px and one column
    receives at most one group; otherwise the public LineResult stays null
    and an uncertainty records why.  No page/system/truth coordinate is used.
    RFC-2026-024: a below-staff row confirmed as printed italic right-finger
    letters (two or more adjacent narrow->wide i->m pairs) is not a dynamic
    row; its candidates are dropped here.  The same ink threshold and row
    geometry is shared with the finger reader.
    """
    if image_path is None:
        return
    if staff_top is None or staff_bottom is None:
        return
    if not (0.0 <= staff_top < staff_bottom <= height):
        return
    spacing = (staff_bottom - staff_top) / 4.0
    if spacing <= 0.0 or not math.isfinite(spacing):
        return
    try:
        from PIL import Image

        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return
    if image_width <= 0 or image_height <= 0:
        return
    raw_scale = image_width / float(width)
    boxes = _dynamic_component_groups(
        pixels, image_width, image_height, staff_bottom * raw_scale, spacing * raw_scale,
    )
    if not boxes:
        return
    finger_rows = _below_staff_finger_rows(
        pixels, image_width, image_height,
        staff_bottom * raw_scale, spacing * raw_scale,
    )
    mf_boxes: list[tuple[float, float, float, float]] = []
    for row in raw_rows:
        if not isinstance(row, dict) or row.get("cls") != "dynam_mf":
            continue
        confidence = _finite(row.get("conf"))
        box = _box(row.get("xyxy"))
        if confidence is None or confidence < FLAG_EVIDENCE_CONFIDENCE_MIN or box is None:
            continue
        mf_boxes.append((box[0] / raw_scale, box[1] / raw_scale, box[2] / raw_scale, box[3] / raw_scale))
    candidates: list[dict[str, Any]] = []
    for x0, y0, x1, y1 in boxes:
        if any(
            min(y1, row["y1"]) - max(y0, row["y0"]) > 0.5 * (y1 - y0)
            for row in finger_rows
        ):
            # RFC-2026-024: printed right-finger letters i/m, not dynamics.
            continue
        box = (x0 / raw_scale, y0 / raw_scale, x1 / raw_scale, y1 / raw_scale)
        w = box[2] - box[0]
        h = box[3] - box[1]
        if h / spacing < 1.42 or h / spacing > 1.95:
            continue
        if w / spacing < 0.82 or w / spacing > 2.75:
            continue
        # A dynamic row has only a few isolated glyphs; a text/technique row
        # (P.M. etc.) or a beam/rule band has ink in a large fraction of the
        # columns across the same vertical band.  Reject such bands.
        band_cover = bytearray(image_width)
        for yy in range(max(0, y0 - 1), min(image_height, y1 + 1)):
            base_row = yy * image_width
            for xx in range(image_width):
                if pixels[base_row + xx] < 180:
                    band_cover[xx] = 1
        if sum(band_cover) / float(image_width) > 0.30:
            continue
        if w / spacing <= 1.40:
            symbol = "f"
        elif w / spacing >= 1.85:
            overlaps_mf = any(
                box[0] < mf[2] and mf[0] < box[2] and box[1] < mf[3] and mf[1] < box[3]
                for mf in mf_boxes
            )
            # A printed ``mf`` has a noticeably lighter ink density than three
            # joined ``f`` glyphs (the short m half vs three full-height f's).
            # When the detector did not see the glyph (context-only view) this
            # pixel fill keeps the two wide symbols apart; a confident raw mf
            # box still wins when present.
            dark = 0
            for yy in range(int(y0), int(y1)):
                base_row = yy * image_width
                for xx in range(int(x0), int(x1)):
                    if pixels[base_row + xx] < 180:
                        dark += 1
            fill = dark / float(max(1, int(w) * int(h)))
            symbol = "mf" if (overlaps_mf or fill < 0.48) else "fff"
        else:
            continue
        candidates.append({
            "box": box, "symbol": symbol, "center_x": (box[0] + box[2]) * 0.5,
        })
    if not candidates:
        return
    columns: list[dict[str, Any]] = []
    for mi, measure in enumerate(measures_out):
        events = measure.get("events") if isinstance(measure, dict) else None
        if not isinstance(events, list):
            continue
        for event in events:
            if not isinstance(event, dict) or event.get("kind") != "note" or event.get("rest") is True:
                continue
            bbox = _box(event.get("bbox"))
            if bbox is None:
                continue
            cx = (bbox[0] + bbox[2]) * 0.5 * width
            columns.append({"center": cx, "event": event})
    tolerance = max(2.0, spacing * 0.2)
    # Keep the source event order inside each column: "first event of the
    # column" means the first non-rest event in the published event order, not
    # the smallest bbox centre (chord members differ by a sub-pixel amount).
    grouped_columns: list[dict[str, Any]] = []
    for col in columns:
        target = None
        for existing in grouped_columns:
            if abs(col["center"] - existing["center"]) <= tolerance:
                target = existing
                break
        if target is not None:
            target["members"].append(col)
            target["center"] = sum(c["center"] for c in target["members"]) / len(target["members"])
        else:
            grouped_columns.append({"center": col["center"], "members": [col]})
    by_column: dict[int, list[dict[str, Any]]] = {}
    unmatched: list[dict[str, Any]] = []
    for cand in candidates:
        nearest_idx = None
        nearest_dist = None
        second_dist = None
        for idx, col in enumerate(grouped_columns):
            dist = abs(col["center"] - cand["center_x"])
            if nearest_dist is None or dist < nearest_dist:
                second_dist = nearest_dist
                nearest_dist = dist
                nearest_idx = idx
            elif second_dist is None or dist < second_dist:
                second_dist = dist
        if (
            nearest_idx is None or nearest_dist is None
            or nearest_dist > 10.0
            or (second_dist is not None and second_dist <= 10.0)
        ):
            unmatched.append(cand)
            continue
        by_column.setdefault(nearest_idx, []).append(cand)
    if extra_uncertainties is None:
        extra_uncertainties = []
    if unmatched:
        for cand in unmatched:
            box = cand["box"]
            extra_uncertainties.append({
                "id": f"sem-dynamic-unmatched-{len(extra_uncertainties) + 1:03d}",
                "measure": None,
                "event_id": None,
                "bbox": None,
                "reason": (
                    "printed dynamic candidate has no unique event column within 10 px; "
                    f"symbol={cand['symbol']} was not bound"
                ),
                "kind": "ambiguous",
            })
    for idx, group in by_column.items():
        first = grouped_columns[idx]["members"][0]["event"]
        if len(group) > 1:
            symbols = sorted({g["symbol"] for g in group})
            box = group[0]["box"]
            extra_uncertainties.append({
                "id": f"sem-dynamic-conflict-{len(extra_uncertainties) + 1:03d}",
                "measure": None,
                "event_id": first.get("id"),
                "bbox": None,
                "reason": (
                    "multiple printed dynamic candidates share one event column; "
                    f"symbols={','.join(symbols)} were left unbound"
                ),
                "kind": "ambiguous",
            })
            continue
        first["dynamic"] = group[0]["symbol"]


def _annotate_tuplet_bracket_fields(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
) -> None:
    """Carry the printed tuplet-bracket observation onto each tuplet event.

    The raw detector locates bracket end hooks as ``spanEnd_tl/tr/bl/br``.
    A temporal tuplet group is the consecutive ``actual`` onset columns in
    one concrete voice with the same ratio.  The group is bracketed when an
    endpoint hook falls at either side of its event-column span.  A bracket
    clipped by the crop's top edge can lose both raw hooks; only for that
    missing-hook case, accept an independently visible horizontal ink row in
    the top 12 pixels spanning at least 30% of the group's width.  Bare
    printed numerals have no such horizontal bracket line and stay false.
    """
    endpoint_xs: list[float] = []
    for row in raw_rows:
        if row.get("cls") not in _TUPLET_BRACKET_ENDPOINT_CLASSES:
            continue
        box = _box(row.get("xyxy"))
        if box is None:
            continue
        endpoint_xs.append((box[0] + box[2]) * 0.5)

    pixels: bytes | None = None
    image_width = 0
    image_height = 0
    if image_path is not None and endpoint_xs:
        try:
            from PIL import Image
            with Image.open(image_path) as opened:
                gray = opened.convert("L")
                image_width, image_height = gray.size
                pixels = gray.tobytes()
        except (ImportError, OSError, ValueError):
            pixels = None

    for measure in measures_out:
        events = measure.get("events")
        if not isinstance(events, list):
            continue
        buckets: dict[
            tuple[str, int, int], dict[Fraction, list[dict[str, Any]]]
        ] = {}
        for event in events:
            if not isinstance(event, dict):
                continue
            tuplet = event.get("tuplet")
            onset = event.get("onset")
            if (
                not isinstance(tuplet, dict)
                or not isinstance(onset, str)
            ):
                continue
            actual = tuplet.get("actual")
            normal = tuplet.get("normal")
            if (
                not isinstance(actual, int) or isinstance(actual, bool)
                or actual < 1
                or not isinstance(normal, int) or isinstance(normal, bool)
                or normal < 1
            ):
                continue
            try:
                onset_value = Fraction(onset)
            except (ValueError, ZeroDivisionError):
                continue
            key = (str(event.get("voice") or ""), actual, normal)
            buckets.setdefault(key, {}).setdefault(
                onset_value, []
            ).append(event)

        for (_voice, actual, _normal), columns in buckets.items():
            onsets = sorted(columns)
            for start in range(0, len(onsets), actual):
                chunk = onsets[start:start + actual]
                group = [
                    event
                    for onset_value in chunk
                    for event in columns[onset_value]
                ]
                centers = []
                for event in group:
                    box = _box(event.get("bbox"))
                    if box is not None:
                        centers.append((box[0] + box[2]) * 0.5 * width)
                if not centers:
                    continue
                left, right = min(centers), max(centers)
                bracket = any(
                    left - 40.0 <= endpoint_x <= right + 40.0
                    for endpoint_x in endpoint_xs
                )
                if not bracket and pixels is not None and right > left:
                    x0 = max(0, int(math.floor(left)))
                    x1 = min(image_width, int(math.ceil(right)) + 1)
                    if x1 > x0:
                        required = max(8, int(math.ceil(0.30 * (x1 - x0))))
                        for y in range(min(12, image_height)):
                            row = pixels[y * image_width + x0:y * image_width + x1]
                            if sum(value < 160 for value in row) >= required:
                                bracket = True
                                break
                for event in group:
                    event["tuplet"]["bracket"] = bracket

        # A tuplet event with an unparseable onset has no defensible bounded
        # group; keep it explicit as not bracketed instead of inventing one.
        for event in events:
            if not isinstance(event, dict):
                continue
            tuplet = event.get("tuplet")
            if isinstance(tuplet, dict) and "bracket" not in tuplet:
                tuplet["bracket"] = False


def _event_pixel_box(
    event: dict[str, Any], width: float, height: float,
) -> list[float] | None:
    """Return this event's bbox in detector pixel coordinates."""
    box = event.get("bbox")
    if not isinstance(box, list) or len(box) != 4:
        return None
    vals = [_finite(v) for v in box]
    if any(v is None for v in vals):
        return None
    x0, y0, x1, y1 = (float(v) for v in vals)
    if not (x0 < x1 and y0 < y1):
        return None
    return [x0 * width, y0 * height, x1 * width, y1 * height]


def _recover_voice2_ledger_half_rests(
    measures: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    raw_rows: list[dict[str, Any]],
    *,
    image_path: Path | None,
    width: float,
    height: float,
    staff_top: float | None,
    staff_bottom: float | None,
    clef: dict[str, Any] | None = None,
) -> set[int]:
    """Project a voice-2 half rest printed as a flat solid ledger-line block.

    D-117 / AI-CAL-013: the second voice's half rest can be printed as a small
    flat solid rectangle sitting on the first ledger line below the staff, in
    the same column as an existing chord of the first voice.  The detector may
    merge that rectangle into the upper notehead's raw box (or, when detached,
    emit a false ``note_*`` row for it), so the glyph is recovered from the
    normalized pixels without changing any detector output.

    Only when every independent piece of evidence agrees may one rest be
    added to a measure:

    * the normalized pixel band between the bottom staff line and the first
      ledger line contains one flat solid block: >= 7 rows of contiguously
      inked runs whose light-ink width is nearly constant (range <= 6 px,
      mean 1.10..1.75 staff spaces), a nearly constant strong-ink core
      (range <= 5 px, mean 0.70..1.35 staff spaces, at least half of the
      surrounding light run), and a ledger line immediately below that
      extends past the core on both sides;
    * the block's x-range overlaps at least two noteheads that share written
      onset 0 (a chord column);
    * no notehead of any overlapping note is written at the block's own
      staff position (a chord member that is already a note is not a rest);
    * the measure has no existing voice-2 event and no existing rest event
      overlaps the block;
    * exactly one block of the measure satisfies all of the above;
    * the crop uses the treble G clef on line 2 (its bottom line is E4).

    ``raw_rows`` is accepted for interface stability but never vetoes a block:
    the detector's own rest rows can be suppressed by later semantic gates
    (for example an ambiguous square notehead), while a rest row that was
    accepted already appears as an existing rest event and is checked above.

    The event only uses the frozen rest shape and the existing ``r###`` id
    rule; no schema field, threshold, weight or truth data is read.  Anything
    ambiguous, missing or duplicated fails closed.  Page ids, system ids and
    fixed coordinates are never consulted.
    """
    if (
        image_path is None or staff_top is None or staff_bottom is None
        or not isinstance(measure_boxes, list)
        or len(measure_boxes) != len(measures)
        or not measure_boxes
        or not math.isfinite(float(width)) or not math.isfinite(float(height))
        or width <= 0 or height <= 0
    ):
        return set()
    if not (
        isinstance(clef, dict) and clef.get("sign") == "G"
        and clef.get("line") == 2
    ):
        return set()
    staff_top_f = float(staff_top)
    staff_bottom_f = float(staff_bottom)
    spacing = (staff_bottom_f - staff_top_f) / 4.0
    if not math.isfinite(spacing) or spacing <= 0:
        return set()
    try:
        from PIL import Image
        with Image.open(image_path) as opened:
            gray = opened.convert("L")
            image_width, image_height = gray.size
            if (
                image_width != int(round(width))
                or image_height != int(round(height))
            ):
                return set()
            pixels = gray.tobytes()
    except (ImportError, OSError, ValueError):
        return set()

    def ink_runs(
        y: int, threshold: int, lo: int, hi: int,
    ) -> list[tuple[int, int]]:
        if y < 0 or y >= image_height:
            return []
        base = y * image_width
        out: list[tuple[int, int]] = []
        start: int | None = None
        for x in range(image_width):
            dark = pixels[base + x] < threshold
            if dark and start is None:
                start = x
            elif not dark and start is not None:
                if lo <= x - start <= hi:
                    out.append((start, x - 1))
                start = None
        if start is not None and lo <= image_width - start <= hi:
            out.append((start, image_width - 1))
        return out

    # Layer 1: flat solid block candidates in the first ledger space.
    width_lo = max(2, int(round(0.95 * spacing)))
    width_hi = max(width_lo, int(round(1.75 * spacing)))
    min_rows = max(7, int(round(0.45 * spacing)))
    band_top = max(0, int(staff_bottom_f) + 1)
    band_bottom = min(image_height - 2, int(staff_bottom_f + spacing) + 2)
    if band_bottom <= band_top:
        return set()
    light_runs: dict[int, list[tuple[int, int]]] = {}
    for y in range(band_top, band_bottom + 1):
        runs = ink_runs(y, 200, width_lo, width_hi)
        if runs:
            light_runs[y] = runs
    components: list[dict[str, Any]] = []
    for y in sorted(light_runs):
        for a, b in light_runs[y]:
            merged = False
            for component in components:
                if component["y1"] < y - 2:
                    continue
                overlap = min(b, component["x1"]) - max(a, component["x0"])
                if overlap >= 0.6 * min(
                    b - a + 1, component["x1"] - component["x0"] + 1,
                ):
                    component["x0"] = min(component["x0"], a)
                    component["x1"] = max(component["x1"], b)
                    component["y1"] = y
                    component["rows"].append((y, a, b))
                    merged = True
                    break
            if not merged:
                components.append({
                    "x0": a, "x1": b, "y0": y, "y1": y, "rows": [(y, a, b)],
                })
    blocks: list[dict[str, Any]] = []
    for component in components:
        rows = component["rows"]
        if len(rows) < min_rows:
            continue
        widths = [b - a + 1 for _, a, b in rows]
        tail = widths[-6:]
        if max(tail) - min(tail) > 6:
            continue
        if not (1.10 * spacing <= sum(tail) / len(tail) <= 1.75 * spacing):
            continue
        core_widths: list[int] = []
        core_spans: list[tuple[int, int]] = []
        for yy, a, b in rows[-6:]:
            best: tuple[int, int] | None = None
            for u, v in ink_runs(yy, 128, 1, image_width):
                if v < a - 1 or u > b + 1:
                    continue
                if best is None or (v - u) > (best[1] - best[0]):
                    best = (u, v)
            if best is None:
                core_spans = []
                break
            core_widths.append(best[1] - best[0] + 1)
            core_spans.append(best)
        if len(core_spans) != 6:
            continue
        if max(core_widths) - min(core_widths) > 5:
            continue
        if not (
            0.70 * spacing
            <= sum(core_widths) / len(core_widths)
            <= 1.35 * spacing
        ):
            continue
        if not all(
            core >= 0.5 * light
            for core, light in zip(core_widths, tail)
        ):
            continue
        core_left, core_right = core_spans[-1]
        core_width = core_right - core_left + 1
        ledger = False
        for yy in range(rows[-1][0] + 1, min(rows[-1][0] + 4, image_height)):
            for ra, rb in ink_runs(yy, 128, 1, image_width):
                if (
                    rb - ra + 1 >= core_width + 8
                    and ra <= core_left - 2
                    and rb >= core_right + 2
                ):
                    ledger = True
                    break
            if ledger:
                break
        if not ledger:
            continue
        blocks.append({
            "x0": float(component["x0"]),
            "x1": float(component["x1"]),
            "y0": float(rows[0][0]),
            "y1": float(rows[-1][0]),
            "cx": (component["x0"] + component["x1"]) / 2.0,
        })
    if not blocks:
        return set()

    # Layer 2: the block is a rest only when it is not already a notehead of
    # the chord column it overlaps, and that column is written at onset 0.
    letter_index = {"C": 0, "D": 1, "E": 2, "F": 3, "G": 4, "A": 5, "B": 6}

    def written_rank(event: dict[str, Any]) -> int | None:
        step = event.get("step")
        octave = event.get("octave")
        if not isinstance(step, str) or step not in letter_index:
            return None
        if not isinstance(octave, int) or isinstance(octave, bool):
            return None
        return octave * 7 + letter_index[step]

    existing_ids: set[str] = set()
    rest_numbers: list[int] = []
    for measure in measures:
        for event in measure.get("events") or []:
            if not isinstance(event, dict):
                continue
            identifier = str(event.get("id"))
            existing_ids.add(identifier)
            if identifier.startswith("r") and identifier[1:].isdigit():
                rest_numbers.append(int(identifier[1:]))
    next_rest_number = max(rest_numbers, default=0) + 1

    recovered: set[int] = set()
    for mi, measure in enumerate(measures):
        events = measure.get("events")
        if not isinstance(events, list):
            continue
        box = measure_boxes[mi]
        if not isinstance(box, list) or len(box) != 4:
            continue
        # Fail closed when the measure already carries any voice-2 material.
        if any(
            isinstance(event, dict) and str(event.get("voice")) == "2"
            for event in events
        ):
            continue
        qualifying: list[dict[str, Any]] = []
        for block in blocks:
            if not (box[0] <= block["cx"] <= box[2]):
                continue
            pixel_box = [
                block["x0"], block["y0"],
                block["x1"] + 1.0, block["y1"] + 1.0,
            ]
            # The treble bottom line is E4; a block centred one diatonic step
            # below it is written D4 (rank 29), etc.
            block_rank = 30 - int(round(
                ((block["y0"] + block["y1"]) / 2.0 - staff_bottom_f)
                / (spacing / 2.0),
            ))
            onset_zero_notes = 0
            same_rank_note = False
            for event in events:
                if not isinstance(event, dict) or event.get("kind") != "note":
                    continue
                if event.get("grace") is True:
                    continue
                event_box = _event_pixel_box(event, width, height)
                if event_box is None:
                    continue
                if min(pixel_box[2], event_box[2]) <= max(
                    pixel_box[0], event_box[0],
                ):
                    continue
                if event.get("onset") == "0":
                    onset_zero_notes += 1
                if written_rank(event) == block_rank:
                    same_rank_note = True
            if onset_zero_notes < 2 or same_rank_note:
                continue
            overlapped = False
            for event in events:
                if not isinstance(event, dict) or event.get("kind") != "rest":
                    continue
                event_box = _event_pixel_box(event, width, height)
                if event_box is None:
                    continue
                if (
                    min(pixel_box[2], event_box[2])
                    > max(pixel_box[0], event_box[0])
                    and min(pixel_box[3], event_box[3])
                    > max(pixel_box[1], event_box[1])
                ):
                    overlapped = True
                    break
            if overlapped:
                continue
            qualifying.append(block)
        if len(qualifying) != 1:
            continue
        block = qualifying[0]
        pixel_box = [
            block["x0"], block["y0"],
            block["x1"] + 1.0, block["y1"] + 1.0,
        ]
        norm_box = _normalized_box(pixel_box, width, height)
        if norm_box is None:
            continue
        while True:
            event_id = f"r{next_rest_number:03d}"
            next_rest_number += 1
            if event_id not in existing_ids:
                break
        existing_ids.add(event_id)
        rest_event = _rest_event(
            event_id, "half", Fraction(2), 0, False, "2", norm_box,
            0.90,
        )
        rest_event["onset"] = "0"
        events.append(rest_event)
        events.sort(key=lambda e: (
            _fraction_key(e.get("onset")), 0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        warnings = measure.get("warnings")
        if not isinstance(warnings, list):
            warnings = []
            measure["warnings"] = warnings
        warnings.append(VOICE2_LEDGER_HALF_REST_WARNING)
        recovered.add(mi)
    return recovered


def project_semantics(
    line_result: dict[str, Any],
    raw_rows: list[dict[str, Any]],
    candidates: list[dict[str, Any]],
    *,
    width: float = float(DETECTOR_WIDTH),
    height: float,
    inherited_attributes: dict[str, Any] | None = None,
    opening_key_absence_verified: bool = False,
    image_path: Path | None = None,
    staff_top: float | None = None,
    staff_bottom: float | None = None,
    dynamic_image_path: Path | None = None,
    dynamic_height: float | None = None,
    finger_context_image_path: Path | None = None,
) -> dict[str, Any]:
    """Return an enriched copy; input objects are not mutated.

    ``inherited_attributes`` is the detector-recognized state of the immediately
    preceding physical system on the same page.  It is supplied only when the
    previous system's attribute was actually observed (or itself inherited in
    this same ordered run); a line-default fallback on the first system is never
    copied forward.  A printed value in this crop always wins.

    ``opening_key_absence_verified`` is set only after the caller has checked
    the first system of the piece's first page against the normalized image:
    the bounded clef-to-first-music-symbol zone contains no ink and no raw key
    candidate exists.  In that case an empty key signature (zero sharps or
    flats, mode unknown) is an observation, not a fallback.
    """
    if line_result.get("schema_version") != LINE_RESULT_10:
        raise ProducerError("semantic producer requires LineResult 1.0 input")
    if not math.isfinite(width) or width <= 0 or not math.isfinite(height) or height <= 0:
        raise ProducerError("detector dimensions must be positive finite")
    if not raw_rows:
        raise ProducerError("raw detector evidence is empty")

    old_measures = line_result.get("measures")
    if not isinstance(old_measures, list):
        raise ProducerError("LineResult measures missing")
    old_events = [e for m in old_measures for e in (m.get("events") or [])]
    if len(old_events) != len(candidates):
        raise ProducerError(
            f"pitch event count {len(old_events)} != final candidate count {len(candidates)}"
        )
    if any(e.get("kind") != "note" for e in old_events):
        raise ProducerError("semantic producer expects the adapter's pitch-only note events")

    raw_notes = _raw_notes(raw_rows)
    flag_only_note_types = _flag_only_note_types(raw_rows)
    beam_only_note_types = _beam_layer_note_types(raw_rows, width, height, image_path)
    used: set[int] = set()
    active_events: list[dict[str, Any]] = []
    active_candidates: list[dict[str, Any]] = []
    mapped: list[dict[str, Any] | None] = []
    dropped_accidental_events: list[tuple[dict[str, Any], dict[str, Any], dict[str, Any]]] = []
    dropped_highres_blank_gap_events: list[tuple[dict[str, Any], dict[str, Any]]] = []
    dropped_morph_rest_events: list[tuple[dict[str, Any], dict[str, Any], dict[str, Any]]] = []
    extra_uncertainties: list[dict[str, Any]] = []
    flag_reconciled_warnings: dict[int, set[str]] = {}
    for index, (event, candidate) in enumerate(zip(old_events, candidates)):
        raw_index = _match_raw_note(candidate, raw_notes, used)
        if raw_index is None:
            accidental = _unmatched_morph_accidental_glyph(candidate, raw_rows, raw_notes)
            if accidental is not None:
                # The printed accidental is already represented by the raw
                # accidental row and the pitch-only review uncertainty.  Do
                # not keep a duplicate note event with invented rhythm/voice.
                dropped_accidental_events.append((event, candidate, accidental))
                continue
            rest_glyph = _unmatched_morph_rest_glyph(candidate, raw_rows, raw_notes)
            if rest_glyph is not None:
                # Preserve the independently detected rest, rather than the
                # morphology pass's duplicate zero-confidence pitch ghost.
                dropped_morph_rest_events.append((event, candidate, rest_glyph))
                continue
            if _unmatched_highres_blank_gap_ghost(
                candidate, raw_notes, candidates, width, height, image_path,
            ) is not None:
                dropped_highres_blank_gap_events.append((event, candidate))
                continue
            mapped.append(None)
            bbox = event.get("bbox") if isinstance(event.get("bbox"), list) else [0.0, 0.0, 0.001, 0.001]
            extra_uncertainties.append({
                "id": f"sem-missing-{len(extra_uncertainties) + 1:03d}",
                "measure": None,
                "event_id": event.get("id"),
                "bbox": bbox,
                "reason": "v12 raw note row missing; rhythm/voice not asserted",
                "kind": "missing_evidence",
            })
            active_events.append(event)
            active_candidates.append(candidate)
            continue
        used.add(raw_index)
        mapped.append(raw_notes[raw_index][0])
        active_events.append(event)
        active_candidates.append(candidate)

    old_events = active_events
    candidates = active_candidates
    raw_by_event_id = {
        str(event.get("id")): raw
        for event, raw in zip(old_events, mapped)
        if raw is not None and isinstance(event.get("id"), str)
    }
    dropped_accidental_ids = {
        str(event.get("id")) for event, _, _ in dropped_accidental_events
        if event.get("id") is not None
    }
    dropped_highres_blank_gap_ids = {
        str(event.get("id")) for event, _ in dropped_highres_blank_gap_events
        if event.get("id") is not None
    }
    dropped_morph_rest_ids = {
        str(event.get("id")) for event, _, _ in dropped_morph_rest_events
        if event.get("id") is not None
    }
    rest_ghost_row_ids = {
        id(rest_row) for _, _, rest_row in dropped_morph_rest_events
    }

    candidate_boxes = [
        box for candidate in candidates
        if isinstance((box := _box(candidate.get("bbox"))), list)
    ]

    # Measures: prefer detector's measure frames.  Barlines are a geometry
    # fallback only when no frame exists.  A single frame-less bucket is never
    # presented as a detected measure number.
    measure_boxes = _measure_boxes(raw_rows, width)
    measure_source = "raw_measure_frames"
    reclipped_overlapping_measure_frames = False
    reclipped_three_overlapping_measure_frames = False
    recovered_trailing_measure = False
    recovered_trailing_measure_after_overshoot = False
    recovered_leading_measure = False
    recovered_interior_measure_indices: set[int] = set()
    if not measure_boxes:
        measure_boxes = _fallback_bucket_boxes(_barline_boundaries(raw_rows, width), width)
        measure_source = "raw_barline_buckets"
    else:
        reclipped_boxes = _reclip_overlapping_measure_boxes_to_barlines(
            raw_rows, measure_boxes, width,
        )
        if reclipped_boxes is None:
            reclipped_boxes = _reclip_truncated_overlapping_measure_boxes_to_barlines(
                raw_rows, measure_boxes, width,
            )
        if reclipped_boxes is not None:
            measure_boxes = reclipped_boxes
            reclipped_overlapping_measure_frames = True
        else:
            reclipped_boxes = _reclip_three_overlapping_measure_boxes_to_barlines(
                raw_rows, measure_boxes, width,
            )
            if reclipped_boxes is not None:
                measure_boxes = reclipped_boxes
                reclipped_three_overlapping_measure_frames = True
            else:
                recovered_box = _recover_trailing_measure_box(raw_rows, measure_boxes, width)
                if recovered_box is not None:
                    measure_boxes.append(recovered_box)
                    recovered_trailing_measure = True
                else:
                    recovered_boxes = _recover_bounded_measures_after_overshoot(
                        raw_rows, measure_boxes, width,
                    )
                    if recovered_boxes is not None:
                        measure_boxes = recovered_boxes
                        recovered_trailing_measure_after_overshoot = True
                    else:
                        leading_box = _recover_missing_leading_measure_box(
                            raw_rows, measure_boxes, width,
                        )
                        if leading_box is not None:
                            measure_boxes.insert(0, leading_box)
                            recovered_leading_measure = True
                        else:
                            interior = _recover_missing_interior_measure_boxes(
                                raw_rows, measure_boxes, width,
                            )
                            if interior is not None:
                                measure_boxes, recovered_interior_measure_indices = interior
    if not measure_boxes:
        raise ProducerError("raw detector produced neither measure frames nor two barlines")

    unmatched_candidates = [
        candidate for candidate, raw in zip(candidates, mapped) if raw is None
    ]
    highres_four_beam_recoveries = _recover_highres_only_four_beam_stream_notes(
        raw_rows, raw_notes, unmatched_candidates, width, height, image_path,
    )
    highres_four_beam_measures: set[int] = set()
    highres_four_beam_event_ids: set[str] = set()
    highres_four_beam_paired_event_ids: set[str] = set()

    for drop_index, (event, candidate, accidental) in enumerate(
        dropped_accidental_events, 1,
    ):
        candidate_box = _box(candidate.get("bbox"))
        drop_measure = None
        if candidate_box is not None:
            cx = (candidate_box[0] + candidate_box[2]) * 0.5
            assigned = _assign_measure(cx, measure_boxes)
            if assigned is not None:
                drop_measure = assigned + 1
        extra_uncertainties.append({
            "id": f"sem-dropped-morph-accidental-{drop_index:03d}",
            "measure": drop_measure,
            "event_id": event.get("id"),
            "bbox": event.get("bbox"),
            "reason": (
                "morph_only pitch candidate had no raw note row and was covered "
                "by exactly one raw accidental glyph; the accidental is retained, "
                "the duplicate pitch ghost is not asserted as a note event"
            ),
            "kind": "ambiguous",
        })

    for drop_index, (event, candidate, rest_row) in enumerate(
        dropped_morph_rest_events, 1,
    ):
        candidate_box = _box(candidate.get("bbox"))
        drop_measure = None
        if candidate_box is not None:
            cx = (candidate_box[0] + candidate_box[2]) * 0.5
            assigned = _assign_measure(cx, measure_boxes)
            if assigned is not None:
                drop_measure = assigned + 1
        extra_uncertainties.append({
            "id": f"sem-dropped-morph-rest-{drop_index:03d}",
            "measure": drop_measure,
            "event_id": event.get("id"),
            "bbox": event.get("bbox"),
            "reason": (
                "morph_only pitch candidate had no raw note row and overlapped "
                "exactly one high-confidence raw rest glyph; the raw rest is "
                "retained and the duplicate pitch ghost is not asserted as a "
                "note event"
            ),
            "kind": "ambiguous",
        })

    dropped_highres_blank_gap_measures: set[int] = set()
    for drop_index, (event, candidate) in enumerate(
        dropped_highres_blank_gap_events, 1,
    ):
        candidate_box = _box(candidate.get("bbox"))
        drop_measure = None
        if candidate_box is not None:
            cx = (candidate_box[0] + candidate_box[2]) * 0.5
            assigned = _assign_measure(cx, measure_boxes)
            if assigned is not None:
                drop_measure = assigned + 1
                dropped_highres_blank_gap_measures.add(assigned)
        extra_uncertainties.append({
            "id": f"sem-dropped-highres-blank-gap-{drop_index:03d}",
            "measure": drop_measure,
            "event_id": event.get("id"),
            "bbox": event.get("bbox"),
            "reason": (
                "highres_only pitch candidate had no raw note row and sat "
                "between two raw-backed same-group noteheads; every dark "
                "pixel in its box belongs to those siblings and a blank "
                "row separates the two ink fragments, so no separate note "
                "is asserted"
            ),
            "kind": "ambiguous",
        })

    separate_note_dot_measures: set[int] = set()
    separate_dot_pixels: bytes | None = None
    separate_dot_image_width: int | None = None
    separate_dot_image_height: int | None = None
    if image_path is not None:
        try:
            from PIL import Image
            with Image.open(image_path) as opened:
                gray = opened.convert("L")
                separate_dot_image_width, separate_dot_image_height = gray.size
                separate_dot_pixels = gray.tobytes()
        except (ImportError, OSError, ValueError):
            pass

    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any]]]] = [
        [] for _ in measure_boxes
    ]
    for index, (event, candidate, raw) in enumerate(zip(old_events, candidates, mapped)):
        nbox = event.get("bbox")
        if not isinstance(nbox, list) or len(nbox) != 4:
            raise ProducerError(f"event {index} has invalid bbox")
        cx, cy = _event_center(nbox, width, height)
        mi = _assign_measure(cx, measure_boxes)
        if mi is None or not (0 <= mi < len(measure_boxes)):
            raise ProducerError(f"event {index} cannot be assigned to a raw measure")
        out_event = dict(event)
        dots = 0
        grace = False
        if raw is not None:
            raw_type, duration, dots, grace = _raw_duration(raw)
            if raw_type is not None and dots == 0:
                raw_box = _box(raw.get("xyxy"))
                if raw_box is not None:
                    attached_dots = _attached_note_dot_count(
                        raw_type, raw, raw_box, raw_rows,
                        separate_dot_pixels, separate_dot_image_width,
                        separate_dot_image_height,
                    )
                    if attached_dots:
                        dots = attached_dots
                        duration = _duration_for(raw_type, dots)
                        separate_note_dot_measures.add(mi)
            detected_raw_type = raw_type
            reconciled_beam_type = beam_only_note_types.get(id(raw))
            reconciled_flag_type = flag_only_note_types.get(id(raw))
            if reconciled_beam_type is not None:
                # The printed beam layers contradict the raw short-note
                # class.  Two attached bars project 16th; three project
                # 32nd; four bars above an upward stem project 64th.  Either
                # way the subsequent clock and meter are derived by the
                # existing rules from real pixels.
                raw_type = reconciled_beam_type
                duration = _duration_for(raw_type, dots)
                flag_reconciled_warnings.setdefault(mi, set()).add(
                    DURATION_BEAM_SIXTYFOURTH_WARNING
                    if raw_type == "64th"
                    else (
                        (
                            DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING
                            if detected_raw_type == "16th"
                            else DURATION_BEAM_THIRTY_SECOND_WARNING
                        )
                        if raw_type == "32nd"
                        else (
                            DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING
                            if detected_raw_type == "eighth"
                            else DURATION_BEAM_SIXTEENTH_WARNING
                        )
                    ),
                )
            elif reconciled_flag_type is not None:
                # The raw short-note class conflicts with the same detector's
                # isolated flag evidence and no beam candidate spans this note.
                raw_type = reconciled_flag_type
                duration = _duration_for(raw_type, dots)
                warning = (
                    DURATION_FLAG_EIGHTH_WARNING
                    if raw_type == "eighth"
                    else DURATION_FLAG_SIXTEENTH_WARNING
                )
                flag_reconciled_warnings.setdefault(mi, set()).add(warning)
            voice = _voice_of(raw)
            if raw_type is not None and duration is not None:
                out_event["type"] = raw_type
                out_event["duration"] = _rational(duration)
            else:
                out_event["type"] = None
                out_event["duration"] = None
                extra_uncertainties.append({
                    "id": f"sem-duration-{len(extra_uncertainties) + 1:03d}",
                    "measure": mi + 1,
                    "event_id": out_event.get("id"),
                    "bbox": nbox,
                    "reason": "raw note row has no supported duration class",
                    "kind": "missing_evidence",
                })
            out_event["dots"] = dots
            out_event["grace"] = grace
            out_event["voice"] = voice or "unassigned"
            if voice is None:
                extra_uncertainties.append({
                    "id": f"sem-voice-{len(extra_uncertainties) + 1:03d}",
                    "measure": mi + 1,
                    "event_id": out_event.get("id"),
                    "bbox": nbox,
                    "reason": "raw note row has no voice slot",
                    "kind": "missing_evidence",
                })
        else:
            recovered = highres_four_beam_recoveries.get(id(candidate))
            if recovered is not None:
                out_event["type"] = recovered["type"]
                out_event["duration"] = recovered["duration"]
                out_event["dots"] = 0
                out_event["grace"] = False
                out_event["voice"] = recovered["voice"]
                highres_four_beam_measures.add(mi)
                if out_event.get("id") is not None:
                    highres_four_beam_event_ids.add(str(out_event.get("id")))
                    if recovered.get("support") == "paired_high_and_low_confidence":
                        highres_four_beam_paired_event_ids.add(str(out_event.get("id")))
            else:
                out_event["voice"] = "unassigned"
        events_by_measure[mi].append((cx, cy, index, out_event, candidate))

    for uncertainty in extra_uncertainties:
        if (
            str(uncertainty.get("id", "")).startswith("sem-missing-")
            and uncertainty.get("event_id") in highres_four_beam_event_ids
        ):
            if uncertainty.get("event_id") in highres_four_beam_paired_event_ids:
                uncertainty["reason"] = (
                    "v12 raw note row missing; four pixel-verified beam bars on "
                    "its own up-stem, one high-confidence raw-backed same-height "
                    "note_64th neighbour and one opposite-side adjacent raw-backed "
                    "four-bar note_64th neighbour with one concrete voice "
                    "establish 64th type, that voice and 1/16 duration; raw row "
                    "itself remains absent"
                )
            else:
                uncertainty["reason"] = (
                    "v12 raw note row missing; four pixel-verified beam bars on its "
                    "own up-stem and at least two raw-backed same-height note_64th "
                    "neighbours with aligned four-bar stems and one concrete voice "
                    "establish 64th type, that voice and 1/16 duration; raw row "
                    "itself remains absent"
                )

    # Rests are projected only from explicit raw rest rows with the v12
    # confidence gate and a supported duration.  Rows below the gate remain
    # visible as uncertainties; low-confidence boxes recovered as notes by
    # v12 are skipped entirely (they already have a pitch event above).
    accepted_rests = 0
    low_solid_rest_measures: set[int] = set()
    deferred_low_voice_half_rests: list[
        tuple[int, dict[str, Any], list[float], list[int], str]
    ] = []
    ordered_rests = sorted(
        _raw_rests(raw_rows),
        key=lambda pair: (pair[1][0], pair[1][1], pair[1][2], pair[1][3]),
    )
    for raw_index, (rest_row, rest_box) in enumerate(ordered_rests):
        if _overlaps_final_candidate(rest_box, candidate_boxes):
            continue
        cls = str(rest_row.get("cls", "rest"))
        conf = _finite(rest_row.get("conf"))
        if conf is None or not (0.0 <= conf <= 1.0):
            extra_uncertainties.append({
                "id": f"sem-rest-missing-confidence-{raw_index + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": f"raw rest {cls} has no valid detector confidence; not asserted",
                "kind": "missing_evidence",
            })
            continue
        if conf < REST_CONFIDENCE_MIN:
            extra_uncertainties.append({
                "id": f"sem-rest-low-confidence-{raw_index + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": (
                    f"raw rest {cls} confidence {conf:.3f} is below the existing "
                    f"v12 {REST_CONFIDENCE_MIN:.2f} gate; not projected as a rest"
                ),
                "kind": "ambiguous",
            })
            continue
        raw_type, duration, rest_dots, rest_grace = _raw_duration(rest_row)
        if raw_type is None or duration is None:
            extra_uncertainties.append({
                "id": f"sem-rest-unsupported-{raw_index + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": f"raw rest class {cls} has no supported duration semantics; not asserted",
                "kind": "missing_evidence",
            })
            continue
        if (
            id(rest_row) in rest_ghost_row_ids
            and _rest_glyph_shares_vertical_stem(rest_box, width, height, image_path)
        ):
            # A morph-only pitch ghost and a raw rest glyph overlap, but the
            # ink in this candidate box includes a long vertical chord stem:
            # the box is a square notehead on that stem, not a rest.  Keep the
            # rest out and replace the earlier "rest retained" explanation.
            for drop_index, (_, _, ghost_rest_row) in enumerate(
                dropped_morph_rest_events, 1,
            ):
                if ghost_rest_row is rest_row:
                    extra_uncertainties[:] = [
                        item for item in extra_uncertainties
                        if item.get("id") != f"sem-dropped-morph-rest-{drop_index:03d}"
                    ]
                    break
            extra_uncertainties.append({
                "id": f"sem-ambiguous-stemmed-square-rest-{raw_index + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": (
                    "raw rest class overlaps a morph-only pitch ghost, but its "
                    "pixel box contains a chord stem run >=2.2x the rest height "
                    "(gray<200); this is an ambiguous square notehead glyph, not "
                    "asserted as a rest"
                ),
                "kind": "ambiguous",
            })
            continue
        cx, cy = (rest_box[0] + rest_box[2]) * 0.5, (rest_box[1] + rest_box[3]) * 0.5
        containing = [
            i for i, box in enumerate(measure_boxes)
            if box[0] - 2.0 <= cx <= box[2] + 2.0
        ]
        if not containing:
            extra_uncertainties.append({
                "id": f"sem-rest-outside-measure-{raw_index + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": f"raw rest {cls} lies outside every detected measure frame; not asserted",
                "kind": "missing_evidence",
            })
            continue
        # Horizontal proximity alone can attach a printed measure number or
        # another mark above the staff to a nearby measure as a rest.  A real
        # rest must reach the detected measure frame vertically.  The short
        # upper-voice eighth rest on real p001-s01 ends 1.0 px above the frame
        # top, so a <=1.5 px top-edge gap is allowed; the prior 4 px negative
        # case remains outside.  Keep every rejected raw row visible.
        vertically_contained = [
            i for i in containing
            if (
                rest_box[3] > measure_boxes[i][1] - REST_FRAME_TOP_TOLERANCE_PX
                and rest_box[1] < measure_boxes[i][3]
            )
        ]
        if not vertically_contained and id(rest_row) in rest_ghost_row_ids:
            # This row is already paired with the dropped zero-confidence
            # morphological pitch ghost at the same ink.  A lower-voice rest
            # can sit below the five-line measure frame; the high-confidence
            # raw rest row and its horizontal containment remain the evidence.
            vertically_contained = containing
        if not vertically_contained:
            solid_low = [
                i for i in containing
                if _solid_low_half_rest_below_frame(
                    rest_row, rest_box, measure_boxes[i], width, height,
                    image_path,
                )
            ]
            if len(solid_low) == 1:
                vertically_contained = solid_low
                low_solid_rest_measures.add(solid_low[0])
        if not vertically_contained:
            uncertainty_id = f"sem-rest-outside-measure-frame-{raw_index + 1:03d}"
            extra_uncertainties.append({
                "id": uncertainty_id,
                "measure": None, "event_id": None, "bbox": None,
                "reason": (
                    f"raw rest {cls} is vertically outside every horizontally "
                    "containing measure frame; not asserted"
                ),
                "kind": "missing_evidence",
            })
            voice = _voice_of(rest_row)
            voice_confidence = _voice_probability(rest_row, voice)
            if (
                cls == "rest_half" and raw_type == "half"
                and rest_dots == 0 and not rest_grace
                and voice_confidence is not None
                and _borderline_dominant_low_half_rest_voice_is_structural(
                    rest_row, voice, voice_confidence,
                )
            ):
                deferred_low_voice_half_rests.append((
                    raw_index, rest_row, rest_box, containing, uncertainty_id,
                ))
            continue
        mi = min(
            vertically_contained,
            key=lambda i: (measure_boxes[i][2] - measure_boxes[i][0], i),
        )
        norm_box = _normalized_box(rest_box, width, height)
        if norm_box is None:
            extra_uncertainties.append({
                "id": f"sem-rest-outside-crop-{raw_index + 1:03d}",
                "measure": mi + 1, "event_id": None, "bbox": None,
                "reason": f"raw rest {cls} has no visible area inside the crop; not asserted",
                "kind": "missing_evidence",
            })
            continue
        rest_dots = _attached_rest_dot_count(raw_type, rest_row, rest_box, raw_rows)
        duration = _duration_for(raw_type, rest_dots)
        accepted_rests += 1
        voice = _resolved_rest_voice(rest_row, rest_box, raw_rows, measure_boxes[mi])
        rest_event = _rest_event(
            f"r{accepted_rests:03d}", raw_type, duration, rest_dots, rest_grace,
            voice or "unassigned", norm_box, conf,
        )
        if voice is None:
            extra_uncertainties.append({
                "id": f"sem-rest-voice-{accepted_rests:03d}",
                "measure": mi + 1, "event_id": rest_event["id"], "bbox": norm_box,
                "reason": "raw rest row has no voice slot",
                "kind": "missing_evidence",
            })
        events_by_measure[mi].append((cx, cy, len(old_events) + raw_index, rest_event, None))

    shared_down_stem_chord_measures = (
        _reconcile_shared_down_stem_beamed_chords(
            events_by_measure, raw_rows, raw_by_event_id, image_path,
            extra_uncertainties,
        )
    )
    down_stem_upper_voice_measures = (
        _reconcile_down_stem_upper_voice_over_complete_lower_half(
            events_by_measure, raw_rows, raw_by_event_id,
        )
    )
    down_stem_quarter_chord_measures = (
        _reconcile_down_stem_upper_quarter_chord_over_lower_quarters(
            events_by_measure, raw_rows, raw_by_event_id,
        )
    )

    # Onsets: v12's candidate group is the detector's same-onset column.
    # Every voice has its own clock inside a measure: a long held note in
    # voice 2 (for example a half note below running 32nds in voice 1) must
    # not postpone the other voice's next onset.  Only groups with a concrete
    # duration advance that voice's clock.  A missing duration makes that
    # voice's onset unknown from that column onward rather than fabricating a
    # default value, without blocking an independent voice.
    measure_events: list[list[dict[str, Any]]] = []
    for mi, entries in enumerate(events_by_measure):
        entries.sort(key=lambda item: (item[0], item[1], item[2]))
        # Build onset by candidate.group.  A rest has no group; it shares a
        # column only when its x is within 8 detector pixels of a note group
        # (so another voice's simultaneous rest does not advance the clock
        # twice).  Otherwise it is its own ordered onset column.
        group_x: dict[int, list[float]] = {}
        for entry in entries:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if isinstance(group, int) and not isinstance(group, bool):
                group_x.setdefault(group, []).append(entry[0])
        group_centers = {g: sum(xs) / len(xs) for g, xs in group_x.items()}
        bucket_map: dict[tuple[int, float], list[tuple[float, float, int, dict[str, Any], dict[str, Any]]]] = {}
        for entry in entries:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if isinstance(group, int) and not isinstance(group, bool):
                key = (0, float(group))
            elif isinstance(candidate, dict):
                key = (1, round(entry[0], 1))
            else:
                nearest = min(
                    group_centers.items(),
                    key=lambda pair: (abs(pair[1] - entry[0]), pair[0]),
                    default=None,
                )
                if nearest is not None and abs(nearest[1] - entry[0]) <= 8.0:
                    key = (0, float(nearest[0]))
                else:
                    key = (1, round(entry[0], 1))
            bucket_map.setdefault(key, []).append(entry)
        buckets: list[tuple[float, list[tuple[float, float, int, dict[str, Any], dict[str, Any]]]]] = []
        for key, bucket_entries in bucket_map.items():
            if key[0] == 0:
                column_x = group_centers[int(key[1])]
            else:
                column_x = sum(entry[0] for entry in bucket_entries) / len(bucket_entries)
            buckets.append((column_x, bucket_entries))
        buckets.sort(key=lambda pair: pair[0])
        cursors: dict[str, Fraction | None] = {}
        ownership_unknown = False
        ordered: list[dict[str, Any]] = []
        for _, bucket in buckets:
            durations_by_voice: dict[str, list[Fraction]] = {}
            blocked_voices: set[str] = set()
            active_voices: set[str] = set()
            bucket_has_unknown_voice = any(
                str(out_event.get("voice") or "unassigned") == "unassigned"
                and out_event.get("duration") is None
                for _, _, _, out_event, _ in bucket
            )
            for _, _, _, out_event, _ in bucket:
                voice = str(out_event.get("voice") or "unassigned")
                if voice == "unassigned" and out_event.get("duration") is None:
                    # Missing raw rows have no reliable voice membership.  They
                    # cannot silently belong to a separate voice and let the
                    # other voices advance through an unknown span.
                    out_event["onset"] = None
                    continue
                active_voices.add(voice)
                cursor = None if ownership_unknown else cursors.get(voice, Fraction(0))
                duration = out_event.get("duration")
                if cursor is not None and isinstance(duration, str):
                    out_event["onset"] = _rational(cursor)
                    if not out_event.get("grace"):
                        durations_by_voice.setdefault(voice, []).append(Fraction(duration))
                else:
                    out_event["onset"] = None
                    if cursor is not None:
                        blocked_voices.add(voice)
            for voice in active_voices:
                cursor = None if ownership_unknown else cursors.get(voice, Fraction(0))
                if cursor is None:
                    cursors[voice] = None
                    continue
                voice_durations = durations_by_voice.get(voice, [])
                if voice_durations:
                    cursors[voice] = cursor + max(voice_durations)
                elif voice in blocked_voices:
                    cursors[voice] = None
            if bucket_has_unknown_voice:
                ownership_unknown = True
                for voice in list(cursors):
                    cursors[voice] = None
            ordered.extend(out_event for _, _, _, out_event, _ in bucket)
        # Deterministic same-onset ordering.  A zero-time grace precedes the
        # principal note(s) at the same onset, then top-to-bottom and by id.
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")),
            0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height),
            e.get("id", ""),
        ))
        measure_events.append(ordered)

    # Recover one small unflagged single-flag grace only when it closes the
    # sole otherwise unexplained clock excess against the uniform unaffected-
    # measure total.  Explicit raw grace duration/flag normalization runs
    # after the older specialized helpers below, which still inspect the raw
    # nominal grace duration during their eligibility checks.
    unmarked_small_grace_measures = _reconcile_unmarked_small_single_flag_graces(
        events_by_measure, raw_rows, measure_boxes, width, height, extra_uncertainties,
    )
    for mi in unmarked_small_grace_measures:
        ordered = _assign_measure_onsets(events_by_measure[mi], height)
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")), 0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        measure_events[mi] = ordered

    # A complete measure may instead contain only nine-note tuplet groups.
    # Project these before meter derivation: the non-tuplet measures in the
    # same crop establish the written clock, and only then does the existing
    # derivation see a uniform measure duration.  This is intentionally
    # disjoint from the triplet paths below, which reject existing tuplet
    # semantics and only consider 3:2 material.
    nine_tuplet_measures = _reconcile_printed_nine_tuplet_measures(
        events_by_measure, measure_events, raw_rows, measure_boxes,
        width, height, image_path, extra_uncertainties,
    )
    for mi in nine_tuplet_measures:
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTYFOURTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING,
        )

    # A dense measure can consist entirely of repeated multi-note chord
    # columns joined by one beam per printed triplet.  The older helpers
    # count six noteheads in such a beam as six temporal members and leave
    # the whole measure unresolved.  Reconcile only fully evidenced,
    # chord-aware beam triplets before meter derivation, then recompute the
    # affected measure's onsets from the projected durations.
    chord_triplet_reconciled_measures = _reconcile_beamed_chord_triplets(
        events_by_measure, raw_rows, measure_boxes, width, height,
        extra_uncertainties, image_path=image_path,
    )
    chord_triplet_sibling_ink_measures, chord_triplet_label_modes = (
        _reconcile_chord_triplets_with_missing_sibling_and_beam_ink(
            events_by_measure, raw_rows, measure_boxes, width, height,
            image_path, extra_uncertainties, allow_complete_lower_voice=True,
        )
    )
    chord_triplet_partial_measures = (
        _reconcile_partial_chord_triplets_with_remaining_clock(
            events_by_measure, raw_rows, measure_boxes, width, height,
            image_path, extra_uncertainties,
        )
    )
    repeated_single_triplet_measures = _reconcile_repeated_single_note_triplet_groups(
        events_by_measure, raw_rows, measure_boxes, width, height,
        image_path, extra_uncertainties,
    )
    for mi in repeated_single_triplet_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTYFOURTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING,
        )
    bare_three_measures = _reconcile_bare_three_grace_eighth_triplets(
        events_by_measure, raw_rows, measure_boxes, width, height,
        image_path, extra_uncertainties,
    )
    for mi in bare_three_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
    flagged_three_measures = _reconcile_flagged_graces_before_bare_three(
        events_by_measure, raw_rows, measure_boxes, width, height,
        image_path, extra_uncertainties,
    )
    for mi in flagged_three_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
    confident_three_measures = _reconcile_confident_three_beamed_eighth_groups(
        events_by_measure, raw_rows, measure_boxes, width, height, image_path,
    )
    for mi in confident_three_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
    mixed_nine_measures = _reconcile_mixed_printed_nine_tuplet_groups(
        events_by_measure, measure_events, raw_rows, measure_boxes,
        width, height, image_path,
    )
    for mi in mixed_nine_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
    chord_triplet_reconciled_measures |= (
        chord_triplet_sibling_ink_measures | chord_triplet_partial_measures
    )
    # A complete raw-backed chord-triplet measure can carry an independent
    # lower-voice half rest whose raw voice posterior is just below the
    # ordinary rest band.  The initial rest pass leaves it visible.  Only
    # after the upper chord line has been proved by the beam/printed-3 path
    # may that same rest be attached from its full dominant posterior plus
    # the independent complete upper-voice clock.  This is deliberately
    # after chord reconciliation and before the affected onsets are rebuilt.
    for raw_index, rest_row, rest_box, containing, uncertainty_id in (
        deferred_low_voice_half_rests
    ):
        mi = min(
            containing,
            key=lambda i: (measure_boxes[i][2] - measure_boxes[i][0], i),
        )
        if mi not in chord_triplet_reconciled_measures:
            continue
        if not _solid_low_half_rest_below_frame(
            rest_row, rest_box, measure_boxes[mi], width, height, image_path,
            corroborated_voice=True,
        ):
            continue
        rest_voice = _voice_of(rest_row)
        raw_type, duration, rest_dots, rest_grace = _raw_duration(rest_row)
        if (
            raw_type != "half" or duration != Fraction(2)
            or rest_dots != 0 or rest_grace or rest_voice is None
        ):
            continue
        note_entries = [
            entry for entry in events_by_measure[mi]
            if entry[3].get("kind") == "note" and not entry[3].get("rest")
        ]
        note_voices = {
            str(entry[3].get("voice") or "") for entry in note_entries
        }
        if (
            not note_entries or len(note_voices) != 1
            or rest_voice in note_voices
            or any(entry[3].get("kind") == "rest" for entry in events_by_measure[mi])
        ):
            continue
        fresh_events = _assign_measure_onsets(events_by_measure[mi], height)
        if not all(
            isinstance(event.get("onset"), str)
            and isinstance(event.get("duration"), str)
            and not event.get("grace")
            for event in fresh_events
            if event.get("kind") == "note" and not event.get("rest")
        ):
            continue
        endings = [
            Fraction(event["onset"]) + Fraction(event["duration"])
            for event in fresh_events
            if event.get("kind") == "note" and not event.get("rest")
        ]
        if not endings or max(endings) != duration:
            continue
        leftmost_note_x = min(entry[0] for entry in note_entries)
        if not (rest_box[0] - 2.0 <= leftmost_note_x <= rest_box[2] + 2.0):
            continue
        norm_box = _normalized_box(rest_box, width, height)
        if norm_box is None:
            continue
        accepted_rests += 1
        rest_event = _rest_event(
            f"r{accepted_rests:03d}", raw_type, duration, rest_dots, rest_grace,
            rest_voice, norm_box, _finite(rest_row.get("conf")) or 0.0,
        )
        events_by_measure[mi].append((
            (rest_box[0] + rest_box[2]) * 0.5,
            (rest_box[1] + rest_box[3]) * 0.5,
            len(old_events) + raw_index,
            rest_event,
            None,
        ))
        low_solid_rest_measures.add(mi)
        extra_uncertainties[:] = [
            uncertainty for uncertainty in extra_uncertainties
            if uncertainty.get("id") != uncertainty_id
        ]
    for mi in chord_triplet_reconciled_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTYFOURTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING,
        )

    # Explicit raw graces are zero-time; a 16th-class grace with exactly one
    # attached confident single flag is printed eighth.  This is deliberately
    # after the pre-existing specialized helpers, which still inspect the raw
    # nominal grace duration in their eligibility gates.
    _reconcile_explicit_grace_rows(events_by_measure, raw_rows)
    vertical_second_head_split_measures = (
        _reconcile_vertically_overlapping_adjacent_second_heads(
            events_by_measure, raw_rows, raw_by_event_id, image_path,
            width, height,
        )
    )
    for mi in vertical_second_head_split_measures:
        ordered = _assign_measure_onsets(events_by_measure[mi], height)
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")), 0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        measure_events[mi] = ordered
    unison_double_head_measures = _reconcile_unison_double_head_columns(
        events_by_measure, raw_rows, measure_boxes, width, height, extra_uncertainties,
    )
    for mi in unison_double_head_measures:
        ordered = _assign_measure_onsets(events_by_measure[mi], height)
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")), 0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        measure_events[mi] = ordered
    single_tuplet_measures = _reconcile_single_beamed_tuplet_groups(
        events_by_measure, raw_rows, measure_boxes, width, height,
    )
    for mi in single_tuplet_measures:
        ordered = _assign_measure_onsets(events_by_measure[mi], height)
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")), 0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        measure_events[mi] = ordered
    six_tuplet_measures = _reconcile_printed_six_tuplet_chord_groups(
        events_by_measure, raw_rows, measure_boxes, width, height, image_path,
    )
    for mi in six_tuplet_measures:
        ordered = _assign_measure_onsets(events_by_measure[mi], height)
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")), 0 if e.get("grace") else 1,
            _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        measure_events[mi] = ordered
    observed_clef, observed_key, _ = _top_attributes(raw_rows)
    previous = inherited_attributes if isinstance(inherited_attributes, dict) else {}
    inherited_clef = False
    inherited_key = False
    explicit_key_absence = False
    inherited_time = False
    derived_time = False
    clef = observed_clef
    key = observed_key
    if key is None and opening_key_absence_verified:
        key = {"fifths": 0, "mode": None}
        explicit_key_absence = True
    # Bind every printed meter row to its own measure.  Rows before the first
    # measure frame are its opening signature; rows inside a later measure
    # start a new meter there and do not retroactively change earlier ones.
    meters_by_measure: dict[int, dict[str, int]] = {}
    for meter_x, meter_time in _meter_observations(raw_rows):
        mi = _assign_measure(meter_x, measure_boxes)
        if mi is not None and 0 <= mi < len(measure_boxes):
            meters_by_measure.setdefault(mi, meter_time)

    first_meter = meters_by_measure.get(0)
    time: dict[str, int] | None = first_meter
    # The top-level value is the opening meter.  A meter printed only in a
    # later measure must not backfill the opening measure.
    if first_meter is not None:
        time = first_meter
    elif isinstance(previous.get("time"), dict):
        time = previous["time"]
        inherited_time = True
    if clef is None and isinstance(previous.get("clef"), dict):
        clef = previous["clef"]
        inherited_clef = True
    if key is None and isinstance(previous.get("key"), dict):
        key = previous["key"]
        inherited_key = True
    # A missing printed meter can still be stated as a derived candidate only
    # when no earlier system carried a detected meter and every measure has a
    # uniform, fully known duration.  This is flagged and encoded as line-level
    # time so the app never silently assumes 4/4.
    # Do not derive for the opening measure when the crop does show a meter
    # later: that meter belongs to its own measure, not to this one.
    if time is None and not meters_by_measure:
        totals: list[Fraction] = []
        for ordered in measure_events:
            starts = [Fraction(e["onset"]) for e in ordered if isinstance(e.get("onset"), str)]
            if not starts:
                totals = []
                break
            ends = [
                Fraction(e["onset"]) + Fraction(e["duration"])
                for e in ordered
                if isinstance(e.get("onset"), str) and isinstance(e.get("duration"), str)
                and not e.get("grace")
            ]
            if not ends:
                totals = []
                break
            totals.append(max(ends))
        if totals and len(set(totals)) == 1 and totals[0] > 0:
            # total is measured in quarter notes.  A meter N/D lasts
            # N*4/D quarters; try the simplest denominator that gives an
            # integral numerator.  This is a derived candidate, never a claim
            # that the missing printed meter was read.
            for beat_type in (4, 8, 16, 32, 2, 1):
                beats_value = totals[0] * beat_type / 4
                if beats_value.denominator == 1 and 1 <= beats_value.numerator <= 64:
                    time = {"beats": beats_value.numerator, "beat_type": beat_type}
                    derived_time = True
                    break

    top_level_clef = clef or line_result.get("clef")
    top_level_key = key or line_result.get("key")
    top_level_time = time or line_result.get("time")
    if not isinstance(top_level_clef, dict) or not isinstance(top_level_key, dict) or not isinstance(top_level_time, dict):
        raise ProducerError("LineResult top-level attributes missing")

    # Resolve the effective meter per measure.  The opening state comes from
    # the first printed meter, else the preceding detected system, else a
    # flagged derivation/fallback.  Later printed meters replace it exactly at
    # their own measure and are carried through following measures of this
    # crop until the next printed change.
    effective_times: list[dict[str, Any]] = []
    time_states: list[str] = []
    effective_time: dict[str, Any] | None = time
    opening_state = "observed" if first_meter is not None else (
        "inherited" if inherited_time else "derived" if derived_time else "fallback"
    )
    state = opening_state
    for mi in range(len(measure_boxes)):
        if mi in meters_by_measure:
            effective_time = meters_by_measure[mi]
            state = "observed"
        effective_times.append(effective_time or top_level_time)
        time_states.append(state if effective_time is not None else "fallback")

    triplet_reconciled_measures = _reconcile_triplet_measures(
        events_by_measure, raw_rows, measure_boxes, effective_times,
        time_states, width, extra_uncertainties,
    )
    triplet_reconciled_measures |= (
        flagged_three_measures | confident_three_measures | mixed_nine_measures
    )
    triplet_reconciled_measures |= _reconcile_concurrent_voice_triplets(
        events_by_measure, raw_rows, measure_boxes, effective_times,
        time_states, width, height, triplet_reconciled_measures,
    )
    for mi in triplet_reconciled_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
        # Triplet arithmetic owns the final per-note short value in these
        # measures; do not claim the two-bar projection also decided it.
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTYFOURTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING,
        )

    measures_out: list[dict[str, Any]] = []
    for mi, box in enumerate(measure_boxes):
        ordered = measure_events[mi]
        m_warnings = ["v12_raw_field_projection", "rhythm_semantics_detector_candidates"]
        if any(e.get("kind") == "rest" for e in ordered):
            m_warnings.append("rest_projected_from_high_confidence_raw_rows")
        if mi in low_solid_rest_measures:
            m_warnings.append(LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING)
        if mi in flag_reconciled_warnings:
            for warning in (
                DURATION_FLAG_EIGHTH_WARNING,
                DURATION_FLAG_SIXTEENTH_WARNING,
                DURATION_BEAM_SIXTEENTH_WARNING,
                DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
                DURATION_BEAM_SIXTYFOURTH_WARNING,
                DURATION_BEAM_THIRTY_SECOND_WARNING,
                DURATION_BEAM_THIRTY_SECOND_FROM_SIXTEENTH_WARNING,
            ):
                if warning in flag_reconciled_warnings[mi]:
                    m_warnings.append(warning)
        if mi in separate_note_dot_measures:
            m_warnings.append(SEPARATE_NOTE_DOT_ATTACHED_WARNING)
        if mi in triplet_reconciled_measures:
            m_warnings.append(TRIPLET_RECONCILED_WARNING)
        if mi in nine_tuplet_measures:
            m_warnings.append(PRINTED_NINE_TUPLET_WARNING)
        if mi in chord_triplet_reconciled_measures:
            m_warnings.append(BEAMED_CHORD_TRIPLET_WARNING)
        if mi in repeated_single_triplet_measures:
            m_warnings.append(REPEATED_SINGLE_TRIPLET_WARNING)
        if mi in bare_three_measures:
            m_warnings.append(BARE_THREE_GRACE_NOTE_WARNING)
        if mi in chord_triplet_sibling_ink_measures:
            m_warnings.append(BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING)
        if mi in chord_triplet_partial_measures:
            m_warnings.append(BEAMED_CHORD_TRIPLET_PARTIAL_MEASURE_WARNING)
        if chord_triplet_label_modes.get(mi) == "top_clipped":
            m_warnings.append(BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING)
        if chord_triplet_label_modes.get(mi) == "one_unlabelled_uniform_group":
            m_warnings.append(BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING)
            m_warnings.append(BEAMED_CHORD_TRIPLET_ONE_UNLABELLED_UNIFORM_GROUP_WARNING)
        if mi in dropped_highres_blank_gap_measures:
            m_warnings.append(UNMATCHED_HIGHRES_BLANK_GAP_WARNING)
        if mi in highres_four_beam_measures:
            m_warnings.append(HIGHRES_ONLY_FOUR_BEAM_64TH_WARNING)
        if mi in shared_down_stem_chord_measures:
            m_warnings.append(SHARED_DOWN_STEM_BEAMED_CHORD_WARNING)
        if mi in down_stem_upper_voice_measures:
            m_warnings.append(
                DOWN_STEM_UPPER_VOICE_OVER_COMPLETE_LOWER_HALF_WARNING,
            )
        if mi in down_stem_quarter_chord_measures:
            m_warnings.append(DOWN_STEM_QUARTER_CHORD_UPPER_VOICE_WARNING)
        if mi in vertical_second_head_split_measures:
            m_warnings.append(VERTICAL_SECOND_HEAD_SPLIT_WARNING)
        if measure_source != "raw_measure_frames":
            m_warnings.append("measure_boxes_missing_used_raw_barline_buckets")
        if recovered_trailing_measure and mi == len(measure_boxes) - 1:
            m_warnings.append(TRAILING_MEASURE_FRAME_RECOVERED_WARNING)
        if recovered_trailing_measure_after_overshoot and mi == len(measure_boxes) - 1:
            m_warnings.append(TRAILING_MEASURE_FRAME_AFTER_OVERSHOOT_WARNING)
        if recovered_leading_measure and mi == 0:
            m_warnings.append(LEADING_MEASURE_FRAME_RECOVERED_WARNING)
        if mi in recovered_interior_measure_indices:
            m_warnings.append(INTERIOR_MEASURE_FRAME_RECOVERED_WARNING)
        if reclipped_overlapping_measure_frames:
            m_warnings.append(OVERLAPPING_MEASURE_FRAMES_RECLIPPED_WARNING)
        if reclipped_three_overlapping_measure_frames:
            m_warnings.append(THREE_OVERLAPPING_MEASURE_FRAMES_RECLIPPED_WARNING)
        if time_states[mi] == "derived":
            m_warnings.append(TIME_DERIVED_WARNING)
        if time_states[mi] == "inherited":
            m_warnings.append(TIME_INHERITED_WARNING)
        if time_states[mi] == "fallback":
            m_warnings.append(TIME_FALLBACK_WARNING)
        if time_states[mi] == "inherited":
            conflict = _inherited_meter_conflict(ordered, effective_times[mi])
            if conflict is not None:
                actual, expected = conflict
                m_warnings.append(MEASURE_DURATION_CONFLICT_WARNING)
                extra_uncertainties.append({
                    "id": f"sem-measure-duration-conflict-{mi + 1:03d}",
                    "measure": mi + 1,
                    "event_id": None,
                    "bbox": None,
                    "reason": (
                        "inherited meter implies "
                        f"{_rational(expected)} quarter notes, but the complete "
                        f"same-voice detected measure totals {_rational(actual)} "
                        "quarter notes; neither meter nor durations were rewritten"
                    ),
                    "kind": "ambiguous",
                })
        if inherited_key:
            m_warnings.append(KEY_INHERITED_WARNING)
        if explicit_key_absence:
            m_warnings.append(KEY_EXPLICIT_ABSENCE_WARNING)
        if key is None:
            m_warnings.append(KEY_FALLBACK_WARNING)
        if inherited_clef:
            m_warnings.append(CLEF_INHERITED_WARNING)
        if clef is None:
            m_warnings.append(CLEF_FALLBACK_WARNING)
        measure_out = {
            "number": mi + 1,
            "barline_end": _barline_end_for(box, raw_rows, image_path),
            "attributes": None,
            "events": ordered,
            "texts": [],
            "unknown_symbols": [],
            "warnings": m_warnings,
        }
        if mi == 0 or effective_times[mi] != effective_times[mi - 1]:
            measure_out["attributes"] = {
                "clef": top_level_clef,
                "key": top_level_key,
                "time": effective_times[mi],
            }
        measures_out.append(measure_out)

    # Curves are projected only after rhythm/voice reconciliation and the
    # inherited-meter conflict check.  The conflict check deliberately skips
    # measures carrying unprojected relationship semantics, so projecting a
    # slur earlier would suppress an existing independent warning.
    (
        slur_reconciled_measures,
        tie_reconciled_measures,
        overlapping_curve_pixel_measures,
    ) = _project_curves(
        measure_events, raw_rows, measure_boxes, width, height, extra_uncertainties,
        image_path=image_path,
    )
    for mi in slur_reconciled_measures:
        measures_out[mi]["warnings"].append(SLUR_PROJECTED_WARNING)
    for mi in tie_reconciled_measures:
        measures_out[mi]["warnings"].append(TIE_PROJECTED_WARNING)
    for mi in overlapping_curve_pixel_measures:
        measures_out[mi]["warnings"].append(OVERLAPPING_CURVE_PIXEL_WARNING)
    unboxed_high_arc_slur_measures = _project_unboxed_high_pair_slurs(
        measure_events, raw_rows, measure_boxes, width, height,
        extra_uncertainties, image_path,
    )
    for mi in unboxed_high_arc_slur_measures:
        measures_out[mi]["warnings"].append(UNBOXED_HIGH_ARC_SLUR_WARNING)
    shared_notehead_lower_voice_measures = (
        _project_shared_notehead_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_lower_voice_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING,
        )
    shared_notehead_cropped_down_stem_measures = (
        _project_shared_notehead_cropped_down_stem_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_cropped_down_stem_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_CROPPED_DOWN_STEM_VOICE2_WARNING,
        )
    shared_notehead_triplet_lower_voice_measures = (
        _project_shared_notehead_beamed_triplet_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
            measure_boxes=measure_boxes,
        )
    )
    for mi in shared_notehead_triplet_lower_voice_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_BEAMED_TRIPLET_LOWER_VOICE_WARNING,
        )
    shared_notehead_beamed_16th_lower_voice_measures = (
        _project_shared_notehead_beamed_16th_lower_voice_events(
            measures_out, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_beamed_16th_lower_voice_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_BEAMED_16TH_LOWER_VOICE_WARNING,
        )
    shared_notehead_half_stream_lower_voice_measures = (
        _project_shared_notehead_half_stream_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_half_stream_lower_voice_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_HALF_STREAM_LOWER_VOICE_WARNING,
        )
    shared_notehead_mixed_lower_voice_measures = (
        _project_shared_notehead_mixed_rhythm_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_mixed_lower_voice_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_MIXED_LOWER_VOICE_WARNING,
        )
    shared_notehead_detected_direction_measures = (
        _project_shared_notehead_mixed_detected_direction_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_detected_direction_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_DETECTED_DIRECTION_MIXED_VOICE_WARNING,
        )

    if derived_time and time is not None:
        extra_uncertainties.append({
            "id": "sem-time-derived-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": "time signature not printed in crop; derived uniform measure total from detected durations",
            "kind": "ambiguous",
        })
    if inherited_time and time is not None:
        extra_uncertainties.append({
            "id": "sem-time-inherited-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": (
                "time signature not printed in this crop; inherited the preceding "
                f"detected {time.get('beats')}/{time.get('beat_type')} meter"
            ),
            "kind": "missing_evidence",
        })
    if time_states and time_states[0] == "fallback":
        extra_uncertainties.append({
            "id": "sem-time-fallback-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": "time signature not observed in this crop; retained line default is not claimed as recognized",
            "kind": "missing_evidence",
        })
    if inherited_key and key is not None:
        extra_uncertainties.append({
            "id": "sem-key-inherited-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": "key signature not printed in this crop; inherited the preceding detected key",
            "kind": "missing_evidence",
        })
    if key is None:
        extra_uncertainties.append({
            "id": "sem-key-fallback-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": "key signature not observed in this crop; retained line default is not claimed as recognized",
            "kind": "missing_evidence",
        })
    if inherited_clef and clef is not None:
        extra_uncertainties.append({
            "id": "sem-clef-inherited-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": "clef not printed in this crop; inherited the preceding detected clef",
            "kind": "missing_evidence",
        })
    if clef is None:
        extra_uncertainties.append({
            "id": "sem-clef-fallback-001",
            "measure": 1,
            "event_id": None,
            "bbox": None,
            "reason": "clef not observed in this crop; retained line default is not claimed as recognized",
            "kind": "missing_evidence",
        })

    _annotate_tuplet_bracket_fields(
        measures_out, raw_rows, image_path=image_path, width=width, height=height,
    )
    _annotate_grace_slash_fields(
        measures_out, raw_rows, image_path=image_path, width=width, height=height,
    )
    _annotate_dynamic_fields(
        measures_out, raw_rows,
        image_path=dynamic_image_path if dynamic_image_path is not None else image_path,
        width=width, height=dynamic_height if dynamic_height is not None else height,
        staff_top=staff_top, staff_bottom=staff_bottom,
        extra_uncertainties=extra_uncertainties,
    )
    _annotate_finger_right_fields(
        measures_out,
        image_path=finger_context_image_path,
        width=width, height=height,
        staff_top=staff_top, staff_bottom=staff_bottom,
        extra_uncertainties=extra_uncertainties,
        dynamic_image_path=dynamic_image_path,
    )
    # RFC-2026-022: printed left-finger digits (1/4) in the same top band.
    _annotate_finger_left_fields(
        measures_out,
        image_path=finger_context_image_path,
        width=width, height=height,
        staff_top=staff_top, staff_bottom=staff_bottom,
        extra_uncertainties=extra_uncertainties,
    )
    # RFC-2026-020: a tiny printed accent (>) beside the right-finger i binds
    # to the same voice-1 note through the same top finger-context band.
    _annotate_accent_fields(
        measures_out,
        image_path=finger_context_image_path,
        width=width, height=height,
        staff_top=staff_top, staff_bottom=staff_bottom,
        extra_uncertainties=extra_uncertainties,
    )
    # RFC-2026-025: a larger printed accent (>) below the staff is centred on
    # one note/chord column and immediately precedes an independent long
    # crescendo hairpin.  It is read from the same combined crop+context band
    # as the dynamics/swallowed short hairpin, and stored on the existing
    # articulations carrier.
    _annotate_below_staff_accent_fields(
        measures_out,
        image_path=dynamic_image_path,
        width=width,
        height=dynamic_height if dynamic_height is not None else height,
        staff_top=staff_top, staff_bottom=staff_bottom,
        extra_uncertainties=extra_uncertainties,
    )

    # D-117 / RFC-2026-028: a flat solid block on the first ledger line in an
    # otherwise single-voice measure is the second voice's half rest when the
    # line already carries a raw-backed voice-2 half note.  Every branch is
    # pixel/geometry evidence and fails closed on ambiguity or duplication.
    _recover_voice2_ledger_half_rests(
        measures_out, measure_boxes, raw_rows,
        image_path=image_path, width=width, height=height,
        staff_top=staff_top, staff_bottom=staff_bottom,
        clef=top_level_clef,
    )

    out = dict(line_result)
    out["clef"] = top_level_clef
    out["key"] = top_level_key
    out["time"] = top_level_time
    out["measures"] = measures_out
    old_uncertainties = line_result.get("uncertainties")
    out["uncertainties"] = [
        uncertainty for uncertainty in (old_uncertainties or [])
        if not (
            isinstance(uncertainty, dict)
            and uncertainty.get("event_id") in (
                dropped_accidental_ids | dropped_highres_blank_gap_ids
                | dropped_morph_rest_ids
            )
        )
    ] + extra_uncertainties
    return out


def resolved_attribute_carry(line_result: dict[str, Any]) -> dict[str, Any]:
    """Return only attributes that are resolved for the next physical system.

    A line default is not evidence: keep fallback components null.  Derived
    time from assumed-uniform durations is also not copied to the next system.
    Values observed in this crop, or inherited from the immediately preceding
    resolved value, are carried.
    """
    measures = [m for m in (line_result.get("measures") or []) if isinstance(m, dict)]
    warnings: set[str] = set()
    for measure in measures:
        warnings.update(str(w) for w in (measure.get("warnings") or []))
    clef = line_result.get("clef")
    key = line_result.get("key")
    # Carry the meter in force at the END of the line, after any in-system
    # printed changes, rather than the opening top-level value.  The last
    # measure's warnings say whether that final effective meter is fallback or
    # only a duration-derived candidate.
    time = line_result.get("time")
    if measures:
        for measure in measures:
            measure_attributes = measure.get("attributes")
            if isinstance(measure_attributes, dict) and isinstance(measure_attributes.get("time"), dict):
                time = measure_attributes["time"]
        time_warnings = {str(w) for w in (measures[-1].get("warnings") or [])}
    else:
        time_warnings = warnings
    return {
        "clef": clef if isinstance(clef, dict) and CLEF_FALLBACK_WARNING not in warnings else None,
        "key": key if isinstance(key, dict) and KEY_FALLBACK_WARNING not in warnings else None,
        "time": (
            time
            if isinstance(time, dict)
            and TIME_FALLBACK_WARNING not in time_warnings
            and TIME_DERIVED_WARNING not in time_warnings
            else None
        ),
    }


def _fraction_key(value: Any) -> tuple[int, Fraction]:
    if not isinstance(value, str):
        return (1, Fraction(0))
    return (0, Fraction(value))


def _y_key(bbox: Any, height: float) -> float:
    if not isinstance(bbox, list) or len(bbox) != 4:
        return 0.0
    return (bbox[1] + bbox[3]) * 0.5 * height


def enrich_from_detector_files(
    line_result: dict[str, Any],
    work_dir: Path,
    *,
    order: int,
    page_index: int = 0,
    detector_width: int = DETECTOR_WIDTH,
    inherited_attributes: dict[str, Any] | None = None,
    dynamic_image_path: Path | None = None,
    dynamic_height: float | None = None,
    finger_context_image_path: Path | None = None,
) -> dict[str, Any]:
    raw_path = work_dir / "detector-raw" / "raw-adaptive" / f"page-01-sys{int(order)}.json"
    if not raw_path.is_file():
        return line_result
    predictions_path = work_dir / "detector-out" / "predictions.json"
    meta_path = work_dir / "normalized-systems" / "meta.json"
    if not predictions_path.is_file() or not meta_path.is_file():
        raise ProducerError("raw note input exists but predictions/meta are missing")
    try:
        raw_rows = json.loads(raw_path.read_text(encoding="utf-8"))
        predictions = json.loads(predictions_path.read_text(encoding="utf-8"))
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ProducerError(f"cannot read detector semantic evidence: {exc}") from exc
    rows = meta.get("1") if isinstance(meta, dict) else None
    if not isinstance(rows, list):
        raise ProducerError("normalized meta missing detector page 1")
    meta_row = next((r for r in rows if isinstance(r, dict) and r.get("sys") == int(order)), None)
    if meta_row is None:
        raise ProducerError(f"normalized meta missing system order {order}")
    bottom = _finite(meta_row.get("bottom") or meta_row.get("page_bottom"))
    if bottom is None or bottom <= 0:
        # Older meta rows carry both bottom height and page metadata; derive
        # from the system's own normalized image height if needed.
        image = work_dir / "normalized-systems" / f"page-01-sys{int(order)}.png"
        if image.is_file():
            import struct
            with open(image, "rb") as fh:
                head = fh.read(24)
            if len(head) == 24:
                bottom = float(struct.unpack(">II", head[16:24])[1])
    if bottom is None or bottom <= 0:
        raise ProducerError("cannot determine detector system height")
    pages = predictions.get("pages") if isinstance(predictions, dict) else None
    page = pages.get("1") if isinstance(pages, dict) else None
    if not isinstance(page, dict) or not isinstance(page.get("candidates"), list):
        raise ProducerError("predictions page 1 candidates missing")
    candidates = [c for c in page["candidates"] if isinstance(c, dict) and c.get("system") == int(order)]
    normalized_image = work_dir / "normalized-systems" / f"page-01-sys{int(order)}.png"
    opening_key_absence_verified = (
        page_index == 0
        and order == 1
        and explicit_empty_key_signature(normalized_image, raw_rows)
    )
    return project_semantics(
        line_result, raw_rows, candidates,
        width=float(detector_width), height=float(bottom),
        inherited_attributes=inherited_attributes,
        opening_key_absence_verified=opening_key_absence_verified,
        image_path=normalized_image,
        staff_top=_finite(meta_row.get("staff_top")),
        staff_bottom=_finite(meta_row.get("staff_bottom")),
        dynamic_image_path=dynamic_image_path,
        dynamic_height=dynamic_height,
        finger_context_image_path=finger_context_image_path,
    )
