package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * P2 M2 parity of the Kotlin preprocessing port against references generated with
 * homr's pinned dependencies (Pillow 13.0.0 resize, OpenCV 4.x CLAHE) on
 * 2026-12-15. Fixtures are synthetic images, so they carry no score content.
 */
class HomrPreprocessParityTest {
    private fun resource(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/homr/preprocess/$name")) {
            "missing fixture $name"
        }.use { it.readBytes() }

    private fun gray(name: String, width: Int, height: Int): GrayImage =
        GrayImage(width, height, resource(name))

    private fun describeDiff(actual: ByteArray, expected: ByteArray): String {
        var maxDiff = 0
        var differing = 0
        var first = -1
        for (i in actual.indices) {
            val a = actual[i].toInt() and 0xFF
            val e = expected[i].toInt() and 0xFF
            if (a != e) {
                differing++
                if (first < 0) first = i
                maxDiff = maxOf(maxDiff, kotlin.math.abs(a - e))
            }
        }
        return "differing=$differing/${actual.size} maxDiff=$maxDiff first=$first" +
            if (first >= 0) " actual=${actual[first].toInt() and 0xFF} expected=${expected[first].toInt() and 0xFF}" else ""
    }

    @Test
    fun targetSizeMatchesPythonBankersRounding() {
        assertEquals(HomrImageSize(1920, 2304), HomrResize.targetSize(2500, 3000))
        assertEquals(HomrImageSize(1920, 1080), HomrResize.targetSize(1920, 1080))
        // 3 * 1920 / 8 = 720 exact; 5 * 1920 / 8 = 1200 exact.
        assertEquals(HomrImageSize(1920, 720), HomrResize.targetSize(8, 3))
        // 1920 * 7 / 16 = 840; a .5 tie: 3 * 1920 / 12 no tie, use width 128 -> factor 15,
        // height 1 -> 15. Test a genuine half: height * 1920 / width == n + 0.5.
        // width=128, height=11 -> 165.0; width=128, height=1 -> 15.0. Try width=3840
        // not applicable (target width fixed 1920): 1920/3840 = 0.5, height=3 -> 1.5 -> 2 (even).
        assertEquals(HomrImageSize(1920, 2), HomrResize.targetSize(3840, 3))
        // height=5 -> 2.5 -> 2 (round half to even)
        assertEquals(HomrImageSize(1920, 2), HomrResize.targetSize(3840, 5))
    }

    @Test
    fun bicubicUpscaleMatchesPillow() {
        val input = gray("resize_up_in.gray", 47, 31)
        val expected = resource("resize_up_out.gray")
        val actual = HomrResize.resizeBicubic(input, 64, 42)
        assertEquals(64, actual.width)
        assertEquals(42, actual.height)
        assertEquals(0, compare(actual.pixels, expected), describeDiff(actual.pixels, expected))
    }

    @Test
    fun bicubicDownscaleMatchesPillow() {
        val input = gray("resize_down_in.gray", 97, 61)
        val expected = resource("resize_down_out.gray")
        val actual = HomrResize.resizeBicubic(input, 64, 42)
        assertEquals(0, compare(actual.pixels, expected), describeDiff(actual.pixels, expected))
    }

    @Test
    fun grayscaleMatchesOpenCv() {
        for (name in listOf("rgbup", "rgbdown")) {
            val input = HomrRgbImage(if (name == "rgbup") 47 else 97, if (name == "rgbup") 31 else 61, resource("${name}_in.rgb"))
            val expected = resource("${name}_gray.gray")
            val actual = HomrGrayscale.fromRgb(input)
            assertEquals(0, compare(actual.pixels, expected), "$name: " + describeDiff(actual.pixels, expected))
        }
    }

    @Test
    fun rgbBicubicMatchesPillow() {
        for ((name, w, h) in listOf(Triple("rgbup", 47, 31), Triple("rgbdown", 97, 61))) {
            val input = HomrRgbImage(w, h, resource("${name}_in.rgb"))
            val expected = resource("${name}_out.rgb")
            val actual = HomrResize.resizeBicubic(input, 64, 42)
            assertEquals(0, compare(actual.rgb, expected), "$name: " + describeDiff(actual.rgb, expected))
        }
    }

    @Test
    fun claheMatchesOpenCv() {
        val input = gray("clahe_in.gray", 196, 137)
        val expected = resource("clahe_out.gray")
        val actual = HomrClahe.apply(input)
        assertEquals(196, actual.width)
        assertEquals(137, actual.height)
        // OpenCV's compiled interpolation can differ from JVM float arithmetic by one
        // level at exact .5 ties (19/26852 pixels here); no larger deviation is allowed.
        val differing = compare(actual.pixels, expected)
        assertTrue(
            differing <= expected.size / 1000,
            "CLAHE differs on too many pixels: " + describeDiff(actual.pixels, expected),
        )
        var maxDiff = 0
        for (i in actual.pixels.indices) {
            maxDiff = maxOf(
                maxDiff,
                kotlin.math.abs((actual.pixels[i].toInt() and 0xFF) - (expected[i].toInt() and 0xFF)),
            )
        }
        assertEquals(1, maxDiff, "CLAHE maxDiff must be <= 1: " + describeDiff(actual.pixels, expected))
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        if (a.size != b.size) return 1
        return a.indices.count { a[it] != b[it] }
    }
}
