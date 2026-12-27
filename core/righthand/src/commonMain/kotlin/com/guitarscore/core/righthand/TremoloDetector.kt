package com.guitarscore.core.righthand

/**
 * 轮指（tremolo）识别参数。
 *
 * ## 古典吉他里的轮指是什么
 *
 * 轮指是「同一根弦上同一个音被快速反复拨响、听成一个持续音」的马达程序。最常见的
 * 形态是**低音交给 p、旋律音由 a-m-i 轮流拨**：一拍四个音写起来就是
 * `p-a-m-i`——这就是所谓「p-a-m-i 经典轮指型」的来历。它其实是**两件事的组合**：
 * 拇指在拍点负责低音（p），自由指在旋律弦上转 a-m-i 循环。本模块按这个拆法实现：
 * [melodyCycle] 只描述**旋律弦上的循环**，低音的 p 由分工表自然给出。
 *
 * 19 世纪也流行把旋律音本身交给 p 的 `p-a-m-i`（拇指也弹旋律），要那种音色时把
 * [melodyCycle] 传成 `[p, a, m, i]` 即可；但注意分工表给 p 在高音弦的代价很高
 * （0.95），要靠 [RightHandWeights.tremolo] 把它压回来——默认权重下不保证能压过，
 * 这是本卡明确的已知限制（见交付汇报）。
 *
 * @property minStrokesPerBeat 判定「快」的门槛：相邻两次旋律音之间至少每秒拍有这么多
 *   个音。**这是轮指识别最关键的参数**——轮指的本质是「一拍里塞三个以上同音」，
 *   而不是「间隔小于某个毫秒数」。用拍做单位，60 BPM 的 16 分（250 ms）与
 *   120 BPM 的 16 分（125 ms）会得到一致判定；如果写死毫秒阈值，慢速的
 *   Recuerdos 式轮指会被漏掉，而快速曲目里的八分重复音会被误判。
 *   默认 3.0：一拍三音才是轮指，一拍两音是交替。
 * @property minRepeats 一个轮指段至少要有几个同音。默认 3 = 刚好一个 a-m-i 循环；
 *   设成 2 就会把「一次交替」误认成轮指，所以下限是 3。
 * @property melodyCycle 旋律弦上的循环。默认 `[a, m, i]`（现代主流）。
 * @property maxMelodyString 旋律音只能出现在这几根弦以内（含）。默认 3：
 *   低音弦上的快速重复是「持续低音」不是轮指。
 */
data class TremoloSettings(
    val minStrokesPerBeat: Double = 3.0,
    val minRepeats: Int = 3,
    val melodyCycle: List<RightHandFinger> = listOf(
        RightHandFinger.A,
        RightHandFinger.M,
        RightHandFinger.I,
    ),
    val maxMelodyString: Int = 3,
) {

    init {
        require(minStrokesPerBeat > 0.0) { "每拍最少音数必须 > 0：$minStrokesPerBeat" }
        require(minRepeats >= 3) {
            "轮指至少要 3 个同音（一个完整 a-m-i 循环）；$minRepeats 会把普通交替误判成轮指"
        }
        require(melodyCycle.isNotEmpty()) { "轮指循环不能为空" }
        require(melodyCycle.size == melodyCycle.toSet().size) { "轮指循环里手指不能重复：$melodyCycle" }
        require(maxMelodyString in 1..6) { "旋律弦上限必须在 1..6：$maxMelodyString" }
    }

    /** 判定「快」的绝对毫秒阈值，由速度换算出来。 */
    fun maxInterOnsetMs(tempoBpm: Double): Double = (60_000.0 / tempoBpm) / minStrokesPerBeat
}

/**
 * 一段被识别出来的轮指。
 *
 * @property fromStrokeIndex 段内第一个旋律音所在事件下标（含）。
 * @property toStrokeIndex 段内最后一个旋律音所在事件下标（含）。
 * @property melodyStrokeIndices 段内每个旋律音所在的事件下标，升序。
 * @property melodyString 旋律音所在的弦。
 * @property melodyFret 旋律音的品位（同弦同品 = 同音高）。
 * @property pitchMidi 旋律音高。
 * @property cycle 本段采用的循环。
 * @property reason 为什么判成轮指（人话，进报告/UI）。
 */
data class TremoloSegment(
    val fromStrokeIndex: Int,
    val toStrokeIndex: Int,
    val melodyStrokeIndices: List<Int>,
    val melodyString: Int,
    val melodyFret: Int,
    val pitchMidi: Int,
    val cycle: List<RightHandFinger>,
    val reason: String,
) {

    init {
        require(melodyStrokeIndices.size >= 2) { "轮指段至少要有 2 个旋律音：$melodyStrokeIndices" }
        require(melodyStrokeIndices == melodyStrokeIndices.sorted()) {
            "旋律音下标必须升序：$melodyStrokeIndices"
        }
    }

    /** 段里旋律音被拨了几次。 */
    val repeatCount: Int get() = melodyStrokeIndices.size
}

/**
 * 某个事件里的某个音被判定为「轮指段的旋律音」。
 *
 * @property segmentIndex 属于 [TremoloDetection.segments] 的哪个下标。
 * @property noteIndex 它在 `RightHandStroke.notes` 里的下标。
 */
data class MelodyMark(val segmentIndex: Int, val noteIndex: Int)

/**
 * 轮指识别的结果。
 *
 * @property segments 识别出的段，按起始事件升序、互不重叠。
 * @property marks 事件下标 → 旋律音标记。算法用它在枚举指法时把旋律音限制到循环内的手指。
 */
data class TremoloDetection(
    val segments: List<TremoloSegment>,
    val marks: Map<Int, MelodyMark>,
) {

    /** 第 [strokeIndex] 个事件是不是轮指段的旋律音，是则返回标记。 */
    fun markOf(strokeIndex: Int): MelodyMark? = marks[strokeIndex]

    /** 轮指音占全部音的比例，用于报告「识别了多少」。 */
    fun tremoloNoteCount(strokes: List<RightHandStroke>): Int = marks.size
}

/**
 * 轮指识别（T-0204）。
 *
 * ## 识别条件（全部满足才算）
 *
 * 记旋律候选音为 `(弦 s, 品 f)`：设它在事件 `t` 里出现，且是**该事件里最高的音**。
 * 一组出现 `t1 < t2 < ... < tn` 构成轮指段，当且仅当：
 *
 * 1. **同弦同品**：`s`、`f` 完全相同——同一个音反复，不是音阶。
 * 2. **弦号 ≤ [TremoloSettings.maxMelodyString]**：旋律在细弦上。低音弦快速重复是
 *    「持续低音」（ostinato），用 p 连击，不是轮指。
 * 3. **一拍至少 [TremoloSettings.minStrokesPerBeat] 个**：`t(i+1) - t(i) ≤ 一拍 / 3`
 *    （默认）。这条把「速度」换算成拍，见 [TremoloSettings.minStrokesPerBeat] 的论证。
 * 4. **中间只有伴奏**：`t(i)` 与 `t(i+1)` 之间的**每一个**事件，所有音的
 *    音高都**低于**旋律音。只要中间出现一个音高不低于旋律音的音，段就断开
 *    ——旋律换了，或者进了和弦织体。
 * 5. **至少 [TremoloSettings.minRepeats] 次**：默认 3，刚好一个 a-m-i 循环。
 *    2 次同音是「一次交替」，不是轮指。
 * 6. **至少有一次是单音事件**：排除「快速重复的双音和弦」这种纸面形态
 *    （那种织体里 a-m-i 循环没有意义）。这是防过度识别的主要闸门。
 *
 * ## 明确不识别的东西（负例见 `TremoloDetectionTest`）
 *
 * - **颤音（trill）**：两个音高交替，条件 1 不成立。
 * - **慢速重复音**（四分/八分重复）：条件 3 不成立。
 * - **低音持续音**：条件 2 不成立。
 * - **快速重复的双音和弦**：条件 6 不成立。
 * - **分解和弦里的往返音型**（1-2-1-2…）：中间的音不都低于旋律音（条件 4），或者
 *   音高本身在变（条件 1）。
 *
 * 换句话说：**轮指要求「同一个音被反复拨、中间只有更低的东西」**，这是它和
 * 「快速交替」「琶音」唯一可靠的区分点。
 */
internal class TremoloDetector(private val settings: TremoloSettings = TremoloSettings()) {

    fun detect(input: RightHandInput): TremoloDetection {
        val strokes = input.strokes
        if (strokes.size < settings.minRepeats) return TremoloDetection(emptyList(), emptyMap())
        val maxIoi = settings.maxInterOnsetMs(input.tempoBpm)

        // 候选键：(弦, 品)。按出现顺序收集「该音是事件最高音」的事件下标。
        val occurrences = LinkedHashMap<Pair<Int, Int>, MutableList<Int>>()
        for ((strokeIndex, stroke) in strokes.withIndex()) {
            val highest = stroke.highestPitch
            for (note in stroke.notes) {
                if (note.stringNumber > settings.maxMelodyString) continue
                if (note.pitchMidi != highest) continue
                occurrences.getOrPut(note.stringNumber to note.fret) { mutableListOf() }
                    .add(strokeIndex)
            }
        }

        val candidates = ArrayList<TremoloSegment>()
        for ((key, indices) in occurrences) {
            if (indices.size < settings.minRepeats) continue
            candidates += runsOf(key, indices, strokes, maxIoi)
        }

        // 多组候选可能覆盖同一个事件（同一事件里两个音并列最高）：按「起点早、段更长」
        // 贪心选互不重叠的段。段不会共享旋律音，因为一个事件只有一个最高音被选中。
        candidates.sortWith(
            compareBy<TremoloSegment> { it.fromStrokeIndex }
                .thenByDescending { it.melodyStrokeIndices.size }
                .thenBy { it.melodyString }
                .thenBy { it.melodyFret },
        )
        val selected = ArrayList<TremoloSegment>()
        val usedStrokes = HashSet<Int>()
        for (candidate in candidates) {
            if (candidate.melodyStrokeIndices.any { it in usedStrokes }) continue
            selected += candidate
            usedStrokes += candidate.melodyStrokeIndices
        }
        selected.sortBy { it.fromStrokeIndex }

        val marks = HashMap<Int, MelodyMark>()
        for ((segmentIndex, segment) in selected.withIndex()) {
            for (strokeIndex in segment.melodyStrokeIndices) {
                val noteIndex = strokes[strokeIndex].notes.indexOfFirst {
                    it.stringNumber == segment.melodyString && it.fret == segment.melodyFret
                }
                if (noteIndex >= 0) marks[strokeIndex] = MelodyMark(segmentIndex, noteIndex)
            }
        }
        return TremoloDetection(selected, marks)
    }

    /** 把一个候选键的出现序列切成若干满足条件的连续段。 */
    private fun runsOf(
        key: Pair<Int, Int>,
        indices: List<Int>,
        strokes: List<RightHandStroke>,
        maxIoiMs: Double,
    ): List<TremoloSegment> {
        val segments = ArrayList<TremoloSegment>()
        var start = 0
        while (start < indices.size) {
            var end = start
            while (end + 1 < indices.size) {
                val from = indices[end]
                val to = indices[end + 1]
                if (strokes[to].onsetMs - strokes[from].onsetMs > maxIoiMs + TIME_EPSILON_MS) break
                if (!onlyAccompanimentBetween(strokes, from, to, key)) break
                end++
            }
            val run = indices.subList(start, end + 1)
            if (run.size >= settings.minRepeats && run.any { strokes[it].notes.size == 1 }) {
                segments += buildSegment(key, run.toList(), strokes)
            }
            start = end + 1
        }
        return segments
    }

    /** `from` 与 `to` 之间的事件必须全是严格更低的音（伴奏）。 */
    private fun onlyAccompanimentBetween(
        strokes: List<RightHandStroke>,
        from: Int,
        to: Int,
        key: Pair<Int, Int>,
    ): Boolean {
        val melodyPitch = melodyPitchOf(strokes[from], key) ?: return false
        for (index in from + 1 until to) {
            for (note in strokes[index].notes) {
                if (note.pitchMidi >= melodyPitch) return false
            }
        }
        return true
    }

    private fun melodyPitchOf(stroke: RightHandStroke, key: Pair<Int, Int>): Int? =
        stroke.notes.firstOrNull { it.stringNumber == key.first && it.fret == key.second }?.pitchMidi

    private fun buildSegment(
        key: Pair<Int, Int>,
        run: List<Int>,
        strokes: List<RightHandStroke>,
    ): TremoloSegment {
        val pitch = melodyPitchOf(strokes[run.first()], key) ?: 0
        val reason = buildString {
            append("同一根弦（${key.first}）同一个音（${key.second} 品）")
            append("连续 ${run.size} 次快速反复，中间只有更低的伴奏音")
        }
        return TremoloSegment(
            fromStrokeIndex = run.first(),
            toStrokeIndex = run.last(),
            melodyStrokeIndices = run,
            melodyString = key.first,
            melodyFret = key.second,
            pitchMidi = pitch,
            cycle = settings.melodyCycle,
            reason = reason,
        )
    }

    companion object {
        /** 时间比较的浮点容差（毫秒）。 */
        const val TIME_EPSILON_MS: Double = 1e-6
    }
}
