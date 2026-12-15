package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 连音种类从时间轴进求解器（契约 `LinearEvent.slur_kinds`）。
 *
 * 契约保证只有起点事件带种类。此前求解器一律按 LEGATO 处理，导致滑音两端
 * `is_slide=false`、击勾弦跨把位（H10/H11 复检 4 条）。这里锁住：
 * - 滑音：两端 `is_slide=true` 且同弦；
 * - 击弦：同弦且同把位；
 * - 空 map（旧时间轴）仍退回 LEGATO：只要求同弦，不要求同把位、不标 `is_slide`。
 */
class SlurKindTest {

    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()

    private fun solve(timeline: LinearTimeline): FingeringResult = solver.solve(
        timeline,
        kb,
        SolveOptions(beam_width = 64, max_candidates = 3, time_budget_ms = 5_000),
    )

    private fun twoNoteTimeline(
        firstMidi: Int,
        secondMidi: Int,
        kind: SlurKind?,
    ): LinearTimeline {
        val first = ContractTimelineFixture.note(
            noteId = "a",
            measureIndex = 0,
            onsetTick = 0,
            durationTick = 480,
            midi = firstMidi,
            slurIds = listOf("s1"),
        )
        val second = ContractTimelineFixture.note(
            noteId = "b",
            measureIndex = 0,
            onsetTick = 480,
            durationTick = 480,
            midi = secondMidi,
            slurIds = listOf("s1"),
        )
        val kinds = if (kind == null) emptyMap() else mapOf("a" to mapOf("s1" to kind))
        return ContractTimelineFixture.timeline(listOf(first, second), slurKinds = kinds)
    }

    @Test
    fun slideKindMarksBothEndpointsAndKeepsOneString() {
        val result = solve(twoNoteTimeline(firstMidi = 60, secondMidi = 62, kind = SlurKind.SLIDE))
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.assignments.first { it.note_id == "a" }
            val b = candidate.assignments.first { it.note_id == "b" }
            assertEquals(a.string_id, b.string_id, "滑音两端必须同弦")
            assertTrue(a.is_slide, "滑音起点必须 is_slide=true")
            assertTrue(b.is_slide, "滑音终点必须 is_slide=true")
        }
    }

    @Test
    fun hammerOnKindRequiresSameStringAndSamePosition() {
        // C4 → D4：2 弦 1 品 → 2 弦 3 品，同一把位（1）可与击弦相容。
        val result = solve(twoNoteTimeline(firstMidi = 60, secondMidi = 62, kind = SlurKind.HAMMER_ON))
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.assignments.first { it.note_id == "a" }
            val b = candidate.assignments.first { it.note_id == "b" }
            assertEquals(a.string_id, b.string_id, "击弦必须同弦")
            assertEquals(a.position, b.position, "击弦同把位（H10）")
            assertFalse(a.is_slide, "击弦不是滑音")
            assertFalse(b.is_slide, "击弦不是滑音")
        }
    }

    @Test
    fun missingSlurKindFallsBackToLegato() {
        val result = solve(twoNoteTimeline(firstMidi = 60, secondMidi = 64, kind = null))
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            val a = candidate.assignments.first { it.note_id == "a" }
            val b = candidate.assignments.first { it.note_id == "b" }
            assertEquals(a.string_id, b.string_id, "LEGATO 仍要求同弦（引擎既有约束）")
            assertFalse(a.is_slide, "旧时间轴没有种类，不能猜成滑音")
            assertFalse(b.is_slide, "旧时间轴没有种类，不能猜成滑音")
        }
    }
}
