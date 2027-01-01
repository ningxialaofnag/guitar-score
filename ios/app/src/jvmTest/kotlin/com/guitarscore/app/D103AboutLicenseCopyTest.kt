package com.guitarscore.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** D-103：关于与许可只陈述当前 v12 本地检测器、真实运行方式与真实许可/权重信息。 */
class D103AboutLicenseCopyTest {
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "docs/recognition-v2.1/REPLACEMENT-CLOSURE-PLAN.md").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根，无法检查 D-103 关于页")
    }

    private fun source(relative: String): String = File(repoRoot(), relative).readText()

    @Test
    fun cardsListCurrentLocalDetectorAndTruthfulLicenses() {
        val cards = aboutLicenseCards()
        assertEquals(
            listOf("GuitarScore", "本机识谱 · Copisteria v12 本地检测器", "PDFBox-Android", "Copisteria 代码许可", "Copisteria 模型权重"),
            cards.map { it.title },
        )
        val app = cards.first { it.title == "GuitarScore" }
        assertTrue(app.body.contains("CC BY-NC 4.0"))
        assertTrue(app.body.contains("禁止商业用途"))
        assertTrue(app.body.contains("原作者署名"))

        val recognition = cards.first { it.title.contains("本地检测器") }
        assertTrue(recognition.body.contains("copisteria/copista-28m+v12-geometry"))
        assertTrue(recognition.body.contains("v12"))
        assertTrue(recognition.body.contains("本机 CPU"))
        assertTrue(recognition.body.contains("127.0.0.1:18788"))
        assertTrue(recognition.body.contains("不调用云端 API 或大语言模型"))
        assertTrue(recognition.body.contains("没有切换其他模型或云端模型的入口"))
        assertTrue(recognition.body.contains("本应用不随包分发模型权重"))

        val code = cards.first { it.title == "Copisteria 代码许可" }
        assertTrue(code.body.contains("Apache License 2.0"))
        assertTrue(code.body.contains("KobiMusic"))
        assertTrue(code.body.contains("NOTICE"))
        assertTrue(code.body.contains("https://github.com/kobimusic/copisteria"))
        assertEquals("https://github.com/kobimusic/copisteria", code.linkUrl)

        val weights = cards.first { it.title == "Copisteria 模型权重" }
        assertTrue(weights.body.contains("copista-28m"))
        assertTrue(weights.body.contains("evidence-2m"))
        assertTrue(weights.body.contains("kobimusic/copista-28m"))
        assertTrue(weights.body.contains("不随本应用打包分发"))
        assertTrue(weights.body.contains("以其模型卡为准"))
        assertEquals("https://huggingface.co/kobimusic/copista-28m", weights.linkUrl)
    }

    @Test
    fun oldCloudModelClaimsAndLinksAreGone() {
        val cards = aboutLicenseCards()
        val all = cards.joinToString("\n") {
            listOfNotNull(it.title, it.body, it.linkLabel, it.linkUrl).joinToString("\n")
        }
        assertFalse(all.contains("DeepSeek"))
        assertFalse(all.contains("deepseek"))
        assertFalse(all.contains("Flash"))
        assertFalse(all.contains("V4.1"))
        assertFalse(all.contains("MIT License"))
        assertFalse(all.contains("多模态模型"))
        assertFalse(all.contains("也可在设置中接入其他兼容模型"))
        for (card in cards) {
            if (card.linkUrl != null) assertTrue(card.linkUrl!!.startsWith("https://"))
            if (card.linkUrl != null) assertTrue(card.linkLabel!!.endsWith("↗"))
        }
    }

    @Test
    fun aboutScreenRendersCardsAndKeepsVersionReadable() {
        val about = source("ios/app/src/commonMain/kotlin/com/guitarscore/app/AboutScreen.kt")
        assertTrue(about.contains("for (card in aboutLicenseCards())"))
        assertTrue(about.contains("text = \"版本 \${appVersionLabel()}\""))
        assertTrue(about.contains("text = \"关于与许可\""))
        assertTrue(about.contains("ChromeIconButton(onClick = onBack, description = \"返回\", icon = AppIcon.BACK)"))
        assertFalse(about.contains("DeepSeek"))
        assertFalse(about.contains("deepseek"))
        val settings = source("ios/app/src/commonMain/kotlin/com/guitarscore/app/SettingsScreen.kt")
        assertTrue(settings.contains("SettingsLabel(\"关于与许可\""))
    }
}
