#!/usr/bin/env python3
"""Exploratory, non-authoritative shape-similarity probe for D-037.

No truth value or prediction is read.  The observed 14-column strip is the
visible ink of the tiny accidental immediately left of T0 in the embedded
JPEG.  Candidate flat/natural/sharp masks come from two installed notation
fonts.  For each candidate the probe searches over size, blur, x/y position
and reports the best normalized cross-correlation on the pixels that are not
covered by the two staff lines.  This is only supporting shape evidence on a
very small raster glyph; it is not OCR, not a truth adjudicator and changes
nothing.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import cv2
import numpy as np
import pymupdf
from PIL import Image, ImageDraw, ImageFont


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[5]
SOURCE_PDF = (
    Path.home()
    / "Downloads/古典吉他谱全集/杨雪霏[Romance.De.Amor]专辑全谱b.pdf"
)
SOURCE_PDF_SHA256 = (
    "4f8f5d58a2503bed3b18c50102d0f69c196b64efe4e64e5b2eb598b74d7897e7"
)
EPUBLISHERS = Path("/Applications/MuseScore.app/Wrapper/MuseScore.app/Stockpile/Fonts")
FONTS = {
    "Leland": EPUBLISHERS / "leland/Leland.otf",
    "Bravura": EPUBLISHERS / "bravura/Bravura.otf",
}
CODEPOINTS = {"flat": 0xE260, "natural": 0xE261, "sharp": 0xE262}
ROWS_BODY = np.arange(1315, 1324)
ROWS_WITH_TOP = np.array([1311, 1315, 1316, 1317, 1318, 1319, 1320, 1321, 1322, 1323])
COLUMNS = np.arange(270, 284)


def file_sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def embedded_grayscale() -> np.ndarray:
    if file_sha256(SOURCE_PDF) != SOURCE_PDF_SHA256:
        raise SystemExit("unexpected workbook PDF")
    doc = pymupdf.open(SOURCE_PDF)
    page = doc[9]
    xref = page.get_images(full=True)[0][0]
    jpeg = doc.extract_image(xref)["image"]
    image = cv2.imdecode(np.frombuffer(jpeg, np.uint8), cv2.IMREAD_GRAYSCALE)
    if image is None or image.shape != (2275, 1654):
        raise AssertionError(None if image is None else image.shape)
    return image


def render_mask(font_path: Path, codepoint: int) -> np.ndarray:
    # Render large, trim by ink bounding box, return ink=1 float mask.
    font = ImageFont.truetype(str(font_path), 480)
    canvas = Image.new("L", (800, 1800), 255)
    ImageDraw.Draw(canvas).text((100, 80), chr(codepoint), font=font, fill=0)
    mask = 1.0 - np.asarray(canvas, dtype=np.float32) / 255.0
    ys, xs = np.where(mask > 0.1)
    return mask[ys.min() : ys.max() + 1, xs.min() : xs.max() + 1]


def observations(darkness: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    body = np.clip(darkness[np.ix_(ROWS_BODY, COLUMNS)] - 8.0, 0.0, None)
    with_top = np.clip(darkness[np.ix_(ROWS_WITH_TOP, COLUMNS)] - 8.0, 0.0, None)
    # Row 1311 is a weak antialias fringe just above the upper staff line.
    # Its local blank-paper darkness is ~24-32 levels; subtract 24.
    with_top[0] = np.clip(with_top[0] - 24.0, 0.0, None)
    return body, with_top


def predict(mask: np.ndarray, w: int, h: int, blur: float, cx: float, top: int) -> np.ndarray:
    resized = cv2.resize(mask.astype(np.float32), (w, h), interpolation=cv2.INTER_AREA)
    canvas = np.zeros((36, 14), np.float32)  # local rows 1300..1335, columns 270..283
    x = int(round(cx - w / 2.0)) - 270
    y = int(round(top)) - 1300
    x0, x1 = max(0, x), min(14, x + w)
    y0, y1 = max(0, y), min(36, y + h)
    if x1 <= x0 or y1 <= y0:
        return canvas
    canvas[y0:y1, x0:x1] = resized[y0 - y : y1 - y, x0 - x : x1 - x]
    if blur > 0:
        canvas = cv2.GaussianBlur(canvas, (0, 0), sigmaX=blur, sigmaY=blur)
    return canvas


def ncc(observed: np.ndarray, predicted: np.ndarray) -> float:
    a = observed.ravel()
    b = predicted.ravel()
    a = a - a.mean()
    b = b - b.mean()
    denom = float(np.linalg.norm(a) * np.linalg.norm(b))
    return float((a * b).sum() / denom) if denom > 0 else -1.0


def main() -> None:
    gray = embedded_grayscale().astype(np.float32)
    darkness = 255.0 - gray
    body, with_top = observations(darkness)
    results = {
        "purpose": "supporting shape-similarity probe only; no truth/prediction access",
        "observed_region_in_embedded_jpeg": {
            "columns_inclusive": [270, 283],
            "clean_rows_between_staff_lines": [1315, 1323],
            "additional_top_fringe_row": 1311,
            "excluded_staff_line_bands": [[1312, 1314], [1324, 1327]],
        },
        "font_sources": {
            name: {"sha256": file_sha256(path), "glyph_codepoints": CODEPOINTS}
            for name, path in FONTS.items()
        },
        "interpretation_limit": (
            "Tiny, blurred source glyph; NCC differences are modest for natural vs sharp. "
            "Use only as auxiliary evidence with human review, never as a truth override."
        ),
        "scopes": {},
    }
    for scope, observed, row_indices in [
        ("between_stafflines_only", body, ROWS_BODY - 1300),
        ("with_visible_top_tail", with_top, ROWS_WITH_TOP - 1300),
    ]:
        scope_results = {}
        for font_name, font_path in FONTS.items():
            for glyph, cp in CODEPOINTS.items():
                mask = render_mask(font_path, cp)
                best = (-2.0, None)
                for w in range(3, 16):
                    for h in range(8, 26):
                        for blur in [0.35, 0.5, 0.65, 0.8, 1.0, 1.2]:
                            for cx in np.arange(276.5, 281.1, 0.5):
                                for top in range(1308, 1319):
                                    prediction = predict(mask, w, h, blur, cx, top)
                                    score = ncc(observed, prediction[row_indices] * 255.0)
                                    if score > best[0]:
                                        best = (
                                            score,
                                            {
                                                "w": w,
                                                "h": h,
                                                "blur_sigma": blur,
                                                "cx": float(cx),
                                                "top_y": top,
                                            },
                                        )
                scope_results.setdefault(font_name, {})[glyph] = {
                    "best_pearson_correlation": round(best[0], 6),
                    "search_parameters": best[1],
                }
                print(scope, font_name, glyph, round(best[0], 3), best[1], flush=True)
        results["scopes"][scope] = scope_results

    # Independent descriptor of stem-tail direction: weighted ink x on the
    # visible top fringe / bottom body row versus upper/second-row body.
    def weighted_x(row: int, baseline: float) -> dict[str, float]:
        weights = np.clip(darkness[row, COLUMNS] - baseline, 0.0, None)
        xs = COLUMNS.astype(np.float64)
        center = float((weights * xs).sum() / weights.sum())
        return {"row": row, "weighted_x": round(center, 3), "ink_weight": round(float(weights.sum()), 1)}

    body_top = weighted_x(1315, 8.0)
    top_fringe = weighted_x(1311, 32.0)
    body_bottom = weighted_x(1323, 8.0)
    results["tail_direction_descriptor"] = {
        "top_fringe": top_fringe,
        "body_first_clean_row": body_top,
        "body_last_clean_row": body_bottom,
        "top_minus_body_first_row_px": round(top_fringe["weighted_x"] - body_top["weighted_x"], 3),
        "bottom_minus_body_first_row_px": round(body_bottom["weighted_x"] - body_top["weighted_x"], 3),
        "note": "Upper fringe sits right of the body; bottom edge drifts left. Standard natural has the opposite slant; sharp has this orientation.",
    }
    (HERE / "template-probe-results.json").write_text(
        json.dumps(results, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )


if __name__ == "__main__":
    main()
