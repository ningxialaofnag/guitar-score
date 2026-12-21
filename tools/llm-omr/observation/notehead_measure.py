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
