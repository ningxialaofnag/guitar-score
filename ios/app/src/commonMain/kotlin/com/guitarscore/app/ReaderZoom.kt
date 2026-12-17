package com.guitarscore.app

import kotlin.math.roundToInt

/**
 * 看谱页缩放口径（整改 B-1）：
 * - `zoom = 1` 表示“按宽”（一页铺满所在页槽的宽度）；
 * - 整页/100% 是相对“按宽”的倍数；
 * - 显示百分比按物理像素/排版像素计算，与校对页的 100% 口径一致。
 */
internal const val READER_MIN_ZOOM = 0.25f
internal const val READER_MAX_ZOOM = 4f
internal const val READER_ZOOM_STEP = 1.25f

internal enum class ReaderZoomMode { FIT_WIDTH, WHOLE_PAGE, ACTUAL, CUSTOM }

/**
 * R44：看谱「显示选项」里直接可见的三档缩放。
 *
 * 顺序仍是原来的 整页 → 按宽 → 100%；每档带一句白话说明，当前项不仅靠底色，
 * 还在文字里写「已选」。CUSTOM 是加减号调出来的临时档，不在三选一里。
 */
internal data class ReaderZoomChoice(
    val mode: ReaderZoomMode,
    val label: String,
    val hint: String,
)

internal val READER_ZOOM_CHOICES: List<ReaderZoomChoice> = listOf(
    ReaderZoomChoice(
        mode = ReaderZoomMode.WHOLE_PAGE,
        label = "整页",
        hint = "完整的一页都在当前屏幕里，适合先看整体。",
    ),
    ReaderZoomChoice(
        mode = ReaderZoomMode.FIT_WIDTH,
        label = "按宽",
        hint = "谱面按屏幕宽度放大，可左右滑动查看。",
    ),
    ReaderZoomChoice(
        mode = ReaderZoomMode.ACTUAL,
        label = "100%",
        hint = "按原尺寸显示，还能用下面的加减号调整。",
    ),
)

/**
 * 当前缩放模式的说明；手动加减后的 CUSTOM 也要告诉用户怎么回去。
 * 半页翻页时会临时按整页适配并禁用缩放，这里也要说明关闭半页后回到哪一档。
 */
internal fun readerZoomModeHint(
    mode: ReaderZoomMode,
    halfPageTurns: Boolean = false,
): String {
    if (halfPageTurns) {
        val name = READER_ZOOM_CHOICES.firstOrNull { it.mode == mode }?.label ?: "手动缩放"
        return "半页翻页时按整页适配，缩放暂不可用；关闭后仍会回到「$name」。"
    }
    return READER_ZOOM_CHOICES.firstOrNull { it.mode == mode }?.hint
        ?: "已用加减号手动缩放；可以选回上面三种模式，或继续微调。"
}

/** 当前项在按钮文字里也写明「已选」，不只依赖底色。 */
internal fun readerZoomChoiceLabel(choice: ReaderZoomChoice, active: Boolean): String =
    if (active) "${choice.label}　已选" else choice.label

internal fun readerClampZoom(zoom: Float): Float =
    zoom.coerceIn(READER_MIN_ZOOM, READER_MAX_ZOOM)

internal fun readerResolveZoom(
    mode: ReaderZoomMode,
    customZoom: Float,
    wholePageZoom: Float,
    actualSizeZoom: Float,
): Float = when (mode) {
    ReaderZoomMode.FIT_WIDTH -> 1f
    ReaderZoomMode.WHOLE_PAGE -> wholePageZoom
    ReaderZoomMode.ACTUAL -> actualSizeZoom
    ReaderZoomMode.CUSTOM -> readerClampZoom(customZoom)
}

/**
 * 产品化 R6：控件栏出现会占掉页槽高度；默认「按宽」在控件可见期间自动退到「整页」，
 * 避免一页四行的谱面被底栏切掉。控件收起或用户自己选了别的缩放模式时保持原值。
 */
internal fun readerChromeFitZoom(
    zoom: Float,
    wholePageZoom: Float,
    mode: ReaderZoomMode,
    chromeVisible: Boolean,
): Float {
    if (!chromeVisible || mode != ReaderZoomMode.FIT_WIDTH) return zoom
    return minOf(zoom, wholePageZoom)
}

internal fun readerWholePageZoom(
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    pageWidth: Double,
    pageHeight: Double,
    visiblePages: Int = 1,
): Float {
    if (viewportWidthPx <= 0f || viewportHeightPx <= 0f ||
        pageWidth <= 0.0 || pageHeight <= 0.0 || visiblePages < 1
    ) return 1f
    val fitWidthScale = viewportWidthPx / visiblePages / pageWidth.toFloat()
    val fitHeightScale = viewportHeightPx / pageHeight.toFloat()
    if (fitWidthScale <= 0f) return 1f
    // 按宽已经能放下整页时，整页就是按宽（1.0），不再继续放大。
    return readerClampZoom(minOf(1f, fitHeightScale / fitWidthScale))
}

internal fun readerActualSizeZoom(
    viewportWidthPx: Float,
    pageWidth: Double,
    visiblePages: Int = 1,
): Float {
    if (viewportWidthPx <= 0f || pageWidth <= 0.0 || visiblePages < 1) return 1f
    val fitWidthScale = viewportWidthPx / visiblePages / pageWidth.toFloat()
    if (fitWidthScale <= 0f) return 1f
    return readerClampZoom(1f / fitWidthScale)
}

internal fun readerDisplayPercent(
    zoom: Float,
    viewportWidthPx: Float,
    pageWidth: Double,
    visiblePages: Int = 1,
): Int {
    if (viewportWidthPx <= 0f || pageWidth <= 0.0 || visiblePages < 1) {
        return (readerClampZoom(zoom) * 100f).roundToInt()
    }
    val scale = zoom * viewportWidthPx / visiblePages / pageWidth.toFloat()
    return (scale * 100f).roundToInt()
}
