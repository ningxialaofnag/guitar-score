package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.StageTiming
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.verify.S4VerificationOutcome

/** S4 的完成结果可直接转成页 finalizer 输入；不重解释 violations/pending，也不改行内容。 */
fun S4VerificationOutcome.toPageLineOutcome(): PageLineOutcome = PageLineOutcome(
    line = line,
    calls = ledger.calls,
    violations = violations,
    corrections = ledger.corrections,
    pendingList = pendingList,
)

/**
 * Q-02-G3 纯 KMP 页级 finalizer：只核验/规范化/汇总，不调用模型、不改语义行、不读 IO。
 *
 * A0 在批准范围内定稿的口径：
 * - AC-17：manifest.systems 为空且 no_staff=true、quality.status=skipped → [PageFinalizationOutcome.Skipped]；
 *   其它空页/非 pass 页 → Rejected，绝不产成功页或 bundle。
 * - POL-03：pageWallMs 由调用方显式给出且 >=0；不从 calls.latency_ms 求和。
 * - POL-02：stage_timings 只复制调用方显式提供的页级列表；空列表只表示未提供。
 * - POL-04：无调用为已知零费用 0.0；任一调用 cost_usd=null 则总费用 null，不写部分和。
 * - POL-05：重复 attempt_id / violation.id / correction_id / pending.id 一律拒绝，绝不去重/改写。
 * - 失败隔离：任何一行缺失、乱序、跨页、删图或非法，整页 Rejected，不拼局部成功。
 */
object RecognitionPageFinalizer {
    private val STAGE_TIMING_STAGES = setOf("s1", "s2", "s3", "s4", "s5", "render", "network", "parse")

    fun finalize(request: PageFinalizationRequest): PageFinalizationOutcome {
        val manifest = try {
            PageManifestJson.parse(request.manifestJson)
        } catch (e: PageContractException) {
            return rejected("invalid_manifest", e.message ?: "manifest 非法")
        }
        if (manifest != request.manifest) {
            return rejected("manifest_mismatch", "typed manifest 与原始 manifest JSON 不一致")
        }
        if (request.cachePolicyVersion.isBlank()) return rejected("invalid_cache_policy", "cachePolicyVersion 不能为空")
        if (request.pageWallMs < 0) return rejected("invalid_wall_ms", "pageWallMs 不能为负")
        for ((i, timing) in request.stageTimings.withIndex()) {
            if (timing.stage !in STAGE_TIMING_STAGES) return rejected("invalid_stage_timing", "stage_timings[$i].stage 非法")
            if (timing.latencyMs < 0) return rejected("invalid_stage_timing", "stage_timings[$i].latency_ms 不能为负")
        }

        if (manifest.systems.isEmpty()) {
            if (manifest.noStaff && manifest.quality.status == "skipped") {
                return PageFinalizationOutcome.Skipped(manifest.pageIndex, manifest.pageId, "no_staff_page")
            }
            return rejected("empty_page", "manifest.systems 为空，不能形成成功页")
        }
        if (manifest.quality.status != "pass") return rejected("page_not_pass", "quality.status=${manifest.quality.status} 不进入页汇总")
        if (manifest.noStaff) return rejected("invalid_manifest_state", "no_staff=true 与 pass/非空 systems 冲突")

        val systemIds = mutableSetOf<String>()
        val orderValues = mutableSetOf<Int>()
        for ((i, system) in manifest.systems.withIndex()) {
            if (!systemIds.add(system.systemId)) return rejected("duplicate_system_id", "重复系统 '${system.systemId}'")
            if (!orderValues.add(system.order)) return rejected("duplicate_system_order", "重复系统 order=${system.order}")
            if (!system.systemId.startsWith(manifest.pageId + "-s")) {
                return rejected("cross_page_line", "systems[$i].system_id '${system.systemId}' 不属于 ${manifest.pageId}")
            }
            if (!PageCanonical.SYSTEM_ID.matches(system.systemId) || !PageCanonical.isHex64(system.cropSha256)) {
                return rejected("invalid_manifest_state", "systems[$i] 身份或裁图哈希非法")
            }
        }
        if (request.outcomes.size != manifest.systems.size) {
            return rejected("outcomes_coverage_mismatch", "outcomes=${request.outcomes.size}，systems=${manifest.systems.size}")
        }

        val lines = ArrayList<LineResult>(request.outcomes.size)
        val calls = ArrayList<EvidenceCall>()
        val violations = ArrayList<Violation>()
        val corrections = ArrayList<CorrectionRecord>()
        val pending = ArrayList<PendingItem>()

        for ((i, outcome) in request.outcomes.withIndex()) {
            val system = manifest.systems[i]
            val line = outcome.line
            if (line.systemId != system.systemId) {
                return rejected("line_system_mismatch", "outcomes[$i] 行 '${line.systemId}' 与 manifest '${system.systemId}' 顺序/身份不符")
            }
            if (line.cropSha256 != system.cropSha256) {
                return rejected("line_crop_mismatch", "outcomes[$i] crop_sha256 与 manifest 不一致")
            }
            val canonicalLine = try {
                val encoded = buildString { PageLineCanonicalJson.write(this, line) }
                LineResultParser.parse(encoded, maxChars = 4_000_000)
            } catch (e: Exception) {
                return rejected("invalid_line_result", "outcomes[$i] 行不符合 LineResult 1.0/1.1：${e.message}")
            }
            if (canonicalLine != line) {
                return rejected("invalid_line_result", "outcomes[$i] 经严格读入后与输入 DTO 不等（含 1.0 observations 冲突或非法值）")
            }
            lines += canonicalLine
            calls += outcome.calls
            violations += outcome.violations
            corrections += outcome.corrections
            pending += outcome.pendingList
        }

        checkDuplicateIds(calls.map { it.attemptId }, "attempt_id")?.let { return rejected("duplicate_id", it) }
        checkDuplicateIds(violations.map { it.id }, "violation.id")?.let { return rejected("duplicate_id", it) }
        checkDuplicateIds(corrections.map { it.correctionId }, "correction_id")?.let { return rejected("duplicate_id", it) }
        checkDuplicateIds(pending.map { it.id }, "pending.id")?.let { return rejected("duplicate_id", it) }

        val tokenIn = calls.sumOf { it.tokenIn.toLong() }
        val tokenOut = calls.sumOf { it.tokenOut.toLong() }
        if (tokenIn > Int.MAX_VALUE || tokenOut > Int.MAX_VALUE) return rejected("totals_overflow", "token 汇总超出 Int")
        val totalCost = if (calls.any { it.costUsd == null }) null else calls.sumOf { it.costUsd ?: 0.0 }
        if (totalCost != null && !totalCost.isFinite()) return rejected("invalid_totals", "总费用非有限")

        val manifestSha = Sha256.hex(request.manifestJson.encodeToByteArray())
        val pageResult = RecognitionPageResult(
            pageIndex = manifest.pageIndex,
            pageId = manifest.pageId,
            sourceHash = manifest.source.fileHash,
            preprocessVersion = manifest.preprocessVersion,
            manifestSha256 = manifestSha,
            lines = lines,
        )
        val resultJson = try {
            RecognitionPageResultJson.encode(pageResult)
        } catch (e: Exception) {
            return rejected("invalid_result", e.message ?: "页结果编码失败")
        }
        val readBack = try {
            RecognitionPageResultJson.decodeCanonical(resultJson)
        } catch (e: Exception) {
            return rejected("invalid_result", e.message ?: "页结果严格读回失败")
        }
        if (readBack != pageResult) return rejected("invalid_result", "页结果规范编码后重读与原 DTO 不等")
        val resultSha = RecognitionPageResultJson.sha256Utf8(resultJson)

        val evidenceRaw = RecognitionEvidence(
            pageIndex = manifest.pageIndex,
            pageId = manifest.pageId,
            sourceHash = manifest.source.fileHash,
            preprocessVersion = manifest.preprocessVersion,
            cachePolicyVersion = request.cachePolicyVersion,
            calls = calls,
            stageTimings = request.stageTimings.toList(),
            violations = violations,
            corrections = corrections,
            pendingList = pending,
            totals = EvidenceTotals(request.pageWallMs, calls.size, tokenIn.toInt(), tokenOut.toInt(), totalCost),
            resultJsonSha256 = resultSha,
        )
        val evidence = try {
            RecognitionPageEvidenceJson.normalize(evidenceRaw)
        } catch (e: Exception) {
            return rejected("invalid_evidence", e.message ?: "证据字段不能规范化")
        }
        for ((i, call) in evidence.calls.withIndex()) {
            if (call.systemId != null && call.systemId !in systemIds) {
                return rejected("evidence_system_mismatch", "calls[$i].system_id '${call.systemId}' 不在本页")
            }
        }
        for ((i, violation) in evidence.violations.withIndex()) {
            if (violation.pageIndex != manifest.pageIndex) {
                return rejected("invalid_evidence", "violations[$i].page_index 与本页不一致")
            }
            if (violation.systemId !in systemIds) {
                return rejected("evidence_system_mismatch", "violations[$i].system_id '${violation.systemId}' 不在本页")
            }
        }
        val evidenceJson = try {
            RecognitionPageEvidenceJson.encode(evidence)
        } catch (e: Exception) {
            return rejected("invalid_evidence", e.message ?: "证据规范编码失败")
        }
        val evidenceReadBack = try {
            RecognitionPageEvidenceJson.decodeCanonical(evidenceJson)
        } catch (e: Exception) {
            return rejected("invalid_evidence", e.message ?: "证据严格读回失败")
        }
        if (evidenceReadBack != evidence) return rejected("invalid_evidence", "证据规范编码后重读与原 DTO 不等")
        if (evidence.resultJsonSha256 != RecognitionPageEvidenceJson.sha256Utf8(resultJson)) {
            return rejected("invalid_evidence", "evidence.result_json_sha256 与实际 result.json 字节哈希不一致")
        }
        return PageFinalizationOutcome.Accepted(pageResult, resultJson, evidence, evidenceJson)
    }

    private fun checkDuplicateIds(ids: List<String>, label: String): String? {
        val seen = mutableSetOf<String>()
        for (id in ids) if (!seen.add(id)) return "$label 重复：'$id'（拒绝静默去重）"
        return null
    }

    private fun rejected(code: String, message: String): PageFinalizationOutcome.Rejected =
        PageFinalizationOutcome.Rejected(code, message)
}
