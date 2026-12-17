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
