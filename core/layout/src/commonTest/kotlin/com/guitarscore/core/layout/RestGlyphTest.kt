package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6e：休止符时值字形。
 *
 * 覆盖：七种基本时值 → 语义 token；全休止符原点在线 4、三分/八分/十六分等在中线；
 * 休止符不产生符干/符尾/符杠；附点全休止符的点仍在第三间；0 时长退回四分；
 * 标注 NONE 仍发射；规则字段可移动全休止符原点。
 */
class RestGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px

    private fun scoreOfEvents(vararg events: Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun glyphsOf(result: ScoreLayoutResult): List<Glyph> = result.system(0).glyphs

    private fun rest(duration: Long, id: String = "r"): Event =
        event(id, 0, duration = duration, rest = true)

    private fun middleLineY(glyphs: List<Glyph>): Double {
        val lines = glyphs.filter { it.kind == "staff_line" }.sortedBy { it.y }
        assertEquals(5, lines.size, "五线谱 5 条线")
        return lines[2].y + lines[2].height / 2.0
    }

    @Test
    fun every_basic_rest_duration_maps_to_its_semantic_token() {
        val expected = listOf(
            1920L to "whole",
            960L to "half",
            480L to "quarter",
            240L to "eighth",
            120L to "sixteenth",
            60L to "thirty_second",
            30L to "sixty_fourth",
        )
        expected.forEach { (ticks, wire) ->
            val glyphs = glyphsOf(buildLayout(scoreOfEvents(rest(ticks, "r$ticks"))))
            val restGlyph = glyphs.single { it.kind == "rest" }
            assertEquals(wire, restGlyph.text, "$ticks tick 休止符应映射为 $wire")
            assertTrue(glyphs.none { it.kind == "stem" }, "$wire 休止符不能有符干")
            assertTrue(glyphs.none { it.kind == "flag" }, "$wire 休止符不能有符尾")
        }
    }

    @Test
    fun whole_rest_hangs_from_the_fourth_line() {
        val result = buildLayout(scoreOfEvents(rest(1920L)))
        val glyphs = glyphsOf(result)
        val lines = glyphs.filter { it.kind == "staff_line" }.sortedBy { it.y }
        val fourthLine = lines[1].y + lines[1].height / 2.0
        val middle = middleLineY(glyphs)
        val restGlyph = glyphs.single { it.kind == "rest" }
        val center = restGlyph.y + restGlyph.height / 2.0

        // SMuFL 全休止符原点 = staff position 2 = 中线以上 1 space（第四线）。
        assertEquals(middle - space, center, 1e-9)
        assertEquals(fourthLine, center, 1e-9, "全休止符字形原点应落在第四线")
        assertEquals(
            result.eventX(0),
            restGlyph.x + restGlyph.width / 2.0,
            1e-9,
            "休止符中心 = event_x（x 仍只来自事件）",
        )
    }

    @Test
    fun half_rest_and_shorter_rests_keep_their_origin_on_the_middle_line() {
        val expected = mapOf(960L to "half", 480L to "quarter", 240L to "eighth", 120L to "sixteenth")
        expected.forEach { (ticks, wire) ->
            val glyphs = glyphsOf(buildLayout(scoreOfEvents(rest(ticks))))
            val middle = middleLineY(glyphs)
            val restGlyph = glyphs.single { it.kind == "rest" }
            assertEquals(wire, restGlyph.text)
            assertEquals(
                middle,
                restGlyph.y + restGlyph.height / 2.0,
                1e-9,
                "$wire 休止符字形原点在中线（二分休止符坐在三分线上）",
            )
        }
    }

    @Test
    fun dotted_whole_rest_keeps_whole_glyph_and_dot_stays_in_the_third_space() {
        val glyphs = glyphsOf(
            buildLayout(scoreOfEvents(rest(1920L).copy(dots = 1))),
        )
        val middle = middleLineY(glyphs)
        val restGlyph = glyphs.single { it.kind == "rest" }
        val dot = glyphs.single { it.kind == "dot" }
        assertEquals("whole", restGlyph.text)
        assertEquals(middle - space, restGlyph.y + restGlyph.height / 2.0, 1e-9)
        assertEquals(
            middle - space / 2.0,
            dot.y + dot.height / 2.0,
            1e-9,
            "附点全休止符的点在谱表中线上方的间里",
        )
    }

    @Test
    fun zero_duration_rest_falls_back_to_quarter_without_crashing() {
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(rest(0L))))
        val restGlyph = glyphs.single { it.kind == "rest" }
        assertEquals("quarter", restGlyph.text)
        assertTrue(glyphs.none { it.kind == "stem" })
    }

    @Test
    fun full_measure_rest_in_three_four_uses_whole_glyph() {
        val result = buildLayout(
            scoreOf(listOf(monophonicMeasure(0, rest(1440L), duration = 1440L))),
        )
        val glyphs = glyphsOf(result)
        val middle = middleLineY(glyphs)
        val restGlyph = glyphs.single { it.kind == "rest" }
        assertEquals("whole", restGlyph.text, "3/4 全小节休止仍画全休止符，不能误判成二分")
        assertEquals(middle - space, restGlyph.y + restGlyph.height / 2.0, 1e-9)
    }

    @Test
    fun shorter_rest_in_three_four_keeps_its_duration_glyph() {
        val glyphs = glyphsOf(
            buildLayout(
                scoreOf(listOf(monophonicMeasure(0, rest(960L), duration = 1440L))),
            ),
        )
        assertEquals("half", glyphs.single { it.kind == "rest" }.text)
    }

    @Test
    fun rests_below_sixty_fourth_use_their_own_tokens_and_stay_on_the_middle_line() {
        // 128 分及更短需要 TPQ 是 256 的整数倍才能精确表示；这里用 3840
        // （128 分=120、256 分=60、512 分=30、1024 分=15 tick），整小节 225 tick。
        val events = listOf(
            rest(120L, "r128").copy(onset_tick = 0L),
            rest(60L, "r256").copy(onset_tick = 120L),
            rest(30L, "r512").copy(onset_tick = 180L),
            rest(15L, "r1024").copy(onset_tick = 210L),
        )
        val result = buildLayout(
            scoreOf(
                listOf(monophonicMeasure(0, *events.toTypedArray(), duration = 225L)),
                ticksPerQuarter = 3840,
            ),
        )
        val glyphs = glyphsOf(result)
        val rests = glyphs.filter { it.kind == "rest" }.sortedBy { it.x }
        assertEquals(
            listOf(
                "hundred_twenty_eighth",
                "two_hundred_fifty_sixth",
                "five_hundred_twelfth",
                "thousand_twenty_fourth",
            ),
            rests.map { it.text },
        )
        val middle = middleLineY(glyphs)
        rests.forEach { glyph ->
            assertEquals(
                middle,
                glyph.y + glyph.height / 2.0,
                1e-9,
                "${glyph.text} 休止符原点仍在中线",
            )
        }
        assertTrue(glyphs.none { it.kind == "stem" || it.kind == "flag" })
    }

    @Test
    fun whole_rest_origin_is_configurable_through_layout_rules() {
        val shifted = buildLayout(
            scoreOfEvents(rest(1920L)),
            rules = LayoutRules(whole_rest_staff_position_steps = 3),
        )
        val glyphs = glyphsOf(shifted)
        val middle = middleLineY(glyphs)
        val restGlyph = glyphs.single { it.kind == "rest" }
        assertEquals(
            middle - 1.5 * space,
            restGlyph.y + restGlyph.height / 2.0,
            1e-9,
            "steps=3 表示中线以上 1.5 space",
        )
    }

    @Test
    fun annotation_none_still_emits_typed_rest() {
        val glyphs = glyphsOf(
            buildLayout(scoreOfEvents(rest(120L)), annotation = AnnotationLevel.NONE),
        )
        assertEquals("sixteenth", glyphs.single { it.kind == "rest" }.text)
        assertTrue(glyphs.none { it.kind == "stem" })
    }

    @Test
    fun rest_value_helper_rejects_notes_and_null_duration() {
        val note = LayoutEvent(source = event("n", 0), linear_indices = listOf(0), fingering = null)
        val zeroRest = LayoutEvent(source = rest(0L), linear_indices = listOf(0), fingering = null)
        assertNull(Rhythm.restValueOf(note, TPQ))
        assertEquals(NoteValue.QUARTER, Rhythm.restValueOf(zeroRest, TPQ))
        assertEquals(0.0, Rhythm.restOriginAboveMiddleSpaces(NoteValue.HALF, rules), 1e-9)
        assertEquals(1.0, Rhythm.restOriginAboveMiddleSpaces(NoteValue.WHOLE, rules), 1e-9)
    }
}
