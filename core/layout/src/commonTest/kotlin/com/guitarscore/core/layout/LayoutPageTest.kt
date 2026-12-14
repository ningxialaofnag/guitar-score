package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 竖屏分页断言：**六线谱弦距 2 space 直接把每页行数从 10 压到 7**（spike T-0005 §2.7）。
 *
 * 这是 T-0207 里唯一一条「渲染 spike 结论反过来约束排版」的硬断言：
 * 同一份 200 小节谱面，只改 [LayoutRules.tab_string_spacing_spaces]：
 * - 2.0 space → 每页 7 个 system（默认，竖屏整页）；
 * - 1.0 space → 每页 10 个 system（spike 明确说会压品位数字，**不是**默认值）。
 *
 * 水平断行（每行 8 小节）与弦距无关，所以两种规则下 system 总数都是 25。
 */
class LayoutPageTest {

    private val score = simpleScore(200)

    @Test
    fun portrait_page_holds_seven_systems_with_two_space_tab() {
        val layout = buildLayout(score)

        // 200 小节 / 每行 8 小节 = 25 行（与弦距无关，由水平间距决定）。
        assertEquals(25, layout.system_count)
        assertEquals(7, layout.pages[0].systems.size, "2 space 弦距下竖屏每页 7 行")

        val rules = LayoutRules()
        assertEquals(2.0, rules.tab_string_spacing_spaces)

        // 每页都放满 7 行，最后一页放余数。
        var remaining = layout.system_count
        for (page in layout.pages) {
            val expected = minOf(7, remaining)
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
    fun one_space_tab_would_hold_ten_systems_and_is_rejected_as_default() {
        // 反事实对照：1 space 弦距 = spike 明确否定的配置。行数变 10，且品位数字会压弦。
        val oneSpaceRules = LayoutRules(tab_string_spacing_spaces = 1.0)
        val layout = buildLayout(score, rules = oneSpaceRules)

        assertEquals(25, layout.system_count, "水平断行与弦距无关")
        assertEquals(10, layout.pages[0].systems.size, "1 space 弦距时竖屏每页 10 行")

        // 诚实地把「为什么不用 10 行」钉在测试里：2 space 比 1 space 多占 5 个弦距。
        val twoSpace = LayoutRules()
        assertTrue(
            twoSpace.content_height_spaces > oneSpaceRules.content_height_spaces,
            "2 space 弦距必须让 system 更高（这就是行数从 10 降到 7 的原因）",
        )
        assertEquals(
            5.0,
            twoSpace.content_height_spaces - oneSpaceRules.content_height_spaces,
            1e-9,
        )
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
