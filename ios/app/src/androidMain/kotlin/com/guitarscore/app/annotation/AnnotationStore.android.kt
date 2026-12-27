package com.guitarscore.app.annotation

import com.guitarscore.app.AndroidHost
import java.io.File

/** 安卓批注存储：`filesDir/Annotations/<score_id>.msa`（原子写，与 iOS 同格式）。 */
private class AndroidAnnotationStore(filesDir: File) : AnnotationStore {
    private val dir = File(filesDir, "Annotations")

    private fun fileOf(scoreId: String): File = File(dir, "${safeAnnotationId(scoreId)}.msa")

    override fun listIds(): List<String> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".msa") }
            ?.map { it.name.removeSuffix(".msa") }
            ?.sorted()
            ?: emptyList()

    override fun load(scoreId: String): AnnotationDocument? {
        val file = fileOf(scoreId)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return runCatching { AnnotationCodec.decode(text) }.getOrNull()
    }

    override fun save(doc: AnnotationDocument): Boolean = runCatching {
        dir.mkdirs()
        val target = fileOf(doc.scoreId)
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeText(AnnotationCodec.encode(doc))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }.getOrDefault(false)

    override fun clear(scoreId: String): Boolean {
        val file = fileOf(scoreId)
        return !file.exists() || file.delete()
    }
}

actual fun platformAnnotationStore(): AnnotationStore =
    AndroidAnnotationStore(AndroidHost.filesDir())
