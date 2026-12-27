#!/usr/bin/env python3
"""T-0008 20 页口径汇总：10 页清晰（OSMD）+ 10 页真实老扫描。

输入是 compare.py 写出的 report.json：
  - 清晰 10 页：`--clear <osmd corpus>/report-.../report.json` 里的 `clear` 集
  - 真实老扫描 10 页：`--real /tmp/omr-public-real/report/report.json` 里的 `real` 集
（真实 10 页 = public_real.py 的 7 页 CC0 + collabscore_real.py --append 的 3 页）

只做合并与格式化，不重新识别。两个子集从不同音源/制谱来源来，页级统计不能简单
从子集 F1 求平均；这里按音符、小节、时值分别累加 TP/FP/FN 等原始计数后重算。
"""
import argparse
import json
from pathlib import Path

FIELDS = (
    "truth_notes", "omr_notes", "tp", "fp", "fn",
    "measure_total", "measure_ok", "duration_checked", "duration_known", "duration_ok",
    "aligned_tp", "skipped_truth_measures", "skipped_omr_measures",
)


def aggregate(parts):
    agg = {k: 0 for k in FIELDS}
    for part in parts:
        for key in FIELDS:
            agg[key] += part.get(key, 0)
    truth, omr, tp = agg["truth_notes"], agg["omr_notes"], agg["tp"]
    precision = tp / omr if omr else 0.0
    recall = tp / truth if truth else 0.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    aligned_tp = agg["aligned_tp"]
    aligned_precision = aligned_tp / omr if omr else 0.0
    aligned_recall = aligned_tp / truth if truth else 0.0
    aligned_f1 = (
        2 * aligned_precision * aligned_recall / (aligned_precision + aligned_recall)
        if aligned_precision + aligned_recall else 0.0
    )
    return {
        **agg,
        "precision": precision,
        "recall": recall,
        "f1": f1,
        "aligned_f1": aligned_f1,
        "measure_accuracy": agg["measure_ok"] / agg["measure_total"] if agg["measure_total"] else 0.0,
        "duration_accuracy_on_matched": (
            agg["duration_ok"] / agg["duration_checked"] if agg["duration_checked"] else 0.0
        ),
        "duration_known_rate": agg["duration_known"] / omr if omr else 0.0,
    }


def row(label, pages, agg):
    return (
        f"| {label} | {pages} | {agg['truth_notes']} | {agg['omr_notes']} | {agg['tp']} | "
        f"{agg['precision']:.3f} | {agg['recall']:.3f} | {agg['f1']:.3f} | {agg['aligned_f1']:.3f} | "
        f"{agg['measure_ok']}/{agg['measure_total']} | {agg['duration_ok']}/{agg['duration_checked']} |"
    )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--clear", type=Path, required=True)
    parser.add_argument("--real", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    clear_report = json.loads(args.clear.read_text(encoding="utf-8"))
    real_report = json.loads(args.real.read_text(encoding="utf-8"))
    clear = clear_report["clear"]
    real = real_report["real"]
    clear_pages = sum(1 for page in clear_report.get("pages", []) if page.get("set") == "clear")
    real_pages = sum(1 for page in real_report.get("pages", []) if page.get("set") == "real")
    both = aggregate([clear, real])

    lines = [
        "# T-0008 20 页准确率初值",
        "",
        "| 子集 | 页数 | 真值音符 | OMR 音符 | 命中 | 精确率 | 召回率 | F1 | 对齐 F1 | 小节对/总 | 时值对/命中 |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|---|---:|",
        row("清晰印刷谱（OSMD）", clear_pages, clear),
        row("真实老扫描（CC0 7 页 + CollabScore 3 页）", real_pages, real),
        row("**合计**", clear_pages + real_pages, both),
        "",
        "口径：严格按 `(小节号, 发声音高)` 多重集匹配；对齐 F1 允许 DP 跳过缺失/多出的小节。",
        "时值为命中配对音符中 quarterBeats 差 ≤0.25 拍的比例。",
        "",
    ]
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text("\n".join(lines), encoding="utf-8")
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
