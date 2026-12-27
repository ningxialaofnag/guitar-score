package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderBookmarksTest {
    @Test
    fun codecRoundTripKeepsUnicodeIdsAndDropsInvalidPages() {
        val source = mapOf(
            "mx-1" to setOf(2, 0, 2),
            "含 空格 · 谱" to setOf(7),
            "negative" to setOf(-1),
            "empty" to emptySet(),
        )
        val encoded = encodeReaderBookmarks(source)
        assertTrue(encoded.startsWith("GSB1\n"))
        assertEquals(
            mapOf("mx-1" to setOf(0, 2), "含 空格 · 谱" to setOf(7)),
            decodeReaderBookmarks(encoded),
        )
    }

    @Test
    fun malformedStoredTextFallsBackToNoBookmarks() {
        assertEquals(emptyMap(), decodeReaderBookmarks(null))
        assertEquals(emptyMap(), decodeReaderBookmarks(""))
        assertEquals(emptyMap(), decodeReaderBookmarks("GSB0\nYQ== 0\n"))
        assertEquals(emptyMap(), decodeReaderBookmarks("GSB1\n!!! 0\n"))
        assertEquals(emptyMap(), decodeReaderBookmarks("GSB1\nYQ== -1\n"))
        assertEquals(emptyMap(), decodeReaderBookmarks("GSB1\nYQ== 1,bad\n"))
        assertEquals(emptyMap(), decodeReaderBookmarks("GSB1\nYQ== 0 trailing-field\n"))
    }

    @Test
    fun toggleAddsRemovesAndRejectsOutOfRangePages() {
        val id = "tarrega-lagrima-e"
        val added = toggleReaderBookmark(emptyMap(), id, page = 1, pageCount = 4)
        assertEquals(setOf(1), added[id])
        val both = toggleReaderBookmark(added, id, page = 3, pageCount = 4)
        assertEquals(setOf(1, 3), both[id])
        val one = toggleReaderBookmark(both, id, page = 3, pageCount = 4)
        assertEquals(setOf(1), one[id])
        assertEquals(emptyMap(), toggleReaderBookmark(one, id, page = 1, pageCount = 4))
        assertEquals(both, toggleReaderBookmark(both, id, page = 4, pageCount = 4))
        assertEquals(both, toggleReaderBookmark(both, id, page = -1, pageCount = 4))
        assertEquals(both, toggleReaderBookmark(both, "", page = 1, pageCount = 4))
        assertEquals(both, toggleReaderBookmark(both, id, page = 1, pageCount = 0))
    }

    @Test
    fun invalidStoredPagesAreHiddenButValidOnesSurvive() {
        val byScore = mapOf("mx-1" to setOf(0, 3, 99))
        assertEquals(setOf(0, 3), readerBookmarksFor(byScore, "mx-1", pageCount = 4))
        assertEquals(emptySet(), readerBookmarksFor(byScore, "mx-1", pageCount = 0))
        assertEquals(emptySet(), readerBookmarksFor(byScore, "other", pageCount = 4))
    }

    @Test
    fun pageCellsChunkIntoFiveColumnRowsWithoutPadding() {
        assertEquals(emptyList(), readerPageCells(0))
        assertEquals(listOf(listOf(0)), readerPageCells(1))
        assertEquals(listOf(listOf(0, 1, 2, 3, 4), listOf(5, 6, 7, 8, 9), listOf(10, 11)), readerPageCells(12))
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), readerPageCells(5, columns = 2))
    }

    @Test
    fun preferencesStoreRoundTripTheBookmarkText() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(null, settings.loadReaderBookmarks())
        val text = encodeReaderBookmarks(mapOf("mx-1" to setOf(0, 2)))
        settings.saveReaderBookmarks(text)
        assertEquals(text, settings.loadReaderBookmarks())
        assertEquals(setOf(0, 2), decodeReaderBookmarks(settings.loadReaderBookmarks())["mx-1"])
    }

    @Test
    fun originalBookmarksUseTheirOwnNamespaceAndShareTheSameTable() {
        val originalId = "7f3c99aabbccddee"
        val originalKey = originalReaderBookmarkKey(originalId)
        assertTrue(originalKey.startsWith("original:"))
        assertTrue(isOriginalReaderBookmarkKey(originalKey))
        assertTrue(!isOriginalReaderBookmarkKey(originalId), "指法谱 id 不允许冒号，不能被当成原谱键")
        assertTrue(!isOriginalReaderBookmarkKey("original:"), "空原谱 id 不是有效书签键")

        // 同名哈希的指法谱与原谱各记各的 page，互不覆盖。
        val withScore = toggleReaderBookmark(emptyMap(), originalId, page = 0, pageCount = 5)
        val both = toggleReaderBookmark(withScore, originalKey, page = 2, pageCount = 3)
        assertEquals(setOf(0), both[originalId])
        assertEquals(setOf(2), both[originalKey])

        val decoded = decodeReaderBookmarks(encodeReaderBookmarks(both))
        assertEquals(setOf(2), readerBookmarksFor(decoded, originalKey, pageCount = 3))
        assertEquals(emptySet(), readerBookmarksFor(decoded, originalKey, pageCount = 2))
        assertEquals(decoded, toggleReaderBookmark(decoded, originalKey, page = -1, pageCount = 3))
    }
}
