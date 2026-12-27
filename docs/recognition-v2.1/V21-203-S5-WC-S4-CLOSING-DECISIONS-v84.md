# V21-203 / S5 · V21-501：W-C 第七段 · v81–v83 纯离线片段收口与真实 S4 最小待决清单（v84）

日期：2026-12-22。计划出处：[v83 §5](V21-203-S5-WC-S4-PATCH-MAPPER-v83.md)、[v82 §5](V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md)、[v81 §7/§9](V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)、[v80 §7](V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md)、[实施计划](IMPLEMENTATION-PLAN.md) 的 v83 下一轮。

> **状态：只读收口；本轮没有改或新增 KMP/CLI/契约/规则/模型/产品/测试，没有跑 Gradle、联网或调模型。** 结论是：v81–v83 只形成“**协议提案 → 严格文本解析 → 补丁字段映射**”三段离线积木，没有任何生产调用方，不能发起真实 S4 调用或自动结案。真实模型 S4、S4 页证据与产品切换继续保持关闭。需要用户/宿主补齐的门禁见 §3，本轮没有替用户裁定、没有修改任何待决项。

## 1. 已完成的三段离线积木

| 段 | 落盘产物 | 实测/已证 | 明确不代表 |
|---|---|---|---|
| v81 协议提案 | `S4 一次性、无工具、严格响应`候选协议文档；响应版本 `guitar-score.recognition.s4-one-shot-response/1`；候选请求版本只写在提案里 | 5 个顶层键、3 个现有动作、4 类补丁线上名与动作-patch 矩阵、22 字段事件要求、宿主填裁剪图 SHA 与真实 usage；Q-06/W-G05/W-G07 硬拒绝写入文档 | 不是代码、提示词或请求适配器；请求版本 `…s4-one-shot-request/1` 在生产代码中出现 **0** 次 |
| v82 严格解析 | [`S4OneShotProposalParser.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt)（纯 KMP）及 17 条测试 | 只把文本解析为 `S4ProposalV1`/`S4ProposalPatchV1` 或 `S4ProposalRejected`；**15 个拒绝码**；复用严格 JSON 与冻结事件解码；`Accepted` 仅表示语法/绑定合法 | 不判断 Q-06/动作能否执行，不判工具调用/截断/拒答/传输/用量，不构造 `S4ReviewResult`/Usage，不写证据、不调模型/引擎 |
| v83 结构映射 | [`S4ProposalPatchMapper.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt)（纯 KMP）及 6 条测试 | 唯一 `map(patch: S4ProposalPatchV1): S4Patch` 穷尽四个目标类型并逐字段原样搬运；只接受非空补丁，不解释整份提案/动作、不校验/规整/改 id | 不是执行许可；不构造结果或用量，不调用解析器/引擎/模型，不新增 observation 写权、不切产品 |

离线数据流目前只到这里：**模型文本 →（v82）`S4ProposalV1` → 取非空 `patch` →（v83）既有 `S4Patch` 值对象**。它没有入口，也没有出口接到 `S4VerificationEngine`。

### 1.1 生产接线仍为空

- 扫描 core commonMain、App commonMain、CLI main 的实际代码（去注释）：v82/v83 新符号在各自实现及二者之间的 DTO 引用之外引用 **0**；`S4OneShotProposalParser.parse(` 与 `S4ProposalPatchMapper.map(` 的生产调用点 **0**。
- 生产构造计数：`S4ReviewRequest(` 仍只有未改引擎内 **1** 处；`S4ReviewResult(` **0**、`S4VerificationEngine(` **0**、`S4Config(` **0**；`S4ReviewUsage(` 仅引擎 reviewer 异常的占位构造 **1** 处（见 §2.2，不能当真实用量）。
- 生产 `S4RedPointReviewer` 唯一具体实现仍是需要注入 delegate 的 `CachingS4RedPointReviewer`；没有真实 S4 reviewer、S4 提示词或 S4 请求适配器。已有 v74/v75/v76/v77/v79 的 S1/S2/S3 宿主积木也是 `internal` 且有界，生产符号在其自身文件外引用 **0**，未接产品。
- 因此 v82 解析成功、v83 得到 `S4Patch`，都没有触发任何引擎/存储/网络副作用；**当前产品仍不能靠这段链路识别、校核或产出证据**。

## 2. 为什么还不能接真实 S4

### 2.1 Q-06（必须用户明确策略）

当前源码事实（只读核对，未改）：

- R-04 印刷字形↔音符最终 `alter` 一致性子例的身份仍只在 `Violation.evidence.details` 字符串中；`RedPointTrigger` 只有 7 字段，**没有结构化 details/observation 身份**，Collector 只传固定七项，`S4ReviewRequest` 也不带原 Violation/证据列表。
- `RULE_FALSE_POSITIVE` 分支仍以 `triggerMatchesViolation` 按规则号/小节/级别/消息找当前**整组**违规，命中即 `resolved = true`；该分支**不调用 `validateLine`**，也不查 R-04 子例或目标 observation 状态。
- `ReplaceEvent` 对观察项的现有守卫仍是 `patch.eventId in it.eventIds && it.noteSubjectsOnly && replacement.kind != "note"`：只拦 note→非 note；**note→note 改 alter/step/octave 仍放行**，且修改只复制 `measures`、原 `observations` 不变。之后重验用 `newError == null && targetGone`，`targetGone = triggersResolved(...)` 仍只按 `code + measure` 匹配。
- 进入红点循环前 `resolvedByCurrentState` 仍只按 `code + 可选 measure` 判断 S3 违规是否还存在；不存在即可跳过/自动记为 resolved，先于 reviewer 返回。
- `fullyResolved` 仍只是 `pendingList.isEmpty()`；`toRecognitionEvidence` 仍只取 `ledger.calls`。它不是整页验收，也没有真实页证据/捕获。

可选处置（v49/v80 已列，本轮不重开设计，只作最小决策单）：

| 选项 | 含义 | 代价/边界 |
|---|---|---|
| **A 维持现状**（不推荐） | 保留现有误报消音/粗粒度结案行为 | 会让一致性错读被自动消音或用改音符掩盖；v80 不建议 |
| **B 只禁子例误报消音** | 禁接受含该一致性子例的 `RULE_FALSE_POSITIVE` 组；错在 observation 时 pending，普通 event 修正名义上保留 | **仍不够**：须先给 trigger/请求结构化子例身份，并同时防 note→note 改 event 与 `resolvedByCurrentState`/`triggersResolved` 粗粒度结案；需要另立项改引擎/收集器并测试，单靠 reviewer wrapper 拦不住 |
| **C B + 最小 observation 写权** | 在 B 的结构化身份/守卫外，另案允许最小 observation Replace/Remove 白名单并留审计 | 改变 Q-01/O-05/O-06 口径、S4 补丁与契约/证据，范围最大，须单独设计、获批、实现与验证；本轮不授权 |
| **D 该子例恒 pending 人工** | 不接真实模型，不自动结案该子例，保留人工处理 | 最具即时安全性；只处理这一子例的策略，不等于整个真实 S4 已可启用，其他门禁仍须闭 |

**未裁定前的当前实施保持“真实模型 S4 关闭”。** 它的即时安全效果不低于 D，但**不是用户已选择 D**，也不能解读为 Q-06 已裁定。要启用任何真实校核/自动修复，需用户先明确策略；B/C 还需结构身份与引擎守卫另行实现，不能把 v82/v83 的解析/映射当成该守卫。

### 2.2 W-G05：失败/未知用量的证据口径（待定，可先按不改契约的保守候选处理）

- 冻结 `EvidenceCall`/`recognition-evidence` schema 要求 `raw_response_sha256` 必填、非空 64 hex，`token_in`/`token_out` 必填非负整数；只有 `cost_usd`、`error`、`stop_reason` 等可 null。**无响应/缺 usage 的失败调用不能用现有字段诚实表示。**
- 引擎遇到 reviewer 抛异常仍写 `S4ReviewUsage(rawResponseSha256=ZERO_SHA, tokenIn=0, tokenOut=0, latencyMs=0, error=reviewer_error:…)` 占位；`toRecognitionEvidence` 会把 `ledger.calls` 原样放入 calls。它是占位，不是真实观察，真实页证据不得使用。
- v77 的 App 内部投影/合并候选遇到传输失败无 raw hash/未知 usage 会整份阻塞；它仍是 `internal`，自身文件外引用 0，没有写进页包/产品。

最小候选：

- **W05-A（不改冻结契约，建议的默认候选；本轮未实现）**：任一失败/未知 usage 调用使该页不能形成正式页证据或被产品接受；失败只留在重试状态/非证据诊断，不把全零占位写入正式 `EvidenceCall`。实现与页面重试/恢复策略须后续另落。
- **W05-B（改契约）**：走 RFC，允许显式记录失败/未知调用（例如可空 raw/token 或独立失败账），再改下游 finalizer/verifier/证据包。工作量与影响更大，须另行批准，不能在本轮偷偷改 schema。

无论选哪条，都不能把 `ZERO_SHA`/0 token/0 latency 占位当真实用量，也不能静默丢账本。

### 2.3 W-G07：供应商真实最高推理档（缺宿主/供应商证据）

- `S4Config.highestReasoningEffort` 仍由调用方必填、无默认；引擎只检查 `finalModel.reasoningEffort == config.highestReasoningEffort`（字符串相等）。这只是调用方自己给了两个相等字符串，不能证明该模型真有、且实际收到了这一最高档。
- `LlmRuntime` 的 `effort_final` 默认仍是字面 `MAX`，只是本地配置标签；`RecognitionModelHttpTransport` 只做协议档位白名单（OpenAI low/high/max，Anthropic off/low/high/max）并发送对应字段，不验证供应商能力或最高档。
- 传输仍拒绝非空 `extra_body`（W-G09）；若某供应商必须用原生参数才开启最高档，这条路径发不出去。

接入终审前须补：**供应商 + 模型 + 协议绑定**的真实最高档证据/受信任配置说明，并核对本次实际请求真的发送该档位。当前没有，故真实终审保持关闭。这是待宿主提供的事实，不是助手能猜的默认值。

### 2.4 其他硬门：不是靠长离线代码就能补

- **W-G06 真实 S3 上下文/seed 无生产来源**：`S3HostPageExecutor` 只接受调用方显式 `S3HostPageSeed`/`S3HostLineSeed`（`expectedStartMeasure`、初始/前尾属性、`isFinalLine`、页开始/续页 carry）；真实页/识别输出不提供这些宿主事实。没有权威来源就不能对真实页跑引擎，不能填测试默认。
- **缺少真实 S4 适配层**：尚无版本化 S4 prompt、`S4ReviewRequest`→`RecognitionModelRequest` 的请求构造/对真实 `LineResult` 的规范快照、宿主从传输响应填真实 `S4ReviewUsage`/裁图 SHA 的 reviewer 适配、把 v82/v83 按门禁串接的编排。只靠 v82/v83 不能生成合法结果；不能用 S2 提示词/工具冒充。
- **W-G08** 页级计时起止/`cachePolicyVersion`/`stageTimings` 口径待定，阻塞后续页捕获/证据，不直接阻塞单次提案解析。
- **W-G09** `extra_body`/原生推理开关未映射（见 W-G07）；**W-G10** OpenAI 兼容工具结果带图未映射，一次性 S4 明确无工具故不是其直接前提，但真实 S2 带图工具链仍受此限。
- 即使上述门都闭合，真实页捕获、页 finalizer、S2+S4 证据合并和产品开关仍是独立的未完成接线；不能用 `fullyResolved` 当页验收，D-093/D-094 等未修事实不变。

## 3. 最小待决清单

| 编号 | 类型/需要谁 | 待定问题 | 不解决时 |
|---|---|---|---|
| P84-1 / **Q-06** | **用户明确策略**（A/B/C/D）；B/C 还需另立项改结构身份与引擎守卫 | R-04 印刷观察一致性子例是否/怎样允许自动校核与结案；尤其误报消音、改 note 迎合观察项、粗粒度自动结案如何禁止 | 真实模型 S4 与自动结案保持关闭；该子例不得被自动消音/结案 |
| P84-2 / **W-G05** | 产品或授权 A0 确认契约口径；涉及冻结字段须走 RFC | 失败/缺 usage/无响应的调用，正式证据如何无损记录 | 保持关闭；默认候选 W05-A 为整页失败隔离、绝不写占位；选 W05-B 需先批准改契约 |
| P84-3 / **W-G07** | 宿主/用户提供真实供应商证据（非口头默认） | 某供应商+模型+协议的真实最高档是什么，实际请求是否发送；若需 `extra_body` 是否另做受支持映射 | 无最高档证明不得调用终审；真实 S4 保持关闭 |
| P84-4 / **W-G06** | 宿主工程提供真实事实（非用户投票） | 真实页的首小节预期、初始/前尾属性、`isFinalLine`、跨页 carry 由哪里权威产生 | 无法对真实页调用 S3/S4；只能保留离线合成测试 |
| P84-5 / **缺口实现** | 后续独立工作（当前不做） | S4 prompt/请求适配/真实 reviewer/用量组装；W-G08 页计时；后续页捕获与产品接线 | 仍无真实 S4 可用功能；不是 K1–K6 或产品验收 |

**本轮最小结论**：必须用户明确的是 Q-06；W-G05 可先按保守的 W05-A 候选（尚待确认/实现），若想保留失败调用的正式证据则需批准 RFC；W-G07/W-G06 是宿主/供应商事实；W-G08–W-G10 是后续/条件门禁。不要在未获裁定前继续向真实模型或引擎接线。

## 4. 审计与边界

- [v84 审计目录](evidence/route-detector-2026-12-22-v84-s4-closing-gates/README.md)：纯 Python 标准库只读脚本，固定 **26** 个源/契约/schema/报告/决策文档的 SHA-256；**75 条断言全部通过**。
- 实读 v81 提案状态与两版本串、v82 的 15 拒绝码/四 DTO/17 测试、v83 的 4 分支纯映射/6 测试；实读生产构造计数、reviewer 具体实现数、无 S4 prompt/请求适配、无 parser/mapper 生产调用点。
- 实读当前 S4/Q-06/W-G05/W-G07 源码事实（§2），核对冻结 evidence schema 的 required/类型限制、引擎零 SHA/零 token 占位、S3 seed 仅内部显式输入、传输只做档位白名单/拒绝 `extra_body`、本地 `effort_final` MAX 默认。
- 实读工作区现有 JUnit XML（**v83 已跑结果，v84 未重跑 Gradle**）：core **29 套件/353 测试/0/0/0**、App **108/877/0/0/0**；`S4OneShotProposalParserTest` 17/17、`S4ProposalPatchMapperTest` 6/6。未跑 native/Android 测试（既有 D-090）；本轮的“新增测试 0”不是新验收。
- 脚本不跑 Gradle、不执行 Kotlin、不联网/调模型、不写工作区。`py_compile` 通过并清缓存；仓库根与 `/tmp` stdout 逐字节一致。落盘 JSON SHA-256 `83261a62091000d9552443f066a7aaea44b44e2f75ffbfdc842e8979ea466e4f`；脚本 SHA-256 `3c51bd904730e58dca8aa90644312c96f06507567dd8a806290ac051aed15173`。
- **无新产品 D，无修复**；D-046–D-095、W-G05–W-G10、Q-02/Q-06 原样。冻结契约/schema、S3 规则、S4 引擎/解析器/映射、宿主有界组件、产品代码均未改。没有产生真实 S4/S5、页证据、Score 或准确率/速度宣称。

## 5. 本轮收尾与下一轮

- **计划出处**：v83 §5 下一轮 v84；v82 §5；v81 §9/§10；v80 §7；实施计划 v83 下一轮。
- **完成项**：把 v81–v83 的纯离线片段与生产接线断开事实收口；逐项核对 Q-06、W-G05、W-G07、W-G06 及后续 W-G08–W-G10 的硬门与证据；落盘最小待决清单（含 Q-06 四选项和 W-G05 两种契约路径）与 75 断言只读审计/报告。
- **新登记的问题**：无新 D；无修复。真正的待决仍为 Q-06；W-G05 口径、W-G07 供应商证据、W-G06 宿主事实未闭合；不把 W05-A 建议当已批准/已实现。
- **下一轮 v85**：**若用户仍未给出 Q-06（以及 W-G05 口径/W-G07 证据）的新裁定，则不新增代码、不再向真实 S4/引擎接线，保持计划停在待决清单；** 不重复 v81–v84 只读项。若用户先给出决定，则按其决定另开守卫/证据口径工作并先更新计划；不要把本轮报告当批准。
