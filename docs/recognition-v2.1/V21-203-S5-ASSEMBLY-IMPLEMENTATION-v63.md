# V21-203 / S5 · V21-501：Phase B 页→Score 语义（v63，第一部分）

日期：2026-12-22。计划出处：[v62 §5 下一项](V21-203-S5-ASSEMBLY-IMPLEMENTATION-v62.md) / [ROUTE-v2.3 §68](ROUTE-v2.3-SYMBOL-DETECTOR.md)：在 `core/recognition/.../assemble/` 增补 S5 显式页证据类型与纯函数，落小节时序/显示号、精确有理数 tick、书写→发声、书写名、印刷临时记号事实和跨页/跨系统稳定 ID 与 chord/beam 引用命名空间。

> **状态：Phase B 第一部分已实现，仍不能产 Score。** 本轮新增纯 KMP `S5PageSemantics.kt` 与 15 条新单测，**未改冻结契约**，未改既有 `ScoreAssembler`/`FailClosedScoreAssembler`、页 finalizer/bundle、runner、S4、CLI 或产品路径，未生成 `Score`、`Measure`、`Event`、MusicXML 或可接受证据包。v57 的 30 条 S5 端到端测试仍全部 `executed=false/passed=null`（**0/30**）；本轮 15 条是 Phase B 组件单测，不冒充端到端验收。

## 1. 新增类型（全部是 S5 内部工作类型，不是新契约）

文件：`core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5PageSemantics.kt`（543 行）。

| 类型 | 语义 |
|---|---|
| `S5QuarterDuration(numerator, denominator)` | 以四分音符为 1 的精确有理数（含 onset 与 measure/event duration），不转浮点、不自动化简成近似 tick。 |
| `S5PrintedFact<T>` | 印刷事实的三种状态：`Missing`（未核验）、`VerifiedNone`（已核验确实没有印刷）、`Present(value)`（实际印刷值）。输入字段为 `null` 与 `Missing` 一样阻塞；`VerifiedNone` 才映射为契约的 `null` 显示。 |
| `S5VoiceBinding(partId, staffIndex, voiceIndex)` | 一小节内声部↔`part_id`/谱表/声部号绑定。 |
| `S5MeasureEvidence(pageIndex, systemIndex, measureInSystem, displayNumber, durationQuarters, voices)` | 已核验来源小节：位置、显式显示号、显式实际时长（可弱起）、该小节声部绑定。字段默认可空/为负，用确定性拒绝区分缺失与非法。 |
| `S5MeasureTiming` / `S5MeasureScheduleResult` | 排程结果（仍不是冻结 `Measure`）：`measureIndex`、`number`、`startTick`、`durationTicks`、位置与声部；失败时 `admitted=false` 且 `measures=[]`，不给半成品。 |
| `S5EventEvidence` | 已核验事件输入：页/系统/行内小节位置、局部事件 ID、声部绑定、有理 onset/duration、`isGrace`/`isRest`、书写 `step/alter/octave`、`accidentalDisplay: S5PrintedFact<AccidentalDisplay>?`、局部 `chord/beam` 标签。**没有 observation 输入**；观察无法写入最终 alter 或显示记号。 |
| `S5ResolvedEvent` | Phase B 结果：全局 `noteId`、位置/`measureIndex`、`partId/staffIndex/voiceIndex`、`localEventId`、tick、`writtenMidi`、`soundingMidi`、书写 `pitchName`、书写拼写、最终 `accidentalDisplay`、rest/grace、命名空间化 `chordId`/`beamGroupId`。不是冻结 `Event`。 |
| `S5EventResolutionResult` | `admitted`、按契约顺序排序的事件、确定性拒绝列表；任一拒绝则事件列表为空。 |
| `S5StableIds` | `noteId = s5:p{page}:s{system}:e:{localEventId}`；`chordId`/`beamGroupId` 同规则使用 `c:`/`b:` 命名空间。 |

## 2. 已实现的纯函数与规则

### 2.1 `S5PageSemantics.scheduleMeasures(context, evidence)`

- **先过 Phase A 入口**：`S5ContextAdmission.check(context)` 不通过时原样返回其拒绝，不进入排程，所以缺上下文/缺字段不能被当成空/默认值。
- **来源顺序与覆盖**：输入列表必须严格按 `pageIndex`、`systemIndex`、`measureInSystem` 递增：首个必须是 `(0,0,0)`；同一系统内行内小节号连续 +1；换系统只能是同页 `system+1` 且 `measureInSystem=0`；换页只能是 `page+1`、`system=0`、`measureInSystem=0`。重复、跳页、跳系统、缺小节、乱序一律 `measure_order_gap_or_duplicate` 拒绝，**不重排后谎称成功**。
- **地址与时序**：`measureIndex` 按来源顺序赋 0 起连续；`startTick` 首小节为 0，之后累加前一已证小节的精确 tick。弱起只需显式给较短实际时长（如 `1/2`→240 tick @TPQ480），**不根据拍号推断完整拍数**；拍号一致性留给后续与既有校验器。
- **显示号**：`displayNumber` 非空来自已核验谱面；不从 `measureIndex` 反推，也不因重复而拒绝（反复/一二房下可重复，地址仍唯一）。`null`/空白 → `missing_measure_number`。显式证据若真的印着 `"0"` 且已核验，不在本层按字符串禁用；原始占位桶必须在进入本层前被拦（Phase C 接 producer 时核对）。
- **声部绑定**：每小节 `voices` 不得缺失或空；每个绑定的 `partId` 必须存在于显式 `parts`，`staffIndex` 在 `0 until staff_count`，`voiceIndex ≥ 0`，同一小节三元组不得重复。
- **精确 tick**：`exactTicks` 将有理数先约分，再约去 `gcd(TPQ, denominator)`；剩余分母必须为 1，否则 `tick_not_integral`（**不四舍五入、不自动选/换 TPQ**）。乘积用 `Long.MAX_VALUE / reducedTpq` 预先检查溢出 → `tick_overflow`。时值必须显式且为正；denominator ≤0、负数分别给出原因。
- **零/缺失区分**：`durationQuarters=null` → `missing_rational`；`num=0` 的非装饰音时值 → `zero_duration`；denominator=0 → `invalid_rational_denominator`。

### 2.2 `S5PageSemantics.resolveEvents(context, measures, evidence)`

- 内部重新调用 `scheduleMeasures`，排程失败原样失败；`evidence=null` 是 `missing_event_evidence`，显式空列表允许表示该批已核验事实中无事件（仍不产 Score）。
- **事件→小节/声部**：按 `(pageIndex,systemIndex,measureInSystem)` 精确匹配已排程小节，否则 `event_measure_not_found`；事件的完整 `S5VoiceBinding` 必须等于该小节声部绑定之一，否则 `unbound_or_unknown_voice`；缺 `voice` 为 `missing_voice_binding`。
- **区间**：onset 必须 `≤ measure.durationTicks`，结束 `onset+duration` 必须 `≤ measure.durationTicks`，越界分别 `event_onset_outside_measure`/`event_exceeds_measure`，不截断时值、不挪音。
- **装饰音**：`isGrace=true` 时 duration 必须显式存在且分子为 0（`0/n` 均可）→ 输出 `durationTick=0`；非零 → `grace_duration_not_zero`；缺 duration → `missing_duration`。普通音显式 0 → `zero_duration`。休止符不能是装饰音 → `rest_cannot_be_grace`。
- **休止符**：`step/alter/octave` 必须都为 `null`（否则 `rest_has_spelling`）；`accidentalDisplay` 仍须显式给 `VerifiedNone`（缺/未核验各拒绝），`Present` → `rest_has_printed_accidental`；输出 pitch/name/written/sounding 均 null。
- **有声音符**：`step/alter/octave` 必须都非空；`alter ∈ -2..2`、`octave ∈ -1..9`（冻结 event schema），`writtenMidi = 12*(octave+1)+pc(step)+alter` 须在 0..127；否则 `missing_written_pitch`/`written_pitch_out_of_range`。
- **发声音高**：只按显式声部偏移与 capo 加一次：`soundingMidi = writtenMidi + writtenToSoundingSemitonesByPart[voice.partId] + capo`；越 0..127 → `sounding_pitch_out_of_range`。偏移表缺失/不对应声部由 Phase A 拦；此处仍有 `missing_part_pitch_policy` 兜底。**不默认古典吉他 -12、不重复加八度或 capo、不读 tuning 去猜移调**；tuning 已在 Phase A 解决，留给后续记谱/指法。
- **书写名**：按 `PitchCodec.writtenName` 同规则：`step` + `alter` 个 `#` 或 `-alter` 个 `b` + 原始 octave（如 `B#3`、`F#4`、`C##4`、`Bbb3`、`D-1`）。由书写拼写生成，**绝不从 sounding MIDI 反推**（测试中 B#3 与 C4 同为 sounding 60，名字仍是 B#3）。因 `PitchCodec` 在 `core:musicxml` 是 internal 且 recognition 不依赖该模块，这里在 commonMain 复现同一规则并用单测固定，不改 `PitchCodec`/不增模块依赖。
- **印刷临时记号**：只认 `S5EventEvidence.accidentalDisplay` 的显式事实。`null` → `missing_printed_fact`，`Missing` → `unproven_printed_fact`；`VerifiedNone` → 最终 null（即使 `alter=+1` 表示调号继承，也**不会自动画出升号**）；`Present(x)` → 原样成为最终 `accidentalDisplay`。若 `Present(x)` 的绝对变化量与书写 `alter` 不一致（natural=0/sharp=+1/flat=-1/double_sharp=+2/double_flat=-2）→ `printed_accidental_alter_mismatch`，**不自动改 alter 来迁就观察或显示记号**。本轮未定义任何 observation 输入，从类型边界上排除自动改写。
- **稳定 ID**：局部事件 ID 缺失/空白 → `missing_local_event_id`；同一 `(pageIndex,systemIndex)` 内局部 ID 重名 → `duplicate_local_event_id`（不把不同小节同局部 ID 混为同一音）。不同页/系统的同名局部 ID 通过命名空间得到不同全局 `note_id`；同一输入同输出。`localChordId`/`localBeamGroupId` 非空则分别改写为 `s5:p{page}:s{system}:c:{local}` / `...:b:{local}`，空串拒绝；这是本轮已完成的引用改写部分。
- **输出顺序**：按 `(measureIndex, partId, staffIndex, voiceIndex, onsetTick, noteId)` 升序（每声部内 onset 升序、同 onset 按全局 note id），确定性、不依赖输入顺序；不修改输入列表。任一拒绝则整个 `events=[]`，不返回半份结果。

### 2.3 本轮落到的 v57 验收义务（仅组件级，不是端到端通过）

- S5CTX-13 的公式/不重复加 capo/书写名不反推/越界：`soundingPitchUsesExplicitPartOffsetAndCapoExactlyOnce`、`writtenPitchNameKeepsSpellingAndNeverComesFromSoundingMidi`、`outOfRangeOrIncompletePitchIsRejectedWithoutPartialEvents` 已覆盖核心规则。
- S5CTX-14 的精确有理数×TPQ 不取整、显式 0 装饰音：`eventTicksAreExactAndNeverRounded`、`graceNotesRequireExplicitZeroDuration`。
- S5CTX-15 的小节时序首 0 连续累计/弱起不猜：`scheduleAssignsContinuousAddressesTicksAndExplicitDisplayNumbers`、`scheduleRejectsMissingNegativeRoundedAndOverflowingDurations`。
- S5CTX-24 的局部 ID 重写/重复局部 ID 的全局唯一：`globalIdsAreStableNamespacedAndReferencesAreRewritten` 已覆盖事件与 chord/beam 命名空间。
- S5CTX-27 的观察不自动改写部分：`printedAccidentalFactsAreRequiredAndNeverInferredOrRewritten` 已证明 `VerifiedNone` 不会因 alter=1 画出升号、矛盾 `Present` 不会改 alter/显示，而是拒绝；**完整观察管线（LineResult observations→仅辅助）尚未接入**。
- I-05（显示小节号映射）已有组件单测：显式显示名、地址连续、重复 name 合法、缺名阻塞；**仍需 Phase C 的 Score→schema 端到端验收**。I-14（harmonies 可选省略≠已证没有）仅有 Phase A 上下文必填/已证空门槛，本轮未新增专门端到端测试，仍待 Phase C。

## 3. 边界：本轮明确没有做的事

- **没有构造任何冻结 `Score`/`Measure`/`Voice`/`Event`/`Slur`/`TieState`**，没有接入 `ScoreSemantics.validate` 或冻结 `score.schema.json` 验收，没有生成 MusicXML/AcceptedPage/完整证据包；`FailClosedScoreAssembler` 与旧 CLI/产品路径保持不变。
- **尚未实现**：跨页/跨系统 tie 与 slur 的成对解析、链完整性/悬空/未闭合拒绝，以及与 Phase A `context.slurs` 的交叉核对；反复/一二房/跳转的作用域与全局小节下标映射核验；调号/拍号作用域核验；完整无损账本（`unparsed_nodes`/可选印刷属性如 `dots`、`grace_type`、`grace_slash`、`stem_direction`、`beam` 等的保留与占位拒绝）；除 `accidental_display` 外的其他印刷事实（如附点/符尾/装饰音类型）；`unparsed_nodes` 从页到 Score 的映射；Phase C 的 `Score` 对象构造与既有校验器/schema 接入。
- Phase A 的 `playbackMap`/`tempoMap`/`keySignatures`/`timeSignatures`/`rehearsalMarks`/`harmonies`/`slurs`/`unparsedNodes` 目前仍只做存在性/已证空/形状检查，Phase B 还没有把它们与页事件/小节交叉核验；这部分留给下一轮，不声称已满足。
- v57 30 条 S5 端到端测试仍 `executed=false/passed=null`（**0/30**）；本轮 15 条新测试只覆盖 Phase B 已实现部分，不改任何已有测试/不把旧 183/26 或本轮 198/26 说成 30 条通过。没有新登记产品缺陷；D-046–D-091 保持，D-090（native 测试编译问题）仍未修。

## 4. 验证（实际执行）

环境：JDK 21（`/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home`），Android SDK `/Users/kevin/Library/Android/sdk`。

```bash
./gradlew :core:recognition:jvmTest :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain \
  checkCoreDependencies --console=plain
./gradlew :tools:recognition-cli:test --console=plain
```

- `:core:recognition:jvmTest`：**14 套件 / 198 测试 / 0 失败 / 0 error / 0 skipped**（既有 13 套件 183 条 + 新 `S5PageSemanticsTest` 15 条）。
- `:tools:recognition-cli:test`：**7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有，未新增/改动 CLI 行为）。
- `:core:recognition:compileKotlinJvm`、`compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` 全部通过；仅有既有与本次无关的 `ScoreAssemblyAudit`/`PitchLineEvaluator`/S4 测试编译警告。
- 新增 `S5PageSemanticsTest` 15 个 `@Test`：小节地址/起点/时长/弱起/重复显示号；缺失/负/零/不可整除/溢出有理数；顺序缺口/重排/缺显示号；缺/空/未知声部/越界谱表/负 voice/重复绑定；精确事件 onset/duration；装饰音显式 0；声部偏移+capo 只加一次；书写音名保拼写/不从 MIDI 反推；越界与缺失写音拒绝；印刷临时记号缺失/未核验/VerifiedNone/Present/矛盾；休止符字段与显示事实；全局 ID 命名空间/chord/beam 改写/重复局部 ID/空标签/确定性；事件排序；事件未找到/未绑定声部/越界；缺失证据与 Phase A 未准入 fail-closed。
- **未执行 native/Android 测试**（D-090 既有 `commonTest` 的 JVM-only `.format` 未修，本轮不碰）；三端原生测试未跑，不宣称三端测试金字节实跑。未联网/调模型、未生成真实识别结果，未跑 schema 探针，不把本轮单测当 S5 端到端。

## 5. 下一轮计划（v64，继续不等待用户确认）

1. **Phase B 关系与核验补齐**：在 `assemble/` 增补显式 tie/slur 关系证据与纯函数：以页/系统/局部事件引用建立跨页/跨系统 tie 链与 slur 声明，映射为全局 `note_id`；拒绝悬空端点、反向/自连、同音 slur（F-03 分离）、tie 书写拼写不一致/断链/组冲突；输出事件级 `TieState`（同链共享组、起止标志）与事件 `slur_ids`；与 `context.slurs` 显式声明交叉核对（不一致即阻塞，不替换上游已核验值）。仍不产冻结对象。
2. **Phase B 其余显式范围**：核验 `playback_map`（反复/二房/跳转引用全局小节范围、源/目标存在、unknown 不自动当真）与 `tempo/key/time/rehearsal/harmonies` 的 `measure_index`/`tick_in_measure` 作用域和顺序；把尚不能映射的原始内容保留到无损账本或阻塞，不静默丢弃；特别是可选印刷事实（`dots`/`grace_type`/`grace_slash` 等）缺事实与显式值的区分。
3. **Phase C（随后）**：把 Phase A 上下文 + Phase B 结果真正拼装成候选冻结 `Score`（仍不改 schema/IDL），先过内部门槛，再交未修改的 `ScoreSemantics.validate` 与冻结 `score.schema.json`；按 v57 30 条逐条落地并如实标记，补 I-05、I-14 端到端验收；全部通过前 `FailClosedScoreAssembler` 保持恒 `score=null`，不宣称 S5/自动校核/准确率/速度/K1–K6。

## 6. 代码与文档提交

- 代码：`S5PageSemantics.kt`（543 行）+ `S5PageSemanticsTest.kt`（461 行）。
- 本轮无新产品 D，D-046–D-091 不变；文档与代码分开提交，旧 v62 文档/证据保持原样。
