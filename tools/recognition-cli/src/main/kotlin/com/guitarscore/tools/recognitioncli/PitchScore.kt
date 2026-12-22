package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.pitch.PitchDiff
import com.guitarscore.core.recognition.pitch.PitchLineEvaluation
import com.guitarscore.core.recognition.pitch.PitchLineEvaluator
import com.guitarscore.core.recognition.pitch.PitchTruthParser
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.writeText

private data class ScoreArgs(val truth: Path, val resultsDir: Path, val output: Path?)

private fun scoreUsage(): String =
    "recognition-cli score-pitch --truth <truth.json> --results-dir <目录> [--output <report.json>]\n" +
        "  results-dir 内每个已评分系统放一个严格 LineResult JSON，文件名为 <system_id>.json。\n" +
        "  只评“印刷有音高的椭圆符头 + 顺序”子集，不评 K1，也不把未运行的系统算作漏音。"

private fun parseScoreArgs(args: Array<String>): ScoreArgs {
    var truth: String? = null
    var dir: String? = null
    var out: String? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--truth" -> truth = args.getOrNull(++i) ?: error("缺少 --truth 的值\n${scoreUsage()}")
            "--results-dir" -> dir = args.getOrNull(++i) ?: error("缺少 --results-dir 的值\n${scoreUsage()}")
            "--output", "-o" -> out = args.getOrNull(++i) ?: error("缺少 --output 的值\n${scoreUsage()}")
            "--help", "-h" -> { println(scoreUsage()); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n${scoreUsage()}")
        }
        i++
    }
    val truthPath = Path.of(truth ?: error("缺少 --truth\n${scoreUsage()}")).absolute()
    val resultsPath = Path.of(dir ?: error("缺少 --results-dir\n${scoreUsage()}")).absolute()
    if (!truthPath.isRegularFile()) error("真值文件不存在或不是普通文件：$truthPath")
    if (!resultsPath.isDirectory()) error("--results-dir 不存在或不是目录：$resultsPath")
    val outputPath = out?.let { Path.of(it).absolute() }
    if (outputPath != null) {
        if (outputPath.exists() && !outputPath.isRegularFile()) error("--output 不是普通文件路径：$outputPath")
        outputPath.parent?.let { Files.createDirectories(it) }
    }
    return ScoreArgs(truthPath, resultsPath, outputPath)
}

internal fun runScorePitch(args: Array<String>) {
    val a = parseScoreArgs(args)
    val truthBytes = a.truth.readBytes()
    val report = scorePitchReport(String(truthBytes, Charsets.UTF_8), a.resultsDir, sha256Hex(truthBytes))
    if (a.output != null) a.output.writeText(report + "\n", Charsets.UTF_8) else println(report)
}

/**
 * 对固定真值逐行评分。未找到 `<system_id>.json` 只记入 systems_not_run，
 * 绝不把它算成模型漏音；解析失败单列为 invalid_results，也不当作音高错误。
 */
internal fun scorePitchReport(
    truthText: String,
    resultsDir: Path,
    truthSha256: String,
    truthFileName: String? = null,
): String {
    val resultFiles = linkedMapOf<String, ByteArray>()
    resultsDir.toFile().listFiles()
        ?.filter { it.isFile && it.name.endsWith(".json") }
        ?.sortedBy { it.name }
        ?.forEach { resultFiles[it.name] = it.readBytes() }
    return scorePitchReportFromBytes(truthText, truthSha256, truthFileName, resultFiles)
}

/**
 * 已读入内存的字节视图：V21-004 回放必须对“实际参与评分的同一份字节”计哈希，
 * 不能在哈希和评分之间再次从磁盘读取，否则并发改写时基线会绑定到另一份输入。
 * 键是 results 目录下的文件名（如 `p000-s01.json`）；只评其中 `<system_id>.json`。
 */
internal fun scorePitchReportFromBytes(
    truthText: String,
    truthSha256: String,
    truthFileName: String?,
    resultFiles: Map<String, ByteArray>,
): String {
    val truth = PitchTruthParser.parse(truthText)
    val rows = mutableListOf<Row>()
    val notRun = mutableListOf<String>()
    val invalid = mutableListOf<Pair<String, String>>()
    val expectedIds = truth.systems.map { it.systemId }.toSet()
    for (sys in truth.systems) {
        val bytes = resultFiles["${sys.systemId}.json"]
        if (bytes == null) {
            notRun += sys.systemId
            continue
        }
        val parsed = try {
            LineResultParser.parse(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            invalid += sys.systemId to (e.message ?: e::class.simpleName ?: "解析失败")
            continue
        }
        if (parsed.systemId != sys.systemId) {
            invalid += sys.systemId to "结果文件中的 system_id=${parsed.systemId} 与文件名不一致"
            continue
        }
        rows += Row(sys.systemId, parsed.modelId, parsed.modelVersion, parsed.promptVersion,
            PitchLineEvaluator.evaluate(sys.systemId, sys.pitches, parsed))
    }
    val stray = resultFiles.keys
        .filter { it.endsWith(".json") && it.removeSuffix(".json") !in expectedIds }
        .sorted()
    return encodeReport(
        truth.systems.size, truth.systems.sumOf { it.pitches.size }, truth.referenceSha256,
        truthSha256, truthFileName, rows, notRun, invalid, stray,
    )
}

private data class Row(
    val systemId: String,
    val modelId: String,
    val modelVersion: String?,
    val promptVersion: String,
    val e: PitchLineEvaluation,
)

private fun encodeReport(
    systemsTotal: Int,
    truthReferenceTotal: Int,
    referenceSha256: String,
    truthSha256: String,
    truthFileName: String?,
    rows: List<Row>,
    notRun: List<String>,
    invalid: List<Pair<String, String>>,
    stray: List<String>,
): String {
    val sb = StringBuilder()
    sb.append("{\n")
    sb.append("  \"schema\": \"recognition-pitch-benchmark/1.0\",\n")
    sb.append("  \"scope\": \"printed_pitched_notehead_sequence_only\",\n")
    sb.append("  \"k1_claim\": false,\n")
    sb.append("  \"truth_file\": ").append(q(truthFileName)).append(",\n")
    sb.append("  \"truth_file_sha256\": ").append(q(truthSha256)).append(",\n")
    sb.append("  \"reference_transcription_sha256\": ").append(q(referenceSha256)).append(",\n")
    sb.append("  \"summary\": {\n")
    sb.append("    \"systems_total\": ").append(systemsTotal).append(",\n")
    sb.append("    \"systems_scored\": ").append(rows.size).append(",\n")
    sb.append("    \"systems_not_run\": ").append(notRun.size).append(",\n")
    sb.append("    \"invalid_results\": ").append(invalid.size).append(",\n")
    sb.append("    \"reference_notes_total\": ").append(truthReferenceTotal).append(",\n")
    sb.append("    \"reference_notes_in_scored_systems\": ").append(rows.sumOf { it.e.referenceCount }).append(",\n")
    sb.append("    \"candidate_pitched_events\": ").append(rows.sumOf { it.e.candidatePitchedEvents }).append(",\n")
    sb.append("    \"matched\": ").append(rows.sumOf { it.e.matched }).append(",\n")
    sb.append("    \"missing\": ").append(rows.sumOf { it.e.missing }).append(",\n")
    sb.append("    \"extra\": ").append(rows.sumOf { it.e.extra }).append(",\n")
    sb.append("    \"wrong\": ").append(rows.sumOf { it.e.wrong }).append(",\n")
    sb.append("    \"uncertain\": ").append(rows.sumOf { it.e.uncertain }).append(",\n")
    sb.append("    \"invalid_pitched_events\": ").append(rows.sumOf { it.e.invalidPitchedEvents }).append(",\n")
    sb.append("    \"exact_definite_systems\": ").append(rows.count { it.e.exactDefiniteSequence }).append(",\n")
    sb.append("    \"complete\": ").append(rows.size == systemsTotal && invalid.isEmpty()).append("\n")
    sb.append("  },\n")
    sb.append("  \"not_run_system_ids\": ").append(arr(notRun)).append(",\n")
    sb.append("  \"invalid_result_items\": [")
    invalid.forEachIndexed { i, (sid, msg) ->
        if (i > 0) sb.append(", ")
        sb.append("{\"system_id\": ").append(q(sid)).append(", \"error\": ").append(q(msg)).append('}')
    }
    sb.append("],\n")
    sb.append("  \"ignored_result_files\": ").append(arr(stray)).append(",\n")
    sb.append("  \"results\": [\n")
    rows.forEachIndexed { i, r ->
        sb.append("    ").append(encodeRow(r))
        sb.append(if (i < rows.lastIndex) ",\n" else "\n")
    }
    sb.append("  ]\n}\n")
    return sb.toString()
}

private fun encodeRow(r: Row): String {
    val e = r.e
    val sb = StringBuilder()
    sb.append("{\"system_id\": ").append(q(r.systemId))
    sb.append(", \"model_id\": ").append(q(r.modelId))
    sb.append(", \"model_version\": ").append(q(r.modelVersion))
    sb.append(", \"prompt_version\": ").append(q(r.promptVersion))
    sb.append(", \"reference_count\": ").append(e.referenceCount)
    sb.append(", \"candidate_pitched_events\": ").append(e.candidatePitchedEvents)
    sb.append(", \"matched\": ").append(e.matched)
    sb.append(", \"missing\": ").append(e.missing)
    sb.append(", \"extra\": ").append(e.extra)
    sb.append(", \"wrong\": ").append(e.wrong)
    sb.append(", \"uncertain\": ").append(e.uncertain)
    sb.append(", \"invalid_pitched_events\": ").append(e.invalidPitchedEvents)
    sb.append(", \"high_confidence_events\": ").append(e.highConfidenceEvents)
    sb.append(", \"medium_confidence_events\": ").append(e.mediumConfidenceEvents)
    sb.append(", \"low_confidence_events\": ").append(e.lowConfidenceEvents)
    sb.append(", \"line_level_uncertainty_ids\": ").append(arr(e.lineLevelUncertaintyIds))
    sb.append(", \"unknown_event_uncertainty_ids\": ").append(arr(e.unknownEventUncertaintyIds))
    sb.append(", \"exact_definite_sequence\": ").append(e.exactDefiniteSequence)
    sb.append(", \"diffs\": [")
    e.diffs.forEachIndexed { i, d ->
        if (i > 0) sb.append(',')
        sb.append(encodeDiff(d))
    }
    sb.append("]}")
    return sb.toString()
}

private fun encodeDiff(d: PitchDiff): String = buildString {
    append('{')
    append("\"status\": ").append(q(d.status.name.lowercase()))
    append(", \"reference_index\": ").append(d.referenceIndex ?: "null")
    append(", \"candidate_index\": ").append(d.candidateIndex ?: "null")
    append(", \"event_id\": ").append(q(d.eventId))
    append(", \"expected\": ").append(q(d.expected?.token()))
    append(", \"actual\": ").append(q(d.actual?.token()))
    append(", \"confidence\": ").append(d.confidence ?: "null")
    append(", \"uncertainty_ids\": ").append(arr(d.uncertaintyIds))
    append('}')
}

private fun q(s: String?): String = if (s == null) "null" else buildString {
    append('"')
    for (ch in s) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u").append(ch.code.toString(16).padStart(4, '0')) else append(ch)
        }
    }
    append('"')
}

private fun arr(xs: List<String>): String = xs.joinToString(prefix = "[", postfix = "]", separator = ", ") { q(it) }

internal fun sha256Hex(bytes: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
