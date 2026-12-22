package com.guitarscore.app.recognition.v21

import com.guitarscore.core.llmomr.Base64Encoder
import com.guitarscore.core.llmomr.HttpWireResponse
import com.guitarscore.core.llmomr.HttpWireTransport
import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue
import com.guitarscore.core.llmomr.ModelConfig
import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.identify.MessageRole
import com.guitarscore.core.recognition.identify.RecognitionImagePart
import com.guitarscore.core.recognition.identify.RecognitionMessage
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.identify.RecognitionToolSpec
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TEST_TOKEN = "sk-secret-token-123456"

private class RecordingHttp(
    var response: HttpWireResponse,
    var failure: Throwable? = null,
) : HttpWireTransport {
    var calls = 0
    var url = ""
    var headers: Map<String, String> = emptyMap()
    var body = ""
    var timeoutMs = -1L
    override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse {
        calls++
        this.url = url
        this.headers = headers
        this.body = body
        this.timeoutMs = timeoutMs
        failure?.let { throw it }
        return response
    }
}

class RecognitionModelHttpTransportTest {
    private val encoder = Base64Encoder { bytes ->
        bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
    private val schema = """{"type":"object","properties":{"x":{"type":"integer"},"label":{"type":"string"}},"required":["x"],"additionalProperties":false}"""
    private val zoom = RecognitionToolSpec("zoom", "Zoom one region", schema)

    private fun config(
        protocol: String = "openai",
        openAiEffortEnabled: Boolean = true,
        extraBody: JsonValue.Obj? = null,
    ): ModelConfig = ModelConfig(
        endpoint = if (protocol == "openai") "https://example.test/v1" else "https://api.example.test/v1",
        model = "vision-test",
        protocol = protocol,
        authHeader = if (protocol == "openai") "Authorization" else "x-api-key",
        authPrefix = if (protocol == "openai") "Bearer " else "",
        token = TEST_TOKEN,
        extraHeaders = mapOf("X-Test-Header" to "present"),
        extraBody = extraBody,
        sendReasoningEffort = openAiEffortEnabled,
        requestTimeoutMs = 4321,
    )

    private fun profile(effort: String = "high", model: String = "vision-test") = ModelProfile(
        modelId = model,
        modelVersion = null,
        promptVersion = "test-prompt",
        promptHash = "test-prompt-hash",
        reasoningEffort = effort,
        paramsHash = "test-params-hash",
    )

    private fun request(
        messages: List<RecognitionMessage>,
        tools: List<RecognitionToolSpec> = listOf(zoom),
        effort: String = "high",
        model: String = "vision-test",
        temperature: Double = 0.25,
        maxOutputTokens: Int = 2048,
    ) = RecognitionModelRequest(
        model = profile(effort, model),
        systemPrompt = "system prompt",
        messages = messages,
        tools = tools,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
    )

    private fun user(text: String = "read this page", images: List<RecognitionImagePart> = emptyList()) =
        RecognitionMessage(MessageRole.USER, text = text, images = images)

    private fun transport(config: ModelConfig = config(), http: RecordingHttp) =
        RecognitionModelHttpTransport(config, http, encoder)

    private fun parsed(text: String): JsonObj = JsonObj.of(Json.parse(text))

    private fun JsonObj.objects(key: String): List<JsonObj> = arr(key).map { JsonObj.of(it) }

    private suspend fun failing(
        expectedCode: String,
        block: suspend () -> Unit,
    ): RecognitionModelTransportException {
        val e = try {
            block()
            throw AssertionError("期待 RecognitionModelTransportException($expectedCode)，但调用成功")
        } catch (e: RecognitionModelTransportException) {
            e
        }
        assertEquals(expectedCode, e.code)
        return e
    }

    @Test
    fun openAiMapsSystemMultimodalUserToolsEffortAndPreservesRawResponse() = runBlocking {
        val raw = """
            {
              "id" : "resp_1",
              "choices" : [ { "finish_reason" : "stop", "message" : { "role" : "assistant", "content" : "candidate ✓" } } ],
              "usage" : { "prompt_tokens" : 123, "completion_tokens" : 45 }
            }
        """.trimIndent()
        val http = RecordingHttp(HttpWireResponse(200, raw))
        val req = request(
            messages = listOf(user(images = listOf(RecognitionImagePart("image/png", byteArrayOf(1, 2, 3), 2, 2)))),
            temperature = 0.25,
        )
        val result = transport(http = http).complete(req)

        assertEquals(1, http.calls)
        assertEquals("https://example.test/v1/chat/completions", http.url)
        assertEquals(4321L, http.timeoutMs)
        assertEquals("Bearer $TEST_TOKEN", http.headers["Authorization"])
        assertEquals("present", http.headers["X-Test-Header"])
        assertEquals("application/json", http.headers["content-type"])
        assertFalse(http.body.contains(TEST_TOKEN), "凭据不能进入请求体")
        val body = parsed(http.body)
        assertEquals("vision-test", body.str("model"))
        assertFalse(body.bool("stream"))
        assertEquals(2048, body.int("max_tokens"))
        assertEquals(0.25, (body.raw("temperature") as JsonValue.Num).value)
        assertEquals("high", body.str("reasoning_effort"))

        val messages = body.objects("messages")
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].str("role"))
        assertEquals("system prompt", messages[0].str("content"))
        assertEquals("user", messages[1].str("role"))
        val content = messages[1].objects("content")
        assertEquals("text", content[0].str("type"))
        assertEquals("read this page", content[0].str("text"))
        assertEquals("image_url", content[1].str("type"))
        assertEquals("data:image/png;base64,010203", content[1].obj("image_url").str("url"))

        val tool = body.objects("tools").single()
        assertEquals("function", tool.str("type"))
        val function = tool.obj("function")
        assertEquals("zoom", function.str("name"))
        assertEquals("Zoom one region", function.str("description"))
        assertEquals(zoom.parametersJsonSchema.length > 0, true)
        assertEquals("object", function.obj("parameters").str("type"))

        assertEquals("candidate ✓", result.text)
        assertTrue(result.toolCalls.isEmpty())
        assertEquals("stop", result.stopReason)
        assertEquals(123, result.inputTokens)
        assertEquals(45, result.outputTokens)
        assertTrue(result.latencyMs >= 0)
        assertEquals(raw, result.rawResponse, "原始响应必须逐字节保留，不能重编码")
        assertFalse(result.rawResponse.contains(TEST_TOKEN))
    }

    @Test
    fun openAiToolCallResponseAndContinuationRoundTripArgumentsExactly() = runBlocking {
        val rawTool = """{"id":"resp_tool","choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"zoom","arguments":"{\"x\":1}"}}]}}],"usage":{"prompt_tokens":10,"completion_tokens":4}}"""
        val http = RecordingHttp(HttpWireResponse(200, rawTool))
        val first = transport(http = http).complete(request(messages = listOf(user())))
        val call = first.toolCalls.single()
        assertEquals("call_1", call.id)
        assertEquals("zoom", call.name)
        assertEquals("""{"x":1}""", call.argumentsJson)
        assertEquals("", first.text)
        assertEquals("tool_calls", first.stopReason)
        assertEquals(rawTool, first.rawResponse)

        val rawFinal = """{"choices":[{"finish_reason":"stop","message":{"content":"done"}}],"usage":{"prompt_tokens":20,"completion_tokens":3}}"""
        http.response = HttpWireResponse(200, rawFinal)
        val continuation = request(
            messages = listOf(
                user(),
                RecognitionMessage(MessageRole.ASSISTANT, toolCalls = listOf(call)),
                RecognitionMessage(
                    MessageRole.TOOL,
                    text = """{"ok":true}""",
                    toolCallId = call.id,
                    toolName = call.name,
                ),
            ),
        )
        val done = transport(http = http).complete(continuation)
        assertEquals("done", done.text)
        val messages = parsed(http.body).objects("messages")
        assertEquals(listOf("system", "user", "assistant", "tool"), messages.map { it.str("role") })
        val assistant = messages[2]
        assertEquals(JsonValue.Null, assistant.raw("content"))
        val wireCall = assistant.objects("tool_calls").single()
        assertEquals("call_1", wireCall.str("id"))
        assertEquals("function", wireCall.str("type"))
        assertEquals("zoom", wireCall.obj("function").str("name"))
        assertEquals("""{"x":1}""", wireCall.obj("function").str("arguments"))
        val tool = messages[3]
        assertEquals("call_1", tool.str("tool_call_id"))
        assertEquals("""{"ok":true}""", tool.str("content"))
    }

    @Test
    fun openAiRejectsToolImagesAndUnsupportedConfigurationsBeforeAnyHttpCall() = runBlocking {
        val http = RecordingHttp(HttpWireResponse(200, "{}"))
        val imageCall = RecognitionToolCall("call_1", "zoom", """{"x":1}""")
        val toolWithImage = request(
            messages = listOf(
                user(),
                RecognitionMessage(MessageRole.ASSISTANT, toolCalls = listOf(imageCall)),
                RecognitionMessage(
                    MessageRole.TOOL,
                    text = """{"ok":true}""",
                    images = listOf(RecognitionImagePart("image/png", byteArrayOf(9), 1, 1)),
                    toolCallId = imageCall.id,
                    toolName = imageCall.name,
                ),
            ),
        )
        failing("UNSUPPORTED_CONFIG") { transport(http = http).complete(toolWithImage) }
        failing("UNSUPPORTED_CONFIG") {
            transport(config(openAiEffortEnabled = false), http).complete(request(listOf(user())))
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(request(listOf(user()), effort = "off"))
        }
        failing("UNSUPPORTED_CONFIG") {
            transport(config(extraBody = JsonValue.Obj(linkedMapOf("thinking" to JsonValue.Str("enabled")))), http)
                .complete(request(listOf(user())))
        }
        failing("UNSUPPORTED_CONFIG") {
            transport(ModelConfig(endpoint = "https://x/v1", model = "vision-test", protocol = "gemini"), http)
                .complete(request(listOf(user())))
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(request(listOf(user()), model = "other-model"))
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(request(listOf(user()), effort = "medium"))
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(
                request(listOf(user()), tools = listOf(zoom.copy(parametersJsonSchema = "not-json"))),
            )
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(
                request(listOf(user()), tools = listOf(zoom.copy(parametersJsonSchema = "[]"))),
            )
        }
        assertEquals(0, http.calls, "配置/请求错误必须在联网前拒绝")
    }

    @Test
    fun anthropicMapsSystemMultimodalUserToolsEffortAndResponseBlocks() = runBlocking {
        val raw = """
            {
              "id" : "msg_1",
              "type" : "message",
              "role" : "assistant",
              "content" : [
                { "type" : "thinking", "thinking" : "internal" },
                { "type" : "text", "text" : "part1" },
                { "type" : "tool_use", "id" : "toolu_1", "name" : "zoom", "input" : { "x" : 1, "label" : "a" } },
                { "type" : "text", "text" : "+part2" }
              ],
              "stop_reason" : "tool_use",
              "usage" : { "input_tokens" : 21, "output_tokens" : 7 }
            }
        """.trimIndent()
        val http = RecordingHttp(HttpWireResponse(200, raw))
        val req = request(
            messages = listOf(
                user(images = listOf(RecognitionImagePart("image/png", byteArrayOf(4, 5, 6), 2, 2))),
                RecognitionMessage(MessageRole.ASSISTANT, text = "thinking out loud"),
            ),
            temperature = 0.0,
        )
        val result = transport(config("anthropic"), http).complete(req)

        assertEquals("https://api.example.test/v1/messages", http.url)
        assertEquals(TEST_TOKEN, http.headers["x-api-key"])
        assertNull(http.headers["Authorization"])
        assertEquals("2023-06-01", http.headers["anthropic-version"])
        assertEquals("present", http.headers["X-Test-Header"])
        assertFalse(http.body.contains(TEST_TOKEN))
        val body = parsed(http.body)
        assertEquals("vision-test", body.str("model"))
        assertFalse(body.bool("stream"))
        assertEquals(2048, body.int("max_tokens"))
        assertEquals("system prompt", body.str("system"))
        assertNull(body.raw("temperature"), "沿用既有线格式：0 不显式发送")
        assertEquals("enabled", body.obj("thinking").str("type"))
        assertEquals("high", body.obj("output_config").str("effort"))

        val messages = body.objects("messages")
        assertEquals(listOf("user", "assistant"), messages.map { it.str("role") })
        val userBlocks = messages[0].objects("content")
        assertEquals(listOf("image", "text"), userBlocks.map { it.str("type") })
        assertEquals("base64", userBlocks[0].obj("source").str("type"))
        assertEquals("image/png", userBlocks[0].obj("source").str("media_type"))
        assertEquals("040506", userBlocks[0].obj("source").str("data"))
        assertEquals("read this page", userBlocks[1].str("text"))
        assertEquals("thinking out loud", messages[1].objects("content").single().str("text"))

        val tool = body.objects("tools").single()
        assertEquals("zoom", tool.str("name"))
        assertEquals("Zoom one region", tool.str("description"))
        assertEquals("object", tool.obj("input_schema").str("type"))
        assertNull(tool.raw("type"))

        assertEquals("part1+part2", result.text)
        val call = result.toolCalls.single()
        assertEquals("toolu_1", call.id)
        assertEquals("zoom", call.name)
        assertEquals("""{"x":1,"label":"a"}""", call.argumentsJson)
        assertEquals("tool_use", result.stopReason)
        assertEquals(21, result.inputTokens)
        assertEquals(7, result.outputTokens)
        assertTrue(result.latencyMs >= 0)
        assertEquals(raw, result.rawResponse)
    }

    @Test
    fun anthropicMergesParallelToolResultsIntoOneUserTurnAndCarriesToolImages() = runBlocking {
        val raw = """{"content":[{"type":"text","text":"final"}],"stop_reason":"end_turn","usage":{"input_tokens":30,"output_tokens":11}}"""
        val http = RecordingHttp(HttpWireResponse(200, raw))
        val call1 = RecognitionToolCall("toolu_1", "zoom", """{"x":1}""")
        val call2 = RecognitionToolCall("toolu_2", "zoom", """{"x":2}""")
        val req = request(
            messages = listOf(
                user(),
                RecognitionMessage(MessageRole.ASSISTANT, text = "need closer crops", toolCalls = listOf(call1, call2)),
                RecognitionMessage(
                    MessageRole.TOOL,
                    text = """{"ok":true,"id":1}""",
                    images = listOf(RecognitionImagePart("image/png", byteArrayOf(1, 2, 3), 4, 4)),
                    toolCallId = call1.id,
                    toolName = call1.name,
                ),
                RecognitionMessage(
                    MessageRole.TOOL,
                    text = """{"ok":true,"id":2}""",
                    toolCallId = call2.id,
                    toolName = call2.name,
                ),
            ),
        )
        val result = transport(config("anthropic"), http).complete(req)

        assertEquals("final", result.text)
        val messages = parsed(http.body).objects("messages")
        assertEquals(listOf("user", "assistant", "user"), messages.map { it.str("role") })
        val assistantBlocks = messages[1].objects("content")
        assertEquals(listOf("text", "tool_use", "tool_use"), assistantBlocks.map { it.str("type") })
        assertEquals("toolu_1", assistantBlocks[1].str("id"))
        assertEquals("zoom", assistantBlocks[1].str("name"))
        assertEquals(1, assistantBlocks[1].obj("input").int("x"))
        assertEquals(2, assistantBlocks[2].obj("input").int("x"))
        val results = messages[2].objects("content")
        assertEquals(2, results.size, "两个 tool_result 必须在同一条 user 消息中")
        assertEquals(listOf("tool_result", "tool_result"), results.map { it.str("type") })
        assertEquals("toolu_1", results[0].str("tool_use_id"))
        assertEquals("toolu_2", results[1].str("tool_use_id"))
        val mixed = results[0].objects("content")
        assertEquals(listOf("text", "image"), mixed.map { it.str("type") })
        assertEquals("""{"ok":true,"id":1}""", mixed[0].str("text"))
        assertEquals("010203", mixed[1].obj("source").str("data"))
        assertEquals("""{"ok":true,"id":2}""", results[1].str("content"))
    }

    @Test
    fun anthropicOffExplicitlyDisablesThinkingWithoutOutputConfig() = runBlocking {
        val raw = """{"content":[{"type":"text","text":"ok"}],"stop_reason":"end_turn","usage":{"input_tokens":1,"output_tokens":2}}"""
        val http = RecordingHttp(HttpWireResponse(200, raw))
        val result = transport(config("anthropic"), http).complete(request(listOf(user()), effort = "off"))
        val body = parsed(http.body)
        assertEquals("disabled", body.obj("thinking").str("type"))
        assertNull(body.raw("output_config"))
        assertNull(body.raw("reasoning_effort"))
        assertEquals("ok", result.text)
    }

    @Test
    fun httpErrorsKeepRetryabilityButRedactTokenInMessage() = runBlocking {
        val http = RecordingHttp(HttpWireResponse(429, """{"error":{"message":"rate limited for $TEST_TOKEN"}}"""))
        val e = failing("HTTP_429") { transport(http = http).complete(request(listOf(user()))) }
        assertTrue(e.retryable)
        assertEquals(429, e.httpStatus)
        assertTrue(e.message.contains("[REDACTED]"))
        assertFalse(e.message.contains(TEST_TOKEN))

        http.response = HttpWireResponse(400, """{"error":{"message":"bad request"}}""")
        val bad = failing("HTTP_400") { transport(http = http).complete(request(listOf(user()))) }
        assertFalse(bad.retryable)
        assertEquals(400, bad.httpStatus)

        http.response = HttpWireResponse(503, "upstream down $TEST_TOKEN")
        val down = failing("HTTP_503") { transport(config("anthropic"), http).complete(request(listOf(user()))) }
        assertTrue(down.retryable)
        assertFalse(down.message.contains(TEST_TOKEN))
        assertTrue(down.message.contains("[REDACTED]"))
        assertEquals(3, http.calls)
    }

    @Test
    fun networkFailureIsSanitizedAndNotRetriedByTransport() = runBlocking {
        val http = RecordingHttp(
            HttpWireResponse(200, "{}"),
            failure = RuntimeException("connect failed https://example.test?key=$TEST_TOKEN"),
        )
        val e = failing("NETWORK_ERROR") { transport(http = http).complete(request(listOf(user()))) }
        assertTrue(e.retryable)
        assertNull(e.httpStatus)
        assertEquals("模型 HTTP 调用失败（RuntimeException）", e.message)
        assertFalse(e.message.contains(TEST_TOKEN))
        assertNull(e.cause, "底层异常可能带 URL/凭据，不能经 cause 进入调用账目")
        assertEquals(1, http.calls)
    }

    @Test
    fun malformedSuccessResponsesAreRejectedNotDefaultedToZeroTokensOrDroppedToolCalls() = runBlocking {
        val openAiCases = listOf(
            "missing choices" to """{"usage":{"prompt_tokens":1,"completion_tokens":2}}""",
            "missing usage" to """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}""",
            "fractional tokens" to """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}],"usage":{"prompt_tokens":1.5,"completion_tokens":2}}""",
            "negative tokens" to """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}],"usage":{"prompt_tokens":-1,"completion_tokens":2}}""",
            "unknown content part" to """{"choices":[{"message":{"content":[{"type":"refusal","refusal":"no"}]}}],"usage":{"prompt_tokens":1,"completion_tokens":2}}""",
            "missing tool arguments" to """{"choices":[{"message":{"tool_calls":[{"id":"c","type":"function","function":{"name":"zoom"}}]}}],"usage":{"prompt_tokens":1,"completion_tokens":2}}""",
            "legacy function_call" to """{"choices":[{"message":{"content":null,"function_call":{"name":"zoom","arguments":"{}"}}}],"usage":{"prompt_tokens":1,"completion_tokens":2}}""",
        )
        for ((label, raw) in openAiCases) {
            val http = RecordingHttp(HttpWireResponse(200, raw))
            failing("BAD_RESPONSE") { transport(http = http).complete(request(listOf(user()))) }
            assertEquals(1, http.calls, label)
        }
        val anthropicCases = listOf(
            "unknown block" to """{"content":[{"type":"server_tool_use","id":"x","name":"t","input":{}}],"usage":{"input_tokens":1,"output_tokens":2}}""",
            "missing tool input" to """{"content":[{"type":"tool_use","id":"x","name":"zoom"}],"usage":{"input_tokens":1,"output_tokens":2}}""",
            "missing usage" to """{"content":[{"type":"text","text":"ok"}]}""",
            "string token count" to """{"content":[{"type":"text","text":"ok"}],"usage":{"input_tokens":"1","output_tokens":2}}""",
            "not json" to "upstream returned html",
        )
        for ((label, raw) in anthropicCases) {
            val http = RecordingHttp(HttpWireResponse(200, raw))
            failing("BAD_RESPONSE") { transport(config("anthropic"), http).complete(request(listOf(user()))) }
            assertEquals(1, http.calls, label)
        }
    }

    @Test
    fun malformedRequestsRejectedBeforeHttp() = runBlocking {
        val http = RecordingHttp(HttpWireResponse(200, "{}"))
        val openAi = transport(http = http)
        failing("INVALID_REQUEST") { openAi.complete(request(emptyList())) }
        failing("INVALID_REQUEST") {
            openAi.complete(request(listOf(RecognitionMessage(MessageRole.USER, text = "x", toolCallId = "bad"))))
        }
        failing("INVALID_REQUEST") {
            openAi.complete(request(listOf(RecognitionMessage(MessageRole.ASSISTANT))))
        }
        failing("INVALID_REQUEST") {
            openAi.complete(request(listOf(user()), tools = listOf(zoom, zoom.copy(description = "duplicate"))))
        }
        failing("INVALID_REQUEST") {
            openAi.complete(
                request(
                    listOf(user()),
                    tools = listOf(RecognitionToolSpec(" ", "blank", schema)),
                ),
            )
        }
        val anthropic = transport(config("anthropic"), http)
        failing("INVALID_REQUEST") {
            anthropic.complete(
                request(
                    listOf(
                        user(),
                        RecognitionMessage(
                            MessageRole.ASSISTANT,
                            toolCalls = listOf(RecognitionToolCall("t1", "zoom", "not-json")),
                        ),
                    ),
                ),
            )
        }
        failing("INVALID_REQUEST") {
            anthropic.complete(
                request(
                    listOf(
                        user(),
                        RecognitionMessage(
                            MessageRole.ASSISTANT,
                            toolCalls = listOf(RecognitionToolCall("t1", "zoom", "[]")),
                        ),
                    ),
                ),
            )
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(
                request(listOf(user()), tools = listOf(zoom.copy(parametersJsonSchema = "{"))),
            )
        }
        failing("INVALID_REQUEST") {
            transport(http = http).complete(request(listOf(user()), effort = "medium"))
        }
        assertEquals(0, http.calls)
    }
}
