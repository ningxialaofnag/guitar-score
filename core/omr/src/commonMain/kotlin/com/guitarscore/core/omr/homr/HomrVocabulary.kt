/*
 * Kotlin port of homr's token vocabulary construction.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/transformer/vocabulary.py` (build_* vocabulary functions).
 * Copyright (c) the homr contributors.
 *
 * This file is part of a derivative work of the homr Library and is licensed
 * under the GNU Affero General Public License v3.0 or later WITH the homr app
 * permission. See core/omr/LICENSE-HOMR.md and core/omr/LICENSE-AGPL-3.0.txt.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

/**
 * homr 1.0.0 的词表构造（`transformer/vocabulary.py` 的构建部分）。
 *
 * 模型的输出 token 下标直接对应这里的顺序，**不能改顺序或增删**；任何改动都要与 homr
 * 参考实现逐项对照（见 `jvmTest` 的 `HomrVocabularyParityTest`）。
 */
object HomrVocabulary {
    const val NONOTE: String = "."
    const val EMPTY: String = "_"
    const val MULTIREST: String = "rest_2m"

    val VALID_TIME_SIGNATURE_DENOMINATORS = intArrayOf(1, 2, 3, 4, 6, 8, 12, 16, 32, 48)

    val DYNAMICS = listOf(
        "pppp", "ppp", "pp", "p", "mp", "mf", "f", "ff", "fff", "sfz", "sffz",
        "fp", "sf", "fz", "rf", "rfz", "sfp", "empty",
    )

    val DYNAMICS_MODIFIER = listOf(
        "piu", "dolce", "poco", "espress", "subito", "atempo", "leggiero", "pocopiu", "sempre",
    )

    val OCTAVE_CLEFS = listOf("clef_G2_8vb", "clef_G2_8va", "clef_F4_8vb", "clef_F4_8va")
    val OCTAVE_SHIFTS = listOf("octaveShift_8va", "octaveShift_8vb")
    const val OCTAVE_SHIFT_STOP: String = "octaveShiftStop"

    val SLURS = listOf("slurStart_slurStop", "slurStart", "slurStop")
    val BEAMS = listOf("beamStart", "beamContinue", "beamStop")

    fun octavesOfClef(clef: String): Int = when {
        clef.endsWith("_8vb") -> -1
        clef.endsWith("_8va") -> 1
        else -> 0
    }

    fun octavesOfShift(shift: String): Int = when (shift) {
        "octaveShift_8va" -> 1
        "octaveShift_8vb" -> -1
        else -> 0
    }

    /** 把 `C4` 这类音名按整数八度移动；不是「字母+数字」的原样返回（同 homr）。 */
    fun transposeOctaves(pitch: String, octaves: Int): String {
        if (octaves == 0 || pitch.length != 2 || !pitch[1].isDigit()) return pitch
        return pitch[0] + (pitch[1] - '0' + octaves).toString()
    }

    fun buildDict(tokens: List<String>): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        tokens.forEachIndexed { i, t ->
            require(t.isNotBlank()) { "Tokens must not be whitespace" }
            require(t.trim() == t) { "Tokens must not contain whitespace: '$t'" }
            require('&' !in t) { "& is reserved as alternatives for chords" }
            require(t !in result) { "Duplicated entry for $t" }
            result[t] = i
        }
        return result
    }

    fun buildRhythm(): Map<String, Int> {
        val rhythm = ArrayList<String>()
        // sequence symbols
        rhythm += listOf("PAD", "BOS", "EOS")
        rhythm += "chord"
        // bar lines
        rhythm += listOf("barline", "doublebarline", "bolddoublebarline")
        rhythm += listOf("repeatStart", "repeatEnd", "repeatEndStart")
        rhythm += listOf("voltaStart", "voltaStop", "voltaDiscontinue")
        // clefs
        rhythm += (3..5).map { "clef_F$it" }
        rhythm += (1..5).map { "clef_C$it" }
        rhythm += (1..2).map { "clef_G$it" }
        rhythm += "clef_TAB5"
        // signatures
        rhythm += (-7..7).map { "keySignature_$it" }
        rhythm += VALID_TIME_SIGNATURE_DENOMINATORS.map { "timeSignature/$it" }
        // multirests
        rhythm += (2..10).map { "rest_${it}m" }
        // durations; same nested product order as Python: base, grace, dots
        val kernBaseDurations = listOf(0, 1, 2, 3, 4, 5, 6, 8, 10, 12, 16, 32, 64, 128)
        val dots = listOf("", ".", "..")
        val grace = listOf("", "G")
        val kernValues = ArrayList<String>()
        for (d in kernBaseDurations) {
            for (g in grace) {
                for (dot in dots) {
                    kernValues += "$d$g$dot"
                }
            }
        }
        val irregularDurations = listOf(7, 11, 13, 18, 20, 21, 22, 24, 26, 28, 30, 34, 36, 40, 48, 56, 96)
        rhythm += kernValues.map { "note_$it" }
        rhythm += irregularDurations.map { "note_$it" }
        rhythm += kernValues.map { "rest_$it" }
        rhythm += irregularDurations.map { "rest_$it" }
        // dynamics
        rhythm += DYNAMICS.map { "dynamic_$it" }
        // octave clefs and shifts (appended last to keep earlier indices stable)
        rhythm += OCTAVE_CLEFS
        rhythm += OCTAVE_SHIFTS
        rhythm += OCTAVE_SHIFT_STOP
        return buildDict(rhythm)
    }

    fun buildLift(): Map<String, Int> =
        buildDict(listOf(NONOTE, EMPTY, "#", "##", "N", "b", "bb"))

    fun buildPosition(): Map<String, Int> =
        buildDict(listOf(NONOTE, "upper", "upper2", "lower", "lower2"))

    fun isLowerPosition(position: String): Boolean = position.startsWith("lower")

    fun isUpperOrHasNoPosition(position: String): Boolean = !isLowerPosition(position)

    /** homr 的 Lieder 数据集上界定的 articulation 词表（顺序与 homr 一致）。 */
    private val ARTICULATIONS_LIEDER = listOf(
        "accent",
        "accent_accentStrong",
        "accent_arpeggiate",
        "accent_arpeggiate_fermata",
        "accent_arpeggiate_staccato",
        "accent_arpeggiate_tenuto",
        "accent_breathMark",
        "accent_breathMark_fermata",
        "accent_fermata",
        "accent_fermata_tremolo",
        "accent_staccatissimo",
        "accent_staccato",
        "accent_staccato_tenuto",
        "accent_staccato_tremolo",
        "accent_staccato_trill",
        "accent_tenuto",
        "accent_tremolo",
        "accent_trill",
        "accentStrong",
        "accentStrong_arpeggiate",
        "accentStrong_arpeggiate_fermata",
        "accentStrong_arpeggiate_staccato",
        "accentStrong_arpeggiate_tenuto",
        "accentStrong_breathMark",
        "accentStrong_breathMark_fermata",
        "accentStrong_fermata",
        "accentStrong_fermata_tremolo",
        "accentStrong_staccatissimo",
        "accentStrong_staccato",
        "accentStrong_staccato_tenuto",
        "accentStrong_staccato_tremolo",
        "accentStrong_staccato_trill",
        "accentStrong_tenuto",
        "accentStrong_tremolo",
        "accentStrong_trill",
        "arpeggiate",
        "arpeggiate_breathMark",
        "arpeggiate_fermata",
        "arpeggiate_fermata_staccato",
        "arpeggiate_fermata_tenuto",
        "arpeggiate_staccatissimo",
        "arpeggiate_staccatissimo_staccato",
        "arpeggiate_staccato",
        "arpeggiate_staccato_tenuto",
        "arpeggiate_tenuto",
        "arpeggiate_tremolo",
        "arpeggiate_trill",
        "breathMark",
        "breathMark_fermata",
        "breathMark_fermata_tenuto",
        "breathMark_staccato",
        "breathMark_tenuto",
        "breathMark_tremolo",
        "breathMark_trill",
        "fermata",
        "fermata_staccato",
        "fermata_tenuto",
        "fermata_tremolo",
        "fermata_trill",
        "fermata_turn",
        "mordent",
        "staccatissimo",
        "staccatissimo_staccato",
        "staccatissimo_staccato_tenuto",
        "staccatissimo_staccato_tenuto_trill",
        "staccatissimo_tenuto",
        "staccato",
        "staccato_tenuto",
        "staccato_tremolo",
        "staccato_trill",
        "staccato_turn",
        "tenuto",
        "tenuto_tremolo",
        "tenuto_trill",
        "tremolo",
        "trill",
        "trill_turn",
        "turn",
    )

    /** 追加在 Lieder 词表之后的、在 PDMX/Lieder 里出现过的组合（顺序与 homr 一致）。 */
    private val ARTICULATIONS_COMBINED = listOf(
        "accent_accentStrong_tremolo",
        "accent_arpeggiate_staccatissimo",
        "accent_fermata_trill",
        "fermata_mordent_staccato_trill",
        "fermata_staccatissimo",
        "mordent_staccato",
        "mordent_trill",
    )

    fun buildArticulation(): Map<String, Int> {
        val articulation = ArrayList<String>()
        articulation += listOf(NONOTE, EMPTY)
        articulation += ARTICULATIONS_LIEDER
        articulation += DYNAMICS_MODIFIER.map { "dynamic_$it" }
        articulation += ARTICULATIONS_COMBINED
        return buildDict(articulation)
    }

    fun buildSlur(): Map<String, Int> {
        val slur = ArrayList<String>()
        slur += listOf(NONOTE, EMPTY)
        slur += SLURS
        for (beam in BEAMS) {
            slur += beam
            slur += SLURS.map { "${beam}_$it" }
        }
        return buildDict(slur)
    }

    fun buildPitch(): Map<String, Int> {
        val pitch = ArrayList<String>()
        pitch += listOf(NONOTE, EMPTY)
        val noteNames = listOf("C", "D", "E", "F", "G", "A", "B")
        // Python: reversed([f"{n}{oct}" for oct, n in product(range(10), names)]) => B9..C0
        for (octave in 9 downTo 0) {
            for (name in noteNames.reversed()) {
                pitch += "$name$octave"
            }
        }
        return buildDict(pitch)
    }
}

/** homr 的六张 token 词表（与 `homr.transformer.vocabulary.Vocabulary` 对应）。 */
class HomrVocabularyMaps {
    val rhythm: Map<String, Int> = HomrVocabulary.buildRhythm()
    val lift: Map<String, Int> = HomrVocabulary.buildLift()
    val articulation: Map<String, Int> = HomrVocabulary.buildArticulation()
    val pitch: Map<String, Int> = HomrVocabulary.buildPitch()
    val slur: Map<String, Int> = HomrVocabulary.buildSlur()
    val position: Map<String, Int> = HomrVocabulary.buildPosition()

    val inverseRhythm: Map<Int, String> = rhythm.reverse()
    val inverseLift: Map<Int, String> = lift.reverse()
    val inverseArticulation: Map<Int, String> = articulation.reverse()
    val inversePitch: Map<Int, String> = pitch.reverse()
    val inverseSlur: Map<Int, String> = slur.reverse()
    val inversePosition: Map<Int, String> = position.reverse()

    private fun Map<String, Int>.reverse(): Map<Int, String> = entries.associate { (k, v) -> v to k }
}
