package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LinearIndex
import com.guitarscore.contract.NoteId
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Score
import com.guitarscore.contract.Tick
import kotlin.math.sqrt

/*
 * 排版内部模型：线性事件 → 列（同一时刻的和弦/多声部共享一个 x）→ system。
 *
 * 这一层不产出任何契约类型，只有 [ScoreLayoutEngine] 会把它翻译成
 * SystemLayout / LayoutResult。把它单独放是因为「列」是 event_x 唯一性的物理载体：
 * 一个列只有一个 x，列里所有事件都读它，五线谱与六线谱不可能各算一套。
 */

/** 一个线性事件 + 它解析出来的指法（可能为空：指法未就绪也必须能出谱）。 */
internal data class LayoutEvent(
    val linear_index: LinearIndex,
    val source: Event,
    val fingering: FingeringAssignment?,
) {
    val note_id: NoteId get() = source.note_id
    val measure_index: Int get() = source.measure_index
    val onset_tick: Tick get() = source.onset_tick
    val duration_tick: Tick get() = source.duration_tick
    val is_rest: Boolean get() = source.is_rest

    // 指法优先取 FingeringResult（它是指法的唯一权威），
    // 没有结果时退回 Event 上已选定的字段，保证「指法未就绪也先出谱」。
    val string_id: Int? get() = fingering?.string_id ?: source.string_id
    val fret: Int? get() = fingering?.fret ?: source.fret
    val left_finger: Int? get() = fingering?.left_finger ?: source.left_finger
    val right_finger: String? get() = fingering?.right_finger ?: source.right_finger

    /** 所属延音链；非延音事件为 null。延音线是「不可拆组」的依据。 */
    val tie_group_id: String? get() = source.tie?.tie_group_id
}

/**
 * 一个横向列：同一小节、同一 onset 的全部事件（和弦音、多声部同时发声）。
 *
 * **一列只有一个 x**。这是 F-04 在实现里的落点：五线谱与六线谱都从这个列读
 * `event_x`，不存在「按弦品重算」的入口。
 */
internal class LayoutColumn(
    val events: List<LayoutEvent>,
    /** 这一列是不是它所在小节的第一个列（决定能否在小节线上断行）。 */
    val is_measure_start: Boolean,
) {
    val measure_index: Int = events.first().measure_index
    val onset_tick: Tick = events.first().onset_tick

    /** 本列涉及的延音链集合（去重、保持首次出现顺序，便于复现）。 */
    val tie_groups: List<String> = buildList {
        events.forEach { event ->
            val group = event.tie_group_id
            if (group != null && group !in this) add(group)
        }
    }

}

/**
 * 把 Score 里的全部事件摊平成线性事件流，并按 F-02 的稳定顺序编号。
 *
 * ## 契约缺口（必须先说清楚）
 *
 * `LayoutEngine.build(score, fingering, vp, mode, opts)` **没有 `LinearTimeline`
 * 参数**，而 `LayoutResult` 的后置条件全部以「线性事件」为单位（`linear_index_span`
 * 覆盖全部线性事件、`event_x.size == span 长度`）。也就是说：契约要求排版消费
 * A2 展开后的线性序号，但签名里拿不到它。
 *
 * 本实现在缺口下的取法（已如实写进交接单，等 A0 走 RFC 补参数）：
 * 1. 顺序按 `(measure_index, onset_tick, voice_index, note_id)` 升序——这正是
 *    `core/semantic` 的 `PlaybackExpander` 对「同一 tick 内稳定顺序」写死的口径；
 * 2. **不展开反复/跳转**。没有反复的谱面，本顺序与 A2 的线性时间轴逐项一致；
 *    有反复时，第 2 遍之后的事件会拿到不同的 linear_index，排版侧目前无法知道；
 * 3. 指法只按 `note_id` 关联（同一 note_id 在反复里出现多次时取第一条 assignment），
 *    因为 `FingeringAssignment.linear_index` 也无法与本文的编号对齐。
 *
 * 这条缺口不影响 T-0207 的断言（结构、唯一 x、子集、断行），但**影响反复谱面的
 * 光标/高亮对齐**，必须在 A2 的 timeline 接进 build 之前修掉。
 */
internal fun flattenScore(score: Score, fingering: FingeringResult): List<LayoutEvent> {
    val selectedCandidate = fingering.candidates
        .firstOrNull { it.candidate_rank == fingering.selected_candidate_rank }
        ?: fingering.candidates.firstOrNull()

    // 同一 note_id 出现多次时保留第一条（列表顺序稳定 → 结果可复现）。
    val assignments = LinkedHashMap<NoteId, FingeringAssignment>()
    selectedCandidate?.assignments?.forEach { assignment ->
        if (!assignments.containsKey(assignment.note_id)) {
            assignments[assignment.note_id] = assignment
        }
    }

    val events = ArrayList<LayoutEvent>()
    for (measure in score.measures) {
        for (voice in measure.voices) {
            for (event in voice.events) {
                events.add(
                    LayoutEvent(
                        linear_index = 0,
                        source = event,
                        fingering = assignments[event.note_id],
                    ),
                )
            }
        }
    }

    // 稳定、全序：note_id 全曲唯一，因此不会出现相等元素，排序结果与实现无关。
    events.sortWith(
        compareBy(
            { it.measure_index },
            { it.onset_tick },
            { it.source.voice_index },
            { it.note_id },
        ),
    )

    return events.mapIndexed { index, event -> event.copy(linear_index = index) }
}

/** 把线性的 [events] 折叠成列。列内事件保持线性序号升序。 */
internal fun buildColumns(events: List<LayoutEvent>): List<LayoutColumn> {
    val columns = ArrayList<LayoutColumn>()
    var index = 0
    while (index < events.size) {
        val first = events[index]
        val group = ArrayList<LayoutEvent>()
        while (
            index < events.size &&
            events[index].measure_index == first.measure_index &&
            events[index].onset_tick == first.onset_tick
        ) {
            group.add(events[index])
            index++
        }
        val isMeasureStart = columns.isEmpty() || columns.last().measure_index != first.measure_index
        columns.add(LayoutColumn(events = group, is_measure_start = isMeasureStart))
    }
    return columns
}

/**
 * 水平间距模型：`gap(i) = 最小间距 + 弹性项 × sqrt(到下一个列的时值)`。
 *
 * 用「到下一个列的 tick 差」而不是「本音符时值」：长音后面紧跟短音时，排版距离由
 * 两次起音之间的时间决定，不是由长音的时值决定（否则一个全音符会把后面全推走）。
 *
 * sqrt 是制谱惯例的折中（严格按时间比例会让 16 分音符挤成一条线，按对数会让长音
 * 太短）。系数、上下限都在 [LayoutRules] 里。
 */
internal class SpacingModel(
    private val rules: LayoutRules,
    ticksPerQuarter: Int,
) {
    private val ticksPerQuarter: Double = if (ticksPerQuarter > 0) ticksPerQuarter.toDouble() else 480.0

    /**
     * 计算全部相邻列的间距（**逻辑像素**），长度 = [columns].size；最后一项是收尾用的
     * 最小间距，不参与两端对齐（最后一个列没有「下一个」）。
     *
     * 注意单位：规则里的间距以 space 写，这里一次乘成像素；断行与两端对齐都只认像素。
     */
    fun gaps(columns: List<LayoutColumn>, measureStarts: Map<Int, Tick>): DoubleArray {
        val minimumPx = rules.minimum_note_spacing_spaces * rules.space_px
        val gaps = DoubleArray(columns.size) { minimumPx }
        for (index in 0 until columns.size - 1) {
            gaps[index] = gapBetween(columns[index], columns[index + 1], measureStarts)
        }
        return gaps
    }

    private fun gapBetween(
        current: LayoutColumn,
        next: LayoutColumn,
        measureStarts: Map<Int, Tick>,
    ): Double {
        val currentAbsolute = absoluteOnset(current, measureStarts)
        val nextAbsolute = absoluteOnset(next, measureStarts)
        var delta = nextAbsolute - currentAbsolute

        if (delta <= 0L) {
            // 数据里的 start_tick 不单调（坏数据）时不能让间距塌成 0；退回本列时值。
            delta = current.events.maxOf { it.duration_tick }.coerceAtLeast(1L)
        }

        val quarters = (delta.toDouble() / ticksPerQuarter).coerceIn(0.0, MAX_ELASTIC_QUARTERS)
        val elastic = rules.quarter_note_extra_spacing_spaces * sqrt(quarters)
        val spacingSpaces = (rules.minimum_note_spacing_spaces + elastic)
            .coerceAtMost(rules.maximum_note_spacing_spaces)
        return spacingSpaces * rules.space_px
    }

    private fun absoluteOnset(column: LayoutColumn, measureStarts: Map<Int, Tick>): Tick =
        (measureStarts[column.measure_index] ?: 0L) + column.onset_tick

    private companion object {
        /** 弹性项再往上加就没意义了（16 个四分音符 = 4 个全音符），封顶防止坏数据拉开谱面。 */
        const val MAX_ELASTIC_QUARTERS: Double = 16.0
    }
}

/**
 * 断行时**禁止切开**的边界：`blocked[b] == true` 表示「第 b 列不能成为新 system 的
 * 第一列」。
 *
 * 判据是延音链（F-03：延音线与连音线是两套结构，这里只约束延音线）。同一条
 * `tie_group_id` 的事件若分处不同的列，则它们之间的所有边界都不许断——
 * 这正是「跨小节延音线两端不能分到不同 system」。
 *
 * 连音线（`slur_ids`）**不**在此列：连音线在制谱惯例里允许跨行（行尾/行首画半弧），
 * 而延音线跨行会让「时值合并」读不出来。这条区别来自 F-03。
 */
internal fun blockedBoundaries(columns: List<LayoutColumn>): BooleanArray {
    val blocked = BooleanArray(columns.size + 2)
    if (columns.isEmpty()) return blocked

    val minColumn = LinkedHashMap<String, Int>()
    val maxColumn = LinkedHashMap<String, Int>()
    for (index in columns.indices) {
        for (group in columns[index].tie_groups) {
            if (!minColumn.containsKey(group)) minColumn[group] = index
            maxColumn[group] = index
        }
    }

    // 差分数组：一条延音链把 (min, max] 之间的所有边界都标成禁断。
    val diff = IntArray(columns.size + 2)
    for ((group, min) in minColumn) {
        val max = maxColumn.getValue(group)
        if (max > min) {
            diff[min + 1] += 1
            diff[max + 1] -= 1
        }
    }

    var running = 0
    for (boundary in blocked.indices) {
        running += diff[boundary]
        blocked[boundary] = running > 0
    }
    return blocked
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
 * `blocked` 由 [blockedBoundaries] 给出。取消检查每 [CANCEL_CHECK_INTERVAL] 个 system 一次。
 */
internal fun breakSystems(
    columns: List<LayoutColumn>,
    gaps: DoubleArray,
    blocked: BooleanArray,
    usableWidth: Double,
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

        val end = if (fitEnd >= columns.size) {
            columns.size
        } else {
            chooseBreakEnd(columns, blocked, start, fitEnd)
        }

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
