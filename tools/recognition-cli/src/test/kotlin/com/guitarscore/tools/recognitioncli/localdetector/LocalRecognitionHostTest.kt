package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.localdetector.LocalDetectorHostProtocol
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostRequest
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPng
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalRecognitionHostTest {
    private val http: HttpClient = HttpClient.newHttpClient()

    private fun exchange(port: Int, path: String, body: String? = null, method: String = "POST"): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port$path"))
        if (body != null) {
            builder.header("Content-Type", "application/json")
            builder.method(method, HttpRequest.BodyPublishers.ofString(body))
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody())
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test
    fun productCarrierUsesVerifiedHostBoundaryAndCachesVerifiedSuccess() {
        val transport = FakeLocalDetectorTransport()
        val expected = testIdentity()
        val request = testRequest()
        val manifestJson = PageManifestJson.encode(request.manifest)
        val cropBase64 = Base64.getEncoder().encodeToString(GrayPng.encode(request.crop))
        val body = LocalDetectorHostProtocol.encodeRequest(
            LocalDetectorHostRequest(manifestJson, request.system.systemId, cropBase64),
        )
        LocalDetectorSystemRecognizer(expected, transport).use { recognizer ->
            LocalRecognitionHostServer(
                identity = expected.toHostIdentity(),
                port = 0,
                recognizer = { recognizeThroughLocalDetector(recognizer, expected, it) },
            ).use { server ->
                server.start()
                val identity = exchange(server.boundPort, LocalDetectorHostProtocol.IDENTITY_PATH, method = "GET")
                assertEquals(200, identity.statusCode())
                assertEquals(expected.toHostIdentity(), LocalDetectorHostProtocol.decodeIdentity(identity.body()))

                val first = exchange(server.boundPort, LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH, body)
                assertEquals(200, first.statusCode(), first.body())
                val decoded = LocalDetectorHostProtocol.decodeResponse(first.body())
                assertEquals(expected.toHostIdentity(), decoded.identity)
                assertEquals(lineResultJson(), decoded.lineResultJson)
                assertEquals(lineResultJson().sha256Hex(), decoded.lineResultSha256)
                assertEquals(1, transport.calls)

                val second = exchange(server.boundPort, LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH, body)
                assertEquals(200, second.statusCode())
                assertEquals(lineResultJson(), LocalDetectorHostProtocol.decodeResponse(second.body()).lineResultJson)
                assertEquals(1, transport.calls, "同键成功结果应命中既有宿主缓存，不重跑 worker")
            }
        }
        assertTrue(transport.closed)
    }

    @Test
    fun badInputAndMissingSystemFailClosedWithProtocolError() {
        val transport = FakeLocalDetectorTransport()
        val expected = testIdentity()
        val request = testRequest()
        val manifestJson = PageManifestJson.encode(request.manifest)
        val cropBase64 = Base64.getEncoder().encodeToString(GrayPng.encode(request.crop))
        LocalDetectorSystemRecognizer(expected, transport).use { recognizer ->
            LocalRecognitionHostServer(
                identity = expected.toHostIdentity(),
                port = 0,
                recognizer = { recognizeThroughLocalDetector(recognizer, expected, it) },
            ).use { server ->
                server.start()
                val unknownSystem = LocalDetectorHostProtocol.encodeRequest(
                    LocalDetectorHostRequest(manifestJson, "p000-s99", cropBase64),
                )
                val missing = exchange(server.boundPort, LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH, unknownSystem)
                assertEquals(422, missing.statusCode())
                assertEquals("SYSTEM_NOT_IN_MANIFEST", LocalDetectorHostProtocol.decodeError(missing.body()).code)

                val wrongCrop = LocalDetectorHostProtocol.encodeRequest(
                    LocalDetectorHostRequest(
                        manifestJson,
                        request.system.systemId,
                        Base64.getEncoder().encodeToString(GrayPng.encode(testCrop(seed = 9))),
                    ),
                )
                val rejected = exchange(server.boundPort, LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH, wrongCrop)
                assertEquals(422, rejected.statusCode())
                assertEquals("CROP_ENCODE_NOT_CANONICAL", LocalDetectorHostProtocol.decodeError(rejected.body()).code)

                val unknownField = exchange(
                    server.boundPort,
                    LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH,
                    """{"protocol_version":"${LocalDetectorHostProtocol.PROTOCOL_VERSION}","extra":true}""",
                )
                assertEquals(400, unknownField.statusCode())
                assertEquals("INVALID_REQUEST", LocalDetectorHostProtocol.decodeError(unknownField.body()).code)
                assertEquals(405, exchange(server.boundPort, LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH, method = "GET").statusCode())
            }
        }
        assertEquals(0, transport.calls, "宿主准入/协议失败不得调用 worker")
    }
}
