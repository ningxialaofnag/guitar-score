#!/usr/bin/env python3
"""R213 p04/p05 stage 2: replay and pixel-only recovery, zero new model calls.

The same audited recovery rules used for p02/p03 are applied unchanged to the
already frozen p04/p05 local-slice observations:

1. an already matched single-contour hollow must satisfy the wide-ellipse
   signature, otherwise it is withheld;
2. an unclaimed normal filled core is admitted only with the strong peak /
   compact-core / area limits; an unclaimed single-contour hollow follows the
   same conservative wide-ellipse rule;
3. no truth file is read here.  Scoring against a designated truth is a
   separate read-only step.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import measure_shape_first_v2, shape_candidates
from run_adjacent_recovery import (
    _geometry_note,
    convert_all,
    plausible_single_hollow,
    recoverable_normal_filled,
)
from run_p01 import sha256_file


def _auto(notes: list[dict[str, Any]]) -> list[dict[str, Any]]:
    return [n for n in notes if n.get("pitch") and not n.get("uncertain")]


def wide_flat_beam_like(candidate: dict[str, Any]) -> bool:
    """Reject a wide, flat unclaimed core that lies on a thick beam.

    r5's admitted printed heads had core width 20..28 px.  On the new pages a
    thick horizontal beam can yield width 44 px, height 19 px and even two
    local maxima on the same merged core.  This pixel-shape guard rejects such
    unclaimed candidates; already reported/measured notes are untouched.
    """
    width = float(candidate.get("core_w", 0) or 0)
    height = float(candidate.get("core_h", 0) or 0)
    return bool(
        candidate.get("kind") == "filled"
        and candidate.get("shape_source") == "normal_distance_peak"
        and width >= 35.0
        and width / max(1.0, height) >= 1.8
    )


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    base_dir = root / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r1"
    parser.add_argument("--base", type=Path, default=base_dir / "prediction.json")
    parser.add_argument(
        "--out",
        type=Path,
        default=root / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r2-pixel-recovery",
    )
    parser.add_argument(
        "--guard-wide-flat-beam",
        action="store_true",
        help="apply the documented wide/flat unclaimed-core guard observed on p05 m77",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))
    records: list[dict[str, Any]] = []
    admissions: list[dict[str, Any]] = []
    guard_rejected: list[dict[str, Any]] = []
    rejected: list[dict[str, Any]] = []
    stage_totals: Counter[str] = Counter()
    totals: Counter[str] = Counter()
    for original in base["records"]:
        page = original["page"]
        measure = int(original["measure"])
        system = int(original["system"])
        left, crop_top, right, crop_bottom = map(int, original["source_rect_in_system"])
        image = cv2.imread(
            str(root / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )[crop_top:crop_bottom, left:right]
        height, width = image.shape
        top = float(original["staff_top_in_crop"])
        bottom = float(original["staff_bottom_in_crop"])
        key_fifths = int(original.get("key_fifths", 1))
        observations: list[dict[str, Any]] = []
        for view in original["views"]:
            a, z = map(float, view["view"])
            for note in view["reported"]:
                copied = dict(note)
                copied["x"] = (a + float(copied.pop("x", 0.0)) * (z - a)) / width
                copied["_view"] = view["part"]
                observations.append(copied)
        notes, stats = measure_shape_first_v2(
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
        before = [n.get("pitch") for n in _auto(notes)]
        if before != original["predicted"]:
            raise AssertionError(f"{page} m{measure}: deterministic base replay differs from frozen r1")
        notes = copy.deepcopy(notes)
        candidates = shape_candidates(image, normal_filled_peak_min=17.0)
        by_id = {c["id"]: c for c in candidates}

        for note in notes:
            cid = note.get("candidate_id")
            if not cid or note.get("uncertain"):
                continue
            candidate = by_id[cid]
            if (
                candidate["kind"] == "hollow"
                and candidate["shape_source"] == "single_white_contour"
                and not plausible_single_hollow(candidate)
            ):
                rejected.append(
                    {
                        "page": page,
                        "measure": measure,
                        "candidate_id": cid,
                        "previous_pitch": note.get("pitch"),
                        "reason": "single_white_contour_not_wide_ellipse",
                        "w": candidate.get("w"),
                        "h": candidate.get("h"),
                        "area": candidate.get("area"),
                        "ellipse_rms": candidate.get("ellipse_rms"),
                        "raw": note.get("raw"),
                    }
                )
                note.update(uncertain=True, pitch=None, reason="hollow_geometry_rejected")
        notes = convert_all(notes, top, bottom, key_fifths)

        claimed = {n.get("candidate_id") for n in notes if n.get("candidate_id")}
        for candidate in candidates:
            if candidate["id"] in claimed:
                continue
            kind = None
            if args.guard_wide_flat_beam and wide_flat_beam_like(candidate):
                guard_rejected.append(
                    {
                        "page": page,
                        "measure": measure,
                        "candidate_id": candidate["id"],
                        "reason": "wide_flat_unclaimed_core_on_beam",
                        "core_w": candidate.get("core_w"),
                        "core_h": candidate.get("core_h"),
                        "core_area": candidate.get("core_area"),
                        "peak_distance": candidate.get("peak_distance"),
                        "cx": candidate.get("cx"),
                        "cy": candidate.get("cy"),
                    }
                )
                continue
            if recoverable_normal_filled(candidate):
                kind = "filled_pixel_only"
            elif plausible_single_hollow(candidate):
                kind = "hollow_pixel_only"
            if kind is None:
                continue
            new = _geometry_note(candidate, top=top, bottom=bottom)
            if new is None:
                continue
            notes.append(new)
            admissions.append(
                {
                    "page": page,
                    "measure": measure,
                    "candidate_id": candidate["id"],
                    "kind": kind,
                    "cx": new["cx"],
                    "cy": new["cy"],
                    "position_float": new["position_float"],
                    "position_residual": new["position_residual"],
                    "peak_distance": candidate.get("peak_distance"),
                    "core_w": candidate.get("core_w"),
                    "core_h": candidate.get("core_h"),
                    "core_area": candidate.get("core_area"),
                    "w": candidate.get("w"),
                    "h": candidate.get("h"),
                    "area": candidate.get("area"),
                    "ellipse_rms": candidate.get("ellipse_rms"),
                }
            )
        notes = convert_all(notes, top, bottom, key_fifths)
        auto = _auto(notes)
        predicted = [n["pitch"] for n in auto]
        stage_totals["base_automatic"] += len(before)
        stage_totals["after_recovery_automatic"] += len(predicted)
        totals.update(stats)
        output_row = {
                **{
                    key: original[key]
                    for key in (
                        "page",
                        "measure",
                        "system",
                        "measure_in_system",
                        "source_rect_in_system",
                        "measure_x_window",
                        "staff_top_in_crop",
                        "staff_bottom_in_crop",
                        "image_shape",
                        "views",
                    )
                },
                "base_predicted": before,
                "notes": notes,
                "predicted": predicted,
                "stats": dict(stats),
                "automatic": len(auto),
            }
        output_row["key_fifths"] = key_fifths
        records.append(output_row)
        print(
            f"{page} m{measure}: {len(before)} -> {len(predicted)} "
            f"(+{sum(1 for a in admissions if a['page'] == page and a['measure'] == measure)})",
            flush=True,
        )

    summary = {
        "run": "R213 p04/p05 pixel-only guarded recovery on frozen slice observations",
        "network_calls_for_replay": 0,
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "recovery_rules": {
            "reject_implausible_single_contour_hollow": "same width/height/area/ellipse rule as adjacent r5",
            "admit_unclaimed_normal_filled": "peak>=17.0, core 15..45 x 12..80, core_area>=100; same as adjacent r5",
            "admit_unclaimed_single_hollow": "same compact wide-ellipse rule as adjacent r5",
            "wide_flat_beam_guard": args.guard_wide_flat_beam,
            "truth_used": False,
        },
        "stage_totals": dict(stage_totals),
        "automatic_totals_last_measurement": dict(totals),
        "final_automatic": sum(len(r["predicted"]) for r in records),
        "pixel_only_admissions": admissions,
        "rejected_hollow_matches": rejected,
        "rejected_wide_flat_beam_candidates": guard_rejected,
        "admissions_by_page": {
            page: sum(1 for item in admissions if item["page"] == page)
            for page in dict.fromkeys(row["page"] for row in records)
        },
        "per_measure": [
            {
                "page": row["page"],
                "measure": row["measure"],
                "base_automatic": len(row["base_predicted"]),
                "automatic": row["automatic"],
                "predicted": row["predicted"],
            }
            for row in records
        ],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(
        json.dumps(
            {k: summary[k] for k in ("stage_totals", "final_automatic", "admissions_by_page")},
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
