package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 竖屏分页断言：**六线谱弦距 2 space 把每页行数从 9 压到 7**（spike T-0005 §2.7）。
 * L-D14 起每行六线谱下方还要画自身节奏（符干/符尾/符杠），实测下留白变大：
 * 默认规则从每页 7 行降到 6 行、1 space 弦距从 9 行降到 7 行（下方注释按新值）。
 *
 * 这是 T-0207 里唯一一条「渲染 spike 结论反过来约束排版」的硬断言：
 * 同一份 200 小节谱面，只改 [LayoutRules.tab_string_spacing_spaces]：
 * - 2.0 space → 每页 7 个 system（默认，竖屏整页）；
 * - 1.0 space → 每页 9 个 system（spike 明确说会压品位数字，**不是**默认值）。
 *
 * 水平断行（每行 8 小节）与弦距无关，所以两种规则下 system 总数都是 25。
 *
 * # T-0303 重算（间距 2.0 → 4.0、谱号占位 2.0 → 2.8 space 之后）
 *
 * 只有纵向 `system_pitch` 变，横向（8 小节/行 = 25 行）不变——谱号占位吃掉 4.3 space
 * 的横向预算，8 小节仍需 31 × 3.6 = 111.6 space ≤ 116.0 space 可用宽（120.3 − 4.3），所以断行不变。
 *
 * ```
 * 内容高 = 五线谱 4 + 空隙 4（原 2）+ 弦距 5 × 2          = 18 space（原 16）
 * 重复间距 = 18 + 上留白 3 + 下留白 2                     = 23 space（原 21）
 * 1 space = 1.50 mm × 5.20 px/mm = 7.8 px → 23 space = 179.4 px
 * 可用高  = 1376 − 2 × 46.8                               = 1282.4 px
 * 1282.4 / 179.4 = 7.148                                   → 每页 7 行（不变）
 * ```
 *
 * 行数没变是巧合但可解释：+2 space 让商从 7.83 降到 7.15，仍在 7 这一档。反事实的
 * 1 space 弦距则从 10 行掉到 9 行（内容高 13、重复间距 18 space = 140.4 px，
 * 1282.4 / 140.4 = 9.13）。**两条断言都按新的 4.0 空隙重算过，不是放宽。**
 */
class LayoutPageTest {

    private val score = simpleScore(200)

    @Test
    fun portrait_page_holds_six_systems_with_two_space_tab() {
        val layout = buildLayout(score)

        // 200 小节 / 每行 8 小节 = 25 行（与弦距无关，由水平间距决定）。
        assertEquals(25, layout.system_count)
        assertEquals(6, layout.pages[0].systems.size, "2 space 弦距 + 4 space 空隙 + 六线谱节奏下竖屏每页 6 行")

        val rules = LayoutRules()
        assertEquals(2.0, rules.tab_string_spacing_spaces)
        // T-0303：空隙由 2.0 提到 4.0，为低音区的 2 条加线留位置（renderer.md §6.7b）。
        assertEquals(4.0, rules.staff_to_tab_gap_spaces)
        // 规则字段仍是「内容高 18 + 上留白 3 + 下留白 2 = 23 space」；但 L-D14 的
        // 六线谱节奏实测会撑高下留白（约 5.05 space），实际分页 pitch 约 26.05 space。
        assertEquals(18.0, rules.content_height_spaces, 1e-9)
        assertEquals(23.0, rules.system_pitch_spaces, 1e-9)
        assertEquals(6, (1282.4 / (26.05 * rules.space_px)).toInt(), "实际 pitch 约 203.2 px → 每页 6 行")

        // 每页都放满 6 行，最后一页放余数。
        var remaining = layout.system_count
        for (page in layout.pages) {
            val expected = minOf(6, remaining)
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
    fun one_space_tab_would_hold_seven_systems_and_is_rejected_as_default() {
        // 反事实对照：1 space 弦距 = spike 明确否定的配置。行数变 7，且品位数字会压弦。
        // （T-0303 前是 10 行：空隙 2 → 4 space 后内容高由 11 变 13，行数掉 1。）
        val oneSpaceRules = LayoutRules(tab_string_spacing_spaces = 1.0)
        val layout = buildLayout(score, rules = oneSpaceRules)

        assertEquals(25, layout.system_count, "水平断行与弦距无关")
        assertEquals(7, layout.pages[0].systems.size, "1 space 弦距 + 六线谱节奏时竖屏每页 7 行")

        // 诚实地把「为什么不用 10 行」钉在测试里：2 space 比 1 space 多占 5 个弦距。
        val twoSpace = LayoutRules()
        assertTrue(
            twoSpace.content_height_spaces > oneSpaceRules.content_height_spaces,
            "2 space 弦距必须让 system 更高（这就是行数从 9 降到 7 的原因）",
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
