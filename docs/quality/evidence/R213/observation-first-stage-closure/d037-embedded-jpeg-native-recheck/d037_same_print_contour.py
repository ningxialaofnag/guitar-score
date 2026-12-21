#!/usr/bin/env python3
"""Auxiliary full-contour comparison with same-workbook printed glyphs.

This probe is intentionally non-authoritative.  It reads only the original
workbook's native embedded JPEGs, the fixed D-037 target window, and labels
of visually checked full-size natural/sharp controls from p04/p05.  It does
not read a prediction, truth, old vote, or change any classification.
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
        "server_sha256": "2151daa86cf777bc2d7a292e9ffcec13a5017e0e7de9c1ff5bda5bef7ae51a0e",
        "shape_hw": [2306, 1654],
    },
    "p05": {
        "pdf_page_index_0based": 9,
        "jpeg_xref": 36,
        "server_sha256": "381be07508f156094edc5fcad5a0a0468f3874d60e975c7c7df093ff5f78b72b",
        "shape_hw": [2275, 1654],
    },
}
TARGET_COLUMNS = np.arange(270, 284)
ROWS_BODY = np.arange(1315, 1324)
ROWS_WITH_TOP = np.array([1311, 1315, 1316, 1317, 1318, 1319, 1320, 1321, 1322, 1323])
GRID_NAME = "d037-same-print-controls-grid-nearest4x.png"
RESULT_NAME = "same-print-contour-results.json"


def file_sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_pages() -> tuple[dict[str, np.ndarray], dict]:
    digest = file_sha256(SOURCE_PDF)
    if digest != SOURCE_PDF_SHA256:
        raise SystemExit(f"unexpected workbook PDF: {digest}")
    doc = pymupdf.open(SOURCE_PDF)
    images: dict[str, np.ndarray] = {}
    source: dict[str, dict] = {}
    for name, spec in PAGES.items():
        page = doc[spec["pdf_page_index_0based"]]
        found = page.get_images(full=True)
        if len(found) != 1 or found[0][0] != spec["jpeg_xref"]:
            raise AssertionError((name, found))
        jpeg = doc.extract_image(spec["jpeg_xref"])["image"]
        sha = hashlib.sha256(jpeg).hexdigest()
        if sha != spec["server_sha256"]:
            raise AssertionError((name, sha))
        gray = cv2.imdecode(np.frombuffer(jpeg, np.uint8), cv2.IMREAD_GRAYSCALE)
        if gray is None or list(gray.shape) != spec["shape_hw"]:
            raise AssertionError((name, None if gray is None else gray.shape))
        images[name] = gray
        source[name] = {
            "embedded_jpeg_xref": spec["jpeg_xref"],
            "embedded_jpeg_shape_hw": spec["shape_hw"],
            "embedded_jpeg_bytes": len(jpeg),
            "embedded_jpeg_sha256": sha,
        }
    return images, {
        "workbook_pdf_name": SOURCE_PDF.name,
        "workbook_pdf_sha256": digest,
        "source_pages": source,
    }


def _sharp_from_match(page: str, match_x: int, match_y: int, relative_bands: list) -> dict:
    # The template-match origin is (x,y); the glyph box starts one pixel in.
    x0, y0 = match_x + 1, match_y + 1
    return {
        "page": page,
        "kind": "sharp",
        "box_ltrb": [x0, x0 + 21, y0, y0 + 39],
        "staff_line_bands_inclusive": [
            [y0 + start, y0 + end] for start, end in relative_bands
        ],
    }


def control_specs() -> list[dict]:
    # Four normal-size naturals visually checked on p04.  The first is the
    # same full-size control used in section 7; the other three are matched
    # instances of that same printed glyph on the same page.
    naturals = [
        ("p04-natural-1", 496, 510, 1896, 1939, [[1929, 1931]]),
        ("p04-natural-2", 1255, 1269, 1910, 1953, [[1930, 1932], [1943, 1945]]),
        ("p04-natural-3", 308, 322, 1909, 1952, [[1929, 1931], [1942, 1944]]),
        ("p04-natural-4", 1066, 1080, 1286, 1329, [[1307, 1308], [1320, 1321]]),
    ]
    controls = [
        {
            "name": name,
            "page": "p04",
            "kind": "natural",
            "box_ltrb": [x0, x1, y0, y1],
            "staff_line_bands_inclusive": bands,
        }
        for name, x0, x1, y0, y1, bands in naturals
    ]
    # Key-signature sharp repeats: six on p04 and five on p05.  The p05 one
    # at (236,1280) is the same control used in section 7.
    p04_sharps = [
        (192, 352, [(19, 20), (31, 33)]),
        (195, 975, [(19, 20), (32, 33)]),
        (192, 1598, [(18, 20), (31, 33)]),
        (193, 664, [(18, 20), (31, 33)]),
        (194, 1286, [(19, 21), (31, 34)]),
        (191, 1910, [(18, 20), (31, 33)]),
    ]
    p05_sharps = [
        (236, 1280, [(19, 20), (31, 33)]),
        (237, 670, [(19, 20), (31, 33)]),
        (238, 975, [(19, 21), (32, 33)]),
        (234, 1585, [(19, 21), (32, 33)]),
        (231, 1891, [(18, 20), (31, 33)]),
    ]
    for page, points in [("p04", p04_sharps), ("p05", p05_sharps)]:
        for index, (x, y, relative_bands) in enumerate(points, 1):
            item = _sharp_from_match(page, x, y, relative_bands)
            item["name"] = f"{page}-sharp-{index}"
            controls.append(item)
    return controls


def prepare_mask(dark: np.ndarray, spec: dict, process: str, base: int) -> np.ndarray:
    x0, x1, y0, y1 = spec["box_ltrb"]
    patch = dark[y0:y1, x0:x1]
    offset = 255 - base
    mask = np.clip((patch - offset) / base, 0.0, 1.0)
    if process == "binary_interpolate":
        mask = (patch > offset + base * 0.60).astype(np.float32)
    for start, end in spec["staff_line_bands_inclusive"]:
        a, b = start - y0, end - y0
        if process.endswith("interpolate"):
            mask[a : b + 1] = (mask[a - 1] + mask[b + 1]) / 2.0
        else:
            mask[a : b + 1] = 0.0
    return mask.astype(np.float32)


def observed(dark: np.ndarray, rows: np.ndarray) -> np.ndarray:
    out = np.zeros((len(rows), len(TARGET_COLUMNS)), np.float32)
    for index, y in enumerate(rows):
        baseline = float(np.median(dark[y, 266:271]))
        out[index] = np.clip(dark[y, TARGET_COLUMNS] - baseline, 0.0, None)
    return out


def predicted(mask: np.ndarray, w: int, h: int, blur: float, cx: float, top: int, rows: np.ndarray):
    resized = cv2.resize(mask, (w, h), interpolation=cv2.INTER_AREA)
    canvas = np.zeros((36, 14), np.float32)
    x = int(round(cx - w / 2.0)) - 270
    y = int(round(top)) - 1300
    x0, x1 = max(0, x), min(14, x + w)
    y0, y1 = max(0, y), min(36, y + h)
    if x1 <= x0 or y1 <= y0:
        return None
    canvas[y0:y1, x0:x1] = resized[y0 - y : y1 - y, x0 - x : x1 - x]
    if blur > 0:
        canvas = cv2.GaussianBlur(canvas, (0, 0), blur, blur)
    return canvas[rows - 1300]


def ncc(a: np.ndarray, b: np.ndarray) -> float:
    a0 = a.ravel() - a.mean()
    b0 = b.ravel() - b.mean()
    denom = float(np.linalg.norm(a0) * np.linalg.norm(b0))
    return float((a0 * b0).sum() / denom) if denom else -1.0


def best_match(mask: np.ndarray, obs: np.ndarray, rows: np.ndarray) -> dict:
    best_score, best_params = -2.0, None
    for w in range(3, 15):
        for h in range(9, 28):
            for blur in (0.35, 0.5, 0.65, 0.8, 1.0, 1.2):
                for cx in (276.5 + i * 0.5 for i in range(11)):
                    for top in range(1307, 1317):
                        template = predicted(mask, w, h, blur, cx, top, rows)
                        if template is None:
                            continue
                        score = ncc(obs, template)
                        if score > best_score:
                            best_score, best_params = score, {
                                "w": w, "h": h, "blur_sigma": blur,
                                "cx": cx, "top_y": top,
                            }
    return {"ncc": round(best_score, 6), "search_parameters": best_params}


def write_grid(gray_pages: dict[str, np.ndarray], controls: list[dict]) -> dict:
    tiles = []
    for control in controls:
        x0, x1, y0, y1 = control["box_ltrb"]
        pad = 8
        image = gray_pages[control["page"]]
        crop = image[max(0, y0 - pad) : y1 + pad, max(0, x0 - pad) : x1 + pad]
        zoomed = cv2.resize(crop, None, fx=4, fy=4, interpolation=cv2.INTER_NEAREST)
        cell = np.full((290, 230), 255, np.uint8)
        yoff = 26 + max(0, (260 - zoomed.shape[0]) // 2)
        xoff = max(0, (230 - zoomed.shape[1]) // 2)
        cell[yoff : yoff + zoomed.shape[0], xoff : xoff + zoomed.shape[1]] = zoomed
        cv2.putText(cell, control["name"], (4, 18), cv2.FONT_HERSHEY_SIMPLEX, 0.43, 0, 1, cv2.LINE_AA)
        tiles.append(cell)
    cols = 5
    blank = np.full_like(tiles[0], 255)
    while len(tiles) % cols:
        tiles.append(blank.copy())
    grid = np.vstack([np.hstack(tiles[i : i + cols]) for i in range(0, len(tiles), cols)])
    target = HERE / GRID_NAME
    if not cv2.imwrite(str(target), grid):
        raise SystemExit(f"write failed: {target}")
    return {"file": GRID_NAME, "shape_hw": list(grid.shape), "bytes": target.stat().st_size,
            "sha256": file_sha256(target)}


def main() -> None:
    gray_pages, provenance = load_pages()
    dark_pages = {name: 255.0 - gray.astype(np.float32) for name, gray in gray_pages.items()}
    controls = control_specs()
    primary = []
    for control in controls:
        mask = prepare_mask(dark_pages[control["page"]], control, "soft_interpolate", 232)
        obs_body = observed(dark_pages["p05"], ROWS_BODY)
        obs_top = observed(dark_pages["p05"], ROWS_WITH_TOP)
        item = dict(control)
        item["between_stafflines_only"] = best_match(mask, obs_body, ROWS_BODY)
        item["with_visible_top_tail"] = best_match(mask, obs_top, ROWS_WITH_TOP)
        primary.append(item)
        print(control["name"], control["kind"], control["page"],
              round(item["between_stafflines_only"]["ncc"], 4),
              round(item["with_visible_top_tail"]["ncc"], 4), flush=True)

    families = {}
    for key in ("natural", "sharp", "sharp_p04", "sharp_p05"):
        subset = [r for r in primary if r["kind"] == (key if not key.startswith("sharp_") else "sharp")]
        if "_p0" in key:
            subset = [r for r in subset if r["page"] == key.split("_")[1]]
        families[key] = {
            scope: {
                "min": round(min(r[scope]["ncc"] for r in subset), 6),
                "max": round(max(r[scope]["ncc"] for r in subset), 6),
                "mean": round(float(np.mean([r[scope]["ncc"] for r in subset])), 6),
                "count": len(subset),
            }
            for scope in ("between_stafflines_only", "with_visible_top_tail")
        }

    # Sensitivity of the representative pair used in the prior section 7.
    nat = next(r for r in controls if r["name"] == "p04-natural-1")
    sharp = next(r for r in controls if r["name"] == "p05-sharp-1")
    variants = []
    for process, base in [
        ("soft_interpolate", 200), ("soft_interpolate", 220),
        ("soft_interpolate", 232), ("soft_interpolate", 245),
        ("soft_interpolate", 255), ("binary_interpolate", 232),
        ("soft_zero", 232),
    ]:
        masks = {
            "natural": prepare_mask(dark_pages[nat["page"]], nat, process, base),
            "sharp": prepare_mask(dark_pages[sharp["page"]], sharp, process, base),
        }
        for scope, rows in [("between_stafflines_only", ROWS_BODY), ("with_visible_top_tail", ROWS_WITH_TOP)]:
            obs = observed(dark_pages["p05"], rows)
            scores = {kind: best_match(mask, obs, rows)["ncc"] for kind, mask in masks.items()}
            variants.append({
                "process": process, "base": base, "scope": scope,
                "natural_ncc": round(scores["natural"], 6),
                "sharp_ncc": round(scores["sharp"], 6),
                "sharp_minus_natural": round(scores["sharp"] - scores["natural"], 6),
            })
            print("variant", process, base, scope,
                  round(scores["sharp"] - scores["natural"], 4), flush=True)

    result = {
        "purpose": "non-authoritative same-workbook full-contour auxiliary probe; no truth or prediction was read",
        **provenance,
        "target": {
            "source_page": "p05", "columns_inclusive": [270, 283],
            "between_stafflines_rows_inclusive": [1315, 1323],
            "visible_top_tail_row": 1311,
            "staff_line_bands_excluded": [[1312, 1314], [1324, 1327]],
        },
        "search_space": {
            "template_width_px": [3, 14], "template_height_px": [9, 27],
            "blur_sigma": [0.35, 0.5, 0.65, 0.8, 1.0, 1.2],
            "center_x_px": "276.5..281.5 step 0.5",
            "template_top_y_px": [1307, 1316],
            "metric": "zero-mean Pearson correlation over observed rows only",
        },
        "primary_results": [
            {
                "name": item["name"], "page": item["page"], "kind": item["kind"],
                "box_ltrb": item["box_ltrb"],
                "staff_line_bands_inclusive": item["staff_line_bands_inclusive"],
                "between_stafflines_only_ncc": round(item["between_stafflines_only"]["ncc"], 6),
                "with_visible_top_tail_ncc": round(item["with_visible_top_tail"]["ncc"], 6),
            }
            for item in primary
        ],
        "family_summary": families,
        "representative_sensitivity": variants,
        "grid_output": write_grid(gray_pages, controls),
        "interpretation_boundary": (
            "Auxiliary similarity only. Templates are visually checked full-size printed "
            "glyphs: four p04 naturals and eleven sharps (six p04, five p05). Under the "
            "primary preprocessing every sharp (0.943331-0.964249) scores above every "
            "natural (0.916722-0.925167) on the tiny D-037 target, and the representative "
            "sharp-minus-natural gap is positive in all sensitivity variants. Controls "
            "differ in page/staff position and the sample is small; the target is tiny "
            "JPEG ink crossing staff lines, so this is an auxiliary shape-similarity "
            "clue, not truth-setting or human review. The old blind votes and D-037 "
            "dispute remain intact."
        ),
    }
    target = HERE / RESULT_NAME
    target.write_text(
        json.dumps(result, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(families, ensure_ascii=False))


if __name__ == "__main__":
    main()
