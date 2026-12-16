package com.guitarscore.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asImageBitmap
import com.guitarscore.app.omr.ExifOrientation
import com.guitarscore.app.omr.JpegExifOrientationReader
import java.io.File
import kotlin.math.roundToInt

private fun displayIsPdf(name: String, bytes: ByteArray): Boolean =
    name.lowercase().endsWith(".pdf") ||
        (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())

/** PdfRenderer 只能读文件描述符；每次浏览渲染写一份临时 PDF，读完即删。 */
private fun <T> withDisplayPdfRenderer(bytes: ByteArray, block: (PdfRenderer) -> T): T {
    val file = File.createTempFile("guitar-score-view-", ".pdf", AndroidHost.context().cacheDir)
    return try {
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> block(renderer) }
        }
    } finally {
        file.delete()
    }
}

/**
 * Android 查看器渲染：PDF 用 PdfRenderer 按目标宽度从矢量重画；
 * 图片按原像素解码，只在原图明显大于目标时取整数倍降采样（放大后可重取更清晰）。
 * BitmapFactory 不应用 EXIF，竖拍照片在这里按 EXIF 转正（与识别链同一套方向常量）。
 */
actual fun renderOriginalPageForDisplay(
    bytes: ByteArray,
    name: String,
    pageIndex: Int,
    targetWidthPx: Int,
): DisplayPageImage {
    if (bytes.isEmpty()) throw IllegalArgumentException("文件为空")
    val target = targetWidthPx.coerceIn(
        ORIGINAL_DISPLAY_MIN_RENDER_WIDTH,
        ORIGINAL_DISPLAY_MAX_RENDER_WIDTH,
    )
    if (displayIsPdf(name, bytes)) {
        return withDisplayPdfRenderer(bytes) { renderer ->
            require(pageIndex in 0 until renderer.pageCount) {
                "PDF 页码 $pageIndex 超出范围（共 ${renderer.pageCount} 页）"
            }
            renderer.openPage(pageIndex).use { page ->
                val scale = target.toDouble() / page.width
                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(target, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                val matrix = Matrix().apply { setScale(scale.toFloat(), scale.toFloat()) }
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                DisplayPageImage(bitmap.asImageBitmap(), target, height)
            }
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IllegalArgumentException("无法解码图片：$name")
    }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= target) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        ?: throw IllegalArgumentException("无法解码图片：$name")
    val oriented = orientDisplayBitmap(decoded, JpegExifOrientationReader.read(bytes))
    return DisplayPageImage(oriented.asImageBitmap(), oriented.width, oriented.height)
}

/** 把 BitmapFactory 解出的原始像素按 EXIF 方向转正（与 applyExifOrientation 的映射一致）。 */
private fun orientDisplayBitmap(bitmap: Bitmap, orientation: ExifOrientation): Bitmap {
    if (orientation == ExifOrientation.NORMAL) return bitmap
    val matrix = Matrix()
    when (orientation) {
        ExifOrientation.NORMAL -> return bitmap
        ExifOrientation.FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifOrientation.ROTATE_180 -> matrix.setRotate(180f)
        ExifOrientation.FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifOrientation.TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifOrientation.ROTATE_90_CW -> matrix.setRotate(90f)
        ExifOrientation.TRANSVERSE -> {
            matrix.setRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        ExifOrientation.ROTATE_270_CW -> matrix.setRotate(270f)
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}
