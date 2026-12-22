#!/usr/bin/env python3
"""v8 full-page preparation: PDF raster (PyMuPDF) + staff-system cutting.

The recognition step remains the committed v7 runner.  This script only
prepares its --systems input from the original PDF and records stage timing.
Run with an interpreter that has PyMuPDF, OpenCV and numpy.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import time
from pathlib import Path

import cv2
import numpy as np


def detect_staff_blocks(path, line_frac=0.80):
    im = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
    h, w = im.shape
    bw = (im < 160).astype(np.uint8)
    k = cv2.getStructuringElement(cv2.MORPH_RECT, (max(60, int(w * 0.12)), 1))
    op = cv2.morphologyEx(bw, cv2.MORPH_OPEN, k)
    frac = op.sum(axis=1) / w
    rows = np.where(frac > line_frac)[0]
    groups = []
    for r in rows:
        if groups and r - groups[-1][-1] <= 3:
            groups[-1].append(r)
        else:
            groups.append([r])
    centers = [float(np.mean(g)) for g in groups]
    blocks = []
    i = 0
    while i <= len(centers) - 5:
        ys = centers[i:i + 5]
        sp = np.diff(ys)
        m = sp.mean()
        if 10 <= m <= 20 and np.all(np.abs(sp - m) <= 0.32 * m):
            blocks.append((ys[0], ys[-1], m))
            i += 5
        else:
            i += 1
    return im, blocks


def _blank_runs(cnt, min_len, lo, hi):
    runs = []
    s = None
    for y in range(lo, hi + 1):
        if cnt[y] <= 4:
            if s is None:
                s = y
        elif s is not None:
            if y - s >= min_len:
                runs.append((s, y - 1))
            s = None
    if s is not None and hi - s + 1 >= min_len:
        runs.append((s, hi))
    return runs


def system_bounds(path, line_frac=0.80):
    im, blocks = detect_staff_blocks(path, line_frac)
    h, w = im.shape
    cnt = (im < 160).sum(axis=1)
    n = len(blocks)
    tops = []
    bottoms = []
    for i, (T, B, sp) in enumerate(blocks):
        bottom = 0
        if i == 0:
            top = 0
        else:
            Tprev, Bprev, _ = blocks[i - 1]
            runs = _blank_runs(cnt, 25, int(Bprev + 60), int(T - 30))
            if not runs:
                runs = _blank_runs(cnt, 8, int(Bprev + 60), int(T - 30))
            if runs:
                a, b = max(runs, key=lambda r: r[1] - r[0])
                top = (a + b) // 2
            else:
                top = int((Bprev + T) // 2)
        if i == n - 1:
            runs = _blank_runs(cnt, 25, int(B + 60), h - 1)
            if runs:
                a, b = runs[0]
                bottom = (a + b) // 2
            else:
                bottom = h
        tops.append(top)
        bottoms.append(bottom)
    for i in range(n - 1):
        bottoms[i] = tops[i + 1]
    return im, blocks, list(zip(tops, bottoms))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--pdf', required=True)
    ap.add_argument('--pages-dir', type=Path, default=Path('/tmp/v8-fitz-pages'))
    ap.add_argument('--systems-dir', type=Path, default=Path('/tmp/v8-fitz-systems'))
    ap.add_argument('--timing-out', type=Path, default=Path('/tmp/v8-fullpage-prep-timing.json'))
    ap.add_argument('--width', type=int, default=2380)
    ap.add_argument('--staff-line-frac', type=float, default=0.80, help='min fraction of page width for a staff line')
    args = ap.parse_args()

    import fitz

    args.pages_dir.mkdir(parents=True, exist_ok=True)
    args.systems_dir.mkdir(parents=True, exist_ok=True)
    doc = fitz.open(args.pdf)
    raster = {}
    cut = {}
    meta = {}
    t_all = time.perf_counter()
    for i in range(len(doc)):
        pg = i + 1
        page = doc[i]
        scale = args.width / page.rect.width
        t = time.perf_counter()
        pix = page.get_pixmap(matrix=fitz.Matrix(scale, scale), alpha=False)
        png = args.pages_dir / f'page-{pg:02d}.png'
        pix.save(str(png))
        raster[str(pg)] = {
            'total_s': round(time.perf_counter() - t, 4),
            'width': pix.width, 'height': pix.height,
            'bytes': png.stat().st_size,
            'sha256': hashlib.sha256(png.read_bytes()).hexdigest(),
        }
        t = time.perf_counter()
        im, blocks, bounds = system_bounds(png, args.staff_line_frac)
        meta[str(pg)] = []
        for si, ((top, bottom), (T, B, sp)) in enumerate(zip(bounds, blocks), 1):
            cv2.imwrite(str(args.systems_dir / f'page-{pg:02d}-sys{si}.png'), im[top:bottom, :])
            meta[str(pg)].append({
                'sys': si, 'top': int(top), 'bottom': int(bottom),
                'staff_top': round(float(T), 1), 'staff_bottom': round(float(B), 1),
            })
        cut[str(pg)] = {'cut_s': round(time.perf_counter() - t, 4), 'systems': len(bounds)}
        print(f'PAGE {pg:02d} systems={len(bounds)} raster={raster[str(pg)]["total_s"]}s cut={cut[str(pg)]["cut_s"]}s', flush=True)
    json.dump(meta, open(args.systems_dir / 'meta.json', 'w'), indent=1)
    json.dump({
        'scope': 'PyMuPDF full-page raster + staff-system cut only; excludes recognition',
        'raster': {'pages': raster, 'total_s': round(sum(x['total_s'] for x in raster.values()), 3)},
        'cut': {'pages': cut, 'total_s': round(sum(x['cut_s'] for x in cut.values()), 3)},
        'total_s': round(time.perf_counter() - t_all, 3),
    }, open(args.timing_out, 'w'), ensure_ascii=False, indent=1)
    print('TOTAL', round(time.perf_counter() - t_all, 3))


if __name__ == '__main__':
    main()
