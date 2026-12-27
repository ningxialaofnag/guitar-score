# V21-203 · S5/Q-02 两系统聚合合成夹具与手算期望（v52）

日期：2026-12-22。计划出处：[ROUTE-v2.3](ROUTE-v2.3-SYMBOL-DETECTOR.md) §58 / [实施计划](IMPLEMENTATION-PLAN.md) V21-203 v51 的下一项。**只读设计 + 只读验证**：为 Q-02 页级证据聚合准备一份两系统合成夹具与手算期望，核对结构/解析/聚合口径边界；**不实现页 finalizer/S5，不改 KMP/契约/规则/模型/产品，不造真实识别结果/RecognitionEvidence/AcceptedPage/Score/证据包，不调模型/联网。** Q-02（G1–G4）、Q-06 仍待用户决定。

## 1. 交付物与结果

- 合成夹具：[multisystem-aggregation-fixture-v52.json](evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/multisystem-aggregation-fixture-v52.json)，SHA-256 `337c6e2ae7caa8b8455d6e3d10cf3ed4f0c04aaad0c5e4300be99d55468c26c0`；生成脚本：[build_multisystem_fixture_v52.py](evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/build_multisystem_fixture_v52.py)，生成两次逐字节同。
- 只读审计：[audit_multisystem_fixture_v52.py](evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/audit_multisystem_fixture_v52.py)、[ParseFixtureLines.java](evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/ParseFixtureLines.java)、结果 [aggregation-fixture-audit-v52.json](evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/aggregation-fixture-audit-v52.json)，SHA-256 `adb8eeb9d3a5a1607c1fd3e60dd1735ffe1aa69fb53604817a4412850fee3ed0`；两次运行 stderr 空、JSON 逐字节同；[README](evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/README.md)。
- 全部是**合成设计数据**：一条逻辑页 manifest、两条最小 `LineResult 1.1`、两条 S4 outcome 的字段投影。没有真实图片/裁图/模型输出；`SYNTHETIC-FIXTURE-*` 模型名、提示词与文字已明示；`crop_ref` 是无真实文件的逻辑路径。

## 2. 夹具内容：两系统、两条合成行、两档费用场景

| 系统 | 合成行（1.1） | 合成 outcome 投影（只列进入证据聚合的字段） |
|---|---|---|
| `p000-s01` | 1 事件 `s01-n1`；uncertainty `s01-u1`；observation `s01-obs-1` kind `accidental`（sharp，引用 `s01-n1`） | calls `attempt-s01-review`（cost 0.0，已知零）与 `attempt-s01-final`（0.02）；violations `[s01-violation-1]`（R-04 error，合成）；corrections `[]`；pending `[s01-pending-1]`（violation，detail 非空） |
| `p000-s02` | 1 事件 `s02-n1`；uncertainty `s02-u1`；observations `[]` | calls `attempt-s02-review`（`all_known` 0.01 / `one_unknown` null）与 `attempt-s02-final`（0.03）；violations `[s02-violation-1]`（R-02 error，合成）；corrections `[s02-corr-1]`（revalidation_passed=true）；pending `[s02-pending-1]`（uncertain，detail=null） |

说明：outcomes 是**逻辑字段投影，不是已序列化的 KMP `S4VerificationOutcome`**；合成违规/修订/pending 只供聚合测试，不是 S3 真检查到的错或模型修正；行的 warnings 明示非从图片读出。manifest 来源/crop 哈希是夹具标签哈希，不是图像真值。夹具不含真实账单/token 消费，0.0/0.01 等仅数值口径测试，非计费声明。

## 3. 手算期望（条件于 Q-02 提案方向，未批准为契约）

两场景都显式给 `page_inputs.wall_ms=1250`、`cache_policy_version="SYNTHETIC-FIXTURE-CACHE-POLICY/1"`、`stage_timings=[]`；页身份从 manifest（`page_index=0`、`page_id=p000`、`source_hash=manifest.source.file_hash`、`preprocess_version`）取，`schema_version=recognition.evidence/1.0`。

| 项 | `all_known` | `one_unknown` |
|---|---|---|
| 顺序 calls（按系统、系统内原顺序） | s01-review, s01-final, s02-review, s02-final | 同左（仅 s02-review 的 `cost_usd=null`） |
| `totals.calls` / `token_in` / `token_out` | 4 / 100 / 50 | 4 / 100 / 50（token 不因费用未知而丢） |
| `totals.cost_usd` | **0.06**（已知零费用 0.0 不被当未知；0+0.02+0.01+0.03） | **null**（任一 call 成本未知就不以 0 或部分和冒充总费用） |
| `totals.wall_ms` | **1250**（显式页墙钟，非 call latency 之和；后者是 1000） | 1250 |
| violations | `s01-violation-1`, `s02-violation-1`（按系统顺序、不去重混合） | 同左 |
| corrections | `s02-corr-1`（保留 accepted、revalidation_passed=true） | 同左 |
| pending_list | `s01-pending-1`, `s02-pending-1`（保留未解项；第二条 detail=null 不写成空串） | 同左 |
| 期望 calls/violations/corrections/pending 全字段 | 存在 fixture `expected_aggregate_leaves.all_known`；不是仅 ID 清单 | 存在 `...one_unknown`；审计逐字段对比 |

**这不是完整证据对象**：`expected_aggregate_leaves` 故意没有 `result_json_sha256`、result 字节或 bundle 指纹，且 `stage_timings=[]` 只是 stub；因此未被说成完整 `RecognitionEvidence` / `AcceptedPage` / 证据包，也未用假哈希凑 schema 通过。审计 JSON 的 `complete_evidence_wrapper_validated=false` 明示该边界。

## 4. 本轮实测（只读）

1. **冻结 schema 结构**：`PageManifest` 过 page-manifest；两条 `LineResult 1.1` 过 line-result-1.1；两个 violation 过 violation schema；期望 calls/corrections/pending/totals 片段过 evidence schema 对应 `$defs`。`jsonschema 4.26.0` Draft 2020-12 是 v43 同款临时测试依赖，不进入产品。
2. **KMP 真实解析器**：已安装 `LineResultParser.INSTANCE.parse(json, maxChars=1_000_000)` 两次均成功读入两行；解析后 `p000-s01` 保留事件 `s01-n1`、uncertainty `s01-u1`、observation `s01-obs-1`（kind `accidental`），`p000-s02` 保留事件 `s02-n1`、uncertainty `s02-u1`、0 条 observation；两行 schema `recognition.line_result/1.1`、crop 哈希与 manifest 对应。**只证明合成输入可用、字段在解析后仍在；不是页结果编码/finalizer 往返。**
3. **独立手算核对**：脚本从 `outcome_projections` 独立按系统拼接、对四字段全量比较 fixture 手算数组；用 `Decimal` 复算费用，检查 0.0 保留、未知 null、calls/tokens、wallMs 显式值；所有断言通过。审计 JSON 两次逐字节同。

## 5. 暴露的待定口径（POL-01–POL-06，待用户/Q-02-G3/A0，不是新 D）

| 编号 | 问题 | 本轮为什么不替它定 |
|---|---|---|
| POL-01 | 规范多行页结果 JSON 的版本/形状/字段顺序/字符串转义与哈希 | Q-02-G3 未批；现无规范 result 编码器。不能造 `resultJsonSha256` 或声称 AC-21 过 |
| POL-02 | 页 evidence `stage_timings` 由谁提供、按什么顺序合并 | 现有 outcome 只有 calls/无独立 stage timings；夹具显式 `[]` 只是 stub，不是最终政策 |
| POL-03 | `wall_ms` 是否确为调用方显式测得的页墙钟（夹具 1250，不等于 latency 和 1000）以及 API 字段名 | 提案方向是实际墙钟输入，但页级字段/接口未批；不能把 latency 合计当墙钟 |
| POL-04 | 零调用页 `totals.cost_usd` 是 null 还是 0 | 现有单行 `toRecognitionEvidence` 空 calls 给 null，但页级未定义；夹具始终 4 calls，不擅定此情况 |
| POL-05 | 跨系统重复 violation/correction/pending id：拒绝还是保留并另定身份策略 | 夹具用唯一 id；AC-18 只定“不静默去重”，重复 id 的正式策略需 A0 |
| POL-06 | Q-06 未决下 finalizer 对已给 active violations/pending 的语义 | 只能按输入保留，不得把误报/不确定偷偷消音或重解释为 resolved；夹具不模拟真实模型裁定 |

这些是页级验收矩阵 AC-18–AC-24 中需要先明确的口径；没有改目标/路线/契约，也没有新登记 D。D-088 仍未修，本轮不触碰 runner。

## 6. 结论、边界与下一项

- 计划出处：V21-203 / S5-Q-02 v51 下一项（AC-18–AC-24 合成多系统夹具/手算期望）。
- 完成项：两系统合成 manifest + 两条真实解析器可读的 1.1 行 + 两条 outcome 逻辑投影；两档费用场景的 calls/violations/corrections/pending 全字段手算期望与账目（含 unknown cost 与显式零费用、wallMs 非 latency 和）；6 个待定口径；独立审计通过并可复现。未实现/调用页 finalizer/bundle，未造真实结果/证据/Score，未改 KMP/契约/产品。
- 新登记的问题：0（POL-01–POL-06 是待定设计口径，归 Q-02-G3/A0，非 D；D-046–D-088 保持未修）。
- 下一轮：仍按 V21-203/S5-Q-02，等待裁定前**只读整理页结果规范编码/页 bundle 的最小选项与负例**（落地 AC-21/AC-22 的 A0 决策草案：版本、字段、unknown cost、哈希范围、多行而非单行 fingerprint），或按用户新裁定执行；Q-02/Q-06 仍待决，不宣称 S5/准确率/K1–K6。
