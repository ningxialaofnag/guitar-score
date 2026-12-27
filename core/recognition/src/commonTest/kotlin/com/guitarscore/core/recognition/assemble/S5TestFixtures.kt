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
import com.guitarscore.contract.RevisionEntry
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.UnparsedNode

/** Shared pure evidence fixtures for v65 Phase-C tests; they are not a product/Score producer. */
internal object S5Fixtures {
    const val ATTESTATION = "host:verified-explicit-none-2026-12-22"
    const val SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    val guitar = Part("guitar", "Guitar", "classical_guitar", 1)
    val guitarVoice = S5VoiceBinding("guitar", 0, 0)

    fun <T> verified(items: List<T> = emptyList()): S5VerifiedList<T> =
        S5VerifiedList(items, if (items.isEmpty()) ATTESTATION else null)

    fun context(
        scoreId: String? = "score-s5-e2e-001",
        scoreRevision: Long? = 1L,
        meta: ScoreMeta? = ScoreMeta(null, null, null, null, null),
        source: ScoreSource? = ScoreSource(
            SourceProvenance.OMR, SourceType.IMAGE, "file:///s5/page-001.png", null,
            listOf(RawAsset("asset-1", RawAssetKind.ORIGINAL, "file:///s5/page-001.png", SHA, 2480, 3508)),
        ),
        revisionHistory: S5VerifiedList<RevisionEntry>? = verified(),
        tuning: S5TuningEvidence? = S5TuningEvidence.NotMarkedInVerifiedScore,
        capo: Int? = 0,
        ticksPerQuarter: Int? = 480,
        parts: List<Part>? = listOf(guitar),
        offsets: Map<String, Int>? = mapOf("guitar" to 0),
        playbackMap: S5VerifiedPlayback? = S5VerifiedPlayback(PlaybackStructure(emptyList(), emptyList(), emptyList()), ATTESTATION),
        slurs: S5VerifiedList<Slur>? = verified(),
        tempoMap: S5VerifiedList<TempoMark>? = verified(),
        keySignatures: S5VerifiedList<KeySignature>? = verified(),
        timeSignatures: S5VerifiedList<TimeSignature>? = verified(),
        rehearsalMarks: S5VerifiedList<RehearsalMark>? = verified(),
        unparsedNodes: S5VerifiedList<UnparsedNode>? = verified(),
        harmonies: S5VerifiedList<HarmonyMark>? = verified(),
    ) = S5ScoreAssemblyContext(
        scoreId, scoreRevision, meta, source, revisionHistory, tuning, capo, ticksPerQuarter, parts,
        offsets, playbackMap, slurs, tempoMap, keySignatures, timeSignatures, rehearsalMarks,
        unparsedNodes, harmonies,
    )

    fun measure(
        page: Int = 0,
        system: Int = 0,
        ordinal: Int = 0,
        number: String? = "1",
        duration: S5QuarterDuration? = S5QuarterDuration(4),
        voices: List<S5VoiceBinding>? = listOf(guitarVoice),
    ) = S5MeasureEvidence(page, system, ordinal, number, duration, voices)

    fun event(
        id: String? = "n1",
        page: Int = 0,
        system: Int = 0,
        ordinal: Int = 0,
        voice: S5VoiceBinding? = guitarVoice,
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
        isGrace = grace, isRest = rest, step = if (rest) null else step, alter = if (rest) null else alter,
        octave = if (rest) null else octave, accidentalDisplay = display,
        localChordId = chord, localBeamGroupId = beam,
    )

    fun properties(
        id: String? = "n1",
        page: Int = 0,
        system: Int = 0,
        chordGroup: S5PrintedFact<String>? = S5PrintedFact.VerifiedNone,
        beamGroup: S5PrintedFact<String>? = S5PrintedFact.VerifiedNone,
        dots: S5PrintedFact<Int>? = S5PrintedFact.VerifiedNone,
        graceType: S5PrintedFact<String>? = S5PrintedFact.VerifiedNone,
        graceSlash: S5PrintedFact<Boolean>? = S5PrintedFact.VerifiedNone,
        graceStealTime: S5PrintedFact<Double>? = S5PrintedFact.VerifiedNone,
        articulations: S5VerifiedList<String>? = verified(),
        ornaments: S5VerifiedList<String>? = verified(),
        techniques: S5PrintedFact<com.guitarscore.contract.Techniques>? = S5PrintedFact.VerifiedNone,
        dynamics: S5PrintedFact<String>? = S5PrintedFact.VerifiedNone,
        printedRightFinger: S5PrintedFact<String>? = null,
        velocity: S5PrintedFact<Int>? = S5PrintedFact.VerifiedNone,
        stemDirection: S5PrintedFact<com.guitarscore.contract.StemDirection>? = S5PrintedFact.VerifiedNone,
        fingering: S5FingeringEvidence? = S5FingeringEvidence.NotAssigned,
        reviewStatus: S5PrintedFact<com.guitarscore.contract.ReviewStatus>? = S5PrintedFact.VerifiedNone,
    ) = S5EventPropertyEvidence(
        ref = S5LocalNoteRef(page, system, id),
        chordGroup = chordGroup, beamGroup = beamGroup, dots = dots,
        graceType = graceType, graceSlash = graceSlash, graceStealTime = graceStealTime,
        articulations = articulations, ornaments = ornaments, techniques = techniques,
        dynamics = dynamics, printedRightFinger = printedRightFinger,
        velocity = velocity, stemDirection = stemDirection,
        fingering = fingering, reviewStatus = reviewStatus,
    )

    fun evidence(
        measures: List<S5MeasureEvidence>? = listOf(measure()),
        events: List<S5EventEvidence>? = listOf(event()),
        ties: List<S5TieEvidence>? = emptyList(),
        slurs: List<S5SlurEvidence>? = emptyList(),
        eventProperties: List<S5EventPropertyEvidence>? = listOf(properties()),
        unresolvedItems: S5VerifiedList<S5UnresolvedEvidence>? = verified(),
        glissandos: List<S5GlissandoEvidence>? = null,
    ) = S5ScoreEvidence(
        measures = measures, events = events, ties = ties, slurs = slurs,
        eventProperties = eventProperties, unresolvedItems = unresolvedItems,
        glissandos = glissandos,
    )

    fun assemble(
        context: S5ScoreAssemblyContext? = context(),
        evidence: S5ScoreEvidence? = evidence(),
    ) = S5CandidateScoreAssembler.assemble(context, evidence)
}
