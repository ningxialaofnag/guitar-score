#!/usr/bin/env python3
"""Independent slice-23 audit: fixed human truth -> field score -> current outputs.

This script intentionally does not import the builder or scorer under audit.
It re-reads the human transcription, frozen pitch truth, generated field truth,
real p000 LineResult files and the written score report.
"""
from __future__ import annotations

from datetime import datetime
import hashlib
import json
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice23"
RESULTS = HERE / "artifacts/after-slice22/results/p000"
TRUTH = HERE / "truth-p000-fields.json"
REPORT = AFTER / "field-score-p000.json"
SOURCE_TSV = Path("/Users/kevin/Documents/彝族舞曲逐音终稿-r218/transcription.tsv")
SOURCE_FINAL = Path("/Users/kevin/Documents/彝族舞曲逐音终稿-r218/final-notes.json")
PITCH_TRUTH = REPO / "docs/recognition-v2.1/evidence/v21-202/truth-p001.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
WORKER = HERE / "artifacts/after-slice22/logs/worker-identity.json"

TSV_SHA = "f106c86ed48bf1bc1ded39d8e27a9b48aad2cdef4cb69d9d0b3181868eb7049c"
FINAL_SHA = "8c137bb118313982e0f5cd3cc4bb8c93768edc145ccbf24bd9b77d572e32b069"
PITCH_TRUTH_SHA = "4c9ab54adb1d78dc6170ff5bdc54d8945e4373faeaed59a75f4eb51bfa08fc49"
SOURCE_IDENTITY = "b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed"
SYSTEM_IDS = ["p000-s01", "p000-s02", "p000-s03", "p000-s04"]
SYSTEM_LENGTHS = [30, 34, 48, 61]


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def pitch_token(event):
    if event.get("step") not in {"A", "B", "C", "D", "E", "F", "G"}:
        return None
    alter = event.get("alter")
    octave = event.get("octave")
    if not isinstance(alter, int) or isinstance(alter, bool):
        return None
    if not isinstance(octave, int) or isinstance(octave, bool):
        return None
    accidental = "#" * alter if alter > 0 else "b" * (-alter)
    return f"{event['step']}{accidental}{octave}"


def main():
    checks = []

    def check(identifier: str, condition: bool, detail: str):
        checks.append({
            "id": identifier,
            "passed": bool(condition),
            "detail": detail,
        })

    for path, expected, identifier in [
        (SOURCE_TSV, TSV_SHA, "human_transcription_source_hash"),
        (SOURCE_FINAL, FINAL_SHA, "human_final_notes_source_hash"),
        (PITCH_TRUTH, PITCH_TRUTH_SHA, "frozen_pitch_truth_hash"),
    ]:
        check(identifier, path.exists() and sha(path) == expected, f"sha256={sha(path) if path.exists() else 'missing'}")

    rows = []
    for line in SOURCE_TSV.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        columns = line.split("\t")
        if columns[0].isdigit() and len(columns) >= 4 and columns[1] == "1":
            rows.append(columns)
    final_notes = load(SOURCE_FINAL)
    pitch_truth = load(PITCH_TRUTH)
    frozen_pitches = [n for system in pitch_truth["systems"] for n in system["notes"]]
    source_pitches = [row[3] for row in rows]
    check(
        "human_source_page1_consistency",
        len(rows) == 173 and source_pitches == final_notes["1"] == frozen_pitches,
        f"tsv_rows={len(rows)} final_notes={len(final_notes['1'])} frozen_pitch_truth={len(frozen_pitches)}",
    )

    truth_bytes = TRUTH.read_bytes()
    truth = json.loads(truth_bytes.decode("utf-8"))
    check("generated_truth_hash_matches_report", sha(TRUTH) == load(REPORT)["truth_file_sha256"], f"truth_sha256={sha(TRUTH)}")
    check(
        "truth_schema_scope_and_provenance",
        truth["schema"] == "recognition-field-truth/1.0"
        and truth["scope"] == "human_adjudicated_pitched_note_sequence_pitch_order_and_printed_measure_only"
        and truth["reference_transcription_sha256"] == TSV_SHA
        and truth["final_notes_sha256"] == FINAL_SHA
        and truth["pitch_truth_file_sha256"] == PITCH_TRUTH_SHA,
        "schema/scope/all three independent source hashes are bound",
    )
    check(
        "truth_adjudicates_only_declared_fields",
        truth["adjudicated_fields"] == [
            "system_order", "pitched_note_order", "pitch_step_alter_octave",
            "printed_measure_assignment",
        ]
        and all(
            field in truth["not_adjudicated_fields"]
            for field in ["duration", "type", "dots", "onset", "voice", "tuplet", "tie", "slur", "rest"]
        )
        and all(set(note) == {"index", "pitch", "printed_measure"} for system in truth["systems"] for note in system["notes"]),
        "truth notes contain only index/pitch/printed_measure; rhythm, voice, rest and curves stay not adjudicated",
    )
    check(
        "truth_has_four_systems_and_173_notes",
        len(truth["systems"]) == 4
        and [system["system_id"] for system in truth["systems"]] == SYSTEM_IDS
        and [len(system["notes"]) for system in truth["systems"]] == SYSTEM_LENGTHS
        and sum(len(system["notes"]) for system in truth["systems"]) == 173,
        f"lengths={[len(system['notes']) for system in truth['systems']]}",
    )

    cursor = 0
    rebuilt_matches = True
    for system, length in zip(truth["systems"], SYSTEM_LENGTHS):
        segment = rows[cursor:cursor + length]
        cursor += length
        rebuilt_measures = []
        for row in segment:
            if not rebuilt_measures or rebuilt_measures[-1] != row[2]:
                rebuilt_measures.append(row[2])
        if (
            [note["pitch"] for note in system["notes"]] != [row[3] for row in segment]
            or [note["printed_measure"] for note in system["notes"]] != [row[2] for row in segment]
            or system["printed_measures"] != rebuilt_measures
            or system["page_number"] != 1
            or system["order_in_page"] != SYSTEM_IDS.index(system["system_id"]) + 1
        ):
            rebuilt_matches = False
    check("truth_rebuilt_exactly_from_human_source", cursor == 173 and rebuilt_matches, "all systems/order/pitch/measure lists match r218 TSV + frozen grouping")

    report = load(REPORT)
    check(
        "report_is_explicitly_not_full_or_acceptance",
        report["schema"] == "recognition-field-score/1.0"
        and report["acceptance_claimed"] is False
        and report["full_field_accuracy_claim"] is False
        and report["summary"]["acceptance_claimed"] is False
        and report["summary"]["full_field_accuracy_claim"] is False
        and report["scope"] == "human_adjudicated_fields_only_not_full_score_not_G-A",
        "score names itself a partial field score only",
    )
    check(
        "report_coverage_is_truth_bounded",
        report["adjudicated_fields"] == truth["adjudicated_fields"]
        and report["not_adjudicated_fields"] == truth["not_adjudicated_fields"]
        and "duration" in report["not_adjudicated_fields"]
        and "onset" in report["not_adjudicated_fields"]
        and "voice" in report["not_adjudicated_fields"]
        and "slur" in report["not_adjudicated_fields"]
        and "tie" in report["not_adjudicated_fields"],
        "report preserves the exact scored/not-scored field boundary",
    )

    candidate_paths = sorted(RESULTS.glob("*.json"))
    check(
        "exact_four_real_p000_results",
        [path.stem for path in candidate_paths] == SYSTEM_IDS,
        f"files={[path.name for path in candidate_paths]}",
    )
    report_rows = {row["system_id"]: row for row in report["systems"]}
    independent_pitch_exact = 0
    independent_measure_exact = 0
    independent_both_exact = 0
    independent_sequence_exact = 0
    independent_uncertainties = 0
    candidate_hashes_match = True
    candidate_note_events = 0
    for system, path in zip(truth["systems"], candidate_paths):
        candidate = load(path)
        sid = system["system_id"]
        row = report_rows.get(sid, {})
        candidate_hashes_match &= row.get("result_sha256") == sha(path)
        candidate_note_events += row.get("candidate_note_events", -1)
        independent_uncertainties += len(candidate.get("uncertainties", []))
        actual_notes = []
        for measure_rank, measure in enumerate(candidate["measures"]):
            for event in measure["events"]:
                if event.get("kind") != "note":
                    continue
                actual_notes.append((pitch_token(event), measure_rank, event.get("id")))
        expected_notes = system["notes"]
        expected_pitches = [note["pitch"] for note in expected_notes]
        actual_pitches = [item[0] for item in actual_notes]
        if expected_pitches == actual_pitches:
            independent_sequence_exact += 1
        measure_rank_by_printed = {
            printed: rank for rank, printed in enumerate(system["printed_measures"])
        }
        if len(actual_notes) == len(expected_notes):
            for note, (token, measure_rank, _event_id) in zip(expected_notes, actual_notes):
                if token == note["pitch"]:
                    independent_pitch_exact += 1
                if measure_rank == measure_rank_by_printed[note["printed_measure"]]:
                    independent_measure_exact += 1
                if (
                    token == note["pitch"]
                    and measure_rank == measure_rank_by_printed[note["printed_measure"]]
                ):
                    independent_both_exact += 1
    check("candidate_file_hashes_match_report", candidate_hashes_match and report_rows.keys() == set(SYSTEM_IDS), "all four scored candidate SHA-256 values match surviving files")
    check("independent_pitch_score_173_exact_no_add_drop", independent_pitch_exact == 173 and candidate_note_events == 173, f"pitch_exact={independent_pitch_exact}, candidate_notes={candidate_note_events}")
    check("independent_measure_assignment_173_exact", independent_measure_exact == 173, f"measure_exact={independent_measure_exact}/173")
    check("independent_all_declared_note_fields_173_exact", independent_both_exact == 173, f"both_exact={independent_both_exact}/173")
    check("independent_sequence_exact_all_four_systems", independent_sequence_exact == 4, f"systems={independent_sequence_exact}/4")
    summary = report["summary"]
    check(
        "report_totals_match_independent_recount",
        summary["systems_expected"] == summary["systems_scored"] == 4
        and summary["systems_missing"] == summary["invalid_results"] == 0
        and summary["truth_notes_total"] == 173
        and summary["candidate_note_events_total"] == 173
        and summary["pitch_exact"] == 173
        and summary["pitch_wrong"] == summary["pitch_missing"] == summary["pitch_extra"] == 0
        and summary["measure_exact"] == 173
        and summary["measure_wrong"] == 0
        and summary["all_adjudicated_note_fields_exact"] == 173
        and summary["pitched_note_order_exact_systems"] == 4
        and summary["scoring_complete_for_adjudicated_fields"] is True,
        "summary exactly matches independent direct recount",
    )
    check(
        "candidate_uncertainties_reported_not_excluded",
        independent_uncertainties == 16 and summary["candidate_uncertainties_total"] == 16,
        f"uncertainties={independent_uncertainties}; all 173 notes remain in the scoring denominator",
    )

    lock = load(LOCK)
    worker = load(WORKER)
    check(
        "scored_outputs_still_bound_to_current_identity",
        lock["source_sha256"] == worker["source_sha256"] == SOURCE_IDENTITY
        and lock["weights_sha256"] == worker["weights_sha256"]
        and lock["params_hash"] == worker["params_hash"]
        and all(
            load(path)["model_id"] == lock["model_id"]
            and load(path)["model_version"] == lock["model_version"]
            and load(path)["prompt_version"] == lock["prompt_version"]
            for path in candidate_paths
        ),
        f"source_identity={SOURCE_IDENTITY}",
    )
    check(
        "slice_did_not_claim_target_or_next_defect",
        report["summary"]["full_field_accuracy_claim"] is False
        and report["summary"]["acceptance_claimed"] is False
        and report["summary"]["candidate_uncertainties_total"] == 16,
        "field subset score is real but D-053/G-A remain open",
    )

    failed = [item["id"] for item in checks if not item["passed"]]
    output = {
        "schema": "d053-field-score-slice-audit/1.0",
        "recorded_at": datetime.now().astimezone().isoformat(timespec="seconds"),
        "slice": 23,
        "scope": "first fixed independent truth per-field score on real p000 outputs; declared fields only; D-053 still running",
        "acceptance_claimed": False,
        "source_identity": SOURCE_IDENTITY,
        "truth_file_sha256": sha(TRUTH),
        "field_score_file_sha256": sha(REPORT),
        "expectations_pass": not failed,
        "expectation_count": len(checks),
        "failed": failed,
        "checks": checks,
        "observed": {
            "systems": 4,
            "truth_notes": 173,
            "pitch_exact": independent_pitch_exact,
            "measure_exact": independent_measure_exact,
            "all_declared_note_fields_exact": independent_both_exact,
            "sequence_exact_systems": independent_sequence_exact,
            "candidate_uncertainties": independent_uncertainties,
            "fields_scored": ["system_order", "pitched_note_order", "pitch_step_alter_octave", "printed_measure_assignment"],
            "fields_not_scored": truth["not_adjudicated_fields"],
            "full_field_accuracy_claim": False,
            "g_a_achieved": False,
            "g_b_achieved": False,
        },
    }
    output_path = AFTER / "audit-field-score-slice.json"
    output_path.write_text(json.dumps(output, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "expectations_pass": output["expectations_pass"],
        "expectation_count": output["expectation_count"],
        "failed": failed,
        "observed": output["observed"],
    }, ensure_ascii=False, indent=2))
    if failed:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
