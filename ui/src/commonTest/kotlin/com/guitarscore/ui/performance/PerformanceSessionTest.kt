package com.guitarscore.ui.performance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 自动推进/暂停状态机：全部用 [ManualPerformanceClock] 拨时间，不 sleep。
 *
 * 三行各 10 秒（0–10、10–20、20–30），提前量 2 秒 → 切换时刻 8、18、28 秒。
 * 这组数字就是验收要的「行末前 N 秒」。
 */
class PerformanceSessionTest {

    private fun threeRows(): List<RowTiming> = listOf(
        RowTiming(0, 0.0, 10.0),
        RowTiming(1, 10.0, 20.0),
        RowTiming(2, 20.0, 30.0),
    )

    private fun session(
        clock: ManualPerformanceClock = ManualPerformanceClock(0L),
        rows: List<RowTiming> = threeRows(),
        lead: Double = 2.0,
        initialRow: Int = 0,
        manualPauses: Boolean = true,
    ): PerformanceSession = PerformanceSession(
        row_timings = rows,
        auto_advance = AutoAdvanceRules(lead_seconds = lead, manual_advance_pauses_auto = manualPauses),
        clock = clock,
        initial_row = initialRow,
    )

    @Test
    fun starts_playing_on_the_first_row_with_lead_time_budget() {
        val session = session()
        assertEquals(0, session.current_row)
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        assertTrue(session.auto_advance_enabled)
        assertEquals(8_000L, session.nextAutoAdvanceInMillis(), "10s 行 - 2s 提前量 = 8s")
        assertEquals(8.0, session.autoAdvanceAtSeconds(0), 1e-9)
    }

    @Test
    fun advances_exactly_lead_seconds_before_the_row_ends() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)

        clock.setTo(7_999L)
        session.onFrame()
        assertEquals(0, session.current_row, "7.999s 还不该推进")

        clock.setTo(8_000L)
        session.onFrame()
        assertEquals(1, session.current_row, "8.000s = 行末前 2s，必须推进")
        assertEquals(10_000L, session.nextAutoAdvanceInMillis(), "第 2 行 18s 切换，当前演奏位置 8s")

        clock.setTo(17_999L)
        session.onFrame()
        assertEquals(1, session.current_row)

        clock.setTo(18_000L)
        session.onFrame()
        assertEquals(2, session.current_row)
        assertEquals(PerformanceRunState.FINISHED, session.run_state, "最后一行不再自动推进")
        assertNull(session.nextAutoAdvanceInMillis())
    }

    @Test
    fun lead_is_configurable_and_clamped_to_the_row() {
        val zeroLeadClock = ManualPerformanceClock(0L)
        val zeroLead = session(clock = zeroLeadClock, lead = 0.0)
        assertEquals(10.0, zeroLead.autoAdvanceAtSeconds(0), 1e-9)
        zeroLeadClock.setTo(9_999L)
        zeroLead.onFrame()
        assertEquals(0, zeroLead.current_row)
        zeroLeadClock.setTo(10_000L)
        zeroLead.onFrame()
        assertEquals(1, zeroLead.current_row)

        val longLead = session(lead = 20.0)
        assertEquals(0.5, longLead.autoAdvanceAtSeconds(0), 1e-9, "提前量比整行还长 → 至少显示 0.5 s")
        assertEquals(10.5, longLead.autoAdvanceAtSeconds(1), 1e-9)
    }

    @Test
    fun pause_freezes_the_score_time_and_resume_keeps_the_remaining_time() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)

        clock.setTo(5_000L)
        assertTrue(session.pause())
        assertEquals(PerformanceRunState.PAUSED, session.run_state)
        assertNull(session.nextAutoAdvanceInMillis())
        assertEquals(5.0, session.score_time_seconds, 1e-9)

        // 暂停期间过了 100 秒：演奏位置不许动。
        clock.advanceBy(100_000L)
        session.onFrame()
        assertEquals(0, session.current_row)

        assertTrue(session.resume())
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        assertEquals(5.0, session.score_time_seconds, 1e-9, "恢复后仍在行内 5s 处")
        assertEquals(3_000L, session.nextAutoAdvanceInMillis(), "剩余 3 秒（8s - 5s）")

        clock.advanceBy(2_999L)
        session.onFrame()
        assertEquals(0, session.current_row)
        clock.advanceBy(1L)
        session.onFrame()
        assertEquals(1, session.current_row)
    }

    @Test
    fun pause_and_resume_are_idempotent_where_it_matters() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)
        assertTrue(session.pause(), "第一次暂停成功")
        assertFalse(session.pause(), "已暂停再暂停返回 false")
        assertTrue(session.resume())
        assertFalse(session.resume(), "已在播放时继续返回 false")
    }

    @Test
    fun manual_advance_moves_one_row_and_pauses_auto() {
        val clock = ManualPerformanceClock(1_000L)
        val session = session(clock)

        assertTrue(session.nextManual())
        assertEquals(1, session.current_row)
        assertFalse(session.auto_advance_enabled, "手动推进默认关掉自动")
        assertEquals(PerformanceRunState.PAUSED, session.run_state)
        assertNull(session.nextAutoAdvanceInMillis())

        // 手动接管后，时间再久也不许自动跑。
        clock.advanceBy(1_000_000L)
        session.onFrame()
        assertEquals(1, session.current_row)

        assertTrue(session.previousManual())
        assertEquals(0, session.current_row)
    }

    @Test
    fun manual_advance_can_keep_auto_on_when_configured() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock, manualPauses = false)
        assertTrue(session.nextManual())
        assertEquals(1, session.current_row)
        assertTrue(session.auto_advance_enabled, "manual_advance_pauses_auto=false 时保留自动")
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        // 手动跳行把演奏位置重锚到第 1 行起点（10s），18s 切换 → 还有 8 秒。
        assertEquals(8_000L, session.nextAutoAdvanceInMillis())
    }

    @Test
    fun manual_navigation_at_the_edges_is_a_safe_no_op() {
        val first = session(ManualPerformanceClock(0L))
        assertFalse(first.previousManual(), "第一行不能再后退")
        assertEquals(0, first.current_row)
        assertEquals(PerformanceRunState.PLAYING, first.run_state, "无效操作不许改变状态")

        val last = session(ManualPerformanceClock(0L), initialRow = 2)
        assertEquals(PerformanceRunState.FINISHED, last.run_state)
        assertFalse(last.nextManual(), "最后一行不能再前进")
        assertEquals(2, last.current_row)
        assertNull(last.nextAutoAdvanceInMillis())
    }

    @Test
    fun initial_row_is_clamped_to_the_score() {
        val negative = session(ManualPerformanceClock(0L), initialRow = -5)
        assertEquals(0, negative.current_row)
        val beyond = session(ManualPerformanceClock(0L), initialRow = 99)
        assertEquals(2, beyond.current_row)
        assertEquals(PerformanceRunState.FINISHED, beyond.run_state)
    }

    @Test
    fun pedal_press_is_manual_advance_plus_pause() {
        val session = session(ManualPerformanceClock(0L))
        assertTrue(session.onPedalPress())
        assertEquals(1, session.current_row)
        assertFalse(session.auto_advance_enabled)
        assertEquals(PerformanceRunState.PAUSED, session.run_state)

        // 末行：踏板不再前进，也没有下一行。
        val last = session(ManualPerformanceClock(0L), initialRow = 2)
        assertFalse(last.onPedalPress())
        assertEquals(2, last.current_row)
    }

    @Test
    fun toggle_pause_round_trips_and_finished_is_not_pausable() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)
        assertTrue(session.togglePause())
        assertEquals(PerformanceRunState.PAUSED, session.run_state)
        assertTrue(session.togglePause())
        assertEquals(PerformanceRunState.PLAYING, session.run_state)

        val finished = session(clock, initialRow = 2)
        assertFalse(finished.togglePause(), "末行既不能暂停也无自动可继续")
        assertFalse(finished.pause(), "末行没有可暂停的自动推进")
    }

    @Test
    fun auto_advance_switch_freezes_and_resumes_without_losing_time() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)

        clock.setTo(5_000L)
        assertTrue(session.toggleAutoAdvance())
        assertFalse(session.auto_advance_enabled)
        assertEquals(PerformanceRunState.PAUSED, session.run_state)

        clock.advanceBy(60_000L)
        session.onFrame()
        assertEquals(0, session.current_row)

        assertTrue(session.toggleAutoAdvance())
        assertTrue(session.auto_advance_enabled)
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        assertEquals(3_000L, session.nextAutoAdvanceInMillis())
    }

    @Test
    fun late_frame_catches_up_to_the_correct_row() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)
        // 应用被挂起 15 秒：恢复后一帧直接落到正确的行，而不是一行一行追。
        clock.setTo(15_000L)
        session.onFrame()
        assertEquals(1, session.current_row, "15s 在第 2 行（8–18s 窗口）")

        clock.setTo(18_000L)
        session.onFrame()
        assertEquals(2, session.current_row)
        assertEquals(PerformanceRunState.FINISHED, session.run_state)
    }

    @Test
    fun overdue_advance_reports_zero_and_next_frame_moves() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)
        clock.setTo(9_000L)
        assertEquals(0L, session.nextAutoAdvanceInMillis(), "已过切换时刻但还没 tick → 0")
        assertEquals(0, session.current_row)
        session.onFrame()
        assertEquals(1, session.current_row)
    }

    @Test
    fun frame_loop_at_60hz_advances_on_the_expected_frames() {
        // 视图每帧调一次 onFrame；16 ms 步进下 8 000 / 18 000 正好是 500 / 1125 帧。
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)
        val transitions = ArrayList<Pair<Long, Int>>()
        var elapsed = 0L
        var previous = session.current_row
        while (session.run_state == PerformanceRunState.PLAYING && elapsed < 20_000L) {
            clock.advanceBy(16L)
            elapsed += 16L
            session.onFrame()
            if (session.current_row != previous) {
                transitions.add(elapsed to session.current_row)
                previous = session.current_row
            }
        }
        assertEquals(listOf(8_000L to 1, 18_000L to 2), transitions)
        assertEquals(PerformanceRunState.FINISHED, session.run_state)
    }

    @Test
    fun manual_pause_can_be_resumed_with_toggle_pause() {
        val clock = ManualPerformanceClock(0L)
        val session = session(clock)
        assertTrue(session.nextManual())
        assertEquals(PerformanceRunState.PAUSED, session.run_state)
        assertTrue(session.togglePause())
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        assertTrue(session.auto_advance_enabled)
        assertEquals(8_000L, session.nextAutoAdvanceInMillis(), "从第 1 行起点（10s）重新计时，18s 切")
    }

    @Test
    fun empty_row_list_is_safe_for_every_action() {
        val session = PerformanceSession(row_timings = emptyList(), clock = ManualPerformanceClock(0L))
        assertEquals(0, session.row_count)
        assertEquals(0, session.current_row)
        assertEquals(PerformanceRunState.FINISHED, session.run_state)
        assertNull(session.nextAutoAdvanceInMillis())
        session.onFrame()
        assertFalse(session.nextManual())
        assertFalse(session.previousManual())
        assertFalse(session.onPedalPress())
        assertFalse(session.pause())
        assertFalse(session.resume())
        assertFalse(session.setAutoAdvance(true))
        assertFalse(session.togglePause())
    }

    @Test
    fun empty_rows_reject_auto_advance_at_query() {
        val session = PerformanceSession(row_timings = emptyList())
        val error = assertFailsWith<IllegalArgumentException> { session.autoAdvanceAtSeconds(0) }
        assertTrue(error.message?.contains("越界") == true)
    }

    @Test
    fun auto_advance_rules_clamp_offset_into_the_row() {
        val rules = AutoAdvanceRules(lead_seconds = 2.0)
        assertEquals(8.0, rules.advanceOffsetSeconds(RowTiming(0, 0.0, 10.0)), 1e-9)
        assertEquals(0.5, rules.advanceOffsetSeconds(RowTiming(0, 0.0, 1.0)), 1e-9, "至少显示 0.5 s")
        assertEquals(10.0, AutoAdvanceRules(lead_seconds = 0.0).advanceOffsetSeconds(RowTiming(0, 0.0, 10.0)), 1e-9)
        assertEquals(0.0, rules.advanceOffsetSeconds(RowTiming(0, 0.0, 0.0)), 1e-9)
        assertEquals(
            0.3,
            rules.advanceOffsetSeconds(RowTiming(0, 0.0, 0.3)),
            1e-9,
            "行比下限还短时在行末切，不能超过 duration",
        )
    }
}
