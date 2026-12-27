package com.guitarscore.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.guitarscore.ui.edit.DarkFingeringEditColors
import com.guitarscore.ui.edit.LightFingeringEditColors
import com.guitarscore.ui.edit.LocalFingeringEditColors
import com.guitarscore.ui.render.RenderRules

/**
 * 产品化 R9：界面的明暗外观。
 *
 * 「跟随系统」是产品默认；用户也可以在设置里固定浅色/深色。这个选择同时作用于
 * 应用外壳、工具浮层与**谱面纸张本身**：浅色保持纯白纸黑谱；深色把纸张改成纯黑，
 * 五线谱/六线谱、音符、品位数字、指法标记和谱面文字全部切成纯白。
 * 所有绘谱入口都从 [scoreRulesFor] 取同一套 [RenderRules]，不各自复制颜色。
 */
enum class AppAppearance(val wire: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色"),
}

internal fun appAppearanceFromWire(value: String?): AppAppearance =
    AppAppearance.entries.firstOrNull { it.wire == value } ?: AppAppearance.SYSTEM

/** 纯函数：只把「跟随系统」交给系统明暗，固定浅色/深色永远听用户的。 */
internal fun resolveAppDark(appearance: AppAppearance, systemDark: Boolean): Boolean = when (appearance) {
    AppAppearance.SYSTEM -> systemDark
    AppAppearance.LIGHT -> false
    AppAppearance.DARK -> true
}

/**
 * 一套语义色。按用户明确口径，主纸面浅色用纯白 #FFFFFF、深色用纯黑 #000000；
 * 卡片、输入区、强调色、状态色分别给对比度足够的色。谱面本身另走 [RenderRules]，
 * 浅色白纸黑谱、深色黑纸白谱。
 */
@Immutable
internal data class AppPalette(
    val dark: Boolean,
    val paper: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val card: Color,
    val disabledBg: Color,
    val disabledFg: Color,
    val error: Color,
    val success: Color,
    val warning: Color,
    val toolAmber: Color,
    val errorFill: Color,
    val successFill: Color,
    val controlBg: Color,
    val chipBg: Color,
    val raisedBg: Color,
    val panelBg: Color,
    val selectedBg: Color,
    val selectedRowBg: Color,
    val softBg: Color,
    val softFg: Color,
    val placeholderBg: Color,
    val placeholderIcon: Color,
    val track: Color,
    val divider: Color,
    val activeBg: Color,
    val onActive: Color,
    val dangerSoftBg: Color,
    val hint: Color,
    val amberText: Color,
    val amberDot: Color,
    val metronomeActiveMinor: Color,
    val metronomeIdleDown: Color,
    val metronomeIdle: Color,
)

internal val LightAppPalette = AppPalette(
    dark = false,
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF2B2A26),
    muted = Color(0xFF746D60),
    accent = Color(0xFF7A5C3E),
    onAccent = Color.White,
    card = Color(0xFFFFFFFF),
    disabledBg = Color(0xFFE7E0D2),
    disabledFg = Color(0xFFB0A897),
    error = Color(0xFFB3261E),
    success = Color(0xFF2E7D32),
    warning = Color(0xFF9A5200),
    toolAmber = Color(0xFF9A5200),
    errorFill = Color(0xFFB3261E),
    successFill = Color(0xFF2E7D32),
    controlBg = Color(0xFFF0E9DB),
    chipBg = Color(0xFFEDE7DA),
    raisedBg = Color(0xFFF7F4ED),
    panelBg = Color(0xFFF7F5EF),
    selectedBg = Color(0xFFF1EBDD),
    selectedRowBg = Color(0xFFE8E1D0),
    softBg = Color(0xFFF2EBDD),
    softFg = Color(0xFF6F5A45),
    placeholderBg = Color(0xFFF1EDE4),
    placeholderIcon = Color(0xFFB9AE99),
    track = Color(0xFFD8D0BF),
    divider = Color(0xFFD8D2C4),
    activeBg = Color(0xFF2B2A26),
    onActive = Color.White,
    dangerSoftBg = Color(0xFFFFF2F0),
    hint = Color(0xFFA08B75),
    amberText = Color(0xFF8A6A45),
    amberDot = Color(0xFFC98B45),
    metronomeActiveMinor = Color(0xFF5B4A37),
    metronomeIdleDown = Color(0xFFD8CBB6),
    metronomeIdle = Color(0xFFE7E0D2),
)

internal val DarkAppPalette = AppPalette(
    dark = true,
    paper = Color(0xFF000000),
    ink = Color(0xFFEDE6D8),
    muted = Color(0xFFA49A88),
    accent = Color(0xFFD9B486),
    onAccent = Color(0xFF24170B),
    card = Color(0xFF23211D),
    disabledBg = Color(0xFF2D2923),
    disabledFg = Color(0xFF81796C),
    error = Color(0xFFFF8A80),
    success = Color(0xFF8BD89E),
    warning = Color(0xFFF0BC72),
    toolAmber = Color(0xFFF0BC72),
    errorFill = Color(0xFFB3261E),
    successFill = Color(0xFF2E7D32),
    controlBg = Color(0xFF2D2923),
    chipBg = Color(0xFF2D2923),
    raisedBg = Color(0xFF26231F),
    panelBg = Color(0xFF1F1D19),
    selectedBg = Color(0xFF3B3022),
    selectedRowBg = Color(0xFF3B3326),
    softBg = Color(0xFF2C2820),
    softFg = Color(0xFFD3BFA4),
    placeholderBg = Color(0xFF2A2621),
    placeholderIcon = Color(0xFF665E51),
    track = Color(0xFF4A443B),
    divider = Color(0xFF3D3830),
    activeBg = Color(0xFFD8CFBD),
    onActive = Color(0xFF1D1A16),
    dangerSoftBg = Color(0xFF3A2221),
    hint = Color(0xFFA49A88),
    amberText = Color(0xFFE5BC84),
    amberDot = Color(0xFFD9B486),
    metronomeActiveMinor = Color(0xFFA28A69),
    metronomeIdleDown = Color(0xFF6C6253),
    metronomeIdle = Color(0xFF3B3730),
)

internal val LocalAppPalette = staticCompositionLocalOf { LightAppPalette }

internal val AppColors: AppPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalAppPalette.current

/**
 * 当前外观对应的谱面落笔规则。所有显示乐谱的地方（看谱、曲库封面、校对、演奏、
 * 原谱预览）都从这里取色；浅色与既有印刷基线逐值相同，深色切到黑纸白谱。
 */
internal fun scoreRulesFor(dark: Boolean, showTabRhythm: Boolean = true): RenderRules =
    (if (dark) RenderRules.DARK else RenderRules.PRINT).copy(show_tab_rhythm = showTabRhythm)

/** 当前外观的纸张背景，和 [scoreRulesFor] 的 `paper` 是同一个值。 */
internal fun scorePaperFor(dark: Boolean): Color = Color(scoreRulesFor(dark).paper)

@Composable
internal fun AppTheme(appearance: AppAppearance, content: @Composable () -> Unit) {
    val dark = resolveAppDark(appearance, isSystemInDarkTheme())
    CompositionLocalProvider(
        LocalAppPalette provides if (dark) DarkAppPalette else LightAppPalette,
        LocalFingeringEditColors provides if (dark) DarkFingeringEditColors else LightFingeringEditColors,
        content = content,
    )
}

// 既有界面按名字直接使用这些色。保留这层薄名字，只把「常量」换成随主题变化的读取；
// 组件里原来的写法不用大改，主题切换时 Compose 会重组它们。
internal val PAPER: Color @Composable @ReadOnlyComposable get() = AppColors.paper
internal val INK: Color @Composable @ReadOnlyComposable get() = AppColors.ink
internal val MUTED: Color @Composable @ReadOnlyComposable get() = AppColors.muted
internal val ACCENT: Color @Composable @ReadOnlyComposable get() = AppColors.accent
internal val ON_ACCENT: Color @Composable @ReadOnlyComposable get() = AppColors.onAccent
internal val CARD: Color @Composable @ReadOnlyComposable get() = AppColors.card
internal val DISABLED_BG: Color @Composable @ReadOnlyComposable get() = AppColors.disabledBg
internal val DISABLED_FG: Color @Composable @ReadOnlyComposable get() = AppColors.disabledFg
internal val ERROR: Color @Composable @ReadOnlyComposable get() = AppColors.error
internal val SUCCESS: Color @Composable @ReadOnlyComposable get() = AppColors.success
internal val WARNING: Color @Composable @ReadOnlyComposable get() = AppColors.warning
internal val ERROR_FILL: Color @Composable @ReadOnlyComposable get() = AppColors.errorFill
internal val SUCCESS_FILL: Color @Composable @ReadOnlyComposable get() = AppColors.successFill
internal val CONTROL_BG: Color @Composable @ReadOnlyComposable get() = AppColors.controlBg
internal val CHIP_BG: Color @Composable @ReadOnlyComposable get() = AppColors.chipBg
internal val RAISED_BG: Color @Composable @ReadOnlyComposable get() = AppColors.raisedBg
internal val PANEL_BG: Color @Composable @ReadOnlyComposable get() = AppColors.panelBg
internal val SELECTED_BG: Color @Composable @ReadOnlyComposable get() = AppColors.selectedBg
internal val SOFT_BG: Color @Composable @ReadOnlyComposable get() = AppColors.softBg
internal val SOFT_FG: Color @Composable @ReadOnlyComposable get() = AppColors.softFg
internal val PLACEHOLDER_BG: Color @Composable @ReadOnlyComposable get() = AppColors.placeholderBg
internal val PLACEHOLDER_ICON: Color @Composable @ReadOnlyComposable get() = AppColors.placeholderIcon
internal val TRACK: Color @Composable @ReadOnlyComposable get() = AppColors.track
internal val DIVIDER: Color @Composable @ReadOnlyComposable get() = AppColors.divider
internal val ACTIVE_BG: Color @Composable @ReadOnlyComposable get() = AppColors.activeBg
internal val ON_ACTIVE: Color @Composable @ReadOnlyComposable get() = AppColors.onActive
internal val DANGER_SOFT_BG: Color @Composable @ReadOnlyComposable get() = AppColors.dangerSoftBg
internal val HINT_COLOR: Color @Composable @ReadOnlyComposable get() = AppColors.hint
internal val AMBER_TEXT: Color @Composable @ReadOnlyComposable get() = AppColors.amberText
internal val AMBER_DOT: Color @Composable @ReadOnlyComposable get() = AppColors.amberDot
internal val METRONOME_ACTIVE_MINOR: Color @Composable @ReadOnlyComposable get() = AppColors.metronomeActiveMinor
internal val METRONOME_IDLE_DOWN: Color @Composable @ReadOnlyComposable get() = AppColors.metronomeIdleDown
internal val METRONOME_IDLE: Color @Composable @ReadOnlyComposable get() = AppColors.metronomeIdle
