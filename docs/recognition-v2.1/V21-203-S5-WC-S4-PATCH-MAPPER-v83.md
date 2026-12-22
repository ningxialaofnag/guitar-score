# V21-203 / S5 · V21-501：W-C 第六段 · S4 提案补丁到既有 S4Patch 的纯映射（v83）

日期：2026-12-22。计划出处：[v82 §5](V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md)、[v81 §9/§10](V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)、[v80 §7](V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md)、[实施计划](IMPLEMENTATION-PLAN.md) 的 v82 下一轮。

> **状态：有界离线结构映射，未接引擎、未接模型。** 本轮只在 core `commonMain` 新增一个纯函数映射对象，在 `commonTest` 新增 6 条离线测试。没有构造 `S4ReviewResult`/`S4ReviewUsage`，没有新增提示词、reviewer、transport、用量或页证据，没有修改 S4 引擎、解析器、契约、规则、模型或产品。Q-06、W-G05、W-G07 等门禁原样保持；映射结果**不是获准执行的补丁**。

## 1. 本轮范围

按 v82 §5 的下一轮边界，只实现 `S4ProposalPatchV1` → 既有 `S4Patch` 的纯函数映射：

- 新增 [`S4ProposalPatchMapper.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt)：唯一公开函数 `map(patch: S4ProposalPatchV1): S4Patch`，纯 KMP，无 import、无平台依赖、无可变状态、无 I/O。
- 新增 [`S4ProposalPatchMapperTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapperTest.kt)：6 条测试，均从 v82 严格解析器实际 Accepted 的 `S4ProposalV1.patch` 出发（另有一条直接构造 DTO 验证零/负小节号不被规整），核对四类补丁字段与事件对象原样保留。
- 没有任何其它生产代码改动；解析器的 15 个拒绝码和 v81 响应语法不受影响。

### 1.1 函数边界

`S4ProposalPatchMapper.map(patch)` **只接收非空补丁**并做穷尽 `when`：

| 提案 DTO [`S4ProposalPatchV1`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt) | 既有目标 [`S4Patch`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt) | 逐项原样搬运 |
|---|---|---|
| `ReplaceEvent(measureNumber,eventId,replacement)` | `S4Patch.ReplaceEvent` | `measureNumber,eventId,replacement` |
| `InsertEvent(measureNumber,index,event)` | `S4Patch.InsertEvent` | `measureNumber,index,event` |
| `RemoveEvent(measureNumber,eventId)` | `S4Patch.RemoveEvent` | `measureNumber,eventId` |
| `RemoveUnknownSymbol(measureNumber,symbolId)` | `S4Patch.RemoveUnknownSymbol` | `measureNumber,symbolId` |

对象不接收动作、`redPointId`、`reason`、`protocolVersion`，也不接收 nullable 补丁，因此**不解释整份提案、不决定动作是否合法**。它不校验、不改写、不重编号、不丢弃字段、不做任何归一化（`measureNumber=-3,index=0` 原样保留，见测试）。DTO 与目标事件都直接引用同一个不可变 `RecognitionEvent`，不重算事件、bbox 或 confidence。

调用方若将来要经真实 reviewer 接引擎，仍须先完成 v81/v82 的严格解析与全部前置门（含 Q-06、真实最高档、真实用量证据及引擎自身的白名单/重验/保守守卫）。本轮 `map` 只给出字段对应，不具备这些语义。

### 1.2 明确没有做的事

- 不构造 `S4ReviewResult`、`S4ReviewUsage`、`S4ReviewRequest`，不填宿主 `evidenceCropSha256`/时间/token/费用。
- 不新增或调用 `S4RedPointReviewer`、`RecognitionModelTransport`、真实 prompt、model、引擎、缓存、审计账或页证据。
- 不增加 observation 补丁或 observation 写权，不绕过 Q-06 的误报/改 event/粗粒度结案守卫。
- 不调用/不修改 `S4OneShotProposalParser`，不解释 `VerificationAction` 或校验 redPoint 绑定；这些属于解析与后续适配层，不由纯映射层重复实现。
- 不切产品、不改冻结契约或既有 S1–S5 行为。

## 2. 实测验证

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。全部为仓库内合成测试/内存对象，不联网、不调模型。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew --console=plain :core:recognition:jvmTest --tests '*S4ProposalPatchMapperTest' --rerun-tasks` | 定向测试通过，新增套件 **6/6** |
| `./gradlew --console=plain :core:recognition:jvmTest :ios:app:jvmTest --rerun-tasks` | core **29 套件 / 353 测试 / 0 失败 / 0 error / 0 skipped**（v82 28/347 + 6）；App 回归 **108 套件 / 877 测试 / 0/0/0** |
| `./gradlew --console=plain :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（25 executed / 86 up-to-date）；core/App JVM、iOS 两目标、Android main 与依赖方向/平台边界检查通过 |

未跑 native/Android **测试**（既有 D-090 JVM-only 测试阻塞未修），只做编译；不宣称三端测试。6 条新增测试为：

1. `replaceEventMapsAllFieldsAndKeepsCompleteReplacementEvent`：从 v82 Accepted 解析结果取 `ReplaceEvent`，核对目标类型、12/`n1`/完整 22 字段事件（含 tie/slur/tuplet/附点/onset/指法/bbox/confidence），`assertSame` 证明事件对象未被重算。
2. `insertEventMapsMeasureIndexAndCompleteEventWithoutRenumbering`：`measure=0,index=2`、新事件 id 及完整事件对象原样保留。
3. `removeEventMapsMeasureAndEventIdOnly`：删事件映射到既有目标且 id 不变。
4. `removeUnknownSymbolMapsMeasureAndSymbolIdOnly`：未知符号删除映射且 `symbolId` 不变。
5. `mapperOnlyMapsPatchAndDoesNotNormalizeZeroOrNegativeMeasure`：直接 DTO `measure=-3,index=0` 原样传出，证明无 `.abs()`/clamp/校验；这不是合法解析结果，只固定纯映射边界。
6. `mappingIsRepeatableAndDoesNotCarryProposalBindingOrReason`：同一 DTO 调两次结果相等；`redPointId`/`reason` 仅留在原提案上，不进入 `S4Patch`。

## 3. 机器证据与边界

- [v83 审计目录](evidence/route-detector-2026-12-22-v83-s4-proposal-patch-mapper/README.md)：纯 stdlib 只读脚本，固定 **15** 个源/契约/schema/协议/v81/v82/决策文档的 SHA-256；**54 条断言全过**。
- 实读 mapper 代码：位于 `commonMain`，无 import，恰好一个对象/一个函数，无 `var`/可变集合；目标签名精确；四分支的字段赋值逐项等于原样搬运，无额外赋值；不含校验/异常/调用 parser 或整份 `S4ProposalV1`。实读既有 `S4Patch` 与提案 DTO 均为四类、集合一致，无 observation 变体。
- 实读 mapper 源码不得出现 `S4ReviewResult/S4ReviewRequest/S4ReviewUsage/S4VerificationEngine/Reviewer/Config/Ledger`、模型协议/传输、HTTP/kotlinx/Java 等；测试也不得构造这些对象。新符号在其它生产 main 中引用 **0**。
- 生产 `S4ReviewRequest(` 构造仍仅引擎 **1**；`S4ReviewResult(`/**引擎**/**Config** 构造仍 **0**；Q-06 行仍“待裁定/不接真实模型”；两份 line-result schema、`RecognitionContracts.kt`、既有 S4 类型/引擎/解析器哈希未变。
- 实读 core/App JUnit XML 为 29/353/0/0/0、108/877/0/0/0，新套件名与 6 个用例名唯一。
- 脚本本身不跑 Gradle、不执行 Kotlin、不联网/调模型、不写工作区。`py_compile` 通过并清理缓存；仓库根与 `/tmp` 两次 stdout 逐字节一致，落盘 `s4-proposal-patch-mapper-v83-audit.json` SHA-256 `6f4af4f7077edae6b3a7d4e124d00c27ecfc53484c18660ca88b6d33a5c0c4e4`；脚本 SHA-256 `da6a4745ef877fc46c5332c66873705123e4a0c463ec17893a6681fe8880c3ed`。

## 4. 未完成 / 门禁

**无新产品 D，无修复。** D-046–D-095、W-G05–W-G10、Q-02/Q-06 原样；真实 S1→S2→S3→S4→S5 页捕获仍 0，未产真实模型校核、页证据、Score 或切产品。映射完成只补齐 v81 提案到既有 S4 类型之间的字段搬运，**不构成真实 S4 reviewer、自动校核、Q-06 裁定或安全解锁**。

`map` 的输出仍只是候选 `S4Patch` 值对象。当前禁止真实模型 S4/自动结案的限制没有变化：没有 Q-06 新裁定，不能把该映射接到引擎或任何真实 reviewer；没有 W-G07 真实最高档来源及 W-G05 失败/用量账目政策，也不能构造合法 `S4ReviewResult`。若用户将来先裁定 Q-06，仍须先按其决定裁清误报/修改 event/子例身份与结案条件，再评估真实适配接线。

## 5. 本轮收尾与下一轮

- **计划出处**：v82 §5 下一轮 v83；v81 §9/§10；v80 §7；实施计划 v82 下一轮。
- **完成项**：纯 KMP `S4ProposalPatchMapper` 与四类原样字段映射、6 条离线测试（含 v82 Accepted→既有 S4Patch 接口）、core 353/353 与 App 877/877 JVM 回归、三端目标编译和依赖检查、54 断言只读审计与报告。
- **新登记的问题**：无新 D；无修复。Q-06 未裁定；W-G05/W-G07 等门禁未闭合；映射不是执行权。
- **下一轮 v84**：**若仍无用户对 Q-06/W-G05/W-G07 的新裁定，不再向引擎或真实模型接线。** 只读做一次 v81–v83 收口审查：列清“已实现哪些纯离线片段（协议提案/严格解析/结构映射）”与“接真实 S4 仍缺哪些必须用户裁定或宿主证据的硬门”，整理为最小待决清单与可选处置；不新增功能、不构造 `S4ReviewResult`、不调模型。若用户先给出新裁定，则优先按其决定执行。
