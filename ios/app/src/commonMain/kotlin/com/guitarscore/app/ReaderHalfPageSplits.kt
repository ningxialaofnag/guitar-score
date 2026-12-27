package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

/**
 * R33：半页翻页分隔线的位置。
 *
 * 位置按「完整页 → 下一页」的锚点页记（0 起），值是该页高度的百分比（0..1）。
 * 0.5 等于 R32 的默认半页；数值越小，当前页露出得越少、下一页上端露出得越多。
 * 默认值不落盘，用户没拖过的页始终从 0.5 开始。
 */
private const val READER_HALF_PAGE_SPLITS_FORMAT = "GSH1"
internal const val HALF_TURN_DEFAULT_SPLIT = 0.5f
internal const val HALF_TURN_MIN_SPLIT = 0.20f
internal const val HALF_TURN_MAX_SPLIT = 0.80f

internal fun readerHalfTurnSplit(raw: Float): Float =
    if (raw.isFinite()) raw.coerceIn(HALF_TURN_MIN_SPLIT, HALF_TURN_MAX_SPLIT) else HALF_TURN_DEFAULT_SPLIT

internal fun readerHalfPageSplitFor(
    byScore: Map<String, Map<Int, Float>>,
    scoreId: String,
    pageIndex: Int,
): Float = byScore[scoreId]?.get(pageIndex)?.let(::readerHalfTurnSplit) ?: HALF_TURN_DEFAULT_SPLIT

/**
 * 记下某一页的分隔位置。拖回 0.5 或存了坏值时，只保留真正改过的页。
 * scoreId 为空或页号为负时不改原表，调用方仍可安全地拿到一张可保存的表。
 */
internal fun putReaderHalfPageSplit(
    byScore: Map<String, Map<Int, Float>>,
    scoreId: String,
    pageIndex: Int,
    raw: Float,
): Map<String, Map<Int, Float>> {
    if (scoreId.isEmpty() || pageIndex < 0) return byScore
    val split = readerHalfTurnSplit(raw)
    val currentPages = byScore[scoreId].orEmpty()
    if (split == HALF_TURN_DEFAULT_SPLIT) {
        if (pageIndex !in currentPages) return byScore
    } else if (currentPages[pageIndex] == split) {
        return byScore
    }
    val next = LinkedHashMap(byScore)
    val nextPages = LinkedHashMap(currentPages)
    if (split == HALF_TURN_DEFAULT_SPLIT) nextPages.remove(pageIndex) else nextPages[pageIndex] = split
    if (nextPages.isEmpty()) next.remove(scoreId) else next[scoreId] = nextPages
    return next
}

/**
 * 两页相邻谱行之间的空白中点，换算成页高比例。只收 [HALF_TURN_MIN_SPLIT] 到
 * [HALF_TURN_MAX_SPLIT] 之间的有效目标；页眉、页脚留白不算「行间」。
 */
internal fun readerHalfTurnGapTargets(
    systemSpans: List<Pair<Double, Double>>,
    pageHeightPx: Double,
): List<Float> {
    if (!pageHeightPx.isFinite() || pageHeightPx <= 0.0) return emptyList()
    val valid = systemSpans
        .filter { it.first.isFinite() && it.second.isFinite() && it.second > it.first }
        .sortedBy { it.first }
    return valid.zipWithNext()
        .map { (upper, lower) ->
            val gap = (upper.second + lower.first) / 2.0
            (gap / pageHeightPx).toFloat()
        }
        .filter { it in HALF_TURN_MIN_SPLIT..HALF_TURN_MAX_SPLIT }
        .distinct()
}

/**
 * 分隔线位置的吸附目标。当前页被显示的是「下半段」，所以它自己的第 g 行间空白
 * 要落在从屏幕页顶向下 1−g 的位置；下一页显示上半段，第 g 行间空白就落在 g。
 * 两页的目标合并去重，只保留分隔线允许的范围。
 */
internal fun readerHalfTurnSnapTargets(
    anchorGaps: List<Float>,
    nextGaps: List<Float>,
): List<Float> = (anchorGaps.map { 1f - it } + nextGaps)
    .filter { it.isFinite() && it in HALF_TURN_MIN_SPLIT..HALF_TURN_MAX_SPLIT }
    .distinct()
    .sorted()

/**
 * 拖动中的吸附：离谱行间空白中点不到 [threshold]（页高比例）就吸过去，
 * 否则连续跟随手指。仍受 [HALF_TURN_MIN_SPLIT]..[HALF_TURN_MAX_SPLIT] 的夹紧约束。
 */
internal fun readerHalfTurnSnapSplit(
    raw: Float,
    targets: List<Float>,
    threshold: Float,
): Float {
    val clamped = readerHalfTurnSplit(raw)
    if (!threshold.isFinite() || threshold <= 0f) return clamped
    val nearest = targets
        .filter { it.isFinite() && it in HALF_TURN_MIN_SPLIT..HALF_TURN_MAX_SPLIT }
        .minByOrNull { abs(it - clamped) }
    return if (nearest != null && abs(nearest - clamped) <= threshold) nearest else clamped
}

@OptIn(ExperimentalEncodingApi::class)
internal fun encodeReaderHalfPageSplits(byScore: Map<String, Map<Int, Float>>): String = buildString {
    appendLine(READER_HALF_PAGE_SPLITS_FORMAT)
    for ((scoreId, pages) in byScore.entries.sortedBy { it.key }) {
        if (scoreId.isEmpty()) continue
        for ((page, raw) in pages.entries.sortedBy { it.key }) {
            val split = readerHalfTurnSplit(raw)
            if (page < 0 || split == HALF_TURN_DEFAULT_SPLIT) continue
            append(Base64.Default.encode(scoreId.encodeToByteArray()))
            append(' ')
            append(page)
            append(' ')
            append(split)
            append('\n')
        }
    }
}

/**
 * 严格解码：整份坏数据返回 null。
 *
 * 本机显示偏好仍用下面宽松的 [decodeReaderHalfPageSplits]（坏数据退回空表）；
 * R64 的整库备份用它决定一份备份是否有效，不能把坏记录静默当成「没有设置」。
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun decodeReaderHalfPageSplitsStrict(text: String?): Map<String, Map<Int, Float>>? {
    if (text.isNullOrBlank()) return null
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == READER_HALF_PAGE_SPLITS_FORMAT) { "bad split magic" }
        val result = LinkedHashMap<String, MutableMap<Int, Float>>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 3) { "bad split record" }
            val id = Base64.Default.decode(parts[0]).decodeToString()
            require(id.isNotEmpty()) { "empty split score id" }
            val page = parts[1].toInt()
            require(page >= 0) { "bad split page" }
            val raw = parts[2].toFloatOrNull()
            require(raw != null && raw.isFinite() && raw in HALF_TURN_MIN_SPLIT..HALF_TURN_MAX_SPLIT) {
                "bad split value"
            }
            result.getOrPut(id) { LinkedHashMap() }[page] = raw
        }
        result.mapValues { it.value.toMap() }
    }.getOrNull()
}

/** 严格但安全：坏数据整份退回空表（与书签、阅读进度的容错一致）。 */
internal fun decodeReaderHalfPageSplits(text: String?): Map<String, Map<Int, Float>> =
    decodeReaderHalfPageSplitsStrict(text).orEmpty()
