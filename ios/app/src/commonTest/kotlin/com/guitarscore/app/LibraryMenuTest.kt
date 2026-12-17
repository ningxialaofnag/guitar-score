package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
