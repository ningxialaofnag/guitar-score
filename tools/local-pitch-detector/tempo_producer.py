#!/usr/bin/env python3
"""Printed metronome tempo detection from the explicit S1 context bands (RFC-2026-018).

The producer looks for the *printed* metronome mark (a beat-unit glyph followed by
``= N``, optionally preceded by a short Latin qualifier such as ``Moderate``) in the
same OCR context bands already supplied for expression text.  Candidates come from
ink geometry only; no truth string, page, system or fixed coordinate is consulted.

Output is one additive, optional ``tempo`` object per measure on the published
LineResult 1.1 (see contracts/recognition/schema/line-result-1.1.schema.json):

    {"id": "tempo-001", "bpm": 60, "beat_unit": "quarter",
     "qualifier": "Moderate", "bbox": [x0, y0, x1, y1], "confidence": 0.95}

``bpm`` is the printed per-minute count for the printed ``beat_unit`` (the same
meaning as the frozen truth detail).  The optional OCR runtime follows the exact
RapidOCR/model pins of ``expression_text_producer``; absent/mismatched/runtime
errors fail open and return the input LineResult unchanged.
"""
from __future__ import annotations

import math
import re
from pathlib import Path
from typing import Any

import expression_text_producer as _ep

_BEAT_UNITS = ("whole", "half", "quarter", "eighth", "16th", "32nd", "64th")
_QUARTER_PER_MINUTE_FACTOR = {
    "whole": 0.25,
    "half": 0.5,
    "quarter": 1.0,
    "eighth": 2.0,
    "16th": 4.0,
    "32nd": 8.0,
    "64th": 16.0,
}
# OCR renders the quarter-note beat-unit glyph as one of these single characters
# (RapidOCR 3.10.1 reads U+2669 mostly as J; the equals sign may absorb it).
_GLYPH_TOKENS = {"J", "j", "I", "l", "|", "1", "!", "♩", "♪"}
_QUALIFIER_RE = re.compile(r"^[A-Za-z][A-Za-z .'\-]{0,40}$")
_FULLWIDTH = str.maketrans("０１２３４５６７８９＝：　", "0123456789=: ")


def _normalize(text: str) -> str:
    return text.translate(_FULLWIDTH).strip()


def parse_tempo_text(text: str) -> dict[str, Any] | None:
    """Parse one OCR line into ``{bpm, beat_unit, qualifier}`` or ``None``.

    Conservative by design: an ``=`` followed by 1-3 digits is required, the count
    must be a plausible printed metronome value (20..400), and any qualifier must
    be short Latin text.  The current producer only emits the printed quarter unit
    (the glyph is read as J / 1 / | / ♩ or is absorbed by the equals sign); an
    explicit non-quarter glyph is not guessed from OCR noise.
    """
    normalized = _normalize(text)
    if not normalized:
        return None
    matches = list(re.finditer(r"[=:]\s*(\d{1,3})", normalized))
    if not matches:
        return None
    match = matches[-1]
    try:
        bpm = int(match.group(1))
    except ValueError:
        return None
    if bpm < 20 or bpm > 400:
        return None
    prefix = normalized[: match.start()].strip()
    tokens = prefix.split()
    glyph: str | None = None
    if tokens and tokens[-1] in _GLYPH_TOKENS:
        glyph = tokens.pop()
    # The printed quarter-note glyph may be glued to the preceding qualifier
    # ("Moderate♩ = 60") or absorbed entirely ("Moderate = 60").
    if tokens:
        tail = tokens[-1]
        if tail and tail[-1] in _GLYPH_TOKENS and all(ch.isalpha() for ch in tail[:-1]):
            glyph = tail[-1]
            rest = tail[:-1]
            if rest:
                tokens[-1] = rest
            else:
                tokens.pop()
    if tokens and any(ch not in " .'-" for ch in "".join(tokens)):
        # leftover digits/punctuation before the equals sign are not a qualifier
        cleaned = []
        for token in tokens:
            token = "".join(ch for ch in token if ch.isalpha() or ch in " .'-")
            if token.strip():
                cleaned.append(token.strip())
        tokens = cleaned
    qualifier = " ".join(tokens).strip() if tokens else None
    if qualifier is not None:
        if not qualifier or not _QUALIFIER_RE.match(qualifier):
            return None
    if glyph is not None and glyph.lower() not in {"j", "i", "l", "|", "1", "!", "♩", "♪"}:
        return None
    return {"bpm": bpm, "beat_unit": "quarter", "qualifier": qualifier}


def _recognize_tempo(patch: Any, engine: Any) -> dict[str, Any] | None:
    """OCR one candidate patch and return the best parsed tempo line."""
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
        result = engine(image, return_word_box=True, return_single_char_box=True)
    except TypeError:
        result = engine(image)
    texts = [raw for raw in (getattr(result, "txts", None) or ()) if isinstance(raw, str) and raw.strip()]
    if not texts:
        return None
    # RapidOCR may split the qualifier and the metronome mark into separate
    # text lines ("Moderate", "= 60"); parse the joined line and keep the best
    # per-line confidence as the observation confidence.
    try:
        scores = [float(s) for s in (getattr(result, "scores", None) or ())]
    except (TypeError, ValueError):
        scores = []
    finite = [s for s in scores if math.isfinite(s)]
    confidence = max(finite) if finite else 0.0
    if confidence < 0.80:
        return None
    parsed = parse_tempo_text(" ".join(texts))
    if parsed is None:
        return None
    parsed["confidence"] = max(0.0, min(1.0, confidence))
    return parsed


def _measure_for_x(line: dict[str, Any], center_x: float, crop_width: int) -> int | None:
    return _ep._measure_for_x(line, center_x, crop_width)


def enrich_from_files(
    line_result: dict[str, Any],
    *,
    crop_png_path: Path | str,
    expression_context_png_path: Path | str | None,
    line_spacing_px: float,
    engine: Any = None,
) -> dict[str, Any]:
    """Append one optional ``tempo`` object to matching measures; unchanged on failure.

    The optional above-crop context band is required so callers without it keep
    byte-identical output.  Pixel/OCR defects only skip affected candidates; they
    never invalidate the pitch LineResult.
    """
    if expression_context_png_path is None:
        return line_result
    if not (isinstance(line_spacing_px, (int, float)) and not isinstance(line_spacing_px, bool)):
        return line_result
    spacing = float(line_spacing_px)
    if not (math.isfinite(spacing) and spacing > 0.0):
        return line_result
    ocr = engine if engine is not None else _ep._engine()
    if ocr is None:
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
            got = _recognize_tempo(patch, ocr)
        except Exception:
            got = None
        if not got:
            continue
        got["x0"], got["y0"], got["x1"], got["y1"] = x0, y0, x1, y1
        found.append(got)

    if not found:
        return line_result
    deduped: list[dict[str, Any]] = []
    for item in sorted(found, key=lambda z: -z["confidence"]):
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
            new_measures.append(dict(measure))
        else:
            new_measures.append(measure)
    out["measures"] = new_measures
    changed = False
    ordinal = 0
    for item in sorted(deduped, key=lambda z: (z["x0"], z["y0"])):
        center_x = (item["x0"] + item["x1"]) / 2.0
        measure_index = _measure_for_x(out, center_x, crop_w)
        if measure_index is None:
            continue
        target = new_measures[measure_index]
        if not isinstance(target, dict):
            continue
        if target.get("tempo") is not None:
            # At most one recognized metronome per measure for now; keep the first.
            continue
        ordinal += 1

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
        target["tempo"] = {
            "id": f"tempo-{ordinal:03d}",
            "bpm": item["bpm"],
            "beat_unit": item["beat_unit"],
            "qualifier": item["qualifier"],
            "bbox": [x0n, y0n, x1n, y1n],
            "confidence": item["confidence"],
        }
        changed = True
    return out if changed else line_result


def quarter_bpm(bpm: float, beat_unit: str) -> float:
    """Printed per-minute count -> quarter-note BPM (Score.TempoMark semantics)."""
    return float(bpm) * _QUARTER_PER_MINUTE_FACTOR.get(beat_unit, 1.0)
