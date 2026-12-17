package com.guitarscore.app.performance

import com.guitarscore.ui.performance.ManualPerformanceClock
import com.guitarscore.ui.performance.PerformanceClock
import com.guitarscore.ui.performance.PerformanceRunState
import com.guitarscore.ui.performance.PerformanceSession
import com.guitarscore.ui.performance.RowTiming
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerformanceControlsTest {

    private val testOwner = Any()

    private fun threeRowSession(clock: PerformanceClock): PerformanceSession = PerformanceSession(
        row_timings = listOf(
            RowTiming(0, 0.0, 10.0),
            RowTiming(1, 10.0, 20.0),
            RowTiming(2, 20.0, 30.0),
        ),
        clock = clock,
    )

    @AfterTest
    fun clearHub() {
        PerformanceKeyHub.clear(testOwner)
    }

    @Test
    fun page_up_down_and_arrows_map_to_row_actions() {
        assertEquals(PedalAction.NEXT, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.PAGE_DOWN))
        assertEquals(PedalAction.NEXT, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.DOWN_ARROW))
        assertEquals(PedalAction.NEXT, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.RIGHT_ARROW))
        assertEquals(PedalAction.NEXT, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.SPACE))
        assertEquals(PedalAction.NEXT, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.RETURN))
        assertEquals(PedalAction.PREVIOUS, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.PAGE_UP))
        assertEquals(PedalAction.PREVIOUS, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.UP_ARROW))
        assertEquals(PedalAction.PREVIOUS, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.LEFT_ARROW))
        assertEquals(PedalAction.TOGGLE_PAUSE, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.ESCAPE))
        assertEquals(PedalAction.TOGGLE_PAUSE, PerformanceKeyRules.actionForHidUsage(PerformanceKeyRules.KEY_P))
    }

    @Test
    fun unknown_key_is_not_swallowed() {
        assertNull(PerformanceKeyRules.actionForHidUsage(0x04)) // A
        assertNull(PerformanceKeyRules.actionForHidUsage(0x1E)) // 1
        assertFalse(PerformanceKeyHub.dispatch(0x04))
    }

    @Test
    fun pedal_next_row_moves_and_pauses_auto() {
        val clock = ManualPerformanceClock()
        val session = threeRowSession(clock)
        assertEquals(PerformanceRunState.PLAYING, session.run_state)

        PerformanceKeyHub.install(testOwner) { action -> applyPedalAction(session, action) }
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.PAGE_DOWN))

        assertEquals(1, session.current_row)
        assertEquals(PerformanceRunState.PAUSED, session.run_state)
        assertFalse(session.auto_advance_enabled)
    }

    @Test
    fun pedal_previous_and_toggle_pause_work() {
        val clock = ManualPerformanceClock()
        val session = threeRowSession(clock)
        session.onPedalPress() // row 1, auto paused
        session.onPedalPress() // row 2
        assertEquals(2, session.current_row)
        // 手动接管默认暂停自动：到末行也是 PAUSED（不是 FINISHED——自动被关掉了）。
        assertEquals(PerformanceRunState.PAUSED, session.run_state)

        PerformanceKeyHub.install(testOwner) { action -> applyPedalAction(session, action) }
        // 末行再按「上一行」回到第 1 行。
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.PAGE_UP))
        assertEquals(1, session.current_row)

        // Esc 在暂停态恢复自动推进。
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.ESCAPE))
        assertEquals(PerformanceRunState.PLAYING, session.run_state)
        assertTrue(session.auto_advance_enabled)
    }

    @Test
    fun dispatch_without_registered_session_is_unhandled() {
        PerformanceKeyHub.clear(testOwner)
        assertFalse(PerformanceKeyHub.dispatch(PerformanceKeyRules.PAGE_DOWN))
    }

    @Test
    fun stale_owner_dispose_cannot_clear_a_new_session() {
        val first = Any()
        val second = Any()
        PerformanceKeyHub.install(first) { true }
        PerformanceKeyHub.install(second) { it == PedalAction.TOGGLE_PAUSE }
        PerformanceKeyHub.clear(first)
        assertFalse(PerformanceKeyHub.dispatch(PerformanceKeyRules.PAGE_DOWN))
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.ESCAPE))
        PerformanceKeyHub.clear(second)
        assertFalse(PerformanceKeyHub.dispatch(PerformanceKeyRules.ESCAPE))
    }

    @Test
    fun manual_actions_pause_auto_and_auto_still_advances_by_time() {
        val clock = ManualPerformanceClock()
        val session = threeRowSession(clock)
        // 不碰踏板：时间到 8.0 s (10 - 2) 才切行。
        clock.setTo(7_999)
        session.onFrame()
        assertEquals(0, session.current_row)
        clock.setTo(8_000)
        session.onFrame()
        assertEquals(1, session.current_row)

        // 手动接管后自动暂停；继续自动从当前行重新计时。
        session.onPedalPress()
        assertEquals(2, session.current_row)
        // 手动推进默认暂停自动，因此末行状态是 PAUSED 而非 FINISHED。
        assertEquals(PerformanceRunState.PAUSED, session.run_state)
    }
}
