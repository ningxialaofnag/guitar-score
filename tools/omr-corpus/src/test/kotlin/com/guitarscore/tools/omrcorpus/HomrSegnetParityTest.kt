package com.guitarscore.tools.omrcorpus

import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.homr.HomrSegnet
import com.guitarscore.core.omr.homr.HomrSegnetMasks
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * P2 M2 parity of HomrSegnet against homr 1.0.0 inference_segnet on a synthetic
 * 480x360 page (2x2 tiles with overlap). Reference masks were generated with the
 * homr venv (CPU, step=320, win=320) on 2026-12-15. Requires the homr models, not in git.
 */
class HomrSegnetParityTest {
    private fun homrPackageDir(): File? {
        val base = System.getenv("HOMR_MODELS_DIR")
            ?: File(System.getProperty("user.home"), ".cache/homr-venv/lib/python3.12/site-packages/homr").path
        return File(base).takeIf { it.isDirectory }
    }

    private fun resource(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/homr/$name")) { "missing fixture $name" }
            .use { it.readBytes() }

    private fun gunzip(name: String): ByteArray =
        GZIPInputStream(ByteArrayInputStream(resource(name))).use { it.readBytes() }

    @Test
    fun segnetMasksMatchHomrReference() {
        val dir = homrPackageDir() ?: return
        val segnetFile = File(dir, "segmentation").listFiles()?.firstOrNull {
            it.name.startsWith("segnet_308-") && it.name.endsWith(".onnx") && !it.name.endsWith("_fp16.onnx")
        } ?: return
        val width = 480
        val height = 360
        val input = gunzip("segnet_480x360.gray.gz")
        assertEquals(width * height, input.size)
        val bits = gunzip("segnet_480x360_bits.bin.gz")
        assertEquals(8 + width * height, bits.size)
        // Header is little-endian int32 width, height.
        val headerWidth = (bits[0].toInt() and 0xFF) or ((bits[1].toInt() and 0xFF) shl 8) or
            ((bits[2].toInt() and 0xFF) shl 16) or ((bits[3].toInt() and 0xFF) shl 24)
        val headerHeight = (bits[4].toInt() and 0xFF) or ((bits[5].toInt() and 0xFF) shl 8) or
            ((bits[6].toInt() and 0xFF) shl 16) or ((bits[7].toInt() and 0xFF) shl 24)
        assertEquals(width, headerWidth)
        assertEquals(height, headerHeight)

        val session = JvmHomrOnnxSession.open(segnetFile.toPath(), intraOpThreads = 2)
        try {
            val segnet = HomrSegnet(session, batchSize = 8, stepSize = 320, winSize = 320)
            val masks = segnet.run(GrayImage(width, height, input))
            var mismatches = 0
            var first = -1
            for (i in 0 until width * height) {
                val actual = maskBits(masks, i)
                val expected = bits[8 + i].toInt() and 0xFF
                if (actual != expected) {
                    mismatches++
                    if (first < 0) first = i
                }
            }
            assertEquals(
                0,
                mismatches,
                "segnet mask bits differ on $mismatches/${width * height} pixels" +
                    if (first >= 0) " (first index $first: actual=${maskBits(masks, first)} expected=${bits[8 + first].toInt() and 0xFF})" else "",
            )
        } finally {
            session.close()
        }
    }

    private fun maskBits(masks: HomrSegnetMasks, index: Int): Int =
        (masks.staff.pixels[index].toInt() and 0xFF) or
            ((masks.symbols.pixels[index].toInt() and 0xFF) shl 1) or
            ((masks.stemsRests.pixels[index].toInt() and 0xFF) shl 2) or
            ((masks.notehead.pixels[index].toInt() and 0xFF) shl 3) or
            ((masks.clefsKeys.pixels[index].toInt() and 0xFF) shl 4)
}
