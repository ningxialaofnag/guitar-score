# v87 · S4 有效 profile 回传只读审计

对应报告：[V21-203-S5-WC-S4-EFFECTIVE-PROFILE-v87.md](../../V21-203-S5-WC-S4-EFFECTIVE-PROFILE-v87.md)。

## 文件

- `audit_s4_effective_profile_v87.py`：纯 Python 标准库只读脚本。
- `s4-effective-profile-v87-audit.json`：单行、确定性 JSON 结果。

## 运行

在仓库根：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v87-s4-effective-profile-propagation/audit_s4_effective_profile_v87.py
```

脚本不运行 Gradle/Kotlin、不执行模型、不联网、不写工作区，只读已有 JUnit XML 与固定源码/契约/前轮报告。复现 JUnit 计数先按报告 §3 重跑命令；本脚本不会代替重跑。

## 断言与摘要

- **499 条断言全部通过**。
- 固定 **15** 个输入 SHA-256：新绑定文件、改后的引擎与三份测试、未改的请求工厂 / S4 类型 / 红点 / 缓存键 / 证据契约 / 规则校验器、v86 请求工厂报告、v85 Q-06 守卫报告、v81 协议提案。
- 新 `S4ReviewModelBinding.kt` 是纯 commonMain：只有 `S4ReviewModelBinder` 函数接口与 `S4OneShotReviewModelBinder` 类；一次 `S4OneShotRequestFactory.prepare(request, config).request.model` 取有效 profile；无 transport/reviewer/engine/result/usage/evidence/平台依赖，不改请求各部分。
- 引擎新增默认构造参数 `modelBinder: S4ReviewModelBinder = S4OneShotReviewModelBinder()`；每次 attempt 只构造一个原始 `S4ReviewRequest`、只绑定一次，绑定后的同一个 `request` 才交给唯一 `reviewer.review(request)`，随后异常路径与成功路径的 `buildCall` 都使用它；`S4ReviewCacheKeys.keyFor(request)` 和 `EvidenceCall` 的 `promptVersion/promptHash/paramsHash` 都取绑定后的 `request.model`。原始 `unboundRequest` 在绑定行之后不再出现。
- 绑定在 reviewer 之前；`S4AutomaticReviewGuard` 位于初始 S3/红点收集之后、红点循环与 reviewer 之前，规则码 `R-04` 与 pending 文案保持 v85 行为，**v87 没有解锁真实 S4**。
- 未改 `S4OneShotRequestFactory.kt`（仍为 v86 哈希）、`S4VerificationTypes.kt`、`RedPoints.kt`、`RecognitionRuleValidator.kt`、`RecognitionCache.kt`、`RecognitionContracts.kt`、`RecognitionServices.kt`；仍无 observation 补丁。
- 两个新测试被源码锚定并核对 JUnit：`defaultOneShotBinderKeepsReviewerRequestEvidenceAndCacheProfileAligned`（引擎默认 binder 下 reviewer 收到的 profile、EvidenceCall、cacheKey、模型身份与档位一致）与 `modelBinderReturnsOnlyTheEffectiveProfileAndUsesTheSameConfiguration`（自定义 config 与工厂准备结果一致、重复绑定稳定、调用方请求不被改写）。
- 读取本轮 Gradle 已产出的 JUnit：core **30 套件 / 361 tests / 0 failures / 0 errors / 0 skipped**；`S4VerificationEngineTest` 19/0、`S4OneShotRequestFactoryTest` 6/0、`RecognitionEvidenceCacheTest` 10/0。App **108 / 877 / 0 / 0 / 0**。
- 新符号生产引用只允许在绑定文件与引擎中被检索到（其余 core/App/CLI 生产文件 0）；`S4OneShotRequestFactory.prepare(` 的生产调用为绑定文件 **1** 处；真实 reviewer 实现、网络、模型调用、证据落盘仍 0。
- **边界**：本审计只证明引擎侧有效 profile 已回传并在调用前绑定，不能证明某个真实 reviewer/transport 的配置恰好与 binder 相同；真实 reviewer 尚未实现（W-G07 等仍待），真实 S4 与产品切换继续关闭。Q-06 用户已给“自动修正为主、仅极少数不确定单处人工”的方向，但 v87 保留旧守卫，真正改造从 v88 开始。

脚本 SHA-256：`1579e3aa1b5cf83e03c94fcd2ac389ca1c8093c6d57b74cef47e082e7647c476`。  
输出 JSON SHA-256：`94c32513a7ebaf41de6b7cbf1e3a31c386108659d84c6faa96947a36a5b08934`。  
`py_compile` 通过并清理 `__pycache__`；从仓库根与 `/tmp` 各运行一次，输出逐字节相同。
