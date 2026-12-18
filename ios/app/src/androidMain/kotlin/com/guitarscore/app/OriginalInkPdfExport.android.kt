package com.guitarscore.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.asAndroidBitmap
import com.guitarscore.app.annotation.OriginalInkStroke
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * R89：安卓侧用 PDFBox 在原页面的内容流末尾追加手写折线，再把文档写回字节。
 *
 * `/Rotate` 是页面属性，查看器会按它把页面顺时针转过来显示；而追加的内容流仍在
 * PDF 的原始用户空间里。因此把归一化视觉坐标（左上原点）按页面的 0/90/180/270
 * 转向反算成原始坐标（左下原点）再落笔。页面、矢量内容和文字不栅格化；原对象只
 * 在内存副本中修改，返回的字节才交给系统保存面板。
 */
actual fun bakeOriginalInkIntoPdf(
    name: String,
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray? =
    if (isOriginalPdfBytes(name, bytes)) bakeOriginalPdfWithInk(bytes, strokes)
    else bakeImageOriginalWithInk(bytes, name, strokes)

/** R89：PDF 原谱用 PDFBox 在原页内容流末尾追加墨迹（支持 /Rotate）。 */
private fun bakeOriginalPdfWithInk(
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray? {
    if (bytes.isEmpty()) return null
    return runCatching {
        PDFBoxResourceLoader.init(AndroidHost.context())
        PDDocument.load(bytes).use { document ->
            val pages = document.numberOfPages
            val usable = originalInkStrokesForPdfExport(strokes, pages) ?: return@use null
            val byPage = usable.groupBy { it.pageIndex }
            for ((index, pageStrokes) in byPage) {
                val page = document.getPage(index)
                val box = page.mediaBox
                val width = box.width.toDouble()
                val height = box.height.toDouble()
                if (!width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) {
                    return@use null
                }
                val rotation = ((page.rotation % 360) + 360) % 360
                PDPageContentStream(
                    document,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true,
                ).use { content ->
                    content.saveGraphicsState()
                    // PDFLineStyle.ROUND / JOIN_ROUND 数值都是 1；写明静态值避免版本间常量名。
                    content.setLineCapStyle(1)
                    content.setLineJoinStyle(1)
                    for (stroke in pageStrokes) {
                        if (stroke.points.isEmpty()) continue
                        val rgba = originalInkRgba(stroke.colorArgb)
                        val r = rgba.red.toFloat()
                        val g = rgba.green.toFloat()
                        val b = rgba.blue.toFloat()
                        val a = rgba.alpha.toFloat()
                        content.setStrokingColor(r, g, b, a)
                        content.setNonStrokingColor(r, g, b, a)
                        val lineWidth = max(1.0, stroke.widthFraction * min(width, height)).toFloat()
                        content.setLineWidth(lineWidth)
                        if (stroke.points.size == 1) {
                            val p = stroke.points[0]
                            val (x, y) = originalInkPdfPoint(
                                p.x, p.y, width, height, box.lowerLeftX.toDouble(),
                                box.lowerLeftY.toDouble(), rotation,
                            )
                            // 一个极短的圆头线段等价于一个圆点，避免零长度路径的渲染差异。
                            content.moveTo(x, y)
                            content.lineTo(x + 0.01f, y)
                            content.stroke()
                            continue
                        }
                        for ((pointIndex, p) in stroke.points.withIndex()) {
                            val (x, y) = originalInkPdfPoint(
                                p.x, p.y, width, height, box.lowerLeftX.toDouble(),
                                box.lowerLeftY.toDouble(), rotation,
                            )
                            if (pointIndex == 0) content.moveTo(x, y) else content.lineTo(x, y)
                        }
                        content.stroke()
                    }
                    content.restoreGraphicsState()
                }
            }
            ByteArrayOutputStream().use { out ->
                document.save(out)
                out.toByteArray()
            }
        }
    }.getOrNull()
}

/**
 * R90：把图片原谱作为一页 PDF，并在上面叠同一页的归一化墨迹。
 *
 * 先复用查看器的渲染（EXIF 转正、按原像素解码），再按共享的
 * `originalInkImagePdfPageSize` 把长边收到最多 2048，用 Android PdfDocument 画到
 * 白底页面上。Canvas 与墨迹都是左上原点 / y 向下，因此不用像 PDF 原谱那样做
 * /Rotate 反算；单点画圆、其余画圆头折线，颜色保留原 ARGB。
 */
private fun bakeImageOriginalWithInk(
    bytes: ByteArray,
    name: String,
    strokes: List<OriginalInkStroke>,
): ByteArray? {
    if (bytes.isEmpty()) return null
    val usable = originalInkStrokesForPdfExport(strokes, 1) ?: return null
    val pageImage = runCatching {
        renderOriginalPageForDisplay(bytes, name, 0, ORIGINAL_INK_IMAGE_MAX_SIDE.toInt())
    }.getOrNull() ?: return null
    val renderedBitmap = pageImage.bitmap.asAndroidBitmap()
    val (pageWidth, pageHeight) = originalInkImagePdfPageSize(
        renderedBitmap.width.toDouble(),
        renderedBitmap.height.toDouble(),
    ) ?: return null
    val bitmap = if (renderedBitmap.width == pageWidth && renderedBitmap.height == pageHeight) {
        renderedBitmap
    } else {
        Bitmap.createScaledBitmap(renderedBitmap, pageWidth, pageHeight, true)
    }
    val document = PdfDocument()
    return try {
        val pageInfo = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas
        canvas.save()
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        drawOriginalInkOnImageCanvas(canvas, usable, bitmap.width.toFloat(), bitmap.height.toFloat())
        canvas.restore()
        document.finishPage(page)
        ByteArrayOutputStream().use { out ->
            document.writeTo(out)
            out.toByteArray()
        }
    } catch (_: Throwable) {
        null
    } finally {
        document.close()
    }
}

private fun drawOriginalInkOnImageCanvas(
    canvas: Canvas,
    strokes: List<OriginalInkStroke>,
    width: Float,
    height: Float,
) {
    for (stroke in strokes) {
        if (stroke.points.isEmpty()) continue
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke.colorArgb.toInt()
            strokeWidth = max(1.0, stroke.widthFraction * min(width, height)).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = if (stroke.points.size == 1) Paint.Style.FILL else Paint.Style.STROKE
        }
        if (stroke.points.size == 1) {
            val p = stroke.points[0]
            canvas.drawCircle(
                (p.x * width).toFloat(),
                (p.y * height).toFloat(),
                paint.strokeWidth / 2f,
                paint,
            )
            continue
        }
        val path = Path()
        for ((index, p) in stroke.points.withIndex()) {
            val x = (p.x * width).toFloat()
            val y = (p.y * height).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }
}
