package com.guitarscore.core.llmomr

data class HttpWireResponse(val status: Int, val body: String)

/** 平台 HTTP 实际实现只需 POST JSON 并返回 status/body；认证头由本类组装。 */
interface HttpWireTransport {
    suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse
}

fun interface Base64Encoder {
    fun encode(bytes: ByteArray): String
}

/** DeepSeek Anthropic Messages 兼容传输；模型名/端点/推理档均实例配置，不写死在业务代码。 */
class AnthropicModelTransport(
    private val http: HttpWireTransport,
    private val base64: Base64Encoder,
) : ModelTransport {
    override suspend fun send(config: ModelConfig, request: ModelRequest): ModelResponse {
        val started = kotlin.time.TimeSource.Monotonic.markNow()
        val content = ArrayList<JsonValue>()
        for (im in request.images) {
            content += JsonValue.Obj(linkedMapOf(
                "type" to JsonValue.Str("image"),
                "source" to JsonValue.Obj(linkedMapOf(
                    "type" to JsonValue.Str("base64"), "media_type" to JsonValue.Str(im.mediaType),
                    "data" to JsonValue.Str(base64.encode(im.bytes)),
                )),
            ))
        }
        content += JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("text"), "text" to JsonValue.Str(request.userText)))
        val body = linkedMapOf<String, JsonValue>(
            "model" to JsonValue.Str(request.model), "stream" to JsonValue.Bool(false),
            "max_tokens" to JsonValue.Num(request.maxTokens.toDouble()), "system" to JsonValue.Str(request.system),
            "messages" to JsonValue.Arr(listOf(JsonValue.Obj(linkedMapOf(
                "role" to JsonValue.Str("user"), "content" to JsonValue.Arr(content),
            )))),
        )
        if (request.temperature > 0.0) body["temperature"] = JsonValue.Num(request.temperature)
        if (request.effort == ReasoningEffort.OFF) {
            body["thinking"] = JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("disabled")))
        } else {
            body["thinking"] = JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("enabled")))
            body["output_config"] = JsonValue.Obj(linkedMapOf("effort" to JsonValue.Str(request.effort.wire)))
        }
        val headers = linkedMapOf<String, String>(
            "content-type" to "application/json", "accept" to "application/json", "anthropic-version" to "2023-06-01",
        )
        headers.putAll(config.extraHeaders)
        if (config.token.isNotBlank()) headers[config.authHeader] = config.authPrefix + config.token
        val url = anthropicMessagesUrl(config.endpoint)
        val wire = http.post(url, headers, Json.stringify(JsonValue.Obj(body)), config.requestTimeoutMs)
        val elapsed = started.elapsedNow().inWholeMilliseconds
        if (wire.status !in 200..299) {
            val detail = runCatching {
                JsonObj.of(Json.parse(wire.body)).objOrNull("error")?.strOrNull("message")
            }.getOrNull() ?: wire.body.take(600)
            throw ModelFailure("HTTP_${wire.status}", "模型端点返回 HTTP ${wire.status}：${detail.take(800)}", retryable = wire.status == 429 || wire.status >= 500)
        }
        val root = try { JsonObj.of(Json.parse(wire.body)) } catch (t: Throwable) {
            throw ModelFailure("BAD_RESPONSE", "模型端点返回非 JSON：${wire.body.take(300)}", retryable = true)
        }
        val text = StringBuilder(); val thinking = StringBuilder()
        for (v in root.arr("content")) {
            val b = JsonObj.of(v)
            when (b.strOrNull("type")) {
                "text" -> text.append(b.strOrNull("text") ?: "")
                "thinking" -> thinking.append(b.strOrNull("thinking") ?: "")
            }
        }
        val u = root.objOrNull("usage")
        val usage = ModelUsage(
            inputTokens = u?.intOrNull("input_tokens") ?: 0,
            outputTokens = u?.intOrNull("output_tokens") ?: 0,
            cacheReadTokens = u?.intOrNull("cache_read_input_tokens") ?: 0,
            cacheWriteTokens = u?.intOrNull("cache_creation_input_tokens") ?: 0,
            reasoningTokens = u?.objOrNull("output_tokens_details")?.intOrNull("thinking_tokens") ?: 0,
        )
        return ModelResponse(
            text = text.toString(), thinking = thinking.toString(), usage = usage,
            stopReason = root.strOrNull("stop_reason") ?: "", requestId = root.strOrNull("id") ?: "", latencyMs = elapsed,
        )
    }
}

fun anthropicMessagesUrl(endpoint: String): String {
    val base = endpoint.trim().trimEnd('/')
    require(base.isNotEmpty()) { "模型 endpoint 不能为空" }
    return when {
        base.endsWith("/v1/messages") -> base
        base.endsWith("/v1") -> "$base/messages"
        else -> "$base/v1/messages"
    }
}
