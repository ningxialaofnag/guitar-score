package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.SystemRecognizer
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.identify.LineResultParseException
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.preprocess.GrayPng

/** 经过全部绑定校验的检测结果；raw JSON 与严格解析对象一起返回，供宿主审计/落盘。 */
data class LocalDetectorRecognition(
    val result: LineResult,
    val lineResultJson: String,
)

private val LOCAL_SYSTEM_ID = Regex("""^p(\d{3})-s(\d{2})$""")

private fun systemOrderOrNull(systemId: String): Pair<Int, Int>? {
    val match = LOCAL_SYSTEM_ID.matchEntire(systemId) ?: return null
    return match.groupValues[1].toInt() to match.groupValues[2].toInt()
}

/**
 * v2.3 本地符号检测的 **JVM 宿主组件** 边界，不是会调 LLM 的 AgentSystemRecognizer。
 *
 * - 进入：只接受 S1 quality=pass、非 noStaff、系统属于该 manifest、裁图像素对应 PNG
 *   的 SHA-256 等于 manifest.cropSha256 的请求；不合格输入直接拒绝，不悄然修改。
 * - 握手：启动时向 worker 取实际身份，与调用方给出的 expectedIdentity 逐项相等才可调用。
 * - 出：先核对响应身份、响应原文 SHA-256，再交给 core 的冻结严格解析器；解析后的
 *   system_id/crop_sha256/model_id/model_version/prompt_version 必须逐项绑定本次请求。
 * - 缓存：只缓存完成全部校验的成功结果；同键直接返回、不再调 worker。任何异常不缓存。
 * - 边界：仅音高里程碑（占位字段由 worker 在 LineResult warnings 中声明），置信度未标定；
 *   不是三端可携带实现，不修改 S3/S4/S5，不接产品开关。
 *
 * 调用方应在工作线程调用 [recognizeLocal]；suspend 重载只是接口适配，不做线程调度。
 * [SystemRecognitionRequest.model] 是公共接口必填项，本实现不把它当结果事实来源；
 * 返回的模型/版本/标签只来自已握手且锁定的 worker 身份。
 */
class LocalDetectorSystemRecognizer(
    private val expectedIdentity: LocalDetectorIdentity,
    private val transport: LocalDetectorTransport,
    private val cacheCapacity: Int = DEFAULT_CACHE_CAPACITY,
) : SystemRecognizer, AutoCloseable {
    private data class CachedRecognition(
        val systemId: String,
        val recognition: LocalDetectorRecognition,
    )

    private val cache = object : LinkedHashMap<String, CachedRecognition>(16, 0.75f, true) {}

    init {
        require(cacheCapacity >= 0) { "cacheCapacity 不能为负" }
        val actual = try {
            transport.describe()
        } catch (e: Throwable) {
            try {
                transport.close()
            } catch (_: Throwable) {
            }
            throw e
        }
        if (actual != expectedIdentity) {
            try {
                transport.close()
            } catch (_: Throwable) {
            }
            throw LocalDetectorProtocolException(
                "检测器握手身份与锁文件不一致：expected=${expectedIdentity.fingerprint()} actual=${actual.fingerprint()}",
            )
        }
    }

    /** 非 suspend 的工作线程入口；[recognizeSystem] 直接委托到这里。 */
    fun recognizeLocal(request: SystemRecognitionRequest): LineResult {
        return recognizeLocalDetailed(request).result
    }

    /** 与 [recognizeLocal] 同一条校验/缓存路径，额外保留已校验的严格 JSON 原文。 */
    fun recognizeLocalDetailed(request: SystemRecognitionRequest): LocalDetectorRecognition {
        val invocation = admittedInvocation(request)
        val key = LocalDetectorCacheKeys.keyFor(expectedIdentity, invocation)
        synchronized(cache) {
            cache[key]?.let { return it.recognition }
        }

        val response = transport.recognize(invocation)
        val recognition = validateResponse(response, invocation)
        if (cacheCapacity > 0) {
            synchronized(cache) {
                // The worker carries recognized clef/key/time from the
                // immediately preceding physical system.  Recomputing a
                // system therefore invalidates cached results for that system
                // and every later system; otherwise a downstream cache hit
                // could bypass the worker and retain context from the old
                // predecessor.  Pure cache hits above do not change context.
                val current = systemOrderOrNull(invocation.systemId)
                if (current != null) {
                    cache.entries.removeIf { entry ->
                        val cached = systemOrderOrNull(entry.value.systemId)
                        cached != null && (
                            cached.first > current.first ||
                                (cached.first == current.first && cached.second >= current.second)
                            )
                    }
                }
                cache[key] = CachedRecognition(invocation.systemId, recognition)
                while (cache.size > cacheCapacity) {
                    val eldest = cache.entries.iterator()
                    eldest.next()
                    eldest.remove()
                }
            }
        }
        return recognition
    }

    override suspend fun recognizeSystem(request: SystemRecognitionRequest): LineResult =
        recognizeLocal(request)

    /** 供宿主日志/证据记录：和实际调用使用同一套准入与规范化材料。 */
    fun cacheKeyFor(request: SystemRecognitionRequest): String =
        LocalDetectorCacheKeys.keyFor(expectedIdentity, admittedInvocation(request))

    fun cacheSize(): Int = synchronized(cache) { cache.size }

    override fun close() {
        transport.close()
    }

    private fun admittedInvocation(request: SystemRecognitionRequest): LocalDetectorInvocation {
        val manifest = request.manifest
        val system = request.system
        if (manifest.schemaVersion != RecognitionSchemaVersions.PAGE_MANIFEST) {
            throw LocalDetectorRejectedException(
                "MANIFEST_SCHEMA_UNSUPPORTED",
                false,
                "PageManifest schema '${manifest.schemaVersion}' 不受支持",
            )
        }
        if (manifest.quality.status != "pass") {
            throw LocalDetectorRejectedException(
                "S1_NOT_PASS",
                false,
                "S1 quality=${manifest.quality.status}，不合格页不得进入检测",
            )
        }
        if (manifest.noStaff) {
            throw LocalDetectorRejectedException("S1_NO_STAFF", false, "S1 no_staff=true，无谱表可识别")
        }
        if (manifest.systems.none { it == system }) {
            throw LocalDetectorRejectedException(
                "SYSTEM_NOT_IN_MANIFEST",
                false,
                "系统 ${system.systemId} 不在当前已校验的 PageManifest 中",
            )
        }
        if (request.crop.width != system.cropSizePx.getOrNull(0) ||
            request.crop.height != system.cropSizePx.getOrNull(1)
        ) {
            throw LocalDetectorRejectedException(
                "CROP_SIZE_MISMATCH",
                false,
                "系统 ${system.systemId} 的裁图像素尺寸与 manifest 不一致",
            )
        }
        val pngBytes = GrayPng.encode(request.crop)
        val cropSha = pngBytes.sha256Hex()
        if (cropSha != system.cropSha256) {
            throw LocalDetectorRejectedException(
                "CROP_SHA_MISMATCH",
                false,
                "系统 ${system.systemId} 的裁图像素重新编码后 SHA-256 与 manifest.cropSha256 不一致",
            )
        }
        return LocalDetectorInvocation(
            systemId = system.systemId,
            cropPngBytes = pngBytes,
            cropSha256 = cropSha,
            preprocessVersion = manifest.preprocessVersion,
            lineSpacingPx = system.lineSpacingPx,
            contextPngBytes = request.dynamicsContextPngBytes,
            fingerContextPngBytes = request.fingerContextPngBytes,
            expressionContextPngBytes = request.expressionContextPngBytes,
        )
    }

    private fun validateResponse(
        response: LocalDetectorResponse,
        invocation: LocalDetectorInvocation,
    ): LocalDetectorRecognition {
        if (response.identity != expectedIdentity) {
            throw LocalDetectorProtocolException(
                "检测响应身份与已握手身份不一致：response=${response.identity.fingerprint()}",
            )
        }
        val actualSha = response.lineResultJson.sha256Hex()
        if (actualSha != response.lineResultSha256) {
            throw LocalDetectorProtocolException(
                "检测响应 line_result 原文 SHA-256 与声明不一致：declared=${response.lineResultSha256} actual=$actualSha",
            )
        }
        val result = try {
            LineResultParser.parse(response.lineResultJson)
        } catch (e: LineResultParseException) {
            throw LocalDetectorBindingException(
                "检测器输出未通过冻结 LineResult 严格解析（${e.path}）：${e.message}",
            )
        }
        if (result.systemId != invocation.systemId) {
            throw LocalDetectorBindingException(
                "检测结果 system_id=${result.systemId} 与请求 ${invocation.systemId} 不一致",
            )
        }
        if (result.cropSha256 != invocation.cropSha256) {
            throw LocalDetectorBindingException(
                "检测结果 crop_sha256 未绑定本次原始 S1 裁图",
            )
        }
        if (result.modelId != expectedIdentity.modelId ||
            result.modelVersion != expectedIdentity.modelVersion ||
            result.promptVersion != expectedIdentity.promptVersion
        ) {
            throw LocalDetectorBindingException(
                "检测结果 model/prompt 身份与握手不一致：" +
                    "${result.modelId}/${result.modelVersion}/${result.promptVersion}",
            )
        }
        return LocalDetectorRecognition(result, response.lineResultJson)
    }

    companion object {
        const val DEFAULT_CACHE_CAPACITY = 32
    }
}
