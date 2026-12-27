package com.guitarscore.app

/**
 * R26：曲目单里一首指法谱自然播完后该怎么办。
 *
 * 只有「关」循环时才能接到下一首；整曲/本页循环是用户明确的重复意图，不能被连播抢走。
 * 下一项也是指法谱才自动进入并继续起播；下一项是原谱时没有可播放的音频时间轴，
 * 只提示用户手动翻页，不凭空打开一个无法续播的页面。曲目单最后一首播完仍照旧停住。
 */
internal enum class ReaderPlaybackEndAction {
    STOP,
    CONTINUE_NEXT_SCORE,
    NEXT_ORIGINAL_NEEDS_MANUAL_TURN,
}

internal fun readerPlaybackEndAction(
    loopMode: ReaderLoopMode,
    nextMemberId: String?,
): ReaderPlaybackEndAction {
    if (loopMode != ReaderLoopMode.OFF) return ReaderPlaybackEndAction.STOP
    val next = nextMemberId ?: return ReaderPlaybackEndAction.STOP
    return if (isOriginalSetlistMember(next)) {
        ReaderPlaybackEndAction.NEXT_ORIGINAL_NEEDS_MANUAL_TURN
    } else {
        ReaderPlaybackEndAction.CONTINUE_NEXT_SCORE
    }
}
