package com.guitarscore.app

import com.guitarscore.app.omr.recognitionPageCount
import com.guitarscore.app.omr.sha256Hex

/** 原乐谱条目：只读文件 + 可选的指法谱链接（SourceLink）。 */
data class OriginalEntry(
    val id: String,
    val name: String,
    val kind: String,
    val pageCount: Int,
    val linkedScoreId: String? = null,
)

data class OriginalFileRef(val id: String, val name: String)

/**
 * 原乐谱存储（整改 E）：与 `UserLibrary` 完全独立的二进制存储，**不改**
 * `UserLibrary` 的 `Library/<score_id>.musicxml` 语义，也不改 contracts。
 *
 * 目录布局由平台实现决定；文件名约定用 `<id>__<原文件名>`，id 由内容 SHA-256 前 16 位
 * 生成，因此同一文件重复导入幂等。链接表是独立的 `.links.tsv`。
 */
interface OriginalScoreStore {
    fun list(): List<OriginalFileRef>
    fun read(id: String): ByteArray?
    fun write(id: String, name: String, bytes: ByteArray): Boolean
    fun delete(id: String): Boolean
    fun readLinks(): Map<String, String>
    fun writeLinks(links: Map<String, String>): Boolean
}

expect fun platformOriginalScoreStore(): OriginalScoreStore

internal fun originalStorageFileName(id: String, name: String): String {
    val safe = name
        .map { ch ->
            if (ch.isLetterOrDigit() || ch in "._- ()[]{}&,+#'") ch else '_'
        }
        .joinToString("")
        .trim()
        .ifBlank { id }
    val prefix = "$id" + "__"
    // P2-6：文件名上限是 255 字节（不是 255 个字符）。中文/emoji 一个字符 3–4 字节，
    // 按字符截断会超限写失败；这里按 UTF-8 字节预算，保留扩展名，且不劈开代理对。
    val remainingBytes = (255 - prefix.encodeToByteArray().size).coerceAtLeast(0)
    val dot = safe.lastIndexOf('.')
    val extension = if (dot > 0) safe.substring(dot) else ""
    val usableExtension = extension.takeIf {
        it.length in 2..16 && it.encodeToByteArray().size <= remainingBytes
    } ?: ""
    val base = if (usableExtension.isEmpty()) safe else safe.removeSuffix(usableExtension)
    val baseBudget = remainingBytes - usableExtension.encodeToByteArray().size
    return prefix + truncateUtf8(base, baseBudget) + usableExtension
}

/** 按 UTF-8 字节预算截断，保留完整 Unicode 码点；预算不足时返回空串。 */
private fun truncateUtf8(text: String, maxBytes: Int): String {
    if (maxBytes <= 0) return ""
    val out = StringBuilder()
    var used = 0
    var index = 0
    while (index < text.length) {
        val high = text[index]
        val nextIsLow = index + 1 < text.length && text[index + 1].isLowSurrogate()
        val chars = if (high.isHighSurrogate() && nextIsLow) 2 else 1
        val part = text.substring(index, index + chars)
        val cost = part.encodeToByteArray().size
        if (used + cost > maxBytes) break
        out.append(part)
        used += cost
        index += chars
    }
    return out.toString()
}

internal fun originalIdFromStoredName(fileName: String): String =
    fileName.substringBefore("__").ifBlank { fileName.substringBefore('.') }

internal fun originalNameFromStoredName(fileName: String): String =
    fileName.substringAfter("__", fileName)

class OriginalLibrary(private val store: OriginalScoreStore) {

    /**
     * P2-12：条目列表只需要页数，不需要每次调用都把整份原谱读进来重新解析。
     * 原谱 id 由内容哈希生成，同一 id+文件名 的页数在本次进程内不会变；缓存命中时
     * 连 store.read 都不调用。写/删时按 id 失效，导入时直接用已读字节预热。
     * （跨进程重启后的首次扫描仍需解析一次精确页数。）
     */
    private val pageCountCache = mutableMapOf<Pair<String, String>, Int>()

    fun entries(): List<OriginalEntry> {
        val links = store.readLinks()
        return store.list()
            .mapNotNull { ref -> entryOf(ref, links[ref.id]) }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
    }

    fun entry(id: String): OriginalEntry? =
        store.list().firstOrNull { it.id == id }?.let { entryOf(it, store.readLinks()[id]) }

    private fun entryOf(ref: OriginalFileRef, linkedScoreId: String?): OriginalEntry? {
        val cacheKey = ref.id to ref.name
        val pageCount = pageCountCache[cacheKey] ?: run {
            val bytes = store.read(ref.id) ?: return null
            runCatching { recognitionPageCount(bytes, ref.name) }
                .getOrDefault(1)
                .also { pageCountCache[cacheKey] = it }
        }
        return OriginalEntry(
            id = ref.id,
            name = ref.name,
            kind = if (isPdfName(ref.name)) "PDF" else "图片",
            pageCount = pageCount.coerceAtLeast(1),
            linkedScoreId = linkedScoreId,
        )
    }

    /**
     * 导入一张原乐谱（PDF 或图片）。解析出页数失败时不阻止入库，按 1 页显示。
     * 同一内容重复导入得到同一个 id。
     */
    fun import(name: String, bytes: ByteArray): OriginalEntry {
        require(bytes.isNotEmpty()) { "原乐谱文件为空" }
        val id = sha256Hex(bytes).take(16)
        check(store.write(id, name, bytes)) { "无法写入原乐谱：$name" }
        val pageCount = runCatching { recognitionPageCount(bytes, name) }.getOrDefault(1).coerceAtLeast(1)
        pageCountCache[id to name] = pageCount
        return entry(id) ?: OriginalEntry(
            id = id,
            name = name,
            kind = if (isPdfName(name)) "PDF" else "图片",
            pageCount = pageCount,
        )
    }

    fun read(entry: OriginalEntry): ByteArray? = store.read(entry.id)

    fun readBytes(id: String): ByteArray? = store.read(id)

    /** 建立 / 更新 原乐谱 → 指法谱 的 SourceLink。 */
    fun link(originalId: String, scoreId: String): Boolean {
        // P2-13：链接表按 Tab 分隔、按行存储，ID 里的 Tab/换行会破坏或伪造链接；
        // 这里和 score_id 白名单共用同一套安全字符约束，备份恢复也走这道闸。
        if (!isSafeScoreId(originalId) || !isSafeScoreId(scoreId)) return false
        val links = store.readLinks().toMutableMap()
        if (links[originalId] == scoreId) return true
        links[originalId] = scoreId
        return store.writeLinks(links)
    }

    /** 删除一首指法谱时清掉指向它的所有 SourceLink；返回清掉的条数。 */
    fun unlinkScore(scoreId: String): Int {
        val links = store.readLinks()
        if (links.isEmpty()) return 0
        val remaining = links.filterValues { it != scoreId }
        val removed = links.size - remaining.size
        if (removed == 0) return 0
        return if (store.writeLinks(remaining)) removed else 0
    }

    fun delete(id: String): Boolean {
        val links = store.readLinks().toMutableMap()
        val removed = store.delete(id)
        pageCountCache.keys.removeAll { it.first == id }
        if (links.remove(id) != null) store.writeLinks(links)
        return removed
    }

    fun linkedScore(originalId: String): String? = store.readLinks()[originalId]

    private fun isPdfName(name: String): Boolean = name.trim().endsWith(".pdf", ignoreCase = true)
}
