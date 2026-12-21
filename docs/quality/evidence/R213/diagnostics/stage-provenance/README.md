# R213 程序侧根因追查 · 证据包

日期：2026-12-21。配套报告：
[R213-program-root-cause.md](../../../../R213-program-root-cause.md)。

本目录只做只读回放与诊断；没有修改生产代码、校验器、门槛、真值、手册或计划。

## 产物

| 文件 | 内容 |
|---|---|
| `event-stage-matrix.tsv` | 243 个真值发声音符在 initial/blind/calibrated/final_audit/verify1/verify2 的 C/W/M 与预测签名 |
| `uncertain-outside-116.tsv` | 116 个没有落入 UNCERTAIN 锚点的最终错漏及第一出错阶段 |
| `lost-correct-10.tsv` | 初识正确、最终不正确的 10 个音 |
| `stage-provenance-summary.json` | 阶段计数、转移矩阵、R212/R213 同图分系统对照、相同请求核对 |
| `image_metrics.json` / `image_audit.py` | 18 张送模图/25 个 bbox/裁图的尺寸、保真、重叠、漏捕与邻接污染 |
| `merge_replay.json` / `merge_replay.py` | 37 次调用的接受/空转/拒收/幻改记录；与 final-draft 四项全等 |
| `prompt_diff_stats.json` | 6 次校准的 diff 行数、字符占比 |
| `prompt-probes/` | s06 两个单变量诊断调用（反指法提示、单 full 图）的请求原文/响应/思考；不是正式成绩 |
| `prompt_probe.py` | 重新发这两个诊断请求的脚本；会联网并消耗模型额度，默认不需要重跑 |
| `score_prompt_probes.py` | 用 strict_compare 同 Event/对齐口径给 s06 探针打分 |
| `r212-agent-recall.md` | 对 R212 旧子代理的读图手段回问；回忆，不是完整审计计数 |

## 只读重现

在 `guitar-score/` 下：

```bash
python3 docs/quality/evidence/R213/diagnostics/stage-provenance/build_stage_provenance.py
python3 docs/quality/evidence/R213/diagnostics/stage-provenance/merge_replay.py
python3 docs/quality/evidence/R213/diagnostics/stage-provenance/image_audit.py
python3 docs/quality/evidence/R213/diagnostics/stage-provenance/score_prompt_probes.py
```

`merge_replay.py --check-only` 已通过，确认重新生成的 JSON 与已提交版本逐字节一致。

## 关键计数

- 真值发声音符 243；最终严格正确 87。
- 不严格（错/漏）156；其中 40 落在 32 条 UNCERTAIN 的锚点内，116 在外。
- 116 的第一实际出错阶段：initial 109、calibrated 6、verify_1 1。
- strict 阶段：initial 87 → blind 8（不入稿）→ calibrated 80 → final_audit 81 → verify1 87 → verify2 87。
- 62 条被接纳的 change；0 条被 evidence/crop 形式门槛拒收；净收益 0。
- 同一 initial/blind 请求：87 vs 8。
