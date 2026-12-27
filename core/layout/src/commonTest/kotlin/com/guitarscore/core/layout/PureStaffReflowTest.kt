package com.guitarscore.core.layout

import com.guitarscore.contract.Score
import com.guitarscore.contract.StemDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L-D4 纯五线谱重排：`AnnotationLevel.NONE` 只留五线谱，不占六线谱的间隙与弦线高度。
 *
 * 口径：
 * - 横向断行、system 数、`event_x` 不变（只重排竖向）；
 * - NONE 的 system 内容高 = 五线谱 4 space，`y_bottom - y_top` 不再含六线谱；
 * - 每页能装下的 system 更多、页数更少；
 * - 力度在纯谱下改排在五线谱下方；下符干/加线越出五线谱末线时仍按实测撑高
 *   system pitch（`y_top` 间距），不压下一行。
 */
class PureStaffReflowTest {

    private val rules = LayoutRules()

    private fun staffHeightPx(): Double = rules.staff_height_spaces * rules.space_px

    private fun allSystems(result: ScoreLayoutResult) =
        result.pages.flatMap { it.systems }

    @Test
    fun none_keeps_horizontal_breaks_but_packs_more_systems_per_page() {
        val score = simpleScore(80)
        val full = buildLayout(score, annotation = AnnotationLevel.FULL)
        val none = buildLayout(score, annotation = AnnotationLevel.NONE)

        assertEquals(full.system_count, none.system_count, "纯五线谱重排不改行数")
        assertTrue(full.system_count >= 2, "夹具必须跨多行才测得到分页")
        for (index in 0 until full.system_count) {
            val a = full.system(index)
            val b = none.system(index)
            assertEquals(a.measure_span, b.measure_span, "行 $index 小节范围")
            assertEquals(a.event_x, b.event_x, "行 $index 列坐标")
            assertEquals(staffHeightPx(), b.y_bottom - b.y_top, 1e-9, "行 $index 只有五线谱高")
            assertTrue(
                a.y_bottom - a.y_top > staffHeightPx() + rules.staff_to_tab_gap_spaces * rules.space_px,
                "FULL 行 $index 仍含六线谱高度",
            )
        }

        assertTrue(none.pages.size < full.pages.size, "纯谱页数应少于双谱表：${none.pages.size} vs ${full.pages.size}")
        val noneMaxPerPage = none.pages.maxOf { it.systems.size }
        val fullMaxPerPage = full.pages.maxOf { it.systems.size }
        assertTrue(noneMaxPerPage > fullMaxPerPage, "纯谱每页应装更多行：$noneMaxPerPage vs $fullMaxPerPage")
        // 每页的 system 必须按顺序连续（不重排、不丢行）。
        val pageSystems = none.pages.flatMap { page -> page.systems.map { it.system_index } }
        assertEquals((0 until none.system_count).toList(), pageSystems, "分页只改归属不改行序")
    }

    @Test
    fun none_dynamics_sit_below_the_staff_and_do_not_overlap_the_next_system() {
        val measures = (0 until 12).map { measureIndex ->
            val notes = (0 until 4).map { eventIndex ->
                val id = "m${measureIndex}e$eventIndex"
                event(
                    id, measureIndex,
                    onset = eventIndex * QUARTER,
                    duration = QUARTER,
                    midi = 64,
                    stringId = 2,
                    fret = eventIndex,
                    leftFinger = 1,
                    rightFinger = "p",
                ).let { if (measureIndex == 0 && eventIndex == 0) it.copy(dynamics = "f") else it }
            }
            monophonicMeasure(measureIndex, *notes.toTypedArray())
        }
        val score = scoreOf(measures)
        val full = buildLayout(score, annotation = AnnotationLevel.FULL)
        val none = buildLayout(score, annotation = AnnotationLevel.NONE)

        val fullDynamic = full.pages.flatMap { it.systems }.flatMap { it.glyphs }
            .first { it.kind == "dynamic" }
        val noneSystems = allSystems(none)
        val noneDynamic = noneSystems.flatMap { it.glyphs }.first { it.kind == "dynamic" }
        val fullSystem0 = full.system(0)
        val noneSystem0 = none.system(0)
        val staffBottom = noneSystem0.y_top + staffHeightPx()
        assertTrue(fullDynamic.y > fullSystem0.y_bottom, "FULL 力度应在六线谱下留白里")
        assertTrue(noneDynamic.y >= staffBottom, "NONE 力度应在五线谱末线之下")
        assertEquals(
            none.system(0).event_x.first(), noneDynamic.x + noneDynamic.width / 2.0, 1e-9,
            "力度水平中心仍是 event_x",
        )
        assertTrue(noneSystem0.glyphs.any { it.kind == "dynamic" }, "纯谱仍画力度")
        // 下一行的 y_top 必须在本行力度之下（下留白按实测撑高）。
        if (noneSystems.size > 1 && noneSystems[1].page_index == noneSystem0.page_index) {
            assertTrue(
                noneSystems[1].y_top >= noneDynamic.y + noneDynamic.height - 1e-9,
                "纯谱力度不得撞下一行：${noneDynamic.y + noneDynamic.height} > ${noneSystems[1].y_top}",
            )
        }
    }

    @Test
    fun none_downward_stems_grow_the_system_pitch() {
        // 低音下符干越出五线谱末线 3.5 space：NONE 的 pitch 必须超过默认
        // （内容 4 + 上留白 3 + 下留白 2 = 9 space），否则会压下一行。
        val measureCount = 30
        val eventsPerMeasure = 8
        val measures = (0 until measureCount).map { measureIndex ->
            val step = WHOLE_BAR / eventsPerMeasure
            val events = (0 until eventsPerMeasure).map { eventIndex ->
                event(
                    "m${measureIndex}e$eventIndex", measureIndex,
                    onset = eventIndex * step,
                    duration = step,
                    midi = 64,
                    stringId = 2,
                    fret = eventIndex % 5,
                    leftFinger = 1,
                    rightFinger = "i",
                ).copy(stem_direction = StemDirection.DOWN)
            }
            monophonicMeasure(measureIndex, *events.toTypedArray())
        }
        val none = buildLayout(scoreOf(measures), annotation = AnnotationLevel.NONE)
        val systems = allSystems(none)
        assertTrue(systems.size >= 2, "夹具必须跨多行")
        val space = rules.space_px
        var compared = 0
        for (index in 0 until systems.size - 1) {
            val current = systems[index]
            val next = systems[index + 1]
            if (next.page_index != current.page_index) continue
            val pitch = next.y_top - current.y_top
            val defaultPitch = (rules.staff_height_spaces +
                rules.system_padding_top_spaces + rules.system_padding_bottom_spaces) * space
            assertTrue(
                pitch > defaultPitch + 1e-9,
                "下符干越界后行距应大于默认 $defaultPitch px，实际 $pitch px",
            )
            compared++
        }
        assertTrue(compared > 0, "夹具至少应有一对同页相邻行")
        // 所有字形都在页内（下留白跟上，不越到页外）。
        val viewportHeight = portraitViewport().height_px
        val margin = rules.page_margin_px
        for (system in systems) {
            for (glyph in system.glyphs) {
                assertTrue(glyph.y >= margin - 1e-6, "字形顶 ${glyph.y} 超出上边距")
                assertTrue(
                    glyph.y + glyph.height <= viewportHeight - margin + 1e-6,
                    "字形底 ${glyph.y + glyph.height} 超出下边距",
                )
            }
        }
    }

    @Test
    fun none_still_draws_staff_notation_only() {
        val score = simpleScore(4)
        val none = buildLayout(score, annotation = AnnotationLevel.NONE)
        val kinds = none.pages.flatMap { it.systems }.flatMap { it.glyphs }.groupingBy { it.kind }.eachCount()
        assertTrue(kinds.keys.none { it in setOf("string_line", "fret_number", "left_finger", "right_finger", "position") })
        assertTrue((kinds["staff_line"] ?: 0) >= 5, "五条谱线仍在")
        assertTrue((kinds["notehead"] ?: 0) > 0, "符头仍在")
        assertTrue((kinds["barline"] ?: 0) > 0, "小节线仍在")
    }
}
