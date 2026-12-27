package com.guitarscore.app

import androidx.compose.ui.graphics.ImageBitmap

/**
 * 原乐谱查看器用的页面位图：只含显示位图与尺寸，不带识别链需要的 RGB 像素副本。
 * 识别页仍走 `decodeRecognitionPage`（2400 px 宽栅格），这里的渲染只服务浏览。
 */
class DisplayPageImage(
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
)

/**
 * 原乐谱浏览渲染（整改 E 的浏览不变量）：
 * - PDF：按 [targetWidthPx] 从矢量源重新栅格，不使用识别链的 2400 px 固定图；
 * - 图片：按原像素解码（Android 只做整数倍降采样，放大后按更高目标重取）。
 *
 * 只读原文件字节，不改原文件、不产生识别结果。页码越界抛 [IllegalArgumentException]。
 */
expect fun renderOriginalPageForDisplay(
    bytes: ByteArray,
    name: String,
    pageIndex: Int,
    targetWidthPx: Int,
): DisplayPageImage

/** 重栅格目标宽度档位：按整档取，缩小不重画、放大到足够清晰才重画。 */
internal val ORIGINAL_DISPLAY_RENDER_WIDTHS: IntArray =
    intArrayOf(768, 1024, 1536, 2048, 2560, 3072)

internal const val ORIGINAL_DISPLAY_MIN_RENDER_WIDTH: Int = 768

/** 上限受移动端位图内存约束（A4 约 3072×4345×4 ≈ 53 MB）；再放大是位图插值。 */
internal const val ORIGINAL_DISPLAY_MAX_RENDER_WIDTH: Int = 3072

/** 原谱页渲染失败时的用户面说明：不暴露异常类名，并给出可执行的两步。 */
internal const val ORIGINAL_PAGE_RENDER_FAILURE_TITLE = "原谱页面无法显示"
internal const val ORIGINAL_PAGE_RENDER_FAILURE_BODY =
    "原谱文件可能已损坏，这一页暂时无法显示。可以先点「重试」；仍不行就返回曲库，重新导入一份完好的原谱。"

/**
 * 由「视口宽（px）× 缩放」算重栅格目标宽：留 25% 余量后向上取档。
 * 目标宽只用于渲染精度，不改变页面在屏幕上的显示尺寸（显示尺寸仍按适配比例 × 缩放）。
 */
internal fun originalPageRenderWidth(viewportWidthPx: Float, zoom: Float): Int {
    val viewport = if (viewportWidthPx.isFinite() && viewportWidthPx > 0f) viewportWidthPx else 1f
    val safeZoom = originalZoomClamp(zoom)
    val needed = viewport * safeZoom * 1.25f
    return ORIGINAL_DISPLAY_RENDER_WIDTHS.firstOrNull { it >= needed }
        ?: ORIGINAL_DISPLAY_MAX_RENDER_WIDTH
}

/**
 * 当前已有位图（[renderedWidth]，单位 px，null 表示还没渲染）是否不足以覆盖 [targetWidth]。
 * 只在需要更清晰时重画：缩小/同档沿用已有位图，不丢已渲染内容。
 */
internal fun originalPageNeedsRerender(renderedWidth: Int?, targetWidth: Int): Boolean =
    renderedWidth == null || renderedWidth < targetWidth
