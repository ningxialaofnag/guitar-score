package com.guitarscore.app

import kotlin.math.abs

/**
 * 整改 F-1：看谱页的隐形手势。依据 forScore 15.2 官方 Basics 与其手势设置页：
 * - 页面左右各 1/3 轻点翻页，中间 1/3 轻点显示/隐藏工具栏；
 * - 轻扫超过页宽 20% 且以横向为主时翻页（缩放后可横滑时由滚动优先，不抢）；
 * - 双击中间打开显示选项，双击两侧翻一页；
 * - 长按进入批注。
 *
 * 纯函数便于测试，界面层只负责把指针位置换算成这些命令。
 */
internal enum class ReaderTapZone { PREVIOUS_PAGE, CENTER, NEXT_PAGE }

internal fun readerTapZone(offsetX: Float, width: Float): ReaderTapZone {
    if (width <= 0f || offsetX < 0f || offsetX > width) return ReaderTapZone.CENTER
    val x = offsetX
    val third = width / 3f
    return when {
        x < third -> ReaderTapZone.PREVIOUS_PAGE
        x > third * 2f -> ReaderTapZone.NEXT_PAGE
        else -> ReaderTapZone.CENTER
    }
}

/** 只在横向位移明显大于纵向位移时判为翻页轻扫；返回 null 表示不处理。 */
internal fun readerSwipeZone(dx: Float, dy: Float, width: Float): ReaderTapZone? {
    if (width <= 0f) return null
    if (abs(dx) < width * 0.2f) return null
    if (abs(dx) <= abs(dy) * 1.5f) return null
    return if (dx < 0f) ReaderTapZone.NEXT_PAGE else ReaderTapZone.PREVIOUS_PAGE
}
