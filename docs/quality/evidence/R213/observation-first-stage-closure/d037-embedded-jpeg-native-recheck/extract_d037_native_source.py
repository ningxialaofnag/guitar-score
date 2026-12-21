#!/usr/bin/env python3
"""Read D-037 from the workbook PDF's own embedded JPEG, without resampling.

The R206 ten-page working PDF and the original workbook PDF contain the same
1654x2275 JPEG for p05.  This script verifies that byte identity and writes
only nearest-neighbour review crops from the embedded JPEG pixels.  It does
not read a prediction or truth label, change source evidence, or decide a
glyph class.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import cv2
import numpy as np
import pymupdf
from PIL import Image


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[5]
SOURCE_PDF = (
    Path.home()
    / "Downloads/古典吉他谱全集/杨雪霏[Romance.De.Amor]专辑全谱b.pdf"
)
SOURCE_PDF_SHA256 = (
    "4f8f5d58a2503bed3b18c50102d0f69c196b64efe4e64e5b2eb598b74d7897e7"
)
WORKING_PDF = Path("/tmp/gs-quality/sueno/r206-sueno-10p.pdf")
WORKING_PDF_SHA256 = (
    "568b0d6ad909f3cd63d647c01370dd362c09e0b8b4042c2380836043197bb464"
)
SOURCE_PAGE_INDEX = 9  # PDF page 10 of the workbook = p05 in the ten-page run.
WORKING_PAGE_INDEX = 4
JPEG_SHA256 = "381be07508f156094edc5fcad5a0a0468f3874d60e975c7c7df093ff5f78b72b"
JPEG_BYTES = 253808
JPEG_SHAPE = (2275, 1654)  # rows, columns
PREPROCESS_META = (
    ROOT
    / "docs/quality/evidence/R213/runs/p05/preprocess/preprocess-meta.json"
)


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def file_sha256(path: Path) -> str:
    return sha256(path.read_bytes())


def main() -> None:
    actual = file_sha256(SOURCE_PDF)
    if actual != SOURCE_PDF_SHA256:
        raise SystemExit(f"unexpected workbook PDF: {actual}")

    original = pymupdf.open(SOURCE_PDF)
    page = original[SOURCE_PAGE_INDEX]
    source_images = page.get_images(full=True)
    if len(source_images) != 1:
        raise AssertionError(f"expected one embedded page image, got {source_images}")
    source_xref = source_images[0][0]
    info = original.extract_image(source_xref)
    jpeg = info["image"]
    if (info["width"], info["height"]) != (JPEG_SHAPE[1], JPEG_SHAPE[0]):
        raise AssertionError((info["width"], info["height"]))
    if len(jpeg) != JPEG_BYTES or sha256(jpeg) != JPEG_SHA256:
        raise AssertionError("embedded JPEG digest changed")

    working_identity = None
    if WORKING_PDF.exists():
        actual_working = file_sha256(WORKING_PDF)
        if actual_working != WORKING_PDF_SHA256:
            raise AssertionError(f"unexpected R206 working PDF: {actual_working}")
        working = pymupdf.open(WORKING_PDF)
        working_page = working[WORKING_PAGE_INDEX]
        working_images = working_page.get_images(full=True)
        if len(working_images) != 1:
            raise AssertionError(working_images)
        working_xref = working_images[0][0]
        working_jpeg = working.extract_image(working_xref)["image"]
        working_identity = {
            "r206_pdf_sha256": actual_working,
            "page_index_0based": WORKING_PAGE_INDEX,
            "embedded_jpeg_xref": working_xref,
            "same_jpeg_bytes_as_workbook": working_jpeg == jpeg,
        }
        if working_jpeg != jpeg:
            raise AssertionError("working PDF does not carry the workbook JPEG")

    image = cv2.imdecode(np.frombuffer(jpeg, np.uint8), cv2.IMREAD_COLOR)
    if image is None or image.shape[:2] != JPEG_SHAPE:
        raise AssertionError(None if image is None else image.shape)

    # Coordinates are half-open pixel boxes in the embedded JPEG's own
    # 1654x2275 raster.  They locate the p05 system-4 opening visible in the
    # frozen r11 detail; no prediction/truth mask chooses a glyph boundary.
    outputs = {
        "d037-source-native-system4-start-nearest8x.png": (
            (220, 1245, 330, 1350),
            8,
        ),
        "d037-source-native-target-nearest12x.png": (
            (233, 1299, 343, 1369),
            12,
        ),
        "d037-source-native-glyph-only-nearest24x.png": (
            (270, 1302, 284, 1329),
            24,
        ),
    }
    rendered = {}
    for name, (box, zoom) in outputs.items():
        left, top, right, bottom = box
        crop = image[top:bottom, left:right]
        enlarged = cv2.resize(
            crop,
            None,
            fx=zoom,
            fy=zoom,
            interpolation=cv2.INTER_NEAREST,
        )
        target = HERE / name
        if name == "d037-source-native-system4-start-nearest8x.png":
            # Byte-identical encoding to the preview actually given to both
            # fresh blind reviewers.  Its decoded pixels equal cv2's output.
            Image.fromarray(cv2.cvtColor(enlarged, cv2.COLOR_BGR2RGB)).save(target)
        elif not cv2.imwrite(str(target), enlarged):
            raise SystemExit(f"write failed: {target}")
        rendered[name] = {
            "source_box_ltrb_in_embedded_jpeg": list(box),
            "source_crop_shape_hw": list(crop.shape[:2]),
            "nearest_neighbor_integer_zoom": zoom,
            "output_shape_hw": list(enlarged.shape[:2]),
            "bytes": target.stat().st_size,
            "sha256": file_sha256(target),
        }

    # Independently restate where the frozen m76 T0 measurement maps on the
    # native JPEG: system-4 (421,357.5) -> inverse deskew -> 600dpi page ->
    # workbook image rectangle -> embedded JPEG pixels.  This is a location
    # sanity check only; it supplies no glyph label.
    meta = json.loads(PREPROCESS_META.read_text())
    width_600, height_600 = meta["size_600"]
    angle = meta["estimated_skew_deg_cv_positive_ccw"]
    inverse_rotation = cv2.invertAffineTransform(
        cv2.getRotationMatrix2D((width_600 / 2, height_600 / 2), angle, 1.0)
    )
    score_x0, score_y0 = meta["score_bbox_in_rotated_600"][:2]
    system4 = meta["systems"][3]
    if system4["id"] != 4:
        raise AssertionError(system4["id"])
    # p05 m76 crop origin is [60,80]; frozen T0 is (361.0,277.5) in that crop.
    rotated_x = score_x0 + 60 + 361.0
    rotated_y = score_y0 + system4["y0_in_score"] + 80 + 277.5
    page_600_x, page_600_y = inverse_rotation @ np.array([rotated_x, rotated_y, 1.0])
    page = original[SOURCE_PAGE_INDEX]
    rect = page.get_image_rects(source_xref)[0]
    point_x = page_600_x / width_600 * page.rect.width
    point_y = page_600_y / height_600 * page.rect.height
    embedded_x = info["width"] * (point_x - rect.x0) / rect.width
    embedded_y = info["height"] * (point_y - rect.y0) / rect.height

    metadata = {
        "purpose": "D-037 source-resolution audit; evidence only, no truth decision",
        "workbook_pdf": {
            "file_name": SOURCE_PDF.name,
            "sha256": actual,
            "page_index_0based": SOURCE_PAGE_INDEX,
            "page_label_in_ten_page_run": "p05",
            "embedded_jpeg_xref": source_xref,
            "embedded_jpeg_width": info["width"],
            "embedded_jpeg_height": info["height"],
            "embedded_jpeg_bytes": len(jpeg),
            "embedded_jpeg_sha256": sha256(jpeg),
            "page_has_fonts": bool(page.get_fonts(full=True)),
            "page_vector_drawings": len(page.get_drawings()),
            "page_text_chars": len(page.get_text()),
        },
        "working_r206_pdf": working_identity,
        "source_resolution_finding": (
            "workbook and R206 PDF carry the identical 1654x2275 JPEG; "
            "the 600dpi page render upsamples it; no vector glyph is present"
        ),
        "frozen_t0_location_check": {
            "system4_xy": [421.0, 357.5],
            "rotated_600_xy": [rotated_x, rotated_y],
            "page_600_xy": [float(page_600_x), float(page_600_y)],
            "embedded_jpeg_xy": [float(embedded_x), float(embedded_y)],
        },
        "outputs": rendered,
    }
    (HERE / "native-source-meta.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(metadata, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
