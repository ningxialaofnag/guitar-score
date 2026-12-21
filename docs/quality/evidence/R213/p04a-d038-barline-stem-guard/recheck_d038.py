#!/usr/bin/env python3
"""Zero-call D-038 recheck on the same frozen p06-p10 preprocessed images."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import cv2


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
sys.path.insert(0, str(ROOT / "tools/llm-omr/observation"))

from run_adjacent_probe import (  # noqa: E402
    NOTEHEAD_MIN_SPAN_STAFF_SPACES,
    _attached_notehead_span,
    detect_interior_barlines,
    detect_staff_lines,
)


RUNS = ROOT / "docs/quality/evidence/R213/runs"
PRE = HERE / "pre-fix"
TARGETS = (("p07", 2, 2886), ("p08", 3, 3505), ("p09", 1, 2804))


def read_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def main() -> None:
    before = {}
    for page in ("p07", "p08", "p09"):
        old = read_json(PRE / f"{page}-autolayout.json")
        new = read_json(RUNS / page / "autolayout.json")
        before[page] = {
            "measure_count": old["measure_count"],
            "per_system": [len(s["measures"]) for s in old["systems"]],
            "interior_bar_x": [
                [int(bar["x"]) for bar in system["interior_barlines"]]
                for system in old["systems"]
            ],
        }
        assert new["measure_count"] == 12
        assert [len(s["measures"]) for s in new["systems"]] == [2] * 6
    after_layout = {
        page: read_json(RUNS / page / "autolayout.json")
        for page in ("p06", "p07", "p08", "p09", "p10")
    }
    assert [after_layout[p]["measure_count"] for p in ("p06", "p10")] == [12, 12]

    rejected = []
    for page, system_no, false_x in TARGETS:
        old = read_json(PRE / f"{page}-autolayout.json")
        old_system = old["systems"][system_no - 1]
        old_bar = next(b for b in old_system["interior_barlines"] if int(b["x"]) == false_x)
        assert len(old_bar["parts"]) == 1
        candidate = old_bar["parts"][0]
        image = cv2.imread(old_system["image"], cv2.IMREAD_GRAYSCALE)
        assert image is not None
        rows, top, bottom = detect_staff_lines(image)
        span, runs = _attached_notehead_span(image, candidate, rows)
        threshold = NOTEHEAD_MIN_SPAN_STAFF_SPACES * (bottom - top) / 4.0
        assert span >= threshold
        new = after_layout[page]
        new_xs = [int(b["x"]) for b in new["systems"][system_no - 1]["interior_barlines"]]
        assert false_x not in new_xs
        rejected.append(
            {
                "page": page,
                "system": system_no,
                "x": false_x,
                "part_start": candidate["start"],
                "part_end": candidate["end"],
                "attached_notehead_span_px": span,
                "min_span_threshold_px": round(threshold, 3),
                "wide_attachment_runs_y": [list(run) for run in runs],
                "old_measure_count": old["measure_count"],
                "new_measure_count": new["measure_count"],
                "new_bar_x_in_system": new_xs,
            }
        )

    accepted = []
    max_retained_span = 0
    for page in ("p06", "p07", "p08", "p09", "p10"):
        for system in after_layout[page]["systems"]:
            image = cv2.imread(system["image"], cv2.IMREAD_GRAYSCALE)
            assert image is not None
            rows, top, bottom = detect_staff_lines(image)
            bars = system["interior_barlines"]
            accepted.append(
                {
                    "page": page,
                    "system": system["system"],
                    "bar_x": [int(b["x"]) for b in bars],
                    "measure_count": len(system["measures"]),
                }
            )
            for bar in bars:
                for candidate in bar["parts"]:
                    span, _ = _attached_notehead_span(image, candidate, rows)
                    max_retained_span = max(max_retained_span, span)

    # Regression scan on the other frozen pages also catches slurs/beams
    # crossing genuine bars (the widest retained case is p05 s1 x1770).
    all_pages_max_span = 0
    all_pages_max_ref = None
    for page in ("p02", "p03", "p04", "p05", "p06", "p07", "p08", "p09", "p10"):
        meta = read_json(RUNS / page / "preprocess/preprocess-meta.json")
        for saved in meta["systems"]:
            system_no = int(saved["id"])
            image = cv2.imread(
                str(RUNS / page / "preprocess" / f"{page}-system-{system_no:02d}.png"),
                cv2.IMREAD_GRAYSCALE,
            )
            rows, top, bottom = detect_staff_lines(image)
            for bar in detect_interior_barlines(image, top, bottom):
                for candidate in bar["parts"]:
                    span, runs = _attached_notehead_span(image, candidate, rows)
                    if span > all_pages_max_span:
                        all_pages_max_span = span
                        all_pages_max_ref = {
                            "page": page,
                            "system": system_no,
                            "bar_x": int(bar["x"]),
                            "span_px": span,
                            "wide_rows": [list(run) for run in runs],
                        }

    result = {
        "defect": "D-038",
        "date": "2026-12-22",
        "authorization": "P-04 A, first repair: D-038 before D-039 before D-041",
        "method": (
            "Same frozen 600dpi preprocessed system PNGs; detect_interior_barlines "
            "now rejects full-height strokes that are directly attached to a "
            "notehead-sized ink mass at non-staff rows; no model call and no "
            "prediction/truth/threshold change."
        ),
        "before_affected": before,
        "after": {
            "p06": after_layout["p06"]["measure_count"],
            "p07": after_layout["p07"]["measure_count"],
            "p08": after_layout["p08"]["measure_count"],
            "p09": after_layout["p09"]["measure_count"],
            "p10": after_layout["p10"]["measure_count"],
            "accepted_bars": accepted,
        },
        "rejected_false_barlines": rejected,
        "max_retained_attachment_span_px_p06_p10": max_retained_span,
        "max_retained_attachment_span_px_p02_p10": all_pages_max_span,
        "max_retained_attachment_reference": all_pages_max_ref,
        "min_ratio_notehead_span_guard": NOTEHEAD_MIN_SPAN_STAFF_SPACES,
        "new_model_calls": 0,
        "production_chain_touched": False,
        "predictions_truth_thresholds_modified": False,
    }
    out = HERE / "recheck.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(
        json.dumps(
            {
                "counts_before": {p: before[p]["measure_count"] for p in before},
                "counts_after": {p: after_layout[p]["measure_count"] for p in after_layout},
                "rejected_x": [r["x"] for r in rejected],
                "max_retained_attachment_span_px_p06_p10": max_retained_span,
                "max_retained_attachment_span_px_p02_p10": all_pages_max_span,
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
