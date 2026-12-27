package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.Score
import com.guitarscore.core.recognition.page.PageBundleVerificationResult

/**
 * v69 internal composition result: whole-score product context first, verified-page/supplement
 * candidate second. Neither step replaces the other.
 *
 * [admitted] requires every layer to agree and [candidate] to hold a Score; [score] additionally
 * returns null whenever any layer is not admitted. The nested objects stay available for audit.
 */
data class S5ProductCandidateResult(
    val adaptation: S5ProductContextAdaptation,
    val upstream: S5UpstreamAssemblyResult?,
    val candidate: S5ScoreCandidateResult,
) {
    val admitted: Boolean
        get() = adaptation.admitted &&
            upstream != null &&
            upstream.gaps.isEmpty() &&
            candidate.admitted &&
            candidate.score != null

    val score: Score?
        get() = if (admitted) candidate.score else null

    val rejections: List<ScoreAssemblyRejection>
        get() = adaptation.rejections + (upstream?.candidate?.rejections ?: emptyList())

    val gaps: List<S5UpstreamGap>
        get() = upstream?.gaps ?: emptyList()
}

/**
 * v69 pure commonMain composition entry. It runs the unchanged v68 product-state adapter and only
 * hands an *admitted* context to the unchanged v67 upstream candidate entry.
 *
 * Calling the upstream entry with a non-null but adapter-rejected context (for example a tuning
 * conflict) could otherwise reach a later gate without the adapter's own refusal. Therefore any
 * adapter rejection stops before projection/candidate assembly and returns score=null.
 *
 * This is still an internal acceptance path: it receives an already-current whole Score and
 * already-verified page bundles from the caller, never reads product storage/clock/files, never
 * bypasses D-093, and is not called by the product, runner, CLI or FailClosedScoreAssembler.
 */
object S5ProductCandidateEntry {
    fun assemble(
        score: Score?,
        contextEvidence: S5ProductContextEvidence,
        verifiedPages: List<PageBundleVerificationResult.Verified>?,
        supplements: S5UpstreamSupplements?,
    ): S5ProductCandidateResult {
        val adaptation = S5ProductContextAdapter.adapt(score, contextEvidence)
        val context = adaptation.context
        if (!adaptation.admitted || context == null) {
            val blocked = S5ScoreCandidateResult(
                admitted = false,
                score = null,
                rejections = adaptation.rejections,
                validationIssues = emptyList(),
                unresolvedItems = emptyList(),
            )
            return S5ProductCandidateResult(adaptation, upstream = null, candidate = blocked)
        }
        val upstream = S5UpstreamCandidateEntry.assemble(context, verifiedPages, supplements)
        return S5ProductCandidateResult(adaptation, upstream, upstream.candidate)
    }
}
