package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 看谱页的「上次读到哪一页」。
 *
 * 对标 MobileSheets 的 Always Load Last Viewed Page：重新打开一首谱时从上次停下的页继续。
 * 只记阅读进度（score id → 0 起页号），不改乐谱、不改分页、不进排版；存储文本同时用于
 * [ScoreAnnotationSettings] 的轻量存储与整库备份。解析失败时退空表，用户仍从第一页开始。
 */
const val READER_POSITION_FORMAT = "GSP1"

/** 上次读到的页；没有记录或页数未知时为 null。 */
fun readerPositionFor(byScore: Map<String, Int>, scoreId: String, pageCount: Int): Int? {
    if (pageCount <= 0) return null
    return byScore[scoreId]?.takeIf { it in 0 until pageCount }
}

/**
 * 真正的打开落点：没记录时从第一页开始；记录越界（例如改谱后页数变少）夹到最后一页；
 * 空谱返回 0。
 */
fun readerResumePage(byScore: Map<String, Int>, scoreId: String, pageCount: Int): Int {
    if (pageCount <= 0) return 0
    return (byScore[scoreId] ?: 0).coerceIn(0, pageCount - 1)
}

/**
 * 看谱页打开时的初始页。曲单落点（首项 / 末项）优先于显式页，显式页（包括 0）优先于
 * 本机续读；只有没有任何显式页时才走 [readerStoredPage]。`null` 表示「这次没有指定」，
 * 与「明确要第 1 页（下标 0）」必须分开，否则原谱第 1 页的链接会被续读页吞掉。
 */
internal fun readerStartPage(
    explicitPage: Int?,
    runLanding: ReaderRunLanding?,
    storedPage: Int,
): Int {
    if (runLanding != null) return 0
    return (explicitPage ?: storedPage).coerceAtLeast(0)
}

/** 记下一页。scoreId 为空或页号越界时不改原表，避免把坏值写进存储。 */
fun putReaderPosition(
    byScore: Map<String, Int>,
    scoreId: String,
    page: Int,
    pageCount: Int,
): Map<String, Int> {
    if (scoreId.isEmpty() || pageCount <= 0 || page !in 0 until pageCount) return byScore
    if (byScore[scoreId] == page) return byScore
    val next = LinkedHashMap(byScore)
    next[scoreId] = page
    return next
}

@OptIn(ExperimentalEncodingApi::class)
fun encodeReaderPositions(byScore: Map<String, Int>): String = buildString {
    appendLine(READER_POSITION_FORMAT)
    for ((scoreId, page) in byScore.entries.sortedBy { it.key }) {
        if (scoreId.isEmpty() || page < 0) continue
        append(Base64.Default.encode(scoreId.encodeToByteArray()))
        append(' ')
        append(page)
        append('\n')
    }
}

/** 严格但安全：格式/Base64/页号不合法 → 整个结果退回空表。 */
@OptIn(ExperimentalEncodingApi::class)
fun decodeReaderPositions(text: String?): Map<String, Int> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == READER_POSITION_FORMAT) { "bad position magic" }
        val result = LinkedHashMap<String, Int>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 2) { "bad position record" }
            val id = Base64.Default.decode(parts[0]).decodeToString()
            require(id.isNotEmpty()) { "empty position score id" }
            val page = parts[1].toInt()
            require(page >= 0) { "bad position page" }
            result[id] = page
        }
        result
    }.getOrElse { emptyMap() }
}
