package com.guitarscore.app

/**
 * R30：曲库「最近打开」的本地顺序。
 *
 * 只存打开过的曲谱键（最近的在最前），不存时间戳，也不进整库备份：换一台设备后
 * 重新打开几首就会形成自己的最近列表。条目被删除后残留的键只占一行，不影响任何排序。
 */
internal const val RECENT_OPENED_FORMAT = "GSR1"
internal const val RECENT_OPENED_LIMIT = 200

internal fun recentScoreKey(scoreId: String): String = "score:$scoreId"

internal fun recentOriginalKey(originalId: String): String = "original:$originalId"

/** 把刚打开的曲谱放到最前；已经在最前则原样返回（不触发无谓的落盘）。 */
internal fun recordRecentlyOpened(current: List<String>, key: String): List<String> {
    if (!isRecentlyOpenedKey(key) || current.firstOrNull() == key) return current
    return (listOf(key) + current.filter { it != key }).take(RECENT_OPENED_LIMIT)
}

internal fun encodeRecentlyOpened(keys: List<String>): String = buildString {
    appendLine(RECENT_OPENED_FORMAT)
    for (key in keys.take(RECENT_OPENED_LIMIT)) {
        if (isRecentlyOpenedKey(key)) appendLine(key)
    }
}

/** 同阅读位置一样严格但安全：格式不对就退回没有最近记录，不让曲库打不开。 */
internal fun decodeRecentlyOpened(text: String?): List<String> {
    if (text.isNullOrBlank()) return emptyList()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == RECENT_OPENED_FORMAT) { "bad recent-opened magic" }
        val seen = LinkedHashSet<String>()
        for (line in lines.drop(1)) {
            require(isRecentlyOpenedKey(line)) { "bad recent-opened key" }
            if (seen.size < RECENT_OPENED_LIMIT) seen.add(line)
        }
        seen.toList()
    }.getOrElse { emptyList() }
}

private fun isRecentlyOpenedKey(key: String): Boolean =
    (key.startsWith("score:") && key.length > "score:".length) ||
        (key.startsWith("original:") && key.length > "original:".length)
