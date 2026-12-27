# 安卓外壳与设备端 OMR（T-0303 / T-0507，2026-12-15）

## 结论

安卓端第一次有可安装、可启动、可打开真实曲谱的应用包：
`android/app/build/outputs/apk/debug/androidApp-debug.apk`（debug 签名，约 228 MB，含 6 个 homr 模型与 ONNX Runtime Android 四 ABI 原生库；不设 `HOMR_MODELS_DIR` 时也会构建出无模型的较小包）。
在 Pixel Tablet / Android 16（API 36）模拟器上实测：

- 启动进入「曲库」，列出随包五首公有领域练习曲（`assets/Scores/*.musicxml`）；
- 打开 Sor Op.60 No.1 与 Adelita，五线谱 + 六线谱、谱号、符头、左右手指法全部正确排出
  （截图 `android-reader.png`、`android-library.png`）；
- 「导入 MusicXML」走系统文档选择器，选中 Download 下的一份 `.musicxml` 后入库到
  `files/Library/<score_id>.musicxml`，曲库立即出现「用户导入」条目并能打开
  （`android-library-user-import.png`、`android-reader-user-import.png`）；
- 「听音自检」页显示的采集实现为 `Android AudioRecord`；
- **设备端 OMR（T-0507）**：接入 ONNX Runtime Android 1.20.0 与 homr 六个模型。清晰单页 PNG
  识别 9.256 s、64 个音符、0 个乐理问题，`android-omr-proofreading.png`；保存到曲库成功
  （`files/Library/mx-ad9c3d692f6e345a58f284a5a79c824f.musicxml`，14986 字节），按钮变为
  「打开曲谱」；
- 84 页 PDF 测试：`omr-test.pdf · 第 1/84 页` 正确解码并判定「未检测到五线谱」（封面），
  翻到第 9 页识别 19.498 s、5 个 `MEASURE_DURATION_MISMATCH` 错误，与 iOS 同页结果一致
  （`android-omr-pdf9.png`）；
- **校准模式（T-0508 在安卓的复核，2026-12-15）**：Pixel Tablet / API 36 模拟器
  （`-allow-host-audio`）打开 Sor Op.60 No.1 的「校准」：侧栏从「未开始」点「开始听音」，
  系统弹 `Allow 吉他谱务 to record audio?`，授权后进入「听音中」，显示
  `结构延迟约 31.6 ms`、`当前第 1 小节`、`采集：Android AudioRecord`；点
  「结束并查看报告」显示「已完成」、本次报告（本次未弹琴，已判定 0 音，谱面共 64 音）
  与「再练一次」，全程无崩溃（`android-calibration-mode.png`、
  `android-calibration-report.png`）。本批未喂真实琴声，只验证界面、权限、采集启动与收尾；
  听到音后的判定正确性仍由共享层合成测试覆盖（`calibration-integration.md`）。
- **演奏模式踏板/外接键盘（T-0303/T-0402，2026-12-15 晚）**：新增
  `AndroidPedalBridge`（`ios/app/src/androidMain`，`KeyEvent.keyCode`→USB HID usage，与 iOS
  共用 `PerformanceKeyHub` 与同一张映射表），`MainActivity.dispatchKeyEvent` 在演奏会话
  注册后消费 PageDown/↓/→/空格/Enter（前进一行并暂停自动）、PageUp/↑/←（上一行）、
  Esc/P（暂停/继续），只处理首次按下、忽略长按重复，无会话或未映射的键原样交回系统。
  Pixel Tablet 模拟器实测：打开 Sor、进入演奏（第 1/6 行·自动推进中），
  `adb shell input keyevent --delay 100 93`（PageDown）→ 第 2/6 行·自动已暂停；
  点「锁定防误触」后同一按键仍能前进一行（解锁后仍是第 2/6 行·自动已暂停）；
  曲库页同键无副作用。
  **踩过的坑**：触屏后 Compose 焦点系统会先把**首个导航键**（PageDown/PageUp/方向键等）
  的 ACTION_DOWN 拿去请求根节点焦点，事件到不了 `Activity.dispatchKeyEvent`，
  表现为「触屏后第一次踩踏板没反应、第二次正常」。修法是 `setContent` 根部加
  `focusRequester + focusable + onPreviewKeyEvent`：根节点进入就持有焦点，按键在预览阶段
  直接交给 `AndroidPedalBridge`（`repeatCount=0` 才处理）；`Activity.dispatchKeyEvent`
  保留为根节点失焦时的兜底。修后实测触屏（锁定按钮）后首击 PageDown 生效。
  未接真实蓝牙踏板。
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

**系统返回键**：新增 commonMain 的 `PlatformBackHandler(enabled, onBack)`（Android 用
`androidx.activity.compose.BackHandler`，iOS/jvm 为空实现）。`GuitarScoreApp` 按当前最上层
界面回退：听音自检 / 关于与许可 / 设置 / 识别校对（取消后台识别）/ 看谱 → 曲库（关于返回设置）；都在曲库时
`enabled=false`，交给系统退出。模拟器实测读谱页按返回键回到曲库，不再直接退出。

### 3. 构建

- AGP 9.1.1，Gradle 9.7.0 wrapper，Kotlin 2.4.10，Compose Multiplatform 1.13.0，
  `compileSdk = 37`、`targetSdk = 36`、`minSdk = 26`（Compose 1.13 的 AAR 要求
  compileSdk ≥ 37，SDK 里是 `platforms/android-37.0`）。
- 根 `build.gradle.kts` 增加了 `com.android.application` 与
  `com.android.kotlin.multiplatform.library` 两个插件声明。
- 黄金集 `*.musicxml` 与 homr 六个模型不复制进仓库：`SyncAndroidAssets` 任务 + Variant API
  `addGeneratedSourceDirectory` 在构建时生成 `assets/Scores/` 与 `assets/Models/`。
  模型来源：`HOMR_MODELS_DIR`，缺省 `~/.cache/homr-venv/lib/python3.12/site-packages/homr`。
- Manifest 设置 `android:largeHeap="true"`：模拟器默认 Java 堆上限约 192 MB，OMR 在
  transformer 解码阶段会 OOM；开启后单页 PNG 识别通过。首版把 6 个模型一次性读入堆也在
  decoder 处 OOM，现改为逐个「读资产 → 建会话 → 释放字节」。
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
| `./gradlew :android:androidApp:assembleDebug` | 通过，APK 228 MB（含模型）/ 无模型亦可构建 |
| `./gradlew :ui:compileAndroidMain`、9 个 core/contracts 的 `compileAndroidMain` | 通过 |
| `./gradlew :ios:app:compileAndroidMain` | 通过 |
| `./gradlew :ui:compileKotlinJvm`、`:ui:compileKotlinIosArm64`、`:ios:app:compileKotlinIosArm64` | 通过（共享渲染层重构未破坏桌面/iOS） |
| `./gradlew :ui:jvmTest :ios:app:jvmTest` | 通过 |
| 模拟器安装 + 冷启动 | 通过，无崩溃日志 |
| 曲库 → 内置曲目整页看谱 | 通过（Sor Op.60 No.1、Adelita） |
| MusicXML 文档选择器导入 → 入库 → 打开 | 通过（`mx-c0bb0d6873b76ee13102fd014a0105d0.musicxml` 落盘并再次打开成功） |
| 「听音自检」平台采集器名称 | 显示 `Android AudioRecord`（未点开始采集，模拟器无真实麦克风） |
| 读谱页按系统返回键 | 回到曲库（`PlatformBackHandler`，模拟器实测），不是退出应用 |
| 清晰 PNG 识别 → 校对 0 错 → 保存曲库 | 通过，9.256 s，64 个音符；保存文件 `mx-ad9c3d692f6e345a58f284a5a79c824f.musicxml` |
| 84 页 PDF 解码/页数/翻页 | 通过，第 1 页判封面无谱；第 9 页识别 19.498 s、5 个时值错误，与 iOS 一致 |
| 校对页逐音音高/时值修正 | 通过：C4 升半音为 C#4 并保存（MusicXML `alter=1` + sharp）；1/4 改为附点1/4 触发小节长度错误并禁用保存，退回后清零；详见 `omr-proofreading-edits.md` |
| 首屏模型状态 | `ONNX Runtime Android 1.20.0 · 6 个模型齐备` |
| 鸿蒙兼容层代理（Android 10/API 29） | 通过（代理环境，非鸿蒙真机）：安装、冷启动、曲库、整页看谱、系统文件选择器、OMR（修复 fp16 segnet 随包回归后 64 音/0 错，23.53 s）、保存曲库并再次打开；详见 `harmony-compat.md` |
| 校准模式进入/退出 | 通过：未开始 → 开始听音 → 听音中（当前第 1 小节、结构延迟约 31.6 ms）→ 结束并查看报告（已完成/再练一次），无崩溃 |
| 麦克风权限弹窗与采集启动 | 通过：`RECORD_AUDIO` 系统弹窗，授权后显示 `Android AudioRecord` 采集中；未喂真实琴声，判定正确性未在本批验证 |
| 演奏模式踏板/外接键盘 | 通过：PageDown（`input keyevent --delay 100 93`）第 1/6 行·自动推进中 → 第 2/6 行·自动已暂停；触屏（锁定按钮）后首击仍生效、锁定防误触后仍前进一行；无会话时按键交回系统；真蓝牙踏板未测 |
| 安卓埋点落盘 | 通过：`files/Telemetry/events.jsonl` 31 行，含 `score_open` 与 `fingering_solve`；见 `telemetry.md` |

## 已知缺口（下一批）

1. **真机**：尚未在真实安卓平板安装；目前只在 Pixel Tablet 模拟器验证。
2. **性能**：debug 构建在模拟器上打开 20.7 KB 的《Adelita》时求解有一次 401 ms
   （硬预算 400 ms），重试成功；需真机打表确认。
3. **包体与内存**：debug APK 含四个 ABI 的 ORT 原生库与 6 个模型共 228 MB；release
   需要按 ABI 拆包/裁剪。模拟器必须 `largeHeap` 才能过 transformer 解码。
4. **麦克风/播放**：校准模式已在带 `-allow-host-audio` 的模拟器验证权限弹窗、采集启动
   （听音中/结构延迟 31.6 ms）与结束报告；尚未喂真实琴声验证判定，也未在真机测
   AudioRecord/MediaPlayer 的声音输入输出。
5. **鸿蒙**：第一版按 ADR-008（v1.2 手册口径）走传统鸿蒙兼容层（HarmonyOS 2–4.x 的 APK 兼容环境），
   HarmonyOS NEXT 原生适配顺延。Android 10/API 29 代理环境已通过，**真华为设备仍缺**；
   T-0601 暂记阻塞，见 `harmony-compat.md`。同时修复了 Android 随包误选 fp16 segnet 的回归
   （`android/app/build.gradle.kts` 跳过 `*_fp16.onnx`，缺 fp32 源文件时构建失败）。
6. **蓝牙踏板/外接键盘**：安卓只验证了 `adb input keyevent` 注入（`--delay 100`），
   真实蓝牙翻页器与 OTG 键盘未测。

## 三端差异

| 能力 | iOS | Android | 鸿蒙 |
|---|---|---|---|
| 曲库/整页看谱 | 已有，模拟器验证 | 已有，模拟器验证 | 兼容层复用同一 APK；API 29 代理通过，真鸿蒙待验 |
| OMR（homr + ORT） | 已接（2026-12-15 P3） | 已接（2026-12-15，图像/PDF 实测） | 兼容层复用同一 APK；API 29 代理通过（含 fp16 回归修复） |
| 音频采集/播放 | AVAudio | AudioRecord/MediaPlayer（未真机） | 兼容层沿用 Android 实现，真机未测 |
| 文档选择器 | UIDocumentPickerViewController | ACTION_OPEN_DOCUMENT | 兼容层沿用 Android 实现，真机未测 |
| 演奏踏板/外接键盘 | 已接，模拟器按键注入验证 | 已接，模拟器 `input keyevent` 验证（未接真蓝牙） | 兼容层沿用 Android 实现，真机未测 |
