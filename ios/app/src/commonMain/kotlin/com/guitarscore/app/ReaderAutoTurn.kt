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

/**
 * R47：自动翻页全列选项。旧版是「关 + 五档」六枚并排小胶囊，只有底色区分，
 * 也没有说明各档适合怎样的段落；现在和播放速度、循环、标注一样用同样的选项行：
 * 一档一行，说明写在名字下，当前项沿用具名「已选」与 selected 语义。
 */
internal data class ReaderAutoTurnChoice(
    val seconds: Int?,
    val label: String,
    val detail: String,
)

internal val READER_AUTO_TURN_CHOICES: List<ReaderAutoTurnChoice> = listOf(
    ReaderAutoTurnChoice(
        seconds = null,
        label = readerAutoTurnLabel(null),
        detail = "不自动翻页，由你点按、轻扫或踩踏板。",
    ),
    ReaderAutoTurnChoice(
        seconds = 15,
        label = readerAutoTurnLabel(15),
        detail = "每 15 秒翻一页；适合一眼读完的短句。",
    ),
    ReaderAutoTurnChoice(
        seconds = 30,
        label = readerAutoTurnLabel(30),
        detail = "每 30 秒翻一页；适合一般的一行练习。",
    ),
    ReaderAutoTurnChoice(
        seconds = 45,
        label = readerAutoTurnLabel(45),
        detail = "每 45 秒翻一页；留给慢速练习和换把位。",
    ),
    ReaderAutoTurnChoice(
        seconds = 60,
        label = readerAutoTurnLabel(60),
        detail = "每 60 秒翻一页；适合较长的句子。",
    ),
    ReaderAutoTurnChoice(
        seconds = 90,
        label = readerAutoTurnLabel(90),
        detail = "每 90 秒翻一页；适合边弹边慢慢核对。",
    ),
)

/** 下一页的页码；已在末页、空文档或页码越界时没有可去的页。 */
internal fun readerAutoTurnTarget(pageIndex: Int, pageCount: Int): Int? =
    if (pageIndex in 0 until pageCount - 1) pageIndex + 1 else null

/**
 * R63：自动翻页会不会走表。除了用户选的间隔，还要求谱面已就绪、正在纯看谱，
 * 且 App 在前台活跃——切走、锁屏或被系统盖住时一律暂停，回来从当前页重新计。
 */
internal fun readerAutoTurnEligible(
    seconds: Int?,
    appForeground: Boolean,
    documentReady: Boolean,
    loading: Boolean,
    playing: Boolean,
    audioTrackPlaying: Boolean,
    audioTrackRecording: Boolean,
    performanceMode: Boolean,
    pureReading: Boolean,
): Boolean =
    seconds != null && appForeground && documentReady && !loading && !playing &&
        !audioTrackPlaying && !audioTrackRecording && !performanceMode && pureReading

/**
 * R73：根作用域盖在指法谱上的浮层。这些浮层打开期间看谱页仍留在组合里，
 * 所以必须显式告诉 ReaderScreen「现在不是纯读谱」：自动翻页、隐形点按和踏板
 * 都应暂停，不能只挡住触摸却让计时器继续走。
 */
internal fun readerBlockingOverlayVisible(
    recognitionQueueVisible: Boolean,
    originalVisible: Boolean,
    tunerVisible: Boolean,
    metronomeVisible: Boolean,
): Boolean =
    recognitionQueueVisible || originalVisible || tunerVisible || metronomeVisible
