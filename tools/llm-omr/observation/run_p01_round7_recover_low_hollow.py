#!/usr/bin/env python3
"""R213 p01 round 7: recover the occluded low hollow from frozen observations.

Round 5's dense replay omitted the low-extension hollow in m25 twice: its two
white lobes total 183.5 px^2 (just under the original 190 px^2 paired-lobe
guard), and the coarse report for it lies 3.46 normalized cost units from the
measured centre (just over the 3.2 dummy cost).  This replay makes zero model
calls and uses no truth for selection.  It keeps m01-m22 as frozen round-5
results and re-measures the round-2 dense observations with a 180 px^2 pair
guard and a 4.0 secondary association ceiling.  The A/B is recorded as two
explicit parameter changes; only the newly recovered pair is reported.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import measure_shape_first_v2
from run_p01 import KEY_FIFTHS, P01_LAYOUT, parse_model_json, sha256_file, truth_by_measure
from run_p01_round2 import physical_truth_by_measure, score
from run_p01_round3 import summarize


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--round2-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r2",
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
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r7",
    )
    parser.add_argument(
        "--base-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r5",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    truth_xml = truth_by_measure(args.truth)
    truth_phys = physical_truth_by_measure(args.truth)
    base = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    base_rows = {int(r["measure"]): r for r in base["records"]}
    r2 = json.loads(
        (args.round2_out / "prediction.json").read_text(encoding="utf-8")
    )
    r2_rows = {int(r["measure"]): r for r in r2["records"]}
    rows: list[dict[str, Any]] = []
    totals_xml: Counter[str] = Counter()
    totals_phys: Counter[str] = Counter()
    dense_evidence: list[dict[str, Any]] = []
    for measure in range(1, 26):
        if measure <= 22:
            row = copy.deepcopy(base_rows[measure])
            totals_xml.update(row["score_xml"])
            totals_phys.update(row["score_physical"])
            rows.append(row)
            continue
        old = r2_rows[measure]
        system = int(old["system"])
        left, top_rect, right, bottom_rect = map(int, old["source_rect"])
        system_image = cv2.imread(
            str(args.preprocess_dir / f"system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )
        if system_image is None:
            raise FileNotFoundError(f"missing system-{system:02d}.png")
        image = system_image[top_rect:bottom_rect, left:right]
        height, width = image.shape
        staff_top = float(P01_LAYOUT[system][0] - top_rect)
        staff_bottom = float(P01_LAYOUT[system][1] - top_rect)
        observations: list[dict[str, Any]] = []
        views: list[dict[str, Any]] = []
        for part, saved_view in enumerate(old["zoom"]["responses"], start=1):
            view_start, view_end = map(int, saved_view["window"])
            parsed = parse_model_json(saved_view["response"]["text"])
            notes = list(parsed.get("notes", []))
            views.append(
                {
                    "part": part,
                    "window": [view_start, view_end],
                    "note_count": len(notes),
                }
            )
            for note in notes:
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
            top=staff_top,
            bottom=staff_bottom,
            key_fifths=KEY_FIFTHS,
            pair_min_area=180.0,
            dummy_cost=4.0,
        )
        auto = [
            n for n in final if n.get("pitch") and not n.get("uncertain")
        ]
        predicted = [n["pitch"] for n in auto]
        sc_xml = score(predicted, truth_xml[measure])
        sc_phys = score(predicted, truth_phys[measure])
        totals_xml.update(sc_xml)
        totals_phys.update(sc_phys)
        for index, note in enumerate(auto, start=1):
            dense_evidence.append(
                {
                    "prediction_id": f"m{measure:02d}-{note['candidate_id']}",
                    "measure": measure,
                    "prediction_index_in_measure": index,
                    "candidate_id": note["candidate_id"],
                    "cx": note["cx"],
                    "cy": note["cy"],
                    "kind": note.get("kind"),
                    "shape_source": note.get("measurement", {}).get("shape_source"),
                    "pitch": note["pitch"],
                    "position_residual_steps": note.get("position_residual"),
                    "raw_view": note.get("view"),
                    "raw_x_normalized": note.get("raw", {}).get("x"),
                    "raw_y_normalized": note.get("raw", {}).get("y"),
                    "raw_reported_kind": note.get("kind_reported"),
                    "match_cost": note.get("matched_cost"),
                }
            )
        rows.append(
            {
                "measure": measure,
                "system": system,
                "source_rect": old["source_rect"],
                "truth_xml": truth_xml[measure],
                "truth_physical": truth_phys[measure],
                "truth_xml_count": len(truth_xml[measure]),
                "truth_physical_count": len(truth_phys[measure]),
                "r7_mode": "dense_cached_zoom_replay_v2_1_low_hollow",
                "selected_strategy": "dense_shape_first_v2_1_low_hollow",
                "selected_stats": dict(stats),
                "notes": final,
                "predicted": predicted,
                "score_xml": sc_xml,
                "score_physical": sc_phys,
                "old_round2_predicted": old["predicted"],
                "old_round2_score_physical": old["score_physical"],
                "dense_zoom": {
                    "staff_top": staff_top,
                    "staff_bottom": staff_bottom,
                    "image_width": width,
                    "image_height": height,
                    "views": views,
                    "observations_reconstructed": len(observations),
                    "stats": dict(stats),
                },
            }
        )

    entity_ids = {
        row["prediction_id"] for row in dense_evidence
    }
    assert len(entity_ids) == len(dense_evidence)
    assert all(row["position_residual_steps"] <= 0.48 for row in dense_evidence)
    previous = json.loads((args.base_out / "summary.json").read_text(encoding="utf-8"))
    summary = {
        "run": "R213 observation-first p01 round7 recover low-extension hollow",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "shape_first_v2_1_low_hollow_plus_dense_replay",
        "model": "deepseek-flash",
        "thinking": "disabled",
        "network_calls": 0,
        "parameter_changes_vs_r5": {
            "paired_white_lobe_min_area_px2": {"before": 190.0, "after": 180.0},
            "association_dummy_cost": {"before": 3.2, "after": 4.0},
        },
        "base_r5_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "dense_replayed_response_count": 18,
        "round2_prediction_sha256": sha256_file(args.round2_out / "prediction.json"),
        "truth_source_sha256": sha256_file(args.truth),
        "physical_unique_truth_summary": summarize(totals_phys),
        "xml_truth_summary": summarize(totals_xml),
        "dense_position_evidence_summary": {
            "automatic_entries": len(dense_evidence),
            "unique_prediction_ids": len(entity_ids),
            "duplicate_entity_reuses": len(dense_evidence) - len(entity_ids),
            "max_position_residual_steps": max(
                row["position_residual_steps"] for row in dense_evidence
            ),
        },
        "per_measure": [
            {
                "measure": row["measure"],
                "mode": row.get("r7_mode", "round5_frozen"),
                "predicted": row["predicted"],
                "score_physical": row["score_physical"],
                "score_xml": row["score_xml"],
                "selected_stats": row["selected_stats"],
            }
            for row in rows
        ],
    }
    # Count the reconstructed dense observations directly from frozen files.
    dense_notes = 0
    for measure in (23, 24, 25):
        for saved_view in r2_rows[measure]["zoom"]["responses"]:
            dense_notes += len(parse_model_json(saved_view["response"]["text"])["notes"])
    summary["dense_replayed_note_count"] = dense_notes
    phys = summary["physical_unique_truth_summary"]
    phys_before = previous["physical_unique_truth_summary"]
    xml_before = previous["xml_truth_summary"]
    summary["delta_physical_vs_r5"] = {
        key: phys[key] - phys_before[key]
        for key in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
    }
    summary["delta_xml_vs_r5"] = {
        key: summary["xml_truth_summary"][key] - xml_before[key]
        for key in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
    }
    summary["changed_measures_vs_r5"] = [
        row["measure"]
        for row in rows
        if row["predicted"]
        != next(
            r["predicted"]
            for r in json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))["records"]
            if int(r["measure"]) == int(row["measure"])
        )
    ]
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    (args.out / "dense-position-evidence.json").write_text(
        json.dumps({"predictions": dense_evidence}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "physical": summary["physical_unique_truth_summary"],
                "xml": summary["xml_truth_summary"],
                "dense_evidence": summary["dense_position_evidence_summary"],
                "dense_notes": dense_notes,
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
