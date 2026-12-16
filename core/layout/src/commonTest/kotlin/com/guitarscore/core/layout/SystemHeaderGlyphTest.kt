package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 整改 A-2：每行左侧的六线谱弦名（e B G D A E）与行首小节号。
 *
 * 两者都是系统级字形，不占 `event_x`、不参与横向断行；弦名在六线谱左侧，
 * 小节号在谱号左侧、五线谱上方。纯五线谱（NONE）仍保留小节号、隐藏弦名。
 */
class SystemHeaderGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px

    private fun score(measureCount: Int = 3): com.guitarscore.contract.Score =
        scoreOf(
            (0 until measureCount).map { measureIndex ->
                monophonicMeasure(
                    measureIndex,
                    *Array(4) { eventIndex ->
                        event(
                            "m${measureIndex}e$eventIndex",
                            measureIndex,
                            onset = eventIndex * QUARTER,
                            midi = 64,
                            stringId = 2,
                            fret = 0,
                        )
                    },
                )
            },
        )

    @Test
    fun each_system_has_six_string_names_left_of_the_tab_lines() {
        val layout = buildLayout(score(), viewport = portraitViewport(width = 194.0))
        assertTrue(layout.system_count >= 2, "窄视口应至少两行，才能验证每行都标")
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            val names = system.glyphs.filter { it.kind == "string_name" }
            assertEquals(listOf("e", "B", "G", "D", "A", "E"), names.map { it.text }, "第 $index 行弦名")
            val lines = system.glyphs.filter { it.kind == "string_line" }.sortedBy { it.y }
            assertEquals(6, lines.size)
            assertEquals(lines.minOf { it.x }, lines.first().x, 1e-9, "六条弦线共用左起点")
            val leftMargin = lines.minOf { it.x }
            names.zip(lines).forEach { (name, line) ->
                assertEquals(
                    line.y + line.height / 2.0,
                    name.y + name.height / 2.0,
                    1e-9,
                    "${name.text} 弦名中心必须对准对应弦线",
                )
                assertEquals(
                    leftMargin - rules.tab_string_name_gap_spaces * space,
                    name.x + name.width,
                    1e-9,
                    "弦名右对齐在弦线左端左侧",
                )
            }
        }
    }

    @Test
    fun each_system_has_one_measure_number_above_the_staff_left_of_the_clef() {
        val layout = buildLayout(score(), viewport = portraitViewport(width = 194.0))
        assertTrue(layout.system_count >= 2)
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            val number = system.glyphs.single { it.kind == "measure_number" }
            assertEquals((system.measure_span.from + 1).toString(), number.text, "第 $index 行小节号")
            val clef = system.glyphs.single { it.kind == "clef" }
            assertTrue(
                number.x + number.width <= clef.x + 1e-9,
                "小节号必须在谱号左侧（第 $index 行）",
            )
            val staffTop = system.glyphs
                .filter { it.kind == "staff_line" }
                .minOf { it.y + it.height / 2.0 }
            assertTrue(
                number.y + number.height <= staffTop - rules.measure_number_top_gap_spaces * space + 1e-9,
                "小节号必须在五线谱首线上方（第 $index 行）",
            )
        }
    }

    @Test
    fun none_keeps_measure_numbers_but_hides_tab_string_names() {
        val layout = buildLayout(
            score(),
            viewport = portraitViewport(width = 194.0),
            annotation = AnnotationLevel.NONE,
        )
        val system = layout.system(0)
        assertTrue(system.glyphs.none { it.kind == "string_name" }, "纯五线谱不画六线谱弦名")
        assertTrue(system.glyphs.any { it.kind == "measure_number" }, "纯五线谱仍标小节号")
    }
}
