package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScanOriginalTest {

    private fun luminance(width: Int, height: Int, background: Int, rect: ScanCropRect?, paper: Int): ByteArray {
        val out = ByteArray(width * height) { background.toByte() }
        if (rect != null) {
            for (y in rect.y until rect.y + rect.height) {
                for (x in rect.x until rect.x + rect.width) {
                    out[y * width + x] = paper.toByte()
                }
            }
        }
        return out
    }

    @Test
    fun brightPaperOnDarkTableBecomesCropBoundsWithMargin() {
        val paper = ScanCropRect(x = 20, y = 15, width = 60, height = 90)
        val bounds = scanPaperCropBounds(100, 120, luminance(100, 120, 25, paper, 235))
        assertNotNull(bounds)
        // 不扩边距，直接裁到亮区：纸面 (20..79, 15..104)。
        assertEquals(20, bounds.x)
        assertEquals(15, bounds.y)
        assertEquals(60, bounds.width)
        assertEquals(90, bounds.height)
    }

    @Test
    fun darkInkInsidePaperDoesNotChangePaperBounds() {
        val width = 120
        val height = 160
        val paper = ScanCropRect(x = 30, y = 20, width = 60, height = 120)
        val pixels = luminance(width, height, 30, paper, 240)
        // 纸上画几行黑墨（谱线/符头）。
        for (line in 0 until 6) {
            val y = 40 + line * 16
            for (x in 35 until 85) pixels[y * width + x] = 20
        }
        val bounds = scanPaperCropBounds(width, height, pixels)
        assertNotNull(bounds)
        assertTrue(bounds.x <= paper.x && bounds.y <= paper.y)
        assertTrue(bounds.x + bounds.width >= paper.x + paper.width)
        assertTrue(bounds.y + bounds.height >= paper.y + paper.height)
    }

    @Test
    fun fullPaperFrameIsNotCropped() {
        val pixels = ByteArray(80 * 80) { 240.toByte() }
        assertNull(scanPaperCropBounds(80, 80, pixels))
    }

    @Test
    fun smallBrightObjectIsNotCropped() {
        val small = ScanCropRect(x = 40, y = 40, width = 20, height = 20)
        assertNull(scanPaperCropBounds(100, 100, luminance(100, 100, 20, small, 240)))
    }

    @Test
    fun allDarkFrameIsNotCropped() {
        val pixels = ByteArray(60 * 60) { 12.toByte() }
        assertNull(scanPaperCropBounds(60, 60, pixels))
    }

    @Test
    fun invalidLuminanceSizeIsNotCropped() {
        assertNull(scanPaperCropBounds(10, 10, ByteArray(5)))
        assertNull(scanPaperCropBounds(4, 4, ByteArray(16) { 240.toByte() }))
    }

    @Test
    fun cropBoundsScaleFromAnalysisImageToFullResolution() {
        val scaled = scaleScanCropBounds(
            ScanCropRect(x = 100, y = 50, width = 800, height = 600),
            analysisWidth = 1024,
            analysisHeight = 768,
            imageWidth = 3024,
            imageHeight = 2268,
        )
        // 100*3024/1024=295；50*2268/768=147；右 900*3024/1024=2657；下 650*2268/768=1919。
        // 四边再向内收 2 像素去掉纸边混色。
        assertEquals(ScanCropRect(x = 297, y = 149, width = 2358, height = 1768), scaled)
    }

    @Test
    fun cropBoundsScaleClampsToImageEdges() {
        val scaled = scaleScanCropBounds(
            ScanCropRect(x = 0, y = 0, width = 100, height = 100),
            analysisWidth = 100,
            analysisHeight = 100,
            imageWidth = 50,
            imageHeight = 40,
        )
        // 整图映射后再收 2 像素。
        assertEquals(ScanCropRect(x = 2, y = 2, width = 46, height = 36), scaled)
        // 非正尺寸时退回整图尺寸，调用方不会裁到图外。
        val degenerate = scaleScanCropBounds(
            ScanCropRect(0, 0, 10, 10),
            analysisWidth = 0,
            analysisHeight = 0,
            imageWidth = 30,
            imageHeight = 20,
        )
        assertEquals(ScanCropRect(0, 0, 30, 20), degenerate)
        assertTrue(degenerate.width <= 30 && degenerate.height <= 20)
    }

    @Test
    fun scannedPdfNameIsContentBoundAndChinese() {
        val first = scannedPdfName("pdf-one".encodeToByteArray())
        val second = scannedPdfName("pdf-two".encodeToByteArray())
        assertTrue(first.startsWith("扫描-"), first)
        assertTrue(first.endsWith(".pdf"), first)
        assertEquals("扫描-".length + 8 + ".pdf".length, first.length)
        assertTrue(first != second)
        assertEquals(first, scannedPdfName("pdf-one".encodeToByteArray()))
    }

    @Test
    fun nextScannedOriginalNameIsReadableAndIncrementsPastExistingScans() {
        assertEquals("扫描原谱 1.pdf", nextScannedOriginalName(emptyList()))
        assertEquals(
            "扫描原谱 4.pdf",
            nextScannedOriginalName(listOf("扫描原谱 1.pdf", "扫描原谱 3.pdf", "夜曲.pdf")),
        )
        assertEquals(
            "扫描原谱 1.pdf",
            nextScannedOriginalName(listOf("扫描原谱 草稿.pdf", "其他 9.pdf")),
        )
    }

    @Test
    fun emptyPhotoDoesNotProduceArchive() {
        assertNull(scannedOriginalFromPhoto(ByteArray(0)))
    }

    @Test
    fun emptyPhotoBatchDoesNotProduceArchive() {
        assertNull(scannedOriginalFromPhotos(emptyList()))
    }

    @Test
    fun anyEmptyPhotoRejectsTheWholeBatch() {
        // 多页原谱不能悄悄少一页：有一张是空数据就整批失败，界面会让用户重选。
        assertNull(scannedOriginalFromPhotos(listOf(ByteArray(0), ByteArray(8) { 1 })))
        assertNull(scannedOriginalFromPhotos(listOf(ByteArray(8) { 1 }, ByteArray(0))))
    }
}
