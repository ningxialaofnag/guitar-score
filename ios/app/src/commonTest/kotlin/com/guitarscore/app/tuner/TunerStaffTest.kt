package com.guitarscore.app.tuner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 调音器五线谱参照的坐标逻辑（2026-12-16）：吉他记谱比实际音高高八度，
 * 高音谱表第一线 E4 为零点；标准定弦六根空弦都落在一个谱表内。
 */
class TunerStaffTest {
    @Test
    fun standardTuningMapsToWrittenPitchesOnOneTrebleStaff() {
        // 实际音高 → (记谱音高, 相对第一线 E4 的线/间步数)。
        // E3=三条下加线下方的间；A3=下加二线上；D4=下加一间；G4=第二线；
        // B4=第三线；E5=第四间。六根弦跨 -7..+7，正好一个八度。
        val expected = listOf(
            40 to (52 to -7), // 6 弦 E2 → 记谱 E3
            45 to (57 to -4), // 5 弦 A2 → 记谱 A3
            50 to (62 to -1), // 4 弦 D3 → 记谱 D4
            55 to (67 to 2), // 3 弦 G3 → 记谱 G4
            59 to (71 to 4), // 2 弦 B3 → 记谱 B4
            64 to (76 to 7), // 1 弦 E4 → 记谱 E5
        )
        for ((sounding, pitch) in expected) {
            val staff = staffPitchForSoundingMidi(sounding)
            assertEquals(sounding, staff.soundingMidi)
            assertEquals(pitch.first, staff.writtenMidi, "actual $sounding must be written +12")
            assertEquals(pitch.second, staff.stepsFromBottomLine, "actual $sounding staff position")
            assertFalse(staff.sharp, "standard tuning has no sharps")
        }
        assertEquals(StandardTuning.strings.map { it.midi }.sorted(), expected.map { it.first }.sorted())
    }

    @Test
    fun blackKeysUseSharpsAndLandOnTheirDiatonicPosition() {
        // 实际 C#4 → 记谱 C#5：C5 是第三间（steps=5），左侧加升号。
        val cSharp = staffPitchForSoundingMidi(61)
        assertEquals(73, cSharp.writtenMidi)
        assertEquals(5, cSharp.stepsFromBottomLine)
        assertTrue(cSharp.sharp)

        // 实际 A#2 → 记谱 A#3：A3 是下加二线（steps=-4），左侧加升号。
        val aSharp = staffPitchForSoundingMidi(46)
        assertEquals(58, aSharp.writtenMidi)
        assertEquals(-4, aSharp.stepsFromBottomLine)
        assertTrue(aSharp.sharp)

        // 自然 C 不是升号，但和 C# 位置一样在第三间。
        val cNatural = staffPitchForSoundingMidi(60)
        assertEquals(72, cNatural.writtenMidi)
        assertEquals(5, cNatural.stepsFromBottomLine)
        assertFalse(cNatural.sharp)
    }

    @Test
    fun octaveBoundaryMovesOneDiatonicStepFromLineToSpace() {
        val b3 = staffPitchForSoundingMidi(59) // 记谱 B4，第三线
        val c4 = staffPitchForSoundingMidi(60) // 记谱 C5，第三间
        assertEquals(4, b3.stepsFromBottomLine)
        assertEquals(5, c4.stepsFromBottomLine)
        assertEquals(b3.stepsFromBottomLine + 1, c4.stepsFromBottomLine)
    }

    @Test
    fun readingUsesNearestSoundingPitchAndWrittenOctave() {
        val reading = TunerReading(
            frequencyHz = 440.0,
            rawFrequencyHz = 440.0,
            noteName = "A4",
            target = StandardTuning.byNumber.getValue(1),
            cents = 0.0,
            confidence = 0.95,
            automatic = true,
            inTune = true,
            windowSize = 5,
        )
        val staff = staffPitchForReading(reading)
        assertEquals(69, staff.soundingMidi)
        assertEquals(81, staff.writtenMidi, "A4 sounds as written A5 (+12)")
        assertEquals(10, staff.stepsFromBottomLine, "A5 sits on one ledger line above the staff")
        assertFalse(staff.sharp)
    }
}
