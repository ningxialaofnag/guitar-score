"""Pixel width-profile helper for rejecting non-notehead detections.

For a candidate's bounding box, measure the contiguous dark run width through
the candidate centre for each row. Staff/ledger line rows are skipped when the
run is much wider than the box. A filled notehead (including a small grace
notehead) has a solid central band; flags, stems, tuplet digits and text noise
do not.
"""
import numpy as np


def _run_at(im, y, x, halfmax=80, thr=165):
    h, w = im.shape
    row = im[y] < thr
    xi = int(round(x))
    xi = max(0, min(w - 1, xi))
    if not row[xi]:
        best = None
        for d in range(1, 6):
            for xx in (xi - d, xi + d):
                if 0 <= xx < w and row[xx]:
                    best = xx
                    break
            if best is not None:
                break
        if best is None:
            return 0, 0, 0
        xi = best
    l = xi
    while l > 0 and row[l - 1] and xi - l < halfmax:
        l -= 1
    r = xi
    while r < w - 1 and row[r + 1] and r - xi < halfmax:
        r += 1
    return r - l + 1, l, r


def profile_features(im, a):
    x = a['x']
    y = a['y']
    x0, y0, x1, y1 = a['bbox']
    bw = x1 - x0
    bh = y1 - y0
    rows = []
    # Detector boxes may touch or cross the image edge (D-047). Keep every
    # in-bounds row unchanged and simply omit rows outside the image instead
    # of indexing im[h].
    first = max(0, int(np.floor(y0)) - 1)
    last = min(im.shape[0] - 1, int(np.ceil(y1)) + 1)
    for yy in range(first, last + 1):
        L, l, r = _run_at(im, yy, x)
        if L == 0 or L > bw + 8:
            continue
        if r < x - 2 or l > x + 2:
            continue
        rows.append((yy, L))
    if not rows:
        return {'n': 0, 'Lmax': 0, 'mid': 0.0}
    widths = [L for _, L in rows]
    near = [L for yy, L in rows if abs(yy - y) <= bh * 0.25]
    mid = float(np.median(near)) if near else float(max(widths))
    return {'n': len(rows), 'Lmax': int(max(widths)), 'mid': mid}


def mid_width(im, a):
    return profile_features(im, a)['mid']
