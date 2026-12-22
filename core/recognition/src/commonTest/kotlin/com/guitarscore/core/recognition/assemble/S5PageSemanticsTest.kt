package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RawAsset
import com.guitarscore.contract.RawAssetKind
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.UnparsedNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v63 Phase-B component tests (measure scheduling, exact ticks, pitch conversion, printed facts and
 * stable ids). They are not the 30 v57/S5CTX end-to-end assembly tests: no Score is constructed here.
 */
class S5PageSemanticsTest {
    private val guitar = Part("guitar", "Guitar", "classical_guitar", 1)
    private val piano = Part("piano", "Piano", "piano", 2)
    private val gv = S5VoiceBinding("guitar", 0, 0)
    private val pv = S5VoiceBinding("piano", 1, 0)

    private fun context(
        tpq: Int = 480,
        capo: Int = 0,
        parts: List<Part> = listOf(guitar),
        offsets: Map<String, Int>? = null,
    ): S5ScoreAssemblyContext {
        val hash = "a".repeat(64)
        val source = ScoreSource(
            provenance = SourceProvenance.OMR,
            type = SourceType.IMAGE,
            source_file_ref = "file:///score/page-001.png",
            musicxml_version = null,
            raw_assets = listOf(
                RawAsset("asset-1", RawAssetKind.ORIGINAL, "file:///score/page-001.png", hash, 2480, 3508),
            ),
        )
        return S5ScoreAssemblyContext(
            scoreId = "score-001",
            scoreRevision = 1,
            meta = ScoreMeta(null, null, null, null, null),
            source = source,
            revisionHistory = S5VerifiedList(emptyList(), "host:new score has no earlier revisions"),
            tuning = S5TuningEvidence.NotMarkedInVerifiedScore,
            capo = capo,
            ticksPerQuarter = tpq,
            parts = parts,
            writtenToSoundingSemitonesByPart = offsets ?: parts.associate { it.part_id to 0 },
            playbackMap = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), emptyList()), "host:verified-none"),
            slurs = S5VerifiedList(emptyList<Slur>(), "host:verified-none"),
            tempoMap = S5VerifiedList(emptyList<TempoMark>(), "host:verified-none"),
            keySignatures = S5VerifiedList(emptyList<KeySignature>(), "host:verified-none"),
            timeSignatures = S5VerifiedList(emptyList<TimeSignature>(), "host:verified-none"),
            rehearsalMarks = S5VerifiedList(emptyList<RehearsalMark>(), "host:verified-none"),
            unparsedNodes = S5VerifiedList(emptyList<UnparsedNode>(), "host:verified-none"),
            harmonies = S5VerifiedList(emptyList<HarmonyMark>(), "host:verified-none"),
        )
    }

    private fun measure(
        page: Int = 0,
        system: Int = 0,
        ordinal: Int = 0,
        number: String? = "1",
        duration: S5QuarterDuration? = S5QuarterDuration(4),
        voices: List<S5VoiceBinding>? = listOf(gv),
    ) = S5MeasureEvidence(page, system, ordinal, number, duration, voices)

    private fun event(
        id: String? = "n1",
        page: Int = 0,
        system: Int = 0,
        ordinal: Int = 0,
        voice: S5VoiceBinding? = gv,
        onset: S5QuarterDuration? = S5QuarterDuration(0),
        duration: S5QuarterDuration? = S5QuarterDuration(1),
        grace: Boolean = false,
        rest: Boolean = false,
        step: PitchStep? = PitchStep.C,
        alter: Int? = 0,
        octave: Int? = 4,
        display: S5PrintedFact<AccidentalDisplay>? = S5PrintedFact.VerifiedNone,
        chord: String? = null,
        beam: String? = null,
    ) = S5EventEvidence(
        pageIndex = page, systemIndex = system, measureInSystem = ordinal, localEventId = id,
        voice = voice, onsetQuarters = onset, durationQuarters = duration,
        isGrace = grace, isRest = rest, step = step, alter = alter, octave = octave,
        accidentalDisplay = display, localChordId = chord, localBeamGroupId = beam,
    )

    private fun resolve(
        ctx: S5ScoreAssemblyContext = context(),
        measures: List<S5MeasureEvidence>? = listOf(measure()),
        events: List<S5EventEvidence>?,
    ) = S5PageSemantics.resolveEvents(ctx, measures, events)

    @Test
    fun scheduleAssignsContinuousAddressesTicksAndExplicitDisplayNumbers() {
        val measures = listOf(
            measure(page = 0, system = 0, ordinal = 0, number = "0", duration = S5QuarterDuration(1, 2)),
            measure(page = 0, system = 0, ordinal = 1, number = "1", duration = S5QuarterDuration(4)),
            measure(page = 0, system = 0, ordinal = 2, number = "1", duration = S5QuarterDuration(4)),
            measure(page = 0, system = 1, ordinal = 0, number = "2", duration = S5QuarterDuration(3, 2)),
            measure(page = 1, system = 0, ordinal = 0, number = "3", duration = S5QuarterDuration(1)),
        )
        val result = S5PageSemantics.scheduleMeasures(context(), measures)
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(listOf(0, 1, 2, 3, 4), result.measures.map { it.measureIndex })
        assertEquals(listOf(0L, 240L, 2160L, 4080L, 4800L), result.measures.map { it.startTick })
        assertEquals(listOf(240L, 1920L, 1920L, 720L, 480L), result.measures.map { it.durationTicks })
        assertEquals(listOf("0", "1", "1", "2", "3"), result.measures.map { it.number })
        // Display names are supplied printed facts; the repeated "1" does not collide with address.
        assertEquals(4, result.measures[4].measureIndex)
        assertEquals(listOf(0, 0, 0, 0, 1), result.measures.map { it.pageIndex })
    }

    @Test
    fun scheduleRejectsMissingNegativeRoundedAndOverflowingDurations() {
        val badDurations = listOf(
            null to "missing_rational",
            S5QuarterDuration(0) to "zero_duration",
            S5QuarterDuration(4, 0) to "invalid_rational_denominator",
            S5QuarterDuration(-1, 2) to "negative_duration",
            S5QuarterDuration(1, 7) to "tick_not_integral",
            S5QuarterDuration(Long.MAX_VALUE, 1) to "tick_overflow",
        )
        for ((duration, code) in badDurations) {
            val result = S5PageSemantics.scheduleMeasures(context(), listOf(measure(duration = duration)))
            assertFalse(result.admitted, "duration=$duration should fail")
            assertEquals(emptyList(), result.measures)
            assertTrue(code in result.rejections.map { it.code }, "expected $code, got ${result.rejections}")
            assertTrue(result.rejections.all { it.field.startsWith("measures[0]") })
        }
        // The same rational is accepted or rejected by the explicit TPQ, never by an automatic TPQ switch.
        assertTrue(S5PageSemantics.scheduleMeasures(context(tpq = 480), listOf(measure(duration = S5QuarterDuration(1, 3)))).admitted)
        val at100 = S5PageSemantics.scheduleMeasures(context(tpq = 100), listOf(measure(duration = S5QuarterDuration(1, 3))))
        assertFalse(at100.admitted)
        assertEquals(listOf("tick_not_integral"), at100.rejections.map { it.code })
        assertEquals(emptyList(), at100.measures)
    }

    @Test
    fun scheduleRejectsGapsReorderingAndMissingDisplayNumbers() {
        val cases = listOf(
            listOf(measure(page = 1)),
            listOf(measure(system = 1)),
            listOf(measure(ordinal = 1)),
            listOf(measure(), measure(ordinal = 2)),
            listOf(measure(), measure(system = 1, ordinal = 1)),
            listOf(measure(), measure(page = 1, system = 1)),
            listOf(measure(), measure()),
            listOf(measure(), measure(ordinal = 1), measure(ordinal = 0)),
        )
        for (measures in cases) {
            val result = S5PageSemantics.scheduleMeasures(context(), measures)
            assertFalse(result.admitted, "measures=$measures should fail")
            assertEquals(emptyList(), result.measures)
            assertTrue("measure_order_gap_or_duplicate" in result.rejections.map { it.code }, result.rejections.toString())
        }
        val missing = S5PageSemantics.scheduleMeasures(context(), listOf(measure(number = null)))
        assertEquals(listOf("missing_measure_number"), missing.rejections.map { it.code })
        assertEquals(emptyList(), missing.measures)
        val blank = S5PageSemantics.scheduleMeasures(context(), listOf(measure(number = "  ")))
        assertEquals(listOf("missing_measure_number"), blank.rejections.map { it.code })
    }

    @Test
    fun scheduleRequiresExplicitVerbMatchesAndValidVoiceBindings() {
        val missing = S5PageSemantics.scheduleMeasures(context(), listOf(measure(voices = null)))
        assertEquals(listOf("missing_voice_bindings"), missing.rejections.map { it.code })
        val empty = S5PageSemantics.scheduleMeasures(context(), listOf(measure(voices = emptyList())))
        assertEquals(listOf("voice_bindings_required"), empty.rejections.map { it.code })
        val unknownPart = S5PageSemantics.scheduleMeasures(context(), listOf(measure(voices = listOf(S5VoiceBinding("harp", 0, 0)))))
        assertEquals(listOf("voice_part_unknown"), unknownPart.rejections.map { it.code })
        val badStaff = S5PageSemantics.scheduleMeasures(context(parts = listOf(piano)), listOf(measure(voices = listOf(S5VoiceBinding("piano", 2, 0)))))
        assertEquals(listOf("voice_staff_out_of_range"), badStaff.rejections.map { it.code })
        val negativeVoice = S5PageSemantics.scheduleMeasures(context(), listOf(measure(voices = listOf(S5VoiceBinding("guitar", 0, -1)))))
        assertEquals(listOf("invalid_voice_index"), negativeVoice.rejections.map { it.code })
        val duplicate = S5PageSemantics.scheduleMeasures(context(), listOf(measure(voices = listOf(gv, gv))))
        assertEquals(listOf("duplicate_voice_binding"), duplicate.rejections.map { it.code })
        val ok = S5PageSemantics.scheduleMeasures(context(parts = listOf(guitar, piano)), listOf(measure(voices = listOf(gv, pv))))
        assertTrue(ok.admitted, ok.rejections.toString())
    }

    @Test
    fun eventTicksAreExactAndNeverRounded() {
        val events = listOf(
            event(id = "whole", onset = S5QuarterDuration(0), duration = S5QuarterDuration(3, 2)),
            event(id = "third", onset = S5QuarterDuration(1, 3), duration = S5QuarterDuration(1, 3)),
            event(id = "fifth", onset = S5QuarterDuration(2, 1), duration = S5QuarterDuration(1, 5)),
        )
        val result = resolve(events = events)
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(listOf("whole", "third", "fifth"), result.events.map { it.localEventId })
        assertEquals(listOf(0L, 160L, 960L), result.events.map { it.onsetTick })
        assertEquals(listOf(720L, 160L, 96L), result.events.map { it.durationTick })

        val roundedDown = resolve(events = listOf(event(duration = S5QuarterDuration(1, 7))))
        assertFalse(roundedDown.admitted)
        assertEquals(listOf("tick_not_integral"), roundedDown.rejections.map { it.code })
        assertEquals(emptyList(), roundedDown.events)

        val onsetRounded = resolve(events = listOf(event(onset = S5QuarterDuration(1, 7))))
        assertEquals(listOf("tick_not_integral"), onsetRounded.rejections.map { it.code })
        assertEquals(emptyList(), onsetRounded.events)

        val tpq100 = resolve(ctx = context(tpq = 100), events = listOf(event(duration = S5QuarterDuration(1, 3))))
        assertEquals(listOf("tick_not_integral"), tpq100.rejections.map { it.code })
        assertEquals(emptyList(), tpq100.events)
    }

    @Test
    fun graceNotesRequireExplicitZeroDuration() {
        val grace = resolve(events = listOf(event(id = "g", grace = true, duration = S5QuarterDuration(0, 7))))
        assertTrue(grace.admitted, grace.rejections.toString())
        assertEquals(0L, grace.events.single().durationTick)
        assertTrue(grace.events.single().isGrace)

        val nonzero = resolve(events = listOf(event(grace = true, duration = S5QuarterDuration(1, 4))))
        assertEquals(listOf("grace_duration_not_zero"), nonzero.rejections.map { it.code })
        assertEquals(emptyList(), nonzero.events)

        val missing = resolve(events = listOf(event(grace = true, duration = null)))
        assertEquals(listOf("missing_duration"), missing.rejections.map { it.code })

        val zeroOrdinary = resolve(events = listOf(event(duration = S5QuarterDuration(0))))
        assertEquals(listOf("zero_duration"), zeroOrdinary.rejections.map { it.code })

        val graceRest = resolve(events = listOf(event(grace = true, rest = true, duration = S5QuarterDuration(0), step = null, alter = null, octave = null)))
        assertTrue("rest_cannot_be_grace" in graceRest.rejections.map { it.code })
    }

    @Test
    fun soundingPitchUsesExplicitPartOffsetAndCapoExactlyOnce() {
        val ctx = context(capo = 2, parts = listOf(guitar, piano), offsets = mapOf("guitar" to -12, "piano" to 0))
        val events = listOf(
            event(id = "g", voice = gv, onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
            event(id = "p", voice = pv, onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
        )
        val result = resolve(ctx = ctx, measures = listOf(measure(voices = listOf(gv, pv))), events = events)
        assertTrue(result.admitted, result.rejections.toString())
        val g = result.events.single { it.localEventId == "g" }
        val p = result.events.single { it.localEventId == "p" }
        assertEquals(60, g.writtenMidi)
        assertEquals(50, g.soundingMidi) // 60 - 12 + 2, not 60 - 12 - 12 + 2 + 2
        assertEquals("C4", g.pitchName)
        assertEquals("guitar", g.partId)
        assertEquals(0, g.staffIndex)
        assertEquals(62, p.soundingMidi) // written 60 + 0 + 2
        assertEquals("piano", p.partId)
        assertEquals(1, p.staffIndex)
    }

    @Test
    fun writtenPitchNameKeepsSpellingAndNeverComesFromSoundingMidi() {
        val ctx = context()
        val events = listOf(
            event(id = "bSharp", onset = S5QuarterDuration(0), step = PitchStep.B, alter = 1, octave = 3, display = S5PrintedFact.Present(AccidentalDisplay.SHARP)),
            event(id = "fSharp", onset = S5QuarterDuration(1), step = PitchStep.F, alter = 1, octave = 4, display = S5PrintedFact.Present(AccidentalDisplay.SHARP)),
            event(id = "cDouble", onset = S5QuarterDuration(2), step = PitchStep.C, alter = 2, octave = 4, display = S5PrintedFact.Present(AccidentalDisplay.DOUBLE_SHARP)),
            event(id = "bDoubleFlat", onset = S5QuarterDuration(3), step = PitchStep.B, alter = -2, octave = 3, display = S5PrintedFact.Present(AccidentalDisplay.DOUBLE_FLAT)),
            event(id = "lowD", onset = S5QuarterDuration(4), step = PitchStep.D, alter = 0, octave = -1, display = S5PrintedFact.VerifiedNone),
        )
        val result = resolve(ctx = ctx, measures = listOf(measure(duration = S5QuarterDuration(8))), events = events)
        assertTrue(result.admitted, result.rejections.toString())
        val byId = result.events.associateBy { it.localEventId }
        assertEquals(60, byId.getValue("bSharp").writtenMidi)
        assertEquals(60, byId.getValue("bSharp").soundingMidi)
        assertEquals("B#3", byId.getValue("bSharp").pitchName)
        assertEquals("F#4", byId.getValue("fSharp").pitchName)
        assertEquals("C##4", byId.getValue("cDouble").pitchName)
        assertEquals("Bbb3", byId.getValue("bDoubleFlat").pitchName)
        assertEquals("D-1", byId.getValue("lowD").pitchName)
        assertEquals(2, byId.getValue("lowD").soundingMidi)
    }

    @Test
    fun outOfRangeOrIncompletePitchIsRejectedWithoutPartialEvents() {
        val ctxLow = context(offsets = mapOf("guitar" to -60))
        val outLow = resolve(ctx = ctxLow, events = listOf(event(id = "ok", onset = S5QuarterDuration(0)), event(id = "low", onset = S5QuarterDuration(1), step = PitchStep.C, alter = 0, octave = 3)))
        assertFalse(outLow.admitted)
        assertTrue("sounding_pitch_out_of_range" in outLow.rejections.map { it.code })
        assertEquals(emptyList(), outLow.events)
        val stillInRange = resolve(ctx = ctxLow, events = listOf(event()))
        assertTrue(stillInRange.admitted, stillInRange.rejections.toString())
        assertEquals(0, stillInRange.events.single().soundingMidi)

        val ctxHigh = context(offsets = mapOf("guitar" to 60))
        val outHigh = resolve(ctx = ctxHigh, events = listOf(event(step = PitchStep.C, alter = 0, octave = 5)))
        assertTrue("sounding_pitch_out_of_range" in outHigh.rejections.map { it.code })
        assertEquals(emptyList(), outHigh.events)

        val badOctave = resolve(events = listOf(event(octave = 10)))
        assertTrue("written_pitch_out_of_range" in badOctave.rejections.map { it.code })
        val badAlter = resolve(events = listOf(event(alter = 3)))
        assertTrue("written_pitch_out_of_range" in badAlter.rejections.map { it.code })
        val missingStep = resolve(events = listOf(event(step = null)))
        assertTrue("missing_written_pitch" in missingStep.rejections.map { it.code })
        val missingAlter = resolve(events = listOf(event(alter = null)))
        assertTrue("missing_written_pitch" in missingAlter.rejections.map { it.code })
    }

    @Test
    fun printedAccidentalFactsAreRequiredAndNeverInferredOrRewritten() {
        val implicitSharp = resolve(events = listOf(event(alter = 1, display = S5PrintedFact.VerifiedNone)))
        assertTrue(implicitSharp.admitted, implicitSharp.rejections.toString())
        assertNull(implicitSharp.events.single().accidentalDisplay)
        assertEquals(1, implicitSharp.events.single().alter)

        val printedSharp = resolve(events = listOf(event(alter = 1, display = S5PrintedFact.Present(AccidentalDisplay.SHARP))))
        assertTrue(printedSharp.admitted, printedSharp.rejections.toString())
        assertEquals(AccidentalDisplay.SHARP, printedSharp.events.single().accidentalDisplay)
        assertEquals(1, printedSharp.events.single().alter)

        val natural = resolve(events = listOf(event(alter = 0, display = S5PrintedFact.Present(AccidentalDisplay.NATURAL))))
        assertTrue(natural.admitted, natural.rejections.toString())
        assertEquals(AccidentalDisplay.NATURAL, natural.events.single().accidentalDisplay)

        val mismatch = resolve(events = listOf(event(alter = 0, display = S5PrintedFact.Present(AccidentalDisplay.SHARP), id = "n1"), event(id = "n2")))
        assertFalse(mismatch.admitted)
        assertTrue("printed_accidental_alter_mismatch" in mismatch.rejections.map { it.code })
        assertEquals(emptyList(), mismatch.events)
        assertEquals(1, mismatch.rejections.size) // exactly the mismatch, not a second silent rewrite

        val missingField = resolve(events = listOf(event(display = null)))
        assertEquals(listOf("missing_printed_fact"), missingField.rejections.map { it.code })
        val unproven = resolve(events = listOf(event(display = S5PrintedFact.Missing)))
        assertEquals(listOf("unproven_printed_fact"), unproven.rejections.map { it.code })
        val restWithSign = resolve(events = listOf(event(rest = true, step = null, alter = null, octave = null, display = S5PrintedFact.Present(AccidentalDisplay.SHARP))))
        assertTrue("rest_has_printed_accidental" in restWithSign.rejections.map { it.code })
    }

    @Test
    fun restsRequireAllPitchFieldsNullAndVerifiedNoDisplay() {
        val rest = event(id = "r", rest = true, step = null, alter = null, octave = null, display = S5PrintedFact.VerifiedNone)
        val ok = resolve(events = listOf(rest))
        assertTrue(ok.admitted, ok.rejections.toString())
        val r = ok.events.single()
        assertTrue(r.isRest)
        assertNull(r.pitchName)
        assertNull(r.writtenMidi)
        assertNull(r.soundingMidi)
        assertNull(r.step)
        assertNull(r.accidentalDisplay)

        val withSpelling = resolve(events = listOf(rest.copy(step = PitchStep.C)))
        assertTrue("rest_has_spelling" in withSpelling.rejections.map { it.code })
        val missingFact = resolve(events = listOf(rest.copy(accidentalDisplay = null)))
        assertEquals(listOf("missing_printed_fact"), missingFact.rejections.map { it.code })
        val unprovenFact = resolve(events = listOf(rest.copy(accidentalDisplay = S5PrintedFact.Missing)))
        assertEquals(listOf("unproven_printed_fact"), unprovenFact.rejections.map { it.code })
    }

    @Test
    fun globalIdsAreStableNamespacedAndReferencesAreRewritten() {
        val ctx = context()
        val measures = listOf(
            measure(page = 0, system = 0, ordinal = 0),
            measure(page = 0, system = 1, ordinal = 0),
            measure(page = 1, system = 0, ordinal = 0),
        )
        val events = listOf(
            event(id = "n1", page = 0, system = 0, ordinal = 0, chord = "c1", beam = "b1"),
            event(id = "n1", page = 0, system = 1, ordinal = 0, voice = gv),
            event(id = "n1", page = 1, system = 0, ordinal = 0, voice = gv),
        )
        val result = resolve(ctx = ctx, measures = measures, events = events)
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(
            listOf("s5:p0:s0:e:n1", "s5:p0:s1:e:n1", "s5:p1:s0:e:n1"),
            result.events.map { it.noteId },
        )
        assertEquals(3, result.events.map { it.noteId }.toSet().size)
        val first = result.events.single { it.pageIndex == 0 && it.systemIndex == 0 }
        assertEquals(S5StableIds.chordId(0, 0, "c1"), first.chordId)
        assertEquals(S5StableIds.beamGroupId(0, 0, "b1"), first.beamGroupId)
        assertEquals("s5:p0:s0:c:c1", first.chordId)
        assertEquals("s5:p0:s0:b:b1", first.beamGroupId)
        assertFalse(first.chordId == "c1")
        assertFalse(first.beamGroupId == "b1")
        // Same evidence and context produce equal output twice.
        assertEquals(result, resolve(ctx = ctx, measures = measures, events = events))

        val duplicate = resolve(events = listOf(event(id = "n1", ordinal = 0), event(id = "n1", ordinal = 1)), measures = listOf(measure(), measure(ordinal = 1)))
        assertTrue("duplicate_local_event_id" in duplicate.rejections.map { it.code })
        assertEquals(emptyList(), duplicate.events)
        val blank = resolve(events = listOf(event(id = " ")))
        assertEquals(listOf("missing_local_event_id"), blank.rejections.map { it.code })
        val blankChord = resolve(events = listOf(event(chord = "")))
        assertEquals(listOf("invalid_local_chord_id"), blankChord.rejections.map { it.code })
        val blankBeam = resolve(events = listOf(event(beam = "  ")))
        assertEquals(listOf("invalid_local_beam_group_id"), blankBeam.rejections.map { it.code })
    }

    @Test
    fun eventsAreSortedPerMeasureAndVoiceByOnsetThenGlobalNoteId() {
        val events = listOf(
            event(id = "nB", onset = S5QuarterDuration(1), duration = S5QuarterDuration(1)),
            event(id = "nC", onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
            event(id = "nA", onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
        )
        val result = resolve(events = events)
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(listOf("nA", "nC", "nB"), result.events.map { it.localEventId })
        assertEquals(listOf(0L, 0L, 480L), result.events.map { it.onsetTick })
    }

    @Test
    fun eventsMustResolveToAKnownMeasureAndBoundVoiceWithinThatMeasure() {
        val noMeasure = resolve(measures = listOf(measure(ordinal = 0)), events = listOf(event(ordinal = 1)))
        assertTrue("event_measure_not_found" in noMeasure.rejections.map { it.code })
        assertEquals(emptyList(), noMeasure.events)

        val unbound = resolve(measures = listOf(measure(voices = listOf(S5VoiceBinding("guitar", 0, 0)))), events = listOf(event(voice = S5VoiceBinding("guitar", 0, 1))))
        assertTrue("unbound_or_unknown_voice" in unbound.rejections.map { it.code })
        val noVoice = resolve(events = listOf(event(voice = null)))
        assertTrue("missing_voice_binding" in noVoice.rejections.map { it.code })

        val afterEnd = resolve(events = listOf(event(onset = S5QuarterDuration(5))))
        assertTrue("event_onset_outside_measure" in afterEnd.rejections.map { it.code })
        val overflow = resolve(events = listOf(event(onset = S5QuarterDuration(3), duration = S5QuarterDuration(2))))
        assertTrue("event_exceeds_measure" in overflow.rejections.map { it.code })
        assertEquals(emptyList(), overflow.events)
    }

    @Test
    fun missingEvidenceAndUnadmittedContextFailClosed() {
        val noMeasures = S5PageSemantics.scheduleMeasures(context(), null)
        assertEquals(listOf("missing_measure_evidence"), noMeasures.rejections.map { it.code })
        val emptyMeasures = S5PageSemantics.scheduleMeasures(context(), emptyList())
        assertEquals(listOf("measures_required"), emptyMeasures.rejections.map { it.code })
        val noEvents = resolve(events = null)
        assertEquals(listOf("missing_event_evidence"), noEvents.rejections.map { it.code })
        assertEquals(emptyList(), noEvents.events)

        val bare = S5ScoreAssemblyContext()
        val fromBare = S5PageSemantics.scheduleMeasures(bare, listOf(measure()))
        assertFalse(fromBare.admitted)
        assertTrue("missing_or_unproven_context" in fromBare.rejections.map { it.code })
        assertEquals(emptyList(), fromBare.measures)
        val eventsFromBare = S5PageSemantics.resolveEvents(bare, listOf(measure()), listOf(event()))
        assertFalse(eventsFromBare.admitted)
        assertEquals(emptyList(), eventsFromBare.events)
        assertTrue(eventsFromBare.rejections.isNotEmpty())
    }
}
