#!/usr/bin/env python3
"""Score only the blind-image-adjudicated rhythm/voice fields for p000-s04.

The scorer is deliberately offline and partial.  It never excludes an
uncertain candidate, never fills an unadjudicated field and never calls this
single-system rhythm score a full score, G-A pass or acceptance.

The crop prints no time signature in any measure.  The effective 2/4 is only
inherited from the separately fixed p000-s03 final effective meter and is not
claimed as visible in this crop.  A blind-flagged open curve on the m3 half
note is not adjudicated as tie or slur here.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any


TRUTH_SCHEMA = "recognition-field-truth/1.4"
TRUTH_SCOPE = (
    "blind_image_adjudicated_pitched_note_rhythm_voice_p000_s04_only_"
    "no_visible_meter_in_crop_effective_meter_inherited_from_p000_s03"
)
REPORT_SCHEMA = "recognition-field-score/1.3"
REPORT_SCOPE = (
    "blind_image_adjudicated_rhythm_voice_and_inherited_effective_meter_fields_for_"
    "p000_s04_only_not_full_score_not_G-A"
)
RESULT_SCHEMA = "recognition.line_result/1.1"
SYSTEM_ID = "p000-s04"
NOTE_FIELDS = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def rate(numerator: int, denominator: int) -> float | None:
    if denominator == 0:
        return None
    return round(numerator / denominator, 6)


def parse_fraction(value: Any) -> Fraction | None:
    if not isinstance(value, str) or not value:
        return None
    try:
        return Fraction(value)
    except (ValueError, ZeroDivisionError):
        return None


def pitch_token(event: dict[str, Any]) -> str | None:
    step = event.get("step")
    alter = event.get("alter")
    octave = event.get("octave")
    if not isinstance(step, str) or not step:
        return None
    if not isinstance(alter, int) or isinstance(alter, bool):
        return None
    if not isinstance(octave, int) or isinstance(octave, bool):
        return None
    accidental = "#" * alter if alter > 0 else "b" * (-alter)
    return f"{step}{accidental}{octave}"


def meter_equal(actual: Any, expected: dict[str, int]) -> bool:
    return (
        isinstance(actual, dict)
        and actual.get("beats") == expected["beats"]
        and actual.get("beat_type") == expected["beat_type"]
    )


def align_by_pitch(
    expected: list[dict[str, Any]],
    actual: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    """Levenshtein alignment using only the pitch sequence."""
    n, m = len(expected), len(actual)
    cost = [[0] * (m + 1) for _ in range(n + 1)]
    choice = [[""] * (m + 1) for _ in range(n + 1)]
    for i in range(1, n + 1):
        cost[i][0] = i
        choice[i][0] = "missing"
    for j in range(1, m + 1):
        cost[0][j] = j
        choice[0][j] = "extra"
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            same = expected[i - 1]["pitch"] == actual[j - 1]["pitch"]
            options = [
                (cost[i - 1][j - 1] + (0 if same else 1), 0, "diag"),
                (cost[i - 1][j] + 1, 1, "missing"),
                (cost[i][j - 1] + 1, 2, "extra"),
            ]
            best_cost, _preference, best_choice = min(options)
            cost[i][j] = best_cost
            choice[i][j] = best_choice
    operations = []
    i, j = n, m
    while i > 0 or j > 0:
        operation = choice[i][j]
        operations.append(operation)
        if operation == "diag":
            i -= 1
            j -= 1
        elif operation == "missing":
            i -= 1
        elif operation == "extra":
            j -= 1
        else:
            raise AssertionError(f"no alignment operation at {i},{j}")
    operations.reverse()
    pairs = []
    i = j = 0
    for operation in operations:
        if operation == "diag":
            pairs.append({"status": "diag", "expected": expected[i], "actual": actual[j]})
            i += 1
            j += 1
        elif operation == "missing":
            pairs.append({"status": "missing", "expected": expected[i], "actual": None})
            i += 1
        else:
            pairs.append({"status": "extra", "expected": None, "actual": actual[j]})
            j += 1
    assert i == n and j == m
    return pairs


def candidate_events(document: dict[str, Any]) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    notes: list[dict[str, Any]] = []
    rests: list[dict[str, Any]] = []
    for measure_rank, measure in enumerate(document.get("measures", [])):
        for event in measure.get("events", []):
            row = {
                "event_id": event.get("id"),
                "pitch": pitch_token(event),
                "measure_rank": measure_rank,
                "raw": event,
            }
            if event.get("kind") == "note":
                notes.append(row)
            elif event.get("kind") == "rest":
                rests.append(row)
    return notes, rests


def field_matches(expected: dict[str, Any], got: dict[str, Any], field: str) -> bool:
    actual = got["raw"].get(field)
    truth = expected.get(field)
    if field in ("duration", "onset"):
        expected_fraction = parse_fraction(truth)
        return expected_fraction is not None and expected_fraction == parse_fraction(actual)
    if field == "dots":
        return (
            isinstance(truth, int) and not isinstance(truth, bool)
            and isinstance(actual, int) and not isinstance(actual, bool)
            and truth == actual
        )
    if field == "grace":
        return isinstance(truth, bool) and isinstance(actual, bool) and truth == actual
    if field == "tuplet":
        if truth is None or actual is None:
            return truth is None and actual is None
        into = lambda v: isinstance(v, dict) and set(v) == {"actual", "normal"}
        return into(truth) and into(actual) and truth == actual
    return truth == actual


def score_document(
    truth: dict[str, Any],
    truth_bytes: bytes,
    candidate_path: Path,
) -> dict[str, Any]:
    if truth.get("schema") != TRUTH_SCHEMA or truth.get("scope") != TRUTH_SCOPE:
        raise ValueError("not the fixed blind-image rhythm truth document")
    if truth.get("adjudicated_systems") != [SYSTEM_ID]:
        raise ValueError("rhythm truth must cover exactly p000-s04")
    if truth.get("previously_adjudicated_rhythm_system_ids") != ["p000-s01", "p000-s02", "p000-s03"]:
        raise ValueError("p000-s01, p000-s02 and p000-s03 must remain previously fixed rhythm systems")
    if truth.get("rhythm_not_adjudicated_system_ids") != []:
        raise ValueError("rhythm truth must keep no p000 rhythm system unadjudicated")
    if truth.get("meter_visible_in_crop") is not False:
        raise ValueError("p000-s04 crop visibly prints no time signature")
    if truth.get("visible_printed_meters") != []:
        raise ValueError("p000-s04 truth must not claim any visible printed meter")
    if len(truth.get("systems", [])) != 1 or truth["systems"][0].get("system_id") != SYSTEM_ID:
        raise ValueError("rhythm truth system identity mismatch")

    document = json.loads(candidate_path.read_text(encoding="utf-8"))
    if document.get("schema_version") != RESULT_SCHEMA:
        raise ValueError("unexpected candidate schema")
    if document.get("system_id") != SYSTEM_ID or candidate_path.stem != SYSTEM_ID:
        raise ValueError("candidate system identity mismatch")
    if not isinstance(document.get("measures"), list):
        raise ValueError("candidate measures is not an array")

    system = truth["systems"][0]
    expected_notes = system["notes"]
    measure_rank_by_printed = {
        printed: rank for rank, printed in enumerate(system["printed_measures"])
    }
    expected = [
        {**note, "measure_rank": measure_rank_by_printed[note["printed_measure"]]}
        for note in expected_notes
    ]
    actual, rest_rows = candidate_events(document)
    pairs = align_by_pitch(expected, actual)

    counts = {
        "pitch_exact": 0,
        "pitch_wrong": 0,
        "pitch_missing": 0,
        "pitch_extra": 0,
        "measure_exact": 0,
        "measure_wrong": 0,
        "all_adjudicated_note_fields_exact": 0,
    }
    counts.update({f"{field}_exact": 0 for field in NOTE_FIELDS})
    aligned_rows = []
    non_exact_notes = []

    for pair in pairs:
        if pair["status"] == "extra":
            counts["pitch_extra"] += 1
            continue
        if pair["status"] == "missing":
            counts["pitch_missing"] += 1
            exp = pair["expected"]
            aligned_rows.append({
                "status": "missing",
                "truth_index": exp["index"],
                "truth_pitch": exp["pitch"],
                "truth_printed_measure": exp["printed_measure"],
                "candidate_id": None,
                "pitch_exact": False,
                "measure_exact": False,
                **{f"{field}_exact": False for field in NOTE_FIELDS},
                "all_adjudicated_note_fields_exact": False,
            })
            non_exact_notes.append({
                "truth_index": exp["index"],
                "candidate_id": None,
                "failed_fields": ["missing_note", *NOTE_FIELDS],
            })
            continue

        exp = pair["expected"]
        got = pair["actual"]
        pitch_ok = exp["pitch"] == got["pitch"] and got["pitch"] is not None
        measure_ok = exp["measure_rank"] == got["measure_rank"]
        counts["pitch_exact" if pitch_ok else "pitch_wrong"] += 1
        counts["measure_exact" if measure_ok else "measure_wrong"] += 1
        aligned = pitch_ok and measure_ok
        row: dict[str, Any] = {
            "status": "matched" if pitch_ok else "wrong_pitch",
            "truth_index": exp["index"],
            "truth_pitch": exp["pitch"],
            "truth_printed_measure": exp["printed_measure"],
            "candidate_id": got["event_id"],
            "actual_pitch": got["pitch"],
            "candidate_measure_rank": got["measure_rank"],
            "pitch_exact": pitch_ok,
            "measure_exact": measure_ok,
        }
        failed = []
        if not pitch_ok:
            failed.append("pitch")
        if not measure_ok:
            failed.append("measure")
        for field in NOTE_FIELDS:
            exact = aligned and field_matches(exp, got, field)
            row[f"{field}_exact"] = exact
            if exact:
                counts[f"{field}_exact"] += 1
            else:
                failed.append(field)
        all_exact = aligned and not any(field in failed for field in NOTE_FIELDS)
        row["all_adjudicated_note_fields_exact"] = all_exact
        if all_exact:
            counts["all_adjudicated_note_fields_exact"] += 1
        else:
            non_exact_notes.append({
                "truth_index": exp["index"],
                "candidate_id": got["event_id"],
                "failed_fields": failed,
                "actual_type": got["raw"].get("type"),
                "actual_duration": got["raw"].get("duration"),
                "actual_dots": got["raw"].get("dots"),
                "actual_onset": got["raw"].get("onset"),
                "actual_voice": got["raw"].get("voice"),
                "actual_grace": got["raw"].get("grace"),
                "actual_tuplet": got["raw"].get("tuplet"),
            })
        aligned_rows.append(row)

    actual_time = document.get("time")
    initial_expected = truth["system_initial_meter"]
    initial_exact = meter_equal(actual_time, initial_expected)
    truth_measures = system["measures"]
    candidate_measures = document["measures"]
    meter_rows = []
    measure_meters_exact_total = 0
    # p000-s04's candidate carries the active 2/4 in the top-level meter and
    # m1 attributes; m2/m3 have attributes=null because no signature changes
    # there.  Resolve the effective meter by forward inheritance rather than
    # falsely requiring a repeated signature on every measure.
    actual_effective_meter = actual_time
    for index, truth_measure in enumerate(truth_measures):
        expected_meter = truth_measure["effective_meter"]
        candidate_measure = candidate_measures[index] if index < len(candidate_measures) else {}
        attributes = candidate_measure.get("attributes") if isinstance(candidate_measure, dict) else None
        explicit_time = attributes.get("time") if isinstance(attributes, dict) else None
        if explicit_time is not None:
            actual_effective_meter = explicit_time
        got_time = actual_effective_meter
        exact = meter_equal(got_time, expected_meter)
        measure_meters_exact_total += int(exact)
        meter_rows.append({
            "measure_rank": index,
            "printed_measure": truth_measure["printed_measure"],
            "truth_effective_meter": expected_meter,
            "truth_meter_source": truth_measure["effective_meter_source"],
            "actual_time": got_time,
            "actual_explicit_time_in_measure_attributes": explicit_time,
            "actual_effective_meter_resolution": (
                "carried_forward_from_initial_or_last_explicit_measure_time"
                if explicit_time is None
                else "explicit_measure_attributes_time"
            ),
            "exact": exact,
        })
    all_measure_meters_exact = measure_meters_exact_total == len(truth_measures)
    denominator = len(expected)
    summary: dict[str, Any] = {
        "systems_expected": 1,
        "systems_scored": 1,
        "systems_missing": 0,
        "invalid_results": 0,
        "truth_notes_total": denominator,
        "candidate_note_events_total": len(actual),
        "candidate_rest_events_total": len(rest_rows),
        "candidate_uncertainties_total": len(document.get("uncertainties", [])),
        "truth_visible_rest_events_total": sum(
            len(measure["visible_rest_events"]) for measure in truth_measures
        ),
        "visible_rest_absence_exact": len(rest_rows) == 0,
        "system_initial_meter_expected": initial_expected,
        "system_initial_meter_actual": actual_time,
        "system_initial_meter_exact": initial_exact,
        "measure_meter_expected_total": len(truth_measures),
        "measure_meter_exact_total": measure_meters_exact_total,
        "all_measure_meters_exact": all_measure_meters_exact,
        "all_adjudicated_meter_assignments_exact": initial_exact and all_measure_meters_exact,
        **counts,
        "pitch_exact_rate": rate(counts["pitch_exact"], denominator),
        "measure_exact_rate": rate(counts["measure_exact"], denominator),
    }
    for field in NOTE_FIELDS:
        summary[f"{field}_exact_rate"] = rate(counts[f"{field}_exact"], denominator)
    summary["all_adjudicated_rhythm_fields_exact_rate"] = rate(
        counts["all_adjudicated_note_fields_exact"], denominator,
    )
    summary.update({
        "scoring_complete_for_adjudicated_fields": len(aligned_rows) == len(expected),
        "full_field_accuracy_claim": False,
        "acceptance_claimed": False,
        "GA_G_B_claimed": False,
    })

    result_sha = sha256_bytes(candidate_path.read_bytes())
    return {
        "schema": REPORT_SCHEMA,
        "scope": REPORT_SCOPE,
        "acceptance_claimed": False,
        "full_field_accuracy_claim": False,
        "GA_G_B_claimed": False,
        "truth_file_sha256": sha256_bytes(truth_bytes),
        "source_image_sha256": truth["source_image_sha256"],
        "blind_annotation_sha256": truth["blind_annotation_sha256"],
        "adjudicated_fields": truth["adjudicated_fields"],
        "not_adjudicated_fields": truth["not_adjudicated_fields"],
        "previously_adjudicated_rhythm_system_ids": truth["previously_adjudicated_rhythm_system_ids"],
        "unadjudicated_rhythm_system_ids": truth["rhythm_not_adjudicated_system_ids"],
        "meter_visible_in_crop": truth["meter_visible_in_crop"],
        "visible_printed_meters": truth["visible_printed_meters"],
        "system_initial_meter_source": truth["system_initial_meter_source"],
        "result_file": candidate_path.name,
        "result_sha256": result_sha,
        "system": {
            "system_id": SYSTEM_ID,
            "result_file": candidate_path.name,
            "result_sha256": result_sha,
            "crop_sha256": document.get("crop_sha256"),
            "model_id": document.get("model_id"),
            "model_version": document.get("model_version"),
            "prompt_version": document.get("prompt_version"),
            "truth_notes": denominator,
            "candidate_note_events": len(actual),
            "candidate_rest_events": len(rest_rows),
            "candidate_uncertainties_total": len(document.get("uncertainties", [])),
            "truth_printed_measures": system["printed_measures"],
            "candidate_measure_count": len(document["measures"]),
            **counts,
            "system_initial_meter_exact": initial_exact,
            "measure_meters_exact_total": measure_meters_exact_total,
            "measure_meters": meter_rows,
            "visible_rest_absence_exact": len(rest_rows) == 0,
            "non_exact_notes": non_exact_notes,
        },
        "summary": summary,
    }


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--truth", type=Path, required=True)
    parser.add_argument("--result", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--product-source-identity", required=True)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    truth_bytes = args.truth.read_bytes()
    truth = json.loads(truth_bytes.decode("utf-8"))
    report = score_document(truth, truth_bytes, args.result)
    report["product_source_identity_recorded_by_scorer"] = args.product_source_identity
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report["summary"], ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
