package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable

/**
 * 一个「同时发声的音组」的左手伸展信息。
 *
 * ## 定义（T-0104 的裁决点）
 *
 * **[span] 只统计按弦音（品位 > 0）**：`span = 最高按弦品 - 最低按弦品`。
 *
 * 理由：空弦不需要左手手指，不参与手指间距。例如「6 弦空弦 E2 + 1 弦第 12 品 E5」
 * 左手只按 12 品一个音，物理上不需要伸展，跨度为 0；若把空弦的 0 品也算进去，
 * 会得到 12，T-0105 会把一个完全正常的开放和弦误判成「大跨度」。
 *
 * - 只有 1 个按弦音：跨度为 0（一个手指没有「跨度」）；
 * - 没有按弦音：跨度为 0，[lowestFrettedFret]/[highestFrettedFret] 为 null；
 * - 多个音同品：跨度为 0。
 *
 * 任务卡里的例子「1 弦 1 品 + 2 弦 5 品」两个都是按弦音，跨度 = 5 - 1 = 4。
 *
 * @property lowestFrettedFret 最低按弦品；全空弦或空音组为 null。
 * @property highestFrettedFret 最高按弦品；全空弦或空音组为 null。
 * @property span 伸展跨度（品），恒 >= 0；按弦音少于 2 个时为 0。
 * @property frettedNoteCount 按弦音个数。
 * @property openStringCount 空弦音个数。
 */
data class HandSpan(
    val lowestFrettedFret: Int?,
    val highestFrettedFret: Int?,
    val span: Int,
    val frettedNoteCount: Int,
    val openStringCount: Int,
) {

    init {
        require(frettedNoteCount >= 0) { "按弦音个数不能为负：$frettedNoteCount" }
        require(openStringCount >= 0) { "空弦音个数不能为负：$openStringCount" }
        require(span >= 0) { "伸展跨度不能为负：$span" }
        val low = lowestFrettedFret
        val high = highestFrettedFret
        if (frettedNoteCount == 0) {
            require(low == null && high == null) {
                "没有按弦音时不得有按弦品位：$low..$high"
            }
            require(span == 0) { "没有按弦音时跨度必须为 0，实际 $span" }
        } else {
            require(
                low != null && high != null &&
                    low in 1..FretboardTable.MAX_FRET &&
                    high in 1..FretboardTable.MAX_FRET &&
                    low <= high
            ) { "按弦品位范围非法：$low..$high" }
            if (frettedNoteCount == 1) {
                require(low == high) {
                    "只有一个按弦音时最低/最高品必须相同：$low..$high"
                }
            }
            val expected = if (frettedNoteCount >= 2) high - low else 0
            require(span == expected) {
                "跨度与品位范围不一致：span=$span，期望 $expected " +
                    "（$low..$high，$frettedNoteCount 个按弦音）"
            }
        }
    }

    /** 是否包含空弦音。 */
    val hasOpenString: Boolean get() = openStringCount > 0

    /** 是否完全由空弦组成（空音组也算 true）。 */
    val isAllOpen: Boolean get() = frettedNoteCount == 0

    /** 契约 `max_span` 的同义字段。 */
    val maxSpan: Int get() = span
}

/**
 * 事件级（同一时刻）可行性问题的种类。
 *
 * 这些是**硬约束**：违反数必须为 0，T-0105/T-0201 不得把违反项当软代价。
 */
enum class ChordViolationKind {
    /** 同时发声的音超过 6 个（六根弦的上限）。 */
    TOO_MANY_NOTES,

    /** 同一根弦被要求按两个不同品位。 */
    SAME_STRING_DIFFERENT_FRETS,

    /** 同一根弦的同一个位置被重复占用（两个音挤在同一弦同一品）。 */
    DUPLICATE_POSITION,
}

/**
 * 一条事件级硬约束违反。
 *
 * @property kind 违反种类。
 * @property stringNumber 涉及的弦号；[ChordViolationKind.TOO_MANY_NOTES] 为 null。
 * @property candidates 涉及的候选；[ChordViolationKind.TOO_MANY_NOTES] 时是整组输入。
 */
data class ChordViolation(
    val kind: ChordViolationKind,
    val stringNumber: Int?,
    val candidates: List<FretCandidate>,
) {

    init {
        val countViolation = kind == ChordViolationKind.TOO_MANY_NOTES
        require(countViolation == (stringNumber == null)) {
            "TOO_MANY_NOTES 不针对具体弦，其他违反必须有弦号：kind=$kind, string=$stringNumber"
        }
        if (countViolation) {
            require(candidates.size > ChordConstraints.MAX_SIMULTANEOUS_NOTES) {
                "TOO_MANY_NOTES 必须真的超过 ${ChordConstraints.MAX_SIMULTANEOUS_NOTES} 个音，" +
                    "实际 ${candidates.size} 个"
            }
        } else {
            val string = requireNotNull(stringNumber) {
                "非音数超限的违反必须带弦号：kind=$kind"
            }
            require(string in 1..FretboardTable.STRING_COUNT) {
                "弦号必须在 1..${FretboardTable.STRING_COUNT}，实际 $string"
            }
            require(candidates.size > 1) { "同弦冲突至少涉及 2 个候选" }
            require(candidates.all { it.stringNumber == string }) {
                "冲突候选必须都属于 $string 弦：${candidates.map { it.stringNumber }}"
            }
            val distinctFrets = candidates.map { it.fret }.distinct().size
            when (kind) {
                ChordViolationKind.SAME_STRING_DIFFERENT_FRETS ->
                    require(distinctFrets > 1) { "同弦不同品冲突必须至少有 2 个不同品位" }

                ChordViolationKind.DUPLICATE_POSITION ->
                    require(distinctFrets == 1) { "重复位置冲突的品位必须全部相同" }

                ChordViolationKind.TOO_MANY_NOTES -> Unit // 已在上面处理
            }
        }
    }

    /** 涉及的品位（按候选顺序）。 */
    val frets: List<Int> get() = candidates.map { it.fret }

    override fun toString(): String =
        "ChordViolation(kind=$kind, string=${stringNumber ?: "-"}, frets=$frets)"
}

/**
 * 一次事件级检查的完整结果：候选、伸展信息、硬约束违反。
 *
 * @property candidates 参与检查的候选（保持调用方给定顺序）。
 * @property span 伸展信息。
 * @property violations 硬约束违反；空表示该音组物理上可弹。
 */
data class ChordCheck(
    val candidates: List<FretCandidate>,
    val span: HandSpan,
    val violations: List<ChordViolation>,
) {
    /** 硬约束全部满足（可以为空音组）。 */
    val isPlayable: Boolean get() = violations.isEmpty()

    /** 违反数；契约要求的「硬约束违反 = 0」即此值为 0。 */
    val violationCount: Int get() = violations.size
}

/**
 * 事件级硬约束：把「一组同时发声的候选」判成可弹/不可弹。
 *
 * T-0104 只做单音枚举，但以下三条是**和弦级**规则，必须在这里定好，T-0105 组合
 * 候选时直接调用，不允许各写一套：
 *
 * 1. 同时发声最多 6 个音（六根弦）；
 * 2. 同一根弦不能按两个不同品位；
 * 3. 伸展跨度按 [HandSpan] 的定义给出（作为属性，不求值、不设阈值）。
 *
 * 本类是纯函数对象，无状态、可并发调用；不修改输入候选，也不做「怎么组合」的搜索。
 */
object ChordConstraints {

    /** 同时发声的音数上限：六根弦。 */
    const val MAX_SIMULTANEOUS_NOTES: Int = FretboardTable.STRING_COUNT

    /**
     * 计算一组候选的左手伸展信息。
     *
     * 空组或全空弦：`lowest/highest = null`、`span = 0`。
     * 传入重复候选不会去重（那是 [violations] 的职责），按出现次数统计。
     */
    fun span(candidates: List<FretCandidate>): HandSpan {
        return spanBy(candidates.size) { candidates[it] }
    }

    /**
     * R124：与 [span] 同一套计算，但直接取手型落位里的候选，不再为每个手型先
     * `placements.map { it.candidate }` 分配一张临时候选表。两接口结果逐字段相同。
     */
    internal fun spanOfPlacements(placements: List<FingerPlacement>): HandSpan {
        return spanBy(placements.size) { placements[it].candidate }
    }

    /**
     * R125：只算 [HandSpan.span] 这个整数。手型构造/枚举只读这个值（`isWideSpan`、
     * 调试输出与软代价的伸展分项），不需要为了一个 Int 常驻整个 HandSpan。
     */
    internal fun spanFretsOfPlacements(placements: List<FingerPlacement>): Int {
        var lowest = Int.MAX_VALUE
        var highest = -1
        var frettedCount = 0
        for (index in placements.indices) {
            val candidate = placements[index].candidate
            if (candidate.isOpen) continue
            frettedCount++
            val fret = candidate.fret
            if (fret < lowest) lowest = fret
            if (fret > highest) highest = fret
        }
        return if (frettedCount >= 2) highest - lowest else 0
    }

    private inline fun spanBy(size: Int, candidateAt: (Int) -> FretCandidate): HandSpan {
        var lowest: Int? = null
        var highest: Int? = null
        var frettedCount = 0
        var openCount = 0
        for (index in 0 until size) {
            val candidate = candidateAt(index)
            if (candidate.isOpen) {
                openCount++
                continue
            }
            frettedCount++
            val fret = candidate.fret
            if (lowest == null || fret < lowest) lowest = fret
            if (highest == null || fret > highest) highest = fret
        }
        val spanFrets = if (frettedCount >= 2) {
            checkNotNull(highest) - checkNotNull(lowest)
        } else {
            0
        }
        return HandSpan(
            lowestFrettedFret = lowest,
            highestFrettedFret = highest,
            span = spanFrets,
            frettedNoteCount = frettedCount,
            openStringCount = openCount,
        )
    }

    /**
     * 列出全部硬约束违反，按「音数超限 → 弦号 1..6」的固定顺序返回，保证可复现。
     *
     * 同一根弦上：
     * - 品位不同 → [ChordViolationKind.SAME_STRING_DIFFERENT_FRETS]；
     * - 品位都相同（同一位置被占用两次）→ [ChordViolationKind.DUPLICATE_POSITION]。
     *
     * 空列表没有任何违反（空音组不发声，不可弹的问题由调用方判断）。
     */
    fun violations(candidates: List<FretCandidate>): List<ChordViolation> {
        val result = mutableListOf<ChordViolation>()
        if (candidates.size > MAX_SIMULTANEOUS_NOTES) {
            result += ChordViolation(
                kind = ChordViolationKind.TOO_MANY_NOTES,
                stringNumber = null,
                candidates = candidates,
            )
        }
        for (stringNumber in 1..FretboardTable.STRING_COUNT) {
            val onString = candidates.filter { it.stringNumber == stringNumber }
            if (onString.size <= 1) continue
            val kind = if (onString.map { it.fret }.distinct().size > 1) {
                ChordViolationKind.SAME_STRING_DIFFERENT_FRETS
            } else {
                ChordViolationKind.DUPLICATE_POSITION
            }
            result += ChordViolation(
                kind = kind,
                stringNumber = stringNumber,
                candidates = onString,
            )
        }
        return result
    }

    /**
     * R125：不分配违反清单，只回答「是否存在违反」。手型枚举每个叶子都用它复核：
     * 同一根弦出现两个候选无论品相同还是不同都是一种违反；超 6 音也是一种。
     * 与 [violations] 的判定逐项一致。
     */
    fun hasViolation(candidates: List<FretCandidate>): Boolean {
        if (candidates.size > MAX_SIMULTANEOUS_NOTES) return true
        var usedStrings = 0
        for (index in candidates.indices) {
            val bit = 1 shl candidates[index].stringNumber
            if (usedStrings and bit != 0) return true
            usedStrings = usedStrings or bit
        }
        return false
    }

    /** 一组候选是否物理可弹（硬约束违反数为 0）。 */
    fun isPlayable(candidates: List<FretCandidate>): Boolean = !hasViolation(candidates)

    /** 一次拿到候选、伸展与违反清单。 */
    fun check(candidates: List<FretCandidate>): ChordCheck = ChordCheck(
        candidates = candidates,
        span = span(candidates),
        violations = violations(candidates),
    )
}
