package com.guitarscore.app.annotation

import java.io.File

/** jvm：只用于单元测试的临时目录实现（真机走 iOS 的 `Documents/Annotations/`）。 */
private class JvmAnnotationStore(private val root: File) : AnnotationStore {

    private fun fileOf(scoreId: String): File = File(root, "${safeAnnotationId(scoreId)}.msa")

    override fun listIds(): List<String> =
        root.listFiles { f -> f.isFile && f.name.endsWith(".msa") }
            ?.map { it.name.removeSuffix(".msa") }
            ?.sorted()
            ?: emptyList()

    override fun load(scoreId: String): AnnotationDocument? {
        val file = fileOf(scoreId)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return AnnotationCodec.decode(text)
    }

    override fun save(doc: AnnotationDocument): Boolean = try {
        root.mkdirs()
        val target = fileOf(doc.scoreId)
        val tmp = File(root, "${safeAnnotationId(doc.scoreId)}.msa.tmp")
        tmp.writeText(AnnotationCodec.encode(doc))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    } catch (t: Throwable) {
        false
    }

    override fun clear(scoreId: String): Boolean {
        val file = fileOf(scoreId)
        return !file.exists() || file.delete()
    }
}

actual fun platformAnnotationStore(): AnnotationStore =
    JvmAnnotationStore(
        File(
            System.getProperty("java.io.tmpdir") ?: "/tmp",
            "guitar-score-annotations-${System.getProperty("user.name", "user")}",
        ),
    )
