package com.guitarscore.core.layout

import kotlin.math.max

/**
 * L-D8 的纵向自适应：空间不足时按路线 §7.4 的优先级「拉开两谱表之间的距离」，
 * 而不是把左手圈号丢在 ABOVE_TAB 之外。
 *
 * 默认 [LayoutRules.staff_to_tab_gap_spaces] = 4.0 只够让低音区（C4/A3/G3）的符头加线
 * 压在五线谱末线之下——它本来是给「不加左手标记」设计的。L-D8 把左手圈号统一放到
 * ABOVE_TAB 之后，低音区的符头/加线正好占住这块空间：例如 6 弦 3 品的 G3 用掉
 * 2.975 space，圈号再占 1.3 space，加上 0.3 倍字号的间距，4.0 的 gap 放不下。
 *
 * 本文件给出**每个 system**（按该行所有列）所需的 gap：
 *
 * ```
 * 需要 gap = 本列最低的五线谱字形下缘 + (圈号 + pima) 个数 × 字号 + 首线之上保留
 * ```
 *
 * - 「最低的五线谱字形下缘」取本列所有音的符头盒底（加线总在符头之上，见
 *   `VerticalMapper.ledgerLineSteps`，所以只算符头就够）；
 * - 「首线之上保留」= max(间距下限 0.3 倍字号, 首弦有品位数字时 0.5 倍字号)：
 *   首弦的品位数字盒会向上越出弦线 0.65 space，圈号要整体排在它上面；
 * - 只有**有左手圈号或右手 pima 的列**才需要预留；没有标记的列维持默认 gap，低音符头可以照旧
 *   靠近六线谱。
 *
 * 结果只会 ≥ [LayoutRules.staff_to_tab_gap_spaces]，不会缩小默认值。所需 gap 交给
 * `ScoreLayoutEngine` 按 system 使用，于是各 system 高度可以不同，分页按实际高度顺序
 * 装填（不再假设统一 system_pitch）。这是 L-D8 的一部分：路线把「拉开距离」排在
 * 「缩小字号 / 减少小节数」之前，本实现采用第一条。
 *
 * 为什么按 system 而不是全曲：一首曲子里只有少数行带低音 + 左手圈号，全曲拉大 gap 会
 * 让每一页都少装一行；按行只让需要的行变高。annotation 层级不参与计算（用完整指法
 * 数据算），所以切换 FULL/PERFORMANCE/MINIMAL 不会让分页跳动（L-D5 的稳定性）。
 */
internal object VerticalSpacing {

    /**
     * 本列左手圈号统一使用的「首线之上保留」：圈号盒底距首线至少这么多。
     * 首弦有品位数字时取半个字号（数字盒从弦线向上突出的高度），否则取规则间距。
     */
    fun leftMarkerReservePx(rules: LayoutRules, hasTopStringFret: Boolean): Double {
        val textHeight = rules.text_font_height_spaces * rules.space_px
        val gap = rules.tab_marker_gap_font_heights * textHeight
        return max(gap, if (hasTopStringFret) textHeight / 2.0 else 0.0)
    }

    /** 本列是否有首弦的品位数字（只要数据里有 fret 就算；与标注层级无关，保证几何稳定）。 */
    fun hasTopStringFret(column: LayoutColumn, rules: LayoutRules): Boolean =
        column.events.any { event ->
            !event.is_rest && event.string_id == 1 && event.fret != null &&
                rules.tab_string_count >= 1
        }

    /** 本列所有非休止符事件的符头盒底中，低于五线谱末线最多的那一截（不小于 0）。 */
    fun lowestStaffExtentPx(rules: LayoutRules, column: LayoutColumn): Double {
        val mapper = VerticalMapper(rules, staff_top = 0.0)
        val noteheadHalf = rules.notehead_height_spaces * rules.space_px / 2.0
        var extent = 0.0
        for (event in column.events) {
            if (event.is_rest) continue
            val steps = mapper.staffSteps(event) ?: continue
            val bottom = mapper.staffStepsY(steps) + noteheadHalf
            val below = bottom - mapper.staff_bottom
            if (below > extent) extent = below
        }
        return extent
    }

    /**
     * 本列会发射的左手圈号个数（按 LayoutEvent 的最终指法；空弦/休止不计）。
     *
     * **同一手指在同一列只画一次**：左手指号 1–4 一只手各只有一个，同列多个音写同一个
     * 指号只可能是横按/同一根手指同时按多弦（全横按六根弦都写 1）。按路线把圈号统一
     * 放到 ABOVE_TAB 后，如果每个音各画一个 ①，全横按会变成一摞六个 ①、并把 gap 拉高
     * 到 14 space。这里按指号去重，与 [GlyphFactory] 的实际发射一致；去重后的个数也
     * 用来计算本行需要的 ABOVE_TAB 高度。
     */
    fun leftMarkerCount(column: LayoutColumn, rules: LayoutRules): Int {
        val fingers = HashSet<Int>()
        for (event in column.events) {
            if (event.is_rest) continue
            val finger = event.left_finger ?: continue
            val stringId = event.string_id ?: continue
            if (stringId in 1..rules.tab_string_count) fingers.add(finger)
        }
        return fingers.size
    }

    /**
     * 本列会发射的右手 pima 个数（按完整指法数据、不看标注层级，保证几何稳定）。
     *
     * 右手字母与左手圈号共用 ABOVE_TAB，且每个音各发射一个（不同字母表示不同弦的
     * 演奏指），所以这里按实际发射数计；弦号无效/空弦仍按事件字段计入。
     */
    fun rightMarkerCount(column: LayoutColumn, rules: LayoutRules): Int {
        var count = 0
        for (event in column.events) {
            if (event.is_rest) continue
            val stringId = event.string_id ?: continue
            if (stringId !in 1..rules.tab_string_count) continue
            if (event.right_finger == null) continue
            count++
        }
        return count
    }

    /**
     * 本 system（`columns[firstColumn until firstColumn + columnCount]`）需要的
     * `staff_to_tab_gap_spaces`。不会小于规则默认值。
     */
    fun requiredStaffToTabGapSpaces(
        rules: LayoutRules,
        columns: List<LayoutColumn>,
        firstColumn: Int,
        columnCount: Int,
        /** L-D15：本行 TAB 弧带高（space）；0 时不预留，几何与 L-D14 一致。 */
        tabArcLaneSpaces: Double = 0.0,
    ): Double {
        val space = rules.space_px
        val textHeight = rules.text_font_height_spaces * space
        // 五线谱末线本身的半线粗也属于 ABOVE_TAB 的上界（bandTop = staff_bottom + 线粗/2）。
        // A-1 把谱线加粗到 1/8 ss 后，这个半线粗会把「刚好放下 4 个标记」的列挤掉一个，
        // 必须和 notehead/加线的越界一样计入 gap。
        val staffLineHalf = rules.staff_line_thickness_spaces * space / 2.0
        var required = rules.staff_to_tab_gap_spaces
        for (offset in 0 until columnCount) {
            val column = columns[firstColumn + offset]
            val count = leftMarkerCount(column, rules) + rightMarkerCount(column, rules)
            if (count == 0 && tabArcLaneSpaces <= 0.0) continue
            val lowest = lowestStaffExtentPx(rules, column)
            val reserve = leftMarkerReservePx(rules, hasTopStringFret(column, rules))
            val needPx = maxOf(lowest, staffLineHalf) + count * textHeight + reserve +
                tabArcLaneSpaces * space
            val needSpaces = needPx / space
            if (needSpaces > required) required = needSpaces
        }
        return required
    }
}
