package com.guitarscore.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 相机拍照后的裁剪与转 PDF（Android）。相机应用返回的 JPEG 由 BitmapFactory 解码
 * （会按 EXIF 方向转正），分析小图长边 ≤1024；PDF 用 android.graphics.pdf.PdfDocument
 * 写 A4 单页。此目标只保编译与后续真机使用，当前没有 Android 相机模拟器可验。
 */
actual fun scanPhotoToPdf(jpegBytes: ByteArray): ByteArray? {
    if (jpegBytes.isEmpty()) return null
    return runCatching {
        val source = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return@runCatching null
        val analysisScale = min(1f, ANALYSIS_MAX_PIXELS / max(source.width, source.height).toFloat())
        val analysisWidth = max(1, (source.width * analysisScale).roundToInt())
        val analysisHeight = max(1, (source.height * analysisScale).roundToInt())
        val analysis = if (analysisLimitReached(analysisWidth, analysisHeight, source.width, source.height)) {
            Bitmap.createScaledBitmap(source, analysisWidth, analysisHeight, true)
        } else {
            source
        }
        try {
            val pixels = IntArray(analysisWidth * analysisHeight)
            analysis.getPixels(pixels, 0, analysisWidth, 0, 0, analysisWidth, analysisHeight)
            val luminance = ByteArray(analysisWidth * analysisHeight) { index ->
                val color = pixels[index]
                val r = (color shr 16) and 0xFF
                val g = (color shr 8) and 0xFF
                val b = color and 0xFF
                ((r * 299 + g * 587 + b * 114) / 1000).toByte()
            }
            val bounds = scanPaperCropBounds(analysisWidth, analysisHeight, luminance)
            val cropped = if (bounds == null) {
                source
            } else {
                val real = scaleScanCropBounds(bounds, analysisWidth, analysisHeight, source.width, source.height)
                Bitmap.createBitmap(source, real.x, real.y, real.width, real.height)
            }
            try {
                val encoded = ByteArrayOutputStream()
                val compressed = cropped.compress(Bitmap.CompressFormat.JPEG, 90, encoded)
                if (!compressed) return@runCatching null
                pdfFromJpeg(encoded.toByteArray())
            } finally {
                if (cropped !== source) cropped.recycle()
            }
        } finally {
            if (analysis !== source) analysis.recycle()
            source.recycle()
        }
    }.getOrNull()
}

private const val ANALYSIS_MAX_PIXELS = 1024f
private const val PDF_PAGE_WIDTH = 595
private const val PDF_PAGE_HEIGHT = 842
private const val PDF_PAGE_MARGIN = 24f

private fun analysisLimitReached(analysisWidth: Int, analysisHeight: Int, width: Int, height: Int): Boolean =
    analysisWidth < width || analysisHeight < height

private fun pdfFromJpeg(jpegBytes: ByteArray): ByteArray? {
    val image = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return null
    val document = PdfDocument()
    return try {
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, 1).create(),
        )
        val fit = min(
            (PDF_PAGE_WIDTH - PDF_PAGE_MARGIN * 2) / image.width.toFloat(),
            (PDF_PAGE_HEIGHT - PDF_PAGE_MARGIN * 2) / image.height.toFloat(),
        )
        val drawWidth = image.width * fit
        val drawHeight = image.height * fit
        val left = (PDF_PAGE_WIDTH - drawWidth) / 2f
        val top = (PDF_PAGE_HEIGHT - drawHeight) / 2f
        page.canvas.drawBitmap(
            image,
            null,
            RectF(left, top, left + drawWidth, top + drawHeight),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        out.toByteArray()
    } finally {
        document.close()
        image.recycle()
    }
}
