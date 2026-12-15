package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * L-D6c：延音线 / 连音线弧。
 *
 * 覆盖四层：
 * 1. 弧的字形盒与 `u/d:<左>:<右>` 编码（拱向 = 符干反方向）；
 * 2. 延音链逐段成弧、缺端点不猜、连音线按 `Score.slurs` 成弧；
 * 3. 连音线跨 system：起点行/中间行/终点行各一段，行首行尾是「半弧」；
 * 4. 标注层级 NONE 下弧仍发射（弧和节奏一样属于谱面，而不是指法提示）。
 */
class ArcGlyphTest {

    private val rules = LayoutRules()
    private val space = rules.space_px
    private val noteheadHalf = rules.notehead_width_spaces * space / 2.0
    private val endpointOffset = rules.arc_endpoint_offset_spaces * space
    private val tieBulge = rules.tie_arc_bulge_spaces * space
    private val slurBulge = rules.slur_arc_bulge_spaces * space
    private val eps = 1e-6

    private fun singleMeasure(vararg events: Event): Score =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun arcOf(glyphs: List<Glyph>): Glyph = glyphs.single { it.kind == "tie" || it.kind == "slur" }

    private fun notehead(glyphs: List<Glyph>, linearIndex: Int): Glyph =
        glyphs.single { it.kind == "notehead" && it.event_linear_index == linearIndex }

    /** 解析 `u/d:<左千分比>:<右千分比>`，返回 (是否向上, 左端点分数, 右端点分数)。 */
    private fun parseArc(token: String): Triple<Boolean, Double, Double> {
        val parts = token.split(':')
        assertEquals(3, parts.size, "弧 text 必须形如 u/d:left:right，实际 $token")
        return Triple(parts[0] == "u", parts[1].toInt() / 1000.0, parts[2].toInt() / 1000.0)
    }

    // ── 同 system 的弧 ─────────────────────────────────────────────────────

    @Test
    fun tie_between_two_notes_uses_notehead_edges_and_opposite_stem_direction() {
        // C4 默认符干向上 → 延音线在下面。两个音同高，弧盒的上下就是端点和控制点。
        val result = buildLayout(
            singleMeasure(
                event("a", 0, onset = 0, midi = 60, tie = tie(true, false, "t1")),
                event("b", 0, onset = 480, midi = 60, tie = tie(false, true, "t1")),
            ),
        )
        val glyphs = result.system(0).glyphs
        val arc = arcOf(glyphs)
        val startHead = notehead(glyphs, 0)
        val stopHead = notehead(glyphs, 1)
        val startCenter = startHead.y + startHead.height / 2.0
        val stopCenter = stopHead.y + stopHead.height / 2.0
        val startX = result.eventX(0)
        val stopX = result.eventX(1)

        assertEquals("tie", arc.kind)
        assertEquals("d:0:0", arc.text, "符干向上时延音线向下拱，两端点都在盒顶")
        assertEquals(startX + noteheadHalf, arc.x, eps, "起点贴符头右缘")
        assertEquals(stopX - noteheadHalf, arc.x + arc.width, eps, "终点贴符头左缘")
        assertEquals(startCenter + endpointOffset, arc.y, eps)
        val (up, left, right) = parseArc(arc.text!!)
        assertTrue(!up)
        assertEquals(startCenter + endpointOffset, arc.y + arc.height * left, eps)
        assertEquals(stopCenter + endpointOffset, arc.y + arc.height * right, eps)
        assertEquals(2.0 * tieBulge, arc.height, eps, "同高端点的向下弧高度 = 2 × 拱高")
        assertEquals(0, arc.event_linear_index, "弧挂在起点事件上")
    }

    @Test
    fun tie_goes_above_when_stems_point_down() {
        val result = buildLayout(
            singleMeasure(
                event("a", 0, onset = 0, midi = 60, tie = tie(true, false, "t1"))
                    .copy(stem_direction = StemDirection.DOWN),
                event("b", 0, onset = 480, midi = 60, tie = tie(false, true, "t1"))
                    .copy(stem_direction = StemDirection.DOWN),
            ),
        )
        val glyphs = result.system(0).glyphs
        val arc = arcOf(glyphs)
        val head = notehead(glyphs, 0)
        val center = head.y + head.height / 2.0

        assertEquals("u:1000:1000", arc.text, "符干向下时弧向上拱，两端点在盒底")
        assertEquals(center - endpointOffset, arc.y + arc.height, eps)
        assertEquals(2.0 * tieBulge, arc.height, eps)
        assertEquals(2, glyphs.count { it.kind == "stem" }, "两个音各有一根向下的符干")
    }

    @Test
    fun tie_chain_emits_one_arc_per_adjacent_segment() {
        val result = buildLayout(
            singleMeasure(
                event("a", 0, onset = 0, midi = 60, tie = tie(true, false, "t1")),
                event("b", 0, onset = 480, midi = 60, tie = tie(true, true, "t1")),
                event("c", 0, onset = 960, midi = 60, tie = tie(false, true, "t1")),
            ),
        )
        val ties = result.system(0).glyphs.filter { it.kind == "tie" }
        assertEquals(2, ties.size, "a→b、b→c 两段延音各一条弧")
        val resultX0 = result.eventX(0)
        val resultX1 = result.eventX(1)
        val resultX2 = result.eventX(2)
        assertEquals(resultX0 + noteheadHalf, ties[0].x, eps)
        assertEquals(resultX1 - noteheadHalf, ties[0].x + ties[0].width, eps)
        assertEquals(resultX1 + noteheadHalf, ties[1].x, eps)
        assertEquals(resultX2 - noteheadHalf, ties[1].x + ties[1].width, eps)
        assertEquals(listOf(0, 1), ties.map { it.event_linear_index })
    }

    @Test
    fun tie_without_its_stop_is_not_guessed() {
        val result = buildLayout(
            singleMeasure(event("a", 0, midi = 60, tie = tie(true, false, "t1"))),
        )
        assertTrue(result.system(0).glyphs.none { it.kind == "tie" }, "只有 is_tie_start 时不画弧")
    }

    @Test
    fun slur_endpoints_follow_the_two_noteheads_even_when_the_melody_changes_pitch() {
        val start = event("a", 0, onset = 0, midi = 60, slurIds = listOf("s1"))
        val stop = event("b", 0, onset = 480, midi = 64, slurIds = listOf("s1"))
        val score = singleMeasure(start, stop).copy(
            slurs = listOf(Slur("s1", "a", "b", SlurKind.HAMMER_ON)),
        )
        val result = buildLayout(score)
        val glyphs = result.system(0).glyphs
        val arc = arcOf(glyphs)
        val startHead = notehead(glyphs, 0)
        val stopHead = notehead(glyphs, 1)
        val startCenter = startHead.y + startHead.height / 2.0
        val stopCenter = stopHead.y + stopHead.height / 2.0
        val startY = startCenter + endpointOffset
        val stopY = stopCenter + endpointOffset

        assertEquals("slur", arc.kind)
        assertEquals(result.eventX(0) + noteheadHalf, arc.x, eps)
        assertEquals(result.eventX(1) - noteheadHalf, arc.x + arc.width, eps)
        fun endpointY(fraction: Double): Double = arc.y + arc.height * fraction
        val (up, left, right) = parseArc(arc.text!!)
        assertTrue(!up, "符干向上 → 连线向下拱")
        assertEquals(startY, endpointY(left), 2e-2)
        assertEquals(stopY, endpointY(right), 2e-2)
        assertEquals(
            maxOf(startY, stopY) + 2.0 * slurBulge - minOf(startY, stopY),
            arc.height,
            2e-2,
        )
    }

    @Test
    fun slur_points_at_missing_note_is_skipped() {
        val score = singleMeasure(event("a", 0, midi = 60)).copy(
            slurs = listOf(Slur("s1", "a", "not-there", SlurKind.LEGATO)),
        )
        assertTrue(buildLayout(score).system(0).glyphs.none { it.kind == "slur" })
    }

    // ── 跨 system 的半弧 ──────────────────────────────────────────────────

    @Test
    fun slur_across_three_systems_draws_start_middle_and_end_arcs() {
        // 每小节 4 个四分音符；视口压到一行只放得下 1 小节。连音线不封断行边界，
        // 所以 3 个小节会拆成 3 个 system；弧从第 1 小节首音跨到第 3 小节末音。
        val measures = (0 until 3).map { measureIndex ->
            val events = (0 until 4).map { eventIndex ->
                val isStart = measureIndex == 0 && eventIndex == 0
                val isStop = measureIndex == 2 && eventIndex == 3
                event(
                    "m${measureIndex}e$eventIndex",
                    measureIndex,
                    onset = eventIndex * QUARTER,
                    midi = 60 + eventIndex,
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

        val first = layout.system(0)
        val middle = layout.system(1)
        val last = layout.system(2)
        val firstArc = first.glyphs.single { it.kind == "slur" }
        val middleArc = middle.glyphs.single { it.kind == "slur" }
        val lastArc = last.glyphs.single { it.kind == "slur" }

        // 起点行：起点符头右缘 → 本行谱线右端。
        val firstStaff = first.glyphs.first { it.kind == "staff_line" }
        val firstRight = firstStaff.x + firstStaff.width
        assertEquals(layout.eventX(0) + noteheadHalf, firstArc.x, eps)
        assertEquals(firstRight, firstArc.x + firstArc.width, eps)
        assertEquals(0, firstArc.event_linear_index, "起点半弧挂起点事件")

        // 中间行：谱线左端 → 行尾。
        val middleStaff = middle.glyphs.first { it.kind == "staff_line" }
        val middleLeft = middleStaff.x
        assertEquals(middleLeft, middleArc.x, eps)
        assertEquals(middleStaff.x + middleStaff.width, middleArc.x + middleArc.width, eps)
        assertEquals(null, middleArc.event_linear_index, "中间行弧不属于单个端点事件")

        // 终点行：谱线左端 → 终点符头左缘。
        val lastStaff = last.glyphs.first { it.kind == "staff_line" }
        val lastLeft = lastStaff.x
        val stopLinear = 2 * 4 + 3
        assertEquals(lastLeft, lastArc.x, eps)
        assertEquals(layout.eventX(stopLinear) - noteheadHalf, lastArc.x + lastArc.width, eps)
        assertEquals(stopLinear, lastArc.event_linear_index, "终点半弧挂终点事件")

        // 起点行/终点行都是半弧；方向由起点符干决定（C4 默认向上 → 向下拱）。
        assertTrue(firstArc.text!!.startsWith("d:"))
        assertTrue(lastArc.text!!.startsWith("d:"))
        assertEquals(2.0 * slurBulge, firstArc.height, 2e-2)
        assertEquals(2.0 * slurBulge, lastArc.height, 2e-2)
    }

    @Test
    fun slur_starting_at_the_last_note_of_a_system_keeps_a_half_arc() {
        // 两端对齐会把每行最后一列的中心强制落到右边界；如果连音线正好从最后一个音
        // 起，符头右缘已经在右边界之外。此时起点半弧必须用最小跨度保底，不能消失。
        val measures = (0 until 2).map { measureIndex ->
            val events = (0 until 4).map { eventIndex ->
                val isStart = measureIndex == 0 && eventIndex == 3
                val isStop = measureIndex == 1 && eventIndex == 0
                event(
                    "m${measureIndex}e$eventIndex",
                    measureIndex,
                    onset = eventIndex * QUARTER,
                    midi = 60 + eventIndex,
                    slurIds = if (isStart || isStop) listOf("s1") else emptyList(),
                )
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        val score = scoreOf(measures).copy(
            slurs = listOf(Slur("s1", "m0e3", "m1e0", SlurKind.LEGATO)),
        )
        val layout = buildLayout(score, viewport = portraitViewport(width = 194.0))
        assertEquals(2, layout.system_count)

        val startArc = layout.system(0).glyphs.single { it.kind == "slur" }
        val endArc = layout.system(1).glyphs.single { it.kind == "slur" }
        assertEquals(layout.eventX(3) + noteheadHalf, startArc.x, eps)
        assertEquals(
            rules.arc_min_span_spaces * space,
            startArc.width,
            eps,
            "行尾符头中心贴右边界时，起点半弧保底为 arc_min_span_spaces",
        )
        val targetStaff = layout.system(1).glyphs.first { it.kind == "staff_line" }
        assertEquals(targetStaff.x, endArc.x, eps)
        assertEquals(layout.eventX(4) - noteheadHalf, endArc.x + endArc.width, eps)
    }

    // ── 标注层级 ───────────────────────────────────────────────────────────

    @Test
    fun annotation_none_still_emits_arcs() {
        val start = event("a", 0, onset = 0, midi = 60, slurIds = listOf("s1"), tie = tie(true, false, "t1"))
        val stop = event(
            "b", 0, onset = 480, midi = 60, slurIds = listOf("s1"),
            tie = tie(false, true, "t1"),
        )
        val score = singleMeasure(start, stop).copy(
            slurs = listOf(Slur("s1", "a", "b", SlurKind.HAMMER_ON)),
        )
        val glyphs = buildLayout(score, annotation = AnnotationLevel.NONE).system(0).glyphs
        assertTrue(glyphs.any { it.kind == "tie" }, "NONE 下延音弧仍发射")
        assertTrue(glyphs.any { it.kind == "slur" }, "NONE 下连音弧仍发射")
    }

    @Test
    fun arc_rule_fields_are_validated() {
        assertFailsWith<IllegalArgumentException> { LayoutRules(tie_arc_bulge_spaces = 0.0) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(slur_arc_bulge_spaces = -0.1) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(arc_endpoint_offset_spaces = -0.1) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(arc_min_span_spaces = 0.0) }
    }
}
