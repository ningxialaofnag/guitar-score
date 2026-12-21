#!/usr/bin/env python3
"""R208 (R207 step 4) diagnostic: p02 per-staff comparison between official homr 1.0.0
(--gpu no, ORT 1.32 CPU) and the Kotlin pure reference mode (--homr-reference).

Reads the committed per-staff token dumps (diagnostics/p02-*-tokens) and, when
present, the temporary prepared-staff stage dumps under /tmp/r207-step4.
Not an acceptance metric; the strict evaluator is tools/omr-corpus/strict_compare.py."""
from pathlib import Path
import sys
import numpy as np

ROOT = Path(__file__).resolve().parent.parent
TMP = Path('/tmp/r207-step4')


def load_tokens(p):
    rows = []
    for line in p.read_text().splitlines():
        if not line.strip() or line.startswith('VOICE'):
            continue
        rows.append(tuple(line.rstrip('\n').split('\t')[:6]))
    return rows


def lcs(a, b):
    n, m = len(a), len(b)
    dp = [[0] * (m + 1) for _ in range(n + 1)]
    for i in range(n):
        for j in range(m):
            dp[i + 1][j + 1] = dp[i][j] + 1 if a[i] == b[j] else max(dp[i][j + 1], dp[i + 1][j])
    return dp[n][m]


def tokens():
    print('staff\tofficial_tokens\tkotlin_tokens\tlcs\tlcs_over_max\tidentical')
    for s in range(6):
        o = load_tokens(ROOT / 'diagnostics/p02-official-tokens' / f'p02_staff{s:02d}.tsv')
        k = load_tokens(ROOT / 'diagnostics/p02-kotlin-staff-tokens' / f's{s:02d}.tsv')
        l = lcs(o, k)
        print(f'{s}\t{len(o)}\t{len(k)}\t{l}\t{l / max(len(o), len(k)):.4f}\t{str(o == k).lower()}')


def load_stage(p):
    w, h = map(int, Path(str(p) + '.meta').read_text().split())
    return np.fromfile(str(p) + '.gray', dtype=np.uint8).reshape(h, w)


def stages():
    print('staff\tstage\tofficial_shape\tkotlin_shape\tdiff_pixels_total\tdiff_pixels_max_channel_diff\tmax_abs_diff')
    for s in range(6):
        for st in ('crop1', 'dewarped', 'crop2', 'cleaned'):
            o = load_stage(TMP / f'ostages/p02/s{s:02d}_{st}')
            k = load_stage(TMP / f'kstages/p02/s{s:02d}_{st}')
            if o.shape != k.shape:
                print(f'{s}\t{st}\t{o.shape[::-1]}\t{k.shape[::-1]}\tshape-mismatch\t-\t-')
                continue
            d = np.abs(o.astype(int) - k.astype(int))
            print(f'{s}\t{st}\t{o.shape[1]}x{o.shape[0]}\t{k.shape[1]}x{k.shape[0]}\t{int((d > 0).sum())}\t-\t{int(d.max())}')


def grids():
    def load_off(p):
        lines = p.read_text().splitlines()
        n = int(lines[0].split()[0]); out = []; i = 1
        for _ in range(n):
            grid = int(lines[i].split()[2].split('=')[1]); i += 1; pts = []
            for _ in range(grid):
                parts = lines[i].split(); i += 1
                pts.append((float(parts[1]), [float(x) for x in parts[2:-1]], float(parts[-1])))
            out.append(pts)
        return out

    def load_kt(p):
        lines = p.read_text().splitlines()
        n = int(lines[0]); out = []; i = 1
        for _ in range(n):
            grid = int(lines[i].split()[0]); i += 1; pts = []
            for _ in range(grid):
                parts = lines[i].split(); i += 1
                pts.append((float(parts[1]), [float(x) for x in parts[2:-1]], float(parts[-1])))
            out.append(pts)
        return out

    o = load_off(Path('/tmp/r207-analysis/official-staffs/p02.txt'))
    k = load_kt(Path('/tmp/r207-analysis/kotlin-staff-info/p02.txt'))
    print('staff\tofficial_grid\tkotlin_grid\tofficial_max_y_diff_px\tofficial_max_angle_diff_deg')
    for s, (a, b) in enumerate(zip(o, k)):
        mdy = mda = 0.0
        same = len(a) == len(b)
        if same:
            for pa, pb in zip(a, b):
                mdy = max(mdy, max(abs(x - y) for x, y in zip(pa[1], pb[1])))
                mda = max(mda, abs(pa[2] - pb[2]))
            print(f'{s}\t{len(a)}\t{len(b)}\t{mdy:.2f}\t{mda:.6f}')
        else:
            print(f'{s}\t{len(a)}\t{len(b)}\t(unpaired: different grid point counts)\t-')


if __name__ == '__main__':
    which = sys.argv[1] if len(sys.argv) > 1 else 'all'
    if which in ('all', 'tokens'): tokens()
    if which in ('all', 'stages') and (TMP / 'ostages/p02').is_dir(): stages()
    if which in ('all', 'grids'): grids()
