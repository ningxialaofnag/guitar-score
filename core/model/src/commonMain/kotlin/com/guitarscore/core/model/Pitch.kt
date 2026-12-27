package com.guitarscore.core.model

/**
 * 十二平均律下的一个音高，唯一权威表示是 MIDI 音符号（0..127）。
 *
 * core/ 的模型层不许出现频域/采样率/音频设备概念——那是 audio 模块的事。
 * 名字只用于界面与调试，不参与比较；等音（C♯ 与 D♭）在数据层是同一个 Pitch。
 */
data class Pitch(val midi: Int) : Comparable<Pitch> {

    init {
        require(midi in 0..127) { "MIDI 音高必须在 0..127，实际 $midi" }
    }

    /** 音级 0..11，0 = C。 */
    val pitchClass: Int get() = midi % 12

    /** 科学音高记法的八度：MIDI 60 = C4。 */
    val octave: Int get() = midi / 12 - 1

    /** 不带升/降号的音名，如 "C"、"D"。 */
    val letter: String get() = LETTERS[pitchClass]

    /** 带升降号的音名，如 "C"、"C#"；本版本只用升号，降号由界面决定怎么显示。 */
    val name: String get() = letter + if (SHARP_NAMES[pitchClass]) "#" else ""

    /** 带八度的完整名字，如 "C#4"。 */
    val fullName: String get() = name + octave

    fun transposed(semitones: Int): Pitch = Pitch(midi + semitones)

    override fun compareTo(other: Pitch): Int = midi.compareTo(other.midi)

    companion object {
        private val LETTERS = listOf("C", "C", "D", "D", "E", "F", "F", "G", "G", "A", "A", "B")
        private val SHARP_NAMES = listOf(false, true, false, true, false, false, true, false, true, false, true, false)

        fun fromName(name: String, octave: Int): Pitch {
            val letter = name.firstOrNull()?.uppercaseChar()
                ?: throw IllegalArgumentException("音名不能为空")
            val base = LETTERS.indexOf(letter.toString())
            require(base >= 0) { "无法识别的音名：$name" }
            val accidental = name.drop(1).count { it == '#' } - name.drop(1).count { it == 'b' }
            return Pitch((octave + 1) * 12 + base + accidental)
        }
    }
}
