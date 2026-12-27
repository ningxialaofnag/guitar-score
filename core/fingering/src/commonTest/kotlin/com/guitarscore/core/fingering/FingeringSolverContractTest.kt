package com.guitarscore.core.fingering

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.CancellationToken
import com.guitarscore.contract.ContractCancelledException
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 契约符合性测试（T-0203 的实现侧）：把 `contracts/test/FingeringSolverConformanceTest.kt`
 * 里消费方写的 TODO 落成可执行断言。
 *
 * 覆盖：硬约束可重算性（由黄金集回归负责，这里查结构与字段）、锁定（H4 显式锁 +
 * user_modified 隐式锁）、`resolveLocal` 窗口外逐字段不变、幂等、候选数与代价七项、
 * 超预算、取消。
 *
 * 用 commonTest：这些断言只依赖契约类型与标准库，iOS/Native 目标也要编译通过。
 */
class FingeringSolverContractTest {

    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()

    @Test
    fun solveProducesWellFormedCandidates() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(
            measures = 8,
            revision = 7,
            existingFingering = mapOf("n1-3-2" to Triple(5, 3, 3)),
        )
        val result = solver.solve(
            timeline,
            kb,
            SolveOptions(
                beam_width = 64,
                max_candidates = 3,
                locked_note_ids = setOf("n1-3-2"),
                time_budget_ms = 5_000,
            ),
        )

        assertEquals(7, result.timeline_revision)
        assertEquals(result.candidates.size, result.candidate_count)
        assertTrue(result.candidate_count in 1..3, "候选数必须在 1..3：${result.candidate_count}")
        assertEquals(1, result.selected_candidate_rank)
        assertEquals(listOf("n1-3-2"), result.locked_note_ids.toList())
        assertTrue(result.unsolvable.isEmpty())
        assertEquals(
            result.candidates.indices.map { it + 1 },
            result.candidates.map { it.candidate_rank },
            "候选 rank 必须从 1 起升序且不重复",
        )

        val soundingLinearIndices = timeline.events.filter { it.pitch_midi != null }
            .map { it.linear_index }
        for (candidate in result.candidates) {
            assertEquals(soundingLinearIndices.size, candidate.assignments.size)
            assertEquals(
                soundingLinearIndices,
                candidate.assignments.map { it.linear_index },
                "assignment 必须与时间轴同序、每个发声事件恰好一条",
            )
            // assignment.total_cost 是「到该事件为止的累计代价」，所以最后一个音等于候选总代价，
            // 且序列单调不减。
            assertEquals(
                candidate.total_cost,
                candidate.assignments.last().total_cost,
                1e-9,
            )
            var previous = 0.0
            for (assignment in candidate.assignments) {
                assertTrue(
                    assignment.total_cost + 1e-12 >= previous,
                    "逐音累计代价必须单调不减",
                )
                previous = assignment.total_cost
            }
            for (assignment in candidate.assignments) {
                assertEquals(result.algo_version, assignment.algo_version)
                assertEquals(candidate.candidate_rank, assignment.candidate_rank)
                assertTrue(assignment.rule_violations.isEmpty(), "硬约束违反必须为空")
                assertTrue(!assignment.user_modified, "solve 不应产生 user_modified")
                val cost = assignment.cost_breakdown
                assertTrue(cost.move >= 0.0 && cost.stretch >= 0.0 && cost.hold >= 0.0)
                assertTrue(cost.melody >= 0.0 && cost.righthand >= 0.0 && cost.barre >= 0.0)
                assertTrue(cost.position >= 0.0)
                assertTrue(cost.details.isNotEmpty(), "代价明细不能为空")
                assertTrue(
                    cost.details.all { it.kind in SEVEN_KEYS && it.description.isNotBlank() },
                    "代价明细的 kind 必须是七键之一",
                )
                assertNotNull(assignment.hand_shape_id)
            }
        }

        // 锁定音在每条候选里都必须是原值（5 弦 3 品、⓷）。
        for (candidate in result.candidates) {
            val locked = candidate.assignments.first { it.note_id == "n1-3-2" }
            assertEquals(5, locked.string_id)
            assertEquals(3, locked.fret)
            assertEquals(3, locked.left_finger)
        }

        // 三个候选必须真的不同（不是同一解的抖动）。
        val signatures = result.candidates.map { candidate ->
            candidate.assignments.map { "${it.note_id}:${it.string_id}/${it.fret}/${it.left_finger}" }
                .joinToString(";")
        }
        assertEquals(signatures.size, signatures.distinct().size, "候选之间不能逐音相同")
    }

    @Test
    fun solveIsDeterministic() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 6)
        val options = SolveOptions(max_candidates = 3, beam_width = 64, time_budget_ms = 5_000)
        val first = solver.solve(timeline, kb, options)
        val second = solver.solve(timeline, kb, options)
        assertEquals(first, second, "同输入同输出（含浮点累加顺序与束内排序）")

        val otherInstance = FingeringSolverImpl().solve(timeline, kb, options)
        assertEquals(first, otherInstance, "不同实例也必须给同样结果")
    }

    @Test
    fun solveFailsWhenLockedNoteHasNoExistingFingering() {
        val timeline = ContractTimelineFixture.timeline(
            listOf(
                ContractTimelineFixture.note("a", 0, 0, 480, 48),
                ContractTimelineFixture.note("b", 0, 480, 480, 55),
            ),
        )
        assertFailsWith<ContractPreconditionException> {
            solver.solve(
                timeline,
                kb,
                SolveOptions(locked_note_ids = setOf("a"), time_budget_ms = 5_000),
            )
        }
    }

    @Test
    fun solveReportsUnsolvableWhenLockCannotBeKept() {
        val timeline = ContractTimelineFixture.timeline(
            listOf(
                // 48 = C3：不可能出现在 1 弦 0 品（E4）；锁定值与音高矛盾。
                ContractTimelineFixture.note(
                    "a",
                    0,
                    0,
                    480,
                    48,
                    existingFingering = Triple(1, 0, null),
                ),
                ContractTimelineFixture.note("b", 0, 480, 480, 55),
            ),
        )
        val result = solver.solve(
            timeline,
            kb,
            SolveOptions(locked_note_ids = setOf("a"), time_budget_ms = 5_000),
        )
        assertTrue(result.candidates.isEmpty(), "锁不住时不能返回候选")
        assertTrue(result.unsolvable.isNotEmpty(), "锁不住时必须报告 unsolvable")
        assertEquals(0, result.selected_candidate_rank)
        assertEquals(0, result.candidate_count)
    }

    @Test
    fun resolveLocalRespectsUserModifiedAndWindow() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 8, revision = 3)
        val prev = solver.solve(
            timeline,
            kb,
            SolveOptions(max_candidates = 1, time_budget_ms = 5_000),
        )
        // 隐式锁：用户改过第 0 小节第 1 个音，但没加入 locked_note_ids。
        val userModifiedId = "n1-0-1"
        val modified = prev.copy(
            candidates = prev.candidates.map { candidate ->
                candidate.copy(
                    assignments = candidate.assignments.map { assignment ->
                        if (assignment.note_id == userModifiedId) {
                            assignment.copy(user_modified = true)
                        } else {
                            assignment
                        }
                    },
                )
            },
        )
        val dirty = timeline.events.first { it.note_id == "n1-4-1" }.linear_index

        val result = solver.resolveLocal(timeline, modified, listOf(dirty))

        assertTrue(
            result.candidates.isNotEmpty(),
            "局部重算至少要返回一条候选",
        )
        assertEquals(1, result.selected_candidate_rank)
        assertTrue(
            result.locked_note_ids.contains(userModifiedId),
            "user_modified 必须进入输出 locks",
        )
        val before = modified.candidates.first().assignments.associateBy { it.note_id }
        val after = result.candidates.first().assignments.associateBy { it.note_id }
        assertEquals(before.keys, after.keys, "局部重算不能丢音或多音")
        assertEquals(
            before.getValue(userModifiedId),
            after.getValue(userModifiedId),
            "user_modified 的 assignment 必须逐字段不变",
        )
        // 窗口 = dirty 所在小节 ± 2 = 2..6；小节 0/1/7 必须逐字段不变。
        for (noteId in listOf("n1-0-2", "n1-1-4", "n1-7-3")) {
            assertEquals(
                before.getValue(noteId),
                after.getValue(noteId),
                "$noteId 在窗口外，必须逐字段不变",
            )
        }
        // 输出必须仍覆盖每个发声事件。
        assertEquals(before.size, after.size)
        for (assignment in after.values) {
            assertTrue(assignment.rule_violations.isEmpty())
        }
    }

    @Test
    fun resolveLocalKeepsExplicitLocksAndWindowShape() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 8, revision = 5)
        val solved = solver.solve(
            timeline,
            kb,
            SolveOptions(max_candidates = 1, time_budget_ms = 5_000),
        )
        val lockedNote = solved.candidates.first().assignments.first { it.note_id == "n1-4-1" }
        val prev = solved.copy(locked_note_ids = setOf(lockedNote.note_id))
        // 改同一小节里的另一个音（窗口内、但不在锁定和弦里）。
        val dirty = timeline.events.first { it.note_id == "n1-4-3" }.linear_index

        val result = solver.resolveLocal(timeline, prev, listOf(dirty))
        val after = result.candidates.first().assignments.associateBy { it.note_id }
        val lockedAfter = after.getValue(lockedNote.note_id)
        assertEquals(lockedNote.string_id, lockedAfter.string_id)
        assertEquals(lockedNote.fret, lockedAfter.fret)
        assertEquals(lockedNote.left_finger, lockedAfter.left_finger)
        assertEquals(lockedNote.position, lockedAfter.position)
        assertTrue(result.locked_note_ids.contains(lockedNote.note_id))
    }

    @Test
    fun resolveLocalWithEmptyDirtyReturnsPreviousInstance() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4)
        val prev = solver.solve(timeline, kb, SolveOptions(max_candidates = 1, time_budget_ms = 5_000))
        val result = solver.resolveLocal(timeline, prev, emptyList())
        assertTrue(result === prev, "dirty 为空必须原样返回，不重算")
    }

    @Test
    fun resolveLocalRejectsStaleRevisionAndBadDirty() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4, revision = 2)
        val prev = solver.solve(timeline, kb, SolveOptions(max_candidates = 1, time_budget_ms = 5_000))
        assertFailsWith<ContractPreconditionException> {
            solver.resolveLocal(timeline, prev.copy(timeline_revision = 99), listOf(0))
        }
        assertFailsWith<ContractPreconditionException> {
            solver.resolveLocal(timeline, prev, listOf(10_000))
        }
    }

    @Test
    fun solveThrowsWhenBudgetExceeded() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 40)
        val error = assertFailsWith<BudgetExceededException> {
            solver.solve(
                timeline,
                kb,
                SolveOptions(beam_width = 64, max_candidates = 3, time_budget_ms = 1),
            )
        }
        assertEquals("solve", error.contract)
        assertEquals(1, error.budget_ms)
    }

    @Test
    fun solveThrowsWhenCancelled() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4)
        val cancelled = CancellationToken { true }
        assertFailsWith<ContractCancelledException> {
            solver.solve(
                timeline,
                kb,
                SolveOptions(cancellation = cancelled, time_budget_ms = 5_000),
            )
        }
    }

    @Test
    fun resolveLocalStaysWithinBudget() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 8, revision = 8)
        val prev = solver.solve(timeline, kb, SolveOptions(max_candidates = 1, time_budget_ms = 5_000))
        val dirty = timeline.events.first { it.note_id == "n1-4-2" }.linear_index
        // 预算由 FingeringSolverSettings.localTimeBudgetMs=120 控制；返回即代表没超。
        val result = solver.resolveLocal(timeline, prev, listOf(dirty))
        assertTrue(result.candidates.isNotEmpty())
    }

    @Test
    fun unsolvableNoteIsReportedNotSilentlyDropped() {
        val timeline = ContractTimelineFixture.timeline(
            listOf(
                // MIDI 30 低于古典吉他可发声下限 40。
                ContractTimelineFixture.note("low", 0, 0, 480, 30),
                ContractTimelineFixture.note("ok", 0, 480, 480, 55),
            ),
        )
        val result = solver.solve(timeline, kb, SolveOptions(time_budget_ms = 5_000))
        assertTrue(result.candidates.isEmpty())
        assertEquals(1, result.unsolvable.size)
        assertEquals("low", result.unsolvable.first().note_id)
        assertEquals(BeamFingeringSolver.NO_COMBINATION, result.unsolvable.first().reason)
        assertEquals(0, result.selected_candidate_rank)
    }

    @Test
    fun singleCandidateSettingIsHonoured() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4)
        val result = solver.solve(
            timeline,
            kb,
            SolveOptions(max_candidates = 1, time_budget_ms = 5_000),
        )
        assertEquals(1, result.candidate_count)
        assertEquals(1, result.candidates.size)
    }

    @Test
    fun assignmentsKeepRightHandPlaceholderAndTieRules() {
        // 两个音用延音连起来：起点 is_hold=true，纯终点没有 assignment。
        val events = listOf(
            ContractTimelineFixture.note("a", 0, 0, 960, 55, tieStart = true),
            ContractTimelineFixture.note("b", 0, 960, 480, 55, tieStop = true),
            ContractTimelineFixture.note("c", 0, 1440, 480, 60),
        )
        val timeline = ContractTimelineFixture.timeline(events)
        val result = solver.solve(timeline, kb, SolveOptions(max_candidates = 1, time_budget_ms = 5_000))
        assertEquals(2, result.candidates.first().assignments.size, "纯延音终点不产生 assignment")
        val hold = result.candidates.first().assignments.first { it.note_id == "a" }
        assertTrue(hold.is_hold, "延音起点必须 is_hold=true")
        for (assignment in result.candidates.first().assignments) {
            assertTrue(
                assignment.right_finger == null || assignment.right_finger in setOf("p", "i", "m", "a"),
                "右手必须是 p/i/m/a 或 null",
            )
        }
    }

    private companion object {
        val SEVEN_KEYS = setOf("move", "stretch", "hold", "melody", "righthand", "barre", "position")

        fun FingeringResult.debug(): String =
            "candidates=${candidates.size}, unsolvable=$unsolvable"
    }
}

@Suppress("unused")
private fun assignmentFields(assignment: FingeringAssignment): List<Any?> = listOf(
    assignment.note_id,
    assignment.linear_index,
    assignment.chord_id,
    assignment.string_id,
    assignment.fret,
    assignment.left_finger,
    assignment.right_finger,
    assignment.barre_group_id,
    assignment.hand_shape_id,
    assignment.position,
    assignment.is_hold,
    assignment.is_slide,
    assignment.candidate_rank,
    assignment.total_cost,
    assignment.cost_breakdown,
    assignment.rule_violations,
    assignment.user_modified,
    assignment.algo_version,
)
