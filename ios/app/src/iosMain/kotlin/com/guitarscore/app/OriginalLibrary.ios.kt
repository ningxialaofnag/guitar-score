@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

private fun originalDocumentsDirectory(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

private fun originalBytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun originalNSDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

private class IosOriginalScoreStore : OriginalScoreStore {
    private val fm: NSFileManager get() = NSFileManager.defaultManager
    private val root: String get() = originalDocumentsDirectory() + "/Originals"
    private val linksPath: String get() = "$root/.links.tsv"

    private fun ensureRoot(): Boolean {
        if (fm.fileExistsAtPath(root)) return true
        return fm.createDirectoryAtPath(
            path = root,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    private fun storedNames(): List<String> {
        ensureRoot()
        val names = fm.contentsOfDirectoryAtPath(root, error = null) as? List<*> ?: return emptyList()
        return names.mapNotNull { it as? String }.filter { it.contains("__") }.sorted()
    }

    override fun list(): List<OriginalFileRef> =
        storedNames().map {
            OriginalFileRef(originalIdFromStoredName(it), originalNameFromStoredName(it))
        }

    override fun read(id: String): ByteArray? {
        val fileName = storedNames().firstOrNull { originalIdFromStoredName(it) == id } ?: return null
        return originalBytesFromNSData(NSData.dataWithContentsOfFile("$root/$fileName"))
    }

    override fun write(id: String, name: String, bytes: ByteArray): Boolean {
        if (!ensureRoot()) return false
        val data = originalNSDataFromBytes(bytes) ?: return false
        val targetName = originalStorageFileName(id, name)
        // P2-11：writeToFile(atomically=true) 本身就原子替换；不要把唯一旧副本先删掉。
        val oldNames = storedNames().filter {
            originalIdFromStoredName(it) == id && it != targetName
        }
        val written = data.writeToFile("$root/$targetName", atomically = true)
        if (written) {
            oldNames.forEach { fm.removeItemAtPath("$root/$it", error = null) }
        }
        return written
    }

    override fun delete(id: String): Boolean {
        val matches = storedNames().filter { originalIdFromStoredName(it) == id }
        if (matches.isEmpty()) return true
        return matches.all { fm.removeItemAtPath("$root/$it", error = null) }
    }

    override fun readLinks(): Map<String, String> {
        val bytes = originalBytesFromNSData(NSData.dataWithContentsOfFile(linksPath)) ?: return emptyMap()
        return bytes.decodeToString()
            .lineSequence()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    parts[0] to parts[1]
                } else {
                    null
                }
            }
            .toMap()
    }

    override fun writeLinks(links: Map<String, String>): Boolean {
        if (!ensureRoot()) return false
        val text = links.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        if (text.isEmpty()) {
            // 空链接表直接删文件，避免 NSData 空字节无法写入导致旧链接残留。
            fm.removeItemAtPath(linksPath, error = null)
            return true
        }
        val data = originalNSDataFromBytes(text.encodeToByteArray()) ?: return false
        return data.writeToFile(linksPath, atomically = true)
    }
}

actual fun platformOriginalScoreStore(): OriginalScoreStore = IosOriginalScoreStore()
