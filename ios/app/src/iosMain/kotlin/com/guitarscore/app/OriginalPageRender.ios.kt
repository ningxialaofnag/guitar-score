@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy

private fun displayNsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

private fun displayBytesFromNsData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun displayIsPdf(name: String, bytes: ByteArray): Boolean =
    name.lowercase().endsWith(".pdf") ||
        (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())

/**
 * PDF 每次按目标宽度用 PDFKit 从页面矢量内容重画；图片由 Skia 按原像素解码
 * （iOS 的 Skia 解码已按 EXIF 转正，见 ExifOrientation.kt 的说明）。
 */
actual fun renderOriginalPageForDisplay(
    bytes: ByteArray,
    name: String,
    pageIndex: Int,
    targetWidthPx: Int,
): DisplayPageImage {
    if (bytes.isEmpty()) throw IllegalArgumentException("文件为空")
    val width = targetWidthPx.coerceIn(ORIGINAL_DISPLAY_MIN_RENDER_WIDTH, ORIGINAL_DISPLAY_MAX_RENDER_WIDTH)
    val image: Image = if (displayIsPdf(name, bytes)) {
        val data = displayNsDataFromBytes(bytes) ?: error("PDF 文件为空")
        val doc = PDFDocument(data = data)
        val count = doc.pageCount.toInt()
        require(pageIndex in 0 until count) { "PDF 页码 $pageIndex 超出范围（共 $count 页）" }
        val page = doc.pageAtIndex(pageIndex.toULong()) ?: error("PDF 第 ${pageIndex + 1} 页无法读取")
        val bounds = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents {
            size.width to size.height
        }
        require(bounds.first > 0.0 && bounds.second > 0.0) { "PDF 页面尺寸无效" }
        val targetHeight = (width.toDouble() * bounds.second / bounds.first).coerceAtLeast(1.0)
        val uiImage = page.thumbnailOfSize(
            CGSizeMake(width.toDouble(), targetHeight),
            kPDFDisplayBoxMediaBox,
        )
        val png = UIImagePNGRepresentation(uiImage) ?: error("PDF 页面栅格化失败")
        val pngBytes = displayBytesFromNsData(png) ?: error("PDF 页面栅格化结果为空")
        Image.makeFromEncoded(pngBytes)
    } else {
        Image.makeFromEncoded(bytes)
    }
    val displayed = image.toComposeImageBitmap()
    return DisplayPageImage(displayed, image.width, image.height)
}
