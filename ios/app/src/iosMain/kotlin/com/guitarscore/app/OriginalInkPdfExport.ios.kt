@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import com.guitarscore.app.annotation.OriginalInkStroke
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGContextSetLineCap
import platform.CoreGraphics.CGContextSetLineJoin
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextSetRGBStrokeColor
import platform.CoreGraphics.CGContextConcatCTM
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGPDFPageGetDrawingTransform
import platform.CoreGraphics.kCGPDFMediaBox
import platform.CoreGraphics.CGContextBeginPath
import platform.CoreGraphics.CGContextFillEllipseInRect
import platform.CoreGraphics.CGContextMoveToPoint
import platform.CoreGraphics.CGContextAddLineToPoint
import platform.CoreGraphics.CGContextStrokePath
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImage
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.drawInRect
import platform.posix.memcpy
import kotlin.math.max
import kotlin.math.min

private fun inkPdfNsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

private fun inkPdfBytesFromNsData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

/**
 * R89：在 iOS 上用 PDFKit 读取每页，再用 Core Graphics 把页面与手写墨迹重画进
 * 一份新的 PDF 副本。
 *
 * - 页面按 MediaBox 原尺寸输出；带 /Rotate 的页按当前看似方向输出（宽高随之互换），
 *   然后通过 `CGPDFPageGetDrawingTransform` 画入。和查看器的 thumbnail(MediaBox) 使用同
 *   一套页面几何，因此归一化墨点不需要再猜页边距。
 * - UIGraphicsPDFRenderer 的上下文是 UIKit 的左上原点；页面绘制前临时翻回 PDF 的
 *   左下原点，页面画完仍留在这一坐标系里画墨迹（y 等于
 *   `(1 - 归一化 y) * 输出高`，与普通 PDF 编辑器一致），最后恢复上下文。
 * - 先让 PDFKit 完整解码并校验所有墨迹页，任何一步失败都返回 null，不写半份文件。
 *   原文件字节完全不被修改；导出由调用者拿返回的副本进系统保存面板。
 * - 图片原谱（无 PDF 文件头/扩展名）另走单页路径：UIImage 解 EXIF、长边最多 2048，
 *   原图铺白底一页，再用同一套归一化墨迹画上去。
 */
actual fun bakeOriginalInkIntoPdf(
    name: String,
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray? =
    if (isOriginalPdfBytes(name, bytes)) bakeOriginalPdfWithInk(bytes, strokes)
    else bakeImageOriginalWithInk(bytes, strokes)

/** R89：PDF 原谱逐页重画并叠墨迹（支持 /Rotate）。 */
private fun bakeOriginalPdfWithInk(
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray? {
    if (bytes.isEmpty()) return null
    val sourceData = inkPdfNsDataFromBytes(bytes) ?: return null
    val source = PDFDocument(data = sourceData) ?: return null
    val pages = source.pageCount.toInt()
    val usable = originalInkStrokesForPdfExport(strokes, pages) ?: return null
    val byPage = usable.groupBy { it.pageIndex }

    var failed = false
    val renderer = UIGraphicsPDFRenderer(bounds = CGRectMake(0.0, 0.0, 1.0, 1.0))
    val rendered = renderer.PDFDataWithActions { context ->
        if (context == null) {
            failed = true
            return@PDFDataWithActions
        }
        for (index in 0 until pages) {
            if (failed) break
            autoreleasepool {
                val page = source.pageAtIndex(index.toULong())
                if (page == null) {
                    failed = true
                    return@autoreleasepool
                }
                val media = page.boundsForBox(kPDFDisplayBoxMediaBox)
                val (sourceWidth, sourceHeight) = media.useContents { size.width to size.height }
                val rotated = ((page.rotation.toInt() % 360) + 360) % 360
                val swap = rotated == 90 || rotated == 270
                // 显示出来的页面宽高（与查看器页面比例一致）；单位是 PDF pt。
                val width = if (swap) sourceHeight else sourceWidth
                val height = if (swap) sourceWidth else sourceHeight
                if (!width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) {
                    failed = true
                    return@autoreleasepool
                }
                val cg = context.CGContext
                if (cg == null) {
                    failed = true
                    return@autoreleasepool
                }
                val pdfPage = page.pageRef
                if (pdfPage == null) {
                    failed = true
                    return@autoreleasepool
                }
                context.beginPageWithBounds(
                    CGRectMake(0.0, 0.0, width, height),
                    pageInfo = emptyMap<Any?, Any?>(),
                )
                CGContextSaveGState(cg)
                // 把 UIKit 的左上原点暂时转回 PDF 的左下原点。
                CGContextTranslateCTM(cg, 0.0, height)
                CGContextScaleCTM(cg, 1.0, -1.0)
                // 页面的 /Rotate 由这个变换按 MediaBox 一并处理；rotate 参数保持 0。
                val drawing = CGPDFPageGetDrawingTransform(
                    page = pdfPage,
                    box = kCGPDFMediaBox,
                    rect = CGRectMake(0.0, 0.0, width, height),
                    rotate = 0,
                    preserveAspectRatio = true,
                )
                CGContextSaveGState(cg)
                CGContextConcatCTM(cg, drawing)
                CGContextDrawPDFPage(cg, pdfPage)
                CGContextRestoreGState(cg)
                // 仍在 PDF 左下原点坐标里画，y 由归一化（左上原点）翻转。
                drawOriginalInkOnPdfPage(
                    cg = cg,
                    strokes = byPage[index].orEmpty(),
                    width = width,
                    height = height,
                )
                CGContextRestoreGState(cg)
            }
        }
    }
    if (failed) return null
    return inkPdfBytesFromNsData(rendered)
}

/**
 * R90：把图片原谱转成一页 PDF，并在白底上画同一页的归一化墨迹。
 *
 * 原图先由 UIImage 应用 EXIF 方向；`originalInkImagePdfPageSize` 把长边限制在 2048
 * 并保持比例。先在 UIKit 的左上原点把归一图铺满白底页面，再翻成 PDF 的左下原点，
 * 复用 R89 的墨迹 helper（它负责把归一化 y 翻成 1−y）：颜色/笔宽与 PDF 原谱路径一致。
 */
private fun bakeImageOriginalWithInk(
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray? {
    if (bytes.isEmpty()) return null
    val sourceData = inkPdfNsDataFromBytes(bytes) ?: return null
    val sourceImage = UIImage(data = sourceData) ?: return null
    val usable = originalInkStrokesForPdfExport(strokes, 1) ?: return null
    val (sourceWidth, sourceHeight) = sourceImage.size.useContents { width to height }
    val (pageWidth, pageHeight) =
        originalInkImagePdfPageSize(sourceWidth, sourceHeight) ?: return null
    val width = pageWidth.toDouble()
    val height = pageHeight.toDouble()
    val normalized = runCatching {
        val format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = false
        val imageRenderer = UIGraphicsImageRenderer(
            size = CGSizeMake(width, height),
            format = format,
        )
        imageRenderer.imageWithActions { _ ->
            sourceImage.drawInRect(CGRectMake(0.0, 0.0, width, height))
        }
    }.getOrNull() ?: return null

    var failed = false
    val renderer = UIGraphicsPDFRenderer(bounds = CGRectMake(0.0, 0.0, 1.0, 1.0))
    val rendered = renderer.PDFDataWithActions { context ->
        if (context == null) {
            failed = true
            return@PDFDataWithActions
        }
        val cg = context.CGContext
        if (cg == null) {
            failed = true
            return@PDFDataWithActions
        }
        context.beginPageWithBounds(
            CGRectMake(0.0, 0.0, width, height),
            pageInfo = emptyMap<Any?, Any?>(),
        )
        CGContextSaveGState(cg)
        CGContextSetRGBFillColor(cg, 1.0, 1.0, 1.0, 1.0)
        CGContextFillRect(cg, CGRectMake(0.0, 0.0, width, height))
        CGContextSaveGState(cg)
        normalized.drawInRect(CGRectMake(0.0, 0.0, width, height))
        CGContextRestoreGState(cg)
        // 图片在 UIKit 的左上原点上；墨迹 helper 沿用「原点左下、y 向上」的 PDF 约定。
        CGContextTranslateCTM(cg, 0.0, height)
        CGContextScaleCTM(cg, 1.0, -1.0)
        drawOriginalInkOnPdfPage(
            cg = cg,
            strokes = usable,
            width = width,
            height = height,
        )
        CGContextRestoreGState(cg)
    }
    if (failed) return null
    return inkPdfBytesFromNsData(rendered)
}

/**
 * 在一张已经定位好坐标的 PDF 页面上下文里画该页笔迹：原点左下、y 向上。
 * 单点用实心圆，其余用圆头圆角折线；颜色取用户原始墨色。
 */
private fun drawOriginalInkOnPdfPage(
    cg: CGContextRef?,
    strokes: List<OriginalInkStroke>,
    width: Double,
    height: Double,
) {
    if (cg == null || strokes.isEmpty()) return
    CGContextSetLineCap(cg, CGLineCap.kCGLineCapRound)
    CGContextSetLineJoin(cg, CGLineJoin.kCGLineJoinRound)
    for (stroke in strokes) {
        if (stroke.points.isEmpty()) continue
        val rgba = originalInkRgba(stroke.colorArgb)
        val lineWidth = max(1.0, stroke.widthFraction * min(width, height))
        CGContextSetLineWidth(cg, lineWidth)
        CGContextSetRGBStrokeColor(cg, rgba.red, rgba.green, rgba.blue, rgba.alpha)
        CGContextSetRGBFillColor(cg, rgba.red, rgba.green, rgba.blue, rgba.alpha)
        if (stroke.points.size == 1) {
            val p = stroke.points[0]
            val cx = p.x * width
            val cy = (1.0 - p.y) * height
            val r = lineWidth / 2.0
            CGContextFillEllipseInRect(
                cg,
                CGRectMake(cx - r, cy - r, lineWidth, lineWidth),
            )
            continue
        }
        CGContextBeginPath(cg)
        for ((i, p) in stroke.points.withIndex()) {
            val x = p.x * width
            val y = (1.0 - p.y) * height
            if (i == 0) {
                CGContextMoveToPoint(cg, x, y)
            } else {
                CGContextAddLineToPoint(cg, x, y)
            }
        }
        CGContextStrokePath(cg)
    }
}
