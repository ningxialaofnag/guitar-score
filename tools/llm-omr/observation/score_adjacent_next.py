#!/usr/bin/env python3
"""Score a frozen p04/p05 prediction against both truth denominators.

This script never modifies prediction.json.  Run it only after the blind
prediction has been written and hashed; the truth XML is opened here for the
first time in the prediction/score workflow.
"""

from __future__ import annotations

import argparse
import json
from collections import Counter
from pathlib import Path
from typing import Any

from run_adjacent_probe import event_truth_by_measure, physical_truth_by_measure
from run_p01 import sha256_file
from run_p01_round2 import score
from run_p01_round3 import summarize


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--prediction",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r1/prediction.json",
    )
    parser.add_argument(
        "--truth",
        type=Path,
        default=root / "docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml",
    )
    parser.add_argument(
        "--truth-overlay",
        type=Path,
        help="print-literal physical/event lists keyed by measure; does not edit the canonical truth",
    )
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    out = args.out or args.prediction.parent / "scorecard.json"
    prediction = json.loads(args.prediction.read_text(encoding="utf-8"))
    records = prediction["records"]
    numbers = [int(row["measure"]) for row in records]
    if args.truth_overlay:
        overlay = json.loads(args.truth_overlay.read_text(encoding="utf-8"))
        physical = {int(k): list(v) for k, v in overlay["physical_by_measure"].items()}
        events = {int(k): list(v) for k, v in overlay["event_by_measure"].items()}
        truth_path = args.truth_overlay
        truth_status = overlay.get(
            "status", "Print-literal arbitration overlay; canonical truth file remains unchanged."
        )
    else:
        physical = physical_truth_by_measure(args.truth, min(numbers), max(numbers))
        events = event_truth_by_measure(args.truth, min(numbers), max(numbers))
        truth_path = args.truth
        truth_status = (
            "Existing frozen truth: p04/p05 have not yet received a print-literal adjudication. "
            "Both denominators are diagnostic; any notation/page-map mismatch is recorded separately."
        )
    rows: list[dict[str, Any]] = []
    totals_physical: Counter[str] = Counter()
    totals_event: Counter[str] = Counter()
    page_totals: dict[str, dict[str, Counter[str]]] = {}
    for record in records:
        number = int(record["measure"])
        if number not in physical or number not in events:
            raise KeyError(f"truth has no measure {number}")
        predicted = list(record["predicted"])
        sc_physical = score(predicted, physical[number])
        sc_event = score(predicted, events[number])
        totals_physical.update(sc_physical)
        totals_event.update(sc_event)
        page = record["page"]
        page_totals.setdefault(page, {"physical": Counter(), "event": Counter()})
        page_totals[page]["physical"].update(sc_physical)
        page_totals[page]["event"].update(sc_event)
        rows.append(
            {
                "page": page,
                "measure": number,
                "automatic_count": len(predicted),
                "predicted": predicted,
                "truth_physical": physical[number],
                "truth_event": events[number],
                "score_physical": sc_physical,
                "score_event": sc_event,
            }
        )
    scorecard = {
        "run": "R213 p04/p05 blind prediction scored after freeze",
        "prediction": str(args.prediction),
        "prediction_sha256": sha256_file(args.prediction),
        "truth": str(truth_path),
        "truth_sha256": sha256_file(truth_path),
        "truth_overlay": str(args.truth_overlay) if args.truth_overlay else None,
        "canonical_truth": str(args.truth),
        "canonical_truth_sha256": sha256_file(args.truth),
        "truth_status": truth_status,
        "physical_unique_truth_summary": summarize(totals_physical),
        "xml_event_truth_summary": summarize(totals_event),
        "by_page": {
            page: {
                "physical_unique": summarize(values["physical"]),
                "xml_event": summarize(values["event"]),
            }
            for page, values in page_totals.items()
        },
        "per_measure": rows,
    }
    out.write_text(json.dumps(scorecard, ensure_ascii=False, indent=1), encoding="utf-8")
    print(
        json.dumps(
            {
                "prediction_sha256": scorecard["prediction_sha256"],
                "physical_unique_truth_summary": scorecard["physical_unique_truth_summary"],
                "xml_event_truth_summary": scorecard["xml_event_truth_summary"],
                "by_page": scorecard["by_page"],
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
