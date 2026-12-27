# 旋律优先：阶段 B 旋律线与阶段 C 软锚点（路线 §4.2–4.3 · F-02）

> 日期：2026-12-16。承接 [route-diff.md](route-diff.md) F-02「未对齐」与
> [route-metrics.md](route-metrics.md) §7.7 留下的「声部角色全 unknown、F-02 入口」。
> 本批改 `core/fingering` 引擎层（A1）与 `score-lint` 的 A/B 开关（A8）；
> **契约零改动**。

## 0. 一句话结论

路线 §4.2 的独立旋律线已落成 `MelodyLinePlanner`：判定旋律声部、对旋律落位做
**乐句内前向/后向 DP**、输出每事件按连贯性排序的候选弦品集合与声部角色重建。
阶段 C 在 **束搜索里把「旋律落位偏离阶段 B 首选档的 4b 破坏分」乘权重（默认
0.005）计入契约 `melody`（声部连续性）项**，和声侧仍自由枚举；`FingeringDiagnostics`
开始输出旋律来源/不确定/4b 放宽步数/破坏分，声部角色不再是全 unknown。

**这是「部分对齐（初标定）」**：硬性的「旋律不动、和声让路」、真正的多声部
分离、以及把角色/连接交给软代价（`useVoiceContext`）都**没有**设为默认——前者实测
会把黄金集 top-1 拉到 56.1%（低于路线门槛），后者的初测也拉低单声部一致率。
理由与对照见 §3、ADR-034。

## 1. 路线要求与落地口径

| 路线 §4.2–4.3 要求 | 本批实现 |
|---|---|
| 旋律声部：有声部标记按惯例顺序；否则最高声部；声部 >2 且交叉频繁退化并标不确定 | `MelodyLinePlanner.selectMelody`：以 `(staff_index, voice_index)` 分组，按「低 staff、低 voice」取旋律组；同事件取该组最高音；`>2` 组且交叉事件占比 > 0.25 退化到每事件最高音，`MelodySource.DEGRADED_EVENT_HIGHEST` + `uncertain=true`。只有一个声部/没有标记时用每事件最高音；没有标记且有和弦时 `uncertain=true`（如实标出猜的成分） |
| 阶段 A 乐句：跨乐句只传终止状态 | 复用 F-01 的 `PhraseSegmenter`；阶段 B 逐乐句 DP，下一句首事件从上一句**最优终止落位**出发（`previousEnd`） |
| 输出每个旋律事件的候选弦品**集合**，按连贯性排序 | 每事件候选 = 该音在指板上的全部可落位（有锁定音时只有锁定那个）；`pathCost = forward + backward`，按 `(pathCost, 弦号, 品位)` 排序；`pathCost` 等于本事件最小的同属首选档（`deviation = 0`） |
| 连贯性代价优先级：换弦、同把位移动、跨把位移动、空弦 | 见 §2 常量；换弦 0.03/根、同把位 0.01/品、跨把位 0.027/把位 + 0.01/品、空弦 −0.06（连续空弦 +0.02、长音空弦 +0.12）。均为 2026-12-16 **初标定** |
| 阶段 C：以旋律候选为锚点填充和声；可行手型中取代价最低 | 手型枚举不变；旋律落位非首选档时把 4b 破坏分 × 权重加进 `melody` 项，再按原目标选最低代价手型。首选档为 0，因此首选档下的解不受影响 |
| 4a 放宽和声侧：允许和声用次优弦品、跨弦大跳 | **由构造满足**：和声侧从不锁「最优弦品」，手型枚举每个音的全部指板候选；跨弦跳只计软代价、不做硬禁。注意 `maxShapesPerEvent=48` 仍会截断手型枚举 |
| 4b 放宽旋律位置：在候选集合中逐个尝试，选对流向破坏最小者 | 本批实现为**软代价**：破坏分（逆趋势 2 分 + 品距 0.25/品 + 换弦 1 分，相对首选档）乘权重进 `melody`；主候选实际用了非首选档的事件记入 `melodyRelaxedSteps`，破坏分合计记入 `melodyDeviationTotal` |
| 4c 仍不可行 → 无解 + 诊断，不强行给结果 | 沿用物理无解：`NO_COMBINATION` / `NO_FEASIBLE_TRANSITION` 写入 `unsolvable` 与 `unsolvableClusters`；没有新增「此处需人工指定」的界面文案（UI 不在本批范围） |
| 「把位」与乐句趋势 | 单音把位用 T-0104 自然手指反推（品 1..4 = 第一把位，≥5 = 该品）；4b 的方向一致性用 F-03 的 `PhraseTrendPlanner`（仍是每事件最高音代理） |
| 声部重建 | 每事件：旋律音 = MELODY；剩余音里最低 = BASS；其余 = INNER。这是**按音高的重建**，不是真正的多声部分离 |

## 2. 代码位置

- `core/fingering/.../MelodyLine.kt`（新）：
  `MelodySource`、`MelodyPlacement`、`MelodyStep`、`MelodyLine`、
  `MelodyLinePlanner`（`plan(problem, phrases)`）。
  常量：`STRING_CHANGE_BASE=0.03`、`SAME_POSITION_PER_FRET=0.01`、
  `CROSS_POSITION_PER_POSITION=0.027`、`OPEN_STRING_BONUS=-0.06`、
  `CONSECUTIVE_OPEN_PENALTY=0.02`、`LONG_OPEN_PENALTY=0.12`、
  `LONG_OPEN_BEATS=2.0`、`DEV_OPPOSITE_TREND=2.0`、
  `DEVIATION_PER_FRET=0.25`、`DEV_STRING_CHANGE=1.0`、
  `DEFAULT_DEVIATION_WEIGHT=0.005`、`CROSSING_RATIO_THRESHOLD=0.25`。
- `FingeringProblem.kt`：`FingeringNote` 新增可选 `voiceIndex` / `staffIndex`
  （`FingeringSolverImpl` 从 `LinearEvent.voice_index` 与 `source_event.staff_index` 带入）。
- `BeamFingeringSolver.kt`：
  - 构造参数新增 `useMelodyFirst`（默认 true）、`melodyDeviationWeight`（默认 0.005）、
    `useVoiceContext`（默认 **false**）；`ALGO_VERSION` `fingering-beam/1.3.0 → 1.4.0`。
  - 每个 `Run` 先算 `melodyLine`（阶段 B）与可选的声部语境；手型预处理把
    `melodyPenaltyOf(step, shape)` 加进静态代价/转移代价；`buildCandidate` 用同一个
    值重算明细并追加 `kind = "melody"` 的 `CostDetail`，使排序数值与展示逐位一致。
  - 声部语境（可选）：`SoftCostEventContext(roles=...)` 交给 `evaluateShape` /
    `evaluateTransitionTotal`；声部连接为「前一事件旋律音 → 本事件旋律音」；
    `useVoiceContext=false` 时全部为中性（与 F-02 之前逐位相同）。
- `FingeringDiagnostics.kt`：新增 `melodySource`、`melodyUncertain`、`melodyEvents`、
  `melodyRelaxedSteps`、`melodyDeviationTotal`（都有默认值，旧构造不破）；`voiceRoles`
  现在来自阶段 B 的重建。
- `FingeringSolverImpl.kt`：`FingeringSolverSettings` 新增 `useMelodyFirst`、
  `melodyDeviationWeight`、`useVoiceContext` 并传给引擎（`solve` 与 `resolveLocal` 共用）。
- `tools/score-lint/RouteMetricsCommand.kt` / `Pipeline.kt`：
  `--no-melody-first`、`--melody-weight <x>`、`--voice-context`、`--no-voice-context`；
  `--diagnostics` 行增加旋律来源/不确定/放宽步数/破坏分。三个开关只用于 A/B 标定。
- 穷举最优性测试的引擎仍用默认权重 0.005，自动包含旋律代价（`MelodyFirstSolverTest`
  另锁住长音 E4 的代价记账）。

## 3. 初始标定与 A/B（同一脚本）

命令：`./gradlew :tools:score-lint:run --args="route-metrics ..."`（黄金集五首默认目录；
十段加 `--dir core-test/route-segments/scores`）。**硬约束 H1–H5/H10-H11 均为 0/0。**

### 3.1 旋律权重（黄金集五首，声部语境关）

| 权重 | top-1 | 弦品一致 | 前三（音） | 换把/小节 | 旋律换弦/10音 |
|---:|---:|---:|---:|---:|---:|
| 0（关闭） | 72.1% | 99.5% | 96.7% | 0.50 | 8.41 |
| **0.005（默认）** | **72.4%** | **99.7%** | **96.7%** | **0.49** | **8.37** |
| 0.01 | 72.4% | 98.9% | 96.7% | 0.51 | 8.37 |
| 0.02 | 69.9% | 94.6% | 96.7% | 0.51 | 8.37 |
| 0.05 | 66.9% | 91.3% | 95.1% | 0.53 | 8.41 |
| 0.25 | 66.9% | 90.0% | 95.1% | 0.56 | 8.41 |

0.005 时单声部 top-1 89.1%、复音 63.5%、前三逐曲 0/5、求解合计约 0.6 s（五首）；
十段与关闭时逐项相同（68.0% / 91.8% / 95.1% / 0.46 / 5.27，逐曲前三 6/10）。
权重 ≥0.02 开始明显偏离机器标注；默认取 0.005 是「不倒退」的工程初值，不是
验证过的正确权重。

### 3.2 声部语境（可选项，默认关）

角色/旋律声部连接交给 `SoftCostModel` 后（权重 0.005）：
黄金集 top-1 69.4%（单 81.3 / 复音 63.1）、弦品 96.7%、前三 96.7%、换把 0.56、
旋律换弦 8.08；十段 top-1 66.4%（单 61.9 / 复音 67.3）、前三 93.4%、换把 0.50、
旋律换弦 5.14。旋律换弦确实下降（8.41→8.08、5.27→5.14），但单声部一致率
明显下降；十段单声部本来 71.4% 就不达 75%，开启后更差（61.9%）。故默认关闭，
保留开关待标注双人复核后再标定。

### 3.3 硬优先的尝试（为什么不做默认）

开发中先把 4b 破坏分当**主排序键**（旋律不动、和声让路）试过：
- 初版阶段 B 权重（换弦 1.0、跨把位 0.5/位）：五首 top-1 56.1%、弦品 78.9%、
  前三（音）77.8%、换把 0.84——复音 top-1 45.2% 和前三 77.8% 直接破门槛；
- 把阶段 B 权重按现行软代价量级校准后，仍把破坏分当主键（只作用于 least_effort）：
  五首 top-1 66.9%、弦品 90.0%、前三 95.1%、换把 0.56，仍低于软权重 0.005 的 72.4%。

原因：阶段 B 只按连贯性选位置，没有现行代价里的空弦/常用指型/保留指语义；
把它的首选档变成硬约束，等于用一个未标定的子模型覆盖整首的指法。结论：先以
**软代价 + 可观测的 4b 放松记录**落地，硬优先留到阶段 B 权重经专家标注标定后再议。

## 4. 测试

- 新增 `MelodyLineTest` 10 例：声部顺序/双谱表 staff 优先、单声部最高音与角色、
  无声部信息的退化与不确定、>2 声部交叉退化、候选全量+连贯性排序+首选档、
  逆向趋势加 2 分、空弦加分与长音空弦回落按弦、锁定音过滤、每事件角色完整。
- 新增 `MelodyFirstSolverTest` 4 例：4b 破坏分记入 `melody` 与诊断、强权重改按
  阶段 B 首选档、关闭/权重 0 恢复原选择且代价为 0、声部语境开启时空弦 `position`
  增加 0.12×0.10（旋律音色项）。
- 更新 `FingeringDiagnosticsTest` 3 例（声部角色不再全 unknown；旋律来源/不确定）；
  更新 `RouteMetricsTest` 的诊断行断言（旋律来源/放宽步/破坏分）。
- 实跑：`:core:fingering:jvmTest` 251→265（10+4+更新）、`:core:righthand:jvmTest` 39、
  `:tools:score-lint:test` 12、`:ios:app:jvmTest` 171、`:ui:jvmTest` 77，全绿；
  `G0 A1/A8` 与 KMP 目标编译另跑（见 PROGRESS/提交记录）。

## 5. 已知限制与后续

- **不是硬「旋律不动」**：默认权重下，和声侧如果省下的代价超过旋律惩罚，旋律位置
  仍可能被改；4b 只是「加价」而不是「最后才放宽」。若作者要求硬性口径，需要先
  重标阶段 B 权重并重新评估黄金集/专家标注。
- **旋律声部是代理**：真实多声部分离没有做；单声部和弦取最高音、低音/内声部按
  音高划分。`>2` 声部交叉阈值 0.25 是工程初值；`uncertain` 只在退化/无标记且多音时标出。
- **阶段 B 忽略延音/连音/换把时间窗**：它们由阶段 C 的硬约束保证；阶段 B 的
  「跨把位移动必须在时间窗内可行」没有实现（只按代价，不做可行性）。
- **趋势仍用每事件最高音代理**（F-03 的既有口径），没有改为阶段 B 的旋律线；
  4b 的方向分因此与阶段 B 的旋律理论不完全一致。
- **4a 的「允许次优弦品/跨弦大跳」由构造满足**，但 `maxShapesPerEvent=48` 的截断
  依然存在；没有做「放宽后再试一轮更大手型池」。
- **4c 没有界面提示**；诊断只有引擎侧/工具侧，契约 `FingeringResult` 仍未带诊断。
- 标注五首/十段仍是 `pending_expert_review`；权重 0.005、0.25 交叉阈值、方向分/
  品距分都是初标定，需双人复核/专家样本后重标。
- `useVoiceContext` 的角色/连接只在单旋律声部上连；低音/内声部连续性未建模。
- 局部重算（`resolveLocal`）沿用全曲阶段 B 的旋律线，窗口边界处的行为未专门验证。

## 6. 复跑

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :core:fingering:jvmTest :core:righthand:jvmTest :tools:score-lint:test \
  :ios:app:jvmTest :ui:jvmTest
./gradlew :tools:score-lint:run --args="route-metrics --diagnostics"
./gradlew :tools:score-lint:run --args="route-metrics --dir core-test/route-segments/scores"
# A/B：
./gradlew :tools:score-lint:run --args="route-metrics --no-melody-first"
./gradlew :tools:score-lint:run --args="route-metrics --melody-weight 0.05"
./gradlew :tools:score-lint:run --args="route-metrics --voice-context"
```
