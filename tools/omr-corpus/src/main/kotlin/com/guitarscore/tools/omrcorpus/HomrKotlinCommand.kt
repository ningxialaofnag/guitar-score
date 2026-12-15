package com.guitarscore.tools.omrcorpus

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.omr.homr.HomrPipeline
import com.guitarscore.core.omr.homr.HomrPipelineSessions
import com.guitarscore.core.omr.homr.HomrRecognitionResult
import com.guitarscore.core.omr.homr.HomrRgbImage
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO

/**
 * `omr-corpus homr-kotlin` —— 纯 Kotlin 的 homr 1.0.0 端上推理链（T-0507 P2）。
 *
 * 模型目录布局与 homr Python 安装包一致（不在仓库内）：
 *   <models>/segmentation/segnet_308-*.onnx
 *   <models>/transformer/encoder_pytorch_model_617-*.onnx
 *   <models>/transformer/decoder_pytorch_model_617-*.onnx
 *   <models>/staff_relations/staff_relations_pdmx2-*.onnx
 *   <models>/staff_relations/staff_pieces_h1-*.onnx
 *   <models>/number_recognition/numbers_v1.onnx
 */
internal fun homrKotlin(args: List<String>): Int {
    val page = option(args, "page")?.let { Paths.get(it) } ?: run { usage(); return 2 }
    val out = option(args, "out")?.let { Paths.get(it) } ?: run { usage(); return 2 }
    val models = option(args, "models")?.let { Paths.get(it) } ?: Paths.get(
        System.getenv("HOMR_MODELS_DIR")
            ?: File(System.getProperty("user.home"), ".cache/homr-venv/lib/python3.12/site-packages/homr").path,
    )
    val pageId = option(args, "id") ?: page.fileName.toString().substringBeforeLast('.')
    val title = option(args, "title") ?: ""
    val tsv = option(args, "tsv")?.let { Paths.get(it) }
    val library = option(args, "library")?.let { Paths.get(it) }
    val threads = option(args, "threads")?.toIntOrNull() ?: 0
    val dumpStaffs = option(args, "dump-staffs")?.let { Paths.get(it) }
    val dumpStages = option(args, "dump-stages")?.let { Paths.get(it) }
    val dumpStaffInfo = option(args, "dump-staff-info")?.let { Paths.get(it) }
    val dumpTokens = option(args, "dump-tokens")?.let { Paths.get(it) }
    val guitarOctave = args.contains("--guitar-8vb")

    val image: BufferedImage = Files.newInputStream(page).use { ImageIO.read(it) }
        ?: error("无法解码图片：$page")
    val width = image.width
    val height = image.height
    val rgb = ByteArray(width * height * 3)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val v = image.getRGB(x, y)
            val i = (y * width + x) * 3
            rgb[i] = ((v shr 16) and 0xFF).toByte()
            rgb[i + 1] = ((v shr 8) and 0xFF).toByte()
            rgb[i + 2] = (v and 0xFF).toByte()
        }
    }

    fun model(sub: String, prefix: String, suffix: String = ".onnx"): Path {
        val dir = models.resolve(sub)
        val found = if (Files.isDirectory(dir)) {
            Files.list(dir).use { s ->
                s.filter { it.fileName.toString().startsWith(prefix) && it.fileName.toString().endsWith(suffix) }
                    .sorted().findFirst().orElse(null)
            }
        } else null
        return found ?: error("找不到模型 $sub/${prefix}*$suffix（--models $models）")
    }

    val segnet = JvmHomrOnnxSession.open(model("segmentation", "segnet_308-"), threads)
    val encoder = JvmHomrOnnxSession.open(model("transformer", "encoder_pytorch_model_617-"), threads)
    val decoder = JvmHomrOnnxSession.open(model("transformer", "decoder_pytorch_model_617-"), threads)
    val relations = JvmHomrOnnxSession.open(model("staff_relations", "staff_relations_pdmx2-"), threads)
    val pieces = JvmHomrOnnxSession.open(model("staff_relations", "staff_pieces_h1-"), threads)
    val numbers = JvmHomrOnnxSession.open(model("number_recognition", "numbers_v1"), threads)
    try {
        val started = System.nanoTime()
        val result: HomrRecognitionResult = HomrPipeline(
            HomrPipelineSessions(segnet, encoder, decoder, relations, pieces, numbers),
            assumeGuitarOctaveClef = guitarOctave,
        ).recognizePage(
            HomrRgbImage(width, height, rgb), title = title,
            onPreparedStaff = if (dumpStaffs != null) { index, prepared ->
                Files.createDirectories(dumpStaffs)
                Files.write(dumpStaffs.resolve("staff_%02d.gray".format(index)), prepared.image.pixels)
            } else null,
            onStaffStage = if (dumpStages != null) { index, name, image ->
                Files.createDirectories(dumpStages)
                Files.write(dumpStages.resolve("s%02d_%s.gray".format(index, name)), image.pixels)
            } else null,
            onStaffsDetected = if (dumpStaffInfo != null) { staffsOut ->
                dumpStaffInfo.parent?.let { Files.createDirectories(it) }
                val sb = StringBuilder()
                sb.append("${staffsOut.size}\n")
                for (st in staffsOut) {
                    sb.append("${st.grid.size} ${st.grid[0].y.size} ${st.symbols.size} ${st.isGrandStaff} ${st.minX} ${st.maxX} ${st.minY} ${st.maxY} ${st.averageUnitSize}\n")
                    for (p in st.grid) sb.append("P ${p.x} ${p.y.joinToString(" ")} ${p.angle}\n")
                }
                Files.writeString(dumpStaffInfo, sb.toString())
            } else null,
        )
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        out.parent?.let { Files.createDirectories(it) }
        Files.writeString(out, result.musicXml)
        if (dumpTokens != null) {
            dumpTokens.parent?.let { Files.createDirectories(it) }
            val sb = StringBuilder()
            for ((vi, voice) in result.voices.withIndex()) {
                sb.append("VOICE $vi\n")
                for (sym in voice) {
                    sb.append("${sym.rhythm}\t${sym.pitch}\t${sym.lift}\t${sym.articulation}\t${sym.slur}\t${sym.position}\t${sym.coordinates?.first}\t${sym.coordinates?.second}\n")
                }
            }
            Files.writeString(dumpTokens, sb.toString())
        }
        val noteCount = result.voices.sumOf { v -> v.count { it.rhythm.startsWith("note") } }
        if (tsv != null) {
            val score = MusicXmlScoreParser().parse(result.musicXml.toByteArray(), ScoreFormat.MUSICXML)
            tsv.parent?.let { Files.createDirectories(it) }
            Files.writeString(tsv, omrTsv(pageId, score, elapsedMs))
        }
        if (library != null) {
            val score = MusicXmlScoreParser().parse(result.musicXml.toByteArray(), ScoreFormat.MUSICXML)
            Files.createDirectories(library)
            val target = library.resolve("${score.score_id}.musicxml")
            Files.writeString(target, result.musicXml)
            println("library: ${score.score_id} → $target")
        }
        println(
            "homr-kotlin: $pageId ${width}x$height ${elapsedMs} ms staffs=${result.staffCount} " +
                "systems=${result.systemStaffCounts} voices=${result.voices.size} notes=$noteCount → $out",
        )
        return 0
    } finally {
        listOf(segnet, encoder, decoder, relations, pieces, numbers).forEach { runCatching { it.close() } }
    }
}
