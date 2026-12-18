package com.guitarscore.app

import com.guitarscore.contract.bridge.toContractTuning
import com.guitarscore.core.model.Tuning as ModelTuning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** R76：顶栏定弦摘要读 Score.tuning 实值，不把特殊定弦误写成标准定弦。 */
class TuningSummaryTest {

    @Test
    fun standard_tuning_is_listed_by_string_number_without_octave() {
        val standard = ModelTuning.Standard.toContractTuning(tuningId = "standard")
        assertEquals("1=E 2=B 3=G 4=D 5=A 6=E", tuningSummary(standard))
    }

    @Test
    fun drop_d_says_six_is_d_not_e() {
        val standard = ModelTuning.Standard.toContractTuning(tuningId = "standard")
        val dropD = standard.copy(
            tuning_id = "drop_d",
            strings = standard.strings.map { string ->
                if (string.string_id == 6) {
                    string.copy(open_pitch_midi = 38, open_pitch_name = "D2", open_string_label = "6 弦 D")
                } else {
                    string
                }
            },
        )
        val summary = tuningSummary(dropD)
        assertEquals("1=E 2=B 3=G 4=D 5=A 6=D", summary)
        assertNotEquals(tuningSummary(standard), summary, "特殊定弦不能继续显示标准弦名")
    }

    @Test
    fun summary_is_sorted_by_string_number_not_input_order() {
        val standard = ModelTuning.Standard.toContractTuning(tuningId = "standard")
        val reversed = standard.copy(strings = standard.strings.reversed())
        assertEquals("1=E 2=B 3=G 4=D 5=A 6=E", tuningSummary(reversed))
    }
}
