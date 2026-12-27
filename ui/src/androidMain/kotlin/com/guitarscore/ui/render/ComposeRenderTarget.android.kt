package com.guitarscore.ui.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

/** Android 的 Compose 绘制后端：基础图元走 Compose，字形文本落到框架 Canvas。 */
actual class ComposeRenderTarget actual constructor(
    private val scope: DrawScope,
    font: MusicFont,
) : RenderTarget {
    private val androidFont = font as? AndroidMusicFont ?: AndroidMusicFont.fallback()

    override fun line(x0: Double, y0: Double, x1: Double, y1: Double, width: Double, color: Int) {
        scope.drawLine(
            color = Color(color),
            start = Offset(x0.toFloat(), y0.toFloat()),
            end = Offset(x1.toFloat(), y1.toFloat()),
            strokeWidth = width.toFloat(),
        )
    }

    override fun fillRect(x: Double, y: Double, width: Double, height: Double, color: Int) {
        if (width <= 0.0 || height <= 0.0) return
        scope.drawRect(
            color = Color(color),
            topLeft = Offset(x.toFloat(), y.toFloat()),
            size = Size(width.toFloat(), height.toFloat()),
        )
    }

    override fun oval(cx: Double, cy: Double, radiusX: Double, radiusY: Double, color: Int) {
        if (radiusX <= 0.0 || radiusY <= 0.0) return
        scope.drawOval(
            color = Color(color),
            topLeft = Offset((cx - radiusX).toFloat(), (cy - radiusY).toFloat()),
            size = Size((2 * radiusX).toFloat(), (2 * radiusY).toFloat()),
        )
    }

    override fun strokeCircle(cx: Double, cy: Double, radius: Double, strokeWidth: Double, color: Int) {
        if (radius <= 0.0) return
        scope.drawCircle(
            color = Color(color),
            radius = radius.toFloat(),
            center = Offset(cx.toFloat(), cy.toFloat()),
            style = Stroke(width = strokeWidth.toFloat()),
        )
    }

    override fun text(text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int) {
        if (text.isEmpty() || em <= 0.0) return
        scope.drawIntoCanvas { canvas ->
            androidFont.drawText(canvas.nativeCanvas, text, x, baselineY, em, face, color)
        }
    }
}

actual fun createPlatformMusicFont(bytes: ByteArray?): MusicFont = AndroidMusicFont.fromBytes(bytes)
