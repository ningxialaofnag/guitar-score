package com.guitarscore.core.recognition.localdetector

import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson
import com.guitarscore.core.recognition.identify.JsonSyntaxException

/**
 * 产品识别入口与已验证本地检测器宿主之间的本机承载协议（M1/M2 接线）。
 *
 * 这不是新的识别方法，也不改变本地检测器 worker 的 `local-pitch-detector/1.0` 协议：
 * App 只负责已冻结的 S1 页清单与原始裁图 PNG；宿主把它交给既有的
 * `LocalDetectorSystemRecognizer`（身份锁、准入、严格解析、缓存），再把严格
 * `LineResult` 原文与哈希返回。所有字段严格解析，未知字段/尾随内容/坏哈希拒绝。
 */
data class LocalDetectorHostIdentity(
    val protocolVersion: String,
    val modelId: String,
    val modelVersion: String,
    val promptVersion: String,
    val sourceSha256: String,
    val weightsSha256: String,
    val paramsHash: String,
    val device: String,
) {
    init {
        require(protocolVersion == LOCAL_DETECTOR_WORKER_PROTOCOL) { "不支持的检测器协议 '$protocolVersion'" }
        require(modelId.isNotBlank()) { "modelId 不能为空" }
        require(modelVersion.isNotBlank()) { "modelVersion 不能为空" }
        require(promptVersion.isNotBlank()) { "promptVersion 不能为空" }
        require(sourceSha256.matches(HEX64)) { "sourceSha256 应为 64 位小写 hex" }
        require(weightsSha256.matches(HEX64)) { "weightsSha256 应为 64 位小写 hex" }
        require(paramsHash.matches(HEX64)) { "paramsHash 应为 64 位小写 hex" }
        require(device.isNotBlank()) { "device 不能为空" }
    }

    companion object {
        private val HEX64 = Regex("^[0-9a-f]{64}$")
    }
}

const val LOCAL_DETECTOR_WORKER_PROTOCOL = "local-pitch-detector/1.0"
const val LOCAL_RECOGNITION_HOST_PROTOCOL = "local-recognition-host/1.0"

data class LocalDetectorHostRequest(
    val manifestJson: String,
    val systemId: String,
    val cropPngBase64: String,
    /** RFC-2026-013：紧接原裁图下方的独立力度上下文带；base64 可选。 */
    val contextPngBase64: String? = null,
    /** 原裁图上方独立指法上下文带（只供印刷右手指法像素识别）；base64 可选。 */
    val fingerContextPngBase64: String? = null,
    /** RFC-2026-017：原裁图上方更高的表情文字上下文带；只供像素 OCR，不进入检测输入。 */
    val expressionContextPngBase64: String? = null,
) {
    init {
        require(manifestJson.isNotBlank()) { "manifestJson 不能为空" }
        require(systemId.matches(Regex("^p[0-9]{3}-s[0-9]{2}$"))) { "systemId 不合格：$systemId" }
        require(cropPngBase64.isNotBlank()) { "cropPngBase64 不能为空" }
        require(contextPngBase64 == null || contextPngBase64.isNotBlank()) { "contextPngBase64 不能为空串" }
        require(fingerContextPngBase64 == null || fingerContextPngBase64.isNotBlank()) { "fingerContextPngBase64 不能为空串" }
        require(expressionContextPngBase64 == null || expressionContextPngBase64.isNotBlank()) {
            "expressionContextPngBase64 不能为空串"
        }
    }
}

data class LocalDetectorHostResponse(
    val identity: LocalDetectorHostIdentity,
    val lineResultJson: String,
    val lineResultSha256: String,
) {
    init {
        require(lineResultJson.isNotBlank()) { "lineResultJson 不能为空" }
        require(lineResultSha256.matches(Regex("^[0-9a-f]{64}$"))) { "lineResultSha256 应为 64 位小写 hex" }
    }
}

data class LocalDetectorHostError(
    val code: String,
    val message: String,
    val retryable: Boolean,
)

class LocalDetectorHostProtocolException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

object LocalDetectorHostProtocol {
    const val PROTOCOL_VERSION = LOCAL_RECOGNITION_HOST_PROTOCOL
    const val RECOGNIZE_SYSTEM_PATH = "/v1/recognize-system"
    const val IDENTITY_PATH = "/v1/identity"
    const val DEFAULT_MAX_CHARS = 64 * 1024 * 1024

    private val REQUEST_KEYS = setOf(
        "protocol_version", "manifest_json", "system_id", "crop_png_base64", "context_png_base64",
        "finger_context_png_base64", "expression_context_png_base64",
    )
    private val IDENTITY_KEYS = setOf(
        "protocol_version", "model_id", "model_version", "prompt_version",
        "source_sha256", "weights_sha256", "params_hash", "device",
    )
    private val RESPONSE_KEYS = setOf(
        "protocol_version", "identity", "line_result_json", "line_result_sha256",
    )
    private val ERROR_KEYS = setOf("error")
    private val ERROR_DETAIL_KEYS = setOf("code", "message", "retryable")

    fun encodeRequest(request: LocalDetectorHostRequest): String = encode(
        obj(
            *buildList {
                add("protocol_version" to RJson.Str(PROTOCOL_VERSION))
                add("manifest_json" to RJson.Str(request.manifestJson))
                add("system_id" to RJson.Str(request.systemId))
                add("crop_png_base64" to RJson.Str(request.cropPngBase64))
                request.contextPngBase64?.let { add("context_png_base64" to RJson.Str(it)) }
                request.fingerContextPngBase64?.let { add("finger_context_png_base64" to RJson.Str(it)) }
                request.expressionContextPngBase64?.let { add("expression_context_png_base64" to RJson.Str(it)) }
            }.toTypedArray(),
        ),
    )

    fun decodeRequest(text: String, maxChars: Int = DEFAULT_MAX_CHARS): LocalDetectorHostRequest {
        val root = parseObject(
            text, REQUEST_KEYS, "$", maxChars,
            optionalKeys = setOf(
                "context_png_base64", "finger_context_png_base64", "expression_context_png_base64",
            ),
        )
        requireProtocolVersion(root)
        val request = try {
            LocalDetectorHostRequest(
                manifestJson = stringField(root, "manifest_json", "$"),
                systemId = stringField(root, "system_id", "$"),
                cropPngBase64 = stringField(root, "crop_png_base64", "$"),
                contextPngBase64 = optionalStringField(root, "context_png_base64", "$"),
                fingerContextPngBase64 = optionalStringField(root, "finger_context_png_base64", "$"),
                expressionContextPngBase64 = optionalStringField(root, "expression_context_png_base64", "$"),
            )
        } catch (e: IllegalArgumentException) {
            throw LocalDetectorHostProtocolException("请求字段不合格：${e.message}", e)
        }
        return request
    }

    fun encodeIdentity(identity: LocalDetectorHostIdentity): String = encode(identityValue(identity))

    fun decodeIdentity(text: String, maxChars: Int = DEFAULT_MAX_CHARS): LocalDetectorHostIdentity {
        val json = parse(text, "$", maxChars)
        return identityFromValue(json, "$")
    }

    fun encodeResponse(response: LocalDetectorHostResponse): String = encode(
        obj(
            "protocol_version" to RJson.Str(PROTOCOL_VERSION),
            "identity" to identityValue(response.identity),
            "line_result_json" to RJson.Str(response.lineResultJson),
            "line_result_sha256" to RJson.Str(response.lineResultSha256),
        ),
    )

    fun decodeResponse(text: String, maxChars: Int = DEFAULT_MAX_CHARS): LocalDetectorHostResponse {
        val root = parseObject(text, RESPONSE_KEYS, "$", maxChars)
        requireProtocolVersion(root)
        val identity = identityFromValue(root.getValue("identity"), "$.identity")
        val response = try {
            LocalDetectorHostResponse(
                identity = identity,
                lineResultJson = stringField(root, "line_result_json", "$"),
                lineResultSha256 = stringField(root, "line_result_sha256", "$"),
            )
        } catch (e: IllegalArgumentException) {
            throw LocalDetectorHostProtocolException("响应字段不合格：${e.message}", e)
        }
        return response
    }

    fun encodeError(code: String, message: String, retryable: Boolean): String = encode(
        obj(
            "error" to obj(
                "code" to RJson.Str(code),
                "message" to RJson.Str(message),
                "retryable" to RJson.Bool(retryable),
            ),
        ),
    )

    fun decodeError(text: String, maxChars: Int = DEFAULT_MAX_CHARS): LocalDetectorHostError {
        val root = parseObject(text, ERROR_KEYS, "$", maxChars)
        val error = objectFields(root.getValue("error"), "$.error", ERROR_DETAIL_KEYS)
        return LocalDetectorHostError(
            code = stringField(error, "code", "$.error"),
            message = stringField(error, "message", "$.error"),
            retryable = boolField(error, "retryable", "$.error"),
        )
    }

    private fun requireProtocolVersion(root: Map<String, RJson>) {
        val version = stringField(root, "protocol_version", "$")
        if (version != PROTOCOL_VERSION) {
            throw LocalDetectorHostProtocolException("不支持的本机识别宿主协议：$version")
        }
    }

    private fun identityValue(identity: LocalDetectorHostIdentity): RJson.Obj = obj(
        "protocol_version" to RJson.Str(identity.protocolVersion),
        "model_id" to RJson.Str(identity.modelId),
        "model_version" to RJson.Str(identity.modelVersion),
        "prompt_version" to RJson.Str(identity.promptVersion),
        "source_sha256" to RJson.Str(identity.sourceSha256),
        "weights_sha256" to RJson.Str(identity.weightsSha256),
        "params_hash" to RJson.Str(identity.paramsHash),
        "device" to RJson.Str(identity.device),
    )

    private fun identityFromValue(value: RJson, path: String): LocalDetectorHostIdentity {
        val o = objectFields(value, path, IDENTITY_KEYS)
        return try {
            LocalDetectorHostIdentity(
                protocolVersion = stringField(o, "protocol_version", path),
                modelId = stringField(o, "model_id", path),
                modelVersion = stringField(o, "model_version", path),
                promptVersion = stringField(o, "prompt_version", path),
                sourceSha256 = stringField(o, "source_sha256", path),
                weightsSha256 = stringField(o, "weights_sha256", path),
                paramsHash = stringField(o, "params_hash", path),
                device = stringField(o, "device", path),
            )
        } catch (e: IllegalArgumentException) {
            throw LocalDetectorHostProtocolException("$path 身份字段不合格：${e.message}", e)
        }
    }

    private fun parseObject(
        text: String,
        expected: Set<String>,
        path: String,
        maxChars: Int,
        optionalKeys: Set<String> = emptySet(),
    ): Map<String, RJson> = objectFields(parse(text, path, maxChars), path, expected, optionalKeys)

    private fun parse(text: String, path: String, maxChars: Int): RJson {
        val json = try {
            StrictJson.parse(text, maxChars = maxChars)
        } catch (e: JsonSyntaxException) {
            throw LocalDetectorHostProtocolException("$path：JSON 语法错误：${e.message}", e)
        }
        return json
    }

    private fun objectFields(
        value: RJson, path: String, expected: Set<String>, optionalKeys: Set<String> = emptySet(),
    ): Map<String, RJson> {
        val o = (value as? RJson.Obj)?.fields
            ?: throw LocalDetectorHostProtocolException("$path 应为对象")
        val missing = expected - o.keys - optionalKeys
        val unknown = o.keys - expected
        if (missing.isNotEmpty()) throw LocalDetectorHostProtocolException("$path 缺少字段：${missing.sorted()}")
        if (unknown.isNotEmpty()) throw LocalDetectorHostProtocolException("$path 有未知字段：${unknown.sorted()}")
        return o
    }

    private fun stringField(o: Map<String, RJson>, name: String, path: String): String =
        (o[name] as? RJson.Str)?.value
            ?: throw LocalDetectorHostProtocolException("$path.$name 应为字符串")

    private fun optionalStringField(o: Map<String, RJson>, name: String, path: String): String? =
        when (val value = o[name]) {
            null -> null
            is RJson.Str -> value.value
            else -> throw LocalDetectorHostProtocolException("$path.$name 应为字符串")
        }

    private fun boolField(o: Map<String, RJson>, name: String, path: String): Boolean =
        (o[name] as? RJson.Bool)?.value
            ?: throw LocalDetectorHostProtocolException("$path.$name 应为布尔")

    private fun obj(vararg fields: Pair<String, RJson>): RJson.Obj = RJson.Obj(linkedMapOf(*fields))

    private fun encode(value: RJson): String = StrictJson.stringify(value)
}
