package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationAnchor
import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationEditing
import com.guitarscore.app.annotation.AnnotationOffset
import com.guitarscore.app.annotation.AnnotationStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 看谱双页（T-0303 补）翻页规则：成对页号、最后一屏留白、翻屏边界、自动翻页对齐。
 * 纯函数，不依赖界面与设备。
 */
class ReaderSpreadTest {

    @Test
    fun pair_start_rounds_down_to_even_page() {
        assertEquals(0, ReaderSpread.pairStart(0))
        assertEquals(0, ReaderSpread.pairStart(1))
        assertEquals(2, ReaderSpread.pairStart(2))
        assertEquals(2, ReaderSpread.pairStart(3))
        assertEquals(0, ReaderSpread.pairStart(-3))
    }

    @Test
    fun spread_shows_pairs_and_last_odd_page_alone() {
        assertEquals(listOf(0, 1), ReaderSpread.visiblePages(0, 5, spread = true))
        assertEquals(listOf(0, 1), ReaderSpread.visiblePages(1, 5, spread = true))
        assertEquals(listOf(2, 3), ReaderSpread.visiblePages(2, 5, spread = true))
        assertEquals(listOf(4), ReaderSpread.visiblePages(4, 5, spread = true))
        assertEquals(listOf(4), ReaderSpread.visiblePages(4, 5, spread = false))
    }

    @Test
    fun single_page_ignores_pairs_and_clamps_out_of_range() {
        assertEquals(listOf(3), ReaderSpread.visiblePages(3, 5, spread = false))
        assertEquals(listOf(4), ReaderSpread.visiblePages(9, 5, spread = false))
        assertEquals(listOf(0), ReaderSpread.visiblePages(-1, 5, spread = false))
        assertEquals(emptyList(), ReaderSpread.visiblePages(0, 0, spread = true))
    }

    @Test
    fun spread_turns_by_two_pages_and_stops_at_last_spread() {
        assertEquals(2, ReaderSpread.nextStart(0, 5, spread = true))
        assertEquals(4, ReaderSpread.nextStart(2, 5, spread = true))
        assertNull(ReaderSpread.nextStart(4, 5, spread = true))
        assertEquals(2, ReaderSpread.previousStart(4, 5, spread = true))
        assertEquals(0, ReaderSpread.previousStart(2, 5, spread = true))
        assertNull(ReaderSpread.previousStart(0, 5, spread = true))
    }

    @Test
    fun single_page_landscape_does_not_waste_half_screen() {
        assertEquals(false, ReaderSpread.wantsSpread(isLandscape = true, pageCount = 1, override = null))
        assertEquals(true, ReaderSpread.wantsSpread(isLandscape = true, pageCount = 2, override = null))
        assertEquals(false, ReaderSpread.wantsSpread(isLandscape = false, pageCount = 5, override = null))
        // 用户显式打开时，即使只有一页也服从。
        assertEquals(true, ReaderSpread.wantsSpread(isLandscape = true, pageCount = 1, override = true))
        assertEquals(false, ReaderSpread.wantsSpread(isLandscape = true, pageCount = 5, override = false))
    }

    @Test
    fun single_page_turns_by_one_page() {
        assertEquals(1, ReaderSpread.nextStart(0, 3, spread = false))
        assertEquals(2, ReaderSpread.nextStart(1, 3, spread = false))
        assertNull(ReaderSpread.nextStart(2, 3, spread = false))
        assertEquals(1, ReaderSpread.previousStart(2, 3, spread = false))
        assertNull(ReaderSpread.previousStart(0, 3, spread = false))
        assertNull(ReaderSpread.nextStart(0, 0, spread = false))
    }

    @Test
    fun cursor_on_right_page_keeps_current_spread() {
        // 光标在第 1 页（0 起页号 1）= 第 1 对开的右页：不换屏，仍停在 0。
        assertEquals(0, ReaderSpread.alignToVisible(1, 5, spread = true))
        assertEquals(2, ReaderSpread.alignToVisible(3, 5, spread = true))
        assertEquals(4, ReaderSpread.alignToVisible(4, 5, spread = true))
        // 单页不对齐。
        assertEquals(1, ReaderSpread.alignToVisible(1, 5, spread = false))
    }

    @Test
    fun page_label_shows_range_for_spread() {
        assertEquals("第 1–2 / 5 页", ReaderSpread.pageLabel(0, 5, spread = true))
        assertEquals("第 3–4 / 5 页", ReaderSpread.pageLabel(2, 5, spread = true))
        assertEquals("第 5 / 5 页", ReaderSpread.pageLabel(4, 5, spread = true))
        assertEquals("第 3 / 5 页", ReaderSpread.pageLabel(2, 5, spread = false))
        assertEquals("第 0 / 0 页", ReaderSpread.pageLabel(0, 0, spread = true))
    }

    @Test
    fun launch_arguments_parse_spread_flags() {
        assertEquals(true, LaunchArguments.parseSpread(listOf("--spread")))
        assertEquals(false, LaunchArguments.parseSpread(listOf("--single-page")))
        assertNull(LaunchArguments.parseSpread(listOf("--open", "x")))
        // 两个都给时 --spread 优先（显式双页不被单页参数覆盖）。
        assertEquals(true, LaunchArguments.parseSpread(listOf("--single-page", "--spread")))
    }

    @Test
    fun launch_arguments_parse_page_flag() {
        assertEquals(2, LaunchArguments.parsePage(listOf("--page", "2")))
        assertEquals(0, LaunchArguments.parsePage(listOf("--page", "-1")))
        assertEquals(0, LaunchArguments.parsePage(listOf("--page", "abc")))
        assertEquals(0, LaunchArguments.parsePage(listOf("--open", "x")))
    }

    @Test
    fun spread_annotation_undo_removes_latest_stroke_across_visible_pages() {
        var doc = AnnotationDocument("score")
        doc = AnnotationEditing.addStroke(doc, stroke(1, 0))
        doc = AnnotationEditing.addStroke(doc, stroke(2, 1))
        doc = AnnotationEditing.addStroke(doc, stroke(3, 2))
        // 可见页 0、1：撤掉最近的一笔（在右页 1），页 2 的不受影响。
        val undone = AnnotationEditing.undoOnPages(doc, listOf(0, 1))
        assertEquals(listOf(1L, 3L), undone.strokes.map { it.id })
        // 再撤：剩下的两笔里最近的是页 0 的那笔。
        assertEquals(listOf(3L), AnnotationEditing.undoOnPages(undone, listOf(0, 1)).strokes.map { it.id })
        // 清除可见两页：只留下页 2 的那笔。
        assertEquals(listOf(3L), AnnotationEditing.clearPages(undone, listOf(0, 1)).strokes.map { it.id })
        // 空集合原样返回。
        assertEquals(doc, AnnotationEditing.undoOnPages(doc, emptyList()))
        assertEquals(doc, AnnotationEditing.clearPages(doc, emptyList()))
        assertTrue(undone.strokes.size == 2)
    }

    private fun stroke(id: Long, pageIndex: Int): AnnotationStroke = AnnotationStroke(
        id = id,
        anchor = AnnotationAnchor(pageIndex, pageIndex, "s${pageIndex}-g$id", "notehead", id.toInt()),
        points = listOf(AnnotationOffset(0.0, 0.0), AnnotationOffset(1.0, 1.0)),
    )
}
