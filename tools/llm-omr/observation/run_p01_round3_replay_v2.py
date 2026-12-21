#!/usr/bin/env python3
"""Offline A/B replay of R213 p01 round 3 with shape-first measurement v2.

No model request is made by this script.  It reuses the 51 frozen slice
responses of measures 1-22 byte-for-byte, rebuilds the same slice windows from
the locked p01 geometry, and replaces only the pixel-measurement layer:

* filled heads: distance-transform cores instead of row-width profiles;
* hollow heads: ellipse-like white interiors instead of all enclosed holes;
* association: shape candidates are independent of the model's ``kind`` and
  are paired one-to-one inside each view, then repeated views of the same
  candidate are collapsed.

Measures 23-25 are carried forward unchanged from round 3: their 18 dense
beam-group responses belong to round 2, not to this 51-response A/B.  The
frozen truth, slices, prompts and model outputs are not modified.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import measure_shape_first_v2
from run_p01 import KEY_FIFTHS, P01_LAYOUT, parse_model_json, sha256_file, truth_by_measure
from run_p01_round2 import music_vertical_crop, physical_truth_by_measure, score
from run_p01_round3 import SLICE_CORE_MAX_WIDTH, SLICE_OVERLAP, slice_windows, summarize

def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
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
        "--round3-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r3",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r3-v2",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    round3_path = args.round3_out / "prediction.json"
    round3 = json.loads(round3_path.read_text(encoding="utf-8"))
    old_by_measure = {int(row["measure"]): row for row in round3["records"]}
    truth_xml = truth_by_measure(args.truth)
    truth_physical = physical_truth_by_measure(args.truth)

    records: list[dict[str, Any]] = []
    totals_xml: Counter[str] = Counter()
    totals_physical: Counter[str] = Counter()
    totals_auto: Counter[str] = Counter()
    response_names: list[str] = []
    replayed_note_count = 0
    position_evidence: list[dict[str, Any]] = []
    per_measure: list[dict[str, Any]] = []
    comparison: list[dict[str, Any]] = []

    for measure in range(1, 26):
        old = old_by_measure[measure]
        if measure > 22:
            row = copy.deepcopy(old)
            row["v2_mode"] = "round3_carry_forward"
            records.append(row)
            totals_xml.update(row["score_xml"])
            totals_physical.update(row["score_physical"])
            totals_auto.update(row["selected_stats"])
            comparison.append(
                {
                    "measure": measure,
                    "mode": "round3_carry_forward",
                    "baseline_correct": old["score_physical"]["exact_matches"],
                    "v2_correct": old["score_physical"]["exact_matches"],
                    "delta_correct": 0,
                }
            )
            continue

        system, left, _, _ = (
            int(old["system"]),
            int(old["source_rect"][0]),
            int(old["source_rect"][1]),
            int(old["source_rect"][2]),
        )
        system_image = cv2.imread(
            str(args.preprocess_dir / f"system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )
        if system_image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        right = int(old["source_rect"][2])
        staff_top, staff_bottom = P01_LAYOUT[system][:2]
        full_image = system_image[:, left:right]
        crop_top, crop_bottom = music_vertical_crop(
            full_image, staff_top, staff_bottom
        )
        image = full_image[crop_top:crop_bottom]
        # Staff geometry in cropped image coordinates.  Round 3's source_rect
        # stores (left, crop_top, right, crop_top + height).
        top = staff_top - crop_top
        bottom = staff_bottom - crop_top
        height, width = image.shape

        windows = slice_windows(width)
        if len(windows) < 2 or max(
            end - start for start, end, _, _ in windows
        ) > SLICE_CORE_MAX_WIDTH + 1:
            raise AssertionError(f"measure {measure}: slice geometry drifted")
        observations: list[dict[str, Any]] = []
        slice_responses: list[dict[str, Any]] = []
        for part, (core_start, core_end, view_start, view_end) in enumerate(
            windows, start=1
        ):
            name = f"m{measure:02d}-s{part:02d}.json"
            response_path = args.round3_out / "responses" / name
            saved = json.loads(response_path.read_text(encoding="utf-8"))
            response = saved["response"]
            parsed = parse_model_json(response["text"])
            parsed_notes = list(parsed.get("notes", []))
            relative = str(response_path.relative_to(root))
            response_names.append(relative)
            replayed_note_count += len(parsed_notes)
            slice_responses.append(
                {
                    "measure": measure,
                    "part": part,
                    "core_window": [core_start, core_end],
                    "window": [view_start, view_end],
                    "note_count": len(parsed_notes),
                    "response_file": relative,
                    "response_sha256": sha256_file(response_path),
                }
            )
            for note in parsed_notes:
                copied = dict(note)
                local_x = float(copied.pop("x", 0.0))
                copied["x"] = (
                    view_start + local_x * (view_end - view_start)
                ) / width
                copied["_view"] = part
                observations.append(copied)

        final, stats = measure_shape_first_v2(
            image,
            observations,
            top=top,
            bottom=bottom,
            key_fifths=KEY_FIFTHS,
        )
        auto = [
            item
            for item in final
            if item.get("pitch") and not item.get("uncertain")
        ]
        predicted = [item["pitch"] for item in auto]
        sc_xml = score(predicted, truth_xml[measure])
        sc_physical = score(predicted, truth_physical[measure])
        totals_xml.update(sc_xml)
        totals_physical.update(sc_physical)
        totals_auto.update(stats)
        records.append(
            {
                "measure": measure,
                "system": system,
                "source_rect": old["source_rect"],
                "truth_xml": truth_xml[measure],
                "truth_physical": truth_physical[measure],
                "truth_xml_count": len(truth_xml[measure]),
                "truth_physical_count": len(truth_physical[measure]),
                "round3_mode": old["round3_mode"],
                "v2_mode": "shape_first_offline_replay",
                "selected_strategy": "shape_first_v2_slice_zoom",
                "selected_stats": dict(stats),
                "notes": final,
                "predicted": predicted,
                "score_xml": sc_xml,
                "score_physical": sc_physical,
                "slice_zoom": {
                    "stats": dict(stats),
                    "geometry": {
                        "staff_top": top,
                        "staff_bottom": bottom,
                        "image_width": width,
                        "image_height": height,
                    },
                    "windows": [
                        {
                            "part": index,
                            "core": [a, b],
                            "view": [c, d],
                        }
                        for index, (a, b, c, d) in enumerate(windows, start=1)
                    ],
                    "responses": slice_responses,
                    "notes": final,
                },
            }
        )

        for index, item in enumerate(auto, start=1):
            position_evidence.append(
                {
                    "prediction_id": f"m{measure:02d}-{item['candidate_id']}",
                    "measure": measure,
                    "prediction_index_in_measure": index,
                    "candidate_id": item["candidate_id"],
                    "cx": item["cx"],
                    "cy": item["cy"],
                    "kind": item.get("kind"),
                    "shape_source": item["measurement"]["shape_source"],
                    "pitch": item["pitch"],
                    "staff_position": item["staff_position"],
                    "position_residual_steps": round(item["position_residual"], 4),
                    "raw_view": item.get("view"),
                    "raw_x_normalized": item["raw"].get("x"),
                    "raw_y_normalized": item["raw"].get("y"),
                    "raw_reported_kind": item.get("kind_reported"),
                    "match_cost": item.get("matched_cost"),
                }
            )

        old_correct = int(old["score_physical"]["exact_matches"])
        new_correct = int(sc_physical["exact_matches"])
        comparison.append(
            {
                "measure": measure,
                "mode": "shape_first_offline_replay",
                "baseline_correct": old_correct,
                "v2_correct": new_correct,
                "delta_correct": new_correct - old_correct,
                "baseline_predicted": int(old["score_physical"]["predicted"]),
                "v2_predicted": int(sc_physical["predicted"]),
                "v2_unmatched_truth": int(sc_physical["unmatched_truth"]),
            }
        )
        per_measure.append(
            {
                "measure": measure,
                "selected_strategy": "shape_first_v2_slice_zoom",
                "v2_mode": "shape_first_offline_replay",
                "truth_xml_count": len(truth_xml[measure]),
                "truth_physical_count": len(truth_physical[measure]),
                "predicted": predicted,
                "score_xml": sc_xml,
                "score_physical": sc_physical,
                "selected_stats": dict(stats),
            }
        )

    # Carry-forward rows still need their old summary rows in per_measure.
    for row in records:
        if row["measure"] <= 22:
            continue
        per_measure.append(
            {
                "measure": row["measure"],
                "selected_strategy": row.get("selected_strategy"),
                "v2_mode": row["v2_mode"],
                "truth_xml_count": row["truth_xml_count"],
                "truth_physical_count": row["truth_physical_count"],
                "predicted": row["predicted"],
                "score_xml": row["score_xml"],
                "score_physical": row["score_physical"],
                "selected_stats": row["selected_stats"],
            }
        )
    per_measure.sort(key=lambda item: item["measure"])

    # 51 cached slices contain 174 raw model note reports in total.  The
    # per-measure counts are also listed in slice_zoom.responses.
    if len(response_names) != 51 or replayed_note_count != 174:
        raise AssertionError(
            f"cached report inventory drifted: responses={len(response_names)} "
            f"notes={replayed_note_count}"
        )
    evidence_ids = [item["prediction_id"] for item in position_evidence]
    if len(set(evidence_ids)) != len(evidence_ids):
        raise AssertionError("one measured candidate was counted twice in auto results")
    auto_from_replayed = sum(
        int(row["score_physical"]["predicted"]) for row in records if row["measure"] <= 22
    )
    if auto_from_replayed != len(position_evidence):
        raise AssertionError("position evidence count differs from automatic count")
    if totals_auto.get("automatic") != totals_physical.get("predicted"):
        raise AssertionError("automatic counter differs from scored predictions")

    # Derive the baseline from the same records instead of trusting only the
    # previously formatted summary: the A/B must compare like with like.
    baseline_physical_total: Counter[str] = Counter()
    baseline_xml_total: Counter[str] = Counter()
    for row in round3["records"]:
        baseline_physical_total.update(row["score_physical"])
        baseline_xml_total.update(row["score_xml"])
    baseline_physical = summarize(baseline_physical_total)
    baseline_xml = summarize(baseline_xml_total)
    v2_physical = summarize(totals_physical)
    v2_xml = summarize(totals_xml)
    response_paths = [root / name for name in response_names]
    aggregate_digest = hashlib.sha256()
    for name, path in zip(response_names, response_paths, strict=True):
        aggregate_digest.update(name.encode("utf-8"))
        aggregate_digest.update(b"\0")
        aggregate_digest.update(path.read_bytes())
        aggregate_digest.update(b"\0")
    summary = {
        "run": "R213 observation-first p01 off round3 measurement-v2 offline replay",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "v2_shape_first",
        "network_calls": 0,
        "model": "deepseek-flash",
        "thinking": "disabled",
        "replay_measure_range": [1, 22],
        "dense_carry_forward_measures": [23, 24, 25],
        "replayed_response_count": len(response_names),
        "replayed_note_count": replayed_note_count,
        "replayed_responses_aggregate_sha256": aggregate_digest.hexdigest(),
        "baseline_source": str(round3_path),
        "baseline_source_sha256": sha256_file(round3_path),
        "truth_source": str(args.truth),
        "truth_source_sha256": sha256_file(args.truth),
        "slice_core_max_width": SLICE_CORE_MAX_WIDTH,
        "slice_overlap_px": SLICE_OVERLAP,
        "physical_unique_truth_summary": v2_physical,
        "xml_truth_summary": v2_xml,
        "automatic_totals": dict(totals_auto),
        "baseline_physical_summary": baseline_physical,
        "baseline_xml_summary": baseline_xml,
        "ab_delta_physical": {
            "correct": v2_physical["exact_matches"] - baseline_physical["exact_matches"],
            "predicted": v2_physical["predicted"] - baseline_physical["predicted"],
            "coverage_percentage_points": round(
                100.0
                * (
                    v2_physical["exact_matches"] / v2_physical["truth"]
                    - baseline_physical["exact_matches"] / baseline_physical["truth"]
                ),
                2,
            ),
            "automatic_precision_percentage_points": round(
                100.0
                * (
                    v2_physical["exact_matches"] / v2_physical["predicted"]
                    - baseline_physical["exact_matches"] / baseline_physical["predicted"]
                ),
                2,
            ),
        },
        "position_evidence_summary": {
            "automatic_replayed_predictions": len(position_evidence),
            "unique_prediction_ids": len(set(evidence_ids)),
            "duplicate_entity_reuses": len(evidence_ids) - len(set(evidence_ids)),
            "max_position_residual_steps": round(
                max(item["position_residual_steps"] for item in position_evidence), 4
            ),
            "dense_carry_forward_automatic_without_v2_position_evidence": int(
                sum(
                    row["score_physical"]["predicted"]
                    for row in records
                    if row["measure"] >= 23
                )
            ),
            "note": (
                "Each replayed automatic count is tied to one distinct local shape candidate "
                "(id, pixel centre, source, pitch rule). The official score remains the frozen "
                "pitch-multiset comparison; truth coordinates were not added and this is not an "
                "independent coordinate-level truth audit."
            ),
        },
        "physical_unique_truth_note": (
            "Diagnostic view only: at 24 positions in m21-25 two voices share one printed head; "
            "the frozen 243-event truth is untouched and both denominators are reported."
        ),
        "per_measure_comparison": comparison,
        "per_measure": per_measure,
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    (args.out / "position-evidence.json").write_text(
        json.dumps(
            {
                "run": summary["run"],
                "measurement_version": summary["measurement_version"],
                "scope": summary["scope"],
                "summary": summary["position_evidence_summary"],
                "predictions": position_evidence,
            },
            ensure_ascii=False,
            indent=1,
        ),
        encoding="utf-8",
    )
    print(json.dumps({
        "physical_unique_truth": v2_physical,
        "xml_truth": v2_xml,
        "baseline_physical": baseline_physical,
        "baseline_xml": baseline_xml,
        "ab_delta_physical": summary["ab_delta_physical"],
        "replayed_response_count": len(response_names),
        "replayed_note_count": replayed_note_count,
        "position_evidence_summary": summary["position_evidence_summary"],
    }, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
