# 音高检测（T-0503）

> 角色 A5（听音校准）。落盘时间：2026-12-14。
> 结论先行：**概率 YIN + 频域谐波校验已落地**，`AudioAnalyzer` 接口由 `GuitarAudioAnalyzer`
> 完整闭合。六根空弦在合成信号上全部判对，音分偏差 < 0.5，单窗最慢 **1.0 ms**（预算 120 ms）。
> 真实尼龙弦录音的置信度标定**没有做**，留给 T-0508。

## 0. 一句话结论

`core/audio/PitchDetector` 在 70 ms（3087 样本 @44.1 kHz）窗上算**累积均值归一化差函数
（CMNDF，即 YIN 的 `d'`）**，合并谐波等价的谷、对剩下的候选做「高斯权重 × 音高先验」的
后验分布，再在最佳滞后上做抛物线插值拿到亚样本精度；最后**用一次 4096 点 FFT 校验谐波能量
占比**，挡掉「两个音被合成一个幽灵音」的虚报。`PitchTracker` 把起音事件变成取窗（起音后
等 30 ms、取 70 ms），`AudioCaptureSession` 已把它接进采集线程，自检页显示最近音高/音分/置信度。

## 1. 为什么这样设计

### 1.1 为什么是 YIN 而不是 CREPE / Basic Pitch

方案 §11 定的端上路线是概率 YIN：三端要编同一份纯 Kotlin，ONNX 推理要处理模型分发、
量化、NEON delegate 三套问题，W5 的时间不够。CREPE 留云端（`AudioAnalyzer` 的算法字段
就是为这种可替换留的：`algorithm = "probabilistic_yin/1.0"`，换算法只换字符串）。

### 1.2 为什么必须合并谐波等价的谷

纯周期信号在每个周期倍数上都有几乎同样深的谷。若把所有谷都当候选，概率被摊到 τ、2τ、3τ 上，
**一个干净的音也只得到 1/3 的后验**。所以从最小滞后开始扫描：只要存在 `τ/k`（k=2..8，容差 3%）
的谷不比它浅，就丢掉 `τ`。这等价于 YIN 原文「取第一个过阈的谷」，但用相对比较实现，
不需要调绝对阈值。实测 220 Hz 纯音因此判 A3(57)，不会被拉到 A2(45)。

### 1.3 为什么还要一道频域校验（本卡最重要的发现）

两个相差 Δf 的音（如 500 Hz + 530 Hz）在时域上是「载波 f̄ ≈516 Hz 被 30 Hz 包络调制」。
一个载波周期（1.9 ms）内波形几乎复现，于是 **CMNDF 在 τ≈85 处很小**，YIN 给出
`516 Hz / 置信度 0.95` 的**虚报**——频谱里根本没有 516 Hz 这份能量。

纯 pYIN 靠 HMM 的时间约束兜这种情况，单窗口没有时间上下文。所以在同一窗上再做一次
4096 点 FFT，算「落在 `k·f0`（±1 bin）上的能量占全窗能量的比例」当折扣因子：

| 输入 | 谐波能量占比 | 结果 |
|---|---|---|
| 真实拨弦（6 根空弦，带底噪） | 0.455–0.497 | 置信度 ≥ 0.99，判对 |
| 纯正弦 440 Hz | 0.496 | 置信度 0.9999 |
| 500 Hz + 530 Hz（半音碰撞） | 0.220 | **置信度 0.0，不判** |
| E2 + F#4（非谐波双音） | — | 置信度 0.47，不判 |

数值上要知道的坑：**单个纯音的「峰值能量 / 全窗能量」上限只有约 0.50**，因为 Hann 主瓣的
能量有一半落在峰值 bin 之外。所以阈值不是想当然的 0.3…0.6，而是 **0.25…0.40**。

## 2. 参数

| 项 | 值 | 理由 |
|---|---|---|
| 采样率 | 44.1 kHz（以块上报为准） | 与采集层一致 |
| 分析窗 | **0.07 s = 3087 样本** | E2 周期 12.1 ms；扣掉最大滞后 588 样本后积分长度 2499（=4.2 个 E2 周期），YIN 要 3 个周期才稳 |
| 搜索范围 | 75–1200 Hz | 最低空弦 E2=82.4，留降弦余量；上限覆盖 20 品 C6=1046.5 |
| 积分长度 | 固定 `W = N − τmax` | 所有滞后吃同样多的样本才公平；按 `N−τ` 逐滞后缩短会让大滞后偏乐观 |
| 谐波合并 | k=2..8，容差 3% | 3% ≈ 半个半音，够容非谐性，又不会误合并半音 |
| 概率峰宽 σ | 0.05 | 差函数差 0.05 量级的两个候选应分摊概率质量 |
| 音高先验 | 对数正态，中心 293 Hz，八度宽 1.5 | 古典吉他音域 82…1047 的几何中点；宽度调大就少用先验纠偏 |
| 谐波校验 | 4096 点 FFT，±1 bin，最多 10 次谐波 | 10.8 Hz/bin，够分辨 82 Hz 的前两次谐波 |
| 检出阈值 | confidence ≥ 0.6 | 与 F-10 的「<0.6 不计入正确率」同一条线 |
| 起音后等待 | **30 ms** | 出音头是宽带的，直接在上面做 YIN 会得到又低又抖的频点 |
| 跟踪缓冲 | 0.5 s，最多排队 8 条起音 | 轮指一秒十来个音也不丢窗 |

## 3. 契约对应

`contracts/idl/AudioAnalyzer.kt` 的 `pitch()` 后置条件逐条对应：

- `detected == false` ⇒ 三个音高字段 `null` 且 `confidence < 0.6`：`notDetected()` 统一走
  `NOT_DETECTED_CONFIDENCE_CAP = 0.59`（夹到 0.59 而不是 0.6，避开浮点边界）。
- `detected == true` ⇒ `midi_pitch in 0..127`、`frequency_hz`、`cents_offset` 非空：由
  `midiFloat.roundToInt()` 保证，越界当未检出。
- `time_seconds` 回显窗口起始时间，不做时基换算：**窗口长于分析窗时只分析前段**，
  这样回显的时间与所分析的音频一致（只分析尾段会让两者对不上）。
- 幂等：无随机源、无时间戳，`analysis is deterministic` 逐字段断言。
- 预算 ≤120 ms：`pitch stays within the 120 ms budget` 断言最慢单窗。
- 静音/噪声/复音歧义必须低置信度：静音与白噪声各一条测试，半音碰撞与非谐波双音各一条。

`AudioAnalyzer` 接口由 `core/audio/GuitarAudioAnalyzer` 闭合（T-0502 时只落了 `onset`），
`createTracker()` 顺手给出起音驱动的取窗器。

## 4. 验证

`core/audio` 由 28 个测试增至 **51 个**（新增 `PitchDetectorTest` 15、`PitchTrackerTest` 8）：

| 测试 | 覆盖 |
|---|---|
| `A4 sine is midi 69 within 5 cents` | 440.019 Hz、+0.07 音分、置信 0.99996 |
| `all six open strings of standard tuning are detected` | 82.41…329.63 Hz 全部判对，音分偏差 ≤0.07 |
| `a plucked-string-like decaying harmonic tone keeps the fundamental` | 基频 + 6 次谐波 + 衰减 → E2 |
| `octave harmonics collapse so a 220 Hz tone is not reported an octave lower` | 谐波合并生效 |
| `silence is not detected with null pitch fields` | 全 null、置信 < 0.6 |
| `white noise never gets a confident pitch` | 20 个随机窗，0 个 ≥0.6 |
| `two tones a semitone apart are not collapsed into a ghost pitch` | 500+530 → 不判（ghost 被挡） |
| `a non-harmonic dyad does not get a confident single pitch` | E2+F#4 → 置信 0.47 |
| `analysis is deterministic` | 两次逐字段相等 |
| `a window longer than the analysis span only uses its head` | 长窗与 `time_seconds` 回显一致 |
| `too short a window is refused instead of guessed` | 200 样本 → 不判 |
| `pitch stays within the 120 ms budget` | 最慢 1.02 ms/窗 |
| `low notes get lower confidence when the window is too short for three periods` | 周期数因子生效 |
| `sample rate mismatch is rejected` | 抛 `IllegalArgumentException` |
| 取窗 8 条 | 一音一结果、起点=起音+30 ms、窗未满不分析、过期窗丢弃计数、排队上限、reset、采样率校验 |

`ios/app` 由 68 个测试增至 **70 个**：`pitch is analysed after each onset and published in the
snapshot`（440 Hz → snapshot 里 MIDI 69、窗起点 0.146 s、音分 ≤5）、`silence never publishes a pitch`。

本机数字（macOS arm64 + JDK 21，纯 Kotlin，无 SIMD）：

- 单窗最慢 **1.02 ms**（20 次重复取最慢；预算 120 ms，未做平均值打表）；
- 六根空弦：40/45/50/55/59/64 全对，音分 −0.02…+0.07；
- 440 Hz：`440.019 Hz`，+0.07 音分；
- 20 个白噪声窗：0 个高置信；500+530 双音：置信 0.0。

## 5. 明确没做的

1. **没有真实尼龙弦/iPad 录音**：所有阈值、置信度、谐波占比区间都只在合成信号上标定。
   真实拨弦的谐波更丰富、箱体共振、右手位置都会改变谐波占比；**T-0508 必须用 iPad 录音重标**，
   重点看「真实音符会不会因为谐波占比 < 0.25 被误判为未检出」。
2. **没有 HMM**：pYIN 原文的 Viterbi 平滑要连续多帧，这里是单窗独立判定。时间连续性交给
   T-0504 的增量对齐。因此**孤立的八度误判仍可能发生**：真正低八度且缺失基频的信号可能被判高八度。
3. **复音只承诺单音基频**：契约本来就这样写。谐波校验能挡掉大部分「幽灵音」，但同一根弦上
   的谐波关系（例如 E2 与 B3，B3 正好是 E2 的 3 次谐波）在数学上不可分——这类双音会被判成低音，
   置信度不会下降。调用方（T-0505）应把和弦场景降级为「只判起音」。
4. **音分精度依赖抛物线插值**：没有做相位/自相关插值，±1 音分以内的差异不可信；
   调弦场景够用（人耳可辨 5 音分），做「音准曲线」分析时要说清这一点。
5. **谐波校验阈值与窗长耦合**：频域校验的分子是「峰值 bin 的能量」，窗越短主瓣越宽、
   峰值占比越低。默认 70 ms 窗标定为 0.25…0.40；若改 `analysisSeconds` 必须重标。

## 6. 交接

- 代码：`core/audio/src/commonMain/.../PitchDetector.kt`（概率 YIN + 谐波校验）
- 取窗：`core/audio/src/commonMain/.../PitchTracker.kt`（起音 → 窗 → 结果）
- 接口闭合：`core/audio/src/commonMain/.../GuitarAudioAnalyzer.kt`（`AudioAnalyzer` 全实现）
- 测试：`core/audio/src/commonTest/.../PitchDetectorTest.kt`、`PitchTrackerTest.kt`
- 接入：`ios/app/src/commonMain/.../audio/AudioCapture.kt`（`CaptureSnapshot.lastPitchMidi` 等 6 个字段）
- 自检页：`ios/app/src/commonMain/.../App.kt` 的 `AudioCheckScreen`（音高/频率/音分/置信度/耗时）
- 下一张卡 T-0504：`Calibrator` 消费 `(OnsetEvent, PitchResult)` 序列做节拍网格与增量对齐；
  本卡保证「一条起音最多一条音高结果」，且 `time_seconds` 是窗起点而不是起音时刻，
  对齐时要用起音时刻做时间锚，不要把窗起点当成音的时刻。
