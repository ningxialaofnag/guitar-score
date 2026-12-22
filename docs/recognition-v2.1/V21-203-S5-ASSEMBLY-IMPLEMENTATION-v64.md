# V21-203 / S5 · V21-501：Phase B 关系与作用域核验（v64，第二部分）

日期：2026-12-22。计划出处：[v63 §5 下一项](V21-203-S5-ASSEMBLY-IMPLEMENTATION-v63.md) / [ROUTE-v2.3 §69](ROUTE-v2.3-SYMBOL-DETECTOR.md)：补齐 Phase B 剩余纯语义门槛——跨页/跨系统 tie/slur 成对映射与悬空/断链拒绝、playback/marker 作用域核验、无损账本形状检查。

> **状态：Phase B 已补齐纯语义门槛，但仍不能产 Score。** 本轮新增纯 KMP `S5RelationSemantics.kt`、`S5ScopeSemantics.kt` 与 17 条单测（8 条关系 + 9 条作用域），**未改冻结契约**，未改既有 `ScoreAssembler`/`FailClosedScoreAssembler`、页 finalizer/bundle、runner、S4、CLI 或产品路径，未生成 `Score`/`Measure`/`Voice`/`Event`/MusicXML。v57 的 30 条 S5 端到端测试仍全部 `executed=false/passed=null`（**0/30**）；17 条是 Phase B 组件单测，不冒充端到端验收。

## 1. 关系语义（`S5RelationSemantics.kt`，260 行）

新增 S5 内部类型：`S5LocalNoteRef(pageIndex, systemIndex, localEventId)`、`S5TieEvidence(tieGroupId, from, to)`、`S5SlurEvidence(slurId, from, to, kind)`、`S5RelationResolutionResult(admitted, slurs, tieStates, slurIdsByNoteId, rejections)`。

入口 `S5RelationSemantics.resolve(context, measures, events, ties, slurs)`：

1. **先过事件解析**：内部调用 `S5PageSemantics.resolveEvents`，失败原样返回其拒绝。`ties=null` → `missing_tie_evidence`，`slurs=null` → `missing_slur_evidence`；显式空表才是"已核没有"（与 measures/events 同口径）。
2. **端点映射**：`S5LocalNoteRef` 的页/系统必须非负、局部事件 ID 非空，映射到 `S5StableIds.noteId`；找不到 → `tie_endpoint_not_found`/`slur_endpoint_not_found`（悬空引用），非法坐标/空 ID → `invalid_note_reference`。不从未知几何弧或相邻同音猜测配对。
3. **延音线（F-03，独立于连音线）**：每条边必须显式给非空 `tieGroupId`（否则 `missing_tie_group_id`）；起止不能同一个音（`tie_self_reference`）；两端必须是有声音符（`tie_endpoint_is_rest`）；两端书写 `step/alter/octave` 全相同（`tie_written_pitch_mismatch`，不使用等音/发声音高替代）；起点按最终事件顺序必须早于终点（`tie_order_invalid`）。
4. **延音链**：每个音至多一条出边/一条入边（重复 → `tie_conflict`）；中间音可同时是前边终点和后边起点，但两条边必须同组（不同组 → `tie_group_conflict`）；同组边按事件顺序必须是连续链（前边终点 = 后边起点），断开 → `tie_chain_broken`；不自动补配、拆组或延长。通过后产出 `tieStates: Map<noteId,TieState>`：首端 `start=true,stop=false`，中间两端都为 true，尾端 `start=false,stop=true`，同链共享提供的 `tie_group_id`。单边链合法；跨页链按全局事件顺序拼接。
5. **连音线**：`slur_id` 非空（`missing_slur_id`）且全表唯一（重复 → `duplicate_slur_id`，不去重）；`kind` 显式非空（`missing_slur_kind`）；两端必须存在、非同一音、非休止符；起点在最终事件顺序必须早于终点（`slur_order_invalid`）；两端发声音高相同 → `slur_same_pitch`（F-03 要求同音用延音线，不能伪装连音线）。通过后产出冻结值对象 `List<Slur>`（按 `slur_id` 排序，仅作声明值使用，不构造 Score），并把 `slur_id` 同时加入起点和终点的 `slurIdsByNoteId`（与 MusicXML 导入把 `slur_ids` 挂两端一致，排序去重）。
6. **与 Phase A 显式声明交叉核对**：页上连音线证据映射后的 `List<Slur>` 必须与 `context.slurs.items`（按 `slur_id` 规范化排序后）逐项相等——ID、端点、kind 任一不同或任一方多/少 → `slur_context_mismatch`。不替换已核验上下文、不静默丢差额；顺序不同但集合相同可以通过。延音线状态只在 `tieStates`，不会写进 `slurIdsByNoteId`，两套结构保持分离。
7. 任一拒绝则 `admitted=false`，`slurs=[]`、`tieStates={}`、`slurIdsByNoteId={}`，无半成品。输入不修改；同输入同输出。

## 2. 作用域与无损账本形状（`S5ScopeSemantics.kt`，192 行）

入口 `S5ScopeSemantics.validate(context, measures)` 先过 `scheduleMeasures`；失败返回 `admitted=false, measureCount=0` 及原拒绝。通过后按已排程小节数量/实际时长检查显式上下文；任一问题最终 `admitted=false, measureCount=0`、无部分接受。**不改变 context 或 measures，不自动重排/补默认值**。

- **playback_map（作者结构，不是展开输出）**：
  - repeats：起止必须在 `0 until measureCount`（`repeat_out_of_range`），起点 ≤ 终点（`repeat_invalid_range`），`times ≥ 2`（`repeat_invalid_times`）。
  - voltas：`volta_group_id` 非空（`invalid_volta_group_id`），`pass_number ≥ 1`（`volta_invalid_pass`），范围存在（`volta_out_of_range`），起点 ≤ 终点（`volta_invalid_range`）。
  - jumps：`from` 与任一非空 `target/fine/coda` 必须存在（`jump_out_of_range`）；`D.C./D.S.` 必须有目标小节（`jump_target_missing`）、目标不能是自身（`jump_target_is_source`）、必须声明 fine 或 coda（`jump_no_termination`，不默认全曲末尾）；`To Coda` 必须有 target 或 coda（`to_coda_target_missing`）。`Fine`/`Coda` 只查范围。更深的展开不变量（二房归属反复、重叠、反复/跳转循环与终止校验）仍由**未改动的**既有 `ScoreSemantics.validate` 在 Phase C 作为第二道门检查，本轮不冒充已过。
- **tempo_map**：`measure_index` 必须存在、`tick_in_measure` 在 `[0, durationTicks)`（按实际时长，弱起 1/2 小节只有 0..239）；`bpm` 必须有限且 >0（`invalid_tempo_bpm`）；列表按 `(measure_index,tick_in_measure)` 非降序（`marks_out_of_order`）。`text` 可空，不要求空值证明（可选文字）。不自动换 TPQ/不猜速度。
- **key_signatures**：小节存在、`fifths ∈ -7..7`、同一小节只能一个（`duplicate_key_signature_measure`）、按 `measure_index` 非降序（`marks_out_of_order`）；`mode` 已是枚举。不默认 C/Am。
- **time_signatures**：小节存在、`beats ∈ 1..64` 且 `beat_type ∈ {1,2,4,8,16,32,64}`（`invalid_time_signature`）、同一小节只能一个（`duplicate_time_signature_measure`）、按 `measure_index` 非降序；不默认 4/4，不根据拍号反推弱起时长。
- **rehearsal_marks**：小节存在、`text` 非空白（`invalid_rehearsal_text`）、按 `measure_index` 非降序；同一小节多个排练记号允许（不臆造唯一性）。
- **harmonies**（冻结 Score 可选，但 S5 上下文必填/已证空）：小节存在、`tick_in_measure ∈ [0,durationTicks)`、`text/kind` 非空白、`root_alter ∈ -2..2`、非空 `bass_alter ∈ -2..2`（`invalid_harmony`）、按 `(measure_index,tick_in_measure)` 非降序。不从和弦文字猜结构化字段；`context.harmonies` 仍是显式列表，缺省不能被当作已证没有（Phase A 已拦）。
- **unparsed_nodes 无损账本形状**：`node_id`/`reason` 非空白、`order_index ≥ 0`、`source_format ∈ {musicxml,midi,image,manual}`（`invalid_unparsed_node`）；`node_id` 全表唯一（`duplicate_unparsed_node_id`）；`raw_fragment` 不得为空/纯空白（`empty_unparsed_fragment`，禁止摘要化或空串冒充原文）。本轮不检查"同一 parent_path 下 order_index 从 0 连续"，因为冻结 `UnparsedNode` 没有文档/页字段，无法区分不同页共享同一父路径；此项留 Phase C 结合页证据再核，不把未检查说成已检查。

## 3. 本轮落到的 v57 / v61 义务（仍为组件级）

- S5CTX-20 的跨页/跨系统 tie/slur 成对映射、悬空/未闭合（未知端点/断链/多边冲突）、同音转延音不伪装连音、两端 `slur_ids` 及 `tieStates`：`crossPageTieChainProducesStatesForEveryEndpoint`、`tieRejectsDangling...`、`tieChainsReject...`、`slursMapBothEndpoints...`、`slurRejectsMissing...`、`slurDeclarationsMustExactlyMatchVerifiedContext` 已覆盖核心规则；空只能已证没有由 `explicitEmptyTieAndSlurEvidenceIsAcceptedButMissingEvidenceIsBlocked` 覆盖（Phase A 仍管 context.slurs 空证明）。
- S5CTX-19 的反复/二房/跳转引用全局小节范围、方向与必要目标：`playback...` 三条测试覆盖本层范围/方向/最低目标规则；展开级不变量仍待 Phase C 的既有 validator。
- S5CTX-21 的拍号/调号/速度标记作用域（存在小节、tick 落实际小节内、声明值/重复/顺序）：`tempoMarks...`、`keyTimeAndRehearsalMarks...`、`pickupMarksAreCheckedAgainstActualMeasureDuration`、`harmonies...`。
- S5CTX-23 的无损账本条目形状（原始片段非空、来源与顺序、原因、唯一 id）：`unparsedLedgerRequiresIdentityNonemptyRawFragmentAndKnownFormat` 覆盖输入账本形状；**上游客到账本的真实映射/未知内容搬入尚未接线**。
- I-14 和弦显式存在性/已证空在 Phase A，本轮额外具体验证了和弦的小节/tick/text/kind 范围；**端到端 Score schema 验收仍无**。I-05 仍只有 v63 的组件单测。

## 4. 验证（实际执行）

```bash
./gradlew :core:recognition:jvmTest :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain \
  checkCoreDependencies --console=plain
./gradlew :tools:recognition-cli:test --console=plain
```

- `:core:recognition:jvmTest`：**16 套件 / 215 测试 / 0 失败 / 0 error / 0 skipped**（v63 基线 14/198 + 新 `S5RelationSemanticsTest` 8 条 + 新 `S5ScopeSemanticsTest` 9 条）。
- `:tools:recognition-cli:test`：**7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有，未新增/改动 CLI 行为）。
- `compileKotlinJvm`、`compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` 全部通过；仅既有无关编译警告。
- 关系 8 测试：跨页三音延音链三类端点状态与组号；显式空 vs 缺失；悬空/缺端点/自连/休止符/错拼写/反向/空组/非法坐标；断链/双出边/双入边/跨组中间音/两条独立链；连音映射两端与 `slur_ids`；未知端点/自连/反向/同音/缺 kind/缺或空 ID/重复 ID/休止符；与 context 的缺/多/kind 不符/顺序无关；声明调弦不改关系语义。作用域 9 测试：空声明通过；合规 playback；repeats/voltas/jumps 各类拒绝；tempo tick/范围/bpm/顺序；harmonies 范围/文字/升降/顺序；key/time/rehearsal 值/重复/顺序/范围；弱起按实际时长；unparsed 账本形状；无效 measures/上下文 fail-closed。
- **未执行 native/Android 测试**（D-090 既有 JVM-only `.format` 未修，本轮不碰）；未联网/调模型、未生成真实识别结果/Score/MusicXML/AcceptedPage/证据包、未跑 schema 探针，不宣称 S5/自动校核/准确率/速度/K1–K6。

## 5. 下一轮计划（v65，不等待用户确认）

1. **进入 Phase C：从 Phase A + B 到候选冻结 `Score`**。先补齐 Phase C 所需的其余 Event 字段证据策略（例如 `dots/grace_type/grace_slash/stem_direction/beam_group_id`、articulations/ornaments/techniques/dynamics/velocity、fingering 字段等：已核验值显式携带，未提供 vs 明确没有/不适用必须区分；冻结可选字段的 `null` 不能冒充已核未映射），不修改 schema/IDL。
2. **纯 KMP 候选合成器**（新 S5 文件，内部类型，不改 `FailClosedScoreAssembler`/`ScoreAssembler`）：用 Phase A resolved version/tuning/capo/TPQ/parts/source/history/playback/maps/unparsed，加 Phase B schedule+events+relations，构造冻结 `Score/Measure/Voice/Event`；保持键/引用/排序/确定性，不产半成品。先过内部全部门槛，再交**未改动**的 `ScoreSemantics.validate` 及冻结 `score.schema.json` 验收；失败只给结构化问题，不返回可接受 Score。
3. 逐条落 v57 30 条 S5 端到端测试与 I-05/I-14 两条补验收，按真实执行更新 `executed/passed`；在全部通过前 `FailClosedScoreAssembler` 仍恒 `score=null`，CLI/产品路径不改，不宣称 S5/自动校核/准确率/速度/K1–K6。

## 6. 边界与提交

- 新增代码：`S5RelationSemantics.kt`（260 行）、`S5ScopeSemantics.kt`（192 行）、`S5RelationSemanticsTest.kt`（356 行）、`S5ScopeSemanticsTest.kt`（250 行）。本文件与代码分开提交。
- 未做：冻结对象构造、与既有校验器/schema 的实际接入、真正上游（页 finalizer/LineResult/S1–S4 证据）到 S5 显式证据类型的映射与观察管线、其他印刷属性与完整无损上行、展开级 playback 不变量（留给既有 validator 第二道门）、30 条端到端及 I-05/I-14 端到端。**不把本轮 215/26 或 v57 0/30 写成 S5 通过。**
- 新登记产品缺陷：0；D-046–D-091 保持。未改目标/路线/契约/阈值/模型/产品，未联网。
