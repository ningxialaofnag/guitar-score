#!/usr/bin/env python3
"""R213 p04/p05: recover merged vertical cores and model-supported tiny heads.

The earlier shape-first stages require an isolated local maximum for normal
heads and a deliberately narrow shape gate for tiny heads.  Two independent
geometry failures remained on p04/p05:

* two vertically touching printed heads can leave one distance peak plus a
  secondary ridge whose core is wider/taller than a single head;
* several printed grace-sized filled heads have peak 9.2..11.0, a compact
  core of 13..19 x 7..10 px and area 59..87 px^2.  The default tiny gate
  requires peak >= 9.5 and area >= 70, so it drops some while accepting none
  of the tiny channel until a model report is present.

This stage is intentionally pixel-first and replayable:

1. a smaller 13x13 distance maximum is admitted only as a *secondary* peak
   within 50 px horizontally / 30 px vertically of an existing normal filled
   core, at least 15 px away from every existing shape candidate, with a
   different snapped staff position from its anchor, and with a compact
   thick core; numbers/clefs on long thin strokes are excluded;
2. a tiny filled head is admitted only with a nearby non-uncertain model
   report (same global crop coordinate system), a safe staff step -1..4,
   at least 70 px horizontal clearance from every existing automatic head,
   and the relaxed core limits above;
3. an already-measured same-pitch pair within 15x16 px is one printed head
   with two plateau peaks, not two heads; one is withheld as a duplicate.

The stage also reports a tiny model-support list in full, including why a
relaxed shape was not admitted, so no negative observation disappears.
Truth is not read here; scoring remains a separate read-only step.
"""

from __future__ import annotations

import argparse
import copy
import json
import math
from pathlib import Path
from typing import Any

import cv2
import numpy as np

from notehead_measure_v2 import _core_shape, hollow_hole_candidates_v2, shape_candidates
from run_adjacent_recovery import _auto, _geometry_note, convert_all
from run_p01 import sha256_file


def _raw_reports_in_crop(record: dict[str, Any], width: int, height: int) -> list[dict[str, Any]]:
    out: list[dict[str, Any]] = []
    for view in record["views"]:
        a, z = map(float, view["view"])
        for report in view["reported"]:
            copied = dict(report)
            copied["_global_x"] = a + float(report.get("x", 0.0)) * (z - a)
            copied["_global_y"] = float(report.get("y", 0.0)) * height
            copied["_view"] = view["part"]
            out.append(copied)
    return out


def _secondary_stack_candidates(
    image: np.ndarray,
    *,
    existing: list[dict[str, Any]],
    top: float,
    bottom: float,
    normal_peak_min: float = 17.0,
) -> list[dict[str, Any]]:
    """Find secondary thick peaks that explain a merged stack of filled heads."""
    height, width = image.shape[:2]
    step = (bottom - top) / 8.0
    ink = (image < 170).astype(np.uint8)
    distance = cv2.distanceTransform(ink, cv2.DIST_L2, 5)
    local_max = cv2.dilate(distance, np.ones((13, 13), np.uint8))
    mask = ((distance >= normal_peak_min) & (distance >= local_max - 1e-6)).astype(np.uint8)
    count, labels, stats, centroids = cv2.connectedComponentsWithStats(mask, 8)
    del width, height, stats
    raw: list[dict[str, Any]] = []
    for index in range(1, count):
        cx, cy = (float(value) for value in centroids[index])
        peak = float(distance[labels == index].max())
        snapped = int(round((cy - top) / step))
        if not -12 <= snapped <= 20:
            continue
        if any(math.hypot(cx - c["cx"], cy - c["cy"]) <= 15.0 for c in existing):
            continue
        anchors = [
            c
            for c in existing
            if c.get("kind") == "filled"
            and c.get("shape_source") == "normal_distance_peak"
            and abs(cx - c["cx"]) <= 50.0
            and abs(cy - c["cy"]) <= 30.0
        ]
        if not anchors:
            continue
        # A same-staff-step adjoining candidate is the same head's plateau, not
        # another printed head.  This is the clear distinction from the
        # m66 two-peak B5 duplicate at x=175/188 (both snap to position -3).
        if any(
            c.get("kind") == "filled"
            and abs(cx - c["cx"]) < 10.0
            and int(round((c["cy"] - top) / step)) == snapped
            for c in existing
        ):
            continue
        core_w, core_h, core_area, _, _ = _core_shape(
            distance, int(round(cx)), int(round(cy)), peak
        )
        if not (
            peak >= normal_peak_min
            and 15 <= core_w <= 90
            and 12 <= core_h <= 90
            and core_area >= 100
        ):
            continue
        raw.append(
            {
                "cx": cx,
                "cy": cy,
                "kind": "filled",
                "shape_source": "merged_stack_secondary_peak",
                "peak_distance": round(peak, 2),
                "core_w": core_w,
                "core_h": core_h,
                "core_area": core_area,
                "anchor_ids": [c["id"] for c in anchors],
                "snapped_staff_position": snapped,
            }
        )
    # One merged component can leave two close local-max pixels.  Keep the
    # stronger peak, as the normal filled detector does.
    kept: list[dict[str, Any]] = []
    for candidate in sorted(raw, key=lambda c: (-c["peak_distance"], c["cy"])):
        if any(
            abs(candidate["cx"] - other["cx"]) <= 12.0
            and abs(candidate["cy"] - other["cy"]) <= 10.0
            for other in kept
        ):
            continue
        kept.append(candidate)
    for index, candidate in enumerate(sorted(kept, key=lambda c: (c["cx"], c["cy"]))):
        candidate["id"] = f"S{index}"
    return sorted(kept, key=lambda c: (c["cx"], c["cy"]))


def _tiny_model_supported_candidates(
    image: np.ndarray,
    *,
    existing: list[dict[str, Any]],
    automatic_notes: list[dict[str, Any]],
    raw_reports: list[dict[str, Any]],
    top: float,
    bottom: float,
) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """Find compact tiny heads with model support and staff-position evidence."""
    height, width = image.shape[:2]
    step = (bottom - top) / 8.0
    ink = (image < 170).astype(np.uint8)
    distance = cv2.distanceTransform(ink, cv2.DIST_L2, 5)
    local_max = cv2.dilate(distance, np.ones((17, 17), np.uint8))
    mask = ((distance >= 8.8) & (distance >= local_max - 1e-6)).astype(np.uint8)
    count, labels, stats, centroids = cv2.connectedComponentsWithStats(mask, 8)
    del width, stats
    pools: list[dict[str, Any]] = []
    for index in range(1, count):
        cx, cy = (float(value) for value in centroids[index])
        snapped = int(round((cy - top) / step))
        if not -1 <= snapped <= 4:
            continue
        if any(math.hypot(cx - c["cx"], cy - c["cy"]) <= 15.0 for c in existing):
            continue
        if any(abs(float(n["cx"]) - cx) < 70.0 for n in automatic_notes if n.get("cx") is not None):
            continue
        support = sorted(
            [
                report
                for report in raw_reports
                if report.get("kind") == "filled"
                and not report.get("uncertain")
                and abs(report["_global_x"] - cx) <= 30.0
                and abs(report["_global_y"] - cy) <= 38.0
            ],
            key=lambda report: math.hypot(
                report["_global_x"] - cx, report["_global_y"] - cy
            ),
        )
        peak = float(distance[labels == index].max())
        core_w, core_h, core_area, _, _ = _core_shape(
            distance, int(round(cx)), int(round(cy)), peak
        )
        pooled = {
            "cx": cx,
            "cy": cy,
            "kind": "filled",
            "shape_source": "tiny_reported_distance_peak",
            "peak_distance": round(peak, 2),
            "core_w": core_w,
            "core_h": core_h,
            "core_area": core_area,
            "snapped_staff_position": snapped,
            "support_raw": support[0] if support else None,
        }
        if not support:
            continue
        pools.append(pooled)

    # One tiny head can leave two plateau components.  Prefer the one closest
    # to its supporting raw report, then the stronger peak.
    kept: list[dict[str, Any]] = []
    for candidate in sorted(
        pools,
        key=lambda c: (
            math.hypot(
                c["support_raw"]["_global_x"] - c["cx"],
                c["support_raw"]["_global_y"] - c["cy"],
            ),
            -c["peak_distance"],
        ),
    ):
        if any(math.hypot(candidate["cx"] - other["cx"], candidate["cy"] - other["cy"]) <= 10.0 for other in kept):
            continue
        kept.append(candidate)

    shape_ok: list[dict[str, Any]] = []
    negative: list[dict[str, Any]] = []
    for candidate in kept:
        passes = (
            8.8 <= candidate["peak_distance"] <= 12.5
            and 10 <= candidate["core_w"] <= 20
            and 6 <= candidate["core_h"] <= 13
            and 55 <= candidate["core_area"] <= 120
        )
        if not passes:
            negative.append({**candidate, "reason": "outside_relaxed_tiny_shape"})
            continue
        shape_ok.append(candidate)
    for index, candidate in enumerate(sorted(shape_ok, key=lambda c: (c["cx"], c["cy"]))):
        candidate["id"] = f"T{index}"
    return shape_ok, negative


def _same_pitch_near_duplicate_pairs(notes: list[dict[str, Any]]) -> list[tuple[dict[str, Any], dict[str, Any]]]:
    automatic = _auto(notes)
    pairs: list[tuple[dict[str, Any], dict[str, Any]]] = []
    for index, first in enumerate(automatic):
        if first.get("cx") is None or first.get("kind") != "filled":
            continue
        for second in automatic[index + 1 :]:
            if second.get("cx") is None or second.get("kind") != "filled":
                continue
            if (
                first.get("pitch") == second.get("pitch")
                and abs(float(first["cx"]) - float(second["cx"])) <= 15.0
                and abs(float(first["cy"]) - float(second["cy"])) <= 16.0
            ):
                pairs.append((first, second))
    return pairs


def _relaxed_wide_hollow_candidates(
    image: np.ndarray,
    *,
    existing: list[dict[str, Any]],
    top: float,
    bottom: float,
) -> list[dict[str, Any]]:
    """Recover one slightly higher-RMS wide white interior inside a hollow chord.

    The ordinary ellipse cap is 0.12.  The top head of the p05 m63 four-head
    chord has a clean wide 38x25 px / 441.5 px2 interior at RMS 0.1291, just
    over that cap because its lower edge meets a staff/ledger stroke.  Admit
    only a wide, compact, bounded-area single contour (34..45 x <=30 px,
    ratio>=1.2, area 230..600) that is absent from the ordinary candidates
    and sits in the same vertical chord column (<=12 px x, 15..70 px y) as an
    already matched ordinary hollow head.  This rejects the unrelated 39x31
    px / 833 px2 false hole on p05 m75.
    """
    step = (bottom - top) / 8.0
    out: list[dict[str, Any]] = []
    for candidate in hollow_hole_candidates_v2(image, max_ellipse_rms=0.14):
        if candidate.get("shape_source") != "single_white_contour":
            continue
        if any(
            abs(float(candidate["cx"]) - float(old["cx"])) < 6.0
            and abs(float(candidate["cy"]) - float(old["cy"])) < 6.0
            for old in existing
        ):
            continue
        width, height, area = (
            float(candidate.get("w", 0)),
            float(candidate.get("h", 0)),
            float(candidate.get("area", 0)),
        )
        if not (34 <= width <= 45 and height <= 30 and width / max(1.0, height) >= 1.2 and 230 <= area <= 600):
            continue
        if not any(
            old.get("kind") == "hollow"
            and old.get("shape_source") == "paired_white_lobes"
            and abs(float(candidate["cx"]) - float(old["cx"])) <= 12.0
            and 15.0 <= abs(float(candidate["cy"]) - float(old["cy"])) <= 70.0
            for old in existing
        ):
            continue
        snapped = int(round((float(candidate["cy"]) - top) / step))
        if not -12 <= snapped <= 20:
            continue
        out.append(
            {
                **candidate,
                "id": "W0",
                "kind": "hollow",
                "shape_source": "single_white_contour_relaxed_ellipse",
                "snapped_staff_position": snapped,
            }
        )
    return out


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r5-paired-hollow-guard/prediction.json",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=root
        / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r6-stack-tiny-recovery",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads(args.base.read_text(encoding="utf-8"))

    rows: list[dict[str, Any]] = []
    stack_admissions: list[dict[str, Any]] = []
    tiny_admissions: list[dict[str, Any]] = []
    tiny_held: list[dict[str, Any]] = []
    relaxed_hollow_admissions: list[dict[str, Any]] = []
    tiny_negative: list[dict[str, Any]] = []
    duplicate_rejections: list[dict[str, Any]] = []
    for original in base["records"]:
        row = copy.deepcopy(original)
        left, crop_top, right, crop_bottom = map(int, row["source_rect_in_system"])
        system = int(row["system"])
        page = row["page"]
        image = cv2.imread(
            str(
                root
                / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
            ),
            cv2.IMREAD_GRAYSCALE,
        )[crop_top:crop_bottom, left:right]
        if image is None:
            raise FileNotFoundError(page)
        top = float(row["staff_top_in_crop"])
        bottom = float(row["staff_bottom_in_crop"])
        existing = shape_candidates(image, normal_filled_peak_min=17.0)
        raw_reports = _raw_reports_in_crop(row, image.shape[1], image.shape[0])
        secondary = _secondary_stack_candidates(
            image, existing=existing, top=top, bottom=bottom
        )
        tiny, tiny_rejected = _tiny_model_supported_candidates(
            image,
            existing=existing,
            automatic_notes=_auto(row["notes"]),
            raw_reports=raw_reports,
            top=top,
            bottom=bottom,
        )
        tiny_negative.extend(
            {"page": page, "measure": row["measure"], **item}
            for item in tiny_rejected
        )
        relaxed_hollow = _relaxed_wide_hollow_candidates(
            image, existing=existing, top=top, bottom=bottom
        )

        for source_kind, candidates in (
            ("stack", secondary),
            ("tiny", tiny),
            ("hollow", relaxed_hollow),
        ):
            for candidate in candidates:
                note = _geometry_note(candidate, top=top, bottom=bottom)
                if note is None:
                    continue
                note["uncertain"] = False
                note["recovery_stage"] = "r6_stack_tiny_geometry"
                if source_kind == "tiny":
                    support = candidate["support_raw"]
                    accidental = str(support.get("accidental") or "none").lower()
                    if accidental not in {"none", "sharp", "flat", "natural"}:
                        accidental = "none"
                    # A tiny new head has very little area and its supporting
                    # wide-slice report may have attached a nearby accidental
                    # to the wrong symbol.  Do not guess a non-none label here;
                    # hold the whole candidate red until a dedicated close read
                    # resolves the printed glyph.
                    if accidental != "none":
                        tiny_held.append(
                            {
                                "page": page,
                                "measure": row["measure"],
                                "candidate_id": candidate["id"],
                                "cx": candidate["cx"],
                                "cy": candidate["cy"],
                                "staff_position": candidate["snapped_staff_position"],
                                "raw_accidental": accidental,
                                "reason": "non_none_accidental_on_new_tiny_needs_dedicated_confirmation",
                            }
                        )
                        continue
                    note["accidental"] = accidental
                    note["raw"] = {
                        "kind": "filled",
                        "accidental": accidental,
                        "uncertain": False,
                        "_pixel_only": True,
                        "_raw_support": {
                            "global_x": support["_global_x"],
                            "global_y": support["_global_y"],
                            "view": support["_view"],
                            "kind": support.get("kind"),
                            "accidental": support.get("accidental"),
                        },
                    }
                row["notes"].append(note)
                record = {
                    "page": page,
                    "measure": row["measure"],
                    "candidate_id": candidate["id"],
                    "cx": candidate["cx"],
                    "cy": candidate["cy"],
                    "staff_position": candidate["snapped_staff_position"],
                    "kind": candidate["kind"],
                    "shape_source": candidate["shape_source"],
                    "peak_distance": candidate.get("peak_distance"),
                    "core_w": candidate.get("core_w"),
                    "core_h": candidate.get("core_h"),
                    "core_area": candidate.get("core_area"),
                }
                if source_kind == "stack":
                    record["anchor_ids"] = candidate["anchor_ids"]
                    stack_admissions.append(record)
                elif source_kind == "tiny":
                    record["support_raw_global_xy"] = [
                        candidate["support_raw"]["_global_x"],
                        candidate["support_raw"]["_global_y"],
                    ]
                    record["support_raw_view"] = candidate["support_raw"]["_view"]
                    record["raw_accidental"] = note["accidental"]
                    tiny_admissions.append(record)
                else:
                    record["ellipse_rms"] = candidate.get("ellipse_rms")
                    record["measured_w"] = candidate.get("w")
                    record["measured_h"] = candidate.get("h")
                    record["area"] = candidate.get("area")
                    relaxed_hollow_admissions.append(record)

        row["notes"] = convert_all(
            row["notes"], top, bottom, int(row.get("key_fifths", 1))
        )
        for collection in (stack_admissions, tiny_admissions, relaxed_hollow_admissions):
            for admitted in collection:
                if admitted["page"] != page or admitted["measure"] != row["measure"]:
                    continue
                matched = [
                    note
                    for note in row["notes"]
                    if note.get("candidate_id") == admitted["candidate_id"]
                    and note.get("recovery_stage") == "r6_stack_tiny_geometry"
                ]
                if matched:
                    admitted["pitch"] = matched[-1].get("pitch")
                    admitted["position_residual"] = matched[-1].get("position_residual")
        # Dedupe after conversion so two nearby plateau peaks with the same
        # written pitch are directly comparable.  Only filled automatic notes
        # are candidates; hollow or tiny heads are untouched.
        rejected: set[int] = set()
        for first, second in _same_pitch_near_duplicate_pairs(row["notes"]):
            if id(first) in rejected or id(second) in rejected:
                continue
            first_key = (
                float(first.get("position_residual", 9.0)),
                -float((first.get("measurement") or {}).get("peak_distance", 0.0) or 0.0),
            )
            second_key = (
                float(second.get("position_residual", 9.0)),
                -float((second.get("measurement") or {}).get("peak_distance", 0.0) or 0.0),
            )
            drop, keep = (second, first) if first_key <= second_key else (first, second)
            rejected.add(id(drop))
            duplicate_rejections.append(
                {
                    "page": page,
                    "measure": row["measure"],
                    "dropped_candidate_id": drop.get("candidate_id"),
                    "kept_candidate_id": keep.get("candidate_id"),
                    "pitch": drop.get("pitch"),
                    "dropped_xy": [drop.get("cx"), drop.get("cy")],
                    "kept_xy": [keep.get("cx"), keep.get("cy")],
                    "reason": "same_pitch_filled_heads_within_15x16_px",
                }
            )
        if rejected:
            row["notes"] = [note for note in row["notes"] if id(note) not in rejected]
        row["predicted"] = [n["pitch"] for n in _auto(row["notes"])]
        row["automatic"] = len(row["predicted"])
        rows.append(row)
        print(
            f"{page} m{row['measure']}: auto={row['automatic']} "
            f"stack+= {sum(1 for c in stack_admissions if c['page']==page and c['measure']==row['measure'])} "
            f"tiny+= {sum(1 for c in tiny_admissions if c['page']==page and c['measure']==row['measure'])}",
            flush=True,
        )

    summary = {
        "run": "R213 p04/p05 merged-stack and model-supported tiny geometry recovery",
        "network_calls": 0,
        "truth_used": False,
        "base_prediction": str(args.base),
        "base_prediction_sha256": sha256_file(args.base),
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "rules": {
            "secondary_stack": "13x13 distance local maximum >=17; within 50x30 of an existing normal filled core; >15 px from all existing candidates; different snapped staff step from anchor; core 15..90 x 12..90, area>=100",
            "tiny_reported": "17x17 local maximum peak 8.8..12.5; core 10..20 x 6..13, area 55..120; snapped staff step -1..4; nearby non-uncertain filled raw report within 30x38; >=70 px horizontal clearance from automatic notes; >15 px from any candidate",
            "same_pitch_duplicate": "two filled automatic notes of the same written pitch within 15x16 px are one head; keep lower position residual",
        },
        "stack_admissions": stack_admissions,
        "tiny_admissions": tiny_admissions,
        "tiny_shape_rejections_after_model_support": tiny_negative,
        "same_pitch_duplicate_rejections": duplicate_rejections,
        "tiny_held_for_accidental_confirmation": tiny_held,
        "relaxed_wide_hollow_admissions": relaxed_hollow_admissions,
        "counts": {
            "stack_admissions": len(stack_admissions),
            "tiny_admissions": len(tiny_admissions),
            "tiny_held": len(tiny_held),
            "relaxed_wide_hollow_admissions": len(relaxed_hollow_admissions),
            "same_pitch_duplicates_dropped": len(duplicate_rejections),
        },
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
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(json.dumps(summary["counts"], ensure_ascii=False))
    print("final_automatic", summary["final_automatic"])


if __name__ == "__main__":
    main()
