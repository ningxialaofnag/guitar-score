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
 * - ABOVE_TAB：左手圈号与右手 pima 都在六线谱之上，盒底距首线 ≥ 0.3 倍字号；
 * - TAB：品位数字居中在弦线上；
 * - BELOW_TAB：L-D14 起放六线谱自身的节奏符号（不参与本避让器）；
 * - 三区互不侵占；ABOVE_TAB 内左右手标记按优先级叠放。
 */
class VerticalZonesTest {

    @Test
    fun left_fingers_and_pima_share_the_middle_band_with_route_gap() {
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
        val left = system.glyphs.single { it.kind == "left_finger" }
        val right = system.glyphs.single { it.kind == "right_finger" }
        val fret = system.glyphs.single { it.kind == "fret_number" }

        // 圈号盒底 = 首线 − 0.3 倍字号（路线 §7.4 的间距下限），整体在 TAB 之上。
        assertEquals(firstString - gap, left.y + left.height, 1e-9, "圈号与第 1 弦线的间距必须 = 0.3 倍字号")
        assertTrue(left.y + left.height < firstString, "圈号必须整体在六线谱上方")
        // L-D14：pima 排在圈号上方，两者同处 ABOVE_TAB。
        assertEquals(left.y, right.y + right.height, 1e-9, "pima 紧贴圈号上方")
        assertTrue(right.y + right.height < firstString, "pima 必须在六线谱上方")
        // 品位数字仍居中在 3 弦上。
        assertEquals(stringLineY(system, 3), centerY(fret), 1e-9)
        assertEquals(0, layout.avoidance.dropped_count, "单音列左右手各一行，不该丢标记")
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
        val lefts = system.glyphs.filter { it.kind == "left_finger" }
        assertEquals(2, lefts.size, "两个左手圈号都在 ABOVE_TAB 里上下叠放")
        assertTrue(lefts.all { it.y + it.height <= firstString - gap + 1e-9 }, "圈号不得落进 TAB 区")
        assertTrue(lefts.all { centerY(it) < firstString }, "圈号中心在首线之上")
        assertEquals(lefts[0].y - textHeight, lefts[1].y, 1e-9, "第二个圈号向上错开一个字高")

        val rights = system.glyphs.filter { it.kind == "right_finger" }
        assertEquals(2, rights.size, "两个 pima 都排在圈号上方")
        assertTrue(
            rights.all { it.y + it.height <= lefts.minOf { left -> left.y } + 1e-9 },
            "pima 必须整体在圈号上方",
        )
        assertEquals(listOf("p", "i"), rights.map { it.text }, "pima 保留各自的发射顺序")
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

        val markers = system.glyphs.filter {
            it.kind == "fret_number" || it.kind == "left_finger" || it.kind == "right_finger"
        }
        val lefts = markers.filter { it.kind == "left_finger" }
        val rights = markers.filter { it.kind == "right_finger" }
        val frets = markers.filter { it.kind == "fret_number" }
        assertEquals(2, lefts.size, "上下两条弦的圈号都放得进 ABOVE_TAB")
        assertEquals(2, rights.size, "两条弦的 pima 都与圈号共用 ABOVE_TAB")
        assertEquals(2, frets.size, "两个品位数字都在 TAB 区")

        // L-13/L-D14：圈号与 pima 整体在首线之上，节奏在末线下方，品位数字居中。
        assertTrue(lefts.all { it.y + it.height <= firstString - gap + 1e-9 }, "圈号进入 TAB 区")
        assertTrue(rights.all { it.y + it.height <= firstString - gap + 1e-9 }, "pima 进入 TAB 区")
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
        // 「拉开两谱表之间的距离」加高本行 gap、把两个圈号与两个 pima 都放下。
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
        assertEquals(2, system.glyphs.count { it.kind == "right_finger" }, "两个 pima 都排在圈号上方")
        assertTrue(
            expandedGap > rules.staff_to_tab_gap_spaces * space + 1e-9,
            "G3 + 两个圈号必须把本行 gap 加高（实际 ${expandedGap / space} space）",
        )
        assertEquals(0, layout.avoidance.dropped_count, "中间带自适应加高后圈号与 pima 都不丢")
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
        // 四个指号 1/2/3/4 各不相同 → 四个圈号与四个 pima 都要在 ABOVE_TAB 放下。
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
        assertEquals(4, system.glyphs.count { it.kind == "right_finger" }, "四个 pima 都排在圈号上方")
        assertEquals(0, layout.avoidance.dropped_count, "中间带自适应加高后一个 pima 都不丢")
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
        // 710 高：对照版（含六线谱节奏）每页 3 行，低音圈号版每页 2 行。
        val shortViewport = portraitViewport(width = 1032.0, height = 710.0)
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

        // 顺序装填：翻页只由「上一行的实际 pitch」决定。L-D14 的六线谱节奏撑高了下留白，
        // 实际 pitch = 前一 system 的 y_top 差（比固定 system_pitch 大）。高度 710：
        // A-1 放大六线谱弦距/文字后，对照版每页 2 行、低音圈号版每页 2 行；低音版
        // 每行更高，总页数更多。
        val normalPitch = normal.system(1).y_top - normal.system(0).y_top
        val lowPitch = low.system(1).y_top - low.system(0).y_top
        val available = 710.0 - 2.0 * rules.page_margin_px
        assertTrue(normalPitch > rules.system_pitch_px, "节奏字形必须撑高实际 pitch")
        assertEquals(2, (available / normalPitch).toInt(), "对照版 pitch 下每页 2 行")
        assertEquals(2, (available / lowPitch).toInt(), "低音圈号版 pitch 下每页 2 行")
        assertEquals(2, normal.pages.first().systems.size, "对照版首页 2 行")
        assertEquals(2, low.pages.first().systems.size, "自适应版首页 2 行")
        // A-1 放大 TAB 后，两版在本视口都正好填满整数页；高度差仍体现在逐行 pitch 上，
        // 页数只要求不减少（不能为了「多翻一页」去伪造分页）。
        assertTrue(low.pages.size >= normal.pages.size, "变高后页数不得减少")

        // 每页内的实际 y 必须按顺序装填，且行与行不重叠；行间距 = 上一行的实际 pitch。
        for ((layout, pitch) in listOf(normal to normalPitch, low to lowPitch)) {
            for (page in layout.pages) {
            var expectedTop = rules.page_margin_px + rules.system_padding_top_spaces * space
            for (system in page.systems) {
                assertEquals(expectedTop, system.y_top, 1e-9, "顺序装填的 y_top 不符")
                expectedTop += pitch
            }
            val last = page.systems.last()
            assertTrue(
                last.glyphs.maxOf { it.y + it.height } <= 710.0 - rules.page_margin_px + 1e-9,
                "页面最后一行的全部字形（含六线谱节奏）不许越过页面下边距",
            )
            }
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
        a.x < b.x + b.width - 1e-9 && b.x < a.x + a.width - 1e-9 &&
            a.y < b.y + b.height - 1e-9 && b.y < a.y + a.height - 1e-9

    private fun describe(glyph: Glyph): String =
        "${glyph.kind}(${glyph.text}) x=${glyph.x} y=${glyph.y} w=${glyph.width} h=${glyph.height}"
}
