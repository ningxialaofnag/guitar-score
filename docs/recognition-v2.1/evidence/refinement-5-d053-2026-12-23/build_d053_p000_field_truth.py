#!/usr/bin/env python3
"""Build the fixed, human-derived D-053 field-scoring truth for r5 page 1.

The r218 transcription has independently blind-read and pixel/TAB-adjudicated
pitch, order and printed measure for every pitched note.  It does not contain
adjudicated rhythm, voice, rest or curve fields.  This builder only joins that
source with the already frozen page-1 system boundaries; it never reads a
recognition result.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path


EXPECTED_TSV_SHA256 = "f106c86ed48bf1bc1ded39d8e27a9b48aad2cdef4cb69d9d0b3181868eb7049c"
EXPECTED_FINAL_NOTES_SHA256 = "8c137bb118313982e0f5cd3cc4bb8c93768edc145ccbf24bd9b77d572e32b069"
EXPECTED_PITCH_TRUTH_SHA256 = "4c9ab54adb1d78dc6170ff5bdc54d8945e4373faeaed59a75f4eb51bfa08fc49"

SCHEMA = "recognition-field-truth/1.0"
SCOPE = "human_adjudicated_pitched_note_sequence_pitch_order_and_printed_measure_only"
ADJUDICATED_FIELDS = [
    "system_order",
    "pitched_note_order",
    "pitch_step_alter_octave",
    "printed_measure_assignment",
]
NOT_ADJUDICATED_FIELDS = [
    "duration",
    "type",
    "dots",
    "onset",
    "voice",
    "grace",
    "tuplet",
    "tie",
    "slur",
    "rest",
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


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--transcription-tsv", type=Path, required=True)
    parser.add_argument("--final-notes", type=Path, required=True)
    parser.add_argument("--pitch-truth", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    assert sha256(args.transcription_tsv) == EXPECTED_TSV_SHA256
    assert sha256(args.final_notes) == EXPECTED_FINAL_NOTES_SHA256
    assert sha256(args.pitch_truth) == EXPECTED_PITCH_TRUTH_SHA256

    pitch_truth = json.loads(args.pitch_truth.read_text(encoding="utf-8"))
    assert pitch_truth["schema"] == "recognition-pitch-truth/1.0"
    assert pitch_truth["reference_sha256"] == EXPECTED_TSV_SHA256
    final_notes = json.loads(args.final_notes.read_text(encoding="utf-8"))

    page1_rows = []
    for line in args.transcription_tsv.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        cols = line.split("\t")
        if not cols[0].isdigit():
            continue
        if len(cols) < 4:
            raise AssertionError(f"short transcription row: {line!r}")
        if cols[1] == "1":
            page1_rows.append(cols)

    expected_pitches = [note for system in pitch_truth["systems"] for note in system["notes"]]
    assert len(page1_rows) == len(expected_pitches) == 173
    assert final_notes["1"] == expected_pitches
    assert [row[3] for row in page1_rows] == expected_pitches

    systems = []
    cursor = 0
    for order, system in enumerate(pitch_truth["systems"], start=1):
        count = len(system["notes"])
        segment = page1_rows[cursor:cursor + count]
        cursor += count
        assert len(segment) == count
        assert [row[3] for row in segment] == system["notes"]

        printed_measures = []
        for row in segment:
            measure = row[2]
            if not printed_measures or printed_measures[-1] != measure:
                if measure in printed_measures:
                    raise AssertionError(
                        f"non-contiguous printed measure {measure} in {system['system_id']}",
                    )
                printed_measures.append(measure)

        notes = []
        for index, row in enumerate(segment):
            notes.append({
                "index": index,
                "pitch": row[3],
                "printed_measure": row[2],
            })
        systems.append({
            "system_id": system["system_id"],
            "page_number": system["page_number"],
            "order_in_page": system["order_in_page"],
            "printed_measures": printed_measures,
            "notes": notes,
        })

    assert cursor == len(page1_rows)
    assert [system["system_id"] for system in systems] == [
        "p000-s01", "p000-s02", "p000-s03", "p000-s04",
    ]
    document = {
        "schema": SCHEMA,
        "scope": SCOPE,
        "page_number": 1,
        "reference_transcription_sha256": EXPECTED_TSV_SHA256,
        "final_notes_sha256": EXPECTED_FINAL_NOTES_SHA256,
        "pitch_truth_file_sha256": EXPECTED_PITCH_TRUTH_SHA256,
        "adjudicated_fields": ADJUDICATED_FIELDS,
        "not_adjudicated_fields": NOT_ADJUDICATED_FIELDS,
        "systems": systems,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(document, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"wrote {args.output} ({args.output.stat().st_size} bytes, sha256={sha256(args.output)})")


if __name__ == "__main__":
    main()
