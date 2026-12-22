# 第一次统一审计 · 第 20 段 A-P17 演奏模式 / 实时校准 / 转谱（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P17「演奏模式 / 实时校准 / 转谱」**：演奏模式从第 5 / 11 页进入、自动推进、暂停、只下一行、防误触锁定、解锁、继续自动、退出、重进与杀进程重开；实时校准范围、三档判定严格度、跨重开偏好、无输入诚实错误与重试；受控合成 WAV 经公共采集管线完成 8 音实时校准、只读报告、保存为新乐谱、回曲库重开与普通重启。只检查、留证据、登记缺陷，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：M5 封存同一 `ios/build/GuitarScore-debug.app`（版本 `0.2.0 (20261219)`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码、模型或阈值。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP17`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `7592A31D-74D2-4412-ABED-B592E0973171`，竖屏浅色）。见 [device-and-app.txt](artifacts/device-and-app.txt)。
- **起点**：每例前从只读 51 本真实基线 `/private/tmp/r202-start` 硬恢复 `Documents` 与偏好。基线 `Documents` 364 文件 = 51 原谱 PDF、51 本整本稿、219 份校对页、219 条链接、309 个 Library 文件；偏好 plist 字节 1,414、SHA-256 `31aca3f70e26d94308304e2d0b5ff4d425da91e7e82eae7d2e15f73d8c7e1e49`。相关初值 `com.guitarscore.practice.strictness=standard`、《爱的罗曼史》整本 `mx-book-cae87de2864ec2ba` 第 5 / 11 页。见 [baseline-and-seed.txt](artifacts/baseline-and-seed.txt)、[preferences-before.txt](artifacts/preferences-before.txt)。
- **方式**：3 个 XCUITest 全部从 App 真实界面进入和点按；各例前 `reset_seed.sh` 硬恢复并确认输出 364/51/219，只传 `--skip-guide`。A 前重置麦克风权限；B、C 前 `simctl privacy … grant microphone`，用于走到已授权但无输入或让受控 WAV 走公共采集层。测试工程及只读审计代码见 [test/](test/)（不入产品包）。
- **C 夹具**：在恢复后的 `Documents` 临时加入 `/private/tmp/r157-scale.musicxml` → `Library/r157-scale.musicxml`（3,327 B）与 `/private/tmp/r157-practice-scale.wav` → `R157_practice_scale.wav`（630,674 B），夹具进入后 366 个文件；`GS_PRACTICE_AUDIO_FIXTURE` 只把这份 WAV 按墙钟节奏送入公共采集层，不直接造报告。夹具和保存产物的哈希见 [fixture-sha256.txt](artifacts/fixture-sha256.txt)。

## 2. 结果

### 2.1 A · 演奏模式：暂停、只下一行、锁定防误触、继续自动、退出与不持久（134.177 秒，9 张）

- 从第 5 / 11 页 `工具 → 演奏模式` 进入：顶部实读 `第 1 / 81 行 · 含反复 · 自动推进中`，左侧 `‹ 退出` 可点；底栏 `上一行` 禁用 / `下一行` / `暂停自动`（[入口](screens/ap17-performance-entry.png)）。
- 点 `暂停自动`：状态变 `自动已暂停`；等 2 秒仍同一行同一句（[暂停](screens/ap17-performance-paused.png)）。
- 点 `下一行`：只到 `第 2 / 81 行 · 含反复 · 自动已暂停`（[下一行](screens/ap17-performance-next-row-paused.png)）。
- 点 `锁定防误触`：底栏消失，只剩右上 `已锁定 · 长按解锁`（[锁定](screens/ap17-performance-locked.png)）；点谱面中央不翻行；长按约 1 秒解锁，底栏恢复且仍 `第 2 / 81 行 · 含反复 · 自动已暂停`（[解锁仍原行](screens/ap17-performance-unlocked-same-row.png)）。
- 点 `继续自动`：状态回 `自动推进中`，轮询中真实推进到 `第 3 / 81 行 · 含反复 · 自动推进中`（[自动到第 3 行](screens/ap17-performance-auto-advanced.png)）。
- 点 `‹ 退出`：回同本读谱 `第 5 / 11 页`（[退出回读谱](screens/ap17-performance-exit-reader.png)）。再进演奏模式回 `第 1 / 81 行`（[重进第 1 行](screens/ap17-performance-reenter-row-1.png)）；杀进程普通重开 → 同一本仍在第 5 / 11 页 → 进演奏模式仍第 1 / 81 行（[重开第 1 行](screens/ap17-performance-relaunch-row-1.png)）。演奏进度只存在当前会话，不写阅读位置。
- 测后 `Documents` 对基线 0 差异，文件 364；偏好 SHA-256 仍 `31aca3f7…`。

### 2.2 B · 实时校准：范围、三档严格度、跨重开偏好、无可用输入的诚实失败（124.531 秒，9 张）

- 从第 5 / 11 页 `工具 → 实时校准` 进入：初始 `未开始`，范围 `这一遍：从第 5 页起到曲末，802 个音`，严格度摘要 `判定严格度, 标准 ›, 只影响下一遍，不会重算已有成绩。点开比较三档。`（[idle](screens/ap17-practice-idle.png)）。
- 展开三档，白话容差与测试实读一致（[展开时标准已选](screens/ap17-practice-strictness-expanded-before-lenient.png)）：
  - `严格, 稍有偏差就标出：节奏约 ±0.07 秒、音高 ±30 音分。适合已经弹熟、想抠细节的段落。`
  - `标准, 已选, 默认档：节奏约 ±0.12 秒、音高 ±50 音分。适合大多数日常练习。`
  - `宽松, 先放过小偏差：节奏约 ±0.19 秒、音高 ±80 音分。适合刚上手、还不稳定时。`
- 点 `宽松`：摘要变 `判定严格度, 宽松 ›, …`、选项 `已选` 在宽松，状态仍 `未开始`（[选宽松](screens/ap17-practice-lenient-selected.png)）。`收起` 回第 5 / 11 页（[收起](screens/ap17-practice-collapse-reader.png)）；再进仍 `宽松`；杀进程普通重开 → 同本 → 实时校准仍 `宽松`（[重开仍宽松](screens/ap17-practice-relaunch-lenient.png)）。
- 再展开时仍是宽松已选（[展开时宽松已选](screens/ap17-practice-strictness-expanded-before-standard.png)），点 `标准` 还原默认（[还原标准](screens/ap17-practice-standard-restored.png)）。
- 点 `开始校准`（已授权但模拟器无输入）：状态 `没有听到声音`，原因原文 `没有可用的麦克风输入。请检查系统的麦克风权限和音频输入后重试。`，按钮 `重试`；**没有** `正在听你弹`、`本次结果` 或报告（[无输入失败](screens/ap17-practice-no-audio-error.png)）。点 `重试` 仍同错（[重试仍同错](screens/ap17-practice-retry-still-no-audio.png)），同一画面同哈希。`收起` 回第 5 / 11 页；再进是新的 `未开始`，严格度仍 `标准`。
- **旧门 D 观察**：无输入失败时实时区仍显示 `第 51 小节 / 已判 0 音 / 对 0 · 错 0 · 漏 0`。R148 / R201 已有这一观察，本轮不重抄、不另编号；错误状态、白话原因和无本次结果仍清楚，不伪报听音或报告。
- 测后 `Documents` 对基线 0 差异，文件 364；偏好 SHA-256 仍 `31aca3f7…`。

### 2.3 C · 受控 WAV：实时听音 → 只读报告 → 转谱落盘 → 曲库重开 → 普通重启仍在（113.358 秒，11 张）

- 用 `GS_PRACTICE_AUDIO_FIXTURE=R157_practice_scale.wav` 启动。搜 `C 大调音阶练习` 见夹具谱卡（[曲库](screens/ap17-fixture-library.png)）→ 打开 `第 1 / 1 页`（[夹具读谱](screens/ap17-fixture-reader.png)）→ `工具 → 实时校准`。
- 初始 `未开始`，范围 `这一遍：从第 1 页起到曲末，8 个音`，严格度 `标准`（[夹具实时校准初始](screens/ap17-fixture-practice-idle.png)）。
- 点 `开始校准`：显示 `正在听你弹`（[正在听](screens/ap17-fixture-listening.png)）；随后 `已判 8 音`、`对 8 · 错 0 · 漏 0`、`最新判定：第 8 音 · 正确`（[听全 8 音](screens/ap17-fixture-live-eight.png)）。
- 点 `结束并查看报告`：显示 `本次结果`、`100%`、`按「标准」判定`、`对 8 · 错 0 · 漏 0`、`本次 8 音 · 多弹 0 音 · 未判定 0 音`；两小节各 `4 音 · 对 100%`（[只读报告](screens/ap17-fixture-report.png)）。测试断言 `app.textFields == 0`、`app.textViews == 0`，报告没有可编辑字段。
- 点 `保存为新乐谱`：回执原文 `已保存到乐谱：转谱：C 大调音阶练习（2 小节 / 8 个音）`；并显示 `需要人工校对：拍速是按起音间隔估的（按起音间隔中位数估算），刻度可能成倍偏差`（[保存回执](screens/ap17-fixture-transcription-saved.png)）。
- 收起后返回曲库，搜 `转谱` 见新卡 `转谱：C 大调音阶练习, 未知作曲家`（[新卡](screens/ap17-fixture-library-transcription.png)）；打开为 `第 1 / 1 页`（[打开新卡](screens/ap17-fixture-open-saved-reader.png)）。不带 WAV 环境普通杀进程重开仍搜到并打开同一张卡（[重开仍在](screens/ap17-fixture-relaunch-library-saved.png)、[重开再打开](screens/ap17-fixture-relaunch-open-saved.png)）。
- 宿主核对：C 后 `Documents` 367 文件，只比基线多 2 个夹具和 1 份转谱。新文件 `Library/mx-c9b81af2f7d12b1dcf1a3d716903a44f.musicxml` **2,919 B / SHA-256 `f833a17e07c50ec61c32223f8f7a4108f8086b0a9ad042bfa636564f53b949a6`**，与本轮复跑及 R173 原保存产物 `cmp` 逐字节相同；归档在 [artifacts/mx-c9b81af2f7d12b1dcf1a3d716903a44f.musicxml](artifacts/mx-c9b81af2f7d12b1dcf1a3d716903a44f.musicxml)。`xmllint --noout` 通过，解析为 2 小节 / 8 个四分音符 `C3 D3 E3 F3 G3 A3 B3 C4`，每个 `duration=480`、`type=quarter`。C 后偏好 SHA-256 `769d3112…`（C 的最近打开/位置副作用）；最终硬恢复回基线。

## 3. 计数、定向 JVM 与边界

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `R232AP17AuditTests/testAP17A_PerformanceEntryExitLockAndNoPersistence` | 通过 | 134.177 | 9 | 演奏模式入口/暂停2秒不动/下一行只进1行/锁定点谱不翻行/长按解锁仍原行/继续自动到第3行/退出回第5/11页/重进及杀进程重开第1行 |
| `R232AP17AuditTests/testAP17B_PracticeStrictnessNoInputFailureAndReset` | 通过 | 124.531 | 9 | 第5页起802音、三档阈值全列；宽松跨读谱和重开保留、回标准；已授权无输入如实报错、不显正在听/本次结果、重试同错、收起再进未开始 |
| `R232AP17AuditTests/testAP17C_FixtureRealtimeReportAndTranscriptionSave` | 通过 | 113.358 | 11 | WAV经同一采集管线实时判对8音 → 100%只读报告 → 转谱保存2小节/8音与人工校对提示 → 曲库新卡 → 重开 → 不带夹具普通重启仍在且可打开 |

- **3 个 XCUITest 全部通过：372.066 秒、0 失败、29 张截图、20 个不同 SHA-256，全部 2064×2752。** 原始日志 [A](logs/ap17-A.log) / [B](logs/ap17-B.log) / [C](logs/ap17-C.log)；复跑 [C](logs/ap17-C-rerun.log)；逐项值 [observed-values.txt](logs/observed-values.txt)、逐例结果 [test-results.txt](logs/test-results.txt)、宿主对账 [host-verification.txt](logs/host-verification.txt)、散列 [SHA256SUMS](SHA256SUMS)。
- 同哈希截图 8 组（共 29 张 / 20 个不同哈希）：入口=重进=杀进程重启入口；下一行暂停=解锁仍原行；退出读谱=实时校准收起读谱；实时校准 idle=还原标准；宽松已选=重开仍宽松；无输入=重试仍同错；转谱新卡=普通重启后曲库新卡；打开新卡=普通重启后再打开。
- **C 复跑**：从同一基线再次恢复夹具后运行，`testAP17C…` 通过，**106.295 秒、0 失败**；保存的 2,919 B 转谱 SHA-256 仍 `f833a17e…`，与首跑及 R173 原保存产物逐字节相同；以复跑产物归档。见 [ap17-C-rerun.log](logs/ap17-C-rerun.log)。
- **定向 JVM 复验**（JDK 21.0.2，`--rerun-tasks`，两命令 BUILD SUCCESSFUL）：`ios:app` practice 套件 **12 / 0**，`WavFixtureTest` **2 / 0**；`core:audio` `CalibratorReportTest` **12 / 0**、`CalibratorTest` **20 / 0**、`PracticeSessionTest` **5 / 0**。合计 **51 条 / 0 失败 / 0 错误 / 0 跳过**，覆盖低置信/证据不足「无法判定」不计入正确率分母、不算错误类型。见 [jvm-results.txt](logs/jvm-results.txt)、[java practice 日志](logs/ap17-jvm-practice.log)、[audio 日志](logs/ap17-jvm-audio.log)。
- **最终硬恢复**：`reset_seed.sh`（`RESET_MIC=1`）后 `Documents` 364 文件 / 51 原谱 / 219 页稿 / 51 整本 / 219 链接 / 309 Library，对基线 `diff -qr` 0 行；偏好 SHA-256 回到 `31aca3f7…`；Documents 权限 755；App 可执行文件 SHA-256 仍 `789b37bb…40668f`；产品源码改动无。见 [host-verification.txt](logs/host-verification.txt)。
- **新登记缺陷 0 条**；既有 D-096 在 B 的读谱底座仍见 `9 个音暂时排不出指法，其余音已生成六线谱`，不阻断 A-P17、未另编号、未修；D-097–D-101 本段不重验，保持未修。
- **边界**：只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器审；未在真机验证触控、麦克风、真实声学或性能。授予权限后模拟器无输入，只证明「无输入时诚实报错、重试、可收起」；C 的 WAV 是受控合成音，只证明同一采集/判定/报告/转谱链路能听完 8 音并落盘，**不证明真机麦克风、尼龙弦或真实演奏准确率**。报告只读只断言无 textField/textView，未在报告上改音符；界面本轮 `未判定 0 音`，不冒称 UI 生成了「无法判定」；「无法判定不计分母」由 JVM 单测覆盖。未重测识别 >99% / ≤10 秒，不宣称硬指标达成。
- **脚本适配**：沿用 R157/R173 既有操作步骤、断言与 WAV 夹具；只把测试搜索框从占位 StaticText 改为真实 `TextView` 并确认键盘焦点、更新当前 Xcode 工程的类名/打印/截图名，未改产品或期望。本轮没有失败试跑。

## 4. 复现

- 测试工程与只读审计代码：`/private/tmp/ipad-uitest-ap17`（`Tests/R232AP17AuditTests.swift`、`Host/HostApp.swift`、`project.yml`、`reset_seed.sh` 的副本见 [test/](test/)；不入产品包）。
- XcodeGen 后逐例 `/private/tmp/ipad-uitest-ap17/reset_seed.sh` 再单跑 `-only-testing:AP17UITests/R232AP17AuditTests/<方法名>`；B/C 前 `GRANT_MIC=1`；A 前 `RESET_MIC=1`（或先 reset 权限）；C 在 reset 后把 `r157-scale.musicxml`、`R157_practice_scale.wav` 拷到 `Documents` 对应位置。
- `xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap17/IPadUITestAP17.xcodeproj -scheme AP17UITests -destination "id=7592A31D-74D2-4412-ABED-B592E0973171" -derivedDataPath /private/tmp/gs-first-audit-ap17-derived -resultBundlePath <result.xcresult> -only-testing:AP17UITests/R232AP17AuditTests/<方法> CODE_SIGNING_ALLOWED=NO`
- JVM：`JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ./gradlew :ios:app:jvmTest --tests 'com.guitarscore.app.practice.*' --tests 'com.guitarscore.app.audio.WavFixtureTest' --rerun-tasks`；再跑 `:core:audio:jvmTest --tests 'com.guitarscore.core.audio.CalibratorReportTest' --tests 'com.guitarscore.core.audio.CalibratorTest' --tests 'com.guitarscore.core.audio.PracticeSessionTest' --rerun-tasks`。
- 机器摘要：[summary.json](summary.json)；哈希清单：[SHA256SUMS](SHA256SUMS)；偏好快照和转谱产物在 [artifacts/](artifacts/)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P17「演奏模式 / 实时校准 / 转谱」**。
- **完成项**：M5 同一最终包、全新 AP17 专用模拟器、51 本真实基线。3 个 XCUITest **372.066 秒、0 失败、29 张截图（20 个 SHA-256）**。演奏模式入口→暂停 2 秒不动→只下一行→锁定点谱不翻行→长按解锁仍原行→继续自动到第 3 行→退出回第 5 / 11 页→重进/杀进程重开回第 1 行。实时校准第 5 页起 802 音，三档全列，宽松跨读谱/重开保留并回标准，已授权无输入时如实报「没有听到声音」+ 白话原因 + 重试，不显正在听/本次结果，重试同错，收起再进未开始。WAV 夹具 8 音实时判定 → `100%` 只读报告（本次 8 音 / 多弹 0 / 未判定 0，两小节各 4 音）→ 2 小节 / 8 音转谱保存回执与人工校对提示 → 曲库新卡/重开/普通重启再打开；保存产物 2,919 B / `f833a17e…` 与 R173 原保存逐字节相同；JVM 51 条 0 失败；最终基线 364/51/219/51/219 与偏好同哈希。
- **新登记的问题**：**0 条**。既有 D-096 再现未修；D-097–D-101 保持未修；旧门 D「已判 0 音」观察按旧记录规则不重抄。
- **下一轮计划项**：继续第一次统一审计，按主路径表进入 **A-P18「曲目单」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
