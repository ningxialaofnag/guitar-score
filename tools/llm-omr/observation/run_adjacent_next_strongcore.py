#!/usr/bin/env python3
"""R213 p04/p05: clear only model-uncertain reports with strong pixel proof.

This reuses the p01 round-9 rule unchanged: a report that was already observed
and measured, still has a computed pitch, and independently passes the normal
filled-core limits may have its model uncertainty flag cleared.  Raw model
flags are retained; no new note is invented.
"""

from __future__ import annotations

import argparse
import copy
import json
from pathlib import Path
from typing import Any

from notehead_measure_v2 import is_strong_pixel_filled_evidence
from run_p01 import sha256_file


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r3-guarded-recovery/prediction.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r4-strong-core-release",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))
    rows: list[dict[str, Any]] = []
    resolved: list[dict[str, Any]] = []
    for original in base["records"]:
        row = copy.deepcopy(original)
        for note in row["notes"]:
            if not (note.get("uncertain") and note.get("pitch")):
                continue
            if not is_strong_pixel_filled_evidence(note):
                continue
            note["model_raw_uncertain"] = bool((note.get("raw") or {}).get("uncertain"))
            note["uncertainty_resolution"] = "independent_strong_normal_filled_core"
            note["uncertain"] = False
            note.pop("reason", None)
            resolved.append(
                {
                    "page": row["page"],
                    "measure": row["measure"],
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
        row["predicted"] = [n["pitch"] for n in row["notes"] if n.get("pitch") and not n.get("uncertain")]
        row["automatic"] = len(row["predicted"])
        rows.append(row)
    summary = {
        "run": "R213 p04/p05 strong-core resolution of model-uncertain measured reports",
        "network_calls_for_replay": 0,
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "resolution_rule": (
            "existing measured report, raw uncertain=true, pitch computed, kind=filled, "
            "normal_distance_peak, peak>=18.0 px, core 15..45 x 12..80 px, area>=100 px2, "
            "position residual<=0.48, safe staff position"
        ),
        "truth_used": False,
        "resolved_count": len(resolved),
        "resolved": resolved,
        "final_automatic": sum(len(r["predicted"]) for r in rows),
        "per_measure": [
            {
                "page": r["page"],
                "measure": r["measure"],
                "automatic": r["automatic"],
                "predicted": r["predicted"],
            }
            for r in rows
        ],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(json.dumps({k: summary[k] for k in ("resolved_count", "final_automatic")}, ensure_ascii=False, indent=1))
    for item in resolved:
        print(item["page"], item["measure"], item["candidate_id"], item["pitch"])


if __name__ == "__main__":
    main()
