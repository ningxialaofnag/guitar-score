package com.guitarscore.core.layout

import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** RFC-2026-020: a printed accent becomes an `articulation` glyph with text "accent". */
class AccentGlyphTest {
    private fun base(): Score = scoreOf(
        listOf(
            monophonicMeasure(
                0,
                event("a", 0, onset = 0, midi = 64).copy(articulations = listOf("accent")),
                event("b", 0, onset = 480, midi = 67),
            ),
        ),
    )

    @Test
    fun accent_emits_an_articulation_glyph_with_positive_box() {
        val glyphs = buildLayout(base()).system(0).glyphs
        val glyph = glyphs.single { it.kind == "articulation" && it.text == "accent" }
        assertTrue(glyph.width > 0.0 && glyph.height > 0.0)
        assertTrue(glyphs.none { it.kind == "articulation" && it.text == "tenuto" })
    }

    @Test
    fun accent_glyph_never_overlaps_a_staff_line() {
        // QA182-P1-01: an E5 sits on the top staff line; the accent box below it
        // used to cross the next staff line.  It must be nudged clear.
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 76).copy(articulations = listOf("accent")),
                ),
            ),
        )
        val glyphs = buildLayout(score).system(0).glyphs
        val accent = glyphs.single { it.kind == "articulation" && it.text == "accent" }
        val staffLines = glyphs.filter { it.kind == "staff_line" }
        val hits = staffLines.filter { line ->
            line.x < accent.x + accent.width && accent.x < line.x + line.width &&
                line.y < accent.y + accent.height && accent.y < line.y + line.height
        }
        assertTrue(hits.isEmpty(), "accent box must not intersect any staff line: $hits")
    }

    @Test
    fun tenuto_and_accent_do_not_overlap_when_both_are_printed() {
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event("a", 0, onset = 0, midi = 64)
                        .copy(articulations = listOf("tenuto", "accent")),
                ),
            ),
        )
        val glyphs = buildLayout(score).system(0).glyphs
        val tenuto = glyphs.single { it.kind == "articulation" && it.text == "tenuto" }
        val accent = glyphs.single { it.kind == "articulation" && it.text == "accent" }
        assertTrue(accent.y >= tenuto.y + tenuto.height, "accent stacks below co-located tenuto")
    }

    @Test
    fun no_accent_means_no_accent_glyph() {
        val glyphs = buildLayout(scoreOf(listOf(monophonicMeasure(0, event("a", 0, onset = 0, midi = 64))))).system(0).glyphs
        assertEquals(0, glyphs.count { it.kind == "articulation" })
    }
}
