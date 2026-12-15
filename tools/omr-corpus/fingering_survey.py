#!/usr/bin/env python3
"""T-0507 第 41 批：真实出版谱指法候选四通道抽样（可复现脚本）。

批次 20–29 用临时 shell 循环跑过 23 本出版吉他谱每本 6 页（共 138 页、300 dpi）的四通道
候选计数；当时的脚本只在 /tmp，仓库里没有可复现入口。本脚本把那次抽样固化成
`omr-corpus fingering/pima/digits` 三组命令：

  - 圈号 1–4（OmrFingeringDetector，`fingering --out`）；
  - 圈内弦号 5–6（`fingering --strings-out`）；
  - 右手未圈字母 p/i/m/a（`pima --out`）；
  - 未圈左手数字 0–4（`digits --out`）。

口径与限制：
- 候选都是纯图像启发式，**没有真值**：只能报告候选数、分布、落在多少页、每页检测耗时。
  真实页有版权，页面/TSV 不入仓库，只把汇总数字写进 docs/handoff/omr-fingering.md。
- 三个子命令各自去倾斜（OmrDeskewer）+ 版面检测（detectPageLayout），耗时是检测本身，
  不含 JVM 启动/读图；脚本另记每页墙钟时间供参考。
- `--skip-run` 复用 out 目录里已有的逐页 TSV（重算汇总时不重新识别）。

用法：
  ~/.cache/homr-venv/bin/python tools/omr-corpus/fingering_survey.py \
      --pages /tmp/fingering-survey/pages --out /tmp/fing-survey-b41
"""
import argparse
import json
import re
import statistics
import subprocess
import sys
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from gaps_real import java_env  # noqa: E402

CHANNELS = ["circled", "strings", "pima", "digits"]
STAT_RE = re.compile(r"-> (\d+) candidates(?: \(.*?\))? in (\d+) ms \(systems=(\d+)\)")


def read_rows(path: Path):
    if not path.is_file():
        return []
    lines = path.read_text(encoding="utf-8").splitlines()
    rows = []
    for line in lines:
        if not line or line.startswith("page\t"):
            continue
        rows.append(line.split("\t"))
    return rows


def run_page(args, page: Path, env):
    page_id = page.stem
    out = args.out
    record = {"page": page_id, "channels": {}}
    specs = [
        ("circled", [args.bin, "fingering", "--page", page,
                     "--out", out / "circled" / f"{page_id}.tsv",
                     "--strings-out", out / "strings" / f"{page_id}.tsv"]),
        ("pima", [args.bin, "pima", "--page", page,
                  "--out", out / "pima" / f"{page_id}.tsv"]),
        ("digits", [args.bin, "digits", "--page", page,
                    "--out", out / "digits" / f"{page_id}.tsv"]),
    ]
    for channel, cmd in specs:
        t0 = time.time()
        proc = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, env=env)
        wall_ms = int((time.time() - t0) * 1000)
        if proc.returncode != 0:
            record["channels"][channel] = {"error": proc.stderr.strip()[-500:], "wall_ms": wall_ms}
            continue
        m = STAT_RE.search(proc.stdout)
        record["channels"][channel] = {
            "reported": int(m.group(1)) if m else None,
            "ms": int(m.group(2)) if m else None,
            "systems": int(m.group(3)) if m else None,
            "wall_ms": wall_ms,
        }
    return record


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--pages", type=Path, required=True, help="页面 PNG 目录")
    ap.add_argument("--out", type=Path, required=True, help="输出目录")
    ap.add_argument("--bin", type=Path, default=None,
                    help="omr-corpus 可执行文件，默认 tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus")
    ap.add_argument("--workers", type=int, default=1, help="并发页数（每页串行跑三个子命令）")
    ap.add_argument("--skip-run", action="store_true", help="不重新识别，只汇总 out 里已有 TSV")
    ap.add_argument("--pages-filter", default="", help="逗号分隔的页名，先跑小样本时用")
    args = ap.parse_args()

    root = Path(__file__).resolve().parents[2]
    args.bin = args.bin or root / "tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus"
    if not args.skip_run and not args.bin.is_file():
        raise SystemExit(f"找不到 {args.bin}；先运行 ./gradlew :tools:omr-corpus:installDist")
    pages = sorted(p for p in args.pages.glob("*.png"))
    if args.pages_filter:
        wanted = {p.strip() for p in args.pages_filter.split(",") if p.strip()}
        pages = [p for p in pages if p.stem in wanted]
    if not pages:
        raise SystemExit(f"{args.pages} 里没有 PNG")
    for c in CHANNELS:
        (args.out / c).mkdir(parents=True, exist_ok=True)
    env = java_env(root)

    records = []
    if args.skip_run:
        for p in pages:
            rec = {"page": p.stem, "channels": {c: {} for c in CHANNELS}}
            records.append(rec)
    elif args.workers <= 1:
        for i, p in enumerate(pages):
            records.append(run_page(args, p, env))
            if (i + 1) % 10 == 0 or i + 1 == len(pages):
                print(f"{i + 1}/{len(pages)} 页", flush=True)
    else:
        with ThreadPoolExecutor(max_workers=args.workers) as pool:
            for rec in pool.map(lambda p: run_page(args, p, env), pages):
                records.append(rec)
                print(f"{len(records)}/{len(pages)} 页", flush=True)

    errors = [r for r in records if any("error" in v for v in r["channels"].values())]
    if errors:
        print(f"有 {len(errors)} 页命令失败，见 timing.json", file=sys.stderr)

    # 汇总 TSV：把逐页 TSV 拼起来（保留各文件表头一次）。
    summary = {"pages": len(pages), "channels": {}}
    for c in CHANNELS:
        header = None
        all_rows = []
        for p in pages:
            f = args.out / c / f"{p.stem}.tsv"
            rows = read_rows(f)
            if header is None:
                lines = f.read_text(encoding="utf-8").splitlines() if f.is_file() else []
                header = lines[0] if lines else None
            all_rows.extend(rows)
        if header:
            (args.out / f"all_{c}.tsv").write_text(
                header + "\n" + "".join("\t".join(r) + "\n" for r in all_rows), encoding="utf-8")
        value_counts = Counter(r[1] for r in all_rows)
        pages_with = Counter()
        for r in all_rows:
            pages_with[r[0]] += 1
        ms = [r["channels"].get(c, {}).get("ms") for r in records]
        ms = [v for v in ms if isinstance(v, int)]
        walls = [r["channels"].get(c, {}).get("wall_ms") for r in records]
        walls = [v for v in walls if isinstance(v, int)]
        summary["channels"][c] = {
            "candidates": len(all_rows),
            "pages_with_candidates": len(pages_with),
            "zero_pages": len(pages) - len(pages_with),
            "by_value": dict(sorted(value_counts.items())),
            "detect_ms": {
                "mean": round(statistics.mean(ms), 1) if ms else None,
                "median": round(statistics.median(ms), 1) if ms else None,
                "max": max(ms) if ms else None,
            },
            "wall_ms": {
                "mean": round(statistics.mean(walls), 1) if walls else None,
                "max": max(walls) if walls else None,
            },
        }
    summary["errors"] = len(errors)
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    md = ["# 真实出版谱指法候选四通道抽样", "",
          f"页面数 {len(pages)}；失败页 {len(errors)}（页面有版权，不入仓库，只留汇总）。", "",
          "| 通道 | 候选 | 有候选页 | 0 候选页 | 检测中位 ms | 检测均值 ms | 检测最大 ms | 墙钟均值 ms |",
          "|---|---:|---:|---:|---:|---:|---:|---:|"]
    names = {"circled": "圈号 1–4", "strings": "圈内弦号 5–6", "pima": "右手 p/i/m/a", "digits": "未圈 0–4"}
    for c in CHANNELS:
        ch = summary["channels"][c]
        d = ch["detect_ms"]
        md.append(f"| {names[c]} | {ch['candidates']} | {ch['pages_with_candidates']} | {ch['zero_pages']} "
                  f"| {d['median']} | {d['mean']} | {d['max']} | {ch['wall_ms']['mean']} |")
    md += ["", "各通道取值分布：", ""]
    for c in CHANNELS:
        md.append(f"- {names[c]}：{summary['channels'][c]['by_value']}")
    (args.out / "summary.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    print("\n".join(md))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
