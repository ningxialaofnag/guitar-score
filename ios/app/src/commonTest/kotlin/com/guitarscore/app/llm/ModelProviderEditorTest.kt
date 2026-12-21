package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelProviderEditorTest {
    @Test fun emptyConfigGivesUsableDefaultsWithoutSecret() {
        val d = loadModelProviderDraft(null)
        assertEquals("anthropic", d.protocol)
        assertEquals("https://api.deepseek.com/anthropic", d.endpoint)
        assertEquals("deepseek-flash", d.model)
        assertFalse(d.hasStoredToken)
        assertEquals("", d.tokenInput)
        assertEquals("请填写 API Key", validateProviderDraft(d))
        assertTrue(providerSummary(d).contains("未配置密钥"))
    }

    @Test fun existingTokenIsNotEchoedAndPreservedWhenBlank() {
        val old = """{"protocol":"openai","endpoint":"https://ark.example/api/v3","model":"ep-vision","token":"secret-old","extra_headers":{"X-Keep":"1"},"max_tokens":16000,"request_timeout_ms":300000}"""
        val d = loadModelProviderDraft(old)
        assertTrue(d.hasStoredToken)
        assertEquals("", d.tokenInput)
        assertFalse(old.contains("tokenInput"))
        assertNull(validateProviderDraft(d))
        val built = buildProviderConfigJson(d.copy(extraBodyText = """{"thinking":{"type":"enabled"}}"""))
        val obj = JsonObj.of(Json.parse(built))
        assertEquals("secret-old", obj.str("token"))
        assertEquals("X-Keep", obj.obj("extra_headers").keys().first())
        assertEquals("enabled", JsonObj.of(obj.obj("extra_body").raw("thinking")!!).str("type"))
        val parsed = parseLlmModelConfig(built)
        assertEquals("openai", parsed.protocol)
        assertEquals("ep-vision", parsed.model)
        assertEquals("Authorization", parsed.authHeader)
        assertEquals("Bearer ", parsed.authPrefix)
        assertEquals("secret-old", parsed.token)
    }

    @Test fun switchingPresetToGlmUpdatesProtocolEndpointAndHeaders() {
        val base = loadModelProviderDraft("""{"endpoint":"https://api.deepseek.com/anthropic","model":"deepseek-flash","token":"k1","auth_header":"x-api-key"}""")
        val preset = applyProviderPreset(base, ModelProviderPreset.GLM)
        assertEquals("openai", preset.protocol)
        assertEquals("https://open.bigmodel.cn/api/paas/v4", preset.endpoint)
        assertEquals("", preset.model)
        val filled = preset.copy(model = "glm-vision-id", tokenInput = "k2", extraBodyText = """{"thinking":{"type":"enabled"}}""")
        assertNull(validateProviderDraft(filled))
        val obj = JsonObj.of(Json.parse(buildProviderConfigJson(filled)))
        assertEquals("openai", obj.str("protocol"))
        assertEquals("Authorization", obj.str("auth_header"))
        assertEquals("Bearer ", obj.str("auth_prefix"))
        assertEquals("k2", obj.str("token"))
        val parsed = parseLlmModelConfig(buildProviderConfigJson(filled))
        assertEquals("openai", parsed.protocol)
        assertEquals("k2", parsed.token)
    }

    @Test fun switchingBackToAnthropicRestoresHeaderDefaults() {
        val base = loadModelProviderDraft("""{"protocol":"openai","endpoint":"https://ark.example/api/v3","model":"ep","token":"k"}""")
        val preset = applyProviderPreset(base, ModelProviderPreset.DEEPSEEK)
        val obj = JsonObj.of(Json.parse(buildProviderConfigJson(preset)))
        assertEquals("anthropic", obj.str("protocol"))
        assertEquals("x-api-key", obj.str("auth_header"))
        assertEquals("", obj.str("auth_prefix"))
    }

    @Test fun invalidEndpointModelTokenExtraBodyAndNumbersAreRejected() {
        val d = ModelProviderDraft(endpoint = "ftp://x", model = "m", tokenInput = "k")
        assertNotNull(validateProviderDraft(d))
        assertNotNull(validateProviderDraft(d.copy(endpoint = "https://x", model = "")))
        assertNotNull(validateProviderDraft(d.copy(endpoint = "https://x", tokenInput = "")))
        assertNotNull(validateProviderDraft(d.copy(endpoint = "https://x", extraBodyText = "[1]")))
        assertNotNull(validateProviderDraft(d.copy(endpoint = "https://x", maxTokensText = "0")))
        assertNotNull(validateProviderDraft(d.copy(endpoint = "https://x", timeoutMsText = "10")))
    }
}
