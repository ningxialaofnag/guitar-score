package com.guitarscore.core.fingering

import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * H-32 后续：反复谱（同一 `note_id` 在展开后的时间轴里出现多次）必须能进入指法编辑与局部重算。
 *
 * 之前的实现按 `note_id` 建表：`resolveLocal` 明确拒绝 `prev` 里出现重复 `note_id`，
 * `FingeringEditSession` 的 assignment 映射也会把两遍合并成一个，编辑时只改到最后一遍的
 * `linear_index`。本测试把「编辑一个反复音」的口径钉死：
 *
 * 1. `resolveLocal` 接受含重复 `note_id` 的 `prev`，输出仍按每个 `linear_index` 各一条；
 * 2. 编辑一个反复音，两遍同时生效（H-32：用户不应看到两套指法），其余音的两遍身份不被压扁；
 * 3. 锁定/解锁/整段重算在反复谱上保持每遍一条 assignment，且两遍指法一致。
 */
class RepeatEditingTest {

    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()

    private fun solve(timeline: LinearTimeline): FingeringResult = solver.solve(
        timeline,
        kb,
        SolveOptions(beam_width = 64, max_candidates = 3, time_budget_ms = 5_000),
    )

    /** 同一段分解和弦两遍：`a(C3) → b(G3) → c(C4)`，两遍共享 `note_id`。 */
    private fun repeatedArpeggioTimeline(): LinearTimeline {
        val ids = listOf("a", "b", "c")
        val midis = listOf(48, 55, 60)
        val events = ArrayList<Event>()
        for (pass in 0..1) {
            for (index in ids.indices) {
                val order = pass * ids.size + index
                events += ContractTimelineFixture.note(
                    noteId = ids[index],
                    measureIndex = 0,
                    onsetTick = order * 480L,
                    durationTick = 480L,
                    midi = midis[index],
                )
            }
        }
        return ContractTimelineFixture.timeline(events)
    }

    private fun assertOnePerPass(result: FingeringResult, label: String) {
        val primary = result.candidates.first()
        assertEquals(
            primary.assignments.size,
            primary.assignments.map { it.linear_index }.distinct().size,
            "$label：每个 linear_index 只能有一条 assignment",
        )
        assertEquals(
            primary.assignments.map { it.linear_index }.sorted(),
            primary.assignments.map { it.linear_index },
            "$label：assignment 必须按 linear_index 升序",
        )
        for (noteId in listOf("a", "b", "c")) {
            val placements = primary.assignments.filter { it.note_id == noteId }
            assertEquals(2, placements.size, "$label：$noteId 应在两遍里各出现一次")
            assertEquals(
                1,
                placements.map { Triple(it.string_id, it.fret, it.left_finger) }.distinct().size,
                "$label：$noteId 两遍指法必须一致，实际 " +
                    placements.map { "${it.linear_index}@${it.string_id}/${it.fret}/${it.left_finger}" },
            )
        }
    }

    @Test
    fun resolveLocalAcceptsRepeatedResultAndKeepsEveryOccurrence() {
        val timeline = repeatedArpeggioTimeline()
        val solved = solve(timeline)
        assertTrue(solved.candidates.isNotEmpty(), "反复分解和弦应能求解")

        val resolved = solver.resolveLocal(timeline, solved, listOf(0))

        assertOnePerPass(resolved, "resolveLocal")
        assertEquals(
            solved.candidates.first().assignments.map { it.linear_index }.sorted(),
            resolved.candidates.first().assignments.map { it.linear_index }.sorted(),
            "局部重算不能丢掉任何一遍的 assignment",
        )
    }

    @Test
    fun editingARepeatedNoteUpdatesBothPasses() {
        val timeline = repeatedArpeggioTimeline()
        val solved = solve(timeline)
        val session = FingeringEditSession(timeline, solved)
        val current = session.assignmentFor("a")
        assertNotNull(current, "求解结果里应有 a 的指法")
        val target = session.optionsFor("a").firstOrNull {
            it.stringNumber != current.string_id || it.fret != current.fret
        }
        assertNotNull(target, "C3 在吉他上应有别的可选位置")

        val outcome = session.apply(
            FingeringEdit(
                noteId = "a",
                stringNumber = target.stringNumber,
                fret = target.fret,
                leftFinger = target.leftFinger,
            ),
        )
        assertTrue(
            outcome is EditOutcome.Applied,
            "反复谱上编辑一个音应被接受，实际 $outcome",
        )

        val primary = outcome.result.candidates.first()
        val edited = primary.assignments.filter { it.note_id == "a" }
        assertEquals(2, edited.size, "两遍的 a 都要更新")
        assertTrue(
            edited.all { it.string_id == target.stringNumber && it.fret == target.fret },
            "两遍的 a 都应落在目标位置，实际 " +
                edited.map { "${it.linear_index}@${it.string_id}/${it.fret}" },
        )
        assertEquals(2, edited.map { it.linear_index }.distinct().size, "两遍的 linear_index 不能被压成一个")
        assertTrue(edited.all { it.user_modified }, "两遍都要标记为用户改过")
        assertEquals(
            1,
            edited.map { it.right_finger }.distinct().size,
            "两遍的右手也保持一致",
        )
        assertOnePerPass(outcome.result, "编辑后")
        assertTrue(
            primary.assignments.filter { it.note_id != "a" }
                .filter { it.linear_index >= 3 }
                .none { it.user_modified },
            "未被编辑的音不能连带变成 user_modified",
        )
    }

    @Test
    fun lockUnlockAndReSolveAllWorkOnRepeatedScore() {
        val timeline = repeatedArpeggioTimeline()
        val solved = solve(timeline)
        val session = FingeringEditSession(timeline, solved)

        session.lock("a")
        assertTrue(session.isLocked("a"), "锁定应按 note_id 对两遍同时生效")
        val resolved = session.reSolveAll()
        assertOnePerPass(resolved, "锁定时整段重算")
        val lockedA = resolved.candidates.first().assignments.filter { it.note_id == "a" }
        assertEquals(2, lockedA.size, "锁定的 a 在两遍都应有 assignment")
        assertTrue(lockedA.all { !it.user_modified }, "显式锁定不等于用户改过")

        session.unlock("a")
        assertTrue(!session.isLocked("a"), "解锁后不再锁定")
        val unlocked = session.reSolveAll()
        assertOnePerPass(unlocked, "解锁后整段重算")
    }
}
