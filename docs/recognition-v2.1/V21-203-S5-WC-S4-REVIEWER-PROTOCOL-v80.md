# V21-203 / S5 · V21-501：W-C 第三段 · 真实 S4 reviewer、S2 传输复用、最高推理档与 Q-06 硬拒绝边界（v80）

日期：2026-12-22。计划出处：[v79 §5](V21-203-S5-S3-HOST-RUNNER-v79.md)、[v78 §5/§7](V21-203-S5-WC-CONTEXT-REVIEWER-v78.md)、[v73 §5/§7](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v79 下一轮。

> **状态：只读审计完成，未接真实模型。** 本轮没有改或新增 KMP、CLI、契约、规则、模型、产品代码，没有联网、调真实模型、跑真实识读、写页证据或运行 Gradle；新增动态测试 0，无新产品缺陷 D。结论：现有 S2 传输的 **HTTP 线格式**可以包一层 S4 适配后复用，但 S4 的提示词、工具、响应解析和调用账目都没有现成实现；仓库里也没有“供应商已确认的最高档”来源。Q-06 未裁定，且 S4 请求没有结构化子例标识，**当前唯一安全的做法仍是关闭真实模型 S4 接线**。

## 1. 本轮核对结果

| 问题 | 源码事实 | 结论 |
|---|---|---|
| S4 reviewer 能拿到什么？ | `S4ReviewRequest` 8 字段：红点、当前工作稿、本地证据裁图、轮次、阶段、预处理版本、模型 profile、剩余预算。裁图含真实 PNG 字节、宽高与 SHA-256。 | 足以做“当前红点 + 当前稿 + 裁图”的一次性复核输入；但不带 manifest/原整页/S3 context/carry/isFinalLine/S3 Violation.evidence/既往尝试/工具。 |
| S4 消息、提示词、工具现成吗？ | 生产具体 `S4RedPointReviewer` 只有需要注入 delegate 的 `CachingS4RedPointReviewer`；生产 `S4ReviewResult` 构造 **0**、`S4VerificationEngine` 构造 **0**、`S4Config` 构造 **0**；S4 prompt/tool/parser 符号 **0**。 | 缓存装饰器不是真实校核；必须新写适配，不能把 S2 的 prompt/tools 原样改名使用。 |
| S2 传输能复用吗？ | `RecognitionModelHttpTransport` 映射 system/messages/images/tools/tool_calls/usage/rawResponse；但绑定一个 `config.model`，拒绝非空 `extra_body`，OpenAI 需显式 `send_reasoning_effort`，不带 S4 解析。 | 仅限**无状态的线格式层**。模型选择、提示词、结果 schema、工具白名单、调用账目和证据都仍需 S4 宿主适配。 |
| 最高推理档从哪来？ | `LlmRuntime` 从本机 `llm-provider.json` 解析 `effort_final`，默认值字面是 `max`；设置页不暴露各角色档位，只保存隐藏字段；S4 的 `highestReasoningEffort` 必须由调用方给非空字符串，引擎只与 `finalModel.reasoningEffort` 做字符串相等检查。 | 只有“本地配置/字符串”，没有供应商按协议和模型确认的真实最高档。默认 `max` 或引擎相等检查都不能证明供应商接受了最高档。 |
| Q-06 能选择性拦住吗？ | 一致性子例标识只在 `Violation.evidence.details` 字符串中；Collector 没把它带进 `RedPointTrigger`。误报、改 event、自动结案逻辑在引擎内部，不只是在 reviewer 内。 | 单靠 reviewer 适配器无法可靠选择性拦住 Q-06 路径；Q-06 裁定前不能启用真实模型 S4，也不能宣称已落“只禁该子例”的代码。 |

## 2. S4 reviewer 的真实输入与可发送消息

### 2.1 `S4ReviewRequest`：能读什么，读不到什么

[`S4ReviewRequest`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt#L108-L120) 的 8 个字段：

| 字段 | 值及边界 |
|---|---|
| `redPoint` | `RedPoint` 7 字段：`id,pageIndex,systemId,measure,eventId,bboxInPage,triggers`。每个 trigger 只有 `source,referenceId,severity,message,eventId,measure,ruleCode`；**没有 details / observation id**。S3 来源 trigger 的 `eventId` 为 null，新一致性子例的 observation id/目标 event id 只在 `message`/`details` 文字中，不是结构化触发子例身份。 |
| `line` | 当前工作稿 `LineResult`（不是上一轮快照）。可能已有前一个红点接受的修改；`observations`/`uncertainties` 仍在行内。 |
| `crop` | `EvidenceCrop` 10 字段：红点/页/系统、像素框、原页框、包含小节、`GrayPage pixels`、像素 SHA、`pngBytes`、PNG SHA。**这是本地证据裁图，不是整页或整行裁图**。 |
| `round` | 当前红点第几次尝试，由引擎递增；不能由模型自报。 |
| `stage` | `s4_review` / `s4_final`。 |
| `preprocessVersion` | 来自 manifest，进缓存键。 |
| `model` | 引擎传入的 `ModelProfile`：`modelId,modelVersion,promptVersion,promptHash,reasoningEffort,paramsHash`。引擎不校验它与实际请求相符；真实适配器必须用实际提示词/工具/参数计算或核对。 |
| `remainingBudgetCalls` | 本次调用前 `maxCalls - callIndex`，包含当前这次；不是模型可暂停的额度。 |

请求中**没有** `manifest`、原整页、`ValidationContext`、`carry`、`isFinalLine`、S3 `Violation` 列表/`evidence.details`、既往 S4 尝试、提示词、工具表或响应 schema。模型校核只需要局部裁图，不等于需要整页；但宿主不能从这个请求重建 S3 上下文，也不能把缺字段当默认空。当前引擎已经把裁图、当前稿和红点组装进请求；何时/怎样合法调用它仍是 W-C 的接线前置。

### 2.2 可以构造的消息；不能假装已有提示词

冻结的模型协议 [`RecognitionModelRequest`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt#L58-L73) 支持：

- `model`、非空 `systemPrompt`、`messages`、`tools`、`maxOutputTokens`、`temperature`。
- 消息角色为 `USER` / `ASSISTANT` / `TOOL`；`USER` 可携带 `RecognitionImagePart(mediaType,bytes,width,height)`。
- `RecognitionToolSpec(name,description,parametersJsonSchema)`；返回是 `text/toolCalls/stopReason/inputTokens/outputTokens/latencyMs/rawResponse`。
- **没有 `response_format`、结构化输出字段、强制 JSON Schema 或独立费用字段。**

因此，一个新 S4 reviewer 适配器的**候选边界**只能是：把当前红点、当前稿和约束写进 system/user 文本，把 `crop.pngBytes`/宽高作为 PNG 图片发出，让模型给出结构化提案；宿主自己做严格 JSON 解析与白名单校验，并从真实传输观察填 `usage`。这些是未来工作，当前仓库没有该提示词版本、消息模板、参数哈希或结果 parser；本轮未创建它们。

### 2.3 S2 的四个工具不能原样当 S4 工具

[`ProgramRecognitionTools`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/RecognitionTools.kt#L54-L84) 只有 S2 的四个工具：`crop_zoom`、`get_line_hint`、`symbol_table_lookup`、`report_uncertain`。它们绑定 S2 的“整行裁图 + 上一系统继承 + 符号表 + S2 `Uncertainty`”语义；S4 请求只含本地证据裁图，没有继承属性/符号表，`report_uncertain` 产出的也不是 S4 的 `RULE_FALSE_POSITIVE/CORRECTED` 提案。

把本地证据裁图传给 `crop_zoom` 会偷换“本行裁图”的语义；把 `report_uncertain` 当 S4 结论也没有契约。S4 reviewer 请求目前没有 `tools` 字段，生产也没有 S4 工具执行器/白名单。**最小可选方向**是先做**无工具的一次性图片校核**：不发送 tools；若供应商仍返回 tool calls，严格拒绝而不是静默忽略；之后如需工具，另定 S4 工具契约与执行器。这个方向是建议，不是已批准实现。

同样，[`PitchLinePromptFactory`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/PitchLinePromptFactory.kt#L9-L30) 是 `v21-s2-pitch-1.0.0` 的 `milestone_pitch_only` 行识别提示词，只登记印刷有音高符头及顺序；它既不是全字段识别提示词，也不是 S4 校核提示词。不能直接拿它当 S4 system prompt，也不能把它输出的 `LineResult` 当校正提案。

### 2.4 真实 reviewer、缓存与结果边界

- 生产 main 唯一的 `S4RedPointReviewer` 具体类是 [`CachingS4RedPointReviewer`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt#L146-L189)。它必须注入 `delegate`；未命中时直接调用 delegate，命中时把用量改为 0 token / 0 费用 / `cacheHit=true` 并保留原响应 SHA。**它不产生提案，也不是模型 adapter。**
- 生产 `S4ReviewResult(...)` 构造为 0；唯一 `S4ReviewRequest(...)` 构造在未改的 `S4VerificationEngine.attempt`（`:219`）；`S4VerificationEngine`/`S4Config` 生产构造为 0。App commonMain、CLI main 未引用这些新 S4 内容。
- [`S4ReviewResult`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt#L122-L130) 是 `action, patch, reason, evidenceCropSha256, usage`。模型提案应是 action/patch/reason；`evidenceCropSha256` 应由宿主用本次 `crop.pngSha256` 填，`usage` 应由宿主从实际请求、token、延迟、原始响应 SHA 填，不能信模型自报。引擎会再次查 reason 非空、裁图 SHA 一致、action/patch 白名单、S3 重验等；但适配器不存在，这些只是现有引擎检查，不是已有真实调用。
- 如果 reviewer 抛异常，现有引擎在 `:236` 附近写 `rawResponseSha256=ZERO_SHA`、`tokenIn=0`、`tokenOut=0`、`latencyMs=0` 的 `EvidenceCall` 占位。那是调用失败占位，不是真实观察值，不能写进真实页证据冒充 token/响应；W-G05 仍未闭环，本轮不改。

## 3. 现有 S2 传输/工厂可复用的确切边界

### 3.1 可复用的线格式

[`RecognitionModelHttpTransport`](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt#L41-L122) 实现了冻结的 `RecognitionModelTransport.complete`，对新 S4 reviewer 可从以下层复用：

| 能力 | 源码行为 |
|---|---|
| 两种协议 | Anthropic Messages（system/messages/tools/input_schema/tool_use/tool_result）与 OpenAI Chat Completions（system/messages/tools/function/tool_calls/tool）。 |
| 文字/图片 | `USER` 文本+图片可发；Anthropic 的 tool 结果可带图；OpenAI Chat Completions 的 tool 结果带图明确拒绝（W-G10），不静默丢图。 |
| 工具 | tools schema 转发；assistant 的 tool calls 原样映射，tool result 按 ID 回传；返回 tool calls 由上层解释。传输层**没有** S4/S2 白名单，白名单仍在调用器/适配器。 |
| 用量/原文 | 要求 usage 显式非负整数；成功时 `rawResponse` 保留 provider 原始 body，`latencyMs` 实测；响应缺 usage/未知内容块/坏工具调用即拒绝，不造 0。 |
| 错误 | `RecognitionModelTransportException(code,message,retryable,httpStatus)`；凭据不进 body/错误/trace；网络异常不保留潜在 URL cause；传输层不自动重试。 |
| 严格配置检查 | `request.model.modelId == config.model`；未知协议、空端点、模型不一致、非空 `extraBody`、OpenAI 未开 `sendReasoningEffort` 或档位不在允许集合，在 HTTP 前拒绝。 |

所以，S4 reviewer 的 HTTP 适配器可以实例化或注入这个 `RecognitionModelTransport`，构造 `RecognitionModelRequest` 并接收 `RecognitionModelResponse`；但这不是“S4 真实校核已有”。**promptFactory、toolset、responseParser、调用账目、证据绑定都不存在。**

### 3.2 不可直接复用的部分

1. **模型绑定**：`RecognitionModelHttpTransport` 只接受一个 `config.model`，而 [S4 引擎的 verify](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L53-L75) 接受两个独立 caller 参数 `reviewerModel`/`finalModel`。若二者 modelId 不同，需要两个不同 `ModelConfig`/transport 或明确只允许同一模型；当前没有这种工厂编排。
2. **工厂默认值**：`currentV21ModelTransport(config = currentLlmModelConfig())` 从产品同一份 `llm-provider.json` 取一个配置。它不会读 `effort_final`，也不会挑选终审档位；档位由调用方的 `ModelProfile` 决定。把 S2 的现有调用器直接拿来用也不会自动满足 S4 的最高档规则。
3. **原生推理参数**：非空 `extra_body` 被传输拒绝。若某供应商必须用 `extra_body` 才会开启其最高思考档，则这个传输目前**发不出去**，不能宣称已使用最高档（W-G09）。因此具备可用替代配置是现实约束，不是契约保证。
4. **异常/费用账目**：传输层不提供费用，失败时也没有可写入 `S4ReviewUsage.rawResponseSha256` 的真实响应。S4 的失败调用如何进页证据仍未定（W-G05），不能借引擎的 `ZERO_SHA` 占位绕过。

## 4. “最高推理档”的真实来源：目前只有本地标签，不是供应商证明

1. 本地 [`ReasoningEffort`](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt#L5) 只有四个标签 `off/low/high/max`；本地枚举顺序不包含任何供应商模型能力信息。
2. [`parseLlmModelConfig`](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt#L37-L72) 从本机 JSON 解析 `effort_initial`（默认 `high`）、`effort_review`（默认 `high`）、`effort_final`（默认 `max`）；任意一项都可以在文件里写 `off/low/high/max`。设置页只显示“是否发送 reasoning_effort”的开关，不提供各角色档位选择；保存时原样保留未暴露的 `originalFields`（`ModelProviderEditor.kt:10-25,113-117`）。**用户无法从这个页面证明所选值是该供应商该模型的最高档。**
3. [`S4Config.highestReasoningEffort`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt#L21-L43) 无默认值；[引擎 `:70-72`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L68-L72) 只检查 `finalModel.reasoningEffort == config.highestReasoningEffort`。这是**调用方自己给的字符串与另一个字符串相等**，不是从供应商能力解析而来。生产源码里 `highestReasoningEffort` 只出现在 S4 类型与引擎这两处，无 provider 能力表或最高档解析器。
4. 新 HTTP 传输只校验某档位在协议白名单内并照字段发出，不验证供应商接受它或它是最高档。它允许 `max` 字面量不等于供应商真实有 `max` 档；Anthropic 映射写 `output_config.effort`，OpenAI 映射写 `reasoning_effort`（OpenAI 还需 `send_reasoning_effort=true`）。
5. **结论**：W-G07 的“真实最高档来源”仍缺。接入终审前必须由真实供应商文档/接口与对应模型、协议绑定的证据或明确受信任的宿主配置证明该档位就是真实最高档，并确认传输实际发出；本轮没有做任何供应商能力探测或联网验证。**不能把默认 `max`、枚举最大或两个字符串相等当成已证成的最高档。**

## 5. Q-06 未裁定前必须硬拒绝的 S4 路径

### 5.1 当前源码事实

- R-04 新旧子例共用规则号。新的印刷字形↔note `alter` 一致性子例由 [`checkR04SingleReferenceAccidentalObservations`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt#L233-L267) 发出；子例身份只在 `Violation.evidence.details` 的 `rule=accidental_observation_consistency; observation=...; ...` 字符串里。[`ViolationEvidence`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt#L291) 是 `expected,actual,details:String?`，没有结构化子例类型。
- [`RedPointTrigger`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt#L22-L32) 7 字段没有 `details`。Collector 只把 `message="${v.code} ${v.message}"`、`ruleCode=v.code` 带进 trigger；生产源码没有 `v.evidence` 转发。`S4ReviewRequest` 只带 `redPoint`、`line`、`crop...`，不带 S3 `Violation` 列表。`line.observations` 仍在，但谁对应哪个 R-04 子例、哪个 S3 证据，没有权威结构化绑定。
- **误报整组消音**：`RULE_FALSE_POSITIVE` 分支要求整组 trigger 全部来自 S3、referenceId 非空；随后用 `triggerMatchesViolation`（`ruleCode + measure + severity + message`）在当前 violations 中找全部匹配，收集 `ids` 和 `fingerprints`；本分支不调用 `validateLine`、不查子例、不查目标状态，就 `resolved=true, suppressedFingerprints=...`。组内旧/新 R-04 都匹配时会被一起消音。
- **只改 event**：`ReplaceEvent` 分支只拦“被 noteSubjectsOnly 观察项引用且 replacement.kind != note”；note→note 可改 `alter/step/octave`，只复制 `measures`，`observations` 原样。之后 S3 重验：新 error 比较用 `violationKey=(code,measure,message)`，`targetGone=triggersResolved` 只按 `code + measure` 查 R-04 是否消失；`passed = newError == null && targetGone`。干净行只剩该一致性子例时，改 event 使 R-04 消失即可 `resolved`；若同组仍有旧 R-04（同 code/measure），`targetGone` 为 false，回滚。不能把任一情形当 Q-06 已批准策略。
- **自动结案**：红点循环开头 `resolvedByCurrentState` 对 S3 trigger 只按 `code + optional measure` 找是否仍存在违规；不存在就把该红点加进 `resolvedIds`，无需再问 reviewer。它与 `triggersResolved` 的粗粒度匹配共用问题：没有结构化子例身份时不能选择性守住新一致性子例。
- **observation 写权**：`S4Patch` 仍是 `ReplaceEvent/InsertEvent/RemoveEvent/RemoveUnknownSymbol` 4 类，无 observation 补丁；`RemoveEvent` 遇任何 observation 引用直接拒绝。不得借接线新增 observation Replace/删除/白名单或放宽 O-05。
- `S4VerificationOutcome.fullyResolved` 只是 `pendingList.isEmpty()`；它不是 `AcceptedPage`、不是页通过，也没有 S4 生产 `AcceptedPage`。`pendingList.isEmpty()` 不能被下游说成“整页已接受/可用于产品”。

### 5.2 未裁定前的硬拒绝清单

以下不是“可选项建议”，而是当前代码在没有 Q-06 决定时的安全边界；编号只用于本轮审计：

| 编号 | 必须拒绝的路径 | 当前可执行性 |
|---|---|---|
| Q80-H1 | **启用真实模型 S4 接线**（任何生产调用、真实页校核/终审、页证据/产品切换） | 当前唯一可落地的总闸：保持关闭。不能只靠 reviewer wrapper 声称已选择性挡住其余路径。 |
| Q80-H2 | 对含 accidental-observation 一致性子例的红点组接受 `RULE_FALSE_POSITIVE` | 当前 trigger 无 details；适配器无法稳定按子例拒绝，引擎本身也无此守卫。 |
| Q80-H3 | 接受只改 note 的 `ReplaceEvent` 来“迎合”印刷字形，从而把该子例记 corrected/resolved | `ReplaceEvent` note→note 未被 observation 守卫拦，仍会进 S3 重验；没有 Q-06 守卫。 |
| Q80-H4 | 用 `resolvedByCurrentState` / `triggersResolved` 的“R-04+measure 消失”自动结案该子例 | 两处都是引擎内部粗粒度逻辑，早于/独立于适配器，不能交给 reviewer 解决。 |
| Q80-H5 | 自动改写或删除 observations | 当前无 observation 补丁；不授权新增，不把 O-05/O-06 放宽。 |
| Q80-H6 | 把 `pendingList.isEmpty()` / `fullyResolved=true` 当成页已接受或产品可用 | S4 outcome 不是页验收；缺真实 capture/finalizer/证据。 |
| Q80-H7 | 把 reviewer 异常的 `ZERO_SHA`、0 token、0 latency 占位写成真实用量/响应证据 | 与 v77 未知用量整份阻塞政策冲突，W-G05 口径未闭环；不能当已观察值。 |

**为什么不能“先接模型，再在 reviewer 里拒绝 R-04”**：Q-06 的 H2/H3/H4 不只在 reviewer 返回值的白名单里；`RULE_FALSE_POSITIVE` 的消音、`ReplaceEvent` 的重验结案、`resolvedByCurrentState` 的跳过，都发生在 `S4VerificationEngine` 内部；而请求又没有权威结构化子例标识供适配器或引擎按子例判断。选择性硬拒绝需要先有结构化子例身份和用户裁定后的 S4 策略/守卫（代码改动须另立项），本轮不做也不假装已经做了。Q-06 仍是[待裁定项](V21-ROUTE-DECISION-BRIEF.md#L25)，不是本轮批准。

## 6. 机器证据与边界

- [v80 审计目录](evidence/route-detector-2026-12-22-v80-s4-reviewer-protocol-audit/README.md)：纯 stdlib 只读脚本，固定 **21** 个源/协议/契约/文档输入 SHA-256；实读 `S4ReviewRequest`/`Result`/`Usage`/`Config` 字段、`S4Patch` 4 类、`RedPointTrigger` 7 字段、`EvidenceCrop` 10 字段、`RecognitionModelRequest/Response/Message/ToolSpec/ImagePart` 字段、四种 S2 工具与构造器字段、S2 pitch-only 提示词版本；核对 `S4RedPointReviewer` 唯一具体类为需 delegate 的缓存包装器、生产 `S4ReviewResult`/`S4VerificationEngine`/`S4Config` 构造 0、`S4ReviewRequest` 仅引擎 `:219` 构造、生产中无 S4 prompt/tool/parser 符号、S2 HTTP 线格式的模型/档位/extra_body/usage/raw 边界、工厂默认配置和 production references 0；核对 `highestReasoningEffort` 仅出现在 S4 类型/引擎、运行时默认 effort、设置页/隐藏字段、传输档位白名单；核对 Q-06 的 details 丢失、误报无重验、ReplaceEvent 观察守卫缺口、粗粒度结案、4 类 patch 无 observation 及 reviewer 异常占位。
- 脚本 SHA-256 `19f38a5034adc8d57c337deb618f2cafa6990f6fc2250d2879cc2bbd2ac2d91e`；单行 JSON SHA-256 `aeb23ffbaa2f39bdba7e8b64cadb505bc419e3e4557cb89242e60c0e37869358`。`py_compile` 通过；从仓库根和 `/tmp` 运行 stdout 逐字节相同、stderr 空；21 个固定输入哈希未变。
- **边界**：只写文档与只读证据，未改/新增 KMP/CLI/契约/规则/模型/产品代码或测试，未跑 Gradle、未联网、未调真实模型、未真实识读、未写页证据、未切产品。无新 D；W-G05/W-G06/W-G07/W-G08/W-G09/W-G10 保持，Q-02/Q-06 未决；不宣称 S4 完成或 K1–K6。

## 7. 本轮收尾

- **计划出处**：`V21-203-S5-S3-HOST-RUNNER-v79.md` §5、`V21-203-S5-WC-CONTEXT-REVIEWER-v78.md` §5/§7、`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §5/§7、`IMPLEMENTATION-PLAN.md` v79 下一轮（v80 / W-C 第三段）。
- **完成项**：逐一核清真实 S4 reviewer 输入/可发送消息与工具缺口；核清现有 S2 HTTP 传输可复用与不可复用边界；核清最高推理档只有本地标签/默认值与字符串相等、没有供应商能力来源；核清 Q-06 未裁定下必须硬拒绝的 7 类路径及其为何不能只靠 reviewer wrapper 选择性拦截；落盘只读审计脚本、单行 JSON、报告与 README 并验证确定性。
- **新登记的问题**：无新产品 D 编号、未修复 D。W-G07 细化为：无 S4 prompt/tool/response parser/真实 reviewer，且无供应商真实最高档来源；W-G05 的异常 `ZERO_SHA/0 token` 占位继续未闭环；W-G06 的宿主 seed 来源、W-G08 页计时、W-G09 `extra_body` 不支持、W-G10 OpenAI tool 图不支持均保持。Q-02/Q-06 仍待用户；D-046–D-095 不变。
- **下一轮 v81**：仍不接真实模型/Q-06 自动结案。先只读把“可包 S4 的一次性、无工具、严格响应协议”写成最小提案（输入映射、候选 JSON 字段/枚举、宿主填 usage/crop SHA、错误/未知响应、Q-06 硬拒绝、与现有引擎的调用前置条件），或按用户新裁定执行；在提案明确且不越过 Q-06 前不写真实 reviewer、不写页证据、不切产品。
