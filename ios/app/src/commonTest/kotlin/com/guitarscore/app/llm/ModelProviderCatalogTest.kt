package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelProviderCatalogTest {
    @Test fun catalogCoversDomesticForeignLocalAndCustomWithoutHardcodingModelIds() {
        val presets = ModelProviderPreset.entries
        for (region in ModelProviderRegion.entries.filter { it != ModelProviderRegion.ALL }) {
            assertTrue(presets.any { it.region == region }, "missing region $region")
        }
        assertTrue(presets.any { it.name == "OPENAI" })
        assertTrue(presets.any { it.name == "ANTHROPIC" })
        assertTrue(presets.any { it.name == "GEMINI" })
        assertTrue(presets.any { it.name == "QWEN" && it.region == ModelProviderRegion.DOMESTIC })
        assertTrue(presets.any { it.name == "KIMI" && it.region == ModelProviderRegion.DOMESTIC })
        assertTrue(presets.any { it.name == "OLLAMA" && it.tokenOptional && it.endpoint.startsWith("http://127.0.0.1:") })
        assertTrue(presets.any { it.name == "LM_STUDIO" && it.tokenOptional })
        assertTrue(presets.any { it.name == "VLLM" && it.tokenOptional })
        assertTrue(presets.any { it.name == "LLAMA_CPP" && it.tokenOptional })
        assertTrue(presets.any { it.name == "SGLANG" && it.tokenOptional })
        assertTrue(presets.any { it.name == "LOCALAI" && it.tokenOptional })
        assertTrue(presets.any { it.name == "JAN" && it.tokenOptional })
        assertTrue(presets.any { it.name == "CUSTOM_OPENAI" && it.endpoint.isEmpty() })
        assertTrue(presets.any { it.name == "CUSTOM_ANTHROPIC" && it.endpoint.isEmpty() })
        assertTrue(presets.filter { it.region != ModelProviderRegion.LOCAL && it.region != ModelProviderRegion.CUSTOM }
            .all { it.defaultModel.isBlank() || it.name == "DEEPSEEK" })
    }

    @Test fun localOllamaNeedsNoApiKeyAndRoundTripsWithoutSendingAuthorization() {
        val selected = applyProviderPreset(loadModelProviderDraft(null), ModelProviderPreset.OLLAMA)
            .copy(model = "qwen-vision-local")
        assertTrue(selected.tokenOptional)
        assertFalse(selected.hasStoredToken)
        assertNull(validateProviderDraft(selected))
        assertTrue(providerSummary(selected).contains("无需密钥"))
        val json = buildProviderConfigJson(selected)
        assertFalse(json.contains("\"token\""))
        val parsed = parseLlmModelConfig(json)
        assertEquals("openai", parsed.protocol)
        assertEquals("http://127.0.0.1:11434/v1", parsed.endpoint)
        assertEquals("qwen-vision-local", parsed.model)
        assertEquals("", parsed.token)
        assertTrue(JsonObj.of(Json.parse(json)).bool("api_key_optional"))
    }

    @Test fun switchingProviderDoesNotLeakPreviousSecretOrVendorExtras() {
        val old = loadModelProviderDraft("""{"protocol":"openai","endpoint":"https://api.example-a.test/v1","model":"model-a","token":"secret-a","extra_body":{"thinking":{"type":"enabled"}},"extra_headers":{"X-A":"1"}}""")
        assertTrue(old.hasStoredToken)
        val switched = applyProviderPreset(old, ModelProviderPreset.GLM)
        assertFalse(switched.hasStoredToken)
        assertEquals("", switched.tokenInput)
        assertEquals("", switched.extraBodyText)
        assertEquals("", switched.extraHeadersText)
        val json = buildProviderConfigJson(switched)
        val fields = JsonObj.of(Json.parse(json))
        assertNull(fields.strOrNull("token"))
        assertNull(fields.raw("extra_body"))
        assertNull(fields.raw("extra_headers"))
        assertTrue(validateProviderDraft(switched.copy(model = "glm-vision"))!!.contains("API Key"))
    }

    @Test fun manualEndpointHostChangeClearsStoredTokenButSameHostDoesNot() {
        val old = loadModelProviderDraft("""{"protocol":"openai","endpoint":"https://api.example.test/v1","model":"m","token":"secret"}""")
        val same = updateProviderEndpoint(old, "https://api.example.test/compatible/v1")
        assertTrue(same.hasStoredToken)
        val other = updateProviderEndpoint(old, "http://127.0.0.1:11434/v1")
        assertFalse(other.hasStoredToken)
        assertNull(JsonObj.of(Json.parse(buildProviderConfigJson(other.copy(tokenOptional = true, model = "m")))).strOrNull("token"))
    }

    @Test fun customAuthHeaderPrefixAndExtraHeadersRoundTrip() {
        val d = ModelProviderDraft(
            protocol = "openai",
            endpoint = "https://res.example.test/openai/deployments/dep/chat/completions?api-version=2024-10-21",
            model = "dep",
            tokenInput = "azure-key",
            authHeader = "api-key",
            authPrefix = "",
            extraHeadersText = """{"X-Custom":"yes"}""",
        )
        assertNull(validateProviderDraft(d))
        val json = buildProviderConfigJson(d)
        val loaded = loadModelProviderDraft(json)
        assertTrue(loaded.hasStoredToken)
        assertEquals("api-key", loaded.authHeader)
        assertEquals("", loaded.authPrefix)
        assertEquals("""{"X-Custom":"yes"}""", loaded.extraHeadersText)
        val parsed = parseLlmModelConfig(json)
        assertEquals("api-key", parsed.authHeader)
        assertEquals("", parsed.authPrefix)
        assertEquals("yes", parsed.extraHeaders["X-Custom"])
    }

    @Test fun invalidAuthHeadersAreRejectedAndProtocolSwitchKeepsOnlyCustomAuth() {
        val base = ModelProviderDraft(endpoint = "https://api.example.test/v1", model = "m", tokenInput = "k")
        assertNotNull(validateProviderDraft(base.copy(authHeader = "Bad Header")))
        assertNotNull(validateProviderDraft(base.copy(extraHeadersText = """{"X":1}""")))
        assertNotNull(validateProviderDraft(base.copy(extraHeadersText = "[]")))
        val switched = selectProviderProtocol(base.copy(authHeader = "api-key", authPrefix = ""), "openai")
        assertEquals("api-key", switched.authHeader)
        assertEquals("", switched.authPrefix)
        val defaultSwitched = selectProviderProtocol(base, "openai")
        assertEquals("Authorization", defaultSwitched.authHeader)
        assertEquals("Bearer ", defaultSwitched.authPrefix)
    }
}
