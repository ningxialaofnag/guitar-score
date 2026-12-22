package com.guitarscore.core.recognition.agent

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.SystemRecognizer
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.identify.IdentifyCallRecord
import com.guitarscore.core.recognition.identify.IdentifyConfig
import com.guitarscore.core.recognition.identify.IdentifyException
import com.guitarscore.core.recognition.identify.IdentifyFailureKind
import com.guitarscore.core.recognition.identify.IdentifyOutcome
import com.guitarscore.core.recognition.identify.IdentifyPrompt
import com.guitarscore.core.recognition.identify.IdentifyPromptFactory
import com.guitarscore.core.recognition.identify.IdentifyToolRecord
import com.guitarscore.core.recognition.identify.IdentifyTrace
import com.guitarscore.core.recognition.identify.JsonSyntaxException
import com.guitarscore.core.recognition.identify.LineResultParseException
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.identify.MessageRole
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.RecognitionImagePart
import com.guitarscore.core.recognition.identify.RecognitionMessage
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionModelResponse
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.identify.RecognitionToolSpec
import com.guitarscore.core.recognition.identify.StrictJson
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlinx.coroutines.CancellationException

/**
 * V21-201：一行一审的 S2 调用器（纯 KMP，模型只经 [RecognitionModelTransport] 进入）。
 *
 * 一次 [recognizeSystemWithTrace] 只处理一个 system：
 * 1. 程序生成初始行请求（经验证裁图 PNG + 提示词）并给出只含四个白名单工具的定义；
 * 2. 模型请求工具时，程序校验名称/参数后只在当前行上下文执行，把结果回给模型继续下一轮；
 * 3. 模型给出最终文本后按冻结 schema 严格解析、绑定实际模型/提示词元数据、合并
 *    report_uncertain 登记项；任何解析失败只允许 `maxParseRetries` 次重问；
 * 4. 每次模型调用记录实际模型、版本、提示词哈希、实际推理强度、参数哈希、请求/响应哈希；
 *    不把调用方声明的假哈希或模型自报的元数据当成事实。
 *
 * 预算耗尽/解析仍失败/工具轮数超限时抛 [IdentifyException]，不会返回未校验的半成品。
 */
class AgentSystemRecognizer(
    private val transport: RecognitionModelTransport,
    private val promptFactory: IdentifyPromptFactory,
    private val config: IdentifyConfig = IdentifyConfig(),
    private val toolsetFactory: (SystemRecognitionRequest) -> RecognitionToolset = { request ->
        ProgramRecognitionTools(
            crop = request.crop,
            inherited = request.inherited,
            symbolTable = emptyMap(),
        )
    },
) : SystemRecognizer {
    override suspend fun recognizeSystem(request: SystemRecognitionRequest): LineResult =
        recognizeSystemWithTrace(request).result

    suspend fun recognizeSystemWithTrace(request: SystemRecognitionRequest): IdentifyOutcome {
        val prompt: IdentifyPrompt = promptFactory.create(request)
        val toolset = toolsetFactory(request)
        val offeredTools = toolset.specs
            .filter { it.name in RecognitionToolNames.ALLOWED }
            .distinctBy { it.name }
        val promptHash = prompt.digest()
        val paramsHash = computeParamsHash(offeredTools, config)
        val effectiveProfile = request.model.copy(
            promptVersion = prompt.version,
            promptHash = promptHash,
            paramsHash = paramsHash,
        )
        val cacheKey = computeCacheKey(request, promptHash, paramsHash, effectiveProfile)
        val initialImage = GrayPng.encode(request.crop)
        val messages = mutableListOf(
            RecognitionMessage(
                role = MessageRole.USER,
                text = prompt.userText,
                images = listOf(
                    RecognitionImagePart("image/png", initialImage, request.crop.width, request.crop.height),
                ),
            ),
        )
        val offeredNames = offeredTools.map { it.name }.toSet()
        val calls = mutableListOf<IdentifyCallRecord>()
        val tools = mutableListOf<IdentifyToolRecord>()
        val reportedUncertainties = mutableListOf<Uncertainty>()
        var parseFailures = 0
        var toolRoundsUsed = 0
        var rejectedToolCalls = 0
        var nextKind = "initial"

        fun snapshot(accepted: Boolean = false): IdentifyTrace = IdentifyTrace(
            calls = calls.toList(),
            tools = tools.toList(),
            parseFailures = parseFailures,
            toolRoundsUsed = toolRoundsUsed,
            rejectedToolCalls = rejectedToolCalls,
            accepted = accepted,
        )

        while (true) {
            if (calls.size >= config.maxModelCallsPerLine) {
                throw IdentifyException(
                    IdentifyFailureKind.CALL_BUDGET_EXHAUSTED,
                    "本行模型调用超过 ${config.maxModelCallsPerLine} 次上限，未得到可接受结果",
                    snapshot(),
                )
            }
            val modelRequest = RecognitionModelRequest(
                model = effectiveProfile,
                systemPrompt = prompt.systemText,
                messages = messages.toList(),
                tools = offeredTools,
                maxOutputTokens = config.maxOutputTokens,
                temperature = config.temperature,
            )
            val requestSha = computeRequestHash(modelRequest)
            val callIndex = calls.size + 1
            val response: RecognitionModelResponse = try {
                transport.complete(modelRequest)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                calls += IdentifyCallRecord(
                    callIndex = callIndex,
                    kind = nextKind,
                    modelId = effectiveProfile.modelId,
                    modelVersion = effectiveProfile.modelVersion,
                    promptVersion = prompt.version,
                    promptHash = promptHash,
                    reasoningEffort = effectiveProfile.reasoningEffort,
                    paramsHash = paramsHash,
                    requestSha256 = requestSha,
                    rawResponseSha256 = null,
                    cacheKey = cacheKey,
                    latencyMs = 0,
                    tokenIn = 0,
                    tokenOut = 0,
                    stopReason = null,
                    error = t::class.simpleName ?: "Throwable",
                )
                throw IdentifyException(
                    IdentifyFailureKind.TRANSPORT_ERROR,
                    "模型调用失败（${t::class.simpleName ?: "Throwable"}）",
                    snapshot(),
                    t,
                )
            }
            val rawResponseSha = Sha256.hex(response.rawResponse.encodeToByteArray())
            calls += IdentifyCallRecord(
                callIndex = callIndex,
                kind = nextKind,
                modelId = effectiveProfile.modelId,
                modelVersion = effectiveProfile.modelVersion,
                promptVersion = prompt.version,
                promptHash = promptHash,
                reasoningEffort = effectiveProfile.reasoningEffort,
                paramsHash = paramsHash,
                requestSha256 = requestSha,
                rawResponseSha256 = rawResponseSha,
                cacheKey = cacheKey,
                latencyMs = response.latencyMs,
                tokenIn = response.inputTokens,
                tokenOut = response.outputTokens,
                stopReason = response.stopReason,
                error = null,
            )

            if (response.toolCalls.isNotEmpty()) {
                if (toolRoundsUsed >= config.maxToolRounds) {
                    calls[calls.lastIndex] = calls.last().copy(error = "tool_round_limit")
                    throw IdentifyException(
                        IdentifyFailureKind.TOOL_ROUND_LIMIT,
                        "本行工具调用超过 ${config.maxToolRounds} 轮上限，未接受带工具调用的响应",
                        snapshot(),
                    )
                }
                val invalidCall = response.toolCalls.firstOrNull { it.id.isBlank() || it.name.isBlank() }
                val duplicateIds = response.toolCalls.groupBy { it.id }.any { it.key.isNotBlank() && it.value.size > 1 }
                if (invalidCall != null || duplicateIds) {
                    calls[calls.lastIndex] = calls.last().copy(error = "invalid_tool_call")
                    throw IdentifyException(
                        IdentifyFailureKind.INVALID_TOOL_CALL,
                        "模型返回了缺少 id/name 或 id 重复的工具调用",
                        snapshot(),
                    )
                }
                toolRoundsUsed++
                messages += RecognitionMessage(
                    role = MessageRole.ASSISTANT,
                    text = response.text,
                    toolCalls = response.toolCalls,
                )
                for (call in response.toolCalls) {
                    val argsHash = Sha256.hex(call.argumentsJson.encodeToByteArray())
                    val nameAllowed = call.name in RecognitionToolNames.ALLOWED
                    if (!nameAllowed) {
                        rejectedToolCalls++
                        tools += IdentifyToolRecord(
                            round = toolRoundsUsed,
                            callId = call.id,
                            name = call.name.take(120),
                            allowedByWhitelist = false,
                            executed = false,
                            argumentsSha256 = argsHash,
                            resultSha256 = null,
                            error = "tool_not_allowed",
                        )
                        messages += toolMessage(call, toolErrorJson("tool_not_allowed"))
                        continue
                    }
                    if (call.name !in offeredNames) {
                        tools += IdentifyToolRecord(
                            round = toolRoundsUsed,
                            callId = call.id,
                            name = call.name,
                            allowedByWhitelist = true,
                            executed = false,
                            argumentsSha256 = argsHash,
                            resultSha256 = null,
                            error = "tool_not_offered",
                        )
                        messages += toolMessage(call, toolErrorJson("tool_not_offered"))
                        continue
                    }
                    val argsError = validateArgumentEnvelope(call.argumentsJson)
                    if (argsError != null) {
                        tools += IdentifyToolRecord(
                            round = toolRoundsUsed,
                            callId = call.id,
                            name = call.name,
                            allowedByWhitelist = true,
                            executed = false,
                            argumentsSha256 = argsHash,
                            resultSha256 = null,
                            error = "invalid_tool_arguments",
                        )
                        messages += toolMessage(call, toolErrorJson("invalid_tool_arguments"))
                        continue
                    }
                    val result: RecognitionToolResult? = try {
                        toolset.execute(call)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        null
                    }
                    if (result == null) {
                        tools += IdentifyToolRecord(
                            round = toolRoundsUsed,
                            callId = call.id,
                            name = call.name,
                            allowedByWhitelist = true,
                            executed = false,
                            argumentsSha256 = argsHash,
                            resultSha256 = null,
                            error = "tool_execution_failed",
                        )
                        messages += toolMessage(call, toolErrorJson("tool_execution_failed"))
                        continue
                    }
                    result.reportedUncertainty?.let { reportedUncertainties += it }
                    tools += IdentifyToolRecord(
                        round = toolRoundsUsed,
                        callId = call.id,
                        name = call.name,
                        allowedByWhitelist = true,
                        executed = true,
                        argumentsSha256 = argsHash,
                        resultSha256 = Sha256.hex(result.contentJson.encodeToByteArray()),
                        error = result.error,
                    )
                    messages += RecognitionMessage(
                        role = MessageRole.TOOL,
                        text = result.contentJson,
                        images = result.images,
                        toolCallId = call.id,
                        toolName = call.name,
                    )
                }
                nextKind = "tool_continue"
                continue
            }

            val decoded: LineResult = try {
                val parsed = LineResultParser.parse(response.text, maxChars = StrictJsonLimits.LINE_RESULT_CHARS)
                if (parsed.systemId != request.system.systemId) {
                    throw LineResultParseException(
                        "$.system_id",
                        "模型返回 '${parsed.systemId}'，与请求行 '${request.system.systemId}' 不一致",
                    )
                }
                if (parsed.cropSha256 != request.system.cropSha256) {
                    throw LineResultParseException("$.crop_sha256", "与请求行裁图哈希不一致")
                }
                parsed
            } catch (e: LineResultParseException) {
                parseFailures++
                calls[calls.lastIndex] = calls.last().copy(
                    error = if (parseFailures > config.maxParseRetries) "invalid_line_result" else "parse_rejected_retrying",
                )
                if (parseFailures > config.maxParseRetries) {
                    throw IdentifyException(
                        IdentifyFailureKind.INVALID_LINE_RESULT,
                        "模型输出未通过严格校验（已重问 $config.maxParseRetries 次）：${e.message}",
                        snapshot(),
                    )
                }
                messages += RecognitionMessage(role = MessageRole.ASSISTANT, text = response.text)
                messages += RecognitionMessage(
                    role = MessageRole.USER,
                    text = """
                        上一条回复未通过 LineResult 严格校验：${e.message}
                        请只输出符合冻结 schema_version=${com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions.LINE_RESULT} 的单个 JSON 对象：
                        不要 Markdown 代码块或解释；必填字段（包括可空字段）必须出现；不要添加 schema 外字段；
                        不要猜看不清的音，把它写入 uncertainties；system_id 与 crop_sha256 必须与本行请求一致。
                    """.trimIndent(),
                )
                nextKind = "parse_retry"
                continue
            }

            val bound = decoded.copy(
                systemId = request.system.systemId,
                cropSha256 = request.system.cropSha256,
                modelId = effectiveProfile.modelId,
                modelVersion = effectiveProfile.modelVersion,
                promptVersion = prompt.version,
            )
            val existingIds = bound.uncertainties.map { it.id }.toSet()
            val merged = bound.copy(
                uncertainties = bound.uncertainties + reportedUncertainties.filter { it.id !in existingIds },
            )
            return IdentifyOutcome(
                result = merged,
                trace = snapshot(accepted = true),
            )
        }
    }

    private fun validateArgumentEnvelope(text: String): String? {
        if (text.length > config.maxToolArgumentChars) return "too_large"
        return try {
            when (StrictJson.parse(text, maxChars = config.maxToolArgumentChars)) {
                is RJson.Obj -> null
                else -> "not_object"
            }
        } catch (e: JsonSyntaxException) {
            "invalid_json"
        }
    }

    private fun toolMessage(call: RecognitionToolCall, contentJson: String): RecognitionMessage =
        RecognitionMessage(
            role = MessageRole.TOOL,
            text = contentJson,
            toolCallId = call.id,
            toolName = call.name,
        )

    private fun toolErrorJson(code: String): String =
        StrictJson.stringify(
            RJson.Obj(
                linkedMapOf(
                    "ok" to RJson.Bool(false),
                    "error" to RJson.Str(code),
                ),
            ),
        )

    private fun computeParamsHash(tools: List<RecognitionToolSpec>, config: IdentifyConfig): String {
        val material = buildString {
            append("recognition-s2-params/1")
            append("\nmax_output_tokens=").append(config.maxOutputTokens)
            append("\ntemperature=").append(config.temperature)
            for (tool in tools) {
                append("\ntool=").append(tool.name)
                append("\nschema=").append(tool.parametersJsonSchema)
            }
        }
        return Sha256.hex(material.encodeToByteArray())
    }

    private fun computeCacheKey(
        request: SystemRecognitionRequest,
        promptHash: String,
        paramsHash: String,
        profile: ModelProfile,
    ): String {
        val material = buildString {
            append("recognition-s2-cache/1")
            append("\nsystem_id=").append(request.system.systemId)
            append("\ncrop_sha256=").append(request.system.cropSha256)
            append("\npreprocess_version=").append(request.manifest.preprocessVersion)
            append("\nsource_hash=").append(request.manifest.source.fileHash)
            append("\nprompt_version=").append(request.model.promptVersion)
            append("\nprompt_hash=").append(promptHash)
            append("\nmodel_id=").append(profile.modelId)
            append("\nmodel_version=").append(profile.modelVersion ?: "null")
            append("\nreasoning_effort=").append(profile.reasoningEffort)
            append("\nparams_hash=").append(paramsHash)
        }
        return Sha256.hex(material.encodeToByteArray())
    }

    private fun computeRequestHash(request: RecognitionModelRequest): String {
        val material = buildString {
            append("recognition-model-request/1")
            append("\nmodel_id=").append(request.model.modelId)
            append("\nmodel_version=").append(request.model.modelVersion ?: "null")
            append("\nreasoning_effort=").append(request.model.reasoningEffort)
            append("\nsystem_prompt=").append(request.systemPrompt.length).append(':').append(request.systemPrompt)
            append("\nmax_output_tokens=").append(request.maxOutputTokens)
            append("\ntemperature=").append(request.temperature)
            for (tool in request.tools) {
                append("\ntool=").append(tool.name)
                append("\ndescription=").append(tool.description)
                append("\nschema=").append(tool.parametersJsonSchema)
            }
            for (message in request.messages) {
                append("\nmessage=").append(message.role.name)
                append("\ntext=").append(message.text.length).append(':').append(message.text)
                append("\ntool_call_id=").append(message.toolCallId ?: "")
                append("\ntool_name=").append(message.toolName ?: "")
                for (image in message.images) {
                    append("\nimage=").append(image.mediaType).append(':')
                        .append(image.width).append('x').append(image.height).append(':')
                        .append(Sha256.hex(image.bytes))
                }
                for (call in message.toolCalls) {
                    append("\ntool_call=").append(call.id).append(':').append(call.name).append(':').append(call.argumentsJson)
                }
            }
        }
        return Sha256.hex(material.encodeToByteArray())
    }
}

private object StrictJsonLimits {
    const val LINE_RESULT_CHARS = 2_000_000
}
