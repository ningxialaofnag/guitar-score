package com.guitarscore.core.theory

/**
 * 变调夹（capo）位置：夹在第几品，0 表示不夹。
 *
 * 契约 `contracts/idl/KnowledgeBase.kt` 明确规定 `fretPitch` **不含** capo，
 * capo 由 `Score.capo` 的消费方叠加。因此 [FretboardTable] 的主表始终是「书写音高」
 * （written pitch），[Capo] 只用于 [FretboardTable.soundingMidi] /
 * [FretboardTable.soundingPosition] 这类显式换算入口。
 *
 * 范围与指板一致：0..[FretboardTable.MAX_FRET]（19）。夹在第 19 品在音乐上很罕见，
 * 但它是合法输入；越界直接抛 [IllegalArgumentException]，不做静默夹取。
 *
 * @property fret 0..19。
 */
data class Capo(val fret: Int) {

    init {
        require(fret in 0..FretboardTable.MAX_FRET) {
            "变调夹品位必须在 0..${FretboardTable.MAX_FRET}，实际 $fret"
        }
    }

    companion object {
        /** 不夹变调夹。 */
        val None: Capo = Capo(0)
    }
}
