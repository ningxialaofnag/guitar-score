# 评分口径 · 事件级 12 字段 与 标记级 checklist（并列 · 不可混读）

> 2026-12-27 文档线按 [PARALLEL-LANES-2026-12-27.md](PARALLEL-LANES-2026-12-27.md) §2.3 建立：把 [PROGRESS-PLAN.md](../PROGRESS-PLAN.md) 顶部原「两套评分口径」段独立成文，后续每段随最新评分更新。
>
> **以最新评分为准。** 下表读数是 2026-12-27 最近一次评分快照：**D-053 全量复评 R232（truth 3377，qa-full 只读）完成，P0=0/P1=0/P2=0**（事件级与标记级均以 R232 为准；与 R231 / slice192 QA 逐项相等）。两套口径的范围、分母、测量包都不同，**不可相加、不可换算、不可混读**。

## 两套口径并列

| 维度 | 事件级 · 12 字段 | 标记级 · checklist |
|---|---|---|
| 计量对象 | 识别出的事件（音符 / 休止） | 谱面印刷标记条目（18 类） |
| 范围 | **63 系统；分母 3377 事件**（AI-CAL-012/013 后；visible-full 3204 + p000 173）。R230 的 3359 是旧分母（历史口径）；R203 的 3356 更早 | 15 页冻结印刷标记真值（AI-CAL-001 后 932→**936 条**；p002-T02=6，AI-CAL-010 后 7→6） |
| 分母 | **3377 事件** | **936 条** |
| 当前读数 | **R232 全量复评（2026-12-27，truth 3377，qa-full 只读；HEAD 9255bbe01）：3377/3377 全 12 字段 full**（visible-full 59 系统 3204/3204、p000 4 系统 173/173；note 3302/3302、rest 75/75；missing/extra/mismatch 0）；held-out 493/493 事件、train 2884/2884 事件；与 R230 只差 +18 voice2 half rest（8 个 train 系统） | 全字段正确（full）：**932/936（99.5726%）**（与 R231 / slice192 QA 逐项相等） |
| 字段 / 类别 | 12 字段：`measure_ordinal, kind, type, duration, dots, onset, voice, grace, tuplet, step, alter, octave` | 18 类逐类计分（见下） |
| 细分计数 | missing 0 / extra 0 / mismatch 0；held-out 493/493 事件 + 125/125 标记；train 2884/2884 事件 + 807/811 标记 | identity 932/936（99.5726%）、matched 932、missing 4（other_mark 4：p005-T55、p006-T04、p015-T09、p015-T29）、incomplete 0、wrong 0、extra 0、predicted 932（R232） |
| 测量包 / 预测身份 | R232：source `ebb9b1c68d55111e89076a43c3aee3ee29ce5fb2a7ce4d168716b7729f9791d5`、release `cb048dddef26e880b3b9c30bca46ca632ef6909873a1b5103502ba88bd0b7b51`（50,986,976 B）、weights `0d62838e…22cd`、params `20a813f4…9b55`、snapshot `f3019b92…f9da`；HEAD `9255bbe01`；预测 `artifacts/after-slice192/audit-qa/replay63`（63 responses / 3377 events；63/63 身份 source ebb9b1c6…、strict LineResult 1.1） | source `ebb9b1c68d55111e89076a43c3aee3ee29ce5fb2a7ce4d168716b7729f9791d5`；release `cb048dddef26e880b3b9c30bca46ca632ef6909873a1b5103502ba88bd0b7b51`（50,986,976 B）；truth summary sha `59ab1f1c…b459` |
| 证据文件 | [event-level-full-reeval-r232.json](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/full-reeval/event-level-full-reeval-r232.json)、[FULL-REEVAL-REPORT.md](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/full-reeval/FULL-REEVAL-REPORT.md)、[FULL-REEVAL-SHA256.txt](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/full-reeval/FULL-REEVAL-SHA256.txt) | [marking-score-split-r232.json](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/full-reeval/marking-score-split-r232.json)；与 [marking-score-qa-slice192-r231.json](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/marking-score-qa-slice192-r231.json) 逐项相等；[QA-REPORT-slice192.md](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/QA-REPORT-slice192.md) |
| 是否为 D-053 验收 | **否** | **否** |
| 是否为 G-A / G-B | **否。** 不是 G-A（12 字段不含 tie/slur 语义等；rhythm/voice-only 8 系统 509 事件无独立音高真值），也不是 G-B | **否。** 既不是 G-A，也不是 G-B |

标记级 18 类：`accent`、`articulation`、`barline`、`clef`、`dynamic`、`expression_text`、`fingering_left`、`fingering_right`、`hairpin`、`ornament`、`other_mark`、`section_mark`、`slur`、`technique_text`、`tempo`、`tie`、`time_signature`、`tuplet`。

当前读数（R232 全量复评，truth 3377，qa-full 只读；标记级与 R231 / slice192 QA 逐项相等）：事件级 note 3302/3302、rest 75/75；标记级 ornament 35/35 full、tuplet 188/188 full、wrong 0、incomplete 0、extra 0；missing 4（other_mark 4）；full 932/936（99.5726%）、identity 932、matched 932、predicted 932。**AI-CAL-009 已校正 marking truth 3 组 tuplet 计数 6→7**（p003-T25/T34、p005-T09；`group_noteheads` 6→7、`noteheads_per_event` [2,2,2]→[3,2,2]、`total_noteheads` 6→7）。**AI-CAL-010 推翻 AI-CAL-004**：p002-T02 首列中间方块是第二声部二分休止符、不是第三个符头，marking truth `group_noteheads` 7→6、`noteheads_per_event` [3,2,2]→[2,2,2]、`total_noteheads` 7→6，**p002-T02=6**（truth summary sha `59ab1f1c…b459`）。事件 truth：AI-CAL-011 给 p001-s01 补 3 个 voice2 half rest（65→68）；AI-CAL-012 给 p013-s03/s04/s05 补 8 个（81→84、71→75、68→69）；AI-CAL-013 给 p001-s02/s03/s04、p014-s01/s04 补 10 个（71→74、73→74、59→61、54→56、31→33）；**21 个 voice2 half rest 使事件 truth 3356→3377，rest 57→75**。R232 与 R230（3359）差 = 只 **+18 voice2 half rest**（8 个 train 系统：p001-s02 +3、p001-s03 +1、p001-s04 +2、p013-s03 +3、p013-s04 +4、p013-s05 +1、p014-s01 +2、p014-s04 +2）；其余 55 系统逐字节同。

## 边界（必须一起读）

1. **范围 / 分母 / 测量包不同，不可混读。** 事件级现分母 3377 事件；R232 全量复评 3377/3377 已做；R230 的 3359/3359 是旧分母/历史口径，R203 的 3356/3356 更早，不能与 3377 混读或相加。932/936 是 15 页 936 条标记的全字段正确率。两者不能相加、不能换算，也不能当作同一个指标。
2. **都不是 D-053 验收。** 两套读数只是评审材料；`acceptance_claimed=false`、`D053_closed=false`。
3. **都不是 G-A / G-B。** G-A 是整本全字段识别准确率严格 >99%；G-B 是同一最终包真实入口单页最慢 ≤10.0 秒（最终 iPad 真机实测）。事件级 12 字段不含 tie/slur 语义等，不是 G-A；标记级 checklist 也不是 G-A/G-B。速度另有独立号 **D-116（只登记、不修）**，G-B 未达；真 iPad 未测。
4. **数值随每段更新。** 本文写的是建立时快照；每段收尾以最新一次评分输出为准，若此处与最新评分不一致，**以最新评分为准**，并由文档线同步本表。
5. **R232 全量复评已完成（2026-12-27，truth 3377，qa-full 只读，P0=0/P1=0/P2=0）**：事件级 12 字段 **3377/3377**（visible-full 59 系统 3204/3204、p000 4 系统 173/173、旧 rhythm/voice-only 8 系统 509/509；note 3302/3302、rest 75/75；missing/extra/mismatch 0）；标记级 **932/936（99.5726%）**；held-out **493/493 事件 + 125/125 标记**；train **2884/2884 事件 + 807/811 标记**；与 R230（3359）只差 **+18 voice2 half rest**（8 个 train 系统）。**R230 的 3359 是旧分母/历史口径**。预测身份 = `after-slice192/audit-qa/replay63`、HEAD `9255bbe01`、source `ebb9b1c6…91d5`、release `cb048dde…7b51`。**不是 D-053 验收、不是 G-A/G-B、不是真 iPad**。仍挂：HELDOUT-LOCK summary sha 锁时值（是否出 v2 待用户决定）；other_mark 4 missing（全 train）；保存/显示既有缺口。下一轮：other_mark 4 missing → 保存/显示既有缺口。
