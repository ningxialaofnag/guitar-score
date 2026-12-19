package com.guitarscore.app

import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.MODEL_VERSION

/**
 * R115：整本 OMR 的只读「展示快照」缓存。
 *
 * 带跳过音的整本 OMR 在 Kotlin/Native 上要重新束搜索十到三十秒；这些谱本来就不能进
 * 指法编辑（`editSession = null`），版面需要的只是每个候选的弦/品/左右手指与位置。
 * 所以缓存**只保存这些展示字段**，不保存代价明细，不把恢复出来的对象交给编辑会话。
 * 输入 MusicXML 的 SHA-256、时间轴 revision、字节格式版本和 algo_version 都在封头里，
 * 任一不一致就整份丢弃重算；cache 只是加速，判断仍以当前输入与当前代码为准。
 *
 * 这个缓存不进备份；删谱/重写同一 score id 时由平台曲库一并删掉。
 */
internal const val FINGERING_CACHE_MAGIC: String = "GSFC1"
internal const val FINGERING_CACHE_FORMAT_VERSION: Int = 1

/** 由外壳注入的缓存句柄。测试用内存 map；真机读写 Documents/Library/Cache。 */
class FingeringCacheHandle(
    internal val read: () -> ByteArray?,
    internal val write: (ByteArray) -> Boolean,
)

private data class CachedAssignment(
    val noteId: String,
    val linearIndex: Int,
    val stringId: Int,
    val fret: Int,
    val leftFinger: Int?,
    val rightFinger: String?,
    val position: Int,
    val isHold: Boolean,
    val isSlide: Boolean,
    val userModified: Boolean,
    val chordId: String?,
    val barreGroupId: String?,
    val handShapeId: String?,
)

private data class CachedCandidate(
    val rank: Int,
    val label: String,
    val assignments: List<CachedAssignment>,
)

private data class CachedSnapshot(
    val inputSha256: String,
    val timelineRevision: Long,
    val algoVersion: String,
    val selectedRank: Int,
    val candidates: List<CachedCandidate>,
    val skipped: Set<Int>,
)

/** 只在 [buildEditHost] 的整本 OMR 兜底路径里使用；结果没有可编辑会话。 */
internal data class CachedDisplayFingering(
    val fingering: FingeringResult,
    val skippedLinearIndices: Set<Int>,
    val hit: Boolean,
)

internal fun encodeFingeringDisplayCache(
    inputSha256: String,
    result: FingeringResult,
    skipped: Set<Int>,
): ByteArray {
    val sink = ByteSink()
    sink.ascii(FINGERING_CACHE_MAGIC)
    sink.string(inputSha256)
    sink.int(FINGERING_CACHE_FORMAT_VERSION)
    sink.long(result.timeline_revision)
    sink.string(result.algo_version)
    sink.int(result.selected_candidate_rank)
    sink.int(result.candidates.size)
    for (candidate in result.candidates) {
        sink.int(candidate.candidate_rank)
        sink.string(candidate.label.wire)
        sink.int(candidate.assignments.size)
        for (a in candidate.assignments) {
            sink.string(a.note_id)
            sink.int(a.linear_index)
            sink.int(a.string_id)
            sink.int(a.fret)
            sink.int(a.left_finger ?: -1)
            sink.optString(a.right_finger)
            sink.int(a.position)
            sink.bool(a.is_hold)
            sink.bool(a.is_slide)
            sink.bool(a.user_modified)
            sink.optString(a.chord_id)
            sink.optString(a.barre_group_id)
            sink.optString(a.hand_shape_id)
        }
    }
    sink.int(skipped.size)
    skipped.sorted().forEach(sink::int)
    return sink.finishChecksummed()
}

/**
 * 只有输入摘要、时间轴 revision、algo_version 与当前完全一致才接受。
 * 任意截断、越界或坏标签都返回 null（调用方重算），不半信半疑地拼一份版面。
 */
internal fun decodeFingeringDisplayCache(
    bytes: ByteArray?,
    inputSha256: String,
    timelineRevision: Long,
    engineVersionPrefix: String,
    formatVersion: Int = FINGERING_CACHE_FORMAT_VERSION,
): CachedDisplayFingering? {
    if (bytes == null || bytes.size < 8) return null
    val end = bytes.size - 4
    val expectedChecksum = ((bytes[end].toInt() and 0xff) shl 24) or
        ((bytes[end + 1].toInt() and 0xff) shl 16) or
        ((bytes[end + 2].toInt() and 0xff) shl 8) or (bytes[end + 3].toInt() and 0xff)
    if (checksum(bytes, end) != expectedChecksum) return null
    return runCatching {
        val src = ByteSource(bytes, end)
        require(src.ascii(FINGERING_CACHE_MAGIC.length) == FINGERING_CACHE_MAGIC) { "bad magic" }
        require(src.string() == inputSha256) { "input hash changed" }
        require(src.int() == formatVersion) { "format changed" }
        require(src.long() == timelineRevision) { "timeline revision changed" }
        val storedAlgo = src.string()
        require(storedAlgo.startsWith(engineVersionPrefix)) { "algorithm changed" }
        val selectedRank = src.int()
        val count = src.int()
        require(count in 1..3) { "bad candidate count" }
        val candidates = ArrayList<CachedCandidate>(count)
        repeat(count) { ci ->
            val rank = src.int()
            val label = src.string()
            require(CandidateLabel.entries.any { it.wire == label }) { "bad label" }
            val n = src.int()
            require(n in 0..MAX_CACHED_ASSIGNMENTS) { "bad assignment count" }
            val rows = ArrayList<CachedAssignment>(n)
            repeat(n) {
                val noteId = src.string()
                require(noteId.isNotEmpty()) { "empty note id" }
                val linear = src.int()
                val stringId = src.int()
                val fret = src.int()
                val left = src.int().let { if (it == -1) null else it }
                val right = src.optString()
                val position = src.int()
                val isHold = src.bool()
                val isSlide = src.bool()
                val userModified = src.bool()
                val chord = src.optString()
                val barre = src.optString()
                val shape = src.optString()
                require(linear >= 0 && stringId in 1..6 && fret in 0..19) { "bad fingering numbers" }
                require(left == null || left in 1..4) { "bad left finger" }
                require(right == null || right in setOf("p", "i", "m", "a")) { "bad right finger" }
                require(position in 0..19) { "bad position" }
                rows += CachedAssignment(noteId, linear, stringId, fret, left, right, position, isHold, isSlide, userModified, chord, barre, shape)
            }
            candidates += CachedCandidate(rank, label, rows)
            require(ci >= 0)
        }
        require(candidates.map { it.rank }.toSet().size == count) { "duplicate candidate rank" }
        require(selectedRank in 1..count) { "bad selected rank" }
        val skippedCount = src.int()
        require(skippedCount in 0..MAX_CACHED_ASSIGNMENTS) { "bad skipped count" }
        val skipped = HashSet<Int>()
        repeat(skippedCount) { skipped += src.int() }
        require(src.finished()) { "trailing bytes" }
        val solutions = candidates.sortedBy { it.rank }.map { c ->
            FingeringSolution(
                candidate_rank = c.rank,
                label = CandidateLabel.entries.first { it.wire == c.label },
                total_cost = 0.0,
                move_count = 0,
                max_span = 0,
                barre_count = 0,
                hold_break_count = 0,
                assignments = c.assignments.map { a ->
                    FingeringAssignment(
                        note_id = a.noteId,
                        linear_index = a.linearIndex,
                        chord_id = a.chordId,
                        string_id = a.stringId,
                        fret = a.fret,
                        left_finger = a.leftFinger,
                        right_finger = a.rightFinger,
                        barre_group_id = a.barreGroupId,
                        hand_shape_id = a.handShapeId,
                        position = a.position,
                        is_hold = a.isHold,
                        is_slide = a.isSlide,
                        candidate_rank = c.rank,
                        total_cost = 0.0,
                        cost_breakdown = EMPTY_COST,
                        rule_violations = emptyList(),
                        user_modified = a.userModified,
                        algo_version = storedAlgo,
                    )
                },
            )
        }
        CachedDisplayFingering(
            fingering = FingeringResult(
                version = MODEL_VERSION,
                timeline_revision = timelineRevision,
                algo_version = storedAlgo,
                locked_note_ids = emptySet(),
                candidate_count = solutions.size,
                selected_candidate_rank = selectedRank,
                candidates = solutions,
                unsolvable = emptyList(),
            ),
            skippedLinearIndices = skipped,
            hit = true,
        )
    }.getOrNull()
}

private const val MAX_CACHED_ASSIGNMENTS = 200_000
private val EMPTY_COST = CostBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList())

/** 极简小端二进制：展示缓存是内部派生数据，不暴露给人或备份。 */
private class ByteSink {
    private var buf = ByteArray(64 * 1024)
    private var n = 0

    private fun grow(need: Int) {
        if (n + need <= buf.size) return
        var cap = buf.size.coerceAtLeast(64)
        while (cap < n + need) cap = cap shl 1
        buf = buf.copyOf(cap)
    }

    fun int(v: Int) {
        grow(4)
        buf[n++] = (v ushr 24).toByte(); buf[n++] = (v ushr 16).toByte()
        buf[n++] = (v ushr 8).toByte(); buf[n++] = v.toByte()
    }

    fun long(v: Long) { int((v ushr 32).toInt()); int(v.toInt()) }
    fun bool(v: Boolean) { grow(1); buf[n++] = if (v) 1 else 0 }
    fun ascii(s: String) { for (c in s) { grow(1); buf[n++] = c.code.toByte() } }
    fun string(s: String) {
        val b = s.encodeToByteArray()
        int(b.size); grow(b.size); b.copyInto(buf, n); n += b.size
    }
    fun optString(s: String?) { if (s == null) int(-1) else string(s) }

    fun finishChecksummed(): ByteArray {
        int(checksum(buf, n))
        return buf.copyOf(n)
    }
}

private fun checksum(b: ByteArray, length: Int): Int {
    var h = -2128831035 // FNV-1a offset basis
    for (i in 0 until length) h = (h xor (b[i].toInt() and 0xff)) * 16777619
    return h
}

private class ByteSource(private val b: ByteArray, private val end: Int = b.size) {
    private var p = 0
    fun int(): Int {
        require(p + 4 <= end) { "truncated int" }
        val v = ((b[p].toInt() and 0xff) shl 24) or ((b[p + 1].toInt() and 0xff) shl 16) or
            ((b[p + 2].toInt() and 0xff) shl 8) or (b[p + 3].toInt() and 0xff)
        p += 4
        return v
    }
    fun long(): Long = (int().toLong() shl 32) or (int().toLong() and 0xffffffffL)
    fun bool(): Boolean { require(p < end) { "truncated bool" }; return b[p++] != 0.toByte() }
    fun ascii(n: Int): String { require(n >= 0 && p + n <= end) { "truncated ascii" }; return b.copyOfRange(p, p + n).decodeToString().also { p += n } }
    fun string(): String { val n = int(); require(n in 0..end) { "bad string length" }; require(p + n <= end) { "truncated string" }; return b.copyOfRange(p, p + n).decodeToString().also { p += n } }
    fun optString(): String? { val n = int(); if (n == -1) return null; require(n in 0..end) { "bad opt string length" }; require(p + n <= end) { "truncated opt string" }; return b.copyOfRange(p, p + n).decodeToString().also { p += n } }
    fun finished(): Boolean = p == end
}
