package com.guitarscore.app

import com.guitarscore.app.omr.RecognitionSource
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

    @Test
    fun addMenuSeparatesTabAndOriginalChoicesAndExplainsEveryEntry() {
        // 四个入口顺序不变：两个生成指法谱的在上，两个只保存原谱的在下。
        assertEquals(
            listOf(
                LibraryAddAction.RECOGNIZE_IMPORT,
                LibraryAddAction.IMPORT_MUSICXML,
                LibraryAddAction.IMPORT_ORIGINAL,
                LibraryAddAction.SCAN_ORIGINAL,
            ),
            LIBRARY_ADD_CHOICES.map { it.action },
        )
        assertEquals(
            listOf("识别导入（文件 / 相册 / 相机）", "导入 MusicXML…", "导入原谱（PDF / 图片）…", "扫描原谱…"),
            LIBRARY_ADD_CHOICES.map { it.label },
        )
        assertEquals(
            listOf("生成指法谱", "生成指法谱", "保存原谱", "保存原谱"),
            LIBRARY_ADD_CHOICES.map { it.group },
        )

        // 每项都有一句不重复的白话说明；原谱两项要明确「不生成指法谱」或只说保存，
        // 不让用户误以为导入/扫描原谱也会自动识别成六线谱。
        assertTrue(LIBRARY_ADD_CHOICES.all { it.detail.isNotBlank() })
        assertEquals(4, LIBRARY_ADD_CHOICES.map { it.detail }.toSet().size)
        assertTrue(LIBRARY_ADD_CHOICES.first { it.action == LibraryAddAction.IMPORT_ORIGINAL }.detail.contains("不生成指法谱"))
        assertTrue(LIBRARY_ADD_CHOICES.first { it.action == LibraryAddAction.SCAN_ORIGINAL }.detail.contains("相册"))
    }

    @Test
    fun scanOriginalOffersCameraAndPhotoLibraryWithDistinctPlainLanguage() {
        assertEquals(
            listOf(RecognitionSource.CAMERA, RecognitionSource.PHOTO_LIBRARY),
            SCAN_ORIGINAL_SOURCES.map { it.source },
        )
        assertEquals(listOf("拍照", "从相册选照片"), SCAN_ORIGINAL_SOURCES.map { it.label })
        assertEquals(2, SCAN_ORIGINAL_SOURCES.map { it.detail }.toSet().size)
        assertTrue(SCAN_ORIGINAL_SOURCES.all { it.detail.isNotBlank() })
    }
}
