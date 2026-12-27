# 整改 B12c：AUDIT-2 残留 P2-9 / R-1 / R-2（2026-12-17）

> 范围：AUDIT-2 中仍未修的 P2-9（多页 PDF SourceLink）、R-1（翻译取消/超时）、
> R-2（score_id 大小写与旧备份迁移）。不改契约、不改视觉规则、不改 Android 工程与
> 鸿蒙外壳。代码提交 `b5f8b6b`（A4，15 文件 / 537 行，G0 通过）。

## 一、P2-9 多页 PDF 的 SourceLink

此前链接表只有 `原谱id → 单个 score_id`，多页 PDF 的第一页成功后其余页不再写链接，
手工保存每一页又会互相覆盖。本次把链接表扩展成「按页记录」，同时保持旧数据可读。

- `OriginalEntry.pageLinks: Map<Int, String>`：
  - 页 0 继续使用旧键 `原谱id`（兼容已有 `.links.tsv` 与旧 `.gsbk`）；
  - 第 n 页（n ≥ 1）使用复合键 `原谱id#n`；原谱 id 与 score_id 的白名单都不含 `#`，
    不会与真实 id 混淆。
  - `linkedScoreId` 保留为兼容字段，指向最早一页的链接；新增 `linkedScoreForPage`、
    `linkedScoreIds`、`linkedScorePage`、`pageOfScore`。
- `OriginalLibrary.link(originalId, scoreId, pageIndex = 0)` 写入对应页键；
  `entries()` / `entry()` / `delete()` / `unlinkScore()` 都按页解析或清理；`allLinks()`
  输出整表供备份使用。
- 队列：`runQueueJob` 对每个成功页按 `job.pageIndex` 写链接，不再只允许第一页；
  `RecognitionJob.linkOriginal` 已移除（不再需要「第一页抢链接」的规避）。
- 手工保存：校对页保存时按 `savedModel.pageIndex` 写链接，后保存页不覆盖前页。
- 查看器：当前页有链接时优先打开当前页的指法谱；当前页没有时回退到首个链接，并在
  按钮上写明「第 N 页」，不再让用户误以为打开的是当前页。
- 反向跳转：从指法谱回原谱时，按 `pageOfScore` 跳到该指法谱对应的原谱页。
- 备份：`LINK` 记录仍用同一行格式，键可以是复合键；`collect` 按现有原谱逐页展开，
  `restore` 解析复合键并按页写回。旧备份单链接按第 0 页恢复。

Tests：`OriginalLibraryTest` +2（按页写入/不覆盖、删除原谱清全部页链接）；备份往返
加入 `orig 1#2`，恢复断言第 2 页链接；`RecognitionQueueTest` 改断言页序列。

限制：旧版单链接一律视为第 1 页；查看器在当前页无链接但其它页有链接时只回退到最早
一页并标明页码，不做跨页选择器；未在 Android/iPad 上真实点击多页 PDF 的逐页保存流程。

## 二、R-1 翻译取消与超时

- 新增 `CancellableMetadataTranslator.translate(text, isActive)`；平台翻译请求
  `fetchMetadataTranslationJson(text, isActive)` 会在在途取消时中断：
  - Android/JVM：请求期间由看门线程每 50ms 检查 `isActive`，取消时
    `HttpURLConnection.disconnect()` 唤醒阻塞读；原有 8s 连接 / 12s 读取超时保留。
  - iOS：从无超时的 `NSData.dataWithContentsOfURL` 改为 `NSURLSession` 请求
    （`timeoutIntervalForRequest/Resource = 15s`），按 50ms 轮询取消并 `task.cancel()`，
    17 秒硬上限兜底。
- `translateMissingMetadata(..., onBatch = ...)` 每完成一首就回传缓存快照；
  App 回调立即把快照写入偏好存储。`LaunchedEffect` 的 `finally` 再从存储重新载入
  已完成译文，所以取消、切回原文或切模式不会丢掉之前已经翻好的曲目。
- 取消中尚未完成的那一首不写缓存，下次进入非原文模式会重新请求；纯中文与已缓存
  条目仍跳过。

Tests：`MetadataTranslationTest` +1（第一首完成后模拟取消，快照已包含完整第一首、
第二首不再请求）。

限制：取消/超时逻辑在 Android/iOS 平台实现中，当前只有编译与代码审查，没有在真实
网络上做「取消时连接立即断开」的自动化/真机验证；iOS 超时依赖系统 NSURLSession；
每次 Android 请求多一个 50ms 轮询线程；快速来回切换翻译模式时，旧任务收尾前的新
任务可能对同一首重复发一次请求（结果按 id 覆盖，不会写坏缓存）。

## 三、R-2 score_id 大小写与旧备份迁移

- 新导入：`UserLibrary.importScore` 在写入前检查已有 id 是否存在「仅大小写不同」的
  曲目；存在则抛 `IllegalArgumentException`（提示冲突的两个 id），不覆盖任何文件。
  这守住 iOS/macOS/Android 默认大小写不敏感文件系统上的静默覆盖风险。
- 旧备份恢复：`LibraryBackup.restore` 先按正常路径导入；失败时只对能成功解析的旧谱
  做迁移：
  - 用备份中原始字节的 SHA-256 前 24 位生成安全 id `legacy-<hex>`；
  - 解析旧谱、把 `guitarscore.score_id` 改写为新 id 后正常入库；
  - 建立 `备份里的旧 score_id → 新 score_id` 映射，SourceLink 与批注的 scoreId
    随之重指向。
  - `BackupRestoreReport.migratedScores` 记录迁移数量，设置页恢复提示显示
    「N 首旧曲目的 ID 已迁移为安全 ID」。
- 无法解析的坏谱仍然报原错误，不会被当成迁移成功；写入失败也保留错误。

Tests：`UserLibraryTest` +1（大小写冲突拒绝且不覆盖）；`LibraryBackupTest` +2
（旧非法 id 迁移并重映射链接/批注、大小写冲突的两个旧 id 都保留且只迁移一个）。

限制：只迁移「恢复旧备份」遇到的情况；设备上已经存在的非白名单 id 文件不会在启动时
主动改名（本轮未做整库迁移）。迁移会经 `MusicXmlScoreParser` → `MusicXmlWriter`
写回，依赖本仓已建模/已保留的节点，不保证对未知扩展节点逐字节保真。

## 四、验证

日期：2026-12-17。

- `:ios:app:jvmTest`：**349 项 0 失败**（上一版 343；本批 +6）。
- 全仓 `jvmTest`：**1697 项 0 失败**。
- 工具模块：`score-lint` 13、`omr-onnx` 3、`omr-corpus` 19，合计 **35 项 0 失败**。
- `bash _ci/visual-check.sh`：**33/33，0 px**；本批未改渲染，未重出基线。
- `:ios:app:compileKotlinIosArm64`、`:ios:app:compileKotlinIosSimulatorArm64`、
  `:android:androidApp:assembleDebug`：均通过（Android 需 `ANDROID_HOME`）。
- `ROLE=A4 bash _ci/g0.sh`：**G0 通过**（15 文件 / 635 行含测试，视觉 33/33）。
- 未验证：iPad 真机仍锁屏，没有做多页 PDF 逐页保存/方向锁/翻译取消的真机点击；
  Android 模拟器未重装本批包，未做真实联网取消。

### 模拟器真实 UI 自动点验（2026-12-17）

在 iPad Pro 13" 模拟器（2064×2752，release 包，`com.guitarscore.app`）用 XCUITest
做了两组真实点击：

- 方向锁：曲库里把设备旋到横屏，断言窗口变横；回竖屏打开第一首内置曲（看谱页），
  再把设备旋到横屏，断言窗口仍是竖屏（`XCUIDevice.shared.orientation` +
  `app.windows.firstMatch.frame` 断言，测试通过）。截图：
  [看谱竖屏](assets/ios-orientation-reader-portrait-2026-12-17.png)、
  [设备横屏后看谱仍竖屏](assets/ios-orientation-reader-device-landscape-2026-12-17.png)。
- P2-9：模拟器容器中预置一份 50 页 `manual.pdf`（内容哈希 id 前 16 位）和
  `.links.tsv`：页 0 → `…（8×练习曲）`、页 1（第 2 页）→ `…（4×练习曲）`。
  XCUITest 点「原乐谱」筛选、打开 `manual.pdf`、点页码 2，页面按钮变成
  「打开指法谱 · 第 2 页 · 多页测试曲（4×练习曲）」；再点该按钮，打开的确实是
  `4×练习曲`。截图：
  [第 2 页链接](assets/ios-source-link-page2-2026-12-17.png)、
  [打开第 2 页对应的指法谱](assets/ios-source-link-page2-opened-2026-12-17.png)。

这两组不是真机结论：XCUITest 仍跑在模拟器；真机锁屏状态与触感/方向锁真机效果继续
等设备解锁。R-1 的取消/超时仍无 UI 自动化验证。

## 五、后续

AUDIT-2 的 P2-9、P2-12、R-1、R-2、R-5 至此均已落地；P2-12 仍是会话内缓存，跨进程
首次扫描仍逐份解析，未写持久化页数索引。iPad 真机验收、方向锁与触感验证仍待设备解锁。
