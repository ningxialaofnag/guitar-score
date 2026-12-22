package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.preprocess.Sha256

/**
 * B1 页证据包 builder。输入 accepted 必须来自 finalizer 的规范结果；builder 独立重算
 * 各文件实际 UTF-8 字节哈希并调用 verifier 自检，拒绝任何不一致后返回对象。不写文件/不联网。
 */
object RecognitionPageEvidenceBundleBuilder {
    const val VERSION: String = RecognitionPageVersions.PAGE_EVIDENCE_BUNDLE

    fun build(manifestJson: String, accepted: PageFinalizationOutcome.Accepted): RecognitionPageEvidenceBundle {
        val manifestSha = sha256Utf8(manifestJson)
        require(accepted.result.manifestSha256 == manifestSha) {
            "页结果 manifest_sha256 与传入 manifest 原始字节不一致"
        }
        val canonicalResult = try {
            RecognitionPageResultJson.encode(accepted.result)
        } catch (e: Exception) {
            throw IllegalArgumentException("页结果无法规范编码：${e.message}", e)
        }
        require(canonicalResult == accepted.resultJson) { "accepted.resultJson 不是该页结果的规范字节" }
        val canonicalEvidence = try {
            RecognitionPageEvidenceJson.encode(accepted.evidence)
        } catch (e: Exception) {
            throw IllegalArgumentException("页证据无法规范编码：${e.message}", e)
        }
        require(canonicalEvidence == accepted.evidenceJson) { "accepted.evidenceJson 不是该页证据的规范字节" }
        val resultSha = sha256Utf8(accepted.resultJson)
        val evidenceSha = sha256Utf8(accepted.evidenceJson)
        require(accepted.evidence.resultJsonSha256 == resultSha) { "证据的 result_json_sha256 与实际 result.json 字节不一致" }
        require(accepted.evidence.pageIndex == accepted.result.pageIndex &&
            accepted.evidence.pageId == accepted.result.pageId &&
            accepted.evidence.sourceHash == accepted.result.sourceHash &&
            accepted.evidence.preprocessVersion == accepted.result.preprocessVersion) {
            "页结果与页证据身份不一致"
        }

        val payloads = listOf(
            PageBundleFile("manifest.json", manifestJson, manifestSha),
            PageBundleFile("result.json", accepted.resultJson, resultSha),
            PageBundleFile("evidence.json", accepted.evidenceJson, evidenceSha),
        )
        val checksumsText = encodeChecksums(payloads)
        val checksumsSha = sha256Utf8(checksumsText)
        val files = payloads + PageBundleFile("checksums.json", checksumsText, checksumsSha)
        val root = computeBundleRoot(files)
        val bundle = RecognitionPageEvidenceBundle(
            bundleVersion = VERSION,
            files = files,
            manifestSha256 = manifestSha,
            resultJsonSha256 = resultSha,
            evidenceSha256 = evidenceSha,
            checksumsSha256 = checksumsSha,
            bundleSha256 = root,
        )
        when (val verified = RecognitionPageEvidenceBundleVerifier.verify(bundle, root)) {
            is PageBundleVerificationResult.Verified -> Unit
            is PageBundleVerificationResult.Rejected -> throw IllegalArgumentException("页证据包未通过独立校验：${verified.code}: ${verified.message}")
        }
        return bundle
    }

    internal fun sha256Utf8(text: String): String = Sha256.hex(text.encodeToByteArray())

    /** checksums.json 的规范文本：三 payload 固定顺序，各自实际 UTF-8 字节数与 SHA-256。 */
    internal fun encodeChecksums(payloads: List<PageBundleFile>): String {
        require(payloads.map { it.name } == listOf("manifest.json", "result.json", "evidence.json")) { "payload 文件集/顺序非法" }
        return buildString {
            append('{')
            PageCanonical.appendField(this, "schema_version", VERSION)
            append(','); PageCanonical.appendString(this, "files"); append(":[")
            payloads.forEachIndexed { i, f ->
                if (i > 0) append(',')
                append('{')
                PageCanonical.appendField(this, "name", f.name)
                append(','); PageCanonical.appendField(this, "bytes", f.content.encodeToByteArray().size)
                append(','); PageCanonical.appendField(this, "sha256", f.sha256)
                append('}')
            }
            append("]}")
        }
    }

    /** 版本 + 有序四文件名/实际哈希的领域分隔 SHA-256；不写入包内，由调用方另行保存/比对。 */
    internal fun computeBundleRoot(files: List<PageBundleFile>): String {
        val material = buildString {
            append(VERSION).append('\n')
            for (f in files) append(f.name).append(':').append(f.sha256).append('\n')
        }
        return Sha256.hex(material.encodeToByteArray())
    }
}
