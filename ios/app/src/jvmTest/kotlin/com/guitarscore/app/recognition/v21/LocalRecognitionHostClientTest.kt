package com.guitarscore.app.recognition.v21

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.guitarscore.app.omr.DecodedPageImage
import com.guitarscore.app.omr.NewRecognitionFailedException
import com.guitarscore.app.omr.PickedRecognitionFile
import com.guitarscore.core.llmomr.HttpWireResponse
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostProtocol
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostRequest
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostResponse
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.Sha256
import java.io.File
import java.util.Base64
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private val MODEL_ID = "copisteria/copista-28m+v12-geometry"

private class WiringImageBitmap : ImageBitmap {
    override val width: Int = 1
    override val height: Int = 1
    override val colorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = false
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
    override fun readPixels(
        buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int,
        bufferOffset: Int, stride: Int,
    ) = Unit
    override fun prepareToDraw() = Unit
}

private fun system(
    systemId: String = "p000-s01",
    cropSha: String = "b".repeat(64),
): ManifestSystem = ManifestSystem(
    systemId = systemId,
    order = 1,
    bboxInPage = BBox(0.0, 0.0, 100.0, 100.0),
    cropRef = "derived/v21-s1-0.2/p000/$systemId.png",
    cropSha256 = cropSha,
    cropSizePx = listOf(8, 6),
    transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0),
    lineSpacingPx = 10.0,
)

private fun lineResultJson(
    systemId: String = "p000-s01",
    cropSha: String = "b".repeat(64),
    modelId: String = MODEL_ID,
    modelVersion: String = "v12",
    promptVersion: String = "no-llm-prompt/v2.3-v12-s1-adapter",
): String = """
    {
      "schema_version": "recognition.line_result/1.0",
      "system_id": "$systemId",
      "crop_sha256": "$cropSha",
      "model_id": "$modelId",
      "model_version": "$modelVersion",
      "prompt_version": "$promptVersion",
      "coordinate_space": "line_crop_normalized",
      "clef": {"sign": "G", "line": 2, "octave_change": 0},
      "key": {"fifths": 0, "mode": null},
      "time": {"beats": 4, "beat_type": 4},
      "measures": [{
        "number": 0,
        "barline_end": "unknown",
        "attributes": null,
        "events": [{
          "id": "n001", "kind": "note", "step": "E", "alter": 0, "octave": 4,
          "duration": null, "type": null, "dots": 0, "rest": false, "grace": false,
          "voice": "unspecified", "staff": 1, "onset": null,
          "tie": null, "slur": null, "tuplet": null, "notehead": null,
          "finger_left": null, "finger_right": null, "tech": null,
          "bbox": [0.1, 0.1, 0.2, 0.2], "confidence": 0.9
        }],
        "texts": [],
        "unknown_symbols": [],
        "warnings": ["milestone_pitch_only"]
      }],
      "uncertainties": []
    }
""".trimIndent()

private fun validResponse(
    systemId: String = "p000-s01",
    cropSha: String = "b".repeat(64),
): LocalDetectorHostResponse {
    val json = lineResultJson(systemId = systemId, cropSha = cropSha)
    return LocalDetectorHostResponse(
        identity = VERIFIED_LOCAL_DETECTOR_IDENTITY,
        lineResultJson = json,
        lineResultSha256 = Sha256.hex(json.encodeToByteArray()),
    )
}

class LocalRecognitionHostClientTest {
    private val crop = byteArrayOf(137.toByte(), 80, 78, 71, 1, 2, 3)

    @Test
    fun verifiedDetectorIdentityIsExactlyTheCommittedDetectorLock() {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "tools/local-pitch-detector/lock.json").isFile) dir = dir.parentFile
        assertTrue(dir != null, "找不到 tools/local-pitch-detector/lock.json")
        val lock = LocalDetectorHostProtocol.decodeIdentity(File(dir, "tools/local-pitch-detector/lock.json").readText())
        assertEquals(lock, VERIFIED_LOCAL_DETECTOR_IDENTITY)
        assertEquals("copisteria/copista-28m+v12-geometry", VERIFIED_LOCAL_DETECTOR_IDENTITY.modelId)
        assertEquals("local-pitch-detector/1.0", VERIFIED_LOCAL_DETECTOR_IDENTITY.protocolVersion)
    }

    @Test
    fun clientSendsOnlyS1RequestAndReturnsStrictVerifiedLineResult() = runBlocking {
        var postedUrl = ""
        var postedBody = ""
        val expected = validResponse()
        val client = LocalRecognitionHostClient(
            baseUrl = "http://127.0.0.1:18788/",
            post = { url, headers, body, timeoutMs ->
                postedUrl = url
                postedBody = body
                assertEquals("application/json", headers["content-type"])
                assertEquals(300_000L, timeoutMs)
                HttpWireResponse(200, LocalDetectorHostProtocol.encodeResponse(expected))
            },
        )
        val parsed = client.recognizeSystem("{\"manifest\":true}", system(), crop, null, null, null)
        assertEquals("p000-s01", parsed.systemId)
        assertEquals("b".repeat(64), parsed.cropSha256)
        assertEquals(MODEL_ID, parsed.modelId)
        assertEquals("http://127.0.0.1:18788/v1/recognize-system", postedUrl)
        val request = LocalDetectorHostProtocol.decodeRequest(postedBody)
        assertEquals("{\"manifest\":true}", request.manifestJson)
        assertEquals("p000-s01", request.systemId)
        assertTrue(crop.contentEquals(Base64.getDecoder().decode(request.cropPngBase64)))
    }

    @Test
    fun clientRejectsWrongIdentityDigestSystemCropModelAndHostError() = runBlocking {
        val goodJson = lineResultJson()
        val scenarios = listOf(
            LocalDetectorHostResponse(
                identity = VERIFIED_LOCAL_DETECTOR_IDENTITY.copy(modelVersion = "v11"),
                lineResultJson = goodJson,
                lineResultSha256 = Sha256.hex(goodJson.encodeToByteArray()),
            ),
            LocalDetectorHostResponse(VERIFIED_LOCAL_DETECTOR_IDENTITY, goodJson, "c".repeat(64)),
            validResponse(systemId = "p000-s02"),
            validResponse(cropSha = "d".repeat(64)),
            validResponse().copy(lineResultJson = lineResultJson(modelVersion = "v11")).let {
                it.copy(lineResultSha256 = Sha256.hex(it.lineResultJson.encodeToByteArray()))
            },
        )
        for (response in scenarios) {
            val client = LocalRecognitionHostClient(
                baseUrl = "http://127.0.0.1:18788",
                post = { _, _, _, _ -> HttpWireResponse(200, LocalDetectorHostProtocol.encodeResponse(response)) },
            )
            assertFailsWith<NewRecognitionFailedException> { client.recognizeSystem("{}", system(), crop, null, null, null) }
        }
        val failed = LocalRecognitionHostClient(
            baseUrl = "http://127.0.0.1:18788",
            post = { _, _, _, _ ->
                HttpWireResponse(
                    503,
                    LocalDetectorHostProtocol.encodeError("DETECTOR_UNAVAILABLE", "synthetic unavailable", false),
                )
            },
        )
        val error = assertFailsWith<NewRecognitionFailedException> {
            failed.recognizeSystem("{}", system(), crop, null, null, null)
        }
        assertTrue(error.message!!.contains("DETECTOR_UNAVAILABLE"))
        assertTrue(error.message!!.contains("旧识别不会兜底"))
    }

    @Test
    fun productEngineRecognizesEveryS1SystemThroughLocalDetectorCarrierAndNeverNeedsLlmConfig() = runBlocking {
        val rgb = twoStaffRgb()
        val calls = ArrayList<String>()
        val manifestJsons = ArrayList<String>()
        val client = LocalRecognitionSystemClient { manifestJson, s, png, context, _, _ ->
            calls += s.systemId
            manifestJsons += manifestJson
            assertEquals(s.cropSha256, Sha256.hex(png))
            LineResultParser.parse(lineResultJson(systemId = s.systemId, cropSha = s.cropSha256)) as LineResult
        }
        val engine = V21NewRecognitionEngine(client)
        val progress = ArrayList<String>()
        val draft = engine.recognize(
            file = PickedRecognitionFile("fixture.png", byteArrayOf(1, 2, 3)),
            pageIndex = 0,
            pageCount = 1,
            decoded = DecodedPageImage(WiringImageBitmap(), 1200, 1600, rgb),
            onProgress = { progress += it },
        )
        assertEquals(listOf("p000-s01", "p000-s02"), draft.lines.map { it.systemId })
        assertEquals(listOf("p000-s01", "p000-s02"), calls)
        assertEquals(1, manifestJsons.distinct().size)
        val manifest = PageManifestJson.parse(manifestJsons.first())
        assertEquals(2, manifest.systems.size)
        assertEquals(draft.manifest, manifest)
        assertTrue(draft.warnings.any { it.contains("copisteria/copista-28m+v12-geometry") })
        assertTrue(draft.warnings.any { it.contains("不宣称完整乐谱准确率") })
        assertTrue(progress.any { it.contains("本地检测器逐行读取（2 行）") })
        assertFalse(progress.any { it.contains("模型=") || it.contains("S1→S2") })
    }

    private fun twoStaffRgb(): ByteArray {
        val w = 1200
        val h = 1600
        val rgb = ByteArray(w * h * 3) { 255.toByte() }
        fun staff(top: Int) {
            for (k in 0 until 5) for (x in 100..1100) {
                val y = top + k * 16
                for (dy in -1..0) {
                    val at = ((y + dy) * w + x) * 3
                    rgb[at] = 0; rgb[at + 1] = 0; rgb[at + 2] = 0
                }
            }
        }
        staff(260)
        staff(900)
        return rgb
    }
}
