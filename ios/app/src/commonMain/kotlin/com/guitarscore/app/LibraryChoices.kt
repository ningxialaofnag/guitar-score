package com.guitarscore.app

import com.guitarscore.app.omr.RecognitionSource

/**
 * 曲库右上角两个选项面板共用的说明。
 *
 * 选项面板和看谱工具的播放速度/循环一样：所有选择一次列全，当前项写「已选」；
 * 这里只放用户能读懂的白话，排序与视图的行为仍由原来的 LibrarySort / LibraryView 决定。
 */
internal fun librarySortDetail(sort: LibrarySort): String = when (sort) {
    LibrarySort.RECENT -> "最近打开过的排在最前"
    LibrarySort.TITLE -> "按当前显示的曲名排序"
    LibrarySort.COMPOSER -> "同一作曲家的曲谱排在一起"
}

/** 网格在前：它仍是新安装时的默认视图，另一项才是列表。 */
internal val LIBRARY_VIEW_OPTIONS: List<LibraryView> = listOf(
    LibraryView.GRID,
    LibraryView.LIST,
)

internal fun libraryViewDetail(view: LibraryView): String = when (view) {
    LibraryView.GRID -> "显示谱面封面，一屏三首"
    LibraryView.LIST -> "一行一首，一次看更多曲名"
}

/**
 * R41「添加」菜单的四个入口及其说明。
 *
 * 四个名字本身没有说清「哪些会变成可弹的指法谱，哪些只是把原谱存起来」，
 * 尤其是导入原谱 / 扫描原谱常被当成识别入口。这里把动作、分组和说明放在
 * 同一份数据里：界面只负责画出来和按动作派发，顺序和文案由单测锁定。
 */
internal enum class LibraryAddAction {
    RECOGNIZE_IMPORT,
    IMPORT_MUSICXML,
    IMPORT_ORIGINAL,
    SCAN_ORIGINAL,
}

internal data class LibraryAddChoice(
    val action: LibraryAddAction,
    val group: String,
    val label: String,
    val detail: String,
)

internal val LIBRARY_ADD_CHOICES: List<LibraryAddChoice> = listOf(
    LibraryAddChoice(
        action = LibraryAddAction.RECOGNIZE_IMPORT,
        group = "生成指法谱",
        label = "识别导入（文件 / 相册 / 相机）",
        detail = "识别谱面并生成指法谱，先校对再保存。",
    ),
    LibraryAddChoice(
        action = LibraryAddAction.IMPORT_MUSICXML,
        group = "生成指法谱",
        label = "导入 MusicXML…",
        detail = "导入其他打谱软件导出的 MusicXML 乐谱。",
    ),
    LibraryAddChoice(
        action = LibraryAddAction.IMPORT_ORIGINAL,
        group = "保存原谱",
        label = "导入原谱（PDF / 图片）…",
        detail = "原样保存已有 PDF 或图片，可按页查看，不生成指法谱。",
    ),
    LibraryAddChoice(
        action = LibraryAddAction.SCAN_ORIGINAL,
        group = "保存原谱",
        label = "扫描原谱…",
        detail = "拍照或从相册选一张或多张，自动裁边后保存为原谱。",
    ),
)

/**
 * R57：扫描原谱的来源。相册里已有拍好的谱面，不必为了自动裁边再拍一次；
 * 没有相机的设备也能走同一段裁剪 → 保存为原谱流程。
 */
internal data class ScanOriginalSourceChoice(
    val source: RecognitionSource,
    val label: String,
    val detail: String,
)

internal val SCAN_ORIGINAL_SOURCES: List<ScanOriginalSourceChoice> = listOf(
    ScanOriginalSourceChoice(
        source = RecognitionSource.CAMERA,
        label = "拍照",
        detail = "当场拍一张谱面照片，自动裁掉纸外背景。",
    ),
    ScanOriginalSourceChoice(
        source = RecognitionSource.PHOTO_LIBRARY,
        label = "从相册选照片",
        detail = "一次可选 20 张以内，按点选顺序合成一份原谱；每张自动裁掉纸外背景。",
    ),
)
