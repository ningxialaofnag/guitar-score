package com.guitarscore.tools.omrcorpus

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.omr.homr.HomrAutoRepairOptions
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
 * R207 第四步：`homr-kotlin` 的识别开关。`--homr-reference` 是显式的纯原版等价配置，
 * 会把吉他八度、TAB 版面预筛、重复音保留、谱号八度归一、autoRepair 全部关掉（其余开关
 * 忽略）；不带它时保持 App 现有默认（可用 `--no-autorepair` / `--no-normalize-clef-octaves`
 * 逐项单变量对照）。
 */
internal data class HomrCliRecognition(
    val homrReference: Boolean,
    val skipTabSystems: Boolean,
    val skipUnknownSystems: Boolean,
    val assumeGuitarOctaveClef: Boolean,
    val keepDuplicatePitchNotes: Boolean,
    val normalizeClefOctaves: Boolean,
    val autoRepair: Boolean,
)

internal fun homrCliRecognition(args: List<String>): HomrCliRecognition {
    if (args.contains("--homr-reference")) {
        return HomrCliRecognition(
            homrReference = true,
            skipTabSystems = false,
            skipUnknownSystems = false,
            assumeGuitarOctaveClef = false,
            keepDuplicatePitchNotes = false,
            normalizeClefOctaves = false,
            autoRepair = false,
        )
    }
    return HomrCliRecognition(
        homrReference = false,
        skipTabSystems = args.contains("--skip-tab-systems"),
        skipUnknownSystems = args.contains("--skip-unknown-systems"),
        assumeGuitarOctaveClef = args.contains("--guitar-8vb"),
        keepDuplicatePitchNotes = !args.contains("--drop-duplicate-pitches"),
        normalizeClefOctaves = !args.contains("--no-normalize-clef-octaves"),
        autoRepair = !args.contains("--no-autorepair"),
    )
}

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
    val dumpStaffTokens = option(args, "dump-staff-tokens")?.let { Paths.get(it) }
    val dumpFingerings = option(args, "dump-fingerings")?.let { Paths.get(it) }
    val recognition = homrCliRecognition(args)

    val image: BufferedImage = Files.newInputStream(page).use { ImageIO.read(it) }
        ?: error("无法解码图片：$page")
    val width = image.width
    val height = image.height
    val rgb = ByteArray(width * height * 3)
    // 灰度 PNG 直接取栅格值再复制到 R=G=B：ImageIO 的 getRGB 会把灰度当线性色彩空间
    // 转 sRGB，笔画对比度被改（pima 抽样实测同一页候选从 15 掉到 10）。App 端解码
    // 灰度页得到的也是 R=G=B 的原始采样，CLI 要与 App 同口径。
    if (image.type == BufferedImage.TYPE_BYTE_GRAY) {
        val raster = image.raster
        for (y in 0 until height) {
            for (x in 0 until width) {
                val gray = raster.getSample(x, y, 0) and 0xFF
                val i = (y * width + x) * 3
                rgb[i] = gray.toByte()
                rgb[i + 1] = gray.toByte()
                rgb[i + 2] = gray.toByte()
            }
        }
    } else {
        for (y in 0 until height) {
            for (x in 0 until width) {
                val v = image.getRGB(x, y)
                val i = (y * width + x) * 3
                rgb[i] = ((v shr 16) and 0xFF).toByte()
                rgb[i + 1] = ((v shr 8) and 0xFF).toByte()
                rgb[i + 2] = (v and 0xFF).toByte()
            }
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
        val pipelineSessions = HomrPipelineSessions(segnet, encoder, decoder, relations, pieces, numbers)
        val pipeline = if (recognition.homrReference) {
            HomrPipeline.officialReference(pipelineSessions)
        } else {
            HomrPipeline(
                pipelineSessions,
                skipTabSystems = recognition.skipTabSystems,
                skipUnknownSystems = recognition.skipUnknownSystems,
                assumeGuitarOctaveClef = recognition.assumeGuitarOctaveClef,
                keepDuplicatePitchNotes = recognition.keepDuplicatePitchNotes,
                normalizeClefOctaves = recognition.normalizeClefOctaves,
                autoRepair = if (recognition.autoRepair) {
                    HomrAutoRepairOptions()
                } else {
                    HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false)
                },
            )
        }
        println(
            "homr-profile: reference=${recognition.homrReference} skipTab=${recognition.skipTabSystems} " +
                "guitar8vb=${recognition.assumeGuitarOctaveClef} keepDuplicatePitches=${recognition.keepDuplicatePitchNotes} " +
                "normalizeClefOctaves=${recognition.normalizeClefOctaves} autoRepair=${recognition.autoRepair}",
        )
        val result: HomrRecognitionResult = pipeline.recognizePage(
            HomrRgbImage(width, height, rgb), title = title,
            onPreparedStaff = if (dumpStaffs != null) { index, prepared ->
                Files.createDirectories(dumpStaffs)
                Files.write(dumpStaffs.resolve("staff_%02d.gray".format(index)), prepared.image.pixels)
            } else null,
            onStaffStage = if (dumpStages != null) { index, name, image ->
                Files.createDirectories(dumpStages)
                Files.write(dumpStages.resolve("s%02d_%s.gray".format(index, name)), image.pixels)
                Files.writeString(
                    dumpStages.resolve("s%02d_%s.meta".format(index, name)),
                    "${image.width} ${image.height}\n",
                )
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
            onParsedStaff = if (dumpStaffTokens != null) { index, symbols ->
                Files.createDirectories(dumpStaffTokens)
                val sb = StringBuilder()
                for (sym in symbols) {
                    sb.append(
                        "${sym.rhythm}\t${sym.pitch}\t${sym.lift}\t${sym.articulation}\t${sym.slur}\t${sym.position}\n",
                    )
                }
                Files.writeString(dumpStaffTokens.resolve("s%02d.tsv".format(index)), sb.toString())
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
                    // 第 31 批：加原图坐标（imageCoordinates）与生成 note_id，排查指法挂接落点；
                    // 前 8 列保持原样（staff 空间坐标），旧测试/脚本不用改。
                    // 第 35 批：末尾再加检测符头中心（noteheadCenter，原图坐标），用于排查指法挂接。
                    val noteId = result.generatedNotes.firstOrNull { it.symbol === sym }?.noteId ?: ""
                    sb.append(
                        "${sym.rhythm}\t${sym.pitch}\t${sym.lift}\t${sym.articulation}\t${sym.slur}" +
                            "\t${sym.position}\t${sym.coordinates?.first}\t${sym.coordinates?.second}" +
                            "\t${sym.imageCoordinates?.first}\t${sym.imageCoordinates?.second}\t$noteId" +
                            "\t${sym.noteheadCenter?.first ?: ""}\t${sym.noteheadCenter?.second ?: ""}\n",
                    )
                }
            }
            Files.writeString(dumpTokens, sb.toString())
        }
        if (dumpFingerings != null) {
            dumpFingerings.parent?.let { Files.createDirectories(it) }
            val sb = StringBuilder("kind\tsource\tvalue\tcx\tcy\tconfidence\tvoice\ttoken\tnote_id\n")
            for (f in result.fingerings) {
                sb.append("L\tcandidate\t${f.finger}\t${f.centerX}\t${f.centerY}\t${f.confidence}\t\t\t\n")
            }
            for (m in result.fingeringMatches) {
                sb.append("L\tmatch\t${m.finger}\t${m.centerX}\t${m.centerY}\t${m.confidence}\t${m.voiceIndex}\t${m.tokenIndex}\t${m.noteId ?: ""}\n")
            }
            for (s in result.circledStringNumbers) {
                sb.append("S\tcandidate\t${s.stringNumber}\t${s.centerX}\t${s.centerY}\t${s.confidence}\t\t\t\n")
            }
            for (m in result.stringNumberMatches) {
                sb.append("S\tmatch\t${m.stringNumber}\t${m.centerX}\t${m.centerY}\t${m.confidence}\t${m.voiceIndex}\t${m.tokenIndex}\t${m.noteId ?: ""}\n")
            }
            for (f in result.rightHandFingerings) {
                sb.append("R\tcandidate\t${f.letter}\t${f.centerX}\t${f.centerY}\t${f.confidence}\t\t\t\n")
            }
            for (m in result.rightHandFingeringMatches) {
                sb.append("R\tmatch\t${m.letter}\t${m.centerX}\t${m.centerY}\t${m.confidence}\t${m.voiceIndex}\t${m.tokenIndex}\t${m.noteId ?: ""}\n")
            }
            for (f in result.uncircledFingers) {
                sb.append("U\tcandidate\t${f.finger}\t${f.centerX}\t${f.centerY}\t${f.confidence}\t\t\t\n")
            }
            for (m in result.uncircledFingerMatches) {
                sb.append("U\tmatch\t${m.finger}\t${m.centerX}\t${m.centerY}\t${m.confidence}\t${m.voiceIndex}\t${m.tokenIndex}\t${m.noteId ?: ""}\n")
            }
            Files.writeString(dumpFingerings, sb.toString())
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
