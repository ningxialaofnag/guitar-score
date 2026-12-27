package com.guitarscore.app

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * R81：指法谱读谱页的缩放锚点几何。
 *
 * 原来的双指缩放只改倍率，加法/减法也只改倍率：100% 的整页在屏幕中央双指张开后，
 * 画面上只剩页面左上角；放大后点中间也按放大后的「内容宽度」落下 1/3 区，常常
 * 直接翻到上一页而唤不出工具。这里把页面在视口里的几何与锚点计算单独提出，
 * 让双指缩放、＋/－ 与手势区可以共用同一套口径并单测。
 */
internal data class ReaderPageZoomGeometry(
    val widthPx: Float,
    val heightPx: Float,
    val insetX: Float,
    val insetY: Float,
)

/**
 * 页面宽度 = 视口宽 × zoom；高度跟随版式的宽高比。整页以下横向居中，短于视口时
 * 纵向居中；这两项必须与 [PagePane] 的 `padding(start=insetX, top=insetY)` 一致，
 * 否则算出来的滚动量会差一截空白。
 */
internal fun readerPageZoomGeometry(
    viewportWidth: Float,
    viewportHeight: Float,
    pageAspect: Float,
    zoom: Float,
): ReaderPageZoomGeometry {
    if (!viewportWidth.isFinite() || !viewportHeight.isFinite() ||
        viewportWidth <= 0f || viewportHeight <= 0f ||
        !pageAspect.isFinite() || pageAspect <= 0f
    ) {
        return ReaderPageZoomGeometry(viewportWidth.coerceAtLeast(0f), viewportHeight.coerceAtLeast(0f), 0f, 0f)
    }
    val safeZoom = readerClampZoom(zoom)
    val width = viewportWidth * safeZoom
    val height = width / pageAspect
    return ReaderPageZoomGeometry(
        widthPx = width,
        heightPx = height,
        insetX = if (safeZoom < 1f) (viewportWidth - width) / 2f else 0f,
        insetY = if (height < viewportHeight) (viewportHeight - height) / 2f else 0f,
    )
}

/**
 * 双指缩放的锚点：起手落在两指之间的页面点，经缩放与两指移动后仍回到当前两指
 * 之间。返回的滚动位置会按新倍率的可滚动范围夹住。这一公式与 R71 原谱查看器
 * 相同，但指法谱的「页面」由版式宽高比与 zoom 决定，不使用图片像素。
 */
internal fun readerPageZoomAnchor(
    viewportWidth: Float,
    viewportHeight: Float,
    pageAspect: Float,
    startZoom: Float,
    startScrollX: Int,
    startScrollY: Int,
    startAnchorX: Float,
    startAnchorY: Float,
    currentAnchorX: Float,
    currentAnchorY: Float,
    newZoom: Float,
): ReaderPageScroll {
    val safeStartZoom = readerClampZoom(startZoom)
    val safeNewZoom = readerClampZoom(newZoom)
    if (!viewportWidth.isFinite() || !viewportHeight.isFinite() ||
        viewportWidth <= 0f || viewportHeight <= 0f ||
        !pageAspect.isFinite() || pageAspect <= 0f
    ) {
        return ReaderPageScroll(startScrollX.coerceAtLeast(0), startScrollY.coerceAtLeast(0))
    }
    val start = readerPageZoomGeometry(viewportWidth, viewportHeight, pageAspect, safeStartZoom)
    val now = readerPageZoomGeometry(viewportWidth, viewportHeight, pageAspect, safeNewZoom)
    val ratio = safeNewZoom / safeStartZoom
    val rawX = now.insetX +
        (startScrollX + startAnchorX - start.insetX) * ratio - currentAnchorX
    val rawY = now.insetY +
        (startScrollY + startAnchorY - start.insetY) * ratio - currentAnchorY
    val maxX = (now.widthPx - viewportWidth).roundToInt().coerceAtLeast(0)
    val maxY = (now.heightPx - viewportHeight).roundToInt().coerceAtLeast(0)
    return ReaderPageScroll(
        x = rawX.roundToInt().coerceIn(0, maxX),
        y = rawY.roundToInt().coerceIn(0, maxY),
    )
}

/**
 * 显示选项里的＋/－没有手指位置：把视口正中心的那段谱留在中心，原谱 R73 的
 * 「加减号不跳回左上」在指法谱上同样成立。
 */
internal fun readerPageCenterZoomAnchor(
    viewportWidth: Float,
    viewportHeight: Float,
    pageAspect: Float,
    startZoom: Float,
    startScrollX: Int,
    startScrollY: Int,
    newZoom: Float,
): ReaderPageScroll = readerPageZoomAnchor(
    viewportWidth = viewportWidth,
    viewportHeight = viewportHeight,
    pageAspect = pageAspect,
    startZoom = startZoom,
    startScrollX = startScrollX,
    startScrollY = startScrollY,
    startAnchorX = viewportWidth / 2f,
    startAnchorY = viewportHeight / 2f,
    currentAnchorX = viewportWidth / 2f,
    currentAnchorY = viewportHeight / 2f,
    newZoom = newZoom,
)

/** 放大后的页内点按按「屏幕上的位置」分 1/3，而不是按被放大的整张内容宽度。 */
internal fun readerScreenTapZone(contentX: Float, scrollX: Int, viewportWidth: Float): ReaderTapZone =
    readerTapZone(contentX - scrollX, viewportWidth)

/** 一次 ＋/－/双指缩放要落到的滚动位置；zoom 用于等新布局的最大滚动量就绪后再滚。 */
internal data class ReaderPendingZoomScroll(val zoom: Float, val scroll: ReaderPageScroll)

/**
 * 显示选项的＋/－由外层发请求，当前页在拿到自己的视口与 ScrollState 后计算中心锚点，
 * 再把真正的新倍率交回外层保存。serial 只用来区分两次「按了同一档」。
 */
internal data class ReaderViewportCenterZoomRequest(val serial: Long, val targetZoom: Float)

internal fun readerZoomChangedEnough(a: Float, b: Float): Boolean = abs(a - b) > 0.0001f
