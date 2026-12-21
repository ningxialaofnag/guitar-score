package com.guitarscore.tools.omrcorpus

import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.homr.HomrAutocrop
import com.guitarscore.core.omr.homr.HomrClahe
import com.guitarscore.core.omr.homr.HomrGrayscale
import com.guitarscore.core.omr.homr.HomrResize
import com.guitarscore.core.omr.homr.HomrRgbImage
import com.guitarscore.core.omr.homr.HomrSegnet
import com.guitarscore.core.omr.homr.HomrPipeline
import com.guitarscore.core.omr.homr.HomrPipelineSessions
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import java.util.zip.GZIPInputStream
import kotlin.test.Test

/**
 * R207 diagnostic only: compare the Kotlin preprocess chain on the exact ten PDF pages
 * against references produced by the unmodified official homr 1.0.0 Python functions.
 * Skips when references are absent. This is not an accuracy acceptance test.
 */
class R207HomrParityDiagTest {
    private fun readInts(file: File): List<Int> =
        file.readText().trim().split(Regex("\\s+")).map { it.toInt() }

    private fun modelsDir(): File? {
        val base = System.getenv("HOMR_MODELS_DIR") ?: return null
        return File(base).takeIf { it.isDirectory }
    }

    private fun maskBits(masks: com.guitarscore.core.omr.homr.HomrSegnetMasks, index: Int): Int =
        (masks.staff.pixels[index].toInt() and 0xFF) or
            ((masks.symbols.pixels[index].toInt() and 0xFF) shl 1) or
            ((masks.stemsRests.pixels[index].toInt() and 0xFF) shl 2) or
            ((masks.notehead.pixels[index].toInt() and 0xFF) shl 3) or
            ((masks.clefsKeys.pixels[index].toInt() and 0xFF) shl 4)

    @Test
    fun compareTenPagesWithOfficialPythonReferences() {
        val root = System.getenv("R207_PIPELINE_REF_ROOT")?.let { File(it) } ?: return
        if (!root.isDirectory) return
        val models = modelsDir() ?: return
        val segnetFile = File(models, "segmentation").listFiles()?.firstOrNull {
            it.name.startsWith("segnet_308-") && it.name.endsWith(".onnx") && !it.name.endsWith("_fp16.onnx")
        } ?: return
        val session = JvmHomrOnnxSession.open(segnetFile.toPath(), intraOpThreads = 4)
        try {
            for (i in 1..10) {
                val dir = File(root, "p%02d".format(i))
                val (inW, inH) = readInts(File(dir, "meta.txt"))
                val input = HomrRgbImage(inW, inH, File(dir, "input.rgb").readBytes())
                val (expLeft, expTop) = readInts(File(dir, "offset.txt"))
                val crop = HomrAutocrop.autocropWithOffset(input)
                val cropExpected = File(dir, "after_autocrop.rgb").readBytes()
                val cropDiff = if (crop.image.rgb.size == cropExpected.size) {
                    crop.image.rgb.indices.count { crop.image.rgb[it] != cropExpected[it] }
                } else -1

                val resized = HomrResize.resizeToTargetWidth(crop.image)
                val resizeExpected = File(dir, "after_resize.rgb").readBytes()
                val resizeDiff = if (resized.rgb.size == resizeExpected.size) {
                    resized.rgb.indices.count { resized.rgb[it] != resizeExpected[it] }
                } else -1

                val grayExpected = File(dir, "after_clahe.gray").readBytes()
                val gray = HomrClahe.apply(HomrGrayscale.fromRgb(resized))
                System.getenv("R207_PARITY_OUT")?.let { outRoot ->
                    val out = File(outRoot)
                    out.mkdirs()
                    File(out, "p%02d.kotlin_clahe.gray".format(i)).writeBytes(gray.pixels)
                }
                var claheDiff = 0
                var claheMax = 0
                for (j in grayExpected.indices) {
                    val d = kotlin.math.abs((grayExpected[j].toInt() and 0xFF) - (gray.pixels[j].toInt() and 0xFF))
                    if (d != 0) claheDiff++
                    if (d > claheMax) claheMax = d
                }

                val expectedBits = GZIPInputStream(ByteArrayInputStream(File(dir, "segnet_bits.bin.gz").readBytes()))
                    .use { it.readBytes() }
                val masks = HomrSegnet(session).run(gray)
                var maskDiff = 0
                var maskDiffCounts = IntArray(32)
                var firstMaskIndex = -1
                for (j in 0 until resized.width * resized.height) {
                    val actual = maskBits(masks, j)
                    val expected = expectedBits[j].toInt() and 0xFF
                    if (actual != expected) {
                        maskDiff++
                        if (firstMaskIndex < 0) firstMaskIndex = j
                        maskDiffCounts[actual xor expected]++
                    }
                }
                println("R207_PARITY p%02d input=%dx%d cropOffset=%d,%d cropDiff=%d resize=%dx%d resizeDiff=%d claheDiff=%d/%d max=%d maskDiff=%d/%d firstMask=%d xorCounts=%s".format(
                    i, inW, inH, crop.left, crop.top, cropDiff, resized.width, resized.height, resizeDiff,
                    claheDiff, grayExpected.size, claheMax, maskDiff, resized.width * resized.height,
                    firstMaskIndex, maskDiffCounts.withIndex().filter { it.value != 0 }.associate { it.index to it.value.toString() },
                ))
                check(crop.left == expLeft && crop.top == expTop) { "p%02d crop offset mismatch".format(i) }
            }
        } finally {
            session.close()
        }
    }

    /** Dump autoRepairs and the pre-repair XML for the original-switch + guitar diagnostic. */
    @Test
    fun dumpAutoRepairResults() {
        val outDir = System.getenv("R207_AUTOREPAIR_OUT")?.let { File(it) } ?: return
        outDir.mkdirs()
        val models = modelsDir() ?: return
        fun model(sub: String, prefix: String): java.nio.file.Path =
            File(models, sub).listFiles()!!.first { it.name.startsWith(prefix) && it.name.endsWith(".onnx") && !it.name.endsWith("_fp16.onnx") }.toPath()
        val segnet = JvmHomrOnnxSession.open(model("segmentation", "segnet_308-"), 4)
        val encoder = JvmHomrOnnxSession.open(model("transformer", "encoder_pytorch_model_617-"), 4)
        val decoder = JvmHomrOnnxSession.open(model("transformer", "decoder_pytorch_model_617-"), 4)
        val relations = JvmHomrOnnxSession.open(model("staff_relations", "staff_relations_pdmx2-"), 4)
        val pieces = JvmHomrOnnxSession.open(model("staff_relations", "staff_pieces_h1-"), 4)
        val numbers = JvmHomrOnnxSession.open(model("number_recognition", "numbers_v1"), 4)
        try {
            val pipeline = HomrPipeline(
                HomrPipelineSessions(segnet, encoder, decoder, relations, pieces, numbers),
                skipTabSystems = false,
                assumeGuitarOctaveClef = true,
                keepDuplicatePitchNotes = false,
            )
            for (i in 1..10) {
                val file = File("/tmp/gs-quality/sueno/pages/p%02d.png".format(i))
                val image = ImageIO.read(file)
                val rgb = ByteArray(image.width * image.height * 3)
                val raster = image.raster
                for (y in 0 until image.height) for (x in 0 until image.width) {
                    val v = raster.getSample(x, y, 0) and 0xFF
                    val j = (y * image.width + x) * 3
                    rgb[j] = v.toByte(); rgb[j + 1] = v.toByte(); rgb[j + 2] = v.toByte()
                }
                val result = pipeline.recognizePage(HomrRgbImage(image.width, image.height, rgb))
                Files.writeString(File(outDir, "p%02d.final.musicxml".format(i)).toPath(), result.musicXml)
                result.musicXmlBeforeAutoRepair?.let {
                    Files.writeString(File(outDir, "p%02d.before.musicxml".format(i)).toPath(), it)
                }
                println("R207_AUTOREPAIR p%02d count=%d before=%s items=%s".format(
                    i, result.autoRepairs.size, result.musicXmlBeforeAutoRepair != null,
                    result.autoRepairs.joinToString(" | ") { "${it.kind}:m${it.measureIndex + 1}:v${it.voice}:n${it.noteCount}" },
                ))
            }
        } finally {
            listOf(segnet, encoder, decoder, relations, pieces, numbers).forEach { runCatching { it.close() } }
        }
    }
}
