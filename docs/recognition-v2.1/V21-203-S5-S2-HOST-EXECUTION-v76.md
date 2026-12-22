# V21-203 / S5 · V21-501：W-B 第二段 · S2 宿主逐系统执行与调用账目载体（v76）

日期：2026-12-22。计划出处：[v75 §6 下一轮](V21-203-S5-MODEL-TRANSPORT-v75.md)、[v73 §4/§7 W-B](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v75 下一轮。

> **状态：宿主侧逐系统执行边界和内部调用账目载体已实现，8 条新增离线测试通过；没有接任何产品入口，也没有写 S5 页证据或调用真实模型。** 产品仍走旧识别链。新增类型均为 App `recognition.v21` 内部边界；本轮的 `RecognitionModelTransport` 在测试里是内存脚本替身，时钟是注入的固定 UTC 值。未联网、未调真实模型、未跑真实识谱、未改冻结契约，不宣称 S2 真实端点效果、S3/S4/S5、准确率、速度或 K1–K6。

## 1. 本轮做了什么

按 v75 下一项，在既有 `AgentSystemRecognizer` 和 v75 的 `RecognitionModelHttpTransport` 之上补齐**页级宿主编排**和**每次实际模型调用的宿主观察**：

| 交付 | 文件 | 内容 |
|---|---|---|
| S2 宿主页执行器 | [S2HostPageExecution.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt#L32-L294) | `S2HostUtcClock`、`S2HostModelIdentity`、`S2HostCallRecord`、`S2HostPageRun`、`S2HostPageExecutor`；把真实 W-A `S1RealPageOutput` 交给未改动的 `AgentSystemRecognizer` 按系统顺序执行 |
| 宿主直接观察 | 同上 [§L300-L377](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt#L300-L377) | `ObservingTransport` 只转发 `complete`；记录每次实际调用的 `startedAt`、外层等待时长、响应 usage/原始响应哈希、失败类别，再与未改动 S2 `IdentifyTrace` 逐项对账 |
| 离线测试 | [S2HostPageExecutionTest.kt](../../ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecutionTest.kt#L187-L511) | **8 条**：真实 S1→S2 合成接线、系统顺序与继承、非 pass/空页零调用、篡改 manifest/crop、工具轮 + 解析重问、传输失败、解析耗尽、非法时钟/模型身份 |

未改 `RecognitionModelProtocol.kt`、`AgentSystemRecognizer.kt`、`PitchLinePromptFactory.kt`、`RecognitionContracts.kt`、`PageModels.kt`、`RecognitionPageFinalizer.kt`、v75 传输、W-A 适配器、旧产品路径或构建依赖；没有产品调用点。新边界复用未改动的 core S2 调用器和纯函数编码器，没有新增网络、文件或存储 API。

## 2. 行为口径

### 2.1 接纳条件和系统顺序

- 输入只接受 [S1RealPageOutput](V21-203-S5-S1-REAL-PAGE-OUTPUT-v74.md) 的**同一份** `manifestJson` 与 `manifestSha256`：重算 UTF-8 字节哈希要一致，严格 `PageManifestJson.parse` 后要等于 `outcome.manifest`，再编码要逐字节等于原文；不一致返回 `NotStarted(INVALID_MANIFEST)`。
- 仅 `quality.status == "pass"`、`noStaff == false`、`systems` 非空才进入模型；skipped/reject 返回 `NotStarted(QUALITY_NOT_PASS)`，没有系统返回 `NO_SYSTEMS`。**这些分支调用模型 0 次**。
- 所有系统的裁图在第一次调用前一次性核对：每个 `manifest.systems[i].systemId` 必须有 `crops` 和 `cropPngs`，`GrayPng.encode(crop)` 的 SHA-256 必须等于 manifest 的 `crop_sha256`、字节必须等于 `cropPngs`，宽高必须等于 `crop_size_px`；缺失或任一不符返回 `CROP_MISSING` / `CROP_HASH_MISMATCH`，不先跑前面系统。重复 `systemId` 返回 `INVALID_SYSTEMS`。这同时防止把 S1 内存 page 与另一份裁图/哈希错配。
- **严格按 `manifest.systems` 原列表顺序**执行，不按其他字段重排。首系统 `inherited=null`；后续系统的 `inherited` 只取上一系统 **S2 真实返回 `LineResult` 的 `clef/key/time`**。测试用首个结果 `C3 / -3 major / 6÷8` 证明下一系统收到这个真实继承，而不是硬编码 G2/4÷4/1。
- 每次传给 S2 的模型身份来自显式 `S2HostModelIdentity(modelId, modelVersion?, reasoningEffort)`：空 `modelId`、空串版本（未知必须传 null）或空推理档在构造时拒绝。`modelVersion` 未知保持 null，不由 UI 文案猜；提示词版本/提示词哈希/参数哈希由未改动 S2 调用器从实际提示词和工具 schema 计算；不接收调用方伪造值。`IdentifyConfig` 显式传入，默认值仍由 core 已有定义持有。

### 2.2 结果只有“整页完成”或“失败”，没有部分成功页

- `S2HostPageRun.Completed` 才有 `systems` 与 `lines`；每个系统的 `IdentifyOutcome`、完整 `IdentifyTrace` 与宿主调用账目一起保留。任何 `IdentifyException`（传输失败、工具轮数上限、调用预算、非法工具调用、严格结果解析或重问耗尽）都返回 `S2HostPageRun.Failed`，携带失败前已成功的系统、失败系统的 `kind/message/trace` 与全部已发生调用；`Failed` 没有 `lines` 字段。
- 失败**不伪造成 S3/S4 pending 或成功行**，不继续后面的系统，不触发 S4、页捕获、finalizer、bundle 或 Score。若 S1 `pass` 但 S2 返回的内容仅是现有 `PitchLinePromptFactory` 的 `milestone_pitch_only` 占位，执行器只忠实搬运；它没有把该里程碑子集结果升级成完整识谱，也没有运行 S3 判断占位是否可接受。
- 本轮只包装 `IdentifyException` 为失败结果；`CancellationException` 仍取消传播（外层观察器记录后原样重抛，不吞）；其它未预期程序错误不被伪装为可接受结果。

### 2.3 调用账目载体与 W-G05

`S2HostCallRecord` 对应 **一次实际 `RecognitionModelTransport.complete` 入口调用**，不是只记最终成功那次。`ObservingTransport` 在调用前取注入时钟的 UTC `startedAt`、用 `TimeSource.Monotonic` 量外层等待；成功时记录响应 `inputTokens/outputTokens` 和 `rawResponse` 的 SHA-256；失败时这些 usage/响应哈希明确为 **null（未知）**。然后 `reconcile` 把它和未改动的 S2 `IdentifyTrace.calls` 逐项核对（数量、连续 `callIndex`、成功响应哈希与 usage、失败类别、失败时 trace 的 0 token/null 占位）；不一致直接拒绝整个结果，不能静默拼接假账。

| 账目内容 | 来源/含义 |
|---|---|
| `hostRecordId` | 本页运行内定位，如 `p003/p003-s01/1`；**明确不是冻结 `EvidenceCall.attempt_id` 的命名口径** |
| `systemId` / `cropSha256` | 当前系统身份和已核验裁图哈希；用于把一次 S2 调用归回系统 |
| `traceCall` | 未改动的 `IdentifyCallRecord`：模型/版本/提示词/实际推理档/参数哈希/cacheKey/请求哈希/响应哈希/stop/error/transport `latencyMs` |
| `startedAt` / `hostElapsedMs` | 宿主直接观察的每次调用开始 UTC 时刻与外层等待时长；与 `traceCall.latencyMs` 分列，不混为一项 |
| `observedUsage` | 成功响应实际返回的输入/输出 token；失败为 null。失败时 `traceCall.tokenIn/Out=0` 只是 S2 既有占位，**不外泄为实际用量 0** |
| `observedRawResponseSha256` | 成功响应原文哈希；失败为 null，不用全零 SHA 冒充有响应 |
| `hostCacheHit=false` | 本宿主没有缓存包装器，每次都真正调用了注入的 transport；不代表未来供应商内部行为 |
| `costUsd=null` | HTTP 传输不提供价格/费用；未知就保持 null，绝不写成 0 |

这补了 `IdentifyCallRecord` 没有的宿主侧观察，但 **W-G05 仍未闭环，不写冻结 `EvidenceCall`**。下一段至少要先定清：

1. S2 `kind`（`initial/tool_continue/parse_retry`）怎样映射到冻结 schema 的 `stage` 枚举（`s2_initial/s2_blind/s2_line` 等）；本轮原样保留 `traceCall.kind`，不擅自定 stage 或新增枚举。
2. 多系统/多调用下 `attempt_id` 的确定性唯一命名与和 S4 调用的合并顺序；`hostRecordId` 只用于本轮内部定位，不当契约字段。
3. 传输失败调用的页证据政策：失败没有原始响应可哈希，冻结 `EvidenceCall` 却要求 64 位 `raw_response_sha256` 和非空 token；是否只收成功响应、是否支持失败调用、未知 token 如何无歧义保留，都需单独口径。不能用空响应/全零哈希/0 token 伪造。

在这些口径和实施页级映射前，W-B 账目只在页面运行对象内有效，**不是完整的整页调用/成本证据**；W-G09/W-G10 仍保持 v75 所记。

## 3. 验证实跑

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`；全部本地合成/内存夹具，无网络、模型请求、真实样本准确率。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **106 套件 / 848 测试 / 0 失败 / 0 error / 0 skipped**（v75 105/840；新增 `S2HostPageExecutionTest` **8**） |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（21 executed / 90 up-to-date）；两个模块的 JVM、iOS arm64、iOS simulator arm64、Android main 编译与 core 依赖方向/平台边界检查通过 |

**未做/不宣称**：本轮没有重跑 `core:recognition:jvmTest` 或 CLI 测试（core 源码未改；历史 330/26 不是本轮新执行）；native/Android **测试**未跑（D-090 既有 JVM-only `.format` 阻塞未修），只做编译，不宣称三端测试；不联网、不调真实模型、不跑旧链识别，不证明真实端点能力、真实页准确率或速度。

8 条新增测试逐项覆盖：

1. **顺序与继承**：两系统按 manifest 顺序，首系统 inherited=null、第二只继承首系统实际返回的 C3/-3/6÷8；模型身份与程序算出的提示词元数据绑定；两条账目含系统/裁图/开始时间/usage/原文哈希、费用 null、非缓存。
2. **非 pass/空页**：skipped、reject、pass 但空 systems 都是 `NotStarted`；注入传输零调用。
3. **准入前 fail-closed**：声明哈希错、非法 JSON、非规范 JSON、裁图字节被改、裁图缺失都在零调用时被拒。
4. **工具轮 + 解析重试**：`get_line_hint` 工具响应、坏 JSON 的解析重问、最终合法结果共 3 次调用全部入账，kind/usage/开始时间/请求消息轮次均对；trace 工具记录保留。
5. **传输失败**：首系统成功后第二系统传输失败 → `Failed`，只保留首系统在 `completedBeforeFailure`；两次调用都在账目，失败调用 usage/raw 明确 null、cost null、trace 的 0 token 不被当成实际用量；传输层不自动重试。
6. **解析耗尽**：两次真实响应均消耗 token 但都不是合法结果 → `Failed(INVALID_LINE_RESULT)`、`completedBeforeFailure` 空；两调用保留真实 usage 与原文哈希，不伪装成页成功。
7. **非法时钟/模型身份**：空 modelId/空串 modelVersion/空推理档构造拒绝；非法 UTC 时间不调用 delegate、返回失败且无实际 usage。
8. **真实 W-A → W-B 接线**：从合成两谱表解码页实际跑未改动 `S1RealPageProducer.produce`，把真实产出的 manifest/crops/PNGs 交给执行器，两系统顺序、裁图哈希一致、第二继承首系统结果；仍是合成输入/脚本响应，不是模型/S3/S4/S5/产品验收。

## 4. 机器证据与边界

- [v76 审计目录](evidence/route-detector-2026-12-22-v76-s2-host-page-execution/README.md)：只读 stdlib 脚本读取并固定新增实现/测试与 11 个未改旧文件哈希；检查页入口/顺序/继承/失败形状/未知 usage/费用 null/时钟/前置核验/无网络文件打印/finalizer 调用；扫描生产源码断言 5 个新符号只在自身文件声明、产品调用 0；实读本轮 App JUnit XML 核对 106/848/0/0/0 与新增 8 个用例名。脚本不运行 Gradle、不写工作区、不联网、不调模型。
- 脚本 SHA-256 `3e9b9ab97d2bb55cd47ded5c221387a38eb70844a50bd2f5ed047a577380a688`，单行 JSON SHA-256 `4e9eb0a9104ffe256fac11119145c4605e11baf4dc44fee27c0ef8d6e3287312`；从仓库根与 `/tmp` 两处运行 stdout 逐字节一致、stderr 空。
- **不改冻结契约**：`RecognitionContracts.kt`、`RecognitionModelProtocol.kt`、证据 schema、页模型/页 finalizer/协议哈希未变；没有新增 schema 字段、wire 版本、依赖或 `core` 改动。新账目是 App 内部对象，不是 `RecognitionEvidence`、`EvidenceCall` 或 `AcceptedPage`。
- **新登记问题**：无新产品缺陷 D；W-G05 仍是接线待决（本轮落宿主观察载体，不闭环页证据映射），W-G06–W-G10 保持。D-046–D-095、Q-02/Q-06 保持；没有修复任何 D。

## 5. 下一轮（v77 / W-B 第三段，仍不切产品）

沿 v73 W-B 继续处理 W-G05 的页证据交接：先只读核对冻结 `recognition-evidence.schema.json` 的 `EvidenceCall`/`EvidenceTotals` 与现有 S4 `toRecognitionEvidence`、页 finalizer 校验，明确 `stage`、`attempt_id`、失败调用和未知 token/cost 政策能否由现有契约无歧义承载；再只在 `ios/app/.../recognition/v21` 内实现**有界、离线可测的 S2 宿主账目向证据调用的投影/合并候选**及独立一致性测试（不接 finalizer/bundle/页捕获、不写磁盘证据、不切产品）。若现有契约无法表达失败或未知 usage 且必须修改冻结字段，先停报口径，不擅自改；正常可定的工程细节按既定路线落地，不把 W-G09/W-G10 或真实校核误报为已做。真实模型调用须另按既定质量路线与预算，仍不在此段自动发请求。

## 6. 本轮收尾

- **计划出处**：`V21-203-S5-MODEL-TRANSPORT-v75.md` §6、`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §4/§7 W-B（第二段）、`IMPLEMENTATION-PLAN.md` v75 下一轮。
- **完成项**：App 内部 `S2HostPageExecutor` 逐系统顺序执行/真实前一行继承/准入前裁图与 manifest 校验/无部分成功页；`S2HostCallRecord` 宿主调用账目载体（直接观察时间、usage、raw 哈希、未知保持 null、费用 null、与 S2 trace 对账）；8 条新增离线测试、App JVM 106/848、全目标编译/依赖检查通过；单行机器证据与文档落地。
- **新登记的问题**：无新产品 D；W-G05 页证据映射与失败/未知表示待定，W-G06–W-G10 保持。
- **下一轮**：v77 / W-B 第三段，先核对冻结 evidence schema 与 S4 证据映射，再做 S2→EvidenceCall 的离线候选投影/合并测试；不改冻结契约/不写 S5 页证据/不切产品。
