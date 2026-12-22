#!/usr/bin/env python3
"""Score only the fields actually adjudicated by the fixed D-053 truth.

This is an offline slice scorer.  It never changes recognition output and never
turns a missing truth into a passing field.  In particular, rhythm, voice,
rest and curve fields are deliberately reported as not adjudicated here.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
from typing import Any


TRUTH_SCHEMA = "recognition-field-truth/1.0"
TRUTH_SCOPE = "human_adjudicated_pitched_note_sequence_pitch_order_and_printed_measure_only"
SCORE_SCHEMA = "recognition-field-score/1.0"
SCORE_SCOPE = "human_adjudicated_fields_only_not_full_score_not_G-A"
RESULT_SCHEMA = "recognition.line_result/1.1"


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def rate(numerator: int, denominator: int) -> float | None:
    if denominator == 0:
        return None
    return round(numerator / denominator, 6)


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


def align_pitch_sequences(
    expected: list[dict[str, Any]],
    actual: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    """Levenshtein alignment with stable order: diagonal, missing, extra."""
    n, m = len(expected), len(actual)
    dp = [[0] * (m + 1) for _ in range(n + 1)]
    choice = [[""] * (m + 1) for _ in range(n + 1)]
    for i in range(1, n + 1):
        dp[i][0] = i
        choice[i][0] = "missing"
    for j in range(1, m + 1):
        dp[0][j] = j
        choice[0][j] = "extra"
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            cost = 0 if expected[i - 1]["pitch"] == actual[j - 1]["pitch"] else 1
            options = [
                (dp[i - 1][j - 1] + cost, 0, "diag"),
                (dp[i - 1][j] + 1, 1, "missing"),
                (dp[i][j - 1] + 1, 2, "extra"),
            ]
            best_cost, _preference, best_choice = min(options)
            dp[i][j] = best_cost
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
            raise AssertionError(f"no alignment choice at ({i}, {j})")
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
        elif operation == "extra":
            pairs.append({"status": "extra", "expected": None, "actual": actual[j]})
            j += 1
    assert i == n and j == m
    return pairs


def score_system(
    expected_system: dict[str, Any],
    actual_system: dict[str, Any],
    candidate_path: Path,
) -> dict[str, Any]:
    truth_notes = expected_system["notes"]
    expected_measure_rank = {
        measure: index for index, measure in enumerate(expected_system["printed_measures"])
    }
    expected = []
    for note in truth_notes:
        measure = note["printed_measure"]
        expected.append({
            **note,
            "measure_rank": expected_measure_rank[measure],
        })

    actual = []
    for measure_rank, measure in enumerate(actual_system["measures"]):
        measure_number = measure.get("number")
        for event in measure.get("events", []):
            if event.get("kind") != "note":
                continue
            actual.append({
                "event_id": event.get("id"),
                "pitch": pitch_token(event),
                "measure_rank": measure_rank,
                "measure_number": measure_number,
            })

    pairs = align_pitch_sequences(expected, actual)
    aligned = []
    matched = wrong = missing = extra = measure_exact = measure_wrong = both_exact = 0
    for pair in pairs:
        if pair["status"] == "extra":
            extra += 1
            continue
        if pair["status"] == "missing":
            missing += 1
            aligned.append({
                "status": "missing",
                "truth_index": pair["expected"]["index"],
                "truth_pitch": pair["expected"]["pitch"],
                "truth_printed_measure": pair["expected"]["printed_measure"],
                "candidate_id": None,
                "actual_pitch": None,
                "pitch_exact": False,
                "measure_exact": False,
            })
            continue
        exp = pair["expected"]
        got = pair["actual"]
        pitch_ok = exp["pitch"] == got["pitch"] and got["pitch"] is not None
        if pitch_ok:
            matched += 1
        else:
            wrong += 1
        measure_ok = exp["measure_rank"] == got["measure_rank"]
        if measure_ok:
            measure_exact += 1
        else:
            measure_wrong += 1
        if pitch_ok and measure_ok:
            both_exact += 1
        aligned.append({
            "status": "matched" if pitch_ok else "wrong",
            "truth_index": exp["index"],
            "truth_pitch": exp["pitch"],
            "truth_printed_measure": exp["printed_measure"],
            "candidate_id": got["event_id"],
            "actual_pitch": got["pitch"],
            "candidate_measure_number": got["measure_number"],
            "candidate_measure_rank": got["measure_rank"],
            "pitch_exact": pitch_ok,
            "measure_exact": measure_ok,
        })

    sequence_exact = [row["pitch"] for row in actual] == [row["pitch"] for row in expected]
    non_exact = [row for row in aligned if not (row["pitch_exact"] and row["measure_exact"])]
    return {
        "system_id": expected_system["system_id"],
        "result_file": candidate_path.name,
        "result_sha256": sha256_bytes(candidate_path.read_bytes()),
        "model_id": actual_system.get("_model_id"),
        "model_version": actual_system.get("_model_version"),
        "prompt_version": actual_system.get("_prompt_version"),
        "crop_sha256": actual_system.get("_crop_sha256"),
        "truth_notes": len(expected),
        "candidate_note_events": len(actual),
        "candidate_uncertainties_total": actual_system.get("_uncertainties_total", 0),
        "truth_printed_measures": expected_system["printed_measures"],
        "candidate_measure_count": len(actual_system["measures"]),
        "pitch_exact": matched,
        "pitch_wrong": wrong,
        "pitch_missing": missing,
        "pitch_extra": extra,
        "pitched_note_order_exact": sequence_exact,
        "measure_exact": measure_exact,
        "measure_wrong": measure_wrong,
        "all_adjudicated_note_fields_exact": both_exact,
        "pitch_exact_rate": rate(matched, len(expected)),
        "measure_exact_rate": rate(measure_exact, len(expected)),
        "all_adjudicated_note_fields_exact_rate": rate(both_exact, len(expected)),
        "non_exact_notes": non_exact,
    }


def score_documents(
    truth: dict[str, Any],
    truth_bytes: bytes,
    results_dir: Path,
) -> dict[str, Any]:
    if truth.get("schema") != TRUTH_SCHEMA or truth.get("scope") != TRUTH_SCOPE:
        raise ValueError("not a fixed D-053 field truth document")
    expected_ids = [system["system_id"] for system in truth["systems"]]
    result_paths = sorted(results_dir.glob("*.json"))
    invalid = []
    missing_systems = []
    result_by_id: dict[str, tuple[Path, dict[str, Any]]] = {}
    for path in result_paths:
        try:
            document = json.loads(path.read_text(encoding="utf-8"))
        except Exception as exc:
            invalid.append({"file": path.name, "error": f"JSON parse: {exc}"})
            continue
        sid = document.get("system_id")
        if sid not in expected_ids:
            invalid.append({"file": path.name, "error": f"unexpected system_id {sid!r}"})
            continue
        if path.stem != sid:
            invalid.append({"file": path.name, "error": f"filename does not match system_id {sid!r}"})
            continue
        if document.get("schema_version") != RESULT_SCHEMA:
            invalid.append({"file": path.name, "error": f"unexpected schema_version {document.get('schema_version')!r}"})
            continue
        if not isinstance(document.get("measures"), list):
            invalid.append({"file": path.name, "error": "measures is not an array"})
            continue
        if sid in result_by_id:
            invalid.append({"file": path.name, "error": f"duplicate result for {sid}"})
            continue
        document["_model_id"] = document.get("model_id")
        document["_model_version"] = document.get("model_version")
        document["_prompt_version"] = document.get("prompt_version")
        document["_crop_sha256"] = document.get("crop_sha256")
        document["_uncertainties_total"] = len(document.get("uncertainties", []))
        result_by_id[sid] = (path, document)

    for sid in expected_ids:
        if sid not in result_by_id:
            missing_systems.append(sid)

    rows = []
    for expected_system in truth["systems"]:
        sid = expected_system["system_id"]
        if sid in result_by_id:
            path, document = result_by_id[sid]
            rows.append(score_system(expected_system, document, path))

    def total(key: str) -> int:
        return sum(row[key] for row in rows)

    truth_notes = sum(len(system["notes"]) for system in truth["systems"])
    summary = {
        "systems_expected": len(expected_ids),
        "systems_scored": len(rows),
        "systems_missing": len(missing_systems),
        "invalid_results": len(invalid),
        "truth_notes_total": truth_notes,
        "candidate_note_events_total": total("candidate_note_events"),
        "pitch_exact": total("pitch_exact"),
        "pitch_wrong": total("pitch_wrong"),
        "pitch_missing": total("pitch_missing"),
        "pitch_extra": total("pitch_extra"),
        "measure_exact": total("measure_exact"),
        "measure_wrong": total("measure_wrong"),
        "all_adjudicated_note_fields_exact": total("all_adjudicated_note_fields_exact"),
        "pitched_note_order_exact_systems": sum(
            1 for row in rows if row["pitched_note_order_exact"]
        ),
        "pitch_exact_rate": rate(total("pitch_exact"), truth_notes),
        "measure_exact_rate": rate(total("measure_exact"), truth_notes),
        "all_adjudicated_note_fields_exact_rate": rate(
            total("all_adjudicated_note_fields_exact"), truth_notes,
        ),
        "candidate_uncertainties_total": total("candidate_uncertainties_total"),
        "scoring_complete_for_adjudicated_fields": (
            not missing_systems and not invalid and len(rows) == len(expected_ids)
        ),
        "full_field_accuracy_claim": False,
        "acceptance_claimed": False,
    }
    return {
        "schema": SCORE_SCHEMA,
        "scope": SCORE_SCOPE,
        "acceptance_claimed": False,
        "full_field_accuracy_claim": False,
        "truth_file_sha256": sha256_bytes(truth_bytes),
        "reference_transcription_sha256": truth["reference_transcription_sha256"],
        "final_notes_sha256": truth["final_notes_sha256"],
        "pitch_truth_file_sha256": truth["pitch_truth_file_sha256"],
        "adjudicated_fields": truth["adjudicated_fields"],
        "not_adjudicated_fields": truth["not_adjudicated_fields"],
        "missing_system_ids": missing_systems,
        "invalid_result_items": invalid,
        "summary": summary,
        "systems": rows,
    }


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--truth", type=Path, required=True)
    parser.add_argument("--results-dir", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    truth_bytes = args.truth.read_bytes()
    truth = json.loads(truth_bytes.decode("utf-8"))
    report = score_documents(truth, truth_bytes, args.results_dir)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report["summary"], ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
