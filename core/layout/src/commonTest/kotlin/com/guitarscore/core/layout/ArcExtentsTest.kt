package com.guitarscore.core.layout

import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.SystemLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D6c 补记：延音线/连音线弧参与纵向实测。
 *
 * 弧在全部 system 排完后才追加，旧实现因此不把弧盒算进行高/分页。本组用例守住：
 * 1. 低音向下的延音弧撑大 staff↔tab gap，弧底不再侵入六线谱区；
 * 2. 高音向上的延音弧撑大上留白，弧顶贴住页边距；
 * 3. 跨行连音线的起点/中间/终点半弧都按所在行实测（中间行 event_linear_index 为 null）；
 * 4. 纯五线谱（NONE）下弧越出五线谱末线撑大下留白，内容高仍只有 4 space。
 */
class ArcExtentsTest {

    private val rules = LayoutRules.PAGE
    private val space = rules.space_px
    private val topMargin = minOf(rules.page_margin_px, portraitViewport().height_px * 0.25)
    private val reserveSpaces = rules.tab_marker_gap_font_heights * rules.text_font_height_spaces

    private fun gapSpaces(system: SystemLayout): Double =
        (system.y_bottom - system.y_top) / space - rules.staff_height_spaces - rules.tab_height_spaces

    private fun staffBottom(system: SystemLayout): Double =
        system.y_top + rules.staff_height_spaces * space

    @Test
    fun tie_below_low_notes_grows_gap_to_its_arc_bottom() {
        // C3（五线谱末线下 4.5 space）默认符干向上，延音弧在下面；它的弧底比符头更低，
        // 旧实现只看符头/符干，gap 停在 4 space，弧会探进 ABOVE_TAB 区域。
        val start = event(
            "a", 0, onset = 0, duration = 960L, midi = 48,
            stringId = 5, fret = 3, tie = tie(true, false, "t1"),
        ).copy(stem_direction = StemDirection.UP)
        val stop = event(
            "b", 0, onset = 960L, duration = 960L, midi = 48,
            stringId = 5, fret = 3, tie = tie(false, true, "t1"),
        ).copy(stem_direction = StemDirection.UP)
        val result = buildLayout(scoreOf(listOf(monophonicMeasure(0, start, stop))))
        val system = result.system(0)
        val arc = system.glyphs.single { it.kind == "tie" }
        val arcBottom = arc.y + arc.height
        assertTrue(
            arcBottom > staffBottom(system) + rules.staff_to_tab_gap_spaces * space,
            "夹具里的延音弧必须低到会越过旧 gap：弧底=$arcBottom 谱表末线=${staffBottom(system)}",
        )
        // L-D15：六线谱侧也会画同一延音链的弧，弧带按本行最大拱高在 gap 里预留。
        val tabArcLane = 2.0 * rules.tie_arc_bulge_spaces + rules.arc_endpoint_offset_spaces
        val expectedGap = (arcBottom - staffBottom(system)) / space + reserveSpaces + tabArcLane
        assertEquals(expectedGap, gapSpaces(system), 1e-6, "gap 应等于弧底越界 + 首线保留")
        assertTrue(gapSpaces(system) > rules.staff_to_tab_gap_spaces, "弧参与后 gap 必须严格大于默认值")
    }

    @Test
    fun tie_above_high_notes_grows_top_padding_to_the_page_margin() {
        // E6 高音、显式下符干：延音弧在符头上方，弧顶比固定 3.0 space 上留白更高。
        val start = event(
            "a", 0, onset = 0, duration = 960L, midi = 88,
            stringId = 1, fret = 24, tie = tie(true, false, "t1"),
        ).copy(stem_direction = StemDirection.DOWN)
        val stop = event(
            "b", 0, onset = 960L, duration = 960L, midi = 88,
            stringId = 1, fret = 24, tie = tie(false, true, "t1"),
        ).copy(stem_direction = StemDirection.DOWN)
        val result = buildLayout(scoreOf(listOf(monophonicMeasure(0, start, stop))))
        val system = result.system(0)
        val arc = system.glyphs.single { it.kind == "tie" }
        assertTrue(
            system.y_top > topMargin + rules.system_padding_top_spaces * space + 0.5 * space,
            "弧顶越过 3.0 space 上留白时行顶必须下移：y_top=${system.y_top} 默认=${topMargin + rules.system_padding_top_spaces * space}",
        )
        assertEquals(topMargin, arc.y, 1e-6 * space, "上留白按弧顶实测值撑开后，弧顶应正好贴住页面上边距")
    }

    @Test
    fun cross_system_slur_arcs_are_measured_on_every_row() {
        // 3 个小节、窄视口 → 3 行；连音线从第 1 行首音跨到第 3 行末音。
        // 中间行的整行半弧 event_linear_index 为 null，旧实现按事件锚点归列时整条跳过。
        val measures = (0 until 3).map { measureIndex ->
            val events = (0 until 4).map { eventIndex ->
                val isStart = measureIndex == 0 && eventIndex == 0
                val isStop = measureIndex == 2 && eventIndex == 3
                event(
                    "m${measureIndex}e$eventIndex",
                    measureIndex,
                    onset = eventIndex * QUARTER,
                    midi = 48,
                    stringId = 5,
                    fret = 3,
                    slurIds = if (isStart || isStop) listOf("s1") else emptyList(),
                )
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        val score = scoreOf(measures).copy(
            slurs = listOf(Slur("s1", "m0e0", "m2e3", SlurKind.LEGATO)),
        )
        val layout = buildLayout(score, viewport = portraitViewport(width = 194.0))
        assertEquals(3, layout.system_count, "窄视口下每个小节一行")
        val arcs = (0 until 3).map { systemIndex ->
            val system = layout.system(systemIndex)
            val arc = system.glyphs.single { it.kind == "slur" }
            val gap = gapSpaces(system)
            val arcExtent = (arc.y + arc.height - staffBottom(system)) / space
            assertTrue(
                gap + 1e-6 >= arcExtent + reserveSpaces,
                "system $systemIndex 的 gap=$gap 没盖住弧底越界=$arcExtent + 首线保留",
            )
            arc
        }
        assertEquals(null, arcs[1].event_linear_index, "中间行半弧不属于单个端点事件")
        assertTrue(gapSpaces(layout.system(1)) > rules.staff_to_tab_gap_spaces, "中间行弧也必须撑大本行 gap")
    }

    @Test
    fun pure_staff_arc_below_grows_bottom_padding_but_keeps_four_space_content() {
        // NONE 只按五线谱 4 space 计内容高；弧越出五线谱末线的部分应进下留白，
        // 通过下一行 y_top 的位移观测（下留白不在 SystemLayout 上直接暴露）。
        val measure0 = monophonicMeasure(
            0,
            event(
                "a", 0, onset = 0, duration = 960L, midi = 48,
                stringId = 5, fret = 3, tie = tie(true, false, "t1"),
            ).copy(stem_direction = StemDirection.UP),
            event(
                "b", 0, onset = 960L, duration = 960L, midi = 48,
                stringId = 5, fret = 3, tie = tie(false, true, "t1"),
            ).copy(stem_direction = StemDirection.UP),
        )
        val measure1 = monophonicMeasure(
            1,
            event("c", 1, onset = 0, duration = 1920L, midi = 48, stringId = 5, fret = 3),
        )
        val result = buildLayout(
            score = scoreOf(listOf(measure0, measure1)),
            viewport = portraitViewport(width = 194.0),
            annotation = AnnotationLevel.NONE,
        )
        assertEquals(2, result.system_count, "窄视口下两个小节两行")
        val first = result.system(0)
        val second = result.system(1)
        val arc = first.glyphs.single { it.kind == "tie" }
        val arcBottom = (arc.y + arc.height - first.y_top) / space
        assertEquals(
            rules.staff_height_spaces,
            (first.y_bottom - first.y_top) / space,
            1e-9,
            "NONE 的内容高仍只有五线谱 4 space",
        )
        val expectedPitch = rules.system_padding_top_spaces + arcBottom
        assertEquals(
            expectedPitch,
            (second.y_top - first.y_top) / space,
            1e-6,
            "下留白应撑到弧底（上留白 3 + 弧底相对谱表顶 $arcBottom）",
        )
        assertTrue(
            arcBottom - rules.staff_height_spaces > rules.system_padding_bottom_spaces,
            "夹具里的弧底必须越过默认 2.0 space 下留白",
        )
    }
}
