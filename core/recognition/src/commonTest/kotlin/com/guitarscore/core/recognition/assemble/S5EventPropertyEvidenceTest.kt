package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.TremoloTechnique
import com.guitarscore.contract.VibratoTechnique
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** v65 Phase-C field-gate tests, separate from the 30 v57/S5CTX end-to-end cases. */
class S5EventPropertyEvidenceTest {
    private fun accepted(result: S5ScoreCandidateResult) = assertNotNull(result.score).also {
        assertTrue(result.admitted, "${result.rejections} / ${result.validationIssues}")
    }

    private fun blocked(result: S5ScoreCandidateResult, code: String) {
        assertFalse(result.admitted, "expected $code")
        assertNull(result.score)
        assertTrue(result.rejections.any { it.code == code }, "expected $code in ${result.rejections.map { it.code }}")
    }

    private fun assembleWith(prop: S5EventPropertyEvidence) =
        S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(prop)))

    private fun ref(id: String, page: Int = 0, system: Int = 0) = S5LocalNoteRef(page, system, id)

    @Test
    fun missingFactsBlockWhileVerifiedNoneMapsToContractNulls() {
        for (prop in listOf(
            S5Fixtures.properties(chordGroup = S5PrintedFact.Missing),
            S5Fixtures.properties(beamGroup = S5PrintedFact.Missing),
            S5Fixtures.properties(dots = S5PrintedFact.Missing),
            S5Fixtures.properties(graceType = S5PrintedFact.Missing),
            S5Fixtures.properties(graceSlash = S5PrintedFact.Missing),
            S5Fixtures.properties(graceStealTime = S5PrintedFact.Missing),
            S5Fixtures.properties(techniques = S5PrintedFact.Missing),
            S5Fixtures.properties(dynamics = S5PrintedFact.Missing),
            S5Fixtures.properties(velocity = S5PrintedFact.Missing),
            S5Fixtures.properties(stemDirection = S5PrintedFact.Missing),
            S5Fixtures.properties(reviewStatus = S5PrintedFact.Missing),
        )) {
            blocked(assembleWith(prop), "unproven_event_property")
        }
        blocked(assembleWith(S5Fixtures.properties(articulations = S5VerifiedList(emptyList(), null))), "empty_collection_unproven")
        blocked(assembleWith(S5Fixtures.properties(ornaments = S5VerifiedList(emptyList(), null))), "empty_collection_unproven")
        // Omitted structural evidence is different from a fact marked unproven.
        blocked(assembleWith(S5Fixtures.properties(articulations = null)), "missing_event_property")
        blocked(assembleWith(S5Fixtures.properties(ornaments = null)), "missing_event_property")
        blocked(assembleWith(S5Fixtures.properties(fingering = null)), "missing_event_property")

        val score = accepted(S5Fixtures.assemble())
        val e = score.measures[0].voices[0].events[0]
        assertEquals(0, e.dots)
        assertNull(e.techniques)
        assertNull(e.dynamics)
        assertNull(e.velocity)
        assertNull(e.stem_direction)
        assertNull(e.grace_type)
        assertNull(e.grace_slash)
        assertNull(e.grace_steal_time)
        assertNull(e.string_id)
        assertNull(e.fret)
        assertNull(e.left_finger)
        assertNull(e.right_finger)
        assertNull(e.fingering_confidence)
        assertNull(e.fingering_source)
        assertNull(e.review_status)
        assertTrue(e.articulations.isEmpty())
    }

    @Test
    fun emptyEventAttributeListsRequireTheirVerifiedAttestation() {
        blocked(assembleWith(S5Fixtures.properties(articulations = S5VerifiedList(emptyList(), null))), "empty_collection_unproven")
        blocked(assembleWith(S5Fixtures.properties(ornaments = S5VerifiedList(emptyList(), " "))), "empty_collection_unproven")
        blocked(assembleWith(S5Fixtures.properties(articulations = S5Fixtures.verified(listOf(" ")))), "invalid_event_property")
    }

    @Test
    fun graceOnlyFactsAreRejectedOnNonGraceAndLegalOnGrace() {
        blocked(assembleWith(S5Fixtures.properties(graceType = S5PrintedFact.Present("eighth"))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(graceSlash = S5PrintedFact.Present(false))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(graceStealTime = S5PrintedFact.Present(0.25))), "invalid_event_property")

        val graceEvent = S5Fixtures.event(id = "g1", grace = true, duration = S5QuarterDuration(0))
        val props = S5Fixtures.properties(
            id = "g1", graceType = S5PrintedFact.Present("16th"), graceSlash = S5PrintedFact.Present(false),
            graceStealTime = S5PrintedFact.Present(0.25),
        )
        val score = accepted(S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(graceEvent), eventProperties = listOf(props))))
        val e = score.measures[0].voices[0].events[0]
        assertEquals("16th", e.grace_type)
        assertEquals(false, e.grace_slash)
        assertEquals(0.25, e.grace_steal_time)

        blocked(
            S5Fixtures.assemble(
                evidence = S5Fixtures.evidence(
                    events = listOf(graceEvent),
                    eventProperties = listOf(props.copy(graceType = S5PrintedFact.Present("quaver"))),
                ),
            ),
            "invalid_event_property",
        )
        blocked(
            S5Fixtures.assemble(
                evidence = S5Fixtures.evidence(
                    events = listOf(graceEvent),
                    eventProperties = listOf(props.copy(graceStealTime = S5PrintedFact.Present(1.5))),
                ),
            ),
            "invalid_event_property",
        )
    }

    @Test
    fun scalarEventFieldsRejectInvalidValues() {
        blocked(assembleWith(S5Fixtures.properties(dots = S5PrintedFact.Present(-1))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(dynamics = S5PrintedFact.Present(" "))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(velocity = S5PrintedFact.Present(-1))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(velocity = S5PrintedFact.Present(128))), "invalid_event_property")
    }

    @Test
    fun techniqueNestedRangesAreCheckedBeforeCandidateAcceptance() {
        val base = Techniques(
            harmonic = null, tremolo = null, vibrato = null, barre = null,
            rasgueado = null, percussive = null, pizzicato = null,
        )
        blocked(assembleWith(S5Fixtures.properties(techniques = S5PrintedFact.Present(base.copy(harmonic = HarmonicTechnique(HarmonicKind.NATURAL, 25, null, null))))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(techniques = S5PrintedFact.Present(base.copy(tremolo = TremoloTechnique("pami", 0))))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(techniques = S5PrintedFact.Present(base.copy(vibrato = VibratoTechnique(Double.NaN, 5.0))))), "invalid_event_property")
        val score = accepted(assembleWith(S5Fixtures.properties(techniques = S5PrintedFact.Present(base.copy(pizzicato = true)))))
        assertEquals(true, score.measures[0].voices[0].events[0].techniques?.pizzicato)
    }

    @Test
    fun fingeringAssignedRangesAndExplicitNotAssignedAreDistinct() {
        blocked(assembleWith(S5Fixtures.properties(fingering = S5FingeringEvidence.Assigned(7, 3, 2, "i", 0.9, FingeringSource.USER))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(fingering = S5FingeringEvidence.Assigned(1, 20, 2, "i", 0.9, FingeringSource.USER))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(fingering = S5FingeringEvidence.Assigned(1, 3, 5, "i", 0.9, FingeringSource.USER))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(fingering = S5FingeringEvidence.Assigned(1, 3, 2, "z", 0.9, FingeringSource.USER))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(fingering = S5FingeringEvidence.Assigned(1, 3, 2, "i", 1.1, FingeringSource.USER))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(fingering = S5FingeringEvidence.Assigned(1, 3, 2, "i", Double.POSITIVE_INFINITY, FingeringSource.USER))), "invalid_event_property")
        val score = accepted(S5Fixtures.assemble())
        val e = score.measures[0].voices[0].events[0]
        assertNull(e.string_id)
        assertNull(e.fingering_source)
    }

    @Test
    fun groupEvidenceMustAgreeWithPhaseBAndEventMappingIsExact() {
        blocked(assembleWith(S5Fixtures.properties(chordGroup = S5PrintedFact.Present("c1"))), "event_property_mismatch")
        blocked(assembleWith(S5Fixtures.properties(beamGroup = S5PrintedFact.Present("b1"))), "event_property_mismatch")
        blocked(assembleWith(S5Fixtures.properties(chordGroup = S5PrintedFact.Present(" "))), "invalid_event_property")
        blocked(assembleWith(S5Fixtures.properties(id = "ghost")), "event_property_not_found")
        blocked(assembleWith(S5Fixtures.properties(id = null)), "invalid_event_property_reference")
        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(S5Fixtures.properties(), S5Fixtures.properties()))),
            "duplicate_event_property_evidence",
        )
    }

    @Test
    fun tieStopAndHammerTargetCannotCarryARightFinger() {
        val ms = listOf(S5Fixtures.measure(number = "1"), S5Fixtures.measure(page = 1, number = "2"))
        val events = listOf(S5Fixtures.event("a"), S5Fixtures.event("b", page = 1))
        val props = listOf(
            S5Fixtures.properties("a"),
            S5Fixtures.properties("b", page = 1, fingering = S5FingeringEvidence.Assigned(1, 3, 2, "i", 0.9, FingeringSource.USER)),
        )
        val ties = listOf(S5TieEvidence("tie-1", ref("a"), ref("b", page = 1)))
        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(measures = ms, events = events, ties = ties, eventProperties = props)),
            "fingering_conflicts_with_tie",
        )

        val slurEvents = listOf(
            S5Fixtures.event("d", step = PitchStep.D),
            S5Fixtures.event("e", page = 1, step = PitchStep.E),
        )
        val slurProps = listOf(
            S5Fixtures.properties("d"),
            S5Fixtures.properties("e", page = 1, fingering = S5FingeringEvidence.Assigned(2, 5, 3, "m", 0.8, FingeringSource.USER)),
        )
        val slurEvidence = listOf(S5SlurEvidence("sl1", ref("d"), ref("e", page = 1), SlurKind.HAMMER_ON))
        val slurCtx = S5Fixtures.context(slurs = S5Fixtures.verified(listOf(Slur("sl1", S5StableIds.noteId(0, 0, "d"), S5StableIds.noteId(1, 0, "e"), SlurKind.HAMMER_ON))))
        blocked(
            S5Fixtures.assemble(
                context = slurCtx,
                evidence = S5Fixtures.evidence(measures = ms, events = slurEvents, slurs = slurEvidence, eventProperties = slurProps),
            ),
            "fingering_conflicts_with_slur",
        )
    }

    @Test
    fun validHammerOnWithSameStringAndNullTargetRightFingerPasses() {
        val ms = listOf(S5Fixtures.measure(number = "1"), S5Fixtures.measure(page = 1, number = "2"))
        val events = listOf(
            S5Fixtures.event("d", step = PitchStep.D),
            S5Fixtures.event("e", page = 1, step = PitchStep.E),
        )
        val props = listOf(
            S5Fixtures.properties("d", fingering = S5FingeringEvidence.Assigned(2, 3, 2, "i", null, FingeringSource.IMPORTED)),
            S5Fixtures.properties("e", page = 1, fingering = S5FingeringEvidence.Assigned(2, 5, 4, null, null, FingeringSource.IMPORTED)),
        )
        val slur = Slur("sl1", S5StableIds.noteId(0, 0, "d"), S5StableIds.noteId(1, 0, "e"), SlurKind.HAMMER_ON)
        val ctx = S5Fixtures.context(slurs = S5VerifiedList(listOf(slur), null))
        val score = accepted(
            S5Fixtures.assemble(
                context = ctx,
                evidence = S5Fixtures.evidence(
                    measures = ms, events = events,
                    slurs = listOf(S5SlurEvidence("sl1", ref("d"), ref("e", page = 1), SlurKind.HAMMER_ON)),
                    eventProperties = props,
                ),
            ),
        )
        val all = score.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
        assertEquals(2, all.getValue(slur.from_note_id).string_id)
        assertNull(all.getValue(slur.to_note_id).right_finger)
        assertEquals(listOf("sl1"), all.getValue(slur.to_note_id).slur_ids)
    }

    @Test
    fun harmonyFrameOutsideFrozenSchemaRangesBlocksCandidate() {
        val frame = com.guitarscore.contract.ChordFrame(
            first_fret = 0, fret_count = 25,
            strings = listOf(com.guitarscore.contract.ChordFrameString(7, 25, 6)),
            barres = listOf(com.guitarscore.contract.ChordFrameBarre(0, 7, 0)),
        )
        val harmony = com.guitarscore.contract.HarmonyMark(
            measure_index = 0, tick_in_measure = 0, text = "C", root_step = PitchStep.C, root_alter = 0,
            kind = "major", frame = frame,
        )
        val ctx = S5Fixtures.context(harmonies = S5Fixtures.verified(listOf(harmony)))
        blocked(S5Fixtures.assemble(context = ctx), "invalid_harmony_frame")
    }

    @Test
    fun printedRightFingerMapsToOriginalPrintWithoutFabricatingStringOrFret() {
        val prop = S5Fixtures.properties(
            fingering = S5FingeringEvidence.NotAssigned,
            printedRightFinger = S5PrintedFact.Present("i"),
        )
        val score = accepted(assembleWith(prop))
        val event = score.measures[0].voices[0].events[0]
        assertEquals("i", event.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, event.fingering_source)
        assertNull(event.string_id)
        assertNull(event.fret)
        assertNull(event.left_finger)
        assertNull(event.fingering_confidence)
    }

    @Test
    fun printedRightFingerMustBeValidatedAndAgreeWithAssignedFingering() {
        blocked(
            assembleWith(S5Fixtures.properties(printedRightFinger = S5PrintedFact.Present("x"))),
            "invalid_event_property",
        )
        blocked(
            assembleWith(S5Fixtures.properties(printedRightFinger = S5PrintedFact.Missing)),
            "unproven_event_property",
        )
        val assigned = S5FingeringEvidence.Assigned(
            stringId = 1, fret = 0, leftFinger = null, rightFinger = "i",
            confidence = 0.9, source = FingeringSource.AUTO,
        )
        val mismatch = S5Fixtures.properties(
            fingering = assigned, printedRightFinger = S5PrintedFact.Present("m"),
        )
        blocked(assembleWith(mismatch), "invalid_event_property")
        val matching = S5Fixtures.properties(
            fingering = assigned, printedRightFinger = S5PrintedFact.Present("i"),
        )
        val event = accepted(assembleWith(matching)).measures[0].voices[0].events[0]
        assertEquals("i", event.right_finger)
        assertEquals(FingeringSource.AUTO, event.fingering_source)
    }

    @Test
    fun verifiedNoneOrAbsentPrintedRightFingerKeepsLegacyNull() {
        val none = accepted(assembleWith(S5Fixtures.properties(printedRightFinger = S5PrintedFact.VerifiedNone)))
        assertNull(none.measures[0].voices[0].events[0].right_finger)
        assertNull(none.measures[0].voices[0].events[0].fingering_source)
        val absent = accepted(S5Fixtures.assemble())
        assertNull(absent.measures[0].voices[0].events[0].right_finger)
    }

}
