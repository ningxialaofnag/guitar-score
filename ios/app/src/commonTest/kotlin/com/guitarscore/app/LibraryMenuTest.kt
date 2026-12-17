package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * F-1 / R27 长按菜单的项数与顺序：用户谱、内置谱、原乐谱三类是界面唯一来源，
 * 避免以后在 Compose 代码里各写一份后漏项。
 */
class LibraryMenuTest {
    private fun entry(source: LibrarySource) = LibraryEntry(
        id = "test",
        title = "Test",
        composer = "Composer",
        summary = "C major / 4/4 / 16",
        source = source,
    )

    @Test
    fun userScoreMenuIsOpenInfoExportDelete() {
        assertEquals(
            listOf(
                LibraryMenuCommand.OPEN,
                LibraryMenuCommand.ADD_TO_SETLIST,
                LibraryMenuCommand.EDIT_INFO,
                LibraryMenuCommand.EXPORT,
                LibraryMenuCommand.DELETE,
            ),
            scoreMenuCommands(entry(LibrarySource.USER)),
        )
    }

    @Test
    fun bundledScoreCanOpenOrJoinASetlist() {
        assertEquals(
            listOf(LibraryMenuCommand.OPEN, LibraryMenuCommand.ADD_TO_SETLIST),
            scoreMenuCommands(entry(LibrarySource.BUNDLED)),
        )
    }

    @Test
    fun originalMenuIsOpenRecognizeExportDelete() {
        assertEquals(
            listOf(
                LibraryMenuCommand.OPEN,
                LibraryMenuCommand.ADD_TO_SETLIST,
                LibraryMenuCommand.ORIGINAL_EDIT_INFO,
                LibraryMenuCommand.RECOGNIZE,
                LibraryMenuCommand.EXPORT,
                LibraryMenuCommand.DELETE,
            ),
            originalMenuCommands(),
        )
    }

    @Test
    fun everySortAndViewOptionHasItsOwnPlainLanguageExplanation() {
        // 排序面板给三项各配一句说明；标签和说明都不重复，避免「已选」之外看不懂差在哪。
        assertEquals(3, LibrarySort.entries.size)
        assertEquals(3, LibrarySort.entries.map { it.label }.toSet().size)
        assertEquals(3, LibrarySort.entries.map { librarySortDetail(it) }.toSet().size)
        assertTrue(LibrarySort.entries.all { librarySortDetail(it).isNotBlank() })

        // 视图面板固定网格在前、列表在后；即使清装默认网格，也把两项一次列全。
        assertEquals(listOf(LibraryView.GRID, LibraryView.LIST), LIBRARY_VIEW_OPTIONS)
        assertEquals(
            listOf("显示谱面封面，一屏三首", "一行一首，一次看更多曲名"),
            LIBRARY_VIEW_OPTIONS.map { libraryViewDetail(it) },
        )
    }
}
