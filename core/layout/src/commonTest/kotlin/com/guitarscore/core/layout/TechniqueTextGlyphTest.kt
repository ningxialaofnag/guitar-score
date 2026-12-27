package com.guitarscore.core.layout

import com.guitarscore.contract.Score
import com.guitarscore.contract.TechniqueText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** RFC-2026-023: a printed P.M. becomes a text + dashed line + end-tick glyph. */
class TechniqueTextGlyphTest {
    private fun base(): Score = scoreOf(
        listOf(
            monophonicMeasure(
                0,
                event("a", 0, onset = 0, midi = 64),
                event("b", 0, onset = 480, midi = 67),
            ),
        ),
    )

    private fun overlaps(a: com.guitarscore.contract.Glyph, b: com.guitarscore.contract.Glyph): Boolean =
        a.x < b.x + b.width && b.x < a.x + a.width &&
            a.y < b.y + b.height && b.y < a.y + a.height

    @Test
    fun technique_text_emits_one_glyph_between_staff_and_tab_without_overlap() {
        val layout = buildLayout(
            base().copy(
                technique_texts = listOf(
                    TechniqueText("technique-text-1", "P.M.", 0, 0, 0, 480),
                ),
            ),
        )
        val glyphs = layout.system(0).glyphs
        val glyph = glyphs.single { it.kind == "technique_text" }
        assertEquals("P.M.", glyph.text)
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        val staffBottom = glyphs.filter { it.kind == "staff_line" }.maxOf { it.y + it.height }
        val tabTop = glyphs.filter { it.kind == "string_line" }.minOf { it.y }
        assertTrue(glyph.y >= staffBottom - 0.01, "technique text sits below the staff")
        assertTrue(glyph.y + glyph.height <= tabTop + 0.01, "technique text stays above the TAB")
        assertTrue(
            glyphs.none { it !== glyph && overlaps(glyph, it) },
            "the technique text box must not overlap any other glyph",
        )
    }

    @Test
    fun technique_text_crossing_a_layout_system_boundary_is_emitted_in_both_slices() {
        val two = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("m0e0", 0, onset = 0, midi = 64),
                    event("m0e1", 0, onset = 480, midi = 64),
                    event("m0e2", 0, onset = 960, midi = 64),
                    event("m0e3", 0, onset = 1440, midi = 64),
                ),
                monophonicMeasure(
                    1,
                    event("m1e0", 1, onset = 0, midi = 64),
                    event("m1e1", 1, onset = 480, midi = 64),
                    event("m1e2", 1, onset = 960, midi = 64),
                    event("m1e3", 1, onset = 1440, midi = 64),
                ),
            ),
        ).copy(technique_texts = listOf(TechniqueText("technique-cross", "P.M.", 0, 480, 1, 480)))
        val layout = buildLayout(two, viewport = portraitViewport(width = 194.0))
        assertEquals(2, layout.system_count, "narrow viewport breaks at the barline")
        val first = layout.system(0).glyphs.filter { it.kind == "technique_text" }
        val second = layout.system(1).glyphs.filter { it.kind == "technique_text" }
        assertEquals(1, first.size, "first slice gets the text and the left dashes")
        assertEquals(1, second.size, "second slice gets the continuation dashes and end tick")
        assertEquals("P.M.", first.single().text)
        assertEquals("", second.single().text, "the text label is printed only where the span starts")
        assertTrue(first.single().width > 0.0 && second.single().width > 0.0)
    }

    @Test
    fun no_technique_text_keeps_layout_without_a_technique_glyph() {
        val glyphs = buildLayout(base()).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "technique_text" })
    }

    @Test
    fun technique_span_over_two_measures_uses_both_measures() {
        val two = scoreOf(
            listOf(
                monophonicMeasure(0, event("a", 0, onset = 0, midi = 64), event("b", 0, onset = 480, midi = 67)),
                monophonicMeasure(1, event("c", 1, onset = 0, midi = 69), event("d", 1, onset = 480, midi = 71)),
            ),
        )
        val glyph = buildLayout(
            two.copy(technique_texts = listOf(TechniqueText("technique-2", "P.M.", 0, 480, 1, 0))),
        ).system(0).glyphs.single { it.kind == "technique_text" }
        assertTrue(glyph.width > 0.0)
    }
}
