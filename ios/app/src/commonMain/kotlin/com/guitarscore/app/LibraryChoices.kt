package com.guitarscore.app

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
