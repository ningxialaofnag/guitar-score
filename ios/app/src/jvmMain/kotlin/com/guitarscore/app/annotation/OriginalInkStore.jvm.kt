package com.guitarscore.app.annotation

import java.io.File

/** jvm：只用于单元测试的临时目录实现，真机走 iOS 的 Documents/OriginalAnnotations。 */
private class JvmOriginalInkStore(private val root: File) : OriginalInkStore {
    private fun fileOf(originalId: String): File =
        File(root, "${safeAnnotationId(originalId)}.goi")

    override fun listIds(): List<String> =
        root.listFiles { f -> f.isFile && f.name.endsWith(".goi") }
            ?.map { it.name.removeSuffix(".goi") }
            ?.sorted()
            ?: emptyList()

    override fun load(originalId: String): OriginalInkDocument? {
        val file = fileOf(originalId)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return OriginalInkCodec.decode(text)
    }

    override fun save(doc: OriginalInkDocument): Boolean = try {
        root.mkdirs()
        val target = fileOf(doc.originalId)
        val tmp = File(root, "${safeAnnotationId(doc.originalId)}.goi.tmp")
        tmp.writeText(OriginalInkCodec.encode(doc))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    } catch (t: Throwable) {
        false
    }

    override fun clear(originalId: String): Boolean {
        val file = fileOf(originalId)
        return !file.exists() || file.delete()
    }
}

actual fun platformOriginalInkStore(): OriginalInkStore =
    JvmOriginalInkStore(
        File(
            System.getProperty("java.io.tmpdir") ?: "/tmp",
            "guitar-score-original-ink-${System.getProperty("user.name", "user")}",
        ),
    )
