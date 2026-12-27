package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OriginalPageEditingTest {

    @Test
    fun draftStartsWithEverySourcePageInOrderAndUnrotated() {
        assertEquals(
            listOf(
                OriginalPagePlacement(0),
                OriginalPagePlacement(1),
                OriginalPagePlacement(2),
            ),
            initialOriginalPagePlacements(3),
        )
        assertTrue(initialOriginalPagePlacements(0).isEmpty())
        assertTrue(initialOriginalPagePlacements(-2).isEmpty())
    }

    @Test
    fun reorderAndRotationStayOnTheSamePage() {
        val pages = initialOriginalPagePlacements(3)

        val moved = moveScanPage(pages, 2, 0)
        val turned = rotateOriginalPage(moved, 0, 1)

        assertEquals(listOf(2, 0, 1), turned.map { it.sourceIndex })
        assertEquals(listOf(1, 0, 0), turned.map { it.quarterTurns })
        assertEquals(0, rotateOriginalPage(turned, 0, 3).first().quarterTurns)
    }

    @Test
    fun invalidRotateReturnsTheSameList() {
        val pages = initialOriginalPagePlacements(2)
        assertTrue(pages === rotateOriginalPage(pages, -1, 1))
        assertTrue(pages === rotateOriginalPage(pages, 2, 1))
        assertTrue(pages === rotateOriginalPage(pages, 0, 4))
    }

    @Test
    fun undoRemovalRestoresBothSourceAndTurnAtItsOldPosition() {
        val pages = rotateOriginalPage(initialOriginalPagePlacements(3), 1, 2)
        val removed = RemovedOriginalPage(1, pages[1])
        val after = removeScanPage(pages, 1)

        val restored = restoreOriginalPage(after, removed)

        assertEquals(listOf(0, 1, 2), restored.map { it.sourceIndex })
        assertEquals(2, restored[1].quarterTurns)
        assertTrue(after.size == 2)
    }

    @Test
    fun saveRequiresANonEmptyUniqueInRangeSubset() {
        assertTrue(canSaveOriginalPageEdits(2, initialOriginalPagePlacements(2)))
        assertFalse(canSaveOriginalPageEdits(2, emptyList()))
        assertFalse(canSaveOriginalPageEdits(0, emptyList()))
        assertFalse(canSaveOriginalPageEdits(2, listOf(OriginalPagePlacement(0), OriginalPagePlacement(0))))
        assertFalse(canSaveOriginalPageEdits(2, listOf(OriginalPagePlacement(-1))))
        assertFalse(canSaveOriginalPageEdits(2, listOf(OriginalPagePlacement(2))))
        assertFalse(canSaveOriginalPageEdits(2, initialOriginalPagePlacements(3)))
    }

    @Test
    fun changeDetectionIgnoresNoOpAndInvalidDraft() {
        val pages = initialOriginalPagePlacements(3)

        assertFalse(originalPageEditsChanged(3, pages))
        assertFalse(
            originalPageEditsChanged(
                3,
                listOf(OriginalPagePlacement(0, 4), OriginalPagePlacement(1), OriginalPagePlacement(2)),
            ),
        )
        assertFalse(originalPageEditsChanged(3, emptyList()))
        assertFalse(originalPageEditsChanged(3, listOf(OriginalPagePlacement(0), OriginalPagePlacement(0))))

        assertTrue(originalPageEditsChanged(3, rotateOriginalPage(pages, 2, 1)))
        assertTrue(originalPageEditsChanged(3, moveScanPage(pages, 0, 1)))
        assertTrue(originalPageEditsChanged(3, pages.take(2)))
    }

    @Test
    fun savedPageFollowsItsContentAndRemovedPageFallsBackToNearest() {
        val pages = listOf(
            OriginalPagePlacement(2),
            OriginalPagePlacement(0),
            OriginalPagePlacement(4),
        )

        assertEquals(0, originalPageAfterEdit(5, pages, 2))
        assertEquals(1, originalPageAfterEdit(5, pages, 0))
        assertEquals(2, originalPageAfterEdit(5, pages, 4))
        assertEquals(1, originalPageAfterEdit(5, pages, 1), "旧第 2 页被移除，落到仍保留的旧第 1 页")
        assertEquals(0, originalPageAfterEdit(5, pages, 3), "两侧一样近时稳定落到页号较小的保留页")
        assertEquals(2, originalPageAfterEdit(5, pages, 99), "越界当前页按旧末页处理")
    }

    @Test
    fun bookmarksFollowTheirPagesAndRemovedBookmarkDisappears() {
        val oldId = "old0000000000001"
        val newId = "new0000000000001"
        val pages = listOf(
            OriginalPagePlacement(2),
            OriginalPagePlacement(0),
            OriginalPagePlacement(1, quarterTurns = 1),
        )
        val bookmarks = mapOf(
            originalReaderBookmarkKey(oldId) to setOf(0, 1, 2, 3),
            "keep-score" to setOf(1),
            originalReaderBookmarkKey("other") to setOf(4),
        )

        val next = originalBookmarksAfterPageEdit(bookmarks, oldId, newId, pages)

        assertEquals(setOf(0, 1, 2), next[originalReaderBookmarkKey(newId)])
        assertEquals(setOf(1), next["keep-score"])
        assertEquals(setOf(4), next[originalReaderBookmarkKey("other")])
        assertFalse(originalReaderBookmarkKey(oldId) in next)
        assertEquals(bookmarks, originalBookmarksAfterPageEdit(bookmarks, oldId, oldId, pages))
    }

    @Test
    fun scoreLinksMoveWithTheirPageAndRemovedPageLinksAreDropped() {
        val oldId = "aaa0000000000001"
        val newId = "bbb0000000000001"
        val pages = listOf(
            OriginalPagePlacement(2),
            OriginalPagePlacement(0),
        )
        val links = linkedMapOf(
            oldId to "score-page-zero",
            originalLinkKey(oldId, 1) to "score-removed",
            originalLinkKey(oldId, 2) to "score-page-two",
            originalLinkKey("other", 3) to "score-other",
        )

        val next = originalLinksAfterPageEdit(links, oldId, newId, pages)

        assertEquals("score-page-two", next[newId])
        assertEquals("score-page-zero", next[originalLinkKey(newId, 1)])
        assertEquals("score-other", next[originalLinkKey("other", 3)])
        assertNotEquals(links, next)
        assertEquals(3, next.size)
    }

    @Test
    fun scrollPositionSurvivesOnlyForUnrotatedRemainingPages() {
        val oldId = "old"
        val newId = "new"
        val pages = listOf(
            OriginalPagePlacement(2),
            OriginalPagePlacement(0, quarterTurns = 1),
        )
        val other = OriginalViewerScroll(5, 6)
        val scrolls = mapOf(
            oldId to mapOf(
                0 to OriginalViewerScroll(11, 12),
                1 to OriginalViewerScroll(21, 22),
                2 to OriginalViewerScroll(31, 32),
            ),
            "other" to mapOf(0 to other),
        )

        val next = originalScrollsAfterPageEdit(scrolls, oldId, newId, pages)

        assertEquals(mapOf(0 to OriginalViewerScroll(31, 32)), next[newId])
        assertEquals(mapOf(0 to other), next["other"])
        assertFalse(oldId in next)
    }

    @Test
    fun zoomCarriesToTheNewOriginalId() {
        val old = mapOf("old" to 2.5f, "other" to 1.25f)
        val next = originalZoomAfterPageEdit(old, "old", "new")
        assertEquals(mapOf("other" to 1.25f, "new" to 2.5f), next)
        assertEquals(old, originalZoomAfterPageEdit(old, "old", "old"))
        assertTrue(old === originalZoomAfterPageEdit(old, "old", "old"))
        assertEquals(old, originalZoomAfterPageEdit(old, "missing", "new"))
    }

    @Test
    fun setlistMemberMovesToTheSamePositionAndDoesNotDuplicate() {
        val setlists = listOf(
            Setlist("setlist-1", "练习", listOf("score-a", setlistOriginalMemberId("old"), "score-b")),
            Setlist("setlist-2", "无旧原谱", listOf("score-c")),
        )

        val next = setlistsAfterOriginalPageEdit(setlists, "old", "new")

        assertEquals(
            listOf("score-a", setlistOriginalMemberId("new"), "score-b"),
            next[0].scoreIds,
        )
        assertEquals(listOf("score-c"), next[1].scoreIds)
        assertTrue(setlists === setlistsAfterOriginalPageEdit(setlists, "old", "old"))
    }

    @Test
    fun recentOriginalKeyMovesWithTheNewIdAndKeepsOrder() {
        val keys = listOf(recentOriginalKey("old"), "score:one", recentOriginalKey("other"))

        val next = recentlyOpenedAfterOriginalPageEdit(keys, "old", "new")

        assertEquals(listOf(recentOriginalKey("new"), "score:one", recentOriginalKey("other")), next)
        assertEquals(keys, recentlyOpenedAfterOriginalPageEdit(keys, "missing", "new"))
        assertTrue(keys === recentlyOpenedAfterOriginalPageEdit(keys, "old", "old"))
    }

    @Test
    fun photoPageSlotsCountSourcePagesUpToTheSharedTwentyPageLimit() {
        assertEquals(17, remainingOriginalPhotoSlots(3))
        assertEquals(0, remainingOriginalPhotoSlots(20))
        assertEquals(0, remainingOriginalPhotoSlots(24))
    }

    @Test
    fun appendingPhotosKeepsTheDraftOrderAndTurnAndUsesFreshSources() {
        val pages = rotateOriginalPage(moveScanPage(initialOriginalPagePlacements(3), 2, 0), 0, 1)

        val outcome = appendOriginalPhotoPages(pages, sourcePageCount = 3, addedCount = 2)

        assertEquals(2, outcome.addedCount)
        assertEquals(null, outcome.error)
        assertEquals(listOf(2, 0, 1, 3, 4), outcome.pages.map { it.sourceIndex })
        assertEquals(listOf(1, 0, 0, 0, 0), outcome.pages.map { it.quarterTurns })
        assertEquals(pages, outcome.pages.take(3))
    }

    @Test
    fun appendingTooManyPhotosRejectsTheWholeBatchWithoutChangingTheDraft() {
        val pages = initialOriginalPagePlacements(19)

        val outcome = appendOriginalPhotoPages(pages, sourcePageCount = 19, addedCount = 2)

        assertTrue(pages === outcome.pages, "超选时原草稿对象与内容都不变")
        assertEquals(0, outcome.addedCount)
        assertTrue(outcome.error?.contains("当前还能再加 1 张") == true)
        assertTrue(appendOriginalPhotoPages(pages, 19, 0).pages === pages)
    }

    @Test
    fun addedSourcesMakeASavedOriginalDirtyAndAreValidAfterARemoval() {
        val oldPages = initialOriginalPagePlacements(3)
        val afterAdd = appendOriginalPhotoPages(oldPages, sourcePageCount = 3, addedCount = 2).pages
        assertTrue(originalPageEditsChanged(3, afterAdd, sourcePageCount = 5))
        assertTrue(canSaveOriginalPageEdits(5, afterAdd))
        assertFalse(canSaveOriginalPageEdits(3, afterAdd), "旧的 sourcePageCount 仍会拒绝越界来源")

        val afterRemove = removeScanPage(afterAdd, 1)
        assertTrue(originalPageEditsChanged(3, afterRemove, sourcePageCount = 5))
        assertTrue(canSaveOriginalPageEdits(5, afterRemove))
        assertEquals(listOf(0, 2, 3, 4), afterRemove.map { it.sourceIndex })
    }

    @Test
    fun bookmarksOnOriginalPagesStillFollowContentWhenNewPhotosAreAdded() {
        val oldId = "old-added-pages"
        val newId = "new-added-pages"
        val pages = appendOriginalPhotoPages(initialOriginalPagePlacements(3), 3, 2).pages
        val oldKey = originalReaderBookmarkKey(oldId)
        val bookmarks = mapOf(oldKey to setOf(0, 2), "mx-other" to setOf(1, 4))

        val next = originalBookmarksAfterPageEdit(bookmarks, oldId, newId, pages)

        assertEquals(setOf(0, 2), next[originalReaderBookmarkKey(newId)])
        assertEquals(setOf(1, 4), next["mx-other"], "其它指法谱的书签不动")
        assertNull(next[oldKey], "旧原谱键不能残留")
    }
}
