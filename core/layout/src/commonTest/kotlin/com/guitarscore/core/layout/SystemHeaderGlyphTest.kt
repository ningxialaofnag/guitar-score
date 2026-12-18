package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 整改 A-2 / R76：每行左侧的六线谱标头「TAB」与行首小节号。
 *
 * 两者都是系统级字形，不占 `event_x`、不参与横向断行；TAB 标头在六线谱左侧，
 * 小节号在谱号左侧、五线谱上方。纯五线谱（NONE）仍保留小节号、隐藏 TAB 标头。
 * 不逐弦写 E B G D A E：那会把特殊定弦误写成标准定弦。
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
    fun each_system_has_a_large_vertical_TAB_header_filling_the_six_string_lines() {
        val layout = buildLayout(score(), viewport = portraitViewport(width = 194.0))
        assertTrue(layout.system_count >= 2, "窄视口应至少两行，才能验证每行都标")
        val labelEm = rules.tab_label_font_height_spaces * space
        val labelInk = labelEm * rules.text_ink_height_ratio
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            val labels = system.glyphs.filter { it.kind == "string_name" }.sortedBy { it.y }
            assertEquals(listOf("T", "A", "B"), labels.map { it.text }, "第 $index 行左侧竖排 TAB：T/A/B，不再逐弦写 E B G D A E")
            val lines = system.glyphs.filter { it.kind == "string_line" }.sortedBy { it.y }
            assertEquals(6, lines.size)
            assertEquals(lines.minOf { it.x }, lines.first().x, 1e-9, "六条弦线共用左起点")
            val leftMargin = lines.minOf { it.x }
            val firstLineCenter = lines.first().let { it.y + it.height / 2.0 }
            val lastLineCenter = lines.last().let { it.y + it.height / 2.0 }
            // 墨迹从首线铺到末线：T 顶=首线、B 底=末线，A 在六弦正中。
            val centers = listOf(
                firstLineCenter + labelInk / 2.0,
                (firstLineCenter + lastLineCenter) / 2.0,
                lastLineCenter - labelInk / 2.0,
            )
            labels.forEachIndexed { i, label ->
                assertEquals(labelEm, label.height, 1e-9, "TAB 大字 em 2.30 space")
                assertEquals(
                    rules.text_char_width_spaces * space *
                        (rules.tab_label_font_height_spaces / rules.text_font_height_spaces),
                    label.width,
                    1e-9,
                )
                assertEquals(centers[i], label.y + label.height / 2.0, 1e-9, "${label.text} 的纵向位置")
                assertEquals(
                    leftMargin + rules.tab_string_name_gap_spaces * space,
                    label.x,
                    1e-9,
                    "TAB 标头在起线内右侧（不是线外左侧）",
                )
            }
            assertTrue(labels[0].y < labels[1].y && labels[1].y < labels[2].y, "T 在上、A 居中、B 在下")
            assertEquals(1, labels.map { it.x }.distinct().size, "三个字母同一竖列，不并排")
            val top = labels.first().let { it.y + (it.height - labelInk) / 2.0 }
            val bottom = labels.last().let { it.y + (it.height + labelInk) / 2.0 }
            assertEquals(firstLineCenter, top, 1e-9, "TAB 墨迹上缘贴首线")
            assertEquals(lastLineCenter, bottom, 1e-9, "TAB 墨迹下缘贴末线")
        }
    }

    @Test
    fun each_system_has_start_barline_and_system_bracket_at_the_left() {
        val layout = buildLayout(score(), viewport = portraitViewport(width = 194.0))
        assertTrue(layout.system_count >= 2)
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            val start = system.glyphs.single { it.kind == "start_barline" }
            val bracket = system.glyphs.single { it.kind == "system_bracket" }
            val staff = system.glyphs.filter { it.kind == "staff_line" }.sortedBy { it.y }
            val strings = system.glyphs.filter { it.kind == "string_line" }.sortedBy { it.y }
            val top = staff.first().let { it.y + it.height / 2.0 }
            val bottom = strings.last().let { it.y + it.height / 2.0 }
            assertEquals(strings.minOf { it.x }, start.x, 1e-9, "起线在谱线左起点")
            assertEquals(top, start.y, 1e-9)
            assertEquals(bottom, start.y + start.height, 1e-9, "起线贯穿五线谱到 TAB 末线")
            assertTrue(bracket.x + bracket.width <= start.x, "粗系统括线在起线前面")
            assertTrue(
                bracket.width > start.width * 2.5,
                "R77 用户校正：左括线必须明显粗于右起线（${bracket.width} vs ${start.width}）",
            )
            assertEquals(rules.system_bracket_thickness_spaces * space, bracket.width, 1e-9)
            assertEquals(rules.barline_thickness_spaces * space, start.width, 1e-9)
            assertEquals(
                rules.system_bracket_gap_spaces * space,
                start.x - (bracket.x + bracket.width),
                1e-9,
            )
            assertEquals(start.y, bracket.y, 1e-9)
            assertEquals(start.height, bracket.height, 1e-9)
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
    fun none_keeps_measure_numbers_but_hides_tab_header() {
        val layout = buildLayout(
            score(),
            viewport = portraitViewport(width = 194.0),
            annotation = AnnotationLevel.NONE,
        )
        val system = layout.system(0)
        assertTrue(system.glyphs.none { it.kind == "string_name" }, "纯五线谱不画六线谱 TAB 标头")
        assertTrue(system.glyphs.any { it.kind == "measure_number" }, "纯五线谱仍标小节号")
    }
}
