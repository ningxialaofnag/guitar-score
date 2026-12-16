package com.guitarscore.app

/**
 * 看谱双页（左右对开）的翻页规则（T-0303 补：产品 A 级「双页」）。
 *
 * 只放纯函数，界面与测试共用：
 * - 对开页成对：(0,1)、(2,3)…（0 起页号），翻页一次跨两页；
 * - 最后一对只剩左页时右页留白（与纸质书一致），不把最后一页放大成整宽；
 * - 自动翻页（播放/校准光标）与手动翻页走同一套页边界：光标落在右页时仍停在
 *   当前对开，不会把右页撕成新的左页。
 *
 * 竖屏单页是产品默认；双页只在横屏（或用户显式切换）时启用，界面层决定是否传
 * `spread = true`，这里不关心屏幕方向。
 */
object ReaderSpread {

    /** 一屏对开显示的页数。 */
    const val PAGES_PER_SPREAD = 2

    /** 把任意页号落到所在对开的起始页（偶数页号）；负数按 0 处理。 */
    fun pairStart(pageIndex: Int): Int {
        val clamped = pageIndex.coerceAtLeast(0)
        return clamped - (clamped % PAGES_PER_SPREAD)
    }

    /**
     * 整改 F-1 / 给谱面最大化：横屏默认双页只对多页谱生效；单页谱横屏仍单页铺满，
     * 不在右边留半屏空白。用户显式给 `--spread` / 点「双页」时无条件服从。
     */
    fun wantsSpread(isLandscape: Boolean, pageCount: Int, override: Boolean?): Boolean =
        override ?: (isLandscape && pageCount > 1)

    /** 当前对开实际可见的页号（越界的过滤掉；`pageCount <= 0` 返回空）。 */
    fun visiblePages(pageIndex: Int, pageCount: Int, spread: Boolean): List<Int> {
        if (pageCount <= 0) return emptyList()
        if (!spread) return listOf(pageIndex.coerceIn(0, pageCount - 1))
        val start = pairStart(pageIndex).coerceIn(0, pageCount - 1)
        val second = start + 1
        return if (second < pageCount) listOf(start, second) else listOf(start)
    }

    /** 自动翻页落点：双页时对准目标页所在对开的起始页；单页就是目标页本身。 */
    fun alignToVisible(pageIndex: Int, pageCount: Int, spread: Boolean): Int {
        if (pageCount <= 0) return 0
        val clamped = pageIndex.coerceIn(0, pageCount - 1)
        return if (spread) pairStart(clamped) else clamped
    }

    /** 上一屏的起始页；已经到第一屏时返回 null。 */
    fun previousStart(pageIndex: Int, pageCount: Int, spread: Boolean): Int? {
        if (pageCount <= 0) return null
        val current = alignToVisible(pageIndex, pageCount, spread)
        if (current <= 0) return null
        return if (spread) (current - PAGES_PER_SPREAD).coerceAtLeast(0) else current - 1
    }

    /** 下一屏的起始页；已经到最后一屏时返回 null。 */
    fun nextStart(pageIndex: Int, pageCount: Int, spread: Boolean): Int? {
        if (pageCount <= 0) return null
        val current = alignToVisible(pageIndex, pageCount, spread)
        val step = if (spread) PAGES_PER_SPREAD else 1
        val next = current + step
        return next.takeIf { it < pageCount }
    }

    /** 底部页码文案：「第 2–3 / 5 页」或「第 5 / 5 页」。 */
    fun pageLabel(pageIndex: Int, pageCount: Int, spread: Boolean): String {
        val visible = visiblePages(pageIndex, pageCount, spread)
        return when {
            visible.isEmpty() -> "第 0 / 0 页"
            visible.size == 1 -> "第 ${visible[0] + 1} / $pageCount 页"
            else -> "第 ${visible[0] + 1}–${visible.last() + 1} / $pageCount 页"
        }
    }
}
