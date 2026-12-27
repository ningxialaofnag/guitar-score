#!/usr/bin/env python3
"""Printed guitar technique text detection ("P.M." palm mute) from pixels.

RFC-2026-023 (additive): publishes the optional top-level ``technique_texts``
array on LineResult 1.1 (see contracts/recognition/schema/line-result-1.1.schema.json):

    {"id": "technique-001", "text": "P.M.",
     "from_measure_index": 1, "to_measure_index": 5,
     "from_x": 0.0587, "to_x": 0.943,
     "bbox": [x0, y0, x1, y1], "confidence": 0.99}

The producer only inspects the existing S1 crop plus its below-crop context
band (the gap between the staff and the TAB, the same optional band the
dynamics/hairpin reader already receives).  No request field is added.

A technique text is accepted only when ALL of the following hold, using
pixels alone and no truth/page/system identifier or fixed coordinate:

  * the below-crop context contains a horizontal chain of many short, thin
    dashes at one y (the dashed continuation line);
  * a short vertical end tick sits just right of the last dash (the printed
    end bar);
  * the ink immediately left of the first dash, overlapping the dash row,
    is a small single-line glyph cluster that RapidOCR reads as exactly
    "P.M." with a confident mean score.

The from/to measure indices come from the nearest event-column centre in the
LineResult.  Anything missing, ambiguous or malformed is skipped; pixel or
OCR failures return the input LineResult unchanged (fail-open).  The optional
OCR runtime is the same pinned RapidOCR used by expression_text_producer; it
is loaded lazily and an unavailable runtime never breaks the pitch output.
"""
from __future__ import annotations

import math
import sys
import threading
from pathlib import Path
from typing import Any

HERE = Path(__file__).resolve().parent

_DARK_THRESHOLD = 200
# Dashes are thin short runs; the end tick is a little taller and one run wide.
_MAX_DASH_HEIGHT_SPACINGS = 0.5
_MIN_DASH_WIDTH_SPACINGS = 0.35
_MAX_DASH_WIDTH_SPACINGS = 1.0
_MIN_DASH_COUNT = 8
_MAX_DASH_GAP_SPACINGS = 0.95
_MIN_DASH_SPAN_SPACINGS = 5.0
_MIN_TICK_HEIGHT_SPACINGS = 0.6
_MAX_TICK_HEIGHT_SPACINGS = 1.8
_MAX_TICK_WIDTH_SPACINGS = 1.0
_MAX_TICK_GAP_SPACINGS = 1.8
_TEXT_LEFT_SEARCH_SPACINGS = 10.0
_TEXT_DASH_MAX_GAP_SPACINGS = 1.6
_MIN_TEXT_HEIGHT_SPACINGS = 0.9
_MAX_TEXT_HEIGHT_SPACINGS = 2.4
_MIN_TEXT_WIDTH_SPACINGS = 1.2
_MAX_TEXT_WIDTH_SPACINGS = 9.0
_MIN_TEXT_CONFIDENCE = 0.80
_EXPECTED_TEXT = "P.M."

_ENGINE_LOCK = threading.Lock()
_ENGINE_READY = False
_ENGINE: Any = None


def _engine() -> Any:
    """Return the shared pinned RapidOCR engine (None when unavailable)."""
    global _ENGINE_READY, _ENGINE
    if _ENGINE_READY:
        return _ENGINE
    with _ENGINE_LOCK:
        if _ENGINE_READY:
            return _ENGINE
        try:
            if str(HERE) not in sys.path:
                sys.path.insert(0, str(HERE))
            import expression_text_producer  # type: ignore

            _ENGINE = expression_text_producer._engine()
        except Exception:
            _ENGINE = None
        _ENGINE_READY = True
        return _ENGINE


def _reset_engine_for_tests() -> None:
    global _ENGINE_READY, _ENGINE
    with _ENGINE_LOCK:
        _ENGINE_READY = False
        _ENGINE = None


def _components(gray: Any) -> list[dict[str, int]]:
    """8-connected ink components, excluding anything touching top/bottom edge.

    Components that run off the vertical band edge are staff/TAB barline
    fragments or clipped marks; a complete P.M. line never does.
    """
    import cv2
    import numpy as np

    h, w = gray.shape[0], gray.shape[1]
    if h <= 1 or w <= 1:
        return []
    mask = (gray < _DARK_THRESHOLD).astype(np.uint8)
    num, _labels, stats, _centroids = cv2.connectedComponentsWithStats(mask, connectivity=8)
    out: list[dict[str, int]] = []
    for label in range(1, num):
        x = int(stats[label, cv2.CC_STAT_LEFT])
        y = int(stats[label, cv2.CC_STAT_TOP])
        cw = int(stats[label, cv2.CC_STAT_WIDTH])
        ch = int(stats[label, cv2.CC_STAT_HEIGHT])
        area = int(stats[label, cv2.CC_STAT_AREA])
        if area < 6 or cw <= 0 or ch <= 0:
            continue
        if y <= 0 or y + ch >= h:
            continue
        if x <= 0 or x + cw >= w:
            continue
        out.append({
            "x": x, "y": y, "w": cw, "h": ch, "area": area,
            "cx": (x + x + cw - 1) / 2.0, "cy": (y + y + ch - 1) / 2.0,
        })
    return out


def _band(gray: Any, spacing: float) -> list[dict[str, Any]]:
    """Find ``P.M.``-shaped text+dash+tick candidates in one pixel band.

    The returned items carry unnormalized pixel boxes: the OCR text cluster,
    the dash chain and the end tick.  OCR is not run here.
    """
    comps = _components(gray)
    if not comps:
        return []
    dashes = [
        c for c in comps
        if c["h"] <= max(2.0, _MAX_DASH_HEIGHT_SPACINGS * spacing)
        and _MIN_DASH_WIDTH_SPACINGS * spacing <= c["w"] <= _MAX_DASH_WIDTH_SPACINGS * spacing
    ]
    # Group dash-like components by their row (the printed dashed line is
    # level); within one row keep only chains of closely spaced runs.
    dashes.sort(key=lambda c: (c["cy"], c["x"]))
    used_rows: list[list[dict[str, int]]] = []
    for item in dashes:
        placed = False
        for row in used_rows:
            if abs((sum(r["cy"] for r in row) / len(row)) - item["cy"]) <= max(1.5, 0.2 * spacing):
                row.append(item)
                placed = True
                break
        if not placed:
            used_rows.append([item])

    def is_dash_comp(c: dict[str, int]) -> bool:
        return any(c is d for row in used_rows for d in row)

    candidates: list[dict[str, Any]] = []
    for row in used_rows:
        row_sorted = sorted(row, key=lambda c: c["x"])
        chains: list[list[dict[str, int]]] = []
        chain: list[dict[str, int]] = []
        for item in row_sorted:
            if not chain:
                chain = [item]
                continue
            gap = item["x"] - (chain[-1]["x"] + chain[-1]["w"])
            if gap <= _MAX_DASH_GAP_SPACINGS * spacing:
                chain.append(item)
            else:
                chains.append(chain)
                chain = [item]
        if chain:
            chains.append(chain)
        for chain in chains:
            if len(chain) < _MIN_DASH_COUNT:
                continue
            x0 = chain[0]["x"]
            x1 = chain[-1]["x"] + chain[-1]["w"]
            if x1 - x0 < _MIN_DASH_SPAN_SPACINGS * spacing:
                continue
            dash_cy = sum(c["cy"] for c in chain) / len(chain)
            # End tick: a short vertical bar just right of the last dash.
            tick: dict[str, int] | None = None
            for c in comps:
                if is_dash_comp(c):
                    continue
                if c["x"] < x1:
                    continue
                gap = c["x"] - x1
                if gap < 0 or gap > _MAX_TICK_GAP_SPACINGS * spacing:
                    continue
                if not (_MIN_TICK_HEIGHT_SPACINGS * spacing <= c["h"] <= _MAX_TICK_HEIGHT_SPACINGS * spacing):
                    continue
                if c["w"] > _MAX_TICK_WIDTH_SPACINGS * spacing:
                    continue
                if abs(c["cy"] - dash_cy) > 0.8 * spacing:
                    continue
                if tick is None or c["x"] < tick["x"]:
                    tick = c
            if tick is None:
                continue
            # Text cluster immediately left of the first dash, overlapping the
            # dash row vertically (P.M. sits on the same printed line).
            text_parts: list[dict[str, int]] = []
            for c in comps:
                if is_dash_comp(c) or c is tick:
                    continue
                if c["x"] + c["w"] > x0:
                    continue
                if c["x"] < x0 - _TEXT_LEFT_SEARCH_SPACINGS * spacing:
                    continue
                if abs(c["cy"] - dash_cy) > 1.8 * spacing:
                    continue
                text_parts.append(c)
            if not text_parts:
                continue
            tx0 = min(c["x"] for c in text_parts)
            ty0 = min(c["y"] for c in text_parts)
            tx1 = max(c["x"] + c["w"] for c in text_parts)
            ty1 = max(c["y"] + c["h"] for c in text_parts)
            if x0 - tx1 > _TEXT_DASH_MAX_GAP_SPACINGS * spacing:
                continue
            tw = tx1 - tx0
            th = ty1 - ty0
            if not (_MIN_TEXT_HEIGHT_SPACINGS * spacing <= th <= _MAX_TEXT_HEIGHT_SPACINGS * spacing):
                continue
            if not (_MIN_TEXT_WIDTH_SPACINGS * spacing <= tw <= _MAX_TEXT_WIDTH_SPACINGS * spacing):
                continue
            candidates.append({
                "text_bbox": [tx0, ty0, tx1, ty1],
                "dash_bbox": [x0, min(c["y"] for c in chain), x1, max(c["y"] + c["h"] for c in chain)],
                "tick_bbox": [tick["x"], tick["y"], tick["x"] + tick["w"], tick["y"] + tick["h"]],
                "dash_count": len(chain),
                "confidence": 0.0,
            })
    candidates.sort(key=lambda c: (c["text_bbox"][0], c["text_bbox"][1]))
    return candidates


def _flatten_tokens(result: Any) -> list[dict[str, Any]]:
    """Flatten RapidOCR word_results into char tokens (same shape as RFC-017)."""
    groups: list[list[dict[str, Any]]] = []
    for word_group in getattr(result, "word_results", None) or []:
        if not word_group:
            continue
        tokens: list[dict[str, Any]] = []
        for item in word_group:
            try:
                if not isinstance(item, (tuple, list)) or len(item) < 3 or item[2] is None:
                    continue
                char, conf, box = item
                if not isinstance(char, str) or not char:
                    continue
                xs = [float(p[0]) for p in box]
                ys = [float(p[1]) for p in box]
                tokens.append({"c": char, "conf": float(conf)})
            except (TypeError, ValueError):
                continue
        if tokens:
            groups.append(tokens)
    groups.sort(key=lambda g: -sum(t["conf"] for t in g) / len(g))
    return [token for group in groups for token in group]


def _recognize_patch(patch: Any, engine: Any) -> tuple[str, float] | None:
    """OCR one text patch; returns (text, mean_confidence) or None."""
    import numpy as np
    from PIL import Image, ImageOps

    image = Image.fromarray(patch)
    image = ImageOps.expand(image, border=14, fill=255)
    image = image.resize(
        (max(1, round(image.width * 1.5)), max(1, round(image.height * 1.5))),
        Image.LANCZOS,
    )
    image = ImageOps.expand(image, border=24, fill=255)
    try:
        result = engine(np.array(image), return_word_box=True, return_single_char_box=True)
    except TypeError:
        result = engine(np.array(image))
    except Exception:
        return None
    tokens = _flatten_tokens(result)
    if not tokens:
        return None
    raw = "".join(t["c"] for t in tokens)
    text = "".join(raw.split())
    if text != _EXPECTED_TEXT:
        return None
    mean_conf = sum(t["conf"] for t in tokens) / len(tokens)
    if not math.isfinite(mean_conf) or mean_conf < _MIN_TEXT_CONFIDENCE:
        return None
    return text, max(0.0, min(1.0, mean_conf))


def _nearest_measure_index(line: dict[str, Any], x_px: float, crop_w: int) -> int | None:
    """Measure whose event-column centre is nearest to the printed x."""
    measures = line.get("measures")
    if not isinstance(measures, list) or crop_w <= 0:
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
            centre = ((float(bbox[0]) + float(bbox[2])) / 2.0) * float(crop_w)
            distance = abs(centre - x_px)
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


def enrich_from_files(
    line_result: dict[str, Any],
    *,
    crop_png_path: Path | str,
    context_png_path: Path | str | None,
    line_spacing_px: float,
) -> dict[str, Any]:
    """Append the optional top-level ``technique_texts`` list.

    ``context_png_path`` is the existing below-crop context band (staff↔TAB
    gap).  When absent, or when OCR is unavailable/any pixel read fails, the
    input payload is returned unchanged.  Existing ``technique_texts`` are
    never overwritten.
    """
    if not (isinstance(line_spacing_px, (int, float)) and not isinstance(line_spacing_px, bool)):
        return line_result
    spacing = float(line_spacing_px)
    if not (math.isfinite(spacing) and spacing > 0.0):
        return line_result
    if line_result.get("technique_texts"):
        return line_result
    if context_png_path is None:
        return line_result
    try:
        import numpy as np
        from PIL import Image

        with Image.open(crop_png_path) as opened:
            crop = np.array(opened.convert("L"))
        with Image.open(context_png_path) as opened:
            context = np.array(opened.convert("L"))
        if crop.ndim != 2 or context.ndim != 2:
            return line_result
        crop_h, crop_w = crop.shape[0], crop.shape[1]
        if crop_w <= 0 or crop_h <= 0:
            return line_result
        if context.shape[1] != crop_w or context.shape[0] <= 0:
            return line_result
        candidates = _band(context, spacing)
    except Exception:
        return line_result
    if not candidates:
        return line_result
    engine = _engine()
    if engine is None:
        return line_result
    measures = line_result.get("measures")
    if not isinstance(measures, list) or not measures:
        return line_result
    measure_count = len(measures)
    found: list[dict[str, Any]] = []
    for cand in candidates:
        tx0, ty0, tx1, ty1 = cand["text_bbox"]
        if tx0 <= 0 or ty0 <= 0 or tx1 >= crop_w or ty1 >= context.shape[0]:
            continue
        patch = context[max(0, ty0):min(context.shape[0], ty1), max(0, tx0):min(crop_w, tx1)]
        if patch.size == 0:
            continue
        try:
            got = _recognize_patch(patch, engine)
        except Exception:
            got = None
        if not got:
            continue
        text, conf = got
        from_x_px = float(tx0)
        to_x_px = float(cand["tick_bbox"][2])
        from_x = from_x_px / float(crop_w)
        to_x = to_x_px / float(crop_w)
        if not (0.0 <= from_x < to_x <= 1.0):
            continue
        from_index = _nearest_measure_index(line_result, from_x_px, crop_w)
        to_index = _nearest_measure_index(line_result, to_x_px, crop_w)
        if from_index is None or to_index is None or to_index < from_index:
            continue
        if from_index >= measure_count or to_index >= measure_count:
            continue
        found.append({
            "text": text,
            "from_measure_index": from_index,
            "to_measure_index": to_index,
            "from_x": from_x,
            "to_x": to_x,
            "bbox": _clamp_box(
                from_x,
                (crop_h + cand["text_bbox"][1]) / float(crop_h),
                to_x,
                (crop_h + cand["tick_bbox"][3]) / float(crop_h),
            ),
            "confidence": round(float(conf), 4),
            "_sort": (from_index, from_x, to_index),
        })
    if not found:
        return line_result
    found.sort(key=lambda item: item["_sort"])
    technique_texts = []
    for ordinal, item in enumerate(found, 1):
        technique_texts.append({
            "id": f"technique-{ordinal:03d}",
            "text": item["text"],
            "from_measure_index": item["from_measure_index"],
            "to_measure_index": item["to_measure_index"],
            "from_x": round(float(item["from_x"]), 6),
            "to_x": round(float(item["to_x"]), 6),
            "bbox": [round(float(v), 6) for v in item["bbox"]],
            "confidence": item["confidence"],
        })
    out = dict(line_result)
    out["technique_texts"] = technique_texts
    return out
