package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable

/**
 * 左手手指，编号与契约 `left_finger` 一致：1 = 食指，2 = 中指，3 = 无名指，4 = 小指。
 *
 * 界面显示用 [symbol]（⓵⓶⓷⓸）；数据层只认 [number]。空弦**没有**左手手指，
 * 在 [FretCandidate.leftFinger] 里是 `null`，与 `contracts/schema/fingering-result` 的
 * `"description": "空弦为 null"` 一致。
 */
enum class LeftFinger(val number: Int, val symbol: String) {
    /** ⓵ 食指。 */
    INDEX(1, "⓵"),

    /** ⓶ 中指。 */
    MIDDLE(2, "⓶"),

    /** ⓷ 无名指。 */
    RING(3, "⓷"),

    /** ⓸ 小指。 */
    PINKY(4, "⓸"),
    ;

    companion object {
        /** 按契约编号取手指；越界抛 [IllegalArgumentException]（调用方缺陷）。 */
        fun ofNumber(number: Int): LeftFinger =
            entries.firstOrNull { it.number == number }
                ?: throw IllegalArgumentException("左手手指编号必须在 1..4，实际 $number")

        /**
         * 单音场景下的**自然手指初判**（T-0104 只做初判，T-0105 会按手型重排）。
         *
         * 规则刻意保持可解释、可复现：
         *
         * | 品位 | 手指 | 依据 |
         * |---|---|---|
         * | 0 | `null` | 空弦不占左手 |
         * | 1..4 | 与品位同号（1→⓵ … 4→⓸） | 第一把位的自然指法：品 1 食指、品 2 中指… |
         * | 5..19 | ⓵ 食指 | 单音没有手型上下文时，最省力的假设是「把位 = 该品」，食指按该品 |
         *
         * 注意 `5..19 → 食指` **不是**说这些音只能用食指弹。同一个音（例如第 2 弦
         * 第 8 品）在第三把位可以用小指，在第八把位可以用食指；单音枚举没有句子上下文，
         * 无法判断该用哪个把位。这里给的是「不换把、不伸展」的初值，属于可后续调整的
         * 提示，不参与硬约束。
         *
         * @param fret 0..[FretboardTable.MAX_FRET]。
         * @throws IllegalArgumentException 品位越界。
         */
        fun naturalForSingleNote(fret: Int): LeftFinger? {
            require(fret in 0..FretboardTable.MAX_FRET) {
                "品位必须在 0..${FretboardTable.MAX_FRET}，实际 $fret"
            }
            return when (fret) {
                0 -> null
                in 1..4 -> ofNumber(fret)
                else -> INDEX
            }
        }
    }
}
