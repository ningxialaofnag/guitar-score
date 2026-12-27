package com.guitarscore.core.recognition.evidence

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.StageTiming
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.preprocess.Sha256

/**
 * 冻结 `recognition.evidence/1.0` 的确定性 JSON 编码（纯 KMP，无平台序列化库）。
 * 字段名与 `contracts/recognition/schema/recognition-evidence.schema.json` 一致；
 * CorrectionRecord.before/after 的 JSON 允许对象/数组/标量/null，由 [writeAny] 递归输出。
 */
object RecognitionEvidenceJson {
    fun encode(evidence: RecognitionEvidence): String = buildString {
        append('{')
        field("schema_version", evidence.schemaVersion)
        comma(); field("page_index", evidence.pageIndex)
        comma(); field("page_id", evidence.pageId)
        comma(); field("source_hash", evidence.sourceHash)
        comma(); field("preprocess_version", evidence.preprocessVersion)
        comma(); field("cache_policy_version", evidence.cachePolicyVersion)
        comma(); key("calls"); append('[')
        evidence.calls.forEachIndexed { i, c -> if (i > 0) append(','); writeCall(c) }
        append("],")
        key("stage_timings"); append('[')
        evidence.stageTimings.forEachIndexed { i, t -> if (i > 0) append(','); writeStageTiming(t) }
        append("],")
        key("violations"); append('[')
        evidence.violations.forEachIndexed { i, v -> if (i > 0) append(','); writeViolation(v) }
        append("],")
        key("corrections"); append('[')
        evidence.corrections.forEachIndexed { i, c -> if (i > 0) append(','); writeCorrection(c) }
        append("],")
        key("pending_list"); append('[')
        evidence.pendingList.forEachIndexed { i, p -> if (i > 0) append(','); writePending(p) }
        append("],")
        key("totals"); writeTotals(evidence.totals)
        comma(); key("result_json_sha256"); nullableString(evidence.resultJsonSha256)
        append('}')
    }

    fun sha256(evidence: RecognitionEvidence): String = Sha256.hex(encode(evidence).encodeToByteArray())

    private fun StringBuilder.field(name: String, value: String) { key(name); quote(value) }
    private fun StringBuilder.field(name: String, value: Int) { key(name); append(value) }
    private fun StringBuilder.field(name: String, value: Long) { key(name); append(value) }
    private fun StringBuilder.field(name: String, value: Boolean) { key(name); append(if (value) "true" else "false") }
    private fun StringBuilder.key(name: String) { quote(name); append(':') }
    private fun StringBuilder.comma() { append(',') }
    private fun StringBuilder.nullableString(value: String?) { if (value == null) append("null") else quote(value) }
    private fun StringBuilder.nullableNumber(value: Double?) {
        if (value == null) append("null") else appendNumber(value)
    }
    private fun StringBuilder.nullableInt(value: Int?) { if (value == null) append("null") else append(value) }
    private fun StringBuilder.nullableLong(value: Long?) { if (value == null) append("null") else append(value) }

    private fun StringBuilder.writeBox(b: BBox?) {
        if (b == null) { append("null"); return }
        append('['); appendNumber(b.x0); append(','); appendNumber(b.y0); append(',')
        appendNumber(b.x1); append(','); appendNumber(b.y1); append(']')
    }

    private fun StringBuilder.writeCall(c: EvidenceCall) {
        append('{')
        field("attempt_id", c.attemptId)
        comma(); field("stage", c.stage)
        comma(); key("system_id"); nullableString(c.systemId)
        comma(); key("crop_sha256"); nullableString(c.cropSha256)
        comma(); field("model_id", c.modelId)
        comma(); key("model_version"); nullableString(c.modelVersion)
        comma(); field("prompt_version", c.promptVersion)
        comma(); field("prompt_hash", c.promptHash)
        comma(); field("reasoning_effort", c.reasoningEffort)
        comma(); field("params_hash", c.paramsHash)
        comma(); field("cache_key", c.cacheKey)
        comma(); field("cache_hit", c.cacheHit)
        comma(); field("started_at", c.startedAt)
        comma(); field("latency_ms", c.latencyMs)
        comma(); field("token_in", c.tokenIn)
        comma(); field("token_out", c.tokenOut)
        comma(); key("cost_usd"); nullableNumber(c.costUsd)
        comma(); field("raw_response_sha256", c.rawResponseSha256)
        comma(); key("stop_reason"); nullableString(c.stopReason)
        comma(); key("error"); nullableString(c.error)
        append('}')
    }

    private fun StringBuilder.writeStageTiming(t: StageTiming) {
        append('{'); field("stage", t.stage); comma(); field("latency_ms", t.latencyMs); append('}')
    }

    private fun StringBuilder.writeViolation(v: Violation) {
        append('{')
        field("schema_version", v.schemaVersion)
        comma(); field("id", v.id)
        comma(); field("code", v.code)
        comma(); field("severity", v.severity)
        comma(); field("page_index", v.pageIndex)
        comma(); field("system_id", v.systemId)
        comma(); key("measure"); nullableInt(v.measure)
        comma(); key("bbox_in_page"); writeBox(v.bboxInPage)
        comma(); field("message", v.message)
        comma(); key("evidence"); append('{')
        key("expected"); writeAny(v.evidence.expected)
        comma(); key("actual"); writeAny(v.evidence.actual)
        comma(); key("details"); nullableString(v.evidence.details)
        append('}')
        append('}')
    }

    private fun StringBuilder.writeCorrection(c: CorrectionRecord) {
        append('{')
        field("correction_id", c.correctionId)
        comma(); field("round", c.round)
        comma(); field("trigger", c.trigger)
        comma(); key("event_id"); nullableString(c.eventId)
        comma(); key("measure"); nullableInt(c.measure)
        comma(); key("bbox_in_page"); writeBox(c.bboxInPage)
        comma(); key("before"); writeAny(c.before)
        comma(); key("after"); writeAny(c.after)
        comma(); field("reason", c.reason)
        comma(); key("evidence_crop_sha256"); nullableString(c.evidenceCropSha256)
        comma(); key("model_id"); nullableString(c.modelId)
        comma(); key("reasoning_effort"); nullableString(c.reasoningEffort)
        comma(); field("applied_at", c.appliedAt)
        comma(); field("revalidation_passed", c.revalidationPassed)
        append('}')
    }

    private fun StringBuilder.writePending(p: PendingItem) {
        append('{')
        field("id", p.id)
        comma(); field("kind", p.kind)
        comma(); key("measure"); nullableInt(p.measure)
        comma(); key("bbox_in_page"); writeBox(p.bboxInPage)
        comma(); field("reason", p.reason)
        comma(); key("detail"); nullableString(p.detail)
        append('}')
    }

    private fun StringBuilder.writeTotals(t: EvidenceTotals) {
        append('{')
        field("wall_ms", t.wallMs)
        comma(); field("calls", t.calls)
        comma(); field("token_in", t.tokenIn)
        comma(); field("token_out", t.tokenOut)
        comma(); key("cost_usd"); nullableNumber(t.costUsd)
        append('}')
    }

    private fun StringBuilder.writeAny(value: Any?) {
        when (value) {
            null -> append("null")
            is String -> quote(value)
            is Boolean -> append(if (value) "true" else "false")
            is Byte, is Short, is Int, is Long -> append(value.toString())
            is Float -> appendNumber(value.toDouble())
            is Double -> appendNumber(value)
            is Map<*, *> -> {
                append('{')
                var first = true
                for ((k, v) in value) {
                    val name = k as? String ?: error("JSON 对象键必须是字符串")
                    if (!first) append(',')
                    first = false
                    quote(name); append(':'); writeAny(v)
                }
                append('}')
            }
            is Iterable<*> -> {
                append('[')
                var first = true
                for (v in value) {
                    if (!first) append(',')
                    first = false
                    writeAny(v)
                }
                append(']')
            }
            else -> error("无法写入 JSON 的值类型：${value::class.simpleName}")
        }
    }

    private fun StringBuilder.appendNumber(d: Double) {
        require(d.isFinite()) { "JSON 不能写非有限数字" }
        append(d.toString())
    }

    private fun StringBuilder.quote(s: String) {
        append('"')
        for (ch in s) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch.code < 0x20) {
                    append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else append(ch)
            }
        }
        append('"')
    }
}

/** 一个可写的确定性证据文件：内容和 SHA-256 一起交付，防止宿主落盘时改坏。 */
data class EvidenceBundleFile(
    val name: String,
    val content: String,
    val sha256: String,
)

/**
 * 最小可携带证据包：evidence.json + 可选最终 result.json + checksums.json。
 * 未写入模型的原始密钥/认证头；调用本身只保留哈希与账目。
 */
data class RecognitionEvidenceBundle(
    val bundleVersion: String,
    val files: List<EvidenceBundleFile>,
    val evidenceSha256: String,
    val resultJsonSha256: String?,
    val lineFingerprint: String,
    val bundleSha256: String,
) {
    fun file(name: String): EvidenceBundleFile? = files.firstOrNull { it.name == name }
}

object RecognitionEvidenceBundleBuilder {
    const val VERSION = "recognition.evidence_bundle/1"

    fun build(
        evidence: RecognitionEvidence,
        line: LineResult,
        resultJson: String? = null,
    ): RecognitionEvidenceBundle {
        val evidenceJson = RecognitionEvidenceJson.encode(evidence)
        val evidenceSha = Sha256.hex(evidenceJson.encodeToByteArray())
        val resultSha = resultJson?.let { Sha256.hex(it.encodeToByteArray()) }
        require(resultSha == evidence.resultJsonSha256) {
            "证据包结果 JSON 哈希与 evidence.result_json_sha256 不一致（证据=${evidence.resultJsonSha256}，实际=$resultSha）"
        }
        val lineFingerprint = lineResultFingerprint(line)
        val checksums = buildString {
            append('{')
            append("\"evidence_sha256\":\"").append(evidenceSha).append("\",")
            append("\"line_fingerprint\":\"").append(lineFingerprint).append("\",")
            append("\"result_sha256\":")
            if (resultSha == null) append("null") else append('"').append(resultSha).append('"')
            append('}')
        }
        val files = mutableListOf<EvidenceBundleFile>()
        files += EvidenceBundleFile("evidence.json", evidenceJson, evidenceSha)
        if (resultJson != null && resultSha != null) files += EvidenceBundleFile("result.json", resultJson, resultSha)
        files += EvidenceBundleFile("checksums.json", checksums, Sha256.hex(checksums.encodeToByteArray()))
        val bundleMaterial = buildString {
            append(VERSION).append('\n')
            for (f in files) append(f.name).append(':').append(f.sha256).append('\n')
        }
        return RecognitionEvidenceBundle(
            bundleVersion = VERSION,
            files = files,
            evidenceSha256 = evidenceSha,
            resultJsonSha256 = resultSha,
            lineFingerprint = lineFingerprint,
            bundleSha256 = Sha256.hex(bundleMaterial.encodeToByteArray()),
        )
    }
}
