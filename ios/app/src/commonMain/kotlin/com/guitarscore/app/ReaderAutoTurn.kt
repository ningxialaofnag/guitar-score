package com.guitarscore.app

/**
 * R31：定时的「自动翻页」。
 *
 * 只做读谱页内的页级前进：每 [seconds] 秒翻到下一页，到本曲最后一页就停下，
 * 不越过曲目单边界去打开下一首。播放时由音频时钟负责跟页，校对/批注等模式
 * 各自占用谱面，所以这些时候不计时；重新回到纯读谱时从头计时。
 */
internal val READER_AUTO_TURN_OPTIONS: List<Int> = listOf(15, 30, 45, 60, 90)

/** 工具里这一行的当前值；null 表示关闭。 */
internal fun readerAutoTurnLabel(seconds: Int?): String =
    if (seconds == null) "关" else "$seconds 秒"

/** 下一页的页码；已在末页、空文档或页码越界时没有可去的页。 */
internal fun readerAutoTurnTarget(pageIndex: Int, pageCount: Int): Int? =
    if (pageIndex in 0 until pageCount - 1) pageIndex + 1 else null
