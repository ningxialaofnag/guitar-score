package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Slur as FrozenSlur
import com.guitarscore.contract.SlurKind
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.page.PageBundleVerificationResult
import com.guitarscore.core.recognition.page.RecognitionPageResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** v67 explicit host supplement tests. Every page/supplement value is synthetic explicit evidence. */
class S5UpstreamSupplementsTest {
    private val hash = "a".repeat(64)
    private val crop = "b".repeat(64)
    private val bbox = BBox(0.1, 0.2, 0.3, 0.4)
    private val guitarVoice = S5Fixtures.guitarVoice
    private val measureAddress = S5UpstreamMeasureAddress(0, 0, 0)

    private fun event(
        id: String = "n1",
        step: String? = "C",
        alter: Int? = 0,
        octave: Int? = 4,
        duration: String? = "1",
        type: String? = "quarter",
        dots: Int = 0,
        onset: String? = "0",
        rest: Boolean = false,
        grace: Boolean = false,
        staff: Int = 1,
        voice: String = "1",
    ) = RecognitionEvent(
        id, if (rest) "rest" else "note", step, alter, octave, duration, type, dots, rest, grace,
        voice, staff, onset, null, null, null, "normal", null, null, null, bbox, 0.9,
    )

    private fun measure(
        number: Int = 1,
        events: List<RecognitionEvent> = listOf(event()),
        texts: List<com.guitarscore.core.recognition.contracts.RecognitionText> = emptyList(),
    ) = RecognitionMeasure(number, "single", null, events, texts, emptyList(), emptyList())

    private fun verifiedPage(
        pageIndex: Int = 0,
        measures: List<RecognitionMeasure> = listOf(measure()),
        pending: List<PendingItem> = emptyList(),
    ): PageBundleVerificationResult.Verified {
        val systemId = "p000-s01"
        val system = ManifestSystem(
            systemId, 1, BBox(0.0, 0.0, 1.0, 1.0), "crops/$systemId.png", crop, listOf(100, 50),
            Transform(0.0, 0.0, 1.0, 1.0, 0.0, null), 12.0,
        )
        val manifest = PageManifest(
            pageIndex, "p000", "v21-s1-0.2", 600.0, SourceInfo(hash, 2480, 3508, 600.0),
            listOf(system), false, PageQuality("pass", emptyList()), emptyList(), emptyList(),
        )
        val line = LineResult(
            systemId, crop, "fixture", null, "fixture", Clef("G", 2, -1), KeySignature(0, "major"),
            TimeSignature(4, 4), measures, emptyList(), RecognitionSchemaVersions.LINE_RESULT_1_1, "line_crop_normalized", emptyList(),
        )
        val result = RecognitionPageResult(pageIndex, "p000", hash, "v21-s1-0.2", "m".repeat(64), listOf(line))
        val evidence = RecognitionEvidence(
            pageIndex, "p000", hash, "v21-s1-0.2", "fixture-cache", emptyList(), emptyList(), emptyList(),
            emptyList(), pending, EvidenceTotals(0, 0, 0, 0, null), null,
        )
        return PageBundleVerificationResult.Verified(manifest, result, evidence)
    }

    private fun ref(id: String) = S5LocalNoteRef(0, 0, id)

    private fun eventSupplement(
        id: String = "n1",
        property: S5EventPropertyEvidence = S5Fixtures.properties(id = id),
        voice: S5VoiceBinding? = guitarVoice,
        accidentalDisplay: S5PrintedFact<AccidentalDisplay>? = S5PrintedFact.VerifiedNone,
    ) = S5UpstreamEventSupplement(voice, accidentalDisplay, property)

    private fun supplements(
        ids: List<String> = listOf("n1"),
        duration: S5QuarterDuration? = S5QuarterDuration(4),
        voices: List<S5VoiceBinding>? = listOf(guitarVoice),
        eventOverrides: Map<String, S5UpstreamEventSupplement> = emptyMap(),
        ties: List<S5TieEvidence>? = emptyList(),
        slurs: List<S5SlurEvidence>? = emptyList(),
        unresolved: S5VerifiedList<S5UnresolvedEvidence>? = S5Fixtures.verified<S5UnresolvedEvidence>(),
    ): S5UpstreamSupplements {
        val events = LinkedHashMap<S5LocalNoteRef, S5UpstreamEventSupplement>()
        ids.forEach { id -> events[ref(id)] = eventOverrides[id] ?: eventSupplement(id) }
        return S5UpstreamSupplements(
            measures = mapOf(measureAddress to S5UpstreamMeasureSupplement(duration, voices)),
            events = events,
            ties = ties,
            slurs = slurs,
            unresolvedItems = unresolved,
        )
    }

    private fun codes(result: S5UpstreamAssemblyResult): Set<String> = result.gaps.map { it.code }.toSet()

    @Test
    fun completeExplicitSupplementsProduceAnInternalCandidateThroughUnchangedGates() {
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(verifiedPage()), supplements())

        assertEquals(emptyList(), result.gaps, result.gaps.joinToString { it.code })
        assertTrue(result.candidate.admitted, result.candidate.rejections.joinToString { "${it.code}@${it.field}" })
        val score = assertNotNull(result.candidate.score)
        assertEquals(1, score.measures.size)
        assertEquals(1, score.measures[0].voices.size)
        assertEquals(guitarVoice.partId, score.measures[0].voices[0].part_id)
        assertEquals("s5:p0:s0:e:n1", score.measures[0].voices[0].events.single().note_id)
        assertEquals(0, score.measures[0].voices[0].events.single().dots)
        assertNull(score.measures[0].voices[0].events.single().accidental_display)
        assertEquals(0, result.candidate.validationIssues.count { it.severity.wire == "error" })
    }

    @Test
    fun printedInstructionTextSurvivesProjectionSupplementsAndAssembly() {
        val text = com.guitarscore.core.recognition.contracts.RecognitionText(
            "expr-001", "instruction", "慢板 倾诉地 较自由", bbox, 0.9,
        )
        val result = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(),
            listOf(verifiedPage(measures = listOf(measure(texts = listOf(text))))),
            supplements(),
        )
        assertEquals(emptyList(), result.gaps, result.gaps.joinToString { it.code })
        assertTrue(result.candidate.admitted, result.candidate.rejections.joinToString { "${it.code}@${it.field}" })
        val score = assertNotNull(result.candidate.score)
        assertEquals(
            listOf(com.guitarscore.contract.ExpressionText(0, 0L, "慢板 倾诉地 较自由")),
            score.expression_texts,
        )
        assertEquals(
            listOf("慢板 倾诉地 较自由"),
            result.mergedEvidence?.expressionTexts?.map { it.text },
        )
        // not leaked into unrelated carriers
        assertTrue(score.tempo_map.isEmpty())
        assertTrue(score.rehearsal_marks.isEmpty())
    }

    @Test
    fun emptySupplementsExposeEveryUnsuppliedRequiredFactAndStillReject() {
        val result = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()), S5UpstreamSupplements(),
        )
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        val c = codes(result)
        for (code in listOf(
            "missing_host_measure_duration", "missing_host_measure_voices", "missing_host_event_voice",
            "missing_host_accidental_display", "missing_host_event_property_field",
            "missing_host_tie_evidence", "missing_host_slur_evidence", "missing_host_unresolved_evidence",
        )) assertTrue(code in c, code)
        assertNotNull(result.mergedEvidence)
    }

    @Test
    fun nullSupplementsCannotConstructEvidenceOrScore() {
        val result = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()), null,
        )
        assertNull(result.mergedEvidence)
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        assertEquals(setOf("missing_host_supplements"), codes(result))
    }

    @Test
    fun structuralProjectionGapIsNotRepairableBySupplements() {
        val result = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage(pageIndex = 1)), supplements(),
        )
        assertNull(result.mergedEvidence)
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        assertTrue("page_order_gap_or_duplicate" in codes(result))
    }

    @Test
    fun hardSourceSemanticsGapIsNotRepairableBySupplements() {
        val bad = verifiedPage(measures = listOf(measure(events = listOf(event(duration = "1/0")))))
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(bad), supplements())
        assertNull(result.mergedEvidence)
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        assertEquals(setOf("invalid_upstream_rational"), codes(result))
    }

    @Test
    fun hostCannotOverrideProjectionDotsAndConflictIsReported() {
        val conflicting = S5Fixtures.properties(id = "n1", dots = S5PrintedFact.Present(1))
        val result = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()),
            supplements(eventOverrides = mapOf("n1" to eventSupplement("n1", conflicting))),
        )
        assertTrue("host_event_property_conflict" in codes(result))
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        // The projected source fact (dots=0) was retained, not overwritten by the host.
        assertEquals(S5PrintedFact.VerifiedNone, result.mergedEvidence?.eventProperties?.single()?.dots)
    }

    @Test
    fun hostPropertyRefMustMatchItsEventAddress() {
        val wrongRef = S5Fixtures.properties(id = "n2")
        val result = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()),
            supplements(eventOverrides = mapOf("n1" to eventSupplement("n1", wrongRef))),
        )
        assertTrue("host_event_property_ref_mismatch" in codes(result))
        assertFalse(result.candidate.admitted)
    }

    @Test
    fun chordGroupFactsFlowIntoPhaseBIdentifiersAndScore() {
        val page = verifiedPage(measures = listOf(measure(events = listOf(
            event("n1", step = "C"), event("n2", step = "E"),
        ))))
        val props1 = S5Fixtures.properties(id = "n1", chordGroup = S5PrintedFact.Present("c1"))
        val props2 = S5Fixtures.properties(id = "n2", chordGroup = S5PrintedFact.Present("c1"))
        val s = supplements(
            ids = listOf("n1", "n2"), duration = S5QuarterDuration(1),
            eventOverrides = mapOf(
                "n1" to eventSupplement("n1", props1),
                "n2" to eventSupplement("n2", props2),
            ),
        )
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), s)
        assertEquals(emptyList(), result.gaps, result.gaps.joinToString { it.code })
        assertTrue(result.candidate.admitted, result.candidate.rejections.joinToString { "${it.code}@${it.field}" })
        assertEquals(listOf("c1", "c1"), result.mergedEvidence?.events?.map { it.localChordId })
        val events = assertNotNull(result.candidate.score).measures[0].voices[0].events
        assertEquals(2, events.size)
        assertEquals(listOf("s5:p0:s0:c:c1", "s5:p0:s0:c:c1"), events.map { it.chord_id })
    }

    @Test
    fun explicitTieEdgeClosesTieGapsAndProducesTieStates() {
        val page = verifiedPage(measures = listOf(measure(events = listOf(
            event("n1", onset = "0"), event("n2", onset = "1"),
        ))))
        val s = supplements(
            ids = listOf("n1", "n2"), duration = S5QuarterDuration(2),
            ties = listOf(S5TieEvidence("t1", ref("n1"), ref("n2"))),
        )
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), s)
        assertEquals(emptyList(), result.gaps, result.gaps.joinToString { it.code })
        assertTrue(result.candidate.admitted, result.candidate.rejections.joinToString { "${it.code}@${it.field}" })
        val events = assertNotNull(result.candidate.score).measures[0].voices[0].events
        assertEquals("t1", events[0].tie?.tie_group_id)
        assertTrue(events[0].tie?.is_tie_start == true)
        assertFalse(events[0].tie?.is_tie_stop == true)
        assertTrue(events[1].tie?.is_tie_stop == true)
        assertFalse(events[1].tie?.is_tie_start == true)
    }

    @Test
    fun explicitSlurMustMatchHostContextAndBeTheSameFrozenObject() {
        val page = verifiedPage(measures = listOf(measure(events = listOf(
            event("n1", step = "C", onset = "0"), event("n2", step = "E", onset = "1"),
        ))))
        val n1 = "s5:p0:s0:e:n1"
        val n2 = "s5:p0:s0:e:n2"
        val slur = FrozenSlur("s1", n1, n2, SlurKind.LEGATO)
        val s = supplements(
            ids = listOf("n1", "n2"), duration = S5QuarterDuration(2),
            slurs = listOf(S5SlurEvidence("s1", ref("n1"), ref("n2"), SlurKind.LEGATO)),
        )
        val ok = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(slurs = S5Fixtures.verified(listOf(slur))), listOf(page), s,
        )
        assertEquals(emptyList(), ok.gaps)
        assertTrue(ok.candidate.admitted, ok.candidate.rejections.joinToString { "${it.code}@${it.field}" })
        val score = assertNotNull(ok.candidate.score)
        assertEquals(listOf(slur), score.slurs)
        assertEquals(listOf("s1"), score.measures[0].voices[0].events[0].slur_ids)
        assertEquals(listOf("s1"), score.measures[0].voices[0].events[1].slur_ids)

        val mismatch = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), s)
        assertFalse(mismatch.candidate.admitted)
        assertNull(mismatch.candidate.score)
    }

    @Test
    fun unresolvedEvidenceFromSourceIsPreservedAndBlocksEvenWhenHostAddsNothing() {
        val pending = PendingItem("p1", "unresolved", 1, bbox, "pending reason", null)
        val page = verifiedPage(pending = listOf(pending))
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), supplements())
        assertEquals(emptyList(), result.gaps, result.gaps.joinToString { it.code })
        assertEquals(
            listOf("p1"),
            result.mergedEvidence?.unresolvedItems?.items?.map { it.evidenceId },
        )
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        assertTrue(result.candidate.rejections.any { it.code == "unresolved_items_present" })
    }

    @Test
    fun emptyUnresolvedAndEmptyPropertyListsRequireExplicitAttestation() {
        val noUnresolvedAttestation = supplements(
            unresolved = S5VerifiedList(emptyList(), null),
        )
        val r1 = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()), noUnresolvedAttestation,
        )
        assertTrue("unproven_empty_host_unresolved" in codes(r1))
        assertFalse(r1.candidate.admitted)

        val noListAttestation = S5Fixtures.properties(
            id = "n1", articulations = S5VerifiedList(emptyList(), null),
        )
        val r2 = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()),
            supplements(eventOverrides = mapOf("n1" to eventSupplement("n1", noListAttestation))),
        )
        assertTrue("unproven_host_empty_list" in codes(r2))
        assertFalse(r2.candidate.admitted)
    }

    @Test
    fun missingTieOrSlurListIsDifferentFromAnExplicitEmptyList() {
        val missingTie = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()), supplements(ties = null),
        )
        assertTrue("missing_host_tie_evidence" in codes(missingTie))
        assertFalse(missingTie.candidate.admitted)

        val missingSlur = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()), supplements(slurs = null),
        )
        assertTrue("missing_host_slur_evidence" in codes(missingSlur))
        assertFalse(missingSlur.candidate.admitted)

        val explicitEmpty = S5UpstreamCandidateEntry.assemble(
            S5Fixtures.context(), listOf(verifiedPage()), supplements(ties = emptyList(), slurs = emptyList()),
        )
        assertTrue(explicitEmpty.candidate.admitted, explicitEmpty.candidate.rejections.joinToString { "${it.code}@${it.field}" })
    }

    @Test
    fun unknownSupplementAddressesAndVoiceOutsideMeasureAreBlocking() {
        val unknownMeasure = supplements().let { base ->
            S5UpstreamSupplements(
                measures = base.measures + (S5UpstreamMeasureAddress(0, 0, 9) to S5UpstreamMeasureSupplement(S5QuarterDuration(1), listOf(guitarVoice))),
                events = base.events, ties = base.ties, slurs = base.slurs, unresolvedItems = base.unresolvedItems,
            )
        }
        val r1 = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(verifiedPage()), unknownMeasure)
        assertTrue("unknown_measure_supplement" in codes(r1))
        assertFalse(r1.candidate.admitted)

        val unknownEvent = S5UpstreamSupplements(
            measures = supplements().measures,
            events = supplements().events + (ref("n9") to eventSupplement("n9")),
            ties = emptyList(), slurs = emptyList(), unresolvedItems = S5Fixtures.verified(),
        )
        val r2 = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(verifiedPage()), unknownEvent)
        assertTrue("unknown_event_supplement" in codes(r2))
        assertFalse(r2.candidate.admitted)

        val voiceOutsideMeasure = supplements(
            eventOverrides = mapOf("n1" to eventSupplement("n1", voice = S5VoiceBinding("guitar", 0, 1))),
        )
        val r3 = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(verifiedPage()), voiceOutsideMeasure)
        assertTrue("host_event_voice_not_in_measure" in codes(r3))
        assertFalse(r3.candidate.admitted)
    }

    @Test
    fun explicitBaseVoiceAndAccidentalEvidenceAreCarriedIntoTheCandidateEvidence() {
        val s = supplements(
            eventOverrides = mapOf(
                "n1" to eventSupplement("n1", voice = S5VoiceBinding("guitar", 0, 2), accidentalDisplay = S5PrintedFact.VerifiedNone),
            ),
            voices = listOf(S5VoiceBinding("guitar", 0, 2)),
        )
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(verifiedPage()), s)
        assertEquals(emptyList(), result.gaps, result.gaps.joinToString { it.code })
        assertTrue(result.candidate.admitted, result.candidate.rejections.joinToString { "${it.code}@${it.field}" })
        assertEquals(2, result.mergedEvidence?.events?.single()?.voice?.voiceIndex)
        assertEquals(S5PrintedFact.VerifiedNone, result.mergedEvidence?.events?.single()?.accidentalDisplay)
        assertEquals(2, assertNotNull(result.candidate.score).measures[0].voices[0].voice_index)
    }

    @Test
    fun sourceFingerHintsConflictWithHostNotAssignedAndCannotBeSilentlyErased() {
        val hinted = event().copy(fingerLeft = "1", fingerRight = "i")
        val page = verifiedPage(measures = listOf(measure(events = listOf(hinted))))
        val result = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), supplements())
        assertTrue("host_event_fingering_source_conflict" in codes(result))
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
    }

    @Test
    fun resultIsDeterministicAndDoesNotRewriteSourcePages() {
        val page = verifiedPage()
        val before = page.toString()
        val s = supplements()
        val a = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), s)
        val b = S5UpstreamCandidateEntry.assemble(S5Fixtures.context(), listOf(page), s)
        assertEquals(a, b)
        assertEquals(before, page.toString())
        assertTrue(a.candidate.admitted)
    }
}
