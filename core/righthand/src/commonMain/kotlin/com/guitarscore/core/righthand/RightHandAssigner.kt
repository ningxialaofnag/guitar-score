package com.guitarscore.core.righthand

/**
 * 右手手指分配的动态规划（T-0204）。
 *
 * ## 为什么是 DP，而不是「规则表 + 局部修」或「束搜索」
 *
 * ### 1. 规则表不够，而且不够的方式是可预期的
 *
 * 把「6/5/4→p、3→i、2→m、1→a」写成表，在**分解和弦**上恰好是对的（Giuliani 的
 * 琶音练习就是这个分工），所以它在黄金集上能拿到接近 100% 的「一致率」。但它在三类
 * 地方必然错：
 *
 * - **同一根弦上的连续音**：固定映射会给同一根手指连击。3 弦上一个 i、一个 i、一个 i
 *   ——右手根本弹不快。要交替就必须知道**上一个音用了哪根手指**，这就是状态。
 * - **和弦**：4 个音同时拨时，弦号→手指的固定映射会给出 i/m/a 重复（违反 H12），
 *   或者给出指序交叉的手型。
 * - **轮指**：a-m-i 是一个**循环**，循环的正确性只能用「上一个旋律音用了哪根手指」
 *   来判断，不存在逐音最优。
 *
 * 换句话说：右手的正确性天然是「相对上一个动作」的，逐音规则表在这种依赖上必然失效。
 *
 * ### 2. 状态很小，所以精确 DP 就够，不需要束搜索
 *
 * 六项代价只依赖**上一个事件**的手指分配（论证见 [RightHandCostModel] 的设计原则 2）。
 * 一个事件最多 4 个音，合法分配数 ≤ 4! = 24，所以每个事件的状态数 ≤ 24（轮指段里
 * 再乘「上一个旋律音的手指」，≤ 3 倍）。于是：
 *
 * - 状态空间小到可以**穷举 + Viterbi**，不需要剪枝，也就不需要「束宽」这种要调参的
 *   近似；
 * - 转移数 ≤ 24 × 24 = 576/事件，几百个音的曲子是十万量级，微秒~毫秒级；
 * - 同代价时按签名定序，**同输入同输出**（契约幂等要求）。
 *
 * 用束搜索反而是错的：束宽会把「全曲代价最优」降级成「近似最优」，而这里根本不需要
 * 近似。用贪心也是错的：贪心在「重复音需要交替」上会退化成连击（第一个音选了最省的
 * a，第二个音贪心仍选 a，因为 a 在 1 弦代价 0）——DP 才会为了省下连击而先付一次
 * 交替成本。测试 `RightHandOptimalityTest` 用**暴力枚举**对照 DP，证明 DP 就是
 * 全序列最优。
 *
 * ### 3. 与左手的关系：后置 pass，不参与左手的搜索
 *
 * 右手分配是左手的**后置 pass**（依赖方向 fingering → righthand）：
 *
 * - 左手解完才有弦、品，右手不能反过来影响左手——否则同一个音可能被左右手各选一根弦；
 * - 左手束搜索里没有右手代价（`cost_breakdown.righthand` 权重是 0.0），把右手塞进去
 *   会改变左手已标定的 72% 一致率，是另一张卡（A0 重新标定权重表）。
 *
 * ## 实现概要
 *
 * 1. [TremoloDetector] 先识别轮指段（结构性识别，见那儿的六条条件）。
 * 2. 每个事件枚举合法指法：[RightHandFinger] 四指，i/m/a 各至多一次、p 至多两次
 *    （拇指可以扫过相邻两根低音弦，契约 H12 也允许 p 重复）；轮指段里的旋律音
 *    只能分到循环里的手指；用户锁定/保留的手指作为固定约束。
 * 3. Viterbi：`dp[t][(指法, 段内上一个旋律音手指)] = 最小累计加权代价`，平局按指法
 *    签名定序。
 * 4. 回溯出逐音手指，顺带算统计与违规。
 *
 * @property options 权重、轮指参数、锁定手指。
 */
class RightHandAssigner(
    val options: RightHandOptions = RightHandOptions(),
) {

    private val costModel = RightHandCostModel(options.weights)

    /**
     * 对一串事件做右手分配。
     *
     * @param input 已解好左手的事件序列。
     * @return 逐音手指 + 逐事件代价解释 + 轮指段 + 统计 + 违规。
     * @throws IllegalArgumentException 输入里的事件没有需要拨的音（由
     *   [RightHandInput] 的构造不变量保证，正常不会发生）。
     */
    fun assign(input: RightHandInput): RightHandSolution {
        val detection = TremoloDetector(options.tremolo).detect(input)
        val violations = ArrayList<RightHandViolation>()

        // 1) 逐事件枚举合法指法（受轮指循环、锁定手指约束）
        val candidates = ArrayList<List<StrokeChoice>>(input.strokes.size)
        for ((strokeIndex, stroke) in input.strokes.withIndex()) {
            candidates += enumerate(strokeIndex, stroke, detection, violations)
        }

        // 2) Viterbi。node 链就是回溯路径。
        var nodes: List<Node> = emptyList()
        for (strokeIndex in input.strokes.indices) {
            nodes = advance(
                strokeIndex = strokeIndex,
                candidates = candidates[strokeIndex],
                previous = nodes,
                marks = detection.marks,
                segments = detection.segments,
            )
        }

        // 3) 选最优路径：代价最小；平局按**整条路径**的签名定序（而不是最后一步）。
        // i-m-i-m 与 m-i-m-i 的代价完全相等，只有整条路径的比较才能给出「从 i 开始」
        // 这种稳定、可解释的结果。
        val best = nodes.minWithOrNull(
            compareBy<Node> { it.cost }.thenBy { it.pathSignature() },
        )
        val path = ArrayList<Node>(input.strokes.size)
        var cursor = best
        while (cursor != null) {
            path += cursor
            cursor = cursor.previous
        }
        path.reverse()

        // 4) 投影成结果
        return project(input, path, detection, violations)
    }

    // ── 枚举 ──────────────────────────────────────────────────────────────

    /** 一个事件的全部合法指法，按签名升序（固定顺序 = 幂等的来源之一）。 */
    private fun enumerate(
        strokeIndex: Int,
        stroke: RightHandStroke,
        detection: TremoloDetection,
        violations: MutableList<RightHandViolation>,
        ignorePins: Boolean = false,
    ): List<StrokeChoice> {
        if (stroke.notes.size > MAX_NOTES_PER_STROKE && !ignorePins) {
            violations += RightHandViolation(
                code = RightHandViolation.TOO_MANY_NOTES,
                message = "事件里有 ${stroke.notes.size} 个需要拨的音，超过契约 H13 的上限 " +
                    "$MAX_NOTES_PER_STROKE；右手只有四根手指可分配",
                strokeIndex = strokeIndex,
            )
        }
        val mark = detection.markOf(strokeIndex)
        val cycle = mark?.let { detection.segments[it.segmentIndex].cycle }

        val allowed = ArrayList<List<Int>>(stroke.notes.size)
        for ((noteIndex, note) in stroke.notes.withIndex()) {
            val pin = if (ignorePins) null else options.pinnedFingers[note.noteId]
            if (pin != null) {
                allowed += listOf(pin.order)
                continue
            }
            val fingers = if (mark != null && mark.noteIndex == noteIndex && cycle != null) {
                // 轮指旋律音：只允许循环里的手指。这不是省事，而是物理事实：
                // 轮指旋律由 a-m-i 转，拇指在低音上，弹不出旋律。
                cycle.map { it.order }
            } else {
                RightHandFinger.ALL.map { it.order }
            }
            allowed += fingers
        }

        val results = ArrayList<StrokeChoice>()
        val fingers = IntArray(stroke.notes.size)
        val used = IntArray(RightHandFinger.ALL.size) // 各手指用了几个音
        fun recurse(index: Int) {
            if (index == stroke.notes.size) {
                if (!thumbPlacementLegal(stroke, fingers)) return
                results += StrokeChoice(
                    strokeIndex = strokeIndex,
                    stroke = stroke,
                    fingers = fingers.copyOf(),
                    melodyNoteIndex = mark?.noteIndex ?: RightHandCostModel.NO_MELODY_FINGER,
                )
                return
            }
            for (finger in allowed[index]) {
                if (used[finger] >= maxUsage(finger)) continue
                used[finger]++
                fingers[index] = finger
                recurse(index + 1)
                used[finger]--
            }
        }
        recurse(0)

        if (results.isEmpty()) {
            if (!ignorePins) {
                // 锁定值互相冲突（例如两个音被锁到同一根手指），只能放弃锁定，
                // 用无约束枚举兜底，并明确报违规——不能静默返回空。
                violations += RightHandViolation(
                    code = RightHandViolation.PINNED_FINGER_CONFLICT,
                    message = "事件（第 ${stroke.measureIndex + 1} 小节）的锁定手指互相冲突，" +
                        "已放弃锁定值重新分配；锁定音的右手可能被改动",
                    strokeIndex = strokeIndex,
                )
                // 放弃「锁定」与「轮指循环」两组约束重新枚举；ignorePins 防止再次自锁。
                return enumerate(
                    strokeIndex = strokeIndex,
                    stroke = stroke,
                    detection = TremoloDetection(emptyList(), emptyMap()),
                    violations = violations,
                    ignorePins = true,
                )
            }
            // 四根手指已经不够分（一个事件超过 5 个音，契约 H13 只允许 4 个）。
            // 不能抛异常、也不能空着回来：给一个「尽量分散」的兜底，并把问题报出来。
            violations += RightHandViolation(
                code = RightHandViolation.NO_VALID_ASSIGNMENT,
                message = "事件里有 ${stroke.notes.size} 个音，四根手指无法两两不同；" +
                    "已按顺序摊派（p/i/m/a 循环），该事件的右手分配不可信",
                strokeIndex = strokeIndex,
            )
            val fallback = IntArray(stroke.notes.size) { index ->
                RightHandFinger.ALL[minOf(index, RightHandFinger.ALL.size - 1)].order
            }
            return listOf(
                StrokeChoice(
                    strokeIndex = strokeIndex,
                    stroke = stroke,
                    fingers = fallback,
                    melodyNoteIndex = RightHandCostModel.NO_MELODY_FINGER,
                ),
            )
        }
        results.sortBy { it.signature() }
        return results
    }

    /**
     * 拇指同时落在两个音上时，两根弦必须相邻。
     *
     * 依据：拇指能「扫」过相邻的两根低音弦（一个连续动作），但不可能同时拨 6 弦和
     * 1 弦——那是两个方向相反的动作。相邻双拇指（6+5、5+4、4+3）是真实手法。
     */
    private fun thumbPlacementLegal(stroke: RightHandStroke, fingers: IntArray): Boolean {
        val thumbStrings = ArrayList<Int>(2)
        for (index in fingers.indices) {
            if (fingers[index] == RightHandFinger.P.order) thumbStrings += stroke.notes[index].stringNumber
        }
        if (thumbStrings.size < 2) return true
        if (thumbStrings.size > 2) return false
        return kotlin.math.abs(thumbStrings[0] - thumbStrings[1]) == 1
    }

    private fun maxUsage(finger: Int): Int =
        if (finger == RightHandFinger.P.order) MAX_THUMB_USAGE else 1

    // ── Viterbi ───────────────────────────────────────────────────────────

    private fun advance(
        strokeIndex: Int,
        candidates: List<StrokeChoice>,
        previous: List<Node>,
        marks: Map<Int, MelodyMark>,
        segments: List<TremoloSegment>,
    ): List<Node> {
        val mark = marks[strokeIndex]
        val cycle = mark?.let { segments[it.segmentIndex].cycle }
        val next = ArrayList<Node>(candidates.size)
        for (candidate in candidates) {
            if (previous.isEmpty()) {
                val stepCost = costModel.costTotal(
                    previous = null,
                    current = candidate,
                    melodyFingerBefore = RightHandCostModel.NO_MELODY_FINGER,
                    cycle = cycle,
                )
                next += Node(
                    choice = candidate,
                    cost = stepCost,
                    previous = null,
                    melodySegmentIndex = if (mark != null) mark.segmentIndex else NO_SEGMENT,
                    melodyFinger = candidate.melodyFinger,
                )
                continue
            }
            var best: Node? = null
            var bestCost = Double.MAX_VALUE
            for (state in previous) {
                // 只有还在同一个轮指段里，「上一个旋律音」才有效；换段就当没拨过。
                val sameSegment = mark != null && state.melodySegmentIndex == mark.segmentIndex
                val melodyBefore =
                    if (sameSegment) state.melodyFinger else RightHandCostModel.NO_MELODY_FINGER
                val transition = costModel.costTotal(
                    previous = state.choice,
                    current = candidate,
                    melodyFingerBefore = melodyBefore,
                    cycle = cycle,
                )
                val total = state.cost + transition
                if (total < bestCost) {
                    bestCost = total
                    best = state
                }
            }
            next += Node(
                choice = candidate,
                cost = bestCost,
                previous = best,
                // 非旋律音事件：段号与「上一个旋律音手指」全部沿用前一个状态，
                // 这样低音插在旋律音之间时轮指相位不会丢（见类注释的 Viterbi 说明）。
                melodySegmentIndex = if (mark != null) {
                    mark.segmentIndex
                } else {
                    best?.melodySegmentIndex ?: NO_SEGMENT
                },
                melodyFinger = if (mark != null) {
                    candidate.melodyFinger
                } else {
                    best?.melodyFinger ?: RightHandCostModel.NO_MELODY_FINGER
                },
            )
        }
        // 状态归并：同（指法签名, 段号, 旋律手指）只留最低代价，避免无谓增长。
        val merged = LinkedHashMap<StateKey, Node>()
        for (node in next) {
            val key = StateKey(node.choice.signature(), node.melodySegmentIndex, node.melodyFinger)
            val existing = merged[key]
            if (existing == null || node.cost < existing.cost) merged[key] = node
        }
        return merged.values.toList()
    }

    // ── 投影 ──────────────────────────────────────────────────────────────

    private fun project(
        input: RightHandInput,
        path: List<Node>,
        detection: TremoloDetection,
        violations: MutableList<RightHandViolation>,
    ): RightHandSolution {
        val strokeResults = ArrayList<RightHandStrokeResult>(path.size)
        val assignments = ArrayList<RightHandAssignment>()
        var cumulative = 0.0
        for ((strokeIndex, node) in path.withIndex()) {
            val choice = node.choice
            val stroke = choice.stroke
            val mark = detection.markOf(strokeIndex)
            val cycle = mark?.let { detection.segments[it.segmentIndex].cycle }
            // DP 只算加权总数；只有真正留下的路径才补一次六项明细与解释。
            // melodyFingerBefore 必须与 advance 选这条转移时的状态相同：
            // 同一轮指段的上一节点携带「上一个旋律音手指」，换段清空。
            val previousNode = if (strokeIndex == 0) null else path[strokeIndex - 1]
            val melodyBefore = if (
                mark != null &&
                previousNode != null &&
                previousNode.melodySegmentIndex == mark.segmentIndex
            ) {
                previousNode.melodyFinger
            } else {
                RightHandCostModel.NO_MELODY_FINGER
            }
            val cost = costModel.cost(
                previous = previousNode?.choice,
                current = choice,
                melodyFingerBefore = melodyBefore,
                cycle = cycle,
            )
            val weighted = cost.weighted(options.weights)
            cumulative += weighted
            val fingers = LinkedHashMap<String, RightHandFinger>()
            for ((noteIndex, note) in stroke.notes.withIndex()) {
                val finger = RightHandFinger.ofOrder(choice.fingers[noteIndex])
                fingers[note.noteId] = finger
                assignments += RightHandAssignment(
                    noteId = note.noteId,
                    linearIndex = note.linearIndex,
                    stringNumber = note.stringNumber,
                    fret = note.fret,
                    finger = finger,
                    strokeIndex = strokeIndex,
                    noteIndex = noteIndex,
                )
            }
            strokeResults += RightHandStrokeResult(
                strokeIndex = strokeIndex,
                onsetMs = stroke.onsetMs,
                measureIndex = stroke.measureIndex,
                fingers = fingers,
                cost = cost,
                costTotal = weighted,
                cumulativeCost = cumulative,
                tremoloSegmentIndex = mark?.segmentIndex,
                explanation = explain(stroke, fingers, cost, mark, cycle),
            )
        }

        val stats = statsOf(input, path, detection)
        val solution = RightHandSolution(
            assignments = assignments,
            strokes = strokeResults,
            tremoloSegments = detection.segments,
            totalCost = cumulative,
            stats = stats,
            violations = violations.toList(),
            algoVersion = RightHandSolution.ALGO_VERSION,
            tempoBpm = input.tempoBpm,
        )
        // 一致性自检（H12 / 空弦冲突 / 漏音）：算法自己的输出必须干净。
        return solution.copy(
            violations = violations + RightHandConsistency().check(input, solution),
        )
    }

    private fun explain(
        stroke: RightHandStroke,
        fingers: Map<String, RightHandFinger>,
        cost: RightHandCost,
        mark: MelodyMark?,
        cycle: List<RightHandFinger>?,
    ): String {
        if (mark != null) {
            val finger = fingers[stroke.notes[mark.noteIndex].noteId]
            val cycleText = cycle?.joinToString("-") { it.wire } ?: "a-m-i"
            return "轮指段旋律音，按 $cycleText 循环取 $finger"
        }
        val worst = cost.details.maxByOrNull { it.value }
        if (worst != null && worst.value > RightHandCostModel.EPSILON) return worst.description
        return buildString {
            append("按分工表")
            if (stroke.isChord) append("，和弦内四指各司其音")
            append("：")
            append(
                stroke.notes.joinToString("，") { note ->
                    "${note.stringNumber} 弦用 ${fingers[note.noteId]}"
                },
            )
        }
    }

    private fun statsOf(
        input: RightHandInput,
        path: List<Node>,
        detection: TremoloDetection,
    ): RightHandStats {
        var alternation = 0
        var sameFinger = 0
        var samePitch = 0
        var maxTravel = 0
        var bassNotes = 0
        var bassThumbs = 0
        for (strokeIndex in path.indices) {
            val choice = path[strokeIndex].choice
            val stroke = choice.stroke
            for ((noteIndex, note) in stroke.notes.withIndex()) {
                val finger = RightHandFinger.ofOrder(choice.fingers[noteIndex])
                if (note.stringNumber >= RightHandCostModel.BASS_STRING_THRESHOLD) {
                    bassNotes++
                    if (finger.isThumb) bassThumbs++
                }
                if (strokeIndex == 0) continue
                val previous = path[strokeIndex - 1].choice
                val previousIndex = previous.stroke.notes.indexOfFirst {
                    it.stringNumber == note.stringNumber
                }
                if (previousIndex < 0) continue
                val previousFinger = RightHandFinger.ofOrder(previous.fingers[previousIndex])
                if (previousFinger == finger) {
                    sameFinger++
                    if (previous.stroke.notes[previousIndex].fret == note.fret) samePitch++
                } else {
                    alternation++
                }
                val sameFingerPrevious = previous.stroke.notes.indices.firstOrNull { index ->
                    RightHandFinger.ofOrder(previous.fingers[index]) == finger
                } ?: -1
                if (sameFingerPrevious >= 0) {
                    val other = previous.stroke.notes[sameFingerPrevious]
                    if (other.stringNumber != note.stringNumber) {
                        val distance = kotlin.math.abs(other.stringNumber - note.stringNumber)
                        if (distance > maxTravel) maxTravel = distance
                    }
                }
            }
        }
        val chords = input.strokes.count { it.isChord }
        val tremoloNotes = detection.marks.size
        return RightHandStats(
            strokeCount = input.strokes.size,
            chordCount = chords,
            noteCount = input.strokes.sumOf { it.notes.size },
            alternationCount = alternation,
            sameFingerRepeatCount = sameFinger,
            samePitchRepeatCount = samePitch,
            bassThumbCount = bassThumbs,
            bassNoteCount = bassNotes,
            tremoloSegmentCount = detection.segments.size,
            tremoloNoteCount = tremoloNotes,
            maxFingerTravelStrings = maxTravel,
        )
    }

    // ── 内部类型 ──────────────────────────────────────────────────────────

    private class Node(
        val choice: StrokeChoice,
        /** 到本事件为止的累计加权代价。 */
        val cost: Double,
        val previous: Node?,
        /** 本事件若在轮指段内，段号；否则 [NO_SEGMENT]。 */
        val melodySegmentIndex: Int,
        /** 携带到这里的「段内上一个旋律音手指」；不在段内为 -1。 */
        val melodyFinger: Int,
    )

    private data class StateKey(
        val signature: String,
        val melodySegmentIndex: Int,
        val melodyFinger: Int,
    )

    /** 从第一个事件到当前事件的指法签名；用于最终平局的稳定定序。 */
    private fun Node.pathSignature(): String {
        val steps = ArrayList<String>()
        var cursor: Node? = this
        while (cursor != null) {
            steps += cursor.choice.signature()
            cursor = cursor.previous
        }
        steps.reverse()
        return steps.joinToString(separator = "|")
    }

    private val StrokeChoice.melodyFinger: Int
        get() = if (melodyNoteIndex < 0) RightHandCostModel.NO_MELODY_FINGER
        else fingers[melodyNoteIndex]

    companion object {

        /** 契约 H13：同一 onset 最多 4 个音。 */
        const val MAX_NOTES_PER_STROKE: Int = 4

        /** 拇指一个事件最多落两个音（扫过相邻两根弦）。 */
        const val MAX_THUMB_USAGE: Int = 2

        /** 「不在任何轮指段」的哨兵值。 */
        const val NO_SEGMENT: Int = -1
    }
}

/**
 * 右手分配的设置。
 *
 * @property weights 六项权重。
 * @property tremolo 轮指识别参数。
 * @property pinnedFingers 必须保持的右手手指（音 id → 手指）。用于契约 H4 的锁定：
 *   `solve` 里来自 `source_event.right_finger`，`resolveLocal` 里来自 `prev` 的
 *   rank 1 assignment。锁定值参与枚举（作为固定约束），不是分配完再覆盖。
 */
data class RightHandOptions(
    val weights: RightHandWeights = RightHandWeights.default(),
    val tremolo: TremoloSettings = TremoloSettings(),
    val pinnedFingers: Map<String, RightHandFinger> = emptyMap(),
)
