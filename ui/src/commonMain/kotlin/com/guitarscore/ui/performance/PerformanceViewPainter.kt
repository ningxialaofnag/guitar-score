package com.guitarscore.ui.performance

import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import com.guitarscore.ui.render.FallbackMusicFont
import com.guitarscore.ui.render.MusicFont
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.RenderTarget
import com.guitarscore.ui.render.ScoreRenderer
import kotlin.math.max

/**
 * 一次演奏模式绘制的统计（诊断/测试用，不参与绘制决策）。
 *
 * @property drawn_system_indices 实际画出来的 system 下标（按绘制顺序：先上后下）。
 * @property row_pitch_px 行距（逻辑 px）。
 * @property fade_alpha_by_system 被淡出的 system → 淡出比例；当前行不在表里。
 * @property glyph_total 本次发下去的字形总数（= 可见行 glyph 数之和）。
 * @property focus_band_top_px 高亮带顶边（设备坐标）；空谱为 0。
 * @property focus_band_height_px 高亮带高度（设备坐标）；空谱为 0。
 */
data class PerformancePaintStats(
    val drawn_system_indices: List<Int>,
    val row_pitch_px: Double,
    val fade_alpha_by_system: Map<Int, Double>,
    val glyph_total: Int,
    val focus_band_top_px: Double,
    val focus_band_height_px: Double,
) {
    companion object {
        val EMPTY: PerformancePaintStats = PerformancePaintStats(
            drawn_system_indices = emptyList(),
            row_pitch_px = 0.0,
            fade_alpha_by_system = emptyMap(),
            glyph_total = 0,
            focus_band_top_px = 0.0,
            focus_band_height_px = 0.0,
        )
    }
}

/**
 * 演奏模式绘制器：**取子集 + 平移行槽位 + 装饰**，一行横向坐标都不算。
 *
 * 绘制顺序（顺序本身就是设计）：
 *
 * 1. 可见 system（当前行 ± N）：每个 system 用 [ScoreRenderer] 原样画，只通过
 *    `Transform.translate_y` 平移到它的槽位——`Glyph.x` / `event_x` 一个都不改；
 * 2. 上下行的淡出：在行内容盒上盖一层半透明纸色（`dim_tint_rgb` + alpha）。
 *    **不改字形颜色**，所以字体缓存、弦线断口、抗锯齿全部与整页模式一致；
 * 3. 当前行高亮带：视口中央一条半透明暖色横带（像荧光笔），画在内容之上，
 *    因此不需要把品位数字的「弦线断口」染成带色——不会出现纸色小方块；
 * 4. 阅读窗口边线：高亮带上下各一条细线，标出「弹这一段」。
 *
 * 为什么淡出用「盖一层纸色」而不是把 ink 换成灰色：换 ink 要复制 `RenderRules`、
 * 让每个邻居行各建一个 `ScoreRenderer`，而且品位数字断口填的是 `paper`（浅色纸 / 深色纸），
 * 在淡出层下面会出现「纸色洞没被淡出」的边界。盖一层纸色对纸、墨、断口一视同仁。
 *
 * 高亮带同理：画在内容之上，就不会有「断口是纸色、带是暖金」的补丁问题。
 * 代价是当前行墨色会被轻微提亮——`focus_band_alpha` 默认 0.18，实测不影响识谱。
 */
class PerformanceViewPainter(
    val view_rules: PerformanceViewRules = PerformanceViewRules.DEFAULT,
    val render_rules: RenderRules = RenderRules.PRINT,
    private val font: MusicFont = FallbackMusicFont,
) {

    private val renderer = ScoreRenderer(render_rules, font)

    /**
     * 画一帧。
     *
     * @param scroll_row 连续行位置（动画中间态可以是小数）；0 = 第一行。
     * @param xform 逻辑页坐标 → 设备坐标的变换（由视口层给出，渲染层不改）。
     * @param viewport_height_px 设备画布对应的**逻辑**高度；默认取排版视口高。
     *   画布宽高比与视口不一致时，当前行的垂直居中与高亮带以它为准。
     * @param row_system_indices 可选：第 i 个演奏行次对应的印刷 system 下标。
     *   带反复时同一 system 会出现多次；只影响取哪一行来画，不改变横向坐标。
     */
    fun paint(
        layout: LayoutResult,
        scroll_row: Float,
        target: RenderTarget,
        xform: Transform,
        viewport_height_px: Double = layout.viewport.height_px,
        row_system_indices: List<Int>? = null,
    ): PerformancePaintStats {
        if (layout.system_count == 0) return PerformancePaintStats.EMPTY

        val slots = PerformanceViewport.rowSlots(
            layout = layout,
            scroll_row = scroll_row,
            rules = view_rules,
            viewport_height_px = viewport_height_px,
            fallback_space_px = render_rules.fallback_space_px,
            row_system_indices = row_system_indices,
        )
        if (slots.isEmpty()) return PerformancePaintStats.EMPTY

        val pageWidth = layout.viewport.width_px
        var glyphTotal = 0

        renderer.withTarget(target) {
            for (slot in slots) {
                val system = layout.system(slot.system_index)
                val translated = xform.copy(
                    translate_y = xform.translate_y + (slot.top_px - system.y_top) * xform.scale_y,
                )
                renderer.draw(system, translated)
                glyphTotal += system.glyphs.size
            }
        }

        // 2) 上下行淡出。只盖内容盒，不盖行间隙。
        for (slot in slots) {
            if (slot.fade_alpha <= 0.0) continue
            target.fillRect(
                x = xform.translate_x,
                y = xform.translate_y + slot.top_px * xform.scale_y,
                width = pageWidth * xform.scale_x,
                height = slot.content_height_px * xform.scale_y,
                color = view_rules.dimArgb(slot.fade_alpha),
            )
        }

        // 3) 当前行高亮带 + 4) 阅读窗口边线。
        val space = PerformanceViewport.staffSpacePx(layout, render_rules.fallback_space_px)
        val bandHeightLogical = slots.maxOf { it.content_height_px } +
            2.0 * view_rules.focus_band_padding_spaces * space
        val bandTopLogical = viewport_height_px / 2.0 - bandHeightLogical / 2.0
        val bandTopDevice = xform.translate_y + bandTopLogical * xform.scale_y
        val bandHeightDevice = bandHeightLogical * xform.scale_y
        target.fillRect(
            x = xform.translate_x,
            y = bandTopDevice,
            width = pageWidth * xform.scale_x,
            height = bandHeightDevice,
            color = view_rules.focusBandArgb(),
        )

        if (view_rules.guide_line_thickness_spaces > 0.0 && view_rules.guide_line_alpha > 0.0) {
            val stroke = max(
                view_rules.guide_line_thickness_spaces * space * xform.scale_y,
                render_rules.min_stroke_device_px,
            )
            val x0 = xform.translate_x
            val x1 = xform.translate_x + pageWidth * xform.scale_x
            target.line(x0, bandTopDevice, x1, bandTopDevice, stroke, view_rules.guideLineArgb())
            target.line(
                x0,
                bandTopDevice + bandHeightDevice,
                x1,
                bandTopDevice + bandHeightDevice,
                stroke,
                view_rules.guideLineArgb(),
            )
        }

        return PerformancePaintStats(
            drawn_system_indices = slots.map { it.system_index },
            row_pitch_px = PerformanceViewport.rowPitchPx(
                layout,
                view_rules,
                render_rules.fallback_space_px,
            ),
            fade_alpha_by_system = slots
                .filter { it.fade_alpha > 0.0 }
                .associate { it.system_index to it.fade_alpha },
            glyph_total = glyphTotal,
            focus_band_top_px = bandTopDevice,
            focus_band_height_px = bandHeightDevice,
        )
    }
}
