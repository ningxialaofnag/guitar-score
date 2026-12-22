# V21-203 / S5 · V21-501：W-C 第十二段 · 有界一次性 S4 reviewer 适配器（v89）

日期：2026-12-22。计划出处：[v88 §6](V21-203-S5-WC-S4-R04-AUTOMATIC-CORRECTION-v88.md)、[v87 §4](V21-203-S5-WC-S4-EFFECTIVE-PROFILE-v87.md)、[实施计划](IMPLEMENTATION-PLAN.md) v88 下一轮。

> **状态：已实现 app `internal` 的有界一次性 reviewer 适配器和 5 条离线测试；未接真实 HTTP/模型、未改引擎、未切产品。** 本轮把 v88 协议三段（请求工厂、严格响应解析、补丁映射）与 v87 有效 profile 绑定串到一个可替换 reviewer 上，并用脚本化 transport 打通“引擎→适配器→v2 解析→映射→R-04 自动修正→重验”的离线链路。W-G05/W-G07 等门禁未闭，真实链路继续关闭。

## 1. 实现

新增 [`S4OneShotReviewer.kt`](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S4OneShotReviewer.kt)（app `internal`、commonMain）：

- 注入 `RecognitionModelTransport`、`S2HostUtcClock`、`S4OneShotRequestConfig`（默认 v86 默认值）、允许 stop 集合与最大响应字符数；实现 `S4RedPointReviewer`。
- 与引擎 binder 采用同一 config：
  1. `S4OneShotRequestFactory.prepare(request, config)` 恰好一次；
  2. 若 `prepared.request.model != request.model`，抛 `profile_mismatch`，不调用 transport；
  3. 取 `clock.nowUtc()` 并用现有 `S2HostUtcFormat.isValid` 校验，不合法抛 `invalid_clock`；
  4. 只调用 `transport.complete(prepared.request)` 一次；取消原样抛出，其他异常归 `transport_failed`，不把异常消息当结果或泄露到结果。
- 响应门禁（全部不通过伪造成功/UNCERTAIN）：
  - `toolCalls` 非空 → `tool_calls`；
  - stop 为 null 或不在 `{stop,end_turn,stop_sequence}` → `stop_reason`（截断、工具调用、内容过滤等都不在允许集）；
  - raw 为空 → `raw_response_empty`；
  - `inputTokens <= 0 || outputTokens <= 0` → `usage_unknown`：`RecognitionModelResponse` 的默认 0 不能区分“真实 0”和“没填”，按未知拒绝，不写 0 占位；
  - 文本经 v2 `S4OneShotProposalParser.parse(response.text, expectedRedPointId = request.redPoint.id)` 严格解析，拒绝时抛 `proposal_rejected` 并带拒绝码/path，绝不降级为 UNCERTAIN。
- 接受时用 `S4ProposalPatchMapper` 转成 `S4Patch` 并返回 `S4ReviewResult`：
  - 动作/补丁/理由取模型提案；
  - `evidenceCropSha256 = request.crop.pngSha256`（宿主事实，不让模型回显决定）；
  - usage：开始时间取宿主 UTC、延迟/token 取本次 `RecognitionModelResponse`、raw hash 对真实 `rawResponse` 字节计算 SHA-256、stop 取响应、`error=null`、`costUsd=null`（无可信费用口径）、`cacheHit=false`。
- 新增内部 `S4OneShotReviewException(code, rejectionCode, rejectionPath, cause)` 仅作失败分类；**不是**可入正式证据的调用记录。W-G05 未解前不得接真实页捕获。

## 2. 边界与 W-G05 的真实风险

- 本适配器只在测试中由 `ScriptedS4Transport` 驱动；生产源码中没有构造或调用点，没有引用 `RecognitionModelHttpTransport` 或真实模型配置，没有网络/线程/平台 API。
- **失败调用不能写正式证据**：适配器遇传输失败/缺 usage/坏响应只抛异常；但现 `S4VerificationEngine.attempt` 捕获 reviewer 异常仍会写 `ZERO_SHA/token=0` 占位 `EvidenceCall`（v84 的 W-G05）。因此**在 W-G05 口径和失败隔离实现前，本适配器不得接真实引擎/页捕获**；本轮离线成功链路没有触发该路径，不宣称失败证据已安全。
- 真实最高推理档证据（W-G07）、真实 S3 seed（W-G06）、真实传输/产品接线仍缺；本适配器不证明供应商收到最高档或使用了真实模型。

## 3. 测试与实测

新增 [`S4OneShotReviewerTest.kt`](../../ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S4OneShotReviewerTest.kt) **5 条**（全离线合成 `ScriptedS4Transport`）：

1. `adapterAndEngineAutoCorrectR04ThroughOneStrictOfflineCall`：真实 `S4VerificationEngine` + 适配器 + 脚本 transport；一条 `CORRECTED replace_accidental_observation` 响应把 R-04 冲突的印刷 glyph 修为 natural，音符 alter 保持 0，重验无违规、`fullyResolved`；`EvidenceCall` 的 promptVersion/promptHash 与发送请求一致，raw SHA 等于脚本 raw 字节哈希，tokenIn=123/tokenOut=45/latency=17/cost=null/stop=stop/error=null/cacheHit=false；transport 恰 1 次、tools 空。
2. `requiresSameConfigBoundProfileBeforeCallingTransport`：默认请求可过且恰 1 次；引擎按默认配置绑定而适配器用非默认 config → `profile_mismatch`、transport 0 次；按同一非默认 config 绑定的请求 → 1 次且实际 `maxOutputTokens=2048, temperature=0.2`。
3. `invalidClockIsRejectedBeforeTransport`：不合法 UTC → `invalid_clock`、0 次调用。
4. `unsafeOrUnknownResponsesAreRejectedWithoutFabricatingAReviewResult`：工具调用、截断 `max_tokens`、stop=null、空 raw、输入/输出 token=0、Markdown 围栏、模型多报 usage 额外根键分别拒绝并核对拒绝码；无任何伪成功/UNCERTAIN。
5. `transportFailureIsCategorizedWithoutLeakingItsMessageAsAResult`：transport 抛带敏感文案异常 → `transport_failed`，异常 message 仅分类码，不出现原细节。

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :ios:app:jvmTest --tests 'com.guitarscore.app.recognition.v21.S4OneShotReviewerTest' --rerun-tasks` | **BUILD SUCCESSFUL**，5/5 |
| `./gradlew :core:recognition:jvmTest :ios:app:jvmTest --rerun-tasks`（分两条命令本轮实跑） | core **30 套件 / 376 测试 / 0/0/0**；App **109 套件 / 882 测试 / 0/0/0**（v88 877 + 新 5）；`S4OneShotReviewerTest` 5/0 |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**；111 tasks（25 executed / 86 up-to-date）；core/App 的 JVM、两个 iOS 目标、Android main 编译与依赖检查通过 |

未跑 native/Android **测试**（既有 D-090 JVM-only 测试阻塞），只做编译；未跑真实模型、真实 HTTP、真实识谱、S4/S5 页证据或产品入口，不宣称准确率、速度或 K1–K6。

## 4. 审计与边界

- [v89 审计目录](evidence/route-detector-2026-12-22-v89-s4-one-shot-reviewer/README.md)：纯 Python 标准库只读脚本，固定 **10** 个输入 SHA-256，**94 条断言通过**；不跑 Gradle/Kotlin、不联网、不调模型、不写工作区。
- 核对适配器只注入 transport/clock/config，顺序为 prepare→profile 相等→时钟→唯一 transport 调用；prepare/transport/parse/map 各一次；拒绝条件、usage/证据字段全部来自宿主/本次响应，cost=null/cacheHit=false；不采信模型自报 usage/hash/model。
- 核对真实 HTTP 传输/网络/平台引用 0，适配器生产构造/调用 0（除自身声明），测试只用脚本 transport；核心 v88 文件与模型协议哈希未改。
- JUnit：core 30/376/0/0/0，App 109/882/0/0/0，新类 5/0。脚本 SHA-256 `13a30714346958f2474b9ca38ed07434b881276d5f911f3dec3b5231ca4bc6f0`；单行 JSON SHA-256 `8c4a7c08d62631a87389a0274c3863ad10130002e9c31b0e830f702b9f63ea70`；`py_compile` 通过并清缓存，仓库根与 `/tmp` 输出逐字节同。
- 无新产品 D、无 D 修复；W-G05/W-G06/W-G07/W-G08/W-G09/W-G10 保持，D-046–D-095 原样；真实 S4/产品继续关闭。

## 5. 本轮收尾与下一轮

- **计划出处**：v88 §6 下一轮 v89；[实施计划](IMPLEMENTATION-PLAN.md) v88 下一轮。
- **完成项**：有界一次性 S4 reviewer 适配器（同 config 校验有效 profile、一次 transport、严格 stop/tool/raw/usage/parser/mapper 门、宿主填账目）；5 条离线测试，其中 1 条打通真实引擎的 R-04 自动修正；core/App JVM 全绿与跨目标编译通过；文档与只读审计落盘。
- **新登记的问题**：无新产品 D、无修复。W-G05 仍阻断真实接线：现引擎异常分支仍写 ZERO_SHA/0 token 占位，本适配器的失败只抛异常；W-G07 真实最高档证据等仍缺。真实模型/产品未接。
- **下一轮 v90 / W-G05 失败隔离口径（不改冻结契约的 W05-A 候选）**：只读核对并设计最小失败隔离边界：任一传输失败/未知 usage/协议拒绝必须使该次校核不生成正式 `EvidenceCall` 占位、不产 AcceptedPage/页证据，失败保留在重试/诊断状态，其他已成功调用不丢账；再纯离线实现纯函数/结果类型或适配器+前置编排测试。若必须改冻结 `EvidenceCall` 或无法在现有类型内无损表达失败，则停报决策，不偷偷改 schema/不接真实链路。
