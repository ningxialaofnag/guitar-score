#!/usr/bin/env python3
"""Build fixed rhythm/voice truth for p000-s04 from a blind image read.

The blind reader saw only the printed system image and froze its annotation
before seeing any recognition output.  This crop prints no time signature in
any of its three measures.  The effective 2/4 is therefore only inherited from
the separately fixed p000-s03 final effective meter, not read from this crop,
and every measure explicitly says so.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


BASE_TRUTH_SHA256 = "e370187316a30fb23455017b4ee357b10a04f41f56181abc97e84926a329830d"
PREVIOUS_S01_SHA256 = "a15576e5f494c058b9caae9d8c6fc41ce50461adfa8c2f7f79fbac9dc2842f30"
PREVIOUS_S02_SHA256 = "8a10e18a0b3ce4df25b86cffd8a2713efea794c808771065e99a234da7a6cfd1"
PREVIOUS_S03_SHA256 = "69f5a65cfdccebf9a7a2f0c11f087e62168691e684347fd0ba04ecad7667c000"
BLIND_ANNOTATION_SHA256 = "6094a40058a14c75e2f8e6754fd97230be9796e557920ba4a51139860e96d064"
SOURCE_IMAGE_SHA256 = "46e2521aa38b62ff75098e12a5292f51025fdb5d34f5f363a29e2cbe06ade9ce"
SYSTEM_ID = "p000-s04"
SCHEMA = "recognition-field-truth/1.4"
SCOPE = (
    "blind_image_adjudicated_pitched_note_rhythm_voice_p000_s04_only_"
    "no_visible_meter_in_crop_effective_meter_inherited_from_p000_s03"
)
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
    "effective_measure_meter_continuation_with_explicit_inherited_page_context_and_no_visible_signature_in_crop",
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
    parser.add_argument("--previous-s01-rhythm-truth", type=Path, required=True)
    parser.add_argument("--previous-s02-rhythm-truth", type=Path, required=True)
    parser.add_argument("--previous-s03-rhythm-truth", type=Path, required=True)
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
    assert all(isinstance(tuplet[k], int) and not isinstance(tuplet[k], bool) for k in ("num", "den"))
    assert tuplet["num"] > 0 and tuplet["den"] > 0
    return {"actual": tuplet["num"], "normal": tuplet["den"]}


def meter_dict(signature: dict[str, Any]) -> dict[str, int]:
    assert set(signature) == {"beats", "beat_type"}
    beats, beat_type = signature["beats"], signature["beat_type"]
    assert isinstance(beats, int) and not isinstance(beats, bool) and beats > 0
    assert isinstance(beat_type, int) and not isinstance(beat_type, bool) and beat_type > 0
    return {"beats": beats, "beat_type": beat_type}


def main() -> None:
    args = parse_args()
    assert sha256(args.base_truth) == BASE_TRUTH_SHA256
    assert sha256(args.previous_s01_rhythm_truth) == PREVIOUS_S01_SHA256
    assert sha256(args.previous_s02_rhythm_truth) == PREVIOUS_S02_SHA256
    assert sha256(args.previous_s03_rhythm_truth) == PREVIOUS_S03_SHA256
    assert sha256(args.blind_annotation) == BLIND_ANNOTATION_SHA256
    assert sha256(args.source_image) == SOURCE_IMAGE_SHA256

    base = json.loads(args.base_truth.read_text(encoding="utf-8"))
    previous_s01 = json.loads(args.previous_s01_rhythm_truth.read_text(encoding="utf-8"))
    previous_s02 = json.loads(args.previous_s02_rhythm_truth.read_text(encoding="utf-8"))
    previous_s03 = json.loads(args.previous_s03_rhythm_truth.read_text(encoding="utf-8"))
    blind = json.loads(args.blind_annotation.read_text(encoding="utf-8"))
    assert base["schema"] == "recognition-field-truth/1.0"
    assert previous_s01["schema"] == "recognition-field-truth/1.1"
    assert previous_s02["schema"] == "recognition-field-truth/1.2"
    assert previous_s03["schema"] == "recognition-field-truth/1.3"
    assert previous_s01["printed_meter"] == {"beats": 2, "beat_type": 4}
    assert previous_s02["page_meter_context"] == {"beats": 2, "beat_type": 4}
    assert previous_s03["system_final_meter"] == {"beats": 2, "beat_type": 4}
    assert previous_s03["rhythm_not_adjudicated_system_ids"] == ["p000-s04"]

    assert blind["source_image_sha256"] == SOURCE_IMAGE_SHA256
    assert blind["measure_count"] == len(blind["measures"]) == 3
    assert blind["note_count"] == 61
    assert blind["printed_measure_numbers_visible"] == [10]
    assert blind["meter"]["visible_in_crop"] is False
    assert blind["meter"]["numerator"] is None and blind["meter"]["denominator"] is None
    assert "未见任何拍号" in blind["meter"]["note"]
    assert [m["ordinal"] for m in blind["measures"]] == [1, 2, 3]
    assert [m["printed_time_signature"] for m in blind["measures"]] == [None, None, None]
    assert all(m["rests"] == [] for m in blind["measures"])
    assert [len(m["uncertainty"]) for m in blind["measures"]] == [1, 1, 2]
    assert all("拍号" in m["uncertainty"][0] for m in blind["measures"])
    assert "弧线" in blind["measures"][2]["uncertainty"][1]
    assert "延音线" in blind["measures"][2]["uncertainty"][1]

    base_system = next(item for item in base["systems"] if item["system_id"] == SYSTEM_ID)
    base_notes = base_system["notes"]
    assert len(base_notes) == 61
    assert [note["index"] for note in base_notes] == list(range(61))
    assert base_system["printed_measures"] == ["10", "11", "12"]

    blind_notes = []
    measure_rows = []
    visible_printed_meters = []
    last_meter = meter_dict(previous_s03["system_final_meter"])
    for ordinal, measure in enumerate(blind["measures"], start=1):
        assert measure["ordinal"] == ordinal
        assert measure["rests"] == []
        assert measure["notes"]
        printed_ts = measure["printed_time_signature"]
        if printed_ts is not None:
            assert set(printed_ts) == {"numerator", "denominator"}
            effective_meter = {
                "beats": printed_ts["numerator"],
                "beat_type": printed_ts["denominator"],
            }
            effective_meter = meter_dict(effective_meter)
            meter_source = "visible_printed_time_signature_in_this_crop"
            visible_printed_meters.append({"ordinal": ordinal, **effective_meter})
        else:
            effective_meter = dict(last_meter)
            if ordinal == 1:
                meter_source = (
                    "effective_meter_inherited_from_previously_fixed_page_context_"
                    "no_visible_signature_in_this_crop"
                )
            else:
                meter_source = (
                    "effective_meter_continued_without_visible_signature_in_this_crop"
                )
        last_meter = dict(effective_meter)
        expected_total = Fraction(effective_meter["beats"] * 4, effective_meter["beat_type"])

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
        assert Fraction(measure["total_duration"]) == computed_total == expected_total
        base_slice = base_notes[first_index:len(blind_notes)]
        assert len(base_slice) == len(measure["notes"])
        assert len({note["printed_measure"] for note in base_slice}) == 1
        assert base_slice[0]["printed_measure"] == base_system["printed_measures"][ordinal - 1]
        measure_rows.append({
            "ordinal": ordinal,
            "printed_measure": base_slice[0]["printed_measure"],
            "printed_time_signature": printed_ts,
            "effective_meter": effective_meter,
            "effective_meter_source": meter_source,
            "note_global_indices": [note["global_index"] for note in measure["notes"]],
            "visible_rest_events": [],
            "total_duration": fraction_text(computed_total),
            "uncertainty": list(measure["uncertainty"]),
        })

    assert len(blind_notes) == len(base_notes) == 61
    assert visible_printed_meters == []
    assert sorted({note["printed_measure"] for note in base_notes}) == base_system["printed_measures"]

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
        "previously_adjudicated_rhythm_system_ids": ["p000-s01", "p000-s02", "p000-s03"],
        "rhythm_not_adjudicated_system_ids": [],
        "adjudication_kind": "separate_blind_visual_read_from_printed_image_only",
        "human_signature_claimed": False,
        "source_image": str(args.source_image),
        "source_image_sha256": SOURCE_IMAGE_SHA256,
        "blind_annotation_file": str(args.blind_annotation),
        "blind_annotation_sha256": BLIND_ANNOTATION_SHA256,
        "base_truth_file_sha256": BASE_TRUTH_SHA256,
        "previous_s01_rhythm_truth_file_sha256": PREVIOUS_S01_SHA256,
        "previous_s02_rhythm_truth_file_sha256": PREVIOUS_S02_SHA256,
        "previous_s03_rhythm_truth_file_sha256": PREVIOUS_S03_SHA256,
        "reference_transcription_sha256": base["reference_transcription_sha256"],
        "final_notes_sha256": base["final_notes_sha256"],
        "pitch_truth_file_sha256": base["pitch_truth_file_sha256"],
        "meter_visible_in_crop": False,
        "visible_printed_meters": visible_printed_meters,
        "blind_meter_observation": blind["meter"]["note"],
        "blind_voice_observation": blind["voice_note"],
        "system_initial_meter": dict(measure_rows[0]["effective_meter"]),
        "system_final_meter": dict(measure_rows[-1]["effective_meter"]),
        "system_initial_meter_source": (
            "the s04 crop visibly prints no time signature in any measure; the effective "
            "2/4 is inherited from the independently fixed p000-s03 final effective meter, "
            "and m2/m3 continue that effective meter without a visible printed change; "
            "no signature is claimed as visible in this crop"
        ),
        "blind_open_curve_not_adjudicated": (
            "m3 voice-2 half note has a curve leaving the right crop boundary; the blind "
            "reader flags its continuation as unknown. This truth adjudicates the visible "
            "half note duration only and makes no tie or slur claim."
        ),
        "printed_measure_numbers_visible": blind["printed_measure_numbers_visible"],
        "adjudicated_fields": ADJUDICATED_FIELDS,
        "not_adjudicated_fields": NOT_ADJUDICATED_FIELDS,
        "systems": [{
            "system_id": SYSTEM_ID,
            "page_number": 1,
            "order_in_page": 4,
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
