#!/usr/bin/env python3
"""Build fixed rhythm/voice truth for p000-s02 from a blind image read.

The blind reader saw only the printed system image.  This crop does not show a
time signature, so the page's 2/4 meter is taken only from the separately
fixed p000-s01 printed-image truth and is explicitly labelled as inherited
page context, not as a meter visible in this crop.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


BASE_TRUTH_SHA256 = "e370187316a30fb23455017b4ee357b10a04f41f56181abc97e84926a329830d"
PREVIOUS_RHYTHM_TRUTH_SHA256 = "a15576e5f494c058b9caae9d8c6fc41ce50461adfa8c2f7f79fbac9dc2842f30"
BLIND_ANNOTATION_SHA256 = "10c9cf38e3b16c8f6c5407097e17cbe073b31b8a4d250409b0f7ecdc3b5c1fb5"
SOURCE_IMAGE_SHA256 = "e826d7654de43139366f7049a773cc1dd571f5d105a113ca79f7e5463589f205"
SYSTEM_ID = "p000-s02"
SCHEMA = "recognition-field-truth/1.2"
SCOPE = "blind_image_adjudicated_pitched_note_rhythm_voice_p000_s02_only_page_inherited_meter_context"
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
    "visible_rest_absence",
    "page_meter_context_inherited_from_previously_fixed_s01",
]
NOT_ADJUDICATED_FIELDS = [
    "time_signature_visible_in_this_crop",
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
    parser.add_argument("--previous-rhythm-truth", type=Path, required=True)
    parser.add_argument("--blind-annotation", type=Path, required=True)
    parser.add_argument("--source-image", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def fraction_text(value: Fraction) -> str:
    return str(value.numerator) if value.denominator == 1 else f"{value.numerator}/{value.denominator}"


def nominal_duration(note: dict[str, Any]) -> Fraction:
    base = BASE_DURATION_QUARTERS[note["type"]]
    dotted = base * (2 - Fraction(1, 2**note["dots"]))
    tuplet = note["tuplet"]
    if tuplet is None:
        return dotted
    return dotted * Fraction(tuplet["den"], tuplet["num"])


def truth_tuplet(tuplet: dict[str, Any] | None) -> dict[str, int] | None:
    if tuplet is None:
        return None
    assert set(tuplet) == {"num", "den"}
    assert isinstance(tuplet["num"], int) and isinstance(tuplet["den"], int)
    assert tuplet["num"] > 0 and tuplet["den"] > 0
    return {"actual": tuplet["num"], "normal": tuplet["den"]}


def main() -> None:
    args = parse_args()
    assert sha256(args.base_truth) == BASE_TRUTH_SHA256
    assert sha256(args.previous_rhythm_truth) == PREVIOUS_RHYTHM_TRUTH_SHA256
    assert sha256(args.blind_annotation) == BLIND_ANNOTATION_SHA256
    assert sha256(args.source_image) == SOURCE_IMAGE_SHA256

    base = json.loads(args.base_truth.read_text(encoding="utf-8"))
    previous = json.loads(args.previous_rhythm_truth.read_text(encoding="utf-8"))
    blind = json.loads(args.blind_annotation.read_text(encoding="utf-8"))
    assert base["schema"] == "recognition-field-truth/1.0"
    assert previous["schema"] == "recognition-field-truth/1.1"
    assert previous["adjudicated_systems"] == ["p000-s01"]
    page_meter = previous["printed_meter"]
    assert page_meter == {"beats": 2, "beat_type": 4}

    assert blind["source_image_sha256"] == SOURCE_IMAGE_SHA256
    assert blind["meter"] == {
        "numerator": None,
        "denominator": None,
        "visible_in_crop": False,
    }
    assert blind["measure_count"] == len(blind["measures"]) == 3
    assert [m["ordinal"] for m in blind["measures"]] == [1, 2, 3]

    base_system = next(item for item in base["systems"] if item["system_id"] == SYSTEM_ID)
    base_notes = base_system["notes"]
    assert len(base_notes) == 34
    assert [note["index"] for note in base_notes] == list(range(34))

    blind_notes = []
    measure_rows = []
    for ordinal, measure in enumerate(blind["measures"], start=1):
        assert measure["ordinal"] == ordinal
        assert measure["uncertainty"] == []
        assert measure["rests"] == []
        assert isinstance(measure["total_duration"], str)
        assert measure["notes"]
        first_index = len(blind_notes)

        clocks: dict[str, Fraction] = {}
        for note in measure["notes"]:
            assert set(note) == {"global_index", *RHYTHM_FIELDS}
            assert note["global_index"] == len(blind_notes)
            assert note["type"] in BASE_DURATION_QUARTERS
            assert isinstance(note["dots"], int) and not isinstance(note["dots"], bool)
            assert 0 <= note["dots"] <= 3
            assert note["grace"] is False
            assert isinstance(note["voice"], str) and note["voice"]
            assert note["tuplet"] is None or set(note["tuplet"]) == {"num", "den"}
            duration = Fraction(note["duration"])
            assert duration == nominal_duration(note)
            voice = note["voice"]
            assert Fraction(note["onset"]) == clocks.get(voice, Fraction(0))
            clocks[voice] = clocks.get(voice, Fraction(0)) + duration
            blind_notes.append(note)

        computed_total = max(clocks.values())
        assert Fraction(measure["total_duration"]) == computed_total
        base_slice = base_notes[first_index:len(blind_notes)]
        assert len(base_slice) == len(measure["notes"])
        assert len({note["printed_measure"] for note in base_slice}) == 1
        assert base_slice[0]["printed_measure"] == base_system["printed_measures"][ordinal - 1]
        measure_rows.append({
            "ordinal": ordinal,
            "printed_measure": base_slice[0]["printed_measure"],
            "note_global_indices": [note["global_index"] for note in measure["notes"]],
            "visible_rest_events": [],
            "total_duration": fraction_text(computed_total),
            "uncertainty": [],
        })

    assert len(blind_notes) == len(base_notes) == 34
    assert sorted({
        note["printed_measure"] for note in base_notes
    }) == base_system["printed_measures"] == ["4", "5", "6"]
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
        merged["tuplet"] = truth_tuplet(blind_note["tuplet"])
        notes.append(merged)

    document = {
        "schema": SCHEMA,
        "scope": SCOPE,
        "page_number": 1,
        "adjudicated_systems": [SYSTEM_ID],
        "previously_adjudicated_rhythm_system_ids": ["p000-s01"],
        "rhythm_not_adjudicated_system_ids": ["p000-s03", "p000-s04"],
        "adjudication_kind": "separate_blind_visual_read_from_printed_image_only",
        "human_signature_claimed": False,
        "source_image": str(args.source_image),
        "source_image_sha256": SOURCE_IMAGE_SHA256,
        "blind_annotation_file": str(args.blind_annotation),
        "blind_annotation_sha256": BLIND_ANNOTATION_SHA256,
        "base_truth_file_sha256": BASE_TRUTH_SHA256,
        "previous_s01_rhythm_truth_file_sha256": PREVIOUS_RHYTHM_TRUTH_SHA256,
        "reference_transcription_sha256": base["reference_transcription_sha256"],
        "final_notes_sha256": base["final_notes_sha256"],
        "pitch_truth_file_sha256": base["pitch_truth_file_sha256"],
        "meter_visible_in_crop": False,
        "page_meter_context": page_meter,
        "page_meter_context_source": "independently blind-read printed 2/4 time signature in p000-s01; not visible in the p000-s02 crop",
        "adjudicated_fields": ADJUDICATED_FIELDS,
        "not_adjudicated_fields": NOT_ADJUDICATED_FIELDS,
        "systems": [{
            "system_id": SYSTEM_ID,
            "page_number": 1,
            "order_in_page": 2,
            "printed_measures": base_system["printed_measures"],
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
