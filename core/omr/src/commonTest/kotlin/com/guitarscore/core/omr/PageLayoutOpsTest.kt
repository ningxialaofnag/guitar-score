package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class PageLayoutOpsTest {

    private val white: Byte = 255.toByte()
    private val black: Byte = 0.toByte()

    private fun whitePage(width: Int, height: Int): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { white })

    private fun fillRect(image: GrayImage, left: Int, top: Int, right: Int, bottom: Int, value: Byte) {
        for (y in top until bottom) {
            for (x in left until right) image.pixels[y * image.width + x] = value
        }
    }

    private fun drawStaff(
        image: GrayImage,
        topRowY: Int,
        lines: Int,
        pitch: Int,
        thickness: Int = 2,
        left: Int = 24,
        right: Int = image.width - 24,
    ) {
        for (i in 0 until lines) {
            val y0 = topRowY + i * pitch
            fillRect(image, left, y0, right, y0 + thickness, black)
        }
    }

    @Test
    fun notationOnlyKeepsNotationAndWhitensTabWithSameGeometry() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        drawStaff(page, topRowY = 160, lines = 6, pitch = 13)
        val layout = detectPageLayout(page)
        assertEquals(2, layout.systems.size)

        val notationOnly = notationOnlyPage(page, layout)

        assertEquals(640, notationOnly.width)
        assertEquals(480, notationOnly.height)
        // 五线谱带内像素保持原样
        assertEquals(page.luminance(100, 60), notationOnly.luminance(100, 60))
        assertEquals(0, notationOnly.luminance(100, 60))
        // TAB 带内像素被涂白
        assertEquals(0, page.luminance(100, 160), "原图 TAB 线应是黑的")
        assertEquals(255, notationOnly.luminance(100, 160))
        assertEquals(255, notationOnly.luminance(100, 160 + 5 * 13))
        // 原图不被修改
        assertEquals(0, page.luminance(100, 160))

        // 重新切版：只剩一个五线谱系统
        val reLayout = detectPageLayout(notationOnly)
        assertEquals(1, reLayout.systems.size)
        assertEquals(StaffKind.NOTATION, reLayout.systems.single().kind)
        assertEquals(5, reLayout.systems.single().lineCount)
    }

    @Test
    fun tabOnlyPageWhitensTabButKeepsNotationAndUnknown() {
        val page = whitePage(640, 620)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        drawStaff(page, topRowY = 220, lines = 6, pitch = 12)
        drawStaff(page, topRowY = 420, lines = 4, pitch = 12)
        val layout = detectPageLayout(page)
        assertEquals(
            listOf(StaffKind.NOTATION, StaffKind.TAB, StaffKind.UNKNOWN),
            layout.systems.map { it.kind },
        )

        val out = tabOnlyPage(page, layout)

        // 五线谱系统保持原样
        assertEquals(0, out.luminance(100, 60), "NOTATION 谱线应保留")
        assertEquals(0, out.luminance(100, 60 + 4 * 10))
        // TAB 系统被涂白
        assertEquals(0, page.luminance(100, 220), "原图 TAB 线应是黑的")
        assertEquals(255, out.luminance(100, 220))
        assertEquals(255, out.luminance(100, 220 + 5 * 12))
        // UNKNOWN（缺线的五线谱）保留，不能整段丢音
        assertEquals(0, page.luminance(100, 420), "原图 UNKNOWN 线应是黑的")
        assertEquals(0, out.luminance(100, 420))
        assertEquals(0, out.luminance(100, 420 + 3 * 12))
        // 原图不被修改
        assertEquals(0, page.luminance(100, 220))
    }

    @Test
    fun sixLinesWithStemsAreNotationNotTab() {
        val page = whitePage(640, 400)
        drawStaff(page, topRowY = 88, lines = 6, pitch = 12)
        // 谱表上方的符梁行 + 密集符干：五线谱被误看成 6 线，但符干说明它是记谱。
        for (x in 80 until 560 step 20) {
            fillRect(page, x, 104, x + 2, 146, black)
        }
        val layout = detectPageLayout(page)
        assertEquals(1, layout.systems.size)
        assertEquals(StaffKind.NOTATION, layout.systems.single().kind)
        assertEquals(6, layout.systems.single().lineCount)

        // TAB-only 视图不会把这种六线组涂白（它其实是五线谱），整页保留原像素。
        val tabOnly = tabOnlyPage(page, layout)
        assertEquals(0, tabOnly.luminance(130, 88))
    }

    @Test
    fun emptyLayoutReturnsIndependentCopy() {
        val page = whitePage(320, 240)
        val layout = PageLayout(320, 240, emptyList(), listOf("no_staff_lines"))

        val notationOnly = notationOnlyPage(page, layout)

        assertNotSame(page.pixels, notationOnly.pixels)
        assertTrue(notationOnly.pixels.contentEquals(page.pixels))
    }

    @Test
    fun mismatchedLayoutDimensionsAreRejected() {
        val page = whitePage(640, 480)
        val wrongLayout = PageLayout(320, 240, emptyList(), emptyList())
        assertFailsWith<IllegalArgumentException> { notationOnlyPage(page, wrongLayout) }
    }
}
