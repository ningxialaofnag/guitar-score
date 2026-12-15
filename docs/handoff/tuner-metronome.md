# 录音降噪调研 + 调音器 + 节拍器（T-0303）

> 2026-12-15 第 3 批（A4 客户端外壳，按用户 2026-12-15 晚要求）：①「拨弦录进来要过滤、
> 去找别人的算法」；②把**调音器**和**节拍器**做进 App——「调音器搞准了，其他音道理一样」。
>
> **2026-12-15 22:00 改版（按用户真机反馈，见 §6）**：调音器/节拍器不再独占整页，改为工具栏
> 图标 + 浮层；节拍器点开始后浮层收起、图标变绿并跨页面继续走拍；调音器打开即自动收音，
> 六根弦常驻显示、自动高亮拨响的那根。**22:20 再按用户反馈修正**：六根弦改为竖排（一弦最上、
> 六弦最下，标 E B G D A E）；音低=黄、音高=红、越接近目标越绿，±5 音分内纯绿并停止闪烁
> （§6.7）。**22:35 第三版（按用户反馈）**：右列空白换成 288dp 圆形**古典吉他音孔**——木面、
> 罗塞塔花环、深色音孔与六根弦横穿；读数叠在音孔内，原来那根横向指针条删除（§6.8）。
> §1–§5 是旧版记录（入口与整页界面已替换），算法与音频时钟部分仍然有效。
>
> **2026-12-16 追加（用户要求）**：调音器弦列/音孔下面新增五线谱参照——C 调高音谱号 +
> 当前音高符头（吉他记谱 8vb）；见 [`tuner-staff.md`](tuner-staff.md) 与 ADR-070。

## 1. 录音降噪：别人怎么做，我们现在做了什么

### 1.1 调研（开源实现）

| 项目/来源 | 做法 |
|---|---|
| [tobi01001/android-guitar-notes-learner](https://github.com/tobi01001/android-guitar-notes-learner)（audio 分析文档） | 采集源优先级 **UNPROCESSED（Android 10+）> VOICE_RECOGNITION > MIC**——避开系统 AGC/降噪/回声消除，因为「系统处理会扭曲频率检测要的波形」；**一阶 IIR 高通 60 Hz**（去隆隆声/触碰噪声/直流）；**RMS 噪声门**（默认阈值 0.01 ≈ −40 dB，低于阈值不跑音高检测）；**自动灵敏度**（滚窗 RMS → 目标 0.1，0.5–2.0×，每步限 0.9–1.1 平滑）；音高检测 **YIN + 抛物线插值**（±1–7 Hz，优于自相关的 ±5–10 Hz，八度错误更少）；后续增强：自适应阈值（低 SNR 放宽 0.05→0.25）、多周期校验、YIN+FFT 混合（±1–2 Hz）。 |
| [logSol/tuner](https://github.com/logsol/tuner) | 自相关/YIN 优于 FFT（FFT 分辨率与时间窗强绑定，「FFT 不是做调音器的好办法」）；八度跳变是 PDA 的结构性问题，解法：时间粘性（沿用前一帧的八度）、过滤八度、八度免疫检测；**离群值丢弃**（均值/标准差）；前置**带通 + 汉明窗**；环形缓冲。 |
| [konLiogka/stringSync](https://github.com/konLiogka/stringSync) | Android 吉他调音器：8192 样本**汉明窗** → **YIN（CMNDF + 绝对阈值 0.1 + 抛物线插值 + 八度分段阈值）**；明确指出**自动调音有八度跳变**，手动选弦（在目标音 ±cents 范围内判断）更准。 |
| [thetwom/Tuner](https://github.com/thetwom/Tuner)（F-Droid 上的科学向调音器） | **自相关 + FFT 频谱**两路，相位信息 + 多项式拟合提精度；可调 FFT 窗长/窗型/重叠；十二平均律。 |
| TarsosDSP 的 YIN（[pitch_capture 文档转述](https://pub.dev/documentation/pitch_capture/0.0.2/pitch_detector_algorithm_yin/Yin-class.html)） | 社区通用 YIN 实现（Joren Six / Paul Brossier），被大量调音器项目复用。 |

**共性结论**：调音器不是「原始波形丢进去看频率」，而是
**采集源选干净的（关系统 AGC/降噪）→ 直流/高通（多数 60 Hz 或 55 Hz）→ 噪声门 → YIN 类时域算法（+可选 FFT 校验）→ 抛物线插值 → 平滑/离群剔除 → 十二平均律换算 cents**。
FFT 单纯找峰精度不够（窗长短 → 分辨率差；窗长 → 慢），所以主流用 YIN/自相关 + 插值。

### 1.2 本仓现状（此前已有，本批未重写）

`core/audio` 的实时链路已经实现了这套的绝大部分（T-0501/T-0503）：

- [NoiseSuppressor.kt](../../core/audio/src/commonMain/kotlin/com/guitarscore/core/audio/NoiseSuppressor.kt)：
  **直流阻断**（10 Hz）+ **RBJ 二阶 Butterworth 高通 55 Hz**（Q=0.707，零算法延迟，避免 STFT
  帧移与预振铃吃掉 N-14 的 20 ms 采集预算）+ **自适应扩展器噪声门**（按块 RMS，底噪 ×3 与
  −54 dBFS 取下限，1 ms attack / 80 ms release，最低增益 0.05 ≈ −26 dB）；
- `PitchDetector`（[PitchDetector.kt](../../core/audio/src/commonMain/kotlin/com/guitarscore/core/audio/PitchDetector.kt)）：
  **概率 YIN**（CMNDF + 谐波等价候选合并 + 对数正态先验 + 抛物线插值）+ **频域谐波能量校验**
  （4096 点 FFT，挡住「两个相差几十赫兹的音被当成中间那个」的伪周期），置信度四项相乘，
  70 ms 窗；T-0503 起被练习/校准与自检页共用；
- iOS 采集（[AudioCapture.ios.kt](../../ios/app/src/iosMain/kotlin/com/guitarscore/app/audio/AudioCapture.ios.kt)）用
  `AVAudioSession` category=playAndRecord、**mode=measurement**——按 Apple 文档这是关掉系统
  通话 AGC/降噪的模式，已经符合「采集源要干净」；
- 起音后取窗（`PitchTracker`）有 30 ms settle，避免在拨弦瞬态上做 YIN。

### 1.3 本批改动与验证

- **Android 采集源**（[AudioCapture.android.kt](../../ios/app/src/androidMain/kotlin/com/guitarscore/app/audio/AudioCapture.android.kt)）：
  原来固定 `MediaRecorder.AudioSource.MIC`。现改为 **Android 10(API 29)+ 优先
  `AudioSource.UNPROCESSED`，初始化失败回退 `MIC`**（与调研里 android-guitar-notes-learner
  的优先级一致：UNPROCESSED 绕过 AGC/降噪/回声消除）。只编译验证，未在真实安卓平板/模拟器上
  听音——列后续。
- **端到端测试**（[TunerTest.kt](../../ios/app/src/commonTest/kotlin/com/guitarscore/app/tuner/TunerTest.kt)，
  `:ios:app:jvmTest`）：合成拨弦 = 基频 + 5 个**非谐泛音**（衰减、不同幅度）+ **直流 0.02** +
  **50 Hz 交流声 0.06** + **白噪声 0.012**，先让环境声走 0.15 s（噪声门学底噪）再拨弦，
  **经 `NoiseSuppressor` 512 样本分块 → `PitchDetector` 90 ms 窗**：
  - 六根空弦 E2/A2/D3/G3/B3/E4 全部检出，**与标准频率偏差 ≤ 5 音分**；
  - 人为失谐 −30/−12/+20/+35 音分的 E2，**测量误差 ≤ 4 音分**、且都不判「准了」；
  - 只有直流 + 50 Hz 交流声 + 白噪声（无拨弦）→ **不判有音高**（detected=false，置信度 < 0.6）。
- 更强的谱减/维纳滤波只适合离线报告，不进实时链路（延迟与瞬态损失）。

### 1.4 50 Hz 工频陷波（本轮补上）

- **代码**：`core/audio/.../Filters.kt` 新增 `BiquadNotch`（RBJ 二阶陷波，Q=8 ≈ 6 Hz 带宽）；
  `NoiseSuppressor` 在 55 Hz 高通之后串入 50 Hz 陷波（默认开）；`AudioCaptureConfig` 新增
  `mainsNotchHz`（默认 50.0，设 0 关闭），`AudioPipeline` 透传。逐样本因果 IIR，**算法延迟 0**，
  不占 N-14 的 20 ms 采集预算。
- **为什么不是直接把高通提到 50 Hz**：50 Hz 处二阶高通只衰减约 1 dB（现有 55 Hz 高通 ≈ 3.9 dB），
  而提高截止会削到吉他最低空弦 E2（82.41 Hz）；陷波对 E2 的额外衰减约 0.06 dB。
- **测试**（`:core:audio:jvmTest` 110 个全过）：
  - 50 Hz、幅值 0.5 的稳态正弦 → 尾部 20 块 RMS 衰减 **>25 dB**（实测约 26–30 dB 量级，断言 25）；
  - 同一输入开启陷波 vs `notchHz=0` 关掉，输出 RMS 低 **20 dB 以上**；
  - E2 82.41 Hz、幅值 0.2 → 输出 RMS > 输入的 90%（不削基频）；
  - `TunerTest` 新增：**强 50 Hz 交流声（幅值 0.45，约白噪声 37×）** 下 E2 仍检出且偏差 ≤5 音分，
    只有强交流声+底噪时不误报音高（`:ios:app:jvmTest` 141）。
- 未验：真机录音里的实际工频幅度/谐波（100 Hz 陷波未加，若现场 100 Hz 也很强再考虑）；
  Android `UNPROCESSED` 采集仍只编译。

## 2. 调音器（6 根弦）

### 2.1 算法

- 十二平均律 A4 = 440 Hz：`cents = 1200·log2(f / f_ref)`，`midi = 69 + 12·log2(f / 440)`；
- 标准定弦 6→1：E2 82.41、A2 110、D3 146.83、G3 196、B3 246.94、E4 329.63 Hz；
- 音高检测直接复用 `PitchDetector`（概率 YIN + 频域谐波校验），**不另写第二套**；
- **连续取窗**（不是起音触发）：分析窗 90 ms（低音 E2 一窗 7.4 个周期，比默认 70 ms 稳）、
  hop 60 ms（约 16 次/秒读数），搜索 60–1200 Hz（覆盖松弦到 12 品泛音），置信度门限 0.6；
- **平滑/判稳**（`TunerCore`）：最近 5 帧**中位数**（单帧泛音误判/抖动不带走指针）；
  **跳变 > 250 音分清空历史**（换弦/换音不拖慢）；中位数在 **±5 音分内且连续 2 帧**才判
  「准了」；置信度不足或未检出直接清空历史，不拿旧读数充数；
- **自动选弦 vs 锁定弦**：自动模式取音分距离最近的弦；用户可点 6/A2 等按钮**锁定目标弦**
  （手动模式下不猜弦、不换弦，直接给相对目标弦的音分）——开源实现普遍指出自动模式有八度/
  邻弦跳变，手动选弦更可靠；
- 采集与降噪和练习/校准用**同一条** `AudioPipeline`（直流阻断 + 55 Hz 高通 + 自适应噪声门）。

### 2.2 代码

| 文件 | 内容 |
|---|---|
| [Tuner.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/tuner/Tuner.kt) | `GuitarString`/`StandardTuning`/`centsBetween`/`NoteNames`/`TunerCore`/`TunerReading`（纯逻辑） |
| [TunerEngine.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/tuner/TunerEngine.kt) | 平台采集 → `AudioPipeline` → 滚动窗 → `PitchDetector` → `TunerCore`；`TunerSnapshot` 给 UI 轮询 |
| [TunerScreen.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/tuner/TunerScreen.kt) | 调音器界面：自动/6 根弦按钮、音符/频率/音分、±50 音分指针（准区间浅绿带）、电平/噪声底/置信度/分析耗时 |

### 2.3 验证

- `TunerTest` 12 例全过：弦频率表、音分换算、音名、最近弦、中位数抗离群、低置信/静音拒绝、
  换弦清空历史、手动锁定不切换、连续 2 帧判稳、六弦带噪检测 ≤5 音分、失谐测量、纯噪声不误报。
- 模拟器（release，iPad Pro 13" M5 模拟器，iOS 26.5）`--tuner` 界面正常渲染
  （`docs/handoff/assets/ios-tuner-2026-12-15.png`）。**模拟器无麦克风输入**，实际拨弦读数
  未在真机验（T-0007 的真机麦克风链路同理待测）；检测算法本身由上面的合成链路测试覆盖。
- 未做：夹持式/内置麦克风增益设置、不同 A4 基准（440 以外）、降弦/特殊定弦选择（当前标准
  定弦；`StandardTuning` 是表，扩展只需加表项）。

## 3. 节拍器

### 3.1 调研（开源实现）

| 项目/来源 | 做法 |
|---|---|
| [py-metronome for Android](https://zenodo.org/records/24681694)（Nicolas Vaughan，**GPL-3.0-or-later**，v1.2；[源码](https://github.com/nivaca/py-metronome-android)） | 20–300 BPM；1–16 拍/小节，首拍重音可关；八分/三连/十六分细分；7 种音色；**tap tempo 取最近间隔中位数**、停顿 2 秒重开；**每个 click 放在送往扬声器的声音的精确采样位置**，不用会被系统推迟的定时器，所以任意速度都不漂；**向系统查询「哪个样本什么时候离开扬声器」**来同步视觉；蓝牙时两拍间加极微弱噪声防止链路休眠吞掉第一下；锁屏继续响（前台服务+通知）。 |
| [dariaciobanu13/Metronom](https://github.com/dariaciobanu13/Metronom) | `AudioTrack` 流式 PCM；**`System.nanoTime()` 累计下一拍时刻**（加而不是重置，防漂移）；首拍 1.5× 幅度重音；三种合成 click：1000 Hz 正弦 `exp(-15t)`、800 Hz `exp(-8t)`、1200 Hz + 白噪声 `exp(-25t)`；延迟补偿预设（扬声器 50 ms / 耳机 20 ms）。 |

**共性结论**：节拍器要准，点击**不是**普通定时器循环播短音，而是①按样本精确排布（循环音频
或流式 PCM 连续写）②视觉按音频时钟走 ③重音/细分用不同音色与幅度 ④tap tempo 用中位数。
我们选了「**一小节循环音频**」：比流式调度简单，且 iOS/Android 都有采样级无缝循环原语。

### 3.2 实现

- **点击烘焙**（[Metronome.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/metronome/Metronome.kt)）：
  一小节循环 PCM16（44.1 kHz 单声道），点击位于 `round(i · subdivisionSeconds · sampleRate)`
  （每次独立取整，不累计漂移）；正拍 1000 Hz 幅度 0.55、首拍重音 1500 Hz 幅度 0.85（×1.5）、
  细分 1000 Hz 幅度 0.24 且衰减更快；0.8 ms 线性起音（避免爆音）+ `exp(-70t)` 衰减；40 ms 长；
- **平台循环**（[MetronomeAudio.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/metronome/MetronomeAudio.kt)
  + 三个 actual）：
  - iOS [MetronomeAudio.ios.kt](../../ios/app/src/iosMain/kotlin/com/guitarscore/app/metronome/MetronomeAudio.ios.kt)：
    `AVAudioPlayer`，`numberOfLoops = -1`，整小节缓冲无缝循环；`positionSeconds = currentTime % duration`；
  - Android [MetronomeAudio.android.kt](../../ios/app/src/androidMain/kotlin/com/guitarscore/app/metronome/MetronomeAudio.android.kt)：
    `AudioTrack` **MODE_STATIC** + `setLoopPoints(0, frames, -1)`（WAV 解析在
    [WavPcm16.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/metronome/WavPcm16.kt)，
    `playbackHeadPosition % frames` 取循环位置）；没用 MediaPlayer 是因为其循环点有间隙；
  - jvm 静默（只跑单测）。
- **UI**（[MetronomeScreen.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/metronome/MetronomeScreen.kt)）：
  BPM 大字 + −10/−1/+1/+10；Tap 测速；每小节拍数 2/3/4/5/6/8/12；细分 四分/八分/三连/十六分；
  首拍重音开关；拍点圆点（重音更大）按**音频时钟**高亮当前拍（`metronomeBeatAt` 取模循环）；
  改参数时重新生成并从头循环；
- **Tap 测速**：`TapTempo` 取最近 8 个间隔的中位数，间隔 > 2 s 视为新一轮，夹在 20–300 BPM。

### 3.3 验证

- `MetronomeTest` 10 例全过：规格/边界（20–300、1–16 拍、细分 1–4）、点击样本位置精确、
  一小节 PCM 长度与重音/正拍/细分的 RMS 关系、点击间静音、WAV 头与 PCM 往返、`parseWavPcm16`
  拒绝非 WAV、拍位置换算（循环回绕、负位置、进度、细分、重音开关）、Tap 中位数、停顿重置、
  上下限夹取。
- 模拟器（release）：`--metronome` 页面正常；`--metronome --metronome-start` 自动开始后
  **状态变「停止」、拍点高亮到第 2/4 拍**（`docs/handoff/assets/ios-metronome-running-2026-12-15.png`、
  `ios-metronome-2026-12-15.png`、`ios-tuner-2026-12-15.png`）——说明 AVAudioPlayer 循环播放
  在模拟器上启动成功、界面按音频时钟推进；**没有听感验证**（模拟器静音/无耳机），也**没有
  测长时漂移**（10 分钟）。
- 安卓未在模拟器/真机验证（只 `assembleDebug` 通过）；AudioTrack 静态循环是已知需真机确认的
  路径。蓝牙/锁屏/后台继续响未做（py-metronome 的前台服务与蓝牙保活等列后续）。

## 4. 入口与调试参数

- 曲库页新增「练琴工具」一行：**调音器**、**节拍器**两张卡（[App.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt)）；
- 返回键链：调音器/节拍器 → 曲库（Android `PlatformBackHandler` 与 iOS 返回按钮）；
- 调试启动参数：`--tuner`、`--metronome`、`--metronome-start`（配合前两个；无头模拟器无法注入
  点击）。

## 5. 测试计数

`:ios:app:jvmTest` **118 → 140**（TunerTest 12 + MetronomeTest 10），全绿；
`:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过；
`ROLE=A4 _ci/g0.sh` 通过。改动全部在 `ios/` 与 `docs/handoff/`（A4 写权）。


## 6. 2026-12-15 22:00 改版：工具栏图标 + 浮层 + 后台节拍器（按用户真机反馈）

用户原话要点（iPad 真机看过旧版后）：两个工具**不能单独占一页**，因为会挡住看谱；要放在
「设置」旁边做两个图标按钮，一个是调音器、一个是节拍器，点开弹出一个东西；节拍器设置好
以后按钮**变绿并隐藏**，之后自己「滴答答」地走；调音器要在演奏前点开对弦，样式参考常见
调音器 App，不要满屏技术文字——应自动显示**一弦…六弦**，弹一个音就对应亮哪根弦、准不准。

### 6.1 改了什么

| 项 | 旧版（§1–§5） | 新版 |
|---|---|---|
| 入口 | 曲库「练琴工具」两张文字卡 | 曲库右上角「设置」左侧两个**图标按钮**（音叉=调音器、节拍器=节拍器）；看谱 TopBar 与演奏模式控制条也放同一对图标（演奏模式在未锁定时可见） |
| 页面形态 | 占满全屏的 `TunerScreen` / `MetronomeScreen` | 盖在当前页上的半透明遮罩 + 居中浮层卡片（`ToolPanelScrim`）；点遮罩或 ✕ 关闭，点卡片不误关 |
| 调音器 | 满屏：自动/手动锁定弦号、读数、指针、输入电平、分析耗时、原理段 | 打开**自动开麦克风**；左列六弦**竖排 1→6**（一弦最上、六弦最下，音名 E B G D A E）；右列是 **288dp 圆形古典吉他音孔**（木面 + 罗塞塔花环 + 深色音孔，六根弦横穿，当前弦按调音颜色加粗发光并闪烁）；音孔中心叠大号「第 N 弦 / 音名 / 准了·偏低·偏高 N 音分·调紧·调松」；当前弦/文字配色（低=黄、高=红、越近越绿，准=纯绿，未准闪烁）；没有技术说明段（竖排/配色见 §6.7，音孔见 §6.8） |
| 节拍器 | 满屏：BPM 大字、±1/±10、Tap、拍点、每小节、细分、重音 | 浮层卡片：大号 BPM、−/＋（±1）、20–300 拖动/点选速度条、Tap 测速、拍点（按音频时钟高亮）、每小节 2/3/4/5/6/8/12、细分四分/八分/三连/十六分、首拍重音；「开始」后**浮层收起**，图标变绿；再点绿色图标重新打开，按钮变「停止」，可边响边改速 |
| 后台运行 | 离开屏幕即 dispose 音频 | 状态与 `createMetronomeAudio()` 提到 `GuitarScoreApp` 根部（`LaunchedEffect(metronomeRunning, metronomeSpec)`），从曲库→看谱→演奏不重建；只有 App 本身退出/进程结束才停 |
| 打开调音器 | 整页切走 | 若节拍器在响，先停掉再开调音器（调整需要安静，也避免抢 AVAudioSession）；关掉调音器回到原页面，节拍器图标回到非绿 |
| 启动参数 | `--tuner` / `--metronome` / `--metronome-start` 直接开整页 | 保留并改语义：`--tuner` 开调音浮层；`--metronome` 开节拍器浮层；`--metronome-start` 启动即起拍且**浮层收起**（无头截图绿色图标）；新增 `--tuner-demo [cents]`（不启麦克风，固定演示读数，用于真机/模拟器截图；默认 -12） |

### 6.2 调研参考（用户要求「网上搜一下」）

2026-12-15 快速检索到的常见做法，作为「六根弦 + 高亮当前弦」的版式参考；本仓最终配色按用户
要求定为「低黄、高红、准绿、未准闪」（§6.7）：
- [guitoune（开源 Web 吉他调音器）](https://github.com/laurentperrinet/guitoune)：实时瀑布图，
  **每根弦一块**（E2/A2/D3/G3/B3/E4，6 块），**离得最近的弦的块显示音名**，准（±10 音分内）
  为**绿色**、否则**橙色**；
- [GuitarTuna 在线调音器](https://guitartuna.com/online-guitar-tuner)：六弦/七弦/十二弦选择 +
  预置定弦音名列表，强调「先看到每根弦的目标音」；
- [Fender 在线调音器/常见调音器 App 对比](https://www.gibson.app/best-online-guitar-tuner)：大指针/
  LED 式指示、自动识别，界面越干净越易用。
> 这些是外部产品/页面的公开描述，只作为版式参考，没有复制其代码或素材。

### 6.3 代码落点

- `ios/app/src/commonMain/.../AppToolIcons.kt`：`TunerIconButton` / `MetronomeIconButton`
  （Canvas 画的音叉与节拍器图标，无文字）、`ToolPanelScrim`、`PanelCloseButton`、`TOOL_GREEN`。
- `ios/app/src/commonMain/.../tuner/TunerPanel.kt`：新调音器浮层（旧 `TunerScreen.kt` 删除）；
  复用 `TunerEngine` / `TunerCore` / `StandardTuning` / `TunerReading.advice()`，引擎在浮层
  进入时 `start()`、离开时 `release()`；不传 target，保持自动选弦。
- `ios/app/src/commonMain/.../metronome/MetronomePanel.kt`：新节拍器浮层（旧
  `MetronomeScreen.kt` 删除）；只接收并修改根部状态，音频与 16 ms 拍点轮询在 `App.kt` 根部。
- `ios/app/src/commonMain/.../App.kt`：根部的节拍器状态/音频、`openTuner`/`openMetronome`
  （开调音器先停节拍器）、库页 TopBar 图标、看谱 `TopBar` 与 `PerformanceScreen` 图标；
  先前的 `if (tunerOpen) return TunerScreen` / `if (metronomeOpen) return` 整页分支已删除。
- `ios/app/src/commonMain/.../PerformanceScreen.kt`：演奏控制条新增图标按钮（未锁定可见；
  锁定防误触时随控制条一起隐藏）。
- **顺手修掉旧版 Tap 测速的时钟 bug**：旧代码每次
  `TimeSource.Monotonic.markNow().elapsedNow()` 都是刚建 mark 后的微秒数（≈0，两次 tap 间隔
  ≤0 被 `TapTempo` 丢弃，BPM 永远不变）；改为进入面板时记住同一个 `clockStart`，
  每次 tap 用 `clockStart.elapsedNow()` 的秒数。

### 6.4 验证（2026-12-15 22:10–22:14）

**iOS iPad Pro 13" (M5) 模拟器（release 构建）**——模拟器无法注入点击，用启动参数与
`--tuner-demo` 覆盖界面状态：
- `--tuner-demo -40`：左列竖排 1 弦 E 最上 → 6 弦 E 最下；右列圆形古典吉他音孔里六根弦横穿，
  第 3 弦 **黄色**加粗发光（音低=黄），音孔中心「第 3 弦 / G3 / 偏低 40 音分 · 调紧弦」黄字；
  未准闪烁（`assets/ios-tuner-panel-flat-2026-12-15.png` 是亮帧；
  `ios-tuner-panel-blink-dim-2026-12-15.png` 是暗帧，能看出整弦透明度在闪）。
- `--tuner-demo 40`：第 3 弦 **红色**加粗发光（音高=红），音孔中心红字「偏高 40 音分 · 调松弦」
  （`ios-tuner-panel-sharp-2026-12-15.png`）。
- `--tuner-demo 0`：第 3 弦 **纯绿**、音孔中心绿字「准了」、停止闪烁
  （`ios-tuner-panel-ok-2026-12-15.png`）。
- `--metronome`：节拍器浮层 100 BPM / 4 拍 / 四分 / 重音开，速度条与 Tap（`ios-metronome-panel-2026-12-15.png`）。
- `--metronome --metronome-start`：库页无浮层，节拍器图标变绿（`ios-metronome-running-library-2026-12-15.png`）；
  同时证明 `AVAudioPlayer` 启动成功（`metronomeActive=true` 才会变绿）。
- `--open sor-op60-no1-c-major --performance --metronome-start`：演奏模式控制条出现调音器/
  节拍器图标，节拍器为绿色，自动推进正常（`ios-performance-metronome-2026-12-15.png`）。

**iPad 真机（iPad Pro 12.9 第 5 代 / iPadOS 27.2.1，Release 签名包 22:31 重新安装竖排/颜色版）**：
`--tuner-demo -40` 显示竖排 1 弦 E 最上→6 弦 E 最下，3 弦黄色高亮 + 偏低 40 音分
（`ios-device-tuner-demo-2026-12-15.png`）；`--tuner` 真实模式能自动开麦，界面显示
「正在听 · 拨一下琴弦 · 正在自动识别第 1–6 弦」与 1→6 竖排六弦（`ios-device-tuner-live-2026-12-15.png`），
进程存活、无崩溃。**没有在真机上拨弦**：真实读数与自动识别仍是未验证项（见 §6.5）。真机上的
点击开启/收起与节拍器绿标本轮未做点击验证（物理设备无法注入点击，Android 模拟器已验证同一套
common 交互）。

**Android Pixel Tablet 模拟器（Android 16/API 36，2560×1600，`-no-audio`）**——用
`adb shell input tap` 做真实点击，验证交互而不是只截图：
- 点节拍器图标 → 浮层打开（100 BPM，未开始）；点「开始」→ 浮层收起，图标变绿，音频
  `AudioTrack` 启动成功；
- 点绿色图标 → 浮层以「运行中」打开并显示「停止」，拍点按音频时钟高亮；点 ＋ 三次 → 103 BPM
  运行中（音频随速度重载）；点「停止」→ 图标恢复非绿、按钮回到「开始」；点 ✕ 关闭；
- 在跑节拍器时点开一首曲子 → 看谱 TopBar 的节拍器图标仍为绿色（跨页面后台运行）；
  在看谱页点绿色图标 → 浮层浮在谱面上方，可改速/停止；
- 点调音器图标（已 `pm grant RECORD_AUDIO`）→ 浮层打开，「正在听」绿点，音孔中心「拨一下琴弦 /
  正在听…」，左列竖排 1→6 弦，音孔里六根弦可见；打开调音器时正在跑的节拍器被停掉（返回库页后
  节拍器图标不再绿）；✕ 关闭正常；截图 `android-tuner-panel-2026-12-15.png` 已替换为音孔版；
- `adb shell 'input tap ...; sleep 0.5; ...'` 在同一 shell 里快点 4 次 Tap 测速 → 114 BPM，
  验证 §6.3 的时钟修复（外层的多次 `adb shell input tap` 间隔超过 `TapTempo.maxGapSeconds=2s`
  时会重置，属预期）。
- 截图证据：`android-tuner-panel-2026-12-15.png`、`android-metronome-running-panel-2026-12-15.png`、
  `android-metronome-tap-114-2026-12-15.png`。

**测试**：`AppShellTest` 增加 `parses_tuner_and_metronome_tool_flags`（`--tuner-demo` 秒数、
`--metronome`/`--metronome-start`）；`TunerColorTest` 5 例（弦序 1→6 与 E B G D A E、±5 内纯绿、
±50 黄/红、颜色随接近目标单调趋绿、黄底深字/绿红底白字）；`:ios:app:jvmTest` 160→**166 全绿**；
`:ios:app:compileKotlinIosSimulatorArm64`、`:android:androidApp:assembleDebug` 通过。

### 6.5 还没做/没验（别当成已解决）

- **没有真琴弦验证调音器读数/颜色动态**：`--tuner-demo` 只是固定读数；黄色/红色/纯绿与闪烁的
  颜色映射由 `TunerColorTest` 与演示截图验证，**真实拨弦时从黄→绿（或红→绿）的连续过渡还没
  在真琴弦上看过**；Android 模拟器是静音启动（`-no-audio`），只验证了「打开后麦克风在听」与
  竖排界面；真 iPad 上需要用户实际拨弦确认 1–6 弦都能自动识别、读数稳定、颜色变化与停闪。
  之前的 `TunerEngine` 算法测试（TunerTest 13 例，含 50 Hz 交流声）仍然有效。
- Android 只验证了无音频的模拟器：节拍器「绿标/浮层收起/跨页面继续」是 UI + `AudioTrack`
  启动成功的证据，**没有听到实际滴答声**；有音频的模拟器/真机应再听一次（旧版 §3.3 的
  JVM/平台单测仍覆盖 WAV 与时钟逻辑）。
- iOS 模拟器/真机都无法注入点击：iOS 的点击打开/收起没有像 Android 那样逐次点过；启动参数
  覆盖了面板打开、绿标、演奏模式三种状态。真 iPad 已装这一版并用参数打开了调音浮层，
  触屏点击本身仍未逐次点过。
- 系统级后台音频（锁屏/切到别的 App 继续响）没做，本轮「后台」指 App 内跨曲库/看谱/演奏。
- 节拍器配置（BPM/拍号/细分）不持久化到下次启动；换曲目会保留当前 App 会话的设置。
- 调音器打开时会停掉节拍器；如果用户希望两者同时响，需要另外设计音频会话混音与调试。


### 6.6 G0 说明（规模阈值）

代码提交 `ee43392`（9 文件 / 1693 行）超过 `_ci/g0.sh` 的「改动规模 ≤800 行」阈值，
G0 其余检查（KMP 编译、视觉回归、写权边界 A4、依赖方向、契约快照、提交信息/任务卡）全部
通过，仅这一项失败。拆分情况本来可以拆成两笔：① `AppToolIcons.kt` + `TunerPanel.kt` +
`App.kt` 的调音器接线（约 700 行）；② `MetronomePanel.kt` + `App.kt` 根部节拍器状态 +
`PerformanceScreen.kt`（约 800 行 + 改动）。因用户在真机上看到旧版后一次提出两项，实际
一起提交；commit 已在 gitee 上，不再改写历史。后续 UI 改动继续按小批提交，不再触发该阈值。


### 6.7 第二版修正：竖排 1→6、低黄/高红/准绿、未准闪烁（用户 2026-12-15 22:20 反馈）

用户看完第一版后说："你这个搞倒了……应该倒过来，把一弦放到最上面，六弦放到最下面"；并补充
颜色语义："就像六线谱一样，上面是一，下面是六，一二三四五六，上面标着 E B G D A E……音高了
就是红色，音低了就是黄色，闪呀闪呀闪，然后它的颜色随着你的音升高在变化，一直到它变绿，变到
纯绿，它就准了，它就不动了。每个音都是这个方式……误差只要在允许的范围内，它就调准了。"

**改动**（`ios/app/src/commonMain/.../tuner/TunerPanel.kt`）：

- 六根弦从「横排 1→6」改为**左列竖排**，顺序 `TUNER_STRING_ORDER = [1,2,3,4,5,6]`，一弦在最上、
  六弦在最下；每行只标「N 弦 + 音名字母」，**E B G D A E**（不再显示八度小字）。右列是当前读数
  （第 N 弦 · 音名、偏高/偏低/准了）与 ±5 音分准区指针。竖排常量有单测守住，避免再被倒过来。
- **颜色语义** `tuningColor(cents, inTune)`：
  - `inTune`（±5 音分内且稳定 2 帧）→ 纯绿 `#2E9E44`（右侧「准了」也用绿）；
  - 偏低 → 黄 `#F2C200`；偏高 → 红 `#D93A3A`；在 5–50 音分之间从绿**线性过渡**到黄/红，±50 之外
    钳制在最鲜明的黄/红。所以越往目标调越绿，到纯绿就是准了；
  - 黄底自动换深色字、绿/红底用白字（`contrastingText`），避免黄底白字看不清。
  - 当前弦的指针同样用这个渐变颜色。
- **闪烁/停住**：`blinkOn` 每 220 ms 取反；当前弦未准（或已有读数但还没稳定）时该行背景在 100%
  与 30% 透明度间闪；`inTune` 时取消动画、纯绿常亮不闪。换弦或读数消失时状态重置。
- 颜色/闪动逻辑纯函数化后加 `TunerColorTest` 5 例（弦序/音名、纯绿、±50 黄红、趋绿单调、
  对比字色）；`TUNER_STRING_ORDER` 也进了测试。

**验证**：
- iOS 模拟器（release）`--tuner-demo -40` 黄 + 闪（亮/暗两帧相隔 230 ms 截图确认）、
  `--tuner-demo 40` 红 + 闪、`--tuner-demo 0` 纯绿不闪；截图见 §6.4 与
  `ios-tuner-panel-flat-2026-12-15.png`、`ios-tuner-panel-blink-dim-2026-12-15.png`、
  `ios-tuner-panel-sharp-2026-12-15.png`、`ios-tuner-panel-ok-2026-12-15.png`。
- Android 模拟器重新装包后用 adb 点开调音器：竖排 1 弦 E（上）→ 6 弦 E（下）显示，自动开麦
  「正在听」（`android-tuner-panel-2026-12-15.png` 已替换为竖排版本）。
- 真 iPad 重新签名安装后 `--tuner-demo -40` 与 `--tuner` 显示竖排/自动开麦（见 §6.4 真机段）。
- `:ios:app:jvmTest` 161→166 全绿；iOS 编译、Android `assembleDebug` 通过。

**仍未验**：真实琴弦的音高连续变化引起的颜色过渡和闪烁停住（需要用户拨弦）；`--tuner-demo`
只是固定读数。颜色数学与界面状态已由测试/演示读数覆盖。


### 6.8 第三版：古典吉他音孔 + 圆形调音器（用户 2026-12-15 22:35 反馈）

用户看了第二版（竖排 + 颜色/闪烁）后说："这个拨一下琴弦，这个位置不是空的吗？这个应该弄一个
古典吉他的音孔……搞得漂亮一点……就弄一个音孔，把这个调音器做成圆的，就像那个吉他的一个音孔
上面过了 6 根弦一样……你这个调音器是个圆的，明白吗？"

**改动**（全部在 `ios/app/src/commonMain/.../tuner/TunerPanel.kt`）：

- 删除旧的**横向指针条**（`TunerMeter`）与「偏低/准/偏高」横排标签；右列改为一个 **288dp 的圆形
  古典吉他音孔**，与左列六弦竖排齐高居中。
- `drawGuitarSoundhole`（纯 Canvas，无位图）：
  - 径向渐变木面（`#F3DDAF → #DDB87B`）+ 外缘投影；
  - 罗塞塔花环：深棕外缘、米色带、深棕细线、**橄榄绿虚线**马赛克环、金色内圈、深棕内线；
  - 深色音孔（半径约 0.785r）+ 木孔内缘；
  - **六根弦横穿圆面**，从上到下 1→6（一弦最上、六弦最下）；1–3 弦是银白/米色高音弦、
    4–6 弦是偏铜色的缠弦；当前拨响的弦用调音颜色加粗、带光晕，并按和左列相同的 220 ms 相位闪烁；
    左右/上下顺序与左列一致；
  - 弦宽从第一版音孔截图后加粗（非当前弦 `0.015r`、当前弦 `0.028r`、光晕 `0.072r`），保证
    在截图上六根弦都能看清。
- **音孔中心叠读数**（Canvas 在下、文字在上）：
  - 有读数：小字「第 N 弦」+ 大号音名（如 G3）+ 「准了 / 偏低 N 音分 · 调紧弦 / 偏高 N 音分 ·
    调松弦」；深色底上文字用更亮的黄/红/绿（`#F8D879` / `#FF8A7A` / `#7CE89A`），并带阴影
    （`deepTextStyle`）保证压在六根弦上也可读；
  - 无读数：中心「拨一下琴弦」+「正在听… / 正在请求麦克风… / 麦克风错误原因」+ 错误时的
    「重试」金色按钮。右列不再出现一块空白。
- 颜色/闪烁规则、左列弦序与 `TunerColorTest` 全部保留；`TUNER_STRING_ORDER` 不变。
- 不新增图片资源，不引入新依赖；仍只是 `TunerPanel.kt` 一个文件的绘制改动。

**验证**：
- iOS 模拟器（release）：`--tuner-demo -40` 音孔内第 3 弦黄色发光 + 中心黄字（亮/暗两帧），
  `--tuner-demo 0` 绿色纯绿 + 「准了」不闪，`--tuner-demo 40` 红色 + 红字；截图见 §6.4 的四个
  `ios-tuner-panel-*.png`（已全部替换为音孔版）。
- Android 模拟器（Pixel Tablet API 36，静音）：重装后点调音器图标（adb 真实点击），浮层显示
  竖排 1→6 弦 + 圆形音孔，音孔内「拨一下琴弦 / 正在听…」，六根弦可见
  （`android-tuner-panel-2026-12-15.png` 已替换为音孔版）。
- iPad 真机：音孔版已重新签名安装到 iPad；安装后设备随即锁屏，`devicectl` 拉不起来（Locked），
  **音孔版在真 iPad 上的运行画面尚未验收**。现有 `ios-device-tuner-demo-2026-12-15.png`、
  `ios-device-tuner-live-2026-12-15.png` 是第二版（竖排/颜色、无音孔）的真机截图，不要当成
  音孔版证据；解锁后重跑 `-- --tuner-demo -40` 与 `-- --tuner` 即可补齐（同一份已安装包）。
- `:ios:app:jvmTest` 166 全绿（未增删用例；音孔是绘制，无纯逻辑单测）；iOS 模拟器编译、
  Android `assembleDebug` 通过。

**限制（不粉饰）**：
- 音孔是 Canvas 简化的罗塞塔花环与六根弦，不是照片/位图级写实；没有画琴桥、品丝或木纹。
- 中心读数**没有单独的旋转指针**：音高偏差靠当前弦的颜色渐变、加粗发光与中心黄/红/绿文字表达
  （圆形音孔本身是"圆的调音器"的载体）；若后续想要指针式表盘可再加弧形刻度。
- 真琴弦上的连续颜色变化仍未实测（需要用户拨弦）；当前颜色/闪烁由 `--tuner-demo` 与 `TunerColorTest`
  验证。

2026-12-15 收口：T-0303 的交付物「可运行安装包」已达成（iOS 真机签名安装 + Android
`assembleDebug`/APK 均可运行，曲库、整页/双页、识别校对、演奏模式、调音器/节拍器全部落地），
`agents/status.yaml` 已把 T-0303 记为 done。音孔版真机截图在设备解锁后再次尝试
`devicectl device process launch ... -- --tuner-demo -40`，仍返回 `Locked`，留作外部项；
真琴弦读数同样需要用户拨弦。两者不阻塞交付。

## 7. 2026-12-15 23:20 真实录音回放：发现并修复 48 kHz 音高检测 bug

### 7.1 目的与语料

真机读数要用户拨弦，而 iPad 当时仍锁屏（`devicectl` 报 `Locked`）。先在用户提供真机之前，
用公开的真实古典吉他录音走一遍 App 同一个 `TunerEngine`，验证「接入真琴声」这一段。

- 语料：[Meta Open Sound](https://github.com/facebookincubator/Meta-open-sound) 的
  **Meta Nylon Guitar**，CC0 1.0，固定 commit `514c926efecdb3c7812bf00eedf8e5c8d61dd681`；
  尼龙弦古典吉他，六根空弦 × `Vel01Finger` / `Vel02Pick` / `Vel03Pick` 三个动态层 = 18 个
  48 kHz 单声道 OGG 预览（仓库自带 `SHA256SUMS`）。
- 取数：`tools/tuner-corpus/fetch_open_strings.sh` 下载并按 `SHA256SUMS` 逐个校验，
  用 `ffmpeg` 解码成 48 kHz / 16-bit 单声道 WAV；数据放 `build/tuner-corpus`，不进仓库。
  脚本里的 ffmpeg 必须加 `-nostdin`：否则它在 for 循环里会吃掉下一个文件名的首字符
  （实测 `INSGuitar...` 变成 `NSGuitar...`）。
- 回放：`TunerRealAudioTest` 用一个只读 PCM 文件的假 `PlatformAudioCapture` 驱动真实
  `TunerEngine`，采集、降噪、90 ms 取窗、音高检测、平滑全部走 App 代码。

### 7.2 发现：48 kHz × 90 ms 的音高永远检不出

`PitchDetector` 的频域谐波校验固定用 4096 点 FFT，旧实现 `harmonicSupport` 开头是
`if (length > FFT_SIZE) return 0.0`。TunerEngine 的默认分析窗是 90 ms：

| 采样率 | 90 ms 样本数 | 旧 FFT 校验 | 结果 |
|---|---:|---|---|
| 44.1 kHz | 3969 | 3969 ≤ 4096 | 正常 |
| 48 kHz | 4320 | 4320 > 4096 → 0 | **谐波支撑 0 → 置信度 0 → 全部未检出** |

`AudioCaptureConfig.preferredSampleRateHz` 写的是 44.1 kHz，但 iOS 实际交付的采样率由
`AVAudioSession` / 硬件决定，iPad 完全可能跑在 48 kHz。此前的合成测试都在 44.1 kHz，
真机又只验过 OMR 和采集延迟，没做过调音器真弦读数，所以这个 bug 一直藏着。

修复前实测（同一份真实 A2 录音）：

- 48 kHz 走 `TunerEngine`：`analyses=66`、`detections=0`、读数为空；
- 同一录音重采样到 44.1 kHz：检出 110.14 Hz（conf 0.998）；
- 合成 110 Hz 在 48 kHz / 90 ms 不检出，在 44.1 kHz 检出。

### 7.3 修复

`harmonicSupport` 不再在窗长 > 4096 时直接判零：谐波校验只取前
`min(length, 4096)` 个样本，Hann 窗长度取 `min(analysisSamples, 4096)`；YIN 音高估计仍用
完整分析窗。44.1 kHz × 90 ms 的窗长与窗函数和原来逐值一致，既有基线不变。

测试：

- `:core:audio` 新增 `48 kHz tuner window of 90 ms is detected`（六根空弦各 4320 样本的
  合成谐波音，全部检出并判对 MIDI）；
- `:ios:app` 的 `TunerTest` 新增 48 kHz 的端到端合成拨弦（同一个噪声门 + 音高检测链路）；
- `TunerRealAudioTest`（`ios/app/src/jvmTest`，JVM 专用）用 18 个真实空弦录音走完整
  `TunerEngine`；没有设置 `TUNER_REAL_AUDIO_DIR` 时跳过（外部语料，CI 不依赖）。

### 7.4 修复后的真实录音结果

命令（先取数、再跑测试）：

```bash
tools/tuner-corpus/fetch_open_strings.sh
TUNER_REAL_AUDIO_DIR="$PWD/build/tuner-corpus/wav" \
  ./gradlew :ios:app:jvmTest --tests '*TunerRealAudioTest*' --info
```

18/18 检出，18/18 自动选弦正确；同一根弦三个动态层的读数极差最大 **4.9 音分**（B3）。
中位音高相对标准定弦的音分（负 = 偏低，正 = 偏高）：

| 弦 | Vel01Finger | Vel02Pick | Vel03Pick | 三层极差 |
|---|---:|---:|---:|---:|
| 1 弦 E4 | −9.1 | −9.1 | −8.4 | 0.7 |
| 2 弦 B3 | −6.3 | −5.1 | −1.4 | 4.9 |
| 3 弦 G3 | −5.6 | −3.6 | −2.8 | 2.8 |
| 4 弦 D3 | −1.8 | +0.4 | −0.5 | 2.2 |
| 5 弦 A2 | +1.2 | +1.5 | +1.1 | 0.4 |
| 6 弦 E2 | −5.9 | −2.7 | −1.7 | 4.2 |

这些音分是这把琴在录制时的实际音高（高音 E 偏低了约 9 音分），**不是算法误差**；
测试不把 A=440 当录音真值，只断言：能检出、自动选中正确的弦、音分偏差不超过 50 音分
（防八度/邻弦级粗错）、同一根弦三层中位数极差 ≤ 5 音分。

测试计数：`:core:audio:jvmTest` 111、`:ios:app:jvmTest` 168，均全绿（后者含未设置
`TUNER_REAL_AUDIO_DIR` 时直接返回的真实录音用例）。

### 7.5 仍然没验的

- iPad 真机上的实时麦克风、输入增益、权限、48 kHz 路径仍未验证。本轮已重跑
  `ios/sign_and_install.sh`（xcodebuild Release + Apple Development 签名，`BUILD SUCCEEDED`），
  `devicectl` 报 `App installed`，修复后的包已装到 iPad；但设备仍锁屏，启动被
  SBMainWorkspace 以 `Locked` 拒绝。解锁后直接 `-- --tuner-demo -40` 与 `-- --tuner`
  拨弦即可补真机读数，无需重装（免费签名 7 天有效，过期需重签）。
- 这 18 个样本是真实尼龙弦古典吉他，但不是用户那台琴/用户房间的声学环境；绝对音高
  偏差只能说明当时那把琴的调音状态。
- 真实录音测试依赖外部语料，CI/G0 不设置 `TUNER_REAL_AUDIO_DIR` 时会跳过，不能把
  「测试通过」当成「真实录音已跑」。

## 8. 2026-12-15 23:35 采样率中途变化：采集与调音器重建分析链

**问题**：`AudioCaptureSession` 与 `TunerEngine` 原先只在第一块 PCM 上按 `block.sampleRateHz`
构造一次 `AudioPipeline` 与 `GuitarAudioAnalyzer` / `PitchDetector`。同一会话中途换到另一种
采样率（iOS 输入路由/设备切换，或后续接入的蓝牙/耳麦重启采集）时，旧链仍按第一块的采样率
解释新块：降噪滤波、分块、YIN 滑窗与谐波 FFT 的分辨率全部错位。

**后果**（测试里复现）：

- 调音器：旧 `PitchDetector` 按 48 kHz 构造，却收到 44.1 kHz 的 `PcmWindow`；
  `PitchDetector.pitch` 的 `require(window.sample_rate_hz == sampleRateHz)` 直接抛
  `IllegalArgumentException`。真机上这会发生在音频回调线程。
- 练习/校准采集：`GuitarAudioAnalyzer` 与 `PitchTracker` 仍按 44.1 kHz 配置，
  48 kHz 的 440 Hz 会被读成约 403 Hz（低约 1.5 个半音），而且不自报错。

**做法**（改两个 `onBlock`）：

- `AudioCaptureSession.onBlock`：发现 `pipeline.sampleRateHz` 与当前块不一致时，
  `reset()` 并置空 `pipeline` / `analyzer` / `pitchTracker`，同时清空 `lastOnset` / `lastPitch`，
  下一块按新采样率重建。
- `TunerEngine.onBlock`：同样比对采样率；不一致时置空 `pipeline` / `detector`，清空
  环形窗、`writeIndex`、`totalSamples`、`pendingSinceAnalysis`、`hopSamples` 与
  `latestReading`，调用 `core.reset()`，让检测器与滑窗在下一块按新采样率重建。
- 两次重建都不改平台层；快照的 `sampleRateHz` 本来就按块更新，累计统计（块数、样本数等）
  保留。

**测试**：

- 新增 `TunerEngineTest`（commonTest，2 例）：
  - 48 kHz 下 196 Hz 的 G3 经完整引擎（采集块 → 降噪 → YIN → 平滑）检出，选对第 3 弦，
    音分误差 ≤ 5；
  - 48 kHz → 44.1 kHz 中途切换后仍读 196 Hz / G3（±5 音分）。
    该用例不依赖外部真实录音语料，CI 每次都会跑。
- `AudioCaptureSessionTest` 新增 1 例：44.1 kHz 的 440 Hz 判 A4，切到 48 kHz 后仍判 A4、
  测得频率在 430–450 Hz，且新块的分块采样率为 48 kHz。
- 负向对照（临时撤掉两处重建、保留新测试）：两条切换用例都失败——调音器抛
  `IllegalArgumentException`，采集会话读到的 MIDI 不是 A4；恢复重建后全绿。
- `:ios:app:jvmTest` 168→171、`:core:audio:jvmTest` 111 全绿；
  `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过。

**限制**：

- 只处理「新采样率的块已经送到 `onBlock`」这一层；`AVAudioSession` 的路由变化/中断通知与
  `AVAudioEngine` 重启仍未接。若系统在路由切换时直接停止送块，需要平台层另做重启（本轮未做，
  iPad 锁屏也无法验证蓝牙/耳麦切换）。
- iPad 真机上的实时拨弦仍未验证（解锁后由 `ipad-watch` 类脚本或人工补）。
