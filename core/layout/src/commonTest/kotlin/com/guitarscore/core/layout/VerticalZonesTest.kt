package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import com.guitarscore.contract.SystemLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * L-D8 纵向三区（《双谱表排版技术路线》§7.4、L-12、L-13）的验收面。
 *
 * - ABOVE_TAB：左手圈号统一在六线谱之上，盒底距首线 ≥ 0.3 倍字号；
 * - TAB：品位数字居中在弦线上；
 * - BELOW_TAB：右手 pima 统一在六线谱之下，盒顶距末线 ≥ 0.3 倍字号；
 * - 三区互不侵占；同一区内的冲突仍按优先级避让/丢弃；
 * - 分区后「ABOVE_TAB 丢圈号」不会连带丢掉 BELOW_TAB 的 pima（旧的整列优先级让路
 *   会连带，见 `LayoutAvoidanceTest.extreme_crowding...` 的分区不变式）。
 */
class VerticalZonesTest {

    @Test
    fun left_fingers_sit_above_tab_and_pima_below_tab_with_route_gap() {
        val rules = LayoutRules()
        val layout = buildLayout(
            scoreOf(
                listOf(
                    monophonicMeasure(
                        0,
                        event("e0", 0, midi = 72, stringId = 3, fret = 5, leftFinger = 2, rightFinger = "i"),
                    ),
                ),
            ),
        )
        val system = layout.system(0)
        val space = rules.space_px
        val textHeight = rules.text_font_height_spaces * space
        val gap = rules.tab_marker_gap_font_heights * textHeight
        val firstString = stringLineY(system, 1)
        val sixthString = stringLineY(system, 6)

        val left = system.glyphs.single { it.kind == "left_finger" }
        val right = system.glyphs.single { it.kind == "right_finger" }
        val fret = system.glyphs.single { it.kind == "fret_number" }

        // 圈号盒底 = 首线 − 0.3 倍字号（路线 §7.4 的间距下限），整体在 TAB 之上。
        assertEquals(firstString - gap, left.y + left.height, 1e-9, "圈号与第 1 弦线的间距必须 = 0.3 倍字号")
        assertTrue(left.y + left.height < firstString, "圈号必须整体在六线谱上方")
        // pima 盒顶 = 末线 + 0.3 倍字号，整体在 TAB 之下。
        assertEquals(sixthString + gap, right.y, 1e-9, "pima 与第 6 弦线的间距必须 = 0.3 倍字号")
        assertTrue(right.y > sixthString, "pima 必须整体在六线谱下方")
        // 品位数字仍居中在 3 弦上。
        assertEquals(stringLineY(system, 3), centerY(fret), 1e-9)
        assertEquals(0, layout.avoidance.dropped_count, "单音列三区各放得下，不该丢标记")
    }

    @Test
    fun left_fingers_are_not_anchored_to_their_own_string_lines() {
        // 5、6 弦两个音都带左手圈号：按路线它们统一在 TAB 上方，不再「贴在各自弦线上方」。
        val rules = LayoutRules()
        val layout = buildLayout(
            scoreOf(
                listOf(
                    monophonicMeasure(
                        0,
                        event("s5", 0, onset = 0, midi = 62, chordId = "c", stringId = 5, fret = 5, leftFinger = 2, rightFinger = "p"),
                        event("s6", 0, onset = 0, midi = 67, chordId = "c", stringId = 6, fret = 15, leftFinger = 3, rightFinger = "i"),
                    ),
                ),
            ),
        )
        val system = layout.system(0)
        val space = rules.space_px
        val textHeight = rules.text_font_height_spaces * space
        val gap = rules.tab_marker_gap_font_heights * textHeight
        val firstString = stringLineY(system, 1)
        val sixthString = stringLineY(system, 6)

        val lefts = system.glyphs.filter { it.kind == "left_finger" }
        assertEquals(2, lefts.size, "两个左手圈号都在 ABOVE_TAB 里上下叠放")
        assertTrue(lefts.all { it.y + it.height <= firstString - gap + 1e-9 }, "圈号不得落进 TAB 区")
        assertTrue(lefts.all { centerY(it) < firstString }, "圈号中心在首线之上")
        assertEquals(lefts[0].y - textHeight, lefts[1].y, 1e-9, "第二个圈号向上错开一个字高")

        val rights = system.glyphs.filter { it.kind == "right_finger" }
        assertEquals(1, rights.size, "BELOW_TAB 只放得下一行 pima")
        assertTrue(rights.single().y >= sixthString + gap - 1e-9, "pima 不得越过 BELOW_TAB 上沿")
        assertEquals("p", rights.single().text, "先发射的 pima 留下")
    }

    @Test
    fun three_zones_do_not_steal_from_each_other() {
        // 1 弦与 6 弦同时响：首/末弦上都有品位数字盒伸进间隔区，圈号/pima 仍必须守在自己的区里。
        val rules = LayoutRules()
        val layout = buildLayout(
            scoreOf(
                listOf(
                    monophonicMeasure(
                        0,
                        event("s1", 0, onset = 0, midi = 84, chordId = "c", stringId = 1, fret = 8, leftFinger = 2, rightFinger = "p"),
                        event("s6", 0, onset = 0, midi = 64, chordId = "c", stringId = 6, fret = 12, leftFinger = 3, rightFinger = "i"),
                    ),
                ),
            ),
        )
        val system = layout.system(0)
        val space = rules.space_px
        val gap = rules.tab_marker_gap_font_heights * rules.text_font_height_spaces * space
        val firstString = stringLineY(system, 1)
        val sixthString = stringLineY(system, 6)

        val markers = system.glyphs.filter {
            it.kind == "fret_number" || it.kind == "left_finger" || it.kind == "right_finger"
        }
        val lefts = markers.filter { it.kind == "left_finger" }
        val rights = markers.filter { it.kind == "right_finger" }
        val frets = markers.filter { it.kind == "fret_number" }
        assertEquals(2, lefts.size, "上下两条弦的圈号都放得进 ABOVE_TAB")
        assertEquals(1, rights.size, "两行 pima 在 BELOW_TAB 里只放得下一行")
        assertEquals(2, frets.size, "两个品位数字都在 TAB 区")

        // L-13：三区互不侵占——圈号整体在首线之上、pima 整体在末线之下、品位数字居中。
        assertTrue(lefts.all { it.y + it.height <= firstString - gap + 1e-9 }, "圈号进入 TAB 区")
        assertTrue(rights.all { it.y >= sixthString + gap - 1e-9 }, "pima 进入 TAB 区")
        assertEquals(stringLineY(system, 1), centerY(frets.single { it.text == "8" }), 1e-9)
        assertEquals(stringLineY(system, 6), centerY(frets.single { it.text == "12" }), 1e-9)

        // 同一列里任意两个标记仍不相交（品位数字盒与圈号/pima 盒也不相交）。
        for (a in markers.indices) {
            for (b in a + 1 until markers.size) {
                assertFalse(intersects2D(markers[a], markers[b]), "标记重叠：${describe(markers[a])} / ${describe(markers[b])}")
            }
        }
        // 标记不得压住符头/加线/休止符。
        val obstacles = system.glyphs.filter { it.kind == "notehead" || it.kind == "ledger_line" || it.kind == "rest" }
        for (marker in markers) {
            for (obstacle in obstacles) {
                assertFalse(
                    intersects2D(marker, obstacle),
                    "标记压住第 1 级字形：${describe(marker)} / ${describe(obstacle)}",
                )
            }
        }
    }

    @Test
    fun low_bass_chord_expands_staff_tab_gap_instead_of_losing_circles() {
        // 低音 G3（两条加线 + 符头）占住 ABOVE_TAB 的下半截：引擎必须按路线 §7.4
        // 「拉开两谱表之间的距离」加高本行 gap、把两个圈号都放下；BELOW_TAB 容量独立，
        // 仍只放 1 个 pima（丢的只有第 2 个 pima，不会连带丢圈号）。
        val layout = buildLayout(
            scoreOf(
                listOf(
                    monophonicMeasure(
                        0,
                        event("low", 0, onset = 0, midi = 55, chordId = "c", stringId = 6, fret = 3, leftFinger = 4, rightFinger = "p"),
                        event("high", 0, onset = 0, midi = 84, chordId = "c", stringId = 1, fret = 8, leftFinger = 1, rightFinger = "i"),
                    ),
                ),
            ),
        )
        val system = layout.system(0)
        val rules = LayoutRules()
        val space = rules.space_px
        val staffBottom = staffLineYOf(system, 4)
        val tabTop = stringLineY(system, 1)
        val expandedGap = tabTop - staffBottom
        assertEquals(2, system.glyphs.count { it.kind == "left_finger" }, "两个不同指号的圈号都在")
        assertEquals(1, system.glyphs.count { it.kind == "right_finger" }, "BELOW_TAB 只放下 1 个 pima")
        assertTrue(
            expandedGap > rules.staff_to_tab_gap_spaces * space + 1e-9,
            "G3 + 两个圈号必须把本行 gap 加高（实际 ${expandedGap / space} space）",
        )
        assertEquals(
            mapOf(VerticalPriority.RIGHT_FINGER to 1),
            layout.avoidance.dropped_by_priority,
            "只丢 BELOW_TAB 里放不下的第 2 个 pima，ABOVE_TAB 的圈号不受影响",
        )
        assertEquals("right_finger", layout.avoidance.dropped_markers.single().kind)
        assertEquals(AvoidanceDropReason.BAND_EXHAUSTED, layout.avoidance.dropped_markers.single().reason)
        // 圈号必须仍整体在首线之上、且不压 G3 的符头/加线。
        val gap = rules.tab_marker_gap_font_heights * rules.text_font_height_spaces * space
        for (left in system.glyphs.filter { it.kind == "left_finger" }) {
            assertTrue(left.y + left.height <= tabTop - gap + 1e-9, "圈号进入 TAB 区")
        }
        val obstacles = system.glyphs.filter { it.kind == "notehead" || it.kind == "ledger_line" }
        for (marker in system.glyphs.filter { it.kind == "left_finger" || it.kind == "right_finger" }) {
            for (obstacle in obstacles) {
                assertFalse(intersects2D(marker, obstacle), "标记压住第 1 级字形：${describe(marker)} / ${describe(obstacle)}")
            }
        }
    }


    @Test
    fun four_note_chord_keeps_distinct_left_fingers_and_one_pima_row() {
        // 路线 §11.3 的「四音和弦 + 全标注」：写谱开放弦 1–4 弦（E5 B4 G4 D4），
        // 四个指号 1/2/3/4 各不相同 → 四个圈号都要在 ABOVE_TAB 放下；BELOW_TAB 只放一行 pima。
        val rules = LayoutRules()
        val layout = buildLayout(
            scoreOf(
                listOf(
                    monophonicMeasure(
                        0,
                        event("s1", 0, onset = 0, midi = 76, chordId = "c", stringId = 1, fret = 0, leftFinger = 1, rightFinger = "p"),
                        event("s2", 0, onset = 0, midi = 71, chordId = "c", stringId = 2, fret = 0, leftFinger = 2, rightFinger = "i"),
                        event("s3", 0, onset = 0, midi = 67, chordId = "c", stringId = 3, fret = 0, leftFinger = 3, rightFinger = "m"),
                        event("s4", 0, onset = 0, midi = 62, chordId = "c", stringId = 4, fret = 0, leftFinger = 4, rightFinger = "a"),
                    ),
                ),
            ),
        )
        val system = layout.system(0)
        val space = rules.space_px
        val firstString = stringLineY(system, 1)
        val lefts = system.glyphs.filter { it.kind == "left_finger" }
        assertEquals(4, lefts.size, "四个不同指号各一个圈号")
        assertEquals(setOf("1", "2", "3", "4"), lefts.map { it.text }.toSet())
        assertTrue(lefts.all { it.y + it.height <= firstString + 1e-9 }, "圈号必须整体在 TAB 之上")
        assertEquals(4, system.glyphs.count { it.kind == "fret_number" }, "四个品位数字都在 TAB 区")
        assertEquals(1, system.glyphs.count { it.kind == "right_finger" }, "BELOW_TAB 只放得下一行 pima")
        assertEquals(
            mapOf(VerticalPriority.RIGHT_FINGER to 3),
            layout.avoidance.dropped_by_priority,
            "四个 pima 里只留下第一个，其余三个按 BELOW_TAB 容量丢弃",
        )
        // 圈号上下叠放、两两不重叠，且不压符头/加线。
        for (a in lefts.indices) {
            for (b in a + 1 until lefts.size) {
                assertFalse(intersects2D(lefts[a], lefts[b]), "圈号重叠：${describe(lefts[a])} / ${describe(lefts[b])}")
            }
        }
    }

    @Test
    fun identical_left_finger_in_one_column_draws_one_circle() {
        // 同一列三个音都标左手指 1（同一根食指，横按语义）→ 只画一个 ①，不叠三个。
        val layout = buildLayout(
            scoreOf(
                listOf(
                    monophonicMeasure(
                        0,
                        event("s1", 0, onset = 0, midi = 76, chordId = "c", stringId = 1, fret = 0, leftFinger = 1),
                        event("s2", 0, onset = 0, midi = 71, chordId = "c", stringId = 2, fret = 0, leftFinger = 1),
                        event("s3", 0, onset = 0, midi = 67, chordId = "c", stringId = 3, fret = 0, leftFinger = 1),
                    ),
                ),
            ),
        )
        val system = layout.system(0)
        assertEquals(1, system.glyphs.count { it.kind == "left_finger" }, "同一指号同列只画一次")
        assertEquals(3, system.glyphs.count { it.kind == "fret_number" }, "三根弦的品位数字照常各画一个")
        val firstString = stringLineY(system, 1)
        val left = system.glyphs.single { it.kind == "left_finger" }
        assertTrue(left.y + left.height <= firstString + 1e-9)
    }

    @Test
    fun adaptive_gap_repaginates_by_actual_system_height() {
        // 同一份 64 小节谱，两版只有音高/指法不同（横向字形宽度完全一样）：
        // 每小节四音都写 G3（6 弦 3 品）+ 左手 4 → 每行 gap 自适应加高；对照版写 G4 无圈号。
        fun measures(low: Boolean) = (0 until 64).map { measureIndex ->
            val events = (0 until 4).map { eventIndex ->
                if (low) {
                    event(
                        "m${measureIndex}e$eventIndex", measureIndex,
                        onset = eventIndex * QUARTER, midi = 55, stringId = 6, fret = 3, leftFinger = 4,
                    )
                } else {
                    event(
                        "m${measureIndex}e$eventIndex", measureIndex,
                        onset = eventIndex * QUARTER, midi = 67, stringId = 3, fret = 0,
                    )
                }
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        val shortViewport = portraitViewport(width = 1032.0, height = 640.0)
        val normal = buildLayout(scoreOf(measures(low = false)), viewport = shortViewport)
        val low = buildLayout(scoreOf(measures(low = true)), viewport = shortViewport)
        val rules = LayoutRules()
        val space = rules.space_px

        assertEquals(normal.system_count, low.system_count, "两版的横向断行必须一致")
        assertTrue(low.system_count >= 7, "64 小节在 1032 宽下至少 7 行，实际 ${low.system_count}")
        for (index in 0 until low.system_count) {
            val system = low.system(index)
            val gap = stringLineY(system, 1) - staffLineYOf(system, 4)
            assertTrue(
                gap > rules.staff_to_tab_gap_spaces * space + 1e-9,
                "第 $index 行含 G3 + 圈号，gap 必须加高（实际 ${gap / space} space）",
            )
        }
        for (index in 0 until normal.system_count) {
            assertEquals(
                rules.content_height_px,
                normal.system(index).y_bottom - normal.system(index).y_top,
                1e-9,
                "无圈号对照行保持默认高度",
            )
        }

        // 顺序装填：翻页只由「上一行的实际 pitch」决定。高度 640 → 默认 pitch 每页 3 行，
        // 自适应 pitch 每页 2 行；旧实现按统一的 3 行容量会让第二页的首行溢出页面底。
        val defaultPitch = rules.system_pitch_px
        val expandedPitch = low.system(0).y_bottom - low.system(0).y_top +
            (rules.system_padding_top_spaces + rules.system_padding_bottom_spaces) * space
        val available = 640.0 - 2.0 * rules.page_margin_px
        assertEquals(3, (available / defaultPitch).toInt(), "默认 pitch 下每页 3 行")
        assertEquals(2, (available / expandedPitch).toInt(), "自适应 pitch 下每页 2 行")
        assertEquals(3, normal.pages.first().systems.size, "对照版首页 3 行")
        assertEquals(2, low.pages.first().systems.size, "自适应版首页 2 行")
        assertTrue(low.pages.size > normal.pages.size, "变高后必须多翻一页")

        // 每页内的实际 y 必须按顺序装填，且行与行不重叠；行间距 = 上一行的实际 pitch。
        for (page in listOf(normal, low).flatMap { it.pages }) {
            var expectedTop = rules.page_margin_px + rules.system_padding_top_spaces * space
            for (system in page.systems) {
                assertEquals(expectedTop, system.y_top, 1e-9, "顺序装填的 y_top 不符")
                val pitch = system.y_bottom - system.y_top +
                    (rules.system_padding_top_spaces + rules.system_padding_bottom_spaces) * space
                expectedTop += pitch
            }
            val last = page.systems.last()
            assertTrue(
                last.y_bottom + rules.system_padding_bottom_spaces * space <= 640.0 - rules.page_margin_px + 1e-9,
                "页面最后一行不许越过页面下边距",
            )
        }
    }

    @Test
    fun route_gap_is_a_rule_with_a_hard_floor() {
        assertEquals(0.30, LayoutRules().tab_marker_gap_font_heights, 0.0)
        // §7.4 / L-12：圈号/pima 与最近弦线的间距 ≥ 0.3 倍字号——规则不接受更小的值。
        assertFailsWith<IllegalArgumentException> {
            LayoutRules(tab_marker_gap_font_heights = 0.29)
        }
        // 区高至少放得下一个字形：间距字段与上下留白耦合，配置错误在构造期就拒绝。
        assertFailsWith<IllegalArgumentException> {
            LayoutRules(system_padding_bottom_spaces = 1.5)
        }
    }

    // ── 小工具 ─────────────────────────────────────────────────────────────

    private fun stringLineY(system: SystemLayout, stringId: Int): Double {
        val line = system.glyphs.filter { it.kind == "string_line" }[stringId - 1]
        return centerY(line)
    }

    private fun staffLineYOf(system: SystemLayout, lineIndex: Int): Double =
        centerY(system.glyphs.filter { it.kind == "staff_line" }[lineIndex])

    private fun centerY(glyph: Glyph): Double = glyph.y + glyph.height / 2.0

    private fun intersects2D(a: Glyph, b: Glyph): Boolean =
        a.x < b.x + b.width && b.x < a.x + a.width &&
            a.y < b.y + b.height && b.y < a.y + a.height

    private fun describe(glyph: Glyph): String =
        "${glyph.kind}(${glyph.text}) x=${glyph.x} y=${glyph.y} w=${glyph.width} h=${glyph.height}"
}
