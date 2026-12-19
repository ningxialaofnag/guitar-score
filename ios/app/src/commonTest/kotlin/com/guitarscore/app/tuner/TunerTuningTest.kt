package com.guitarscore.app.tuner

import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.Tuning
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** R94：调音器要按乐谱真实定弦（Drop D 等）选弦、锁定与显示音名。 */
class TunerTuningTest {

    @Test
    fun presets_have_exact_open_strings_including_drop_d_and_dadgad() {
        assertEquals(listOf("standard", "drop-d", "dadgad", "half-step-down"), TunerTuning.presets.map { it.id })
        val dropD = TunerTuning.DropD.byNumber
        assertEquals("D2", dropD.getValue(6).label)
        assertEquals(73.42, dropD.getValue(6).frequencyHz, 0.01)
        assertEquals("A2", dropD.getValue(5).label)
        assertEquals("E4", dropD.getValue(1).label)
        assertEquals("6=D 5=A 4=D 3=G 2=B 1=E", TunerTuning.DropD.noteSummary)

        val dadgad = TunerTuning.Dadgad.byNumber
        assertEquals(listOf("D2", "A2", "D3", "G3", "A3", "D4"), (6 downTo 1).map { dadgad.getValue(it).label })
        val halfDown = TunerTuning.HalfStepDown.byNumber
        assertEquals("D#2", halfDown.getValue(6).label)
        assertEquals(39, halfDown.getValue(6).midi)
    }

    @Test
    fun drop_d_core_auto_selects_sixth_d2_instead_of_e2() {
        val core = TunerCore()
        val first = assertNotNull(core.onPitch(73.42, 0.9, strings = TunerTuning.DropD.strings))
        val second = assertNotNull(core.onPitch(73.42, 0.9, strings = TunerTuning.DropD.strings))
        assertEquals(6, second.target.number)
        assertEquals("D2", second.target.label)
        assertEquals("D2", second.noteName)
        assertTrue(second.automatic)
        assertEquals(0.0, second.cents, 1.0)
        assertFalse(first.inTune)
        assertTrue(second.inTune, "Drop D 的 D2 应能判准，不能按标准 E2 读成 −200 音分")
        // 对比：标准定弦下同一频率不是六弦 E2 的准音。
        val standard = assertNotNull(TunerCore().onPitch(73.42, 0.9))
        assertEquals(6, standard.target.number)
        assertEquals("E2", standard.target.label)
        assertTrue(standard.cents < -150.0)
    }

    @Test
    fun manual_lock_uses_same_number_in_current_tuning() {
        val d2 = TunerTuning.DropD.byNumber.getValue(6)
        val core = TunerCore()
        assertNotNull(core.onPitch(73.42, 0.9, target = d2, strings = TunerTuning.DropD.strings))
        val reading = assertNotNull(
            core.onPitch(73.42, 0.9, target = d2, strings = TunerTuning.DropD.strings),
        )
        assertEquals(6, reading.target.number)
        assertEquals("D2", reading.target.label)
        assertFalse(reading.automatic)
        assertEquals(0.0, reading.cents, 1.0)
        assertTrue(reading.inTune)
    }

    @Test
    fun score_tuning_maps_to_preset_or_keeps_custom_name_and_all_six_strings() {
        val dropD = contractTuning(listOf(64, 59, 55, 50, 45, 38), id = "drop_d", name = "Drop D")
        val mapped = tunerTuningForScore(dropD)
        assertEquals("drop-d", mapped.id)
        assertEquals("Drop D", mapped.label)

        val dadgad = contractTuning(listOf(62, 57, 55, 50, 45, 38), id = "dadgad", name = "custom")
        assertEquals("dadgad", tunerTuningForScore(dadgad).id)

        val openG = contractTuning(listOf(62, 59, 55, 50, 43, 38), id = "open_g", name = "Open G")
        val custom = tunerTuningForScore(openG)
        assertEquals("Open G", custom.label)
        assertEquals("score:38-43-50-55-59-62", custom.id)
        assertEquals("6=D 5=G 4=D 3=G 2=B 1=D", custom.noteSummary)

        // 解析器没给名字时不要显示占位 custom；不完整的定弦退回标准，不拦下调音器。
        val unnamed = contractTuning(listOf(62, 59, 55, 50, 43, 38), id = "open_g", name = "custom")
        assertEquals("本曲定弦", tunerTuningForScore(unnamed).label)
        val broken = contractTuning(listOf(64, 59, 55, 50, 45, 999), id = "broken", name = "Broken")
        assertEquals("standard", tunerTuningForScore(broken).id)
    }

    private fun contractTuning(midiByString1to6: List<Int>, id: String, name: String): Tuning =
        Tuning(
            version = "test",
            tuning_id = id,
            name = name,
            strings = (1..6).map { stringId ->
                val midi = midiByString1to6[stringId - 1]
                StringTuning(
                    string_id = stringId,
                    open_pitch_midi = midi,
                    open_pitch_name = NoteNames.ofMidi(midi),
                    open_string_label = "$stringId 弦 ${NoteNames.ofMidi(midi)}",
                )
            },
        )
}
