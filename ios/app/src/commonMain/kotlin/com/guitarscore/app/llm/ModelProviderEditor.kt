package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue

/**
 * V21-012 设置页的模型配置草稿（纯逻辑，可单测）。
 * 密钥不回显：已有配置时 hasStoredToken=true，用户留空 tokenInput 即保持原密钥。
 * originalFields 保存未在 UI 暴露的字段（extra_headers、effort、pricing 等），保存时不丢。
 */
data class ModelProviderDraft(
    val protocol: String = "anthropic",
    val endpoint: String = "https://api.deepseek.com/anthropic",
    val model: String = "deepseek-flash",
    val tokenInput: String = "",
    val hasStoredToken: Boolean = false,
    val extraBodyText: String = "",
    val sendReasoningEffort: Boolean = false,
    val maxTokensText: String = "32000",
    val timeoutMsText: String = "600000",
    val originalFields: Map<String, JsonValue> = emptyMap(),
)

enum class ModelProviderPreset(val label: String, val protocol: String, val endpoint: String, val model: String, val hint: String) {
    DEEPSEEK("DeepSeek（Anthropic 兼容）", "anthropic", "https://api.deepseek.com/anthropic", "deepseek-flash", "沿用现有 DeepSeek 网关"),
    GLM("智谱 GLM（OpenAI 兼容）", "openai", "https://open.bigmodel.cn/api/paas/v4", "", "端点按智谱兼容版本根；模型填你开通的视觉模型 ID"),
    DOUBAO("火山引擎豆包（OpenAI 兼容）", "openai", "https://ark.cn-beijing.volces.com/api/v3", "", "端点按方舟兼容版本根；模型填你的视觉模型接入点 ID"),
}

fun loadModelProviderDraft(text: String?): ModelProviderDraft {
    if (text.isNullOrBlank()) return ModelProviderDraft()
    val fields = runCatching { (Json.parse(text) as JsonValue.Obj).fields }.getOrNull()
        ?: return ModelProviderDraft()
    val protocol = (fields["protocol"] as? JsonValue.Str)?.value?.lowercase()
        ?.takeIf { it in setOf("anthropic", "openai") } ?: "anthropic"
    val endpoint = (fields["endpoint"] as? JsonValue.Str)?.value ?: ""
    val model = (fields["model"] as? JsonValue.Str)?.value ?: ""
    val token = (fields["token"] as? JsonValue.Str)?.value.orEmpty()
    val extraBody = (fields["extra_body"] as? JsonValue.Obj)?.let { Json.stringify(it) }.orEmpty()
    return ModelProviderDraft(
        protocol = protocol,
        endpoint = endpoint,
        model = model,
        tokenInput = "",
        hasStoredToken = token.isNotBlank(),
        extraBodyText = extraBody,
        sendReasoningEffort = (fields["send_reasoning_effort"] as? JsonValue.Bool)?.value ?: false,
        maxTokensText = ((fields["max_tokens"] as? JsonValue.Num)?.value?.toLong() ?: 32000L).toString(),
        timeoutMsText = ((fields["request_timeout_ms"] as? JsonValue.Num)?.value?.toLong() ?: 600000L).toString(),
        originalFields = fields,
    )
}

fun applyProviderPreset(draft: ModelProviderDraft, preset: ModelProviderPreset): ModelProviderDraft = draft.copy(
    protocol = preset.protocol,
    endpoint = preset.endpoint,
    model = if (preset == ModelProviderPreset.DEEPSEEK) preset.model else if (draft.model == "deepseek-flash") "" else draft.model,
    // 切换协议时认证头/前缀跟随新协议；切回 DeepSeek 不沿用 Bearer。
)

fun validateProviderDraft(draft: ModelProviderDraft): String? {
    val endpoint = draft.endpoint.trim()
    if (!endpoint.startsWith("http://") && !endpoint.startsWith("https://")) return "端点地址要以 http:// 或 https:// 开头"
    if (endpoint.any { it.isWhitespace() }) return "端点地址不能包含空格"
    if (draft.protocol !in setOf("anthropic", "openai")) return "不支持的模型协议"
    if (draft.model.isBlank() || draft.model.startsWith("<")) return "请填写模型 ID / 接入点 ID"
    if (!draft.hasStoredToken && draft.tokenInput.isBlank()) return "请填写 API Key"
    val maxTokens = draft.maxTokensText.trim().toIntOrNull()
    if (maxTokens == null || maxTokens !in 1..1_000_000) return "最大输出 token 要是 1–1000000 的整数"
    val timeout = draft.timeoutMsText.trim().toLongOrNull()
    if (timeout == null || timeout !in 1_000..3_600_000) return "超时要填 1000–3600000 毫秒"
    if (draft.extraBodyText.isNotBlank()) {
        val parsed = runCatching { Json.parse(draft.extraBodyText) }.getOrNull()
        if (parsed !is JsonValue.Obj) return "供应商参数要是 JSON 对象（例如 {\"thinking\":{\"type\":\"enabled\"}}）"
    }
    return null
}

/** 在保留旧字段的基础上生成新配置；token 只在用户重新输入时替换。 */
fun buildProviderConfigJson(draft: ModelProviderDraft): String {
    val fields = LinkedHashMap<String, JsonValue>(draft.originalFields)
    val oldProtocol = (fields["protocol"] as? JsonValue.Str)?.value ?: "anthropic"
    val oldHeader = (fields["auth_header"] as? JsonValue.Str)?.value
    val oldPrefix = (fields["auth_prefix"] as? JsonValue.Str)?.value
    fields["protocol"] = JsonValue.Str(draft.protocol)
    fields["endpoint"] = JsonValue.Str(draft.endpoint.trim())
    fields["model"] = JsonValue.Str(draft.model.trim())
    if (draft.tokenInput.isNotBlank()) fields["token"] = JsonValue.Str(draft.tokenInput.trim())
    if (draft.protocol == "openai") {
        if (oldProtocol != "openai" || oldHeader == null || oldHeader == "x-api-key") fields["auth_header"] = JsonValue.Str("Authorization")
        if (oldProtocol != "openai" || oldPrefix == null || oldPrefix.isEmpty()) fields["auth_prefix"] = JsonValue.Str("Bearer ")
    } else {
        if (oldProtocol != "anthropic" || oldHeader == "Authorization") fields["auth_header"] = JsonValue.Str("x-api-key")
        if (oldProtocol != "anthropic" || oldPrefix == "Bearer ") fields["auth_prefix"] = JsonValue.Str("")
    }
    draft.maxTokensText.trim().toIntOrNull()?.let { fields["max_tokens"] = JsonValue.Num(it.toDouble()) }
    draft.timeoutMsText.trim().toLongOrNull()?.let { fields["request_timeout_ms"] = JsonValue.Num(it.toDouble()) }
    fields["send_reasoning_effort"] = JsonValue.Bool(draft.sendReasoningEffort)
    if (draft.extraBodyText.isBlank()) fields.remove("extra_body")
    else fields["extra_body"] = Json.parse(draft.extraBodyText)
    if (fields["temperature"] == null) fields["temperature"] = JsonValue.Num(0.0)
    if (fields["max_repair_rounds"] == null) fields["max_repair_rounds"] = JsonValue.Num(1.0)
    if (fields["max_parse_retries"] == null) fields["max_parse_retries"] = JsonValue.Num(1.0)
    return Json.stringify(JsonValue.Obj(fields))
}

/** 设置摘要只显示协议/端点/模型与是否已有密钥，不回显密钥。 */
fun providerSummary(draft: ModelProviderDraft): String {
    val proto = if (draft.protocol == "openai") "OpenAI 兼容" else "Anthropic 兼容"
    val secret = if (draft.hasStoredToken || draft.tokenInput.isNotBlank()) "密钥已配置" else "未配置密钥"
    return "$proto · ${draft.model.ifBlank { "未填模型" }} · $secret"
}
