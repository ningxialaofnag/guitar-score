@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextRotateCTM
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.drawInRect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * 相机/相册照片的裁剪与转 PDF（iOS）。方向由 UIImage 处理（相机照片常带 EXIF 旋转），
 * 像素读取用 CoreGraphics 位图上下文，PDF 用 UIGraphicsPDFRenderer 按页序写 A4。
 * 所有 Draw/Image 操作都在 UIGraphicsImageRenderer / PDFRenderer 上进行，可在后台线程调用。
 */
private fun preparedScanImage(jpegBytes: ByteArray, quarterTurns: Int): UIImage? {
    if (jpegBytes.isEmpty()) return null
    return runCatching {
        val data = nsDataFromBytes(jpegBytes) ?: return null
        val photo = rotateScanUIImage(UIImage(data = data), quarterTurns) ?: return null
        val (width, height) = photo.size.useContents { width to height }
        if (width <= 0.0 || height <= 0.0) return null

        // 分析用小图：长边 ≤1024，避免在 1200 万像素照片上逐像素找纸边。
        val analysisScale = min(1.0, 1024.0 / max(width, height))
        val analysisWidth = max(1, (width * analysisScale).roundToInt())
        val analysisHeight = max(1, (height * analysisScale).roundToInt())
        val analysisImage = renderUIImage(
            photo,
            analysisWidth.toDouble(),
            analysisHeight.toDouble(),
        )
        val luminance = luminanceOf(analysisImage, analysisWidth, analysisHeight)
        val bounds = luminance?.let { scanPaperCropBounds(analysisWidth, analysisHeight, it) }

        if (bounds == null) {
            photo
        } else {
            // 先按原像素尺寸渲染成方向正确、刻度 1 的图，再按像素框裁。
            val fullPixels = renderUIImage(
                photo,
                width.roundToInt().toDouble(),
                height.roundToInt().toDouble(),
            )
            val mapped = scaleScanCropBounds(
                bounds,
                analysisWidth,
                analysisHeight,
                width.roundToInt(),
                height.roundToInt(),
            )
            val source = fullPixels.CGImage
            val cropped = source?.let {
                CGImageCreateWithImageInRect(
                    it,
                    CGRectMake(
                        mapped.x.toDouble(),
                        mapped.y.toDouble(),
                        mapped.width.toDouble(),
                        mapped.height.toDouble(),
                    ),
                )
            }
            if (cropped == null) {
                fullPixels
            } else {
                UIImage(
                    cGImage = cropped,
                    scale = 1.0,
                    orientation = UIImageOrientation.UIImageOrientationUp,
                )
            }
        }
    }.getOrNull()
}

/**
 * R84：把一张照片先按 EXIF 转正，再按要求顺时针转 90° 的整数倍。
 *
 * `UIImage.drawInRect` 处理 EXIF；UIGraphicsImageRenderer 的坐标原点是左上角
 * （y 向下），所以正角度的 CTM 旋转在屏幕上是顺时针。返回的图像方向为 up，
 * 后面共用同一份自动裁边（转正后再找纸边）与 PDF 绘制。
 */
private fun rotateScanUIImage(image: UIImage, quarterTurns: Int): UIImage? {
    val turns = normalizedScanQuarterTurns(quarterTurns)
    if (turns == 0) return image
    return runCatching {
        val (width, height) = image.size.useContents { width to height }
        if (width <= 0.0 || height <= 0.0) return null
        val normalized = renderUIImage(image, width, height)
        val swap = turns % 2 == 1
        val outWidth = if (swap) height else width
        val outHeight = if (swap) width else height
        val format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        val renderer = UIGraphicsImageRenderer(
            size = CGSizeMake(outWidth, outHeight),
            format = format,
        )
        renderer.imageWithActions { context ->
            val cg = context?.CGContext ?: return@imageWithActions
            CGContextSaveGState(cg)
            when (turns) {
                1 -> {
                    CGContextTranslateCTM(cg, outWidth, 0.0)
                    CGContextRotateCTM(cg, PI / 2.0)
                }
                2 -> {
                    CGContextTranslateCTM(cg, outWidth, outHeight)
                    CGContextRotateCTM(cg, PI)
                }
                else -> {
                    CGContextTranslateCTM(cg, 0.0, outHeight)
                    CGContextRotateCTM(cg, -PI / 2.0)
                }
            }
            normalized.drawInRect(CGRectMake(0.0, 0.0, width, height))
            CGContextRestoreGState(cg)
        }
    }.getOrNull()
}

/**
 * 每一张照片各占 A4 一页，按入参顺序排列；图像等比适配并居中，四周留 24pt 白边
 * （PDF 可打印、可缩略图预览）。逐页解码和释放图像，不把整本多页谱的全尺寸位图
 * 同时留在内存里；任何一页读不出来都拒绝整份输出，避免保存半本谱。
 */
actual fun scanPhotosToPdf(jpegPages: List<ByteArray>): ByteArray? {
    return scanPhotosToPdfRotated(jpegPages, List(jpegPages.size) { 0 })
}

actual fun scanPhotosToPdfRotated(
    jpegPages: List<ByteArray>,
    quarterTurns: List<Int>,
): ByteArray? {
    if (jpegPages.isEmpty() || jpegPages.any { it.isEmpty() }) return null
    if (quarterTurns.size != jpegPages.size) return null
    val pageWidth = 595.0
    val pageHeight = 842.0
    val margin = 24.0
    return runCatching {
        var failed = false
        val renderer = UIGraphicsPDFRenderer(bounds = CGRectMake(0.0, 0.0, pageWidth, pageHeight))
        val pdf = renderer.PDFDataWithActions { context ->
            for ((pageIndex, jpegBytes) in jpegPages.withIndex()) {
                if (failed) break
                autoreleasepool {
                    val target = preparedScanImage(jpegBytes, quarterTurns[pageIndex])
                    if (target == null) {
                        failed = true
                        return@autoreleasepool
                    }
                    val (imageWidth, imageHeight) = target.size.useContents { width to height }
                    val fit = min(
                        (pageWidth - margin * 2) / imageWidth,
                        (pageHeight - margin * 2) / imageHeight,
                    )
                    val drawWidth = imageWidth * fit
                    val drawHeight = imageHeight * fit
                    val drawRect = CGRectMake(
                        (pageWidth - drawWidth) / 2.0,
                        (pageHeight - drawHeight) / 2.0,
                        drawWidth,
                        drawHeight,
                    )
                    context?.beginPage()
                    target.drawInRect(drawRect)
                }
            }
        }
        if (failed) null else nsDataToBytes(pdf)
    }.getOrNull()
}

/** 用 UIGraphicsImageRenderer 把 UIImage 按给定像素画到 scale=1 的输出上（应用 EXIF 方向）。 */
private fun renderUIImage(image: UIImage, width: Double, height: Double): UIImage {
    val format = UIGraphicsImageRendererFormat()
    format.scale = 1.0
    format.opaque = true
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(width, height), format = format)
    return renderer.imageWithActions { _ ->
        image.drawInRect(CGRectMake(0.0, 0.0, width, height))
    }
}

/** 读取 CGImage 的亮度：先画进 RGBA 位图上下文再按 299/587/114 折算。 */
private fun luminanceOf(image: UIImage, width: Int, height: Int): ByteArray? {
    val cgImage = image.CGImage ?: return null
    val bytes = ByteArray(width * height * 4)
    val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
    val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
    val drawn = bytes.usePinned { pinned ->
        // 缓冲区在 usePinned 内有效；上下文绘制必须在同一块内完成，不能在 pin 外使用指针。
        val context = CGBitmapContextCreate(
            pinned.addressOf(0),
            width.toULong(),
            height.toULong(),
            8u,
            (width * 4).toULong(),
            colorSpace,
            bitmapInfo,
        ) ?: return@usePinned false
        try {
            CGContextDrawImage(
                context,
                CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()),
                cgImage,
            )
            true
        } finally {
            CGContextRelease(context)
        }
    }
    if (!drawn) return null
    val luminance = ByteArray(width * height)
    for (i in 0 until width * height) {
        val offset = i * 4
        val r = bytes[offset].toInt() and 0xFF
        val g = bytes[offset + 1].toInt() and 0xFF
        val b = bytes[offset + 2].toInt() and 0xFF
        luminance[i] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
    }
    return luminance
}

private fun nsDataToBytes(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val out = ByteArray(length)
    out.usePinned { pinned ->
        platform.posix.memcpy(pinned.addressOf(0), data.bytes, length.toULong())
    }
    return out
}

private fun nsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong())
    }
}
