package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * L-D6g：装饰音从「0 tick 什么都不画」补成独立列＋小符头＋缩小的符干＋斜杠。
 *
 * 覆盖：独立列与事件 x、小符头/符干/斜杠几何、装饰音和弦共用符干、多个装饰音的
 * 紧凑间距、主音节奏不被吞、装饰音不破坏相邻的符杠组、小节首列归属。
 */
class GraceGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px

    private fun scoreOfEvents(vararg events: Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun glyphsOf(result: ScoreLayoutResult): List<Glyph> = result.system(0).glyphs

    private fun indexOf(score: Score, noteId: String): Int =
        timelineOf(score).events.first { it.note_id == noteId }.linear_index

    private fun headCenterY(head: Glyph): Double = head.y + head.height / 2.0

    @Test
    fun grace_note_gets_its_own_column_before_the_main_note() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 60)
        val main = event("m", 0, onset = 0, duration = 240L, midi = 64)
        val result = buildLayout(scoreOfEvents(grace, main))
        val system = result.system(0)

        assertEquals(2, system.event_x.size, "装饰音与主音各占一个事件位置")
        assertTrue(system.event_x[0] < system.event_x[1], "装饰音列必须在主音列左边")
        // 时间轴按 (onset, voice, note_id) 排序；g 在 m 前。
        assertEquals(system.event_x[0], result.eventX(0), 1e-9)
        assertEquals(system.event_x[1], result.eventX(1), 1e-9)

        val heads = glyphsOf(result).filter { it.kind == "notehead" }
        val graceHead = heads.single { it.text?.startsWith("grace:") == true }
        val mainHead = heads.single { it.text == null }
        assertEquals(system.event_x[0], graceHead.x + graceHead.width / 2.0, 1e-9)
        assertEquals(system.event_x[1], mainHead.x + mainHead.width / 2.0, 1e-9)
        assertEquals(
            rules.grace_notehead_width_spaces * space,
            graceHead.width,
            1e-9,
        )
        assertEquals("grace:750", graceHead.text, "缩放比例通过开放 text token 交给渲染层")
    }

    @Test
    fun grace_stem_is_scaled_and_slash_crosses_its_head_without_flag() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 60)
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace, main)))
        val head = glyphs.single { it.kind == "notehead" && it.text?.startsWith("grace:") == true }
        val stem = glyphs.single { it.kind == "stem" && it.event_linear_index == 0 }
        val slash = glyphs.single { it.kind == "grace_slash" }

        // 默认向上（C4 在中线以下）：符干从符头中心向上伸缩短后的长度。
        assertEquals(rules.grace_stem_thickness_spaces * space, stem.width, 1e-9)
        assertEquals(rules.grace_stem_length_spaces * space, stem.height, 1e-9)
        assertEquals(headCenterY(head) - rules.grace_stem_length_spaces * space, stem.y, 1e-9)
        assertTrue(stem.x > head.x + head.width / 2.0, "向上符干贴符头右缘")

        assertEquals(rules.grace_slash_width_spaces * space, slash.width, 1e-9)
        assertEquals(rules.grace_slash_height_spaces * space, slash.height, 1e-9)
        assertEquals(headCenterY(head), slash.y + slash.height / 2.0, 1e-9, "斜杠穿过小符头中心")
        assertTrue(glyphs.none { it.kind == "flag" && it.event_linear_index == 0 }, "装饰音不猜时值/不画符尾")
        assertTrue(glyphs.none { it.kind == "beam" }, "单装饰音不成杠")
    }

    @Test
    fun explicit_down_direction_puts_the_grace_stem_on_the_left() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 76)
            .copy(stem_direction = StemDirection.DOWN)
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val result = buildLayout(scoreOfEvents(grace, main))
        val glyphs = glyphsOf(result)
        val head = glyphs.single { it.kind == "notehead" && it.text?.startsWith("grace:") == true }
        val stem = glyphs.single { it.kind == "stem" && it.event_linear_index == 0 }
        val x = result.eventX(0)
        val headHalf = rules.grace_notehead_width_spaces * space / 2.0

        assertEquals(x - headHalf, stem.x, 1e-9, "向下符干贴符头左缘")
        assertEquals(headCenterY(head), stem.y, 1e-9)
        assertEquals(rules.grace_stem_length_spaces * space, stem.height, 1e-9)
    }

    @Test
    fun multiple_grace_notes_are_compact_columns_before_the_main_note() {
        val grace1 = event("g1", 0, onset = 0, grace = true, midi = 60)
        val grace2 = event("g2", 0, onset = 0, grace = true, midi = 62)
        val grace3 = event("g3", 0, onset = 0, grace = true, midi = 64)
        val main1 = event("m1", 0, onset = 0, duration = 480L, midi = 65)
        val main2 = event("m2", 0, onset = 480, duration = 480L, midi = 67)
        val result = buildLayout(scoreOfEvents(grace1, grace2, grace3, main1, main2))
        val xs = result.system(0).event_x

        assertEquals(5, xs.size)
        assertEquals(xs.toList(), xs.sorted(), "装饰音按书写顺序排在主音前")
        for (index in 0 until 3) {
            assertTrue(
                xs[index + 1] - xs[index] < rules.minimum_note_spacing_spaces * space,
                "同一 onset 的装饰音间距必须小于普通时间间距（第 $index 段）",
            )
        }
        assertTrue(
            xs[3] - xs[2] < rules.minimum_note_spacing_spaces * space,
            "最后一个装饰音到主音用固定小间距",
        )
        assertTrue(xs[4] - xs[3] > rules.minimum_note_spacing_spaces * space, "普通主音之间仍读时间间距")
    }

    @Test
    fun grace_chord_shares_one_column_stem_and_slash() {
        val grace1 = event("g1", 0, onset = 0, grace = true, midi = 60, chordId = "gc")
        val grace2 = event("g2", 0, onset = 0, grace = true, midi = 67, chordId = "gc")
        val main = event("m", 0, onset = 0, duration = 480L, midi = 64)
        val result = buildLayout(scoreOfEvents(grace1, grace2, main))
        val glyphs = glyphsOf(result)
        val xs = result.system(0).event_x

        assertEquals(3, xs.size, "装饰音和弦的两个音共用一列，主音另占一列")
        assertEquals(xs[0], xs[1], 1e-9)
        assertEquals(1, glyphs.count { it.kind == "grace_slash" })
        val stems = glyphs.filter { it.kind == "stem" }
        assertEquals(2, stems.size, "装饰音和弦一根符干 + 主音一根符干")
        assertTrue(stems.none { it.event_linear_index == 1 }, "和弦第二个装饰音不单独发符干")
    }

    @Test
    fun grace_notes_do_not_swallow_the_adjacent_beam_group_or_main_flag() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 60)
        val main1 = event("m1", 0, onset = 0, duration = 240L, midi = 64)
            .copy(beam_group_id = "b1")
        val main2 = event("m2", 0, onset = 240, duration = 240L, midi = 67)
            .copy(beam_group_id = "b1")
        val main3 = event("m3", 0, onset = 480, duration = 480L, midi = 69)
        val main4 = event("m4", 0, onset = 960, duration = 480L, midi = 71)
        val main5 = event("m5", 0, onset = 1440, duration = 480L, midi = 72)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace, main1, main2, main3, main4, main5)))

        assertEquals(1, glyphs.count { it.kind == "beam" }, "装饰音列不能破坏主音的有效符杠组")
        assertTrue(
            glyphs.none { it.kind == "flag" && it.event_linear_index == 0 },
            "装饰音不画符尾",
        )
    }

    @Test
    fun main_eighth_after_a_grace_keeps_its_flag() {
        val grace = event("g", 0, onset = 0, grace = true, midi = 60)
        val main = event("m", 0, onset = 0, duration = 240L, midi = 64)
        val glyphs = glyphsOf(buildLayout(scoreOfEvents(grace, main)))

        val flag = glyphs.single { it.kind == "flag" }
        assertEquals("eighth_up", flag.text)
        assertEquals(1, flag.event_linear_index, "符尾属于主音，不属于装饰音")
    }

    @Test
    fun grace_column_at_measure_start_is_the_only_measure_start_column() {
        val score = scoreOf(
            listOf(
                monophonicMeasure(0, event("m0", 0, onset = 0, duration = 480L, midi = 64)),
                monophonicMeasure(
                    1,
                    event("g", 1, onset = 0, grace = true, midi = 60),
                    event("m1", 1, onset = 0, duration = 480L, midi = 64),
                ),
            ),
        )
        val model = layoutModel(score, timelineOf(score), emptyFingering(score.score_revision))
        val grace = model.columns.single { it.measure_index == 1 && it.is_grace }
        val main = model.columns.single { it.measure_index == 1 && !it.is_grace }

        assertTrue(grace.is_measure_start, "装饰音是小节第一列时由它承担 measure_start")
        assertFalse(main.is_measure_start, "主音列不再是小节断点，装饰音与主音不会被断行拆开")
        assertEquals(1, grace.measure_index)
        assertEquals(grace.absolute_onset_tick, main.absolute_onset_tick)
    }

    @Test
    fun grace_rule_fields_are_validated() {
        assertFailsWith<IllegalArgumentException> { LayoutRules(grace_note_scale = 0.3) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(grace_note_spacing_spaces = 0.0) }
    }

    @Test
    fun grace_chord_with_two_voices_gets_a_stem_and_slash_per_voice() {
        // L-D13：同一个装饰音和弦里出现两个声部（共享 chord_id）时，不再共用一根
        // 符干/一条斜杠；方向相反的两个声部分居符头两侧。
        val g0 = event("g0", 0, voiceIndex = 0, onset = 0, grace = true, midi = 72, chordId = "gc")
            .copy(stem_direction = StemDirection.UP)
        val g1 = event("g1", 0, voiceIndex = 1, onset = 0, grace = true, midi = 48, chordId = "gc")
            .copy(stem_direction = StemDirection.DOWN)
        val m0 = event("m0", 0, voiceIndex = 0, onset = 0, duration = 1920, midi = 64)
        val m1 = event("m1", 0, voiceIndex = 1, onset = 0, duration = 1920, midi = 60)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(g0, m0), listOf(g1, m1)))))
        val result = buildLayout(score)
        val glyphs = glyphsOf(result)
        val x = result.eventX(indexOf(score, "g0"))
        assertEquals(x, result.eventX(indexOf(score, "g1")), 1e-9, "共享 chord_id 仍占同一列")
        val headHalf = rules.grace_notehead_width_spaces * space / 2.0
        val thickness = rules.grace_stem_thickness_spaces * space
        val stems = glyphs.filter { it.kind == "stem" }
        assertEquals(2, stems.size, "两个声部各一根装饰音符干")
        val g0Stem = stems.single { it.event_linear_index == indexOf(score, "g0") }
        val g1Stem = stems.single { it.event_linear_index == indexOf(score, "g1") }
        assertEquals(x + headHalf - thickness, g0Stem.x, 1e-9, "UP 声部贴右缘")
        assertEquals(x - headHalf, g1Stem.x, 1e-9, "DOWN 声部贴左缘")
        assertEquals(2, glyphs.count { it.kind == "grace_slash" }, "每个声部各一条斜杠")
    }

    @Test
    fun same_direction_grace_voices_are_offset_by_a_grace_head_width() {
        // 两个都向上的装饰音声部：低音留在 event_x，高音右移一个**装饰音符头**宽。
        val g0 = event("g0", 0, voiceIndex = 0, onset = 0, grace = true, midi = 72, chordId = "gc")
            .copy(stem_direction = StemDirection.UP)
        val g1 = event("g1", 0, voiceIndex = 1, onset = 0, grace = true, midi = 48, chordId = "gc")
            .copy(stem_direction = StemDirection.UP)
        val m0 = event("m0", 0, voiceIndex = 0, onset = 0, duration = 1920, midi = 64)
        val m1 = event("m1", 0, voiceIndex = 1, onset = 0, duration = 1920, midi = 60)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(g0, m0), listOf(g1, m1)))))
        val result = buildLayout(score)
        val glyphs = glyphsOf(result)
        val x = result.eventX(indexOf(score, "g0"))
        val headHalf = rules.grace_notehead_width_spaces * space / 2.0
        val thickness = rules.grace_stem_thickness_spaces * space
        val graceWidth = rules.grace_notehead_width_spaces * space
        val stems = glyphs.filter { it.kind == "stem" }
        val lowStem = stems.single { it.event_linear_index == indexOf(score, "g1") }
        val highStem = stems.single { it.event_linear_index == indexOf(score, "g0") }
        assertEquals(x + headHalf - thickness, lowStem.x, 1e-9, "较低的装饰音声部留在原位")
        assertEquals(
            x + graceWidth + headHalf - thickness,
            highStem.x,
            1e-9,
            "较高的装饰音声部右移一个装饰音符头宽",
        )
        val slashes = glyphs.filter { it.kind == "grace_slash" }
        assertEquals(2, slashes.size)
        assertEquals(graceWidth, slashes.maxOf { it.x } - slashes.minOf { it.x }, 1e-9)
    }
}
