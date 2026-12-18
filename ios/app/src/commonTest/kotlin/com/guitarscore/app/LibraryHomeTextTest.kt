package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 产品化 R1 曲库卡面文案：
 * - 原文模式只显示原文，去生卒年；
 * - 中英对照：译文做主标题、原文做副标题、作曲家一行；
 * - 只中文只用译文，缺译文时回退原文（不能空着）；
 * - 原谱卡只显示去扩展名的文件名与页数。
 */
class LibraryHomeTextTest {
    private val entry = LibraryEntry(
        id = "tarrega-adelita-e-minor",
        title = "Adelita (Mazurca)",
        composer = "Francisco Tárrega（1852–1909）",
        summary = "3/4 · 16 小节",
    )
    private val trans = MetadataTranslation(
        title = "阿德丽塔（马祖卡舞曲）",
        composer = "弗朗西斯科·塔雷加",
    )

    @Test
    fun originalModeKeepsOriginalAndStripsYears() {
        assertEquals("Adelita (Mazurca)", libraryCardTitle(entry, MetadataTranslationMode.ORIGINAL, trans))
        assertNull(libraryCardOriginalTitle(entry, MetadataTranslationMode.ORIGINAL, trans))
        assertEquals("Francisco Tárrega", libraryCardComposer(entry, MetadataTranslationMode.ORIGINAL, trans))
    }

    @Test
    fun bilingualUsesTranslatedTitleWithOriginalSubtitle() {
        assertEquals("阿德丽塔（马祖卡舞曲）", libraryCardTitle(entry, MetadataTranslationMode.BILINGUAL, trans))
        assertEquals("Adelita (Mazurca)", libraryCardOriginalTitle(entry, MetadataTranslationMode.BILINGUAL, trans))
        assertEquals("弗朗西斯科·塔雷加", libraryCardComposer(entry, MetadataTranslationMode.BILINGUAL, trans))
    }

    @Test
    fun translatedModeUsesTranslatedOnly() {
        assertEquals("阿德丽塔（马祖卡舞曲）", libraryCardTitle(entry, MetadataTranslationMode.TRANSLATED, trans))
        assertNull(libraryCardOriginalTitle(entry, MetadataTranslationMode.TRANSLATED, trans))
        assertEquals("弗朗西斯科·塔雷加", libraryCardComposer(entry, MetadataTranslationMode.TRANSLATED, trans))
    }

    @Test
    fun missingTranslationFallsBackToOriginal() {
        assertEquals("Adelita (Mazurca)", libraryCardTitle(entry, MetadataTranslationMode.BILINGUAL, null))
        assertNull(libraryCardOriginalTitle(entry, MetadataTranslationMode.BILINGUAL, null))
        assertEquals("Francisco Tárrega", libraryCardComposer(entry, MetadataTranslationMode.TRANSLATED, null))
    }

    @Test
    fun composerWithoutYearsIsUnchanged() {
        assertEquals("Fernando Sor", composerName("Fernando Sor"))
        assertEquals("Fernando Sor", composerName("Fernando Sor (1778-1839)"))
    }

    @Test
    fun originalCardShowsFileNameWithoutExtensionAndPages() {
        val original = OriginalEntry(id = "o1", name = "manual.pdf", kind = "PDF", pageCount = 50)
        assertEquals("manual", originalCardTitle(original))
        assertEquals("50 页", originalSubtitle(original))
        assertEquals("manual", originalCardTitle(OriginalEntry(id = "o2", name = "manual", kind = "PDF", pageCount = 1)))
        assertEquals(
            "相册照片",
            originalCardTitle(OriginalEntry(id = "o3", name = "photo-1797471223451.png", kind = "IMAGE", pageCount = 1)),
        )
    }

    @Test
    fun scrollReturnsToTopOnlyWhenLibraryContextActuallyChanges() {
        val initial = LibraryScrollContext(
            filter = LibraryFilter.ALL,
            query = "",
            sort = LibrarySort.TITLE,
            view = LibraryView.GRID,
        )
        assertEquals(false, libraryScrollContextChanged(null, initial), "首次进入不强制回顶")
        assertEquals(false, libraryScrollContextChanged(initial, initial), "从看谱返回上下文没变，不回顶")
        assertEquals(
            true,
            libraryScrollContextChanged(initial, initial.copy(query = "塔雷加")),
        )
        assertEquals(
            true,
            libraryScrollContextChanged(initial, initial.copy(filter = LibraryFilter.ORIGINALS)),
        )
        assertEquals(
            true,
            libraryScrollContextChanged(initial, initial.copy(sort = LibrarySort.COMPOSER)),
        )
        assertEquals(
            true,
            libraryScrollContextChanged(initial, initial.copy(view = LibraryView.LIST)),
        )
    }
}
