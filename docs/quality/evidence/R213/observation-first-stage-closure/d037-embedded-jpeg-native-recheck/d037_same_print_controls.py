#!/usr/bin/env python3
"""Compare D-037's visible endpoint centroids with same-workbook glyphs.

This is a narrowly scoped morphology audit.  It reads only the original
workbook's embedded page JPEGs and writes review crops plus one JSON record.
It does not read a prediction or truth label, call a model, change the frozen
pages, or assign D-037 a final glyph class.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import cv2
import numpy as np
import pymupdf


HERE = Path(__file__).resolve().parent
SOURCE_PDF = (
    Path.home()
    / "Downloads/古典吉他谱全集/杨雪霏[Romance.De.Amor]专辑全谱b.pdf"
)
SOURCE_PDF_SHA256 = (
    "4f8f5d58a2503bed3b18c50102d0f69c196b64efe4e64e5b2eb598b74d7897e7"
)
PAGES = {
    "p04": {
        "pdf_page_index_0based": 8,
        "jpeg_xref": 32,
        "jpeg_sha256": "2151daa86cf777bc2d7a292e9ffcec13a5017e0e7de9c1ff5bda5bef7ae51a0e",
        "jpeg_bytes": 337153,
        "shape_hw": [2306, 1654],
    },
    "p05": {
        "pdf_page_index_0based": 9,
        "jpeg_xref": 36,
        "jpeg_sha256": "381be07508f156094edc5fcad5a0a0468f3874d60e975c7c7df093ff5f78b72b",
        "jpeg_bytes": 253808,
        "shape_hw": [2275, 1654],
    },
}


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def file_sha256(path: Path) -> str:
    return sha256(path.read_bytes())


def extract_grayscale(doc: pymupdf.Document, key: str) -> tuple[np.ndarray, dict]:
    spec = PAGES[key]
    page = doc[spec["pdf_page_index_0based"]]
    images = page.get_images(full=True)
    if len(images) != 1 or images[0][0] != spec["jpeg_xref"]:
        raise AssertionError((key, images))
    info = doc.extract_image(spec["jpeg_xref"])
    jpeg = info["image"]
    if len(jpeg) != spec["jpeg_bytes"] or sha256(jpeg) != spec["jpeg_sha256"]:
        raise AssertionError(f"{key} embedded JPEG digest changed")
    image = cv2.imdecode(np.frombuffer(jpeg, np.uint8), cv2.IMREAD_GRAYSCALE)
    if image is None or list(image.shape) != spec["shape_hw"]:
        raise AssertionError(None if image is None else image.shape)
    return image, {
        "page_index_0based": spec["pdf_page_index_0based"],
        "embedded_jpeg_xref": spec["jpeg_xref"],
        "embedded_jpeg_shape_hw": spec["shape_hw"],
        "embedded_jpeg_bytes": len(jpeg),
        "embedded_jpeg_sha256": sha256(jpeg),
    }


def weighted_row_center(
    darkness: np.ndarray, rows: list[int], cols: list[int], threshold: float
) -> dict:
    weights = np.clip(darkness[np.ix_(rows, cols)] - threshold, 0.0, None)
    column_weights = weights.sum(axis=0)
    x = np.asarray(cols, dtype=np.float64)
    return {
        "weighted_x": round(float((column_weights * x).sum() / column_weights.sum()), 3),
        "weighted_mass": round(float(column_weights.sum()), 1),
    }


def main() -> None:
    actual = file_sha256(SOURCE_PDF)
    if actual != SOURCE_PDF_SHA256:
        raise SystemExit(f"unexpected workbook PDF: {actual}")
    doc = pymupdf.open(SOURCE_PDF)
    p04, p04_meta = extract_grayscale(doc, "p04")
    p05, p05_meta = extract_grayscale(doc, "p05")
    d04 = 255.0 - p04.astype(np.float32)
    d05 = 255.0 - p05.astype(np.float32)

    # Two visually unambiguous, full-size printed controls from the same
    # workbook.  The p04 m60 natural is far larger than the target; the p05
    # key-signature sharp is printed at every system opening on this page.
    natural = {
        "font_or_workbook_context": "p04 m60 clear full-size natural, same workbook",
        "ink_bbox_inclusive": [498, 507, 1898, 1936],
        "top_stem_rows_and_cols": [[1898, 1906], [498, 500]],
        "bottom_stem_rows_and_cols": [[1932, 1936], [505, 507]],
    }
    top = weighted_row_center(d04, list(range(1898, 1907)), list(range(498, 501)), 0.0)
    bottom = weighted_row_center(d04, list(range(1932, 1937)), list(range(505, 508)), 0.0)
    natural["top_stem"] = top
    natural["bottom_stem"] = bottom
    natural["bottom_minus_top_px"] = round(bottom["weighted_x"] - top["weighted_x"], 3)

    sharp = {
        "font_or_workbook_context": "p05 system-4 opening key-signature sharp, same page",
        "ink_bbox_inclusive": [241, 252, 1283, 1317],
        "top_rows_and_cols": [[1283, 1284], [241, 252]],
        "bottom_row_and_cols": [[1317], [241, 252]],
    }
    top = weighted_row_center(d05, [1283, 1284], list(range(241, 253)), 0.0)
    bottom = weighted_row_center(d05, [1317], list(range(241, 253)), 0.0)
    sharp["top_stem"] = top
    sharp["bottom_stem"] = bottom
    sharp["bottom_minus_top_px"] = round(bottom["weighted_x"] - top["weighted_x"], 3)

    # Target: use the local paper/base level immediately to the left of the
    # 14-pixel glyph region.  Rows 1312-1314 are the staff line and are never
    # used as glyph observations.  Row 1324 has a strong line antialias
    # baseline (about 61 levels here), so subtracting the local background is
    # required; the earlier report's fixed subtraction was conservative.
    cols = list(range(273, 283))
    body_rows = list(range(1315, 1324))
    row_centers = []
    for y in [1310, 1311, *body_rows, 1324]:
        base = float(np.median(d05[y, 266:271]))
        weights = np.clip(d05[y, cols] - base, 0.0, None)
        center = float((weights * np.asarray(cols)).sum() / weights.sum())
        row_centers.append(
            {
                "row": y,
                "local_baseline": round(base, 3),
                "weighted_x": round(center, 3),
                "weighted_mass": round(float(weights.sum()), 1),
            }
        )
    by_row = {r["row"]: r["weighted_x"] for r in row_centers}
    slope = float(np.polyfit(body_rows, [by_row[y] for y in body_rows], 1)[0])

    # Threshold sensitivity of the earlier report's same rows/columns.  Its
    # bottom conclusion is stable; the top shift magnitude depends on cut.
    sensitivity = []
    old_cols = list(range(270, 284))
    for threshold in [0, 2, 8, 16, 24, 32, 40, 60]:
        def center(row: int) -> float:
            w = np.clip(d05[row, old_cols] - threshold, 0.0, None)
            return float((w * np.asarray(old_cols)).sum() / w.sum())

        sensitivity.append(
            {
                "threshold": threshold,
                "top_fringe_minus_first_clean_row_px": round(center(1311) - center(1315), 3),
                "last_clean_row_minus_first_px": round(center(1323) - center(1315), 3),
            }
        )

    preview_specs = {
        "d037-same-print-natural-p04m60-nearest12x.png": (p04, (494, 512, 1894, 1942), 12),
        "d037-same-print-sharp-p05-key-nearest12x.png": (p05, (238, 258, 1278, 1322), 12),
    }
    outputs = {}
    for name, (image, box, zoom) in preview_specs.items():
        left, right, upper, lower = box
        crop = image[upper:lower, left:right]
        enlarged = cv2.resize(crop, None, fx=zoom, fy=zoom, interpolation=cv2.INTER_NEAREST)
        target = HERE / name
        if not cv2.imwrite(str(target), enlarged):
            raise SystemExit(f"write failed: {target}")
        outputs[name] = {
            "source_box_ltrb_in_embedded_jpeg": list(box),
            "nearest_neighbor_integer_zoom": zoom,
            "output_shape_hw": list(enlarged.shape[:2]),
            "bytes": target.stat().st_size,
            "sha256": file_sha256(target),
        }

    result = {
        "purpose": (
            "D-037 same-workbook printed-glyph orientation control; auxiliary "
            "morphology evidence only, no truth/prediction read and no final label"
        ),
        "workbook_pdf": {"file_name": SOURCE_PDF.name, "sha256": actual},
        "source_pages": {"p04": p04_meta, "p05": p05_meta},
        "reference_glyphs": {"natural": natural, "sharp": sharp},
        "target": {
            "embedded_page": "p05",
            "observation_columns_used": cols,
            "staff_line_rows_excluded": [1312, 1313, 1314],
            "row_centers": row_centers,
            "top_fringe_row1311_minus_first_clean_row1315_px": round(
                by_row[1311] - by_row[1315], 3
            ),
            "last_pre_line_row1324_minus_first_clean_row1315_px": round(
                by_row[1324] - by_row[1315], 3
            ),
            "all_body_rows_linear_slope_px_per_row": round(slope, 4),
        },
        "earlier_fixed_threshold_sensitivity": sensitivity,
        "interpretation_boundary": (
            "The full-size same-print natural shifts right from top stem to bottom stem, "
            "while the sharp shifts left; the tiny target has the sharp-like direction "
            "for its visible extreme rows. Magnitudes are subpixel/tiny, the clean-body "
            "row centers oscillate (linear slope is not a uniform diagonal), and this "
            "cannot override the inconclusive blind votes or decide D-037 by itself."
        ),
        "outputs": outputs,
    }
    (HERE / "same-print-controls-results.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(result, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
