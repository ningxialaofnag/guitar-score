package com.guitarscore.core.layout

/**
 * 六线谱侧纵向三区（《双谱表排版技术路线》§7.4，L-D8）。
 *
 * 路线把 TAB 侧的纵向空间切成三个**互不侵占**的区域：
 *
 * | 区 | 位置 | 放什么 | 路线区高（初始工程值） |
 * |---|---|---|---|
 * | [ABOVE_TAB] | 六线谱之上 | 左手圈号 ①②③④ + 右手 pima | ≥ 1.2 倍字号 |
 * | [TAB] | 六条弦线之间 | 品位数字 | 6 条弦线的总高 |
 * | [BELOW_TAB] | 六线谱之下 | 节奏符号（不进纵向避让） | 由实测字形撑高 |
 *
 * 区高是**最小预留**，不是硬上限：本实现把「五线谱末线之下到六线谱首线之间」整段可用
 * 空间都当作 ABOVE_TAB，因此一列里多个圈号与 pima 可以上下堆叠；需要更多高度时由
 * [VerticalSpacing] 按行把 staff↔tab gap 加高（路线 §7.4 的「拉开两谱表之间的距离」）。
 * 右手 pima 与左手圈号共用 ABOVE_TAB：左手先占最靠近首线的一行，pima 在其上方依次
 * 叠放；BELOW_TAB 留给六线谱自身的节奏符号（符干/符尾/符杠），由 `GlyphFactory` 直接
 * 发射、不参与本避让器。默认几何下两区都大于路线的最小值：
 * 上方 `staff_to_tab_gap 4.0 - 0.3×1.3 ≈ 3.61 space ≈ 2.78 倍字号`，
 * 下方 `system_padding_bottom 2.0 - 0.39 = 1.61 space ≈ 1.24 倍字号`。
 *
 * 路线同时要求：
 *
 * - 圈号与第 1 条弦线的间距 ≥ 0.3 倍字号（`marker_gap`）；
 * - 节奏符号与第 6 条弦线的间距 ≥ 0.3 倍字号；
 * - 三区互不侵占（L-13）：圈号/pima 盒底 ≤ 首线 − gap、节奏符号在末线 + gap 之下、
 *   品位数字盒中心落在两条弦线之间。
 *
 * 注意一个**有意的语义**：品位数字的盒高（1.3 space）大于弦距的一半，所以压在首/末弦上
 * 的品位数字盒会向上/下越出 [TAB] 的弦线范围 0.65 space。本实现用
 * [VerticalSpacing.leftMarkerReservePx] 把这个突出量算进 ABOVE_TAB 的保留
 * （首弦有品位数字时 ≥ 0.5 倍字号），圈号整体排在数字盒之上；pima 与圈号共用同一个
 * ABOVE_TAB 锚点，由避让排到圈号上方。节奏符号从末线 + 0.65 space 起，由实测字形
 * 撑高 system 下留白。
 *
 * 本类只描述几何，不读 `Glyph`、不读契约；由 [GlyphFactory] 用 [VerticalMapper] 的实际
 * 坐标构造后交给 [VerticalAvoidance.resolve] 逐列使用。
 */
internal enum class TabZone {
    /** 六线谱之上：左手圈号 + 右手 pima。 */
    ABOVE_TAB,

    /** 六条弦线之间：品位数字。 */
    TAB,

    /** 六线谱之下：TAB 节奏符号所在区（不进本避让器）。 */
    BELOW_TAB,
    ;

    companion object {
        /**
         * 字形 kind → 区。左右手标记都在 [ABOVE_TAB]（中间带）；品位数字在 [TAB]；
         * 节奏符号不参与本分类（由发射器直接定位）。
         * 未知 kind 不会被 [VerticalAvoidance] 移动，这里的默认值只用于记账。
         */
        fun of(kind: String): TabZone = when (kind) {
            "left_finger" -> ABOVE_TAB
            "right_finger" -> ABOVE_TAB
            else -> TAB
        }
    }
}

/**
 * 一次 `build` 的纵向分区几何。坐标都是逻辑像素、页面坐标系（y 向下）。
 *
 * @property bandTop 合法纵向带上界（五线谱末线 + 半线粗）：标记不许进五线谱。
 * @property bandBottom 合法纵向带下界（六线谱末线 + system 下留白）。
 * @property tabTop 第 1 弦线 y。
 * @property tabBottom 第 6 弦线 y。
 * @property markerGapPx 圈号/pima 与最近弦线的最小间距（路线 §7.4：≥ 0.3 倍字号）。
 */
internal class TabVerticalZones(
    val bandTop: Double,
    val bandBottom: Double,
    val tabTop: Double,
    val tabBottom: Double,
    val markerGapPx: Double,
    /** L-D15：TAB 弧带高度（像素）；本行没有 TAB 弧时为 0。 */
    val tabArcLanePx: Double = 0.0,
) {
    /** ABOVE_TAB 区的下边缘：左右手标记盒底不得低于这里。 */
    val aboveZoneBottom: Double get() = tabTop - markerGapPx - tabArcLanePx

    /** BELOW_TAB 区的上边缘：节奏符号盒顶不得高于这里。 */
    val belowZoneTop: Double get() = tabBottom + markerGapPx

    /**
     * 某个字形盒在当前区内的合法纵向范围：盒顶 ≥ [BoxBounds.minTop] 且
     * 盒底 ≤ [BoxBounds.maxBottom]。即使区高小于字形高，范围会倒挂，调用方按「无候选」
     * 处理（不会越区硬挤）。
     */
    fun boxBounds(kind: String, height: Double): BoxBounds = when (TabZone.of(kind)) {
        TabZone.ABOVE_TAB -> BoxBounds(bandTop, aboveZoneBottom)
        TabZone.BELOW_TAB -> BoxBounds(belowZoneTop, bandBottom)
        TabZone.TAB -> if (kind == "fret_number") {
            // 品位数字居中在弦线上：盒心（top + height/2）只允许落在首线与末线之间。
            BoxBounds(tabTop - height / 2.0, tabBottom + height / 2.0)
        } else {
            BoxBounds(bandTop, bandBottom)
        }
    }

    /** 允许的盒顶范围（闭区间）；倒挂时返回 [Double.MAX_VALUE] 与 [Double.MIN_VALUE] 之间的空范围。 */
    fun allowedTops(kind: String, height: Double): ClosedFloatingPointRange<Double> {
        val bounds = boxBounds(kind, height)
        return bounds.minTop..(bounds.maxBottom - height)
    }

    class BoxBounds(val minTop: Double, val maxBottom: Double)
}
