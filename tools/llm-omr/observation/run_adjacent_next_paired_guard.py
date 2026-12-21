#!/usr/bin/env python3
"""R213 p04/p05: reject a natural-sign paired lobe matched as a hollow head.

The r5 rule guarded only single-contour hollows.  On p04 m62 a filled report
on an explicit natural sign was paired with paired_white_lobes w=20,h=23;
actual paired-lobe hollow heads on these pages are wide (w>=35).  This stage
applies only a pixel-geometry guard to already matched paired-lobe hollows.
"""

from __future__ import annotations

import argparse
import copy
import json
from pathlib import Path
from typing import Any

from run_p01 import sha256_file


def plausible_paired_hollow(note: dict[str, Any]) -> bool:
    measurement = note.get("measurement") or {}
    width = float(measurement.get("measured_w", 0) or 0)
    height = float(measurement.get("measured_h", 0) or 0)
    return bool(
        note.get("kind") == "hollow"
        and measurement.get("shape_source") == "paired_white_lobes"
        and width >= 32.0
        and height <= 32.0
        and width / max(1.0, height) >= 1.15
    )


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r4-strong-core-release/prediction.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r5-paired-hollow-guard",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))
    records: list[dict[str, Any]] = []
    rejected: list[dict[str, Any]] = []
    for original in base["records"]:
        row = copy.deepcopy(original)
        for note in row["notes"]:
            if note.get("uncertain") or not note.get("candidate_id"):
                continue
            measurement = note.get("measurement") or {}
            if measurement.get("shape_source") != "paired_white_lobes" or note.get("kind") != "hollow":
                continue
            if plausible_paired_hollow(note):
                continue
            rejected.append(
                {
                    "page": row["page"],
                    "measure": row["measure"],
                    "candidate_id": note.get("candidate_id"),
                    "previous_pitch": note.get("pitch"),
                    "kind_reported": note.get("kind_reported"),
                    "accidental": note.get("accidental"),
                    "measured_w": measurement.get("measured_w"),
                    "measured_h": measurement.get("measured_h"),
                    "raw": note.get("raw"),
                    "reason": "paired_white_lobes_not_wide_ellipse",
                }
            )
            note.update(uncertain=True, pitch=None, reason="paired_hollow_geometry_rejected")
        row["predicted"] = [n["pitch"] for n in row["notes"] if n.get("pitch") and not n.get("uncertain")]
        row["automatic"] = len(row["predicted"])
        records.append(row)
    summary = {
        "run": "R213 p04/p05 guarded rejection of paired-lobe hollow on a non-head symbol",
        "network_calls_for_replay": 0,
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "truth_used": False,
        "guard_rule": "paired_white_lobes matched hollow must have measured_w>=32, measured_h<=32, width/height>=1.15",
        "rejected_count": len(rejected),
        "rejected": rejected,
        "final_automatic": sum(len(r["predicted"]) for r in records),
        "per_measure": [
            {
                "page": r["page"],
                "measure": r["measure"],
                "automatic": r["automatic"],
                "predicted": r["predicted"],
            }
            for r in records
        ],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(json.dumps({k: summary[k] for k in ("rejected_count", "final_automatic", "rejected")}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
