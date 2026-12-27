package com.guitarscore.app

import java.io.File

/**
 * 安卓曲库存根：`filesDir/Library/<score_id>.musicxml`（ADR-006，与 iOS 同布局）；
 * 暂存区 `filesDir/Inbox` 用于将来「分享到 App」的待导入文件。
 */
private class AndroidUserScoreStore(private val filesDir: File) : UserScoreStore {
    private val libraryDir = File(filesDir, "Library")
    private val inboxDir = File(filesDir, "Inbox")

    private fun fileOf(id: String): File = File(libraryDir, "$id.musicxml")
    private fun cacheFileOf(id: String): File = File(File(libraryDir, "Cache"), "$id.fingering")
    private fun pendingFileOf(id: String): File = File(File(libraryDir, "Pending"), "$id.migration")

    override fun list(): List<String> =
        libraryDir.listFiles { f -> f.isFile && f.name.endsWith(".musicxml") }
            ?.map { it.name.removeSuffix(".musicxml") }
            ?.sorted()
            ?: emptyList()

    override fun read(id: String): ByteArray? {
        val file = fileOf(id)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    override fun write(id: String, bytes: ByteArray): Boolean = runCatching {
        libraryDir.mkdirs()
        val tmp = File(libraryDir, "$id.musicxml.tmp")
        tmp.writeBytes(bytes)
        val target = fileOf(id)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }.getOrDefault(false)

    override fun delete(id: String): Boolean {
        val file = fileOf(id)
        return !file.exists() || file.delete()
    }

    override fun readFingeringDisplayCache(id: String): ByteArray? {
        val file = cacheFileOf(id)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    override fun writeFingeringDisplayCache(id: String, bytes: ByteArray): Boolean = runCatching {
        val cacheDir = cacheFileOf(id).parentFile ?: return false
        cacheDir.mkdirs()
        val tmp = File(cacheDir, "$id.fingering.tmp")
        tmp.writeBytes(bytes)
        val target = cacheFileOf(id)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }.getOrDefault(false)

    override fun deleteFingeringDisplayCache(id: String) {
        runCatching { cacheFileOf(id).delete() }
    }

    override fun readPendingBookMigration(bookScoreId: String): ByteArray? {
        val file = pendingFileOf(bookScoreId)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    override fun writePendingBookMigration(bookScoreId: String, bytes: ByteArray): Boolean = runCatching {
        val target = pendingFileOf(bookScoreId)
        val parent = target.parentFile ?: return false
        parent.mkdirs()
        val tmp = File(parent, "$bookScoreId.migration.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }.getOrDefault(false)

    override fun deletePendingBookMigration(bookScoreId: String) {
        runCatching { pendingFileOf(bookScoreId).delete() }
    }

    override fun takePendingImports(): List<ByteArray> {
        val files = inboxDir.listFiles { f ->
            f.isFile && (
                f.name.endsWith(".mxl") || f.name.endsWith(".musicxml") || f.name.endsWith(".xml")
            )
        } ?: return emptyList()
        return files.mapNotNull { file ->
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes != null && runCatching { file.delete() }.getOrDefault(false)) bytes else null
        }
    }
}

actual fun platformUserScoreStore(): UserScoreStore =
    AndroidUserScoreStore(AndroidHost.filesDir())

actual fun pickScoreFile(onResult: (ByteArray?) -> Unit) {
    AndroidHost.openDocument(
        AndroidHost.REQUEST_SCORE_FILE,
        arrayOf("*/*"),
    ) { _, bytes -> onResult(bytes) }
}

actual fun pickBackupFile(onResult: (ByteArray?) -> Unit) {
    AndroidHost.openDocument(
        AndroidHost.REQUEST_BACKUP_FILE,
        arrayOf("*/*"),
    ) { _, bytes -> onResult(bytes) }
}
