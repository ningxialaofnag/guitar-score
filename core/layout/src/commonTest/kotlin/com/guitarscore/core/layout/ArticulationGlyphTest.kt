package com.guitarscore.core.layout

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RFC-2026-016：印刷 tenuto 复用冻结的 Event.articulations，由真实排版引擎
 * 发射一个 `articulation` 字形（不是弧、不是 TAB 技法字母）。x 仍只由 event_x
 * 派生；字形位于对应符头正下方并参与五线谱侧纵向测量。
 */
class ArticulationGlyphTest {
    private fun scoreWithTenuto(): com.guitarscore.contract.Score {
        val base = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 57),
                    event("b", 0, onset = 480, midi = 62),
                ),
            ),
        )
        return base.copy(
            measures = base.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.note_id == "a") event.copy(articulations = listOf("tenuto")) else event
                    })
                })
            },
        )
    }

    @Test
    fun tenuto_emits_one_articulation_glyph_centred_under_its_notehead() {
        val layout = buildLayout(scoreWithTenuto())
        val glyphs = layout.system(0).glyphs
        val tenuto = glyphs.single { it.kind == "articulation" }
        assertEquals("tenuto", tenuto.text)
        assertTrue(tenuto.width > 0.0 && tenuto.height > 0.0)
        val head = glyphs.filter { it.kind == "notehead" }.minByOrNull {
            abs((it.x + it.width / 2.0) - (tenuto.x + tenuto.width / 2.0))
        }!!
        assertEquals(
            head.x + head.width / 2.0,
            tenuto.x + tenuto.width / 2.0,
            1e-6,
            "tenuto 中心必须与对应符头中心一致（同一 event_x 派生，不是新坐标）",
        )
        assertTrue(
            tenuto.y >= head.y + head.height,
            "tenuto 字形必须整体位于符头下方",
        )
        assertTrue(
            tenuto.y - (head.y + head.height) >= 0.20 * LayoutRules().space_px,
            "tenuto 与符头之间必须留有间隙",
        )
        assertTrue(glyphs.none { it.kind == "tie" || it.kind == "slur" }, "tenuto 不能变成连音/延音弧")
        assertTrue(glyphs.none { it.kind == "tab_technique" }, "tenuto 不能声明 TAB 技法字母")
    }

    @Test
    fun no_articulation_means_no_articulation_glyph() {
        val base = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 57),
                    event("b", 0, onset = 480, midi = 62),
                ),
            ),
        )
        val glyphs = buildLayout(base).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "articulation" })
    }

    @Test
    fun tab_only_view_does_not_draw_staff_articulation() {
        val glyphs = buildLayout(
            scoreWithTenuto(),
            annotation = AnnotationLevel.TAB_ONLY,
        ).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "articulation" })
    }
}
