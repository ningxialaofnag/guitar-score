package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R69：看谱页按曲记住的缩放档位。
 *
 * 之前「整页 / 按宽 / 100% / 手动缩放」只活在一次看谱会话里：退出再打开甚至杀进程
 * 重开同一首谱都会回到默认「按宽」，对需要放大看老谱/小字谱的人每首每遍都要重设。
 * 这里只记用户明选的显示偏好，不改乐谱、不改排版与页数；没记录 = 默认按宽。
 * 存储文本带版本号，供本机设置与整库备份共用；解析失败退回空表。
 */
const val READER_ZOOM_FORMAT = "GSZ1"

/** 一首谱的缩放档；只有自定义档带 [customZoom]，其余三档来自当前视口。 */
data class ReaderZoomPreference(
    val mode: ReaderZoomMode,
    val customZoom: Float? = null,
)

internal fun readerZoomModeWire(mode: ReaderZoomMode): String = when (mode) {
    ReaderZoomMode.WHOLE_PAGE -> "whole"
    ReaderZoomMode.FIT_WIDTH -> "fit"
    ReaderZoomMode.ACTUAL -> "actual"
    ReaderZoomMode.CUSTOM -> "custom"
}

internal fun readerZoomModeFromWire(wire: String): ReaderZoomMode? = when (wire) {
    "whole" -> ReaderZoomMode.WHOLE_PAGE
    "fit" -> ReaderZoomMode.FIT_WIDTH
    "actual" -> ReaderZoomMode.ACTUAL
    "custom" -> ReaderZoomMode.CUSTOM
    else -> null
}

/** 记录一首谱的选择；明选回「按宽」等于清掉这首的偏好。 */
internal fun putReaderZoomPreference(
    byScore: Map<String, ReaderZoomPreference>,
    scoreId: String,
    mode: ReaderZoomMode,
    customZoom: Float? = null,
): Map<String, ReaderZoomPreference> {
    if (scoreId.isEmpty()) return byScore
    if (mode == ReaderZoomMode.FIT_WIDTH) {
        if (scoreId !in byScore) return byScore
        return byScore - scoreId
    }
    val custom = if (mode == ReaderZoomMode.CUSTOM) {
        val raw = customZoom ?: return byScore
        if (!raw.isFinite()) return byScore
        readerClampZoom(raw)
    } else {
        null
    }
    if (byScore[scoreId] == ReaderZoomPreference(mode, custom)) return byScore
    val next = LinkedHashMap(byScore)
    next[scoreId] = ReaderZoomPreference(mode, custom)
    return next
}

@OptIn(ExperimentalEncodingApi::class)
fun encodeReaderZoomPreferences(byScore: Map<String, ReaderZoomPreference>): String = buildString {
    appendLine(READER_ZOOM_FORMAT)
    for ((scoreId, pref) in byScore.entries.sortedBy { it.key }) {
        if (scoreId.isEmpty() || pref.mode == ReaderZoomMode.FIT_WIDTH) continue
        append(Base64.Default.encode(scoreId.encodeToByteArray()))
        append(' ')
        append(readerZoomModeWire(pref.mode))
        if (pref.mode == ReaderZoomMode.CUSTOM) {
            val zoom = pref.customZoom
            if (zoom == null || !zoom.isFinite() || zoom !in READER_MIN_ZOOM..READER_MAX_ZOOM) continue
            append(' ')
            append(zoom.toString())
        }
        append('\n')
    }
}

/** 严格但安全：格式 / Base64 / 档位 / 自定义倍率不合法 → 整个结果退回空表。 */
@OptIn(ExperimentalEncodingApi::class)
fun decodeReaderZoomPreferences(text: String?): Map<String, ReaderZoomPreference> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == READER_ZOOM_FORMAT) { "bad zoom magic" }
        val result = LinkedHashMap<String, ReaderZoomPreference>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 2 || parts.size == 3) { "bad zoom record" }
            val id = Base64.Default.decode(parts[0]).decodeToString()
            require(id.isNotEmpty()) { "empty zoom score id" }
            require(id !in result) { "duplicate zoom score id" }
            val mode = readerZoomModeFromWire(parts[1]) ?: error("bad zoom mode")
            require(mode != ReaderZoomMode.CUSTOM || parts.size == 3) { "missing custom zoom" }
            require(mode == ReaderZoomMode.CUSTOM || parts.size == 2) { "extra zoom value" }
            val custom = if (mode == ReaderZoomMode.CUSTOM) {
                val raw = parts[2].toFloatOrNull() ?: error("bad custom zoom")
                require(raw.isFinite() && raw in READER_MIN_ZOOM..READER_MAX_ZOOM) { "out of range custom zoom" }
                raw
            } else {
                null
            }
            if (mode != ReaderZoomMode.FIT_WIDTH) {
                result[id] = ReaderZoomPreference(mode, custom)
            }
        }
        result
    }.getOrElse { emptyMap() }
}
