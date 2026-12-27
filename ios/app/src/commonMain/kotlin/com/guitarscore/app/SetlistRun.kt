package com.guitarscore.app

/**
 * R23 / R25：从曲目单打开的谱（指法谱或原谱），翻页时把整张曲目单看成一串连续的页。
 *
 * 这里只描述「当前在第几首、上一首和下一首是谁」，不改曲谱或曲目单；
 * 宿主（App.kt）负责在翻过边界时换曲谱。标题用曲库卡面正在显示的标题，
 * 与曲目单、看谱顶栏的译文/用户改名保持一致。成员 id 对指法谱是 score_id，
 * 对原谱是 `original:<内容哈希>`；解析成具体读取哪种谱由宿主决定。
 */
internal data class ReaderSetlistRun(
    val setlistId: String,
    val name: String,
    /** 当前曲在这一单有效曲目中的位置，从 1 开始。 */
    val position: Int,
    val total: Int,
    val previousId: String?,
    val previousTitle: String?,
    val nextId: String?,
    val nextTitle: String?,
) {
    val contextLabel: String
        get() = "$name · $position / $total"
}

/**
 * 只为「从曲目单里打开的那一首」返回续翻上下文。
 *
 * 不在曲目单里，或者曲目单里已经找不到这首（例如被移除/曲谱被删）时返回 null：
 * 这时仍是普通看谱，不凭空接上下首。未知成员和重复成员不影响当前位置。
 */
internal fun readerSetlistRun(
    setlists: List<Setlist>,
    setlistId: String?,
    currentMemberId: String,
    titleByMemberId: Map<String, String>,
): ReaderSetlistRun? {
    val setlist = setlists.firstOrNull { it.id == setlistId } ?: return null
    val ordered = setlist.scoreIds.distinct().mapNotNull { id ->
        titleByMemberId[id]?.let { id to it }
    }
    val index = ordered.indexOfFirst { it.first == currentMemberId }
    if (index < 0) return null
    val previous = ordered.getOrNull(index - 1)
    val next = ordered.getOrNull(index + 1)
    return ReaderSetlistRun(
        setlistId = setlist.id,
        name = setlist.name,
        position = index + 1,
        total = ordered.size,
        previousId = previous?.first,
        previousTitle = previous?.second,
        nextId = next?.first,
        nextTitle = next?.second,
    )
}

/** 从曲目单续翻进来时，落在下一首的第一页或上一首的最后一页。 */
internal enum class ReaderRunLanding { FIRST, LAST }

/** 0 起页号；空谱（页数为 0）安全回到 0。 */
internal fun readerRunLandingPage(landing: ReaderRunLanding, pageCount: Int): Int =
    if (pageCount <= 0) 0 else if (landing == ReaderRunLanding.FIRST) 0 else pageCount - 1

internal enum class ReaderRunDirection { PREVIOUS, NEXT }

/** 一次翻页的含义：在本首内翻页、换上一首/下一首，或者到头不动。 */
internal enum class ReaderRunStep { PAGE, PREVIOUS_SCORE, NEXT_SCORE, NONE }

/**
 * 把「当前页 + 这张曲目单是否有上一首/下一首」合成一次翻页的去向。
 * 普通页内翻页优先；只有真的在首/末页才跨曲。曲目单两端不动。
 */
internal fun readerRunStep(
    direction: ReaderRunDirection,
    pageIndex: Int,
    pageCount: Int,
    hasPreviousScore: Boolean,
    hasNextScore: Boolean,
): ReaderRunStep {
    if (pageCount <= 0) return ReaderRunStep.NONE
    val current = pageIndex.coerceIn(0, pageCount - 1)
    return when (direction) {
        ReaderRunDirection.NEXT -> when {
            current < pageCount - 1 -> ReaderRunStep.PAGE
            hasNextScore -> ReaderRunStep.NEXT_SCORE
            else -> ReaderRunStep.NONE
        }
        ReaderRunDirection.PREVIOUS -> when {
            current > 0 -> ReaderRunStep.PAGE
            hasPreviousScore -> ReaderRunStep.PREVIOUS_SCORE
            else -> ReaderRunStep.NONE
        }
    }
}
