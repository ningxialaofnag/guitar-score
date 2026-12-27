package com.guitarscore.app

import com.guitarscore.app.playback.PlaybackLoop
import com.guitarscore.app.playback.PlaybackPlan
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.PlaybackState
import kotlin.math.roundToInt

/**
 * 产品化 R19：看谱页的播放围绕「当前页」工作。
 *
 * 之前的底部播放只会在整首开头起播：翻到第 2 页按播放会先跳回第 1 页，循环也只能
 * 整曲。用户拿着整页谱练当前这段时，这两个默认都不顺手。现在：
 * - 底部播放从当前页的第一条事件开始；暂停在当前页就接着播，翻到别页后则从新页开头；
 * - 工具里的「循环」可选 关 / 整曲 / 本页（R39 起用明示选项页，不再逐次轮转）；
 *   本页循环只绕当前页的时间段；
 * - 仍保留既有口径：每绕一遍 +0.05×，最高原速（只对开启循环时生效）。
 *
 * 这文件只做时间范围与状态决策；播放器、光标与翻页仍在 App.kt 里。
 */
enum class ReaderLoopMode(val label: String) {
    OFF("关"),
    WHOLE("整曲"),
    PAGE("本页");
}

/**
 * R45：设置里的「默认循环」用与看谱工具相同的三档。值的文本只用于本机设置与备份；
 * 不认识的文本退回关，不把用户锁在循环里。
 */
internal val ReaderLoopMode.wire: String
    get() = when (this) {
        ReaderLoopMode.OFF -> "off"
        ReaderLoopMode.WHOLE -> "whole"
        ReaderLoopMode.PAGE -> "page"
    }

internal fun readerLoopModeFromWire(value: String?): ReaderLoopMode =
    ReaderLoopMode.entries.firstOrNull { it.wire == value } ?: ReaderLoopMode.OFF

/** 看谱工具与设置选项页共用同一份白话说明；自动续曲只改变工具里「关」那一档的解释。 */
internal fun readerLoopModeDetail(
    mode: ReaderLoopMode,
    autoContinueNext: Boolean = false,
): String = when (mode) {
    ReaderLoopMode.OFF -> if (autoContinueNext) {
        "不循环；这一首播完接着下一首指法谱"
    } else {
        "不循环，播完就停"
    }
    ReaderLoopMode.WHOLE -> "整首播完，从头再播"
    ReaderLoopMode.PAGE -> "只重复当前这一页"
}

/**
 * R39：工具里的播放速度直接列出来让用户选，不再让一行「速度」点一下换一档。
 * 选项同时在设置页与看谱工具里使用，档位和文案只维护这一份。
 */
internal data class ReaderSpeedOption(
    val rate: Double,
    val name: String,
    val detail: String,
) {
    val label: String get() = readerSpeedLabel(rate)
}

internal val READER_SPEED_OPTIONS = listOf(
    ReaderSpeedOption(1.0, "原速", "按乐谱原速度播放"),
    ReaderSpeedOption(0.75, "稍慢", "放慢到四分之三"),
    ReaderSpeedOption(0.5, "半速", "放慢到一半"),
)

internal val READER_SPEED_STEPS: List<Double> = READER_SPEED_OPTIONS.map { it.rate }

internal fun readerSpeedLabel(rate: Double): String {
    val hundredths = (rate * 100.0).roundToInt().coerceAtLeast(0)
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" }}×"
}

/** 当前页在演奏时间轴上的连续播放区间（秒，原速时间轴）。 */
internal data class PagePlaybackSpan(
    val startSeconds: Double,
    val endSeconds: Double,
) {
    val playbackLoop: PlaybackLoop get() = PlaybackLoop(startSeconds, endSeconds)
}

/**
 * 求当前页第一次出现时在演奏时间轴上占的连续区间。
 *
 * 播放表按演奏先后排（带反复的曲子同一小节会出现多遍），所以这里沿演奏顺序找到
 * 第一条属于本页的事件，走到第一条属于其他页的事件为止；到曲末则取总时长。
 * 没在演奏里出现过的页、空谱、以及区间长度为 0 的退化情况返回 null。
 *
 * 带反复且反复会跳回前面页的曲子，本页只取第一次连续出现的区间——这是页面级
 * 循环的边界，不把非连续的多次出现硬凑成一个区间。
 */
internal fun pagePlaybackSpan(
    plan: PlaybackPlan,
    cursorPages: IntArray,
    pageIndex: Int,
): PagePlaybackSpan? {
    if (pageIndex < 0 || plan.events.isEmpty()) return null
    val startIndex = plan.events.indexOfFirst { event ->
        cursorPages.getOrNull(event.linearIndex) == pageIndex
    }
    if (startIndex < 0) return null
    val start = plan.events[startIndex].onsetSeconds
    var end = plan.totalSeconds
    for (i in (startIndex + 1) until plan.events.size) {
        val event = plan.events[i]
        if (cursorPages.getOrNull(event.linearIndex) != pageIndex) {
            end = event.onsetSeconds
            break
        }
    }
    if (end <= start + TIME_EPSILON) return null
    return PagePlaybackSpan(start, end)
}

/**
 * 把速度与循环模式交给播放器（只设置，不起播）。
 * - 关：取消循环，保留当前速率；
 * - 整曲：0 → 总时长；
 * - 本页：当前页区间；该页没有可播区间时退回不循环，不改模式选择。
 */
internal fun applyReaderPlaybackSettings(
    player: PlaybackPlayer,
    plan: PlaybackPlan,
    cursorPages: IntArray,
    pageIndex: Int,
    mode: ReaderLoopMode,
    speed: Double,
) {
    player.setRate(speed)
    when (mode) {
        ReaderLoopMode.OFF -> player.setLoop(null)
        ReaderLoopMode.WHOLE -> {
            if (player.durationSeconds > 0.0) {
                player.setLoop(
                    PlaybackLoop(0.0, player.durationSeconds),
                    speedUpStep = SPEED_UP_STEP,
                    speedUpMaxRate = SPEED_UP_MAX_RATE,
                )
            } else {
                player.setLoop(null)
            }
        }
        ReaderLoopMode.PAGE -> {
            val span = pagePlaybackSpan(plan, cursorPages, pageIndex)
            if (span != null) {
                player.setLoop(
                    span.playbackLoop,
                    speedUpStep = SPEED_UP_STEP,
                    speedUpMaxRate = SPEED_UP_MAX_RATE,
                )
            } else {
                player.setLoop(null)
            }
        }
    }
}

/**
 * 按底部播放按钮时调用（未在播放中）：
 * - 暂停点就在当前页 → 从暂停处接着播，不丢失练习中的落点；
 * - 否则（初始、结束、暂停后翻到别的页）→ 从当前页第一条事件开始；
 * - 任何情况下都按当前循环模式设好循环，再交给播放器起播。
 *
 * 返回播放器是否接受播放。空谱 / 音频未装入时返回 false。
 */
internal fun startReaderPlayback(
    player: PlaybackPlayer,
    plan: PlaybackPlan,
    cursorPages: IntArray,
    pageIndex: Int,
    mode: ReaderLoopMode,
    speed: Double,
): Boolean {
    val span = pagePlaybackSpan(plan, cursorPages, pageIndex)
    val cursorPage = cursorPages.getOrNull(player.cursorLinearIndex())
    val resumingOnThisPage = player.state == PlaybackState.PAUSED && cursorPage == pageIndex
    if (!resumingOnThisPage && span != null) player.seekTo(span.startSeconds)
    applyReaderPlaybackSettings(player, plan, cursorPages, pageIndex, mode, speed)
    return player.start()
}

/**
 * R98：合成试听正在播放时，用户手动翻页、点页点或从页码面板跳页。
 *
 * 之前这些入口只改界面的 `pageIndex`，音频时钟不动；帧循环马上按旧光标把页面翻回来
 * （往回跳），或让新页暂时没有光标、声音仍停在旧页（往前跳）。既然 R19 已经规定
 * 「在第几页按播放，就从这一页开头放」，手动跳到另一页也应把音频定位到那一页的
 * 起点，并马上把「本页」循环换成新页的区间，再保持播放。
 *
 * 只调用真实存在的页面；该页没有可播事件时返回 false，由调用方暂停而不是让
 * 页面与时钟错开。暂停状态不经过这里（暂停后的普通翻页不该自己起播）。
 */
internal fun seekReaderPlaybackToPage(
    player: PlaybackPlayer,
    plan: PlaybackPlan,
    cursorPages: IntArray,
    pageIndex: Int,
    mode: ReaderLoopMode,
    speed: Double,
): Boolean {
    val span = pagePlaybackSpan(plan, cursorPages, pageIndex) ?: return false
    // 先换循环区间再定位：上一页的「本页」循环还挂在播放器上时，不能把新页起点
    // 夹到旧区间里，也不能让下一帧先按旧循环把它拉回上一页开头。
    applyReaderPlaybackSettings(player, plan, cursorPages, pageIndex, mode, speed)
    player.seekTo(span.startSeconds)
    return true
}

/**
 * R145 / A-B02：帧循环是否应该把页面跟到 [newPage]。
 *
 * AVAudioPlayer 刚 seek／起播时可能回报比目标低约 30 ms 的时钟，所以当时钟还贴
 * 着**当前页**区间起点（±0.15 秒）时，不按它翻到上一页。旧写法只看
 * `position < 当前页起点 + 0.15`，从末页「整曲」循环绕回 0 秒时同样成立
 * （0 < 261.15），于是永远拒绝把页面翻回第 1 页；画面停在末页、光标消失，播放
 * 器却仍在 PLAYING。这里比较的是离当前页起点的距离，绕回曲首就能正常翻页。
 */
internal fun readerPlaybackShouldFollowPage(
    newPage: Int,
    currentPage: Int,
    currentPageSpan: PagePlaybackSpan?,
    positionSeconds: Double,
): Boolean {
    if (newPage == currentPage) return false
    val startupJitter = currentPageSpan != null &&
        kotlin.math.abs(positionSeconds - currentPageSpan.startSeconds) <= PLAYBACK_PAGE_EDGE_GRACE_SECONDS
    return !startupJitter
}

private const val SPEED_UP_STEP = 0.05
private const val SPEED_UP_MAX_RATE = 1.0
private const val TIME_EPSILON = 1e-9
private const val PLAYBACK_PAGE_EDGE_GRACE_SECONDS = 0.15
