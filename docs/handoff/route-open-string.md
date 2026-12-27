# §6.4 空弦乐句语境：同弦高把位加分 / 相邻弦减分 / 连续空弦减分

> 日期：2026-12-16。依据路线《五线谱转六线谱技术路线 v1.0》§6.4 与
> [route-diff.md](route-diff.md) F-09，对应任务卡 T-0203（指法求解）与 T-0206
> （命令行）。本批只补路线 §6.4 里**还缺的乐句语境三条软规则**；H-15（揉弦不得
> 空弦）与角色/长音类权重不重复实现。

## 1. 路线要求

路线 §6.4 的空弦规则表：

| 场景 | 空弦的代价 | 本批前状态 |
|---|---|---|
| 旋律音，周围是同弦的高把位音 | 加分（换到空弦反而音色更亮） | 未实现 |
| 旋律音，周围是相邻弦的音 | 小幅减分（音色跳变） | 未实现 |
| 和声音，低音声部 | 加分（共鸣充分） | `bassRelief`（随 `useVoiceContext` 开关） |
| 连续多个空弦 | 明显减分（失去音色控制） | 未实现（只有空弦→同弦按掉的消音） |
| 需要揉弦的抒情长音 | 判不可行 | 已是硬约束 H-15（[route-vibrato.md](route-vibrato.md)） |

路线明说「最后一条已列为硬约束 H-15，其余四条是软代价，需要在标定时按真实曲目
校准」；空弦的特殊项「可正可负」。

## 2. 实现

### 2.1 规则文件与加载器（`rules/`，A0）

`rules/v1.0.0/fingering-weights.yaml` 的 `open_string` 新增四键（初始工程值）：

| 键 | 值 | 含义 |
|---|---:|---|
| `same_string_high_neighbor_bonus` | 0.12 | 旋律空弦周围是同弦 `>= high_position_fret` 品 → 加分 |
| `adjacent_string_penalty` | 0.06 | 旋律空弦周围是相邻弦的按弦音 → 小幅减分 |
| `consecutive_open_penalty` | 0.25 | 同一乐句内相邻事件都含空弦 → 明显减分（每次转移一次） |
| `high_position_fret` | 5 | 「高把位」的起始品（与路线 §6.1 的中把位分界一致） |

加载器沿用 `shift.base_position_cost` 的先例：四键**可选**，缺省继承内置默认；
存在但非法仍然报错。`fingering-weights.schema.json` 同步加属性但 `required`
列表不变，旧规则文件仍可解析；`SoftCostRulesDefaults`、`SoftCostRulesLoader`、
`SoftCostRules` 各加四字段并校验非负/范围。

### 2.2 引擎（`core/fingering`，A1）

- **`OpenStringRouteContext`**（`SoftCostTypes.kt`）：`fromMelodyNoteIndex`、
  `toMelodyNoteIndex`、`samePhrase`。只服务空弦分项，**不**携带角色/长音，
  因此不会默认打开 F-02 的声部语境。
- **`SoftCostModel.openStringRouteCost`**：
  - 当前事件（`to`）的旋律空弦：前一个事件的旋律音在同弦 `>= highPositionFret`
    品 → 减 `sameStringHighNeighborBonus`；在相邻弦且是**按弦**音 → 加
    `adjacentStringPenalty`；
  - 前一个事件（`from`）的旋律空弦：后一个事件的旋律音做同样判断，在进入后一个
    事件的转移里补记——这样 `evaluateTransition` 与 `buildCandidate` 回溯重算
    用同一对 `from`/`to` 得到同一数值；
  - 同一乐句内 `from`/`to` 都含空弦 → 加一次 `consecutiveOpenPenalty`；
    `samePhrase=false`（跨乐句）不计；两个空弦相邻不重复计「相邻弦」。
  - 旋律音取阶段 B 的 `MelodyLinePlanner`（有 `(staff, voice)` 时按惯例顺序选
    声部，否则每事件最高音），不是人工旋律标注。
- **正负号与夹取**：`openStringCost` 的逐落位贡献改为可正可负（低音抵扣/邻音加分
  可为负），分项合计在事件末夹到非负；`combinedOpenCost` 把静态项、同弦消音与
  乐句语境合并后再夹到非负（契约 `position ≥ 0` 不变）。明细如实保留正负号，
  新 `subKind`：`open.route64.same_string_high` / `open.route64.adjacent_string` /
  `open.route64.consecutive`。
- **可选入口**：`evaluateTransition`、`evaluateTransitionTotal` 加可选
  `openStringContext`；`evaluate` 加可选 `openStringContexts`；
  传 `null`/空表时与旧行为逐位相同。
- **求解器**：`BeamFingeringSolver` 用 `melodyLine.melodyNoteIndex(step)` 与
  `samePhraseInto`（由 `PhraseSegmenter` 的乐句覆盖推出）组装语境；
  `FingeringSolverSettings.useOpenStringContext` 默认**开启**，false 用于 A/B；
  `expand` 一步内语境相同，转移缓存键不变；`buildCandidate` 回溯用同一函数重算；
  `prepare` 的形状静态代价不改（仍按 `contextAt`，不默认启用角色/长音）。
- **版本**：`ALGO_VERSION` `fingering-soft-cost/1.2.0`→`1.3.0`（公式新增）、
  `fingering-beam/1.6.0`→`1.7.0`（搜索接入）。

### 2.3 命令行（`tools/score-lint`，A8）

`route-metrics` 新增 `--open-string-context` / `--no-open-string-context`（默认开），
求解模式行显示「空弦乐句语境=开/关」；`Pipeline.solve` 透传
`FingeringSolverSettings.useOpenStringContext`。

## 3. 标定与实测

### 3.1 权重对照（同一脚本，route-metrics）

| 组合 | 五首 top-1 / 弦品 / 前三 / 换把 | 十段 top-1 / 弦品 / 前三 / 换把 |
|---|---|---|
| 基线（空弦语境关） | 72.4 / 99.7 / 96.7 / 0.49 | 68.0 / 91.8 / 95.1 / 0.46 |
| 0.06 / 0.03 / 0.10 | 72.4 / 99.7 / 96.7 / 0.49 | 68.0 / 91.8 / 95.1 / 0.46 |
| 0.06 / 0.03 / 0.25 | 72.4 / 99.7 / 96.7 / 0.49 | 68.0 / 91.8 / 95.1 / 0.46 |
| **0.12 / 0.06 / 0.25（最终）** | **72.4 / 99.7 / 96.7 / 0.49** | **68.0 / 91.8 / 95.1 / 0.46** |
| 0.12 / 0.06 / 0.35 | 71.8 / 99.2 / 96.7 / 0.50 | 66.4 / 90.2 / 95.1 / 0.50 |
| 0.12 / 0.06 / 0.50 | 71.8 / 99.2 / 96.7 / 0.50 | 58.2 / 78.7 / 95.1 / 0.50 |

连续空弦 0.25 是「明显但不推翻标注」的上界；0.35 起开始掉 top-1 与弦品。选
0.12 / 0.06 / 0.25（同弦加分达到空弦基础代价 0.12，相邻弦减分为其一半，连续空弦
为两倍）后两套语料逐项不变、硬约束 0/0。默认开与 `--no-open-string-context`
得到同一组指标——现有机器标注的两套语料上没有音被新规则挤出推荐位。

### 3.2 为什么不把角色/长音一起默认打开

设计早期试过让 `openStringCost` 无条件使用阶段 B 的角色与长音（并保留
`useVoiceContext=false`）。结果：黄金集五首不变，但十段 top-1 68.0%→50.8%、
弦品 91.8%→76.2%——03 四音和弦 75.0%→12.5%、04 开放和弦 100.0%→31.3%。
把 `melodyExtra`、`sustainedExtra` 临时置 0 即完全回到基线，确认是这两个权重
（2 拍和弦被当作长音，开放弦获得 `melody+sustained` 加价）而不是新三规则。
这与 ADR-034（F-02 声部语境默认关）的结论一致，因此本批保留那条边界，只把新三
规则独立出来；`master` 的最终权重见 ADR-043。

## 4. 测试

- `SoftCostModelTest` 新增 5 例：`sameStringHighNeighbourRewardsOpenStringMelody`
  （同弦 7 品邻音 → 0.12 减到 0；同弦 3 品邻音不加）、
  `adjacentStringMelodyNeighbourPenalisesOpenString`（2 弦邻音 +0.06；4 弦不加）、
  `consecutiveOpenStringsPenaliseWithinAPhraseOnly`（同句 +0.25、跨句不计、无语境
  等于旧值）、`routeOpenStringContextMatchesFastTotalPath`（明细与快路径逐位相同）、
  `sequenceEvaluationAcceptsOpenStringRouteContexts`（序列入口接受语境列表）。
- `BeamFingeringSolverTest` 新增
  `openStringPhraseContextIsWiredIntoTheSolverAndCanBeDisabled`：把连续空弦罚分
  设为 5.0，两个 E4 的搜索从「都走空弦」变为「都走按弦」，关闭开关恢复空弦；
  并把该文件里的暴力参照 `bruteForceOptimalCost` 补上空弦语境与旋律破坏分，
  避免「引擎 vs 穷举」比较两套公式。
- 结果：`:core:fingering:jvmTest` 297→**303**，全仓 `jvmTest` 1218→**1224** 全绿；
  `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过；
  `:tools:score-lint` 编译与各命令行测试随全仓测试通过。

## 5. 限制与下一步

- 旋律音是阶段 B 重建（声部惯例顺序或每事件最高音），不是人工旋律声部标注；
  声部信息不可靠时「周围」的判断也会随之退化。
- 首次求解的事件没有前驱转移，不套邻音/连续规则；单事件问题与旧行为相同。
- 「低音声部空弦加分」仍只由既有 `bassRelief` 表达、随 `useVoiceContext` 开关；
  「旋律/长音的时值/音色加权」同样。默认只对新三规则生效；若要让角色/长音权重
  默认生效，要先解决 F-02 的黄金集回退（见 §3.2）与专家复核。
- 四键是初始工程值，未用演奏者样本标定；两套语料全是机器标注（`pending_expert_review`）。
- 跨反复边界连音按 `pass_number` 分组、`route-metrics` 硬约束列纳入 H-23/H-32 仍
  在待办；排版侧的标注层级/宽度/字形/纵向分区在 [route-diff.md](route-diff.md) §2。

## 6. 提交与 G0

- `8ab919e feat(rules): §6.4 空弦乐句语境四键、ADR-043 与状态（T-0203）`
  — A0 G0 通过（KMP jvm+iosArm64、视觉回归 10/10、写权 7 文件全在 A0 范围、
  契约快照未变；规模 7 文件 / 303 行）。
- `9423686 feat(fingering): §6.4 空弦乐句语境软代价（T-0203）`
  — A1 G0 通过（KMP jvm+iosArm64、视觉回归 10/10、写权 9 文件全在 A1 范围、
  契约快照未变；规模 9 文件 / 524 行）。
- `0fb8231 feat(score-lint): route-metrics 空弦乐句语境 A/B 开关（T-0206）`
  — A8 G0 通过（KMP jvm+iosArm64、视觉回归 10/10、写权 2 文件全在 A8 范围、
  契约快照未变；规模 2 文件 / 16 行）；另单独跑 `:tools:score-lint:test` 通过。
- 另单独验证 `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug`
  （Android 需 `ANDROID_HOME=~/Library/Android/sdk`）通过；完整
  `:core:fingering:jvmTest` 303 例、全仓 `jvmTest` 1224 例全绿。
- `17cb3f8 docs(fingering): 修正 §6.4 空弦语境版本注释（T-0203）`
  — A1 G0 通过（写权 1 文件 / 3 行，仅注释修正）。
- 本小节 `docs(handoff)` 提交只补 G0 结果（A0 范围）。

## 7. 证据位置

- 规则：`rules/v1.0.0/fingering-weights.yaml`、`fingering-weights.schema.json`；
- 引擎：`core/fingering/src/commonMain/kotlin/com/guitarscore/core/fingering/`
  的 `SoftCostTypes.kt`、`SoftCostRules*.kt`、`SoftCostModel.kt`、
  `BeamFingeringSolver.kt`、`FingeringSolverImpl.kt`；
- 测试：`SoftCostModelTest.kt`、`BeamFingeringSolverTest.kt`；
- 工具：`tools/score-lint/.../Pipeline.kt`、`RouteMetricsCommand.kt`；
- 决策：`docs/adr/README.md` 的 ADR-043；
- 状态：`agents/status.yaml` 的 T-0203 / T-0206 与 `docs/handoff/route-diff.md` F-09。
