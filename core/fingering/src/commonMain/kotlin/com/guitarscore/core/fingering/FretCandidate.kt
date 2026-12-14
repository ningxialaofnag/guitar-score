package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretPosition
import com.guitarscore.core.theory.FretboardTable

/**
 * 一个音高在某个「弦 × 品」位置上的**候选按法**，是 T-0104 的输出原子，也是束搜索
 * （T-0203）的候选来源。
 *
 * 坐标与 [FretPosition] 完全一致（弦号 1..6 细→粗、品位 0..19、0 = 空弦），本类不重复
 * 定义坐标，而是**持有**指板表给出的 [position]，避免出现「候选说 3 弦 5 品、指板表说
 * 3 弦 4 品」的两套事实。
 *
 * ## 字段来源
 *
 * | 字段 | 来源 | 说明 |
 * |---|---|---|
 * | [position] | `FretboardTable.positionsFor(midi)` | 唯一权威弦品坐标，不在本模块重算 |
 * | [leftFinger] | [LeftFinger.naturalForSingleNote] | 单音自然初判，允许 T-0105 重排 |
 * | [isBarreCandidate] | 品位 1..12 | 物理可行性标记，不是「应该横按」的决定 |
 * | [naiveCost] | [NaiveFingeringCost] | 朴素排序代价，不是 T-0202 的最终代价 |
 *
 * ## 不变式
 *
 * - 空弦 ⇔ [leftFinger] == null（契约：`left_finger` 空弦为 null）；
 * - [isBarreCandidate] 为真 ⇒ 一定不是空弦；
 * - [naiveCost] 非负且有限。
 *
 * @property position 指板表上的位置（含弦号、品位、MIDI、音名）。
 * @property leftFinger 自然左手手指初判；空弦为 null。
 * @property isBarreCandidate 是否落在「可以做横按」的品位范围；空弦恒 false。
 * @property naiveCost 朴素代价初值，见 [NaiveFingeringCost]。
 */
data class FretCandidate(
    val position: FretPosition,
    val leftFinger: LeftFinger?,
    val isBarreCandidate: Boolean,
    val naiveCost: Double,
) : Comparable<FretCandidate> {

    init {
        require(position.isOpen == (leftFinger == null)) {
            "空弦必须没有左手手指、按弦必须有：${position.stringNumber} 弦 ${position.fret} 品，" +
                "leftFinger=$leftFinger"
        }
        require(!isBarreCandidate || !position.isOpen) {
            "空弦不可能是横按候选：${position.stringNumber} 弦 0 品"
        }
        require(naiveCost.isFinite() && naiveCost >= 0.0) {
            "朴素代价必须是非负有限数，实际 $naiveCost"
        }
    }

    /** 该位置发声音高（书写音高，不含 capo）。 */
    val midi: Int get() = position.midi

    /** 弦号 1..6（1 = 最细弦）。 */
    val stringNumber: Int get() = position.stringNumber

    /** 品位 0..19（0 = 空弦）。 */
    val fret: Int get() = position.fret

    /** 带八度的升号音名，如 `"E4"`。 */
    val pitchName: String get() = position.pitchName

    /** 是否空弦（品位 0）。 */
    val isOpen: Boolean get() = position.isOpen

    /**
     * [naiveCost] 的别名，方便调用方按契约里的 `base/total cost` 习惯命名。
     *
     * 仍然只是 T-0104 的初值，不是最终代价。
     */
    val baseCost: Double get() = naiveCost

    /** 同弦按品位升序，不同弦按弦号升序（与 [FretPosition] 一致；同一位置不会重复）。 */
    override fun compareTo(other: FretCandidate): Int = position.compareTo(other.position)

    override fun toString(): String =
        "FretCandidate(${stringNumber}弦${fret}品 $pitchName, finger=${leftFinger?.number ?: "-"}, " +
            "barre=$isBarreCandidate, cost=$naiveCost)"

    companion object {
        /** 默认「可能是横按」的最高品位；见 [at]。 */
        const val DEFAULT_BARRE_CANDIDATE_MAX_FRET: Int = 12

        /**
         * 由指板位置构造候选，自动补出手指初判、横按标记与朴素代价。
         *
         * 横按标记的规则：**品位在 `1..barreCandidateMaxFret` 之间**。这是一个
         * 「物理上做得到」的可行性标记，不是「这里应该横按」的判断：
         *
         * - 空弦（0 品）永远不可能是横按；
         * - 13..19 品在古典吉他（尼龙弦、宽指板）上做干净横按极不现实，默认排除；
         * - 1..12 品之间，任何按弦音都可能由食指横按覆盖——横按是否**划算**要等
         *   T-0105 拿到和弦/手型上下文后才能判断。
         *
         * 所以本标记对 1..12 品的按弦音恒为 true；它表达的是「允许进入横按候选池」，
         * 而不是「推荐横按」。这个阈值是演奏惯例，不是物理硬约束，可通过参数调整。
         *
         * @param barreCandidateMaxFret 0..19；0 表示关闭横按候选标记。
         * @throws IllegalArgumentException 参数越界。
         */
        fun at(
            position: FretPosition,
            barreCandidateMaxFret: Int = DEFAULT_BARRE_CANDIDATE_MAX_FRET,
        ): FretCandidate {
            require(barreCandidateMaxFret in 0..FretboardTable.MAX_FRET) {
                "横按候选最高品位必须在 0..${FretboardTable.MAX_FRET}，实际 $barreCandidateMaxFret"
            }
            return FretCandidate(
                position = position,
                leftFinger = LeftFinger.naturalForSingleNote(position.fret),
                isBarreCandidate = !position.isOpen && position.fret <= barreCandidateMaxFret,
                naiveCost = NaiveFingeringCost.of(position.stringNumber, position.fret),
            )
        }
    }
}
