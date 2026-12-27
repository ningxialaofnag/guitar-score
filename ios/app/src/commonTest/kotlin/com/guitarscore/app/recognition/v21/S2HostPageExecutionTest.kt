package com.guitarscore.app.recognition.v21

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.guitarscore.app.omr.DecodedPageImage
import com.guitarscore.app.omr.PageInspection
import com.guitarscore.app.omr.PageQualityReport
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.core.recognition.PreprocessOutcome
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.identify.IdentifyConfig
import com.guitarscore.core.recognition.identify.IdentifyFailureKind
import com.guitarscore.core.recognition.identify.PitchLinePromptFactory
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionModelResponse
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class S2TestImageBitmap : ImageBitmap {
    override val width: Int = 1
    override val height: Int = 1
    override val colorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = false
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit
    override fun prepareToDraw() = Unit
}

class S2HostPageExecutionTest {
    private val cropA = GrayPage(24, 12, ByteArray(288) { ((it * 7) % 251).toByte() })
    private val cropB = GrayPage(24, 12, ByteArray(288) { ((it * 11 + 3) % 251).toByte() })

    private class ScriptedTransport(
        private val script: (RecognitionModelRequest, Int) -> RecognitionModelResponse,
    ) : RecognitionModelTransport {
        val requests = mutableListOf<RecognitionModelRequest>()
        override suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse {
            requests += request
            return script(request, requests.lastIndex)
        }
    }

    private class SequenceClock(private val values: List<String>) : S2HostUtcClock {
        private var next = 0
        override fun nowUtc(): String = values[next++]
    }

    private fun makePage(
        crops: List<GrayPage> = listOf(cropA, cropB),
        pageIndex: Int = 3,
        quality: String = "pass",
        noStaff: Boolean = false,
    ): S1RealPageOutput {
        val pageId = "p${pageIndex.toString().padStart(3, '0')}"
        val systems = crops.mapIndexed { i, crop ->
            val sid = "$pageId-s${(i + 1).toString().padStart(2, '0')}"
            ManifestSystem(
                systemId = sid,
                order = i + 1,
                bboxInPage = BBox(0.0, 0.0, crop.width.toDouble(), crop.height.toDouble()),
                cropRef = "$sid.png",
                cropSha256 = Sha256.hex(GrayPng.encode(crop)),
                cropSizePx = listOf(crop.width, crop.height),
                transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0),
                lineSpacingPx = 4.0,
            )
        }
        val manifest = PageManifest(
            pageIndex = pageIndex,
            pageId = pageId,
            preprocessVersion = "v21-s1-test",
            renderDpi = 600.0,
            source = SourceInfo("a".repeat(64), 1200, 1600, null),
            systems = systems,
            noStaff = noStaff,
            quality = PageQuality(quality, emptyList()),
            warnings = emptyList(),
            stageVersions = emptyList(),
        )
        val json = PageManifestJson.encode(manifest)
        val typed = PageManifestJson.parse(json)
        require(PageManifestJson.encode(typed) == json)
        return S1RealPageOutput(
            outcome = PreprocessOutcome(
                manifest = typed,
                crops = systems.mapIndexed { i, s -> s.systemId to crops[i] }.toMap(),
                cropPngs = systems.mapIndexed { i, s -> s.systemId to GrayPng.encode(crops[i]) }.toMap(),
            ),
            manifestJson = json,
            manifestSha256 = Sha256.hex(json.encodeToByteArray()),
            sourceByteBasis = S1SourceByteBasis.ORIGINAL_PAGE_FILE,
            s1ElapsedMs = 12,
        )
    }

    private fun lineJson(
        systemId: String,
        cropSha256: String,
        clef: Clef = Clef("G", 2, 0),
        key: KeySignature = KeySignature(0, "major"),
        time: TimeSignature = TimeSignature(4, 4),
        warning: String? = null,
    ): String {
        val warnings = if (warning == null) "" else "\"$warning\""
        return """
            {
              "schema_version": "recognition.line_result/1.0",
              "system_id": "$systemId",
              "crop_sha256": "$cropSha256",
              "model_id": "self-report-model",
              "model_version": "self-report-version",
              "prompt_version": "self-report-prompt",
              "coordinate_space": "line_crop_normalized",
              "clef": {"sign": "${clef.sign}", "line": ${clef.line}, "octave_change": ${clef.octaveChange}},
              "key": {"fifths": ${key.fifths}, "mode": "${key.mode}"},
              "time": {"beats": ${time.beats}, "beat_type": ${time.beatType}},
              "measures": [{
                "number": 1, "barline_end": "single", "attributes": null,
                "events": [{
                  "id": "e1", "kind": "rest", "step": null, "alter": null, "octave": null,
                  "duration": "1", "type": "quarter", "dots": 0, "rest": true, "grace": false,
                  "voice": "1", "staff": 1, "onset": "0",
                  "tie": null, "slur": null, "tuplet": null, "notehead": null,
                  "finger_left": null, "finger_right": null, "tech": null,
                  "bbox": [0.1, 0.1, 0.2, 0.2], "confidence": 0.9
                }],
                "texts": [], "unknown_symbols": [], "warnings": [$warnings]
              }],
              "uncertainties": []
            }
        """.trimIndent()
    }

    private fun response(
        text: String,
        raw: String,
        tokenIn: Int,
        tokenOut: Int,
        tools: List<RecognitionToolCall> = emptyList(),
    ): RecognitionModelResponse = RecognitionModelResponse(
        text = text,
        toolCalls = tools,
        inputTokens = tokenIn,
        outputTokens = tokenOut,
        rawResponse = raw,
    )

    private fun executor(
        transport: RecognitionModelTransport,
        clock: S2HostUtcClock,
        config: IdentifyConfig = IdentifyConfig(),
        model: S2HostModelIdentity = S2HostModelIdentity("host-vision", null, "high"),
    ) = S2HostPageExecutor(transport, PitchLinePromptFactory(), model, clock, config)

    @Test
    fun passPageRunsSystemsInManifestOrderAndCarriesOnlyPreviousResultAttributes() = runBlocking {
        val page = makePage()
        val systems = page.outcome.manifest.systems
        val firstAttrs = LineAttributes(Clef("C", 3, 0), KeySignature(-3, "major"), TimeSignature(6, 8))
        val transport = ScriptedTransport { _, i ->
            response(
                lineJson(
                    systems[i].systemId,
                    systems[i].cropSha256,
                    clef = if (i == 0) firstAttrs.clef else Clef("G", 2, 0),
                    key = if (i == 0) firstAttrs.key else KeySignature(1, "minor"),
                    time = if (i == 0) firstAttrs.time else TimeSignature(3, 4),
                    warning = PitchLinePromptFactory.MILESTONE_WARNING,
                ),
                raw = " provider-raw-${i + 1}\n",
                tokenIn = 11 + i,
                tokenOut = 7 + i,
            )
        }
        val clock = SequenceClock(
            listOf("2026-12-22T17:30:00Z", "2026-12-22T17:30:02.125Z"),
        )
        val run = assertIs<S2HostPageRun.Completed>(executor(transport, clock).recognizePage(page))

        assertEquals(3, run.pageIndex)
        assertEquals("p003", run.pageId)
        assertEquals(page.manifestSha256, run.manifestSha256)
        assertEquals(listOf("p003-s01", "p003-s02"), run.systems.map { it.systemId })
        assertEquals(listOf("p003-s01", "p003-s02"), run.lines.map { it.systemId })
        assertTrue(run.lines.all { it.measures.single().events.single().id == "e1" })
        assertTrue(run.lines.all { PitchLinePromptFactory.MILESTONE_WARNING in it.measures.single().warnings })
        assertNull(run.systems[0].inherited)
        assertEquals(firstAttrs, run.systems[1].inherited)
        assertEquals(firstAttrs.clef, run.systems[0].outcome.result.clef)

        assertEquals(2, transport.requests.size)
        assertTrue(transport.requests[0].messages.single().text.contains("system_id=p003-s01"))
        assertTrue(transport.requests[0].messages.single().text.contains("无（首页首行"))
        assertTrue(transport.requests[1].messages.single().text.contains("system_id=p003-s02"))
        assertTrue(transport.requests[1].messages.single().text.contains("clef={sign:C,line:3,octave_change:0}"))
        assertTrue(transport.requests[1].messages.single().text.contains("key={fifths:-3,mode:\"major\"}"))
        assertTrue(transport.requests[1].messages.single().text.contains("time={beats:6,beat_type:8}"))
        for (request in transport.requests) {
            assertEquals("host-vision", request.model.modelId)
            assertNull(request.model.modelVersion)
            assertEquals("high", request.model.reasoningEffort)
            assertEquals(PitchLinePromptFactory.PROMPT_VERSION, request.model.promptVersion)
            assertEquals(64, request.model.promptHash.length)
            assertEquals(64, request.model.paramsHash.length)
        }

        assertEquals(2, run.calls.size)
        assertEquals(listOf("p003/p003-s01/1", "p003/p003-s02/1"), run.calls.map { it.hostRecordId })
        assertEquals(listOf("p003-s01", "p003-s02"), run.calls.map { it.systemId })
        assertEquals(listOf(systems[0].cropSha256, systems[1].cropSha256), run.calls.map { it.cropSha256 })
        assertEquals(listOf("2026-12-22T17:30:00Z", "2026-12-22T17:30:02.125Z"), run.calls.map { it.startedAt })
        assertEquals(listOf("initial", "initial"), run.calls.map { it.traceCall.kind })
        assertEquals(S2HostObservedUsage(11, 7), run.calls[0].observedUsage)
        assertEquals(S2HostObservedUsage(12, 8), run.calls[1].observedUsage)
        assertEquals(run.calls[0].traceCall.tokenIn, 11)
        assertEquals(run.calls[1].traceCall.tokenOut, 8)
        assertEquals(
            Sha256.hex(" provider-raw-1\n".encodeToByteArray()),
            run.calls[0].observedRawResponseSha256,
        )
        assertEquals(run.calls[0].traceCall.rawResponseSha256, run.calls[0].observedRawResponseSha256)
        for (call in run.calls) {
            assertNull(call.costUsd)
            assertFalse(call.hostCacheHit)
            assertTrue(call.hostElapsedMs >= 0)
        }
    }

    @Test
    fun skippedOrRejectedOrEmptyPagesNeverStartS2() = runBlocking {
        val transport = ScriptedTransport { _, _ -> error("不得调用模型") }
        val clock = SequenceClock(emptyList())
        val runner = executor(transport, clock)

        val skipped = makePage(crops = emptyList(), quality = "skipped", noStaff = true)
        val skippedRun = assertIs<S2HostPageRun.NotStarted>(runner.recognizePage(skipped))
        assertEquals(S2HostNotStartedReason.QUALITY_NOT_PASS, skippedRun.reason)
        assertEquals("skipped", skippedRun.detail)

        val rejected = makePage(crops = emptyList(), quality = "reject", noStaff = true)
        val rejectedRun = assertIs<S2HostPageRun.NotStarted>(runner.recognizePage(rejected))
        assertEquals(S2HostNotStartedReason.QUALITY_NOT_PASS, rejectedRun.reason)
        assertEquals("reject", rejectedRun.detail)

        val emptyPass = makePage(crops = emptyList(), quality = "pass")
        val emptyRun = assertIs<S2HostPageRun.NotStarted>(runner.recognizePage(emptyPass))
        assertEquals(S2HostNotStartedReason.NO_SYSTEMS, emptyRun.reason)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun invalidManifestAndCropBindingsAreRejectedBeforeAnyCall() = runBlocking {
        val transport = ScriptedTransport { _, _ -> error("不得调用模型") }
        val runner = executor(transport, SequenceClock(emptyList()))
        val good = makePage()
        val sid = good.outcome.manifest.systems.first().systemId

        val wrongDeclaredHash = good.copy(manifestSha256 = "0".repeat(64))
        val hashRun = assertIs<S2HostPageRun.NotStarted>(runner.recognizePage(wrongDeclaredHash))
        assertEquals(S2HostNotStartedReason.INVALID_MANIFEST, hashRun.reason)

        val badJson = "{not json"
        val badJsonRun = assertIs<S2HostPageRun.NotStarted>(
            runner.recognizePage(
                good.copy(
                    manifestJson = badJson,
                    manifestSha256 = Sha256.hex(badJson.encodeToByteArray()),
                ),
            ),
        )
        assertEquals(S2HostNotStartedReason.INVALID_MANIFEST, badJsonRun.reason)

        val nonCanonical = good.manifestJson.replace("  \"page_id\"", "\"page_id\"")
        val nonCanonicalRun = assertIs<S2HostPageRun.NotStarted>(
            runner.recognizePage(
                good.copy(
                    manifestJson = nonCanonical,
                    manifestSha256 = Sha256.hex(nonCanonical.encodeToByteArray()),
                ),
            ),
        )
        assertEquals(S2HostNotStartedReason.INVALID_MANIFEST, nonCanonicalRun.reason)

        val original = good.outcome.crops.getValue(sid)
        val tampered = GrayPage(original.width, original.height, original.pixels.copyOf().also { it[0] = (it[0] + 1).toByte() })
        val tamperedRun = assertIs<S2HostPageRun.NotStarted>(
            runner.recognizePage(
                good.copy(outcome = good.outcome.copy(crops = good.outcome.crops + (sid to tampered))),
            ),
        )
        assertEquals(S2HostNotStartedReason.CROP_HASH_MISMATCH, tamperedRun.reason)

        val missingRun = assertIs<S2HostPageRun.NotStarted>(
            runner.recognizePage(
                good.copy(outcome = good.outcome.copy(crops = good.outcome.crops - sid)),
            ),
        )
        assertEquals(S2HostNotStartedReason.CROP_MISSING, missingRun.reason)
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun toolRoundParseRetryAndAcceptedCallAreAllInHostLedger() = runBlocking {
        val page = makePage(crops = listOf(cropA))
        val system = page.outcome.manifest.systems.single()
        val valid = lineJson(system.systemId, system.cropSha256)
        val transport = ScriptedTransport { _, i ->
            when (i) {
                0 -> response(
                    "",
                    raw = "raw-tool-response",
                    tokenIn = 21,
                    tokenOut = 4,
                    tools = listOf(RecognitionToolCall("t1", "get_line_hint", "{}")),
                )
                1 -> response("not-json", raw = "raw-parse-retry", tokenIn = 15, tokenOut = 2)
                else -> response(valid, raw = "raw-accepted", tokenIn = 18, tokenOut = 8)
            }
        }
        val clock = SequenceClock(
            listOf("2026-12-22T17:31:00Z", "2026-12-22T17:31:01Z", "2026-12-22T17:31:02Z"),
        )
        val run = assertIs<S2HostPageRun.Completed>(
            executor(transport, clock, IdentifyConfig(maxParseRetries = 1)).recognizePage(page),
        )
        val systemRun = run.systems.single()
        assertTrue(systemRun.outcome.trace.accepted)
        assertEquals(1, systemRun.outcome.trace.parseFailures)
        assertEquals(1, systemRun.outcome.trace.toolRoundsUsed)
        assertEquals("get_line_hint", systemRun.outcome.trace.tools.single().name)
        assertTrue(systemRun.outcome.trace.tools.single().executed)

        assertEquals(listOf("initial", "tool_continue", "parse_retry"), run.calls.map { it.traceCall.kind })
        assertEquals(listOf("parse_rejected_retrying"), run.calls.map { it.traceCall.error }.filterNotNull())
        assertNull(run.calls.last().traceCall.error)
        assertEquals(
            listOf(S2HostObservedUsage(21, 4), S2HostObservedUsage(15, 2), S2HostObservedUsage(18, 8)),
            run.calls.map { it.observedUsage },
        )
        assertEquals(
            listOf("2026-12-22T17:31:00Z", "2026-12-22T17:31:01Z", "2026-12-22T17:31:02Z"),
            run.calls.map { it.startedAt },
        )
        // 三次调用都在同一系统；工具和重问都真实发回模型，账目不能只留下最终一次。
        assertEquals(listOf(1, 3, 5), transport.requests.map { it.messages.size })
        assertEquals(4, transport.requests[0].tools.size)
        assertTrue(transport.requests[0].tools.any { it.name == "get_line_hint" })
    }

    @Test
    fun transportFailureStopsPageKeepsCompletedPrefixButNeverExposesPartialLines() = runBlocking {
        val page = makePage()
        val systems = page.outcome.manifest.systems
        val transport = ScriptedTransport { _, i ->
            if (i == 0) {
                response(
                    lineJson(systems[0].systemId, systems[0].cropSha256),
                    raw = "raw-first-success",
                    tokenIn = 31,
                    tokenOut = 12,
                )
            } else {
                throw RecognitionModelTransportException(
                    "HTTP_503",
                    "synthetic busy",
                    retryable = true,
                    httpStatus = 503,
                )
            }
        }
        val clock = SequenceClock(listOf("2026-12-22T17:32:00Z", "2026-12-22T17:32:01Z"))
        val run = assertIs<S2HostPageRun.Failed>(executor(transport, clock).recognizePage(page))
        assertEquals(IdentifyFailureKind.TRANSPORT_ERROR, run.failure.kind)
        assertEquals("p003-s02", run.failure.systemId)
        assertFalse(run.failure.trace.accepted)
        assertEquals(listOf("p003-s01"), run.completedBeforeFailure.map { it.systemId })
        assertEquals(2, run.calls.size)
        assertEquals(2, transport.requests.size, "传输层不自动重试，一次失败只留一次实际调用")

        val first = run.calls[0]
        assertEquals(S2HostObservedUsage(31, 12), first.observedUsage)
        assertNotNull(first.traceCall.rawResponseSha256)
        assertNull(first.traceCall.error)

        val failed = run.calls[1]
        assertEquals("p003-s02", failed.systemId)
        assertEquals("2026-12-22T17:32:01Z", failed.startedAt)
        assertNull(failed.observedUsage)
        assertNull(failed.observedRawResponseSha256)
        assertNull(failed.costUsd)
        assertEquals(0, failed.traceCall.tokenIn, "trace 的 0 是未知占位，不得复制到 observedUsage")
        assertEquals(0, failed.traceCall.tokenOut)
        assertNull(failed.traceCall.rawResponseSha256)
        assertEquals("RecognitionModelTransportException", failed.traceCall.error)
    }

    @Test
    fun parseExhaustionKeepsActualUsageButReturnsFailedNotCompleted() = runBlocking {
        val page = makePage(crops = listOf(cropA))
        val transport = ScriptedTransport { _, i ->
            response("still-not-json-${i + 1}", raw = "synthetic-raw-$i", tokenIn = 19 + i, tokenOut = 3 + i)
        }
        val clock = SequenceClock(listOf("2026-12-22T17:33:00Z", "2026-12-22T17:33:01Z"))
        val run = assertIs<S2HostPageRun.Failed>(
            executor(transport, clock, IdentifyConfig(maxParseRetries = 1)).recognizePage(page),
        )
        assertEquals(IdentifyFailureKind.INVALID_LINE_RESULT, run.failure.kind)
        assertTrue(run.completedBeforeFailure.isEmpty())
        assertEquals(2, run.calls.size)
        assertEquals(listOf("parse_rejected_retrying", "invalid_line_result"), run.calls.map { it.traceCall.error })
        assertEquals(listOf(S2HostObservedUsage(19, 3), S2HostObservedUsage(20, 4)), run.calls.map { it.observedUsage })
        assertTrue(run.calls.all { it.costUsd == null })
        assertTrue(run.calls.all { it.observedRawResponseSha256 != null })
        assertFalse(run.failure.trace.accepted)
    }

    @Test
    fun invalidClockAndModelIdentityAreNeverSilentlyAccepted() = runBlocking {
        assertFailsWith<IllegalArgumentException> { S2HostModelIdentity(" ", null, "high") }
        assertFailsWith<IllegalArgumentException> { S2HostModelIdentity("m", "", "high") }
        assertFailsWith<IllegalArgumentException> { S2HostModelIdentity("m", null, " ") }

        val transport = ScriptedTransport { _, _ -> error("非法时钟不得调用模型") }
        val runner = executor(transport, SequenceClock(listOf("2026-02-30T25:00:00Z")))
        val run = assertIs<S2HostPageRun.Failed>(runner.recognizePage(makePage(crops = listOf(cropA))))
        assertEquals(IdentifyFailureKind.TRANSPORT_ERROR, run.failure.kind)
        assertEquals(0, transport.requests.size)
        assertFalse(run.failure.trace.accepted)
        assertEquals("IllegalArgumentException", run.failure.trace.calls.single().error)
        assertNull(run.calls.single().observedUsage)
        assertNull(run.calls.single().costUsd)
    }

    @Test
    fun realS1OutputFeedsSequentialS2AndCompletesWithoutClaimingProductAcceptance() = runBlocking {
        val width = 1200
        val height = 1600
        val rgb = ByteArray(width * height * 3) { 255.toByte() }
        for (top in listOf(260, 900)) {
            for (k in 0 until 5) {
                val y = top + k * 16
                for (x in 100..1100) {
                    val at = (y * width + x) * 3
                    rgb[at] = 0
                    rgb[at + 1] = 0
                    rgb[at + 2] = 0
                }
            }
        }
        val inspection = PageInspection(
            file = PickedRecognitionFile("synthetic-two-staves.png", "synthetic-original".encodeToByteArray()),
            pageIndex = 0,
            pageCount = 1,
            decoded = DecodedPageImage(S2TestImageBitmap(), width, height, rgb),
            quality = PageQualityReport.EMPTY,
        )
        val page = S1RealPageProducer.produce(inspection)
        val systems = page.outcome.manifest.systems
        assertEquals(listOf("p000-s01", "p000-s02"), systems.map { it.systemId })
        val transport = ScriptedTransport { _, i ->
            val s = systems[i]
            response(
                lineJson(s.systemId, s.cropSha256, clef = Clef("F", 4, 0), key = KeySignature(-2, "minor"), time = TimeSignature(12, 8)),
                raw = "s1-synthetic-raw-$i",
                tokenIn = 100 + i,
                tokenOut = 20 + i,
            )
        }
        val clock = SequenceClock(listOf("2026-12-22T17:34:00Z", "2026-12-22T17:34:01Z"))
        val run = assertIs<S2HostPageRun.Completed>(
            executor(transport, clock, IdentifyConfig()).recognizePage(page),
        )
        assertEquals(listOf("p000-s01", "p000-s02"), run.lines.map { it.systemId })
        assertEquals(run.lines[0].cropSha256, page.outcome.manifest.systems[0].cropSha256)
        assertEquals(run.lines[1].cropSha256, page.outcome.manifest.systems[1].cropSha256)
        assertEquals(LineAttributes(Clef("F", 4, 0), KeySignature(-2, "minor"), TimeSignature(12, 8)), run.systems[1].inherited)
        assertEquals(2, run.calls.size)
        assertTrue(run.calls.all { it.observedUsage != null && it.costUsd == null })
        // 合成输入仅验证 W-A → W-B 宿主对象接线，不是模型实测或 S3/S4/S5/产品验收。
    }
}
