package com.guitarscore.app.recognition.v21

import com.guitarscore.app.llm.currentLlmModelConfig
import com.guitarscore.app.llm.encodeBase64Llm
import com.guitarscore.app.llm.platformPostJson
import com.guitarscore.core.llmomr.Base64Encoder
import com.guitarscore.core.llmomr.HttpWireResponse
import com.guitarscore.core.llmomr.HttpWireTransport
import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue
import com.guitarscore.core.llmomr.ModelConfig
import com.guitarscore.core.llmomr.anthropicMessagesUrl
import com.guitarscore.core.llmomr.openAiCompatibleUrl
import com.guitarscore.core.recognition.identify.MessageRole
import com.guitarscore.core.recognition.identify.RecognitionMessage
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionModelResponse
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.identify.RecognitionToolSpec
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource

/**
 * V21-203 W-B 第一段：S2 的宿主 HTTP 传输（只在新的内部边界可用）。
 *
 * 只映射明确支持的两条 wire：
 * - anthropic：Messages API 的 system / messages / tools(input_schema) / tool_use / tool_result；
 * - openai：Chat Completions 的 system / messages / tools(function) / tool_calls / tool。
 *
 * 新协议不通过旧 `ModelTransport` 包装：旧协议没有多角色消息、工具定义或 token 级的
 * `rawResponse`。本类不解释乐谱、不决定模型/推理档，也不写 trace 或证据文件。
 *
 * 刻意 fail-closed、不静默降级的地方：
 * - 只接受 config 与 request 里显式已知的协议/模型/推理档；
 * - `extraBody` 里可能改写 model/messages/tools/thinking 的供应商字段未经映射，非空即拒绝；
 * - OpenAI tool 结果携带图片时 Chat Completions 的 tool 内容只声明白名单文本，拒绝静默丢图；
 * - 响应解析失败、usage 缺失/非整数、未知内容块都拒绝，不造 0 Token 或假工具调用。
 */
internal class RecognitionModelHttpTransport(
    private val config: ModelConfig,
    private val http: HttpWireTransport,
    private val base64: Base64Encoder,
) : RecognitionModelTransport {
    override suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse {
        val started = TimeSource.Monotonic.markNow()
        val protocol = validateCommon(request)
        val body = when (protocol) {
            "openai" -> openAiRequestBody(request)
            "anthropic" -> anthropicRequestBody(request)
            else -> unsupportedConfig("不支持的模型 protocol：$protocol（只映射 anthropic / openai）")
        }
        val headers = baseHeaders(protocol).toMutableMap()
        headers.putAll(config.extraHeaders)
        if (config.token.isNotBlank()) headers[config.authHeader] = config.authPrefix + config.token
        val url = when (protocol) {
            "openai" -> openAiCompatibleUrl(config.endpoint)
            else -> anthropicMessagesUrl(config.endpoint)
        }
        val wire = try {
            http.post(url, headers, Json.stringify(body), config.requestTimeoutMs)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // 未包装的底层异常可能带 URL/请求细节；只暴露异常类别，不把配置/凭据放进消息。
            throw RecognitionModelTransportException(
                code = "NETWORK_ERROR",
                message = "模型 HTTP 调用失败（${t::class.simpleName ?: "Throwable"}）",
                retryable = true,
                // 底层网络异常的 message/cause 可能带 URL 或认证细节，不能随异常链进入调用账目。
            )
        }
        if (wire.status !in 200..299) throw httpFailure(wire)
        val latencyMs = started.elapsedNow().inWholeMilliseconds
        return try {
            when (protocol) {
                "openai" -> parseOpenAiResponse(wire.body, latencyMs)
                else -> parseAnthropicResponse(wire.body, latencyMs)
            }
        } catch (e: RecognitionModelTransportException) {
            throw e
        } catch (t: Throwable) {
            throw badResponse("响应结构无法映射（${t::class.simpleName ?: "Throwable"}）", t)
        }
    }

    private fun validateCommon(request: RecognitionModelRequest): String {
        val protocol = config.protocol
        if (protocol != "openai" && protocol != "anthropic") {
            unsupportedConfig("不支持的模型 protocol：$protocol（只映射 anthropic / openai）")
        }
        if (config.endpoint.trim().isEmpty()) unsupportedConfig("模型 endpoint 不能为空")
        if (config.extraBody?.fields?.isNotEmpty() == true) {
            unsupportedConfig("新识别传输暂不映射 extra_body（可能改写模型/工具/推理档）；拒绝静默忽略")
        }
        if (request.model.modelId != config.model) {
            invalidRequest("请求模型 ${request.model.modelId} 与宿主配置模型 ${config.model} 不一致")
        }
        val effort = request.model.reasoningEffort
        when (protocol) {
            "openai" -> {
                if (!config.sendReasoningEffort) {
                    unsupportedConfig("该 OpenAI 兼容端点未显式开启 reasoning_effort；不能声称已发送推理档 $effort")
                }
                if (effort !in setOf("low", "high", "max")) {
                    invalidRequest("OpenAI Chat Completions 映射不支持推理档 '$effort'（只接受实际发送的 low/high/max）")
                }
            }
            "anthropic" -> {
                if (effort !in setOf("off", "low", "high", "max")) {
                    invalidRequest("Anthropic Messages 映射不支持推理档 '$effort'（只接受 off/low/high/max）")
                }
            }
        }
        if (request.messages.isEmpty()) invalidRequest("messages 不能为空")
        val names = HashSet<String>()
        for (tool in request.tools) {
            invalidIf(tool.name.isBlank(), "工具名不能为空")
            invalidIf(!names.add(tool.name), "工具名重复：${tool.name}")
        }
        return protocol
    }

    private fun baseHeaders(protocol: String): Map<String, String> = if (protocol == "anthropic") {
        linkedMapOf(
            "content-type" to "application/json",
            "accept" to "application/json",
            "anthropic-version" to "2023-06-01",
        )
    } else {
        linkedMapOf("content-type" to "application/json", "accept" to "application/json")
    }

    // ---------------------------------------------------------------- OpenAI Chat Completions

    private fun openAiRequestBody(request: RecognitionModelRequest): JsonValue.Obj {
        val messages = ArrayList<JsonValue>()
        messages += obj("role" to JsonValue.Str("system"), "content" to JsonValue.Str(request.systemPrompt))
        for ((index, message) in request.messages.withIndex()) {
            val where = "messages[$index]"
            when (message.role) {
                MessageRole.USER -> {
                    invalidIf(
                        message.toolCallId != null || message.toolName != null || message.toolCalls.isNotEmpty(),
                        "$where：USER 消息不能带工具字段",
                    )
                    val parts = ArrayList<JsonValue>()
                    if (message.text.isNotEmpty()) parts += textPart(message.text)
                    parts += message.images.map { imageUrlPart(it.mediaType, it.bytes) }
                    invalidIf(parts.isEmpty(), "$where：USER 消息没有文本或图片")
                    messages += obj("role" to JsonValue.Str("user"), "content" to JsonValue.Arr(parts))
                }
                MessageRole.ASSISTANT -> {
                    invalidIf(
                        message.images.isNotEmpty() || message.toolCallId != null || message.toolName != null,
                        "$where：ASSISTANT 消息不能带图片或 tool_result 身份字段",
                    )
                    if (message.toolCalls.isEmpty()) {
                        invalidIf(message.text.isEmpty(), "$where：ASSISTANT 消息没有文本或工具调用")
                        messages += obj("role" to JsonValue.Str("assistant"), "content" to JsonValue.Str(message.text))
                    } else {
                        val calls = message.toolCalls.mapIndexed { callIndex, call ->
                            invalidIf(call.id.isBlank() || call.name.isBlank(), "$where.toolCalls[$callIndex]：缺少 id 或 name")
                            obj(
                                "id" to JsonValue.Str(call.id),
                                "type" to JsonValue.Str("function"),
                                "function" to obj(
                                    "name" to JsonValue.Str(call.name),
                                    "arguments" to JsonValue.Str(call.argumentsJson),
                                ),
                            )
                        }
                        messages += obj(
                            "role" to JsonValue.Str("assistant"),
                            "content" to (if (message.text.isEmpty()) JsonValue.Null else JsonValue.Str(message.text)),
                            "tool_calls" to JsonValue.Arr(calls),
                        )
                    }
                }
                MessageRole.TOOL -> {
                    invalidIf(message.toolCalls.isNotEmpty(), "$where：TOOL 消息不能带 toolCalls")
                    val callId = message.toolCallId ?: invalidRequest("$where：TOOL 消息缺少 toolCallId")
                    val toolName = message.toolName ?: invalidRequest("$where：TOOL 消息缺少 toolName")
                    invalidIf(callId.isEmpty(), "$where：TOOL 消息缺少 toolCallId")
                    invalidIf(toolName.isEmpty(), "$where：TOOL 消息缺少 toolName")
                    if (message.images.isNotEmpty()) {
                        unsupportedConfig("$where：OpenAI Chat Completions 的 tool 消息只映射文本，不支持携带图片；拒绝静默丢图")
                    }
                    invalidIf(message.text.isEmpty(), "$where：TOOL 消息没有文本结果")
                    messages += obj(
                        "role" to JsonValue.Str("tool"),
                        "tool_call_id" to JsonValue.Str(callId),
                        "content" to JsonValue.Str(message.text),
                    )
                }
            }
        }
        val body = linkedMapOf<String, JsonValue>(
            "model" to JsonValue.Str(config.model),
            "stream" to JsonValue.Bool(false),
            "max_tokens" to JsonValue.Num(request.maxOutputTokens.toDouble()),
            "messages" to JsonValue.Arr(messages),
        )
        // 沿用旧传输的线格式：0 不显式发送，正值才带 temperature。
        if (request.temperature > 0.0) body["temperature"] = JsonValue.Num(request.temperature)
        // 已经 validateCommon 保证实际发送的是非空 low/high/max 明示字段。
        body["reasoning_effort"] = JsonValue.Str(request.model.reasoningEffort)
        if (request.tools.isNotEmpty()) {
            body["tools"] = JsonValue.Arr(request.tools.map { tool ->
                obj(
                    "type" to JsonValue.Str("function"),
                    "function" to obj(
                        "name" to JsonValue.Str(tool.name),
                        "description" to JsonValue.Str(tool.description),
                        "parameters" to schemaObject(tool),
                    ),
                )
            })
        }
        return JsonValue.Obj(body)
    }

    private fun parseOpenAiResponse(raw: String, latencyMs: Long): RecognitionModelResponse {
        val root = parseResponseObject(raw)
        val choices = root.requiredArray("choices")
        badIf(choices.isEmpty(), "choices 为空")
        val choice = choices[0].requiredObject("choices[0]")
        val message = choice.requiredObject("message")
        val text = when (val content = message.raw("content")) {
            null, JsonValue.Null -> ""
            is JsonValue.Str -> content.value
            is JsonValue.Arr -> buildString {
                for ((i, part) in content.items.withIndex()) {
                    val p = part.requiredObject("message.content[$i]")
                    when (requiredString(p, "type")) {
                        "text", "output_text" -> append(requiredString(p, "text"))
                        else -> bad("不支持的 message.content 块类型：${requiredString(p, "type")}")
                    }
                }
            }
            else -> bad("message.content 必须是字符串、数组或 null")
        }
        badIf(message.raw("function_call") != null && message.raw("function_call") != JsonValue.Null,
            "不支持的旧式 function_call；只映射 tools/tool_calls")
        val toolCalls = when (val calls = message.raw("tool_calls")) {
            null, JsonValue.Null -> emptyList()
            is JsonValue.Arr -> calls.items.mapIndexed { index, item ->
                val call = item.requiredObject("message.tool_calls[$index]")
                badIf(requiredString(call, "type") != "function", "tool_calls[$index].type 只支持 function")
                val function = call.requiredObject("function")
                RecognitionToolCall(
                    id = requiredString(call, "id"),
                    name = requiredString(function, "name"),
                    // 原样保留模型给出的参数字符串，由 S2 再做 JSON/白名单校验。
                    argumentsJson = requiredString(function, "arguments"),
                )
            }
            else -> bad("message.tool_calls 必须是数组或 null")
        }
        val usage = root.requiredObject("usage")
        return RecognitionModelResponse(
            text = text,
            toolCalls = toolCalls,
            stopReason = optionalString(choice, "finish_reason"),
            inputTokens = strictNonNegativeInt(usage.raw("prompt_tokens"), "usage.prompt_tokens"),
            outputTokens = strictNonNegativeInt(usage.raw("completion_tokens"), "usage.completion_tokens"),
            latencyMs = latencyMs,
            rawResponse = raw,
        )
    }

    private fun imageUrlPart(mediaType: String, bytes: ByteArray): JsonValue = obj(
        "type" to JsonValue.Str("image_url"),
        "image_url" to obj("url" to JsonValue.Str("data:$mediaType;base64,${base64.encode(bytes)}")),
    )

    // ---------------------------------------------------------------- Anthropic Messages

    private fun anthropicRequestBody(request: RecognitionModelRequest): JsonValue.Obj {
        val mapped = ArrayList<Pair<String, MutableList<JsonValue>>>()
        fun addBlocks(role: String, blocks: List<JsonValue>) {
            // Anthropic 以单条 user/assistant 轮次承载内容块：相邻同角色必须合并，
            // 尤其是 assistant 的多个 tool_use 要由同一条 user 的多个 tool_result 逐 ID 回应。
            val last = mapped.lastOrNull()
            if (last != null && last.first == role) last.second += blocks
            else mapped += role to blocks.toMutableList()
        }
        for ((index, message) in request.messages.withIndex()) {
            val where = "messages[$index]"
            when (message.role) {
                MessageRole.USER -> {
                    invalidIf(
                        message.toolCallId != null || message.toolName != null || message.toolCalls.isNotEmpty(),
                        "$where：USER 消息不能带工具字段",
                    )
                    val blocks = ArrayList<JsonValue>()
                    blocks += message.images.map { anthropicImageBlock(it.mediaType, it.bytes) }
                    if (message.text.isNotEmpty()) blocks += textPart(message.text)
                    invalidIf(blocks.isEmpty(), "$where：USER 消息没有文本或图片")
                    addBlocks("user", blocks)
                }
                MessageRole.ASSISTANT -> {
                    invalidIf(
                        message.images.isNotEmpty() || message.toolCallId != null || message.toolName != null,
                        "$where：ASSISTANT 消息不能带图片或 tool_result 身份字段",
                    )
                    val blocks = ArrayList<JsonValue>()
                    if (message.text.isNotEmpty()) blocks += textPart(message.text)
                    for ((callIndex, call) in message.toolCalls.withIndex()) {
                        invalidIf(call.id.isBlank() || call.name.isBlank(), "$where.toolCalls[$callIndex]：缺少 id 或 name")
                        blocks += obj(
                            "type" to JsonValue.Str("tool_use"),
                            "id" to JsonValue.Str(call.id),
                            "name" to JsonValue.Str(call.name),
                            "input" to parseRequestObject(call.argumentsJson, "$where.toolCalls[$callIndex].argumentsJson"),
                        )
                    }
                    invalidIf(blocks.isEmpty(), "$where：ASSISTANT 消息没有文本或工具调用")
                    addBlocks("assistant", blocks)
                }
                MessageRole.TOOL -> {
                    invalidIf(message.toolCalls.isNotEmpty(), "$where：TOOL 消息不能带 toolCalls")
                    val callId = message.toolCallId ?: invalidRequest("$where：TOOL 消息缺少 toolCallId")
                    val toolName = message.toolName ?: invalidRequest("$where：TOOL 消息缺少 toolName")
                    invalidIf(callId.isEmpty(), "$where：TOOL 消息缺少 toolCallId")
                    invalidIf(toolName.isEmpty(), "$where：TOOL 消息缺少 toolName")
                    val resultContent: JsonValue = if (message.images.isEmpty()) {
                        invalidIf(message.text.isEmpty(), "$where：TOOL 消息没有文本或图片结果")
                        JsonValue.Str(message.text)
                    } else {
                        val parts = ArrayList<JsonValue>()
                        if (message.text.isNotEmpty()) parts += textPart(message.text)
                        parts += message.images.map { anthropicImageBlock(it.mediaType, it.bytes) }
                        JsonValue.Arr(parts)
                    }
                    addBlocks(
                        "user",
                        listOf(
                            obj(
                                "type" to JsonValue.Str("tool_result"),
                                "tool_use_id" to JsonValue.Str(callId),
                                "content" to resultContent,
                            ),
                        ),
                    )
                }
            }
        }
        val body = linkedMapOf<String, JsonValue>(
            "model" to JsonValue.Str(config.model),
            "stream" to JsonValue.Bool(false),
            "max_tokens" to JsonValue.Num(request.maxOutputTokens.toDouble()),
            "system" to JsonValue.Str(request.systemPrompt),
            "messages" to JsonValue.Arr(mapped.map { (role, blocks) ->
                obj("role" to JsonValue.Str(role), "content" to JsonValue.Arr(blocks))
            }),
        )
        if (request.temperature > 0.0) body["temperature"] = JsonValue.Num(request.temperature)
        // 与既有 Anthropic 传输一致：off 明确关闭 thinking；其余档位实际发送 enabled+effort。
        if (request.model.reasoningEffort == "off") {
            body["thinking"] = obj("type" to JsonValue.Str("disabled"))
        } else {
            body["thinking"] = obj("type" to JsonValue.Str("enabled"))
            body["output_config"] = obj("effort" to JsonValue.Str(request.model.reasoningEffort))
        }
        if (request.tools.isNotEmpty()) {
            body["tools"] = JsonValue.Arr(request.tools.map { tool ->
                obj(
                    "name" to JsonValue.Str(tool.name),
                    "description" to JsonValue.Str(tool.description),
                    "input_schema" to schemaObject(tool),
                )
            })
        }
        return JsonValue.Obj(body)
    }

    private fun parseAnthropicResponse(raw: String, latencyMs: Long): RecognitionModelResponse {
        val root = parseResponseObject(raw)
        val content = root.requiredArray("content")
        val text = StringBuilder()
        val toolCalls = ArrayList<RecognitionToolCall>()
        for ((index, item) in content.withIndex()) {
            val block = item.requiredObject("content[$index]")
            val type = requiredString(block, "type")
            when (type) {
                "text" -> text.append(requiredString(block, "text"))
                "tool_use" -> {
                    val input = block.raw("input") ?: bad("content[$index].input 缺失")
                    toolCalls += RecognitionToolCall(
                        id = requiredString(block, "id"),
                        name = requiredString(block, "name"),
                        argumentsJson = Json.stringify(input),
                    )
                }
                // 推理块不属于 S2 的结果文本/工具调用；已知且无需回传的块只忽略其展示内容。
                "thinking", "redacted_thinking" -> Unit
                else -> bad("不支持的 Anthropic 内容块类型：$type")
            }
        }
        val usage = root.requiredObject("usage")
        return RecognitionModelResponse(
            text = text.toString(),
            toolCalls = toolCalls,
            stopReason = optionalString(root, "stop_reason"),
            inputTokens = strictNonNegativeInt(usage.raw("input_tokens"), "usage.input_tokens"),
            outputTokens = strictNonNegativeInt(usage.raw("output_tokens"), "usage.output_tokens"),
            latencyMs = latencyMs,
            rawResponse = raw,
        )
    }

    private fun anthropicImageBlock(mediaType: String, bytes: ByteArray): JsonValue = obj(
        "type" to JsonValue.Str("image"),
        "source" to obj(
            "type" to JsonValue.Str("base64"),
            "media_type" to JsonValue.Str(mediaType),
            "data" to JsonValue.Str(base64.encode(bytes)),
        ),
    )

    // ---------------------------------------------------------------- shared strict helpers

    private fun schemaObject(tool: RecognitionToolSpec): JsonValue.Obj =
        parseRequestObject(tool.parametersJsonSchema, "工具 ${tool.name} 的 parametersJsonSchema")

    private fun parseRequestObject(text: String, label: String): JsonValue.Obj {
        val parsed = try {
            Json.parse(text)
        } catch (t: Throwable) {
            throw RecognitionModelTransportException("INVALID_REQUEST", "$label 不是合法 JSON", cause = t)
        }
        return parsed as? JsonValue.Obj
            ?: throw RecognitionModelTransportException("INVALID_REQUEST", "$label 必须是 JSON 对象")
    }

    private fun parseResponseObject(raw: String): JsonObj = try {
        Json.parse(raw).requiredObject("响应根")
    } catch (e: RecognitionModelTransportException) {
        throw e
    } catch (t: Throwable) {
        throw badResponse("响应不是合法 JSON 对象", t)
    }

    private fun httpFailure(wire: HttpWireResponse): RecognitionModelTransportException {
        val detail = runCatching {
            val root = Json.parse(wire.body) as? JsonValue.Obj ?: return@runCatching null
            val error = root.fields["error"] as? JsonValue.Obj
            val fromError = error?.let { (it.fields["message"] as? JsonValue.Str)?.value }
            fromError ?: (root.fields["message"] as? JsonValue.Str)?.value
        }.getOrNull() ?: wire.body.take(600)
        return RecognitionModelTransportException(
            code = "HTTP_${wire.status}",
            message = redact("模型端点返回 HTTP ${wire.status}：${detail.take(800)}"),
            retryable = wire.status == 429 || wire.status >= 500,
            httpStatus = wire.status,
        )
    }

    /** 只清理自己生成的错误消息；不把请求头、token 或认证前缀放进任何消息/trace/rawResponse。 */
    private fun redact(message: String): String =
        if (config.token.isBlank()) message else message.replace(config.token, "[REDACTED]")

    private fun JsonValue?.requiredObject(label: String): JsonObj {
        val v = this as? JsonValue.Obj ?: bad("$label 必须是 JSON 对象")
        return JsonObj.of(v, label)
    }

    private fun JsonObj.requiredObject(key: String): JsonObj =
        raw(key).requiredObject(key)

    private fun JsonObj.requiredArray(key: String): List<JsonValue> =
        (raw(key) as? JsonValue.Arr)?.items ?: bad("$key 缺失或不是数组")

    private fun requiredString(o: JsonObj, key: String): String =
        (o.raw(key) as? JsonValue.Str)?.value ?: bad("$key 缺失或不是字符串")

    private fun optionalString(o: JsonObj, key: String): String? = when (val v = o.raw(key)) {
        null, JsonValue.Null -> null
        is JsonValue.Str -> v.value
        else -> bad("$key 必须是字符串或 null")
    }

    private fun strictNonNegativeInt(v: JsonValue?, label: String): Int {
        val number = (v as? JsonValue.Num)?.value ?: bad("$label 缺失或不是数字")
        if (!number.isFinite() || number < 0.0 || number > Int.MAX_VALUE || number != number.toInt().toDouble()) {
            bad("$label 必须是非负整数")
        }
        return number.toInt()
    }

    private fun textPart(text: String): JsonValue = obj(
        "type" to JsonValue.Str("text"),
        "text" to JsonValue.Str(text),
    )

    private fun obj(vararg pairs: Pair<String, JsonValue>): JsonValue.Obj = JsonValue.Obj(linkedMapOf(*pairs))

    private fun invalidIf(condition: Boolean, message: String) {
        if (condition) invalidRequest(message)
    }

    private fun invalidRequest(message: String): Nothing =
        throw RecognitionModelTransportException("INVALID_REQUEST", redact(message))

    private fun unsupportedConfig(message: String): Nothing =
        throw RecognitionModelTransportException("UNSUPPORTED_CONFIG", redact(message))

    private fun badIf(condition: Boolean, message: String) {
        if (condition) bad(message)
    }

    private fun bad(message: String): Nothing = throw badResponse(message)

    private fun badResponse(message: String, cause: Throwable? = null): RecognitionModelTransportException =
        RecognitionModelTransportException("BAD_RESPONSE", redact(message), retryable = true, cause = cause)
}

/**
 * 一次模型传输失败的结构化投影。凭据不入 code/message；HTTP body 若被回显也先做 token 脱敏。
 * 重试策略由 S2 预算持有，这里只声明该错误是否属于可重试类别。
 */
class RecognitionModelTransportException(
    val code: String,
    override val message: String,
    val retryable: Boolean = false,
    val httpStatus: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

/** 产品入口仍走旧 `currentLlmTransport`；此工厂只给新内部边界注入，不改变任何 UI/识别流程。 */
internal fun currentV21ModelTransport(config: ModelConfig = currentLlmModelConfig()): RecognitionModelTransport =
    RecognitionModelHttpTransport(
        config = config,
        http = object : HttpWireTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
                platformPostJson(url, headers, body, timeoutMs)
        },
        base64 = Base64Encoder(::encodeBase64Llm),
    )
