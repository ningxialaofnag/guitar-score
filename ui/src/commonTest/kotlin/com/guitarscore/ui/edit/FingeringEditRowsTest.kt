package com.guitarscore.ui.edit

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.PlaybackMapEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 指法编辑面板的数据投影（T-0305）。
 *
 * 界面最容易错的两件事在这里被钉死：
 * 1. **顺序**——行必须按时间轴排，不能按 assignment 排（否则「下一个」会跳）；
 * 2. **锁的显示**——显式锁与 `user_modified` 都算锁，界面不能只显示一半。
 *
 * 物理校验（「这个指法弹得出来吗」）不在这里测：那是 `FingeringEditSession` 的职责，
 * 测试在 `core/fingering` 里。
 */
class FingeringEditRowsTest {

    @Test
    fun userFacingLabelsDescribeFingeringWithoutSolverTerms() {
        val row = FingeringEditRow(
            noteId = "n1",
            pitchName = "C3",
            stringNumber = 5,
            fret = 3,
            leftFinger = 3,
            fingerLabel = "⓷",
            position = 1,
            isUserModified = false,
            isLocked = false,
        )
        assertEquals("5 弦 3 品 · 左手 ⓷ · 第 1 把位", noteDetail(row))
        val open = row.copy(stringNumber = 3, fret = 0, leftFinger = null, fingerLabel = "空")
        assertEquals("3 弦 0 品 · 空弦 · 第 1 把位", noteDetail(open))

        val option = FingeringEditOptionView(
            stringNumber = 4,
            fret = 5,
            leftFinger = 4,
            fingerLabel = "⓸",
            pitchName = "C3",
            isCurrent = false,
        )
        assertEquals("4 弦 5 品 · ⓸", optionLabel(option))
        val openOption = option.copy(fret = 0, leftFinger = null, fingerLabel = "空")
        assertEquals("4 弦 0 品 · 空弦", optionLabel(openOption))
    }

    @Test
    fun rowsFollowTimelineOrderNotAssignmentOrder() {
        val events = listOf(
            event("a", midi = 48),
            event("b", midi = 55),
            event("c", midi = 60),
        )
        // assignment 故意乱序：投影必须按时间轴重排。
        val result = result(
            assignments = listOf(
                assignment("c", midi = 60, string = 2, fret = 1, finger = 1),
                assignment("a", midi = 48, string = 5, fret = 3, finger = 3),
                assignment("b", midi = 55, string = 3, fret = 0, finger = null),
            ),
        )
        val rows = fingeringEditRows(result, timeline(events))
        assertEquals(listOf("a", "b", "c"), rows.map { it.noteId })
        assertEquals(listOf("C3", "G3", "C4"), rows.map { it.pitchName })
    }

    @Test
    fun rightHandLetterIsProjectedAndNamedInTheSelectedDetail() {
        val events = listOf(event("open", midi = 52), event("fretted", midi = 59))
        val result = result(
            assignments = listOf(
                assignment("open", midi = 52, string = 5, fret = 0, finger = null),
                assignment("fretted", midi = 59, string = 4, fret = 4, finger = 2),
            ),
        )
        val rows = fingeringEditRows(result, timeline(events))
        assertEquals(listOf("p", "i"), rows.map { it.rightFinger })
        assertTrue(noteDetail(rows.first()).contains("右手 p"))
        assertTrue(noteDetail(rows[1]).contains("右手 i"))
    }

    @Test
    fun rowsCarryDisplayedMeasureLabelAndFallBackToSourceMeasure() {
        val events = listOf(
            event("a", midi = 60, measure = 0),
            event("b", midi = 62, measure = 2),
            event("c", midi = 64, measure = 2),
        )
        val result = result(
            assignments = listOf(
                assignment("a", midi = 60, string = 2, fret = 1, finger = 1),
                assignment("b", midi = 62, string = 3, fret = 2, finger = 2),
                assignment("c", midi = 64, string = 1, fret = 0, finger = null),
            ),
        )
        val mapped = fingeringEditRows(result, timeline(events), mapOf(0 to "1", 2 to "3a"))
        assertEquals(listOf("a", "b", "c"), mapped.map { it.noteId }, "带小节号仍须按时间轴顺序")
        assertEquals(listOf("1", "3a", "3a"), mapped.map { it.measureLabel })

        val fallback = fingeringEditRows(result, timeline(events))
        assertEquals(listOf("1", "3", "3"), fallback.map { it.measureLabel },
            "没有显示号映射时应回落为 1 起的源小节下标，不能显示「第 小节」")
    }

    @Test
    fun fingerLabelCoversOpenStringAndAllFourFingers() {
        val events = listOf(
            event("open", midi = 64),
            event("f1", midi = 65),
            event("f2", midi = 67),
            event("f3", midi = 69),
            event("f4", midi = 71),
        )
        val result = result(
            assignments = listOf(
                assignment("open", midi = 64, string = 1, fret = 0, finger = null),
                assignment("f1", midi = 65, string = 1, fret = 1, finger = 1),
                assignment("f2", midi = 67, string = 1, fret = 3, finger = 2),
                assignment("f3", midi = 69, string = 1, fret = 5, finger = 3),
                assignment("f4", midi = 71, string = 1, fret = 7, finger = 4),
            ),
        )
        val labels = fingeringEditRows(result, timeline(events)).map { it.fingerLabel }
        assertEquals(listOf("空", "⓵", "⓶", "⓷", "⓸"), labels)
    }

    @Test
    fun explicitLockAndUserModifiedBothShowAsLocked() {
        val events = listOf(event("locked", midi = 60), event("edited", midi = 64), event("free", midi = 55))
        val result = result(
            assignments = listOf(
                assignment("locked", midi = 60, string = 2, fret = 1, finger = 1),
                assignment("edited", midi = 64, string = 1, fret = 0, finger = null, userModified = true),
                assignment("free", midi = 55, string = 3, fret = 0, finger = null),
            ),
            lockedNoteIds = setOf("locked"),
        )
        val rows = fingeringEditRows(result, timeline(events)).associateBy { it.noteId }
        assertTrue(rows.getValue("locked").isLocked, "显式锁必须显示为锁")
        assertTrue(rows.getValue("edited").isLocked, "user_modified 是隐式锁，也必须显示为锁")
        assertTrue(!rows.getValue("free").isLocked)
        assertTrue(!rows.getValue("locked").isUserModified, "显式锁不等于用户改过")
        assertTrue(rows.getValue("edited").isUserModified)
    }

    @Test
    fun notesWithoutAssignmentAreSkipped() {
        val events = listOf(event("a", midi = 60), event("rest", midi = null), event("b", midi = 64))
        val result = result(
            assignments = listOf(
                assignment("a", midi = 60, string = 2, fret = 1, finger = 1),
                assignment("b", midi = 64, string = 1, fret = 0, finger = null),
            ),
        )
        assertEquals(listOf("a", "b"), fingeringEditRows(result, timeline(events)).map { it.noteId })
    }

    @Test
    fun emptyCandidatesProduceEmptyRows() {
        val timeline = timeline(listOf(event("a", midi = 60)))
        val noCandidates = FingeringResult(
            version = CONTRACT_VERSION,
            timeline_revision = timeline.score_revision,
            algo_version = "test/1",
            locked_note_ids = emptySet(),
            candidate_count = 0,
            selected_candidate_rank = 0,
            candidates = emptyList(),
            unsolvable = emptyList(),
        )
        assertTrue(fingeringEditRows(noCandidates, timeline).isEmpty())
    }

    @Test
    fun neighborNavigationStopsAtBothEnds() {
        val rows = listOf("a", "b", "c").map { id ->
            FingeringEditRow(
                noteId = id,
                pitchName = "C4",
                stringNumber = 2,
                fret = 1,
                leftFinger = 1,
                fingerLabel = "⓵",
                position = 1,
                isUserModified = false,
                isLocked = false,
            )
        }
        assertEquals("b", neighborNoteId(rows, "a", 1))
        assertEquals("a", neighborNoteId(rows, "a", -1), "到头不能越界")
        assertEquals("c", neighborNoteId(rows, "c", 1), "到尾不能越界")
        assertEquals("a", neighborNoteId(rows, null, 1))
        assertEquals("c", neighborNoteId(rows, null, -1))
        assertEquals("b", neighborNoteId(rows, "b", 0))
        assertNull(neighborNoteId(emptyList(), null, 1))
    }

    // ── 夹具 ──────────────────────────────────────────────────────────────

    private fun timeline(events: List<LinearEvent>): LinearTimeline = LinearTimeline(
        version = CONTRACT_VERSION,
        score_revision = 1,
        events = events,
        playback_map = events.map {
            PlaybackMapEntry(
                linear_index = it.linear_index,
                score_measure_index = it.score_measure_index,
                pass_number = 1,
                jump_reason = JumpReason.NORMAL,
            )
        },
        total_ticks = events.sumOf { it.duration_tick },
    )

    private var nextIndex = 0

    private fun event(noteId: String, midi: Int?, measure: Int = 0): LinearEvent {
        val index = nextIndex++
        return LinearEvent(
            linear_index = index,
            note_id = noteId,
            score_measure_index = measure,
            voice_index = 0,
            pass_number = 1,
            jump_reason = JumpReason.NORMAL,
            onset_tick = index * 480L,
            duration_tick = 480,
            pitch_midi = midi,
            is_rest = midi == null,
            source_event = sourceEvent(noteId, midi, index),
        )
    }

    /** `LinearEvent.source_event` 是必填的契约 `Event`；这里只填投影用得到的字段。 */
    private fun sourceEvent(noteId: String, midi: Int?, index: Int): Event = Event(
        note_id = noteId,
        measure_index = 0,
        voice_index = 0,
        staff_index = 0,
        onset_tick = index * 480L,
        duration_tick = 480,
        pitch_midi = midi,
        pitch_name = null,
        step = null,
        alter = null,
        octave = null,
        accidental_display = null,
        is_rest = midi == null,
        is_grace = false,
        grace_steal_time = null,
        chord_id = null,
        tie = null,
        slur_ids = emptyList(),
        articulations = emptyList(),
        ornaments = emptyList(),
        techniques = null,
        dynamics = null,
        velocity = null,
        stem_direction = null,
        beam_group_id = null,
        string_id = null,
        fret = null,
        left_finger = null,
        right_finger = null,
        fingering_confidence = null,
        fingering_source = null,
        review_status = null,
    )

    private fun assignment(
        noteId: String,
        midi: Int,
        string: Int,
        fret: Int,
        finger: Int?,
        userModified: Boolean = false,
    ): FingeringAssignment = FingeringAssignment(
        note_id = noteId,
        linear_index = 0,
        chord_id = null,
        string_id = string,
        fret = fret,
        left_finger = finger,
        right_finger = if (fret == 0) "p" else "i",
        barre_group_id = null,
        hand_shape_id = "shape-$noteId",
        position = 0,
        is_hold = false,
        is_slide = false,
        candidate_rank = 1,
        total_cost = 0.0,
        cost_breakdown = CostBreakdown(
            move = 0.0,
            stretch = 0.0,
            hold = 0.0,
            melody = 0.0,
            righthand = 0.0,
            barre = 0.0,
            position = 0.0,
            details = emptyList(),
        ),
        rule_violations = emptyList(),
        user_modified = userModified,
        algo_version = "test/1",
    )

    private fun result(
        assignments: List<FingeringAssignment>,
        lockedNoteIds: Set<String> = emptySet(),
    ): FingeringResult = FingeringResult(
        version = CONTRACT_VERSION,
        timeline_revision = 1,
        algo_version = "test/1",
        locked_note_ids = lockedNoteIds,
        candidate_count = 1,
        selected_candidate_rank = 1,
        candidates = listOf(
            FingeringSolution(
                candidate_rank = 1,
                label = CandidateLabel.LEAST_EFFORT,
                total_cost = 0.0,
                move_count = 0,
                max_span = 0,
                barre_count = 0,
                hold_break_count = 0,
                assignments = assignments,
            ),
        ),
        unsolvable = emptyList(),
    )
}
