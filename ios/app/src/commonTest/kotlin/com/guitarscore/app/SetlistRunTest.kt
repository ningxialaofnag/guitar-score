package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SetlistRunTest {
    private val setlists = listOf(
        Setlist("setlist-1", "周六练习", listOf("a", "b", "c")),
        Setlist("setlist-2", "开场", listOf("b")),
    )
    private val titles = mapOf("a" to "第一首", "b" to "第二首", "c" to "第三首")

    @Test
    fun middle_score_sees_both_neighbours_and_its_position() {
        val run = assertNotNull(readerSetlistRun(setlists, "setlist-1", "b", titles))
        assertEquals("setlist-1", run.setlistId)
        assertEquals("周六练习", run.name)
        assertEquals(2, run.position)
        assertEquals(3, run.total)
        assertEquals("a", run.previousId)
        assertEquals("第一首", run.previousTitle)
        assertEquals("c", run.nextId)
        assertEquals("第三首", run.nextTitle)
        assertEquals("周六练习 · 2 / 3", run.contextLabel)
    }

    @Test
    fun first_and_last_have_only_the_side_that_exists() {
        val first = assertNotNull(readerSetlistRun(setlists, "setlist-1", "a", titles))
        assertNull(first.previousId)
        assertNull(first.previousTitle)
        assertEquals("b", first.nextId)
        assertEquals(1, first.position)

        val last = assertNotNull(readerSetlistRun(setlists, "setlist-1", "c", titles))
        assertEquals("b", last.previousId)
        assertNull(last.nextId)
        assertNull(last.nextTitle)
        assertEquals(3, last.position)
    }

    @Test
    fun single_item_setlist_has_no_neighbours() {
        val only = assertNotNull(readerSetlistRun(setlists, "setlist-2", "b", titles))
        assertEquals(1, only.position)
        assertEquals(1, only.total)
        assertNull(only.previousId)
        assertNull(only.nextId)
    }

    @Test
    fun missing_active_setlist_or_non_member_is_plain_reading() {
        assertNull(readerSetlistRun(setlists, null, "a", titles))
        assertNull(readerSetlistRun(setlists, "missing", "a", titles))
        assertNull(readerSetlistRun(setlists, "setlist-1", "not-there", titles))
        // 已从单里删掉的曲没有走曲顺序，不应接上邻居。
        assertNull(readerSetlistRun(setlists, "setlist-2", "a", titles))
    }

    @Test
    fun removed_members_and_duplicate_ids_do_not_shift_the_reading_order() {
        val withGaps = listOf(Setlist("setlist-1", "周六练习", listOf("a", "gone", "b", "b", "c")))
        val run = assertNotNull(readerSetlistRun(withGaps, "setlist-1", "c", titles))
        assertEquals(3, run.position)
        assertEquals(3, run.total)
        assertEquals("b", run.previousId)
        assertNull(run.nextId)
    }

    @Test
    fun titles_are_the_display_titles_provided_by_the_caller() {
        val renamed = titles + ("b" to "用户改过的第二首")
        val run = assertNotNull(readerSetlistRun(setlists, "setlist-1", "a", renamed))
        assertEquals("用户改过的第二首", run.nextTitle)
    }

    @Test
    fun original_member_keys_participate_in_the_same_continuous_order() {
        val originalKey = setlistOriginalMemberId("pdf-1")
        val mixed = listOf(
            Setlist("setlist-1", "纸谱与谱", listOf("a", originalKey, "c")),
        )
        val mixedTitles = titles + (originalKey to "原谱一")

        val middle = assertNotNull(readerSetlistRun(mixed, "setlist-1", originalKey, mixedTitles))
        assertEquals(2, middle.position)
        assertEquals(3, middle.total)
        assertEquals("a", middle.previousId)
        assertEquals("第一首", middle.previousTitle)
        assertEquals("c", middle.nextId)
        assertEquals("第三首", middle.nextTitle)

        val afterOriginal = assertNotNull(readerSetlistRun(mixed, "setlist-1", "c", mixedTitles))
        assertEquals(originalKey, afterOriginal.previousId)
        assertEquals("原谱一", afterOriginal.previousTitle)
        assertNull(afterOriginal.nextId)

        val beforeOriginal = assertNotNull(readerSetlistRun(mixed, "setlist-1", "a", mixedTitles))
        assertEquals(originalKey, beforeOriginal.nextId)
        assertEquals("原谱一", beforeOriginal.nextTitle)
    }

    @Test
    fun boundary_turn_goals_keep_page_turns_before_score_turns() {
        assertEquals(ReaderRunStep.PAGE, readerRunStep(ReaderRunDirection.NEXT, 0, 3, true, true))
        assertEquals(ReaderRunStep.PAGE, readerRunStep(ReaderRunDirection.PREVIOUS, 2, 3, true, true))
        assertEquals(ReaderRunStep.NEXT_SCORE, readerRunStep(ReaderRunDirection.NEXT, 2, 3, true, true))
        assertEquals(ReaderRunStep.PREVIOUS_SCORE, readerRunStep(ReaderRunDirection.PREVIOUS, 0, 3, true, true))
        assertEquals(ReaderRunStep.NONE, readerRunStep(ReaderRunDirection.NEXT, 2, 3, true, false))
        assertEquals(ReaderRunStep.NONE, readerRunStep(ReaderRunDirection.PREVIOUS, 0, 3, false, true))
        assertEquals(ReaderRunStep.NONE, readerRunStep(ReaderRunDirection.NEXT, 0, 0, true, true))
    }

    @Test
    fun one_page_score_uses_both_boundaries_and_out_of_range_is_safe() {
        assertEquals(ReaderRunStep.NEXT_SCORE, readerRunStep(ReaderRunDirection.NEXT, 0, 1, false, true))
        assertEquals(ReaderRunStep.PREVIOUS_SCORE, readerRunStep(ReaderRunDirection.PREVIOUS, 0, 1, true, false))
        assertEquals(ReaderRunStep.NEXT_SCORE, readerRunStep(ReaderRunDirection.NEXT, 99, 1, false, true))
        assertEquals(ReaderRunStep.PAGE, readerRunStep(ReaderRunDirection.NEXT, -4, 2, false, true))
    }

    @Test
    fun landing_pages_are_first_or_last_with_empty_safety() {
        assertEquals(0, readerRunLandingPage(ReaderRunLanding.FIRST, 4))
        assertEquals(3, readerRunLandingPage(ReaderRunLanding.LAST, 4))
        assertEquals(0, readerRunLandingPage(ReaderRunLanding.FIRST, 0))
        assertEquals(0, readerRunLandingPage(ReaderRunLanding.LAST, 0))
    }
}
