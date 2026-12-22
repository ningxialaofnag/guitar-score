# v76 机器证据：W-B 第二段 S2 宿主逐系统执行与调用账目

日期：2026-12-22。对应 [v76 实现说明](../../V21-203-S5-S2-HOST-EXECUTION-v76.md)。本轮在 App 新内部边界实现 `S2HostPageExecutor`/`S2HostCallRecord`：把真实 W-A `S1RealPageOutput` 按 `manifest.systems` 顺序送入未改动 `AgentSystemRecognizer`，并从注入 transport 的外层直接记录每次调用开始时间、usage 和响应哈希，与 S2 trace 对账。仅内存脚本替身与合成 S1 测试；**没有接 S2 真实端点、没有写页证据、没有切产品、没有联网或调模型**。

## 复现

先运行本轮实跑命令（JDK 21，Android 编译需 `ANDROID_HOME=/Users/kevin/Library/Android/sdk`）：

```bash
./gradlew :ios:app:jvmTest --rerun-tasks
./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies
```

再运行只读审计（从仓库根或 `/tmp` 均可）：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v76-s2-host-page-execution/audit_s2_host_page_execution_v76.py
```

脚本用 `__file__` 定位仓库根，只读源码和已完成的 JUnit XML；退出码 0 表示全部只读断言成立，失败非 0 并报 `v76 audit failed: …`。它不运行 Gradle、不写工作区、不联网、不导入应用代码、不调用产品入口。没有本轮 App JUnit XML 时会失败，必须先跑测试。保存单行 JSON：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v76-s2-host-page-execution/audit_s2_host_page_execution_v76.py > docs/recognition-v2.1/evidence/route-detector-2026-12-22-v76-s2-host-page-execution/s2-host-page-execution-v76-audit.json
```

## 哈希

| 文件 | SHA-256 |
|---|---|
| `audit_s2_host_page_execution_v76.py` | `3e9b9ab97d2bb55cd47ded5c221387a38eb70844a50bd2f5ed047a577380a688` |
| `s2-host-page-execution-v76-audit.json` | `4e9eb0a9104ffe256fac11119145c4605e11baf4dc44fee27c0ef8d6e3287312` |
| App 宿主执行器 `S2HostPageExecution.kt` | `daeca8a5ee316e17c76683274ce5861d1eec3bf077a4f4e3c6785af83ec9d279` |
| App 宿主测试 `S2HostPageExecutionTest.kt` | `a20db280916fc2cdf48a66337585c65aa6f71ff14f6ee8b47c3c490450cd7f1a` |

JSON 是 `ensure_ascii=False, sort_keys=True`、紧凑分隔符的单行 UTF-8。仓库根与 `/tmp` 各运行一次，stdout 逐字节相同（`cmp` 退出 0），stderr 空。`implementation_and_tests` 固定本轮 2 个新增文件；`anchored_unchanged` 固定 11 个未改旧文件（S2 协议/调用器/提示词工厂、冻结识别 DTO、页模型/finalizer、v75 传输、W-A 适配器、旧产品路径、App 依赖构建、冻结证据 schema），共 13 个。

## 机器可核结论

- **顺序与继承**：源码只按 `for (item in prepared.systems)` 原列表执行，无 `sortedBy/sortedWith`；首系统 inherited=null，后续取上一系统 `LineResult.clef/key/time`。测试实际让首结果返回 `C3/-3 major/6÷8`，第二请求 user 文本及 `systems[1].inherited` 都收到它，不是写死 G2/4÷4/1。
- **准入前校验**：先核对 manifestSha256、严格解析、typed 相等、规范重编码逐字节相等；quality=pass、非空且非 noStaff；每个系统 crop/PNG 存在、宽高、GrayPng 字节与 SHA 一致。测试覆盖 declared hash 错、坏 JSON、把规范缩进改掉、裁图改 1 字节、缺裁图，全部零调用拒收。
- **无部分成功页**：只有 `Completed` 暴露 `lines`；`Failed` 只有 `completedBeforeFailure` 和失败系统细节。传输失败/结果解析耗尽返回 Failed；首个系统成功、第二个传输失败时 completedBeforeFailure 只含 s01，无完整 lines。`ObservingTransport` 只调用注入 delegate 一次；不自动重试。
- **调用账目**：`S2HostCallRecord` 有直接 host 观察的四项（startedAt、hostElapsedMs、observedUsage、observedRawResponseSha256）以及 hostRecordId/systemId/cropSha256、未改 traceCall、hostCacheHit=false、costUsd 恒 null。成功时 trace 与观察的响应哈希、输入/输出 token 逐项相等；传输失败观察 usage/raw=null，trace token 的 0 仅作占位，测试明确断言不当实际 usage。非法 UTC 时钟在 delegate 前被拒，过期日期/时间（2026-02-30T25:00:00Z）也拒绝。
- **工具轮/解析重试都入账**：测试的 3 次 complete（工具调用、坏 JSON 重试、合法结果）均生成记录，kind 为 initial/tool_continue/parse_retry，请求消息数 1/3/5；`get_line_hint` 工具记录保留。解析最终耗尽时两次响应的 usage/raw 哈希仍保留，但返回 Failed。
- **旧边界不变**：冻结 `RecognitionModelProtocol.kt`、`AgentSystemRecognizer.kt`、`PitchLinePromptFactory.kt`、`RecognitionContracts.kt`、页模型/finalizer、v75 传输/W-A、旧产品路径、依赖构建和证据 schema 哈希全部与锚点一致；新增源无网络/文件/打印/finalizer/EvidenceCall/AcceptedPage/Score 调用，没有写 trace/证据。
- **未接产品**：扫描 6 个生产源码根共 100+ Kotlin 文件，5 个新符号（S2HostPageExecutor/S2HostCallRecord/S2HostPageRun/S2HostModelIdentity/S2HostUtcClock）只出现在新实现自身文件，产品/旧链/CLI 调用点 0。
- **JUnit 实读**：App JVM 完整套件 **106 套件 / 848 tests / 0 failures / 0 errors / 0 skipped**，新 `S2HostPageExecutionTest` **8** 条且全部通过、无 stdout/stderr。core/CLI 本轮未重跑（代码未改）；多目标编译命令实跑成功，但结果不被 JUnit 计数，也不宣称 native/Android 测试。

## 边界与待办

- `status=bounded_s2_host_sequence_and_call_ledger_implemented_and_tested_offline_not_wired_into_product`。
- **W-G05 未闭环**：本轮只有宿主内部账目载体，不构造冻结 `EvidenceCall` 或 `RecognitionEvidence`；`stage` 映射（initial/tool_continue/parse_retry → schema 枚举）、`attempt_id` 命名、失败调用在要求非空 raw hash/token 的 `EvidenceCall` 中如何表达、S2 调用如何与 S4 ledger 合到 `PageLineOutcome` 仍待下一段明确并实现。不能把 hostRecordId 冒充 attempt_id，也不能把失败 usage=null 或 cost=null 改成 0/全零 SHA。
- **生产提示词仍是里程碑子集**：测试使用未改 `PitchLinePromptFactory` 验证真实 promptVersion/hash 绑定与 `milestone_pitch_only` 原样保留；执行器不把这种输出认证成全字段识谱，也不自动断言它可过 S3。
- W-G06–W-G10 保持；无新产品 D，D-046–D-095、Q-02/Q-06 保持未修；无真实模型/网络/真实识谱/准确率/速度/K1–K6。
