# V21-203 / S5 · V21-501：W-B 第三段 · S2 宿主账目到证据调用的投影与合并候选（v77）

日期：2026-12-22。计划出处：[v76 §5 下一轮](V21-203-S5-S2-HOST-EXECUTION-v76.md)、[v73 §4/§7 W-B](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v76 下一轮。

> **状态：有界实现、15 条新增离线测试通过，仍未接产品。** 新代码只在 `ios/app/.../recognition/v21` 内部，把 v76 的宿主调用账目投影为冻结 `EvidenceCall` DTO，并可生成 S2+S4 调用顺序的合并候选。没有构造 `RecognitionEvidence`、页包、`PageLineOutcome`、`AcceptedPage` 或 `Score`，没有调用页 finalizer，没有写磁盘证据，没有联网或调用真实模型，没有改冻结契约、规则、旧识别链或产品入口。

## 1. 冻结契约与既有代码只读核对

先核对 [recognition-evidence schema](../../contracts/recognition/schema/recognition-evidence.schema.json)、[EvidenceCall DTO](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt#L306-L327)、S4 证据/页 finalizer 映射和最终校验，再写投影：

| 核对点 | 冻结事实 | 对本段的影响 |
|---|---|---|
| `EvidenceCall` 形状 | 20 个字段的封闭对象；`stage` 只允许 `s2_initial / s2_blind / s2_line / s4_review / s4_final / s4_second_opinion` | 不新增 `kind`、工具轮、重试轮字段；不改枚举 |
| 原始响应 | `raw_response_sha256` 必填，64 位小写十六进制，不能为 null | 传输失败没有响应可哈希，**不能写成空串或全零哈希**；契约无法表达 |
| token | `token_in/token_out` 为 `integer ≥ 0`（没有 null/unknown） | 传输失败时未知 token 不能写 0；只有实际观察到的 token 才可投影，已知 0 合法 |
| 费用 | `EvidenceCall.cost_usd` 与 `EvidenceTotals.cost_usd` 均允许 null；finalizer 遇任一 null 就整页总费用 null | HTTP 传输不提供价格时保持 null 是契约允许的，不写 0 或部分和 |
| 错误 | `error` 允许 string 或 null；`stop_reason` 允许 string 或 null | 已拿到响应、但调用器标了错误（如工具轮上限）的调用可以表达，不能把“有响应但失败”与“无响应传输失败”混为一谈 |
| S4 证据来源 | `S4VerificationOutcome.toRecognitionEvidence()` 和 `toPageLineOutcome()` 原来只取 S4 `ledger.calls`，不含 S2 `IdentifyTrace.calls` | 合并必须显式接；不能把 S2 调用的缺失当成没有发生 |
| finalizer | 除逐行检查/规范化外，按 `outcomes` 顺序收集各 `calls`、汇总 token/费用、拒绝重复 `attempt_id`，不查 stage/kind 的细分语义 | 合并候选按系统顺序说明确定的拼接次序；真正接入 finalizer 仍留 W-D |

**结论：** 有完整响应哈希与实际 token 的调用可由现有字段无假造地承载；**传输失败、工具调用失败但无响应、token 未知这三类没有被冻结契约无损表达**。本轮不申请改契约，采用整份 fail-closed：任一不可表达调用出现，就不返回任何部分 `EvidenceCall` 候选。

## 2. 已实现的有界范围

| 交付 | 文件 | 内容 |
|---|---|---|
| 投影与合并候选 | [S2HostEvidenceProjection.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjection.kt) | `S2HostEvidenceCallProjection`、18 个拒绝码的 `S2HostEvidenceBlocker`、`S2HostEvidenceProjector`、`S2HostEvidenceMerger`；不产生整份证据 |
| 离线测试 | [S2HostEvidenceProjectionTest.kt](../../ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S2HostEvidenceProjectionTest.kt) | 15 条全合成 `S2HostCallRecord`/`EvidenceCall` 夹具；无网络、文件、模型、真实识别或产品状态 |
| 极小可见性改动 | [S2HostPageExecution.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt#L380-L403) | 仅把既有 `S2HostUtcFormat` 从 `private` 改为 `internal`，让投影复用同一严格 UTC 校验；行为不改，v76 逻辑保持 |
| 只读机器证据 | [审计脚本与报告](evidence/route-detector-2026-12-22-v77-s2-evidence-projection/README.md) | 固定新实现/测试、变更宿主文件与 12 个未改契约/依赖文件哈希；核对字段事实、拒绝路径、无产品调用、JUnit 计数 |

新增代码是 `commonMain` 纯对象/纯函数，只消费 v76 已经生成并核对过的 `S2HostCallRecord`，以及显式交付的 S4 `EvidenceCall` 列表。它不读取 manifest/裁图、不再次调用 S1/S2/S3/S4、不持久化任何对象。

## 3. 候选口径（内部政策，不改冻结契约）

### 3.1 stage 映射

冻结枚举没有工具轮/解析重问的细分值，因此本内部候选只做下表的粗粒度映射，并把原始 `traceCall.kind` 继续留在 `S2HostCallRecord` 账目中：

| v76 `traceCall.kind` | 候选 `stage` | 说明 |
|---|---|---|
| `initial` | `s2_initial` | 该系统的首个 S2 识别调用 |
| `tool_continue` | `s2_line` | 同一行识别内部的工具续轮 |
| `parse_retry` | `s2_line` | 同一行识别内部的解析重问 |
| 其他 | **整份拒绝** `UNMAPPED_CALL_KIND` | 不猜、不回退 |

`s2_blind` 不被这个执行器/投影生成（独立盲读不是 v76 的 `S2HostPageExecutor` 所做的事）。该映射是本段有界候选的 host 政策，不声称冻结枚举已被重新定义，也不声称 `EvidenceCall` 保留了工具续轮与解析重问的区别。

### 3.2 attempt_id / 时间 / token / 费用

- `attempt_id = "s2-<systemId>-<stage>-c<callIndex>"`，例如 `s2-p003-s01-s2_initial-c1`。由程序确定性计算，**不使用**内部定位 `hostRecordId` 冒充；同页重复即阻塞。S2 的四名组成部分与 S4 既有 `s4-...` 前缀区分。
- `started_at` 取宿主直接观察的 `startedAt`，复用 `S2HostUtcFormat` 的严格 RFC3339 UTC（含真实日历日校验），格式/日期不合法拒绝。
- `latency_ms` 取 transport 的 `traceCall.latencyMs`，与 S2 trace/既有证据口径一致。宿主的 `hostElapsedMs` 是外层等待，契约没有第二字段，**不覆盖或混写**为 `latency_ms`；该差异留在宿主账目。
- `token_in/token_out` 只取 `observedUsage`，并要求与 `traceCall.tokenIn/Out` 相等；负值、缺失或与 trace 不一致拒绝。实际观察到的 0 合法，不把未知写 0。
- `cost_usd` 保持 `record.costUsd`，本宿主传输未提供价格所以为 null；不外推价格、不估算、不写 0。
- `cache_hit` 取宿主直接观察的 `hostCacheHit`（v76 为 false）；`model/version/prompt/params/cacheKey/stopReason/error` 从已核对的 trace 搬运并校验形状，不接收模型自报的替代值。
- 输入按系统连续块校验：同一系统首次 `callIndex=1`，之后逐个 +1；系统离开后又出现算非连续。整页顺序保持 v76 原顺序。

### 3.3 可表示与阻塞

**能投影：**

- 有实际响应：`observedRawResponseSha256` 为合法 64 位小写十六进制且等于 `traceCall.rawResponseSha256`，`observedUsage` 非负且等于 trace 的 token；
- 有上述实际响应、但 `traceCall.error` 非空或 `stopReason` 表明不是正常终止（如 `tool_round_limit`）：允许，保留 non-null error/stop_reason，说明“响应存在但调用失败”，仍不得把它当页成功或通过 finalizer；
- 已知零 token 与 `cost_usd=null`：按契约原样保留。

**整份阻塞、不返回部分候选：**

- 空账目；
- 传输失败、无原始响应哈希、或观察到的 usage 缺失；
- 响应哈希/token 与 trace 不一致、非法十六进制/UTC/负数/模型/提示词/参数/缓存元数据；
- 未知 `kind`、错误的 `callIndex` 起点或顺序、同一系统调用块被打断；
- 给定 S2 清单后无法证明每个调用可映射。

18 个稳定阻塞码见源码 `S2HostEvidenceBlockerCode`。阻塞结果保留可定位的 `recordIndex`（跨调用问题为 null）与白话 `detail`，不回传可被误用的部分列表。

### 3.4 与 S4 调用的合并候选

`S2HostEvidenceMerger.merge(s2Records, s4Calls)` 只在 S2 投影完全成功后才处理 S4：

1. 按 S2 账目中系统首次出现的顺序枚举系统；
2. 每个系统先放该系统全部 S2 调用（保持原序），再放输入中声明的该系统全部 S4 调用（保持输入相对次序）；
3. 无 S4 调用合法；
4. S4 `attempt_id` 空、S4 内部重复、与 S2 或另一 S4 冲突、S4 `system_id` 为 null 或不是本页 S2 系统，整份阻塞；
5. 任一 S2 不可投影，整份阻塞。

结果只是 `List<EvidenceCall>` 的 `S2HostEvidenceMergeCandidate`，不是 `PageLineOutcome`，没有运行 `RecognitionPageFinalizer`，没有生成 `RecognitionEvidence` 或任何 `totals`。这保证本段不会把“合并候选可生成”冒充为已通过页 finalizer。

## 4. 验证实跑

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。全部测试使用内存/合成夹具，没有真实网络、模型请求、真实识谱或产品状态。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **107 套件 / 863 测试 / 0 失败 / 0 error / 0 skipped**（v76 106/848；新增 `S2HostEvidenceProjectionTest` **15**） |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（21 executed / 90 up-to-date）；JVM、两个 iOS 目标、Android main 的 core/App 编译与 core 边界检查通过 |

**未做/不宣称：** 未重跑 core/CLI 测试（本轮未改 core/CLI 代码；历史 330/26 不是本轮新执行）；native/Android **测试**未跑（D-090 既有），只做编译，不宣称三端测试；不联网、不调真实模型、不证明真实端点/准确率/速度或 K1–K6。

15 条新增测试：

1. `initial` 的 20 个 EvidenceCall 字段逐项映射，未知 modelVersion/cost 保持 null，latency 取 transport 值，attempt_id 不等于 hostRecordId；
2. 三种 kind 映射，原 traceKind 保留在宿主账目；
3. 多系统顺序、确定性及 attempt_id 唯一；
4. 传输失败无响应/无 usage：整份阻塞并带两类 blocker；
5. 有实际响应但有 error 的调用可投影且保留 error；
6. trace 与宿主响应哈希/token 不一致时阻塞；
7. 仅允许显式 kind 表，`s2_blind`/未知 kind 不生成；
8. callIndex 必须从 1 连续，系统调用必须连续块；
9. 坏 UTC、负 latency、空模型身份、坏 crop 哈希、负 token 分别阻塞；
10. 已知零 token 保留为 0、未知费用保持 null；
11. S2+S4 合并按系统顺序、系统内 S2 先 S4 后；
12. 无 S4 调用可合并；
13. S4 系统为 null 或未知系统整份阻塞；
14. S4 重复或与 S2 冲突的 attempt_id 阻塞；
15. 任一 S2 调用不可表达时，即便 S4 合法也整份阻塞。

## 5. 机器证据与边界

- [v77 审计目录](evidence/route-detector-2026-12-22-v77-s2-evidence-projection/README.md)：纯 stdlib 只读脚本，固定新实现/测试哈希、宿主文件仅可见性变化、12 个未改契约/依赖文件哈希；核对 EvidenceCall 20 字段和 stage 枚举、raw hash 必填/hex64、token 非负整数、cost/error 可空、finalizer 重复 attempt_id 拒绝与 null 费用传播、S4 证据只取自己的 ledger；核对新符号只在自身声明、无网络/文件/页 finalizer/证据包构造，实读 App JUnit XML 核对 107/863/0/0/0 与新增 15 个用例名。
- 脚本 SHA-256 `f6c9bc4f00762306c22de7a6acb7ec76c95814cc2e516d9e2b26e8085013f93f`；单行报告 JSON SHA-256 `2f2a2a25e2d2403539b33a2d4ce276acb4dc03c68aa9a2b7d9756e01d18b9446`；仓库根与 `/tmp` 两次 stdout 逐字节相同。
- **不改冻结契约**：证据 schema、`RecognitionContracts.kt` 的 EvidenceCall/证据 DTO、`RecognitionModelProtocol.kt`、`AgentSystemRecognizer.kt`、`RecognitionPageFinalizer.kt`、`PageEvidenceJson.kt`、S4 验证类型/引擎均未改。新增依赖 0。
- **新登记问题**：无新产品缺陷 D；D-046–D-095、Q-02/Q-06 保持。W-G05 **仍不能宣称为端到端闭环**：本轮只给出内部投影政策与合并候选测试，传输失败没有无损契约表达仍为待接入政策问题；没有把 S2 调用写进 `PageLineOutcome.calls` / 页包 / 产品，没有真实 S4 调用清单输入。
- W-G06–W-G10 保持未做（含 W-G09 供应商 native/extra_body 推理配置、W-G10 OpenAI tool 结果图片）。本段不触碰真实端点或产品模型配置。

## 6. 下一轮（v78 / W-C 第一段，仍不切产品）

W-B 的 S2 账目→候选调用投影已有有界实现；继续按 v73 的顺序转入 **W-C 的真实校验/校核接线前置**。下一轮只读核对：

1. 真实链中 S3 `RecognitionRuleValidator` 所需 `ValidationContext` 由谁提供、现有 `LineResult`/S1 manifest 能否无歧义给出，缺哪些跨行 carry/调号拍号/上下文事实；
2. S4 `RedPointCollector`、`EvidenceCropPlanner`、`S4VerificationEngine` 的真实输入、`S4Reviewer` 现存唯一实现与注入缺口，以及 Q-06 未定下哪些自动结案路径必须保持禁用；
3. 把可确定的 W-C 纯内部边界（例如真实 S3 输入适配/只读核验）和必须等待 Q-06 或真实 reviewer 的部分分开列清，不修改 S3/S4、不碰冻结契约、不调真实模型、不写页证据。

## 7. 本轮收尾

- **计划出处**：`V21-203-S5-S2-HOST-EXECUTION-v76.md` §5、`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §4/§7 W-B（第三段）、`IMPLEMENTATION-PLAN.md` v76 下一轮。
- **完成项**：App 内部 `S2HostEvidenceProjector` / `S2HostEvidenceMerger`（18 个拒绝码、阶段/attempt_id 政策、失败与未知用量 fail-closed、S2+S4 合并顺序）；严格复用宿主角色的 UTC 校验；15 条新增离线测试、App JVM 107/863、四目标编译与依赖检查通过；机器证据与文档落地。
- **新登记的问题**：无新产品 D；W-G05 端到端未闭环（传输失败无响应无法表达；未进页证据/产品）；W-G06–W-G10 保持。
- **下一轮**：v78 / W-C 第一段，只读核对真实 S3 ValidationContext 与 S4 reviewer/启用条件/Q-06 边界；不改冻结契约、不写页证据、不切产品。
