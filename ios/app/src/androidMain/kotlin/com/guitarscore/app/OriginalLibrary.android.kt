package com.guitarscore.app

import java.io.File

private class AndroidOriginalScoreStore(private val filesDir: File) : OriginalScoreStore {
    private val root = File(filesDir, "Originals")
    private val linksFile = File(root, ".links.tsv")

    private fun files(): List<File> =
        root.listFiles { f -> f.isFile && f.name.contains("__") }?.sortedBy { it.name }.orEmpty()

    override fun list(): List<OriginalFileRef> =
        files().map { OriginalFileRef(originalIdFromStoredName(it.name), originalNameFromStoredName(it.name)) }

    override fun read(id: String): ByteArray? =
        files().firstOrNull { originalIdFromStoredName(it.name) == id }
            ?.let { runCatching { it.readBytes() }.getOrNull() }

    override fun write(id: String, name: String, bytes: ByteArray): Boolean = runCatching {
        root.mkdirs()
        files().filter { originalIdFromStoredName(it.name) == id }.forEach { it.delete() }
        val target = File(root, originalStorageFileName(id, name))
        val tmp = File(root, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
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
        if (linksFile.exists()) linksFile.delete()
        tmp.renameTo(linksFile)
    }.getOrDefault(false)
}

actual fun platformOriginalScoreStore(): OriginalScoreStore =
    AndroidOriginalScoreStore(AndroidHost.filesDir())
