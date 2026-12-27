#!/usr/bin/env python3
"""R213 p01 round 9: resolve model-uncertain filled reports with pixel facts.

The round-8 baseline has one model-uncertain report that was nevertheless
measured to a strong normal filled core: m11 F3 at C6.  This zero-call replay
keeps every observation unchanged and applies ``is_strong_pixel_filled_evidence``
to model-uncertain measured reports.  Only an already-registered report with
independent normal-core evidence on a staff step may have its uncertainty
flag cleared.  The raw model response remains in the record.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter
from pathlib import Path
from typing import Any

from notehead_measure_v2 import is_strong_pixel_filled_evidence
from run_p01 import sha256_file, truth_by_measure
from run_p01_round2 import physical_truth_by_measure, score
from run_p01_round3 import summarize


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base-out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r8",
    )
    parser.add_argument(
        "--truth",
        type=Path,
        default=root / "docs/quality/evidence/R213/truth/truth-r213-p01.musicxml",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-p01-off-r9",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    previous = json.loads((args.base_out / "summary.json").read_text(encoding="utf-8"))
    truth_xml = truth_by_measure(args.truth)
    truth_phys = physical_truth_by_measure(args.truth)

    totals_phys: Counter[str] = Counter()
    totals_xml: Counter[str] = Counter()
    resolutions: list[dict[str, Any]] = []
    rows: list[dict[str, Any]] = []
    for original in base["records"]:
        row = copy.deepcopy(original)
        measure = int(row["measure"])
        changed = False
        for note in row["notes"]:
            if not (note.get("uncertain") and note.get("pitch")):
                continue
            if not is_strong_pixel_filled_evidence(note):
                continue
            note["model_raw_uncertain"] = bool((note.get("raw") or {}).get("uncertain"))
            note["uncertainty_resolution"] = "independent_strong_normal_filled_core"
            note["uncertain"] = False
            note.pop("reason", None)
            changed = True
            resolutions.append(
                {
                    "measure": measure,
                    "candidate_id": note.get("candidate_id"),
                    "pitch": note.get("pitch"),
                    "cx": note.get("cx"),
                    "cy": note.get("cy"),
                    "position_residual": note.get("position_residual"),
                    "measurement": note.get("measurement"),
                    "model_raw_uncertain": note["model_raw_uncertain"],
                    "basis": note["uncertainty_resolution"],
                }
            )
        if changed:
            row["predicted"] = [
                n["pitch"]
                for n in row["notes"]
                if n.get("pitch") and not n.get("uncertain")
            ]
            row["r9_mode"] = "round8_plus_strong_filled_uncertainty_resolution"
        row["score_xml"] = score(row["predicted"], truth_xml[measure])
        row["score_physical"] = score(row["predicted"], truth_phys[measure])
        totals_xml.update(row["score_xml"])
        totals_phys.update(row["score_physical"])
        rows.append(row)

    phys = summarize(totals_phys)
    xml = summarize(totals_xml)
    summary = {
        "run": "R213 observation-first p01 round9 resolve strong filled uncertainty",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "shape_first_v2_1_low_hollow_plus_unclaimed_wide_hollow_plus_strong_core_resolution",
        "model": "deepseek-flash",
        "thinking": "disabled",
        "network_calls": 0,
        "base_r8_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "truth_source_sha256": sha256_file(args.truth),
        "resolution_rule": "existing measured report, raw uncertain=true, pitch computed, kind=filled, normal_distance_peak, peak>=18.0 px, core 15..45 x 12..80 px area>=100 px2, position residual<=0.48",
        "resolutions": resolutions,
        "resolved_count": len(resolutions),
        "resolved_measures": sorted({r["measure"] for r in resolutions}),
        "baseline_physical_summary": previous["physical_unique_truth_summary"],
        "physical_unique_truth_summary": phys,
        "baseline_xml_summary": previous["xml_truth_summary"],
        "xml_truth_summary": xml,
        "delta_physical_vs_r8": {
            k: phys[k] - previous["physical_unique_truth_summary"][k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        },
        "delta_xml_vs_r8": {
            k: xml[k] - previous["xml_truth_summary"][k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        },
        "per_measure": [
            {
                "measure": r["measure"],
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
                "resolved": resolutions,
                "physical": phys,
                "xml": xml,
                "delta_physical": summary["delta_physical_vs_r8"],
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
