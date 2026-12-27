package com.guitarscore.core.layout

import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.SystemLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D15 六线谱自身的延音/连音弧（T-0301）。
 *
 * 钉住四件事：
 * 1. 六线谱弧使用独立 open kind，画在首线之上的弧带，不是五线谱弧的重复；
 * 2. H/P/sl. 字母画在弧内，且每个 slur 只出一次（跨行也只出一次）；
 * 3. 弧带按本行实际出现的弧种类预留 gap，左右手指法不因此被压进弧/谱线；
 * 4. NONE / 缺弦品时不画六线谱弧，纯五线谱行为不变。
 */
class TabArcGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val eps = 1e-6

    private fun gapSpaces(system: SystemLayout): Double =
        (system.y_bottom - system.y_top) / space -
            rules.staff_height_spaces - rules.tab_height_spaces

    private fun topStringY(system: SystemLayout): Double =
        system.glyphs.filter { it.kind == "string_line" }.minOf { it.y + it.height / 2.0 }

    private fun tieScore(withSlur: Boolean = false, withFret: Boolean = true): com.guitarscore.contract.Score {
        val events = listOf(
            event(
                "a", 0, onset = 0, midi = 60,
                stringId = 5, fret = if (withFret) 3 else null,
                tie = tie(true, false, "t1"),
            ),
            event(
                "b", 0, onset = 480, midi = 60,
                stringId = 5, fret = if (withFret) 3 else null,
                tie = tie(false, true, "t1"),
            ),
        )
        return scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray())))
    }

    private fun twoNoteSlurScore(
        kind: SlurKind,
        withMarkers: Boolean = false,
        high: Boolean = false,
    ): com.guitarscore.contract.Score {
        val first = event(
            "a", 0, onset = 0, midi = if (high) 55 else 48,
            stringId = 5, fret = 3,
            leftFinger = if (withMarkers) 2 else null,
            rightFinger = if (withMarkers) "p" else null,
            slurIds = listOf("s1"),
        ).copy(stem_direction = StemDirection.DOWN)
        val second = event(
            "b", 0, onset = 480, midi = if (high) 57 else 52,
            stringId = 4, fret = 5,
            leftFinger = if (withMarkers) 3 else null,
            rightFinger = null,
            slurIds = listOf("s1"),
        ).copy(stem_direction = StemDirection.DOWN)
        return scoreOf(listOf(monophonicMeasure(0, first, second))).copy(
            slurs = listOf(Slur("s1", "a", "b", kind)),
        )
    }

    @Test
    fun tie_between_tab_numbers_gets_an_arc_in_the_lane_above_the_top_string() {
        val result = buildLayout(tieScore())
        val system = result.system(0)
        val tabArc = system.glyphs.single { it.kind == "tab_tie" }
        val staffArc = system.glyphs.single { it.kind == "tie" }
        val top = topStringY(system)
        val baseY = top - rules.tab_marker_gap_font_heights * rules.text_font_height_spaces * space
        val endpointY = baseY - rules.arc_endpoint_offset_spaces * space
        val halfText = rules.text_char_width_spaces * space / 2.0

        assertEquals("tab_tie", tabArc.kind)
        assertTrue(tabArc.text!!.startsWith("u:"), "六线谱弧向上拱")
        assertEquals(result.eventX(0) + halfText, tabArc.x, eps, "起点贴第一个品位数字右缘")
        assertEquals(result.eventX(1) - halfText, tabArc.x + tabArc.width, eps, "终点贴第二个品位数字左缘")
        assertEquals(
            2.0 * rules.tie_arc_bulge_spaces * space,
            tabArc.height,
            eps,
            "弧盒高 = 2 × 延音拱高",
        )
        assertEquals(endpointY, tabArc.y + tabArc.height, eps, "端点离首线 = 规则间距 + 端点偏移")
        assertTrue(tabArc.y + tabArc.height < top, "六线谱弧必须整条在首线之上")
        assertEquals("tie", staffArc.kind, "五线谱侧原有弧仍在")
    }

    @Test
    fun hammer_pull_and_slide_get_labels_inside_their_tab_arcs() {
        val events = (0 until 4).map { index ->
            event(
                "e$index", 0, onset = index * QUARTER, midi = 60 + index,
                stringId = 2, fret = index,
                slurIds = listOf("s$index"),
            )
        }
        val slurs = listOf(
            Slur("s0", "e0", "e1", SlurKind.HAMMER_ON),
            Slur("s1", "e1", "e2", SlurKind.PULL_OFF),
            Slur("s2", "e2", "e3", SlurKind.SLIDE),
        )
        val score = scoreOf(listOf(monophonicMeasure(0, *events.toTypedArray()))).copy(slurs = slurs)
        val system = buildLayout(score).system(0)
        val arcs = system.glyphs.filter { it.kind == "tab_slur" }
        val labels = system.glyphs.filter { it.kind == "tab_technique" }

        assertEquals(3, arcs.size, "三条六线谱连音弧")
        assertEquals(listOf("H", "P", "sl."), labels.map { it.text }, "六线谱技法字母")
        for ((arc, label) in arcs.zip(labels)) {
            val centerX = arc.x + arc.width / 2.0
            assertEquals(centerX, label.x + label.width / 2.0, eps, "字母位于弧水平中点")
            assertTrue(label.y > arc.y, "字母在弧顶下方")
            assertTrue(label.y + label.height < arc.y + arc.height, "字母在弧内，不越出弧带")
        }
    }

    @Test
    fun tab_arc_lane_grows_gap_but_keeps_finger_markers_in_place() {
        val base = twoNoteSlurScore(SlurKind.LEGATO, withMarkers = true, high = true)
        val withSlur = base.copy(slurs = listOf(Slur("s1", "a", "b", SlurKind.HAMMER_ON)))
        val without = buildLayout(base.copy(slurs = emptyList())).system(0)
        val withArc = buildLayout(withSlur).system(0)
        val lane = 2.0 * rules.slur_arc_bulge_spaces + rules.arc_endpoint_offset_spaces

        assertEquals(
            lane,
            gapSpaces(withArc) - gapSpaces(without),
            eps,
            "弧带按本行最大拱高加入 gap",
        )
        val markerWithout = without.glyphs.first { it.kind == "left_finger" }
        val markerWith = withArc.glyphs.first { it.kind == "left_finger" }
        assertEquals(markerWithout.y, markerWith.y, eps, "指法不因弧带上移/下压")
        assertTrue(withArc.glyphs.any { it.kind == "tab_technique" && it.text == "H" })
        assertTrue(withArc.glyphs.any { it.kind == "tab_slur" })
    }

    @Test
    fun no_tab_arc_when_an_endpoint_has_no_string_or_fret() {
        val noFret = buildLayout(tieScore(withFret = false)).system(0)
        assertTrue(noFret.glyphs.none { it.kind == "tab_tie" }, "缺品位数字的端点不画 TAB 弧")
        assertTrue(noFret.glyphs.any { it.kind == "tie" }, "五线谱弧不受影响")
    }

    @Test
    fun cross_system_slur_draws_a_tab_arc_per_row_and_labels_only_once() {
        val measures = (0 until 3).map { measureIndex ->
            val events = (0 until 4).map { eventIndex ->
                event(
                    "m${measureIndex}e$eventIndex",
                    measureIndex,
                    onset = eventIndex * QUARTER,
                    midi = 48,
                    stringId = 5,
                    fret = 3,
                    slurIds = if (measureIndex == 0 && eventIndex == 0 ||
                        measureIndex == 2 && eventIndex == 3
                    ) listOf("s1") else emptyList(),
                )
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        val score = scoreOf(measures).copy(
            slurs = listOf(Slur("s1", "m0e0", "m2e3", SlurKind.HAMMER_ON)),
        )
        val layout = buildLayout(score, viewport = portraitViewport(width = 194.0))
        assertEquals(3, layout.system_count)
        val arcs = (0 until 3).flatMap { index ->
            layout.system(index).glyphs.filter { it.kind == "tab_slur" }
        }
        val labels = (0 until 3).flatMap { index ->
            layout.system(index).glyphs.filter { it.kind == "tab_technique" }
        }
        assertTrue(arcs.size >= 3, "跨行连音应在每行留下半弧")
        assertEquals(1, labels.size, "跨行 slur 的技术字母只画一次")
        assertEquals("H", labels.single().text)
    }

    @Test
    fun annotation_none_hides_tab_arcs_but_keeps_staff_arcs() {
        val result = buildLayout(tieScore(), annotation = AnnotationLevel.NONE)
        val system = result.system(0)
        assertTrue(system.glyphs.any { it.kind == "tie" })
        assertTrue(system.glyphs.none { it.kind == "tab_tie" || it.kind == "tab_slur" })
        assertTrue(system.glyphs.none { it.kind == "tab_technique" })
    }

    @Test
    fun tab_only_keeps_tab_arcs_and_hides_staff_arcs() {
        val result = buildLayout(tieScore(), annotation = AnnotationLevel.TAB_ONLY)
        val system = result.system(0)
        assertTrue(system.glyphs.any { it.kind == "tab_tie" }, "仅六线谱仍画 TAB 延音弧")
        assertTrue(system.glyphs.none { it.kind == "tie" }, "仅六线谱不画五线谱弧")
        assertTrue(system.glyphs.none { it.kind == "staff_line" }, "仅六线谱不画五线谱线")
    }
}
