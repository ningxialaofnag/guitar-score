package com.guitarscore.app

import androidx.compose.ui.graphics.Color
import com.guitarscore.app.annotation.AnnotationStroke
import com.guitarscore.ui.edit.DarkFingeringEditColors
import com.guitarscore.ui.edit.LightFingeringEditColors
import com.guitarscore.ui.render.RenderRules
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R9 明暗外观：只有三种明确选择，固定选择不能被系统明暗抢走；
 * 两套界面色与改指法面板的主文字/辅助文字/强调色在各自背景上都达到 4.5:1。
 */
class AppThemeTest {
    @Test
    fun appearanceWireRoundTripsAndUnknownFallsBackToSystem() {
        for (option in AppAppearance.entries) {
            assertEquals(option, appAppearanceFromWire(option.wire))
        }
        assertEquals(AppAppearance.SYSTEM, appAppearanceFromWire(null))
        assertEquals(AppAppearance.SYSTEM, appAppearanceFromWire("sepia"))
    }

    @Test
    fun fixedAppearanceIgnoresSystemSettingButSystemFollowsIt() {
        assertEquals(false, resolveAppDark(AppAppearance.SYSTEM, systemDark = false))
        assertEquals(true, resolveAppDark(AppAppearance.SYSTEM, systemDark = true))
        assertEquals(false, resolveAppDark(AppAppearance.LIGHT, systemDark = true))
        assertEquals(true, resolveAppDark(AppAppearance.DARK, systemDark = false))
    }

    @Test
    fun appearanceChoiceIsPersistedInSettings() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(AppAppearance.SYSTEM.wire, settings.loadAppearance())
        settings.saveAppearance(AppAppearance.DARK.wire)
        assertEquals(AppAppearance.DARK.wire, settings.loadAppearance())
        settings.saveAppearance(AppAppearance.LIGHT.wire)
        assertEquals(AppAppearance.LIGHT.wire, settings.loadAppearance())
    }

    @Test
    fun bothPalettesMeetReadableContrastOnTheirOwnSurfaces() {
        for (palette in listOf(LightAppPalette, DarkAppPalette)) {
            val label = if (palette.dark) "dark" else "light"
            for (surface in listOf("paper" to palette.paper, "card" to palette.card)) {
                val (surfaceName, background) = surface
                assertContrast("$label ink on $surfaceName", palette.ink, background)
                assertContrast("$label muted on $surfaceName", palette.muted, background)
                assertContrast("$label accent on $surfaceName", palette.accent, background)
                assertContrast("$label error on $surfaceName", palette.error, background)
                assertContrast("$label success on $surfaceName", palette.success, background)
                assertContrast("$label warning on $surfaceName", palette.warning, background)
                assertContrast("$label toolAmber on $surfaceName", palette.toolAmber, background)
            }
            assertContrast("$label onAccent on accent", palette.onAccent, palette.accent)
            assertContrast("$label onActive on active", palette.onActive, palette.activeBg)
            assertContrast("$label soft text on soft background", palette.softFg, palette.softBg)
        }
    }

    @Test
    fun fingeringPanelDarkAndLightPalettesKeepTextReadable() {
        for (palette in listOf(LightFingeringEditColors, DarkFingeringEditColors)) {
            val label = if (palette === DarkFingeringEditColors) "dark" else "light"
            assertContrast("$label fingering ink", palette.ink, palette.background)
            assertContrast("$label fingering muted", palette.muted, palette.background)
            assertContrast("$label fingering row ink", palette.rowInk, palette.listBackground)
            assertContrast("$label fingering success", palette.success, palette.background)
            assertContrast("$label fingering error", palette.error, palette.background)
            assertContrast("$label fingering selected row", palette.rowInk, palette.selectedRow)
            assertContrast("$label fingering locked", palette.lockedText, palette.lockedBackground)
            assertContrast("$label fingering unlock", palette.lockIdleText, palette.lockIdleBackground)
        }
    }

    @Test
    fun scoreRulesFollowAppearanceAndDarkPaperKeepsSemanticMarksReadable() {
        assertEquals(RenderRules.PRINT, scoreRulesFor(dark = false))
        assertEquals(RenderRules.DARK, scoreRulesFor(dark = true))
        assertEquals(Color(RenderRules.PRINT.paper), scorePaperFor(dark = false))
        assertEquals(Color(RenderRules.DARK.paper), scorePaperFor(dark = true))

        val paper = scorePaperFor(dark = true)
        for ((name, mark) in listOf(
            "error" to DarkAppPalette.error,
            "success" to DarkAppPalette.success,
            "warning" to DarkAppPalette.warning,
            "accent" to DarkAppPalette.accent,
            "hint" to DarkAppPalette.hint,
            "amber" to DarkAppPalette.amberText,
        )) {
            assertContrast("dark proofreading $name on score paper", mark, paper)
        }
        assertContrast("dark onAccent on accent", DarkAppPalette.onAccent, DarkAppPalette.accent)
        assertContrast("dark soft text on soft background", DarkAppPalette.softFg, DarkAppPalette.softBg)
    }

    @Test
    fun darkRasterMatrixMapsWhitePaperToPureBlackAndBlackInkToPureWhite() {
        val white = applyRasterMatrix(255f, 255f, 255f)
        val black = applyRasterMatrix(0f, 0f, 0f)
        assertEquals(listOf(0, 0, 0), white, "白纸应映射到纯黑 #000000")
        assertEquals(listOf(255, 255, 255), black, "黑墨应映射到纯白 #FFFFFF")
        val paper = Color(white[0] / 255f, white[1] / 255f, white[2] / 255f)
        val ink = Color(black[0] / 255f, black[1] / 255f, black[2] / 255f)
        assertTrue(contrastRatio(ink, paper) >= 20.9, "原谱反相后的墨纸对比度应为 21:1")
        // 中间调必须单调变化（越亮越暗），不能把谱线/数字洗成同一档。
        val midLight = applyRasterMatrix(128f, 128f, 128f)[0]
        assertTrue(midLight in 120..150, "中间调应保留层次，实际 $midLight")
        // 输出是三通道相等的中性灰：不带米黄、暖白、灰蓝。
        val coloured = applyRasterMatrix(240f, 200f, 150f)
        assertEquals(coloured[0], coloured[1], "彩色扫描在深色下也应是中性灰")
        assertEquals(coloured[1], coloured[2], "彩色扫描在深色下也应是中性灰")
    }

    @Test
    fun savedAnnotationInkStaysOriginalInLightAndIsPureWhiteOnlyForDarkPaper() {
        val original = AnnotationStroke.DEFAULT_INK
        assertEquals(Color(original), annotationInkOnPaper(original, darkPaper = false))
        val lifted = annotationInkOnPaper(original, darkPaper = true)
        assertEquals(Color(original).alpha, lifted.alpha)
        assertEquals(Color.White, lifted, "黑纸上的批注笔迹应为纯白")
        assertContrast("white annotation on pure black score paper", lifted, scorePaperFor(dark = true))
        assertTrue(lifted != Color(original), "只换显示色，不把纯白写回用户批注")
    }

    private fun applyRasterMatrix(r: Float, g: Float, b: Float): List<Int> {
        val m = DARK_PAPER_RASTER_MATRIX
        fun row(y: Int): Int {
            val out = m[y * 5] * r + m[y * 5 + 1] * g + m[y * 5 + 2] * b + m[y * 5 + 4]
            return out.roundToInt().coerceIn(0, 255)
        }
        // 输入是 0..255，alpha=1，RGB 行不使用 alpha 项。
        return listOf(row(0), row(1), row(2))
    }

    private fun assertContrast(name: String, foreground: Color, background: Color) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(ratio >= 4.5, "$name contrast $ratio < 4.5")
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val bright = maxOf(luminance(a), luminance(b))
        val dark = minOf(luminance(a), luminance(b))
        return (bright + 0.05) / (dark + 0.05)
    }

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }
}
