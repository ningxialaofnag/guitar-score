#!/usr/bin/env python3
"""Inventory local copies of the D-037 source workbook without changing them.

Scope: PDF files under ~/Downloads whose names contain the workbook title.
This is a local duplicate/resolution check, not an online search and not a
truth, prediction, or glyph-class decision.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import pymupdf


HERE = Path(__file__).resolve().parent
DOWNLOADS = Path.home() / "Downloads"
SOURCE_B = DOWNLOADS / "古典吉他谱全集" / "杨雪霏[Romance.De.Amor]专辑全谱b.pdf"
SOURCE_B_SHA256 = (
    "4f8f5d58a2503bed3b18c50102d0f69c196b64efe4e64e5b2eb598b74d7897e7"
)
OUTPUT = HERE / "d037-source-copy-scan.json"


def file_sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def find_candidates() -> list[Path]:
    found = []
    for path in DOWNLOADS.rglob("*.pdf"):
        name = path.name
        if (
            "杨雪霏" in name
            and "Romance.De.Amor" in name
            and "专辑全谱" in name
        ):
            found.append(path)
    return sorted(found)


def read_pdf(path: Path) -> dict:
    """Return page/image facts for one candidate; malformed files stay explicit."""
    record: dict = {"readable": False, "page_count": None}
    try:
        doc = pymupdf.open(path)
        record["page_count"] = doc.page_count
        if doc.page_count == 0:
            record["error"] = "zero_page_pdf"
            return record
        record["readable"] = True
        digest_set: set[str] = set()
        dimensions: list[list[int]] = []
        for page in doc:
            for image in page.get_images(full=True):
                info = doc.extract_image(image[0])
                digest_set.add(hashlib.sha256(info["image"]).hexdigest())
                dimensions.append([int(info["width"]), int(info["height"])])
        record["embedded_image_count"] = len(dimensions)
        record["unique_embedded_image_count"] = len(digest_set)
        record["max_embedded_width_px"] = max(w for w, _ in dimensions)
        record["max_embedded_height_px"] = max(h for _, h in dimensions)
        record["max_embedded_pixels"] = max(w * h for w, h in dimensions)
        record["_image_digests"] = digest_set
    except Exception as exc:  # malformed duplicate must not abort the inventory
        record["error"] = f"{type(exc).__name__}: {exc}"
    return record


def main() -> None:
    if file_sha256(SOURCE_B) != SOURCE_B_SHA256:
        raise SystemExit("original workbook B hash mismatch")
    source_doc = pymupdf.open(SOURCE_B)
    source_images: list[dict] = []
    source_image_digests: set[str] = set()
    for page_index in range(5, 15):  # workbook pages 6-15 = R206 excerpt p01-p10
        page = source_doc[page_index]
        images = page.get_images(full=True)
        if len(images) != 1:
            raise AssertionError((page_index + 1, len(images)))
        info = source_doc.extract_image(images[0][0])
        digest = hashlib.sha256(info["image"]).hexdigest()
        source_image_digests.add(digest)
        source_images.append(
            {
                "excerpt_page": f"p{page_index - 4:02d}",
                "workbook_page_1based": page_index + 1,
                "embedded_jpeg_sha256": digest,
                "width_px": int(info["width"]),
                "height_px": int(info["height"]),
            }
        )

    candidates = find_candidates()
    rows = []
    for path in candidates:
        rec = read_pdf(path)
        digests = rec.pop("_image_digests", set())
        rec.update(
            {
                "path": "~/" + str(path.relative_to(Path.home())),
                "bytes": path.stat().st_size,
                "sha256": file_sha256(path),
                "byte_identical_to_original_b": file_sha256(path) == SOURCE_B_SHA256,
                "shared_embedded_image_digests_with_source_b": len(
                    digests & source_image_digests
                ),
            }
        )
        rows.append(rec)

    readable = [r for r in rows if r["readable"]]
    others = [
        r for r in readable if not r["byte_identical_to_original_b"]
    ]
    result = {
        "purpose": (
            "Check whether the local Downloads folder contains a clearer or "
            "duplicate copy of the D-037 source workbook; read-only, no truth/"
            "prediction/glyph classification input"
        ),
        "date": "2026-12-22",
        "scope": (
            "PDF files under ~/Downloads whose filename contains 杨雪霏, "
            "Romance.De.Amor, and 专辑全谱; no online search"
        ),
        "source_workbook": {
            "path": "~/" + str(SOURCE_B.relative_to(Path.home())),
            "sha256": SOURCE_B_SHA256,
            "page_count": source_doc.page_count,
            "relevant_ten_pages": source_images,
        },
        "candidates": rows,
        "summary": {
            "candidate_pdf_files": len(rows),
            "readable_pdf_files": len(readable),
            "unreadable_pdf_files": len(rows) - len(readable),
            "unique_file_sha256": len({r["sha256"] for r in rows}),
            "files_byte_identical_to_original_b": sum(
                r["byte_identical_to_original_b"] for r in rows
            ),
            "other_readable_files_sharing_source_page_images": sum(
                r["shared_embedded_image_digests_with_source_b"] > 0 for r in others
            ),
        },
        "interpretation_boundary": (
            "Only local filename-matched copies are inventoried. Other readable "
            "PDFs with zero shared source page images are not byte/image-level "
            "copies of this ten-page excerpt. This does not prove that no clearer "
            "source exists elsewhere, and matching high-resolution text does not "
            "decide D-037. The source-B copies found are byte-identical, so none "
            "adds pixel detail."
        ),
    }
    OUTPUT.write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(result["summary"], ensure_ascii=False))


if __name__ == "__main__":
    main()
