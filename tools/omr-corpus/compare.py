#!/usr/bin/env python3
"""T-0008 20 页准确率对比：真值 TSV vs omr-corpus recognize 输出 TSV。

口径（写进 docs/handoff/omr-corpus.md）：
- 音符级：按 (小节号, 发声音高 MIDI) 做多重集贪心匹配；precision = 命中 / OMR 音符数，
  recall = 命中 / 真值音符数，F1 取调和平均。OMR 里小节号或音高为 -1 的音符算未命中。
- 小节级：真值每个小节（含只有休止符的小节）的音高多重集与 OMR 同一小节完全相同才算对。
  OMR 小节号跳号时缺的小节按空集处理。
- 时值级：只对音符级命中的配对比较时值。OMR TSV 带精确 quarterBeats 列时按 0.25 拍容差比较；
  旧 TSV 没有该列时退回 WHOLE/HALF/QUARTER 映射，EIGHTH_OR_SHORTER/UNKNOWN 为不可判。
  报告「命中里时值也对的比例」与「OMR 可判时值比例」。
- voice/onset 不参与匹配（OMR 当前不产出 voice / 精确 onset）。
- 小节对齐：严格 F1 按绝对小节号匹配；另用 DP 对齐小节序列（允许跳过额外/缺失小节），
  给出「对齐后 F1」与漏/多小节数。它只用于把「音符识别」和「小节结构错误」分开看，
  不替代严格指标；小节结构仍以「小节对/总」为准。

用法：
  compare.py --corpus /tmp/omr-corpus/corpus --truth /tmp/omr-corpus/truth \
      --omr /tmp/omr-corpus/omr --out /tmp/omr-corpus/report
"""
import argparse
import json
from collections import Counter
from pathlib import Path

VALUE_BEATS = {"WHOLE": 4.0, "HALF": 2.0, "QUARTER": 1.0}


def read_truth(path: Path):
    notes = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#") or line.startswith("measure_index"):
            continue
        cols = line.split("\t")
        measure = int(cols[0])
        midi = int(cols[5])
        beats = float(cols[4])
        notes.append({"measure": measure, "midi": midi, "beats": beats})
    return notes


def read_omr(path: Path):
    page = None
    notes = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line:
            continue
        cols = line.split("\t")
        if cols[0] == "PAGE":
            page = {
                "id": cols[1],
                "width": int(cols[2]),
                "height": int(cols[3]),
                "elapsed_ms": int(cols[4]),
                "notation_systems": int(cols[5]),
                "tab_systems": int(cols[6]),
                "notes_reported": int(cols[7]),
                "barlines": int(cols[8]),
                "skew_applied": cols[11],
                "skew_angle": float(cols[12]),
                "warnings": cols[13],
                "clef_reading": cols[14],
                "rhythm_counts": cols[15],
                "symbol_counts": cols[16],
                "rest_counts": cols[17],
            }
        elif cols[0] == "NOTE" and cols[1] != "page":
            beats = None
            if len(cols) > 10 and cols[10] != "":
                try:
                    beats = float(cols[10])
                except ValueError:
                    beats = None
            notes.append({
                "measure": int(cols[3]),
                "midi": int(cols[4]),
                "step": cols[5],
                "octave": int(cols[6]),
                "rhythm": cols[8],
                "system": int(cols[9]),
                "beats": beats,
            })
    return page, notes


def score_page(truth, omr):
    # 音符级：按 (小节, midi) 多重集贪心匹配
    truth_pairs = [(n["measure"], n["midi"]) for n in truth]
    omr_pairs = [(n["measure"], n["midi"]) for n in omr if n["measure"] >= 0 and n["midi"] >= 0]
    truth_count = Counter(truth_pairs)
    omr_count = Counter(omr_pairs)
    tp = sum(min(truth_count[k], omr_count[k]) for k in truth_count)
    fp = len(omr) - tp  # 含音高/小节为 -1 的
    fn = len(truth) - tp
    precision = tp / len(omr) if omr else 0.0
    recall = tp / len(truth) if truth else 0.0
    f1 = 2 * precision * recall / (precision + recall) if (precision + recall) else 0.0

    # 小节级：真值 0..max_measure（含休止符小节）逐小节完全相等
    truth_measures = sorted({n["measure"] for n in truth})
    max_measure = max(truth_measures) if truth_measures else -1
    omr_by_measure = {}
    for n in omr:
        omr_by_measure.setdefault(n["measure"], []).append(n["midi"])
    truth_by_measure = {}
    for n in truth:
        truth_by_measure.setdefault(n["measure"], []).append(n["midi"])
    measure_total = 0
    measure_ok = 0
    for m in range(0, max_measure + 1):
        measure_total += 1
        if Counter(truth_by_measure.get(m, [])) == Counter(omr_by_measure.get(m, [])):
            measure_ok += 1

    # 小节对齐：DP 允许跳过缺失/多出的小节，避免一个错位小节把后面所有音符判错。
    aligned = align_note_matches(truth_by_measure, omr_by_measure)

    # 时值级：按 (小节, midi) 排序后逐对比较。新 TSV 有精确 quarterBeats；
    # 旧 TSV 没有时退回整拍 rhythm 字符串。
    remaining = {}
    for m in omr:
        remaining.setdefault((m["measure"], m["midi"]), []).append(m)
    # 「时值可判率」看 OMR 自己产出的全部音符，而不是只看严格命中的那一部分。
    omr_known = sum(1 for o in omr if o["beats"] is not None or o["rhythm"] in VALUE_BEATS)
    duration_checked = 0
    duration_ok = 0
    for t in truth:
        key = (t["measure"], t["midi"])
        bucket = remaining.get(key)
        if not bucket:
            continue
        o = bucket.pop(0)
        duration_checked += 1
        if o["beats"] is not None:
            if abs(o["beats"] - t["beats"]) < 0.25:
                duration_ok += 1
        elif o["rhythm"] in VALUE_BEATS:
            if abs(VALUE_BEATS[o["rhythm"]] - t["beats"]) < 0.25:
                duration_ok += 1

    return {
        "truth_notes": len(truth),
        "omr_notes": len(omr),
        "tp": tp,
        "fp": fp,
        "fn": fn,
        "precision": precision,
        "recall": recall,
        "f1": f1,
        **aligned,
        "measure_total": measure_total,
        "measure_ok": measure_ok,
        "measure_accuracy": measure_ok / measure_total if measure_total else 0.0,
        "duration_checked": duration_checked,
        "duration_known": omr_known,
        "duration_ok": duration_ok,
        "duration_accuracy_on_matched": duration_ok / duration_checked if duration_checked else 0.0,
        "duration_known_rate": omr_known / len(omr) if omr else 0.0,
    }


def align_note_matches(truth_by_measure, omr_by_measure):
    """Maximize matched pitches over a monotone measure alignment.

    Skipping a truth or OMR measure costs one structural difference but lets later
    measures line up again. This is deliberately a second metric: the strict
    (measure, midi) F1 above remains the primary measure-aligned accuracy.
    """
    truth_count = sum(len(v) for v in truth_by_measure.values())
    omr_count = sum(len(v) for v in omr_by_measure.values())
    nt = max(truth_by_measure, default=-1) + 1
    no = max(omr_by_measure, default=-1) + 1
    dp = [[0] * (no + 1) for _ in range(nt + 1)]
    back = [[None] * (no + 1) for _ in range(nt + 1)]

    def matched(a, b):
        ca, cb = Counter(a), Counter(b)
        return sum(min(ca[k], cb[k]) for k in ca)

    for i in range(1, nt + 1):
        for j in range(1, no + 1):
            best = dp[i - 1][j]
            choice = "truth"  # skip truth measure
            if dp[i][j - 1] > best:
                best = dp[i][j - 1]
                choice = "omr"  # skip OMR measure
            pair = dp[i - 1][j - 1] + matched(
                truth_by_measure.get(i - 1, []), omr_by_measure.get(j - 1, []),
            )
            if pair > best:
                best = pair
                choice = "pair"
            dp[i][j] = best
            back[i][j] = choice

    i, j = nt, no
    skipped_truth = 0
    skipped_omr = 0
    while i > 0 or j > 0:
        if i > 0 and j > 0:
            choice = back[i][j]
        elif i > 0:
            choice = "truth"
        else:
            choice = "omr"
        if choice == "pair":
            i -= 1
            j -= 1
        elif choice == "truth":
            skipped_truth += 1
            i -= 1
        else:
            skipped_omr += 1
            j -= 1

    aligned_tp = dp[nt][no]
    precision = aligned_tp / omr_count if omr_count else 0.0
    recall = aligned_tp / truth_count if truth_count else 0.0
    f1 = 2 * precision * recall / (precision + recall) if (precision + recall) else 0.0
    return {
        "aligned_tp": aligned_tp,
        "aligned_precision": precision,
        "aligned_recall": recall,
        "aligned_f1": f1,
        "skipped_truth_measures": skipped_truth,
        "skipped_omr_measures": skipped_omr,
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", required=True)
    parser.add_argument("--truth", required=True)
    parser.add_argument("--omr", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()
    corpus = Path(args.corpus)
    truth_dir = Path(args.truth)
    omr_dir = Path(args.omr)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    manifest = []
    for line in (corpus / "manifest.tsv").read_text(encoding="utf-8").splitlines()[1:]:
        if not line:
            continue
        page_id, set_name, _src, page_path, _size = line.split("\t")
        manifest.append({"page_id": page_id, "set": set_name, "page": page_path})

    rows = []
    for item in manifest:
        page_id = item["page_id"]
        truth = read_truth(truth_dir / f"{page_id}.tsv")
        omr_file = omr_dir / f"{page_id}.tsv"
        if not omr_file.is_file():
            rows.append({"page_id": page_id, "set": item["set"], "missing": True})
            print(f"{page_id} {item['set']} 缺识别结果：{omr_file}")
            continue
        page, omr = read_omr(omr_file)
        metrics = score_page(truth, omr)
        row = {"page_id": page_id, "set": item["set"], "page": page, **metrics}
        rows.append(row)
        print(
            f"{page_id} {item['set']:7s} truth={metrics['truth_notes']:3d} omr={metrics['omr_notes']:3d} "
            f"P={metrics['precision']:.3f} R={metrics['recall']:.3f} F1={metrics['f1']:.3f} "
            f"对齐F1={metrics['aligned_f1']:.3f} "
            f"小节={metrics['measure_ok']}/{metrics['measure_total']} "
            f"时值={metrics['duration_ok']}/{metrics['duration_checked']} "
            f"谱号=[{page['clef_reading'] if page else ''}]"
        )

    def aggregate(subset):
        keys = ("truth_notes", "omr_notes", "tp", "fp", "fn", "measure_total", "measure_ok",
                "duration_checked", "duration_known", "duration_ok",
                "aligned_tp", "skipped_truth_measures", "skipped_omr_measures")
        agg = {k: 0 for k in keys}
        for r in subset:
            if r.get("missing"):
                continue
            for k in keys:
                agg[k] += r[k]
        precision = agg["tp"] / agg["omr_notes"] if agg["omr_notes"] else 0.0
        recall = agg["tp"] / agg["truth_notes"] if agg["truth_notes"] else 0.0
        f1 = 2 * precision * recall / (precision + recall) if (precision + recall) else 0.0
        aligned_precision = agg["aligned_tp"] / agg["omr_notes"] if agg["omr_notes"] else 0.0
        aligned_recall = agg["aligned_tp"] / agg["truth_notes"] if agg["truth_notes"] else 0.0
        aligned_f1 = (
            2 * aligned_precision * aligned_recall / (aligned_precision + aligned_recall)
            if (aligned_precision + aligned_recall) else 0.0
        )
        return {
            **dict(agg),
            "precision": precision,
            "recall": recall,
            "f1": f1,
            "aligned_precision": aligned_precision,
            "aligned_recall": aligned_recall,
            "aligned_f1": aligned_f1,
            "measure_accuracy": agg["measure_ok"] / agg["measure_total"] if agg["measure_total"] else 0.0,
            "duration_accuracy_on_matched": agg["duration_ok"] / agg["duration_checked"] if agg["duration_checked"] else 0.0,
            "duration_known_rate": agg["duration_known"] / agg["omr_notes"] if agg["omr_notes"] else 0.0,
        }

    set_order = []
    for r in rows:
        if r["set"] not in set_order:
            set_order.append(r["set"])
    summary = {name: aggregate([r for r in rows if r["set"] == name]) for name in set_order}
    summary["all"] = aggregate(rows)
    summary["pages"] = rows
    (out / "report.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    lines = []
    lines.append("| 页 | 集 | 真值音符 | OMR 音符 | 命中 | 精确率 | 召回率 | F1 | 对齐 F1 | 小节对/总 | 时值对/命中 | OMR 用时 |")
    lines.append("|---|---|---|---|---:|---:|---:|---:|---:|---|---|---:|")
    for r in rows:
        if r.get("missing"):
            lines.append(f"| {r['page_id']} | {r['set']} | — | — | — | — | — | — | — | — | — | — |")
            continue
        p = r["page"]
        lines.append(
            f"| {r['page_id']} | {r['set']} | {r['truth_notes']} | {r['omr_notes']} | {r['tp']} | "
            f"{r['precision']:.3f} | {r['recall']:.3f} | {r['f1']:.3f} | {r['aligned_f1']:.3f} | "
            f"{r['measure_ok']}/{r['measure_total']} | {r['duration_ok']}/{r['duration_checked']} | "
            f"{p['elapsed_ms']} ms |"
        )
    lines.append("")
    lines.append("| 汇总 | 真值音符 | OMR 音符 | 命中 | 精确率 | 召回率 | F1 | 对齐 F1 | 小节级准确率 | 命中里时值正确率 | 时值可判率 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
    labels = {"clear": "清晰", "oldbook": "老教材退化", "real": "真实老扫描"}
    order = [s for s in ("clear", "oldbook", "real") if s in summary]
    order += [s for s in set_order if s not in order]
    for name in order:
        a = summary[name]
        label = f"{labels.get(name, name)} {sum(1 for r in rows if r['set'] == name)} 页"
        lines.append(
            f"| {label} | {a['truth_notes']} | {a['omr_notes']} | {a['tp']} | {a['precision']:.3f} | "
            f"{a['recall']:.3f} | {a['f1']:.3f} | {a['aligned_f1']:.3f} | {a['measure_accuracy']:.3f} | "
            f"{a['duration_accuracy_on_matched']:.3f} | {a['duration_known_rate']:.3f} |"
        )
    a = summary["all"]
    lines.append(
        f"| 合计 {len(rows)} 页 | {a['truth_notes']} | {a['omr_notes']} | {a['tp']} | {a['precision']:.3f} | "
        f"{a['recall']:.3f} | {a['f1']:.3f} | {a['aligned_f1']:.3f} | {a['measure_accuracy']:.3f} | "
        f"{a['duration_accuracy_on_matched']:.3f} | {a['duration_known_rate']:.3f} |"
    )
    (out / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print()
    print("\n".join(lines))


if __name__ == "__main__":
    main()
