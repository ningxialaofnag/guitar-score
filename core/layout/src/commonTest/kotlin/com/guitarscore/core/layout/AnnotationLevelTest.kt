package com.guitarscore.core.layout

import com.guitarscore.contract.Glyph
import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 标注密度四档（路线 §7.2；ADR-044）。
 *
 * 一个 4 音小节：空弦、自然位置（把位 1 + ① → 1 品）、伸展（把位 1 + ④ → 5 品）、
 * 低音空弦。四档共用同一份排版骨架，只有字形集合变。
 */
class AnnotationLevelTest {

    private val score: Score = scoreOf(
        measures = listOf(
            monophonicMeasure(
                0,
                event("m0e0", 0, onset = 0, midi = 64, stringId = 2, fret = 0, rightFinger = "p"),
                event(
                    "m0e1", 0, onset = QUARTER, midi = 65, stringId = 2, fret = 1,
                    leftFinger = 1, rightFinger = "i",
                ),
                event(
                    "m0e2", 0, onset = 2 * QUARTER, midi = 68, stringId = 2, fret = 5,
                    leftFinger = 4, rightFinger = "m",
                ),
                event("m0e3", 0, onset = 3 * QUARTER, midi = 40, stringId = 6, fret = 0, rightFinger = "a"),
            ),
        ),
    )

    private val fingering = fingeringWithAssignments(
        score.score_revision,
        listOf(
            fingeringAssignment("m0e0", 0, 2, 0, null, "p", position = 0),
            fingeringAssignment("m0e1", 1, 2, 1, 1, "i", position = 1),
            fingeringAssignment("m0e2", 2, 2, 5, 4, "m", position = 1),
            fingeringAssignment("m0e3", 3, 6, 0, null, "a", position = 0),
        ),
    )

    private fun layout(level: AnnotationLevel): ScoreLayoutResult =
        buildLayout(score, fingering = fingering, annotation = level)

    private fun ScoreLayoutResult.allGlyphs(): List<Glyph> =
        pages.flatMap { page -> page.systems }.flatMap { system -> system.glyphs }

    private fun ScoreLayoutResult.ofKind(kind: String): List<Glyph> =
        allGlyphs().filter { it.kind == kind }

    @Test
    fun full_labels_every_fret_including_open_strings() {
        val layout = layout(AnnotationLevel.FULL)
        assertEquals(listOf("0", "1", "5", "0"), layout.ofKind("fret_number").map { it.text })
        assertEquals(listOf("1", "4"), layout.ofKind("left_finger").map { it.text })
        assertEquals(listOf("p", "i", "m", "a"), layout.ofKind("right_finger").map { it.text })
        assertEquals(6, layout.ofKind("string_line").size, "FULL 显示六根弦线")
        assertEquals(4, layout.ofKind("notehead").size)
        assertEquals(4, layout.ofKind("tab_stem").size, "FULL 的四分音符带 TAB 自身节奏")
        assertTrue(layout.ofKind("tab_flag").isEmpty(), "四分音符无符尾")
    }

    @Test
    fun performance_keeps_full_tab_but_hides_hand_markers() {
        val layout = layout(AnnotationLevel.PERFORMANCE)
        assertEquals(
            listOf("0", "1", "5", "0"),
            layout.ofKind("fret_number").map { it.text },
            "六线谱品位数字是照谱弹的基础，默认仍全标（含空弦 0）",
        )
        assertTrue(layout.ofKind("left_finger").isEmpty(), "正常看谱不显示左手圈号")
        assertEquals(
            listOf("p", "a"),
            layout.ofKind("right_finger").map { it.text },
            "只显示非常规组合：2 弦用 p、6 弦用 a",
        )
        assertEquals(6, layout.ofKind("string_line").size)
        assertEquals(4, layout.ofKind("tab_stem").size, "PERFORMANCE 仍保留 TAB 自身节奏")
    }

    @Test
    fun performance_hides_left_fingers_and_common_pima_everywhere() {
        // 常规组合：6 弦 p、3 弦 i、2 弦 m、1 弦 a；没有技术标记。
        // 用户要求正常看谱不要满屏 pima，这四处都不显示。
        val commonScore = scoreOf(
            measures = listOf(
                monophonicMeasure(
                    0,
                    event("m0e0", 0, onset = 0, midi = 40, stringId = 6, fret = 0, rightFinger = "p"),
                    event(
                        "m0e1", 0, onset = QUARTER, midi = 64, stringId = 3, fret = 0,
                        leftFinger = 1, rightFinger = "i",
                    ),
                    event(
                        "m0e2", 0, onset = 2 * QUARTER, midi = 65, stringId = 2, fret = 1,
                        leftFinger = 2, rightFinger = "m",
                    ),
                    event(
                        "m0e3", 0, onset = 3 * QUARTER, midi = 67, stringId = 1, fret = 3,
                        leftFinger = 3, rightFinger = "a",
                    ),
                ),
            ),
        )
        val commonFingering = fingeringWithAssignments(
            commonScore.score_revision,
            listOf(
                fingeringAssignment("m0e0", 0, 6, 0, null, "p", position = 0),
                fingeringAssignment("m0e1", 1, 3, 0, 1, "i", position = 1),
                fingeringAssignment("m0e2", 2, 2, 1, 2, "m", position = 1),
                fingeringAssignment("m0e3", 3, 1, 3, 3, "a", position = 1),
            ),
        )
        val performance = buildLayout(
            commonScore,
            fingering = commonFingering,
            annotation = AnnotationLevel.PERFORMANCE,
        )
        assertTrue(performance.ofKind("left_finger").isEmpty())
        assertTrue(performance.ofKind("right_finger").isEmpty())

        val full = buildLayout(
            commonScore,
            fingering = commonFingering,
            annotation = AnnotationLevel.FULL,
        )
        assertEquals(listOf("1", "2", "3"), full.ofKind("left_finger").map { it.text })
        assertEquals(listOf("p", "i", "m", "a"), full.ofKind("right_finger").map { it.text })
    }

    @Test
    fun minimal_keeps_the_tab_lines_but_drops_all_finger_markers() {
        val layout = layout(AnnotationLevel.MINIMAL)
        assertTrue(layout.ofKind("fret_number").isEmpty())
        assertTrue(layout.ofKind("left_finger").isEmpty())
        assertTrue(layout.ofKind("right_finger").isEmpty())
        assertEquals(6, layout.ofKind("string_line").size, "MINIMAL 仍保留弦线")
        assertEquals(4, layout.ofKind("notehead").size)
        assertEquals(4, layout.ofKind("tab_stem").size, "MINIMAL 仍保留 TAB 自身节奏")
    }

    @Test
    fun none_hides_the_tab_and_shortens_barlines_to_the_staff() {
        val layout = layout(AnnotationLevel.NONE)
        assertTrue(layout.ofKind("string_line").isEmpty(), "NONE 隐藏六线谱弦线")
        assertTrue(layout.ofKind("fret_number").isEmpty())
        assertTrue(layout.ofKind("left_finger").isEmpty())
        assertTrue(layout.ofKind("right_finger").isEmpty())
        assertTrue(layout.ofKind("tab_stem").isEmpty(), "NONE 隐藏 TAB 节奏")
        assertTrue(layout.ofKind("tab_flag").isEmpty())
        assertTrue(layout.ofKind("tab_beam").isEmpty())
        assertEquals(5, layout.ofKind("staff_line").size, "五线谱不动")
        assertEquals(4, layout.ofKind("notehead").size)
        val rules = LayoutRules()
        val staffHeight = rules.staff_height_spaces * rules.space_px
        val barlines = layout.ofKind("barline")
        assertTrue(barlines.isNotEmpty())
        for (barline in barlines) {
            assertEquals(staffHeight, barline.height, 1e-9, "NONE 小节线只画到五线谱末线")
        }
    }

    @Test
    fun full_performance_and_minimal_keep_page_geometry_and_none_only_changes_vertical_layout() {
        val full = layout(AnnotationLevel.FULL)
        // 仍画六线谱的三档：行高、分页、x 都与 FULL 逐位一致（L-D5 稳定性）。
        for (level in listOf(AnnotationLevel.PERFORMANCE, AnnotationLevel.MINIMAL)) {
            val other = layout(level)
            assertEquals(full.pages.size, other.pages.size, "$level 的页数")
            for (index in 0 until full.system_count) {
                val a = full.system(index)
                val b = other.system(index)
                assertEquals(a.measure_span, b.measure_span)
                assertEquals(a.linear_index_span, b.linear_index_span)
                assertEquals(a.y_top, b.y_top, "$level 行 $index y_top")
                assertEquals(a.y_bottom, b.y_bottom, "$level 行 $index y_bottom")
                assertEquals(a.event_x, b.event_x, "$level 行 $index event_x")
            }
        }
        // NONE 纯五线谱：不占六线谱的间隙与弦线高度（L-D4），横向断行与 event_x 不变。
        val none = layout(AnnotationLevel.NONE)
        assertEquals(full.event_count, none.event_count)
        assertEquals(full.system_count, none.system_count, "纯五线谱重排不改横向断行")
        val rules = LayoutRules()
        val staffHeight = rules.staff_height_spaces * rules.space_px
        for (index in 0 until full.system_count) {
            val a = full.system(index)
            val b = none.system(index)
            assertEquals(a.measure_span, b.measure_span)
            assertEquals(a.linear_index_span, b.linear_index_span)
            assertEquals(a.event_x, b.event_x, "NONE 行 $index event_x 不变")
            assertEquals(staffHeight, b.y_bottom - b.y_top, 1e-9, "NONE 行 $index 只有五线谱高")
        }
        assertEquals(full.eventX(0), none.eventX(0), "eventX 唯一入口不变")
        assertTrue(none.pages.size <= full.pages.size, "纯五线谱不增加页数")
    }

    @Test
    fun layout_id_distinguishes_every_level() {
        val ids = AnnotationLevel.entries.map { layout(it).layout_id }
        assertEquals(ids.size, ids.distinct().size, "标注层级必须进 layout_id 缓存键")
    }

    @Test
    fun default_engine_output_is_full() {
        val default = buildLayout(score, fingering = fingering)
        val full = layout(AnnotationLevel.FULL)
        assertEquals(full.allGlyphs(), default.allGlyphs(), "默认构造必须与显式 FULL 逐字形相同")
        assertEquals(full.layout_id, default.layout_id)
    }

    @Test
    fun performance_without_fingering_still_shows_all_fret_numbers() {
        // 空指法：没有 position，六线谱品位数字仍全部保留（含空弦 0）。
        val layout = buildLayout(score, annotation = AnnotationLevel.PERFORMANCE)
        assertEquals(listOf("0", "1", "5", "0"), layout.ofKind("fret_number").map { it.text })
    }

    @Test
    fun performance_is_not_full_and_none_is_not_performance() {
        val full = layout(AnnotationLevel.FULL)
        val performance = layout(AnnotationLevel.PERFORMANCE)
        val none = layout(AnnotationLevel.NONE)
        assertNotEquals(full.allGlyphs().size, performance.allGlyphs().size)
        assertNotEquals(performance.allGlyphs(), none.allGlyphs())
    }

    @Test
    fun tab_only_hides_the_staff_and_reflows_to_tab_height() {
        val layout = layout(AnnotationLevel.TAB_ONLY)
        assertTrue(layout.ofKind("staff_line").isEmpty(), "仅六线谱不画五线谱线")
        assertTrue(layout.ofKind("clef").isEmpty(), "仅六线谱不画谱号")
        assertTrue(layout.ofKind("notehead").isEmpty(), "仅六线谱不画五线谱符头")
        assertTrue(layout.ofKind("stem").isEmpty(), "仅六线谱不画五线谱符干")
        assertTrue(layout.ofKind("beam").isEmpty(), "仅六线谱不画五线谱符杠")
        assertTrue(layout.ofKind("key_signature").isEmpty(), "仅六线谱不画调号")
        assertTrue(layout.ofKind("time_signature").isEmpty(), "仅六线谱不画拍号")
        assertTrue(layout.ofKind("tie").isEmpty(), "仅六线谱不画五线谱弧")

        assertEquals(6, layout.ofKind("string_line").size, "六根弦线保留")
        assertEquals(listOf("0", "1", "5", "0"), layout.ofKind("fret_number").map { it.text })
        assertEquals(4, layout.ofKind("tab_stem").size, "TAB 自身节奏保留")
        assertEquals(6, layout.ofKind("string_name").size / layout.system_count.coerceAtLeast(1), "每行六根弦名")
        assertTrue(layout.ofKind("measure_number").isNotEmpty(), "小节号保留")

        val rules = LayoutRules()
        val tabHeight = rules.tab_height_spaces * rules.space_px
        for (index in 0 until layout.system_count) {
            val system = layout.system(index)
            assertEquals(tabHeight, system.y_bottom - system.y_top, 1e-9, "第 $index 行只占六线谱高度")
            val barlines = system.glyphs.filter { it.kind == "barline" }
            assertTrue(barlines.isNotEmpty())
            for (barline in barlines) {
                assertEquals(tabHeight, barline.height, 1e-9, "小节线从六线谱首线画到末线")
            }
        }
    }

    @Test
    fun tab_only_keeps_horizontal_positions_and_system_breaks() {
        val full = layout(AnnotationLevel.FULL)
        val tabOnly = layout(AnnotationLevel.TAB_ONLY)
        assertEquals(full.event_count, tabOnly.event_count)
        assertEquals(full.system_count, tabOnly.system_count, "仅六线谱不改横向断行")
        for (index in 0 until full.system_count) {
            assertEquals(full.system(index).measure_span, tabOnly.system(index).measure_span)
            assertEquals(full.system(index).linear_index_span, tabOnly.system(index).linear_index_span)
            assertEquals(full.system(index).event_x, tabOnly.system(index).event_x)
        }
        assertEquals(full.eventX(0), tabOnly.eventX(0), "eventX 唯一入口不变")
    }
}
