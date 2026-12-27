package com.guitarscore.core.omr

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.PitchStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OmrPitchTest {

    private val decoder = OmrPitchDecoder()

    @Test
    fun trebleStaffStepsMapToWrittenPitches() {
        // 高音谱号顶线 F5，向下每半格退一个全音阶级数。
        val expected = listOf(
            -2 to "A5",
            -1 to "G5",
            0 to "F5",
            1 to "E5",
            2 to "D5",
            3 to "C5",
            4 to "B4",
            5 to "A4",
            6 to "G4",
            7 to "F4",
            8 to "E4",
            9 to "D4",
            10 to "C4",
        )
        for ((step, name) in expected) {
            val pitch = decoder.decode(OmrClef.TREBLE, step)
            assertEquals(name, "${pitch.step}${pitch.octave}", "staffStep=$step")
            assertEquals(0, pitch.alter)
        }
    }

    @Test
    fun clefTopLinesMatchStandardNotation() {
        fun top(clef: OmrClef): String = decoder.decode(clef, 0).let { "${it.step}${it.octave}" }
        assertEquals("F5", top(OmrClef.TREBLE))
        assertEquals("F5", top(OmrClef.TREBLE_8VB))
        assertEquals("A3", top(OmrClef.BASS))
        assertEquals("G4", top(OmrClef.ALTO))
        assertEquals("E4", top(OmrClef.TENOR))
    }

    @Test
    fun guitarClefSoundsOctaveLowerThanWritten() {
        val writtenTop = decoder.decode(OmrClef.TREBLE_8VB, 0)
        assertEquals(PitchStep.F, writtenTop.step)
        assertEquals(5, writtenTop.octave)
        assertEquals(77, writtenTop.writtenMidi)
        assertEquals(65, writtenTop.soundingMidi(OmrClef.TREBLE_8VB), "书写 F5 发 F4")
        assertEquals(77, writtenTop.soundingMidi(OmrClef.TREBLE), "普通高音谱号不移八度")

        val lowE = decoder.decode(OmrClef.TREBLE_8VB, 8) // 底线 E4 书写
        assertEquals(PitchStep.E, lowE.step)
        assertEquals(4, lowE.octave)
        assertEquals(52, lowE.soundingMidi(OmrClef.TREBLE_8VB), "书写 E4 发 E3")

        assertEquals(57, decoder.decode(OmrClef.BASS, 0).soundingMidi(OmrClef.BASS), "低音谱号顶线 A3")
        assertEquals(60, decoder.decode(OmrClef.TREBLE, 10).writtenMidi, "下加一线 C4 = 60")
    }

    @Test
    fun keySignatureAltersStepsInFifthsOrder() {
        val sharpSteps = listOf(PitchStep.F, PitchStep.C, PitchStep.G, PitchStep.D, PitchStep.A, PitchStep.E, PitchStep.B)
        for (fifths in 1..7) {
            for ((index, step) in sharpSteps.withIndex()) {
                assertEquals(if (index < fifths) 1 else 0, decoder.keyAlterFor(fifths, step), "fifths=$fifths step=$step")
            }
        }
        val flatSteps = listOf(PitchStep.B, PitchStep.E, PitchStep.A, PitchStep.D, PitchStep.G, PitchStep.C, PitchStep.F)
        for (fifths in -7..-1) {
            for ((index, step) in flatSteps.withIndex()) {
                assertEquals(if (index < -fifths) -1 else 0, decoder.keyAlterFor(fifths, step), "fifths=$fifths step=$step")
            }
        }
        for (step in sharpSteps) {
            assertEquals(0, decoder.keyAlterFor(0, step))
        }
        assertFailsWith<IllegalArgumentException> { decoder.keyAlterFor(8, PitchStep.C) }
        assertFailsWith<IllegalArgumentException> { decoder.keyAlterFor(-8, PitchStep.C) }
    }

    @Test
    fun keySignatureAndAccidentalApplyToDecodedPitch() {
        // 高音谱号顶线 F：D 大调（2 升）→ F#5。
        val fSharp = decoder.decode(OmrClef.TREBLE_8VB, 0, keyFifths = 2)
        assertEquals(PitchStep.F, fSharp.step)
        assertEquals(1, fSharp.alter)
        assertEquals(78, fSharp.writtenMidi)
        assertEquals(66, fSharp.soundingMidi(OmrClef.TREBLE_8VB))

        // 临时还原记号覆盖调号 → F5。
        val fNatural = decoder.decode(OmrClef.TREBLE_8VB, 0, keyFifths = 2, accidental = AccidentalDisplay.NATURAL)
        assertEquals(0, fNatural.alter)
        assertEquals(77, fNatural.writtenMidi)

        // 降号调 + 临时升号：还原为相对自然的 +1（覆盖调号降号）。
        val raised = decoder.decode(OmrClef.TREBLE, 0, keyFifths = -2, accidental = AccidentalDisplay.SHARP)
        assertEquals(1, raised.alter)

        // 与调号无关的音不受影响。
        val g = decoder.decode(OmrClef.TREBLE, 6, keyFifths = 2)
        assertEquals(PitchStep.G, g.step)
        assertEquals(0, g.alter)

        assertEquals(2, decoder.decode(OmrClef.TREBLE, 0, accidental = AccidentalDisplay.DOUBLE_SHARP).alter)
        assertEquals(-2, decoder.decode(OmrClef.TREBLE, 0, accidental = AccidentalDisplay.DOUBLE_FLAT).alter)
        assertEquals(-1, decoder.decode(OmrClef.TREBLE, 0, accidental = AccidentalDisplay.FLAT).alter)
    }

    @Test
    fun rejectsInvalidKeyFifthsAndAlter() {
        assertFailsWith<IllegalArgumentException> { decoder.decode(OmrClef.TREBLE, 0, keyFifths = 8) }
        assertFailsWith<IllegalArgumentException> { decoder.decode(OmrClef.TREBLE, 0, keyFifths = -8) }
        assertFailsWith<IllegalArgumentException> { OmrPitch(PitchStep.C, 4, 3) }
        assertFailsWith<IllegalArgumentException> { OmrSystemReading(keyFifths = 9) }
    }
}
