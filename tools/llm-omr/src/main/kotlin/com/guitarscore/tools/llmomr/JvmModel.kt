package com.guitarscore.tools.llmomr

import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue
import com.guitarscore.core.llmomr.ModelConfig
import com.guitarscore.core.llmomr.ModelFailure
import com.guitarscore.core.llmomr.ModelImage
import com.guitarscore.core.llmomr.ModelRequest
import com.guitarscore.core.llmomr.ModelResponse
import com.guitarscore.core.llmomr.ModelTransport
import com.guitarscore.core.llmomr.ModelUsage
import com.guitarscore.core.llmomr.ReasoningEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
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
    val cfg = ModelConfig(
        endpoint = o.str("endpoint").trimEnd('/'),
        model = o.strOrNull("model") ?: "deepseek-flash",
        authHeader = o.strOrNull("auth_header") ?: "x-api-key",
        authPrefix = o.strOrNull("auth_prefix") ?: "",
        token = token,
        extraHeaders = extra,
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

class JvmModelTransport : ModelTransport {
    private val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NEVER).build()

    override suspend fun send(config: ModelConfig, request: ModelRequest): ModelResponse = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        val content = ArrayList<JsonValue>()
        for (im in request.images) {
            content += JsonValue.Obj(linkedMapOf(
                "type" to JsonValue.Str("image"),
                "source" to JsonValue.Obj(linkedMapOf(
                    "type" to JsonValue.Str("base64"),
                    "media_type" to JsonValue.Str(im.mediaType),
                    "data" to JsonValue.Str(Base64.getEncoder().encodeToString(im.bytes)),
                )),
            ))
        }
        content += JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("text"), "text" to JsonValue.Str(request.userText)))
        val bodyMap = linkedMapOf<String, JsonValue>(
            "model" to JsonValue.Str(request.model),
            "stream" to JsonValue.Bool(false),
            "max_tokens" to JsonValue.Num(request.maxTokens.toDouble()),
            "system" to JsonValue.Str(request.system),
            "messages" to JsonValue.Arr(listOf(JsonValue.Obj(linkedMapOf(
                "role" to JsonValue.Str("user"), "content" to JsonValue.Arr(content),
            )))),
        )
        if (request.temperature > 0.0) bodyMap["temperature"] = JsonValue.Num(request.temperature)
        if (request.effort == ReasoningEffort.OFF) {
            bodyMap["thinking"] = JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("disabled")))
        } else {
            bodyMap["thinking"] = JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("enabled")))
            bodyMap["output_config"] = JsonValue.Obj(linkedMapOf("effort" to JsonValue.Str(request.effort.wire)))
        }
        val url = if (config.endpoint.endsWith("/v1")) "${config.endpoint}/messages" else "${config.endpoint}/v1/messages"
        val builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMillis(config.requestTimeoutMs))
            .header("content-type", "application/json")
            .header("accept", "application/json")
            .header("anthropic-version", "2023-06-01")
            .POST(HttpRequest.BodyPublishers.ofString(Json.stringify(JsonValue.Obj(bodyMap))))
        if (config.token.isNotBlank()) builder.header(config.authHeader, if (config.authPrefix.isBlank()) config.token else config.authPrefix + config.token)
        for ((k, v) in config.extraHeaders) builder.header(k, v)
        val response = try {
            client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        } catch (t: Throwable) {
            throw ModelFailure("TRANSPORT", "模型请求失败：${t.message ?: t::class.simpleName}", retryable = true)
        }
        val latency = (System.nanoTime() - started) / 1_000_000
        val raw = response.body()
        if (response.statusCode() !in 200..299) {
            val detail = runCatching {
                val o = JsonObj.of(Json.parse(raw))
                val err = o.objOrNull("error")
                err?.strOrNull("message") ?: raw.take(500)
            }.getOrDefault(raw.take(500))
            throw ModelFailure(
                "HTTP_${response.statusCode()}", "模型端点返回 HTTP ${response.statusCode()}：${detail.take(800)}",
                retryable = response.statusCode() == 429 || response.statusCode() >= 500,
            )
        }
        val root = try { JsonObj.of(Json.parse(raw)) } catch (t: Throwable) {
            throw ModelFailure("BAD_RESPONSE", "模型端点返回非 JSON：${raw.take(300)}", retryable = true)
        }
        val text = StringBuilder(); val thinking = StringBuilder()
        for (v in root.arr("content")) {
            val block = JsonObj.of(v, "$.content[]")
            when (block.strOrNull("type")) {
                "text" -> text.append(block.strOrNull("text") ?: "")
                "thinking" -> thinking.append(block.strOrNull("thinking") ?: "")
            }
        }
        val usageObj = root.objOrNull("usage")
        val usage = ModelUsage(
            inputTokens = usageObj?.intOrNull("input_tokens") ?: 0,
            outputTokens = usageObj?.intOrNull("output_tokens") ?: 0,
            cacheReadTokens = usageObj?.intOrNull("cache_read_input_tokens") ?: 0,
            cacheWriteTokens = usageObj?.intOrNull("cache_creation_input_tokens") ?: 0,
            reasoningTokens = usageObj?.objOrNull("output_tokens_details")?.intOrNull("thinking_tokens") ?: 0,
        )
        ModelResponse(
            text = text.toString(), thinking = thinking.toString(), usage = usage,
            stopReason = root.strOrNull("stop_reason") ?: "", requestId = root.strOrNull("id") ?: "", latencyMs = latency,
        )
    }
}
