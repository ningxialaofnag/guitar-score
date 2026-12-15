package com.guitarscore.tools.omrcorpus

import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.math.abs
import org.w3c.dom.Element

/**
 * `omr-corpus homr` —— T-0008 P1 的 homr 接入验证（本模块是独立验证模块，不是业务模块）。
 *
 * 流程：单页图片 → 外部 homr CLI（进程调用，CPU）→ MusicXML → 现有 [MusicXmlScoreParser] 解析成
 * 内部 [Score] → 输出同口径 TSV（可选）/ 写入用户曲库目录（可选）。
 *
 * 本模块**不包含任何从 homr 拷贝的代码**，只按许可要求调用 homr CLI；若后续要把 homr 的代码
 * 翻译/移植进 JVM（P2），移植文件须单独放模块并保留 AGPL-3.0 + homr app permission，
 * 见 docs/handoff/omr-homr-license.md。
 */
internal fun homr(args: List<String>): Int {
    val page = option(args, "page")?.let { Paths.get(it) } ?: run {
        usage()
        return 2
    }
    val out = option(args, "out")?.let { Paths.get(it) } ?: run {
        usage()
        return 2
    }
    val pageId = option(args, "id") ?: page.fileName.toString().substringBeforeLast('.')
    val tsv = option(args, "tsv")?.let { Paths.get(it) }
    val library = option(args, "library")?.let { Paths.get(it) }
    val homrBin = option(args, "homr") ?: System.getenv("HOMR_BIN") ?: "homr"
    val timeout = option(args, "timeout-sec")?.toLongOrNull() ?: 300L

    require(Files.isRegularFile(page)) { "找不到输入图片：$page" }
    val result = try {
        HomrRunner(homrBin, timeout).run(page)
    } catch (e: HomrException) {
        System.err.println("homr 执行失败：${e.message}")
        if (e.logTail.isNotBlank()) System.err.println("homr 日志尾部：\n${e.logTail}")
        return 1
    }

    // homr 1.0.0 对带 clef-octave-change 的谱号已把八度折进 <pitch>（8vb 下输出的是发声音高），
    // 但保留着 8vb 谱号；现有解析器按「<pitch> 是书写音高」再降一次，会多降一个八度。
    // 先把 homr 输出还原成标准 MusicXML 书写音高再落盘/解析（不改 homr 本身）。
    val musicXml = normalizeHomrClefOctaves(result.musicXml)
    out.parent?.let { Files.createDirectories(it) }
    Files.write(out, musicXml)

    val score = MusicXmlScoreParser().parse(musicXml, ScoreFormat.MUSICXML)
    val noteCount = score.measures.sumOf { m ->
        m.voices.sumOf { v -> v.events.count { !it.is_rest } }
    }
    if (tsv != null) {
        tsv.parent?.let { Files.createDirectories(it) }
        Files.writeString(tsv, omrTsv(pageId, score, result.elapsedMs))
    }
    if (library != null) {
        Files.createDirectories(library)
        val target = library.resolve("${score.score_id}.musicxml")
        Files.write(target, musicXml)
        println("library: ${score.score_id} → $target")
    }
    println(
        "homr: $pageId ${result.elapsedMs} ms measures=${score.measures.size} " +
            "notes=$noteCount score_id=${score.score_id} → $out",
    )
    return 0
}

/**
 * homr 输出归一化：对带 `clef-octave-change` 的 staff，把音符 octave 减去该值，
 * 还原为标准 MusicXML 书写音高（8vb 谱号下 +1 个八度）。没有八度谱号时原样返回字节。
 * 规则与 Python 侧 `homr_musicxml_to_tsv.py:normalize_clef_octaves` 一致。
 */
internal fun normalizeHomrClefOctaves(xml: ByteArray): ByteArray {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
    var changed = false
    val parts = doc.getElementsByTagName("part")
    for (i in 0 until parts.length) {
        val part = parts.item(i) as? Element ?: continue
        val shifts = HashMap<String, Int>()

        fun visit(el: Element) {
            when (el.tagName) {
                "clef" -> {
                    val staff = el.getAttribute("number").ifBlank { "1" }
                    val oc = el.getElementsByTagName("clef-octave-change").item(0) as? Element
                    shifts[staff] = oc?.textContent?.trim()?.toIntOrNull() ?: 0
                }
                "note" -> {
                    val pitch = el.getElementsByTagName("pitch").item(0) as? Element
                    if (pitch != null) {
                        val staffEl = el.getElementsByTagName("staff").item(0) as? Element
                        val staff = staffEl?.textContent?.trim().orEmpty().ifBlank { "1" }
                        val delta = shifts[staff] ?: 0
                        val octaveEl = pitch.getElementsByTagName("octave").item(0) as? Element
                        val octave = octaveEl?.textContent?.trim()?.toIntOrNull()
                        if (delta != 0 && octaveEl != null && octave != null) {
                            octaveEl.textContent = (octave - delta).toString()
                            changed = true
                        }
                    }
                }
            }
            val children = el.childNodes
            for (j in 0 until children.length) {
                val child = children.item(j)
                if (child is Element) visit(child)
            }
        }

        visit(part)
    }
    if (!changed) return xml
    val transformer = TransformerFactory.newInstance().newTransformer().apply {
        setOutputProperty(OutputKeys.ENCODING, "UTF-8")
    }
    val out = ByteArrayOutputStream()
    transformer.transform(DOMSource(doc), StreamResult(out))
    return out.toByteArray()
}

/** 调用 homr CLI 的结果：MusicXML 字节、耗时、日志尾部（失败时用于诊断）。 */
data class HomrRunResult(
    val musicXml: ByteArray,
    val elapsedMs: Long,
    val logTail: String,
)

class HomrException(message: String, val logTail: String = "") : RuntimeException(message)

/**
 * 对单页图片执行外部 homr CLI。
 *
 * homr 会把 `<base>.musicxml` 写到输入图片所在目录，所以先复制到临时工作目录再跑，
 * 结束后读回 MusicXML 并清理临时目录；不污染源图片所在目录。
 * 统一参数：`--no-title`（不下载标题 OCR 模型）、`--gpu no`（CPU，与 P0 口径一致）。
 */
class HomrRunner(
    private val homrBin: String = "homr",
    private val timeoutSeconds: Long = 300,
    private val extraArgs: List<String> = listOf("--no-title", "--gpu", "no"),
) {
    fun run(page: Path): HomrRunResult {
        require(timeoutSeconds > 0) { "timeoutSeconds 必须为正：$timeoutSeconds" }
        val work = Files.createTempDirectory("omr-homr-")
        try {
            val name = page.fileName.toString()
            val copied = work.resolve(name)
            Files.copy(page, copied, StandardCopyOption.REPLACE_EXISTING)
            val log = work.resolve("homr.log")
            val command = listOf(homrBin) + extraArgs + listOf(name)
            val started = System.nanoTime()
            val process = ProcessBuilder(command)
                .directory(work.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                process.waitFor(10, TimeUnit.SECONDS)
                throw HomrException("homr 超时（${timeoutSeconds}s）：${command.joinToString(" ")}", tail(log))
            }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            val xml = work.resolve(name.substringBeforeLast('.') + ".musicxml")
            if (process.exitValue() != 0 || !Files.isRegularFile(xml)) {
                throw HomrException(
                    "homr 退出码 ${process.exitValue()}，未产出 MusicXML（$xml）",
                    tail(log),
                )
            }
            return HomrRunResult(Files.readAllBytes(xml), elapsedMs, tail(log))
        } finally {
            work.toFile().deleteRecursively()
        }
    }
}

private fun tail(file: Path, maxBytes: Int = 4000): String {
    if (!Files.isRegularFile(file)) return ""
    val bytes = Files.readAllBytes(file)
    val start = (bytes.size - maxBytes).coerceAtLeast(0)
    return String(bytes, start, bytes.size - start)
}

/** 与 `tools/omr-corpus/compare.py` 的 `read_omr` 同口径的 PAGE + NOTE TSV（从内部 Score 导出）。 */
internal fun omrTsv(pageId: String, score: Score, elapsedMs: Long): String {
    val notes = ArrayList<ScoreEventRow>()
    for (measure in score.measures.sortedBy { it.measure_index }) {
        val events = measure.voices
            .flatMap { v -> v.events.map { v to it } }
            .filter { !it.second.is_rest }
            .sortedWith(
                compareBy({ it.second.onset_tick }, { it.second.voice_index }, { it.second.note_id }),
            )
        for ((_, e) in events) {
            val beats = e.duration_tick.toDouble() / score.ticks_per_quarter
            val rhythm = when {
                abs(beats - 4.0) < 0.001 -> "WHOLE"
                abs(beats - 2.0) < 0.001 -> "HALF"
                abs(beats - 1.0) < 0.001 -> "QUARTER"
                else -> "EIGHTH_OR_SHORTER"
            }
            notes += ScoreEventRow(
                measure = measure.measure_index,
                midi = e.pitch_midi ?: -1,
                step = e.step?.name ?: "?",
                octave = e.octave ?: -1,
                alter = e.alter ?: 0,
                rhythm = rhythm,
                quarterBeats = beats,
            )
        }
    }
    val rhythmCounts = notes.groupingBy { it.rhythm }.eachCount().toSortedMap().toString()
    val sb = StringBuilder()
    sb.append(
        listOf(
            "PAGE",
            pageId,
            "0",
            "0",
            elapsedMs.toString(),
            "0",
            "0",
            notes.size.toString(),
            "0",
            "0",
            "0",
            "false",
            "0.000",
            "homr-via-jvm",
            "",
            rhythmCounts,
            "{}",
            "{}",
        ).joinToString("\t"),
    ).append("\n")
    sb.append(
        "NOTE\tpage\tindex\tmeasureIndex\tsoundingMidi\tstep\toctave\talter\trhythmValue\tsystemIndex\tquarterBeats\n",
    )
    notes.forEachIndexed { i, n ->
        sb.append(
            listOf(
                "NOTE",
                pageId,
                i.toString(),
                n.measure.toString(),
                n.midi.toString(),
                n.step,
                n.octave.toString(),
                n.alter.toString(),
                n.rhythm,
                "0",
                "%.4f".format(java.util.Locale.US, n.quarterBeats),
            ).joinToString("\t"),
        ).append("\n")
    }
    return sb.toString()
}

private data class ScoreEventRow(
    val measure: Int,
    val midi: Int,
    val step: String,
    val octave: Int,
    val alter: Int,
    val rhythm: String,
    val quarterBeats: Double,
)
