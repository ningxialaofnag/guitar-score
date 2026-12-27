package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 原乐谱查看器（整改 E）浏览不变量：
 * - PDF 按显示宽度分档重栅格（不是识别链的 2400 px 固定图），放大只升档、上限明确；
 * - 已渲染位图够清晰时不重画；
 * - 页号跨重启持久化：会话内存优先、冷启动取偏好、按页数夹紧。
 */
class OriginalViewerTest {

    @Test
    fun render_width_quantizes_up_and_caps() {
        assertEquals(768, originalPageRenderWidth(200f, 1f))
        assertEquals(1536, originalPageRenderWidth(1000f, 1f))
        assertEquals(2560, originalPageRenderWidth(2000f, 1f))
        assertEquals(3072, originalPageRenderWidth(2000f, 2f))
        assertEquals(3072, originalPageRenderWidth(4000f, 4f))
        assertEquals(ORIGINAL_DISPLAY_MAX_RENDER_WIDTH, originalPageRenderWidth(10_000f, 4f))
    }

    @Test
    fun render_width_is_monotonic_and_survives_bad_input() {
        val viewports = listOf(200f, 700f, 1000f, 1500f, 2000f, 2500f, 3000f)
        val zooms = listOf(0.5f, 1f, 2f, 4f)
        for (zoom in zooms) {
            val widths = viewports.map { viewport -> originalPageRenderWidth(viewport, zoom) }
            assertEquals(widths.sorted(), widths, "视口越大目标宽不降（zoom=$zoom）")
        }
        for (viewport in viewports) {
            val widths = zooms.map { zoom -> originalPageRenderWidth(viewport, zoom) }
            assertEquals(widths.sorted(), widths, "放大目标宽不降（viewport=$viewport）")
        }
        assertEquals(768, originalPageRenderWidth(Float.NaN, 1f))
        assertEquals(768, originalPageRenderWidth(-10f, 1f))
        assertEquals(768, originalPageRenderWidth(0f, 1f))
        assertEquals(768, originalPageRenderWidth(100f, Float.NaN))
        assertEquals(768, originalPageRenderWidth(100f, 1f), "分档向上取整")
    }

    @Test
    fun rerender_only_when_existing_bitmap_is_not_sharp_enough() {
        assertTrue(originalPageNeedsRerender(null, 1536))
        assertTrue(originalPageNeedsRerender(1024, 1536))
        assertFalse(originalPageNeedsRerender(1536, 1536))
        assertFalse(originalPageNeedsRerender(2560, 1536), "缩小沿用已有的更清晰位图")
    }

    @Test
    fun render_failure_copy_is_plain_language_and_gives_next_steps() {
        val copy = "$ORIGINAL_PAGE_RENDER_FAILURE_TITLE $ORIGINAL_PAGE_RENDER_FAILURE_BODY"
        assertTrue("原谱页面无法显示" in copy)
        assertTrue("原谱文件可能已损坏" in copy)
        assertTrue("重试" in copy)
        assertTrue("返回曲库" in copy)
        assertTrue("重新导入一份完好的原谱" in copy)
        assertFalse("Exception" in copy, "不向用户暴露异常类名")
        assertFalse("NullPointer" in copy, "不向用户暴露异常类名")
    }

    @Test
    fun original_page_persists_per_original_and_clamps_to_page_count() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(0, settings.loadOriginalPage("a"))

        // 模拟冷启动：没有会话内存，只有偏好里的页号。
        var session = emptyMap<String, Int>()
        session = rememberOriginalViewerPage(session, settings, "a", 4, 10)
        assertEquals(4, settings.loadOriginalPage("a"))
        assertEquals(4, originalInitialViewerPage(emptyMap(), settings, "a", 10))
        assertEquals(4, originalInitialViewerPage(session, settings, "a", 10))

        // 两份原谱互不影响。
        rememberOriginalViewerPage(session, settings, "b", 2, 5)
        assertEquals(4, settings.loadOriginalPage("a"))
        assertEquals(2, settings.loadOriginalPage("b"))

        // 偏好里的页号超出当前页数时夹紧到末页；空页数夹到 0。
        settings.saveOriginalPage("oversize", 99)
        assertEquals(3, originalInitialViewerPage(emptyMap(), settings, "oversize", 4))
        settings.saveOriginalPage("stale", 99)
        assertEquals(3, originalInitialViewerPage(emptyMap(), settings, "stale", 4))
        assertEquals(0, originalInitialViewerPage(emptyMap(), settings, "stale", 0))

        // 负数不写入。
        settings.saveOriginalPage("neg", -5)
        assertEquals(0, settings.loadOriginalPage("neg"))
        rememberOriginalViewerPage(emptyMap(), settings, "neg", -2, 4)
        assertEquals(0, settings.loadOriginalPage("neg"))
    }
}
