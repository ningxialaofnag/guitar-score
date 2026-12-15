package com.guitarscore.core.fingering

import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 路线 H-32：反复展开后，同一小节在两遍中的指法必须一致。
 *
 * 引擎口径：同一个 `note_id` 在时间轴里出现多次时，后续出现的 (弦, 品, 左手手指)
 * 必须与首次出现一致——「用户不应看到同一段音乐有两套指法」。右手是左手的后置 pass，
 * 它按 `note_id` 取指法，所以左手一致后两端右手指也一致。
 *
 * 覆盖四层：
 * 1. 引擎搜索真的把这当硬约束：两遍的连音分别把同一个音逼到 1 弦与 5 弦时判无解，
 *    改掉共享 id 后同一段音乐有解（证明不是物理上无解）；
 * 2. 契约入口：反复时间轴上同 `note_id` 的两遍逐音一致；
 * 3. 反复里的连音按「起点 → 下一个端点」配对，而不是相邻出现乱配到下一遍；
 * 4. 反复里的延音起点按 `linear_index` 取位置，不会把前一遍的延音起点指到后一遍。
 */
class RepeatConsistencyTest {

    private val engine = BeamFingeringSolver()
    private val settings = BeamSearchSettings(beamWidth = 64, maxCandidates = 3, timeBudgetMs = 5_000)
    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()

    private fun solve(timeline: LinearTimeline): FingeringResult = solver.solve(
        timeline,
        kb,
        SolveOptions(beam_width = 64, max_candidates = 3, time_budget_ms = 5_000),
    )

    private fun singleNoteChord(onsetMs: Double, noteId: String, midi: Int): FingeringChord = FingeringChord(
        onsetMs = onsetMs,
        durationMs = 500.0,
        measureIndex = 0,
        chordId = null,
        notes = listOf(FingeringNote(noteId = noteId, linearIndex = 0, midi = midi)),
    )

    /**
     * 同一段音乐两遍：`X(E4) → Y(G#5) → X(E4) → Z(A2)`，两条连音把 X 分别与 Y、Z 绑在一起。
     *
     * Y=80 只能落在 1 弦 16 品，Z=45 只能落在 5 或 6 弦；X=64 要同弦才能满足连音。
     * 于是第一遍的 X 只能上 1 弦，第二遍的 X 只能上 5 弦——共享 `note_id` 时 H-32
     * 要求两遍相同，直接无解；把两遍改成不同 `note_id` 后应当有解。
     */
    private fun conflictingSlurProblem(firstId: String, secondId: String): FingeringProblem =
        FingeringProblem(
            chords = listOf(
                singleNoteChord(0.0, firstId, 64),
                singleNoteChord(1_000.0, "y", 80),
                singleNoteChord(2_000.0, secondId, 64),
                singleNoteChord(3_000.0, "z", 45),
            ),
            slurs = listOf(
                FingeringSlur(0, 0, 1, 0, SlurKind.LEGATO),
                FingeringSlur(2, 0, 3, 0, SlurKind.LEGATO),
            ),
        )

    @Test
    fun repeatedNoteIdWithConflictingSlursIsUnsolvable() {
        val repeated = engine.solve(
            conflictingSlurProblem(firstId = "x", secondId = "x"),
            settings,
        )
        assertTrue(
            repeated.candidates.isEmpty(),
            "H-32：同一个 note_id 两遍必须同弦，而两遍连音分别要求 1 弦与 5 弦，应判无解",
        )
        assertTrue(repeated.unsolvable.isNotEmpty(), "无解必须报出来，不能静默返回空候选")

        // 负向对照：两遍用不同 note_id（不把它当反复）时同一段音乐有解，
        // 否则无解的原因就不是反复一致性。
        val distinct = engine.solve(
            conflictingSlurProblem(firstId = "x1", secondId = "x2"),
            settings,
        )
        assertTrue(distinct.candidates.isNotEmpty(), "不共享 note_id 时同一段音乐应有解")
        val notes = distinct.candidates.first().notes
        val first = notes.first { it.noteId == "x1" }
        val second = notes.first { it.noteId == "x2" }
        assertTrue(
            first.stringNumber != second.stringNumber,
            "对照组的两遍 X 应被迫落在不同弦（1 弦 vs 5 弦），实际 " +
                "${first.stringNumber} 弦 / ${second.stringNumber} 弦",
        )
    }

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

    @Test
    fun repeatedPassesShareOneFingeringForEachNote() {
        val result = solve(repeatedArpeggioTimeline())
        assertTrue(result.candidates.isNotEmpty(), "两遍各三个音的反复应能求解")
        for (candidate in result.candidates) {
            for (noteId in listOf("a", "b", "c")) {
                val placements = candidate.assignments
                    .filter { it.note_id == noteId }
                    .map {
                        listOf(it.string_id, it.fret, it.left_finger, it.right_finger)
                    }
                assertEquals(2, placements.size, "$noteId 应在两遍里各出现一次")
                assertEquals(
                    1,
                    placements.distinct().size,
                    "$noteId 两遍的指法必须一致，实际 $placements",
                )
            }
        }
    }

    private fun repeatedSlurTimeline(): LinearTimeline {
        val events = ArrayList<Event>()
        for (pass in 0..1) {
            for (index in 0..1) {
                val order = pass * 2 + index
                events += ContractTimelineFixture.note(
                    noteId = if (index == 0) "a" else "b",
                    measureIndex = 0,
                    onsetTick = order * 480L,
                    durationTick = 480L,
                    midi = if (index == 0) 48 else 55,
                    slurIds = listOf("s1"),
                )
            }
        }
        // 契约保证 slur_kinds 只填在起点；夹具按 note_id 查表，所以两遍的 a 都带种类。
        return ContractTimelineFixture.timeline(
            events,
            slurKinds = mapOf("a" to mapOf("s1" to SlurKind.LEGATO)),
        )
    }

    @Test
    fun repeatedSlurIdsArePairedWithinEachPass() {
        val result = solve(repeatedSlurTimeline())
        assertTrue(result.candidates.isNotEmpty(), "两遍相同的连音应能求解")
        for (candidate in result.candidates) {
            val firstPass = candidate.assignments.filter { it.linear_index in 0..1 }
            val secondPass = candidate.assignments.filter { it.linear_index in 2..3 }
            assertEquals(2, firstPass.size)
            assertEquals(2, secondPass.size)
            assertEquals(
                firstPass.map { it.string_id }.distinct().size,
                1,
                "第一遍的连音两端必须同弦：${firstPass.map { it.string_id }}",
            )
            assertEquals(
                secondPass.map { it.string_id }.distinct().size,
                1,
                "第二遍的连音两端必须同弦：${secondPass.map { it.string_id }}",
            )
        }
    }

    private fun repeatedTieTimeline(): LinearTimeline {
        val half = ContractTimelineFixture.TPQ.toLong()
        return ContractTimelineFixture.timeline(
            listOf(
                ContractTimelineFixture.note(
                    noteId = "a", measureIndex = 0, onsetTick = 0, durationTick = half,
                    midi = 48, tieStart = true,
                ),
                ContractTimelineFixture.note(
                    noteId = "b", measureIndex = 0, onsetTick = half, durationTick = half,
                    midi = 48, tieStop = true,
                ),
                ContractTimelineFixture.note(
                    noteId = "a", measureIndex = 0, onsetTick = 2 * half, durationTick = half,
                    midi = 48, tieStart = true,
                ),
                ContractTimelineFixture.note(
                    noteId = "b", measureIndex = 0, onsetTick = 3 * half, durationTick = half,
                    midi = 48, tieStop = true,
                ),
            ),
        )
    }

    @Test
    fun repeatedTieStopsPairWithTheirOwnPass() {
        val result = solve(repeatedTieTimeline())
        assertTrue(result.candidates.isNotEmpty(), "两遍相同的延音应能求解")
        for (candidate in result.candidates) {
            val held = candidate.assignments.filter { it.note_id == "a" }
            assertEquals(2, held.size, "两遍的延音起点各有一条 assignment")
            assertEquals(
                1,
                held.map { Triple(it.string_id, it.fret, it.left_finger) }.distinct().size,
                "两遍延音起点的指法必须一致",
            )
            assertTrue(held.all { it.is_hold }, "延音起点必须 is_hold")
            assertTrue(
                candidate.assignments.none { it.note_id == "b" },
                "纯延音终点不产生 assignment",
            )
        }
    }
}
