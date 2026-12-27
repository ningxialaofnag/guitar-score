/*
 * This file is part of the GuitarScore project.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs

/**
 * 用检测到的符头位置校正音符 token 的位置（T-0507 第 35 批）。
 *
 * 解码器的 attention 位置（[HomrEncodedSymbol.coordinates]）是个别 token 会偏几十像素的
 * 回归输出：真实出版谱 GAPS g07 上 42 个音符里有 8 个 x 偏移 45–145 px（约 2–7 个线距），
 * 但 y 与音高大体正确；homr 参考实现同样如此，因为它的 MusicXML 不写这些坐标。本项目的
 * 指法挂接、校对 bbox 依赖它们，偏移会让指法挂到相邻音甚至相邻小节（g07：第二小节末的
 * i 被挂到第三小节首音）。
 *
 * 符头检测（[HomrNoteDetection.addNotesToStaffs]）已经给出每个符头的中心与线间位置
 * [HomrNote.position]。对同一五线谱，`position` 与音名全音阶步数 `d` 的差是常数（由谱号
 * 决定，例如 G2：`position = d - 29`，B4 在第三线 position 5）。因此可以：
 *
 * 1. 沿 token 顺序维护当前谱号，得到常数偏移；谱号缺失时退回用「所有谱号偏移里能配上
 *    最多音符的那个」，并要求命中率足够高；
 * 2. 对每个音符 token，在同 `position` 的未用符头里按 x 取离 token x 最近的一个；优先
 *    只用 x 不小于「上一个已配符头 x」的候选，避免同音高重复音把后面音符的符头抢走；
 *    多声部错位时退回不限制 x，但已用符头不再参与；
 * 3. 配不上的 token（该位置没有符头、或重叠太乱）保持原坐标。
 *
 * 只输出「符头中心」，不改 token 的 `coordinates`（homr 对照与 MusicXML 注释仍用原值）。
 * 只在单五线谱上启用：大谱表（10 线）的 position 还带上下谱表偏移，这里不处理。
 *
 * 第 42 批：符头 `position` 是「最近谱线 + 半线距取整」得到的整数；符头中心恰好落在两个
 * 位置中间时，几像素的检测噪声就能让它落到相邻位置（GAPS g06 的 E3 实测 -7 vs -6）。
 * 只对这类「取整边界附近」的符头（[HomrNote.positionAmbiguous]）允许 ±1 位置匹配；
 * 第 36 批对所有符头放宽 ±1 会让音符抢走相邻音高的符头，净收益为负已撤回。
 */
internal object HomrNoteheadAlignment {
    /** 谱号（不含 `_8vb` / `_8va` 八度后缀）→ `position - d` 的常数。 */
    internal val CLEF_OFFSETS: Map<String, Int> = mapOf(
        "clef_G1" to -31,
        "clef_G2" to -29,
        "clef_F3" to -19,
        "clef_F4" to -17,
        "clef_F5" to -15,
        "clef_C1" to -27,
        "clef_C2" to -25,
        "clef_C3" to -23,
        "clef_C4" to -21,
        "clef_C5" to -19,
    )

    private const val LETTERS = "CDEFGAB"

    /** 已经凑够的音符比例（谱号已知时低于此值才去尝试别的谱号偏移）。 */
    private const val TRUSTED_CLEF_MIN_FRACTION = 0.5

    /** 谱号未知时，最佳偏移至少要有这么高的命中率才采用。 */
    private const val GUESS_MIN_FRACTION = 0.75

    private const val GUESS_MIN_TOKENS = 3

    /** x 必须不小于上一个已配符头 x 的容差（× 线距）：同一和弦的多个符头 x 相同。 */
    private const val MONOTONIC_TOLERANCE_PITCHES = 0.25

    /**
     * 同位置、同 x 的第二个 token 复用已配符头的容差（× 线距）：两声部同度（unison）共用
     * 一个符头，检测到的符头只有一个。不复用会把第二个 token 推到下一个同音高符头
     * （往往是下一小节的），后面整串错位（GAPS g01 实测）。
     */
    private const val UNISON_REUSE_PITCHES = 1.0

    /**
     * 解码器 attention 与检测符头的最大允许距离（× 线距），第 40 批。
     *
     * GAPS 20 页实测：正确挂上指法的音里 attention 到符头的 x 偏移 p95=139 px（约 7 个线距），
     * 但序列里缺符头/多声部同度时，回退分支会抓「同 position 的下一个未用符头」——往往是
     * 下一小节甚至下一系统的同音高符头，偏移 400–1600 px。错误中心会把音符列拆错、把指法
     * 挂到别的时值的音上（g01 m10 B3 抢走 m11 的符头，g02 m1 八分音符 F3 跳到下一小节）。
     * 超过 8 个线距就不如保留解码器位置：离线用 GAPS 20 页模拟（同参数挂接器）U 挂对
     * 1536→1612、误挂 243→215，8.0 在 7.0–10.0 扫描里最好。
     */
    private const val MAX_ATTENTION_OFFSET_PITCHES = 8.0

    /** 符头位置是否接受：精确相等，或符头在取整边界附近时接受 ±1（第 42 批）。 */
    private fun acceptsPosition(note: HomrNote, target: Int): Boolean {
        if (note.position == target) return true
        return note.positionAmbiguous && abs(note.position - target) == 1
    }

    class Result(
        /** 入参 symbols 下标 → 符头中心（与入参 `coordinates` 同一坐标系）。 */
        val centers: Map<Int, HomrPoint>,
        /** 解出的谱号；没见到谱号且未猜出时为 null。 */
        val clef: String?,
    )

    /** 去掉八度后缀：`clef_G2_8vb` → `clef_G2`。 */
    fun baseClef(clef: String): String = clef.removeSuffix("_8vb").removeSuffix("_8va")

    /** 音名 → 全音阶步数（C0 = 0，B9 最大）；不是「字母+数字」的音名返回 null。 */
    fun diatonicStep(pitch: String): Int? {
        if (pitch.length != 2) return null
        val octave = pitch[1]
        if (!octave.isDigit()) return null
        val letter = LETTERS.indexOf(pitch[0])
        if (letter < 0) return null
        return octave.digitToInt() * 7 + letter
    }

    /** 谱号 → `position - d` 常数；未知或 TAB 谱号返回 null。 */
    fun clefOffset(clef: String?): Int? {
        if (clef == null) return null
        return CLEF_OFFSETS[baseClef(clef)]
    }

    /**
     * 给 [symbols] 里的音符 token 配符头。
     *
     * @param symbols 一个五线谱的 token 序列（顺序即阅读/发声顺序，同 homr 解码顺序）
     * @param notes 该谱表检测到的符头，中心与 [HomrEncodedSymbol.coordinates] 同一坐标系
     * @param inheritedClef 该谱表开头生效的谱号（上一谱表继承下来的）；为 null 时只看本谱表
     * @param linePitch 线距，用于「同一和弦同 x」的容差
     */
    fun align(
        symbols: List<HomrEncodedSymbol>,
        notes: List<HomrNote>,
        inheritedClef: String?,
        linePitch: Double,
    ): Result {
        if (symbols.isEmpty() || notes.isEmpty()) return Result(emptyMap(), inheritedClef)

        var currentClef = inheritedClef?.takeIf { baseClef(it).startsWith("clef_") }
        val tokens = ArrayList<Token>()
        for ((index, symbol) in symbols.withIndex()) {
            if (symbol.rhythm.startsWith("clef_")) {
                currentClef = symbol.rhythm
                continue
            }
            if (!symbol.rhythm.startsWith("note")) continue
            val c = symbol.coordinates ?: continue
            val d = diatonicStep(symbol.pitch) ?: continue
            tokens += Token(index, c.first.toDouble(), c.second.toDouble(), d)
        }
        if (tokens.isEmpty()) return Result(emptyMap(), currentClef)

        val tolerance = abs(linePitch) * MONOTONIC_TOLERANCE_PITCHES
        val clefOffset = clefOffset(currentClef)

        fun evaluate(offset: Int): Map<Int, HomrPoint> {
            val used = BooleanArray(notes.size)
            val centers = HashMap<Int, HomrPoint>()
            var lastX = Double.NEGATIVE_INFINITY
            val maxOffset = abs(linePitch) * MAX_ATTENTION_OFFSET_PITCHES
            for (t in tokens) {
                val target = t.diatonic + offset
                // 两声部同度共用一个符头：同位置、同 x 已用过的符头直接复用，不消耗新符头。
                var reused = -1
                var bestReuseScore = Double.MAX_VALUE
                val reuseLimit = abs(linePitch) * UNISON_REUSE_PITCHES
                for ((i, n) in notes.withIndex()) {
                    if (!used[i] || !acceptsPosition(n, target)) continue
                    val dx = abs(n.center.x - t.x)
                    if (dx <= reuseLimit && dx < bestReuseScore) {
                        bestReuseScore = dx
                        reused = i
                    }
                }
                if (reused >= 0) {
                    centers[t.symbolIndex] = notes[reused].center
                    continue
                }
                var best = -1
                var bestScore = Double.MAX_VALUE
                // 先只看 x 不小于上一符头的候选；同和弦多个符头 x 相同（带容差）。
                for ((i, n) in notes.withIndex()) {
                    if (used[i] || !acceptsPosition(n, target)) continue
                    if (n.center.x < lastX - tolerance) continue
                    val dx = abs(n.center.x - t.x)
                    val dy = abs(n.center.y - t.y)
                    if (dx > maxOffset || dy > maxOffset) continue
                    // x 优先；x 几乎相同（同音高的和弦内重复）时看 y。
                    val score = dx * 1000.0 + dy
                    if (score < bestScore) {
                        bestScore = score
                        best = i
                    }
                }
                if (best < 0) {
                    // 多声部错位时同谱表内 x 可以不单调：退回不限 x，仍排除已用符头。
                    for ((i, n) in notes.withIndex()) {
                        if (used[i] || !acceptsPosition(n, target)) continue
                        val dx = abs(n.center.x - t.x)
                        val dy = abs(n.center.y - t.y)
                        if (dx > maxOffset || dy > maxOffset) continue
                        val score = dx * 1000.0 + dy
                        if (score < bestScore) {
                            bestScore = score
                            best = i
                        }
                    }
                }
                if (best >= 0) {
                    used[best] = true
                    val n = notes[best]
                    centers[t.symbolIndex] = n.center
                    if (n.center.x > lastX) lastX = n.center.x
                }
            }
            return centers
        }

        var chosen: Map<Int, HomrPoint>? = null
        if (clefOffset != null) {
            val centers = evaluate(clefOffset)
            if (centers.size >= maxOf(1, (tokens.size * TRUSTED_CLEF_MIN_FRACTION).toInt())) {
                chosen = centers
            }
        }
        if (chosen == null) {
            var bestOffset: Int? = null
            var bestCenters: Map<Int, HomrPoint>? = null
            for (offset in CLEF_OFFSETS.values.distinct()) {
                val centers = evaluate(offset)
                if (bestCenters == null || centers.size > bestCenters.size) {
                    bestCenters = centers
                    bestOffset = offset
                }
            }
            val best = bestCenters
            if (best != null && best.size >= GUESS_MIN_TOKENS &&
                best.size >= (tokens.size * GUESS_MIN_FRACTION).toInt()
            ) {
                chosen = best
            }
        }
        return Result(chosen ?: emptyMap(), currentClef)
    }

    private class Token(
        val symbolIndex: Int,
        val x: Double,
        val y: Double,
        val diatonic: Int,
    )
}
