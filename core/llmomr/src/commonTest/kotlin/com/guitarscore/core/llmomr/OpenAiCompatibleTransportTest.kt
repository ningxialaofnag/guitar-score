package com.guitarscore.core.llmomr

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class CaptureHttp(private val response: HttpWireResponse) : HttpWireTransport {
    var url: String = ""
    var headers: Map<String, String> = emptyMap()
    var body: String = ""
    var calls = 0
    override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse {
        calls++
        this.url = url; this.headers = headers; this.body = body
        return response
    }
}

class OpenAiCompatibleTransportTest {
    private val ok = HttpWireResponse(200, """{"id":"req_1","choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"ok","reasoning_content":"think"}}],"usage":{"prompt_tokens":12,"completion_tokens":8,"prompt_tokens_details":{"cached_tokens":3},"completion_tokens_details":{"reasoning_tokens":4}}}""")
    private val encoder = Base64Encoder { "AQID" }
    private val req = ModelRequest(
        model = "glm-test", system = "system-prompt", userText = "read this",
        images = listOf(ModelImage("img", "image/png", byteArrayOf(1, 2, 3), 2, 2)),
        effort = ReasoningEffort.HIGH, maxTokens = 4096, temperature = 0.1,
    )

    @Test fun postsOpenAiChatCompletionsWithBearerAndDataUrl() = runBlocking {
        val http = CaptureHttp(ok)
        val cfg = ModelConfig(
            endpoint = "https://example.test/api/v3", model = "glm-test", protocol = "openai",
            authHeader = "Authorization", authPrefix = "Bearer ", token = "secret",
            extraHeaders = mapOf("X-Test" to "yes"),
            extraBody = JsonValue.Obj(linkedMapOf("thinking" to JsonValue.Obj(linkedMapOf("type" to JsonValue.Str("enabled"))))),
            sendReasoningEffort = false,
        )
        val res = OpenAiCompatibleTransport(http, encoder).send(cfg, req)
        assertEquals("https://example.test/api/v3/chat/completions", http.url)
        assertEquals("Bearer secret", http.headers["Authorization"])
        assertEquals("yes", http.headers["X-Test"])
        val body = JsonObj.of(Json.parse(http.body))
        assertEquals("glm-test", body.str("model"))
        assertFalse(body.bool("stream"))
        assertEquals(4096, body.int("max_tokens"))
        val messages = body.arr("messages")
        val sys = JsonObj.of(messages[0]); val user = JsonObj.of(messages[1])
        assertEquals("system", sys.str("role")); assertEquals("system-prompt", sys.str("content"))
        val content = user.arr("content").map { JsonObj.of(it) }
        assertEquals("text", content[0].str("type")); assertEquals("read this", content[0].str("text"))
        assertEquals("image_url", content[1].str("type"))
        assertEquals("data:image/png;base64,AQID", content[1].obj("image_url").str("url"))
        // 不支持的供应商不能靠配置文字冒充已发送 reasoning_effort；这里显式关闭，只走 extra_body 的原生 thinking。
        assertNull(body.raw("reasoning_effort"))
        assertEquals("enabled", body.obj("thinking").str("type"))
        assertEquals("ok", res.text)
        assertEquals("think", res.thinking)
        assertEquals(12, res.usage.inputTokens)
        assertEquals(8, res.usage.outputTokens)
        assertEquals(3, res.usage.cacheReadTokens)
        assertEquals(4, res.usage.reasoningTokens)
        assertEquals("stop", res.stopReason)
        assertEquals("req_1", res.requestId)
    }

    @Test fun sendsReasoningEffortOnlyWhenExplicitlyEnabled() = runBlocking {
        val http = CaptureHttp(ok)
        val cfg = ModelConfig(endpoint = "https://example.test/api/v3/chat/completions", protocol = "openai", sendReasoningEffort = true)
        OpenAiCompatibleTransport(http, encoder).send(cfg, req.copy(effort = ReasoningEffort.MAX))
        assertEquals("https://example.test/api/v3/chat/completions", http.url)
        val body = JsonObj.of(Json.parse(http.body))
        assertEquals("max", body.str("reasoning_effort"))
    }

    @Test fun localOpenAiServiceWithoutTokenOmitsAuthorizationHeader() = runBlocking {
        val http = CaptureHttp(ok)
        val cfg = ModelConfig(endpoint = "http://127.0.0.1:11434/v1", model = "local-vision", protocol = "openai", token = "")
        OpenAiCompatibleTransport(http, encoder).send(cfg, req.copy(model = "local-vision"))
        assertEquals("http://127.0.0.1:11434/v1/chat/completions", http.url)
        assertNull(http.headers["Authorization"])
        assertEquals("local-vision", JsonObj.of(Json.parse(http.body)).str("model"))
    }

    @Test fun fullAzureStyleEndpointKeepsItsApiVersionQuery() {
        assertEquals(
            "https://res.openai.azure.com/openai/deployments/dep/chat/completions?api-version=2024-10-21",
            openAiCompatibleUrl("https://res.openai.azure.com/openai/deployments/dep/chat/completions?api-version=2024-10-21"),
        )
        assertEquals(
            "https://host.example/v1/chat/completions?api-version=1",
            openAiCompatibleUrl("https://host.example/v1?api-version=1"),
        )
    }

    @Test fun anthropicEndpointAcceptsRootVersionOrCompleteMessagesUrl() {
        assertEquals("https://api.anthropic.com/v1/messages", anthropicMessagesUrl("https://api.anthropic.com"))
        assertEquals("https://api.example.test/v1/messages", anthropicMessagesUrl("https://api.example.test/v1/"))
        assertEquals("https://api.example.test/v1/messages", anthropicMessagesUrl("https://api.example.test/v1/messages/"))
    }

    @Test fun httpErrorIsParsedAndRetryabilityKept() = runBlocking {
        val http = CaptureHttp(HttpWireResponse(429, """{"error":{"message":"rate limited"}}"""))
        val ex = assertFailsWith<ModelFailure> {
            OpenAiCompatibleTransport(http, encoder).send(ModelConfig(endpoint = "https://x/v3", protocol = "openai", token = "t"), req)
        }
        assertEquals("HTTP_429", ex.code)
        assertTrue(ex.retryable)
        assertTrue(ex.message!!.contains("rate limited"))
    }

    @Test fun parsesContentArrayAndNullReasoning() = runBlocking {
        val http = CaptureHttp(HttpWireResponse(200, """{"choices":[{"finish_reason":"length","message":{"content":[{"type":"text","text":"part1"},{"type":"text","text":"part2"}]}}],"usage":{"prompt_tokens":1,"completion_tokens":2}}"""))
        val cfg = ModelConfig(endpoint = "https://x/v3", protocol = "openai")
        val res = OpenAiCompatibleTransport(http, encoder).send(cfg, req)
        assertEquals("part1part2", res.text)
        assertEquals("", res.thinking)
        assertEquals("length", res.stopReason)
        assertEquals(1, res.usage.inputTokens)
        assertEquals(2, res.usage.outputTokens)
    }

    @Test fun missingChoicesIsBadResponse() = runBlocking {
        val http = CaptureHttp(HttpWireResponse(200, """{"unexpected":true}"""))
        val ex = assertFailsWith<ModelFailure> {
            OpenAiCompatibleTransport(http, encoder).send(ModelConfig(endpoint = "https://x/v3", protocol = "openai"), req)
        }
        assertEquals("BAD_RESPONSE", ex.code)
    }
}
