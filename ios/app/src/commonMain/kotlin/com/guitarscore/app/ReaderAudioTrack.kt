package com.guitarscore.app

import kotlin.io.encoding.Base64
import kotlin.math.roundToInt

/**
 * R34：与一首曲谱关联的本机伴奏音频。
 *
 * 只存「用户选的显示名 + 该曲的翻页时刻」；音频文件本身由平台放在
 * `Documents/AudioTracks/<曲谱 id 的 URL-safe Base64>.audio`，不写进曲谱、不改排版。
 */
data class ScoreAudioTrack(
    val displayName: String,
    val turnPoints: List<AudioTurnPoint> = emptyList(),
)

/** 翻到 [pageIndex]（0 起）时应处的音频时刻（毫秒，原速时间轴）。 */
data class AudioTurnPoint(
    val pageIndex: Int,
    val atMs: Int,
)

/** 平台给用户音频的固定仓内名。URL-safe Base64 不含 `/`，可以直接作为文件名。 */
internal fun scoreAudioFileName(scoreId: String): String =
    Base64.UrlSafe.encode(scoreId.encodeToByteArray()) + ".audio"

/**
 * 记录一次「翻到新页」的时刻。
 *
 * 只接受比已记最大页更靠后的页：回翻、重复页码不覆盖已有记录。这样用户录错一次
 * 回翻不会把顺序翻页表打乱；要从头重录由操作面板重置整份表。
 * 时刻必须不小于上一条；返回原表表示这次没有录制任何东西。
 */
internal fun recordAudioTurnPoint(
    points: List<AudioTurnPoint>,
    pageIndex: Int,
    atMs: Int,
    pageCount: Int,
): List<AudioTurnPoint> {
    if (pageCount <= 0 || pageIndex !in 0 until pageCount || atMs < 0) return points
    if (pageIndex == 0) return points
    val last = points.lastOrNull()
    val highestPage = points.maxOfOrNull { it.pageIndex } ?: -1
    if (pageIndex <= highestPage) return points
    if (last != null && atMs < last.atMs) return points
    return points + AudioTurnPoint(pageIndex = pageIndex, atMs = atMs)
}

/** 从当前页向后看，音频此刻是否已到了某条更靠后的翻页点。 */
internal fun audioReplayTarget(
    points: List<AudioTurnPoint>,
    atMs: Int,
    pageCount: Int,
    currentPage: Int,
): Int? {
    if (pageCount <= 0 || atMs < 0) return null
    val due = points
        .asSequence()
        .filter { it.pageIndex in 0 until pageCount && it.atMs in 0..atMs }
        .maxByOrNull { it.atMs }
        ?.pageIndex
        ?: return null
    return due.takeIf { it > currentPage }
}

/**
 * R36：进度条比例 → 音频时刻（毫秒）。比例夹在 0..1，非有限值当作起点。
 * 与播放器时钟共用毫秒整数，避免状态里同时存在浮点位置和整型位置。
 */
internal fun audioSeekTargetMs(fraction: Float, durationMs: Int): Int {
    if (durationMs <= 0 || !fraction.isFinite()) return 0
    return (fraction.coerceIn(0f, 1f) * durationMs.toFloat()).roundToInt().coerceIn(0, durationMs)
}

/** R36：当前音频时刻在进度条上的比例，夹在 0..1。 */
internal fun audioSeekFraction(positionMs: Int, durationMs: Int): Float {
    if (durationMs <= 0) return 0f
    return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * R36：拖到 [atMs] 时，谱面该对齐到哪一页。返回 null 表示这份音频还没有
 * 真正的翻页点（第 1 页的 0:00 只是内部起点），此时不应因为 seek 改页。
 *
 * 取「时刻不晚于 atMs 的最晚一个点」；同刻有多个点取页号更大的那个。早于第一
 * 个翻页点回到第 1 页。按时刻而不是表顺序判断，旧备份里坏顺序也不会把页带反。
 */
internal fun audioPageAtSeekTime(
    points: List<AudioTurnPoint>,
    atMs: Int,
    pageCount: Int,
): Int? {
    if (pageCount <= 0 || atMs < 0) return null
    val real = points.filter { it.pageIndex in 1 until pageCount && it.atMs >= 0 }
    if (real.isEmpty()) return null
    return real
        .filter { it.atMs <= atMs }
        .maxWithOrNull(compareBy<AudioTurnPoint> { it.atMs }.thenBy { it.pageIndex })
        ?.pageIndex
        ?: 0
}

/**
 * R99：这份伴奏是否真的按页记过翻页点。只有 (0, 0) 的内部起点不算；
 * 没有真正翻页点时，手动翻页只是翻谱，不应把音频一起挪走（沿用 R36 的口径）。
 */
internal fun audioTrackHasPageCues(
    points: List<AudioTurnPoint>,
    pageCount: Int,
): Boolean = pageCount > 0 && points.any { it.pageIndex in 1 until pageCount && it.atMs >= 0 }

/**
 * R99：手动跳到第 [pageIndex] 页时，伴奏播放头应落到哪一毫秒。
 *
 * [audioPageAtSeekTime] 是「时刻 → 页」，这里反过来求「页 → 该页开头时刻」：
 * - 第 1 页固定回音频开头；
 * - 其余页用录制时记下的进入该页的翻页点（同一页有重复点时取最早的入口）；
 * - 没有真正翻页点、页号越界、或这一页没记过点时返回 null，由调用方决定
 *   保持音频不动（完全没点）还是暂停并说明（有点但这一页没记）。
 *
 * 传入音频总长用于和进度条/平台播放器共用同一套夹取，不拿越界时刻冒充可播段。
 */
internal fun audioSeekMsForPage(
    points: List<AudioTurnPoint>,
    pageIndex: Int,
    pageCount: Int,
    durationMs: Int,
): Int? {
    if (pageCount <= 0 || pageIndex !in 0 until pageCount || durationMs <= 0) return null
    if (!audioTrackHasPageCues(points, pageCount)) return null
    if (pageIndex == 0) return 0
    val atMs = points
        .asSequence()
        .filter { it.pageIndex == pageIndex && it.atMs >= 0 }
        .minOfOrNull { it.atMs }
        ?: return null
    return atMs.coerceIn(0, durationMs)
}

/** 用于面板里展示已记翻页点；最多按页面顺序显示全部，排版由调用方滚动。 */
internal fun audioTurnPointText(point: AudioTurnPoint): String =
    "第 ${point.pageIndex + 1} 页  ${audioTrackClock(point.atMs)}"

/** `m:ss`，用于音频时间；不足一秒向下取整，负数夹为 0。 */
internal fun audioTrackClock(ms: Int): String {
    val seconds = (ms.coerceAtLeast(0) / 1000)
    val minutes = seconds / 60
    return "$minutes:${(seconds % 60).toString().padStart(2, '0')}"
}

internal fun audioTrackClock(seconds: Double): String =
    audioTrackClock((seconds.coerceAtLeast(0.0) * 1000.0).roundToInt())

/**
 * 整库备份里翻页点的文本形式：`2:3245,3:7012`，没有点时写 `-`。
 * 设置里仍是 R34 的 `GSA1` 文本表；这里的严格解析只给备份用，坏记录整份备份拒收。
 */
internal fun encodeAudioTurnPointsForBackup(points: List<AudioTurnPoint>): String =
    points.takeIf { it.isNotEmpty() }
        ?.joinToString(",") { "${it.pageIndex}:${it.atMs}" }
        ?: "-"

internal fun decodeAudioTurnPointsForBackup(token: String): List<AudioTurnPoint>? {
    if (token == "-") return emptyList()
    if (token.isEmpty()) return null
    val result = ArrayList<AudioTurnPoint>()
    for (part in token.split(',')) {
        val pair = part.split(':')
        if (pair.size != 2) return null
        val page = pair[0].toIntOrNull() ?: return null
        val atMs = pair[1].toIntOrNull() ?: return null
        if (page < 0 || atMs < 0) return null
        result.add(AudioTurnPoint(page, atMs))
    }
    return result
}

/**
 * 本机轻量存储的文本编码 `GSA1`：每行一首，
 * `base64(scoreId) \t base64(显示名) \t 页:毫秒,页:毫秒`。
 * 任何坏行/坏 Base64/负页号/负时刻都让整份回退为空表，不让坏偏好影响看谱。
 */
internal fun encodeScoreAudioTracks(tracks: Map<String, ScoreAudioTrack>): String {
    if (tracks.isEmpty()) return ""
    return buildString {
        appendLine("GSA1")
        for (scoreId in tracks.keys.sorted()) {
            val track = tracks.getValue(scoreId)
            if (scoreId.isBlank() || track.displayName.isBlank()) continue
            val points = track.turnPoints
                .filter { it.pageIndex >= 0 && it.atMs >= 0 }
                .joinToString(",") { "${it.pageIndex}:${it.atMs}" }
            append(Base64.Default.encode(scoreId.encodeToByteArray()))
            append('\t')
            append(Base64.Default.encode(track.displayName.encodeToByteArray()))
            append('\t')
            append(points)
            append('\n')
        }
    }
}

internal fun decodeScoreAudioTracks(text: String?): Map<String, ScoreAudioTrack> {
    if (text.isNullOrBlank()) return emptyMap()
    val lines = text.lines().filter { it.isNotEmpty() }
    if (lines.firstOrNull() != "GSA1") return emptyMap()
    val result = linkedMapOf<String, ScoreAudioTrack>()
    for (line in lines.drop(1)) {
        val parts = line.split('\t')
        if (parts.size != 3) return emptyMap()
        val scoreId = runCatching {
            Base64.Default.decode(parts[0]).decodeToString()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val displayName = runCatching {
            Base64.Default.decode(parts[1]).decodeToString()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val points = mutableListOf<AudioTurnPoint>()
        if (parts[2].isNotEmpty()) {
            for (token in parts[2].split(',')) {
                val pair = token.split(':')
                if (pair.size != 2) return emptyMap()
                val page = pair[0].toIntOrNull() ?: return emptyMap()
                val atMs = pair[1].toIntOrNull() ?: return emptyMap()
                if (page < 0 || atMs < 0) return emptyMap()
                points.add(AudioTurnPoint(page, atMs))
            }
        }
        if (scoreId in result) return emptyMap()
        result[scoreId] = ScoreAudioTrack(displayName, points)
    }
    return result
}

/** 选音频的系统面板是否可用；当前 iPad 已实现，Android 只保留本机读取与删除。 */
expect val scoreAudioPickSupported: Boolean

/**
 * 选择一段用户音频并复制到本机固定仓。成功回传原文件名（给面板显示），
 * 取消或失败回传 null；不会原地引用系统「文件」里的外部文件。
 */
expect fun pickScoreAudioTrack(scoreId: String, onPicked: (String?) -> Unit)

/** 该曲已导入的音频实际路径；文件不存在时返回 null（清理遗留关联由界面做）。 */
expect fun scoreAudioTrackPath(scoreId: String): String?

/** 移除该曲的音频文件；没有文件也算成功。 */
expect fun deleteScoreAudioTrackFile(scoreId: String)

/** 整库备份用：读出该曲音频文件的原始字节；没有文件返回 null。 */
expect fun readScoreAudioTrackBytes(scoreId: String): ByteArray?

/** 恢复整库备份用：原子写入该曲音频文件；成功返回 true。 */
expect fun writeScoreAudioTrackBytes(scoreId: String, bytes: ByteArray): Boolean

/** 时间轴测试与面板共用的速度档：先原速，再慢速。 */
internal val AUDIO_TRACK_RATES = listOf(1.0, 0.75, 0.5)
