@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app.annotation

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

private fun annotationDocumentsDirectory(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

private fun annotationBytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun annotationNSDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

/** iOS 批注存储：`Documents/Annotations/<score_id>.msa`（原子写）。 */
private class IosAnnotationStore : AnnotationStore {

    private val fm: NSFileManager get() = NSFileManager.defaultManager
    private val dir: String get() = annotationDocumentsDirectory() + "/Annotations"

    private fun ensureDir(): Boolean {
        if (fm.fileExistsAtPath(dir)) return true
        return fm.createDirectoryAtPath(
            path = dir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    private fun pathOf(scoreId: String): String = "$dir/${safeAnnotationId(scoreId)}.msa"

    override fun listIds(): List<String> {
        if (!fm.fileExistsAtPath(dir)) return emptyList()
        val names = fm.contentsOfDirectoryAtPath(dir, error = null) as? List<*> ?: return emptyList()
        return names.mapNotNull { raw ->
            (raw as? String)?.takeIf { it.endsWith(".msa") }?.removeSuffix(".msa")
        }.sorted()
    }

    override fun load(scoreId: String): AnnotationDocument? {
        val data = NSData.dataWithContentsOfFile(pathOf(scoreId)) ?: return null
        val bytes = annotationBytesFromNSData(data) ?: return null
        val text = runCatching { bytes.decodeToString() }.getOrNull() ?: return null
        return AnnotationCodec.decode(text)
    }

    override fun save(doc: AnnotationDocument): Boolean {
        if (!ensureDir()) return false
        val bytes = AnnotationCodec.encode(doc).encodeToByteArray()
        val data = annotationNSDataFromBytes(bytes) ?: return false
        // atomically = true：系统先写临时文件再改名。
        return data.writeToFile(pathOf(doc.scoreId), atomically = true)
    }

    override fun clear(scoreId: String): Boolean {
        val path = pathOf(scoreId)
        if (!fm.fileExistsAtPath(path)) return true
        return fm.removeItemAtPath(path, error = null)
    }
}

actual fun platformAnnotationStore(): AnnotationStore = IosAnnotationStore()
