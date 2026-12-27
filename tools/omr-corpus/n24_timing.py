#!/usr/bin/env python3
"""N-24 单页人工修正耗时：把记录表 CSV 汇总成逐页三人中位数与通过判定。

判据与计时口径见 docs/handoff/t0507-external-acceptance.md §1：

- 样本 p01..p10（T-0008 清晰现代印刷谱 10 页）；
- 每页 3 位测试者各一次，取三人中位数；
- 正式 ≤180 s、内测 ≤360 s；
- 任何一行 `saved` 不是「是」、用时缺失/非正数、或该页被记录为无法保存，该页不通过。

CSV 列（可直接从 dist/n24/n24-record.csv 复制，UTF-8）：

    page,tester,seconds,elapsed_ms,errors,warns,infos,acknowledged,saved,note

用法：

    python3 tools/omr-corpus/n24_timing.py --csv dist/n24/n24-record.csv
    python3 tools/omr-corpus/n24_timing.py --csv ... --mode internal
    python3 tools/omr-corpus/n24_timing.py --csv ... --md-out n24-report.md --json-out n24-report.json

退出码：0 = 10 页齐全且全部通过；1 = 有缺页或未通过；2 = 输入/参数错误。

本工具只做算术，不验证测试是否按协议执行（那是人的事）；它会把缺行、重复行、
非正数用时和「saved=否」都列出来，不会用估计值补。
"""
from __future__ import annotations

import argparse
import csv
import json
import statistics
import sys
from pathlib import Path

PAGES = [f"p{i:02d}" for i in range(1, 11)]
COLUMNS = [
    "page", "tester", "seconds", "elapsed_ms", "errors", "warns", "infos",
    "acknowledged", "saved", "note",
]
THRESHOLDS = {"formal": 180.0, "internal": 360.0}


def read_rows(path: Path) -> list[dict[str, str]]:
    with path.open(encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)
        missing = [c for c in COLUMNS if c not in (reader.fieldnames or [])]
        if missing:
            raise ValueError(f"CSV 缺少列：{', '.join(missing)}")
        rows = []
        for line, raw in enumerate(reader, start=2):
            row = {key: (raw.get(key) or "").strip() for key in COLUMNS}
            if not any(row.values()):
                continue
            row["_line"] = line
            rows.append(row)
        return rows


def parse_seconds(row: dict[str, str]) -> float | None:
    text = row["seconds"].replace("s", "").replace("S", "").strip()
    if not text:
        return None
    try:
        value = float(text)
    except ValueError:
        return None
    return value if value > 0 else None


def saved_ok(row: dict[str, str]) -> bool:
    return row["saved"].strip().lower() in {"是", "y", "yes", "true", "1"}


def summarize(rows: list[dict[str, str]], mode: str) -> dict:
    threshold = THRESHOLDS[mode]
    by_page: dict[str, list[dict[str, str]]] = {page: [] for page in PAGES}
    extra_pages: list[str] = []
    problems: list[str] = []

    for row in rows:
        page = row["page"]
        if page not in by_page:
            extra_pages.append(f"第 {row['_line']} 行 page={page!r} 不在样本内")
            continue
        by_page[page].append(row)

    page_reports = []
    for page in PAGES:
        page_rows = by_page[page]
        testers = [r["tester"] for r in page_rows]
        notes: list[str] = []

        duplicates = sorted({t for t in testers if testers.count(t) > 1})
        if duplicates:
            notes.append("重复测试者：" + "、".join(duplicates))
        if len(page_rows) != 3 or len(set(testers)) != 3:
            notes.append(f"需要 3 位不同测试者，实际 {len(page_rows)} 行 / {len(set(testers))} 人")

        seconds_values: list[float] = []
        for row in page_rows:
            seconds = parse_seconds(row)
            if seconds is None:
                notes.append(f"第 {row['_line']} 行用时无效：{row['seconds']!r}")
            else:
                seconds_values.append(seconds)
            if not saved_ok(row):
                notes.append(f"第 {row['_line']} 行未保存成功（saved={row['saved']!r}）")
            if "无法保存" in row.get("note", ""):
                notes.append(f"第 {row['_line']} 行记录为无法保存")

        median = statistics.median(seconds_values) if seconds_values else None
        complete = (
            len(page_rows) == 3
            and len(set(testers)) == 3
            and len(seconds_values) == 3
            and all(saved_ok(r) for r in page_rows)
            and "无法保存" not in " ".join(r.get("note", "") for r in page_rows)
        )
        passed = bool(complete and median is not None and median <= threshold)
        page_reports.append({
            "page": page,
            "rows": len(page_rows),
            "testers": testers,
            "seconds": seconds_values,
            "median": median,
            "complete": complete,
            "passed": passed,
            "notes": notes,
        })

    all_seconds = [s for rep in page_reports for s in rep["seconds"]]
    worst = max(
        (rep for rep in page_reports if rep["median"] is not None),
        key=lambda rep: rep["median"],
        default=None,
    )
    missing_pages = [rep["page"] for rep in page_reports if rep["rows"] == 0]
    complete = all(rep["complete"] for rep in page_reports)
    passed = all(rep["passed"] for rep in page_reports)
    return {
        "mode": mode,
        "threshold_seconds": threshold,
        "pages": page_reports,
        "total_rows": len(rows),
        "missing_pages": missing_pages,
        "extra_pages": extra_pages,
        "overall_median": statistics.median(all_seconds) if all_seconds else None,
        "worst_page": None if worst is None else {"page": worst["page"], "median": worst["median"]},
        "complete": complete,
        "passed": passed,
        "problems": problems,
    }


def fmt_seconds(value: float | None) -> str:
    if value is None:
        return "—"
    return f"{value:.1f}s"


def render_markdown(report: dict) -> str:
    threshold = report["threshold_seconds"]
    lines = [
        f"### N-24 单页人工修正耗时（{report['mode']}，逐页阈值 {threshold:.0f}s）",
        "",
        "| 页 | 行数 | 测试者 | 用时(s) | 三人中位数 | 完整 | 通过 | 说明 |",
        "|---|---:|---|---|---:|---|---|---|",
    ]
    for rep in report["pages"]:
        lines.append(
            "| {page} | {rows} | {testers} | {seconds} | {median} | {complete} | {passed} | {notes} |".format(
                page=rep["page"],
                rows=rep["rows"],
                testers="、".join(rep["testers"]) or "—",
                seconds="、".join(fmt_seconds(s) for s in rep["seconds"]) or "—",
                median=fmt_seconds(rep["median"]),
                complete="是" if rep["complete"] else "否",
                passed="是" if rep["passed"] else "否",
                notes="；".join(rep["notes"]) or "—",
            )
        )
    lines += [
        "",
        f"- 原始行数：{report['total_rows']}；缺页：{'、'.join(report['missing_pages']) or '无'}；"
        f"样本外页：{'；'.join(report['extra_pages']) or '无'}",
        f"- 10 页总体中位数：{fmt_seconds(report['overall_median'])}",
        "- 最慢页：" + (
            "—" if report["worst_page"] is None
            else f"{report['worst_page']['page']}（三人中位数 {fmt_seconds(report['worst_page']['median'])}）"
        ),
        f"- 结论：{'10 页齐全且全部通过' if report['passed'] else '未通过或未完成（见上表）'}",
    ]
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="N-24 单页人工修正耗时汇总")
    parser.add_argument("--csv", required=True, help="记录表 CSV")
    parser.add_argument("--mode", choices=sorted(THRESHOLDS), default="formal",
                        help="formal=正式 ≤180 s（默认），internal=内测 ≤360 s")
    parser.add_argument("--md-out", help="把 Markdown 报告写到这个文件")
    parser.add_argument("--json-out", help="把结构化结果写到这个文件")
    args = parser.parse_args()

    path = Path(args.csv)
    if not path.is_file():
        print(f"找不到记录表：{path}", file=sys.stderr)
        return 2
    try:
        rows = read_rows(path)
    except (OSError, ValueError) as error:
        print(f"读取记录表失败：{error}", file=sys.stderr)
        return 2

    report = summarize(rows, args.mode)
    report["problems"] = list(report["problems"])
    report["problems"] += [f"缺页 {p}" for p in report["missing_pages"]]
    markdown = render_markdown(report)
    print(markdown)

    if args.md_out:
        Path(args.md_out).write_text(markdown + "\n", encoding="utf-8")
    if args.json_out:
        Path(args.json_out).write_text(
            json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
        )
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
