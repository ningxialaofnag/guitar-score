package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.StageVersion
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.contracts.LineObservation
import com.guitarscore.core.recognition.evidence.S4ReviewCacheKeys
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.validate.RecognitionRuleValidator
import com.guitarscore.core.recognition.validate.RuleCarry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PW = 200
private const val PH = 100
private const val SYS = "p000-s01"

private val M1 = BBox(0.05, 0.2, 0.10, 0.3)
private val M2 = BBox(0.30, 0.2, 0.35, 0.3)
private val M3 = BBox(0.55, 0.2, 0.60, 0.3)
private val M4 = BBox(0.80, 0.2, 0.85, 0.3)

private fun page(): GrayPage = GrayPage(PW, PH, ByteArray(PW * PH) { i -> ((i * 37 + 11) % 251).toByte() })

private fun sys(): ManifestSystem {
    val t = Transform(offsetX = 20.0, offsetY = 10.0, scaleX = 1.0, scaleY = 1.0, rotationDeg = 0.0)
    return ManifestSystem(
        systemId = SYS, order = 1, bboxInPage = BBox(20.0, 10.0, 180.0, 90.0),
        cropRef = "crops/p000-s01.png", cropSha256 = "b".repeat(64),
        cropSizePx = listOf(160, 80), transform = t, lineSpacingPx = 10.0,
    )
}

private fun manifest(): PageManifest = PageManifest(
    pageIndex = 0, pageId = "p000", preprocessVersion = "test",
    renderDpi = 600.0, source = SourceInfo("c".repeat(64), PW, PH, 600.0),
    systems = listOf(sys()), noStaff = false, quality = PageQuality("pass", emptyList()),
    warnings = emptyList(), stageVersions = listOf(StageVersion("test", "1", null)),
)

private val G = Clef("G", 2, 0)
private val K = KeySignature(0, "major")
private val T = TimeSignature(4, 4)
private val ATTRS = LineAttributes(G, K, T)

private fun context(startMeasure: Int = 5) = ValidationContext(
    pageIndex = 0, expectedStartMeasure = startMeasure, initialAttributes = ATTRS,
    previousLineEndAttributes = ATTRS,
)

private fun event(
    id: String,
    bbox: BBox,
    type: String = "whole",
    duration: String = "4",
    confidence: Double = 0.95,
    step: String = "C",
    octave: Int = 4,
) = RecognitionEvent(
    id = id, kind = "note", step = step, alter = 0, octave = octave,
    duration = duration, type = type, dots = 0, rest = false, grace = false,
    voice = "v1", staff = 1, onset = null, tie = null, slur = null, tuplet = null,
    notehead = null, fingerLeft = null, fingerRight = null, tech = null,
    bbox = bbox, confidence = confidence,
)

private fun measure(
    number: Int,
    events: List<RecognitionEvent>,
    unknown: List<UnknownSymbol> = emptyList(),
) = RecognitionMeasure(
    number = number, barlineEnd = "single", attributes = null, events = events,
    texts = emptyList(), unknownSymbols = unknown, warnings = emptyList(),
)

private fun line(
    measures: List<RecognitionMeasure>,
    uncertainties: List<Uncertainty> = emptyList(),
    observations: List<LineObservation> = emptyList(),
    schemaVersion: String = RecognitionSchemaVersions.LINE_RESULT,
) = LineResult(
    systemId = SYS, cropSha256 = "b".repeat(64), modelId = "s2-test", modelVersion = null,
    promptVersion = "s2-test", clef = G, key = K, time = T, measures = measures,
    uncertainties = uncertainties, observations = observations, schemaVersion = schemaVersion,
)

private fun profile(id: String, effort: String) = ModelProfile(
    modelId = id, modelVersion = "v1", promptVersion = "s4-test-1.0.0",
    promptHash = Sha256.hex("prompt-$id".encodeToByteArray()), reasoningEffort = effort,
    paramsHash = Sha256.hex("params-$id".encodeToByteArray()),
)

private fun usage(
    responseHash: String = "a".repeat(64),
    tokenOut: Int = 12,
    cost: Double? = 0.001,
    error: String? = null,
) = S4ReviewUsage(
    startedAt = "2026-12-22T08:00:01Z", latencyMs = 123, tokenIn = 100, tokenOut = tokenOut,
    costUsd = cost, rawResponseSha256 = responseHash, stopReason = "end_turn", error = error,
)

private val reviewerModel = profile("reviewer-model", "medium")
private val finalModel = profile("final-model", "high")
private val baseConfig = S4Config(highestReasoningEffort = "high")
private val clock = { "2026-12-22T08:00:00Z" }

private val BAD = event("n1", M1, type = "quarter", duration = "1/2")
private val FIXED = BAD.copy(type = "whole", duration = "4")

private fun assertBoundProfileIdentity(expected: ModelProfile, actual: ModelProfile) {
    assertEquals(expected.modelId, actual.modelId)
    assertEquals(expected.modelVersion, actual.modelVersion)
    assertEquals(expected.reasoningEffort, actual.reasoningEffort)
    assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, actual.promptVersion)
}

class S4VerificationEngineTest {
    @Test
    fun reviewerCorrectionFixesS3RevalidatesAuditsAndKeepsOldUncertainty() = runTest {
        val uncertainty = Uncertainty("u1", 5, "n1", M1, "时值看不清", "ambiguous")
        val inputLine = line(listOf(measure(5, listOf(BAD))), listOf(uncertainty))
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                action = VerificationAction.CORRECTED,
                patch = S4Patch.ReplaceEvent(5, "n1", FIXED),
                reason = "按原图符头与符干改为全音符", evidenceCropSha256 = request.crop.pngSha256,
                usage = usage(),
            )
        }
        val outcome = S4VerificationEngine(reviewer, baseConfig, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        val initial = outcome.initialRedPoints.single()
        assertEquals(setOf(RedPointSource.S3_VIOLATION, RedPointSource.UNCERTAIN), initial.triggers.map { it.source }.toSet())
        assertEquals(setOf("R-01", "R-10"), initial.triggers.filter { it.source == RedPointSource.S3_VIOLATION }.map { it.ruleCode }.toSet())
        assertTrue(outcome.fullyResolved)
        assertTrue(outcome.pendingList.isEmpty())
        assertTrue(outcome.violations.isEmpty())
        assertEquals(FIXED, outcome.line.measures.single().events.single())
        assertEquals(listOf(uncertainty), outcome.line.uncertainties, "旧不确定必须留在原稿中，不得静默清零")

        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals(S4ReviewStage.REVIEWER, request.stage)
        assertEquals(1, request.round)
        assertBoundProfileIdentity(reviewerModel, request.model)
        assertEquals(8, request.remainingBudgetCalls)
        assertEquals("p000-s01", request.redPoint.systemId)

        val call = outcome.ledger.calls.single()
        assertEquals("s4_review", call.stage)
        assertEquals("reviewer-model", call.modelId)
        assertEquals("medium", call.reasoningEffort)
        assertEquals(100, call.tokenIn)
        assertEquals(12, call.tokenOut)
        assertEquals(0.001, call.costUsd)
        assertEquals("a".repeat(64), call.rawResponseSha256)
        assertNull(call.error)
        assertEquals(request.crop.pngSha256, call.cropSha256)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(call.cacheKey))
        assertFalse(call.cacheHit)

        val correction = outcome.ledger.corrections.single()
        assertEquals(1, correction.round)
        assertEquals("rule_violation", correction.trigger)
        assertEquals("n1", correction.eventId)
        assertEquals(5, correction.measure)
        assertEquals("reviewer-model", correction.modelId)
        assertEquals("medium", correction.reasoningEffort)
        assertEquals("2026-12-22T08:00:00Z", correction.appliedAt)
        assertEquals(call.cropSha256, correction.evidenceCropSha256)
        assertTrue(correction.revalidationPassed)
        val before = correction.before as Map<*, *>
        val after = correction.after as Map<*, *>
        assertEquals("quarter", before["type"])
        assertEquals("1/2", before["duration"])
        assertEquals("whole", after["type"])
        assertEquals("4", after["duration"])
        assertEquals("按原图符头与符干改为全音符", correction.reason)

        val attempt = outcome.ledger.attempts.single()
        assertTrue(attempt.accepted)
        assertEquals("resolved", attempt.outcome)
        assertEquals(correction.correctionId, attempt.correctionId)
        assertEquals(0, attempt.callIndex)
        assertEquals(listOf(initial.id), outcome.ledger.resolvedRedPointIds)
        assertEquals(RuleCarry(), outcome.carry)

        val evidence = outcome.toRecognitionEvidence("s4-cache/1", wallMs = 250)
        assertEquals("p000", evidence.pageId)
        assertEquals("c".repeat(64), evidence.sourceHash)
        assertEquals("test", evidence.preprocessVersion)
        assertEquals("s4-cache/1", evidence.cachePolicyVersion)
        assertEquals(1, evidence.totals.calls)
        assertEquals(250, evidence.totals.wallMs)
        assertEquals(100, evidence.totals.tokenIn)
        assertEquals(12, evidence.totals.tokenOut)
        assertEquals(0.001, evidence.totals.costUsd)
        assertEquals(listOf(call), evidence.calls)
        assertEquals(listOf(correction), evidence.corrections)
        assertTrue(evidence.violations.isEmpty())
        assertTrue(evidence.pendingList.isEmpty())
        assertNull(evidence.resultJsonSha256)
    }

    @Test
    fun failedRevalidationIsRolledBackButKeepsAuditAndEscalatesToHighestEffort() = runTest {
        val inputLine = line(listOf(measure(5, listOf(BAD))))
        val requests = mutableListOf<S4ReviewRequest>()
        val wrongFix = BAD.copy(type = "eighth", duration = "1/2")
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            when (request.stage) {
                S4ReviewStage.REVIEWER -> S4ReviewResult(
                    VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", wrongFix),
                    "改八分音符", request.crop.pngSha256, usage(),
                )
                S4ReviewStage.FINAL_REVIEW -> S4ReviewResult(
                    VerificationAction.UNCERTAIN, null, "终审仍看不清", request.crop.pngSha256,
                    usage("b".repeat(64), 7, null),
                )
            }
        }
        val config = S4Config(highestReasoningEffort = "high", maxReviewRoundsBeforeFinal = 1, maxFinalRounds = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertFalse(outcome.fullyResolved)
        assertEquals(1, outcome.pendingList.size)
        assertEquals("violation", outcome.pendingList.single().kind)
        assertTrue(outcome.pendingList.single().reason.contains("仍报不确定"))
        assertTrue(outcome.pendingList.single().detail?.contains("原红点仍有触发未解决") == true)
        assertTrue(outcome.pendingList.single().detail?.contains("调用预算已用尽") != true)
        assertFalse(outcome.budgetExhausted)
        assertEquals(BAD, outcome.line.measures.single().events.single(), "未通过重验的修改必须回滚，不能污染工作稿")
        assertEquals(listOf(S4ReviewStage.REVIEWER, S4ReviewStage.FINAL_REVIEW), requests.map { it.stage })
        assertEquals(listOf("medium", "high"), requests.map { it.model.reasoningEffort })
        assertEquals(listOf(1, 2), requests.map { it.round })
        assertBoundProfileIdentity(finalModel, requests[1].model)
        assertEquals(listOf("s4_review", "s4_final"), outcome.ledger.calls.map { it.stage })
        assertEquals(listOf("medium", "high"), outcome.ledger.calls.map { it.reasoningEffort })
        assertEquals(2, outcome.ledger.calls.size)
        val correction = outcome.ledger.corrections.single()
        assertFalse(correction.revalidationPassed, "失败修改也要留原值/新值/依据/图/轮次，但标记未通过")
        assertEquals("eighth", (correction.after as Map<*, *>)["type"])
        assertEquals("quarter", (correction.before as Map<*, *>)["type"])
        assertNull((correction.after as Map<*, *>)["duration"], "只记录实际变化的字段")
        assertEquals("reviewer-model", correction.modelId)
        assertEquals(1, correction.round)
        assertEquals(listOf("reverted_revalidation_failed", "unresolved"), outcome.ledger.attempts.map { it.outcome })
        assertEquals("终审仍看不清", outcome.ledger.attempts.last().reason)
    }

    @Test
    fun finalReviewerWithHighestEffortCanResolveAfterReviewerUncertain() = runTest {
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            if (request.stage == S4ReviewStage.REVIEWER) {
                S4ReviewResult(VerificationAction.UNCERTAIN, null, "校核看不清", request.crop.pngSha256, usage())
            } else {
                S4ReviewResult(
                    VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", FIXED),
                    "终审按高清局部确认全音符", request.crop.pngSha256, usage(cost = 0.004),
                )
            }
        }
        val config = S4Config(highestReasoningEffort = "high", maxReviewRoundsBeforeFinal = 1, maxFinalRounds = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), line(listOf(measure(5, listOf(BAD)))), context(),
            reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertTrue(outcome.fullyResolved)
        assertTrue(outcome.pendingList.isEmpty())
        assertEquals(listOf(S4ReviewStage.REVIEWER, S4ReviewStage.FINAL_REVIEW), requests.map { it.stage })
        assertEquals(listOf("medium", "high"), requests.map { it.model.reasoningEffort })
        assertBoundProfileIdentity(finalModel, requests[1].model)
        assertEquals(2, requests[1].round)
        val correction = outcome.ledger.corrections.single()
        assertEquals("final-model", correction.modelId)
        assertEquals("high", correction.reasoningEffort)
        assertEquals(2, correction.round)
        assertTrue(correction.revalidationPassed)
        assertEquals(listOf("s4_review", "s4_final"), outcome.ledger.calls.map { it.stage })
        assertEquals(0.005, outcome.toRecognitionEvidence("s4-cache/1", 1).totals.costUsd)
        assertTrue(outcome.violations.isEmpty())
    }

    @Test
    fun budgetLimitProducesPendingAndNeverFakesPass() = runTest {
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(VerificationAction.UNCERTAIN, null, "还看不清", request.crop.pngSha256, usage())
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1, maxReviewRoundsBeforeFinal = 2, maxFinalRounds = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), line(listOf(measure(5, listOf(BAD)))), context(),
            reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertFalse(outcome.fullyResolved)
        assertTrue(outcome.budgetExhausted)
        assertEquals(1, requests.size, "预算只有 1 次，不得发起第二次校核或终审")
        assertEquals(1, outcome.ledger.calls.size)
        assertEquals(1, requests.single().remainingBudgetCalls)
        val pending = outcome.pendingList.single()
        assertEquals("violation", pending.kind)
        assertEquals(5, pending.measure)
        assertNotNull(pending.bboxInPage)
        assertTrue(pending.detail?.contains("调用预算已用尽") == true)
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertEquals(listOf("unresolved"), outcome.ledger.attempts.map { it.outcome })
        assertEquals(2, outcome.violations.size)
    }

    @Test
    fun documentedRuleFalsePositiveResolvesWithoutRewritingAndStaysInLedger() = runTest {
        val inputLine = line(listOf(measure(5, listOf(BAD))))
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                VerificationAction.RULE_FALSE_POSITIVE, null, "原图该处为自由延长记号，非拍号错误",
                request.crop.pngSha256, usage(tokenOut = 9, cost = null),
            )
        }
        val outcome = S4VerificationEngine(reviewer, baseConfig, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertTrue(outcome.fullyResolved)
        assertTrue(outcome.pendingList.isEmpty())
        assertEquals(1, requests.size)
        assertTrue(outcome.ledger.corrections.isEmpty(), "规则误报不是修改音符")
        assertEquals(2, outcome.ledger.ruleFalsePositiveViolationIds.size)
        assertTrue(outcome.violations.isEmpty(), "证据记录的误报不再作为活动违规输出")
        assertEquals(2, outcome.ledger.ruleFalsePositiveViolationIds.size, "但误报的原始 Violation id 留在审计账")
        assertEquals(BAD, outcome.line.measures.single().events.single())
        val evidence = outcome.toRecognitionEvidence("s4-cache/1", 10)
        assertNull(evidence.totals.costUsd)
        assertTrue(evidence.corrections.isEmpty())
    }

    @Test
    fun falsePositiveAfterEarlierCorrectionMatchesByRuleSemanticsNotReusedViolationId() = runTest {
        val bad2 = BAD.copy(id = "n2")
        val fixed2 = FIXED.copy(id = "n2")
        val inputLine = line(listOf(measure(5, listOf(BAD)), measure(6, listOf(bad2))))
        val demands = mutableListOf<Int?>()
        val reviewer = S4RedPointReviewer { request ->
            demands += request.redPoint.measure
            if (request.redPoint.measure == 5) {
                S4ReviewResult(
                    VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", FIXED),
                    "第一个音改全音符", request.crop.pngSha256, usage(),
                )
            } else {
                S4ReviewResult(
                    VerificationAction.RULE_FALSE_POSITIVE, null, "第二小节为规则误报",
                    request.crop.pngSha256, usage(),
                )
            }
        }
        val outcome = S4VerificationEngine(reviewer, baseConfig, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertEquals(listOf<Int?>(5, 6), demands)
        assertTrue(outcome.fullyResolved, "第二次 RuleFalsePositive 必须按语义匹配已重编号的当前 Violations")
        assertTrue(outcome.violations.isEmpty())
        assertEquals(2, outcome.ledger.ruleFalsePositiveViolationIds.size)
        assertEquals(1, outcome.ledger.corrections.size)
        assertEquals(FIXED, outcome.line.measures[0].events.single())
        assertEquals(bad2, outcome.line.measures[1].events.single(), "规则误报不改动第二小节")
        assertEquals(2, outcome.ledger.calls.size)
        assertFalse(outcome.budgetExhausted)
    }

    @Test
    fun wrongEvidenceHashRejectsProposalWithNoMutationAndBudgetStillPending() = runTest {
        val inputLine = line(listOf(measure(5, listOf(BAD))))
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", FIXED),
                "凭另一张图改全音符", "f".repeat(64), usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertFalse(outcome.fullyResolved)
        assertTrue(outcome.budgetExhausted)
        assertEquals(1, requests.size)
        assertTrue(outcome.ledger.corrections.isEmpty(), "凭错误图哈希的提案不能写入修改账")
        assertEquals(BAD, outcome.line.measures.single().events.single())
        assertEquals("rejected_evidence", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("不是本次裁图"))
        assertEquals(2, outcome.violations.size)
        assertEquals(1, outcome.pendingList.size)
    }

    @Test
    fun patchOutsideEventRedPointIsRejectedEvenIfReplacementIsValid() = runTest {
        val n1 = event("n1", M1, type = "half", duration = "2", confidence = 0.4)
        val n2 = event("n2", M2, type = "half", duration = "2")
        val inputLine = line(listOf(measure(5, listOf(n1, n2))))
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n2", n2.copy(step = "D")),
                "改另一个音", request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        val redPoint = outcome.initialRedPoints.single()
        assertEquals("n1", redPoint.eventId)
        assertEquals(setOf(RedPointSource.LOW_CONFIDENCE), redPoint.triggers.map { it.source }.toSet())
        assertEquals("rejected_patch", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("超出红点事件"))
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertEquals(n2, outcome.line.measures.single().events[1])
        assertEquals("uncertain", outcome.pendingList.single().kind)
        assertEquals(1, requests.size)
    }

    @Test
    fun missingRecallIsCorrectedByWhitelistedInsertAndAudited() = runTest {
        val n1 = event("n1", M1, type = "eighth", duration = "1/2")
        val n2 = event("n2", M2, type = "eighth", duration = "1/2")
        val inputLine = line(listOf(measure(1, listOf(n1, n2))))
        val signal = ExternalRedPointSignal(
            pageIndex = 0, systemId = SYS, measure = 1, eventId = null,
            bboxInPage = BBox(68.0, 26.0, 76.0, 34.0), referenceId = "blind-missing-1",
            severity = "error", message = "独立盲读在第二音后看见一个符头",
        )
        val added = event("s4-n3", M3, type = "eighth", duration = "1/2", step = "D")
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.InsertEvent(1, 2, added),
                "按原图补回漏认的八分音符", request.crop.pngSha256, usage(),
            )
        }
        val outcome = S4VerificationEngine(reviewer, baseConfig, clock).verify(
            page(), manifest(), inputLine, context(startMeasure = 1),
            reviewerModel = reviewerModel, finalModel = finalModel, missingRecall = listOf(signal),
        )
        val rp = outcome.initialRedPoints.single()
        assertEquals(setOf(RedPointSource.MISSING_RECALL), rp.triggers.map { it.source }.toSet())
        assertTrue(outcome.fullyResolved)
        assertEquals(listOf("n1", "n2", "s4-n3"), outcome.line.measures.single().events.map { it.id })
        assertEquals(added, outcome.line.measures.single().events[2])
        val correction = outcome.ledger.corrections.single()
        assertEquals("second_opinion", correction.trigger)
        assertEquals("s4-n3", correction.eventId)
        assertNull(correction.before)
        assertEquals("D", (correction.after as Map<*, *>)["step"])
        assertEquals(1, correction.round)
        assertTrue(correction.revalidationPassed)
        assertTrue(outcome.violations.isEmpty())
        assertEquals(1, requests.size, "漏认红点只能通过带证据修改结案，不能靠规则自动消掉")
    }

    @Test
    fun unknownSymbolAndR12RedPointsResolveByWhitelistedRemovalWithoutDoubleCall() = runTest {
        val whole = event("n1", M1)
        val sym = UnknownSymbol("sym1", M4, "无法分类的方形符号", 0.5)
        val inputLine = line(listOf(measure(5, listOf(whole), listOf(sym))))
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.RemoveUnknownSymbol(5, "sym1"),
                "原图确认只是纸面污点，不是谱面符号", request.crop.pngSha256, usage(),
            )
        }
        val outcome = S4VerificationEngine(reviewer, baseConfig, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertTrue(outcome.initialRedPoints.size >= 2)
        assertTrue(outcome.initialRedPoints.any { r -> r.triggers.any { it.source == RedPointSource.UNKNOWN_SYMBOL } })
        assertTrue(outcome.initialRedPoints.any { r -> r.triggers.any { it.source == RedPointSource.S3_VIOLATION && it.ruleCode == "R-12" } })
        assertEquals(1, requests.size, "R-12 删除符号后，独立 unknown_symbol 红点由状态重算结案，不能再调一次模型")
        assertTrue(outcome.fullyResolved)
        assertTrue(outcome.line.measures.single().unknownSymbols.isEmpty())
        assertEquals(whole, outcome.line.measures.single().events.single())
        assertEquals(1, outcome.ledger.corrections.size)
        val correction = outcome.ledger.corrections.single()
        assertEquals("sym1", (correction.before as Map<*, *>)["id"])
        assertNull(correction.after)
        assertEquals("rule_violation", correction.trigger)
        assertTrue(correction.revalidationPassed)
        assertTrue(outcome.violations.isEmpty())
        assertEquals(2, outcome.ledger.resolvedRedPointIds.size)
    }

    @Test
    fun ruleFalsePositiveCannotDismissUncertaintyOrClearOldUncertaintyList() = runTest {
        val uncertainty = Uncertainty("u1", 5, "n1", M1, "时值看不清", "ambiguous")
        val inputLine = line(listOf(measure(5, listOf(BAD))), listOf(uncertainty))
        val requests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            requests += request
            S4ReviewResult(
                VerificationAction.RULE_FALSE_POSITIVE, null, "把整个红点当规则误报",
                request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        val rp = outcome.initialRedPoints.single()
        assertTrue(rp.triggers.any { it.source == RedPointSource.UNCERTAIN })
        assertEquals("rejected_patch", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("只可用于纯 S3 违规红点"))
        assertTrue(outcome.ledger.ruleFalsePositiveViolationIds.isEmpty())
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertFalse(outcome.fullyResolved)
        assertEquals(1, outcome.pendingList.size)
        assertEquals(listOf(uncertainty), outcome.line.uncertainties, "不确定性不能靠规则误报被清掉")
        assertEquals(BAD, outcome.line.measures.single().events.single())
        assertEquals(2, outcome.violations.size)
    }

    @Test
    fun missingRecallCannotBeClosedByReplacingAnExistingEvent() = runTest {
        val n1 = event("n1", M1, type = "eighth", duration = "1/2")
        val n2 = event("n2", M2, type = "eighth", duration = "1/2")
        val inputLine = line(listOf(measure(1, listOf(n1, n2))))
        val signal = ExternalRedPointSignal(
            pageIndex = 0, systemId = SYS, measure = 1, eventId = null,
            bboxInPage = BBox(68.0, 26.0, 76.0, 34.0), referenceId = "blind-missing-1",
            severity = "error", message = "独立盲读多一个符头",
        )
        val reviewer = S4RedPointReviewer { request ->
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.ReplaceEvent(1, "n1", n1.copy(step = "D")),
                "改已有音冒充补漏", request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(startMeasure = 1),
            reviewerModel = reviewerModel, finalModel = finalModel, missingRecall = listOf(signal),
        )
        assertEquals("rejected_patch", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("漏认红点只能用带依据的 InsertEvent"))
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertEquals(listOf(n1, n2), outcome.line.measures.single().events)
        assertFalse(outcome.fullyResolved)
        assertEquals(1, outcome.pendingList.size)
    }

    @Test
    fun changeToProtectedGeometryIsRejectedByPatchWhitelist() = runTest {
        val n1 = event("n1", M1, type = "half", duration = "2", confidence = 0.4)
        val n2 = event("n2", M2, type = "half", duration = "2")
        val inputLine = line(listOf(measure(5, listOf(n1, n2))))
        val reviewer = S4RedPointReviewer { request ->
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", n1.copy(bbox = M3)),
                "想把原图框挪走", request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertEquals("rejected_patch", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("白名单禁止移动原图 bbox"))
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertEquals(inputLine, outcome.line)
        assertFalse(outcome.fullyResolved)
    }

    @Test
    fun finalModelBelowDeclaredHighestEffortIsRejectedBeforeAnyCall() = runTest {
        var calls = 0
        val reviewer = S4RedPointReviewer {
            calls++
            error("不应被调用")
        }
        val lowFinal = profile("final-model", "low")
        val error = assertFailsWith<IllegalArgumentException> {
            S4VerificationEngine(reviewer, baseConfig, clock).verify(
                page(), manifest(), line(listOf(measure(5, listOf(BAD)))), context(),
                reviewerModel = reviewerModel, finalModel = lowFinal,
            )
        }
        assertTrue(error.message!!.contains("终审必须用真实最高推理档"))
        assertEquals(0, calls)
    }

    @Test
    fun removeEventReferencedByObservationIsRejectedAndLeavesLineUnchanged() = runTest {
        val observation = AccidentalObservation("o-acc", M1, 0.9, listOf("n1"), "natural")
        val inputLine = line(
            listOf(measure(5, listOf(BAD))), observations = listOf(observation),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
        )
        val reviewer = S4RedPointReviewer { request ->
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.RemoveEvent(5, "n1"),
                "试图删除被观察项引用的事件", request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertEquals("rejected_patch", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("不能删除"))
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertEquals(inputLine, outcome.line)
        assertFalse(outcome.fullyResolved)
    }

    @Test
    fun replaceReferencedNoteWithRestIsRejectedByObservationSubjectGuard() = runTest {
        val observation = AccidentalObservation("o-acc", M1, 0.9, listOf("n1"), "natural")
        val inputLine = line(
            listOf(measure(5, listOf(BAD))), observations = listOf(observation),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
        )
        val asRest = BAD.copy(
            kind = "rest", step = null, alter = null, octave = null, rest = true,
            type = "whole", duration = "4",
        )
        val reviewer = S4RedPointReviewer { request ->
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", asRest),
                "试图把被引用音符改成休止", request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 1)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertEquals("rejected_patch", outcome.ledger.attempts.single().outcome)
        assertTrue(outcome.ledger.attempts.single().rejection!!.contains("不能改为 rest"))
        assertEquals(inputLine, outcome.line)
    }

    @Test
    fun unrelatedBarreObservationSurvivesAcceptedRemoveEvent() = runTest {
        val barre = BarreObservation("o-barre", M2, 0.9, emptyList(), null, null, null, null)
        val inputLine = line(
            listOf(measure(5, listOf(BAD))), observations = listOf(barre),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
        )
        val reviewer = S4RedPointReviewer { request ->
            S4ReviewResult(
                VerificationAction.CORRECTED, S4Patch.RemoveEvent(5, "n1"),
                "该漏认事件与横按柱标无关", request.crop.pngSha256, usage(),
            )
        }
        val config = S4Config(highestReasoningEffort = "high", maxCalls = 2)
        val outcome = S4VerificationEngine(reviewer, config, clock).verify(
            page(), manifest(), inputLine, context(), reviewerModel = reviewerModel, finalModel = finalModel,
        )
        assertTrue(outcome.line.measures.single().events.isEmpty())
        assertEquals(listOf(barre), outcome.line.observations)
        assertEquals(1, outcome.ledger.corrections.size)
    }

    @Test
    fun defaultOneShotBinderKeepsReviewerRequestEvidenceAndCacheProfileAligned() = runTest {
        val reviewerRequests = mutableListOf<S4ReviewRequest>()
        val reviewer = S4RedPointReviewer { request ->
            reviewerRequests += request
            S4ReviewResult(
                VerificationAction.UNCERTAIN, null, "局部图仍看不清",
                request.crop.pngSha256, usage(),
            )
        }
        val outcome = S4VerificationEngine(
            reviewer,
            S4Config(highestReasoningEffort = "high", maxCalls = 1),
            clock,
        ).verify(
            page(), manifest(), line(listOf(measure(5, listOf(BAD)))), context(),
            reviewerModel = reviewerModel, finalModel = finalModel,
        )

        val request = reviewerRequests.single()
        val call = outcome.ledger.calls.single()
        val prepared = S4OneShotRequestFactory.prepare(request)
        assertEquals(prepared.request.model, request.model, "reviewer 收到的 profile 必须是本次构造器算出的有效 profile")
        assertBoundProfileIdentity(reviewerModel, request.model)
        assertEquals(S4OneShotRequestConfig().paramsHash, request.model.paramsHash)
        assertNotEquals(reviewerModel.promptHash, request.model.promptHash, "不能把调用方的旧占位摘要当成本次实际提示词摘要")
        assertEquals(request.model.promptVersion, call.promptVersion)
        assertEquals(request.model.promptHash, call.promptHash)
        assertEquals(request.model.paramsHash, call.paramsHash)
        assertEquals(S4ReviewCacheKeys.keyFor(request), call.cacheKey)
        assertEquals(reviewerModel.modelId, call.modelId)
        assertEquals(reviewerModel.modelVersion, call.modelVersion)
        assertEquals(reviewerModel.reasoningEffort, call.reasoningEffort)
        assertEquals(1, outcome.ledger.calls.size)
        assertFalse(outcome.fullyResolved)
    }

    @Test
    fun r04BlocksWholePageBeforeReviewerAndPreservesWorklineViolationsAsPending() = runTest {
        // alter=0 与印刷 sharp（应为 +1）不一致，S3 会新增 R-04 observation-consistency 违规；
        // 同页还有 BAD 带来的其它红点，必须一起保留人工，不能只阻止 R-04 或先修别的。
        val observation = AccidentalObservation("o-acc", M1, 0.95, listOf("n1"), "sharp")
        val inputLine = line(
            listOf(measure(5, listOf(BAD))),
            observations = listOf(observation),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
        )
        val before = RecognitionRuleValidator().validateLine(inputLine, context()).violations
        assertTrue(before.any { it.code == "R-04" }, "fixture must trigger R-04 before the S4 guard")
        assertTrue(before.any { it.code != "R-04" }, "fixture must include another S3 red point")

        var reviewerCalls = 0
        val reviewer = S4RedPointReviewer { request ->
            reviewerCalls++
            S4ReviewResult(
                VerificationAction.RULE_FALSE_POSITIVE,
                null,
                "不得执行的测试响应",
                request.crop.pngSha256,
                usage(),
            )
        }
        val outcome = S4VerificationEngine(reviewer, baseConfig, clock).verify(
            page(), manifest(), inputLine, context(),
            reviewerModel = reviewerModel, finalModel = finalModel,
        )

        assertEquals(0, reviewerCalls)
        assertTrue(outcome.ledger.calls.isEmpty())
        assertTrue(outcome.ledger.attempts.isEmpty())
        assertTrue(outcome.ledger.corrections.isEmpty())
        assertTrue(outcome.ledger.resolvedRedPointIds.isEmpty())
        assertTrue(outcome.ledger.ruleFalsePositiveViolationIds.isEmpty())
        assertEquals(inputLine, outcome.line)
        assertEquals(before, outcome.violations)
        assertTrue(outcome.initialRedPoints.isNotEmpty())
        assertEquals(outcome.initialRedPoints.size, outcome.pendingList.size)
        assertEquals(
            outcome.initialRedPoints.map { "pending-${it.id}" },
            outcome.pendingList.map { it.id },
        )
        assertTrue(outcome.pendingList.all {
            it.reason == S4AutomaticReviewGuard.R04_PENDING_REASON
        })
        assertFalse(outcome.fullyResolved)
        assertFalse(outcome.budgetExhausted)
    }
}
