package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StemDirection
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * L-D6c 补记二：同侧重叠弧的错层。
 *
 * 三个核心约束：
 * 1. 两条端点重合的同侧弧不再叠在一起，且端点仍贴符头；
 * 2. 嵌套的短弧先放、长弧被抬到外侧（规则按跨度而不是输入顺序）；
 * 3. 不同音高、纵向本来就分开的弧不被动。
 */
class ArcStackTest {
    private val rules = LayoutRules()
    private val space = rules.space_px
    private val noteheadHalf = rules.notehead_width_spaces * space / 2.0
    private val endpointOffset = rules.arc_endpoint_offset_spaces * space
    private val tieBulge = rules.tie_arc_bulge_spaces * space
    private val gap = rules.arc_stack_gap_spaces * space
    /** 端点千分比在 `text` 里四舍五入，重建曲线时允许的量化误差（远小于一个字）。 */
    private val rounding = 0.05 * space
    private val eps = 1e-6

    private fun parseArc(token: String): Triple<Boolean, Double, Double> {
        val parts = token.split(':')
        assertEquals(3, parts.size, "弧 text 必须形如 u/d:left:right，实际 $token")
        return Triple(parts[0] == "u", parts[1].toInt() / 1000.0, parts[2].toInt() / 1000.0)
    }

    /** 用弧盒+文本重建二次曲线，返回它在页面 x 处的高度。 */
    private fun arcY(arc: Glyph, x: Double): Double {
        val (up, leftFraction, rightFraction) = parseArc(arc.text!!)
        val fromY = arc.y + arc.height * leftFraction
        val toY = arc.y + arc.height * rightFraction
        val controlY = if (up) arc.y else arc.y + arc.height
        val t = ((x - arc.x) / arc.width).coerceIn(0.0, 1.0)
        val inverse = 1.0 - t
        return inverse * inverse * fromY + 2.0 * t * inverse * controlY + t * t * toY
    }

    private fun noteheadCenterY(glyphs: List<Glyph>, linearIndex: Int): Double {
        val head = glyphs.single { it.kind == "notehead" && it.event_linear_index == linearIndex }
        return head.y + head.height / 2.0
    }

    private fun noteheadsDown(vararg notes: Pair<String, Long>): Score =
        scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    *notes.map { (id, onset) ->
                        event(id, 0, onset = onset, midi = 64)
                            .copy(stem_direction = StemDirection.DOWN)
                    }.toTypedArray(),
                ),
            ),
        )

    private fun slurCase(vararg slurs: Slur): Score {
        val score = noteheadsDown("a" to 0L, "b" to 480L, "c" to 960L, "d" to 1440L)
        return score.copy(slurs = slurs.toList())
    }

    @Test
    fun duplicate_slurs_are_lifted_apart_while_endpoints_stay_attached() {
        val score = noteheadsDown("a" to 0L, "b" to 480L).copy(
            slurs = listOf(
                Slur("s1", "a", "b", SlurKind.LEGATO),
                Slur("s2", "a", "b", SlurKind.LEGATO),
            ),
        )
        val layout = buildLayout(score)
        val glyphs = layout.system(0).glyphs
        val arcs = glyphs.filter { it.kind == "slur" }
        assertEquals(2, arcs.size, "两条同端点连音线都应保留")
        assertEquals(arcs[0].x, arcs[1].x, eps, "两条弧仍连在同一对符头上")
        assertEquals(arcs[0].width, arcs[1].width, eps)

        val startY = noteheadCenterY(glyphs, 0) - endpointOffset
        val stopY = noteheadCenterY(glyphs, 1) - endpointOffset
        for (arc in arcs) {
            val (up, leftFraction, rightFraction) = parseArc(arc.text!!)
            assertTrue(up, "符干向下时弧应在上方")
            assertEquals(startY, arc.y + arc.height * leftFraction, 2e-2, "半弧端点不能离开符头")
            assertEquals(stopY, arc.y + arc.height * rightFraction, 2e-2)
            assertEquals(
                layout.eventX(0) + noteheadHalf,
                arc.x,
                eps,
                "弧的左端仍贴起点符头右缘",
            )
            assertEquals(
                layout.eventX(1) - noteheadHalf,
                arc.x + arc.width,
                eps,
                "弧的右端仍贴终点符头左缘",
            )
        }

        for (fraction in listOf(0.2, 0.4, 0.5, 0.6, 0.8)) {
            val x = arcs[0].x + arcs[0].width * fraction
            val separation = abs(arcY(arcs[0], x) - arcY(arcs[1], x))
            assertTrue(
                separation >= gap - rounding,
                "弧在 $fraction 处只差 $separation px，应至少错开 $gap px",
            )
        }
        assertTrue(
            arcs[0].height != arcs[1].height,
            "两条同端点弧必须错层（一条增大拱高），不能完全重合",
        )
    }

    @Test
    fun nested_slurs_put_the_longer_arc_outside_the_short_inner_arc() {
        // 故意先给外层长弧、后给内层短弧：错层必须按跨度排序，不能照输入顺序。
        val score = slurCase(
            Slur("outer", "a", "d", SlurKind.LEGATO),
            Slur("inner", "b", "c", SlurKind.LEGATO),
        )
        val layout = buildLayout(score)
        val glyphs = layout.system(0).glyphs
        val arcs = glyphs.filter { it.kind == "slur" }.sortedBy { it.width }
        assertEquals(2, arcs.size)
        val inner = arcs.first()
        val outer = arcs.last()
        assertTrue(outer.width > inner.width)
        assertTrue(outer.height > inner.height + eps, "更长的外弧应被增大拱高到短弧外侧")

        for (fraction in listOf(0.2, 0.4, 0.5, 0.6, 0.8)) {
            val x = inner.x + inner.width * fraction
            val outerY = arcY(outer, x)
            val innerY = arcY(inner, x)
            assertTrue(
                outerY <= innerY - gap + rounding,
                "在 $fraction 处外弧 y=$outerY 应在内弧 y=$innerY 上方至少 $gap px",
            )
        }

        // 长弧的端点仍连到 m0 首音与末音，短弧仍连到中间两音。
        assertEquals(layout.eventX(0) + noteheadHalf, outer.x, eps)
        assertEquals(layout.eventX(3) - noteheadHalf, outer.x + outer.width, eps)
        assertEquals(layout.eventX(1) + noteheadHalf, inner.x, eps)
        assertEquals(layout.eventX(2) - noteheadHalf, inner.x + inner.width, eps)
    }

    @Test
    fun ties_on_vertically_separate_chord_notes_are_not_lifted() {
        val score = scoreOf(
            listOf(
                monophonicMeasure(
                    0,
                    event(
                        "a0",
                        0,
                        onset = 0,
                        midi = 64,
                        chordId = "c0",
                        tie = tie(true, false, "t-low"),
                    ).copy(stem_direction = StemDirection.DOWN),
                    event(
                        "a1",
                        0,
                        onset = 0,
                        midi = 67,
                        chordId = "c0",
                        tie = tie(true, false, "t-high"),
                    ).copy(stem_direction = StemDirection.DOWN),
                    event(
                        "b0",
                        0,
                        onset = 480,
                        midi = 64,
                        chordId = "c1",
                        tie = tie(false, true, "t-low"),
                    ).copy(stem_direction = StemDirection.DOWN),
                    event(
                        "b1",
                        0,
                        onset = 480,
                        midi = 67,
                        chordId = "c1",
                        tie = tie(false, true, "t-high"),
                    ).copy(stem_direction = StemDirection.DOWN),
                ),
            ),
        )
        val ties = buildLayout(score).system(0).glyphs.filter { it.kind == "tie" }
        assertEquals(2, ties.size, "和弦两个音各一条延音线")
        // 两个音相差 3.5 space，远大于错层净空：两条弧都应保持原始拱高，不做无谓抬升。
        for (tie in ties) {
            assertEquals(2.0 * tieBulge, tie.height, 2e-2, "纵向已分开的延音弧不应被错层抬升")
        }
    }

    @Test
    fun rule_validation_rejects_negative_stack_parameters() {
        assertFailsWith<IllegalArgumentException> {
            rules.copy(arc_stack_gap_spaces = -0.1)
        }
        assertFailsWith<IllegalArgumentException> {
            rules.copy(arc_stack_max_shift_spaces = -0.1)
        }
    }
}
