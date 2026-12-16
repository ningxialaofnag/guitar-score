package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D14 六线谱自身节奏：符干/符尾/符杠挂在六线谱下方，与五线谱共用同一批节奏组。
 *
 * 这是用户给出的参考图（六线谱自己也能读节奏）的排版落点；左右手指法改到中间带由
 * `VerticalZonesTest` 覆盖，这里只钉住「节奏在 TAB 下方、x 仍来自 event_x、成杠组
 * 不在逐音路径重复发符尾」。
 */
class TabRhythmGlyphTest {

    private val rules = LayoutRules()

    private fun glyphsOf(layout: ScoreLayoutResult, kind: String): List<Glyph> =
        layout.system(0).glyphs.filter { it.kind == kind }

    private fun sixthStringY(system: com.guitarscore.contract.SystemLayout): Double =
        system.glyphs.filter { it.kind == "string_line" }.maxOf { it.y + it.height / 2.0 }

    @Test
    fun unbeamed_eighth_gets_tab_stem_and_down_flag_below_the_tab() {
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("e0", 0, onset = 0, duration = 240L, midi = 64, stringId = 2, fret = 5),
                ),
            ),
        )
        val layout = buildLayout(score)
        val system = layout.system(0)
        val tabStem = glyphsOf(layout, "tab_stem").single()
        val tabFlag = glyphsOf(layout, "tab_flag").single()
        val sixth = sixthStringY(system)

        assertEquals("eighth_down", tabFlag.text, "TAB 符尾也向下（挂在六线谱下方）")
        assertEquals(layout.eventX(0), tabStem.x + tabStem.width / 2.0, 1e-9, "TAB 符干中心仍 = event_x")
        assertTrue(tabStem.y >= sixth - 1e-9, "TAB 符干必须从六线谱末弦下方开始")
        assertTrue(tabFlag.y >= sixth - 1e-9, "TAB 符尾不得回到六线谱内")
        assertEquals(1, glyphsOf(layout, "stem").size, "五线谱仍有一根符干")
        assertEquals(1, glyphsOf(layout, "tab_stem").size, "六线谱有一根对应的符干")
    }

    @Test
    fun beamed_eighths_get_tab_stems_and_beams_without_tab_flags() {
        val events = (0 until 8).map { index ->
            event(
                "e$index", 0,
                onset = index * 240L,
                duration = 240L,
                midi = 60 + index,
                stringId = 1 + (index % 6),
                fret = index,
            ).copy(beam_group_id = "b")
        }
        val layout = buildLayout(scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray()))))
        val system = layout.system(0)
        val tabStems = glyphsOf(layout, "tab_stem")
        val tabBeams = glyphsOf(layout, "tab_beam")
        val sixth = sixthStringY(system)

        assertEquals(8, tabStems.size, "8 个八分各有一根 TAB 符干")
        assertTrue(tabBeams.isNotEmpty(), "成杠组必须在六线谱下方画出符杠")
        assertEquals(0, glyphsOf(layout, "tab_flag").size, "成杠的音不再逐个画 TAB 符尾")
        for (index in 0 until 8) {
            assertEquals(
                layout.eventX(index),
                tabStems[index].x + tabStems[index].width / 2.0,
                1e-9,
                "第 $index 个 TAB 符干中心 = event_x",
            )
        }
        assertTrue(tabBeams.all { it.y >= sixth - 1e-9 }, "TAB 符杠必须在六线谱下方")
        assertTrue(tabStems.all { it.y >= sixth - 1e-9 }, "TAB 符干必须在六线谱下方")
    }
}
