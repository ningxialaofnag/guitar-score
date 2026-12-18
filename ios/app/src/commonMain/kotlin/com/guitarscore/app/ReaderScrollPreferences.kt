package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R75：指法谱页内阅读位置（0 起页 → 滚动像素）。一首曲可以有多页各自的位置，
 * 翻回某页时回到上次读到的段落；默认 (0, 0) 不写记录。它只是本机阅读辅助，
 * 和按曲记的缩放档一样，删掉曲目时必须一起清掉。
 */
data class ReaderPageScroll(val x: Int, val y: Int) {
    companion object {
        val ZERO = ReaderPageScroll(0, 0)
    }
}

const val READER_SCROLL_FORMAT = "GSRS1"

/**
 * 一首曲所有页的滚动位置。格式与其它小米数存储一致：带版本号的小型文本，
 * 任一记录坏掉就整份退回空表，不能截断成一半位置。
 */
@OptIn(ExperimentalEncodingApi::class)
fun encodeReaderScrollPreferences(
    byScore: Map<String, Map<Int, ReaderPageScroll>>,
): String = buildString {
    appendLine(READER_SCROLL_FORMAT)
    for ((scoreId, pages) in byScore.entries.sortedBy { it.key }) {
        if (scoreId.isEmpty()) continue
        for ((page, raw) in pages.entries.sortedBy { it.key }) {
            val x = raw.x.coerceAtLeast(0)
            val y = raw.y.coerceAtLeast(0)
            if (page < 0 || (x == 0 && y == 0)) continue
            append(Base64.Default.encode(scoreId.encodeToByteArray()))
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
fun decodeReaderScrollPreferences(
    text: String?,
): Map<String, Map<Int, ReaderPageScroll>> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == READER_SCROLL_FORMAT) { "bad reader scroll magic" }
        val result = LinkedHashMap<String, MutableMap<Int, ReaderPageScroll>>()
        val seen = HashSet<Pair<String, Int>>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 4) { "bad reader scroll record" }
            val scoreId = Base64.Default.decode(parts[0]).decodeToString()
            val page = parts[1].toIntOrNull() ?: error("bad reader scroll page")
            val x = parts[2].toIntOrNull() ?: error("bad reader scroll x")
            val y = parts[3].toIntOrNull() ?: error("bad reader scroll y")
            require(
                scoreId.isNotEmpty() && page >= 0 && x >= 0 && y >= 0 &&
                    seen.add(scoreId to page),
            ) { "bad reader scroll id, range or duplicate" }
            if (x == 0 && y == 0) continue
            result.getOrPut(scoreId) { LinkedHashMap() }[page] = ReaderPageScroll(x, y)
        }
        result
    }.getOrElse { emptyMap() }
}

fun readerScrollsFor(
    text: String?,
    scoreId: String,
): Map<Int, ReaderPageScroll> =
    decodeReaderScrollPreferences(text)[scoreId].orEmpty()

fun readerScrollFor(text: String?, scoreId: String, page: Int): ReaderPageScroll =
    if (page < 0) ReaderPageScroll.ZERO
    else readerScrollsFor(text, scoreId)[page] ?: ReaderPageScroll.ZERO

/**
 * 写一页的滚动位置；坐标为 0 时清掉该页。空 id 或负页号不写。
 * 返回新文本，方便调用方与原来的偏好值比较（不变就不落盘）。
 */
fun putReaderScrollPreference(
    text: String?,
    scoreId: String,
    page: Int,
    x: Int,
    y: Int,
): String {
    val current = decodeReaderScrollPreferences(text)
    if (scoreId.isEmpty() || page < 0) return encodeReaderScrollPreferences(current)
    val next = current.mapValues { (_, pages) -> LinkedHashMap(pages) }.toMutableMap()
    val pages = next.getOrPut(scoreId) { LinkedHashMap() }
    val safe = ReaderPageScroll(x.coerceAtLeast(0), y.coerceAtLeast(0))
    if (safe == ReaderPageScroll.ZERO) pages.remove(page) else pages[page] = safe
    if (pages.isEmpty()) next.remove(scoreId)
    if (next == current) return encodeReaderScrollPreferences(current)
    return encodeReaderScrollPreferences(next)
}
