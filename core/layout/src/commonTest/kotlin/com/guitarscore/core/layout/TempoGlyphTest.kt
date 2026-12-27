package com.guitarscore.core.layout

import com.guitarscore.contract.ExpressionText
import com.guitarscore.contract.Score
import com.guitarscore.contract.TempoMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** RFC-2026-018: a printed metronome tempo becomes a staff-side glyph above the staff. */
class TempoGlyphTest {
    private fun base(): Score = scoreOf(
        listOf(
            monophonicMeasure(
                0,
                event("a", 0, onset = 0, midi = 64),
                event("b", 0, onset = 480, midi = 67),
            ),
        ),
    )

    @Test
    fun tempo_emits_left_aligned_glyph_above_staff() {
        val layout = buildLayout(base().copy(tempo_map = listOf(TempoMark(0, 0, 60.0, "Moderate"))))
        val glyphs = layout.system(0).glyphs
        val glyph = glyphs.single { it.kind == "tempo" }
        assertEquals("Moderate ♩ = 60", glyph.text)
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        val firstColumnX = glyphs.filter { it.kind == "notehead" }.minOf { it.x }
        assertTrue(glyph.x >= firstColumnX - 1.0, "tempo must lie within the measure column span")
        val staffTop = glyphs.filter { it.kind == "staff_line" }.minOf { it.y }
        assertTrue(glyph.y + glyph.height <= staffTop, "tempo must be above the staff")
        assertTrue(glyphs.none { it.kind == "expression_text" }, "tempo must not impersonate expression text")
        assertTrue(glyphs.none { it.kind == "chord_symbol" }, "tempo must not impersonate a harmony")
    }

    @Test
    fun tempo_without_qualifier_uses_plain_metronome_text() {
        val layout = buildLayout(base().copy(tempo_map = listOf(TempoMark(0, 0, 80.0, null))))
        assertEquals("♩ = 80", layout.system(0).glyphs.single { it.kind == "tempo" }.text)
    }

    @Test
    fun tempo_stacks_above_expression_text_at_the_same_column() {
        val layout = buildLayout(
            base().copy(
                tempo_map = listOf(TempoMark(0, 0, 60.0, null)),
                expression_texts = listOf(ExpressionText(0, 0, "自由地慢起渐快")),
            ),
        )
        val glyphs = layout.system(0).glyphs
        val tempo = glyphs.single { it.kind == "tempo" }
        val expression = glyphs.single { it.kind == "expression_text" }
        assertTrue(tempo.y + tempo.height <= expression.y, "printed tempo sits above expression text")
    }

    @Test
    fun no_tempo_keeps_layout_without_tempo_glyph() {
        val glyphs = buildLayout(base()).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "tempo" })
    }
}
