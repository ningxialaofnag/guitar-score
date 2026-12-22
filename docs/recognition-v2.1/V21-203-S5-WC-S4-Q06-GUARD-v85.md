# V21-203 / S5 · V21-501：W-C 第八段 · S4 入口的 R-04 自动校核守卫（v85）

日期：2026-12-22。计划出处：[v84 §5](V21-203-S5-WC-S4-CLOSING-DECISIONS-v84.md)、[v81 §6](V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)、[v73 §5](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md)。

> **状态：已实现核心入口守卫及测试；未接真实模型、未创建 reviewer、未切产品。** v84 之后用户再次明确要求不停下等待、先做可独立推进且不越界的部分。因此本轮没有替用户回答 Q-06，也没有解锁任何真实 S4；只把 v81 §6 已经写明的保守边界落到未改动的原有 S4 引擎入口：**同页初始 S3 只要含 R-04，整页不进入 reviewer/终审、不自动消音、不改工作稿，所有红点保持 pending。**

## 1. 本轮交付

修改 [S4VerificationEngine.kt](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L26-L41)：

- 新增 `S4AutomaticReviewGuard`，只有 `blocksAutomaticReview(violations)` 和固定文案 `R04_PENDING_REASON`。
- 判定只看既有 `Violation.code == "R-04"`，不读模型文本、不读 confidence、不把 message 或 details 当结构化身份。
- 在初始 `validateLine` 和 `RedPointCollector.collect` 之后、任何 reviewer 调用与每个红点的 `resolvedByCurrentState` 自动跳过之前，若该页存在 R-04，直接返回未改动的 `S4VerificationOutcome`：
  - `line` = 初始工作稿；
  - `violations` = 初始完整 S3 违规；
  - `carry` = 初始 S3 返回的 carry；
  - `pendingList` = 初始每个红点各一条 pending（原 id、measure、bbox 保留），reason 固定为 `Q-06 待决：R-04 印刷观察一致性不自动校核或结案，保留人工复核`；
  - `ledger.calls/attempts/corrections/resolvedRedPointIds/ruleFalsePositiveViolationIds` 全部为空；
  - `budgetExhausted=false`，因为这是安全门阻断，不是调用预算耗尽。
- `S4AutomaticReviewGuard` 不访问网络、模型、文件、时钟或 reviewer；`S4VerificationOutcome`、`S4Patch`、检查器/规则/证据 schema 和冻结契约均未改。

为什么按整个 `R-04` 规则号而不是只拦“新 observation 子例”：v80/v81 已确认 `RedPointTrigger` 只有规则号等 7 个字段，子例身份只在 `Violation.evidence.details` 文案中，S4 请求不带结构化子例身份。任何更窄的判定都会靠字符串猜，不能证明安全；所以按 v81 §6 的“所有 R-04 组拒绝进入真实校核”保守落地，宁可多留人工。

## 2. 行为边界

- **不调用模型**：一旦命中 R-04，一个 reviewer 都不会被调用，也没有重试/终审；新增测试中的 reviewer 若被调用会计数，最终为 0。
- **不改谱面**：不应用 Replace/Insert/Remove，不把旧 uncertainties 清零，不做“先修别的红点”的部分推进；同页其它规则红点也一并 pending。
- **不自动结案**：在 `resolvedByCurrentState` 前返回，不能用 `code+measure` 粗匹配把 R-04 记为 resolved；不产生 `RULE_FALSE_POSITIVE` 抑制。
- **不写假账/证据**：无调用即无占位 `EvidenceCall`、无 `S4ReviewResult`、无 `S4ReviewUsage`、无页证据或 Score。
- **不是 Q-06 决定**：这是未裁定时的安全默认，不宣称用户选了 D，也不解锁真实 S4。用户以后若选 A/B/C，必须先明确更新计划并修改此守卫及其测试，不能绕过守卫直接接模型。
- **不是 Q-06 已解**：没有结构化子例身份、没有 observation 白名单、没有真实 reviewer/prompt；W-G05/W-G06/W-G07 等门禁照旧。

## 3. 回归测试与实测

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。测试全部为仓库内合成对象，无网络/真实模型/真实页识别/产品写入。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :core:recognition:jvmTest --tests 'com.guitarscore.core.recognition.verify.S4VerificationEngineTest' --rerun-tasks` | 定向先跑通过；`S4VerificationEngineTest` **18** 条，0 失败 |
| `./gradlew :core:recognition:jvmTest :ios:app:jvmTest --rerun-tasks` | core **29 套件 / 354 测试 / 0 失败 / 0 error / 0 skipped**（v84 的 29/353 + 新增 1）；App **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped** |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（25 executed / 86 up-to-date）；core/App 的 JVM、两个 iOS 目标、Android main 编译与依赖检查通过 |

**新增测试 1 条**（[S4VerificationEngineTest.kt](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt#L694-L743)）：

- `r04BlocksWholePageBeforeReviewerAndPreservesWorklineViolationsAsPending`：用 `alter=0` + 印刷 `sharp` 的 `AccidentalObservation`，先由未改的 `RecognitionRuleValidator` 实证同时存在 R-04 和其它 S3 红点；让 reviewer 若被调用就返回 `RULE_FALSE_POSITIVE` 并计数；断言 reviewer 调用 0、账本 calls/attempts/corrections/resolved/false-positive 全空、工作稿与完整违规列表原样、每个初始红点各有一条固定原因 pending、`fullyResolved=false`、`budgetExhausted=false`。

**为避免既有测试被新守卫意外改义**：原有用例 `removeEventReferencedByObservationIsRejectedAndLeavesLineUnchanged` 与 `replaceReferencedNoteWithRestIsRejectedByObservationSubjectGuard` 本来只测“被观察引用事件不能删/不能改 rest”，其观察 glyph 是 `sharp` 但与 alter=0 冲突，会触发新 R-04 守卫而提前阻断。已把这两例的 glyph 改为与 alter=0 一致的 `natural`，它们继续专门测试原引用守卫；R-04 守卫由新用例单列。这不是放宽产品断言，也不改任何规则、阈值或冻结契约。

**未做/不宣称**：没有跑 native/Android **测试**（既有 D-090 的 JVM-only 测试阻塞未修），只做编译；没有 `S4ReviewRequest`/`S4ReviewResult` 的新生产构造，没有 reviewer、prompt、模型请求、实际证据或产品入口；未跑未改动的 CLI 测试。本轮不证明真实识谱、S4/S5、准确率、速度或 K1–K6。

## 4. 审计与边界

- 机器证据：[v85 审计目录](evidence/route-detector-2026-12-22-v85-s4-r04-entry-guard/README.md)：纯 Python 标准库只读脚本固定新改的引擎/测试与未改的规则、S4 类型/redpoint/parser/mapper/两份 schema/Q-06 路线文档 SHA-256；断言守卫代码、调用位置在 reviewer 之前、账本空/工作稿违规原样/全红点 pending 的返回形状、18 条引擎测试名与 354/877 全零 JUnit；不运行 Gradle/Kotlin、不联网、不调模型、不写工作区。
- 审计 **53 条断言通过**；脚本 SHA-256 `37dcf62335e676f88447a3a815b2c188ce89a98a08b69f458a50943f1b4c5e8f`，单行 JSON SHA-256 `63ee5037cfe901ecd8173b963c375bd12d1bf01188135c07b5df6efa023ab71a`；`py_compile` 通过并清缓存，仓库根与 `/tmp` 两次输出逐字节一致。
- **不改冻结契约**：未改 `line-result-1.1.schema.json`、`recognition-evidence.schema.json`、`RecognitionRuleValidator.kt`、`S4VerificationTypes.kt`、`RedPoints.kt`、v82 parser、v83 mapper；无新依赖、新 schema、新字段。
- **新登记问题**：无新产品 D；无 D 修复。Q-06 仍是待用户裁定，W-G05/W-G06/W-G07/W-G08/W-G09/W-G10 保持未闭合。该守卫不把 `S4VerificationOutcome` 变成已接受页或页证据，不把 `pendingList` 空当作页验收。

## 5. 本轮收尾与下一轮

- **计划出处**：v84 §5 下一轮；v81 §6；v73 §5/§7 W-C；实施计划 v84 下一轮（本轮按用户“不等确认”继续，做其中不越安全门的代码项）。
- **完成项**：S4 引擎 R-04 入口守卫与 1 条合成测试；core/App JVM 全绿；跨目标编译与依赖检查通过；文档与只读审计落盘。
- **新登记的问题**：无新产品 D、无修复。硬件/契约待决未替用户决定：Q-06、W-G05、W-G06、W-G07、W-G08、W-G09、W-G10 保持；真实 S4/产品切换继续关闭。
- **下一轮 v86 / W-C 第四段**：沿 v81 的离线请求协议，先只读核对现有 S4 规范行快照（`PageLineCanonicalJson`）和每次调用实际 prompt/params 哈希如何进入 `ModelProfile`；再实现不调用模型的 S4 一次性无工具请求构造适配和离线正反测试。不造 `S4ReviewResult`/用量/证据，不绕过本轮守卫，不发真实模型请求，不切产品。
