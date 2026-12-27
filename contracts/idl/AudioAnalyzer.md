# AudioAnalyzer 行为契约

> 契约版本 `1.4.0` · 对应 IDL [`AudioAnalyzer.kt`](AudioAnalyzer.kt) · 数据 schema：[`practice-report.schema.json`](../schema/practice-report.schema.json) 中的 `OnsetEvent`/`PitchResult` 形状

## 1. 职责边界

| 做 | 不做 |
|---|---|
| PCM → 起音事件流、单音音高 + 置信度 | 不做对齐、不做错误分级、不写报告 |
| 纯逻辑、零平台依赖 | 不采集麦克风、不做权限/设备探测 |
| 预算内完成，超预算内部降级并降低置信度 | 不把深度模型放主路径（A5 硬约束） |

## 2. 方法契约

### `onset(chunk, ctx): List<OnsetEvent>`

| 项 | 规定 |
|---|---|
| 前置 | `sample_rate_hz > 0`；`samples` 非空、交错采样 |
| 后置 | 按 `time_seconds` 严格升序；落在本块覆盖范围内；每条带 `confidence/strength/frame_index` |
| 静音 | 必须返回空列表，不得产生低置信度起音充数 |
| 幂等 | 同块同 ctx → 同列表 |
| 预算 | ≤60 ms/块（N-14） |
| 时基 | `time_seconds` 与 `StreamCtx.start_time_seconds` 同一时基，不做隐式换算 |

### `pitch(window): PitchResult`

| 项 | 规定 |
|---|---|
| 前置 | `samples` 非空；实现可要求至少 2 个周期 |
| 检出 | `detected=true` 时 `midi_pitch/frequency_hz/cents_offset` 非空，`midi_pitch in 0..127` |
| 未检出 | `detected=false` 时三者为 null，`confidence < 0.6` |
| 置信度 | 必填，0..1；不允许常数 1.0 或“没算就是 1” |
| 复音 | 只承诺单音基频；和弦/轮指由调用方降级 |
| 预算 | ≤120 ms/窗口（N-15） |

## 3. 隐性条款：输出必须带置信度

**文字**：`onset` 与 `pitch` 的输出必须带置信度（手册 §3.3 第 7 条）。低置信度由 `Calibrator` 的三档门限消费；<0.6 不计入正确率（F-10）。

**为什么签名里看不出来**：返回 `OnsetEvent` / `PitchResult` 看起来“有结果就是确定”；实现很容易把所有结果填 `confidence=1.0`，导致校准把噪声当错音。

**怎么验**：

1. 合成一段纯静音：`onset` 返回 `[]`。
2. 合成已知起音（单频 + 包络）：起音时刻误差在容差内，`confidence > 0`。
3. 合成白噪声：`pitch.detected == false` 或 `confidence < 0.6`。
4. 合成 A4=440 Hz：`midi_pitch == 69`，`cents_offset` 在 ±5 音分内，`confidence` 显式存在。
5. 对同一 PCM 重复调用：结果逐字段相等。

## 4. 性能与降级

| 项 | 预算 | 超预算处理 |
|---|---|---|
| `onset` | 60 ms/块 | 降级检测/降采样，但置信度必须下降 |
| `pitch` | 120 ms/窗口 | 降级算法，置信度必须反映 |
| 实时光标端到端 | 150 ms | 由 `Calibrator` 保证，不在本接口 |
| 即时对错 | 250 ms | 同上 |

禁止在 `AudioAnalyzer` 内做“录完再分析”；它只处理传入块/窗口。快速分解和弦、轮指、泛音段的降级由 `Calibrator` 决定并明示。

## 5. 符合性测试

见 [`../test/AudioAnalyzerConformanceTest.kt`](../test/AudioAnalyzerConformanceTest.kt)。至少覆盖：静音无起音、已知起音、A4 音高、噪声低置信、幂等、预算。
