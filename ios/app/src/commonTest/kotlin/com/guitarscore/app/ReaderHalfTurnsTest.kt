package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderHalfTurnsTest {
    @Test
    fun nextShowsEachPageInTwoStepsAndStopsAtTheLastPage() {
        val first = assertNotNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 0, 3, false))
        assertEquals(ReaderHalfTurnPosition(pageIndex = 0, showingTurn = true), first)
        val second = assertNotNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 0, 3, true))
        assertEquals(ReaderHalfTurnPosition(pageIndex = 1, showingTurn = false), second)
        val third = assertNotNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 1, 3, false))
        assertEquals(ReaderHalfTurnPosition(pageIndex = 1, showingTurn = true), third)
        val fourth = assertNotNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 1, 3, true))
        assertEquals(ReaderHalfTurnPosition(pageIndex = 2, showingTurn = false), fourth)
        assertNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 2, 3, false), "末页不再制造下一页")
    }

    @Test
    fun previousIsTheExactReverseOfNext() {
        var position = ReaderHalfTurnPosition(pageIndex = 0, showingTurn = false)
        val forwards = buildList {
            repeat(4) {
                position = assertNotNull(
                    readerHalfTurnStep(
                        ReaderRunDirection.NEXT,
                        position.pageIndex,
                        3,
                        position.showingTurn,
                    ),
                )
                add(position)
            }
        }
        assertEquals(
            listOf(
                ReaderHalfTurnPosition(0, true),
                ReaderHalfTurnPosition(1, false),
                ReaderHalfTurnPosition(1, true),
                ReaderHalfTurnPosition(2, false),
            ),
            forwards,
        )
        for (expected in forwards.dropLast(1).reversed() + ReaderHalfTurnPosition(0, false)) {
            position = assertNotNull(
                readerHalfTurnStep(
                    ReaderRunDirection.PREVIOUS,
                    position.pageIndex,
                    3,
                    position.showingTurn,
                ),
            )
            assertEquals(expected, position)
        }
        assertEquals(ReaderHalfTurnPosition(0, false), position)
        assertNull(readerHalfTurnStep(ReaderRunDirection.PREVIOUS, 0, 3, false))
    }

    @Test
    fun halfStepNeverInventsAPageBeyondEitherBoundary() {
        assertNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 0, 1, false))
        assertNull(readerHalfTurnStep(ReaderRunDirection.PREVIOUS, 0, 1, false))
        assertNull(readerHalfTurnStep(ReaderRunDirection.PREVIOUS, 0, 2, false))
        assertNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 1, 2, false))
        assertNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 0, 0, false))
    }

    @Test
    fun aStaleHalfFlagOnTheLastOrSinglePageFallsBackToAFullPage() {
        assertTrue(readerHalfTurnShowing(0, 2, true))
        assertFalse(readerHalfTurnShowing(1, 2, true), "末页没有下一页可露出")
        assertFalse(readerHalfTurnShowing(0, 1, true))
        assertFalse(readerHalfTurnShowing(0, 2, false))
        assertNull(readerHalfTurnStep(ReaderRunDirection.NEXT, 1, 2, showingTurn = true))
        assertEquals(
            ReaderHalfTurnPosition(0, true),
            readerHalfTurnStep(ReaderRunDirection.PREVIOUS, 1, 2, showingTurn = true),
        )
    }

    @Test
    fun labelNamesBothVisibleHalvesAndIsPlainOnAFullPage() {
        assertEquals(
            "第 1–2 / 2 页 · 半页翻页",
            readerHalfTurnPageLabel(0, 2, showingTurn = true),
        )
        assertEquals("第 1 / 2 页", readerHalfTurnPageLabel(0, 2, showingTurn = false))
        assertEquals("第 2 / 2 页", readerHalfTurnPageLabel(1, 2, showingTurn = true))
    }

    @Test
    fun halfPagePreferenceIsLocalAndDefaultsOff() {
        val settings = InMemoryScoreAnnotationSettings()
        assertFalse(settings.loadHalfPageTurns())
        settings.saveHalfPageTurns(true)
        assertTrue(settings.loadHalfPageTurns())
        settings.saveHalfPageTurns(false)
        assertFalse(settings.loadHalfPageTurns())
    }
}
