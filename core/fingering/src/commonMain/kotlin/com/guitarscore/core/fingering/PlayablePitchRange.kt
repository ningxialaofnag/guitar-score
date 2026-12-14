package com.guitarscore.core.fingering

/**
 * 一个**闭区间**的可发声书写音高（MIDI 含两端）。
 *
 * ## 为什么需要它
 *
 * 指板表 [com.guitarscore.core.theory.FretboardTable] 描述的是「这张定弦的 6×20 个位置
 * 分别发出什么音」，它本身不判断这个音是否是产品允许的音域。T-0104 的产品定义是：
 *
 * - 古典吉他有效音域从第 6 弦空弦 **E2 = MIDI 40** 到第 1 弦第 19 品 **B5 = MIDI 83**；
 * - 低于 40 或高于 83 的音一律视为**不可达**，不进入候选枚举。
 *
 * 这两个数字是领域约束，不是物理定律：指板表在特殊定弦下可以低于 40（例如 Drop D
 * 的 6 弦空弦 D2 = 38）。本类把「哪一段音高算数」抽成一个显式参数，让
 * [FretCandidateEnumerator] 的过滤规则只有一个出处，而不是把 40/83 散落在枚举循环里。
 *
 * ## 特殊定弦怎么办
 *
 * 默认区间 [ClassicalGuitar] 与标准定弦的指板完全重合（标准定弦的 120 个位置全部落在
 * 40..83 内）。特殊定弦如果确实要用到更低的音，**显式**构造更宽的区间传进去：
 *
 * ```kotlin
 * // Drop D：承认 6 弦空弦 D2(38) 也是可弹音
 * val wide = PlayablePitchRange(38, 83)
 * FretCandidateEnumerator(GuitarTunings.dropD, wide)
 * ```
 *
 * 默认不自动放宽，是因为「低音弦降弦后能弹更低」是定弦层面的新语义，不该由枚举器
 * 悄悄替产品决定；这条留给定弦/规则层显式表态。
 *
 * @property lowestMidi 最低可发声 MIDI（含），0..127。
 * @property highestMidi 最高可发声 MIDI（含），0..127，且不小于 [lowestMidi]。
 */
data class PlayablePitchRange(
    val lowestMidi: Int,
    val highestMidi: Int,
) {

    init {
        require(lowestMidi in 0..127) { "最低 MIDI 必须在 0..127，实际 $lowestMidi" }
        require(highestMidi in 0..127) { "最高 MIDI 必须在 0..127，实际 $highestMidi" }
        require(lowestMidi <= highestMidi) {
            "音域下界不能高于上界：$lowestMidi..$highestMidi"
        }
    }

    /** 区间内的半音数（两端都算），恒 >= 1。 */
    val noteCount: Int get() = highestMidi - lowestMidi + 1

    /** 该 MIDI 是否落在区间内。 */
    operator fun contains(midi: Int): Boolean = midi in lowestMidi..highestMidi

    override fun toString(): String = "PlayablePitchRange($lowestMidi..$highestMidi)"

    companion object {
        /**
         * 古典吉他产品音域 E2(40)..B5(83)，含两端。
         *
         * 对应 T-0104 的硬性定义；标准定弦下恰好覆盖指板表的全部 120 个位置。
         */
        val ClassicalGuitar: PlayablePitchRange = PlayablePitchRange(40, 83)
    }
}
