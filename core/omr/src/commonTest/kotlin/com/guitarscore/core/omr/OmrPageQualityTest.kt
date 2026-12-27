package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OmrPageQualityTest {

    private fun whitePage(width: Int, height: Int): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { 255.toByte() })

    private fun fillRect(image: GrayImage, left: Int, top: Int, right: Int, bottom: Int, value: Byte) {
        for (y in top until bottom) {
            for (x in left until right) image.pixels[y * image.width + x] = value
        }
    }

    /** 画五线谱；[brokenEvery] > 0 时每画 [brokenEvery] 段留 16 px 断口。 */
    private fun drawStaff(
        image: GrayImage,
        topRowY: Int,
        pitch: Int,
        thickness: Int = 2,
        left: Int = 40,
        right: Int = image.width - 40,
        brokenEvery: Int = 0,
    ) {
        for (i in 0 until 5) {
            val y0 = topRowY + i * pitch
            if (brokenEvery <= 0) {
                fillRect(image, left, y0, right, y0 + thickness, 0.toByte())
            } else {
                var x = left
                while (x < right) {
                    val end = minOf(x + brokenEvery, right)
                    fillRect(image, x, y0, end, y0 + thickness, 0.toByte())
                    x = end + 16
                }
            }
        }
    }

    private fun cleanPage(): GrayImage {
        val page = whitePage(800, 600)
        drawStaff(page, topRowY = 80, pitch = 12)
        drawStaff(page, topRowY = 300, pitch = 12)
        // 加一些符头/符干，接近真实谱面的墨量（也能把拉普拉斯方差抬到 100 以上）。
        for (x in 60..700 step 40) {
            fillRect(page, x, 70 + (x % 3) * 6, x + 10, 70 + (x % 3) * 6 + 14, 0.toByte())
            fillRect(page, x + 4, 70 + (x % 3) * 6, x + 6, 180, 0.toByte())
        }
        return page
    }

    private fun boxBlur(image: GrayImage, passes: Int): GrayImage {
        var current = image
        repeat(passes) {
            val w = current.width
            val h = current.height
            val out = ByteArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sum = 0
                    var n = 0
                    for (dy in -1..1) for (dx in -1..1) {
                        val px = x + dx
                        val py = y + dy
                        if (px in 0 until w && py in 0 until h) {
                            sum += current.pixels[py * w + px].toInt() and 0xFF
                            n++
                        }
                    }
                    out[y * w + x] = (sum / n).toByte()
                }
            }
            current = GrayImage(w, h, out)
        }
        return current
    }

    private fun codes(quality: OmrPageQuality): Set<PageQualityCode> =
        quality.warnings.map { it.code }.toSet()

    @Test
    fun `clean crisp staff page has no quality warnings`() {
        val quality = OmrPageQualityAnalyzer.analyze(cleanPage())
        assertTrue(
            quality.warnings.isEmpty(),
            "干净页不应有警告，实际：${quality.warnings.map { it.code to it.message }}",
        )
        val metrics = quality.metrics
        assertEquals(800, metrics.widthPx)
        assertEquals(600, metrics.heightPx)
        assertEquals(12.0, assertNotNull(metrics.staffLineSpacingPx), 1.0)
        assertEquals(2, metrics.notationSystemCount)
        assertTrue(metrics.sharpness > 100.0, "锐度应 >100，实际 ${metrics.sharpness}")
        assertTrue(metrics.bimodalMissingFraction < 0.30)
        assertTrue(abs(metrics.skewAngleDegrees) <= 0.1)
    }

    @Test
    fun `blurred page reports low sharpness`() {
        val blurred = boxBlur(cleanPage(), passes = 6)
        val quality = OmrPageQualityAnalyzer.analyze(blurred)
        assertTrue(quality.metrics.sharpness < 100.0, "糊页锐度应 <100，实际 ${quality.metrics.sharpness}")
        assertTrue(PageQualityCode.SHARPNESS in codes(quality), "应报锐度警告：${quality.warnings}")
    }

    @Test
    fun `small staff line spacing reports low resolution`() {
        val page = whitePage(800, 600)
        drawStaff(page, topRowY = 100, pitch = 6)
        drawStaff(page, topRowY = 300, pitch = 6)
        val quality = OmrPageQualityAnalyzer.analyze(page)
        val spacing = assertNotNull(quality.metrics.staffLineSpacingPx, "应检出五线谱，警告=${quality.warnings}")
        assertTrue(spacing < 8.0, "线距应 <8 px，实际 $spacing")
        assertTrue(PageQualityCode.RESOLUTION in codes(quality), "应报分辨率警告：${quality.warnings}")
    }

    @Test
    fun `low contrast washed out page reports exposure`() {
        val source = cleanPage()
        val washed = ByteArray(source.pixels.size) { index ->
            val v = source.pixels[index].toInt() and 0xFF
            (128 + ((v - 128) * 0.1)).toInt().coerceIn(0, 255).toByte()
        }
        val quality = OmrPageQualityAnalyzer.analyze(GrayImage(source.width, source.height, washed))
        assertTrue(
            quality.metrics.bimodalMissingFraction > 0.30,
            "低对比页双峰缺失应 >30%，实际 ${quality.metrics.bimodalMissingFraction}",
        )
        assertTrue(PageQualityCode.EXPOSURE in codes(quality), "应报曝光警告：${quality.warnings}")
    }

    @Test
    fun `broken staff lines report line continuity`() {
        val page = whitePage(800, 600)
        drawStaff(page, topRowY = 80, pitch = 12, brokenEvery = 40)
        drawStaff(page, topRowY = 300, pitch = 12, brokenEvery = 40)
        val quality = OmrPageQualityAnalyzer.analyze(page)
        assertTrue(
            quality.metrics.notationSystemCount >= 1,
            "断线页仍应检出五线谱（否则无法测断裂），layouts=${quality.metrics}",
        )
        assertTrue(
            quality.metrics.lineBreakFraction > 0.15,
            "断裂占比应 >15%，实际 ${quality.metrics.lineBreakFraction}",
        )
        assertTrue(PageQualityCode.LINE_CONTINUITY in codes(quality), "应报断线警告：${quality.warnings}")
    }

    @Test
    fun `sparse clean page with under one percent ink is not reported as exposure`() {
        // 大页只画两条稀疏五线谱：墨迹约 0.4%，干净页不应因墨少被判「双峰缺失」。
        val page = whitePage(2000, 2000)
        drawStaff(page, topRowY = 200, pitch = 16, left = 100, right = 900)
        drawStaff(page, topRowY = 800, pitch = 16, left = 100, right = 900)
        val quality = OmrPageQualityAnalyzer.analyze(page)
        assertTrue(
            quality.metrics.notationSystemCount >= 1,
            "应检出五线谱：${quality.metrics}",
        )
        assertTrue(
            quality.metrics.darkPeak != null,
            "约 0.4% 的墨迹应仍能形成暗峰，实际 ${quality.metrics.darkPeak}",
        )
        assertTrue(
            PageQualityCode.EXPOSURE !in codes(quality),
            "干净稀疏页不应报曝光：缺失=${quality.metrics.bimodalMissingFraction}，${quality.warnings}",
        )
    }

    @Test
    fun `blank page reports no staff`() {
        val quality = OmrPageQualityAnalyzer.analyze(whitePage(400, 300))
        assertTrue(PageQualityCode.NO_STAFF in codes(quality), "空白页应报未检出谱表：${quality.warnings}")
        assertEquals(0, quality.metrics.notationSystemCount)
    }

    @Test
    fun `ten degree tilt reports tilt warning`() {
        val tilted = GrayImageRotator.rotate(cleanPage(), 10.0)
        val quality = OmrPageQualityAnalyzer.analyze(tilted)
        assertTrue(
            abs(abs(quality.metrics.skewAngleDegrees) - 10.0) <= 0.6,
            "倾斜应估计约 10°，实际 ${quality.metrics.skewAngleDegrees}",
        )
        assertTrue(PageQualityCode.TILT in codes(quality), "应报倾斜警告：${quality.warnings}")
    }

    @Test
    fun `rgb entry matches the grayscale analysis`() {
        val gray = cleanPage()
        val rgb = ByteArray(gray.width * gray.height * 3)
        for (i in gray.pixels.indices) {
            val v = gray.pixels[i]
            rgb[i * 3] = v
            rgb[i * 3 + 1] = v
            rgb[i * 3 + 2] = v
        }
        val fromGray = OmrPageQualityAnalyzer.analyze(gray)
        val fromRgb = OmrPageQualityAnalyzer.analyzeRgb(rgb, gray.width, gray.height)
        assertEquals(fromGray.metrics, fromRgb.metrics)
        assertEquals(fromGray.warnings, fromRgb.warnings)
    }

    @Test
    fun `tiny page reports no staff without throwing`() {
        val quality = OmrPageQualityAnalyzer.analyze(whitePage(4, 4))
        assertTrue(PageQualityCode.NO_STAFF in codes(quality))
        assertTrue(quality.warnings.isNotEmpty())
    }
}
