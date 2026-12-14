package com.guitarscore.core.omr.homr

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * P2 M2 parity of HomrAutocrop against homr 1.0.0 autocrop_with_offset.
 * Fixtures are synthetic RGB pages (full page, paper on desk, rotated paper with
 * shadow) generated with the homr venv on 2026-12-15; no score content is included.
 */
class HomrAutocropParityTest {
    private fun load(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/homr/preprocess/$name.gz")) {
            "missing fixture $name.gz"
        }.use { GZIPInputStream(it).readBytes() }

    private data class Meta(val width: Int, val height: Int, val left: Int, val top: Int, val outW: Int, val outH: Int)

    private fun meta(name: String): Meta {
        val parts = String(load(name), Charsets.UTF_8).trim().split(Regex("\\s+")).map { it.toInt() }
        return Meta(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5])
    }

    private fun runFixture(name: String, tolerance: Int) {
        val m = meta("ac_${name}_meta.txt")
        val input = HomrRgbImage(m.width, m.height, load("ac_${name}_in.rgb"))
        val expected = load("ac_${name}_out.rgb")
        val result = HomrAutocrop.autocropWithOffset(input)
        assertEquals(m.left, result.left, "$name left offset")
        assertEquals(m.top, result.top, "$name top offset")
        assertEquals(m.outW, result.image.width, "$name width")
        assertEquals(m.outH, result.image.height, "$name height")
        assertEquals(expected.size, result.image.rgb.size, "$name byte count")
        var maxDiff = 0
        var differing = 0
        var first = -1
        for (i in expected.indices) {
            val d = kotlin.math.abs(
                (expected[i].toInt() and 0xFF) - (result.image.rgb[i].toInt() and 0xFF),
            )
            if (d != 0) {
                differing++
                if (first < 0) first = i
                if (d > maxDiff) maxDiff = d
            }
        }
        val detail = "$name differing=$differing/${expected.size} maxDiff=$maxDiff first=$first"
        assertEquals(true, maxDiff <= tolerance, "$detail (tolerance=$tolerance)")
        if (tolerance == 0) assertEquals(0, differing, detail)
    }

    @Test
    fun fullPageIsUnchanged() = runFixture("full", 0)

    @Test
    fun axisAlignedPaperOnDeskMatchesHomr() = runFixture("rect", 0)

    @Test
    fun rotatedPaperWithShadowMatchesHomr() = runFixture("rot", 0)
}
