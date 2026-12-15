# 乐句切分与乐句趋势（路线 §4.1/§4.4 · F-01/F-03）

> 日期：2026-12-16。承接 [route-diff.md](route-diff.md) F-01/F-03「未对齐」与
> [route-metrics.md](route-metrics.md) §7.5「明确留在 F-03 一起做」。
> 本批改的是 `core/fingering` 引擎层（A1）；`route-metrics` 的度量口径未改，
> 只重跑了五首与十段回归集。

## 0. 一句话结论

路线 §4.1 的**乐句切分**与 §4.4 的**乐句趋势代价**已落到 `core/fingering`：
`PhraseSegmentation.kt`（切分 + 趋势计算）、`SoftCostModel.trendCost`（趋势加价进
契约 `move` 那一项）、`BeamFingeringSolver`（按乐句推进、趋势语境接进搜索与明细）。
默认强度缩放 **0.25** 为初始标定值：五首/十段换把频次 0.50→0.50、0.50→0.46（41→40、
12→11），top-1 五首保持 72.1%（十段 68.9→68.0，1 音）、弦品一致 99.7→99.5 /
92.6→91.8（各 1 音），前三覆盖 96.7/95.1 不变，硬约束仍 0。**门槛均未被打破，
但也没有把「与标注一致」当验证**（标注仍 `pending_expert_review`）。

## 1. 路线原文与本项目落地口径

| 路线要求 | 本批实现 |
|---|---|
| §4.1 强制切点、长音后、休止后、织体变化切分 | `PhraseSegmenter`：休止后（事件结束到下一个 onset 的空白 ≥ `restGapBeats` 拍，默认 1 拍）、长音后（事件时值 ≥ `longNoteBeats` 拍，默认 2 拍）、织体变化（单音事件 ↔ 多音事件）；三者都要求「从上一次切分起已满 `minMeasures` 小节（默认 2）」才生效，**休止与长度上限不受此限** |
| §4.1 2–8 小节 | `minMeasures = 2`（软切点延后）、`maxMeasures = 8`（硬切，`next.measureIndex − startMeasure ≥ 8` 时切在下一个事件之前）；不足 2 小节但遇休止仍切，宁可短句不拼休止两侧 |
| §4.1 跨乐句只传终止状态 | `BeamFingeringSolver.execute` 改为**逐乐句推进**：每句结束时的束（每个目标一条）就是传给下一句的终止状态；延音与连音由节点 `activeTies`/`pendingSlurs` 随终止状态跨句传递。因为每步已按手型签名做 Viterbi 归并，结果与此前逐事件扫描**数值逐位相同**（穷举最优性测试仍通过，见 §4） |
| §4.1 强制切点（谱面级） | `FingeringProblem` 只有小节号/时间/音高，没有反复、双纵线、延长记号等谱面记号；本批**没有**新增这类切点，长度上限是唯一硬切。需要谱面级切点时由 `FingeringProblem` 的调用方决定（后续可给 `PhraseSegmentationConfig` 加显式切点集合） |
| §4.4 首末音差定方向、幅度定强弱 | `PhraseTrendPlanner`：首音 = 乐句首事件最高音、末音 = 末事件最高音（与 `route-metrics` 的旋律换弦率同口径的旋律代理）；`差值 ≥ +7` 上行、`≤ −7` 下行；强度 `= min(1, |差值| / 12)` |
| §4.4 环绕型换把惩罚 ×3 | 差值不足 7 且句内音域 ≥ 12 半音、最低音低于首末两音、最高音高于首末两音 → `ARC`；强度恒 1.0（**不随强度缩放**），趋势代价追加 2×基础换把成本 → 合计 ×3，与路线原文一致 |
| §4.4 上升 ≥7 提前换把、下降 ≥7 延迟 | 趋势代价加在**换把**项（契约 `move`）上，按基础换把成本（基础项 + 时间项 + 大跳项）的倍数追加：上行乐句向上换把加 `强度 × 进度`（越早越省）、向下换把加 `强度 × 1`；下行乐句向下换把加 `强度 × (1 − 进度)`（越晚越省）、向上换把加 `强度 × 1`；平缓不加 |

## 2. 代码位置

- `core/fingering/src/commonMain/kotlin/com/guitarscore/core/fingering/PhraseSegmentation.kt`（新）：
  `PhraseSegmentationConfig`、`FingeringPhrase`、`PhraseBoundaryReason`、`PhraseSegmenter`、
  `PhraseTrendKind`、`PhraseTrend`、`PhraseTrendContext`、`PhraseTrendPlanner`。
- `.../FingeringProblem.kt`：新增 `quarterMs: Double = 500.0`（一个四分音符毫秒数；
  `FingeringSolverImpl` 用 `ticks_per_quarter × tickToMs` 传入，黄金集夹具用
  `60000 / tempo`）。切分/长音/休止按拍算，不猜速度。
- `.../SoftCostModel.kt`：`evaluateTransition` / `evaluateTransitionTotal` 新增可选
  `trend: PhraseTrendContext? = null`；`trendCost` 计算并写入 `move`（明细
  `subKind = "phrase_trend"`）。`trend = null` 时数值与旧版逐位相同。
  `ALGO_VERSION` `fingering-soft-cost/1.1.0 → 1.2.0`。
- `.../BeamFingeringSolver.kt`：构造参数 `phraseConfig`、`trendCostScale = 0.25`、
  `usePhraseTrend = true`；`Run` 里按乐句推进并把每步趋势语境传给
  `evaluateTransitionTotal` / `evaluateTransition`（搜索与最终明细同一语境）；
  `ALGO_VERSION` `fingering-beam/1.2.0 → 1.3.0`。
- `.../FingeringSolverImpl.kt`：构造 `FingeringProblem` 时传 `quarterMs`。

## 3. 初始标定（为什么默认 0.25 而不是 1.0）

同一脚本重跑 `score-lint route-metrics`（五首 + `--dir core-test/route-segments/scores`）：

| 强度缩放 | 五首 top-1 | 五首 弦品一致 | 五首 前三(音) | 五首 换把 | 十段 top-1 | 十段 弦品一致 | 十段 前三(音) | 十段 换把 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 关闭（0 / `usePhraseTrend=false`） | 72.1% | 99.7% | 96.7% | 0.51（41） | 68.9% | 92.6% | 95.1% | 0.50（12） |
| 0.25（默认） | 72.1% | 99.5% | 96.7% | 0.50（40） | 68.0% | 91.8% | 95.1% | 0.46（11） |
| 0.5 | 70.5% | 96.5% | 96.2% | 0.50（40） | 68.0% | 91.8% | 95.1% | 0.46（11） |
| 1.0 | 70.7% | 96.5% | 96.5% | 0.50（40） | 68.0% | 91.8% | 95.1% | 0.46（11） |

- 强度 1.0 时退化集中在 sor-b-minor-study（复音 11 音弦品改变、top-1 复音 55.7→50.0%），
  五首整体 top-1 −2.8 点、弦品一致 −3.2 点；前三覆盖与硬约束不受影响。
- 0.25 时五首净变化为 0 音（adelita +1、lagrima −1 相互抵消），十段 −1 音（07-partial-barre），
  换把各 −1 次；所有门槛仍通过（十段 top-1 单声部 71.4% 本来就未达 75%）。
- 结论：趋势作为**轻量偏置**入默认；1.0 作为可配置上限保留（`trendCostScale`）。
  这是工程初值，不是「验证过的正确权重」；等标注双人复核/专家样本后再标定。

## 4. 测试

- 新增 `PhraseSegmentationTest` 14 例：休止切（含不足最少小节也切）、休止阈值随
  `quarterMs` 变、长音切与不足最少小节延后、织体切换与延后/关闭、8 小节硬切、
  无切点时单句、配置校验、上行/下行/平缓/环绕判定、环绕不受缩放而方向受缩放、
  趋势语境覆盖每个事件、切句连续覆盖。
- `SoftCostModelTest` 21→24：`trend=null` 与旧数值逐位相同、无换把/平缓不加价、
  上行/下行/反趋势/进度/强度的倍数、环绕 ×3 与明细、明细路径与快路径逐位一致且
  `move` 含趋势、明细 `value` 与基础换把差一致。
- `BeamFingeringSolverTest` 20→21：趋势只加非负代价、`usePhraseTrend=false` 与
  `trendCostScale=0` 等价、明细含「乐句趋势」；原有**穷举最优性**测试的穷举侧也改为
  带趋势语境（与引擎同一套公式），仍与引擎 rank-1 代价逐位一致。
- `:core:fingering:jvmTest` 222→241 全绿；`GoldenFixtures` 传入真实 `quarterMs`。

## 5. 已知限制与后续

- 旋律代理用「每个事件最高音」；在 lagrima/adelita 这类低音-和弦-旋律交替的织体里，
  纹理切点会把 3 个事件切成一句，首末音可能一头是高音、一头是低音（趋势可能被读成
  大幅下行）。这是切点规则与旋律代理共同造成的语义粗糙；需要作者确认「织体变化」的
  操作化，或后续用声部分离/旋律线提取替代代理。
- 乐句诊断（F-06）已另行落地（2026-12-16，见 `fingering-diagnostics.md`）：
  `score-lint route-metrics --diagnostics` 可看乐句数、切点理由、趋势、束宽耗尽与
  代价占比；本批只把乐句作为内部搜索单位与趋势语境。实测五首 52 句、十段 21 句，
  lagrima 有 1 个事件步束宽 64 被截断。
- 「强制切点」的谱面级来源（反复、双纵线、延长记号等）不在 `FingeringProblem` 里，未做。
- 趋势权重只做了上面这张四档缩放对照；标注仍是单标注者机器标注、`pending_expert_review`。
- `FingeringEditSession`/局部重算（`solveRange`）沿用全曲乐句语境；窗口内事件仍按
  全曲进度取趋势，未验证窗口边界附近的行为。
