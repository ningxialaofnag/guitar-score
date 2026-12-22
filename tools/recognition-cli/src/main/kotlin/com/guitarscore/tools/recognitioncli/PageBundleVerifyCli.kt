package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.page.PageBundleFile
import com.guitarscore.core.recognition.page.PageBundleVerificationResult
import com.guitarscore.core.recognition.page.RecognitionPageEvidenceBundle
import com.guitarscore.core.recognition.page.RecognitionPageEvidenceBundleVerifier
import com.guitarscore.core.recognition.page.RecognitionPageVersions
import com.guitarscore.core.recognition.preprocess.Sha256
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

private fun verifyUsage(): String =
    "recognition-cli verify-page-bundle --dir <四文件页证据包目录> --expected-root <包外可信根sha256>\n" +
        "  独立从磁盘实际字节重算文件哈希/checksums/根并严格解析 manifest、result、evidence；不调模型、不读断点。"

/** 只读独立小工具：输入目录必须恰含四个固定文件，凭外部可信根验证；任何伪造/篡改返回退出码 2。 */
internal fun runVerifyPageBundle(args: Array<String>) {
    var dir: String? = null
    var expected: String? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--dir" -> dir = args.getOrNull(++i) ?: error("缺少 --dir 的值\n${verifyUsage()}")
            "--expected-root" -> expected = args.getOrNull(++i) ?: error("缺少 --expected-root 的值\n${verifyUsage()}")
            "--help", "-h" -> { println(verifyUsage()); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n${verifyUsage()}")
        }
        i++
    }
    val dirPath = Path.of(dir ?: error("缺少 --dir\n${verifyUsage()}"))
    if (!dirPath.isDirectory()) error("--dir 不是目录：$dirPath")
    val root = expected ?: error("缺少 --expected-root\n${verifyUsage()}")
    val r = verifyPageBundleDirectory(dirPath, root)
    println(
        "{\"ok\":true,\"bundle_sha256\":\"${root}\",\"page_index\":${r.manifest.pageIndex},\"page_id\":\"${r.manifest.pageId}\"," +
            "\"systems\":${r.result.lines.size},\"calls\":${r.evidence.totals.calls}," +
            "\"violations\":${r.evidence.violations.size},\"pending\":${r.evidence.pendingList.size}," +
            "\"result_json_sha256\":\"${r.evidence.resultJsonSha256}\"}",
    )
}

/** Recomputes everything from the four on-disk payloads; returns only an independently verified bundle. */
internal fun verifyPageBundleDirectory(dirPath: Path, root: String): PageBundleVerificationResult.Verified {
    val expectedNames = RecognitionPageEvidenceBundle.ORDERED_NAMES
    val present = Files.list(dirPath).use { stream -> stream.map { it.fileName.toString() }.sorted().toList() }
    val expectedSorted = expectedNames.sorted()
    if (present != expectedSorted) {
        error("页证据包校验失败：file_set_mismatch: 目录必须恰含 ${expectedNames.joinToString()}，实际 $present")
    }
    val files = expectedNames.map { name ->
        val path = dirPath.resolve(name)
        if (!path.isRegularFile()) error("页证据包校验失败：file_set_mismatch: $name 不是普通文件")
        val bytes = Files.readAllBytes(path)
        PageBundleFile(name, decodeStrictUtf8(bytes, name), Sha256.hex(bytes))
    }
    val derived = RecognitionPageEvidenceBundle(
        bundleVersion = RecognitionPageVersions.PAGE_EVIDENCE_BUNDLE,
        files = files,
        manifestSha256 = files[0].sha256,
        resultJsonSha256 = files[1].sha256,
        evidenceSha256 = files[2].sha256,
        checksumsSha256 = files[3].sha256,
        bundleSha256 = root,
    )
    return when (val r = RecognitionPageEvidenceBundleVerifier.verify(derived, root)) {
        is PageBundleVerificationResult.Rejected -> error("页证据包校验失败：${r.code}: ${r.message}")
        is PageBundleVerificationResult.Verified -> r
    }
}

private fun decodeStrictUtf8(bytes: ByteArray, name: String): String {
    val decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: Exception) {
        error("页证据包校验失败：${name} 不是合法 UTF-8")
    }
}
