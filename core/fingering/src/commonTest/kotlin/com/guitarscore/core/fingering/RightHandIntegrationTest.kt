package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 右手接进求解器之后的集成测试（T-0204）。
 *
 * 这些断言只有经过 `FingeringSolverImpl` 才成立——右手是左手的**后置 pass**，
 * 引擎层（`BeamFingeringSolver`）故意不产出右手，所以校验必须落在契约结果上：
 *
 * 1. 每个需要拨的音都有合法手指（F-03 的「非连音目标不能为 null」）；
 * 2. 同一事件里 i/m/a 不重复（契约 H12）；
 * 3. 连音目标必须为 null、源音必须有手指（F-03）；
 * 4. 锁定音的右手保持导入谱里的原值（契约 H4 显式要求「右手也不许改」）；
 * 5. `resolveLocal` 窗口外的右手逐字段不变。
 */
class RightHandIntegrationTest {

    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()

    private fun solve(timeline: com.guitarscore.contract.LinearTimeline): FingeringResult =
        solver.solve(
            timeline,
            kb,
            SolveOptions(
                beam_width = 64,
                max_candidates = 3,
                time_budget_ms = 5_000,
            ),
        )

    @Test
    fun everyPluckedNoteGetsALegalRightHandFinger() {
        val result = solve(ContractTimelineFixture.arpeggioTimeline(measures = 4))
        assertTrue(result.candidates.isNotEmpty())
        for (candidate in result.candidates) {
            for (assignment in candidate.assignments) {
                assertNotNull(
                    assignment.right_finger,
                    "${assignment.note_id} 需要拨弦却没有右手手指（F-03）",
                )
                assertTrue(
                    assignment.right_finger in setOf("p", "i", "m", "a"),
                    "非法右手手指：${assignment.right_finger}",
                )
            }
        }
    }

    @Test
    fun sameOnsetNeverRepeatsFreeFingers() {
        val result = solve(ContractTimelineFixture.arpeggioTimeline(measures = 4))
        for (candidate in result.candidates) {
            val byOnset = candidate.assignments.groupBy { it.linear_index / 4 }
            for ((_, group) in byOnset) {
                val free = group.mapNotNull { it.right_finger }.filter { it != "p" }
                assertEquals(free.size, free.toSet().size, "同一和弦内 i/m/a 不得重复（H12）：$free")
            }
        }
    }

    @Test
    fun bassStringsAreMostlyPlayedByTheThumb() {
        val result = solve(ContractTimelineFixture.arpeggioTimeline(measures = 4))
        val first = result.candidates.first()
        val bass = first.assignments.filter { it.string_id >= 4 }
        assertTrue(bass.isNotEmpty())
        val byThumb = bass.count { it.right_finger == "p" }
        assertTrue(
            byThumb.toDouble() / bass.size >= 0.9,
            "低音弦应当以 p 为主：$byThumb/${bass.size}",
        )
    }

    @Test
    fun slurTargetHasNoRightHandFingerButItsSourceDoes() {
        // 两个同弦同品的音用一条连音线连起来（击弦/勾弦）：目标音由左手完成，右手不拨。
        val events = listOf(
            ContractTimelineFixture.note(
                noteId = "n1-0-1",
                measureIndex = 0,
                onsetTick = 0,
                durationTick = 480,
                midi = 55,
                slurIds = listOf("slur-1"),
            ),
            ContractTimelineFixture.note(
                noteId = "n1-0-2",
                measureIndex = 0,
                onsetTick = 480,
                durationTick = 480,
                midi = 55,
                slurIds = listOf("slur-1"),
            ),
            ContractTimelineFixture.note(
                noteId = "n1-0-3",
                measureIndex = 0,
                onsetTick = 960,
                durationTick = 480,
                midi = 55,
                slurIds = listOf("slur-1"),
            ),
        )
        val result = solve(ContractTimelineFixture.timeline(events))
        val assignments = result.candidates.first().assignments.associateBy { it.note_id }
        assertNotNull(assignments["n1-0-1"]!!.right_finger, "连音源音必须有右手手指")
        assertEquals(null, assignments["n1-0-2"]!!.right_finger, "连音目标必须是 null（F-03）")
        assertEquals(null, assignments["n1-0-3"]!!.right_finger, "连音目标必须是 null（F-03）")
    }

    @Test
    fun lockedNoteKeepsItsImportedRightHandFinger() {
        // 两个连续的 1 弦空弦音：算法默认会 a-m 交替；把第二个音锁成 a 后必须保持。
        val events = listOf(
            ContractTimelineFixture.note(
                noteId = "n1-0-1",
                measureIndex = 0,
                onsetTick = 0,
                durationTick = 480,
                midi = 64,
            ),
            ContractTimelineFixture.note(
                noteId = "n1-0-2",
                measureIndex = 0,
                onsetTick = 480,
                durationTick = 480,
                midi = 64,
                existingFingering = Triple(1, 0, null),
                existingRightFinger = "a",
            ),
        )
        val timeline = ContractTimelineFixture.timeline(events)
        val result = solver.solve(
            timeline,
            kb,
            SolveOptions(
                beam_width = 64,
                max_candidates = 1,
                locked_note_ids = setOf("n1-0-2"),
                time_budget_ms = 5_000,
            ),
        )
        val assignment = result.candidates.first().assignments.associateBy { it.note_id }
        assertEquals("a", assignment["n1-0-2"]!!.right_finger, "锁定音的右手必须保持原值（H4）")
    }

    @Test
    fun resolveLocalKeepsRightHandOutsideTheWindow() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 12, revision = 3)
        val options = SolveOptions(beam_width = 64, max_candidates = 1, time_budget_ms = 5_000)
        val previous = solver.solve(timeline, kb, options)
        val dirty = listOf(24) // 第 7 小节第一个音（每小节 4 个事件）
        val updated = solver.resolveLocal(timeline, previous, dirty)

        val before = previous.candidates.first().assignments.associateBy { it.note_id }
        val after = updated.candidates.first().assignments.associateBy { it.note_id }
        assertEquals(before.keys, after.keys)
        for ((noteId, assignment) in before) {
            val windowMeasure = assignment.linear_index / 4
            // 窗口 = dirty 所在小节 ± 2；窗口外的音（含右手）必须逐字段不变。
            if (windowMeasure in 4..8) continue
            assertEquals(
                assignment.right_finger,
                after.getValue(noteId).right_finger,
                "$noteId 在窗口外，右手不该被改动（H4）",
            )
        }
    }

    @Test
    fun runningTheRightHandPassTwiceIsIdempotent() {
        // resolveLocal 会先把 prev 与重算结果合并、再整体跑一遍右手 pass，
        // 所以「对已经填过右手的结果再跑一次」必须逐字段不变，否则每次局部重算
        // 都会让窗口外的右手漂移。
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 6, revision = 5)
        val once = solve(timeline)
        val pass = com.guitarscore.core.righthand.RightHandPass(
            com.guitarscore.core.righthand.RightHandPassOptions(
                tempoBpm = 120.0,
                ticksPerQuarter = ContractTimelineFixture.TPQ,
            ),
        )
        val twice = pass.apply(timeline, once).result
        assertEquals(
            once.candidates.map { candidate -> candidate.assignments.map { it.right_finger } },
            twice.candidates.map { candidate -> candidate.assignments.map { it.right_finger } },
            "右手 pass 必须是幂等的",
        )
        assertEquals(once.algo_version, twice.algo_version, "algo_version 不能重复追加后缀")
    }

    @Test
    fun algoVersionRecordsTheRightHandPass() {
        val result = solve(ContractTimelineFixture.arpeggioTimeline(measures = 2))
        assertTrue(
            result.algo_version.endsWith("+righthand-dp/1.0.0"),
            "algo_version 必须记录右手 pass 的版本（可复现）：${result.algo_version}",
        )
        for (candidate in result.candidates) {
            for (assignment in candidate.assignments) {
                assertEquals(result.algo_version, assignment.algo_version)
            }
        }
    }
}
