# V21-203 / S5 · V21-501 显式上下文与 G1/G2 待批提案（v57，只读）

日期：2026-12-22。计划出处：[ROUTE-v2.3 §62](ROUTE-v2.3-SYMBOL-DETECTOR.md) / v56 的下一项：「只读细化 G1/G2 显式上下文提案（字段/合法来源/缺失拒绝/测试），不猜默认、不产 Score」。

> **状态：只是提案，不是新契约、不是实现、不是用户批准。** 本轮只读冻结 `Score`、事件 schema、`LineResult 1.1`、现有 KMP/旧管线语义，产出字段来源表、拒绝条件和 30 条**待实现**测试。未改 KMP/契约/规则/阈值/producer/模型/产品，未生成或验证一份新的真实/合成完整 `Score`，未接模型/联网。G1/G2 仍待用户裁定。

## 1. 本轮核实的起点

- 冻结 `contracts/schema/score.schema.json`：顶层 **19 个属性、18 个必填**，仅 `harmonies` 可选；必填为 `version, score_id, score_revision, meta, source, tuning, capo, ticks_per_quarter, parts, measures, playback_map, slurs, tempo_map, key_signatures, time_signatures, rehearsal_marks, revision_history, unparsed_nodes`。约束示例：`capo` 0..24，`ticks_per_quarter` 24..3840，`score_id` 非空，`score_revision ≥ 1`，`parts` 至少一项，`voice.part_id` 非空，`start_tick/duration_ticks ≥ 0`。
- 冻结 `contracts/schema/event.schema.json` 有 **32 个必填属性**。必填不等于都非空：`pitch_midi/step/alter/octave` 等可为 null，空数组也可能合法；但「类型允许空」不能证明「来源已确认没有」，更不能覆盖缺失/未映射。
- 现有 `RecognitionServices.kt` 的 `ScoreAssembler` 只有一个 `assembleScore(pages: List<AcceptedPage>): AssembledDraft`；core 内 **0 个** `ScoreAssemblyContext`/输入 DTO，现有唯一实现 `FailClosedScoreAssembler` 恒返回 `score=null`。v56 的四个 `policyGaps` 仍是 `score_identity_and_revision`、`instrument_setup_and_parts`、`performance_and_notation_maps`、`written_to_sounding_and_tick_conversion`。
- `PitchCodec.kt` 明确区分书写与发声：`step/alter/octave/pitch_name` 保存**谱面书写拼写**，`pitch_midi` 才是**发声音高**；不能从 sounding MIDI 反推 `pitch_name`，否则降号拼写和谱号八度位移会丢。
- `LineResult 1.1` 的 `duration/onset` 是 quarter=1 的精确有理数字符串（现有 S3 `TYPE_DURATIONS`：quarter=1、eighth=1/2、32nd=1/8），可为 null；`barline_end` 含 `unknown`，`measure.attributes` 可为 null。v45 的 4 行/266 事件仍为占位小节/空节奏，仅有 5 条 accidental 观察，不能作为 Score 输入。**v45/p000 已见诊断样本；本提案不宣称真实识别准确率/K1–K6。**

机器核对见同目录证据报告 `baseline`：18 必填全部被下面的来源表覆盖、事件 32 必填、当前上下文类型 0、待实现测试 30、本轮新执行测试 0。

## 2. 建议的边界：显式提供，缺失就拒绝

建议后续给纯装配器一个显式上下文（名称/结构待批）：凡不是从已验收页语义推导的事实都由调用方/宿主逐项给出；每个值可追溯来源。**「未提供」与「明确没有/为 null」必须分开**：清单缺失、未知、未解析、尚未识别都不是空集合或零。建议任何尚不能确定的全局政策、语义或关联都阻止产出 `Score`，先返回带定位的阻塞原因；不靠「先产一份空壳，稍后补」。

上下文至少覆盖四组：身份/修订/来源、乐器与声部设置、时钟与音高换算、必须由用户/已核谱面提供的演奏法/结构事实。源文件、修订历史和原始段落等由宿主提供；纯 KMP 装配不读时钟、文件系统或模型。

## 3. 18 个必填 Score 字段的字段级提案

| Score 字段 | 建议合法来源 | 缺失/冲突时的建议动作 |
|---|---|---|
| `version` | core 的 `MODEL_VERSION` 合同常量（**此项政策也待批**，不由调用方随意填） | 未批准不固化；实现后只输出冻结模型版本，不从识别输出抄 |
| `score_id` | 乐谱库/调用方显式稳定标识 | 缺失或空串拒绝；不由页号、标题、随机数或时间生成 |
| `score_revision` | 乐谱库/调用方显式修订号 ≥1 | 缺失/非法拒绝；纯装配器不自动自增 |
| `meta` | 调用方显式 `ScoreMeta` | 整个对象缺失拒绝；显式提供时各字段可为 null；不把 OCR 标题/作者猜进来 |
| `source` | 宿主导入事实：真实 provenance、type、source_file_ref、raw_assets | 不用占位 ref/假哈希；本识谱路径建议仅 `provenance=omr`，无真实导入事实则阻塞 |
| `tuning` | 用户选定预设或明确自定义的**完整六弦快照**，本轮只接受显式值 | 缺失拒绝；未知 id 不得调用旧规则静默回退 `standard`；六弦 id/音高/名称须自洽 |
| `capo` | 用户乐器设置，显式整数 | 缺失拒绝；显式 0 才表示无变调夹；越出 0..24 拒绝 |
| `ticks_per_quarter` | 调用方/导入项目显式分辨率 | 缺失/越界拒绝；不自动选 480/960，不用拍号或时值反推 |
| `parts` | 明确编配：至少一个 `Part(part_id,name,instrument,staff_count)` | 缺失/空/重复 id/引用不存在拒绝；不按页数或默认古典吉他生成 |
| `measures` | 已接受页的真实小节/事件 + 已证小节起止时长 | 占位桶（每系统一个 number=0）、丢小节、起止时长缺失/不连续一律阻塞 |
| `playback_map` | 已证反复/一二房/跳转，映射为全局连续小节下标 | 任一 `barline_end=unknown` 或未解析即阻塞；`repeats/voltas/jumps` 空只能表示**已证没有** |
| `slurs` | 已解析的跨系统/跨页连音关系与 ID，含 kind | 悬空/未闭合/不明 kind 拒绝；空只能表示已证没有；不拿曲线候选当语义 |
| `tempo_map` | 已核速度记号/明确用户提供事实 | 当前无可靠 producer；缺来源或未映射不得以空数组冒充「全曲无速度标记」 |
| `key_signatures` | 已核每小节真实调号/变更，按已批作用域规则跨页延续 | 占位 G2/0、缺失/矛盾阻塞；不默认 C/Am 或只写首行猜全曲 |
| `time_signatures` | 已核真实拍号与变更，按已批作用域规则延续 | 占位 4/4、缺失/矛盾阻塞；不由小节长度倒推填默认 |
| `rehearsal_marks` | 已核排练记号/明确用户标注 | 无 producer；不把任意文字类别当排练记号；缺失不从其他文本猜 |
| `revision_history` | 宿主乐谱库审计历史或真实初次创建记录 | 纯装配不造时间戳；缺历史时按待批初始政策处理（可能允许显式空，不可把缺输入当空） |
| `unparsed_nodes` | 上游无损账本：原片段、父路径、顺序、来源格式、原因 | 缺原片段/路径/顺序拒绝；未知文字或符号不得丢弃后以空数组冒充完整 |
| `harmonies`（可选） | 已核和弦符号/结构化来源 | 当前无来源；不得把已见和弦文字静默丢掉。合法省略不等于已证原谱没有和弦 |

重点是：上表不是「自动补齐默认值」。除建议的 `version` 常量派生外，所有条目都需要显式来源；`measures` 等来自上游语义而非调用方口述；在批准之前连 `version` 派生也没有实现。

## 4. 事件级换算：三类高风险提案（均待批）

1. **书写 → 发声。** 只从 `LineResult` 已验收的语义音高取书写 `step/alter/octave`；`pitch_name` 保持书写名。建议公式：`writtenMidi = 12*(octave+1)+pc(step)+alter`，`soundingMidi = writtenMidi + writtenToSoundingSemitones + capo`。`writtenToSoundingSemitones` 每个声部显式给出且**不含 capo**，避免重复加；不默认古典吉他 -12，不从音符推断变调夹。越出 0..127 或政策缺失即拒绝。休止符的音高字段均 null。合法但未批准的奏法/八度移位等不得借公式静默写入。
2. **时值/时刻 → tick。** `onset_tick`/`duration_tick` 只在显式 TPQ 下把 quarter=1 的有理化简后计算 `分母 × tick = 分子 × TPQ`；不能整除即拒绝，**不四舍五入**；装饰音 `duration_tick=0`。`type/dots/tuplet` 与 duration 冲突按 S3/后续已批语义规则报告，不用 type 覆盖 duration。小节 `start_tick/duration_ticks` 需要已证小节实际时长与弱起，不能只按拍号算、也不能用最大事件结束时刻或空白时长猜。
3. **声部与时间位置。** `part_id/staff_index/voice_index` 由显式编配和上游确定 voice 建立；`unspecified`、空 voice、默认 staff=1 都不足以构成确定声部。每小节事件按 `(onset_tick,note_id)` 稳定排序；同一小节相同 voice_index 同属 part/staff。`measures[].number` 是显示名（可带后缀），`measure_index` 才连续地址；二者映射也要有已证来源。

因果链必须是「显式设置 + 已核谱面事实 → 换算 → 新对象」，不修改输入 `LineResult`/证据，也不把 5 条 accidental 观察自动写成最终 alter 或 `accidental_display`（Q-01 已定观察只作辅助可见证据）。

## 5. ID、跨页关系和无损账本

- **全局唯一稳定 ID（提案）：** 各 LineResult 局部事件 id 可重复（v19 已见）。装配前需建立可追溯映射，如按系统/页命名空间生成全局 `note_id`，并同步改写 tie、slur、chord/beam 引用；同输入同输出。不得直接拼接导致重复，也不得给引用目标编造新音。该命名/映射形态及是否保留原 id 为待批项。
- **跨页 tie/slur：** 先用语义起始/结束事件按已批规则配对；跨系统/页悬空、同时多义、只有几何弧候选都阻塞。延音线是事件 `TieState`，连音线是全局 `Slur`，两套结构不可合并（F-03）。`hammer_on/pull_off` 后续还须过既有同弦/右手指法约束。
- **空集合语义：** `repeats/voltas/jumps`、`slurs`、`tempo_map`、`key_signatures`、`time_signatures`、`rehearsal_marks`、`unparsed_nodes` 若为空，必须带「已完成的核验/账本」证明没有，而不是从未识别/漏产/无该字段变成没有。
- **未知不丢：** `texts`、`unknown_symbols` 及尚无 Score 映射的 observations/事件属性，要么映射到有语义的字段，要么进入带原片段的无损 `unparsed_nodes`；目前 DTO 未提供原片段/路径/顺序时只能阻塞，不能把描述串充当原片段。可空可选属性也同理：上游确实有内容就不许静默丢。

## 6. 30 条待实现测试（本轮未执行，不是通过）

完整逐条预期在证据 JSON 的 `planned_tests_not_executed`；`executed=false, passed=null`。分组覆盖：

| 组 | 用例编号 | 将来要证明的事 |
|---|---|---|
| G1 正例/存在性 | S5CTX-01..04 | 完整显式上下文（将来有合格上游时）才可正例；缺上下文/缺字段 vs 显式空分开；版本常量政策单独批 |
| G1 身份与来源 | S5CTX-05..08,16 | 稳定 id/修订不自造；OCR 不写 meta；真实导入 source/hash；历史时间戳由宿主给 |
| G1 乐器与时钟 | S5CTX-09..12,14..15 | 定弦不回退、capo 0 显式、TPQ 自选禁止/区间、parts 不合成、tick 不可整除拒绝、小节时序不猜 |
| G1 音高 | S5CTX-13 | 换算政策缺失拒绝、不加两次八度/capo、书写名不反推、越界拒绝 |
| G2 缺失语义 | S5CTX-17..19,21..22,27..28,30 | 占位数据、unknown 终止线、房/跳转、调号/拍号、标记与观察、可选属性丢失均不被默认掩盖；未来正例须过冻结 schema |
| G2 关系/完整 | S5CTX-20,23..26,29 | 跨页 tie/slur、重复局部 ID 重写、无损 unparsed、pending 保留、顺序覆盖、确定性与不改输入 |

验收态度：只写测试计划不算完成；将来实现时每个拒绝都要有机器可读原因码和定位（页/系统/小节/事件/上下文键），不能只给笼统 blocked。此表不把现有 172 个 JVM 测试或 26 个 CLI 测试改名算作新测试。

## 7. 待用户决定（建议，不代表已批）

- **G1-A 身份/说明：** 接受 `version=MODEL_VERSION` 的 A0 派生，其余身份/meta/source/revision_history 全部显式由宿主提供，是否同意初始历史是否可空另明确。
- **G1-B 乐器/编配：** 接受 tuning/capo/TPQ/parts 全显式、不知 id 不回退、不合成默认吉他；接受上述书面→发声的 offset 口径还是要求别的换算（必须固定并具名）。
- **G1-C 时钟：** 接受有理数×显式 TPQ、必须整除；接受小节时序必须来自已证来源（不由拍号自动猜弱起）。
- **G1-D 版本/历史细节：** 版本常量政策、初次 `revision_history` 是否必须一条、显示小节号→Score `number` 映射细则，逐项批准后再实现。
- **G2-A 阻塞策略：** 建议任何未决/未识别/未映射事实阻止正式 Score（保留 pending/violation，不消音）；若允许「带警告出草稿」须界定与正式 Score 的边界，不能伪装 acceptance。
- **G2-B 关系/标识：** 接受按宿主/系统命名空间建立全局唯一 note_id 的可追溯映射并同步改写引用；明确跨页 tie/slur 配对与冲突拒绝规则。
- **G2-C 结构与标记：** 接受必需集合空=已证空、unknown/占位不空、未映射文字/符号进无损账本（缺原片段则阻塞）；明确各标记/调号/拍号作用域来源。

批准前不实现 `ScoreAssemblyContext`/真实字段换算、不改 `ScoreAssembler` 接口、不产 Score/MusicXML，不从旧 raw 分数或评测 99.62% 推断产品可用。

## 8. 证据与边界

- 证据目录：[`evidence/route-detector-2026-12-22-v57-s5-explicit-context-proposal/`](evidence/route-detector-2026-12-22-v57-s5-explicit-context-proposal/README.md)。脚本只读上述冻结文件及当前 KMP，并断言提案覆盖 18 个必填、无现成上下文类型、唯一现有装配实现仍恒 null；打印确定性 JSON。两次不同输出路径重跑逐字节一致，SHA-256 记于 README。
- 本轮无新代码、无新契约、无新真实结果/证据包/Score；无新产品缺陷，D-046–D-091 不变。G1/G2/Q-06 等仍待批；D-090 的 native 测试可移植问题未修，本轮不声称 native/Android 测试。
- **下一轮计划项（仍在 V21-501，批准前不越界）：** 对提案的 30 条测试做只读可表达性审计——仅用冻结 `score.schema.json` 的合成反例/结构规则，区分「schema 本身已能拒绝」与「必须由将来 S5 语义校验拒绝」的条件，并核对哪些案件当前没有合法上游；不改 KMP/契约/产品、不产真实 Score。
