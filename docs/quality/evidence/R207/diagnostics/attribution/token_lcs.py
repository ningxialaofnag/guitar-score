#!/usr/bin/env python3
"""R207 diagnostic: token-level LCS between official homr 1.0.0 (--gpu no, ORT 1.32 CPU)
and the Kotlin port run with original-like switches (no guitar, no skip,
--drop-duplicate-pitches). Reads only the TSV dumps committed next to this script's
parent directory. Not an accuracy acceptance metric (the strict evaluator is)."""
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OFFICIAL = ROOT / "tokens-official-cpu"
KOTLIN = ROOT / "tokens-kotlin-reference"


def load(path):
    rows = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("VOICE"):
            continue
        rows.append(tuple(line.split("\t")[:6]))
    return rows


def lcs(a, b):
    n, m = len(a), len(b)
    dp = [[0] * (m + 1) for _ in range(n + 1)]
    for i in range(n):
        ai = a[i]
        for j in range(m):
            dp[i + 1][j + 1] = dp[i][j] + 1 if ai == b[j] else max(dp[i][j + 1], dp[i + 1][j])
    return dp[n][m]


def main():
    print("page\tofficial_tokens\tkotlin_tokens\tlcs\tlcs_over_max")
    tot_o = tot_k = tot_l = 0
    for i in range(1, 11):
        o = load(OFFICIAL / f"p{i:02d}.tsv")
        k = load(KOTLIN / f"p{i:02d}.tokens.tsv")
        l = lcs(o, k)
        tot_o += len(o); tot_k += len(k); tot_l += l
        print(f"p{i:02d}\t{len(o)}\t{len(k)}\t{l}\t{l / max(len(o), len(k)):.4f}")
    print(f"total\t{tot_o}\t{tot_k}\t{tot_l}\t{tot_l / max(tot_o, tot_k):.4f}")


if __name__ == "__main__":
    main()
