package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R73：原谱页内阅读位置（0 起页 → 滚动像素）。一份原谱可以记多页，翻回某页时
 * 回到上次读到的段落；默认 (0, 0) 不写记录。它只是本机阅读辅助，和按原谱记的
 * 放大倍率一样，删掉原谱时必须一起清掉。
 */
data class OriginalViewerScroll(val x: Int, val y: Int) {
    companion object {
        val ZERO = OriginalViewerScroll(0, 0)
    }
}

const val ORIGINAL_SCROLL_FORMAT = "GSOS1"

/**
 * 一份原谱的所有页内滚动位置。格式与倍率偏好相同：带版本号的小型文本，
 * 任一记录坏掉就整份退回空表，不能截断成一半位置。
 */
@OptIn(ExperimentalEncodingApi::class)
fun encodeOriginalScrollPreferences(
    byOriginal: Map<String, Map<Int, OriginalViewerScroll>>,
): String = buildString {
    appendLine(ORIGINAL_SCROLL_FORMAT)
    for ((originalId, pages) in byOriginal.entries.sortedBy { it.key }) {
        if (originalId.isEmpty()) continue
        for ((page, raw) in pages.entries.sortedBy { it.key }) {
            val x = raw.x.coerceAtLeast(0)
            val y = raw.y.coerceAtLeast(0)
            if (page < 0 || (x == 0 && y == 0)) continue
            append(Base64.Default.encode(originalId.encodeToByteArray()))
            append(' ')
            append(page)
            append(' ')
            append(x)
            append(' ')
            append(y)
            append('\n')
        }
    }
}

@OptIn(ExperimentalEncodingApi::class)
fun decodeOriginalScrollPreferences(
    text: String?,
): Map<String, Map<Int, OriginalViewerScroll>> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == ORIGINAL_SCROLL_FORMAT) { "bad original scroll magic" }
        val result = LinkedHashMap<String, MutableMap<Int, OriginalViewerScroll>>()
        val seen = HashSet<Pair<String, Int>>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 4) { "bad original scroll record" }
            val originalId = Base64.Default.decode(parts[0]).decodeToString()
            val page = parts[1].toIntOrNull() ?: error("bad original scroll page")
            val x = parts[2].toIntOrNull() ?: error("bad original scroll x")
            val y = parts[3].toIntOrNull() ?: error("bad original scroll y")
            require(
                originalId.isNotEmpty() && page >= 0 && x >= 0 && y >= 0 &&
                    seen.add(originalId to page),
            ) { "bad original scroll id, range or duplicate" }
            if (x == 0 && y == 0) continue
            result.getOrPut(originalId) { LinkedHashMap() }[page] = OriginalViewerScroll(x, y)
        }
        result
    }.getOrElse { emptyMap() }
}

fun originalScrollsFor(
    text: String?,
    originalId: String,
): Map<Int, OriginalViewerScroll> =
    decodeOriginalScrollPreferences(text)[originalId].orEmpty()

fun originalScrollFor(text: String?, originalId: String, page: Int): OriginalViewerScroll =
    if (page < 0) OriginalViewerScroll.ZERO
    else originalScrollsFor(text, originalId)[page] ?: OriginalViewerScroll.ZERO

/**
 * 写一页的滚动位置；坐标为 0 时清掉该页。空 id 或负页号不写。
 * 返回新文本，方便调用方与原来的偏好值比较（不变就不落盘）。
 */
fun putOriginalScrollPreference(
    text: String?,
    originalId: String,
    page: Int,
    x: Int,
    y: Int,
): String {
    val current = decodeOriginalScrollPreferences(text)
    if (originalId.isEmpty() || page < 0) return encodeOriginalScrollPreferences(current)
    val next = current.mapValues { (_, pages) -> LinkedHashMap(pages) }.toMutableMap()
    val pages = next.getOrPut(originalId) { LinkedHashMap() }
    val safe = OriginalViewerScroll(x.coerceAtLeast(0), y.coerceAtLeast(0))
    if (safe == OriginalViewerScroll.ZERO) pages.remove(page) else pages[page] = safe
    if (pages.isEmpty()) next.remove(originalId)
    if (next == current) return encodeOriginalScrollPreferences(current)
    return encodeOriginalScrollPreferences(next)
}
