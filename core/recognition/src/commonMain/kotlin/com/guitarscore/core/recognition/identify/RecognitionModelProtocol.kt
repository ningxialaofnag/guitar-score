package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.preprocess.Sha256

/**
 * S2 的模型/工具协议（V21-201）。这里只定义纯数据边界：
 * 宿主把一次 [RecognitionModelRequest] 发到自己的模型端点并把原始响应映射成
 * [RecognitionModelResponse]；core 不读文件、不读环境变量、不接触凭据或数据库。
 */
data class RecognitionImagePart(
    val mediaType: String,
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
) {
    init {
        require(mediaType.startsWith("image/") && mediaType.contains('/')) { "mediaType 必须是图片类型" }
        require(bytes.isNotEmpty()) { "图片字节不能为空" }
        require(width > 0 && height > 0) { "图片宽高必须为正" }
    }
}

data class RecognitionToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String = "{}",
)

enum class MessageRole { USER, ASSISTANT, TOOL }

data class RecognitionMessage(
    val role: MessageRole,
    val text: String = "",
    val images: List<RecognitionImagePart> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val toolCalls: List<RecognitionToolCall> = emptyList(),
) {
    init {
        if (role == MessageRole.TOOL) {
            require(!toolCallId.isNullOrEmpty() && !toolName.isNullOrEmpty()) {
                "TOOL 消息必须带 toolCallId 与 toolName"
            }
        }
    }
}

data class RecognitionToolSpec(
    val name: String,
    val description: String,
    /** JSON Schema 文本，由 agent 白名单筛选后原样给宿主发送。 */
    val parametersJsonSchema: String,
)

data class RecognitionModelRequest(
    val model: ModelProfile,
    val systemPrompt: String,
    val messages: List<RecognitionMessage>,
    val tools: List<RecognitionToolSpec>,
    val maxOutputTokens: Int,
    val temperature: Double,
) {
    init {
        require(model.modelId.isNotBlank()) { "modelId 不能为空" }
        require(model.reasoningEffort.isNotBlank()) { "reasoningEffort 不能为空" }
        require(systemPrompt.isNotBlank()) { "systemPrompt 不能为空" }
        require(maxOutputTokens > 0) { "maxOutputTokens 必须为正" }
        require(temperature.isFinite() && temperature >= 0.0) { "非法 temperature" }
    }
}

/**
 * 传输层返回的原始响应文本必须保留在 [rawResponse]（完整原始响应或 provider 的原始响应体），
 * 供 trace 记录 SHA-256；不能用重新拼装过的摘要冒充原始响应。
 */
data class RecognitionModelResponse(
    val text: String = "",
    val toolCalls: List<RecognitionToolCall> = emptyList(),
    val stopReason: String? = null,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val latencyMs: Long = 0,
    val rawResponse: String,
) {
    init {
        require(inputTokens >= 0 && outputTokens >= 0) { "token 计数必须非负" }
        require(latencyMs >= 0) { "latencyMs 必须非负" }
    }
}

/** 宿主模型适配边界。实现只负责把请求发出去、把响应原样映射回来，不解释乐谱或改流程。 */
fun interface RecognitionModelTransport {
    suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse
}

/**
 * 一次行识别的提示词。版本与哈希由程序实际计算，不用调用方口头声明的值。
 * V21-202 负责当前里程碑的行提示词内容；V21-201 只固定这个可注入的契约。
 */
data class IdentifyPrompt(
    val version: String,
    val systemText: String,
    val userText: String,
) {
    init {
        require(version.isNotBlank()) { "prompt version 不能为空" }
        require(systemText.isNotBlank()) { "system prompt 不能为空" }
        require(userText.isNotBlank()) { "user prompt 不能为空" }
    }

    fun digest(): String = Sha256.hex(
        buildString {
            append("recognition-s2-prompt/1\nversion=").append(version)
            append("\nsystem_length=").append(systemText.length).append('\n').append(systemText)
            append("\nuser_length=").append(userText.length).append('\n').append(userText)
        }.encodeToByteArray(),
    )
}

fun interface IdentifyPromptFactory {
    fun create(request: SystemRecognitionRequest): IdentifyPrompt
}

data class IdentifyConfig(
    /** 允许出现工具调用的模型响应轮数；超过即失败，不把带工具调用的半成品当最终 JSON。 */
    val maxToolRounds: Int = 4,
    /** 严格解析失败后允许自动重问的次数；默认 1（最多首次 + 1 次重问）。 */
    val maxParseRetries: Int = 1,
    /** 一行最多模型调用次数（含工具续轮与解析重问），默认 8。 */
    val maxModelCallsPerLine: Int = 8,
    val maxOutputTokens: Int = 8_192,
    val temperature: Double = 0.0,
    val maxToolArgumentChars: Int = 16_384,
) {
    init {
        require(maxToolRounds >= 0) { "maxToolRounds 不能为负" }
        require(maxParseRetries >= 0) { "maxParseRetries 不能为负" }
        require(maxModelCallsPerLine >= 1) { "maxModelCallsPerLine 至少为 1" }
        require(maxOutputTokens > 0) { "maxOutputTokens 必须为正" }
        require(temperature.isFinite() && temperature >= 0.0) { "非法 temperature" }
        require(maxToolArgumentChars > 0) { "maxToolArgumentChars 必须为正" }
    }
}

data class IdentifyCallRecord(
    val callIndex: Int,
    /** initial / tool_continue / parse_retry */
    val kind: String,
    val modelId: String,
    val modelVersion: String?,
    val promptVersion: String,
    val promptHash: String,
    /** 实际随请求发送的推理强度档位；不是界面声明。 */
    val reasoningEffort: String,
    val paramsHash: String,
    val requestSha256: String,
    val rawResponseSha256: String?,
    val cacheKey: String,
    val latencyMs: Long,
    val tokenIn: Int,
    val tokenOut: Int,
    val stopReason: String?,
    val error: String?,
)

data class IdentifyToolRecord(
    val round: Int,
    val callId: String,
    val name: String,
    val allowedByWhitelist: Boolean,
    val executed: Boolean,
    val argumentsSha256: String?,
    val resultSha256: String?,
    val error: String?,
)

data class IdentifyTrace(
    val calls: List<IdentifyCallRecord>,
    val tools: List<IdentifyToolRecord>,
    val parseFailures: Int,
    val toolRoundsUsed: Int,
    val rejectedToolCalls: Int,
    val accepted: Boolean,
)

data class IdentifyOutcome(
    val result: LineResult,
    val trace: IdentifyTrace,
)

enum class IdentifyFailureKind {
    TRANSPORT_ERROR,
    TOOL_ROUND_LIMIT,
    CALL_BUDGET_EXHAUSTED,
    INVALID_TOOL_CALL,
    INVALID_LINE_RESULT,
}

/**
 * 调用器失败时仍携带已经发生的调用/工具记录，便于后续写入证据包；
 * [trace] 里的 accepted=false 表示从未返回过可通过校验的 LineResult。
 */
class IdentifyException(
    val kind: IdentifyFailureKind,
    override val message: String,
    val trace: IdentifyTrace,
    cause: Throwable? = null,
) : Exception(message, cause)
