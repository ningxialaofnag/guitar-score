@file:Suppress("unused", "SpellCheckingInspection")

package com.guitarscore.contract

/*
 * 统一乐谱数据模型 —— 契约类型（KMP commonMain，零平台依赖）。
 *
 * 字段名与 contracts/schema/ 下的 *.schema.json 逐字一致（snake_case），
 * 实现层不得重命名、不得私自增加必填字段。字段语义以 JSON Schema 的
 * description 与 contracts/README.md 为权威，本文件的 KDoc 是同一份语义的
 * Kotlin 视图。
 *
 * 冻结：F-01（数据模型字段集）、F-02（线性序号）、F-03（延音线/连音线分离）、
 *      F-04（eventX 唯一来源）、F-06（六线谱恒为 6 线）。
 *
 * 注意：Kotlin 侧用 snake_case 属性名不是风格偏好，而是为了消除
 * “JSON 一套名、Kotlin 一套名” 的第二份字段表。序列化层不得做命名转换。
 */

// ── 基元与版本 ─────────────────────────────────────────────────────────────

/** 音符/休止事件的稳定标识。方案 5.2 的 `note_id`；休止符也占用这个命名空间。 */
typealias NoteId = String

/** 逻辑像素。始终是排版逻辑坐标，不是设备物理像素，也不是 dp。 */
typealias Px = Double

/** 乐谱逻辑时间，单位为 tick。每四分音符的分辨率见 [Score.ticks_per_quarter]。 */
typealias Tick = Long

/** 演奏顺序展开后的线性序号。全系统唯一时间坐标（F-02）。 */
typealias LinearIndex = Int

/** MIDI 音高，0..127，60 = 中央 C。 */
typealias MidiPitch = Int

/** 契约文档版本（非单份乐谱的数据版本）。 */
const val CONTRACT_VERSION: String = "1.8.0"

/** 数据模型版本。每个根对象都带 `version`，用于兼容判断。 */
const val MODEL_VERSION: String = CONTRACT_VERSION

// ── 枚举（wire 值为 JSON/Schema 中的字符串，不依赖 Kotlin 枚举名） ─────────

enum class ScoreFormat(val wire: String) { MUSICXML("musicxml"), MIDI("midi"), IMAGE("image"), MANUAL("manual") }

enum class SourceType(val wire: String) { IMAGE("image"), PDF("pdf"), MUSICXML("musicxml"), MIDI("midi"), MANUAL("manual") }

/** 来源标记：导入 / 识别 / 手录（方案 5.1 的“来源标记”）。与 [SourceType] 的格式类型正交。 */
enum class SourceProvenance(val wire: String) { IMPORT("import"), OMR("omr"), MANUAL("manual") }

enum class RawAssetKind(val wire: String) { ORIGINAL("original"), RECTIFIED("rectified"), BINARIZED("binarized") }

enum class PitchStep(val wire: String) { C("C"), D("D"), E("E"), F("F"), G("G"), A("A"), B("B") }

enum class AccidentalDisplay(val wire: String) {
    NATURAL("natural"), SHARP("sharp"), FLAT("flat"), DOUBLE_SHARP("double_sharp"), DOUBLE_FLAT("double_flat")
}

enum class StemDirection(val wire: String) { UP("up"), DOWN("down") }

enum class FingeringSource(val wire: String) {
    AUTO("auto"), USER("user"), IMPORTED("imported"), ORIGINAL_PRINT("original_print")
}

enum class ReviewStatus(val wire: String) { CONFIRMED("confirmed"), PENDING("pending"), REJECTED("rejected") }

enum class KeyMode(val wire: String) { MAJOR("major"), MINOR("minor") }

enum class JumpKind(val wire: String) { DC("dc"), DS("ds"), CODA("coda"), FINE("fine"), TO_CODA("to_coda") }

enum class JumpReason(val wire: String) {
    NORMAL("normal"), REPEAT_START("repeat_start"), REPEAT_END("repeat_end"),
    VOLTA("volta"), DC("dc"), DS("ds"), CODA("coda"), FINE("fine")
}

enum class SlurKind(val wire: String) { HAMMER_ON("hammer_on"), PULL_OFF("pull_off"), SLIDE("slide"), LEGATO("legato") }

enum class HarmonicKind(val wire: String) { NATURAL("natural"), ARTIFICIAL("artificial") }

enum class IssueSeverity(val wire: String) { ERROR("error"), WARN("warn"), INFO("info") }

enum class CandidateLabel(val wire: String) {
    LEAST_EFFORT("least_effort"), FEWEST_MOVES("fewest_moves"), CLASSIC_POSITIONS("classic_positions")
}

enum class RuleSeverity(val wire: String) { ERROR("error"), WARN("warn") }

// ── 乐谱级数据（方案 5.1） ─────────────────────────────────────────────────

/**
 * 一份完整乐谱。
 *
 * 约定：
 * - `measures` 按 `measure_index` 严格递增，0 起、连续、无洞。
 * - 所有事件都在 `measures[].voices[].events[]` 里，不存在第二份事件列表。
 * - `unparsed_nodes` 允许非空；解析器不得为了“模型干净”丢弃节点。
 */
data class Score(
    /** 数据模型版本，semver；JSON Schema 必填。 */
    val version: String,
    /** 乐谱稳定标识；同一文件重复导入不得改变。 */
    val score_id: String,
    /** 乐谱修订号，从 1 开始单调递增；排版缓存的失效依据。 */
    val score_revision: Long,
    val meta: ScoreMeta,
    val source: ScoreSource,
    val tuning: Tuning,
    /** 变调夹品位，0 表示无。只影响实际发声音高，不改变六线谱线数（F-06）。 */
    val capo: Int,
    /** 每四分音符的 tick 分辨率，建议 480 或 960。全曲唯一。 */
    val ticks_per_quarter: Int,
    val parts: List<Part>,
    val measures: List<Measure>,
    /**
     * 乐谱作者写下的反复/跳转结构（展开输入）。
     * 展开后的 `PlaybackMapEntry[]` 在 [LinearTimeline.playback_map]，二者不是同一结构。
     */
    val playback_map: PlaybackStructure,
    /** 全曲连音线对象；事件上的 `slur_ids` 只是引用。延音线不在这里（F-03）。 */
    val slurs: List<Slur>,
    val tempo_map: List<TempoMark>,
    val key_signatures: List<KeySignature>,
    val time_signatures: List<TimeSignature>,
    val rehearsal_marks: List<RehearsalMark>,
    /**
     * 印刷表情/演奏文字（RFC-2026-017，可选）：来自 MusicXML 独立
     * `<direction-type><words>`（无 metronome）；旧数据缺省为空。
     */
    val expression_texts: List<ExpressionText> = emptyList(),
    /**
     * 印刷渐强/渐弱发夹（RFC-2026-019，可选）：来自 MusicXML
     * `<direction-type><wedge>` 的成对 start/stop；旧数据缺省为空。
     */
    val hairpins: List<Hairpin> = emptyList(),
    /**
     * 印刷吉他技法文字（RFC-2026-023，可选）：来自 MusicXML
     * `<direction-type><words>…</words><dashes type="start"/>` 与同 number 的
     * `<dashes type="stop"/>` 配对；旧数据缺省为空。
     */
    val technique_texts: List<TechniqueText> = emptyList(),
    val revision_history: List<RevisionEntry>,
    /** 无法映射进本模型的 MusicXML/识别节点，原样保留（方案 5.7）。 */
    val unparsed_nodes: List<UnparsedNode>,
    /**
     * 谱面和弦标记（MusicXML `<harmony>`，契约 1.3.0 新增，可选）。
     * 位于小节级、按小节内 tick 定位，不隶属于某个声部；旧数据缺省为空。
     */
    val harmonies: List<HarmonyMark> = emptyList(),
    /**
     * 印刷滑音/滑奏线跨度（MusicXML `<notations><glissando>`，契约 1.5.0 新增，可选）。
     * 旧数据缺省为空；只表示纸面印有这条直线，不推导游奏技法、弦号或品。
     */
    val glissandos: List<Glissando> = emptyList(),
)

data class ScoreMeta(
    val title: String?,
    val composer: String?,
    val arranger: String?,
    val copyright: String?,
    /** 制谱/来源说明，自由文本。 */
    val source_note: String?,
)

data class ScoreSource(
    /** 来源标记：导入 / 识别 / 手录；与 type 的格式类型不是一回事。 */
    val provenance: SourceProvenance,
    val type: SourceType,
    /** 原始文件引用：本地 URI/内容哈希；无文件（手录）时为 null。 */
    val source_file_ref: String?,
    /** 仅 MusicXML 导入时有值，例如 "4.0"。 */
    val musicxml_version: String?,
    /** 原图、矫正图、二值图全部保留（方案 4.2）。 */
    val raw_assets: List<RawAsset>,
)

data class RawAsset(
    val asset_id: String,
    val kind: RawAssetKind,
    val file_ref: String,
    val sha256: String,
    val width_px: Int,
    val height_px: Int,
)

data class Part(
    val part_id: String,
    val name: String,
    /** 乐器标识，例如 "classical_guitar"；空字符串表示未标注。 */
    val instrument: String,
    /** 该声部占用的谱表数；古典吉他通常为 1，双谱表作品可为 2。 */
    val staff_count: Int,
)

/** 谱面小节。`measure_index` 是唯一地址，`number` 只用于界面显示。 */
data class Measure(
    /** 0 起、连续的小节下标；不是显示小节号。 */
    val measure_index: Int,
    /** 显示用小节号，可为 "12a"；反复段落可能重复出现，不参与索引。 */
    val number: String,
    /** 小节起始的绝对 tick（从乐曲开头算）。 */
    val start_tick: Tick,
    /** 小节名义长度（tick）；弱起小节可小于拍号。 */
    val duration_ticks: Tick,
    /** 小节内的声部；每个声部事件按 onset_tick 升序，同 onset 时按 note_id 升序。 */
    val voices: List<Voice>,
)

data class Voice(
    val voice_index: Int,
    val part_id: String,
    /** 五线谱谱表下标，0 或 1。六线谱不另建 staff，恒为 6 线（F-06）。 */
    val staff_index: Int,
    val events: List<Event>,
)

/** 乐谱作者写下的反复/跳转结构，供 [Semantics.expand] 展开。 */
data class PlaybackStructure(
    val repeats: List<Repeat>,
    val voltas: List<Volta>,
    val jumps: List<Jump>,
)

data class Repeat(
    val from_measure_index: Int,
    val to_measure_index: Int,
    /** 播放遍数，默认 2。 */
    val times: Int,
)

data class Volta(
    val volta_group_id: String,
    /** 第几遍走这一房，从 1 开始。 */
    val pass_number: Int,
    val from_measure_index: Int,
    val to_measure_index: Int,
)

data class Jump(
    val kind: JumpKind,
    /** 记号所在小节（跳转发出处）。 */
    val from_measure_index: Int,
    /** D.C./D.S./To Coda 的目标小节；Fine 时为 null。 */
    val target_measure_index: Int?,
    /** D.C./D.S. al Fine 的终止小节。 */
    val fine_measure_index: Int?,
    /** D.C./D.S. al Coda 的 Coda 小节。 */
    val coda_measure_index: Int?,
)

/** 方案 5.4 的展开映射条目，只出现在 [LinearTimeline.playback_map]。 */
data class PlaybackMapEntry(
    val linear_index: LinearIndex,
    /** 谱面原始小节下标，可能因反复重复出现。 */
    val score_measure_index: Int,
    /** 第几遍，从 1 开始。 */
    val pass_number: Int,
    val jump_reason: JumpReason,
)

data class TempoMark(
    val measure_index: Int,
    /** 小节内 tick 偏移，0 表示小节起始。 */
    val tick_in_measure: Tick,
    val bpm: Double,
    /** 原谱文字，例如 "rit."。 */
    val text: String?,
)

data class KeySignature(
    val measure_index: Int,
    /** 五度圈位置，-7..7；0 为 C/Am。 */
    val fifths: Int,
    val mode: KeyMode,
)

data class TimeSignature(
    val measure_index: Int,
    val beats: Int,
    val beat_type: Int,
)

data class RehearsalMark(
    val measure_index: Int,
    val text: String,
)

/**
 * 印刷表情/演奏文字（RFC-2026-017）。
 * 复用 MusicXML 独立 `<words>`；只表示谱面打印文字，不推导游奏/速度语义。
 */
data class ExpressionText(
    val measure_index: Int,
    /** 小节内 tick 偏移；0 表示小节起始。 */
    val tick_in_measure: Tick,
    /** 照录印刷文字，保留句内空格与中文标点；非空。 */
    val text: String,
)

/**
 * 印刷渐强/渐弱发夹（RFC-2026-019，契约 1.7.0 新增，可选）。
 *
 * 一条跨度对象对应 MusicXML 中成对的 `<direction-type><wedge type="crescendo|diminuendo">`
 * 与 `<wedge type="stop">`。`kind` 是开口方向：crescendo 向右张开，diminuendo 向右收拢。
 * `from_*`/`to_*` 用小节号（全局 measure_index）与小节内 tick 定位；只表示纸面印有的
 * 发夹，不推导游奏力度。旧数据缺省为空。
 */
data class Hairpin(
    val hairpin_id: String,
    /** crescendo / diminuendo */
    val kind: String,
    val from_measure_index: Int,
    val from_tick_in_measure: Tick,
    val to_measure_index: Int,
    val to_tick_in_measure: Tick,
)

/**
 * 印刷吉他技法文字（RFC-2026-023，契约 1.8.0 新增，可选）。
 *
 * 一条跨度对象对应 MusicXML `<direction-type><words>…</words><dashes type="start">`
 * 与同 number 的 `<dashes type="stop">`。`text` 是照录的印刷文字（例如 "P.M."）；
 * `from_*`/`to_*` 用小节号（全局 measure_index）与小节内 tick 定位；只表示纸面
 * 印有的技法文字与虚线跨度，不推导游奏/音色语义。旧数据缺省为空。
 */
data class TechniqueText(
    val technique_text_id: String,
    val text: String,
    val from_measure_index: Int,
    val from_tick_in_measure: Tick,
    val to_measure_index: Int,
    val to_tick_in_measure: Tick,
)

/**
 * 一个和弦标记（MusicXML `<harmony>`，契约 1.3.0 新增，可选）。
 *
 * `text` 是谱面显示名（如 "C"、"Am"、"F#m7/E"）；`root_*` / `kind` / `bass_*`
 * 保留 MusicXML 的结构化来源，使「解析 → 导出 → 再解析」不丢信息。没有根音的
 * `<harmony>`（如只有 function 或自由文字）不映射，原文进 `unparsed_nodes`。
 */
data class HarmonyMark(
    val measure_index: Int,
    /** 小节内 tick 偏移；0 为小节起始。 */
    val tick_in_measure: Tick,
    /** 谱面显示名，非空。 */
    val text: String,
    /** 根音音名；来自 MusicXML `<root><root-step>`。 */
    val root_step: PitchStep,
    /** 根音升降：-2..2，0 为还原。 */
    val root_alter: Int,
    /** MusicXML `<kind>` 的取值，如 "major"、"minor-seventh"；未知时保留原值。 */
    val kind: String,
    /** MusicXML `<kind text="...">` 的显示文字；没有该属性时为 null。 */
    val kind_text: String? = null,
    /** 转位低音音名；没有 `<bass>` 时为 null。 */
    val bass_step: PitchStep? = null,
    val bass_alter: Int? = null,
    /**
     * MusicXML `<frame>` 指板网格图（契约 1.4.0 新增，可选）。
     *
     * `null` 表示谱面没有显式指板图；排版层可显示按根音/性质推导的常用指型，
     * 但不会把推导结果写回 `Score`（导出时不会凭空产生 `<frame>`）。
     *
     * 本模型只支持六弦吉他：`strings` 中未出现的弦视为闷音/不弹，`fret = 0`
     * 表示空弦；`first_fret` 为图示起始品位（1 = 从琴枕起），`fret_count`
     * 为图示显示的品数。`barres` 描述横按的起止弦（高音弦号较小）。
     */
    val frame: ChordFrame? = null,
)

/**
 * 六弦吉他的一个指板网格图（MusicXML `<frame>`，契约 1.4.0 新增）。
 *
 * MusicXML 的 string 1 是最高音弦；[ChordFrameString.string] 沿用同一口径。
 * 缺省的弦没有对应的 `frame-note`，按规范表示闷音/不弹。
 */
data class ChordFrame(
    /** 图示第一品（1 = 从琴枕起；大于 1 时图左标起始品位）。 */
    val first_fret: Int,
    /** 图示显示的品数。 */
    val fret_count: Int,
    /** 参与发声的弦；弦号 1..6，且每根弦至多出现一次。 */
    val strings: List<ChordFrameString>,
    /** 横按；from_string 是低音弦（弦号较大），to_string 是高音弦。 */
    val barres: List<ChordFrameBarre> = emptyList(),
)

/** 指板图上一根弦的位置。 */
data class ChordFrameString(
    /** 弦号 1..6，1 为最高音弦。 */
    val string: Int,
    /** 品位：0 为空弦，1..24 为按弦品。 */
    val fret: Int,
    /** 左手手指 1..5；没有标注为 null。 */
    val finger: Int? = null,
)

/** 指板图上的一条横按。 */
data class ChordFrameBarre(
    /** 横按品位（绝对品位，不是相对 first_fret 的偏移）。 */
    val fret: Int,
    /** 低音弦（MusicXML `<barre type="start">`，弦号较大）。 */
    val from_string: Int,
    /** 高音弦（MusicXML `<barre type="stop">`，弦号较小）。 */
    val to_string: Int,
)

data class RevisionEntry(
    val revision: Long,
    /** ISO-8601 UTC，例如 "2026-12-14T05:30:00Z"。 */
    val timestamp_utc: String,
    /** 操作者标识：用户 id、算法版本或 "import"。 */
    val actor: String,
    /** import / omr / manual_edit / fingering / layout / migration。 */
    val change_kind: String,
    val note: String?,
)

/**
 * 无法映射进统一模型的节点（方案 5.7）。
 * 必须保留原始片段、父节点路径和顺序索引，导出时按路径放回原位。
 */
data class UnparsedNode(
    val node_id: String,
    /** 源文档中的父节点路径（JSON Pointer / XPath 风格），根为 ""。 */
    val parent_path: String,
    /** 同一父节点下的原始顺序，0 起。 */
    val order_index: Int,
    /** 来源格式，与 [ScoreFormat.wire] 一致。 */
    val source_format: String,
    /** 原始 XML/JSON 片段；不得转义丢失信息。 */
    val raw_fragment: String,
    /** 无法映射的原因，供校对界面展示。 */
    val reason: String,
)

// ── 小节、声部、音符（方案 5.2） ───────────────────────────────────────────

/**
 * 一个音符或休止事件。
 *
 * 命名说明：方案 5.2 把它叫 `Note`；本契约用 `Event` 作为类型名，但保留冻结字段
 * `note_id`（休止符也使用同一命名空间）。不得为了“更好听”改成 `event_id`。
 *
 * F-03 断言：
 * - 延音终点：`tie.is_tie_stop == true` 时 `right_finger` 必须为 null。
 * - 连音目标：`slur_ids` 指向的 [Slur.kind] 为 hammer_on/pull_off 时
 *   `right_finger` 必须为 null，且弦号必须与源音相同。
 */
data class Event(
    /** 稳定标识；同一次解析内唯一，导出再导入应保持不变。 */
    val note_id: NoteId,
    /** 所属小节下标，必须等于外层 [Measure.measure_index]。 */
    val measure_index: Int,
    val voice_index: Int,
    val staff_index: Int,
    /** 相对小节起始的 tick；装饰音也为非负。 */
    val onset_tick: Tick,
    /** 时值 tick；装饰音为 0，不占时间。 */
    val duration_tick: Tick,
    /** 发声音高；休止符为 null。 */
    val pitch_midi: MidiPitch?,
    /** 固定调音名（含八度），例如 "E4"；休止符为 null。 */
    val pitch_name: String?,
    /** 谱面原始拼写，用于渲染还原。休止符为 null。 */
    val step: PitchStep?,
    val alter: Int?,
    val octave: Int?,
    /** 谱面实际显示的临时记号；没有则为 null（不等于还原音高）。 */
    val accidental_display: AccidentalDisplay?,
    val is_rest: Boolean,
    /** 装饰音不占时值。 */
    val is_grace: Boolean,
    /** 从哪个音抢时间，0..1；非装饰音为 null。 */
    val grace_steal_time: Double?,
    /** 同一和弦内的音共享此标识；单音为 null。 */
    val chord_id: String?,
    /** 延音线状态（同音相连，时值合并）。与连音线严格分开（F-03）。 */
    val tie: TieState?,
    /** 连音线引用，指回 [Score.slurs]；可为空数组，不参与延音语义。 */
    val slur_ids: List<String>,
    /** 演奏法标记，自由字符串；已知值见技法清单（如 "staccato"）。 */
    val articulations: List<String>,
    /** 装饰音类型，自由字符串；已知值见技法清单（如 "mordent"）。 */
    val ornaments: List<String>,
    /** 古典吉他技法；滑音/击勾弦由 [slur_ids] 表达，不在此重复。 */
    val techniques: Techniques?,
    /** 力度记号 pp..ff；无标注为 null。 */
    val dynamics: String?,
    /** MIDI 力度 0..127；无标注为 null。 */
    val velocity: Int?,
    val stem_direction: StemDirection?,
    /** 符尾分组标识；同一拍内同组。 */
    val beam_group_id: String?,

    // 已选定的指法（方案 5.2 字段；候选细节在 [FingeringAssignment]）
    /** 弦号 1..6（1 为最细弦）；未求解为 null。 */
    val string_id: Int?,
    /** 品位 0..19；0 为空弦。 */
    val fret: Int?,
    /** 左手手指 1..4（界面映射 ⓵..⓸）；空弦为 null。 */
    val left_finger: Int?,
    /** 右手手指 "p"/"i"/"m"/"a"；延音终点、连音目标为 null（F-03）。 */
    val right_finger: String?,
    val fingering_confidence: Double?,
    val fingering_source: FingeringSource?,
    val review_status: ReviewStatus?,
    /**
     * 谱面附点个数（MusicXML `<dot>` 的个数，L-D6d 新增；MINOR 可选字段）。
     *
     * - `null`：未携带（旧数据、手工构造或来源无法判定）；排版层可按时值保守推断。
     * - `0`：明确无附点。
     * - `1..N`：印刷的附点个数（不设上限；一个/两个更常见）。
     *
     * 为什么不能用 `duration_tick` 代替：附点时值可以推回基本时值，但带连音记号的
     * 附点（如三连音里的附点八分）时值会落到无附点的基本值上，必须保留印刷的附点；
     * 旧数据没有此字段时以 `null` 保持兼容。契约 1.0.0 → 1.1.0（MINOR）。
     */
    val dots: Int? = null,
    /**
     * 装饰音的 MusicXML `<type>`（L-D6l 新增；MINOR 可选字段，契约 1.1.0 → 1.2.0）。
     *
     * 取值与 MusicXML 的 note type 一致：`1024th`/`512th`/`256th`/`128th`/`64th`/
     * `32nd`/`16th`/`eighth`/`quarter`/`half`/`whole`/`breve`/`long`/`maxima`。
     * 只对 `is_grace = true` 有值；非装饰音为 null。装饰音 `duration_tick = 0`，
     * 无法从时值反推类型，这里直接保存印刷类型，排版层据此画符尾；`null` 表示
     * 未携带（旧数据/来源没有 `<type>`），排版层不猜。
     */
    val grace_type: String? = null,
    /**
     * 装饰音是否印刷斜杠（MusicXML `<grace slash="yes|no">`，L-D6l 新增）。
     *
     * - `true`：印刷斜杠（短倚音/acciaccatura 的画法）；
     * - `false`：明确不画（MusicXML 未写 slash 属性时按规范即 `no`，解析会写 false）；
     * - `null`：旧数据/未携带；排版层保留 L-D6g 的旧行为（装饰音画斜杠）。
     *
     * 非装饰音必须为 null。
     */
    val grace_slash: Boolean? = null,
)

/** 方案 5.3 的延音状态。只能挂在一个事件上，不建全曲对象。 */
data class TieState(
    val is_tie_start: Boolean,
    val is_tie_stop: Boolean,
    /** 同一条延音链共享；起止两端一致。 */
    val tie_group_id: String,
)

/** 方案 5.3 的连音线对象。hammer/pull 目标音右手为空，且与源音同弦。 */
data class Slur(
    val slur_id: String,
    val from_note_id: NoteId,
    val to_note_id: NoteId,
    val kind: SlurKind,
)

/**
 * 印刷的短实直滑音/滑奏线（RFC-2026-015，契约 1.5.0 可选加法）。
 * 这是纯印刷事实：不声明滑音属于击弦/勾弦/滑奏技法，也不声明弦号或品；
 * 与 [Slur] 分开存放，避免把普通连音弧或已分配的滑音技法混为一谈。
 */
data class Glissando(
    val glissando_id: String,
    val from_note_id: NoteId,
    val to_note_id: NoteId,
    /** ascending / descending（印刷线左到右的斜率方向）或空。 */
    val direction: String? = null,
)

/** 古典吉他技法。字段名见方案 3.7；滑音与击勾弦不在这里。 */
data class Techniques(
    val harmonic: HarmonicTechnique?,
    val tremolo: TremoloTechnique?,
    val vibrato: VibratoTechnique?,
    val barre: BarreTechnique?,
    val rasgueado: RasgueadoTechnique?,
    val percussive: PercussiveTechnique?,
    val pizzicato: Boolean?,
)

data class HarmonicTechnique(
    val kind: HarmonicKind,
    /** 自然泛音节点 5/7/12；人工泛音时为 null。 */
    val node: Int?,
    /** 人工泛音左手按品位。 */
    val left_fret: Int?,
    /** 人工泛音右手触弦节点。 */
    val right_node: Int?,
)

data class TremoloTechnique(val pattern: String, val count: Int)

data class VibratoTechnique(val depth: Double, val rate: Double)

data class BarreTechnique(
    val finger: Int,
    val fret: Int,
    val from_string: Int,
    val to_string: Int,
    val is_partial: Boolean,
)

data class RasgueadoTechnique(val pattern: String)

data class PercussiveTechnique(val type: String)

// ── 线性时间轴（方案 5.4） ─────────────────────────────────────────────────

/**
 * 演奏顺序展开后的唯一线性时间轴。
 *
 * 不变量：
 * - `events[i].linear_index == i`，0 起连续。
 * - `events` 按绝对 `onset_tick` 非降序；同一 tick 内顺序稳定（构建方定义并写死）。
 * - `playback_map` 与 `events` 一一对应、同序。
 */
data class LinearTimeline(
    val version: String,
    /** 对应的 [Score.score_revision]，用于拒绝过期输入。 */
    val score_revision: Long,
    val events: List<LinearEvent>,
    val playback_map: List<PlaybackMapEntry>,
    /** 展开后全曲总时长（tick）。 */
    val total_ticks: Tick,
)

data class LinearEvent(
    val linear_index: LinearIndex,
    val note_id: NoteId,
    /** 谱面原始小节下标（不是线性序号）。 */
    val score_measure_index: Int,
    val voice_index: Int,
    /** 第几遍，从 1 开始。 */
    val pass_number: Int,
    val jump_reason: JumpReason,
    /** 从乐曲开头的绝对 tick；跨反复后可能大于原谱时长。 */
    val onset_tick: Tick,
    val duration_tick: Tick,
    val pitch_midi: MidiPitch?,
    val is_rest: Boolean,
    /** 展开时的源事件快照；指法、校准、排版都从这里取完整语义。 */
    val source_event: Event,
    /**
     * 本事件作为**连音起点**时的种类，键是 [Event.slur_ids] 里的字符串 id（与 [Slur.slur_id] 一致）。
     *
     * 为什么必须带出来：`source_event.slur_ids` 只有 id，种类在 [Score.slurs] 里。
     * 求解器若拿不到种类，只能一律按 [SlurKind.LEGATO] 处理，结果是击弦/勾弦
     * 跨把位、滑音缺 `is_slide` 标记——导出的谱在音乐上不可弹（T-0206 实测到）。
     *
     * 空 map 表示该事件不是任何连音的起点。作为**终点**的事件不需要这个字段。
     */
    val slur_kinds: Map<String, SlurKind> = emptyMap(),
)

data class Issue(
    val severity: IssueSeverity,
    /** 稳定错误码，例如 "TIE_PITCH_MISMATCH"。 */
    val code: String,
    val message: String,
    val measure_index: Int?,
    val note_id: NoteId?,
    val linear_index: LinearIndex?,
)

// ── 指法结果（方案 5.6 / 7.9） ─────────────────────────────────────────────

data class FingeringResult(
    val version: String,
    /** 输入时间轴的 [LinearTimeline.score_revision]；不一致即失效。 */
    val timeline_revision: Long,
    /** 权重表版本 + 算法版本，用于复现。 */
    val algo_version: String,
    /** 用户锁定、本次求解不得改动的音；与 `user_modified` 共同构成锁。 */
    val locked_note_ids: Set<NoteId>,
    /** 实际输出的候选数，1..max_candidates。 */
    val candidate_count: Int,
    /** 默认应用哪条候选，1 起；0 表示无解/无候选（此时 candidates 为空）。 */
    val selected_candidate_rank: Int,
    val candidates: List<FingeringSolution>,
    /** 无解事件；非空表示该区间物理不可达，不是静默丢音。 */
    val unsolvable: List<UnsolvableEvent>,
)

data class FingeringSolution(
    /** 候选排名，1 = 默认；同一结果内唯一。 */
    val candidate_rank: Int,
    val label: CandidateLabel,
    val total_cost: Double,
    /** 统计字段，用于 UI 对比与黄金集指标。 */
    val move_count: Int,
    val max_span: Int,
    val barre_count: Int,
    val hold_break_count: Int,
    /** 与时间轴同序、每个发声事件一条；休止符与纯延音终点不产生新 assignment。 */
    val assignments: List<FingeringAssignment>,
)

/** 方案 5.6 的逐音指法。字段名是冻结项，不得增删语义。 */
data class FingeringAssignment(
    val note_id: NoteId,
    val linear_index: LinearIndex,
    val chord_id: String?,
    /** 弦号 1..6。 */
    val string_id: Int,
    /** 品位 0..19。 */
    val fret: Int,
    /** 左手手指 1..4；空弦为 null。 */
    val left_finger: Int?,
    /** 右手 "p"/"i"/"m"/"a"；延音终点与连音目标必须为 null。 */
    val right_finger: String?,
    /** 横按组标识；同一次横按的音共享。 */
    val barre_group_id: String?,
    /** 手型引用；同一事件内的音共享。 */
    val hand_shape_id: String?,
    /** 所属把位（食指所在品；0 = 开放把位）。 */
    val position: Int,
    /** 因延音或长音保持。 */
    val is_hold: Boolean,
    val is_slide: Boolean,
    /** 该 assignment 属于哪条候选（与 [FingeringSolution.candidate_rank] 一致）。 */
    val candidate_rank: Int,
    /** 该音在该候选下的累计代价，供排序与解释。 */
    val total_cost: Double,
    val cost_breakdown: CostBreakdown,
    /** 硬约束必须为空；软规则违反会带 warn。 */
    val rule_violations: List<RuleViolation>,
    /** 用户手动改过。重算不得覆盖，且应视为隐式锁定。 */
    val user_modified: Boolean,
    /** 权重/算法版本，逐条记录以便复现。 */
    val algo_version: String,
)

/** 七项子代价，键名来自方案 5.6；每项非负、可解释。 */
data class CostBreakdown(
    val move: Double,
    val stretch: Double,
    val hold: Double,
    val melody: Double,
    val righthand: Double,
    val barre: Double,
    val position: Double,
    /** 可解释明细；至少记录换把的起止把位与移动时间窗口。 */
    val details: List<CostDetail>,
)

data class CostDetail(
    val kind: String,
    val description: String,
    val value: Double,
    val from_position: Int?,
    val to_position: Int?,
    val from_note_id: NoteId?,
    val to_note_id: NoteId?,
)

data class RuleViolation(
    /** 稳定规则码，例如 "HARD_STRING_CONFLICT"。 */
    val rule_id: String,
    val severity: RuleSeverity,
    val message: String,
)

data class UnsolvableEvent(
    val linear_index: LinearIndex,
    val note_id: NoteId,
    /** 物理不可达的原因，例如 "NO_STRING_FRET_COMBINATION"。 */
    val reason: String,
)

// ── 排版结果（方案 5.8） ───────────────────────────────────────────────────

enum class Orientation(val wire: String) { PORTRAIT("portrait"), LANDSCAPE("landscape") }

enum class LayoutMode(val wire: String) { PAGE("page"), SPREAD("spread"), PERFORMANCE("performance") }

enum class InvalidateReason(val wire: String) {
    EDIT("edit"), VIEWPORT("viewport"), ZOOM("zoom"), RULES("rules")
}

enum class PageBreakKind(val wire: String) { HARD("hard"), SOFT("soft") }

data class Viewport(
    val width_px: Double,
    val height_px: Double,
    val orientation: Orientation,
    /** 缩放系数；1.0 为 100%。滚动/缩放必须走 rebuild 或等价变换，不得改 event_x。 */
    val scale: Double,
)

data class MeasureSpan(val from: Int, val to: Int)

data class LinearSpan(val from: LinearIndex, val to: LinearIndex)

data class SystemLayout(
    val system_index: Int,
    val page_index: Int,
    /** 本行覆盖的谱面小节范围，闭区间。 */
    val measure_span: MeasureSpan,
    /**
     * 本行覆盖的线性事件范围，闭区间。
     * **允许因反复而非连续**：同一小节可能出现第 1 遍与第 2 遍的索引。
     * 与 [event_x] **不**要求等长——见 [event_x] 的说明。
     */
    val linear_index_span: LinearSpan,
    val y_top: Double,
    val y_bottom: Double,
    /**
     * 本行**印出**的列横向坐标，逻辑像素，行内升序。同一时刻的和弦共享一项。
     * 长度等于本行印出的列数，**不等于** [linear_index_span] 长度：排版按记谱顺序
     * 印一遍，反复段落不重复印，因此行内项数少于（或等于）span 覆盖的线性事件数。
     * 线性序号到列位置的映射由 [LayoutResult.eventX] 提供。
     * 五线谱、六线谱、指法标记、光标、错误高亮、批注锚点全部只读这里（F-04）。
     */
    val event_x: List<Px>,
    /** 实际绘制单元；坐标由排版确定，渲染层只消费。 */
    val glyphs: List<Glyph>,
)

data class Glyph(
    val glyph_id: String,
    /**
     * 字形种类。`kind` 是开放字符串（schema 只要求非空），新增种类不需要改契约：
     * notehead / stem / beam / tie / slur / accidental / ledger_line / staff_line /
     * string_line / fret_number / left_finger / right_finger / barline / clef / rest / other。
     *
     * `ledger_line`（谱表外的加线）与 `notehead` 同属最高优先级、不可移动，
     * 且是其他标记避让时的障碍（T-0301）。
     */

    val kind: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    /** 文本型 glyph（品位数字、pima）的内容；图形 glyph 为 null。 */
    val text: String?,
    /** 关联的线性事件；与事件无关的 glyph 为 null。 */
    val event_linear_index: LinearIndex?,
)

data class PageLayout(
    val page_index: Int,
    val systems: List<SystemLayout>,
    val page_breaks: List<PageBreak>,
)

data class PageBreak(
    /** 在该 system 之后分页。 */
    val after_system_index: Int,
    val kind: PageBreakKind,
)

data class BuiltFrom(
    val engine_version: String,
    val font_version: String,
    val rules_version: String,
)

// ── 听音与校准（方案 11） ─────────────────────────────────────────────────

data class PcmChunk(
    val chunk_id: String,
    val sample_rate_hz: Int,
    val channel_count: Int,
    /** 交错 PCM，[-1.0, 1.0]。数组身份不等价内容相等。 */
    val samples: FloatArray,
    /** 本块第一个采样的绝对时间（秒，双精度）。 */
    val start_time_seconds: Double,
    /** 单调递增，用于丢块检测。 */
    val sequence_number: Long,
)

data class PcmWindow(
    val window_id: String,
    val sample_rate_hz: Int,
    val samples: FloatArray,
    val start_time_seconds: Double,
)

data class StreamCtx(
    val session_id: String,
    val start_time_seconds: Double,
    val sample_rate_hz: Int,
    val hop_size_samples: Int,
)

data class OnsetEvent(
    val onset_id: String,
    /** 绝对时间（秒），与 [StreamCtx.start_time_seconds] 同一时基。 */
    val time_seconds: Double,
    /** 0.0..1.0；必须显式给出，不允许“没算置信度就给 1”。 */
    val confidence: Double,
    /** 起音强度（相对值），用于 UI 轻重与调试。 */
    val strength: Double,
    /** 所在分析帧号，便于回溯。 */
    val frame_index: Long,
)

data class PitchResult(
    /** false 时其余可空字段必须为 null。 */
    val detected: Boolean,
    val midi_pitch: MidiPitch?,
    /** 频率（Hz）；未检出为 null。 */
    val frequency_hz: Double?,
    /** 相对十二平均律的偏差，音分；未检出为 null。 */
    val cents_offset: Double?,
    /** 0.0..1.0。 */
    val confidence: Double,
    /** 窗口起始的绝对时间（秒）。 */
    val time_seconds: Double,
    /** 检测算法标识，例如 "probabilistic_yin/1.0"。 */
    val algorithm: String,
)

enum class ConfidenceTier(val wire: String) { CONFIRMED("confirmed"), SUSPECT("suspect"), UNDETERMINED("undetermined") }

enum class Judgement(val wire: String) {
    CORRECT("correct"), WRONG("wrong"), MISSED("missed"), EXTRA("extra"), UNDETERMINED("undetermined")
}

enum class ErrorType(val wire: String) {
    WRONG_PITCH("wrong_pitch"),
    MISSED_NOTE("missed_note"),
    EXTRA_NOTE("extra_note"),
    DURATION_SHORT("duration_short"),
    DURATION_LONG("duration_long"),
    RHYTHM_EARLY("rhythm_early"),
    RHYTHM_LATE("rhythm_late"),
    CHORD_MISSING_NOTE("chord_missing_note"),
    CHORD_EXTRA_NOTE("chord_extra_note"),
    VOICE_MISSING("voice_missing"),
    SUSTAIN_SHORT("sustain_short"),
    SLIDE_ORNAMENT_ANOMALY("slide_ornament_anomaly"),
    UNDETERMINED("undetermined"),
}

enum class Strictness(val wire: String) { STRICT("strict"), STANDARD("standard"), LENIENT("lenient") }

enum class DegradationMode(val wire: String) { NONE("none"), ONSET_ONLY("onset_only"), DISABLED("disabled") }

data class ConfidenceThresholds(
    /** ≥ confirmed 判为“确定”。默认 0.85（F-10）。 */
    val confirmed: Double,
    /** ≥ suspect 且 < confirmed 判为“疑似”。默认 0.6（F-10）；低于 suspect 不计入正确率。 */
    val suspect: Double,
) {
    init {
        require(suspect >= 0.0) { "suspect must be >= 0" }
        require(confirmed > suspect) { "confirmed must be > suspect" }
        require(confirmed <= 1.0) { "confirmed must be <= 1" }
    }
}

data class ErrorTolerance(
    /** 默认 ±50 音分。 */
    val pitch_cents: Double,
    /** 默认 ±120 ms。 */
    val rhythm_ms: Double,
    /** 默认 ±30%，0.30 表示 30%。 */
    val duration_ratio: Double,
)

data class CalibOptions(
    val thresholds: ConfidenceThresholds = ConfidenceThresholds(confirmed = 0.85, suspect = 0.60),
    val tolerance: ErrorTolerance = ErrorTolerance(pitch_cents = 50.0, rhythm_ms = 120.0, duration_ratio = 0.30),
    val strictness: Strictness = Strictness.STANDARD,
    /** 前瞻窗口事件数；禁止跨小节跳跃。 */
    val lookahead_events: Int = 8,
    val allow_tempo_tracking: Boolean = true,
    val cancellation: CancellationToken = CancellationToken.NONE,
)

data class NoteDeviation(
    val pitch_cents: Double?,
    val rhythm_ms: Double?,
    /** 实测时值 / 谱面时值 - 1；例如 0.35 表示长 35%。 */
    val duration_ratio: Double?,
)

data class NoteJudgement(
    val note_id: NoteId,
    val linear_index: LinearIndex,
    val measure_index: Int,
    val voice_index: Int,
    val judgement: Judgement,
    /** 0.0..1.0，必须显式给出。 */
    val confidence: Double,
    val tier: ConfidenceTier,
    val expected_pitch_midi: MidiPitch?,
    val observed_pitch_midi: MidiPitch?,
    val expected_onset_seconds: Double?,
    val observed_onset_seconds: Double?,
    val deviation: NoteDeviation?,
    /** judgement 为 WRONG/MISSED 等时给出；CORRECT 为 null。 */
    val error_type: ErrorType?,
    val suggested_fix: String?,
)

data class ExtraNote(
    /** 音频里多出来的起音；没有谱面 note_id。 */
    val onset_seconds: Double,
    val pitch_midi: MidiPitch?,
    val confidence: Double,
    val tier: ConfidenceTier,
)

data class PracticeSummary(
    /** 谱面参与判定的音符数（不含装饰音与纯延音终点）。 */
    val total_notes: Int,
    /** 实际判定的音符数（含 correct/wrong/missed/undetermined）。 */
    val judged_notes: Int,
    val correct_notes: Int,
    val wrong_notes: Int,
    val missed_notes: Int,
    val extra_notes: Int,
    /** 置信度低于 suspect 门限，不计入正确率。 */
    val undetermined_notes: Int,
    /** correct / (judged - undetermined)；分母为 0 时为 null。 */
    val accuracy: Double?,
    val accuracy_denominator: Int,
    /** 各错误类型计数，键为 [ErrorType.wire]。 */
    val error_counts: Map<String, Int>,
)

data class PracticeReport(
    val version: String,
    val report_id: String,
    val session_id: String,
    val timeline_revision: Long,
    /** ISO-8601 UTC。 */
    val started_at_utc: String,
    val ended_at_utc: String,
    val duration_seconds: Double,
    /** 音频文件或指纹引用；按隐私设置可为 null。 */
    val audio_ref: String?,
    val summary: PracticeSummary,
    val per_note: List<NoteJudgement>,
    val extra_notes: List<ExtraNote>,
    /** 用户忽略的误报（note_id）；不参与正确率。 */
    val ignored_error_note_ids: List<NoteId>,
    val manual_corrections: List<ManualCorrection>,
    val thresholds: ConfidenceThresholds,
    val degradation: Degradation,
)

data class ManualCorrection(
    val note_id: NoteId,
    val old_value: String,
    val new_value: String,
    val corrected_at_utc: String,
)

data class Degradation(
    val mode: DegradationMode,
    /** 降级原因，例如 "tremolo"；界面必须明示。 */
    val reason: String?,
)

data class CursorUpdate(
    /** 当前光标所在线性事件；未前进时保持上一次值。 */
    val linear_index: LinearIndex,
    val measure_index: Int,
    /** 对齐置信度 0..1。 */
    val confidence: Double,
    val tier: ConfidenceTier,
    /** 自上次 feed 以来新增的逐音判定；顺序稳定。 */
    val judged: List<NoteJudgement>,
    /** 该段是否已降级（轮指/泛音等）。 */
    val degraded: Boolean,
    /** 对齐时刻（秒），用于与音频时钟对表。 */
    val at_seconds: Double,
)

// ── 识别通道（方案 6） ─────────────────────────────────────────────────────

enum class ImageFormat(val wire: String) { PNG("png"), JPEG("jpeg"), GRAY8("gray8") }

enum class NoteProvenance(val wire: String) {
    PRINTED("printed"), HANDWRITTEN("handwritten"), ALGORITHM("algorithm")
}

data class RasterPage(
    val page_id: String,
    val width_px: Int,
    val height_px: Int,
    val dpi: Int,
    val format: ImageFormat,
    /** 编码后的图片字节；GRAY8 时为原始灰度。 */
    val bytes: ByteArray,
)

data class OmrOptions(
    /** 是否把 TAB 作为独立识别目标（方案 6.3.1）。 */
    val detect_tab: Boolean = true,
    /** 低于此质量分直接拒绝并提示重拍，不做“硬识别”。 */
    val quality_floor: Double = 0.5,
    /** 硬预算，超时即失败（iPad 单页 ≤15 s）。 */
    val time_budget_ms: Int = 15_000,
    val model_version: String = "oemer-onnx/1.0",
    val cancellation: CancellationToken = CancellationToken.NONE,
)

data class BoundingBox(
    /** 归一化页面坐标，0..1；不是原图像素。 */
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
)

data class RecognizedNote(
    val note_id: NoteId,
    val bbox: BoundingBox,
    /** 0.0..1.0。 */
    val confidence: Double,
    /** 印刷/手写/算法；手写指法必须为 HANDWRITTEN。 */
    val provenance: NoteProvenance,
    /** 该识别结果是否是手写指法标记；true 时不得写入 [Score] 的指法字段。 */
    val is_handwritten_fingering: Boolean,
)

data class UnparsedSymbol(
    val symbol_id: String,
    val bbox: BoundingBox,
    /** 原始类别标签；无法判别时为空字符串。 */
    val raw_label: String,
    val confidence: Double,
    val reason: String,
)

data class PageQuality(
    /** 0.0..1.0，多指标加权。 */
    val score: Double,
    /** 低分原因，例如 "blur"、"skew"、"shadow"。 */
    val reasons: List<String>,
)

data class OmrPageResult(
    val version: String,
    val page_index: Int,
    val score: Score,
    /** 每个识别音符都必须在这里有一条，带 bbox/置信度/来源。 */
    val recognized_notes: List<RecognizedNote>,
    /** 识别到但无法映射进 Score 的符号，不得丢弃。 */
    val unparsed_symbols: List<UnparsedSymbol>,
    val quality: PageQuality,
    val warnings: List<String>,
    /** 实测耗时（毫秒），用于性能预算对账。 */
    val elapsed_ms: Long,
    val engine_version: String,
)

// ── 知识库（方案 4.1） ─────────────────────────────────────────────────────

/** 知识库加载后的不可变快照。求解器只依赖它，不依赖平台文件系统。 */
interface KbHandle {
    val requested_version: String
    /** 实际生效版本；回退时是内置默认版本。 */
    val effective_version: String
    /** 是否发生回退；true 表示配置不合法或版本未知，已用默认值。 */
    val is_fallback: Boolean
    /** 回退原因；未回退为 null。 */
    val fallback_reason: String?

    /** 未知 id 必须回退标准定弦并标记（不抛异常）。 */
    fun tuning(id: String): Tuning

    /** 逐位置查询；越界是调用方缺陷，抛 IllegalArgumentException。 */
    fun fretPitch(stringId: Int, fret: Int): MidiPitch

    /** 未知版本必须回退内置默认权重并标记（不抛异常）。 */
    fun weights(version: String): WeightTable
}

data class Tuning(
    val version: String,
    val tuning_id: String,
    val name: String,
    /** 恰好 6 个，按 1..6 弦（细→粗）排列；F-06：线数恒为 6。 */
    val strings: List<StringTuning>,
)

data class StringTuning(
    /** 1..6，1 为最细弦。 */
    val string_id: Int,
    /** 空弦 MIDI；标准定弦为 E4=64, B3=59, G3=55, D3=50, A2=45, E2=40。 */
    val open_pitch_midi: MidiPitch,
    val open_pitch_name: String,
    /** 界面标签，例如 "1 弦 E"。 */
    val open_string_label: String,
)

data class WeightTable(
    val version: String,
    /** 引擎最低版本；低于此值必须回退而不是猜。 */
    val min_engine_version: String,
    val weights: FingeringWeights,
    val is_fallback: Boolean,
    val fallback_reason: String?,
)

/** 方案 7.7 的七项初始权重；非负，默认和为 1.0。 */
data class FingeringWeights(
    val move: Double,
    val stretch: Double,
    val hold: Double,
    val melody: Double,
    val righthand: Double,
    val barre: Double,
    val position: Double,
)

// ── 公共执行约束 ───────────────────────────────────────────────────────────

/**
 * 取消令牌。solve/build/recognize 必须在收到取消后 50 ms 内返回或抛
 * [ContractCancelledException]；实现可在每个事件/每行边界检查。
 */
fun interface CancellationToken {
    fun isCancelled(): Boolean

    companion object {
        /** 从不取消；测试与 CLI 使用。 */
        val NONE: CancellationToken = CancellationToken { false }
    }
}

data class SolveOptions(
    /** 束宽，F-09 默认 64；与 400 ms 单页预算绑定。 */
    val beam_width: Int = 64,
    /** 输出候选数，默认 3。 */
    val max_candidates: Int = 3,
    /** 单页硬预算，超时抛 [BudgetExceededException]。 */
    val time_budget_ms: Int = 400,
    /** 单事件手型上限，默认 48。 */
    val max_shapes_per_event: Int = 48,
    /** 显式锁定：这些 note_id 在任何候选、任何重算里都不得改变。 */
    val locked_note_ids: Set<NoteId> = emptySet(),
    /** 指定权重版本；null 使用知识库默认版本。 */
    val weights_version: String? = null,
    /** 确定性种子；同输入同种子必须同输出。 */
    val random_seed: Long = 0,
    val cancellation: CancellationToken = CancellationToken.NONE,
)

data class LayoutOptions(
    /** 缩放/重排硬预算，默认 200 ms（N-06）。 */
    val time_budget_ms: Int = 200,
    /** 强制重算时使用的规则版本；null 使用当前默认。 */
    val rules_version: String? = null,
    val cancellation: CancellationToken = CancellationToken.NONE,
)

data class Transform(
    /** 逻辑坐标 → 设备坐标的缩放。 */
    val scale_x: Double,
    val scale_y: Double,
    val translate_x: Double,
    val translate_y: Double,
)

/** 变音的来源。校对界面据此解释「这个音为什么是升的」。 */
enum class AlterSource(val wire: String) {
    /** 调号带来的（含调号为 0 时的自然音）。 */
    KEY_SIGNATURE("key_signature"),
    /** 本音自带临时记号。 */
    WRITTEN_ACCIDENTAL("written_accidental"),
    /** 同小节内前面同音名同八度的记号继承下来的。 */
    INHERITED_IN_MEASURE("inherited_in_measure"),
    /** 跨小节延音线从链首带过来的。 */
    TIE_CARRIED("tie_carried"),
}

/** 一个音的变音解析结果。 */
data class ResolvedAlteration(
    val note_id: NoteId,
    val measure_index: Int,
    /** 书写拼写的音名（C D E F G A B）。 */
    val step: String,
    val octave: Int,
    /** 谱面书写的 alter，可能为 null（没写）。 */
    val written_alter: Int?,
    /** 当前调号的 fifths。 */
    val key_fifths: Int,
    /** 调号在该音名上的 alter。 */
    val key_alter: Int,
    /** 套本音自己的记号之前，作用域里的值。 */
    val prior_alter: Int,
    /** 最终 alter，−2..+2。 */
    val resolved_alter: Int,
    val source: AlterSource,
    /** 若来源是继承或延音线携带，指向那个音的 id。 */
    val inherited_from: NoteId?,
)

/** [com.guitarscore.contract.Semantics.resolveAccidentals] 的结果。 */
data class AccidentalResolution(
    val version: String,
    val alterations: List<ResolvedAlteration>,
    /** 谱面缺拼写、无法判定的音（不猜不补）。 */
    val unresolved_note_ids: List<NoteId>,
    val issues: List<Issue>,
)
