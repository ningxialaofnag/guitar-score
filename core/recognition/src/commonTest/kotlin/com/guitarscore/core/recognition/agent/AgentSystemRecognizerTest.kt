package com.guitarscore.core.recognition.agent

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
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
import com.guitarscore.core.recognition.identify.IdentifyException
import com.guitarscore.core.recognition.identify.IdentifyFailureKind
import com.guitarscore.core.recognition.identify.IdentifyPrompt
import com.guitarscore.core.recognition.identify.IdentifyPromptFactory
import com.guitarscore.core.recognition.identify.MessageRole
import com.guitarscore.core.recognition.identify.RecognitionMessage
import com.guitarscore.core.recognition.identify.RecognitionModelRequest
import com.guitarscore.core.recognition.identify.RecognitionModelResponse
import com.guitarscore.core.recognition.identify.RecognitionModelTransport
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgentSystemRecognizerTest {
    private val cropHash = "b".repeat(64)
    private val sourceHash = "c".repeat(64)
    private val systemId = "p001-s01"
    private val crop = GrayPage(20, 10, ByteArray(200) { (it % 251).toByte() })
    private val inherited = LineAttributes(Clef("G", 2, -1), KeySignature(-1, "minor"), TimeSignature(3, 4))
    private val prompt = IdentifyPrompt(
        version = "v21-s2-test-1",
        systemText = "你只输出严格 JSON。",
        userText = "读取这一行的五线谱。",
    )
    private val promptFactory = IdentifyPromptFactory { prompt }
    private val profile = ModelProfile(
        modelId = "fake-model",
        modelVersion = "vision-1",
        promptVersion = "caller-wrong-version",
        promptHash = "caller-wrong-hash",
        reasoningEffort = "max",
        paramsHash = "caller-wrong-params",
    )

    private fun baseRequest(): SystemRecognitionRequest {
        val system = ManifestSystem(
            systemId = systemId,
            order = 1,
            bboxInPage = BBox(0.0, 0.0, 20.0, 10.0),
            cropRef = "p001-s01.png",
            cropSha256 = cropHash,
            cropSizePx = listOf(crop.width, crop.height),
            transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0),
            lineSpacingPx = 5.0,
        )
        val manifest = PageManifest(
            pageIndex = 0,
            pageId = "p001",
            preprocessVersion = "v21-s1-0.2",
            renderDpi = 600.0,
            source = SourceInfo(sourceHash, 100, 200, 600.0),
            systems = listOf(system),
            noStaff = false,
            quality = PageQuality("pass", emptyList()),
            warnings = emptyList(),
            stageVersions = emptyList(),
        )
        return SystemRecognitionRequest(
            manifest = manifest,
            system = system,
            crop = crop,
            inherited = inherited,
            model = profile,
        )
    }

    private fun validLineJson(
        returnedSystemId: String = systemId,
        returnedCropHash: String = cropHash,
        returnedModelId: String = "model-self-report",
        returnedModelVersion: String = "self-report-v",
        returnedPromptVersion: String = "self-report-prompt",
    ): String = """
        {
          "schema_version": "recognition.line_result/1.0",
          "system_id": "$returnedSystemId",
          "crop_sha256": "$returnedCropHash",
          "model_id": "$returnedModelId",
          "model_version": "$returnedModelVersion",
          "prompt_version": "$returnedPromptVersion",
          "coordinate_space": "line_crop_normalized",
          "clef": {"sign": "G", "line": 2, "octave_change": -1},
          "key": {"fifths": -1, "mode": "minor"},
          "time": {"beats": 3, "beat_type": 4},
          "measures": [
            {
              "number": 1,
              "barline_end": "single",
              "attributes": null,
              "events": [
                {
                  "id": "e1", "kind": "rest", "step": null, "alter": null, "octave": null,
                  "duration": "1", "type": "quarter", "dots": 0, "rest": true, "grace": false,
                  "voice": "1", "staff": 1, "onset": "0",
                  "tie": null, "slur": null, "tuplet": null,
                  "notehead": null, "finger_left": null, "finger_right": null, "tech": null,
                  "bbox": [0.1, 0.1, 0.2, 0.2], "confidence": 0.9
                }
              ],
              "texts": [],
              "unknown_symbols": [],
              "warnings": []
            }
          ],
          "uncertainties": []
        }
    """.trimIndent()

    private class ScriptedTransport(
        private val script: List<() -> RecognitionModelResponse>,
    ) : RecognitionModelTransport {
        val requests = mutableListOf<RecognitionModelRequest>()
        override suspend fun complete(request: RecognitionModelRequest): RecognitionModelResponse {
            requests += request
            val index = requests.lastIndex
            check(index < script.size) { "unexpected model call #${index + 1}" }
            return script[index]()
        }
    }

    private class CountedToolset(private val inner: RecognitionToolset) : RecognitionToolset {
        val executed = mutableListOf<String>()
        override val specs get() = inner.specs
        override suspend fun execute(call: RecognitionToolCall): RecognitionToolResult {
            executed += call.name
            return inner.execute(call)
        }
    }

    private fun finalResponse(
        text: String = validLineJson(),
        raw: String = "raw-final",
        inputTokens: Int = 120,
        outputTokens: Int = 40,
        latencyMs: Long = 75,
    ) = RecognitionModelResponse(
        text = text,
        stopReason = "stop",
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        latencyMs = latencyMs,
        rawResponse = raw,
    )

    @Test
    fun singleLineUsesActualPromptAndModelMetadataAndRecordsTrace() = runTest {
        val transport = ScriptedTransport(
            listOf({
                finalResponse(
                    text = validLineJson(
                        returnedModelId = "model-self-report",
                        returnedModelVersion = "self-report-v",
                        returnedPromptVersion = "self-report-prompt",
                    ),
                    raw = "raw-response-1",
                    inputTokens = 123,
                    outputTokens = 45,
                    latencyMs = 77,
                )
            }),
        )
        val agent = AgentSystemRecognizer(transport, promptFactory, IdentifyConfig())
        val outcome = agent.recognizeSystemWithTrace(baseRequest())

        assertTrue(outcome.trace.accepted)
        assertEquals(1, outcome.trace.calls.size)
        assertEquals(0, outcome.trace.tools.size)
        assertEquals(0, outcome.trace.parseFailures)
        val call = outcome.trace.calls.single()
        assertEquals("initial", call.kind)
        assertEquals("fake-model", call.modelId)
        assertEquals("vision-1", call.modelVersion)
        assertEquals(prompt.version, call.promptVersion)
        assertEquals(prompt.digest(), call.promptHash)
        assertEquals("max", call.reasoningEffort)
        assertTrue(call.paramsHash != profile.paramsHash)
        assertEquals(64, call.paramsHash.length)
        assertEquals(64, call.requestSha256.length)
        assertEquals(64, call.cacheKey.length)
        assertEquals(Sha256.hex("raw-response-1".encodeToByteArray()), call.rawResponseSha256)
        assertEquals(123, call.tokenIn)
        assertEquals(45, call.tokenOut)
        assertEquals(77, call.latencyMs)
        assertEquals("stop", call.stopReason)
        assertNull(call.error)

        // Model self-reported provenance is not trusted; actual profile/prompt metadata wins.
        assertEquals("fake-model", outcome.result.modelId)
        assertEquals("vision-1", outcome.result.modelVersion)
        assertEquals(prompt.version, outcome.result.promptVersion)
        assertEquals(systemId, outcome.result.systemId)
        assertEquals(cropHash, outcome.result.cropSha256)

        val sent = transport.requests.single()
        assertEquals("max", sent.model.reasoningEffort)
        assertEquals(prompt.digest(), sent.model.promptHash)
        assertEquals(call.paramsHash, sent.model.paramsHash)
        assertEquals(listOf("crop_zoom", "get_line_hint", "symbol_table_lookup", "report_uncertain"), sent.tools.map { it.name })
        assertEquals(MessageRole.USER, sent.messages.single().role)
        assertEquals(prompt.userText, sent.messages.single().text)
        val image = sent.messages.single().images.single()
        assertEquals("image/png", image.mediaType)
        assertEquals(20, image.width)
        assertEquals(10, image.height)
        assertContentEquals(GrayPng.encode(crop), image.bytes)
    }

    @Test
    fun parseFailureIsRetriedOnceThenAccepted() = runTest {
        val transport = ScriptedTransport(
            listOf(
                { finalResponse(text = "not json", raw = "raw-bad") },
                { finalResponse(text = validLineJson(), raw = "raw-good") },
            ),
        )
        val agent = AgentSystemRecognizer(transport, promptFactory, IdentifyConfig(maxParseRetries = 1))
        val outcome = agent.recognizeSystemWithTrace(baseRequest())

        assertEquals(2, outcome.trace.calls.size)
        assertEquals(1, outcome.trace.parseFailures)
        assertTrue(outcome.trace.accepted)
        assertEquals(listOf("initial", "parse_retry"), outcome.trace.calls.map { it.kind })
        assertEquals("parse_rejected_retrying", outcome.trace.calls[0].error)
        assertNull(outcome.trace.calls[1].error)
        assertEquals(Sha256.hex("raw-good".encodeToByteArray()), outcome.trace.calls[1].rawResponseSha256)
        val second = transport.requests[1]
        assertEquals(
            listOf(MessageRole.USER, MessageRole.ASSISTANT, MessageRole.USER),
            second.messages.map { it.role },
        )
        assertEquals("not json", second.messages[1].text)
        assertTrue("严格校验" in second.messages[2].text)
        assertTrue("Markdown" in second.messages[2].text)
    }

    @Test
    fun parseFailureStopsAtConfiguredRetryBoundAndNeverReturnsPartialResult() = runTest {
        val transport = ScriptedTransport(
            listOf(
                { finalResponse(text = "not json", raw = "raw-1") },
                { finalResponse(text = "still not json", raw = "raw-2") },
                { finalResponse(text = validLineJson(), raw = "raw-should-not-be-called") },
            ),
        )
        val agent = AgentSystemRecognizer(transport, promptFactory, IdentifyConfig(maxParseRetries = 1))
        val error = assertFailsWith<IdentifyException> { agent.recognizeSystemWithTrace(baseRequest()) }

        assertEquals(IdentifyFailureKind.INVALID_LINE_RESULT, error.kind)
        assertEquals(2, transport.requests.size)
        assertEquals(2, error.trace.calls.size)
        assertEquals(2, error.trace.parseFailures)
        assertTrue(!error.trace.accepted)
        assertEquals("invalid_line_result", error.trace.calls.last().error)
    }

    @Test
    fun multiRoundToolsAreProgramExecutedAndReportedUncertaintyIsMerged() = runTest {
        val tokenA = RecognitionToolCall("c1", "get_line_hint", "{}")
        val tokenB = RecognitionToolCall("c2", "crop_zoom", """{"bbox":[0.0,0.0,0.5,0.5],"zoom":2}""")
        val tokenC = RecognitionToolCall("c3", "report_uncertain", """{"reason":"smudge","kind":"illegible","measure":1,"event_id":null,"bbox":[0.1,0.1,0.2,0.2]}""")
        val tokenD = RecognitionToolCall("c4", "symbol_table_lookup", """{"symbol":"H"}""")
        val transport = ScriptedTransport(
            listOf(
                {
                    RecognitionModelResponse(
                        text = "",
                        toolCalls = listOf(tokenA, tokenB, tokenC, tokenD),
                        stopReason = "tool_calls",
                        inputTokens = 200,
                        outputTokens = 30,
                        latencyMs = 50,
                        rawResponse = "raw-tool-response",
                    )
                },
                { finalResponse(text = validLineJson(), raw = "raw-final-2") },
            ),
        )
        val inner = ProgramRecognitionTools(crop, inherited, symbolTable = mapOf("H" to "击勾弦符号"))
        val spy = CountedToolset(inner)
        val agent = AgentSystemRecognizer(
            transport = transport,
            promptFactory = promptFactory,
            config = IdentifyConfig(),
            toolsetFactory = { spy },
        )
        val outcome = agent.recognizeSystemWithTrace(baseRequest())

        assertEquals(2, outcome.trace.calls.size)
        assertEquals(listOf("initial", "tool_continue"), outcome.trace.calls.map { it.kind })
        assertEquals(1, outcome.trace.toolRoundsUsed)
        assertEquals(4, outcome.trace.tools.size)
        assertTrue(outcome.trace.tools.all { it.allowedByWhitelist && it.executed && it.error == null })
        assertEquals(listOf("get_line_hint", "crop_zoom", "report_uncertain", "symbol_table_lookup"), spy.executed)
        assertEquals(4, outcome.trace.tools.map { it.callId }.distinct().size)

        val secondRequest = transport.requests[1]
        assertEquals(
            listOf(
                MessageRole.USER,
                MessageRole.ASSISTANT,
                MessageRole.TOOL,
                MessageRole.TOOL,
                MessageRole.TOOL,
                MessageRole.TOOL,
            ),
            secondRequest.messages.map { it.role },
        )
        assertEquals(listOf("c1", "c2", "c3", "c4"), secondRequest.messages[1].toolCalls.map { it.id })
        val hint = secondRequest.messages[2]
        assertEquals("c1", hint.toolCallId)
        assertTrue("\"sign\":\"G\"" in hint.text)
        assertTrue("\"beats\":3" in hint.text)

        val cropTool = secondRequest.messages[3]
        assertEquals("c2", cropTool.toolCallId)
        assertTrue("\"pixel_bbox\":[0,0,10,5]" in cropTool.text)
        assertTrue("\"width\":20" in cropTool.text)
        assertTrue("\"height\":10" in cropTool.text)
        val zoomed = cropTool.images.single()
        assertEquals(20, zoomed.width)
        assertEquals(10, zoomed.height)
        assertEquals("image/png", zoomed.mediaType)
        assertTrue(zoomed.bytes.isNotEmpty())
        assertEquals(Sha256.hex(zoomed.bytes), regexSha(cropTool.text))

        val uncertainTool = secondRequest.messages[4]
        assertEquals("c3", uncertainTool.toolCallId)
        assertTrue("\"id\":\"u-tool-1\"" in uncertainTool.text)

        val symbolTool = secondRequest.messages[5]
        assertEquals("c4", symbolTool.toolCallId)
        assertTrue("\"found\":true" in symbolTool.text)
        assertTrue("击勾弦符号" in symbolTool.text)

        val merged = outcome.result.uncertainties.single()
        assertEquals("u-tool-1", merged.id)
        assertEquals("smudge", merged.reason)
        assertEquals("illegible", merged.kind)
        assertEquals(BBox(0.1, 0.1, 0.2, 0.2), merged.bbox)
    }

    @Test
    fun unknownToolsAreRejectedBeforeDispatchAndNoFilePathIsAccepted() = runTest {
        val evil = RecognitionToolCall("bad1", "read_file", """{"path":"/etc/passwd"}""")
        val good = RecognitionToolCall("ok1", "get_line_hint", "{}")
        val transport = ScriptedTransport(
            listOf(
                {
                    RecognitionModelResponse(
                        toolCalls = listOf(evil, good),
                        rawResponse = "raw-tools",
                    )
                },
                { finalResponse() },
            ),
        )
        val spy = CountedToolset(ProgramRecognitionTools(crop, inherited))
        val agent = AgentSystemRecognizer(
            transport = transport,
            promptFactory = promptFactory,
            config = IdentifyConfig(),
            toolsetFactory = { spy },
        )
        val outcome = agent.recognizeSystemWithTrace(baseRequest())

        assertTrue(outcome.trace.accepted)
        assertEquals(1, outcome.trace.rejectedToolCalls)
        assertEquals(2, outcome.trace.tools.size)
        val rejected = outcome.trace.tools[0]
        assertEquals("read_file", rejected.name)
        assertTrue(!rejected.allowedByWhitelist && !rejected.executed)
        assertEquals("tool_not_allowed", rejected.error)
        assertEquals("get_line_hint", outcome.trace.tools[1].name)
        assertTrue(outcome.trace.tools[1].executed)
        assertEquals(listOf("get_line_hint"), spy.executed)

        val toolMessages = transport.requests[1].messages.filter { it.role == MessageRole.TOOL }
        assertEquals(listOf("bad1", "ok1"), toolMessages.map { it.toolCallId })
        assertEquals("""{"ok":false,"error":"tool_not_allowed"}""", toolMessages[0].text)
        assertTrue("/etc/passwd" !in toolMessages[0].text)
    }

    @Test
    fun invalidToolArgumentsReturnStructuredErrorsWithoutSideEffects() = runTest {
        val badArgs = RecognitionToolCall("bad1", "crop_zoom", """{"bbox":[0.9,0.0,0.2,1.0]}""")
        val extraArgs = RecognitionToolCall("bad2", "get_line_hint", """{"unexpected":1}""")
        val transport = ScriptedTransport(
            listOf(
                {
                    RecognitionModelResponse(
                        toolCalls = listOf(badArgs, extraArgs),
                        rawResponse = "raw-tools",
                    )
                },
                { finalResponse() },
            ),
        )
        val spy = CountedToolset(ProgramRecognitionTools(crop, inherited))
        val agent = AgentSystemRecognizer(
            transport = transport,
            promptFactory = promptFactory,
            config = IdentifyConfig(),
            toolsetFactory = { spy },
        )
        val outcome = agent.recognizeSystemWithTrace(baseRequest())

        assertTrue(outcome.trace.accepted)
        assertEquals(listOf("crop_zoom", "get_line_hint"), spy.executed)
        assertEquals(2, outcome.trace.tools.size)
        assertTrue(outcome.trace.tools.all { it.executed && it.error == "invalid_tool_arguments" })
        val toolMessages = transport.requests[1].messages.filter { it.role == MessageRole.TOOL }
        assertTrue(toolMessages.all { "\"error\":\"invalid_tool_arguments\"" in it.text })
    }

    @Test
    fun toolRoundLimitStopsBeforeDispatchingNextRound() = runTest {
        val first = RecognitionToolCall("c1", "get_line_hint", "{}")
        val second = RecognitionToolCall("c2", "get_line_hint", "{}")
        val transport = ScriptedTransport(
            listOf(
                { RecognitionModelResponse(toolCalls = listOf(first), rawResponse = "raw-1") },
                {
                    RecognitionModelResponse(
                        text = validLineJson(),
                        toolCalls = listOf(second),
                        rawResponse = "raw-2",
                    )
                },
            ),
        )
        val spy = CountedToolset(ProgramRecognitionTools(crop, inherited))
        val agent = AgentSystemRecognizer(
            transport = transport,
            promptFactory = promptFactory,
            config = IdentifyConfig(maxToolRounds = 1),
            toolsetFactory = { spy },
        )
        val error = assertFailsWith<IdentifyException> { agent.recognizeSystemWithTrace(baseRequest()) }

        assertEquals(IdentifyFailureKind.TOOL_ROUND_LIMIT, error.kind)
        assertEquals(2, error.trace.calls.size)
        assertEquals(1, error.trace.toolRoundsUsed)
        assertEquals(1, error.trace.tools.size)
        assertEquals(listOf("get_line_hint"), spy.executed)
        assertTrue(!error.trace.accepted)
        assertEquals("tool_round_limit", error.trace.calls.last().error)
    }

    @Test
    fun callBudgetIsEnforcedBeforeAnotherRetry() = runTest {
        val transport = ScriptedTransport(
            listOf(
                { finalResponse(text = "not json", raw = "raw-1") },
                { finalResponse() },
            ),
        )
        val agent = AgentSystemRecognizer(
            transport,
            promptFactory,
            IdentifyConfig(maxModelCallsPerLine = 1, maxParseRetries = 1),
        )
        val error = assertFailsWith<IdentifyException> { agent.recognizeSystemWithTrace(baseRequest()) }
        assertEquals(IdentifyFailureKind.CALL_BUDGET_EXHAUSTED, error.kind)
        assertEquals(1, transport.requests.size)
        assertEquals(1, error.trace.calls.size)
        assertEquals(1, error.trace.parseFailures)
    }

    @Test
    fun schemaValidResultForDifferentSystemIsRejected() = runTest {
        val transport = ScriptedTransport(
            listOf({ finalResponse(text = validLineJson(returnedSystemId = "p001-s02"), raw = "raw-wrong-line") }),
        )
        val agent = AgentSystemRecognizer(
            transport,
            promptFactory,
            IdentifyConfig(maxParseRetries = 0, maxModelCallsPerLine = 3),
        )
        val error = assertFailsWith<IdentifyException> { agent.recognizeSystemWithTrace(baseRequest()) }
        assertEquals(IdentifyFailureKind.INVALID_LINE_RESULT, error.kind)
        assertEquals(1, error.trace.calls.size)
        assertEquals(1, error.trace.parseFailures)
        assertTrue(!error.trace.accepted)
        assertTrue("p001-s02" in error.message)
    }

    @Test
    fun transportFailureIsWrappedWithoutLeakingExceptionTextIntoTrace() = runTest {
        val transport = RecognitionModelTransport { error("secret-token-should-not-appear") }
        val agent = AgentSystemRecognizer(transport, promptFactory, IdentifyConfig())
        val error = assertFailsWith<IdentifyException> { agent.recognizeSystemWithTrace(baseRequest()) }
        assertEquals(IdentifyFailureKind.TRANSPORT_ERROR, error.kind)
        assertEquals(1, error.trace.calls.size)
        assertNull(error.trace.calls.single().rawResponseSha256)
        assertEquals("IllegalStateException", error.trace.calls.single().error)
        assertTrue("secret-token" !in error.message)
        assertTrue(error.trace.calls.none { it.error?.contains("secret-token") == true })
        assertNotNull(error.cause)
    }

    private fun regexSha(toolText: String): String {
        val marker = "\"crop_sha256\":\""
        val start = toolText.indexOf(marker)
        check(start >= 0) { "missing crop_sha256 in $toolText" }
        val from = start + marker.length
        val end = toolText.indexOf('"', from)
        check(end > from)
        return toolText.substring(from, end)
    }
}
