#!/usr/bin/env python3
"""Fixed-15-page v3 evaluation: geometry consistency + notehead shape gates.

This is an offline research-prototype evaluator. It reads the v2 candidate
cache generated from Copisteria raw detections and external systems-input
images, then applies the v3 geometry/shape filters and scores the ordered
written-pitch sequence against r218 final-notes.json.
"""
import argparse
import collections
import difflib
import glob
import hashlib
import json
import re
import sys
from pathlib import Path

import cv2
import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import staff_grid as G  # noqa: E402
from shape_filter import mid_width  # noqa: E402

DEFAULT_WORK = Path('/tmp/route-tab')
DEFAULT_SYSTEMS = Path('/Users/kevin/Documents/musvit-eval/out/systems-input')
DEFAULT_TRUTH = Path('/Users/kevin/Documents/彝族舞曲逐音终稿-r218/final-notes.json')


def extract_letter_oct(p):
    m = re.match(r'^([A-G])([#b]?)(-?\d+)$', p)
    return (m.group(1) + m.group(3)) if m else p


def detect_accidentals(systems, meta):
    out = {}
    for pn in range(1, 16):
        for sx in meta[str(pn)]:
            s = sx['sys']
            st = sx['staff_top'] - sx['top']
            sb = sx['staff_bottom'] - sx['top']
            sp = (sb - st) / 4
            files = glob.glob(str(systems / f'page-{pn:02d}-sys{s}.dets_v7_*.json'))
            raw = json.load(open(files[0]))
            accs = []
            for x in raw:
                if x['cls'] != 'accid_sharp' or x['conf'] < 0.5:
                    continue
                x0, y0, x1, y1 = x['xyxy']
                cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
                if not (st - 6 * sp <= cy <= sb + 6 * sp):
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
            out[(pn, s)] = (accs, sorted(bars))
    return out


def group_seq(arr, key, sp, large=20, vtol=1.5, small=4):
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
            dx = abs(ar[i]['x'] - ar[j]['x'])
            dy = abs(ar[i]['y'] - ar[j]['y'])
            if dx <= small or (dx <= large and dy <= vtol * sp):
                ri, rj = find(i), find(j)
                if ri != rj:
                    parent[rj] = ri
    groups = {}
    for i, a in enumerate(ar):
        groups.setdefault(find(i), []).append(a)
    ordered = sorted(groups.values(), key=lambda g: min(a['x'] for a in g))
    seq = []
    for g in ordered:
        seq += [a['p'] for a in sorted(g, key=lambda a: (a['y'], a['x']))]
    return seq


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--work', type=Path, default=DEFAULT_WORK)
    ap.add_argument('--systems', type=Path, default=DEFAULT_SYSTEMS)
    ap.add_argument('--truth', type=Path, default=DEFAULT_TRUTH)
    ap.add_argument('--out', type=Path, default=HERE / 'summary.json')
    args = ap.parse_args()

    cache_path = args.work / 'candidates.json'
    raw_c = json.load(open(cache_path))
    cache_sha = hashlib.sha256(cache_path.read_bytes()).hexdigest()
    meta = json.load(open(args.systems / 'meta.json'))
    truth = json.load(open(args.truth))
    truth_sha = hashlib.sha256(args.truth.read_bytes()).hexdigest()
    acc_by_sys = detect_accidentals(args.systems, meta)
    images = {}

    def image_for(pn, s):
        key = (pn, s)
        if key not in images:
            images[key] = cv2.imread(
                str(args.systems / f'page-{pn:02d}-sys{s}.png'),
                cv2.IMREAD_GRAYSCALE,
            )
            if images[key] is None:
                raise RuntimeError(f'missing system image: {pn}-{s}')
        return images[key]

    stats = collections.Counter()
    raw_counts = collections.Counter()
    kept_counts = collections.Counter()
    pages = {str(p): [] for p in range(1, 16)}
    keys = sorted(raw_c, key=lambda k: tuple(map(int, k.split('-'))))
    for key in keys:
        v = raw_c[key]
        pn, s = int(v['pn']), int(v['s'])
        sp = v['sp']
        top, bot = v['staff_centers'][-1], v['staff_centers'][0]
        st, sb = v['st'], v['sb']
        im = image_for(pn, s)

        base, hi = [], []
        for a in v['base']:
            raw_counts['base'] += 1
            if a['conf'] < 0.1:
                stats['base_conf_lt_010'] += 1
                continue
            b = dict(a)
            # Recompute S with v3 grid; preserve the v2 below-staff one-sided
            # fallback only when it agrees with pixel centroid C.
            sg = G.pitch_from_step(G.classify(im, b['x'], b['y'], v['staff_centers']))
            if b['y'] > sb + sp * 0.5:
                so = G.pitch_from_step(G.classify(
                    im, b['x'], b['y'], v['staff_centers'],
                    require_both=False,
                ))
                if so != sg and b['C'] == so:
                    sg = so
            b['S'] = sg
            if b.get('cls') not in ('note_half', 'note_whole'):
                if mid_width(im, b) < 0.5 * sp:
                    stats['shape_thin_base'] += 1
                    continue
            base.append(b)

        for a in v['hi']:
            raw_counts['hi'] += 1
            if a['conf'] < 0.25:
                stats['hi_conf_lt_025'] += 1
                continue
            b = dict(a)
            b['S'] = G.pitch_from_step(G.classify(im, b['x'], b['y'], v['staff_centers']))
            if b.get('cls') in ('note_half', 'note_whole'):
                if b['conf'] < 0.6:
                    stats['hollow_hi_conf_lt_060'] += 1
                    continue
            elif mid_width(im, b) < 0.5 * sp:
                stats['shape_thin_hi'] += 1
                continue
            hi.append(b)

        morph = []
        for a in v['morph']:
            raw_counts['morph'] += 1
            if not (st - 5 * sp <= a['y'] <= sb + 5 * sp):
                stats['morph_outside_5sp'] += 1
                continue
            morph.append(dict(a))

        arr = []
        for a in base:
            vals = [a.get(k) for k in ('G', 'R', 'T', 'C') if a.get(k)]
            maj = collections.Counter(vals).most_common(1)[0][0]
            b = dict(a)
            b['X'] = a['S'] if (a['y'] < top - sp * 0.5 or a['y'] > bot + sp * 0.5) else maj
            b['_src'] = 'base'
            arr.append(b)
            kept_counts['base'] += 1
        for a in hi:
            if any(abs(a['x'] - b['x']) <= 9 and abs(a['y'] - b['y']) <= 10 for b in arr):
                stats['hi_deduped'] += 1
                continue
            b = dict(a)
            b['X'] = b['S']
            b['_src'] = 'hi'
            arr.append(b)
            kept_counts['hi'] += 1
        for a in morph:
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
            arr.append(b)
            kept_counts['morph'] += 1

        # Accidental signs: same v2 high-confidence sharp binding to next barline.
        ac, bars = acc_by_sys[(pn, s)]
        for sign in ac:
            after = [x for x in bars if x > sign['x'] + 2]
            border = after[0] if after else 1e9
            target = extract_letter_oct(sign['pitch'])
            for a in arr:
                if a['x'] <= sign['x'] - 2 or a['x'] >= border:
                    continue
                nat = a['X']
                if nat.endswith('#') or nat.endswith('b'):
                    continue
                if extract_letter_oct(nat) == target:
                    a['X'] = nat[:-1] + '#' + nat[-1]

        pages[str(pn)].extend(group_seq(arr, 'X', sp))
        stats['systems'] += 1

    page_results = {}
    total_t = total_p = total_m = 0
    for pn in range(1, 16):
        t = truth[str(pn)]
        p = pages[str(pn)]
        m = sum(
            b.size for b in difflib.SequenceMatcher(None, t, p, autojunk=False).get_matching_blocks()
        )
        total_t += len(t)
        total_p += len(p)
        total_m += m
        page_results[str(pn)] = {
            'truth': len(t), 'predicted': len(p), 'matched': m,
            'recall_pct': round(m / len(t) * 100, 3),
            'precision_pct': round(m / len(p) * 100, 3),
        }
    summary = {
        'route': 'v2.3 detector-first prototype v3 (geometry consistency + shape gates)',
        'scope': 'printed pitched notehead sequence (written pitch spelling+order); not K1-K6; offline fixed-15-page research evaluation',
        'truth': {'path': str(args.truth), 'sha256': truth_sha, 'notes': total_t},
        'candidate_cache': {'path': str(cache_path), 'sha256': cache_sha},
        'config': {
            'staff_grid': 'expected-line y consistency tol=4.0 px; on-line snap on_tol=3.5 px; below-staff one-sided fallback only when S_or==C',
            'shape_filter': 'filled note_* (not half/whole): central-band contiguous ink width mid >= 0.5*sp; applied to base and hi candidates before fusion',
            'hollow_filter': 'hi note_half/note_whole only kept when conf>=0.6',
            'morph_filter': 'existing v2 size/fill/area/aspect gate plus vertical range st-5sp..sb+5sp; S retained from v2 candidate cache',
            'fusion': 'v2 unchanged: base conf>=0.1; hi conf>=0.25 unmatched dx<=9,dy<=10; morph unmatched dx<=9,dy<=10; x>=120',
            'pitch': 'v2 unchanged: staff-region majority G/R/T/C; outside staff S; sharp binding to next barline',
            'grouping': 'v2 unchanged: union-find dx<=4 or (dx<=20 and dy<=1.5*sp); groups by x then y top-down',
        },
        'overall': {
            'truth': total_t, 'predicted': total_p, 'matched': total_m,
            'recall_pct': round(total_m / total_t * 100, 3),
            'precision_pct': round(total_m / total_p * 100, 3),
        },
        'pages': page_results,
        'raw_candidate_counts': dict(raw_counts),
        'kept_candidate_counts': dict(kept_counts),
        'drop_counts': dict(stats),
    }
    args.out.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps(summary['overall'], ensure_ascii=False))
    print(json.dumps(summary['drop_counts'], ensure_ascii=False))


if __name__ == '__main__':
    main()
