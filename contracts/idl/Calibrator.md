# Calibrator 行为契约

> 契约版本 `1.0.0` · 对应 IDL [`Calibrator.kt`](Calibrator.kt) · 数据 schema：[`practice-report.schema.json`](../schema/practice-report.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 增量对齐起音流到线性时间轴 | 不“录完再分析” |
| 输出光标推进、逐音判定、三档置信度 | 不弹窗、不打断、不停光标 |
| 产出逐音练习报告 | 不把低置信度当确定错误 |
| 轮指/泛音段降级并明示 | 不做云端对齐（无服务端） |

## 2. 方法契约

### `begin(timeline, opts)`

| 项 | 规定 |
|---|---|
| 前置 | `events` 按 linear_index 连续；`thresholds.confirmed > suspect`；上一会话已结束 |
| 后置 | 游标初始化；不改 timeline；不启动平台音频 |
| 异常 | 前置不满足 → `ContractPreconditionException`；不得静默复用旧会话 |

### `feed(e): CursorUpdate`

| 项 | 规定 |
|---|---|
| 前置 | 已 `begin`；`e` 按时间升序；允许空批次 |
| 后置 1 | `linear_index` 单调不减；不跨小节跳跃 |
| 后置 2 | `judged` 只含新判定，顺序稳定；每条带 judgement/confidence/tier/error_type |
| 后置 3 | `confidence < suspect` → `UNDETERMINED`，**不计入**正确率分母 |
| 后置 4 | 单音 ≤8 ms，且与 timeline 长度无关（禁止每音重扫全曲） |
| 降级 | 轮指/泛音/快速分解段可切 ONSET_ONLY，`degraded=true`，界面明示 |
| 异常 | 未 begin → `ContractPreconditionException`；取消 → `ContractCancelledException` |

### `finish(): PracticeReport`

| 项 | 规定 |
|---|---|
| 后置 | 逐音判定 + 置信度 + 三档分级 + 错误类型 + 正确率口径 |
| 正确率 | `correct / (judged - undetermined)`；分母 0 时为 null |
| 忽略误报 | 从正确率排除，但保留在 `ignored_error_note_ids` |
| 音频引用 | 可为 null（隐私设置），报告不得为 null |
| 幂等 | 重复 finish 返回等值报告，不再推进 |
| 预算 | ≤2 s；超时 `BudgetExceededException`，不返回半成品 |

## 3. 隐性条款：增量对齐，开销与曲长无关

**文字**：`feed` 每音 ≤8 ms，且与曲长无关（方案 11.5、N-13）。禁止每收到一个音就从头扫描整条时间轴。

**两阶段对齐**：

1. 粗：节拍网格（节拍器/点击起步，或对起音序列做 40–208 BPM 节拍跟踪）→ 拍点到秒。
2. 细：小节内/每两拍窗口用“起音间隔 + 音高差”双特征 DTW；单调、**不跨小节跳跃**。

**跳过代价必须高于错音代价**：否则会把一个错音拆成“漏音 + 多音”，报告不可读。

**怎么验**：

1. 10 分钟合成演奏：光标不脱轨、不回退、不跨小节跳。
2. 100 音 vs 3000 音的两份 timeline，单音 `feed` 耗时相差 ≤2×（不是 30×）。
3. 5 错 3 漏测试集：错误类型与位置符合预期。
4. 置信度 0.59 的判定：`tier=undetermined`，`accuracy_denominator` 不含它。
5. 反复段：光标按线性序号走，界面显示原始小节号。

## 4. 三档置信度（F-10）

| 档位 | 判据 | 界面 | 正确率 |
|---|---|---|---|
| 确定错误 | confidence ≥0.85 且偏差超硬阈值 | 实心高亮 | 计入 |
| 疑似 | 0.6 ≤ confidence <0.85 或灰区 | 虚线 + 标注 | 计入 |
| 无法判定 | confidence <0.6 | 灰点 | **不计入** |

默认阈值：音高 ±50 音分、节奏 ±120 ms、时值 ±30%；严格/标准/宽松三档可切。

## 5. 错误标签（至少）

错音、漏音、多音、时值过短/过长、节奏提前/滞后、和弦缺音/多音、声部缺失、延音不足、滑音/装饰音异常、无法判定。

## 6. 符合性测试

见 [`../test/CalibratorConformanceTest.kt`](../test/CalibratorConformanceTest.kt)。至少覆盖：8 ms/音与曲长无关、10 分钟不脱轨、低置信不计入、三档门限、finish ≤2 s、幂等、降级明示。
