package com.guitarscore.core.layout

import com.guitarscore.contract.Glissando
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RFC-2026-015：印刷滑音/滑奏线用真实排版引擎输出直线 `glissando` 字形（不是弧）。
 * 字形 text 编码 `g:<左端点千分比>:<右端点千分比>`，不产生 tie/slur 弧或 tab 技法标签。
 */
class GlissandoGlyphTest {

    private fun scoreWithGlissando(): com.guitarscore.contract.Score {
        val base = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 60),
                    event("b", 0, onset = 480, midi = 62),
                ),
            ),
        )
        val ids = base.measures[0].voices[0].events.map { it.note_id }
        return base.copy(
            glissandos = listOf(
                Glissando("g1", ids[0], ids[1], direction = "ascending"),
            ),
        )
    }

    @Test
    fun straight_glissando_glyph_uses_line_token_not_arc() {
        val result = buildLayout(scoreWithGlissando())
        val glyphs = result.system(0).glyphs
        val glyph = glyphs.single { it.kind == "glissando" }
        val parts = glyph.text!!.split(":")
        assertEquals("g", parts[0], "直线 token 必须是 g:/u:/d: 里的 g")
        assertEquals(3, parts.size)
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        assertTrue(parts[1].toInt() in 0..1000 && parts[2].toInt() in 0..1000)
        assertTrue(glyphs.none { it.kind == "tie" || it.kind == "slur" }, "不能顺带画出连音弧")
        assertTrue(glyphs.none { it.kind == "tab_technique" }, "不能声明 H/P/sl. 技法字母")
    }

    @Test
    fun glissando_across_three_systems_emits_a_straight_glyph_per_system() {
        val measures = (0 until 3).map { measureIndex ->
            monophonicMeasure(
                measureIndex,
                *(0 until 4).map { eventIndex ->
                    event(
                        "m${measureIndex}e$eventIndex",
                        measureIndex,
                        onset = eventIndex * QUARTER,
                        midi = 60 + eventIndex,
                    )
                }.toTypedArray(),
            )
        }
        val score = scoreOf(measures).copy(
            glissandos = listOf(Glissando("g1", "m0e0", "m2e3", direction = "ascending")),
        )
        val layout = buildLayout(score, viewport = portraitViewport(width = 194.0))
        assertEquals(3, layout.system_count, "窄视口下每个小节一行")
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            assertTrue(system.glyphs.any { it.kind == "glissando" }, "system $index 应有直线 glyph")
            assertTrue(system.glyphs.none { it.kind == "tie" || it.kind == "slur" })
        }
    }
}
