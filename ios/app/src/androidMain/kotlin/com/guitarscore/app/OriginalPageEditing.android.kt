package com.guitarscore.app

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.ByteArrayOutputStream

/**
 * R86：安卓侧用 PDFBox 改页面树，只重排 / 移除 / 改旋转，不把页面栅格化。
 * 加密或损坏的 PDF load 失败时返回 null；不向界面交半份文件。
 */
actual fun rewriteOriginalPdfPages(
    bytes: ByteArray,
    pages: List<OriginalPagePlacement>,
): ByteArray? {
    if (bytes.isEmpty() || pages.isEmpty()) return null
    return runCatching {
        PDFBoxResourceLoader.init(AndroidHost.context())
        PDDocument.load(bytes).use { document ->
            val count = document.numberOfPages
            if (!canSaveOriginalPageEdits(count, pages)) return@use null
            val sourcePages = (0 until count).map { document.getPage(it) }
            // PDFBox 的 removePage 会移位；先读完所有 sourcePages，再从末尾删空。
            for (index in count - 1 downTo 0) document.removePage(index)
            for ((destination, placement) in pages.withIndex()) {
                val page = sourcePages[placement.sourceIndex]
                page.rotation = (page.rotation + normalizedScanQuarterTurns(placement.quarterTurns) * 90) % 360
                document.addPage(page)
            }
            val out = ByteArrayOutputStream()
            document.save(out)
            out.toByteArray()
        }
    }.getOrNull()
}

/**
 * R87：先用扫描管线生成裁边、转正后的新照片页，再用 PDFBox 的页面导入器接到
 * 原 PDF 末尾。任一照片或原文档读不出时返回 null，原文件不动。
 */
actual fun appendScannedPhotosToOriginalPdf(
    originalPdfBytes: ByteArray,
    jpegPages: List<ByteArray>,
    quarterTurns: List<Int>,
): ByteArray? {
    if (originalPdfBytes.isEmpty() || jpegPages.isEmpty()) return null
    if (quarterTurns.size != jpegPages.size) return null
    return runCatching {
        val scannedBytes = scanPhotosToPdfRotated(jpegPages, quarterTurns) ?: return@runCatching null
        PDFBoxResourceLoader.init(AndroidHost.context())
        PDDocument.load(originalPdfBytes).use { document ->
            PDDocument.load(scannedBytes).use { scanned ->
                if (scanned.numberOfPages != jpegPages.size) return@use null
                for (index in 0 until scanned.numberOfPages) {
                    document.importPage(scanned.getPage(index))
                }
                val out = ByteArrayOutputStream()
                document.save(out)
                out.toByteArray()
            }
        }
    }.getOrNull()
}
