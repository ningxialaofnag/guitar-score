package com.guitarscore.app.annotation

import com.guitarscore.app.AndroidHost
import java.io.File

/** 安卓原谱批注：`filesDir/OriginalAnnotations/<safe id>.goi`（原子写，与 iOS 同格式）。 */
private class AndroidOriginalInkStore(filesDir: File) : OriginalInkStore {
    private val dir = File(filesDir, "OriginalAnnotations")

    private fun fileOf(originalId: String): File =
        File(dir, "${safeAnnotationId(originalId)}.goi")

    override fun listIds(): List<String> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".goi") }
            ?.map { it.name.removeSuffix(".goi") }
            ?.sorted()
            ?: emptyList()

    override fun load(originalId: String): OriginalInkDocument? {
        val file = fileOf(originalId)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return runCatching { OriginalInkCodec.decode(text) }.getOrNull()
    }

    override fun save(doc: OriginalInkDocument): Boolean = runCatching {
        dir.mkdirs()
        val target = fileOf(doc.originalId)
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeText(OriginalInkCodec.encode(doc))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }.getOrDefault(false)

    override fun clear(originalId: String): Boolean {
        val file = fileOf(originalId)
        return !file.exists() || file.delete()
    }
}

actual fun platformOriginalInkStore(): OriginalInkStore =
    AndroidOriginalInkStore(AndroidHost.filesDir())
