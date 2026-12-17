package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderAutoTurnTest {
    @Test
    fun optionsAreOrderedAndUsefulReadingIntervals() {
        assertEquals(listOf(15, 30, 45, 60, 90), READER_AUTO_TURN_OPTIONS)
        assertEquals(READER_AUTO_TURN_OPTIONS, READER_AUTO_TURN_OPTIONS.sorted())
        assertEquals(READER_AUTO_TURN_OPTIONS.size, READER_AUTO_TURN_OPTIONS.toSet().size)
    }

    @Test
    fun labelShowsOffOrSeconds() {
        assertEquals("关", readerAutoTurnLabel(null))
        assertEquals("15 秒", readerAutoTurnLabel(15))
        assertEquals("90 秒", readerAutoTurnLabel(90))
    }

    @Test
    fun choicesListOffThenEveryIntervalInReadingOrderWithDetail() {
        assertEquals(listOf(null, 15, 30, 45, 60, 90), READER_AUTO_TURN_CHOICES.map { it.seconds })
        assertEquals(READER_AUTO_TURN_CHOICES.size, READER_AUTO_TURN_CHOICES.map { it.seconds }.toSet().size)
        for (choice in READER_AUTO_TURN_CHOICES) {
            assertEquals(readerAutoTurnLabel(choice.seconds), choice.label)
            assertEquals(true, choice.detail.isNotBlank(), "每档都应有白话说明：${choice.label}")
        }
        assertEquals("不自动翻页，由你点按、轻扫或踩踏板。", READER_AUTO_TURN_CHOICES.first().detail)
        assertEquals(true, READER_AUTO_TURN_CHOICES[1].detail.contains("15 秒"))
        assertEquals(true, READER_AUTO_TURN_CHOICES.last().detail.contains("90 秒"))
    }

    @Test
    fun targetMovesExactlyOnePageWithinTheScore() {
        assertEquals(1, readerAutoTurnTarget(0, 2))
        assertEquals(2, readerAutoTurnTarget(1, 3))
    }

    @Test
    fun stopsOnLastSingleOrEmptyPage() {
        assertNull(readerAutoTurnTarget(1, 2))
        assertNull(readerAutoTurnTarget(0, 1))
        assertNull(readerAutoTurnTarget(0, 0))
    }

    @Test
    fun invalidPageIndexDoesNotInventATarget() {
        assertNull(readerAutoTurnTarget(-1, 2))
        assertNull(readerAutoTurnTarget(5, 2))
    }
}
