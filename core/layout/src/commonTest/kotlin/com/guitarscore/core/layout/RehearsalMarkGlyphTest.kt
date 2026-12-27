package com.guitarscore.core.layout

import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** RFC-2026-021: a printed section mark 【一】 is a rehearsal_mark glyph above the staff. */
class RehearsalMarkGlyphTest {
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
    fun rehearsal_mark_emits_left_aligned_glyph_above_staff() {
        val layout = buildLayout(base().copy(rehearsal_marks = listOf(RehearsalMark(0, "【一】"))))
        val glyphs = layout.system(0).glyphs
        val glyph = glyphs.single { it.kind == "rehearsal_mark" }
        assertEquals("【一】", glyph.text)
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        val staffTop = glyphs.filter { it.kind == "staff_line" }.minOf { it.y }
        assertTrue(glyph.y + glyph.height <= staffTop, "rehearsal mark must be above the staff")
        assertTrue(glyphs.none { it.kind == "expression_text" })
        assertTrue(glyphs.none { it.kind == "tempo" })
    }

    @Test
    fun no_rehearsal_mark_keeps_layout_without_rehearsal_glyph() {
        val glyphs = buildLayout(base()).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "rehearsal_mark" })
    }

    @Test
    fun rehearsal_mark_does_not_overlap_expression_text_at_the_same_anchor() {
        val score = base().copy(
            expression_texts = listOf(com.guitarscore.contract.ExpressionText(0, 0, "自由地慢起渐快")),
            rehearsal_marks = listOf(RehearsalMark(0, "【一】")),
        )
        val glyphs = buildLayout(score).system(0).glyphs
        val mark = glyphs.single { it.kind == "rehearsal_mark" }
        val text = glyphs.single { it.kind == "expression_text" }
        val overlap = mark.x < text.x + text.width && text.x < mark.x + mark.width &&
            mark.y < text.y + text.height && text.y < mark.y + mark.height
        assertTrue(!overlap, "the ceiling lane stacks them instead of overlapping")
    }
}
