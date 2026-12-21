package com.guitarscore.core.llmomr

/**
 * OpenAI 兼容 Chat Completions 传输（V21-011）。
 * 适用于 GLM / 火山引擎豆包等兼容端点：endpoint 填到版本根（如 .../api/paas/v4、.../api/v3），
 * 也接受完整 .../chat/completions；认证默认 Bearer，供应商特有参数用 extra_body 配置。
 *
 * 注意：只有 config.sendReasoningEffort=true 才发送 reasoning_effort；不支持该字段的供应商
 * 应保持 false，并在 extra_body 填其原生开关（如 thinking）。配置的 effort 仅作为请求档位意图，
 * 是否真实发送由该开关决定，不能把未发送的档位当作已调用最高推理。
 */
class OpenAiCompatibleTransport(
    private val http: HttpWireTransport,
    private val base64: Base64Encoder,
) : ModelTransport {
    override suspend fun send(config: ModelConfig, request: ModelRequest): ModelResponse {
        val started = kotlin.time.TimeSource.Monotonic.markNow()
        val content = ArrayList<JsonValue>()
        content += JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("text"), "text" to JsonValue.Str(request.userText)))
        for (im in request.images) {
            content += JsonValue.Obj(linkedMapOf(
                "type" to JsonValue.Str("image_url"),
                "image_url" to JsonValue.Obj(linkedMapOf(
                    "url" to JsonValue.Str("data:${im.mediaType};base64,${base64.encode(im.bytes)}"),
                )),
            ))
        }
        val body = linkedMapOf<String, JsonValue>(
            "model" to JsonValue.Str(request.model),
            "stream" to JsonValue.Bool(false),
            "max_tokens" to JsonValue.Num(request.maxTokens.toDouble()),
            "messages" to JsonValue.Arr(listOf(
                JsonValue.Obj(linkedMapOf(
                    "role" to JsonValue.Str("system"), "content" to JsonValue.Str(request.system),
                )),
                JsonValue.Obj(linkedMapOf(
                    "role" to JsonValue.Str("user"), "content" to JsonValue.Arr(content),
                )),
            )),
        )
        if (request.temperature > 0.0) body["temperature"] = JsonValue.Num(request.temperature)
        if (config.sendReasoningEffort && request.effort != ReasoningEffort.OFF) {
            body["reasoning_effort"] = JsonValue.Str(request.effort.wire)
        }
        // 用户显式配置的供应商字段优先（如 thinking、top_p、enable_thinking 等）。
        config.extraBody?.fields?.let { body.putAll(it) }

        val headers = linkedMapOf<String, String>("content-type" to "application/json", "accept" to "application/json")
        headers.putAll(config.extraHeaders)
        if (config.token.isNotBlank()) headers[config.authHeader] = config.authPrefix + config.token
        val url = openAiCompatibleUrl(config.endpoint)
        val wire = http.post(url, headers, Json.stringify(JsonValue.Obj(body)), config.requestTimeoutMs)
        val elapsed = started.elapsedNow().inWholeMilliseconds
        if (wire.status !in 200..299) {
            val detail = runCatching {
                val e = JsonObj.of(Json.parse(wire.body)).objOrNull("error")
                e?.strOrNull("message") ?: JsonObj.of(Json.parse(wire.body)).strOrNull("message")
            }.getOrNull() ?: wire.body.take(600)
            throw ModelFailure(
                "HTTP_${wire.status}", "模型端点返回 HTTP ${wire.status}：${detail.take(800)}",
                retryable = wire.status == 429 || wire.status >= 500,
            )
        }
        val root = try { JsonObj.of(Json.parse(wire.body)) } catch (t: Throwable) {
            throw ModelFailure("BAD_RESPONSE", "模型端点返回非 JSON：${wire.body.take(300)}", retryable = true)
        }
        val choices = try { root.arr("choices") } catch (t: Throwable) {
            throw ModelFailure("BAD_RESPONSE", "OpenAI 兼容响应缺少 choices：${wire.body.take(300)}", retryable = true)
        }
        val choice = choices.firstOrNull()?.let { runCatching { JsonObj.of(it) }.getOrNull() }
            ?: throw ModelFailure("BAD_RESPONSE", "OpenAI 兼容响应 choices 为空", retryable = true)
        val message = choice.objOrNull("message")
            ?: throw ModelFailure("BAD_RESPONSE", "OpenAI 兼容响应缺少 message", retryable = true)
        val text = StringBuilder()
        when (val c = message.raw("content")) {
            is JsonValue.Str -> text.append(c.value)
            is JsonValue.Arr -> for (v in c.items) {
                val part = runCatching { JsonObj.of(v) }.getOrNull() ?: continue
                if (part.strOrNull("type") in setOf("text", "output_text")) text.append(part.strOrNull("text") ?: "")
            }
            else -> Unit
        }
        val thinking = StringBuilder()
        message.strOrNull("reasoning_content")?.let { thinking.append(it) }
        message.strOrNull("reasoning")?.let { if (thinking.isEmpty()) thinking.append(it) }
        val u = root.objOrNull("usage")
        val usage = ModelUsage(
            inputTokens = u?.intOrNull("prompt_tokens") ?: 0,
            outputTokens = u?.intOrNull("completion_tokens") ?: 0,
            cacheReadTokens = u?.objOrNull("prompt_tokens_details")?.intOrNull("cached_tokens") ?: 0,
            cacheWriteTokens = 0,
            reasoningTokens = u?.objOrNull("completion_tokens_details")?.intOrNull("reasoning_tokens") ?: 0,
        )
        return ModelResponse(
            text = text.toString(), thinking = thinking.toString(), usage = usage,
            stopReason = choice.strOrNull("finish_reason") ?: "", requestId = root.strOrNull("id") ?: "", latencyMs = elapsed,
        )
    }
}

fun openAiCompatibleUrl(endpoint: String): String {
    val base = endpoint.trim().trimEnd('/')
    require(base.isNotEmpty()) { "模型 endpoint 不能为空" }
    // 支持 Azure 等把 api-version 放在查询串的完整端点：只检查路径部分，片段原样保留。
    val queryStart = base.indexOf('?')
    val path = if (queryStart >= 0) base.substring(0, queryStart).trimEnd('/') else base
    val query = if (queryStart >= 0) base.substring(queryStart) else ""
    return if (path.endsWith("/chat/completions")) "$path$query" else "$path/chat/completions$query"
}
