package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.SystemRecognitionRequest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProcessLocalDetectorTransportTest {
    private fun command(mode: String): List<String> {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        return listOf(
            java,
            "-cp",
            System.getProperty("java.class.path"),
            "com.guitarscore.tools.recognitioncli.localdetector.FakeDetectorWorkerKt",
            mode,
        )
    }

    private fun invocation(request: SystemRecognitionRequest = testRequest()): LocalDetectorInvocation {
        val png = com.guitarscore.core.recognition.preprocess.GrayPng.encode(request.crop)
        return LocalDetectorInvocation(
            request.system.systemId, png, png.sha256Hex(), request.manifest.preprocessVersion,
            request.system.lineSpacingPx,
        )
    }

    @Test
    fun roundTripHandshakeRecognizeAndShutdown() {
        val work = createTempDirectory("local-detector-process-ok")
        ProcessLocalDetectorTransport(command("ok"), work, 10_000).use { transport ->
            assertEquals(testIdentity(), transport.describe())
            val request = testRequest()
            val response = transport.recognize(invocation(request))
            assertEquals(testIdentity(), response.identity)
            assertEquals(response.lineResultJson.sha256Hex(), response.lineResultSha256)
            val parsed = com.guitarscore.core.recognition.identify.LineResultParser.parse(response.lineResultJson)
            assertEquals(request.system.systemId, parsed.systemId)
            assertEquals(request.system.cropSha256, parsed.cropSha256)
            assertTrue(Files.exists(work.resolve("crop-${ProcessHandle.current().pid()}-1.png")))
        }
    }

    @Test
    fun suspiciousOrWrongProtocolIsRejected() {
        for (mode in listOf("bad-json", "wrong-id")) {
            val work = createTempDirectory("local-detector-process-$mode")
            val transport = ProcessLocalDetectorTransport(command(mode), work, 10_000)
            try {
                if (mode == "bad-json") {
                    assertFailsWith<LocalDetectorProtocolException> { transport.describe() }
                } else {
                    assertFailsWith<LocalDetectorProtocolException> { transport.recognize(invocation()) }
                }
            } finally {
                transport.close()
            }
        }
    }

    @Test
    fun workerErrorBecomesTypedRejection() {
        val work = createTempDirectory("local-detector-process-error")
        ProcessLocalDetectorTransport(command("error"), work, 10_000).use { transport ->
            val e = assertFailsWith<LocalDetectorRejectedException> { transport.recognize(invocation()) }
            assertEquals("INFERENCE_FAILED", e.code)
            assertEquals(false, e.retryable)
        }
    }

    @Test
    fun crashIncludesBoundedStderrTail() {
        val work = createTempDirectory("local-detector-process-crash")
        ProcessLocalDetectorTransport(command("crash"), work, 10_000).use { transport ->
            assertEquals(testIdentity(), transport.describe())
            val e = assertFailsWith<LocalDetectorUnavailableException> { transport.recognize(invocation()) }
            assertTrue(e.message!!.contains("synthetic worker crash before reply"))
        }
    }

    @Test
    fun silentWorkerHitsTimeoutAndIsKilled() {
        val work = createTempDirectory("local-detector-process-timeout")
        ProcessLocalDetectorTransport(command("sleep"), work, 300).use { transport ->
            assertFailsWith<LocalDetectorTimeoutException> { transport.recognize(invocation()) }
        }
    }
}
