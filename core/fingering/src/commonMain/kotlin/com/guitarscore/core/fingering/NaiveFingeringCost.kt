package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable

/**
 * 单音候选的**朴素代价初值**（T-0104）。这不是最终代价函数——最终六项/七项权重是
 * T-0202 + `rules/` 的事；这里只提供「候选排序用的、可解释的、单调的」一个数。
 *
 * ## 公式（单位：千分之一，整数运算，避免浮点累积误差）
 *
 * ```
 * costMilli = (弦号 - 1) × 50          // 每往低音弦走一根 +0.05
 *           + 品位 × 20                // 每升高一品          +0.02
 *           + (品位 > 0 ? 100 : 0)     // 按弦固定成本        +0.10
 * ```
 *
 * `cost = costMilli / 1000.0`，取值范围 `0.0 .. 0.73`。
 *
 * ### 三项各自的依据
 *
 * 1. **空弦最便宜**：品位项为 0，且没有「按弦固定成本」。100 的固定成本保证：
 *    同一音高的任何**按弦**位置，都比它的空弦位置至少贵 0.20（换弦至少 +0.05、
 *    至少高 4 品 +0.08、按弦 +0.10，合计 ≥0.23；见下方「可证明的单调性」）。
 * 2. **低音弦略贵**：弦号越大（6 弦最粗）每步 +0.05。单音旋律在古典吉他上优先
 *    高音弦：音色更清、左手按弦张力更小、右手更容易做出音色层次。这里只表达
 *    「同品情况下高音弦优先」，不是音色评价。
 * 3. **高把位略贵**：每品 +0.02。高把位左臂前伸、拇指位置更别扭、换把距离更长；
 *    线性递增只是表达「同弦上低品优先」的序关系。
 *
 * ### 可证明的单调性（实现与测试都依赖）
 *
 * - **同弦上**：[of] 对品位严格递增（+0.02/品）。
 * - **同品上**：弦号越大严格越贵（+0.05/弦）。
 * - **同一音高**：空弦位置严格便宜于所有按弦位置。
 *   对任意严格递增的定弦，同音高的其他按法只能落在**更低音**（弦号更大）的弦上，
 *   且品位更高（标准定弦下相邻弦差 4 或 5 品，即 Δ品 ≥ 4）；从空弦换到按弦时
 *   `Δ = 0.05×Δ弦 + 0.02×Δ品 + 0.10 ≥ 0.05 + 0.08 + 0.10 = 0.23 > 0`。
 *
 * ### 不做什么
 *
 * - **没有标定**：三个系数是序关系参数，不是从黄金集回归出来的。真实演奏里
 *   高把位未必更贵（弦长变短、按弦更轻），空弦也未必总是更好（音色与消音难度）；
 *   T-0202 会用黄金集重标。
 * - 不区分伸指、横按、换把、保留指——那些需要事件/句子的上下文，单音枚举没有。
 */
object NaiveFingeringCost {

    /** 每往低音方向走一根弦的代价增量（千分之一）。 */
    const val STRING_STEP_MILLI: Int = 50

    /** 每升高一品的代价增量（千分之一）。 */
    const val FRET_STEP_MILLI: Int = 20

    /** 按弦（品位 > 0）相对空弦的固定代价（千分之一）。 */
    const val STOPPED_STRING_MILLI: Int = 100

    /** 一件乐器上单音候选代价的最大值（千分之一）：6 弦 19 品。 */
    const val MAX_MILLI: Int =
        (FretboardTable.STRING_COUNT - 1) * STRING_STEP_MILLI +
            FretboardTable.MAX_FRET * FRET_STEP_MILLI +
            STOPPED_STRING_MILLI

    /**
     * 某位置的代价，单位千分之一，整数、可精确比较。
     *
     * @param stringNumber 1..6（1 = 最细弦）。
     * @param fret 0..19（0 = 空弦）。
     * @throws IllegalArgumentException 弦号或品位越界（与指板表同语义，不静默夹取）。
     */
    fun milliOf(stringNumber: Int, fret: Int): Int {
        require(stringNumber in 1..FretboardTable.STRING_COUNT) {
            "弦号必须在 1..${FretboardTable.STRING_COUNT}，实际 $stringNumber"
        }
        require(fret in 0..FretboardTable.MAX_FRET) {
            "品位必须在 0..${FretboardTable.MAX_FRET}，实际 $fret"
        }
        return (stringNumber - 1) * STRING_STEP_MILLI +
            fret * FRET_STEP_MILLI +
            if (fret > 0) STOPPED_STRING_MILLI else 0
    }

    /**
     * 某位置的朴素代价值 `milliOf(...) / 1000.0`。
     *
     * 返回 `Double` 是为了直接对接契约里的 `total_cost`/`cost_breakdown`（number 类型）；
     * 需要精确比较时请用 [milliOf] 的整数。
     */
    fun of(stringNumber: Int, fret: Int): Double = milliOf(stringNumber, fret) / 1000.0
}
