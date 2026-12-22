# V21-203 / S5 · V21-501：W-C 第四段 · S4 一次性、无工具、严格响应协议提案（v81）

日期：2026-12-22。计划出处：[v80 §7](V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md)、[v79 §5](V21-203-S5-S3-HOST-RUNNER-v79.md)、[v78 §5/§7](V21-203-S5-WC-CONTEXT-REVIEWER-v78.md)、[v73 §5/§7](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v80 下一轮。

> **状态：只读协议提案，未实现、未接线。** 本轮未改或新增 KMP、CLI、契约、规则、模型、产品代码，未新增测试、未跑 Gradle、未联网、未调模型。下面的版本字符串、JSON 字段名、补丁 `kind` 和新错误名都是**提案里的名字**，不是现有契约、已有解析器或可调用功能。Q-06 未裁定，真实模型 S4 继续关闭；本提案不构成解锁。

## 1. 范围与结论

- 只讨论一个最小可选方向：宿主拿到既有 `S4ReviewRequest` 后，以**一次**模型调用、**零工具**，让模型返回一个严格 JSON 提案；宿主填图哈希和真实用量，交给既有 `S4VerificationEngine` 自己校验/重验。没有第二轮、没有工具续轮、没有解析重问。
- 只定义协议边界与未来调用前置条件；**不**新增提示词文件、reviewer、transport 调用、页证据、页捕获、最终接受或产品入口，也不宣布 S4 完成。
- 现有生产代码里仍没有真实 S4 reviewer / S4 提示词 / S4 响应解析器；[v80 §2–§5](V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md) 的事实不变。
- 本提案不能替代 Q-06 裁定，也不能解决 W-G05（失败/未知用量的证据口径）或 W-G07（供应商真实最高推理档来源）。任一项未闭合，真实模型调用不得启用。

## 2. 输入映射：只发送请求里真实存在的内容

若将来实现，适配器把真实 `S4ReviewRequest` 映射成冻结的 `RecognitionModelRequest`。候选规则如下；没有仓库外的“默认上下文”：

| 请求字段 | 提案中的去向 |
|---|---|
| `model` | 原样作为 `RecognitionModelRequest.model`，由宿主按实际发送的提示词/参数核对 profile；不由模型自报，也不在适配器里暗中改 modelId 或推理档位。最终档位只认先由 W-G07 证实的真实最高档。 |
| `redPoint` | 作为 user 消息里的只读数据，完整保留 `id,pageIndex,systemId,measure,eventId,bboxInPage,triggers`；每个 trigger 仅现有 7 字段。**没有可发送的 `Violation.evidence.details`、结构化子例身份、observation 绑定**，不得伪造。 |
| `line` | 当前工作稿的完整只读快照。提案要求用一个确定性的 `LineResult` 规范 JSON 编码；1.1 必须保留 `observations`。仓库现有规范行编码在 [`PageResultJson.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageResultJson.kt) 的 internal `PageLineCanonicalJson`，不是现成公开 API；实现前须先决定如何复用或为 S4 建同字节一致的快照编码并测 parity，不能临时拼一个缺字段的字符串。 |
| `crop.pngBytes`、`crop.pixels` 的宽高 | 作为唯一一张 `RecognitionImagePart("image/png", pngBytes, pixels.width, pixels.height)` 放进唯一 USER 消息。宿主先核 PNG 字节哈希等于 `crop.pngSha256`；不重采样、不裁剪、不换图。 |
| `stage`、`round`、`remainingBudgetCalls` | 放进 user 数据，原样来自引擎；不自行推算或修改预算。 |
| `preprocessVersion` | 放进 user 数据；只作本次输入标识，不是模型可改参数。 |
| S4 提示词 | 不存在的 S4 提示词须另写并版本化；**不能**复用 S2 `v21-s2-pitch-1.0.0` 提示词或四个 S2 工具。提示词自身的 SHA-256 和实际参数必须进 `ModelProfile` 的 `promptHash`/`paramsHash`；当前没有这两个 S4 常量。 |

候选请求版本 `guitar-score.recognition.s4-one-shot-request/1`。user 消息只是固定协议头 + 一个 JSON 数据块 + 这一张图；数据块最小含：

```
protocol_version（候选固定值）
stage / round / remaining_budget_calls / preprocess_version
red_point（完整现有对象）
line（完整规范 LineResult 快照）
image_width / image_height / included_measures（来自 crop 的真值）
```

不发送 `manifest`、原整页、`ValidationContext`、`carry`、`isFinalLine`、S3 `Violation` 列表、既往 attempt、工具或额外图片——当前 `S4ReviewRequest` 没有它们（v80 §2.1）。模型只能依据当前稿、红点和这一张局部图提出建议；看不清/证据不足只能 `UNCERTAIN`，不得假设缺失上下文为空或正确。

`RecognitionModelRequest` 固定 `tools = emptyList()`；只能有一个 USER 消息，不添加 ASSISTANT/TOOL 续轮。`temperature`、`maxOutputTokens` 若将来定值必须成为协议常量并计入参数哈希；本轮不锁定数值、不宣称服务端接受情况。

## 3. 候选严格响应：一个封闭 JSON 对象

候选响应版本 `guitar-score.recognition.s4-one-shot-response/1`。模型回复必须是一个 JSON 对象，顶层**恰有**以下 5 个键；不接受 Markdown 围栏、前后解释、BOM、注释、重复键、额外键，也不做“宽松修复”。

| 键 | 类型与规则 |
|---|---|
| `protocol_version` | 字符串，必须等于上述响应版本。 |
| `red_point_id` | 非空字符串，必须等于本次 `request.redPoint.id`，防错绑/陈旧响应。 |
| `action` | 只能是现有 `VerificationAction` 的三个名字之一：`CORRECTED`、`RULE_FALSE_POSITIVE`、`UNCERTAIN`。 |
| `patch` | `null` 或一个补丁对象（见下表）。动作与补丁的匹配规则见下文。 |
| `reason` | 非空字符串（去首尾空白后非空）；是模型说明，不参与程序事实。宿主要记录，不能把说明当已证结论。 |

### 3.1 补丁对象：四类，与现有 `S4Patch` 一一对应，但不新增 observation 写权

每类补丁也是封闭对象。`kind` 是提案新定义的线上名字，不是现有 Kotlin 枚举：

| `kind` | 必带且仅带的其余键 | 含义 |
|---|---|---|
| `replace_event` | `measure_number`, `event_id`, `replacement` | 替换指定小节内一个既有事件；`replacement` 必须是完整 `RecognitionEvent`。 |
| `insert_event` | `measure_number`, `index`, `event` | 在小节 `events` 的 `index` 插入一个完整事件；用于有图依据的漏认提案。 |
| `remove_event` | `measure_number`, `event_id` | 删除指定小节内一个事件。 |
| `remove_unknown_symbol` | `measure_number`, `symbol_id` | 只删除未知符号列表一项，不是音符修正。 |

- `measure_number` 是整数（不是小数/字符串）；`index` 是非负整数；`event_id`、`symbol_id` 非空。业务范围、目标归属、重复 id、bbox/id 保持、观察引用和 S3 重验仍由**未改动的引擎**判定；解析器只做严格形状与类型检查，不能用宽松默认值代过。
- `event`/`replacement` 必须符合冻结 `line-result` 1.0/1.1 的 `$defs/event`：**22 个字段全部出现**、`additionalProperties:false`，无本地默认值、无省略。读取冻结 schema 后按同一套字段/类型/枚举/范围严格解析；不能把它当任意 JSON 塞进 `RecognitionEvent`。`id`、`bbox` 必须由引擎按现有白名单复核。
- **没有 observation 补丁**。不能新增 `replace_observation`/`delete_observation` 等；任何未知 `kind`（包括这类的任何拼法）一律拒绝。现有 `ReplaceEvent` 的 note→note 放行问题不是靠协议修掉的（v80 §5）。

### 3.2 动作与补丁的封闭矩阵

| `action` | `patch` | 说明 |
|---|---|---|
| `UNCERTAIN` | 必须 `null` | 模型未提出修改/未认定误报；该次为未解决，不是通过。 |
| `RULE_FALSE_POSITIVE` | 必须 `null` | 仅现有引擎允许的纯 S3 红点可进入该分支；**Q-06 下另见 §6，不得据此启动真实调用**。 |
| `CORRECTED` | 必须是非空的一个上表补丁对象 | 形状合法后仍由既有引擎 apply/白名单/S3 重验；失败照旧回滚。 |

除上述合法 `UNCERTAIN` 外，**任何无法严格解析、未知动作、额外字段、截断、工具调用或模型拒答都不是 `UNCERTAIN`，不得被包装成 `UNCERTAIN` 进入引擎**。协议解析失败的诚实结果是“没有合法提案”，不是“模型说拿不准”。

## 4. 宿主填什么，模型不能自报什么

解析器只把合法的 `action/patch/reason` 变成 `S4ReviewResult` 的提案部分。以下字段由宿主从本次真实请求/响应填写，**模型响应里不允许出现，出现即额外键拒绝**：

| `S4ReviewResult` 字段 | 提案中的唯一来源 |
|---|---|
| `evidenceCropSha256` | 本次 `request.crop.pngSha256`，且宿主先确认 `pngBytes` 的 SHA-256 等于它；不是模型 echoed hash。模型只看到那张图，绑定由宿主执行。 |
| `usage.startedAt` | 宿主在调用前记录的真实严格时间；沿用现有严格 UTC 口径，不能由模型填。 |
| `usage.latencyMs` | 宿主实测；不使用模型自报，也不把 0 当作未知成功。 |
| `usage.tokenIn`、`usage.tokenOut` | `RecognitionModelResponse` 中由传输层解析出的显式、非负实际用量；缺 usage 时传输已拒绝，不能补 0。 |
| `usage.rawResponseSha256` | 对传输返回的 `rawResponse` 原文字节实际计算 SHA-256；不得用重新拼装摘要替代。 |
| `usage.stopReason`、`usage.error` | 真实传输观察；正常成功才是 `error=null`。失败/未知状态按 §6 处理，不写假成功。 |
| `usage.costUsd` | 只有可信实际计费来源才给非负值，否则 `null`；不得编造。 |
| `usage.cacheHit` | 真实模型调用为 `false`；只有现有 `CachingS4RedPointReviewer` 在真实命中时才可另置 `true`。新适配器不能自称缓存。 |

`S4ReviewResult.usage` 的构造约束仍受现有类型约束（时间非空、非负、64 位小写 hex 等）；这些构造约束不证明字段真实。`ModelProfile` 的模型/版本/提示词哈希/参数/档位也由宿主按实际发送值填，不采用模型自报。

## 5. 错误、未知与“不重试”的边界

真实调用前绝不能用已经知道不实的占位值。提案把所有异常分为以下拒绝类（名字是新提案名，未落代码）：

| 情形 | 提案处置 |
|---|---|
| 模型返回任何 `toolCalls`（即使 `tools=[]` 仍返回），或 `stopReason` 表明工具调用/拒答/内容过滤 | 拒绝整份响应；不执行工具、不静默忽略、不续轮。 |
| 输出截断（例如 `max_tokens`/`length`，即便截出的前缀看起来像 JSON） | 拒绝，绝不按前缀部分解析，不重问。 |
| 非 JSON 文本、Markdown 围栏、裸露解释、BOM/注释、尾随内容、重复键、未知键、版本/`red_point_id` 不符、非法枚举、动作与补丁不匹配、缺字段的事件对象 | 整份协议拒绝；不修复、不截取、不自动重试、不产生 `UNCERTAIN`。 |
| 形状合法但语义不合法（目标事件不存在/id 重复/越界/改 id 或 bbox/引擎白名单拒绝/S3 重验出现新 error 或原触发未解） | 这是**合法提案但引擎拒绝**；交既有引擎给出其原 rejection/回滚与 pending，不提前宣称修正成功。 |
| 模型合法地选择 `UNCERTAIN` 且 `patch:null` | 交引擎记录 `unresolved`，红点继续在 pending；不是页通过，也不是错误重试信号。 |
| HTTP/网络错误、超时、响应缺 usage、原始响应不可得 | **没有可诚实构造的 `S4ReviewResult`/`EvidenceCall`**：本次调用不得进入引擎伪装成成功或 0 用量。W-G05 未闭环；真实接线保持关闭。 |

单次适配器绝不自动发起第二次请求；引擎现有的调用预算/轮次仍由外部保持。`rawResponse` 是实际 provider body；若传输成功但文本协议不合格，也不能伪造 `S4ReviewUsage.ZERO_SHA` 或 0 token；该失败如何无损进入页面证据仍是 W-G05，本提案不规定或偷偷放宽冻结 `EvidenceCall`。

## 6. Q-06 未裁定下的硬拒绝（不因协议出现而解锁）

只给模型一个“严格 JSON 模板”不能使引擎的自动结案/误报/改 event/粗粒度重验变安全。以下边界沿用 v80，不新增实现或授权：

1. **总闸**：在 Q-06 有用户裁定且所需引擎守卫另行设计实现之前，任何真实模型 S4 reviewer、终审、页校核/证据、产品切换都保持关闭。本提案不创建 reviewer，不产生真实调用。
2. **R-04 印刷观察一致性子例**：其身份只在 `Violation.evidence.details` 字符串里，`RedPointTrigger` 无 `details`，`S4ReviewRequest` 无 Violation 列表或结构化子例身份。因此未来任何适配器/解析器都**不能证明某组 R-04 不含该子例**；在结构化身份和 Q-06 策略齐备前，对所有 R-04 组拒绝进入真实校核/用其提案结案，尤其不得接受 `RULE_FALSE_POSITIVE`。
3. **不得接受 note→note 的 `ReplaceEvent` 去迎合印刷字形**来使该子例消失；引擎现有“改 event 后 S3 重验”的粗粒度路径也没有 Q-06 守卫。请求没有足够结构化身份，适配器不能只按 action 选择性清掉它。
4. **引擎内部自动结案**（`resolvedByCurrentState`、`triggersResolved` 的 `code+measure` 匹配）在 reviewer 返回之前/之外发生，适配器拦不住。因此仅靠本协议或 reviewer wrapper **不能**解锁真实引擎；必须先有用户裁定和另立的守卫改动。
5. **不新增 observation 写/删**。本提案的四类补丁没有 observation 变体；未知 `kind` 拒绝。不得放宽 O-05/O-06 或 `RemoveEvent` 观察引用拒绝。
6. **不把 `pendingList.isEmpty()`/`fullyResolved` 当页接受**；没有 `AcceptedPage`、整页证据或产品可用声明。也不把 `ZERO_SHA`/0 token/latency 的失败占位当真实用量。

**用户待决仍未变：Q-06。** 本提案没有替用户回答、没有改 [路线决策简报](V21-ROUTE-DECISION-BRIEF.md) 的待裁定状态。

## 7. 将来调用既有引擎前必须同时满足的门

以下任一缺失，真实 reviewer 仍不可达；不因某个离线测试通过而解除：

| 门 | 前置 |
|---|---|
| P81-G1 | 用户 Q-06 裁定明确；所需 S4/引擎守卫（结构化子例身份、拒绝自动结案/误报/迎合改音符等）另按计划实现并验证。未做到前仅保持关闭。 |
| P81-G2 | W-G07：有供应商+模型+协议绑定的真实最高推理档证据，且确认本次传输真的发送该档；`S4Config.highestReasoningEffort` 的字符串相等和本地默认 `max` 不算证明。终审阶段只能传给真实最高档模型。 |
| P81-G3 | W-G05：传输失败/无响应/缺用量/协议拒绝等怎样无损进入既有 `EvidenceCall`/页证据有明确口径和实现；不得用全零占位、丢账本或只保留成功调用。未解前保持关闭。 |
| P81-G4 | 真实 S4 提示词（新的固定版本）、封闭响应解析、reviewer 适配和调用账目实现完成；协议/拒绝/错误/无工具单次调用有离线测试；host 用实际提示词/参数哈希和真实用量。不能用 S2 提示词冒充。 |
| P81-G5 | 引擎输入来自真实链：W-A 真实 S1 输出、W-B S2 页执行完成且账目可对账、W-C S3 宿主 seed/逐行 carry runner 成功；同一 manifest/line/page 与显式 `ValidationContext`、`carry`、`isFinalLine` 齐备，裁图由未改 `EvidenceCropPlanner` 从匹配的原页栅格生成。缺失/异页/异稿/未决即不调，不能由模型/适配器补值。 |
| P81-G6 | 本轮协议之外的真实页捕获/页 finalizer、S2+S4 证据合并、预算与数据流接线仍按原计划另行完成；不使用 `S4VerificationOutcome.fullyResolved` 当页验收。S5 的 accepted 门槛仍须真实证据，不能回读 Score 或 draft 倒推（D-093/D-094 未修）。 |

其中 P81-G1/G2/G3/G6 是本轮不满足的阻塞项；P81-G4 的协议只是提案、连解析器都不存在。**因此本轮后仍不能发起真实 S4 调用。**

## 8. 示例（仅说明形状，不是可提交结果）

合法 `UNCERTAIN` 响应示例：

```json
{"protocol_version":"guitar-score.recognition.s4-one-shot-response/1","red_point_id":"rp-1","action":"UNCERTAIN","patch":null,"reason":"局部图无法确认该符头，保留待核。"}
```

`CORRECTED` 的 `patch` 形状示例（这里 `event` 仅省略号示意，**实际必须 22 字段完整**）：

```json
{"kind":"replace_event","measure_number":12,"event_id":"n007","replacement":"<complete RecognitionEvent with 22 fields>"}
```

任何示例中的 `<...>` 占位或省略号都不是合法输入；解析器必须拒绝。`RULE_FALSE_POSITIVE` 的语法示例不在此列出为可执行路径——在 Q-06 未裁定前真实调用关闭。

## 9. 机器证据、边界与下一轮

- 只读审计目录：[v81 证据](evidence/route-detector-2026-12-22-v81-s4-one-shot-proposal/README.md)。纯 stdlib 脚本锚定当前 S4/协议/契约/v80 等只读源哈希，核实本提案所引用的字段/构造、四类补丁/三动作/响应 5 键/事件 22 字段、Q-06 与 W-G05/W-G07 仍待，并检查文档中的示例 JSON 和边界短语；它不执行 Kotlin、不运行 Gradle、不联网/调模型。
- **本轮没有**新增 KMP/CLI/契约/规则/模型/产品代码或测试；没有新 D 编号，没有修 D；W-G05/W-G06/W-G07/W-G08/W-G09/W-G10、Q-02/Q-06、D-046–D-095 均保持。未真实识谱、未产页证据、未宣称 K1–K6 或 S4 完成。
- **下一轮 v82**：若仍未有 Q-06 新裁定，只做不接引擎/不产 `S4ReviewResult` 的纯离线协议解析与拒绝分类实现与正反例测试（或继续只读评审该提案）；不写真实 S4 prompt/reviewer/transport、不写用量、不进页证据、不切产品。Q-06 等用户新裁定优先。

## 10. 本轮收尾

- **计划出处**：v80 §7 下一轮 v81；v79 §5；v78 §5/§7；v73 §5/§7；实施计划 v80 下一轮。
- **完成项**：落盘一次性无工具严格 S4 响应协议提案，明确输入映射、5 键顶层/3 动作/4 补丁封闭语法、模型不得自报宿主字段、严格拒绝与不重试、Q-06 硬拒绝、引擎调用前置门和下一轮边界；配只读机器审计与确定性复跑。
- **新登记的问题**：无新产品 D；未修既有 D。Q-06、W-G05、W-G07 等仍待。
- **下一轮计划项**：见 §9（v82；若用户先裁定 Q-06，则按用户决定执行）。
