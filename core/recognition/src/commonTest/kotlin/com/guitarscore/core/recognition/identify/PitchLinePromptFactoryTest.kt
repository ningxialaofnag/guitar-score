package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.preprocess.GrayPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PitchLinePromptFactoryTest {
    private val sid = "p000-s01"

    private fun request(inherited: LineAttributes? = LineAttributes(Clef("G", 2, -1), KeySignature(-1, "minor"), TimeSignature(3, 4))) =
        SystemRecognitionRequest(
            manifest = PageManifest(
                pageIndex = 0, pageId = "p000", preprocessVersion = "v21-s1-0.2", renderDpi = 600.0,
                source = SourceInfo("a".repeat(64), 100, 200, 600.0),
                systems = emptyList(), noStaff = false, quality = PageQuality("pass", emptyList()),
                warnings = emptyList(), stageVersions = emptyList(),
            ),
            system = ManifestSystem(
                systemId = sid, order = 1, bboxInPage = BBox(0.0, 0.0, 20.0, 10.0),
                cropRef = "p000-s01.png", cropSha256 = "b".repeat(64),
                cropSizePx = listOf(20, 10), transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0), lineSpacingPx = 5.0,
            ),
            crop = GrayPage(20, 10, ByteArray(200)),
            inherited = inherited,
            model = ModelProfile("m", null, "caller", "caller", "low", "caller"),
        )

    @Test fun promptPinsMilestoneScopeAndLineIdentity() {
        val p = PitchLinePromptFactory().create(request())
        assertEquals(PitchLinePromptFactory.PROMPT_VERSION, p.version)
        assertTrue(p.userText.contains("system_id=$sid"))
        assertTrue(p.userText.contains("crop_sha256=${"b".repeat(64)}"))
        assertTrue(p.userText.contains("fifths:-1"))
        for (needle in listOf(
            "只完成当前里程碑", "所有印刷的、有音高的椭圆符头", "TAB 数字", "方头、菱形、叉形",
            "中央 C 记作 C4", "不换算吉他实际低八度", "从左到右逐列", "同一竖列/同一和弦",
            "confidence 设为小于 0.6", "${PitchLinePromptFactory.MILESTONE_WARNING}",
            "duration=null", "texts=[]", "uncertainties", "不要 Markdown",
        )) {
            assertTrue(p.systemText.contains(needle), "缺少提示词口径：$needle")
        }
    }

    @Test fun firstLineShowsNoInheritedAttributes() {
        val p = PitchLinePromptFactory().create(request(inherited = null))
        assertTrue(p.userText.contains("无（首页首行"))
    }

    @Test fun sameRequestGivesSamePromptHash() {
        val f = PitchLinePromptFactory()
        assertEquals(f.create(request()).digest(), f.create(request()).digest())
    }
}
