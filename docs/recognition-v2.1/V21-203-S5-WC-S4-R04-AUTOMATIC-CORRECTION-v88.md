# V21-203 / S5 · V21-501：W-C 第十一段 · 按用户方向落地 R-04 自动修正（v88）

日期：2026-12-22。计划出处：[v87 §5](V21-203-S5-WC-S4-EFFECTIVE-PROFILE-v87.md)、[v84 §2.1](V21-203-S5-WC-S4-CLOSING-DECISIONS-v84.md)、[v49 Q-06 矩阵](V21-203-Q06-S4-GUARD-MATRIX.md)、[用户方向后的路线简报](V21-ROUTE-DECISION-BRIEF.md)。

> **状态：已实现纯 commonMain 的结构化 R-04 子例、v2 observation 补丁协议、引擎自动修正/拒绝/重验/审计与 15 条新测试；未实现真实 reviewer/transport，未发模型请求，未写页证据，未切产品。**
>
> 用户已明确否定“把所有冲突整页留给人工核算”，要求**自动校核修正为主，只对极少数拿不准的单处人工确认**。v85 的“只要初始 S3 含 R-04 就整页不校核”是等待 Q-06 时的临时保护，不能作为最终方案；v88 按用户决定拆掉该整页阻断，改为**每个 R-04 子例单独路由、自动尝试有依据的修正、失败才单点 pending**。这不表示真实模型 S4 已可接入，W-G05/W-G06/W-G07 等门禁照旧。

## 1. 结构化 R-04 子例（不再靠文案猜）

- 新增 [`R04Subcase.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/R04Subcase.kt)：
  - `AccidentalScope(measure, step, octave, firstEventId, changedEventId)`：同小节同音名同八度、后一个事件 alter 与第一个不一致的旧作用域子例。
  - `AccidentalObservationConflict(measure, observationId, targetEventId)`：1.1 印刷 accidental observation 单引用一个 note、glyph 所要求的 alter 与该 note 最终 alter 不一致的新子例。
  - `R04ViolationSubcase(violationId, subcase)`：把一次 S3 校验的 violation id 与结构化身份绑定，id 只用于审计定位，不是跨轮身份。
- [`RecognitionRuleValidator`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt)：`RuleLineOutcome` 新增 `r04Subcases`；产生 R-04 时同时登记结构化子例，不改冻结 `Violation`、产物 schema 或文案。身份不解析 message/details。
- [`RedPoints.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt)：`RedPointTrigger.r04Subcase` 携带身份；`RedPointInput.r04Subcases` 接收本轮 S3 绑定；R-04 红点用子例目标 event/bbox 精确定位。**两条不同 R-04 子例即使指向同一音符也不合并**，避免一个补丁借合并组带走另一个。

## 2. 协议 v2：允许两类最小的 accidental observation 补丁

v81 原提案明确“四类补丁、没有 observation 写权”，这是 Q-06 未裁定时的边界。按用户新方向，本轮把**仍属候选的一次性 S4 协议**升为 v2（未改任何冻结 schema）：

- 请求版本 `guitar-score.recognition.s4-one-shot-request/2`，响应版本 `guitar-score.recognition.s4-one-shot-response/2`，提示词版本 `v21-s4-one-shot-2.0.0`；提示词摘要域也升为 `recognition-s4-one-shot-prompt/2`。
- `red_point.triggers[]` 仍是原 7 字段；仅当存在 R-04 结构化身份时增加 `r04_subcase`：scope 为 `{kind, measure_number, step, octave, first_event_id, changed_event_id}`，observation 为 `{kind, measure_number, observation_id, target_event_id}`。不发送 S3 details，顶层 10 字段、既有 trigger 7 字段不变。
- 在 [`S4VerificationTypes.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt)、[`S4OneShotProposalParser.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt)、[`S4ProposalPatchMapper.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ProposalPatchMapper.kt) 增补两类补丁：
  - `ReplaceAccidentalObservation` / wire `replace_accidental_observation`：`measure_number, observation_id, replacement`；`replacement` 是完整 accidental observation（`id,kind,bbox,confidence,event_ids,glyph` 封闭六字段），只允许改 glyph，引擎还要求 `id/bbox/event_ids` 与原件一致、`glyph` 确有变化。
  - `RemoveAccidentalObservation` / wire `remove_accidental_observation`：`measure_number, observation_id`，只用于删除被证明是误检的印刷 observation。
  - 仍只有 `AccidentalObservation`，通用 `replace_observation`、`delete_observation` 或其它 observation 类型一律拒绝；parser 新增拒绝码 `OBSERVATION_INVALID`，并复用 [`LineResultParser.decodeAccidentalObservation`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/LineResultParser.kt) 严格解码。
- [`S4OneShotRequestFactory.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactory.kt) 新提示词说明：含 R-04 的红点**不得选 `RULE_FALSE_POSITIVE` 整组消音**；必须按局部图在“改目标音符 / 改 accidental observation glyph / 删误检 observation / `UNCERTAIN`”中选择，证据不足只让该红点 pending，不能连累其它红点。

这是对 v81/v82/v86 提案及离线适配的有意升版，**不是**对冻结 `line-result` / `violation` / `evidence` 契约的修改，也不是真实模型调用授权。

## 3. 引擎行为（自动修正优先，失败单点待核）

[`S4VerificationEngine.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt)：

1. 删除 `S4AutomaticReviewGuard` 及其整页提前返回；初始 R-04 不再阻止 reviewer/终审，也不再阻断同页其它红点。
2. 新增 `S4R04ReviewPolicy`：认识 R-04 trigger；含 R-04 的红点禁止 `RULE_FALSE_POSITIVE`。缺结构化子例时 fail-closed，任何 R-04 修补都报明确拒绝。
3. R-04 的 `CORRECTED` 白名单：
   - `ReplaceEvent` 只能改该子例指明的目标（scope 的 first/changed 事件，或 observation conflict 的 target event）；不得改无关音符。
   - `ReplaceAccidentalObservation` 只能改子例指明的 accidental observation，且只改 glyph，id/bbox/event_ids 不变。
   - `RemoveAccidentalObservation` 只能删子例指明的 accidental observation。
   - `InsertEvent`、`RemoveEvent`、`RemoveUnknownSymbol` 不能用来绕过 R-04。
   - observation 补丁只允许用于 R-04；其它红点仍按原白名单，不扩写权。
4. 每次接受后仍走原 S3 `validateLine`：出现新 error 或原 R-04 子例仍在 → 回滚工作稿，保留 `revalidationPassed=false` 的审计；重验通过且子例身份消失才提交新工作稿、观测列表与当前子例集合。
5. `resolvedByCurrentState` / `triggersResolved` 对带结构的 R-04 按**子例身份**判是否仍活跃；其它规则/无结构旧输入保持原匹配。`RULE_FALSE_POSITIVE` 不再清除 R-04，工作稿/observations 不会被假“误报”消音。
6. 结果仍保留原 `Uncertainties`；模型选 `UNCERTAIN`、拒绝或重验失败时只把该子例列 pending。

**明确没做**：没有新增真实 reviewer、transport、网络/协程调用、真实 prompt 发送、真实 `S4ReviewResult`/usage 证据、页捕获、缓存策略或产品入口；两处解析/映射生产调用仍为 0。离线 stub 能驱动引擎自动改，不代表产品按钮已自动修谱。

## 4. 测试与实测

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。所有测试为合成对象，无网络/真实模型/产品写入。

新增/更新的关键断言：

- [`S4VerificationEngineTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt) 新增 **9** 条：R-04 观察冲突改音符自动修正并重验；改印刷 glyph 自动修正（原音符不改，before/after 与 evidence JSON 留账）；误检 observation 删除；`RULE_FALSE_POSITIVE` 被拒且只留一个 pending；改无关音符被拒；错改动回滚且 `revalidationPassed=false`；scope 冲突改目标音符；R-04 与其它红点各自自动处理、整页不被阻断；同一事件两条不同 observation 子例分别修正。旧“整页阻断”测试删除、由新方向测试替代。
- [`RecognitionRuleValidatorTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidatorTest.kt) / [`RedPointsAndCropTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/RedPointsAndCropTest.kt)：结构化子例不受文案影响；不同子例不合并；红点精确定位目标事件/bbox。
- [`S4OneShotProposalParserTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParserTest.kt) 新增 2 条（两类 observation 补丁合法形状 + 畸形/非 accidental/空引用/重复引用/未知 glyph/额外字段拒绝），并把旧版本号拒绝样本改为 `/1`；`S4ProposalPatchMapperTest.kt` 新增 2 条；`S4OneShotRequestFactoryTest.kt` 新增 1 条（两种 `r04_subcase` 只在对应 trigger 内序列化）。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :core:recognition:jvmTest --rerun-tasks` | **BUILD SUCCESSFUL**；core **30 套件 / 376 测试 / 0 失败 / 0 error / 0 skipped**（v87 361 + 新 15）；`S4VerificationEngineTest` **27**、`S4OneShotProposalParserTest` **19**、`S4ProposalPatchMapperTest` **8**、`S4OneShotRequestFactoryTest` **7**、`RecognitionRuleValidatorTest` **46**、`RedPointsAndCropTest` **9**、`RecognitionEvidenceCacheTest` **10** |
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **BUILD SUCCESSFUL**；App **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped** |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**；111 tasks（25 executed / 86 up-to-date）；core/App 的 JVM、两个 iOS 目标、Android main 编译与依赖检查通过 |

未跑 native/Android **测试**（既有 D-090 JVM-only 测试阻塞未修），只做编译；未跑真实模型、真实识谱、真实 S4/S5、页捕获/页证据或产品入口，不宣称准确率、速度或 K1–K6。

## 5. 审计与边界

- 机器证据：[v88 审计目录](evidence/route-detector-2026-12-22-v88-r04-automatic-correction/README.md)。纯标准库只读脚本固定 **19** 个输入 SHA-256、**154 条断言通过**；不跑 Gradle/Kotlin、不联网、不调模型、不写工作区。
- 核对旧整页守卫及 `Q-06 待决` 在生产源码中检索为 0；新策略存在，R-04 false-positive 分支被拒；R-04 缺结构化身份 fail-closed；所有 patch 目标/measure/id 绑定、observation 只改 glyph、误检删除、重验失败回滚、两处按子例判活均存在。
- 核对三类 schema（`line-result-1.1.schema.json`、`violation.schema.json`、`recognition-evidence.schema.json`）与 v87 绑定文件哈希未改；未改页捕获/证据包/Score；未写正式数据。
- 核对协议/提示词/解析/映射为新版本，解析/映射生产调用 0、engine 无 `S4ReviewResult(` 构造；真实 reviewer/transport/模型调用 0。无新产品 D；D-046–D-095 原样。
- 审计脚本 SHA-256 `a65447096ee1b3b6de9c796d225af68462d746fa7fc909402a4211acc57af22f`；单行 JSON SHA-256 `445ebd8b4fb78370ff5625504ee2d46bd8cf9a667ad6f2ce7dae09c9d01679ed`；`py_compile` 通过并清缓存，仓库根与 `/tmp` 输出逐字节同。

## 6. 本轮收尾与下一轮

- **计划出处**：v87 §5 下一轮 v88；用户 2026-12-22“自动校核修正为主、仅极少数不确定单处人工”方向；[实施计划](IMPLEMENTATION-PLAN.md) v87 下一轮。
- **完成项**：R-04 结构化子例与红点精确定位；v2 一次性请求/响应协议和两类 accidental observation 最小补丁；旧整页守卫拆除、R-04 误报禁止、目标约束/重验/回滚/审计；15 条新测试；core/App JVM 全绿与跨目标编译通过；文档与只读证据落盘。
- **新登记的问题**：无新产品 D；无 D 修复。W-G05/W-G06/W-G07/W-G08/W-G09/W-G10 仍在，真实 S4/产品未切；真实 reviewer 未实现。**W-G11 已在 v87 引擎侧闭合**。
- **下一轮 v89**：沿 v81/v88 协议实现有界的**一次性 S4 reviewer 适配器**（只做离线/测试替身）：在同一 `S4OneShotRequestConfig` 下用工厂准备请求并核对 `prepared.request.model == request.model`；只调用一次注入的 `RecognitionModelTransport`；从真实响应填 usage/raw hash/stopReason；用 v2 parser→mapper 得到 `S4ReviewResult`；对 tools/截断/缺 usage/错绑/坏响应严格拒绝，不伪造成功。仍不接真实模型/产品；W-G05 失败账目口径与 W-G07 最高档证据未解前不切真实链路。
