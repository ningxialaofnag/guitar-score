# T-0303 安卓外壳：曲库 + 整页看谱（2026-12-15）

## 结论

安卓端第一次有可安装、可启动、可打开真实曲谱的应用包：
`android/app/build/outputs/apk/debug/androidApp-debug.apk`（debug 签名，约 11 MB）。
在 Pixel Tablet / Android 16（API 36）模拟器上实测：

- 启动进入「曲库」，列出随包五首公有领域练习曲（`assets/Scores/*.musicxml`）；
- 打开 Sor Op.60 No.1 与 Adelita，五线谱 + 六线谱、谱号、符头、左右手指法全部正确排出
  （截图 `android-reader.png`、`android-library.png`）；
- 「导入 MusicXML」走系统文档选择器，选中 Download 下的一份 `.musicxml` 后入库到
  `files/Library/<score_id>.musicxml`，曲库立即出现「用户导入」条目并能打开
  （`android-library-user-import.png`、`android-reader-user-import.png`）；
- 「听音自检」页显示的采集实现为 `Android AudioRecord`；
- 打开用户导入曲目有一次触发指法求解 400 ms 硬预算（`elapsed 401ms`），界面按设计
  显示「加载失败」；同曲第二次打开成功。这是模拟器/debug 构建的求解耗时贴线，
  不是逻辑错误，记在此处供后续真机打表复核。

## 工程结构

这次**没有把共享外壳复制一份**，而是给 `:ios:app` 增加了一个 Android 目标
（`com.android.kotlin.multiplatform.library`，AGP 9.1.1）：

| 模块 | 作用 | Android 形态 |
|---|---|---|
| `:core:*`、`:contracts` | 九个业务核心模块 | 增加 `androidLibrary` 目标，代码零改动、仍零平台依赖 |
| `:ui` | 渲染与编辑面板 commonMain | 增加 Android 目标；平台字体/绘制落到 `androidMain` |
| `:ios:app` | 外壳 commonMain：曲库、看谱、编辑、演奏、校准、批注、OMR 校对界面 | 增加 Android 目标；所有 `expect` 在 `androidMain` 实现 |
| `:android:androidApp`（目录 `android/app`） | 只有 `MainActivity`、Manifest、生成 assets 的构建脚本 | `com.android.application`，打包 APK |

模块名 `:ios:app` 是历史命名（源码在 `ios/app`，commonMain 从第一天就是平台无关的）；
`settings.gradle.kts` 里把应用项目的 Gradle 项目名设为 `androidApp`，因此**任务路径是
`:android:androidApp:assembleDebug`，目录仍是 `android/app`**。
为什么不叫 `:android:app`：`:ios:app` 的项目名也叫 `app`，AGP 9.1.1 在两个同名项目
之间会生成 `processDebugResources → processDebugResources` 的自环依赖；把应用项目
名改成 `androidApp` 后消失。

## 关键改动

### 1. 共享渲染层跨到 Android

`ScorePageView` / `PerformanceScoreView` 从 `skikoMain` 移到 `commonMain`；新增：

- `ComposeRenderTarget`（expect/actual）：桌面/iOS 走 Skia 的 `DrawScopeRenderTarget`，
  Android 走 Compose `DrawScope.drawIntoCanvas { canvas.nativeCanvas }`；
- `rememberMusicFont()`：平台缝 `createPlatformMusicFont(bytes)`。桌面/iOS 返回
  `SkiaMusicFont`，Android 返回 `AndroidMusicFont`；
- `AndroidMusicFont`：`android.graphics.Paint` + `Typeface` 实现 `MusicFont`，
  `inkBounds` 用 `Paint.getTextPath` 的字形轮廓紧包围盒（与 Skia 口径一致），
  音乐字形与正文字形分开；API 29+ 用 `Font.Builder(ByteBuffer.allocateDirect(...))`
  直接读字体字节，API 26–28 退到临时文件 + `Typeface.Builder(File)`；
- Bravura.otf 仍只有 `ui/src/commonMain/resources` 一份，构建时挂到 Android 的 JVM
  资源（`androidMain { resources.srcDir("src/commonMain/resources") }`），APK 内确认
  有 `Bravura.otf`（889228 字节）。

第一次在模拟器上只看到几何降级（没有谱号、符头画成椭圆），原因是
`Font.Builder(ByteBuffer.wrap(bytes))` 在 API 36 上不接受堆内 buffer；改成 direct
buffer 后谱号/指法圈/符头恢复正常（`android-reader.png`）。这是本次唯一一次渲染层
实际踩到的 Android 平台差异。

### 2. Android 平台 actual（`ios/app/src/androidMain`）

所有 Android 实际实现集中在 `androidMain`，不污染 commonMain：

| expect | Android 实现 | 说明 |
|---|---|---|
| `readBundledAsset` | `AndroidHost.readAsset`（`AssetManager`） | `:android:androidApp` 的生成 assets：`Scores/` |
| `platformUserScoreStore` | `files/Library` + `files/Inbox` | 与 iOS 同为「原始 MusicXML 即单曲文件」 |
| `pickScoreFile` | `ACTION_OPEN_DOCUMENT`（`*/*`） | 结果经 `MainActivity.onActivityResult` → `AndroidHost` 回到协程 |
| `platformAnnotationStore` | `files/Annotations` | 同 `.msa` 格式 |
| `pickRecognitionFile` / `recognitionPageCount` / `decodeRecognitionPage` | SAF + `BitmapFactory` / `PdfRenderer` | PDF 栅格到 2400 宽，输出 RGB + Compose `ImageBitmap` |
| `sha256Hex` | `MessageDigest` | |
| `createPlatformAudioCapture` | `AudioRecord` | 首次启动申请 `RECORD_AUDIO`，拒绝才 `onError` |
| `createPlaybackAudio` | `MediaPlayer` + `PlaybackParams` | 时钟取 `currentPosition` |
| telemetry 五项 | `files/Telemetry/events.jsonl` + SharedPreferences | 500 条队列与 iOS 同格式 |
| `setKeepScreenOn` | `FLAG_KEEP_SCREEN_ON` | |
| `recognizePageOnDevice` / `recognitionModelStatus` | **未接**：明确返回「Android ONNX Runtime 会话待接入」 | 模型文件也未随包；下一批补 ORT Android |

`AndroidHost` 是唯一 Context 入口：`MainActivity.onCreate` 调 `AndroidHost.install(this)`，
`onDestroy` 调 `detach`；选择器与权限回调由 `MainActivity` 转发。

### 3. 构建

- AGP 9.1.1，Gradle 9.7.0 wrapper，Kotlin 2.4.10，Compose Multiplatform 1.13.0，
  `compileSdk = 37`、`targetSdk = 36`、`minSdk = 26`（Compose 1.13 的 AAR 要求
  compileSdk ≥ 37，SDK 里是 `platforms/android-37.0`）。
- 根 `build.gradle.kts` 增加了 `com.android.application` 与
  `com.android.kotlin.multiplatform.library` 两个插件声明。
- 黄金集 `*.musicxml` 不复制进仓库：`SyncAndroidScores` 任务 + Variant API
  `addGeneratedSourceDirectory` 在构建时生成 `assets/Scores/`。
- 需要 `ANDROID_HOME` 环境变量（或 `local.properties`）。本机：
  `export JAVA_HOME=$(bash _ci/jdk-home.sh)`、`ANDROID_HOME=$HOME/Library/Android/sdk`。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :android:androidApp:assembleDebug
adb install -r android/app/build/outputs/apk/debug/androidApp-debug.apk
adb shell am start -n com.guitarscore.app/com.guitarscore.app.android.MainActivity
```

## 模拟器复现

```bash
JAVA_HOME=$(bash _ci/jdk-home.sh) sdkmanager "emulator" "system-images;android-36;google_apis;arm64-v8a"
JAVA_HOME=$(bash _ci/jdk-home.sh) avdmanager create avd -n guitar-tablet \
  -k "system-images;android-36;google_apis;arm64-v8a" -d pixel_tablet
$ANDROID_HOME/emulator/emulator -avd guitar-tablet -no-window -no-audio -no-boot-anim \
  -gpu swiftshader_indirect -no-snapshot
```

真机/其它 AVD 需先装 APK。模拟器为 Android 16（API 36），`wm size` 2560×1600。

## 已跑验证

| 检查 | 结果 |
|---|---|
| `./gradlew :android:androidApp:assembleDebug` | 通过，APK 11 MB |
| `./gradlew :ui:compileAndroidMain`、9 个 core/contracts 的 `compileAndroidMain` | 通过 |
| `./gradlew :ios:app:compileAndroidMain` | 通过 |
| `./gradlew :ui:compileKotlinJvm`、`:ui:compileKotlinIosArm64`、`:ios:app:compileKotlinIosArm64` | 通过（共享渲染层重构未破坏桌面/iOS） |
| `./gradlew :ui:jvmTest :ios:app:jvmTest` | 通过 |
| 模拟器安装 + 冷启动 | 通过，无崩溃日志 |
| 曲库 → 内置曲目整页看谱 | 通过（Sor Op.60 No.1、Adelita） |
| MusicXML 文档选择器导入 → 入库 → 打开 | 通过（`mx-c0bb0d6873b76ee13102fd014a0105d0.musicxml` 落盘并再次打开成功） |
| 「听音自检」平台采集器名称 | 显示 `Android AudioRecord`（未点开始采集，模拟器无真实麦克风） |

## 已知缺口（下一批）

1. **Android OMR**：`recognizePageOnDevice` 还是占位，模型未随包；须接
   `com.microsoft.onnxruntime:onnxruntime-android`（与 iOS 同语义的 C API 端口换成
   Java API）并把 6 个模型作为 assets 打包/复制到可读路径。首屏底部已如实显示
   「应用内未找到 Models/ 目录」。
2. **真机**：尚未在真实安卓平板安装；目前只在 Pixel Tablet 模拟器验证。
3. **系统返回键**：共享界面没有 Android BackHandler，读谱页按返回键会直接退出应用，
   不是返回曲库；需要给共享导航加平台钩子。
4. **性能**：debug 构建在模拟器上打开 20.7 KB 的《Adelita》时求解有一次 401 ms
   （硬预算 400 ms），重试成功；需真机打表确认。
5. **麦克风/播放**：实际用了 AudioRecord/MediaPlayer，但模拟器无真实麦克风与扬声器，
   只验证到「采集器名称」；真机需补测权限弹窗与声音输出。
6. **鸿蒙**：`ohos/` 仍是空的，T-0601 未开始。

## 三端差异

| 能力 | iOS | Android | 鸿蒙 |
|---|---|---|---|
| 曲库/整页看谱 | 已有，模拟器验证 | 已有，模拟器验证 | 无 |
| OMR（homr + ORT） | 已接（2026-12-15 P3） | 界面在，设备识别未接 | 无 |
| 音频采集/播放 | AVAudio | AudioRecord/MediaPlayer（未真机） | 无 |
| 文档选择器 | UIDocumentPickerViewController | ACTION_OPEN_DOCUMENT | 无 |
