package com.guitarscore.app.tuner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R38：调音器的 A4 参考音高与手动锁弦，既有纯换算，也有本机偏好文本的容错。 */
class TunerPreferencesTest {

    @Test
    fun preferences_round_trip_auto_and_locked() {
        val auto = decodeTunerPreferences("GS-TUNER-v1;a4=440;lock=0")
        assertEquals(TunerPreferences(440, null), auto)
        val locked = TunerPreferences(referenceA4Hz = 442, lockedString = 4)
        assertEquals("GS-TUNER-v1;a4=442;lock=4", encodeTunerPreferences(locked))
        assertEquals(locked, decodeTunerPreferences(encodeTunerPreferences(locked)))
    }

    @Test
    fun missing_malformed_or_out_of_range_preferences_fall_back_to_null() {
        val bad = listOf(
            "",
            "GS-TUNER-v2;a4=442;lock=4",
            "GS-TUNER-v1;a4=442",
            "GS-TUNER-v1;a4=442;lock=4;extra=1",
            "GS-TUNER-v1;a4=abc;lock=4",
            "GS-TUNER-v1;a4=414;lock=0",
            "GS-TUNER-v1;a4=467;lock=0",
            "GS-TUNER-v1;a4=440;lock=7",
            "GS-TUNER-v1;a4=440;lock=-1",
            "GS-TUNER-v1;a4=440;a4=440",
            "GS-TUNER-v1;a4=440;lock=x",
        )
        for (encoded in bad) {
            assertNull(decodeTunerPreferences(encoded), "不应接受偏好文本：$encoded")
        }
        assertNull(decodeTunerPreferences(null))
        assertEquals(
            TunerPreferences(466, 1),
            decodeTunerPreferences("GS-TUNER-v1;a4=466;lock=1"),
        )
    }

    @Test
    fun normalization_clamps_reference_and_turns_out_of_range_lock_into_auto() {
        assertEquals(
            TunerPreferences(415, null),
            TunerPreferences(referenceA4Hz = 1, lockedString = 0).normalized(),
        )
        assertEquals(
            TunerPreferences(466, 6),
            TunerPreferences(referenceA4Hz = 999, lockedString = 6).normalized(),
        )
        assertEquals(
            "GS-TUNER-v1;a4=466;lock=0",
            encodeTunerPreferences(TunerPreferences(referenceA4Hz = 500, lockedString = 9)),
        )
    }

    @Test
    fun r94_optional_tuning_field_round_trips_and_old_v1_defaults_to_standard() {
        val old = decodeTunerPreferences("GS-TUNER-v1;a4=442;lock=4")
        assertEquals(TunerPreferences(442, 4, TunerTuning.Standard.id), old)

        val dropD = TunerPreferences(referenceA4Hz = 442, lockedString = 4, tuningId = "drop-d")
        val encoded = encodeTunerPreferences(dropD)
        assertEquals("GS-TUNER-v1;a4=442;lock=4;tuning=drop-d", encoded)
        assertEquals(dropD, decodeTunerPreferences(encoded))
        // 标准定弦仍写旧三段，旧备份与应用无需迁移。
        assertEquals("GS-TUNER-v1;a4=442;lock=4", encodeTunerPreferences(TunerPreferences(442, 4)))

        for (bad in listOf(
            "GS-TUNER-v1;a4=442;lock=4;tuning=no-such",
            "GS-TUNER-v1;a4=442;lock=4;tuning=",
            "GS-TUNER-v1;a4=442;lock=4;tuning=drop-d;tuning=dadgad",
            "GS-TUNER-v1;a4=442;lock=4;tuning=drop-d;extra=1",
        )) {
            assertNull(decodeTunerPreferences(bad), "不应接受偏好文本：$bad")
        }
        assertEquals(
            TunerTuning.Standard.id,
            TunerPreferences(tuningId = "no-such").normalized().tuningId,
        )
    }

    @Test
    fun reference_pitch_442_moves_string_frequency_and_cents_together() {
        val e4 = StandardTuning.byNumber.getValue(1)
        assertEquals(329.63, e4.frequencyAt(440.0), 0.01)
        assertEquals(331.12, e4.frequencyAt(442.0), 0.01)

        val core = TunerCore()
        val reading = assertNotNull(
            core.onPitch(e4.frequencyHz, 0.9, target = e4, referenceA4Hz = 442.0),
        )
        assertEquals("E4", reading.noteName)
        assertEquals(-7.85, reading.cents, 0.05)
        assertEquals(442.0, reading.referenceA4Hz)
        assertFalse(reading.inTune)
        assertEquals(TuneAdvice.FLAT, reading.advice())
    }

    @Test
    fun reference_pitch_415_is_about_a_semitone_above_440_target_for_e4() {
        val e4 = StandardTuning.byNumber.getValue(1)
        val core = TunerCore()
        val reading = assertNotNull(
            core.onPitch(e4.frequencyHz, 0.9, target = e4, referenceA4Hz = 415.0),
        )
        assertEquals(101.27, reading.cents, 0.1)
        assertEquals(TuneAdvice.SHARP, reading.advice())
    }

    @Test
    fun in_tune_follows_reference_not_hardcoded_440() {
        val e4 = StandardTuning.byNumber.getValue(1)
        val at442 = e4.frequencyAt(442.0)
        val auto = TunerCore()
        val first = assertNotNull(auto.onPitch(at442, 0.9, referenceA4Hz = 442.0))
        val second = assertNotNull(auto.onPitch(at442, 0.9, referenceA4Hz = 442.0))
        assertFalse(first.inTune, "第一帧还没有连续两帧准")
        assertTrue(second.inTune, "442 Hz 的 E4 应对 442 参考准")
        assertEquals(1, second.target.number)

        val wrongReference = TunerCore()
        val stale = assertNotNull(wrongReference.onPitch(at442, 0.9, referenceA4Hz = 440.0))
        assertEquals(7.85, stale.cents, 0.05)
        assertFalse(stale.inTune)
    }

    @Test
    fun manual_lock_uses_the_locked_string_even_after_reference_change() {
        val e2 = StandardTuning.byNumber.getValue(6)
        val core = TunerCore()
        val reading = assertNotNull(
            core.onPitch(196.0, 0.9, target = e2, referenceA4Hz = 442.0),
        )
        assertEquals(6, reading.target.number)
        assertFalse(reading.automatic)
        // G3 对 442 Hz 下的 E2 仍是 E2 的 +? 音分，不按另一个弦/另一个参考重选。
        assertEquals(
            centsBetween(196.0, e2.frequencyAt(442.0)),
            reading.cents,
            1e-9,
        )
        assertTrue(reading.cents > 1000.0)
    }
}
