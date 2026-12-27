package com.guitarscore.core.recognition.assemble

import com.guitarscore.core.recognition.AcceptedPage
import com.guitarscore.core.recognition.AssembledDraft
import com.guitarscore.core.recognition.ScoreAssembler

/**
 * S5/V21-501 interim implementation of the existing [ScoreAssembler] boundary.
 *
 * It is deliberately fail-closed: until G1/G2 define the missing global sources/conversions, it cannot produce an
 * honest Score. It returns `score = null` for every input, keeps page evidence and all pending items in input order,
 * and reports deterministic warnings from [ScoreAssemblyAuditor]. Unknowns are never cleared and no default is guessed.
 */
class FailClosedScoreAssembler : ScoreAssembler {
    override fun assembleScore(pages: List<AcceptedPage>): AssembledDraft {
        val report = ScoreAssemblyAuditor.audit(pages)
        val dataCounts = report.dataGaps.groupingBy { it.code }.eachCount().entries.sortedBy { it.key }
        val dataSummary = if (dataCounts.isEmpty()) "none" else dataCounts.joinToString(",") { "${it.key}=${it.value}" }
        return AssembledDraft(
            score = null,
            pendingList = pages.flatMap { it.evidence.pendingList },
            evidence = pages.map { it.evidence },
            warnings = listOf(
                "score_not_assembled: fail-closed until approved S5 context/conversion policies exist",
                "score_data_gaps=${report.dataGaps.size}: $dataSummary",
                "score_policy_gaps=${report.policyGaps.size}: ${report.policyGaps.joinToString(",") { it.code }}",
            ),
        )
    }
}
