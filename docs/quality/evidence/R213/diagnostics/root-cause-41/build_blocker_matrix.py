#!/usr/bin/env python3
"""把归档的 41 个阻塞项逐项接回模型原输出、程序中间值和严格对照结果。

只读：不改 final-draft、truth、校验器或调用记录。生成 blocker-41.json / .tsv。
"""
from __future__ import annotations

import csv
import json
import sys
from collections import Counter
from fractions import Fraction
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[5]
P01 = HERE.parents[1] / "runs" / "p01"
TRUTH = HERE.parents[1] / "truth" / "truth-r213-p01.musicxml"
sys.path.insert(0, str(REPO / "tools" / "omr-corpus"))
import strict_compare as sc  # noqa: E402


def parse_response(text: str) -> dict:
    return json.loads(text)


def pitch(e) -> str:
    if e.is_rest:
        return "R"
    alt = {-2: "bb", -1: "b", 0: "", 1: "#", 2: "##"}.get(e.alter, str(e.alter))
    return f"{e.step}{alt}{e.octave}"


def se(e) -> str:
    return f"{pitch(e)}@{e.onset}+{e.duration}" + ("(grace)" if e.grace else "")


def main() -> None:
    final = json.loads((P01 / "final-draft.json").read_text())
    calls = json.loads((P01 / "calls.json").read_text())
    truth = sc.parse_musicxml(TRUTH)
    pred = sc.parse_musicxml(P01 / "snapshots" / "05-verify_2" / "p01.musicxml")
    diag = json.loads((HERE / "diagnose_validation.json").read_text())
    U = final["uncertainties"]
    # 与 strict_compare 一致：覆盖率使用 0-based measure；逐项表里仍用 1-based 小节号。
    anchors = [(u["measure"] - 1, str(u["voice"]), Fraction(u["onset"])) for u in U]
    unique_anchors = set(anchors)

    # ---- 9 个已显示 VOICE_SHORT（来自 JShell 真实校验器/原归档）----
    saved = diag["validator_replay"]["displayed_after_distinctBy"]
    all_init = {i: parse_response(c["response_text"]) for i, c in enumerate(calls) if c["stage"] == "initial" and c.get("parsed")}
    # 每个系统 initial 一次性返回的原始 start_attributes
    sys_attrs = {c["system_index"]: parse_response(c["response_text"])["start_attributes"]
                 for c in calls if c["stage"] == "initial" and c.get("parsed")}
    sys_ranges = {1: range(1, 6), 2: range(6, 12), 3: range(12, 17), 4: range(17, 21), 5: range(21, 24), 6: range(24, 26)}
    sys_by_m = {n: s for s, rr in sys_ranges.items() for n in rr}
    # 各次复核中实际返回的 start_attributes（用于证明模型说过正确的值但 merge 丢掉）
    returns = []
    for i, c in enumerate(calls):
        if c["stage"] in {"initial", "calibrate", "final_audit", "verify"} and c.get("parsed"):
            d = parse_response(c["response_text"])
            returns.append({"call": i, "stage": c["stage"], "round": c["round"], "system": c["system_index"],
                            "start_attributes": d.get("start_attributes")})
    # 人读/机读的 V 行；与 validation.txt 的顺序一致
    V = []
    for i, r in enumerate(saved, 1):
        m, v = r["measure"], r["voice"]
        sysno = sys_by_m[m]
        if sysno == 4:
            raw_attr_calls = [3, 14, 18, 19, 25, 31]
            expected_attr = "3/4"
            raw_note = "call 3 initial 原样返回 start_attributes.time=3/4；call 14/19/25/31 校准/终审/复核、以及 call18 被 schema 拒绝的那次也返回 3/4（calls[18].parsed=false）"
        elif sysno == 5:
            raw_attr_calls = [4, 20, 28, 34]
            expected_attr = "6/8"
            raw_note = "call 4 initial 原样返回 start_attributes.time=6/8；call 20/28/34 终审/复核也返回 6/8"
        elif sysno == 6:
            raw_attr_calls = [5, 12, 23, 27, 32]
            expected_attr = "6/8（但最终几轮在错误候选 2/2 提示下改口成 3/4，长度也同为 3 个四分）"
            raw_note = "call 5 initial 原样返回 start_attributes.time=6/8；call23/27/32 在错误候选 2/2 提示下改口成 3/4；同样被丢"
        else:
            raise AssertionError(m)
        V.append({
            "id": f"V{i:02d}", "type": "VOICE_SHORT", "measure": m, "system": sysno, "voice": v,
            "onset": None, "content": r["message"],
            "saved_validation": r,
            "raw_model_evidence": raw_note,
            "raw_model_calls": raw_attr_calls,
            "program_saw": {
                "page_initial_attributes": final["initial_attributes"],
                "measure_attributes": None,
                "expected_measure_quarters": "4（Validator 按页首 2/2 算）",
                "voice_end": "3",
                "initial_model_start_attributes": sys_attrs[sysno],
            },
            "root_cause": "程序合并/继承丢失系统起点 start_attributes（3/4 或 6/8）；并非声部少音、时值不足，也非真值问题。",
        })
    assert len(V) == 9 and V[7]["voice"] == "2" and V[8]["voice"] == "2"

    # ---- 32 个 UNCERTAIN ----
    # item id -> 首个调用（0-based calls.json 下标）与分类；全部由上面时间线/严格对照复算校验
    first = {
        1: 0, 2: 9, 3: 0, 4: 9, 5: 0, 6: 0, 7: 35, 8: 0, 9: 35, 10: 21, 11: 0,
        12: 1, 13: 8, 14: 1, 15: 1, 16: 1, 17: 1, 18: 1, 19: 17, 20: 8,
        21: 1, 22: 1, 23: 17, 24: 8, 25: 1, 26: 1, 27: 22, 28: 1, 29: 2,
        30: 16, 31: 4, 32: 20,
    }
    stage_short = {"initial": "initial(初识)", "blind": "blind(独立盲读)", "calibrate": "calibrate(差异校准)",
                   "final_audit": "final_audit(终审)", "verify": "verify(复核)"}
    # calls.json 中同一 anchor 的出现；先读入所有已解析输出
    parsed = [parse_response(c["response_text"]) if c.get("parsed") else None for c in calls]
    Urows = []
    for n, u in enumerate(U, 1):
        mi = u["measure"] - 1
        vv, on = str(u["voice"]), Fraction(u["onset"])
        key = (u["measure"], vv, on)
        appearances = []
        for j, d in enumerate(parsed):
            if not d:
                continue
            if any((x.get("measure"), str(x.get("voice")), Fraction(x.get("onset"))) == key
                   for x in d.get("uncertainties", [])):
                appearances.append(j)
        assert first[n] == min(appearances), (n, first[n], appearances)
        prev_verify1 = {1: 30, 2: 26, 3: 29, 5: 28}.get(sys_by_m[u["measure"]])
        ps, tu, pu = sc.align_events(truth.measures[mi].events, pred.measures[mi].events)
        t_anchor = [t for t in truth.measures[mi].events if t.voice == vv and t.onset == on and not t.is_rest]
        p_anchor = [p for p in pred.measures[mi].events if p.voice == vv and p.onset == on and not p.is_rest]
        # 该锚点 truth 的 strict core 结果（pitch/spelling/onset/duration 等主分字段）
        truth_result = []
        for t in t_anchor:
            pair = next(((tt, pp, dd) for tt, pp, dd in ps if tt is t), None)
            if pair is None:
                truth_result.append({"truth": se(t), "status": "miss"})
            else:
                _, pp, dd = pair
                truth_result.append({"truth": se(t), "candidate": se(pp), "diff": dd,
                                     "status": "ok" if not any(k in sc.NOTE_FIELDS for k in dd) else "wrong"})
        extra_anchor = [se(p) for p in pu if p.voice == vv and p.onset == on and not p.is_rest]
        any_error = any(x["status"] != "ok" for x in truth_result) or bool(extra_anchor)
        if n == 16:
            cls = "SCHEMA_META_AS_UNCERTAIN"
            cls_zh = "提示/字段结构：印刷小节号说明被塞进阻塞式不确定项（非音符歧义）"
        elif not any_error:
            cls = "OVERCAUTIOUS_CORRECT"
            cls_zh = "模型过度保守：最终候选在该锚点与真值严格一致，却仍报不确定"
        else:
            cls = "MODEL_MISREAD"
            cls_zh = "模型读错（该锚点有错音/漏音/多音）；不确定只是把该错误暴露出来"
        Urows.append({
            "id": f"U{n:02d}", "type": "UNCERTAIN", "measure": u["measure"], "system": sys_by_m[u["measure"]],
            "voice": vv, "onset": str(on), "detail": u["detail"],
            "first_call": min(appearances), "first_stage": calls[min(appearances)]["stage"],
            "appearances": appearances,
            "present_in_verify1": (prev_verify1 in appearances) if prev_verify1 is not None else False,
            "model_original_output_evidence": f"calls[{min(appearances)}].response_text；最终原样在 calls[{max(appearances)}].response_text.uncertainties（其中 {calls[max(appearances)]['stage']} round={calls[max(appearances)]['round']}）",
            "program_saw": {
                "final_uncertainty_index": n - 1,
                "candidate_at_anchor": [se(e) for e in p_anchor],
                "final_candidate_json_pointer": f"$.measures[{mi}].events[*] (measure={u['measure']},voice={vv},onset={on})",
                "validation_issue": "UNCERTAIN (blocking=true)，直接来自本项 detail",
                "preceding_uncertainty_in_review_prompt": (
                    f"calls[{prev_verify1}].request_user 的“尚未解决的不确定”下已有同 measure/voice/onset 条目" if prev_verify1 in appearances else "上轮(verify_1)未见；本轮新出现"
                ),
            },
            "truth_at_anchor": [se(e) for e in t_anchor],
            "strict_note_at_anchor": truth_result,
            "extra_candidate_at_anchor": extra_anchor,
            "any_strict_note_error_at_anchor": any_error,
            "classification": cls, "classification_zh": cls_zh,
            "root_cause": (
                "提示/schema 把所有 free-text uncertainty 一律当阻塞项；本句只是印刷编号说明，不能靠继续读图消解。"
                if n == 16 else
                "模型逐音识别错误/过度不确定；校验器把任一 UNCERTAIN 一律设为 blocking，复核又带入上轮不确定项，模型未撤回。"
                if cls == "MODEL_MISREAD" else
                "模型已读对仍报不确定；校验器无条件 blocking，上轮同条带入复核后仍保留。"
            ),
        })
    # 修正 present_in_final_verify2：直接检查最后一次该系统的 verify round2 调用
    for row in Urows:
        cidx = max(row["appearances"])
        c = calls[cidx]
        row["present_in_final_verify2"] = c["stage"] == "verify" and c["round"] == 2 and cidx == max(row["appearances"]) and cidx in row["appearances"]
        # max(appearances) 恰为最终轮调用且该条出现在这轮；对 seq 末尾
        assert row["present_in_final_verify2"], row["id"]
        if row["classification"] == "MODEL_MISREAD":
            if row["id"] in {"U07", "U09"}:
                row["root_cause"] = (
                    "模型读错；此条只在最终 verify_2 新增，此时已达到 max_repair_rounds=2；"
                    "校验器把任一 UNCERTAIN 一律设为 blocking。"
                )
            elif row["id"] == "U02":
                row["root_cause"] = (
                    "模型读错；blind 首报、verify_1 未列、verify_2 再次出现；"
                    "校验器把任一 UNCERTAIN 一律设为 blocking。"
                )
            else:
                row["root_cause"] = (
                    "模型读错；复核提示带入 verify_1 同条不确定，模型在 verify_2 再次保留；"
                    "校验器把任一 UNCERTAIN 一律设为 blocking。"
                )

    # 程序实际看到的中间值统计
    wrongrows = [r for r in Urows if r["classification"] == "MODEL_MISREAD"]
    cleanrows = [r for r in Urows if r["classification"] == "OVERCAUTIOUS_CORRECT"]
    metarows = [r for r in Urows if r["classification"] == "SCHEMA_META_AS_UNCERTAIN"]
    assert len(wrongrows) == 28 and len(cleanrows) == 3 and len(metarows) == 1
    assert [r["id"] for r in cleanrows] == ["U04", "U13", "U30"]
    # 29 条原样/近似延续自 verify_1；U02 在 blind 出现后中途消失、verify_2 复现；U07/U09 只在 verify_2 新增。
    assert sum(r["present_in_verify1"] for r in Urows) == 29
    assert len(unique_anchors) == 31

    # 覆盖率和误差外延
    bad_truth_anchor = correct_truth_anchor = 0
    for mi in range(25):
        ps, tu, pu = sc.align_events(truth.measures[mi].events, pred.measures[mi].events)
        for t, p, d in ps:
            if t.is_rest or (mi, t.voice, t.onset) not in unique_anchors:
                continue
            if any(k in sc.NOTE_FIELDS for k in d):
                bad_truth_anchor += 1
            else:
                correct_truth_anchor += 1
        for t in tu:
            if not t.is_rest and (mi, t.voice, t.onset) in unique_anchors:
                bad_truth_anchor += 1
    # strict report 总数（按最终稿）
    report = json.loads((P01 / "snapshots" / "05-verify_2" / "strict" / "strict-report.json").read_text())
    total_bad = report["wrong_notes"] + report["miss_notes"]
    summary = {
        "displayed_blockers": 41,
        "displayed_by_type": {"VOICE_SHORT": 9, "UNCERTAIN": 32},
        "actual_validator_raw": {"VOICE_SHORT": 16, "UNCERTAIN": 32, "total": 48},
        "hidden_voice_short_by_distinctBy": 7,
        "unique_uncertainty_anchors": 31,
        "uncertainty_classification": {
            "MODEL_MISREAD": len(wrongrows), "OVERCAUTIOUS_CORRECT": len(cleanrows), "SCHEMA_META_AS_UNCERTAIN": len(metarows),
        },
        "uncertainty_first_stage": dict(Counter(calls[r["first_call"]]["stage"] for r in Urows)),
        "uncertainties_present_in_verify1": sum(r["present_in_verify1"] for r in Urows),
        "truth_pitched_at_uncertainty_anchors": bad_truth_anchor + correct_truth_anchor,
        "truth_pitched_strict_ok_at_anchors": correct_truth_anchor,
        "truth_pitched_noncorrect_at_anchors": bad_truth_anchor,
        "total_noncorrect_pitched_truth": total_bad,
        "noncorrect_pitched_outside_anchors": total_bad - bad_truth_anchor,
        "share_noncorrect_at_anchors": round(bad_truth_anchor / total_bad, 6),
        "note": "covered 仅表示 UNCERTAIN 的 (measure,voice,onset) 与错音位置同锚点，不是说 uncertainty 造成了错音。",
    }
    out = {
        "summary": summary,
        "voice_short_hidden": diag["validator_replay"]["hidden_by_distinctBy"],
        "items": V + Urows,
    }
    assert summary["truth_pitched_noncorrect_at_anchors"] == 40, summary
    assert summary["noncorrect_pitched_outside_anchors"] == 116, summary
    assert summary["uncertainties_present_in_verify1"] == 29
    (HERE / "blocker-41.json").write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n")
    with (HERE / "blocker-41.tsv").open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t")
        w.writerow(["id", "type", "system", "measure", "voice", "onset", "content_or_detail", "first_call_or_raw_calls", "classification", "root_cause"])
        for r in V:
            w.writerow([r["id"], r["type"], r["system"], r["measure"], r["voice"], "", r["content"], ",".join(map(str, r["raw_model_calls"])), r["type"], r["root_cause"]])
        for r in Urows:
            w.writerow([r["id"], r["type"], r["system"], r["measure"], r["voice"], r["onset"], r["detail"], f"{r['first_call']}:{r['first_stage']}", r["classification"], r["root_cause"]])
    print(json.dumps(summary, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
