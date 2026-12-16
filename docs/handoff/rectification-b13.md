# 整改 B13：扫描原乐谱入口（相机拍照 → 自动裁边 → 单页 PDF，2026-12-17）

> 范围：整改手册 §四「导入 / 扫描」的 **Scan 入口**（「Scan 相机拍、自动裁边转 PDF」）
> 与 §九总验收「原乐谱可导入/扫描、能浏览、能与指法谱互跳」；补齐 B5/PLAN 里
> 仍列在「未做」的相机扫描入口。不改契约、渲染、识别/校对、Android 工程外壳与鸿蒙。
> 代码提交 `43c1689`（A4，9 文件 / 661 行含测试，G0 通过）+ `cab15d8`
> （A4，2 文件 / 22 行，裁边内收 2 像素与文案，G0 通过）。

## 一、入口与流程

- 乐谱页顶部「…」→「更多」菜单在「导入原乐谱」下方新增 **「扫描原乐谱」**；
  菜单副标题改为「导入 MusicXML、导入/扫描原乐谱、听音自检与设置」；空库提示同步
  说明可导入或扫描。
- 点击后复用 T-0507 已有的相机权限/选择器 `pickRecognitionSource(RecognitionSource.CAMERA)`：
  iOS 为已授权的 `UIImagePickerController`（相机），Android 为
  `AndroidHost.captureImage`（`ACTION_IMAGE_CAPTURE` + MediaStore 占位）。
  取消不改界面；不可用/失败（权限拒绝、模拟器无相机、无相机应用）把原因写进乐谱页
  提示，并让用户改用「导入原乐谱」或识别导入里的相册/文件。
- 照片经 `scannedOriginalFromPhoto`：
  1. `scanPhotoToPdf` 在后台（`Dispatchers.Default`）解码、裁剪并生成单页 A4 PDF；
  2. 文件名 `扫描-<PDF 字节 SHA-256 前 8 位>.pdf`（内容绑定，同一张裁好的照片重复
     扫描得到同一份，不产生多份）；
  3. `originalLibrary.import(name, bytes)` 归档为原乐谱（原文件字节入库后不再改），
     刷新原乐谱列表并直接打开查看器，页面标题显示扫描文件名、类型 PDF、1 页、只读。
- 处理中在乐谱页提示「正在裁剪照片并生成 PDF…」。文件导入「导入原乐谱」与
  「识别导入」（文件/相册/相机）保持原样，未改它们的语义。

## 二、自动裁边（启发式，纯几何部分在 commonMain）

`scanPaperCropBounds(width, height, luminance)`：

1. 照片先缩到长边 ≤1024 的亮度图（平台解码），避免对 1200 万像素逐点计算；
2. 对亮度做 Otsu 阈值，亮像素阈值再抬高 8，减少纸面阴影/压缩噪声被当成纸；
3. 一列里亮像素 ≥ 高度 20% 记作「纸列」，一行里亮像素 ≥ 宽度 20% 记作「纸行」；
4. 行列纸带的交叉矩形就是纸张候选；
5. 以下情况返回 `null` **不裁**：没有纸带、候选宽或高小于全图的 30%（更像反光/小物件）、
   候选铺满全幅（宽 ≥98% 且高 ≥98%）。不裁也会照常转成 PDF 归档，不把「没裁」当失败；
6. 候选框**不向外扩边距**（纸外通常就是深色桌面，扩边距会把背景带进 PDF）；
7. `scaleScanCropBounds` 把分析图坐标换算到原图，四边再各收 2 像素，去掉 JPEG 与
   缩略图缩放让纸边像素混入的纸外背景（实测：不收时 PDF 页边缘有细黑线；收 2 px 后干净）。

验证过程：先按 2% 边距实现，模拟器 PDF 里出现一圈明显深色边（2% 桌面背景）→ 去掉边距
后仍有纸边细黑线（混色像素）→ 加 2 px 内收后干净。

限制：轴对齐外接矩形，不做透视/倾斜校正，也不做增强/二值化；纸面倾斜时四角可能保留
少量纸外背景；纸面很暗或背景很亮时可能不裁。

## 三、转 PDF

- A4 页面 595×842 pt；图像等比适配、居中，四周 24 pt 白边；单页。
- iOS：`UIGraphicsImageRenderer`（`scale=1`，应用 EXIF 方向）归一/裁剪，CoreGraphics
  位图上下文读亮度；`UIGraphicsPDFRenderer.PDFDataWithActions` + `beginPage()` 写 PDF，
  用 `drawInRect` 画入页面。
- Android：`BitmapFactory` 解码（按 EXIF 转正）、`Bitmap.createBitmap` 裁剪、
  重新编码 JPEG 质量 90，`android.graphics.pdf.PdfDocument` 写 A4 单页
  （`canvas.drawBitmap` 等比绘制），`writeTo` 得到字节。
- JVM：只用于单元测试/工具目标，`scanPhotoToPdf` 返回 null（不产出安装包）。

## 四、验证（2026-12-17）

- 全仓 `jvmTest`：**1708 项 0 失败**（`ios/app` 360；本批新增 `ScanOriginalTest` 10 例、
  `AppShellTest` +1 例解析 `--scan-demo`）。
- 工具模块：`score-lint` 13、`omr-onnx` 3、`omr-corpus` 19，合计 **35 项 0 失败**。
- `bash _ci/visual-check.sh`：**33/33，0 px**；本批未改渲染，未重出基线。
- `:ios:app:compileKotlinIosArm64`、模拟器 release 包（`MODE=release bash ios/build_app.sh`）、
  `:android:androidApp:assembleDebug`：均通过。
- `ROLE=A4 bash _ci/g0.sh`：**G0 通过**（`43c1689` 9 文件 / 661 行含测试、视觉 33/33；
  `cab15d8` 2 文件 / 22 行，均通过）。
- iPad Pro 13" (M5) 模拟器（iOS 26.5，2064×2752，release 包）：
  - XCUITest 实点「… → 更多」：菜单里出现「扫描原乐谱」；
    [菜单](assets/ios-scan-menu-2026-12-17.png)；
  - 再点「扫描原乐谱」：模拟器上相机不可用，页面顶部显示
    「扫描不可用：相机权限被拒绝：到「设置 → 隐私与安全性 → 相机」允许「吉他谱务」
    后再拍，或改用相册/文件导入」；[不可用提示](assets/ios-scan-unavailable-2026-12-17.png)；
  - 无头扫描（模拟器没有相机）：用 2064×2752 的合成照片（白底谱面 + 深色桌面纹 +
    1.6° 倾斜）经 `SCAN_TEST_PHOTO` 随包放到 `TestPages/scan-photo.jpg`，release 包加
    `--scan-demo` 启动，走完整「照片 → 自动裁边 → PDF → 原乐谱 → 查看器」：
    标题 `扫描-400d595f.pdf`、`PDF · 1 页 · 只读`，画面只剩纸面（桌面已裁掉、无黑边）；
    [扫描结果查看器](assets/ios-scan-demo-viewer-2026-12-17.png)。
- `--scan-demo` 是调试启动参数（与既有 `--omr-demo` 同类），不是用户功能入口；
  `ios/stage_resources.sh` 在未设置 `SCAN_TEST_PHOTO` 时删除该文件，常规包不会带测试照片。

## 五、已知限制

- 模拟器没有可真拍的相机：**没有真实纸张照片的拍照验证**；相机授权弹窗、拍照取消、
  重拍等系统流程未点验；iPad 真机仍锁屏，未实拍。
- 裁边是启发式：Otsu + 行/列亮带，无透视/倾斜校正、无去阴影/二值化；纸暗或背景亮时
  可能不裁，倾斜照片四角可能留少量背景。
- 一次拍一张、单页 PDF；多页连拍/续拍、手动调整裁切框、重拍/旋转未做。
- 扫描只归档原乐谱，不自动识别；用户可在查看器点「识别此页」。Android
  `AndroidHost.captureImage` 会先把原照片写入系统相册 `Pictures/GuitarScore`，扫描 PDF
  另存原乐谱库，原照片未删除。
- Android 相机路径只编译，未在 Android 设备/模拟器实际拍照验证；iOS 相机路径复用既有
  识别导入相机（该路径有此前真机使用记录，但本轮未重拍）。
- 扫描 PDF 是位图照片（自动裁边后的单页），不是矢量；图片未做 OCR/去噪/纠偏。
