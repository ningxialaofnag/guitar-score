package com.guitarscore.app.llm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LlmProviderConfigTest {
    @Test fun anthropicDefaultsStayCompatible() {
        val c = parseLlmModelConfig("""{"endpoint":"https://api.example/anthropic","token":"t"}""")
        assertEquals("anthropic", c.protocol)
        assertEquals("x-api-key", c.authHeader)
        assertEquals("", c.authPrefix)
        assertEquals("deepseek-flash", c.model)
    }

    @Test fun openAiConfigUsesBearerAndVendorBody() {
        val c = parseLlmModelConfig(
            """{"protocol":"openai","endpoint":"https://ark.example/api/v3","model":"doubao-vision","token":"secret","extra_body":{"thinking":{"type":"enabled"}},"send_reasoning_effort":true}"""
        )
        assertEquals("openai", c.protocol)
        assertEquals("Authorization", c.authHeader)
        assertEquals("Bearer ", c.authPrefix)
        assertEquals("doubao-vision", c.model)
        assertTrue(c.sendReasoningEffort)
        assertEquals("enabled", (c.extraBody!!.fields["thinking"] as com.guitarscore.core.llmomr.JsonValue.Obj).fields["type"].let {
            (it as com.guitarscore.core.llmomr.JsonValue.Str).value
        })
    }

    @Test fun openAiExplicitHeaderPrefixOverride() {
        val c = parseLlmModelConfig(
            """{"protocol":"openai","endpoint":"https://x/v4","token":"k","auth_header":"api-key","auth_prefix":""}"""
        )
        assertEquals("api-key", c.authHeader)
        assertEquals("", c.authPrefix)
        assertNull(c.extraBody)
    }

    @Test fun unknownProtocolAndBadExtraBodyAreRejected() {
        assertFailsWith<IllegalArgumentException> { parseLlmModelConfig("""{"protocol":"gemini","endpoint":"https://x","token":"k"}""") }
        assertFailsWith<IllegalStateException> { parseLlmModelConfig("""{"endpoint":"https://x","token":"k","extra_body":[1,2]}""") }
    }
}
