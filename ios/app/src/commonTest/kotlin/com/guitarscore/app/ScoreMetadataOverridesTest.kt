package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScoreMetadataOverridesTest {
    private val base = LibraryEntry(
        id = "user-r21-meta",
        title = "识别乐谱",
        composer = "未知作曲家",
        summary = "16 小节",
        source = LibrarySource.USER,
    )

    @Test
    fun overrideOnlyStoresChangedFieldsAndNormalizesWhitespace() {
        val override = scoreMetadataOverrideFor(
            base,
            rawTitle = "  月光\n练习曲\t（第一乐章） ",
            rawComposer = "  费尔南多·索尔  ",
        )
        assertEquals(
            ScoreMetadataOverride(title = "月光 练习曲 （第一乐章）", composer = "费尔南多·索尔"),
            override,
        )
    }

    @Test
    fun unchangedBaseOrBlankTitleDoesNotCreateOverride() {
        assertNull(scoreMetadataOverrideFor(base, "识别乐谱", "未知作曲家"))
        assertNull(scoreMetadataOverrideFor(base, "   ", "索尔"))
    }

    @Test
    fun clearingComposerIsARealOverrideAndTitleCanBeUnchanged() {
        val override = assertNotNull(scoreMetadataOverrideFor(base, "识别乐谱", "  "))
        assertNull(override.title)
        assertEquals("", override.composer)
        assertEquals("", applyScoreMetadataOverride(base, override).composer)
        assertEquals("识别乐谱", applyScoreMetadataOverride(base, override).title)
    }

    @Test
    fun applyLeavesUnchangedEntriesAndOriginalObjectsAlone() {
        val other = base.copy(id = "another", title = "Another")
        val overrides = mapOf(base.id to ScoreMetadataOverride(title = "月光练习曲"))
        val result = applyScoreMetadataOverrides(listOf(base, other), overrides)
        assertEquals("月光练习曲", result[0].title)
        assertEquals("未知作曲家", result[0].composer)
        assertEquals("识别乐谱", base.title)
        assertEquals(other, result[1])
        assertEquals("Another", result[1].title)
    }

    @Test
    fun codecRoundTripsUnicodeEmptyAndNull() {
        val overrides = mapOf(
            "mx-1" to ScoreMetadataOverride(title = "Lágrima", composer = "F. Tárrega"),
            "mx-2" to ScoreMetadataOverride(title = null, composer = ""),
            "mx-3" to ScoreMetadataOverride(title = "含\t空 白", composer = null),
        )
        val text = encodeScoreMetadataOverrides(overrides)
        assertTrue(text.startsWith(SCORE_METADATA_OVERRIDE_FORMAT + "\n"))
        assertEquals(overrides, decodeScoreMetadataOverrides(text))
    }

    @Test
    fun emptyAndCorruptTextFallsBackToNoOverrides() {
        assertTrue(decodeScoreMetadataOverrides(null).isEmpty())
        assertTrue(decodeScoreMetadataOverrides("").isEmpty())
        assertTrue(decodeScoreMetadataOverrides(encodeScoreMetadataOverrides(emptyMap())).isEmpty())
        assertTrue(decodeScoreMetadataOverrides("GSMI1\n!!! ~ ~\n").isEmpty())
        assertTrue(decodeScoreMetadataOverrides("GSMI1\nYQ== ~\n").isEmpty())
        assertTrue(decodeScoreMetadataOverrides("GSMI1\nYQ== ~ ~ extra\n").isEmpty())
        assertTrue(decodeScoreMetadataOverrides("NOT-MAGIC\n").isEmpty())
    }

    @Test
    fun emptyOverrideRecordsAreNotPersisted() {
        val text = encodeScoreMetadataOverrides(
            mapOf("mx-empty" to ScoreMetadataOverride(), "mx-one" to ScoreMetadataOverride(title = "A")),
        )
        assertEquals(
            mapOf("mx-one" to ScoreMetadataOverride(title = "A")),
            decodeScoreMetadataOverrides(text),
        )
    }
}
