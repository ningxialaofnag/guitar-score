package com.guitarscore.app

import java.io.File

/** jvm：只用于单元测试的临时目录实现（真机曲库走 iOS 的 `Documents/Library`）。 */
private class JvmUserScoreStore(private val root: File) : UserScoreStore {

    private fun fileOf(id: String): File = File(root, "$id.musicxml")
    private fun cacheFileOf(id: String): File = File(File(root, "Cache"), "$id.fingering")
    private fun pendingFileOf(id: String): File = File(File(root, "Pending"), "$id.migration")

    override fun list(): List<String> =
        root.listFiles { f -> f.isFile && f.name.endsWith(".musicxml") }
            ?.map { it.name.removeSuffix(".musicxml") }
            ?.sorted()
            ?: emptyList()

    override fun read(id: String): ByteArray? {
        val file = fileOf(id)
        return if (file.isFile) file.readBytes() else null
    }

    override fun write(id: String, bytes: ByteArray): Boolean = try {
        root.mkdirs()
        val tmp = File(root, "$id.musicxml.tmp")
        tmp.writeBytes(bytes)
        val target = fileOf(id)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    } catch (t: Throwable) {
        false
    }

    override fun delete(id: String): Boolean {
        val file = fileOf(id)
        return !file.exists() || file.delete()
    }

    override fun readFingeringDisplayCache(id: String): ByteArray? {
        val file = cacheFileOf(id)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    override fun writeFingeringDisplayCache(id: String, bytes: ByteArray): Boolean = try {
        val dir = cacheFileOf(id).parentFile
        dir?.mkdirs()
        val tmp = File(dir, "$id.fingering.tmp")
        tmp.writeBytes(bytes)
        val target = cacheFileOf(id)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    } catch (t: Throwable) {
        false
    }

    override fun deleteFingeringDisplayCache(id: String) {
        runCatching { cacheFileOf(id).delete() }
    }

    override fun readPendingBookMigration(bookScoreId: String): ByteArray? {
        val file = pendingFileOf(bookScoreId)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    override fun writePendingBookMigration(bookScoreId: String, bytes: ByteArray): Boolean = try {
        val target = pendingFileOf(bookScoreId)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "$bookScoreId.migration.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    } catch (t: Throwable) {
        false
    }

    override fun deletePendingBookMigration(bookScoreId: String) {
        runCatching { pendingFileOf(bookScoreId).delete() }
    }
}

actual fun platformUserScoreStore(): UserScoreStore =
    JvmUserScoreStore(File(System.getProperty("java.io.tmpdir") ?: "/tmp", "guitar-score-library"))

/** jvm 没有文档选择器：测试环境里直接当作「取消」。 */
actual fun pickScoreFile(onResult: (ByteArray?) -> Unit) {
    onResult(null)
}

/** jvm 没有文档选择器：测试环境里直接当作「取消」。 */
actual fun pickBackupFile(onResult: (ByteArray?) -> Unit) {
    onResult(null)
}
