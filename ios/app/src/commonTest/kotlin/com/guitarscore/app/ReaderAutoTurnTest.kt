package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderAutoTurnTest {
    @Test
    fun optionsAreOrderedAndUsefulReadingIntervals() {
        assertEquals(listOf(15, 30, 45, 60, 90), READER_AUTO_TURN_OPTIONS)
        assertEquals(READER_AUTO_TURN_OPTIONS, READER_AUTO_TURN_OPTIONS.sorted())
        assertEquals(READER_AUTO_TURN_OPTIONS.size, READER_AUTO_TURN_OPTIONS.toSet().size)
    }

    @Test
    fun labelShowsOffOrSeconds() {
        assertEquals("关", readerAutoTurnLabel(null))
        assertEquals("15 秒", readerAutoTurnLabel(15))
        assertEquals("90 秒", readerAutoTurnLabel(90))
    }

    @Test
    fun targetMovesExactlyOnePageWithinTheScore() {
        assertEquals(1, readerAutoTurnTarget(0, 2))
        assertEquals(2, readerAutoTurnTarget(1, 3))
    }

    @Test
    fun stopsOnLastSingleOrEmptyPage() {
        assertNull(readerAutoTurnTarget(1, 2))
        assertNull(readerAutoTurnTarget(0, 1))
        assertNull(readerAutoTurnTarget(0, 0))
    }

    @Test
    fun invalidPageIndexDoesNotInventATarget() {
        assertNull(readerAutoTurnTarget(-1, 2))
        assertNull(readerAutoTurnTarget(5, 2))
    }
}
