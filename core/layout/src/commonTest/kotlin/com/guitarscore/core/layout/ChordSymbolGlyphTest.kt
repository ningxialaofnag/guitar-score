package com.guitarscore.core.layout

import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.PitchStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 和弦名（L-D16 / 契约 1.3.0）。
 *
 * x 必须锚在 event_x 上（F-04 的唯一横向来源），不能排版层另算一套拍位坐标；
 * 和弦名画在五线谱之上，不压符头、符杆或把位号。tick 不落在列上时吸附到前一列，
 * 空小节没有列可吸附则不画（避免凭空占位）。
 */
class ChordSymbolGlyphTest {

    private fun chord(
        measure: Int = 0,
        tick: Long = 0L,
        text: String = "C",
        root: PitchStep = PitchStep.C,
        kind: String = "major",
        bass: PitchStep? = null,
    ): HarmonyMark = HarmonyMark(
        measure_index = measure,
        tick_in_measure = tick,
        text = text,
        root_step = root,
        root_alter = 0,
        kind = kind,
        bass_step = bass,
    )

    @Test
    fun chord_symbols_anchor_to_event_x_and_sit_above_the_staff() {
        val score = simpleScore(1).copy(
            harmonies = listOf(
                chord(tick = 0L, text = "C"),
                chord(tick = 480L, text = "Am", root = PitchStep.A, kind = "minor"),
                chord(tick = 1440L, text = "G7", root = PitchStep.G, kind = "dominant"),
            ),
        )
        val layout = buildLayout(score)
        val system = layout.system(0)
        val chords = system.glyphs.filter { it.kind == "chord_symbol" }
        assertEquals(listOf("C", "Am", "G7"), chords.map { it.text })
        assertEquals(layout.eventX(0), chords[0].x, 1e-9, "和弦名左边缘贴第 1 列 event_x")
        assertEquals(layout.eventX(1), chords[1].x, 1e-9, "第 2 拍的和弦锚在第 2 列")
        assertEquals(layout.eventX(3), chords[2].x, 1e-9, "第 4 拍的和弦锚在第 4 列")

        val topStaffLine = system.glyphs
            .filter { it.kind == "staff_line" }
            .minBy { it.y }
        for (symbol in chords) {
            assertTrue(
                symbol.y + symbol.height < topStaffLine.y + 1e-9,
                "${symbol.text} 必须在五线谱首线之上：底=${symbol.y + symbol.height} 首线=${topStaffLine.y}",
            )
            assertTrue(symbol.height > 0.0 && symbol.width > 0.0)
        }
    }

    @Test
    fun chord_tick_between_columns_snaps_to_the_previous_column_and_stacks() {
        // 240 小节内无音符起点（列在 0/480/960/1440）：吸附到前一列 0。
        // 两个和弦吸附到同一列时上下叠层，不能完全重合。
        val score = simpleScore(1).copy(
            harmonies = listOf(
                chord(tick = 0L, text = "C"),
                chord(tick = 240L, text = "G7", root = PitchStep.G, kind = "dominant"),
            ),
        )
        val layout = buildLayout(score)
        val chords = layout.system(0).glyphs.filter { it.kind == "chord_symbol" }
        assertEquals(2, chords.size)
        assertTrue(chords.all { it.x == layout.eventX(0) }, "两个和弦都吸附到第 1 列")
        val first = chords.first { it.text == "C" }
        val second = chords.first { it.text == "G7" }
        assertTrue(first.y != second.y, "同列两个和弦必须叠层")
        val upper = minOf(first.y, second.y)
        val lower = maxOf(first.y, second.y)
        assertTrue(upper + first.height <= lower + 1e-9, "叠层的两个和弦盒不能重叠")
    }

    @Test
    fun chord_symbols_render_on_pure_staff_in_every_system() {
        val score = simpleScore(2).copy(
            harmonies = listOf(
                chord(measure = 0, tick = 0L, text = "C"),
                chord(measure = 1, tick = 0L, text = "F", root = PitchStep.F),
            ),
        )
        val layout = buildLayout(score, annotation = AnnotationLevel.NONE)
        val chords = layout.pages.flatMap { it.systems }.flatMap { it.glyphs }
            .filter { it.kind == "chord_symbol" }
        assertEquals(listOf("C", "F"), chords.map { it.text }, "纯五线谱下和弦名仍要显示")
        for (system in layout.pages.flatMap { it.systems }) {
            if (system.glyphs.none { it.kind == "chord_symbol" }) continue
            val topStaffLine = system.glyphs
                .filter { it.kind == "staff_line" }
                .minBy { it.y }
            for (symbol in system.glyphs.filter { it.kind == "chord_symbol" }) {
                assertTrue(symbol.y + symbol.height < topStaffLine.y + 1e-9)
            }
        }
    }

    @Test
    fun chord_in_a_measure_without_columns_is_not_drawn() {
        // 越界小节没有列可锚，不能凭空画一个和弦名；正常小节仍然画。
        val score = simpleScore(1).copy(
            harmonies = listOf(
                chord(measure = 0, tick = 0L, text = "C"),
                chord(measure = 1, tick = 0L, text = "F", root = PitchStep.F),
            ),
        )
        val layout = buildLayout(score)
        val chords = layout.pages.flatMap { it.systems }.flatMap { it.glyphs }
            .filter { it.kind == "chord_symbol" }
        assertEquals(listOf("C"), chords.map { it.text })
    }

    @Test
    fun horizontally_overlapping_chord_boxes_are_stacked_without_overlap() {
        // 16 个十六分音符把列压密；长和弦名在相邻拍上盒宽相交，必须向上叠层。
        val score = simpleScore(1, eventsPerMeasure = 16).copy(
            harmonies = listOf(
                chord(tick = 0L, text = "F#m7b5/E", root = PitchStep.F, kind = "half-diminished", bass = PitchStep.E),
                chord(tick = 240L, text = "Dm7", root = PitchStep.D, kind = "minor-seventh"),
                chord(tick = 480L, text = "G7", root = PitchStep.G, kind = "dominant"),
                chord(tick = 720L, text = "Cmaj7", root = PitchStep.C, kind = "major-seventh"),
            ),
        )
        val layout = buildLayout(score)
        val chords = layout.system(0).glyphs.filter { it.kind == "chord_symbol" }
        assertEquals(4, chords.size)
        val overlappingPairs = buildList {
            for (i in chords.indices) for (j in i + 1 until chords.size) {
                val a = chords[i]
                val b = chords[j]
                if (a.x < b.x + b.width && b.x < a.x + a.width) add(a to b)
            }
        }
        assertTrue(overlappingPairs.isNotEmpty(), "夹具必须产生盒宽相交的和弦名")
        for ((a, b) in overlappingPairs) {
            val verticalOverlap = a.y < b.y + b.height && b.y < a.y + a.height
            assertTrue(!verticalOverlap, "${a.text} 与 ${b.text} 盒宽相交但纵向重叠")
        }
    }

    @Test
    fun missing_bass_step_does_not_create_bass_text() {
        val score = simpleScore(1).copy(
            harmonies = listOf(chord(tick = 0L, text = "C/E", bass = PitchStep.E)),
        )
        val layout = buildLayout(score)
        val symbol = layout.system(0).glyphs.single { it.kind == "chord_symbol" }
        assertNotNull(symbol.text)
        assertEquals("C/E", symbol.text)
    }

    @Test
    fun consecutive_identical_chord_names_are_collapsed() {
        // 用户反馈：和弦名不是每小节都要刷一遍。同一行连续的 C→C→Am→C 只显示 C、Am、C。
        val score = simpleScore(1).copy(
            harmonies = listOf(
                chord(tick = 0L, text = "C"),
                chord(tick = 480L, text = "C"),
                chord(tick = 960L, text = "Am", root = PitchStep.A, kind = "minor"),
                chord(tick = 1440L, text = "C"),
            ),
        )
        val layout = buildLayout(score)
        val chords = layout.system(0).glyphs.filter { it.kind == "chord_symbol" }
        assertEquals(listOf("C", "Am", "C"), chords.map { it.text })
    }
}
