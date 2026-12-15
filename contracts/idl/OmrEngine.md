# OmrEngine 行为契约

> 契约版本 `1.2.0` · 对应 IDL [`OmrEngine.kt`](OmrEngine.kt) · 数据 schema：[`score.schema.json`](../schema/score.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 图片 → 带 bbox/置信度/来源的 Score | 不把“全自动”写进对外文案 |
| 五线谱与 TAB 独立识别、交叉校验 | 不丢 TAB、不写入手写指法 |
| 低质量页给出质量分与原因 | 不在主线程跑模型 |
| 未识别符号进 `unparsed_symbols` / `unparsed_nodes` | 不把不确定结果标成确定 |

## 2. 方法契约

| 项 | 规定 |
|---|---|
| 签名 | `recognize(page: RasterPage, opts: OmrOptions = OmrOptions()): OmrPageResult` |
| 前置 | `width_px/height_px > 0`；`bytes` 非空 |
| 后置 1 | `score.source.type == IMAGE` 且 `provenance == OMR`；`raw_assets` 至少含原图引用 |
| 后置 2 | 每个识别音符在 `recognized_notes` 有一条，带 bbox/confidence/provenance |
| 后置 3 | bbox 为归一化页面坐标 0..1，可反查原图区域 |
| 后置 4 | `quality.score < opts.quality_floor` 时仍返回，但 `quality.reasons` 非空并提示重拍 |
| 后置 5 | `elapsed_ms` 为实测值，可对账 ≤15 s 预算 |
| 幂等 | 同字节 + 同参数 + 同模型版本 → 逐字段相等 |
| 平台 | 声明零平台依赖；ONNX Runtime 由各端注入，不把平台类型带进接口 |

## 3. 隐性条款：每个音符必须 bbox + 置信度 + 来源

**文字**：输出必须含每个音符的 bbox、置信度、来源标记（印刷/手写/算法）（手册 §3.3 第 9 条）。

**为什么要写死**：

- 没有 bbox，校对界面无法“点音符跳到原图位置”，单页修正耗时达标不了。
- 没有置信度，不确定的结果会被当成确定，用户信任一次性消耗。
- 没有来源，手写指法会被写进自动指法，违反“原图手写指法不可靠”（方案 20.8）。

**手写指法的硬约束**：

- `provenance == HANDWRITTEN` 的识别结果只能作为候选来源。
- `is_handwritten_fingering == true` 的记录**不得**写入 `Score` 的
  `string_id/fret/left_finger/right_finger`；其来源若要保留，只能标
  `FingeringSource.ORIGINAL_PRINT` 并在校对界面以“非自动生成”展示。
- 冲突进人工校对，不自动覆盖。

**怎么验**：

1. 清晰印刷谱：每个发声事件都有对应 `RecognizedNote`，bbox 能反查原图。
2. 含手写指法的样本：`is_handwritten_fingering` 为 true，且 Score 指法字段仍为 null。
3. 模糊/倾斜样本：`quality.score` 低，`reasons` 非空；不得静默返回高置信。
4. 同一图片重复识别：bbox/confidence 逐字段相等。
5. 超时注入：15 s 边界抛 `BudgetExceededException`。

## 4. 两条通道与验收

| 通道 | 输入 | 特点 |
|---|---|---|
| 文件通道 | MusicXML/MIDI/手录 | 零识别风险，第一版先行打通 |
| 图像通道 | 拍照/相册/PDF | 高风险高价值，走校对闭环 |

验收指标（方案 6.6）：清晰现代印刷谱自建 30 页音符级 ≥92%；单页修正 ≤3 分钟（三人中位数）；识别结果全部可追溯原图；原图手写指法不被写入。

## 5. 符合性测试

见 [`../test/OmrEngineConformanceTest.kt`](../test/OmrEngineConformanceTest.kt)。至少覆盖：bbox/confidence/provenance、手写不写入、低质量提示、超时、幂等、未解析符号保留。
