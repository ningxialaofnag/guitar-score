package com.guitarscore.core.theory

import com.guitarscore.core.model.Pitch

/**
 * 指板上的一个「弦 × 品」位置。
 *
 * 坐标约定（与 `contracts/idl/KnowledgeBase.kt` 一致）：
 * - [stringNumber] 取 1..6，**1 为最细/最高音弦，6 为最粗/最低音弦**；
 * - [fret] 取 0..19，0 表示空弦；
 * - [midi] 是该位置的实际发声音高（不含变调夹，capo 见 [FretboardTable.soundingMidi]）。
 *
 * 音名规则：**统一用升号拼写**，即 `C, C#, D, D#, E, F, F#, G, G#, A, A#, B`。
 * 依据是 `core/model/Pitch.kt`：数据层的 [Pitch.name] / [Pitch.fullName] 只产出升号，
 * 等音（C♯ 与 D♭）在数据层是同一个 [Pitch]；因此这里写 `F#2`，不写 `Gb2`。
 * 降号只由界面在展示时做映射，不进入本表，避免同一 MIDI 出现两套字符串。
 *
 * @property pitchName 带八度的升号音名，例如 `"E2"`、`"F#2"`，恒等于 `Pitch(midi).fullName`。
 */
data class FretPosition(
    val stringNumber: Int,
    val fret: Int,
    val midi: Int,
    val pitchName: String,
) : Comparable<FretPosition> {

    init {
        require(stringNumber in 1..FretboardTable.STRING_COUNT) {
            "弦号必须在 1..${FretboardTable.STRING_COUNT}，实际 $stringNumber"
        }
        require(fret in 0..FretboardTable.MAX_FRET) {
            "品位必须在 0..${FretboardTable.MAX_FRET}，实际 $fret"
        }
        require(midi in 0..127) { "MIDI 音高必须在 0..127，实际 $midi" }
        require(pitchName == Pitch(midi).fullName) {
            "音名必须是升号拼写且与 MIDI 一致：期望 ${Pitch(midi).fullName}，实际 $pitchName"
        }
    }

    /** 该位置对应的模型层音高。 */
    val pitch: Pitch get() = Pitch(midi)

    /** 是否为空弦。 */
    val isOpen: Boolean get() = fret == 0

    /** 同一弦上按品位升序；不同弦按弦号升序。 */
    override fun compareTo(other: FretPosition): Int =
        compareValuesBy(this, other, FretPosition::stringNumber, FretPosition::fret)
}
