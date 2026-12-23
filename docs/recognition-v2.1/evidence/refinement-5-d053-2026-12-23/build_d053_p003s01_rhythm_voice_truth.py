#!/usr/bin/env python3
"""Freeze p003-s01 rhythm/voice truth from a blind, image-only annotation.

Only visible rhythm and voice-layer facts are adjudicated.  Pitch, printed
meter, tie/slur and all other semantic fields remain explicitly unadjudicated.
The lower voice is *not* padded with guessed rests: the image shows one shared
quarter notehead per bar, so its visible duration total is 1 quarter unit while
the upper voice's visible column total is 2 quarter units.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


BLIND_SHA256 = "9e8daf9ce87f5a274044ab7987a07152ca62c9b89772088add1dd4639e42ea2d"
SOURCE_SHA256 = "4df665f03abd598986b1e7c3e999df5df2bd1d46029e67638a756e93e9080985"
BLIND_SCHEMA = "recognition-rhythm-voice-blind-annotation/1.0"
TRUTH_SCHEMA = "recognition-rhythm-voice-truth/1.0"
SCOPE = "blind_image_adjudicated_rhythm_voice_p003_s01_only_not_pitch_not_meter_not_full_score"
SOURCE_IMAGE = "artifacts/after-slice42/raw-evidence/p003-s01.normalized.png"
BLIND_FILE = "artifacts/after-slice43/blind-rhythm-p003-s01.json"
TYPE_DURATION = {
    "quarter": Fraction(1),
    "eighth": Fraction(1, 2),
    "16th": Fraction(1, 4),
    "32nd": Fraction(1, 8),
}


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
        "blind_image_read_of_p003_s01_four_measures_rhythm_and_voices_only"
    ):
        raise AssertionError("not the frozen blind rhythm/voice annotation")
    if blind["source_image_sha256"] != SOURCE_SHA256:
        raise AssertionError("blind annotation does not bind the source image")
    if blind["source_image_size"] != [2380, 340]:
        raise AssertionError("source image geometry changed")
    if blind["blind_to_recognizer_output"] is not True:
        raise AssertionError("blind read must not have seen recognizer output")
    if blind["human_signature_claimed"] is not False:
        raise AssertionError("AI visual read is not a human signature")
    if blind["printed_meter_visible_in_crop"] is not False:
        raise AssertionError("this crop has no printed meter to adjudicate")
    if blind["printed_measure_number_visible_at_line_start"] != "10":
        raise AssertionError("visible printed measure number mismatch")
    modifiers = blind["notation_modifiers_visible"]
    if modifiers != {
        "dots": False,
        "grace": False,
        "tuplet_numbers": False,
        "rest_symbols": False,
    }:
        raise AssertionError("modifier presence changed and needs separate adjudication")
    if not isinstance(blind["readers"], list) or len(blind["readers"]) != 2:
        raise AssertionError("expected two fresh image-only readers")

    notes: list[dict[str, Any]] = []
    measures: list[dict[str, Any]] = []
    expected_measure_noteheads = {1: 13, 2: 12, 3: 13, 4: 13}
    if len(blind["measures"]) != 4:
        raise AssertionError("expected the four line-relative measures")
    for expected_ordinal, measure in enumerate(blind["measures"], start=1):
        if measure["ordinal"] != expected_ordinal:
            raise AssertionError("measure ordinal sequence is not 1..4")
        measure_indices: list[int] = []
        for voice, key, total_key in [
            ("1", "upper_columns", "upper_visible_total_quarters"),
            ("2", "lower_columns", "lower_visible_total_quarters"),
        ]:
            columns = measure[key]
            if not columns:
                raise AssertionError(f"missing voice {voice} columns")
            previous_onset = Fraction(0)
            visible_total = Fraction(0)
            for expected_column, column in enumerate(columns, start=1):
                if column["column"] != expected_column:
                    raise AssertionError("column ordinals must be contiguous from left to right")
                if column["onset_quarters"] != fraction_text(previous_onset):
                    raise AssertionError(
                        f"voice {voice} m{expected_ordinal} c{expected_column}: onset is not the cumulative visible duration"
                    )
                duration = Fraction(column["duration_quarters"])
                if duration != TYPE_DURATION[column["type"]]:
                    raise AssertionError("type and duration disagree")
                if not isinstance(column["noteheads"], int) or isinstance(column["noteheads"], bool) or column["noteheads"] < 1:
                    raise AssertionError("noteheads must be a positive integer count")
                for rank in range(1, column["noteheads"] + 1):
                    note = {
                        "index": len(notes),
                        "measure_ordinal": expected_ordinal,
                        "column_ordinal": expected_column,
                        "column_notehead_rank_in_voice": rank,
                        "voice": voice,
                        "type": column["type"],
                        "duration": fraction_text(duration),
                        "dots": 0,
                        "onset": fraction_text(previous_onset),
                        "grace": False,
                        "tuplet": None,
                    }
                    notes.append(note)
                    measure_indices.append(note["index"])
                previous_onset += duration
                visible_total += duration
            if fraction_text(visible_total) != measure[total_key]:
                raise AssertionError(f"voice {voice} m{expected_ordinal}: visible total mismatch")
        expected_counts = {"1": sum(c["noteheads"] for c in measure["upper_columns"]), "2": sum(c["noteheads"] for c in measure["lower_columns"])}
        actual_counts = {
            voice: sum(1 for index in measure_indices if notes[index]["voice"] == voice)
            for voice in ("1", "2")
        }
        if actual_counts != expected_counts:
            raise AssertionError("flattened note counts do not match columns")
        if actual_counts != {"1": expected_measure_noteheads[expected_ordinal] - 1, "2": 1}:
            raise AssertionError("unexpected notehead counts for this blind read")
        measures.append({
            "measure_ordinal": expected_ordinal,
            "note_indices_in_reading_order": measure_indices,
            "notehead_counts_by_voice": actual_counts,
            "visible_duration_total_quarters_by_voice": {
                "1": measure["upper_visible_total_quarters"],
                "2": measure["lower_visible_total_quarters"],
            },
            "shared_notehead_visible_in_lower_column": 1,
            "shared_notehead_also_upper_column": 1,
            "has_visible_rest_symbols": False,
        })

    if len(notes) != 51:
        raise AssertionError("expected 51 adjudicated sounded-note events: 47 upper + 4 lower shared quarters")
    if [note["index"] for note in notes] != list(range(51)):
        raise AssertionError("truth index sequence is not 0..50")
    if {v: sum(1 for n in notes if n["voice"] == v) for v in ("1", "2")} != {"1": 47, "2": 4}:
        raise AssertionError("unexpected per-voice event totals")
    if any(n["type"] != "quarter" or n["duration"] != "1" or n["onset"] != "0" for n in notes if n["voice"] == "2"):
        raise AssertionError("every adjudicated lower event must remain the visible shared quarter at onset zero")

    document = {
        "schema": TRUTH_SCHEMA,
        "scope": SCOPE,
        "system_id": "p003-s01",
        "page_number": 1,
        "order_on_page": 1,
        "adjudication_kind": blind["adjudication_kind"],
        "human_signature_claimed": False,
        "blind_to_recognizer_output": True,
        "source_image": SOURCE_IMAGE,
        "source_image_sha256": SOURCE_SHA256,
        "source_image_size": [2380, 340],
        "blind_annotation_file": BLIND_FILE,
        "blind_annotation_sha256": BLIND_SHA256,
        "readers": blind["readers"],
        "printed_measure_number_visible_at_line_start": "10",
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
        "truth_note_events_total": 51,
        "truth_note_events_by_voice": {"1": 47, "2": 4},
        "upper_visible_duration_total_quarters": "2",
        "lower_visible_duration_total_quarters": "1",
        "lower_voice_visible_quarter_shares_notehead_with_upper_16th": True,
        "no_rests_or_space_padding_was_invented_for_lower_voice": True,
        "measures": measures,
        "notes": notes,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {args.output} ({args.output.stat().st_size} bytes, sha256={sha256(args.output)})")


if __name__ == "__main__":
    main()
