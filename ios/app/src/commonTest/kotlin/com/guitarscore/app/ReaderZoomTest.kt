package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 看谱页缩放口径：整页、按宽（1.0）、100% 与百分比显示。
 */
class ReaderZoomTest {

    @Test
    fun wholePageFitsHeightWhenViewportIsWide() {
        // 横屏阅读区 1400×900 px，页面 1032×1376；按宽 1.356×，整页约 0.482×按宽。
        val zoom = readerWholePageZoom(1400f, 900f, 1032.0, 1376.0)
        assertEquals(900f / 1376f / (1400f / 1032f), zoom, 0.0001f)
        // 页面在整页下高度刚好放下，宽度不超出。
        assertEquals(900f, 1376f * (1400f / 1032f) * zoom, 0.1f)
    }

    @Test
    fun wholePageStaysAtFitWidthWhenViewportIsTall() {
        // 竖屏阅读区比页面更“瘦长”：按宽已经能整页放下，整页即为 1.0。
        assertEquals(1f, readerWholePageZoom(900f, 1300f, 1032.0, 1376.0), 0.0001f)
    }

    @Test
    fun wholePageRespectsLowerZoomBound() {
        // 横屏矮视口需要缩到 0.5 以下才能整页显示。
        assertEquals(READER_MIN_ZOOM, readerWholePageZoom(1400f, 450f, 1032.0, 1376.0), 0.0001f)
        assertEquals(1f, readerWholePageZoom(0f, 700f, 1032.0, 1376.0), 0.0001f)
    }

    @Test
    fun actualSizeIsOneLayoutPixelPerPhysicalPixel() {
        val zoom = readerActualSizeZoom(2064f, 1032.0)
        // 按宽时页面 2064 px 宽 = 2× 排版像素，100% 要缩到半倍。
        assertEquals(0.5f, zoom, 0.0001f)
        assertEquals("100", readerDisplayPercent(zoom, 2064f, 1032.0).toString())
        // 双页时每个页槽只有一半宽度，100% 相对按宽的倍数翻倍。
        assertEquals(1f, readerActualSizeZoom(2064f, 1032.0, visiblePages = 2), 0.0001f)
    }

    @Test
    fun displayPercentUsesActualPhysicalScale() {
        assertEquals(100, readerDisplayPercent(0.5f, 2064f, 1032.0))
        assertEquals(200, readerDisplayPercent(1f, 2064f, 1032.0))
        assertEquals(400, readerDisplayPercent(2f, 2064f, 1032.0))
        assertEquals("100", readerDisplayPercent(1f, 0f, 1032.0).toString())
    }

    @Test
    fun chromeBarsShrinkFitWidthToWholePageOnly() {
        // 顶栏+底栏出现、按宽会把四行页切底：按宽临时收进整页。
        assertEquals(0.62f, readerChromeFitZoom(1f, 0.62f, ReaderZoomMode.FIT_WIDTH, chromeVisible = true), 0.0001f)
        // 控件收起回到按宽；用户自己选的整页/100%/自定义缩放不被改写。
        assertEquals(1f, readerChromeFitZoom(1f, 0.62f, ReaderZoomMode.FIT_WIDTH, chromeVisible = false), 0.0001f)
        assertEquals(0.62f, readerChromeFitZoom(0.62f, 0.62f, ReaderZoomMode.WHOLE_PAGE, chromeVisible = true), 0.0001f)
        assertEquals(1.5f, readerChromeFitZoom(1.5f, 0.62f, ReaderZoomMode.CUSTOM, chromeVisible = true), 0.0001f)
        assertEquals(0.4f, readerChromeFitZoom(0.4f, 0.62f, ReaderZoomMode.CUSTOM, chromeVisible = true), 0.0001f)
    }

    @Test
    fun zoomStepClampsBothEnds() {
        assertEquals(READER_MAX_ZOOM, (READER_MAX_ZOOM * READER_ZOOM_STEP).let(::readerClampZoom), 0.0001f)
        assertEquals(READER_MIN_ZOOM, (READER_MIN_ZOOM / READER_ZOOM_STEP).let(::readerClampZoom), 0.0001f)
        assertEquals(1.25f, 1f * READER_ZOOM_STEP, 0.0001f)
    }

    @Test
    fun modeResolverRecomputesQuickModesFromCurrentSlot() {
        assertEquals(1f, readerResolveZoom(ReaderZoomMode.FIT_WIDTH, 2f, 0.6f, 0.4f))
        assertEquals(0.6f, readerResolveZoom(ReaderZoomMode.WHOLE_PAGE, 2f, 0.6f, 0.4f))
        assertEquals(0.4f, readerResolveZoom(ReaderZoomMode.ACTUAL, 2f, 0.6f, 0.4f))
        assertEquals(2f, readerResolveZoom(ReaderZoomMode.CUSTOM, 2f, 0.6f, 0.4f))
        assertEquals(READER_MAX_ZOOM, readerResolveZoom(ReaderZoomMode.CUSTOM, 99f, 0.6f, 0.4f))
    }
}
