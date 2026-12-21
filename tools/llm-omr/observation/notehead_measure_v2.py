"""Shape-first pixel measurement v2 for the R213 p01 observation prototype.

The v1 pipeline used the model's reported ``kind`` to select a measurement
channel: ``hollow`` reports searched enclosed white interiors first, while
``filled`` reports used a row-width profile after removing long horizontal
strokes.  The round-3 audit showed two structural failures in that design:

* a wrong model kind blocked the correct pixel channel (for example a real
  open head reported as filled, or a black diamond reported as hollow);
* row profiles merged vertically adjacent heads, kept staff/ledger strokes
  belonging to another symbol, or used only one lobe of a filled oval.

This module keeps the same untouched source pixels and the same model
responses, but measures shape independently of the model's kind label:

* filled noteheads are compact thick ink cores found by the distance
  transform.  Two touching printed heads retain separate local maxima;
  thin staff lines, stems and beams do not produce a core.  A diamond whose
  core joins its stem is accepted separately only when the merged core
  retains the bounded elongated geometry of a notehead (not a round clef
  loop), and a low tiny peak on an already-detected hollow rim is duplicate;
* hollow noteheads are compact, ellipse-like white interiors surrounded by
  ink.  Irregular negative space enclosed by a stem, staff line and a
  neighbouring head is rejected;
* every coarse model report is paired one-to-one, inside its own view, to the
  nearest shape candidate; a model's ``filled`` label may be overridden by a
  hollow candidate only when that hollow's white interior is a horizontal
  notehead oval (width > height), never by a vertical white gap.  Overlapping
  views that resolve to the same physical candidate are collapsed afterwards.

The model still supplies only approximate positions, the visible accidental
and an uncertainty flag.  The pitch position comes from the measured shape
centre and the fixed staff geometry.  Unmatched or uncertain reports stay
red.
"""

from __future__ import annotations

import math
from collections import Counter
from typing import Any

import cv2
import numpy as np


TINY_FILLED_PEAK_MIN = 9.5
NORMAL_FILLED_PEAK_MIN = 17.5
DIAMOND_PEAK_MIN = 14.0
STEM_JOINED_DIAMOND_PEAK_MAX = 18.0
STEM_JOINED_DIAMOND_MIN_CORE_SIDE = 12
STEM_JOINED_DIAMOND_MAX_CORE_SIDE = 24
STEM_JOINED_DIAMOND_MIN_LONG_SIDE = 18
STEM_JOINED_DIAMOND_MAX_AREA = 180.0
TINY_HOLLOW_RIM_MARGIN = 3.0
HOLLOW_MAX_ELLIPSE_RMS = 0.12
HOLLOW_PAIR_MIN_AREA = 190.0
SAFE_MIN_STAFF_POSITION = -8
SAFE_MAX_STAFF_POSITION = 17
MAX_POSITION_RESIDUAL = 0.48

MATCH_MAX_DX = 95.0
MATCH_MAX_DY = 170.0
MATCH_DX_SCALE = 50.0
MATCH_DY_SCALE = 65.0
MATCH_DUMMY_COST = 3.2


def _ellipse_residual(contour: np.ndarray) -> float:
    """RMS radial departure of a white contour from its best-fit ellipse."""
    if len(contour) < 5:
        return float("inf")
    try:
        (ex, ey), (d1, d2), angle = cv2.fitEllipse(contour)
    except cv2.error:
        return float("inf")
    a, b = d1 / 2.0, d2 / 2.0
    if a <= 0 or b <= 0:
        return float("inf")
    ca, sa = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    pts = contour.reshape(-1, 2).astype(float)
    dx, dy = pts[:, 0] - ex, pts[:, 1] - ey
    u = dx * ca + dy * sa
    v = -dx * sa + dy * ca
    radii = np.sqrt((u / a) ** 2 + (v / b) ** 2)
    return float(np.sqrt(np.mean((radii - 1.0) ** 2)))


def hollow_hole_candidates_v2(
    image: np.ndarray,
    *,
    pair_min_area: float = HOLLOW_PAIR_MIN_AREA,
    max_ellipse_rms: float = HOLLOW_MAX_ELLIPSE_RMS,
) -> list[dict[str, Any]]:
    """Return compact, ellipse-like white interiors of printed hollow heads.

    Single interiors must fit an ellipse closely (RMS <= 0.12); the v1
    false positives were irregular spaces bounded by a stem, staff line and a
    nearby head, not interiors of a ring.  White lobes split by a staff line
    keep the v1 lobe-pairing geometry, with a slightly stronger minimum area
    to reject small noise pairs.
    """
    ink = (image < 170).astype(np.uint8) * 255
    # Keep every boundary pixel: the ellipse residual is a shape test, not
    # just a polygon approximation test.  CHAIN_APPROX_SIMPLE can move the
    # residual of a real lens across the threshold and let an irregular
    # negative-space hole through.
    contours, hierarchy = cv2.findContours(
        ink, cv2.RETR_CCOMP, cv2.CHAIN_APPROX_NONE
    )
    if hierarchy is None:
        return []
    found: list[dict[str, Any]] = []
    fragments: list[dict[str, Any]] = []
    for index, contour in enumerate(contours):
        if hierarchy[0][index][3] == -1:
            continue
        x, y, width, height = cv2.boundingRect(contour)
        area = float(cv2.contourArea(contour))
        moments = cv2.moments(contour)
        if moments["m00"] == 0:
            continue
        if 200 <= area <= 1000 and 20 <= width <= 55 and 15 <= height <= 38:
            residual = _ellipse_residual(contour)
            if residual <= max_ellipse_rms:
                found.append(
                    {
                        "cx": float(moments["m10"] / moments["m00"]),
                        "cy": float(moments["m01"] / moments["m00"]),
                        "w": int(width),
                        "h": int(height),
                        "area": area,
                        "shape_source": "single_white_contour",
                        "ellipse_rms": round(residual, 4),
                    }
                )
        elif 30 <= area <= 400 and 10 <= width <= 45 and 3 <= height <= 16:
            fragments.append(
                {
                    "cx": float(moments["m10"] / moments["m00"]),
                    "cy": float(moments["m01"] / moments["m00"]),
                    "x": int(x),
                    "y": int(y),
                    "w": int(width),
                    "h": int(height),
                    "area": area,
                }
            )

    pairs: list[tuple[float, int, int]] = []
    for upper_index, upper in enumerate(fragments):
        for lower_index, lower in enumerate(fragments):
            if upper_index == lower_index:
                continue
            dy = lower["cy"] - upper["cy"]
            dx = upper["cx"] - lower["cx"]
            if not (8.0 <= dy <= 26.0 and -6.0 <= dx <= 28.0):
                continue
            left = min(upper["x"], lower["x"])
            top = min(upper["y"], lower["y"])
            right = max(upper["x"] + upper["w"], lower["x"] + lower["w"])
            bottom = max(upper["y"] + upper["h"], lower["y"] + lower["h"])
            width, height = right - left, bottom - top
            area = upper["area"] + lower["area"]
            if not (
                17 <= width <= 55
                and 18 <= height <= 40
                and min(width, height) / max(width, height) >= 0.55
                and area >= 150
            ):
                continue
            score = math.sqrt(dy * dy + dx * dx)
            pairs.append((score, upper_index, lower_index))
    pairs.sort()
    used_fragments: set[int] = set()
    for _, upper_index, lower_index in pairs:
        if upper_index in used_fragments or lower_index in used_fragments:
            continue
        used_fragments.update((upper_index, lower_index))
        group = [fragments[upper_index], fragments[lower_index]]
        left = min(part["x"] for part in group)
        top = min(part["y"] for part in group)
        right = max(part["x"] + part["w"] for part in group)
        bottom = max(part["y"] + part["h"] for part in group)
        width, height = right - left, bottom - top
        total_area = sum(part["area"] for part in group)
        if total_area < pair_min_area:
            continue
        found.append(
            {
                "cx": sum(part["cx"] * part["area"] for part in group) / total_area,
                "cy": sum(part["cy"] * part["area"] for part in group) / total_area,
                "w": int(width),
                "h": int(height),
                "area": float(total_area),
                "shape_source": "paired_white_lobes",
            }
        )
    return sorted(found, key=lambda item: (item["cx"], item["cy"]))


def _core_shape(
    distance: np.ndarray, x: int, y: int, peak: float
) -> tuple[int, int, int, float, float]:
    """Bounding box and centroid of the thick core around one peak."""
    core = (distance >= max(6.0, peak * 0.7)).astype(np.uint8)
    count, labels, stats, centroids = cv2.connectedComponentsWithStats(core, 8)
    label = int(labels[y, x])
    if label <= 0:
        return 0, 0, 0, float(x), float(y)
    _, _, width, height, area = map(int, stats[label])
    cx, cy = centroids[label]
    return width, height, area, float(cx), float(cy)


def filled_core_candidates_v2(
    image: np.ndarray,
    *,
    normal_peak_min: float = NORMAL_FILLED_PEAK_MIN,
) -> list[dict[str, Any]]:
    """Find compact filled ink cores with a distance transform.

    Normal filled heads peak at about 18-24 px from the nearest background;
    the dark diamond heads peak near 15-16 px and are recognised by their
    compact core box.  Small printed grace heads peak near 10 px and remain
    candidates too.  Thin strokes never reach the minimum peak.
    """
    ink = (image < 170).astype(np.uint8)
    distance = cv2.distanceTransform(ink, cv2.DIST_L2, 5)
    local_max = cv2.dilate(distance, np.ones((17, 17), np.uint8))
    mask = ((distance >= TINY_FILLED_PEAK_MIN) & (distance >= local_max - 1e-6)).astype(
        np.uint8
    )
    count, labels, stats, centroids = cv2.connectedComponentsWithStats(mask, 8)
    raw: list[dict[str, Any]] = []
    for index in range(1, count):
        x, y = (float(value) for value in centroids[index])
        peak = float(distance[labels == index].max())
        raw.append({"cx": x, "cy": y, "peak": peak})

    # One head can produce two adjacent local-maximum pixels on a plateau.
    # Collapse only sub-head-size duplicates; vertically stacked heads have
    # their own peaks at least one staff step apart.
    raw.sort(key=lambda item: (-item["peak"], item["cx"], item["cy"]))
    selected: list[dict[str, Any]] = []
    for item in raw:
        if any(
            abs(item["cx"] - other["cx"]) <= 12.0
            and abs(item["cy"] - other["cy"]) <= 10.0
            for other in selected
        ):
            continue
        selected.append(item)

    candidates: list[dict[str, Any]] = []
    for index, item in enumerate(selected):
        x = int(round(item["cx"]))
        y = int(round(item["cy"]))
        # Refine to the actual maximum pixel in a tiny neighborhood; the
        # connected-component centroid may sit on a plateau edge.
        x0, x1 = max(0, x - 3), min(distance.shape[1], x + 4)
        y0, y1 = max(0, y - 3), min(distance.shape[0], y + 4)
        sub = distance[y0:y1, x0:x1]
        dy, dx = np.unravel_index(int(sub.argmax()), sub.shape)
        x, y = int(x0 + dx), int(y0 + dy)
        peak = float(distance[y, x])
        width, height, area, core_cx, core_cy = _core_shape(distance, x, y, peak)
        is_normal = (
            peak >= normal_peak_min
            and 15 <= width <= 45
            and 12 <= height <= 80
            and area >= 100
        )
        is_diamond = (
            DIAMOND_PEAK_MIN <= peak < NORMAL_FILLED_PEAK_MIN
            and 15 <= width <= 20
            and 13 <= height <= 17
            and area >= 100
        )
        # A small printed grace/cue head is much smaller than a normal head
        # (about 14 x 11 px at this scale).  Low distance-transform peaks are
        # common in text, digits and rests, so this channel is deliberately
        # narrow and is only allowed when the model itself reported a filled
        # head; it can never steal a hollow-kind report from a white-interior
        # candidate.
        is_tiny = (
            TINY_FILLED_PEAK_MIN <= peak <= 12.0
            and 13 <= width <= 16
            and 9 <= height <= 12
            and 70 <= area <= 110
        )
        # A filled diamond whose thick core merges into its stem extends the
        # old compact 15..20 x 13..17 core box.  Accept a separate, bounded
        # "stem-joined diamond" class only when the joined core elongates one
        # side beyond the compact box (long side >=18) while both sides stay
        # in 12..24 and area <=180.  This excludes the round clef loops at the
        # left margin (their long side is only 15..17), without relaxing the
        # existing normal/diamond/tiny thresholds.
        is_stem_joined_diamond = (
            not is_normal
            and not is_diamond
            and not is_tiny
            and DIAMOND_PEAK_MIN <= peak < STEM_JOINED_DIAMOND_PEAK_MAX
            and (
                STEM_JOINED_DIAMOND_MIN_CORE_SIDE
                <= width
                <= STEM_JOINED_DIAMOND_MAX_CORE_SIDE
            )
            and (
                STEM_JOINED_DIAMOND_MIN_CORE_SIDE
                <= height
                <= STEM_JOINED_DIAMOND_MAX_CORE_SIDE
            )
            and max(width, height) >= STEM_JOINED_DIAMOND_MIN_LONG_SIDE
            and 100 <= area <= STEM_JOINED_DIAMOND_MAX_AREA
        )
        if not (is_normal or is_diamond or is_tiny or is_stem_joined_diamond):
            continue
        source = (
            "normal_distance_peak"
            if is_normal
            else "diamond_core"
            if is_diamond
            else "tiny_distance_peak"
            if is_tiny
            else "stem_joined_diamond_core"
        )
        candidates.append(
            {
                "id": f"F{index}",
                "cx": float(x),
                "cy": float(y),
                "kind": "filled",
                "shape_source": source,
                "peak_distance": round(peak, 2),
                "core_w": width,
                "core_h": height,
                "core_area": area,
                "core_cx": core_cx,
                "core_cy": core_cy,
            }
        )
    return sorted(candidates, key=lambda item: (item["cx"], item["cy"]))


def shape_candidates(
    image: np.ndarray,
    *,
    pair_min_area: float = HOLLOW_PAIR_MIN_AREA,
    normal_filled_peak_min: float = NORMAL_FILLED_PEAK_MIN,
) -> list[dict[str, Any]]:
    """All independent filled-core and hollow-interior candidates."""
    filled = filled_core_candidates_v2(image, normal_peak_min=normal_filled_peak_min)
    hollow = hollow_hole_candidates_v2(image, pair_min_area=pair_min_area)
    # Prefix hollow IDs separately so repeated-view dedupe can address both.
    for index, candidate in enumerate(hollow):
        candidate["id"] = f"H{index}"
        candidate["kind"] = "hollow"
    # A low-peak tiny filled candidate that lies on the dark rim of an
    # already-detected hollow head is a duplicate fragment, not a new head
    # (p10 m137 F176 on H4).  Keep genuinely separate tiny grace heads.
    filtered_filled = []
    for candidate in filled:
        duplicate_tiny = False
        if candidate.get("shape_source") == "tiny_distance_peak":
            for hollow_candidate in hollow:
                if (
                    abs(candidate["cx"] - hollow_candidate["cx"])
                    <= hollow_candidate["w"] / 2.0 + TINY_HOLLOW_RIM_MARGIN
                    and abs(candidate["cy"] - hollow_candidate["cy"])
                    <= hollow_candidate["h"] / 2.0 + TINY_HOLLOW_RIM_MARGIN
                ):
                    duplicate_tiny = True
                    break
        if not duplicate_tiny:
            filtered_filled.append(candidate)
    return filtered_filled + hollow


def is_candidate_only_wide_hollow(candidate: dict[str, Any]) -> bool:
    """Conservative pixel-only signature for an unclaimed printed hollow head.

    This is deliberately narrower than the normal hollow detector.  Wide
    printed heads on this scan are about 35-39 px wide and 24-29 px high;
    handwritten zeroes and other negative spaces are typically tall and narrow.
    Candidate-only admission is reserved for the wide, compact, high-area
    shapes with either a clean ellipse fit or the paired-lobe source.  It is
    used only after the ordinary model-report admission has left a candidate
    unclaimed, and never changes a candidate that a report already claimed.
    """
    if candidate.get("kind") != "hollow":
        return False
    width = float(candidate.get("w", 0.0))
    height = float(candidate.get("h", 0.0))
    area = float(candidate.get("area", 0.0))
    if not (28.0 <= width <= 45.0 and 20.0 <= height <= 32.0 and area >= 230.0):
        return False
    if height <= 0.0 or width / height < 1.25:
        return False
    source = candidate.get("shape_source")
    if source == "paired_white_lobes":
        return True
    rms = candidate.get("ellipse_rms")
    return source == "single_white_contour" and rms is not None and float(rms) <= 0.095


def is_strong_pixel_filled_evidence(note: dict[str, Any]) -> bool:
    """Whether an independent measured filled core is strong enough to clear
    a model's own uncertainty flag.

    A registered report is necessary: this never invents a new observation
    from a shape alone.  The head must already have passed the normal filled
    core detector with a generous peak (>=18 px), normal core geometry and a
    sub-half-step staff position.  The original raw report is preserved; this
    only resolves the model's uncertainty using the independent pixel fact.
    """
    measurement = note.get("measurement") or {}
    if note.get("kind") != "filled":
        return False
    if measurement.get("shape_source") != "normal_distance_peak":
        return False
    peak = measurement.get("peak_distance")
    width = measurement.get("core_w")
    height = measurement.get("core_h")
    area = measurement.get("core_area")
    if not all(v is not None for v in (peak, width, height, area)):
        return False
    residual = note.get("position_residual")
    if residual is None or float(residual) > MAX_POSITION_RESIDUAL:
        return False
    if not (
        SAFE_MIN_STAFF_POSITION
        <= int(note.get("staff_position", 999))
        <= SAFE_MAX_STAFF_POSITION
    ):
        return False
    return bool(
        float(peak) >= 18.0
        and 15 <= int(width) <= 45
        and 12 <= int(height) <= 80
        and float(area) >= 100.0
    )


def _hungarian(cost: list[list[float]]) -> list[int]:
    """Minimum-cost assignment for a rectangular matrix (rows <= columns)."""
    rows = len(cost)
    cols = len(cost[0]) if rows else 0
    u = [0.0] * (rows + 1)
    v = [0.0] * (cols + 1)
    p = [0] * (cols + 1)
    way = [0] * (cols + 1)
    for row in range(1, rows + 1):
        p[0] = row
        column0 = 0
        minv = [float("inf")] * (cols + 1)
        used = [False] * (cols + 1)
        while True:
            used[column0] = True
            row0 = p[column0]
            delta = float("inf")
            column1 = 0
            for column in range(1, cols + 1):
                if used[column]:
                    continue
                current = cost[row0 - 1][column - 1] - u[row0] - v[column]
                if current < minv[column]:
                    minv[column] = current
                    way[column] = column0
                if minv[column] < delta:
                    delta = minv[column]
                    column1 = column
            for column in range(cols + 1):
                if used[column]:
                    u[p[column]] += delta
                    v[column] -= delta
                else:
                    minv[column] -= delta
            column0 = column1
            if p[column0] == 0:
                break
        while True:
            column1 = way[column0]
            p[column0] = p[column1]
            column0 = column1
            if column0 == 0:
                break
    assignment = [-1] * rows
    for column in range(1, cols + 1):
        if p[column] != 0:
            assignment[p[column] - 1] = column - 1
    return assignment


def candidate_cost(
    candidate: dict[str, Any],
    report_x: float,
    report_y: float,
    *,
    max_dx: float = MATCH_MAX_DX,
    max_dy: float = MATCH_MAX_DY,
) -> float | None:
    """Normalised squared distance, or None outside the association gate."""
    dx = float(candidate["cx"]) - report_x
    dy = float(candidate["cy"]) - report_y
    if abs(dx) > max_dx or abs(dy) > max_dy:
        return None
    return (dx / MATCH_DX_SCALE) ** 2 + (dy / MATCH_DY_SCALE) ** 2


def assign_observations_to_candidates(
    observations: list[dict[str, Any]],
    candidates: list[dict[str, Any]],
    width: int,
    height: int,
    *,
    dummy_cost: float = MATCH_DUMMY_COST,
) -> list[dict[str, Any]]:
    """Pair reports to shape candidates independently inside each view.

    D-039: a raw ``filled`` report cannot be reassigned to a vertical
    (height >= width) hollow white gap.  Genuine printed hollow heads are
    horizontal ovals, and the cross-kind override remains available for them
    (the legitimate p01/p08 cases); same-kind hollow reports are not limited.
    """
    invalid = 1e6
    assigned: list[dict[str, Any]] = []
    by_view: dict[Any, list[dict[str, Any]]] = {}
    for observation in observations:
        by_view.setdefault(observation.get("_view"), []).append(observation)
    for view, reports in by_view.items():
        costs: list[list[float]] = []
        for report in reports:
            report_x = float(report.get("x", 0.0)) * width
            report_y = float(report.get("y", 0.0)) * height
            report_kind = (report.get("kind") or "").strip().lower()
            row = []
            for candidate in candidates:
                value = None
                cross_kind_gap = (
                    report_kind == "filled"
                    and candidate.get("kind") == "hollow"
                    and float(candidate.get("w") or 0.0)
                    <= float(candidate.get("h") or 0.0)
                )
                if cross_kind_gap:
                    value = None
                elif not (
                    candidate.get("shape_source") == "tiny_distance_peak"
                    and report_kind != "filled"
                ):
                    value = candidate_cost(candidate, report_x, report_y)
                row.append(invalid if value is None else value)
            row.extend([dummy_cost] * len(reports))
            costs.append(row)
        assignment = _hungarian(costs)
        for row_index, (report, column) in enumerate(zip(reports, assignment)):
            report_x = float(report.get("x", 0.0)) * width
            report_y = float(report.get("y", 0.0)) * height
            if column < len(candidates):
                cost = costs[row_index][column]
                if cost < invalid:
                    candidate = candidates[column]
                    assigned.append(
                        {
                            "candidate": candidate,
                            "candidate_id": candidate["id"],
                            "matched_cost": round(float(cost), 4),
                            "raw": report,
                            "view": view,
                        }
                    )
                    continue
            assigned.append(
                {
                    "candidate": None,
                    "candidate_id": None,
                    "matched_cost": None,
                    "raw": report,
                    "view": view,
                }
            )
    return assigned


def refine_normal_core_center(candidate: dict[str, Any]) -> tuple[float, float, bool]:
    """Optionally reduce the down-right peak bias of an asymmetric normal core.

    The distance-transform peak is the robust default used by the p01 frozen
    results.  On some slanted/solid heads attached to an upward stem it sits
    up to 4 px below the core centroid; that can move a high ledger-line/space
    head across the half-step rounding boundary.  Only a small *upward* shift
    inside the same core and within 8 px horizontally is accepted; large or
    downward shifts indicate a merged/irregular component and keep the peak.
    Association still uses the original peak coordinates.
    """
    cx, cy = float(candidate["cx"]), float(candidate["cy"])
    if not (
        candidate.get("kind") == "filled"
        and candidate.get("shape_source") == "normal_distance_peak"
        and candidate.get("core_cx") is not None
        and candidate.get("core_cy") is not None
    ):
        return cx, cy, False
    shift_y = cy - float(candidate["core_cy"])
    shift_x = abs(cx - float(candidate["core_cx"]))
    if 0.0 < shift_y <= 4.0 and shift_x <= 8.0:
        return float(candidate["core_cx"]), float(candidate["core_cy"]), True
    return cx, cy, False


def measure_shape_first_v2(
    image: np.ndarray,
    observations: list[dict[str, Any]],
    *,
    top: float,
    bottom: float,
    key_fifths: int,
    pair_min_area: float = HOLLOW_PAIR_MIN_AREA,
    dummy_cost: float = MATCH_DUMMY_COST,
    safe_min_staff_position: int = SAFE_MIN_STAFF_POSITION,
    safe_max_staff_position: int = SAFE_MAX_STAFF_POSITION,
    normal_filled_peak_min: float = NORMAL_FILLED_PEAK_MIN,
    refine_normal_centroid: bool = False,
) -> tuple[list[dict[str, Any]], Counter[str]]:
    """Measure all reports with independent shape candidates, then convert.

    ``observations`` have full-measure normalised x/y coords and a ``_view``
    label.  The function returns final note records (including red unmatched
    reports) and counters with the same three-state meaning as v1.
    """
    from pitch_rules import convert_snapped_notes

    height, width = image.shape[:2]
    candidates = shape_candidates(
        image,
        pair_min_area=pair_min_area,
        normal_filled_peak_min=normal_filled_peak_min,
    )
    assigned = assign_observations_to_candidates(
        observations, candidates, width, height, dummy_cost=dummy_cost
    )
    stats: Counter[str] = Counter()
    matched: list[dict[str, Any]] = []
    for item in assigned:
        raw = item["raw"]
        base: dict[str, Any] = {
            "raw": raw,
            "kind_reported": raw.get("kind"),
            "accidental": raw.get("accidental", "none"),
            "uncertain": bool(raw.get("uncertain", False)),
            "doubt": raw.get("doubt", ""),
            "kind_source": "shape_only_v2",
            "view": item["view"],
        }
        stats["model_reported"] += 1
        candidate = item["candidate"]
        if candidate is None:
            stats["pending_no_measurement"] += 1
            base.update(
                uncertain=True,
                reason="no_shape_candidate",
                pitch=None,
                measurement=None,
            )
            matched.append(base)
            continue
        stats["measured"] += 1
        step = (bottom - top) / 8.0
        measured_cx, measured_cy = float(candidate["cx"]), float(candidate["cy"])
        centroid_refined = False
        if refine_normal_centroid:
            measured_cx, measured_cy, centroid_refined = refine_normal_core_center(candidate)
        position = (measured_cy - top) / step
        rounded = int(round(position))
        base.update(
            cx=measured_cx,
            cy=measured_cy,
            centroid_refined=centroid_refined,
            kind=candidate["kind"],
            candidate_id=candidate["id"],
            matched_cost=item["matched_cost"],
            position_float=position,
            staff_position=rounded,
            position_residual=abs(position - rounded),
            measurement={
                "method": f"v2_{candidate['shape_source']}_{candidate['kind']}",
                "shape_source": candidate["shape_source"],
                "peak_distance": candidate.get("peak_distance"),
                "ellipse_rms": candidate.get("ellipse_rms"),
                "core_w": candidate.get("core_w"),
                "core_h": candidate.get("core_h"),
                "core_area": candidate.get("core_area"),
                "measured_w": candidate.get("w", candidate.get("core_w")),
                "measured_h": candidate.get("h", candidate.get("core_h")),
            },
        )
        matched.append(base)

    # Collapse repeated views of one measured physical candidate.  Prefer a
    # confident observation over an uncertain duplicate.
    kept: list[dict[str, Any]] = []
    index_by_candidate: dict[str, int] = {}
    for note in matched:
        candidate_id = note.get("candidate_id")
        if candidate_id is None:
            kept.append(note)
            continue
        if candidate_id not in index_by_candidate:
            index_by_candidate[candidate_id] = len(kept)
            kept.append(note)
            continue
        old = kept[index_by_candidate[candidate_id]]
        stats["deduped_away"] += 1
        if old.get("uncertain") and not note.get("uncertain"):
            kept[index_by_candidate[candidate_id]] = note

    # Keep pending reports next to measured notes in reading order.  Candidate
    # coordinates are global to this measure, so repeated reports at different
    # views have identical centres.
    kept.sort(key=lambda item: (item.get("cx", -1.0), item.get("cy", -1.0)))
    convertible = [
        {**item, "cx": item["cx"], "cy": item["cy"]}
        for item in kept
        if item.get("cx") is not None
    ]
    converted = convert_snapped_notes(convertible, top, bottom, key_fifths)
    iterator = iter(converted)
    final: list[dict[str, Any]] = []
    for item in kept:
        if item.get("cx") is None:
            final.append(item)
            continue
        conversion = next(iterator)
        item.update(conversion)
        if not (
            safe_min_staff_position
            <= int(item.get("staff_position", 999))
            <= safe_max_staff_position
        ):
            item.update(uncertain=True, reason="outside_staff_range", pitch=None)
        elif float(item.get("position_residual", 1.0)) > MAX_POSITION_RESIDUAL:
            item.update(
                uncertain=True, reason="position_not_on_staff_step", pitch=None
            )
        stats["automatic"] += int(not item.get("uncertain"))
        final.append(item)
    return final, stats
