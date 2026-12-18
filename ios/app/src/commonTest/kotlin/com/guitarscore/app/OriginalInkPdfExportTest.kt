package com.guitarscore.app

import com.guitarscore.app.annotation.NormalizedInkPoint
import com.guitarscore.app.annotation.OriginalInkStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OriginalInkPdfExportTest {

    private fun stroke(
        page: Int = 0,
        points: List<NormalizedInkPoint> = listOf(
            NormalizedInkPoint(0.1, 0.2),
            NormalizedInkPoint(0.4, 0.6),
        ),
        width: Double = 0.003,
        color: Long = 0xFF1D5FA8L,
    ) = OriginalInkStroke(1, page, points, color, width)

    @Test
    fun annotatedPdfNameAddsSuffixAndKeepsPdfExtension() {
        assertEquals("三页练习谱-批注.pdf", annotatedOriginalPdfExportFileName("三页练习谱.pdf"))
        assertEquals("Sonata-批注.pdf", annotatedOriginalPdfExportFileName("Sonata.PDF"))
        assertEquals("练琴谱-批注.pdf", annotatedOriginalPdfExportFileName("练琴谱"))
        assertEquals("a-批注.pdf", annotatedOriginalPdfExportFileName("folder/sub/a.pdf"))
        assertEquals("原谱-批注.pdf", annotatedOriginalPdfExportFileName("   "))
        assertEquals("原谱-批注.pdf", annotatedOriginalPdfExportFileName(".pdf"))
    }

    @Test
    fun annotatedPdfNameHasNoPathsAndRespectsExportLengthLimit() {
        val pathLike = annotatedOriginalPdfExportFileName("..\\..\\secret\\a.pdf")
        assertFalse(pathLike.contains('/') || pathLike.contains('\\'), pathLike)
        assertTrue(pathLike.endsWith(".pdf"), pathLike)
        val long = annotatedOriginalPdfExportFileName("长".repeat(100) + ".pdf")
        assertTrue(long.endsWith("-批注.pdf"), long)
        assertTrue(long.removeSuffix(".pdf").length <= MAX_EXPORT_NAME_CHARS, "$long")
    }

    @Test
    fun annotatedPdfNameReplacesKnownImageExtensionsButKeepsOrdinaryDots() {
        assertEquals("照片-批注.pdf", annotatedOriginalPdfExportFileName("照片.jpg"))
        assertEquals("扫描页-批注.pdf", annotatedOriginalPdfExportFileName("扫描页.JPEG"))
        assertEquals("相册-批注.pdf", annotatedOriginalPdfExportFileName("相册.png"))
        assertEquals("take1.final-批注.pdf", annotatedOriginalPdfExportFileName("take1.final.webp"))
        assertEquals("演出-批注.pdf", annotatedOriginalPdfExportFileName("演出.HEIC"))
        // 没有可识别的原谱扩展名时，名字里的点属于标题本身，不能剥掉。
        assertEquals("Op. 10-批注.pdf", annotatedOriginalPdfExportFileName("Op. 10"))
        assertEquals("Sonata.No.2-批注.pdf", annotatedOriginalPdfExportFileName("Sonata.No.2"))
    }

    @Test
    fun imagePdfPageSizeKeepsAspectRatioAndCapsLongSide() {
        assertEquals(2048 to 1536, originalInkImagePdfPageSize(4000.0, 3000.0))
        assertEquals(1536 to 2048, originalInkImagePdfPageSize(3000.0, 4000.0))
        assertEquals(1200 to 1600, originalInkImagePdfPageSize(1200.0, 1600.0))
        assertEquals(2048 to 2048, originalInkImagePdfPageSize(5000.0, 5000.0))
        assertNull(originalInkImagePdfPageSize(0.0, 100.0))
        assertNull(originalInkImagePdfPageSize(100.0, -1.0))
        assertNull(originalInkImagePdfPageSize(Double.NaN, 100.0))
        assertNull(originalInkImagePdfPageSize(100.0, Double.POSITIVE_INFINITY))
    }

    @Test
    fun pdfDetectionUsesExtensionOrMagicHeader() {
        assertTrue(isOriginalPdfBytes("score.PDF", ByteArray(0)))
        assertTrue(isOriginalPdfBytes("score", "%PDF-1.7".encodeToByteArray()))
        assertTrue(isOriginalPdfBytes("score.pdf", "%PDF-1.7".encodeToByteArray()))
        assertFalse(isOriginalPdfBytes("photo.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
        assertFalse(isOriginalPdfBytes("x", ByteArray(0)))
    }

    @Test
    fun argbColorsBecomeOriginalRgbaWithoutDarkModeBrightening() {
        val brown = originalInkRgba(0xFF7A5C3EL)
        assertEquals(0x7A / 255.0, brown.red)
        assertEquals(0x5C / 255.0, brown.green)
        assertEquals(0x3E / 255.0, brown.blue)
        assertEquals(1.0, brown.alpha)
        val blue = originalInkRgba(0xFF1D5FA8L)
        assertEquals(0x1D / 255.0, blue.red)
        assertEquals(0x5F / 255.0, blue.green)
        assertEquals(0xA8 / 255.0, blue.blue)
        // 半透明也如实保留，透明 0 不全黑。
        val clear = originalInkRgba(0x00123456L)
        assertEquals(0.0, clear.alpha)
        assertEquals(0x56 / 255.0, clear.blue)
    }

    @Test
    fun exportRejectsEmptyOutOfRangeOrInvalidInkInsteadOfDroppingIt() {
        assertNull(originalInkStrokesForPdfExport(emptyList(), 3))
        assertNull(originalInkStrokesForPdfExport(listOf(stroke()), 0))
        assertNull(originalInkStrokesForPdfExport(listOf(stroke(page = 3)), 3), "页号越界应整次拒绝")
        assertNull(originalInkStrokesForPdfExport(listOf(stroke(page = -1)), 3))
        assertNull(
            originalInkStrokesForPdfExport(
                listOf(stroke(page = 0, points = listOf(NormalizedInkPoint(1.1, 0.5)))),
                1,
            ),
        )
        assertNull(originalInkStrokesForPdfExport(listOf(stroke(width = 0.0)), 1))
        assertNull(originalInkStrokesForPdfExport(listOf(stroke(width = Double.NaN)), 1))
        assertNull(originalInkStrokesForPdfExport(listOf(stroke(points = emptyList())), 1))
    }

    @Test
    fun exportKeepsValidStrokesFromAllPagesAndDropsOnlyEmptyPointLists() {
        val a = stroke(page = 0)
        val b = stroke(page = 2, points = listOf(NormalizedInkPoint(0.0, 0.0), NormalizedInkPoint(1.0, 1.0)))
        val empty = stroke(page = 1, points = emptyList())
        val usable = assertNotNull(originalInkStrokesForPdfExport(listOf(a, empty, b), 3))
        assertEquals(listOf(a, b), usable)
        assertEquals(2, usable.size)
    }

    @Test
    fun visualNormalizedPointsMapToOriginalPdfUserSpaceForAllFourRotations() {
        // MediaBox 左下角非零；u=0.1, v=0.2。
        val x = 5.0
        val y = 7.0
        val w = 200.0
        val h = 100.0
        assertEquals(25f to 87f, originalInkPdfPoint(0.1, 0.2, w, h, x, y, 0))
        // 顺时针 90°：显示向右 = 原始向上；显示向下 = 原始向右。
        assertEquals(45f to 17f, originalInkPdfPoint(0.1, 0.2, w, h, x, y, 90))
        assertEquals(185f to 87f, originalInkPdfPoint(0.1, 0.2, w, h, x, y, 180))
        // 顺时针 270°：显示向右 = 原始向下；显示向下 = 原始向左。
        assertEquals(165f to 97f, originalInkPdfPoint(0.1, 0.2, w, h, x, y, 270))
        // 负角与超过一圈的角度按同一方向归一。
        assertEquals(45f to 17f, originalInkPdfPoint(0.1, 0.2, w, h, x, y, 450))
        assertEquals(45f to 17f, originalInkPdfPoint(0.1, 0.2, w, h, x, y, -270))
    }

    @Test
    fun rotatedCornersStayInsideTheRotatedMediaBox() {
        for (rotation in listOf(0, 90, 180, 270)) {
            for ((u, v) in listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0)) {
                val (x, y) = originalInkPdfPoint(u, v, 200.0, 100.0, 5.0, 7.0, rotation)
                assertTrue(x in 5f..205f && y in 7f..107f, "rotation=$rotation ($u,$v) -> ($x,$y)")
                // 四个角都是 MediaBox 的角点（翻转后仍是 5/205、7/107）。
                assertTrue(x == 5f || x == 205f, "corner x($rotation,$u,$v)=$x")
                assertTrue(y == 7f || y == 107f, "corner y($rotation,$u,$v)=$y")
            }
        }
    }
}
