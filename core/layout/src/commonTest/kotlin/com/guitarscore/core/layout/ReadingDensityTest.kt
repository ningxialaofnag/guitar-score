package com.guitarscore.core.layout

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 产品化 R6：整页阅读的排版密度。
 *
 * 参考谱面（forScore / Sheetopia 的同一首 Lágrima）一页铺四行、行间均衡；旧规则把
 * 16 小节挤成 2 行、页脚留下大半张白纸。这里钉死 READING 规则集的两条策略：
 * 一行最多 4 小节；页内剩余高度平均分给相邻行之间，而不是堆在页脚。
 *
 * 默认 [LayoutRules] 仍是旧值（`LayoutPageTest` 的每行 8 小节 / 每页 7 行不动），
 * 旧视觉基线与演奏模式因此完全不受影响。
 */
class ReadingDensityTest {

    @Test
    fun readingRulesCapAtFourMeasuresPerSystem() {
        val layout = buildLayout(simpleScore(16), rules = LayoutRules.READING)

        assertEquals(4, layout.system_count, "16 小节 / 每行最多 4 小节 → 4 行")
        val measures = ArrayList<Int>()
        for (system in layout.pages.flatMap { it.systems }) {
            val count = system.measure_span.to - system.measure_span.from + 1
            assertTrue(count <= 4, "一行 ${system.measure_span.from}..${system.measure_span.to} 超过 4 小节")
            for (measure in system.measure_span.from..system.measure_span.to) measures.add(measure)
        }
        assertEquals((0 until 16).toList(), measures, "16 个小节仍按原顺序各印一次，不能丢也不能重")
    }

    @Test
    fun readingRulesShareSpareHeightBetweenSystemsInsteadOfFooter() {
        val rules = LayoutRules.READING
        val layout = buildLayout(simpleScore(16), rules = rules)
        val page = layout.pages.first()
        assertEquals(4, page.systems.size)
        val systems = page.systems
        // 相邻行的 y_top 间隔必须相等（把页面余量平均分给 3 个行间）。
        val pitches = systems.zipWithNext { a, b -> b.y_top - a.y_top }
        for (pitch in pitches) {
            assertEquals(pitches.first(), pitch, 1e-6, "行间距离应相等：$pitches")
        }
        assertTrue(pitches.first() > 1.0)

        // 首行仍在页顶留白之后，末行底边一直用到页脚留白之前，不再堆在页脚。
        val topGap = systems.first().y_top - rules.page_margin_px
        assertTrue(topGap >= 0.0, "首行不能顶出页边距：$topGap")
        assertTrue(topGap <= rules.system_padding_top_spaces * rules.space_px + 1e-6)

        // 对照：同样「每行 4 小节」但不开启行间均衡时，页脚会多出 100 px 以上。
        val stacked = buildLayout(
            simpleScore(16),
            rules = rules.copy(distribute_system_gaps = false, rules_version = "layout-rules/test-stacked"),
        ).pages.first().systems
        val remainingBottom = IPAD13_PORTRAIT_HEIGHT - systems.last().y_bottom - rules.page_margin_px
        val stackedFooter = IPAD13_PORTRAIT_HEIGHT - stacked.last().y_bottom - rules.page_margin_px
        assertTrue(remainingBottom >= 0.0, "末行超出页面：$remainingBottom")
        assertTrue(
            stackedFooter > remainingBottom + 100.0,
            "行间均衡应明显减少页脚留白：$stackedFooter → $remainingBottom",
        )

        // 但行距不能被撑成大片空档：每行只加「最多 max_extra_system_gap_spaces」的高度。
        val stackedPitch = stacked[1].y_top - stacked[0].y_top
        assertTrue(pitches.first() > stackedPitch, "行间均衡后行距应大于紧堆：${pitches.first()} vs $stackedPitch")
        assertTrue(
            pitches.first() - stackedPitch <= rules.max_extra_system_gap_spaces * rules.space_px + 1e-6,
            "行间加距超过上限：增量 ${pitches.first() - stackedPitch}，上限 ${rules.max_extra_system_gap_spaces * rules.space_px}",
        )
        assertTrue(remainingBottom > rules.space_px, "上限模式下页脚仍应有自然留白，而不是被精确拉到底")

        // 对齐的行要留出 trailing gap：最后一个事件停在收尾小节线左侧 2 space，不被线压字。
        val barRight = IPAD13_PORTRAIT_WIDTH - rules.page_margin_px
        val lastX = systems.last().event_x.last()
        assertEquals(barRight - rules.trailing_barline_spaces * rules.space_px, lastX, 1e-6)
        assertEquals(barRight, systems.first().event_x.last() + rules.trailing_barline_spaces * rules.space_px, 1e-6)
    }

    @Test
    fun readingRulesDoNotChangePerformanceModeOrLegacyDefaults() {
        // 默认规则集必须原样：200 小节 / 8 小节一行 = 25 行（与 LayoutPageTest 的口径一致）。
        val legacy = buildLayout(simpleScore(200))
        assertEquals(25, legacy.system_count)
        assertEquals(LayoutRules.DEFAULT_RULES_VERSION, LayoutRules().rules_version)
        assertTrue(LayoutRules().max_measures_per_system == Int.MAX_VALUE)
        assertTrue(!LayoutRules().distribute_system_gaps)

        // 单个小节的尾巴不硬拉满（justify_last_system 只看 ≥2 小节的行）。
        val tail = buildLayout(simpleScore(5), rules = LayoutRules.READING)
        val tailLast = tail.pages.first().systems.last()
        assertEquals(1, tailLast.measure_span.to - tailLast.measure_span.from + 1)
        assertTrue(
            tailLast.event_x.last() < IPAD13_PORTRAIT_WIDTH - LayoutRules.READING.page_margin_px - 50.0,
            "末尾只有 1 小节时不该硬拉成一整行",
        )

        // PERFORMANCE 的行仍各自一页且顶端同高（行间均衡只在 PAGE 分支）。
        val reading = buildLayout(simpleScore(16), rules = LayoutRules.READING)
        assertEquals(4, reading.system_count)
        val performance = buildLayout(
            simpleScore(16),
            mode = com.guitarscore.contract.LayoutMode.PERFORMANCE,
            rules = LayoutRules.PERFORMANCE,
        )
        for (system in performance.pages.flatMap { it.systems }) {
            assertEquals(system.y_top, performance.pages.first().systems.first().y_top, 1e-6)
        }
    }
}
