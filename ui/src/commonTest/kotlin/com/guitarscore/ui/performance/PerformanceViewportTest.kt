package com.guitarscore.ui.performance

import com.guitarscore.core.layout.LayoutRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 行布局几何：可见行子集、越界、垂直居中、淡出比例。
 *
 * 这些是「取子集 + 平移」的全部几何；不涉及字形，也不改变任何横向坐标。
 */
class PerformanceViewportTest {

    private val exact = 1e-9

    private fun layoutOf(count: Int): FakeLayoutResult = FakeLayoutResult(
        systems = (0 until count).map { index -> fakeSystem(index) },
    )

    // ── 可见行子集 ──────────────────────────────────────────────────────────

    @Test
    fun current_row_plus_one_neighbor_above_and_below() {
        val visible = PerformanceViewport.visibleRows(scroll_row = 2f, system_count = 5, neighbor_rows = 1)
        assertEquals(1, visible.from)
        assertEquals(3, visible.to)
        assertEquals(3, visible.count)
        assertTrue(visible.contains(2))
        assertFalse(visible.contains(0))
    }

    @Test
    fun visible_rows_clamp_at_the_first_and_last_row() {
        assertEquals(VisibleRows(0, 1), PerformanceViewport.visibleRows(0f, 5, 1))
        assertEquals(VisibleRows(3, 4), PerformanceViewport.visibleRows(4f, 5, 1))
        assertEquals(VisibleRows(3, 4), PerformanceViewport.visibleRows(99f, 5, 1), "滚动位置上越界要夹住")
        assertEquals(VisibleRows(0, 1), PerformanceViewport.visibleRows(-99f, 5, 1), "滚动位置下越界要夹住")
    }

    @Test
    fun zero_neighbors_keeps_only_the_current_row() {
        assertEquals(VisibleRows(2, 2), PerformanceViewport.visibleRows(2f, 5, 0))
    }

    @Test
    fun fractional_scroll_keeps_both_rows_so_animation_has_no_blank_frame() {
        // 从第 1 行滚向第 2 行，中间 1.5：两行都必须画。
        assertEquals(VisibleRows(1, 2), PerformanceViewport.visibleRows(1.5f, 5, 0))
        assertEquals(VisibleRows(0, 3), PerformanceViewport.visibleRows(1.5f, 5, 1))
    }

    @Test
    fun no_systems_yields_empty_visible_rows() {
        val visible = PerformanceViewport.visibleRows(3f, 0, 1)
        assertTrue(visible.is_empty)
        assertEquals(0, visible.count)
        assertFalse(visible.contains(0))
        var touched = 0
        visible.forEach { touched++ }
        assertEquals(0, touched)
    }

    // ── 槽位与淡出 ──────────────────────────────────────────────────────────

    @Test
    fun current_row_is_vertically_centered_and_neighbors_are_offset_by_row_pitch() {
        val layout = layoutOf(3)
        val rules = PerformanceViewRules.DEFAULT
        val viewportHeight = 600.0
        val slots = PerformanceViewport.rowSlots(
            layout = layout,
            scroll_row = 1f,
            rules = rules,
            viewport_height_px = viewportHeight,
        )
        assertEquals(listOf(0, 1, 2), slots.map { it.system_index })

        // fakeSystem 的内容盒高 = 280 - 100 = 180；没有谱线 → 兜底 space 7.8；
        // 行距 = 180 + 2 × 7.8 = 195.6。
        val pitch = 180.0 + 2.0 * 7.8
        assertEquals(pitch, PerformanceViewport.rowPitchPx(layout, rules, 7.8), exact)
        assertEquals(viewportHeight / 2.0 - 90.0, slots[1].top_px, exact)
        assertEquals(viewportHeight / 2.0 - pitch - 90.0, slots[0].top_px, exact)
        assertEquals(viewportHeight / 2.0 + pitch - 90.0, slots[2].top_px, exact)
        assertEquals(0.0, slots[1].fade_alpha, exact)
        assertEquals(0.45, slots[0].fade_alpha, exact)
        assertEquals(0.45, slots[2].fade_alpha, exact)
    }

    @Test
    fun scroll_position_is_clamped_inside_row_slots() {
        val layout = layoutOf(3)
        val slots = PerformanceViewport.rowSlots(
            layout = layout,
            scroll_row = -10f,
            rules = PerformanceViewRules.DEFAULT,
            viewport_height_px = 600.0,
        )
        assertEquals(listOf(0, 1), slots.map { it.system_index })
        assertEquals(300.0 - 90.0, slots[0].top_px, exact, "夹到第 0 行并居中")
    }

    @Test
    fun repeated_system_rows_use_the_mapping_and_keep_row_index_for_distance() {
        val layout = layoutOf(3)
        val slots = PerformanceViewport.rowSlots(
            layout = layout,
            scroll_row = 2f,
            rules = PerformanceViewRules.DEFAULT,
            viewport_height_px = 600.0,
            row_system_indices = listOf(0, 1, 0),
        )
        // 演奏顺序第 3 行次是反复回到的印刷第 1 行；不能再去 layout.system(2) 画另一行。
        assertEquals(listOf(1, 0), slots.map { it.system_index })
        assertEquals(listOf(0.45, 0.0), slots.map { it.fade_alpha })
        assertTrue(slots.last().distance == 0.0, "距离仍按演奏行次算，不是按重复的 system 下标算")

        val clamped = PerformanceViewport.rowSlots(
            layout = layout,
            scroll_row = 99f,
            rules = PerformanceViewRules.DEFAULT,
            viewport_height_px = 600.0,
            row_system_indices = listOf(0, 1, 0),
        )
        assertEquals(listOf(1, 0), clamped.map { it.system_index })
        assertEquals(0.0, clamped.last().distance, exact)
    }

    @Test
    fun fade_alpha_grows_with_distance_and_is_capped() {
        val rules = PerformanceViewRules.DEFAULT
        assertEquals(0.0, PerformanceViewport.fadeAlpha(0.0, rules), exact)
        assertEquals(0.225, PerformanceViewport.fadeAlpha(0.5, rules), exact, "动画中间态线性过渡")
        assertEquals(0.45, PerformanceViewport.fadeAlpha(1.0, rules), exact)
        assertEquals(0.63, PerformanceViewport.fadeAlpha(2.0, rules), exact)
        assertEquals(rules.max_dim_alpha, PerformanceViewport.fadeAlpha(99.0, rules), exact)
    }

    @Test
    fun row_pitch_uses_the_tallest_visible_content_box() {
        val layout = FakeLayoutResult(
            systems = listOf(
                fakeSystem(0, yTop = 100.0, yBottom = 280.0),
                fakeSystem(1, yTop = 100.0, yBottom = 300.0),
            ),
        )
        val pitch = PerformanceViewport.rowPitchPx(layout, PerformanceViewRules.DEFAULT, 7.8)
        assertEquals(200.0 + 2.0 * 7.8, pitch, exact)
    }

    @Test
    fun row_slots_are_empty_for_an_empty_score() {
        val layout = FakeLayoutResult(systems = emptyList())
        assertTrue(
            PerformanceViewport.rowSlots(layout, 0f, PerformanceViewRules.DEFAULT).isEmpty(),
        )
        assertEquals(0.0, PerformanceViewport.rowPitchPx(layout, PerformanceViewRules.DEFAULT, 7.8), exact)
    }

    // ── 线距实测（读 LayoutRules）───────────────────────────────────────────

    @Test
    fun performance_layout_reports_2_88_mm_staff_space() {
        val layout = performanceLayout(simpleScore(8))
        val expectedSpacePx = LayoutRules.PERFORMANCE.space_px
        assertEquals(expectedSpacePx, PerformanceViewport.staffSpacePx(layout), exact)
        val mm = PerformanceViewport.staffSpaceMm(layout, LayoutRules.PERFORMANCE.px_per_mm)
        assertEquals(2.88, mm ?: 0.0, exact, "演奏模式线距必须真的放大到 2.88 mm")
    }

    @Test
    fun default_rules_pin_the_product_definition() {
        val rules = PerformanceViewRules.DEFAULT
        assertEquals(1, rules.neighbor_rows, "默认只留当前行与上下各一行")
        assertTrue(
            rules.scroll_duration_millis in 300..500,
            "默认滚动时长必须在 300–500 ms，实际 ${rules.scroll_duration_millis}",
        )
        assertTrue(rules.focus_band_alpha in 0.0..1.0)
        assertTrue(rules.dim_alpha_first_neighbor > 0.0, "上下行必须真的淡出")
    }

    @Test
    fun page_layout_reports_1_50_mm_and_is_1_92x_smaller() {
        val pageLayout = performanceLayout(
            score = simpleScore(8),
            rules = LayoutRules.PAGE,
            mode = com.guitarscore.contract.LayoutMode.PAGE,
        )
        val pageSpace = PerformanceViewport.staffSpacePx(pageLayout)
        assertEquals(LayoutRules.PAGE.space_px, pageSpace, exact)
        assertEquals(1.92, LayoutRules.PERFORMANCE.space_px / pageSpace, 1e-9)
    }
}
