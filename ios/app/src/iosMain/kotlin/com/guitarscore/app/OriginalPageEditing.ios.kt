@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.PDFKit.PDFDocument
import platform.posix.memcpy

private fun pageEditNsDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

private fun pageEditBytesFromNsData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun rotatedPdfPageDegrees(originalRotation: Int, quarterTurns: Int): Int {
    val base = ((originalRotation % 360) + 360) % 360
    val delta = normalizedScanQuarterTurns(quarterTurns) * 90
    return (base + delta) % 360
}

/**
 * R86：用 PDFKit 直接改页面对象：已保存的页面不改画成位图，矢量页仍保持矢量。
 * 先读齐全部页对象，再把选中的页从旧文档取出、按新页序插入新文档并改转向；
 * 任一页取不到、页面安排无效或写不出字节都返回 null，绝不交半份 PDF。
 */
actual fun rewriteOriginalPdfPages(
    bytes: ByteArray,
    pages: List<OriginalPagePlacement>,
): ByteArray? {
    if (bytes.isEmpty() || pages.isEmpty()) return null
    return runCatching {
        val data = pageEditNsDataFromBytes(bytes) ?: return@runCatching null
        val source = PDFDocument(data = data) ?: return@runCatching null
        val count = source.pageCount.toInt()
        if (!canSaveOriginalPageEdits(count, pages)) return@runCatching null
        val originalPages = (0 until count).map { index ->
            source.pageAtIndex(index.toULong()) ?: return@runCatching null
        }
        // 从旧文档全部取出页面对象，避免按目的页序逐个删时下标移位。
        for (index in count - 1 downTo 0) source.removePageAtIndex(index.toULong())
        val output = PDFDocument()
        for ((destination, placement) in pages.withIndex()) {
            val page = originalPages[placement.sourceIndex]
            page.setRotation(rotatedPdfPageDegrees(page.rotation.toInt(), placement.quarterTurns).toLong())
            output.insertPage(page, atIndex = destination.toULong())
        }
        pageEditBytesFromNsData(output.dataRepresentation())
    }.getOrNull()
}
