package com.guitarscore.ui.performance

import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.SystemLayout
import com.guitarscore.ui.render.SystemGeometry
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 可见行区间（闭区间）。空集用 `to < from` 表示，避免 `IntRange` 的 `1..0` 这类
 * 「看起来有值」的表示。
 */
data class VisibleRows(val from: Int, val to: Int) {

    val is_empty: Boolean get() = to < from

    val count: Int get() = if (is_empty) 0 else to - from + 1

    fun contains(row: Int): Boolean = !is_empty && row in from..to

    fun forEach(action: (Int) -> Unit) {
        if (is_empty) return
        for (row in from..to) action(row)
    }

    companion object {
        val EMPTY: VisibleRows = VisibleRows(0, -1)
    }
}

/**
 * 一行的显示位置（逻辑像素，页面坐标系）。
 *
 * [top_px] 是**内容盒**顶边，不是 system.y_top：渲染时用
 * `translate_y = top_px - system.y_top` 把排版坐标平移到显示槽位。横向一个像素都不动
 * （x 仍然只来自 `event_x`/glyph.x）。
 */
data class PerformanceRowSlot(
    val system_index: Int,
    /** 内容盒顶边（逻辑 px）。 */
    val top_px: Double,
    val content_height_px: Double,
    /** 与当前滚动位置的距离（行数，可以是小数——滚动动画中间态）。 */
    val distance: Double,
    /** 淡出比例 0..1；0 表示完全不淡出（当前行）。 */
    val fade_alpha: Double,
)

/**
 * 演奏模式的**行布局**：哪几行可见、每行放在哪、淡出多少。
 *
 * 只做「行与行之间」的几何；字形内部的 x/y 一律来自 `SystemLayout`，本对象不碰。
 * 这也是为什么演奏模式不需要改 `core/layout`：取子集 + 平移行槽位就够了。
 *
 * 坐标系：逻辑像素（与 `LayoutResult.viewport` 一致）。设备缩放由 `Transform` 负责，
 * 这里不乘。
 */
object PerformanceViewport {

    /**
     * 可见行：当前滚动位置所在行 ± [neighbor_rows]，再夹到 `0 until system_count`。
     *
     * 滚动位置可以是小数（动画中间态）：取 floor 与 ceil 两个整数行都保留，
     * 所以从第 1 行滚到第 2 行时两行都画，不会出现「中间空一帧」。
     *
     * 越界安全：空谱 → [VisibleRows.EMPTY]；滚动位置为负/超过末行 → 夹到首/末行。
     */
    fun visibleRows(scroll_row: Float, system_count: Int, neighbor_rows: Int): VisibleRows {
        if (system_count <= 0) return VisibleRows.EMPTY
        val last = system_count - 1
        val clamped = scroll_row.coerceIn(0f, last.toFloat())
        val low = floor(clamped.toDouble()).toInt()
        val high = ceil(clamped.toDouble()).toInt()
        val radius = neighbor_rows.coerceAtLeast(0)
        val from = (minOf(low, high) - radius).coerceIn(0, last)
        val to = (maxOf(low, high) + radius).coerceIn(0, last)
        return VisibleRows(from, to)
    }

    /** 1 staff space 的逻辑像素：从字形反推（换线距时这里不用改），取不到时用 [fallback_px]。 */
    fun staffSpacePx(layout: LayoutResult, fallback_px: Double = DEFAULT_SPACE_PX): Double {
        for (index in 0 until layout.system_count) {
            val space = SystemGeometry.from(layout.system(index)).space
            if (space != null && space > 0.0) return space
        }
        return fallback_px
    }

    /**
     * 行距（逻辑 px）：最高内容盒高 + 行间隙。
     *
     * 用可见行的**最大内容高**而不是第一行，防止将来 system 高度不一致时上下行重叠；
     * 当前排版所有 system 内容高相同（18 space），这个 max 就是 18 space。
     */
    fun rowPitchPx(layout: LayoutResult, rules: PerformanceViewRules, fallback_space_px: Double): Double {
        if (layout.system_count == 0) return 0.0
        val space = staffSpacePx(layout, fallback_space_px)
        var maxHeight = 0.0
        for (index in 0 until layout.system_count) {
            maxHeight = maxOf(maxHeight, contentHeightPx(layout.system(index)))
        }
        return maxHeight + rules.row_gap_spaces * space
    }

    /**
     * 可见行的槽位。
     *
     * 行中心 = `viewport_height / 2 + (system_index - scroll_row) × row_pitch`。
     * `scroll_row` 为整数时当前行正好在视口垂直中心（验收要求「垂直居中」）。
     *
     * @param viewport_height_px 可见区域高度（逻辑 px）。默认取排版视口高；视图在
     *   比视口更矮/更高的画布上时传实际逻辑高度，高亮带才会真的在画布中央。
     * @param row_system_indices 可选：第 i 个演奏行次应显示的印刷 system 下标。
     *   带反复的演奏顺序会把同一印刷行显示多次（例如 0、1、0、1）；省略时第 i 行
     *   就是 `layout.system(i)`，与旧调用完全一致。`scroll_row` 始终是演奏行次。
     */
    fun rowSlots(
        layout: LayoutResult,
        scroll_row: Float,
        rules: PerformanceViewRules,
        viewport_height_px: Double = layout.viewport.height_px,
        fallback_space_px: Double = DEFAULT_SPACE_PX,
        row_system_indices: List<Int>? = null,
    ): List<PerformanceRowSlot> {
        val rowCount = row_system_indices?.size ?: layout.system_count
        if (layout.system_count == 0 || rowCount == 0) return emptyList()
        val clamped = scroll_row.coerceIn(0f, (rowCount - 1).toFloat())
        val visible = visibleRows(clamped, rowCount, rules.neighbor_rows)
        if (visible.is_empty) return emptyList()

        val pitch = rowPitchPx(layout, rules, fallback_space_px)
        val centerY = viewport_height_px / 2.0

        val slots = ArrayList<PerformanceRowSlot>(visible.count)
        visible.forEach { rowIndex ->
            val systemIndex = row_system_indices?.get(rowIndex) ?: rowIndex
            if (systemIndex !in 0 until layout.system_count) return@forEach
            val height = contentHeightPx(layout.system(systemIndex))
            val distance = abs(rowIndex - clamped).toDouble()
            val top = centerY + (rowIndex - clamped) * pitch - height / 2.0
            slots.add(
                PerformanceRowSlot(
                    system_index = systemIndex,
                    top_px = top,
                    content_height_px = height,
                    distance = distance,
                    fade_alpha = fadeAlpha(distance, rules),
                ),
            )
        }
        return slots
    }

    /**
     * 距离当前滚动位置 [distance] 行的淡出比例。
     *
     * - 当前行（0）不淡出；
     * - 0..1 之间线性过渡（滚动动画中，旧行与新行交叉淡化）；
     * - 第 1 个邻居 = `dim_alpha_first_neighbor`，再往外每个邻居多
     *   `dim_alpha_extra_neighbor`，封顶 `max_dim_alpha`。
     */
    fun fadeAlpha(distance: Double, rules: PerformanceViewRules): Double {
        if (distance <= 0.0) return 0.0
        val first = rules.dim_alpha_first_neighbor
        val alpha = if (distance <= 1.0) {
            first * distance
        } else {
            first + rules.dim_alpha_extra_neighbor * (distance - 1.0)
        }
        return alpha.coerceIn(0.0, rules.max_dim_alpha)
    }

    /** 内容盒高度（`SystemLayout` 的纵向范围），不是字形最高点。 */
    fun contentHeightPx(system: SystemLayout): Double =
        (system.y_bottom - system.y_top).coerceAtLeast(0.0)

    /**
     * 排版实际线距（毫米）。用于**验证**「2.88 mm 真的生效」：
     * 从谱线字形反推 space，再除以 px/mm。返回 null 表示没有可反推的谱线。
     */
    fun staffSpaceMm(layout: LayoutResult, px_per_mm: Double): Double? {
        if (px_per_mm <= 0.0) return null
        for (index in 0 until layout.system_count) {
            val space = SystemGeometry.from(layout.system(index)).space
            if (space != null && space > 0.0) return space / px_per_mm
        }
        return null
    }

    /** 没有谱线可反推时的兜底 space（= `LayoutRules.PAGE` 的 1.50 mm × 5.20 px/mm）。 */
    const val DEFAULT_SPACE_PX: Double = 7.8
}
