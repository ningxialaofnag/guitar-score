package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.Part
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RawAsset
import com.guitarscore.contract.RawAssetKind
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.RevisionEntry
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.UnparsedNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v62 Phase-A unit tests for the explicit-context admission gate. They are new KMP tests of the gate only;
 * the 30 v57/S5CTX end-to-end assembly tests remain unexecuted because no Score is produced yet.
 */
class S5ContextAdmissionTest {
    private val source = "a".repeat(64)
    private val meta = ScoreMeta(null, null, null, null, null)
    private val part = Part("guitar", "Guitar", "classical_guitar", 1)
    private val imageSource = ScoreSource(
        provenance = SourceProvenance.OMR,
        type = SourceType.IMAGE,
        source_file_ref = "file:///score/page-001.png",
        musicxml_version = null,
        raw_assets = listOf(
            RawAsset("asset-1", RawAssetKind.ORIGINAL, "file:///score/page-001.png", source, 2480, 3508),
        ),
    )

    private fun context(): S5ScoreAssemblyContext = S5ScoreAssemblyContext(
        scoreId = "score-001",
        scoreRevision = 1,
        meta = meta,
        source = imageSource,
        revisionHistory = S5VerifiedList(emptyList(), "host:new score has no earlier revisions"),
        tuning = S5TuningEvidence.NotMarkedInVerifiedScore,
        capo = 0,
        ticksPerQuarter = 480,
        parts = listOf(part),
        writtenToSoundingSemitonesByPart = mapOf("guitar" to 0),
        playbackMap = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), emptyList()), "host:verified-no-repeats-voltas-jumps"),
        slurs = S5VerifiedList(emptyList(), "host:verified-no-slurs"),
        tempoMap = S5VerifiedList(emptyList(), "host:verified-no-tempo-marks"),
        keySignatures = S5VerifiedList(emptyList(), "host:verified-no-key-signatures"),
        timeSignatures = S5VerifiedList(emptyList(), "host:verified-no-time-signatures"),
        rehearsalMarks = S5VerifiedList(emptyList(), "host:verified-no-rehearsal-marks"),
        unparsedNodes = S5VerifiedList(emptyList(), "host:verified-no-unparsed-nodes"),
        harmonies = S5VerifiedList(emptyList(), "host:verified-no-harmonies"),
    )

    private fun codes(ctx: S5ScoreAssemblyContext?): List<String> = S5ContextAdmission.check(ctx).codes()

    private fun nonStandardOpenG(): Tuning = Tuning(
        version = MODEL_VERSION,
        tuning_id = "score_marked_open_g",
        name = "Open G as marked in score",
        strings = listOf(
            StringTuning(1, 62, "D4", "1 D"),
            StringTuning(2, 59, "B3", "2 B"),
            StringTuning(3, 55, "G3", "3 G"),
            StringTuning(4, 50, "D3", "4 D"),
            StringTuning(5, 43, "G2", "5 G"),
            StringTuning(6, 38, "D2", "6 D"),
        ),
    )

    @Test
    fun validExplicitContextIsAdmittedWithModelVersionAndStandardTuning() {
        val result = S5ContextAdmission.check(context())
        assertTrue(result.admitted)
        assertEquals(emptyList(), result.rejections)
        assertEquals(MODEL_VERSION, result.derivedVersion)
        assertEquals(S5ContextAdmission.standardTuning, result.resolvedTuning)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), result.resolvedTuning?.strings?.map { it.string_id })
        assertEquals(listOf(64, 59, 55, 50, 45, 40), result.resolvedTuning?.strings?.map { it.open_pitch_midi })
    }

    @Test
    fun missingContextIsNotConfusedWithExplicitEmptyValues() {
        val missing = S5ContextAdmission.check(null)
        assertFalse(missing.admitted)
        assertEquals(listOf("missing_context"), missing.codes())
        assertNull(missing.derivedVersion)
        assertNull(missing.resolvedTuning)

        val bare = S5ContextAdmission.check(S5ScoreAssemblyContext())
        assertFalse(bare.admitted)
        assertEquals(18, bare.rejections.size)
        assertEquals(listOf("missing_or_unproven_context"), bare.codes().distinct())
        assertEquals(18, bare.rejections.map { it.field }.toSet().size)
    }

    @Test
    fun unmarkedTuningUsesStandardWhileAFullScoreMarkedNonStandardSnapshotIsAccepted() {
        val default = S5ContextAdmission.check(context())
        assertEquals(S5ContextAdmission.standardTuning, default.resolvedTuning)

        val custom = context().copy(tuning = S5TuningEvidence.Declared(nonStandardOpenG()))
        val customResult = S5ContextAdmission.check(custom)
        assertTrue(customResult.admitted, customResult.rejections.toString())
        assertEquals(nonStandardOpenG(), customResult.resolvedTuning)
        assertEquals("score_marked_open_g", customResult.resolvedTuning?.tuning_id)
    }

    @Test
    fun incompleteOrInconsistentNonStandardMarkingBlocksInsteadOfFallingBackToStandard() {
        val incomplete = context().copy(
            tuning = S5TuningEvidence.Declared(nonStandardOpenG().copy(strings = nonStandardOpenG().strings.take(5))),
        )
        assertEquals(listOf("tuning_snapshot_inconsistent"), codes(incomplete))
        assertNull(S5ContextAdmission.check(incomplete).resolvedTuning)

        val wrongName = nonStandardOpenG().strings.toMutableList().also {
            it[0] = it[0].copy(open_pitch_name = "E4")
        }
        val inconsistent = context().copy(tuning = S5TuningEvidence.Declared(nonStandardOpenG().copy(strings = wrongName)))
        assertEquals(listOf("tuning_snapshot_inconsistent"), codes(inconsistent))

        val missing = context().copy(tuning = null)
        assertEquals(listOf("missing_or_unproven_context"), codes(missing))
        assertNull(S5ContextAdmission.check(missing).resolvedTuning)
    }

    @Test
    fun stableIdentityAndRevisionAreNotFilledFromPageNumberOrRandomDefaults() {
        assertEquals(listOf("unproven_score_id"), codes(context().copy(scoreId = "p000")))
        assertEquals(listOf("missing_or_unproven_context"), codes(context().copy(scoreId = "")))
        assertEquals(listOf("missing_or_unproven_context"), codes(context().copy(scoreRevision = 0)))
        assertEquals(listOf("missing_or_unproven_context"), codes(context().copy(scoreRevision = null)))
    }

    @Test
    fun omrSourceMustBeRealOmrImageOrPdfWithWellFormedAssets() {
        val imported = context().copy(
            source = imageSource.copy(provenance = SourceProvenance.IMPORT),
        )
        assertEquals(listOf("unsupported_provenance_for_omr_path"), codes(imported))

        val musicxml = context().copy(source = imageSource.copy(type = SourceType.MUSICXML))
        assertEquals(listOf("unsupported_source_type_for_omr_path"), codes(musicxml))

        val badHash = imageSource.copy(raw_assets = listOf(imageSource.raw_assets.single().copy(sha256 = "not-a-hash")))
        assertEquals(listOf("unverified_source_asset"), codes(context().copy(source = badHash)))

        val noAsset = imageSource.copy(raw_assets = emptyList())
        assertEquals(listOf("unverified_source_asset"), codes(context().copy(source = noAsset)))

        val noRef = imageSource.copy(source_file_ref = null)
        assertEquals(listOf("unverified_source_asset"), codes(context().copy(source = noRef)))
    }

    @Test
    fun emptyRevisionHistoryNeedsHostProofWhileBadTimestampsAreRejected() {
        val noProof = context().copy(revisionHistory = S5VerifiedList(emptyList()))
        assertEquals(listOf("empty_collection_unproven"), codes(noProof))

        val good = RevisionEntry(1, "2026-12-22T15:30:00Z", "user:kevin", "omr", null)
        val withHistory = context().copy(revisionHistory = S5VerifiedList(listOf(good)))
        val admitted = S5ContextAdmission.check(withHistory)
        assertTrue(admitted.admitted, admitted.rejections.toString())

        val badDates = listOf(
            "2026-12-22 15:30:00Z",
            "2026-02-30T15:30:00Z",
            "2026-12-22T24:00:00Z",
            "2026-12-22T15:30:60Z",
            "2026-12-22T15:30:00",
            "2026-12-22t15:30:00z",
        )
        for (bad in badDates) {
            val entry = good.copy(timestamp_utc = bad)
            val result = S5ContextAdmission.check(context().copy(revisionHistory = S5VerifiedList(listOf(entry))))
            assertFalse(result.admitted, bad)
            assertEquals(listOf("invalid_history_timestamp"), result.codes(), bad)
        }
    }

    @Test
    fun capoZeroIsExplicitlyAllowedAndOutOfRangeValuesRejected() {
        assertTrue(S5ContextAdmission.check(context().copy(capo = 0)).admitted)
        assertEquals(listOf("missing_or_unproven_context"), codes(context().copy(capo = null)))
        assertEquals(listOf("invalid_capo"), codes(context().copy(capo = -1)))
        assertEquals(listOf("invalid_capo"), codes(context().copy(capo = 25)))
    }

    @Test
    fun tpqMustBeExplicitAndInTheFrozenRange() {
        assertTrue(S5ContextAdmission.check(context().copy(ticksPerQuarter = 24)).admitted)
        assertTrue(S5ContextAdmission.check(context().copy(ticksPerQuarter = 3840)).admitted)
        assertEquals(listOf("missing_or_unproven_context"), codes(context().copy(ticksPerQuarter = null)))
        assertEquals(listOf("invalid_ticks_per_quarter"), codes(context().copy(ticksPerQuarter = 23)))
        assertEquals(listOf("invalid_ticks_per_quarter"), codes(context().copy(ticksPerQuarter = 3841)))
    }

    @Test
    fun partsMustBeUniqueAndPerPartPitchOffsetsMustCoverExactlyThoseParts() {
        val duplicate = context().copy(parts = listOf(part, part))
        assertEquals(listOf("parts_duplicate_or_unproven"), codes(duplicate))
        assertEquals(
            listOf("parts_required", "missing_or_unproven_context"),
            codes(context().copy(parts = emptyList())),
        )

        val missingOffset = context().copy(writtenToSoundingSemitonesByPart = emptyMap())
        assertEquals(listOf("missing_or_unproven_context"), codes(missingOffset))

        val extraOffset = context().copy(
            parts = listOf(part),
            writtenToSoundingSemitonesByPart = mapOf("guitar" to 0, "other" to 0),
        )
        assertEquals(listOf("missing_or_unproven_context"), codes(extraOffset))

        val explicitMinusTwelve = context().copy(writtenToSoundingSemitonesByPart = mapOf("guitar" to -12))
        val result = S5ContextAdmission.check(explicitMinusTwelve)
        assertTrue(result.admitted, result.rejections.toString())
    }

    @Test
    fun emptyCollectionsRequireProofButNonEmptyValuesDoNot() {
        assertEquals(listOf("empty_collection_unproven"), codes(context().copy(slurs = S5VerifiedList(emptyList()))))
        assertEquals(listOf("empty_collection_unproven"), codes(context().copy(tempoMap = S5VerifiedList(emptyList()))))
        assertEquals(listOf("empty_collection_unproven"), codes(context().copy(harmonies = S5VerifiedList(emptyList()))))
        assertEquals(listOf("missing_or_unproven_context"), codes(context().copy(harmonies = null)))

        val playback = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), emptyList()))
        assertEquals(listOf("empty_collection_unproven"), codes(context().copy(playbackMap = playback)))

        val slur = Slur("s1", "n1", "n2", SlurKind.LEGATO)
        val withSlur = context().copy(slurs = S5VerifiedList(listOf(slur)))
        assertTrue(S5ContextAdmission.check(withSlur).admitted)

        val tempo = TempoMark(0, 0, 120.0, "Allegro")
        assertTrue(S5ContextAdmission.check(context().copy(tempoMap = S5VerifiedList(listOf(tempo)))).admitted)

        val harmony = HarmonyMark(0, 0, "C", com.guitarscore.contract.PitchStep.C, 0, "major")
        assertTrue(S5ContextAdmission.check(context().copy(harmonies = S5VerifiedList(listOf(harmony)))).admitted)

        val key = KeySignature(0, 0, KeyMode.MAJOR)
        val time = TimeSignature(0, 4, 4)
        val rehearsal = RehearsalMark(0, "A")
        val node = UnparsedNode("u1", "", 0, "musicxml", "<direction/>", "unmapped")
        val rich = context().copy(
            keySignatures = S5VerifiedList(listOf(key)),
            timeSignatures = S5VerifiedList(listOf(time)),
            rehearsalMarks = S5VerifiedList(listOf(rehearsal)),
            unparsedNodes = S5VerifiedList(listOf(node)),
        )
        assertTrue(S5ContextAdmission.check(rich).admitted)
        assertNotNull(rich.harmonies)
    }
}
