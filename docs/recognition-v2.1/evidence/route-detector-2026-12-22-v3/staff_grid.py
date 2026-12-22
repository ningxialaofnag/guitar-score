"""Actual staff/ledger-line pitch grid (v3).

Compared with v2: a detected thin horizontal run is accepted as a staff/ledger
line only when its y coordinate agrees with the staff's linear grid. This
rejects merged notehead edges in dense runs that v2 mistook for ledger lines.
The on-line snapping tolerance is tightened from 4.0 px to 3.5 px.
"""
import numpy as np


def pitch_from_step(step):
    letters = ['E', 'F', 'G', 'A', 'B', 'C', 'D']
    return letters[step % 7] + str(4 + (step + 2) // 7)


def classify(im, cx, c, staff_centers, debug=False, require_both=True,
             tol=4.0, on_tol=3.5):
    steps = np.arange(len(staff_centers)) * 2
    A = np.vstack([np.ones(len(staff_centers)), steps]).T
    coef = np.linalg.lstsq(A, np.array(staff_centers), rcond=None)[0]
    yb, slope = coef
    sp2 = -slope
    halfw = 15
    h, w = im.shape
    rows = []
    for y in range(max(0, int(c - 17)), min(h - 1, int(c + 17) + 1)):
        l = im[y, max(0, int(cx - halfw - 12)):max(0, int(cx - halfw - 3))]
        r = im[y, min(w - 1, int(cx + halfw + 3)):min(w - 1, int(cx + halfw + 12))]
        ld = (len(l) >= 3 and (l < 150).sum() >= 2)
        rd = (len(r) >= 3 and (r < 150).sum() >= 2)
        if (ld and rd) if require_both else (ld or rd):
            rows.append(y)
    groups = []
    for y in rows:
        if groups and y - groups[-1][-1] <= 1:
            groups[-1].append(y)
        else:
            groups.append([y])
    lines = []
    for g in groups:
        L = float(np.mean(g))
        raw = (yb - L) / sp2
        even = 2 * int(round(raw / 2))
        expected = yb + slope * even
        if len(g) <= 6 and L > 0 and abs(L - expected) <= tol:
            lines.append((L, even, len(g)))
    on = None
    for L, even, th in lines:
        if abs(c - L) <= on_tol:
            if on is None or abs(c - L) < abs(c - on[0]):
                on = (L, even)
    if on is not None:
        if debug:
            return (on[1], lines)
        return on[1]
    below = [(L, s) for L, s, th in lines if L > c and 1 < (L - c) < 12]
    above = [(L, s) for L, s, th in lines if L < c and 1 < (c - L) < 12]
    if below and above:
        lo = min(below, key=lambda t: t[0] - c)[1]
        hi = min(above, key=lambda t: c - t[0])[1]
        if lo != hi and abs(lo - hi) == 2:
            if debug:
                return ((lo + hi) // 2, lines)
            return (lo + hi) // 2
    val = int(round((yb - c) / sp2))
    if debug:
        return (val, lines)
    return val
