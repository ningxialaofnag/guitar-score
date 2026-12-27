package com.guitarscore.core.fingering

import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** R184 / D-008：同一 onset 超过六弦上限时，只有「跳过不可达」兜底可以继续。 */
class OverfullOnsetFallbackTest {
    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()
    private val options = SolveOptions(
        beam_width = 64,
        max_candidates = 3,
        time_budget_ms = 5_000,
        max_shapes_per_event = 48,
    )

    private fun lateNote() = ContractTimelineFixture.note(
        noteId = "after", measureIndex = 0, onsetTick = 480, durationTick = 480, midi = 64,
    )

    @Test
    fun skipOnlyGraceNotesWhenSixStringChordPlusOrnamentsExceedTheLimit() {
        val graceMidis = listOf(67, 71)
        val grace = graceMidis.mapIndexed { index, midi ->
            ContractTimelineFixture.note(
                noteId = "grace-$index", measureIndex = 0, onsetTick = 0, durationTick = 0, midi = midi,
            ).copy(is_grace = true)
        }
        // 标准定弦六根空弦，音乐上可同时弹；上面两个装饰音时值 0，与主和弦共用 onset。
        val chordMidis = listOf(40, 45, 50, 55, 59, 64)
        val chordNotes = chordMidis.mapIndexed { index, midi ->
            ContractTimelineFixture.note(
                noteId = "open-$index", measureIndex = 0, onsetTick = 0, durationTick = 480, midi = midi,
            )
        }
        val timeline = ContractTimelineFixture.timeline(grace + chordNotes + lateNote())

        assertFailsWith<IllegalArgumentException>("严格 solve 仍按契约拒绝超过六弦的事件") {
            solver.solve(timeline, kb, options)
        }

        val partial = solver.solveSkippingUnreachable(timeline, kb, options)
        assertEquals(setOf(0, 1), partial.skippedLinearIndices, "超出的装饰音必须如实进入 skipped")
        assertTrue(partial.result.candidates.isNotEmpty(), "装饰音后的六弦主和弦应照常求解")
        val assignments = partial.result.candidates.first().assignments
        assertEquals((2 until 9).toList(), assignments.map { it.linear_index }.sorted(),
            "主和弦六个音与后续音都有指法；只有装饰音被略过")
        assertTrue(assignments.none { it.linear_index in partial.skippedLinearIndices })
        assertEquals(6, assignments.count { it.linear_index in 2..7 }, "六个主和弦音都保留了指法")
    }

    @Test
    fun skipTheWholeOrdinaryChordWhenMoreThanSixNotesShareOnset() {
        // 全是普通音：不猜该删哪一个，整组都不生成指法，后续音仍求解。
        val overfull = (0 until 7).map { index ->
            ContractTimelineFixture.note(
                noteId = "dup-$index", measureIndex = 0, onsetTick = 0, durationTick = 480,
                midi = if (index < 6) 40 + index else 64,
            )
        }
        val timeline = ContractTimelineFixture.timeline(overfull + lateNote())

        assertFailsWith<IllegalArgumentException> { solver.solve(timeline, kb, options) }

        val partial = solver.solveSkippingUnreachable(timeline, kb, options)
        assertEquals((0 until 7).toSet(), partial.skippedLinearIndices)
        assertTrue(partial.result.candidates.isNotEmpty(), "不能因为一个坏和弦让后文全部空白")
        val assignments = partial.result.candidates.first().assignments
        assertEquals(listOf(7), assignments.map { it.linear_index }, "只给后续正常音生成指法")
        assertTrue(partial.result.candidates.first().assignments.all { it.string_id in 1..6 && it.fret in 0..19 })
    }
}
