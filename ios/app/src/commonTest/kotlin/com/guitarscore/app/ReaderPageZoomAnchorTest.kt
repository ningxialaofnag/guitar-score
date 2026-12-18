package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderPageZoomAnchorTest {

    @Test
    fun centerPinchKeepsThePointBetweenFingers() {
        // 1000×1000 视口、1:1 页面、zoom 1，双指在正中央从 1× 张到 2×。
        val scroll = readerPageZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1000f,
            pageAspect = 1f,
            startZoom = 1f,
            startScrollX = 0,
            startScrollY = 0,
            startAnchorX = 500f,
            startAnchorY = 500f,
            currentAnchorX = 500f,
            currentAnchorY = 500f,
            newZoom = 2f,
        )
        assertEquals(500, scroll.x)
        assertEquals(500, scroll.y)
    }

    @Test
    fun movingTwoFingersPansTheAnchoredScore() {
        // 起手时两指在 (400,600)，结束时已在 (430,620)；被按住的页面点跟着手走。
        val scroll = readerPageZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1000f,
            pageAspect = 1f,
            startZoom = 2f,
            startScrollX = 300,
            startScrollY = 500,
            startAnchorX = 400f,
            startAnchorY = 600f,
            currentAnchorX = 430f,
            currentAnchorY = 620f,
            newZoom = 3f,
        )
        assertEquals(620, scroll.x)
        assertEquals(1030, scroll.y)
    }

    @Test
    fun centerButtonAccountsForLetterboxInset() {
        // 视口 1000×1200，页面 1:1：1× 时上下各留 100，2× 后从居中变为可滚。
        val before = readerPageZoomGeometry(1000f, 1200f, 1f, 1f)
        assertEquals(100f, before.insetY)
        assertEquals(0f, before.insetX)
        val scroll = readerPageCenterZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1200f,
            pageAspect = 1f,
            startZoom = 1f,
            startScrollX = 0,
            startScrollY = 0,
            newZoom = 2f,
        )
        assertEquals(500, scroll.x)
        assertEquals(400, scroll.y)
        val after = readerPageZoomGeometry(1000f, 1200f, 1f, 2f)
        assertEquals(0f, after.insetY)
        // 屏幕上原来的中心点 (500,600) 仍在视口中心。
        assertEquals(600f, after.insetY + (0 + 600f - before.insetY) * 2f - scroll.y, 0.01f)
    }

    @Test
    fun zoomingOutClampsAtTheTopLeftWhenPageFits() {
        val scroll = readerPageCenterZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1200f,
            pageAspect = 1f,
            startZoom = 2f,
            startScrollX = 1000,
            startScrollY = 1000,
            newZoom = 1f,
        )
        assertEquals(0, scroll.x)
        assertEquals(0, scroll.y)
    }

    @Test
    fun anchorIsClampedToTheNewScrollableRange() {
        // 3× 收拢回 2× 后横向可滚只有 1000；锚点公式可能大于当前范围。
        val scroll = readerPageZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1000f,
            pageAspect = 1f,
            startZoom = 3f,
            startScrollX = 2000,
            startScrollY = 2000,
            startAnchorX = 100f,
            startAnchorY = 100f,
            currentAnchorX = 100f,
            currentAnchorY = 100f,
            newZoom = 2f,
        )
        assertEquals(1000, scroll.x)
        assertEquals(1000, scroll.y)
    }

    @Test
    fun invalidGeometryFallsBackToCurrentScroll() {
        val scroll = readerPageZoomAnchor(
            viewportWidth = 0f,
            viewportHeight = 800f,
            pageAspect = 0.75f,
            startZoom = 1f,
            startScrollX = 12,
            startScrollY = 34,
            startAnchorX = 10f,
            startAnchorY = 20f,
            currentAnchorX = 30f,
            currentAnchorY = 40f,
            newZoom = 2f,
        )
        assertEquals(ReaderPageScroll(12, 34), scroll)
        assertEquals(ReaderPageScroll(0, 0), readerPageZoomGeometry(0f, 0f, 0f, 1f).let {
            ReaderPageScroll(it.insetX.toInt(), it.insetY.toInt())
        })
    }

    @Test
    fun tapZonesStayScreenRelativeAfterHorizontalZoomScroll() {
        // 4× 页面宽 4000，视口 1000；滚到 700 后点屏幕中央：内容坐标 1200。
        // 旧做法直接用内容宽度 4000 算，1200 落在左 1/3，翻到上一页而唤不出工具。
        assertEquals(ReaderTapZone.PREVIOUS_PAGE, readerTapZone(1200f, 4000f))
        assertEquals(ReaderTapZone.CENTER, readerScreenTapZone(1200f, 700, 1000f))
        assertEquals(ReaderTapZone.NEXT_PAGE, readerScreenTapZone(1600f, 700, 1000f))
        assertEquals(ReaderTapZone.PREVIOUS_PAGE, readerScreenTapZone(700f, 700, 1000f))
    }

    @Test
    fun zoomStepChangeUsesToleranceNotEquality() {
        assertTrue(readerZoomChangedEnough(1f, 1.25f))
        assertFalse(readerZoomChangedEnough(1f, 1.00001f))
    }
}
