# V21-203 / S5 · V21-501：W-C 第十段 · S4 本次有效 profile 回传到请求、账目与缓存键（v87）

日期：2026-12-22。计划出处：[v86 §5](V21-203-S5-WC-S4-ONE-SHOT-REQUEST-FACTORY-v86.md)、[v81 §2–§4/§6–§7](V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)、[实施计划](IMPLEMENTATION-PLAN.md) v86 的下一轮 v87。

> **状态：已在纯 commonMain 完成有效 profile 的调用前绑定与引擎接线，补 2 条离线测试并更新受影响的旧断言；未实现真实 reviewer/transport，未发模型请求，未写页证据，未切产品。**
>
> 用户 2026-12-22 已明确：**自动校核修正为主，只对极少数拿不准的单处人工确认，不接受整页留人工**。该方向从 v88 起落入 R-04 守卫/补丁/测试改造；v87 只完成 W-G11 的 profile 回传，**没有借机改 R-04 守卫、没有把方向口头宣布成已实现**。

## 1. 上一处接线缺口与最小修复

v86 的请求工厂已经能按实际 S4 system/user 文本和两个参数算出有效 `ModelProfile`，但引擎仍用调用方传入的旧 `request.model` 写 `EvidenceCall` 与缓存键（W-G11）。本轮在**不改冻结模型协议、不改 `S4ReviewRequest/Result/Usage`、不改缓存算法、不改 R-04 守卫**的前提下，把“实际请求的 profile”提前到引擎调用 reviewer 之前计算：

1. 新增 [`S4ReviewModelBinding.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4ReviewModelBinding.kt)：
   - `fun interface S4ReviewModelBinder { fun bind(request: S4ReviewRequest): ModelProfile }`：实现只返回有效 profile，不能替换红点、工作稿或裁图。
   - `S4OneShotReviewModelBinder(config: S4OneShotRequestConfig = S4OneShotRequestConfig())`：调用 v86 `S4OneShotRequestFactory.prepare(request, config).request.model`；不发送、不解析、不写证据、无平台依赖。
2. [`S4VerificationEngine`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt) 构造参数新增默认 `modelBinder: S4ReviewModelBinder = S4OneShotReviewModelBinder()`。
3. `attempt` 里先构造原始 `unboundRequest`，随后只做一次 `val request = unboundRequest.copy(model = modelBinder.bind(unboundRequest))`，之后：
   - `reviewer.review(request)` 收到绑定后的 profile；
   - 成功与异常两条账目路径都用该 `request` 调 `buildCall`；
   - `buildCall` 内 `S4ReviewCacheKeys.keyFor(request)` 与 `EvidenceCall.promptVersion/promptHash/paramsHash` 都取绑定后的 `request.model`；
   - 绑定行之后不再使用 `unboundRequest`。

**没有改**：`S4OneShotRequestFactory.kt`、`S4VerificationTypes.kt`、`RedPoints.kt`、`RecognitionRuleValidator.kt`、`RecognitionCache.kt`、证据/行契约、v82 解析器、v83 映射器、UI/产品入口。默认 binder 只支持 v81/v86 一次性口径，不改变真实 reviewer 的缺位状态。

**仍需注意的边界**：真实 reviewer 尚未实现。将来接适配器时必须在同一 `S4OneShotRequestConfig` 下用工厂构造并核对 `prepared.request.model == request.model`，不得按另一份配置重新算摘要；W-G05 失败账目、W-G06 真实 S3 上下文、W-G07 真实最高推理档证据及真实 reviewer/transport 仍未闭合，真实 S4 保持关闭。v87 清掉的是“引擎已经拿到有效 profile 却仍用旧摘要记账/算缓存”的 W-G11 接线错配。

## 2. 测试变更（不降门限）

- [`S4VerificationEngineTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt)：
  - 新增 `defaultOneShotBinderKeepsReviewerRequestEvidenceAndCacheProfileAligned`：默认 binder 下 reviewer 收到的 `request.model` 等于工厂按该请求重算的有效 profile；`EvidenceCall.promptVersion/promptHash/paramsHash` 与 `S4ReviewCacheKeys.keyFor(request)` 全对齐；模型身份/版本/档位保持；仍无自动结案。
  - 三处旧的 `assertEquals(reviewerModel/finalModel, request.model)` 因默认绑定引入真实摘要变化，改为核对模型身份/版本/档位 + `v21-s4-one-shot-1.0.0`，新测试再严格核对哈希；没有删断言、没有放宽阈值。
- [`S4OneShotRequestFactoryTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4OneShotRequestFactoryTest.kt)：
  - 新增 `modelBinderReturnsOnlyTheEffectiveProfileAndUsesTheSameConfiguration`：显式 `maxOutputTokens=2048, temperature=0.3` 下 binder 结果等于工厂准备结果、paramsHash 取实际配置、重复绑定幂等、调用方请求对象不被原地改写。
- [`RecognitionEvidenceCacheTest.kt`](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceCacheTest.kt)：按新行为核对缓存请求使用新 promptVersion/实际 promptHash/默认 paramsHash，并保留缓存命中的模型标识、档位与零 token/费用断言。

全部为仓库内合成对象；没有联网、真实模型、真实页识别或产品写入。

## 3. 实测

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :core:recognition:jvmTest --rerun-tasks` | **BUILD SUCCESSFUL**；core **30 套件 / 361 测试 / 0 失败 / 0 error / 0 skipped**（v86 359 + 新 2）；`S4VerificationEngineTest` **19/19**、`S4OneShotRequestFactoryTest` **6/6**、`RecognitionEvidenceCacheTest` **10/10** |
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **BUILD SUCCESSFUL**；App **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped** |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**；111 tasks（18 executed / 93 up-to-date）；core/App 的 JVM、两个 iOS 目标、Android main 编译与依赖检查通过 |

未跑 native/Android **测试**（既有 D-090 JVM-only 测试阻塞未修），只做编译；未跑真实模型、真实识谱、真实 S4/S5、页证据或产品入口，不宣称准确率、速度或 K1–K6。

## 4. 审计与边界

- 机器证据：[v87 审计目录](evidence/route-detector-2026-12-22-v87-s4-effective-profile-propagation/README.md)。纯 Python 标准库只读脚本固定 **15** 个输入 SHA-256，**499 条断言通过**；不运行 Gradle/Kotlin、不联网、不调模型、不写工作区。
- 核对新绑定文件纯 commonMain、只调用工厂一次并只返回有效 profile、无 transport/reviewer/engine/result/usage/evidence/平台依赖；新符号生产引用仅绑定文件与引擎，`S4OneShotRequestFactory.prepare(` 生产调用 **1** 处在绑定文件。
- 核对引擎默认 binder、绑定只一次、绑定位置早于唯一 `reviewer.review` 调用、`unboundRequest` 绑定后不再使用、两条 `buildCall` 与 `S4ReviewCacheKeys.keyFor(request)` 全走同一绑定 `request`；`EvidenceCall` 的 prompt/params 摘要取 `request.model`。
- 核对 `S4AutomaticReviewGuard` 仍在初始 S3/红点收集之后、红点循环之前、reviewer 之前，R-04 规则码、固定 pending 原因与 v85 行为保持；未加 observation 补丁；`S4ReviewRequest/Result/Usage`、缓存键算法、规则校验器、请求工厂、证据契约均未改。
- 核对 2 个新测试名与源码断言存在、JUnit 计数 core 30/361/0/0/0、App 108/877/0/0/0，以及 engine/factory/cache 三个定向类计数。
- 脚本 SHA-256 `1579e3aa1b5cf83e03c94fcd2ac389ca1c8093c6d57b74cef47e082e7647c476`；单行 JSON SHA-256 `94c32513a7ebaf41de6b7cbf1e3a31c386108659d84c6faa96947a36a5b08934`；`py_compile` 通过并清缓存，仓库根与 `/tmp` 两次 stdout 逐字节一致。
- 冻结契约/schema/规则/模型/产品未改，无新产品 D、无修复；Q-06 的旧守卫在 v87 仍在，W-G05–W-G10 与 D-046–D-095 保持，不宣称真实识别/S4/S5/准确率/速度/K1–K6。

## 5. 本轮收尾与下一轮

- **计划出处**：v86 §5 下一轮 v87 / W-G11；v81 §2–§4/§6–§7；实施计划 v86 下一轮。
- **完成项**：实现 S4 reviewer 调用前有效 profile 绑定；引擎 reviewer request、成功/失败账目与缓存键统一使用同一绑定请求；2 条新离线测试与 3 处旧断言适配；core/App JVM 全绿、跨目标编译与依赖检查通过；文档、审计与证据落盘。
- **新登记的问题**：无新产品 D；W-G11 引擎侧有效 profile 回传闭合。真实 reviewer 尚未实现，W-G05/W-G06/W-G07/W-G08/W-G09/W-G10 与 D-046–D-095 保持；Q-06 不再等待用户选择旧 A–D，已按用户最新方向转 v88。
- **下一轮 v88 / Q-06 自动校核方向改造**：先只读/设计并形成最小改造：为 R-04 单引用 accidental observation 一致性提供结构化子例身份；取消“含 R-04 整页一律不校核”的旧守卫；禁止用 `RULE_FALSE_POSITIVE` 整组消音或粗粒度 `code+measure` 结案；增加最小 observation 修正白名单（先设计具体补丁形状/证据与审计）并补正反测试。不得直接接真实模型/切产品；先做纯离线实现与验证。
