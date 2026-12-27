package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.PitchStep
import com.guitarscore.core.recognition.contracts.AccidentalObservation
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
import com.guitarscore.core.recognition.contracts.RecognitionText
import com.guitarscore.core.recognition.contracts.Slur
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.contracts.ViolationEvidence
import com.guitarscore.core.recognition.page.PageBundleVerificationResult
import com.guitarscore.core.recognition.page.RecognitionPageResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** v66 Phase-D read-only projection tests; all page data are explicit synthetic fixtures. */
class S5UpstreamProjectionTest {
    private val hash = "a".repeat(64)
    private val crop = "b".repeat(64)
    private val bbox = BBox(0.1, 0.2, 0.3, 0.4)

    private fun pid(page: Int): String = "p" + page.toString().padStart(3, '0')
    private fun sid(page: Int, system: Int): String =
        pid(page) + "-s" + (system + 1).toString().padStart(2, '0')

    private fun event(
        id: String = "n1",
        kind: String = "note",
        step: String? = "C",
        alter: Int? = 0,
        octave: Int? = 4,
        duration: String? = "1/4",
        type: String? = "quarter",
        dots: Int = 0,
        rest: Boolean = false,
        grace: Boolean = false,
        voice: String = "1",
        staff: Int = 1,
        onset: String? = "0",
        tie: Tie? = null,
        slur: Slur? = null,
        tuplet: Tuplet? = null,
        notehead: String? = "normal",
        fingerLeft: String? = null,
        fingerRight: String? = null,
        tech: String? = null,
        dynamic: String? = null,
        articulations: List<String>? = null,
    ) = RecognitionEvent(
        id, kind, step, alter, octave, duration, type, dots, rest, grace, voice, staff, onset,
        tie, slur, tuplet, notehead, fingerLeft, fingerRight, tech, bbox, 0.9,
        dynamic = dynamic,
        articulations = articulations,
    )

    private fun measure(
        number: Int = 1,
        events: List<RecognitionEvent> = listOf(event()),
        texts: List<RecognitionText> = emptyList(),
        unknownSymbols: List<UnknownSymbol> = emptyList(),
        warnings: List<String> = emptyList(),
    ) = RecognitionMeasure(number, "single", null, events, texts, unknownSymbols, warnings)

    private fun pending(id: String) = PendingItem(id, "unresolved", 1, bbox, "pending reason", null)
    private fun uncertainty(id: String) = Uncertainty(id, 1, "n1", bbox, "uncertain", "model_reported")
    private fun violation(id: String) = Violation(
        id, "R-TEST", "error", 0, "p000-s01", 1, bbox, "violation reason",
        ViolationEvidence("expected", "actual", "details"),
    )

    /**
     * Build one consistent verified page. Each system supplies its own measures; optional
     * per-system extras are indexed in the same order (missing means explicit empty list).
     */
    private fun verifiedPage(
        pageIndex: Int = 0,
        measuresBySystem: List<List<RecognitionMeasure>> = listOf(listOf(measure())),
        uncertaintiesBySystem: List<List<Uncertainty>> = emptyList(),
        observationsBySystem: List<List<AccidentalObservation>> = emptyList(),
        pending: List<PendingItem> = emptyList(),
        violations: List<Violation> = emptyList(),
        manifestWarnings: List<String> = emptyList(),
    ): PageBundleVerificationResult.Verified {
        val systems = measuresBySystem.indices.map { i ->
            ManifestSystem(
                sid(pageIndex, i), i + 1, BBox(0.0, 0.0, 1.0, 1.0), "crops/${sid(pageIndex, i)}.png",
                crop, listOf(100, 50),
                Transform(0.0, 0.0, 1.0, 1.0, 0.0, null), 12.0,
            )
        }
        val manifest = PageManifest(
            pageIndex, pid(pageIndex), "v21-s1-0.2", 600.0,
            SourceInfo(hash, 2480, 3508, 600.0), systems, false,
            PageQuality("pass", emptyList()), manifestWarnings, emptyList(),
        )
        val lines = measuresBySystem.mapIndexed { i, measures ->
            LineResult(
                systemId = sid(pageIndex, i), cropSha256 = crop, modelId = "fixture", modelVersion = null,
                promptVersion = "fixture", clef = Clef("G", 2, -1), key = KeySignature(0, "major"),
                time = TimeSignature(4, 4), measures = measures,
                uncertainties = uncertaintiesBySystem.getOrElse(i) { emptyList() },
                schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
                observations = observationsBySystem.getOrElse(i) { emptyList() },
            )
        }
        val result = RecognitionPageResult(
            pageIndex, pid(pageIndex), hash, "v21-s1-0.2", "m".repeat(64), lines,
        )
        val evidence = RecognitionEvidence(
            pageIndex, pid(pageIndex), hash, "v21-s1-0.2", "fixture-cache", emptyList(), emptyList(),
            violations, emptyList(), pending, EvidenceTotals(0, 0, 0, 0, null), null,
        )
        return PageBundleVerificationResult.Verified(manifest, result, evidence)
    }

    private fun codes(result: S5UpstreamProjectionResult): Set<String> = result.gaps.map { it.code }.toSet()

    @Test
    fun verifiedPageMapsOnlyExplicitAddressesAndEventFacts() {
        val source = measure(events = listOf(event(duration = "1/4", onset = "1/8", dots = 2)))
        val page = verifiedPage(measuresBySystem = listOf(listOf(source)))
        val out = S5UpstreamProjection.project(listOf(page))

        assertEquals(listOf(0), out.pages.map { it.pageIndex })
        assertEquals("p000", out.pages[0].pageId)
        assertEquals("p000-s01", out.pages[0].systems[0].systemId)
        assertEquals(listOf("1"), out.mappedMeasures.map { it.displayNumber })
        assertEquals(0, out.mappedMeasures[0].pageIndex)
        assertEquals(0, out.mappedMeasures[0].systemIndex)
        assertEquals(0, out.mappedMeasures[0].measureInSystem)
        assertNull(out.mappedMeasures[0].durationQuarters)
        assertNull(out.mappedMeasures[0].voices)
        assertEquals(1, out.mappedEvents.size)
        val e = out.mappedEvents[0]
        assertEquals("n1", e.localEventId)
        assertEquals(S5QuarterDuration(1, 4), e.durationQuarters)
        assertEquals(S5QuarterDuration(1, 8), e.onsetQuarters)
        assertEquals(PitchStep.C, e.step)
        assertEquals(0, e.alter)
        assertEquals(4, e.octave)
        assertNull(e.voice)
        assertNull(e.accidentalDisplay)
        assertNull(e.localChordId)
        assertNull(e.localBeamGroupId)
        val p = out.partialEventProperties[0]
        assertEquals(S5LocalNoteRef(0, 0, "n1"), p.ref)
        assertEquals(S5PrintedFact.Present(2), p.dots)
        assertEquals(S5PrintedFact.VerifiedNone, p.graceType)
        assertEquals(S5PrintedFact.VerifiedNone, p.graceSlash)
        assertEquals(S5PrintedFact.VerifiedNone, p.graceStealTime)
        assertNull(p.chordGroup)
        assertNull(p.techniques)
        assertNull(p.fingering)
        // The source object remains verbatim in the projection; no input rewriting.
        assertEquals(source, out.pages[0].systems[0].measures[0].source)
        assertEquals(18, out.contextNotEstablished.size)
        assertTrue("score_id" in out.contextNotEstablished)
        assertTrue("harmonies" in out.contextNotEstablished)
    }

    @Test
    fun dotsZeroAndApplicabilityAreExplicitButNullFieldsAreNotVerifiedNone() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "plain", dots = 0, type = "whole"))),
        )))))

        val plain = out.partialEventProperties.single()
        assertEquals(S5PrintedFact.VerifiedNone, plain.dots)
        // Non-grace type is not grace_type; the applicability is verified none.
        assertEquals(S5PrintedFact.VerifiedNone, plain.graceType)
        assertEquals(S5PrintedFact.VerifiedNone, plain.graceSlash)
        assertEquals(S5PrintedFact.VerifiedNone, plain.graceStealTime)
        assertNull(plain.chordGroup)
        assertNull(plain.beamGroup)
        assertNull(plain.articulations)
        assertNull(plain.ornaments)
        assertNull(plain.dynamics)
        assertNull(plain.velocity)
        assertNull(plain.stemDirection)
        assertNull(plain.reviewStatus)
        val c = codes(out)
        assertTrue("missing_chord_group" in c)
        assertTrue("missing_beam_group" in c)
        assertTrue("missing_articulations" in c)
        assertFalse("missing_grace_slash" in c)
        assertFalse("missing_grace_steal_time" in c)
    }

    @Test
    fun graceTypeIsMappedOnlyWhenSourceHasIt() {
        val missing = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "g0", grace = true, type = null))),
        )))))
        assertNull(missing.partialEventProperties.single().graceType)
        assertTrue("missing_grace_type" in codes(missing))
        assertTrue("missing_grace_slash" in codes(missing))
        assertTrue("missing_grace_steal_time" in codes(missing))

        val present = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "g1", grace = true, type = "eighth", duration = "0"))),
        )))))
        assertEquals(S5PrintedFact.Present("eighth"), present.partialEventProperties.single().graceType)
        assertNull(present.partialEventProperties.single().graceSlash)
        assertNull(present.partialEventProperties.single().graceStealTime)
        assertEquals(S5QuarterDuration(0, 1), present.mappedEvents.single().durationQuarters)
        assertFalse("missing_grace_type" in codes(present))
    }

    @Test
    fun dynamicMapsToPresentWhileNullKeepsMissingGap() {
        val withDynamic = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "d1", dynamic = "mf"))),
        )))))
        val p = withDynamic.partialEventProperties.single()
        assertEquals(S5PrintedFact.Present("mf"), p.dynamics)
        assertFalse("missing_dynamics" in codes(withDynamic))

        val without = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "d0", dynamic = null))),
        )))))
        assertNull(without.partialEventProperties.single().dynamics)
        assertTrue("missing_dynamics" in codes(without))
    }

    @Test
    fun printedTenutoMapsToArticulationListWhileNullKeepsMissingGap() {
        val withTenuto = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "a1", articulations = listOf("tenuto")))),
        )))))
        val p = withTenuto.partialEventProperties.single()
        assertEquals(S5VerifiedList(listOf("tenuto"), null), p.articulations)
        assertFalse("missing_articulations" in codes(withTenuto))

        val without = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "a0", articulations = null))),
        )))))
        assertNull(without.partialEventProperties.single().articulations)
        assertTrue("missing_articulations" in codes(without))

        val empty = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "a2", articulations = emptyList()))),
        )))))
        assertEquals(
            S5VerifiedList(emptyList(), "line_result_event_articulations_verified_none"),
            empty.partialEventProperties.single().articulations,
        )
        assertFalse("missing_articulations" in codes(empty))
    }

    @Test
    fun printedRightFingerMapsToPureFactWhileFingeringStaysUnassigned() {
        val withFinger = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "f1", fingerRight = "i"))),
        )))))
        val p = withFinger.partialEventProperties.single()
        assertEquals(S5PrintedFact.Present("i"), p.printedRightFinger)
        assertNull(p.fingering)
        assertFalse("missing_printed_right_finger" in codes(withFinger))
        assertTrue("fingering_text_not_assignable" in codes(withFinger), "printed glyph alone must not fabricate a string/fret assignment")

        val without = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "f0", fingerRight = null))),
        )))))
        assertNull(without.partialEventProperties.single().printedRightFinger)
        assertTrue("missing_printed_right_finger" in codes(without))
    }

    @Test
    fun exactRationalsKeepTheirSourceNumeratorAndDenominator() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(event(id = "a", duration = "2/4", onset = "3/8"))),
        )))))
        val e = out.mappedEvents.single()
        assertEquals(2L, e.durationQuarters?.numerator)
        assertEquals(4L, e.durationQuarters?.denominator)
        assertEquals(3L, e.onsetQuarters?.numerator)
        assertEquals(8L, e.onsetQuarters?.denominator)
        assertFalse("invalid_upstream_rational" in codes(out))
    }

    @Test
    fun missingAndInvalidRationalsBlockWithoutRounding() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(
                event(id = "bad", duration = "1/0", onset = "-1/8"),
                event(id = "none", duration = null, onset = null),
            )),
        )))))
        assertEquals(2, out.mappedEvents.count { it.durationQuarters == null && it.onsetQuarters == null })
        val badPaths = out.gaps.filter { it.code == "invalid_upstream_rational" }.map { it.path }
        assertTrue("p0.s0.m0.e:bad.duration" in badPaths)
        assertTrue("p0.s0.m0.e:bad.onset" in badPaths)
        assertTrue(out.gaps.any { it.code == "missing_event_duration" && it.path == "p0.s0.m0.e:none.duration" })
        assertTrue(out.gaps.any { it.code == "missing_event_onset" && it.path == "p0.s0.m0.e:none.onset" })
    }

    @Test
    fun observationsAreNeverPromotedToSemanticFields() {
        val obs = AccidentalObservation("o1", bbox, 0.99, listOf("n1"), "sharp")
        val out = S5UpstreamProjection.project(listOf(verifiedPage(
            measuresBySystem = listOf(listOf(measure(events = listOf(event(alter = 1))))),
            observationsBySystem = listOf(listOf(obs)),
        )))
        assertNull(out.mappedEvents.single().accidentalDisplay)
        assertEquals(1, out.mappedEvents.single().alter)
        assertTrue(out.gaps.any { it.code == "observation_not_mapped" && it.path == "p0.s0.obs[o1]" })
        assertTrue("missing_accidental_display" in codes(out))
    }

    @Test
    fun pendingUncertaintyAndViolationArePreservedInStableOrderAndBlock() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(
            measuresBySystem = listOf(listOf(measure())),
            uncertaintiesBySystem = listOf(listOf(uncertainty("u1"), uncertainty("u2"))),
            pending = listOf(pending("p1")),
            violations = listOf(violation("v1")),
        )))
        assertEquals(4, out.unresolvedItems.size)
        assertEquals("u1", assertIs<S5UnresolvedEvidence.Uncertainty>(out.unresolvedItems[0]).item.id)
        assertEquals("u2", assertIs<S5UnresolvedEvidence.Uncertainty>(out.unresolvedItems[1]).item.id)
        assertEquals("p1", assertIs<S5UnresolvedEvidence.Pending>(out.unresolvedItems[2]).item.id)
        assertEquals("v1", assertIs<S5UnresolvedEvidence.Violation>(out.unresolvedItems[3]).item.id)
        assertEquals(4, out.gaps.count { it.code == "upstream_uncertainty_present" || it.code == "upstream_pending_present" || it.code == "upstream_violation_present" })
    }

    @Test
    fun emptyUnresolvedListsAreNotAttestedAsVerifiedNone() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage()))
        assertTrue(out.unresolvedItems.isEmpty())
        // Projection is not S5ScoreEvidence: it supplies no attestation for the empty queue.
        assertFalse(out.gaps.isEmpty())
    }

    @Test
    fun sourceFieldsWithoutAFrozenDestinationAreReportedNotSilentlyDropped() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(
            measuresBySystem = listOf(listOf(measure(
                events = listOf(event(
                    tech = "harmonic", fingerLeft = "1", fingerRight = "i", tuplet = Tuplet(3, 2),
                    notehead = "diamond", tie = Tie(true, false), slur = Slur(true, false, "hammer_on"),
                )),
            ))),
            manifestWarnings = listOf("low ink"),
        )))
        val c = codes(out)
        for (code in listOf(
            "tech_text_not_structured", "fingering_text_not_assignable", "tuplet_not_mapped",
            "notehead_not_mapped", "tie_group_and_pair_not_available", "slur_group_and_pair_not_available",
            "manifest_warning_not_mapped",
        )) assertTrue(code in c, code)
        val source = out.pages[0].systems[0].measures[0].source.events[0]
        assertEquals("harmonic", source.tech)
        assertEquals("1", source.fingerLeft)
        assertEquals("i", source.fingerRight)
    }

    @Test
    fun sourceTextsUnknownSymbolsAndWarningsStayInSourceProjectionWithGaps() {
        val text = RecognitionText("t1", "tempo", "Allegro 120", bbox, 0.8)
        val unknown = UnknownSymbol("u1", bbox, "unclear mark", 0.4)
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(texts = listOf(text), unknownSymbols = listOf(unknown), warnings = listOf("barline unclear")),
        )))))
        val src = out.pages[0].systems[0].measures[0].source
        assertEquals(listOf(text), src.texts)
        assertEquals(listOf(unknown), src.unknownSymbols)
        assertEquals(listOf("barline unclear"), src.warnings)
        val c = codes(out)
        assertTrue("upstream_text_not_mapped" in c)
        assertTrue("upstream_unknown_symbol_not_mapped" in c)
        assertTrue("upstream_measure_warning_not_mapped" in c)
    }

    @Test
    fun instructionTextProjectsToExpressionEvidenceWithoutGap() {
        val text = RecognitionText("expr-001", "instruction", "慢板 倾诉地 较自由", bbox, 0.9)
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(texts = listOf(text)),
        )))))
        val evidence = out.expressionTexts.single()
        assertEquals(0, evidence.pageIndex)
        assertEquals(0, evidence.systemIndex)
        assertEquals(0, evidence.measureInSystem)
        assertEquals(0, evidence.tickInMeasure)
        assertEquals("慢板 倾诉地 较自由", evidence.text)
        assertTrue("upstream_text_not_mapped" !in codes(out))
        // the source projection still keeps the literal upstream text
        assertEquals(listOf(text), out.pages[0].systems[0].measures[0].source.texts)
    }

    @Test
    fun multiPageMultiSystemAddressesStayInOriginalOrderWithoutReordering() {
        val out = S5UpstreamProjection.project(listOf(
            verifiedPage(0, listOf(listOf(measure(1, listOf(event("a"))), measure(2, listOf(event("b")))), listOf(measure(3, listOf(event("c")))))),
            verifiedPage(1, listOf(listOf(measure(0, listOf(event("d")))))),
        ))
        assertEquals(listOf(0, 1), out.pages.map { it.pageIndex })
        assertEquals(listOf(2, 1), out.pages.map { it.systems.size })
        assertEquals(listOf("1", "2", "3", "0"), out.mappedMeasures.map { it.displayNumber })
        assertEquals(listOf(Triple(0, 0, 0), Triple(0, 0, 1), Triple(0, 1, 0), Triple(1, 0, 0)),
            out.mappedMeasures.map { Triple(it.pageIndex, it.systemIndex, it.measureInSystem) })
        assertEquals(listOf("a", "b", "c", "d"), out.mappedEvents.map { it.localEventId })
        assertEquals(listOf("s5:p0:s0:e:a", "s5:p0:s0:e:b", "s5:p0:s1:e:c", "s5:p1:s0:e:d"),
            out.mappedEvents.map { S5StableIds.noteId(it.pageIndex, it.systemIndex, it.localEventId!!) })
        assertFalse("page_order_gap_or_duplicate" in codes(out))
    }

    @Test
    fun pageOrderGapOrDuplicateFailsClosedBeforeAnyMapping() {
        val gap = S5UpstreamProjection.project(listOf(verifiedPage(1)))
        assertTrue(gap.pages.isEmpty())
        assertTrue(gap.mappedMeasures.isEmpty())
        assertTrue(gap.mappedEvents.isEmpty())
        assertTrue("page_order_gap_or_duplicate" in codes(gap))

        val duplicate = S5UpstreamProjection.project(listOf(verifiedPage(0), verifiedPage(0)))
        assertTrue(duplicate.pages.isEmpty())
        assertTrue("page_order_gap_or_duplicate" in codes(duplicate))
    }

    @Test
    fun nullOrEmptyPagesAndManifestResultMismatchFailClosed() {
        val missing = S5UpstreamProjection.project(null)
        assertTrue("missing_verified_pages" in codes(missing))
        assertTrue(missing.mappedMeasures.isEmpty())

        val empty = S5UpstreamProjection.project(emptyList())
        assertTrue("verified_pages_required" in codes(empty))

        val base = verifiedPage()
        val wrongSystem = base.copy(result = base.result.copy(lines = listOf(base.result.lines[0].copy(systemId = "p000-s99"))))
        val out = S5UpstreamProjection.project(listOf(wrongSystem))
        assertTrue("manifest_result_line_mismatch" in codes(out))
        assertTrue(out.pages.isEmpty())

        val wrongPage = base.copy(result = base.result.copy(pageId = "p999"))
        assertTrue("page_identity_mismatch" in codes(S5UpstreamProjection.project(listOf(wrongPage))))
    }

    @Test
    fun duplicateEventIdKindRestConflictAndRestPitchAreNotSilentlyResolved() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(
                event(id = "dup"),
                event(id = "dup", duration = "1/8"),
                event(id = "r", kind = "note", rest = true, step = "C", alter = 0, octave = 4),
            )),
        )))))
        val c = codes(out)
        assertTrue("duplicate_event_id" in c)
        assertTrue("event_kind_rest_mismatch" in c)
        assertTrue("rest_has_pitch_fields" in c)
        // The conflicting source is retained (not overwritten) and marked as a rest.
        val rest = out.mappedEvents.last()
        assertTrue(rest.isRest)
        assertEquals(PitchStep.C, rest.step)
        assertEquals(3, out.mappedEvents.size)
    }

    @Test
    fun voiceBindingIsPerSourceStaffVoiceAndNeverGuessedAsInteger() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage(measuresBySystem = listOf(listOf(
            measure(events = listOf(
                event(id = "n1", staff = 1, voice = "upper"),
                event(id = "n2", staff = 1, voice = "upper"),
                event(id = "n3", staff = 2, voice = "lower"),
            )),
        )))))
        assertEquals(2, out.gaps.count { it.code == "missing_voice_binding" })
        assertTrue(out.mappedEvents.all { it.voice == null })
        assertTrue(out.gaps.any { it.path == "p0.s0.m0.e:n1.voice" })
        assertTrue(out.gaps.none { it.path == "p0.s0.m0.e:n2.voice" && it.code == "missing_voice_binding" })
    }

    @Test
    fun projectedPartialListsStillCannotProduceACandidateScore() {
        val out = S5UpstreamProjection.project(listOf(verifiedPage()))
        val candidate = S5CandidateScoreAssembler.assemble(
            S5Fixtures.context(),
            S5ScoreEvidence(
                measures = out.mappedMeasures,
                events = out.mappedEvents,
                ties = emptyList(),
                slurs = emptyList(),
                eventProperties = out.partialEventProperties,
                unresolvedItems = S5Fixtures.verified(),
            ),
        )
        assertFalse(candidate.admitted)
        assertNull(candidate.score)
        assertTrue(candidate.rejections.isNotEmpty())
    }

    @Test
    fun projectionIsDeterministicAndDoesNotMutateInputs() {
        val page = verifiedPage(measuresBySystem = listOf(listOf(measure(events = listOf(event(dots = 1))))))
        val before = page.toString()
        val a = S5UpstreamProjection.project(listOf(page))
        val b = S5UpstreamProjection.project(listOf(page))
        assertEquals(a, b)
        assertEquals(before, page.toString())
        assertEquals(S5UpstreamProjection.CONTEXT_NOT_ESTABLISHED, a.contextNotEstablished)
    }
}
