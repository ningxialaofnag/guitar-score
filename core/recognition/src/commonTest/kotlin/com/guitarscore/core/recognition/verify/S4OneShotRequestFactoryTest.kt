package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.identify.MessageRole
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson
import com.guitarscore.core.recognition.page.PageLineCanonicalJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.validate.R04Subcase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class S4OneShotRequestFactoryTest {
    private val systemId = "p000-s01"
    private val pixels = GrayPage(25, 13, ByteArray(325) { ((it * 19 + 7) % 251).toByte() })
    private val png = GrayPng.encode(pixels)
    private val bbox = BBox(1.0, 2.0, 3.0, 4.0)

    private fun event(id: String = "n1") = RecognitionEvent(
        id = id, kind = "note", step = "E", alter = 0, octave = 4,
        duration = "1", type = "quarter", dots = 0, rest = false, grace = false,
        voice = "1", staff = 1, onset = "0", tie = null, slur = null, tuplet = null,
        notehead = null, fingerLeft = null, fingerRight = null, tech = null,
        bbox = bbox, confidence = 0.9,
    )

    private fun line(): LineResult = LineResult(
        systemId = systemId,
        cropSha256 = "b".repeat(64),
        modelId = "s2-test",
        modelVersion = null,
        promptVersion = "s2-test",
        clef = Clef("G", 2, 0),
        key = KeySignature(0, "major"),
        time = TimeSignature(4, 4),
        measures = listOf(
            RecognitionMeasure(
                number = 5, barlineEnd = "single", attributes = null,
                events = listOf(event()), texts = emptyList(),
                unknownSymbols = emptyList(), warnings = emptyList(),
            ),
        ),
        uncertainties = emptyList(),
        observations = listOf(
            AccidentalObservation("o-acc", bbox, 0.9, listOf("n1"), "natural"),
        ),
        schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
    )

    private fun redPoint(): RedPoint = RedPoint(
        id = "rp-1", pageIndex = 0, systemId = systemId, measure = 5, eventId = "n1",
        bboxInPage = bbox,
        triggers = listOf(
            RedPointTrigger(
                source = RedPointSource.S3_VIOLATION, referenceId = "v-1", severity = "error",
                message = "R-01 测试触发", eventId = null, measure = 5, ruleCode = "R-01",
            ),
            RedPointTrigger(
                source = RedPointSource.UNCERTAIN, referenceId = "u-1", severity = "uncertain",
                message = "模型不确定（测试）", eventId = "n1", measure = 5, ruleCode = null,
            ),
        ),
    )

    private fun crop(): EvidenceCrop = EvidenceCrop(
        redPointId = "rp-1", pageIndex = 0, systemId = systemId,
        pixelBox = PixelBox(0, 0, 25, 13), bboxInPage = bbox,
        includedMeasures = listOf(4, 5, 6), pixels = pixels,
        pixelsSha256 = Sha256.hex(pixels.pixels), pngBytes = png,
        pngSha256 = Sha256.hex(png),
    )

    private fun review(): S4ReviewRequest = S4ReviewRequest(
        redPoint = redPoint(), line = line(), crop = crop(), round = 1,
        stage = S4ReviewStage.REVIEWER, preprocessVersion = "v21-s1-0.2",
        model = ModelProfile(
            modelId = "review-model", modelVersion = "v1", promptVersion = "old",
            promptHash = "a".repeat(64), reasoningEffort = "high", paramsHash = "c".repeat(64),
        ),
        remainingBudgetCalls = 7,
    )

    @Test
    fun preparesOneToolFreeUserMessageWithBoundImageAndCanonicalLine() {
        val review = review()
        val prepared = S4OneShotRequestFactory.prepare(review)
        val request = prepared.request
        val message = request.messages.single()

        assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, prepared.promptVersion)
        assertTrue(request.tools.isEmpty())
        assertEquals(1, request.messages.size)
        assertEquals(MessageRole.USER, message.role)
        assertTrue(message.toolCalls.isEmpty())
        val image = message.images.single()
        assertEquals("image/png", image.mediaType)
        assertTrue(image.bytes.contentEquals(png))
        assertEquals(25, image.width)
        assertEquals(13, image.height)

        assertTrue(request.systemPrompt.contains(S4OneShotProposalParser.RESPONSE_VERSION))
        assertTrue(message.text.contains("\"protocol_version\":\"${S4OneShotRequestFactory.REQUEST_VERSION}\""))
        assertTrue(message.text.contains("\"stage\":\"s4_review\""))
        assertTrue(message.text.contains("\"round\":1"))
        assertTrue(message.text.contains("\"remaining_budget_calls\":7"))
        assertTrue(message.text.contains("\"preprocess_version\":\"v21-s1-0.2\""))
        val canonicalLine = buildString {
            PageLineCanonicalJson.write(this, review.line)
        }
        assertTrue(message.text.contains("\"line\":$canonicalLine"))
        assertTrue(message.text.contains("\"observations\":[{\"id\":\"o-acc\""))
        assertTrue(message.text.contains("\"included_measures\":[4,5,6]"))
        assertTrue(message.text.contains("\"bbox_in_page\":[1,2,3,4]"))
        assertFalse(message.text.contains("manifest"))

        assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, request.model.promptVersion)
        assertEquals(prepared.promptHash, request.model.promptHash)
        assertEquals(S4OneShotRequestConfig().paramsHash, request.model.paramsHash)
        assertEquals("review-model", request.model.modelId)
        assertEquals("high", request.model.reasoningEffort)
        assertEquals(4096, request.maxOutputTokens)
        assertEquals(0.0, request.temperature)
    }

    @Test
    fun userMessageIsExactCanonicalProtocolDataWithoutInventedContext() {
        val text = S4OneShotRequestFactory.prepare(review()).request.messages.single().text
        val root = assertIs<RJson.Obj>(StrictJson.parse(text))
        assertEquals(text, StrictJson.stringify(root), "user 数据块必须是规范 JSON，无前后缀或额外空白")
        assertEquals(
            setOf(
                "protocol_version", "stage", "round", "remaining_budget_calls",
                "preprocess_version", "red_point", "line", "image_width", "image_height",
                "included_measures",
            ),
            root.fields.keys,
            "请求只能携带提案列出的字段，不能传送请求里没有的上下文或模型自报字段",
        )
        assertEquals(RJson.Str(S4OneShotRequestFactory.REQUEST_VERSION), root.fields["protocol_version"])
        assertEquals(RJson.Str("s4_review"), root.fields["stage"])
        assertEquals(RJson.Num(25.0, "25"), root.fields["image_width"])
        assertEquals(RJson.Num(13.0, "13"), root.fields["image_height"])
        val redPoint = assertIs<RJson.Obj>(root.fields["red_point"])
        assertEquals(
            setOf("id", "page_index", "system_id", "measure", "event_id", "bbox_in_page", "triggers"),
            redPoint.fields.keys,
        )
        val trigger = assertIs<RJson.Obj>(assertIs<RJson.Arr>(redPoint.fields["triggers"]).items.first())
        assertEquals(
            setOf("source", "reference_id", "severity", "message", "event_id", "measure", "rule_code"),
            trigger.fields.keys,
            "trigger 只带既有 7 字段，不把详情字符串伪装成结构化子例身份",
        )
        for (absent in listOf("manifest", "context", "carry", "is_final_line", "violations", "attempts", "tools", "model")) {
            assertFalse(absent in root.fields, "请求不应包含未提供字段 $absent")
        }
        assertFalse(text.contains("\"details\""), "请求不含模型看不到的 S3 details")

        val finalReview = S4OneShotRequestFactory.prepare(
            review().copy(stage = S4ReviewStage.FINAL_REVIEW, round = 3),
        ).request.messages.single().text
        val finalRoot = assertIs<RJson.Obj>(StrictJson.parse(finalReview))
        assertEquals(RJson.Str("s4_final"), finalRoot.fields["stage"])
        assertEquals(RJson.Num(3.0, "3"), finalRoot.fields["round"])
    }

    @Test
    fun r04StructuredSubcaseIsSerializedInsideTheSpecificTriggerOnly() {
        val scope = R04Subcase.AccidentalScope(5, "C", 4, "n1", "n2")
        val observation = R04Subcase.AccidentalObservationConflict(5, "o-acc", "n1")
        val original = review()
        val withSubcases = original.copy(
            redPoint = original.redPoint.copy(
                triggers = listOf(
                    RedPointTrigger(
                        source = RedPointSource.S3_VIOLATION, referenceId = "v-1", severity = "error",
                        message = "R-04 作用域子例", eventId = "n2", measure = 5,
                        ruleCode = "R-04", r04Subcase = scope,
                    ),
                    RedPointTrigger(
                        source = RedPointSource.S3_VIOLATION, referenceId = "v-2", severity = "error",
                        message = "R-04 印刷观察子例", eventId = "n1", measure = 5,
                        ruleCode = "R-04", r04Subcase = observation,
                    ),
                ),
            ),
        )
        val text = S4OneShotRequestFactory.prepare(withSubcases).request.messages.single().text
        val root = assertIs<RJson.Obj>(StrictJson.parse(text))
        val redPoint = assertIs<RJson.Obj>(root.fields["red_point"])
        val triggers = assertIs<RJson.Arr>(redPoint.fields["triggers"]).items
        assertEquals(2, triggers.size)
        val first = assertIs<RJson.Obj>(triggers[0])
        val firstSubcase = assertIs<RJson.Obj>(first.fields.getValue("r04_subcase"))
        assertEquals(
            setOf("kind", "measure_number", "step", "octave", "first_event_id", "changed_event_id"),
            firstSubcase.fields.keys,
        )
        assertEquals(RJson.Str("accidental_scope"), firstSubcase.fields["kind"])
        assertEquals(RJson.Str("C"), firstSubcase.fields["step"])
        assertEquals(RJson.Str("n1"), firstSubcase.fields["first_event_id"])
        assertEquals(RJson.Str("n2"), firstSubcase.fields["changed_event_id"])
        val second = assertIs<RJson.Obj>(triggers[1])
        val secondSubcase = assertIs<RJson.Obj>(second.fields.getValue("r04_subcase"))
        assertEquals(
            setOf("kind", "measure_number", "observation_id", "target_event_id"),
            secondSubcase.fields.keys,
        )
        assertEquals(RJson.Str("accidental_observation_conflict"), secondSubcase.fields["kind"])
        assertEquals(RJson.Str("o-acc"), secondSubcase.fields["observation_id"])
        assertEquals(RJson.Str("n1"), secondSubcase.fields["target_event_id"])
    }

    @Test
    fun isDeterministicAndPromptHashChangesWithPerCallReviewData() {
        val review = review()
        val first = S4OneShotRequestFactory.prepare(review)
        val second = S4OneShotRequestFactory.prepare(review)
        assertEquals(first.promptHash, second.promptHash)
        assertEquals(first.request.systemPrompt, second.request.systemPrompt)
        assertEquals(first.request.messages.single().text, second.request.messages.single().text)

        val nextRound = S4OneShotRequestFactory.prepare(review.copy(round = 2))
        assertTrue(nextRound.request.messages.single().text.contains("\"round\":2"))
        assertNotEquals(first.promptHash, nextRound.promptHash, "实际 user 数据变化必须改变逐调用摘要")
        assertEquals(first.request.model.modelId, nextRound.request.model.modelId)
        assertEquals(first.request.model.reasoningEffort, nextRound.request.model.reasoningEffort)

        val lowBudget = S4OneShotRequestFactory.prepare(review.copy(remainingBudgetCalls = 0))
        assertNotEquals(first.promptHash, lowBudget.promptHash)
        assertTrue(lowBudget.request.messages.single().text.contains("\"remaining_budget_calls\":0"))
    }

    @Test
    fun explicitParamsAreValidatedAndBoundIntoEffectiveModelProfile() {
        val config = S4OneShotRequestConfig(maxOutputTokens = 1024, temperature = 0.2)
        assertNotEquals(S4OneShotRequestConfig().paramsHash, config.paramsHash)
        val prepared = S4OneShotRequestFactory.prepare(review(), config)
        assertEquals(1024, prepared.request.maxOutputTokens)
        assertEquals(0.2, prepared.request.temperature)
        assertEquals(config.paramsHash, prepared.request.model.paramsHash)
        assertFailsWith<IllegalArgumentException> { S4OneShotRequestConfig(maxOutputTokens = 0) }
        assertFailsWith<IllegalArgumentException> { S4OneShotRequestConfig(temperature = -0.1) }
        assertFailsWith<IllegalArgumentException> { S4OneShotRequestConfig(temperature = Double.NaN) }
    }

    @Test
    fun rejectsUnboundOrTamperedCropAndInvalidCallFactsBeforeBuildingARequest() {
        val review = review()
        val crop = review.crop
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(crop = crop.copy(pngSha256 = "d".repeat(64))))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(crop = crop.copy(pixelsSha256 = "d".repeat(64))))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(crop = crop.copy(redPointId = "rp-other")))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(crop = crop.copy(pageIndex = 1)))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(line = review.line.copy(systemId = "p000-s02")))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(crop = crop.copy(systemId = "p000-s02")))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(crop = crop.copy(pixels = GrayPage(24, 13, ByteArray(312) { 1 }))))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(redPoint = review.redPoint.copy(id = ""), crop = crop.copy(redPointId = "")))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(redPoint = review.redPoint.copy(pageIndex = -1), crop = crop.copy(pageIndex = -1)))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(round = 0))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(remainingBudgetCalls = -1))
        }
        assertFailsWith<IllegalArgumentException> {
            S4OneShotRequestFactory.prepare(review.copy(preprocessVersion = " "))
        }
    }

    @Test
    fun modelBinderReturnsOnlyTheEffectiveProfileAndUsesTheSameConfiguration() {
        val review = review()
        val config = S4OneShotRequestConfig(maxOutputTokens = 2048, temperature = 0.3)
        val binder = S4OneShotReviewModelBinder(config)
        val profile = binder.bind(review)

        assertEquals(S4OneShotRequestFactory.prepare(review, config).request.model, profile)
        assertEquals(config.paramsHash, profile.paramsHash)
        assertEquals(S4OneShotRequestFactory.PROMPT_VERSION, profile.promptVersion)
        assertEquals(review.model.modelId, profile.modelId)
        assertEquals(review.model.modelVersion, profile.modelVersion)
        assertEquals(review.model.reasoningEffort, profile.reasoningEffort)
        assertNotEquals(review.model.promptHash, profile.promptHash)
        assertEquals(review.model, review.model, "绑定不能原地改写调用方的请求")

        val rebound = review.copy(model = profile)
        assertEquals(profile, binder.bind(rebound), "已绑定的请求再次绑定必须得到同一有效 profile")
        assertEquals(profile, rebound.model)
    }
}
