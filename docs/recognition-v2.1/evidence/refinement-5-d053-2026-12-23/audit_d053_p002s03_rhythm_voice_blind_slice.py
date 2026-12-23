#!/usr/bin/env python3
"""Independent audit of the blind p002-s03 rhythm/voice truth and real score.

This file does not import the builder or scorer. It re-reads the frozen blind
annotation, source grayscale pixels, raw beam boxes only to localize the 16
beam stacks, truth, real candidate, saved score report, lock and worker
identity, then independently recounts fields and measures both stems on the
shared low printed notehead in each measure.
"""
from __future__ import annotations

import hashlib
import json
from collections import Counter
from fractions import Fraction
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice49"
RAW = HERE / "artifacts/after-slice45/raw-evidence"
SOURCE_IMAGE = RAW / "p002-s03.normalized.png"
RAW_ADAPTIVE = RAW / "p002-s03.raw-adaptive.json"
BLIND = AFTER / "blind-rhythm-p002-s03.json"
TRUTH = HERE / "truth-p002-s03-rhythm-voice.json"
CANDIDATE = HERE / "artifacts/after-slice47/results/p002/p002-s03.json"
REPORT = AFTER / "field-score-p002-s03-rhythm-voice.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
WORKER = HERE / "artifacts/after-slice48/lock-identity.json"
OUTPUT = AFTER / "audit-p002-s03-rhythm-voice-slice.json"

SOURCE_SHA = "2b84b92c469bf5481da87e3492addf152f34776d2915760881f5f99425a6e67f"
BLIND_SHA = "c79fd747161282a82b076073642c6bd7746d37553a5491ef40f5555091ba789e"
TRUTH_SHA = "12b3923c123b93bb27ffaea5b4d6fb0c22048b97a541f9322e854c446606c102"
CANDIDATE_SHA = "6cf6df3884b309d27dadaa193dca5735d820f4d5433885716ad63cb2b4c403e2"
REPORT_SHA = "3f4618e0be2dc4f1f07495172c2b6ab18c6668740bfef8b7a896ac23544b582c"
CROP_SHA = "23faa13c53295a250deff0d12425b7a74692be6bd9c60d16c76137c25cde2a57"
SOURCE_IDENTITY = "0cc2d174cde618913122bc27d204b948caea257757a948c0cc513896b3b2ec4f"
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
    raw = load(RAW_ADAPTIVE)
    lock = load(LOCK)
    worker = load(WORKER)

    for path, expected, identifier in [
        (SOURCE_IMAGE, SOURCE_SHA, "source_normalized_image_hash"),
        (BLIND, BLIND_SHA, "blind_annotation_hash"),
        (TRUTH, TRUTH_SHA, "fixed_truth_hash"),
        (CANDIDATE, CANDIDATE_SHA, "real_candidate_hash"),
        (REPORT, REPORT_SHA, "saved_score_report_hash"),
    ]:
        check(identifier, path.exists() and sha(path) == expected, f"sha256={sha(path) if path.exists() else 'missing'}")

    with Image.open(SOURCE_IMAGE) as image:
        original_mode = image.mode
        original_size = image.size
        gray = np.array(image.convert("L"), dtype=np.uint8)
    height, width = gray.shape
    check(
        "source_image_is_real_2380x292_grayscale_pixels",
        original_size == (2380, 292) and gray.shape == (292, 2380) and original_mode in ("L", "RGB"),
        f"format_size={original_size}, gray_shape={gray.shape}, mode={original_mode}, min={int(gray.min())}, max={int(gray.max())}",
    )

    tile_hashes = blind.get("tiles", {})
    tile_ok = len(tile_hashes) == 8 and all(
        (HERE / rel).is_file() and sha(HERE / rel) == digest for rel, digest in tile_hashes.items()
    )
    check(
        "blind_provenance_binds_image_tiles_disclaims_human_and_prediction_input",
        blind["schema"] == "recognition-rhythm-voice-blind-annotation/1.1"
        and blind["source_image_sha256"] == SOURCE_SHA
        and blind["source_image_size"] == [2380, 292]
        and blind["blind_to_recognizer_output"] is True
        and blind["human_signature_claimed"] is False
        and blind["adjudication_kind"] == "independent_ai_visual_reads_with_source_pixel_adjudication_not_human_signature"
        and blind["printed_meter_visible_in_crop"] is False
        and blind["printed_measure_number_visible_at_line_start"] == "36"
        and blind["measure_count"] == 2
        and blind["readers"] == ["blind-m1-a", "blind-m1-b", "blind-m2-a", "blind-m2-b"]
        and tile_ok,
        "4 fresh image-only readers on 8 neutral tiles; no human signature; no printed meter; no recognizer output shown",
    )
    check(
        "blind_records_one_visible_36_number_and_two_measures",
        [m["ordinal"] for m in blind["measures"]] == [1, 2]
        and [m["printed_measure_number_visible"] for m in blind["measures"]] == [True, False]
        and blind["measures"][0]["clef_visible"] is True
        and blind["measures"][1]["clef_visible"] is False
        and all(m["printed_meter_visible"] is False for m in blind["measures"]),
        "printed 36/treble clef only at line start; measure 2 has no reprinted clef/measure number; neither has printed meter",
    )

    # Preserve and audit the documented reader disagreement on beam-band count.
    reader_reports = []
    for measure in blind["measures"]:
        raw_counts = measure.get("beam_count_reader_reports", {})
        reader_reports.append(raw_counts)
        check(
            f"measure_{measure['ordinal']}_keeps_two_independent_reader_beam_counts",
            len(raw_counts) == 2
            and all(len(r["initial"]) == 8 and len(r["closeup_recheck"]) == 8 for r in raw_counts.values())
            and len(set(raw_counts)) == 2,
            f"raw reader beam-count reports preserved: {raw_counts}",
        )
    all_reported_counts = [
        value for reports in reader_reports for r in reports.values() for value in (r["initial"] + r["closeup_recheck"])
    ]
    check(
        "blind_does_not_silently_erase_beam_count_disagreement",
        len(all_reported_counts) == 64 and all(isinstance(v, int) and v >= 3 for v in all_reported_counts)
        and set(all_reported_counts) == {3, 4, 5},
        f"64 enlarged-reader counts span {sorted(set(all_reported_counts))}; truth uses the independent source-pixel adjudication below",
    )

    # Source-pixel recount of all 16 beam stacks. Raw beam boxes are used only to localize group x windows.
    beam_boxes = [r for r in raw if r.get("cls") == "beam"]
    x_intervals = sorted((float(r["xyxy"][0]), float(r["xyxy"][2])) for r in beam_boxes)
    merged: list[list[float]] = []
    for x0, x1 in x_intervals:
        if not merged or x0 > merged[-1][1] + 10.0:
            merged.append([x0, x1])
        else:
            merged[-1][1] = max(merged[-1][1], x1)
    beam_pixel_rows = []
    beam_ok = len(merged) == 16
    for ordinal, (gx0, gx1) in enumerate(merged, start=1):
        xa, xb = int(gx0) + 10, int(gx1) - 10
        gw = xb - xa
        runs: list[tuple[int, int]] = []
        in_run = False
        start = -1
        for y in range(30, 160):
            inside = int((gray[y, xa:xb] < 128).sum())
            outside = int((gray[y, 5:105] < 128).sum())
            qualifying = inside >= 0.80 * gw and outside < 20
            if qualifying and not in_run:
                start = y
                in_run = True
            elif not qualifying and in_run:
                runs.append((start, y - 1))
                in_run = False
        if in_run:
            runs.append((start, 159))
        valid = (
            len(runs) == 3
            and all(b - a + 1 >= 3 for a, b in runs)
            and all(runs[k + 1][0] - runs[k][1] - 1 >= 3 for k in range(2))
        )
        beam_ok &= valid
        beam_pixel_rows.append({
            "measure_ordinal": 1 if ordinal <= 8 else 2,
            "group_ordinal": 1 + (ordinal - 1) % 8,
            "x_window_from_raw_boxes_for_localization_only": [round(gx0, 1), round(gx1, 1)],
            "interior_x": [xa, xb],
            "dark_band_row_runs_lt128": [[a, b] for a, b in runs],
            "band_count": len(runs),
            "three_separated_continuous_bands": valid,
        })
    check(
        "source_pixels_show_exactly_three_separated_beam_bands_in_all_16_groups",
        beam_ok and len(beam_pixel_rows) == 16 and sum(r["band_count"] for r in beam_pixel_rows) == 48,
        "independently counted 16 groups x 3 contiguous dark bands; raw beam boxes used only to localize x windows; no recognizer field decides the count",
    )

    # Corroboration of printed 3: each blind measure says 8 printed 3s, raw-adaptive has 16 high-confidence tupletNum rows one in each group.
    tuplet_rows = sorted((r for r in raw if r.get("cls") == "tupletNum"), key=lambda r: float(r["xyxy"][0]))
    tuplets_per_group = []
    for gx0, gx1 in merged:
        tuplets_per_group.append(sum(1 for r in tuplet_rows if gx0 <= (float(r["xyxy"][0]) + float(r["xyxy"][2])) / 2.0 <= gx1))
    check(
        "every_group_has_printed_3_evidence_and_one_high_confidence_raw_tuplet_label",
        all(m["tuplet_digit_visible_on_every_group"] is True and m["tuplet_digit"] == 3 for m in blind["measures"])
        and len(tuplet_rows) == 16
        and all(float(r["conf"]) >= 0.5 for r in tuplet_rows)
        and tuplets_per_group == [1] * 16,
        f"4 blind readers saw printed 3 over all 8 groups per measure; raw-adaptive tupletNum count=16, min conf={min(float(r['conf']) for r in tuplet_rows):.3f}, one per group",
    )

    # Blind rhythm/voice structure for both measures.
    structure_ok = True
    for measure in blind["measures"]:
        counts = measure["beamed_upward_stem_notehead_counts_by_column"]
        lower = measure["lower_voice"]
        structure_ok &= (
            measure["group_count"] == 8
            and measure["columns_per_group"] == 3
            and measure["columns_total"] == 24
            and len(counts) == 24
            and counts[0] == 3
            and all(c == 2 for c in counts[1:])
            and sum(counts) == 49
            and measure["beamed_upward_stem_noteheads_total"] == 49
            and measure["all_beamed_upward_stem_noteheads_filled"] is True
            and measure["dots_visible"] is False
            and measure["grace_notes_visible"] is False
            and measure["rest_symbol_visible"] is False
            and lower["visible_note_count"] == 1
            and lower["aligned_onset_column_ordinal"] == 1
            and lower["notehead_filled"] is True
            and lower["same_printed_notehead_as_upper_voice_first_column_rank_3"] is True
            and lower["upward_stem_connected_to_low_notehead"] is True
            and lower["first_column_upward_beam_notehead_count_including_shared_low"] == 3
            and lower["own_downward_stem_visible"] is True
            and lower["flag_visible"] is False
            and lower["beam_on_downward_stem"] is False
            and lower["tuplet_bracket_applies_to_downward_stem"] is False
            and lower["visible_notation"] == "quarter"
            and lower["distinct_downward_stemmed_lower_voice_event"] is True
        )
    check(
        "blind_readers_agree_on_49_beamed_noteheads_and_one_shared_plain_downward_quarter_per_measure",
        structure_ok,
        "each measure: 24 columns = first 3 beamed noteheads (incl. shared low oval) + 23 dyads = 49 beamed upper events, plus one distinct downward-stem plain quarter sharing that low oval; no printed rests/dots/grace",
    )
    check(
        "blind_beam_adjudication_is_three_bands_per_group_not_recognizer_output",
        blind["beam_count_adjudication"]["result_per_group_ordinal"] == {"measure_1": [3] * 8, "measure_2": [3] * 8}
        and blind["beam_count_adjudication"]["used_recognizer_output"] is False
        and blind["no_rests_or_space_padding_was_invented_for_lower_voice"] is True,
        "truth adjudicated 3 beam bands from the frozen normalized image itself; no rest or space padding invented for the one-quarter lower voice",
    )

    # Independently reconstruct all 100 truth notes from blind structure.
    type_duration = {"quarter": Fraction(1), "32nd": Fraction(1, 12)}
    independent_notes: list[dict[str, Any]] = []
    measures_expected = []
    for measure in blind["measures"]:
        ordinal = measure["ordinal"]
        counts = measure["beamed_upward_stem_notehead_counts_by_column"]
        indices = []
        for column_ordinal in range(1, 25):
            onset = Fraction(column_ordinal - 1, 12)
            for rank in range(1, counts[column_ordinal - 1] + 1):
                duration = type_duration["32nd"]
                note = {
                    "index": len(independent_notes),
                    "measure_ordinal": ordinal,
                    "column_ordinal": column_ordinal,
                    "column_notehead_rank_in_voice": rank,
                    "voice": "1",
                    "type": "32nd",
                    "duration": str(duration.numerator) if duration.denominator == 1 else f"{duration.numerator}/{duration.denominator}",
                    "dots": 0,
                    "onset": str(onset.numerator) if onset.denominator == 1 else f"{onset.numerator}/{onset.denominator}",
                    "grace": False,
                    "tuplet": {"actual": 3, "normal": 2},
                    "beamed_upward_stem": True,
                }
                if column_ordinal == 1 and rank == 3:
                    note["shares_printed_notehead_with_lower_voice_event"] = True
                independent_notes.append(note)
                indices.append(note["index"])
        lower_duration = type_duration["quarter"]
        lower = {
            "index": len(independent_notes),
            "measure_ordinal": ordinal,
            "column_ordinal": 1,
            "column_notehead_rank_in_voice": 1,
            "voice": "2",
            "type": "quarter",
            "duration": str(lower_duration.numerator),
            "dots": 0,
            "onset": "0",
            "grace": False,
            "tuplet": None,
            "own_downward_plain_stem": True,
            "shares_printed_notehead_with_voice1_column_ordinal": 1,
            "shares_printed_notehead_with_voice1_column_notehead_rank": 3,
        }
        independent_notes.append(lower)
        indices.append(lower["index"])
        measures_expected.append({
            "measure_ordinal": ordinal,
            "printed_measure_number_visible": measure["printed_measure_number_visible"],
            "printed_meter_visible": False,
            "note_indices_in_reading_order": indices,
            "notehead_counts_by_voice": {"1": 49, "2": 1},
            "visible_duration_total_quarters_by_voice": {"1": "2", "2": "1"},
            "beamed_group_count": 8,
            "beam_count_per_group": [3] * 8,
            "columns_total_under_beamed_voice": 24,
            "shared_low_notehead_count": 1,
            "shared_low_notehead_also_voice1_column_1_rank_3": True,
            "lower_downward_stem_plain_quarter_visible": True,
            "has_visible_rest_symbols": False,
            "lower_visible_total_not_padded_to_upper_total": True,
        })
    check(
        "truth_is_strictly_rhythm_voice_only_and_keeps_pitch_meter_open",
        truth["schema"] == "recognition-rhythm-voice-truth/1.1"
        and truth["scope"] == "blind_image_adjudicated_rhythm_voice_p002_s03_only_not_pitch_not_meter_not_full_score"
        and truth["pitch_truth_adjudicated"] is False
        and truth["printed_meter_visible_in_crop"] is False
        and truth["printed_meter_adjudicated"] is False
        and truth["human_signature_claimed"] is False
        and truth["source_image_sha256"] == SOURCE_SHA
        and truth["blind_annotation_sha256"] == BLIND_SHA
        and truth["truth_note_events_total"] == 100
        and truth["truth_note_events_by_voice"] == {"1": 98, "2": 2}
        and truth["beamed_upward_stem_events_total"] == 98
        and truth["plain_downward_stem_lower_voice_events_total"] == 2
        and truth["shared_low_notehead_per_measure"] == 1
        and truth["triplet_32nd_actual_duration_quarters"] == "1/12"
        and truth["triplet_ratio"] == {"actual": 3, "normal": 2}
        and truth["no_rests_or_space_padding_was_invented_for_lower_voice"] is True
        and all("pitch" not in n for n in truth["notes"]),
        "100 truth events = 98 beamed upper 32nd-triplet members + 2 separate downward-stem voice2 quarters sharing the low notehead; pitch/printed-meter explicitly not adjudicated",
    )
    check(
        "truth_notes_are_exact_flattening_of_blind_columns_no_prediction_fill",
        truth["notes"] == independent_notes
        and [n["index"] for n in truth["notes"]] == list(range(100))
        and truth["measures"] == measures_expected,
        "all 100 truth notes and two per-measure summaries equal independent reconstruction from the blind columns",
    )

    # Candidate provenance and real shape.
    check(
        "real_candidate_metadata_matches_manifest_lock_and_worker",
        candidate["schema_version"] == "recognition.line_result/1.1"
        and candidate["system_id"] == "p002-s03"
        and candidate["crop_sha256"] == CROP_SHA
        and lock == worker
        and lock["source_sha256"] == SOURCE_IDENTITY
        and candidate["model_id"] == lock["model_id"]
        and candidate["model_version"] == lock["model_version"]
        and candidate["prompt_version"] == lock["prompt_version"],
        f"source_identity={SOURCE_IDENTITY}, weights/params unchanged; real candidate bound to lock/manifest crop {CROP_SHA[:12]}…",
    )

    actual_counts: Counter[str] = Counter()
    actual_rests = 0
    actual_notes: list[dict[str, Any]] = []
    for measure_rank, measure in enumerate(candidate["measures"]):
        for event in measure.get("events", []):
            if event.get("kind") == "note":
                actual_counts[str(event.get("voice"))] += 1
                actual_notes.append({"measure_ordinal": measure_rank + 1, **event})
            elif event.get("kind") == "rest":
                actual_rests += 1
    check(
        "real_candidate_has_98_notes_all_voice1_32nd_triplets_and_zero_voice2_or_rest",
        len(actual_notes) == 98
        and actual_rests == 0
        and dict(actual_counts) == {"1": 98}
        and all(
            e.get("type") == "32nd"
            and frac(e.get("duration")) == Fraction(1, 12)
            and e.get("tuplet") == {"actual": 3, "normal": 2}
            for e in actual_notes
        ),
        f"actual note events={len(actual_notes)}, by_voice={dict(actual_counts)}, rests={actual_rests}; all 98 fields concrete as 32nd 1/12 3:2 voice1",
    )

    # Pixel evidence: both stems on the shared low printed notehead in each measure.
    pixel_rows = []
    pixel_ok = True
    candidate_columns_by_measure = []
    for measure_rank, measure in enumerate(candidate["measures"]):
        note_events = [e for e in measure["events"] if e.get("kind") == "note"]
        groups = clusters(note_events)
        candidate_columns_by_measure.append([len(g) for g in groups])
        if len(groups) != 24 or [len(g) for g in groups] != [3] + [2] * 23:
            pixel_ok = False
            pixel_rows.append({"measure_ordinal": measure_rank + 1, "error": f"unexpected x columns: {[len(g) for g in groups]}"})
            continue
        event = max(groups[0], key=lambda e: centers(e)[1])
        x0, y0, x1, y1 = (float(v) for v in event["bbox"])
        px = (x0 * width, y0 * height, x1 * width, y1 * height)
        ix0, ix1 = int(np.floor(px[0])), int(np.ceil(px[2]))
        iy0, iy1 = int(np.floor(px[1])), int(np.ceil(px[3]))
        dark_notehead_128 = int((gray[iy0:iy1, ix0:ix1] < 128).sum())
        y_start = int(round(px[3])) - 4
        y_stop = min(height - 1, int(round(px[3])) + 85)
        x_a, x_b = ix0 - 3, ix1 + 3
        down_candidates = []
        for x in range(max(0, x_a), min(width, x_b + 1)):
            ys = np.where(gray[y_start:y_stop + 1, x] < 210)[0] + y_start
            if len(ys) == 0:
                continue
            runs = np.split(ys, np.where(np.diff(ys) > 1)[0] + 1)
            longest = max(runs, key=len)
            down_candidates.append((int(len(longest)), int(longest[0]), int(longest[-1]), int(x)))
        down_candidates.sort(reverse=True)
        if not down_candidates:
            pixel_ok = False
            pixel_rows.append({"measure_ordinal": measure_rank + 1, "error": "no downward stem pixels found"})
            continue
        run_length, run_start, run_end, x_down = down_candidates[0]
        widths = []
        for y in range(run_start + 7, max(run_start + 8, run_end - 4)):
            xs = np.where(gray[y, max(0, x_down - 20):x_down + 21] < 210)[0] + max(0, x_down - 20)
            runs = np.split(xs, np.where(np.diff(xs) > 1)[0] + 1) if len(xs) else []
            widths.append(max([len(run) for run in runs if x_down in run] or [0]))
        max_width = max(widths) if widths else 0
        below_count = int((gray[run_end + 2:run_end + 18, max(0, x_down - 12):x_down + 13] < 210).sum())

        # Upward stem from the beamed first group down to the same low printed oval.
        start_y = max(0, iy0 - 180)
        end_y = iy0 + 2
        up_candidates = []
        for x in range(max(0, ix0 - 3), min(width, ix1 + 4)):
            ys = np.where(gray[start_y:end_y + 1, x] < 210)[0] + start_y
            if len(ys) == 0:
                continue
            runs = np.split(ys, np.where(np.diff(ys) > 1)[0] + 1)
            longest = max(runs, key=len)
            up_candidates.append((int(len(longest)), int(longest[0]), int(longest[-1]), int(x)))
        up_candidates.sort(reverse=True)
        up_length, up_start, up_end, x_up = up_candidates[0]
        first_group_window = merged[measure_rank * 8]
        first_group_beam_top = min(float(r["xyxy"][1]) for r in beam_boxes if float(r["xyxy"][0]) >= first_group_window[0] - 1 and float(r["xyxy"][2]) <= first_group_window[1] + 1)
        row_ok = (
            event.get("voice") == "1"
            and event.get("type") == "32nd"
            and frac(event.get("duration")) == Fraction(1, 12)
            and frac(event.get("onset")) == 0
            and event.get("tuplet") == {"actual": 3, "normal": 2}
            and dark_notehead_128 >= 250
            and run_length >= 40
            and run_start <= iy1 + 2
            and max_width <= 4
            and below_count == 0
            and up_length >= 150
            and up_start <= first_group_beam_top + 1.5
            and up_end >= iy0 - 1
            and first_group_window[0] <= x_up <= first_group_window[1]
        )
        pixel_ok &= row_ok
        pixel_rows.append({
            "measure_ordinal": measure_rank + 1,
            "candidate_id": event["id"],
            "notehead_bbox_px": [round(v, 1) for v in px],
            "notehead_dark_pixels_lt128": dark_notehead_128,
            "downward_stem_x": x_down,
            "downward_stem_run_px": [run_start, run_end],
            "downward_stem_length_px": run_length,
            "downward_stem_body_max_width_px": max_width,
            "dark_pixels_below_down_stem_next18rows": below_count,
            "upward_stem_x": x_up,
            "upward_stem_run_px": [up_start, up_end],
            "upward_stem_length_px": up_length,
            "first_group_beam_top_px": round(first_group_beam_top, 1),
            "same_low_oval_has_both_upward_beamed_and_plain_downward_stems": row_ok,
            "actual_event_fields": {"type": event["type"], "duration": event["duration"], "onset": event["onset"], "voice": event["voice"], "tuplet": event["tuplet"]},
        })
    check(
        "two_real_low_noteheads_each_have_upward_beamed_stem_and_plain_downward_quarter_stem",
        pixel_ok and len(pixel_rows) == 2,
        "actual 2380x292 pixels: each first-column low oval has >=250 dark pixels, a >=150px upward stem joining the first beam stack, and a narrow >=40px plain downward stem with no ink below its end in 18 rows; both stems touch the same low oval",
    )

    # Independent field-by-field recount from real output; no scorer import.
    recount = {f"{field}_exact": 0 for field in NOTE_FIELDS}
    recount.update({"all_fields_exact": 0, "matched": 0, "missing": 0, "extra": 0, "missing_lower_quarter_positions": []})
    recount_columns = []
    for rank, measure in enumerate(candidate["measures"]):
        ordinal = rank + 1
        m_actual_notes = [e for e in measure["events"] if e.get("kind") == "note"]
        groups = clusters(m_actual_notes)
        recount_columns.append(len(groups))
        truth_here = [n for n in truth["notes"] if n["measure_ordinal"] == ordinal]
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
        "independent_recount_gives_98_exact_upper_and_two_missing_downward_voice2_quarters",
        recount_columns == [24, 24]
        and recount["matched"] == 98
        and recount["missing"] == 2
        and recount["extra"] == 0
        and recount["all_fields_exact"] == 98
        and all(recount[f"{field}_exact"] == 98 for field in NOTE_FIELDS)
        and recount["missing_lower_quarter_positions"] == [{"measure_ordinal": 1, "column_ordinal": 1}, {"measure_ordinal": 2, "column_ordinal": 1}],
        f"bbox-x columns={recount_columns}; all seven fields exact for 98 beamed events; exactly two missing plain downward-stem voice2 quarter events at each bar's first column; no extras",
    )

    summary = report["summary"]
    check(
        "saved_report_equals_independent_recount_denominator_100",
        report["schema"] == "recognition-rhythm-voice-score/1.1"
        and report["scope"] == "blind_image_adjudicated_rhythm_voice_for_p002_s03_only_not_full_score_not_G-A"
        and report["result_sha256"] == CANDIDATE_SHA
        and report["truth_file_sha256"] == TRUTH_SHA
        and report["blind_annotation_sha256"] == BLIND_SHA
        and summary["truth_note_events_total"] == 100
        and summary["actual_note_events_total"] == len(actual_notes) == 98
        and summary["actual_rest_events_total"] == actual_rests == 0
        and summary["matched_expected_events"] == recount["matched"] == 98
        and summary["missing_expected_events"] == recount["missing"] == 2
        and summary["extra_actual_events"] == recount["extra"] == 0
        and summary["all_adjudicated_fields_exact"] == recount["all_fields_exact"] == 98
        and summary["all_adjudicated_fields_exact_rate_of_truth"] == 0.98
        and summary["matched_expected_all_fields_exact_rate"] == 1.0
        and summary["truth_note_events_by_voice"] == {"1": 98, "2": 2}
        and summary["matched_expected_events_by_voice"] == {"1": 98, "2": 0}
        and summary["missing_expected_events_by_voice"] == {"1": 0, "2": 2}
        and all(summary[f"{field}_exact"] == recount[f"{field}_exact"] == 98 for field in NOTE_FIELDS)
        and summary["candidate_uncertainties_total"] == len(candidate.get("uncertainties", [])) == 10
        and summary["uncertainties_excluded_from_denominator"] is False,
        "report equals independent recount: 98/100=0.98 joint visible rhythm/voice exact; matched events 98/98 but two lower voice2 quarter events remain missing",
    )
    lower_truth = [n for n in truth["notes"] if n["voice"] == "2"]
    missing_saved = report["system"]["missing_expected_notes"]
    check(
        "report_names_two_expected_downward_voice2_quarters_not_rests_or_uncertainties",
        len(lower_truth) == 2
        and len(missing_saved) == 2
        and [row["truth_index"] for row in missing_saved] == [n["index"] for n in lower_truth] == [49, 99]
        and all(
            row["truth_voice"] == "2"
            and row["candidate_id"] is None
            and row["expected"]["type"] == "quarter"
            and row["expected"]["duration"] == "1"
            and row["expected"]["onset"] == "0"
            and row["failed_fields"] == ["missing_event", *NOTE_FIELDS]
            for row in missing_saved
        )
        and [row["measure_ordinal"] for row in missing_saved] == [1, 2],
        "missing lower truth indices are [49,99], one per bar at column 1; expected is voice2 quarter duration=1 onset=0, never a rest",
    )
    check(
        "same_truth_also_has_98_matching_beamed_upper_events_but_not_enough_for_acceptance",
        report["system"]["per_measure"]
        == [
            {"measure_ordinal": 1, "truth_events_total": 50, "actual_events_total": 49, "matched_expected_events": 49, "missing_expected_events": 1, "extra_actual_events": 0, "actual_note_columns_by_x": 24, "truth_note_columns_by_onset": 24},
            {"measure_ordinal": 2, "truth_events_total": 50, "actual_events_total": 49, "matched_expected_events": 49, "missing_expected_events": 1, "extra_actual_events": 0, "actual_note_columns_by_x": 24, "truth_note_columns_by_onset": 24},
        ]
        and sum(1 for n in truth["notes"] if n["voice"] == "1") == 98,
        "each measure truth 50 = 49 upper + 1 lower; actual 49 upper only; missing one per measure; 98/100 overall, not 100/100",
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

    check(
        "truth_was_frozen_before_current_output_was_read_and_product_bytes_did_not_change",
        truth["blind_to_recognizer_output"] is True
        and lock == worker
        and lock["source_sha256"] == SOURCE_IDENTITY
        and candidate["crop_sha256"] == CROP_SHA,
        "blind annotation hashed before reading real output; the 98-event candidate is current unchanged product identity; no product/weights/params edits this slice",
    )

    output = {
        "schema": "d053-independent-audit/1.1",
        "slice": "after-slice49-p002-s03-blind-rhythm-voice-truth-and-current-score",
        "source_identity": SOURCE_IDENTITY,
        "truth_file_sha256": TRUTH_SHA,
        "blind_annotation_sha256": BLIND_SHA,
        "candidate_sha256": CANDIDATE_SHA,
        "report_sha256": REPORT_SHA,
        "beam_pixel_evidence": beam_pixel_rows,
        "low_shared_note_pixel_evidence": pixel_rows,
        "independent_recount": {
            **recount,
            "columns_by_measure": recount_columns,
            "actual_note_events_by_voice": dict(actual_counts),
            "candidate_columns_notehead_counts_by_measure": candidate_columns_by_measure,
        },
        "expectation_count": len(checks),
        "expectations_pass": all(item["passed"] for item in checks),
        "passed_count": sum(1 for item in checks if item["passed"]),
        "failed": [item for item in checks if not item["passed"]],
        "acceptance_claimed": False,
        "full_field_accuracy_claim": False,
        "GA_G_B_claimed": False,
        "product_changed": False,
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
