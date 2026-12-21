#!/usr/bin/env python3
"""Read-only image audit for R213 p01.

This script reproduces the image-delivery, measure-bbox/crop, content-capture,
and boundary measurements recorded in image_metrics.json.  It only reads the
existing p01 run artifacts and the generated output path is the sole write.

Run from anywhere with the bundled Python (it needs Pillow and NumPy):

    python3 image_audit.py
    python3 image_audit.py --runs-dir /path/to/runs/p01 --output /tmp/out.json

Measurement conventions
-----------------------
* All x/crop coordinates are pixels in the 4100-px-wide full system image.
  Crop intervals [x_start, x_end_exclusive) are half-open.
* Measure-cell edges and barline x spans were manually verified on the full
  PNG by following vertical rules that cross the complete staff.  A repeated
  or final barline is represented by the average of its component centres;
  this is why a few cell edges are half-pixel values.
* The model bbox is parsed from the initial-stage response.  Its pixel span is
  x0*W .. x1*W, kept as floats.  `bbox_cell_coverage` is the true bbox
  intersection with the target cell divided by that cell's width.
* The actual crop follows max(0, floor(x0*W)-12) .. min(W,
  floor(x1*W)+12+1), mirroring the crop rule inferred for this run.
* Non-staff ink for content capture is grayscale < 128 after excluding the
  five staff-line bands (expanded by 2 rows on each side) and the audited
  barline columns (expanded by 1 column on each side).
* JPEG fidelity metrics compare each decoded variant against its exact PNG
  source slice: full [0,4100), left [0,2378), right [1722,4100).
* The "self-report language" section counts phrases in model thinking only.
  Those counts are subjective model statements, not evidence of server-side
  resizing, resolution, or token allocation.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import re
import statistics
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image, JpegImagePlugin


# ---------------------------------------------------------------------------
# Audited boundary annotations (full PNG x coordinates unless noted).
# ---------------------------------------------------------------------------

# Cell boundaries: outer-left barline, internal barlines, outer-right barline.
MEASURE_CELL_EDGES_X: dict[int, list[float]] = {
    1: [52, 1019, 1777, 2546, 3350, 4039],
    2: [55, 1015, 1507.5, 2025.5, 2727, 3375, 4041],
    3: [56, 1067, 1801, 2537, 3149, 3915],
    4: [60, 1349, 2264, 3285, 3922.5],
    5: [55, 1054, 1682.5, 4050],
    6: [51, 2162, 4052],
}

# Inclusive x spans of dark columns belonging to the vertical barline strokes.
BARLINE_X_SPANS_INCLUSIVE: dict[int, list[tuple[int, int]]] = {
    1: [(46, 59), (1014, 1024), (1772, 1782), (2541, 2551), (3347, 3354), (4036, 4043)],
    2: [
        (47, 63), (1012, 1019), (1487, 1495), (1512, 1534), (2012, 2019),
        (2033, 2040), (2724, 2730), (3372, 3379), (4037, 4045),
    ],
    3: [
        (48, 64), (1064, 1071), (1798, 1805), (2534, 2541), (3146, 3153),
        (3903, 3910), (3921, 3928),
    ],
    4: [(52, 68), (1346, 1353), (2260, 2268), (3281, 3289), (3907, 3918), (3928, 3938)],
    5: [(47, 64), (1049, 1059), (1656, 1676), (1695, 1703), (4047, 4054)],
    6: [(43, 59), (2160, 2165), (4048, 4056)],
}

# Inclusive y bands of the five staff rules used to exclude staff-line ink.
STAFF_LINE_BANDS_INCLUSIVE_Y: dict[int, list[tuple[int, int]]] = {
    1: [(327, 334), (364, 372), (401, 409), (439, 447), (477, 485)],
    2: [(236, 243), (273, 281), (311, 319), (348, 356), (385, 393)],
    3: [(288, 296), (326, 333), (363, 371), (401, 409), (439, 447)],
    4: [(291, 299), (329, 337), (367, 375), (405, 413), (442, 450)],
    5: [(331, 338), (369, 376), (407, 414), (445, 452), (483, 491)],
    6: [(308, 315), (346, 353), (383, 391), (421, 429), (460, 468)],
}

# Rough centres used only to seed +/- 8-row weighted centroids for staff-line
# spacing.  Measured centres are derived from the pixels in each image.
STAFF_LINE_CENTRE_SEEDS_Y: dict[int, list[float]] = {
    1: [330.5, 368, 405, 443, 481],
    2: [239.5, 277, 315, 352, 389],
    3: [292, 329.5, 367, 405, 443],
    4: [295, 333, 371, 409, 446],
    5: [334.5, 372.5, 410.5, 448.5, 487],
    6: [311.5, 350, 387, 425, 464],
}

FULL_WIDTH = 4100
LEFT_WIDTH = 2378
RIGHT_START = 1722
OVERLAP_WIDTH = LEFT_WIDTH - RIGHT_START  # 656
CROP_PAD = 12
MARGIN_THRESHOLDS = (128, 180, 200)
SEAM_COLUMNS = (LEFT_WIDTH, RIGHT_START)
SAMPLING_NAMES = {0: "4:4:4", 1: "4:2:2", 2: "4:2:0"}

# Exact thinking terms retained from the prior read-only language scan.
THINKING_TERMS = [
    "缩略", "缩略图", "压缩", "分辨率", "低清", "清晰度", "看不清",
    "看不清的", "模糊", "模糊的", "糊", "糊了", "不行", "太小", "像素", "高清",
]

# This expression groups explicit low/limited/restricted resolution wording.
RESOLUTION_LIMITATION_PATTERN = r"低分辨率|分辨率(?:低|有限|不足)"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def laplacian_variance(gray: np.ndarray) -> float:
    """Variance of the 4-neighbour discrete Laplacian on interior pixels."""
    a = gray.astype(np.float64)
    lap = (
        4 * a[1:-1, 1:-1]
        - a[:-2, 1:-1]
        - a[2:, 1:-1]
        - a[1:-1, :-2]
        - a[1:-1, 2:]
    )
    return float(lap.var())


def grayscale_metrics(gray: np.ndarray) -> dict[str, Any]:
    a = gray.astype(np.float64)
    p1, p5, p50, p95, p99 = np.percentile(a, [1, 5, 50, 95, 99])
    return {
        "mean": float(a.mean()),
        "std": float(a.std()),
        "p1": float(p1),
        "p5": float(p5),
        "p50": float(p50),
        "p95": float(p95),
        "p99": float(p99),
        "p1_p99_span": float(p99 - p1),
        "dark_fraction_lt_128": float((gray < 128).mean()),
        "ink_fraction_lt_200": float((gray < 200).mean()),
        "laplacian_variance": laplacian_variance(gray),
    }


def fidelity_metrics(gray: np.ndarray, reference: np.ndarray) -> dict[str, Any]:
    difference = gray.astype(np.float64) - reference.astype(np.float64)
    mse = float(np.mean(difference**2))
    psnr_db = float(10 * math.log10(255 * 255 / mse)) if mse else 99.0
    lap = laplacian_variance(gray)
    ref_lap = laplacian_variance(reference)
    return {
        "psnr_db": psnr_db,
        "rmse": float(math.sqrt(mse)),
        "mae": float(np.mean(np.abs(difference))),
        "max_abs_diff": int(np.max(np.abs(gray.astype(np.int16) - reference.astype(np.int16)))),
        "reference_laplacian_variance": ref_lap,
        "laplacian_variance_ratio": float(lap / ref_lap),
    }


def measure_staff_line_centres(gray: np.ndarray, seeds: list[float]) -> dict[str, Any]:
    """Weighted dark-row centroid within +/-8 rows of each seeded staff rule."""
    dark_row_fraction = (gray < 128).mean(axis=1)
    centres: list[float] = []
    for seed in seeds:
        lo = int(round(seed - 8))
        hi = int(round(seed + 8))
        rows = np.arange(lo, hi + 1)
        weights = np.maximum(0, dark_row_fraction[lo:hi + 1] - 0.25) ** 2
        if float(weights.sum()) == 0:
            raise ValueError(f"no staff line signal near y={seed}")
        centres.append(float((rows * weights).sum() / weights.sum()))
    spacings = np.diff(centres)
    return {
        "centre_method": "dark(<128)-row-fraction weighted centroid, seed +/-8 rows, weight=max(0,fraction-0.25)^2",
        "centres_y": centres,
        "adjacent_spacings_px": [float(x) for x in spacings],
        "span_first_to_last_px": float(centres[-1] - centres[0]),
        "mean_spacing_px": float(spacings.mean()),
    }


def full_margins(gray: np.ndarray) -> dict[str, Any]:
    height, width = gray.shape
    out: dict[str, Any] = {}
    for threshold in MARGIN_THRESHOLDS:
        ys, xs = np.where(gray < threshold)
        out[f"threshold_lt_{threshold}"] = {
            "ink_bbox_inclusive_xyxy": [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())],
            "margins_px": {
                "left": int(xs.min()),
                "right": int(width - 1 - xs.max()),
                "top": int(ys.min()),
                "bottom": int(height - 1 - ys.max()),
            },
        }
    return out


def seam_ink_stats(gray: np.ndarray, staff_band: list[tuple[int, int]], seam_x: int) -> dict[str, Any]:
    # Keep the same eight-column window and coarse staff envelope used in the
    # original diagnostic: x in [seam-4, seam+4), y in [first band start,
    # last band end].  Rows just outside the coarse envelope can be staff
    # anti-aliasing, so both raw counts and extrema are retained.
    y0 = min(a for a, _ in staff_band)
    y1 = max(b for _, b in staff_band)
    band = gray[:, max(0, seam_x - 4):min(gray.shape[1], seam_x + 4)] < 128
    dark_rows = np.where(band.any(axis=1))[0]
    outside = dark_rows[(dark_rows < y0) | (dark_rows > y1)]
    return {
        "seam_x": seam_x,
        "window_x_half_open": [max(0, seam_x - 4), min(gray.shape[1], seam_x + 4)],
        "coarse_staff_envelope_y_inclusive": [y0, y1],
        "dark_rows_total": int(len(dark_rows)),
        "dark_rows_outside_coarse_staff_envelope": int(len(outside)),
        "outside_dark_row_min_y": int(outside.min()) if len(outside) else None,
        "outside_dark_row_max_y": int(outside.max()) if len(outside) else None,
    }


def count_regex(pattern: str, text: str) -> int:
    return len(re.findall(pattern, text))


def self_report_language(calls: list[dict[str, Any]]) -> dict[str, Any]:
    thinking = [c.get("thinking") or "" for c in calls]
    term_rows: list[dict[str, Any]] = []
    for term in THINKING_TERMS:
        counts = [text.count(term) for text in thinking]
        matching = [int(c["call_index"]) for c, n in zip(calls, counts) if n]
        term_rows.append({
            "term": term,
            "occurrences": int(sum(counts)),
            "calls_with_term": int(len(matching)),
            "call_indices": matching,
        })

    group_patterns = {
        "缩略": r"缩略",
        "压缩": r"压缩",
        "分辨率限制表达": RESOLUTION_LIMITATION_PATTERN,
        "看不清": r"看不清",
        "模糊": r"模糊",
    }
    groups: list[dict[str, Any]] = []
    any_calls: set[int] = set()
    for label, pattern in group_patterns.items():
        counts = [count_regex(pattern, text) for text in thinking]
        matching = [int(c["call_index"]) for c, n in zip(calls, counts) if n]
        any_calls.update(matching)
        groups.append({
            "label": label,
            "regex": pattern,
            "occurrences": int(sum(counts)),
            "calls_matching": int(len(matching)),
            "call_indices": matching,
        })

    return {
        "scope": "all calls in calls.json; model thinking text only",
        "total_thinking_characters": int(sum(len(text) for text in thinking)),
        "calls_with_thinking": int(sum(bool(text) for text in thinking)),
        "raw_terms": term_rows,
        "complaint_groups": groups,
        "union_of_complaint_groups": {
            "calls_matching": int(len(any_calls)),
            "call_indices": sorted(any_calls),
        },
        "interpretation_limit": "subjective model self-report; not independent evidence of server-side scaling or visual-token allocation",
    }


def audit(runs_dir: Path) -> dict[str, Any]:
    preprocess_path = runs_dir / "preprocess.json"
    calls_path = runs_dir / "calls.json"
    preprocess = json.loads(preprocess_path.read_text(encoding="utf-8"))
    calls = json.loads(calls_path.read_text(encoding="utf-8"))
    systems_meta = preprocess["systems"]

    if len(systems_meta) != 6:
        raise ValueError(f"expected 6 systems, got {len(systems_meta)}")
    initial_by_system = {
        int(c["system_index"]): c for c in calls if c["stage"] == "initial"
    }
    if set(initial_by_system) != set(range(1, 7)):
        raise ValueError(f"initial call coverage mismatch: {sorted(initial_by_system)}")

    png_arrays: dict[int, np.ndarray] = {}
    png_paths: dict[int, Path] = {}
    images: list[dict[str, Any]] = []
    overlaps: list[dict[str, Any]] = []
    measures: list[dict[str, Any]] = []
    system_entries: list[dict[str, Any]] = []
    all_line_spacing_means: list[float] = []
    all_line_adjacent_spacings: list[float] = []

    for meta in systems_meta:
        s = int(meta["index"])
        height = int(meta["height"])
        png_path = runs_dir / "preprocess" / f"system-{s:02d}.png"
        png_paths[s] = png_path
        with Image.open(png_path) as png_image:
            png_image.load()
            png = np.array(png_image.convert("L"))
        if png.shape != (height, FULL_WIDTH):
            raise ValueError(f"s{s} PNG shape {png.shape} != {(height, FULL_WIDTH)}")
        png_arrays[s] = png
        png_gray_metrics = grayscale_metrics(png)
        png_bytes = png_path.stat().st_size
        png_sha = sha256_file(png_path)

        # Measure calls and content table for this system.
        call = initial_by_system[s]
        response = json.loads(call["response_text"])
        call_measures = response["measures"]
        edges = MEASURE_CELL_EDGES_X[s]
        if len(call_measures) != len(edges) - 1:
            raise ValueError(f"s{s}: bbox count {len(call_measures)} != {len(edges)-1}")

        staff_mask = np.zeros((height, FULL_WIDTH), dtype=bool)
        for ya, yb in STAFF_LINE_BANDS_INCLUSIVE_Y[s]:
            staff_mask[max(0, ya - 2):min(height, yb + 3), :] = True
        bar_mask = np.zeros(FULL_WIDTH, dtype=bool)
        for xa, xb in BARLINE_X_SPANS_INCLUSIVE[s]:
            bar_mask[max(0, xa - 1):min(FULL_WIDTH, xb + 2)] = True
        nonstaff_ink = (png < 128) & ~staff_mask & ~bar_mask[np.newaxis, :]

        sys_measures: list[dict[str, Any]] = []
        for j, measure in enumerate(call_measures):
            number = int(measure["number"])
            x0, y0, x1, y1 = (float(v) for v in measure["bbox"])
            bl = x0 * FULL_WIDTH
            br = x1 * FULL_WIDTH
            cs = float(edges[j])
            ce = float(edges[j + 1])
            cell_width = ce - cs
            bbox_overlap = max(0.0, min(br, ce) - max(bl, cs))
            bbox_cover = bbox_overlap / cell_width
            bbox_missing_left = max(0.0, bl - cs)
            bbox_missing_right = max(0.0, ce - br)
            bbox_spill_left = max(0.0, cs - bl)
            bbox_spill_right = max(0.0, br - ce)

            cl = max(0, math.floor(x0 * FULL_WIDTH) - CROP_PAD)
            cr = min(FULL_WIDTH, math.floor(x1 * FULL_WIDTH) + CROP_PAD + 1)
            crop_width = cr - cl
            crop_band_overlap = max(0.0, min(cr, ce) - max(cl, cs))
            crop_missing_left = max(0.0, cl - cs)
            crop_missing_right = max(0.0, ce - cr)
            neighbor_band_overlaps: list[dict[str, Any]] = []
            for k in range(len(edges) - 1):
                if k == j:
                    continue
                overlap_px = max(0.0, min(cr, edges[k + 1]) - max(cl, edges[k]))
                if overlap_px > 0:
                    neighbor_band_overlaps.append({
                        "measure_number": int(call_measures[k]["number"]),
                        "overlap_px": float(overlap_px),
                    })

            # Pixel content inside the audited target cell and its crop.
            cs_i = max(0, int(round(cs)))
            ce_i = min(FULL_WIDTH, int(round(ce)))
            target_cols = np.arange(cs_i, ce_i)
            col_counts = nonstaff_ink[:, target_cols].sum(axis=0)
            ys, xs = np.where(nonstaff_ink[:, target_cols])
            true_x_min = cs_i + int(xs.min()) if len(xs) else None
            true_x_max = cs_i + int(xs.max()) if len(xs) else None
            target_pixels = int(col_counts.sum())
            captured_pixels = int(col_counts[(target_cols >= cl) & (target_cols < cr)].sum())
            missed_left = int(col_counts[target_cols < cl].sum())
            missed_right = int(col_counts[target_cols >= cr].sum())
            neighbor_pixels = 0
            for k in range(len(edges) - 1):
                if k == j:
                    continue
                a = max(cl, int(math.floor(edges[k])))
                b = min(cr, int(math.ceil(edges[k + 1])))
                if b > a:
                    neighbor_pixels += int(nonstaff_ink[:, a:b].sum())

            row = {
                "system_index": s,
                "measure_number": number,
                "call_index": int(call["call_index"]),
                "cell_x_start": cs,
                "cell_x_end": ce,
                "cell_width_px": cell_width,
                "bbox_normalized_xyxy": [x0, y0, x1, y1],
                "bbox_px_x_start": float(bl),
                "bbox_px_x_end": float(br),
                "bbox_px_width": float(br - bl),
                "bbox_cell_overlap_px": float(bbox_overlap),
                "bbox_cell_coverage": float(bbox_cover),
                "bbox_missing_left_px": float(bbox_missing_left),
                "bbox_missing_right_px": float(bbox_missing_right),
                "bbox_spill_left_px": float(bbox_spill_left),
                "bbox_spill_right_px": float(bbox_spill_right),
                "bbox_spill_total_px": float(bbox_spill_left + bbox_spill_right),
                "bbox_fully_covers_cell": bool(bl <= cs and br >= ce),
                "bbox_within_cell": bool(bl >= cs and br <= ce),
                "crop_x_start": int(cl),
                "crop_x_end_exclusive": int(cr),
                "crop_width_px": int(crop_width),
                "crop_target_band_overlap_px": float(crop_band_overlap),
                "crop_target_band_fraction_of_cell_width": float(crop_band_overlap / cell_width),
                "crop_target_band_fraction_of_crop_width": float(crop_band_overlap / crop_width),
                "crop_outside_target_band_px": float(crop_width - crop_band_overlap),
                "crop_missing_left_px": float(crop_missing_left),
                "crop_missing_right_px": float(crop_missing_right),
                "crop_neighbor_band_overlaps": neighbor_band_overlaps,
                "content_ink_x_min": true_x_min,
                "content_ink_x_max": true_x_max,
                "target_nonstaff_ink_pixels": target_pixels,
                "captured_target_nonstaff_ink_pixels": captured_pixels,
                "target_nonstaff_ink_capture_fraction": float(captured_pixels / target_pixels) if target_pixels else None,
                "missed_target_nonstaff_ink_pixels_left": missed_left,
                "missed_target_nonstaff_ink_pixels_right": missed_right,
                "captured_neighbor_nonstaff_ink_pixels": int(neighbor_pixels),
                "neighbor_share_of_cropped_nonstaff_ink": float(neighbor_pixels / (captured_pixels + neighbor_pixels)) if (captured_pixels + neighbor_pixels) else 0.0,
            }
            sys_measures.append(row)
            measures.append(row)

        # Image variants for this system.
        gray_by_variant: dict[str, np.ndarray] = {"png": png}
        line_data: dict[str, Any] = {"png": measure_staff_line_centres(png, STAFF_LINE_CENTRE_SEEDS_Y[s])}
        all_line_spacing_means.append(line_data["png"]["mean_spacing_px"])
        all_line_adjacent_spacings.extend(line_data["png"]["adjacent_spacings_px"])
        variant_specs = [
            ("full", 0, FULL_WIDTH),
            ("left", 0, LEFT_WIDTH),
            ("right", RIGHT_START, FULL_WIDTH),
        ]
        for variant, ref_x0, ref_x1 in variant_specs:
            img_path = runs_dir / "model-inputs" / f"s{s:02d}-{variant}.jpg"
            with Image.open(img_path) as im:
                im.load()
                rgb = np.array(im.convert("RGB"))
                gray = rgb[:, :, 0]
                mode = im.mode
                fmt = im.format
                width = im.width
                img_height = im.height
                sampling = int(JpegImagePlugin.get_sampling(im))
                quant = im.quantization or {}
                quant_tables = [
                    {"table_id": int(k), "values": [int(v) for v in quant[k]]}
                    for k in sorted(quant)
                ]
                quant_sums = [sum(int(v) for v in quant[k]) for k in sorted(quant)]

            channel_diff = int(np.abs(rgb[:, :, 0].astype(np.int16) - rgb[:, :, 1].astype(np.int16)).max())
            channel_diff = max(
                channel_diff,
                int(np.abs(rgb[:, :, 0].astype(np.int16) - rgb[:, :, 2].astype(np.int16)).max()),
                int(np.abs(rgb[:, :, 1].astype(np.int16) - rgb[:, :, 2].astype(np.int16)).max()),
            )
            reference = png[:, ref_x0:ref_x1]
            if gray.shape != reference.shape:
                raise ValueError(f"s{s}-{variant}: decoded {gray.shape} != reference {reference.shape}")
            stats = grayscale_metrics(gray)
            fidelity = fidelity_metrics(gray, reference)
            row = {
                "system_index": s,
                "variant": variant,
                "path": f"runs/p01/model-inputs/s{s:02d}-{variant}.jpg",
                "sha256": sha256_file(img_path),
                "bytes": int(img_path.stat().st_size),
                "width": int(width),
                "height": int(img_height),
                "mode": mode,
                "format": fmt,
                "jpeg_sampling": sampling,
                "jpeg_sampling_name": SAMPLING_NAMES.get(sampling, str(sampling)),
                "quantization_table_sums": quant_sums,
                "quantization_tables": quant_tables,
                "rgb_channel_max_difference": channel_diff,
                "reference_png": f"runs/p01/preprocess/system-{s:02d}.png",
                "reference_x_start": int(ref_x0),
                "reference_x_end_exclusive": int(ref_x1),
                "grayscale": stats,
                "fidelity_vs_png": fidelity,
            }
            images.append(row)
            gray_by_variant[variant] = gray
            ld = measure_staff_line_centres(gray, STAFF_LINE_CENTRE_SEEDS_Y[s])
            line_data[variant] = ld
            all_line_spacing_means.append(ld["mean_spacing_px"])
            all_line_adjacent_spacings.extend(ld["adjacent_spacings_px"])

        # Adjacent JPEG tiles overlap over x=[1722,2378): left local
        # [1722,2378), right local [0,656).
        left_gray = gray_by_variant["left"]
        right_gray = gray_by_variant["right"]
        left_overlap = left_gray[:, RIGHT_START:LEFT_WIDTH].astype(np.float64)
        right_overlap = right_gray[:, :OVERLAP_WIDTH].astype(np.float64)
        diff = left_overlap - right_overlap
        mse = float(np.mean(diff**2))
        overlap_row = {
            "system_index": s,
            "overlap_x_full_global": [RIGHT_START, LEFT_WIDTH],
            "overlap_width_px": OVERLAP_WIDTH,
            "overlap_fraction_of_full_width": float(OVERLAP_WIDTH / FULL_WIDTH),
            "overlap_fraction_of_each_tile_width": float(OVERLAP_WIDTH / LEFT_WIDTH),
            "left_local_x_range": [RIGHT_START, LEFT_WIDTH],
            "right_local_x_range": [0, OVERLAP_WIDTH],
            "left_vs_right_grayscale": {
                "mae": float(np.mean(np.abs(diff))),
                "rmse": float(math.sqrt(mse)),
                "psnr_db": float(10 * math.log10(255 * 255 / mse)) if mse else 99.0,
                "max_abs_diff": int(np.max(np.abs(left_overlap - right_overlap))),
            },
        }
        overlaps.append(overlap_row)

        # Pixel/byte redundancy bookkeeping.
        full_bytes = next(r["bytes"] for r in images[-3:] if r["variant"] == "full")
        left_bytes = next(r["bytes"] for r in images[-3:] if r["variant"] == "left")
        right_bytes = next(r["bytes"] for r in images[-3:] if r["variant"] == "right")
        tile_bytes = left_bytes + right_bytes
        total_bytes = full_bytes + tile_bytes
        full_pixels = FULL_WIDTH * height
        delivered_copies = (FULL_WIDTH + 2 * LEFT_WIDTH) * height
        unique_pixels = FULL_WIDTH * height
        redundant_copies = delivered_copies - unique_pixels
        overlap_row["delivery_redundancy"] = {
            "bytes_full": int(full_bytes),
            "bytes_left": int(left_bytes),
            "bytes_right": int(right_bytes),
            "bytes_three_images_total": int(total_bytes),
            "bytes_left_plus_right": int(tile_bytes),
            "bytes_left_plus_right_over_full": float(tile_bytes / full_bytes),
            "bytes_three_images_over_full": float(total_bytes / full_bytes),
            "bytes_extra_over_full": int(total_bytes - full_bytes),
            "pixels_full": int(full_pixels),
            "pixels_left_plus_right": int(2 * LEFT_WIDTH * height),
            "pixels_three_images_total": int(delivered_copies),
            "pixels_unique_as_full": int(unique_pixels),
            "pixel_copies_redundant": int(redundant_copies),
            "pixel_copy_multiplier_vs_full": float(delivered_copies / full_pixels),
            "redundant_copies_fraction_of_delivered": float(redundant_copies / delivered_copies),
            "new_independent_pixels_beyond_full": int(max(0, unique_pixels - full_pixels)),
        }

        margins = full_margins(png)
        seams = [seam_ink_stats(png, STAFF_LINE_BANDS_INCLUSIVE_Y[s], seam_x) for seam_x in SEAM_COLUMNS]
        measure_widths = [float(edges[j + 1] - edges[j]) for j in range(len(edges) - 1)]
        system_entries.append({
            "system_index": s,
            "initial_call_index": int(call["call_index"]),
            "preprocess_y_bounds_inclusive": {"y0": int(meta["y0"]), "y1": int(meta["y1"])},
            "preprocess_jpeg_sha256_of_full": meta.get("jpeg_sha256"),
            "png": {
                "path": f"runs/p01/preprocess/system-{s:02d}.png",
                "sha256": png_sha,
                "bytes": int(png_bytes),
                "width": FULL_WIDTH,
                "height": height,
                "grayscale": png_gray_metrics,
            },
            "measure_count": int(len(call_measures)),
            "measure_widths_px": measure_widths,
            "mean_measure_width_px": float(statistics.mean(measure_widths)),
            "boundaries": {
                "measure_cell_edges_x": edges,
                "barline_x_spans_inclusive": [
                    {"x_start": int(a), "x_end": int(b)} for a, b in BARLINE_X_SPANS_INCLUSIVE[s]
                ],
                "staff_line_bands_inclusive_y": [
                    {"y_start": int(a), "y_end": int(b)} for a, b in STAFF_LINE_BANDS_INCLUSIVE_Y[s]
                ],
                "staff_line_spacing": line_data,
                "full_png_margins": margins,
                "tile_seams": {
                    "left_right_global_overlap_x_half_open": [RIGHT_START, LEFT_WIDTH],
                    "seam_column_windows": seams,
                },
            },
        })

    # ---------------------- Aggregate summaries ----------------------
    covers = [r["bbox_cell_coverage"] for r in measures]
    capture_fractions = [r["target_nonstaff_ink_capture_fraction"] for r in measures]
    target_pixels = sum(r["target_nonstaff_ink_pixels"] for r in measures)
    captured_target = sum(r["captured_target_nonstaff_ink_pixels"] for r in measures)
    neighbor_pixels = sum(r["captured_neighbor_nonstaff_ink_pixels"] for r in measures)
    total_crop_ink = captured_target + neighbor_pixels

    sys_boundary_summary: list[dict[str, Any]] = []
    for entry in system_entries:
        s = entry["system_index"]
        rows = [r for r in measures if r["system_index"] == s]
        c_target = sum(r["target_nonstaff_ink_pixels"] for r in rows)
        c_captured = sum(r["captured_target_nonstaff_ink_pixels"] for r in rows)
        c_neighbor = sum(r["captured_neighbor_nonstaff_ink_pixels"] for r in rows)
        sys_boundary_summary.append({
            "system_index": s,
            "target_nonstaff_ink_pixels": int(c_target),
            "captured_target_nonstaff_ink_pixels": int(c_captured),
            "target_nonstaff_ink_capture_fraction": float(c_captured / c_target),
            "captured_neighbor_nonstaff_ink_pixels": int(c_neighbor),
            "neighbor_share_of_cropped_nonstaff_ink": float(c_neighbor / (c_captured + c_neighbor)) if (c_captured + c_neighbor) else 0.0,
        })

    all_psnr = [r["fidelity_vs_png"]["psnr_db"] for r in images]
    all_mae = [r["fidelity_vs_png"]["mae"] for r in images]
    all_lap_ratio = [r["fidelity_vs_png"]["laplacian_variance_ratio"] for r in images]
    all_spans = [r["grayscale"]["p1_p99_span"] for r in images]
    all_bytes_ratio = [r["delivery_redundancy"]["bytes_three_images_over_full"] for r in overlaps]
    all_pixel_multiplier = [r["delivery_redundancy"]["pixel_copy_multiplier_vs_full"] for r in overlaps]
    all_redundant_fraction = [r["delivery_redundancy"]["redundant_copies_fraction_of_delivered"] for r in overlaps]
    all_overlap_mae = [r["left_vs_right_grayscale"]["mae"] for r in overlaps]
    all_overlap_psnr = [r["left_vs_right_grayscale"]["psnr_db"] for r in overlaps]

    # At each PNG-margin threshold, take the smallest margin over all systems.
    margin_summary: dict[str, Any] = {}
    for threshold in MARGIN_THRESHOLDS:
        key = f"threshold_lt_{threshold}"
        margin_summary[key] = {
            side: min(entry["boundaries"]["full_png_margins"][key]["margins_px"][side] for entry in system_entries)
            for side in ("left", "right", "top", "bottom")
        }

    thinking_summary = self_report_language(calls)
    result = {
        "schema_version": "1.0",
        "audit": "R213 p01 initial-stage image delivery and measure bbox/crop boundary audit",
        "scope": "read-only pixels and JSON; no network, model calls, Gradle, truth, production source, or gates modified",
        "reproduce": {
            "script": "guitar-score/docs/quality/evidence/R213/diagnostics/stage-provenance/image_audit.py",
            "command": "python3 image_audit.py",
            "runs_dir": "../../runs/p01",
            "output": "image_metrics.json",
        },
        "input": {
            "runs_dir_relative_to_R213": "runs/p01",
            "preprocess_json": "runs/p01/preprocess.json",
            "calls_json": "runs/p01/calls.json",
            "preprocess": {
                "source_width": int(preprocess["source_width"]),
                "source_height": int(preprocess["source_height"]),
                "skew_deg": float(preprocess["skew_deg"]),
                "score_bbox": preprocess["score_bbox"],
                "score_shape": preprocess["score_shape"],
                "system_count": len(systems_meta),
                "system_y_bounds_inclusive": [
                    {"index": int(m["index"]), "y0": int(m["y0"]), "y1": int(m["y1"]), "width": int(m["width"]), "height": int(m["height"])}
                    for m in systems_meta
                ],
                "preprocess_ms_recorded": preprocess.get("preprocess_ms"),
            },
            "jpeg_encoder_quality_reported_from_production_call_site": 0.95,
            "jpeg_encoder_quality_note": "Method context only; this script does not modify or invoke production code. All image results below are decoded from the stored JPEGs.",
        },
        "methodology": {
            "color_image_decoded_as": "JPEG decoded to RGB; grayscale values use the R channel, verified equal to G/B (channel_max_difference=0)",
            "png_reference_mode": "Pillow convert('L')",
            "bbox_px": "x0*4100 .. x1*4100, floats taken directly from the initial-stage JSON",
            "bbox_cell_coverage": "intersection of bbox float span with audited measure cell / cell width",
            "crop_rule": "x_start=max(0,floor(x0*4100)-12); x_end_exclusive=min(4100,floor(x1*4100)+12+1)",
            "nonstaff_ink": "PNG grayscale<128, excluding five staff bands expanded by 2 rows each side and audited barline x spans expanded by 1 column each side",
            "ink_capture": "target cell nonstaff ink columns that fall inside crop interval [x_start,x_end_exclusive)",
            "neighbor_ink": "nonstaff ink from all other audited measure cells whose columns fall inside this crop",
            "staff_line_spacing": "weighted dark-row centroid, +/-8 rows around seeded staff rule; mean and adjacent spacings",
            "margins": "all pixels < threshold in full PNG; reported whitespace to image edges",
            "seams": "dark(<128) rows in eight-column windows around x=1722 or x=2378; outside coarse staff envelope shown raw because one row may be staff anti-aliasing",
        },
        "summary": {
            "images": {
                "decoded_image_count": len(images),
                "variants_per_system": ["full", "left", "right"],
                "widths_by_variant": {"full": 4100, "left": LEFT_WIDTH, "right": LEFT_WIDTH},
                "all_heights_equal_source_png": bool(all(r["height"] == next(m["height"] for m in systems_meta if int(m["index"]) == r["system_index"]) for r in images)),
                "jpeg_sampling_values": sorted(set(r["jpeg_sampling"] for r in images)),
                "jpeg_sampling_names": sorted(set(r["jpeg_sampling_name"] for r in images)),
                "quantization_table_sums": sorted({tuple(r["quantization_table_sums"]) for r in images}),
                "rgb_channel_max_difference": max(r["rgb_channel_max_difference"] for r in images),
                "psnr_db_min": min(all_psnr),
                "psnr_db_max": max(all_psnr),
                "mae_min": min(all_mae),
                "mae_max": max(all_mae),
                "laplacian_variance_ratio_min": min(all_lap_ratio),
                "laplacian_variance_ratio_max": max(all_lap_ratio),
                "all_p1_p99_spans": sorted(set(all_spans)),
                "left_right_overlap_width_px": OVERLAP_WIDTH,
                "left_right_overlap_fraction_of_full_width": float(OVERLAP_WIDTH / FULL_WIDTH),
                "left_right_overlap_fraction_of_each_tile": float(OVERLAP_WIDTH / LEFT_WIDTH),
                "pixel_copy_multiplier_vs_full_min": min(all_pixel_multiplier),
                "pixel_copy_multiplier_vs_full_max": max(all_pixel_multiplier),
                "redundant_pixel_copies_fraction_of_delivered_min": min(all_redundant_fraction),
                "redundant_pixel_copies_fraction_of_delivered_max": max(all_redundant_fraction),
                "bytes_three_images_over_full_min": min(all_bytes_ratio),
                "bytes_three_images_over_full_max": max(all_bytes_ratio),
                "left_vs_right_overlap_mae_min": min(all_overlap_mae),
                "left_vs_right_overlap_mae_max": max(all_overlap_mae),
                "left_vs_right_overlap_psnr_db_min": min(all_overlap_psnr),
                "left_vs_right_overlap_psnr_db_max": max(all_overlap_psnr),
                "new_independent_pixels_beyond_full": 0,
            },
            "staff_lines_and_margins": {
                "systems": len(system_entries),
                "measured_line_centres_per_image": 5,
                "images_measured_including_png_source": len(system_entries) * 4,
                "mean_spacing_px_min": min(all_line_spacing_means),
                "mean_spacing_px_max": max(all_line_spacing_means),
                "adjacent_spacing_px_min": min(all_line_adjacent_spacings),
                "adjacent_spacing_px_max": max(all_line_adjacent_spacings),
                "png_min_margins_px_by_threshold": margin_summary,
            },
            "measure_bbox_crop": {
                "measure_row_count": len(measures),
                "bbox_cell_coverage_mean": float(statistics.mean(covers)),
                "bbox_cell_coverage_median": float(statistics.median(covers)),
                "bbox_cell_coverage_min": min(covers),
                "bbox_cell_coverage_max": max(covers),
                "bbox_fully_covers_cell_count": int(sum(r["bbox_fully_covers_cell"] for r in measures)),
                "bbox_within_cell_count": int(sum(r["bbox_within_cell"] for r in measures)),
                "bbox_spill_any_count": int(sum(r["bbox_spill_total_px"] > 0 for r in measures)),
                "crop_target_band_fraction_of_cell_width_mean": float(statistics.mean(r["crop_target_band_fraction_of_cell_width"] for r in measures)),
                "crop_target_band_fraction_of_crop_width_min": min(r["crop_target_band_fraction_of_crop_width"] for r in measures),
                "crop_target_band_fraction_of_crop_width_median": float(statistics.median(r["crop_target_band_fraction_of_crop_width"] for r in measures)),
                "crop_outside_target_band_pixels_total": float(sum(r["crop_outside_target_band_px"] for r in measures)),
                "crop_with_neighbor_band_overlap_count": int(sum(bool(r["crop_neighbor_band_overlaps"]) for r in measures)),
                "crops_with_neighbor_ink_count": int(sum(r["captured_neighbor_nonstaff_ink_pixels"] > 0 for r in measures)),
                "target_nonstaff_ink_pixels_total": int(target_pixels),
                "captured_target_nonstaff_ink_pixels_total": int(captured_target),
                "target_nonstaff_ink_capture_fraction_overall": float(captured_target / target_pixels),
                "target_nonstaff_ink_capture_fraction_min": min(capture_fractions),
                "target_nonstaff_ink_capture_fraction_median": float(statistics.median(capture_fractions)),
                "crops_below_90pct_count": int(sum(f < 0.90 for f in capture_fractions)),
                "crops_below_70pct_count": int(sum(f < 0.70 for f in capture_fractions)),
                "crops_below_60pct_count": int(sum(f < 0.60 for f in capture_fractions)),
                "captured_neighbor_nonstaff_ink_pixels_total": int(neighbor_pixels),
                "neighbor_share_of_cropped_nonstaff_ink": float(neighbor_pixels / total_crop_ink),
                "crops_with_target_ink_missed_left_count": int(sum(r["missed_target_nonstaff_ink_pixels_left"] > 0 for r in measures)),
                "crops_with_target_ink_missed_right_count": int(sum(r["missed_target_nonstaff_ink_pixels_right"] > 0 for r in measures)),
                "by_system": sys_boundary_summary,
            },
        },
        "systems": system_entries,
        "images": images,
        "tile_overlaps_and_redundancy": overlaps,
        "measure_bbox_crops": measures,
        "thinking_self_report_language": thinking_summary,
    }
    return result


def main() -> None:
    here = Path(__file__).resolve()
    # .../R213/diagnostics/stage-provenance/image_audit.py -> R213/runs/p01
    default_runs = here.parents[2] / "runs" / "p01"
    default_output = here.with_name("image_metrics.json")
    parser = argparse.ArgumentParser(description="Reproduce the R213 p01 read-only image audit.")
    parser.add_argument("--runs-dir", type=Path, default=default_runs, help="p01 run directory")
    parser.add_argument("--output", type=Path, default=default_output, help="output JSON path")
    args = parser.parse_args()

    result = audit(args.runs_dir.resolve())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {args.output}")
    print(f"images={len(result['images'])} measures={len(result['measure_bbox_crops'])} systems={len(result['systems'])}")
    summary = result["summary"]["measure_bbox_crop"]
    print(
        "bbox_mean=%.4f%% bbox_median=%.4f%% capture_overall=%.4f%% neighbor_share=%.4f%%"
        % (
            summary["bbox_cell_coverage_mean"] * 100,
            summary["bbox_cell_coverage_median"] * 100,
            summary["target_nonstaff_ink_capture_fraction_overall"] * 100,
            summary["neighbor_share_of_cropped_nonstaff_ink"] * 100,
        )
    )


if __name__ == "__main__":
    main()
