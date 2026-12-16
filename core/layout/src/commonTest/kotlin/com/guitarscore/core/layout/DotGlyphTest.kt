package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D6d：附点。
 *
 * 覆盖：显式 dots / 旧数据按时值推断 / 明确 0 不画；音符与休止符；在线上与在间里的
 * 纵向位置；单点/复点的横向间距；标注 NONE 仍发射；横向宽度与间距下限。
 */
class DotGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val dotRadius = rules.augmentation_dot_radius_spaces * space
    private val dotGap = rules.augmentation_dot_gap_spaces * space
    private val dotSpacing = rules.augmentation_dot_spacing_spaces * space

    private fun scoreOfEvents(vararg events: com.guitarscore.contract.Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun glyphsOf(result: ScoreLayoutResult): List<Glyph> = result.system(0).glyphs

    private fun columnOf(vararg events: com.guitarscore.contract.Event): LayoutColumn {
        val layoutEvents = events.mapIndexed { index, event ->
            LayoutEvent(source = event, linear_indices = listOf(index), fingering = null)
        }
        return LayoutColumn(
            events = layoutEvents,
            is_measure_start = true,
            absolute_onset_tick = 0L,
        )
    }

    @Test
    fun dotted_quarter_emits_dot_in_the_space_above_its_line() {
        // E4 在最下面的线上（线位 0，偶数）→ 附点落在线上方的间：中心上移半个 space。
        val glyphs = glyphsOf(
            buildLayout(scoreOfEvents(event("dq", 0, duration = 720L).copy(dots = 1))),
        )
        val notehead = glyphs.single { it.kind == "notehead" }
        val dot = glyphs.single { it.kind == "dot" }
        val noteCenterX = notehead.x + notehead.width / 2.0
        val noteCenterY = notehead.y + notehead.height / 2.0
        val dotCenterX = dot.x + dot.width / 2.0
        val dotCenterY = dot.y + dot.height / 2.0

        assertEquals(notehead.x + notehead.width + dotGap + dotRadius, dotCenterX, 1e-9)
        assertEquals(noteCenterY - space / 2.0, dotCenterY, 1e-9)
        assertEquals(dotRadius * 2.0, dot.width, 1e-9)
        assertEquals(dotRadius * 2.0, dot.height, 1e-9)
        assertEquals(noteCenterX, notehead.x + notehead.width / 2.0, 1e-9)
    }

    @Test
    fun dot_on_space_note_stays_at_the_note_center() {
        // F4 在间里（线位 1，奇数）→ 附点与该音同高。
        val glyphs = glyphsOf(
            buildLayout(scoreOfEvents(event("dq", 0, duration = 720L, midi = 65).copy(dots = 1))),
        )
        val notehead = glyphs.single { it.kind == "notehead" }
        val dot = glyphs.single { it.kind == "dot" }
        assertEquals(
            notehead.y + notehead.height / 2.0,
            dot.y + dot.height / 2.0,
            1e-9,
        )
    }

    @Test
    fun double_dots_advance_horizontally_by_the_dot_spacing() {
        val glyphs = glyphsOf(
            buildLayout(scoreOfEvents(event("dd", 0, duration = 840L).copy(dots = 2))),
        )
        val dots = glyphs.filter { it.kind == "dot" }.sortedBy { it.x }
        assertEquals(2, dots.size, "复附点必须发射两个点")
        assertEquals(
            dotSpacing,
            (dots[1].x + dots[1].width / 2.0) - (dots[0].x + dots[0].width / 2.0),
            1e-9,
        )
        // 两点同高：都在线上方的间。
        assertEquals(dots[0].y, dots[1].y, 1e-9)
    }

    @Test
    fun dotted_rest_gets_a_dot_above_the_middle_line() {
        val glyphs = glyphsOf(
            buildLayout(scoreOfEvents(event("r", 0, duration = 720L, rest = true).copy(dots = 1))),
        )
        val rest = glyphs.single { it.kind == "rest" }
        val dot = glyphs.single { it.kind == "dot" }
        assertEquals(
            rest.x + rest.width + dotGap + dotRadius,
            dot.x + dot.width / 2.0,
            1e-9,
        )
        assertEquals(
            rest.y + rest.height / 2.0 - space / 2.0,
            dot.y + dot.height / 2.0,
            1e-9,
        )
        assertTrue(glyphs.none { it.kind == "stem" }, "休止符不因附点长出符干")
    }

    @Test
    fun inferred_dots_for_legacy_events_and_explicit_zero_suppresses_them() {
        // 旧数据（dots=null）按时值保守推断：附点四分 720→1 点、复附点四分 840→2 点。
        assertEquals(1, glyphsOf(buildLayout(scoreOfEvents(event("dq", 0, duration = 720L)))).count { it.kind == "dot" })
        assertEquals(2, glyphsOf(buildLayout(scoreOfEvents(event("dd", 0, duration = 840L)))).count { it.kind == "dot" })
        // 明确 0 时不推断：即使时值看起来像附点，也不能自作主张画点。
        val explicitZero = glyphsOf(
            buildLayout(scoreOfEvents(event("dq", 0, duration = 720L).copy(dots = 0))),
        )
        assertTrue(explicitZero.none { it.kind == "dot" })
    }

    @Test
    fun explicit_dot_wins_when_duration_alone_would_say_no_dot() {
        // 附点八分三连音 240 tick 与普通八分同值；显式 dots=1 必须画点。
        val withDot = glyphsOf(
            buildLayout(scoreOfEvents(event("t", 0, duration = 240L).copy(dots = 1))),
        )
        assertEquals(1, withDot.count { it.kind == "dot" })
        val noDot = glyphsOf(
            buildLayout(scoreOfEvents(event("t", 0, duration = 240L).copy(dots = 0))),
        )
        assertTrue(noDot.none { it.kind == "dot" })
    }

    @Test
    fun annotation_none_still_emits_dots() {
        val glyphs = glyphsOf(
            buildLayout(
                scoreOfEvents(event("dq", 0, duration = 720L).copy(dots = 1)),
                annotation = AnnotationLevel.NONE,
            ),
        )
        assertEquals(1, glyphs.count { it.kind == "dot" }, "附点是节奏字形，不是指法提示")
    }

    @Test
    fun dots_extend_width_and_right_extent_and_drive_spacing_floor() {
        val narrow = LayoutRules(
            minimum_note_spacing_spaces = 0.5,
            quarter_note_extra_spacing_spaces = 0.0,
            minimum_event_width_spaces = 0.1,
        )
        val model = MinWidthModel(narrow)
        val plain = columnOf(event("plain", 0))
        val dotted = columnOf(event("dq", 0, duration = 720L).copy(dots = 1))
        val doubleDotted = columnOf(event("dd", 0, duration = 840L).copy(dots = 2))

        val oneDotAdvance = Rhythm.dotAdvanceSpaces(narrow, 1)
        val twoDotAdvance = Rhythm.dotAdvanceSpaces(narrow, 2)
        // A-1：附点直径 0.5 ss → oneDotAdvance = 0.32 gap + 0.5 直径 = 0.82。
        assertEquals(0.32 + 0.50, oneDotAdvance, 1e-9)
        assertEquals(0.32 + 0.50 + 0.50, twoDotAdvance, 1e-9)
        assertEquals(1.20, model.minWidthSpaces(plain), 1e-9)
        assertEquals(1.20 + oneDotAdvance, model.minWidthSpaces(dotted), 1e-9)
        assertEquals(1.20 + twoDotAdvance, model.minWidthSpaces(doubleDotted), 1e-9)
        assertEquals(0.60, model.extentsSpaces(plain).rightSpaces, 1e-9)
        assertEquals(0.60 + oneDotAdvance, model.extentsSpaces(dotted).rightSpaces, 1e-9)
        assertEquals(0.60, model.extentsSpaces(dotted).leftSpaces, 1e-9, "附点只占右侧")

        // 窄间距下：名义半宽和 (2.02+1.20)/2=1.61，实际包络 1.42+0.60=2.02 → 2.02 接管。
        val gaps = SpacingModel(narrow, TPQ).gaps(listOf(dotted, plain))
        assertEquals(2.02 * narrow.space_px, gaps[0], 1e-9)
    }
}
