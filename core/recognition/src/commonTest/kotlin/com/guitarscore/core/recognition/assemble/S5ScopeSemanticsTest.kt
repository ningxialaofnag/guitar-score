package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RawAsset
import com.guitarscore.contract.RawAssetKind
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.RevisionEntry
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.Volta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * v64 Phase-B scope tests for explicit playback/marker facts and the lossless ledger shape. They do
 * not construct a Score; the 30 v57 end-to-end tests remain unexecuted.
 */
class S5ScopeSemanticsTest {
    private val guitar = Part("guitar", "Guitar", "classical_guitar", 1)
    private val gv = S5VoiceBinding("guitar", 0, 0)
    private val hash = "a".repeat(64)

    private val measures = listOf(
        S5MeasureEvidence(0, 0, 0, "1", S5QuarterDuration(4), listOf(gv)),
        S5MeasureEvidence(0, 0, 1, "2", S5QuarterDuration(4), listOf(gv)),
        S5MeasureEvidence(1, 0, 0, "3", S5QuarterDuration(2), listOf(gv)),
    )

    private fun <T> verified(items: List<T>) = S5VerifiedList(items, "host:verified-explicit-facts")

    private fun context(
        playback: PlaybackStructure = PlaybackStructure(emptyList(), emptyList(), emptyList()),
        tempo: List<TempoMark> = emptyList(),
        keys: List<KeySignature> = emptyList(),
        times: List<TimeSignature> = emptyList(),
        rehearsals: List<RehearsalMark> = emptyList(),
        harmonies: List<HarmonyMark> = emptyList(),
        unparsed: List<UnparsedNode> = emptyList(),
    ): S5ScoreAssemblyContext {
        val source = ScoreSource(
            provenance = SourceProvenance.OMR,
            type = SourceType.IMAGE,
            source_file_ref = "file:///score/page-001.png",
            musicxml_version = null,
            raw_assets = listOf(RawAsset("asset-1", RawAssetKind.ORIGINAL, "file:///score/page-001.png", hash, 2480, 3508)),
        )
        return S5ScoreAssemblyContext(
            scoreId = "score-scope-001",
            scoreRevision = 1,
            meta = ScoreMeta(null, null, null, null, null),
            source = source,
            revisionHistory = verified(emptyList<RevisionEntry>()),
            tuning = S5TuningEvidence.NotMarkedInVerifiedScore,
            capo = 0,
            ticksPerQuarter = 480,
            parts = listOf(guitar),
            writtenToSoundingSemitonesByPart = mapOf("guitar" to 0),
            playbackMap = S5VerifiedPlayback(playback, "host:verified-playback"),
            slurs = verified(emptyList<Slur>()),
            tempoMap = verified(tempo),
            keySignatures = verified(keys),
            timeSignatures = verified(times),
            rehearsalMarks = verified(rehearsals),
            unparsedNodes = verified(unparsed),
            harmonies = verified(harmonies),
        )
    }

    private fun check(
        ctx: S5ScoreAssemblyContext = context(),
        ms: List<S5MeasureEvidence> = measures,
    ) = S5ScopeSemantics.validate(ctx, ms)

    private fun assertRejected(result: S5ScopeValidationResult, code: String) {
        assertFalse(result.admitted, "expected rejection $code")
        assertTrue(code in result.rejections.map { it.code }, "expected $code, got ${result.rejections}")
    }

    private fun tempo(measure: Int, tick: Long = 0, bpm: Double = 120.0) =
        TempoMark(measure, tick, bpm, null)

    private fun harmony(measure: Int, tick: Long = 0) =
        HarmonyMark(measure, tick, "C", PitchStep.C, 0, "major")

    private fun node(id: String = "node-1", order: Int = 0, raw: String = "<raw><x/></raw>") =
        UnparsedNode(id, "/score", order, "image", raw, "unmapped text")

    @Test
    fun explicitEmptyFactsPassAndMeasureCountIsReported() {
        val result = check()
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(emptyList(), result.rejections)
        assertEquals(3, result.measureCount)
    }

    @Test
    fun validPlaybackStructurePassesWhenAllTargetsExist() {
        val playback = PlaybackStructure(
            repeats = listOf(Repeat(0, 1, 2)),
            voltas = listOf(Volta("v1", 1, 0, 0), Volta("v1", 2, 1, 1)),
            jumps = listOf(
                Jump(JumpKind.DC, from_measure_index = 2, target_measure_index = 0, fine_measure_index = 2, coda_measure_index = null),
                Jump(JumpKind.TO_CODA, from_measure_index = 1, target_measure_index = 2, fine_measure_index = null, coda_measure_index = null),
                Jump(JumpKind.FINE, from_measure_index = 2, target_measure_index = null, fine_measure_index = null, coda_measure_index = null),
            ),
        )
        val result = check(context(playback = playback))
        assertTrue(result.admitted, result.rejections.toString())
        assertEquals(3, result.measureCount)
    }

    @Test
    fun playbackRejectsOutOfRangeInvalidDirectionsCountsAndMissingJumpTargets() {
        fun playback(repeats: List<Repeat> = emptyList(), voltas: List<Volta> = emptyList(), jumps: List<Jump> = emptyList()) =
            PlaybackStructure(repeats, voltas, jumps)

        val cases = listOf(
            playback(repeats = listOf(Repeat(3, 1, 2))) to "repeat_out_of_range",
            playback(repeats = listOf(Repeat(0, 3, 2))) to "repeat_out_of_range",
            playback(repeats = listOf(Repeat(2, 1, 2))) to "repeat_invalid_range",
            playback(repeats = listOf(Repeat(0, 1, 1))) to "repeat_invalid_times",
            playback(voltas = listOf(Volta(" ", 1, 0, 0))) to "invalid_volta_group_id",
            playback(voltas = listOf(Volta("v1", 0, 0, 0))) to "volta_invalid_pass",
            playback(voltas = listOf(Volta("v1", 1, 0, 3))) to "volta_out_of_range",
            playback(voltas = listOf(Volta("v1", 1, 1, 0))) to "volta_invalid_range",
            playback(jumps = listOf(Jump(JumpKind.DC, 3, 0, 1, null))) to "jump_out_of_range",
            playback(jumps = listOf(Jump(JumpKind.DC, 2, 0, 1, 3))) to "jump_out_of_range",
            playback(jumps = listOf(Jump(JumpKind.DC, 2, null, 1, null))) to "jump_target_missing",
            playback(jumps = listOf(Jump(JumpKind.DS, 1, 1, 2, null))) to "jump_target_is_source",
            playback(jumps = listOf(Jump(JumpKind.DC, 2, 0, null, null))) to "jump_no_termination",
            playback(jumps = listOf(Jump(JumpKind.TO_CODA, 1, null, null, null))) to "to_coda_target_missing",
        )
        for ((structure, code) in cases) {
            val result = check(context(playback = structure))
            assertRejected(result, code)
            assertEquals(0, result.measureCount)
        }
    }

    @Test
    fun tempoMarksUseMeasureTickRangeBpmAndOrder() {
        val ok = check(context(tempo = listOf(tempo(0, 0, 120.0), tempo(0, 480, 90.0), tempo(2, 959, 60.0))))
        assertTrue(ok.admitted, ok.rejections.toString())

        assertRejected(check(context(tempo = listOf(tempo(3)))), "mark_measure_out_of_range")
        assertRejected(check(context(tempo = listOf(tempo(0, 1920)))), "mark_tick_out_of_range")
        assertRejected(check(context(tempo = listOf(tempo(0, -1)))), "mark_tick_out_of_range")
        assertRejected(check(context(tempo = listOf(tempo(0, 0, 0.0)))), "invalid_tempo_bpm")
        assertRejected(check(context(tempo = listOf(tempo(0, 0, -1.0)))), "invalid_tempo_bpm")
        assertRejected(check(context(tempo = listOf(tempo(0, 0, Double.NaN)))), "invalid_tempo_bpm")
        assertRejected(check(context(tempo = listOf(tempo(0, 0, Double.POSITIVE_INFINITY)))), "invalid_tempo_bpm")
        assertRejected(check(context(tempo = listOf(tempo(1), tempo(0)))), "marks_out_of_order")
        assertRejected(check(context(tempo = listOf(tempo(0, 480), tempo(0, 0)))), "marks_out_of_order")
    }

    @Test
    fun harmoniesNeedExplicitValidScopeTextAndOrder() {
        val ok = check(context(harmonies = listOf(harmony(0, 0), harmony(0, 480), harmony(2, 959))))
        assertTrue(ok.admitted, ok.rejections.toString())
        assertRejected(check(context(harmonies = listOf(harmony(3)))), "mark_measure_out_of_range")
        assertRejected(check(context(harmonies = listOf(harmony(0, 1920)))), "mark_tick_out_of_range")
        assertRejected(check(context(harmonies = listOf(harmony(0).copy(text = " ")))), "invalid_harmony")
        assertRejected(check(context(harmonies = listOf(harmony(0).copy(kind = "")))), "invalid_harmony")
        assertRejected(check(context(harmonies = listOf(harmony(0).copy(root_alter = 3)))), "invalid_harmony")
        assertRejected(check(context(harmonies = listOf(harmony(0).copy(bass_alter = -3)))), "invalid_harmony")
        assertRejected(check(context(harmonies = listOf(harmony(1), harmony(0)))), "marks_out_of_order")
        assertRejected(check(context(harmonies = listOf(harmony(0, 480), harmony(0, 0)))), "marks_out_of_order")
    }

    @Test
    fun keyTimeAndRehearsalMarksCheckScopeValuesDuplicatesAndOrder() {
        val ok = check(
            context(
                keys = listOf(KeySignature(0, 0, KeyMode.MAJOR), KeySignature(2, 1, KeyMode.MINOR)),
                times = listOf(TimeSignature(0, 4, 4), TimeSignature(2, 6, 8)),
                rehearsals = listOf(RehearsalMark(0, "A"), RehearsalMark(0, "A2"), RehearsalMark(2, "B")),
            ),
        )
        assertTrue(ok.admitted, ok.rejections.toString())

        assertRejected(check(context(keys = listOf(KeySignature(0, 8, KeyMode.MAJOR)))), "invalid_key_signature")
        assertRejected(check(context(keys = listOf(KeySignature(3, 0, KeyMode.MAJOR)))), "mark_measure_out_of_range")
        assertRejected(check(context(keys = listOf(KeySignature(1, 0, KeyMode.MAJOR), KeySignature(1, 1, KeyMode.MAJOR)))), "duplicate_key_signature_measure")
        assertRejected(check(context(keys = listOf(KeySignature(2, 0, KeyMode.MAJOR), KeySignature(0, 0, KeyMode.MAJOR)))), "marks_out_of_order")

        assertRejected(check(context(times = listOf(TimeSignature(0, 0, 4)))), "invalid_time_signature")
        assertRejected(check(context(times = listOf(TimeSignature(0, 4, 3)))), "invalid_time_signature")
        assertRejected(check(context(times = listOf(TimeSignature(3, 4, 4)))), "mark_measure_out_of_range")
        assertRejected(check(context(times = listOf(TimeSignature(1, 4, 4), TimeSignature(1, 3, 4)))), "duplicate_time_signature_measure")
        assertRejected(check(context(times = listOf(TimeSignature(2, 4, 4), TimeSignature(0, 4, 4)))), "marks_out_of_order")

        assertRejected(check(context(rehearsals = listOf(RehearsalMark(0, " ")))), "invalid_rehearsal_text")
        assertRejected(check(context(rehearsals = listOf(RehearsalMark(3, "A")))), "mark_measure_out_of_range")
        assertRejected(check(context(rehearsals = listOf(RehearsalMark(2, "B"), RehearsalMark(1, "A")))), "marks_out_of_order")
    }

    @Test
    fun pickupMarksAreCheckedAgainstActualMeasureDuration() {
        val pickupMeasures = listOf(
            S5MeasureEvidence(0, 0, 0, "0", S5QuarterDuration(1, 2), listOf(gv)),
            S5MeasureEvidence(0, 0, 1, "1", S5QuarterDuration(4), listOf(gv)),
        )
        val ok = check(context(tempo = listOf(tempo(0, 239), tempo(1, 1919))), pickupMeasures)
        assertTrue(ok.admitted, ok.rejections.toString())
        val overPickup = check(context(tempo = listOf(tempo(0, 240))), pickupMeasures)
        assertRejected(overPickup, "mark_tick_out_of_range")
    }

    @Test
    fun unparsedLedgerRequiresIdentityNonemptyRawFragmentAndKnownFormat() {
        val ok = check(context(unparsed = listOf(node("node-1", 0), node("node-2", 1, "<raw><y/></raw>"))))
        assertTrue(ok.admitted, ok.rejections.toString())

        assertRejected(check(context(unparsed = listOf(node(raw = "")))), "empty_unparsed_fragment")
        assertRejected(check(context(unparsed = listOf(node(raw = "   ")))), "empty_unparsed_fragment")
        assertRejected(check(context(unparsed = listOf(node(id = " ")))), "invalid_unparsed_node")
        assertRejected(check(context(unparsed = listOf(node().copy(reason = "")))), "invalid_unparsed_node")
        assertRejected(check(context(unparsed = listOf(node(order = -1)))), "invalid_unparsed_node")
        assertRejected(check(context(unparsed = listOf(node().copy(source_format = "omr")))), "invalid_unparsed_node")
        assertRejected(check(context(unparsed = listOf(node("same", 0), node("same", 1)))), "duplicate_unparsed_node_id")
    }

    @Test
    fun scopeGateFailsClosedOnInvalidMeasuresAndContext() {
        val badMeasures = check(ms = listOf(S5MeasureEvidence(1, 0, 0, "1", S5QuarterDuration(4), listOf(gv))))
        assertFalse(badMeasures.admitted)
        assertEquals(0, badMeasures.measureCount)
        assertTrue("measure_order_gap_or_duplicate" in badMeasures.rejections.map { it.code })
        val bare = S5ScopeSemantics.validate(S5ScoreAssemblyContext(), measures)
        assertFalse(bare.admitted)
        assertEquals(0, bare.measureCount)
        assertTrue(bare.rejections.isNotEmpty())
    }
}
