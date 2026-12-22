# V21-203 / S5 · V21-501：W-C 第二段 · S3 宿主输入核验与逐行 carry runner（v79）

日期：2026-12-22。计划出处：[v78 §5/§7](V21-203-S5-WC-CONTEXT-REVIEWER-v78.md)、[v73 §5/§7](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v78 下一轮。

> **状态：App 内部 S3 宿主输入核验与逐行 carry runner 已实现，14 条新增离线合成测试通过，未接产品。** 它只把调用方明确提供的宿主 seed 接入未改动的 `RecognitionRuleValidator.validateLine`，并按原系统顺序传递校验器实际返回的 carry。它不产生宿主 seed、不调用模型/S4/reviewer、不运行页 finalizer、不写 `RecognitionEvidence`/页包/Score/磁盘证据，也不代表 S3 通过、真实识谱或 K1–K6。产品仍走旧链。

## 1. 本轮交付

新增 App 内部边界 [S3HostPageExecution.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S3HostPageExecution.kt)：

| 类型 / 入口 | 含义 |
|---|---|
| `S3HostLineSeed` | 每个物理系统一份显式宿主预期：`expectedStartMeasure`、`initialAttributes`、`previousLineEndAttributes`、`isFinalLine`；没有默认值。 |
| `S3HostPageSeed` | 本页如何进入连续序列（`SequenceStart` / `Continue`）+ 与系统同长的逐行 seed。 |
| `S3HostCarryContinuation` | 只有非末页 `Completed` 才产生的续页令牌，保存该页最后实际 `carry` 与页号；私有构造。 |
| `S3HostValidatedLine` | 保留本行 seed、实际传入的 `ValidationContext`、原 `LineResult`、进入 carry、完整 `RuleLineOutcome`（全部 Violation 与输出 carry）。 |
| `S3HostPageRun.Blocked` | 输入、页/系统绑定或 seed 不一致；带原因与说明，没有任何已校验行。 |
| `S3HostPageRun.Completed` | 整页所有系统都已按原顺序调用未改动校验器；含每行结果、最终 carry、可选续页令牌。**有违规仍是 Completed，不是页通过。** |
| `S3HostPageExecutor.validatePage(s1, s2, seed)` | 唯一入口；先完成所有核验，再逐行调用 `validateLine`。 |

未改任何 core、CLI、契约、规则、S4、模型、S1/S2/W-B 源码或产品入口；新增依赖 0。

## 2. 行为口径

### 2.1 先绑定同页输入，再做任何校验

以下全部在第一次 `validateLine` 前检查；任一不符整页 `Blocked`，不会先校验前一行、不返回部分结果：

1. `S1RealPageOutput` 的原 `manifestJson`、`manifestSha256`、typed `manifest` 必须对应同一规范对象：严格 parse、规范重编码逐字节等于原文、哈希匹配、parse 结果等于 typed manifest。
2. 只接 `quality.status=pass`、`noStaff=false`、`systems` 非空；manifest 系统 ID 不重复、`order` 是原列表 1..N、crop SHA 形状合法。
3. S2 必须是 `S2HostPageRun.Completed`；`NotStarted`/`Failed` 不当作零违规。`pageIndex/pageId/manifestSha256` 必须等于当前 S1。
4. S2 系统数、每项 `systemId/order/cropSha256` 与 manifest 原位置逐项相等，且每项最终 `LineResult.systemId/cropSha256` 也相同；不是按 ID 查找重排。
5. 宿主 `seed.lines` 必须与 manifest 系统同长；逐行预期属性/终行标志不能由候选行或上一候选补出。

未改 `PageManifestJson`、`S1RealPageProducer`、`S2HostPageExecutor` 或 `RecognitionRuleValidator`；这里只核对，不重新解释或改写它们的结果。

### 2.2 显式宿主事实，不从候选反填

- `ValidationContext.pageIndex` 取已绑定 manifest 的页号；其余三项逐项取当前行宿主 seed。
- `expectedStartMeasure` 每行都由宿主显式提供，不由上一候选行的小节数推导。即使上一候选只有 2 个小节而宿主明确下一物理系统从第 4 小节开始，runner 也把 4 交给 R-02；候选报 3 时保留为 R-02 红点，不擅自改 seed、不重编号，也不因这个候选错误阻塞整页。
- `initialAttributes` 是 R-13 的独立预期；候选自己的顶层谱号/调号/拍号不会用来生成它。测试中候选故意是 `C3/2 major/3÷4`，宿主 seed 是 `G2/0 major/4÷4`，实际得到 R-02 与 R-13 红点。
- `previousLineEndAttributes` 只原样进入 `ValidationContext` 供 R-13 诊断；页内第 2 行起必须显式非空。显式新序列起点也允许带宿主已知的上一行末尾属性，仅作诊断，不等于有未闭合 carry。
- `isFinalLine` 只由宿主给；非末行声明 `true` 会提前清空未闭合 tie/slur，因此整页拒绝。最后一行为 `true` 时没有续页令牌；为 `false` 时保留实际 carry 并可续页。
- `expectedStartMeasure < 0` 拒绝；小节号/弱起/属性是否满足规则仍完全由未改动 S3 判定。

现有 S1/S2 对象仍不携带这些宿主事实；runner 只接受显式 seed，不从页面内容猜。**谁来生产这些 seed 仍是 W-G06 的待接线项。**

### 2.3 carry 只从实际结果来

- 显式 `SequenceStart` 用空 `RuleCarry()`。
- `Continue` 只能拿上一次 `S3HostPageRun.Completed.continuation`；令牌由私有构造 + 内部工厂产生，保存上一页 `finalCarry`。它要求 `previousPageIndex + 1 == 当前 pageIndex`，且续页首行有显式上一行属性。
- 页内第 0 行用进入页面的 carry；每次调用 `validateLine(result, context, carry, isFinalLine)` 后，下一行只收到这次未改动校验器实际返回的 `outcome.carry`。
- 即使实际 carry 为空，跨页仍必须使用上一页返回的令牌；没有默认空 carry 猜测。测试证明上一页正常结束、最后一行为非终行且 carry 为空时，下一相邻页可通过令牌继续；跳页或不带令牌的续页不可构造/被拒。
- 违规不是 runner 的改写信号：保留全部 Violation 与 carry，不删、不抑制、不替换候选、不调用 S4。

### 2.4 `Completed` 不等于规则通过

- `Completed` 表示所有输入绑定成立且每个系统都跑了未改动 S3。`violations` 可能非空（例如末行未闭合 tie/slur、候选小节号或属性与宿主预期不符）。
- `S3HostPageRun.Blocked` 表示输入不能安全校验；它不产生 Violation，也不表示规则通过。消费方不能用 `lines.isEmpty()` 判断通过。
- 本对象不是 `AcceptedPage`、`RecognitionEvidence`、`PageLineOutcome`、`RecognitionPageResult`、四文件页包或 `Score`，没有页证据字段/落盘路径。

## 3. 验证实跑

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。全部是仓库内合成内存夹具；无真实网络、模型请求、真实识读、页证据或产品切换。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped**（v78 无新增测试；v77 107/863 → 本轮 +新 `S3HostPageExecutionTest` **14** 条，应为 108/877） |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（21 executed / 90 up-to-date）；core/App 的 JVM、两个 iOS 目标、Android main 编译与依赖方向/平台边界检查通过 |

**未做/不宣称**：未重跑 core/CLI 测试（本轮未改 core/CLI，历史数不是本轮新执行）；native/Android **测试**未跑（D-090 既有 JVM-only 测试阻塞未修），只做编译，不宣称三端测试；未联网、未调模型、未证明端点/识别准确率/耗时或 K1–K6。

14 条新增测试覆盖：

1. 两系统只传上一行未改动校验器实际返回的 tie carry，逐项核对 context 与最终空 carry；无违规；
2. 末行带未闭合 tie + `isFinalLine=true` 得到 R-06、最终空 carry、无续页令牌；
3. 非末页 tie carry → 令牌 → 相邻下一页首行收到完全同一 carry，闭合后无 R-06；
4. 非末页实际 carry 空 → 仍需令牌 → 相邻页可继续且不靠默认构造；
5. 续页跳页或首行不提供上一行属性 → `SEED_SEQUENCE_INVALID`；
6. 显式新起点仍可保留宿主已知的上一行属性，只进入 R-13 诊断；
7. seed 数量不符、负起始小节、非末行提前 `isFinalLine=true`、页内后继行缺上一行属性分别拒绝；
8. 下一行起始小节不用上一候选小节数推断；宿主给的 4 保留，候选的 3 成为 R-02 红点；
9. 非 Completed 的 S2（`Failed`）拒绝，不把失败当零违规；
10. S2 的 pageIndex/pageId/manifest SHA 三种异页/篡改分别拒绝；
11. 系统 ID、order、S2 crop、LineResult crop、系统数五种绑定篡改分别拒绝；
12. manifest 哈希错、非规范 JSON、skipped 页、无系统空页分别拒绝；
13. manifest 重复 systemId 或 order 与原列表不符（由规范编解码保留后到 runner 核验）拒绝；
14. 显式 seed 控制 R-02/R-13，保留候选原对象且 Violation 不被吞。

## 4. 机器证据与边界

- [v79 审计目录](evidence/route-detector-2026-12-22-v79-s3-host-runner/README.md)：纯 stdlib 只读脚本，固定新实现/测试与 **12 个未改核心/契约/W-B/构建/上一轮报告** 文件 SHA-256；核对新符号只在自身 App 内部文件出现、无可执行 S4/reviewer/模型/finalizer/证据/IO/协程引用、唯一 `validateLine` 调用、显式 seed/续页/空 carry 代码锚点、35 项源码断言，并实读已产出的 JUnit XML 核对 108/877/0/0/0 与新增 14 个用例名。脚本不跑 Gradle、不写工作区、不联网/调模型。
- 新实现 SHA-256 `7380da6ebd482b3b8b10af6685382855d3c5e2020c349f0f9505540443749118`（309 行）；新测试 SHA-256 `9622f31ff06cdbc18a45d129389ea7ac794206f62e364fb2968be227990eb50d`（593 行）。
- 审计脚本 SHA-256 `cf076ec72c56448ebf77ac824d99502553d2cea86cd1189632dc89a010ebac93`；单行 JSON SHA-256 `54ab53d3b3b320ae44e692ab360a34e5b5f3989c8ec954d4255a52666179e9ae`。`py_compile` 通过；仓库根与 `/tmp` 运行 stdout 逐字节相同。
- **不改冻结契约**：`RecognitionContracts.kt`、`PageManifestJson.kt`、证据 schema、页 finalizer、S4 引擎与 v78 报告等固定输入哈希不变。新增依赖 0。
- **新登记问题**：无新产品 D 编号，无修复 D。W-G06 仍是宿主预期事实没有生产来源；本轮只接受显式 seed。W-G05/W-G07/W-G08–W-G10 与 Q-02/Q-06 均保持；S4 真实 reviewer/Q-06 自动结案关闭仍未做。

## 5. 本轮收尾与下一轮

- **计划出处**：`V21-203-S5-WC-CONTEXT-REVIEWER-v78.md` §5/§7、`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §5/§7、`IMPLEMENTATION-PLAN.md` v78 下一轮。
- **完成项**：App 内部 S3 宿主输入核验/逐行 carry runner、续页令牌、逐行显式 seed 与 14 条合成离线测试；App JVM 108/877、四目标编译与依赖检查通过；文档和只读审计证据落盘。
- **新登记的问题**：无新产品 D；W-G06 仍待真实宿主 seed 来源；真实 S4 reviewer、最高推理档选择、Q-06 自动结案禁用边界与 W-G05 页证据口径未做，不能把本轮当作真实 S3/S4 或产品验收。
- **下一轮 v80 / W-C 第三段**：先只读核对真实 S4 reviewer 需要的输入/可发送消息与工具、现有 S2 传输/模型工厂可复用的边界、供应商最高推理档真实选择来源，以及 Q-06 未裁定下哪些 S4 路径必须硬拒绝；不接真实模型、不改 S4/契约、不写页证据或切产品。只有在 reviewer 边界和 Q-06 裁定均明确后才接真实 S4。
