#!/usr/bin/env python3
"""Independent audit of the p000-s02 blind-rhythm truth and partial score.

Does not import the builder or scorer.  Re-reads the printed-image annotation,
the older fixed pitch/measure truth, the new rhythm truth, the real candidate
and the saved report directly.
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
AFTER = HERE / "artifacts/after-slice25"
SOURCE_IMAGE = HERE / "artifacts/after-slice11/raw-evidence/p000-s02.normalized.png"
BLIND = AFTER / "blind-rhythm-p000-s02.json"
BASE_TRUTH = HERE / "truth-p000-fields.json"
PREVIOUS_S01_TRUTH = HERE / "truth-p000-s01-rhythm.json"
TRUTH = HERE / "truth-p000-s02-rhythm.json"
CANDIDATE = HERE / "artifacts/after-slice22/results/p000/p000-s02.json"
REPORT = AFTER / "field-score-p000-s02-rhythm.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
WORKER = HERE / "artifacts/after-slice22/logs/worker-identity.json"

SOURCE_SHA = "e826d7654de43139366f7049a773cc1dd571f5d105a113ca79f7e5463589f205"
BLIND_SHA = "10c9cf38e3b16c8f6c5407097e17cbe073b31b8a4d250409b0f7ecdc3b5c1fb5"
BASE_SHA = "e370187316a30fb23455017b4ee357b10a04f41f56181abc97e84926a329830d"
PREVIOUS_S01_SHA = "a15576e5f494c058b9caae9d8c6fc41ce50461adfa8c2f7f79fbac9dc2842f30"
TRUTH_SHA = "8a10e18a0b3ce4df25b86cffd8a2713efea794c808771065e99a234da7a6cfd1"
SOURCE_IDENTITY = "b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed"
NOTE_FIELDS = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]
PROHIBITED_TRUTH_NOTE_FIELDS = {
    "tie", "slur", "bbox", "confidence", "clef", "key", "time",
    "barline_end", "notehead", "finger_left", "finger_right", "tech",
}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


def pitch(event: dict[str, Any]) -> str:
    alter = event["alter"]
    accidental = "#" * alter if alter > 0 else "b" * (-alter)
    return f"{event['step']}{accidental}{event['octave']}"


def main() -> None:
    checks: list[dict[str, Any]] = []

    def check(identifier: str, condition: bool, detail: str) -> None:
        checks.append({"id": identifier, "passed": bool(condition), "detail": detail})

    for path, expected, identifier in [
        (SOURCE_IMAGE, SOURCE_SHA, "printed_system_image_hash"),
        (BLIND, BLIND_SHA, "blind_annotation_hash"),
        (BASE_TRUTH, BASE_SHA, "earlier_pitch_measure_truth_unchanged"),
        (PREVIOUS_S01_TRUTH, PREVIOUS_S01_SHA, "previously_fixed_s01_rhythm_truth_unchanged"),
        (TRUTH, TRUTH_SHA, "new_rhythm_truth_hash"),
    ]:
        check(identifier, path.exists() and sha(path) == expected,
              f"sha256={sha(path) if path.exists() else 'missing'}")

    blind = load(BLIND)
    base = load(BASE_TRUTH)
    previous = load(PREVIOUS_S01_TRUTH)
    truth = load(TRUTH)
    candidate = load(CANDIDATE)
    report = load(REPORT)
    lock = load(LOCK)
    worker = load(WORKER)

    check(
        "truth_provenance_binds_image_blind_and_base_truth",
        truth["schema"] == "recognition-field-truth/1.2"
        and truth["scope"] == (
            "blind_image_adjudicated_pitched_note_rhythm_voice_p000_s02_only_page_inherited_meter_context"
        )
        and truth["source_image_sha256"] == SOURCE_SHA
        and truth["blind_annotation_sha256"] == BLIND_SHA
        and truth["base_truth_file_sha256"] == BASE_SHA
        and truth["previous_s01_rhythm_truth_file_sha256"] == PREVIOUS_S01_SHA
        and blind["source_image_sha256"] == SOURCE_SHA
        and truth["human_signature_claimed"] is False
        and truth["adjudication_kind"] == "separate_blind_visual_read_from_printed_image_only",
        "source image, blind annotation, base truth and prior s01 truth are hash-bound; not a human signature",
    )
    check(
        "meter_is_explicitly_page_inherited_not_claimed_visible_in_crop",
        truth["meter_visible_in_crop"] is False
        and blind["meter"] == {
            "numerator": None, "denominator": None, "visible_in_crop": False,
        }
        and truth["page_meter_context"] == previous["printed_meter"] == {"beats": 2, "beat_type": 4}
        and truth["page_meter_context_source"] == (
            "independently blind-read printed 2/4 time signature in p000-s01; "
            "not visible in the p000-s02 crop"
        ),
        "2/4 is inherited from previously fixed s01; this crop's blind meter is explicitly null/not visible",
    )
    check(
        "blind_annotation_has_no_prediction_or_other_system_material",
        set(blind) == {
            "source_image_sha256", "measure_count", "meter", "measures",
        }
        and blind["measure_count"] == 3
        and blind["meter"] == {
            "numerator": None, "denominator": None, "visible_in_crop": False,
        }
        and [m["ordinal"] for m in blind["measures"]] == [1, 2, 3]
        and all(set(m) == {"ordinal", "notes", "rests", "total_duration", "uncertainty"}
                for m in blind["measures"])
        and all(m["rests"] == [] for m in blind["measures"])
        and all(set(n) == {
            "global_index", *NOTE_FIELDS,
        } for m in blind["measures"] for n in m["notes"]),
        "blind file contains only image meter and marked rhythm values, no candidate ids/pitches/metrics",
    )

    base_system = next(s for s in base["systems"] if s["system_id"] == "p000-s02")
    system = truth["systems"][0]
    truth_notes = system["notes"]
    check(
        "truth_covers_exactly_34_s02_notes_and_keeps_other_systems_open",
        truth["adjudicated_systems"] == ["p000-s02"]
        and truth["previously_adjudicated_rhythm_system_ids"] == ["p000-s01"]
        and truth["rhythm_not_adjudicated_system_ids"] == [
            "p000-s03", "p000-s04",
        ]
        and len(truth["systems"]) == 1
        and system["system_id"] == "p000-s02"
        and len(truth_notes) == 34
        and [n["index"] for n in truth_notes] == list(range(34))
        and all(set(n) == {"index", "pitch", "printed_measure", *NOTE_FIELDS}
                for n in truth_notes)
        and not any(
            PROHIBITED_TRUTH_NOTE_FIELDS & set(n) for n in truth_notes
        ),
        "one system / 34 notes; s01 already fixed separately; s03-s04 remain outside",
    )
    check(
        "truth_pitch_order_and_printed_measure_are_copied_from_fixed_base",
        [n["pitch"] for n in truth_notes] == [n["pitch"] for n in base_system["notes"]]
        and [n["printed_measure"] for n in truth_notes]
        == [n["printed_measure"] for n in base_system["notes"]]
        and system["printed_measures"] == base_system["printed_measures"] == ["4", "5", "6"],
        "all 34 pitch tokens and printed measures match the earlier fixed truth exactly",
    )

    independent_notes = []
    arithmetic_ok = True
    for measure in blind["measures"]:
        onset = Fraction(0)
        for item in measure["notes"]:
            duration = Fraction(item["duration"])
            type_duration = {
                "eighth": Fraction(1, 2),
                "16th": Fraction(1, 4),
                "32nd": Fraction(1, 8),
            }[item["type"]]
            arithmetic_ok &= (
                duration == type_duration
                and Fraction(item["onset"]) == onset
                and item["dots"] == 0
                and item["grace"] is False
                and item["tuplet"] is None
                and item["voice"] == "1"
            )
            onset += duration
            independent_notes.append(item)
        arithmetic_ok &= (
            onset == Fraction(2)
            and measure["total_duration"] == "2"
            and measure["uncertainty"] == []
        )
    check(
        "blind_rhythm_arithmetic_is_self_consistent",
        arithmetic_ok
        and len(independent_notes) == 34
        and Counter(item["type"] for item in independent_notes) == {
            "32nd": 28, "eighth": 4, "16th": 2,
        }
        and all(m["total_duration"] == "2" for m in blind["measures"]),
        "28 32nds + 4 eighths + 2 sixteenths; every bar sums independently to 2 quarter units",
    )
    check(
        "truth_rhythm_values_come_from_blind_file_not_candidate",
        all(
            n[field] == blind_note[field]
            for n, blind_note in zip(truth_notes, independent_notes, strict=True)
            for field in NOTE_FIELDS
        ),
        "all 34 x 7 truth rhythm values equal the frozen blind image read",
    )

    check(
        "candidate_is_real_current_identity_result",
        candidate["schema_version"] == "recognition.line_result/1.1"
        and candidate["system_id"] == "p000-s02"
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
        and report["result_file"] == "p000-s02.json"
        and report["system"]["system_id"] == "p000-s02",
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
        "tuplet_exact": 0, "all_rhythm_fields_exact": 0,
        "pitch_exact": 0, "measure_exact": 0,
    }
    exact_sequence = len(actual_notes) == len(truth_notes) == 34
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
            independent_counts["all_rhythm_fields_exact"] += int(all_ok)
    check(
        "independent_recount_covers_all_34_notes_without_exclusion",
        exact_sequence and len(rests) == 0 and len(candidate["uncertainties"]) == 2,
        f"candidate_notes={len(actual_notes)} candidate_rests={len(rests)} "
        f"uncertainties={len(candidate['uncertainties'])}",
    )
    check(
        "independent_pitch_and_measure_identity_34_exact",
        independent_counts["pitch_exact"] == 34
        and independent_counts["measure_exact"] == 34,
        f"pitch_exact={independent_counts['pitch_exact']}/34 "
        f"measure_exact={independent_counts['measure_exact']}/34",
    )
    check(
        "independent_type_duration_dots_exact_34_each",
        all(independent_counts[f"{field}_exact"] == 34
            for field in ["type", "duration", "dots"]),
        " / ".join(f"{field}={independent_counts[f'{field}_exact']}/34"
                   for field in ["type", "duration", "dots"]),
    )
    check(
        "independent_onset_voice_grace_tuplet_exact_34_each",
        all(independent_counts[f"{field}_exact"] == 34
            for field in ["onset", "voice", "grace", "tuplet"]),
        " / ".join(f"{field}={independent_counts[f'{field}_exact']}/34"
                   for field in ["onset", "voice", "grace", "tuplet"]),
    )
    check(
        "independent_all_seven_rhythm_fields_jointly_exact_34",
        independent_counts["all_rhythm_fields_exact"] == 34,
        "34/34 notes simultaneously correct on type,duration,dots,onset,voice,grace,tuplet",
    )

    summary = report["summary"]
    check(
        "saved_summary_matches_independent_recount",
        all(summary[f"{field}_exact"] == independent_counts[f"{field}_exact"]
            for field in NOTE_FIELDS)
        and summary["all_adjudicated_note_fields_exact"]
        == independent_counts["all_rhythm_fields_exact"]
        and summary["truth_notes_total"] == 34
        and summary["candidate_note_events_total"] == 34
        and summary["candidate_rest_events_total"] == 0
        and summary["truth_visible_rest_events_total"] == 0
        and summary["candidate_uncertainties_total"] == 2
        and summary["scoring_complete_for_adjudicated_fields"] is True,
        "report counts exactly equal the direct independent 34-note recount",
    )
    check(
        "meter_and_no_rest_are_exact",
        summary["page_meter_context_exact"] is True
        and summary["visible_rest_absence_exact"] is True
        and candidate["time"] == {"beats": 2, "beat_type": 4}
        and rests == [],
        "page-inherited 2/4 context and absent visible rests both match; this is not a claimed visible time signature",
    )
    check(
        "score_does_not_claim_full_score_G-A_or_acceptance",
        report["schema"] == "recognition-field-score/1.1"
        and report["scope"] == (
            "blind_image_adjudicated_rhythm_fields_for_p000_s02_only_not_full_score_not_G-A"
        )
        and report["acceptance_claimed"] is False
        and report["full_field_accuracy_claim"] is False
        and report["GA_G_B_claimed"] is False
        and summary["acceptance_claimed"] is False
        and summary["full_field_accuracy_claim"] is False
        and summary["GA_G_B_claimed"] is False
        and report["previously_adjudicated_rhythm_system_ids"] == ["p000-s01"]
        and report["unadjudicated_rhythm_system_ids"] == [
            "p000-s03", "p000-s04",
        ],
        "single-system, seven-field blind-image score only; s01 was fixed separately and s03-s04 plus G-A/G-B remain open",
    )

    output = {
        "schema": "d053-independent-audit/1.0",
        "slice": "after-slice25-s02-blind-rhythm-truth",
        "source_identity": SOURCE_IDENTITY,
        "truth_file_sha256": TRUTH_SHA,
        "candidate_sha256": sha(CANDIDATE),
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
