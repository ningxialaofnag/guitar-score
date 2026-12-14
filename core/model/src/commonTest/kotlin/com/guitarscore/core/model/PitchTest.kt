package com.guitarscore.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PitchTest {

    @Test
    fun midi60_isC4() {
        val pitch = Pitch(60)
        assertEquals(0, pitch.pitchClass)
        assertEquals(4, pitch.octave)
        assertEquals("C", pitch.name)
        assertEquals("C4", pitch.fullName)
    }

    @Test
    fun sharpIsSpelledWithHash() {
        assertEquals("C#4", Pitch(61).fullName)
        assertEquals("A#3", Pitch(58).fullName)
    }

    @Test
    fun fromName_roundTrips() {
        assertEquals(61, Pitch.fromName("C#", 4).midi)
        assertEquals(60, Pitch.fromName("C", 4).midi)
        assertEquals(58, Pitch.fromName("Bb", 3).midi)
    }

    @Test
    fun transposeKeepsMidiArithmetic() {
        assertEquals(Pitch(64), Pitch(60).transposed(4))
    }

    @Test
    fun invalidMidiIsRejected() {
        assertFailsWith<IllegalArgumentException> { Pitch(-1) }
        assertFailsWith<IllegalArgumentException> { Pitch(128) }
    }
}

class TuningTest {

    @Test
    fun standardTuningIsSixStringsLowToHigh() {
        val tuning = Tuning.Standard
        assertEquals(6, tuning.stringCount)
        assertEquals(listOf(40, 45, 50, 55, 59, 64), tuning.pitches.map { it.midi })
        assertEquals("E2", tuning.pitchOfString(6).fullName)
        assertEquals("E4", tuning.pitchOfString(1).fullName)
    }

    @Test
    fun wrongStringCountIsRejected() {
        assertFailsWith<IllegalArgumentException> { Tuning(listOf(Pitch(40))) }
    }

    @Test
    fun nonAscendingTuningIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            Tuning(listOf(Pitch(50), Pitch(40), Pitch(45), Pitch(55), Pitch(59), Pitch(64)))
        }
    }

    @Test
    fun stringNumberOutOfRangeIsRejected() {
        assertFailsWith<IllegalArgumentException> { Tuning.Standard.pitchOfString(0) }
        assertFailsWith<IllegalArgumentException> { Tuning.Standard.pitchOfString(7) }
    }

    @Test
    fun pitchesAreComparable() {
        assertTrue(Pitch(40) < Pitch(64))
    }
}
