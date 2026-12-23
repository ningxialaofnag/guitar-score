#!/usr/bin/env python3
"""Freeze p004-s02 rhythm/voice truth from frozen blind annotation + pixels.

Only visible rhythm and voice-layer facts are adjudicated.  The normalized
crop clips several printed tuplet digits; the earlier blind reports preserve
that visibility exactly.  Complete printed 3s and three beams establish all
16 groups as 32nd-note triplets (3:2, duration 1/12 quarter).  Measure 1 adds
one quarter voice-2 event sharing the first column's low printed notehead and
plain downward stem.  Measure 2 has one separate hollow half-note voice-2
event.  Pitch, meter, tie/slur and all other semantic fields remain
unadjudicated.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


BLIND_SHA256 = "50acaee227bd23aa7048f977cc17a31989d7a299127c79e73eb6a780ecd0c5b8"
SOURCE_SHA256 = "fcb7c00763c2d604fadf6088ce051ae7f5cdccc0f29846907bcc8f25e91a9211"
CONTACT_SHA256 = "674c5f3c9fae365581878409ce8489c2a763fe74a4e72a26f6ebc69d7257bbd8"
BLIND_SCHEMA = "recognition-rhythm-voice-blind-annotation/1.2"
TRUTH_SCHEMA = "recognition-rhythm-voice-truth/1.1"
SCOPE = "blind_image_adjudicated_rhythm_voice_p004_s02_only_not_pitch_not_meter_not_full_score"
SOURCE_IMAGE = "artifacts/after-slice46/raw-evidence/p004-s02.normalized.png"
BLIND_FILE = "blind-rhythm-p004-s02.json"
TRIPLET = {"actual": 3, "normal": 2}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fraction_text(value: Fraction) -> str:
    return str(value.numerator) if value.denominator == 1 else f"{value.numerator}/{value.denominator}"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--blind-annotation", type=Path, required=True)
    parser.add_argument("--source-image", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def add_voice1_events(
    notes: list[dict[str, Any]],
    measure_ordinal: int,
    beamed_counts_by_column: list[int],
) -> list[int]:
    indices: list[int] = []
    for column_ordinal, count in enumerate(beamed_counts_by_column, start=1):
        onset = Fraction(column_ordinal - 1, 12)
        for rank in range(1, count + 1):
            event = {
                "index": len(notes),
                "measure_ordinal": measure_ordinal,
                "column_ordinal": column_ordinal,
                "column_notehead_rank_in_voice": rank,
                "voice": "1",
                "type": "32nd",
                "duration": "1/12",
                "dots": 0,
                "onset": fraction_text(onset),
                "grace": False,
                "tuplet": dict(TRIPLET),
                "beamed_upward_stem": True,
            }
            notes.append(event)
            indices.append(event["index"])
    return indices


def add_lower_event(
    notes: list[dict[str, Any]],
    measure_ordinal: int,
    type_name: str,
    duration: str,
    shared: bool,
) -> int:
    event: dict[str, Any] = {
        "index": len(notes),
        "measure_ordinal": measure_ordinal,
        "column_ordinal": 1,
        "column_notehead_rank_in_voice": 1,
        "voice": "2",
        "type": type_name,
        "duration": duration,
        "dots": 0,
        "onset": "0",
        "grace": False,
        "tuplet": None,
        "own_downward_plain_stem": True,
        "shares_printed_notehead_with_voice1_column_ordinal": 1 if shared else None,
        "shares_printed_notehead_with_voice1_column_notehead_rank": 3 if shared else None,
        "separate_low_notehead": not shared,
    }
    notes.append(event)
    return event["index"]


def main() -> None:
    args = parse_args()
    if sha256(args.blind_annotation) != BLIND_SHA256:
        raise AssertionError("blind annotation identity changed after freeze")
    if sha256(args.source_image) != SOURCE_SHA256:
        raise AssertionError("source normalized image identity changed")
    blind = json.loads(args.blind_annotation.read_text(encoding="utf-8"))
    if blind["schema"] != BLIND_SCHEMA or blind["scope"] != (
        "blind_image_read_of_p004_s02_two_measures_rhythm_and_voice_layers"
    ):
        raise AssertionError("not the frozen blind rhythm/voice annotation")
    if blind["source_image_sha256"] != SOURCE_SHA256 or blind["source_image_size"] != [2380, 285]:
        raise AssertionError("blind annotation does not bind the source image geometry")
    if blind["blind_to_recognizer_output"] is not True or blind["human_signature_claimed"] is not False:
        raise AssertionError("affirm independent visual annotation, not recognizer output or human signature")
    if blind["printed_meter_visible_in_crop"] is not False or blind["printed_meter"] is not None:
        raise AssertionError("this crop has no printed meter to adjudicate")
    if blind["printed_measure_number_visible_at_line_start"] != "52":
        raise AssertionError("visible printed measure number mismatch")
    if blind["measure_count"] != 2:
        raise AssertionError("expected two measured bars")
    if len(blind["readers"]) != 4 or len(blind["reader_reports"]) != 4:
        raise AssertionError("expected four fresh image-only reader reports")

    beam = blind["beam_count_adjudication"]
    if beam["used_recognizer_output"] is not False or len(beam["groups"]) != 16:
        raise AssertionError("source-pixel beam adjudication changed")
    if any(group["beam_count"] != 3 for group in beam["groups"]):
        raise AssertionError("not all 16 beam groups have three bars")
    printed = blind["printed_triplet_digit_adjudication"]
    if printed["used_recognizer_output"] is not False or len(printed["groups"]) != 16:
        raise AssertionError("source-page printed-digit adjudication changed")
    if printed["result_per_measure"] != {"1": ["3"] * 8, "2": ["3"] * 8}:
        raise AssertionError("printed triplet digits changed")
    if printed["contact_sheet_sha256"] != CONTACT_SHA256:
        raise AssertionError("printed-3 contact sheet hash changed")
    if any(row["visual_printed_digit"] != "3" or row["dark_lt128_pixels"] < 300 for row in printed["groups"]):
        raise AssertionError("printed digit row or ink evidence changed")

    measure1_counts = [3] + [2] * 23
    measure2_counts = [2] * 24
    for measure_ordinal, expected_counts in ((1, measure1_counts), (2, measure2_counts)):
        for reader in [f"blind-p004-m{measure_ordinal}-a", f"blind-p004-m{measure_ordinal}-b"]:
            report = blind["reader_reports"][reader]
            if report["noteheads_per_column_left_to_right"] != expected_counts:
                raise AssertionError("blind per-column count changed")
            if report["beam_count_per_group_initial"] != [3] * 8:
                raise AssertionError("blind initial beam count changed")
            if report["beam_count_per_group_closeup_recheck"] != [3] * 8:
                raise AssertionError("blind close-up beam count changed")
            if len(report["downward_stem_voice_inventory"]) != 1:
                raise AssertionError("blind lower voice count changed")
            lower = report["downward_stem_voice_inventory"][0]
            if lower["aligned_onset_column_ordinal"] != 1 or lower["is_tuplet_group_applied"] is not False:
                raise AssertionError("blind lower voice alignment/tuplet status changed")
            if measure_ordinal == 1:
                if (
                    lower["kind"] != "shares_printed_notehead_with_upward_beamed_chord"
                    or lower["notehead_filled"] is not True
                    or lower["visible_notation"] != "quarter"
                ):
                    raise AssertionError("measure-1 lower shared quarter evidence changed")
            else:
                if (
                    lower["kind"] != "separate_low_notehead"
                    or lower["notehead_filled"] is not False
                    or lower["visible_notation"] != "half"
                ):
                    raise AssertionError("measure-2 lower hollow half evidence changed")

    notes: list[dict[str, Any]] = []
    measures: list[dict[str, Any]] = []
    m1_upper = add_voice1_events(notes, 1, measure1_counts)
    m1_lower = add_lower_event(notes, 1, "quarter", "1", shared=True)
    measures.append(
        {
            "measure_ordinal": 1,
            "printed_measure_number_visible": True,
            "printed_measure_number": "52",
            "printed_meter_visible": False,
            "note_indices_in_reading_order": [*m1_upper, m1_lower],
            "notehead_counts_by_voice": {"1": 49, "2": 1},
            "visible_duration_total_quarters_by_voice": {"1": "2", "2": "1"},
            "beamed_group_count": 8,
            "beam_count_per_group": [3] * 8,
            "columns_total_under_beamed_voice": 24,
            "beamed_noteheads_per_column": measure1_counts,
            "printed_tuplet_digit_per_group": ["3"] * 8,
            "shared_low_notehead_count": 1,
            "lower_voice_kind": "shared_printed_low_notehead_with_plain_downward_stem_quarter",
            "lower_downward_stem_plain_quarter_visible": True,
            "separate_low_hollow_half_visible": False,
            "has_visible_rest_symbols": False,
            "lower_visible_total_not_padded_to_upper_total": True,
        }
    )
    m2_upper = add_voice1_events(notes, 2, measure2_counts)
    m2_lower = add_lower_event(notes, 2, "half", "2", shared=False)
    measures.append(
        {
            "measure_ordinal": 2,
            "printed_measure_number_visible": False,
            "printed_measure_number": None,
            "printed_meter_visible": False,
            "note_indices_in_reading_order": [*m2_upper, m2_lower],
            "notehead_counts_by_voice": {"1": 48, "2": 1},
            "visible_duration_total_quarters_by_voice": {"1": "2", "2": "2"},
            "beamed_group_count": 8,
            "beam_count_per_group": [3] * 8,
            "columns_total_under_beamed_voice": 24,
            "beamed_noteheads_per_column": measure2_counts,
            "printed_tuplet_digit_per_group": ["3"] * 8,
            "shared_low_notehead_count": 0,
            "lower_voice_kind": "separate_low_hollow_notehead_with_plain_downward_stem_half",
            "lower_downward_stem_plain_quarter_visible": False,
            "separate_low_hollow_half_visible": True,
            "has_visible_rest_symbols": False,
            "lower_visible_total_not_padded_to_upper_total": True,
        }
    )

    if len(notes) != 99 or [note["index"] for note in notes] != list(range(99)):
        raise AssertionError("truth must contain 99 indexed visible note events")
    if sum(1 for note in notes if note["voice"] == "1") != 97:
        raise AssertionError("voice-1 total changed")
    if sum(1 for note in notes if note["voice"] == "2") != 2:
        raise AssertionError("voice-2 total changed")

    truth = {
        "schema": TRUTH_SCHEMA,
        "scope": SCOPE,
        "system_id": "p004-s02",
        "page_number": 4,
        "order_on_page": 2,
        "adjudication_kind": "independent_ai_visual_reads_with_source_pixel_adjudication_not_human_signature",
        "human_signature_claimed": False,
        "blind_to_recognizer_output": True,
        "source_image": SOURCE_IMAGE,
        "source_image_sha256": SOURCE_SHA256,
        "source_image_size": [2380, 285],
        "blind_annotation_file": BLIND_FILE,
        "blind_annotation_sha256": BLIND_SHA256,
        "printed_triplet_digit_contact_sheet_sha256": CONTACT_SHA256,
        "printed_triplet_digit_evidence": "Original-page 600 dpi band contains a complete printed 3 above each of the 16 groups; the normalized line crop clips some and omits measure-2 group 6. All four blind reader visibility reports (including disagreement) remain in the frozen annotation.",
        "readers": list(blind["readers"]),
        "beam_count_reader_reports_preserved_in_blind": True,
        "beam_count_adjudication_used_source_pixels_not_recognizer_output": True,
        "printed_digit_adjudication_used_original_page_pixels_not_recognizer_output": True,
        "adjudicated_beam_count_per_group_all_16_groups": 3,
        "printed_tuplet_digit_per_group_all_16_groups": "3",
        "printed_measure_number_visible_at_line_start": "52",
        "printed_meter_visible_in_crop": False,
        "printed_meter_adjudicated": False,
        "pitch_truth_adjudicated": False,
        "rhythm_voice_truth_adjudicated": True,
        "adjudicated_fields": [
            "measure_ordinal",
            "column_ordinal",
            "column_notehead_rank_in_voice_top_to_bottom",
            "type",
            "duration",
            "dots",
            "onset",
            "voice",
            "grace",
            "tuplet",
            "visible_notehead_count_per_voice_column",
            "visible_duration_total_per_voice",
            "beamed_upward_stem_notehead_membership",
            "measure_1_shared_low_notehead_with_voice2_plain_downward_stem_quarter",
            "measure_2_separate_low_hollow_notehead_with_voice2_plain_downward_stem_half",
        ],
        "not_adjudicated_fields": [
            "pitch",
            "printed_meter",
            "time_signature",
            "key",
            "clef",
            "tie",
            "slur",
            "notehead_shapes_beyond_filled_or_hollow",
            "bbox",
            "confidence",
            "barline_end",
            "lower_voice_unprinted_rest_completeness",
            "other_systems_and_pages",
        ],
        "truth_note_events_total": 99,
        "truth_note_events_by_voice": {"1": 97, "2": 2},
        "beamed_upward_stem_events_total": 97,
        "plain_downward_stem_lower_voice_events_total": 2,
        "upper_visible_duration_total_quarters_per_measure": "2",
        "lower_visible_duration_total_quarters_per_measure": {"1": "1", "2": "2"},
        "triplet_32nd_actual_duration_quarters": "1/12",
        "triplet_ratio": dict(TRIPLET),
        "shared_low_notehead_count_total": 1,
        "separate_low_hollow_half_count_total": 1,
        "measure_1_lower_quarter_shares_low_notehead_with_voice1_first_column_rank3_top_to_bottom": True,
        "measure_2_lower_half_is_a_separate_hollow_low_notehead": True,
        "no_rests_or_space_padding_was_invented_for_lower_voice": True,
        "measures": measures,
        "notes": notes,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(truth, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {args.output} sha256={sha256(args.output)} notes={len(notes)}")


if __name__ == "__main__":
    main()
