package com.guitarscore.core.layout

import com.guitarscore.contract.Hairpin
import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** RFC-2026-019: a printed hairpin becomes a wedge glyph below the staff. */
class HairpinGlyphTest {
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
    fun crescendo_emits_one_hairpin_glyph_spanning_the_measure_columns() {
        val layout = buildLayout(
            base().copy(hairpins = listOf(Hairpin("hairpin-1", "crescendo", 0, 0, 0, 480))),
        )
        val glyphs = layout.system(0).glyphs
        val glyph = glyphs.single { it.kind == "hairpin" }
        assertEquals("crescendo", glyph.text)
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        val staffBottom = glyphs.filter { it.kind == "staff_line" }.maxOf { it.y + it.height }
        assertTrue(glyph.y >= staffBottom, "hairpin sits below the staff")
        val centers = glyphs.filter { it.kind == "notehead" }
            .map { it.x + it.width / 2.0 }.sorted()
        assertTrue(glyph.x <= centers.first() + 0.5, "hairpin starts at the first note column")
        assertTrue(glyph.x + glyph.width >= centers.last() - 0.5, "hairpin ends at the last note column")
        assertTrue(glyphs.none { it.kind == "tempo" || it.kind == "expression_text" })
    }

    @Test
    fun diminuendo_kind_is_carried_by_the_glyph_text() {
        val glyphs = buildLayout(
            base().copy(hairpins = listOf(Hairpin("hairpin-2", "diminuendo", 0, 0, 0, 480))),
        ).system(0).glyphs
        assertEquals("diminuendo", glyphs.single { it.kind == "hairpin" }.text)
    }

    @Test
    fun hairpin_crossing_a_layout_system_boundary_is_emitted_in_both_slices() {
        // QA181-P1-01: the default reader re-breaks measures into its own
        // systems; a hairpin printed inside one source line can cross that
        // boundary and must still be drawn (as one clipped piece per slice).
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
        ).copy(hairpins = listOf(Hairpin("hairpin-cross", "crescendo", 0, 480, 1, 480)))
        // The same narrow viewport that forces a break at the barline in
        // LayoutLineBreakTest (one measure per system).
        val layout = buildLayout(two, viewport = portraitViewport(width = 194.0))
        assertEquals(2, layout.system_count, "narrow viewport breaks at the barline")
        val first = layout.system(0).glyphs.filter { it.kind == "hairpin" }
        val second = layout.system(1).glyphs.filter { it.kind == "hairpin" }
        assertEquals(1, first.size, "first slice gets the clipped left piece")
        assertEquals(1, second.size, "second slice gets the clipped right piece")
        assertTrue(first.single().width > 0.0 && second.single().width > 0.0)
        assertEquals("crescendo", first.single().text)
        assertEquals("crescendo", second.single().text)
        assertTrue(first.single().x >= 0.0)
        assertTrue(second.single().x + second.single().width > second.single().x)
    }

    @Test
    fun no_hairpin_keeps_layout_without_a_hairpin_glyph() {
        val glyphs = buildLayout(base()).system(0).glyphs
        assertTrue(glyphs.none { it.kind == "hairpin" })
    }

    @Test
    fun hairpin_spanning_two_measures_in_one_system_uses_both_measures() {
        val two = scoreOf(
            listOf(
                monophonicMeasure(0, event("a", 0, onset = 0, midi = 64), event("b", 0, onset = 480, midi = 67)),
                monophonicMeasure(1, event("c", 1, onset = 0, midi = 69), event("d", 1, onset = 480, midi = 71)),
            ),
        )
        val layout = buildLayout(two.copy(hairpins = listOf(Hairpin("hairpin-3", "crescendo", 0, 480, 1, 0))))
        val glyph = layout.system(0).glyphs.single { it.kind == "hairpin" }
        assertTrue(glyph.width > 0.0)
    }
}
