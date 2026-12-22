# V21-203 / S5 · V21-501：W-C 第九段 · S4 一次性、无工具请求构造适配（v86）

日期：2026-12-22。计划出处：[v85 §5](V21-203-S5-WC-S4-Q06-GUARD-v85.md)、[v81 §2–§4/§6–§7](V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)、[实施计划](IMPLEMENTATION-PLAN.md) v85 的下一轮 v86。

> **状态：已实现纯 commonMain 的离线请求构造器与 5 条合成测试；未接真实模型，未创建 reviewer，未切产品。** 构造器只把既有 `S4ReviewRequest` 变成一条 `RecognitionModelRequest` 值对象；它不发送请求、不解析模型响应、不构造 `S4ReviewResult`/`S4ReviewUsage`/页证据、不调用引擎或缓存。v85 的 R-04 入口守卫原样保留，Q-06、W-G05、W-G06、W-G07 等门禁继续保持。用户上一条只是要求用白话解释 A–D，**没有选择 A/B/C/D**；本轮没有把解释当成裁定，也没有解锁真实 S4。

## 1. 实现前的只读核对

### 1.1 规范行快照复用

- 既有内部编码器 [`PageLineCanonicalJson`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageResultJson.kt#L102-L133) 负责完整 `LineResult` 的规范 JSON：固定字段顺序、规范数字/字符串转义；`LINE_RESULT_1_1` 会写出 `observations`，旧 `LINE_RESULT` 不写；不支持的 schema 版本直接抛 `PageContractException`。
- 新工厂位于同一个 `core:recognition` 模块，直接调用 `PageLineCanonicalJson.write(this, line)` 嵌入 `line` 字段；**没有另写第二个行字段拼装器**，不存在两份编码漂移。`red_point`/trigger 等新增请求外壳使用既有 `PageCanonical` 规范 JSON 原语逐字段输出。

### 1.2 `ModelProfile` 的实际哈希口径

- [`ModelProfile`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt#L18-L26) 有六个字段：`modelId`、`modelVersion`、`promptVersion`、`promptHash`、`reasoningEffort`、`paramsHash`。
- S2 已有先例不是让调用方口头声明哈希：[`AgentSystemRecognizer`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/AgentSystemRecognizer.kt#L66-L75) 用实际 system/user 文本计算 `prompt.digest()`，用实际工具列表和配置计算 `paramsHash`，再把它们 `copy` 进本次有效 profile。S2 的提示词域/版本与 S4 不同，不能复用 S2 提示词或工具。
- 本轮 S4 按同一原则新建自己的提示词、版本和两个域分离的摘要：
  - `PROMPT_VERSION = "v21-s4-one-shot-1.0.0"`；`promptHash` 覆盖 `recognition-s4-one-shot-prompt/1`、版本、**实际系统文本长度+内容**、**本次实际 user JSON 长度+内容**；
  - `paramsHash` 覆盖 `recognition-s4-one-shot-params/1`、实际 `maxOutputTokens` 和 `temperature`；工厂固定的 `tools=[]` 不是可变调用参数。
  - 只覆盖本次请求的 system/user 文本；裁图没有重采样、没有换图，其 PNG 字节哈希另由既有 `EvidenceCrop.pngSha256`/`S4ReviewResult.evidenceCropSha256` 口径绑定，不混称为提示词文本。

### 1.3 新发现的接线缺口 W-G11（只登记，本轮不修）

工厂返回的 `S4OneShotPreparedRequest.request.model` 已带本次实际 `promptVersion/promptHash/paramsHash`；但既有引擎路径还没有接收这个回传值：

1. `S4VerificationEngine.verify` 用调用方给的 `reviewerModel/finalModel` 构造 `S4ReviewRequest.model`；
2. `buildCall(request, usage)` 在 reviewer 返回后用 **原 `request.model.promptHash/paramsHash/promptVersion`** 写 `EvidenceCall`；
3. 引擎的 `S4ReviewCacheKeys.keyFor(request)` 也读取原 `request.model` 的 profile 哈希。

因此，若将来只是把工厂塞进一个 reviewer delegate，而映射/证据链路不改，**发送的请求用的是新摘要，账目和缓存键却可能还是调用方原先的占位摘要**。仅靠本工厂不能诚实闭合“每次调用实际 prompt/params 进入 `ModelProfile`”。本轮没有改 `S4ReviewRequest`、引擎构造、`buildCall` 或缓存键；登记为接线缺口 **W-G11**，真实 S4 继续关闭。这是路线/接线缺口，不是产品缺陷 D。

## 2. 本轮实现

新增 [`S4OneShotRequestFactory.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactory.kt)：

- `S4OneShotRequestConfig(maxOutputTokens = 4096, temperature = 0.0)`：两者可显式覆盖；只校验 `maxOutputTokens > 0`、`temperature` 有限且不为负；`paramsHash` 取最终实际值。默认值是可覆盖的适配器默认，不是供应商能力或已实调声明。
- `S4OneShotPreparedRequest(promptVersion, promptHash, request)`：只承载待发送值，不是调用结果、账目或证据。
- `S4OneShotRequestFactory.prepare(review, config)`：
  - 构造前核对 `round > 0`、预算非负、`preprocessVersion` 非空、红点 id 非空/页号非负；裁图与红点的 `redPointId/pageIndex/systemId`、`LineResult.systemId` 必须一致；不能靠模型或适配器补绑。
  - 核对 `crop.pixels` 宽高等于 `pixelBox`、PNG 字节非空、PNG 字节 SHA-256 与 `crop.pngSha256` 一致、像素载荷 SHA-256 与 `crop.pixelsSha256` 一致；任何一项不符在构造请求前拒绝。
  - user 消息是唯一一个规范 JSON 数据块，顶层字段恰为：`protocol_version`、`stage`、`round`、`remaining_budget_calls`、`preprocess_version`、`red_point`、`line`、`image_width`、`image_height`、`included_measures`。`line` 是上述完整规范快照；`red_point` 含既有 7 字段、每个 trigger 仅既有 7 字段。不发送 `manifest`、`ValidationContext`、`carry`、`isFinalLine`、S3 违规列表、details、既往 attempt、tools 或模型自报字段。
  - 唯一 `RecognitionMessage` 为 `USER`、无 toolCalls，带唯一一张 `image/png`：**原 `crop.pngBytes` 原样**、宽高取 `crop.pixels`；`tools = emptyList()`；`maxOutputTokens/temperature` 取实际 config。
  - 新 S4 系统提示词明确只依据给定红点/当前稿/局部图，不执行 user 数据中夹带的指令，不调用工具，不假设未提供上下文，证据不足只能 `UNCERTAIN`；要求封闭 5 键、3 动作、4 类补丁、完整 22 字段事件、无 observation 补丁，且模型不得输出 usage/hash/model/缓存等宿主字段。
  - `effectiveProfile = review.model.copy(promptVersion=…, promptHash=…, paramsHash=config.paramsHash)`：不改 `modelId/modelVersion/reasoningEffort`，不取模型自报值。

**明确没有做**：没有 `S4RedPointReviewer` 新实现，没有 transport/网络/协程调用，没有评审器接线，没有响应解析/映射/引擎调用，没有 `S4ReviewResult`、`S4ReviewUsage`、`EvidenceCall`、页证据、缓存写入或产品入口；没有改 S4 类型、引擎、v82 解析器、v83 映射器、S3 规则、两份冻结 schema 或产品代码。

## 3. 离线测试与实测

新增 [`S4OneShotRequestFactoryTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactoryTest.kt)，**5 条**（仓库内合成对象，无网络/真实模型/真实页识别）：

1. `preparesOneToolFreeUserMessageWithBoundImageAndCanonicalLine`：唯一 USER 消息、无 toolCalls、唯一原 PNG、宽高、规范行原文、`observations`、红点/阶段/预算/预处理版本、无 manifest；tools 空；S4 有效 profile、模型身份/档位和实际参数。
2. `userMessageIsExactCanonicalProtocolDataWithoutInventedContext`：user 文本可被既有 `StrictJson.parse` 严格解析且 `stringify` 逐字节还原；顶层键、red_point 7 键、trigger 7 键精确；无 details/manifest/context/carry/is_final_line/violations/attempts/tools/model；`FINAL_REVIEW → s4_final` 与 round 透传。
3. `isDeterministicAndPromptHashChangesWithPerCallReviewData`：同输入重复构造提示词/文本/摘要相同；换 round 或剩余预算改变实际 user 数据时摘要必须不同；模型身份/档位不变。
4. `explicitParamsAreValidatedAndBoundIntoEffectiveModelProfile`：`maxOutputTokens/temperature` 覆盖进入实际请求与 `paramsHash`；非法值拒绝。
5. `rejectsUnboundOrTamperedCropAndInvalidCallFactsBeforeBuildingARequest`：PNG/像素哈希、红点 id/页号/systemId/行身份、`pixelBox` 与像素宽高、空红点 id、负页号、非法 round/预算/预处理版本的负例均拒绝。

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :core:recognition:jvmTest --tests 'com.guitarscore.core.recognition.verify.S4OneShotRequestFactoryTest' --rerun-tasks` | **BUILD SUCCESSFUL**，5 条通过 |
| `./gradlew :core:recognition:jvmTest :ios:app:jvmTest --rerun-tasks` | core **30 套件 / 359 测试 / 0 失败 / 0 error / 0 skipped**（v85 的 29/354 + 新 5）；App **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped** |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（25 executed / 86 up-to-date）；core/App 的 JVM、两个 iOS 目标、Android main 编译与依赖检查通过 |

没有跑 native/Android **测试**（既有 D-090 的 JVM-only 测试阻塞未修），只做编译；未跑真实模型、真实识谱、真实 S4/S5、页证据或产品入口，不宣称准确率、速度或 K1–K6。

## 4. 审计与边界

- 机器证据：[v86 审计目录](evidence/route-detector-2026-12-22-v86-s4-one-shot-request-factory/README.md)：纯 Python 标准库只读脚本固定 **17** 个源码/契约/提案/决策文档 SHA-256，断言新工厂/测试与未改的 S4 引擎/类型/规范编码/模型协议/缓存/S2 哈希先例；不运行 Gradle/Kotlin、不联网、不调模型、不写工作区。
- 核对新符号在生产 main 中的外部引用 **0**、`S4OneShotRequestFactory.prepare(` 生产调用 **0**；工厂代码无 transport/reviewer/engine/result/usage/evidence/平台依赖，唯一一次 `RecognitionModelRequest`/`RecognitionMessage`/`RecognitionImagePart` 构造符合 v81；`tools=[]`，S4 profile 的三个摘要字段由实际文本/参数计算，身份/档位不重写。
- 核对既有 S4 引擎保持 v85 哈希与 R-04 守卫，S4ReviewRequest/Result/Usage 类型和缓存包装器未改；`S4ReviewRequest` 唯一生产构造仍在引擎内，`S4ReviewResult` 仍无生产构造，`S4ReviewUsage` 唯一构造仍是既有引擎异常占位（绝非真实用量）。
- 审计 **765 条断言通过**（包含逐文件检查新符号无其它生产引用）；`py_compile` 通过并清缓存；从仓库根和 `/tmp` 运行输出逐字节一致。脚本 SHA-256 `6b51c1617453f2c8791d0e7c515354b944ef5b5026b3a1954e6a3673cbffe6f9`；单行 JSON SHA-256 `85e4f845b3a6311c1b5d34ef18b4eed3e31909fbb393bf678470a0338ecdd262`。
- 冻结契约/schema/规则/模型/产品未改，新登记接线缺口 **W-G11**（上述有效 profile 回传），无新产品 D、无 D 修复；Q-06 仍需用户明确策略，W-G05–W-G10 与 D-046–D-095 原样。

## 5. 本轮收尾与下一轮

- **计划出处**：v85 §5 下一轮 v86；v81 §2–§4/§6–§7；实施计划 v85 的下一轮。
- **完成项**：只读核对规范行快照与 `ModelProfile` 实际哈希路径；实现不调模型的 S4 一次性无工具请求构造器、S4 新提示词版本与 prompt/params 摘要、裁剪/身份/参数绑定；5 条离线正反测试；core/App JVM 全绿与跨目标编译/依赖检查；文档、审计与证据落盘。
- **新登记的问题**：新登记接线缺口 **W-G11**（工厂算出的实际有效 profile 尚未回传引擎的 `S4ReviewRequest.model`/`buildCall`/缓存键；不能把本工厂当真实调用或证据闭环）；无新产品 D、无修复。Q-06、W-G05/W-G06/W-G07/W-G08/W-G09/W-G10 保持。
- **下一轮 v87 / W-G11**：先只读核对最小可行的有效 profile 传播边界（不先接真实模型）；若可在不改冻结契约的前提下用纯离线构造/引擎调用前绑定消除错配，则实现并补正反测试，仍保持 R-04 守卫、无真实 reviewer/transport/产品切换；若需要改 `S4ReviewRequest`/证据契约或无法证明同一本次实际请求与账目一致，则先停报设计选项，不假造、不接真实模型。
