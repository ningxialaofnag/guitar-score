package com.guitarscore.core.omr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OmrDeskewerTest {

    /** 白底 320×220，画 5 条从 x=20 到 x=300 的水平谱线（每条 2 像素厚）。 */
    private fun uprightStaff(): GrayImage {
        val width = 320
        val height = 220
        val px = ByteArray(width * height) { 255.toByte() }
        for (line in 0 until 5) {
            val y0 = 40 + line * 10
            for (y in y0 until y0 + 2) {
                for (x in 20 until 300) {
                    px[y * width + x] = 0
                }
            }
        }
        return GrayImage(width, height, px)
    }

    private fun blank(width: Int = 200, height: Int = 200): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { 255.toByte() })

    @Test
    fun estimatesZeroSkewOnStraightStaff() {
        val estimate = OmrDeskewer().estimate(uprightStaff())
        assertTrue(estimate.reliable)
        assertTrue(estimate.darkPixels >= 500)
        assertTrue(abs(estimate.angleDegrees) <= 0.1, "直线应估计为 0°，实际 ${estimate.angleDegrees}")
    }

    @Test
    fun estimatesKnownSkewWithinFineTolerance() {
        val deskewer = OmrDeskewer()
        for (skew in listOf(2.0, -1.5, 3.25)) {
            val rotated = GrayImageRotator.rotate(uprightStaff(), skew)
            val estimate = deskewer.estimate(rotated)
            assertTrue(estimate.reliable, "skew=$skew 应有足够暗像素")
            assertTrue(
                abs(estimate.angleDegrees - skew) <= 0.25,
                "skew=$skew 估计 ${estimate.angleDegrees}",
            )
        }
    }

    @Test
    fun deskewStraightensRotatedPageAndKeepsGeometry() {
        val deskewer = OmrDeskewer()
        val rotated = GrayImageRotator.rotate(uprightStaff(), 2.5)
        val result = deskewer.deskew(rotated)

        assertTrue(result.applied)
        assertTrue(abs(result.estimate.angleDegrees - 2.5) <= 0.25)
        assertEquals(rotated.width, result.image.width)
        assertEquals(rotated.height, result.image.height)
        assertEquals(255, result.image.luminance(0, 0), "越界填白")

        val residual = deskewer.estimate(result.image)
        assertTrue(residual.reliable)
        assertTrue(abs(residual.angleDegrees) <= 0.35, "校正后残余倾斜 ${residual.angleDegrees}")
    }

    @Test
    fun straightPageIsReturnedWithoutResampling() {
        val image = uprightStaff()
        val result = OmrDeskewer().deskew(image)
        assertFalse(result.applied)
        assertSame(image, result.image)
        assertEquals(0.0, result.estimate.angleDegrees)
    }

    @Test
    fun blankAndTinyPagesAreUnreliableAndUnchanged() {
        val deskewer = OmrDeskewer()
        val white = blank()
        val result = deskewer.deskew(white)
        assertFalse(result.applied)
        assertSame(white, result.image)
        assertEquals(0.0, result.estimate.angleDegrees)
        assertFalse(result.estimate.reliable)
        assertEquals(0, result.estimate.darkPixels)

        val tiny = GrayImage(1, 1, ByteArray(1) { 0 })
        val tinyResult = deskewer.estimate(tiny)
        assertEquals(0.0, tinyResult.angleDegrees)
        assertFalse(tinyResult.reliable)
        assertFalse(deskewer.estimate(GrayImage(0, 0, ByteArray(0))).reliable)
    }

    @Test
    fun rejectsInvalidConfiguration() {
        assertFailsWith<IllegalArgumentException> { OmrDeskewer(maxAngleDegrees = 0.0) }
        assertFailsWith<IllegalArgumentException> { OmrDeskewer(coarseStepDegrees = -0.5) }
        assertFailsWith<IllegalArgumentException> { OmrDeskewer(fineStepDegrees = 0.0) }
        assertFailsWith<IllegalArgumentException> { OmrDeskewer(coarseStepDegrees = 0.1, fineStepDegrees = 0.2) }
        assertFailsWith<IllegalArgumentException> { OmrDeskewer(minDarkPixels = 0) }
        assertFailsWith<IllegalArgumentException> { OmrDeskewer(minCorrectionDegrees = -0.1) }
    }

    @Test
    fun rotatorMovesPointClockwiseAndKeepsWhitePageWhite() {
        // 21×21 白底，中心 (10,10) 右侧 (15,10) 一个黑点；顺时针转 90° 应落到下方 (10,15)。
        val px = ByteArray(21 * 21) { 255.toByte() }
        px[10 * 21 + 15] = 0
        val image = GrayImage(21, 21, px)
        val rotated = GrayImageRotator.rotate(image, 90.0)
        assertEquals(21, rotated.width)
        assertEquals(21, rotated.height)
        assertTrue(rotated.luminance(10, 15) < 40, "点应顺时针转到 (10,15)，实际 ${rotated.luminance(10, 15)}")
        assertTrue(rotated.luminance(15, 10) > 200, "原位置应恢复白色")

        val white = GrayImageRotator.rotate(blank(), 12.0)
        assertTrue((0 until white.pixels.size).all { (white.pixels[it].toInt() and 0xFF) == 255 }, "全白页旋转后仍全白")
    }
}
