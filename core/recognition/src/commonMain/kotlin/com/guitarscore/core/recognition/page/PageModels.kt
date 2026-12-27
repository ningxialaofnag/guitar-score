package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.StageTiming
import com.guitarscore.core.recognition.contracts.Violation

/** Q-02-G3 追加的页级契约版本；不修改任何既有 LineResult/Manifest/Evidence/Schema 的冻结版本。 */
object RecognitionPageVersions {
    const val PAGE_RESULT = "recognition.page_result/1.0"
    const val PAGE_EVIDENCE_BUNDLE = "recognition.page_evidence_bundle/1"
    const val PAGE_RESULT_SCHEMA_FILE = "page-result.schema.json"
    const val PAGE_BUNDLE_SCHEMA_FILE = "page-evidence-bundle.schema.json"
}

/** 非法/不自洽的页级 JSON 或对象。调用方边界上的最终校验结果见 [PageFinalizationOutcome]/[PageBundleVerificationResult]。 */
class PageContractException(message: String) : Exception(message)

/**
 * C1 页结果信封。`lines` 按 [PageManifest.systems] 原顺序保存完整 LineResult 1.0/1.1 DTO；
 * `manifest_sha256` 只绑定原始 manifest 字节，结果哈希只绑定本对象经规范编码后的实际字节。
 */
data class RecognitionPageResult(
    val pageIndex: Int,
    val pageId: String,
    val sourceHash: String,
    val preprocessVersion: String,
    val manifestSha256: String,
    val lines: List<LineResult>,
    val schemaVersion: String = RecognitionPageVersions.PAGE_RESULT,
)

/** 一条最终行及其校核账目；不含未决解释，只按给定顺序保留输入。 */
data class PageLineOutcome(
    val line: LineResult,
    val calls: List<EvidenceCall> = emptyList(),
    val violations: List<Violation> = emptyList(),
    val corrections: List<CorrectionRecord> = emptyList(),
    val pendingList: List<PendingItem> = emptyList(),
)

/**
 * 页级 finalizer 输入。`pageWallMs` 必须是调用方显式实测的页墙钟，不从 calls.latencyMs 推算；
 * `stageTimings` 只复制调用方显式提供的页级阶段计时，空列表仅表示未提供。
 */
data class PageFinalizationRequest(
    val manifest: PageManifest,
    /** S1 产出的原始 manifest JSON 文本；其 UTF-8 字节是包内 `manifest.json`，不在 finalizer 重排。 */
    val manifestJson: String,
    val outcomes: List<PageLineOutcome>,
    val cachePolicyVersion: String,
    val pageWallMs: Long,
    val stageTimings: List<StageTiming> = emptyList(),
)

sealed interface PageFinalizationOutcome {
    /** 只有全部系统、全部身份/内容/账目校验通过才产生；仍只是页证据层，不是 AcceptedPage/Score 或产品验收。 */
    data class Accepted(
        val result: RecognitionPageResult,
        val resultJson: String,
        val evidence: RecognitionEvidence,
        val evidenceJson: String,
    ) : PageFinalizationOutcome

    /** 空白/无谱页明确不产成功页、不产 bundle；这不是错误证据，也不当可演奏页。 */
    data class Skipped(val pageIndex: Int, val pageId: String, val reason: String) : PageFinalizationOutcome

    data class Rejected(val code: String, val message: String) : PageFinalizationOutcome
}

/** 一个页证据包文件；`content` 为精确文本，`sha256` 是其 UTF-8 字节的实际哈希。 */
data class PageBundleFile(
    val name: String,
    val content: String,
    val sha256: String,
)

/**
 * B1 四文件页证据包：manifest.json（原始字节）/result.json/evidence.json/checksums.json。
 * `bundleSha256` 不写入包内（避免自指），须由调用方记到包外可信处；本对象不宣称签名/来源真实性。
 */
data class RecognitionPageEvidenceBundle(
    val bundleVersion: String,
    val files: List<PageBundleFile>,
    val manifestSha256: String,
    val resultJsonSha256: String,
    val evidenceSha256: String,
    val checksumsSha256: String,
    val bundleSha256: String,
) {
    fun file(name: String): PageBundleFile? = files.firstOrNull { it.name == name }

    companion object {
        val ORDERED_NAMES: List<String> = listOf("manifest.json", "result.json", "evidence.json", "checksums.json")
    }
}

sealed interface PageBundleVerificationResult {
    data class Verified(
        val manifest: PageManifest,
        val result: RecognitionPageResult,
        val evidence: RecognitionEvidence,
    ) : PageBundleVerificationResult

    data class Rejected(val code: String, val message: String) : PageBundleVerificationResult
}
