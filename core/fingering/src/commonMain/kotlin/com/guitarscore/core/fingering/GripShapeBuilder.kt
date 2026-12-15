package com.guitarscore.core.fingering

/**
 * 「握把（grip）手型」构造器——N-20 剩余缺漏的根因修复（T-0203 后续）。
 *
 * ## 为什么需要握把
 *
 * 原有手型（[HandShape]）只描述**本事件真正发声**的音。分解和弦（琶音）里每个事件只有
 * 一个音，模型就以为左手每次都只有一根手指在弦上：于是单音事件的手指由局部规则决定
 * （自然手指 / 食指锚定），拿不到「按着 Am 和弦不动、⓷ 留在 3 弦 2 品」这种真实演奏。
 *
 * 握把把一段连续事件（同一小节、至多 [DEFAULT_MAX_STEPS] 步、音高种类至多
 * [DEFAULT_MAX_PITCHES] 个）合起来看成一个和弦 [HandShape]：
 *
 * - 每个**不同音高**在握把里只有一个落位（同一根弦、同一个品、同一根手指）；
 * - 每个事件的手型 = 该事件真正发声的音的落位（noteIndex 0..m-1）
 *   + 握把里其余落位作为**静默按弦**追加在后面（noteIndex m 起）；
 * - 这样后续事件直接复用握把的手指，[SoftCostModel] 的保留指与常用指型代价自然生效
 *   （指头不用松开重按、标准指型命中）。
 *
 * ## 窗口怎么切
 *
 * 从区间起点贪心向后延伸：每加一个事件，就把窗口内所有不同音高交给
 * [HandShapeEnumerator] 枚举一次；枚举为空（同一根弦两个品、超过 4 指跨度、同事件
 * 重复同音等）就停在上一个可行情景。窗口**不跨小节**，长度至少 [DEFAULT_MIN_STEPS] 步，
 * 否则不产生握把（两个任意相邻音几乎总能凑成一个「和弦」，那不是握把而是过拟合）。
 *
 * ## 已知边界
 *
 * - 同一事件里出现两个相同音高（同度齐奏）时无法只用一个握把落位表示 → 该窗口到此为止；
 * - 固定落位（`forced_placements`）按音高求交集：同一音高的不同事件要求不同落位时该窗口
 *   不可行；
 * - 握把不改变延音/连音的合法性，那仍由束搜索的 [Augmented] 增强与硬约束负责。
 */
internal class GripShapeBuilder(
    private val shapeEnumerator: HandShapeEnumerator = HandShapeEnumerator(),
    private val candidateEnumerator: FretCandidateEnumerator = FretCandidateEnumerator(),
) {

    /**
     * 一次划分出的握把窗口。
     *
     * @property firstStep 窗口第一个事件下标（含）。
     * @property lastStep 窗口最后一个事件下标（含）。
     * @property gripShapes 该窗口全部可行握把（按音高分组枚举；可能很多，调用方按代价截断）。
     */
    data class Window(
        val firstStep: Int,
        val lastStep: Int,
        val pitches: List<Int>,
        val gripShapes: List<HandShape>,
    )

    /**
     * 把 [range] 切成握把窗口（调用方按窗口排序握把、只保留少数几个再构建事件手型）。
     *
     * 返回的窗口不会重叠，长度在 [DEFAULT_MIN_STEPS]..[DEFAULT_MAX_STEPS] 之间，
     * 不跨小节；每个窗口带它的不同音高列表与全部可行握把。
     */
    fun windows(
        chords: List<FingeringChord>,
        range: IntRange,
        forcedPlacements: Map<String, ForcedPlacement> = emptyMap(),
    ): List<Window> {
        require(range.first >= 0 && range.last < chords.size) {
            "求解区间越界：$range，事件数 ${chords.size}"
        }
        if (range.isEmpty()) return emptyList()
        val out = ArrayList<Window>()
        var start = range.first
        while (start <= range.last) {
            val window = detectWindow(chords, start, range, forcedPlacements)
            if (window == null) {
                start += 1
                continue
            }
            out += window
            start = window.lastStep + 1
        }
        return out
    }

    /**
     * 从 [start] 起找最长「合格」握把窗口：同小节、至多 [DEFAULT_MAX_STEPS] 步、音高种类
     * 至多 [DEFAULT_MAX_PITCHES] 个、可枚举出握把，且最优握把满足「食指锚定（anchor=0）+
     * 把位 ≤ 6」（超出说明窗口被某个需要换把的旋律音拖走了，如 Bm 和弦 + 1 弦 7 品）。
     *
     * 不合格的终点一旦出现就停止延伸（窗口停在上一个合格终点）；长度不足
     * [DEFAULT_MIN_STEPS] 步且窗口里没有多音事件的候选直接丢弃。
     */
    private fun detectWindow(
        chords: List<FingeringChord>,
        start: Int,
        range: IntRange,
        forcedPlacements: Map<String, ForcedPlacement>,
    ): Window? {
        val measure = chords[start].measureIndex
        var chosenEnd = -1
        var chosenShapes: List<HandShape> = emptyList()
        var chosenRank: List<Int> = emptyList()
        var end = start
        while (end <= range.last && end - start < DEFAULT_MAX_STEPS) {
            if (chords[end].measureIndex != measure) break
            val groups = pitchGroups(chords, start, end, forcedPlacements) ?: break
            val shapes = shapeEnumerator.enumerate(groups)
            if (shapes.isEmpty()) break
            val length = end - start + 1
            val hasChord = (start..end).any { chords[it].notes.size > 1 }
            if (length >= DEFAULT_MIN_STEPS || (length >= 2 && hasChord)) {
                val rank = bestGripRank(shapes)
                val compare = if (chosenRank.isEmpty()) -1 else compareRanks(rank, chosenRank)
                if (compare < 0 || (compare == 0 && end > chosenEnd)) {
                    chosenEnd = end
                    chosenShapes = shapes
                    chosenRank = rank
                }
            }
            end += 1
        }
        if (chosenEnd < 0) return null
        return Window(start, chosenEnd, pitchesOf(chords, start, chosenEnd), chosenShapes)
    }

    /** 窗口中手指数最少、把位最舒服的握把的经典代价（越小越好）。 */
    private fun bestGripRank(shapes: List<HandShape>): List<Int> {
        var best: List<Int>? = null
        for (shape in shapes) {
            val rank = gripRank(shape)
            if (best == null || compareRanks(rank, best) < 0) best = rank
        }
        return best ?: emptyList()
    }

    /**
     * 握把的经典代价：食指锚定偏差 → **把位绝对值**（越小越经典）→ 伸展。
     *
     * 这里比把位绝对值而不是「超出 4 品的部分」：窗口终点按这个量选最小、相同再取最长。
     * 把「超出免费区间的扣分」当键时，position 4 与 position 1 同分，会被更长但把位更高
     * 的窗口拖走（例如开放 E 小调 + 1 弦 7 品被并成一个 4 把位握把）。
     */
    internal fun gripRank(shape: HandShape): List<Int> = listOf(
        anchorPenalty(shape),
        shape.position,
        shape.maxStretch,
    )

    private fun compareRanks(a: List<Int>, b: List<Int>): Int {
        for (index in a.indices) {
            val diff = a[index].compareTo(b[index])
            if (diff != 0) return diff
        }
        return 0
    }

    private fun anchorPenalty(shape: HandShape): Int {
        if (shape.stops.isEmpty()) return 0
        return maxOf(0, shape.stops.minOf { it.fret } - shape.position)
    }

    /** 窗口内不同音高（按首次出现顺序去重）。 */
    private fun pitchesOf(chords: List<FingeringChord>, first: Int, last: Int): List<Int> {
        val pitches = LinkedHashSet<Int>()
        for (step in first..last) for (note in chords[step].notes) pitches += note.midi
        return pitches.toList()
    }

    /**
     * 每个不同音高的候选组；任何不可行情景返回 null。
     *
     * 同一事件里出现两个相同音高（同度齐奏）无法只用一个落位表示 → null；
     * 同一音高在不同事件里出现时取它们固定落位的交集。
     */
    private fun pitchGroups(
        chords: List<FingeringChord>,
        first: Int,
        last: Int,
        forcedPlacements: Map<String, ForcedPlacement>,
    ): List<List<FretCandidate>>? {
        val pitches = pitchesOf(chords, first, last)
        if (pitches.size > DEFAULT_MAX_PITCHES) return null
        val groups = ArrayList<List<FretCandidate>>(pitches.size)
        for (pitch in pitches) {
            val forced = ArrayList<ForcedPlacement>()
            for (step in first..last) {
                val chord = chords[step]
                val samePitch = chord.notes.count { it.midi == pitch }
                if (samePitch > 1) return null
                val note = chord.notes.firstOrNull { it.midi == pitch } ?: continue
                forcedPlacements[note.noteId]?.let { forced += it }
            }
            var candidates = candidateEnumerator.enumerate(pitch)
            if (forced.isNotEmpty()) {
                candidates = candidates.filter { candidate ->
                    forced.all {
                        it.stringNumber == candidate.stringNumber && it.fret == candidate.fret
                    }
                }
            }
            if (candidates.isEmpty()) return null
            groups += candidates
        }
        return groups
    }

    /**
     * 把一个握把限制到某个事件：发声落位按事件内音的顺序放在 noteIndex 0..m-1，
     * 握把里其余落位作为静默按弦追加在后面。构造失败（理论上不会）或音不在握把里
     * 返回 null。
     */
    fun eventShape(
        chord: FingeringChord,
        grip: HandShape,
        pitches: List<Int>,
    ): HandShape? {
        val placements = ArrayList<FingerPlacement>(grip.placements.size)
        val sounding = ArrayList<FingerPlacement>(chord.notes.size)
        for (noteIndex in chord.notes.indices) {
            val pitch = chord.notes[noteIndex].midi
            val pitchIndex = pitches.indexOf(pitch)
            if (pitchIndex < 0) return null
            val placement = grip.placementFor(pitchIndex) ?: return null
            sounding += FingerPlacement(noteIndex, placement.candidate, placement.finger)
        }
        placements += sounding
        var nextIndex = chord.notes.size
        val usedStrings = sounding.map { it.stringNumber }.toSet()
        for (pitchIndex in pitches.indices) {
            val placement = grip.placementFor(pitchIndex) ?: continue
            if (placement.stringNumber in usedStrings) continue
            placements += FingerPlacement(nextIndex, placement.candidate, placement.finger)
            nextIndex += 1
        }
        return try {
            HandShape(placements)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        /** 握把窗口最多包含的事件数（步数）。 */
        const val DEFAULT_MAX_STEPS: Int = 8

        /** 握把窗口最多包含的不同音高数（[HandShapeEnumerator] 同刻最多 6 个音）。 */
        const val DEFAULT_MAX_PITCHES: Int = 6

        /** 握把窗口至少包含的事件数：两个任意相邻音几乎总能拼成形状，不算握把。 */
        const val DEFAULT_MIN_STEPS: Int = 3

        /** 「经典把位」的免费区间上限（与束搜索的 CLASSIC_FREE_POSITION 同口径）。 */
        const val CLASSIC_FREE_POSITION: Int = 4

        /** 握把允许的最高把位扣分：把位 ≤ 6（4 + 2）。再高说明被需要换把的旋律音拖走。 */
        const val MAX_GRIP_POSITION_PENALTY: Int = 2
    }
}
