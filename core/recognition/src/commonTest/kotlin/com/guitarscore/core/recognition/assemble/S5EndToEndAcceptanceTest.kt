package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.BarreTechnique
import com.guitarscore.contract.ChordFrame
import com.guitarscore.contract.ChordFrameBarre
import com.guitarscore.contract.ChordFrameString
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.Part
import com.guitarscore.contract.PercussiveTechnique
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.RasgueadoTechnique
import com.guitarscore.contract.RawAsset
import com.guitarscore.contract.RawAssetKind
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.ReviewStatus
import com.guitarscore.contract.RevisionEntry
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.TremoloTechnique
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.VibratoTechnique
import com.guitarscore.contract.Volta
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.contracts.ViolationEvidence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v65 Phase-C end-to-end acceptance: each test calls the real candidate assembler, then the
 * unchanged shared validator (and S5CTX-30 runs the frozen JSON Schema in the JVM probe).
 * These replace the earlier status of the 30 v57 planned cases; component tests remain separate.
 */
class S5EndToEndAcceptanceTest {
    private fun accepted(result: S5ScoreCandidateResult): com.guitarscore.contract.Score {
        assertTrue(result.admitted, "expected admitted; rejections=${result.rejections}; issues=${result.validationIssues}")
        assertNotNull(result.score)
        assertTrue(result.rejections.isEmpty())
        assertTrue(result.validationIssues.none { it.severity == IssueSeverity.ERROR }, result.validationIssues.toString())
        return result.score
    }

    private fun blocked(result: S5ScoreCandidateResult, vararg codes: String): S5ScoreCandidateResult {
        assertFalse(result.admitted, "expected blocked, got ${result.score}")
        assertNull(result.score)
        val actual = result.rejections.map { it.code }
        for (code in codes) assertTrue(code in actual, "missing rejection $code in $actual (${result.rejections})")
        return result
    }

    private fun ref(id: String, page: Int = 0, system: Int = 0) = S5LocalNoteRef(page, system, id)
    private fun note(id: String, page: Int = 0, system: Int = 0) = S5StableIds.noteId(page, system, id)

    // ── G1: explicit context and proven values ───────────────────────────────────────────

    /** S5CTX-01: complete explicit context + complete synthetic page yields a real Score. */
    @Test
    fun s5ctx01_completeExplicitEvidenceProducesValidatedCandidateScore() {
        val result = S5Fixtures.assemble()
        val score = accepted(result)
        assertEquals(1, score.measures.size)
        assertEquals(1, score.measures[0].voices[0].events.size)
        assertEquals("C4", score.measures[0].voices[0].events[0].pitch_name)
        assertTrue(result.validationIssues.isEmpty(), result.validationIssues.toString())
    }

    /** S5CTX-02: no context object means no Score. */
    @Test
    fun s5ctx02_missingContextReturnsMissingContextAndNoScore() {
        blocked(S5Fixtures.assemble(context = null), "missing_context")
    }

    /** S5CTX-03: missing evidence stays distinct from explicit nulls / verified empty lists. */
    @Test
    fun s5ctx03_missingFieldsDifferFromExplicitNullAndEmpty() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(meta = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(harmonies = null)), "missing_or_unproven_context")
        blocked(
            S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), emptyList()), null))),
            "empty_collection_unproven",
        )
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(meta = ScoreMeta(null, null, null, null, null))))
        assertNull(score.meta.title)
        assertTrue(score.harmonies.isEmpty())
        assertTrue(score.playback_map.repeats.isEmpty())
    }

    /** S5CTX-04: version comes only from the approved contract constant, never an input guess. */
    @Test
    fun s5ctx04_versionIsTheFrozenContractConstant() {
        val score = accepted(S5Fixtures.assemble())
        assertEquals(MODEL_VERSION, score.version)
        assertEquals("1.4.0", score.version)
    }

    /** S5CTX-05: stable score_id must be supplied, never a page-like label or generated id. */
    @Test
    fun s5ctx05_scoreIdMissingBlankAndPageLikeAreRejected() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(scoreId = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(scoreId = "  ")), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(scoreId = "p000")), "unproven_score_id")
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(scoreId = "stable-score-42")))
        assertEquals("stable-score-42", score.score_id)
    }

    /** S5CTX-06: revision is host-supplied and kept exactly; assembly never increments it. */
    @Test
    fun s5ctx06_revisionMustBeExplicitPositiveAndIsNeverIncremented() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(scoreRevision = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(scoreRevision = 0L)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(scoreRevision = -4L)), "missing_or_unproven_context")
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(scoreRevision = 7L)))
        assertEquals(7L, score.score_revision)
    }

    /** S5CTX-07: all-null meta is allowed; missing meta is not; OCR/source text never invents a title. */
    @Test
    fun s5ctx07_explicitNullMetaAllowedMissingMetaRejectedNoTitleInference() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(meta = null)), "missing_or_unproven_context")
        val base = S5Fixtures.context()
        val sourceWithTitleLikeRef = base.source!!.copy(source_file_ref = "file:///s5/OCR-title-must-not-be-used.png")
        val score = accepted(S5Fixtures.assemble(context = base.copy(meta = ScoreMeta(null, null, null, null, null), source = sourceWithTitleLikeRef)))
        assertNull(score.meta.title)
        assertEquals(sourceWithTitleLikeRef.source_file_ref, score.source.source_file_ref)
        val explicit = ScoreMeta("Title from host", "Composer", null, null, "from source")
        val preserved = accepted(S5Fixtures.assemble(context = base.copy(meta = explicit)))
        assertEquals(explicit, preserved.meta)
    }

    /** S5CTX-08: source truth must be an OMR image/PDF with non-empty raw assets and valid shape. */
    @Test
    fun s5ctx08_sourceProvenanceTypeRefAssetsAndHashShapeAreRequired() {
        val base = S5Fixtures.context().source!!
        val asset = base.raw_assets[0]
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(source = base.copy(provenance = SourceProvenance.IMPORT))), "unsupported_provenance_for_omr_path")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(source = base.copy(type = SourceType.MUSICXML))), "unsupported_source_type_for_omr_path")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(source = base.copy(source_file_ref = " "))), "unverified_source_asset")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(source = base.copy(raw_assets = emptyList()))), "unverified_source_asset")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(source = base.copy(raw_assets = listOf(asset.copy(sha256 = "not-a-sha"))))), "unverified_source_asset")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(source = base.copy(raw_assets = listOf(asset.copy(width_px = 0))))), "unverified_source_asset")
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(source = base)))
        assertEquals(base, score.source)
    }

    /** S5CTX-09: absent tuning blocks; verified-not-marked resolves standard; declared snapshot is kept. */
    @Test
    fun s5ctx09_tuningMissingBlocksStandardDefaultAndDeclaredSnapshotAreExplicit() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(tuning = null)), "missing_or_unproven_context")
        val standard = accepted(S5Fixtures.assemble(context = S5Fixtures.context(tuning = S5TuningEvidence.NotMarkedInVerifiedScore)))
        assertEquals("standard", standard.tuning.tuning_id)
        assertEquals(listOf(64, 59, 55, 50, 45, 40), standard.tuning.strings.map { it.open_pitch_midi })
        val std = S5ContextAdmission.standardTuning
        val dropD = std.copy(
            tuning_id = "drop-d-host-declared", name = "Drop D snapshot",
            strings = std.strings.map { if (it.string_id == 6) it.copy(open_pitch_midi = 38, open_pitch_name = "D2", open_string_label = "6 D") else it },
        )
        val declared = accepted(S5Fixtures.assemble(context = S5Fixtures.context(tuning = S5TuningEvidence.Declared(dropD))))
        assertEquals(dropD, declared.tuning)
        blocked(
            S5Fixtures.assemble(context = S5Fixtures.context(tuning = S5TuningEvidence.Declared(std.copy(strings = std.strings.dropLast(1))))),
            "tuning_snapshot_inconsistent",
        )
    }

    /** S5CTX-10: missing capo is not zero; zero is explicit and invalid values block. */
    @Test
    fun s5ctx10_capoMissingInvalidAndExplicitZeroAreDistinct() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(capo = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(capo = -1)), "invalid_capo")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(capo = 25)), "invalid_capo")
        assertEquals(0, accepted(S5Fixtures.assemble(context = S5Fixtures.context(capo = 0))).capo)
        assertEquals(5, accepted(S5Fixtures.assemble(context = S5Fixtures.context(capo = 5))).capo)
    }

    /** S5CTX-11: TPQ must be explicit and within range; 481 is kept without swapping to 480/960. */
    @Test
    fun s5ctx11_ticksPerQuarterMissingBoundsAndExplicitInRangeValue() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(ticksPerQuarter = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(ticksPerQuarter = 23)), "invalid_ticks_per_quarter")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(ticksPerQuarter = 3841)), "invalid_ticks_per_quarter")
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(ticksPerQuarter = 481)))
        assertEquals(481, score.ticks_per_quarter)
        assertEquals(1924L, score.measures[0].duration_ticks)
    }

    /** S5CTX-12: parts must be supplied, non-empty, uniquely identified and referenced. */
    @Test
    fun s5ctx12_partsAndVoiceReferencesAreExplicitAndNeverSynthesized() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(parts = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(parts = emptyList(), offsets = emptyMap())), "parts_required")
        val duplicate = listOf(S5Fixtures.guitar, S5Fixtures.guitar.copy(name = "duplicate"))
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(parts = duplicate, offsets = mapOf("guitar" to 0))), "parts_duplicate_or_unproven")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(parts = listOf(S5Fixtures.guitar.copy(staff_count = 3)))), "invalid_part_staff_count")
        val ghost = S5VoiceBinding("ghost", 0, 0)
        blocked(
            S5Fixtures.assemble(
                context = S5Fixtures.context(),
                evidence = S5Fixtures.evidence(
                    measures = listOf(S5Fixtures.measure(voices = listOf(ghost))),
                    events = listOf(S5Fixtures.event(voice = ghost)),
                    eventProperties = listOf(S5Fixtures.properties()),
                ),
            ),
            "voice_part_unknown",
        )
        assertEquals(S5Fixtures.guitar, accepted(S5Fixtures.assemble()).parts[0])
    }

    /** S5CTX-13: sounding = written + explicit part offset + capo exactly once, written spelling kept. */
    @Test
    fun s5ctx13_pitchConversionUsesExplicitOffsetAndCapoOnce() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(offsets = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(offsets = mapOf("guitar" to -12, "other" to 0))), "missing_or_unproven_context")
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(offsets = mapOf("guitar" to -12), capo = 2)))
        val event = score.measures[0].voices[0].events[0]
        assertEquals(50, event.pitch_midi) // C4 written 60, explicit -12, capo +2, only once
        assertEquals("C4", event.pitch_name)
        assertEquals(PitchStep.C, event.step)
        assertEquals(0, event.alter)
        assertEquals(4, event.octave)
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(offsets = mapOf("guitar" to 70))), "sounding_pitch_out_of_range")
    }

    /** S5CTX-14: rational x TPQ must be exact, never rounded; grace duration must be explicit zero. */
    @Test
    fun s5ctx14_ticksAreExactAndGraceZeroIsExplicit() {
        val nonIntegral = S5QuarterDuration(1, 2)
        blocked(
            S5Fixtures.assemble(
                context = S5Fixtures.context(ticksPerQuarter = 481),
                evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(duration = nonIntegral))),
            ),
            "tick_not_integral",
        )
        val third = S5QuarterDuration(1, 3)
        val exact = accepted(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(onset = third, duration = third)))),
        )
        val ticked = exact.measures[0].voices[0].events[0]
        assertEquals(160L, ticked.onset_tick)
        assertEquals(160L, ticked.duration_tick)
        val grace = accepted(S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(grace = true, duration = S5QuarterDuration(0))))))
        val graceEvent = grace.measures[0].voices[0].events[0]
        assertTrue(graceEvent.is_grace)
        assertEquals(0L, graceEvent.duration_tick)
        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(grace = true, duration = null)))),
            "missing_duration",
        )
    }

    /** S5CTX-15: measure start/duration come from verified evidence, including a short pickup. */
    @Test
    fun s5ctx15_measureClockComesFromVerifiedDurationsNotMeterGuess() {
        val measures = listOf(
            S5Fixtures.measure(number = "0", duration = S5QuarterDuration(1, 2)),
            S5Fixtures.measure(ordinal = 1, number = "1", duration = S5QuarterDuration(4)),
        )
        val ctx = S5Fixtures.context(timeSignatures = S5Fixtures.verified(listOf(TimeSignature(1, 4, 4))))
        val score = accepted(
            S5Fixtures.assemble(context = ctx, evidence = S5Fixtures.evidence(measures = measures, events = emptyList(), eventProperties = emptyList())),
        )
        assertEquals(listOf(0L, 240L), score.measures.map { it.start_tick })
        assertEquals(listOf(240L, 1920L), score.measures.map { it.duration_ticks })
        assertEquals(listOf("0", "1"), score.measures.map { it.number })
    }

    /** S5CTX-16: history is host data with strict UTC timestamps; initial empty history needs proof. */
    @Test
    fun s5ctx16_historyNeedsProofAndValidStrictUtcEntriesArePreserved() {
        blocked(
            S5Fixtures.assemble(context = S5Fixtures.context(revisionHistory = S5VerifiedList(emptyList<RevisionEntry>(), null))),
            "empty_collection_unproven",
        )
        val bad = listOf(RevisionEntry(1, "not-a-date", "host", "import", null))
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(revisionHistory = S5Fixtures.verified(bad))), "invalid_history_timestamp")
        val history = listOf(
            RevisionEntry(1, "2026-12-22T07:00:00Z", "host", "import", null),
            RevisionEntry(2, "2026-12-22T07:05:00.123456789Z", "host", "manual_edit", "checked"),
        )
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(scoreRevision = 2, revisionHistory = S5Fixtures.verified(history))))
        assertEquals(history, score.revision_history)
        assertEquals(2, score.score_revision)
    }

    /** S5CTX-17: pitch-only placeholder events block; missing clock/voice is never filled with zeros. */
    @Test
    fun s5ctx17_missingOnsetDurationVoiceAreNotDefaulted() {
        val placeholder = S5Fixtures.event(voice = null, onset = null, duration = null)
        val result = blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(placeholder))),
            "missing_voice_binding", "missing_rational",
        )
        val merged = result.rejections.joinToString(" | ") { "${it.code}:${it.field}" }
        assertTrue("missing_rational:events[0].onset_quarters" in merged, merged)
        assertTrue("missing_rational:events[0].duration_quarters" in merged, merged)
    }

    /** S5CTX-18: unknown/repetition-unproven is not "no repeats"; only attested empty maps to empty. */
    @Test
    fun s5ctx18_emptyPlaybackRequiresVerifiedAttestationAndUnknownIsNotDropped() {
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = null)), "missing_or_unproven_context")
        val empty = PlaybackStructure(emptyList(), emptyList(), emptyList())
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = S5VerifiedPlayback(empty, null))), "empty_collection_unproven")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = S5VerifiedPlayback(empty, "   "))), "empty_collection_unproven")
        val score = accepted(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = S5VerifiedPlayback(empty, S5Fixtures.ATTESTATION))))
        assertEquals(empty, score.playback_map)
    }

    // ── G2: structure, relations, marks, lossless facts ──────────────────────────────────

    /** S5CTX-19: verified repeats/voltas/jumps map by global measure index; observations add none. */
    @Test
    fun s5ctx19_onlyVerifiedPlaybackStructuresAreMapped() {
        val ms = listOf(S5Fixtures.measure(ordinal = 0), S5Fixtures.measure(ordinal = 1))
        val emptyEvents = S5Fixtures.evidence(measures = ms, events = emptyList(), eventProperties = emptyList())
        val repeatsVoltas = S5VerifiedPlayback(
            PlaybackStructure(
                repeats = listOf(Repeat(0, 1, 2)),
                voltas = listOf(Volta("v-host", 1, 0, 0), Volta("v-host", 2, 1, 1)),
                jumps = emptyList(),
            ),
            null,
        )
        val withVoltas = accepted(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = repeatsVoltas), evidence = emptyEvents))
        assertEquals(listOf(Repeat(0, 1, 2)), withVoltas.playback_map.repeats)
        assertEquals(2, withVoltas.playback_map.voltas.size)
        assertTrue(withVoltas.playback_map.jumps.isEmpty())

        val three = listOf(S5Fixtures.measure(ordinal = 0), S5Fixtures.measure(ordinal = 1), S5Fixtures.measure(ordinal = 2))
        val jump = Jump(JumpKind.DC, from_measure_index = 2, target_measure_index = 0, fine_measure_index = 2, coda_measure_index = null)
        val withJump = accepted(
            S5Fixtures.assemble(
                context = S5Fixtures.context(playbackMap = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), listOf(jump)), null)),
                evidence = S5Fixtures.evidence(measures = three, events = emptyList(), eventProperties = emptyList()),
            ),
        )
        assertEquals(listOf(jump), withJump.playback_map.jumps)
        assertTrue(withJump.playback_map.repeats.isEmpty())
        assertTrue(withJump.playback_map.voltas.isEmpty())

        // No observation input exists in S5 evidence: an attested empty structure stays empty.
        val empty = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), emptyList()), S5Fixtures.ATTESTATION)
        val noAuto = accepted(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = empty), evidence = emptyEvents))
        assertEquals(PlaybackStructure(emptyList(), emptyList(), emptyList()), noAuto.playback_map)

        val outOfRange = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), listOf(Jump(JumpKind.FINE, 99, null, null, null))), null)
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(playbackMap = outOfRange), evidence = emptyEvents), "jump_out_of_range")
    }

    /** S5CTX-20: cross-page tie/slur pair mapping is explicit; dangling/missing evidence blocks. */
    @Test
    fun s5ctx20_crossPageTieAndSlurMapToGlobalIdsAndDanglingRejected() {
        val ms = listOf(S5Fixtures.measure(number = "1"), S5Fixtures.measure(page = 1, number = "2"))
        val events = listOf(
            S5Fixtures.event(id = "a", page = 0, onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
            S5Fixtures.event(id = "b", page = 1, onset = S5QuarterDuration(0), duration = S5QuarterDuration(1)),
            S5Fixtures.event(id = "c", page = 0, onset = S5QuarterDuration(1), duration = S5QuarterDuration(1), step = PitchStep.D),
            S5Fixtures.event(id = "d", page = 1, onset = S5QuarterDuration(1), duration = S5QuarterDuration(1), step = PitchStep.E),
        )
        val props = listOf(
            S5Fixtures.properties("a"), S5Fixtures.properties("b", page = 1),
            S5Fixtures.properties("c"), S5Fixtures.properties("d", page = 1),
        )
        val ties = listOf(S5TieEvidence("tie-chain-1", ref("a"), ref("b", page = 1)))
        val slurEvidence = listOf(S5SlurEvidence("slur-1", ref("c"), ref("d", page = 1), SlurKind.LEGATO))
        val slurCtx = S5VerifiedList(listOf(Slur("slur-1", note("c"), note("d", page = 1), SlurKind.LEGATO)), null)
        val ctx = S5Fixtures.context(slurs = slurCtx)
        val ev = S5Fixtures.evidence(measures = ms, events = events, ties = ties, slurs = slurEvidence, eventProperties = props)
        val score = accepted(S5Fixtures.assemble(context = ctx, evidence = ev))
        val byId = score.measures.flatMap { it.voices }.flatMap { it.events }.associateBy { it.note_id }
        assertEquals(true, byId.getValue(note("a")).tie?.is_tie_start)
        assertEquals(false, byId.getValue(note("a")).tie?.is_tie_stop)
        assertEquals(true, byId.getValue(note("b", page = 1)).tie?.is_tie_stop)
        assertEquals("tie-chain-1", byId.getValue(note("a")).tie?.tie_group_id)
        assertEquals("tie-chain-1", byId.getValue(note("b", page = 1)).tie?.tie_group_id)
        assertEquals(listOf("slur-1"), byId.getValue(note("c")).slur_ids)
        assertEquals(listOf("slur-1"), byId.getValue(note("d", page = 1)).slur_ids)
        assertEquals(slurCtx.items, score.slurs)
        assertTrue(byId.getValue(note("a")).slur_ids.isEmpty())

        blocked(S5Fixtures.assemble(context = ctx, evidence = ev.copy(ties = null)), "missing_tie_evidence")
        blocked(S5Fixtures.assemble(context = ctx, evidence = ev.copy(slurs = null)), "missing_slur_evidence")
        blocked(
            S5Fixtures.assemble(context = ctx, evidence = ev.copy(ties = listOf(S5TieEvidence("tie-dangling", ref("a"), ref("ghost", page = 1))))),
            "tie_endpoint_not_found",
        )
        blocked(
            S5Fixtures.assemble(context = ctx, evidence = ev.copy(slurs = listOf(S5SlurEvidence("slur-dangling", ref("c"), ref("ghost", page = 1), SlurKind.LEGATO)))),
            "slur_endpoint_not_found",
        )
    }

    /** S5CTX-21: explicit key/time marks cross pages by measure index; no placeholder 4/4 or C/Am. */
    @Test
    fun s5ctx21_keyAndTimeSignaturesAreExplicitAcrossPagesAndNoPlaceholderIsWritten() {
        val ms = listOf(
            S5Fixtures.measure(number = "1", duration = S5QuarterDuration(4)),
            S5Fixtures.measure(page = 1, ordinal = 0, number = "2", duration = S5QuarterDuration(3)),
        )
        val keys = listOf(KeySignature(0, 1, KeyMode.MAJOR))
        val times = listOf(TimeSignature(0, 4, 4), TimeSignature(1, 3, 4))
        val ctx = S5Fixtures.context(keySignatures = S5Fixtures.verified(keys), timeSignatures = S5Fixtures.verified(times))
        val score = accepted(
            S5Fixtures.assemble(
                context = ctx,
                evidence = S5Fixtures.evidence(measures = ms, events = emptyList(), eventProperties = emptyList()),
            ),
        )
        assertEquals(keys, score.key_signatures)
        assertEquals(times, score.time_signatures)

        val empty = accepted(S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(S5Fixtures.properties()))))
        assertTrue(empty.key_signatures.isEmpty())
        assertTrue(empty.time_signatures.isEmpty())

        val outOfRange = S5Fixtures.context(timeSignatures = S5Fixtures.verified(listOf(TimeSignature(2, 4, 4))))
        blocked(
            S5Fixtures.assemble(context = outOfRange, evidence = S5Fixtures.evidence(measures = listOf(S5Fixtures.measure()), events = emptyList(), eventProperties = emptyList())),
            "mark_measure_out_of_range",
        )
    }

    /** S5CTX-22: tempo/rehearsal/harmony are explicit verified facts; no missing/unproven empty mark. */
    @Test
    fun s5ctx22_tempoRehearsalHarmonyMustBeVerifiedAndInRange() {
        val tempo = listOf(TempoMark(0, 0, 120.0, null))
        val rehearsal = listOf(RehearsalMark(0, "A"))
        val frame = ChordFrame(
            first_fret = 1, fret_count = 4,
            strings = listOf(ChordFrameString(1, 0, null), ChordFrameString(2, 1, 1), ChordFrameString(6, 3, 3)),
            barres = listOf(ChordFrameBarre(1, 6, 1)),
        )
        val harmony = listOf(
            HarmonyMark(
                measure_index = 0, tick_in_measure = 0, text = "C", root_step = PitchStep.C, root_alter = 0,
                kind = "major", kind_text = "maj", bass_step = PitchStep.E, bass_alter = 1, frame = frame,
            ),
        )
        val ctx = S5Fixtures.context(
            tempoMap = S5Fixtures.verified(tempo), rehearsalMarks = S5Fixtures.verified(rehearsal),
            harmonies = S5Fixtures.verified(harmony),
        )
        val score = accepted(S5Fixtures.assemble(context = ctx))
        assertEquals(tempo, score.tempo_map)
        assertEquals(rehearsal, score.rehearsal_marks)
        assertEquals(harmony, score.harmonies)

        blocked(S5Fixtures.assemble(context = S5Fixtures.context(tempoMap = null)), "missing_or_unproven_context")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(tempoMap = S5VerifiedList(emptyList(), null))), "empty_collection_unproven")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(harmonies = S5VerifiedList(emptyList(), null))), "empty_collection_unproven")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(tempoMap = S5Fixtures.verified(listOf(TempoMark(2, 0, 120.0, null))))), "mark_measure_out_of_range")
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(tempoMap = S5Fixtures.verified(listOf(TempoMark(0, 0, 0.0, null))))), "invalid_tempo_bpm")
        val badRehearsal = S5Fixtures.context(rehearsalMarks = S5Fixtures.verified(listOf(RehearsalMark(0, " "))))
        blocked(S5Fixtures.assemble(context = badRehearsal), "invalid_rehearsal_text")
    }

    /** S5CTX-23: lossless unparsed ledger is copied with raw fragment/path/order/reason and cannot be blank. */
    @Test
    fun s5ctx23_unparsedLedgerIsLosslesslyCarriedAndUnprovenContentBlocks() {
        val nodes = listOf(
            UnparsedNode("u1", "/score/part[1]/measure[1]", 0, "image", "<words>Allegro non troppo</words>", "not mapped to a structured field"),
            UnparsedNode("u2", "/score/part[1]/measure[1]", 1, "image", "<unknown-symbol>𝄢</unknown-symbol>", "unknown symbol"),
        )
        val ctx = S5Fixtures.context(unparsedNodes = S5Fixtures.verified(nodes))
        val score = accepted(S5Fixtures.assemble(context = ctx))
        assertEquals(nodes, score.unparsed_nodes)
        assertEquals(listOf("u1", "u2"), score.unparsed_nodes.map { it.node_id })

        blocked(S5Fixtures.assemble(context = S5Fixtures.context(unparsedNodes = null)), "missing_or_unproven_context")
        val blank = listOf(nodes[0].copy(raw_fragment = " \n\t"))
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(unparsedNodes = S5Fixtures.verified(blank))), "empty_unparsed_fragment")
        val badOrder = listOf(nodes[0].copy(order_index = -1))
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(unparsedNodes = S5Fixtures.verified(badOrder))), "invalid_unparsed_node")
        val duplicate = listOf(nodes[0], nodes[1].copy(node_id = "u1"))
        blocked(S5Fixtures.assemble(context = S5Fixtures.context(unparsedNodes = S5Fixtures.verified(duplicate))), "duplicate_unparsed_node_id")
    }

    /** S5CTX-24: same local ids on different pages/systems become unique globals; duplicate in same system blocks. */
    @Test
    fun s5ctx24_systemLocalIdsAreNamespacedAndReferencesRewritten() {
        val ms = listOf(S5Fixtures.measure(number = "1"), S5Fixtures.measure(page = 1, number = "2"))
        val events = listOf(
            S5Fixtures.event(id = "n1", chord = "c1", beam = "b1"),
            S5Fixtures.event(id = "n1", page = 1, system = 1, ordinal = 0, chord = "c1", beam = "b1"),
        )
        val props = listOf(
            S5Fixtures.properties("n1", chordGroup = S5PrintedFact.Present("c1"), beamGroup = S5PrintedFact.Present("b1")),
            S5Fixtures.properties("n1", page = 1, system = 1, chordGroup = S5PrintedFact.Present("c1"), beamGroup = S5PrintedFact.Present("b1")),
        )
        // Second page's first measure is at (page=1, system=0, measure=0), not system=1.
        val actualEvents = listOf(events[0], S5Fixtures.event(id = "n1", page = 1, system = 0, chord = "c1", beam = "b1"))
        val actualProps = listOf(props[0], S5Fixtures.properties("n1", page = 1, system = 0, chordGroup = S5PrintedFact.Present("c1"), beamGroup = S5PrintedFact.Present("b1")))
        val score = accepted(S5Fixtures.assemble(evidence = S5Fixtures.evidence(measures = ms, events = actualEvents, eventProperties = actualProps)))
        val all = score.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(setOf(note("n1"), note("n1", page = 1)), all.map { it.note_id }.toSet())
        assertEquals(setOf(S5StableIds.chordId(0, 0, "c1"), S5StableIds.chordId(1, 0, "c1")), all.mapNotNull { it.chord_id }.toSet())
        assertEquals(setOf(S5StableIds.beamGroupId(0, 0, "b1"), S5StableIds.beamGroupId(1, 0, "b1")), all.mapNotNull { it.beam_group_id }.toSet())

        val dupEvents = listOf(
            S5Fixtures.event(id = "n1", onset = S5QuarterDuration(0)),
            S5Fixtures.event(id = "n1", onset = S5QuarterDuration(1)),
        )
        val dupProps = listOf(S5Fixtures.properties("n1"), S5Fixtures.properties("n1"))
        blocked(S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = dupEvents, eventProperties = dupProps)), "duplicate_local_event_id")
    }

    /** S5CTX-25: pending/uncertain/violation are retained in order and block; pending review also blocks. */
    @Test
    fun s5ctx25_unresolvedItemsAndPendingReviewArePreservedAndBlock() {
        val pending = S5UnresolvedEvidence.Pending(PendingItem("p1", "uncertain", 0, null, "blurred note", "zoom needed"))
        val uncertain = S5UnresolvedEvidence.Uncertainty(Uncertainty("u1", 0, "n1", null, "period unclear", "ambiguous"))
        val violation = S5UnresolvedEvidence.Violation(
            Violation("v1", "RULE_X", "error", 0, "sys0", 0, null, "rule failed", ViolationEvidence("a", "b", null)),
        )
        val original = listOf(pending, uncertain, violation)
        val result = blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(unresolvedItems = S5VerifiedList(original, null))),
            "unresolved_items_present",
        )
        assertEquals(original, result.unresolvedItems)
        val pendingFields = result.rejections.filter { it.code == "unresolved_items_present" }.map { it.field }
        assertEquals(listOf("unresolved_items[0]", "unresolved_items[1]", "unresolved_items[2]"), pendingFields)

        val pendingReview = S5Fixtures.properties(reviewStatus = S5PrintedFact.Present(ReviewStatus.PENDING))
        blocked(S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(pendingReview))), "unresolved_items_present")
        val rejectedReview = S5Fixtures.properties(reviewStatus = S5PrintedFact.Present(ReviewStatus.REJECTED))
        blocked(S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(rejectedReview))), "review_rejected")
    }

    /** S5CTX-26: page/system/measure order and coverage are checked; wrong order is never sorted to success. */
    @Test
    fun s5ctx26_measureLocationOrderCoverageAndDuplicatesBlock() {
        val first = S5Fixtures.measure(0, 0, 0, "1")
        val second = S5Fixtures.measure(0, 0, 1, "2")
        val empty = { ms: List<S5MeasureEvidence> -> S5Fixtures.evidence(measures = ms, events = emptyList(), eventProperties = emptyList()) }
        val good = accepted(S5Fixtures.assemble(evidence = empty(listOf(first, second))))
        assertEquals(listOf(0, 1), good.measures.map { it.measure_index })
        assertEquals(listOf(0L, 1920L), good.measures.map { it.start_tick })

        blocked(S5Fixtures.assemble(evidence = empty(listOf(second, first))), "measure_order_gap_or_duplicate")
        blocked(S5Fixtures.assemble(evidence = empty(listOf(first, S5Fixtures.measure(2, 0, 0, "3")))), "measure_order_gap_or_duplicate")
        blocked(S5Fixtures.assemble(evidence = empty(listOf(first, first))), "measure_order_gap_or_duplicate")
        blocked(S5Fixtures.assemble(evidence = empty(listOf(first, S5Fixtures.measure(0, 2, 0, "3")))), "measure_order_gap_or_duplicate")
        blocked(S5Fixtures.assemble(evidence = empty(listOf(S5Fixtures.measure(0, 0, 1, "2")))), "measure_order_gap_or_duplicate")
    }

    /** S5CTX-27: a verified absence of accidental ink is not auto-filled; validator rejects the contradiction. */
    @Test
    fun s5ctx27_accidentalObservationNeverAutoWritesFinalAlterOrDisplay() {
        // C#4 (alter=1) with verified-no-print is internally consistent as evidence, but the
        // unchanged validator must reject the missing required accidental, not fabricate a sharp.
        val result = blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(alter = 1, display = S5PrintedFact.VerifiedNone)))),
            "score_validator_rejected",
        )
        assertTrue(result.validationIssues.any { it.severity == IssueSeverity.ERROR && it.code == "ACCIDENTAL_REQUIRED" }, result.validationIssues.toString())

        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(alter = 0, display = S5PrintedFact.Present(AccidentalDisplay.SHARP))))),
            "printed_accidental_alter_mismatch",
        )
        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(S5Fixtures.event(display = null)))),
            "missing_printed_fact",
        )
    }

    /** S5CTX-28: every residual Event attribute present upstream is mapped explicitly, never omitted. */
    @Test
    fun s5ctx28_allOptionalEventAttributesAreMappedAndMissingEvidenceCannotDropThem() {
        val techniques = Techniques(
            harmonic = HarmonicTechnique(HarmonicKind.NATURAL, 12, null, null),
            tremolo = TremoloTechnique("pami", 4),
            vibrato = VibratoTechnique(0.25, 5.5),
            barre = BarreTechnique(1, 3, 6, 1, true),
            rasgueado = RasgueadoTechnique("a-m-i"),
            percussive = PercussiveTechnique("golpe"),
            pizzicato = false,
        )
        val event = S5Fixtures.event(beam = "b1", chord = "c1")
        val props = S5Fixtures.properties(
            chordGroup = S5PrintedFact.Present("c1"), beamGroup = S5PrintedFact.Present("b1"),
            dots = S5PrintedFact.Present(1), articulations = S5Fixtures.verified(listOf("accent", "staccato")),
            ornaments = S5Fixtures.verified(listOf("turn")), techniques = S5PrintedFact.Present(techniques),
            dynamics = S5PrintedFact.Present("mf"), velocity = S5PrintedFact.Present(96),
            stemDirection = S5PrintedFact.Present(StemDirection.DOWN),
            fingering = S5FingeringEvidence.Assigned(1, 3, leftFinger = 2, rightFinger = "i", confidence = 0.95, source = FingeringSource.USER),
            reviewStatus = S5PrintedFact.Present(ReviewStatus.CONFIRMED),
        )
        val score = accepted(S5Fixtures.assemble(evidence = S5Fixtures.evidence(events = listOf(event), eventProperties = listOf(props))))
        val e = score.measures[0].voices[0].events[0]
        assertEquals(S5StableIds.chordId(0, 0, "c1"), e.chord_id)
        assertEquals(S5StableIds.beamGroupId(0, 0, "b1"), e.beam_group_id)
        assertEquals(1, e.dots)
        assertEquals(listOf("accent", "staccato"), e.articulations)
        assertEquals(listOf("turn"), e.ornaments)
        assertEquals(techniques, e.techniques)
        assertEquals("mf", e.dynamics)
        assertEquals(96, e.velocity)
        assertEquals(StemDirection.DOWN, e.stem_direction)
        assertEquals(1, e.string_id)
        assertEquals(3, e.fret)
        assertEquals(2, e.left_finger)
        assertEquals("i", e.right_finger)
        assertEquals(0.95, e.fingering_confidence)
        assertEquals(FingeringSource.USER, e.fingering_source)
        assertEquals(ReviewStatus.CONFIRMED, e.review_status)

        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(props.copy(articulations = null)))),
            "missing_event_property",
        )
        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = listOf(props.copy(dots = S5PrintedFact.Missing)))),
            "unproven_event_property",
        )
        blocked(
            S5Fixtures.assemble(evidence = S5Fixtures.evidence(eventProperties = emptyList())),
            "missing_event_property_evidence",
        )
    }

    /** S5CTX-29: pure function, identical outputs, and input lists/objects are unchanged. */
    @Test
    fun s5ctx29_assemblyIsDeterministicAndDoesNotMutateInputs() {
        val measures = mutableListOf(S5Fixtures.measure())
        val events = mutableListOf(S5Fixtures.event(chord = "c1", beam = "b1"))
        val props = mutableListOf(
            S5Fixtures.properties(chordGroup = S5PrintedFact.Present("c1"), beamGroup = S5PrintedFact.Present("b1")),
        )
        val ties = mutableListOf<S5TieEvidence>()
        val slurs = mutableListOf<S5SlurEvidence>()
        val evidence = S5Fixtures.evidence(measures = measures, events = events, ties = ties, slurs = slurs, eventProperties = props)
        val beforeMeasures = measures.toList()
        val beforeEvents = events.toList()
        val beforeProps = props.toList()
        val beforeTies = ties.toList()
        val beforeSlurs = slurs.toList()
        val ctx = S5Fixtures.context()

        val first = accepted(S5Fixtures.assemble(context = ctx, evidence = evidence))
        val second = accepted(S5Fixtures.assemble(context = ctx, evidence = evidence))
        assertEquals(first, second)
        assertEquals(S5ScoreJson.encode(first), S5ScoreJson.encode(second))
        assertEquals(beforeMeasures, measures)
        assertEquals(beforeEvents, events)
        assertEquals(beforeProps, props)
        assertEquals(beforeTies, ties)
        assertEquals(beforeSlurs, slurs)
        assertEquals(listOf(S5Fixtures.measure()), beforeMeasures)
        assertEquals(listOf(S5Fixtures.event(chord = "c1", beam = "b1")), beforeEvents)
        assertTrue(first.measures[0].voices[0].events[0].chord_id == S5StableIds.chordId(0, 0, "c1"))
    }
}
