package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BBox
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
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionModelResponse
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.validate.R04Subcase
import com.guitarscore.core.recognition.verify.EvidenceCrop
import com.guitarscore.core.recognition.verify.PixelBox
import com.guitarscore.core.recognition.verify.RedPoint
import com.guitarscore.core.recognition.verify.RedPointSource
import com.guitarscore.core.recognition.verify.RedPointTrigger
import com.guitarscore.core.recognition.verify.S4Config
import com.guitarscore.core.recognition.verify.S4OneShotProposalParser
import com.guitarscore.core.recognition.verify.S4OneShotRequestConfig
import com.guitarscore.core.recognition.verify.S4OneShotRequestFactory
import com.guitarscore.core.recognition.verify.S4ProposalRejectionCode
import com.guitarscore.core.recognition.verify.S4ReviewModelBinder
import com.guitarscore.core.recognition.verify.S4ReviewStage
import com.guitarscore.core.recognition.verify.S4OneShotReviewModelBinder
import com.guitarscore.core.recognition.verify.S4ReviewRequest
import com.guitarscore.core.recognition.verify.S4VerificationEngine
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val S4_SYS = "p000-s01"
private const val S4_PW = 200
private const val S4_PH = 100
private val S4_M1 = BBox(0.05, 0.2, 0.10, 0.3)
private val S4_G = Clef("G", 2, 0)
private val S4_K = KeySignature(0, "major")
private val S4_T = TimeSignature(4, 4)
private val S4_ATTRS = LineAttributes(S4_G, S4_K, S4_T)
private const val S4_CLOCK = "2026-12-22T08:00:00Z"

private class ScriptedS4Transport(
    private val response: RecognitionModelResponse,
    private val failure: Throwable? = null,
) : RecognitionModelTransport {
    var calls = 0
    var captured: RecognitionModelRequest? = null

    override suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse {
        calls++
        captured = request
        failure?.let { throw it }
        return response
    }
}

private fun s4Event() = RecognitionEvent(
    id = "n1", kind = "note", step = "C", alter = 0, octave = 4,
    duration = "4", type = "whole", dots = 0, rest = false, grace = false,
    voice = "v1", staff = 1, onset = null, tie = null, slur = null, tuplet = null,
    notehead = null, fingerLeft = null, fingerRight = null, tech = null,
    bbox = S4_M1, confidence = 0.95,
)

private val s4Pixels = GrayPage(25, 13, ByteArray(325) { ((it * 19 + 7) % 251).toByte() })
private val s4Png = GrayPng.encode(s4Pixels)

private fun s4Line(): LineResult = LineResult(
    systemId = S4_SYS, cropSha256 = "b".repeat(64), modelId = "s2-test", modelVersion = null,
    promptVersion = "s2-test", clef = S4_G, key = S4_K, time = S4_T,
    measures = listOf(
        RecognitionMeasure(
            number = 5, barlineEnd = "single", attributes = null,
            events = listOf(s4Event()), texts = emptyList(),
            unknownSymbols = emptyList(), warnings = emptyList(),
        ),
    ),
    uncertainties = emptyList(),
    observations = listOf(AccidentalObservation("o-acc", S4_M1, 0.95, listOf("n1"), "sharp")),
    schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
)

private fun s4RedPoint(): RedPoint = RedPoint(
    id = "rp-1", pageIndex = 0, systemId = S4_SYS, measure = 5, eventId = "n1",
    bboxInPage = S4_M1,
    triggers = listOf(
        RedPointTrigger(
            source = RedPointSource.S3_VIOLATION, referenceId = "v-1", severity = "error",
            message = "R-04 印刷观察不一致", eventId = "n1", measure = 5, ruleCode = "R-04",
            r04Subcase = R04Subcase.AccidentalObservationConflict(5, "o-acc", "n1"),
        ),
    ),
)

private fun s4Crop(): EvidenceCrop = EvidenceCrop(
    redPointId = "rp-1", pageIndex = 0, systemId = S4_SYS,
    pixelBox = PixelBox(0, 0, 25, 13), bboxInPage = S4_M1,
    includedMeasures = listOf(5), pixels = s4Pixels,
    pixelsSha256 = Sha256.hex(s4Pixels.pixels), pngBytes = s4Png,
    pngSha256 = Sha256.hex(s4Png),
)

private fun s4Profile(id: String, effort: String) = ModelProfile(
    modelId = id, modelVersion = "v1", promptVersion = "old", promptHash = "a".repeat(64),
    reasoningEffort = effort, paramsHash = "c".repeat(64),
)

private fun s4UnboundRequest(): S4ReviewRequest = S4ReviewRequest(
    redPoint = s4RedPoint(), line = s4Line(), crop = s4Crop(), round = 1,
    stage = S4ReviewStage.REVIEWER, preprocessVersion = "v21-s1-test",
    model = s4Profile("reviewer-model", "high"), remainingBudgetCalls = 1,
)

private fun s4BoundRequest(
    binder: S4ReviewModelBinder = S4OneShotReviewModelBinder(),
): S4ReviewRequest {
    val unbound = s4UnboundRequest()
    return unbound.copy(model = binder.bind(unbound))
}

private fun s4Response(
    text: String = """{"protocol_version":"${S4OneShotProposalParser.RESPONSE_VERSION}","red_point_id":"rp-1","action":"UNCERTAIN","patch":null,"reason":"局部图无法确认"}""",
    stopReason: String? = "end_turn",
    inputTokens: Int = 123,
    outputTokens: Int = 45,
    latencyMs: Long = 17,
    rawResponse: String = """{"provider":"raw-response"}""",
    toolCalls: List<RecognitionToolCall> = emptyList(),
) = RecognitionModelResponse(
    text = text, toolCalls = toolCalls, stopReason = stopReason,
    inputTokens = inputTokens, outputTokens = outputTokens, latencyMs = latencyMs,
    rawResponse = rawResponse,
)

private fun s4Reviewer(
    transport: RecognitionModelTransport,
    clock: S2HostUtcClock = S2HostUtcClock { S4_CLOCK },
    config: S4OneShotRequestConfig = S4OneShotRequestConfig(),
) = S4OneShotReviewer(transport, clock, config)

private fun s4Page(): GrayPage = GrayPage(S4_PW, S4_PH, ByteArray(S4_PW * S4_PH) { i -> ((i * 37 + 11) % 251).toByte() })

private fun s4Manifest(): PageManifest {
    val transform = Transform(offsetX = 20.0, offsetY = 10.0, scaleX = 1.0, scaleY = 1.0, rotationDeg = 0.0)
    val system = ManifestSystem(
        systemId = S4_SYS, order = 1, bboxInPage = BBox(20.0, 10.0, 180.0, 90.0),
        cropRef = "crops/p000-s01.png", cropSha256 = "b".repeat(64),
        cropSizePx = listOf(160, 80), transform = transform, lineSpacingPx = 10.0,
    )
    return PageManifest(
        pageIndex = 0, pageId = "p000", preprocessVersion = "v21-s1-test", renderDpi = 600.0,
        source = SourceInfo("c".repeat(64), S4_PW, S4_PH, 600.0), systems = listOf(system),
        noStaff = false, quality = PageQuality("pass", emptyList()), warnings = emptyList(),
        stageVersions = listOf(StageVersion("test", "1", null)),
    )
}

private fun s4Context() = ValidationContext(
    pageIndex = 0, expectedStartMeasure = 5, initialAttributes = S4_ATTRS,
    previousLineEndAttributes = S4_ATTRS,
)

class S4OneShotReviewerTest {
    @Test
    fun adapterAndEngineAutoCorrectR04ThroughOneStrictOfflineCall() = runBlocking {
        val collectedRedPointId = "rp-$S4_SYS-001"
        val responseText = """{"protocol_version":"${S4OneShotProposalParser.RESPONSE_VERSION}","red_point_id":"$collectedRedPointId","action":"CORRECTED","patch":{"kind":"replace_accidental_observation","measure_number":5,"observation_id":"o-acc","replacement":{"id":"o-acc","kind":"accidental","bbox":[${S4_M1.x0},${S4_M1.y0},${S4_M1.x1},${S4_M1.y1}],"confidence":0.95,"event_ids":["n1"],"glyph":"natural"}},"reason":"局部图显示还原号，不是升号"}"""
        val raw = """{"id":"provider-raw-envelope","choices":[{"message":{"content":"..."}}]}"""
        val transport = ScriptedS4Transport(
            s4Response(
                text = responseText, rawResponse = raw,
                inputTokens = 123, outputTokens = 45, latencyMs = 17, stopReason = "stop",
            ),
        )
        val adapter = s4Reviewer(transport)
        val engine = S4VerificationEngine(
            reviewer = adapter,
            config = S4Config(
                highestReasoningEffort = "high", maxCalls = 1,
                maxReviewRoundsBeforeFinal = 1, maxFinalRounds = 0,
            ),
            clock = { S4_CLOCK },
        )
        val outcome = engine.verify(
            page = s4Page(), manifest = s4Manifest(), line = s4Line(), context = s4Context(),
            reviewerModel = s4Profile("reviewer-model", "medium"),
            finalModel = s4Profile("final-model", "high"),
        )

        assertEquals(1, transport.calls)
        val sent = transport.captured!!
        assertTrue(sent.tools.isEmpty())
        assertEquals("v21-s4-one-shot-2.0.0", sent.model.promptVersion)
        assertEquals("natural", (outcome.line.observations.single() as AccidentalObservation).glyph)
        assertEquals(0, outcome.line.measures.single().events.single().alter)
        assertTrue(outcome.violations.isEmpty())
        assertTrue(outcome.fullyResolved)
        assertEquals(1, outcome.ledger.calls.size)
        assertEquals("s4_review", outcome.ledger.calls.single().stage)
        val call = outcome.ledger.calls.single()
        assertEquals(sent.model.promptHash, call.promptHash)
        assertEquals(sent.model.promptVersion, call.promptVersion)
        assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, call.promptVersion)
        assertEquals(Sha256.hex(raw.encodeToByteArray()), call.rawResponseSha256)
        assertEquals(123, call.tokenIn)
        assertEquals(45, call.tokenOut)
        assertEquals(17, call.latencyMs)
        assertNull(call.costUsd)
        assertEquals("stop", call.stopReason)
        assertNull(call.error)
        assertFalse(call.cacheHit)
        assertEquals(1, outcome.ledger.corrections.size)
        assertTrue(outcome.ledger.corrections.single().revalidationPassed)
    }

    @Test
    fun requiresSameConfigBoundProfileBeforeCallingTransport() = runBlocking {
        val defaultBound = s4BoundRequest()
        val defaultTransport = ScriptedS4Transport(s4Response())
        val adapter = s4Reviewer(defaultTransport)
        assertEquals("UNCERTAIN", adapter.review(defaultBound).action.name)
        assertEquals(1, defaultTransport.calls)

        val customConfig = S4OneShotRequestConfig(maxOutputTokens = 2048, temperature = 0.2)
        val mismatchTransport = ScriptedS4Transport(s4Response())
        val mismatch = assertFailsWith<S4OneShotReviewException> {
            s4Reviewer(mismatchTransport, config = customConfig).review(defaultBound)
        }
        assertEquals("profile_mismatch", mismatch.code)
        assertEquals(0, mismatchTransport.calls)

        val customBound = s4BoundRequest(S4OneShotReviewModelBinder(customConfig))
        val matchedTransport = ScriptedS4Transport(s4Response())
        s4Reviewer(matchedTransport, config = customConfig).review(customBound)
        assertEquals(1, matchedTransport.calls)
        assertEquals(2048, matchedTransport.captured!!.maxOutputTokens)
        assertEquals(0.2, matchedTransport.captured!!.temperature)
    }

    @Test
    fun invalidClockIsRejectedBeforeTransport() = runBlocking {
        val transport = ScriptedS4Transport(s4Response())
        val ex = assertFailsWith<S4OneShotReviewException> {
            s4Reviewer(transport, clock = S2HostUtcClock { "not-a-utc-timestamp" }).review(s4BoundRequest())
        }
        assertEquals("invalid_clock", ex.code)
        assertEquals(0, transport.calls)
    }

    @Test
    fun unsafeOrUnknownResponsesAreRejectedWithoutFabricatingAReviewResult() = runBlocking {
        val base = s4Response()
        val cases: List<Pair<String, RecognitionModelResponse>> = listOf(
            "tool_calls" to base.copy(toolCalls = listOf(RecognitionToolCall("tool-1", "read", "{}"))),
            "stop_reason" to base.copy(stopReason = "max_tokens"),
            "stop_reason" to base.copy(stopReason = null),
            "raw_response_empty" to base.copy(rawResponse = ""),
            "usage_unknown" to base.copy(inputTokens = 0),
            "usage_unknown" to base.copy(outputTokens = 0),
        )
        for ((expectedCode, response) in cases) {
            val transport = ScriptedS4Transport(response)
            val ex = assertFailsWith<S4OneShotReviewException> {
                s4Reviewer(transport).review(s4BoundRequest())
            }
            assertEquals(expectedCode, ex.code)
            assertEquals(1, transport.calls)
        }

        val badJson = s4Response(text = "```json\n{}\n```")
        val parserEx = assertFailsWith<S4OneShotReviewException> {
            s4Reviewer(ScriptedS4Transport(badJson)).review(s4BoundRequest())
        }
        assertEquals("proposal_rejected", parserEx.code)
        assertEquals(S4ProposalRejectionCode.JSON_SYNTAX, parserEx.rejectionCode)

        val extraRoot = s4Response(
            text = """{"protocol_version":"${S4OneShotProposalParser.RESPONSE_VERSION}","red_point_id":"rp-1","action":"UNCERTAIN","patch":null,"reason":"x","usage":{"tokenIn":1}}""",
        )
        val extraEx = assertFailsWith<S4OneShotReviewException> {
            s4Reviewer(ScriptedS4Transport(extraRoot)).review(s4BoundRequest())
        }
        assertEquals("proposal_rejected", extraEx.code)
        assertEquals(S4ProposalRejectionCode.ROOT_KEYS, extraEx.rejectionCode)
    }

    @Test
    fun transportFailureIsCategorizedWithoutLeakingItsMessageAsAResult() = runBlocking {
        val transport = ScriptedS4Transport(s4Response(), failure = IllegalStateException("sensitive-detail"))
        val ex = assertFailsWith<S4OneShotReviewException> {
            s4Reviewer(transport).review(s4BoundRequest())
        }
        assertEquals("transport_failed", ex.code)
        assertEquals("transport_failed", ex.message)
        assertEquals(1, transport.calls)
    }
}
