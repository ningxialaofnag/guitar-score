package com.guitarscore.app.tuner

/**
 * 调音器五线谱参照的纯逻辑（T-0303 工具补强，2026-12-16 用户要求）。
 *
 * 用「吉他记谱音高」把当前音放到 C 调（无调号）高音谱表上：吉他记谱比实际发声音高高八度，
 * 所以低音 E2 画成 E3、高音 E4 画成 E5。低音 E 因此只需三条下加线，不会因为实际音高
 * 落在谱表下方六七条加线处而挤成一团。显示音名仍用实际音高（见 `TunerReading.noteName`），
 * 谱表只负责给出「当前是什么音、在五线谱的哪条线/间」的直观参照。
 */
internal data class StaffPitch(
    /** 实际发声音高（MIDI；A4 = 69）。 */
    val soundingMidi: Int,
    /** 吉他记谱音高（实际音高 + 12）。 */
    val writtenMidi: Int,
    /**
     * 相对高音谱表第一线 E4 的位置，单位是「线/间」的半格：
     * 0 = 第一线 E4，1 = 第一间 F4，-1 = 下加一间 D4，-2 = 下加一线 C4。
     */
    val stepsFromBottomLine: Int,
    /** 是否在符头左侧画升号。C 调无调号，黑键音一律用升号拼写。 */
    val sharp: Boolean,
)

/**
 * 实际音高 → 谱表位置。写谱用升号体系（C#、D#、F#、G#、A#），与 `NoteNames` 一致。
 * 超出常规音域的值也按同一公式给出位置，由绘制侧自行决定是否截断。
 */
internal fun staffPitchForSoundingMidi(soundingMidi: Int): StaffPitch {
    val written = soundingMidi + 12
    val pitchClass = ((written % 12) + 12) % 12
    val letter = LETTER_INDEX[pitchClass]
    val octave = written / 12 - 1
    // 以高音谱表第一线 E4 为零点：E4 = 4 * 7 + 2。
    val steps = octave * 7 + letter - E4_DIATONIC_INDEX
    return StaffPitch(
        soundingMidi = soundingMidi,
        writtenMidi = written,
        stepsFromBottomLine = steps,
        sharp = SHARP_PITCH_CLASSES.contains(pitchClass),
    )
}

/** 取当前读数最近的音（与界面显示的 `noteName` 同一套十二平均律口径）。 */
internal fun staffPitchForReading(reading: TunerReading): StaffPitch =
    staffPitchForSoundingMidi(NoteNames.nearest(reading.frequencyHz, reading.referenceA4Hz).first)

/** 0..11 的每个音级对应的记谱字母序号（C=0, D=1, E=2, F=3, G=4, A=5, B=6）。 */
private val LETTER_INDEX = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)
private val SHARP_PITCH_CLASSES = setOf(1, 3, 6, 8, 10)
private const val E4_DIATONIC_INDEX = 4 * 7 + 2
