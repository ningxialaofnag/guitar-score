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

    @Test
    fun pageGeometryCentersTheFittedPage() {
        val fit = originalViewerPageGeometry(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            zoom = 1f,
        )
        assertEquals(1000f, fit.widthPx, 0.01f)
        assertEquals(1400f, fit.heightPx, 0.01f)
        assertEquals(0f, fit.insetX, 0.01f)
        assertEquals(50f, fit.insetY, 0.01f)

        // 放大超过适配后，页面从居中留白变成可滚动的整个视口。
        val zoomed = originalViewerPageGeometry(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            zoom = 2f,
        )
        assertEquals(2000f, zoomed.widthPx, 0.01f)
        assertEquals(2800f, zoomed.heightPx, 0.01f)
        assertEquals(0f, zoomed.insetX, 0.01f)
        assertEquals(0f, zoomed.insetY, 0.01f)
    }

    @Test
    fun pinchKeepsTheSpotBetweenTheFingers() {
        // 100% 整页居中时页面中心在屏幕中心；放大到 4× 后同一段谱必须仍在手指下面。
        val anchored = originalViewerZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            startZoom = 1f,
            startScrollX = 0,
            startScrollY = 0,
            startAnchorX = 500f,
            startAnchorY = 750f,
            currentAnchorX = 500f,
            currentAnchorY = 750f,
            newZoom = 4f,
        )
        assertEquals(1500, anchored.x)
        assertEquals(2050, anchored.y)
        // 反算：滚动后，手指中心仍落在起手时那一页位置（起手页内 x=500，y=700，×4）。
        assertEquals(500f * 4f, anchored.x + 500f, 0.01f)
        assertEquals(700f * 4f, anchored.y + 750f, 0.01f)
    }

    @Test
    fun pinchAlsoPansWithTheMovingFingersAndKeepsExistingScroll() {
        // 放大后继续收紧：同时带一点两指平移；起始滚动量要计入锚点。
        val anchored = originalViewerZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            startZoom = 2f,
            startScrollX = 400,
            startScrollY = 700,
            startAnchorX = 500f,
            startAnchorY = 750f,
            currentAnchorX = 520f,
            currentAnchorY = 800f,
            newZoom = 4f,
        )
        assertEquals(1280, anchored.x)
        assertEquals(2100, anchored.y)
    }

    @Test
    fun pinchAnchorNeverScrollsOutsideThePage() {
        val topLeft = originalViewerZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            startZoom = 1f,
            startScrollX = 0,
            startScrollY = 0,
            startAnchorX = 0f,
            startAnchorY = 0f,
            currentAnchorX = 0f,
            currentAnchorY = 0f,
            newZoom = 4f,
        )
        assertEquals(0, topLeft.x)
        assertEquals(0, topLeft.y)

        val bottomRight = originalViewerZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            startZoom = 4f,
            startScrollX = 3000,
            startScrollY = 4100,
            startAnchorX = 1000f,
            startAnchorY = 1500f,
            currentAnchorX = 1000f,
            currentAnchorY = 1500f,
            newZoom = 4f,
        )
        assertEquals(3000, bottomRight.x)
        assertEquals(4100, bottomRight.y)
    }

    @Test
    fun pinchAnchorFallsBackSafelyWithoutAPage() {
        val anchored = originalViewerZoomAnchor(
            viewportWidth = 0f,
            viewportHeight = 0f,
            imageWidth = 0,
            imageHeight = 0,
            startZoom = 1.25f,
            startScrollX = 37,
            startScrollY = 81,
            startAnchorX = 10f,
            startAnchorY = 20f,
            currentAnchorX = 15f,
            currentAnchorY = 25f,
            newZoom = 2f,
        )
        assertEquals(OriginalViewerZoomAnchor(37, 81), anchored)
    }

    @Test
    fun plusButtonKeepsTheScreenCenterInsteadOfTopLeft() {
        // 100% 整页居中时视口中心是页面中心；点一次 ＋ 到 125% 后，原中心仍留在中心。
        val atFit = originalViewerCenterZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            startZoom = 1f,
            startScrollX = 0,
            startScrollY = 0,
            newZoom = 1.25f,
        )
        assertEquals(125, atFit.x)
        // 整页时页面上下有 50 px 留白；放大后页面中心落在视口中心，y 也是 125。
        assertEquals(125, atFit.y)
        assertEquals(500f * 1.25f, atFit.x + 500f, 0.01f)
        assertEquals(700f * 1.25f, atFit.y + 750f, 0.01f)

        // 已放大并滚动后再点 ＋：用当前滚动量为起点，不跳回左上角。
        val fromScrolled = originalViewerCenterZoomAnchor(
            viewportWidth = 1000f,
            viewportHeight = 1500f,
            imageWidth = 1000,
            imageHeight = 1400,
            startZoom = 1.25f,
            startScrollX = 125,
            startScrollY = 125,
            newZoom = 1.5625f,
        )
        assertEquals(281, fromScrolled.x)
        assertEquals(344, fromScrolled.y)
    }
}
