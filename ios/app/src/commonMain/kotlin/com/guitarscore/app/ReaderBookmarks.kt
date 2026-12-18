package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 看谱页的页书签（forScore 的 page flags / bookmarks）。
 *
 * 一本书签只记「哪首谱的第几页」，不改乐谱、不进排版；0 起页号，按谱 id 分开存。
 * 存储文本带版本号，供 [ScoreAnnotationSettings] 的平台轻量存储与整库备份共用；
 * 解析失败时返回空表，旧版本或损坏的自定义存储不会阻止看谱。
 */
const val READER_BOOKMARK_FORMAT = "GSB1"

/**
 * R67：原谱也共用这份页书签存储。指法谱 id 只允许字母、数字、点、下划线与连字符，
 * 不可能带冒号；`original:<内容哈希>` 因此与指法谱 id 分开，不会串书签。
 * 与曲目单的混合成员键、最近打开原谱键保持同一形状。
 */
internal const val READER_ORIGINAL_BOOKMARK_PREFIX = "original:"

internal fun originalReaderBookmarkKey(originalId: String): String =
    "$READER_ORIGINAL_BOOKMARK_PREFIX$originalId"

internal fun isOriginalReaderBookmarkKey(scoreId: String): Boolean =
    scoreId.startsWith(READER_ORIGINAL_BOOKMARK_PREFIX) &&
        scoreId.length > READER_ORIGINAL_BOOKMARK_PREFIX.length

/** 当前谱里仍然有效（0 <= 页 < pageCount）的书签页号。 */
fun readerBookmarksFor(
    byScore: Map<String, Set<Int>>,
    scoreId: String,
    pageCount: Int,
): Set<Int> {
    if (pageCount <= 0) return emptySet()
    return byScore[scoreId].orEmpty().filterTo(LinkedHashSet()) { it in 0 until pageCount }
}

/**
 * 切换一首谱的一页书签。页号越界、scoreId 为空时不改任何状态（返回原 map）。
 * 取消最后一页书签后把整首谱的键删掉，备份与存储里没有空记录。
 */
fun toggleReaderBookmark(
    byScore: Map<String, Set<Int>>,
    scoreId: String,
    page: Int,
    pageCount: Int,
): Map<String, Set<Int>> {
    if (scoreId.isEmpty() || pageCount <= 0 || page !in 0 until pageCount) return byScore
    val current = byScore[scoreId].orEmpty()
    val nextPages = if (page in current) current - page else current + page
    val next = LinkedHashMap<String, Set<Int>>()
    for ((id, pages) in byScore) {
        if (id != scoreId) next[id] = pages
    }
    if (nextPages.isNotEmpty()) {
        val cleaned = nextPages.filterTo(LinkedHashSet()) { it in 0 until pageCount }
        if (cleaned.isNotEmpty()) next[scoreId] = cleaned
    }
    return next
}

@OptIn(ExperimentalEncodingApi::class)
fun encodeReaderBookmarks(byScore: Map<String, Set<Int>>): String = buildString {
    appendLine(READER_BOOKMARK_FORMAT)
    for ((scoreId, pages) in byScore.entries.sortedBy { it.key }) {
        val valid = pages.filter { it >= 0 }.distinct().sorted()
        if (scoreId.isEmpty() || valid.isEmpty()) continue
        append(Base64.Default.encode(scoreId.encodeToByteArray()))
        append(' ')
        append(valid.joinToString(","))
        append('\n')
    }
}

/**
 * 严格但安全的解析：格式/Base64/页号不合法 → 整个结果退回空表。
 * 书签丢了可以从页面上重新点；把半截坏数据当书签跳页风险更大。
 */
@OptIn(ExperimentalEncodingApi::class)
fun decodeReaderBookmarks(text: String?): Map<String, Set<Int>> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == READER_BOOKMARK_FORMAT) { "bad bookmark magic" }
        val result = LinkedHashMap<String, Set<Int>>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 2) { "bad bookmark record" }
            val id = Base64.Default.decode(parts[0]).decodeToString()
            require(id.isNotEmpty()) { "empty bookmark score id" }
            val pages = parts[1].split(',').map { it.toInt() }
            require(pages.isNotEmpty() && pages.all { it >= 0 }) { "bad bookmark page" }
            val existing = result[id].orEmpty()
            result[id] = existing + pages
        }
        result
    }.getOrElse { emptyMap() }
}

/** 页书签面板的页码格：每行 [columns] 页，未满行不补空。 */
internal fun readerPageCells(pageCount: Int, columns: Int = 5): List<List<Int>> {
    if (pageCount <= 0 || columns <= 0) return emptyList()
    return (0 until pageCount).chunked(columns)
}
