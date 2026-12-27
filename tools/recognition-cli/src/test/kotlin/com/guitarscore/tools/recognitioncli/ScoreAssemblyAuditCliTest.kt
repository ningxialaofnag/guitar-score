package com.guitarscore.tools.recognitioncli

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ScoreAssemblyAuditCliTest {
    private val root = "a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804"
    private val bundleDir: Path = Path.of(System.getProperty("guitarScore.repoRoot"))
        .resolve("docs/recognition-v2.1/evidence/route-detector-2026-12-22-v55-page-finalizer-bundle/bundle")

    private fun run(args: Array<String>): String {
        val old = System.out
        val buf = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(buf, true, "UTF-8"))
            runScoreAssemblyAudit(args)
        } finally {
            System.setOut(old)
        }
        return buf.toString(Charsets.UTF_8)
    }

    @Test fun storedVerifiedBundleIsAuditedReadOnlyAndNeverReportedAsProducedScore() {
        val names = listOf("manifest.json", "result.json", "evidence.json", "checksums.json")
        val before = names.associateWith { Files.readAllBytes(bundleDir.resolve(it)).toList() }
        val out = run(arrayOf("--dir", bundleDir.toString(), "--expected-root", root))
        assertContains(out, "\"ok\":true")
        assertContains(out, "\"bundle_sha256\":\"$root\"")
        assertContains(out, "\"pages\":1,\"systems\":2,\"measures\":2,\"events\":2,\"notes\":2,\"rests\":0")
        assertContains(out, "\"data_checks_passed\":false,\"data_gaps\":2")
        assertContains(out, "\"data_gap_codes\":{\"uncertain_event\":1,\"unresolved_pending\":1}")
        assertContains(out, "\"policy_gaps\":4")
        assertContains(out, "\"score_assembly_blocked\":true,\"score_produced\":false")
        val after = names.associateWith { Files.readAllBytes(bundleDir.resolve(it)).toList() }
        assertEquals(before, after)
    }

    @Test fun tamperedBundleIsRejectedBeforeAnyScoreAudit() {
        val tmp = Files.createTempDirectory("r221-score-audit-tamper")
        try {
            for (name in listOf("manifest.json", "result.json", "evidence.json", "checksums.json")) {
                Files.copy(bundleDir.resolve(name), tmp.resolve(name))
            }
            val result = tmp.resolve("result.json")
            Files.writeString(result, Files.readString(result) + "\n")
            val e = assertFailsWith<IllegalStateException> {
                run(arrayOf("--dir", tmp.toString(), "--expected-root", root))
            }
            assertTrue(e.message!!.contains("bundle_root_mismatch"))
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }
}
