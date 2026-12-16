package com.guitarscore.app

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private class AndroidOriginalScoreStore(private val filesDir: File) : OriginalScoreStore {
    private val root = File(filesDir, "Originals")
    private val linksFile = File(root, ".links.tsv")

    private fun files(): List<File> =
        root.listFiles { f ->
            // P2-11：临时文件不含 "__" 且以 .tmp 结尾，绝不能当成正式原乐谱列出。
            f.isFile && f.name.contains("__") && !f.name.endsWith(".tmp")
        }?.sortedBy { it.name }.orEmpty()

    override fun list(): List<OriginalFileRef> =
        files().map { OriginalFileRef(originalIdFromStoredName(it.name), originalNameFromStoredName(it.name)) }

    override fun read(id: String): ByteArray? =
        files().firstOrNull { originalIdFromStoredName(it.name) == id }
            ?.let { runCatching { it.readBytes() }.getOrNull() }

    override fun write(id: String, name: String, bytes: ByteArray): Boolean = runCatching {
        root.mkdirs()
        val target = File(root, originalStorageFileName(id, name))
        // 临时文件不带 "__"，崩溃后也不会被 list() 当正式条目；先写满再原子替换。
        val tmp = File(root, ".write-$id.tmp")
        tmp.writeBytes(bytes)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Exception) {
            // 个别文件系统不支持原子替换；退化为可替换移动，仍不先删唯一旧副本。
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        // 同一内容换了文件名时，旧名字的文件在新文件落盘后再清理。
        files().filter { originalIdFromStoredName(it.name) == id && it.name != target.name }
            .forEach { it.delete() }
        true
    }.getOrDefault(false)

    override fun delete(id: String): Boolean {
        val matches = files().filter { originalIdFromStoredName(it.name) == id }
        if (matches.isEmpty()) return true
        return matches.all { it.delete() }
    }

    override fun readLinks(): Map<String, String> = runCatching {
        if (!linksFile.isFile) return@runCatching emptyMap()
        linksFile.readLines()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    parts[0] to parts[1]
                } else {
                    null
                }
            }
            .toMap()
    }.getOrDefault(emptyMap())

    override fun writeLinks(links: Map<String, String>): Boolean = runCatching {
        root.mkdirs()
        val tmp = File(root, ".links.tsv.tmp")
        tmp.writeText(links.entries.joinToString("\n") { "${it.key}\t${it.value}" })
        try {
            Files.move(
                tmp.toPath(),
                linksFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Exception) {
            Files.move(tmp.toPath(), linksFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        true
    }.getOrDefault(false)
}

actual fun platformOriginalScoreStore(): OriginalScoreStore =
    AndroidOriginalScoreStore(AndroidHost.filesDir())
