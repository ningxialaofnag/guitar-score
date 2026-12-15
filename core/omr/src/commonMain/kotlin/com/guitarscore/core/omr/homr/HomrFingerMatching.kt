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

    private const val EPSILON = 1e-9

    fun match(
        candidates: List<OmrUncircledFinger>,
        notes: List<HomrFingerNote>,
        linePitchOf: (OmrUncircledFinger) -> Double,
    ): List<HomrFingerAssignment> = match(
        candidates.map { HomrFingerPoint(it.centerX, it.centerY, linePitchOf(it)) },
        notes,
    )

    /**
     * 通用入口：候选点与音符按 (part, 小节, start) 分组，组内候选与音符都按 y 从上到下
     * 一一配对；不满足「在组最高音上方」的候选退回旧的「横向最近、纵向最近」规则。
     * 返回的下标对应入参列表下标。
     */
    fun match(
        candidates: List<HomrFingerPoint>,
        notes: List<HomrFingerNote>,
    ): List<HomrFingerAssignment> {
        if (candidates.isEmpty() || notes.isEmpty()) return emptyList()

        val groups = LinkedHashMap<Triple<Int, Int, Int>, MutableList<Int>>()
        for (i in notes.indices) {
            val n = notes[i]
            val key = Triple(n.partIndex, n.measureIndex, n.start)
            groups.getOrPut(key) { ArrayList() }.add(i)
        }
        // 预计算每组的最高音与横向最左/最右，避免每个候选重复扫组内音符。
        val groupInfo = groups.mapValues { (_, indices) ->
            var top = Double.MAX_VALUE
            for (i in indices) if (notes[i].y < top) top = notes[i].y
            top
        }

        val byGroup = HashMap<Triple<Int, Int, Int>, MutableList<Int>>()
        val fallback = ArrayList<Int>()
        for ((ci, c) in candidates.withIndex()) {
            val pitch = pitchOr(c.pitch)
            val dxLimit = MAX_HORIZONTAL_PITCHES * pitch
            var bestKey: Triple<Int, Int, Int>? = null
            var bestDx = Double.MAX_VALUE
            var bestTopDistance = Double.MAX_VALUE
            for ((key, indices) in groups) {
                val topY = groupInfo.getValue(key)
                // 候选必须在组的最高音上方（含小容差），否则属于别的组（或谱表下方）。
                if (c.y > topY + STACK_TOP_MARGIN_PITCHES * pitch) continue
                if (c.y < topY - MAX_STACK_ABOVE_PITCHES * pitch) continue
                var dx = Double.MAX_VALUE
                for (i in indices) {
                    val d = abs(c.x - notes[i].x)
                    if (d < dx) dx = d
                }
                if (dx > dxLimit) continue
                val topDistance = abs(c.y - topY)
                if (dx < bestDx - EPSILON || (abs(dx - bestDx) <= EPSILON && topDistance < bestTopDistance)) {
                    bestKey = key
                    bestDx = dx
                    bestTopDistance = topDistance
                }
            }
            if (bestKey != null) byGroup.getOrPut(bestKey) { ArrayList() }.add(ci) else fallback.add(ci)
        }

        val result = ArrayList<HomrFingerAssignment>()
        for ((key, candidateIndices) in byGroup) {
            val noteIndices = groups.getValue(key).sortedWith(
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

    private fun pitchOr(value: Double): Double = if (value > 0.0) value else 12.0

    /**
     * 第 35 批：两声部同度（同音高同时值）共用同一符头中心时 y/x 完全相同；按 note_id
     * 的序号（n{part}-{measure}-{seq} 的 seq）升序配对，与生成 MusicXML 的书写顺序一致，
     * 指法优先落到先写出的那个音上（GAPS g01 实测：不然会落到低音声部、判成误挂）。
     */
    private fun noteSequence(noteId: String?): Int =
        noteId?.substringAfterLast('-')?.toIntOrNull() ?: Int.MAX_VALUE
}
