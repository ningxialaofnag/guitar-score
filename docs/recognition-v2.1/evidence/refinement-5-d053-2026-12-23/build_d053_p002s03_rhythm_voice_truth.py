#!/usr/bin/env python3
"""Freeze p002-s03 rhythm/voice truth from blind image reads plus source-pixel beam adjudication.

Only visible rhythm and voice-layer facts are adjudicated. Pitch, printed
meter, tie/slur and all other semantic fields stay explicitly unadjudicated.
The first column's low filled notehead is physically joined to the upward
beamed stem (the third notehead of the first beamed column) and also has its
own plain downward stem. Thus each measure has 49 beamed upper-voice notehead
events and one additional lower-voice quarter event sharing that low printed
notehead. No rest is invented for the lower voice.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


BLIND_SHA256 = "c79fd747161282a82b076073642c6bd7746d37553a5491ef40f5555091ba789e"
SOURCE_SHA256 = "2b84b92c469bf5481da87e3492addf152f34776d2915760881f5f99425a6e67f"
BLIND_SCHEMA = "recognition-rhythm-voice-blind-annotation/1.1"
TRUTH_SCHEMA = "recognition-rhythm-voice-truth/1.1"
SCOPE = "blind_image_adjudicated_rhythm_voice_p002_s03_only_not_pitch_not_meter_not_full_score"
SOURCE_IMAGE = "artifacts/after-slice45/raw-evidence/p002-s03.normalized.png"
BLIND_FILE = "artifacts/after-slice49/blind-rhythm-p002-s03.json"
TYPE_DURATION = {
    "quarter": Fraction(1),
    "32nd": Fraction(1, 12),
}
TUPLET_TRIPLET_32ND = {"actual": 3, "normal": 2}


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


def main() -> None:
    args = parse_args()
    if sha256(args.blind_annotation) != BLIND_SHA256:
        raise AssertionError("blind annotation identity changed after freeze")
    if sha256(args.source_image) != SOURCE_SHA256:
        raise AssertionError("source normalized image identity changed")
    blind = json.loads(args.blind_annotation.read_text(encoding="utf-8"))
    if blind["schema"] != BLIND_SCHEMA or blind["scope"] != (
        "blind_image_read_of_p002_s03_two_measures_rhythm_and_voice_layers"
    ):
        raise AssertionError("not the frozen blind rhythm/voice annotation")
    if blind["source_image_sha256"] != SOURCE_SHA256:
        raise AssertionError("blind annotation does not bind the source image")
    if blind["source_image_size"] != [2380, 292]:
        raise AssertionError("source image geometry changed")
    if blind["blind_to_recognizer_output"] is not True:
        raise AssertionError("blind read must not have seen recognizer output")
    if blind["human_signature_claimed"] is not False:
        raise AssertionError("AI visual read is not a human signature")
    if blind["printed_meter_visible_in_crop"] is not False:
        raise AssertionError("this crop has no printed meter to adjudicate")
    if blind["printed_measure_number_visible_at_line_start"] != "36":
        raise AssertionError("visible printed measure number mismatch")
    if blind["measure_count"] != 2 or len(blind["measures"]) != 2:
        raise AssertionError("expected the two line-relative measures")
    if len(blind["readers"]) != 4:
        raise AssertionError("expected four fresh image-only reader reports (two per measure)")
    adjudication = blind["beam_count_adjudication"]
    if adjudication["result_per_group_ordinal"] != {
        "measure_1": [3] * 8,
        "measure_2": [3] * 8,
    } or adjudication["used_recognizer_output"] is not False:
        raise AssertionError("source-pixel beam adjudication changed")

    notes: list[dict[str, Any]] = []
    measures: list[dict[str, Any]] = []
    for expected_ordinal, measure in enumerate(blind["measures"], start=1):
        if measure["ordinal"] != expected_ordinal:
            raise AssertionError("measure ordinal sequence is not 1..2")
        if measure["printed_meter_visible"] is not False:
            raise AssertionError("printed meter must remain unadjudicated")
        if measure["group_count"] != 8 or measure["columns_per_group"] != 3 or measure["columns_total"] != 24:
            raise AssertionError("visible group/column structure changed")
        if measure["tuplet_digit_visible_on_every_group"] is not True or measure["tuplet_digit"] != 3:
            raise AssertionError("printed triplet digit evidence changed")
        counts = measure["beamed_upward_stem_notehead_counts_by_column"]
        if len(counts) != 24 or counts[0] != 3 or any(c != 2 for c in counts[1:]):
            raise AssertionError("upward-beam column notehead counts changed")
        if measure["beamed_upward_stem_noteheads_total"] != sum(counts) or sum(counts) != 49:
            raise AssertionError("beamed upper-voice total mismatch")
        if measure["all_beamed_upward_stem_noteheads_filled"] is not True:
            raise AssertionError("expected all filled beamed noteheads in this crop")
        if measure["dots_visible"] or measure["grace_notes_visible"] or measure["rest_symbol_visible"]:
            raise AssertionError("unexpected visible modifier requires separate adjudication")
        raw_counts = measure["beam_count_reader_reports"]
        if len(raw_counts) != 2 or any(
            len(report["initial"]) != 8 or len(report["closeup_recheck"]) != 8
            for report in raw_counts.values()
        ):
            raise AssertionError("preserve each reader's 8 raw beam-band counts")
        lower = measure["lower_voice"]
        expected_lower = {
            "visible_note_count": 1,
            "aligned_onset_column_ordinal": 1,
            "aligned_onset_upper_group_ordinal": 1,
            "notehead_filled": True,
            "same_printed_notehead_as_upper_voice_first_column_rank_3": True,
            "upward_stem_connected_to_low_notehead": True,
            "first_column_upward_beam_notehead_count_including_shared_low": 3,
            "own_downward_stem_visible": True,
            "flag_visible": False,
            "beam_on_downward_stem": False,
            "tuplet_bracket_applies_to_downward_stem": False,
            "visible_notation": "quarter",
            "distinct_downward_stemmed_lower_voice_event": True,
        }
        if any(lower.get(key) != value for key, value in expected_lower.items()):
            raise AssertionError("lower-voice visible-stem evidence mismatch")

        measure_indices: list[int] = []
        # Flatten voice 1 columns left to right, noteheads in each column top to bottom.
        for column_ordinal in range(1, 25):
            onset = Fraction(column_ordinal - 1, 12)
            for rank in range(1, counts[column_ordinal - 1] + 1):
                note = {
                    "index": len(notes),
                    "measure_ordinal": expected_ordinal,
                    "column_ordinal": column_ordinal,
                    "column_notehead_rank_in_voice": rank,
                    "voice": "1",
                    "type": "32nd",
                    "duration": fraction_text(TYPE_DURATION["32nd"]),
                    "dots": 0,
                    "onset": fraction_text(onset),
                    "grace": False,
                    "tuplet": dict(TUPLET_TRIPLET_32ND),
                    "beamed_upward_stem": True,
                }
                if column_ordinal == 1 and rank == 3:
                    note["shares_printed_notehead_with_lower_voice_event"] = True
                notes.append(note)
                measure_indices.append(note["index"])
        # Lower voice: one separately stemmed plain quarter, sharing the low printed notehead.
        lower_note = {
            "index": len(notes),
            "measure_ordinal": expected_ordinal,
            "column_ordinal": 1,
            "column_notehead_rank_in_voice": 1,
            "voice": "2",
            "type": "quarter",
            "duration": fraction_text(TYPE_DURATION["quarter"]),
            "dots": 0,
            "onset": "0",
            "grace": False,
            "tuplet": None,
            "own_downward_plain_stem": True,
            "shares_printed_notehead_with_voice1_column_ordinal": 1,
            "shares_printed_notehead_with_voice1_column_notehead_rank": 3,
        }
        notes.append(lower_note)
        measure_indices.append(lower_note["index"])
        counts_by_voice = {
            voice: sum(1 for index in measure_indices if notes[index]["voice"] == voice)
            for voice in ("1", "2")
        }
        if counts_by_voice != {"1": 49, "2": 1}:
            raise AssertionError("flattened note counts do not match blind columns")
        measures.append({
            "measure_ordinal": expected_ordinal,
            "printed_measure_number_visible": measure["printed_measure_number_visible"],
            "printed_meter_visible": False,
            "note_indices_in_reading_order": measure_indices,
            "notehead_counts_by_voice": counts_by_voice,
            "visible_duration_total_quarters_by_voice": {"1": "2", "2": "1"},
            "beamed_group_count": 8,
            "beam_count_per_group": [3] * 8,
            "columns_total_under_beamed_voice": 24,
            "shared_low_notehead_count": 1,
            "shared_low_notehead_also_voice1_column_1_rank_3": True,
            "lower_downward_stem_plain_quarter_visible": True,
            "has_visible_rest_symbols": False,
            "lower_visible_total_not_padded_to_upper_total": True,
        })

    if len(notes) != 100:
        raise AssertionError("expected 100 adjudicated sounded-note events: 98 upper + 2 lower")
    if [note["index"] for note in notes] != list(range(100)):
        raise AssertionError("truth index sequence is not 0..99")
    if {v: sum(1 for n in notes if n["voice"] == v) for v in ("1", "2")} != {"1": 98, "2": 2}:
        raise AssertionError("unexpected per-voice event totals")
    if any(n["type"] != "quarter" or n["duration"] != "1" or n["onset"] != "0" for n in notes if n["voice"] == "2"):
        raise AssertionError("every adjudicated lower event must be the visible plain quarter at onset zero")
    if any(n["type"] != "32nd" or n["duration"] != "1/12" or n["tuplet"] != TUPLET_TRIPLET_32ND for n in notes if n["voice"] == "1"):
        raise AssertionError("every adjudicated beamed event must be a 32nd triplet member")

    document = {
        "schema": TRUTH_SCHEMA,
        "scope": SCOPE,
        "system_id": "p002-s03",
        "page_number": 2,
        "order_on_page": 3,
        "adjudication_kind": blind["adjudication_kind"],
        "human_signature_claimed": False,
        "blind_to_recognizer_output": True,
        "source_image": SOURCE_IMAGE,
        "source_image_sha256": SOURCE_SHA256,
        "source_image_size": [2380, 292],
        "blind_annotation_file": BLIND_FILE,
        "blind_annotation_sha256": BLIND_SHA256,
        "readers": blind["readers"],
        "beam_count_reader_reports_preserved_in_blind": True,
        "beam_count_adjudication_used_source_pixels_not_recognizer_output": True,
        "adjudicated_beam_count_per_group_all_16_groups": 3,
        "printed_measure_number_visible_at_line_start": "36",
        "printed_meter_visible_in_crop": False,
        "printed_meter_adjudicated": False,
        "pitch_truth_adjudicated": False,
        "rhythm_voice_truth_adjudicated": True,
        "adjudicated_fields": [
            "measure_ordinal",
            "column_ordinal",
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
            "shared_printed_low_notehead_between_voice1_rank3_and_voice2_quarter",
        ],
        "not_adjudicated_fields": [
            "pitch",
            "printed_meter",
            "time_signature",
            "key",
            "clef",
            "tie",
            "slur",
            "notehead_shapes",
            "bbox",
            "confidence",
            "barline_end",
            "lower_voice_unprinted_rest_completeness",
            "other_systems_and_pages",
        ],
        "truth_note_events_total": 100,
        "truth_note_events_by_voice": {"1": 98, "2": 2},
        "beamed_upward_stem_events_total": 98,
        "plain_downward_stem_lower_voice_events_total": 2,
        "upper_visible_duration_total_quarters_per_measure": "2",
        "lower_visible_duration_total_quarters_per_measure": "1",
        "triplet_32nd_actual_duration_quarters": "1/12",
        "triplet_ratio": {"actual": 3, "normal": 2},
        "shared_low_notehead_per_measure": 1,
        "lower_voice_visible_quarter_shares_low_notehead_with_voice1_first_column_rank3": True,
        "no_rests_or_space_padding_was_invented_for_lower_voice": True,
        "measures": measures,
        "notes": notes,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {args.output} ({args.output.stat().st_size} bytes, sha256={sha256(args.output)})")


if __name__ == "__main__":
    main()
