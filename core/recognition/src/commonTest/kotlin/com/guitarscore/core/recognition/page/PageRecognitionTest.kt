package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.FingerRightObservation
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.LineObservation
import com.guitarscore.core.recognition.contracts.OctaveShiftObservation
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionHairpin
import com.guitarscore.core.recognition.contracts.RecognitionTechniqueText
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.RecognitionTempo
import com.guitarscore.core.recognition.contracts.StageTiming
import com.guitarscore.core.recognition.contracts.StemObservation
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.TupletGroupObservation
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.contracts.ViolationEvidence
import com.guitarscore.core.recognition.contracts.VoltaObservation
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageRecognitionTest {
    private val sourceHash = "a".repeat(64)
    private val crop1 = "b".repeat(64)
    private val crop2 = "c".repeat(64)
    private val h1 = "1".repeat(64)
    private val h2 = "2".repeat(64)
    private val h3 = "3".repeat(64)
    private val h4 = "4".repeat(64)

    private val systemsJson = """
        [
          {"system_id":"p000-s01","order":1,"bbox_in_page":[10,20,1000,200],"crop_ref":"crops/p000-s01.png","crop_sha256":"$crop1","crop_size_px":[990,180],"transform":{"offset_x":10.0,"offset_y":20.0,"scale_x":1.0,"scale_y":1.0,"rotation_deg":0.0,"perspective":null},"line_spacing_px":12.0},
          {"system_id":"p000-s02","order":2,"bbox_in_page":[10,220,1000,400],"crop_ref":"crops/p000-s02.png","crop_sha256":"$crop2","crop_size_px":[990,180],"transform":{"offset_x":10.0,"offset_y":220.0,"scale_x":1.0,"scale_y":1.0,"rotation_deg":0.0,"perspective":null},"line_spacing_px":12.0}
        ]
    """.trimIndent()

    private fun manifestText(
        status: String = "pass",
        noStaff: Boolean = false,
        systems: String = systemsJson,
        pageIndex: Int = 0,
    ): String = """
        {
          "schema_version": "recognition.page_manifest/1.0",
          "page_index": $pageIndex,
          "page_id": "p000",
          "preprocess_version": "v21-s1-0.2",
          "render_dpi": 600.0,
          "source": {"file_hash": "$sourceHash", "width_px": 2480, "height_px": 3508, "dpi": 600.0},
          "systems": $systems,
          "no_staff": $noStaff,
          "quality": {"status": "$status", "checks": []},
          "warnings": [],
          "stage_versions": [],
          "original_preserved": true
        }
    """.trimIndent()

    private val manifest: PageManifest = PageManifestJson.parse(manifestText())

    private fun event(confidence: Double = 0.9, alter: Int = 0): RecognitionEvent = RecognitionEvent(
        id = "n1", kind = "note", step = "C", alter = alter, octave = 4, duration = "1", type = "quarter", dots = 0,
        rest = false, grace = false, voice = "1", staff = 1, onset = "0", tie = null, slur = null, tuplet = null,
        notehead = "normal", fingerLeft = "1", fingerRight = "i", tech = null,
        bbox = BBox(0.1, 0.2, 0.3, 0.4), confidence = confidence,
    )

    private fun line1(confidence: Double = 0.9): LineResult = LineResult(
        systemId = "p000-s01", cropSha256 = crop1, modelId = "fake-model", modelVersion = null,
        promptVersion = "v21-s2-pitch-1.0.0", clef = Clef("G", 2, -1), key = KeySignature(0, "major"),
        time = TimeSignature(4, 4),
        measures = listOf(RecognitionMeasure(1, "single", null, listOf(event(confidence)), emptyList(), emptyList(), emptyList())),
        uncertainties = emptyList(), schemaVersion = RecognitionSchemaVersions.LINE_RESULT, observations = emptyList(),
    )

    private fun line2(
        confidence: Double = 0.92,
        glyph: String = "sharp",
        observations: List<LineObservation>? = null,
        version: String = RecognitionSchemaVersions.LINE_RESULT_1_1,
    ): LineResult = LineResult(
        systemId = "p000-s02", cropSha256 = crop2, modelId = "fake-model", modelVersion = "vision-1",
        promptVersion = "v21-s2-pitch-1.0.0", clef = Clef("G", 2, -1), key = KeySignature(0, "major"),
        time = TimeSignature(4, 4),
        measures = listOf(RecognitionMeasure(1, "single", null, listOf(event(confidence, alter = 1)), emptyList(), emptyList(), emptyList())),
        uncertainties = listOf(Uncertainty("u1", 1, "n1", BBox(0.1, 0.2, 0.3, 0.4), "low contrast", "model_reported")),
        schemaVersion = version,
        observations = observations ?: listOf(AccidentalObservation("obs-1", BBox(0.05, 0.2, 0.09, 0.4), 0.87, listOf("n1"), glyph)),
    )

    private fun call(
        attempt: String = "c1",
        system: String = "p000-s01",
        crop: String = crop1,
        cost: Double? = 0.01,
        latency: Long = 10,
        tokenIn: Int = 12,
        tokenOut: Int = 3,
        stage: String = "s2_initial",
    ): EvidenceCall = EvidenceCall(
        attemptId = attempt, stage = stage, systemId = system, cropSha256 = crop,
        modelId = "fake-model", modelVersion = null, promptVersion = "p1", promptHash = h1,
        reasoningEffort = "off", paramsHash = h2, cacheKey = h3, cacheHit = false,
        startedAt = "2026-12-22T10:00:00Z", latencyMs = latency, tokenIn = tokenIn, tokenOut = tokenOut,
        costUsd = cost, rawResponseSha256 = h4, stopReason = "end_turn", error = null,
    )

    private fun violation(id: String = "v1", system: String = "p000-s01", pageIndex: Int = 0): Violation = Violation(
        id = id, code = "R-04", severity = "error", pageIndex = pageIndex, systemId = system, measure = 1,
        bboxInPage = null, message = "accidental mismatch",
        evidence = ViolationEvidence(expected = "sharp", actual = "natural", details = null),
    )

    private fun correction(
        id: String = "corr-1",
        before: Any? = linkedMapOf("z" to 1, "a" to linkedMapOf("y" to 2, "x" to 1)),
        after: Any? = linkedMapOf("a" to 1, "z" to 0),
    ): CorrectionRecord = CorrectionRecord(
        correctionId = id, round = 1, trigger = "rule_violation", eventId = "n1", measure = 1, bboxInPage = null,
        before = before, after = after, reason = "fix alter", evidenceCropSha256 = null, modelId = "fake-model",
        reasoningEffort = "high", appliedAt = "2026-12-22T10:00:01Z", revalidationPassed = true,
    )

    private fun pending(id: String = "pending-1"): PendingItem =
        PendingItem(id, "uncertain", null, null, "needs human", null)

    private fun outcome1(cost: Double? = 0.01, calls: List<EvidenceCall>? = null): PageLineOutcome = PageLineOutcome(
        line1(), calls ?: listOf(call(cost = cost)), listOf(violation()), listOf(correction()), listOf(pending()),
    )

    private fun outcome2(cost: Double? = 0.02, calls: List<EvidenceCall>? = null, line: LineResult = line2()): PageLineOutcome = PageLineOutcome(
        line, calls ?: listOf(call("c2", "p000-s02", crop2, cost, latency = 15, tokenIn = 20, tokenOut = 4)),
        listOf(violation("v2", "p000-s02")), emptyList(), emptyList(),
    )

    private fun request(
        outcomes: List<PageLineOutcome> = listOf(outcome1(), outcome2()),
        wallMs: Long = 1250,
        stageTimings: List<StageTiming> = listOf(StageTiming("s2", 120), StageTiming("s3", 30)),
        cachePolicy: String = "recognition-cache/1",
        text: String = manifestText(),
        typed: PageManifest = manifest,
    ): PageFinalizationRequest = PageFinalizationRequest(typed, text, outcomes, cachePolicy, wallMs, stageTimings)

    private fun accepted(req: PageFinalizationRequest = request()): PageFinalizationOutcome.Accepted =
        assertIs<PageFinalizationOutcome.Accepted>(RecognitionPageFinalizer.finalize(req))

    private fun rejected(req: PageFinalizationRequest): PageFinalizationOutcome.Rejected =
        assertIs<PageFinalizationOutcome.Rejected>(RecognitionPageFinalizer.finalize(req))

    private fun sha(text: String): String = Sha256.hex(text.encodeToByteArray())

    @Test fun mixedLineVersionsFinalizeIntoCanonicalResultAndUniqueEvidence() {
        val a = accepted()
        assertEquals(RecognitionSchemaVersions.LINE_RESULT, a.result.lines[0].schemaVersion)
        assertEquals(RecognitionSchemaVersions.LINE_RESULT_1_1, a.result.lines[1].schemaVersion)
        assertEquals(emptyList(), a.result.lines[0].observations)
        assertEquals("obs-1", a.result.lines[1].observations.single().id)
        assertEquals(1, a.result.lines[1].uncertainties.size)
        assertEquals(manifest.pageIndex, a.result.pageIndex)
        assertEquals(manifest.pageId, a.result.pageId)
        assertEquals(sourceHash, a.result.sourceHash)
        assertEquals(manifest.preprocessVersion, a.result.preprocessVersion)
        assertEquals(sha(manifestText()), a.result.manifestSha256)
        assertEquals(2, a.result.lines.size)

        val e = a.evidence
        assertEquals(listOf("c1", "c2"), e.calls.map { it.attemptId })
        assertEquals(listOf("v1", "v2"), e.violations.map { it.id })
        assertEquals(listOf("corr-1"), e.corrections.map { it.correctionId })
        assertEquals(listOf("pending-1"), e.pendingList.map { it.id })
        assertEquals(1250L, e.totals.wallMs)
        assertEquals(2, e.totals.calls)
        assertEquals(32, e.totals.tokenIn)
        assertEquals(7, e.totals.tokenOut)
        assertEquals(0.03, e.totals.costUsd!!, 1e-12)
        assertEquals(sha(a.resultJson), e.resultJsonSha256)
        assertEquals("recognition-cache/1", e.cachePolicyVersion)
        assertEquals(RecognitionPageVersions.PAGE_RESULT, a.result.schemaVersion)
        assertEquals(RecognitionSchemaVersions.EVIDENCE, e.schemaVersion)
        assertEquals(RecognitionPageEvidenceJson.encode(e), a.evidenceJson)
        assertEquals(RecognitionPageResultJson.encode(a.result), a.resultJson)
        assertFalse(a.resultJson.contains('\n'))
        assertFalse(a.resultJson.contains('\r'))
        assertFalse(a.resultJson.startsWith("\uFEFF"))
        assertEquals(a.result, RecognitionPageResultJson.decodeCanonical(a.resultJson))
        assertEquals(e, RecognitionPageEvidenceJson.decodeCanonical(a.evidenceJson))
        assertEquals(listOf(StageTiming("s2", 120), StageTiming("s3", 30)), e.stageTimings)
        // 金字节哈希（v1 合成夹具，JVM 实跑固定；换字段/空白/顺序都会变）。
        assertEquals("bf31ab2a05dc15681c80758e662a5728fb904580da45e683b68e1c8b23b01c14", sha(a.resultJson))
        assertEquals("14d37a3001cedac5f0b74e9a812866a34d7565f36f86d6794932941033cc9021", sha(a.evidenceJson))
        assertEquals(2229, a.resultJson.encodeToByteArray().size)
        assertEquals(2939, a.evidenceJson.encodeToByteArray().size)
    }

    @Test fun unknownCostIsNullAndZeroCostAndZeroCallsAreKnownZero() {
        assertNull(accepted(request(outcomes = listOf(outcome1(cost = null), outcome2(cost = 0.0)))).evidence.totals.costUsd)
        val bothUnknown = accepted(request(outcomes = listOf(outcome1(cost = null), outcome2(cost = null)))).evidence.totals.costUsd
        assertNull(bothUnknown)
        val bothZero = accepted(request(outcomes = listOf(outcome1(cost = 0.0), outcome2(cost = 0.0)))).evidence.totals.costUsd
        assertEquals(0.0, bothZero!!, 0.0)
        val noCalls = accepted(request(outcomes = listOf(outcome1(calls = emptyList()), outcome2(calls = emptyList()))))
        assertEquals(0, noCalls.evidence.totals.calls)
        assertEquals(0, noCalls.evidence.totals.tokenIn)
        assertEquals(0, noCalls.evidence.totals.tokenOut)
        assertEquals(0.0, noCalls.evidence.totals.costUsd!!, 0.0)
    }

    @Test fun explicitPageClockAndStageTimingsAreCopiedNotDerived() {
        val withStages = accepted(request(wallMs = 777, stageTimings = listOf(StageTiming("network", 44), StageTiming("parse", 6))))
        assertEquals(25L, withStages.evidence.calls.sumOf { it.latencyMs })
        assertEquals(777L, withStages.evidence.totals.wallMs)
        assertEquals(listOf(StageTiming("network", 44), StageTiming("parse", 6)), withStages.evidence.stageTimings)
        val noStages = accepted(request(wallMs = 0, stageTimings = emptyList()))
        assertEquals(0L, noStages.evidence.totals.wallMs)
        assertEquals(emptyList(), noStages.evidence.stageTimings)
    }

    @Test fun invalidClockCacheOrStageTimingsReject() {
        assertEquals("invalid_wall_ms", rejected(request(wallMs = -1)).code)
        assertEquals("invalid_cache_policy", rejected(request(cachePolicy = " ")).code)
        assertEquals("invalid_stage_timing", rejected(request(stageTimings = listOf(StageTiming("unknown", 1)))).code)
        assertEquals("invalid_stage_timing", rejected(request(stageTimings = listOf(StageTiming("s2", -1)))).code)
    }

    @Test fun missingExtraOrReorderedOutcomesReject() {
        assertEquals("outcomes_coverage_mismatch", rejected(request(outcomes = listOf(outcome1()))).code)
        val reordered = rejected(request(outcomes = listOf(outcome2(), outcome1())))
        assertEquals("line_system_mismatch", reordered.code)
        val extra = rejected(request(outcomes = listOf(outcome1(), outcome2(), outcome2())))
        assertEquals("outcomes_coverage_mismatch", extra.code)
    }

    @Test fun wrongCropAndInvalidLinesReject() {
        val wrongCrop = outcome2(line = line2().copy(cropSha256 = "d".repeat(64)))
        assertEquals("line_crop_mismatch", rejected(request(outcomes = listOf(outcome1(), wrongCrop))).code)
        val badConfidence = outcome2(line = line2(confidence = 1.5))
        assertEquals("invalid_line_result", rejected(request(outcomes = listOf(outcome1(), badConfidence))).code)
        val illegal10 = outcome2(line = line2(version = RecognitionSchemaVersions.LINE_RESULT))
        assertTrue(illegal10.line.observations.isNotEmpty())
        assertEquals("invalid_line_result", rejected(request(outcomes = listOf(outcome1(), illegal10))).code)
        val wrongVersion = outcome2(line = line2().copy(schemaVersion = "recognition.line_result/9.9"))
        assertEquals("invalid_line_result", rejected(request(outcomes = listOf(outcome1(), wrongVersion))).code)
    }

    @Test fun emptySkippedAndNonPassPageOutcomesAreExplicit() {
        val skippedText = manifestText(status = "skipped", noStaff = true, systems = "[]")
        val skippedReq = request(
            outcomes = emptyList(), text = skippedText, typed = PageManifestJson.parse(skippedText),
        )
        val skipped = assertIs<PageFinalizationOutcome.Skipped>(RecognitionPageFinalizer.finalize(skippedReq))
        assertEquals("no_staff_page", skipped.reason)
        assertEquals(0, skipped.pageIndex)

        val passEmptyText = manifestText(systems = "[]")
        assertEquals("empty_page", rejected(request(outcomes = emptyList(), text = passEmptyText, typed = PageManifestJson.parse(passEmptyText))).code)
        val rejectedEmptyText = manifestText(status = "reject", systems = "[]")
        assertEquals("empty_page", rejected(request(outcomes = emptyList(), text = rejectedEmptyText, typed = PageManifestJson.parse(rejectedEmptyText))).code)
        val rejectText = manifestText(status = "reject")
        assertEquals("page_not_pass", rejected(request(outcomes = emptyList(), text = rejectText, typed = PageManifestJson.parse(rejectText))).code)
        val conflictText = manifestText(noStaff = true)
        assertEquals("invalid_manifest_state", rejected(request(outcomes = emptyList(), text = conflictText, typed = PageManifestJson.parse(conflictText))).code)
    }

    @Test fun manifestMismatchOrInvalidJsonRejects() {
        assertEquals("manifest_mismatch", rejected(request(text = manifestText(pageIndex = 1))).code)
        assertEquals("invalid_manifest", rejected(request(text = "{not json")).code)
        val badSchema = manifestText().replace("recognition.page_manifest/1.0", "recognition.page_manifest/9.9")
        assertEquals("invalid_manifest", rejected(request(text = badSchema)).code)
    }

    @Test fun duplicateIdsAcrossLinesRejectWithoutDedup() {
        val dupCall = outcome2(calls = listOf(call("c1", "p000-s02", crop2)))
        assertEquals("duplicate_id", rejected(request(outcomes = listOf(outcome1(), dupCall))).code)
        val dupViolation = outcome2(line = line2()).copy(violations = listOf(violation("v1", "p000-s02")))
        assertEquals("duplicate_id", rejected(request(outcomes = listOf(outcome1(), dupViolation))).code)
        val dupCorrection = outcome2().copy(corrections = listOf(correction("corr-1")))
        assertEquals("duplicate_id", rejected(request(outcomes = listOf(outcome1(), dupCorrection))).code)
        val dupPending = outcome2().copy(pendingList = listOf(pending("pending-1")))
        assertEquals("duplicate_id", rejected(request(outcomes = listOf(outcome1(), dupPending))).code)
    }

    @Test fun evidenceScopePageSystemAndScalarViolationAreValidated() {
        val badPageViolation = violation("v2", "p000-s02", pageIndex = 1)
        val badPage = outcome2().copy(violations = listOf(badPageViolation))
        assertEquals("invalid_evidence", rejected(request(outcomes = listOf(outcome1(), badPage))).code)
        val badSystemCall = outcome2(calls = listOf(call("c2", "p000-s09", crop2)))
        assertEquals("evidence_system_mismatch", rejected(request(outcomes = listOf(outcome1(), badSystemCall))).code)
        val badSystemViolation = outcome2().copy(violations = listOf(violation("v2", "p000-s09")))
        assertEquals("evidence_system_mismatch", rejected(request(outcomes = listOf(outcome1(), badSystemViolation))).code)
        val badDetails = outcome2().copy(violations = listOf(violation("v2", "p000-s02").let {
            it.copy(evidence = it.evidence.copy(details = null, expected = mapOf("a" to 1)))
        }))
        assertEquals("invalid_evidence", rejected(request(outcomes = listOf(outcome1(), badDetails))).code)
        val nonFinite = outcome2().copy(calls = listOf(call("c2", "p000-s02", crop2, cost = Double.NaN)))
        assertEquals("invalid_totals", rejected(request(outcomes = listOf(outcome1(), nonFinite))).code)
    }

    @Test fun canonicalResultBytesAreStableStrictAndSensitive() {
        val a = accepted()
        val b = accepted()
        assertEquals(a.resultJson, b.resultJson)
        assertEquals(sha(a.resultJson), sha(b.resultJson))
        val nonCanonicalWhitespace = a.resultJson.replaceFirst(":", ": ")
        assertEquals(a.result, RecognitionPageResultJson.decode(nonCanonicalWhitespace))
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decodeCanonical(nonCanonicalWhitespace) }
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decodeCanonical(" " + a.resultJson) }
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decodeCanonical(a.resultJson + "\n") }
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decodeCanonical("\uFEFF" + a.resultJson) }
        val numericSpelling = a.resultJson.replaceFirst("\"confidence\":0.9", "\"confidence\":0.90")
        assertNotEquals(a.resultJson, numericSpelling)
        assertEquals(a.result, RecognitionPageResultJson.decode(numericSpelling))
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decodeCanonical(numericSpelling) }
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decode("{}") }
        assertFailsWith<PageContractException> { RecognitionPageResultJson.decode("[]") }

        val changedField = accepted(request(outcomes = listOf(outcome1(), outcome2(line = line2(confidence = 0.93)))))
        assertNotEquals(a.resultJson, changedField.resultJson)
        assertNotEquals(sha(a.resultJson), sha(changedField.resultJson))
        val changedObservation = accepted(request(outcomes = listOf(outcome1(), outcome2(line = line2(glyph = "flat")))))
        assertNotEquals(a.resultJson, changedObservation.resultJson)
        val reversedEnvelope = RecognitionPageResultJson.encode(a.result.copy(lines = a.result.lines.reversed()))
        assertNotEquals(a.resultJson, reversedEnvelope)
        assertNotEquals(sha(a.resultJson), sha(reversedEnvelope))
    }

    @Test fun canonicalResultCarriesOptionalGraceSlash() {
        val a = accepted()
        val line = a.result.lines.first { it.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1 }
        val measure = line.measures.first()
        val grace = measure.events.first().copy(grace = true, graceSlash = true)
        val withSlash = a.result.copy(
            lines = a.result.lines.map { current ->
                if (current.systemId == line.systemId) {
                    line.copy(measures = listOf(measure.copy(events = listOf(grace))) +
                        line.measures.drop(1))
                } else current
            },
        )
        val json = RecognitionPageResultJson.encode(withSlash)
        assertTrue(json.contains("\"grace\":true,\"grace_slash\":true"))
        assertEquals(withSlash, RecognitionPageResultJson.decodeCanonical(json))

        val withoutSlash = withSlash.copy(
            lines = withSlash.lines.map { current ->
                if (current.systemId == line.systemId) {
                    current.copy(measures = listOf(measure.copy(events = listOf(grace.copy(graceSlash = null)))) +
                        current.measures.drop(1))
                } else current
            },
        )
        val legacyJson = RecognitionPageResultJson.encode(withoutSlash)
        assertFalse(legacyJson.contains("grace_slash"))
        assertEquals(withoutSlash, RecognitionPageResultJson.decodeCanonical(legacyJson))
    }

    @Test fun canonicalResultCarriesOptionalDynamic() {
        val a = accepted()
        val line = a.result.lines.first { it.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1 }
        val measure = line.measures.first()
        val dynamic = measure.events.first().copy(dynamic = "mf")
        val withDynamic = a.result.copy(
            lines = a.result.lines.map { current ->
                if (current.systemId == line.systemId) {
                    line.copy(measures = listOf(measure.copy(events = listOf(dynamic))) +
                        line.measures.drop(1))
                } else current
            },
        )
        val json = RecognitionPageResultJson.encode(withDynamic)
        assertTrue(json.contains("\"dynamic\":\"mf\""))
        assertEquals(withDynamic, RecognitionPageResultJson.decodeCanonical(json))

        val withoutDynamic = withDynamic.copy(
            lines = withDynamic.lines.map { current ->
                if (current.systemId == line.systemId) {
                    current.copy(measures = listOf(measure.copy(events = listOf(dynamic.copy(dynamic = null)))) +
                        current.measures.drop(1))
                } else current
            },
        )
        val legacyJson = RecognitionPageResultJson.encode(withoutDynamic)
        assertFalse(legacyJson.contains("\"dynamic\":"))
        assertEquals(withoutDynamic, RecognitionPageResultJson.decodeCanonical(legacyJson))
    }

    @Test fun canonicalResultCarriesOptionalArticulations() {
        val a = accepted()
        val line = a.result.lines.first { it.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1 }
        val measure = line.measures.first()
        val tenuto = measure.events.first().copy(articulations = listOf("tenuto"))
        val withTenuto = a.result.copy(
            lines = a.result.lines.map { current ->
                if (current.systemId == line.systemId) {
                    line.copy(measures = listOf(measure.copy(events = listOf(tenuto))) +
                        line.measures.drop(1))
                } else current
            },
        )
        val json = RecognitionPageResultJson.encode(withTenuto)
        assertTrue(json.contains("\"articulations\":[\"tenuto\"]"))
        assertEquals(withTenuto, RecognitionPageResultJson.decodeCanonical(json))

        val without = withTenuto.copy(
            lines = withTenuto.lines.map { current ->
                if (current.systemId == line.systemId) {
                    current.copy(measures = listOf(measure.copy(events = listOf(tenuto.copy(articulations = null)))) +
                        current.measures.drop(1))
                } else current
            },
        )
        val legacyJson = RecognitionPageResultJson.encode(without)
        assertFalse(legacyJson.contains("\"articulations\":"))
        assertEquals(without, RecognitionPageResultJson.decodeCanonical(legacyJson))
    }

    @Test fun canonicalResultCarriesOptionalTempo() {
        val a = accepted()
        val line = a.result.lines.first { it.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1 }
        val measure = line.measures.first()
        val tempo = RecognitionTempo(
            "tempo-001", 60.0, "quarter", "Moderate", BBox(0.05, 0.0, 0.4, 0.05), 0.95,
        )
        val withTempo = a.result.copy(
            lines = a.result.lines.map { current ->
                if (current.systemId == line.systemId) {
                    line.copy(measures = listOf(measure.copy(tempo = tempo)) + line.measures.drop(1))
                } else current
            },
        )
        val json = RecognitionPageResultJson.encode(withTempo)
        assertTrue(json.contains("\"tempo\":{"), json)
        assertTrue(json.contains("\"beat_unit\":\"quarter\""), json)
        assertTrue(json.contains("\"qualifier\":\"Moderate\""), json)
        assertEquals(withTempo, RecognitionPageResultJson.decodeCanonical(json))

        val without = withTempo.copy(
            lines = withTempo.lines.map { current ->
                if (current.systemId == line.systemId) {
                    current.copy(measures = listOf(measure.copy(tempo = null)) + current.measures.drop(1))
                } else current
            },
        )
        val legacyJson = RecognitionPageResultJson.encode(without)
        assertFalse(legacyJson.contains("\"tempo\":"), "old payloads without tempo stay byte-identical")
        assertEquals(without, RecognitionPageResultJson.decodeCanonical(legacyJson))
    }

    @Test fun canonicalResultCarriesOptionalHairpins() {
        val a = accepted()
        val line = a.result.lines.first { it.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1 }
        val hairpin = RecognitionHairpin(
            "hairpin-001", "crescendo", 0, 0, 0.1, 0.4, BBox(0.1, 0.9, 0.4, 1.0), 0.8,
        )
        val withHairpin = a.result.copy(
            lines = a.result.lines.map { current ->
                if (current.systemId == line.systemId) line.copy(hairpins = listOf(hairpin)) else current
            },
        )
        val json = RecognitionPageResultJson.encode(withHairpin)
        assertTrue(json.contains("\"hairpins\":[{\"id\":\"hairpin-001\",\"kind\":\"crescendo\""), json)
        assertEquals(withHairpin, RecognitionPageResultJson.decodeCanonical(json))

        val without = withHairpin.copy(
            lines = withHairpin.lines.map { current ->
                if (current.systemId == line.systemId) current.copy(hairpins = emptyList()) else current
            },
        )
        val legacyJson = RecognitionPageResultJson.encode(without)
        assertFalse(legacyJson.contains("\"hairpins\":"), "old payloads without hairpins stay byte-identical")
        assertEquals(without, RecognitionPageResultJson.decodeCanonical(legacyJson))
    }

    @Test fun canonicalResultCarriesOptionalTechniqueTexts() {
        val a = accepted()
        val line = a.result.lines.first { it.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1 }
        val mark = RecognitionTechniqueText(
            "technique-001", "P.M.", 0, 0, 0.1, 0.4, BBox(0.1, 0.9, 0.4, 1.0), 0.8,
        )
        val withMark = a.result.copy(
            lines = a.result.lines.map { current ->
                if (current.systemId == line.systemId) line.copy(techniqueTexts = listOf(mark)) else current
            },
        )
        val json = RecognitionPageResultJson.encode(withMark)
        assertTrue(json.contains("\"technique_texts\":[{\"id\":\"technique-001\",\"text\":\"P.M.\""), json)
        assertEquals(withMark, RecognitionPageResultJson.decodeCanonical(json))

        val without = withMark.copy(
            lines = withMark.lines.map { current ->
                if (current.systemId == line.systemId) current.copy(techniqueTexts = emptyList()) else current
            },
        )
        val legacyJson = RecognitionPageResultJson.encode(without)
        assertFalse(legacyJson.contains("\"technique_texts\":"), "old payloads without technique_texts stay byte-identical")
        assertEquals(without, RecognitionPageResultJson.decodeCanonical(legacyJson))
    }

    @Test fun allEightObservationKindsRoundtripThroughCanonicalLineCodec() {
        val b = BBox(0.1, 0.2, 0.3, 0.4)
        val observations = listOf(
            AccidentalObservation("o-acc", BBox(0.05, 0.2, 0.09, 0.4), 0.87, listOf("n1"), "double_flat"),
            StemObservation("o-stem", b, 0.88, listOf("n1"), "down"),
            FingerLeftObservation("o-fl", b, 0.89, listOf("n1"), "4"),
            FingerRightObservation("o-fr", b, 0.90, listOf("n1"), "a"),
            BarreObservation("o-barre", b, 0.91, listOf("n1"), fret = 2, fromString = 1, toStringValue = 6, positionLabel = "II"),
            VoltaObservation("o-volta", b, 0.92, listOf("n1"), endingNumber = 2),
            TupletGroupObservation("o-tuplet", b, 0.93, listOf("n1"), actual = 3, normal = 2),
            OctaveShiftObservation("o-oct", b, 0.94, listOf("n1"), direction = "up", octaves = 1),
        )
        val line = line2(observations = observations)
        val envelope = RecognitionPageResult(
            manifest.pageIndex, manifest.pageId, sourceHash, manifest.preprocessVersion,
            sha(manifestText()), listOf(line),
        )
        val json = RecognitionPageResultJson.encode(envelope)
        val decoded = RecognitionPageResultJson.decodeCanonical(json)
        assertEquals(envelope, decoded)
        assertEquals(8, decoded.lines.single().observations.size)
        assertEquals(listOf("o-acc", "o-stem", "o-fl", "o-fr", "o-barre", "o-volta", "o-tuplet", "o-oct"),
            decoded.lines.single().observations.map { it.id })
    }

    @Test fun canonicalEvidenceSortsPolymorphicMapsAndRoundtrips() {
        val a = accepted()
        val rawA = a.evidence.copy(corrections = listOf(correction(before = linkedMapOf("z" to 1, "a" to linkedMapOf("y" to 2, "x" to 1)))))
        val rawB = a.evidence.copy(corrections = listOf(correction(before = linkedMapOf("a" to linkedMapOf("x" to 1, "y" to 2), "z" to 1))))
        val evidence = RecognitionPageEvidenceJson.normalize(rawA)
        val evidenceReordered = RecognitionPageEvidenceJson.normalize(rawB)
        val json1 = RecognitionPageEvidenceJson.encode(evidence)
        val json2 = RecognitionPageEvidenceJson.encode(evidenceReordered)
        assertEquals(json1, json2)
        assertEquals(evidenceReordered, RecognitionPageEvidenceJson.decodeCanonical(json1))
        assertTrue(json1.contains("\"before\":{\"a\":{\"x\":1,\"y\":2},\"z\":1}"))
        assertFalse(json1.contains('\n'))
        // 旧 D-089 encoder 不在本轮修改；新页层有明确的确定性边界。
        val old1 = com.guitarscore.core.recognition.evidence.RecognitionEvidenceJson.encode(rawA)
        val old2 = com.guitarscore.core.recognition.evidence.RecognitionEvidenceJson.encode(rawB)
        assertNotEquals(old1, old2)
    }

    @Test fun bundleBuilderProducesFourFilesAndVerifierAccepts() {
        val a = accepted()
        val bundle = RecognitionPageEvidenceBundleBuilder.build(manifestText(), a)
        assertEquals(RecognitionPageEvidenceBundle.ORDERED_NAMES, bundle.files.map { it.name })
        assertEquals(4, bundle.files.size)
        for (f in bundle.files) assertEquals(sha(f.content), f.sha256)
        assertEquals(sha(manifestText()), bundle.manifestSha256)
        assertEquals(sha(a.resultJson), bundle.resultJsonSha256)
        assertEquals(sha(a.evidenceJson), bundle.evidenceSha256)
        assertEquals(sha(bundle.files[3].content), bundle.checksumsSha256)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(bundle.bundleSha256))
        assertEquals("eb0ead42199900dec496b94f1f01615faceb894d8dbcfc5166e47c3ac860a004", bundle.bundleSha256)
        assertEquals("bb981207f70541eecb62574037037aa5bfd7aea236fc92444c783525f6505023", bundle.checksumsSha256)
        val verified = assertIs<PageBundleVerificationResult.Verified>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle, bundle.bundleSha256),
        )
        assertEquals(manifest, verified.manifest)
        assertEquals(a.result, verified.result)
        assertEquals(a.evidence, verified.evidence)
        val cf = bundle.files[3].content
        assertTrue(cf.startsWith("{\"schema_version\":\"recognition.page_evidence_bundle/1\",\"files\":["))
        assertTrue(cf.contains("{\"name\":\"manifest.json\",\"bytes\":${manifestText().encodeToByteArray().size},\"sha256\":\"${bundle.manifestSha256}\"}"))
        assertFalse(cf.contains('\n'))
        println("PAGE_BUNDLE_ROOT=${bundle.bundleSha256} CHECKSUMS_SHA=${bundle.checksumsSha256}")
    }

    private fun reseal(filesIn: List<PageBundleFile>): RecognitionPageEvidenceBundle {
        require(filesIn.size == 3)
        val payloads = filesIn.map { PageBundleFile(it.name, it.content, sha(it.content)) }
        val checksumsText = RecognitionPageEvidenceBundleBuilder.encodeChecksums(payloads)
        val all = payloads + PageBundleFile("checksums.json", checksumsText, sha(checksumsText))
        val root = RecognitionPageEvidenceBundleBuilder.computeBundleRoot(all)
        return RecognitionPageEvidenceBundle(
            RecognitionPageEvidenceBundleBuilder.VERSION, all, payloads[0].sha256, payloads[1].sha256,
            payloads[2].sha256, all[3].sha256, root,
        )
    }

    @Test fun verifierRejectsWrongRootTamperingAndMalformedFileSet() {
        val bundle = RecognitionPageEvidenceBundleBuilder.build(manifestText(), accepted())
        val wrongRoot = assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle, "0".repeat(64)),
        )
        assertEquals("bundle_root_mismatch", wrongRoot.code)
        assertEquals("invalid_expected_root", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle, "xyz"),
        ).code)
        val changed = bundle.files.map { if (it.name == "result.json") it.copy(content = it.content.replaceFirst("0.9", "0.8")) else it }
        val changedBundle = bundle.copy(files = changed)
        assertEquals("file_hash_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(changedBundle, bundle.bundleSha256),
        ).code)
        val rehashed = changed.map { PageBundleFile(it.name, it.content, sha(it.content)) }
        assertEquals("bundle_root_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle.copy(files = rehashed), bundle.bundleSha256),
        ).code)
        assertEquals("file_set_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle.copy(files = bundle.files.dropLast(1)), bundle.bundleSha256),
        ).code)
        assertEquals("file_set_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle.copy(files = bundle.files.reversed()), bundle.bundleSha256),
        ).code)
        assertEquals("file_set_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(bundle.copy(files = bundle.files + PageBundleFile("extra.json", "{}", sha("{}"))), bundle.bundleSha256),
        ).code)
        val badVersion = bundle.copy(bundleVersion = "recognition.page_evidence_bundle/9")
        assertEquals("bundle_version_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(badVersion, bundle.bundleSha256),
        ).code)
    }

    @Test fun verifierIndependentlyRejectsConsistentlyResealedInvalidPayloads() {
        val a = accepted()
        val base = RecognitionPageEvidenceBundleBuilder.build(manifestText(), a)
        val basePayloads = base.files.take(3)

        val opaque = reseal(listOf(basePayloads[0], PageBundleFile("result.json", "{}", ""), basePayloads[2]))
        assertEquals("page_result_invalid", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(opaque, opaque.bundleSha256),
        ).code)

        val spaced = basePayloads[1].content.replaceFirst(":", ": ")
        val nonCanonical = reseal(listOf(basePayloads[0], PageBundleFile("result.json", spaced, ""), basePayloads[2]))
        assertEquals("page_result_invalid", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(nonCanonical, nonCanonical.bundleSha256),
        ).code)

        val wrongManifestHash = RecognitionPageResultJson.encode(a.result.copy(manifestSha256 = "0".repeat(64)))
        val mismatched = reseal(listOf(basePayloads[0], PageBundleFile("result.json", wrongManifestHash, ""), basePayloads[2]))
        assertEquals("manifest_hash_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(mismatched, mismatched.bundleSha256),
        ).code)

        val wrongTotalsEvidence = a.evidence.copy(totals = a.evidence.totals.copy(calls = a.evidence.totals.calls + 1))
        val wrongTotalsJson = RecognitionPageEvidenceJson.encode(wrongTotalsEvidence)
        val wrongTotals = reseal(listOf(basePayloads[0], basePayloads[1], PageBundleFile("evidence.json", wrongTotalsJson, "")))
        assertEquals("totals_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(wrongTotals, wrongTotals.bundleSha256),
        ).code)

        val unknownCostEvidence = a.evidence.copy(totals = a.evidence.totals.copy(costUsd = 0.0))
        val unknownCostJson = RecognitionPageEvidenceJson.encode(unknownCostEvidence)
        val badCost = reseal(listOf(basePayloads[0], basePayloads[1], PageBundleFile("evidence.json", unknownCostJson, "")))
        assertEquals("totals_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(badCost, badCost.bundleSha256),
        ).code)

        val crossPageEvidence = RecognitionPageEvidenceJson.encode(a.evidence.copy(pageId = "p009"))
        val crossPage = reseal(listOf(basePayloads[0], basePayloads[1], PageBundleFile("evidence.json", crossPageEvidence, "")))
        assertEquals("evidence_identity_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(crossPage, crossPage.bundleSha256),
        ).code)

        val nullResultHash = RecognitionPageEvidenceJson.encode(a.evidence.copy(resultJsonSha256 = null))
        val nullHash = reseal(listOf(basePayloads[0], basePayloads[1], PageBundleFile("evidence.json", nullResultHash, "")))
        assertEquals("result_hash_mismatch", assertIs<PageBundleVerificationResult.Rejected>(
            RecognitionPageEvidenceBundleVerifier.verify(nullHash, nullHash.bundleSha256),
        ).code)
    }
}
