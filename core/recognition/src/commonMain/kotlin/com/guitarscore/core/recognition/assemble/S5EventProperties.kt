package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.Techniques

/**
 * v65 Phase-C evidence for the frozen Event fields that are not identities, clock, written pitch or
 * accidental display. Every field is nullable so "this evidence was not supplied" (`null`) stays
 * distinct from a supplied fact: [S5PrintedFact.Missing] still blocks, [S5PrintedFact.VerifiedNone]
 * is a verified "not printed/not applicable" and maps to the contract's null/nullable value, and
 * [S5PrintedFact.Present] carries the actual verified value.
 *
 * Reusing [S5PrintedFact] is intentional: its three states encode provenance, not a guess. For
 * array-valued fields [S5VerifiedList] adds the same verified-empty rule. This is an S5 working type,
 * never a new frozen schema or Score field.
 */
data class S5EventPropertyEvidence(
    /** The source-local event this record belongs to; resolved to a stable global note id by S5. */
    val ref: S5LocalNoteRef? = null,
    /** Present(local label) or VerifiedNone for a standalone note. Must agree with Phase-B localChordId. */
    val chordGroup: S5PrintedFact<String>? = null,
    /** Present(local label) or VerifiedNone for an unbeamed note. Must agree with Phase-B localBeamGroupId. */
    val beamGroup: S5PrintedFact<String>? = null,
    /** VerifiedNone means an explicit zero printed dots; null omitted evidence is different. */
    val dots: S5PrintedFact<Int>? = null,
    /** MusicXML type; legal only for grace events. VerifiedNone maps to null only on a grace event. */
    val graceType: S5PrintedFact<String>? = null,
    /** Whether the grace note is printed with a slash; only for grace events. */
    val graceSlash: S5PrintedFact<Boolean>? = null,
    /** Grace time-steal ratio 0..1; only for grace events. VerifiedNone maps to null. */
    val graceStealTime: S5PrintedFact<Double>? = null,
    /** Non-empty-string list; an empty list needs its verified-none attestation. */
    val articulations: S5VerifiedList<String>? = null,
    val ornaments: S5VerifiedList<String>? = null,
    /** Guitar techniques; VerifiedNone maps to null. Present values are range-checked before Score output. */
    val techniques: S5PrintedFact<Techniques>? = null,
    /** Dynamics text; VerifiedNone maps to null, Present must be nonblank. */
    val dynamics: S5PrintedFact<String>? = null,
    /**
     * RFC-2026-014 printed right-hand finger (p/i/m/a) only, independent of a
     * complete string/fret fingering assignment. Null means evidence not
     * supplied; VerifiedNone means checked absent; Present must be a whitelist
     * symbol. When fingering is NotAssigned it maps to Score.right_finger with
     * fingering_source=original_print and never fabricates string/fret.
     */
    val printedRightFinger: S5PrintedFact<String>? = null,
    /** MIDI velocity 0..127; VerifiedNone maps to null. */
    val velocity: S5PrintedFact<Int>? = null,
    val stemDirection: S5PrintedFact<StemDirection>? = null,
    /** Explicitly unassigned versus an explicitly assigned fingering; null means evidence not supplied. */
    val fingering: S5FingeringEvidence? = null,
    /** VerifiedNone maps to null; PENDING/REJECTED are never silently accepted as a final Score. */
    val reviewStatus: S5PrintedFact<com.guitarscore.contract.ReviewStatus>? = null,
)

/**
 * Explicit fingering state. [NotAssigned] is the verified "not solved/selected" state and maps all
 * seven contract fingering fields to null; [Assigned] carries every value explicitly, including
 * nullable left/right fingers and confidence (for example an open string or a tie target).
 */
sealed interface S5FingeringEvidence {
    data object NotAssigned : S5FingeringEvidence

    data class Assigned(
        val stringId: Int,
        val fret: Int,
        val leftFinger: Int?,
        val rightFinger: String?,
        val confidence: Double?,
        val source: FingeringSource,
    ) : S5FingeringEvidence
}

/** The explicit unresolved facts that are preserved verbatim and block a final Score (G2-A). */
sealed interface S5UnresolvedEvidence {
    val evidenceId: String
    val summary: String

    data class Pending(val item: com.guitarscore.core.recognition.contracts.PendingItem) : S5UnresolvedEvidence {
        override val evidenceId: String get() = item.id
        override val summary: String get() = item.reason
    }

    data class Uncertainty(val item: com.guitarscore.core.recognition.contracts.Uncertainty) : S5UnresolvedEvidence {
        override val evidenceId: String get() = item.id
        override val summary: String get() = item.reason
    }

    data class Violation(val item: com.guitarscore.core.recognition.contracts.Violation) : S5UnresolvedEvidence {
        override val evidenceId: String get() = item.id
        override val summary: String get() = "${item.code}: ${item.message}"
    }
}
