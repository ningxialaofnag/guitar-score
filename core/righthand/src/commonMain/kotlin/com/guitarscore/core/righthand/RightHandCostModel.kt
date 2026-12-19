package com.guitarscore.core.righthand

/**
 * 右手六项代价的计算（T-0204）。
 *
 * ## 设计原则
 *
 * 1. **每项归一到 [0,1]**：分工/交叉是比例，连击/交替/位移取平均。这样权重才有
 *    「占比」的含义，全曲代价也随音数线性增长、可比较。
 * 2. **只吃局部事实**：一项代价只看「上一个事件」和「当前事件」。右手不像左手有
 *    换把/横按那种长程约束，多给一层记忆只会让搜索变复杂而不变好
 *    （论证见 [RightHandAssigner] 的类注释）。
 * 3. **解释先于数值**：每个非零项都产出一条 [RightHandCostDetail]，UI 要能说
 *    「这里为什么用 m 不用 i」。
 *
 * ## 弦 × 指分工表（[AFFINITY]）
 *
 * 这张表是古典吉他右手最稳的共识，但**是软先验**：最大值 1.0 可以被六项里其它项
 * 联合推翻（单弦音阶就是靠它被推翻的）。
 *
 * | 弦 | p | i | m | a | 说明 |
 * |---|---|---|---|---|---|
 * | 6 | 0.00 | 0.90 | 1.00 | 1.00 | 最粗弦，只有拇指自然 |
 * | 5 | 0.00 | 0.85 | 0.95 | 1.00 | 同上 |
 * | 4 | 0.00 | 0.60 | 0.60 | 0.90 | 4 弦是低音区，但也能用 i/m |
 * | 3 | 0.35 | 0.00 | 0.30 | 0.70 | i 的主力弦；p 在 3 弦用于琶音（常见） |
 * | 2 | 0.80 | 0.15 | 0.00 | 0.25 | m 的主力弦；i 在 2 弦用于需要 m 让位时 |
 * | 1 | 0.95 | 0.30 | 0.10 | 0.00 | a 的主力弦；m 在 1 弦也很常用（0.10） |
 *
 * 依据：p 负责低音是 19 世纪以来所有古典吉他教程的共同起点（Sor / Giuliani /
 * Tárrega 体系的右手分工），3-i / 2-m / 1-a 是 Arpeggio 分工的骨架；但同一根高音弦
 * 用 i 还是 m 取决于前一个音（交替），所以不能写死——这正是 [RightHandCostModel]
 * 存在的理由。表里 0.15 / 0.10 / 0.25 这些小值就是「常用替代指」，它们让
 * 「3-i / 2-m / 1-a」成为**最省**而不是**唯一**。
 *
 * ## 同弦换指搭配（[ALTERNATION]）
 *
 * | 搭配 | 代价 | 依据 |
 * |---|---|---|
 * | i→m, m→i | 0.00 | 最顺的一对，古典交替的主力 |
 * | m→a, a→m | 0.20 | 可用，但 a 比 m 弱，快速时略不稳 |
 * | i→a, a→i | 0.55 | 跨过中指，指序交叉，快速段落里明显别扭 |
 * | 任一侧是 p | 0.00 | 拇指与手指交替（如低音的 p-i 交替）本来就是独立机构 |
 *
 * ## 同指连击（[REPEAT]）
 *
 * | 情况 | 代价 | 依据 |
 * |---|---|---|
 * | p 在低音弦（4–6）连击 | 0.15 | 拇指连击低音是标准手法（持续低音、号角音型） |
 * | p 在高音弦（1–3）连击 | 0.50 | 拇指在细弦上连击很少见，且音色不匀 |
 * | i/m/a 连击，**音高改变** | 0.85 | 同一指在同一弦上连续拨不同音＝必须重新发力，最累 |
 * | i/m/a 连击，**同一音重复** | 0.35 | 「同音重复」是允许的（see 类注释），但仍劣于交替 |
 *
 * 「同音重复」的取舍：同一根弦上重复同一个音（同一个品），很多演奏家会**故意**用
 * 同一根手指求音色统一与重音；同一根弦上换音高还硬用同一根手指，则几乎总是错的
 * ——前者代价低、后者代价高，就是这条区分。注意这仍然是**代价**不是禁令：交替
 * 更省，所以默认会交替；只有在交替被别的项挡住时才会连击。
 *
 * @property weights 六项权重。
 */
internal class RightHandCostModel(val weights: RightHandWeights = RightHandWeights.default()) {

    // ── 弦 × 指分工表 ─────────────────────────────────────────────────────

    /**
     * 弦 × 指基础代价，0 = 最自然，1 = 最不合理。索引 `[stringNumber][finger.order]`。
     *
     * 6 弦单列的原因是它几乎只能用 p；1 弦的 a/m 只差 0.10，是因为高音旋律用 i/m/a
     * 都能弹，取决于交替。
     */
    private val affinityTable: Array<DoubleArray> = arrayOf(
        // p     i     m     a      —— 下标 0 不用（没有 0 弦）
        doubleArrayOf(1.0, 1.0, 1.0, 1.0),
        // 1 弦
        doubleArrayOf(0.95, 0.30, 0.10, 0.00),
        // 2 弦
        doubleArrayOf(0.80, 0.15, 0.00, 0.25),
        // 3 弦
        doubleArrayOf(0.35, 0.00, 0.30, 0.70),
        // 4 弦
        doubleArrayOf(0.00, 0.60, 0.60, 0.90),
        // 5 弦
        doubleArrayOf(0.00, 0.85, 0.95, 1.00),
        // 6 弦
        doubleArrayOf(0.00, 0.90, 1.00, 1.00),
    )

    /** 弦 × 指分工的原始代价（0..1）。 */
    fun affinity(stringNumber: Int, finger: RightHandFinger): Double =
        affinityTable[stringNumber][finger.order]

    // ── 同弦换指搭配 ──────────────────────────────────────────────────────

    /**
     * 同一根弦上连续两个音用**不同**手指时的搭配代价。
     *
     * 只在两侧都不是拇指时区分（拇指是独立机构，见类注释）。
     */
    fun alternation(previous: RightHandFinger, current: RightHandFinger): Double {
        if (previous == current) return 0.0 // 同指走 REPEAT，不在这里重复计费
        if (previous.isThumb || current.isThumb) return 0.0
        val low = minOf(previous.order, current.order)
        val high = maxOf(previous.order, current.order)
        return when {
            low == RightHandFinger.I.order && high == RightHandFinger.M.order -> 0.00 // i-m
            low == RightHandFinger.M.order && high == RightHandFinger.A.order -> 0.20 // m-a
            else -> 0.55 // i-a
        }
    }

    // ── 同指连击 ──────────────────────────────────────────────────────────

    /**
     * 同一根弦上连续两个音用**同一根**手指时的连击代价。
     *
     * @param finger 连击的手指。
     * @param stringNumber 弦号（判断是不是低音弦）。
     * @param samePitch 两个音是否同一音高（同弦同品）＝「同音重复」。
     */
    fun repeat(
        finger: RightHandFinger,
        stringNumber: Int,
        samePitch: Boolean,
    ): Double = when {
        finger.isThumb && stringNumber >= BASS_STRING_THRESHOLD -> 0.15
        finger.isThumb -> 0.50
        samePitch -> 0.35
        else -> 0.85
    }

    // ── 事件内：指序交叉 ─────────────────────────────────────────────────

    /**
     * 事件内「指序与弦序反向」的比例（0..1）。
     *
     * 分两种：
     * 1. **自由指倒置**：低音上的手指序号比高音上的大（例如 i 在 5 弦、m 在 2 弦是
     *    正向；m 在 5 弦、i 在 2 弦就是倒置）。倒置时两根手指互相挡路。
     * 2. **拇指越过自由指**：拇指弹的音比某根自由指弹的音**高**。拇指从上面跨过去，
     *    是古典吉他里明确的别扭手型（不是不可能，例如用拇指弹旋律，但要付出代价）。
     *
     * @param stroke 事件。
     * @param fingers 与 `stroke.notes` 同序的手指。
     */
    fun crossed(stroke: RightHandStroke, fingers: IntArray): Double {
        if (stroke.notes.size < 2) return 0.0
        var crossedPairs = 0
        for (i in stroke.notes.indices) {
            for (j in i + 1 until stroke.notes.size) {
                val lower = RightHandFinger.ofOrder(fingers[i])
                val higher = RightHandFinger.ofOrder(fingers[j])
                val bad = when {
                    lower.isThumb && !higher.isThumb -> false // p 在低音：正确
                    !lower.isThumb && higher.isThumb -> true // p 跳到自由指上方
                    else -> lower.order > higher.order // 自由指倒置
                }
                if (bad) crossedPairs++
            }
        }
        val pairs = stroke.notes.size * (stroke.notes.size - 1) / 2
        return crossedPairs.toDouble() / pairs
    }

    // ── 跨事件：全部代价 ─────────────────────────────────────────────────

    /**
     * 当前事件相对上一个事件的六项代价。
     *
     * @param previous 上一个事件的选择；为 null 表示这是第一个事件（跨事件项全 0）。
     * @param current 当前事件的选择。
     * @param melodyFingerBefore 轮指段内**上一个旋律音**用的手指序号；-1 表示这是
     *   本段的第一个旋律音或不在轮指段里。
     * @param cycle 当前事件若是轮指段旋律音，给出该段的循环（如 a-m-i）；否则 null。
     */
    fun cost(
        previous: StrokeChoice?,
        current: StrokeChoice,
        melodyFingerBefore: Int = NO_MELODY_FINGER,
        cycle: List<RightHandFinger>? = null,
    ): RightHandCost = evaluate(previous, current, melodyFingerBefore, cycle, ArrayList())

    /**
     * DP 转移用的快速路径：与 `cost(...).weighted(weights)` 逐位相同，但不生成
     * 说明字符串和明细对象。
     *
     * 束搜索每步最多比较几十×几十个（前状态、当前指法）组合，真正留在最优路径上的
     * 只有一条；若每个候选转移都构造 `RightHandCostDetail`、`buildString` 与用
     * `indexOfFirst` 拼说明，绝大多数工作会随落选状态一起丢掉。这里与 [cost] 共用
     * 同一个 `evaluate`，只是不传明细容器，避免维护两套公式。
     */
    fun costTotal(
        previous: StrokeChoice?,
        current: StrokeChoice,
        melodyFingerBefore: Int = NO_MELODY_FINGER,
        cycle: List<RightHandFinger>? = null,
    ): Double = evaluate(previous, current, melodyFingerBefore, cycle, null).weighted(weights)

    private fun evaluate(
        previous: StrokeChoice?,
        current: StrokeChoice,
        melodyFingerBefore: Int,
        cycle: List<RightHandFinger>?,
        details: MutableList<RightHandCostDetail>?,
    ): RightHandCost {
        val stroke = current.stroke
        val fingers = current.fingers

        // 1) 分工
        var affinity = 0.0
        for ((index, note) in stroke.notes.withIndex()) {
            val finger = RightHandFinger.ofOrder(fingers[index])
            val value = affinity(note.stringNumber, finger)
            affinity += value
            if (value > EPSILON && details != null) {
                details += RightHandCostDetail(
                    item = RightHandCostItem.AFFINITY,
                    description = "$finger 弹 ${note.stringNumber} 弦不是该弦的常规分工",
                    value = value,
                    noteId = note.noteId,
                )
            }
        }
        affinity /= stroke.notes.size

        // 2) 同弦连击 / 3) 换指搭配
        var repeatSum = 0.0
        var alternationSum = 0.0
        var sharedStrings = 0
        if (previous != null) {
            for ((index, note) in stroke.notes.withIndex()) {
                val previousIndex = previous.stroke.notes.indexOfFirst {
                    it.stringNumber == note.stringNumber
                }
                if (previousIndex < 0) continue
                sharedStrings++
                val previousNote = previous.stroke.notes[previousIndex]
                val previousFinger = RightHandFinger.ofOrder(previous.fingers[previousIndex])
                val currentFinger = RightHandFinger.ofOrder(fingers[index])
                if (previousFinger == currentFinger) {
                    val samePitch = previousNote.fret == note.fret
                    val value = repeat(currentFinger, note.stringNumber, samePitch)
                    repeatSum += value
                    if (value > EPSILON && details != null) {
                        details += RightHandCostDetail(
                            item = RightHandCostItem.REPEAT,
                            description = buildString {
                                append("$currentFinger 在同一根弦（${note.stringNumber}）上连击")
                                if (samePitch) append("同一个音")
                                else append("不同音，必须重新发力")
                            },
                            value = value,
                            noteId = note.noteId,
                            previousNoteId = previousNote.noteId,
                        )
                    }
                } else {
                    val value = alternation(previousFinger, currentFinger)
                    alternationSum += value
                    if (value > EPSILON && details != null) {
                        details += RightHandCostDetail(
                            item = RightHandCostItem.ALTERNATION,
                            description = "$previousFinger → $currentFinger 在 " +
                                "${note.stringNumber} 弦上跨过中指，指序交叉",
                            value = value,
                            noteId = note.noteId,
                            previousNoteId = previousNote.noteId,
                        )
                    }
                }
            }
        }

        // 4) 换弦位移：同一根手指换到别的弦要走多远
        var travelSum = 0.0
        if (previous != null) {
            for ((index, note) in stroke.notes.withIndex()) {
                val finger = RightHandFinger.ofOrder(fingers[index])
                val previousIndex = previous.stroke.notes.indices.firstOrNull { index ->
                    RightHandFinger.ofOrder(previous.fingers[index]) == finger
                } ?: -1
                if (previousIndex < 0) continue // 这根手指上一个事件没用过：没有位移
                val previousNote = previous.stroke.notes[previousIndex]
                if (previousNote.stringNumber == note.stringNumber) continue // 同弦不算位移
                val distance = kotlin.math.abs(previousNote.stringNumber - note.stringNumber)
                // 相邻弦（距离 1）的移动是零代价：古典吉他右手的手型本来就是悬空的，
                // 从 2 弦落到 1 弦、从 3 弦落到 2 弦都是同一个自然动作。真正要付费的是
                // 「跳」——距离 ≥2 才有手感，距离 5（1 弦↔6 弦）才是满代价。
                val value = ((distance - 1).toDouble() / (MAX_STRING_DISTANCE - 1)).coerceIn(0.0, 1.0)
                travelSum += value
                if (value > EPSILON && details != null) {
                    details += RightHandCostDetail(
                        item = RightHandCostItem.TRAVEL,
                        description = "$finger 从 ${previousNote.stringNumber} 弦移到 " +
                            "${note.stringNumber} 弦（跨 $distance 根弦）",
                        value = value,
                        noteId = note.noteId,
                        previousNoteId = previousNote.noteId,
                    )
                }
            }
        }

        // 5) 指序交叉（事件内）
        val crossed = crossed(stroke, fingers)
        if (crossed > EPSILON && details != null) {
            details += RightHandCostDetail(
                item = RightHandCostItem.CROSSED,
                description = "本事件里指序与弦序反向，手指互相挡路",
                value = crossed,
                noteId = stroke.notes.first().noteId,
            )
        }

        // 6) 轮指一致性
        var tremolo = 0.0
        if (cycle != null && current.melodyNoteIndex >= 0) {
            val finger = RightHandFinger.ofOrder(fingers[current.melodyNoteIndex])
            val value = tremoloDeviation(cycle, melodyFingerBefore, finger)
            tremolo = value
            if (value > EPSILON && details != null) {
                details += RightHandCostDetail(
                    item = RightHandCostItem.TREMOLO,
                    description = "轮指段里 $finger 不在 a-m-i 循环的下一拍上",
                    value = value,
                    noteId = stroke.notes[current.melodyNoteIndex].noteId,
                )
            }
        }

        val count = stroke.notes.size
        return RightHandCost(
            affinity = affinity,
            repeat = if (sharedStrings == 0) 0.0 else repeatSum / sharedStrings,
            alternation = if (sharedStrings == 0) 0.0 else alternationSum / sharedStrings,
            travel = if (previous == null) 0.0 else travelSum / count,
            crossed = crossed,
            tremolo = tremolo,
            details = details ?: emptyList(),
        )
    }

    /**
     * 轮指偏差：0 = 正走循环；0.55 = 反向走（a→i 之类）；0.8 = 同一指；1.0 = 不在循环里。
     *
     * @param cycle 循环，例如 a→m→i→a 就是 `[a, m, i]`。
     * @param melodyFingerBefore 上一个旋律音的手指序号，-1 表示段内第一个音。
     * @param current 当前旋律音的手指。
     */
    fun tremoloDeviation(
        cycle: List<RightHandFinger>,
        melodyFingerBefore: Int,
        current: RightHandFinger,
    ): Double {
        if (cycle.isEmpty()) return 0.0
        if (melodyFingerBefore == NO_MELODY_FINGER) {
            // 段内第一个音：优先从循环头开始（a-m-i 的 a），但不是硬要求
            return if (current == cycle.first()) 0.0 else 0.25
        }
        val previous = RightHandFinger.ofOrder(melodyFingerBefore)
        val index = cycle.indexOf(previous)
        if (index < 0) {
            // 上一个音不在循环里（例如段首判错），退化为「从头开始」
            return if (current == cycle.first()) 0.15 else 0.6
        }
        val next = cycle[(index + 1) % cycle.size]
        val previousInCycle = cycle[(index - 1 + cycle.size) % cycle.size]
        return when (current) {
            next -> 0.0
            previousInCycle -> 0.55
            previous -> 0.80
            else -> 1.0
        }
    }

    companion object {

        /** 低音弦的门槛：弦号 >= 4 视为低音组（p 的地盘）。 */
        const val BASS_STRING_THRESHOLD: Int = 4

        /** 弦号最大距离（1 弦到 6 弦 = 5），用于把位移归一。 */
        const val MAX_STRING_DISTANCE: Int = 5

        /** 浮点比较阈值；小于它的项视为 0，不产出明细。 */
        const val EPSILON: Double = 1e-9

        /** 「本段还没有旋律音」的哨兵值。 */
        const val NO_MELODY_FINGER: Int = -1
    }
}

/**
 * 一个事件的一种「手指分配」（算法内部用整数序号，避免到处装箱）。
 *
 * @property strokeIndex 事件在输入里的下标。
 * @property stroke 事件本身。
 * @property fingers 与 `stroke.notes` 同序的手指序号（0=p,1=i,2=m,3=a）。
 * @property melodyNoteIndex 本事件若是轮指段的旋律音，这是它在 `notes` 里的下标；
 *   否则 -1。
 */
internal data class StrokeChoice(
    val strokeIndex: Int,
    val stroke: RightHandStroke,
    val fingers: IntArray,
    val melodyNoteIndex: Int = RightHandCostModel.NO_MELODY_FINGER,
) {

    /** 稳定签名，用于去重/平局判定与调试输出。 */
    fun signature(): String = buildString {
        for (finger in fingers) {
            append(RightHandFinger.ofOrder(finger).wire)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StrokeChoice) return false
        return strokeIndex == other.strokeIndex &&
            melodyNoteIndex == other.melodyNoteIndex &&
            fingers.contentEquals(other.fingers)
    }

    override fun hashCode(): Int =
        (strokeIndex * 31 + melodyNoteIndex) * 31 + fingers.contentHashCode()
}
