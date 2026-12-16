# 命令行谱务工具 `score-lint`（T-0206）

> 角色：A8 集成与发布　卡片：T-0206　落盘：2026-12-14
> 交接对象：A0（契约/知识库）、A1（指法求解）、A2（语义/导入）、A7（黄金集）、A8 后续。
> 本文只写**本机实际跑过**的结果；数字都是 `score-lint` 打出来的，不引用别处。
>
> **2026-12-16 更新（第 4 批）**：A1 改束搜索候选补齐与 `classic_positions` 目标后，
> `score-lint golden` 实测前三覆盖（音）78.0% → **96.7%**（握把模型，见
> [route-metrics.md](route-metrics.md) §7.4）、候选 **3 条/首**（首选一致 72.1%、
> 弦品 99.7%、H 0、H10/H11 0 不变）；`route-metrics` 十段集前三 95.1%。
> 数字与改法见 [route-metrics.md](route-metrics.md) §7.3。下文 §3/§5/§6 是 2026-12-14 的
> 快照，保留为历史记录；§0 第 2 条的连音种类缺口已在上一批修掉（§7.1）。

## 0. 一句话结论

`./gradlew :tools:score-lint:installDist` 产出一个可执行程序，四个子命令
（`solve` / `check` / `bench` / `golden`）都走真实全链路：**导入（core/musicxml）→
展开（core/semantic）→ 求解（core/fingering）→ 写回指法 → 导出（core/musicxml）→
再导入复检**。黄金集五首实测：H1–H5 硬违反 0；首选一致 71.3%、弦品一致 99.7%、
前三覆盖（音）78.0%。

但全链路**在契约层漏了两处**，工具把它们变成了可数的证据，而不是口头怀疑：

1. `contracts.KbHandle` 没有生产实现（只有测试里的 `FakeKbHandle`）→ 工具内写了一个
   真实数据装配的临时适配器；
2. `LinearTimeline` 不带连音**种类**，`FingeringSolverImpl` 把 hammer-on / pull-off /
   slide 一律当 `LEGATO` → 导出结果的 H10/H11 违反 4 条（3 首），这也是本工具
   首选一致 71.3% 与 A1 引擎级测试 72.0% 的唯一差异来源。

## 1. 怎么跑

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)          # 本机 java 不在 PATH 上
./gradlew :tools:score-lint:installDist
tools/score-lint/build/install/score-lint/bin/score-lint --help

# 或直接跑（工作目录被固定为仓库根，默认路径因此可用）
./gradlew :tools:score-lint:run --args="golden"
```

- 可执行文件在 `JAVA_HOME` 未设置时会报 “Unable to locate a Java Runtime”；这是
  启动脚本的常规行为，不是工具缺陷。
- `gradlew ...:run` 会把非零退出码变成 Gradle 任务失败（`BUILD FAILED`，退出码 1）。
  要按退出码做 CI 判断，用 `installDist` 产出的 bin。
- 默认路径解析顺序：`--dir` 参数 → `-Dguitarscore.root` → `GUITARSCORE_ROOT` →
  从当前目录向上找含 `settings.gradle.kts` 与 `core-test/golden` 的仓库根。
- 只接 MusicXML（`.musicxml` / `.xml`）；`.mid`、图片、PDF 直接报「不支持的谱面格式」。
- **不引入任何第三方依赖**：表格、JSON 读取、SHA-256 校验都用 JDK / Kotlin 标准库。

## 2. 四个子命令与真实输出

### 2.1 `solve <input.musicxml> [-o out] [-n 1..3]`

```text
score-lint solve
────────────────
  乐谱  .../core-test/golden/scores/sor-op60-no1-c-major.musicxml
  曲目  Estudio en Do mayor (Op. 60 No. 1)
  小节  16
  事件  64（发声 64，休止 0，纯延音终点 0）
  速度  76.0 BPM（用于 tick→ms 换算）
  耗时  解析 37.71 ms | 展开 3.24 ms | 求解 103.42 ms | 总 144.37 ms
  候选  2 条（rank1 LEAST_EFFORT）
  代价  9.103（move 0.000 / stretch 0.000 / hold 1.286 / melody 0.000 / barre 7.488 /
               position 0.329 / righthand 0.000；分项合计与 total_cost 一致；
               move=12 span=0 barre=0）
  硬约束  0 违反（H1–H5 独立复检）
  指法  64/64 个发声事件写回 Score
  导出  /tmp/out.musicxml（27724 字节，revision 2）
  复检  重新导入成功：16 小节 / 64 事件 / 64 条指法标记

结果：通过
```

- 「代价」按 onset 去重后汇总逐音 `cost_breakdown`（同一和弦共享事件代价，逐音相加会
  重复计数），并自检汇总值 == `total_cost`。
- 「复检」是真的把导出的字节交给 `MusicXmlScoreParser` 再解析一次，数出
  `<string>/<fret>` 标记条数；不是相信导出器。
- 导出文件里每个音都有 `<notations><technical><string/><fret/><fingering/><pluck/>`。
- `-n` 只允许 1..3（契约 F-09 上限）。
- 有 H10/H11 违反时**仍然写出文件**（便于人打开看问题），但退出码 1。

### 2.2 `check <input.musicxml>`

```text
score-lint check
────────────────
  乐谱  .../sor-op60-no1-c-major.musicxml
  曲目  Estudio en Do mayor (Op. 60 No. 1)
  小节  16
  事件  64（发声 64，休止 0，纯延音终点 0）
  耗时  解析 43.39 ms | 展开 3.17 ms | 校验 6.79 ms | 总 53.35 ms

  问题  0 条（错误 0 / 警告 0 / 提示 0）

结果：通过（validate 没有报任何问题）
```

五首黄金集全部 0 问题（退出码 0）。把某一首的 `<beats>4</beats>` 改成 `3` 后：

```text
  问题  16 条（错误 16 / 警告 0 / 提示 0）
  ┌────┬──────┬───────────────────────────┬──────┬──────┬───────...
  │  1 │ 错误 │ MEASURE_DURATION_MISMATCH │    1 │ -    │ 小节 1 长度 1920 tick...
  ...
结果：有质量问题（退出码 1）
```

问题按 `measure_index` 升序，没有小节号的排最后；说明列按显示宽度截断到 88 列。
面向人的「小节」列与说明里的小节号按 1 起始显示（`measure_index` 仍是 0 起始，见
[`omr-issue-measure-numbers.md`](omr-issue-measure-numbers.md)）。

### 2.3 `bench <files...> [--budget-ms 400]`

5 首、预热 1 轮（明确打印，不计入统计）后的本机实测：

```text
┌───────────────────────────────────┬──────┬──────┬────────┬────────┬────────┬────────┬────────┬────────┬──────┬──────┬────────┐
│ 曲目                              │ 小节 │ 事件 │ 解析ms │ 展开ms │ 求解ms │   总ms │   代价 │ 硬违反 │ 连音 │ 候选 │ 置信度 │
├───────────────────────────────────┼──────┼──────┼────────┼────────┼────────┼────────┼────────┼────────┼──────┼──────┼────────┤
│ giuliani-op1-no1-c-major.musicxml │   16 │   64 │   4.67 │   0.08 │  38.54 │  43.29 │  9.032 │      0 │    0 │    2 │    n/a │
│ sor-b-minor-study.musicxml        │   16 │   90 │   5.93 │   0.11 │  48.70 │  54.74 │  8.816 │      0 │    1 │    2 │    n/a │
│ sor-op60-no1-c-major.musicxml     │   16 │   64 │   1.70 │   0.07 │  28.26 │  30.03 │  9.103 │      0 │    0 │    2 │    n/a │
│ tarrega-adelita-e-minor.musicxml  │   16 │   84 │   1.82 │   0.10 │  51.28 │  53.20 │  8.541 │      0 │    1 │    2 │    n/a │
│ tarrega-lagrima-e.musicxml        │   16 │   70 │   1.67 │   0.07 │  67.40 │  69.14 │ 10.020 │      0 │    2 │    2 │    n/a │
├───────────────────────────────────┼──────┼──────┼────────┼────────┼────────┼────────┼────────┼────────┼──────┼──────┼────────┤
│ 合计（5/5 首）                    │   80 │  372 │  15.79 │   0.45 │ 234.16 │ 250.40 │ 45.513 │      0 │    4 │    - │    n/a │
└───────────────────────────────────┴──────┴──────┴────────┴────────┴────────┴────────┴────────┴────────┴──────┴──────┴────────┘
```

- 首首冷启动会把解析抬到 40 ms（类加载），所以先预热一轮；预热用的是**真实完整链路**，
  只是结果不计入表。表下明确写了这一点。耗时随机器/预热有约 ±10% 波动，上表为一次实测。
- 慢速标记 `⚠`：总耗时 > 400 ms（契约单页预算）**或** > 2× 全体中位数。本次没有
  （Lágrima 76.92 ms，中位数 54.97 ms，未到 2×）。
- 「硬违反」= H1–H5 独立复检；「连音」= H10/H11（见 §4.2）。两列分开，避免把
  「求解器搜索错误」和「契约层丢信息」混为一谈。

### 2.4 `golden [--dir core-test/golden/scores] [-v]`

```text
┌──────────────────────────┬──────┬──────────┬──────────┬──────────┬──────────┬──────────┬────────┬──────┬────────┬──────┐
│ 曲目                     │ 音数 │ 首选一致 │ 弦品一致 │ 右手一致 │ 前三(曲) │ 前三(音) │ 硬违反 │ 连音 │ 耗时ms │ 候选 │
├──────────────────────────┼──────┼──────────┼──────────┼──────────┼──────────┼──────────┼────────┼──────┼────────┼──────┤
│ giuliani-op1-no1-c-major │   64 │    93.8% │   100.0% │   100.0% │ —        │    96.9% │      0 │    0 │ 133.82 │    2 │
│ sor-b-minor-study        │   88 │    52.3% │   100.0% │   100.0% │ —        │    61.4% │      0 │    1 │  67.50 │    2 │
│ sor-op60-no1-c-major     │   64 │    84.4% │   100.0% │   100.0% │ —        │    96.9% │      0 │    0 │  36.10 │    2 │
│ tarrega-adelita-e-minor  │   84 │    67.9% │   100.0% │   100.0% │ —        │    75.0% │      0 │    1 │  63.04 │    2 │
│ tarrega-lagrima-e        │   69 │    66.7% │    98.6% │    98.6% │ —        │    68.1% │      0 │    2 │  77.75 │    2 │
├──────────────────────────┼──────┼──────────┼──────────┼──────────┼──────────┼──────────┼────────┼──────┼────────┼──────┤
│ 合计（369 音）           │  369 │    71.3% │    99.7% │    99.7% │ 0/5      │    78.0% │      0 │    4 │ 378.20 │    - │
└──────────────────────────┴──────┴──────────┴──────────┴──────────┴──────────┴──────────┴────────┴──────┴────────┴──────┘
...
结果：有质量问题（连音语义 H10/H11 共 4 条；H1–H5 为 0。根因是求解器拿不到连音种类，见 handoff）
```

口径（与 `ANNOTATION.md` §3.3 一致）：

| 列 | 定义 |
|---|---|
| 首选一致 | rank1 的 `(string_id, fret, left_finger)` 与标注 rank1 完全相同的音数 / 发声音数 |
| 弦品一致 | 同上，只比 `(string_id, fret)` |
| 右手一致 | rank1 `right_finger` 相同 / 发声音数（协议要求右手单独统计） |
| 前三(曲) | top-3 中存在一条与标注**任一**可接受候选逐音完全相同的候选 |
| 前三(音) | top-3 中存在某条候选在该音上与标注 rank1 相同 |

- 一致率**不设阈值**：五首均 `pending_expert_review`，协议 §0 明确未复核前不可对外
  声称「与专家一致」。
- 额外做完整性校验：每条标注带 `musicxml.sha256`，工具重算文件哈希，对不上直接
  退出码 2（防止拿改过的谱去比旧标注）。
- `-v` 打印连音语义明细与逐音差异（每首最多 10 条）。

## 3. 退出码（CI 用这个）

| 码 | 含义 | 触发例子 |
|---|---|---|
| 0 | 全部通过 | `solve` 成功且 H1–H5=0、H10/H11=0、导出复检一致；`check` 无问题；`golden` 全部 0 违反 |
| 1 | 有质量问题 | `validate` 有问题 / 硬约束违反 / 求解超预算 / 无解 / 导出不能被重新解析 / 标注与谱面音数不符 |
| 2 | 输入错误 | 文件不存在、不是 MusicXML、解析失败、参数用法错、目录不存在 |

验证过的实测：

```text
$ score-lint check core-test/golden/scores/*.musicxml      # 五首逐个 exit=0
$ score-lint check /tmp/bad_meter.musicxml                 # exit=1，16 条错误
$ score-lint solve /tmp/nope.musicxml                      # exit=2
$ score-lint check /tmp/garbage.musicxml                   # exit=2（parse failed [truncated]）
$ score-lint solve /tmp/fake.mid                           # exit=2（不支持的谱面格式）
$ score-lint solve <sor-op60> --budget-ms 1                # exit=1（BudgetExceeded）
$ score-lint golden                                        # exit=1（H10/H11 4 条）
```

注意：`./gradlew :tools:score-lint:run` 会把 1/2 变成 Gradle 的 `BUILD FAILED`；
要精确区分 1 和 2，请用 `installDist` 的 bin。

## 4. 全链路：零件是怎么接起来的

```
MusicXML 字节
  └─ core/musicxml  MusicXmlScoreParser.parse(bytes, MUSICXML)   → Score
      └─ core/semantic  ScoreSemantics.expand(Score)             → LinearTimeline
          └─ core/fingering  FingeringSolverImpl.solve(timeline, KbHandle, SolveOptions)
              │                    └─ BeamFingeringSolver（束搜索，top-3）
              └─ FingeringSolution（rank1）
                  ├─ 写回 Score 的 Event.string_id/fret/left_finger/right_finger
                  └─ core/musicxml  MusicXmlWriter.write(Score)  → 文本
                      └─ MusicXmlScoreParser.parse(...)          → 导出复检
```

工具侧文件（全部在 `tools/score-lint/src/main/kotlin/com/guitarscore/tools/scorelint/`）：

| 文件 | 职责 |
|---|---|
| `Main.kt` | 参数分发、退出码、usage、仓库根/路径解析 |
| `Pipeline.kt` | 导入/展开/求解三步 + 计时；`TheoryKbHandle` 临时适配器 |
| `ApplyFingering.kt` | `FingeringSolution` → `Score` 字段写回（revision +1） |
| `Verifier.kt` | H1–H5 独立复检 + H10/H11 连音语义复检 |
| `Annotation.kt` / `Json.kt` | 读黄金集 `*.annotation.json` 的评分字段（标准库 JSON） |
| `Text.kt` | 宽字符感知的表格（对齐 + 合计行 + 截断） |
| `SolveCommand.kt` / `CheckCommand.kt` / `BenchCommand.kt` / `GoldenCommand.kt` | 四个子命令 |

`build.gradle.kts`：`kotlin("jvm")` + `application`，只依赖 `:contracts`、`:core:model`、
`:core:theory`、`:core:semantic`、`:core:fingering`、`:core:musicxml`。`:tools:score-lint`
与 `:ui:preview` 一样是**可执行程序，不是业务模块**，所以允许同时依赖这些层；
`core/` 的依赖方向表没有改动。

## 5. 发现的「零件接不上」（按严重度）

### 5.1 `contracts.KbHandle` 没有生产实现 —— 已用临时适配器接上

- `FingeringSolverImpl.solve(timeline, kb, opts)` 必须吃一个 `KbHandle`；
- 仓库里唯一的实现是 `core/fingering/src/commonTest/.../ContractTimelineFixture.kt`
  的 `FakeKbHandle`（测试夹具）；`StandardGuitarKnowledgeBase` 的 KDoc 自己写着
  `load(version): KbHandle` **未实现**；`KnowledgeBase` 接口也没有生产实现。
- 工具内的 `TheoryKbHandle` 用真实数据装配：`StandardGuitarKnowledgeBase` +
  `GuitarTunings` 给指板/定弦，`SoftCostRules.builtInDefault()` 给七项权重（与
  `rules/v1.0.0/fingering-weights.yaml` 逐字段一致，由 `SoftCostRulesFileTest` 保证）。
  **没有伪造数值。**
- TODO：正式实现应落在 `core/theory` 的 `StandardGuitarKnowledgeBase.load(version)`，
  工具里的适配器随之删除（`Pipeline.kt` 的 KDoc 已标 TODO）。

### 5.2 连音种类在契约层丢失 → H10/H11 违反 4 条（2026-12-16 已修；保留当时记录）

- `LinearEvent` 只有 `source_event.slur_ids`，**没有** `Score.slurs` 的 `kind`；
  `FingeringSolverImpl.prepare` 把同一个 `slur_id` 的相邻端点一律建成
  `FingeringSlur(kind = LEGATO)`（见该文件 464 行附近）。
- `BeamFingeringSolver` 对 `HAMMER_ON` / `PULL_OFF` 要求两端**同把位**
  （BeamFingeringSolver.kt:858），对 `SLIDE` 依赖 `is_slide`（:410）。LEGATO 两者都不查。
- 实测后果（`score-lint solve` / `golden`）：
  - `sor-b-minor-study` m15 击弦：求解器把把位从 0 移到 1，违反 H10；
  - `tarrega-lagrima-e` m15 勾弦：把位 1 → 0，违反 H10；m10 滑音两端 `is_slide=false`，违反 H11；
  - `tarrega-adelita-e-minor` m13 滑音两端 `is_slide=false`，违反 H11。
- 后果不止是标记：**导出的 MusicXML 仍会写 `<hammer-on>/<slide>`**（`Score.slurs`
  原样导出），但左手实际没有按击勾/滑音的要求摆放 → 文件在音乐上不可弹。
- 数值对账（见 §6）：这是 71.3% 与 72.0% 的唯一差异。
- 建议修法：`LinearTimeline`/`LinearEvent` 带上连音 `kind`（或求解入口直接收
  `Score.slurs`），`FingeringSolverImpl` 不再降级成 LEGATO。修好后工具里
  H10/H11 的 4 条应自动归零，首选项也能回到 72.0%。

### 5.3 `LinearTimeline` 不带 tempo / `ticks_per_quarter`

- 换把可行性要毫秒；时间轴没有速度与分辨率，`FingeringSolverImpl` 只能用
  `FingeringSolverSettings.defaultTempoBpm/defaultTicksPerQuarter`（默认 120/480）。
- 工具从 `Score.tempo_map` 取**第一处**速度、从 `Score.ticks_per_quarter` 取分辨率
  传进去（五首实测 88 / 76 / 60 / 75 / 72，与标注 `piece.tempo_bpm` 一致）。**曲中变速仍然丢失**。
- 建议：`SolveOptions` 或 `LinearTimeline` 增加 tempo map，或直接给事件毫秒。

### 5.4 求解结果没有逐音置信度

- `bench` 的「置信度」列按 `n/a` 输出，脚注写明原因：`FingeringAssignment` 没有
  confidence 字段，`Event.fingering_confidence` 求解器从不填；该字段属识别通道
  （T-0507）的产物，指法求解侧暂不提供。
- 没有用「候选代价差」之类的代理值冒充置信度。

### 5.5 capo / 特殊定弦没有进求解器

- `FretCandidateEnumerator` 默认吃 `FretboardTable.standard`（不含 capo、不支持
  特殊定弦）；`FingeringProblem` 的注释却写 midi「已含 capo」。
- `FingeringSolverImpl` 只把 `KbHandle` 用于权重，没有把 `Score.tuning` / `Score.capo`
  传给候选枚举器。
- 黄金集全是 standard + capo 0，所以本次没有触发；**capo>0 或特殊定弦的谱面会解错
  或直接无解**。工具按 `Score.tuning` + `capo` 独立校验 H1，能发现这类问题。

### 5.6 其他已知但本次未展开的缺口

- 右手 `right_finger` 是 S5 占位（6/5/4→p、3→i、2→m、1→a），不是 T-0204 的结果；
  所以「右手一致率 99.7%」只说明占位规则与标注习惯大体一致，不代表右手算法已接入。
- `chord_id` 是「同一 onset 第一个事件」推断的，契约没有权威和弦组字段。
- `LinearEvent` 没有「这个音属于哪个和弦组」；工具侧的 H4/H5 复检因此按 onset +
  string 重建，不依赖 `chord_id`。

## 6. 与 A1 引擎级测试的数字对账

A1 的 `GoldenSetReportTest`（`core/fingering` jvmTest，直接用 `BeamFingeringSolver` +
自己解析的 `FingeringProblem`，连音种类真实）：

| 指标 | A1 引擎级 | score-lint（契约层） | 差异 |
|---|---|---|---|
| 首选完全一致 | 266/369 = 72.0% | 263/369 = 71.3% | −3 音 |
| 弦品一致 | 368/369 = 99.7% | 368/369 = 99.7% | 0 |
| 前三覆盖（音） | 288/369 = 78% | 288/369 = 78.0% | 0 |
| 前三覆盖（曲） | 0/5 | 0/5 | 0 |
| H1–H5 违反 | 0 | 0 | 0 |
| H10/H11 违反 | 0（真实 kind） | 4（LEGATO） | +4 |

差异全部在 `sor-b-minor-study`：A1 49 音完全一致，本工具 46 音。原因就是 5.2：
A1 的 `GoldenFixtures.buildProblem` 用 XML 里的真实 `kind`（HAMMER_ON），
`FingeringSolverImpl` 用 LEGATO；cost 也从 8.8296 变成 8.816（少了同把位约束，
搜索找到了更便宜但音乐上不成立的解）。

这不是「工具算错了」，而是同一套数据在**两个层次**上的真实差异；工具走的是应用真正
会走的那条路（契约 DTO）。

> 提醒：`前三(曲)=0/5` 与 A1 一致。它要求整首逐音完全相同，门槛很硬；
> 分析时应以「前三(音)」为主，别把 0/5 读成「top-3 没用」。

## 7. 工具的边界（没做什么）

- 只复检 H1–H5 与 H10/H11；H6–H9、H12–H14 的完整语义仍由
  `core-test/golden/check_golden.py` 覆盖（它是权威校验器）。
- 不做乐理品味判断；一致率不设阈值。
- 不写 `core-test/golden/`，不改任何 `core/` 模块；黄金集只读。
- 计时不含 JVM 启动、类加载与写文件；`bench` 用预热一轮后的稳态数字。
- 导出复检只验证「能被真实导入器解析 + 指法标记条数」，不验证导出文件与输入的
  逐字段等价（那是 `core/musicxml` 往返测试的职责）。

## 8. G0

```text
✅ A8（集成与发布）边界通过，17 个改动文件全在写权内
✓ 写权边界（A8）
✓ 依赖方向与平台库（checkCoreDependencies）
✓ core/ 无平台依赖
✓ 契约快照未变
✓ 提交信息格式
✓ 提交信息关联任务卡
✓ 无写权目录核对（并入第 3 条）
G0 通过
```

前置：`agents/roster.yaml` 已由 A0 在 1368b97 把 `tools/score-lint/` 从 A1 移到 A8
（卡面写 A8 是对的，旧矩阵写错了）。本卡改动未提交，按卡要求不 commit / 不 push。

## 9. 建议的后续卡

1. **T-0002 补丁**：`StandardGuitarKnowledgeBase.load(version): KbHandle` 正式实现，
   删除 `TheoryKbHandle`。
2. **T-0201/T-0203 补丁（高优）**：把连音 `kind` 带进 `LinearTimeline` 或求解入口，
   让 `FingeringSolverImpl` 不再降级 LEGATO；验收标准就是 `score-lint golden` 的
   「连音」列归零、首选一致回到 72.0%。
3. **T-0204 接线**：右手分配结果替换 S5 占位，再让 `golden` 的右手一致率有意义。
4. **T-0507**：逐音置信度字段的产出方与消费方对齐（契约有 `Event.fingering_confidence`
   但没人填）。
5. 若要让 `bench` 能接更大的谱：`LinearTimeline` 带 tempo map，并按页切分求解
   （当前是整曲一次 `solve`，预算 400 ms 对 16 小节够用，对整首奏鸣曲不够）。
