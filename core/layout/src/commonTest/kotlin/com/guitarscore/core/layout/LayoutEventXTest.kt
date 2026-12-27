package com.guitarscore.core.layout

import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.SystemLayout
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * F-04 / 契约 H5 的核心断言：横向坐标只有一个来源；按 system 取子集后相对坐标不变。
 *
 * 这里刻意把「五线谱视图」和「六线谱视图」写成两个独立的读取函数（[fiveLineX] /
 * [tabX]），断言它们读到同一个值——这正是渲染层两条绘制路径的等价物。如果哪天有人
 * 给六线谱加了「按弦品/按内容」的坐标微调，这个测试会红。
 */
class LayoutEventXTest {

    /**
     * 模拟五线谱渲染路径：只允许读 SystemLayout.event_x。
     *
     * 这里用 `linearIndex - span.from` 当下标是**无反复谱面**的写法：线性序号在行内连续时
     * 它等价于 `eventX`。有反复时 `linear_index_span` 非连续（RFC-2026-003），
     * 那个下标无意义，必须走 `eventX`；本测试的夹具都是无反复谱面。
     */
    private fun fiveLineX(layout: LayoutResult, linearIndex: Int): Double {
        val system = systemContaining(layout, linearIndex)
        return system.event_x[linearIndex - system.linear_index_span.from]
    }

    /** 模拟六线谱渲染路径：同样只允许读 LayoutResult.eventX（内部就是同一份数组）。 */
    private fun tabX(layout: LayoutResult, linearIndex: Int): Double = layout.eventX(linearIndex)

    private fun systemContaining(layout: LayoutResult, linearIndex: Int): SystemLayout {
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            if (linearIndex in system.linear_index_span.from..system.linear_index_span.to) return system
        }
        throw AssertionError("linear index $linearIndex 不在任何 system 里")
    }

    @Test
    fun five_line_and_tab_views_share_the_same_event_x() {
        val layout = buildLayout(simpleScore(60))
        assertTrue(layout.event_count == 240)

        var maxDifference = 0.0
        for (linearIndex in 0 until layout.event_count) {
            val staffView = fiveLineX(layout, linearIndex)
            val tabView = tabX(layout, linearIndex)
            val difference = abs(staffView - tabView)
            maxDifference = maxOf(maxDifference, difference)
            // 契约要求 < 0.5 px；实现上必须是 0.0。
            assertEquals(0.0, difference, 1e-12, "五线谱与六线谱的 x 必须一致（linearIndex=$linearIndex）")
            assertTrue(difference < 0.5)
        }
        assertEquals(0.0, maxDifference, "不允许有任何一处分叉")
    }

    @Test
    fun system_subset_keeps_page_coordinates_and_relative_distances() {
        val layout = buildLayout(simpleScore(60))

        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            val span = system.linear_index_span
            assertEquals(span.to - span.from + 1, system.event_x.size)

            // 1) 子集坐标 = 整页坐标（契约 §5：子集返回的是页面逻辑坐标，不是从 0 重算）。
            for (offset in 0 until system.event_x.size) {
                assertEquals(
                    system.event_x[offset],
                    layout.eventX(span.from + offset),
                    0.0,
                    "system $index 的子集坐标必须与整页完全一致",
                )
            }

            // 2) 相邻事件间距在整页与子集两个视角下相等（0.0 容差）。
            for (offset in 1 until system.event_x.size) {
                val subsetDistance = system.event_x[offset] - system.event_x[offset - 1]
                val pageDistance = layout.eventX(span.from + offset) - layout.eventX(span.from + offset - 1)
                assertEquals(0.0, subsetDistance - pageDistance, 0.0)
            }
        }
    }

    @Test
    fun performance_mode_keeps_identical_x_breaks_and_spans() {
        val score = simpleScore(60)
        val page = buildLayout(score, mode = LayoutMode.PAGE)
        val performance = buildLayout(score, mode = LayoutMode.PERFORMANCE)

        // 演奏模式只改分页，不改断行/对齐 —— 否则按行放大时坐标会整体漂移。
        assertEquals(page.system_count, performance.system_count)
        assertEquals(page.event_count, performance.event_count)

        for (index in 0 until page.system_count) {
            val pageSystem = page.system(index)
            val performanceSystem = performance.system(index)
            assertEquals(pageSystem.measure_span, performanceSystem.measure_span)
            assertEquals(pageSystem.linear_index_span, performanceSystem.linear_index_span)
            assertEquals(pageSystem.event_x, performanceSystem.event_x, "演奏模式的 event_x 必须逐位相同")
        }
        for (linearIndex in 0 until page.event_count) {
            assertEquals(page.eventX(linearIndex), performance.eventX(linearIndex), 0.0)
        }

        // 演奏模式一行一页，方便渲染层直接裁切当前行。
        assertEquals(performance.system_count, performance.pages.size)
        for (pageLayout in performance.pages) {
            assertEquals(1, pageLayout.systems.size)
        }
    }

    @Test
    fun spread_mode_reflows_with_half_width_but_subset_invariant_still_holds() {
        val score = simpleScore(60)
        val page = buildLayout(score, viewport = landscapeViewport(), mode = LayoutMode.PAGE)
        val spread = buildLayout(score, viewport = landscapeViewport(), mode = LayoutMode.SPREAD)

        // 双页把可用宽对半，断行必然变化（这是合法的另一套坐标，不是第二套来源）。
        assertTrue(spread.system_count > 0)
        assertNotEquals(page.system(0).event_x.last(), spread.system(0).event_x.last())

        for (index in 0 until spread.system_count) {
            val system = spread.system(index)
            for (offset in 0 until system.event_x.size) {
                assertEquals(system.event_x[offset], spread.eventX(system.linear_index_span.from + offset), 0.0)
            }
        }
    }

    @Test
    fun glyph_coordinates_are_derived_from_event_x_only() {
        // F-04 的「渲染层不许自算」在排版侧的等价断言：字形中心只能来自 event_x ± 半个字宽。
        // L-D10b 的例外：同列相邻二度的奇数位符头在 event_x 之上右移一个符头宽；
        // 本夹具是单音列（无二度），下面这些「中心 = event_x」的断言仍逐位成立，
        // 二度错位由 SecondNoteheadTest 单独覆盖。
        val layout = buildLayout(simpleScore(60))
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            for (glyph in system.glyphs) {
                val linearIndex = glyph.event_linear_index ?: continue
                val eventX = layout.eventX(linearIndex)
                when (glyph.kind) {
                    "notehead" -> assertEquals(
                        eventX,
                        glyph.x + glyph.width / 2.0,
                        1e-9,
                        "符头中心必须落在 event_x 上（glyph=${glyph.glyph_id}）",
                    )

                    "fret_number" -> assertEquals(
                        eventX,
                        glyph.x + glyph.width / 2.0,
                        1e-9,
                        "品位数字中心必须落在 event_x 上（glyph=${glyph.glyph_id}）",
                    )

                    "rest" -> assertEquals(eventX, glyph.x + glyph.width / 2.0, 1e-9)

                    // T-0303：加线也以 event_x 为中线（x ± 半宽），没有第二套横向坐标。
                    "ledger_line" -> assertEquals(
                        eventX,
                        glyph.x + glyph.width / 2.0,
                        1e-9,
                        "加线中心必须落在 event_x 上（glyph=${glyph.glyph_id}）",
                    )
                    "left_finger", "right_finger" -> assertEquals(
                        eventX,
                        glyph.x + glyph.width / 2.0,
                        1e-9,
                    )
                }
            }
        }
    }
}
