package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.identify.IdentifyCallRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class S2HostEvidenceProjectionTest {
    private val cropSha = "a".repeat(64)
    private val rawSha = "b".repeat(64)
    private val promptSha = "1".repeat(64)
    private val paramsSha = "2".repeat(64)
    private val cacheSha = "3".repeat(64)

    private fun trace(
        callIndex: Int = 1,
        kind: String = "initial",
        raw: String? = rawSha,
        tokenIn: Int = 11,
        tokenOut: Int = 7,
        latencyMs: Long = 23,
        error: String? = null,
        stopReason: String? = "end_turn",
        modelId: String = "host-vision",
        modelVersion: String? = null,
        promptVersion: String = "p1",
        reasoningEffort: String = "high",
    ) = IdentifyCallRecord(
        callIndex = callIndex,
        kind = kind,
        modelId = modelId,
        modelVersion = modelVersion,
        promptVersion = promptVersion,
        promptHash = promptSha,
        reasoningEffort = reasoningEffort,
        paramsHash = paramsSha,
        requestSha256 = "4".repeat(64),
        rawResponseSha256 = raw,
        cacheKey = cacheSha,
        latencyMs = latencyMs,
        tokenIn = tokenIn,
        tokenOut = tokenOut,
        stopReason = stopReason,
        error = error,
    )

    private fun record(
        systemId: String = "p003-s01",
        callIndex: Int = 1,
        kind: String = "initial",
        startedAt: String = "2026-12-22T17:30:00Z",
        hostElapsedMs: Long = 40,
        observedUsage: S2HostObservedUsage? = S2HostObservedUsage(11, 7),
        observedRaw: String? = rawSha,
        traceCall: IdentifyCallRecord = trace(callIndex = callIndex, kind = kind),
    ) = S2HostCallRecord(
        hostRecordId = "p003/$systemId/$callIndex",
        systemId = systemId,
        cropSha256 = cropSha,
        traceCall = traceCall,
        startedAt = startedAt,
        hostElapsedMs = hostElapsedMs,
        hostCacheHit = false,
        observedUsage = observedUsage,
        observedRawResponseSha256 = observedRaw,
    )

    private fun admitted(records: List<S2HostCallRecord>): List<EvidenceCall> {
        val result = S2HostEvidenceProjector.project(records)
        assertTrue(result is S2HostEvidenceCallProjection.Admitted, "应能投影：$result")
        return result.calls
    }

    private fun blocked(records: List<S2HostCallRecord>): S2HostEvidenceCallProjection.Blocked {
        val result = S2HostEvidenceProjector.project(records)
        assertTrue(result is S2HostEvidenceCallProjection.Blocked, "应阻塞：$result")
        return result
    }

    private fun s4Call(
        attemptId: String,
        systemId: String?,
        stage: String = "s4_review",
    ) = EvidenceCall(
        attemptId = attemptId,
        stage = stage,
        systemId = systemId,
        cropSha256 = cropSha,
        modelId = "review-model",
        modelVersion = null,
        promptVersion = "review-p1",
        promptHash = "5".repeat(64),
        reasoningEffort = "high",
        paramsHash = "6".repeat(64),
        cacheKey = "7".repeat(64),
        cacheHit = false,
        startedAt = "2026-12-22T17:31:00Z",
        latencyMs = 30,
        tokenIn = 20,
        tokenOut = 5,
        costUsd = 0.01,
        rawResponseSha256 = "8".repeat(64),
        stopReason = "end_turn",
        error = null,
    )

    @Test
    fun initialCallMapsAllFieldsWithoutInventingObservedValues() {
        val one = admitted(listOf(record()))
        assertEquals(1, one.size)
        val call = one.single()
        assertEquals("s2-p003-s01-s2_initial-c1", call.attemptId)
        assertNotEquals("p003/p003-s01/1", call.attemptId)
        assertEquals("s2_initial", call.stage)
        assertEquals("p003-s01", call.systemId)
        assertEquals(cropSha, call.cropSha256)
        assertEquals("host-vision", call.modelId)
        assertNull(call.modelVersion)
        assertEquals("p1", call.promptVersion)
        assertEquals(promptSha, call.promptHash)
        assertEquals("high", call.reasoningEffort)
        assertEquals(paramsSha, call.paramsHash)
        assertEquals(cacheSha, call.cacheKey)
        assertEquals(false, call.cacheHit)
        assertEquals("2026-12-22T17:30:00Z", call.startedAt)
        assertEquals(23, call.latencyMs)
        assertEquals(11, call.tokenIn)
        assertEquals(7, call.tokenOut)
        assertNull(call.costUsd)
        assertEquals(rawSha, call.rawResponseSha256)
        assertEquals("end_turn", call.stopReason)
        assertNull(call.error)
    }

    @Test
    fun followUpKindsShareS2LineStageWhileSourceLedgerKeepsExactKinds() {
        val records = listOf(
            record(callIndex = 1, kind = "initial"),
            record(callIndex = 2, kind = "tool_continue"),
            record(callIndex = 3, kind = "parse_retry"),
        )
        val calls = admitted(records)
        assertEquals(listOf("s2_initial", "s2_line", "s2_line"), calls.map { it.stage })
        assertEquals(
            listOf(
                "s2-p003-s01-s2_initial-c1",
                "s2-p003-s01-s2_line-c2",
                "s2-p003-s01-s2_line-c3",
            ),
            calls.map { it.attemptId },
        )
        assertEquals(listOf("initial", "tool_continue", "parse_retry"), records.map { it.traceCall.kind })
    }

    @Test
    fun multipleSystemsKeepOrderAndDeterministicUniqueAttemptIds() {
        val records = listOf(
            record("p003-s01", 1),
            record("p003-s01", 2, kind = "tool_continue"),
            record("p003-s02", 1),
            record("p003-s02", 2, kind = "parse_retry"),
        )
        val first = admitted(records)
        val second = admitted(records)
        assertEquals(first, second)
        assertEquals(listOf("s2_initial", "s2_line", "s2_initial", "s2_line"), first.map { it.stage })
        assertEquals(4, first.map { it.attemptId }.toSet().size)
        assertEquals(listOf("p003-s01", "p003-s01", "p003-s02", "p003-s02"), first.map { it.systemId })
    }

    @Test
    fun transportFailureWithoutResponseOrUsageBlocksWholeProjection() {
        val failed = record(
            callIndex = 2,
            kind = "tool_continue",
            observedUsage = null,
            observedRaw = null,
            traceCall = trace(callIndex = 2, kind = "tool_continue", raw = null, tokenIn = 0, tokenOut = 0, error = "Timeout"),
        )
        val result = blocked(listOf(record(), failed))
        assertTrue(result.blockers.any { it.code == S2HostEvidenceBlockerCode.MISSING_RAW_RESPONSE_SHA256 && it.recordIndex == 1 })
        assertTrue(result.blockers.any { it.code == S2HostEvidenceBlockerCode.MISSING_OBSERVED_USAGE && it.recordIndex == 1 })
    }

    @Test
    fun observedResponseWithErrorIsRepresentableAndKeepsNonNullError() {
        val t = trace(error = "tool_round_limit", stopReason = "tool_use")
        val call = admitted(listOf(record(traceCall = t))).single()
        assertEquals("tool_round_limit", call.error)
        assertEquals("tool_use", call.stopReason)
        assertEquals(rawSha, call.rawResponseSha256)
    }

    @Test
    fun traceObservationMismatchBlocksInsteadOfTrustingEitherSide() {
        val rawMismatch = record(traceCall = trace(raw = "c".repeat(64)))
        val rawResult = blocked(listOf(rawMismatch))
        assertTrue(rawResult.blockers.any { it.code == S2HostEvidenceBlockerCode.TRACE_RESPONSE_MISMATCH })

        val usageMismatch = record(traceCall = trace(tokenIn = 12))
        val usageResult = blocked(listOf(usageMismatch))
        assertTrue(usageResult.blockers.any { it.code == S2HostEvidenceBlockerCode.TRACE_USAGE_MISMATCH })
    }

    @Test
    fun onlyExplicitKindTableIsAllowedAndBlindStageIsNeverInvented() {
        assertEquals("s2_initial", S2HostEvidenceProjector.stageForTraceKind("initial"))
        assertEquals("s2_line", S2HostEvidenceProjector.stageForTraceKind("tool_continue"))
        assertEquals("s2_line", S2HostEvidenceProjector.stageForTraceKind("parse_retry"))
        assertNull(S2HostEvidenceProjector.stageForTraceKind("blind"))
        assertNull(S2HostEvidenceProjector.stageForTraceKind("s2_blind"))
        val result = blocked(listOf(record(kind = "blind")))
        assertTrue(result.blockers.any { it.code == S2HostEvidenceBlockerCode.UNMAPPED_CALL_KIND })
    }

    @Test
    fun callIndexesMustStartAtOneAndSystemsMustBeContiguous() {
        val badStart = blocked(listOf(record(callIndex = 2, traceCall = trace(callIndex = 2))))
        assertTrue(badStart.blockers.any { it.code == S2HostEvidenceBlockerCode.INVALID_CALL_INDEX })

        val interleaved = listOf(
            record("p003-s01", 1),
            record("p003-s02", 1),
            record("p003-s01", 2, traceCall = trace(callIndex = 2)),
        )
        val result = blocked(interleaved)
        assertTrue(result.blockers.any { it.code == S2HostEvidenceBlockerCode.NONCONTIGUOUS_SYSTEM_CALLS })
    }

    @Test
    fun invalidTimeLatencyIdentityAndHashesBlock() {
        val badTime = record(startedAt = "2026-02-30T17:30:00Z")
        assertTrue(blocked(listOf(badTime)).blockers.any { it.code == S2HostEvidenceBlockerCode.INVALID_STARTED_AT })

        val negativeLatency = record(traceCall = trace(latencyMs = -1))
        assertTrue(blocked(listOf(negativeLatency)).blockers.any { it.code == S2HostEvidenceBlockerCode.NEGATIVE_LATENCY_MS })

        val blankModel = record(traceCall = trace(modelId = " "))
        assertTrue(blocked(listOf(blankModel)).blockers.any { it.code == S2HostEvidenceBlockerCode.INVALID_TRACE_METADATA })

        val badCrop = record().copy(cropSha256 = "not-a-sha")
        assertTrue(blocked(listOf(badCrop)).blockers.any { it.code == S2HostEvidenceBlockerCode.INVALID_CROP_SHA256 })

        val negativeTokens = record(observedUsage = S2HostObservedUsage(-1, 7))
        assertTrue(blocked(listOf(negativeTokens)).blockers.any { it.code == S2HostEvidenceBlockerCode.NEGATIVE_TOKEN_COUNT })
    }

    @Test
    fun knownZeroUsageIsKeptAsZeroAndUnknownCostRemainsNull() {
        val zero = record(
            observedUsage = S2HostObservedUsage(0, 0),
            traceCall = trace(tokenIn = 0, tokenOut = 0),
        )
        val call = admitted(listOf(zero)).single()
        assertEquals(0, call.tokenIn)
        assertEquals(0, call.tokenOut)
        assertNull(call.costUsd)
    }

    @Test
    fun mergePlacesS2BeforeS4PerSystemInS2SystemOrder() {
        val records = listOf(
            record("p003-s01", 1),
            record("p003-s01", 2, kind = "tool_continue"),
            record("p003-s02", 1),
        )
        val s4 = listOf(
            s4Call("s4-p003-s02-review", "p003-s02"),
            s4Call("s4-p003-s01-review", "p003-s01"),
            s4Call("s4-p003-s01-final", "p003-s01", "s4_final"),
        )
        val result = S2HostEvidenceMerger.merge(records, s4)
        assertTrue(result is S2HostEvidenceMergeResult.Admitted, "应合并：$result")
        assertEquals(
            listOf(
                "s2-p003-s01-s2_initial-c1",
                "s2-p003-s01-s2_line-c2",
                "s4-p003-s01-review",
                "s4-p003-s01-final",
                "s2-p003-s02-s2_initial-c1",
                "s4-p003-s02-review",
            ),
            result.candidate.calls.map { it.attemptId },
        )
    }

    @Test
    fun mergeAllowsNoS4Calls() {
        val result = S2HostEvidenceMerger.merge(listOf(record()), emptyList())
        assertTrue(result is S2HostEvidenceMergeResult.Admitted)
        assertEquals(listOf("s2-p003-s01-s2_initial-c1"), result.candidate.calls.map { it.attemptId })
    }

    @Test
    fun mergeRejectsNullOrUnknownS4System() {
        val records = listOf(record())
        val nullSystem = S2HostEvidenceMerger.merge(records, listOf(s4Call("s4-null", null)))
        assertTrue(nullSystem is S2HostEvidenceMergeResult.Blocked)
        assertTrue(nullSystem.blockers.any { it.code == S2HostEvidenceBlockerCode.S4_SYSTEM_ID_MISSING_OR_UNKNOWN })

        val unknown = S2HostEvidenceMerger.merge(records, listOf(s4Call("s4-unknown", "p003-s02")))
        assertTrue(unknown is S2HostEvidenceMergeResult.Blocked)
        assertTrue(unknown.blockers.any { it.code == S2HostEvidenceBlockerCode.S4_SYSTEM_ID_MISSING_OR_UNKNOWN })
    }

    @Test
    fun mergeRejectsDuplicateAndCollidingAttemptIds() {
        val records = listOf(record())
        val duplicates = listOf(
            s4Call("s4-p003-s01-review", "p003-s01"),
            s4Call("s4-p003-s01-review", "p003-s01", "s4_final"),
        )
        val duplicateResult = S2HostEvidenceMerger.merge(records, duplicates)
        assertTrue(duplicateResult is S2HostEvidenceMergeResult.Blocked)
        assertTrue(duplicateResult.blockers.any { it.code == S2HostEvidenceBlockerCode.DUPLICATE_ATTEMPT_ID })

        val collision = listOf(s4Call("s2-p003-s01-s2_initial-c1", "p003-s01"))
        val collisionResult = S2HostEvidenceMerger.merge(records, collision)
        assertTrue(collisionResult is S2HostEvidenceMergeResult.Blocked)
        assertTrue(collisionResult.blockers.any { it.code == S2HostEvidenceBlockerCode.DUPLICATE_ATTEMPT_ID })
    }

    @Test
    fun mergeIsBlockedWhenAnyS2CallIsUnrepresentable() {
        val missing = record(observedUsage = null, observedRaw = null, traceCall = trace(raw = null, tokenIn = 0, tokenOut = 0))
        val result = S2HostEvidenceMerger.merge(listOf(missing), listOf(s4Call("s4-p003-s01-review", "p003-s01")))
        assertTrue(result is S2HostEvidenceMergeResult.Blocked)
        assertTrue(result.blockers.any { it.code == S2HostEvidenceBlockerCode.MISSING_RAW_RESPONSE_SHA256 })
    }
}
