# V21-203 / S5 · V21-501：W-B 第一段 · S2 宿主模型传输适配（v75）

日期：2026-12-22。计划出处：[v74 §6 下一轮](V21-203-S5-S1-REAL-PAGE-OUTPUT-v74.md)、[v73 §4/§7 W-B](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v74 下一轮。

> **状态：有界宿主传输已实现并通过本地替身离线测试；没有接入新的 S2 宿主执行器，也没有切产品。** 产品仍走旧 `recognizePickedFile → recognizeWithLlm → currentLlmTransport → LlmRecognitionEngine → LlmOmrAdapter`。本轮未联网、未调真实模型、未跑真实识谱、未改冻结契约、未造 `LineResult`/页捕获/Score。下面的映射结论只在合成请求/响应与内存替身 HTTP 上成立，不是供应商兼容性实测。

## 1. 本轮做了什么

按 v74 的下一项，先核对旧 `ModelConfig` / `currentLlmTransport` / `PlatformHttp` 与 S2 的 `RecognitionModelRequest` / `RecognitionModelResponse` 形状，再把新传输实现为应用层 v21 内部边界：

| 交付 | 文件 | 内容 |
|---|---|---|
| 宿主模型传输 | [RecognitionModelHttpTransport.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt#L41-L541) | `RecognitionModelHttpTransport` 实现 `RecognitionModelTransport.complete`；把新协议映射为 Anthropic Messages 或 OpenAI 兼容 Chat Completions HTTP 请求，再把响应映射回 `RecognitionModelResponse` |
| 结构化失败 | 同上 [§L524](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt#L524-L537) | `RecognitionModelTransportException(code, message, retryable, httpStatus)`；`NETWORK_ERROR`/`HTTP_<status>`/`BAD_RESPONSE`/`UNSUPPORTED_CONFIG`/`INVALID_REQUEST` 只表达传输失败类别，重试预算仍由 S2 持有 |
| 新链注入工厂 | 同上 [§L533](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt#L533-L541) | `currentV21ModelTransport(config)` 复用既有 `currentLlmModelConfig()`、`platformPostJson`、`encodeBase64Llm`；仅此内部边界，生产调用点 **0** |
| 离线测试 | [RecognitionModelHttpTransportTest.kt](../../ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransportTest.kt) | **10 条**测试；`RecordingHttp : HttpWireTransport` 在内存里记录实际 URL/headers/请求体/超时并回放合成 wire 响应，全程不建网络连接 |

**不改变旧链**：`core/llmomr` 的 `ModelTypes.kt`、`OpenAiCompatibleTransport.kt`、`AnthropicMessagesTransport.kt`，应用的 `LlmRuntime.kt`，产品 `OmrProofreading.kt`、W-A `S1RealPageProducer.kt`、冻结 `RecognitionModelProtocol.kt` 均未改。新文件只复用旧的通用 JSON/配置/端点 helper/平台 POST，不把旧 `ModelTransport` 包装成新协议。

## 2. 最小映射规格与实现口径

### 2.1 两种 wire 共用的宿主边界

- **配置只提供连接能力**：`protocol` 只接受 `anthropic` / `openai`；`endpoint` 复用既有 `anthropicMessagesUrl` / `openAiCompatibleUrl`；`requestTimeoutMs` 原样传给 `HttpWireTransport.post`。端点根/完整路径的既有规范化不改。
- **模型身份不猜**：请求的 `request.model.modelId` 必须与宿主 `config.model` 精确相等；新请求的 `modelId` 写入 wire 的 `model` 字段，不从 UI 文案或其它配置回退。`modelVersion` 仍是 nullable profile 元数据，wire 不发送。
- **每次请求的数值来自新请求**：`maxOutputTokens`、`temperature`、`reasoningEffort` 取 `RecognitionModelRequest`；不偷用旧 `config.maxTokens` 或 `config.initialEffort/reviewEffort/finalEffort`。旧 `LlmRecognitionEngine` 的模型/档位选择代码完全不变。
- **请求参数**：`systemPrompt` 进各自协议的 system 位；工具定义由 `tools` 列表映射；消息按 `messages` 顺序映射；图片字节由注入的 `Base64Encoder` 编码。
- **原始响应**：成功时 `rawResponse` 是 `HttpWireResponse.body` 的**同一个原文 String**，不 trim、不重排、不重编码、不摘要冒充。`latencyMs` 是本次 `complete` 从开始到收到并解析完的单调时钟耗时；`stopReason` 取 provider 字段；成功才返回响应。
- **凭据**：认证头只在内存请求 headers 里组装（`config.authHeader = config.authPrefix + token`，token 非空才发）；请求 body 不含 token。实现不写日志/文件/trace/证据，也没有 `println` 或持久化调用。错误消息只含状态/脱敏后的 provider message；HTTP body 中若回显 `config.token`，消息里替换为 `[REDACTED]`。底层网络异常只给异常类别、保留为空 `cause`，避免 URL/认证细节经异常链进入调用账目。HTTP 响应原文本身由 provider 决定，本类不改写。
- **成功响应的严格性**：必须能解析为 JSON 对象；必需字段缺失/类型错/未知结果内容块都抛 `BAD_RESPONSE`。Token usage 必须是显式非负整数，缺失不伪造为 0。只在重试语义上标记 `retryable = true`，不在传输层自动重试或重复 POST。

### 2.2 Anthropic Messages 映射

| 新协议 | Anthropic wire | 口径 |
|---|---|---|
| `systemPrompt` | 顶层 `system` 字符串 | 非空由新请求构造器保证 |
| `USER` 文本/图片 | `{"role":"user","content":[...]}`；图片为 `{"type":"image","source":{"type":"base64","media_type","data"}}`，文本为 `text` 块 | 沿用旧传输顺序：图片块在文本块前；全空拒绝 |
| `ASSISTANT` 文本/工具调用 | `{"role":"assistant","content":[text?, {"type":"tool_use","id","name","input":<JSON 对象>}...]}` | `argumentsJson` 必须是 JSON 对象，解析后放进 `input`；不是对象/非法 JSON 在联网前拒绝 |
| `TOOL` 结果 | 下一条 `user` 的 `{"type":"tool_result","tool_use_id","content":...}` 块 | 纯文本用字符串；有图时 `content` 为 `[text?, image...]`，**图片保留不丢**；相邻 TOOL 结果合并到同一条 user，满足并行工具逐 ID 回应；`toolName` 仅做宿主校验，不写 wire |
| `tools` | 每项 `{"name","description","input_schema":<JSON Schema 对象>}` | `parametersJsonSchema` 必须是 JSON 对象；名称非空且唯一；空工具列表不发送 `tools` 键 |
| `reasoningEffort` | `off` → `thinking:{type:"disabled"}`；`low/high/max` → `thinking:{type:"enabled"}` 且 `output_config:{effort:<wire>}` | 与旧传输一致；其它档位在联网前拒绝，不伪称已发送 |
| `temperature` | `temperature > 0` 才发送数值 | 沿用旧传输线格式；`0.0` 不显式发送（避免与 thinking 默认要求冲突），不把该字段写成真实值证据 |
| 响应 | `content[]`：`text` 拼接；`tool_use` 映射为 `RecognitionToolCall(id,name,argumentsJson=Json.stringify(input))` | `thinking`/`redacted_thinking` 不属于 S2 结果，忽略其展示内容；其它未知块类型拒绝（防静默丢工具）。`stop_reason` 原字段；`usage.input_tokens/output_tokens` 必填非负整数 |

### 2.3 OpenAI 兼容 Chat Completions 映射

| 新协议 | Chat Completions wire | 口径 |
|---|---|---|
| `systemPrompt` | `messages[0]={"role":"system","content":systemPrompt}` | 与旧传输一致 |
| `USER` 文本/图片 | `{"role":"user","content":[{"type":"text","text"}, {"type":"image_url","image_url":{"url":"data:<mediaType>;base64,<data>"}}]}` | 沿用旧顺序：文本在前、图片在后；全空拒绝 |
| `ASSISTANT` 文本/工具调用 | `{"role":"assistant","content":text 或 null,"tool_calls":[{"id","type":"function","function":{"name","arguments":<原始参数字符串>}}]}` | 回传历史时保留模型给的 `argumentsJson` 原字符串，不解析重排；没有文本时 `content=null`；非法空消息/缺 id/name 拒绝 |
| `TOOL` 结果 | `{"role":"tool","tool_call_id","content":<文本 JSON>}` | 只在无图片时映射；**带图片的 tool 结果在本映射明确拒绝**（见 §4 W-G10），不静默丢图、不改写成 user 消息 |
| `tools` | 每项 `{"type":"function","function":{"name","description","parameters":<JSON Schema 对象>}}` | `parametersJsonSchema` 必须是 JSON 对象；空工具列表不发送 `tools`；不发送 `tool_choice` 以保持既有自动选择 |
| `reasoningEffort` | 请求 `reasoning_effort=<wire>` | 只有宿主 `sendReasoningEffort=true` 且档位为 `low/high/max` 才发送；`off`、`medium` 或未开启该开关均联网前拒绝，不能声称已发送推理档 |
| `temperature` | `temperature > 0` 才发送数值 | 沿用旧线格式；`0.0` 不显式发送 |
| 响应 | `choices[0].message.content`：字符串、`null` 或 `text/output_text` 数组拼接；`tool_calls[]` 的 `function.arguments` 原样保留字符串 | 只支持 `type=function` 的 `tool_calls`；缺 usage、缺参数、未知 content 块、旧式非空 `function_call` 都拒绝。`finish_reason`→`stopReason`；`usage.prompt_tokens/completion_tokens` 必填非负整数 |

### 2.4 显式拒绝而不是静默降级

`validateCommon` 与请求构造在 `http.post` 之前完成以下检查；失败时替身 HTTP 的调用计数保持 0（测试断言）：

- `protocol` 不在 `anthropic/openai`、endpoint 空白。
- **非空 `config.extraBody` 一律拒绝**：旧配置的供应商字段可能改写 `thinking`/`reasoning_effort`/`tools`/`model` 等，新传输没有逐供应商证明其语义，不能合入后还声称按请求 profile 实际发送。旧链仍按原样使用 `extraBody`，不受影响。
- OpenAI 未显式 `sendReasoningEffort`、档位不在该协议支持集合；Anthropic 档位不在 `off/low/high/max`。
- 请求模型与配置模型不一致；messages 为空；工具名空白/重复；工具 schema 非 JSON 对象；OPENAI 带图 tool 结果；Anthropic 历史工具 `input` 非 JSON 对象；USER/ASSISTANT/TOOL 携带不属于该角色的字段。

## 3. 本地替身测试（本轮实跑）

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`，离线合成夹具，无真实网络/模型请求/真实样本准确率。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **105 套件 / 840 测试 / 0 失败 / 0 error / 0 skipped**（v74 App 为 104/830；本轮新增 `RecognitionModelHttpTransportTest` **10**） |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | Gradle **BUILD SUCCESSFUL**，111 tasks（21 executed / 90 up-to-date）；两个模块的 JVM、iOS arm64、iOS simulator arm64、Android main 编译与 core 依赖方向/平台边界检查通过 |

**未做/不宣称**：本轮没有重跑 `core:recognition:jvmTest` 或 CLI 测试（相关代码未改，v74 的 330/26 是历史实跑，不当成本轮新执行）；native/Android **测试**没有跑（D-090 既有 JVM-only 测试代码阻塞未修），只做编译，不宣称三端测试；未跑真实 `AgentSystemRecognizer` 带此传输的端到端，也未做任何真实端点连通性/模型能力/准确率/速度/K1–K6 验收。

10 条新测试逐项覆盖：

1. **OpenAI 基本请求/响应**：system、多模态 user（text+data URL）、tools function schema、max_tokens/temperature/reasoning_effort、Bearer+自定义头、超时；响应文本/usage/stop/耗时，`rawResponse` 与带空白的原始 body 逐字节相同，token 不在请求体/原始响应。
2. **OpenAI 工具调用续轮**：响应的 function arguments 字符串原样映射；下一请求 assistant 的 `content=null`、`tool_calls.arguments` 原样回传、tool 的 `tool_call_id/content` 正确。
3. **OpenAI 配置/请求 fail-closed**：带图 tool 结果、未启用 reasoning_effort、请求档位 off/medium、非空 extraBody、未知 protocol、模型不一致、坏 schema 等全部在 HTTP 前拒绝。
4. **Anthropic 基本请求/响应**：system/多模态 user/tools input_schema/thinking+effort、x-api-key 与版本头；text 多块拼接、tool_use 的 input 对象→argumentsJson、thinking 块不进入结果、usage/stop/`rawResponse` 原文。
5. **Anthropic 并行工具结果**：两个 tool_use 的续轮回传合并在同一条 user 的多个 tool_result；第一个 tool_result 同时带文本+PNG base64，第二个纯文本；不丢图、不拆成非法相邻 user 轮次。
6. **Anthropic off**：明确 `thinking.disabled`、无 `output_config`/`reasoning_effort`。
7. **HTTP 错误**：429/503 可重试、400 不可重试、status/code 正确、provider message 里的 token 被 `[REDACTED]`。
8. **网络异常**：`NETWORK_ERROR` 只暴露异常类别、可重试、无 HTTP status、无 cause，不重试。
9. **成功响应严格性**：两协议共 12 个坏响应子例（缺 choices/usage/token、分数/负数 token、未知内容块、缺工具参数、旧式 function_call、非 JSON 等）都 `BAD_RESPONSE`，不造 0/不静默丢工具。
10. **请求合法性**：空 messages、角色字段误用、重复/空工具名、Anthropic 工具参数非 JSON/非对象、坏 schema、未知档位都在 HTTP 前 `INVALID_REQUEST`。

## 4. 新发现的接线边界（只登记，不在本轮扩做）

- **W-G09（provider 特有配置未映射）**：本轮新传输只证明标准 `reasoning_effort` 字段的严格映射；`extraBody` 及 `sendReasoningEffort=false` 的供应商原生 thinking/推理开关未映射。旧 `currentLlmTransport` 及其 `extraBody` 合并逻辑没改、仍服务产品；但新链若用这些配置会被明确拒绝，不能静默当作已发送最高档。将来若需支持，应按供应商逐项立证实际字段，不直接合入任意 `extraBody`。这是新链接线待办，不是产品缺陷 D。
- **W-G10（OpenAI tool 结果图片）**：S2 的 `ProgramRecognitionTools` 确实有返回 PNG 的工具结果（如 `RecognitionTools.kt` 的 zoom/crop），Anthropic 映射支持 `tool_result` 图片；OpenAI Chat Completions 的 tool 消息本轮只映射文本，遇到带图结果明确拒绝（不丢图）。因此 OpenAI 兼容 profile 走这条新传输时，带图工具回合仍不能完整继续；需后续明确受支持端点/协议能力及对应映射与测试，或由宿主按既定路线裁定，不在本轮猜。旧链不改。
- **W-G05 保持**：`IdentifyTrace.calls` 怎样进入页证据 `EvidenceCall`、S2 起止时间/费用未知 nil 等口径仍未定，本轮传输不写任何证据/账目。
- **W-G06/G07/G08 保持**：S3/S4 真实 context/carry、真实 reviewer/Q-06、整页捕获计时/政策版本未动。

## 5. 机器证据与边界

- [v75 审计目录](evidence/route-detector-2026-12-22-v75-s2-model-transport/README.md)：只读 stdlib 脚本读取并哈希本次新文件、锚定 8 个未改旧文件；扫描生产源码确认新传输/工厂仅在自身文件声明、无产品/旧链调用；读取本轮 App JUnit XML 核对 105/840/0/0/0 和新套件 10 条名称。脚本不运行 Gradle、不写文件、不联网、不调模型。
- **不改冻结契约**：`RecognitionModelProtocol.kt` 与旧 `ModelTypes.kt` 哈希未变；没有新增 wire 版本、证据 schema、字段或 `core` 依赖。
- **新登记问题**：无新产品 D。W-G09/W-G10 为接线待办；D-046–D-095、Q-02/Q-06 保持。W-G01–W-G03 已在 v74 的有界边界实现，未接产品；W-G04 的“存在可注入的新传输实现”本轮有界落地，但真实端点/真实调用仍未做，产品中调用仍 0。

## 6. 下一轮（v76 / W-B 第二段，仍不切产品）

按 v73 §4/§7 在 v75 传输之上继续 W-B：先只读核对 `AgentSystemRecognizer` 的真实逐系统输入/输出与现有 `SystemRecognitionRequest`、S1 输出如何交给 S2、以及 `IdentifyTrace.calls` 到页证据 `EvidenceCall` 的字段缺口（W-G05）；再实现**宿主侧**仅内部可用的逐系统执行边界与调用账目载体，只在 manifest 顺序、S1 pass 页等条件明确时用合成 S1/S2 传输做离线测试，不硬编码 G/4/4/1 或 `startMeasure=5`，不把 `milestone_pitch_only` 提示词当完整识谱结果，不发真实模型请求、不写 S5 页证据、不切产品。若 W-G05 需要改冻结证据契约，先停报口径，不擅改。

## 7. 本轮收尾

- **计划出处**：`V21-203-S5-S1-REAL-PAGE-OUTPUT-v74.md` §6、`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §4/§7（W-B 第一段）、`IMPLEMENTATION-PLAN.md` v74 下一轮。
- **完成项**：App 新内部边界 `RecognitionModelHttpTransport`（Anthropic Messages + OpenAI Chat Completions 严格映射、结构化错误/脱敏、工厂）；10 条离线替身测试全过；App JVM 105/840/0/0/0；多端编译与 `checkCoreDependencies` 成功；更新证据、计划与侧栏为 v75 B1 完成。
- **新登记的问题**：无新产品 D；W-G05–W-G10 为接线待办（其中 W-G09/W-G10 本轮新增）；D-046–D-095、Q-02/Q-06 保持。
- **下一轮**：v76 / W-B 第二段——S2 宿主逐系统执行边界与调用账目载体（W-G05 口径先核对），仅离线合成传输，不切产品、不宣称真实识谱。
