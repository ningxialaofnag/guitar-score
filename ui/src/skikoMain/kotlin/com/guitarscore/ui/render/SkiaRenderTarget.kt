package com.guitarscore.ui.render

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/**
 * [RenderTarget] 的离屏实现：直接画到 `org.jetbrains.skia.Canvas`（栅格 Surface）。
 *
 * 用途：导出 PNG/PDF、生成缩略图、以及预览程序里「不依赖窗口也能出图」的场景。
 *
 * 为什么不是「把 Compose Canvas 包一层」：Compose 的 `ImageBitmap(w,h)` 依赖
 * `PlatformGraphicsRegistry` 在 Compose 运行时初始化之后才可用，纯命令行进程里直接
 * 构造会抛 `No Compose UI graphics implementation is registered`（本卡实测踩到）。
 * 离屏出图本来也不需要 Compose 的图元层，直接用 skia 更稳；两个后端都实现同一个
 * [RenderTarget] 接口，绘制规则与字形度量共用一份，出图与屏幕一致。
 *
 * 调用方负责 Surface 的尺寸、背景色与编码。
 */
class SkiaRenderTarget(
    private val canvas: Canvas,
    private val font: SkiaMusicFont,
) : RenderTarget {

    private val paint = Paint().apply {
        isAntiAlias = true
    }

    override fun line(x0: Double, y0: Double, x1: Double, y1: Double, width: Double, color: Int) {
        paint.apply {
            mode = PaintMode.STROKE
            strokeWidth = width.toFloat()
            this.color = color
        }
        canvas.drawLine(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), paint)
    }

    override fun fillRect(x: Double, y: Double, width: Double, height: Double, color: Int) {
        if (width <= 0.0 || height <= 0.0) return
        paint.apply {
            mode = PaintMode.FILL
            this.color = color
        }
        canvas.drawRect(Rect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat()), paint)
    }

    override fun oval(cx: Double, cy: Double, radiusX: Double, radiusY: Double, color: Int) {
        if (radiusX <= 0.0 || radiusY <= 0.0) return
        paint.apply {
            mode = PaintMode.FILL
            this.color = color
        }
        canvas.drawOval(
            Rect.makeLTRB(
                (cx - radiusX).toFloat(),
                (cy - radiusY).toFloat(),
                (cx + radiusX).toFloat(),
                (cy + radiusY).toFloat(),
            ),
            paint,
        )
    }

    override fun strokeCircle(cx: Double, cy: Double, radius: Double, strokeWidth: Double, color: Int) {
        if (radius <= 0.0) return
        paint.apply {
            mode = PaintMode.STROKE
            this.strokeWidth = strokeWidth.toFloat()
            this.color = color
        }
        canvas.drawCircle(cx.toFloat(), cy.toFloat(), radius.toFloat(), paint)
    }

    override fun text(text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int) {
        if (text.isEmpty() || em <= 0.0) return
        font.drawText(canvas, text, x, baselineY, em, face, color)
    }

    companion object {
        /** 造一个白底栅格画布，返回 (surface, 画布)；调用方负责 `makeImageSnapshot` 出图。 */
        fun rasterSurface(widthPx: Int, heightPx: Int, backgroundColor: Int = 0xFFFFFFFF.toInt()): Pair<Surface, Canvas> {
            val surface = Surface.makeRasterN32Premul(widthPx, heightPx)
            surface.canvas.clear(backgroundColor)
            return surface to surface.canvas
        }
    }
}
