# 整改 B14：原乐谱查看器按显示宽度重栅格 + 跨重启记页（2026-12-17）

> 范围：整改手册 §五原乐谱库的浏览不变量「PDF 走矢量渲染、图片走原像素；
> 不把识别用的 2400 宽栅格当浏览图」与 P0「记忆页号」。不改契约、渲染层、
> 识别/校对、导出、`UserLibrary`、原乐谱文件字节；Android/鸿蒙外壳未改。
> 代码提交 `7983c99`（A4，14 文件 / 522 行含测试，G0 通过）。
> 任务卡：T-0301。真机补验记录见 §四。

## 一、浏览渲染与识别解码分开

- 新增平台缝 `renderOriginalPageForDisplay(bytes, name, pageIndex, targetWidthPx)`：
  只返回显示位图与宽高（`DisplayPageImage`），不带识别链需要的 RGB 像素副本，
  不参与识别、不改原文件。
- **PDF**：按目标宽从 PDF 页面重画。
  - iOS：`PDFDocument` → `PDFPage.thumbnailOfSize`（PDFKit 从矢量内容渲染）→ 位图。
  - Android：`PdfRenderer` 按目标缩放矩阵从矢量页 `render` 到 ARGB 位图。
  - 不再使用 `decodeRecognitionPage` 的 2400 px 固定栅格。
- **图片**：按原像素解码，不再经过识别口径的 2400 宽栅格。
  - iOS：Skia `Image.makeFromEncoded`（与识别一致，Skia 已按 EXIF 转正）。
  - Android：`BitmapFactory` 先读尺寸，只在原图明显大于目标宽时取整数倍
    `inSampleSize`（放大后会按更高目标重取），并按 EXIF 方向旋转/翻转位图；
    方向矩阵与 `applyExifOrientation` 的八种映射一致。

### 目标宽度分档（纯函数，commonMain）

`originalPageRenderWidth(viewportWidthPx, zoom)`：`视口宽 × 缩放 × 1.25` 后向上取
`768 / 1024 / 1536 / 2048 / 2560 / 3072` 档；非有限/非正输入退回 1，缩放夹在 0.5–4。
`originalPageNeedsRerender(renderedWidth, targetWidth)`：只有「还没渲染」或「已有位图
比目标窄」才重画。因此缩小不重画、同档不重画，放大到更清晰档才重画（防连续点按抖动，
查看器里还加了 120 ms 去抖）。显示尺寸仍按「适配比例 × 缩放」计算，目标宽只影响精度。

### 查看器

`OriginalViewerScreen` 改为在 `BoxWithConstraints` 内按当前视口与缩放算目标档，异步渲染；
换页/换谱重建渲染状态，旧页不会短暂出现在新页上。底部说明改为
「PDF 按显示宽度从矢量重栅格（最高 3072 px 宽）；图片按原像素显示」。

## 二、跨重启记页

- 按原谱 id（内容 SHA-256 前 16 位，同一内容页数不变）在偏好里记页：
  - iOS：`NSUserDefaults` 键 `com.guitarscore.original.page.<id>`（字符串存页号）；
  - Android：SharedPreferences `display` 文件键 `original_page_<id>`；
  - JVM：进程内 map（仅单测）；
  - `InMemoryScoreAnnotationSettings` 同步实现（测试用）。
- 新增 `originalInitialViewerPage(会话内存, 偏好, id, 页数)`：会话内存优先，冷启动取
  偏好，再按 *当前* 页数夹紧（坏偏好/旧数据不会越界）；`rememberOriginalViewerPage`
  同时写内存与偏好，越界页夹紧后再写。
- 删除原乐谱时把偏好页号写回 0，同一内容重新导入从第 1 页开始。
  偏好不写入 `.gsbk` 整库备份（仍是只读归档 + 链接 + 批注的备份口径）。

## 三、调试启动参数

`--original-demo <原谱文件名>`（仅 iOS，与 `--scan-demo`/`--omr-demo` 同类）：
原乐谱列表读完后按文件名直接打开查看器，供无头验收查页/重栅格。没有用户入口。

## 四、验证（2026-12-17）

- `:ios:app:jvmTest`：**365 项 0 失败**（本批 +5：`OriginalViewerTest` 4 例 +
  `AppShellTest` 1 例）；全仓 `jvmTest` **1713 项 0 失败**（core+ui 1348、app 365）；
  工具模块 35 项 0 失败。
- `bash _ci/visual-check.sh`：**33/33，0 px**（本批未改渲染层）。
- `:ios:app:compileKotlinIosArm64`、`MODE=release bash ios/build_app.sh`、
  `:android:androidApp:assembleDebug` 均通过（Android 需 `ANDROID_HOME`）。
- `ROLE=A4 bash _ci/g0.sh`：**G0 通过**（`7983c99`，14 文件 / 522 行，视觉 33/33）。

### iPad Pro 13" 模拟器（release 包，真 UI 点验）

用 XCUITest（`--original-demo manual.pdf`，50 页）实点：
1. 点页码「5」→ 显示「第 5 / 50 页」，第 5 页无专属链接时按钮回退为
   「打开指法谱 · 第 1 页 · 多页测试曲（8× 练习曲）」；
2. 连点 3 次「＋」→ 195%，页面仍为第 5 页；放大后文字/表格清晰（从矢量重栅格）；
3. `app.terminate()` 后重新启动同一参数 → 直接停在第 5 / 50 页；重启前后截图逐字节相同。
4. 另预置 3000 px 宽 `image-test.jpg`（hash id `b05f519cf53ca54d`）→ 查看器正常打开图片。

证据：[重启后第 5 页](assets/ios-original-page-memory-2026-12-17.png)、
[第 5 页 195%](assets/ios-original-vector-zoom195-2026-12-17.png)、
[图片原谱](assets/ios-original-image-2026-12-17.png)。
模拟器容器偏好里读到 `com.guitarscore.original.page.404c7013c18945c7 = "4"`（0 起第 5 页）。

### Android 模拟器（Pixel Tablet API 36，2560×1600）

debug 包安装，预置同一份 50 页 `manual.pdf` 与 3000 px `image-test.jpg`：
- 乐谱页筛选「原乐谱」→ 点 `manual.pdf` → 第 1 / 50 页；
- 点页码「2」→ 第 2 / 50 页；连点「＋」3 次 → 195%，文字清晰、无崩溃；
- `am force-stop` 后重新启动 → 乐谱页筛选原乐谱 → 打开 `manual.pdf` → 仍是第 2 / 50 页；
  再 `adb install -r` 覆盖安装后重复，仍是第 2 页；`shared_prefs/display.xml` 中
  `original_page_404c7013c18945c7 = 1`（0 起第 2 页）；
- 打开 `image-test.jpg` 正常显示图片原谱。

证据：[重启后第 2 页](assets/android-original-page-memory-2026-12-17.png)、
[第 2 页 195%](assets/android-original-vector-zoom195-2026-12-17.png)。

### iPad 真机

2026-12-17 02:36–02:40，用户解锁「看谱PAD」后补验（同一安装包，未重新构建）：

- `xcrun devicectl device info lockState` 显示 `passcodeRequired: false`、
  `unlockedSinceBoot: true`；`device process launch com.guitarscore.app` 成功（进程 1952），
  `device capture screenshot` 显示曲库页，此前 `Locked` 限制解除。
- 用 `device copy to` 把同一份 50 页 `manual.pdf`（id `404c7013c18945c7`）与 3000 px
  `image-test.jpg`（id `b05f519cf53ca54d`）放进真机 `Documents/Originals/`。
  `--original-demo manual.pdf` 启动：显示「第 1 / 50 页」，页面文字/表格清晰；
  `--original-demo image-test.jpg` 正常显示图片原谱。
- 冷启动读偏好：终止 App 后在 `Library/Preferences/com.guitarscore.app.plist` 写入
  `com.guitarscore.original.page.404c7013c18945c7 = "4"`，重新以
  `--original-demo manual.pdf` 启动 → 查看器直接停在第 5 / 50 页、第 5 页内容正确。
  **真机只验证了偏好读取/夹紧；`点页码 → onPageChange → 写偏好` 的写入路径仍只由
   iPad 模拟器 XCUITest 与 Android 模拟器实点覆盖**。
- 真机上的点按（页码、缩放按钮、195%）未验：本机 Xcode 当前没有已登录账号
  （`xcodebuild test` 报 `No Accounts`），无法为 UI 测试 runner 生成新的描述文件，
  因而没有触摸注入手段；真机只安装了 App 的既有描述文件。

证据：[第 1 / 50 页](assets/device-ipad-original-page1-2026-12-17.png)、
[冷启动恢复第 5 / 50 页](assets/device-ipad-original-page5-restored-2026-12-17.png)、
[图片原谱](assets/device-ipad-original-image-2026-12-17.png)。

## 五、限制

- PDF 重栅格有上限：目标宽最高 **3072 px**，再放大是位图插值（不是无限清晰）；
  每档渲染要重新画一页并占一张位图（A4 约 3072×4345×4 ≈ 53 MB），低内存设备需实测；
  去抖 120 ms；缩放只有按钮档位，查看器仍无双指手势。
- 图片未做瓦片/分块按需解码：iOS 一次解码整张原图；Android 按目标宽整数倍降采样；
  超大图仍可能吃内存。iOS 用 Skia 解码（EXIF 转正由 Skia 处理，本批未重新用
  非 NORMAL 方向的照片逐张核对）；Android 的 EXIF 方向矩阵只由代码审查与编译保证，
  未加单测/图片点验。
- 笔记页偏好只在本机：不进 `.gsbk`、不做 iCloud 同步、不做多设备同步；
  删除时清零，跨页数夹紧；`.gsbk` 恢复原谱后页号按偏好保留（若备份前看过）。
- 原乐谱查看器没有单指翻页手势（仍用按钮/页码条）；`原乐谱→识别→指法谱` 的
  识别链、SourceLink 回退规则沿用 B12c，不变。
- 模拟器验证不是真机结论。真机已验证：启动、`--original-demo` 打开 PDF/图片、
  冷启动按偏好恢复页号；真机上的触摸（页码/缩放/195%）和页偏好写入路径未验证。
  `--original-demo` 只在 iOS 生效。
