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
DURATION_BEAM_SIXTYFOURTH_WARNING = (
    "short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem"
)
DURATION_BEAM_THIRTY_SECOND_WARNING = (
    "short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_64th"
)
MEASURE_DURATION_CONFLICT_WARNING = "inherited_meter_conflicts_with_complete_detected_measure_duration"
TRIPLET_RECONCILED_WARNING = (
    "triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"
)
SLUR_PROJECTED_WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"
TIE_PROJECTED_WARNING = "tie_endpoints_projected_from_isolated_raw_curve_geometry"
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
UNMATCHED_HIGHRES_BLANK_GAP_WARNING = (
    "highres_only_blank_gap_candidate_not_asserted_as_note"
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


def _unflagged_downward_stem_evidence(
    note_box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    min_visible_rows_below: int = 18,
) -> dict[str, int] | None:
    """Measure a plain, unflagged quarter-note stem leaving a filled notehead.

    A shared notehead can carry two independent printed stems.  This helper
    proves only the lower-voice half from the actual grayscale image: a filled
    dark notehead, a continuous light-gray-inclusive vertical stem leaving its
    lower edge, a narrow body all the way down (so no flag or beam branches
    sideways), and at least eighteen fully visible rows with no ink below the
    stem tip.  It deliberately makes no pitch, meter or duration inference for
    the upper stem.  Callers still gate the raw row and upper rhythm fields.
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
    for y in range(run_start + 7, max(run_start + 8, run_end - 4)):
        left = max(0, x_down - 20)
        right = min(image_width - 1, x_down + 20)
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
    below_count = sum(
        1
        for y in range(below_start, below_end)
        for x in range(max(0, x_down - 12), min(image_width, x_down + 13))
        if pixels[y * image_width + x] < 210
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
        "dark_pixels_below_tip": below_count,
        "visible_rows_below_tip": below_end - below_start,
    }


def _shared_notehead_upward_stem_to_raw_beam_evidence(
    note_box: list[float],
    raw_rows: list[dict[str, Any]],
    pixels: bytes,
    image_width: int,
    image_height: int,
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
        if row.get("cls") != "beam" or not _valid_detector_confidence(row):
            continue
        beam_box = _box(row.get("xyxy"))
        if beam_box is None:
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


def _measure_boxes(raw_rows: list[dict[str, Any]]) -> list[list[float]]:
    boxes = []
    for row in raw_rows:
        if row.get("cls") != "measure":
            continue
        box = _box(row.get("xyxy"))
        if box is not None:
            boxes.append(box)
    return _non_overlapping_boxes(boxes)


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
    trailing = [x for x in _barline_boundaries(raw_rows, width) if x > right + 4.0]
    if len(trailing) != 2:
        return None
    left, end = trailing
    if left - right > 20.0 or end - left < 24.0 or end > width + 4.0:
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
    if frame[0] > opening + 2.0 or frame[0] < opening - 120.0:
        return None
    if frame[2] <= middle + 4.0 or frame[2] >= closing - 24.0:
        return None
    if frame[2] - middle >= 0.25 * (closing - middle):
        return None
    return [middle, frame[1], closing, frame[3]]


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


def _barline_end_for(measure_box: list[float], raw_rows: list[dict[str, Any]]) -> str:
    x1 = measure_box[2]
    candidates: list[tuple[float, str]] = []
    for row in raw_rows:
        cls = row.get("cls")
        mapped = _BARLINE_END.get(str(cls))
        box = _box(row.get("xyxy"))
        if mapped is None or box is None:
            continue
        center = (box[0] + box[2]) * 0.5
        if abs(center - x1) <= 8.0:
            candidates.append((abs(center - x1), mapped))
    return min(candidates)[1] if candidates else "unknown"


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
            or raw_type not in ("64th", "32nd", "16th")
            or dots != 0
            or grace
        ):
            continue
        attrs = row.get("attrs") if isinstance(row.get("attrs"), dict) else {}
        stem_dir = attrs.get("stem_dir")
        if (
            raw_type in ("32nd", "16th")
            and stem_dir in ("up", "both")
            and _four_bar_up_stem_evidence(
                box, pixels, image_width, image_height,
                minimum_bar_height=5,
            ) is not None
        ):
            out[id(row)] = "64th"
            continue
        if (
            raw_type == "64th"
            and stem_dir == "up"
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

    stem_left = max(0, int(math.floor(x1)) - 4)
    stem_right = min(image_width - 1, int(math.ceil(x1)) + 1)
    minimum_stem_run = max(
        8, int(round(note_height * minimum_stem_height_factor)),
    )
    stem_gray_max = 210 if stem_gray_inclusive else 209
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


def _four_bar_up_stem_evidence(
    box: list[float],
    pixels: bytes,
    image_width: int,
    image_height: int,
    *,
    minimum_bar_height: int = 3,
) -> tuple[int, list[tuple[int, int, int]]] | None:
    """Return an upward stem column and four stacked beam bars, if visible."""
    return _stacked_bar_up_stem_evidence(
        box, pixels, image_width, image_height,
        expected_bars=4,
        minimum_bar_height=minimum_bar_height,
        minimum_stem_height_factor=4.0,
    )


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
    aligned four-bar up-stem evidence, must share that level.  Then and only
    then is ``64th`` / duration 1/16 and that one concrete voice projected;
    the original raw-row-missing uncertainty stays visible with its reason
    updated.  Nothing is filled from spacing, a metre assumption, or a global
    detector threshold change.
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

    backed: list[tuple[str, float, float, tuple[int, list[tuple[int, int, int]]]]] = []
    for row, raw_box in raw_notes:
        if not _valid_detector_confidence(row):
            continue
        if row.get("cls") != "note_64th":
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
        voices: list[str] = []
        nearest = math.inf
        for voice, bx, by, (_, bars) in backed:
            dx = abs(bx - cx)
            if dx > 80.0 or abs(by - cy) > max(4.0, half_height * 0.5):
                continue
            if abs(bars[0][0] - candidate_bars[0][0]) > 12:
                continue
            if abs(bars[-1][1] - candidate_bars[-1][1]) > 12:
                continue
            voices.append(voice)
            nearest = min(nearest, dx)
        if len(voices) < 2 or len(set(voices)) != 1 or nearest > 45.0:
            continue
        out[id(candidate)] = {
            "type": "64th",
            "duration": _rational(_TYPE_TO_FRACTION["64th"]),
            "voice": voices[0],
        }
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


def _reconcile_beamed_chord_triplets(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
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

        columns: dict[int, list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]] = {}
        eligible = True
        for entry in entries:
            candidate = entry[4]
            group = candidate.get("group") if isinstance(candidate, dict) else None
            if not isinstance(group, int) or isinstance(group, bool):
                eligible = False
                break
            columns.setdefault(group, []).append(entry)
        if not eligible or any(len(members) < 2 for members in columns.values()):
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
                group = entry[4].get("group")
                if not isinstance(group, int) or isinstance(group, bool):
                    eligible = False
                    break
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

        voices = {str(entry[3].get("voice") or "") for entry in entries}
        if len(voices) != 1:
            continue
        voice = next(iter(voices))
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
        for record in beam_records:
            for entry in record["members"]:
                event = entry[3]
                event["type"] = nominal_type
                event["duration"] = _rational(per_note)
                event["tuplet"] = {"actual": 3, "normal": 2}
                event["voice"] = voice
                event["dots"] = 0
                event["grace"] = False
        out.add(mi)
    return out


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
      non-triplet event's duration already evidenced by a raw note/rest row.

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
            if len(inside_labels) != 1 or len(touching_ratios) != 1:
                eligible = False
                break
            label_id, ratio_id = id(inside_labels[0]), id(touching_ratios[0])
            if label_id in matched_labels or ratio_id in matched_ratios:
                eligible = False
                break
            matched_labels.add(label_id)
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

        non_triplet_total = Fraction(0)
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
            non_triplet_total += Fraction(duration)
        if not eligible:
            continue

        meter = effective_times[mi]
        beats = _finite(meter.get("beats"))
        beat_type = _finite(meter.get("beat_type"))
        if beats is None or beat_type is None or beats <= 0 or beat_type <= 0:
            continue
        expected = Fraction(int(beats) * 4, int(beat_type))
        residual = expected - non_triplet_total
        group_count = len(groups_for_measure)
        if residual <= 0 or group_count <= 0:
            continue
        per_group = residual / group_count
        per_note = per_group / 3
        nominal = per_note * Fraction(3, 2)
        nominal_types = [name for name, value in _TYPE_TO_FRACTION.items() if value == nominal]
        if len(nominal_types) != 1:
            continue
        nominal_type = nominal_types[0]

        recovered_ids: set[str] = set()
        for members, voice, _ in groups_for_measure:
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
            if longest >= 0.85 * span:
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
        if has_three_bars(box):
            out.append(box)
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


def _reconcile_chord_triplets_with_missing_sibling_and_beam_ink(
    events_by_measure: list[list[tuple[float, float, int, dict[str, Any], dict[str, Any] | None]]],
    raw_rows: list[dict[str, Any]],
    measure_boxes: list[list[float]],
    width: float,
    height: float,
    image_path: Path | None,
    extra_uncertainties: list[dict[str, Any]],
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
        if (
            not eligible or not unmatched
            or chord_total not in (48, 49)
            or len(others) > 1
            or (not others and chord_total != 49)
            or (others and chord_total != 48)
        ):
            continue
        chord_voices = {_voice_of(raw) for _, raw in chord_backed}
        if len(chord_voices) != 1:
            continue
        chord_voice = next(iter(chord_voices))
        if chord_voice in (None, "unassigned", "unspecified"):
            continue

        bass_duration: Fraction | None = None
        if others:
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
                bass_event.get("kind") != "note" or bass_event.get("rest")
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

        beams = _pixel_verified_three_bar_beam_boxes(
            raw_rows, measure_box, width, height, image_path,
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
    if curve[3] > min(notehead_tops) - _CURVE_ENDPOINT_Y_TOLERANCE:
        return False
    if not any(
        row.get("cls") == "beam"
        and (beam := _box(row.get("xyxy"))) is not None
        and beam[0] <= curve[0] and beam[2] >= curve[2]
        and beam[1] > curve[3]
        and beam[0] <= ordered[0][5] and beam[2] >= ordered[2][5]
        for row in raw_rows
    ):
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
        # A slur printed above a beamed high-register passage can be separated
        # from both noteheads by the stems/beam itself.  In that case the
        # vertical-band rule finds no endpoint even though the isolated raw
        # arc spans exactly two printed columns.  Keep the strict band as the
        # primary admission rule; only when it admits none, admit the
        # horizontal candidates if there are exactly two.  Everything below
        # still requires one measure, one concrete voice, ordered onsets and
        # no intervening printed column, and a curve over a longer passage
        # remains unresolved rather than guessing its endpoints.
        if not hits and len(horizontally_admitted) == 2:
            hits = list(horizontally_admitted)
        hits.sort(key=lambda item: (item[5], item[0], item[1]))
        high_three_note_slur = False
        middle_item = None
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
                if not cross_measure_tie:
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
            se["tie"] = {"start": True, "stop": False}
            te["tie"] = {"start": False, "stop": True}
            affected_ties.update((start[0], stop[0]))
        else:
            se["slur"] = {"start": True, "stop": False, "kind": "legato"}
            te["slur"] = {"start": False, "stop": True, "kind": "legato"}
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
        if (left + right) * 0.5 - min(top_profile) < 1.0:
            continue

        center_x = (x0 + x1) * 0.5
        measure_index = _assign_measure(center_x, measure_boxes)
        if (
            measure_index is None
            or measure_index not in event_top_by_measure
            or y1 > system_event_top - 4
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
        se["slur"] = {"start": True, "stop": False, "kind": "legato"}
        te["slur"] = {"start": False, "stop": True, "kind": "legato"}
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
    evidenced by the blind read of p003-s01:

    * the measure has only concrete voice-1 notes (no rests, unknown voices,
      grace notes, dots or tuplets), and its complete voice-1 clock ends at
      two quarter notes;
    * the sole onset-zero event is a raw-backed ``note_16th``/``note_32nd``
      row with detector ``stem_dir=both`` and raw ``voice_slot=1``, projected
      to concrete 16th/1/4 voice 1 with no existing tie, slur or fingering;
    * the raw row has ordinary detector confidence, and the actual pixels
      pass :func:`_unflagged_downward_stem_evidence`.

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
            or target.get("type") != "16th" or target.get("duration") != "1/4"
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
            raw_type not in ("16th", "32nd") or raw_duration is None
            or raw_dots != 0 or raw_grace
            or attrs.get("stem_dir") != "both"
            or attrs.get("voice_slot") != "1"
            or raw_box is None
        ):
            continue
        if _unflagged_downward_stem_evidence(
            raw_box, pixels, image_width, image_height,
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


def _project_shared_notehead_beamed_triplet_lower_voice_events(
    measures_out: list[dict[str, Any]],
    raw_rows: list[dict[str, Any]],
    raw_by_event_id: dict[str, dict[str, Any]],
    image_path: Path | None,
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

    candidate_boxes = [
        box for candidate in candidates
        if isinstance((box := _box(candidate.get("bbox"))), list)
    ]

    # Measures: prefer detector's measure frames.  Barlines are a geometry
    # fallback only when no frame exists.  A single frame-less bucket is never
    # presented as a detected measure number.
    measure_boxes = _measure_boxes(raw_rows)
    measure_source = "raw_measure_frames"
    reclipped_overlapping_measure_frames = False
    recovered_trailing_measure = False
    recovered_trailing_measure_after_overshoot = False
    if not measure_boxes:
        measure_boxes = _fallback_bucket_boxes(_barline_boundaries(raw_rows, width), width)
        measure_source = "raw_barline_buckets"
    else:
        reclipped_boxes = _reclip_overlapping_measure_boxes_to_barlines(
            raw_rows, measure_boxes, width,
        )
        if reclipped_boxes is not None:
            measure_boxes = reclipped_boxes
            reclipped_overlapping_measure_frames = True
        else:
            recovered_box = _recover_trailing_measure_box(raw_rows, measure_boxes, width)
            if recovered_box is not None:
                measure_boxes.append(recovered_box)
                recovered_trailing_measure = True
            else:
                recovered_box = _recover_trailing_measure_box_after_overshoot(
                    raw_rows, measure_boxes, width,
                )
                if recovered_box is not None:
                    measure_boxes.append(recovered_box)
                    recovered_trailing_measure_after_overshoot = True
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
                        DURATION_BEAM_THIRTY_SECOND_WARNING
                        if raw_type == "32nd"
                        else DURATION_BEAM_SIXTEENTH_WARNING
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
            else:
                out_event["voice"] = "unassigned"
        events_by_measure[mi].append((cx, cy, index, out_event, candidate))

    for uncertainty in extra_uncertainties:
        if (
            str(uncertainty.get("id", "")).startswith("sem-missing-")
            and uncertainty.get("event_id") in highres_four_beam_event_ids
        ):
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
        # rest must also intersect the detected measure frame vertically.
        # Keep the rejected raw row visible as missing evidence.
        vertically_contained = [
            i for i in containing
            if rest_box[3] > measure_boxes[i][1] and rest_box[1] < measure_boxes[i][3]
        ]
        if not vertically_contained:
            extra_uncertainties.append({
                "id": f"sem-rest-outside-measure-frame-{raw_index + 1:03d}",
                "measure": None, "event_id": None, "bbox": None,
                "reason": (
                    f"raw rest {cls} is vertically outside every horizontally "
                    "containing measure frame; not asserted"
                ),
                "kind": "missing_evidence",
            })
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
        accepted_rests += 1
        voice = _voice_of(rest_row)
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
        # Deterministic same-onset ordering: low candidate index then top-to-bottom.
        ordered.sort(key=lambda e: (
            _fraction_key(e.get("onset")), _y_key(e.get("bbox"), height), e.get("id", ""),
        ))
        measure_events.append(ordered)

    # A dense measure can consist entirely of repeated multi-note chord
    # columns joined by one beam per printed triplet.  The older helpers
    # count six noteheads in such a beam as six temporal members and leave
    # the whole measure unresolved.  Reconcile only fully evidenced,
    # chord-aware beam triplets before meter derivation, then recompute the
    # affected measure's onsets from the projected durations.
    chord_triplet_reconciled_measures = _reconcile_beamed_chord_triplets(
        events_by_measure, raw_rows, measure_boxes, width, height,
    )
    chord_triplet_sibling_ink_measures, chord_triplet_label_modes = (
        _reconcile_chord_triplets_with_missing_sibling_and_beam_ink(
            events_by_measure, raw_rows, measure_boxes, width, height,
            image_path, extra_uncertainties,
        )
    )
    chord_triplet_reconciled_measures |= chord_triplet_sibling_ink_measures
    for mi in chord_triplet_reconciled_measures:
        measure_events[mi] = _assign_measure_onsets(events_by_measure[mi], height)
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTEENTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_SIXTYFOURTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_WARNING,
        )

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
            DURATION_BEAM_SIXTYFOURTH_WARNING,
        )
        flag_reconciled_warnings.get(mi, set()).discard(
            DURATION_BEAM_THIRTY_SECOND_WARNING,
        )

    measures_out: list[dict[str, Any]] = []
    for mi, box in enumerate(measure_boxes):
        ordered = measure_events[mi]
        m_warnings = ["v12_raw_field_projection", "rhythm_semantics_detector_candidates"]
        if any(e.get("kind") == "rest" for e in ordered):
            m_warnings.append("rest_projected_from_high_confidence_raw_rows")
        if mi in flag_reconciled_warnings:
            for warning in (
                DURATION_FLAG_EIGHTH_WARNING,
                DURATION_FLAG_SIXTEENTH_WARNING,
                DURATION_BEAM_SIXTEENTH_WARNING,
                DURATION_BEAM_SIXTYFOURTH_WARNING,
                DURATION_BEAM_THIRTY_SECOND_WARNING,
            ):
                if warning in flag_reconciled_warnings[mi]:
                    m_warnings.append(warning)
        if mi in triplet_reconciled_measures:
            m_warnings.append(TRIPLET_RECONCILED_WARNING)
        if mi in chord_triplet_reconciled_measures:
            m_warnings.append(BEAMED_CHORD_TRIPLET_WARNING)
        if mi in chord_triplet_sibling_ink_measures:
            m_warnings.append(BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING)
        if chord_triplet_label_modes.get(mi) == "top_clipped":
            m_warnings.append(BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING)
        if chord_triplet_label_modes.get(mi) == "one_unlabelled_uniform_group":
            m_warnings.append(BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING)
            m_warnings.append(BEAMED_CHORD_TRIPLET_ONE_UNLABELLED_UNIFORM_GROUP_WARNING)
        if mi in dropped_highres_blank_gap_measures:
            m_warnings.append(UNMATCHED_HIGHRES_BLANK_GAP_WARNING)
        if mi in highres_four_beam_measures:
            m_warnings.append(HIGHRES_ONLY_FOUR_BEAM_64TH_WARNING)
        if measure_source != "raw_measure_frames":
            m_warnings.append("measure_boxes_missing_used_raw_barline_buckets")
        if recovered_trailing_measure and mi == len(measure_boxes) - 1:
            m_warnings.append(TRAILING_MEASURE_FRAME_RECOVERED_WARNING)
        if recovered_trailing_measure_after_overshoot and mi == len(measure_boxes) - 1:
            m_warnings.append(TRAILING_MEASURE_FRAME_AFTER_OVERSHOOT_WARNING)
        if reclipped_overlapping_measure_frames:
            m_warnings.append(OVERLAPPING_MEASURE_FRAMES_RECLIPPED_WARNING)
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
            "barline_end": _barline_end_for(box, raw_rows),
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
    shared_notehead_triplet_lower_voice_measures = (
        _project_shared_notehead_beamed_triplet_lower_voice_events(
            measures_out, raw_rows, raw_by_event_id, image_path,
        )
    )
    for mi in shared_notehead_triplet_lower_voice_measures:
        measures_out[mi]["warnings"].append(
            SHARED_NOTEHEAD_BEAMED_TRIPLET_LOWER_VOICE_WARNING,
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
    )
