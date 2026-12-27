package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.preprocess.Sha256

/**
 * 独立页包 verifier：只看对象里的实际文本/字节与外部可信根，不读 runner completed/断点，
 * 不相信调用方给的派生哈希。验证顺序先完整性（文件集、实际哈希、checksums、根），
 * 再严格解析与绑定（manifest→规范 result→规范 evidence→totals/ID）。返回 Rejected 而非抛异常。
 */
object RecognitionPageEvidenceBundleVerifier {
    private val ORDERED = RecognitionPageEvidenceBundle.ORDERED_NAMES

    fun verify(bundle: RecognitionPageEvidenceBundle, expectedBundleSha256: String): PageBundleVerificationResult {
        if (!PageCanonical.isHex64(expectedBundleSha256)) return reject("invalid_expected_root", "外部可信根应为 64 位小写 hex")
        if (bundle.bundleVersion != RecognitionPageEvidenceBundleBuilder.VERSION) return reject("bundle_version_mismatch", "bundleVersion 非法")
        val files = bundle.files
        if (files.map { it.name } != ORDERED) return reject("file_set_mismatch", "文件必须恰为 manifest.json,result.json,evidence.json,checksums.json 且顺序固定")
        val actual = ArrayList<String>(files.size)
        for (f in files) {
            if (f.content.isEmpty()) return reject("empty_file", "${f.name} 为空")
            val sha = Sha256.hex(f.content.encodeToByteArray())
            if (f.sha256 != sha) return reject("file_hash_mismatch", "${f.name} 声明哈希与实际字节不一致")
            actual += sha
        }
        val root = RecognitionPageEvidenceBundleBuilder.computeBundleRoot(files)
        if (root != expectedBundleSha256) return reject("bundle_root_mismatch", "包根哈希与外部可信根不一致")
        if (bundle.bundleSha256 != root ||
            bundle.manifestSha256 != actual[0] || bundle.resultJsonSha256 != actual[1] ||
            bundle.evidenceSha256 != actual[2] || bundle.checksumsSha256 != actual[3]) {
            return reject("bundle_metadata_mismatch", "包对象的派生哈希与文件不一致")
        }

        val payloads = files.take(3)
        val actualPayloads = payloads.mapIndexed { i, f -> PageBundleFile(f.name, f.content, actual[i]) }
        val canonicalChecksums = RecognitionPageEvidenceBundleBuilder.encodeChecksums(actualPayloads)
        if (files[3].content != canonicalChecksums) return reject("checksum_mismatch", "checksums.json 与三 payload 实际字节不一致或非规范文本")

        val manifest = try {
            PageManifestJson.parse(files[0].content)
        } catch (e: PageContractException) {
            return reject("manifest_invalid", e.message ?: "manifest 非法")
        }
        if (manifest.systems.isEmpty() || manifest.quality.status != "pass" || manifest.noStaff) {
            return reject("page_not_accepted", "manifest 不是可接受的 pass/非空页")
        }
        val seenSys = mutableSetOf<String>()
        val seenOrder = mutableSetOf<Int>()
        for (s in manifest.systems) {
            if (!seenSys.add(s.systemId) || !seenOrder.add(s.order)) return reject("manifest_invalid", "systems 身份/order 重复")
            if (!s.systemId.startsWith(manifest.pageId + "-s")) return reject("cross_page_line", "manifest system 不属于本页")
        }

        val result = try {
            RecognitionPageResultJson.decodeCanonical(files[1].content)
        } catch (e: PageContractException) {
            return reject("page_result_invalid", e.message ?: "page result 非法")
        }
        if (result.manifestSha256 != actual[0]) return reject("manifest_hash_mismatch", "result.manifest_sha256 与 manifest.json 实际字节不一致")
        if (result.pageIndex != manifest.pageIndex || result.pageId != manifest.pageId ||
            result.sourceHash != manifest.source.fileHash || result.preprocessVersion != manifest.preprocessVersion) {
            return reject("page_identity_mismatch", "result 与 manifest 的页身份/来源/预处理版本不一致")
        }
        if (result.lines.size != manifest.systems.size) return reject("lines_coverage_mismatch", "lines 数与 manifest systems 不一致")
        for (i in result.lines.indices) {
            val line = result.lines[i]
            val sys = manifest.systems[i]
            if (line.systemId != sys.systemId) return reject("line_system_mismatch", "lines[$i] 与 manifest 顺序/系统身份不一致")
            if (line.cropSha256 != sys.cropSha256) return reject("line_crop_mismatch", "lines[$i] crop_sha256 与 manifest 不一致")
        }

        val evidence = try {
            RecognitionPageEvidenceJson.decodeCanonical(files[2].content)
        } catch (e: PageContractException) {
            return reject("evidence_invalid", e.message ?: "evidence 非法")
        }
        if (evidence.pageIndex != manifest.pageIndex || evidence.pageId != manifest.pageId ||
            evidence.sourceHash != manifest.source.fileHash || evidence.preprocessVersion != manifest.preprocessVersion) {
            return reject("evidence_identity_mismatch", "evidence 与 manifest 的页身份/来源/预处理版本不一致")
        }
        if (evidence.resultJsonSha256 != actual[1]) return reject("result_hash_mismatch", "evidence.result_json_sha256 与 result.json 实际字节不一致")
        checkTotals(evidence)?.let { return it }
        checkEvidenceScope(evidence, manifest)?.let { return it }

        return PageBundleVerificationResult.Verified(manifest, result, evidence)
    }

    private fun checkTotals(e: RecognitionEvidence): PageBundleVerificationResult.Rejected? {
        if (e.totals.calls != e.calls.size) return reject("totals_mismatch", "totals.calls 与 calls.size 不一致")
        val tin = e.calls.sumOf { it.tokenIn.toLong() }
        val tout = e.calls.sumOf { it.tokenOut.toLong() }
        if (tin != e.totals.tokenIn.toLong() || tout != e.totals.tokenOut.toLong()) return reject("totals_mismatch", "totals token 与 calls 求和不一致")
        val expectedCost = if (e.calls.any { it.costUsd == null }) null else e.calls.sumOf { it.costUsd ?: 0.0 }
        if (expectedCost != e.totals.costUsd) return reject("totals_mismatch", "totals.cost_usd 与 calls 不一致（未知不得写 0/部分和）")
        if (e.totals.wallMs < 0) return reject("totals_mismatch", "wall_ms 为负")
        return null
    }

    private fun checkEvidenceScope(e: RecognitionEvidence, manifest: com.guitarscore.core.recognition.contracts.PageManifest): PageBundleVerificationResult.Rejected? {
        val ids = manifest.systems.map { it.systemId }.toSet()
        if (duplicate(e.calls.map { it.attemptId }) != null) return reject("duplicate_id", "attempt_id 重复")
        if (duplicate(e.violations.map { it.id }) != null) return reject("duplicate_id", "violation.id 重复")
        if (duplicate(e.corrections.map { it.correctionId }) != null) return reject("duplicate_id", "correction_id 重复")
        if (duplicate(e.pendingList.map { it.id }) != null) return reject("duplicate_id", "pending.id 重复")
        for (c in e.calls) {
            if (c.systemId != null && c.systemId !in ids) return reject("evidence_system_mismatch", "call '${c.attemptId}' 指向非本页系统")
        }
        for (v in e.violations) {
            if (v.pageIndex != manifest.pageIndex) return reject("evidence_identity_mismatch", "violation '${v.id}' 页号不符")
            if (v.systemId !in ids) return reject("evidence_system_mismatch", "violation '${v.id}' 系统不在本页")
        }
        return null
    }

    private fun duplicate(ids: List<String>): String? {
        val seen = mutableSetOf<String>()
        for (id in ids) if (!seen.add(id)) return id
        return null
    }

    private fun reject(code: String, message: String): PageBundleVerificationResult.Rejected =
        PageBundleVerificationResult.Rejected(code, message)
}
