package com.guitarscore.tools.recognitioncli

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readBytes

/**
 * V21-004：固定夹具的离线回放基线。
 *
 * 只读夹具的 truth.json 与 results 目录内的 .json，不调用模型、不联网、
 * 不读取或写入产品曲库。哈希、评分和输出都来自同一次读入的字节；不记录绝对路径或时间，
 * 因此同一夹具的相同字节在任意目录、任意时刻回放都得到同一个 baseline_sha256。
 */
internal const val REPLAY_BASELINE_SCHEMA = "recognition.replay_baseline/1.0"
internal const val REPLAY_BASELINE_SCOPE = "printed_pitched_notehead_sequence_only"
internal const val REPLAY_TOOL_VERSION = "V21-004/1.0"

internal data class ReplayInput(
    val logicalName: String,
    val byteLength: Int,
    val sha256: String,
)

internal data class ReplayBaseline(
    val truth: ReplayInput,
    val results: List<ReplayInput>,
    val evidenceSha256: String,
    val benchmarkReportSha256: String,
    val baselineSha256: String,
    val json: String,
)

private data class FixtureBytes(
    val truth: ByteArray,
    val results: Map<String, ByteArray>,
)

/** 返回一个不可变回放基线；不修改夹具，不改任何产品状态。 */
internal fun buildReplayBaseline(fixtureDir: Path): ReplayBaseline {
    require(fixtureDir.isDirectory()) { "--fixture 不存在或不是目录：$fixtureDir" }
    val fixture = readFixtureBytes(fixtureDir)
    return buildReplayBaselineFromBytes(fixture.truth, fixture.results)
}

private fun readFixtureBytes(fixtureDir: Path): FixtureBytes {
    val truthPath = fixtureDir.resolve("truth.json")
    require(truthPath.isRegularFile()) { "回放夹具缺少 truth.json：$fixtureDir" }
    val resultsDir = fixtureDir.resolve("results")
    require(resultsDir.isDirectory()) { "回放夹具缺少 results 目录：$fixtureDir" }
    val truth = truthPath.readBytes()
    val results = linkedMapOf<String, ByteArray>()
    Files.list(resultsDir).use { stream ->
        val names = stream.filter { it.isRegularFile() && it.name.endsWith(".json") }
            .map { it.name }
            .sorted()
            .toList()
        for (name in names) results[name] = resultsDir.resolve(name).readBytes()
    }
    return FixtureBytes(truth, results)
}

internal fun buildReplayBaselineFromBytes(
    truthBytes: ByteArray,
    resultFiles: Map<String, ByteArray>,
): ReplayBaseline {
    val sortedResults = resultFiles.toSortedMap()
    val truthSha = sha256Hex(truthBytes)
    val truthInfo = ReplayInput("truth.json", truthBytes.size, truthSha)
    val resultInfos = sortedResults.map { (name, bytes) ->
        ReplayInput("results/$name", bytes.size, sha256Hex(bytes))
    }
    // 评分与输入哈希使用同一份内存字节，避免“哈希 A、评分 B”。
    val report = scorePitchReportFromBytes(
        truthText = String(truthBytes, Charsets.UTF_8),
        truthSha256 = truthSha,
        truthFileName = "truth.json",
        resultFiles = sortedResults,
    )
    val reportSha = sha256Hex(report.toByteArray(Charsets.UTF_8))
    val evidenceMaterial = buildString {
        append("recognition-replay-evidence/1\n")
        append("truth\t").append(truthInfo.logicalName).append('\t')
            .append(truthInfo.byteLength).append('\t').append(truthInfo.sha256).append('\n')
        for (r in resultInfos) {
            append("result\t").append(r.logicalName).append('\t')
                .append(r.byteLength).append('\t').append(r.sha256).append('\n')
        }
    }
    val evidenceSha = sha256Hex(evidenceMaterial.toByteArray(Charsets.UTF_8))
    val baselineSha = sha256Hex(
        ("recognition-replay-baseline/1\n$REPLAY_TOOL_VERSION\n$evidenceSha\n$reportSha\n")
            .toByteArray(Charsets.UTF_8),
    )
    val json = encodeReplayBaseline(truthInfo, resultInfos, evidenceSha, reportSha, baselineSha, report)
    return ReplayBaseline(truthInfo, resultInfos, evidenceSha, reportSha, baselineSha, json)
}

private fun encodeReplayBaseline(
    truth: ReplayInput,
    results: List<ReplayInput>,
    evidenceSha256: String,
    reportSha256: String,
    baselineSha256: String,
    benchmarkReport: String,
): String = buildString {
    append("{\n")
    append("  \"schema_version\": \"").append(REPLAY_BASELINE_SCHEMA).append("\",\n")
    append("  \"scope\": \"").append(REPLAY_BASELINE_SCOPE).append("\",\n")
    append("  \"k1_claim\": false,\n")
    append("  \"tool_version\": \"").append(REPLAY_TOOL_VERSION).append("\",\n")
    append("  \"fixture\": {\n")
    append("    \"truth\": ").append(encodeInput(truth)).append(",\n")
    append("    \"results\": [")
    results.forEachIndexed { i, r -> if (i > 0) append(", "); append(encodeInput(r)) }
    append("]\n")
    append("  },\n")
    append("  \"evidence_sha256\": \"").append(evidenceSha256).append("\",\n")
    append("  \"benchmark_report_sha256\": \"").append(reportSha256).append("\",\n")
    append("  \"baseline_sha256\": \"").append(baselineSha256).append("\",\n")
    append("  \"benchmark_report\": ").append(benchmarkReport.trimEnd()).append('\n')
    append("}\n")
}

private fun encodeInput(input: ReplayInput): String =
    "{\"logical_name\": \"${input.logicalName}\", \"byte_length\": ${input.byteLength}, " +
        "\"sha256\": \"${input.sha256}\"}"

/**
 * 写出基线。已有同字节文件幂等返回；已有不同内容拒绝覆盖，防止把失败结果硬改成新基线。
 * 调用方显式给路径才写；不会创建/修改产品曲库或其他目录。
 */
internal fun writeReplayBaseline(output: Path, baseline: ReplayBaseline) {
    val target = output.absolute()
    require(!target.exists() || target.isRegularFile()) { "--output 不是普通文件路径：$target" }
    val bytes = baseline.json.toByteArray(Charsets.UTF_8)
    if (target.exists()) {
        if (target.readBytes().contentEquals(bytes)) return
        error("拒绝覆盖已有不同回放基线：$target（请换输出路径，不修改旧基线）")
    }
    target.parent?.let { Files.createDirectories(it) }
    try {
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    } catch (e: java.nio.file.FileAlreadyExistsException) {
        if (!target.isRegularFile() || !target.readBytes().contentEquals(bytes)) throw e
    }
}

/** 给定基线文件必须与当前固定夹具的规范化输出逐字节相同；只读校验，不写 expected。 */
internal fun requireExpectedReplayBaseline(expected: Path, baseline: ReplayBaseline) {
    require(expected.isRegularFile()) { "--expect 不存在或不是普通文件：$expected" }
    val expectedBytes = expected.readBytes()
    val actualBytes = baseline.json.toByteArray(Charsets.UTF_8)
    if (!expectedBytes.contentEquals(actualBytes)) {
        error(
            "回放基线与 --expect 不一致（expected_sha256=${sha256Hex(expectedBytes)}, " +
                "actual_baseline_sha256=${baseline.baselineSha256}）",
        )
    }
}

private data class ReplayArgs(
    val fixture: Path,
    val output: Path?,
    val expect: Path?,
)

private fun replayUsage(): String =
    "recognition-cli replay-baseline --fixture <目录> [--output <baseline.json>] [--expect <baseline.json>]\n" +
        "  夹具目录只读：truth.json 与 results/<system_id>.json；离线、确定性、不调用模型、不写产品曲库。\n" +
        "  --output 写新基线（已有同字节幂等，不同内容拒绝覆盖）；--expect 校验已有基线。"

private fun parseReplayArgs(args: Array<String>): ReplayArgs {
    var fixture: String? = null
    var output: String? = null
    var expect: String? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--fixture" -> fixture = args.getOrNull(++i) ?: error("缺少 --fixture 的值\n${replayUsage()}")
            "--output", "-o" -> output = args.getOrNull(++i) ?: error("缺少 --output 的值\n${replayUsage()}")
            "--expect" -> expect = args.getOrNull(++i) ?: error("缺少 --expect 的值\n${replayUsage()}")
            "--help", "-h" -> { println(replayUsage()); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n${replayUsage()}")
        }
        i++
    }
    require(fixture != null) { "缺少 --fixture\n${replayUsage()}" }
    return ReplayArgs(
        fixture = Path.of(fixture).absolute(),
        output = output?.let { Path.of(it).absolute() },
        expect = expect?.let { Path.of(it).absolute() },
    )
}

internal fun runReplayBaseline(args: Array<String>) {
    val a = parseReplayArgs(args)
    val baseline = buildReplayBaseline(a.fixture)
    if (a.expect != null) requireExpectedReplayBaseline(a.expect, baseline)
    if (a.output != null) writeReplayBaseline(a.output, baseline)
    print(baseline.json)
}
