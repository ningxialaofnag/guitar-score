package com.guitarscore.app

import com.guitarscore.app.performance.PedalAction
import com.guitarscore.app.performance.PerformanceKeyHub
import com.guitarscore.app.performance.PerformanceKeyRules
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderKeyControlsTest {

    private val owner = Any()

    @AfterTest
    fun clearHub() {
        PerformanceKeyHub.clear(owner)
    }

    @Test
    fun next_and_previous_move_one_page() {
        assertEquals(1, readerTurnTargetPage(PedalAction.NEXT, pageIndex = 0, pageCount = 3))
        assertEquals(2, readerTurnTargetPage(PedalAction.NEXT, pageIndex = 1, pageCount = 3))
        assertEquals(1, readerTurnTargetPage(PedalAction.PREVIOUS, pageIndex = 2, pageCount = 3))
        assertEquals(0, readerTurnTargetPage(PedalAction.PREVIOUS, pageIndex = 1, pageCount = 3))
    }

    @Test
    fun first_and_last_page_stay_put() {
        assertEquals(0, readerTurnTargetPage(PedalAction.PREVIOUS, pageIndex = 0, pageCount = 2))
        assertEquals(1, readerTurnTargetPage(PedalAction.NEXT, pageIndex = 1, pageCount = 2))
        // 单页曲也能吞掉翻页键，但不改变页号。
        assertEquals(0, readerTurnTargetPage(PedalAction.NEXT, pageIndex = 0, pageCount = 1))
        assertEquals(0, readerTurnTargetPage(PedalAction.PREVIOUS, pageIndex = 0, pageCount = 1))
    }

    @Test
    fun invalid_page_and_empty_score_are_safe() {
        assertNull(readerTurnTargetPage(PedalAction.NEXT, pageIndex = 0, pageCount = 0))
        assertNull(readerTurnTargetPage(PedalAction.PREVIOUS, pageIndex = 5, pageCount = 0))
        assertEquals(0, readerTurnTargetPage(PedalAction.PREVIOUS, pageIndex = 99, pageCount = 2))
        assertEquals(1, readerTurnTargetPage(PedalAction.NEXT, pageIndex = -4, pageCount = 2))
    }

    @Test
    fun reader_does_not_react_to_performance_pause_key() {
        assertNull(readerTurnTargetPage(PedalAction.TOGGLE_PAUSE, pageIndex = 0, pageCount = 3))
    }

    @Test
    fun page_turn_pedal_dispatches_through_the_shared_hub() {
        var page = 0
        PerformanceKeyHub.install(owner) { action ->
            val target = readerTurnTargetPage(action, page, pageCount = 3)
            if (target == null) {
                false
            } else {
                page = target
                true
            }
        }

        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.PAGE_DOWN))
        assertEquals(1, page)
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.RIGHT_ARROW))
        assertEquals(2, page)
        // 末页仍消费翻页键（不让它漏到系统），但不越界。
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.SPACE))
        assertEquals(2, page)
        // Esc/P 是演奏模式暂停键，读谱不接管。
        assertFalse(PerformanceKeyHub.dispatch(PerformanceKeyRules.ESCAPE))
        assertEquals(2, page)
        assertTrue(PerformanceKeyHub.dispatch(PerformanceKeyRules.PAGE_UP))
        assertEquals(1, page)
        assertFalse(PerformanceKeyHub.dispatch(0x04))
    }
}
