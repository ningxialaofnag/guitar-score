package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * R70：原谱查看器按原谱记住的放大倍率（1 = 整页适应）。
 *
 * 原谱与指法谱的缩放语义不同：指法谱有整页 / 按宽 / 100% 等排版档，原谱只有一个
 * 相对「适应」的倍率（0.5–4）。因此分开存，不能把原谱 id 写进指法谱的 GSZ1。
 * 默认 1 不写记录；文本带版本号，坏一行整份退回默认，避免半截倍率把页面跳乱。
 */
const val ORIGINAL_ZOOM_FORMAT = "GSOZ1"
const val ORIGINAL_MIN_ZOOM: Float = 0.5f
const val ORIGINAL_MAX_ZOOM: Float = 4f
const val ORIGINAL_DEFAULT_ZOOM: Float = 1f

internal fun originalZoomClamp(zoom: Float): Float =
    if (zoom.isFinite()) zoom.coerceIn(ORIGINAL_MIN_ZOOM, ORIGINAL_MAX_ZOOM) else ORIGINAL_DEFAULT_ZOOM

/** 从本机文本中取某份原谱的倍率；没记录或文本损坏时为默认整页适应。 */
fun originalZoomFor(text: String?, originalId: String): Float =
    decodeOriginalZoomPreferences(text)[originalId] ?: ORIGINAL_DEFAULT_ZOOM

/**
 * 写入一份原谱的倍率并返回新的存储文本。默认 1 等于清掉这份记录；
 * 空 id、非有限值不落值，越界倍率按查看器的 0.5–4 夹取。
 */
fun putOriginalZoomPreference(text: String?, originalId: String, zoom: Float): String {
    val current = decodeOriginalZoomPreferences(text)
    if (originalId.isEmpty() || !zoom.isFinite()) return encodeOriginalZoomPreferences(current)
    val safe = originalZoomClamp(zoom)
    val next = LinkedHashMap(current)
    if (safe == ORIGINAL_DEFAULT_ZOOM) next.remove(originalId) else next[originalId] = safe
    if (next == current) return encodeOriginalZoomPreferences(current)
    return encodeOriginalZoomPreferences(next)
}

@OptIn(ExperimentalEncodingApi::class)
fun encodeOriginalZoomPreferences(byId: Map<String, Float>): String = buildString {
    appendLine(ORIGINAL_ZOOM_FORMAT)
    for ((originalId, raw) in byId.entries.sortedBy { it.key }) {
        if (originalId.isEmpty() || !raw.isFinite()) continue
        val zoom = originalZoomClamp(raw)
        if (zoom == ORIGINAL_DEFAULT_ZOOM) continue
        append(Base64.Default.encode(originalId.encodeToByteArray()))
        append(' ')
        append(zoom.toString())
        append('\n')
    }
}

/** 格式 / Base64 / 倍率不合法或 id 重复时整份退回空表。 */
@OptIn(ExperimentalEncodingApi::class)
fun decodeOriginalZoomPreferences(text: String?): Map<String, Float> {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == ORIGINAL_ZOOM_FORMAT) { "bad original zoom magic" }
        val result = LinkedHashMap<String, Float>()
        val seen = HashSet<String>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 2) { "bad original zoom record" }
            val originalId = Base64.Default.decode(parts[0]).decodeToString()
            require(originalId.isNotEmpty() && seen.add(originalId)) { "bad or duplicate original zoom id" }
            val raw = parts[1].toFloatOrNull() ?: error("bad original zoom")
            require(raw.isFinite() && raw in ORIGINAL_MIN_ZOOM..ORIGINAL_MAX_ZOOM) {
                "out of range original zoom"
            }
            if (raw != ORIGINAL_DEFAULT_ZOOM) result[originalId] = raw
        }
        result
    }.getOrElse { emptyMap() }
}
