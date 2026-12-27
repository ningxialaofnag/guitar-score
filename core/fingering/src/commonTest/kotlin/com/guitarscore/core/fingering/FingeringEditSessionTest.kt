package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.SolveOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 指法编辑与锁定（T-0305）的行为断言。
 *
 * 卡上的交付物就是一句「**重算不覆盖**」——所以这里最重要的不是「编辑能生效」，而是
 * 「编辑之后，任何一次重算都动不了它；解除锁定之后，重算能把它动回来」。后者是前者的
 * **非空洞证据**：如果锁形同虚设、重算本来也不会碰它，那「不变」这条断言就什么都没证明。
 *
 * 每个用例都同时检查三件事：
 * 1. 被编辑/锁定的音逐字段不变（弦、品、左手、把位、手型）；
 * 2. 结果里**没有丢音、没有多音**，且没有硬约束违反；
 * 3. 该变的地方确实变了（`neighborsRecomputed` 或对比 `before != after`）。
 */
class FingeringEditSessionTest {

    private val solver = FingeringSolverImpl()
    private val kb = FakeKbHandle()

    @Test
    fun applyKeepsUserValueAndMarksItLocked() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 8, revision = 3)
        val session = FingeringEditSession(timeline, solve(timeline))
        val noteId = "n1-2-1"
        val target = session.optionsFor(noteId).first { !it.isCurrent }

        val outcome = session.apply(
            FingeringEdit(noteId, target.stringNumber, target.fret, target.leftFinger),
        )

        val applied = assertIs<EditOutcome.Applied>(outcome, "合法编辑必须被接受")
        val assignment = assertNotNull(applied.result.candidates.first().assignments
            .firstOrNull { it.note_id == noteId })
        assertEquals(target.stringNumber, assignment.string_id, "弦号必须等于用户要求")
        assertEquals(target.fret, assignment.fret, "品位必须等于用户要求")
        assertEquals(target.leftFinger?.number, assignment.left_finger, "左手手指必须等于用户要求")
        assertTrue(assignment.user_modified, "用户改过的音必须标记 user_modified")
        assertTrue(session.isLocked(noteId), "用户改过的音必须进入生效锁")
        assertTrue(applied.result.locked_note_ids.contains(noteId), "输出结果必须声明该音已锁")
        assertIntact(applied.result, timeline.events.size)
    }

    @Test
    fun userEditSurvivesNeighborEditAndFullReSolve() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 8, revision = 4)
        val session = FingeringEditSession(timeline, solve(timeline))
        val editedId = "n1-1-3"
        val target = session.optionsFor(editedId).first { !it.isCurrent }
        assertIs<EditOutcome.Applied>(
            session.apply(FingeringEdit(editedId, target.stringNumber, target.fret, target.leftFinger)),
        )
        val pinned = assertNotNull(session.assignmentFor(editedId))

        // ① 改一条远处的音（窗口重叠：同在 5 小节内，必须让求解器动起来）。
        val nearId = "n1-2-2"
        val nearTarget = session.optionsFor(nearId).firstOrNull { !it.isCurrent }
        assertNotNull(nearTarget, "同小节附近必须至少有一个可选指法")
        assertIs<EditOutcome.Applied>(
            session.apply(FingeringEdit(nearId, nearTarget.stringNumber, nearTarget.fret, nearTarget.leftFinger)),
        )
        assertEquals(pinned, session.assignmentFor(editedId), "邻音重算不得覆盖已编辑的音")

        // ② 整段重算：所有没被锁住的音重解一遍，编辑过的仍然不动。
        val reSolved = session.reSolveAll()
        assertEquals(pinned, session.assignmentFor(editedId), "整段重算不得覆盖已编辑的音")
        assertTrue(reSolved.locked_note_ids.contains(editedId))
        assertIntact(reSolved, timeline.events.size)
    }

    @Test
    fun explicitLockSurvivesFullReSolve() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 6, revision = 5)
        val solved = solve(timeline)
        // 手工把某个音改成「明显更贵」的合法按法，并显式锁定，模拟用户手工标注的输入。
        val noteId = "n1-2-1"
        val forced = forcedAssignment(solved, noteId, stringNumber = 5, fret = 15, finger = LeftFinger.PINKY)
        val session = FingeringEditSession(
            timeline,
            withAssignment(solved, forced).copy(locked_note_ids = setOf(noteId)),
        )

        val reSolved = session.reSolveAll()

        val after = assertNotNull(reSolved.candidates.first().assignments.firstOrNull { it.note_id == noteId })
        assertEquals(5, after.string_id, "显式锁定后弦号不得改变")
        assertEquals(15, after.fret, "显式锁定后品位不得改变")
        assertEquals(4, after.left_finger, "显式锁定后手指不得改变")
        assertIntact(reSolved, timeline.events.size)
    }

    @Test
    fun unlockLetsTheSolverChangeTheNote() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 6, revision = 5)
        val solved = solve(timeline)
        val noteId = "n1-2-1"
        val forced = forcedAssignment(solved, noteId, stringNumber = 5, fret = 15, finger = LeftFinger.PINKY)
        val session = FingeringEditSession(
            timeline,
            withAssignment(solved, forced).copy(locked_note_ids = setOf(noteId)),
        )

        session.unlock(noteId)
        assertFalse(session.isLocked(noteId), "解除后不得再算作锁定")
        val reSolved = session.reSolveAll()

        val after = assertNotNull(reSolved.candidates.first().assignments.firstOrNull { it.note_id == noteId })
        assertNotEquals(
            Triple(5, 15, 4),
            Triple(after.string_id, after.fret, after.left_finger),
            "解除锁定后求解器必须能改掉这个音（否则「锁定生效」的断言是空洞的）",
        )
        assertFalse(after.user_modified, "解除锁定必须同时清掉 user_modified")
    }

    @Test
    fun rejectsWrongPitch() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4, revision = 1)
        val session = FingeringEditSession(timeline, solve(timeline))
        // n1-0-1 是 C3(48)；1 弦空弦是 E4(64)，音高不同，必须拒绝。
        val outcome = session.apply(FingeringEdit("n1-0-1", stringNumber = 1, fret = 0, leftFinger = null))
        val rejected = assertIs<EditOutcome.Rejected>(outcome)
        assertEquals(EditRejection.WRONG_PITCH, rejected.rejection)
        assertTrue(rejected.message.contains("E4"), "原因里要写清楚那个弦品实际发什么音：${rejected.message}")
    }

    @Test
    fun rejectsOpenStringWithFinger() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4, revision = 1)
        val session = FingeringEditSession(timeline, solve(timeline))
        val outcome = session.apply(
            FingeringEdit("n1-0-2", stringNumber = 3, fret = 0, leftFinger = LeftFinger.INDEX),
        )
        val rejected = assertIs<EditOutcome.Rejected>(outcome)
        assertEquals(EditRejection.OPEN_STRING_FINGER, rejected.rejection)

        val outcome2 = session.apply(
            FingeringEdit("n1-0-2", stringNumber = 3, fret = 5, leftFinger = null),
        )
        assertEquals(
            EditRejection.OPEN_STRING_FINGER,
            assertIs<EditOutcome.Rejected>(outcome2).rejection,
            "按弦却没给手指也必须拒绝",
        )
    }

    @Test
    fun rejectsOutOfRangeUnknownAndRest() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 2, revision = 1)
        val session = FingeringEditSession(timeline, solve(timeline))
        assertEquals(
            EditRejection.OUT_OF_RANGE,
            assertIs<EditOutcome.Rejected>(
                session.apply(FingeringEdit("n1-0-1", stringNumber = 7, fret = 3, leftFinger = LeftFinger.RING)),
            ).rejection,
        )
        assertEquals(
            EditRejection.OUT_OF_RANGE,
            assertIs<EditOutcome.Rejected>(
                session.apply(FingeringEdit("n1-0-1", stringNumber = 3, fret = 20, leftFinger = LeftFinger.RING)),
            ).rejection,
        )
        assertEquals(
            EditRejection.UNKNOWN_NOTE,
            assertIs<EditOutcome.Rejected>(
                session.apply(FingeringEdit("nope", stringNumber = 3, fret = 3, leftFinger = LeftFinger.RING)),
            ).rejection,
        )
    }

    @Test
    fun rejectsSameStringConflictInsideAChord() {
        val timeline = chordTimeline()
        val session = FingeringEditSession(timeline, solve(timeline))
        // 找「音高对、但落在另一个音已经在用的那根弦上」的改法：同弦两个落位必须被拒。
        // 注意不能在 optionsFor 里找——那一层已经把冲突项滤掉了（这是有意的：
        // 界面不该给出点了就报错的选项）。这里直接按指板表算出该弦上的 E4。
        val assignments = session.assignments()
        val takenString = assignments.getValue("c4").string_id
        val openMidi = ContractTimelineFixture.OPEN_MIDI.getValue(takenString)
        val fret = 64 - openMidi
        assertTrue(fret in 1..19, "$takenString 弦上的 E4 应当是按弦音（实际 $fret 品）")
        assertFalse(
            session.optionsFor("e4").any { it.stringNumber == takenString },
            "选项列表本身不该包含同弦冲突的按法",
        )

        val outcome = session.apply(
            FingeringEdit("e4", stringNumber = takenString, fret = fret, leftFinger = LeftFinger.MIDDLE),
        )
        val rejected = assertIs<EditOutcome.Rejected>(outcome, "同弦冲突必须拒绝")
        assertEquals(EditRejection.SHAPE_CONFLICT, rejected.rejection)
        assertTrue(rejected.message.isNotBlank())
    }

    @Test
    fun chordMetadataStaysConsistentAfterEdit() {
        val timeline = chordTimeline()
        val session = FingeringEditSession(timeline, solve(timeline))
        val before = session.assignments()
        val editedId = "e4"
        val target = session.optionsFor(editedId).firstOrNull { !it.isCurrent && it.fret > 0 }
        assertNotNull(target, "E4 至少有 2 弦 5 品 / 3 弦 9 品 这些非空弦按法")
        assertIs<EditOutcome.Applied>(
            session.apply(FingeringEdit(editedId, target.stringNumber, target.fret, target.leftFinger)),
        )

        val after = session.assignments()
        val chordShapeIds = listOf("c4", "e4").map { after.getValue(it).hand_shape_id }
        assertEquals(chordShapeIds[0], chordShapeIds[1], "同一和弦的音必须共享同一个 hand_shape_id")
        val positions = listOf("c4", "e4").map { after.getValue(it).position }
        assertEquals(positions[0], positions[1], "同一和弦的音必须共享同一个把位")
        // 没被编辑的那个音，弦品不许被这条路径顺手改掉（整和弦冻结）。
        assertEquals(before.getValue("c4").string_id, after.getValue("c4").string_id)
        assertEquals(before.getValue("c4").fret, after.getValue("c4").fret)
        assertEquals(before.getValue("c4").left_finger, after.getValue("c4").left_finger)
        assertIntact(session.current, timeline.events.size)
    }

    @Test
    fun optionsForAgreesWithApply() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4, revision = 1)
        val session = FingeringEditSession(timeline, solve(timeline))
        val noteId = "n1-1-1"
        val options = session.optionsFor(noteId)
        assertTrue(options.isNotEmpty(), "任何发声的音都至少有一种按法")
        assertEquals(1, options.count { it.isCurrent }, "当前指法在选项里必须恰好出现一次")
        for (option in options) {
            val outcome = session.apply(
                FingeringEdit(noteId, option.stringNumber, option.fret, option.leftFinger),
            )
            assertIs<EditOutcome.Applied>(outcome, "${option.stringNumber} 弦 ${option.fret} 品应当可选")
        }
    }

    @Test
    fun rightHandEditChangesOnlyTheRightFingerAndSurvivesOtherEdits() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 6, revision = 7)
        val session = FingeringEditSession(timeline, solve(timeline))
        val initial = session.assignments().values.first { it.right_finger != null }
        val oldLetter = initial.right_finger
        val newLetter = listOf("p", "i", "m", "a").first { it != oldLetter }

        assertTrue(session.applyRightFinger(initial.note_id, newLetter))
        val afterRight = assertNotNull(session.assignmentFor(initial.note_id))
        assertEquals(newLetter, afterRight.right_finger, "右手应改为点选的手指")
        assertEquals(initial.string_id, afterRight.string_id, "点右手不能改弦")
        assertEquals(initial.fret, afterRight.fret, "点右手不能改品")
        assertEquals(initial.left_finger, afterRight.left_finger, "点右手不能改左手")
        assertTrue(afterRight.user_modified, "右手点选也是用户改动，撤销/保存要能追踪")
        assertTrue(session.isLocked(initial.note_id))

        // 改别的音（会重算一段）后，用户点的右手不能被自动分配悄悄换掉。
        val other = session.assignments().values.firstNotNullOfOrNull { a ->
            a.takeIf { it.note_id != initial.note_id && !it.user_modified }
        }
        assertNotNull(other)
        val option = session.optionsFor(other.note_id).firstOrNull {
            !it.isCurrent && (it.stringNumber != other.string_id || it.fret != other.fret)
        }
        if (option != null) {
            assertIs<EditOutcome.Applied>(
                session.apply(FingeringEdit(noteId = other.note_id, stringNumber = option.stringNumber, fret = option.fret, leftFinger = option.leftFinger)),
            )
            assertEquals(
                newLetter,
                assertNotNull(session.assignmentFor(initial.note_id)).right_finger,
                "改别的音后，已点选的右手必须保持",
            )
        }

        assertEquals(
            newLetter,
            assertNotNull(session.reSolveAll().candidates.first().assignments.firstOrNull {
                it.note_id == initial.note_id
            }).right_finger,
            "整段重算后，已点选的右手必须保持",
        )
    }

    @Test
    fun rightHandEditRejectsBadOrNoOpInputsWithoutChangingTheResult() {
        val timeline = ContractTimelineFixture.arpeggioTimeline(measures = 4, revision = 8)
        val session = FingeringEditSession(timeline, solve(timeline))
        val assignment = assertNotNull(session.assignments().values.firstOrNull { it.right_finger != null })
        val before = session.current

        assertFalse(session.applyRightFinger(assignment.note_id, "q"))
        assertFalse(session.applyRightFinger("no-such-note", "p"))
        assertFalse(
            session.applyRightFinger(assignment.note_id, assignment.right_finger ?: "p"),
            "同一个右手手指不产生改动或历史",
        )
        assertEquals(before, session.current, "被拒与空操作都不能改结果")
    }

    // ── 夹具与工具 ────────────────────────────────────────────────────────

    private fun solve(timeline: com.guitarscore.contract.LinearTimeline): FingeringResult = solver.solve(
        timeline,
        kb,
        SolveOptions(max_candidates = 1, time_budget_ms = 5_000),
    )

    /**
     * 一个两音和弦：5 弦 3 品（C4=60）与 2 弦 1 品（E4 的低八度不成立，这里用 5 弦 3 品 +
     * 1 弦空弦 E4=64 的两个真实位置），用来验证「同和弦冲突」与「手型元数据一致」。
     */
    private fun chordTimeline(): com.guitarscore.contract.LinearTimeline =
        ContractTimelineFixture.timeline(
            listOf(
                ContractTimelineFixture.note(
                    noteId = "c4",
                    measureIndex = 0,
                    onsetTick = 0,
                    durationTick = 480,
                    midi = 60,
                ),
                ContractTimelineFixture.note(
                    noteId = "e4",
                    measureIndex = 0,
                    onsetTick = 0,
                    durationTick = 480,
                    midi = 64,
                ),
            ),
        )

    private fun withAssignment(result: FingeringResult, assignment: com.guitarscore.contract.FingeringAssignment): FingeringResult =
        result.copy(
            candidates = result.candidates.map { candidate ->
                candidate.copy(
                    assignments = candidate.assignments.map {
                        if (it.note_id == assignment.note_id) assignment else it
                    },
                )
            },
        )

    /** 把某个音的指法换成指定弦品，并补齐派生字段（手型、把位、横按）。 */
    private fun forcedAssignment(
        result: FingeringResult,
        noteId: String,
        stringNumber: Int,
        fret: Int,
        finger: LeftFinger,
    ): com.guitarscore.contract.FingeringAssignment {
        val previous = result.candidates.first().assignments.first { it.note_id == noteId }
        val candidate = FretCandidateEnumerator().candidateAt(stringNumber, fret)
        assertNotNull(candidate, "$stringNumber 弦 $fret 品必须可达")
        val shape = HandShape(listOf(FingerPlacement(0, candidate, finger)))
        return previous.copy(
            string_id = stringNumber,
            fret = fret,
            left_finger = finger.number,
            position = shape.position,
            hand_shape_id = shape.signature,
            barre_group_id = null,
        )
    }

    /** 不丢音、不多音、无硬约束违反、代价非负有限。 */
    private fun assertIntact(result: FingeringResult, eventCount: Int) {
        val assignments = result.candidates.first().assignments
        assertEquals(eventCount, assignments.size, "指法结果必须覆盖每一个发声事件")
        assertEquals(
            assignments.map { it.note_id }.distinct().size,
            assignments.size,
            "同一个音不能出现两次",
        )
        for (assignment in assignments) {
            assertTrue(assignment.rule_violations.isEmpty(), "${assignment.note_id} 不得有硬约束违反")
            assertTrue(assignment.total_cost.isFinite() && assignment.total_cost >= 0.0)
        }
    }
}
