package com.guitarscore.app

import com.guitarscore.app.omr.MAX_SCAN_PHOTO_PAGES
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScanPageOrderTest {

    private fun photo(id: Int) = ByteArray(4) { id.toByte() }

    @Test
    fun moveToLaterPageChangesOnlyThatOnePosition() {
        val p1 = photo(1)
        val p2 = photo(2)
        val p3 = photo(3)
        val pages = listOf(p1, p2, p3)

        val moved = moveScanPage(pages, fromIndex = 0, toIndex = 1)

        assertEquals(3, moved.size)
        assertSame(p2, moved[0])
        assertSame(p1, moved[1])
        assertSame(p3, moved[2])
    }

    @Test
    fun moveBackwardCarriesTheWholePhotoToTheEarlierPosition() {
        val pages = listOf(photo(1), photo(2), photo(3), photo(4))

        val moved = moveScanPage(pages, fromIndex = 3, toIndex = 1)

        assertContentEquals(listOf(1, 4, 2, 3), moved.map { it[0].toInt() })
    }

    @Test
    fun moveAtEdgesOrWithInvalidIndexLeavesTheSameListUntouched() {
        val pages = listOf(photo(1), photo(2), photo(3))

        assertSame(pages, moveScanPage(pages, fromIndex = 0, toIndex = 0))
        assertSame(pages, moveScanPage(pages, fromIndex = 0, toIndex = -1))
        assertSame(pages, moveScanPage(pages, fromIndex = 2, toIndex = 3))
        assertSame(pages, moveScanPage(pages, fromIndex = 8, toIndex = 0))
        val empty = emptyList<ByteArray>()
        assertSame(empty, moveScanPage(empty, fromIndex = 0, toIndex = 0))
    }

    @Test
    fun removeDropsOnlyTheChosenPhotoAndKeepsOrder() {
        val pages = listOf(photo(1), photo(2), photo(3))

        val remaining = removeScanPage(pages, index = 1)

        assertContentEquals(listOf(1, 3), remaining.map { it[0].toInt() })
    }

    @Test
    fun removingTheOnlyPhotoLeavesAnEmptyReview() {
        val one = listOf(photo(7))
        val two = listOf(photo(1), photo(2))

        val empty = removeScanPage(one, index = 0)
        assertTrue(empty.isEmpty(), "最后一张也能移除；确认页用空态承接")
        assertSame(two, removeScanPage(two, index = -1))
        assertSame(two, removeScanPage(two, index = 2))
    }

    @Test
    fun removingAllThenUndoRestoresTheLastPhoto() {
        var pages: List<ScanPageDraft> = listOf(draft(1), draft(2))
        pages = removeScanPage(pages, index = 0)
        val last = pages.single()
        pages = removeScanPage(pages, index = 0)
        assertTrue(pages.isEmpty())
        val restored = restoreScanPage(pages, RemovedScanPage(0, last))
        assertEquals(1, restored.size)
        assertSame(last, restored.single())
    }

    @Test
    fun addingPhotosAfterRemovingEverythingCanStartAFreshList() {
        val empty: List<ScanPageDraft> = emptyList()
        val added = draft(8, turns = 2)

        val outcome = appendScanPages(empty, listOf(added))

        assertEquals(1, outcome.addedCount)
        assertNull(outcome.error)
        assertSame(added, outcome.pages.single())
        assertEquals(19, remainingScanPageSlots(outcome.pages))
    }

    private fun draft(id: Int, turns: Int = 0) =
        ScanPageDraft(photo(id), turns)

    @Test
    fun rotateRightAdvancesQuarterTurnAndWrapsAfterAFullTurn() {
        val pages = listOf(draft(1), draft(2, turns = 3))

        val once = rotateScanPage(pages, index = 0, clockwiseSteps = 1)
        assertEquals(1, once[0].quarterTurns)
        assertEquals(3, once[1].quarterTurns, "只转选中的这一张")
        assertSame(pages[0].bytes, once[0].bytes, "转向不改字节")

        val wrapped = rotateScanPage(listOf(draft(1, turns = 3)), index = 0, clockwiseSteps = 1)
        assertEquals(0, wrapped.single().quarterTurns)
    }

    @Test
    fun rotateLeftUsesTheSameQuarterTurnStateSpace() {
        val pages = listOf(draft(1), draft(2, turns = 1))

        val turned = rotateScanPage(pages, index = 1, clockwiseSteps = -1)

        assertEquals(0, turned[1].quarterTurns)
        assertEquals(3, rotateScanPage(listOf(draft(1)), index = 0, clockwiseSteps = -1).single().quarterTurns)
        assertEquals(1, rotateScanPage(listOf(draft(1)), index = 0, clockwiseSteps = 5).single().quarterTurns)
    }

    @Test
    fun rotateInvalidIndexOrNetZeroTurnsIsTheSameUntouchedList() {
        val pages = listOf(draft(1), draft(2, turns = 2))

        assertSame(pages, rotateScanPage(pages, index = -1, clockwiseSteps = 1))
        assertSame(pages, rotateScanPage(pages, index = 2, clockwiseSteps = 1))
        assertSame(pages, rotateScanPage(pages, index = 0, clockwiseSteps = 0))
        assertSame(pages, rotateScanPage(pages, index = 0, clockwiseSteps = 4))
    }

    @Test
    fun rotationLabelTellsWhichWayThePageWasTurned() {
        assertNull(scanPageRotationLabel(0))
        assertEquals("已右转 90°", scanPageRotationLabel(1))
        assertEquals("已转 180°", scanPageRotationLabel(2))
        assertEquals("已左转 90°", scanPageRotationLabel(3))
        assertNull(scanPageRotationLabel(4))
    }

    @Test
    fun undoRemovePutsTheSamePageBackAtItsOriginalPosition() {
        val p1 = draft(1)
        val p2 = draft(2, turns = 1)
        val p3 = draft(3)
        val original = listOf(p1, p2, p3)
        val removed = RemovedScanPage(1, p2)
        val after = removeScanPage(original, 1)

        val restored = restoreScanPage(after, removed)

        assertEquals(3, restored.size)
        assertSame(p1, restored[0])
        assertSame(p2, restored[1], "恢复的是被移除的同一张，转向保留")
        assertSame(p3, restored[2])
        assertEquals(1, restored[1].quarterTurns)
    }

    @Test
    fun undoRemoveClampsThePositionIfTheListChangedShape() {
        val removed = RemovedScanPage(5, draft(9, turns = 3))
        val current = listOf(draft(1), draft(2))

        val restored = restoreScanPage(current, removed)

        assertEquals(3, restored.size)
        assertSame(removed.page, restored.last())
        assertSame(removed.page, restoreScanPage(emptyList(), removed).single())
    }

    @Test
    fun rotationListMustMatchThePhotosBeforeArchiving() {
        val photos = listOf(photo(1), photo(2))

        assertNull(scannedOriginalFromPhotos(photos, listOf(0)))
        assertNull(scannedOriginalFromPhotos(emptyList(), emptyList()))
        assertNull(scannedOriginalFromPhotos(listOf(photo(1), ByteArray(0)), listOf(0, 1)))
    }

    @Test
    fun appendedPagesGoToTheEndAndKeepExistingOrderAndRotation() {
        val p1 = draft(1, turns = 1)
        val p2 = draft(2, turns = 2)
        val p3 = draft(3, turns = 3)

        val outcome = appendScanPages(listOf(p1, p2), listOf(p3))

        assertEquals(1, outcome.addedCount)
        assertNull(outcome.error)
        assertEquals(3, outcome.pages.size)
        assertSame(p1, outcome.pages[0], "已有第一页不换对象")
        assertSame(p2, outcome.pages[1], "已有第二页不换对象")
        assertSame(p3, outcome.pages[2], "新页接在最后")
        assertEquals(1, outcome.pages[0].quarterTurns, "原有转向不丢")
        assertEquals(3, outcome.pages[2].quarterTurns, "新页自己的转向也保留")
    }

    @Test
    fun appendingCanFillTheLastRemainingSlot() {
        val pages = List(MAX_SCAN_PHOTO_PAGES - 2) { draft(it + 1) }

        val outcome = appendScanPages(pages, listOf(draft(91), draft(92)))

        assertNull(outcome.error)
        assertEquals(2, outcome.addedCount)
        assertEquals(MAX_SCAN_PHOTO_PAGES, outcome.pages.size)
        assertEquals(0, remainingScanPageSlots(outcome.pages))
    }

    @Test
    fun appendingOverTheLimitIsRejectedWithoutTruncatingOrReplacingPages() {
        val pages = List(MAX_SCAN_PHOTO_PAGES - 1) { draft(it + 1) }

        val outcome = appendScanPages(pages, listOf(draft(200), draft(201)))

        assertEquals(0, outcome.addedCount)
        assertSame(pages, outcome.pages, "超选时整批拒绝，已有列表原样返回")
        assertEquals(1, remainingScanPageSlots(pages))
        assertEquals(
            "这次选了 2 张，当前还能再加 1 张。一份原谱最多 20 张，请减少选择后重试。",
            outcome.error,
        )
    }

    @Test
    fun appendingWithNoRoomOrNoPickedPhotosLeavesEverythingUntouched() {
        val full = List(MAX_SCAN_PHOTO_PAGES) { draft(it + 1) }
        val fullOutcome = appendScanPages(full, listOf(draft(99)))
        assertSame(full, fullOutcome.pages)
        assertEquals(0, fullOutcome.addedCount)
        assertEquals(0, remainingScanPageSlots(full))
        assertTrue(fullOutcome.error?.contains("还能再加 0 张") == true)

        val pages = listOf(draft(1), draft(2, turns = 1))
        val emptyOutcome = appendScanPages(pages, emptyList())
        assertSame(pages, emptyOutcome.pages)
        assertEquals(0, emptyOutcome.addedCount)
        assertNull(emptyOutcome.error)
    }
}
