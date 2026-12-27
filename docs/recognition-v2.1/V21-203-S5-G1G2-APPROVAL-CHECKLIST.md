# V21-203 / S5 · V21-501：G1/G2 待批政策清单（v60，只读决策请求）

日期：2026-12-22。计划出处：v59 报告 §5 下一项 / [ROUTE-v2.3 §66](ROUTE-v2.3-SYMBOL-DETECTOR.md)：把 v59 的 **25 条 NEW**（冻结 schema 与既有 `ScoreSemantics.validate()` 都不报的盲点）按 G1/G2 决策分项整理为批准清单——每条写清**政策问题、建议选项、不批时的缺失行为/拒绝路径、对应 v57 待实现测试**；不实现、不产 Score。

> **状态：全部只是建议，`pending_user_approval`，没有任何一条被本文件批准。** 是否批准只能由用户明确回复。本轮未改 KMP/CLI/契约/规则/producer/模型/产品，未联网、未跑 Gradle、未执行任何 S5 测试，未造 Score/MusicXML/AcceptedPage/证据包。G1/G2 未批前继续 fail-closed（唯一实现 `FailClosedScoreAssembler` 仍 `score=null`）。

## 0. 怎么回

可以整批或逐项回复，例如：「批准 G1-A、G1-C；G1-B 的音高换算改为 …；其余暂缓」。未提到的项保持待批，不放宽、不实现。清单对应 v57 提案 §7 的七项（G1-A..D、G2-A..C），**不新增决策编号**；每项的建议口径来自 v57 §3–§5，本文件只做归并与逐探针对账。

机器可读证据：`evidence/route-detector-2026-12-22-v60-s5-g1g2-approval-checklist/g1g2-approval-checklist-v60.json`（SHA-256 `efe63c0dfe8ad2d5bb7f6cc813ce64752b3920a8263d40ba936d4408783ca05a`），脚本 `audit_g1g2_checklist_v60.py`（SHA-256 `1d07050acb446b050529d3c25ce1c1e458d99582978fd4b7ad03914dd443083c`）。脚本绑定 v59 报告 SHA-256 `8aa3dfe1…d5a973`、v57 提案 SHA-256 `471f52a3…1155b8`，断言 25 条 NEW 与清单 `probe_ids` 一一相等、每条归到唯一决策项且对应测试在 v57 30 条待实现计划中、v57 `approved=false/implemented=false` 且 30 条全 `executed=false/passed=null`；两次（仓库根与 `/tmp`）stdout 逐字节一致。

## 1. 一览：25 条 NEW 归入 7 项决策

| 决策项 | 范围 | 标题 | NEW 探针数 | 对应 v57 待实现测试 |
|---|---|---|---:|---|
| **G1-A** | G1 | 身份、说明与来源 | 5 | S5CTX-05, 06, 07, 08, 16 |
| **G1-B** | G1 | 乐器设置、编配与音高换算 | 6 | S5CTX-09, 10, 11, 12, 13 |
| **G1-C** | G1 | 时钟：有理数时值与已证小节时序 | 2 | S5CTX-14, 15 |
| **G1-D** | G1 | 版本常量、初始历史与显示小节号 | 3 | S5CTX-04, 16 |
| **G2-A** | G2 | 未决/占位阻塞策略 | 2 | S5CTX-17, 25 |
| **G2-B** | G2 | 全局唯一标识与跨页关系 | 1 | S5CTX-20, 24 |
| **G2-C** | G2 | 结构、标记作用域、空集合与无损账本 | 6 | S5CTX-18, 19, 21, 22, 23, 26, 27, 28 |

G1 合计 4 项/16 条，G2 合计 3 项/9 条，共 7 项/25 条。S5CTX-16 同时涉及 G1-A（时间戳严格解析）与 G1-D（初始空历史政策）；S5CTX-20 与 S5CTX-19/21/26/27 的盲点探针归 v59 的 REUSE（已有装配后不变量），但对应政策仍须用户裁定，故列在该项「对应测试」里、不重复计入 25 条 NEW。**仍未被任何既有校验器单独满足的 S5 测试：30/30 待实现；本轮执行 0 条。**

## 2. 逐项决策 + 逐探针清单

### G1-A 身份、说明与来源（5 条 NEW）

- **政策问题**：`score_id`、`score_revision`、`meta`、`source` 各自由谁显式提供？本 OMR 路径的来源、真实资产哈希与历史时间戳如何才算已证？
- **建议选项**：全部由宿主/调用方显式提供。`score_id` 缺失/空拒绝，不由页号/标题/时间/随机补；`score_revision` 显式整数 ≥1、纯装配不自增；`meta` 整对象缺失拒绝、已提供字段可为 null、OCR 标题不写入；本 OMR 路径 `source.provenance` 只接受 `omr`（及批准的真实导入事实），`raw_assets` 的 `file_ref/sha256/宽高` 由宿主对真实源文件核对字节哈希；`revision_history` 时间戳由宿主给并严格按 RFC3339 UTC 解析（不依赖本机缺失的 schema format 检查器）。
- **不批时**：维持 fail-closed，`score=null`，不产正式 Score；对无显式来源/未核实的字段逐项拒绝并保留待决，不用模型输出、页号、标题、假哈希或缺失当已证。
- **对应 v57 测试**：S5CTX-05, 06, 07, 08, 16。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：保持 fail-closed 的拒绝路径（原因标签为设计建议，未实现） |
|---|---|---|---|
| P05-id-looks-like-page（05） | score_id 必须宿主显式且禁由页号/标题补？ | 只收宿主/乐谱库显式稳定标识；`p000` 形状合法也拒绝，不由页码/标题/时间/随机数生成 | 不产 Score；缺失/空/无显式来源拒绝并留待决 → `missing_or_unproven_context:score_id` |
| P06-revision-high-empty-history（06） | score_revision 完全由调用方给定、装配不自增？ | 显式整数 ≥1；装配纯函数不自增/减；与宿主历史一致由宿主账本核对 | 不产 Score；缺失/非法/无显式来源拒绝，不自动补 1 或递增 → `missing_or_unproven_context:score_revision` |
| P07-title-arbitrary-string（07） | meta 来源边界：模型 OCR 标题/作者能否写入？ | 只收调用方显式 `ScoreMeta`；整对象缺失拒绝；已给字段可 null；OCR 标题不自动写入 | 不产 Score；meta 缺失或字段来自模型猜值时拒绝/待决 → `unproven_meta_field` |
| P08-provenance-import（08） | 本 OMR 路径 provenance/type 是否限真实导入事实？ | 只接受 `provenance=omr` 与已批类型并记录来源；`import` 等需真实导入关系才可能合法 | 不产 Score；枚举合法但非本路径来源仍拒绝 → `unsupported_provenance_for_omr_path` |
| P08-asset-valid-shape（08） | raw_assets 的哈希/路径核到什么程度才算真实？ | `file_ref/sha256/宽高` 绑定真实源文件，由宿主核对字节哈希；64 位十六进制形状不够 | 不产 Score；无真实源文件可核或哈希不符拒绝，不写占位 ref/假哈希 → `unverified_source_asset` |

### G1-B 乐器设置、编配与音高换算（6 条 NEW）

- **政策问题**：定弦/变调夹/TPQ/parts 如何显式给出？书写音高怎样换算成发声音高、是否默认低八度？
- **建议选项**：`tuning` 用批准预设或显式完整六弦快照，未知 `tuning_id` 拒绝不回退 standard，弦号 1..6 唯一且快照自洽；`capo` 显式（0 才表示无）；TPQ 显式 24..3840 不自动选 480/960；`parts` 是真实编配，`part_id` 唯一、`voice.part_id` 必须存在，不按页数或默认古典吉他合成；书写→发声采用 v57 建议 `soundingMidi = writtenMidi + explicitWrittenToSoundingSemitones + capo`（offset 按声部显式且不含 capo、不默认 -12、MIDI 0..127），`step/alter/octave/pitch_name` 保持书写侧，`pitch_name` 由书写拼写规范生成/核对，不从模型音名字符串或发声 MIDI 反推。
- **不批时**：不实现任何换算或默认设置，不产 Score；未知定弦、重复/悬空 part、缺换算政策或 MIDI 与书写不一致均拒绝并留待决，不回退标准定弦、不加两次八度/capo、不合成默认声部。
- **对应 v57 测试**：S5CTX-09, 10, 11, 12, 13（10/11 的 capo/TPQ 没有 v58 NEW 探针，但仍属本项政策）。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：拒绝路径（建议标签，未实现） |
|---|---|---|---|
| P09-tuning-unknown-id（09） | 未知 tuning_id 回退标准定弦还是拒绝？ | 只收批准预设或显式完整六弦快照；未知 id 拒绝不回退；快照须自洽 | 不产 Score；未知/缺来源拒绝，不静默回退 standard → `tuning_unknown_or_unproven` |
| P09-tuning-duplicate-string-id（09） | 六弦 string_id 必须 1..6 唯一？ | 六弦恰为 1..6 唯一，音高/音名/标签与显式快照一致 | 不产 Score；重复/缺弦号拒绝；既有 validate 不读 tuning → `tuning_snapshot_inconsistent` |
| P12-parts-duplicate-id（12） | parts 必须唯一且来自真实编配？ | 至少一个 Part，part_id 唯一；来自明确编配，不按页数或默认吉他合成 | 不产 Score；重复/空 parts/无来源拒绝 → `parts_duplicate_or_unproven` |
| P12-voice-dangling-part（12） | voice.part_id 必须指向存在的 part？ | 每个 voice.part_id 必须在 parts 中；staff/voice 下标由显式编配绑定 | 不产 Score；悬空引用拒绝；既有 validate 不查 → `voice_part_reference_missing` |
| P13-wrong-octave-in-range（13） | pitch_midi 与书写拼写如何一致？是否默认低八度？ | 按已批公式核对；offset 按声部显式且不含 capo，不默认 -12；MIDI 0..127 | 不产 Score；政策未批或与书写/换算不符拒绝，不加两次八度/capo → `policy_not_approved:written_to_sounding` / `sounding_pitch_mismatch` |
| P13-name-disagrees-step（13） | pitch_name 由谁生成？能否直接收模型音名？ | 保持书写名，由 step/alter/octave 规范生成或核对；不由 sounding MIDI 反推、不直接收模型/OCR 字符串 | 不产 Score；不一致或无来源拒绝 → `written_pitch_name_mismatch` |

### G1-C 时钟：有理数时值与已证小节时序（2 条 NEW）

- **政策问题**：quarter=1 的精确有理时值/时刻如何变成 tick？小节 `start_tick/duration_ticks` 从哪里来？
- **建议选项**：TICK——显式 TPQ 下 `分母×tick = 分子×TPQ`，必须整除、不可整除拒绝不四舍五入，装饰音 `duration_tick=0`；MEASURE_CLOCK——小节起点/时长来自已证真实小节时序与弱起，累计连续，不由拍号、最大事件结束时刻或空白时长猜。
- **不批时**：不实现 tick 换算、不采信无来源小节时序，不产 Score；政策未批、不可整除、首小节起点非已证起点或时序中断均拒绝并留待决，不取整、不按拍号补弱起。
- **对应 v57 测试**：S5CTX-14, 15。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：拒绝路径（建议标签，未实现） |
|---|---|---|---|
| P14-rounded-looking-integer（14） | 有理数时值/时刻如何转 tick？不可整除可否四舍五入？ | `分母×tick=分子×TPQ`，TPQ 显式 24..3840 不自动选；必须整除、不可整除拒绝不取整；装饰音 0 | 不产 Score；政策未批或不可整除拒绝，不四舍五入、不自动选 480/960 → `policy_not_approved:tick_conversion` / `tick_not_integral` |
| P15-first-measure-starts-999（15） | 小节起点/时长从哪来？能否按拍号或最大事件时刻推定？ | 来自已证真实小节时序与时长（含弱起），累计连续；不由拍号/最大事件结束/空白时长猜 | 不产 Score；首小节起点非已证起点或时序无来源拒绝；既有弱起豁免不是来源证明 → `unproven_measure_clock` / `measure_clock_not_contiguous` |

### G1-D 版本常量、初始历史与显示小节号（3 条 NEW）

- **政策问题**：`Score.version` 是否由 core `MODEL_VERSION` 常量派生？初次 `revision_history` 是否允许显式空或必须一条真实记录？显示小节号→`number` 如何映射？
- **建议选项**：接受 `version=MODEL_VERSION` 由 A0 派生、不从识别输出抄；`revision_history` 只收宿主真实历史或真实首次创建记录，**建议**允许显式空历史但必须能区分「缺输入」，坏时间戳拒绝；显示小节号到 `Score.number` 的映射须有已证来源（不凭排版文本推断）。
- **不批时**：不固化版本派生、不补造历史记录或时间戳、不定义猜的显示号映射，不产 Score；version 非已批常量、坏时间戳、历史政策未批时拒绝并留待决。
- **对应 v57 测试**：S5CTX-04, 16。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：拒绝路径（建议标签，未实现） |
|---|---|---|---|
| P04-other-semver（04） | Score.version 是否只能取 core 的 MODEL_VERSION？ | 批准 `version=MODEL_VERSION` 由 A0 常量派生、不从识别抄；其他 semver 拒绝 | 不固化版本派生、不产 Score；version≠已批常量或政策未批拒绝，不因 `9.9.9` 形状合法接受 → `policy_not_approved:model_version_constant` |
| P16-history-bad-timestamp（16） | revision_history 时间戳由谁给、格式如何验？ | 只收宿主真实历史；`timestamp_utc` 严格按 RFC3339 UTC 解析，不靠本机缺失的 schema format 检查器 | 不产 Score；坏时间戳/无宿主来源拒绝，不造时间、不因 schema 注解放行 → `invalid_history_timestamp` / `unproven_history` |
| P16-history-empty（16） | 初次创建 revision_history 是否允许显式空？ | 建议允许显式空但必须与「缺输入」分开；若要求首次一条则只收真实创建记录——按待批政策 | 不产 Score；历史缺失或政策未批拒绝，不自动补造一条 → `policy_not_approved:initial_revision_history` |

### G2-A 未决/占位阻塞策略（2 条 NEW）

- **政策问题**：上游占位（时值/onset/voice 缺失）与 pending/uncertainty/violation 未决时，能否产正式 Score 或带警告草稿？
- **建议选项**：任何未决/占位/未识别/未映射事实都阻止正式 Score——缺失的 `duration/onset/voice` 不得填 0 或默认声部；pending/uncertainty/violation 原样保留、不消音。如将来要「带警告草稿」，必须另批与正式 Score 的边界且不得冒充 acceptance。
- **不批时**：维持唯一现状 fail-closed（`score=null`），待决项全部保留并阻止；不把占位 0 当真实时值、不把 `review_status=pending` 当已确认、不自动结案。（与 Q-06 相关：自动校核遇到规则误报如何结案仍待用户裁定，不在此清单内自行改。）
- **对应 v57 测试**：S5CTX-17, 25。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：拒绝路径（建议标签，未实现） |
|---|---|---|---|
| P17-placeholder-shaped-zeros（17） | 上游 duration/onset/voice 缺失时填 0/默认声部还是阻塞？ | 阻塞：不得填 0/默认 voice 0/staff 0；保留显式缺失凭据与未决 | 不产 Score；占位/缺失拒绝，不把 0 当已核时值 → `placeholder_numeric_default` / `missing_rhythm_context` |
| P25-pending-review-status-accepted（25） | pending/uncertainty/violation 未决时能否产正式 Score？ | 必须阻止正式 Score；未决原样保留不消音；带警告草稿须另批边界且不得冒充 acceptance | 维持 fail-closed；pending/未决项保留并阻止，不把 `review_status=pending` 当已确认 → `unresolved_items_present` |

### G2-B 全局唯一标识与跨页关系（1 条 NEW）

- **政策问题**：跨系统重复的局部 `note_id` 如何映射成全局唯一并保持引用？跨页 tie/slur 如何配对和拒绝冲突？
- **建议选项**：接受按宿主/系统命名空间（如页+系统+局部 id，具体形态待批）建立可追溯的全局唯一 `note_id` 映射，同输入同输出；同步改写 tie/slur/chord/beam 引用；重复冲突、悬空/未闭合/多义引用拒绝，不编造引用目标；跨页 tie/slur 按语义起止成对解析，两套结构仍分离（F-03）。
- **不批时**：不实现 ID 映射、不改写引用，不产 Score；局部 ID 重复或映射规则未批即拒绝并留待决，不拼接、不随机生成、不静默覆盖（既有 `ScoreValidator` 不查重复 `note_id`）。
- **对应 v57 测试**：S5CTX-20, 24（20 的 3 个盲点探针在 v59 属 REUSE——既有装配后连音线不变量可兜底——但可复用的只是结果态；跨页配对、全局 ID 重写仍需本项政策）。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：拒绝路径（建议标签，未实现） |
|---|---|---|---|
| P24-duplicate-note-id（24） | 重复局部 note_id 如何映射为全局唯一并改写引用？ | 按宿主/系统命名空间建立可追溯全局唯一 note_id（形态待批），同输入同输出；同步改写 tie/slur/chord/beam 引用；冲突/悬空拒绝不编造目标 | 不产 Score；重复 ID 或映射冲突拒绝，不拼接/不随机/不静默覆盖 → `duplicate_note_id` / `unapproved_id_namespace` |

### G2-C 结构、标记作用域、空集合与无损账本（6 条 NEW）

- **政策问题**：空 `playback_map`/调号/拍号/标记集合是「已证没有」还是「未识别」？`barline_end=unknown`、占位 4/4 或 C/Am、tempo 越界引用、空原片段、上游有内容的可选属性被丢弃如何处理？
- **建议选项**：必需集合为空只能是已证没有并附核验/无损账本；`barline_end=unknown` 或未解析阻塞；调号/拍号变更来自已核谱面并按已批作用域跨页延续，占位 4/4、C、Am 不得无来源写入；tempo/rehearsal/harmony 只收已核事实并验小节引用存在、tick 在范围内；`unparsed_nodes` 必须有非空原始片段、父路径、顺序、来源格式与原因，缺即阻塞；上游确有内容的可空属性必须映射，不得静默丢失，无映射进无损账本或阻塞。
- **不批时**：不把缺失/未识别默认成空或默认拍号，不丢上游内容，不产 Score；unknown 终止线、无来源占位、无核验空集合、越界标记引用、空原片段或丢失的可选属性均拒绝并留待决。
- **对应 v57 测试**：S5CTX-18, 19, 21, 22, 23, 26, 27, 28（19/26/27 的盲点探针在 v59 属 REUSE：反复范围、小节下标连续、显示号↔alter 一致可作装配后第二道门；已验证来源/unknown 保留/占位不写/观察不当最终值仍须本项政策）。

| 探针（v57 测试） | 政策问题 | 建议选项 | 不批时：拒绝路径（建议标签，未实现） |
|---|---|---|---|
| P18-playback-explicit-empty（18） | playback_map 为空表示无反复还是未识别？ | 任一 `barline_end=unknown` 或未解析即阻塞；repeats/voltas/jumps 空只表示已证没有；只映射已验证结构 | 不产 Score；unknown 终止线或空集合无核验账本拒绝，不从缺失推断无反复 → `playback_unverified_or_unknown_barline` |
| P21-default-looking-44（21） | 无来源拍号时能否写占位 4/4（或 C/Am）？ | 拍号/调号变更来自已核谱面并按已批作用域跨页延续；占位 4/4、C、Am 不得无来源写入 | 不产 Score；无来源默认拍号拒绝；注意既有 validate 对 0 号短小节弱起豁免不报 → `unproven_time_signature_source` |
| P22-tempo-on-missing-measure（22） | tempo/rehearsal/harmony 能否带不存在小节引用？ | 只收已核速度/排练/和弦事实，并校验 `measure_index` 引用存在、tick 在范围内、来源可追溯 | 不产 Score；越界小节引用或来源缺失拒绝；既有 validate 不读 tempo_map → `unverified_tempo_or_mark_reference` |
| P22-all-mark-collections-empty（22） | 空 tempo/rehearsal/调号标记集合如何证明真没有？ | 空集合只能配已完成的核验/无损账本表示已证没有；缺 producer/未识别不算空 | 不产 Score；无法证明已证空时拒绝，不把缺失当空 → `empty_collection_unproven` |
| P23-unparsed-empty-raw（23） | unparsed_nodes 要带什么才算无损保留？ | 必须有非空原始片段、父路径、顺序、来源格式、原因；无法映射的文字/符号/属性进无损账本，缺原片段即阻塞 | 不产 Score；空/缺原片段或漏节点拒绝；既有 validate 不读 unparsed_nodes → `unparsed_loss_incomplete` |
| P28-optional-articulation-present（28） | 上游有内容的可选属性是否允许静默丢弃？ | 上游确有内容或观测时必须映射到对应字段，不得静默省略；无映射须进无损账本或阻塞 | 不产 Score；可选属性丢失/无法映射拒绝，不把 schema 允许缺省当可丢 → `optional_content_dropped` |

## 3. 批准后的执行边界（预先写清，避免误读为已授权）

- 本文件**不是批准**：全部 7 项 `approved=false/implemented=false`，25 条 `v59_existing_validator_flagged=false`，30 条 v57 待实现测试仍 `executed=false/passed=null`。
- 若用户明确批准某项（或改口径），后续只按批准项设计/实现相应纯 KMP 前置门槛、上下文 DTO 或测试；**不自动修改冻结 Score/Event/LineResult/Evidence/Violation 契约**、不改旧单行/页层 encoder/bundle/runner/S4、不修 D-046–D-091、不接真实模型/不切产品，除非另获明确批准。
- v59 的 7 个 REUSE 仅在装配完成后复用既有通用不变量作第二道门，不进入本清单的 25 条 NEW；它们对应的 v57 测试仍待实现。
- 建议的原因标签（如 `missing_or_unproven_context:score_id`、`policy_not_approved:tick_conversion`）只是将来机器可读拒绝原因的命名建议，**当前不存在这些代码**。

## 4. 边界与下一轮

- 证据目录 `evidence/route-detector-2026-12-22-v60-s5-g1g2-approval-checklist/`：`audit_g1g2_checklist_v60.py`、单行报告 JSON、README。脚本只读已提交的 v57/v59 两份报告并核对 SHA，纯标准库、无网络/模型/子进程；两次从不同 cwd 运行 stdout 逐字节一致。
- 本轮**未改 KMP/CLI/契约/规则/producer/模型/产品**，未跑 Gradle、未执行 S5/KMP/CLI 测试、未产 Score/MusicXML/AcceptedPage/证据包；D-046–D-091 不变，Q-02/Q-06 仍待用户裁定。无新产品 D。
- **下一轮计划项（仍在 V21-501，用户批准前只读）**：用户回复前不做实现；把本清单与 v57 §7 的一致性做一次只读收口（核对 G1-A..D/G2-A..C 建议口径与 v57 提案逐字段/逐政策无冲突、清单中每条 `v57_tests` 映射与 v57 30 条逐项吻合、标记任何需要用户额外澄清的歧义点），并保持 S5 fail-closed；用户批准后按批准项实施。
