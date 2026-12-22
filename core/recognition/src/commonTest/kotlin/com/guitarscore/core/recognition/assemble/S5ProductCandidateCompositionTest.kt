package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay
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

/**
 * v69 internal composition acceptance. The stored Score, page bundle and supplements are all
 * explicit synthetic fixtures; this is not model output or product acceptance.
 */
class S5ProductCandidateCompositionTest {
    private val wholeScore = assertNotNull(S5Fixtures.assemble().score)
    private val hash = "a".repeat(64)
    private val crop = "b".repeat(64)
    private val bbox = BBox(0.1, 0.2, 0.3, 0.4)
    private val guitarVoice = S5Fixtures.guitarVoice
    private val measureAddress = S5UpstreamMeasureAddress(0, 0, 0)

    private fun contextEvidence(
        scope: S5ProductStateScope = S5ProductStateScope.WHOLE_SCORE,
        tuning: S5TuningEvidence? = S5TuningEvidence.NotMarkedInVerifiedScore,
        offsets: Map<String, Int>? = mapOf("guitar" to 0),
        empty: Map<S5ProductEmptyCollection, String> =
            S5ProductEmptyCollection.values().associateWith { S5Fixtures.ATTESTATION },
    ) = S5ProductContextEvidence(scope, tuning, offsets, empty)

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

    private fun measure(number: Int = 1, events: List<RecognitionEvent> = listOf(event())) =
        RecognitionMeasure(number, "single", null, events, emptyList(), emptyList(), emptyList())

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
            TimeSignature(4, 4), measures, emptyList(), RecognitionSchemaVersions.LINE_RESULT_1_1,
            "line_crop_normalized", emptyList(),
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
        unresolved: S5VerifiedList<S5UnresolvedEvidence>? = S5Fixtures.verified(),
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

    private fun codes(result: S5ProductCandidateResult): Set<String> =
        result.rejections.map { it.code }.toSet() + result.gaps.map { it.code }.toSet()

    @Test
    fun admittedWholeScoreContextPlusVerifiedPagesAndSupplementsYieldsAnInternalCandidate() {
        val result = S5ProductCandidateEntry.assemble(
            wholeScore, contextEvidence(), listOf(verifiedPage()), supplements(),
        )

        assertTrue(result.admitted, result.rejections.joinToString { "${it.code}@${it.field}" })
        assertTrue(result.adaptation.admitted)
        assertEquals(emptyList(), result.rejections)
        assertEquals(emptyList(), result.gaps)
        val score = assertNotNull(result.score)
        assertEquals(1, score.measures.size)
        val note = score.measures[0].voices[0].events.single()
        assertEquals("s5:p0:s0:e:n1", note.note_id)
        assertEquals(S5Fixtures.context(), result.adaptation.context)
        assertEquals(S5Fixtures.context().scoreId, score.score_id)
        assertEquals(result, S5ProductCandidateEntry.assemble(
            wholeScore, contextEvidence(), listOf(verifiedPage()), supplements(),
        ))
    }

    @Test
    fun absentWholeScoreCannotReachUpstreamOrProduceAScore() {
        val result = S5ProductCandidateEntry.assemble(
            null, contextEvidence(), listOf(verifiedPage()), supplements(),
        )

        assertFalse(result.admitted)
        assertNull(result.score)
        assertNull(result.adaptation.context)
        assertNull(result.upstream)
        assertFalse(result.candidate.admitted)
        assertNull(result.candidate.score)
        assertEquals(listOf("missing_context"), result.rejections.map { it.code })
        assertEquals(emptyList(), result.gaps)
    }

    @Test
    fun pageCacheOrUnknownScopeCannotReachUpstreamOrProduceAScore() {
        for (scope in listOf(S5ProductStateScope.RECOGNITION_PAGE_CACHE, S5ProductStateScope.UNKNOWN)) {
            val result = S5ProductCandidateEntry.assemble(
                wholeScore, contextEvidence(scope = scope), listOf(verifiedPage()), supplements(),
            )

            assertFalse(result.admitted, scope.name)
            assertNull(result.score)
            assertNull(result.adaptation.context)
            assertNull(result.upstream, "adapter gate must stop before upstream for ${scope.name}")
            assertEquals(listOf("unsupported_product_state_scope"), result.rejections.map { it.code })
        }
    }

    @Test
    fun everyMissingEmptyCollectionAttestationBlocksTheComposedScore() {
        for (collection in S5ProductEmptyCollection.values()) {
            val withoutOne = S5ProductEmptyCollection.values()
                .filterNot { it == collection }
                .associateWith { S5Fixtures.ATTESTATION }
            val result = S5ProductCandidateEntry.assemble(
                wholeScore, contextEvidence(empty = withoutOne), listOf(verifiedPage()), supplements(),
            )

            assertFalse(result.admitted, collection.name)
            assertNull(result.score)
            assertNull(result.upstream)
            assertTrue(
                result.rejections.any { it.code == "empty_collection_unproven" && it.field == collection.field },
                "${collection.name}: ${result.rejections}",
            )
        }
    }

    @Test
    fun adapterOnlyTuningConflictStopsEvenWhenTheContextObjectIsNotNull() {
        val dropD = wholeScore.tuning.copy(
            tuning_id = "drop-d",
            name = "Drop D",
            strings = wholeScore.tuning.strings.mapIndexed { index, string ->
                if (index == 5) string.copy(open_pitch_midi = 38, open_pitch_name = "D2", open_string_label = "6 D")
                else string
            },
        )
        val conflicting = wholeScore.copy(tuning = dropD)
        val result = S5ProductCandidateEntry.assemble(
            conflicting,
            contextEvidence(tuning = S5TuningEvidence.NotMarkedInVerifiedScore),
            listOf(verifiedPage()),
            supplements(),
        )

        assertNotNull(result.adaptation.context)
        assertFalse(result.adaptation.admitted)
        assertFalse(result.admitted)
        assertNull(result.upstream, "adapter rejection must not be handed to candidate assembly")
        assertNull(result.score)
        assertTrue(result.rejections.any { it.code == "product_score_tuning_conflict" })
    }

    @Test
    fun missingWrittenToSoundingOffsetsKeepTheComposedScoreBlocked() {
        val result = S5ProductCandidateEntry.assemble(
            wholeScore, contextEvidence(offsets = null), listOf(verifiedPage()), supplements(),
        )

        assertFalse(result.admitted)
        assertNull(result.score)
        assertNull(result.upstream)
        assertTrue(
            result.rejections.any {
                it.code == "missing_or_unproven_context" &&
                    it.field == "writtenToSoundingSemitonesByPart"
            },
        )
    }

    @Test
    fun noVerifiedPagesOrAGapInPageOrderBlocksTheComposedScore() {
        val noPages = listOf(
            null to "missing_verified_pages",
            emptyList<PageBundleVerificationResult.Verified>() to "verified_pages_required",
        )
        for ((pages, expectedCode) in noPages) {
            val result = S5ProductCandidateEntry.assemble(
                wholeScore, contextEvidence(), pages, supplements(),
            )
            assertTrue(result.adaptation.admitted)
            assertFalse(result.admitted)
            assertNull(result.score)
            assertNotNull(result.upstream)
            assertTrue(expectedCode in codes(result), "$expectedCode: ${codes(result)}")
        }

        val orderGap = S5ProductCandidateEntry.assemble(
            wholeScore, contextEvidence(), listOf(verifiedPage(pageIndex = 1)), supplements(),
        )
        assertTrue(orderGap.adaptation.admitted)
        assertFalse(orderGap.admitted)
        assertNull(orderGap.score)
        assertTrue("page_order_gap_or_duplicate" in codes(orderGap))
    }

    @Test
    fun missingTieOrSlurEvidenceBlocksEvenWithAnAdmittedContextAndCompleteEventSupplements() {
        for ((ties, slurs, expectedCode) in listOf(
            Triple(null, emptyList<S5SlurEvidence>(), "missing_host_tie_evidence"),
            Triple(emptyList<S5TieEvidence>(), null, "missing_host_slur_evidence"),
        )) {
            val result = S5ProductCandidateEntry.assemble(
                wholeScore, contextEvidence(), listOf(verifiedPage()), supplements(ties = ties, slurs = slurs),
            )

            assertTrue(result.adaptation.admitted, expectedCode)
            assertFalse(result.admitted)
            assertNull(result.score)
            assertTrue(expectedCode in codes(result), "$expectedCode: ${codes(result)}")
        }
    }

    @Test
    fun missingHostSupplementsBlockWithoutWeakeningProductContextAdmission() {
        val result = S5ProductCandidateEntry.assemble(
            wholeScore, contextEvidence(), listOf(verifiedPage()), null,
        )

        assertTrue(result.adaptation.admitted)
        assertFalse(result.admitted)
        assertNull(result.score)
        assertNull(result.upstream?.mergedEvidence)
        assertEquals(setOf("missing_host_supplements"), result.gaps.map { it.code }.toSet())
    }

    @Test
    fun unprovenUnresolvedEvidenceFromThePageRemainsBlockingAndIsPreserved() {
        val pending = PendingItem("p1", "unresolved", 1, bbox, "pending reason", null)
        val result = S5ProductCandidateEntry.assemble(
            wholeScore, contextEvidence(), listOf(verifiedPage(pending = listOf(pending))), supplements(),
        )

        assertTrue(result.adaptation.admitted)
        assertFalse(result.admitted)
        assertNull(result.score)
        assertEquals(listOf("p1"), result.candidate.unresolvedItems.map { it.evidenceId })
        assertTrue(result.rejections.any { it.code == "unresolved_items_present" })
    }
}
