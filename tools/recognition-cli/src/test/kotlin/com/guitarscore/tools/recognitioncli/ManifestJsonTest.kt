package com.guitarscore.tools.recognitioncli

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.page.PageManifestJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManifestJsonTest {
    @Test fun sixHundredDpiPageCoordinatesSurviveJsonEncoding() {
        val box = BBox(64.0, 872.0, 4949.0, 7015.5)
        val m = PageManifest(
            pageIndex = 0,
            pageId = "p000",
            preprocessVersion = "v21-s1-0.2",
            renderDpi = 600.0,
            source = SourceInfo("0".repeat(64), 4958, 7016, 600.0),
            systems = listOf(
                ManifestSystem(
                    "p000-s01", 1, box, "derived/v21-s1-0.2/p000/p000-s01.png",
                    "0".repeat(64), listOf(4885, 577),
                    Transform(64.0, 872.0, 1.0, 1.0, 0.0), 30.25,
                ),
            ),
            noStaff = false,
            quality = PageQuality("pass", emptyList()),
            warnings = emptyList(),
            stageVersions = emptyList(),
            schemaVersion = RecognitionSchemaVersions.PAGE_MANIFEST,
            originalPreserved = true,
        )
        val json = ManifestJson.encode(m)
        assertTrue(json.contains("\"bbox_in_page\": [64.0, 872.0, 4949.0, 7015.5]"), json)
        assertTrue(json.contains("\"offset_y\": 872.0"), json)
        assertTrue(!json.contains("2147.483647"), json)
        // W-A: CLI 只剩委托，输出必须与 core 的唯一规范编码逐字节一致。
        assertEquals(PageManifestJson.encode(m), json)
    }
}
