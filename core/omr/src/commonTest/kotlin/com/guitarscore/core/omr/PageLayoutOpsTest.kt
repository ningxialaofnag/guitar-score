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
    fun tabOnlyKeepsTabAndWhitensNotationWithSameGeometry() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        drawStaff(page, topRowY = 160, lines = 6, pitch = 13)
        val layout = detectPageLayout(page)

        val tabOnly = tabOnlyPage(page, layout)

        assertEquals(640, tabOnly.width)
        assertEquals(480, tabOnly.height)
        assertEquals(255, tabOnly.luminance(100, 60), "五线谱带应被涂白")
        assertEquals(0, tabOnly.luminance(100, 160), "TAB 带应保留")
        val reLayout = detectPageLayout(tabOnly)
        assertEquals(1, reLayout.systems.size)
        assertEquals(StaffKind.TAB, reLayout.systems.single().kind)
        assertEquals(6, reLayout.systems.single().lineCount)
    }

    @Test
    fun unknownSystemsAreRemovedFromBothViews() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 40, lines = 4, pitch = 10) // UNKNOWN
        drawStaff(page, topRowY = 160, lines = 5, pitch = 10) // NOTATION
        val layout = detectPageLayout(page)
        assertEquals(listOf(StaffKind.UNKNOWN, StaffKind.NOTATION), layout.systems.map { it.kind })

        val notationOnly = notationOnlyPage(page, layout)
        val notationLayout = detectPageLayout(notationOnly)
        assertEquals(1, notationLayout.systems.size)
        assertEquals(StaffKind.NOTATION, notationLayout.systems.single().kind)

        val tabOnly = tabOnlyPage(page, layout)
        val tabLayout = detectPageLayout(tabOnly)
        assertTrue(tabLayout.systems.isEmpty(), "既无 TAB，UNKNOWN 也被涂白后应无系统")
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
        assertFailsWith<IllegalArgumentException> { tabOnlyPage(page, wrongLayout) }
    }
}
