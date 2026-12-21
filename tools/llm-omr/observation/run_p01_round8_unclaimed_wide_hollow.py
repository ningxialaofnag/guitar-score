#!/usr/bin/env python3
"""R213 p01 round 8: admit unclaimed high-confidence wide hollow heads.

Round 5's v2 detector already found the two printed hollow chord heads in
m11, but the initial model responses omitted them and the later local looks
did not recover a usable report.  This zero-call replay reads the untouched
page pixels, marks candidates already claimed by any model report, and admits
only unclaimed hollow candidates passing the strict wide-head signature in
``is_candidate_only_wide_hollow``.  Classification never reads truth; scoring
is performed only after the admission set is frozen.  Existing notes and all
other measures remain unchanged.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import (
    MAX_POSITION_RESIDUAL,
    SAFE_MAX_STAFF_POSITION,
    SAFE_MIN_STAFF_POSITION,
    is_candidate_only_wide_hollow,
    shape_candidates,
)
from pitch_rules import convert_snapped_notes
from run_p01 import KEY_FIFTHS, P01_LAYOUT, sha256_file, truth_by_measure
from run_p01_round2 import physical_truth_by_measure, score
from run_p01_round3 import summarize


def candidate_note(candidate: dict[str, Any]) -> dict[str, Any]:
    """Build a measured but not yet pitch-converted note from a shape only."""
    return {
        "raw": None,
        "kind_reported": None,
        "accidental": "none",
        "uncertain": False,
        "doubt": "",
        "kind_source": "shape_only_v2_candidate_only_wide_hollow",
        "view": None,
        "candidate_id": candidate["id"],
        "cx": float(candidate["cx"]),
        "cy": float(candidate["cy"]),
        "kind": "hollow",
        "matched_cost": None,
        "measurement": {
            "method": f"v2_{candidate['shape_source']}_hollow_candidate_only",
            "shape_source": candidate["shape_source"],
            "peak_distance": None,
            "ellipse_rms": candidate.get("ellipse_rms"),
            "core_w": None,
            "core_h": None,
            "core_area": None,
            "measured_w": candidate.get("w"),
            "measured_h": candidate.get("h"),
            "measured_area": candidate.get("area"),
        },
        "admission": "candidate_only_high_confidence_wide_hollow",
    }


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r7",
    )
    parser.add_argument(
        "--preprocess-dir",
        type=Path,
        default=root / "docs/quality/evidence/R213/runs/p01/preprocess",
    )
    parser.add_argument(
        "--truth",
        type=Path,
        default=root / "docs/quality/evidence/R213/truth/truth-r213-p01.musicxml",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r8",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    previous = json.loads((args.base_out / "summary.json").read_text(encoding="utf-8"))

    rows_by_measure: dict[int, dict[str, Any]] = {}
    totals_phys: Counter[str] = Counter()
    totals_xml: Counter[str] = Counter()
    audit: list[dict[str, Any]] = []
    changed_measures: list[int] = []

    # Freeze the admission set using pixels and the base automatic report only.
    for original in base["records"]:
        row = copy.deepcopy(original)
        measure = int(row["measure"])
        system = int(row["system"])
        left, top, right, bottom = map(int, row["source_rect"])
        image = cv2.imread(
            str(args.preprocess_dir / f"system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )
        if image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        page_measure = image[top:bottom, left:right]
        staff_top = float(P01_LAYOUT[system][0] - top)
        staff_bottom = float(P01_LAYOUT[system][1] - top)
        step = (staff_bottom - staff_top) / 8.0
        candidates = shape_candidates(page_measure, pair_min_area=180.0)
        claimed = {
            str(note["candidate_id"])
            for note in row["notes"]
            if note.get("candidate_id") is not None
        }
        new_notes: list[dict[str, Any]] = []
        for candidate in candidates:
            if candidate["id"] in claimed or not is_candidate_only_wide_hollow(candidate):
                continue
            position = (float(candidate["cy"]) - staff_top) / step
            rounded = int(round(position))
            residual = abs(position - rounded)
            if not (
                SAFE_MIN_STAFF_POSITION <= rounded <= SAFE_MAX_STAFF_POSITION
                and residual <= MAX_POSITION_RESIDUAL
            ):
                continue
            note = candidate_note(candidate)
            note["position_float"] = position
            note["staff_position"] = rounded
            note["position_residual"] = residual
            new_notes.append(note)
        if new_notes:
            changed_measures.append(measure)
            notes = [n for n in row["notes"] if n.get("cx") is None]
            measured = [n for n in row["notes"] if n.get("cx") is not None]
            measured.extend(new_notes)
            measured.sort(key=lambda n: (float(n["cx"]), float(n["cy"])))
            converted = convert_snapped_notes(
                measured, staff_top, staff_bottom, KEY_FIFTHS
            )
            row["notes"] = notes + converted
            row["predicted"] = [
                n["pitch"]
                for n in converted
                if n.get("pitch") and not n.get("uncertain")
            ]
            row["r8_mode"] = "round7_plus_candidate_only_wide_hollow"
            for note in new_notes:
                admitted = next(
                    n for n in converted if n["candidate_id"] == note["candidate_id"]
                )
                audit.append(
                    {
                        "measure": measure,
                        "candidate_id": note["candidate_id"],
                        "shape_source": note["measurement"]["shape_source"],
                        "cx": note["cx"],
                        "cy": note["cy"],
                        "position_float": note["position_float"],
                        "position_residual": note["position_residual"],
                        "width": note["measurement"]["measured_w"],
                        "height": note["measurement"]["measured_h"],
                        "area": note["measurement"]["measured_area"],
                        "ellipse_rms": note["measurement"]["ellipse_rms"],
                        "admitted_pitch": admitted["pitch"],
                    }
                )
        rows_by_measure[measure] = row

    # Score only after every admission is fixed.
    truth_xml = truth_by_measure(args.truth)
    truth_phys = physical_truth_by_measure(args.truth)
    rows: list[dict[str, Any]] = []
    for measure in range(1, 26):
        row = rows_by_measure[measure]
        row["score_xml"] = score(row["predicted"], truth_xml[measure])
        row["score_physical"] = score(row["predicted"], truth_phys[measure])
        totals_xml.update(row["score_xml"])
        totals_phys.update(row["score_physical"])
        rows.append(row)

    summary = {
        "run": "R213 observation-first p01 round8 unclaimed wide hollow admission",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "shape_first_v2_1_low_hollow_plus_unclaimed_wide_hollow",
        "model": "deepseek-flash",
        "thinking": "disabled",
        "network_calls": 0,
        "truth_used_for_admission": False,
        "admission_rule": "is_candidate_only_wide_hollow: unclaimed kind=hollow, 28<=w<=45, 20<=h<=32, area>=230, w/h>=1.25, and (paired_white_lobes or single_white_contour rms<=0.095)",
        "base_r7_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "truth_source_sha256": sha256_file(args.truth),
        "candidate_only_admissions": audit,
        "changed_measures_vs_r7": changed_measures,
        "baseline_physical_summary": previous["physical_unique_truth_summary"],
        "physical_unique_truth_summary": summarize(totals_phys),
        "baseline_xml_summary": previous["xml_truth_summary"],
        "xml_truth_summary": summarize(totals_xml),
        "delta_physical_vs_r7": {
            k: summarize(totals_phys)[k]
            - previous["physical_unique_truth_summary"][k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        },
        "delta_xml_vs_r7": {
            k: summarize(totals_xml)[k] - previous["xml_truth_summary"][k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        },
        "per_measure": [
            {
                "measure": r["measure"],
                "admitted": [a for a in audit if a["measure"] == r["measure"]],
                "predicted": r["predicted"],
                "score_physical": r["score_physical"],
                "score_xml": r["score_xml"],
            }
            for r in rows
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "admissions": audit,
                "physical": summary["physical_unique_truth_summary"],
                "xml": summary["xml_truth_summary"],
                "delta_physical": summary["delta_physical_vs_r7"],
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
