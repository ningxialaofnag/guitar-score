# T-0602：崩溃上报与关键埋点（R53 已废弃产品入口）

> **2026-12-18 · R53**：产品版没有可用的上报端点，设置里「匿名使用统计」开关已移除。
> `AppTelemetry` 强制关闭采集（不依赖旧偏好），启动时删除旧版 `Documents/Telemetry`
> 里的队列与运行标记。以下 §1–§7 是 T-0602 当时的实现记录，界面入口与“默认开”
> 的口径不再有效；采集器只留给内部测试。

> 角色 A4（客户端）· 2026-12-14 · 交付物：**埋点表**（本文档 §2）+ 应用外壳里的可关闭采集器
> 对应《详细方案》§15.3 可观测性、§18.4 合成测试；`agents/cards.yaml` T-0602。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| 事件模型 / 编码 | `ios/app/src/commonMain/kotlin/com/guitarscore/app/telemetry/Telemetry.kt` | `TelemetryEventType`（6 个事件名）、`TelemetryEvent`、`TelemetrySink` / `TelemetrySettings` 接口、内存实现、JSONL 编解码 `TelemetryCodec`（无第三方库；坏行返回 null） |
| 采集器 | `.../telemetry/TelemetryRecorder.kt` | 开关 → 附加设备环境 → 写队列 → 500 条上限裁剪；六个事件的字段构造（字段名与 §2 一一对应）；所有失败静默（不拖垮主流程） |
| 指标聚合 | `.../telemetry/TelemetryMetrics.kt` | 从事件流算出六个关键指标 + 可读文本 `TelemetryMetrics.render()` |
| 门面 / 平台缝 | `.../telemetry/AppTelemetry.kt` | `expect` 存储/开关/设备/时钟/运行标记 + `AppTelemetry`（调用点只认它；异常全吞）；`newSessionId()`、`recoverInterruptedOperation()` |
| iOS 落点 | `ios/app/src/iosMain/.../telemetry/Telemetry.ios.kt` | `Documents/Telemetry/events.jsonl`、`operation.marker`、`NSUserDefaults` 开关（默认开）、机型/系统/版本（模拟器取 `SIMULATOR_MODEL_IDENTIFIER`） |
| jvm 落点 | `ios/app/src/jvmMain/.../telemetry/Telemetry.jvm.kt` | 内存实现，只给 `:ios:app:jvmTest` 用（不写盘） |
| 接线 | `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`、`ScoreDocument.kt`、`EditHost.kt`、`practice/PracticeController.kt` | 六个事件接到 `ReaderScreen` 装载、指法编辑/锁定、听音校准开始/结束；设置页「匿名统计」开关（2026-12-15 从曲库页底部移入设置页，曲库页不再显示任何版权/统计信息）；`ignoreLastProblem()` 给「忽略误报率」真实入口 |
| 测试 | `ios/app/src/commonTest/.../telemetry/TelemetryTest.kt`（10 个）、`practice/PracticeEndToEndTest.kt`（+1） | 编解码、开关/清空、队列上限、环境字段、六项指标口径、unclean_exit 恢复、忽略误报写入契约字段 |

**为什么放应用外壳、不动 `core/`**：埋点是应用层职责（A4），不是业务算法；`core/` 依赖表与
`checkCoreDependencies` 原样保持。Android / 鸿蒙外壳落地时复用同一份 `commonMain` 采集器，
只需补各自的 `actual`（T-0601/后续卡）。

## 2. 埋点表（交付物）

### 2.1 六个关键指标 → 事件

| # | 指标 | 事件（`name`） | 触发点 | 字段 | 计算口径 |
|---|---|---|---|---|---|
| 1 | 打开谱面成功率 | `score_open` | 曲库点开一首歌：装载成功时记 `ok=true`；读盘缺失、核心管线抛异常时记 `ok=false` | `ok`、`duration_ms`（读盘→装载完成）、`note_count`（谱面事件数，失败为 0）、`error_kind`（异常类名或 `missing_asset`）、`score_session` | `sum(ok=true) / 全部 score_open`；失败按 `error_kind` 分组 |
| 2 | 指法求解耗时分布 | `fingering_solve` | 装载成功、指法求解完成后 | `duration_ms`（**只算 solve**，不含解析/展开/排版）、`event_count`、`assignment_count`、`candidate_count`、`algo_version`、`score_session` | `duration_ms` 分桶 `0-99` / `100-299` / `300-999` / `1000+`（左闭右开）+ p50/p90（最近秩）；`algo_version` 用于复现问题（§15.3） |
| 3 | 手动修改率 | `fingering_edit` | 改指法提交成功/被拒；锁定/解锁生效后 | `action` ∈ `apply`/`rejected`/`lock`/`unlock`、`edited_notes`（此刻 `user_modified` 的条数）、`assignment_count`、`neighbors_recomputed`（apply 才有）、`score_session` | 每个 `score_session` 取**最后一次** `edited_notes` ÷ 该 session 的 `assignment_count`（来自 `fingering_solve`）；未编辑的会话记 0；总率 = Σ分子 / Σ分母 |
| 4 | 录音校对完成率 | `practice_start` + `practice_finish` | 点「开始听音」成功；点「结束并查看报告」得到报告 | start：`strictness`、`score_session`。finish：`report_ms`、`total_notes`、`judged_notes`、`correct_notes`、`wrong_notes`、`missed_notes`、`undetermined_notes`、`accuracy`（无则为 `none`）、`ignored_errors`、`corrected_notes`、`degraded`、`score_session` | `practice_finish` 条数 ÷ `practice_start` 条数 |
| 5 | 忽略误报率 | `practice_finish`（同 #4） | 实时练习中点「把最近一条错音记为误报」→ `ignored_error_note_ids`；收尾汇总 | `ignored_errors`、`wrong_notes`、`missed_notes` | `ignored_errors ÷ (ignored_errors + wrong_notes + missed_notes)`；分母为 0 记 0 |
| 6 | 崩溃机型分布 | `crash` | 核心逻辑异常被边界接住；下次启动发现上次的运行标记未清 | `symbol`（核心函数名）、`kind` ∈ `exception`/`unclean_exit`、`error_class`、`top_frame`（只留函数名）、`device_model`、`score_session` | 按 `device_model` 计数（另按 `symbol` 统计崩溃符号分布） |

### 2.2 每条事件都带的字段

| 字段 | 说明 |
|---|---|
| `name` | 事件名（上表 `wire` 字符串，改名即破口径，不要改） |
| `at` | 事件时间戳（毫秒，墙上时钟） |
| `device_model` | 机型标识：真机 `uname().machine`（如 `iPad16,3`）、模拟器 `SIMULATOR_MODEL_IDENTIFIER`、jvm `os.arch` |
| `os_version` | `UIDevice.systemName + systemVersion`（如 `iPadOS 26.5`） |
| `app_version` | `CFBundleShortVersionString`（当前 `0.1.0`） |
| `score_session` | 一次「打开一首曲子」的不透明编号 `s<毫秒时间戳>`，用于把同一首歌的 solve/edit/practice 串起来；不关联账号 |

### 2.3 隐私边界（明确不采集）

- 不采集：谱面内容、标题、文件名/路径、批注文字、录音、原图、用户姓名/账号、设备唯一标识、位置、IP。
- `error_class` / `top_frame` 只保留类名与第一帧函数名；异常 `message` 正文一律不写（可能含谱面片段）。
- `score_session` 只是时间戳短串，不是用户标识。
- 开关默认开；轮询协议只在启动/关闭开关时读写平台设置，不读账号。

## 3. 崩溃上报覆盖的核心逻辑符号与两种来源

| 符号 | 来源 | 触发点 |
|---|---|---|
| `ScoreDocumentBuilder.buildEditHost` | `exception` | `ReaderScreen` 装载 `try/catch`（解析/展开/求解/排版任一步抛出）；同时写一条 `score_open{ok=false}` |
| `FingeringEditSession.apply` | `exception` | `ScoreEditHost.applyFingering` 的 `catch (t: Exception)`（内部不变式异常被转成拒绝对话，同时记崩溃符号） |
| `PracticeController.finish` | `exception` | 听音校准 `onFinish` 的 `try/catch`（`PracticeSession.finish` 抛出时） |
| `ScoreDocumentBuilder.buildEditHost` | `unclean_exit` | 装载开始时写 `operation.marker`，`finally` 清除；若进程在装载中崩溃（信号级/OOM/被杀），下次启动 `AppTelemetry.recoverInterruptedOperation()` 补报并清标记 |
| `PracticeSession.finish` | `unclean_exit` | 同上，覆盖听音收尾阶段 |

- `exception` 的 `error_class` = `Throwable::class.simpleName`，`top_frame` = 栈第一帧的函数名（去掉文件/行号）。
- `unclean_exit` 的 `device_model` 即上次运行的机型；它把「崩溃符号」覆盖从 Kotlin 异常扩到进程级异常终止。
- **局限（诚实记录）**：
  - 没有装原生信号处理器（Swift `signal`/`NSSetUncaughtExceptionHandler`），所以 `unclean_exit` 只能定位到「哪个核心操作」，不能给出真实指令地址/调用栈；
  - 若进程恰在核心操作执行中被用户强行结束/后台回收，下次启动会记一条 `unclean_exit`（少量误报）；
  - 真机上的信号级崩溃尚未实测，只在模拟器上手工注入 `operation.marker` 验证了恢复链路（§6）。

## 4. 存储、开关与导出

| 项 | 现状 |
|---|---|
| 事件队列 | iOS：`Documents/Telemetry/events.jsonl`（一行一条 JSON，原子写）；Android：`filesDir/Telemetry/events.jsonl`（开关与运行标记在 SharedPreferences `telemetry`）；jvm：内存 |
| 上限 | 500 条，超出丢最旧；写入失败静默丢弃（不抛异常进界面） |
| 开关 | 设置页「匿名统计」卡片（显示已开启/已关闭，点击整行切换；关闭即清空未上报队列）；iOS 持久化在 `NSUserDefaults` 键 `com.guitarscore.telemetry.enabled`（默认开），Android 在 SharedPreferences；**关闭即清空未上报队列** |
| 运行标记 | iOS：`Documents/Telemetry/operation.marker`；关闭开关时不再写，启动恢复时无条件清除 |
| 读取/导出 | `AppTelemetry.rawLines()`（JSONL 原行）与 `AppTelemetry.metrics()`（六项指标聚合）；`TelemetryMetrics.render()` 输出人读文本。当前没有界面导出按钮。 |
| 网络上报 | **未接**：本仓不做服务端，也没有可用的上报端点；事件只落本机队列，等待后续接入传输层（需要后端地址与隐私协议）。本轮没有伪造一条「已上传」的链路。 |

> 结论口径：T-0602 的交付物（埋点表 + 六个指标 + 崩溃符号采集 + 可关）已落地；
> 网络传输与鸿蒙外壳是剩余项（安卓外壳已接，见 §7）；状态见 `agents/status.yaml`。

## 5. 设计取舍

1. **为什么手写 JSONL 编解码**：只有自己写入的固定形状；不引第三方序列化依赖（app 外壳的依赖表也有意收紧）；坏行跳过而不是抛异常——遥测文件坏了不能影响主流程。
2. **为什么 `score_session` 用时间戳短串**：不需要账号或设备指纹就能做会话内聚合（手动修改率要「同一首歌的最后状态」）；毫秒时间戳足够避免同机并发冲突。
3. **为什么「手动修改率」分母用 `assignment_count` 而不是谱面事件数**：延音终点、休止符不产生指法条目，用户不可能「修改」它们；分母用可编辑的指法条数才反映真实的手动修改比例。
4. **为什么忽略误报要做界面入口**：只有字段而没有动作，`忽略误报率` 恒为 0，等于没埋。`PracticeController.ignoreLastProblem()` 把最近一条错音/漏音的 `note_id`（按 `timeline.events[linearIndex]` 查）交给契约 `ignored_error_note_ids`；实时面板出现「把最近一条错音记为误报」按钮。
5. **为什么用操作标记补进程级崩溃**：不引平台专属信号代码就能把「核心符号」延伸到进程被异常终止；代价是少量误报（见 §3 局限）。

## 6. 验证

| 验证 | 结果 |
|---|---|
| `./gradlew :ios:app:jvmTest` | **87 tests / 0 failed**（新增 11：TelemetryTest 10 + 忽略误报端到端 1；全量 jvm 见本轮 G0） |
| `./gradlew :ios:app:compileKotlinIosArm64` | 通过（iOS actual 的 Foundation/`utsname`/`NSUserDefaults` 均编译通过） |
| 模拟器实测（iPad Pro 13-inch (M5)，iPadOS 26.5，`bash ios/build_app.sh` + `simctl`） | 打开 `sor-op60-no1-c-major` 后落盘：`score_open{ok=true, duration_ms=474, note_count=64, device_model=iPad17,4, os_version=iPadOS 26.5, app_version=0.1.0}` 与 `fingering_solve{duration_ms=261, event_count=64, assignment_count=64, candidate_count=2, algo_version=fingering-beam/1.0.0+rules/1.0.0+righthand-dp/1.0.0}` |
| unclean_exit 恢复 | 终止应用后写入 `operation.marker=ScoreDocumentBuilder.buildEditHost`，重启后事件队列新增 `crash{kind=unclean_exit, symbol=ScoreDocumentBuilder.buildEditHost, device_model=iPad17,4}`，标记文件被清除 |
| 开关界面 | 原曲库页底部那一行已移除；现为「曲库 → 设置 → 匿名统计」卡片（截图 `docs/handoff/assets/ios-settings-2026-12-15.png`；曲库页截图 `docs/handoff/assets/ios-library-settings-entry-2026-12-15.png`） |
| 开关行为 | jvm 单测：关闭后不再写入、清空队列；重新开启后恢复写入 |

## 7. 缺口与下一步

1. **网络上报传输未接**：无后端地址/协议；需要产品侧给端点与隐私同意文案（T-0603 试用前定）。
2. **鸿蒙外壳未接**：安卓外壳已接 `Telemetry.android.kt`（`filesDir/Telemetry/events.jsonl` +
   SharedPreferences 开关/运行标记，2026-12-15 模拟器复核：31 行事件含 `score_open`、
   `fingering_solve`）；鸿蒙仍缺一套 `actual`。
3. **真机信号级崩溃未实测**：`unclean_exit` 只在模拟器上验证了恢复逻辑；原生符号化（signal handler / 崩溃转储）属后续增强。
4. **日志分级与诊断包导出**：§15.3 还提到日志分级与导出诊断包给用户反馈用；本轮只做了事件队列与 `rawLines()/metrics()` 接口，没有界面导出按钮与日志分级。
5. **界面开关只验证了默认态**：模拟器无头环境不能点头部/设置页控件，默认态截图由 `--settings` 启动参数验收，关闭/开启行为由 jvm 单测覆盖。
