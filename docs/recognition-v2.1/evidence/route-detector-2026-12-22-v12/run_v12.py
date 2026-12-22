#!/usr/bin/env python3
"""Route v2.3 / v12: v11 core + require a real left-stem flat glyph.

Input: pre-cut system PNGs + meta.json (system staff bounds) from the local
Copisteria experiment directory.  The runner does, per page:

  1. fresh dual-scale Copisteria detection (adaptive imgsz + fixed 4096);
  2. Copisteria evidence-model reading of the fresh detections;
  3. v3-v7 pixel-geometry/shape features, duplicate-head suppression,
     intermediate rectangular-block rejection, low-confidence rest_half
     recovery, key-signature + local sharp/natural/flat state, fusion and grouping;
  4. candidate flags/review list + predictions.json (and one JSON per page);
  5. per-page timing: detection, reading, features, finalize, serialization.

This is a research-prototype chain over pre-cut systems.  It is NOT product
end-to-end recognition: PDF rasterization, page/system segmentation, product
IPC, UI/export and full K1-K6 fields are outside this script.  Accuracy is the
fixed 15-page written-pitch sequence scope used by v2/v3.
"""
from __future__ import annotations

import argparse
import collections
import difflib
import hashlib
import json
import math
import re
import statistics
import sys
import time
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
V3 = HERE.parent / 'route-detector-2026-12-22-v3'
sys.path.insert(0, str(V3))
import staff_grid as G  # noqa: E402
from shape_filter import mid_width  # noqa: E402

DEFAULT_COPISTERIA = Path.home() / 'Documents/musvit-eval/copisteria'
DEFAULT_SYSTEMS = Path.home() / 'Documents/musvit-eval/out/systems-input'
DEFAULT_TRUTH = Path.home() / 'Documents/彝族舞曲逐音终稿-r218/final-notes.json'
DEFAULT_RAW = Path('/tmp/route-detector-v4-raw')

# review flags: any of these marks a candidate red for optional human check.
REVIEW_FLAGS = {
    'low_conf', 'borderline_shape', 'no_majority', 'morph_only',
    'accidental_applied', 'accidental_low_conf', 'grid_against_all',
    'tuplet_class_recovered', 'rest_reclassified_note',
}


def parse_pages(text: str) -> list[int]:
    out = []
    for part in text.split(','):
        part = part.strip()
        if not part:
            continue
        if '-' in part:
            a, b = map(int, part.split('-', 1))
            out.extend(range(a, b + 1))
        else:
            out.append(int(part))
    pages = sorted(set(out))
    if not pages or pages[0] < 1:
        raise ValueError('pages must be positive')
    return pages


def pitch_from_pos_token(pos: int, alter: str = '') -> str:
    letters = ['C', 'D', 'E', 'F', 'G', 'A', 'B']
    idx = 34 + int(pos)
    name = letters[idx % 7]
    octv = idx // 7
    acc = ''
    if alter in ('sharp', 's', 1):
        acc = '#'
    elif alter in ('flat', 'f', -1):
        acc = 'b'
    return name + acc + str(octv)


def staff_lines(im, st: float, sb: float):
    """Five staff-line centres (descending y) as in v2 (unchanged in v3)."""
    ink = (im < 160).astype(np.uint8)
    h, w = im.shape
    cnt = cv2.morphologyEx(ink, cv2.MORPH_OPEN, np.ones((1, 25), np.uint8)).sum(axis=1)
    ys = np.where(cnt > 0.7 * w)[0]
    groups = []
    for y in ys:
        if groups and y - groups[-1][-1] <= 1:
            groups[-1].append(int(y))
        else:
            groups.append([int(y)])
    gs = [g for g in groups if st - 8 <= np.mean(g) <= sb + 8]
    gs = sorted(gs, key=lambda g: abs(np.mean(g) - ((st + sb) / 2)))[:5]
    return sorted([float(np.mean(g)) for g in gs], reverse=True)


def refined_cy(im, x0, y0, x1, y1):
    """R estimator: ink-weighted row centroid with long horizontal lines removed (v2)."""
    h, w = im.shape
    xa = max(0, int(math.floor(x0)) - 2)
    xb = min(w, int(math.ceil(x1)) + 2)
    ya = max(0, int(math.floor(y0)) - 2)
    # The scan below is inclusive (`yb + 1`), so clamp to the last valid row
    # (D-047: a note box touching the bottom edge previously visited y == h).
    yb = min(h - 1, int(math.ceil(y1)) + 2)
    vals, weights = [], []
    for y in range(ya, yb + 1):
        left = im[y, max(0, int(math.floor(x0)) - 6):max(0, int(math.floor(x0)) - 1)]
        right = im[y, min(w, int(math.ceil(x1)) + 1):min(w, int(math.ceil(x1)) + 6)]
        ext = (left < 128).sum() >= 2 or (right < 128).sum() >= 2
        if ext:
            continue
        row = im[y, xa:xb].astype(np.float64)
        dark = row < 150
        if dark.sum() < 2:
            continue
        weight = (255 - row) * dark
        vals.append(y)
        weights.append(weight.sum())
    if not vals:
        return (y0 + y1) / 2
    return float(np.average(vals, weights=weights))


def adj_center(im, x0, y0, x1, y1, thr=0.3):
    """C estimator: ink-cover weighted centroid (v2 pitch_improvements.adj_center)."""
    h, w = im.shape
    xa = max(0, int(math.floor(x0)))
    xb = min(w - 1, int(math.ceil(x1)))
    width = xb - xa + 1
    vals, ws = [], []
    for y in range(max(0, int(y0) - 2), min(h - 1, int(y1) + 3)):
        l = im[y, max(0, xa - 9):max(0, xa - 2)]
        r = im[y, min(w - 1, xb + 3):min(w - 1, xb + 10)]
        ext = (len(l) >= 2 and (l < 150).sum() >= 2) or (len(r) >= 2 and (r < 150).sum() >= 2)
        if ext:
            continue
        row = im[y, xa:xb + 1]
        cnt = int((row < 150).sum())
        if cnt < max(2, thr * width):
            continue
        vals.append(y)
        ws.append(max(1, cnt - 1))
    if not vals:
        return (y0 + y1) / 2
    return float(np.average(vals, weights=ws))


def intermediate_block_shape(im, b):
    """Return True for the small printed rectangular blocks between notes.

    On the fixed pilot these are narrower than normal noteheads, nearly solid
    in the box, have a short central-band width and low contour circularity.
    This gate runs only after overlapping duplicate boxes have been removed.
    """
    if b.get('_src') != 'base' or 'hollow' in b.get('flags', []):
        return False
    x0, y0, x1, y1 = b['bbox']
    bw, bh = x1 - x0, y1 - y0
    if not (16.5 <= bw <= 19.5 and bh <= 14.8):
        return False
    ix0, ix1 = max(0, int(round(x0))), min(im.shape[1], int(round(x1)))
    iy0, iy1 = max(0, int(round(y0))), min(im.shape[0], int(round(y1)))
    if ix1 <= ix0 or iy1 <= iy0:
        return False
    mask = (im[iy0:iy1, ix0:ix1] < 128).astype(np.uint8)
    if mask.size == 0 or float(mask.mean()) < 0.70:
        return False
    rows = mask.sum(axis=1)
    h = len(rows)
    mid = float(np.median(rows[int(h * 0.2):max(int(h * 0.8), int(h * 0.2) + 1)]))
    if mid / bw > 0.90:
        return False
    cnts, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not cnts:
        return False
    cnt = max(cnts, key=cv2.contourArea)
    perimeter = cv2.arcLength(cnt, True)
    area = cv2.contourArea(cnt)
    circularity = (4.0 * np.pi * area / (perimeter * perimeter)) if perimeter > 0 else 0.0
    return circularity <= 0.80


def near_half_step(staff_centers, y, tol=0.05):
    """True when the y centre sits on an ambiguous half-step rounding edge."""
    steps = np.arange(len(staff_centers)) * 2
    coef = np.linalg.lstsq(
        np.vstack([np.ones(len(staff_centers)), steps]).T,
        np.array(staff_centers), rcond=None,
    )[0]
    yb, slope = coef
    if slope >= 0:
        return False
    raw = (yb - y) / (-slope)
    return abs(raw - math.floor(raw) - 0.5) <= tol


def sharp_glyph_like(im, x0, y0, x1, y1):
    """Conservative shape check for the engraving's sharp glyph.

    In this print a natural sign is a filled body: thick dark pixels and
    almost no light gap between two parallel vertical stems. A sharp shows
    two dark runs on a meaningful share of its non-staff rows. Only use this
    to veto a detector's accid_sharp when it looks like the filled natural.
    """
    h, w = im.shape
    ix0, ix1 = max(0, int(round(x0))), min(w, int(round(x1)))
    iy0, iy1 = max(0, int(round(y0))), min(h, int(round(y1)))
    a = im[iy0:iy1, ix0:ix1]
    if a.size == 0 or a.shape[0] < 18:
        return True
    dark = a < 130
    n = two = 0
    for row in dark:
        if row.mean() >= 0.75:  # staff line crossing the glyph
            continue
        n += 1
        runs = 0
        prev = False
        for v in row:
            if v and not prev:
                runs += 1
            prev = bool(v)
        if runs >= 2:
            two += 1
    if n == 0:
        return True
    two_frac = two / n
    return not (float(dark.mean()) >= 0.62 and two_frac < 0.15)


def detect_accidentals(raw, st, sb, sp, im):
    """v5: high-confidence sharp signs, with natural-glyph shape veto."""
    accs = []
    for x in raw:
        if x['cls'] != 'accid_sharp' or x['conf'] < 0.5:
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        if not (st - 6 * sp <= cy <= sb + 6 * sp):
            continue
        if not sharp_glyph_like(im, x0, y0, x1, y1):
            continue
        if any(abs(cx - a['x']) < 8 and abs(cy - a['y']) < 10 for a in accs):
            continue
        accs.append({
            'x': cx, 'y': cy, 'conf': x['conf'],
            'pitch': G.pitch_from_step(int(round((sb - cy) / (sp / 2)))),
        })
    bars = []
    for x in raw:
        if x['cls'].startswith('barLine') or x['cls'] == 'barLine':
            x0, y0, x1, y1 = x['xyxy']
            cx = (x0 + x1) / 2
            if y1 - y0 > 20 and not any(abs(cx - b) < 3 for b in bars):
                bars.append(cx)
    return accs, sorted(bars)


def flat_glyph_like(im, x0, y0, x1, y1):
    """Reject finger numbers that the detector labels as accid_flat.

    A music-font flat has a continuous vertical stem at the left edge of its
    glyph box, with the bowl to the right.  Check the left band directly on
    the binary ink mask; no class name, pitch or note context is used.
    """
    h, w = im.shape
    ix0, ix1 = max(0, int(round(x0))), min(w, int(round(x1)))
    iy0, iy1 = max(0, int(round(y0))), min(h, int(round(y1)))
    a = im[iy0:iy1, ix0:ix1]
    if a.size == 0:
        return False
    dark = a < 130
    gaw = dark.shape[1]
    if gaw < 1 or dark.shape[0] < 16:
        return False
    # The stem is narrow and sits in the left quarter of the printed glyph.
    k = max(1, int(round(gaw * 0.28)))
    left_stem = float(dark[:, :k].mean(axis=0).max())
    return left_stem >= 0.80


SHARP_ORDER = 'FCGDAEB'
FLAT_ORDER = 'BEADGCF'


def detect_notation_state(raw, st, sb, sp, im):
    """Read printed key signature and local accidental state.

    The vision detector already emits keySig_Ns/keySig_Nf, accid_sharp,
    accid_natural (and flat) classes.  v7 only consumed accid_sharp and
    never read the staff's key signature or natural cancellation.  This
    function turns those existing detections into notation state; it does
    not add a model, a new threshold search, or any score-specific branch.
    """
    key_map = {}
    key_cands = []
    for x in raw:
        m = re.match(r'^keySig_(\d+)([sf])$', x['cls'])
        if not m or x['conf'] < 0.5:
            continue
        x0, y0, x1, y1 = x['xyxy']
        cy = (y0 + y1) / 2
        if st - 6 * sp <= cy <= sb + 2 * sp:
            key_cands.append((x['conf'], int(m.group(1)), m.group(2), x['cls']))
    key_cls = None
    if key_cands:
        conf, count, which, key_cls = max(key_cands, key=lambda t: t[0])
        letters = SHARP_ORDER[:count] if which == 's' else FLAT_ORDER[:count]
        key_map = {letter: ('#' if which == 's' else 'b') for letter in letters}

    events = []
    kinds = {'accid_sharp': 'sharp', 'accid_natural': 'natural', 'accid_flat': 'flat'}
    for x in raw:
        kind = kinds.get(x['cls'])
        if not kind or x['conf'] < 0.5:
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        if not (st - 6 * sp <= cy <= sb + 6 * sp):
            continue
        # A single accidental glyph is about 2-3 staff spaces high.  A box
        # much taller than that is not one glyph (e.g. the detector may group
        # a stacked time signature or a tuplet digit column as accid_sharp).
        # This scale-free height guard is applied before the existing sharp
        # glyph shape check and to every accidental kind.
        if (y1 - y0) > 3.35 * sp:
            continue
        # Keep the engraving check that prevents a filled natural from being
        # treated as a sharp.  A reliably-labelled natural is accepted as a
        # cancellation event; flats use the same detector class threshold.
        if kind == 'sharp' and not sharp_glyph_like(im, x0, y0, x1, y1):
            continue
        if kind == 'flat' and not flat_glyph_like(im, x0, y0, x1, y1):
            # Finger numbers 1/2/3/4 are sometimes mislabeled accid_flat;
            # a real flat must expose its left-edge vertical stem.
            continue
        if any(abs(cx - a['x']) < 8 and abs(cy - a['y']) < 10 for a in events):
            continue
        events.append({
            'x': cx, 'y': cy, 'kind': kind, 'conf': x['conf'],
            'pitch': G.pitch_from_step(int(round((sb - cy) / (sp / 2)))),
        })
    bars = []
    for x in raw:
        if not x['cls'].startswith('barLine'):
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx = (x0 + x1) / 2
        if y1 - y0 > 20 and not any(abs(cx - b) < 3 for b in bars):
            bars.append(cx)
    return key_map, key_cls, events, sorted(bars)


def group_seq_items(arr, key, sp, large=20, vtol=1.5, small=4):
    """v5 grouping: wide grouping also needs real horizontal bbox overlap.

    Adjacent small grace notes sit ~20 px from the preceding full-size note
    but their boxes do not overlap; merging them put the grace note ahead of
    the lower note. True offset chord pairs still barely overlap and stay in
    one group, ordered top-to-bottom by y.
    """
    ar = [dict(a, p=a[key] if a.get(key) is not None else a['G']) for a in arr]
    n = len(ar)
    parent = list(range(n))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    for i in range(n):
        for j in range(i + 1, n):
            a, b = ar[i], ar[j]
            dx = abs(a['x'] - b['x'])
            dy = abs(a['y'] - b['y'])
            overlap_x = min(a['bbox'][2], b['bbox'][2]) - max(a['bbox'][0], b['bbox'][0])
            if dx <= small or (dx <= large and dy <= vtol * sp and overlap_x > 0):
                ri, rj = find(i), find(j)
                if ri != rj:
                    parent[rj] = ri
    groups = {}
    for i, a in enumerate(ar):
        groups.setdefault(find(i), []).append(a)
    ordered = sorted(groups.values(), key=lambda g: min(a['x'] for a in g))
    out = []
    for gi, g in enumerate(ordered):
        items = sorted(g, key=lambda a: (a['y'], a['x']))
        for k, it in enumerate(items):
            it = dict(it)
            it['group'] = gi
            it['in_group_index'] = k
            it['group_size'] = len(items)
            out.append(it)
    return out


def build_system(pn, s, sx, raw_a, raw_h, im, model, read_fn, front_mod):
    """Compute v2 base vote features + hi + morph candidates for one system."""
    st = sx['staff_top'] - sx['top']
    sb = sx['staff_bottom'] - sx['top']
    sp = (sb - st) / 4
    sc = staff_lines(im, st - 10, sb + 10)
    h, w = im.shape
    pil = Image.fromarray(im)
    t0 = time.perf_counter()
    rd = read_fn(raw_a, w, h, model, device='cpu', attention=False, image=pil)
    t_read = time.perf_counter() - t0
    t0 = time.perf_counter()
    L = front_mod.build(raw_a, w, h, image=pil)
    det_to_pos = {}
    for si, r in rd.tok.items():
        sym = L.syms[si]
        v = r.get('pos', {}).get('v')
        cls = r.get('cls', {}).get('v', '')
        if v is not None and str(cls).startswith('note_') and sym.det >= 0:
            det_to_pos.setdefault(sym.det, int(v))

    basec = []
    for idx, x in enumerate(raw_a):
        if not x['cls'].startswith('note_'):
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        if not (st - 8 * sp <= cy <= sb + 4.5 * sp):
            continue
        g = G.pitch_from_step(int(round((sb - cy) / (sp / 2))))
        apos = x.get('attrs', {}).get('staff_position')
        try:
            a = pitch_from_pos_token(int(apos), '')
        except Exception:
            a = None
        r = refined_cy(im, x0, y0, x1, y1)
        rp = G.pitch_from_step(int(round((sb - r) / (sp / 2))))
        c = adj_center(im, x0, y0, x1, y1)
        cp = G.pitch_from_step(int(round((sb - c) / (sp / 2))))
        tp = pitch_from_pos_token(det_to_pos[idx]) if idx in det_to_pos else None
        sg = G.pitch_from_step(G.classify(im, cx, cy, sc))
        overs = {}
        if cy > sb + sp * 0.5:
            so = G.pitch_from_step(G.classify(im, cx, cy, sc, require_both=False))
            if so != sg and cp == so:
                sg = so
                overs = {'S_or': so, 'fallback': 'both-sides missed; one-sided agrees with pixel centroid C'}
        basec.append({
            'x': cx, 'y': cy, 'S': sg, 'G': g, 'A': a, 'R': rp, 'T': tp, 'C': cp,
            'conf': x['conf'], 'cls': x['cls'], 'src': 'base', 'id': idx,
            'bbox': [x0, y0, x1, y1], **overs,
        })

    hic = []
    for idx, x in enumerate(raw_h):
        if not x['cls'].startswith('note_'):
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        if not (st - 8 * sp <= cy <= sb + 4.5 * sp):
            continue
        sg = G.pitch_from_step(G.classify(im, cx, cy, sc))
        hic.append({
            'x': cx, 'y': cy, 'S': sg, 'conf': x['conf'], 'cls': x['cls'],
            'src': 'hi', 'id': idx, 'bbox': [x0, y0, x1, y1],
        })

    inc = (im < 160).astype(np.uint8)
    ms = []
    for kh in [5, 7]:
        op = cv2.morphologyEx(inc, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, kh)))
        n, lab, stats, cent = cv2.connectedComponentsWithStats(op, 8)
        for i in range(1, n):
            x, y, ww, hh, area = map(int, stats[i])
            cx, cy = cent[i]
            if not (15 <= ww <= 42 and 8 <= hh <= 24 and area >= 110
                    and st - 10 * sp <= cy <= sb + 4.5 * sp and cx >= 90):
                continue
            if any(abs(cx - m['x']) < 6 and abs(cy - m['y']) < 6 for m in ms):
                continue
            sg = G.pitch_from_step(G.classify(im, cx, cy, sc))
            # The 9x5/9x7 opening can retain a thick horizontal secondary-beam
            # stub.  Measure whether the opened component is a flat-sided bar
            # (many nearly full-width rows, near-rectangular min-area shape).
            # These are optional image-shape diagnostics for the morph-only
            # fallback, not detector scores.
            cm = (lab[y:y + hh, x:x + ww] == i).astype(np.uint8)
            row_cov = cm.sum(axis=1) / float(ww)
            flat_row_frac = float((row_cov >= 0.98).mean())
            cnts, _ = cv2.findContours(cm, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
            rectangularity = 0.0
            if cnts:
                rect = cv2.minAreaRect(max(cnts, key=cv2.contourArea))
                rw, rh = rect[1]
                if rw * rh > 0:
                    rectangularity = float(area / (rw * rh))
            ms.append({
                'x': float(cx), 'y': float(cy), 'S': sg, 'conf': None, 'cls': 'morph',
                'src': 'morph', 'id': f'{i}', 'bbox': [x, y, x + ww, y + hh],
                'w': ww, 'h': hh, 'area': area, 'fill': round(area / (ww * hh), 2),
                'flat_row_frac': round(flat_row_frac, 3),
                'rectangularity': round(rectangularity, 3),
            })
    t_feat = time.perf_counter() - t0
    return {
        'pn': pn, 's': s, 'st': st, 'sb': sb, 'sp': sp,
        'staff_centers': sc, 'base': basec, 'hi': hic, 'morph': ms,
    }, t_read, t_feat


def finalize_system(v, raw, im):
    """v3 thresholds + flags + accidental binding + ordering for one system."""
    pn, s, st, sb, sp = v['pn'], v['s'], v['st'], v['sb'], v['sp']
    top, bot = v['staff_centers'][-1], v['staff_centers'][0]
    t0 = time.perf_counter()
    stats = collections.Counter()
    base, hi = [], []

    for a in v['base']:
        if a['conf'] < 0.1:
            stats['base_conf_lt_010'] += 1
            continue
        b = dict(a)
        sg = G.pitch_from_step(G.classify(im, b['x'], b['y'], v['staff_centers']))
        if b['y'] > sb + sp * 0.5:
            so = G.pitch_from_step(G.classify(im, b['x'], b['y'], v['staff_centers'], require_both=False))
            if so != sg and b['C'] == so:
                sg = so
        b['S'] = sg
        b['flags'] = []
        if b['conf'] < 0.30:
            b['flags'].append('low_conf')
        if b.get('cls') in ('note_half', 'note_whole'):
            b['flags'].append('hollow')
        else:
            mw = mid_width(im, b)
            b['mid'] = mw
            if mw < 0.5 * sp:
                stats['shape_thin_base'] += 1
                continue
            if mw < 0.65 * sp:
                b['flags'].append('borderline_shape')
            bw0 = b['bbox'][2] - b['bbox'][0]
            bh0 = b['bbox'][3] - b['bbox'][1]
            # A filled notehead is a solid blob. A thin flag on a ledger line
            # can pass the horizontal mid-width check; require at least half
            # of its normal-aspect box to be ink. Wide merged boxes are
            # intentionally exempt (they are handled separately below).
            if bh0 > 0 and bw0 / bh0 <= 1.8:
                ix0, ix1 = max(0, int(round(b['bbox'][0]))), min(im.shape[1], int(round(b['bbox'][2])))
                iy0, iy1 = max(0, int(round(b['bbox'][1]))), min(im.shape[0], int(round(b['bbox'][3])))
                fill = float((im[iy0:iy1, ix0:ix1] < 150).mean()) if ix1 > ix0 and iy1 > iy0 else 1.0
                b['ink_fill'] = round(fill, 3)
                if fill < 0.50:
                    stats['shape_lowfill_base'] += 1
                    continue
        base.append(b)

    # v6 duplicate-head suppression.  A filled notehead sometimes gets two
    # base boxes at the same x: one whole head and one lower-half box.  A real
    # chord pair only overlaps near the box rims (vertical overlap <~0.26 of
    # the shorter box on the pilot), whereas these duplicates overlap by ~half
    # a head.  Keep the box with the wider central ink band (the complete
    # head); use detector confidence only as a tie-breaker.
    drop_base = set()
    for i, a in enumerate(base):
        if 'hollow' in a.get('flags', []) or 'wide_box' in a.get('flags', []):
            continue
        ax0, ay0, ax1, ay1 = a['bbox']
        aw, ah = ax1 - ax0, ay1 - ay0
        for j in range(i + 1, len(base)):
            c = base[j]
            if 'hollow' in c.get('flags', []) or 'wide_box' in c.get('flags', []):
                continue
            bx0, by0, bx1, by1 = c['bbox']
            bw, bh = bx1 - bx0, by1 - by0
            if min(aw, ah, bw, bh) <= 0:
                continue
            hov = max(0.0, min(ax1, bx1) - max(ax0, bx0))
            vov = max(0.0, min(ay1, by1) - max(ay0, by0))
            if hov / min(aw, bw) < 0.5 or vov / min(ah, bh) < 0.35:
                continue
            winner = max(
                (i, j),
                key=lambda k: (base[k].get('mid', 0.0), base[k].get('conf', 0.0)),
            )
            drop_base.add(j if winner == i else i)
    if drop_base:
        base = [b for i, b in enumerate(base) if i not in drop_base]
        stats['base_overlap_duplicate'] += len(drop_base)

    for a in v['hi']:
        if a['conf'] < 0.25:
            stats['hi_conf_lt_025'] += 1
            continue
        b = dict(a)
        b['S'] = G.pitch_from_step(G.classify(im, b['x'], b['y'], v['staff_centers']))
        if near_half_step(v['staff_centers'], b['y']):
            cyc = adj_center(im, *b['bbox'])
            sc = G.pitch_from_step(G.classify(im, b['x'], cyc, v['staff_centers']))
            if sc != b['S']:
                b['S'] = sc
                b['centroid_half_step_pitch'] = round(cyc, 2)
        b['flags'] = ['highres_only']
        if b['conf'] < 0.40:
            b['flags'].append('low_conf')
        if b['conf'] < 0.60:
            b['flags'].append('highres_uncertain')
        if b.get('cls') in ('note_half', 'note_whole'):
            b['flags'].append('hollow')
            if b['conf'] < 0.6:
                stats['hollow_hi_conf_lt_060'] += 1
                continue
        else:
            mw = mid_width(im, b)
            b['mid'] = mw
            if mw < 0.5 * sp:
                stats['shape_thin_hi'] += 1
                continue
            if mw < 0.65 * sp:
                b['flags'].append('borderline_shape')
        hi.append(b)

    morph = []
    for a in v['morph']:
        if not (st - 5 * sp <= a['y'] <= sb + 4.5 * sp):
            stats['morph_outside_5sp'] += 1
            continue
        morph.append(dict(a))

    med_bh = statistics.median([b['bbox'][3] - b['bbox'][1] for b in base]) if base else 0.0
    arr = []
    for a in base:
        vals = [a.get(k) for k in ('G', 'R', 'T', 'C') if a.get(k)]
        maj = collections.Counter(vals).most_common(1)[0][0]
        b = dict(a)
        outside = a['y'] < top - sp * 0.5 or a['y'] > bot + sp * 0.5
        if outside:
            # Outside-staff pitch normally trusts the ledger grid S. When
            # ALL FIVE linear estimators (G,R,A,T,C) agree against S, use
            # their unanimous pitch; record the override for review.
            all5 = [a.get(k) for k in ('G', 'R', 'A', 'T', 'C')]
            if all(v is not None for v in all5) and len(set(all5)) == 1 and all5[0] != a['S']:
                b['X'] = all5[0]
                b['flags'].append('outside_unanimous_override')
            else:
                b['X'] = a['S']
        else:
            b['X'] = maj
        b['_src'] = 'base'
        b['_in_staff'] = not outside
        b['_vals'] = vals
        # A detector box that swallowed two vertically merged noteheads is
        # taller than the system's normal filled head. Its top edge is the
        # reliable one: anchor the centre half a normal head-height below it.
        bw_b = a['bbox'][2] - a['bbox'][0]
        bh_b = a['bbox'][3] - a['bbox'][1]
        if (a.get('cls') not in ('note_half', 'note_whole') and bh_b >= 18.0
                and bh_b >= med_bh + 2.5 and bw_b > 0 and bw_b / bh_b <= 1.5):
            ytop = a['bbox'][1] + 0.5 * med_bh
            x_top = G.pitch_from_step(G.classify(im, a['x'], ytop, v['staff_centers']))
            if x_top != b['X']:
                b['X'] = x_top
                b['flags'].append('tall_box_top_anchor')
        if b['_in_staff']:
            if len(set(vals)) > 1:
                b['flags'].append('vote_split')
            if collections.Counter(vals).most_common(1)[0][1] < 2:
                b['flags'].append('no_majority')
            if b['X'] != b['S']:
                b['flags'].append('grid_conflict')
        else:
            # Outside-staff pitch is intentionally S (ledger grid), so a
            # disagreement with the linear votes is only diagnostic.  When
            # S is opposed by EVERY linear vote it is a rare, useful review
            # signal in this fixed pilot (5 candidates total).
            if vals:
                maj0 = collections.Counter(vals).most_common(1)[0][0]
                if maj0 != b['X']:
                    b['flags'].append('outside_vote_conflict')
                if all(v != b['X'] for v in vals):
                    b['flags'].append('grid_against_all')
        if b.get('T') is None:
            b['flags'].append('no_evidence_pos')
        bw = b['bbox'][2] - b['bbox'][0]
        bh = b['bbox'][3] - b['bbox'][1]
        if b.get('cls') not in ('note_half', 'note_whole') and bh > 0 and bw / bh > 1.8:
            b['flags'].append('wide_box')
        b['pre_accidental_pitch'] = b['X']
        arr.append(b)
        stats['kept_base'] += 1

    for a in hi:
        if any(abs(a['x'] - b['x']) <= 9 and abs(a['y'] - b['y']) <= 10 for b in arr):
            stats['hi_deduped'] += 1
            continue
        b = dict(a)
        b['X'] = b['S']
        b['_src'] = 'hi'
        b['pre_accidental_pitch'] = b['X']
        bw = b['bbox'][2] - b['bbox'][0]
        bh = b['bbox'][3] - b['bbox'][1]
        if b.get('cls') not in ('note_half', 'note_whole') and bh > 0 and bw / bh > 1.8:
            b['flags'].append('wide_box')
        arr.append(b)
        stats['kept_hi'] += 1

    for a in morph:
        if (a.get('flat_row_frac', 0.0) >= 0.35
                and a.get('rectangularity', 0.0) >= 0.95):
            # Flat-sided, near-rectangular thick stub: a horizontal beam or
            # similar solid bar, not an elliptical pitched notehead.  Applies
            # only to the optional morph fallback; base/hi detections are
            # untouched.
            stats['morph_beam_stub_rejected'] += 1
            continue
        ok = (
            a['x'] >= 120 and 13 <= a['h'] <= 20 and a['w'] <= 34
            and a['fill'] >= 0.62 and a['area'] >= 200 and a['w'] / a['h'] <= 2.2
            and (a['y'] < top - 0.4 * sp or a['y'] > bot + 0.4 * sp)
        )
        if not ok:
            stats['morph_gate_reject'] += 1
            continue
        if any(abs(a['x'] - b['x']) <= 9 and abs(a['y'] - b['y']) <= 10 for b in arr):
            stats['morph_deduped'] += 1
            continue
        b = dict(a)
        b['X'] = b['S']
        b['_src'] = 'morph'
        b['flags'] = ['morph_only', 'low_conf']
        b['pre_accidental_pitch'] = b['X']
        arr.append(b)
        stats['kept_morph'] += 1

    # The detector sometimes labels a real notehead as the tuplet '3'.
    # Only recover an UNCOVERED tuplet_3 box (high confidence, exact
    # note-like geometry, solid ink and wide mid-band). On the pilot every
    # such box is a real missed note and no existing candidate is nearby.
    for x in raw:
        if x['cls'] != 'tuplet_3' or x['conf'] < 0.5:
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        bw, bh = x1 - x0, y1 - y0
        if not (st - 5 * sp <= cy <= sb + 4.5 * sp and x0 >= 90):
            continue
        if not (18.0 <= bw <= 32.0 and 12.0 <= bh <= 21.0 and bh > 0 and 1.0 <= bw / bh <= 1.9):
            continue
        if any(abs(cx - a['x']) <= 9 and abs(cy - a['y']) <= 10 for a in arr):
            continue
        ix0, ix1 = max(0, int(round(x0))), min(im.shape[1], int(round(x1)))
        iy0, iy1 = max(0, int(round(y0))), min(im.shape[0], int(round(y1)))
        fill = float((im[iy0:iy1, ix0:ix1] < 150).mean()) if ix1 > ix0 and iy1 > iy0 else 0.0
        mw = mid_width(im, {'x': cx, 'y': cy, 'bbox': [x0, y0, x1, y1]})
        if fill < 0.50 or mw < 0.65 * sp:
            continue
        xp = G.pitch_from_step(G.classify(im, cx, cy, v['staff_centers']))
        b = {
            'x': float(cx), 'y': float(cy), 'S': xp, 'X': xp,
            'conf': x['conf'], 'cls': x['cls'], 'src': 'base', 'id': x.get('id', -1),
            'bbox': [x0, y0, x1, y1], 'fill': round(fill, 3), 'mid': mw,
            'flags': ['tuplet_class_recovered', 'low_conf'] if x['conf'] < 0.6 else ['tuplet_class_recovered'],
            '_src': 'tuplet3_recovered', '_in_staff': not (cy < top - sp * 0.5 or cy > bot + sp * 0.5),
            'pre_accidental_pitch': xp,
        }
        arr.append(b)
        stats['kept_tuplet3_recovered'] += 1

    # v7: recover an uncovered low-confidence rest_half box when it is a
    # compact filled block in the note region.  The detector is unsure of the
    # rest class (conf 0.10-0.30); true half-rest detections on the pilot are
    # high-confidence.  The recovered candidate is explicitly review-flagged.
    for x in raw:
        if x['cls'] != 'rest_half' or not (0.10 <= x['conf'] < 0.30):
            continue
        x0, y0, x1, y1 = x['xyxy']
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        bw, bh = x1 - x0, y1 - y0
        if not (15.0 <= bw <= 20.0 and 9.5 <= bh <= 13.5 and 1.25 <= bw / bh <= 1.8):
            continue
        if not (st - 8 * sp <= cy <= sb + 1.2 * sp and cx >= 90):
            continue
        if any(abs(cx - a['x']) <= 9 and abs(cy - a['y']) <= 10 for a in arr):
            continue
        ix0, ix1 = max(0, int(round(x0))), min(im.shape[1], int(round(x1)))
        iy0, iy1 = max(0, int(round(y0))), min(im.shape[0], int(round(y1)))
        fill = float((im[iy0:iy1, ix0:ix1] < 128).mean()) if ix1 > ix0 and iy1 > iy0 else 0.0
        if fill < 0.70:
            continue
        xp = G.pitch_from_step(G.classify(im, cx, cy, v['staff_centers']))
        b = {
            'x': float(cx), 'y': float(cy), 'S': xp, 'X': xp,
            'conf': x['conf'], 'cls': x['cls'], 'src': 'base', 'id': -1,
            'bbox': [x0, y0, x1, y1], 'fill': round(fill, 3),
            'flags': ['rest_reclassified_note', 'low_conf'],
            '_src': 'rest_half_recovered',
            '_in_staff': not (cy < top - sp * 0.5 or cy > bot + sp * 0.5),
            'pre_accidental_pitch': xp,
        }
        arr.append(b)
        stats['kept_rest_half_recovered'] += 1

    # v6: remove the small printed rectangular blocks that survive duplicate
    # suppression.  They are not ordinary filled noteheads and lose no real
    # candidate on the fixed pilot under this narrow shape gate.
    before_block = len(arr)
    arr = [a for a in arr if not intermediate_block_shape(im, a)]
    if len(arr) < before_block:
        stats['block_intermediate_rejected'] += before_block - len(arr)

    # v9 notation-state binding: staff key signature supplies the default
    # alteration; sharp/flat/natural signs in a measure replace it for later
    # notes at the same letter+octave until the next bar line.
    key_map, key_cls, ac, bars = detect_notation_state(raw, st, sb, sp, im)
    state_counts = collections.Counter()
    if key_cls:
        state_counts['key_signature'] += 1

    # Bind each accidental to the next note it actually sits beside.  The
    # sharp/natural glyph centre equals the note centre, but a flat's box is
    # taller above the note, so deriving the target letter from the box centre
    # mislabels flats.  Attachment by relative geometry avoids that bias and
    # works for all three glyph shapes.
    attached = []
    for e in ac:
        end = min([bx for bx in bars if bx > e['x'] + 2], default=1e9)
        cand = [a for a in arr if e['x'] + 0.5 < a['x'] < end
                and a['x'] - e['x'] <= 5 * sp and abs(a['y'] - e['y']) <= 0.9 * sp]
        if not cand:
            continue
        first_x = min(a['x'] for a in cand)
        at_first = [a for a in cand if a['x'] <= first_x + 1.0]
        target_note = min(at_first, key=lambda a: abs(a['y'] - e['y']))
        mt = re.match(r'^([A-G])([#b]?)(-?\d+)$', target_note['X'])
        if not mt:
            continue
        attached.append(dict(e, target=mt.group(1) + mt.group(3), end=end,
                             attached_to=round(float(target_note['x']), 1)))

    for a in arr:
        m = re.match(r'^([A-G])([#b]?)(-?\d+)$', a['X'])
        if not m:
            continue
        letter, _, octv = m.groups()
        target = letter + octv
        cand = [e for e in attached if e['target'] == target
                and e['x'] < a['x'] - 0.5 and a['x'] < e['end']]
        if cand:
            ev = max(cand, key=lambda e: e['x'])
            alt = {'sharp': '#', 'flat': 'b', 'natural': ''}[ev['kind']]
            a['X'] = letter + alt + octv
            a['flags'].append('accidental_applied')
            if ev['kind'] == 'natural':
                a['flags'].append('accidental_natural_cancelled')
            if ev['conf'] < 0.8:
                a['flags'].append('accidental_low_conf')
            state_counts['local_' + ev['kind']] += 1
        elif letter in key_map:
            a['X'] = letter + key_map[letter] + octv
            a['flags'].append('key_signature_applied')
            state_counts['key_signature_applied'] += 1
    stats.update(state_counts)

    seq = group_seq_items(arr, 'X', sp)
    t_fin = time.perf_counter() - t0
    return seq, stats, t_fin


def extract_letter_oct(p):
    m = re.match(r'^([A-G])([#b]?)(-?\d+)$', p)
    return (m.group(1) + m.group(3)) if m else p


def serialize_candidate(it, pn, s, idx):
    x0, y0, x1, y1 = it['bbox']
    return {
        'index': idx, 'page': pn, 'system': s,
        'pitch': it['X'], 'pre_accidental_pitch': it.get('pre_accidental_pitch', it['X']),
        'source': it['_src'],
        'x': round(float(it['x']), 1), 'y': round(float(it['y']), 1),
        'bbox': [round(float(v), 1) for v in (x0, y0, x1, y1)],
        'det_conf': it.get('conf'),
        'votes': {k: it.get(k) for k in ('S', 'G', 'A', 'R', 'T', 'C')},
        'in_staff': it.get('_in_staff'),
        'group': it.get('group'), 'in_group_index': it.get('in_group_index'),
        'group_size': it.get('group_size'),
        'flags': sorted(set(it.get('flags', []))),
        'review': bool(set(it.get('flags', [])) & REVIEW_FLAGS),
    }


def _median(vals):
    return round(statistics.median(vals), 3) if vals else None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', type=Path, default=HERE / 'artifacts', help='JSON outputs (pages/, predictions.json, summary.json, timing.json)')
    ap.add_argument('--raw-dir', type=Path, default=DEFAULT_RAW, help='raw detection working directory (raw-adaptive/, raw-hi/, detect_timing.json)')
    ap.add_argument('--systems', type=Path, default=DEFAULT_SYSTEMS)
    ap.add_argument('--truth', type=Path, default=DEFAULT_TRUTH)
    ap.add_argument('--copisteria', type=Path, default=DEFAULT_COPISTERIA)
    ap.add_argument('--pages', default='1-15')
    ap.add_argument('--skip-detect', action='store_true', help='reuse raw-adaptive/raw-hi in --raw-dir (detection timing read from detect_timing.json)')
    args = ap.parse_args()

    pages_wanted = parse_pages(args.pages)
    args.out.mkdir(parents=True, exist_ok=True)
    (args.out / 'pages').mkdir(exist_ok=True)
    raw_a_dir = args.raw_dir / 'raw-adaptive'
    raw_h_dir = args.raw_dir / 'raw-hi'
    raw_a_dir.mkdir(parents=True, exist_ok=True)
    raw_h_dir.mkdir(parents=True, exist_ok=True)

    sys.path.insert(0, str(args.copisteria / 'src'))
    from copisteria import front as front_mod
    from copisteria.detect import Detector, imgsz_for
    from copisteria.paths import EVIDENCE
    from copisteria.read import load_model, read as read_fn

    meta = json.load(open(args.systems / 'meta.json'))
    truth = json.load(open(args.truth)) if args.truth and args.truth.exists() else None
    truth_sha = hashlib.sha256(args.truth.read_bytes()).hexdigest() if truth is not None else None

    # One-time model startup; recorded separately from per-page steady-state timing.
    det = None
    detector_load_s = 0.0
    warmup_s = 0.0
    old_detect_timing = {}
    if not args.skip_detect:
        t = time.perf_counter()
        det = Detector()
        detector_load_s = time.perf_counter() - t
        im0 = Image.open(args.systems / 'page-01-sys1.png')
        a0, s0 = det.prepare(im0, 1024)
        t = time.perf_counter()
        _ = det.run_array(a0, s0, conf=0.02)
        warmup_s = time.perf_counter() - t
    else:
        tp = args.raw_dir / 'detect_timing.json'
        if tp.exists():
            old_detect_timing = json.load(open(tp))

    t = time.perf_counter()
    model = load_model(EVIDENCE)
    evidence_load_s = time.perf_counter() - t

    raw_counts = collections.Counter()
    stats_total = collections.Counter()
    all_pages = {}
    page_results = {}
    timing_pages = {}
    detect_timing_out = {'model_load_seconds': round(detector_load_s, 3), 'warmup_seconds': round(warmup_s, 3), 'pages': {}}
    raw_detections_by_sys = {}

    for pn in pages_wanted:
        page_t0 = time.perf_counter()
        page_items = []
        detect_s = 0.0
        read_s = 0.0
        features_s = 0.0
        finalize_s = 0.0
        systems_rows = []
        for sx in meta[str(pn)]:
            s = sx['sys']
            name = f'page-{pn:02d}-sys{s}'
            png = args.systems / f'{name}.png'
            im = cv2.imread(str(png), cv2.IMREAD_GRAYSCALE)
            if im is None:
                raise RuntimeError(f'missing system image: {png}')
            st = sx['staff_top'] - sx['top']
            sb = sx['staff_bottom'] - sx['top']
            sp = (sb - st) / 4
            raw_a_path = raw_a_dir / f'{name}.json'
            raw_h_path = raw_h_dir / f'{name}.json'
            row = {'sys': s}
            if not args.skip_detect:
                im_pil = Image.open(png)
                imsz = imgsz_for(sp, max(im_pil.size))
                t = time.perf_counter()
                arr, sc = det.prepare(im_pil, imsz)
                a_dets = det.run_array(arr, sc, conf=0.05)
                t1 = time.perf_counter()
                json.dump(a_dets, open(raw_a_path, 'w'))
                arr2, sc2 = det.prepare(im_pil, 4096)
                h_dets = det.run_array(arr2, sc2, conf=0.02)
                t2 = time.perf_counter()
                json.dump(h_dets, open(raw_h_path, 'w'))
                ds = t2 - t
                detect_s += ds
                row.update({
                    'adaptive_imgsz': imsz, 'n_adaptive': len(a_dets), 'n_hi': len(h_dets),
                    'adaptive_s': round(t1 - t, 3), 'hi_s': round(t2 - t1, 3),
                    'detect_s': round(ds, 3),
                })
            else:
                old = old_detect_timing.get('pages', {}).get(str(pn), {})
                old_sys = {r.get('sys'): r for r in old.get('systems', [])}
                row.update(old_sys.get(s, {}))
            raw_a = json.load(open(raw_a_path))
            raw_h = json.load(open(raw_h_path))
            raw_detections_by_sys[(pn, s)] = raw_a
            v, tr, tf = build_system(pn, s, sx, raw_a, raw_h, im, model, read_fn, front_mod)
            seq, stats, ts = finalize_system(v, raw_a, im)
            read_s += tr
            features_s += tf
            finalize_s += ts
            stats_total.update(stats)
            raw_counts['base'] += len(v['base'])
            raw_counts['hi'] += len(v['hi'])
            raw_counts['morph'] += len(v['morph'])
            row.update({'read_s': round(tr, 3), 'features_s': round(tf, 3), 'finalize_s': round(ts, 3)})
            systems_rows.append(row)
            for it in seq:
                item = serialize_candidate(it, pn, s, len(page_items))
                page_items.append(item)

        if args.skip_detect:
            detect_s = float(old_detect_timing.get('pages', {}).get(str(pn), {}).get('seconds', 0.0))
        else:
            detect_timing_out['pages'][str(pn)] = {'seconds': round(detect_s, 3), 'systems': systems_rows}

        page_obj = {
            'page': pn, 'systems': [r['sys'] for r in systems_rows],
            'candidate_count': len(page_items),
            'review_count': sum(1 for x in page_items if x['review']),
            'candidates': page_items,
        }
        t = time.perf_counter()
        with open(args.out / 'pages' / f'page-{pn:02d}.json', 'w') as fh:
            json.dump(page_obj, fh, ensure_ascii=False, indent=2)
        serialize_s = time.perf_counter() - t
        all_pages[str(pn)] = page_obj

        solve_s = read_s + features_s + finalize_s + serialize_s
        page_wall_s = time.perf_counter() - page_t0
        timing_pages[str(pn)] = {
            'systems': len(systems_rows),
            'predicted': len(page_items), 'review_count': page_obj['review_count'],
            'detect_s': round(detect_s, 3), 'read_s': round(read_s, 3),
            'features_s': round(features_s, 3), 'finalize_s': round(finalize_s, 3),
            'serialize_s': round(serialize_s, 3), 'solve_s': round(solve_s, 3),
            'page_wall_s': round(page_wall_s, 3),
            'page_total_with_detect_s': round(page_wall_s, 3) if not args.skip_detect else round(detect_s + page_wall_s, 3),
        }
        preds = [x['pitch'] for x in page_items]
        if truth is not None:
            t = truth[str(pn)]
            m = sum(b.size for b in difflib.SequenceMatcher(None, t, preds, autojunk=False).get_matching_blocks())
            pr = {
                'truth': len(t), 'predicted': len(preds), 'matched': m,
                'recall_pct': round(m / len(t) * 100, 3),
                'precision_pct': round(m / len(preds) * 100, 3) if preds else 0.0,
            }
        else:
            pr = {'truth': None, 'predicted': len(preds), 'matched': None, 'recall_pct': None, 'precision_pct': None}
        page_results[str(pn)] = pr
        print(f'PAGE {pn:02d} pred={len(preds)} review={page_obj["review_count"]} '
              f'wall={timing_pages[str(pn)]["page_total_with_detect_s"]}s '
              f'rec={pr["recall_pct"]} prec={pr["precision_pct"]}', flush=True)

    if not args.skip_detect:
        detect_timing_out['total_seconds'] = round(sum(v['seconds'] for v in detect_timing_out['pages'].values()), 3)
        json.dump(detect_timing_out, open(args.raw_dir / 'detect_timing.json', 'w'), indent=1)

    overview = {
        'recognition_route': 'v2.3 detector-first prototype / v12 v11 core + left-stem flat glyph check',
        'scope': 'printed pitched notehead written-pitch sequence on fixed pilot or independent holdout; NOT product recognition, K1-K6, TAB, rhythm or full-field acceptance',
        'inputs': {
            'systems_path': str(args.systems),
            'truth_path': str(args.truth) if truth is not None else None,
            'truth_sha256': truth_sha,
            'truth_notes': sum(len(truth[str(p)]) for p in pages_wanted) if truth is not None else None,
            'raw_dir': str(args.raw_dir),
            'copisteria_path': str(args.copisteria),
            'mode': 'reuse_raw_detections' if args.skip_detect else 'fresh_full_page_run',
        },
        'config': {
            'detector': 'Copisteria/copista-28m; adaptive imgsz_for(meta staff_space,long_side) conf=0.05; fixed 4096 conf=0.02',
            'evidence_model': 'Copisteria evidence-2m read() on fresh adaptive detections; pos mapped via front.build Symbol.det',
            'base': 'conf>=0.10; votes G/R/T/C majority inside staff; S outside; below-staff one-sided fallback only when S_or==C; vertical range <=sb+4.5sp; non-hollow normal-aspect ink fill>=0.5; unanimous 4-vote outside override; tall merged-box top anchor',
            'highres': 'conf>=0.25, unmatched dx<=9 dy<=10; hollow conf>=0.6; filled central-band mid>=0.5*sp; borderline<0.65*sp flagged',
            'morph': 'v2 ellipse gates + staff vertical range -5sp..+4.5sp; reject flat-sided near-rectangular horizontal stubs (flat_row_frac>=0.35 and rectangularity>=0.95); always review (no detector confidence)',
            'notation_state': 'keySig_* conf>=0.5 sets key-signature alteration; accid_sharp/flat/natural conf>=0.5 and bbox height<=3.35 staff spaces replace it for same letter+octave until next barLine; sharp and flat still shape-vetted (flat needs left-band column coverage>=0.80)',
            'grouping': 'v5 union-find dx<=4 or (dx<=20 and dy<=1.5*sp and horizontal bbox overlap>0), x asc then y asc',
            'tuplet_recovery': 'uncovered tuplet_3 conf>=0.5, w18..32 h12..21, fill>=0.5 mid-width>=0.65sp -> note candidate with review flag',
            'hi_half_step': 'hi-only candidate within 0.05 step of a half-step rounding edge: use adj_center ink-cover centroid',
            'duplicate_head': 'same-system filled base boxes with horizontal overlap >=0.5 and vertical overlap >=0.35 of shorter box: keep the wider central ink band (conf tie-break)',
            'intermediate_block': 'remaining filled base boxes 16.5<=w<=19.5px, h<=14.8px, bbox ink fill>=0.70, central width/w<=0.90 and contour circularity<=0.80 are rejected',
            'rest_half_recovery': 'uncovered adaptive rest_half conf 0.10..0.30, w15..20 h9.5..13.5 aspect1.25..1.8, within note span, ink fill>=0.70 -> review-flagged note candidate',
            'review_flags': sorted(REVIEW_FLAGS),
        },
        'overall': None,
        'pages': page_results,
        'review': {
            'total_candidates': sum(p['candidate_count'] for p in all_pages.values()),
            'review_count': sum(p['review_count'] for p in all_pages.values()),
            'by_flag': {},
        },
        'raw_candidate_counts': dict(raw_counts),
        'drop_and_keep_counts': dict(stats_total),
    }
    flag_counts = collections.Counter()
    for p in all_pages.values():
        for c in p['candidates']:
            flag_counts.update(c['flags'])
    overview['review']['by_flag'] = dict(flag_counts)
    if truth is not None:
        total_t = sum(page_results[str(p)]['truth'] for p in pages_wanted)
        total_p = sum(page_results[str(p)]['predicted'] for p in pages_wanted)
        total_m = sum(page_results[str(p)]['matched'] for p in pages_wanted)
        overview['overall'] = {
            'truth': total_t, 'predicted': total_p, 'matched': total_m,
            'recall_pct': round(total_m / total_t * 100, 3),
            'precision_pct': round(total_m / total_p * 100, 3) if total_p else 0.0,
        }

    with open(args.out / 'predictions.json', 'w') as fh:
        json.dump({
            'schema': 'guitar-score.recognition.route-detector-v12.candidates/1',
            'scope': overview['scope'], 'pages': all_pages,
        }, fh, ensure_ascii=False, indent=2)
    with open(args.out / 'summary.json', 'w') as fh:
        json.dump(overview, fh, ensure_ascii=False, indent=2)
    # timing.json
    totals = [v['page_total_with_detect_s'] for v in timing_pages.values()]
    dets = [v['detect_s'] for v in timing_pages.values()]
    solves = [v['solve_s'] for v in timing_pages.values()]
    timing = {
        'scope': 'pre-cut system PNGs -> dual-scale detections -> evidence read -> v12 features/filters/state/fusion/grouping -> per-page JSON; excludes PDF rasterization/system segmentation, product IPC/UI/export and full-field decoding',
        'timing_mode': 'separate_detect_then_solve_processes_sum' if args.skip_detect else 'same_process_per_page_detect_then_solve',
        'startup': {
            'detector_load_s': round(detector_load_s, 3),
            'detector_warmup_s': round(warmup_s, 3),
            'evidence_model_load_s': round(evidence_load_s, 3),
        },
        'pages': timing_pages,
        'summary': {
            'page_total_s_min': round(min(totals), 3) if totals else None,
            'page_total_s_median': _median(totals),
            'page_total_s_max': round(max(totals), 3) if totals else None,
            'page_total_s_sum': round(sum(totals), 3),
            'detect_s_median': _median(dets),
            'detect_s_max': round(max(dets), 3) if dets else None,
            'solve_s_median': _median(solves),
            'solve_s_max': round(max(solves), 3) if solves else None,
            'pages_under_60s': sum(1 for x in totals if x < 60.0),
        },
    }
    with open(args.out / 'timing.json', 'w') as fh:
        json.dump(timing, fh, ensure_ascii=False, indent=2)
    print('OVERALL', overview['overall'], 'REVIEW', overview['review']['review_count'], '/', overview['review']['total_candidates'])
    print('TIMING', json.dumps(timing['summary']))
    print('FLAGS', json.dumps(dict(flag_counts)))


if __name__ == '__main__':
    main()
