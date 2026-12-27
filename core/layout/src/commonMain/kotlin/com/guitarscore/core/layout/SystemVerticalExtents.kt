package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import kotlin.math.max

/**
 * 一行实测出来的纵向需求（L-D6h）。
 *
 * 单位是 space。由 [SystemVerticalExtents.measure] 生成，`ScoreLayoutEngine` 把它写回本行
 * 的 `sliceRules`（上/下留白与 staff↔tab gap），再按它分页和生成最终字形。
 */
internal data class SystemVerticalExtent(
    /** 五线谱首线之上需要留出的高度（含固定 [LayoutRules.system_padding_top_spaces] 下限）。 */
    val topPaddingSpaces: Double,
    /** 六线谱末线之下需要留出的高度（含固定 [LayoutRules.system_padding_bottom_spaces] 下限）。 */
    val bottomPaddingSpaces: Double,
    /** 五线谱末线与六线谱首线之间需要的高度（含规则默认值与 L-D8 的低音/圈号需求）。 */
    val staffToTabGapSpaces: Double,
    /** 实测最高字形越出五线谱首线之上的量（≥ 0），只用于诊断/测试。 */
    val topOverflowSpaces: Double,
    /** 实测最低字形越出六线谱末线之下的量（≥ 0），只用于诊断/测试。 */
    val bottomOverflowSpaces: Double,
    /** 五线谱侧字形越过五线谱末线的最大量（≥ 0，含五线谱线本身的半个线粗）。 */
    val lowestStaffExtentSpaces: Double,
)

/**
 * L-D6h：按实际字形量一行的上下留白与两谱表间距。
 *
 * 背景：L-D8 只为「低音区符头 + 左手圈号」按列算过 staff↔tab gap；而上/下留白一直是
 * 固定的 3.0 / 2.0 space。符干、符杠（L-D6b/L-D6f）、装饰音（L-D6g）、把位号（L-D9）
 * 和加线都可能比旧的留白更高/更低：固定留白下，极端高音的斜符杠会进入相邻 system 的
 * 空间，或下符干的低音/混合和弦会压到 ABOVE_TAB 的圈号与六线谱首线。
 *
 * 本对象只做「量」：输入是按 `staff_top = 0` 生成的一行字形（调用方通常用
 * [AnnotationLevel.FULL] 生成，保证切换标注层级不改变行高/分页），输出本行需要的
 * 上留白、下留白与 gap。它不改既有 x/glyph 生成规则，也不重新计算 L-D8 的圈号需求：
 * 量出来的值总是与传入的 [LayoutRules] 取 max，因此默认几何不会缩小。
 *
 * 关键约定：
 * - **五线谱侧**字形（符头/加线/符干/符尾/符杠/附点/临时记号/装饰音/把位号/休止符、
 *   延音线/连音线弧、谱号与谱线）向下越过五线谱末线时，会与 ABOVE_TAB 的圈号以及
 *   六线谱首线争空间；`staffToTabGapSpaces` 需要 ≥ 这些字形的最低点 + 本行最厚的
 *   「首线以上标记」堆叠。
 * - **六线谱侧**字形（弦线/品位数字/圈号/pima）不参与上面的「最低点」测量；它们由
 *   gap 决定的位置已经在 `glyphs` 里，只用于上下留白的最大/最小 y。
 * - 延音线/连音线弧（L-D6c）在引擎测量阶段以 `staff_top=0` 的同一套几何预生成后参与
 *   本测量（L-D6c 补记）：弧盒越出五线谱首线/末线会撑高上/下留白；向下的弧与符杠
 *   一样按横向覆盖归列，参与 `staffToTabGapSpaces` 的逐列配对。按列归属取弧的整段
 *   水平范围（保守），不按 `event_linear_index` 只算一个端点列。
 *
 * @param rules 本行规则的基准（含 L-D8 已放大的 gap）；`glyphs` 必须是在同一份 rules、
 *   `staff_top = 0` 下生成的，否则 y 不能直接比较。
 * @param contentHeightPx 本标注层级下 system 的谱面内容高（像素）。默认取
 *   [LayoutRules.content_height_px]；L-D4 纯五线谱（NONE）传五线谱高
 *   （[LayoutRules.contentHeightPx]），于是「下越界」按五线谱末线而不是六线谱末线量。
 * @param glyphs 本行字形（不含弧）。
 * @param columns 全局列。
 * @param firstColumn 本行第一列的全局下标。
 * @param columnCount 本行列数。
 * @param xs 本行列中心 x（页面坐标，与 `glyphs` 的 x 同坐标系）；符杠按几何覆盖归列。
 * @param columnByLinearIndex 线性序号 → 全局列下标（`LayoutModel` 提供）。
 */
internal object SystemVerticalExtents {

    /**
     * 属于五线谱一侧、可能向下侵入两谱表间距的字形种类。
     *
 * 不含：`string_line` / `fret_number` / `left_finger` / `right_finger`（六线谱一侧）、
 * `barline`（从五线谱首线拉到六线谱末线的贯通线，不属于任何一侧的越界）。
 * `tie` / `slur` 也在这里，但按横向覆盖归列（同符杠），不使用事件锚点。
     */
    internal val STAFF_SIDE_KINDS: Set<String> = setOf(
        "staff_line",
        "clef",
        "ledger_line",
        "notehead",
        "rest",
        "stem",
        "flag",
        "beam",
        "dot",
        "accidental",
        "grace_slash",
        "position",
        "tie",
        "slur",
        "articulation",
        "expression_text",
        "rehearsal_mark",
        "tempo",
        "technique_text",
    )

    fun measure(
        rules: LayoutRules,
        contentHeightPx: Double = rules.content_height_px,
        glyphs: List<Glyph>,
        columns: List<LayoutColumn>,
        firstColumn: Int,
        columnCount: Int,
        xs: DoubleArray,
        columnByLinearIndex: IntArray,
        /** L-D15：本行 TAB 弧带高（space）；0 时公式与 L-D14 逐位一致。 */
        tabArcLaneSpaces: Double = 0.0,
    ): SystemVerticalExtent {
        val space = rules.space_px
        val staffBottom = rules.staff_height_spaces * space
        val contentPx = contentHeightPx
        val staffLineHalf = rules.staff_line_thickness_spaces * space / 2.0
        var minY = 0.0
        var maxY = contentPx

        // 逐列记录「五线谱侧字形越过五线谱末线的最低点」。非符杠字形按事件锚点归列；
        // 符杠跨列且斜度沿 x 变化，按几何覆盖范围归到它跨过的每一列，并取整个符杠的
        // 最低点（保守，宁可让圈号整体上移也不压符杠）。
        val columnExtents = DoubleArray(columnCount)
        val beamTolerance = rules.notehead_width_spaces * space / 2.0 +
            rules.stem_thickness_spaces * space + 0.05 * space
        val arcTolerance = rules.notehead_width_spaces * space / 2.0 + 0.05 * space
        for (glyph in glyphs) {
            val top = glyph.y
            val bottom = glyph.y + glyph.height
            if (top < minY) minY = top
            if (bottom > maxY) maxY = bottom
            if (glyph.kind !in STAFF_SIDE_KINDS) continue
            val extent = bottom - staffBottom
            if (extent <= 0.0) continue
            if (glyph.kind == "beam" || glyph.kind == "tie" || glyph.kind == "slur" ||
                glyph.kind == "technique_text"
            ) {
                val tolerance = when (glyph.kind) {
                    "beam" -> beamTolerance
                    "technique_text" -> 0.0
                    else -> arcTolerance
                }
                val left = glyph.x - tolerance
                val right = glyph.x + glyph.width + tolerance
                for (offset in 0 until columnCount) {
                    val cx = xs[offset]
                    if (cx >= left && cx <= right && extent > columnExtents[offset]) {
                        columnExtents[offset] = extent
                    }
                }
            } else {
                val anchor = glyph.event_linear_index ?: continue
                val column = columnByLinearIndex.getOrNull(anchor) ?: continue
                val offset = column - firstColumn
                if (offset in 0 until columnCount && extent > columnExtents[offset]) {
                    columnExtents[offset] = extent
                }
            }
        }
        val lowestStaffPx = columnExtents.maxOrNull() ?: 0.0

        // 逐列配对「本列五线谱侧最低点 + 本列 ABOVE_TAB 标记堆叠」。与 L-D8 的
        // VerticalSpacing 使用同一套计数/保留口径（按完整指法数据，不看标注层级）。
        // 不能把全行最大堆叠配给全行最低点：那会把「另一列有首弦品位数字」的 0.65 space
        // 保留错误地加到低音列上，平白加高普通谱面（01-open-string 实测 +0.26 space）。
        val textHeight = rules.text_font_height_spaces * space
        var requiredGap = rules.staff_to_tab_gap_spaces
        for (offset in 0 until columnCount) {
            val column = columns[firstColumn + offset]
            val count = VerticalSpacing.leftMarkerCount(column, rules) +
                VerticalSpacing.rightMarkerCount(column, rules)
            val reserve = VerticalSpacing.leftMarkerReservePx(
                rules,
                VerticalSpacing.hasTopStringFret(column, rules),
            )
            val needSpaces = (
                maxOf(columnExtents[offset], staffLineHalf) + count * textHeight + reserve +
                    tabArcLaneSpaces * space
                ) / space
            if (needSpaces > requiredGap) requiredGap = needSpaces
        }

        // 留白只增不减：向下/向上的实测越界都会把本行所需的高度撑大。
        val topOverflow = max(0.0, -minY) / space
        val bottomOverflow = max(0.0, maxY - contentPx) / space
        val topPadding = max(rules.system_padding_top_spaces, topOverflow)
        val bottomPadding = max(rules.system_padding_bottom_spaces, bottomOverflow)
        return SystemVerticalExtent(
            topPaddingSpaces = topPadding,
            bottomPaddingSpaces = bottomPadding,
            staffToTabGapSpaces = requiredGap,
            topOverflowSpaces = topOverflow,
            bottomOverflowSpaces = bottomOverflow,
            lowestStaffExtentSpaces = lowestStaffPx / space,
        )
    }
}
