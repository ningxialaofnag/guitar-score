package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.Score
import com.guitarscore.contract.Tuning

/**
 * Which product in-memory state is being offered as whole-score context.
 *
 * A proofreading page cache is not a whole score (its id is temporary and its content is
 * one page), so it must never silently become S5 whole-score evidence.
 */
enum class S5ProductStateScope {
    WHOLE_SCORE,
    RECOGNITION_PAGE_CACHE,
    UNKNOWN,
}

/**
 * Collections whose emptiness cannot be read as "verified none" from a frozen Score alone.
 * An absence in the product object can come from a parser/recognition default, so the host
 * supplies each empty-list attestation explicitly, keyed by this enum.
 */
enum class S5ProductEmptyCollection(val field: String) {
    REVISION_HISTORY("revision_history"),
    PLAYBACK_MAP("playback_map"),
    SLURS("slurs"),
    TEMPO_MAP("tempo_map"),
    KEY_SIGNATURES("key_signatures"),
    TIME_SIGNATURES("time_signatures"),
    REHEARSAL_MARKS("rehearsal_marks"),
    UNPARSED_NODES("unparsed_nodes"),
    HARMONIES("harmonies"),
}

/**
 * Facts the host must state in addition to a frozen Score. None of these can be inferred
 * from a default Score value:
 *
 * - [tuningBasis]: whether the verified score marks a non-standard tuning, or explicitly
 *   does not mark one (then S5 Phase A applies the user's standard-tuning rule);
 * - [writtenToSoundingSemitonesByPart]: per-part written-to-sounding offset; never derived
 *   from capo or a classical-guitar convention;
 * - [emptyCollectionAttestations]: one explicit "verified none" statement for every empty
 *   Score collection that is offered as S5 context. Blank statements count as absent.
 */
data class S5ProductContextEvidence(
    val stateScope: S5ProductStateScope,
    val tuningBasis: S5TuningEvidence? = null,
    val writtenToSoundingSemitonesByPart: Map<String, Int>? = null,
    val emptyCollectionAttestations: Map<S5ProductEmptyCollection, String> = emptyMap(),
)

/**
 * Result of adapting product state. [admission] already includes adapter-level conflicts
 * (wrong state scope, tuning disagreement) as well as all unchanged Phase-A rejections.
 * A non-null [context] is therefore not by itself proof of admission.
 */
data class S5ProductContextAdaptation(
    val context: S5ScoreAssemblyContext?,
    val admission: S5ContextAdmissionResult,
    val adapterRejections: List<ScoreAssemblyRejection> = emptyList(),
) {
    val admitted: Boolean get() = context != null && adapterRejections.isEmpty() && admission.admitted
    val rejections: List<ScoreAssemblyRejection> get() = admission.rejections
}

/**
 * Pure commonMain forward adapter from the product's current whole-score [Score] to the
 * explicit S5 Phase-A context. It never produces a candidate Score, reads files/clock or
 * calls a model. The mapping is intentionally only a carrier: the existing
 * [S5ContextAdmission] remains the gate, and missing/unproven facts stay null or
 * un-attested instead of receiving defaults.
 */
object S5ProductContextAdapter {
    fun adapt(
        score: Score?,
        evidence: S5ProductContextEvidence,
    ): S5ProductContextAdaptation {
        if (score == null) {
            return S5ProductContextAdaptation(context = null, admission = S5ContextAdmission.check(null))
        }
        if (evidence.stateScope != S5ProductStateScope.WHOLE_SCORE) {
            val rejection = ScoreAssemblyRejection(
                code = "unsupported_product_state_scope",
                field = "score_scope",
                detail = "只有完整曲目的当前状态可提供整谱上下文；识别页缓存或未知范围不能冒充整谱",
            )
            return S5ProductContextAdaptation(
                context = null,
                admission = S5ContextAdmissionResult(
                    admitted = false,
                    derivedVersion = null,
                    resolvedTuning = null,
                    rejections = listOf(rejection),
                ),
                adapterRejections = listOf(rejection),
            )
        }

        fun attestation(collection: S5ProductEmptyCollection): String? =
            evidence.emptyCollectionAttestations[collection]?.takeIf { it.isNotBlank() }

        val context = S5ScoreAssemblyContext(
            scoreId = score.score_id,
            scoreRevision = score.score_revision,
            meta = score.meta,
            source = score.source,
            revisionHistory = S5VerifiedList(
                score.revision_history,
                attestation(S5ProductEmptyCollection.REVISION_HISTORY),
            ),
            tuning = evidence.tuningBasis,
            capo = score.capo,
            ticksPerQuarter = score.ticks_per_quarter,
            parts = score.parts,
            writtenToSoundingSemitonesByPart = evidence.writtenToSoundingSemitonesByPart,
            playbackMap = S5VerifiedPlayback(
                score.playback_map,
                attestation(S5ProductEmptyCollection.PLAYBACK_MAP),
            ),
            slurs = S5VerifiedList(score.slurs, attestation(S5ProductEmptyCollection.SLURS)),
            tempoMap = S5VerifiedList(score.tempo_map, attestation(S5ProductEmptyCollection.TEMPO_MAP)),
            keySignatures = S5VerifiedList(
                score.key_signatures,
                attestation(S5ProductEmptyCollection.KEY_SIGNATURES),
            ),
            timeSignatures = S5VerifiedList(
                score.time_signatures,
                attestation(S5ProductEmptyCollection.TIME_SIGNATURES),
            ),
            rehearsalMarks = S5VerifiedList(
                score.rehearsal_marks,
                attestation(S5ProductEmptyCollection.REHEARSAL_MARKS),
            ),
            unparsedNodes = S5VerifiedList(
                score.unparsed_nodes,
                attestation(S5ProductEmptyCollection.UNPARSED_NODES),
            ),
            harmonies = S5VerifiedList(
                score.harmonies,
                attestation(S5ProductEmptyCollection.HARMONIES),
            ),
        )

        val adapterRejections = tuningConsistency(score.tuning, evidence.tuningBasis)
        val phaseA = S5ContextAdmission.check(context)
        val rejections = adapterRejections + phaseA.rejections
        val admitted = rejections.isEmpty()
        val admission = S5ContextAdmissionResult(
            admitted = admitted,
            derivedVersion = if (admitted) phaseA.derivedVersion else null,
            resolvedTuning = if (admitted) phaseA.resolvedTuning else null,
            rejections = rejections,
        )
        return S5ProductContextAdaptation(context, admission, adapterRejections)
    }

    private fun tuningConsistency(
        scoreTuning: Tuning,
        basis: S5TuningEvidence?,
    ): List<ScoreAssemblyRejection> = when (basis) {
        null -> emptyList()
        S5TuningEvidence.NotMarkedInVerifiedScore ->
            if (scoreTuning == S5ContextAdmission.standardTuning) {
                emptyList()
            } else {
                listOf(
                    ScoreAssemblyRejection(
                        code = "product_score_tuning_conflict",
                        field = "tuning",
                        detail = "宿主称谱面未标非标定弦，但当前 Score 携带非标准快照；不静默替换为默认",
                    ),
                )
            }
        is S5TuningEvidence.Declared ->
            if (scoreTuning == basis.tuning) {
                emptyList()
            } else {
                listOf(
                    ScoreAssemblyRejection(
                        code = "product_score_tuning_conflict",
                        field = "tuning",
                        detail = "宿主声明的谱面定弦快照与当前 Score 的 tuning 不一致",
                    ),
                )
            }
    }
}
