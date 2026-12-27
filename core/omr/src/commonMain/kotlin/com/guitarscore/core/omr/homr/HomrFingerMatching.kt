/*
 * This file is part of the GuitarScore project.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.OmrUncircledFinger
import kotlin.math.abs

/**
 * 一个可供指法候选挂接的音符 token（T-0507 第 32 批）。
 *
 * `partIndex/measureIndex/start` 来自生成的 MusicXML：同一时刻（同小节同 start）的音符
 * 构成一个和弦/同时发声组。[voiceIndex]/[tokenIndex] 是 [HomrEncodedSymbol] 在
 * `voices` 里的下标，用于回填 [HomrUncircledFingerMatch]；`noteId` 与解析后的
 * MusicXML note_id 一致。
 */
internal data class HomrFingerNote(
    val voiceIndex: Int,
    val tokenIndex: Int,
    val noteId: String?,
    val partIndex: Int,
    val measureIndex: Int,
    val start: Int,
    val x: Double,
    val y: Double,
)

/** 一个候选挂到哪个音符（下标都是入参列表里的下标）。 */
internal data class HomrFingerAssignment(
    val candidateIndex: Int,
    val noteIndex: Int,
)

/**
 * 一个待挂接指法候选的位置（第 33 批）：[x]/[y] 是原图像素坐标，[pitch] 是该候选所在
 * 系统的线距。四种通道（圈号手指 L、圈号弦号 S、右手字母 R、未圈数字 U）都换算成
 * 这个形状后交给同一套和弦竖排挂接规则，避免每个通道各写一遍。
 */
internal data class HomrFingerPoint(
    val x: Double,
    val y: Double,
    val pitch: Double,
)

/**
 * 印刷未圈指法（0–4）到音符的挂接规则（T-0507 第 32 批，ADR-019）。
 *
 * 出版谱把一个和弦（或同一时刻不同声部）的多个指法**竖着叠在最高音上方**，
 * 纵向顺序与音符的纵向顺序（音高从高到低）一致，而同一列的候选 x 几乎相同。
 * 旧的「每个候选各自取横向最近、再取纵向最近」会把一列数字全部挂到最上面那个音
 * （GAPS 20 页：883 条挂接里 363 条误挂/值错的主因）。
 *
 * 规则：
 * 1. 先按 (part, 小节, start) 把音符分组成同时发声组；
 * 2. 候选若落在某组最高音上方（[MAX_STACK_ABOVE_PITCHES] 倍线距内、横向在
 *    [MAX_HORIZONTAL_PITCHES] 倍线距内），归到该组；
 * 3. 组内候选按 y 从上到下、音符按 y 从上到下**一一按序配对**；候选多于音符时
 *    多出来的保持「未挂接」候选（校对页仍显示计数，不会乱挂）；
 * 4. 不满足第 2 条的候选（例如排在谱表下方）退回旧的「横向最近、纵向最近」规则。
 *
 * 已知限制：检测只漏掉部分数字时，剩下的候选仍按从上到下的顺序配到最上面的音符
 * （OSMD 用天际线把数字贴在最上方符干/符梁之上，缺少的数字不留一列空位，
 * 仅凭几何无法判定缺的是哪一层）；这一部分只能靠提高数字召回降低。
 *
 * 第 39 批：解码器偶尔会把一个音符的 `start` 标错（甚至把邻小节的音符塞进本小节
 * 的 onset），同一 onset 组里因此混进横向很远的孤立音符。组内再按检测到的符头 x
 * 拆成「音符列」（列内相邻 x 差 ≤ [COLUMN_TOLERANCE_PITCHES] 倍线距），候选只和
 * 同一列的音符配对；只拆不并——把不同 onset 组按 x 合并的试验会让跨声部/跨谱表
 * 音符混进同一列，GAPS 20 页误挂反而增加（ADR-026）。
 */
internal object HomrFingerMatcher {
    /** 候选到音符的最大横向距离（× 线距）。 */
    const val MAX_HORIZONTAL_PITCHES: Double = 2.5

    /** 纵向叠加的数字可以离最高音多远（× 线距）；四音和弦实测约 8–11 倍。 */
    const val MAX_STACK_ABOVE_PITCHES: Double = 13.0

    /** 候选落在最高音「上方」的容差（× 线距），避免音符中心略高于数字的边界情况漏挂。 */
    const val STACK_TOP_MARGIN_PITCHES: Double = 0.5

    /** 退回旧规则时的纵向距离上限（× 线距）。 */
    const val MAX_VERTICAL_PITCHES: Double = 8.0

    /**
     * 同一 onset 组内把音符拆成「音符列」的 x 容差（× 线距）。和弦符头 x 几乎相同，
     * 被解码器标错 onset 的孤立音符则离本列很远；0.75 在 GAPS 20 页上与 0.5–1.0
     * 结果相同，且给二度错位的符头留了余量。
     */
    const val COLUMN_TOLERANCE_PITCHES: Double = 0.75

    private const val EPSILON = 1e-9

    fun match(
        candidates: List<OmrUncircledFinger>,
        notes: List<HomrFingerNote>,
        linePitchOf: (OmrUncircledFinger) -> Double,
        columnTolerancePx: Double = 0.0,
    ): List<HomrFingerAssignment> = match(
        candidates.map { HomrFingerPoint(it.centerX, it.centerY, linePitchOf(it)) },
        notes,
        columnTolerancePx,
    )

    /**
     * 通用入口：候选点与音符按 (part, 小节, start) 分组；`columnTolerancePx > 0` 时再把
     * 每个 onset 组内横向相隔超过容差的音符拆成独立的音符列（第 39 批）。组内候选与音符
     * 都按 y 从上到下一一配对；不满足「在组最高音上方」的候选退回旧的「横向最近、
     * 纵向最近」规则。返回的下标对应入参列表下标。
     */
    fun match(
        candidates: List<HomrFingerPoint>,
        notes: List<HomrFingerNote>,
        columnTolerancePx: Double = 0.0,
    ): List<HomrFingerAssignment> {
        if (candidates.isEmpty() || notes.isEmpty()) return emptyList()

        val groups = noteGroups(notes, columnTolerancePx)
        // 预计算每组的最高音，避免每个候选重复扫组内音符。
        val groupTop = DoubleArray(groups.size)
        for (gi in groups.indices) {
            var top = Double.MAX_VALUE
            for (i in groups[gi]) if (notes[i].y < top) top = notes[i].y
            groupTop[gi] = top
        }

        val byGroup = HashMap<Int, MutableList<Int>>()
        val fallback = ArrayList<Int>()
        for ((ci, c) in candidates.withIndex()) {
            val pitch = pitchOr(c.pitch)
            val dxLimit = MAX_HORIZONTAL_PITCHES * pitch
            var bestGroup: Int = -1
            var bestDx = Double.MAX_VALUE
            var bestTopDistance = Double.MAX_VALUE
            for (gi in groups.indices) {
                val topY = groupTop[gi]
                // 候选必须在组的最高音上方（含小容差），否则属于别的组（或谱表下方）。
                if (c.y > topY + STACK_TOP_MARGIN_PITCHES * pitch) continue
                if (c.y < topY - MAX_STACK_ABOVE_PITCHES * pitch) continue
                var dx = Double.MAX_VALUE
                for (i in groups[gi]) {
                    val d = abs(c.x - notes[i].x)
                    if (d < dx) dx = d
                }
                if (dx > dxLimit) continue
                val topDistance = abs(c.y - topY)
                if (dx < bestDx - EPSILON || (abs(dx - bestDx) <= EPSILON && topDistance < bestTopDistance)) {
                    bestGroup = gi
                    bestDx = dx
                    bestTopDistance = topDistance
                }
            }
            if (bestGroup >= 0) byGroup.getOrPut(bestGroup) { ArrayList() }.add(ci) else fallback.add(ci)
        }

        val result = ArrayList<HomrFingerAssignment>()
        for ((gi, candidateIndices) in byGroup) {
            val noteIndices = groups[gi].sortedWith(
                compareBy<Int>({ notes[it].y }, { notes[it].x }, { noteSequence(notes[it].noteId) }),
            )
            val orderedCandidates = candidateIndices.sortedWith(
                compareBy<Int>({ candidates[it].y }, { candidates[it].x }),
            )
            val paired = minOf(noteIndices.size, orderedCandidates.size)
            for (i in 0 until paired) {
                result += HomrFingerAssignment(orderedCandidates[i], noteIndices[i])
            }
        }

        // 谱表下方的候选（本语料 1461 条在音符上方、仅 9 条在下方）退回旧规则，
        // 保留对非 OSMD 风格谱（指法排在下方）的兼容。
        for (ci in fallback) {
            val c = candidates[ci]
            val pitch = pitchOr(c.pitch)
            var best = -1
            var bestDx = Double.MAX_VALUE
            var bestDy = Double.MAX_VALUE
            for (i in notes.indices) {
                val dx = abs(notes[i].x - c.x)
                if (dx > MAX_HORIZONTAL_PITCHES * pitch) continue
                val dy = abs(notes[i].y - c.y)
                if (dy > MAX_VERTICAL_PITCHES * pitch) continue
                if (dx < bestDx - EPSILON || (abs(dx - bestDx) <= EPSILON && dy < bestDy)) {
                    best = i
                    bestDx = dx
                    bestDy = dy
                }
            }
            if (best >= 0) result += HomrFingerAssignment(ci, best)
        }
        return result
    }

    /**
     * 先按 (part, 小节, start) 收集 onset 组；容差 > 0 时在组内按符头 x 排序并拆成列。
     * 列的顺序按 onset 组出现顺序、组内按 x 升序，保持候选/音符分组与结果顺序稳定。
     */
    private fun noteGroups(
        notes: List<HomrFingerNote>,
        columnTolerancePx: Double,
    ): List<MutableList<Int>> {
        val byOnset = LinkedHashMap<Triple<Int, Int, Int>, MutableList<Int>>()
        for (i in notes.indices) {
            val n = notes[i]
            byOnset.getOrPut(Triple(n.partIndex, n.measureIndex, n.start)) { ArrayList() }.add(i)
        }
        if (columnTolerancePx <= 0.0) return byOnset.values.toList()
        val columns = ArrayList<MutableList<Int>>(byOnset.size)
        for (indices in byOnset.values) {
            val sorted = indices.sortedWith(compareBy<Int>({ notes[it].x }, { notes[it].y }))
            var current = ArrayList<Int>()
            var lastX = Double.NaN
            for (i in sorted) {
                val x = notes[i].x
                if (current.isNotEmpty() && x - lastX > columnTolerancePx) {
                    columns.add(current)
                    current = ArrayList()
                }
                current.add(i)
                lastX = x
            }
            if (current.isNotEmpty()) columns.add(current)
        }
        return columns
    }

    private fun pitchOr(value: Double): Double = if (value > 0.0) value else 12.0

    /**
     * 第 35 批：两声部同度（同音高同时值）共用同一符头中心时 y/x 完全相同；按 note_id
     * 的序号（n{part}-{measure}-{seq} 的 seq）升序配对，与生成 MusicXML 的书写顺序一致，
     * 指法优先落到先写出的那个音上（GAPS g01 实测：不然会落到低音声部、判成误挂）。
     */
    private fun noteSequence(noteId: String?): Int =
        noteId?.substringAfterLast('-')?.toIntOrNull() ?: Int.MAX_VALUE
}
