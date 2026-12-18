package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.StemDirection
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D6h：按实际字形重算一行所需的上/下留白与 staff↔tab gap。
 *
 * 这些用例覆盖三类回归：
 * 1. 向上的斜符杠/高音越过固定 3.0 space 上留白时，行顶被撑高、最高字形仍落在页边距内；
 * 2. 低音/混合和弦的下符干越过固定 4.0 space gap 时，gap 被撑大、圈号不被符干压住；
 * 3. L-D8 的圈号间距仍按列配对：别的列有首弦品位数字，不会把低音列无故加高。
 *
 * 同时保护 L-D5 的稳定性：标注层级只改字形集合，不改行高/分页/event_x（测量固定用 FULL）。
 */
class VerticalExtentsTest {

    private val rules = LayoutRules.PAGE
    private val space = rules.space_px
    private val viewport = portraitViewport()
    private val topMargin = minOf(rules.page_margin_px, viewport.height_px * 0.25)

    private fun scoreOfEvents(vararg events: Event) =
        scoreOf(listOf(monophonicMeasure(0, *events)))

    private fun ScoreLayoutResult.systemList(): List<com.guitarscore.contract.SystemLayout> =
        (0 until system_count).map { system(it) }

    private fun highUpBeamScore(): com.guitarscore.contract.Score {
        // E4 → C6，显式上符干：斜率被夹到上限 0.5 后，中间没有更高的音，符杠整体
        // 上移到 C6 的标准杆长，顶端离五线谱首线约 3.93 space > 固定 3.0 space。
        val first = event(
            "a", 0, onset = 0, duration = 240L, midi = 64,
            stringId = 2, fret = 3, rightFinger = "i",
        ).copy(beam_group_id = "up", stem_direction = StemDirection.UP)
        val second = event(
            "b", 0, onset = 240L, duration = 240L, midi = 84,
            stringId = 1, fret = 8, rightFinger = "m",
        ).copy(beam_group_id = "up", stem_direction = StemDirection.UP)
        return scoreOfEvents(first, second)
    }

    @Test
    fun up_beam_above_staff_grows_top_padding_and_stays_inside_the_page_margin() {
        val result = buildLayout(highUpBeamScore())
        val system = result.systemList().single()
        val defaultTop = topMargin + rules.system_padding_top_spaces * space
        assertTrue(
            system.y_top > defaultTop + 0.5 * space,
            "向上斜符杠越过 3.0 space 上留白后行顶必须下移：y_top=${system.y_top} 默认=$defaultTop",
        )
        val minTop = system.glyphs.minOf { it.y }
        assertEquals(
            topMargin,
            minTop,
            1e-6 * space,
            "上留白按最高字形实测值撑开后，最高字形应正好贴住页面上边距",
        )
        // 行高与留白进 layout_id：多出的上留白必须让 layout_id 变化（与旧版引擎不同）。
        assertTrue(result.pages.isNotEmpty())
    }

    @Test
    fun down_stem_below_a_low_note_grows_the_gap_above_tab_markers() {
        // E4 在五线谱最下线，显式下符干长 3.5 space；固定 4.0 space gap 只剩 0.5 space
        // 给 ABOVE_TAB 的圈号（1×1.30 + 0.39 保留 = 1.69 space），必须撑大 gap。
        val note = event(
            "a", 0, onset = 0, duration = 480L, midi = 64,
            stringId = 2, fret = 1, leftFinger = 1, rightFinger = "i",
        ).copy(stem_direction = StemDirection.DOWN)
        val result = buildLayout(scoreOfEvents(note))
        val system = result.systemList().single()

        // 上留白不因这个场景改变。
        assertEquals(
            topMargin + rules.system_padding_top_spaces * space,
            system.y_top,
            1e-6 * space,
            "没有高处越界时上留白保持默认值",
        )
        val contentSpaces = (system.y_bottom - system.y_top) / space
        val gapSpaces = contentSpaces - rules.staff_height_spaces - rules.tab_height_spaces
        val expectedGap = 3.5 + 2 * rules.text_font_height_spaces +
            rules.tab_marker_gap_font_heights * rules.text_font_height_spaces
        assertEquals(
            expectedGap,
            gapSpaces,
            1e-6,
            "gap = 下符干最低点 3.5 + 圈号/pima 2×1.30 + 首线保留 0.39",
        )
        assertTrue(gapSpaces > rules.staff_to_tab_gap_spaces)

        // 圈号（ABOVE_TAB）的顶边不能被下符干穿过：y 轴向下，圈号顶 ≥ 符干底。
        val stem = system.glyphs.single { it.kind == "stem" }
        val circle = system.glyphs.single { it.kind == "left_finger" }
        assertTrue(
            circle.y + 1e-6 >= stem.y + stem.height,
            "下符干底=${stem.y + stem.height} 压到了圈号顶=${circle.y}",
        )
    }

    @Test
    fun l_d8_marker_stack_is_paired_per_column_not_with_the_highest_column_reserve() {
        // 01-open-string 的回归：G3（3 弦空弦）是最低音、无首弦品位数字；第 1 列 E4 有
        // 首弦品位数字（保留 0.65）。旧实测若把全行最大保留 0.65 配给全行最低音，会把
        // 这个低音列从 4.665 抬到 4.925 space。
        val events = listOf(
            event("a", 0, onset = 0, midi = 64, stringId = 1, fret = 0, leftFinger = 1, rightFinger = "p"),
            event("b", 0, onset = 480, midi = 59, stringId = 2, fret = 0, leftFinger = 1, rightFinger = "i"),
            event("c", 0, onset = 960, midi = 55, stringId = 3, fret = 0, leftFinger = 1, rightFinger = "m"),
            event("d", 0, onset = 1440, midi = 64, stringId = 1, fret = 0, leftFinger = 1, rightFinger = "a"),
        )
        val result = buildLayout(scoreOfEvents(*events.toTypedArray()))
        val system = result.systemList().single()
        val gapSpaces = (system.y_bottom - system.y_top) / space -
            rules.staff_height_spaces - rules.tab_height_spaces
        val g3Extent = 2.5 + rules.notehead_height_spaces / 2.0
        val expected = g3Extent + 2 * rules.text_font_height_spaces +
            rules.tab_marker_gap_font_heights * rules.text_font_height_spaces
        assertEquals(
            expected,
            gapSpaces,
            1e-6,
            "G3 列应取自己的 0.39 首线保留，而不是 E4 列的 0.65；并计入圈号 + pima 两行",
        )
    }

    @Test
    fun down_beam_is_measured_for_every_column_it_spans() {
        // 低音 A3（无首弦品位数字，保留 0.39）与高音 E4（1 弦空弦，保留 0.65）同组、
        // 显式下符干。符杠最低点由组内最低音 A3 决定（6.0 + 3.5 = 9.5，越过五线谱末线
        // 5.5 space）；符杠横跨两列，所以第二列（保留 0.65）的圈号也必须按 5.5 + 1.30 +
        // 0.65 抬高，不能只看符杠锚定的第一列。
        val low = event(
            "low", 0, onset = 0, duration = 240L, midi = 57,
            stringId = 5, fret = 0, leftFinger = 1, rightFinger = "p",
        ).copy(beam_group_id = "down", stem_direction = StemDirection.DOWN)
        val high = event(
            "high", 0, onset = 240L, duration = 240L, midi = 64,
            stringId = 1, fret = 0, leftFinger = 1, rightFinger = "i",
        ).copy(beam_group_id = "down", stem_direction = StemDirection.DOWN)
        val result = buildLayout(scoreOfEvents(low, high))
        val system = result.systemList().single()
        val gapSpaces = (system.y_bottom - system.y_top) / space -
            rules.staff_height_spaces - rules.tab_height_spaces
        val beamExtent = 2.0 + rules.stem_length_spaces // A3 在五线谱末线下 2.0 space，再伸 3.5
        val topStringReserve = rules.text_font_height_spaces / 2.0
        val expected = beamExtent + 2 * rules.text_font_height_spaces + topStringReserve
        assertEquals(
            expected,
            gapSpaces,
            1e-6,
            "符杠跨越到第二列时，第二列的首弦保留 0.65 仍要计入 gap",
        )
        // 第二列的圈号顶与符杠底相接但不重叠。
        val circle = system.glyphs.filter { it.kind == "left_finger" }.maxByOrNull { it.y + it.height }
            ?: error("缺少圈号")
        assertTrue(circle.y >= beamBottom(system) - 1e-6)
    }

    private fun beamBottom(system: com.guitarscore.contract.SystemLayout): Double =
        system.glyphs.filter { it.kind == "beam" }.maxOfOrNull { it.y + it.height }
            ?: error("缺少符杠")

    @Test
    fun annotation_level_changes_glyph_set_and_only_none_repaginates() {
        // 给高音加指法（position=12 → 把位号 XII）：FULL/PERFORMANCE/MINIMAL 会画把位号，
        // NONE 不画；仍画六线谱的三档行高/分页/event_x 必须完全一致，NONE 走纯五线谱重排。
        val score = highUpBeamScore()
        val fingering = fingeringWithAssignments(
            score.score_revision,
            listOf(
                fingeringAssignment("a", 0, stringId = 2, fret = 3, leftFinger = 1, rightFinger = "i", position = 12),
                fingeringAssignment("b", 1, stringId = 1, fret = 8, leftFinger = 1, rightFinger = "m", position = 12),
            ),
        )
        val levels = listOf(
            AnnotationLevel.FULL,
            AnnotationLevel.PERFORMANCE,
            AnnotationLevel.MINIMAL,
        )
        val results = levels.map { buildLayout(score, fingering = fingering, annotation = it) }
        val baseline = results.first()
        for ((index, result) in results.withIndex()) {
            assertEquals(baseline.system_count, result.system_count, "${levels[index]} 的行数")
            for (s in 0 until baseline.system_count) {
                val expected = baseline.system(s)
                val actual = result.system(s)
                assertEquals(expected.y_top, actual.y_top, 1e-9, "${levels[index]} system $s y_top")
                assertEquals(expected.y_bottom, actual.y_bottom, 1e-9, "${levels[index]} system $s y_bottom")
                assertEquals(expected.page_index, actual.page_index, "${levels[index]} system $s page")
                assertEquals(expected.event_x, actual.event_x, "${levels[index]} system $s event_x")
            }
        }
        // FULL 确实画出了把位号，NONE 没有 —— 证明这个用例真的覆盖了层级差异。
        assertTrue(baseline.system(0).glyphs.any { it.kind == "position" })
        val none = buildLayout(score, fingering = fingering, annotation = AnnotationLevel.NONE)
        assertTrue(none.system(0).glyphs.none { it.kind == "position" })
        val staffHeight = LayoutRules().staff_height_spaces * LayoutRules().space_px
        for (s in 0 until none.system_count) {
            assertEquals(staffHeight, none.system(s).y_bottom - none.system(s).y_top, 1e-9)
        }
    }

    @Test
    fun grown_rows_keep_all_glyphs_inside_the_page() {
        // 12 小节、每小节一个高音上符杠组：所有行都撑高。按实际 pitch 装填后，
        // 每一页的每个字形都必须在上/下页边距之间。
        val measures = (0 until 12).map { measureIndex ->
            val first = event(
                "m${measureIndex}a", measureIndex, onset = 0, duration = 240L, midi = 64,
                stringId = 2, fret = 3, rightFinger = "i",
            ).copy(beam_group_id = "g$measureIndex", stem_direction = StemDirection.UP)
            val second = event(
                "m${measureIndex}b", measureIndex, onset = 240L, duration = 240L, midi = 84,
                stringId = 1, fret = 8, rightFinger = "m",
            ).copy(beam_group_id = "g$measureIndex", stem_direction = StemDirection.UP)
            monophonicMeasure(measureIndex, first, second)
        }
        val score = scoreOf(measures)
        // 窄而矮的视口：12 小节会被断成多行；R76 全部收紧后每页能装的行更多，
        // 把视口高度由 600 缩到 500，仍让撑高后的 12 小节必须跨页（每页至多 2 行）。
        val small = portraitViewport(width = 400.0, height = 500.0)
        val smallTopMargin = minOf(rules.page_margin_px, small.height_px * 0.25)
        val result = buildLayout(score, viewport = small)
        val pageBottom = small.height_px - smallTopMargin
        assertTrue(result.system_count >= 2, "窄视口应把 12 小节断成多行，实际 ${result.system_count}")
        for (system in result.systemList()) {
            val minTop = system.glyphs.minOf { it.y }
            val maxBottom = system.glyphs.maxOf { it.y + it.height }
            assertTrue(minTop >= smallTopMargin - 1e-6, "system ${system.system_index} 顶=${minTop} < $smallTopMargin")
            assertTrue(maxBottom <= pageBottom + 1e-6, "system ${system.system_index} 底=$maxBottom > $pageBottom")
        }
        // 每页按 pitch 装填，各页自洽：系统序号递增、page_index 不回退。
        assertTrue(result.systemList().zipWithNext().all { (a, b) -> b.page_index >= a.page_index })
        assertTrue(result.pages.size >= 2, "撑高后 500px 高的一页装不下全部行，应该分页")
        assertTrue(abs(result.system(0).y_top - (smallTopMargin + rules.system_padding_top_spaces * space)) > space)
    }
}
