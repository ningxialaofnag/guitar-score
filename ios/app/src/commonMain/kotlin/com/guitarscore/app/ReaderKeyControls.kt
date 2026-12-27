package com.guitarscore.app

import com.guitarscore.app.performance.PedalAction

/**
 * R20：读谱页外部翻页键的去向。
 *
 * 读谱和演奏模式现在共用同一个硬件按键入口（蓝牙翻页踏板 / 外接键盘），但语义不同：
 * 读谱时 NEXT/PREVIOUS 翻**页**，演奏时翻**行**。这里只算目标页，不改状态，方便单测。
 *
 * 返回 null 表示这不是读谱页的动作（目前只有演奏模式的暂停键）。
 * 已在第一页/最后一页时返回当前页——宿主仍然吞掉这个键，不要让它落到系统控件上。
 */
internal fun readerTurnTargetPage(
    action: PedalAction,
    pageIndex: Int,
    pageCount: Int,
): Int? {
    if (pageCount <= 0) return null
    val current = pageIndex.coerceIn(0, pageCount - 1)
    return when (action) {
        PedalAction.NEXT -> (current + 1).coerceAtMost(pageCount - 1)
        PedalAction.PREVIOUS -> (current - 1).coerceAtLeast(0)
        PedalAction.TOGGLE_PAUSE -> null
    }
}
