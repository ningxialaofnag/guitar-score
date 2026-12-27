# PCM 采集封装与降噪（T-0501）

> **2026-12-15 更新**：iOS 采集已从 `AVAudioEngine` 的 `installTapOnBus` 换成
> `inputNode → AVAudioSinkNode`（tap 的 bufferSize 只支持 [100, 400] ms，真机实测 4800 帧 /
> 104.6 ms）。iPadOS 27.2.1 真机实测：48 kHz、每块 **256 帧**、采集→回调 **7.8 ms**
> （最小 7.7 / 最大 7.9，6817 块），N-14 的采集 20 ms 预算达标。详见
> `docs/handoff/device-signing.md` §9–§10。下文 §0/§1/§5 里「512 帧 tap」「真机未验证」
> 是 2026-12-14 的历史记录。

> 角色 A5（听音校准）+ A4（iOS 装配）。落盘时间：2026-12-14。
> 目标机（iPad 真机）没有；本报告把「JVM 上真跑过的数字」「iOS 模拟器能验证到哪一步」
> 「只有真机才能验证的部分」分开写，不把结构估计冒充成声学实测。

## 0. 一句话结论

采集接入层**已落地**：平台只交交错 Float PCM，公共管线统一做声道下混、直流/低频去除、
零延迟自适应降噪、固定 512 帧分块，并带电平/噪声底/DSP 耗时快照。iOS 用
`AVAudioEngine` + 512 帧 tap，JVM 用 `TargetDataLine`（开发机自检用）；iPad 外壳新增
「听音自检」页（`--audio-check` / `--audio-check-start`）与麦克风用途说明。

**但「实时链路 N-14」仍未验收**：真机声学延迟没有仪器测；无头 iOS 模拟器没有可用的
麦克风输入，`AVAudioEngine` 会卡在 CoreAudio RPC 上直到系统 abort，所以模拟器路径
**显式拒绝**并显示错误，不闪退。真机采集路径（权限、AVAudioSession、tap）只做了编译，
没有在 iPad 上跑过。这些都在 §5 明说。

## 1. 分层与文件

```
平台侧（只做麦克风缓冲 → Float）
  ios/app/src/iosMain/.../audio/AudioCapture.ios.kt   AVAudioEngine inputNode → AVAudioSinkNode
  ios/app/src/jvmMain/.../audio/AudioCapture.jvm.kt   TargetDataLine（开发机自检）
        ↓ CapturedPcmBlock（交错 Float + 采样率 + 声道 + 时间戳 + 丢样本数）
公共接入层（core/audio，零平台依赖）
  Pcm.kt                AudioCaptureConfig / CapturedPcmBlock / 声道下混 / PCM16 解码
  Filters.kt            DC 阻断 + RBJ 55 Hz 二阶高通
  NoiseSuppressor.kt    自适应扩展器（soft noise gate），零算法延迟
  PcmChunker.kt         固定帧长分块 + 时间戳 + 电平表
  AudioPipeline.kt      以上三步串成 accept(block) → PipelineOutput
应用层
  ios/app/src/commonMain/.../audio/AudioCapture.kt  PlatformAudioCapture 接口 + AudioCaptureSession 快照
  ios/app/src/commonMain/.../App.kt                「听音自检」页
```

**为什么平台侧不自己做降噪**：三端各写一套降噪，T-0502 的起音阈值就要各调各的，
最后无法比较；把 DSP 放进 `core/audio` 后，iPad/安卓/鸿蒙只负责搬 PCM。

## 2. 参数与算法

| 项 | 值 | 理由 |
|---|---|---|
| 目标采样率 | 44.1 kHz | 吉他最高泛音远低于 Nyquist；三端统一 |
| 分块 | **512 帧**（44.1 kHz 下 11.6 ms） | 小于 20 ms 采集预算，给调度留余量 |
| 声道 | 平台原样上报，公共层下混单声道 | 吉他单麦克风；双声道取平均 |
| 高通 | 55 Hz，二阶 Butterworth（Q=0.707） | 低音 E2=82.4 Hz，55 Hz 只切隆隆声/直流 |
| 降噪 | 自适应扩展器，阈值 = 3×噪声底（下限 -54 dBFS） | 只压间歇噪声，零延迟，不抹拨弦瞬态 |
| 噪声底 | 最近 128 块 RMS 的 **20 分位**，快升慢降 | 偶发极静块不把门限打到底；长音不把门永久顶开 |
| 增益 | 0.05…1；attack 1 ms / release 80 ms | 起音 1 ms 内开门；释放避免音尾被切 |
| 算法延迟 | **0 样本** | 不做 STFT；起音/音高链路不再额外等 5–23 ms |

### 2.1 为什么不是谱减法

- STFT 512/1024 点 + 50% 重叠的固有延迟会吃掉 N-14 的 20 ms 采集预算；
- 谱减的预振铃会把拨弦起音抹圆，而 T-0502 的谱通量最依赖起音；
- 扩展器只有一个可显示的参数（噪声底），用户能理解「门限 -45 dBFS」；
  谱减的过减因子/平滑窗口对用户不可见。

代价：它压不掉**与琴声同时存在**的宽带噪声。需要更强降噪时，另加「离线报告模式」
的谱减，不放在实时链路。自检页把这句话直接写给用户看。

## 3. 平台实现

### 3.1 iOS

- `AVAudioSession`：`playAndRecord` + `measurement`（关系统 AGC/降噪），
  优先 44.1 kHz、`preferredIOBufferDuration=5 ms`；实际值以 `IOBufferDuration` 与
  `inputFormatForBus(0)` 为准。
- `AVAudioEngine.inputNode.installTapOnBus(bus=0, bufferSize=512, format=输入格式)`；
  输入格式常见 48 kHz，**分块时长仍 512 帧**，采样率如实上报，下游按
  `sample_rate_hz` 换算，不写死 44.1 kHz。
- 时间戳用「已交付样本数 / 采样率」，块与块连续；不按墙钟，避免缓冲抖动导致
  起音时刻忽长忽短。丢样本数由平台回调填入，公共层单独统计。
- 权限：`AVAudioSession.requestRecordPermission`，异步结果回主线程再起引擎；
  `Info.plist` 已加 `NSMicrophoneUsageDescription`。
- 结构性延迟估计 = `IOBufferDuration + inputNode.presentationLatency + 2 ms`，
  界面标成「结构估计」，不是声学往返实测。

### 3.2 JVM（开发机自检）

`TargetDataLine` 44.1 kHz / 16-bit / 单声道，读 512 帧一块，`PcmNormalizer.decodePcm16Le`
转 Float。它不是产品目标，也不承诺低延迟；只用于开发机/后续桌面调试。

### 3.3 模拟器限制（重要）

无头 iOS 26.5 模拟器上实测：`AVAudioSession.setCategory`/`setActive` 都返回成功，
`inputAvailable` 与 `availableInputs` 也非空，但 `AVAudioEngine()` 初始化时
`AVAudioIONodeImpl` 报 `error -10879`，约 9 秒后 CoreAudio RPC 超时并 **abort 整个进程**。
这不是可捕获异常，所以 T-0501 在创建引擎前显式判断 `SIMULATOR_DEVICE_NAME`/
`SIMULATOR_UDID`，模拟器上直接走错误状态：

> iOS 模拟器没有可用的实时麦克风输入；请用真机验收采集。核心降噪/分块已由 JVM 测试覆盖。

代价：模拟器不能演示实时电平；收益：不闪退、不把系统卡死。真机不受这个分支影响。

## 4. 验证

### 4.1 单元测试

`core/audio` **18 个测试全绿**（`./gradlew :core:audio:jvmTest`）：

| 测试类 | 覆盖 |
|---|---|
| `PcmNormalizerTest` | 立体声下混、NaN/Inf/限幅、PCM16 小端全幅与奇数字节 |
| `PcmChunkerTest` | 任意块长切 512、时间戳/序号、一次 push 多块、reset |
| `NoiseSuppressorTest` | 20 Hz 被压、440 Hz 通过、直流阻断、白噪声衰减、拨弦开门、确定性、bypass |
| `LevelMeterTest` | 静音 -120 dBFS、满幅 0 dBFS |
| `AudioPipelineTest` | 交错立体声 → 单声道分块、静音块、按样本数而非墙钟计时 |
| `AudioPipelineBudgetTest` | 2000 块 512 帧，平均 **0.010 ms/块**（预算 20 ms） |

关键数字（本机 macOS arm64 + JDK 21）：

- 白噪声（RMS 0.00574）经 2 秒自适应后输出 RMS 0.000674，**衰减 18.6 dB**；
- 44.1 kHz 下 512 帧 DSP 平均 **0.010 ms/块**，远低于 20 ms 采集预算；
- 20 Hz 正弦被高通压到 RMS < 0.3（0.8 输入），440 Hz 保留 > 0.55。

`ios/app` **67 个测试全绿**（新增 8 个：`AudioCaptureSessionTest` 7 + 启动参数 1），
覆盖 STARTING→RUNNING、立体声帧数、平台错误、start 返回 false、stop、空块、丢样本。

### 4.2 模拟器

- 构建：`:ios:app:linkDebugFrameworkIosSimulatorArm64` 通过；
- 自检页启动参数 `--audio-check` 截图正常（`assets/audio-check-idle.png`）；
- `--audio-check-start` 在模拟器上进入错误态并显示原因（`assets/audio-check-error.png`），
  进程不崩、不卡死；
- **没有实时麦克风电平截图**：模拟器无输入（见 §3.3）。

![听音自检：未开始](assets/audio-check-idle.png)
*`--audio-check`：采样率/分块/输入电平/结构延迟都在同一页，未开始时为 `—`*

![听音自检：模拟器无输入](assets/audio-check-error.png)
*`--audio-check-start`：模拟器无麦克风，页面明确报错并给「重试」，进程没有 abort*

## 5. 缺口（不许省略）

1. ~~**真机采集未验证**~~ → 2026-12-15 已在 iPadOS 27.2.1 真机跑通（见
   `docs/handoff/device-signing.md` §9–§10）；iOS 采集改用 `AVAudioSinkNode` 后每块
   256 帧、丢样本 0。
2. ~~**声学延迟未测**~~ → 「输入时间戳 → 回调」真机实测平均 **7.8 ms**（7.7–7.9），
   N-14 采集 20 ms 预算按此口径达标；**声学回环（扬声器→麦克风）、回放与蓝牙延迟仍未测**，
   T-0007 仍 doing。新 sink 路径还需要一次真实琴声输入确认起音/音高。
3. **安卓/鸿蒙平台实现未接**：接口与公共管线已就绪，但 `AudioRecord`/Oboe 与
   `@ohos.multimedia.audio` 的实际类还没写（属 T-0601 及后续）。
4. **降噪只压间歇噪声**：不压与琴声同时存在的宽带噪声；没有谱减/离线报告模式。
5. **模拟器分支是产品代码**：真机不受影响，但意味着「模拟器上跑实时听音」永远不可用；
   以后若 Simulator 支持音频输入，可去掉这个分支并重测。

## 6. 下一步

- **T-0502 起音检测**：直接消费 `AudioCaptureSession.setChunkListener` 的 512 帧
  `PcmChunk`；谱通量 + 自适应阈值，预算 ≤60 ms/块。
- **T-0007 / ADR-005**：真机上用「拍手/拨弦 + 录音回环」测一次采集到回调的延迟，
  把 §3.1 的结构估计换成实测，再决定 ADR-005 是否从「提议」转「已接受」。
