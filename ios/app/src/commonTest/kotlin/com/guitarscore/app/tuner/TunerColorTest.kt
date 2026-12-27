package com.guitarscore.app.tuner

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 调音器 2026-12-15 第二版用户要求：
 * - 一弦在最上面、六弦在最下面，音名 E B G D A E；
 * - 音低=黄、音高=红，越接近目标越绿；±5 音分内是纯绿；
 * - 黄底用深色字、绿/红底用白字。
 */
class TunerColorTest {
    @Test
    fun strings_are_ordered_one_at_top_to_six_at_bottom() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6), TUNER_STRING_ORDER)
        assertEquals(
            listOf("E", "B", "G", "D", "A", "E"),
            TUNER_STRING_ORDER.map { StandardTuning.byNumber.getValue(it).label.take(1) },
        )
    }

    @Test
    fun in_tune_is_pure_green_regardless_of_side() {
        assertEquals(TUNE_GREEN, tuningColor(0.0, inTune = true))
        assertEquals(TUNE_GREEN, tuningColor(-4.0, inTune = true))
        assertEquals(TUNE_GREEN, tuningColor(4.0, inTune = true))
        // 还没攒够稳定帧（inTune=false）但已在 ±5 音分内时也已经是绿色。
        assertEquals(TUNE_GREEN, tuningColor(4.0, inTune = false))
    }

    @Test
    fun flat_extreme_is_yellow_and_sharp_extreme_is_red() {
        assertEquals(TUNE_FLAT_YELLOW, tuningColor(-50.0, inTune = false))
        assertEquals(TUNE_SHARP_RED, tuningColor(50.0, inTune = false))
        // 黄：红+绿高、蓝低；红：红高、绿蓝低。
        val yellow = tuningColor(-50.0, inTune = false)
        assertTrue(yellow.red > 0.8f && yellow.green > 0.6f && yellow.blue < 0.2f)
        val red = tuningColor(50.0, inTune = false)
        assertTrue(red.red > 0.7f && red.green < 0.4f && red.blue < 0.4f)
    }

    @Test
    fun color_approaches_green_as_pitch_approaches_target() {
        fun distanceToGreen(color: Color): Float =
            abs(color.red - TUNE_GREEN.red) + abs(color.green - TUNE_GREEN.green) + abs(color.blue - TUNE_GREEN.blue)
        for (side in listOf(-1.0, 1.0)) {
            val far = distanceToGreen(tuningColor(side * 50.0, inTune = false))
            val mid = distanceToGreen(tuningColor(side * 25.0, inTune = false))
            val near = distanceToGreen(tuningColor(side * 6.0, inTune = false))
            assertTrue(far > mid && mid > near, "side=$side: far=$far mid=$mid near=$near")
            assertTrue(near < 0.05f, "side=$side 接近目标时应当接近绿色：$near")
        }
    }

    @Test
    fun text_contrast_switches_for_yellow() {
        assertEquals(Color(0xFF2B2A26), contrastingText(TUNE_FLAT_YELLOW))
        assertEquals(Color.White, contrastingText(TUNE_GREEN))
        assertEquals(Color.White, contrastingText(TUNE_SHARP_RED))
    }
}
