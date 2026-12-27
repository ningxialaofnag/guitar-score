package com.guitarscore.core.recognition.evidence

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionTechniqueText
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.StageVersion
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.identify.JsonSyntaxException
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.verify.S4Config
import com.guitarscore.core.recognition.verify.S4OneShotRequestConfig
import com.guitarscore.core.recognition.verify.S4OneShotRequestFactory
import com.guitarscore.core.recognition.verify.S4Patch
import com.guitarscore.core.recognition.verify.S4RedPointReviewer
import com.guitarscore.core.recognition.verify.S4ReviewRequest
import com.guitarscore.core.recognition.verify.S4ReviewResult
import com.guitarscore.core.recognition.verify.S4ReviewStage
import com.guitarscore.core.recognition.verify.S4ReviewUsage
import com.guitarscore.core.recognition.verify.S4VerificationEngine
import com.guitarscore.core.recognition.verify.S4VerificationOutcome
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PW = 200
private const val PH = 100
private const val SYS = "p000-s01"
private val M1 = BBox(0.05, 0.2, 0.10, 0.3)
private val ATTRS = LineAttributes(Clef("G", 2, 0), KeySignature(0, "major"), TimeSignature(4, 4))

private fun page(): GrayPage = GrayPage(PW, PH, ByteArray(PW * PH) { i -> ((i * 37 + 11) % 251).toByte() })

private fun manifest(): PageManifest {
    val t = Transform(20.0, 10.0, 1.0, 1.0, 0.0)
    return PageManifest(
        pageIndex = 0, pageId = "p000", preprocessVersion = "s1-test/0.2", renderDpi = 600.0,
        source = SourceInfo("c".repeat(64), PW, PH, 600.0),
        systems = listOf(
            ManifestSystem(
                "p000-s01", 1, BBox(20.0, 10.0, 180.0, 90.0), "crops/p000-s01.png", "b".repeat(64),
                listOf(160, 80), t, 10.0,
            ),
        ),
        noStaff = false, quality = PageQuality("pass", emptyList()), warnings = emptyList(),
        stageVersions = listOf(StageVersion("test", "1", null)),
    )
}

private fun event(id: String, type: String, duration: String) = RecognitionEvent(
    id = id, kind = "note", step = "C", alter = 0, octave = 4,
    duration = duration, type = type, dots = 0, rest = false, grace = false,
    voice = "v1", staff = 1, onset = null, tie = null, slur = null, tuplet = null,
    notehead = null, fingerLeft = null, fingerRight = null, tech = null,
    bbox = M1, confidence = 0.95,
)

private val BAD = event("n1", "quarter", "1/2")
private val FIXED = event("n1", "whole", "4")
private val BAD_LINE = LineResult(
    systemId = SYS, cropSha256 = "b".repeat(64), modelId = "s2-test", modelVersion = null,
    promptVersion = "s2-test", clef = ATTRS.clef, key = ATTRS.key, time = ATTRS.time,
    measures = listOf(
        RecognitionMeasure(5, "single", null, listOf(BAD), emptyList(), emptyList(), emptyList()),
    ),
    uncertainties = emptyList(),
)
private val CTX = ValidationContext(0, 5, ATTRS, ATTRS)

private fun profile(id: String, effort: String) = ModelProfile(
    modelId = id, modelVersion = "2026-12", promptVersion = "s4-review/1.0.0",
    promptHash = Sha256.hex("prompt:$id".encodeToByteArray()), reasoningEffort = effort,
    paramsHash = Sha256.hex("params:$id:$effort".encodeToByteArray()),
)

private val MEDIUM = profile("reviewer-model", "medium")
private val HIGH_REVIEW = profile("reviewer-model", "high")
private val FINAL = profile("final-model", "high")
private val CONFIG = S4Config(highestReasoningEffort = "high")
private val CLOCK = { "2026-12-22T09:00:00Z" }

private fun usage(tokenOut: Int = 17, cost: Double? = 0.002) = S4ReviewUsage(
    startedAt = "2026-12-22T09:00:01Z", latencyMs = 456, tokenIn = 321, tokenOut = tokenOut,
    costUsd = cost, rawResponseSha256 = "d".repeat(64), stopReason = "end_turn",
)

private fun resolvingReviewer(
    reviewerReason: String = "按原图改为全音符",
    onRequest: (S4ReviewRequest) -> Unit = {},
): S4RedPointReviewer = S4RedPointReviewer { request ->
    onRequest(request)
    S4ReviewResult(
        VerificationAction.CORRECTED, S4Patch.ReplaceEvent(5, "n1", FIXED),
        reviewerReason, request.crop.pngSha256, usage(),
    )
}

private suspend fun resolveWith(
    reviewer: S4RedPointReviewer,
    reviewerModel: ModelProfile = MEDIUM,
    config: S4Config = CONFIG,
): S4VerificationOutcome = S4VerificationEngine(reviewer, config, CLOCK).verify(
    page(), manifest(), BAD_LINE, CTX, reviewerModel = reviewerModel, finalModel = FINAL,
)

private fun fakeEvidence(pageIndex: Int, pageId: String, resultJson: String, cost: Double, elapsed: Long) =
    RecognitionEvidence(
        pageIndex = pageIndex, pageId = pageId, sourceHash = "e".repeat(64),
        preprocessVersion = "s1-test/0.2", cachePolicyVersion = "v21-403/1",
        calls = emptyList(), stageTimings = emptyList(), violations = emptyList(), corrections = emptyList(),
        pendingList = emptyList(), totals = EvidenceTotals(elapsed, 0, 0, 0, cost),
        resultJsonSha256 = Sha256.hex(resultJson.encodeToByteArray()),
    )

class RecognitionEvidenceCacheTest {
    @Test
    fun cacheKeyIncludesImagePreprocessPromptModelParamsAndTrueEffort() {
        val base = RecognitionCacheKeyMaterial(
            imageSha256 = "a".repeat(64), preprocessVersion = "s1@0.2", promptVersion = "review/1",
            promptHash = "b".repeat(64), modelId = "model-a", modelVersion = "v1",
            paramsHash = "c".repeat(64), reasoningEffort = "low",
        )
        val k = base.keyHex()
        assertTrue(Regex("^[0-9a-f]{64}$").matches(k))
        assertEquals(k, base.copy().keyHex())
        assertNotEquals(k, base.copy(imageSha256 = "1".repeat(64)).keyHex())
        assertNotEquals(k, base.copy(preprocessVersion = "s1@0.3").keyHex())
        assertNotEquals(k, base.copy(promptVersion = "review/2").keyHex())
        assertNotEquals(k, base.copy(promptHash = "2".repeat(64)).keyHex())
        assertNotEquals(k, base.copy(modelId = "model-b").keyHex())
        assertNotEquals(k, base.copy(modelVersion = "v2").keyHex())
        assertNotEquals(k, base.copy(paramsHash = "3".repeat(64)).keyHex())
        assertNotEquals(k, base.copy(reasoningEffort = "high").keyHex(), "最低档结果不能与最高档同键")
    }

    @Test
    fun sameKeyCacheHitSkipsDelegateAndRecordsZeroNewCost() = runTest {
        val store = InMemoryS4ReviewCacheStore()
        var delegateCalls = 0
        val captured = mutableListOf<S4ReviewRequest>()
        val delegate = resolvingReviewer { request -> captured += request; delegateCalls++ }
        val cachedReviewer = CachingS4RedPointReviewer(delegate, store, CLOCK)

        val first = resolveWith(cachedReviewer)
        assertTrue(first.fullyResolved)
        assertEquals(1, delegateCalls)
        val firstCall = first.ledger.calls.single()
        assertFalse(firstCall.cacheHit)
        assertEquals(321, firstCall.tokenIn)
        assertEquals(17, firstCall.tokenOut)
        assertEquals(0.002, firstCall.costUsd)
        assertEquals(456L, firstCall.latencyMs)
        assertEquals("d".repeat(64), firstCall.rawResponseSha256)
        assertEquals(S4ReviewCacheKeys.keyFor(captured.single()), firstCall.cacheKey)
        assertEquals(1, store.size)
        assertEquals("s1-test/0.2", captured.single().preprocessVersion)
        assertTrue(first.ledger.corrections.single().revalidationPassed)

        val second = resolveWith(cachedReviewer)
        assertTrue(second.fullyResolved)
        assertEquals(1, delegateCalls, "同键第二次不得再调用下层模型")
        assertEquals(1, store.size)
        val hit = second.ledger.calls.single()
        assertTrue(hit.cacheHit)
        assertEquals("s4_review", hit.stage)
        val capturedModel = captured.single().model
        assertEquals(MEDIUM.modelId, capturedModel.modelId)
        assertEquals(MEDIUM.modelVersion, capturedModel.modelVersion)
        assertEquals(MEDIUM.reasoningEffort, capturedModel.reasoningEffort)
        assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, capturedModel.promptVersion)
        assertNotEquals(MEDIUM.promptHash, capturedModel.promptHash, "引擎必须把本次实际摘要绑定到缓存/账目")
        assertEquals(S4OneShotRequestConfig().paramsHash, capturedModel.paramsHash)
        assertEquals("medium", hit.reasoningEffort)
        assertEquals(0, hit.tokenIn)
        assertEquals(0, hit.tokenOut)
        assertEquals(0.0, hit.costUsd)
        assertEquals(0, hit.latencyMs)
        assertEquals("cache_hit", hit.stopReason)
        assertEquals("d".repeat(64), hit.rawResponseSha256, "缓存不会伪造新的原始响应，仍指原响应哈希")
        assertEquals(firstCall.cacheKey, hit.cacheKey)
        assertNull(hit.error)
        assertEquals("按原图改为全音符", second.ledger.corrections.single().reason)
        assertTrue(second.ledger.corrections.single().revalidationPassed)
        val evidence = second.toRecognitionEvidence("cache-hit-test", 0)
        assertEquals(1, evidence.totals.calls)
        assertEquals(0, evidence.totals.tokenIn)
        assertEquals(0, evidence.totals.tokenOut)
        assertEquals(0.0, evidence.totals.costUsd)
    }

    @Test
    fun lowEffortCacheEntryIsNeverReusedAsHighEffortReview() = runTest {
        val store = InMemoryS4ReviewCacheStore()
        val seen = mutableListOf<S4ReviewRequest>()
        var delegateCalls = 0
        val delegate = resolvingReviewer { request -> seen += request; delegateCalls++ }
        val cachedReviewer = CachingS4RedPointReviewer(delegate, store, CLOCK)

        val lowRun = resolveWith(cachedReviewer, reviewerModel = profile("reviewer-model", "low"))
        assertTrue(lowRun.fullyResolved)
        assertEquals(1, delegateCalls)
        assertFalse(lowRun.ledger.calls.single().cacheHit)
        val lowKey = S4ReviewCacheKeys.keyFor(seen.single())

        val highRun = resolveWith(cachedReviewer, reviewerModel = HIGH_REVIEW)
        assertTrue(highRun.fullyResolved)
        assertEquals(2, delegateCalls, "high 档必须另算一个键，不能复用 low 档缓存")
        assertFalse(highRun.ledger.calls.single().cacheHit)
        assertEquals("high", highRun.ledger.calls.single().reasoningEffort)
        val highKey = S4ReviewCacheKeys.keyFor(seen[1])
        assertNotEquals(lowKey, highKey)
        assertEquals(2, store.size)

        val lowAgain = resolveWith(cachedReviewer, reviewerModel = profile("reviewer-model", "low"))
        assertTrue(lowAgain.fullyResolved)
        assertEquals(2, delegateCalls)
        assertTrue(lowAgain.ledger.calls.single().cacheHit)
        assertEquals("low", lowAgain.ledger.calls.single().reasoningEffort)
        assertEquals(listOf("low", "high"), seen.map { it.model.reasoningEffort })
    }

    @Test
    fun cacheKeyChangesWithWorkingLineAndRoundContext() = runTest {
        val seen = mutableListOf<S4ReviewRequest>()
        val reviewer = resolvingReviewer { seen += it }
        val store = InMemoryS4ReviewCacheStore()
        val cachedReviewer = CachingS4RedPointReviewer(reviewer, store, CLOCK)
        resolveWith(cachedReviewer)
        val key = S4ReviewCacheKeys.keyFor(seen.single())
        val material = S4ReviewCacheKeys.materialFor(seen.single())
        assertTrue(Regex("^[0-9a-f]{64}$").matches(material.imageSha256))
        assertEquals("s1-test/0.2", material.preprocessVersion)
        assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, material.promptVersion)
        assertEquals(seen.single().model.promptHash, material.promptHash)
        assertEquals(S4OneShotRequestConfig().paramsHash, material.paramsHash)
        assertEquals("medium", material.reasoningEffort)
        assertEquals("s4_review:r1", material.stage)
        assertEquals(lineResultFingerprint(BAD_LINE), lineResultFingerprint(BAD_LINE.copy()))
        assertNotEquals(lineResultFingerprint(BAD_LINE), lineResultFingerprint(BAD_LINE.copy(modelId = "s2-other")))
        val changedRound = seen.single().copy(round = 2)
        assertNotEquals(key, S4ReviewCacheKeys.keyFor(changedRound))
    }

    @Test
    fun lineFingerprintAndCacheKeyBindObservationsInV11() = runTest {
        val seen = mutableListOf<S4ReviewRequest>()
        resolveWith(resolvingReviewer { seen += it })
        val request = seen.single()
        val baseV11 = request.line.copy(schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1)
        val sharp = baseV11.copy(
            observations = listOf(AccidentalObservation("o1", M1, 0.9, listOf("n1"), "sharp")),
        )
        val natural = sharp.copy(
            observations = listOf(AccidentalObservation("o1", M1, 0.9, listOf("n1"), "natural")),
        )
        assertNotEquals(lineResultFingerprint(baseV11), lineResultFingerprint(sharp))
        assertNotEquals(lineResultFingerprint(sharp), lineResultFingerprint(natural))
        assertNotEquals(
            S4ReviewCacheKeys.keyFor(request.copy(line = sharp)),
            S4ReviewCacheKeys.keyFor(request.copy(line = natural)),
        )
    }

    @Test
    fun lineFingerprintIncludesGraceSlashOnlyWhenPresent() {
        val graceMeasure = BAD_LINE.measures.first().let { measure ->
            measure.copy(events = listOf(measure.events.first().copy(grace = true)))
        }
        val base = BAD_LINE.copy(
            measures = listOf(graceMeasure) + BAD_LINE.measures.drop(1),
        )
        val slashed = base.copy(
            measures = listOf(graceMeasure.copy(events = graceMeasure.events.map { it.copy(graceSlash = true) })) +
                base.measures.drop(1),
        )
        val notSlashed = base.copy(
            measures = listOf(graceMeasure.copy(events = graceMeasure.events.map { it.copy(graceSlash = false) })) +
                base.measures.drop(1),
        )
        assertNotEquals(lineResultFingerprint(base), lineResultFingerprint(slashed))
        assertNotEquals(lineResultFingerprint(slashed), lineResultFingerprint(notSlashed))
        // A legacy absent/null slash keeps the old fingerprint material.
        assertEquals(lineResultFingerprint(base), lineResultFingerprint(base.copy()))
    }

    @Test
    fun lineFingerprintIncludesDynamicOnlyWhenPresent() {
        val measure = BAD_LINE.measures.first()
        val base = BAD_LINE.copy(measures = listOf(measure) + BAD_LINE.measures.drop(1))
        val withDynamic = base.copy(
            measures = listOf(measure.copy(events = measure.events.map { it.copy(dynamic = "mf") })) +
                base.measures.drop(1),
        )
        assertNotEquals(lineResultFingerprint(base), lineResultFingerprint(withDynamic))
        val otherDynamic = base.copy(
            measures = listOf(measure.copy(events = measure.events.map { it.copy(dynamic = "f") })) +
                base.measures.drop(1),
        )
        assertNotEquals(lineResultFingerprint(withDynamic), lineResultFingerprint(otherDynamic))
        // A legacy absent/null dynamic keeps the old fingerprint material.
        assertEquals(lineResultFingerprint(base), lineResultFingerprint(base.copy()))
    }

    @Test
    fun lineFingerprintIncludesArticulationsOnlyWhenPresent() {
        val measure = BAD_LINE.measures.first()
        val base = BAD_LINE.copy(measures = listOf(measure) + BAD_LINE.measures.drop(1))
        val withTenuto = base.copy(
            measures = listOf(measure.copy(events = measure.events.map {
                it.copy(articulations = listOf("tenuto"))
            })) + base.measures.drop(1),
        )
        assertNotEquals(lineResultFingerprint(base), lineResultFingerprint(withTenuto))
        val withAccent = base.copy(
            measures = listOf(measure.copy(events = measure.events.map {
                it.copy(articulations = listOf("tenuto", "accent"))
            })) + base.measures.drop(1),
        )
        assertNotEquals(lineResultFingerprint(withTenuto), lineResultFingerprint(withAccent))
        // A legacy absent/null list keeps the old fingerprint material.
        assertEquals(lineResultFingerprint(base), lineResultFingerprint(base.copy()))
    }

    @Test
    fun evidenceJsonIsValidDeterministicAndBundleChecksHashes() = runTest {
        val reason = "按原图\"全音符\"\n并核对时值\\结束"
        val outcome = resolveWith(resolvingReviewer(reviewerReason = reason))
        val resultJson = "{\"ok\":true,\"notes\":1}"
        val resultSha = Sha256.hex(resultJson.encodeToByteArray())
        val evidence = outcome.toRecognitionEvidence("v21-403-test/1", wallMs = 789, resultJsonSha256 = resultSha)
        val json = RecognitionEvidenceJson.encode(evidence)
        assertEquals(json, RecognitionEvidenceJson.encode(evidence), "同证据必须同 JSON 字节")
        val parsed = StrictJson.parse(json) as RJson.Obj
        assertEquals("recognition.evidence/1.0", (parsed.fields["schema_version"] as RJson.Str).value)
        assertEquals(0, (parsed.fields["page_index"] as RJson.Num).value.toInt())
        assertEquals("p000", (parsed.fields["page_id"] as RJson.Str).value)
        assertEquals("v21-403-test/1", (parsed.fields["cache_policy_version"] as RJson.Str).value)
        assertEquals(1, (parsed.fields["calls"] as RJson.Arr).items.size)
        assertEquals(1, (parsed.fields["corrections"] as RJson.Arr).items.size)
        assertEquals(0, (parsed.fields["pending_list"] as RJson.Arr).items.size)
        val totals = parsed.fields["totals"] as RJson.Obj
        assertEquals(789.0, (totals.fields["wall_ms"] as RJson.Num).value)
        assertEquals(1.0, (totals.fields["calls"] as RJson.Num).value)
        assertEquals(resultSha, (parsed.fields["result_json_sha256"] as RJson.Str).value)
        val correction = (parsed.fields["corrections"] as RJson.Arr).items.single() as RJson.Obj
        assertEquals(reason, (correction.fields["reason"] as RJson.Str).value, "引号/换行/反斜杠必须无损往返")
        val before = correction.fields["before"] as RJson.Obj
        assertEquals("quarter", (before.fields["type"] as RJson.Str).value)
        assertEquals("1/2", (before.fields["duration"] as RJson.Str).value)

        val bundle = RecognitionEvidenceBundleBuilder.build(evidence, outcome.line, resultJson)
        assertEquals(listOf("evidence.json", "result.json", "checksums.json"), bundle.files.map { it.name })
        assertEquals(json, bundle.file("evidence.json")!!.content)
        assertEquals(RecognitionEvidenceJson.sha256(evidence), bundle.evidenceSha256)
        assertEquals(resultSha, bundle.resultJsonSha256)
        assertEquals(lineResultFingerprint(outcome.line), bundle.lineFingerprint)
        assertEquals(bundle.bundleSha256, RecognitionEvidenceBundleBuilder.build(evidence, outcome.line, resultJson).bundleSha256)
        for (f in bundle.files) assertEquals(Sha256.hex(f.content.encodeToByteArray()), f.sha256)
        StrictJson.parse(bundle.file("checksums.json")!!.content)
        assertNotEquals(bundle.bundleSha256, RecognitionEvidenceBundleBuilder.build(evidence, outcome.line.copy(modelId = "changed"), resultJson).bundleSha256)

        assertFailsWith<IllegalArgumentException> {
            RecognitionEvidenceBundleBuilder.build(evidence, outcome.line, "{\"ok\":false}")
        }
    }

    @Test
    fun evidenceJsonWithNullResultHashRejectsUnexpectedResultFile() = runTest {
        val outcome = resolveWith(resolvingReviewer())
        val evidence = outcome.toRecognitionEvidence("v21-403-test/1", wallMs = 1)
        assertNull(evidence.resultJsonSha256)
        val bundle = RecognitionEvidenceBundleBuilder.build(evidence, outcome.line)
        assertEquals(listOf("evidence.json", "checksums.json"), bundle.files.map { it.name })
        val parsed = StrictJson.parse(bundle.file("checksums.json")!!.content) as RJson.Obj
        assertEquals(RJson.Null, parsed.fields["result_sha256"])
        assertFailsWith<IllegalArgumentException> {
            RecognitionEvidenceBundleBuilder.build(evidence, outcome.line, "{\"unexpected\":true}")
        }
    }

    @Test
    fun malformedJsonTextIsRejectedNotCoerced() {
        assertFailsWith<JsonSyntaxException> {
            StrictJson.parse(RecognitionEvidenceJson.encode(
                RecognitionEvidence(
                    pageIndex = 0, pageId = "p000", sourceHash = "e".repeat(64),
                    preprocessVersion = "v", cachePolicyVersion = "v",
                    calls = emptyList(), stageTimings = emptyList(), violations = emptyList(),
                    corrections = emptyList(), pendingList = emptyList(),
                    totals = EvidenceTotals(0, 0, 0, 0, null), resultJsonSha256 = null,
                ),
            ).dropLast(1))
        }
    }

    @Test
    fun bookRunnerIsolatesFailedPageContinuesAndResumesCompletedPages() = runTest {
        val specs = (0..2).map { i ->
            BookPageSpec(i, "p%03d".format(i), Sha256.hex("input-$i".encodeToByteArray()))
        }
        val calls = mutableMapOf<Int, Int>()
        var failPageOne = true
        val task = BookPageTask { spec ->
            calls[spec.pageIndex] = (calls[spec.pageIndex] ?: 0) + 1
            if (spec.pageIndex == 1 && failPageOne) throw IllegalStateException("page 2 OCR failed")
            val resultJson = "{\"page\":${spec.pageIndex}}"
            PageRecognitionArtifact(
                pageIndex = spec.pageIndex, pageId = spec.pageId, resultJson = resultJson,
                evidence = fakeEvidence(spec.pageIndex, spec.pageId, resultJson, 0.01, 10),
                costUsd = 0.01, elapsedMs = 10,
            )
        }
        val store = InMemoryBookCheckpointStore()
        val runner = RecognitionBookRunner(task, store, CLOCK)

        val first = runner.run("book-1", specs)
        assertFalse(first.allCompleted)
        assertEquals(listOf(0, 2), first.completedPages)
        assertEquals(listOf(0, 2), first.ranPages, "ranPages 只记成功新跑的页；失败页在 failedPages")
        assertTrue(first.resumedPages.isEmpty())
        val failure = first.failedPages.single()
        assertEquals(1, failure.pageIndex)
        assertEquals("p001", failure.pageId)
        assertEquals("IllegalStateException", failure.errorType)
        assertEquals("page 2 OCR failed", failure.message)
        assertNull(first.totalCostUsd, "有失败页时总费用不拿局部之和冒充")
        assertEquals(20L, first.recordedElapsedMs)
        assertEquals(mapOf(0 to 1, 1 to 1, 2 to 1), calls)
        val checkpoint = store.load("book-1")!!
        assertEquals(setOf(0, 2), checkpoint.completed.values.map { it.pageIndex }.toSet())
        assertEquals(1, checkpoint.failures.size)
        assertEquals("2026-12-22T09:00:00Z", checkpoint.updatedAt)

        failPageOne = false
        val second = runner.run("book-1", specs)
        assertTrue(second.allCompleted)
        assertEquals(listOf(0, 1, 2), second.completedPages)
        assertEquals(listOf(0, 2), second.resumedPages)
        assertEquals(listOf(1), second.ranPages)
        assertTrue(second.failedPages.isEmpty())
        assertEquals(mapOf(0 to 1, 1 to 2, 2 to 1), calls, "已完成页不重跑，失败页可续跑重试")
        assertEquals(0.03, second.totalCostUsd)
        assertEquals(30L, second.recordedElapsedMs)
        assertTrue(store.load("book-1")!!.failures.isEmpty())

        val third = runner.run("book-1", specs)
        assertTrue(third.allCompleted)
        assertEquals(listOf(0, 1, 2), third.resumedPages)
        assertTrue(third.ranPages.isEmpty())
        assertEquals(mapOf(0 to 1, 1 to 2, 2 to 1), calls)

        // 输入指纹变了必须当成新页，不得套旧页结果。
        val changedPage0 = specs[0].copy(inputFingerprint = Sha256.hex("new-source-image".encodeToByteArray()))
        val fourth = runner.run("book-1", listOf(changedPage0, specs[1], specs[2]))
        assertTrue(fourth.allCompleted)
        assertEquals(listOf(1, 2), fourth.resumedPages)
        assertEquals(listOf(0), fourth.ranPages)
        assertEquals(2, calls[0])
        assertEquals(2, calls[1])
        assertEquals(1, calls[2])
    }

    @Test
    fun bookRunnerMarksWrongPageIdentityAsPageFailureNotCrash() = runTest {
        val spec = BookPageSpec(0, "p000", Sha256.hex("input-0".encodeToByteArray()))
        val task = BookPageTask {
            val json = "{}"
            PageRecognitionArtifact(
                pageIndex = 0, pageId = "p999", resultJson = json,
                evidence = fakeEvidence(0, "p999", json, 0.0, 1), costUsd = 0.0, elapsedMs = 1,
            )
        }
        val report = RecognitionBookRunner(task, InMemoryBookCheckpointStore(), CLOCK).run("book-x", listOf(spec))
        assertFalse(report.allCompleted)
        assertTrue(report.completedPages.isEmpty())
        val failure = report.failedPages.single()
        assertEquals(0, failure.pageIndex)
        assertEquals("IllegalArgumentException", failure.errorType)
        assertTrue(failure.message.contains("页身份"))
    }

    @Test
    fun lineFingerprintIncludesTechniqueTextsOnlyWhenPresent() {
        val mark = RecognitionTechniqueText(
            "technique-001", "P.M.", 0, 0, 0.1, 0.4, BBox(0.1, 0.9, 0.4, 1.0), 0.9,
        )
        val withMark = BAD_LINE.copy(techniqueTexts = listOf(mark))
        assertNotEquals(lineResultFingerprint(BAD_LINE), lineResultFingerprint(withMark))
        assertNotEquals(
            lineResultFingerprint(withMark),
            lineResultFingerprint(BAD_LINE.copy(techniqueTexts = listOf(mark.copy(text = "P.M..")))),
        )
        // A legacy payload with no technique texts keeps the old fingerprint.
        assertEquals(lineResultFingerprint(BAD_LINE), lineResultFingerprint(BAD_LINE.copy(techniqueTexts = emptyList())))
    }
}
