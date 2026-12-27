package com.guitarscore.ui.performance

import com.guitarscore.contract.Transform
import com.guitarscore.ui.render.FakeMusicFont
import com.guitarscore.ui.render.FontFace
import com.guitarscore.ui.render.RecordingRenderTarget
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.Smufl
import com.guitarscore.ui.render.SyntheticSystems
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 绘制器测试：画了哪几行、行是否居中、上下行是否被淡出、横向坐标是否原样不动。
 *
 * 用 `SyntheticSystems`（字形坐标显式给出）而不是真实排版：这里要断言的是
 * 「演奏模式的取子集/平移有没有篡改坐标」，不是排版结果本身。真实排版的子集
 * 在 `PerformanceLayoutTest` 里覆盖。
 */
class PerformancePainterTest {

    private val rules = PerformanceViewRules.DEFAULT
    private val font = FakeMusicFont()

    private fun syntheticLayout(count: Int): FakeLayoutResult = FakeLayoutResult(
        systems = (0 until count).map { index ->
            // 每行给不同的列 x（100、200、300），用来看横向有没有被改。
            SyntheticSystems.simple(listOf(100.0 + index * 100.0))
        },
    )

    private fun painter(): PerformanceViewPainter =
        PerformanceViewPainter(rules, RenderRules.PRINT, font)

    // SyntheticSystems.simple 的字形固定：5 条谱线 + 6 条弦线 + 谱号 + 每列 4 个事件字形。
    private val glyphsPerSyntheticSystem = 5 + 6 + 1 + 4

    @Test
    fun draws_only_current_row_and_neighbors() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        val stats = painter().paint(layout, scroll_row = 1f, target = target, xform = Transform(1.0, 1.0, 0.0, 0.0))

        assertEquals(listOf(0, 1, 2), stats.drawn_system_indices)
        assertEquals(3 * glyphsPerSyntheticSystem, stats.glyph_total)
        assertEquals(setOf(0, 2), stats.fade_alpha_by_system.keys, "当前行（1）不淡出")
        assertTrue(abs(stats.fade_alpha_by_system.getValue(0) - 0.45) < 1e-9)
        assertTrue(abs(stats.fade_alpha_by_system.getValue(2) - 0.45) < 1e-9)
    }

    @Test
    fun repeated_system_rows_are_painted_from_the_mapping() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        val stats = painter().paint(
            layout,
            scroll_row = 2f,
            target = target,
            xform = Transform(1.0, 1.0, 0.0, 0.0),
            row_system_indices = listOf(0, 1, 0),
        )
        assertEquals(listOf(1, 0), stats.drawn_system_indices, "重复行次应画回印刷第 1 行")
        assertEquals(2 * glyphsPerSyntheticSystem, stats.glyph_total)
        assertEquals(setOf(1), stats.fade_alpha_by_system.keys, "当前显示的重复第 1 行不淡出")
    }

    @Test
    fun boundary_rows_never_go_out_of_range() {
        val layout = syntheticLayout(3)
        val painter = painter()

        val first = RecordingRenderTarget()
        val firstStats = painter.paint(layout, 0f, first, Transform(1.0, 1.0, 0.0, 0.0))
        assertEquals(listOf(0, 1), firstStats.drawn_system_indices)
        assertEquals(2 * glyphsPerSyntheticSystem, firstStats.glyph_total)

        val last = RecordingRenderTarget()
        val lastStats = painter.paint(layout, 99f, last, Transform(1.0, 1.0, 0.0, 0.0))
        assertEquals(listOf(1, 2), lastStats.drawn_system_indices)

        val negative = RecordingRenderTarget()
        val negativeStats = painter.paint(layout, -99f, negative, Transform(1.0, 1.0, 0.0, 0.0))
        assertEquals(listOf(0, 1), negativeStats.drawn_system_indices)

        // 空谱/单行都不许崩。
        val emptyTarget = RecordingRenderTarget()
        assertEquals(
            PerformancePaintStats.EMPTY,
            painter.paint(FakeLayoutResult(systems = emptyList()), 0f, emptyTarget, Transform(1.0, 1.0, 0.0, 0.0)),
        )
        assertTrue(emptyTarget.texts.isEmpty() && emptyTarget.lines.isEmpty() && emptyTarget.rects.isEmpty())
    }

    @Test
    fun zero_neighbors_draws_the_current_row_only() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        val stats = PerformanceViewPainter(
            view_rules = PerformanceViewRules(neighbor_rows = 0),
            render_rules = RenderRules.PRINT,
            font = font,
        ).paint(layout, 1f, target, Transform(1.0, 1.0, 0.0, 0.0))

        assertEquals(listOf(1), stats.drawn_system_indices)
        assertTrue(stats.fade_alpha_by_system.isEmpty())
    }

    @Test
    fun current_row_is_vertically_centered_between_the_guide_lines() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        val stats = painter().paint(layout, 1f, target, Transform(1.0, 1.0, 0.0, 0.0))

        // 合成 system：y_top=16、内容高 168、space=8、行距 = 168 + 2×8 = 184。
        // 视口高 1376（FakeLayoutResult 默认） → 中心 688。
        val center = 1376.0 / 2.0
        val pitch = 168.0 + 2.0 * 8.0
        val expectedFirstLineYs = listOf(
            40.0 + (center - pitch - 84.0 - 16.0),
            40.0 + (center - 84.0 - 16.0),
            40.0 + (center + pitch - 84.0 - 16.0),
        )
        // 每个 system 的线：5 谱线 + 6 弦线 = 11 条；组首就是该行第一条谱线。
        val systemLineGroups = (0 until 3).map { group -> target.lines[group * 11] }
        systemLineGroups.forEachIndexed { index, line ->
            assertEquals(expectedFirstLineYs[index], line.y0, 1e-9, "第 $index 行的第一条谱线位置不对")
        }

        val bandHeight = 168.0 + 2.0 * rules.focus_band_padding_spaces * 8.0
        assertEquals(center - bandHeight / 2.0, stats.focus_band_top_px, 1e-9)
        assertEquals(bandHeight, stats.focus_band_height_px, 1e-9)
        // 最后两条线是阅读窗口的上下边。
        assertEquals(stats.focus_band_top_px, target.lines[target.lines.size - 2].y0, 1e-9)
        assertEquals(stats.focus_band_top_px + bandHeight, target.lines.last().y0, 1e-9)
    }

    @Test
    fun x_is_untouched_by_the_performance_view() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        painter().paint(layout, 1f, target, Transform(1.0, 1.0, 0.0, 0.0))

        val noteheads = target.textOps(Smufl.NOTEHEAD_BLACK)
        assertEquals(3, noteheads.size)
        val centers = noteheads.map { op ->
            op.x + font.advance(Smufl.NOTEHEAD_BLACK, op.em, FontFace.MUSIC) / 2.0
        }
        assertEquals(listOf(100.0, 200.0, 300.0), centers, "只平移 y；x 必须原样来自 event_x")
    }

    @Test
    fun scale_is_applied_only_through_the_transform() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        painter().paint(layout, 1f, target, Transform(2.0, 2.0, 10.0, 20.0))

        val noteheads = target.textOps(Smufl.NOTEHEAD_BLACK)
        val centers = noteheads.map { op ->
            op.x + font.advance(Smufl.NOTEHEAD_BLACK, op.em, FontFace.MUSIC) / 2.0
        }
        assertEquals(listOf(210.0, 410.0, 610.0), centers)
        // y 也按 2× 且带平移：第一条谱线 40×2+20 = 100（第 0 行 translate 再叠加）。
        assertEquals(20.0 + 2.0 * (40.0 + (688.0 - 184.0 - 84.0 - 16.0)), target.lines[0].y0, 1e-9)
    }

    @Test
    fun neighbor_rows_are_faded_and_current_row_is_highlighted() {
        val layout = syntheticLayout(3)
        val target = RecordingRenderTarget()
        painter().paint(layout, 1f, target, Transform(1.0, 1.0, 0.0, 0.0))

        val translucent = target.rects.filter { ((it.color ushr 24) and 0xFF) < 0xFF }
        // 两条淡出 + 一条高亮带；品位数字背后的白色断口是全不透明的，不在此列。
        assertEquals(3, translucent.size)
        val fades = translucent.filter { (it.color and 0xFFFFFF) == 0xFFFFFF }
        assertEquals(2, fades.size)
        fades.forEach { assertEquals(168.0, it.height, 1e-9) }

        val bands = translucent.filter { (it.color and 0xFFFFFF) == rules.focus_band_rgb }
        assertEquals(1, bands.size)
        assertEquals(168.0 + 2.0 * rules.focus_band_padding_spaces * 8.0, bands.single().height, 1e-9)
    }

    @Test
    fun real_performance_layout_draws_the_same_subset_and_glyph_count() {
        val layout = performanceLayout(simpleScore(8))
        val visible = PerformanceViewport.visibleRows(1f, layout.system_count, rules.neighbor_rows)
        assertTrue(visible.count >= 2, "8 小节在 2.88 mm 下应有多行")

        val target = RecordingRenderTarget()
        val stats = painter().paint(layout, 1f, target, Transform(1.0, 1.0, 0.0, 0.0))
        assertEquals((visible.from..visible.to).toList(), stats.drawn_system_indices)

        val expectedGlyphs = (visible.from..visible.to).sumOf { layout.system(it).glyphs.size }
        val expectedNoteheads = (visible.from..visible.to).sumOf { systemIndex ->
            layout.system(systemIndex).glyphs.count { it.kind == "notehead" }
        }
        assertEquals(expectedGlyphs, stats.glyph_total)
        assertEquals(expectedNoteheads, target.textOps(Smufl.NOTEHEAD_BLACK).size)
    }
}
