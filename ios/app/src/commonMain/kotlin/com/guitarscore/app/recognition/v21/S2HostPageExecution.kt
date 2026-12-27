package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.agent.AgentSystemRecognizer
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.identify.IdentifyCallRecord
import com.guitarscore.core.recognition.identify.IdentifyConfig
import com.guitarscore.core.recognition.identify.IdentifyException
import com.guitarscore.core.recognition.identify.IdentifyFailureKind
import com.guitarscore.core.recognition.identify.IdentifyOutcome
import com.guitarscore.core.recognition.identify.IdentifyPromptFactory
import com.guitarscore.core.recognition.identify.IdentifyTrace
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionModelResponse
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.page.PageContractException
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource

/**
 * W-B 宿主调用账目需要而 core `IdentifyCallRecord` 没有的墙钟时间来源。
 * 返回值应是实际开始一次模型调用的 RFC3339 UTC 时间；由宿主提供，不由模型自报。
 */
internal fun interface S2HostUtcClock {
    fun nowUtc(): String
}

/**
 * 宿主显式配置的真实模型身份。提示词版本/哈希/参数哈希由 `AgentSystemRecognizer` 从
 * 实际提示词、工具 schema 和配置计算，调用方不能在这里声明或伪造。
 */
internal data class S2HostModelIdentity(
    val modelId: String,
    val modelVersion: String?,
    val reasoningEffort: String,
) {
    init {
        require(modelId.isNotBlank()) { "modelId 不能为空" }
        require(modelVersion == null || modelVersion.isNotBlank()) { "未知 modelVersion 必须为 null，不能为空串" }
        require(reasoningEffort.isNotBlank()) { "reasoningEffort 不能为空" }
    }

    /** promptVersion/promptHash/paramsHash 仅作占位，进入 S2 调用器后会由实际值覆盖。 */
    internal fun requestProfile(): ModelProfile =
        ModelProfile(modelId, modelVersion, "", "", reasoningEffort, "")
}

internal data class S2HostObservedUsage(
    val inputTokens: Int,
    val outputTokens: Int,
)

/**
 * W-B 第二段宿主侧调用账目载体（还不是冻结 `EvidenceCall`，也不写入任何页证据）。
 *
 * 一次实际 `RecognitionModelTransport.complete` 调用对应一条。`traceCall` 保留未改动的 S2
 * 调用器计算并验证过的模型/提示词/参数/请求/响应哈希与结果；下面四项来自宿主外层的
 * 直接观察，补 `IdentifyCallRecord` 所缺的上下文。两者在构造时逐一核对，不能拼接假记录。
 *
 * - `hostRecordId` 只在本页运行内定位记录，**不是**冻结 `EvidenceCall.attempt_id` 的命名口径；
 * - `stage` 尚未由 W-G05 定口径，原样保留 `traceCall.kind`（initial/tool_continue/parse_retry）；
 * - 传输失败时 `traceCall.tokenIn/tokenOut` 是调用器的 0 占位，故 `observedUsage=null` 明确未知；
 *   HTTP 传输不提供费用，`costUsd` 永远为 null（未知），不当作 0；
 * - 本边界没有缓存包装器，`hostCacheHit=false` 只说明宿主这次确实进入了注入的 transport；
 * - `traceCall.latencyMs` 是 transport 返回的响应延迟，`hostElapsedMs` 是外层实际等待时长，两者不混为一项。
 */
internal data class S2HostCallRecord(
    val hostRecordId: String,
    val systemId: String,
    val cropSha256: String,
    val traceCall: IdentifyCallRecord,
    val startedAt: String,
    val hostElapsedMs: Long,
    val hostCacheHit: Boolean = false,
    val observedUsage: S2HostObservedUsage?,
    val observedRawResponseSha256: String?,
) {
    val costUsd: Double? get() = null
}

internal data class S2HostRecognizedSystem(
    val systemId: String,
    val order: Int,
    val cropSha256: String,
    /** 本系统实际收到的继承值；首系统为 null，后续只取上一系统 S2 真实最终行。 */
    val inherited: LineAttributes?,
    val outcome: IdentifyOutcome,
    val calls: List<S2HostCallRecord>,
)

internal data class S2HostSystemFailure(
    val systemId: String,
    val kind: IdentifyFailureKind,
    val message: String,
    val trace: IdentifyTrace,
    val calls: List<S2HostCallRecord>,
)

internal enum class S2HostNotStartedReason {
    INVALID_MANIFEST,
    QUALITY_NOT_PASS,
    NO_SYSTEMS,
    INVALID_SYSTEMS,
    CROP_MISSING,
    CROP_HASH_MISMATCH,
}

/**
 * 一次宿主页运行的结果。只有 [Completed] 有全部系统的最终 `lines`；[Failed] 只保留失败前
 * 已成功的系统与已发生的调用供诊断，不提供“部分成功页”。本对象不是 S5 捕获页、
 * `AcceptedPage` 或 Score，也不表示 S3/S4 已运行。
 */
internal sealed interface S2HostPageRun {
    data class NotStarted(
        val pageIndex: Int,
        val pageId: String,
        val reason: S2HostNotStartedReason,
        val detail: String? = null,
    ) : S2HostPageRun

    data class Completed(
        val pageIndex: Int,
        val pageId: String,
        val manifestSha256: String,
        val systems: List<S2HostRecognizedSystem>,
    ) : S2HostPageRun {
        val lines: List<LineResult> get() = systems.map { it.outcome.result }
        val calls: List<S2HostCallRecord> get() = systems.flatMap { it.calls }
    }

    data class Failed(
        val pageIndex: Int,
        val pageId: String,
        val manifestSha256: String,
        val completedBeforeFailure: List<S2HostRecognizedSystem>,
        val failure: S2HostSystemFailure,
    ) : S2HostPageRun {
        val calls: List<S2HostCallRecord> get() = completedBeforeFailure.flatMap { it.calls } + failure.calls
    }
}

/**
 * V21-203 W-B 第二段：S2 宿主逐系统执行边界（纯离线可测，不读写文件/网络/产品入口）。
 *
 * 只接受 [S1RealPageOutput] 中 `quality.status=pass`、systems 非空且裁图与 manifest 字节
 * 一致的页；按 `manifest.systems` 原列表顺序执行，不重排序。首系统 `inherited=null`，
 * 后续系统只继承上一系统真实 S2 返回的谱号/调号/拍号。任何系统失败即返回 [S2HostPageRun.Failed]，
 * 没有部分成功页，也不把失败伪造成模型结果或 S4 pending。
 *
 * 注入的 [promptFactory] 决定实际提示词范围。生产工厂 [PitchLinePromptFactory] 当前仍是
 * `milestone_pitch_only` 音高/顺序子集；本执行器只忠实搬运其严格解析结果，不将其判成完整识谱。
 */
internal class S2HostPageExecutor(
    private val transport: RecognitionModelTransport,
    private val promptFactory: IdentifyPromptFactory,
    private val model: S2HostModelIdentity,
    private val clock: S2HostUtcClock,
    private val config: IdentifyConfig = IdentifyConfig(),
) {
    private data class PreparedSystem(
        val system: ManifestSystem,
        val crop: GrayPage,
    )

    private sealed interface Preparation {
        data class Ready(val manifest: PageManifest, val systems: List<PreparedSystem>) : Preparation
        data class Rejected(val reason: S2HostNotStartedReason, val detail: String?) : Preparation
    }

    suspend fun recognizePage(page: S1RealPageOutput): S2HostPageRun {
        val manifest = page.outcome.manifest
        val prepared = when (val value = prepare(page)) {
            is Preparation.Rejected -> return S2HostPageRun.NotStarted(
                manifest.pageIndex,
                manifest.pageId,
                value.reason,
                value.detail,
            )
            is Preparation.Ready -> value
        }

        val completed = mutableListOf<S2HostRecognizedSystem>()
        var inherited: LineAttributes? = null
        for (item in prepared.systems) {
            val observations = mutableListOf<S2HostWireObservation>()
            val observingTransport = ObservingTransport(transport, clock, observations)
            val recognizer = AgentSystemRecognizer(observingTransport, promptFactory, config)
            val request = SystemRecognitionRequest(
                manifest = prepared.manifest,
                system = item.system,
                crop = item.crop,
                inherited = inherited,
                model = model.requestProfile(),
            )
            val outcome = try {
                recognizer.recognizeSystemWithTrace(request)
            } catch (e: IdentifyException) {
                val calls = reconcile(
                    manifest.pageId,
                    item.system.systemId,
                    item.system.cropSha256,
                    e.trace,
                    observations,
                )
                return S2HostPageRun.Failed(
                    manifest.pageIndex,
                    manifest.pageId,
                    page.manifestSha256,
                    completed.toList(),
                    S2HostSystemFailure(item.system.systemId, e.kind, e.message, e.trace, calls),
                )
            }
            val calls = reconcile(
                manifest.pageId,
                item.system.systemId,
                item.system.cropSha256,
                outcome.trace,
                observations,
            )
            val accepted = S2HostRecognizedSystem(
                systemId = item.system.systemId,
                order = item.system.order,
                cropSha256 = item.system.cropSha256,
                inherited = inherited,
                outcome = outcome,
                calls = calls,
            )
            completed += accepted
            inherited = LineAttributes(outcome.result.clef, outcome.result.key, outcome.result.time)
        }
        return S2HostPageRun.Completed(
            manifest.pageIndex,
            manifest.pageId,
            page.manifestSha256,
            completed.toList(),
        )
    }

    private fun prepare(page: S1RealPageOutput): Preparation {
        val raw = page.manifestJson.encodeToByteArray()
        if (Sha256.hex(raw) != page.manifestSha256) {
            return Preparation.Rejected(S2HostNotStartedReason.INVALID_MANIFEST, "manifestSha256 与 manifestJson 字节不符")
        }
        val typed = try {
            PageManifestJson.parse(page.manifestJson)
        } catch (e: PageContractException) {
            return Preparation.Rejected(S2HostNotStartedReason.INVALID_MANIFEST, e.message)
        }
        if (typed != page.outcome.manifest || PageManifestJson.encode(typed) != page.manifestJson) {
            return Preparation.Rejected(S2HostNotStartedReason.INVALID_MANIFEST, "manifestJson 不是本次 S1 输出的规范原文")
        }
        if (typed.quality.status != "pass") {
            return Preparation.Rejected(S2HostNotStartedReason.QUALITY_NOT_PASS, typed.quality.status)
        }
        if (typed.noStaff || typed.systems.isEmpty()) {
            return Preparation.Rejected(S2HostNotStartedReason.NO_SYSTEMS, null)
        }
        if (typed.systems.map { it.systemId }.toSet().size != typed.systems.size) {
            return Preparation.Rejected(S2HostNotStartedReason.INVALID_SYSTEMS, "重复 systemId")
        }
        val prepared = ArrayList<PreparedSystem>(typed.systems.size)
        for ((index, system) in typed.systems.withIndex()) {
            val crop = page.outcome.crops[system.systemId]
                ?: return Preparation.Rejected(S2HostNotStartedReason.CROP_MISSING, "systems[$index] ${system.systemId}")
            val png = page.outcome.cropPngs[system.systemId]
                ?: return Preparation.Rejected(S2HostNotStartedReason.CROP_MISSING, "systems[$index] ${system.systemId} PNG")
            val expectedPng = GrayPng.encode(crop)
            if (system.cropSizePx != listOf(crop.width, crop.height) ||
                Sha256.hex(expectedPng) != system.cropSha256 ||
                !expectedPng.contentEquals(png)
            ) {
                return Preparation.Rejected(S2HostNotStartedReason.CROP_HASH_MISMATCH, "systems[$index] ${system.systemId}")
            }
            prepared += PreparedSystem(system, crop)
        }
        return Preparation.Ready(typed, prepared)
    }
}

private data class S2HostWireObservation(
    val startedAt: String,
    val elapsedMs: Long,
    val usage: S2HostObservedUsage?,
    val rawResponseSha256: String?,
    val failureClass: String?,
)

/**
 * 注入到未改动 S2 调用器的外层观察器：只转发一次 complete 并记录实际起止时间、响应 usage
 * 与原文哈希；不重试、不改请求/响应、不吞取消或传输异常，也不记录请求里可能存在的敏感信息。
 */
private class ObservingTransport(
    private val delegate: RecognitionModelTransport,
    private val clock: S2HostUtcClock,
    private val observations: MutableList<S2HostWireObservation>,
) : RecognitionModelTransport {
    override suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse {
        val startedAt = clock.nowUtc()
        val validClock = S2HostUtcFormat.isValid(startedAt)
        val mark = TimeSource.Monotonic.markNow()
        if (!validClock) {
            observations += S2HostWireObservation(startedAt, 0L, null, null, "IllegalArgumentException")
            throw IllegalArgumentException("S2HostUtcClock 必须返回 RFC3339 UTC 时间")
        }
        try {
            val response = delegate.complete(request)
            val elapsed = mark.elapsedNow().inWholeMilliseconds
            observations += S2HostWireObservation(
                startedAt = startedAt,
                elapsedMs = elapsed,
                usage = S2HostObservedUsage(response.inputTokens, response.outputTokens),
                rawResponseSha256 = Sha256.hex(response.rawResponse.encodeToByteArray()),
                failureClass = null,
            )
            return response
        } catch (e: CancellationException) {
            val elapsed = mark.elapsedNow().inWholeMilliseconds
            observations += S2HostWireObservation(startedAt, elapsed, null, null, "CancellationException")
            throw e
        } catch (t: Throwable) {
            val elapsed = mark.elapsedNow().inWholeMilliseconds
            observations += S2HostWireObservation(
                startedAt,
                elapsed,
                null,
                null,
                t::class.simpleName ?: "Throwable",
            )
            throw t
        }
    }
}

private fun reconcile(
    pageId: String,
    systemId: String,
    cropSha256: String,
    trace: IdentifyTrace,
    observations: List<S2HostWireObservation>,
): List<S2HostCallRecord> {
    require(trace.calls.size == observations.size) {
        "S2 trace 调用数 ${trace.calls.size} 与宿主实际观察 ${observations.size} 不一致"
    }
    return trace.calls.mapIndexed { index, call ->
        require(call.callIndex == index + 1) { "S2 trace callIndex 不是从 1 连续递增" }
        val observed = observations[index]
        if (observed.rawResponseSha256 != null) {
            require(call.rawResponseSha256 == observed.rawResponseSha256) { "S2 trace 响应哈希与宿主观察不一致" }
            require(call.tokenIn == observed.usage!!.inputTokens && call.tokenOut == observed.usage.outputTokens) {
                "S2 trace usage 与宿主观察不一致"
            }
        } else {
            require(call.rawResponseSha256 == null && call.tokenIn == 0 && call.tokenOut == 0) {
                "传输失败时 S2 trace 必须保持未知响应哈希与 0 占位 token"
            }
            require(call.error == observed.failureClass) { "S2 trace 失败类别与宿主观察不一致" }
        }
        S2HostCallRecord(
            hostRecordId = "$pageId/$systemId/${call.callIndex}",
            systemId = systemId,
            cropSha256 = cropSha256,
            traceCall = call,
            startedAt = observed.startedAt,
            hostElapsedMs = observed.elapsedMs,
            hostCacheHit = false,
            observedUsage = observed.usage,
            observedRawResponseSha256 = observed.rawResponseSha256,
        )
    }
}

/** W-G05 的时间证据要求 RFC3339 的 UTC 时刻；这里只验格式/范围，不向业务层提供默认时钟。 */
internal object S2HostUtcFormat {
    private val pattern = Regex(
        "^([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})(\\.[0-9]{1,9})?Z$",
    )

    fun isValid(text: String): Boolean {
        val m = pattern.matchEntire(text) ?: return false
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val hour = m.groupValues[4].toInt()
        val minute = m.groupValues[5].toInt()
        val second = m.groupValues[6].toInt()
        if (month !in 1..12 || day !in 1..daysInMonth(year, month)) return false
        return hour in 0..23 && minute in 0..59 && second in 0..59
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        else -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
    }
}
