"""Program-side measurement used by the p01 observation prototype.

The vision model is deliberately not trusted for exact staff-position numbers.
It gives approximate positions while enumerating visible noteheads.  This
module removes long horizontal staff strokes, proposes notehead-shaped blobs,
and snaps each model observation to the nearest measured blob centre.

This is a first working geometry pass, not a complete OMR detector.  Failed
snaps remain pending / red rather than falling back to the model's staff guess.
"""

from __future__ import annotations

from typing import Any

import cv2
import numpy as np


FILLED_MAX_ROW_GAP = 12
FILLED_MAX_ROW_CENTRE_SHIFT = 28.0


def _extract_cores(ink: np.ndarray) -> list[dict[str, Any]]:
    horizontal = cv2.morphologyEx(
        ink, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (100, 1))
    )
    residual = cv2.subtract(ink, horizontal)
    residual = cv2.morphologyEx(
        residual, cv2.MORPH_CLOSE, np.ones((2, 2), np.uint8)
    )
    count, labels, stats, centroids = cv2.connectedComponentsWithStats(residual, 8)
    cores: list[dict[str, Any]] = []
    for index in range(1, count):
        x, y, w, h, area = map(int, stats[index])
        if area < 100 or w < 8 or w > 135 or h < 8 or h > 140:
            continue
        local = labels[y : y + h, x : x + w] == index
        row_width = local.sum(axis=1)
        rows = np.where(row_width >= 14)[0]
        if len(rows) == 0:
            continue
        runs: list[list[int]] = []
        current = [int(rows[0])]
        for value in rows[1:]:
            if value <= current[-1] + 2:
                current.append(int(value))
            else:
                runs.append(current)
                current = [int(value)]
        runs.append(current)
        for run in runs:
            if len(run) < 5 or len(run) > 80:
                continue
            y0 = y + run[0]
            y1 = y + run[-1] + 1
            sub = labels[y0:y1, x : x + w] == index
            xs = np.where(sub.any(axis=0))[0] + x
            if len(xs) == 0:
                continue
            width = int(xs.max() - xs.min() + 1)
            if width < 10:
                continue
            cores.append(
                {
                    "cx": float((xs.min() + xs.max()) / 2.0),
                    "cy": float((y0 + y1 - 1) / 2.0),
                    "y0": y0,
                    "y1": y1,
                    "w": width,
                    "area": int(sub.sum()),
                }
            )
    return cores


def _merge_arcs(cores: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """A hollow head is cut into upper/lower arcs by a staff stroke; join them."""
    cores = sorted(cores, key=lambda c: (c["cx"], c["cy"]))
    used = [False] * len(cores)
    merged: list[dict[str, Any]] = []
    for index, core in enumerate(cores):
        if used[index]:
            continue
        used[index] = True
        group = [core]
        changed = True
        while changed:
            changed = False
            mean_x = float(np.mean([part["cx"] for part in group]))
            for other_index, other in enumerate(cores):
                if used[other_index]:
                    continue
                if (
                    abs(other["cx"] - mean_x) <= 18
                    and min(abs(other["cy"] - part["cy"]) for part in group) <= 40
                ):
                    y0 = min(part["y0"] for part in group)
                    y1 = max(part["y1"] for part in group)
                    gap = max(other["y0"] - y1, y0 - other["y1"], 0)
                    if gap <= 24:
                        used[other_index] = True
                        group.append(other)
                        changed = True
        width = max(part["w"] for part in group)
        y0 = min(part["y0"] for part in group)
        y1 = max(part["y1"] for part in group)
        height = y1 - y0
        if height < 18 or not (1.15 <= width / height <= 3.2):
            continue
        merged.append(
            {
                "cx": float(
                    np.average(
                        [part["cx"] for part in group],
                        weights=[part["area"] for part in group],
                    )
                ),
                "cy": float((y0 + y1 - 1) / 2.0),
                "y0": float(y0),
                "y1": float(y1),
                "w": int(width),
                "h": int(height),
                "area": int(sum(part["area"] for part in group)),
            }
        )
    return merged


def extract_notehead_candidates(image: np.ndarray) -> list[dict[str, Any]]:
    ink = (image < 170).astype(np.uint8) * 255
    return _merge_arcs(_extract_cores(ink))


def snap_notes(
    notes: list[dict[str, Any]],
    candidates: list[dict[str, Any]],
    width: int,
    height: int,
    max_dx: float = 100.0,
    max_dy: float = 130.0,
) -> list[dict[str, Any]]:
    """Greedily pair model observations with measured centres, one-to-one."""
    pairs: list[tuple[float, int, int]] = []
    for note_index, note in enumerate(notes):
        px = float(note.get("x", 0.0)) * width
        py = float(note.get("y", 0.0)) * height
        for candidate_index, candidate in enumerate(candidates):
            dx = candidate["cx"] - px
            dy = candidate["cy"] - py
            if abs(dx) <= max_dx and abs(dy) <= max_dy:
                score = (dx / 50.0) ** 2 + (dy / 65.0) ** 2
                pairs.append((float(score), note_index, candidate_index))
    pairs.sort(key=lambda item: item[0])
    used_notes: set[int] = set()
    used_candidates: set[int] = set()
    snapped: list[dict[str, Any]] = []
    for score, note_index, candidate_index in pairs:
        if note_index in used_notes or candidate_index in used_candidates:
            continue
        used_notes.add(note_index)
        used_candidates.add(candidate_index)
        candidate = candidates[candidate_index]
        snapped.append(
            {
                "note_index": note_index,
                "candidate_index": candidate_index,
                "score": round(score, 4),
                "note": notes[note_index],
                "cx": candidate["cx"],
                "cy": candidate["cy"],
                "w": candidate["w"],
                "h": candidate["h"],
            }
        )
    return sorted(snapped, key=lambda item: item["note_index"])


def hollow_hole_candidates(image: np.ndarray) -> list[dict[str, Any]]:
    """Find the enclosed white centres of printed hollow noteheads.

    A hollow head may touch a staff line, stem or ledger line, which makes a
    connected-component detector unreliable.  The white interior, however, is
    still an enclosed contour.  It gives an independent measurement channel
    which does not depend on the model's y coordinate or on removing staff
    lines.

    These are *candidates*, not automatic pitch claims.  The caller must still
    associate one with a model-observed note and apply the written-pitch rules.
    """
    ink = (image < 170).astype(np.uint8) * 255
    contours, hierarchy = cv2.findContours(
        ink, cv2.RETR_CCOMP, cv2.CHAIN_APPROX_SIMPLE
    )
    if hierarchy is None:
        return []
    found: list[dict[str, Any]] = []
    fragments: list[dict[str, Any]] = []
    for index, contour in enumerate(contours):
        # RETR_CCOMP: top-level contours are outer ink boundaries; contours
        # with a parent are white holes inside an ink shape.
        if hierarchy[0][index][3] == -1:
            continue
        x, y, width, height = cv2.boundingRect(contour)
        area = float(cv2.contourArea(contour))
        # Require a lens-shaped enclosed area.  A narrow tall hole (e.g. the
        # printed open-string digit "0" beside p01 m25 D3, 15 x 44 px) is not
        # a hollow head and must not be used as a pitch target.
        moments = cv2.moments(contour)
        if moments["m00"] == 0:
            continue
        # A single open head's white interior is a compact lens (typically
        # 23–47 px wide, 24–33 px tall, area 300–800).  Much larger enclosed
        # white regions arise between stacked noteheads, stems, accidentals
        # and staff lines; accepting those as "holes" pointed measurements at
        # the wrong x (p01 m15 had 77–92 px wide false interiors).
        if 200 <= area <= 1000 and 20 <= width <= 55 and 15 <= height <= 38:
            found.append(
                {
                    "cx": float(moments["m10"] / moments["m00"]),
                    "cy": float(moments["m01"] / moments["m00"]),
                    "w": int(width),
                    "h": int(height),
                    "area": area,
                }
            )
        elif 30 <= area <= 400 and 10 <= width <= 45 and 3 <= height <= 16:
            # A hollow head sitting on a staff line has its white interior cut
            # into two small lobes by the ink line (p01 m07 gives four clear
            # examples).  Keep these fragments for the pairing pass below.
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

    # Re-join white lobes cut apart by a staff/ledger line.  Two printed
    # shapes occur in p01: a symmetric head gives lobes with the same centre
    # x (m07), while the slanted open heads give an upper-right and a
    # lower-left lobe about 18 px apart in both x and y (m15).  Pair each
    # fragment at most once, preferring the tightest valid pairing.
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
            score = (dy * dy + dx * dx) ** 0.5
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
        found.append(
            {
                "cx": sum(part["cx"] * part["area"] for part in group) / total_area,
                "cy": sum(part["cy"] * part["area"] for part in group) / total_area,
                "w": int(width),
                "h": int(height),
                "area": float(total_area),
            }
        )
    return sorted(found, key=lambda item: (item["cy"], item["cx"]))


def notehead_residual(image: np.ndarray) -> np.ndarray:
    """Ink after subtracting long horizontal strokes (staff/ledger lines).

    This is the same residual used by :func:`extract_notehead_candidates`; it
    is exposed so several reported notes can share one expensive computation.
    """
    ink = (image < 170).astype(np.uint8) * 255
    horizontal = cv2.morphologyEx(
        ink, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (100, 1))
    )
    residual = cv2.subtract(ink, horizontal)
    return cv2.morphologyEx(residual, cv2.MORPH_CLOSE, np.ones((2, 2), np.uint8)) > 0


def _filled_band_from_residual(
    residual: np.ndarray,
    pred_x: float,
    pred_y: float,
    *,
    x_radius: int = 65,
    y_radius: int = 80,
) -> dict[str, Any] | None:
    """Measure the filled notehead band nearest a coarse model position.

    For every scan row we keep only the horizontal run nearest the predicted
    x and between 15 and 105 px wide.  Runs are then grouped across adjacent
    rows.  Allowing a row gap of up to 12 joins the upper/lower halves of a
    black head cut by a staff line, without bridging unrelated punctuation or
    merging a neighbouring chord head (normally >= 2 staff steps away).  The
    band's width-weighted centre is the reported pixel measurement.
    """
    height, width = residual.shape
    xa = max(0, int(pred_x - x_radius))
    xb = min(width, int(pred_x + x_radius))
    ya = max(0, int(pred_y - y_radius))
    yb = min(height, int(pred_y + y_radius))
    rows: list[tuple[int, float, int]] = []
    for yy in range(ya, yb):
        xs = np.flatnonzero(residual[yy, xa:xb])
        if len(xs) == 0:
            continue
        breaks = np.where(np.diff(xs) > 1)[0]
        starts = np.r_[0, breaks + 1]
        ends = np.r_[breaks, len(xs) - 1]
        best: tuple[float, int, int] | None = None
        for start, end in zip(starts, ends):
            x0 = int(xs[start] + xa)
            x1 = int(xs[end] + xa)
            run_width = x1 - x0 + 1
            centre = (x0 + x1) / 2.0
            if 15 <= run_width <= 105 and abs(centre - pred_x) < 50:
                if best is None or abs(centre - pred_x) < abs(best[0] - pred_x):
                    best = (centre, run_width, x0)
        if best is not None:
            rows.append((yy, best[0], best[1]))

    runs: list[list[tuple[int, float, int]]] = []
    current: list[tuple[int, float, int]] = []
    for row in rows:
        if current and (
            row[0] > current[-1][0] + FILLED_MAX_ROW_GAP
            or abs(row[1] - float(np.mean([part[1] for part in current])))
            > FILLED_MAX_ROW_CENTRE_SHIFT
        ):
            runs.append(current)
            current = []
        current.append(row)
    if current:
        runs.append(current)

    candidates: list[tuple[float, float, float, int, int]] = []
    for run in runs:
        ys = np.asarray([part[0] for part in run], dtype=float)
        widths = np.asarray([part[2] for part in run], dtype=float)
        span = int(ys.max() - ys.min() + 1)
        # One long stray residue row (for example a beam end next to an
        # augmentation dot) must not turn a narrow dot run into a head.  A
        # real filled head keeps most of its scan rows at head width, not just
        # one exceptional row.
        if not (18 <= span <= 70) or widths.max() < 24 or np.median(widths) < 24:
            continue
        cy = float(np.average(ys, weights=widths))
        cx = float(np.average([part[1] for part in run], weights=widths))
        candidates.append((abs(cy - pred_y), cx, cy, span, int(widths.max())))
    if not candidates:
        return None
    candidates.sort()
    _, cx, cy, span, max_width = candidates[0]
    return {
        "cx": cx,
        "cy": cy,
        "method": "filled_row_band",
        "measured_h": span,
        "measured_w": max_width,
        "offset_x": cx - pred_x,
        "offset_y": cy - pred_y,
    }


def measure_reported_note(
    image: np.ndarray,
    note: dict[str, Any],
    *,
    residual: np.ndarray | None = None,
    hollow_candidates: list[dict[str, Any]] | None = None,
) -> dict[str, Any] | None:
    """Measure one model-reported head against the unchanged source pixels.

    The model only supplies a coarse position and the visible kind/accidental.
    A hollow report is first paired one-to-one with an enclosed white interior;
    otherwise the local filled-oval row band is measured.  No model-supplied
    staff position is consumed.  Returns ``None`` when neither pixel channel
    supports the report, so the caller must keep it pending / red.
    """
    image_h, image_w = image.shape[:2]
    pred_x = float(note.get("x", 0.0)) * image_w
    pred_y = float(note.get("y", 0.0)) * image_h
    if (note.get("kind") or "").lower() == "hollow":
        holes = hollow_candidates
        if holes is None:
            holes = hollow_hole_candidates(image)
        near = [
            hole
            for hole in holes
            if abs(hole["cx"] - pred_x) <= 95 and abs(hole["cy"] - pred_y) <= 170
        ]
        if near:
            hole = min(
                near,
                key=lambda item: ((item["cx"] - pred_x) / 55.0) ** 2
                + ((item["cy"] - pred_y) / 100.0) ** 2,
            )
            return {
                **hole,
                "method": "hollow_hole",
                "measured_w": hole["w"],
                "measured_h": hole["h"],
                "offset_x": hole["cx"] - pred_x,
                "offset_y": hole["cy"] - pred_y,
            }
    if residual is None:
        residual = notehead_residual(image)
    return _filled_band_from_residual(residual, pred_x, pred_y)


def dedupe_measured_notes(
    notes: list[dict[str, Any]], *, dx: float = 24.0, dy: float = 14.0
) -> list[dict[str, Any]]:
    """Collapse repeated observations of the same measured physical head.

    Overlapping zoom views may report a head twice.  Only reports whose pixel
    measurements coincide in both axes are merged; distinct notes at the same
    x (a chord) or repeated notes at later x are kept.
    """
    kept: list[dict[str, Any]] = []
    for note in sorted(notes, key=lambda item: (item["cx"], item["cy"])):
        duplicate = next(
            (
                old
                for old in kept
                if abs(note["cx"] - old["cx"]) <= dx and abs(note["cy"] - old["cy"]) <= dy
            ),
            None,
        )
        if duplicate is not None:
            # One view may clip/cover a boundary head and mark it uncertain,
            # while the owning overlapping view measures the same centre
            # confidently.  Keep the confident observation, not whichever
            # happened to be sorted first.
            if duplicate.get("uncertain") and not note.get("uncertain"):
                duplicate.clear()
                duplicate.update(note)
            continue
        kept.append(note)
    return kept
