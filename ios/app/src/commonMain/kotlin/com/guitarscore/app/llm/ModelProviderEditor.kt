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
    /** 本地/自托管 OpenAI 兼容服务常常不校验 Key；为 true 时允许 token 为空。 */
    val tokenOptional: Boolean = false,
    val authHeader: String = defaultAuthHeader("anthropic"),
    val authPrefix: String = defaultAuthPrefix("anthropic"),
    val extraBodyText: String = "",
    val extraHeadersText: String = "",
    val sendReasoningEffort: Boolean = false,
    val maxTokensText: String = "32000",
    val timeoutMsText: String = "600000",
    val originalFields: Map<String, JsonValue> = emptyMap(),
)

enum class ModelProviderRegion(val label: String) {
    ALL("全部"),
    DOMESTIC("国内"),
    FOREIGN("国外"),
    LOCAL("本地"),
    CUSTOM("自定义"),
}

fun defaultAuthHeader(protocol: String): String = if (protocol == "openai") "Authorization" else "x-api-key"

fun defaultAuthPrefix(protocol: String): String = if (protocol == "openai") "Bearer " else ""

/**
 * 供应商模板只提供协议、常见端点和认证方式，**不是支持名单**：
 * 任意 OpenAI Chat Completions 兼容或 Anthropic Messages 兼容端点都可以改端点/模型/认证后使用。
 * 模型 ID 不写死；端点会随厂商调整，界面提示“以厂商当前文档为准”。
 */
enum class ModelProviderPreset(
    val label: String,
    val region: ModelProviderRegion,
    val protocol: String,
    val endpoint: String,
    val defaultModel: String = "",
    val authHeader: String? = null,
    val authPrefix: String? = null,
    val tokenOptional: Boolean = false,
    val hint: String = "",
) {
    DEEPSEEK("DeepSeek", ModelProviderRegion.DOMESTIC, "anthropic", "https://api.deepseek.com/anthropic", "deepseek-flash", hint = "沿用现有 DeepSeek 网关；也支持其 OpenAI 兼容端点。"),
    GLM("智谱 GLM", ModelProviderRegion.DOMESTIC, "openai", "https://open.bigmodel.cn/api/paas/v4", hint = "填你在智谱开放平台开通的视觉模型 ID。"),
    DOUBAO("火山方舟 / 豆包", ModelProviderRegion.DOMESTIC, "openai", "https://ark.cn-beijing.volces.com/api/v3", hint = "模型填方舟控制台的视觉模型接入点 ID 或可用模型 ID。"),
    QWEN("阿里云百炼 / 通义千问", ModelProviderRegion.DOMESTIC, "openai", "https://dashscope.aliyuncs.com/compatible-mode/v1", hint = "使用百炼 OpenAI 兼容端点；模型填已开通的视觉模型 ID。"),
    KIMI("月之暗面 Kimi", ModelProviderRegion.DOMESTIC, "openai", "https://api.moonshot.cn/v1", hint = "填月之暗面开放平台可用的视觉模型 ID。"),
    SILICONFLOW("硅基流动", ModelProviderRegion.DOMESTIC, "openai", "https://api.siliconflow.cn/v1", hint = "填平台上的视觉模型完整 ID（通常含厂商前缀）。"),
    HUNYUAN("腾讯混元", ModelProviderRegion.DOMESTIC, "openai", "https://api.hunyuan.cloud.tencent.com/v1", hint = "以腾讯云混元当前 OpenAI 兼容文档为准，填视觉模型 ID。"),
    QIANFAN("百度千帆", ModelProviderRegion.DOMESTIC, "openai", "https://qianfan.baidubce.com/v2", hint = "以千帆当前 OpenAI 兼容文档为准，模型 ID 不要照抄其他平台。"),
    MINIMAX("MiniMax", ModelProviderRegion.DOMESTIC, "openai", "https://api.minimax.chat/v1", hint = "端点和模型以 MiniMax 控制台当前文档为准；须选支持图片的型号。"),
    OPENAI("OpenAI", ModelProviderRegion.FOREIGN, "openai", "https://api.openai.com/v1", hint = "填账号可用的视觉模型 ID。"),
    ANTHROPIC("Anthropic（原生协议）", ModelProviderRegion.FOREIGN, "anthropic", "https://api.anthropic.com", authHeader = "x-api-key", authPrefix = "", hint = "Anthropic Messages 协议；填账号可用的视觉模型 ID。"),
    GEMINI("Google Gemini（兼容端点）", ModelProviderRegion.FOREIGN, "openai", "https://generativelanguage.googleapis.com/v1beta/openai", hint = "使用 Gemini 的 OpenAI 兼容端点，填当前可用的视觉模型 ID。"),
    XAI("xAI Grok", ModelProviderRegion.FOREIGN, "openai", "https://api.x.ai/v1", hint = "填账号可用的视觉模型 ID。"),
    OPENROUTER("OpenRouter", ModelProviderRegion.FOREIGN, "openai", "https://openrouter.ai/api/v1", hint = "填 OpenRouter 的完整模型 ID（通常带 vendor/ 前缀）；须选支持图片的模型。"),
    GROQ("Groq", ModelProviderRegion.FOREIGN, "openai", "https://api.groq.com/openai/v1", hint = "填 Groq 当前支持图片输入的模型 ID。"),
    MISTRAL("Mistral AI", ModelProviderRegion.FOREIGN, "openai", "https://api.mistral.ai/v1", hint = "填账号可用的视觉模型 ID。"),
    TOGETHER("Together AI", ModelProviderRegion.FOREIGN, "openai", "https://api.together.xyz/v1", hint = "填平台上的视觉模型完整 ID。"),
    FIREWORKS("Fireworks AI", ModelProviderRegion.FOREIGN, "openai", "https://api.fireworks.ai/inference/v1", hint = "填平台上的视觉模型完整 ID。"),
    DEEPINFRA("DeepInfra", ModelProviderRegion.FOREIGN, "openai", "https://api.deepinfra.com/v1/openai", hint = "填平台上的视觉模型完整 ID。"),
    NVIDIA_NIM("NVIDIA NIM", ModelProviderRegion.FOREIGN, "openai", "https://integrate.api.nvidia.com/v1", hint = "填 NVIDIA API 目录中的视觉模型 ID。"),
    GITHUB_MODELS("GitHub Models", ModelProviderRegion.FOREIGN, "openai", "https://models.github.ai/inference", hint = "用 GitHub PAT 作为密钥，填目录中支持图片输入的模型 ID。"),
    AZURE_OPENAI("Azure OpenAI", ModelProviderRegion.FOREIGN, "openai", "https://{resource}.openai.azure.com/openai/deployments/{deployment}/chat/completions?api-version=2024-10-21", authHeader = "api-key", authPrefix = "", hint = "把端点里的 {resource}、{deployment} 和 api-version 换成你的值；模型填部署名。"),
    OLLAMA("Ollama（本地）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:11434/v1", authHeader = "Authorization", authPrefix = "Bearer ", tokenOptional = true, hint = "填本机 ollama list 里的视觉模型名；iPad 连接电脑时把 127.0.0.1 换成电脑的局域网 IP。"),
    LM_STUDIO("LM Studio（本地）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:1234/v1", tokenOptional = true, hint = "在 LM Studio 启动本地服务并填已加载的视觉模型 ID；iPad 用电脑局域网 IP。"),
    VLLM("vLLM（自托管）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:8000/v1", tokenOptional = true, hint = "填 vLLM 启动参数里的模型名；远程机器把地址换成其 IP/域名。"),
    LLAMA_CPP("llama.cpp server（本地）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:8080/v1", tokenOptional = true, hint = "启动 llama-server 后填所载视觉模型名；端口按你的启动参数。"),
    SGLANG("SGLang（自托管）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:30000/v1", tokenOptional = true, hint = "填 SGLang 服务的视觉模型名；远程机器换成其地址。"),
    LOCALAI("LocalAI（本地）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:8080/v1", tokenOptional = true, hint = "填 LocalAI 中已安装的视觉模型名；端口按你的配置。"),
    JAN("Jan（本地）", ModelProviderRegion.LOCAL, "openai", "http://127.0.0.1:1337/v1", tokenOptional = true, hint = "在 Jan 开启本地 API 服务，填已加载的视觉模型 ID。"),
    CUSTOM_OPENAI("自定义 OpenAI 兼容", ModelProviderRegion.CUSTOM, "openai", "", hint = "任何兼容 /chat/completions 的云服务、网关或自建服务；端点和模型都由你填。"),
    CUSTOM_ANTHROPIC("自定义 Anthropic 兼容", ModelProviderRegion.CUSTOM, "anthropic", "", authHeader = "x-api-key", authPrefix = "", hint = "任何兼容 /v1/messages 的网关或自建服务；端点和模型都由你填。"),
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
    val extraHeaders = (fields["extra_headers"] as? JsonValue.Obj)?.let { Json.stringify(it) }.orEmpty()
    return ModelProviderDraft(
        protocol = protocol,
        endpoint = endpoint,
        model = model,
        tokenInput = "",
        hasStoredToken = token.isNotBlank(),
        tokenOptional = (fields["api_key_optional"] as? JsonValue.Bool)?.value == true,
        authHeader = (fields["auth_header"] as? JsonValue.Str)?.value ?: defaultAuthHeader(protocol),
        authPrefix = (fields["auth_prefix"] as? JsonValue.Str)?.value ?: defaultAuthPrefix(protocol),
        extraBodyText = extraBody,
        extraHeadersText = extraHeaders,
        sendReasoningEffort = (fields["send_reasoning_effort"] as? JsonValue.Bool)?.value ?: false,
        maxTokensText = ((fields["max_tokens"] as? JsonValue.Num)?.value?.toLong() ?: 32000L).toString(),
        timeoutMsText = ((fields["request_timeout_ms"] as? JsonValue.Num)?.value?.toLong() ?: 600000L).toString(),
        originalFields = fields,
    )
}

private fun endpointHost(endpoint: String): String {
    val afterScheme = endpoint.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
    return afterScheme.substringAfterLast('@').lowercase()
}

/**
 * 切换供应商模板时，不把上一家的密钥、供应商私有参数和自定义请求头带给新供应商。
 * 同一主机内切换协议（例如同一家服务的两种兼容端点）保留已存密钥。
 */
fun applyProviderPreset(draft: ModelProviderDraft, preset: ModelProviderPreset): ModelProviderDraft {
    val sameHost = endpointHost(draft.endpoint).isNotBlank() && endpointHost(draft.endpoint) == endpointHost(preset.endpoint)
    return draft.copy(
        protocol = preset.protocol,
        endpoint = preset.endpoint,
        model = preset.defaultModel,
        hasStoredToken = if (sameHost) draft.hasStoredToken else false,
        tokenInput = if (sameHost) draft.tokenInput else "",
        tokenOptional = preset.tokenOptional,
        authHeader = preset.authHeader ?: defaultAuthHeader(preset.protocol),
        authPrefix = preset.authPrefix ?: defaultAuthPrefix(preset.protocol),
        extraBodyText = if (sameHost) draft.extraBodyText else "",
        extraHeadersText = if (sameHost) draft.extraHeadersText else "",
    )
}

/** 手动改端点时同样保护旧密钥：主机变了就清掉已存密钥状态，保存时不会把旧密钥发给新主机。 */
fun updateProviderEndpoint(draft: ModelProviderDraft, endpoint: String): ModelProviderDraft {
    val changedHost = endpointHost(draft.endpoint).isNotBlank() && endpointHost(endpoint).isNotBlank() &&
        endpointHost(draft.endpoint) != endpointHost(endpoint)
    return if (changedHost) draft.copy(
        endpoint = endpoint,
        hasStoredToken = false,
        tokenInput = "",
    ) else draft.copy(endpoint = endpoint)
}

/** 手动切换协议时，认证头和前缀只有仍是旧协议默认值才跟随新协议；自定义值保留。 */
fun selectProviderProtocol(draft: ModelProviderDraft, protocol: String): ModelProviderDraft {
    val oldHeader = defaultAuthHeader(draft.protocol)
    val oldPrefix = defaultAuthPrefix(draft.protocol)
    val customHeader = draft.authHeader.isNotBlank() && draft.authHeader != oldHeader
    return draft.copy(
        protocol = protocol,
        authHeader = if (draft.authHeader.isBlank() || draft.authHeader == oldHeader) defaultAuthHeader(protocol) else draft.authHeader,
        authPrefix = if (!customHeader && draft.authPrefix == oldPrefix) defaultAuthPrefix(protocol) else draft.authPrefix,
        tokenOptional = if (draft.tokenOptional && protocol != "openai") false else draft.tokenOptional,
    )
}

fun validateProviderDraft(draft: ModelProviderDraft): String? {
    val endpoint = draft.endpoint.trim()
    if (!endpoint.startsWith("http://") && !endpoint.startsWith("https://")) return "端点地址要以 http:// 或 https:// 开头"
    if (endpoint.any { it.isWhitespace() }) return "端点地址不能包含空格"
    if (draft.protocol !in setOf("anthropic", "openai")) return "不支持的模型协议"
    if (draft.model.isBlank() || draft.model.startsWith("<")) return "请填写模型 ID / 接入点 ID"
    if (!draft.hasStoredToken && draft.tokenInput.isBlank() && !draft.tokenOptional) return "请填写 API Key"
    if ((draft.hasStoredToken || draft.tokenInput.isNotBlank()) &&
        (draft.authHeader.isBlank() || draft.authHeader.any { it.isWhitespace() || it.code < 32 })) return "认证头名称不能为空或含空白"
    if (draft.authPrefix.any { it == '\r' || it == '\n' }) return "认证前缀不能包含换行"
    val maxTokens = draft.maxTokensText.trim().toIntOrNull()
    if (maxTokens == null || maxTokens !in 1..1_000_000) return "最大输出 token 要是 1–1000000 的整数"
    val timeout = draft.timeoutMsText.trim().toLongOrNull()
    if (timeout == null || timeout !in 1_000..3_600_000) return "超时要填 1000–3600000 毫秒"
    if (draft.extraBodyText.isNotBlank()) {
        val parsed = runCatching { Json.parse(draft.extraBodyText) }.getOrNull()
        if (parsed !is JsonValue.Obj) return "供应商参数要是 JSON 对象（例如 {\"thinking\":{\"type\":\"enabled\"}}）"
    }
    if (draft.extraHeadersText.isNotBlank()) {
        val parsed = runCatching { Json.parse(draft.extraHeadersText) }.getOrNull()
        if (parsed !is JsonValue.Obj) return "附加请求头要是 JSON 对象，例如 {\"HTTP-Referer\":\"https://example.com\"}"
        if (parsed.fields.values.any { it !is JsonValue.Str }) return "附加请求头的每个值都必须是字符串"
    }
    return null
}

/** 在保留旧字段的基础上生成新配置；token 只在用户重新输入时替换。 */
fun buildProviderConfigJson(draft: ModelProviderDraft): String {
    val fields = LinkedHashMap<String, JsonValue>(draft.originalFields)
    fields["protocol"] = JsonValue.Str(draft.protocol)
    fields["endpoint"] = JsonValue.Str(draft.endpoint.trim())
    fields["model"] = JsonValue.Str(draft.model.trim())
    if (draft.tokenInput.isNotBlank()) fields["token"] = JsonValue.Str(draft.tokenInput.trim())
    else if (!draft.hasStoredToken) fields.remove("token")
    fields["auth_header"] = JsonValue.Str(draft.authHeader.trim())
    fields["auth_prefix"] = JsonValue.Str(draft.authPrefix)
    fields["api_key_optional"] = JsonValue.Bool(draft.tokenOptional)
    if (draft.extraHeadersText.isBlank()) fields.remove("extra_headers")
    else fields["extra_headers"] = Json.parse(draft.extraHeadersText)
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
    val secret = when {
        draft.hasStoredToken || draft.tokenInput.isNotBlank() -> "密钥已配置"
        draft.tokenOptional -> "无需密钥（本地/免鉴权）"
        else -> "未配置密钥"
    }
    return "$proto · ${draft.model.ifBlank { "未填模型" }} · $secret"
}
