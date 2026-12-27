package com.guitarscore.core.recognition.localdetector

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LocalDetectorHostProtocolTest {
    private val identity = LocalDetectorHostIdentity(
        protocolVersion = "local-pitch-detector/1.0",
        modelId = "copisteria/copista-28m+v12-geometry",
        modelVersion = "v12",
        promptVersion = "no-llm-prompt/v2.3-v12-s1-adapter",
        sourceSha256 = "1".repeat(64),
        weightsSha256 = "2".repeat(64),
        paramsHash = "3".repeat(64),
        device = "cpu",
    )

    @Test
    fun requestResponseAndErrorRoundTripExactly() {
        val request = LocalDetectorHostRequest(
            manifestJson = "{\n  \"page_id\": \"p000\",\n  \"quote\": \"\\\"x\\\"\"\n}\n",
            systemId = "p000-s01",
            cropPngBase64 = "iVBORw0KGgo=",
        )
        val encodedRequest = LocalDetectorHostProtocol.encodeRequest(request)
        assertTrue(encodedRequest.contains(LocalDetectorHostProtocol.PROTOCOL_VERSION))
        assertEquals(request, LocalDetectorHostProtocol.decodeRequest(encodedRequest))

        val response = LocalDetectorHostResponse(
            identity = identity,
            lineResultJson = "{\"system_id\":\"p000-s01\"}",
            lineResultSha256 = "a".repeat(64),
        )
        val encodedResponse = LocalDetectorHostProtocol.encodeResponse(response)
        assertEquals(response, LocalDetectorHostProtocol.decodeResponse(encodedResponse))
        assertEquals(identity, LocalDetectorHostProtocol.decodeIdentity(LocalDetectorHostProtocol.encodeIdentity(identity)))

        val error = LocalDetectorHostProtocol.decodeError(
            LocalDetectorHostProtocol.encodeError("INFERENCE_FAILED", "synthetic failure", false),
        )
        assertEquals(LocalDetectorHostError("INFERENCE_FAILED", "synthetic failure", false), error)
    }

    @Test
    fun optionalFingerContextRoundTripsAndOldRequestsStayValid() {
        val legacy = LocalDetectorHostProtocol.encodeRequest(
            LocalDetectorHostRequest("{}", "p000-s01", "iVBORw0KGgo="),
        )
        val legacyDecoded = LocalDetectorHostProtocol.decodeRequest(legacy)
        assertEquals(null, legacyDecoded.contextPngBase64)
        assertEquals(null, legacyDecoded.fingerContextPngBase64)
        assertEquals(null, legacyDecoded.expressionContextPngBase64)

        val request = LocalDetectorHostRequest(
            manifestJson = "{}", systemId = "p000-s01", cropPngBase64 = "iVBORw0KGgo=",
            contextPngBase64 = "bG93", fingerContextPngBase64 = "dG9w",
            expressionContextPngBase64 = "dGFsbA==",
        )
        val encoded = LocalDetectorHostProtocol.encodeRequest(request)
        assertTrue(encoded.contains("finger_context_png_base64"))
        assertTrue(encoded.contains("expression_context_png_base64"))
        assertEquals(request, LocalDetectorHostProtocol.decodeRequest(encoded))
    }

    @Test
    fun strictProtocolRejectsUnknownMissingWrongVersionAndBadIdentity() {
        val requestJson = LocalDetectorHostProtocol.encodeRequest(
            LocalDetectorHostRequest("{}", "p000-s01", "iVBORw0KGgo="),
        )
        assertFailsWith<LocalDetectorHostProtocolException> {
            LocalDetectorHostProtocol.decodeRequest(requestJson.dropLast(1) + ",\"extra\":1}")
        }
        assertFailsWith<LocalDetectorHostProtocolException> {
            LocalDetectorHostProtocol.decodeRequest(requestJson.replace("crop_png_base64", "crop"))
        }
        assertFailsWith<LocalDetectorHostProtocolException> {
            LocalDetectorHostProtocol.decodeRequest(
                requestJson.replace(LocalDetectorHostProtocol.PROTOCOL_VERSION, "local-recognition-host/9"),
            )
        }
        assertFailsWith<LocalDetectorHostProtocolException> {
            LocalDetectorHostProtocol.decodeRequest(
                """{"protocol_version":"local-recognition-host/1.0","protocol_version":"local-recognition-host/1.0"}""",
            )
        }
        val badIdentity = LocalDetectorHostProtocol.encodeIdentity(identity)
            .replace(identity.sourceSha256, "NOT_A_SHA")
        assertFailsWith<LocalDetectorHostProtocolException> {
            LocalDetectorHostProtocol.decodeIdentity(badIdentity)
        }
        assertFailsWith<LocalDetectorHostProtocolException> {
            LocalDetectorHostProtocol.decodeRequest("not-json")
        }
    }
}
