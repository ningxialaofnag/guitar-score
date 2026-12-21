#!/usr/bin/env python3
"""Zero-call replay of frozen adjacent-page reports with explicit measurement parameters.

The r1 probe is immutable input.  This script replays its saved raw reports and
images only; it does not read a provider, send requests, or edit source truth.
The parameter sweep and the chosen replay are written as separate evidence.
"""

from __future__ import annotations

import argparse
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import measure_shape_first_v2
from run_p01 import sha256_file
from run_p01_round2 import score
from run_p01_round3 import summarize


def replay_record(record: dict[str, Any], root: Path, *, peak_min: float, dummy_cost: float) -> dict[str, Any]:
    page = record["page"]
    sysno = int(record["system"])
    left, top, right, bottom = map(int, record["source_rect_in_page_preprocess"])
    path = root / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{sysno:02d}.png"
    image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)[top:bottom, left:right]
    height, width = image.shape
    observations: list[dict[str, Any]] = []
    for view in record["views"]:
        a, z = map(float, view["view_x"])
        for note in view["reported"]:
            copied = dict(note)
            copied["x"] = (a + float(copied.pop("x")) * (z - a)) / width
            copied["_view"] = view["part"]
            observations.append(copied)
    final, stats = measure_shape_first_v2(
        image,
        observations,
        top=float(record["staff_top_in_crop"]),
        bottom=float(record["staff_bottom_in_crop"]),
        key_fifths=1,
        safe_min_staff_position=-12,
        safe_max_staff_position=20,
        normal_filled_peak_min=peak_min,
        dummy_cost=dummy_cost,
    )
    auto = [n for n in final if n.get("pitch") and not n.get("uncertain")]
    predicted = [n["pitch"] for n in auto]
    sc_physical = score(predicted, record["truth_physical"])
    sc_event = score(predicted, record["truth_event"])
    return {
        **record,
        "notes": final,
        "predicted": predicted,
        "score_physical": sc_physical,
        "score_event": sc_event,
        "stats": dict(stats),
        "replay_parameters": {"normal_filled_peak_min": peak_min, "dummy_cost": dummy_cost},
    }


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-adjacent-r1")
    parser.add_argument("--out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-adjacent-r2")
    parser.add_argument("--normal-filled-peak-min", type=float, default=17.0)
    parser.add_argument("--dummy-cost", type=float, default=4.0)
    parser.add_argument("--skip-sweep", action="store_true")
    args = parser.parse_args()
    base = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    args.out.mkdir(parents=True, exist_ok=True)

    if not args.skip_sweep:
        sweep = []
        for peak_min, dummy_cost in [
            (17.5, 3.2), (17.2, 3.2), (17.0, 3.2),
            (16.5, 3.2), (16.0, 3.2),
            (17.0, 3.8), (17.0, 4.0), (17.0, 4.5), (17.0, 5.0), (17.0, 6.0),
        ]:
            totals_p: Counter[str] = Counter()
            totals_stats: Counter[str] = Counter()
            rows = []
            for record in base["records"]:
                r = replay_record(record, root, peak_min=peak_min, dummy_cost=dummy_cost)
                totals_p.update(r["score_physical"])
                totals_stats.update(r["stats"])
                rows.append({"page": r["page"], "measure": r["measure"], "exact": r["score_physical"]["exact_matches"], "predicted": r["score_physical"]["predicted"], "wrong_extra": r["score_physical"]["wrong_automatic_or_extra"]})
            sweep.append({"normal_filled_peak_min": peak_min, "dummy_cost": dummy_cost, "physical": summarize(totals_p), "stats": dict(totals_stats), "per_measure": rows})
            print(f"sweep peak={peak_min} dummy={dummy_cost}: {summarize(totals_p)}", flush=True)
        (args.out / "parameter-sweep.json").write_text(json.dumps({"network_calls": 0, "runs": sweep}, ensure_ascii=False, indent=1), encoding="utf-8")

    records = []
    tp: Counter[str] = Counter()
    te: Counter[str] = Counter()
    ts: Counter[str] = Counter()
    for record in base["records"]:
        r = replay_record(record, root, peak_min=args.normal_filled_peak_min, dummy_cost=args.dummy_cost)
        records.append(r)
        tp.update(r["score_physical"])
        te.update(r["score_event"])
        ts.update(r["stats"])
        print(f"{r['page']} m{r['measure']}: {r['score_physical']['exact_matches']}/{r['score_physical']['truth']} pred={len(r['predicted'])}", flush=True)
    summary = {
        "run": "R213 adjacent pages r2, cached response measurement replay",
        "scope": base["summary"]["scope"],
        "model": base["summary"]["model"],
        "thinking": base["summary"]["thinking"],
        "network_calls": 0,
        "baseline_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "truth_source_sha256": base["summary"]["truth_source_sha256"],
        "parameter_changes_vs_r1": {
            "normal_filled_peak_min": {"before": 17.5, "after": args.normal_filled_peak_min},
            "association_dummy_cost": {"before": 3.2, "after": args.dummy_cost},
        },
        "rationale": "r1 zero-call sweep: normal thick cores at peaks 17.18-17.49 px with normal geometry were excluded; dense groups' coarse reports are compressed left relative to measured heads and dummy 3.2 prefers dropping a report. Chosen replay uses the already-established p01 dense dummy ceiling 4.0 and the lowest plateau peak ceiling 17.0. No production gate or truth changed.",
        "parameter_sweep_file": "parameter-sweep.json" if not args.skip_sweep else None,
        "physical_unique_truth_summary": summarize(tp),
        "xml_event_truth_summary": summarize(te),
        "automatic_totals": dict(ts),
        "per_measure": [{"page": r["page"], "measure": r["measure"], "predicted": r["predicted"], "score_physical": r["score_physical"], "score_event": r["score_event"], "stats": r["stats"]} for r in records],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: summary[k] for k in ["physical_unique_truth_summary", "xml_event_truth_summary", "automatic_totals"]}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
