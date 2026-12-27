package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.assemble.ScoreAssemblyAuditor
import com.guitarscore.core.recognition.assemble.asAcceptedPage
import java.nio.file.Path
import kotlin.io.path.isDirectory

private fun scoreAuditUsage(): String =
    "recognition-cli score-assembly-audit --dir <四文件页证据包目录> --expected-root <包外可信根sha256>\n" +
        "  先独立从磁盘字节验包，再报告 Score 汇总所需语义缺口与未定的全局政策；只读、不调模型、不产出 Score。"

/**
 * S5/V21-501 read-only diagnostic. Verification failure exits 2. A successful audit is NOT a ready Score:
 * the printed boolean and gap counts make the distinction explicit.
 */
internal fun runScoreAssemblyAudit(args: Array<String>) {
    var dir: String? = null
    var expected: String? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--dir" -> dir = args.getOrNull(++i) ?: error("缺少 --dir 的值\n${scoreAuditUsage()}")
            "--expected-root" -> expected = args.getOrNull(++i) ?: error("缺少 --expected-root 的值\n${scoreAuditUsage()}")
            "--help", "-h" -> { println(scoreAuditUsage()); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n${scoreAuditUsage()}")
        }
        i++
    }
    val dirPath = Path.of(dir ?: error("缺少 --dir\n${scoreAuditUsage()}"))
    if (!dirPath.isDirectory()) error("--dir 不是目录：$dirPath")
    val root = expected ?: error("缺少 --expected-root\n${scoreAuditUsage()}")
    val verified = verifyPageBundleDirectory(dirPath, root)
    val report = ScoreAssemblyAuditor.audit(listOf(verified.asAcceptedPage()))
    val codeCounts = report.dataGaps.groupingBy { it.code }.eachCount().toSortedMap()
    val codesJson = codeCounts.entries.joinToString(",") { "\"${it.key}\":${it.value}" }
    val policyJson = report.policyGaps.joinToString(",") { "\"${it.code}\"" }
    println(
        "{\"ok\":true,\"bundle_sha256\":\"$root\",\"page_index\":${verified.manifest.pageIndex}," +
            "\"pages\":${report.pageCount},\"systems\":${report.systemCount},\"measures\":${report.measureCount}," +
            "\"events\":${report.eventCount},\"notes\":${report.noteCount},\"rests\":${report.restCount}," +
            "\"data_checks_passed\":${report.dataChecksPassed},\"data_gaps\":${report.dataGaps.size}," +
            "\"data_gap_codes\":{$codesJson},\"policy_gaps\":${report.policyGaps.size}," +
            "\"policy_gap_codes\":[$policyJson],\"score_assembly_blocked\":${report.scoreAssemblyBlocked}," +
            "\"score_produced\":false}",
    )
}
