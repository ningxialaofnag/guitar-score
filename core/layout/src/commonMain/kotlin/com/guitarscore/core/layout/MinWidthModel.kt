package com.guitarscore.core.layout

import com.guitarscore.contract.StemDirection

/**
 * 横向最小宽度模型（《双谱表排版技术路线》§4.2–4.3 / L-D2）。
 *
 * 路线要求**每个事件**的横向最小宽度为
 * `max(width5, widthT, MIN_EVENT_WIDTH)`，相邻事件中心距不得小于
 * `(minWidth[i] + minWidth[i+1]) / 2`。本类只计算每个列（列 = 同一时刻的全部事件，
 * 共用一个 event_x）的最小宽度，[SpacingModel] 再把它作为间距下限。
 *
 * ## 两侧需求
 *
 * - **五线谱侧 width5**：符头宽；有临时记号时加
 *   [LayoutRules.accidental_width_spaces]（L-D6a 起字形由 [GlyphFactory] 发射，见
 *   [extentsSpaces]）；有谱表外加线时与
 *   [LayoutRules.ledger_line_width_spaces] 取大。L-D6b 起逐音符尾（没有有效符杠组时）
 *   再加 [LayoutRules.flag_width_spaces]：符尾只从符干右侧伸出，所以它只扩大**右**包络。
 *   L-D6d 起附点（`Event.dots`，旧数据按时值推断）也按相加处理：只扩大右包络。
 *   L-D6l 起装饰音按 `grace_type` 加缩放后的符尾宽、按 `grace_slash` 决定是否计入
 *   斜杠宽、按 `dots` 加缩放后的附点宽。
 * - **六线谱侧 widthT**：品位数字（按位数 × [LayoutRules.text_char_width_spaces]，
 *   10–19 的两位数按两位算）、左手圈号（字高）、右手 pima
 *   （字高 × [LayoutRules.pima_width_font_heights]）的最大值。
 *
 * ## widthT 为什么取最大值而不是路线字面的求和
 *
 * 路线 §4.3 写 `widthT = 品位数字宽 + 圈号宽 + pima 宽`。L-D8 把圈号放在
 * `ABOVE_TAB`、pima 放在 `BELOW_TAB`，与本列品位数字共用同一个 `event_x`，三者横向
 * 完全重叠；这时需要的是包络宽度 max，不是求和（求和会把每一列都撑到 3.5 space 以上，
 * 与路线的三区设计自相矛盾）。width5 的临时记号是与符头**横向相邻**的，所以仍是
 * 相加（附点将来同样按相加处理）。裁决见 ADR-047。
 *
 * ## 与标注层级无关
 *
 * 路线说 widthT 的品位数字宽「按显示层级决定是否为 0」。本实现按**全标**口径计算：
 * 品位数字总是计入、圈号/pima 只要事件上有就计入。原因是 ADR-044/L-D5 已把
 * 「切换标注层级不改变 event_x/断行/分页」作为产品不变式；若宽度随层级变化，切换
 * FULL↔PERFORMANCE 会重排整页。这里用最坏情况（FULL）作几何上限，层级只过滤发射的
 * 字形。该决定同样记在 ADR-047。
 *
 * ## 实际左右包络（L-D6a）
 *
 * [minWidthSpaces] 仍是路线公式的「名义宽度」，用于半宽和下限；临时记号字形落地后，
 * 它只占符头左侧，左右包络于是不对称。新增 [extentsSpaces] 给出真实包络：
 * 左侧 = max(符头/加线半宽, 符头半宽 + [LayoutRules.accidental_gap_spaces] +
 * [LayoutRules.accidental_width_spaces])，右侧仍是符头/加线半宽与六线谱标记半宽的最大值。
 * [SpacingModel] 的间距下限因此取
 * `max((minWidth[i]+minWidth[i+1])/2, rightExtent[i] + leftExtent[i+1])`。
 * 常规（无临时记号）列的左右包络相等，几何与 L-D2 逐位相同。
 *
 * ## 已知限制
 *
 * - width5 加符头宽、临时记号宽、逐音符尾宽与附点宽；L-D6g 的装饰音列改算缩小的
 *   符头与斜杠包络（不套 minimum_event_width）；符干位于符头半宽内，不单列；成杠音符
 *   不逐音符尾，因此不额外计符尾宽（符杠只在相邻列之间，不超出列包络）；
 * - widthT 未含符干（符干在五线谱侧，不进 TAB）；
 * - 把位号不走本模型，由 L-D9 的纵向叠放处理。
 */
internal class MinWidthModel(
    private val rules: LayoutRules,
    /** 与 [SpacingModel] 相同的分辨率，用于从 `duration_tick` 推导符尾。 */
    private val ticksPerQuarter: Int = 480,
    /**
     * 有效符杠组 id（[Rhythm.validBeamGroupIds]）。组内音符不逐音符尾；默认空集时
     * 所有带 `beam_group_id` 的事件都按逐音符尾估算——独立构造本模型的测试用默认值
     * 即可覆盖普通（无符杠）场景。
     */
    private val beamedGroups: Set<String> = emptySet(),
    /**
     * L-D11：引擎传入同一份节奏计划，按声部取符尾是否成杠及其方向；直接构造本模型
     * 的测试可不传，退回按列估算的旧口径。
     */
    private val rhythmPlan: RhythmPlan? = null,
) {

    /** 仅用于把音高映射成半 space 步数以判断是否需要加线；y 坐标不参与。 */
    private val vertical = VerticalMapper(rules, staff_top = 0.0)

    /**
     * 一列的最小宽度（space，路线 §4.3 的 `max(width5, widthT, MIN_EVENT_WIDTH)`）。
     * 这是名义宽度（半宽和的基数），不含 L-D6a 的不对称包络；间距还要看 [extentsSpaces]。
     */
    fun minWidthSpaces(column: LayoutColumn): Double = metrics(column).minWidthSpaces

    /** 一列实际的左右包络（space）；无临时记号时两边都等于 minWidth 的一半。 */
    fun extentsSpaces(column: LayoutColumn): HorizontalExtents = metrics(column).extents

    /** 一次遍历同时算名义最小宽度与左右实际包络，避免两处公式漂移。 */
    fun metrics(column: LayoutColumn): ColumnWidthMetrics {
        var width5 = 0.0
        var widthT = 0.0
        var leftExtent = 0.0
        var rightExtent = 0.0
        val columnBeamed = column.events.any { it.source.beam_group_id in beamedGroups }
        // L-D10：相邻二度的临时记号错开后，高音记号的左移量也进包络/宽度，
        // 与 GlyphFactory 共用同一个对照表。
        val accidentalShifts = AccidentalStagger.shiftsSpaces(column, rules, vertical::staffSteps)
        // L-D10b：相邻二度符头右移/附点右排，右包络与名义宽度同步计入。
        val secondShifts = SecondNoteheadDisplacement.of(
            column,
            rules,
            vertical::staffSteps,
        ) { event -> rhythmPlan?.stemGroupFor(event)?.xOffsetSpaces ?: 0.0 }
        val columnDirection = Rhythm.explicitDirection(column) ?: Rhythm.defaultDirection(
            column.events.filter { !it.is_rest }.mapNotNull { vertical.staffSteps(it) },
            rules.staff_line_count - 1,
        )
        for (event in column.events) {
            val dots = Rhythm.dotsOf(event, ticksPerQuarter)
            val dotAdvance = Rhythm.dotAdvanceSpaces(rules, dots)
            if (event.is_rest) {
                width5 = maxOf(width5, rules.notehead_width_spaces + dotAdvance)
                val half = rules.notehead_width_spaces / 2.0
                leftExtent = maxOf(leftExtent, half)
                rightExtent = maxOf(rightExtent, half, rules.notehead_width_spaces / 2.0 + dotAdvance)
                continue
            }

            val accidental = event.source.accidental_display
            val accidentalShift = accidentalShifts[event.source.note_id] ?: 0.0
            val steps = vertical.staffSteps(event)
            val hasLedger = steps != null && vertical.ledgerLineSteps(steps).isNotEmpty()

            if (event.is_grace) {
                // L-D6g：装饰音小符头 + 斜杠。L-D6l（契约 1.2.0）起按同一声部的
                // 装饰音组读 `grace_slash`（false 不画斜杠）、`grace_type`（画符尾，
                // 按 grace_note_scale 缩放）与 `dots`（等比缩小）。组级判定与
                // GlyphFactory 一致，否则宽度会为画不出来的斜杠/符尾预留空间。
                // L-D13：多声部装饰音按声部错位；与普通列一样把声部位移计入包络。
                val stemGroup = rhythmPlan?.stemGroupFor(event)
                val groupEvents = stemGroup?.events ?: listOf(event)
                val slashDrawn = Rhythm.drawsGraceSlash(groupEvents)
                val shape = Rhythm.graceShapeOf(groupEvents)
                val scale = rules.grace_note_scale
                val voiceShift = stemGroup?.xOffsetSpaces ?: 0.0
                val headHalf = rules.grace_notehead_width_spaces / 2.0
                val slashHalf = rules.grace_slash_width_spaces / 2.0
                val graceDotAdvance = Rhythm.dotAdvanceSpaces(rules, dots, scale)
                var staffWidth = maxOf(
                    rules.grace_notehead_width_spaces,
                    if (slashDrawn) rules.grace_slash_width_spaces else 0.0,
                ) + voiceShift
                if (dots > 0) {
                    staffWidth = maxOf(
                        staffWidth,
                        rules.grace_notehead_width_spaces + graceDotAdvance + voiceShift,
                    )
                }
                if ((shape?.flags ?: 0) > 0) {
                    staffWidth += rules.flag_width_spaces * scale
                }
                if (accidental != null) {
                    staffWidth += rules.accidental_width_spaces + accidentalShift
                }
                if (hasLedger) {
                    staffWidth = maxOf(staffWidth, rules.ledger_line_width_spaces + voiceShift)
                }
                width5 = maxOf(width5, staffWidth)

                val styleHalf = if (hasLedger) {
                    maxOf(rules.grace_notehead_width_spaces, rules.ledger_line_width_spaces) / 2.0
                } else {
                    headHalf
                }
                val accidentalLeft = if (accidental != null) {
                    headHalf + rules.accidental_gap_spaces + rules.accidental_width_spaces +
                        accidentalShift
                } else {
                    0.0
                }
                leftExtent = maxOf(
                    leftExtent,
                    (if (slashDrawn) slashHalf else headHalf) - voiceShift,
                    styleHalf - voiceShift,
                    accidentalLeft - voiceShift,
                )
                rightExtent = maxOf(
                    rightExtent,
                    (if (slashDrawn) slashHalf else headHalf) + voiceShift,
                    styleHalf + voiceShift,
                )
                if (dots > 0) {
                    rightExtent = maxOf(
                        rightExtent,
                        rules.grace_notehead_width_spaces / 2.0 + graceDotAdvance + voiceShift,
                    )
                }
                if ((shape?.flags ?: 0) > 0) {
                    // 与 GlyphFactory.emitGraceRhythmGlyphs 同源：上符干的符尾从右缘
                    // 向外，下符干从左侧符干缘向外；宽度按 grace_note_scale 缩放。
                    val flagDirection = stemGroup?.direction ?: columnDirection
                    val flagRight = when (flagDirection) {
                        StemDirection.UP ->
                            headHalf + rules.flag_width_spaces * scale
                        StemDirection.DOWN ->
                            -headHalf + rules.grace_stem_thickness_spaces +
                                rules.flag_width_spaces * scale
                    }
                    rightExtent = maxOf(rightExtent, flagRight + voiceShift)
                }
            } else {
                val headShift = secondShifts.shiftSpaces(event)
                val dotShift = if (dots > 0) secondShifts.dotShiftSpaces(event) else 0.0
                // L-D11：同 onset 多声部时，每个声部按自己的符杠组/时值决定是否逐音
                // 符尾。只看整列是否「有人成杠」会漏掉另一声部的符尾宽度。
                val stemGroup = rhythmPlan?.stemGroupFor(event)
                // L-D12：同向声部的整体右移量；方向相反/单声部为 0。
                val voiceShift = stemGroup?.xOffsetSpaces ?: 0.0
                // 二度段里的附点排在段内最右符头之后；没有附点则只看符头本身。
                var staffWidth = rules.notehead_width_spaces +
                    voiceShift +
                    (if (dots > 0) maxOf(headShift, dotShift) else headShift)
                staffWidth += dotAdvance
                if (accidental != null) {
                    staffWidth += rules.accidental_width_spaces + accidentalShift
                }
                val eventValue = Rhythm.valueOf(event, ticksPerQuarter)
                val hasOwnFlag = if (stemGroup != null) {
                    stemGroup.beamGroupId == null && (stemGroup.value?.flags ?: 0) > 0
                } else {
                    !columnBeamed && (eventValue?.flags ?: 0) > 0
                }
                val flagDirection = stemGroup?.direction ?: columnDirection
                if (hasOwnFlag) {
                    staffWidth += rules.flag_width_spaces
                }
                if (hasLedger) {
                    staffWidth = maxOf(
                        staffWidth,
                        rules.ledger_line_width_spaces + headShift + voiceShift,
                    )
                }
                width5 = maxOf(width5, staffWidth)

                // 实际包络：加线比符头宽时向两侧出边；临时记号只占左侧，并与符头留 gap。
                val staffHalf = if (hasLedger) {
                    maxOf(rules.notehead_width_spaces, rules.ledger_line_width_spaces) / 2.0
                } else {
                    rules.notehead_width_spaces / 2.0
                }
                val accidentalLeft = if (accidental != null) {
                    maxOf(
                        0.0,
                        rules.notehead_width_spaces / 2.0 + rules.accidental_gap_spaces +
                            rules.accidental_width_spaces + accidentalShift - voiceShift,
                    )
                } else {
                    0.0
                }
                leftExtent = maxOf(
                    leftExtent,
                    maxOf(0.0, staffHalf - voiceShift),
                    accidentalLeft,
                )
                rightExtent = maxOf(
                    rightExtent,
                    staffHalf + headShift + voiceShift,
                    rules.notehead_width_spaces / 2.0 + dotShift + dotAdvance + voiceShift,
                )
                if (hasOwnFlag) {
                    // 符尾只从符干右侧伸出：上符干起于符头右缘，下符干起于符头左缘。
                    val flagRight = when (flagDirection) {
                        StemDirection.UP ->
                            rules.notehead_width_spaces / 2.0 + rules.flag_width_spaces
                        StemDirection.DOWN ->
                            -rules.notehead_width_spaces / 2.0 +
                                rules.stem_thickness_spaces + rules.flag_width_spaces
                    }
                    rightExtent = maxOf(rightExtent, flagRight + voiceShift)
                }
            }

            // 与 GlyphFactory.emitEventGlyphs 的发射条件保持一致：没有合法弦号就不画
            // 六线谱侧任何字形，宽度需求为 0。
            val stringId = event.string_id
            if (stringId == null || stringId !in 1..rules.tab_string_count) continue

            var tabWidth = 0.0
            val fret = event.fret
            if (fret != null) {
                val digits = fret.toString().length
                tabWidth = maxOf(tabWidth, digits * rules.text_char_width_spaces)
            }
            if (event.left_finger != null) {
                tabWidth = maxOf(tabWidth, rules.text_font_height_spaces)
            }
            if (event.right_finger != null) {
                tabWidth = maxOf(
                    tabWidth,
                    rules.text_font_height_spaces * rules.pima_width_font_heights,
                )
            }
            widthT = maxOf(widthT, tabWidth)
            leftExtent = maxOf(leftExtent, tabWidth / 2.0)
            rightExtent = maxOf(rightExtent, tabWidth / 2.0)
        }
        // L-D6g：装饰音列是有意缩小的，不套普通事件的 1.5 space 下限；否则多个装饰音
        // 会被撑开到和主音一样宽。宽度仍由符头/斜杠/品位数字的实际包络撑着。
        val minWidth = if (column.is_grace) {
            maxOf(width5, widthT)
        } else {
            maxOf(width5, widthT, rules.minimum_event_width_spaces)
        }
        return ColumnWidthMetrics(
            minWidthSpaces = minWidth,
            extents = HorizontalExtents(leftSpaces = leftExtent, rightSpaces = rightExtent),
        )
    }
}

/** 一列的实际横向包络（space，相对 event_x 中心）。 */
internal data class HorizontalExtents(
    val leftSpaces: Double,
    val rightSpaces: Double,
)

/** 一列的名义最小宽度与左右实际包络。 */
internal data class ColumnWidthMetrics(
    val minWidthSpaces: Double,
    val extents: HorizontalExtents,
)
