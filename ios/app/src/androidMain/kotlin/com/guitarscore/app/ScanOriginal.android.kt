package com.guitarscore.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 单张照片先裁边，再统一压成 JPEG 交给多页 PDF；这样逐页解码/回收，
 * 不会把多张未压缩 Bitmap 同时留在内存里。
 * JPEG 由 BitmapFactory 解码（会按 EXIF 方向转正），分析小图长边 ≤1024。
 */
private fun croppedScanJpeg(jpegBytes: ByteArray, quarterTurns: Int): ByteArray? {
    if (jpegBytes.isEmpty()) return null
    return runCatching {
        val original = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return@runCatching null
        val source = rotateScanBitmap(original, quarterTurns)
        if (source == null) {
            original.recycle()
            return@runCatching null
        }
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
                encoded.toByteArray()
            } finally {
                if (cropped !== source) cropped.recycle()
            }
        } finally {
            if (analysis !== source) analysis.recycle()
            source.recycle()
            if (source !== original) original.recycle()
        }
    }.getOrNull()
}

/** R84：按顺时针 90° 的次数转正已经由 BitmapFactory 应用 EXIF 的位图。 */
private fun rotateScanBitmap(source: Bitmap, quarterTurns: Int): Bitmap? {
    val turns = normalizedScanQuarterTurns(quarterTurns)
    if (turns == 0) return source
    return runCatching {
        val matrix = Matrix().apply { postRotate((turns * 90).toFloat()) }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }.getOrNull()
}

private const val ANALYSIS_MAX_PIXELS = 1024f
private const val PDF_PAGE_WIDTH = 595
private const val PDF_PAGE_HEIGHT = 842
private const val PDF_PAGE_MARGIN = 24f

private fun analysisLimitReached(analysisWidth: Int, analysisHeight: Int, width: Int, height: Int): Boolean =
    analysisWidth < width || analysisHeight < height

/**
 * 每张裁好的照片占 A4 一页，按入参顺序排列；图像等比适配并居中，四周留 24pt 白边。
 * 任何一页读不出来都拒绝整份输出，不保存只有前几页的半本原谱。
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
    return runCatching {
        val document = PdfDocument()
        try {
            for ((index, jpegBytes) in jpegPages.withIndex()) {
                val croppedJpeg = croppedScanJpeg(jpegBytes, quarterTurns[index]) ?: return@runCatching null
                if (!appendPdfPage(document, index + 1, croppedJpeg)) return@runCatching null
            }
            val out = ByteArrayOutputStream()
            document.writeTo(out)
            out.toByteArray()
        } finally {
            document.close()
        }
    }.getOrNull()
}

private fun appendPdfPage(document: PdfDocument, pageNumber: Int, jpegBytes: ByteArray): Boolean {
    val image = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return false
    return try {
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, pageNumber).create(),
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
        true
    } finally {
        image.recycle()
    }
}
