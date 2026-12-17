package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * R24：原谱查看器不再只有「点一下出按钮」。
 * 与指法谱读谱页同一套 1/3 点按分区和 20% 横滑阈值；放大时横滑留给滚动。
 */
class OriginalViewerGestureTest {
    @Test
    fun tapsUseTheSameThirdsAsScoreReading() {
        assertEquals(OriginalViewerTap.PREVIOUS_PAGE, originalViewerTapAction(100f, 900f))
        assertEquals(OriginalViewerTap.PREVIOUS_PAGE, originalViewerTapAction(299f, 900f))
        assertEquals(OriginalViewerTap.TOGGLE_CHROME, originalViewerTapAction(300f, 900f))
        assertEquals(OriginalViewerTap.TOGGLE_CHROME, originalViewerTapAction(450f, 900f))
        assertEquals(OriginalViewerTap.TOGGLE_CHROME, originalViewerTapAction(600f, 900f))
        assertEquals(OriginalViewerTap.NEXT_PAGE, originalViewerTapAction(601f, 900f))
        assertEquals(OriginalViewerTap.NEXT_PAGE, originalViewerTapAction(850f, 900f))
    }

    @Test
    fun invalidTapCoordinatesKeepControlsReachable() {
        assertEquals(OriginalViewerTap.TOGGLE_CHROME, originalViewerTapAction(-1f, 900f))
        assertEquals(OriginalViewerTap.TOGGLE_CHROME, originalViewerTapAction(950f, 900f))
        assertEquals(OriginalViewerTap.TOGGLE_CHROME, originalViewerTapAction(100f, 0f))
    }

    @Test
    fun swipeTurnsPageOnlyAtFitZoom() {
        assertEquals(ReaderTapZone.NEXT_PAGE, originalViewerSwipeAction(1f, -250f, 15f, 900f))
        assertEquals(ReaderTapZone.PREVIOUS_PAGE, originalViewerSwipeAction(1f, 250f, -15f, 900f))
        assertNull(originalViewerSwipeAction(1f, -120f, 15f, 900f), "不足 20% 不翻页")
        assertNull(originalViewerSwipeAction(1f, -250f, 200f, 900f), "竖向为主的滑动不翻页")
        assertNull(originalViewerSwipeAction(1.5f, -250f, 15f, 900f), "放大后横滑用于看谱，不抢页")
        assertNull(originalViewerSwipeAction(2f, 400f, 0f, 900f))
    }
}
