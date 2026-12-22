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
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.UnparsedNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * v64 Phase-B relation tests: explicit tie edges and slur declarations mapped from page/system-local
 * event references to global S5 note ids. No frozen Score/Event is constructed and the 30 v57
 * end-to-end tests remain unexecuted.
 */
class S5RelationSemanticsTest {
    private val guitar = Part("guitar", "Guitar", "classical_guitar", 1)
    private val gv = S5VoiceBinding("guitar", 0, 0)
    private val hash = "a".repeat(64)

    private fun context(slurs: List<Slur> = emptyList()): S5ScoreAssemblyContext {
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
            scoreId = "score-rel-001",
            scoreRevision = 1,
            meta = ScoreMeta(null, null, null, null, null),
            source = source,
            revisionHistory = S5VerifiedList(emptyList(), "host:new score has no earlier revisions"),
            tuning = S5TuningEvidence.NotMarkedInVerifiedScore,
            capo = 0,
            ticksPerQuarter = 480,
            parts = listOf(guitar),
            writtenToSoundingSemitonesByPart = mapOf("guitar" to 0),
            playbackMap = S5VerifiedPlayback(
                PlaybackStructure(emptyList(), emptyList(), emptyList()),
                "host:verified-no-repeats-voltas-jumps",
            ),
            slurs = if (slurs.isEmpty()) S5VerifiedList(slurs, "host:verified-no-slurs") else S5VerifiedList(slurs),
            tempoMap = S5VerifiedList(emptyList<TempoMark>(), "host:verified-none"),
            keySignatures = S5VerifiedList(emptyList<KeySignature>(), "host:verified-none"),
            timeSignatures = S5VerifiedList(emptyList<TimeSignature>(), "host:verified-none"),
            rehearsalMarks = S5VerifiedList(emptyList<RehearsalMark>(), "host:verified-none"),
            unparsedNodes = S5VerifiedList(emptyList<UnparsedNode>(), "host:verified-none"),
            harmonies = S5VerifiedList(emptyList<HarmonyMark>(), "host:verified-none"),
        )
    }

    private fun measure(page: Int = 0, system: Int = 0, ordinal: Int = 0) =
        S5MeasureEvidence(page, system, ordinal, "1", S5QuarterDuration(4), listOf(gv))

    private fun event(
        id: String,
        page: Int = 0,
        system: Int = 0,
        ordinal: Int = 0,
        onset: Int = 0,
        step: PitchStep = PitchStep.C,
        alter: Int = 0,
        octave: Int = 4,
        rest: Boolean = false,
    ) = S5EventEvidence(
        pageIndex = page, systemIndex = system, measureInSystem = ordinal, localEventId = id,
        voice = gv, onsetQuarters = S5QuarterDuration(onset.toLong()), durationQuarters = S5QuarterDuration(1),
        isRest = rest,
        step = if (rest) null else step,
        alter = if (rest) null else alter,
        octave = if (rest) null else octave,
        accidentalDisplay = S5PrintedFact.VerifiedNone,
    )

    private fun ref(id: String, page: Int = 0, system: Int = 0) = S5LocalNoteRef(page, system, id)

    private fun id(id: String, page: Int = 0, system: Int = 0) = S5StableIds.noteId(page, system, id)

    private fun resolve(
        ctx: S5ScoreAssemblyContext,
        measures: List<S5MeasureEvidence>,
        events: List<S5EventEvidence>,
        ties: List<S5TieEvidence>?,
        slurs: List<S5SlurEvidence>?,
    ) = S5RelationSemantics.resolve(ctx, measures, events, ties, slurs)

    private fun assertRejected(
        result: S5RelationResolutionResult,
        code: String,
    ) {
        assertFalse(result.admitted, "expected rejection $code")
        assertTrue(code in result.rejections.map { it.code }, "expected $code, got ${result.rejections}")
        assertEquals(emptyList(), result.slurs)
        assertEquals(emptyMap(), result.tieStates)
        assertEquals(emptyMap(), result.slurIdsByNoteId)
    }

    @Test
    fun crossPageTieChainProducesStatesForEveryEndpoint() {
        val measures = listOf(
            measure(page = 0, system = 0),
            measure(page = 0, system = 1),
            measure(page = 1, system = 0),
        )
        val events = listOf(
            event("a", page = 0, system = 0),
            event("b", page = 0, system = 1),
            event("c", page = 1, system = 0),
        )
        // Input order is deliberately reversed; chain validation follows canonical event order.
        val ties = listOf(
            S5TieEvidence("chain-1", ref("b", 0, 1), ref("c", 1, 0)),
            S5TieEvidence("chain-1", ref("a", 0, 0), ref("b", 0, 1)),
        )
        val result = resolve(context(), measures, events, ties, emptyList())
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(emptyList(), result.rejections)
        assertEquals(emptyList(), result.slurs)
        assertEquals(emptyMap(), result.slurIdsByNoteId)
        assertEquals(listOf(id("a"), id("b", 0, 1), id("c", 1, 0)), result.tieStates.keys.toList())
        assertEquals(com.guitarscore.contract.TieState(true, false, "chain-1"), result.tieStates[id("a")])
        assertEquals(com.guitarscore.contract.TieState(true, true, "chain-1"), result.tieStates[id("b", 0, 1)])
        assertEquals(com.guitarscore.contract.TieState(false, true, "chain-1"), result.tieStates[id("c", 1, 0)])
        // Repeat resolves identically.
        assertEquals(result, resolve(context(), measures, events, ties, emptyList()))
    }

    @Test
    fun explicitEmptyTieAndSlurEvidenceIsAcceptedButMissingEvidenceIsBlocked() {
        val measures = listOf(measure())
        val events = listOf(event("a"))
        val ok = resolve(context(), measures, events, emptyList(), emptyList())
        assertTrue(ok.admitted, ok.rejections.toString())
        assertEquals(emptyMap(), ok.tieStates)
        assertEquals(emptyMap(), ok.slurIdsByNoteId)
        assertEquals(emptyList(), ok.slurs)
        val noTies = resolve(context(), measures, events, null, emptyList())
        assertRejected(noTies, "missing_tie_evidence")
        val noSlurs = resolve(context(), measures, events, emptyList(), null)
        assertRejected(noSlurs, "missing_slur_evidence")
        val neither = resolve(context(), measures, events, null, null)
        assertFalse(neither.admitted)
        assertTrue(neither.rejections.map { it.code }.containsAll(listOf("missing_tie_evidence", "missing_slur_evidence")))
    }

    @Test
    fun tieRejectsDanglingMissingSelfRestWrongPitchReversedAndNoGroup() {
        val measures = listOf(measure(), measure(page = 1))
        val events = listOf(
            event("a", page = 0, onset = 0, step = PitchStep.C, octave = 4),
            event("b", page = 1, onset = 0, step = PitchStep.C, octave = 4),
        )
        val targetRef = ref("b", 1, 0)
        val sourceRef = ref("a", 0, 0)
        val cases = listOf<Triple<List<S5TieEvidence>, List<S5EventEvidence>, String>>(
            Triple(listOf(S5TieEvidence("g", sourceRef, ref("zzz", 1, 0))), events, "tie_endpoint_not_found"),
            Triple(listOf(S5TieEvidence("g", sourceRef, null)), events, "tie_endpoint_not_found"),
            Triple(listOf(S5TieEvidence("g", sourceRef, sourceRef)), events, "tie_self_reference"),
            Triple(listOf(S5TieEvidence("g", sourceRef, targetRef)), listOf(events[0], event("b", page = 1, rest = true)), "tie_endpoint_is_rest"),
            Triple(listOf(S5TieEvidence("g", sourceRef, targetRef)), listOf(events[0], event("b", page = 1, step = PitchStep.D)), "tie_written_pitch_mismatch"),
            Triple(listOf(S5TieEvidence("g", targetRef, sourceRef)), events, "tie_order_invalid"),
            Triple(listOf(S5TieEvidence(" ", sourceRef, targetRef)), events, "missing_tie_group_id"),
            Triple(listOf(S5TieEvidence("g", S5LocalNoteRef(-1, 0, "a"), targetRef)), events, "invalid_note_reference"),
            Triple(listOf(S5TieEvidence("g", S5LocalNoteRef(0, 0, "  "), targetRef)), events, "invalid_note_reference"),
        )
        for ((ties, ev, code) in cases) {
            val result = resolve(context(), measures, ev, ties, emptyList())
            assertRejected(result, code)
        }
    }

    @Test
    fun tieChainsRejectBreaksMultipleEdgesAndCrossGroupMiddle() {
        val measures = listOf(measure())
        val events = listOf(
            event("a", onset = 0),
            event("b", onset = 1),
            event("c", onset = 2),
            event("d", onset = 3),
        )
        val a = ref("a"); val b = ref("b"); val c = ref("c"); val d = ref("d")

        val broken = listOf(
            S5TieEvidence("g1", a, b),
            S5TieEvidence("g1", c, d),
        )
        assertRejected(resolve(context(), measures, events, broken, emptyList()), "tie_chain_broken")

        val twoOutgoing = listOf(
            S5TieEvidence("g1", a, b),
            S5TieEvidence("g2", a, c),
        )
        assertRejected(resolve(context(), measures, events, twoOutgoing, emptyList()), "tie_conflict")

        val twoIncoming = listOf(
            S5TieEvidence("g1", a, c),
            S5TieEvidence("g2", b, c),
        )
        assertRejected(resolve(context(), measures, events, twoIncoming, emptyList()), "tie_conflict")

        val crossGroupMiddle = listOf(
            S5TieEvidence("g1", a, b),
            S5TieEvidence("g2", b, c),
        )
        assertRejected(resolve(context(), measures, events, crossGroupMiddle, emptyList()), "tie_group_conflict")

        val separateChains = listOf(
            S5TieEvidence("g1", a, b),
            S5TieEvidence("g2", c, d),
        )
        val ok = resolve(context(), measures, events, separateChains, emptyList())
        assertTrue(ok.admitted, ok.rejections.toString())
        assertEquals(setOf(id("a"), id("b"), id("c"), id("d")), ok.tieStates.keys)
        assertEquals("g1", ok.tieStates.getValue(id("a")).tie_group_id)
        assertEquals("g2", ok.tieStates.getValue(id("d")).tie_group_id)
    }

    @Test
    fun slursMapBothEndpointsToGlobalIdsAndAttachIdsToBothEnds() {
        val fromId = id("a", 0, 0)
        val toId = id("b", 1, 0)
        val declared = listOf(Slur("sl-1", fromId, toId, SlurKind.HAMMER_ON))
        val measures = listOf(measure(page = 0, system = 0), measure(page = 1, system = 0))
        val events = listOf(
            event("a", page = 0, system = 0, step = PitchStep.C, octave = 4),
            event("b", page = 1, system = 0, step = PitchStep.D, octave = 4),
        )
        val evidence = listOf(S5SlurEvidence("sl-1", ref("a", 0, 0), ref("b", 1, 0), SlurKind.HAMMER_ON))
        val result = resolve(context(declared), measures, events, emptyList(), evidence)
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(declared, result.slurs)
        assertEquals(emptyMap(), result.tieStates)
        assertEquals(mapOf(fromId to listOf("sl-1"), toId to listOf("sl-1")), result.slurIdsByNoteId)
        // Slur and tie are carried in separate result structures; no tie state was created by a slur.
        assertTrue(result.tieStates.isEmpty())
        assertEquals(listOf("sl-1"), result.slurIdsByNoteId[fromId])
    }

    @Test
    fun slurRejectsMissingUnknownBadEndpointsKindIdAndDuplicates() {
        val measures = listOf(measure(), measure(page = 1))
        val events = listOf(
            event("a", page = 0, step = PitchStep.C, octave = 4),
            event("b", page = 1, step = PitchStep.D, octave = 4),
            event("c", page = 1, onset = 1, step = PitchStep.C, octave = 4),
        )
        val a = ref("a", 0, 0)
        val b = ref("b", 1, 0)
        val c = ref("c", 1, 0)
        val targetA = S5SlurEvidence("s", a, b, SlurKind.LEGATO)
        val cases = listOf(
            listOf(S5SlurEvidence("s", a, ref("zzz", 1, 0), SlurKind.LEGATO)) to "slur_endpoint_not_found",
            listOf(S5SlurEvidence("s", null, b, SlurKind.LEGATO)) to "slur_endpoint_not_found",
            listOf(S5SlurEvidence("s", a, a, SlurKind.LEGATO)) to "slur_self_reference",
            listOf(S5SlurEvidence("s", b, a, SlurKind.LEGATO)) to "slur_order_invalid",
            listOf(S5SlurEvidence("s", a, c, SlurKind.LEGATO)) to "slur_same_pitch",
            listOf(S5SlurEvidence("s", a, b, null)) to "missing_slur_kind",
            listOf(S5SlurEvidence(null, a, b, SlurKind.LEGATO)) to "missing_slur_id",
            listOf(S5SlurEvidence("  ", a, b, SlurKind.LEGATO)) to "missing_slur_id",
            listOf(targetA, S5SlurEvidence("s", a, c, SlurKind.LEGATO)) to "duplicate_slur_id",
            listOf(S5SlurEvidence("s", S5LocalNoteRef(0, -1, "a"), b, SlurKind.LEGATO)) to "invalid_note_reference",
        )
        for ((slurs, code) in cases) {
            val result = resolve(context(), measures, events, emptyList(), slurs)
            assertRejected(result, code)
        }
        val rest = listOf(events[0], event("b", page = 1, rest = true))
        assertRejected(resolve(context(), measures, rest, emptyList(), listOf(targetA)), "slur_endpoint_is_rest")
    }

    @Test
    fun slurDeclarationsMustExactlyMatchVerifiedContext() {
        val measures = listOf(measure(), measure(page = 1))
        val events = listOf(
            event("a", page = 0, step = PitchStep.C, octave = 4),
            event("b", page = 1, step = PitchStep.D, octave = 4),
        )
        val a = ref("a", 0, 0)
        val b = ref("b", 1, 0)
        val fromId = id("a", 0, 0)
        val toId = id("b", 1, 0)
        val evidence = listOf(S5SlurEvidence("sl-1", a, b, SlurKind.LEGATO))

        // Evidence has a verified slur but context says none.
        assertRejected(resolve(context(), measures, events, emptyList(), evidence), "slur_context_mismatch")
        // Context declares a slur but the page evidence says none.
        val declared = listOf(Slur("sl-1", fromId, toId, SlurKind.LEGATO))
        assertRejected(resolve(context(declared), measures, events, emptyList(), emptyList()), "slur_context_mismatch")
        // Same id/endpoints but a different kind must not silently pass.
        val wrongKind = listOf(Slur("sl-1", fromId, toId, SlurKind.HAMMER_ON))
        assertRejected(resolve(context(wrongKind), measures, events, emptyList(), evidence), "slur_context_mismatch")
        // Extra declaration in context is also a conflict.
        val extra = declared + Slur("sl-2", fromId, toId, SlurKind.LEGATO)
        assertRejected(resolve(context(extra), measures, events, emptyList(), evidence), "slur_context_mismatch")
        // Ordering of the verified list is not semantic; same canonical set passes.
        val listOfTwo = listOf(
            S5SlurEvidence("sl-2", a, b, SlurKind.HAMMER_ON),
            S5SlurEvidence("sl-1", a, b, SlurKind.LEGATO),
        )
        val ctxTwo = listOf(
            Slur("sl-1", fromId, toId, SlurKind.LEGATO),
            Slur("sl-2", fromId, toId, SlurKind.HAMMER_ON),
        )
        val ok = resolve(context(ctxTwo), measures, events, emptyList(), listOfTwo)
        assertTrue(ok.admitted, ok.rejections.toString())
        assertEquals(listOf("sl-1", "sl-2"), ok.slurs.map { it.slur_id })
        assertEquals(listOf("sl-1", "sl-2"), ok.slurIdsByNoteId[fromId])
        assertEquals(listOf("sl-1", "sl-2"), ok.slurIdsByNoteId[toId])
    }

    @Test
    fun phaseAResolvedTuningDoesNotChangeRelationSemantics() {
        // Relations use the already resolved written→sounding values; tuning evidence itself does not
        // add an undocumented offset. A declared open-G tuning is compared as-is and never re-defaulted.
        val custom = Tuning(
            version = com.guitarscore.contract.MODEL_VERSION,
            tuning_id = "score_marked_open_g",
            name = "Open G",
            strings = listOf(
                com.guitarscore.contract.StringTuning(1, 62, "D4", "1 D"),
                com.guitarscore.contract.StringTuning(2, 59, "B3", "2 B"),
                com.guitarscore.contract.StringTuning(3, 55, "G3", "3 G"),
                com.guitarscore.contract.StringTuning(4, 50, "D3", "4 D"),
                com.guitarscore.contract.StringTuning(5, 43, "G2", "5 G"),
                com.guitarscore.contract.StringTuning(6, 38, "D2", "6 D"),
            ),
        )
        val ctxCustom = context().copy(tuning = S5TuningEvidence.Declared(custom))
        val measures = listOf(measure())
        val events = listOf(event("a", onset = 0), event("b", onset = 1, step = PitchStep.D))
        val ties = listOf(S5TieEvidence("g", ref("a"), ref("b")))
        // C4 vs D4 are different written pitches; the declared tuning does not make this a valid tie.
        assertRejected(resolve(ctxCustom, measures, events, ties, emptyList()), "tie_written_pitch_mismatch")
        assertEquals(custom, S5ContextAdmission.check(ctxCustom).resolvedTuning)
    }
}
