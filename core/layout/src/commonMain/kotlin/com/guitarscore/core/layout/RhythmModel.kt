package com.guitarscore.core.layout

import com.guitarscore.contract.StemDirection

/**
 * 记谱时值（L-D6b）：从 `duration_tick` 反推符头填充、符干、符尾/符杠层数。
 *
 * 契约 `Event` 没有 `type` 字段，但时值积分（tick）已足以区分基本音符：
 * 以四分音符为 1，`whole=4, half=2, quarter=1, eighth=0.5, sixteenth=0.25, ...`。
 * 附点时值（1.5、0.75 等）取「不大于它的最大基本时值」，因此附点四分 → 四分、
 * 附点八分 → 八分；附点本身由契约 1.1.0 的 `Event.dots` 与 L-D6d 负责（见 [dotsOf]）。
 *
 * 三连音/连音组的时值会落到两个基本值之间（如 0.333、0.667），同样向下取整。
 * L-D6m 起覆盖到 1024 分（SMuFL `rest128th`–`rest1024th`、符尾码位 E248–E24F）；
 * 比 1024 分音符更短的时值按 1024 分处理。更短的 ticks 能否精确表示取决于
 * `ticks_per_quarter`（1024 分需要 TPQ 是 256 的整数倍）。
 */
internal enum class NoteValue(val baseQuarters: Double, val flags: Int) {
    WHOLE(4.0, 0),
    HALF(2.0, 0),
    QUARTER(1.0, 0),
    EIGHTH(0.5, 1),
    SIXTEENTH(0.25, 2),
    THIRTY_SECOND(0.125, 3),
    SIXTY_FOURTH(0.0625, 4),
    HUNDRED_TWENTY_EIGHTH(0.03125, 5),
    TWO_HUNDRED_FIFTY_SIXTH(0.015625, 6),
    FIVE_HUNDRED_TWELFTH(0.0078125, 7),
    THOUSAND_TWENTY_FOURTH(0.00390625, 8),
    ;

    /** 全音符没有符干；二分及更短都有。 */
    val needsStem: Boolean get() = this != WHOLE

    /** 二分/全音符是空心符头；四分及更短是实心符头。 */
    val isOpenHead: Boolean get() = this == WHOLE || this == HALF

    /** 文本/字形 wire 名（小写）：whole/half/quarter/eighth/... */
    val wire: String get() = name.lowercase()
}

/**
 * 装饰音类型 → 符尾数与符尾语义 token 名（L-D6l，契约 1.2.0 `Event.grace_type`）。
 *
 * 装饰音 `duration_tick = 0`，时值不能反推类型；这里只读 MusicXML `<type>` 的小写值。
 * quarter 及更长的 type 没有符尾（仍按 L-D6g 的小黑符头 + 符干画）；`wire` 是渲染层
 * Smufl.flag 识别的 token 前缀（eighth / sixteenth / ... / thousand_twenty_fourth）。
 */
internal data class GraceNoteShape(val flags: Int, val wire: String)

/** 时值与符干的纯函数；排版与宽度模型共用，避免各自算一套。 */
internal object Rhythm {

    private val VALUES_DESC: List<NoteValue> = NoteValue.entries.sortedByDescending { it.baseQuarters }

    /**
     * 从时值取基本音符值。装饰音（`duration_tick=0`）返回 null：0 tick 不能被猜成
     * 某个时值；装饰音的小符头/符干/斜杠由 L-D6g 单独处理。
     */
    fun valueOf(event: LayoutEvent, ticksPerQuarter: Int): NoteValue? {
        if (event.is_rest || event.is_grace) return null
        return valueOf(event.duration_tick, ticksPerQuarter)
    }

    fun valueOf(durationTick: Long, ticksPerQuarter: Int): NoteValue? {
        if (durationTick <= 0L) return null
        val tpq = if (ticksPerQuarter > 0) ticksPerQuarter.toDouble() else 480.0
        val quarters = durationTick.toDouble() / tpq
        return VALUES_DESC.firstOrNull { quarters + TIME_EPSILON >= it.baseQuarters }
            ?: NoteValue.THOUSAND_TWENTY_FOURTH
    }

    /**
     * 休止符的时值字形（L-D6e）：与音符同一个 `duration_tick` → 基本时值映射，但
     * 休止符不参与符干/符尾推导。`duration_tick <= 0`（缺时值/异常数据）保守退回四分
     * 休止，保持本批之前「所有休止都画四分」的读法；非休止符返回 null。
     */
    fun restValueOf(event: LayoutEvent, ticksPerQuarter: Int): NoteValue? {
        if (!event.is_rest) return null
        // 全小节休止：从 0 开始且时值覆盖整个小节。制谱惯例不论拍号都画全休止符；
        // 不先看小节时长的话，3/4 的 1440 tick 会被 valueOf 取成二分休止（2 ≤ 3 < 4）。
        if (event.onset_tick <= 0L &&
            event.measure_duration_tick > 0L &&
            event.duration_tick >= event.measure_duration_tick
        ) {
            return NoteValue.WHOLE
        }
        return valueOf(event.duration_tick, ticksPerQuarter) ?: NoteValue.QUARTER
    }

    /**
     * 休止符字形**原点**相对五线谱中线的竖向偏移（space，正数=向上）。
     * SMuFL 规定全休止符挂在线 4（staff position 2，即中线以上 1 space），二分及
     * 更短休止符的原点在中线；渲染层按这个原点落笔，而不是按墨迹盒中心居中。
     */
    fun restOriginAboveMiddleSpaces(value: NoteValue, rules: LayoutRules): Double =
        if (value == NoteValue.WHOLE) rules.whole_rest_staff_position_steps * 0.5 else 0.0

    /**
     * 谱面附点个数（L-D6d）。契约 1.1.0 `Event.dots`：
     * - 非 null：以印刷值为准（0=明确无附点；N=附点个数）；
     * - null：旧数据/手工构造/音频转写等未携带来源，退回按时值保守推断
     *   （[inferredDots]）：基本时值 × (2 − 2^-dots) 恰好等于时值时取该附点数。
     *   这保留了 1.0.0 数据「附点时值隐含附点」的读法，又不影响明确 0 的数据。
     */
    fun dotsOf(event: LayoutEvent, ticksPerQuarter: Int): Int {
        event.source.dots?.let { return it.coerceAtLeast(0) }
        return inferredDots(event.duration_tick, ticksPerQuarter)
    }

    /**
     * 由时值推断附点（仅当 `Event.dots == null`）。最多识别 3 个附点；基本时值沿用
     * [valueOf] 的向下取整，因此附点三连音等「时值落在两个基本值之间」的旧数据不会
     * 被误判为附点。需要区分同值不同记号时，必须由解析方写入 `Event.dots`。
     */
    fun inferredDots(durationTick: Long, ticksPerQuarter: Int): Int {
        if (durationTick <= 0L) return 0
        val value = valueOf(durationTick, ticksPerQuarter) ?: return 0
        val tpq = if (ticksPerQuarter > 0) ticksPerQuarter.toDouble() else 480.0
        val quarters = durationTick.toDouble() / tpq
        for (dots in 0..3) {
            val factor = 2.0 - 1.0 / (1 shl dots).toDouble()
            if (kotlin.math.abs(quarters - value.baseQuarters * factor) <= DOT_TOLERANCE) return dots
        }
        return 0
    }

    /**
     * 附点在音符/休止符右侧额外占用的横向宽度（space），不含音符/休止符本体。
     * 排版字形与 [MinWidthModel] 共用这一条公式：gap + 2×radius + (dots−1)×间距。
     * L-D6l 起带 [scale]（装饰音按 grace_note_scale 缩小）；默认 1.0 与旧公式逐位一致。
     */
    fun dotAdvanceSpaces(rules: LayoutRules, dots: Int, scale: Double = 1.0): Double {
        if (dots <= 0) return 0.0
        return (rules.augmentation_dot_gap_spaces +
            rules.augmentation_dot_radius_spaces * 2.0 +
            (dots - 1) * rules.augmentation_dot_spacing_spaces) * scale
    }

    /**
     * L-D6l：装饰音 `<type>` → 符尾形状。只认 MusicXML 规范小写值；未知/缺失返回 null
     * （不猜）。quarter 及更长的类型返回 0 符尾（L-D6g 的小黑符头 + 符干不变）。
     */
    fun graceShapeOf(type: String?): GraceNoteShape? = when (type?.trim()?.lowercase()) {
        "eighth" -> GraceNoteShape(1, "eighth")
        "16th" -> GraceNoteShape(2, "sixteenth")
        "32nd" -> GraceNoteShape(3, "thirty_second")
        "64th" -> GraceNoteShape(4, "sixty_fourth")
        "128th" -> GraceNoteShape(5, "hundred_twenty_eighth")
        "256th" -> GraceNoteShape(6, "two_hundred_fifty_sixth")
        "512th" -> GraceNoteShape(7, "five_hundred_twelfth")
        "1024th" -> GraceNoteShape(8, "thousand_twenty_fourth")
        "quarter", "half", "whole", "breve", "long", "maxima" -> GraceNoteShape(0, "")
        else -> null
    }

    /**
     * L-D6l：一组装饰音（同一声部的装饰音和弦）的符尾形状。取符尾数最多的成员；
     * 全部未知/缺失时返回 null（不画符尾，保留旧行为）。装饰音和弦各音通常同 type。
     */
    fun graceShapeOf(events: List<LayoutEvent>): GraceNoteShape? =
        events.asSequence()
            .mapNotNull { graceShapeOf(it.source.grace_type) }
            .maxByOrNull { it.flags }

    /**
     * L-D6l：装饰音是否画斜杠。`grace_slash=false` 明确不画；`true` 或 `null`
     * （旧数据/未携带）沿用 L-D6g 的口径画斜杠。判定按组，保证和弦只画/不画一条。
     */
    fun drawsGraceSlash(events: List<LayoutEvent>): Boolean =
        events.any { it.source.grace_slash != false }

    /** 一列最带「节奏信息」的音符：取基本时值最短的那个（附点/连音不影响符尾层数）。 */
    fun columnValue(column: LayoutColumn, ticksPerQuarter: Int): NoteValue? =
        columnValue(column.events, ticksPerQuarter)

    /** 一组音符（同声部/同列）里时值最短的那个；符尾层数只看这一组。 */
    fun columnValue(events: List<LayoutEvent>, ticksPerQuarter: Int): NoteValue? =
        events.asSequence()
            .filter { !it.is_rest && !it.is_grace }
            .mapNotNull { valueOf(it, ticksPerQuarter) }
            .minByOrNull { it.baseQuarters }

    /** 一列里第一个显式声明的符干方向（和弦各音通常相同，取第一个声明）。 */
    fun explicitDirection(column: LayoutColumn): StemDirection? =
        explicitDirection(column.events)

    /** 一组音符里第一个显式声明的符干方向。 */
    fun explicitDirection(events: List<LayoutEvent>): StemDirection? =
        events.asSequence()
            .filter { !it.is_rest }
            .mapNotNull { it.source.stem_direction }
            .firstOrNull()

    /**
     * 默认符干方向：五线谱中线以下向上、中线以上向下；跨中线的和弦看哪一侧离中线更远，
     * 距离相等时向下（与「中线音向下」的惯例一致，避免中线音没有依据地向上）。
     */
    fun defaultDirection(steps: List<Int>, middleLineStep: Int): StemDirection {
        if (steps.isEmpty()) return StemDirection.DOWN
        val lowest = steps.min()
        val highest = steps.max()
        if (highest < middleLineStep) return StemDirection.UP
        if (lowest > middleLineStep) return StemDirection.DOWN
        val above = highest - middleLineStep
        val below = middleLineStep - lowest
        return if (below > above) StemDirection.UP else StemDirection.DOWN
    }

    /**
     * 有效的符杠组：至少跨两列，且组内每个事件都有符尾（八分及更短）。
     *
     * 单列组、含四分/二分/全音符的组、含休止符/装饰音的组都不算；这些事件退回
     * 逐音符尾，不画一根跨不过去的符杠。组 id 只来自契约 `Event.beam_group_id`。
     */
    fun validBeamGroupIds(columns: List<LayoutColumn>, ticksPerQuarter: Int): Set<String> {
        val entries = beamEntries(columns)
        val valid = LinkedHashSet<String>()
        for ((id, groupEntries) in entries) {
            if (groupEntries.map { it.first }.distinct().size < 2) continue
            val allFlagged = groupEntries.all { (_, event) ->
                val value = Rhythm.valueOf(event, ticksPerQuarter) ?: return@all false
                value.flags > 0
            }
            if (allFlagged) valid.add(id)
        }
        return valid
    }

    /** 全部带 `beam_group_id` 的事件，按组 id 首次出现顺序。 */
    internal fun beamEntries(columns: List<LayoutColumn>): Map<String, List<Pair<Int, LayoutEvent>>> {
        val entries = LinkedHashMap<String, MutableList<Pair<Int, LayoutEvent>>>()
        for ((index, column) in columns.withIndex()) {
            for (event in column.events) {
                val id = event.source.beam_group_id ?: continue
                entries.getOrPut(id) { ArrayList() }.add(index to event)
            }
        }
        return entries
    }

    private const val TIME_EPSILON: Double = 1e-9
    private const val DOT_TOLERANCE: Double = 1e-6
}

/** 一列在 L-D6b 里的节奏信息。 */
internal data class ColumnRhythmInfo(
    /** 本列最短音符的基本时值；休止/装饰音列为 null（装饰音仍由 [direction] 给出符干方向）。 */
    val value: NoteValue?,
    /** 符干方向；没有音符时为 null。 */
    val direction: StemDirection?,
    /** 本列所属的有效符杠组；逐音符尾时为 null。 */
    val beamGroupId: String?,
)

/** 一个有效符杠组（按首次出现的列序排列）。 */
internal data class BeamGroupPlan(
    val groupId: String,
    val direction: StemDirection,
    /**
     * 符杠组所属声部（取组内第一个事件的 `voice_index`）。同一 onset 的两个声部
     * 各有符杠时，符干长度/符尾层数只能看本声部，不能把另一声部的音算进来。
     */
    val voiceIndex: Int,
    /** 组内各列在整份 [RhythmPlan] 的 column 列表中的下标，升序、去重。 */
    val columnIndices: List<Int>,
)

/**
 * 一列里属于同一根符干的一组音符（L-D11）。
 *
 * 单声部列只有一组，几何与 L-D6b 之前逐位相同。同 onset 的多声部按 `voice_index`
 * 拆组：每组自己的时值、显式/默认方向、符杠组；于是各声部能有自己的符干与符尾。
 * 符头仍共用一个 `event_x`（F-04）。
 */
internal data class StemGroupInfo(
    val voiceIndex: Int,
    /** 本组在本列的音符（不含休止符/装饰音），保持列内记谱顺序。 */
    val events: List<LayoutEvent>,
    /** 本组最短基本时值；休止/装饰音组为 null。 */
    val value: NoteValue?,
    /** 本组的符干方向；没有音符时为 null。 */
    val direction: StemDirection?,
    /** 本组在本列所属的有效符杠组；逐音符尾时为 null。 */
    val beamGroupId: String?,
    /**
     * L-D12：同向符干声部的横向错位量（space）。方向相反的声部为 0；同一方向按
     * 平均线位从低到高分别留 0、1、2… 个符头宽。TAB 侧标记不跟着移动。
     */
    val xOffsetSpaces: Double = 0.0,
)

/**
 * 全局节奏计划（L-D6b）：每一列的时值/方向/是否成杠，以及全部有效符杠组。
 *
 * 在 `LayoutModel` 的列上只算一次；排版字形和最小宽度模型都读同一份计划，保证
 * 「宽度里算了符尾」与「实际发了符尾」不会各算一套。符杠组跨列，所以必须按全局
 * 列算，不能只按单个 system 算（断行禁止切开有效符杠组，见 `blockedBoundaries`）。
 */
internal class RhythmPlan(
    val columns: List<LayoutColumn>,
    private val rules: LayoutRules,
    private val ticksPerQuarter: Int,
) {
    private val vertical = VerticalMapper(rules, staff_top = 0.0)
    private val middleLineStep: Int = rules.staff_line_count - 1

    /** 有效符杠组：先确定组方向，再让列信息引用它。 */
    val beamGroups: List<BeamGroupPlan> = run {
        val validIds = Rhythm.validBeamGroupIds(columns, ticksPerQuarter)
        Rhythm.beamEntries(columns).mapNotNull { (id, groupEntries) ->
            if (id !in validIds) return@mapNotNull null
            val voiceIndex = groupEntries.first().second.source.voice_index
            val columnIndices = groupEntries.map { it.first }.distinct().sorted()
            // L-D13：带符杠的和弦按「本声部在本组这些列里的全部音」定方向。此前只
            // 看带 `beam_group_id` 的音；和弦只有最高音带 id 时，方向会被那一个音
            // 带偏，低音在同一根符干上却被迫反向。
            val voiceNotes = columnIndices.flatMap { columnIndex ->
                columns[columnIndex].events.filter {
                    !it.is_rest && !it.is_grace && it.source.voice_index == voiceIndex
                }
            }
            val explicit = voiceNotes.asSequence()
                .mapNotNull { it.source.stem_direction }
                .firstOrNull()
            val direction = explicit ?: Rhythm.defaultDirection(
                voiceNotes.mapNotNull { vertical.staffSteps(it) },
                middleLineStep,
            )
            BeamGroupPlan(
                groupId = id,
                direction = direction,
                voiceIndex = voiceIndex,
                columnIndices = columnIndices,
            )
        }
    }

    /** 符杠组 id → 组（组 id 由 beamEntries 的 Map 唯一产生，不会重复）。 */
    internal val beamGroupById: Map<String, BeamGroupPlan> = beamGroups.associateBy { it.groupId }

    /** 每列的节奏信息，按 [columns] 下标索引。没有音符的列（纯休止/空列）value=null。 */
    val columnInfo: List<ColumnRhythmInfo> = columns.mapIndexed { index, column ->
        val value = Rhythm.columnValue(column, ticksPerQuarter)
        val beamGroup = column.events.mapNotNull { it.source.beam_group_id }
            .asSequence()
            .mapNotNull { beamGroupById[it] }
            .firstOrNull { index in it.columnIndices }
        // L-D6g：装饰音列没有时值（value=null），但仍需要符干方向；休止符/空列才是
        // 真正没有方向和符干的列。主音列里不会混入装饰音（LayoutModel 已拆分）。
        val hasNotes = column.events.any { !it.is_rest }
        val direction = if (!hasNotes) {
            null
        } else {
            beamGroup?.direction ?: Rhythm.explicitDirection(column) ?: Rhythm.defaultDirection(
                column.events.filter { !it.is_rest }.mapNotNull { vertical.staffSteps(it) },
                middleLineStep,
            )
        }
        ColumnRhythmInfo(
            value = value,
            direction = direction,
            beamGroupId = beamGroup?.groupId,
        )
    }

    /**
     * L-D11：同 onset 的多声部各自成组，[GlyphFactory] 按组发符干/符尾。
     *
     * L-D13：装饰音列也按 `voice_index` 拆组；单声部装饰音和弦仍只有一组（L-D6g），
     * 多声部共列时各发各的符干/斜杠并按同向规则错位。普通列按 `voice_index` 分组，
     * 单声部列只有一组——因此单声部谱面与 L-D6b 逐位一致。
     */
    val columnStemGroups: List<List<StemGroupInfo>> = columns.mapIndexed { index, column ->
        if (column.is_grace) {
            val notes = column.events.filter { !it.is_rest }
            val groups = notes.groupBy { it.source.voice_index }.values.map { groupEvents ->
                val direction = Rhythm.explicitDirection(groupEvents)
                    ?: Rhythm.defaultDirection(
                        groupEvents.mapNotNull { vertical.staffSteps(it) },
                        middleLineStep,
                    )
                StemGroupInfo(
                    voiceIndex = groupEvents.first().source.voice_index,
                    events = groupEvents,
                    value = Rhythm.columnValue(groupEvents, ticksPerQuarter),
                    direction = direction,
                    beamGroupId = null,
                )
            }
            offsetSameDirection(groups, headWidth = rules.grace_notehead_width_spaces)
        } else {
            val notes = column.events.filter { !it.is_rest && !it.is_grace }
            val groups = notes.groupBy { it.source.voice_index }.values.map { groupEvents ->
                val beamGroup = groupEvents.asSequence()
                    .mapNotNull { it.source.beam_group_id }
                    .mapNotNull { beamGroupById[it] }
                    .firstOrNull { index in it.columnIndices }
                val direction = beamGroup?.direction
                    ?: Rhythm.explicitDirection(groupEvents)
                    ?: Rhythm.defaultDirection(
                        groupEvents.mapNotNull { vertical.staffSteps(it) },
                        middleLineStep,
                    )
                StemGroupInfo(
                    voiceIndex = groupEvents.first().source.voice_index,
                    events = groupEvents,
                    value = Rhythm.columnValue(groupEvents, ticksPerQuarter),
                    direction = direction,
                    beamGroupId = beamGroup?.groupId,
                )
            }
            // L-D12：同一方向有多个声部时，按平均线位给除最低者外的声部一个符头宽
            // 的右移量；方向相反的两路声部保持原位（视觉 18 等既有谱面不变）。
            offsetSameDirection(groups)
        }
    }

    /** 同向声部按平均线位错位；普通列步长为普通符头宽，装饰音列用装饰音符头宽。 */
    private fun offsetSameDirection(
        groups: List<StemGroupInfo>,
        headWidth: Double = rules.notehead_width_spaces,
    ): List<StemGroupInfo> {
        val offsets = MultiVoiceDisplacement.offsets(
            groups,
            rules,
            vertical::staffSteps,
            headWidthSpaces = headWidth,
        )
        return groups.map { group ->
            val offset = offsets[group.voiceIndex]
            if (offset == null) group else group.copy(xOffsetSpaces = offset)
        }
    }

    /** note_id → 它在本列所属的符干组；用于符尾宽度与弧端点取该声部的方向。 */
    private val stemGroupByNoteId: Map<String, StemGroupInfo> = buildMap {
        columnStemGroups.forEach { groups ->
            groups.forEach { group ->
                group.events.forEach { put(it.note_id, group) }
            }
        }
    }

    /**
     * 整改 A-2 的三连音组（推断，契约不改）：供 `GlyphFactory` 在五线谱与六线谱两侧
     * 各标一个 `3`。检测失败/时值不是三连音时为空列表，不影响既有几何。
     */
    val tripletGroups: List<TripletGroup> = TripletDetection.detect(
        columns = columns,
        ticksPerQuarter = ticksPerQuarter,
        beamGroups = beamGroups,
        columnStemGroups = columnStemGroups,
    )

    /** 某个音符在本列所属的符干组；休止符/未知音返回 null。 */
    fun stemGroupFor(event: LayoutEvent): StemGroupInfo? = stemGroupByNoteId[event.note_id]
}
