#!/usr/bin/env python3
"""Independent audit of the p000-s04 blind rhythm truth and partial score.

Does not import the builder or scorer.  Re-reads the printed-image blind
annotation, earlier fixed truths, new truth, real candidate and saved report
directly, then independently checks arithmetic and recounts the score.
"""
from __future__ import annotations

import hashlib
import json
from collections import Counter
from fractions import Fraction
from pathlib import Path
from typing import Any


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice27"
SOURCE_IMAGE = AFTER / "raw-evidence/p000-s04.normalized.png"
BLIND = AFTER / "blind-input/blind-rhythm-p000-s04.json"
BASE_TRUTH = HERE / "truth-p000-fields.json"
PREVIOUS_S01_TRUTH = HERE / "truth-p000-s01-rhythm.json"
PREVIOUS_S02_TRUTH = HERE / "truth-p000-s02-rhythm.json"
PREVIOUS_S03_TRUTH = HERE / "truth-p000-s03-rhythm.json"
TRUTH = HERE / "truth-p000-s04-rhythm.json"
CANDIDATE = HERE / "artifacts/after-slice22/results/p000/p000-s04.json"
REPORT = AFTER / "field-score-p000-s04-rhythm.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
WORKER = HERE / "artifacts/after-slice22/logs/worker-identity.json"

SOURCE_SHA = "46e2521aa38b62ff75098e12a5292f51025fdb5d34f5f363a29e2cbe06ade9ce"
BLIND_SHA = "6094a40058a14c75e2f8e6754fd97230be9796e557920ba4a51139860e96d064"
BASE_SHA = "e370187316a30fb23455017b4ee357b10a04f41f56181abc97e84926a329830d"
PREVIOUS_S01_SHA = "a15576e5f494c058b9caae9d8c6fc41ce50461adfa8c2f7f79fbac9dc2842f30"
PREVIOUS_S02_SHA = "8a10e18a0b3ce4df25b86cffd8a2713efea794c808771065e99a234da7a6cfd1"
PREVIOUS_S03_SHA = "69f5a65cfdccebf9a7a2f0c11f087e62168691e684347fd0ba04ecad7667c000"
TRUTH_SHA = "56a407107a09f7facd569ca65e90031e3e87b67b5256a1dec567b0160c886b29"
REPORT_SHA = "b309df1fa9ab55788fbe9e7f6401791936d4f204deb7d5565c3fcad201474a3e"
SOURCE_IDENTITY = "b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed"
NOTE_FIELDS = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]
PROHIBITED_TRUTH_NOTE_FIELDS = {
    "tie", "slur", "bbox", "confidence", "clef", "key", "time",
    "barline_end", "notehead", "finger_left", "finger_right", "tech",
}
BASE_DURATIONS = {
    "whole": Fraction(4),
    "half": Fraction(2),
    "quarter": Fraction(1),
    "eighth": Fraction(1, 2),
    "16th": Fraction(1, 4),
    "32nd": Fraction(1, 8),
    "64th": Fraction(1, 16),
}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


def pitch(event: dict[str, Any]) -> str:
    alter = event["alter"]
    accidental = "#" * alter if alter > 0 else "b" * (-alter)
    return f"{event['step']}{accidental}{event['octave']}"


def meter(text: dict[str, Any]) -> dict[str, int]:
    return {"beats": text["beats"], "beat_type": text["beat_type"]}


def main() -> None:
    checks: list[dict[str, Any]] = []

    def check(identifier: str, condition: bool, detail: str) -> None:
        checks.append({"id": identifier, "passed": bool(condition), "detail": detail})

    for path, expected, identifier in [
        (SOURCE_IMAGE, SOURCE_SHA, "printed_system_image_hash"),
        (BLIND, BLIND_SHA, "blind_annotation_hash"),
        (BASE_TRUTH, BASE_SHA, "earlier_pitch_measure_truth_unchanged"),
        (PREVIOUS_S01_TRUTH, PREVIOUS_S01_SHA, "previously_fixed_s01_rhythm_truth_unchanged"),
        (PREVIOUS_S02_TRUTH, PREVIOUS_S02_SHA, "previously_fixed_s02_rhythm_truth_unchanged"),
        (PREVIOUS_S03_TRUTH, PREVIOUS_S03_SHA, "previously_fixed_s03_rhythm_truth_unchanged"),
        (TRUTH, TRUTH_SHA, "new_rhythm_truth_hash"),
        (REPORT, REPORT_SHA, "saved_score_report_hash"),
    ]:
        check(identifier, path.exists() and sha(path) == expected,
              f"sha256={sha(path) if path.exists() else 'missing'}")

    blind = load(BLIND)
    base = load(BASE_TRUTH)
    previous_s01 = load(PREVIOUS_S01_TRUTH)
    previous_s02 = load(PREVIOUS_S02_TRUTH)
    previous_s03 = load(PREVIOUS_S03_TRUTH)
    truth = load(TRUTH)
    candidate = load(CANDIDATE)
    report = load(REPORT)
    lock = load(LOCK)
    worker = load(WORKER)

    check(
        "truth_provenance_binds_image_blind_and_earlier_truths",
        truth["schema"] == "recognition-field-truth/1.4"
        and truth["scope"] == (
            "blind_image_adjudicated_pitched_note_rhythm_voice_p000_s04_only_"
            "no_visible_meter_in_crop_effective_meter_inherited_from_p000_s03"
        )
        and truth["source_image_sha256"] == SOURCE_SHA
        and truth["blind_annotation_sha256"] == BLIND_SHA
        and truth["base_truth_file_sha256"] == BASE_SHA
        and truth["previous_s01_rhythm_truth_file_sha256"] == PREVIOUS_S01_SHA
        and truth["previous_s02_rhythm_truth_file_sha256"] == PREVIOUS_S02_SHA
        and truth["previous_s03_rhythm_truth_file_sha256"] == PREVIOUS_S03_SHA
        and blind["source_image_sha256"] == SOURCE_SHA
        and truth["human_signature_claimed"] is False
        and truth["adjudication_kind"] == "separate_blind_visual_read_from_printed_image_only",
        "source image, blind annotation, base truth and earlier s01/s02/s03 truths are hash-bound; not a human signature",
    )

    allowed_top = {
        "source_image_sha256", "measure_count", "printed_measure_numbers_visible",
        "note_count", "meter", "voice_note", "measures",
    }
    allowed_measure = {
        "ordinal", "printed_time_signature", "notes", "rests",
        "total_duration", "uncertainty",
    }
    allowed_note = {"global_index", *NOTE_FIELDS}
    check(
        "blind_annotation_has_only_image_read_material_and_no_predictions",
        set(blind) == allowed_top
        and blind["measure_count"] == len(blind["measures"]) == 3
        and blind["note_count"] == 61
        and blind["printed_measure_numbers_visible"] == [10]
        and blind["meter"]["visible_in_crop"] is False
        and blind["meter"]["numerator"] is None
        and blind["meter"]["denominator"] is None
        and "未见任何拍号" in blind["meter"]["note"]
        and [m["ordinal"] for m in blind["measures"]] == [1, 2, 3]
        and all(set(m) == allowed_measure for m in blind["measures"])
        and all(set(n) == allowed_note for m in blind["measures"] for n in m["notes"])
        and not any(
            key in {"step", "alter", "octave", "pitch", "confidence", "bbox", "event_id", "candidate_id"}
            for m in blind["measures"] for n in m["notes"] for key in n
        ),
        "blind file contains only printed-image rhythm/voice/meter evidence; no pitch, bbox, candidate id or confidence",
    )
    check(
        "blind_meter_evidence_has_no_visible_signature_and_preserves_open_curve_caveat",
        [m["printed_time_signature"] for m in blind["measures"]] == [None, None, None]
        and all(m["rests"] == [] for m in blind["measures"])
        and [len(m["uncertainty"]) for m in blind["measures"]] == [1, 1, 2]
        and all("拍号" in m["uncertainty"][0] for m in blind["measures"])
        and "弧线" in blind["measures"][2]["uncertainty"][1]
        and "延音线" in blind["measures"][2]["uncertainty"][1]
        and "第1小节" in blind["meter"]["note"]
        and "第2小节" in blind["meter"]["note"]
        and "第3小节" in blind["meter"]["note"]
        and "二分音符" in blind["voice_note"],
        "all three measures print no signature; no rests; blind flags meter inheritance and the m3 curve leaving the crop as unknown",
    )

    base_system = next(s for s in base["systems"] if s["system_id"] == "p000-s04")
    system = truth["systems"][0]
    truth_notes = system["notes"]
    check(
        "truth_covers_exactly_61_s04_notes_and_all_p000_rhythm_systems_are_adjudicated",
        truth["adjudicated_systems"] == ["p000-s04"]
        and truth["previously_adjudicated_rhythm_system_ids"] == ["p000-s01", "p000-s02", "p000-s03"]
        and truth["rhythm_not_adjudicated_system_ids"] == []
        and len(truth["systems"]) == 1
        and system["system_id"] == "p000-s04"
        and len(truth_notes) == 61
        and [n["index"] for n in truth_notes] == list(range(61))
        and all(set(n) == {"index", "pitch", "printed_measure", *NOTE_FIELDS} for n in truth_notes)
        and not any(PROHIBITED_TRUTH_NOTE_FIELDS & set(n) for n in truth_notes),
        "one system / 61 notes; s01+s02+s03 already fixed separately (112 notes); no p000 rhythm system remains outside",
    )
    check(
        "truth_pitch_order_and_printed_measures_match_fixed_base_exactly",
        [n["pitch"] for n in truth_notes] == [n["pitch"] for n in base_system["notes"]]
        and [n["printed_measure"] for n in truth_notes]
        == [n["printed_measure"] for n in base_system["notes"]]
        and system["printed_measures"] == base_system["printed_measures"] == ["10", "11", "12"],
        "all 61 pitch tokens and printed measure assignments match the earlier fixed truth exactly",
    )

    # Independent meter and rhythm arithmetic straight from the blind file and
    # fixed prior s03 final effective meter (never from candidate output).
    effective_meters: list[dict[str, int]] = []
    prior_meter = meter(previous_s03["system_final_meter"])
    independent_notes = []
    arithmetic_ok = True
    totals: list[str] = []
    for measure in blind["measures"]:
        printed = measure["printed_time_signature"]
        if printed is None:
            effective = dict(prior_meter)
        else:
            effective = {"beats": printed["numerator"], "beat_type": printed["denominator"]}
        prior_meter = dict(effective)
        effective_meters.append(effective)
        clocks: dict[str, Fraction] = {}
        for item in measure["notes"]:
            base_duration = BASE_DURATIONS[item["type"]]
            dotted = base_duration * (2 - Fraction(1, 2 ** item["dots"]))
            tuplet = item["tuplet"]
            duration = dotted if tuplet is None else dotted * Fraction(tuplet["den"], tuplet["num"])
            arithmetic_ok &= (
                Fraction(item["duration"]) == duration
                and Fraction(item["onset"]) == clocks.get(item["voice"], Fraction(0))
                and item["grace"] is False
            )
            clocks[item["voice"]] = clocks.get(item["voice"], Fraction(0)) + duration
            independent_notes.append(item)
        total = max(clocks.values())
        arithmetic_ok &= total == Fraction(effective["beats"] * 4, effective["beat_type"])
        arithmetic_ok &= Fraction(measure["total_duration"]) == total
        totals.append(str(measure["total_duration"]))
    check(
        "blind_rhythm_voice_clock_arithmetic_and_effective_meter_self_consistent",
        arithmetic_ok
        and len(independent_notes) == 61
        and Counter(item["type"] for item in independent_notes)
        == {"32nd": 48, "eighth": 12, "half": 1}
        and Counter(item["voice"] for item in independent_notes) == {"1": 48, "2": 13}
        and sum(item["tuplet"] is not None for item in independent_notes) == 12
        and totals == ["2", "2", "2"],
        "m1/m2: voice 1 sixteen 32nds (two beams-of-eight) and voice 2 six triplet-eighths; "
        "m3: voice 1 sixteen 32nds + voice 2 one half; per-voice clocks total 2/2/2",
    )
    check(
        "truth_effective_meter_is_only_inherited_and_never_claimed_visible",
        [m["effective_meter"] for m in system["measures"]]
        == [{"beats": 2, "beat_type": 4}] * 3
        and [m["printed_time_signature"] for m in system["measures"]] == [None, None, None]
        and truth["system_initial_meter"] == {"beats": 2, "beat_type": 4}
        and truth["system_final_meter"] == {"beats": 2, "beat_type": 4}
        and truth["meter_visible_in_crop"] is False
        and truth["visible_printed_meters"] == []
        and system["measures"][0]["effective_meter_source"]
        == "effective_meter_inherited_from_previously_fixed_page_context_no_visible_signature_in_this_crop"
        and all(
            m["effective_meter_source"]
            == "effective_meter_continued_without_visible_signature_in_this_crop"
            for m in system["measures"][1:]
        )
        and "p000-s03" in truth["system_initial_meter_source"]
        and "no signature is claimed as visible" in truth["system_initial_meter_source"],
        "no signature is visible in any s04 measure; effective 2/4 is inherited from fixed s03 final meter and then continued",
    )
    check(
        "truth_preserves_blind_meter_uncertainty_and_open_curve_out_of_tie_slur_claims",
        truth["blind_meter_observation"] == blind["meter"]["note"]
        and truth["blind_voice_observation"] == blind["voice_note"]
        and "no tie or slur claim" in truth["blind_open_curve_not_adjudicated"]
        and [m["uncertainty"] for m in system["measures"]]
        == [m["uncertainty"] for m in blind["measures"]]
        and "tie" in truth["not_adjudicated_fields"]
        and "slur" in truth["not_adjudicated_fields"]
        and not any(PROHIBITED_TRUTH_NOTE_FIELDS & set(n) for n in truth_notes),
        "blind meter-inheritance caveats and the m3 curve leaving the crop are preserved; tie/slur remain unadjudicated",
    )

    truth_field_ok = all(
        n[field] == blind_note[field]
        for n, blind_note in zip(truth_notes, independent_notes, strict=True)
        for field in ["type", "duration", "dots", "onset", "voice", "grace"]
    )
    truth_field_ok &= all(
        n["tuplet"] == (
            None if blind_note["tuplet"] is None
            else {"actual": blind_note["tuplet"]["num"], "normal": blind_note["tuplet"]["den"]}
        )
        for n, blind_note in zip(truth_notes, independent_notes, strict=True)
    )
    check(
        "truth_rhythm_tuplet_voice_values_come_from_blind_file_not_candidate",
        truth_field_ok,
        "all 61 x 7 truth rhythm values equal the frozen blind image read; tuplet num/den maps to actual/normal",
    )

    check(
        "candidate_is_real_current_identity_result",
        candidate["schema_version"] == "recognition.line_result/1.1"
        and candidate["system_id"] == "p000-s04"
        and lock["source_sha256"] == worker["source_sha256"] == SOURCE_IDENTITY
        and lock["weights_sha256"] == worker["weights_sha256"]
        and lock["params_hash"] == worker["params_hash"]
        and candidate["model_id"] == lock["model_id"]
        and candidate["model_version"] == lock["model_version"]
        and candidate["prompt_version"] == lock["prompt_version"],
        f"source_identity={SOURCE_IDENTITY}; result metadata matches lock and worker identity",
    )
    check(
        "report_hashes_and_system_identity_match_surviving_files",
        report["truth_file_sha256"] == TRUTH_SHA
        and report["source_image_sha256"] == SOURCE_SHA
        and report["blind_annotation_sha256"] == BLIND_SHA
        and report["result_sha256"] == sha(CANDIDATE)
        and report["system"]["result_sha256"] == sha(CANDIDATE)
        and report["result_file"] == "p000-s04.json"
        and report["system"]["system_id"] == "p000-s04",
        f"candidate_sha256={sha(CANDIDATE)}",
    )

    actual_notes = []
    rests = []
    for measure_rank, measure in enumerate(candidate["measures"]):
        for event in measure["events"]:
            if event["kind"] == "note":
                actual_notes.append((measure_rank, event))
            elif event["kind"] == "rest":
                rests.append((measure_rank, event))

    independent_counts = {
        "type_exact": 0, "duration_exact": 0, "dots_exact": 0,
        "onset_exact": 0, "voice_exact": 0, "grace_exact": 0,
        "tuplet_exact": 0, "all_adjudicated_note_fields_exact": 0,
        "pitch_exact": 0, "measure_exact": 0,
    }
    exact_sequence = len(actual_notes) == len(truth_notes) == 61
    measure_rank = {printed: rank for rank, printed in enumerate(system["printed_measures"])}
    if exact_sequence:
        for rank, (actual_rank, event) in enumerate(actual_notes):
            expected = truth_notes[rank]
            pitch_ok = pitch(event) == expected["pitch"]
            measure_ok = actual_rank == measure_rank[expected["printed_measure"]]
            independent_counts["pitch_exact"] += int(pitch_ok)
            independent_counts["measure_exact"] += int(measure_ok)
            field_ok = {}
            for field in NOTE_FIELDS:
                actual_value = event.get(field)
                expected_value = expected[field]
                if field in ("duration", "onset"):
                    value_ok = Fraction(actual_value) == Fraction(expected_value)
                else:
                    value_ok = actual_value == expected_value and type(actual_value) is type(expected_value)
                field_ok[field] = pitch_ok and measure_ok and value_ok
                independent_counts[f"{field}_exact"] += int(field_ok[field])
            all_ok = pitch_ok and measure_ok and all(field_ok.values())
            independent_counts["all_adjudicated_note_fields_exact"] += int(all_ok)
    check(
        "independent_candidate_inventory_covers_all_61_notes_and_keeps_3_uncertainties",
        exact_sequence and len(rests) == 0 and len(candidate["uncertainties"]) == 3,
        f"candidate_notes={len(actual_notes)} candidate_rests={len(rests)} "
        f"uncertainties={len(candidate['uncertainties'])}",
    )
    check(
        "independent_pitch_and_measure_identity_61_exact",
        independent_counts["pitch_exact"] == 61
        and independent_counts["measure_exact"] == 61,
        f"pitch_exact={independent_counts['pitch_exact']}/61 "
        f"measure_exact={independent_counts['measure_exact']}/61",
    )
    check(
        "independent_type_duration_dots_exact_61_each",
        all(independent_counts[f"{field}_exact"] == 61
            for field in ["type", "duration", "dots"]),
        " / ".join(f"{field}={independent_counts[f'{field}_exact']}/61"
                   for field in ["type", "duration", "dots"]),
    )
    check(
        "independent_onset_voice_grace_tuplet_exact_61_each",
        all(independent_counts[f"{field}_exact"] == 61
            for field in ["onset", "voice", "grace", "tuplet"]),
        " / ".join(f"{field}={independent_counts[f'{field}_exact']}/61"
                   for field in ["onset", "voice", "grace", "tuplet"]),
    )
    check(
        "independent_all_seven_rhythm_fields_jointly_exact_61",
        independent_counts["all_adjudicated_note_fields_exact"] == 61,
        "61/61 notes simultaneously correct on type,duration,dots,onset,voice,grace,tuplet",
    )

    summary = report["summary"]
    check(
        "saved_summary_matches_independent_61_note_recount",
        all(summary[f"{field}_exact"] == independent_counts[f"{field}_exact"]
            for field in NOTE_FIELDS)
        and summary["all_adjudicated_note_fields_exact"]
        == independent_counts["all_adjudicated_note_fields_exact"]
        and summary["pitch_exact"] == independent_counts["pitch_exact"]
        and summary["measure_exact"] == independent_counts["measure_exact"]
        and summary["truth_notes_total"] == 61
        and summary["candidate_note_events_total"] == 61
        and summary["candidate_rest_events_total"] == 0
        and summary["truth_visible_rest_events_total"] == 0
        and summary["candidate_uncertainties_total"] == 3
        and summary["scoring_complete_for_adjudicated_fields"] is True,
        "report counts exactly equal the direct independent 61-note recount",
    )

    actual_effective = candidate["time"]
    actual_measure_meters = []
    actual_explicit_meters = []
    for measure in candidate["measures"]:
        attributes = measure.get("attributes")
        explicit = attributes.get("time") if isinstance(attributes, dict) else None
        if explicit is not None:
            actual_effective = explicit
        actual_explicit_meters.append(explicit)
        actual_measure_meters.append(meter(actual_effective))
    meter_checks = [actual == expected for actual, expected in zip(actual_measure_meters, effective_meters)]
    check(
        "system_initial_and_all_three_effective_meters_are_exact_by_forward_inheritance",
        meter(candidate["time"]) == {"beats": 2, "beat_type": 4}
        and actual_explicit_meters == [
            {"beats": 2, "beat_type": 4},
            None,
            None,
        ]
        and actual_measure_meters == [{"beats": 2, "beat_type": 4}] * 3
        and meter_checks == [True, True, True]
        and summary["system_initial_meter_exact"] is True
        and summary["measure_meter_expected_total"] == 3
        and summary["measure_meter_exact_total"] == 3
        and summary["all_measure_meters_exact"] is True
        and summary["all_adjudicated_meter_assignments_exact"] is True
        and [row["exact"] for row in report["system"]["measure_meters"]] == [True, True, True]
        and all(
            row["actual_explicit_time_in_measure_attributes"] is None
            and row["actual_effective_meter_resolution"]
            == "carried_forward_from_initial_or_last_explicit_measure_time"
            for row in report["system"]["measure_meters"][1:]
        ),
        "top-level/m1 explicit 2/4, m2/m3 attributes=null carry that active 2/4; all three effective meters match",
    )
    check(
        "no_rest_events_are_exact",
        summary["visible_rest_absence_exact"] is True and rests == [],
        "truth and candidate both have zero rest events",
    )
    event_by_id = {event["id"]: event for _rank, event in actual_notes}
    uncertainty_ids = {item["id"] for item in candidate["uncertainties"]}
    check(
        "blind_flagged_m3_open_curve_stays_explicitly_unresolved_not_a_tie_or_slur",
        uncertainty_ids == {
            "sem-curve-unresolved-001",
            "sem-time-inherited-001",
            "sem-key-inherited-001",
        }
        and event_by_id["n046"]["tie"] is None
        and event_by_id["n046"]["slur"] is None
        and all(e.get("tie") is None and e.get("slur") is None for _rank, e in actual_notes),
        "candidate retains 3 uncertainties and leaves the m3 open curve on n046 unprojected",
    )
    check(
        "score_does_not_claim_full_score_G-A_or_acceptance",
        report["schema"] == "recognition-field-score/1.3"
        and report["scope"] == (
            "blind_image_adjudicated_rhythm_voice_and_inherited_effective_meter_fields_for_"
            "p000_s04_only_not_full_score_not_G-A"
        )
        and report["acceptance_claimed"] is False
        and report["full_field_accuracy_claim"] is False
        and report["GA_G_B_claimed"] is False
        and summary["acceptance_claimed"] is False
        and summary["full_field_accuracy_claim"] is False
        and summary["GA_G_B_claimed"] is False
        and report["previously_adjudicated_rhythm_system_ids"] == ["p000-s01", "p000-s02", "p000-s03"]
        and report["unadjudicated_rhythm_system_ids"] == []
        and report["meter_visible_in_crop"] is False
        and report["visible_printed_meters"] == truth["visible_printed_meters"] == [],
        "scoped s04 rhythm/voice/inherited-meter score only; open curves, other notation fields, final app/device entry and G-A/G-B remain open",
    )

    output = {
        "schema": "d053-independent-audit/1.0",
        "slice": "after-slice27-s04-blind-rhythm-truth",
        "source_identity": SOURCE_IDENTITY,
        "truth_file_sha256": TRUTH_SHA,
        "candidate_sha256": sha(CANDIDATE),
        "report_sha256": REPORT_SHA,
        "expectation_count": len(checks),
        "expectations_pass": all(item["passed"] for item in checks),
        "passed_count": sum(1 for item in checks if item["passed"]),
        "failed": [item for item in checks if not item["passed"]],
        "acceptance_claimed": False,
        "full_field_accuracy_claim": False,
        "GA_G_B_claimed": False,
        "checks": checks,
    }
    (AFTER / "audit-rhythm-truth-slice.json").write_text(
        json.dumps(output, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": output["expectations_pass"],
        "expectation_count": output["expectation_count"],
        "passed_count": output["passed_count"],
        "failed": [item["id"] for item in output["failed"]],
    }, ensure_ascii=False, indent=2))
    if not output["expectations_pass"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
