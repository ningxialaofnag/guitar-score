package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.AnthropicModelTransport
import com.guitarscore.core.llmomr.Base64Encoder
import com.guitarscore.core.llmomr.DraftAttributes
import com.guitarscore.core.llmomr.EvidenceCropper
import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.HttpWireResponse
import com.guitarscore.core.llmomr.HttpWireTransport
import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue
import com.guitarscore.core.llmomr.LlmRecognitionEngine
import com.guitarscore.core.llmomr.ModelConfig
import com.guitarscore.core.llmomr.ModelImage
import com.guitarscore.core.llmomr.ModelTransport
import com.guitarscore.core.llmomr.NormalizedRect
import com.guitarscore.core.llmomr.OpenAiCompatibleTransport
import com.guitarscore.core.llmomr.PagePreprocessor
import com.guitarscore.core.llmomr.PageRecognitionInput
import com.guitarscore.core.llmomr.PreparedGrayPage
import com.guitarscore.core.llmomr.ReasoningEffort
import com.guitarscore.core.llmomr.RecognitionOutcome
import com.guitarscore.core.llmomr.RecognitionStatus
import com.guitarscore.core.llmomr.SystemSource
import kotlin.math.roundToInt

/** 由平台从应用私有 Documents/files 目录读取 llm-provider.json；不把 token 编译进仓库。 */
expect fun readLlmProviderConfigText(): String?
/** 写回同一份应用私有配置（V21-012 设置页）；只落本机，不写日志/证据/备份。 */
expect fun writeLlmProviderConfigText(text: String): Boolean
expect fun encodeBase64Llm(bytes: ByteArray): String
expect suspend fun platformPostJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse
expect fun encodeGrayJpegLlm(gray: GrayImage, quality: Int): ByteArray
expect fun saveLlmRunEvidenceJson(pageIndex: Int, json: String): String?

internal fun parseLlmModelConfig(text: String): ModelConfig {
    val o = JsonObj.of(Json.parse(text))
    fun effort(name: String, default: ReasoningEffort) = when (o.strOrNull(name) ?: default.wire) {
        "off" -> ReasoningEffort.OFF; "low" -> ReasoningEffort.LOW; "high" -> ReasoningEffort.HIGH; "max" -> ReasoningEffort.MAX
        else -> error("$name 配置了不支持的推理强度")
    }
    val headers = LinkedHashMap<String, String>()
    o.objOrNull("extra_headers")?.let { h -> for (k in h.keys()) h.strOrNull(k)?.let { headers[k] = it } }
    val protocol = (o.strOrNull("protocol") ?: "anthropic").lowercase()
    require(protocol in setOf("anthropic", "openai")) { "不支持的模型 protocol：$protocol（只支持 anthropic / openai）" }
    val defaultAuthHeader = if (protocol == "openai") "Authorization" else "x-api-key"
    val defaultAuthPrefix = if (protocol == "openai") "Bearer " else ""
    val extraBody = when (val raw = o.raw("extra_body")) {
        null, JsonValue.Null -> null
        is JsonValue.Obj -> raw
        else -> error("extra_body 必须是 JSON 对象（供应商特有请求字段）")
    }
    val token = o.strOrNull("token")?.takeIf { it.isNotBlank() }
        ?: error("llm-provider.json 缺少 token（只放在应用私有文件，不入库）")
    return ModelConfig(
        endpoint = o.str("endpoint").trimEnd('/'), model = o.strOrNull("model") ?: "deepseek-flash",
        protocol = protocol,
        authHeader = o.strOrNull("auth_header") ?: defaultAuthHeader,
        authPrefix = o.strOrNull("auth_prefix") ?: defaultAuthPrefix,
        token = token, extraHeaders = headers,
        extraBody = extraBody, sendReasoningEffort = o.bool("send_reasoning_effort", false),
        initialEffort = effort("effort_initial", ReasoningEffort.HIGH),
        reviewEffort = effort("effort_review", ReasoningEffort.HIGH),
        finalEffort = effort("effort_final", ReasoningEffort.MAX),
        maxTokens = o.intOrNull("max_tokens") ?: 30_000,
        temperature = (o.raw("temperature") as? JsonValue.Num)?.value ?: 0.0,
        requestTimeoutMs = ((o.raw("request_timeout_ms") as? JsonValue.Num)?.value ?: 600_000.0).toLong(),
        maxRepairRounds = o.intOrNull("max_repair_rounds") ?: 3,
        maxParseRetries = o.intOrNull("max_parse_retries") ?: 1,
    )
}

internal fun currentLlmModelConfig(): ModelConfig =
    parseLlmModelConfig(readLlmProviderConfigText() ?: error(
        "尚未配置识别模型。请在应用私有目录放置 llm-provider.json（endpoint/model/auth_header/token 与推理档配置）。",
    ))

private object PlatformHttp : HttpWireTransport {
    override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
        platformPostJson(url, headers, body, timeoutMs)
}

internal fun currentLlmTransport(config: ModelConfig = currentLlmModelConfig()): ModelTransport {
    val base64 = Base64Encoder(::encodeBase64Llm)
    return when (config.protocol) {
        "openai" -> OpenAiCompatibleTransport(PlatformHttp, base64)
        else -> AnthropicModelTransport(PlatformHttp, base64)
    }
}

internal fun rgbToGray(width: Int, height: Int, rgb: ByteArray): GrayImage {
    require(rgb.size >= width * height * 3)
    val out = ByteArray(width * height)
    var s = 0; var d = 0
    while (d < out.size) {
        val r = rgb[s].toInt() and 255; val g = rgb[s + 1].toInt() and 255; val b = rgb[s + 2].toInt() and 255
        out[d] = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255).toByte()
        s += 3; d++
    }
    return GrayImage(width, height, out)
}

private class AppEvidenceCropper(private val prepared: PreparedGrayPage) : EvidenceCropper {
    override fun crop(systemIndex: Int, rect: NormalizedRect?, label: String): ModelImage? {
        val g = runCatching { prepared.cropEvidence(systemIndex, rect) }.getOrNull() ?: return null
        val safe = label.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        return ModelImage(safe, "image/jpeg", encodeGrayJpegLlm(g, 95), g.width, g.height)
    }
}

/** 产品识别入口调用：解码后的整页图 → 校正/裁切/分行 → 程序化大模型闭环。 */
internal suspend fun recognizeWithLlm(
    title: String,
    width: Int, height: Int, rgb: ByteArray,
    firstMeasure: Int = 1,
    initialAttributes: DraftAttributes? = null,
    onProgress: (String) -> Unit = {},
): RecognitionOutcome {
    onProgress("预处理：校正、裁切、分行")
    val gray = rgbToGray(width, height, rgb)
    val prepared = PagePreprocessor.prepare(gray)
    onProgress("预处理完成：${prepared.systems.size} 个系统 · 斜 ${prepared.skewDegrees}°")
    val systems = ArrayList<SystemSource>()
    for (s in prepared.systems) {
        val w = s.gray.width; val h = s.gray.height
        val pad = s.index.toString().padStart(2, '0')
        val full = ModelImage("s${pad}-full", "image/jpeg", encodeGrayJpegLlm(s.gray, 95), w, h)
        val left = ModelImage("s${pad}-left", "image/jpeg", encodeGrayJpegLlm(s.gray.crop(0, 0, (w * 0.58).toInt(), h), 95), (w * 0.58).toInt(), h)
        val right = ModelImage("s${pad}-right", "image/jpeg", encodeGrayJpegLlm(s.gray.crop((w * 0.42).toInt(), 0, w, h), 95), w - (w * 0.42).toInt(), h)
        systems += SystemSource(s.index, listOf(full, left, right))
    }
    val cfg = currentLlmModelConfig()
    val outcome = LlmRecognitionEngine(cfg, currentLlmTransport(cfg), onProgress).recognize(
        PageRecognitionInput(title, 0, firstMeasure, initialAttributes, systems, AppEvidenceCropper(prepared)),
    )
    if (outcome.status != RecognitionStatus.ACCEPTED || outcome.musicXml == null) {
        error("识别未通过程序校验/独立复核：${outcome.validation.blocking.joinToString("；") { it.message }.take(240)}")
    }
    runCatching { saveLlmRunEvidenceJson(0, outcomeEvidenceJson(cfg, outcome, prepared)) }
    return outcome
}

/** 应用内保存完整调用链（不含 token）：阶段、模型/推理档、图 id、prompt、响应、usage、耗时、校验/改动。 */
private fun outcomeEvidenceJson(cfg: ModelConfig, outcome: RecognitionOutcome, prepared: PreparedGrayPage): String {
    val calls = outcome.traces.map { t ->
        JsonValue.Obj(linkedMapOf(
            "stage" to JsonValue.Str(t.stage), "round" to JsonValue.Num(t.round.toDouble()), "system_index" to JsonValue.Num(t.systemIndex.toDouble()),
            "model" to JsonValue.Str(t.model), "reasoning_effort" to JsonValue.Str(t.effort.wire),
            "request_system" to JsonValue.Str(t.requestSystem), "request_user" to JsonValue.Str(t.requestUser),
            "image_ids" to JsonValue.Arr(t.imageIds.map { JsonValue.Str(it) }),
            "response_text" to JsonValue.Str(t.responseText), "thinking" to JsonValue.Str(t.thinking),
            "usage" to JsonValue.Obj(linkedMapOf(
                "input_tokens" to JsonValue.Num(t.usage.inputTokens.toDouble()), "output_tokens" to JsonValue.Num(t.usage.outputTokens.toDouble()),
                "cache_read_tokens" to JsonValue.Num(t.usage.cacheReadTokens.toDouble()), "reasoning_tokens" to JsonValue.Num(t.usage.reasoningTokens.toDouble()),
            )), "latency_ms" to JsonValue.Num(t.latencyMs.toDouble()), "request_id" to JsonValue.Str(t.requestId),
            "parsed" to JsonValue.Bool(t.parsed),
        ))
    }
    val issues = outcome.validation.issues.map { i ->
        JsonValue.Obj(linkedMapOf("code" to JsonValue.Str(i.code), "message" to JsonValue.Str(i.message),
            "measure" to (i.measure?.let { JsonValue.Num(it.toDouble()) } ?: JsonValue.Null)))
    }
    val root = JsonValue.Obj(linkedMapOf(
        "round" to JsonValue.Str("R213"), "page_index" to JsonValue.Num(0.0), "status" to JsonValue.Str(outcome.status.name),
        "model" to JsonValue.Obj(linkedMapOf("model" to JsonValue.Str(cfg.model), "effort_initial" to JsonValue.Str(cfg.initialEffort.wire),
            "effort_review" to JsonValue.Str(cfg.reviewEffort.wire), "effort_final" to JsonValue.Str(cfg.finalEffort.wire))),
        "preprocess" to JsonValue.Obj(linkedMapOf("skew_deg" to JsonValue.Num(prepared.skewDegrees),
            "systems" to JsonValue.Num(prepared.systems.size.toDouble()), "score_bbox" to JsonValue.Arr(prepared.scoreBbox.map { JsonValue.Num(it.toDouble()) }))),
        "calls" to JsonValue.Arr(calls), "validation_issues" to JsonValue.Arr(issues),
        "changes" to JsonValue.Arr(outcome.changes.map { it.toJson() }),
        "final_musicxml" to (outcome.musicXml?.let { JsonValue.Str(it) } ?: JsonValue.Null),
    ))
    return Json.stringify(root)
}
