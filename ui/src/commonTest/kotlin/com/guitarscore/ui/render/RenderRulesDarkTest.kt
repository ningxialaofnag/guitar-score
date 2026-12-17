package com.guitarscore.ui.render

import androidx.compose.ui.graphics.Color
import com.guitarscore.ui.performance.PerformanceViewRules
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 深色模式不是只换外框：谱纸与全部谱面墨色必须一起反转，并保持高对比。
 * 浅色印刷规则不能因此改变任何一个色值。
 */
class RenderRulesDarkTest {
    @Test
    fun lightPrintRulesRemainWhitePaperBlackInk() {
        assertEquals(0xFFFFFFFF.toInt(), RenderRules.PRINT.paper)
        assertEquals(0xFF141414.toInt(), RenderRules.PRINT.ink)
    }

    @Test
    fun darkRulesSwapPaperAndInkWithHighContrast() {
        val print = RenderRules.PRINT
        val dark = RenderRules.DARK
        assertTrue(dark.paper != print.paper, "深色纸面不能沿用白纸")
        assertTrue(dark.ink != print.ink, "深色谱面墨色不能沿用近黑")
        assertEquals(0xFF000000.toInt(), dark.paper, "深色纸必须是纯黑 #000000")
        assertEquals(0xFFFFFFFF.toInt(), dark.ink, "深色墨必须是纯白 #FFFFFF，不带暖白/灰蓝")
        val contrast = contrastRatio(Color(dark.ink), Color(dark.paper))
        assertTrue(contrast >= 20.9, "纯黑纸白谱对比度应为 21:1，实际 $contrast")
    }

    @Test
    fun performanceDarkPresetDimsAndBandsWithDarkPaper() {
        val view = PerformanceViewRules.DARK
        assertEquals(
            0xFFFFFF and RenderRules.DARK.paper,
            view.dim_tint_rgb,
            "上下行淡出必须盖与暗纸同色的半透明层，不能盖白雾",
        )
        assertEquals(0xFFFFFF, view.focusBandArgb() and 0xFFFFFF, "高亮带不能加暖金色调")
        assertEquals(0, view.focusBandArgb() ushr 24, "深色高亮不铺底色，保持纸面纯黑")
        assertEquals(0xFFFFFF, view.guide_line_rgb, "阅读窗口边线用纯白")
        assertTrue(view.guideLineArgb() != 0)
    }

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val bright = maxOf(luminance(a), luminance(b))
        val dark = minOf(luminance(a), luminance(b))
        return (bright + 0.05) / (dark + 0.05)
    }
}
