package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderGestureTest {
    @Test
    fun tapZonesAreThirdsLikeForScore() {
        assertEquals(ReaderTapZone.PREVIOUS_PAGE, readerTapZone(0f, 900f))
        assertEquals(ReaderTapZone.PREVIOUS_PAGE, readerTapZone(299f, 900f))
        assertEquals(ReaderTapZone.CENTER, readerTapZone(300f, 900f))
        assertEquals(ReaderTapZone.CENTER, readerTapZone(450f, 900f))
        assertEquals(ReaderTapZone.CENTER, readerTapZone(600f, 900f))
        assertEquals(ReaderTapZone.NEXT_PAGE, readerTapZone(601f, 900f))
        assertEquals(ReaderTapZone.NEXT_PAGE, readerTapZone(900f, 900f))
    }

    @Test
    fun outOfRangeOrZeroWidthFallsBackToCenter() {
        assertEquals(ReaderTapZone.CENTER, readerTapZone(120f, 0f))
        assertEquals(ReaderTapZone.CENTER, readerTapZone(-50f, 300f))
        assertEquals(ReaderTapZone.CENTER, readerTapZone(999f, 300f))
    }

    @Test
    fun horizontalSwipeTurnsPageAndVerticalScrollDoesNot() {
        assertEquals(ReaderTapZone.NEXT_PAGE, readerSwipeZone(dx = -200f, dy = 20f, width = 600f))
        assertEquals(ReaderTapZone.PREVIOUS_PAGE, readerSwipeZone(dx = 200f, dy = -20f, width = 600f))
        assertNull(readerSwipeZone(dx = -100f, dy = 20f, width = 600f))
        assertNull(readerSwipeZone(dx = -240f, dy = 200f, width = 600f))
        assertNull(readerSwipeZone(dx = 200f, dy = 0f, width = 0f))
    }
}
