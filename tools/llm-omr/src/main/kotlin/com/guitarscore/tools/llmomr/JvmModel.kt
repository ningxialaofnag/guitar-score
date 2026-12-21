package com.guitarscore.tools.llmomr

import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue
import com.guitarscore.core.llmomr.ModelConfig
import com.guitarscore.core.llmomr.ModelRequest
import com.guitarscore.core.llmomr.ModelResponse
import com.guitarscore.core.llmomr.ModelTransport
import com.guitarscore.core.llmomr.ModelUsage
import com.guitarscore.core.llmomr.AnthropicModelTransport
import com.guitarscore.core.llmomr.Base64Encoder
import com.guitarscore.core.llmomr.HttpWireResponse
import com.guitarscore.core.llmomr.HttpWireTransport
import com.guitarscore.core.llmomr.OpenAiCompatibleTransport
import com.guitarscore.core.llmomr.ReasoningEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64

data class Pricing(val inputPerMillion: Double = 0.15, val outputPerMillion: Double = 0.60, val cacheReadPerMillion: Double = 0.003) {
    fun estimate(usage: ModelUsage): Double =
        (usage.inputTokens * inputPerMillion + usage.outputTokens * outputPerMillion + usage.cacheReadTokens * cacheReadPerMillion) / 1_000_000.0
}

fun loadModelConfig(path: Path): Pair<ModelConfig, Pricing> {
    val o = JsonObj.of(Json.parse(Files.readString(path)))
    fun effort(name: String, default: ReasoningEffort) = when (o.strOrNull(name) ?: default.wire) {
        "off" -> ReasoningEffort.OFF; "low" -> ReasoningEffort.LOW; "high" -> ReasoningEffort.HIGH; "max" -> ReasoningEffort.MAX
        else -> error("$name 非法推理强度")
    }
    val extra = HashMap<String, String>()
    o.objOrNull("extra_headers")?.let { obj ->
        for (k in obj.keys()) obj.strOrNull(k)?.let { extra[k] = it }
    }
    val token = o.strOrNull("token")?.takeIf { it.isNotBlank() } ?: System.getenv("GUITAR_SCORE_LLM_TOKEN") ?: ""
    val protocol = (o.strOrNull("protocol") ?: "anthropic").lowercase()
    require(protocol in setOf("anthropic", "openai")) { "不支持的模型 protocol：$protocol" }
    val extraBody = when (val raw = o.raw("extra_body")) {
        null, JsonValue.Null -> null
        is JsonValue.Obj -> raw
        else -> error("extra_body 必须是 JSON 对象")
    }
    val cfg = ModelConfig(
        endpoint = o.str("endpoint").trimEnd('/'),
        model = o.strOrNull("model") ?: "deepseek-flash",
        protocol = protocol,
        authHeader = o.strOrNull("auth_header") ?: if (protocol == "openai") "Authorization" else "x-api-key",
        authPrefix = o.strOrNull("auth_prefix") ?: if (protocol == "openai") "Bearer " else "",
        token = token,
        extraHeaders = extra,
        extraBody = extraBody,
        sendReasoningEffort = o.bool("send_reasoning_effort", false),
        initialEffort = effort("effort_initial", ReasoningEffort.HIGH),
        reviewEffort = effort("effort_review", ReasoningEffort.HIGH),
        finalEffort = effort("effort_final", ReasoningEffort.MAX),
        maxTokens = o.intOrNull("max_tokens") ?: 12_000,
        temperature = (o.raw("temperature") as? JsonValue.Num)?.value ?: 0.0,
        requestTimeoutMs = ((o.raw("request_timeout_ms") as? JsonValue.Num)?.value ?: 300_000.0).toLong(),
        maxRepairRounds = o.intOrNull("max_repair_rounds") ?: 3,
        maxParseRetries = o.intOrNull("max_parse_retries") ?: 1,
    )
    val priceObj = o.objOrNull("pricing")
    val pricing = Pricing(
        inputPerMillion = (priceObj?.raw("input_per_million") as? JsonValue.Num)?.value ?: 0.15,
        outputPerMillion = (priceObj?.raw("output_per_million") as? JsonValue.Num)?.value ?: 0.60,
        cacheReadPerMillion = (priceObj?.raw("cache_read_per_million") as? JsonValue.Num)?.value ?: 0.003,
    )
    return cfg to pricing
}

private class JvmHttpWireTransport : HttpWireTransport {
    private val client: java.net.http.HttpClient = java.net.http.HttpClient.newBuilder()
        .connectTimeout(java.time.Duration.ofSeconds(30))
        .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build()

    override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
        withContext(Dispatchers.IO) {
            val builder = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                .timeout(java.time.Duration.ofMillis(timeoutMs))
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body))
            for ((k, v) in headers) builder.header(k, v)
            val response = try {
                client.send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
            } catch (t: Throwable) {
                throw com.guitarscore.core.llmomr.ModelFailure(
                    "TRANSPORT", "模型请求失败：${t.message ?: t::class.simpleName}", retryable = true,
                )
            }
            HttpWireResponse(response.statusCode(), response.body())
        }
}

/**
 * CLI 传输：按 config.protocol 委托给共享 Anthropic / OpenAI 兼容实现（V21-011），
 * 不再在此复制一份协议解析。JVM HTTP/Base64 只是平台适配。
 */
class JvmModelTransport : ModelTransport {
    private val http = JvmHttpWireTransport()
    private val base64 = Base64Encoder { bytes -> Base64.getEncoder().encodeToString(bytes) }
    private val anthropic = AnthropicModelTransport(http, base64)
    private val openAi = OpenAiCompatibleTransport(http, base64)

    override suspend fun send(config: ModelConfig, request: ModelRequest): ModelResponse =
        when (config.protocol) {
            "openai" -> openAi.send(config, request)
            else -> anthropic.send(config, request)
        }
}
