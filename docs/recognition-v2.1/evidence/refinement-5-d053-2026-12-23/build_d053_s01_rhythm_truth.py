#!/usr/bin/env python3
"""Build fixed rhythm/voice truth for p000-s01 from a blind image read.

The blind annotation was produced with access only to the printed system
image.  Output/result files were read only later by the scorer.  This builder
also refuses to call the blind read a human signature; independence here means
blind to the recogniser output and to the older field truth.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


BASE_TRUTH_SHA256 = "e370187316a30fb23455017b4ee357b10a04f41f56181abc97e84926a329830d"
BLIND_ANNOTATION_SHA256 = "2be1525ec62056c1ff82c447cfd45fba3fa7ef09a4c84f46d9a39630f5ae716e"
SOURCE_IMAGE_SHA256 = "2eb7d34bfbe55fc160f3cfa0abb470b1e5a6bd1d246dd24460b69909fff804ba"
SYSTEM_ID = "p000-s01"
SCHEMA = "recognition-field-truth/1.1"
SCOPE = "blind_image_adjudicated_pitched_note_rhythm_voice_p000_s01_only"
RHYTHM_FIELDS = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]
ADJUDICATED_FIELDS = [
    "system_order",
    "pitched_note_order",
    "pitch_step_alter_octave",
    "printed_measure_assignment",
    "type",
    "duration",
    "dots",
    "onset",
    "voice",
    "grace",
    "tuplet",
    "printed_meter",
    "printed_rest_absence",
]
NOT_ADJUDICATED_FIELDS = [
    "tie",
    "slur",
    "notehead",
    "finger_left",
    "finger_right",
    "tech",
    "bbox",
    "confidence",
    "clef",
    "key",
    "time",
    "barline_end",
]
BASE_DURATION_QUARTERS = {
    "whole": Fraction(4),
    "half": Fraction(2),
    "quarter": Fraction(1),
    "eighth": Fraction(1, 2),
    "16th": Fraction(1, 4),
    "32nd": Fraction(1, 8),
    "64th": Fraction(1, 16),
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-truth", type=Path, required=True)
    parser.add_argument("--blind-annotation", type=Path, required=True)
    parser.add_argument("--source-image", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def fraction_text(value: Fraction) -> str:
    return str(value.numerator) if value.denominator == 1 else f"{value.numerator}/{value.denominator}"


def main() -> None:
    args = parse_args()
    assert sha256(args.base_truth) == BASE_TRUTH_SHA256
    assert sha256(args.blind_annotation) == BLIND_ANNOTATION_SHA256
    assert sha256(args.source_image) == SOURCE_IMAGE_SHA256

    base = json.loads(args.base_truth.read_text(encoding="utf-8"))
    blind = json.loads(args.blind_annotation.read_text(encoding="utf-8"))
    assert base["schema"] == "recognition-field-truth/1.0"
    assert blind["source_image_sha256"] == SOURCE_IMAGE_SHA256
    assert blind["measure_count"] == 3
    assert blind["meter"] == {"numerator": 2, "denominator": 4}

    base_system = next(item for item in base["systems"] if item["system_id"] == SYSTEM_ID)
    base_notes = base_system["notes"]
    assert len(base_notes) == 30
    assert [note["index"] for note in base_notes] == list(range(30))

    blind_notes = []
    measure_rows = []
    for ordinal, measure in enumerate(blind["measures"], start=1):
        assert measure["ordinal"] == ordinal
        assert measure["uncertainty"] == []
        assert measure["total_duration"] == "2"
        assert len(measure["notes"]) == 10

        expected_onset = Fraction(0)
        for note in measure["notes"]:
            assert note["global_index"] == len(blind_notes)
            assert note["type"] in BASE_DURATION_QUARTERS
            assert isinstance(note["dots"], int) and note["dots"] == 0
            assert note["grace"] is False
            assert note["tuplet"] is None
            assert note["voice"] == "1"
            duration = Fraction(note["duration"])
            assert duration == BASE_DURATION_QUARTERS[note["type"]]
            onset = Fraction(note["onset"])
            assert onset == expected_onset
            expected_onset += duration
            blind_notes.append(note)

        assert expected_onset == Fraction(2)
        measure_rows.append({
            "ordinal": ordinal,
            "printed_measure": base_notes[(ordinal - 1) * 10]["printed_measure"],
            "note_global_indices": [note["global_index"] for note in measure["notes"]],
            "printed_rest_events": [],
            "total_duration": fraction_text(expected_onset),
            "uncertainty": [],
        })

    assert len(blind_notes) == len(base_notes) == 30
    assert sorted({
        note["printed_measure"] for note in base_notes
    }) == ["1", "2", "3"]
    notes = []
    for base_note, blind_note in zip(base_notes, blind_notes, strict=True):
        assert base_note["index"] == blind_note["global_index"]
        merged: dict[str, Any] = {
            "index": base_note["index"],
            "pitch": base_note["pitch"],
            "printed_measure": base_note["printed_measure"],
        }
        for field in RHYTHM_FIELDS:
            merged[field] = blind_note[field]
        notes.append(merged)

    document = {
        "schema": SCHEMA,
        "scope": SCOPE,
        "page_number": 1,
        "adjudicated_systems": [SYSTEM_ID],
        "rhythm_not_adjudicated_system_ids": [
            "p000-s02",
            "p000-s03",
            "p000-s04",
        ],
        "adjudication_kind": "separate_blind_visual_read_from_printed_image_only",
        "human_signature_claimed": False,
        "source_image": str(args.source_image),
        "source_image_sha256": SOURCE_IMAGE_SHA256,
        "blind_annotation_file": str(args.blind_annotation),
        "blind_annotation_sha256": BLIND_ANNOTATION_SHA256,
        "base_truth_file_sha256": BASE_TRUTH_SHA256,
        "reference_transcription_sha256": base["reference_transcription_sha256"],
        "final_notes_sha256": base["final_notes_sha256"],
        "pitch_truth_file_sha256": base["pitch_truth_file_sha256"],
        "printed_meter": {"beats": 2, "beat_type": 4},
        "adjudicated_fields": ADJUDICATED_FIELDS,
        "not_adjudicated_fields": NOT_ADJUDICATED_FIELDS,
        "systems": [{
            "system_id": SYSTEM_ID,
            "page_number": 1,
            "order_in_page": 1,
            "printed_measures": base_system["printed_measures"],
            "meter": {"beats": 2, "beat_type": 4},
            "measures": measure_rows,
            "notes": notes,
        }],
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(document, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        f"wrote {args.output} ({args.output.stat().st_size} bytes, "
        f"sha256={sha256(args.output)})"
    )


if __name__ == "__main__":
    main()
