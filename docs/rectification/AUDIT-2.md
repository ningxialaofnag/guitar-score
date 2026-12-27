# 审计第 2 轮（整改新增功能全量）：AUDIT-2（2026-12-16）

> **复核补记（2026-12-16 晚，主代理）**：报告所列 P0-1、P1-1..6、P2-1..8、P2-10、P2-11、P2-13 已修复并在 `0b09528`（19 文件/845 行）+ `cf93cf4`（3 文件/120 行）+ `af1c706`（测试 1 文件/103 行）+ `8456251`（3 文件/128 行）+ `7861dc6`（1 文件/17 行）+ `9e6df6a`（1 文件/4 行）落地；P2-9/P2-12 与 R-1/R-2/R-5 残留为已知限制。验证见 [rectification-audit2.md](../handoff/rectification-audit2.md)。本报告下文保留审计时的状态，作为发现记录。

> **复核补记二（2026-12-17）**：P2-9、P2-12、R-1、R-2、R-5 均已落地（代码 `cc69b12`、`f3829ce`、`b5f8b6b`，均过 G0 A4）；多页 SourceLink、翻译取消/超时与旧 score_id 迁移的说明见 [rectification-b12c.md](../handoff/rectification-b12c.md) 与 [rectification-audit2.md](../handoff/rectification-audit2.md) 后续补记。iPad 真机仍锁屏未验。

> 范围：整改批次 A、B、C、D-1、E、F-1、F-2、G-1、G-2、G-3 的新增功能与平台缝。
> 审计对象：HEAD `d254489`（仅文档提交）+ 工作区未提交修复（11 个文件，+353/−59）；
> 本轮发现基于修复前基线 `b830717`。方式是独立只读静态审计（read/grep/git diff），**审计员未改源码**。
> **未运行构建/测试**：审计时本机 `./gradlew :ios:app:jvmTest` 无法启动
> （`/usr/bin/java` 只有系统占位 shim，无 Java Runtime）；iPad 不可用，UI 验收改走
> **Mac + Xcode 27.2 的 iOS 模拟器**（Android 专属项需 Android 模拟器）。本报告中的
> “已修”均指代码已落工作区并逐行复核，不等于已运行/已上设备验证。

## 结论

- 修复前（`b830717`）第二轮静态发现：**P0 1 项、P1 6 项、P2 12 项**。
- 工作区未提交修复覆盖：**P0-1；P1-1、P1-2、P1-3、P1-5（主问题）、P1-6；P2-4（附带修复）、P2-5**。
- 仍未修复：**P1-4；P2-1、P2-2、P2-3、P2-6、P2-7、P2-8、P2-9、P2-10、P2-11、P2-12**。
- 本轮复查新增：**P2-13（`.gsbk` 的 LINK 未校验/转义）**；以及修复项残留（见“修复残留与新增观察”）。
- 已有单测：队列 attempt +2 例、翻译 +1 例、score_id +1 例；**未新增**
  `QueuedProofreading`/重开解码、保存竞态、试听取消、`lastOmrFile`、删除清理、备份 LINK 的用例。

### 总表

| 编号 | 级别 | 问题 | 当前状态 | 位置 |
|---|---|---|---|---|
| P0-1 | P0 | 队列为每个已完成页保留整页解码图（多页 PDF 必 OOM） | **已修，待验** | `omr/OmrProofreading.kt:106-139`；`App.kt:779-816, 1057-1102` |
| P1-1 | P1 | 保存进行中仍可编辑，未写盘修改被标为已保存 | **已修，待验，缺单测** | `App.kt:1175-1224`；`omr/ProofreadingScreen.kt:218-225`；`omr/OmrProofreading.kt:212-254` |
| P1-2 | P1 | 试听合成不可取消，停止/改谱/离开后仍起播 | **已修，待验** | `omr/ProofreadingDirectScreen.kt:988-989, 1093-1182` |
| P1-3 | P1 | 队列旧尝试收尾覆盖“已重试”的新任务 | **已修，待验，有单测** | `RecognitionQueue.kt:28, 94-188`；`App.kt:787, 812-833`；`RecognitionQueueTest.kt:119-168` |
| P1-4 | P1 | 从看谱页打开“原乐谱/识别队列”再返回，阅读状态重置并重新求解 | **未修** | `App.kt:1055, 1603, 1829, 3369, 3457` |
| P1-5 | P1 | 翻译批次取消不生效；纯中文条目使缺失数永不归零 | **已修（部分），待验，有单测** | `App.kt:974-996`；`MetadataTranslation.kt:210-281`；`MetadataTranslationTest.kt:144-167` |
| P1-6 | P1 | MusicXML `score_id` 未净化 → 路径穿越覆盖库文件（既有） | **已修，待验，有单测** | `UserLibrary.kt:68-73, 121-127`；`UserLibraryTest.kt:76-91` |
| P2-1 | P2 | 显示选项“单页/双页”两个 chip 都调 toggle，点已选项反向切换 | **未修** | `ReaderDisplayOptions.kt:102-103`；`App.kt:4001, 4283` |
| P2-2 | P2 | Android 返回键不关闭看谱显示选项/校对弹层 | **未修** | `App.kt:649-678`（另一处 `2081`） |
| P2-3 | P2 | 删除指法谱不删批注、不清 SourceLink（文案却称已删批注） | **未修** | `App.kt:1724-1731, 2426-2427`；`OriginalLibrary.kt:98-108` |
| P2-4 | P2 | 后台队列完成覆盖共享 `lastOmrFile`，失败页重试认错文件 | **已随 P0-1 修复，待验** | 队列完成不再写：`App.kt:812-814`；剩余写入均为用户主动操作（`App.kt:762, 935, 1061, 1645, 1811`） |
| P2-5 | P2 | 翻译“缺失数”包含无需翻译条目，通知数字不准且空批次重跑 | **已修，待验，有单测** | `App.kt:974, 993`；`MetadataTranslation.kt:206-218, 278` |
| P2-6 | P2 | 原乐谱文件名按字符截断（96）不按字节，中文名超 255 字节 | **未修** | `OriginalLibrary.kt:35-50` |
| P2-7 | P2 | iOS 文档选择器回调在主线程同步读整文件/写临时文件 | **未修** | `UserLibrary.ios.kt:126-138`；`omr/PageRecognition.ios.kt:101-113`；`ScoreExport.ios.kt:60-90` |
| P2-8 | P2 | 选择器/导出可重入，全局 delegate / pending 回调被覆盖 | **未修** | `UserLibrary.ios.kt:120, 168, 189`；`ScoreExport.ios.kt:19-20, 92-100`；`AndroidHost.kt:48-54` |
| P2-9 | P2 | 多页 PDF 只有第一页建 SourceLink，手工保存每页又互相覆盖 | **未修** | `App.kt:800-801, 884, 1191` |
| P2-10 | P2 | 原乐谱查看器一次性为所有页生成页码 chip | **未修** | `OriginalViewerScreen.kt:146-163` |
| P2-11 | P2 | 原乐谱写入先删旧文件、Android `.tmp` 会被 `list()` 当正式条目 | **未修** | `OriginalLibrary.android.kt:11, 22-29`；`OriginalLibrary.ios.kt:73-78` |
| P2-12 | P2 | `OriginalLibrary.entries()` 每次读取并解析所有原谱页数 | **未修** | `OriginalLibrary.kt:65-75`；调用点 `App.kt:805, 873, 923, 1195, 1735` 等 |
| P2-13 | P2 | `.gsbk` 的 LINK 字段未校验/转义，可破坏或伪造 `.links.tsv` | **新增，未修** | `LibraryBackup.kt:104, 192-197`；`OriginalLibrary.kt:98-108`；`OriginalLibrary.ios.kt:101-110`；`OriginalLibrary.android.kt:49-55` |

> 说明：位置中的 `omr/…` 指 `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/`，
> `*.ios.kt` / `*.android.kt` / `AndroidHost.kt` 指对应平台源集，其余为
> `ios/app/src/commonMain/kotlin/com/guitarscore/app/`。

## 一、未提交修复：覆盖点与还需验什么

### P0-1 队列整页解码图 —— 已覆盖

- 覆盖：队列类型改为 `RecognitionQueue<QueuedProofreading>`；`complete` 只存
  `model.withoutDecoded()`（`App.kt:812-814`，`QueuedProofreading` 定义见
  `omr/OmrProofreading.kt:106-139`）。`onOpenJob` 改为 `Running("正在载入校对页…")` 后在
  `Dispatchers.Default` 重新解码当页，且仅当状态仍是同一 file/page 才落成 `Ready`；
  解码失败为 `Failed("载入校对页失败…")`（`App.kt:1057-1102`）。
- 边界/残留：队列任务仍持有 `PickedRecognitionFile.bytes`（同一 PDF 的 84 个任务共享一处引用，
  不是 84 份）；`proof`/`issues` 仍常驻（量小）。重开校对页的耗时等于一次 2400px 解码。
- 需验（iOS 模拟器 / Android 模拟器 + Instruments / Xcode Debug navigator）：
  1. 选 84 页 PDF「全部页」入队，跑 10+ 页后内存不随页数线性增长；
  2. 队列页逐页“打开校对”，页号/乐谱/批注状态/`savedScoreId` 与识别结果一致；
  3. 打开校对后在“正在载入校对页…”期间返回/取消，解码结果不得迟到覆盖其它页面；
  4. 模拟解码失败（可用损坏页/页码越界）确认落到 `Failed`，点“重试”仍用对文件；
  5. 单页与多页、自动入库成功（`savedScoreId` 非空）的队列项分别打开后手动保存一次。
- 未覆盖测试：`withoutDecoded`/`withDecoded` 往返、`onOpenJob` 解码失败/取消无单测。
  建议补纯函数往返用例；`onOpenJob` 的 Compose 状态竞争需 UI 测试。
- 新引入的文案小问题：`RunningPanel` 标题固定“正在识别…”（`omr/ProofreadingScreen.kt:456-478`），
  队列重开解码时也显示该文案；建议给 `Running` 增加标题字段或细分状态（低优先级）。

### P1-1 保存竞态 —— 已覆盖

- 覆盖：`Ready.saving`；`onSave` 先置 `saving=true` 并拒绝重入，写盘用点击时捕获的
  `savedModel`；完成后仅当 `model` 引用未变才 `savedScoreId=…`，否则保持未保存并提示
  “保存期间乐谱已修改…”；按钮显示“保存中…”并禁用（`App.kt:1175-1224`、
  `omr/ProofreadingScreen.kt:218-225`、`omr/OmrProofreading.kt:245-254`）。
- 核对：所有编辑路径（`withEditedScore`、`toggleAutoRepair`、撤销/重做）都经 `withScore`
  生成新的 `ProofreadingModel`，引用比较成立。
- 需验：保存中点“保存到乐谱”不重复写；保存中删除/前插音、切自动修复或撤销后完成保存，
  必须出现“保存期间乐谱已修改…”，`savedScoreId` 仍为空，再点一次可保存；保存失败后
  `saving` 复位；保存期间改页/返回不把新页面标为已保存。
- 缺口：**无单测**。建议给 `Ready.finishSave` 加“同引用/改过”两例。
- 残留（低）：保存中切页再返回同 file/page 被重新识别时，旧保存完成可能在新页面上
  显示“保存期间已修改”的误导提示（状态只比 file/page，未比识别批次）。建议给
  `Ready` 加识别/打开代次。

### P1-2 试听取消 —— 已覆盖

- 覆盖：新增 `playbackStartJob` + `playbackGeneration`；`stopPreviewPlayback` 递增代次、
  取消准备协程与播放协程并释放 player；合成期间被取消/代次变化时先 `release()` 再返回，
  不再 `start()`（`omr/ProofreadingDirectScreen.kt:988-989, 1093-1182`）。
  `LaunchedEffect(score)` 与 `DisposableEffect(model.decoded)` 仍会触发停止（1186-1188）。
- 需验（模拟器，可听声/看 `AudioTrack` 生命周期）：合成中点“停止试听”永不起播；
  合成中改谱/切页/返回永不起播；连续快速开始两次只保留最后一次；失败提示只属于当前代次；
  离开页面后无残留音频（Instruments/Logcat 查 player 释放）。
- 缺口：无单测；`ProofreadingPlaybackTest` 只测纯 plan。
- 残留（低，既有错误路径）：`createPlaybackAudio()` 成功后若 `PlaybackPlayer(plan, audio)`
  构造或 `loadWav` 抛异常，`created` 尚未赋值，catch 释放不到该 audio/player。可加
  `try/finally` 式构造保护。

### P1-3 队列 attempt 失效 —— 已覆盖

- 覆盖：`RecognitionJob.attempt`；`startNext` 与 `retry` 递增；`progress/complete/fail/cancel`
  只对 RUNNING（cancel 含 QUEUED）且 attempt 匹配时生效；App 所有队列回调都传 `job.attempt`
  （`RecognitionQueue.kt:28, 94-188`、`App.kt:787, 812-833`）。新增 2 例状态机单测。
- 需验：`RecognitionQueueTest`（本机需装 JDK 才能跑）；模拟器手工：长任务“取消”→ 卡片立刻
  “重试”→ 旧识别退出前点重试，最终必须进入 RUNNING→DONE，旧进度/失败不得再改状态；
  连续取消/重试两次同样成立。
- 核对结论：worker 在旧 `child.join()` 后循环取下一个 QUEUED；`onRetry` 的 `ensureQueueWorker`
  在 worker 尚在等旧任务时直接返回，旧任务结束后由同一 worker 继续；主线程串行，未发现
  新的“无人消费 QUEUED”窗口。`onCancel` 不传 attempt 仍安全（只允许 QUEUED/RUNNING）。

### P1-5 翻译取消 / 纯中文计数 —— 主问题已覆盖

- 覆盖：`translateMissingMetadata` 新增 `isActive` 回调，进入每首及每字段前检查；
  App 传当前协程 `Job.isActive`；待翻译数改用 `entriesNeedingMetadataTranslation`（纯中文不算）；
  `translatedEntries` 用于完成文案（`App.kt:974-996`、`MetadataTranslation.kt:210-281`）。
  新增单测覆盖“取消后不再发下一字段/下一首”和“纯中文不计入缺失数”。
- 需验：模拟器打真实网络（看是否有拦截/代理）：切回“原文”后抓包，确认不再新增请求；
  纯中文曲库不出现翻译忙碌；13 首/19 项的计数与提示数字一致；缓存含旧条目时行为正常；
  切换模式后 `translationBusy` 不残留。
- 残留（见 R-1）：取消只在请求间生效——**在途请求仍会跑完**（Android 最多约 20s；
  iOS `NSData.dataWithContentsOfURL` 无超时），且**本批已成功条目随协程取消一起丢弃、不落缓存**，
  再次切入会重复请求。单测明确断言“半首结果不写缓存”，符合当前实现但浪费配额。
  建议：取消时保留已完成字段（或在 `NonCancellable` 里回写已成功条目），并为 iOS 换
  `NSURLSession`（可取消、带超时）。

### P1-6 score_id 路径白名单 —— 已覆盖

- 覆盖：`UserLibrary.importScore` 写盘前 `require(isSafeScoreId(id))`；白名单只允许
  `[A-Za-z0-9._-]`、1–80 字符、禁止首尾点与 `.`/`..`（`UserLibrary.kt:68-73, 121-127`）。
  新增 1 例穿越用例，断言未写任何文件。
- 需验：跑单测；模拟器导入 `score_id=../Library/evil` 的 MusicXML 与 `.gsbk`：导入失败提示、
  `Library/` 无新文件、曲库无变化；正常 OMR 自动入库（`mx-…`）与内置曲（`demo-notes`）仍可导入；
  备份恢复中坏项计数并继续其它项（`LibraryBackup.kt:174-180` 已逐项 `runCatching`）。
- 残留/兼容性（需产品决策）：
  1. **已有曲库不受影响（只读仍可列）**，但包含非白名单 `score_id` 的旧备份恢复会逐项失败；
     若历史上存在中文/空格 id 的用户文件，需要迁移策略或更宽的兼容白名单（同时仍禁路径分隔符）；
  2. 大小写不敏感文件系统（APFS 默认）下 `A` 与 `a` 是两个合法 id 却映射同一文件，
     可互相覆盖；建议统一小写或按内容哈希重写文件名；
  3. 白名单只加在 `importScore`，平台 `UserScoreStore` 仍无路径包含性校验（纵深防御建议补）；
  4. 删除/恢复已有指向不存在谱的链接仍是 P2-3 / P2-13 范畴。

### P2-4 `lastOmrFile` —— 已随 P0-1 覆盖

- 覆盖：队列完成不再写 `lastOmrFile`（`App.kt:812-814`）；审计确认当前剩余写入点只有
  用户主动挑文件/打开原谱/打开队列项/查看器“识别此页”（`App.kt:762, 935, 1061, 1645, 1811`），
  不存在后台任务改写。`App.kt:1157/1165` 是读取点（失败重试/换页兜底），`443` 是状态声明。
- 需验：模拟器让一个页在 `Failed` 时后台队列完成（若入口可达），点“重试”仍识别失败页自己的文件；
  打开队列项后解码失败进入 `Failed`，重试仍用该项文件。
- 建议顺手把 `OmrUiState.Failed` 自带 file，减少对全局变量的依赖。

### P2-5 翻译缺失数 —— 已覆盖

- 与 P1-5 同一处修复；`translatedEntries` 只统计本批真正写入缓存的首数，完成文案
  “已补齐 N 首（M 项）”与请求数语义分开。
- 需验：与 P1-5 相同；重点看“纯中文 + 英文混合库”“缓存已有部分”的提示数字；无单测以外的 UI 断言。

## 二、尚未修复

### P1-4 打开原乐谱/队列后返回，看谱状态全部重置

- 位置：`App.kt:1055`（`showQueue` 分支提前 `return`）、`App.kt:1603`（`selectedOriginal` 分支
  提前 `return`）、`App.kt:1829`（`ReaderScreen`）、`App.kt:3369`（`pageIndex` 是 `remember`，
  其它 `readerZoomMode/spreadOverride/performanceMode/editMode/practiceMode` 均为
  `remember(entry.id)`，`App.kt:3381-3422`）、`App.kt:3457`（`LaunchedEffect(entry.id)` 会重求解）。
- 复现：打开一首曲 → 翻到第 N 页/调缩放/进演奏或练习模式 → 顶栏“原乐谱”（或队列细条）→ 返回。
  回到第 1 页（或启动参数 `initialPage`），缩放、播放、批注/编辑/练习模式与滚动位置丢失；
  文档重新求解/排版（低配或高负载下可能再遇到 B3b 记录的 400ms 求解预算失败）。
- 证据：上述两个分支先于 `ReaderScreen` 返回，ReaderScreen 被移出组合，其 `remember` 全部销毁；
  状态未提升到 `GuitarScoreApp`。
- 建议：把阅读态提升到曲目级 holder（按 entry.id 保存 page/zoom/spread/mode/滚动），或让
  原谱查看器/队列以覆盖层形式显示而不卸载 ReaderScreen，或引入返回栈；返回时恢复页码/缩放。
- 测试：模拟器手工流程；可把“进入/退出子视图时状态保存”抽成纯状态类单测。

### P2-1 “单页/双页”两个 chip 都执行 toggle

- 位置：`ReaderDisplayOptions.kt:102-103` 两个 `ReaderOptionChip` 都调用 `onToggleSpread()`；
  调用点 `App.kt:4001`、`4283` 都是 `spreadOverride = !spreadWanted`。
- 复现：当前单页时点“单页”会切到双页（如果横屏且页数允许）；当前双页时点“双页”会切回单页。
- 建议：`onSelectSpread(Boolean)`，单页传 `false`、双页传 `true`；保留 `spreadEnabled` 判定；
  补 `ReaderSpreadTest` 的“点已选项不变”例。

### P2-2 Android 返回键不关闭应用内浮层

- 位置：全应用只有 `App.kt:649-678`（根）与 `2081`（库页菜单）两处 `PlatformBackHandler`；
  看谱“显示选项”状态 `displayOptionsVisible` 在 `ReaderScreen` 内，校对页
  `durationPopupFor/fingerPopupFor/chordPopupFor/signaturePopup/actionNoteId` 等也都在
  `DirectProofreadingPanel` 内。返回键的根处理只按页面级状态回退：
  看谱→退出到曲库，校对→退出（有未保存会弹离开确认）。
- 复现（Android）：看谱打开显示选项按系统返回，直接退出看谱；校对页打开音长/指法/调号弹层
  按返回，退出校对或弹“未保存”离开确认，而不是关弹层；若之前有打开菜单会一并丢失。
- 建议：浮层打开时在其所在 Composable 内注册更高优先级的返回消费（`PlatformBackHandler(enabled = 浮层可见)`），
  实现“返回键先关浮层”；或把浮层状态提升到 App 的返回层级中。
- 测试：Android 模拟器（iOS 无系统返回键，不适用）；无自动化用例。

### P2-3 删除指法谱不清理批注与 SourceLink

- 位置：`App.kt:1724-1731` 只调用 `library.delete(entry.id)`；删除确认文案
  （`App.kt:2426-2427`）却写“将删除…及其批注”。`AnnotationStore.clear` 存在于
  `annotation/AnnotationStore.kt:27` 但未调用；`OriginalLibrary` 没有按 scoreId
  删除/清链接的方法（只有 `link`/`delete`，`OriginalLibrary.kt:98-108`）。
- 复现：识别一首并保存 → 给看谱页加批注 → 回曲库删除该指法谱 → 重新导入/生成同
  `score_id` 的谱（或恢复含该批注的备份）：旧批注复活；原乐谱行仍显示“已识别 → 指法谱”
  （`App.kt:2339`、`2536` 只看 `linkedScoreId`），但查看器不显示“打开指法谱”按钮
  （需 `linkedScoreTitle != null`，`OriginalViewerScreen.kt:123-124`）。备份还会继续携带
  这些“孤儿批注”（`LibraryBackup.collect` 列出全部 `annotationStore.listIds()`，`LibraryBackup.kt:143-148`）。
- 建议：删除时同事务清理 `annotationStore.clear(entry.id)` 与“所有 `linkedScoreId == entry.id` 的
  原谱链接”（或至少清链接并刷新 `originalEntries`）；把该清理做成 `OriginalLibrary` 的显式 API，
  并纳入单测；确认文案与实际行为一致。
- 测试：`OriginalLibraryTest`/`AnnotationTest` 可补纯逻辑用例，删除流程需模拟器或测试存储。

### P2-6 原乐谱文件名按字符截断不按字节

- 位置：`OriginalLibrary.kt:35-50`：`originalStorageFileName` 清洗后 `.trim().take(96)`。
- 复现/证据：96 个中文字符 UTF-8 约 288 字节，加上 `<id>__` 超过常见文件系统 255 字节
  文件名上限；iOS `writeToFile` / Android `File.writeBytes` 会失败 → 导入原乐谱报“写入失败”；
  `take(96)` 还可能在代理对中间截断，产生非法 UTF-16 字符串。
- 建议：按 UTF-8 字节预算截断（保留 `id` 前缀并预留 `__` 与扩展名/占位），不劈开
  Unicode 码点；`OriginalLibraryTest.kt:52-53` 仅测 ASCII，建议加中文/emoji/长名用例。

### P2-7 iOS 文档选择器回调在主线程同步读/写大文件

- 位置：`UserLibrary.ios.kt:126-138` 在 `documentPicker` 回调里直接
  `NSData.dataWithContentsOfFile(path)` 后 `onResult(bytes)`（备份/曲谱）；
  `omr/PageRecognition.ios.kt:101-113` 对图片/PDF 同样在主线程读全文件；
  `ScoreExport.ios.kt:60-90` 在调用线程（界面线程）写临时文件后再弹导出选择器。
  Android 的对应路径已放后台 `thread`（`AndroidHost.kt:252, 274`）。
- 复现/证据：从“文件”选 20–80MB 的 PDF/`.gsbk`，界面卡顿；大 PDF 在回调内整段读入内存。
  与 Android 路径不一致。
- 建议：回调只保存 URL/路径并立即回主线程更新状态，文件读取、拷贝、写临时文件放
  `Dispatchers.Default`/后台队列；字节传递后再回主线程完成回调。
- 测试：iOS 模拟器选大文件测卡顿/内存；无自动化。

### P2-8 选择器、导出可重入，全局回调被覆盖

- 位置：iOS `UserLibrary.ios.kt:120`（`activePickerDelegate` 单槽；曲谱/备份共用）、
  `ScoreExport.ios.kt:19-20`（`activeExportDelegate`/`activeExportTempPath` 单槽）、
  `omr/PageRecognition.ios.kt:82`（识别选择器单槽）；Android `AndroidHost.kt:48-54`
  `pendingDocuments/pendingWrites` 以 `requestCode` 为 key，多个入口复用固定 requestCode
  （`AndroidHost.kt:89-136, 150-168`）。
- 复现：连续快速点两次“导入备份”“导出原谱”或“选择文件”；第二次调用覆盖第一次的
  delegate/pending 项。第一个系统面板的 `onResult` 丢失，相应 `backupBusy`/`exporting`
  等 UI 状态不回落；Android 同 requestCode 的两次回调只留最后一个。
- 建议：入口层加 in-flight 标志（备份已有 busy 的部分路径），重复点击直接忽略；
  Android 每次请求分配递增 requestCode（或队列化），iOS 拒绝在已有 presenter 时再弹。
- 测试：iOS/Android 模拟器双击；无自动化。

### P2-9 多页 PDF 的 SourceLink 语义

- 位置：队列只有第一页 `linkOriginal=true`（`App.kt:884`），入库后 `link(originalId, imported.id)`
  只在 `job.linkOriginal` 时执行（`App.kt:800-801`）；但校对页手动保存每一页都会
  `originalLibrary.link(original.id, imported.id)`（`App.kt:1191`），后保存的页覆盖前页。
- 复现：多页 PDF 全部入队 → 第一页失败/取消/移除、其余成功 → 原乐谱没有任何链接；
  或第 1 页、第 2 页都手动保存 → 原乐谱链接只指向第 2 页；从原谱“打开指法谱”打开的
  不是用户预期的页。链接表是 `originalId → 单个 scoreId`（`OriginalLibrary.kt`）。
- 建议：链接表扩展为一原谱对多指法谱（或按页记录）；至少在 `linkOriginal` 首页失败时
  让最早成功的页补链，并在 UI 标明链接的是哪一页；同步更新备份格式与恢复。
- 测试：`OriginalLibraryTest` 可加多链接模型；UI 链路需模拟器。

### P2-10 原乐谱查看器全量生成页码 chip

- 位置：`OriginalViewerScreen.kt:146-163`：`Row(horizontalScroll)` 内
  `for (p in 0 until entry.pageCount)` 组合所有页码。
- 复现：打开 300+ 页 PDF，首次组合/滚动产生大量 Chip；已有横向滚动，功能可用但首帧卡顿。
  84 页仓库样本影响较小。
- 建议：改 `LazyRow`/按页窗口化，只保留当前页邻近的 chip；或改为“当前页/总页数 + 跳页”。
- 测试：模拟器大 PDF；低优先级。

### P2-11 原乐谱写入非原子：先删后写；Android `.tmp` 会被当正式条目

- 位置：
  - Android `OriginalLibrary.android.kt:11`：`root.listFiles { f -> f.isFile && f.name.contains("__") }`
    会把 `<id>__<name>.tmp` 计入；`write`（`:22-29`）先 `files().forEach { it.delete() }`，
    再写 `.tmp`、`target.exists() → delete`、`renameTo`（返回值未检查）。
  - iOS `OriginalLibrary.ios.kt:73-78`：同样先删除同 id 旧文件，再 `writeToFile(atomically=true)`。
- 复现：Android 写原谱时磁盘满/进程被杀：旧原谱已删、`.tmp` 半截；重启后 `list()` 出现
  `name.tmp` 条目并被读取；或旧文件已删、新文件未写入而永久丢失（内容 id 相同，重新导入
  同一文件可恢复，但应用不会自动恢复）。`renameTo` 失败也直接返回 false，旧文件已丢。
- 建议：临时文件命名不含 `__`（或用 `.part` 后缀并在 `list()` 过滤）；先写临时文件并校验大小，
  成功后原子替换目标，尽量不预先删除唯一旧副本；检查 rename 返回值；iOS 同样避免先删。
  `OriginalLibraryTest` 可对 `originalStorageFileName` 的 `.tmp` 过滤/命名做纯逻辑断言。

### P2-12 `entries()` 全量读取/解析原谱

- 位置：`OriginalLibrary.kt:65-75`：`entries()` 对 `store.list()` 每项 `store.read(id)` 整文件
  再 `recognitionPageCount`；`entry()` 也如此（`entry(id)` 用于导入后返回）。
  调用点：启动 `App.kt:923`、每次原谱导入/删除、每次队列完成 `App.kt:805`、每次校对保存
  `App.kt:1195`、`onOpenJob` 等。PDF 的 `recognitionPageCount` 每次还会重新打开/读取页信息。
- 复现：原谱数量多或单个 PDF 大时，导入一首/保存一次/队列每完成一页都触发全量读盘；
  与 P2-11 一起可能造成卡顿/内存峰值。
- 建议：在导入时缓存 `name/kind/pageCount` 的索引（或边车文件），`entries()` 只读索引；
  索引损坏时再回退读正文。属于优化，可在验收后安排。

### P2-13（新增）`.gsbk` 的 LINK 字段未校验/转义

- 位置：`LibraryBackup.kt:104` 在 decode 时把 `LINK` 的 Base64 文本原样放入
  `Map<originalId, scoreId>`，`LibraryBackup.kt:192-197` restore 时直接
  `originalLibrary.link(originalId, scoreId)`；`OriginalLibrary.kt:98-108` 无任何校验；
  平台 `writeLinks` 原样拼 `key\tvalue\n`（`OriginalLibrary.ios.kt:101-110`、
  `OriginalLibrary.android.kt:49-55`），`readLinks` 按行 `split('\t')`。
- 复现：构造 `.gsbk`：`LINK <base64(某原谱id)> <base64("a\n<另一id>\tb")>` → 恢复后在
  `.links.tsv` 写入换行/制表符，读回会多出伪造行、截断/覆盖其它链接（界面显示错误的
  “已识别 → 指法谱”或链接消失）。同样可将任意字符串作为 `scoreId` 写入链接（含空格/中文），
  指向不存在或非白名单谱；restore 不做“目标存在/白名单”检查。不会越出 `Originals` 目录，
  影响是链接表数据完整性与错误状态。
- 建议：在 `decode`/`restore` 对 `originalId` 与 `scoreId` 校验（scoreId 用
  `isSafeScoreId` 或仅允许引用本备份/当前曲库中的谱）；写入 TSV 前拒绝/转义
  `\t`、`\n`、`\r`；`link()` 统一做校验；补“恶意 LINK”备份恢复用例。
- 测试：`LibraryBackupTest` 可加入构造 LINK 含换行的用例，断言被拒绝且其它记录正常恢复。

## 三、修复残留与新增观察（低优先级）

| 编号 | 级别 | 观察 | 位置 | 建议 |
|---|---|---|---|---|
| R-1 | P2（残留） | 翻译取消只在请求间生效；在途请求仍完成；已成功条目随批次取消丢弃、不缓存（下次重复） | `MetadataTranslation.kt:241-281`；`MetadataTranslation.ios.kt:11-22` | 取消时保留已成功条目；iOS 用可取消、带超时的 `NSURLSession` |
| R-2 | P2（残留） | `score_id` 白名单允许大小写冲突 ID；旧备份中非白名单 id 恢复会失败（兼容性待决策） | `UserLibrary.kt:121-127`；`LibraryBackup.kt:174-180` | 规范化大小写；为历史库提供迁移/提示 |
| R-3 | 低 | 队列重开解码时 `RunningPanel` 标题仍是“正在识别…” | `omr/ProofreadingScreen.kt:456-478` | `Running` 增加标题/原因字段 |
| R-4 | 低 | 试听准备的错误路径：`createPlaybackAudio()` 成功而 `PlaybackPlayer` 构造/`loadWav` 抛异常时不会释放音频/player | `omr/ProofreadingDirectScreen.kt:1122-1137` | 构造过程 `try/finally` 保护 |
| R-5 | 低 | 保存中改谱后又撤销回原内容，`finishSave` 仍按引用判定为“已修改”并提示 | `omr/OmrProofreading.kt:245-254` | 可接受；或用内容 equals 比较 |

## 四、已检查、未发现新问题的覆盖面

- G-1 备份：`encode/decode` 往返（坏 magic/字段/Base64/未知记录拒绝、CRLF、旧 3 字段
  `SETTINGS`、第 4 字段常亮）；`collect` 跳过不可读；`restore` 单项失败继续、不删现有、
  原谱 id 重映射、批注按文档 scoreId（`safeAnnotationId` 转义）保存、设置只在存在时覆盖；
  `safeAnnotationId` 已测试且不能穿越。**唯一新发现是 P2-13**。
- E 原乐谱库：内容哈希 id、同名重复导入幂等、链接读写、删除清链接、缺失读取、空文件拒绝；
  查看器页码 clamp/缩放范围/解码错误/导出取消与失败区分/识别当前页传参（除 P1-4/P2-10/P2-11/P2-12）。
- G-3 翻译：请求 URL 与百分号编码、JSON 反转义与 `\u`、状态码/错误串判定、生卒年括号拆分、
  `needsMetadataTranslation` 规则、`MTR2` 缓存编解码、三模式显示回退、内置五首人工译文覆盖、
  模式/缓存持久化。除 P1-5/R-1 未发现新问题。
- G-2 队列：状态机主路径、进度正则与百分比 clamp、headline、序列化展示；除 P1-3（已修）
  与 P1-4 未发现新状态机缺陷。
- F-1/F-2：`readerTapZone`/`readerSwipeZone`、`ReaderSpread`、`ReaderZoomMode`、隐藏控制手势
  互斥、双指 `pinchReady`、屏幕常亮持久化；搜索归一化/排序/筛选/网格 key 重建。未在
  本轮重做 A/B 几何与视觉复核（按 AUDIT-1 结论）。
- C/D-1：校对操作菜单接线与禁用/阻断原因、撤销/重做、保存、自动修复版本切换（有历史时拒绝）。
  未发现本轮新增问题。
- 平台缝：Android SAF 选择/保存/权限路由、iOS 选择器取消映射、原子写与偏好键值读写。
  除 P2-7/P2-8/P2-11 外未发现新问题。
- 限制：`core/omr` 识别数学、三连音规则、`contracts/` 与 D-2/D-3/D-4 不在本轮范围；
  未上真机/未运行任何测试；iOS 模拟器可近似 iPad 布局但不代表真机性能。

## 五、验收安排（iPad 不可用期间，Mac + 模拟器）

### 可以立即做的

1. **补 JDK 后跑单测**：审计时本机没有 Java Runtime（`./gradlew :ios:app:jvmTest` 直接失败：
   “Unable to locate a Java Runtime”）。在 Mac 上安装 JDK 并设置 `JAVA_HOME` 后：

   ```bash
   ./gradlew :ios:app:jvmTest \
     --tests "com.guitarscore.app.RecognitionQueueTest" \
     --tests "com.guitarscore.app.MetadataTranslationTest" \
     --tests "com.guitarscore.app.UserLibraryTest"
   ./gradlew :ios:app:jvmTest        # 预期在上一版 332 例基础上 +4 例（待确认）
   ```

   再跑一次全仓 `./gradlew jvmTest` 和视觉回归（与 AUDIT-1 相同口径）。本轮新增的 4 例
   涉及 attempt 失效、终态保护、翻译取消/纯中文计数、score_id 穿越；**若未通过，优先修这 4 例**
   （尤其 `RecognitionQueueTest` 新断言、`MetadataTranslationTest` 新用例）。
2. **iOS 模拟器（Xcode 27.2）构建与验收**：用 `ios/build_app.sh` 产出模拟器包
   （`bash ios/build_app.sh`，或 `MODE=release` 后 `xcrun simctl install booted …`、
   `xcrun simctl launch booted com.guitarscore.app`），按下面清单跑 UI；
   如要验 Mac 桌面（Designed for iPad），可用 `ios/run_on_mac.sh`（需签名身份）。
   Android 专属项（P2-2 返回键）在 Android 模拟器验。
3. **模拟器手工清单（覆盖本轮修复）**：
   - P0-1 / P2-4：84 页 PDF 全入队，内存曲线；逐页打开校对；加载中返回/取消；解码失败重试；
   - P1-1：保存中编辑/切换自动修复→“保存期间…”提示，再保存；保存中离开；
   - P1-2：试听合成中停止/改谱/离开，确认无自动起播；
   - P1-3：取消后立刻重试（用长识别制造窗口）；
   - P1-5/P2-5：翻译中切回原文、纯中文计数与完成文案；
   - P1-6：导入 `../` score_id 的 MusicXML 与 `.gsbk`。
4. **未修项回归**：
   - P1-4：看谱翻页/缩放/模式 → 原乐谱/队列 → 返回，记录丢失项；
   - P2-1：显示选项单/双页点击；
   - P2-3：删除带批注的谱后查 `.msa`/原谱链接；
   - P2-6：导入 100+ 字中文名的原乐谱；
   - P2-7/P2-8：iOS 选大文件与双击导出/导入；
   - P2-9：多页 PDF 第一页失败或逐页保存后的链接；
   - P2-13：构造 LINK 含换行的 `.gsbk` 恢复，检查 `.links.tsv`。

### 本报告未验证、不要当作已知结论的

- 所有“已修”项尚未编译/运行；本机无 JDK，`gradlew` 未执行；Xcode 工程是否可直接构建
  本轮未跑。
- 模拟器上的 iPad 近似布局、识别模型性能、400ms 求解预算、iOS 文档选择器的真实行为
  均需实际操作确认。
- 第三轮/最终修复后，建议把本表逐项改为“验证命令/结果/日期”，并更新 `STATUS.md`。
