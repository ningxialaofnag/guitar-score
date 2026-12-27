# F-04：束宽耗尽自动加倍重跑（可选机制，默认关闭）

> 2026-12-16，A1 执行；对应 `docs/handoff/route-diff.md` 的 F-04，决策见 ADR-037。

## 1. 路线要求与冲突

路线 §6.5 要求初始 `beamWidth = 8`，并在「某乐句全部路径代价高于阈值」时自动加倍重跑
并记诊断。手册冻结项 F-09 要求默认束宽 **64**，且 400 ms 单页预算按 64 计算；直接把
初始值改成 8 会违反冻结项。本批把「自动加倍重跑」做成独立机制，**不改变初始 64 与
默认 400 ms 预算**。

## 2. 本批实现

### 2.1 触发条件

路线写的是「乐句全部路径代价高于阈值」，但仓库没有作者标定的代价阈值；硬设一个数值
会变成未经验证的魔法常数。本批用已存在的结构性诊断 **`beamExhausted`（束宽耗尽）**
作为触发条件：某次尝试中任一目标的手型排序/扩展被截断，就说明当前束可能丢了路径。
这是对路线 §6.5 的工程化解释，尚待作者确认。

### 2.2 重跑规则

- 由 `BeamSearchSettings.useAdaptiveBeamWidth`（默认 `false`）开启；
- 初始宽度仍是 `beamWidth`（默认 64），每次加倍：64 → 128 → 256；
- `maxAdaptiveBeamWidth` 默认 256（`BeamSearchSettings.DEFAULT_MAX_ADAPTIVE_BEAM_WIDTH`）；
- 每次重跑都是完整的同一次 `solve` / `solveRange`，不改变手型、代价、目标或候选去重；
- **判定只看结构诊断，不看耗时**，所以同输入同种子仍得同输出；多次尝试共享同一个
  `timeBudgetMs` 硬预算，超时仍按契约抛 `BudgetExceededException`；
- 达到上限仍截断就停下并如实报告，不静默循环。

默认关闭的原因：F-09 的 400 ms 预算按 64 计算，自动加倍会把耗时推到 2–3 倍；是否让
产品链路默认承担这个代价，需要作者在路线 v1.1 / F-09 上裁决。

### 2.3 诊断

`FingeringDiagnostics` 新增（都有默认值，旧构造不破）：

- `beamWidthInitial`：本次求解最初的束宽；
- `beamWidthsTried`：实际尝试过的束宽（严格递增），例如 `[64, 128]`；
- 派生属性 `beamWidened`、`beamWideningAttempts`。

`beamWidth` 现在表示**最终一次尝试**的宽度；`beamTruncatedSteps` 只记录最终一次尝试
的截断步（加宽后不再截断即为空），加宽历史看 `beamWidthsTried`。这避免把「曾经截断、
后来修好了」误报成最终仍然耗尽。

### 2.4 打开方式

- 引擎：`BeamSearchSettings(useAdaptiveBeamWidth = true, maxAdaptiveBeamWidth = 256)`；
- 契约实现：`FingeringSolverSettings(useAdaptiveBeamWidth = true, ...)`；
- 工具：
  - `score-lint route-metrics --adaptive-beam`
  - `--adaptive-beam-max <n>`（上限）
  - `--beam-width <n>`（覆盖初始宽度，默认 64；只用于 A/B 与 F-04 实验）
  - 诊断行显示 `束宽 64→128（加宽 1 次）耗尽乐句 …`。

默认的产品链路（iOS / Android / UI / 普通 `solve`）没有打开这个开关。

## 3. 验证

### 3.1 合成用例：证明「假无解」被恢复

5 ms 内从 G2（43）到 A4（69），`maxCandidates = 1`：

- `beamWidth = 1` 非自适应：`NO_FEASIBLE_TRANSITION`，无候选；
- `beamWidth = 1` 自适应（上限 64）：1 → 2 → 4 → 8 → 16 → 32 → 64，最终恢复出候选，
  且与直接用 64 跑一次的候选签名/总代价逐项一致；
- 诊断断言 `beamWidthInitial = 1`、`beamWidened = true`、严格加宽、
  最终不再截断、`beamWideningAttempts = beamWidthsTried.size - 1`。

这正是宽束存在的理由：窄束可能把「无解」误报给用户；诊断只能提示，不能修正，加宽
重跑才会修正结果。

### 3.2 真实语料（本机本次运行）

| 运行 | 五首总求解 ms | 五首束宽耗尽 | 五首指标 | 十段总求解 ms | 十段指标 |
|---|---:|---:|---|---:|---|
| 默认（64，关） | 567.67 | 0 步 | 72.4 / 99.7 / 96.7 / 0.49 | 383.42 | 68.0 / 91.8 / 95.1 / 0.46 |
| 64，`--adaptive-beam` | 619.36 | 0 步（无加宽） | 同上 | — | — |
| 8，关 | 449.52 | 五首分别 57/34/57/32/30 步 | 同上 | — | — |
| 8，`--adaptive-beam` | 1279.00 | 加宽后 0 步 | 同上 | 576.86 | 同上 |

`--beam-width 8 --adaptive-beam` 时五首全部加宽（8→32 或 8→64），十段 10/10 全部加宽
（8→32 或 8→64）。指标与默认 64 逐项相同（top-1、弦品、前三覆盖、换把、旋律换弦、
硬约束均相同），说明本批没有改变真实语料的最优解；它改变的是**诊断与窄束下的安全性**。
加宽使五首总求解耗时约 2.8 倍于束宽 8 非自适应（单首仍在本机 400 ms 量级内），这也
是默认关闭的理由。

注意：以上是 `--beam-width 8` 的实验；默认初始值没有改成 8。总求解耗时是本机单次运行
的数字，机器与负载不同会有波动，不作为性能验收门槛。

## 4. 测试

- `:core:fingering:jvmTest`：新增 2 例
  - `adaptiveBeamWidensOnTruncationAndRecoversNarrowBeamFalseUnsolvable`
  - `adaptiveBeamStopsAtCapAndNeverChangesTheDefault`

- `:tools:score-lint:test`：新增 1 例（诊断行「64→128（加宽 1 次）」）。
- `ALGO_VERSION`：`fingering-beam/1.5.0` → `1.6.0`（开启了新的搜索组织；关闭时结果不变）。

## 5. 限制与未交付

- **F-04 仍只是部分对齐**：初始 8 未采用；「乐句全部路径代价高于阈值」的触发未实现，
  改用束宽耗尽；默认关闭，产品链路未使用。
- 真实语料在默认 64 下没有截断，因此本批的语料数字只能证明机制不改指标，不能证明它
  在真实输入上带来质量提升；质量收益需用更多窄束/高难样本验证。
- 重跑是整段从头跑，不是只重跑被截断的乐句；开销按次数与宽度翻倍。
- 诊断仍只到引擎/工具侧，契约 `FingeringResult` 未扩字段，App/UI 暂时看不到加宽信息。
- 若调用方把预算压得很紧，开启自动加宽可能让本来刚好过预算的输入超时；这是默认关闭
  的另一个原因。
- 需作者在路线 v1.1 决定初始束宽（8 还是 64）以及 F-09 的预算是否允许加宽。

## 6. 证据位置

- 代码：`core/fingering/.../BeamFingeringSolver.kt`（`useAdaptiveBeamWidth`、共享
  `Deadline`、重跑循环）、`FingeringDiagnostics.kt`（新字段/不变量）、
  `FingeringSolverImpl.kt`（设置透传）。
- 工具：`tools/score-lint/.../Pipeline.kt`、`RouteMetricsCommand.kt`（三个新开关与诊断行）。
- 测试：`FingeringDiagnosticsTest`、`RouteMetricsTest`。
- 实跑输出：`/tmp/route-baseline.txt`、`/tmp/route-adaptive.txt`、
  `/tmp/route-beam8-off.txt`、`/tmp/route-adaptive8.txt`（本机临时文件，不入库）。
