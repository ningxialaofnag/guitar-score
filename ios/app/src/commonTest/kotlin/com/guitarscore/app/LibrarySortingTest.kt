package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R30：排序必须按卡片上此刻显示的标题 / 作曲家；最近打开排最前；选择与记录可持久化。
 */
class LibrarySortingTest {
    private val alphaByTitle = LibraryEntry("a", "Zeta (original)", "Zed", "")
    private val betaByTitle = LibraryEntry("b", "Alpha (original)", "Alpha", "")
    private val gammaByTitle = LibraryEntry("c", "Beta (original)", "Mike", "")
    private val plainCompare: (String, String) -> Int = { a, b -> a.compareTo(b) }
    private val translations = mapOf(
        "a" to MetadataTranslation(title = "A译文", composer = "A李"),
        "b" to MetadataTranslation(title = "Z译文", composer = "Z张"),
        "c" to MetadataTranslation(title = "B译文", composer = "B王"),
    )

    @Test
    fun titleSortUsesDisplayedTranslatedTitleNotHiddenOriginal() {
        val sorted = sortLibraryEntries(
            entries = listOf(alphaByTitle, betaByTitle, gammaByTitle),
            sort = LibrarySort.TITLE,
            translationMode = MetadataTranslationMode.TRANSLATED,
            translations = translations,
            recentlyOpened = emptyList(),
            compareText = plainCompare,
        )
        // 原文是 Z / A / B；中文显示后是 A / Z / B —— 顺序必须按后者。
        assertEquals(listOf("a", "c", "b"), sorted.map { it.id })
    }

    @Test
    fun composerSortUsesDisplayedTranslatedComposerThenTitle() {
        val sorted = sortLibraryEntries(
            entries = listOf(alphaByTitle, betaByTitle, gammaByTitle),
            sort = LibrarySort.COMPOSER,
            translationMode = MetadataTranslationMode.TRANSLATED,
            translations = translations,
            recentlyOpened = emptyList(),
            compareText = plainCompare,
        )
        // 显示作曲家 A李 / Z张 / B王 → a / c / b；不再按隐藏原文 Alpha / Mike / Zed。
        assertEquals(listOf("a", "c", "b"), sorted.map { it.id })
    }

    @Test
    fun recentSortPutsOpenedScoresInOrderThenFallsBackToTitle() {
        val sorted = sortLibraryEntries(
            entries = listOf(alphaByTitle, betaByTitle, gammaByTitle),
            sort = LibrarySort.RECENT,
            translationMode = MetadataTranslationMode.ORIGINAL,
            translations = emptyMap(),
            recentlyOpened = listOf(recentScoreKey("c"), recentScoreKey("b")),
            compareText = plainCompare,
        )
        assertEquals(listOf("c", "b", "a"), sorted.map { it.id })
    }

    @Test
    fun originalsFollowSortAndRecentToo() {
        val originals = listOf(
            OriginalEntry("o2", "Zeta 扫描", "jpg", 1),
            OriginalEntry("o1", "Alpha 扫描", "jpg", 1),
            OriginalEntry("o3", "Beta 扫描", "pdf", 2),
        )
        val byName = sortOriginalEntries(originals, LibrarySort.TITLE, emptyList(), plainCompare)
        // librarySearchText 会转小写，所以按 alpha / beta / zeta。
        assertEquals(listOf("o1", "o3", "o2"), byName.map { it.id })
        val recent = sortOriginalEntries(
            originals,
            LibrarySort.RECENT,
            listOf(recentOriginalKey("o2")),
            plainCompare,
        )
        assertEquals(listOf("o2", "o1", "o3"), recent.map { it.id })
    }

    @Test
    fun recordMovesToFrontDedupesAndCapsLength() {
        assertEquals(
            listOf("score:b", "score:a", "score:c"),
            recordRecentlyOpened(listOf("score:a", "score:c"), "score:b"),
        )
        assertEquals(
            listOf("score:a", "score:c"),
            recordRecentlyOpened(listOf("score:a", "score:c"), "score:a"),
        )
        assertEquals(
            listOf("score:c", "score:a", "score:b"),
            recordRecentlyOpened(listOf("score:a", "score:b", "score:c"), "score:c"),
        )
        // 只有带来源前缀的键才被接受：坏键不污染存储。
        assertEquals(listOf("score:a"), recordRecentlyOpened(listOf("score:a"), "bogus"))
        val full = (0 until RECENT_OPENED_LIMIT).map { "score:$it" }
        val next = recordRecentlyOpened(full, "score:new")
        assertEquals(RECENT_OPENED_LIMIT, next.size)
        assertEquals("score:new", next.first())
        assertTrue("score:${RECENT_OPENED_LIMIT - 1}" !in next)
    }

    @Test
    fun recentEncodingRoundTripsAndRejectsWrongMagicOrKeys() {
        val keys = listOf(recentOriginalKey("o2"), recentScoreKey("a"))
        assertEquals(keys, decodeRecentlyOpened(encodeRecentlyOpened(keys)))
        assertEquals(emptyList(), decodeRecentlyOpened(null))
        assertEquals(emptyList(), decodeRecentlyOpened("GARBAGE\nscore:a"))
        assertEquals(emptyList(), decodeRecentlyOpened("GSR1\nnot-a-key"))
        // 重复的键只留第一次；未知/坏行整份拒绝而不是半份生效。
        assertEquals(keys, decodeRecentlyOpened("GSR1\noriginal:o2\nscore:a\nscore:a"))
    }

    @Test
    fun preferencesWireValuesRoundTripAndFallBackSafely() {
        assertEquals(LibrarySort.RECENT, librarySortFromWire("recent"))
        assertEquals(LibrarySort.COMPOSER, librarySortFromWire("composer"))
        assertEquals(LibrarySort.TITLE, librarySortFromWire("broken"))
        assertEquals(LibraryView.LIST, libraryViewFromWire("list"))
        assertEquals(LibraryView.GRID, libraryViewFromWire(null))
        val settings = InMemoryScoreAnnotationSettings(
            initialLibrarySort = LibrarySort.RECENT.wire,
            initialLibraryView = LibraryView.LIST.wire,
            initialRecentlyOpened = "GSR1\nscore:a\n",
        )
        assertEquals(LibrarySort.RECENT.wire, settings.loadLibrarySort())
        assertEquals(LibraryView.LIST.wire, settings.loadLibraryView())
        assertEquals(listOf("score:a"), decodeRecentlyOpened(settings.loadRecentlyOpened()))
    }
}
