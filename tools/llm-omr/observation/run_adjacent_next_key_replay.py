#!/usr/bin/env python3
"""Recompute p06/p07 pitch from frozen slice observations with system keys.

The generic first probe assumed the opening G-major key (+1 sharp) for every
system.  p06 m87 keeps that signature, but systems 2-6 and p07 all carry two
flats; ignoring the change produced wrong B/E/A spellings even though the
notehead geometry was unaffected.  The raw slice responses in r1 already
contain every visible notehead and measure-local accidental, so this script
replays with a visual key-signature map and makes zero provider calls.

The map below is read from the printed clef-following signature only:

* p06 system 1: one sharp (F#) -> key_fifths +1;
* p06 systems 2-6 and p07 systems 1-6: two flats (Bb, Eb) -> key_fifths -2.

No truth file is read.  The frozen r1 outputs and responses remain unchanged.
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
from run_p01 import sha256_file


DEFAULT_KEY_MAP: dict[str, list[int]] = {
    "p06": [1, -2, -2, -2, -2, -2],
    "p07": [-2, -2, -2, -2, -2, -2],
}


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r1/prediction.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r6-key-aware-replay",
    )
    parser.add_argument("--key-map", type=Path)
    parser.add_argument(
        "--measure-key-map",
        type=Path,
        help=(
            "optional JSON {page: {record_measure: key_fifths}} for a printed "
            "key change inside a system; overrides the per-system map only at "
            "the listed record numbers, before any physical reindexing"
        ),
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    key_map = (
        json.loads(args.key_map.read_text(encoding="utf-8"))
        if args.key_map
        else copy.deepcopy(DEFAULT_KEY_MAP)
    )
    measure_key_map = (
        json.loads(args.measure_key_map.read_text(encoding="utf-8"))
        if args.measure_key_map
        else None
    )
    base = json.loads(args.base.read_text(encoding="utf-8"))
    records: list[dict[str, Any]] = []
    for original in base["records"]:
        row = copy.deepcopy(original)
        page, measure, system = row["page"], int(row["measure"]), int(row["system"])
        signatures = key_map[page]
        if len(signatures) != 6:
            raise AssertionError(f"{page}: expected six system key signatures")
        key_fifths = int(signatures[system - 1])
        if measure_key_map is not None:
            key_fifths = int(
                measure_key_map.get(page, {}).get(str(measure), key_fifths)
            )
        left, crop_top, right, crop_bottom = map(int, row["source_rect_in_system"])
        image = cv2.imread(
            str(
                root
                / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
            ),
            cv2.IMREAD_GRAYSCALE,
        )[crop_top:crop_bottom, left:right]
        if image is None:
            raise FileNotFoundError(page)
        height, width = image.shape
        top = float(row["staff_top_in_crop"])
        bottom = float(row["staff_bottom_in_crop"])
        observations: list[dict[str, Any]] = []
        for view in row["views"]:
            a, z = map(float, view["view"])
            for note in view["reported"]:
                copied = dict(note)
                copied["x"] = (a + float(copied.pop("x", 0.0)) * (z - a)) / width
                copied["_view"] = view["part"]
                observations.append(copied)
        final, stats = measure_shape_first_v2(
            image,
            observations,
            top=top,
            bottom=bottom,
            key_fifths=key_fifths,
            safe_min_staff_position=-12,
            safe_max_staff_position=20,
            normal_filled_peak_min=17.0,
            dummy_cost=4.0,
            refine_normal_centroid=True,
        )
        auto = [item for item in final if item.get("pitch") and not item.get("uncertain")]
        predicted = [item["pitch"] for item in auto]
        row["key_fifths"] = key_fifths
        row["notes"] = final
        row["predicted"] = predicted
        row["stats"] = dict(stats)
        row["automatic"] = len(auto)
        records.append(row)
        print(f"{page} m{measure} key={key_fifths:+d}: auto={len(auto)}", flush=True)

    summary = {
        "run": "R213 p06/p07 key-aware zero-call replay of frozen r1 slice observations",
        "network_calls_for_replay": 0,
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "truth_used": False,
        "key_signature_map": key_map,
        "measure_key_overrides": measure_key_map,
        "key_signature_basis": "visually read printed clef-following signature on each system strip; no truth used",
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices",
        "measurement": base["summary"].get("measurement"),
        "automatic_totals": dict(
            sum(
                (Counter(row["stats"]) for row in records),
                Counter(),
            )
        ),
        "final_automatic": sum(len(row["predicted"]) for row in records),
        "per_measure": [
            {
                "page": row["page"],
                "measure": row["measure"],
                "key_fifths": row["key_fifths"],
                "automatic": row["automatic"],
                "predicted": row["predicted"],
            }
            for row in records
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(json.dumps({"final_automatic": summary["final_automatic"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
