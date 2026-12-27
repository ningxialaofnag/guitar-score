package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng

internal const val TEST_MODEL_ID = "copisteria/copista-28m+v12-geometry"
internal const val TEST_MODEL_VERSION = "v12"
internal const val TEST_PROMPT_VERSION = "no-llm-prompt/v2.3-v12-s1-adapter"

internal fun testIdentity(
    modelId: String = TEST_MODEL_ID,
    modelVersion: String = TEST_MODEL_VERSION,
    promptVersion: String = TEST_PROMPT_VERSION,
    sourceSha: String = "1".repeat(64),
    weightsSha: String = "2".repeat(64),
    paramsHash: String = "3".repeat(64),
    device: String = "cpu",
) = LocalDetectorIdentity(
    protocolVersion = LOCAL_DETECTOR_PROTOCOL_VERSION,
    modelId = modelId,
    modelVersion = modelVersion,
    promptVersion = promptVersion,
    sourceSha256 = sourceSha,
    weightsSha256 = weightsSha,
    paramsHash = paramsHash,
    device = device,
)

internal fun testCrop(seed: Int = 0): GrayPage {
    val w = 8
    val h = 6
    return GrayPage(w, h, ByteArray(w * h) { i -> ((i + seed) % 256).toByte() })
}

internal fun testRequest(
    crop: GrayPage = testCrop(),
    systemId: String = "p000-s01",
    preprocessVersion: String = "v21-s1-0.2",
    lineSpacingPx: Double = 10.0,
    quality: String = "pass",
    noStaff: Boolean = false,
): SystemRecognitionRequest {
    val png = GrayPng.encode(crop)
    val sha = png.sha256Hex()
    val system = ManifestSystem(
        systemId = systemId,
        order = 1,
        bboxInPage = BBox(0.0, 0.0, 100.0, 100.0),
        cropRef = "derived/v21-s1-0.2/p000/$systemId.png",
        cropSha256 = sha,
        cropSizePx = listOf(crop.width, crop.height),
        transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0),
        lineSpacingPx = lineSpacingPx,
    )
    val manifest = PageManifest(
        pageIndex = 0,
        pageId = "p000",
        preprocessVersion = preprocessVersion,
        renderDpi = 600.0,
        source = SourceInfo("a".repeat(64), 100, 100, 600.0),
        systems = listOf(system),
        noStaff = noStaff,
        quality = PageQuality(quality, emptyList()),
        warnings = emptyList(),
        stageVersions = emptyList(),
    )
    return SystemRecognitionRequest(
        manifest = manifest,
        system = system,
        crop = crop,
        inherited = null,
        model = com.guitarscore.core.recognition.ModelProfile(
            modelId = TEST_MODEL_ID,
            modelVersion = TEST_MODEL_VERSION,
            promptVersion = TEST_PROMPT_VERSION,
            promptHash = "3".repeat(64),
            reasoningEffort = "not_applicable",
            paramsHash = "3".repeat(64),
        ),
    )
}

internal fun lineResultJson(
    systemId: String = "p000-s01",
    cropSha: String = GrayPng.encode(testCrop()).sha256Hex(),
    modelId: String = TEST_MODEL_ID,
    modelVersion: String = TEST_MODEL_VERSION,
    promptVersion: String = TEST_PROMPT_VERSION,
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
        "warnings": ["milestone_pitch_only", "key_time_clef_placeholders_not_claims"]
      }],
      "uncertainties": []
    }
""".trimIndent()

internal fun LocalDetectorResponse.withJson(
    identity: LocalDetectorIdentity = testIdentity(),
    json: String = lineResultJson(),
): LocalDetectorResponse = LocalDetectorResponse(identity, json, json.sha256Hex())

internal class FakeLocalDetectorTransport(
    var identity: LocalDetectorIdentity = testIdentity(),
    var respond: (LocalDetectorInvocation) -> LocalDetectorResponse = {
        LocalDetectorResponse(testIdentity(), lineResultJson(), lineResultJson().sha256Hex())
    },
) : LocalDetectorTransport {
    var describeCalls = 0
    var calls = 0
    var closed = false
    var failure: Throwable? = null

    override fun describe(): LocalDetectorIdentity {
        describeCalls++
        return identity
    }

    override fun recognize(invocation: LocalDetectorInvocation): LocalDetectorResponse {
        calls++
        failure?.let { throw it }
        return respond(invocation)
    }

    override fun close() {
        closed = true
    }
}
