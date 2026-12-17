package com.guitarscore.app

/**
 * R32：半页翻页的纯状态（对照 forScore 的 Half-Page Turns）。
 *
 * 一页谱被分成两步看：
 * - 完整第 n 页；
 * - [showingTurn] 为 true 时，上半屏是第 n 页的下半页，下半屏是第 n+1 页的上半页；
 *   再向后一次才完整到第 n+1 页。
 *
 * 因此 n 页（0 起）和它后面的半页可以排成 2n、2n+1 两个位置；向后总在位置 +1，
 * 向前总在位置 -1。首尾的跨曲仍交给 [readerRunStep]：半页只在同一首曲子内部发生，
 * 不把上一首的下半页和下一首的上半页拼在一起。
 */
internal data class ReaderHalfTurnPosition(
    val pageIndex: Int,
    /** true：当前显示的是 [pageIndex] 的下半页 + 下一页的上半页。 */
    val showingTurn: Boolean,
)

/** 半页视图只有在「还有下一页」的页上才成立；末页和无效页号一律退回完整页。 */
internal fun readerHalfTurnShowing(
    pageIndex: Int,
    pageCount: Int,
    halfTurnAfter: Boolean,
): Boolean = halfTurnAfter && pageCount >= 2 && pageIndex in 0 until pageCount - 1

/**
 * 同一首曲内的下一/上一半页位置；返回 null 表示这一方向已经到头，需要宿主按
 * [readerRunStep] 决定是否跨曲目单成员。调用方传入的是已经约束过的 [showingTurn]，
 * 避免坏状态在末页拼出不存在的下一页。
 */
internal fun readerHalfTurnStep(
    direction: ReaderRunDirection,
    pageIndex: Int,
    pageCount: Int,
    showingTurn: Boolean,
): ReaderHalfTurnPosition? {
    if (pageCount <= 0) return null
    val current = pageIndex.coerceIn(0, pageCount - 1)
    val showing = readerHalfTurnShowing(current, pageCount, showingTurn)
    return when (direction) {
        ReaderRunDirection.NEXT -> when {
            showing -> ReaderHalfTurnPosition(current + 1, showingTurn = false)
            current < pageCount - 1 -> ReaderHalfTurnPosition(current, showingTurn = true)
            else -> null
        }
        ReaderRunDirection.PREVIOUS -> when {
            showing -> ReaderHalfTurnPosition(current, showingTurn = false)
            current > 0 -> ReaderHalfTurnPosition(current - 1, showingTurn = true)
            else -> null
        }
    }
}

/** 顶栏与可访问名称用：半页中同时写出两页，避免只报锚点页让人以为停在第 1 页。 */
internal fun readerHalfTurnPageLabel(
    pageIndex: Int,
    pageCount: Int,
    showingTurn: Boolean,
): String {
    if (!readerHalfTurnShowing(pageIndex, pageCount, showingTurn)) {
        return ReaderSpread.pageLabel(pageIndex, pageCount, spread = false)
    }
    return "第 ${pageIndex + 1}–${pageIndex + 2} / $pageCount 页 · 半页翻页"
}
