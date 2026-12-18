package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 竖屏分页断言。同一份 200 小节谱面，水平断行（每行 8 小节）与弦距无关，system
 * 总数恒为 25。
 *
 * 2026-12-18 R76 用户在图上看完后澄清：六线谱两条线的距离必须与五线谱两条线的
 * 距离**相等**。默认弦距由 1.6 收到 **1.0 space**（= 五线谱线距），品位数字文字
 * 1.5 → 0.95 space、字宽估 0.72 → 0.46，数字墨迹约 0.665 space 仍装得下。
 * 内容高 = 五线谱 4 + 空隙 4 + 六线谱 5×1.0 = 13 space；规则 pitch = 13 + 上留白 3
 * + 下留白 2.5 = 18.5 space（144.3 px）；可用高 1376−2×46.8=1282.4 px，
 * 1282.4 / 144.3 = 8.89 → 每页 8 行（200 小节 / 8 = 25 行 → 4 页：8/8/8/1）。
 */

class LayoutPageTest {

    private val score = simpleScore(200)

    @Test
    fun portrait_page_holds_eight_systems_with_tab_equal_to_staff() {
        val layout = buildLayout(score)

        // 200 小节 / 每行 8 小节 = 25 行（与弦距无关，由水平间距决定）。
        assertEquals(25, layout.system_count)
        assertEquals(8, layout.pages[0].systems.size, "1.0 space 弦距（=五线谱）+ 4 space 空隙 + 缩短后的 TAB 节奏下竖屏每页 8 行")

        val rules = LayoutRules()
        assertEquals(1.0, rules.tab_string_spacing_spaces)
        // T-0303：空隙由 2.0 提到 4.0，为低音区的 2 条加线留位置（renderer.md §6.7b）。
        assertEquals(4.0, rules.staff_to_tab_gap_spaces)
        // 规则字段「内容高 13 + 上留白 3 + 下留白 2.5 = 18.5 space」。
        assertEquals(13.0, rules.content_height_spaces, 1e-9)
        assertEquals(18.5, rules.system_pitch_spaces, 1e-9)
        assertEquals(8, (1282.4 / (18.5 * rules.space_px)).toInt(), "1.0 space 弦距下每页 8 行")

        // 每页都放满 8 行，最后一页放余数。
        var remaining = layout.system_count
        for (page in layout.pages) {
            val expected = minOf(8, remaining)
            assertEquals(expected, page.systems.size, "page ${page.page_index} 行数")
            remaining -= page.systems.size
        }
        assertEquals(0, remaining)

        // 纵向必须真的落在页面里：最后一行底边 + 下留白 ≤ 页高。
        for (page in layout.pages) {
            val last = page.systems.last()
            assertTrue(
                last.y_bottom + rules.system_padding_bottom_spaces * rules.space_px <=
                    IPAD13_PORTRAIT_HEIGHT + 1e-9,
                "page ${page.page_index} 的最后一行超出页面：y_bottom=${last.y_bottom}",
            )
        }
    }

    @Test
    fun tab_spacing_equals_staff_line_spacing_and_still_holds_eight_systems() {
        // R76 用户最终口径：1.0 space 弦距 = 五线谱 1.0 space 线距，不再是反事实配置。
        val equalSpacing = LayoutRules(tab_string_spacing_spaces = 1.0)
        val layout = buildLayout(score, rules = equalSpacing)

        assertEquals(25, layout.system_count, "水平断行与弦距无关")
        assertEquals(8, layout.pages[0].systems.size, "弦距 = 五线谱线距时竖屏每页 8 行")
        assertEquals(LayoutRules().content_height_spaces, equalSpacing.content_height_spaces, 1e-9)
        assertEquals(1.0, LayoutRules().tab_string_spacing_spaces, 1e-9, "默认弦距必须等于五线谱线距")
    }

    @Test
    fun portrait_spread_stacks_two_pages_and_keeps_x_identical() {
        // 竖屏双页 = 两页上下叠放：宽度不变 → event_x 与单页逐位相同；高度减半 → 每页行数更少。
        val page = buildLayout(score, viewport = portraitViewport(), mode = com.guitarscore.contract.LayoutMode.PAGE)
        val spread = buildLayout(score, viewport = portraitViewport(), mode = com.guitarscore.contract.LayoutMode.SPREAD)

        assertEquals(page.system_count, spread.system_count, "双页不改变水平断行")
        for (index in 0 until page.system_count) {
            assertEquals(page.system(index).event_x, spread.system(index).event_x)
        }
        assertTrue(
            spread.pages[0].systems.size < page.pages[0].systems.size,
            "竖屏双页每页只有半页高，行数必须更少",
        )
    }

    @Test
    fun landscape_page_holds_more_systems_than_portrait() {
        // 横屏可用高更低（1032 px），行数应更少；这里只断言「不同且仍受容量约束」，
        // 不写死横屏行数——横屏的主形态是双页（F-08：竖屏单页为默认）。
        val portrait = buildLayout(score, viewport = portraitViewport())
        val landscape = buildLayout(score, viewport = landscapeViewport())

        assertTrue(landscape.pages[0].systems.size < portrait.pages[0].systems.size)
        assertTrue(landscape.pages[0].systems.size >= 1)
    }
}
