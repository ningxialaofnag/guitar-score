package com.guitarscore.tools.omrcorpus

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.OmrDeskewer
import com.guitarscore.core.omr.OmrFingeringDetector
import com.guitarscore.core.omr.OmrFingeringConfig
import com.guitarscore.core.omr.OmrRightHandFingeringConfig
import com.guitarscore.core.omr.OmrRightHandFingeringDetector
import com.guitarscore.core.omr.OmrUncircledFingerDetector
import com.guitarscore.core.omr.LayoutDetector
import com.guitarscore.core.omr.detectPageLayout
import com.guitarscore.core.omr.notationOnlyPage
import com.guitarscore.core.omr.OmrInference
import com.guitarscore.core.omr.OmrModelSpec
import com.guitarscore.core.omr.OmrPageRecognizer
import com.guitarscore.core.omr.OmrRestDetector
import com.guitarscore.core.omr.OmrShapeExtractor
import com.guitarscore.core.omr.OmrSvmModel
import com.guitarscore.core.omr.OmrSymbolClassifier
import com.guitarscore.tools.omronnx.OnnxRuntimeOmrSession
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.system.exitProcess

/**
 * T-0008 20 页准确率语料工具入口（纯 JVM 验证模块，不是业务模块）。
 *
 * 两个子命令：
 * - `truth --score <musicxml> --out <tsv>`：导出印出音符的 TSV 真值；
 * - `recognize --page <png> --models <dir> --gsvm <dir> --out <tsv>`：真实 ONNX 整页识别成 TSV。
 * - `mask --page <png> --out <png>`：去倾斜 + 版面切分后把 TAB 系统涂白，供外部引擎（homr）同台评测。
 * - `homr --page <png> --out <musicxml>`：调用外部 homr CLI → MusicXML → 现有 MusicXML 解析器 → 内部 Score；
 *   可输出同口径 TSV 与按 ADR-006 写入曲库目录（T-0008 P1；不拷贝 homr 代码）。
 *
 * 对比与聚合在 tools/omr-corpus/compare.py。
 */
fun main(args: Array<String>) {
    if (args.isEmpty()) usage()
    val code = try {
        when (args[0]) {
            "truth" -> truth(args.drop(1))
            "recognize" -> recognize(args.drop(1))
            "mask" -> mask(args.drop(1))
            "fingering" -> fingering(args.drop(1))
            "pima" -> pima(args.drop(1))
            "digits" -> digits(args.drop(1))
            "layout" -> layout(args.drop(1))
            "homr" -> homr(args.drop(1))
            "homr-kotlin" -> homrKotlin(args.drop(1))
            "-h", "--help" -> { usage(); 0 }
            else -> { System.err.println("未知子命令：${args[0]}"); usage(); 2 }
        }
    } catch (e: Exception) {
        System.err.println("内部错误：${e::class.simpleName}: ${e.message}")
        e.printStackTrace()
        2
    }
    exitProcess(code)
}

internal fun usage(): Nothing {
    System.err.println(
        """
        用法：
          omr-corpus truth --score <musicxml> --out <tsv>
          omr-corpus recognize --page <png> --models <dir> --gsvm <dir> --out <tsv>
                              [--id <page_id>] [--threads <intra-op threads，默认 0=ORT 默认>]
          omr-corpus mask --page <png> --out <png>
          omr-corpus fingering --page <png> [--out <tsv>] [--crop-dir <dir>] [--no-deskew]
                              [--strings-out <tsv>] [--min-conf <0..1，调试漏检用>]
                              # 圈号指法 1–4 候选（T-0507），--strings-out 另写圈内弦号 5–6（第 28 批）；
                              # crop-dir 输出放大截图供人工核对（弦号截图文件名带 s 前缀）
          omr-corpus pima --page <png> [--out <tsv>] [--crop-dir <dir>] [--no-deskew]
                              [--min-conf <0..1，调试漏检用>] [--no-neighbor]
                              # 右手字母 p/i/m/a 候选（T-0507 第 21 批）；crop-dir 输出放大截图；
                              # --no-neighbor 关闭第 34 批同排紧邻字形过滤（只在排查文字误检/召回时用）
          omr-corpus digits --page <png> [--out <tsv>] [--crop-dir <dir>] [--no-deskew]
                              [--min-conf <0..1，调试漏检用>] [--min-height <倍线距>] [--no-neighbor]
                              # 未圈左手数字 0–4 候选（T-0507 第 29 批）；crop-dir 输出放大截图
                              # --min-height / --no-neighbor 只用于排查漏检/上下文过滤（第 33 批）
          omr-corpus layout --page <png> [--no-deskew] [--dump-lines]
                              # 打印版面检测结果（系统、线数、线距、内容带），供排查真实页漏检
          omr-corpus homr --page <png> --out <musicxml> [--tsv <tsv>] [--library <dir>]
                            [--id <page_id>] [--homr <homr 可执行文件>] [--timeout-sec <秒>]
          omr-corpus homr-kotlin --page <png> --out <musicxml> [--models <homr 包目录>]
                            [--tsv <tsv>] [--library <dir>] [--title <标题>] [--threads <n>]
                            [--dump-fingerings <tsv>]   # 左右手指法候选/挂接（只读诊断，不写 MusicXML）
                            [--guitar-8vb]   # 把未标 8vb 的普通 G2 按吉他惯例降八度
                            [--drop-duplicate-pitches]   # 回到 homr 参考行为：丢弃和弦内同音同位置重复音符
                            [--skip-tab-systems]   # 复现 App 入口的 P3 策略：识别前把 TAB 系统带涂白
                            [--skip-unknown-systems]   # 旧 App 行为：连同 UNKNOWN 系统带一起涂白（需配合 --skip-tab-systems；仅诊断）
                            [--no-autorepair]   # 关闭 MusicXML 自动修复（幽灵声部/三连音），单变量诊断
                            [--no-normalize-clef-octaves]   # 保留原版 raw 谱号八度语义（8vb 折进 pitch），单变量诊断
                            [--homr-reference]   # R207 纯原版等价模式：以上 App 加料全关（含版面预筛、吉他八度、去重保留、autoRepair、谱号归一）

        退出码：0 成功；2 用法/输入/内部错误。
        """.trimIndent(),
    )
    exitProcess(2)
}

internal fun option(args: List<String>, name: String): String? {
    val i = args.indexOf("--$name")
    return if (i >= 0) args.getOrNull(i + 1) else null
}

/**
 * 真值口径：MusicXML 的**印出**事件（不按反复展开），按 (measure_index, onset_tick,
 * voice_index, note_id) 排序；休止符跳过；发声音高用契约的 `pitch_midi`。
 * TSV 列：measure_index, order, onset_tick, duration_tick, quarter_beats, pitch_midi, pitch_name, note_id,
 * left_finger, right_finger, string_id（后三列为印刷指法/弦号，无则空；T-0507 第 31 批加的，供指法真值评估）
 */
private fun truth(args: List<String>): Int {
    val scoreFile = option(args, "score")?.let { File(it) } ?: usage()
    val outFile = option(args, "out")?.let { File(it) } ?: usage()
    val text = truthTsv(scoreFile)
    outFile.parentFile?.mkdirs()
    outFile.writeText(text)
    val total = text.lines().count { it.isNotEmpty() && !it.startsWith("#") } - 1
    val measures = text.lines().firstOrNull { it.startsWith("# score_id=") }
        ?.substringAfter("measures=")?.toIntOrNull() ?: 0
    println("truth: ${scoreFile.name} → ${outFile.path}（印出音符 $total 个，小节 $measures 个）")
    return 0
}

/** 真值导出本体（可被测试直接调用，不写文件也不过 exitProcess）。 */
internal fun truthTsv(scoreFile: File): String {
    val score = MusicXmlScoreParser().parse(scoreFile.readBytes(), ScoreFormat.MUSICXML)
    val sb = StringBuilder()
    sb.append("# source=${scoreFile.name}\n")
    sb.append("# score_id=${score.score_id} ticks_per_quarter=${score.ticks_per_quarter} measures=${score.measures.size}\n")
    sb.append(
        "measure_index\torder\tonset_tick\tduration_tick\tquarter_beats\tpitch_midi\tpitch_name\tnote_id" +
            "\tleft_finger\tright_finger\tstring_id\n",
    )
    var order = 0
    var total = 0
    for (measure in score.measures.sortedBy { it.measure_index }) {
        val events = measure.voices
            .flatMap { v -> v.events.map { e -> v to e } }
            .filter { !it.second.is_rest }
            .sortedWith(compareBy({ it.second.onset_tick }, { it.second.voice_index }, { it.second.note_id }))
        for ((_, e) in events) {
            total++
            val midi = e.pitch_midi ?: continue
            val quarter = e.duration_tick.toDouble() / score.ticks_per_quarter
            sb.append(
                listOf(
                    measure.measure_index,
                    order++,
                    e.onset_tick,
                    e.duration_tick,
                    "%.4f".format(java.util.Locale.US, quarter),
                    midi,
                    e.pitch_name ?: "?",
                    e.note_id,
                    e.left_finger ?: "",
                    e.right_finger ?: "",
                    e.string_id ?: "",
                ).joinToString("\t"),
            ).append("\n")
        }
    }
    return sb.toString()
}

/**
 * 供外部 OMR 引擎（homr）同台评测：走与本项目识别链一致的「去倾斜 → 版面切分 → TAB 系统涂白」，
 * 输出只保留五线谱系统的整页灰度 PNG（保持原页尺寸与坐标系）。本命令不跑任何模型。
 */
private fun mask(args: List<String>): Int {
    val pageFile = option(args, "page")?.let { File(it) } ?: usage()
    val outFile = option(args, "out")?.let { File(it) } ?: usage()
    val image = loadGray(pageFile.toPath())
    val deskew = OmrDeskewer().deskew(image)
    val layout = detectPageLayout(deskew.image)
    val masked = notationOnlyPage(deskew.image, layout)
    val out = BufferedImage(masked.width, masked.height, BufferedImage.TYPE_BYTE_GRAY)
    for (y in 0 until masked.height) {
        for (x in 0 until masked.width) {
            val v = masked.pixels[y * masked.width + x].toInt() and 0xFF
            out.setRGB(x, y, (v shl 16) or (v shl 8) or v)
        }
    }
    outFile.parentFile?.mkdirs()
    ImageIO.write(out, "png", outFile)
    println(
        "mask: ${pageFile.name} ${image.width}x${image.height} deskew=${deskew.applied} " +
            "angle=${"%.3f".format(java.util.Locale.US, deskew.estimate.angleDegrees)} " +
            "notation=${layout.notationSystems().size} tab=${layout.tabSystems().size} " +
            "unknown=${layout.unknownSystems().size} → ${outFile.path}",
    )
    return 0
}

/**
 * 圈号指法候选扫描（T-0507）：去倾斜（可关）→ 版面 → 纯图像检测，输出候选 TSV。
 * 真实出版谱有版权，页面与截图只在本地、不进仓库；`--crop-dir` 把每个候选连同周围 3 倍线距
 * 的上下文放大 3 倍存 PNG，供人工核对是真圈号还是误报。
 */
private fun fingering(args: List<String>): Int {
    val pageFile = option(args, "page")?.let { File(it) } ?: usage()
    val outFile = option(args, "out")?.let { File(it) }
    val stringsOutFile = option(args, "strings-out")?.let { File(it) }
    val cropDir = option(args, "crop-dir")?.let { File(it) }
    val raw = loadGray(pageFile.toPath())
    val image = if (args.contains("--no-deskew")) raw else OmrDeskewer().deskew(raw).image
    val layout = detectPageLayout(image)
    val minConf = option(args, "min-conf")?.toDoubleOrNull()
    val detector = OmrFingeringDetector(
        if (minConf != null) OmrFingeringConfig(minDigitConfidence = minConf) else OmrFingeringConfig(),
    )
    val t0 = System.nanoTime()
    val circled = detector.detectCircled(image, layout)
    val found = circled.fingerings
    val strings = circled.stringNumbers
    val ms = (System.nanoTime() - t0) / 1_000_000

    val pageId = pageFile.nameWithoutExtension
    val sb = StringBuilder()
    sb.append("page\tfinger\tcx\tcy\tradius\tconfidence\tsystem\tx0\ty0\tx1\ty1\n")
    for (c in found) {
        sb.append(
            listOf(
                pageId,
                c.finger,
                "%.1f".format(java.util.Locale.US, c.centerX),
                "%.1f".format(java.util.Locale.US, c.centerY),
                "%.1f".format(java.util.Locale.US, c.radius),
                "%.2f".format(java.util.Locale.US, c.confidence),
                c.systemIndex ?: -1,
                c.bbox.left, c.bbox.top, c.bbox.right, c.bbox.bottom,
            ).joinToString("\t"),
        ).append("\n")
    }
    outFile?.let {
        it.parentFile?.mkdirs()
        it.writeText(sb.toString())
    }
    if (stringsOutFile != null) {
        val sb2 = StringBuilder("page\tstring\tcx\tcy\tradius\tconfidence\tsystem\tx0\ty0\tx1\ty1\n")
        for (c in strings) {
            sb2.append(
                listOf(
                    pageId,
                    c.stringNumber,
                    "%.1f".format(java.util.Locale.US, c.centerX),
                    "%.1f".format(java.util.Locale.US, c.centerY),
                    "%.1f".format(java.util.Locale.US, c.radius),
                    "%.2f".format(java.util.Locale.US, c.confidence),
                    c.systemIndex ?: -1,
                    c.bbox.left, c.bbox.top, c.bbox.right, c.bbox.bottom,
                ).joinToString("\t"),
            ).append("\n")
        }
        stringsOutFile.parentFile?.mkdirs()
        stringsOutFile.writeText(sb2.toString())
    }

    if (cropDir != null && found.isNotEmpty()) {
        cropDir.mkdirs()
        for ((i, c) in found.withIndex()) {
            val box = c.bbox
            val system = layout.systems.getOrNull(c.systemIndex ?: -1)
            val margin = maxOf(12, ((system?.linePitchPx ?: 12.0) * 3.0).toInt())
            val x0 = (box.left - margin).coerceAtLeast(0)
            val y0 = (box.top - margin).coerceAtLeast(0)
            val x1 = (box.right + margin).coerceAtMost(image.width)
            val y1 = (box.bottom + margin).coerceAtMost(image.height)
            val scale = 3
            val out = BufferedImage((x1 - x0) * scale, (y1 - y0) * scale, BufferedImage.TYPE_BYTE_GRAY)
            val g = out.createGraphics()
            g.drawImage(grayToBuffered(image, x0, y0, x1 - x0, y1 - y0), 0, 0, (x1 - x0) * scale, (y1 - y0) * scale, null)
            g.dispose()
            val name = "%s-%02d-f%d-conf%.2f.png".format(pageId, i, c.finger, c.confidence)
            ImageIO.write(out, "png", File(cropDir, name))
        }
    }
    if (cropDir != null && strings.isNotEmpty()) {
        cropDir.mkdirs()
        for ((i, c) in strings.withIndex()) {
            val box = c.bbox
            val system = layout.systems.getOrNull(c.systemIndex ?: -1)
            val margin = maxOf(12, ((system?.linePitchPx ?: 12.0) * 3.0).toInt())
            val x0 = (box.left - margin).coerceAtLeast(0)
            val y0 = (box.top - margin).coerceAtLeast(0)
            val x1 = (box.right + margin).coerceAtMost(image.width)
            val y1 = (box.bottom + margin).coerceAtMost(image.height)
            val scale = 3
            val out = BufferedImage((x1 - x0) * scale, (y1 - y0) * scale, BufferedImage.TYPE_BYTE_GRAY)
            val g = out.createGraphics()
            g.drawImage(grayToBuffered(image, x0, y0, x1 - x0, y1 - y0), 0, 0, (x1 - x0) * scale, (y1 - y0) * scale, null)
            g.dispose()
            val name = "%s-%02d-s%d-conf%.2f.png".format(pageId, i, c.stringNumber, c.confidence)
            ImageIO.write(out, "png", File(cropDir, name))
        }
    }

    println(
        "fingering: ${pageFile.name} ${image.width}x${image.height} -> ${found.size} candidates " +
            "(${strings.size} circled string numbers) in $ms ms " +
            "(systems=${layout.notationSystems().size})",
    )
    return 0
}


/**
 * 未圈左手数字 0–4 候选扫描（T-0507 第 29 批）。与 [fingering]/[pima] 同一套命令行约定：
 * 去倾斜（可关）→ 版面 → 纯图像检测，输出候选 TSV；`--crop-dir` 把每个候选连同周围
 * 3 倍线距的上下文放大 3 倍存 PNG。真实页与截图有版权，只在本机核对、不进仓库。
 */
private fun digits(args: List<String>): Int {
    val pageFile = option(args, "page")?.let { File(it) } ?: usage()
    val outFile = option(args, "out")?.let { File(it) }
    val cropDir = option(args, "crop-dir")?.let { File(it) }
    val raw = loadGray(pageFile.toPath())
    val image = if (args.contains("--no-deskew")) raw else OmrDeskewer().deskew(raw).image
    val layout = detectPageLayout(image)
    val minConf = option(args, "min-conf")?.toDoubleOrNull()
    val minHeight = option(args, "min-height")?.toDoubleOrNull()
    val baseConfig = com.guitarscore.core.omr.OmrUncircledFingerConfig()
    // 第 33 批：--min-height / --no-neighbor 只用于排查字号门限与相邻字形过滤（默认值不变）。
    val digitsConfig = baseConfig.copy(
        minDigitConfidence = minConf ?: baseConfig.minDigitConfidence,
        minHeightPitches = minHeight ?: baseConfig.minHeightPitches,
        neighborMaxGapPitches = if (args.contains("--no-neighbor")) 0.0 else baseConfig.neighborMaxGapPitches,
    )
    val detector = OmrUncircledFingerDetector(digitsConfig)
    val t0 = System.nanoTime()
    val found = detector.detect(image, layout)
    val ms = (System.nanoTime() - t0) / 1_000_000

    val pageId = pageFile.nameWithoutExtension
    val sb = StringBuilder()
    sb.append("page\tfinger\tcx\tcy\tconfidence\tsystem\tx0\ty0\tx1\ty1\n")
    for (c in found) {
        sb.append(
            listOf(
                pageId,
                c.finger,
                "%.1f".format(java.util.Locale.US, c.centerX),
                "%.1f".format(java.util.Locale.US, c.centerY),
                "%.2f".format(java.util.Locale.US, c.confidence),
                c.systemIndex ?: -1,
                c.bbox.left, c.bbox.top, c.bbox.right, c.bbox.bottom,
            ).joinToString("\t"),
        ).append("\n")
    }
    outFile?.let {
        it.parentFile?.mkdirs()
        it.writeText(sb.toString())
    }

    if (cropDir != null && found.isNotEmpty()) {
        cropDir.mkdirs()
        for ((i, c) in found.withIndex()) {
            val box = c.bbox
            val system = layout.systems.getOrNull(c.systemIndex ?: -1)
            val margin = maxOf(12, ((system?.linePitchPx ?: 12.0) * 3.0).toInt())
            val x0 = (box.left - margin).coerceAtLeast(0)
            val y0 = (box.top - margin).coerceAtLeast(0)
            val x1 = (box.right + margin).coerceAtMost(image.width)
            val y1 = (box.bottom + margin).coerceAtMost(image.height)
            val scale = 3
            val out = BufferedImage((x1 - x0) * scale, (y1 - y0) * scale, BufferedImage.TYPE_BYTE_GRAY)
            val g = out.createGraphics()
            g.drawImage(grayToBuffered(image, x0, y0, x1 - x0, y1 - y0), 0, 0, (x1 - x0) * scale, (y1 - y0) * scale, null)
            g.dispose()
            val name = "%s-%02d-f%d-conf%.2f.png".format(pageId, i, c.finger, c.confidence)
            ImageIO.write(out, "png", File(cropDir, name))
        }
    }

    println(
        "digits: ${pageFile.name} ${image.width}x${image.height} -> ${found.size} candidates in $ms ms " +
            "(systems=${layout.notationSystems().size})",
    )
    return 0
}

/**
 * 右手字母 p/i/m/a 候选扫描（T-0507 第 21 批）。与 [fingering] 同一套命令行约定：
 * 去倾斜（可关）→ 版面 → 纯图像检测，输出候选 TSV；`--crop-dir` 把每个候选连同周围
 * 3 倍线距的上下文放大 3 倍存 PNG。真实页与截图有版权，只在本机核对、不进仓库。
 */
private fun pima(args: List<String>): Int {
    val pageFile = option(args, "page")?.let { File(it) } ?: usage()
    val outFile = option(args, "out")?.let { File(it) }
    val cropDir = option(args, "crop-dir")?.let { File(it) }
    val raw = loadGray(pageFile.toPath())
    val image = if (args.contains("--no-deskew")) raw else OmrDeskewer().deskew(raw).image
    val layout = detectPageLayout(image)
    val minConf = option(args, "min-conf")?.toDoubleOrNull()
    val baseConfig = if (minConf != null) {
        OmrRightHandFingeringConfig(
            minLetterConfidence = minConf,
            minDetachedLetterConfidence = minConf,
        )
    } else {
        OmrRightHandFingeringConfig()
    }
    // 第 41 批：与 digits 的 --no-neighbor 对齐，排查第 34 批文字过滤删掉的候选是文字还是真字母。
    val detector = OmrRightHandFingeringDetector(
        if (args.contains("--no-neighbor")) baseConfig.copy(rejectAdjacentGlyphs = false) else baseConfig,
    )
    val t0 = System.nanoTime()
    val found = detector.detect(image, layout)
    val ms = (System.nanoTime() - t0) / 1_000_000

    val pageId = pageFile.nameWithoutExtension
    val sb = StringBuilder()
    sb.append("page\tletter\tcx\tcy\tconfidence\tsystem\tx0\ty0\tx1\ty1\tcircled\n")
    for (c in found) {
        sb.append(
            listOf(
                pageId,
                c.letter,
                "%.1f".format(java.util.Locale.US, c.centerX),
                "%.1f".format(java.util.Locale.US, c.centerY),
                "%.2f".format(java.util.Locale.US, c.confidence),
                c.systemIndex ?: -1,
                c.bbox.left, c.bbox.top, c.bbox.right, c.bbox.bottom,
                if (c.circled) 1 else 0,
            ).joinToString("\t"),
        ).append("\n")
    }
    outFile?.let {
        it.parentFile?.mkdirs()
        it.writeText(sb.toString())
    }

    if (cropDir != null && found.isNotEmpty()) {
        cropDir.mkdirs()
        for ((i, c) in found.withIndex()) {
            val box = c.bbox
            val system = layout.systems.getOrNull(c.systemIndex ?: -1)
            val margin = maxOf(12, ((system?.linePitchPx ?: 12.0) * 3.0).toInt())
            val x0 = (box.left - margin).coerceAtLeast(0)
            val y0 = (box.top - margin).coerceAtLeast(0)
            val x1 = (box.right + margin).coerceAtMost(image.width)
            val y1 = (box.bottom + margin).coerceAtMost(image.height)
            val scale = 3
            val out = BufferedImage((x1 - x0) * scale, (y1 - y0) * scale, BufferedImage.TYPE_BYTE_GRAY)
            val g = out.createGraphics()
            g.drawImage(grayToBuffered(image, x0, y0, x1 - x0, y1 - y0), 0, 0, (x1 - x0) * scale, (y1 - y0) * scale, null)
            g.dispose()
            val name = "%s-%02d-%s-conf%.2f.png".format(pageId, i, c.letter, c.confidence)
            ImageIO.write(out, "png", File(cropDir, name))
        }
    }

    println(
        "pima: ${pageFile.name} ${image.width}x${image.height} -> ${found.size} candidates in $ms ms " +
            "(systems=${layout.notationSystems().size})",
    )
    return 0
}

private fun grayToBuffered(image: GrayImage, x0: Int, y0: Int, w: Int, h: Int): BufferedImage {
    val out = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
    for (y in 0 until h) {
        for (x in 0 until w) {
            val v = image.pixels[(y0 + y) * image.width + (x0 + x)].toInt() and 0xFF
            out.setRGB(x, y, (v shl 16) or (v shl 8) or v)
        }
    }
    return out
}

/** 版面检测结果（T-0507 调试）：真实页漏检/带范围不对时直接看系统与内容带。 */
private fun layout(args: List<String>): Int {
    val pageFile = option(args, "page")?.let { File(it) } ?: usage()
    val raw = loadGray(pageFile.toPath())
    val deskew = OmrDeskewer().deskew(raw)
    val image = if (args.contains("--no-deskew")) raw else deskew.image
    val layout = detectPageLayout(image)
    if (args.contains("--dump-lines")) {
        for (line in LayoutDetector().dumpDetectedLines(image)) println("  rawline: $line")
    }
    println(
        "layout: ${pageFile.name} ${image.width}x${image.height} deskew=${deskew.applied} " +
            "angle=${"%.3f".format(java.util.Locale.US, deskew.estimate.angleDegrees)} " +
            "notation=${layout.notationSystems().size} tab=${layout.tabSystems().size} " +
            "unknown=${layout.unknownSystems().size}",
    )
    for (s in layout.systems) {
        println(
            "  system ${s.index} ${s.kind} lines=${s.lines.size} pitch=${"%.1f".format(java.util.Locale.US, s.linePitchPx)} " +
                "linesY=${s.lines.joinToString(",") { "%.1f".format(java.util.Locale.US, it.y) }} " +
                "band=${s.band.top}..${s.band.bottom}",
        )
    }
    for (w in layout.warnings) println("  warning: $w")
    return 0
}

private fun loadGray(file: Path): GrayImage {
    val image: BufferedImage = Files.newInputStream(file).use { ImageIO.read(it) }
        ?: error("无法解码图片：$file")
    val pixels = ByteArray(image.width * image.height)
    // 灰度 PNG 直接取栅格值；getRGB 会把灰度经线性灰度色彩空间转成 sRGB，阈值和笔画粗细都会变。
    if (image.type == BufferedImage.TYPE_BYTE_GRAY || image.type == BufferedImage.TYPE_USHORT_GRAY) {
        val raster = image.raster
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                pixels[y * image.width + x] = (raster.getSample(x, y, 0) and 0xFF).toByte()
            }
        }
        return GrayImage(image.width, image.height, pixels)
    }
    for (y in 0 until image.height) {
        for (x in 0 until image.width) {
            val rgb = image.getRGB(x, y)
            val r = (rgb shr 16) and 0xFF
            val g = (rgb shr 8) and 0xFF
            val b = rgb and 0xFF
            pixels[y * image.width + x] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
        }
    }
    return GrayImage(image.width, image.height, pixels)
}

private fun loadSvm(dir: Path, name: String): OmrSvmModel =
    OmrSvmModel.decode(Files.readAllBytes(dir.resolve("$name.gsvm")))

/**
 * 单页真实模型整页识别，输出：
 * - `PAGE` 行：page, width, height, elapsed_ms, notationSystems, tabSystems, notes, barlines,
 *   symbols, rests, skewApplied, skewAngle, warnings, clefReading, rhythmCounts, symbolCounts, restCounts
 * - `NOTE` 行：page, index, measureIndex, soundingMidi, step, octave, alter, rhythmValue, systemIndex
 *
 * 谱号读数来自 `symbolReading.readings`：`s{system}:{clef}/{keyFifths}`，用空格分隔。
 */
private fun recognize(args: List<String>): Int {
    val pageFile = option(args, "page")?.let { File(it) } ?: usage()
    val models = option(args, "models")?.let { Paths.get(it) } ?: usage()
    val gsvm = option(args, "gsvm")?.let { Paths.get(it) } ?: usage()
    val outFile = option(args, "out")?.let { File(it) } ?: usage()
    val pageId = option(args, "id") ?: pageFile.nameWithoutExtension
    val threads = option(args, "threads")?.toIntOrNull() ?: 0

    val symbolClassifier = OmrSymbolClassifier(
        clefModel = loadSvm(gsvm, "clef"),
        sfnModel = loadSvm(gsvm, "sfn"),
    )
    val restDetector = OmrRestDetector(
        restsModel = loadSvm(gsvm, "rests"),
        restsAbove8Model = loadSvm(gsvm, "rests_above8"),
    )
    val unet = OnnxRuntimeOmrSession.open(models.resolve("unet_big/model.onnx"), OmrModelSpec.UNET_BIG, threads)
    val seg = OnnxRuntimeOmrSession.open(models.resolve("seg_net/model.onnx"), OmrModelSpec.SEG_NET, threads)
    try {
        val recognizer = OmrPageRecognizer(
            unetInference = OmrInference(unet),
            segInference = OmrInference(seg),
            symbolClassifier = symbolClassifier,
            restDetector = restDetector,
            // 文档（omr-postprocess.md 等）推荐用法：面积 <4 或平均类别概率 <0.5 的连通域当噪点丢掉。
            // 默认 OmrShapeExtractor() 不过滤，真实模型输出里 1–3 px 的碎片会被当成符头，撑爆
            // 音符数（20 页语料首轮 p08 真值 16 音却报出 62 个候选）。
            shapeExtractor = OmrShapeExtractor(minArea = 4, minMeanProbability = 0.5),
        )
        val image = loadGray(pageFile.toPath())
        val startedNs = System.nanoTime()
        val reading = recognizer.recognize(image)
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000
        val clefReading = reading.symbolReading?.readings?.toSortedMap()?.entries
            ?.joinToString(" ") { (idx, r) -> "s$idx:${r.clef}/${r.keyFifths}" } ?: ""
        val sb = StringBuilder()
        sb.append(
            listOf(
                "PAGE",
                pageId,
                image.width,
                image.height,
                elapsedMs,
                reading.layout.notationSystems().size,
                reading.sourceLayout.tabSystems().size,
                reading.notes.size,
                reading.barlines.size,
                reading.symbols.size,
                reading.rests.size,
                reading.deskewApplied,
                "%.3f".format(java.util.Locale.US, reading.skewAngleDegrees),
                reading.warnings.joinToString("|") { it.replace('\t', ' ') },
                clefReading,
                reading.rhythms.groupingBy { it.value.name }.eachCount().toSortedMap().toString(),
                reading.symbols.groupingBy { it.type.name }.eachCount().toSortedMap().toString(),
                reading.rests.groupingBy { it.type.name }.eachCount().toSortedMap().toString(),
            ).joinToString("\t"),
        ).append("\n")
        sb.append("NOTE\tpage\tindex\tmeasureIndex\tsoundingMidi\tstep\toctave\talter\trhythmValue\tsystemIndex\n")
        reading.notes.forEachIndexed { i, n ->
            val p = n.pitch
            sb.append(
                listOf(
                    "NOTE",
                    pageId,
                    i,
                    n.measureIndex ?: -1,
                    n.soundingMidi ?: -1,
                    p?.step?.name ?: "?",
                    p?.octave ?: -1,
                    p?.alter ?: 0,
                    reading.rhythms.getOrNull(i)?.value?.name ?: "?",
                    n.systemIndex ?: -1,
                ).joinToString("\t"),
            ).append("\n")
        }
        outFile.parentFile?.mkdirs()
        outFile.writeText(sb.toString())
        println(
            "recognize: $pageId ${image.width}x${image.height} ${elapsedMs} ms " +
                "systems=${reading.layout.notationSystems().size} notes=${reading.notes.size} → ${outFile.path}",
        )
    } finally {
        unet.close()
        seg.close()
    }
    return 0
}
