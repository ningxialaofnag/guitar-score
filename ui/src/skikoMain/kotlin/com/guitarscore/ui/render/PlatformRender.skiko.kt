package com.guitarscore.ui.render

import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 桌面 + iOS 的 Compose 底座都是 Skia：复用既有的 [DrawScopeRenderTarget] 与
 * [SkiaMusicFont]。注入了非 Skia 字体（测试/降级）时文本按随包字体画，
 * 几何与度量仍以传入的 [font] 为准。
 */
actual class ComposeRenderTarget actual constructor(
    scope: DrawScope,
    font: MusicFont,
) : RenderTarget {
    private val delegate = DrawScopeRenderTarget(
        scope,
        font as? SkiaMusicFont ?: SkiaMusicFont.loadBundled(),
    )

    override fun line(x0: Double, y0: Double, x1: Double, y1: Double, width: Double, color: Int) =
        delegate.line(x0, y0, x1, y1, width, color)

    override fun fillRect(x: Double, y: Double, width: Double, height: Double, color: Int) =
        delegate.fillRect(x, y, width, height, color)

    override fun oval(cx: Double, cy: Double, radiusX: Double, radiusY: Double, color: Int) =
        delegate.oval(cx, cy, radiusX, radiusY, color)

    override fun strokeCircle(cx: Double, cy: Double, radius: Double, strokeWidth: Double, color: Int) =
        delegate.strokeCircle(cx, cy, radius, strokeWidth, color)

    override fun text(text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int) =
        delegate.text(text, x, baselineY, em, face, color)
}

actual fun createPlatformMusicFont(bytes: ByteArray?): MusicFont = SkiaMusicFont.fromBytes(bytes)
