package com.guitarscore.app

import androidx.compose.ui.graphics.Color
import com.guitarscore.ui.edit.DarkFingeringEditColors
import com.guitarscore.ui.edit.LightFingeringEditColors
import kotlin.math.pow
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
