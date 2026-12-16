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

- 试听固定原速 1.0、不循环；整首从曲首开始，或从选中音开始（见 §5；选中休止符、
  找不到该音时退回曲首），不能续播；不跟随光标、不高亮当前音；只显示已播秒数与起点。
  定位靠右栏小节选择与列表。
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

## 5. 2026-12-16 补：从选中音试听

### 5.1 做了什么

- `proofreadingPlaybackPlan(score, fromNoteId = null)` 加了可选起点：给出 `fromNoteId` 时，
  用 `ScoreSemantics.expand(score)` 找到该音在展开时间轴上的**第一次出现**，取整首播放计划里
  对应 `linear_index` 的起点秒数；只保留起点不早于它的播放事件，并把每个事件的
  `onsetSeconds` 减去起点、总时长取剩余事件的 `onset + duration` 最大值。
  - 起点语义：同一时刻的和弦会一起保留；反复曲里同一 `note_id` 出现多遍时从第一遍起播。
  - 退回规则：`fromNoteId` 为 null、找不到该音（例如刚删掉/换页）、选中的是休止符或没有
    发声音高（装饰音缺音高）时原样返回整首计划，不抛错。
  - 其余完全沿用同一套展开、tempo 积分与 `PlaybackPlan`，修改后的音高/时值/延音线都跟着变。
- 校对页试听行拆成两行控件：「试听/停止试听」与「从选中音试听」，下面一行状态。
  - 「从选中音试听」只有选中了有音高的发声事件时才可点（选中休止符/装饰音/未选中置灰）；
    点击时若已选中的音是同一首谱同一起点则直接重播，否则停止并丢弃旧音频、按新起点后台
    重新合成；合成中显示「正在合成试听音频…」。
  - 播放中状态显示「试听中 x / y s · 从 n1-6-1 起」；从曲首播放仍显示「按当前校正后的谱」。
  - 播放中改选另一个音不会打断正在播的音频；再点「从选中音试听」才会换起点。
  - 谱面一改仍然立即停止并丢弃旧音频；试听状态不写乐谱、不进撤销历史、不影响未保存与保存。

### 5.2 验证

- `ProofreadingPlaybackTest` 3→5：
  - `planCanStartFromSelectedNote`：8 个四分音符 120 BPM 从第 3 音（E4）起只剩 6 个事件，
    onset 0.0/0.5/…/2.5，音高 64/65/67/69/71/72，总长 3.0 s；从最后一个音起 1 个事件、
    0.5 s；60 BPM 下从第 3 音起 onset 0..5 s、总长 6.0 s；未知 note_id 退回整首 8 事件/4.0 s。
  - `selectedRestFallsBackToWholePlan`：3 事件（音+两个休止）里选中休止符仍返回整首
    3 事件、onset 0/0.5/1.0、总长 2.0 s。
- 全仓 `jvmTest` **1561 项 / 0 失败**（上批 1559，+2）；`:ios:app:jvmTest` 265→267；
  `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。
- Android Pixel Tablet API 36 模拟器（2560×1600，`emulator-5554`）真实点击
  `n24-app-p01.png`（10210 ms、64 音、0 错 0 警）：
  - 未选中时「从选中音试听」置灰；点小节号 7 选中 `n1-6-1`（C4/C3）后可点；点击后显示
    「试听中 2.8 / 20.0 s · 从 n1-6-1 起」，`uiautomator` 稍后读到「4.3 / 20.0 s」；
    总时长 32.0−12.0=20.0 s 与从第 7 小节（剩余 10 小节 × 2 s）一致，播完自动回「试听」。
  - 点「试听」→「试听中 3.0 / 32.0 s · 按当前校正后的谱」；播放中再点「从选中音试听」→
    立刻换成「试听中 3.0 / 20.0 s · 从 n1-6-1 起」。
  - 播放中改选小节 5（`n1-4-1`）后音频不换起点；再点「从选中音试听」→
    「试听中 3.0 / 24.0 s · 从 n1-4-1 起」（剩余 12 小节 × 2 s）。
  - 播放中点「＋半音」→ `n1-4-1` 记谱变 C#4、校验仍 0 错、标题「尚未保存」、试听行回
    「试听」与默认提示；点「撤销」回 C4，点「保存到曲库」成功（出现「打开曲谱」）。
  - 截图：`assets/android-omr-playback-from-selected-2026-12-16.png`
    （试听中 2.8 / 20.0 s · 从 n1-6-1 起）。

### 5.3 限制

- 起点只能取选中音的**第一次出现**（反复曲不能选第 2 遍起播）；不能续播/暂停后接着播。
- 同一个 `note_id` 在延音链/和弦里只按该事件本身的 onset 起播，不做「从和弦根音」之类的
  音乐语义修正；选中的是休止符时按钮置灰（不会从休止处起播）。
- 从起点重新合成会整页重算再截取，不缓存整首音频；合成时间随页大小线性增长。
- 仍不跟随光标、不高亮当前音，看不到起点与播放位置在原图/列表上的对应。
- 仍只在 Android 模拟器点验；iPad 真机锁屏、iOS 模拟器未自动点击、手机窄屏与真实老扫描
  未走查。
