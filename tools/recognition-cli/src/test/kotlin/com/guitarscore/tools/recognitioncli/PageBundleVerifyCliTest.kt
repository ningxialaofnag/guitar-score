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

class PageBundleVerifyCliTest {
    private val root = "a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804"
    private val bundleDir: Path = Path.of(System.getProperty("guitarScore.repoRoot"))
        .resolve("docs/recognition-v2.1/evidence/route-detector-2026-12-22-v55-page-finalizer-bundle/bundle")

    private fun run(args: Array<String>): String {
        val old = System.out
        val buf = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(buf, true, "UTF-8"))
            runVerifyPageBundle(args)
        } finally {
            System.setOut(old)
        }
        return buf.toString(Charsets.UTF_8)
    }

    @Test fun storedBundleIsVerifiedFromDiskBytesWithExternalRoot() {
        val out = run(arrayOf("--dir", bundleDir.toString(), "--expected-root", root))
        assertContains(out, "\"ok\":true")
        assertContains(out, "\"bundle_sha256\":\"$root\"")
        assertContains(out, "\"systems\":2")
        assertContains(out, "\"calls\":2")
        assertContains(out, "\"pending\":1")
    }

    @Test fun wrongExternalRootAndTamperedStoredBytesExitWithTypedError() {
        val wrong = assertFailsWith<IllegalStateException> {
            run(arrayOf("--dir", bundleDir.toString(), "--expected-root", "0".repeat(64)))
        }
        assertContains(wrong.message ?: "", "bundle_root_mismatch")

        val tmp = Files.createTempDirectory("r215-page-bundle-tamper")
        try {
            for (f in com.guitarscore.core.recognition.page.RecognitionPageEvidenceBundle.ORDERED_NAMES) {
                Files.copy(bundleDir.resolve(f), tmp.resolve(f))
            }
            val result = tmp.resolve("result.json")
            Files.writeString(result, Files.readString(result) + "\n")
            val tampered = assertFailsWith<IllegalStateException> {
                run(arrayOf("--dir", tmp.toString(), "--expected-root", root))
            }
            assertContains(tampered.message ?: "", "bundle_root_mismatch")

            Files.createTempFile(tmp, "extra", ".json")
            val extra = assertFailsWith<IllegalStateException> {
                run(arrayOf("--dir", tmp.toString(), "--expected-root", root))
            }
            assertContains(extra.message ?: "", "file_set_mismatch")
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }
}
