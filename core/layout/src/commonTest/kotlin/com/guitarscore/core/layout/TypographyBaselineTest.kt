package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 整改 A-1 的排版基线（2026-12-16）：所有线宽/字号以 1 ss 为基准，不写死像素。
 *
 * 这些值是用户整改手册里的初始规格；改成其它值时必须同时升 [LayoutRules] 版本，
 * 并重新逐张检查视觉基线。
 */
class TypographyBaselineTest {

    private val rules = LayoutRules()

    @Test
    fun a1_line_widths_and_glyph_sizes_are_relative_to_staff_space() {
        assertEquals(0.125, rules.staff_line_thickness_spaces, 1e-9, "五线谱线宽 1/8 ss")
        assertEquals(0.125, rules.stem_thickness_spaces, 1e-9, "符干宽 1/8 ss")
        assertEquals(0.50, rules.beam_thickness_spaces, 1e-9, "符梁厚 1/2 ss")
        assertEquals(1.00, rules.notehead_height_spaces, 1e-9, "符头高 1 ss")
        assertEquals(1.20, rules.notehead_width_spaces, 1e-9, "符头宽 ≈1.2 ss")
        assertEquals(0.50, 2.0 * rules.augmentation_dot_radius_spaces, 1e-9, "附点直径 1/2 ss")
    }

    @Test
    fun a1_fret_digits_string_spacing_and_performance_space_meet_minimums() {
        // 正文字体大写高度约为 0.70 em（平台实际值 0.70–0.72）；用保守 0.70 校验。
        val digitVisualHeight = 0.70 * rules.text_font_height_spaces
        assertTrue(
            digitVisualHeight >= 1.2 - 1e-9,
            "品位数字实际高度必须 ≥1.2 ss：em=${rules.text_font_height_spaces} → $digitVisualHeight",
        )
        assertTrue(
            rules.tab_string_spacing_spaces >= 1.8 * digitVisualHeight - 1e-9,
            "六线谱弦距必须 ≥1.8×数字高：${rules.tab_string_spacing_spaces} vs ${1.8 * digitVisualHeight}",
        )
        assertTrue(
            LayoutRules.PERFORMANCE.staff_space_mm >= 2.5,
            "演奏模式整屏谱线间距 ≥2.5 mm：${LayoutRules.PERFORMANCE.staff_space_mm}",
        )
    }
}
