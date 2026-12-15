package com.guitarscore.tools.omrcorpus

import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.homr.HomrAutocrop
import com.guitarscore.core.omr.homr.HomrClahe
import com.guitarscore.core.omr.homr.HomrGrayscale
import com.guitarscore.core.omr.homr.HomrResize
import com.guitarscore.core.omr.homr.HomrRgbImage
import com.guitarscore.core.omr.homr.HomrSegnet
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Optional end-to-end parity for the M2 preprocessing chain on one page:
 * autocrop -> resize -> BGR2GRAY+CLAHE -> segnet. The reference directory is
 * generated with the homr venv (see docs/handoff/omr-homr-p2.md) and passed via
 * HOMR_PIPELINE_REF. Skipped when the variable or models are absent, so no
 * author-supplied page image has to be committed.
 */
class HomrPipelineParityTest {
    private fun homrPackageDir(): File? {
        val base = System.getenv("HOMR_MODELS_DIR")
            ?: File(System.getProperty("user.home"), ".cache/homr-venv/lib/python3.12/site-packages/homr").path
        return File(base).takeIf { it.isDirectory }
    }

    private fun readInts(file: File): List<Int> =
        file.readText().trim().split(Regex("\\s+")).map { it.toInt() }

    @Test
    fun fullPreprocessChainMatchesHomrReference() {
        val dir = System.getenv("HOMR_PIPELINE_REF")?.let { File(it) }
            ?: File("/tmp/homr-pipeline-ref").takeIf { it.isDirectory }
            ?: return
        if (!dir.isDirectory) return
        val models = homrPackageDir() ?: return
        val segnetFile = File(models, "segmentation").listFiles()?.firstOrNull {
            it.name.startsWith("segnet_308-") && it.name.endsWith(".onnx") && !it.name.endsWith("_fp16.onnx")
        } ?: return

        val (inW, inH) = readInts(File(dir, "meta.txt"))
        val input = HomrRgbImage(inW, inH, File(dir, "input.rgb").readBytes())
        val (expLeft, expTop) = readInts(File(dir, "offset.txt"))
        val cropExp = File(dir, "after_autocrop.rgb").readBytes()
        val crop = HomrAutocrop.autocropWithOffset(input)
        assertEquals(expLeft, crop.left)
        assertEquals(expTop, crop.top)
        assertEquals(cropExp.size, crop.image.rgb.size)
        assertTrue(cropExp.contentEquals(crop.image.rgb), "autocrop pixels differ from homr")

        val (resW, resH) = readInts(File(dir, "resize_meta.txt"))
        val resized = HomrResize.resizeToTargetWidth(crop.image)
        assertEquals(resW, resized.width)
        assertEquals(resH, resized.height)
        val resizeExp = File(dir, "after_resize.rgb").readBytes()
        assertTrue(resizeExp.contentEquals(resized.rgb), "resize pixels differ from Pillow")

        val grayExp = File(dir, "after_clahe.gray").readBytes()
        val gray = HomrClahe.apply(HomrGrayscale.fromRgb(resized))
        assertEquals(grayExp.size, gray.pixels.size)
        var maxDiff = 0
        var differing = 0
        for (i in grayExp.indices) {
            val d = kotlin.math.abs((grayExp[i].toInt() and 0xFF) - (gray.pixels[i].toInt() and 0xFF))
            if (d != 0) differing++
            if (d > maxDiff) maxDiff = d
        }
        assertTrue(
            maxDiff <= 1 && differing <= grayExp.size / 1000,
            "CLAHE differs: differing=$differing/${grayExp.size} maxDiff=$maxDiff",
        )

        val expBits = GZIPInputStream(ByteArrayInputStream(File(dir, "segnet_bits.bin.gz").readBytes()))
            .use { it.readBytes() }
        val session = JvmHomrOnnxSession.open(segnetFile.toPath(), intraOpThreads = 2)
        try {
            val masks = HomrSegnet(session).run(gray)
            var mismatches = 0
            var first = -1
            for (i in 0 until resW * resH) {
                val actual = (masks.staff.pixels[i].toInt() and 0xFF) or
                    ((masks.symbols.pixels[i].toInt() and 0xFF) shl 1) or
                    ((masks.stemsRests.pixels[i].toInt() and 0xFF) shl 2) or
                    ((masks.notehead.pixels[i].toInt() and 0xFF) shl 3) or
                    ((masks.clefsKeys.pixels[i].toInt() and 0xFF) shl 4)
                if (actual != (expBits[i].toInt() and 0xFF)) {
                    mismatches++
                    if (first < 0) first = i
                }
            }
            assertEquals(0, mismatches, "segnet mask bits differ on $mismatches pixels (first $first)")
        } finally {
            session.close()
        }
    }
}
