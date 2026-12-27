package com.guitarscore.core.layout

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.StemDirection
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D10（路线 §11.3）场景回归：高把位密集 16 分、三声部交织、四音和弦加临时记号。
 *
 * 这些用例盯的是「多能力叠在一起」：两位品位 + 密集符杠 + 全部标注；三个声部同一
 * 时刻合并列时标签不能丢；和弦相邻二度的临时记号不能叠在同一 x。
 */
class Ld10ScenarioTest {

    private val rules = LayoutRules.PAGE
    private val space = rules.space_px

    private fun denseSixteenths(): com.guitarscore.contract.Score {
        val measures = (0 until 2).map { measureIndex ->
            val events = (0 until 16).map { index ->
                val fret = 12 + index % 4
                val midi = 76 + index % 4
                event(
                    noteId = "m${measureIndex}e$index",
                    measureIndex = measureIndex,
                    onset = index * 120L,
                    duration = 120L,
                    midi = midi,
                    stringId = 1,
                    fret = fret,
                    leftFinger = index % 4 + 1,
                    rightFinger = listOf("p", "i", "m", "a")[index % 4],
                ).copy(
                    beam_group_id = "m${measureIndex}g${index / 4}",
                    stem_direction = StemDirection.UP,
                )
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        return scoreOf(measures)
    }

    @Test
    fun dense_two_digit_sixteenths_keep_every_fret_and_clear_adjacent_columns() {
        val result = buildLayout(denseSixteenths())
        val glyphs = result.pages.flatMap { page -> page.systems.flatMap { it.glyphs } }
        val frets = glyphs.filter { it.kind == "fret_number" }
        assertEquals(32, frets.size)
        assertTrue(frets.all { it.text?.length == 2 }, "高把位应为两位数品位")
        assertEquals(
            mapOf("12" to 8, "13" to 8, "14" to 8, "15" to 8),
            frets.groupingBy { it.text ?: "" }.eachCount(),
        )

        // 两位数字宽 = 2×字符宽；同列标签不重叠（每列一个音，这里检查相邻列）。
        val byColumn = glyphs.filter { it.kind == "fret_number" }
            .sortedBy { it.x }
            .zipWithNext()
        for ((left, right) in byColumn) {
            assertTrue(
                left.x + left.width <= right.x + 1e-9,
                "相邻列两位品位数字重叠：${left.x}+${left.width} vs ${right.x}",
            )
        }
        // 16 个 16 分 = 4 组，每组两层符杠；整页至少每组 2 条。
        assertTrue(glyphs.count { it.kind == "beam" } >= 8 * 2, "密集 16 分的符杠层数不足")
        // 32 根符干，且全部 32 个事件都有自己的 x（同一 onset 没有误并）。
        assertEquals(32, glyphs.count { it.kind == "stem" })
        assertEquals(32, (0 until 32).map { result.eventX(it) }.toSet().size)
    }

    @Test
    fun three_voices_at_the_same_onset_share_one_column_but_keep_all_labels() {
        // v0 旋律、v1 八分内声部、v2 低音。每拍三声部同时响：一个 x、一组指法标签。
        val voices = listOf(
            (0 until 4).map { index ->
                event(
                    noteId = "v0e$index", measureIndex = 0, voiceIndex = 0,
                    onset = index * 480L, midi = 72 + index, stringId = 1, fret = 12 + index,
                    leftFinger = 1, rightFinger = "p",
                )
            },
            (0 until 8).map { index ->
                event(
                    noteId = "v1e$index", measureIndex = 0, voiceIndex = 1,
                    onset = index * 240L, duration = 240L, midi = 64 + index,
                    stringId = 2, fret = 5 + index % 4, leftFinger = 2, rightFinger = "i",
                )
            },
            (0 until 4).map { index ->
                event(
                    noteId = "v2e$index", measureIndex = 0, voiceIndex = 2,
                    onset = index * 480L, midi = 48 + index, stringId = 6, fret = 3 + index,
                    leftFinger = 3, rightFinger = "m",
                )
            },
        )
        val score = scoreOf(listOf(measureOf(0, voices)))
        val timeline = timelineOf(score)
        val result = buildLayout(score, timeline)
        val printed = result.system(0)
        // 每拍 v0+v1+v2 共列，拍间还有 v1 单独列：4 拍 + 4 个拍间 = 8 个不同的 x。
        // system.event_x 按「印出的事件」逐项列（同列多事件重复同一个 x）。
        assertEquals(8, printed.event_x.toSet().size)
        // 三个声部每拍两条四分 + 一条八分（16 个音）都印出来；同拍三音仍共享
        // system.event_x，五线谱侧的同向声部按 L-D12 再整体右移。
        val allEvents = printed.glyphs.filter { it.kind == "notehead" }
        assertEquals(16, allEvents.size)
        fun linearIndex(noteId: String): Int =
            timeline.events.first { it.note_id == noteId }.linear_index

        val xOfV0 = result.eventX(linearIndex("v0e0"))
        val xOfV1 = result.eventX(linearIndex("v1e0"))
        val xOfV2 = result.eventX(linearIndex("v2e0"))
        assertEquals(xOfV0, xOfV2, 1e-9, "v0 与 v2 同一 onset 必须共 x")
        assertEquals(xOfV0, xOfV1, 1e-9, "v1 与 v0/v2 同一 onset 必须共 x")
        assertTrue(result.eventX(linearIndex("v1e1")) > xOfV1, "下一拍在右侧")
        // 三个声部的品位数字在首列都要保留（数字是第 4 级优先级，不参与丢弃）。
        val fretsAtFirst = printed.glyphs.filter {
            it.kind == "fret_number" && abs(it.x + it.width / 2.0 - xOfV0) < 1e-6
        }
        assertEquals(setOf("12", "5", "3"), fretsAtFirst.mapNotNull { it.text }.toSet())
        // 三个声部都有自己的音高（y 不同），不得叠成一个符头；上行的 v1 与 v2
        // 同向，v1 作为较高声部被 L-D12 右移一个符头宽。
        val width = rules.notehead_width_spaces * rules.space_px
        val headsAtFirst = printed.glyphs.filter {
            it.kind == "notehead" && (
                abs(it.x + it.width / 2.0 - xOfV0) < 1e-6 ||
                    abs(it.x + it.width / 2.0 - (xOfV0 + width)) < 1e-6
                )
        }
        assertEquals(3, headsAtFirst.size)
        assertEquals(3, headsAtFirst.map { it.y }.toSet().size)
        val shiftedHead = headsAtFirst.single {
            abs(it.x + it.width / 2.0 - (xOfV0 + width)) < 1e-6
        }
        assertEquals(linearIndex("v1e0"), shiftedHead.event_linear_index)
    }

    @Test
    fun four_note_chord_with_adjacent_second_accidentals_staggers_and_stays_clear_of_previous_column() {
        // 前一小节末音 + 后一小节首列四音和弦：D#4/E4 与 G#4/A4 两对二度都带记号。
        val previous = event(
            "prev", 0, onset = 1440, midi = 60, stringId = 3, fret = 5,
            leftFinger = 1, rightFinger = "i",
        ).copy(accidental_display = AccidentalDisplay.SHARP)
        val chord = listOf(
            event("c1", 1, midi = 63, stringId = 4, fret = 1, leftFinger = 1, rightFinger = "p", chordId = "c"),
            event("c2", 1, midi = 64, stringId = 3, fret = 2, leftFinger = 2, rightFinger = "p", chordId = "c"),
            event("c3", 1, midi = 68, stringId = 2, fret = 4, leftFinger = 3, rightFinger = "p", chordId = "c"),
            event("c4", 1, midi = 69, stringId = 1, fret = 5, leftFinger = 4, rightFinger = "p", chordId = "c"),
        ).mapIndexed { index, e ->
            e.copy(accidental_display = if (index % 2 == 0) AccidentalDisplay.SHARP else AccidentalDisplay.NATURAL)
        }
        val score = scoreOf(
            listOf(
                monophonicMeasure(0, previous),
                monophonicMeasure(1, *chord.toTypedArray()),
            ),
        )
        val result = buildLayout(score)
        val glyphs = result.system(0).glyphs
        val accidentals = glyphs.filter { it.kind == "accidental" }
        assertEquals(5, accidentals.size)
        // 和弦两对二度：每对的低音记号不动，高音记号左移一个记号宽。
        val width = rules.accidental_width_spaces * space
        val sorted = accidentals.sortedBy { it.y }
        // y 从上到下是 A4/G#4/E4/D#4；高音 A4、E4 分别相对其低音 G#4、D#4 左移。
        assertEquals(sorted[1].x - width, sorted[0].x, 1e-9, "A4 相对 G#4 左移")
        assertEquals(sorted[3].x - width, sorted[2].x, 1e-9, "E4 相对 D#4 左移")
        // 前一小节末音（也带记号）与和弦最低音之间：任何记号都不得压到上一列的符头。
        val previousHead = glyphs.single { it.kind == "notehead" && it.event_linear_index == 0 }
        val chordAccidentals = accidentals.filter { it.event_linear_index != 0 }
        assertTrue(
            chordAccidentals.all { it.x >= previousHead.x + previousHead.width - 1e-9 },
            "和弦错开的记号越过上一列符头：${chordAccidentals.map { it.x }} vs head right ${previousHead.x + previousHead.width}",
        )
    }
}
