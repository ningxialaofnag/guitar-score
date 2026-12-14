# 起音检测（T-0502）

> 角色 A5（听音校准）。落盘时间：2026-12-14。
> 结论先行：**谱通量 + 自适应阈值 + 能量门已落地**，合成信号上起音时刻误差 0.27 ms，
> 单块处理最慢 0.027 ms（预算 60 ms）。真机噪声环境与真实拨弦的阈值标定**没有做**，
> 留给 T-0508 用黄金集录音验收。

## 0. 一句话结论

`core/audio/OnsetDetector` 接收 `AudioPipeline` 输出的 512 帧 `PcmChunk`，内部以 256 样本
（5.8 ms）为 hop 做 1024 点 STFT，用**归一化谱通量**检测起音，用「中位数 + 5×MAD + 0.08 下限」
自适应定阈，再叠一道**能量上升门**与 **40 ms 最小间隔**。输出契约 `OnsetEvent` 流，带
confidence / strength / frame_index。`AudioCaptureSession` 已把它接进采集线程，自检页显示
起音数、最近起音与检测耗时。

## 1. 为什么是这套组合

单用谱通量在白噪声上会持续误报：4 s、σ=0.005 的白噪声，只靠「中位数 + MAD」阈值触发 **19 次**。
原因是归一化谱通量对**谱形随机变化**也敏感，而白噪声每帧的谱形都在变。加能量门后
（当前窗 RMS > 最近 4 帧均值 ×1.15）同一段噪声 **0 次**，同时 0.01 幅度的弱拨弦仍能检出。
所以实现里四道判据缺一不可：

| 判据 | 作用 | 默认值 |
|---|---|---|
| 归一化谱通量 | 对音量不敏感；弱奏/强奏共用阈值 | 半波整流差分 ÷ 两帧幅度和 |
| 自适应阈值 | 跟随乐器/环境底噪 | 中位数 + 5×MAD，下限 0.08 |
| 能量上升门 | 排除稳态噪声的谱形抖动 | 当前 RMS > 近 4 帧均值 ×1.15 |
| 最小间隔 | 一次拨弦不拆成两条 | 40 ms |

另有 `minRms = 3e-4`（约 -70 dBFS）挡数字静音，以及「至少看过 3 帧历史」的暖机。

## 2. 参数

| 项 | 值 | 理由 |
|---|---|---|
| 采样率 | 44.1 kHz（以块上报为准） | 与采集层一致 |
| STFT 窗 | 1024 样本 = 23.2 ms | 覆盖吉他 E2 的 2 个周期以上，频率分辨率够分基频与低次泛音 |
| 内部分析 hop | **256 样本 = 5.8 ms** | 采集块 512 帧若直接当 hop，起音只能精确到 11.6 ms，T-0504 的 ±8 ms 对齐不够用 |
| 窗函数 | 周期 Hann | 减少频谱泄漏 |
| 谱平滑 | 3 bin 滑动平均 | 压单 bin 噪声，几乎不增加计算 |
| 通量归一化 | `Σ max(0, S[k]-S_prev[k]) / (ΣS + ΣS_prev)` | 与整体增益无关 |
| 阈值历史 | 最近 16 帧（≈93 ms） | 覆盖一个乐句内的底噪变化，又不至于把前一个音当底噪 |
| 起音置信度 | `r/(r+1)`，r = 通量/阈值 | 刚过门限 ≈0.5，清晰拨弦 ≈0.93；不是常数 |
| 时间细化 | hop 内 0.7 ms 短时 RMS 上升沿 | 把 hop 级时间细化到样本级；合成 440 Hz 实测误差 0.27 ms |

**算法延迟**：因果检测，不看向未来。起音落在某个 hop 内，该 hop 结束时的 STFT 帧就会
出现通量尖峰，因此检测延迟 ≤1 个 hop（5.8 ms）+ FFT 处理（实测 0.03 ms），远低于
契约的 60 ms/块。注意这是「检测延迟」，不是「声学往返延迟」——后者仍待 T-0007 真机实测。

## 3. 契约对应

`contracts/idl/AudioAnalyzer.kt` 的 `onset()` 后置条件逐条对应：

- 时间严格升序：同一块内按帧顺序输出，跨块用 `lastOnsetSeconds` 兜底；测试
  `onset times stay inside their chunk and increase` 逐条断言。
- 时间落在本块覆盖范围内：事件时间夹到 `[chunk.start, chunk.end]`。
- 每条带 confidence/strength/frame_index：置信度由通量/阈值比计算，强度是原始归一化通量。
- 静音块返回空列表：`silence produces no onsets` 与 `white noise produces no onsets`。
- 不修改入参：只读 `chunk.samples`。
- 幂等：同输入同参数逐字段相等，`results are deterministic for identical input`。

`pitch()` 不在 T-0502 范围，`AudioAnalyzer` 接口要到 T-0503 才由完整实现类闭合；
现在 `OnsetDetector` 提供同名 `onset(chunk, ctx)`，避免提前实现一个抛异常的方法。

## 4. 验证

`core/audio` 由 18 个测试增至 **28 个**（新增 `OnsetDetectorTest` 10 个），全绿：

| 测试 | 覆盖 |
|---|---|
| `silence produces no onsets` | 2 s 全零 → 0 条 |
| `a 440 Hz burst at 0_5 s is detected within 30 ms` | 时刻误差 0.27 ms，置信 0.926 |
| `white noise produces no onsets` | 3 s、σ=0.005 → 0 条 |
| `a quiet pluck at 0_01 amplitude is still detected` | 归一化通量对弱奏有效 |
| `a pluck inside noise is detected ...` | 0.1 幅度 + 底噪仍能检出 |
| `repeated notes are detected near their true times` | 9 个音、间隔 300 ms，逐条对时 |
| `results are deterministic for identical input` | 两次运行的逐字段相等 |
| `every chunk stays within the 60 ms onset budget` | 最慢 0.027 ms/块，平均 0.021 ms/块 |
| `onset times stay inside their chunk and increase` | 时间范围 + 严格升序 |
| `reset clears history and time base` | reset 后不残留历史 |

`ios/app` 由 67 个测试增至 **68 个**（`onset detector runs on chunks and publishes a snapshot`），
验证采集会话在真实分块路径上把起音写进快照。

本机数字（macOS arm64 + JDK 21）：

- 440 Hz、0.5 s 起音：检出 `t = 0.50027 s`，误差 **0.27 ms**，confidence **0.926**；
- 512 帧一块的检测耗时：最慢 **0.027 ms**，平均 **0.021 ms**（预算 60 ms）；
- 4 s 白噪声（σ=0.005）：**0 条**误报；同段若去掉能量门为 19 条。

## 5. 明确没做的

1. **没有真机/真实拨弦数据**：所有阈值与置信度都只在合成信号上标定。尼龙弦的起音比
   正弦突然得多，真实环境还有空调/翻谱/说话声；T-0508 必须用 iPad 录音重标。
2. **复音**：和弦/轮指只承诺「至少一条起音」，不承诺每个音一条；契约本来就把复音降级为
   只判起音。
3. **连奏/延音**：前一个音未衰减完时，新音的归一化通量可能低于阈值；40 ms 最小间隔也会
   合并极快的重复。古典吉他轮指通常在 60–100 ms/音，不受影响，但 16 分音符 200 BPM
   以上需要 T-0508 复测。
4. **纯 Kotlin FFT**：没有 SIMD/NEON 优化；实测余量很大（0.03 ms vs 60 ms），暂不引入
   平台 DSP 库，避免破坏三端一致性。
5. **置信度不是概率**：`r/(r+1)` 只是通量超过阈值的相对度量，未经真实数据校准。

## 6. 交接

- 代码：`core/audio/src/commonMain/.../OnsetDetector.kt`（检测器 + FFT）
- 测试：`core/audio/src/commonTest/.../OnsetDetectorTest.kt`
- 接入：`ios/app/src/commonMain/.../audio/AudioCapture.kt`（`CaptureSnapshot.onsets` 等）
- 自检页：`ios/app/src/commonMain/.../App.kt` 的 `AudioCheckScreen`
- 下一张卡 T-0503：在同一个 1024 点 STFT 上做概率 YIN，窗口复用本卡的分析帧，避免再算一次 FFT。
