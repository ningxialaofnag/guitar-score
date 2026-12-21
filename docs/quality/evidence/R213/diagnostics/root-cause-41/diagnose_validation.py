#!/usr/bin/env python3
"""R213 41 个阻塞项的只读回放诊断。

不调用模型、不改校验器/真值/候选。只把已归档的 final-draft.json 和初始调用返回的
start_attributes 重放，检查 VOICE_SHORT 来自哪个中间值。运行：
  python3 docs/quality/evidence/R213/diagnostics/root-cause-41/diagnose_validation.py
"""
from __future__ import annotations

import copy
import json
from collections import Counter
from fractions import Fraction
from pathlib import Path

HERE = Path(__file__).resolve().parent
P01 = HERE.parents[1] / "runs" / "p01"
FINAL = P01 / "final-draft.json"
CALLS = P01 / "calls.json"


def parse_response(text: str) -> dict:
    """calls.json 是已解析的响应文本；这里只恢复 JSON 对象，不重新解释模型内容。"""
    return json.loads(text)


def attrs_tuple(a: dict | None) -> tuple[int, int, int, str, int, int] | None:
    if not a:
        return None
    return (
        a["key_fifths"], a["time"]["beats"], a["time"]["beat_type"],
        a["clef"]["sign"], a["clef"]["line"], a.get("clef", {}).get("octave_change", 0),
    )


def attrs_json(t: tuple[int, int, int, str, int, int]) -> dict:
    k, beats, beat_type, sign, line, octave = t
    return {"key_fifths": k, "time": {"beats": beats, "beat_type": beat_type},
            "clef": {"sign": sign, "line": line, "octave_change": octave}}


def frac(s: str | int) -> Fraction:
    return Fraction(s)


def compute_short_overflow(measures: list[dict], initial_attrs: dict, system_start_attrs: dict[int, dict]):
    """复现 Validator 的逐声部终点检查；attrs 只在 m.attributes 时改变。"""
    attrs = attrs_tuple(initial_attrs)
    rows = []
    for m in sorted(measures, key=lambda x: x["number"]):
        if m.get("attributes") is not None:
            attrs = attrs_tuple(m["attributes"])
        assert attrs is not None
        beats, beat_type = attrs[1], attrs[2]
        full = Fraction(4 * beats, beat_type)
        by_voice: dict[str, list[tuple[Fraction, Fraction]]] = {}
        for e in m["events"]:
            if e.get("grace"):
                continue
            by_voice.setdefault(str(e["voice"]), []).append((frac(e["onset"]), frac(e["duration"])))
        # 必须保留事件数组的首次声部出现顺序：validatePage 的 distinctBy 保留每组第一个 voice。
        for voice, evs in by_voice.items():
            end = max(on + dur for on, dur in evs)
            if end < full:
                rows.append({"code": "VOICE_SHORT", "measure": m["number"], "voice": voice,
                             "end": str(end), "full": str(full), "expected_attrs": attrs_json(attrs)})
            elif end > full:
                rows.append({"code": "VOICE_OVERFLOW", "measure": m["number"], "voice": voice,
                             "end": str(end), "full": str(full), "expected_attrs": attrs_json(attrs)})
    return rows


def main() -> None:
    final = json.loads(FINAL.read_text())
    calls = json.loads(CALLS.read_text())
    init = final["initial_attributes"]
    page_initial = attrs_tuple(init)
    assert page_initial == (1, 2, 2, "G", 2, -1), page_initial

    # 1) 原样重放程序实际采用的属性：所有小节都没有 attributes，因此整页都是页首 2/2。
    raw_short = compute_short_overflow(final["measures"], init, {})
    assert Counter(r["code"] for r in raw_short) == {"VOICE_SHORT": 16}, raw_short

    # 真正 validatePage() 按 (code, measure, message) 去重；message 不含 voice。
    def message(r: dict) -> str:
        return f"声部结束 {r['end']} 小于小节长度 {r['full']}（末尾缺休止/时值）"

    triples = [(r["code"], r["measure"], message(r)) for r in raw_short]
    unique = list(dict.fromkeys(triples))
    displayed = []
    for code, measure, msg in unique:
        for r in raw_short:
            if (r["code"], r["measure"], message(r)) == (code, measure, msg):
                displayed.append({"code": code, "measure": measure, "voice": r["voice"], "message": msg})
                break
    # 被吞的是同一 (code, measure, message) 键下的后续 voice；因为去重只保留首行。
    seen_keys: set[tuple] = set()
    hidden_precise = []
    for r in raw_short:
        key = (r["code"], r["measure"], message(r))
        if key in seen_keys:
            hidden_precise.append(r)
        else:
            seen_keys.add(key)
    assert len(displayed) == 9 and len(hidden_precise) == 7

    # 2) 只把模型在 initial 调用里已经原始返回的 start_attributes 放回“换拍小节起点”。
    initial_calls = [(i, c) for i, c in enumerate(calls) if c["stage"] == "initial" and c.get("parsed")]
    initial_returned = {}
    for i, c in initial_calls:
        d = parse_response(c["response_text"])
        sys_last = max(m["number"] for m in d["measures"])
        initial_returned[c["system_index"]] = {
            "call": i, "start_attributes": d["start_attributes"], "measure_start": min(m["number"] for m in d["measures"]),
            "measure_end": sys_last,
        }
    assert initial_returned[4]["start_attributes"]["time"] == {"beats": 3, "beat_type": 4}
    assert initial_returned[5]["start_attributes"]["time"] == {"beats": 6, "beat_type": 8}

    derived = copy.deepcopy(final)
    derived["diagnostic_note"] = "仅诊断反事实；不是最终稿/不改真值。把 initial 调用已返回的 start_attributes 放回系统起点。"
    applied = []
    prev = page_initial
    for sys in sorted(initial_returned):
        info = initial_returned[sys]
        cur = attrs_tuple(info["start_attributes"])
        if cur != prev:
            ms = info["measure_start"]
            m = next(x for x in derived["measures"] if x["number"] == ms)
            m["attributes"] = attrs_json(cur)
            applied.append({"system": sys, "measure": ms, "source_call": info["call"], "attributes": info["start_attributes"]})
        prev = cur
    assert [(x["measure"], x["attributes"]["time"]) for x in applied] == [
        (17, {"beats": 3, "beat_type": 4}), (21, {"beats": 6, "beat_type": 8})]

    # 用同一属性链复算：原样 16 条，回放属性 0 条。
    fixed_short = compute_short_overflow(derived["measures"], init, {})
    assert Counter(r["code"] for r in fixed_short) == {}, fixed_short

    out_json = HERE / "counterfactual-with-initial-start-attributes.json"
    out_json.write_text(json.dumps(derived, ensure_ascii=False, indent=2) + "\n")

    result = {
        "input": str(FINAL.relative_to(HERE.parents[3])),
        "code_reading_notes": [
            "LlmRecognitionEngine.mergeInitial() 只取 SystemDraft.measures，SystemDraft.startAttributes 不进入 measures",
            "LlmRecognitionEngine.mergeReviewMeasures() 只合并 measures，返回的 startAttributes 不写回",
            "LlmRecognitionEngine.startAttributesBySystem() 只读 measures[].attributes；最终稿所有 measures 都无 attributes，复核输入一直是 2/2",
            "LlmRecognitionEngine.validatePage() 用 (code, measure, message) 做 distinctBy，没有 voice",
            "ScoreValidator.validate() 15/16 项名为 blocking；任何 uncertainties 均加 UNCERTAIN",
        ],
        "validator_replay": {
            "actual_validator_expected": "下载后可由 jshell 调用 ScoreValidator；(见 README) 实际 48 条，16 VOICE_SHORT + 32 UNCERTAIN",
            "actual_saved_page_issues": len(final.get("validation_issues", [])),
            "actual_saved_uncertainties": len(final.get("uncertainties", [])),
            "raw_short_overflow_replayed": raw_short,
            "raw_short_overflow_counts": dict(Counter(x["code"] for x in raw_short)),
            "displayed_after_distinctBy": displayed,
            "displayed_count": len(displayed),
            "hidden_by_distinctBy": hidden_precise,
            "hidden_count": len(hidden_precise),
        },
        "model_initial_start_attributes": initial_returned,
        "diagnostic_counterfactual": {
            "only_applied": applied,
            "raw_short_overflow_after": fixed_short,
            "raw_short_overflow_count_after": len(fixed_short),
            "uncertainty_count_unchanged": len(final["uncertainties"]),
            "saved_validation_issues_unchanged": len(final["validation_issues"]),
        },
    }
    (HERE / "diagnose_validation.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({k: result[k] for k in ("validator_replay", "diagnostic_counterfactual")}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
