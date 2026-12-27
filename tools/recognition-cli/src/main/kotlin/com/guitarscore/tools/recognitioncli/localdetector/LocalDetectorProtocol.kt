package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.contracts.LineResult

internal const val LOCAL_DETECTOR_PROTOCOL_VERSION = "local-pitch-detector/1.0"
internal const val LOCAL_DETECTOR_DEFAULT_WIDTH = 2380

internal val HASH_HEX_64 = Regex("^[0-9a-f]{64}$")

/**
 * 检测进程真实身份；由 worker 在握手时报告，宿主再与外部锁文件逐项比对。
 * 不把调用方口头声明的 model 名当事实。
 */
data class LocalDetectorIdentity(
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
        require(protocolVersion == LOCAL_DETECTOR_PROTOCOL_VERSION) { "不支持的协议版本 '$protocolVersion'" }
        require(modelId.isNotBlank()) { "modelId 不能为空" }
        require(modelVersion.isNotBlank()) { "modelVersion 不能为空" }
        require(promptVersion.isNotBlank()) { "promptVersion 不能为空" }
        require(sourceSha256.matches(HASH_HEX_64)) { "sourceSha256 应为 64 位小写 hex" }
        require(weightsSha256.matches(HASH_HEX_64)) { "weightsSha256 应为 64 位小写 hex" }
        require(paramsHash.matches(HASH_HEX_64)) { "paramsHash 应为 64 位小写 hex" }
        require(device.isNotBlank()) { "device 不能为空" }
    }

    internal fun toJson(): HJson.Obj = HostJson.obj(
        "protocol_version" to HostJson.str(protocolVersion),
        "model_id" to HostJson.str(modelId),
        "model_version" to HostJson.str(modelVersion),
        "prompt_version" to HostJson.str(promptVersion),
        "source_sha256" to HostJson.str(sourceSha256),
        "weights_sha256" to HostJson.str(weightsSha256),
        "params_hash" to HostJson.str(paramsHash),
        "device" to HostJson.str(device),
    )

    companion object {
        internal fun parse(value: HJson, path: String): LocalDetectorIdentity {
            val o = HostJson.asObj(value, path)
            fun field(name: String): String =
                HostJson.asStr(o.fields[name] ?: throw HJsonException("$path.$name 缺失"), "$path.$name")
            return LocalDetectorIdentity(
                protocolVersion = field("protocol_version"),
                modelId = field("model_id"),
                modelVersion = field("model_version"),
                promptVersion = field("prompt_version"),
                sourceSha256 = field("source_sha256"),
                weightsSha256 = field("weights_sha256"),
                paramsHash = field("params_hash"),
                device = field("device"),
            )
        }
    }
}

/** 一次检测调用只给已经通过宿主准入的原始 S1 裁图像素、系统与预处理身份。 */
data class LocalDetectorInvocation(
    val systemId: String,
    val cropPngBytes: ByteArray,
    val cropSha256: String,
    val preprocessVersion: String,
    val lineSpacingPx: Double,
    val detectorWidth: Int = LOCAL_DETECTOR_DEFAULT_WIDTH,
    /** RFC-2026-013：只供动态像素识别的独立上下文带；不进入模型输入。 */
    val contextPngBytes: ByteArray? = null,
    /** 只供上方印刷右手指法像素识别的独立上下文带；不进入模型输入。 */
    val fingerContextPngBytes: ByteArray? = null,
    /** RFC-2026-017 只供上方表情文字 OCR 的独立上下文带；不进入模型输入。 */
    val expressionContextPngBytes: ByteArray? = null,
) {
    init {
        require(cropPngBytes.isNotEmpty()) { "cropPngBytes 不能为空" }
        require(cropSha256.matches(HASH_HEX_64)) { "cropSha256 应为 64 位小写 hex" }
        require(preprocessVersion.isNotBlank()) { "preprocessVersion 不能为空" }
        require(lineSpacingPx.isFinite() && lineSpacingPx > 0.0) { "lineSpacingPx 必须为正的有限数" }
        require(detectorWidth > 0) { "detectorWidth 必须为正" }
        require(contextPngBytes == null || contextPngBytes.isNotEmpty()) { "contextPngBytes 不能为空数组" }
        require(fingerContextPngBytes == null || fingerContextPngBytes.isNotEmpty()) { "fingerContextPngBytes 不能为空数组" }
        require(expressionContextPngBytes == null || expressionContextPngBytes.isNotEmpty()) {
            "expressionContextPngBytes 不能为空数组"
        }
    }
}

data class LocalDetectorResponse(
    val identity: LocalDetectorIdentity,
    val lineResultJson: String,
    val lineResultSha256: String,
) {
    init {
        require(lineResultJson.isNotEmpty()) { "lineResultJson 不能为空" }
        require(lineResultSha256.matches(HASH_HEX_64)) { "lineResultSha256 应为 64 位小写 hex" }
    }
}

/**
 * 宿主侧检测传输接口。生产实现是一个受管的本机子进程；测试可注入假实现。
 * 所有失败都抛异常，绝不返回半成品 LineResult。
 */
interface LocalDetectorTransport : AutoCloseable {
    fun describe(): LocalDetectorIdentity
    fun recognize(invocation: LocalDetectorInvocation): LocalDetectorResponse
    override fun close()
}

open class LocalDetectorException(message: String, cause: Throwable? = null) : Exception(message, cause)

class LocalDetectorUnavailableException(message: String, cause: Throwable? = null) :
    LocalDetectorException(message, cause)

class LocalDetectorProtocolException(message: String, cause: Throwable? = null) :
    LocalDetectorException(message, cause)

class LocalDetectorTimeoutException(message: String) : LocalDetectorException(message)

class LocalDetectorBindingException(message: String) : LocalDetectorException(message)

/** worker 明确拒绝本次请求；失败绝不入缓存。 */
class LocalDetectorRejectedException(
    val code: String,
    val retryable: Boolean,
    message: String,
) : LocalDetectorException("检测器拒绝请求 [$code]: $message")

/**
 * 本地检测缓存键：覆盖真正影响结果的输入与模型/代码/权重/参数身份。
 * 长度前缀规范化后做 SHA-256；不是模型调用缓存键，也不复用 LLM prompt cache key。
 */
object LocalDetectorCacheKeys {
    fun keyFor(
        identity: LocalDetectorIdentity,
        invocation: LocalDetectorInvocation,
    ): String {
        val material = buildString {
            append("local-pitch-detector-cache-key/1\n")
            field("protocol_version", identity.protocolVersion)
            field("model_id", identity.modelId)
            field("model_version", identity.modelVersion)
            field("prompt_version", identity.promptVersion)
            field("source_sha256", identity.sourceSha256)
            field("weights_sha256", identity.weightsSha256)
            field("params_hash", identity.paramsHash)
            field("device", identity.device)
            field("preprocess_version", invocation.preprocessVersion)
            field("crop_sha256", invocation.cropSha256)
            field("system_id", invocation.systemId)
            field("line_spacing_px", invocation.lineSpacingPx.toString())
            field("detector_width", invocation.detectorWidth.toString())
            field(
                "context_png_sha256",
                invocation.contextPngBytes?.let {
                    com.guitarscore.core.recognition.preprocess.Sha256.hex(it)
                } ?: "none",
            )
            field(
                "finger_context_png_sha256",
                invocation.fingerContextPngBytes?.let {
                    com.guitarscore.core.recognition.preprocess.Sha256.hex(it)
                } ?: "none",
            )
        }
        return com.guitarscore.core.recognition.preprocess.Sha256.hex(material.encodeToByteArray())
    }

    private fun StringBuilder.field(name: String, value: String) {
        append(name).append('=').append(value.length).append(':').append(value).append('\n')
    }
}

private fun identityFingerprint(identity: LocalDetectorIdentity): String =
    HostJson.stringify(identity.toJson())

internal fun String.sha256Hex(): String =
    com.guitarscore.core.recognition.preprocess.Sha256.hex(encodeToByteArray())

internal fun ByteArray.sha256Hex(): String =
    com.guitarscore.core.recognition.preprocess.Sha256.hex(this)

internal fun LocalDetectorIdentity.fingerprint(): String = identityFingerprint(this)
