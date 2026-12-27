# 识别导入：文件 / 相册 / 相机 + 识别前页面质量检查（T-0507/T-0303）

> 上一批（第 44 批）把页面质量评分放到解码之后、识别之前，但只在**校对页**显示；
> 本批把来源扩到相册与相机，并把质量提示真正前置到「跑模型之前」：
> 手动导入先停在**识别前检查**页，用户点「开始识别」才跑 6 个 homr 模型。

## 1. 来源选择

`ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/PageRecognition.kt`：

```kotlin
enum class RecognitionSource(val label: String, val hint: String) {
    FILE("文件", "从「文件」里选图片或 PDF（PDF 可翻页）"),
    PHOTO_LIBRARY("相册", "从相册选一张拍摄好的谱面照片"),
    CAMERA("相机", "当场拍一张谱面照片"),
}

sealed interface RecognitionPickResult {
    data class Picked(val file: PickedRecognitionFile) : RecognitionPickResult
    data object Cancelled : RecognitionPickResult
    data class Unavailable(val message: String) : RecognitionPickResult
    data class Failed(val message: String) : RecognitionPickResult
}

expect fun pickRecognitionSource(source: RecognitionSource, onResult: (RecognitionPickResult) -> Unit)
```

- 旧 `pickRecognitionFile` 删除，三个平台 actual 一起迁移；回调在主线程。
- `Cancelled` / `Unavailable` / `Failed` 分开：相机在模拟器或权限被拒时界面显示
  「相机不可用：…请改用相册或文件导入」，不静默无反应。
- 来源选择页 `RecognitionImportScreen`（曲库「识别导入」按钮进入）：三张卡片 + 错误条 +
  「返回曲库」；Android 返回键先关来源页（`PlatformBackHandler` 加入 `importChooser`）。

## 2. 平台实现

### iOS（`ios/app/src/iosMain/.../omr/PageRecognition.ios.kt`）

| 来源 | 系统选择器 | 权限/回退 |
|---|---|---|
| 文件 | `UIDocumentPickerViewController(UTTypeImage, UTTypePDF, asCopy=true)` | 无新增权限；PDF 仍可翻页 |
| 相册 | `PHPickerViewController`（`PHPickerFilter.imagesFilter`、`selectionLimit=1`） | PHPicker 不需要相册权限；`NSItemProvider` 先要 `public.jpeg`（HEIC 由系统转码），失败退回 `public.image` 原始字节；字节在后台队列读完后回主线程 |
| 相机 | `UIImagePickerController`（`sourceTypeCamera`，`allowsEditing=false`），拍完 `UIImageJPEGRepresentation(0.95)` | 先 `UIImagePickerController.isSourceTypeAvailable`（模拟器无相机 → Unavailable）；再 `AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)`：未决定 → `requestAccessForMediaType`（回调回主线程再 present）；拒绝/受限 → Unavailable 并指路「设置 → 隐私与安全性 → 相机」 |

- `ios/host/Info.plist` 新增 `NSCameraUsageDescription`：「用于拍摄谱面页并识别成乐谱。照片只在本机处理，不上传。」
- 相册/相机结果命名 `photo-<毫秒>.<jpg|png>`、`camera-<毫秒>.jpg`（扩展名按魔数判断，避免 JPEG 的 HEIC 原始数据被当作 `.jpg` 之外的格式）。
- 三个 delegate 都在 Kotlin 侧用文件级 `var activeXxxDelegate` 强引用（否则 present 之后会被回收）。

### Android（`AndroidHost.kt` + `PageRecognition.android.kt`）

| 来源 | 系统入口 | 说明 |
|---|---|---|
| 文件 | `ACTION_OPEN_DOCUMENT` image/* + application/pdf | 原逻辑，取消 → Cancelled |
| 相册 | API 33+ `MediaStore.ACTION_PICK_IMAGES`；旧系统 `ACTION_GET_CONTENT` image/* | 不需要存储权限；结果 URI 走既有 `pendingDocuments` 读字节 |
| 相机 | `MediaStore.ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT` 指向 MediaStore 插入的 `Pictures/GuitarScore/guitarscore-<ms>.jpg` | API 29+ 不需要存储权限；Android 9 及以下直接 Unavailable（避免争取 WRITE_EXTERNAL_STORAGE）；取消时删除刚插入的空占位；`onActivityResult` 里按 `REQUEST_RECOGNITION_CAMERA` 专用分支读回字节，失败也删占位 |

- 相机结果保留在系统相册（`Pictures/GuitarScore`），这是常见预期；取消不留下空文件。
- `MainActivity` 未改（`onActivityResult` 已转发到 `AndroidHost`）。

### JVM（测试目标）

`pickRecognitionSource` 一律返回 `Unavailable("桌面测试目标不提供…选择")`，不改变桌面测试行为。

## 3. 识别前检查（跑模型之前）

`OmrProofreading.kt` 拆出：

```kotlin
class PageInspection(file, pageIndex, pageCount, decoded: DecodedPageImage, quality: OmrPageQuality)

suspend fun inspectPickedPage(file, pageIndex): PageInspection   // 只解码 + 质量评分，不跑模型

sealed interface OmrUiState {
    data class QualityGate(fileName, pageIndex, pageCount, inspection: PageInspection) : OmrUiState
    ...
}

suspend fun recognizePickedFile(..., inspection: PageInspection? = null): ProofreadingModel
```

- **手动导入**（文件/相册/相机选中后）走 `startRecognition(file, 0, stopAtQualityGate = true)`：
  解码 → 质量评分 → 停在 `QualityGate`。`ProofreadingScreen` 的标题变为「识别前检查」，
  左边整页预览、右边质量指标/warnings，右上「返回曲库」+「开始识别」。
- 「开始识别」→ `startRecognition(..., precomputed = gate.inspection)`：不再重复解码，
  60 s 识别超时也从这里起算（解码与质量评分不再计入识别预算）。
- 原有的「重试 / `--omr-demo`」路径 `stopAtQualityGate=false`；识别前检查页的「上一页/下一页」
  也走 `onReprocessPage`，但传 `stopAtQualityGate=true`，换页只重新解码和质量评分、不立即识别；
  校对页翻页仍直接重新识别（未保存时先确认）。见 `omr-unsaved-guard.md`。
- 质量报告抽出 `QualitySummary(quality)`，识别前检查页与校对页共用，避免两处格式漂移。
- 校验阶段（warnings 为空）显示「页面质量没有警告，可以直接开始识别。」；有 warnings 时显示
  「有 N 条页面质量警告：识别仍可继续，但可能需要在识别后校对；建议返回后重拍或重选…」。

## 4. 调试参数与验收

新增（`LaunchArguments`，仅 iOS 启动参数与页面状态，Android 通过真实点击验证）：

| 参数 | 作用 |
|---|---|
| `--import-source` | 启动直接显示来源选择页 |
| `--import-file` / `--import-album` / `--import-camera` | 启动直接拉起对应选择器；同时给多个时优先级 文件 > 相册 > 相机 |
| `--omr-preview` | 配合 `--omr-demo`：只解码+评分，停在识别前检查（不跑模型） |
| `--omr-preview-auto` | 配合 `--omr-preview`：检查页停 1.5 s 后自动继续识别（无头验收检查页→校对页的自动路径） |

`--omr-demo` 语义保持：直接识别并进入校对页（回归验证）。

### 已实测（2026-12-15，release 构建）

**iOS iPad Pro 13" (M5) 模拟器（iPadOS 26.5）**

- `--import-source`：来源选择页正常（截图 `docs/handoff/assets/ios-import-source-2026-12-15.png`）。
- `--import-file`：系统文档选择器正常弹出（`ios-import-file-picker-2026-12-15.png`）。
- `--import-album`：`PHPickerViewController` 正常弹出；先用 `simctl addmedia` 加入测试谱页（`ios-import-album-picker-2026-12-15.png`）。
- `--import-camera`：弹出系统相机权限框，文案为新增的 `NSCameraUsageDescription`（`ios-import-camera-unavailable-2026-12-15.png`）；模拟器上授权后的相机界面与真机拍照未测。
- `--omr-demo --omr-preview`：识别前检查页显示「页面质量：线距 16.0 px · 倾斜 0.0° · 锐度 1470 · 双峰缺失 1% · 谱线断裂 1% · 五线谱 2 组」+「页面质量没有警告，可以直接开始识别。」（`ios-omr-precheck-2026-12-15.png`）。
- `--omr-demo --omr-preview --omr-preview-auto`：自动继续 → 校对页 64 音 / 0 错 / 0 警 / 5404 ms，质量行保留（`ios-omr-precheck-auto-proofreading-2026-12-15.png`）。
- `--omr-demo` 回归：校对页 64 音 / 0 错 / 5135 ms（`/tmp/omr-demo-regression.png`，与上批 5198 ms 同量级）。

**Android Pixel Tablet 模拟器（Android 16 / API 36，2560×1600）**

真实点击走完整链路（adb `input tap`）：

- 曲库「识别导入」→ 来源页（`docs/handoff/assets/android-import-source-2026-12-15.png`）
- 相册 → 系统照片选择器（`android-album-picker-2026-12-15.png`）→ 选入测试谱页 → 识别前检查
  （「26.png · 单页」，质量无警告；`android-omr-precheck-2026-12-15.png`）
- 「开始识别」→ 校对页 64 音 / 0 错 / 0 警 / 16359 ms（`android-omr-proofreading-from-gate-2026-12-15.png`）
- 相机 → 系统相机（模拟器虚拟场景）→ 拍照确认 → 识别前检查读出
  `guitarscore-1797341137415.jpg`，并显示 3 条警告：锐度 39、谱线断裂 26%、未检测到五线谱
  （`android-camera-precheck-warnings-2026-12-15.png`）——即质量提示在跑模型前已经给出。

## 5. 验证与测试

- `:ios:app:jvmTest` 143→144（`LaunchArgumentsTest` +3：import 来源参数、`--omr-preview`、`--omr-preview-auto`）。
- `:ios:app:compileKotlinIosArm64`、`:ios:app:compileKotlinIosSimulatorArm64`（build_app.sh 隐式）、`:android:androidApp:assembleDebug` 通过。
- release 模拟器启动验证见上；Android 通过 adb 点击验证。
- 未改 `core/omr`、`core/audio` 代码，前两批单测数字（`core:omr:jvmTest` 258、`core:audio:jvmTest` 110）不变。

## 6. 限制与未验

- iOS 模拟器无法注入点击：从 `PHPickerViewController` / 相机**点选具体照片**后的闭环只通过
  `--omr-preview-auto`（同一条 `startRecognition` 路径）与 Android 真机路径验证；iOS 上
  「在相册选中某张图 → 解码 → 检查页」这一点击动作未实机执行。
- iOS 相机在模拟器只验证到权限弹窗；真实拍照（含真机首次授权、HEIC 转换）未测。
- Android 相册在 API 33+ 走的 `ACTION_PICK_IMAGES` 与照片选择器的显示名（返回 `26.png` 而非
  原文件名）已实测；API 26–28 的 `ACTION_GET_CONTENT` 回退未单独跑。
- 相机/相册来源的 EXIF 方向：Android 已在第 45 批转正（见 §8），iOS 的 Skia 解码器本来就
  按 EXIF 转正（实测确认）；PNG 的 eXIf 块与 TIFF 字节序以外的元数据未处理。
- Android 相机在 API 29 以下直接提示不支持；未做旧系统存储权限路径。
- 页面质量阈值仍是方案原值、只在合成/清晰页与模拟器相机场景上验证；本次相机照片
  （无谱表）给出 3 条警告证明提示链路，但不是「拍糊的真实谱页」的阈值标定。

## 7. 复现

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :ios:app:jvmTest
MODE=release OMR_TEST_PAGE=<测试页.png> bash ios/build_app.sh
xcrun simctl install booted ios/build/GuitarScore-release.app
xcrun simctl launch booted com.guitarscore.app --omr-demo --omr-preview
xcrun simctl launch booted com.guitarscore.app --omr-demo --omr-preview --omr-preview-auto
xcrun simctl launch booted com.guitarscore.app --import-source
# Android
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :android:androidApp:assembleDebug
adb install -r android/app/build/outputs/apk/debug/androidApp-debug.apk
adb shell am start -n com.guitarscore.app/com.guitarscore.app.android.MainActivity
```

## 8. 第 45 批：EXIF 方向转正（2026-12-15）

### 8.1 问题

手机竖拍照片通常把像素按横躺存进 JPEG，再用 EXIF Orientation=6 告诉查看器「顺时针转 90°」。
平台解码器的行为不一样：

- **Android** `BitmapFactory.decodeByteArray` 不应用 EXIF（返回未旋转像素）——竖拍谱页会横躺
  进质量评分与版面切分，容易误报「未检测到五线谱」；
- **iOS** Skia `Image.makeFromEncoded` 已经按 EXIF 转正——**不能**再手工转一次。

### 8.2 改动

- 新增 `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ExifOrientation.kt`：
  `JpegExifOrientationReader.read(bytes)` 只读 JPEG 的 APP1 `Exif\0\0` TIFF（II/MM 两种字节序）
  里 IFD0 的 `0x0112` 标签（1..8，损坏/缺失/越界都按正常处理）；`applyExifOrientation(rgb,
  width, height, orientation)` 在交错 RGB 上实现 EXIF 1..8 全部 8 种变换（含转置/镜像，
  5–8 交换宽高），正常方向零拷贝返回原数组。
- Android `pageRecognition.android.kt`：图片解码后按 `JpegExifOrientationReader.read(bytes)`
  转正，再用转正后的 RGB 建 `ImageBitmap`（RGB 与校对页的 bbox 叠加同向）；PDF 不受影响。
- iOS 解码器**不改**（代码曾加过同样的转正，实测被转两次后整页横躺、识别报「未检测到五线谱」，
  已回退）。原因写在 `ExifOrientation.kt` 注释里，避免以后「两头都补」。

### 8.3 实测（2026-12-15）

测试图：把 `docs/handoff/assets/render-page-1.png`（2064×2752 正页）的**原始像素**逆时针转
90°（存成 2752×2064），写入 EXIF Orientation=6，`/tmp/omr-exif6.jpg`。

```bash
python3 - <<'EOF'
from PIL import Image
src = Image.open('docs/handoff/assets/render-page-1.png').convert('RGB')
stored = src.rotate(90, expand=True)
exif = Image.Exif(); exif[0x0112] = 6
stored.save('/tmp/omr-exif6.jpg', 'JPEG', quality=92, exif=exif)
EOF
```

- **iOS**（iPad Pro 13" M5 模拟器，`--omr-demo` 打包时把测试页换成该 JPEG）：
  显示为竖向正页，**校对页 64 音 / 0 错 / 5191 ms**（`ios-exif6-proofreading-2026-12-15.png`，回退 iOS 手工转正后的当前构建）
  → 证明 Skia 已应用 EXIF，iOS 无需改动。
- **Android**（Pixel Tablet 模拟器，Android 16 / API 36）：
  `adb push /tmp/omr-exif6.jpg /sdcard/Pictures/` + `MEDIA_SCANNER_SCAN_FILE` 广播后，
  MediaStore 记录 `width=2752 height=2064 orientation=90`；曲库「识别导入 → 相册 → 选 29.jpg」
  进入**识别前检查**，左侧整页预览已是 2064×2752 正向页面，质量行「线距 16.0 px · 倾斜 0.0° ·
  锐度 1476 · 双峰缺失 2% · 谱线断裂 1% · 五线谱 2 组」、无警告（`android-exif6-precheck-2026-12-15.png`）；
  点「开始识别」后校对页 **64 音 / 0 错 / 0 警 / 15732 ms**
  （`android-exif6-proofreading-2026-12-15.png`）。
  修复前同文件会被 `BitmapFactory` 原样解成 2752×2064 横躺页（未保留旧 APK 截图，依据见 §8.1 文档行为与 MediaStore orientation=90）。

### 8.4 测试

- 新增 `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ExifOrientationTest.kt` 12 例：
  正常方向零拷贝、三种翻转/180°、90°/270° 交换宽高、转置/横置、连续两次 90°=180°、
  II/MM 两种字节序、跳过 APP0/非 Exif APP1、越界/截断/非 JPEG、未知值与无标签、遇 SOS 停止解析。
- `:ios:app:jvmTest` 144→156（全部通过）；`:ios:app:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug` 通过；未改 `core/`，沿用 `core:omr` 258 / `core:audio` 110。

### 8.5 限制

- 只读 JPEG（含 APP1 Exif 的 TIFF 字节序）；HEIC 原始字节不走这条路径（iOS 相册已先转 JPEG，
  Android 照片选择器返回的也是可直接解码的 JPEG/HEIC，HEIC 不经过 `JpegExifOrientationReader`，
  需真机 HEIC 来源确认平台解码器是否已转正）。
- PNG 的 `eXIf` 块、TIFF 内其他元数据未处理。
- Android 相机来源走的也是同一解码入口，逻辑上已覆盖，但本次验证用的是相册里的同一 JPEG，
  没有在模拟器相机上重拍一张带 EXIF 的竖图。

## 9. N-24 样本在「文件」App 里可见（2026-12-16）

- 发现：`ios/host/Info.plist` 只有 `UIFileSharingEnabled=true`，缺少
  `LSSupportsOpeningDocumentsInPlace`。苹果要求文档共享的两个键同时为 YES；只设前者时
  Finder 能看到 Documents，但「文件」App 不会列出本 App 的目录。此前预置到
  `Documents/n24-pages/` 的 N-24 样本可能在测试者 iPad 的「文件」里看不到。
- 修改：`ios/host/Info.plist` 补 `LSSupportsOpeningDocumentsInPlace=true`（注释记录了原因）。
  识别导入的 `UIDocumentPickerViewController` 仍用 `asCopy=true`；`adoptPendingImports` 仍只扫
  Documents 根，不会自动导入 `n24-pages/` 子目录里的样本。
- 验证：重新签名构建并安装到 iPad，安装包 `Info.plist` 两个键均为 true；安装后 App 容器里的
  `Documents/n24-pages/p01..p10.png` 仍为 10/10。设备当时锁屏，未进入「文件」App 目视确认
  目录展示，也未在 Files 里重新点选样本。
- 模拟器补验（iPad Pro 13" M5 / iPadOS 26.5）：同一 `Info.plist` 的 Release 包安装后，
  `--omr-demo` 正常进入校对页（64 音 / 0 错 / 0 警 / 4961 ms，调号行可见）；把样本放进
  该 App 的 `Documents/n24-pages/` 后，在模拟器里用 `shareddocuments://<Documents 路径>`
  打开「文件」App，页面列出目录标题 `n24-pages` 和 `p01…p10` 共 **10 项**
  （截图 `assets/ios-files-n24-pages-2026-12-16.png`）。真机侧栏/文件选择器里的入口仍需
  解锁后点一次确认。
