package com.guitarscore.core.layout

import com.guitarscore.contract.Score
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D11：同 onset 的多声部各自有符干/符尾（至少两路）。
 *
 * 单声部列仍只有一组——既有 RhythmGlyphTest/Ld10ScenarioTest 的单声部与和弦几何
 * 不变；这里盯的是「一列多个 voice_index」时符干数量、方向、符尾与符杠分组。
 */
class MultiVoiceStemTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val half = rules.notehead_width_spaces * space / 2.0
    private val thickness = rules.stem_thickness_spaces * space

    private fun glyphsOf(result: ScoreLayoutResult) = result.system(0).glyphs

    private fun indexOf(score: Score, noteId: String): Int =
        timelineOf(score).events.first { it.note_id == noteId }.linear_index

    @Test
    fun two_voices_at_the_same_onset_get_independent_stems() {
        // v0 高音默认向下，v1 低音默认向上；同一列，两根符干各贴各的符头边。
        val high = event("high", 0, voiceIndex = 0, onset = 0, midi = 72, stringId = 1, fret = 12)
        val low = event("low", 0, voiceIndex = 1, onset = 0, midi = 48, stringId = 6, fret = 3)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(high), listOf(low)))))
        val result = buildLayout(score)
        val glyphs = glyphsOf(result)
        val stems = glyphs.filter { it.kind == "stem" }
        val highIndex = indexOf(score, "high")
        val lowIndex = indexOf(score, "low")
        assertEquals(2, stems.size, "同 onset 两个声部应各有一根符干")
        assertEquals(2, stems.map { it.event_linear_index }.toSet().size, "两根符干应分别归属两个声部")
        assertTrue(glyphs.none { it.kind == "flag" }, "两个四分音符都没有符尾")

        val x = result.eventX(highIndex)
        val heads = glyphs.filter { it.kind == "notehead" }
        val highHead = heads.single { it.event_linear_index == highIndex }
        val lowHead = heads.single { it.event_linear_index == lowIndex }
        val highCenter = highHead.y + highHead.height / 2.0
        val lowCenter = lowHead.y + lowHead.height / 2.0
        val highStem = stems.single { it.event_linear_index == highIndex }
        val lowStem = stems.single { it.event_linear_index == lowIndex }

        // 高音 v0：默认向下，贴在 event_x 左侧，从自己符头中心向下伸。
        assertEquals(x - half, highStem.x, 1e-9)
        assertEquals(highCenter, highStem.y, 1e-9)
        assertEquals(rules.stem_length_spaces * space, highStem.height, 1e-9)
        // 低音 v1：默认向上，贴在 event_x 右侧，从自己符头中心向上伸。
        assertEquals(x + half - thickness, lowStem.x, 1e-9)
        assertEquals(lowCenter - rules.stem_length_spaces * space, lowStem.y, 1e-9)
        assertEquals(rules.stem_length_spaces * space, lowStem.height, 1e-9)
    }

    @Test
    fun beam_skip_and_flag_are_decided_per_voice_not_per_column() {
        // v0 两个八分成杠；v1 同 onset 的八分不在符杠组里。v0 的成杠不能把 v1 的符尾吞掉。
        val a0 = event("a0", 0, voiceIndex = 0, onset = 0, duration = 240, midi = 72, stringId = 1, fret = 12)
            .copy(beam_group_id = "v0-beam")
        val a1 = event("a1", 0, voiceIndex = 0, onset = 240, duration = 240, midi = 74, stringId = 1, fret = 14)
            .copy(beam_group_id = "v0-beam")
        val b0 = event("b0", 0, voiceIndex = 1, onset = 0, duration = 240, midi = 48, stringId = 6, fret = 3)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(a0, a1), listOf(b0)))))
        val result = buildLayout(score)
        val glyphs = glyphsOf(result)
        assertEquals(1, glyphs.count { it.kind == "beam" }, "v0 应只有一条主符杠")
        assertEquals(1, glyphs.count { it.kind == "flag" }, "v1 的逐音符尾不能被 v0 的符杠吞掉")
        assertEquals(3, glyphs.count { it.kind == "stem" }, "v0 两根成杠符干 + v1 一根逐音符干")
        val flag = glyphs.single { it.kind == "flag" }
        assertEquals("eighth_up", flag.text, "v1 低音默认向上，符尾应挂在底端")
        val a0Index = indexOf(score, "a0")
        val b0Index = indexOf(score, "b0")
        val a0Stem = glyphs.single { it.kind == "stem" && it.event_linear_index == a0Index }
        val b0Stem = glyphs.single { it.kind == "stem" && it.event_linear_index == b0Index }
        assertTrue(a0Stem.x < b0Stem.x, "同列两个声部的符干应按各自方向分列左右")
    }

    @Test
    fun flag_width_is_reserved_even_when_another_voice_is_beamed() {
        // 同上一场景的窄规则版：v0 成杠（无符尾）、v1 逐音符尾。间距必须给 v1 的符尾
        // 留出右包络，否则下一列会压上去。
        val narrow = LayoutRules(
            minimum_note_spacing_spaces = 1.0,
            quarter_note_extra_spacing_spaces = 0.0,
        )
        val a0 = event("a0", 0, voiceIndex = 0, onset = 0, duration = 240, midi = 76, stringId = 1, fret = 12)
            .copy(beam_group_id = "v0-beam")
        val a1 = event("a1", 0, voiceIndex = 0, onset = 240, duration = 240, midi = 77, stringId = 1, fret = 13)
            .copy(beam_group_id = "v0-beam")
        val b0 = event("b0", 0, voiceIndex = 1, onset = 0, duration = 240, midi = 40, stringId = 6, fret = 0)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(a0, a1), listOf(b0)))))
        val result = buildLayout(score, rules = narrow)
        val gap = result.eventX(indexOf(score, "a1")) - result.eventX(indexOf(score, "a0"))
        val flagRight = rules.notehead_width_spaces / 2.0 + rules.flag_width_spaces
        val needed = (flagRight + rules.notehead_width_spaces / 2.0) * narrow.space_px
        assertTrue(gap + 1e-9 >= needed, "v1 的符尾右包络应把列距撑到 $needed px，实际 $gap px")
    }

    @Test
    fun two_beamed_voices_at_the_same_onset_draw_their_own_bars_and_stems() {
        // 两声部各自成杠、方向相反：同 onset 四根符干（每个声部两列各一根）、两条主符杠、
        // 没有逐音符尾。
        val up0 = event("u0", 0, voiceIndex = 0, onset = 0, duration = 240, midi = 72, stringId = 1, fret = 12)
            .copy(beam_group_id = "upper")
        val up1 = event("u1", 0, voiceIndex = 0, onset = 240, duration = 240, midi = 74, stringId = 1, fret = 14)
            .copy(beam_group_id = "upper")
        val dn0 = event("d0", 0, voiceIndex = 1, onset = 0, duration = 240, midi = 48, stringId = 6, fret = 3)
            .copy(beam_group_id = "lower")
        val dn1 = event("d1", 0, voiceIndex = 1, onset = 240, duration = 240, midi = 50, stringId = 6, fret = 5)
            .copy(beam_group_id = "lower")
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(up0, up1), listOf(dn0, dn1)))))
        val result = buildLayout(score)
        val glyphs = glyphsOf(result)
        assertEquals(4, glyphs.count { it.kind == "stem" }, "两个声部 × 两列 = 四根符干")
        assertEquals(2, glyphs.count { it.kind == "beam" }, "每个声部各一条主符杠")
        assertTrue(glyphs.none { it.kind == "flag" }, "成杠音符不逐音画符尾")
        val beams = glyphs.filter { it.kind == "beam" }.sortedBy { it.y }
        assertTrue(beams.first().y < beams.last().y, "高音声部向下的符杠应在低音声部向上的符杠之上")
    }

    @Test
    fun three_voices_at_the_same_onset_keep_three_stem_groups() {
        // 三声部同拍：voice_index 各自成组，哪怕中间声部与某一侧方向相同，也不得被合并成
        // 一根符干；方向听各自的显式声明。
        val v0 = event("v0", 0, voiceIndex = 0, onset = 0, midi = 72).copy(stem_direction = StemDirection.UP)
        val v1 = event("v1", 0, voiceIndex = 1, onset = 0, midi = 60).copy(stem_direction = StemDirection.DOWN)
        val v2 = event("v2", 0, voiceIndex = 2, onset = 0, midi = 48).copy(stem_direction = StemDirection.UP)
        val score = scoreOf(listOf(measureOf(0, listOf(listOf(v0), listOf(v1), listOf(v2)))))
        val glyphs = glyphsOf(buildLayout(score))
        val stems = glyphs.filter { it.kind == "stem" }
        assertEquals(3, stems.size, "三声部不应被合并成一根符干")
        val byIndex = stems.associateBy { it.event_linear_index }
        val x0 = byIndex.getValue(indexOf(score, "v0")).x
        val x1 = byIndex.getValue(indexOf(score, "v1")).x
        val x2 = byIndex.getValue(indexOf(score, "v2")).x
        assertEquals(x0, x2, 1e-9, "同为向上的两个声部共用右侧符干位置（三声部几何限制）")
        assertTrue(x1 < x0, "向下的中间声部在左侧")
    }

    @Test
    fun ties_follow_each_voices_own_stem_direction() {
        // 两声部同音高、同时值、同 x：v0 符干向上（弧在下），v1 符干向下（弧在上）。
        val upStart = event("uo", 0, voiceIndex = 0, onset = 0, midi = 60, tie = tie(true, false, "tu"))
            .copy(stem_direction = StemDirection.UP)
        val upStop = event("uc", 0, voiceIndex = 0, onset = 480, midi = 60, tie = tie(false, true, "tu"))
            .copy(stem_direction = StemDirection.UP)
        val downStart = event("do", 0, voiceIndex = 1, onset = 0, midi = 60, tie = tie(true, false, "td"))
            .copy(stem_direction = StemDirection.DOWN)
        val downStop = event("dc", 0, voiceIndex = 1, onset = 480, midi = 60, tie = tie(false, true, "td"))
            .copy(stem_direction = StemDirection.DOWN)
        val score = scoreOf(
            listOf(measureOf(0, listOf(listOf(upStart, upStop), listOf(downStart, downStop)))),
        )
        val glyphs = glyphsOf(buildLayout(score))
        val ties = glyphs.filter { it.kind == "tie" }
        assertEquals(2, ties.size, "两个声部各一条延音线")
        val tokens = ties.map { it.text?.substringBefore(':') }.toSet()
        assertEquals(setOf("d", "u"), tokens, "向上的声部弧在下（d），向下的声部弧在上（u）")
        assertEquals(4, glyphs.count { it.kind == "stem" }, "两个声部 × 两个音各一根符干")
    }
}
