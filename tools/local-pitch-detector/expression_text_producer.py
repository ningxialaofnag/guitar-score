#!/usr/bin/env python3
"""Printed expression-text detection from explicitly supplied pixel bands.

RFC-2026-017 (additive): reuses ``LineResult.measures[].texts`` with kind
``instruction``; no recognition schema change.  The worker supplies the S1
system crop, the optional tall band above it (``expression_context_png``) and
the existing below-crop context.  Candidates are found only from ink geometry
and OCR — no truth string table, page/system id, measure or fixed coordinate is
consulted.

The OCR runtime is an optional host dependency (RapidOCR/ONNX Runtime, exact
models pinned below).  When it is absent, mismatched or raises, the function
returns the input LineResult unchanged: existing pitch/detection output and
worker identity stay valid.  Production code never references a personal venv
or cache path.
"""
from __future__ import annotations

import hashlib
import logging
import math
import re
import statistics
import threading
from pathlib import Path
from typing import Any

LOGGER = logging.getLogger(__name__)

# Pinned host OCR models (RapidOCR 3.10.1 / onnxruntime 1.32.0, PP-OCRv6 small).
_MODEL_SHA256 = {
    "PP-OCRv6_det_small.onnx": "090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f",
    "PP-OCRv6_rec_small.onnx": "6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884",
    "ch_ppocr_mobile_v2.0_cls_mobile.onnx": "e47acedf663230f8863ff1ab0e64dd2d82b838fceb5957146dab185a89d6215c",
}

_CJK = "\u3400-\u9fff"
_CJK_RE = re.compile(f"[{_CJK}]")
_NUMERALS = set("一二三四五六七八九十百千万零〇壹贰叁肆伍陆柒捌玖拾")
_META_WORDS = ("作曲", "编曲", "作词", "词曲", "演奏", "制谱", "扒谱", "上传", "扫描", "版权所有")
_NO_SPACE_BEFORE = set("地的得了过着吗呢吧啊呀哦们")
_NO_SPACE_AFTER = set("，。、；：！？…")
# A printed instruction belongs to the system it sits above; page-header credits
# (e.g. 编曲：…) can be 10-15 line spacings above the crop.  All 21 frozen truth
# texts sit within 0-6.5 line spacings of the crop top; 8 spacings keeps a
# margin while rejecting far page furniture before OCR.  This is a locality
# bound in the same unit as the S1 crop, not a truth lookup.
_MAX_ABOVE_CROP_SPACINGS = 8.0

_ENGINE: Any = None
_ENGINE_FAILED = False
_ENGINE_LOCK = threading.Lock()


def _model_dir() -> Path | None:
    try:
        import rapidocr  # type: ignore

        return Path(rapidocr.__file__).resolve().parent / "models"
    except Exception:
        return None


def _models_ready() -> bool:
    root = _model_dir()
    if root is None:
        return False
    try:
        for name, expected in _MODEL_SHA256.items():
            path = root / name
            if not path.is_file():
                return False
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            if digest != expected:
                LOGGER.warning("expression OCR model hash mismatch: %s", name)
                return False
    except Exception:
        return False
    return True


def _engine() -> Any:
    """Lazy, process-local OCR engine; returns None on any unavailable runtime."""
    global _ENGINE, _ENGINE_FAILED
    if _ENGINE is not None or _ENGINE_FAILED:
        return _ENGINE
    with _ENGINE_LOCK:
        if _ENGINE is not None or _ENGINE_FAILED:
            return _ENGINE
        try:
            if not _models_ready():
                _ENGINE_FAILED = True
                return None
            from rapidocr import RapidOCR  # type: ignore

            try:
                _ENGINE = RapidOCR(params={"Global.log_level": "ERROR"})
            except TypeError:
                _ENGINE = RapidOCR()
        except Exception as exc:  # optional host dependency: fail open, no crash
            _ENGINE_FAILED = True
            LOGGER.warning("expression OCR unavailable; texts left empty: %s", exc)
            return None
        return _ENGINE


def _reset_engine_for_tests() -> None:
    global _ENGINE, _ENGINE_FAILED
    with _ENGINE_LOCK:
        _ENGINE = None
        _ENGINE_FAILED = False


def _candidates(gray: Any, top_height: int, crop_height: int, spacing: float) -> list[list[int]]:
    """Ink-line candidates in the assembled band; no truth/page/system input."""
    import cv2
    import numpy as np

    if gray.shape[0] < 8 or gray.shape[1] < 8 or spacing <= 0.0 or not math.isfinite(spacing):
        return []
    zones = [
        (0, min(gray.shape[0], top_height + int(round(spacing * 4.5)))),
        (
            max(0, top_height + crop_height - int(round(spacing * 1.5))),
            gray.shape[0],
        ),
    ]
    out: list[list[int]] = []
    for z0, z1 in zones:
        if z1 - z0 < 8:
            continue
        sub = gray[z0:z1]
        ink = (sub < 205).astype(np.uint8)
        # Remove long horizontal rules (staff/TAB lines) and long vertical stems.
        ink = cv2.subtract(
            ink, cv2.morphologyEx(ink, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (80, 1)))
        )
        ink = cv2.subtract(
            ink, cv2.morphologyEx(ink, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (1, 55)))
        )
        rows = (ink.sum(axis=1) > 0).astype(np.uint8)
        for i in range(1, len(rows) - 1):
            if rows[i] == 0 and rows[i - 1] and rows[i + 1]:
                rows[i] = 1
        ybands: list[tuple[int, int]] = []
        start = None
        for i, value in enumerate(rows):
            if value and start is None:
                start = i
            if not value and start is not None:
                ybands.append((start, i - 1))
                start = None
        if start is not None:
            ybands.append((start, len(rows) - 1))
        for y0, y1 in ybands:
            if y1 - y0 + 1 > 3.4 * spacing or y1 - y0 + 1 < 0.85 * spacing:
                continue
            cols = (ink[y0 : y1 + 1].sum(axis=0) > 0).astype(np.uint8)
            bridge = max(1, int(round(0.35 * spacing)))
            cols = cv2.dilate(cols.reshape(1, -1), np.ones((1, bridge + 1), np.uint8)).reshape(-1)
            xbands: list[tuple[int, int]] = []
            xs = None
            for i, value in enumerate(cols):
                if value and xs is None:
                    xs = i
                if not value and xs is not None:
                    xbands.append((xs, i - 1))
                    xs = None
            if xs is not None:
                xbands.append((xs, len(cols) - 1))
            merged: list[tuple[int, int]] = []
            for a, b in xbands:
                if merged and a - merged[-1][1] - 1 <= 1.6 * spacing:
                    merged[-1] = (merged[-1][0], b)
                else:
                    merged.append((a, b))
            for x0, x1 in merged:
                if x1 - x0 + 1 < 2.2 * spacing:
                    continue
                region = ink[y0 : y1 + 1, x0 : x1 + 1]
                ys, xs2 = np.where(region > 0)
                if len(xs2) == 0:
                    continue
                bx0 = x0 + int(xs2.min())
                bx1 = x0 + int(xs2.max())
                by0 = z0 + y0 + int(ys.min())
                by1 = z0 + y0 + int(ys.max())
                w = bx1 - bx0 + 1
                h = by1 - by0 + 1
                if h <= 0 or w / h < 1.6 or w > 0.65 * gray.shape[1]:
                    continue
                out.append([bx0, by0, bx1, by1])
    # Deduplicate overlapping zones/candidates; keep the first (left-top/large) box.
    out.sort(key=lambda b: (b[0], b[1], -(b[2] - b[0]) * (b[3] - b[1])))
    deduped: list[list[int]] = []
    for box in out:
        area = (box[2] - box[0] + 1) * (box[3] - box[1] + 1)
        drop = False
        for other in deduped:
            ix = max(0, min(box[2], other[2]) - max(box[0], other[0]) + 1)
            iy = max(0, min(box[3], other[3]) - max(box[1], other[1]) + 1)
            other_area = (other[2] - other[0] + 1) * (other[3] - other[1] + 1)
            if ix * iy / float(max(1, min(area, other_area))) > 0.5:
                drop = True
                break
        if not drop:
            deduped.append(box)
    return deduped


def _clean_segment(raw_chars: str) -> tuple[str | None, int]:
    s = re.sub(r"【[^】]{0,12}】", " ", raw_chars)
    best = None
    best_n = 0
    for match in re.finditer(f"[{_CJK}，。、；：！？…]+", s):
        seg = match.group(0)
        n = len(_CJK_RE.findall(seg))
        if n < 2:
            continue
        if all(ch in _NUMERALS or ch in "，。、；：！？…" for ch in seg):
            continue
        if any(word in seg for word in _META_WORDS):
            continue
        if n > best_n:
            best, best_n = seg, n
    if best is None:
        return None, -1
    pos = raw_chars.find(best)
    if pos < 0:
        return None, -1
    return best, pos


def _flatten_tokens(result: Any) -> list[dict[str, Any]]:
    groups: list[list[dict[str, Any]]] = []
    for word_group in result.word_results or []:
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
                tokens.append(
                    {
                        "c": char,
                        "conf": float(conf),
                        "x0": min(xs),
                        "x1": max(xs),
                        "y0": min(ys),
                        "y1": max(ys),
                    }
                )
            except (TypeError, ValueError):
                continue
        if tokens:
            groups.append(tokens)
    groups.sort(key=lambda g: (min(t["y0"] for t in g), min(t["x0"] for t in g)))
    return [token for group in groups for token in group]


def _recognize_crop(crop: Any, engine: Any) -> dict[str, Any] | None:
    """Recognize one candidate crop and restore printed gaps from glyph pitch."""
    import numpy as np
    from PIL import Image, ImageOps

    image = Image.fromarray(crop)
    image = ImageOps.expand(image, border=14, fill=255)
    image = image.resize(
        (max(1, round(image.width * 1.5)), max(1, round(image.height * 1.5))),
        Image.LANCZOS,
    )
    image = ImageOps.expand(image, border=24, fill=255)
    pixels = np.array(image)
    try:
        result = engine(image, return_word_box=True, return_single_char_box=True)
    except TypeError:
        result = engine(image)
    tokens = _flatten_tokens(result)
    if not tokens:
        return None
    raw = "".join(t["c"] for t in tokens)
    text, start = _clean_segment(raw)
    if text is None:
        return None
    end = start + len(text)
    if end > len(tokens):
        return None
    seg_tokens = tokens[start:end]
    if "".join(t["c"] for t in seg_tokens) != text:
        return None
    cjk_confs = [t["conf"] for t in seg_tokens if _CJK_RE.match(t["c"])]
    if not cjk_confs:
        return None
    mean_conf = float(sum(cjk_confs) / len(cjk_confs))
    min_conf = float(min(cjk_confs))
    if mean_conf < 0.80 or min_conf < 0.70:
        return None

    # Tight ink centers in non-overlapping slots around OCR character boxes.
    # Word boxes may be padded/shifted, so raw box gaps are not used directly.
    centers: list[float] = []
    for n, token in enumerate(seg_tokens):
        x0, x1, y0, y1 = token["x0"], token["x1"], token["y0"], token["y1"]
        here = (x0 + x1) / 2.0
        prev = (seg_tokens[n - 1]["x0"] + seg_tokens[n - 1]["x1"]) / 2.0 if n > 0 else here - (x1 - x0)
        nxt = (
            (seg_tokens[n + 1]["x0"] + seg_tokens[n + 1]["x1"]) / 2.0
            if n + 1 < len(seg_tokens)
            else here + (x1 - x0)
        )
        lo = max(0, int((prev + here) / 2.0))
        hi = min(pixels.shape[1] - 1, int((here + nxt) / 2.0))
        yy0 = max(0, int(y0))
        yy1 = min(pixels.shape[0] - 1, int(y1))
        region = pixels[yy0 : yy1 + 1, lo : hi + 1].astype(float)
        weights = np.clip(205.0 - region, 0.0, None)
        columns = weights.sum(axis=0)
        if columns.sum() > 0:
            cx = lo + float((columns * np.arange(len(columns))).sum() / columns.sum())
        else:
            cx = here
        centers.append(cx)

    pitches = [centers[i + 1] - centers[i] for i in range(len(centers) - 1)]
    median_pitch = statistics.median(pitches) if pitches else 0.0
    chars = [token["c"] for token in seg_tokens]
    output = ""
    for i, char in enumerate(chars):
        output += char
        if i < len(chars) - 1:
            insert = median_pitch > 0.0 and pitches[i] > 1.13 * median_pitch
            if (
                char in _NO_SPACE_AFTER
                or chars[i + 1] in _NO_SPACE_BEFORE
                or chars[i + 1] in "，。、；：！？…"
            ):
                insert = False
            if insert:
                output += " "
    return {"text": output, "score": mean_conf, "min_conf": min_conf}


def _measure_for_x(line: dict[str, Any], center_x: float, crop_width: int) -> int | None:
    best: int | None = None
    best_overlap = -1.0
    best_distance = float("inf")
    for index, measure in enumerate(line.get("measures") or []):
        if not isinstance(measure, dict):
            continue
        xs: list[float] = []
        for event in measure.get("events") or []:
            if not isinstance(event, dict):
                continue
            bbox = event.get("bbox")
            if not isinstance(bbox, list) or len(bbox) != 4:
                continue
            xs.extend((float(bbox[0]) * crop_width, float(bbox[2]) * crop_width))
        if not xs:
            continue
        left, right = min(xs), max(xs)
        overlap = max(0.0, min(right, center_x + 0.5) - max(left, center_x - 0.5))
        distance = 0.0 if left <= center_x <= right else min(abs(center_x - left), abs(center_x - right))
        if overlap > best_overlap + 1e-9 or (abs(overlap - best_overlap) <= 1e-9 and distance < best_distance):
            best = index
            best_overlap = overlap
            best_distance = distance
    if best is None and line.get("measures"):
        best = 0
    return best


def enrich_from_files(
    line_result: dict[str, Any],
    *,
    crop_png_path: Path | str,
    expression_context_png_path: Path | str | None,
    context_png_path: Path | str | None,
    line_spacing_px: float,
) -> dict[str, Any]:
    """Append expression texts to ``measures[].texts``; unchanged on any failure.

    The optional tall above-crop band is required for this feature so old/local
    callers without it keep byte-identical output.  Pixel defects only disable or
    skip affected candidates; they never invalidate the pitch LineResult.
    """
    if expression_context_png_path is None:
        return line_result
    if not (isinstance(line_spacing_px, (int, float)) and not isinstance(line_spacing_px, bool)):
        return line_result
    spacing = float(line_spacing_px)
    if not (math.isfinite(spacing) and spacing > 0.0):
        return line_result
    engine = _engine()
    if engine is None:
        return line_result
    try:
        import numpy as np
        from PIL import Image

        with Image.open(crop_png_path) as opened:
            crop = np.array(opened.convert("L"))
        with Image.open(expression_context_png_path) as opened:
            top = np.array(opened.convert("L"))
        bottom = None
        if context_png_path is not None:
            with Image.open(context_png_path) as opened:
                bottom = np.array(opened.convert("L"))
        if crop.ndim != 2 or top.ndim != 2:
            return line_result
        crop_h, crop_w = crop.shape[0], crop.shape[1]
        if crop_w <= 0 or crop_h <= 0:
            return line_result
        if top.shape[1] != crop_w or top.shape[0] <= 0:
            return line_result
        if bottom is not None and (bottom.ndim != 2 or bottom.shape[1] != crop_w):
            return line_result
        parts = [top, crop] + ([bottom] if bottom is not None else [])
        band = np.concatenate(parts, axis=0)
    except Exception:
        return line_result

    try:
        boxes = _candidates(band, top.shape[0], crop_h, spacing)
    except Exception:
        return line_result
    # RFC-2026-017 P1 fix: only text anchored close enough to this system can be
    # its instruction.  Page headers/footers sit much farther above the crop;
    # drop them before OCR so a missed label ("编曲：") cannot leak a name fragment.
    max_above_px = spacing * _MAX_ABOVE_CROP_SPACINGS
    crop_top = top.shape[0]
    boxes = [box for box in boxes if crop_top - box[3] <= max_above_px]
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
            got = _recognize_crop(patch, engine)
        except Exception:
            got = None
        if not got:
            continue
        got["x0"], got["y0"], got["x1"], got["y1"] = x0, y0, x1, y1
        found.append(got)

    if not found:
        return line_result

    # De-duplicate candidates that cover the same printed line through overlapping zones.
    deduped: list[dict[str, Any]] = []
    for item in sorted(found, key=lambda z: -z["score"]):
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
    changed = False
    existing_ids = {
        text.get("id")
        for measure in new_measures
        if isinstance(measure, dict)
        for text in (measure.get("texts") or [])
        if isinstance(text, dict)
    }
    ordinal = 0
    for item in sorted(deduped, key=lambda z: (z["x0"], z["y0"])):
        center_x = (item["x0"] + item["x1"]) / 2.0
        center_band_y = (item["y0"] + item["y1"]) / 2.0
        measure_index = _measure_for_x(out, center_x, crop_w)
        if measure_index is None:
            continue
        target = new_measures[measure_index]
        if not isinstance(target, dict):
            continue
        ordinal += 1
        text_id = f"expr-{ordinal:03d}"
        while text_id in existing_ids:
            ordinal += 1
            text_id = f"expr-{ordinal:03d}"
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
        target["texts"].append(
            {
                "id": text_id,
                "kind": "instruction",
                "text": item["text"],
                "bbox": [x0n, y0n, x1n, y1n],
                "confidence": max(0.0, min(1.0, float(item["score"]))),
            }
        )
        changed = True
    return out if changed else line_result
