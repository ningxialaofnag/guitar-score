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
    /**
     * P2-9：多页原谱按页记录 SourceLink。页 0 兼容旧链接表（以原谱 id 为键），
     * 其余页使用 `原谱id#页码` 键；每页最多指向一首指法谱，后保存的页不再覆盖前页。
     */
    val pageLinks: Map<Int, String> = emptyMap(),
) {
    /** 当前页的指法谱；旧数据只有单链接时按第 1 页处理。 */
    fun linkedScoreForPage(page: Int): String? =
        pageLinks[page] ?: linkedScoreId?.takeIf { pageLinks.isEmpty() }

    /** 指向本原谱的所有指法谱（去重），用于从指法谱反向找原谱。 */
    val linkedScoreIds: Set<String>
        get() = pageLinks.values.toSet() + listOfNotNull(linkedScoreId)

    /** 首个有链接的页；没有链接时为 null。 */
    val linkedScorePage: Int?
        get() = pageLinks.keys.minOrNull() ?: linkedScoreId?.let { 0 }

    /** 某首指法谱来自本原谱的哪一页。 */
    fun pageOfScore(scoreId: String): Int? =
        pageLinks.entries.firstOrNull { it.value == scoreId }?.key
            ?: linkedScoreId?.takeIf { it == scoreId && pageLinks.isEmpty() }?.let { 0 }
}

/** 链接表的复合键分隔符：score_id/原谱 id 白名单都不含 `#`，不会与 id 本身混淆。 */
private const val ORIGINAL_PAGE_LINK_SEPARATOR = '#'

/** 把链接表键拆成原谱 id 与页码；旧格式（只有原谱 id）按第 0 页处理。 */
internal fun parseOriginalLinkKey(key: String): Pair<String, Int>? {
    val separator = key.lastIndexOf(ORIGINAL_PAGE_LINK_SEPARATOR)
    if (separator < 0) return key.takeIf { isSafeScoreId(it) }?.let { it to 0 }
    val originalId = key.substring(0, separator)
    val pageIndex = key.substring(separator + 1).toIntOrNull() ?: return null
    if (pageIndex < 1 || !isSafeScoreId(originalId)) return null
    return originalId to pageIndex
}

internal fun originalLinkKey(originalId: String, pageIndex: Int): String =
    if (pageIndex == 0) originalId else "$originalId$ORIGINAL_PAGE_LINK_SEPARATOR$pageIndex"

/**
 * 原乐谱查看器的起始页：本次会话的内存值优先；冷启动从偏好里取持久化页号；
 * 再按当前页数夹紧（内容哈希 id 不变，页数理论上不变，但偏好可能来自旧版本/坏数据）。
 */
internal fun originalInitialViewerPage(
    sessionPages: Map<String, Int>,
    settings: ScoreAnnotationSettings,
    originalId: String,
    pageCount: Int,
): Int {
    val last = (pageCount - 1).coerceAtLeast(0)
    return (sessionPages[originalId] ?: settings.loadOriginalPage(originalId)).coerceIn(0, last)
}

/**
 * 记下查看器当前页：会话内存与持久化偏好同时更新（跨重启记页）；
 * 越界页不写入，返回给调用方的值已夹紧。
 */
internal fun rememberOriginalViewerPage(
    sessionPages: Map<String, Int>,
    settings: ScoreAnnotationSettings,
    originalId: String,
    page: Int,
    pageCount: Int,
): Map<String, Int> {
    val safe = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    settings.saveOriginalPage(originalId, safe)
    return sessionPages + (originalId to safe)
}

data class OriginalFileRef(val id: String, val name: String)

/** R86：保存整理后的原谱页面的结果。 */
sealed interface OriginalPageRewriteResult {
    data class Saved(val entry: OriginalEntry) : OriginalPageRewriteResult
    data class Unchanged(val entry: OriginalEntry) : OriginalPageRewriteResult
    data class Failed(val message: String) : OriginalPageRewriteResult
}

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
    // 只挡路径分隔符、跨平台文件系统禁用字符和控制字符。中文文件名里常见的
    // 全角括号、书名号、破折号、间隔号必须原样保留，不能悄悄换成下划线。
    val safe = name
        .map { ch ->
            if (ch.code < 0x20 || ch.code == 0x7F || ch in "/\\:*?\"<>|") '_' else ch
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

/**
 * R29：原谱卡与菜单里显示的名称。扩展名只用于判断/打开文件，不占用户看到的标题；
 * 相册与扫描来源的系统临时文件名（`photo-…`）也不直接露出来。
 */
internal fun originalDisplayTitle(fileName: String): String {
    val raw = fileName.substringBeforeLast('.').ifBlank { fileName }
    return if (raw.startsWith("photo-")) "相册照片" else raw
}

/**
 * 用户输入的原谱名称 → 落盘的原文件名。
 *
 * 原谱的类型与打开方式靠扩展名（PDF / 图片），所以改名只改扩展名之前的主体，
 * 后缀永远沿用原文件。名称会折叠空白；空名返回 null，由 UI 留在弹窗里提示。
 * 没有改动的「相册照片」等占位名不重写 `photo-…` 原文件，避免无意义落盘。
 */
internal fun renamedOriginalFileName(oldName: String, rawTitle: String): String? {
    val cleaned = cleanScoreMetadataText(rawTitle)
    if (cleaned.isEmpty() || cleaned.length > MAX_SCORE_METADATA_FIELD_LENGTH) return null
    if (cleaned == originalDisplayTitle(oldName)) return oldName
    val dot = oldName.lastIndexOf('.')
    val extension = if (dot > 0 && dot < oldName.lastIndex) oldName.substring(dot) else ""
    val base = if (
        extension.isNotEmpty() && cleaned.endsWith(extension, ignoreCase = true)
    ) {
        cleaned.dropLast(extension.length).trimEnd()
    } else {
        cleaned
    }
    if (base.isEmpty()) return null
    return base + extension
}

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
            .mapNotNull { ref -> entryOf(ref, links) }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
    }

    fun entry(id: String): OriginalEntry? =
        store.list().firstOrNull { it.id == id }?.let { entryOf(it, store.readLinks()) }

    private fun entryOf(ref: OriginalFileRef, links: Map<String, String>): OriginalEntry? {
        val cacheKey = ref.id to ref.name
        val pageCount = pageCountCache[cacheKey] ?: run {
            val bytes = store.read(ref.id) ?: return null
            runCatching { recognitionPageCount(bytes, ref.name) }
                .getOrDefault(1)
                .also { pageCountCache[cacheKey] = it }
        }
        val pageLinks = buildMap {
            links[ref.id]?.let { put(0, it) }
            for ((key, scoreId) in links) {
                val parsed = parseOriginalLinkKey(key) ?: continue
                if (parsed.first == ref.id && parsed.second > 0) put(parsed.second, scoreId)
            }
        }
        val primary = links[ref.id]
            ?: pageLinks.toList().minByOrNull { it.first }?.second
        return OriginalEntry(
            id = ref.id,
            name = ref.name,
            kind = if (isPdfName(ref.name)) "PDF" else "图片",
            pageCount = pageCount.coerceAtLeast(1),
            linkedScoreId = primary,
            pageLinks = pageLinks,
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

    /**
     * R29：改原谱在曲库里的名称。id、字节内容、页数、链接表、曲目单成员关系都不变；
     * 只换底层保存的原文件名（同一个 id 前缀），因为卡片、查看器与系统导出文件名
     * 都从 [OriginalEntry.name] 派生。失败时不改原条目。
     */
    fun rename(id: String, rawTitle: String): OriginalEntry? {
        val current = entry(id) ?: return null
        val nextName = renamedOriginalFileName(current.name, rawTitle) ?: return null
        if (nextName == current.name) return current
        val bytes = read(current) ?: return null
        if (!store.write(id, nextName, bytes)) return null
        pageCountCache.keys.removeAll { it.first == id }
        return entry(id)
    }

    /**
     * R86：用重新排版后的 PDF 字节替换一份原谱的页面安排。
     *
     * 原谱 id 是内容的 SHA-256 前 16 位，因此页面顺序或转向改变后 id 也会变。
     * 原谱 → 指法谱的按页链接跟着来源页一起迁移，旧文件在一切写入成功后才删。
     * 书签、曲目单、最近打开与阅读位置的迁移由 App 层用同一份 [pages] 完成。
     *
     * R87：从相册补页时，临时工作 PDF 的页数比原谱多；[sourcePageCount] 是这份
     * 工作 PDF 的来源页总数。省略时仍按原谱页数校验，保持 R86 的调用口径。
     */
    fun rewritePages(
        oldId: String,
        newBytes: ByteArray,
        pages: List<OriginalPagePlacement>,
        sourcePageCount: Int? = null,
    ): OriginalPageRewriteResult {
        val old = entry(oldId)
            ?: return OriginalPageRewriteResult.Failed("这份原谱已经不在曲库中。")
        if (newBytes.isEmpty()) {
            return OriginalPageRewriteResult.Failed("没有生成新的原谱，请返回重试。")
        }
        val workingSourceCount = sourcePageCount ?: old.pageCount
        if (workingSourceCount < old.pageCount || !canSaveOriginalPageEdits(workingSourceCount, pages)) {
            return OriginalPageRewriteResult.Failed("页面安排无效，没有保存。")
        }
        val newId = sha256Hex(newBytes).take(16)
        if (newId == oldId) {
            return if (newBytes.contentEquals(read(old) ?: ByteArray(0))) {
                OriginalPageRewriteResult.Unchanged(old)
            } else {
                OriginalPageRewriteResult.Failed("页面改写前后内容 id 相同，没有保存。请重试。")
            }
        }
        val collision = entries().firstOrNull { it.id == newId && it.id != oldId }
        if (collision != null) {
            return OriginalPageRewriteResult.Failed(
                "调整后的原谱和曲库里的「${collision.name}」内容相同，没有保存。请返回检查后再试。",
            )
        }

        val oldLinks = store.readLinks()
        val nextLinks = originalLinksAfterPageEdit(oldLinks, oldId, newId, pages)
        if (!store.write(newId, old.name, newBytes)) {
            return OriginalPageRewriteResult.Failed("无法写入调整后的原谱，原文件没有改动。")
        }
        if (!store.writeLinks(nextLinks)) {
            store.delete(newId)
            return OriginalPageRewriteResult.Failed("无法更新指法谱链接，原文件没有改动。")
        }
        if (!store.delete(oldId)) {
            store.writeLinks(oldLinks)
            store.delete(newId)
            return OriginalPageRewriteResult.Failed("无法替换原来的原谱，原文件没有改动。")
        }
        pageCountCache.keys.removeAll { it.first == oldId || it.first == newId }
        val saved = entry(newId)
        return if (saved != null) {
            OriginalPageRewriteResult.Saved(saved)
        } else {
            OriginalPageRewriteResult.Failed("页面已经改写，但无法重新打开这份原谱。")
        }
    }

    /**
     * 建立 / 更新 原乐谱某页 → 指法谱 的 SourceLink。
     * 不指定页时沿用旧的单链接语义（第 0 页 / 第 1 页），兼容原有调用与链接表。
     */
    fun link(originalId: String, scoreId: String, pageIndex: Int = 0): Boolean {
        // P2-13：链接表按 Tab 分隔、按行存储，ID 里的 Tab/换行会破坏或伪造链接；
        // 这里和 score_id 白名单共用同一套安全字符约束，备份恢复也走这道闸。
        if (pageIndex < 0 || !isSafeScoreId(originalId) || !isSafeScoreId(scoreId)) return false
        val links = store.readLinks().toMutableMap()
        val key = originalLinkKey(originalId, pageIndex)
        if (links[key] == scoreId) return true
        links[key] = scoreId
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
        val removedLinks = links.keys.removeAll { key ->
            parseOriginalLinkKey(key)?.first == id
        }
        if (removedLinks) store.writeLinks(links)
        return removed
    }

    fun linkedScore(originalId: String): String? {
        val links = store.readLinks()
        return links[originalId]
            ?: links.entries.firstOrNull { parseOriginalLinkKey(it.key)?.first == originalId }?.value
    }

    /** 备份用：完整链接表（含多页复合键），按稳定顺序输出。 */
    fun allLinks(): Map<String, String> {
        val sorted = LinkedHashMap<String, String>()
        store.readLinks().toList().sortedBy { it.first }.forEach { (key, scoreId) ->
            sorted[key] = scoreId
        }
        return sorted
    }

    private fun isPdfName(name: String): Boolean = name.trim().endsWith(".pdf", ignoreCase = true)
}
