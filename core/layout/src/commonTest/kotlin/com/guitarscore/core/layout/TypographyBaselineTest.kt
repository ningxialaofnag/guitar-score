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
        val digitVisualHeight = rules.text_ink_height_ratio * rules.text_font_height_spaces
        assertTrue(
            digitVisualHeight >= 0.95 * rules.notehead_height_spaces - 1e-9,
            "品位数字可见墨迹高应≈符头黑点1.0 ss：${digitVisualHeight} vs notehead ${rules.notehead_height_spaces}",
        )
        assertTrue(
            rules.tab_string_spacing_spaces >= digitVisualHeight - 1e-9,
            "六线谱弦距必须装得下品位数字的可见墨迹：${rules.tab_string_spacing_spaces} vs $digitVisualHeight",
        )
        assertTrue(
            LayoutRules.PERFORMANCE.staff_space_mm >= 2.5,
            "演奏模式整屏谱线间距 ≥2.5 mm：${LayoutRules.PERFORMANCE.staff_space_mm}",
        )
    }

    @Test
    fun user_feedback_tab_is_more_compact_than_a1() {
        // 用户 2026-12-16 反馈：六线谱六条线之间离得太远。弦距 2.4 → 1.6，文字 1.75 → 1.5。
        // 用户 2026-12-18 看真机后仍说「比五线谱高多了」，又明确「六线谱两条线的距离
        // 应该和五线谱两条线的距离相等，不是明显大于」：弦距 1.6 → **1.0 space**，
        // 用户又指出数字缩得太小：文字 em 回到 1.4、字宽估 0.67（可见墨迹 0.70×1.4=
        // 0.98 ss，≈符头黑点1.0 ss）；em 盒虽高于弦距，纵向避让改按 text_ink_height_ratio，
        // 相邻弦实际墨迹仍不相撞。弦距本身仍 **严格 1.0 = 五线谱线距**。
        assertEquals(1.0, rules.tab_string_spacing_spaces, 1e-9)
        assertEquals(1.4, rules.text_font_height_spaces, 1e-9)
        assertEquals(0.67, rules.text_char_width_spaces, 1e-9)
        assertEquals(0.70, rules.text_ink_height_ratio, 1e-9)
        assertEquals("layout-rules/1.25.0", rules.rules_version)
    }
}
