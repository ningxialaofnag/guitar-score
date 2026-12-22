# v12 → 冻结 `LineResult` 的离线桥接验证

2026-12-22。范围：检查「本地符号检测器 + 确定性几何」的**已有 v12 音高候选**能否无歧义地投影进 v2.1 的严格识别契约，并用已有的 `recognition-cli score-pitch` 实际解析/评分。**不是把检测器接进产品，不是 S2 产品调用器，也不是 K1–K6。**

## 1. 做了什么

- 新增研究脚本 [bridge_to_line_result_v12.py](../bridge_to_line_result_v12.py)，只读取已冻结的 `sor-final/predictions.json`（SHA-256 `c56532b2…03fd41d`）和现有 35 张系统图，不改任何检测、排序或归类结果。
- 每个 v12 系统输出一个 `contracts/recognition/schema/line-result.schema.json` 对象到 `line-results/<system_id>.json`。`system_id=p{原页序-1三位}-s{系统号两位}`，如源页13→`p000-s01`；`crop_sha256` 直接对实际系统 PNG 求 SHA-256；候选的裁图内 bbox 除以 PNG 宽高变成 `line_crop_normalized`，保留原像素 bbox 的 0.1 px 舍入误差，不做重定位。
- 顺序即 v12 候选顺序；`id=n001…` 逐系统。`step/alter/octave` 由现有 `pitch` 字符串原样拆分（如 `A#5→A,1,5`、`Bb4→B,-1,4`；本批没有 `b` 音，转换函数支持）。`confidence` 仅取候选已有 `det_conf`；没有检测器置信的 2 个 morph-only 候选不再造数字，写 `confidence=0.0` 并同时列为不确定。
- 候选 `review=true` 的 79 个全部写入 `measures[0].events[*]` 对应的顶层 `uncertainties`：`kind="ambiguous"`，`reason="v12 review flag: <原旗标>"`，带同事件 id 和 bbox。`review=false` 的不添加不确定记录（包括 v12 自己漏标红的错误候选，桥接不替它修）。
- 未识别字段保持 v2.1 当前里程碑的明确占位：`duration/type/onset/tie/slur/tuplet/notehead/finger_left/finger_right/tech=null`，`dots=0`，`rest/grace=false`，`voice="unspecified"`，`staff=1`，`measures` 只有一个 `number=0, barline_end="unknown", attributes=null` 的合成桶；warnings 保留 `milestone_pitch_only`，并增加 `pipeline_v2.3_v12_research`、`treble_only`、`key_time_clef_placeholders_not_claims`。
- **占位/适用范围必须直说**：此原型仅针对高音谱号（v12 `G.pitch_from_step` 的固定 G2 谱位表）；`clef` 的 G2 是当前适用范围，`key/time` 按 schema 必填但 v12 候选输出未携带可直接映射的 fifths/mode/time，桥中固定填 `fifths=0, mode=null, beats=4, beat_type=4`，**只是可解析占位，不是已识别调号/拍号**。`model_id="copisteria/copista-28m+v12-geometry"`、`model_version="v12"`、`prompt_version="no-llm-prompt/v2.3-v12"` 如实标记本地模型+确定性管线、无 LLM 提示词。下游 K1/K2 不得消费这些占位。
- 真值转换：`truth-details.json` 保存原矢量真值逐音 `sys`，`write_pitch_truth` 按原系统/顺序分组成 `recognition-pitch-truth/1.0`（35 系统/1107 音，`reference_sha256=ad880d3b…01cff0`），只读真值，不读预测、不做对齐。

## 2. 实跑结果（冻结解析器＋评分器，不是新模型成绩）

```bash
V12=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12
python3 "$V12/bridge_to_line_result_v12.py" \
  --predictions "$V12/sor-final/predictions.json" \
  --systems-dir /tmp/v12-sor-final-prep/systems \
  --meta /tmp/v12-sor-final-prep/systems/meta.json \
  --results-dir /tmp/v12-line-result-bridge/results \
  --truth "$V12/sor-final/truth.json" \
  --details "$V12/sor-final/truth-details.json" \
  --pitch-truth /tmp/v12-line-result-bridge/pitch-truth.json \
  --report /tmp/v12-line-result-bridge/bridge-report.json
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli score-pitch \
  --truth /tmp/v12-line-result-bridge/pitch-truth.json \
  --results-dir /tmp/v12-line-result-bridge/results \
  --output /tmp/v12-line-result-bridge/score-report.json
```

- 桥接输出 **35/35 系统**，真值 **1107 音**，`bridge-report.json` 与结果归档于本目录。
- 全部 35 份经仓库现有 `recognition-cli score-pitch` 的 `LineResultParser` 严格读取：`systems_scored=35`、`systems_not_run=0`、`invalid_results=0`、`invalid_pitched_events=0`、`complete=true`；另以 JSON Schema draft 2020-12 校验器独立校验 35/35 通过、0 错（仅验证形状/枚举/值域，不代表语义正确）。
- **严格契约评分**（`score-report.json`，`schema=recognition-pitch-benchmark/1.0`，`k1_claim=false`）：`matched=1008`、`wrong=4`、`uncertain=96`、`missing=0`、`extra=0`、`exact_definite_systems=4/35`。固定真值 1107、候选音高事件 1108。

| 原书页（内部页） | 参考音数 | 候选数 | matched（确定正确） | wrong | uncertain | 全行确定正确系统 |
|---|---:|---:|---:|---:|---:|---:|
| 13（p000） | 168 | 168 | 146 | 2 | 20 | 1 |
| 14（p001） | 149 | 149 | 140 | 0 | 9 | 1 |
| 15（p002） | 146 | 146 | 135 | 0 | 11 | 1 |
| 17（p003） | 184 | 184 | 172 | 2 | 10 | 0 |
| 18（p004） | 201 | 202 | 175 | 0 | 27 | 0 |
| 19（p005） | 259 | 259 | 240 | 0 | 19 | 1 |
| **合计** | **1107** | **1108** | **1008** | **4** | **96** | **4** |

### 2.1 与上一级 v12 原始序列分的差别（不得混用分母）

- 上一级 v12 把每个候选只要按序列命中就算 matched（包括被 review 建议看的音）：1100/1107=99.368% 召回，1100/1108=99.278% 精确率。那是**研究原型的原序列统计**。
- 冻结 `PitchLineEvaluator` 把「confidence<0.6 **或** 被 `uncertainties[].event_id` 引用」的事件**单列为 uncertain，不算确定正确**；因此本桥 `matched=1008/1107≈91.057%`，另有 96 个 uncertain、4 个 wrong。**不是新模型成绩，也不是产品达标率；它说明原型把 79 个错/可能错的复核建议带进严格契约后，不能继续对外报 99.3% 的“确定正确”。**
- 96 个 uncertain = **79 个 review 旗标事件 ∪ 19 个低置信事件**（`det_conf<0.6` 的 17 个 + morph 无检测置信的 2 个）；交集 2，所以 review-only 77、low-only 17。`diffs` 中这 96 个有 91 个 `actual=expected`（例如调号应用后仍能对但被建议复核的 G#5），但有 5 个明确不一致：p003-s03 的 low-conf B4（实际应 A4，conf0.477）、p004-s01 多出的 morph E6（`expected=null`，conf0.0），以及 p004-s05 三个 `G5→G#5`（conf0.98–0.991）。另有 4 个 `wrong` 在 uncertain 之外。**判读 uncertain 必须保留这些细节；review 建议、低置信和真正确定正确是三种不同口径。**
- `missing=0/extra=0` 不能读作没有漏多：冻结评分器把 `uncertain` 单独归类，包括 `reference_index=null` 的 E6（显性多出）以及换序的 low-confidence 候选；要看 `score-report.json` 的每行 `diffs`。原 v12 序列账中已明确 7 个漏序、8 个多余候选；两套口径不互相替代。
- 结论：**格式/顺序可无歧义进入冻结 `LineResult` 并能被现有解析器严格读取；直接投影还不是产品化的识别质量。** 进入产品前必须：①把置信度从「检测器局部分数」标定成「音符+音高+顺序正确概率」；②把 review 旗标/不确定策略分别建模，不能把 79 个复核建议全当低置信导致正确音也不确定，也不能继续漏标真正的错误；③key/time/clef 不能靠占位接入 K1/K2，必须由 S1/host 提供或另行识别；④仍只支持高音谱号与印刷清晰谱。

## 3. 边界与下一步

- 本桥**未修改** `contracts/recognition/`、`core/recognition/`、`tools/recognition-cli` 或任何产品入口；只是离线投影到已有冻结 schema。全部 `line-results/*.json` 是 v12 已有候选的投影，非新的识别轮次；生成时间未写入（保证重复生成同字节）。
- 这是「接入边界最小可行验证」，不是生产 S2 适配器；下一步须在宿主层实现真正 S2 `SystemRecognizer` 的本地检测适配（平台模型/推理依赖与 KMP 边界需单独设计），把置信度/不确定/复核标红策略设计成契约允许的语义并经评审，再找 S3 规则可接受的输入。现有 D-043（大模型直读不合格）没有被本桥关闭；产品目标未完成。
