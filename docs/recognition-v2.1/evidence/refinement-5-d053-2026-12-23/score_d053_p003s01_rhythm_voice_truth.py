#!/usr/bin/env python3
"""Score only p003-s01 rhythm/voice against the frozen blind image truth.

Events are joined to the blind visible columns by their normalized bbox x and
grouped by voice.  Candidate ids, predicted onsets, predicted types and voice
labels never fill expected values.  A shared printed notehead contributes one
upper-voice event and one lower-voice event; an output that emits only the
upper event must leave the lower truth event missing in the denominator.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


TRUTH_SCHEMA = "recognition-rhythm-voice-truth/1.0"
TRUTH_SCOPE = "blind_image_adjudicated_rhythm_voice_p003_s01_only_not_pitch_not_meter_not_full_score"
REPORT_SCHEMA = "recognition-rhythm-voice-score/1.0"
REPORT_SCOPE = "blind_image_adjudicated_rhythm_voice_for_p003_s01_only_not_full_score_not_G-A"
RESULT_SCHEMA = "recognition.line_result/1.1"
SYSTEM_ID = "p003-s01"
NOTE_FIELDS = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]
CLUSTER_X_TOLERANCE = 0.004


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def parse_fraction(value: Any) -> Fraction | None:
    if not isinstance(value, str) or not value:
        return None
    try:
        return Fraction(value)
    except (ValueError, ZeroDivisionError):
        return None


def rate(numerator: int, denominator: int) -> float | None:
    if denominator == 0:
        return None
    return round(numerator / denominator, 6)


def voice_token(value: Any) -> str:
    if isinstance(value, str) and value:
        return value
    if isinstance(value, int) and not isinstance(value, bool):
        return str(value)
    return "<nonconcrete>"


def field_matches(expected: dict[str, Any], actual: dict[str, Any], field: str) -> bool:
    truth_value = expected.get(field)
    actual_value = actual.get(field)
    if field in ("duration", "onset"):
        truth_fraction = parse_fraction(truth_value)
        actual_fraction = parse_fraction(actual_value)
        return truth_fraction is not None and truth_fraction == actual_fraction
    if field == "dots":
        return (
            isinstance(truth_value, int) and not isinstance(truth_value, bool)
            and isinstance(actual_value, int) and not isinstance(actual_value, bool)
            and truth_value == actual_value
        )
    if field == "grace":
        return isinstance(truth_value, bool) and isinstance(actual_value, bool) and truth_value == actual_value
    return truth_value == actual_value


def bbox_center(event: dict[str, Any]) -> tuple[float, float] | None:
    bbox = event.get("bbox")
    if not isinstance(bbox, list) or len(bbox) != 4:
        return None
    if any(isinstance(v, bool) or not isinstance(v, (int, float)) for v in bbox):
        return None
    x0, y0, x1, y1 = (float(v) for v in bbox)
    if x1 < x0 or y1 < y0:
        return None
    return ((x0 + x1) / 2.0, (y0 + y1) / 2.0)


def actual_columns(events: list[dict[str, Any]]) -> list[list[dict[str, Any]]]:
    """Cluster candidate notes by visible normalized x only, then top-to-bottom."""
    positioned: list[dict[str, Any]] = []
    unpositioned: list[dict[str, Any]] = []
    for event in events:
        center = bbox_center(event)
        if center is None:
            unpositioned.append(event)
            continue
        positioned.append({"event": event, "x": center[0], "y": center[1], "id": str(event.get("id", ""))})
    positioned.sort(key=lambda item: (item["x"], item["y"], item["id"]))
    clusters: list[dict[str, Any]] = []
    for item in positioned:
        if not clusters or item["x"] - clusters[-1]["x_ref"] > CLUSTER_X_TOLERANCE:
            clusters.append({"x_ref": item["x"], "items": []})
        clusters[-1]["items"].append(item)
    result = []
    for cluster in clusters:
        rows = sorted(cluster["items"], key=lambda item: (item["y"], item["id"]))
        result.append([row["event"] for row in rows])
    if unpositioned:
        result.append(unpositioned)
    return result


def score_document(truth: dict[str, Any], truth_bytes: bytes, candidate_path: Path) -> dict[str, Any]:
    if truth.get("schema") != TRUTH_SCHEMA or truth.get("scope") != TRUTH_SCOPE:
        raise ValueError("not the fixed p003-s01 rhythm/voice truth document")
    if truth.get("system_id") != SYSTEM_ID or truth.get("page_number") != 1:
        raise ValueError("truth system/page identity mismatch")
    if truth.get("pitch_truth_adjudicated") is not False or truth.get("printed_meter_adjudicated") is not False:
        raise ValueError("this scorer may not claim pitch or printed-meter truth")
    if truth.get("human_signature_claimed") is not False:
        raise ValueError("truth is a fresh visual read, not a human signature")
    notes = truth.get("notes", [])
    if len(notes) != 51 or [n.get("index") for n in notes] != list(range(51)):
        raise ValueError("truth must contain exactly 51 indexed visible note events")
    if truth.get("truth_note_events_by_voice") != {"1": 47, "2": 4}:
        raise ValueError("truth per-voice note-event counts changed")

    candidate_bytes = candidate_path.read_bytes()
    document = json.loads(candidate_bytes)
    if document.get("schema_version") != RESULT_SCHEMA:
        raise ValueError("unexpected candidate schema")
    if document.get("system_id") != SYSTEM_ID or candidate_path.stem != SYSTEM_ID:
        raise ValueError("candidate system identity mismatch")
    if not isinstance(document.get("measures"), list) or len(document["measures"]) != 4:
        raise ValueError("candidate must contain the four measured bars")

    truth_notes_by_index = {int(n["index"]): n for n in notes}
    counts = {
        "truth_note_events_total": 0,
        "actual_note_events_total": 0,
        "actual_rest_events_total": 0,
        "matched_expected_events": 0,
        "missing_expected_events": 0,
        "extra_actual_events": 0,
        "all_adjudicated_fields_exact": 0,
    }
    counts.update({f"{field}_exact": 0 for field in NOTE_FIELDS})
    truth_by_voice = {"1": 0, "2": 0}
    matched_by_voice = {"1": 0, "2": 0}
    missing_by_voice = {"1": 0, "2": 0}
    non_exact_notes: list[dict[str, Any]] = []
    missing_expected_notes: list[dict[str, Any]] = []
    extra_actual_notes: list[dict[str, Any]] = []
    per_measure: list[dict[str, Any]] = []

    for measure_rank, measure in enumerate(document["measures"]):
        ordinal = measure_rank + 1
        measure_number = measure.get("number")
        if measure_number is not None and measure_number != ordinal:
            raise ValueError(f"candidate measure ordinal mismatch at {ordinal}: {measure_number}")
        all_events = measure.get("events")
        if not isinstance(all_events, list):
            raise ValueError("candidate measure events must be an array")
        actual_note_events = []
        for event in all_events:
            if event.get("kind") == "note":
                actual_note_events.append(event)
            elif event.get("kind") == "rest":
                counts["actual_rest_events_total"] += 1
        columns = actual_columns(actual_note_events)
        expected = [truth_notes_by_index[i] for i in range(51) if truth_notes_by_index[i]["measure_ordinal"] == ordinal]
        expected_by_column: dict[int, dict[str, list[dict[str, Any]]]] = {}
        for note in expected:
            counts["truth_note_events_total"] += 1
            truth_by_voice[note["voice"]] += 1
            expected_by_column.setdefault(int(note["column_ordinal"]), {}).setdefault(note["voice"], []).append(note)
        counts["actual_note_events_total"] += len(actual_note_events)
        expected_columns = sorted(expected_by_column)
        measure_missing = 0
        measure_extra = 0
        measure_matched = 0

        for column_rank in range(max(len(expected_columns), len(columns))):
            printed_column = column_rank + 1
            actual_group = columns[column_rank] if column_rank < len(columns) else []
            expected_voices = expected_by_column.get(printed_column, {}) if column_rank < len(expected_columns) else {}
            # Count actual notes whose voice does not exist in the blind column as extra,
            # but still let declared voices be paired independently.
            used_actual: set[int] = set()
            for voice in ("1", "2"):
                expected_for_voice = expected_voices.get(voice, [])
                actual_for_voice = [
                    (index, event) for index, event in enumerate(actual_group)
                    if voice_token(event.get("voice")) == voice
                ]
                for _, event in actual_for_voice:
                    if voice == "2" and not expected_for_voice:
                        pass
                paired = min(len(expected_for_voice), len(actual_for_voice))
                for pair_index in range(paired):
                    expected_note = expected_for_voice[pair_index]
                    actual_index, actual_event = actual_for_voice[pair_index]
                    used_actual.add(actual_index)
                    counts["matched_expected_events"] += 1
                    matched_by_voice[voice] += 1
                    measure_matched += 1
                    failed = [field for field in NOTE_FIELDS if not field_matches(expected_note, actual_event, field)]
                    for field in NOTE_FIELDS:
                        if field not in failed:
                            counts[f"{field}_exact"] += 1
                    if not failed:
                        counts["all_adjudicated_fields_exact"] += 1
                    else:
                        non_exact_notes.append({
                            "status": "matched_with_wrong_fields",
                            "truth_index": expected_note["index"],
                            "measure_ordinal": ordinal,
                            "column_ordinal": printed_column,
                            "truth_voice": voice,
                            "candidate_id": actual_event.get("id"),
                            "failed_fields": failed,
                            "expected": {field: expected_note.get(field) for field in NOTE_FIELDS},
                            "actual": {field: actual_event.get(field) for field in NOTE_FIELDS},
                        })
                for expected_note in expected_for_voice[paired:]:
                    counts["missing_expected_events"] += 1
                    missing_by_voice[voice] += 1
                    measure_missing += 1
                    missing_expected_notes.append({
                        "status": "missing",
                        "truth_index": expected_note["index"],
                        "measure_ordinal": ordinal,
                        "column_ordinal": printed_column,
                        "truth_voice": voice,
                        "candidate_id": None,
                        "failed_fields": ["missing_event", *NOTE_FIELDS],
                        "expected": {field: expected_note.get(field) for field in NOTE_FIELDS},
                    })
                    non_exact_notes.append(missing_expected_notes[-1])
            for actual_index, actual_event in enumerate(actual_group):
                if actual_index in used_actual:
                    continue
                counts["extra_actual_events"] += 1
                measure_extra += 1
                extra_actual_notes.append({
                    "status": "extra",
                    "candidate_id": actual_event.get("id"),
                    "measure_ordinal": ordinal,
                    "column_rank_from_left": printed_column,
                    "voice": voice_token(actual_event.get("voice")),
                    "type": actual_event.get("type"),
                    "duration": actual_event.get("duration"),
                    "onset": actual_event.get("onset"),
                })
        per_measure.append({
            "measure_ordinal": ordinal,
            "truth_events_total": len(expected),
            "actual_events_total": len(actual_note_events),
            "matched_expected_events": measure_matched,
            "missing_expected_events": measure_missing,
            "extra_actual_events": measure_extra,
            "actual_note_columns_by_x": len(columns),
            "truth_note_columns_by_onset": len(expected_columns),
        })

    denominator = counts["truth_note_events_total"]
    if denominator != 51:
        raise AssertionError("truth denominator changed")
    if counts["matched_expected_events"] + counts["missing_expected_events"] != denominator:
        raise AssertionError("matched + missing must cover every truth event")
    if counts["actual_note_events_total"] != counts["matched_expected_events"] + counts["extra_actual_events"]:
        raise AssertionError("matched + extra must cover every actual note event")
    if truth_by_voice != {"1": 47, "2": 4}:
        raise AssertionError("truth per-voice denominator mismatch")
    if sum(missing_by_voice.values()) != counts["missing_expected_events"]:
        raise AssertionError("per-voice missing count mismatch")
    for field in NOTE_FIELDS:
        if counts[f"{field}_exact"] > denominator:
            raise AssertionError("field exact count exceeds truth denominator")

    summary = {
        **counts,
        "truth_note_events_by_voice": truth_by_voice,
        "matched_expected_events_by_voice": matched_by_voice,
        "missing_expected_events_by_voice": missing_by_voice,
        "all_adjudicated_fields_exact_rate_of_truth": rate(counts["all_adjudicated_fields_exact"], denominator),
        **{f"{field}_rate_of_truth": rate(counts[f"{field}_exact"], denominator) for field in NOTE_FIELDS},
        "matched_expected_all_fields_exact_rate": rate(counts["all_adjudicated_fields_exact"], counts["matched_expected_events"]),
        "candidate_uncertainties_total": len(document.get("uncertainties", [])),
        "uncertainties_excluded_from_denominator": False,
        "printed_meter_adjudicated": False,
        "pitch_truth_adjudicated": False,
        "full_field_accuracy_claim": False,
        "acceptance_claimed": False,
    }
    return {
        "schema": REPORT_SCHEMA,
        "scope": REPORT_SCOPE,
        "truth_file_sha256": sha256_bytes(truth_bytes),
        "source_image_sha256": truth["source_image_sha256"],
        "blind_annotation_sha256": truth["blind_annotation_sha256"],
        "result_file": candidate_path.name,
        "result_sha256": sha256_bytes(candidate_bytes),
        "system": {
            "system_id": SYSTEM_ID,
            "result_sha256": sha256_bytes(candidate_bytes),
            **summary,
            "non_exact_notes": non_exact_notes,
            "missing_expected_notes": missing_expected_notes,
            "extra_actual_notes": extra_actual_notes,
            "per_measure": per_measure,
        },
        "summary": summary,
        "unadjudicated_fields": truth["not_adjudicated_fields"],
        "truth_metric_scope_note": (
            "Only visible rhythm/voice note-event coverage for p003-s01 is scored. "
            "The four shared-notehead lower quarter events are in the 51-event denominator. "
            "This is neither pitch truth nor a full-field, whole-page, whole-book, G-A or G-B score."
        ),
        "full_field_accuracy_claim": False,
        "GA_G_B_claimed": False,
        "acceptance_claimed": False,
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--truth", type=Path, required=True)
    parser.add_argument("--candidate", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    truth_bytes = args.truth.read_bytes()
    truth = json.loads(truth_bytes)
    report = score_document(truth, truth_bytes, args.candidate)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report["summary"], ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
