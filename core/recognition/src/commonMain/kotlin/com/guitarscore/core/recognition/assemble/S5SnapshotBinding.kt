package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.Score
import com.guitarscore.core.recognition.page.PageBundleVerificationResult
import com.guitarscore.core.recognition.page.PageCanonical
import com.guitarscore.core.recognition.page.RecognitionPageEvidenceJson
import com.guitarscore.core.recognition.page.RecognitionPageResultJson

/**
 * v71 host-declared identity of one verified page inside one whole-score capture.
 *
 * The three hashes are for the exact bytes represented by the in-memory Verified page:
 * manifestSha256 is the verified original manifest bytes; resultSha256 and evidenceSha256 are
 * the canonical page-result/evidence JSON bytes. The caller captures these values together with
 * [S5SnapshotBinding]; they are not inferred from a candidate Score.
 */
data class S5SnapshotPageBinding(
    val pageIndex: Int,
    val pageId: String,
    val sourceHash: String,
    val preprocessVersion: String,
    val manifestSha256: String,
    val resultSha256: String,
    val evidenceSha256: String,
)

/**
 * v71 explicit statement that one whole-score capture and its ordered verified pages belong
 * together. [snapshotId] is a caller-provided opaque id; this type is neither a signature nor
 * persisted evidence. The host must build the binding from the same capture as the Score.
 */
data class S5SnapshotBinding(
    val snapshotId: String,
    val scoreId: String,
    val scoreRevision: Long,
    val pages: List<S5SnapshotPageBinding>,
)

/** Result of the v71 pure consistency guard; [Admitted] never means product acceptance. */
sealed interface S5SnapshotBindingResult {
    data class Admitted(
        val snapshotId: String,
        val scoreId: String,
        val scoreRevision: Long,
        val verifiedPages: List<PageBundleVerificationResult.Verified>,
    ) : S5SnapshotBindingResult

    data class Rejected(val rejection: ScoreAssemblyRejection) : S5SnapshotBindingResult
}

/**
 * v71 K-A same-snapshot handoff guard. It checks a caller's explicit binding against the actual
 * Score and the actual Verified pages, and does not create or complete that binding.
 *
 * Rechecked here: ordered contiguous page positions, unique page ids, exact Score id/revision,
 * matching page identity/source/preprocess and all three hashes, plus manifest/result/evidence
 * agreement and evidence.result_json_sha256 against the canonical result hash. The original
 * manifest bytes cannot be reconstructed from PageManifest, so manifestSha256 remains bound
 * through Verified.result.manifestSha256; callers must only supply pages produced by the
 * existing independent bundle verifier. This guard neither proves capture completeness nor
 * authenticates the opaque snapshotId, and the current product never calls it.
 */
object S5SnapshotBindingGuard {
    fun check(
        snapshot: S5SnapshotBinding?,
        score: Score?,
        verifiedPages: List<PageBundleVerificationResult.Verified>?,
    ): S5SnapshotBindingResult {
        if (snapshot == null) return reject("snapshot_binding_missing", "snapshot", "未提供整本与页的显式快照绑定")
        if (snapshot.snapshotId.isBlank()) return reject("snapshot_id_missing", "snapshotId", "快照 id 为空白")
        if (snapshot.scoreId.isBlank()) return reject("snapshot_score_id_missing", "scoreId", "快照未声明整谱 id")
        if (snapshot.scoreRevision <= 0L) {
            return reject("snapshot_score_revision_invalid", "scoreRevision", "整谱修订号必须为正数")
        }
        if (snapshot.pages.isEmpty()) return reject("snapshot_pages_required", "pages", "快照必须声明至少一页已核页")
        val seenPageIds = mutableSetOf<String>()
        snapshot.pages.forEachIndexed { index, page ->
            if (page.pageIndex != index) {
                return reject(
                    "snapshot_page_order_or_duplicate", "pages[$index].pageIndex",
                    "声明页位置必须从 0 起连续递增，期望 $index，实际 ${page.pageIndex}",
                )
            }
            if (page.pageId.isBlank()) {
                return reject("snapshot_page_identity_missing", "pages[$index].pageId", "页 id 为空白")
            }
            if (!seenPageIds.add(page.pageId)) {
                return reject("snapshot_page_order_or_duplicate", "pages[$index].pageId", "声明页 id 重复：${page.pageId}")
            }
            if (page.sourceHash.isBlank()) {
                return reject("snapshot_page_identity_missing", "pages[$index].sourceHash", "来源哈希为空白")
            }
            if (page.preprocessVersion.isBlank()) {
                return reject("snapshot_page_identity_missing", "pages[$index].preprocessVersion", "预处理版本为空白")
            }
            for ((field, value) in listOf(
                "sourceHash" to page.sourceHash,
                "manifestSha256" to page.manifestSha256,
                "resultSha256" to page.resultSha256,
                "evidenceSha256" to page.evidenceSha256,
            )) {
                if (!PageCanonical.isHex64(value)) {
                    return reject("snapshot_page_hash_invalid", "pages[$index].$field", "应为 64 位小写 hex")
                }
            }
        }
        if (score == null) return reject("snapshot_score_missing", "score", "同快照整谱对象缺失")
        if (score.score_id != snapshot.scoreId) {
            return reject("snapshot_score_id_mismatch", "score.score_id", "整谱 id 与快照声明不一致")
        }
        if (score.score_revision != snapshot.scoreRevision) {
            return reject("snapshot_score_revision_mismatch", "score.score_revision", "整谱修订号与快照声明不一致")
        }
        if (verifiedPages == null) return reject("snapshot_verified_pages_missing", "verifiedPages", "同快照已核页列表缺失")
        if (verifiedPages.isEmpty()) return reject("snapshot_verified_pages_required", "verifiedPages", "至少需要一页已核页")
        if (verifiedPages.size != snapshot.pages.size) {
            return reject(
                "snapshot_page_count_mismatch", "verifiedPages",
                "已核页数 ${verifiedPages.size} 与快照声明页数 ${snapshot.pages.size} 不一致",
            )
        }
        snapshot.pages.forEachIndexed { index, expected ->
            val actual = verifiedPages[index]
            val manifest = actual.manifest
            val result = actual.result
            val evidence = actual.evidence
            if (manifest.pageIndex != result.pageIndex || manifest.pageIndex != evidence.pageIndex ||
                manifest.pageId != result.pageId || manifest.pageId != evidence.pageId ||
                manifest.source.fileHash != result.sourceHash || manifest.source.fileHash != evidence.sourceHash ||
                manifest.preprocessVersion != result.preprocessVersion ||
                manifest.preprocessVersion != evidence.preprocessVersion
            ) {
                return reject(
                    "snapshot_page_internal_mismatch", "verifiedPages[$index]",
                    "该 Verified 的 manifest/result/evidence 页身份、来源或预处理版本不一致",
                )
            }
            val resultSha = try {
                RecognitionPageResultJson.sha256(result)
            } catch (e: Exception) {
                return reject("snapshot_page_unhashable", "verifiedPages[$index].result", "页结果无法规范编码：${e.message}")
            }
            val evidenceSha = try {
                RecognitionPageEvidenceJson.sha256(evidence)
            } catch (e: Exception) {
                return reject("snapshot_page_unhashable", "verifiedPages[$index].evidence", "页证据无法规范编码：${e.message}")
            }
            if (evidence.resultJsonSha256 != resultSha) {
                return reject(
                    "snapshot_page_internal_mismatch", "verifiedPages[$index].evidence.result_json_sha256",
                    "页证据的 result_json_sha256 与该 Verified 的规范页结果哈希不一致",
                )
            }
            if (manifest.pageIndex != expected.pageIndex || manifest.pageId != expected.pageId) {
                return reject(
                    "snapshot_page_identity_mismatch", "pages[$index].pageId",
                    "页序号或页 id 与快照声明不一致（期望 ${expected.pageId}）",
                )
            }
            if (manifest.source.fileHash != expected.sourceHash ||
                manifest.preprocessVersion != expected.preprocessVersion
            ) {
                return reject(
                    "snapshot_page_source_mismatch", "pages[$index].sourceHash",
                    "页来源哈希或预处理版本与快照声明不一致",
                )
            }
            for ((field, expectedHash, actualHash) in listOf(
                Triple("manifestSha256", expected.manifestSha256, result.manifestSha256),
                Triple("resultSha256", expected.resultSha256, resultSha),
                Triple("evidenceSha256", expected.evidenceSha256, evidenceSha),
            )) {
                if (expectedHash != actualHash) {
                    return reject(
                        "snapshot_page_hash_mismatch", "pages[$index].$field",
                        "$field 与快照声明不一致",
                    )
                }
            }
        }
        return S5SnapshotBindingResult.Admitted(
            snapshot.snapshotId, snapshot.scoreId, snapshot.scoreRevision, verifiedPages.toList(),
        )
    }

    private fun reject(code: String, field: String, detail: String): S5SnapshotBindingResult.Rejected =
        S5SnapshotBindingResult.Rejected(ScoreAssemblyRejection(code, field, detail))
}

/**
 * Result of the v71 bound handoff. The nested [binding] and [candidate] remain available for
 * audit; [score] is exposed only when both the snapshot guard and every unchanged v69 gate pass.
 */
data class S5SnapshotBoundCandidateResult(
    val binding: S5SnapshotBindingResult,
    val candidate: S5ProductCandidateResult?,
) {
    val admitted: Boolean
        get() = binding is S5SnapshotBindingResult.Admitted && candidate?.admitted == true

    val score: Score?
        get() = if (admitted) candidate?.score else null

    val rejections: List<ScoreAssemblyRejection>
        get() = when (binding) {
            is S5SnapshotBindingResult.Admitted -> candidate?.rejections ?: emptyList()
            is S5SnapshotBindingResult.Rejected -> listOf(binding.rejection)
        }

    val gaps: List<S5UpstreamGap>
        get() = candidate?.gaps ?: emptyList()
}

/**
 * v71 pure commonMain wrapper. It runs K-A before the unchanged v69 entry and never invokes v69
 * when the explicit snapshot binding fails. A passing binding still has to pass all v68 context
 * and v67/v66/v65 gates; this wrapper produces no evidence and is not wired to the product.
 */
object S5SnapshotBoundCandidateEntry {
    fun assemble(
        snapshot: S5SnapshotBinding?,
        score: Score?,
        contextEvidence: S5ProductContextEvidence,
        verifiedPages: List<PageBundleVerificationResult.Verified>?,
        supplements: S5UpstreamSupplements?,
    ): S5SnapshotBoundCandidateResult {
        val binding = S5SnapshotBindingGuard.check(snapshot, score, verifiedPages)
        if (binding !is S5SnapshotBindingResult.Admitted) {
            return S5SnapshotBoundCandidateResult(binding, candidate = null)
        }
        val candidate = S5ProductCandidateEntry.assemble(
            score, contextEvidence, binding.verifiedPages, supplements,
        )
        return S5SnapshotBoundCandidateResult(binding, candidate)
    }
}
