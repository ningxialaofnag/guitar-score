package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L-D6l：契约 1.2.0 的 `Event.grace_type` / `Event.grace_slash` 进入排版。
 *
 * 覆盖：装饰音符尾按 `<type>` 画（1..8 层，缩放 0.75）、quarter 及更长无符尾、未知
 * 类型不猜；`grace_slash=false` 不画斜杠而 true/null 仍画；装饰音附点按同一比例缩小；
 * 宽度模型同步计入符尾/附点/斜杠，旧数据（null）保持 L-D6g 行为。
 */
class GraceTypeGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val scale = rules.grace_note_scale

    private fun scoreOfEvents(vararg events: Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun glyphsOf(result: ScoreLayoutResult): List<Glyph> = result.system(0).glyphs

    private fun columnOf(vararg events: Event): LayoutColumn {
        val layoutEvents = events.mapIndexed { index, event ->
            LayoutEvent(source = event, linear_indices = listOf(index), fingering = null)
        }
        return LayoutColumn(
            events = layoutEvents,
            is_measure_start = true,
            absolute_onset_tick = 0L,
        )
    }

    private fun graceGlyphs(score: ScoreLayoutResult): List<Glyph> =
        glyphsOf(score).filter { it.event_linear_index == 0 }

    @Test
    fun legacy_grace_without_type_has_no_flag_and_still_has_a_slash() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 60)
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val result = buildLayout(scoreOfEvents(grace, main))
        val glyphs = glyphsOf(result)

        assertTrue(graceGlyphs(result).none { it.kind == "flag" })
        assertEquals(1, glyphs.count { it.kind == "grace_slash" }, "null 是旧数据：沿用 L-D6g 画斜杠")
        assertEquals(2, glyphs.count { it.kind == "stem" })
    }

    @Test
    fun eighth_grace_emits_one_scaled_flag_at_the_stem_tip() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 62).copy(grace_type = "eighth")
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val result = buildLayout(scoreOfEvents(grace, main))
        val glyphs = glyphsOf(result)
        val stem = glyphs.single { it.kind == "stem" && it.event_linear_index == 0 }
        val flag = glyphs.single { it.kind == "flag" }

        assertEquals("grace:750:eighth_up", flag.text, "缩放前缀 + 语义 token 交给渲染层")
        assertEquals(rules.flag_width_spaces * scale * space, flag.width, 1e-9)
        assertEquals(rules.flag_height_spaces * scale * space, flag.height, 1e-9)
        assertEquals(stem.x + stem.width, flag.x, 1e-9, "符尾从符干右缘伸出")
        assertEquals(stem.y, flag.y, 1e-9, "上符干符尾从杆端（符干顶）向下画")
        assertEquals(1, glyphs.count { it.kind == "grace_slash" }, "grace_slash=null 仍画斜杠")
    }

    @Test
    fun down_stem_grace_flag_hangs_from_the_bottom_tip() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 76).copy(
            grace_type = "16th",
            stem_direction = StemDirection.DOWN,
            grace_slash = true,
        )
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace, main)))
        val stem = glyphs.single { it.kind == "stem" && it.event_linear_index == 0 }
        val flag = glyphs.single { it.kind == "flag" }
        val flagHeight = rules.flag_height_spaces * scale * space

        assertEquals("grace:750:sixteenth_down", flag.text)
        assertEquals(stem.x + stem.width, flag.x, 1e-9)
        assertEquals(stem.y + stem.height - flagHeight, flag.y, 1e-9, "下符干符尾底对齐杆端")
    }

    @Test
    fun every_flagged_musicxml_type_emits_its_own_token() {
        val expected = listOf(
            "eighth" to "eighth",
            "16th" to "sixteenth",
            "32nd" to "thirty_second",
            "64th" to "sixty_fourth",
            "128th" to "hundred_twenty_eighth",
            "256th" to "two_hundred_fifty_sixth",
            "512th" to "five_hundred_twelfth",
            "1024th" to "thousand_twenty_fourth",
        )
        for ((type, wire) in expected) {
            val grace = event("g", 0, onset = 0, grace = true, midi = 62).copy(grace_type = type)
            val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
            val flags = glyphsOf(buildLayout(scoreOfEvents(grace, main))).filter { it.kind == "flag" }
            assertEquals(1, flags.size, "$type 应只有一个符尾字形（多层由 SMuFL 单字形承担）")
            assertEquals("grace:750:${wire}_up", flags.single().text, "$type 的 token")
        }
    }

    @Test
    fun long_grace_types_have_a_stem_but_no_flag() {
        for (type in listOf("quarter", "half", "whole", "breve", "long", "maxima")) {
            val grace = event("g", 0, onset = 0, grace = true, midi = 62).copy(grace_type = type)
            val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
            val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace, main)))
            assertTrue(
                glyphs.none { it.kind == "flag" && it.event_linear_index == 0 },
                "$type 没有符尾",
            )
            assertTrue(
                glyphs.any { it.kind == "stem" && it.event_linear_index == 0 },
                "$type 仍保留 L-D6g 的符干（小符头形状本批不改）",
            )
        }
    }

    @Test
    fun unknown_grace_type_does_not_guess_a_flag() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 62).copy(grace_type = "quadruple")
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace, main)))
        assertTrue(glyphs.none { it.kind == "flag" && it.event_linear_index == 0 })
        assertTrue(glyphs.any { it.kind == "stem" && it.event_linear_index == 0 })
    }

    @Test
    fun grace_slash_false_omits_the_slash_and_true_or_null_keeps_it() {
        fun layoutWithSlash(value: Boolean?): List<Glyph> {
            val grace = event("g", 0, onset = 0, grace = true, midi = 62).copy(
                grace_type = "quarter",
                grace_slash = value,
            )
            val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
            return glyphsOf(buildLayout(scoreOfEvents(grace, main)))
        }
        assertEquals(0, layoutWithSlash(false).count { it.kind == "grace_slash" }, "显式 false 不画斜杠")
        assertEquals(1, layoutWithSlash(true).count { it.kind == "grace_slash" })
        assertEquals(1, layoutWithSlash(null).count { it.kind == "grace_slash" }, "null 保留旧行为")
    }

    @Test
    fun slash_false_narrows_the_grace_column_envelope() {
        val model = MinWidthModel(rules)
        fun metrics(slash: Boolean?) = model.metrics(
            columnOf(
                event("g", 0, onset = 0, grace = true, midi = 62).copy(
                    grace_type = "quarter",
                    grace_slash = slash,
                ),
            ),
        )
        val slashed = metrics(true)
        val plain = metrics(false)
        assertEquals(rules.grace_slash_width_spaces, slashed.minWidthSpaces, 1e-9)
        assertEquals(rules.grace_notehead_width_spaces, plain.minWidthSpaces, 1e-9)
        assertEquals(rules.grace_slash_width_spaces / 2.0, slashed.extents.rightSpaces, 1e-9)
        assertEquals(rules.grace_notehead_width_spaces / 2.0, plain.extents.rightSpaces, 1e-9)
        assertEquals(rules.grace_notehead_width_spaces / 2.0, plain.extents.leftSpaces, 1e-9)
    }

    @Test
    fun grace_widths_include_scaled_flags_and_dots() {
        val model = MinWidthModel(rules)
        val flagged = model.metrics(
            columnOf(
                event("g", 0, onset = 0, grace = true, midi = 62).copy(
                    grace_type = "eighth",
                    grace_slash = false,
                ),
            ),
        )
        val flagWidth = rules.flag_width_spaces * scale
        assertEquals(rules.grace_notehead_width_spaces + flagWidth, flagged.minWidthSpaces, 1e-9)
        assertEquals(
            rules.grace_notehead_width_spaces / 2.0 + flagWidth,
            flagged.extents.rightSpaces,
            1e-9,
            "上符干符尾只扩大右包络",
        )
        assertEquals(rules.grace_notehead_width_spaces / 2.0, flagged.extents.leftSpaces, 1e-9)

        val dotted = model.metrics(
            columnOf(
                event("g", 0, onset = 0, grace = true, midi = 62).copy(
                    grace_type = "eighth",
                    grace_slash = false,
                    dots = 1,
                ),
            ),
        )
        val dotAdvance = Rhythm.dotAdvanceSpaces(rules, 1, scale)
        assertEquals(
            rules.grace_notehead_width_spaces + dotAdvance + flagWidth,
            dotted.minWidthSpaces,
            1e-9,
            "附点与符尾都按比例计入 width5（与普通音符同一口径）",
        )
        val expectedRight = maxOf(
            rules.grace_notehead_width_spaces / 2.0 + dotAdvance,
            rules.grace_notehead_width_spaces / 2.0 + flagWidth,
        )
        assertEquals(expectedRight, dotted.extents.rightSpaces, 1e-9)
    }

    @Test
    fun scaled_grace_dots_use_the_grace_notehead_right_edge() {
        // F4 在间里 → 附点与符头同高；点从缩小后的符头右侧起算，半径/间隙等比缩小。
        val grace = event("g", 0, onset = 0, grace = true, midi = 65).copy(
            grace_type = "eighth",
            grace_slash = false,
            dots = 1,
        )
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val result = buildLayout(scoreOfEvents(grace, main))
        val glyphs = glyphsOf(result)
        val head = glyphs.single { it.kind == "notehead" && it.event_linear_index == 0 }
        val dot = glyphs.single { it.kind == "dot" && it.event_linear_index == 0 }
        val radius = rules.augmentation_dot_radius_spaces * scale * space
        val gap = rules.augmentation_dot_gap_spaces * scale * space
        val x = result.eventX(0)

        assertEquals(radius * 2.0, dot.width, 1e-9)
        assertEquals(radius * 2.0, dot.height, 1e-9)
        assertEquals(
            x + (rules.grace_notehead_width_spaces / 2.0) * space + gap + radius,
            dot.x + dot.width / 2.0,
            1e-9,
        )
        assertEquals(head.y + head.height / 2.0, dot.y + dot.height / 2.0, 1e-9, "间里音的附点不上下移")
    }

    @Test
    fun grace_chord_takes_the_shortest_type_and_draws_one_flag_and_one_slash() {
        val grace1 = event("g1", 0, onset = 0, grace = true, midi = 60, chordId = "gc").copy(
            grace_type = "eighth",
            grace_slash = true,
        )
        val grace2 = event("g2", 0, onset = 0, grace = true, midi = 67, chordId = "gc").copy(
            grace_type = "16th",
            grace_slash = true,
        )
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace1, grace2, main)))

        assertEquals(1, glyphs.count { it.kind == "flag" }, "装饰音和弦只发一个符尾")
        assertEquals("grace:750:sixteenth_up", glyphs.single { it.kind == "flag" }.text, "取符尾最多的类型")
        assertEquals(1, glyphs.count { it.kind == "grace_slash" })
    }

    @Test
    fun grace_shape_mapping_and_slash_helper_cover_known_values() {
        assertEquals(GraceNoteShape(1, "eighth"), Rhythm.graceShapeOf("eighth"))
        assertEquals(GraceNoteShape(8, "thousand_twenty_fourth"), Rhythm.graceShapeOf("1024th"))
        assertEquals(GraceNoteShape(0, ""), Rhythm.graceShapeOf("quarter"))
        assertNull(Rhythm.graceShapeOf("quadruple"))
        assertNull(Rhythm.graceShapeOf(null))

        val legacy = event("g", 0, onset = 0, grace = true, midi = 60)
        val noSlash = legacy.copy(grace_slash = false)
        val withSlash = legacy.copy(grace_slash = true)
        val layout = LayoutEvent(legacy, listOf(0), null)
        assertTrue(Rhythm.drawsGraceSlash(listOf(layout)))
        assertTrue(Rhythm.drawsGraceSlash(listOf(LayoutEvent(withSlash, listOf(0), null))))
        assertTrue(
            !Rhythm.drawsGraceSlash(listOf(LayoutEvent(noSlash, listOf(0), null))),
            "显式 false 不画",
        )
    }
}
