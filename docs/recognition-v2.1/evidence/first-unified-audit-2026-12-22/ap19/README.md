# 第一次统一审计 · 第 22 段 A-P19 设置、帮助、关于（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。本段只审主路径 **A-P19「设置、帮助、关于」**：主题跟随系统 ↔ 深色并杀进程重开、操作说明往返、关于与许可版本可读；其余六项设置（指法标注、曲名语言、六线谱节奏、屏幕常亮、默认速度、默认循环）的选项、白话说明、应用、杀进程重开、实际读谱反映与逐项恢复；六线谱节奏开关的画面变化；选项取消、设置外层返回、看谱工具「操作说明」返回原会话。**只检查、留证据、登记缺陷，未改产品源码、模型或阈值。**

**结论：设置、主题、操作说明以及六项设置的读取、应用、持久化、恢复全部通过；但「关于与许可」的识谱模型与许可说明与当前同一最终包不符，新登记 D-103（中，未修），所以本段记「部分通过」，不把版本号可读当作关于内容正确。**

## 1. 环境与输入

- **被测包**：M5 封存同一 `ios/build/GuitarScore-debug.app`（版本 `0.2.0 (20261219)`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）。安装到模拟器的可执行文件哈希同此；未重构建、未改产品源码、模型或阈值。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP19`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `86C3F8C8-7059-492B-83A3-72A3CB95830A`，竖屏浅色）。见 [device-and-app.txt](artifacts/device-and-app.txt)。
- **起点**：从只读 51 本真实基线 `/private/tmp/r202-start` 硬恢复 `Documents` 与偏好。基线 `Documents` 364 文件 = 51 原谱 PDF、51 本整本稿、219 份校对页、219 条链接、309 个 Library 文件（链接清单 9,538 B，219 条非空记录，文件末行无换行）；偏好 plist 1,414 B、SHA-256 `31aca3f70e26d94308304e2d0b5ff4d425da91e7e82eae7d2e15f73d8c7e1e49`。见 [baseline-and-seed.txt](artifacts/baseline-and-seed.txt)、[preferences-before.txt](artifacts/preferences-before.txt)。
- **四段关系**：四个 XCUITest 彼此独立、各自改变并恢复设置；**每例前都**从基线硬恢复 `Documents` 与偏好。均只传 `--skip-guide`。
- **脚本适配**：复用 R175/R203 的四个 XCUITest 步骤与全部断言，只做 AP19 类/方法/截图/打印前缀的机械改名，以及把曲库搜索输入从原来的 `staticTexts` 占位文字聚焦改为 AP18 当前已验证的 `textViews` 聚焦（仍输入同一个「爱的罗曼史」、等待同一目标卡）。把这一处换回原写法后，与 R175 源文件规范化比较无剩余差异；未改产品或期望。见 [adaptation-diff.txt](test/adaptation-diff.txt)、[R234AP19AuditTests.swift](test/R234AP19AuditTests.swift)。

## 2. 结果

### 2.1 A · 主题、操作说明、关于与许可（56.079 秒，7 张）

- 设置初始实读 `主题, 跟随系统, ›, 跟随系统，或固定一套适合自己的明暗外观`；进主题选项见 `选一套界面与谱纸的明暗外观`，深色选项自带说明 `谱纸纯黑`。选深色后设置摘要立即为 `主题, 深色, ›`（[设置深色](screens/ap19-03-settings-dark.png)）。
- 杀进程重开，设置仍读 `主题, 深色, ›`（[重开后仍深色](screens/ap19-04-settings-dark-after-relaunch.png)）；`03` 与 `04` 整屏同 SHA-256。之后点回 `跟随系统, 随 iPad`，设置恢复 `跟随系统`，`07` 与初始 `01` 整屏同 SHA-256（[恢复](screens/ap19-07-theme-restored.png)）。
- 设置页「操作说明」打开 `上手速览`，实读 `看谱手势` 等内容（[指南](screens/ap19-05-guide-back-entry.png)）；点「返回」回到同一设置页。
- 设置页「关于与许可」打开关于页，版本行为 `版本 0.2.0 (20261219)`，点「返回」回到设置（[关于与许可](screens/ap19-06-about.png)）。**该页正文发现 D-103，见 §2.5。**
- 日志关键读数：`AP19-P19 theme initial=主题, 跟随系统, ›...`、`theme after relaunch=主题, 深色, ›...`、`about version=版本 0.2.0 (20261219)`；[A 日志](logs/ap19-A.log)。

### 2.2 B · 其余六项设置：应用、杀进程重开、读谱反映、逐项恢复（165.288 秒，18 张）

- 初始六项实读：`指法标注=演奏默认`、`曲名语言=原文`、`六线谱节奏=0`、`屏幕常亮=0`、`默认速度=1.0×　原速`、`默认循环=关`（[起点](screens/ap19-10-settings-defaults.png)）。各项均带白话说明。
- 指法标注五档全列：`全部标注 / 演奏默认 / 极简 / 仅五线谱 / 仅六线谱`；`极简` 自带 `只保留六线谱与换把提示`，选后设置摘要立即为 `极简`（[选项](screens/ap19-11-annotation-options.png)、[极简](screens/ap19-12-annotation-minimal.png)）。
- 曲名语言三档全列：`原文 / 中英对照 / 只中文`；选 `中英对照` 后说明 `原文在上、译文在下；首次会联网翻译`，随后实读 `曲名与作曲家已翻译`（[语言](screens/ap19-14-language-bilingual.png)）。
- 六线谱节奏 0→1、屏幕常亮 0→1，说明文字保留（`在六线谱上显示节奏符干与符杠`、`看谱时不自动锁屏`）；默认速度三档 `1.0×　原速 / 0.75×　稍慢 / 0.5×　半速` 选 `0.75×　稍慢`；默认循环三档 `关 / 整曲 / 本页` 选 `本页循环`（[速度选项](screens/ap19-17-default-speed-options.png)、[循环选项](screens/ap19-19-default-loop-options.png)）。改完六项摘要：`极简 / 中英对照 / 节奏 1 / 常亮 1 / 0.75×　稍慢 / 本页循环`。
- 杀进程重开，六项全部保留（[重开仍保留](screens/ap19-22-relaunch-settings-kept.png)，`20=21=22` 同哈希）：`极简 / 中英对照（曲名与作曲家已翻译）/ 节奏 1 / 常亮 1 / 0.75×　稍慢 / 本页循环`。
- 从设置返回曲库，新开《爱的罗曼史》到 `第 5 / 11 页`：工具根页实读 `播放速度 0.75×`、`循环 本页`（[读谱工具反映设置](screens/ap19-24-tools-reflect-settings.png)），显示选项摘要实读 `极简`（[显示选项反映设置](screens/ap19-25-display-reflects-minimal.png)）。此读谱截图同时可见既有 **D-096** 的 `9 个音暂时排不出指法，其余音已生成六线谱`，按既有缺陷再现记录，不另编号。
- 逐项恢复默认：重开新进程后六项全部回到 `演奏默认 / 原文 / 节奏 0 / 常亮 0 / 1.0×　原速 / 默认循环关`（[恢复默认并重开](screens/ap19-27-final-relaunch-defaults.png)）；`26=27=10=01` 与设置起点同哈希。
- 日志关键读数：初始、选后、重开后、工具、恢复后六项值均见 [observed-values.txt](artifacts/observed-values.txt) 与 [B 日志](logs/ap19-B.log)。

### 2.3 C · 同一页只切换六线谱节奏的画面变化与恢复（100.020 秒，5 张）

- 起点读谱 `第 5 / 11 页`、节奏关（[关](screens/ap19-rhythm-01-off.png)）；设置开 `六线谱节奏=1`（[设置开](screens/ap19-rhythm-02-settings-on.png)）；杀进程重开读谱仍在 `第 5 / 11 页`，谱面可见六线谱新增节奏符干/符杠（[开](screens/ap19-rhythm-03-on.png)）。
- 杀进程重开设置实读 `六线谱节奏=1`，关回 0（[设置重开后关](screens/ap19-rhythm-04-settings-relaunch-off.png)）；再杀进程重开读谱回到同一页、无节奏符干/符杠（[恢复关](screens/ap19-rhythm-05-off-restored.png)）。
- **按本轮截图实算**（2064×2752 = 5,680,128 像素，全屏 RGB 逐像素）：关 → 开 **18,176 px 变化（0.3200%）**；关回后的 `05` 与出发 `01` **整屏同 SHA-256，0 px 差**。因此变化确实只由节奏开关引入，且关掉并重开后完全恢复。未沿用历史摘要数值。
- 日志读数与截图哈希见 [C 日志](logs/ap19-C.log)、[summary.json](summary.json)。

### 2.4 D · 选项取消、设置外层返回、看谱「操作说明」返回原会话（49.776 秒，4 张）

- 起点设置默认速度 `1.0×　原速`；打开速度选项页（含 `0.75×　稍慢`）后点 `取消`，回设置，速度仍为 `1.0×　原速`；取消后的设置截图 `30` 与设置起点 `01` 整屏同 SHA-256（[取消后设置](screens/ap19-30-settings-after-option-cancel.png)）。
- 设置外层「返回」回曲库，实读设置入口仍在；从曲库新开 `第 5 / 11 页`，工具 → `操作说明` 打开指南（[工具入口](screens/ap19-31-reader-tools-help-entry.png)、[指南](screens/ap19-32-reader-help.png)）。
- 指南「返回」仍在读谱 `第 5 / 11 页`、工具控件存在、指南关闭（[返回原会话](screens/ap19-33-reader-after-help-return.png)）；`33` 与节奏关的读谱 `rhythm-01` 整屏同 SHA-256。
- 日志见 [D 日志](logs/ap19-D.log)。

### 2.5 新登记 D-103（中，未修）：关于与许可仍写已退出的 DeepSeek Flash 云端识谱模型

- **用户可见事实**：`设置 → 关于与许可` 的 [整屏截图](screens/ap19-06-about.png) 中，版本 `0.2.0 (20261219)` 正确可读，但紧接着的卡片标题是 **`DeepSeek Flash · 识谱模型`**，正文写 **`本应用默认通过 DeepSeek API 调用多模态模型 DeepSeek-V4.1-Flash（模型 ID：deepseek-flash）`**，并写模型代码/权重 MIT、本应用不随包分发模型权重、在线 API 适用 DeepSeek 服务条款、**`也可在设置中接入其他兼容模型`**；页面还列 `查看 DeepSeek-V4.1-Flash 模型卡 ↗`、`DeepSeek 模型许可 / 查看 MIT 许可原文 ↗`。页面上没有当前本地检测器的说明。
- **同一最终包的当前事实**（只读核对，不改）：`ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt:22-37` 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY` 明确为 `copisteria/copista-28m+v12-geometry` / `v12` / `no-llm-prompt/v2.3-v12-s1-adapter` / `cpu`，并注明产品入口只接受这一身份、不调用旧识别、不请求 LLM；M5 [host-identity.json](../../replacement-m5-2026-12-22-final-acceptance/host/host-identity.json) 同此；[替代闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) 的 M1/M4/M5 记录也写明当前走本机宿主的本地检测器，且 M4 已删除旧 LLM 桥、旧模型配置入口与开关。
- **陈旧文案在源码中可定位**：`AboutScreen.kt:34` 注释仍写 `识别主链已改为 DeepSeek Flash API`，`:105-119` 仍硬编码上述 DeepSeek Flash / DeepSeek-V4.1-Flash 文案与链接。完整对照见 [d103-about-claims-vs-current-runtime.txt](artifacts/d103-about-claims-vs-current-runtime.txt)。
- **影响与边界**：关于页把已退出的云端识谱模型当成当前默认识别模型，并宣称仍可配置其他兼容模型，会误导用户对识别调用方式、隐私与第三方许可的认知。设置/主题/帮助本身仍可用，版本号也可读，故未把该路径写成全通过；**登记 D-103（中，未修）**，只证明说明文字与当前主链矛盾，**未点击外部模型卡/许可链接，不判断链接可达性，也未查根因或改文案、链接、源码**。
- **既有缺陷**：D-096 在 B 的开谱画面再现，未修；D-097–D-102 本段未重测，均保持未修。

## 3. 计数与测试脚本说明

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `testAP19a_ThemeGuideAboutPersist` | 通过 | 56.079 | 7 | 主题跟随系统→深色→杀进程重开仍深色→改回；操作说明往返；关于版本可读并返回设置（该页内容问题另登记 D-103） |
| `testAP19b_RemainingSettingsApplyPersistRestore` | 通过 | 165.288 | 18 | 六项设置的选项/说明/摘要、杀进程重开保留、新开第 5/11 页工具与显示选项反映、逐项恢复并重开默认 |
| `testAP19c_TabRhythmVisualAndRestore` | 通过 | 100.020 | 5 | 同页仅切换六线谱节奏，实算 18,176 px（0.3200%）变化；关回并重开与起点同哈希 |
| `testAP19d_OptionCancelLibraryBackAndReaderHelpReturn` | 通过 | 49.776 | 4 | 速度选项取消不改值（与起点同哈希）、设置外层返回曲库、看谱工具操作说明返回原第 5/11 页与工具控件 |

- **合计：371.163 秒、0 失败、34 张测试截图（23 个不同 SHA-256），全部 2064×2752。** 同哈希组：`01=07=10=26=27=30=rhythm-04`（设置起点/恢复）；`03=04`（深色/重开）；`20=21=22`（六项改完/重开）；`rhythm-01=rhythm-05=33`（节奏关的读谱/恢复/帮助返回）。
- 原始日志：[A](logs/ap19-A.log)、[B](logs/ap19-B.log)、[C](logs/ap19-C.log)、[D](logs/ap19-D.log)；逐例与哈希见 [summary.json](summary.json)；散列见 [SHA256SUMS](SHA256SUMS)。
- **测试脚本透明说明**：仅把搜索框聚焦改为当前辅助功能树可用的 `textViews` 方式（见 §1、[adaptation-diff.txt](test/adaptation-diff.txt)）；四个测试没有失败或重跑，没有改产品、断言、阈值或期望。本轮未做 JVM 定向测试（设置、帮助、关于为纯 UI 路径，无算法/音频改动）。

## 4. 边界

- 只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器上审；未在真机验证触控、性能或系统外观跟随。
- 本段不验证识别准确率/耗时，不宣称两大硬指标达成。
- D-103 只基于同一包上的可见关于页和当前源码/运行时身份对照；没有点击外部链接、没有探测其网络可达性，也没有扩大为第三方许可审计。
- 沿用历史 A-P19 范围：六项设置各选一档验证读写、应用、恢复；语言翻译只观测已显示的 `曲名与作曲家已翻译`，不验证翻译质量/网络请求。没有新增计划外输入。

## 5. 最终基线恢复

- 每次用例前 `reset_seed.sh` 均成功回到 364 文档 / 偏好 `31aca3f7…`；A/B/C/D 后宿主核对 `Documents` 与基线 `diff -qr` 均 0 行，偏好打印与基线相同（[host-after-A](logs/host-after-A.log)、[host-after-B](logs/host-after-B.log)、[host-after-C](logs/host-after-C.log)、[host-after-D](logs/host-after-D.log)）。
- 最终再次硬恢复后：`Documents` **364 文件 / 51 原谱 / 51 整本 / 219 页稿 / 219 条链接 / 309 Library**，对基线 `diff -qr` **0 行**，偏好 SHA-256 回 `31aca3f70e26d94308304e2d0b5ff4d425da91e7e82eae7d2e15f73d8c7e1e49`，`Documents` 权限 755，App 可执行文件与安装包均仍 `789b37bb…40668f`（[final-verification.log](logs/final-verification.log)、[reset-final.log](logs/reset-final.log)）。产品源码/模型/阈值 0 改动。

## 6. 复现

- 测试工程与只读文件：`/private/tmp/ipad-uitest-ap19`（`Tests/R234AP19AuditTests.swift`、`Host/HostApp.swift`、`project.yml`、`reset_seed.sh` 与 [test/](test/) 一致）。设备记录 `/private/tmp/ap19-udid`、数据容器 `/private/tmp/ap19-container.txt`、基线 `/private/tmp/r202-start`。
- 每例前 `/private/tmp/ipad-uitest-ap19/reset_seed.sh`。先 `xcodegen generate`；`xcodebuild build-for-testing -project IPadUITestAP19.xcodeproj -scheme AP19UITests -destination "id=86C3F8C8-7059-492B-83A3-72A3CB95830A" -derivedDataPath /private/tmp/gs-first-audit-ap19-derived CODE_SIGNING_ALLOWED=NO`；再对 A/B/C/D 分别 `xcodebuild test-without-building … -resultBundlePath results-<X>.xcresult -only-testing:AP19UITests/R234AP19AuditTests/<测试名>`；截图用 `xcrun xcresulttool export attachments --path results-<X>.xcresult --output-path attachments-<X>` 导出。

## 7. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P19「设置、帮助、关于」**。
- **完成项**：M5 同一最终包、全新 AP19 专用模拟器、51 本真实基线。4 个 XCUITest **371.163 秒、0 失败、34 张截图（23 个哈希）**。主题跨杀进程保持并恢复；操作说明往返；六项设置默认值、选项/说明、修改后跨杀进程保留、新开读谱与显示选项反映、逐项恢复并重开默认；六线谱节奏同页实际变化 18,176 px（0.3200%），关回并重开 0 px；选项取消不改值、设置外层返回曲库、看谱工具帮助返回原第 5/11 页会话均通过。测后基线完全恢复、产品源码 0 改动。
- **新登记的问题**：**D-103（中，未修）**：关于与许可仍写 DeepSeek Flash 已退出的云端识谱模型、在线 API 与模型许可，并称可在设置接入其他模型，与同一最终包当前本地检测器主链矛盾；只登记未修。既有 D-096 读谱页再现未修；D-097–D-102 未重测保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表进入 **A-P20「曲库管理、导出、备份恢复、删除」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
