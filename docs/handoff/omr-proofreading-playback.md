# 校对页试听（T-0507）

> 2026-12-16 · A4 · 接在[音名直选](omr-pitch-direct.md)之后。
> 只给校对页加一个「试听」入口：把当前校正后的谱用看谱页同一套音源合成并播放；
> 识别、校验、保存与导出格式都不变。

## 1. 为什么

校对页已经能改音高、拼写、时值、延音、连音、小节与指法，但改完只能看数字和校验列表，
听不到结果——音高改错、八度改错或和弦音补错都不容易发现。看谱页已有整首播放
（T-0401：`PlaybackPlan` + `PlaybackAudioSynth` + `PlaybackPlayer`），校对页却没有入口，
本批把它接到校对页。

## 2. 做了什么

- 新增 `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingPlayback.kt`：
  - `proofreadingPlaybackPlan(score)`：`ScoreSemantics.expand(score)` 展开演奏顺序，再
    `PlaybackPlanBuilder.build(score, timeline)` 生成播放计划——与看谱页/演奏模式共用同一套
    tempo 积分与反复展开，不另算一套时间。
  - 纯计算；跳转死循环等展开失败会抛 `ExpandLoopException`，由界面 `runCatching` 接住。
- `ProofreadingScreen.kt`：右栏「撤销/重做」行下方新增 `ProofreadingPlaybackRow(model.score)`
  （位于小节导航上方）：
  - 一个按钮「试听 / 停止试听」+ 一行状态文字；
  - 点「试听」时在 `Dispatchers.Default` 后台合成 WAV（`PlaybackAudioSynth.synthesizeWav`），
    再在主线程 `PlaybackPlayer(plan, createPlaybackAudio())` 装入并 `start()`；
  - 状态轮询 `player.update()`（每 100 ms）读音频时钟，显示「试听中 3.1 / 32.0 s」；播完
    自动回到待播状态；
  - **谱面一改**（`score` 变化）立刻 `stop`/`release` 旧播放器并丢弃旧音频，避免听到与
    界面不一致的结果；下次点「试听」按新谱重新合成；
  - 离开校对页释放播放器；
  - 合成期间按钮置灰；空计划提示「没有可试听的音符」；展开失败提示「试听失败：…」；
    音频设备不可用提示「无法播放：音频设备不可用」；
  - 试听状态只存在于界面（`remember`），不写 `Score`、不进撤销历史、不影响「尚未保存」。
- 音源、速度口径、反复展开与看谱页完全一致；没有新增平台代码（iOS/Android/JVM 的
  `createPlaybackAudio()` actual 已有）。

## 3. 验证

- 新增 `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingPlaybackTest.kt`，
  3 例：
  - `planFollowsEditedPitchAndScoreTempo`：两小节 8 个四分音符 120 BPM → 8 个事件、
    onset 0/0.5/…/3.5 s、总长 4.0 s、音高 60/62/64/65/67/69/71/72；`transposeNote` 把首音
    ＋2 半音后首事件变 62、事件数与总长不变；`<sound tempo="60"/>` 时 onset 0/1/…/7 s、
    总长 8.0 s。
  - `restsStayInPlanWithoutPitch`：C4 四分 + 两个休止（四分/二分）→ 3 个事件，休止保留
    在计划里（`isRest = true`、`pitchMidi = null`），onset 0/0.5/1.0 s、总长 2.0 s。
  - `unplayableJumpLoopFailsInsteadOfHanging`：D.C. 从第 1 小节跳回第 1 小节 → 展开抛错
    （`runCatching` 为失败），对应界面显示「试听失败：…」而不是卡死。
- 测试：`:ios:app:jvmTest` **262 → 265**、`:core:semantic:jvmTest` 84，均 0 失败；全仓
  `jvmTest` **1556 → 1559**；`:ios:app:compileKotlinIosArm64` 与
  `:android:androidApp:assembleDebug`（`ANDROID_HOME` 指向本机 SDK）编译通过。
- Android Pixel Tablet API 36 模拟器（`sdk_gphone64_arm64`，2560×1600）真实点击：
  - 识别导入 → 文件 → `n24-app-p01.png`：识别前检查显示线距 20.0 px / 倾斜 0.0° /
    锐度 3674 / 双峰缺失 1% / 谱线断裂 0% / 五线谱 3 组且无警告 → 开始识别 → 校对页
    **9768 ms / 64 音 / 0 错 / 0 警**，右栏撤销行下方出现「试听」与提示文字。
  - 点「试听」：按钮变「停止试听」，2 秒后显示「试听中 3.1 / 32.0 s」、5 秒后
    「试听中 8.5 / 32.0 s」；期间 `dumpsys media.audio_flinger` 显示
    **2 Tracks of which 1 are active**（MediaPlayer 确实在播放）。
  - 播完（32.0 s）自动回到「试听」与默认提示。
  - 点小节号「2」选中 `n1-1-1`（记谱 G3 · 实音 G2）；点「试听」到「试听中 4.1 / 32.0 s」
    时点「＋半音」：记谱变 G#3 · 实音 G#2、校验仍 0 错、标题「尚未保存」，试听行立刻
    回「试听」与默认提示——旧音频被停止丢弃。
  - 再点「试听」→「试听中 5.0 / 32.0 s」（按改后的谱重新合成）；点「停止试听」后再点
    「撤销」：恢复 G3、试听行保持停止。
  - 点「保存到曲库」→「已保存到曲库：mx-cd91957e7a20891a60383eb86ce38526」，出现
    「打开曲谱」与「导出 MusicXML」；试听未写乐谱、未进撤销历史、未影响保存。
  - 截图：`assets/android-omr-playback-playing-2026-12-16.png`（播放中 1.7/32.0 s）、
    `assets/android-omr-playback-edited-stopped-2026-12-16.png`（改音高后停在 G#3）、
    `assets/android-omr-playback-saved-2026-12-16.png`（保存后）。

## 4. 限制

- 试听固定原速 1.0、不循环；始终从曲首开始（不能从选中音开始/续播），不跟随光标、
  不高亮当前音；只显示已播秒数。定位靠右栏小节选择与列表。
- 整页在后台合成成 WAV 再播（Karplus–Strong 合成音源，不是采样、不是真实琴声）；
  首次点「试听」有合成等待（64 音 / 32 s 的页约一两秒内），换谱后要重新合成；音频不落盘。
- 速度取 `Score.tempo_map`：只认 MusicXML 的 `<sound tempo>`；OMR 导出的谱没有这个标记
  （页面上印的 ♩=76 不会进 `tempo_map`），所以这类页按默认 120 BPM 试听——与看谱页同一
  口径，不是本批引入的问题。
- 带反复/跳转的谱按展开后的顺序播放（可能比记谱更长）；OMR 草稿通常没有反复/跳转。
- 空谱（无事件）显示「没有可试听的音符」；展开失败显示「试听失败：…」。
- 声音只验证到「MediaPlayer 活跃 + 音频时钟推进」；没有用真人听感或录音回环核对音高，
  音高正确性由 `PlaybackPlan` 单测与看谱页共用引擎保证。
- 只在 Android 模拟器点验；iPad 真机仍锁屏未点验，iOS 模拟器未自动点击此新行；手机窄屏
  未走查；真实老扫描页未逐页。
