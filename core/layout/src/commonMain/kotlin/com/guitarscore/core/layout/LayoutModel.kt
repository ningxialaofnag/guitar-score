package com.guitarscore.core.layout

import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LinearIndex
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Measure
import com.guitarscore.contract.NoteId
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Score
import com.guitarscore.contract.Tick
import kotlin.math.max
import kotlin.math.sqrt

/*
 * 排版内部模型：谱面事件 → 列（同一时刻的和弦/多声部共享一个 x）→ system。
 *
 * 这一层不产出任何契约类型，只有 [ScoreLayoutEngine] 会把它翻译成
 * SystemLayout / LayoutResult。把它单独放是因为「列」是 event_x 唯一性的物理载体：
 * 一个列只有一个 x，列里所有事件都读它，五线谱与六线谱不可能各算一套。
 *
 * ## 排版按记谱顺序，不按演奏顺序（RFC-2026-003）
 *
 * 遍历的是 `score.measures`，一次，每个小节恰好印一次。**反复的段落只印一遍**，
 * 靠反复记号表示——按遍数印会把一首 32 小节反复 5 次的曲子印成 160 小节。
 *
 * [LinearTimeline] 因此不参与任何几何计算：它的唯一用途是建立「线性序号 → 谱面位置」
 * 的映射（[LayoutModel.columnByLinearIndex]），供光标跟随与错误高亮使用。有反复时
 * 同一个 `note_id` 在时间轴里出现多次（一遍一次），它们全部映射到**同一个列**，
 * 于是 `eventX(li)` 对多遍返回同一个 x——这正是「只印一遍」的直接推论。
 *
 * 列上的绝对时间取 `measure.start_tick + event.onset_tick`（记谱位置），与遍数无关。
 */

/** 契约里的 `contract` 名，出现在异常信息里。 */
internal const val LAYOUT_CONTRACT_NAME: String = "build"

/** 映射数组里「没有对应项」的哨兵值（线性序号没有谱面列 / 没有行号）。 */
internal const val UNMAPPED: Int = -1

/**
 * 一个**谱面事件**：在记谱顺序里恰好出现一次（和弦音、休止符、延音两端都是独立事件）。
 *
 * [linear_indices] 是这个谱面位置对应的时间轴线性序号：
 * - 无反复时恰好一个；
 * - 有反复时同一 `note_id` 的每一遍各一个（升序），它们共享同一个谱面位置。
 */
internal data class LayoutEvent(
    val source: Event,
    /** 映射到本谱面事件的线性序号，升序；时间轴没覆盖它时为空列表。 */
    val linear_indices: List<LinearIndex>,
    val fingering: FingeringAssignment?,
    /**
     * 所属小节的记谱时长（tick），由 [layoutModel] 从外层 `Measure.duration_ticks`
     * 带入。L-D6e：全小节休止（`onset=0` 且时值 ≥ 小节时长）在 2/4、3/4、6/8 等
     * 拍号里也要画成全休止符；没有这个上下文时只能按基本时值取整（3/4 会误判
     * 二分休止）。手工构造的测试事件默认 0（不启用全小节判定）。
     */
    val measure_duration_tick: Tick = 0L,
) {
    val note_id: NoteId get() = source.note_id
    val measure_index: Int get() = source.measure_index
    val onset_tick: Tick get() = source.onset_tick
    val duration_tick: Tick get() = source.duration_tick
    val is_rest: Boolean get() = source.is_rest
    val is_grace: Boolean get() = source.is_grace

    /**
     * 字形关联的线性序号：同一谱面位置的多遍里取**最早的一遍**。
     *
     * 渲染层高亮一个音时读的是 [com.guitarscore.contract.LayoutResult.eventX]，
     * 那个入口对多遍返回同一个 x；字形只能挂一个序号，取最早的一遍最不容易误导。
     */
    val primary_linear_index: LinearIndex? get() = linear_indices.firstOrNull()

    // 指法优先取 FingeringResult（它是指法的唯一权威），
    // 没有结果时退回 Event 上已选定的字段，保证「指法未就绪也先出谱」。
    val string_id: Int? get() = fingering?.string_id ?: source.string_id
    val fret: Int? get() = fingering?.fret ?: source.fret
    val left_finger: Int? get() = fingering?.left_finger ?: source.left_finger
    val right_finger: String? get() = fingering?.right_finger ?: source.right_finger

    /**
     * 品位数字是否需要单独标（ADR-044 / 路线 F-D3）。
     *
     * 用**指法结果的把位**参与推导；没有指法结果时 `position` 未知，[FretLabelPolicy]
     * 保守返回 true（照旧标出所有非空弦品位数字），不会误省。
     */
    val needs_fret_label: Boolean
        get() = FretLabelPolicy.needsFretLabel(fret, fingering?.position, left_finger)

    /** 所属延音链；非延音事件为 null。延音线是「不可拆组」的依据。 */
    val tie_group_id: String? get() = source.tie?.tie_group_id
}

/**
 * 一个横向列：同一个谱面位置同时发声的全部事件（和弦音、多声部同时发声）。
 *
 * **一列只有一个 x**。这是 F-04 在实现里的落点：五线谱与六线谱都从这个列读
 * `event_x`，不存在「按弦品重算」的入口。
 */
internal class LayoutColumn(
    val events: List<LayoutEvent>,
    /** 这一列是不是它所在小节的第一个列（决定能否在小节线上断行）。 */
    val is_measure_start: Boolean,
    /** 记谱顺序下的绝对 onset（`measure.start_tick + onset_tick`），间距模型只认它。 */
    val absolute_onset_tick: Tick,
) {
    val measure_index: Int = events.first().measure_index
    /** 小节内相对 onset（tick）。 */
    val onset_tick: Tick = events.first().onset_tick

    /**
     * 本列是否是一列装饰音（L-D6g）。装饰音不占记谱时间，同一 onset 的装饰音会按
     * 书写顺序拆成主音之前的独立列；主音列不含装饰音，所以这个判断对两列是互斥的。
     */
    val is_grace: Boolean get() = events.isNotEmpty() && events.all { it.is_grace }

    /** 本列涉及的延音链集合（去重、保持首次出现顺序，便于复现）。 */
    val tie_groups: List<String> = buildList {
        events.forEach { event ->
            val group = event.tie_group_id
            if (group != null && group !in this) add(group)
        }
    }

    /** 本列覆盖的全部线性序号（多遍共享同一列时会有多个）。 */
    val linear_indices: List<LinearIndex> = events.flatMap { it.linear_indices }
}

/**
 * 排版的内部输入：[columns] 按记谱顺序排好，[columnByLinearIndex] 是契约要求的
 * 「线性序号 → 谱面位置」映射。
 */
internal class LayoutModel(
    val columns: List<LayoutColumn>,
    /**
     * `linear_index → columns 下标`。长度 = 时间轴事件数；每个条目都必须被填上
     * （构建时校验：时间轴的每个事件都能在乐谱里找到谱面位置）。
     */
    val columnByLinearIndex: IntArray,
)

/**
 * 小节内按 `(onset_tick, voice_index, note_id)` 排序后的事件序列。
 *
 * 单声部（绝大多数吉他谱）直接用契约已排好序的列表，不再复制/排序一次；
 * 多声部才合并，判据与时间轴构建方写死的口径一致。
 */
private fun Measure.scheduledEvents(): List<Event> {
    if (voices.size == 1) return voices[0].events
    return voices.flatMap { it.events }
        .sortedWith(compareBy({ it.onset_tick }, { it.voice_index }, { it.note_id }))
}

/** 建模型过程中临时持有的谱面事件（线性序号要事后才能挂上）。 */
private class PrintedEvent(
    val source: Event,
    val fingering: FingeringAssignment?,
    /** `measure.start_tick + source.onset_tick`；用外层 Measure 的起点，不自己累加。 */
    val absolute_onset_tick: Tick,
    val measure_duration_tick: Tick,
) {
    val linearIndices: MutableList<LinearIndex> = ArrayList(1)
}

/**
 * 把 `score` + `timeline` + `fingering` 摊成「记谱顺序的列 + 线性序号映射」。
 *
 * 步骤与它们的理由：
 * 1. 遍历 `score.measures`（一次、按列表顺序），每个小节内按 `(onset_tick,
 *    voice_index, note_id)` 排序后摊平——与时间轴构建方写死的排序口径一致，
 *    但**排序只影响列内顺序，不影响列的位置**；
 * 2. `Event.note_id` 在整份乐谱里必须唯一（契约：「同一次解析内唯一」）；重名会让
 *    「线性序号 → 谱面位置」有歧义，直接拒绝；
 * 3. 逐个线性事件按 `note_id` 找到谱面事件、把线性序号挂上去，并核对
 *    `score_measure_index` 与该事件所在小节一致；对不上说明时间轴与乐谱不是同一份
 *    内容，拒绝——否则 `eventX(li)` 无处可指；
 * 4. 按 `(measure_index, 绝对 onset)` 把相邻谱面事件折成列；L-D6g 起同一 onset 的
 *    装饰音另拆成主音之前的独立列（装饰音和弦仍一列）；
 * 5. 反查 `linear_index → 列`，供 `eventX` 与光标使用。
 */
internal fun layoutModel(
    score: Score,
    timeline: LinearTimeline,
    fingering: FingeringResult,
): LayoutModel {
    val fingeringByNote = fingeringByNoteId(fingering)
    val printed = ArrayList<PrintedEvent>(
        score.measures.sumOf { measure -> measure.voices.sumOf { it.events.size } },
    )
    // note_id → 谱面事件。用显式顺序的 [printed] 保住排版顺序，这个表只负责反查。
    val byNoteId = HashMap<String, PrintedEvent>(printed.size * 2)

    for (measure in score.measures) {
        for (event in measure.scheduledEvents()) {
            val printedEvent = PrintedEvent(
                source = event,
                fingering = fingeringByNote[event.note_id],
                absolute_onset_tick = measure.start_tick + event.onset_tick,
                measure_duration_tick = measure.duration_ticks,
            )
            // Event.note_id 在同一次解析内唯一；重名会让「线性序号 → 谱面位置」有歧义。
            if (byNoteId.put(event.note_id, printedEvent) != null) {
                throw ContractPreconditionException(
                    LAYOUT_CONTRACT_NAME,
                    "note_id=${event.note_id} 在乐谱里出现了多次；" +
                        "Event.note_id 在同一次解析内必须唯一",
                )
            }
            printed.add(printedEvent)
        }
    }

    attachLinearIndices(byNoteId, timeline)

    val columns = buildColumns(printed)
    val columnByLinearIndex = mapLinearIndicesToColumns(columns, timeline.events.size)
    return LayoutModel(columns = columns, columnByLinearIndex = columnByLinearIndex)
}

/**
 * 指法按 `note_id` 关联。
 *
 * 契约的 `FingeringAssignment` 带 `linear_index`，反复谱面里同一个 `note_id` 会有
 * 多条（每遍一条，指法理论上可以不同）。但谱面上这个音只有一个位置，所以只能取一条：
 * 取**线性序号最小**的那条（最早的一遍），保证确定性——不依赖候选里 assignment 的
 * 排列顺序。
 */
private fun fingeringByNoteId(fingering: FingeringResult): Map<NoteId, FingeringAssignment> {
    val selected = fingering.candidates
        .firstOrNull { it.candidate_rank == fingering.selected_candidate_rank }
        ?: fingering.candidates.firstOrNull()
        ?: return emptyMap()

    val byNote = HashMap<NoteId, FingeringAssignment>()
    for (assignment in selected.assignments) {
        val current = byNote[assignment.note_id]
        if (current == null || assignment.linear_index < current.linear_index) {
            byNote[assignment.note_id] = assignment
        }
    }
    return byNote
}

/**
 * 把时间轴上的线性序号挂到它们对应的谱面事件上。
 *
 * 这里**不做展开、不推断遍数**：一个 `LinearEvent` 就是一个线性序号，挂到
 * `(score_measure_index, note_id)` 指向的那个谱面事件上。反复时多个线性序号挂到
 * 同一个谱面事件——这就是「多遍共享一个 x」的来源。
 */
private fun attachLinearIndices(
    byNoteId: Map<String, PrintedEvent>,
    timeline: LinearTimeline,
) {
    timeline.events.forEachIndexed { position, event ->
        val target = byNoteId[event.note_id]
            ?: throw ContractPreconditionException(
                LAYOUT_CONTRACT_NAME,
                "timeline.events[$position]（linear_index=${event.linear_index}，" +
                    "measure=${event.score_measure_index}，note_id=${event.note_id}）" +
                    "在乐谱里找不到对应的谱面事件；时间轴与乐谱不是同一份内容",
            )
        // 时间轴说这个音在第 X 小节，谱面说它在第 Y 小节：同一份内容不可能这样。
        if (target.source.measure_index != event.score_measure_index) {
            throw ContractPreconditionException(
                LAYOUT_CONTRACT_NAME,
                "timeline.events[$position].score_measure_index=${event.score_measure_index} " +
                    "与谱面 note_id=${event.note_id} 所在小节 " +
                    "${target.source.measure_index} 不一致；时间轴与乐谱不是同一份内容",
            )
        }
        target.linearIndices.add(event.linear_index)
    }
}

/**
 * 把「同一小节、同一绝对 onset」的相邻谱面事件折成列。
 *
 * L-D6g：同一 onset 的装饰音不占记谱时间，不能和主音共用一根符干 / 一个 x。它们按
 * 书写顺序拆成主音之前的独立列；装饰音和弦（连续且 `chord_id` 相同）仍共用一列，
 * 主音仍合并在最后一列。列内事件保持记谱顺序（onset → voice → note_id）。
 *
 * `is_measure_start` 标出每个小节的第一个列——装饰音若是小节首列，也由它成为首列，
 * 主音列不再是断点。这样装饰音与主音永远同属一个小节，断行只可能发生在小节线上。
 */
private fun buildColumns(events: List<PrintedEvent>): List<LayoutColumn> {
    val columns = ArrayList<LayoutColumn>(events.size)
    var index = 0
    while (index < events.size) {
        val first = events[index]
        val group = ArrayList<PrintedEvent>(2)
        while (
            index < events.size &&
            events[index].source.measure_index == first.source.measure_index &&
            events[index].absolute_onset_tick == first.absolute_onset_tick
        ) {
            group.add(events[index])
            index++
        }
        val grace = group.filter { it.source.is_grace }
        for (graceGroup in graceColumnGroups(grace)) {
            addLayoutColumn(columns, graceGroup)
        }
        val main = group.filterNot { it.source.is_grace }
        if (main.isNotEmpty()) addLayoutColumn(columns, main)
    }
    return columns
}

/**
 * 把同一 onset 的装饰音按「连续的相同 chord_id」分组：装饰音和弦共用一列，前后两个
 * 独立的装饰音（`chord_id=null` 或 id 不同）各占一列。不排序、不推断，保持书写顺序。
 */
private fun graceColumnGroups(events: List<PrintedEvent>): List<List<PrintedEvent>> {
    if (events.isEmpty()) return emptyList()
    val groups = ArrayList<List<PrintedEvent>>()
    var current = ArrayList<PrintedEvent>()
    var chordId: String? = null
    for (event in events) {
        val nextChord = event.source.chord_id
        if (current.isNotEmpty() && nextChord != null && nextChord == chordId) {
            current.add(event)
        } else {
            if (current.isNotEmpty()) groups.add(current)
            current = ArrayList<PrintedEvent>().also { it.add(event) }
            chordId = nextChord
        }
    }
    if (current.isNotEmpty()) groups.add(current)
    return groups
}

private fun addLayoutColumn(columns: MutableList<LayoutColumn>, events: List<PrintedEvent>) {
    val first = events.first()
    columns.add(
        LayoutColumn(
            events = events.map { event ->
                LayoutEvent(
                    source = event.source,
                    linear_indices = event.linearIndices.sorted(),
                    fingering = event.fingering,
                    measure_duration_tick = event.measure_duration_tick,
                )
            },
            is_measure_start = columns.isEmpty() ||
                columns.last().measure_index != first.source.measure_index,
            absolute_onset_tick = first.absolute_onset_tick,
        ),
    )
}

/**
 * 反查 `linear_index → columns 下标`。
 *
 * 每个线性序号必须恰好落在一个列上：漏了说明有谱面事件没被时间轴覆盖到（不会发生，
 * [attachLinearIndices] 已经拒绝反方向的不一致），重了说明两个谱面事件抢同一个线性
 * 序号（数据坏了）。两种情况都不能静默放过——`eventX(li)` 会指向错的音。
 */
internal fun mapLinearIndicesToColumns(columns: List<LayoutColumn>, eventCount: Int): IntArray {
    val map = IntArray(eventCount) { UNMAPPED }
    columns.forEachIndexed { columnIndex, column ->
        for (event in column.events) {
            for (linearIndex in event.linear_indices) {
                if (linearIndex !in 0 until eventCount) {
                    throw ContractPreconditionException(
                        LAYOUT_CONTRACT_NAME,
                        "线性序号 $linearIndex 越界：event_count=$eventCount",
                    )
                }
                if (map[linearIndex] != UNMAPPED) {
                    throw ContractPreconditionException(
                        LAYOUT_CONTRACT_NAME,
                        "线性序号 $linearIndex 同时落在列 ${map[linearIndex]} 与列 $columnIndex；" +
                            "时间轴与乐谱不是一一对应",
                    )
                }
                map[linearIndex] = columnIndex
            }
        }
    }
    val missing = map.indexOfFirst { it == UNMAPPED }
    check(missing < 0) { "线性序号 $missing 没有落到任何列上（内部映射不一致）" }
    return map
}

/**
 * 水平间距模型：`gap(i) = max(最小间距 + 弹性项 × sqrt(到下一个列的时值),
 * (minWidth[i] + minWidth[i+1]) / 2)`（路线 §4.3 第四步 / L-D2）。
 *
 * 用「到下一个列的 tick 差」而不是「本音符时值」：长音后面紧跟短音时，排版距离由
 * 两次起音之间的时间决定，不是由长音的时值决定（否则一个全音符会把后面全推走）。
 *
 * 时间差取记谱位置上的绝对 onset 之差（`measure.start_tick + onset_tick`）。
 * 它与遍数无关：反复不会让同一个列得到两个 x。
 *
 * sqrt 是制谱惯例的折中（严格按时间比例会让 16 分音符挤成一条线，按对数会让长音
 * 太短）。系数、上下限都在 [LayoutRules] 里。
 *
 * 宽度下限来自 [MinWidthModel]：每个事件的宽度需求由五线谱侧（符头/临时记号/加线）
 * 与六线谱侧（品位数字位数/圈号/pima）取大，相邻中心距不得小于
 * `max((minWidth[i]+minWidth[i+1])/2, rightExtent[i] + leftExtent[i+1])`。
 * 前一项是 L-D2 的路线公式；后一项是 L-D6a 临时记号字形落地后的**实际左右包络**
 * （临时记号只占符头左侧，左侧比右侧宽）。无临时记号时左右包络相等，两项等价。
 * 默认 2.0 space 的时间间距大于常规字形间距下限，所以无临时记号的常规谱面几何不变；
 * 把最小间距调小、或前/后列带临时记号（前一列无记号 + 后一列有记号时下限 = 0.59 +
 * 1.69 = 2.28 space）时这一项才接管。两端对齐只放大 gap，因此不会破坏这个下限。
 */
internal class SpacingModel(
    private val rules: LayoutRules,
    ticksPerQuarter: Int,
    /**
     * L-D11：引擎传入同一份节奏计划，让宽度模型按声部知道符尾/符杠；直接构造
     * 本模型的测试不传，退回按列估算。
     */
    private val rhythmPlan: RhythmPlan? = null,
) {
    private val ticksPerQuarter: Double = if (ticksPerQuarter > 0) ticksPerQuarter.toDouble() else 480.0

    /**
     * 计算全部相邻列的间距（**逻辑像素**），长度 = [columns].size；最后一项是收尾用的
     * 最小间距，不参与两端对齐（最后一个列没有「下一个」）。
     *
     * 注意单位：规则里的间距以 space 写，这里一次乘成像素；断行与两端对齐都只认像素。
     */
    fun gaps(columns: List<LayoutColumn>): DoubleArray {
        val minimumPx = rules.minimum_note_spacing_spaces * rules.space_px
        val gaps = DoubleArray(columns.size) { minimumPx }
        // L-D6b：有效符杠组内的音符不逐音符尾，宽度模型必须知道哪些组真的成杠，
        // 否则会把已经连成符杠的八分/十六分也按符尾留白（右包络多出 1.25 space）。
        val beamedGroups = Rhythm.validBeamGroupIds(columns, ticksPerQuarter.toInt())
        val widthModel = MinWidthModel(rules, ticksPerQuarter.toInt(), beamedGroups, rhythmPlan)
        val metrics = Array(columns.size) { index ->
            widthModel.metrics(columns[index])
        }
        for (index in 0 until columns.size - 1) {
            val current = metrics[index]
            val next = metrics[index + 1]
            val symmetricFloor = (current.minWidthSpaces + next.minWidthSpaces) / 2.0
            val envelopeFloor = current.extents.rightSpaces + next.extents.leftSpaces
            gaps[index] = gapBetween(
                columns[index],
                columns[index + 1],
                max(symmetricFloor, envelopeFloor),
            )
        }
        return gaps
    }

    private fun gapBetween(
        current: LayoutColumn,
        next: LayoutColumn,
        widthFloorSpaces: Double,
    ): Double {
        var delta = next.absolute_onset_tick - current.absolute_onset_tick

        // L-D6g：装饰音与主音（或相邻装饰音）共享同一个 onset，不占记谱时间。它们之间
        // 用固定小间距，不能沿用「时间差 ≤ 0 退回本列时值」的坏数据兜底（主音的长时值
        // 会把装饰音推出去）。宽度包络下限仍取较大值，临时记号/品位数字不会相撞。
        if (delta <= 0L && (current.is_grace || next.is_grace)) {
            return max(rules.grace_note_spacing_spaces, widthFloorSpaces) * rules.space_px
        }
        if (delta <= 0L) {
            // 数据里的记谱时间不单调（坏数据）时不能让间距塌成 0；退回本列时值。
            delta = current.events.maxOf { it.duration_tick }.coerceAtLeast(1L)
        }

        val quarters = (delta.toDouble() / ticksPerQuarter).coerceIn(0.0, MAX_ELASTIC_QUARTERS)
        val elastic = rules.quarter_note_extra_spacing_spaces * sqrt(quarters)
        val spacingSpaces = (rules.minimum_note_spacing_spaces + elastic)
            .coerceAtMost(rules.maximum_note_spacing_spaces)
        return max(spacingSpaces, widthFloorSpaces) * rules.space_px
    }

    private companion object {
        /** 弹性项再往上加就没意义了（16 个四分音符 = 4 个全音符），封顶防止坏数据拉开谱面。 */
        const val MAX_ELASTIC_QUARTERS: Double = 16.0
    }
}

/**
 * 断行时**禁止切开**的边界：`blocked[b] == true` 表示「第 b 列不能成为新 system 的
 * 第一列」。
 *
 * 判据是延音链（F-03：延音线与连音线是两套结构，这里只约束延音线）与**有效符杠组**
 * （L-D6b）。同一条 `tie_group_id` 或同一个 `beam_group_id` 的事件若分处不同的列，
 * 则它们之间的所有边界都不许断——这正是「跨小节延音线两端不能分到不同 system」和
 * 「符杠不能被断到两行」的落点。
 *
 * 符杠组只算有效的（至少两列、组内每个事件都是八分及更短，见
 * [Rhythm.validBeamGroupIds]）；单列组、含四分音符的组不会因为一个无效 id 就封死
 * 断行点。
 *
 * 连音线（`slur_ids`）**不**在此列：连音线在制谱惯例里允许跨行（行尾/行首画半弧），
 * 而延音线/符杠跨行会让「时值合并」或「哪几个音一组」读不出来。这条区别来自 F-03。
 *
 * 列是**记谱顺序**的（RFC-2026-003），所以同一条链的列在列表里单调递增，
 * 取首末两列即可；不需要像「按遍数展开」那样按遍切链——那种切法是旧框架的产物，
 * 已经随 RFC-2026-003 一起删掉。
 */
internal fun blockedBoundaries(columns: List<LayoutColumn>, ticksPerQuarter: Int = 480): BooleanArray {
    val blocked = BooleanArray(columns.size + 2)
    if (columns.isEmpty()) return blocked

    val firstColumn = LinkedHashMap<String, Int>()
    val lastColumn = HashMap<String, Int>()
    for (index in columns.indices) {
        for (group in columns[index].tie_groups) {
            firstColumn.getOrPut(group) { index }
            lastColumn[group] = index
        }
    }

    // 差分数组：一条链把 (first, last] 之间的所有边界都标成禁断。
    val diff = IntArray(columns.size + 2)
    for ((group, first) in firstColumn) {
        markChain(diff, first, lastColumn.getValue(group))
    }

    // L-D6b：有效符杠组同样跨行禁断。组内可能穿插别的列（多声部），所以按组内首末列
    // 把中间全部边界标上；这与延音链用同一种差分写法。
    val validBeamIds = Rhythm.validBeamGroupIds(columns, ticksPerQuarter)
    if (validBeamIds.isNotEmpty()) {
        val beamFirst = LinkedHashMap<String, Int>()
        val beamLast = HashMap<String, Int>()
        for (index in columns.indices) {
            for (event in columns[index].events) {
                val group = event.source.beam_group_id ?: continue
                if (group !in validBeamIds) continue
                beamFirst.getOrPut(group) { index }
                beamLast[group] = index
            }
        }
        for ((group, first) in beamFirst) {
            markChain(diff, first, beamLast.getValue(group))
        }
    }

    var running = 0
    for (boundary in blocked.indices) {
        running += diff[boundary]
        blocked[boundary] = running > 0
    }
    return blocked
}

private fun markChain(diff: IntArray, first: Int, last: Int) {
    if (last <= first) return
    diff[first + 1] += 1
    diff[last + 1] -= 1
}

/** 一个 system 覆盖的列区间 `[first_column, end_column)` 与小节区间（闭区间）。 */
internal class SystemSlice(
    val first_column: Int,
    val end_column: Int,
    var measure_from: Int,
    var measure_to: Int,
) {
    val column_count: Int get() = end_column - first_column
}

/**
 * 贪心断行：尽量把整小节塞进一行，优先在小节线上断，延音链跨过的边界不许断。
 *
 * 规则按优先级写死（任何一条都可被质疑，但必须只有一套）：
 *
 * 1. **一行只装得下完整小节**时，在「离可用宽度最近的小节线」断行
 *    （即能装下的最后一个小节之后），因此小节永远不被切成两行；
 * 2. 当前小节太宽、装不进一行时，**宁可让这一行超宽**，也不在小节内部断
 *    （超宽的唯一原因是不可拆组，见 3）；
 * 3. 延音链跨过的边界不许断。若某个小节线被延音链封住，就往前找上一条可用小节线；
 *    若范围内没有任何可用小节线，就向后扩到第一条可用小节线——**溢出优先于拆延音**；
 * 4. 最后一个 system 允许不满（由两端对齐那一步决定是否拉满，见 [positionColumns]）。
 *
 * 没有「反复回跳强制换行」这条规则：排版按记谱顺序，行内小节号只会单调前进，
 * 不存在旧框架里「一行跨越两遍、小节号先增后减」的情况（RFC-2026-003）。
 *
 * `blocked` 由 [blockedBoundaries] 给出。
 * 取消检查每 [CANCEL_CHECK_INTERVAL] 个 system 一次。
 */
internal fun breakSystems(
    columns: List<LayoutColumn>,
    gaps: DoubleArray,
    blocked: BooleanArray,
    usableWidth: Double,
    maxMeasuresPerSystem: Int = Int.MAX_VALUE,
    checkCancellation: () -> Unit,
): List<SystemSlice> {
    if (columns.isEmpty()) return emptyList()

    val slices = ArrayList<SystemSlice>()
    var start = 0
    while (start < columns.size) {
        val sliceStart = start

        // 贪心：从 start 开始能连续放下多少列（至少放 1 列，哪怕它比整页还宽）。
        var fitEnd = start
        var width = 0.0
        while (fitEnd < columns.size) {
            if (fitEnd > start) {
                val gap = gaps[fitEnd - 1]
                if (width + gap > usableWidth) break
                width += gap
            }
            fitEnd++
        }
        if (maxMeasuresPerSystem != Int.MAX_VALUE) {
            // R6：一行最多装 N 个完整小节。找到第 N+1 个小节的起点，作为候选断点；
            // 延音链封住它时仍由 chooseBreakEnd 按既有优先级往前/往后找，绝不拆延音链。
            val capEnd = measureCapBoundary(columns, start, maxMeasuresPerSystem)
            if (capEnd < fitEnd) fitEnd = capEnd
        }

        val end = if (fitEnd >= columns.size) columns.size else chooseBreakEnd(columns, blocked, start, fitEnd)

        // 安全网：断点必须前进，否则死循环。
        val safeEnd = if (end > start) end else start + 1

        slices.add(
            SystemSlice(
                first_column = sliceStart,
                end_column = safeEnd,
                measure_from = columns[sliceStart].measure_index,
                measure_to = columns[safeEnd - 1].measure_index,
            ),
        )
        start = safeEnd
        if (slices.size % CANCEL_CHECK_INTERVAL == 0) checkCancellation()
    }
    return slices
}

/** 从 [start] 起数，返回第 `maxMeasures + 1` 个小节的起点列；不足则返回列数（整段收尾）。 */
private fun measureCapBoundary(
    columns: List<LayoutColumn>,
    start: Int,
    maxMeasures: Int,
): Int {
    if (start >= columns.size) return columns.size
    var measures = 1
    for (index in start + 1 until columns.size) {
        if (columns[index].measure_index != columns[index - 1].measure_index) {
            if (measures >= maxMeasures) return index
            measures++
        }
    }
    return columns.size
}

private fun chooseBreakEnd(
    columns: List<LayoutColumn>,
    blocked: BooleanArray,
    start: Int,
    fitEnd: Int,
): Int {
    // 1) 优先：能装下的最后一条未被延音链封住的小节线。
    for (boundary in fitEnd downTo start + 1) {
        if (isBreakAllowed(boundary, blocked, columns.size) && columns[boundary].is_measure_start) {
            return boundary
        }
    }

    // 2) 范围内没有可用小节线（跨小节延音链把它封住了，或首个小节就装不下）：
    //    向后扩到第一条可用的小节线。溢出会发生在这一支——这是有意为之。
    for (boundary in fitEnd + 1 until columns.size) {
        if (isBreakAllowed(boundary, blocked, columns.size) && columns[boundary].is_measure_start) {
            return boundary
        }
    }

    // 3) 后面也没有小节线（最后一段）：整段收尾。
    return columns.size
}

internal fun isBreakAllowed(boundary: Int, blocked: BooleanArray, columnCount: Int): Boolean =
    boundary >= columnCount || !blocked[boundary]

/** 取消/断行检查的粒度：每多少个 system 查一次 [com.guitarscore.contract.CancellationToken]。 */
internal const val CANCEL_CHECK_INTERVAL: Int = 64

/**
 * 两端对齐：system 内每个列的 x（页面逻辑坐标，左边缘为 0）。
 *
 * - 第一个列贴左边界；
 * - 需要拉满时（不是最后一个 system、且自然宽 < 可用宽），按相邻间距的**比例**
 *   分配剩余宽度，并强制最后一个列的 x 精确等于右边界（不留浮点尾巴）；
 * - 最后一个 system 不拉满：自然间距从左边界排下去（契约允许「可选择不拉满」）；
 * - 自然宽已经超过可用宽（延音链造成的溢出）时**不做压缩**：压缩会把间距压到
 *   最小值以下，比溢出更坏。
 *
 * 返回的数组是「本 system 内各列」的 x，长度 = `end - first`。
 */
internal fun positionColumns(
    slice: SystemSlice,
    gaps: DoubleArray,
    leftMargin: Double,
    usableWidth: Double,
    justify: Boolean,
): DoubleArray {
    val count = slice.column_count
    val xs = DoubleArray(count)
    if (count == 0) return xs

    xs[0] = leftMargin
    if (count == 1) return xs

    var naturalTotal = 0.0
    for (offset in 0 until count - 1) {
        naturalTotal += gaps[slice.first_column + offset]
    }

    val shouldJustify = justify && naturalTotal > 0.0 && naturalTotal < usableWidth
    if (!shouldJustify) {
        var cursor = leftMargin
        for (offset in 1 until count) {
            cursor += gaps[slice.first_column + offset - 1]
            xs[offset] = cursor
        }
        return xs
    }

    val scale = usableWidth / naturalTotal
    var accumulated = 0.0
    for (offset in 1 until count) {
        accumulated += gaps[slice.first_column + offset - 1]
        xs[offset] = leftMargin + accumulated * scale
    }
    // 精确落到右边界，避免累计误差让「两端对齐」差几分之一像素。
    xs[count - 1] = leftMargin + usableWidth
    return xs
}

/**
 * 页面几何（逻辑像素）。三种 [com.guitarscore.contract.LayoutMode] 的差别只在这里：
 *
 * - `PAGE`：整页 = 整个视口，竖屏单页（F-08 默认）；
 * - `SPREAD`：双页，按 [Orientation] 排——横屏时两页左右并排（各占一半宽），
 *   竖屏时两页上下叠放（各占一半高）。每一页都以「本页左边缘 = 0」为原点，
 *   所以横屏双页的 x 会重排，竖屏双页的 x 与单页完全相同；
 * - `PERFORMANCE`：仍是整页宽高，但分页容量固定为 1 —— 一行一页，方便渲染层
 *   直接裁切当前行；**横坐标与 PAGE 完全相同**（断行/对齐只依赖可用宽）。
 */
internal class PageGeometry(
    val page_width: Double,
    val page_height: Double,
    val left_margin: Double,
    val usable_width: Double,
    val top_margin: Double,
) {
    val right_edge: Double get() = left_margin + usable_width

    companion object {
        fun of(
            rules: LayoutRules,
            viewportWidth: Double,
            viewportHeight: Double,
            mode: LayoutModeKind,
            orientation: Orientation,
        ): PageGeometry {
            val gutter = rules.spread_gutter_spaces * rules.space_px
            var pageWidth = viewportWidth
            var pageHeight = viewportHeight
            when (mode) {
                LayoutModeKind.PAGE, LayoutModeKind.PERFORMANCE -> Unit
                LayoutModeKind.SPREAD -> when (orientation) {
                    // 横屏双页：左右并排，每页半宽。
                    Orientation.LANDSCAPE -> pageWidth = maxOf(
                        rules.space_px * MIN_SPREAD_PAGE_MM,
                        (viewportWidth - gutter) / 2.0,
                    )
                    // 竖屏双页：上下叠放，每页半高；宽度仍是整页宽，因此 x 与单页一致。
                    Orientation.PORTRAIT -> pageHeight = maxOf(
                        rules.space_px * MIN_SPREAD_PAGE_MM,
                        (viewportHeight - gutter) / 2.0,
                    )
                }
            }
            // 视口极小时页边距不能比页面还宽：最多吃掉四分之一宽，再留 1 space 可用宽。
            val horizontalMargin = minOf(rules.page_margin_px, pageWidth * 0.25)
            val usableWidth = (pageWidth - 2.0 * horizontalMargin).coerceAtLeast(rules.space_px)
            val verticalMargin = minOf(rules.page_margin_px, pageHeight * 0.25)
            return PageGeometry(
                page_width = pageWidth,
                page_height = pageHeight,
                left_margin = horizontalMargin,
                usable_width = usableWidth,
                top_margin = verticalMargin,
            )
        }

        /** 双页模式下每页的保底边长（space 的倍数），防止极窄视口算出负尺寸。 */
        private const val MIN_SPREAD_PAGE_MM: Double = 40.0
    }
}

/** 内部用的 mode 视图：避免在几何层依赖契约枚举的具体常量。 */
internal enum class LayoutModeKind { PAGE, SPREAD, PERFORMANCE }

/** 每页能放多少个 system（至少 1 个）。分页容量只由页高与 system 重复间距决定。 */
internal fun pageCapacity(geometry: PageGeometry, rules: LayoutRules): Int {
    val available = geometry.page_height - 2.0 * geometry.top_margin
    if (available <= 0.0 || rules.system_pitch_px <= 0.0) return 1
    val byHeight = (available / rules.system_pitch_px).toInt()
    return maxOf(1, byHeight)
}

/** 供测试与引擎内部使用：把契约枚举映射成内部 mode。 */
internal fun LayoutMode.toKind(): LayoutModeKind = when (this) {
    LayoutMode.PAGE -> LayoutModeKind.PAGE
    LayoutMode.SPREAD -> LayoutModeKind.SPREAD
    LayoutMode.PERFORMANCE -> LayoutModeKind.PERFORMANCE
}
