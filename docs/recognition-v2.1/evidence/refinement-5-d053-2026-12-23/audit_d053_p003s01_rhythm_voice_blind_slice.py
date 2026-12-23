#!/usr/bin/env python3
"""Independent audit of the blind p003-s01 rhythm/voice truth and score.

This file does not import the builder or scorer. It re-reads the frozen blind
annotation, source image, truth, real candidate, real lock/worker identity and
saved report, then independently recounts fields and measures the two printed
stems on the shared low notehead in the actual grayscale pixels.
"""
from __future__ import annotations

import hashlib
import json
from fractions import Fraction
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice43"
SOURCE_IMAGE = HERE / "artifacts/after-slice42/raw-evidence/p003-s01.normalized.png"
BLIND = AFTER / "blind-rhythm-p003-s01.json"
TRUTH = HERE / "truth-p003-s01-rhythm-voice.json"
CANDIDATE = HERE / "artifacts/after-slice42/results/p003/p003-s01.json"
REPORT = AFTER / "field-score-p003-s01-rhythm-voice.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
WORKER = HERE / "artifacts/after-slice42/lock-identity.json"
OUTPUT = AFTER / "audit-p003-s01-rhythm-voice-slice.json"

SOURCE_SHA = "4df665f03abd598986b1e7c3e999df5df2bd1d46029e67638a756e93e9080985"
BLIND_SHA = "9e8daf9ce87f5a274044ab7987a07152ca62c9b89772088add1dd4639e42ea2d"
TRUTH_SHA = "fc3d70d5c67e68a5c51526b9e37e271237c7934a39ef40fc0dfe84aefa4b4703"
CANDIDATE_SHA = "865a59a49a0042473f54c9c7d78834acffbd0d93cd9746d0c5fb9f387ab0281f"
SOURCE_IDENTITY = "32cb4dac811dc846cda3bc3da460620340411308e9c3dc727a65b4a474d2ce4d"
NOTE_FIELDS = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


def frac(value: Any) -> Fraction | None:
    if not isinstance(value, str) or not value:
        return None
    try:
        return Fraction(value)
    except (ValueError, ZeroDivisionError):
        return None


def field_equal(expected: dict[str, Any], actual: dict[str, Any], field: str) -> bool:
    left = expected.get(field)
    right = actual.get(field)
    if field in ("duration", "onset"):
        return frac(left) is not None and frac(left) == frac(right)
    if field == "dots":
        return type(left) is int and type(right) is int and left == right
    if field == "grace":
        return type(left) is bool and type(right) is bool and left == right
    return left == right


def centers(event: dict[str, Any]) -> tuple[float, float]:
    x0, y0, x1, y1 = event["bbox"]
    return (float(x0) + float(x1)) / 2.0, (float(y0) + float(y1)) / 2.0


def clusters(event_list: list[dict[str, Any]]) -> list[list[dict[str, Any]]]:
    ordered = sorted(
        ({"event": e, "x": centers(e)[0], "y": centers(e)[1], "id": str(e.get("id", ""))} for e in event_list),
        key=lambda q: (q["x"], q["y"], q["id"]),
    )
    groups: list[dict[str, Any]] = []
    for row in ordered:
        if not groups or row["x"] - groups[-1]["x_ref"] > 0.004:
            groups.append({"x_ref": row["x"], "rows": []})
        groups[-1]["rows"].append(row)
    return [[row["event"] for row in sorted(group["rows"], key=lambda q: (q["y"], q["id"]))] for group in groups]


def main() -> None:
    checks: list[dict[str, Any]] = []

    def check(identifier: str, passed: bool, detail: str) -> None:
        checks.append({"id": identifier, "passed": bool(passed), "detail": detail})

    blind = load(BLIND)
    truth = load(TRUTH)
    candidate = load(CANDIDATE)
    report = load(REPORT)
    lock = load(LOCK)
    worker = load(WORKER)

    for path, expected, identifier in [
        (SOURCE_IMAGE, SOURCE_SHA, "source_normalized_image_hash"),
        (BLIND, BLIND_SHA, "blind_annotation_hash"),
        (TRUTH, TRUTH_SHA, "fixed_truth_hash"),
        (CANDIDATE, CANDIDATE_SHA, "real_candidate_hash"),
    ]:
        check(identifier, path.exists() and sha(path) == expected, f"sha256={sha(path) if path.exists() else 'missing'}")

    with Image.open(SOURCE_IMAGE) as image:
        original_mode = image.mode
        original_size = image.size
        gray = np.array(image.convert("L"), dtype=np.uint8)
    height, width = gray.shape
    check(
        "source_image_is_real_2380x340_grayscale_pixels",
        original_size == (2380, 340) and gray.shape == (340, 2380) and original_mode in ("L", "RGB"),
        f"format_size={original_size}, gray_shape={gray.shape}, original_mode={original_mode}, min={int(gray.min())}, max={int(gray.max())}",
    )

    check(
        "blind_provenance_binds_image_and_disclaims_human_or_prediction_input",
        blind["schema"] == "recognition-rhythm-voice-blind-annotation/1.0"
        and blind["source_image_sha256"] == SOURCE_SHA
        and blind["source_image_size"] == [2380, 340]
        and blind["blind_to_recognizer_output"] is True
        and blind["human_signature_claimed"] is False
        and blind["adjudication_kind"] == "fresh_reader_visual_read_from_printed_image_only"
        and blind["printed_meter_visible_in_crop"] is False
        and blind["printed_measure_number_visible_at_line_start"] == "10"
        and blind["notation_modifiers_visible"] == {"dots": False, "grace": False, "tuplet_numbers": False, "rest_symbols": False}
        and len(blind["readers"]) == 2
        and len({r["name"] for r in blind["readers"]}) == 2,
        "two fresh readers on neutral 2x crops; no human signature, no printed meter in crop, modifiers explicitly absent",
    )
    check(
        "blind_readers_cover_four_measures_with_four_distinct_image_hashes",
        [m["ordinal"] for m in blind["measures"]] == [1, 2, 3, 4]
        and sum(len(r["image_sha256"]) for r in blind["readers"]) == 4
        and len({h for r in blind["readers"] for h in r["image_sha256"]}) == 4
        and all(isinstance(m["shared_notehead_evidence"], str) and m["shared_notehead_evidence"] for m in blind["measures"]),
        "AB readers cover measures 1-2 and CD readers cover measures 3-4; each bar carries shared-notehead evidence",
    )

    type_duration = {"quarter": Fraction(1), "eighth": Fraction(1, 2), "16th": Fraction(1, 4), "32nd": Fraction(1, 8)}
    independent_blind_notes: list[dict[str, Any]] = []
    arithmetic_ok = True
    upper_counts: list[int] = []
    lower_counts: list[int] = []
    for measure in blind["measures"]:
        ordinal = measure["ordinal"]
        for voice, key in [("1", "upper_columns"), ("2", "lower_columns")]:
            expected_onset = Fraction(0)
            total = Fraction(0)
            for column_rank, column in enumerate(measure[key], start=1):
                duration = Fraction(column["duration_quarters"])
                arithmetic_ok &= (
                    column["column"] == column_rank
                    and duration == type_duration[column["type"]]
                    and Fraction(column["onset_quarters"]) == expected_onset
                    and isinstance(column["noteheads"], int)
                    and not isinstance(column["noteheads"], bool)
                    and column["noteheads"] >= 1
                )
                for rank in range(1, column["noteheads"] + 1):
                    independent_blind_notes.append({
                        "measure_ordinal": ordinal,
                        "column_ordinal": column_rank,
                        "column_notehead_rank_in_voice": rank,
                        "voice": voice,
                        "type": column["type"],
                        "duration": str(duration.numerator) if duration.denominator == 1 else f"{duration.numerator}/{duration.denominator}",
                        "dots": 0,
                        "onset": str(expected_onset.numerator) if expected_onset.denominator == 1 else f"{expected_onset.numerator}/{expected_onset.denominator}",
                        "grace": False,
                        "tuplet": None,
                    })
                expected_onset += duration
                total += duration
            total_key = "upper_visible_total_quarters" if voice == "1" else "lower_visible_total_quarters"
            arithmetic_ok &= total == Fraction(measure[total_key]) and total == (Fraction(2) if voice == "1" else Fraction(1))
        upper_counts.append(sum(c["noteheads"] for c in measure["upper_columns"]))
        lower_counts.append(sum(c["noteheads"] for c in measure["lower_columns"]))
        arithmetic_ok &= (
            measure["lower_columns"] == [{"column": 1, "onset_quarters": "0", "type": "quarter", "duration_quarters": "1", "noteheads": 1, "shares_printed_notehead_with_upper_column": 1}]
            and measure["upper_columns"][0]["column"] == 1
            and measure["upper_columns"][0]["type"] == "16th"
            and measure["upper_columns"][0]["noteheads"] == 1
        )
    check(
        "blind_rhythm_arithmetic_is_self_consistent_without_padding_lower_voice",
        arithmetic_ok and upper_counts == [12, 11, 12, 12] and lower_counts == [1, 1, 1, 1] and len(independent_blind_notes) == 51,
        f"upper noteheads per bar={upper_counts}, lower={lower_counts}; upper visible totals all 2, lower visible totals all 1 quarter; no rest padding invented",
    )
    check(
        "each_bar_explicitly_reports_shared_note_has_upper_16th_and_lower_quarter",
        all(
            ("upward" in m["shared_notehead_evidence"].lower() or "up upward" in m["shared_notehead_evidence"].lower())
            and "downward" in m["shared_notehead_evidence"].lower()
            and m["upper_columns"][0]["type"] == "16th"
            and m["lower_columns"][0]["type"] == "quarter"
            for m in blind["measures"]
        ),
        "all four blind measure records name two stems; first-column types are upper 16th and lower quarter",
    )

    truth_notes = truth["notes"]
    check(
        "truth_is_strictly_rhythm_voice_only_and_keeps_pitch_meter_open",
        truth["schema"] == "recognition-rhythm-voice-truth/1.0"
        and truth["scope"] == "blind_image_adjudicated_rhythm_voice_p003_s01_only_not_pitch_not_meter_not_full_score"
        and truth["pitch_truth_adjudicated"] is False
        and truth["printed_meter_visible_in_crop"] is False
        and truth["printed_meter_adjudicated"] is False
        and truth["human_signature_claimed"] is False
        and truth["source_image_sha256"] == SOURCE_SHA
        and truth["blind_annotation_sha256"] == BLIND_SHA
        and truth["truth_note_events_total"] == 51
        and truth["truth_note_events_by_voice"] == {"1": 47, "2": 4}
        and truth["upper_visible_duration_total_quarters"] == "2"
        and truth["lower_visible_duration_total_quarters"] == "1"
        and truth["lower_voice_visible_quarter_shares_notehead_with_upper_16th"] is True
        and truth["no_rests_or_space_padding_was_invented_for_lower_voice"] is True
        and all("pitch" not in n for n in truth_notes),
        "51 visible events = 47 upper + 4 lower shared quarters; pitch/printed-meter explicitly not adjudicated",
    )
    recomputed_truth = []
    for index, note in enumerate(truth_notes):
        recomputed_truth.append({"index": index, **independent_blind_notes[index]})
    check(
        "truth_notes_are_exact_flattening_of_blind_columns",
        [n["index"] for n in truth_notes] == list(range(51))
        and truth_notes == recomputed_truth
        and [m["measure_ordinal"] for m in truth["measures"]] == [1, 2, 3, 4]
        and truth["measures"][0]["notehead_counts_by_voice"] == {"1": 12, "2": 1}
        and truth["measures"][1]["notehead_counts_by_voice"] == {"1": 11, "2": 1}
        and truth["measures"][2]["notehead_counts_by_voice"] == {"1": 12, "2": 1}
        and truth["measures"][3]["notehead_counts_by_voice"] == {"1": 12, "2": 1},
        "truth has no derived values beyond frozen blind annotation; per-bar voice counts mirror the image columns",
    )

    check(
        "candidate_model_metadata_equal_lock_and_worker_identity",
        candidate["schema_version"] == "recognition.line_result/1.1"
        and candidate["system_id"] == "p003-s01"
        and candidate["crop_sha256"] == "3a1edf6cbb07efb76e3d7f5dcdc6fc24dc6887bdcc08baba777f134635388089"
        and lock == worker
        and lock["source_sha256"] == SOURCE_IDENTITY
        and lock["weights_sha256"] == worker["weights_sha256"]
        and lock["params_hash"] == worker["params_hash"]
        and candidate["model_id"] == lock["model_id"]
        and candidate["model_version"] == lock["model_version"]
        and candidate["prompt_version"] == lock["prompt_version"],
        f"source_identity={SOURCE_IDENTITY}; real p003-s01 crop and model metadata match the manifest/lock/archived worker identity",
    )

    pixel_rows = []
    pixel_ok = True
    for measure_rank, measure in enumerate(candidate["measures"]):
        a3 = [e for e in measure["events"] if e.get("kind") == "note" and e.get("step") == "A" and e.get("alter") == 0 and e.get("octave") == 3]
        if len(a3) != 1:
            pixel_ok = False
            pixel_rows.append({"measure_ordinal": measure_rank + 1, "error": f"expected one A3 notehead, got {len(a3)}"})
            continue
        event = a3[0]
        x0, y0, x1, y1 = (float(v) for v in event["bbox"])
        px = (x0 * width, y0 * height, x1 * width, y1 * height)
        ix0, ix1 = int(np.floor(px[0])), int(np.ceil(px[2]))
        iy0, iy1 = int(np.floor(px[1])), int(np.ceil(px[3]))
        dark_notehead = int((gray[iy0:iy1, ix0:ix1] < 128).sum())
        y_start = int(round(px[3])) - 4
        y_stop = min(height - 1, int(round(px[3])) + 85)
        x_a, x_b = ix0 - 3, ix1 + 3
        candidates = []
        for x in range(max(0, x_a), min(width, x_b + 1)):
            ys = np.where(gray[y_start:y_stop + 1, x] < 210)[0] + y_start
            if len(ys) == 0:
                continue
            runs = np.split(ys, np.where(np.diff(ys) > 1)[0] + 1)
            longest = max(runs, key=len)
            candidates.append((int(len(longest)), int(longest[0]), int(longest[-1]), int(x)))
        candidates.sort(reverse=True)
        if not candidates:
            pixel_ok = False
            pixel_rows.append({"measure_ordinal": measure_rank + 1, "error": "no downward stem pixels found"})
            continue
        run_length, run_start, run_end, x_down = candidates[0]
        widths = []
        for y in range(run_start + 7, max(run_start + 8, run_end - 4)):
            xs = np.where(gray[y, max(0, x_down - 20):x_down + 21] < 210)[0] + max(0, x_down - 20)
            runs = np.split(xs, np.where(np.diff(xs) > 1)[0] + 1) if len(xs) else []
            widths.append(max([len(run) for run in runs if x_down in run] or [0]))
        max_width = max(widths) if widths else 0
        below_count = int((gray[run_end + 2:run_end + 18, max(0, x_down - 12):x_down + 13] < 210).sum())
        row_ok = (
            run_length >= 40
            and run_start <= iy1 + 2
            and dark_notehead >= 200
            and max_width <= 6
            and below_count == 0
            and event.get("voice") == "1"
            and event.get("type") == "16th"
            and frac(event.get("duration")) == Fraction(1, 4)
            and frac(event.get("onset")) == 0
        )
        pixel_ok &= row_ok
        pixel_rows.append({
            "measure_ordinal": measure_rank + 1,
            "candidate_id": event["id"],
            "notehead_bbox_px": [round(v, 1) for v in px],
            "notehead_dark_pixels_lt128": dark_notehead,
            "downward_stem_x": x_down,
            "downward_stem_run_px": [run_start, run_end],
            "downward_stem_length_px": run_length,
            "stem_body_max_width_px": max_width,
            "dark_pixels_below_stem_next18rows": below_count,
            "upper_candidate_fields": {"type": event["type"], "duration": event["duration"], "onset": event["onset"], "voice": event["voice"]},
            "means_plain_downward_joint_with_down_stem_no_flag_threshold210": row_ok,
        })
    check(
        "four_real_low_A3_noteheads_each_print_plain_downward_stem_without_flag",
        pixel_ok and len(pixel_rows) == 4 and all(r.get("downward_stem_length_px", 0) >= 40 for r in pixel_rows),
        "actual 2380x340 grayscale pixels: each low A3 black notehead has a downward run >=40px at <210, stem body narrow and no dark ink below its end in next 18 rows; no flag/beam on that stem",
    )

    actual_counts = {"1": 0, "2": 0}
    actual_notes: list[dict[str, Any]] = []
    actual_rests = 0
    for measure_rank, measure in enumerate(candidate["measures"]):
        events = measure.get("events", [])
        for event in events:
            if event.get("kind") == "note":
                voice = str(event.get("voice"))
                actual_counts[voice] = actual_counts.get(voice, 0) + 1
                actual_notes.append({"measure_ordinal": measure_rank + 1, **event})
            elif event.get("kind") == "rest":
                actual_rests += 1
    check(
        "real_candidate_has_47_notes_all_voice1_and_zero_rests",
        len(actual_notes) == 47 and actual_rests == 0 and actual_counts == {"1": 47, "2": 0},
        f"actual note events={len(actual_notes)}, by_voice={actual_counts}, rests={actual_rests}",
    )

    recount = {f"{field}_exact": 0 for field in NOTE_FIELDS}
    recount.update({"all_fields_exact": 0, "matched": 0, "missing": 0, "extra": 0, "missing_lower_quarter_positions": []})
    recount_columns: list[int] = []
    for rank, measure in enumerate(candidate["measures"]):
        ordinal = rank + 1
        m_actual_notes = [e for e in measure["events"] if e.get("kind") == "note"]
        groups = clusters(m_actual_notes)
        recount_columns.append(len(groups))
        truth_here = [n for n in truth_notes if n["measure_ordinal"] == ordinal]
        exp_by_column: dict[int, dict[str, list[dict[str, Any]]]] = {}
        for note in truth_here:
            exp_by_column.setdefault(note["column_ordinal"], {}).setdefault(note["voice"], []).append(note)
        for column_rank in range(max(len(groups), len(exp_by_column))):
            group = groups[column_rank] if column_rank < len(groups) else []
            expected_voices = exp_by_column.get(column_rank + 1, {}) if column_rank < len(exp_by_column) else {}
            used: set[int] = set()
            for voice in ("1", "2"):
                actual_voice = [(i, e) for i, e in enumerate(group) if str(e.get("voice")) == voice]
                expected_voice = expected_voices.get(voice, [])
                pair_count = min(len(actual_voice), len(expected_voice))
                for i in range(pair_count):
                    exp, (ai, act) = expected_voice[i], actual_voice[i]
                    used.add(ai)
                    recount["matched"] += 1
                    ok_all = True
                    for field in NOTE_FIELDS:
                        if field_equal(exp, act, field):
                            recount[f"{field}_exact"] += 1
                        else:
                            ok_all = False
                    recount["all_fields_exact"] += int(ok_all)
                for _ in expected_voice[pair_count:]:
                    recount["missing"] += 1
                    if voice == "2":
                        recount["missing_lower_quarter_positions"].append({"measure_ordinal": ordinal, "column_ordinal": column_rank + 1})
            recount["extra"] += len(group) - len(used)
    check(
        "independent_recount_from_real_output_gives_47_exact_upper_and_4_missing_lower",
        recount_columns == [9, 8, 9, 8]
        and recount["matched"] == 47
        and recount["missing"] == 4
        and recount["extra"] == 0
        and recount["all_fields_exact"] == 47
        and all(recount[f"{field}_exact"] == 47 for field in NOTE_FIELDS)
        and recount["missing_lower_quarter_positions"] == [{"measure_ordinal": m, "column_ordinal": 1} for m in (1, 2, 3, 4)],
        f"bbox-x columns={recount_columns}; all seven upper fields exact for 47; exactly four missing lower quarter events at each bar first column; no extras",
    )

    summary = report["summary"]
    check(
        "saved_report_equals_independent_recount_denominator_51",
        report["schema"] == "recognition-rhythm-voice-score/1.0"
        and report["scope"] == "blind_image_adjudicated_rhythm_voice_for_p003_s01_only_not_full_score_not_G-A"
        and report["result_sha256"] == CANDIDATE_SHA
        and report["truth_file_sha256"] == TRUTH_SHA
        and report["blind_annotation_sha256"] == BLIND_SHA
        and summary["truth_note_events_total"] == 51
        and summary["actual_note_events_total"] == len(actual_notes) == 47
        and summary["actual_rest_events_total"] == actual_rests == 0
        and summary["matched_expected_events"] == recount["matched"] == 47
        and summary["missing_expected_events"] == recount["missing"] == 4
        and summary["extra_actual_events"] == recount["extra"] == 0
        and summary["all_adjudicated_fields_exact"] == recount["all_fields_exact"] == 47
        and summary["all_adjudicated_fields_exact_rate_of_truth"] == 0.921569
        and summary["truth_note_events_by_voice"] == {"1": 47, "2": 4}
        and summary["matched_expected_events_by_voice"] == {"1": 47, "2": 0}
        and summary["missing_expected_events_by_voice"] == {"1": 0, "2": 4}
        and all(summary[f"{field}_exact"] == recount[f"{field}_exact"] == 47 for field in NOTE_FIELDS)
        and summary["candidate_uncertainties_total"] == len(candidate.get("uncertainties", [])) == 2
        and summary["uncertainties_excluded_from_denominator"] is False,
        "report counts/report hashes equal independent recount; 47/51 joint visible rhythm/voice exact = 0.921569, not ok to call 47/47 complete",
    )
    lower_truth = [n for n in truth_notes if n["voice"] == "2"]
    missing_saved = report["system"]["missing_expected_notes"]
    check(
        "report_names_the_four_expected_lower_quarter_events_not_as_uncertainty_or_rest",
        len(lower_truth) == 4
        and len(missing_saved) == 4
        and [row["truth_index"] for row in missing_saved] == [n["index"] for n in lower_truth]
        and all(row["truth_voice"] == "2" and row["candidate_id"] is None and row["expected"]["type"] == "quarter" and row["expected"]["duration"] == "1" and row["expected"]["onset"] == "0" and row["failed_fields"] == ["missing_event", *NOTE_FIELDS] for row in missing_saved)
        and [row["measure_ordinal"] for row in missing_saved] == [1, 2, 3, 4]
        and all(row["truth_index"] in {12, 24, 37, 50} for row in missing_saved),
        f"missing lower truth indices={[n['index'] for n in lower_truth]}; all expected quarter/duration=1/onset=0/voice2",
    )
    check(
        "report_does_not_claim_full_pitch_meter_or_G-A_G-B_acceptance",
        report["full_field_accuracy_claim"] is False
        and report["GA_G_B_claimed"] is False
        and report["acceptance_claimed"] is False
        and summary["acceptance_claimed"] is False
        and summary["full_field_accuracy_claim"] is False
        and summary["printed_meter_adjudicated"] is False
        and summary["pitch_truth_adjudicated"] is False
        and truth["printed_meter_visible_in_crop"] is False
        and truth["printed_meter_adjudicated"] is False,
        "partial visible rhythm/voice score only; no pitch truth, no printed meter claim, no G-A/G-B or acceptance claim",
    )

    output = {
        "schema": "d053-independent-audit/1.0",
        "slice": "after-slice43-p003-s01-blind-rhythm-voice-truth",
        "source_identity": SOURCE_IDENTITY,
        "truth_file_sha256": TRUTH_SHA,
        "blind_annotation_sha256": BLIND_SHA,
        "candidate_sha256": CANDIDATE_SHA,
        "pixel_evidence": pixel_rows,
        "independent_recount": {**recount, "columns_by_measure": recount_columns, "actual_note_events_by_voice": actual_counts},
        "expectation_count": len(checks),
        "expectations_pass": all(item["passed"] for item in checks),
        "passed_count": sum(1 for item in checks if item["passed"]),
        "failed": [item for item in checks if not item["passed"]],
        "acceptance_claimed": False,
        "full_field_accuracy_claim": False,
        "GA_G_B_claimed": False,
        "checks": checks,
    }
    OUTPUT.write_text(json.dumps(output, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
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
