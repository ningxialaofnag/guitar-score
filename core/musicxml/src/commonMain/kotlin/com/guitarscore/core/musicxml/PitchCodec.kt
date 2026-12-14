package com.guitarscore.core.musicxml

import com.guitarscore.contract.PitchStep

/*
 * 音高拼写与 XML 文本转义 —— 导入/导出共用的最小换算。
 *
 * 分工（与契约字段语义一致）：
 * - `Event.step / alter / octave / pitch_name` 保存**谱面书写拼写**（MusicXML `<pitch>` 原文），
 *   导出时逐字写回，往返稳定；`pitch_name` 是这份拼写的可读形式（`F#4`、`Bb3`、`C5`），
 *   不是发声音名 —— 排版层按它做纵向定位，谱号八度位移不能渗进来；
 * - `Event.pitch_midi` 保存**发声音高**。古典吉他常用
 *   `G2 + <clef-octave-change>-1</clef-octave-change>` 的移八度谱号，书写音高比
 *   实音高一 octave，因此 sounding = written + 12 * clefOctaveChange。
 *   这样「八度位移」是音高语义的一部分，而不是被当成排版噪声丢掉。
 */

internal object PitchCodec {

    /** 音名顺序，与 [PitchStep] 的声明顺序一致。 */
    val STEP_NAMES: List<String> = listOf("C", "D", "E", "F", "G", "A", "B")

    /** 各音名到 C 的半音数。 */
    private val STEP_SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /** 音名下标（C=0..B=6），未知返回 null。 */
    fun stepIndex(step: String): Int? {
        val normalized = step.trim().uppercase()
        val index = STEP_NAMES.indexOf(normalized)
        return if (index >= 0) index else null
    }

    fun stepAt(index: Int): PitchStep = PitchStep.valueOf(STEP_NAMES[index])

    /** 书写音高 → MIDI；超出 0..127 返回 null。 */
    fun midiOf(stepIndex: Int, alter: Int, octave: Int): Int? {
        if (octave < -2 || octave > 10) return null
        val value = 12 * (octave + 1) + STEP_SEMITONES[stepIndex] + alter
        return if (value in 0..127) value else null
    }

    /**
     * 书写拼写 → 音名，例如 `(F, 1, 4)` → "F#4"、`(B, -1, 3)` → "Bb3"。
     *
     * 这是 `Event.pitch_name` 的唯一来源：它属于**书写侧**（与 `step/alter/octave`
     * 同一口径），不是从发声 MIDI 反推的名字。反推会抹掉两件事：
     * 降号的拼写（B♭ 变 A♯）、以及谱号八度位移（`G2 + clef-octave-change=-1`
     * 下书写 C5 发 C4，反推得到 "C4"，排版层照它定位就整页低一个八度）。
     *
     * 重升/重降按 alter 重复记 `#`/`b`（"C##4"、"Bbb3"），与 MusicXML `<alter>` 一一对应，
     * 也与 `VerticalMapper.diatonicIndexOf` 的「首字母 + 末位八度」读法兼容。
     */
    fun writtenName(stepIndex: Int, alter: Int, octave: Int): String = buildString {
        append(STEP_NAMES[stepIndex])
        repeat(alter.coerceAtLeast(0)) { append('#') }
        repeat((-alter).coerceAtLeast(0)) { append('b') }
        append(octave)
    }

    /** `accidental_display` 的 wire 值，用于事件字段与回写。 */
    fun accidentalWire(value: String): String = ACCIDENTALS.getValue(value)

    /** MusicXML `<accidental>` 文本 → 契约 [com.guitarscore.contract.AccidentalDisplay] wire 值。 */
    val ACCIDENTALS: Map<String, String> = mapOf(
        "natural" to "natural",
        "sharp" to "sharp",
        "flat" to "flat",
        "double-sharp" to "double_sharp",
        "sharp-sharp" to "double_sharp",
        "double-flat" to "double_flat",
        "flat-flat" to "double_flat",
        // 还原记号在 MusicXML 里也写作 "natural"；quarter-tone 等微分音不映射。
    )

    /** 契约 wire 值 → MusicXML `<accidental>` 文本；未知返回 null。 */
    fun accidentalXml(wire: String): String? = when (wire) {
        "natural" -> "natural"
        "sharp" -> "sharp"
        "flat" -> "flat"
        "double_sharp" -> "double-sharp"
        "double_flat" -> "double-flat"
        else -> null
    }
}

/** XML 文本/属性转义。只处理会让解析器误解的字符。 */
internal object XmlEscape {

    fun text(value: String): String {
        if (value.none { it == '&' || it == '<' || it == '>' }) return value
        return buildString(value.length + 8) {
            for (c in value) {
                when (c) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    else -> append(c)
                }
            }
        }
    }

    fun attribute(value: String): String {
        if (value.none { it == '&' || it == '<' || it == '>' || it == '"' || it == '\n' || it == '\r' }) {
            return value
        }
        return buildString(value.length + 8) {
            for (c in value) {
                when (c) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\n', '\r' -> append(' ')
                    else -> append(c)
                }
            }
        }
    }
}
