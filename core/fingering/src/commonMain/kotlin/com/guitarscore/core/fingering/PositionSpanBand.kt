package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable

/**
 * 伸展跨度的按把位分段（路线 §6.1 / H-11）。
 *
 * 路线表（初始工程值）：
 *
 * | 把位区间 | 舒适跨度 | 极限跨度 |
 * |---|---|---|
 * | 1–4 品 | 3 品 | 4 品 |
 * | 5–8 品 | 4 品 | 5 品 |
 * | 9 品以上 | 5 品 | 6 品 |
 *
 * 这里的「跨度」是 `最高按弦品 - 最低按弦品`，与 [HandShape.span] /
 * [ChordConstraints.span] 同口径。把位 0 是开放的食指锚点（例如只用 ⓶⓷ 按 1/2 品时
 * 反推出来的位置），按最低一段处理——它和第一把位一样处在琴枕端，品距最大。
 *
 * **与 [TensionModel] 的 [PositionBand] 是两套不同口径**：TensionModel 的四段
 * （0–2 / 3–5 / 6–9 / 10+）服务于连续软代价；本表三段严格照路线 §6.1 用于硬跨度上限。
 * 两者不互相代替。舒适跨度只作记录与后续软代价对表用，硬约束只看 [extremeSpanFrets]。
 */
enum class PositionSpanBand(
    val positionRange: IntRange,
    val comfortableSpanFrets: Int,
    val extremeSpanFrets: Int,
    val label: String,
) {
    /** 低把位（含开放把位 0）：琴枕端品距最大。 */
    LOW(0..4, 3, 4, "低把位 0–4 品"),

    /** 中把位。 */
    MID(5..8, 4, 5, "中把位 5–8 品"),

    /** 高把位：第 9 品起。 */
    HIGH(9..FretboardTable.MAX_FRET, 5, 6, "高把位 9–${FretboardTable.MAX_FRET} 品"),
    ;

    /** 该段在「自然三品」之外多允许的伸展品数，供硬约束换算每根手指的可及。 */
    val extraStretchFrets: Int get() = extremeSpanFrets - 3

    companion object {
        /** 按契约 `position`（食指所在品，0 = 开放把位）取段。 */
        fun of(position: Int): PositionSpanBand {
            require(position in 0..FretboardTable.MAX_FRET) {
                "把位必须在 0..${FretboardTable.MAX_FRET}，实际 $position"
            }
            return entries.first { position in it.positionRange }
        }
    }
}
