# 评分口径 · 事件级 12 字段 与 标记级 checklist（并列 · 不可混读）

> 2026-12-27 文档线按 [PARALLEL-LANES-2026-12-27.md](PARALLEL-LANES-2026-12-27.md) §2.3 建立：把 [PROGRESS-PLAN.md](../PROGRESS-PLAN.md) 顶部原「两套评分口径」段独立成文，后续每段随最新评分更新。
>
> **以最新评分为准。** 下表读数是 2026-12-27 最近一次评分快照（事件级：R203 包；标记级：R228 / slice188）。两套口径的范围、分母、测量包都不同，**不可相加、不可换算、不可混读**。

## 两套口径并列

| 维度 | 事件级 · 12 字段 | 标记级 · checklist |
|---|---|---|
| 计量对象 | 识别出的事件（音符 / 休止） | 谱面印刷标记条目（18 类） |
| 范围 | R203 包（source `8449f158…ab5b24`）**63 系统** | 15 页冻结印刷标记真值（AI-CAL-001 后 932→**936 条**） |
| 分母 | **3356 事件** | **936 条** |
| 分子 | 各自已裁定字段全对的事件：55 系统 2847 事件为独立全 12 字段真值 + 8 系统 509 事件为独立节奏/声部真值 = **3356/3356** | 全字段正确（full）：**926/936（98.9316%）** |
| 字段 / 类别 | 12 字段：`measure_ordinal, kind, type, duration, dots, onset, voice, grace, tuplet, step, alter, octave` | 18 类逐类计分（见下） |
| 细分计数 | missing 0 / extra 0 / mismatch 0（均按各自已裁定字段） | identity 929/936（99.2521%）、matched 932、missing 4（other_mark 4）、incomplete 3、wrong 3、extra 0、predicted 932（R228） |
| 测量包 | source `8449f158…ab5b24`；release `d6a34ae8…6c28` | source `b09f198c…eed50`；release `da961af8…f0a0c`（slice188，R228） |
| 证据文件 | [aggregate-63-systems-visible-fields-r203.json](evidence/refinement-5-d053-2026-12-23/artifacts/final-acceptance-r203/aggregate-63-systems-visible-fields-r203.json) | [marking-score-r228.json](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice188/audit-live/marking-score-r228.json)（独立 QA 同值：[QA 副本](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice188/audit-qa/marking-score-qa-slice188-r228.json)） |
| 是否为 D-053 验收 | **否** | **否** |
| 是否为 G-A / G-B | **否。** 不是 G-A（8 系统 509 事件无独立音高真值，且不含谱面标记 / 连音线 / 奏法等），也不是 G-B | **否。** 既不是 G-A，也不是 G-B |

标记级 18 类：`accent`、`articulation`、`barline`、`clef`、`dynamic`、`expression_text`、`fingering_left`、`fingering_right`、`hairpin`、`ornament`、`other_mark`、`section_mark`、`slur`、`technique_text`、`tempo`、`tie`、`time_signature`、`tuplet`。

当前 R228 剩余缺口：missing 4（other_mark 4）、incomplete 3（tuplet 3 组：p003-T25/T34、p005-T09）、wrong 3（ornament slash）、extra 0。本轮 tuplet full 185/188（incomplete 4→3）；accent 10/10 full、hairpin 12/12 full。

## 边界（必须一起读）

1. **范围 / 分母 / 测量包不同，不可混读。** 3356/3356 是 63 系统全部事件在「各自已裁定字段」上全对的读数，不是整谱所有字段的 100%；926/936 是 15 页 936 条标记的全字段正确率。两者不能相加、不能换算，也不能当作同一个指标。
2. **都不是 D-053 验收。** 两套读数只是评审材料；`acceptance_claimed=false`、`D053_closed=false`。
3. **都不是 G-A / G-B。** G-A 是整本全字段识别准确率严格 >99%；G-B 是同一最终包真实入口单页最慢 ≤10.0 秒（最终 iPad 真机实测）。事件级 12 字段不是 G-A 的理由见上表；标记级 checklist 也不是 G-A/G-B。速度另有独立号 **D-116（只登记、不修）**，G-B 未达。
4. **数值随每段更新。** 本文写的是建立时快照；每段收尾以最新一次评分输出为准，若此处与最新评分不一致，**以最新评分为准**，并由文档线同步本表。
