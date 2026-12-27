# 指法诊断（F-06）：引擎侧可选诊断与 `route-metrics --diagnostics`

> 日期：2026-12-16。承接 [route-diff.md](route-diff.md) F-06「未对齐：没有乐句、束宽耗尽、
> 声部重建、耗时、代价占比的诊断入口」。本批不改冻结契约，只加**引擎侧只读诊断**与
> **工具侧输出**；指法结果逐字段不变。

## 0. 一句话结论

路线 §9.3 的诊断项现在有了真实数据出口：`core/fingering` 的 `FingeringDiagnostics`
记录乐句（切点理由/趋势/截断步）、无解簇、束宽截断、手型枚举量、声部角色覆盖、主候选
代价七项合计与求解耗时；`FingeringSolverImpl.solveWithDiagnostics` 把契约结果与诊断
一起返回（结果与 `solve` 逐字段相同）；`score-lint route-metrics --diagnostics`
（加 `-v` 展开逐乐句）把它打出来。契约 `FingeringResult` 未扩字段。

第一份真实数据就发现了两个此前看不见的事实：

1. **lagrima 有 1 个事件步真的把束宽 64 截断了**（其余四首与十段集 0 步）；
2. **声部角色全部是 `unknown`**（369/369 音）：`FingeringProblem` 不携带声部角色，
   `FingeringSolverImpl` 也不构造 `SoftCostEventContext`——「声部重建」当时是空白，
   这是 F-02 的入口。
   **2026-12-16 更新**：F-02 已落地阶段 B 旋律线，声部角色不再全 unknown（见 §6、
   [route-melody.md](route-melody.md)）。

## 1. 路线 §9.3 的每一项现在在哪里

| 路线 §9.3 要求 | 引擎诊断字段 | `--diagnostics` 输出 | 口径/限制 |
|---|---|---|---|
| 乐句数 | `phrases`（`PhraseDiagnostic` 列表） | `乐句 N`；`-v` 逐句：事件区间、音数、小节、切分理由、趋势 | 切分规则同 F-01（休止/长音/织体/8 小节上限，软切点须满 2 小节）；`phrases` 是**本次求解范围**的乐句（局部重算会裁剪） |
| 无解簇 | `unsolvableClusters`（按事件聚合：步、小节、原因码、音数、`note_id`） | 诊断行暂不直接打印（`FingeringDiagnostics.unsolvableClusters` 有值；无解时 `route-metrics` 的该曲会走失败行，不进入诊断段） | 按事件聚合 `NO_STRING_FRET_COMBINATION` / `NO_FEASIBLE_TRANSITION` |
| 硬约束违反 | **引擎不填**（所有转移都在搜索时被 `HardConstraintFilter` 剪掉，违反 = 0 是构造保证） | 表格的 `H1–H5`、`H10/11` 列与门槛核对行：由 `HardConstraintVerifier` / `SlurSemanticsVerifier` 独立复检 | 只复检 H1–H5 与 H10/H11；H-06..H-09、H-12..H-32 仍未纳入（与之前相同，不能视为全量通过） |
| 束宽耗尽乐句 | `beamTruncatedPhrases`、`beamTruncatedSteps`、每句 `truncatedSteps` | `束宽 64 耗尽乐句 X（步 Y）`；`-v` 每句 `截断步=` | 任一个目标在手型排序/扩展后被截到 `beamWidth` 即记一步；初始事件也算一步 |
| 声部重建 | `voiceRoles`（旋律/低音/内声部/未知计数） | `声部角色 旋律…/低音…/内声部…/未知…` | F-06 单独落地时恒为全 unknown；**F-02 起**由阶段 B 的 `MelodyLine.rolesByStep` 按音高重建（旋律=每事件最高/旋律组最高，低音=剩余最低，其余内声部），不是真正的多声部分离。见 §6 |
| 代价占比 | `costTotals`（主候选逐事件代价求和，七项） | `move … stretch … hold … melody … righthand … barre … position …` | 是主候选（rank 1）的占比；`righthand` 恒 0（右手是后置 pass，不进束搜索）；总代价 0 时占比记 0 |
| 耗时 | `elapsedMs`（= `FingeringSearchResult.elapsedMs`） | 诊断行的 `求解 N ms`；表格的 `求解ms` 列仍是整条链路（解析→展开→求解） | 诊断里的耗时只含引擎搜索（不含解析/展开/右手后置 pass） |

额外附带的观察：`shapesEnumerated`（截断前的手型枚举总数）与 `shapesCappedEvents`
（超过 `maxShapesPerEvent` 被截的事件数）——五首里 sor-b 4 个、adelita 7 个、
lagrima 15 个事件超过单事件 48 个手型的上限（共 26 个）；十段集 9 个事件。这些事件的手型集是
**取代价最低的前 48 个**，不是全量，值得在 F-02/后续标定时留意。

## 2. 代码位置

- `core/fingering/.../FingeringDiagnostics.kt`（新）：`FingeringDiagnostics`、
  `PhraseDiagnostic`、`UnsolvableCluster`、`VoiceRoleCounts`、`CostTotals`。
- `core/fingering/.../BeamFingeringSolver.kt`：
  - `FingeringSearchResult` 新增 `diagnostics: FingeringDiagnostics? = null`（引擎侧类型，
    不是契约 DTO；旧调用方不构造时为 null）；
  - `Run` 内跟踪 `truncatedSteps`、`shapesEnumeratedTotal`、`shapesCappedEvents`；
    预处理时统计截断前手型数，`initialBeams`/`expand` 在真正截断时记步；
    `buildDiagnostics` 在结果组装时读已固定的乐句/截断/主候选代价（**不参与决策**）；
  - 跳过 `maxShapesPerEvent` 上限、跳过趋势开关、不改 `ALGO_VERSION`（诊断不是算法变化）。
- `core/fingering/.../FingeringSolverImpl.kt`：新增 `FingeringSolveReport`
  与 `solveWithDiagnostics(timeline, kb, opts)`；`solve` 改为它的 `.result`，
  两者共用同一次搜索。契约 `FingeringResult` 不变。
- `tools/score-lint/.../Pipeline.kt`：`SolveOutcome.Ok` 带上诊断（默认 null），
  `Pipeline.solve` 改调 `solveWithDiagnostics`。
- `tools/score-lint/.../RouteMetricsCommand.kt`：`--diagnostics` 打印诊断段，
  `-v` 展开逐乐句；`renderDiagnosticLine` 抽出便于单测。默认输出与退出码规则不变。

## 3. 实测（同一脚本，2026-12-16）

命令：

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
tools/score-lint/build/install/score-lint/bin/score-lint route-metrics --diagnostics
tools/score-lint/build/install/score-lint/bin/score-lint route-metrics --diagnostics -v
tools/score-lint/build/install/score-lint/bin/score-lint route-metrics \
  --dir core-test/route-segments/scores --diagnostics
```

### 五首黄金集

| 曲目 | 乐句 | 束宽 64 耗尽乐句（步） | 手型枚举（被单事件上限截断事件数） | 声部角色 | 求解 ms |
|---|---:|---:|---:|---|---:|
| giuliani-op1-no1-c-major | 2 | 0（0） | 782（0） | 未知 64 | 121 |
| sor-b-minor-study | 16 | 0（0） | 807（4） | 未知 88 | 113 |
| sor-op60-no1-c-major | 2 | 0（0） | 789（0） | 未知 64 | 74 |
| tarrega-adelita-e-minor | 16 | 0（0） | 1033（7） | 未知 84 | 96 |
| tarrega-lagrima-e | 16 | **1（1）** | 1195（15） | 未知 69 | 73 |
| 合计 | 52 | 1（1） | 4606 | 369/369 未知 | — |

合计代价占比：move 9.7%、stretch 0.0%、hold 14.7%、melody 0.0%、righthand 0.0%、
barre 70.5%、position 5.1%。`stretch` 全 0 与 `melody` 全 0 也是需要解释的事实：
`stretch` 的基础代价在默认规则里为 0（伸展硬上限独立判定）、`melody` 依赖声部角色
（全 unknown → 0）；`barre` 占七成是「常用模式/横按」项，值得在 F-02 标定时一起看。

### 十段回归集

21 句、0 束宽耗尽；手型枚举 1362、被单事件上限截断 9 个事件；声部角色 122/122 未知；
合计代价占比 move 15.7%、hold 12.5%、barre 64.9%、position 6.9%，stretch/melody/
righthand 均 0。逐段明细见 `--diagnostics` 输出。

**这些数字不改变原指标**：五首/十段的 top-1、弦品一致、前三覆盖、换把、H 违反与
`route-metrics` 默认输出逐项相同（同一批提交里 `--strict` 仍通过；`--diagnostics` 只多
打印信息）。

## 4. 测试

- `:core:fingering:jvmTest` 新增 `FingeringDiagnosticsTest` 10 例：
  乐句/趋势镜像切分器（含默认 0.25 缩放的有效强度）、诊断不改变候选与代价
  （`solve` vs `solveRange` 的候选签名/代价逐位相同）、束宽 1 与 64 的截断计数与
  乐句级计数一致、代价合计等于主候选 `totalCost` 且七项占比和为 1、两类无解簇
  （无组合/无可行转移）按事件聚合、声部角色全 unknown 且计到音数、手型枚举总数
  不随 `maxShapesPerEvent` 变而截断事件计数变、局部窗口诊断裁剪到请求范围、
  `solveWithDiagnostics` 的契约结果与 `solve` 逐字段相同且耗时/步数/音数自洽。
- `:tools:score-lint:test` 新增 `RouteMetricsTest` 1 例：`renderDiagnosticLine` 的
  乐句数、束宽耗尽、声部角色、代价占比与耗时字段。
- 未改 `RouteMetricsCommand` 现有的严格门槛与退出码；未改标注。

## 5. 已知限制与后续

- **契约仍未带诊断**：UI、iPad、Android 通过契约 `FingeringSolver` 拿不到诊断；
  需要在界面上展示诊断时走契约 PATCH（给 `FingeringResult` 加可选 `diagnostics`），
  本批按 route-diff 的建议只做引擎侧/工具侧。
- **`lastDiagnostics` 不做全局共享状态**：`solveWithDiagnostics` 是显式返回；普通
  `solve` 丢弃诊断。`resolveLocal` 的窗口诊断没有对外出口（`solveRange` 的
  `FingeringSearchResult.diagnostics` 有值，但局部重算不聚合它们）。
- **束宽耗尽没有自动加倍重跑**：路线 §6.5 要求「某乐句全部路径代价高于阈值则自动加倍
  重跑并记诊断」与 F-09/束宽冻结冲突（F-04）；本批只**记录**截断，不改束宽策略。
  lagrima 的那 1 步是否影响选中的 rank-1 还需单独验证（此前 F-09 记录 64 与 256 的
  rank-1 代价相同，但那时没有逐句截断信息）。**2026-12-16 更新**：F-04 已加可选
  自动加宽（默认关闭），见 §7；本条的「只记录」是 F-06 单独落地时的状态。
- **声部重建是空表（F-06 单独时）**：`voiceRoles` 只是如实报告；F-02 起已由阶段 B
  填充（见 §6），仍是按音高的重建、不是多声部分离。
- **硬约束诊断只在工具侧**：引擎诊断没有逐条 violation；工具侧只复检 H1–H5 /
  H10-H11。若要让界面显示违反明细，需要把 `HardConstraintVerifier` 或等价的引擎侧
  复检结果接进诊断。
- 诊断的 `elapsedMs` 只含引擎搜索；端到端耗时看 `route-metrics` 表格的 `求解ms`。
- 成本占比只统计主候选（rank 1）的逐事件代价；rank 2/3 的占比未输出。
- `--diagnostics` 目前只在 `route-metrics` 里；`golden`/`bench` 等子命令未接。

## 6. F-02 更新（2026-12-16）

阶段 B 的旋律线与阶段 C 软锚点落地后（详见 [route-melody.md](route-melody.md)、
ADR-034），诊断新增/变化：

- `FingeringDiagnostics` 新增字段（都有默认值，旧构造不破）：
  `melodySource`（`MelodySource`：声部顺序 / 每事件最高音 / 退化）、
  `melodyUncertain`、`melodyEvents`、`melodyRelaxedSteps`（主候选实际用了非首选档
  旋律落位的事件下标，升序）、`melodyDeviationTotal`（4b 破坏分合计）。
- `voiceRoles` 现在来自 `MelodyLine.rolesByStep`：五首合计 旋律 276 / 低音 50 /
  内声部 43 / 未知 0（此前 369/369 unknown）；十段 122 音同样有角色。
- 五首首份 F-02 诊断：主候选 15 个事件用了非首选档旋律落位、4b 破坏分合计 34.750；
  `melody` 代价占比 0.4%。`melodySource` 全部 `EVENT_HIGHEST`（五首各只有一个
  voice），`melodyUncertain` 0。
- `renderDiagnosticLine` 追加 `旋律线 来源…（不确定）/放宽步 N/4b 破坏分合计 X`；
  合计行追加「旋律线 不确定 N 首、放宽步 M、4b 破坏分合计 X」。
- 旧限制中「`useVoiceContext` 尚未接」已变为**可选项但默认关闭**（A/B 显示会拉低
  单声部一致率，见 route-melody.md §3.2）。
- 测试：`FingeringDiagnosticsTest` 中「声部角色全 unknown」的 3 处断言随 F-02 更新
  （改为断言角色计数与旋律来源/不确定）；新增 `MelodyLineTest` 10 例、
  `MelodyFirstSolverTest` 4 例。

## 7. F-04 更新（2026-12-16）

- `FingeringDiagnostics` 新增字段：`beamWidthInitial`、`beamWidthsTried`
  （严格递增的尝试宽度）；派生 `beamWidened`、`beamWideningAttempts`。
- `beamWidth` 改记**最终一次尝试**的宽度；`beamTruncatedSteps` 只记最终尝试的截断步。
  加宽后不再截断时，截断步为空但 `beamWidthsTried` 仍保留历史。
- 由 `BeamSearchSettings.useAdaptiveBeamWidth`（默认关闭）触发，`beamExhausted`
  时按 64→128→256 重跑；共享 `timeBudgetMs`，判定不看耗时。详细口径、证据与限制见
  [route-beam-widening.md](route-beam-widening.md)、ADR-037。
- 当前五首/十段在默认 64 下都没有截断；F-06 §3 的「lagrima 1 步截断」是更早批次的
  实测，F-04 复核时诊断输出已为 0 步。
