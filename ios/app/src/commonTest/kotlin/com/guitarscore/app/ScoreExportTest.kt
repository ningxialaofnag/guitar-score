package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScoreExportTest {

    @Test
    fun titleWinsAndKnownScoreExtensionIsNotDoubled() {
        assertEquals("Sonata in C.musicxml", musicXmlExportFileName("Sonata in C", "p01.png", "mx-a"))
        assertEquals("Sonata in C.musicxml", musicXmlExportFileName("Sonata in C.musicxml", "p01.png", "mx-a"))
        assertEquals("Sonata in C.musicxml", musicXmlExportFileName("Sonata in C.XML", "p01.png", "mx-a"))
    }

    @Test
    fun blankTitleFallsBackToSourceFileWithoutExtension() {
        assertEquals("n24-app-p01.musicxml", musicXmlExportFileName(null, "n24-app-p01.png", "mx-a"))
        assertEquals("n24-app-p01.musicxml", musicXmlExportFileName("   ", "n24-app-p01.png", "mx-a"))
        assertEquals("doc08-p0022.musicxml", musicXmlExportFileName("", "doc08-p0022", "mx-a"))
    }

    @Test
    fun blankTitleAndSourceFallBackToIdThenGenericName() {
        assertEquals("mx-cd91957e.musicxml", musicXmlExportFileName(null, null, "mx-cd91957e"))
        assertEquals("guitar-score.musicxml", musicXmlExportFileName(null, "\t", "  "))
        assertEquals("guitar-score.musicxml", musicXmlExportFileName(null, null, null))
    }

    @Test
    fun illegalCharactersAndControlCharsAreReplaced() {
        val name = musicXmlExportFileName("a/b\\c:d*e?f\"g<h>i|j\u0001k", null, null)
        assertEquals("a_b_c_d_e_f_g_h_i_j_k.musicxml", name)
    }

    @Test
    fun pathSeparatorsCanNeverEscapeTheExportDirectory() {
        val name = musicXmlExportFileName("../../etc/passwd", null, null)
        assertFalse(name.contains('/'), "导出名不得含目录分隔符：$name")
        assertFalse(name.contains('\\'), "导出名不得含目录分隔符：$name")
        assertTrue(name.endsWith(".musicxml"))
        assertFalse(name.startsWith("."), "导出名不得是隐藏文件：$name")
        val windows = musicXmlExportFileName("..\\..\\Windows\\system32", null, null)
        assertFalse(windows.contains('\\') || windows.contains('/'), windows)
    }

    @Test
    fun surroundingWhitespaceAndDotsAreTrimmed() {
        assertEquals("Study 2.musicxml", musicXmlExportFileName("  Study 2...  ", null, null))
        assertEquals("p01.musicxml", musicXmlExportFileName("...", "p01.png", null))
    }

    @Test
    fun longNamesAreTruncatedWithoutSplittingSurrogatePair() {
        val long = "a".repeat(100)
        val name = musicXmlExportFileName(long, null, null)
        assertEquals("a".repeat(MAX_EXPORT_NAME_CHARS) + ".musicxml", name)

        // 60 个字符刚好落在代理对前：截断不能留下孤立的高代理。
        val emoji = "😀" // 2 个 UTF-16 单元
        val nameWithEmoji = musicXmlExportFileName("a".repeat(MAX_EXPORT_NAME_CHARS - 1) + emoji, null, null)
        val base = nameWithEmoji.removeSuffix(".musicxml")
        assertTrue(base.length <= MAX_EXPORT_NAME_CHARS, "base=${base.length}")
        assertTrue(base.length == MAX_EXPORT_NAME_CHARS - 1, "孤立代理应被丢掉：base=${base.length}")
        assertFalse(base.last().isHighSurrogate())
    }

    @Test
    fun fileExtensionLookingNameIsKeptWhenNotScoreExtension() {
        // .png 只对「来源文件名」剥离；标题里的点与缩写保持原样。
        assertEquals("Op. 60 No. 1.musicxml", musicXmlExportFileName("Op. 60 No. 1", "ignored.png", null))
    }

    @Test
    fun savedReceiptUsesTheNameReturnedByTheSystemAfterRename() {
        // 用户在系统保存面板把 Adelita 改成 R14-renamed；回执不能继续说旧名字。
        val outcome = ScoreExportOutcome(ScoreExportResult.SAVED, "R14-renamed.musicxml")
        assertEquals("R14-renamed.musicxml", exportedFileName(outcome, "Adelita.musicxml"))
        val message = exportedFileSavedMessage(outcome, "Adelita.musicxml")
        assertTrue(message.contains("R14-renamed.musicxml"), message)
        assertFalse(message.contains("Adelita"), message)
        assertTrue(message.contains("「文件」App"), message)
    }

    @Test
    fun missingOrBlankSavedNameFallsBackToTheSuggestedName() {
        val suggested = "Adelita (Mazurca) — 教学改编.musicxml"
        assertEquals(suggested, exportedFileName(ScoreExportOutcome(ScoreExportResult.SAVED), suggested))
        assertEquals(
            suggested,
            exportedFileName(ScoreExportOutcome(ScoreExportResult.SAVED, "  \n "), suggested),
        )
        assertEquals(
            "Prelude.musicxml",
            exportedFileName(ScoreExportOutcome(ScoreExportResult.SAVED, " Prelude.musicxml "), suggested),
        )
    }
}
