package com.guitarscore.core.layout

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Event
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * L-D2：横向最小宽度模型（路线 §4.2–4.3）。
 *
 * 断言分两层：
 * 1. [MinWidthModel] 对单个列算出的 width5 / widthT / MIN_EVENT_WIDTH；
 * 2. [SpacingModel] 的相邻间距取 `max(时间弹性间距, (w_i+w_{i+1})/2)`。
 *
 * 默认 2.0 space 的时间间距大于当前字形宽度，所以这些用例刻意把
 * minimum_note_spacing_spaces 调小、把弹性系数设为 0，让宽度下限单独可见。
 */
class MinWidthTest {

    private val narrowRules = LayoutRules(
        minimum_note_spacing_spaces = 0.5,
        quarter_note_extra_spacing_spaces = 0.0,
        minimum_event_width_spaces = 0.1,
    )

    private fun columnOf(vararg events: Event, onset: Long = 0L): LayoutColumn {
        val layoutEvents = events.mapIndexed { index, event ->
            LayoutEvent(source = event, linear_indices = listOf(index), fingering = null)
        }
        return LayoutColumn(
            events = layoutEvents,
            is_measure_start = true,
            absolute_onset_tick = onset,
        )
    }

    private fun widthSpaces(event: Event, rules: LayoutRules = narrowRules): Double =
        MinWidthModel(rules).minWidthSpaces(columnOf(event))

    @Test
    fun two_digit_fret_is_wider_than_one_digit() {
        // 五线谱符头宽 1.18 大于一位品位 0.62，所以 9 品的宽度由符头决定。
        assertEquals(
            1.18,
            widthSpaces(event("n9", 0, stringId = 2, fret = 9)),
            1e-9,
            "一位品位 1.18（符头）",
        )
        // 12 品是两位数：2 × 0.62 = 1.24，超过符头宽，widthT 接管。
        assertEquals(
            1.24,
            widthSpaces(event("n12", 0, stringId = 2, fret = 12)),
            1e-9,
            "两位数品位（10–19）必须按两位算宽",
        )
    }

    @Test
    fun width_t_is_max_of_vertically_stacked_tab_markers() {
        // 路线字面写 widthT = 品位数字宽 + 圈号宽 + pima 宽；但 L-D8 三区里三者共用
        // 同一个 event_x、横向完全重叠，几何包络是 max（ADR-047）。
        val event = event(
            "n",
            0,
            stringId = 2,
            fret = 12,
            leftFinger = 1,
            rightFinger = "p",
        )
        // max(品位 1.24, 圈号字高 1.30, pima 1.30 × 0.8 = 1.04) = 1.30。
        assertEquals(1.30, widthSpaces(event), 1e-9)
    }

    @Test
    fun chord_column_takes_the_widest_event_not_the_sum() {
        val chord = columnOf(
            event("n1", 0, stringId = 1, fret = 12, leftFinger = 1, rightFinger = "p"),
            event("n2", 0, stringId = 2, fret = 7, leftFinger = 2, rightFinger = "i"),
        )
        assertEquals(1.30, MinWidthModel(narrowRules).minWidthSpaces(chord), 1e-9)
    }

    @Test
    fun accidental_reserves_left_width_even_before_the_glyph_exists() {
        // 临时记号字形属 L-D6，尚未发射；L-D2 按契约 accidental_display 预留宽度，
        // 否则将来加字形还得再改一次 event_x。
        val sharp = event("n", 0, midi = 66).copy(accidental_display = AccidentalDisplay.SHARP)
        assertEquals(2.18, widthSpaces(sharp), 1e-9, "1.18（符头）+ 1.0（临时记号）")
        val plain = event("p", 0, midi = 64)
        assertEquals(1.18, widthSpaces(plain), 1e-9)
    }

    @Test
    fun ledger_line_width_participates_in_width5() {
        // E6 在五线谱上方需要 3 条加线；加线宽 1.7 space 比符头 1.18 宽。
        val high = event("high", 0, midi = 88)
        assertEquals("E6", high.pitch_name)
        assertEquals(1.7, widthSpaces(high), 1e-9)
        // A3 在谱表下方需要 2 条加线，同样受加线宽约束。
        assertEquals(1.7, widthSpaces(event("low", 0, midi = 57)), 1e-9)
        // 谱表内的 E4 没有加线，仍是符头宽。
        assertEquals(1.18, widthSpaces(event("mid", 0, midi = 64)), 1e-9)
    }

    @Test
    fun minimum_event_width_is_the_floor() {
        val rules = narrowRules.copy(minimum_event_width_spaces = 1.5)
        assertEquals(
            1.5,
            widthSpaces(event("plain", 0), rules),
            1e-9,
            "符头 1.18 小于下限 1.5 时事件宽度取 1.5",
        )
        // 有效宽度可以大于下限：两位数品位 + 圈号 = 1.30 < 1.5，但临时记号 2.18 > 1.5。
        assertEquals(
            2.18,
            widthSpaces(
                event("sharp", 0).copy(accidental_display = AccidentalDisplay.FLAT),
                rules,
            ),
            1e-9,
        )
    }

    @Test
    fun adjacent_columns_use_half_width_sum_as_gap_floor() {
        val a = columnOf(event("a", 0, stringId = 2, fret = 12), onset = 0L)
        val b = columnOf(event("b", 0, stringId = 2, fret = 12), onset = 480L)
        val spacing = SpacingModel(narrowRules, TPQ)
        val gaps = spacing.gaps(listOf(a, b))
        val space = narrowRules.space_px

        // 时间弹性间距 = 0.5 space，宽度下限 = (1.24 + 1.24) / 2 = 1.24 space。
        assertEquals(1.24 * space, gaps[0], 1e-9, "两位数品位相邻时宽度下限必须接管")
        assertEquals(0.5 * space, gaps[1], 1e-9, "最后一项仍是最小间距占位，不是宽度下限")
    }

    @Test
    fun default_spacing_still_dominates_narrow_glyphs() {
        val rules = LayoutRules(quarter_note_extra_spacing_spaces = 0.0)
        val a = columnOf(event("a", 0, stringId = 2, fret = 12, leftFinger = 1, rightFinger = "p"))
        val b = columnOf(event("b", 0, stringId = 2, fret = 12, leftFinger = 1, rightFinger = "p"), onset = 480L)
        val gaps = SpacingModel(rules, TPQ).gaps(listOf(a, b))
        // 默认最小间距 2.0 space > (1.30 + 1.30) / 2，默认谱面几何不变。
        assertEquals(2.0 * rules.space_px, gaps[0], 1e-9)
    }

    @Test
    fun accidental_columns_widen_gap_beyond_default_minimum() {
        // 弹性系数置 0，让默认最小间距 2.0 与宽度下限 2.18 直接比较。
        val rules = LayoutRules(quarter_note_extra_spacing_spaces = 0.0)
        val a = columnOf(
            event("a", 0).copy(accidental_display = AccidentalDisplay.SHARP),
            onset = 0L,
        )
        val b = columnOf(
            event("b", 0).copy(accidental_display = AccidentalDisplay.SHARP),
            onset = 480L,
        )
        val gaps = SpacingModel(rules, TPQ).gaps(listOf(a, b))
        assertEquals(2.18 * rules.space_px, gaps[0], 1e-9)
    }

    @Test
    fun width_model_ignores_annotation_level_and_keeps_event_x() {
        // 用窄间距让宽度下限真正影响 x；四档标注的 event_x 仍必须逐位相同（ADR-044）。
        val rules = LayoutRules(
            minimum_note_spacing_spaces = 1.0,
            quarter_note_extra_spacing_spaces = 0.0,
        )
        val measures = (0 until 4).map { measureIndex ->
            val events = (0 until 4).map { eventIndex ->
                val index = measureIndex * 4 + eventIndex
                event(
                    noteId = "m${measureIndex}e$eventIndex",
                    measureIndex = measureIndex,
                    onset = eventIndex * QUARTER,
                    stringId = 2,
                    fret = 10 + index % 10,
                    leftFinger = index % 4 + 1,
                    rightFinger = "p",
                )
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        val score = scoreOf(measures)
        val full = buildLayout(score, rules = rules, annotation = AnnotationLevel.FULL)
        val performance = buildLayout(score, rules = rules, annotation = AnnotationLevel.PERFORMANCE)
        val minimal = buildLayout(score, rules = rules, annotation = AnnotationLevel.MINIMAL)
        val none = buildLayout(score, rules = rules, annotation = AnnotationLevel.NONE)

        assertEquals(full.system_count, performance.system_count)
        for (index in 0 until full.system_count) {
            val reference = full.system(index).event_x
            for (other in listOf(performance, minimal, none)) {
                assertEquals(reference, other.system(index).event_x, "标注层级不能改变 event_x")
            }
        }
    }

    @Test
    fun invalid_width_rules_are_rejected() {
        assertFailsWith<IllegalArgumentException> { LayoutRules(minimum_event_width_spaces = 0.0) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(accidental_width_spaces = -0.1) }
        assertFailsWith<IllegalArgumentException> { LayoutRules(pima_width_font_heights = 0.0) }
    }
}
