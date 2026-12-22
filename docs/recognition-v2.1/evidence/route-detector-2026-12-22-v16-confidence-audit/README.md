# v2.3 · v12 本地检测置信度 / review 旗标只读审计（仍非产品置信度或 K1–K6）

2026-12-22。计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §18 承接的「置信度/不确定建模」；`v12/bridge/README.md` §2.1 列出的进入产品前的第①②项。**本轮只读已冻结的 Sor 六页结果，不改检测器、阈值、提示词、契约、core 或宿主；没有新推理、没有修 D-046–D-050。**

## 1. 输入与口径

- 固定输入：`../route-detector-2026-12-22-v12/bridge/score-report.json`（SHA-256 `d3877bde…f1d815`）的 `results[].diffs[]`，以及同目录已入库的 35 份 `bridge/line-results/*.json` 的 `uncertainties[].event_id/reason`（35 文件清单 SHA-256 `77198cc0…1a59c9d`）。两份哈希与逐项计数写在 [`confidence-audit.json`](confidence-audit.json)。
- 审计脚本 [`audit_v12_confidence.py`](audit_v12_confidence.py) 只用 Python 标准库，读上述已入库文件并核对：35 个系统、1108 个候选音高事件；冻结严格评分摘要 `matched=1008 / wrong=4 / uncertain=96 / missing=0 / extra=0 / invalid=0 / complete=true`，其中 `uncertain` 包含 79 个 review 旗标 ∪ 低置信事件。脚本重复运行输出逐字节一致（`confidence-audit.json` SHA-256 `40f316a5…4cb207c`）。未运行检测器、未读真值重新匹配、未改写任何旧结果。
- **这是已见 Sor 六页上的事后描述性审计，不是新的准确率、独立验证或置信度标定证书。** 下文用一个额外诊断标签 `exact_match`：冻结 `diff` 中 `expected != null` 且 `actual == expected`；否则为 `mismatch`（含唯一 `expected=null` 的多出候选）。`mismatch` 不等于冻结评分器的 `wrong`：冻结 `uncertain` 是“不按确定正确计”的分类，里面仍有真实对/错。原 v12 的页级序列统计（1100/1107）与本桥严格逐事件 diff 的对齐口径不同，本文不修改或混用那组数字。

按该诊断标签，1108 个候选为 **1099 exact_match + 9 mismatch**（1107 个对齐真值 + 1 个多出 E6）。冻结三状态与实际是否一致交叉如下：

| 冻结状态 | 事件数 | actual==expected | mismatch | 其中多出无参考 | review 旗标 |
|---|---:|---:|---:|---:|---:|
| matched | 1008 | 1008 | 0 | 0 | 0 |
| wrong | 4 | 0 | 4 | 0 | 0 |
| uncertain | 96 | 91 | 5 | 1 | 79 |
| 合计 | 1108 | 1099 | 9 | 1 | 79 |

9 个 mismatch 明细（全部可从审计 JSON 复核）：

| 系统 / 事件 | 真值 → 实际 | 局部 `confidence` | v12 review 旗标 | 冻结状态 |
|---|---|---:|---|---|
| p000-s05 n008 | A#5 → A5 | 0.999 | 无 | wrong |
| p000-s05 n012 | A#5 → A5 | 0.999 | 无 | wrong |
| p003-s02 n022 | D5 → D#5 | 0.994 | 无 | wrong |
| p003-s03 n020 | A4 → B4 | 0.477 | 无 | uncertain |
| p003-s03 n021 | B4 → A4 | 0.995 | 无 | wrong |
| p004-s01 n040 | 无参考（多出）→ E6 | 0.0 | `low_conf,morph_only` | uncertain |
| p004-s05 n006 | G5 → G#5 | 0.991 | `accidental_applied,accidental_low_conf` | uncertain |
| p004-s05 n010 | G5 → G#5 | 0.980 | `accidental_applied,accidental_low_conf` | uncertain |
| p004-s05 n014 | G5 → G#5 | 0.984 | `accidental_applied,accidental_low_conf` | uncertain |

## 2. 局部 confidence 的分布（只描述，不改阈值）

| confidence 区间 | 候选数 | exact_match | mismatch | mismatch 率 | review 旗标数 |
|---|---:|---:|---:|---:|---:|
| [0.00, 0.25) | 2 | 1 | 1 | 50.00% | 2 |
| [0.25, 0.50) | 4 | 3 | 1 | 25.00% | 0 |
| [0.50, 0.60) | 13 | 13 | 0 | 0.00% | 0 |
| [0.60, 0.85) | 40 | 40 | 0 | 0.00% | 2 |
| [0.85, 0.95) | 68 | 68 | 0 | 0.00% | 4 |
| [0.95, 0.99) | 266 | 264 | 2 | 0.75% | 22 |
| [0.99, 1.00] | 715 | 710 | 5 | 0.70% | 49 |
| **合计** | **1108** | **1099** | **9** | **0.81%** | **79** |

**读法**：

- 7/9 个 mismatch 的 `det_conf` 都 ≥0.95（266/0.75% 与 715/0.70% 两档共 7 个），其中 5 个在 `[0.99,1.00]`。高局部置信在总体上是多数正确，但**没有捕获到那些关键错误**：≥0.95 的 981 个候选里 7 个 mismatch，其中 71 个有 review 旗标，只覆盖其中 3 个；其余 **910 个“高置信且未标红”候选里仍有 4 个 mismatch**（两个 p000 A#→A、p003 D→D#、p003 B4→A4）。
- `<0.6` 的 19 个候选里 17 个实际一致、2 个 mismatch；`[0.6,0.95)` 的 108 个全一致。这个现象只发生在已见 Sor 6 页、只有 9 个 mismatch；各桶计数很小且错误并非独立抽样，**不能据此声称局部分数是“音高正确概率”，也不能据此定新阈值**。
- 2 个 morph-only 候选的 `confidence=0.0` 是“没有检测器分数”的占位，不是 0 概率；其中 1 个实际正确、1 个为多出 E6。未来必须把“缺失分数”和“低概率”分开，不能把 0.0 直接当校准后置信度。

## 3. review 旗标是异质信号，不等于低置信

79 个旗标候选中有 4 个实际 mismatch（75 个实际一致）。按冻结 LineResult 的旗标组合拆开：

| review 原因（`uncertainties[].reason` 去掉前缀） | 候选数 | exact_match | mismatch | mismatch 率 |
|---|---:|---:|---:|---:|
| 无 review | 1029 | 1024 | 5 | 0.49% |
| `accidental_applied` | 56 | 56 | 0 | 0.00% |
| `accidental_applied,accidental_natural_cancelled` | 9 | 9 | 0 | 0.00% |
| `borderline_shape,key_signature_applied` | 6 | 6 | 0 | 0.00% |
| `accidental_applied,accidental_low_conf` | 3 | 0 | 3 | 100.00% |
| `borderline_shape` | 3 | 3 | 0 | 0.00% |
| `low_conf,morph_only` | 2 | 1 | 1 | 50.00% |
| **review 合计** | **79** | **75** | **4** | **5.06%** |

这组已见样本里，`accidental_low_conf` 的 3 个全错（3 个 G5→G#5），而无 `accidental_low_conf` 的常规 `accidental_applied` 56 个全对；`borderline_shape` 类均一致。它们被同一个 `review=true` 汇入 `uncertainties(kind=ambiguous)` 后，下游无法仅凭“不确定”区分高风险原因与大量需复核但最终正确的事件。这里是**原因分层的事后统计，不是给旗标加新阈值或据此删旗标**。

## 4. 现有不确定性覆盖：只能抓到 5/9 mismatch

把冻结的两种提示策略分别和合并计算（均在本审计 1108 个候选上）：

| 策略 | 被标候选数 | 其中实际 mismatch | 漏掉的 mismatch | 错抓实际一致候选 | mismatch 召回 | 标出的候选里 mismatch 占比 |
|---|---:|---:|---:|---:|---:|---:|
| 只看 v12 review 旗标 | 79 | 4 | 5 | 75 | 44.44% | 5.06% |
| 只看 `det_conf<0.6` | 19 | 2 | 7 | 17 | 22.22% | 10.53% |
| review 或 `det_conf<0.6`（冻结严格 uncertain 口径） | 96 | 5 | 4 | 91 | 55.56% | 5.21% |
| `det_conf≥0.95` 全体 | 981 | 7 | — | 974 | — | 0.71% |
| `det_conf≥0.95` 且无 review | 910 | 4 | — | 906 | — | 0.44% |

因此：**冻结严格评分把 `uncertain` 单列的做法是保守的正确口径，但并不是“所有错都已经标出”**。`D-048`/`D-050` 是输入/适配崩溃，不影响这个只读数字；它说明即使检测成功，也不能把高置信未标红的候选承诺为确定正确。未标出的 4 个高危错（均为 ≥0.994 且无 review）必须留给未来的不确定性建模/独立校核覆盖，不能现在调阈值冒充解决。

## 5. 对后续建模的约束（本轮不实现、不调阈值）

1. **不能直接把 `det_conf` 当产品置信度。** 需要一个单独模型，输出有明确目标（event 音高正确、顺序正确、或需复核），并在独立样本上校准与验收；本轮数据是已见页，不足以完成标定。
2. **保留原因类别，分开建模。** `accidental_low_conf`、`borderline_shape`、`accidental_applied`、`low_conf,morph_only` 在本样本中错误率不同；把全部 `review=true` 映射为单一 `ambiguous` 会丢失可用信息。不得改动冻结 `LineResult` 契约来夹带新字段，后续若需新信息须走正式契约/适配评审。
3. **区分缺失分数与低概率。** 无 detector 置信的 morph-only `0.0` 不应作为连续概率输入。
4. **需要新证据，不是继续在这 6 页调参。** 至少需要独立印刷版/真实扫描上的逐音参考与统一失败样本口径；当前 D-047–D-050 表明输入链路本身先要单独登记处理。本轮未改任何阈值/旗标/提示词/模型/契约/产品路径。

## 6. 复现与收尾

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v16-confidence-audit/audit_v12_confidence.py
```

输出 `confidence-audit.json` 无时间戳、无绝对临时路径；重复运行逐字节相同。脚本对输入 35 系统/1108 候选/三状态计数及 uncertainty/review 对应关系做一致性断言；不改输入文件。

- **计划出处**：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §18 承接的置信度/不确定建模；v12 bridge §2.1 进入产品前第①②项。
- **完成项**：冻结 v12 Sor 六页的只读置信度/review 旗标审计脚本 + 可复现机器可读报告 + 原因分层与覆盖表；未改代码/契约/模型/阈值。
- **新登记的问题**：无新增产品缺陷；把既有“置信度未标定、review 不是错误率/人工量承诺”细化为可复算的统计证据；D-046–D-050 保持原状态，未修。
- **下一轮计划项**：做 `S3 接入评审`（只读检查当前本地检测器产出的严格 `LineResult` 在既有 `RecognitionRuleValidator`/`ValidationContext` 下哪些规则不可评估或会把占位值当真实结论；不改冻结契约、规则或验证器）。
