package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.contracts.EvidenceCall

/**
 * W-G05 的「不能表达」不是零值或空占位，而是整份候选阻塞。
 *
 * `EvidenceCall` 的 token 是有符号非负整数、`raw_response_sha256` 是必填 64 位小写十六进制，
 * 所以传输失败（未知 token、没有原始响应）不能用 0 或全零哈希冒充。费用与 `error` 允许 null /
 * 非空，因此实际响应后的失败仍可由契约表达。调用处的类别（工具续轮/解析重问）没有冻结字段，
 * 仍保留在 [S2HostCallRecord.traceCall] 中；投影只保存下面明确列出的粗粒度阶段。
 */
internal enum class S2HostEvidenceBlockerCode {
    EMPTY_CALL_LEDGER,
    UNMAPPED_CALL_KIND,
    INVALID_SYSTEM_ID,
    INVALID_CROP_SHA256,
    INVALID_STARTED_AT,
    NEGATIVE_LATENCY_MS,
    MISSING_RAW_RESPONSE_SHA256,
    INVALID_RAW_RESPONSE_SHA256,
    MISSING_OBSERVED_USAGE,
    NEGATIVE_TOKEN_COUNT,
    TRACE_RESPONSE_MISMATCH,
    TRACE_USAGE_MISMATCH,
    INVALID_TRACE_METADATA,
    INVALID_CALL_INDEX,
    NONCONTIGUOUS_SYSTEM_CALLS,
    DUPLICATE_ATTEMPT_ID,
    INVALID_S4_ATTEMPT_ID,
    S4_SYSTEM_ID_MISSING_OR_UNKNOWN,
}

internal data class S2HostEvidenceBlocker(
    /** 零起始的输入调用序号；整份/跨调用问题为 null。 */
    val recordIndex: Int?,
    val code: S2HostEvidenceBlockerCode,
    val detail: String,
)

internal sealed interface S2HostEvidenceCallProjection {
    /**
     * 只表示“这些调用逐条可被 EvidenceCall 无假造地承载”，不证明整页识别成功，也不产生页证据。
     * 调用方仍须持有成功且完整的页结果与其它证据边界后才能使用这些调用。
     */
    data class Admitted(val calls: List<EvidenceCall>) : S2HostEvidenceCallProjection

    /** 任一输入调用不可投影则整份不返回部分 [calls]，不静默丢失败调用。 */
    data class Blocked(val blockers: List<S2HostEvidenceBlocker>) : S2HostEvidenceCallProjection
}

internal data class S2HostEvidenceMergeCandidate(
    val calls: List<EvidenceCall>,
)

internal sealed interface S2HostEvidenceMergeResult {
    data class Admitted(val candidate: S2HostEvidenceMergeCandidate) : S2HostEvidenceMergeResult
    data class Blocked(val blockers: List<S2HostEvidenceBlocker>) : S2HostEvidenceMergeResult
}

/**
 * v77 / W-B 第三段的有界离线投影，仅把宿主已对账的 S2 调用账目映射成冻结 DTO，不写证据文件。
 *
 * 阶段映射是此内部交接的保守政策，不改 schema：
 * - `initial` → `s2_initial`；
 * - `tool_continue`、`parse_retry` → `s2_line`（同一行识别内部的后续调用）；
 * - 不使用 `s2_blind`；未知 kind 整份拒绝。
 *
 * `latency_ms` 取 transport 的 `traceCall.latencyMs`（与 S2 已观测值一致）；宿主持有的
 * `hostElapsedMs` 是外层等待时间，契约没有第二个延迟字段，不混写成 `latency_ms`。
 * 费用保持 null（未知），不写 0。`cache_hit` 取宿主直接观察的 `hostCacheHit`。
 * `attempt_id` 是确定性的 `s2-<systemId>-<stage>-c<callIndex>`，不是内部定位用的 `hostRecordId`。
 */
internal object S2HostEvidenceProjector {
    private val SYSTEM_ID = Regex("^p[0-9]{3}-s[0-9]{2}$")
    private val HEX64 = Regex("^[0-9a-f]{64}$")

    fun stageForTraceKind(kind: String): String? = when (kind) {
        "initial" -> "s2_initial"
        "tool_continue", "parse_retry" -> "s2_line"
        else -> null
    }

    fun attemptId(systemId: String, stage: String, callIndex: Int): String =
        "s2-$systemId-$stage-c$callIndex"

    fun project(records: List<S2HostCallRecord>): S2HostEvidenceCallProjection {
        if (records.isEmpty()) {
            return blocked(null, S2HostEvidenceBlockerCode.EMPTY_CALL_LEDGER, "没有可投影的 S2 调用")
        }
        val blockers = mutableListOf<S2HostEvidenceBlocker>()
        val calls = ArrayList<EvidenceCall>(records.size)
        val seenAttemptIds = mutableSetOf<String>()
        val closedSystems = mutableSetOf<String>()
        var currentSystem: String? = null
        var expectedCallIndex = 1

        for ((recordIndex, record) in records.withIndex()) {
            val trace = record.traceCall
            fun block(code: S2HostEvidenceBlockerCode, detail: String) {
                blockers += S2HostEvidenceBlocker(recordIndex, code, detail)
            }

            if (record.systemId != currentSystem) {
                currentSystem?.let { closedSystems += it }
                if (record.systemId in closedSystems) {
                    block(S2HostEvidenceBlockerCode.NONCONTIGUOUS_SYSTEM_CALLS, "系统 ${record.systemId} 的调用不是连续块")
                }
                currentSystem = record.systemId
                expectedCallIndex = 1
            }
            if (trace.callIndex != expectedCallIndex) {
                block(
                    S2HostEvidenceBlockerCode.INVALID_CALL_INDEX,
                    "系统 ${record.systemId} 期望 callIndex=$expectedCallIndex，实际 ${trace.callIndex}",
                )
            }
            expectedCallIndex = if (trace.callIndex > 0) trace.callIndex + 1 else expectedCallIndex + 1

            if (!SYSTEM_ID.matches(record.systemId)) {
                block(S2HostEvidenceBlockerCode.INVALID_SYSTEM_ID, "systemId=${record.systemId}")
            }
            if (!HEX64.matches(record.cropSha256)) {
                block(S2HostEvidenceBlockerCode.INVALID_CROP_SHA256, "cropSha256 不是 64 位小写十六进制")
            }
            if (!S2HostUtcFormat.isValid(record.startedAt)) {
                block(S2HostEvidenceBlockerCode.INVALID_STARTED_AT, "startedAt 不是严格 RFC3339 UTC")
            }
            if (trace.latencyMs < 0) {
                block(S2HostEvidenceBlockerCode.NEGATIVE_LATENCY_MS, "transport latencyMs=${trace.latencyMs}")
            }

            val traceModelVersion = trace.modelVersion
            val traceMetadataValid =
                trace.modelId.isNotBlank() &&
                    (traceModelVersion == null || traceModelVersion.isNotBlank()) &&
                    trace.promptVersion.isNotBlank() &&
                    HEX64.matches(trace.promptHash) &&
                    trace.reasoningEffort.isNotBlank() &&
                    HEX64.matches(trace.paramsHash) &&
                    HEX64.matches(trace.cacheKey)
            if (!traceMetadataValid) {
                block(S2HostEvidenceBlockerCode.INVALID_TRACE_METADATA, "S2 trace 的模型/提示词/参数/缓存元数据非法")
            }

            val observedRaw = record.observedRawResponseSha256
            val observedUsage = record.observedUsage
            if (observedRaw == null) {
                block(
                    S2HostEvidenceBlockerCode.MISSING_RAW_RESPONSE_SHA256,
                    "没有原始响应可哈希（传输失败），不能写全零或空哈希",
                )
            } else if (!HEX64.matches(observedRaw)) {
                block(S2HostEvidenceBlockerCode.INVALID_RAW_RESPONSE_SHA256, "observedRawResponseSha256 非法")
            } else if (trace.rawResponseSha256 != observedRaw) {
                block(S2HostEvidenceBlockerCode.TRACE_RESPONSE_MISMATCH, "S2 trace 响应哈希与宿主观察不一致")
            }
            if (observedUsage == null) {
                block(S2HostEvidenceBlockerCode.MISSING_OBSERVED_USAGE, "token 用量未知，不能写 0 冒充实际用量")
            } else {
                if (observedUsage.inputTokens < 0 || observedUsage.outputTokens < 0) {
                    block(S2HostEvidenceBlockerCode.NEGATIVE_TOKEN_COUNT, "宿主观察 token 为负")
                } else if (trace.tokenIn != observedUsage.inputTokens || trace.tokenOut != observedUsage.outputTokens) {
                    block(S2HostEvidenceBlockerCode.TRACE_USAGE_MISMATCH, "S2 trace usage 与宿主观察不一致")
                }
            }

            val stage = stageForTraceKind(trace.kind)
            if (stage == null) {
                block(S2HostEvidenceBlockerCode.UNMAPPED_CALL_KIND, "kind=${trace.kind} 没有已定义的候选阶段")
            }
            if (observedRaw != null && observedUsage != null && stage != null) {
                val attemptId = attemptId(record.systemId, stage, trace.callIndex)
                if (!seenAttemptIds.add(attemptId)) {
                    block(S2HostEvidenceBlockerCode.DUPLICATE_ATTEMPT_ID, "attempt_id=$attemptId 重复")
                }
                calls += EvidenceCall(
                    attemptId = attemptId,
                    stage = stage,
                    systemId = record.systemId,
                    cropSha256 = record.cropSha256,
                    modelId = trace.modelId,
                    modelVersion = trace.modelVersion,
                    promptVersion = trace.promptVersion,
                    promptHash = trace.promptHash,
                    reasoningEffort = trace.reasoningEffort,
                    paramsHash = trace.paramsHash,
                    cacheKey = trace.cacheKey,
                    cacheHit = record.hostCacheHit,
                    startedAt = record.startedAt,
                    latencyMs = trace.latencyMs,
                    tokenIn = observedUsage.inputTokens,
                    tokenOut = observedUsage.outputTokens,
                    costUsd = record.costUsd,
                    rawResponseSha256 = observedRaw,
                    stopReason = trace.stopReason,
                    error = trace.error,
                )
            }
        }
        return if (blockers.isEmpty()) {
            S2HostEvidenceCallProjection.Admitted(calls)
        } else {
            S2HostEvidenceCallProjection.Blocked(blockers)
        }
    }

    private fun blocked(
        recordIndex: Int?,
        code: S2HostEvidenceBlockerCode,
        detail: String,
    ): S2HostEvidenceCallProjection.Blocked =
        S2HostEvidenceCallProjection.Blocked(listOf(S2HostEvidenceBlocker(recordIndex, code, detail)))
}

/**
 * 仅形成 S2+S4 调用列表的合并候选，不构造 `PageLineOutcome`、不调用页 finalizer、不落盘。
 *
 * 输出顺序为 S2 系统首次出现顺序：每个系统先放该系统的 S2 调用（原序），再放该系统的 S4
 * 调用（输入原序）。这与页 finalizer 按 `outcomes` 顺序拼接每行 `calls` 的确定性顺序一致。
 * 任一 S2 账目不可投影、S4 的 system_id 为空或不属于本页 S2 系统、attempt_id 为空或重复，
 * 都整份阻塞，不返回部分合并。
 */
internal object S2HostEvidenceMerger {
    fun merge(
        s2Records: List<S2HostCallRecord>,
        s4Calls: List<EvidenceCall>,
    ): S2HostEvidenceMergeResult {
        val projection = when (val p = S2HostEvidenceProjector.project(s2Records)) {
            is S2HostEvidenceCallProjection.Blocked -> return S2HostEvidenceMergeResult.Blocked(p.blockers)
            is S2HostEvidenceCallProjection.Admitted -> p.calls
        }
        val blockers = mutableListOf<S2HostEvidenceBlocker>()
        val systemOrder = s2Records.map { it.systemId }.distinct()
        val knownSystems = systemOrder.toSet()
        val s4BySystem = LinkedHashMap<String, MutableList<EvidenceCall>>()
        val seenAttemptIds = projection.map { it.attemptId }.toMutableSet()
        for ((index, call) in s4Calls.withIndex()) {
            if (call.attemptId.isBlank()) {
                blockers += S2HostEvidenceBlocker(
                    index,
                    S2HostEvidenceBlockerCode.INVALID_S4_ATTEMPT_ID,
                    "S4 调用 attemptId 为空",
                )
            } else if (!seenAttemptIds.add(call.attemptId)) {
                blockers += S2HostEvidenceBlocker(
                    index,
                    S2HostEvidenceBlockerCode.DUPLICATE_ATTEMPT_ID,
                    "attemptId=${call.attemptId} 与 S2 或其它 S4 调用重复",
                )
            }
            val systemId = call.systemId
            if (systemId == null || systemId !in knownSystems) {
                blockers += S2HostEvidenceBlocker(
                    index,
                    S2HostEvidenceBlockerCode.S4_SYSTEM_ID_MISSING_OR_UNKNOWN,
                    "S4 调用的 system_id 为空或不是本页 S2 系统",
                )
            } else {
                s4BySystem.getOrPut(systemId) { mutableListOf() } += call
            }
        }
        if (blockers.isNotEmpty()) return S2HostEvidenceMergeResult.Blocked(blockers)
        val merged = ArrayList<EvidenceCall>(projection.size + s4Calls.size)
        for (systemId in systemOrder) {
            merged += projection.filter { it.systemId == systemId }
            s4BySystem[systemId]?.let { merged += it }
        }
        return S2HostEvidenceMergeResult.Admitted(S2HostEvidenceMergeCandidate(merged))
    }
}
