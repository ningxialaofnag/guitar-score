#!/usr/bin/env python3
"""Printed crescendo/diminuendo hairpin detection (RFC-2026-019).

The producer finds thin, long, two-line wedge shapes in the system crop plus
the optional below-crop context band (the same band the dynamics reader
already receives).  It consults only ink geometry: no truth value, page id,
system id, measure text or fixed coordinate is used.

Output is the additive optional top-level ``hairpins`` list on the published
LineResult 1.1 (see contracts/recognition/schema/line-result-1.1.schema.json):

    {"id": "hairpin-001", "kind": "crescendo",
     "from_measure_index": 1, "to_measure_index": 2,
     "from_x": 0.176, "to_x": 0.546,
     "bbox": [x0, y0, x1, y1], "confidence": 0.85}

``kind`` is the opening direction: ``crescendo`` opens to the right,
``diminuendo`` closes to the right.  A thin "lens" (crescendo immediately
followed by diminuendo) is split at its widest point into two adjacent
hairpins sharing that x, matching the printed shape.  A short ">" that is
attached to a single note (an accent) is geometrically the same glyph as a
short diminuendo; this producer has no accent truth/carrier and therefore
emits it as a short hairpin like any other wedge.  Cross-system / clipped
wedges are not emitted (only complete wedges whose two ends lie inside the
line band are reported).

Pixel defects only skip affected candidates; they never invalidate the
pitch LineResult.  The function is deterministic and does not use a network
or a random source.
"""
from __future__ import annotations

import math
from pathlib import Path
from typing import Any

_DARK_THRESHOLD = 200
_HORIZONTAL_RUN_FRACTION = 0.25
_MIN_WIDTH_PX = 40
_MIN_HEIGHT_PX = 8
_MAX_HEIGHT_SPACINGS = 4.0
_MIN_ASPECT = 1.3
_MIN_WIDTH_SPACINGS = 0.75
_MAX_WIDTH_SPACINGS = 2.8
_MAX_THIN_RUN_SPACINGS = 0.45
_MIN_THIN_RUN_PX = 6.0
_MAX_FIT_STD_PX = 1.6
_FIT_OUTLIER_PX = 2.0
_LENS_EDGE_FRACTION = 0.12
_LENS_EDGE_WIDTH_SPACINGS = 0.3


def _line_fit(xs: Any, ys: Any) -> tuple[float, float]:
    """Return (slope, intercept) of an ordinary least-squares line."""
    n = len(xs)
    if n < 2:
        return 0.0, float(ys[0]) if n else 0.0
    mean_x = float(sum(xs)) / n
    mean_y = float(sum(ys)) / n
    denom = sum((float(x) - mean_x) ** 2 for x in xs)
    if denom <= 0.0:
        return 0.0, mean_y
    slope = sum((float(x) - mean_x) * (float(y) - mean_y) for x, y in zip(xs, ys)) / denom
    return slope, mean_y - slope * mean_x


def _std_residual(xs: Any, ys: Any, slope: float, intercept: float) -> float:
    n = len(xs)
    if n == 0:
        return 0.0
    return math.sqrt(
        sum((float(y) - (slope * float(x) + intercept)) ** 2 for x, y in zip(xs, ys)) / n
    )


def _fit_wedge(
    xs: list[int], ts: list[int], bs: list[int], spacing: float,
    x0: int, x1: int,
) -> dict[str, Any] | None:
    """Robust two-line fit over one monotone wedge half; classify it."""
    n = len(xs)
    if n < 18:
        return None
    xs = list(xs)
    ts = list(ts)
    bs = list(bs)
    for _ in range(2):
        st, it = _line_fit(xs, ts)
        sb, ib = _line_fit(xs, bs)
        keep = []
        for i in range(len(xs)):
            rt = abs(ts[i] - (st * xs[i] + it))
            rb = abs(bs[i] - (sb * xs[i] + ib))
            if rt < _FIT_OUTLIER_PX and rb < _FIT_OUTLIER_PX:
                keep.append(i)
        if len(keep) < len(xs) * 0.7:
            break
        if len(keep) == len(xs):
            break
        xs = [xs[i] for i in keep]
        ts = [ts[i] for i in keep]
        bs = [bs[i] for i in keep]
    if len(xs) < 16:
        return None
    st, it = _line_fit(xs, ts)
    sb, ib = _line_fit(xs, bs)
    rest = max(_std_residual(xs, ts, st, it), _std_residual(xs, bs, sb, ib))
    if rest > _MAX_FIT_STD_PX:
        return None
    width = [bs[i] - ts[i] for i in range(len(xs))]
    if max(width) > _MAX_WIDTH_SPACINGS * spacing or max(width) < _MIN_WIDTH_SPACINGS * spacing:
        return None
    edge = max(2, len(width) // 10)
    wl = sum(width[:edge]) / edge
    wr = sum(width[-edge:]) / edge
    if (wr - wl) > 0.5 * spacing and (sb - st) > 0.004:
        kind = "crescendo"
    elif (wl - wr) > 0.5 * spacing and (st - sb) > 0.004:
        kind = "diminuendo"
    else:
        return None
    return {
        "kind": kind,
        "x0": int(x0),
        "x1": int(x1),
        "y0": int(min(ts)),
        "y1": int(max(bs)),
        "confidence": max(0.0, min(1.0, 1.0 - rest / _MAX_FIT_STD_PX)),
    }


def _segments(
    cols: list[int], tops: list[int], bots: list[int], spacing: float,
    block_x0: int, block_x1: int,
) -> list[dict[str, Any]]:
    """Classify one run of thin columns as crescendo/diminuendo hairpins.

    The caller guarantees the columns belong to one connected ink component and
    their vertical runs are thin.  A lens narrows to a tip at BOTH ends with an
    interior maximum; it is split at the midpoint of its widest plateau into a
    crescendo and a diminuendo sharing that x.  A single wedge peaks at one end.
    """
    out: list[dict[str, Any]] = []
    count = len(cols)
    if count < 22:
        return out
    trim = min(count // 8, 3)
    if count - 2 * trim < 16:
        return out
    xs = list(cols[trim:count - trim])
    ts = list(tops[trim:count - trim])
    bs = list(bots[trim:count - trim])
    width = [bs[i] - ts[i] for i in range(len(xs))]
    max_width = max(width)
    plateau = [i for i, value in enumerate(width) if value == max_width]
    imax = (plateau[0] + plateau[-1]) // 2
    is_lens = (
        _LENS_EDGE_FRACTION * len(width) < imax < (1.0 - _LENS_EDGE_FRACTION) * len(width)
        and width[0] < 0.6 * max_width
        and width[-1] < 0.6 * max_width
    )
    if is_lens:
        split_x = int((xs[plateau[0]] + xs[plateau[-1]]) // 2)
        left = _fit_wedge(xs[:imax + 1], ts[:imax + 1], bs[:imax + 1], spacing,
                          block_x0, split_x)
        right = _fit_wedge(xs[imax:], ts[imax:], bs[imax:], spacing,
                           split_x, block_x1)
        if left is not None:
            out.append(left)
        if right is not None:
            out.append(right)
        if out:
            return out
        # Not actually two monotone wedges; fall back to the single-wedge path.
    single = _fit_wedge(xs, ts, bs, spacing, block_x0, block_x1)
    if single is not None:
        out.append(single)
    return out


def _candidates(band: Any, spacing: float) -> list[dict[str, Any]]:
    """Find wedge candidates in a grayscale band, without any truth lookup."""
    import cv2
    import numpy as np

    h, w = band.shape[0], band.shape[1]
    if h <= 0 or w <= 0:
        return []
    mask = (band < _DARK_THRESHOLD).astype(np.uint8)
    # Staff/TAB lines are perfectly horizontal over a large fraction of the
    # crop; a horizontal opening removes them (and only them) before labeling.
    run = max(8, int(round(w * _HORIZONTAL_RUN_FRACTION)))
    horizontal = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((1, run), dtype=np.uint8))
    cleaned = mask & (1 - horizontal)
    num, labels, stats, _ = cv2.connectedComponentsWithStats(cleaned, connectivity=8)
    raw: list[dict[str, Any]] = []
    for label in range(1, num):
        x, y, bw, bh, _area = (int(v) for v in stats[label])
        if bw < _MIN_WIDTH_PX or bh < _MIN_HEIGHT_PX:
            continue
        if bh > _MAX_HEIGHT_SPACINGS * spacing or bw < _MIN_ASPECT * bh:
            continue
        sub = labels[y:y + bh, x:x + bw] == label
        cols: list[int] = []
        tops: list[int] = []
        bots: list[int] = []
        keep_cols: list[int] = []
        max_run = max(_MIN_THIN_RUN_PX, _MAX_THIN_RUN_SPACINGS * spacing)
        for j in range(bw):
            ys = np.flatnonzero(sub[:, j])
            if ys.size == 0:
                continue
            breaks = np.flatnonzero(np.diff(ys) > 1)
            starts = np.r_[ys[0], ys[breaks + 1]]
            ends = np.r_[ys[breaks], ys[-1]]
            if int((ends - starts + 1).max()) > max_run:
                continue
            cols.append(x + j)
            tops.append(y + int(ys[0]))
            bots.append(y + int(ys[-1]))
        if len(cols) < 0.45 * bw:
            continue
        # Split into runs of adjacent kept columns (a broken component may
        # contain a different mark 6+ px away).
        blocks: list[tuple[int, int]] = []
        block_start = 0
        for i in range(1, len(cols) + 1):
            if i == len(cols) or cols[i] - cols[i - 1] > 5:
                blocks.append((block_start, i))
                block_start = i
        comp_cands: list[dict[str, Any]] = []
        for (bs0, bs1) in blocks:
            if bs1 - bs0 < 22:
                continue
            for cand in _segments(
                cols[bs0:bs1], tops[bs0:bs1], bots[bs0:bs1],
                spacing, int(cols[bs0]), int(cols[bs1 - 1]),
            ):
                # y extents from the component inside the block.
                cand["y0"] = int(min(tops[bs0:bs1]))
                cand["y1"] = int(max(bots[bs0:bs1]))
                comp_cands.append(cand)
        # The thin-column runs drop the merged tips (where the two strokes are
        # one thick run).  The whole connected component's outer x bounds the
        # printed wedge: one wedge, or a lens pair that shares the split x.
        if len(comp_cands) == 1:
            comp_cands[0]["x0"] = x
            comp_cands[0]["x1"] = x + bw - 1
        elif (len(comp_cands) == 2
              and comp_cands[0]["x1"] == comp_cands[1]["x0"]):
            comp_cands[0]["x0"] = x
            comp_cands[1]["x1"] = x + bw - 1
        raw.extend(comp_cands)
    # A candidate that touches the band edge may be a clipped part of a
    # cross-system hairpin.  Only complete wedges are reported.
    complete: list[dict[str, Any]] = []
    for cand in raw:
        if cand["x0"] <= 0 or cand["x1"] >= w - 1:
            continue
        if cand["y0"] <= 0 or cand["y1"] >= h - 1:
            continue
        complete.append(cand)
    return complete


def _nearest_measure_index(line: dict[str, Any], x_norm: float) -> int | None:
    """Measure whose event-column centre is nearest to the printed x."""
    measures = line.get("measures")
    if not isinstance(measures, list):
        return None
    best: tuple[float, int] | None = None
    for index, measure in enumerate(measures):
        if not isinstance(measure, dict):
            continue
        events = measure.get("events")
        if not isinstance(events, list):
            continue
        for event in events:
            if not isinstance(event, dict):
                continue
            bbox = event.get("bbox")
            if not isinstance(bbox, list) or len(bbox) != 4:
                continue
            centre = (float(bbox[0]) + float(bbox[2])) / 2.0
            distance = abs(centre - x_norm)
            if best is None or distance < best[0]:
                best = (distance, index)
    return best[1] if best is not None else None


def _clamp_box(x0: float, y0: float, x1: float, y1: float) -> list[float]:
    """Clamp a crop-normalized box; keep it strictly increasing."""
    x0 = max(0.0, min(1.0, x0))
    x1 = max(0.0, min(1.0, x1))
    y0 = max(0.0, min(1.0, y0))
    y1 = max(0.0, min(1.0, y1))
    if x1 <= x0:
        x1 = min(1.0, x0 + 0.002)
        if x1 <= x0:
            x0 = max(0.0, x1 - 0.002)
    if y1 <= y0:
        y1 = min(1.0, y0 + 0.002)
        if y1 <= y0:
            y0 = max(0.0, y1 - 0.002)
    return [x0, y0, x1, y1]


def _is_printed_below_staff_accent(
    item: dict[str, Any],
    line_result: dict[str, Any],
    crop_w: int,
    spacing: float,
) -> bool:
    """Whether a short wedge candidate is the printed accent RFC-2026-025 bound.

    The semantic producer only sets the ``accent`` articulation on a
    below-staff ``>`` that is centred on one note/chord column and immediately
    precedes an independent long crescendo.  A short open-left wedge whose
    centre matches that same accent event is therefore the accent glyph, not a
    hairpin.  A standalone short ``>`` has no accent annotation and stays a
    hairpin.  Top-band accents (RFC-2026-020) always sit on a note with
    ``finger_right == 'i'``, so those never suppress a below-staff hairpin.
    """
    if item.get("kind") != "diminuendo":
        return False
    width_px = (float(item["to_x"]) - float(item["from_x"])) * float(crop_w)
    if not (2.4 * spacing <= width_px <= 4.8 * spacing):
        return False
    centre = (float(item["from_x"]) + float(item["to_x"])) * 0.5
    tolerance = max(2.0, 0.75 * spacing) / float(crop_w)
    measures = line_result.get("measures")
    if not isinstance(measures, list):
        return False
    matches = 0
    for measure in measures:
        if not isinstance(measure, dict):
            continue
        events = measure.get("events")
        if not isinstance(events, list):
            continue
        for event in events:
            if not isinstance(event, dict):
                continue
            tokens = event.get("articulations")
            if not isinstance(tokens, list) or "accent" not in tokens:
                continue
            if event.get("finger_right") == "i":
                continue
            bbox = event.get("bbox")
            if not isinstance(bbox, list) or len(bbox) != 4:
                continue
            event_centre = (float(bbox[0]) + float(bbox[2])) * 0.5
            if abs(event_centre - centre) <= tolerance:
                matches += 1
    return matches == 1


def enrich_from_files(
    line_result: dict[str, Any],
    *,
    crop_png_path: Path | str,
    context_png_path: Path | str | None,
    line_spacing_px: float,
) -> dict[str, Any]:
    """Append the optional top-level ``hairpins`` list; unchanged on failure.

    ``context_png_path`` is the existing below-crop context band (same one the
    dynamic reader receives); when absent only the crop itself is searched.
    """
    if not (isinstance(line_spacing_px, (int, float)) and not isinstance(line_spacing_px, bool)):
        return line_result
    spacing = float(line_spacing_px)
    if not (math.isfinite(spacing) and spacing > 0.0):
        return line_result
    if line_result.get("hairpins"):
        # Never overwrite a provenance-bearing payload.
        return line_result
    try:
        import numpy as np
        from PIL import Image

        with Image.open(crop_png_path) as opened:
            crop = np.array(opened.convert("L"))
        band = crop
        if context_png_path is not None:
            with Image.open(context_png_path) as opened:
                context = np.array(opened.convert("L"))
            if context.ndim == 2 and context.shape[1] == crop.shape[1]:
                band = np.concatenate([crop, context], axis=0)
        if band.ndim != 2:
            return line_result
        crop_h, crop_w = crop.shape[0], crop.shape[1]
        if crop_w <= 0 or crop_h <= 0:
            return line_result
        candidates = _candidates(band, spacing)
    except Exception:
        return line_result
    if not candidates:
        return line_result

    measures = line_result.get("measures")
    if not isinstance(measures, list) or not measures:
        return line_result

    found: list[dict[str, Any]] = []
    for cand in candidates:
        from_x = cand["x0"] / float(crop_w)
        to_x = cand["x1"] / float(crop_w)
        if not (0.0 <= from_x < to_x <= 1.0):
            continue
        from_index = _nearest_measure_index(line_result, from_x)
        to_index = _nearest_measure_index(line_result, to_x)
        if from_index is None or to_index is None or to_index < from_index:
            continue
        found.append({
            "kind": cand["kind"],
            "from_measure_index": from_index,
            "to_measure_index": to_index,
            "from_x": from_x,
            "to_x": to_x,
            "bbox": _clamp_box(
                cand["x0"] / float(crop_w),
                cand["y0"] / float(crop_h),
                cand["x1"] / float(crop_w),
                cand["y1"] / float(crop_h),
            ),
            "confidence": round(float(cand["confidence"]), 4),
            "_sort": (from_index, from_x, cand["kind"]),
        })
    if not found:
        return line_result
    # RFC-2026-025: the short '>' already bound to its note/chord as a printed
    # accent is the same ink; never report it a second time as a hairpin.  The
    # surviving hairpins keep the ordinal ids they would otherwise have had,
    # so the removed entry is exactly the accent's own short wedge.
    for item in found:
        item["_accent"] = _is_printed_below_staff_accent(
            item, line_result, crop_w, spacing,
        )
    found.sort(key=lambda item: item["_sort"])
    hairpins = []
    suppressed = 0
    for ordinal, item in enumerate(found, 1):
        if item.get("_accent"):
            suppressed += 1
            continue
        hairpins.append({
            "id": f"hairpin-{ordinal:03d}",
            "kind": item["kind"],
            "from_measure_index": item["from_measure_index"],
            "to_measure_index": item["to_measure_index"],
            "from_x": round(float(item["from_x"]), 6),
            "to_x": round(float(item["to_x"]), 6),
            "bbox": [round(float(v), 6) for v in item["bbox"]],
            "confidence": item["confidence"],
        })
    if suppressed and not hairpins:
        return line_result
    if not hairpins:
        return line_result
    out = dict(line_result)
    out["hairpins"] = hairpins
    return out
