#!/usr/bin/env python3
"""Printed section/rehearsal mark detection ``【一】``…``【九】`` (RFC-2026-021).

Reuses the S1 above-crop expression-text band and the exact same ink candidates
and RapidOCR runtime as ``expression_text_producer``.  A section mark is an
OCR token sequence ``【`` + one CJK numeral (or an OCR dash for 一) + ``】``;
it is emitted as ``measures[].texts`` with kind ``section_mark``:

    {"id": "section-001", "kind": "section_mark",
     "text": "【一】", "bbox": [x0, y0, x1, y1], "confidence": 0.97}

No truth, page id, system id or fixed coordinate is consulted.  The OCR
runtime is optional and every failure fails open (input LineResult unchanged).
The existing expression-text producer strips these bracket tokens from its
own instruction text (``_clean_segment``), so the two classes never collide.
"""
from __future__ import annotations

import math
from pathlib import Path
from typing import Any

import expression_text_producer as _ep

_CJK_NUMERALS = "一二三四五六七八九"
# OCR reads the horizontal 一 inside【】as a dash on some pages; only inside a
# well-formed bracket pair is that dash accepted as 一.
_DASHES = {"-", "—", "–", "−", "_", "一"}
_MAX_ABOVE_CROP_SPACINGS = 8.0


def _visual_rows(tokens: list[dict[str, Any]]) -> list[list[dict[str, Any]]]:
    """Group OCR tokens into printed rows by vertical centre; each row sorted left→right."""
    def height(t: dict[str, Any]) -> float:
        return max(1.0, float(t.get("y1", 0.0)) - float(t.get("y0", 0.0)))

    def centre(t: dict[str, Any]) -> float:
        return (float(t.get("y0", 0.0)) + float(t.get("y1", 0.0))) / 2.0

    rows: list[dict[str, Any]] = []
    for token in sorted(tokens, key=centre):
        cy = centre(token)
        for row in rows:
            if abs(cy - row["cy"]) <= max(4.0, 0.4 * min(height(token), row["h"])):
                row["items"].append(token)
                row["h"] = max(row["h"], height(token))
                break
        else:
            rows.append({"cy": cy, "h": height(token), "items": [token]})
    return [sorted(row["items"], key=lambda t: float(t.get("x0", 0.0))) for row in rows]


def parse_section_tokens(tokens: list[dict[str, Any]]) -> dict[str, Any] | None:
    """Return the first bracket-numeral-bracket group on any OCR text row."""
    for line in _visual_rows(tokens):
        for start, token in enumerate(line):
            if str(token.get("c", "")).strip() != "【":
                continue
            inner: list[dict[str, Any]] = []
            end = start + 1
            while end < len(line) and end <= start + 2:
                text = str(line[end].get("c", "")).strip()
                if text == "】":
                    break
                inner.append(line[end])
                end += 1
            if end >= len(line) or str(line[end].get("c", "")).strip() != "】":
                continue
            if len(inner) != 1:
                continue
            raw = str(inner[0].get("c", "")).strip()
            if raw in _CJK_NUMERALS:
                numeral = raw
            elif raw in _DASHES:
                numeral = "一"
            else:
                continue
            confs = [float(token.get("conf", 0.0)) for token in (token, inner[0], line[end])]
            if min(confs) < 0.80:
                continue
            return {
                "text": f"【{numeral}】",
                "confidence": sum(confs) / len(confs),
                "token_index": start,
            }
    return None


def enrich_from_files(
    line_result: dict[str, Any],
    *,
    crop_png_path: Path | str,
    expression_context_png_path: Path | str | None,
    line_spacing_px: float,
) -> dict[str, Any]:
    """Append optional ``section_mark`` text objects; unchanged on any failure."""
    if expression_context_png_path is None:
        return line_result
    if not (isinstance(line_spacing_px, (int, float)) and not isinstance(line_spacing_px, bool)):
        return line_result
    spacing = float(line_spacing_px)
    if not (math.isfinite(spacing) and spacing > 0.0):
        return line_result
    engine = _ep._engine()
    if engine is None:
        return line_result
    try:
        import numpy as np
        from PIL import Image

        with Image.open(crop_png_path) as opened:
            crop = np.array(opened.convert("L"))
        with Image.open(expression_context_png_path) as opened:
            top = np.array(opened.convert("L"))
        if crop.ndim != 2 or top.ndim != 2:
            return line_result
        crop_h, crop_w = crop.shape[0], crop.shape[1]
        if crop_w <= 0 or crop_h <= 0:
            return line_result
        if top.shape[1] != crop_w or top.shape[0] <= 0:
            return line_result
        band = np.concatenate([top, crop], axis=0)
    except Exception:
        return line_result

    try:
        boxes = _ep._candidates(band, top.shape[0], crop_h, spacing)
    except Exception:
        return line_result
    max_above_px = spacing * _MAX_ABOVE_CROP_SPACINGS
    boxes = [box for box in boxes if top.shape[0] - box[3] <= max_above_px]

    found: list[dict[str, Any]] = []
    for x0, y0, x1, y1 in boxes:
        pad = 14
        cx0 = max(0, x0 - pad)
        cy0 = max(0, y0 - pad)
        cx1 = min(band.shape[1], x1 + pad)
        cy1 = min(band.shape[0], y1 + pad)
        patch = band[cy0:cy1, cx0:cx1]
        if patch.size == 0:
            continue
        try:
            import numpy as np  # noqa: F401
            got = _ep._recognize_crop(patch, engine)
            if got is None:
                # _recognize_crop rejects bracket-only text via _clean_segment;
                # fetch the raw token stream for the same patch instead.
                from PIL import Image, ImageOps

                image = Image.fromarray(patch)
                image = ImageOps.expand(image, border=14, fill=255)
                image = image.resize(
                    (max(1, round(image.width * 1.5)), max(1, round(image.height * 1.5))),
                    Image.LANCZOS,
                )
                image = ImageOps.expand(image, border=24, fill=255)
                try:
                    result = engine(image, return_word_box=True, return_single_char_box=True)
                except TypeError:
                    result = engine(image)
                tokens = _ep._flatten_tokens(result)
            else:
                # Re-run the OCR to get tokens even when a normal text segment
                # (e.g. expression text next to the mark) was returned.
                from PIL import Image, ImageOps

                image = Image.fromarray(patch)
                image = ImageOps.expand(image, border=14, fill=255)
                image = image.resize(
                    (max(1, round(image.width * 1.5)), max(1, round(image.height * 1.5))),
                    Image.LANCZOS,
                )
                image = ImageOps.expand(image, border=24, fill=255)
                try:
                    result = engine(image, return_word_box=True, return_single_char_box=True)
                except TypeError:
                    result = engine(image)
                tokens = _ep._flatten_tokens(result)
        except Exception:
            tokens = []
        if not tokens:
            continue
        parsed = parse_section_tokens(tokens)
        if parsed is None:
            continue
        found.append({
            **parsed,
            "x0": x0, "y0": y0, "x1": x1, "y1": y1,
            "center_x": (x0 + x1) / 2.0,
        })

    if not found:
        return line_result
    # Deduplicate overlapping candidates that cover the same printed mark.
    deduped: list[dict[str, Any]] = []
    for item in sorted(found, key=lambda z: (-z["confidence"], z["x0"], z["y0"])):
        if any(
            abs(item["x0"] - kept["x0"]) < 40 and abs(item["y0"] - kept["y0"]) < 25
            for kept in deduped
        ):
            continue
        deduped.append(item)

    measures = line_result.get("measures")
    if not isinstance(measures, list) or not measures:
        return line_result
    out = dict(line_result)
    new_measures = []
    for measure in measures:
        if isinstance(measure, dict):
            copied = dict(measure)
            copied["texts"] = list(measure.get("texts") or [])
            new_measures.append(copied)
        else:
            new_measures.append(measure)
    out["measures"] = new_measures
    existing_ids = {
        text.get("id")
        for measure in new_measures
        if isinstance(measure, dict)
        for text in (measure.get("texts") or [])
        if isinstance(text, dict)
    }
    ordinal = 0
    changed = False
    for item in sorted(deduped, key=lambda z: (z["x0"], z["y0"])):
        measure_index = _ep._measure_for_x(out, item["center_x"], crop_w)
        if measure_index is None:
            continue
        target = new_measures[measure_index]
        if not isinstance(target, dict):
            continue
        ordinal += 1
        text_id = f"section-{ordinal:03d}"
        while text_id in existing_ids:
            ordinal += 1
            text_id = f"section-{ordinal:03d}"
        existing_ids.add(text_id)

        def norm_x(value: float) -> float:
            return max(0.0, min(1.0, value / float(crop_w)))

        def norm_y(value: float) -> float:
            return max(0.0, min(1.0, (value - float(top.shape[0])) / float(crop_h)))

        x0n, x1n = norm_x(item["x0"]), norm_x(item["x1"])
        y0n, y1n = norm_y(item["y0"]), norm_y(item["y1"])
        if x1n <= x0n:
            x1n = min(1.0, x0n + 0.005)
            if x1n <= x0n:
                x0n = max(0.0, x1n - 0.005)
        if y1n <= y0n:
            y1n = min(1.0, y0n + 0.005)
            if y1n <= y0n:
                y0n = max(0.0, y1n - 0.005)
        target["texts"].append({
            "id": text_id,
            "kind": "section_mark",
            "text": item["text"],
            "bbox": [x0n, y0n, x1n, y1n],
            "confidence": max(0.0, min(1.0, float(item["confidence"]))),
        })
        changed = True
    return out if changed else line_result
