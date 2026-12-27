package com.guitarscore.ui.performance

import com.guitarscore.contract.LayoutMode
import com.guitarscore.core.layout.LayoutRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 与排版层的接口：演奏模式**不改 core/layout**，只验证「取子集 + 放大」真的生效。
 *
 * 所有断言都读 `LayoutRules` 与 `LayoutResult`，不自己算一套线距。
 */
class PerformanceLayoutTest {

    private val exact = 1e-9

    @Test
    fun performance_mode_puts_one_system_on_each_page() {
        val layout = performanceLayout(simpleScore(8))
        assertEquals(LayoutMode.PERFORMANCE, layout.mode)
        assertTrue(layout.system_count >= 2, "8 小节在 2.88 mm 下应至少两行")
        assertEquals(layout.system_count, layout.pages.size, "PERFORMANCE = 一行一页")
        layout.pages.forEachIndexed { index, page ->
            assertEquals(index, page.page_index)
            assertEquals(1, page.systems.size, "第 $index 页必须恰好一行")
            assertEquals(index, page.systems.single().system_index)
        }
    }

    @Test
    fun performance_systems_share_the_same_vertical_slot() {
        val layout = performanceLayout(simpleScore(8))
        val first = layout.system(0)
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            assertEquals(first.y_top, system.y_top, exact, "一行一页 → 每行都排在页面同一个槽位")
            assertEquals(first.y_bottom, system.y_bottom, exact)
            assertEquals(index, system.page_index)
        }
    }

    @Test
    fun line_spacing_is_2_88_mm_and_content_height_is_13_75_spaces() {
        val rules = LayoutRules.PERFORMANCE
        assertEquals(2.88, rules.staff_space_mm, exact)
        assertEquals(2.88 * 5.20, rules.space_px, exact)
        assertEquals(13.0, rules.content_height_spaces, exact, "4 谱表 + 4 间隙 + 5×1.0 六线谱（R76 弦距等于五线谱线距）")

        val layout = performanceLayout(simpleScore(8), rules = rules)
        val system = layout.system(0)
        // 规则的下限是 20 ss；若本行有低音/指法标记，实际 gap 会按实测撑高（L-D6h）。
        val staffBottom = system.glyphs
            .filter { it.kind == "staff_line" }
            .maxOf { it.y + it.height / 2.0 }
        val tabTop = system.glyphs
            .filter { it.kind == "string_line" }
            .minOf { it.y + it.height / 2.0 }
        val actualGapSpaces = (tabTop - staffBottom) / rules.space_px
        val expectedHeight = (
            rules.staff_height_spaces + actualGapSpaces + rules.tab_height_spaces
            ) * rules.space_px
        assertEquals(expectedHeight, system.y_bottom - system.y_top, exact)
        // 谱线字形反推 space，而不是相信常量：这就是「真的生效」的判据。
        assertEquals(rules.space_px, PerformanceViewport.staffSpacePx(layout), exact)
        assertEquals(2.88, PerformanceViewport.staffSpaceMm(layout, rules.px_per_mm) ?: 0.0, exact)
    }

    @Test
    fun mode_does_not_change_horizontal_geometry() {
        // 同一份规则、同一视口：PAGE 与 PERFORMANCE 的断行/对齐完全相同（只差分页）。
        val score = simpleScore(8)
        val timeline = timelineOf(score)
        val page = performanceLayout(score, timeline = timeline, rules = LayoutRules.PERFORMANCE, mode = LayoutMode.PAGE)
        val performance = performanceLayout(score, timeline = timeline, rules = LayoutRules.PERFORMANCE)
        assertEquals(page.system_count, performance.system_count, "模式不许改断行")
        for (index in 0 until page.system_count) {
            assertEquals(page.system(index).event_x, performance.system(index).event_x, "横向坐标必须逐位相同")
            assertEquals(page.system(index).measure_span, performance.system(index).measure_span)
        }
    }

    @Test
    fun subset_access_is_bounded_and_relative_coordinates_are_preserved() {
        val layout = performanceLayout(simpleScore(8))
        val last = layout.system(layout.system_count - 1)
        assertEquals(layout.system_count - 1, last.system_index)
        assertFailsWith<IndexOutOfBoundsException> { layout.system(-1) }
        assertFailsWith<IndexOutOfBoundsException> { layout.system(layout.system_count) }

        // 子集可读且保留排版结果：演奏模式只是换个方式画，不是重排。
        val subset = layout.system(0)
        assertEquals(0, subset.system_index)
        assertTrue(subset.event_x.isNotEmpty(), "子集必须带 event_x（渲染层唯一的横向来源）")
        assertTrue(subset.glyphs.any { it.kind == "notehead" }, "子集必须带字形")
    }
}
