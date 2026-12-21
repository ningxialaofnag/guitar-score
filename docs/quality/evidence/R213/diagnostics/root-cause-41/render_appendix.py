#!/usr/bin/env python3
"""从 blocker-41.json 渲染逐项附录；不改任何被测数据。"""
from __future__ import annotations

import json
from pathlib import Path

HERE = Path(__file__).resolve().parent


def main() -> None:
    d = json.loads((HERE / "blocker-41.json").read_text())
    L = []
    L += ["# R213 41 个阻塞项逐项证据附录", "",
          "编号与 [R213-root-cause.md](../../../../R213-root-cause.md) 及 `blocker-41.json/.tsv` 一致。",
          "调用编号是 `calls.json` 的 0-based `call_index`；`calls[n].response_text` 是端点返回的原文。",
          "`真值` 栏只用于诊断对照，未改写；`候选` 栏是最终阻断稿在该锚点送进校验器的实际值。", ""]
    L += ["## 一、显示出来的 9 个 VOICE_SHORT", ""]
    for r in [x for x in d["items"] if x["type"] == "VOICE_SHORT"]:
        L += [f"### {r['id']} · 系统{r['system']} / m{r['measure']} / v{r['voice']}", "",
              f"- **阻塞原文**：`{r['content']}`（来自 `validation.txt`）。",
              f"- **模型原输出证据**：{r['raw_model_evidence']}。",
              f"- **初识模型的 `start_attributes.time`**：`{r['program_saw']['initial_model_start_attributes']['time']}`。",
              f"- **程序当时采用的值**：最终稿 `measures[m{r['measure']}].attributes = null`；校验器整页按页首 `{r['program_saw']['page_initial_attributes']['time']}` 得小节长 4 个四分；该声部实际最后终点是 {r['program_saw']['voice_end']}。",
              f"- **根因**：{r['root_cause']}", ""]
    L += ["## 二、32 个 UNCERTAIN 逐项", ""]
    for r in [x for x in d["items"] if x["type"] == "UNCERTAIN"]:
        L += [f"### {r['id']} · 系统{r['system']} / m{r['measure']} / v{r['voice']} / onset={r['onset']}", "",
              f"- **阻塞内容（模型最终原话）**：{r['detail']}",
              f"- **出现轨迹**：首次在 `calls[{r['first_call']}]`（{r['first_stage']}）；在 calls `{r['appearances']}` 出现；上轮 verify_1 出现={r['present_in_verify1']}。",
              f"- **模型原始输出**：{r['model_original_output_evidence']}。",
              f"- **最终候选（同锚点）**：`{r['program_saw']['candidate_at_anchor']}`；**真值（同锚点）**：`{r['truth_at_anchor']}`；候选额外项：`{r['extra_candidate_at_anchor']}`。",
              f"- **严格对照结果**：{r['strict_note_at_anchor']}。",
              f"- **归类**：`{r['classification']}` — {r['classification_zh']}。",
              f"- **根因说明**：{r['root_cause']}",
              f"- **程序输入/中间值**：最终稿 `uncertainties[{r['program_saw']['final_uncertainty_index']}]` 原样进入 `final-draft.json`；{r['program_saw']['preceding_uncertainty_in_review_prompt']}；复核提示的“尚未解决的不确定”与候选 JSON 同时提供；`ScoreValidator.validate` 把此条直接变成 `UNCERTAIN blocking=true`。", ""]
    (HERE / "blocker-41-appendix.md").write_text("\n".join(L) + "\n")
    print("wrote blocker-41-appendix.md", len(L), "lines")


if __name__ == "__main__":
    main()
