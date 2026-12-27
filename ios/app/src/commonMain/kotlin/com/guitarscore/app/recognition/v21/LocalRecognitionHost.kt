package com.guitarscore.app.recognition.v21

import com.guitarscore.app.llm.encodeBase64Llm
import com.guitarscore.app.llm.platformPostJson
import com.guitarscore.app.omr.NewRecognitionFailedException
import com.guitarscore.core.llmomr.HttpWireResponse
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.identify.LineResultParseException
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostIdentity
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostProtocol
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostProtocolException
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostRequest
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlinx.coroutines.CancellationException

internal expect fun localRecognitionHostBaseUrl(): String

/**
 * 已验证的本地检测器真实身份（与 `tools/local-pitch-detector/lock.json` 逐字段一致）。
 * 产品入口只接受这一身份；任何字段不一致都失败，不静默回退到旧识别或 LLM。
 */
internal val VERIFIED_LOCAL_DETECTOR_IDENTITY = LocalDetectorHostIdentity(
    protocolVersion = "local-pitch-detector/1.0",
    modelId = "copisteria/copista-28m+v12-geometry",
    modelVersion = "v12",
    promptVersion = "no-llm-prompt/v2.3-v12-s1-adapter",
    sourceSha256 = "919c31e77fc022af514e83f5b68c403ef1e31e7ca7bfcfc48d75327b49817f1b",
    weightsSha256 = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd",
    paramsHash = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55",
    device = "cpu",
)

/**
 * App → 本机识别宿主的 HTTP 承载客户端。只发送已冻结 S1 的原始 manifest/裁图，
 * 接收严格 LineResult 原文，并在 App 侧再次核对身份、哈希、系统/裁图/模型绑定。
 * 不调用旧识别、不请求 LLM、不改写或修补结果。
 */
internal fun interface LocalRecognitionSystemClient {
    suspend fun recognizeSystem(
        manifestJson: String,
        system: ManifestSystem,
        cropPngBytes: ByteArray,
        contextPngBytes: ByteArray?,
        fingerContextPngBytes: ByteArray?,
        expressionContextPngBytes: ByteArray?,
    ): LineResult
}

internal class LocalRecognitionHostClient(
    private val baseUrl: String = localRecognitionHostBaseUrl(),
    private val expectedIdentity: LocalDetectorHostIdentity = VERIFIED_LOCAL_DETECTOR_IDENTITY,
    private val post: suspend (
        url: String,
        headers: Map<String, String>,
        body: String,
        timeoutMs: Long,
    ) -> HttpWireResponse = ::platformPostJson,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : LocalRecognitionSystemClient {
    override suspend fun recognizeSystem(
        manifestJson: String,
        system: ManifestSystem,
        cropPngBytes: ByteArray,
        contextPngBytes: ByteArray?,
        fingerContextPngBytes: ByteArray?,
        expressionContextPngBytes: ByteArray?,
    ): LineResult {
        val request = LocalDetectorHostRequest(
            manifestJson = manifestJson,
            systemId = system.systemId,
            cropPngBase64 = encodeBase64Llm(cropPngBytes),
            contextPngBase64 = contextPngBytes?.let { encodeBase64Llm(it) },
            fingerContextPngBase64 = fingerContextPngBytes?.let { encodeBase64Llm(it) },
            expressionContextPngBase64 = expressionContextPngBytes?.let { encodeBase64Llm(it) },
        )
        val url = baseUrl.trimEnd('/') + LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH
        val body = try {
            LocalDetectorHostProtocol.encodeRequest(request)
        } catch (e: IllegalArgumentException) {
            throw NewRecognitionFailedException("新识别请求不合格：${e.message}")
        }
        val wire = try {
            post(
                url,
                mapOf("content-type" to "application/json", "accept" to "application/json"),
                body,
                timeoutMs,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw NewRecognitionFailedException(
                "新识别：无法连接本机识别宿主（${e::class.simpleName ?: "网络错误"}）。旧识别不会兜底",
            )
        }
        if (wire.status != 200) {
            throw NewRecognitionFailedException(
                "新识别：本机识别宿主返回失败（${hostError(wire)}）。旧识别不会兜底",
            )
        }
        val response = try {
            LocalDetectorHostProtocol.decodeResponse(wire.body)
        } catch (e: LocalDetectorHostProtocolException) {
            throw NewRecognitionFailedException("新识别：本机识别宿主响应不合格（${e.message}）")
        }
        if (response.identity != expectedIdentity) {
            throw NewRecognitionFailedException("新识别：检测器身份与已锁定的本地检测器不一致，拒绝结果")
        }
        val actualSha = Sha256.hex(response.lineResultJson.encodeToByteArray())
        if (actualSha != response.lineResultSha256) {
            throw NewRecognitionFailedException("新识别：检测结果原文哈希不一致，拒绝结果")
        }
        val parsed = try {
            LineResultParser.parse(response.lineResultJson)
        } catch (e: LineResultParseException) {
            throw NewRecognitionFailedException("新识别：检测结果未通过严格解析（${e.path}）：${e.message}")
        }
        if (parsed.systemId != system.systemId) {
            throw NewRecognitionFailedException(
                "新识别：检测结果系统 ${parsed.systemId} 与请求 ${system.systemId} 不一致",
            )
        }
        if (parsed.cropSha256 != system.cropSha256) {
            throw NewRecognitionFailedException("新识别：检测结果未绑定本次原始 S1 裁图")
        }
        if (parsed.modelId != expectedIdentity.modelId ||
            parsed.modelVersion != expectedIdentity.modelVersion ||
            parsed.promptVersion != expectedIdentity.promptVersion
        ) {
            throw NewRecognitionFailedException(
                "新识别：检测结果模型/提示口径与锁定身份不一致",
            )
        }
        return parsed
    }

    private fun hostError(wire: HttpWireResponse): String {
        val detail = try {
            val error = LocalDetectorHostProtocol.decodeError(wire.body)
            "${error.code}：${error.message}"
        } catch (_: Exception) {
            "HTTP ${wire.status}"
        }
        return "HTTP ${wire.status}，$detail"
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 300_000L
    }
}
