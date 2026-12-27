package com.guitarscore.core.layout

import com.guitarscore.contract.ExpressionText
import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** RFC-2026-017: printed expression text becomes a staff-side glyph above the staff. */
class ExpressionTextGlyphTest {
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
    fun expression_text_emits_left_aligned_glyph_above_staff() {
        val text = "慢板 倾诉地 较自由"
        val layout = buildLayout(base().copy(expression_texts = listOf(ExpressionText(0, 0, text))))
        val glyphs = layout.system(0).glyphs
        val glyph = glyphs.single { it.kind == "expression_text" }
        assertEquals(text, glyph.text)
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        val firstColumnX = glyphs.filter { it.kind == "notehead" }.minOf { it.x }
        // measure 0's text anchors at the first column, never at a second/Truth coordinate
        assertTrue(glyph.x >= firstColumnX - 1.0, "text must lie within the measure column span")
        val staffTop = glyphs.filter { it.kind == "staff_line" }.minOf { it.y }
        assertTrue(glyph.y + glyph.height <= staffTop, "expression text must be above the staff")
        assertTrue(glyphs.none { it.kind == "chord_symbol" }, "expression text must not impersonate a harmony")
        assertTrue(glyphs.none { it.kind == "dynamic" }, "expression text is not a dynamic")
    }

    @Test
    fun no_expression_text_keeps_layout_without_expression_glyph() {
        val glyphs = buildLayout(base()).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "expression_text" })
    }
}
