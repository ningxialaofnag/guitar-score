@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app.annotation

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSFileManager
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

private fun originalInkDocumentsDirectory(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

private fun originalInkBytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun originalInkNSDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

/** iOS 原谱批注：`Documents/OriginalAnnotations/<安全 id>.goi`（原子写）。 */
private class IosOriginalInkStore : OriginalInkStore {
    private val fm: NSFileManager get() = NSFileManager.defaultManager
    private val dir: String get() = originalInkDocumentsDirectory() + "/OriginalAnnotations"

    private fun ensureDir(): Boolean {
        if (fm.fileExistsAtPath(dir)) return true
        return fm.createDirectoryAtPath(
            path = dir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    private fun pathOf(originalId: String): String =
        "$dir/${safeAnnotationId(originalId)}.goi"

    override fun listIds(): List<String> {
        if (!fm.fileExistsAtPath(dir)) return emptyList()
        val names = fm.contentsOfDirectoryAtPath(dir, error = null) as? List<*> ?: return emptyList()
        return names.mapNotNull { raw ->
            (raw as? String)?.takeIf { it.endsWith(".goi") }?.removeSuffix(".goi")
        }.sorted()
    }

    override fun load(originalId: String): OriginalInkDocument? {
        val data = NSData.dataWithContentsOfFile(pathOf(originalId)) ?: return null
        val bytes = originalInkBytesFromNSData(data) ?: return null
        val text = runCatching { bytes.decodeToString() }.getOrNull() ?: return null
        return OriginalInkCodec.decode(text)
    }

    override fun save(doc: OriginalInkDocument): Boolean {
        if (!ensureDir()) return false
        val bytes = OriginalInkCodec.encode(doc).encodeToByteArray()
        val data = originalInkNSDataFromBytes(bytes) ?: return false
        return data.writeToFile(pathOf(doc.originalId), atomically = true)
    }

    override fun clear(originalId: String): Boolean {
        val path = pathOf(originalId)
        if (!fm.fileExistsAtPath(path)) return true
        return fm.removeItemAtPath(path, error = null)
    }
}

actual fun platformOriginalInkStore(): OriginalInkStore = IosOriginalInkStore()
