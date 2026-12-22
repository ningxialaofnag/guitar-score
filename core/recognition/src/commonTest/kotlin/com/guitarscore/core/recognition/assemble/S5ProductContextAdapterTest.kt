package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.Score
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TempoMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class S5ProductContextAdapterTest {
    private val wholeScore = S5AdapterFixtureScore.state

    private fun evidence(
        scope: S5ProductStateScope = S5ProductStateScope.WHOLE_SCORE,
        tuning: S5TuningEvidence? = S5TuningEvidence.NotMarkedInVerifiedScore,
        offsets: Map<String, Int>? = mapOf("guitar" to 0),
        empty: Map<S5ProductEmptyCollection, String> =
            S5ProductEmptyCollection.values().associateWith { S5Fixtures.ATTESTATION },
    ) = S5ProductContextEvidence(scope, tuning, offsets, empty)

    @Test
    fun wholeStoredScorePlusExplicitEvidenceReproducesTheEighteenFieldContext() {
        val adaptation = S5ProductContextAdapter.adapt(wholeScore, evidence())

        assertTrue(adaptation.admitted, adaptation.rejections.toString())
        assertEquals(emptyList(), adaptation.rejections)
        assertEquals(S5Fixtures.context(), adaptation.context)
        assertEquals("1.4.0", adaptation.admission.derivedVersion)
        assertEquals(S5ContextAdmission.standardTuning, adaptation.admission.resolvedTuning)
        assertEquals(adaptation, S5ProductContextAdapter.adapt(wholeScore, evidence()))
        assertEquals(mapOf("guitar" to 0), evidence().writtenToSoundingSemitonesByPart)
    }

    @Test
    fun noWholeScoreMeansMissingContextNotAnEmptyContext() {
        val adaptation = S5ProductContextAdapter.adapt(null, evidence())

        assertFalse(adaptation.admitted)
        assertNull(adaptation.context)
        assertEquals(listOf("missing_context"), adaptation.rejections.map { it.code })
    }

    @Test
    fun pageCacheOrUnknownScopeCanNeverStandInForTheWholeScore() {
        for (scope in listOf(S5ProductStateScope.RECOGNITION_PAGE_CACHE, S5ProductStateScope.UNKNOWN)) {
            val adaptation = S5ProductContextAdapter.adapt(wholeScore, evidence(scope = scope))
            assertFalse(adaptation.admitted)
            assertNull(adaptation.context)
            assertEquals(listOf("unsupported_product_state_scope"), adaptation.rejections.map { it.code })
            assertEquals("score_scope", adaptation.rejections.single().field)
        }
    }

    @Test
    fun tuningBasisIsExplicitAndMissingBasisIsNotFilledWithStandard() {
        val adaptation = S5ProductContextAdapter.adapt(wholeScore, evidence(tuning = null))

        assertFalse(adaptation.admitted)
        assertNull(adaptation.context?.tuning)
        assertEquals(
            listOf("missing_or_unproven_context"),
            adaptation.rejections.filter { it.field == "tuning" }.map { it.code },
        )
        assertNull(adaptation.admission.resolvedTuning)
    }

    @Test
    fun writtenToSoundingOffsetsAreNeverDerivedFromCapoOrPartName() {
        val adaptation = S5ProductContextAdapter.adapt(wholeScore, evidence(offsets = null))

        assertFalse(adaptation.admitted)
        assertNull(adaptation.context?.writtenToSoundingSemitonesByPart)
        assertTrue(
            adaptation.rejections.any {
                it.code == "missing_or_unproven_context" &&
                    it.field == "writtenToSoundingSemitonesByPart"
            },
        )
    }

    @Test
    fun everyEmptyScoreCollectionNeedsItsOwnNonBlankAttestation() {
        for (collection in S5ProductEmptyCollection.values()) {
            val withoutOne = S5ProductEmptyCollection.values()
                .filterNot { it == collection }
                .associateWith { S5Fixtures.ATTESTATION }
            val adaptation = S5ProductContextAdapter.adapt(wholeScore, evidence(empty = withoutOne))
            assertFalse(adaptation.admitted, collection.name)
            assertTrue(
                adaptation.rejections.any {
                    it.code == "empty_collection_unproven" && it.field == collection.field
                },
                "missing ${collection.name}: ${adaptation.rejections}",
            )

            val blank = withoutOne + (collection to "   ")
            val blankAdaptation = S5ProductContextAdapter.adapt(wholeScore, evidence(empty = blank))
            assertFalse(blankAdaptation.admitted, "blank ${collection.name}")
            assertTrue(
                blankAdaptation.rejections.any {
                    it.code == "empty_collection_unproven" && it.field == collection.field
                },
                "blank ${collection.name}: ${blankAdaptation.rejections}",
            )
        }
    }

    @Test
    fun aNonEmptyCollectionNeedsNoEmptyAttestation() {
        val withTempo = wholeScore.copy(
            tempo_map = listOf(TempoMark(measure_index = 0, tick_in_measure = 0L, bpm = 96.0, text = null)),
        )
        val noTempoAttestation = evidence(
            empty = S5ProductEmptyCollection.values()
                .filterNot { it == S5ProductEmptyCollection.TEMPO_MAP }
                .associateWith { S5Fixtures.ATTESTATION },
        )
        val adaptation = S5ProductContextAdapter.adapt(withTempo, noTempoAttestation)

        assertTrue(adaptation.admitted, adaptation.rejections.toString())
        assertEquals(withTempo.tempo_map, adaptation.context?.tempoMap?.items)
        assertNull(adaptation.context?.tempoMap?.emptyAttestation)
    }

    @Test
    fun declaredTuningMustMatchTheScoreAndUnmarkedStandardCannotHideANonStandardSnapshot() {
        val declaredStandard = S5ProductContextAdapter.adapt(
            wholeScore,
            evidence(tuning = S5TuningEvidence.Declared(wholeScore.tuning)),
        )
        assertTrue(declaredStandard.admitted, declaredStandard.rejections.toString())
        assertEquals(wholeScore.tuning, declaredStandard.admission.resolvedTuning)

        val dropD = wholeScore.tuning.copy(
            tuning_id = "drop-d",
            name = "Drop D",
            strings = wholeScore.tuning.strings.mapIndexed { index, string ->
                if (index == 5) string.copy(open_pitch_midi = 38, open_pitch_name = "D2", open_string_label = "6 D")
                else string
            },
        )
        val nonStandardScore = wholeScore.copy(tuning = dropD)
        val notMarked = S5ProductContextAdapter.adapt(
            nonStandardScore,
            evidence(tuning = S5TuningEvidence.NotMarkedInVerifiedScore),
        )
        assertFalse(notMarked.admitted)
        assertTrue(notMarked.rejections.any { it.code == "product_score_tuning_conflict" })
        assertNull(notMarked.admission.resolvedTuning)

        val wrongDeclared = S5ProductContextAdapter.adapt(
            wholeScore,
            evidence(tuning = S5TuningEvidence.Declared(dropD)),
        )
        assertFalse(wrongDeclared.admitted)
        assertTrue(wrongDeclared.rejections.any { it.code == "product_score_tuning_conflict" })
    }

    @Test
    fun adapterNeverRepairsAnInadmissibleStoredScoreOrChangesTheOldOrmBoundary() {
        val pageLike = S5ProductContextAdapter.adapt(wholeScore.copy(score_id = "p001"), evidence())
        assertFalse(pageLike.admitted)
        assertTrue(pageLike.rejections.any { it.code == "unproven_score_id" })

        val imported = wholeScore.copy(
            source = wholeScore.source.copy(
                provenance = SourceProvenance.IMPORT,
                type = SourceType.MUSICXML,
            ),
        )
        val adaptation = S5ProductContextAdapter.adapt(imported, evidence())
        assertFalse(adaptation.admitted)
        assertTrue(adaptation.rejections.any { it.code == "unsupported_provenance_for_omr_path" })
    }
}

/** A real frozen Score assembled by the existing explicit S5 path, reused only as adapter input. */
private object S5AdapterFixtureScore {
    val state: Score = assertNotNull(S5Fixtures.assemble().score)
}
