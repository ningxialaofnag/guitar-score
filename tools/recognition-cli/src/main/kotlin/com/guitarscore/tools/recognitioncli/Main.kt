package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.PreprocessOutcome
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.PreprocessConfig
import com.guitarscore.core.recognition.preprocess.S1PagePreprocessor
import com.guitarscore.tools.recognitioncli.localdetector.runLocalDetect
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import javax.imageio.ImageIO
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.math.roundToLong

private data class CliArgs(
    val input: Path,
    val outputDir: Path,
    val page: Int?,
    val allPages: Boolean,
    val dpi: Double?,
)

fun main(rawArgs: Array<String>) {
    try {
        when (rawArgs.firstOrNull()) {
            "score-pitch" -> runScorePitch(rawArgs.drop(1).toTypedArray())
            "replay-baseline" -> runReplayBaseline(rawArgs.drop(1).toTypedArray())
            "verify-page-bundle" -> runVerifyPageBundle(rawArgs.drop(1).toTypedArray())
            "score-assembly-audit" -> runScoreAssemblyAudit(rawArgs.drop(1).toTypedArray())
            "pitch-prompt" -> runPitchPromptDump(rawArgs.drop(1).toTypedArray())
            "local-detect" -> runLocalDetect(rawArgs.drop(1).toTypedArray())
            "prepare" -> run(rawArgs.drop(1).toTypedArray())
            else -> run(rawArgs)
        }
    } catch (e: Exception) {
        System.err.println("recognition-cli: ${e.message ?: e::class.simpleName}")
        kotlin.system.exitProcess(2)
    }
}

private fun usage(): String =
    "recognition-cli prepare --input <PDF|PNG|JPEG> --output-dir <目录> [--page <1起>] [--all-pages] [--dpi <600>]"

private fun parse(args: Array<String>): CliArgs {
    var input: String? = null
    var output: String? = null
    var page: Int? = null
    var all = false
    var dpi: Double? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--input", "-i" -> input = args.getOrNull(++i) ?: error("缺少 --input 的值\n${usage()}")
            "--output-dir", "-o" -> output = args.getOrNull(++i) ?: error("缺少 --output-dir 的值\n${usage()}")
            "--page" -> page = (args.getOrNull(++i) ?: error("缺少 --page 的值")).toIntOrNull()
                ?.also { if (it < 1) error("--page 从 1 起") }
                ?: error("--page 必须是正整数")
            "--all-pages" -> all = true
            "--dpi" -> dpi = (args.getOrNull(++i) ?: error("缺少 --dpi 的值")).toDoubleOrNull()
                ?.also { if (it <= 0 || !it.isFinite()) error("--dpi 必须为正数") }
                ?: error("--dpi 必须是正数")
            "--help", "-h" -> { println(usage()); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n${usage()}")
        }
        i++
    }
    val inputPath = Path.of(input ?: error("缺少 --input\n${usage()}")).absolute()
    val outputPath = Path.of(output ?: error("缺少 --output-dir\n${usage()}")).absolute()
    if (!Files.isRegularFile(inputPath)) error("输入文件不存在或不是普通文件：$inputPath")
    if (outputPath.exists() && !outputPath.isDirectory()) error("--output-dir 不是目录：$outputPath")
    if (all && page != null) error("--page 与 --all-pages 只能选一个")
    return CliArgs(inputPath, outputPath, page, all, dpi)
}

private fun run(rawArgs: Array<String>) {
    val args = parse(rawArgs)
    Files.createDirectories(args.outputDir)
    val cfg = PreprocessConfig()
    val engine = S1PagePreprocessor()
    val ext = args.input.name.substringAfterLast('.', "").lowercase()
    val summaries = mutableListOf<PageSummary>()
    when (ext) {
        "pdf" -> {
            Loader.loadPDF(args.input.toFile()).use { doc ->
                val pageCount = doc.numberOfPages
                val wanted: List<Int> = when {
                    args.allPages -> (0 until pageCount).toList()
                    else -> listOf((args.page ?: 1) - 1).map {
                        if (it !in 0 until pageCount) error("--page 超出范围：PDF 共 $pageCount 页")
                        it
                    }
                }
                val dpi = args.dpi ?: cfg.targetRenderDpi
                val original = args.input.readBytes()
                val renderer = PDFRenderer(doc)
                for (index in wanted) {
                    val image = renderer.renderImageWithDPI(index, dpi.toFloat(), ImageType.GRAY)
                    val gray = toGray(image)
                    val outcome = engine.preprocess(
                        gray, cfg, originalBytes = original, sourceDpi = dpi, pageIndex = index,
                    )
                    summaries += writeOutcome(args.outputDir, outcome)
                }
            }
        }
        "png", "jpg", "jpeg" -> {
            if (args.page != null && args.page != 1) error("单张图片只有第 1 页")
            val original = args.input.readBytes()
            val image = ImageIO.read(args.input.toFile()) ?: error("无法解码图片：$args.input")
            val gray = toGray(image)
            val metadataDpi = if (ext == "png") pngDpi(original) else null
            val dpi = args.dpi ?: metadataDpi
            val outcome = engine.preprocess(
                gray, cfg, originalBytes = original, sourceDpi = dpi, pageIndex = 0,
            )
            summaries += writeOutcome(args.outputDir, outcome)
        }
        else -> error("不支持的文件类型 .$ext（支持 PDF / PNG / JPEG）")
    }
    print(summaryJson(summaries, args.outputDir))
}

private data class PageSummary(
    val pageIndex: Int,
    val pageId: String,
    val status: String,
    val systems: Int,
    val noStaff: Boolean,
    val manifestPath: String,
    val crops: List<String>,
)

private fun writeOutcome(root: Path, outcome: PreprocessOutcome): PageSummary {
    val m = outcome.manifest
    val cropsWritten = mutableListOf<String>()
    for ((systemId, png) in outcome.cropPngs) {
        val ref = m.systems.first { it.systemId == systemId }.cropRef
        val path = safeResolve(root, ref)
        writeNoOverwrite(path, png)
        cropsWritten += path.toString()
    }
    val manifestPath = root.resolve("manifests/${m.preprocessVersion}/${m.pageId}.manifest.json")
    val json = ManifestJson.encode(m).encodeToByteArray()
    writeNoOverwrite(manifestPath, json)
    return PageSummary(m.pageIndex, m.pageId, m.quality.status, m.systems.size, m.noStaff, manifestPath.toString(), cropsWritten)
}

private fun safeResolve(root: Path, ref: String): Path {
    val p = root.resolve(ref).normalize()
    require(p.startsWith(root.normalize())) { "crop_ref 逃出输出目录：$ref" }
    return p
}

/** 不覆盖旧产物：已存在且字节完全相同则幂等返回；不同则拒绝（应换版本或输出目录）。 */
private fun writeNoOverwrite(path: Path, bytes: ByteArray) {
    if (Files.exists(path)) {
        if (Files.isRegularFile(path) && Files.readAllBytes(path).contentEquals(bytes)) return
        error("拒绝覆盖已有旧产物：$path；请使用新的输出目录或提升 preprocessVersion")
    }
    Files.createDirectories(path.parent)
    try {
        Files.write(path, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    } catch (e: java.nio.file.FileAlreadyExistsException) {
        if (!Files.readAllBytes(path).contentEquals(bytes)) throw e
    }
}

private fun toGray(image: BufferedImage): GrayPage {
    val w = image.width
    val h = image.height
    val out = ByteArray(w * h)
    val raster = image.raster
    val grayOneBand = image.type == BufferedImage.TYPE_BYTE_GRAY
    if (grayOneBand) {
        // PDFBox ImageType.GRAY 与灰度 PNG 走这里，避免逐像素 getRGB。
        for (y in 0 until h) {
            for (x in 0 until w) out[y * w + x] = raster.getSample(x, y, 0).toByte()
        }
    } else {
        val hasAlpha = image.colorModel.hasAlpha()
        val row = IntArray(w)
        for (y in 0 until h) {
            image.getRGB(0, y, w, 1, row, 0, w)
            for (x in 0 until w) {
                val argb = row[x]
                val a = if (hasAlpha) (argb ushr 24) and 255 else 255
                val r = ((argb ushr 16) and 255) * a + 255 * (255 - a)
                val g = ((argb ushr 8) and 255) * a + 255 * (255 - a)
                val b = (argb and 255) * a + 255 * (255 - a)
                val lum = (r * 299 + g * 587 + b * 114 + 500 * 255) / (1000 * 255)
                out[y * w + x] = lum.coerceIn(0, 255).toByte()
            }
        }
    }
    return GrayPage(w, h, out)
}

/** PNG pHYs → DPI（仅 unit=1 米）；没有则 null，manifest.source.dpi 如实为 null。 */
private fun pngDpi(bytes: ByteArray): Double? {
    if (bytes.size < 24) return null
    var p = 8
    while (p + 12 <= bytes.size) {
        val len = ((bytes[p].toInt() and 255) shl 24) or ((bytes[p + 1].toInt() and 255) shl 16) or
            ((bytes[p + 2].toInt() and 255) shl 8) or (bytes[p + 3].toInt() and 255)
        val type = String(bytes, p + 4, 4, Charsets.US_ASCII)
        if (type == "pHYs" && len == 9 && p + 8 + len <= bytes.size) {
            val x = readUInt(bytes, p + 8)
            val unit = bytes[p + 16].toInt() and 255
            if (unit == 1 && x > 0) return x * 0.0254
        }
        if (type == "IEND") break
        p += 12 + len
    }
    return null
}

private fun readUInt(b: ByteArray, at: Int): Long =
    ((b[at].toLong() and 255) shl 24) or ((b[at + 1].toLong() and 255) shl 16) or
        ((b[at + 2].toLong() and 255) shl 8) or (b[at + 3].toLong() and 255)

private fun summaryJson(pages: List<PageSummary>, root: Path): String = buildString {
    append("{\"ok\":true,\"output_dir\":\"").append(jsonEsc(root.toString())).append("\",\"pages\":[")
    pages.forEachIndexed { i, p ->
        if (i > 0) append(',')
        append("{\"page_index\":").append(p.pageIndex)
        append(",\"page_id\":\"").append(p.pageId).append('"')
        append(",\"status\":\"").append(p.status).append('"')
        append(",\"systems\":").append(p.systems)
        append(",\"no_staff\":").append(p.noStaff)
        append(",\"manifest_path\":\"").append(jsonEsc(p.manifestPath)).append('"')
        append(",\"crops\":[").append(p.crops.joinToString(",") { "\"" + jsonEsc(it) + "\"" }).append("]}")
    }
    append("]}\n")
}

object ManifestJson {
    fun encode(m: PageManifest): String = buildString {
        append("{\n")
        append("  \"schema_version\": \"").append(m.schemaVersion).append("\",\n")
        append("  \"page_index\": ").append(m.pageIndex).append(",\n")
        append("  \"page_id\": \"").append(m.pageId).append("\",\n")
        append("  \"preprocess_version\": \"").append(jsonEsc(m.preprocessVersion)).append("\",\n")
        append("  \"render_dpi\": ").append(num(m.renderDpi)).append(",\n")
        append("  \"source\": {\"file_hash\": \"").append(m.source.fileHash).append("\", \"width_px\": ")
            .append(m.source.widthPx).append(", \"height_px\": ").append(m.source.heightPx)
            .append(", \"dpi\": ").append(m.source.dpi?.let { num(it) } ?: "null").append("},\n")
        append("  \"systems\": [")
        m.systems.forEachIndexed { i, s ->
            if (i > 0) append(',')
            append("\n    {\"system_id\": \"").append(s.systemId).append("\", \"order\": ").append(s.order)
            append(", \"bbox_in_page\": ").append(box(s.bboxInPage))
            append(", \"crop_ref\": \"").append(jsonEsc(s.cropRef)).append("\"")
            append(", \"crop_sha256\": \"").append(s.cropSha256).append("\"")
            append(", \"crop_size_px\": [").append(s.cropSizePx.joinToString(", ")).append(']')
            val t = s.transform
            append(", \"transform\": {\"offset_x\": ").append(num(t.offsetX))
                .append(", \"offset_y\": ").append(num(t.offsetY))
                .append(", \"scale_x\": ").append(num(t.scaleX))
                .append(", \"scale_y\": ").append(num(t.scaleY))
                .append(", \"rotation_deg\": ").append(num(t.rotationDeg))
                .append(", \"perspective\": ").append(t.perspective?.joinToString(prefix = "[", postfix = "]") { num(it) } ?: "null")
                .append("}, \"line_spacing_px\": ").append(num(s.lineSpacingPx)).append("}")
        }
        if (m.systems.isNotEmpty()) append("\n  ")
        append("],\n")
        append("  \"no_staff\": ").append(m.noStaff).append(",\n")
        append("  \"quality\": {\"status\": \"").append(m.quality.status).append("\", \"checks\": [")
        m.quality.checks.forEachIndexed { i, c ->
            if (i > 0) append(',')
            append("\n    {\"name\": \"").append(jsonEsc(c.name)).append("\", \"status\": \"").append(c.status)
                .append("\", \"actual\": ").append(nullable(c.actual)).append(", \"expected\": ")
                .append(nullable(c.expected)).append(", \"message\": ").append(nullable(c.message)).append("}")
        }
        if (m.quality.checks.isNotEmpty()) append("\n  ")
        append("]},\n")
        append("  \"warnings\": [").append(m.warnings.joinToString(", ") { "\"" + jsonEsc(it) + "\"" }).append("],\n")
        append("  \"stage_versions\": [")
        m.stageVersions.forEachIndexed { i, s ->
            if (i > 0) append(',')
            append("\n    {\"name\": \"").append(jsonEsc(s.name)).append("\", \"version\": \"").append(jsonEsc(s.version))
                .append("\", \"params_hash\": ").append(nullable(s.paramsHash)).append("}")
        }
        if (m.stageVersions.isNotEmpty()) append("\n  ")
        append("],\n")
        append("  \"original_preserved\": ").append(m.originalPreserved).append("\n}\n")
    }

    private fun box(b: BBox): String = "[${num(b.x0)}, ${num(b.y0)}, ${num(b.x1)}, ${num(b.y1)}]"
    private fun nullable(s: String?): String = if (s == null) "null" else "\"${jsonEsc(s)}\""
    private fun num(d: Double): String {
        require(d.isFinite()) { "manifest 出现非有限数" }
        // 600dpi 整页坐标远超 Int 上限（2147.483647）；必须用 Long 舍入，否则 bbox 会被饱和成 2147.483647。
        val r = (d * 1_000_000.0).roundToLong() / 1_000_000.0
        return r.toString()
    }
}

private fun jsonEsc(s: String): String = buildString {
    for (ch in s) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u").append(ch.code.toString(16).padStart(4, '0')) else append(ch)
        }
    }
}
