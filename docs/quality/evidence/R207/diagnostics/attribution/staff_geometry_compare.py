#!/usr/bin/env python3
"""R207 diagnostic: compare official homr 1.0.0 (CPU) staff detection grid points
with the Kotlin port, from the dumps committed in ../staff-dumps.
Official dump: homr 1.0.0 detect_staffs_in_image debug.staffs.
Kotlin dump: omr-corpus homr-kotlin --dump-staff-info (original-like flags:
--drop-duplicate-pitches, no guitar, no skip)."""
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def load_official(p):
    lines = p.read_text().splitlines()
    n = int(lines[0].split()[0]); staffs = []; i = 1
    for _ in range(n):
        grid = int(lines[i].split()[2].split("=")[1]); i += 1; pts = []
        for _ in range(grid):
            parts = lines[i].split(); i += 1
            pts.append((float(parts[1]), [float(x) for x in parts[2:-1]], float(parts[-1])))
        staffs.append(pts)
    return staffs


def load_kotlin(p):
    lines = p.read_text().splitlines()
    n = int(lines[0]); staffs = []; i = 1
    for _ in range(n):
        grid = int(lines[i].split()[0]); i += 1; pts = []
        for _ in range(grid):
            parts = lines[i].split(); i += 1
            pts.append((float(parts[1]), [float(x) for x in parts[2:-1]], float(parts[-1])))
        staffs.append(pts)
    return staffs


def main():
    print("page\tstaffs_official\tstaffs_kotlin\tgrid_counts_official\tgrid_counts_kotlin\tmax_abs_dy_px\tmax_abs_dangle_deg")
    for pg in range(1, 11):
        o = load_official(ROOT / "staff-dumps/official" / f"p{pg:02d}.txt")
        k = load_kotlin(ROOT / "staff-dumps/kotlin" / f"p{pg:02d}.txt")
        mdy = mda = 0.0
        for a, b in zip(o, k):
            if len(a) != len(b):
                continue
            for pa, pb in zip(a, b):
                if len(pa[1]) != len(pb[1]):
                    continue
                mdy = max(mdy, max(abs(x - y) for x, y in zip(pa[1], pb[1])))
                mda = max(mda, abs(pa[2] - pb[2]))
        print(f"p{pg:02d}\t{len(o)}\t{len(k)}\t{','.join(str(len(s)) for s in o)}\t"
              f"{','.join(str(len(s)) for s in k)}\t{mdy:.2f}\t{mda:.2f}")


if __name__ == "__main__":
    main()
