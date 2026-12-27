# V21-203 / S5 · V21-501：Phase C 候选 Score 合成与端到端验收（v65）

日期：2026-12-22。计划出处：[v64 §5 下一项](V21-203-S5-ASSEMBLY-IMPLEMENTATION-v64.md) / [ROUTE-v2.3 §70](ROUTE-v2.3-SYMBOL-DETECTOR.md)：补齐其余 Event 字段证据策略，新增纯 KMP 候选 Score 合成器，交未改动 `ScoreSemantics.validate` 与冻结 `score.schema.json`，逐条落 v57 30 条及 I-05/I-14。用户 2026-12-22 指示：既定计划连续推进、常规口径自行按契约/国际惯例处理，不等确认。

> **状态：Phase C 候选合成已实现；S5CTX-01..30 30/30、I-05/I-14 2/2 真正执行通过；发现契约缺陷 D-092（未修）。** 新增 S5 内部纯 KMP 工作类型/合成器/JSON 验收编码器与 43 条测试；30 条走真实候选合成器 + 未改动 `ScoreSemantics.validate`；第 30 条由 JVM 测试实际跑 Draft 2020-12 参考校验器（两个候选 0 errors）。**仍不是产品可用**：只吃显式合成证据，未接真实 S1–S4 上游，`FailClosedScoreAssembler`/CLI/产品路径未改且仍恒 `score=null`；不是真实识别、准确率、速度或 K1–K6。**带和弦的候选因冻结 schema 缺 `$defs/pitch_step` 暂不能通过严格 schema（D-092），不冒充已通过。**

## 1. 其余 Event 字段证据（`S5EventProperties.kt`，86 行）

新增 S5 内部 `S5EventPropertyEvidence`，按事件局部引用携带除身份/时钟/书写音高/临时记号外的全部冻结 Event 字段；`null` 证据=未提供而阻塞，`Missing`=已声明未核验而阻塞，`VerifiedNone`=已核无此物/不适用（映射冻结字段的 null；“附点”明确映射 0），`Present(v)`=已核实值。列表字段用 `S5VerifiedList`（空必须附已核凭据）。

| 字段组 | 证据 | 主要核验 / 映射 |
|---|---|---|
| `chord_id`、`beam_group_id` | `chordGroup`、`beamGroup: S5PrintedFact<String>?` | 与 Phase B 从 `localChordId`/`localBeamGroupId` 解析的全局 id 一致；空局部标签拒绝；Phase B 已有代号而证据称 none 或反之均 `event_property_mismatch`；不重写/不丢引用 |
| `dots` | `S5PrintedFact<Int>?` | `VerifiedNone→0`（明确无附点），`Present(n)` 须 n≥0；`null`/`Missing` 阻塞 |
| `grace_type`、`grace_slash`、`grace_steal_time` | 分别 `S5PrintedFact<String>/<Boolean>/<Double>?` | 只对 `is_grace=true` 合法；非装饰音的 `Present` 拒绝，必须 `VerifiedNone` 映射 null；type 为冻结枚举（1024th…maxima/eighth/quarter 等）；steal 有限 0..1 |
| `articulations`、`ornaments` | `S5VerifiedList<String>?` | 空须凭据；每项非空白；保留原顺序/重复，不静默排序或去重 |
| `techniques` | `S5PrintedFact<Techniques>?` | 七子结构按冻结 schema：harmonic node 1..24/left_fret 0..19/right_node 1..24，tremolo count≥1 & pattern 非空，vibrato depth/rate 有限非负，barre finger 1..4/fret 0..19/strings 1..6，rasgueado/percussive 文本非空，pizzicato 可空；`VerifiedNone→null` |
| `dynamics`、`velocity` | `S5PrintedFact<String>/<Int>?` | dynamics 已印值非空白否则应 `VerifiedNone`；velocity 0..127；映射 null 或具体值 |
| `stem_direction` | `S5PrintedFact<StemDirection>?` | 枚举由类型保证；`VerifiedNone→null` |
| 指法七字段 | `S5FingeringEvidence?`：`NotAssigned` / `Assigned(...)` | `NotAssigned` 明确未求解→七字段全 null；`Assigned` 显式携带 string(1..6)/fret(0..19)/left(1..4|null)/right(p/i/m/a|null)/confidence(有限 0..1|null)/source（枚举非空）；无证据（null）阻塞。F-03：tie stop 或 hammer/pull 目标若带右手拒绝；hammer/pull/slide 两端均已分配且弦号不同拒绝 |
| `review_status` | `S5PrintedFact<ReviewStatus>?` | `VerifiedNone→null`，`CONFIRMED→confirmed`；`PENDING`→`unresolved_items_present`，`REJECTED`→`review_rejected`；不自动结案 |
| 未决项 | `S5UnresolvedEvidence` 包装冻结 `PendingItem` / `Uncertainty` / `Violation` | 原对象/原顺序保存在结果，逐条 `unresolved_items_present` 阻断；显式空须凭据，缺列表阻塞 |

`S5EventPropertyEvidence.ref` 必须指到已解析事件；缺失每事件证据、重复/未知引用、属性错配均结构化阻塞，不覆盖、不忽略多余记录。所有拒绝措辞为 S5 内部码，不是新契约。

## 2. 候选合成器（`S5ScoreAssembly.kt`，573 行）

新增 `S5ScoreEvidence`（Phase B 的 measures/events/ties/slurs + Phase C `eventProperties` + `unresolvedItems`，逐项可空以区分缺省/已证空）、`S5ScoreCandidateResult(admitted,score,rejections,validationIssues,unresolvedItems)`、`S5CandidateScoreAssembler.assemble(context,evidence)`。不替换既有 `ScoreAssembler`/`FailClosedScoreAssembler`，不改其签名或实现。

1. **复用 Phase A/B**：`S5ScopeSemantics.validate`→`S5RelationSemantics.resolve`（含重新排程/解析）；缺上下文、任何前置拒绝、事件悬空/重复等原码返回且 score=null。
2. **未决先行保留**：未给未决列表/空无凭据/任一项或 `review_status=pending/rejected` 均阻断；`unresolvedItems` 在结果中原样保留，不消音。
3. **字段验证与身份**：按 `S5StableIds.noteId` 匹配每个事件属性；验证上表全部值域、空证明/缺失态、F-03 指法后果。任一拒绝不构造半成品。
4. **冻结对象装配**：按排程小节顺序→显式声部绑定顺序→Phase B 事件顺序构造 `Score/Measure/Voice/Event`；节拍/切分/弱起只取已证 tick；`pitch_midi`=Phase B 的 `written+explicit offset+capo`，`pitch_name/step/alter/octave` 保持书写；`tie`/`slur_ids`/`chord_id`/`beam_group_id` 用已核全局 ID；`score.version`=Phase A `MODEL_VERSION`，id/revision/meta/source/tuning/capo/TPQ/parts/playback/slurs/tempo/key/time/rehearsal/history/unparsed/harmonies 原值（列表复制，不改输入）。
5. **冻结校验器第二道门**：调用**未改动的** `ScoreSemantics.validate`；有 ERROR 时返回 `admitted=false, score=null`、结构化 `validationIssues` 和 `score_validator_rejected`，不返回可接受候选；合法 WARN/INFO 保留返回。例：`alter=1` 但已证无印刷变音号，由 `ACCIDENTAL_REQUIRED` 拒，不自作主张补升号。
6. **冻结 schema 验收**：由独立 JVM 探针/证据脚本用参考 Draft202012Validator 验证实际候选 JSON；内部门槛不冒充外部校验。`S5ScoreJson`（412 行，验证专用确定性编码器）输出全部冻结字段名/枚举 wire 值/可选字段，无额外字段。**发现 D-092**：带非空 harmonies 的候选会被冻结 schema 自身缺失的 `$defs/pitch_step` 卡住；未改 schema/未绕路，记入台账，带和弦候选仍可交 S5 内部门槛+共享 validate 并完整输出，但暂不宣称通过 frozen schema。

依赖边界：`core:recognition` 新增纯 KMP 项目依赖 `core:semantic`（只调用未改动的共享 `ScoreSemantics.validate`），根 `build.gradle.kts` 的依赖白名单同步登记；`checkCoreDependencies` 通过。`ScoreSemantics`/契约源码未改。

## 3. v57 30 条端到端 + I-05/I-14 + 字段测试

- **`S5EndToEndAcceptanceTest`：S5CTX-01..29（29 条）**，全部走 `S5CandidateScoreAssembler`，不只调 Phase A/B 组件。覆盖：正例/无上下文/缺失 vs 显式空/版本常量/score_id/revision/meta/source/tuning/capo/TPQ/parts/发声换算/精确 tick 与 grace 0/小节时序/history/占位阻塞/playback 已证空与结构/跨页 tie+slur/调号拍号/速度排练和弦/无损账本/跨系统全局 ID/pending 三类保留与 pending review/页系统小节顺序覆盖/观察不改写/全部可选 Event 属性/确定性不改输入。
- **`S5SchemaValidationTest`：S5CTX-30（1 条）**，JVM 测试真实生成候选、调 Python `jsonschema 4.26.0` Draft202012Validator 加载冻结 score+event schema；实际通过最小候选 `fdf957f0…99c3` 与事件全可选字段候选 `f8e6a89d…948f`（含 grace_type/grace_slash/grace_steal_time/techniques/dots/articulation/ornament/dynamics/velocity/stem/fingering 等），0 errors。带和弦候选 schema 被 D-092 阻断。
- **`S5AcceptanceSupplementsTest`：I-05、I-14 2 条**。I-05：显式显示号 `0/1/1/12a/13` 原样映射到 index 0..4、重复显示号合法、缺号拒绝；I-14：harmonies=null 拒绝、空无凭据拒绝、已证空 null 输出；已映射和弦保留；只有原谱 harmony 原文而无结构化映射时留在 `unparsed_nodes`，未丢弃/未猜写。
- **`S5EventPropertyEvidenceTest` 10 条** + `S5ScoreAssemblySmokeTest` 1 条：Missing/未证明/空列表/grace 专属字段/数值范围/技巧子范围/指法范围/组证据一致/重复缺失引用/F-03 tie 与 hammer 右指冲突/合法 hammer 通过/非法指板 frame 拒绝。

实际执行（本机 JDK 21、Android SDK）：`:core:recognition:jvmTest` **21 套件 / 258 测试 / 0 失败 / 0 error / 0 skipped**（v64 215 + 新 43）；`:tools:recognition-cli:test` **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有，未加 CLI 功能）；`:core:recognition:compileKotlinJvm`、iOS arm64、iOS simulator arm64、Android main、`checkCoreDependencies` 通过；`contracts/validate_schemas.py` 既有 5 schema 仍通过。**未跑 native/Android 测试**（D-090 既有 commonTest JVM-only `.format` 未修），不宣称三端金字节实跑、不联网/调模型、未生成真实识别结果/AcceptedPage/证据包/MusicXML。

## 4. 独立证据

[evidence/route-detector-2026-12-22-v65-s5-candidate-assembly](evidence/route-detector-2026-12-22-v65-s5-candidate-assembly/README.md)：`audit_s5_candidate_v65.py` 只读解析本轮 JUnit XML、验证两个候选 JSON 的冻结 schema 0 errors、断言冻结 3 文件 SHA 未变、从 JUnit 提取 S5CTX-01..30 全部通过、I-05/I-14 通过，并再次构造最小候选+一个合法 HarmonyMark 的实例复现 D-092。报告 `s5-candidate-v65-audit.json` SHA-256 `02d3fa688d5f554d0711801af576a200198281e733d314ad2819774d4dd3e9b8`；仓库根和 `/tmp` 两次运行 stdout 逐字节相同。为如实记缺陷，D-092 已在 `docs/DEFECTS.md` 登记且**未修**。

## 5. 边界与下一轮（v66）

尚未做、不得冒充：真实上游 S1–S4/AcceptedPage/页 finalizer→S5 显式上下文与页证据的适配搬运；显式上下文/已证空凭据的真实宿主来源；完整 Observation 到只辅助证据的管线；完整无损账本上行业务路径；带和弦候选的严格 schema 验收受 D-092 阻挡；旧 `FailClosedScoreAssembler`/CLI/产品未切；未修任何既有缺陷，D-046–D-091 保持，新 D-092 未修。**当前产品仍不能从真实扫描自动生成 Score；本轮新候选合成器只是内部 S5 阶段。**

**下一轮 v66（不等确认）**：进入 V21-501 Phase D——先做真实上游到 `S5ScoreEvidence`/`S5ScoreAssemblyContext` 的只读字段适配审计与可确定的纯 KMP 适配器：从已验证的页/行/页结果证据中搬运真实可证字段（页/系统/小节身份、精确有理数、voice 绑定、显式印刷事实、已核关系/标记/pending/violation/unparsed 原文），对缺失/冲突/无法映射的字段保持阻塞并保留原文；不改变冻结契约、旧 finalizer/S4/runner/CLI/产品路径，不给真实识别补默认小节/节奏/声部/标题，不用 v45 占位数据造成功 Score。待真实上游适配可证且通过同一 30+2 验收/整页证据后，才评估切 FailClosed；D-092 按台账留待统一修复阶段，不越界修。
