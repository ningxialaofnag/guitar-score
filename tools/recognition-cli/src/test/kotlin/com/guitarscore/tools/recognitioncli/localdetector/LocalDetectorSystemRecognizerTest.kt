package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.contracts.PageQuality
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LocalDetectorSystemRecognizerTest {
    @Test
    fun strictResultIsBoundAndSuccessIsCached() {
        val transport = FakeLocalDetectorTransport()
        LocalDetectorSystemRecognizer(testIdentity(), transport).use { recognizer ->
            val request = testRequest()
            val first = recognizer.recognizeLocal(request)
            val second = recognizer.recognizeLocal(request)
            assertEquals("p000-s01", first.systemId)
            assertEquals(request.system.cropSha256, first.cropSha256)
            assertEquals(TEST_MODEL_ID, first.modelId)
            assertEquals("n001", first.measures.single().events.single().id)
            assertEquals(1, transport.calls)
            assertEquals(1, transport.describeCalls)
            assertEquals(1, recognizer.cacheSize())
            assertEquals(first, second)
        }
        assertTrue(transport.closed)
    }

    @Test
    fun cacheKeyCoversIdentityAndAllResultAffectingInputs() {
        val identity = testIdentity()
        val invocation = LocalDetectorInvocation(
            "p000-s01", byteArrayOf(1), "a".repeat(64), "v21-s1-0.2", 10.0, 2380,
        )
        val base = LocalDetectorCacheKeys.keyFor(identity, invocation)
        assertEquals(base, LocalDetectorCacheKeys.keyFor(identity, invocation.copy(cropPngBytes = byteArrayOf(2))))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity.copy(sourceSha256 = "4".repeat(64)), invocation))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity.copy(weightsSha256 = "4".repeat(64)), invocation))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity.copy(paramsHash = "4".repeat(64)), invocation))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity.copy(modelVersion = "v13"), invocation))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity.copy(device = "cuda"), invocation))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity, invocation.copy(cropSha256 = "b".repeat(64))))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity, invocation.copy(preprocessVersion = "v21-s1-0.3")))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity, invocation.copy(systemId = "p000-s02")))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity, invocation.copy(lineSpacingPx = 10.1)))
        assertNotEquals(base, LocalDetectorCacheKeys.keyFor(identity, invocation.copy(detectorWidth = 2379)))
        assertEquals(64, base.length)
        assertTrue(base.matches(HASH_HEX_64))
    }

    @Test
    fun handshakeMismatchStopsBeforeAnyRecognition() {
        val transport = FakeLocalDetectorTransport(identity = testIdentity(weightsSha = "4".repeat(64)))
        assertFailsWith<LocalDetectorProtocolException> {
            LocalDetectorSystemRecognizer(testIdentity(), transport)
        }
        assertEquals(0, transport.calls)
        assertTrue(transport.closed, "握手失败也不能泄漏受管 worker 进程")
    }

    @Test
    fun badS1StateAndManifestCropBindingAreRejectedBeforeWorker() {
        val transport = FakeLocalDetectorTransport()
        LocalDetectorSystemRecognizer(testIdentity(), transport).use { recognizer ->
            fun rejected(block: () -> Unit): String {
                val e = assertFailsWith<LocalDetectorRejectedException>(block = block)
                return e.code
            }
            assertEquals("S1_NOT_PASS", rejected { recognizer.recognizeLocal(testRequest(quality = "reject")) })
            assertEquals("S1_NOT_PASS", rejected { recognizer.recognizeLocal(testRequest(quality = "skipped")) })
            assertEquals("S1_NO_STAFF", rejected { recognizer.recognizeLocal(testRequest(noStaff = true)) })
            val request = testRequest()
            val wrongPixels = request.copy(crop = testCrop(seed = 7))
            assertEquals("CROP_SHA_MISMATCH", rejected { recognizer.recognizeLocal(wrongPixels) })
            val wrongSystem = request.copy(system = request.system.copy(systemId = "p000-s99"))
            assertEquals("SYSTEM_NOT_IN_MANIFEST", rejected { recognizer.recognizeLocal(wrongSystem) })
        }
        assertEquals(0, transport.calls)
    }

    @Test
    fun parserRejectsMalformedResultAndNothingIsCached() {
        val transport = FakeLocalDetectorTransport(respond = {
            LocalDetectorResponse(testIdentity(), "{\"schema_version\":\"wrong\"}", "{\"schema_version\":\"wrong\"}".sha256Hex())
        })
        LocalDetectorSystemRecognizer(testIdentity(), transport).use { recognizer ->
            repeat(2) {
                assertFailsWith<LocalDetectorBindingException> { recognizer.recognizeLocal(testRequest()) }
            }
            assertEquals(2, transport.calls)
            assertEquals(0, recognizer.cacheSize())
        }
    }

    @Test
    fun wrongResultBindingOrDigestIsRejectedAndNotCached() {
        val request = testRequest()
        val wrongCropJson = lineResultJson(cropSha = "c".repeat(64))
        val wrongCrop = FakeLocalDetectorTransport(respond = {
            LocalDetectorResponse(testIdentity(), wrongCropJson, wrongCropJson.sha256Hex())
        })
        LocalDetectorSystemRecognizer(testIdentity(), wrongCrop).use { recognizer ->
            assertFailsWith<LocalDetectorBindingException> { recognizer.recognizeLocal(request) }
        }
        assertEquals(1, wrongCrop.calls)

        val json = lineResultJson()
        val badDigest = FakeLocalDetectorTransport(respond = {
            LocalDetectorResponse(testIdentity(), json, "d".repeat(64))
        })
        LocalDetectorSystemRecognizer(testIdentity(), badDigest).use { recognizer ->
            assertFailsWith<LocalDetectorProtocolException> { recognizer.recognizeLocal(request) }
        }

        val wrongModelJson = lineResultJson(modelVersion = "v11")
        val wrongModel = FakeLocalDetectorTransport(respond = {
            LocalDetectorResponse(testIdentity(), wrongModelJson, wrongModelJson.sha256Hex())
        })
        LocalDetectorSystemRecognizer(testIdentity(), wrongModel).use { recognizer ->
            assertFailsWith<LocalDetectorBindingException> { recognizer.recognizeLocal(request) }
        }

        val wrongIdJson = lineResultJson(systemId = "p000-s02")
        val wrongId = FakeLocalDetectorTransport(respond = {
            LocalDetectorResponse(testIdentity(), wrongIdJson, wrongIdJson.sha256Hex())
        })
        LocalDetectorSystemRecognizer(testIdentity(), wrongId).use { recognizer ->
            assertFailsWith<LocalDetectorBindingException> { recognizer.recognizeLocal(request) }
        }
    }

    @Test
    fun failedCallIsNotCachedAndCanBeRetriedByCaller() {
        val transport = FakeLocalDetectorTransport()
        transport.failure = LocalDetectorRejectedException("INFERENCE_FAILED", false, "synthetic")
        LocalDetectorSystemRecognizer(testIdentity(), transport).use { recognizer ->
            assertFailsWith<LocalDetectorRejectedException> { recognizer.recognizeLocal(testRequest()) }
            assertEquals(0, recognizer.cacheSize())
            transport.failure = null
            recognizer.recognizeLocal(testRequest())
            assertEquals(2, transport.calls)
            assertEquals(1, recognizer.cacheSize())
        }
    }

    @Test
    fun changedPreprocessVersionOrSpacingIsCacheMiss() {
        val transport = FakeLocalDetectorTransport()
        LocalDetectorSystemRecognizer(testIdentity(), transport).use { recognizer ->
            recognizer.recognizeLocal(testRequest())
            recognizer.recognizeLocal(testRequest(preprocessVersion = "v21-s1-0.3"))
            recognizer.recognizeLocal(testRequest(lineSpacingPx = 11.0))
            assertEquals(3, transport.calls)
            // Different inputs still miss, but a new recognition invalidates
            // older context-dependent entries for the same system as well.
            assertEquals(1, recognizer.cacheSize())
        }
    }

    @Test
    fun cacheCapacityEvictsLeastRecentlyUsedAndNeverCachesFailures() {
        val transport = FakeLocalDetectorTransport()
        LocalDetectorSystemRecognizer(testIdentity(), transport, cacheCapacity = 1).use { recognizer ->
            val a = testRequest()
            val b = testRequest(preprocessVersion = "v21-s1-0.3")
            recognizer.recognizeLocal(a)
            recognizer.recognizeLocal(b)
            assertEquals(1, recognizer.cacheSize())
            recognizer.recognizeLocal(b)
            assertEquals(2, transport.calls)
            recognizer.recognizeLocal(a)
            assertEquals(3, transport.calls)
        }
    }

    @Test
    fun recomputingEarlierSystemEvictsSameAndLaterContextButCacheHitsDoNot() {
        val transport = FakeLocalDetectorTransport(respond = { invocation ->
            val json = lineResultJson(systemId = invocation.systemId, cropSha = invocation.cropSha256)
            LocalDetectorResponse(testIdentity(), json, json.sha256Hex())
        })
        LocalDetectorSystemRecognizer(testIdentity(), transport, cacheCapacity = 8).use { recognizer ->
            val first = testRequest(systemId = "p000-s01", crop = testCrop(seed = 1))
            val samePageLater = testRequest(systemId = "p000-s02", crop = testCrop(seed = 2))
            val nextPage = testRequest(systemId = "p001-s01", crop = testCrop(seed = 3))
            recognizer.recognizeLocal(first)
            recognizer.recognizeLocal(samePageLater)
            recognizer.recognizeLocal(nextPage)
            assertEquals(3, transport.calls)
            recognizer.recognizeLocal(nextPage)
            recognizer.recognizeLocal(first)
            assertEquals(3, transport.calls, "pure cache hits must not invalidate downstream context")
            assertEquals(3, recognizer.cacheSize())

            val recomputedFirst = testRequest(
                systemId = "p000-s01",
                crop = testCrop(seed = 1),
                preprocessVersion = "v21-s1-0.3",
            )
            recognizer.recognizeLocal(recomputedFirst)
            assertEquals(4, transport.calls)
            assertEquals(1, recognizer.cacheSize())
            recognizer.recognizeLocal(samePageLater)
            assertEquals(5, transport.calls)
            recognizer.recognizeLocal(nextPage)
            assertEquals(6, transport.calls)
        }
    }

    @Test
    fun hostJsonIsStrict() {
        assertFailsWith<HJsonException> { HostJson.parse("{\"a\":1,\"a\":2}") }
        assertFailsWith<HJsonException> { HostJson.parse("{\"a\":1} trailing") }
        assertFailsWith<HJsonException> { HostJson.parse("[1,]") }
        assertEquals("a\n", HostJson.asStr(HostJson.asObj(HostJson.parse("{\"a\":\"a\\n\"}"), "$").fields.getValue("a"), "$.a"))
    }
}
