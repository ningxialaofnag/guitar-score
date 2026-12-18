package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderPositionsTest {
    @Test
    fun codecRoundTripKeepsUnicodeIdsAndDropsInvalidPages() {
        val source = mapOf(
            "mx-1" to 4,
            "含 空格 · 谱" to 7,
            "negative" to -1,
            "empty" to 0,
        )
        val encoded = encodeReaderPositions(source)
        assertTrue(encoded.startsWith("GSP1\n"))
        assertEquals(
            mapOf("mx-1" to 4, "含 空格 · 谱" to 7, "empty" to 0),
            decodeReaderPositions(encoded),
        )
    }

    @Test
    fun malformedStoredTextFallsBackToNoPositions() {
        assertEquals(emptyMap(), decodeReaderPositions(null))
        assertEquals(emptyMap(), decodeReaderPositions(""))
        assertEquals(emptyMap(), decodeReaderPositions("GSP0\nYQ== 0\n"))
        assertEquals(emptyMap(), decodeReaderPositions("GSP1\n!!! 0\n"))
        assertEquals(emptyMap(), decodeReaderPositions("GSP1\nYQ== -1\n"))
        assertEquals(emptyMap(), decodeReaderPositions("GSP1\nYQ== 0 trailing-field\n"))
        assertEquals(emptyMap(), decodeReaderPositions("GSP1\nYQ==\n"))
        assertEquals(emptyMap(), decodeReaderPositions("GSP1\n 0\n"))
        assertEquals(emptyMap(), decodeReaderPositions("GSP1\nYQ== 1\nYg== bad\n"))
    }

    @Test
    fun resumePageIsClampedToCurrentPageCount() {
        val saved = mapOf("mx-1" to 4, "last" to 11)
        assertEquals(4, readerResumePage(saved, "mx-1", pageCount = 5))
        assertEquals(11, readerResumePage(saved, "last", pageCount = 12))
        assertEquals(4, readerResumePage(saved, "last", pageCount = 5), "页数变少时夹到最后一页")
        assertEquals(0, readerResumePage(saved, "unknown", pageCount = 5))
        assertEquals(0, readerResumePage(saved, "mx-1", pageCount = 0))
        assertEquals(0, readerResumePage(mapOf("mx-1" to -3), "mx-1", pageCount = 5))
        assertEquals(4, readerPositionFor(saved, "mx-1", pageCount = 5))
        assertNull(readerPositionFor(saved, "mx-1", pageCount = 4))
        assertNull(readerPositionFor(saved, "unknown", pageCount = 5))
    }

    @Test
    fun putReaderPositionStoresPagesAndRejectsOutOfRangeValues() {
        val empty = emptyMap<String, Int>()
        val added = putReaderPosition(empty, "mx-1", page = 1, pageCount = 4)
        assertEquals(mapOf("mx-1" to 1), added)
        val next = putReaderPosition(added, "mx-1", page = 3, pageCount = 4)
        assertEquals(mapOf("mx-1" to 3), next)
        assertEquals(next, putReaderPosition(next, "mx-1", page = 3, pageCount = 4))
        assertEquals(next, putReaderPosition(next, "mx-1", page = 4, pageCount = 4))
        assertEquals(next, putReaderPosition(next, "mx-1", page = -1, pageCount = 4))
        assertEquals(next, putReaderPosition(next, "", page = 1, pageCount = 4))
        assertEquals(next, putReaderPosition(next, "mx-1", page = 1, pageCount = 0))
        assertEquals(mapOf("mx-1" to 0), putReaderPosition(next, "mx-1", page = 0, pageCount = 4))
    }

    @Test
    fun explicitOpenPageWinsOverResumeIncludingTheFirstPage() {
        // 原谱第 1 页的链接明确要下标 0；不能因为 0 和「没传」同值而退回上次的第 2 页。
        assertEquals(0, readerStartPage(explicitPage = 0, runLanding = null, storedPage = 1))
        assertEquals(2, readerStartPage(explicitPage = 2, runLanding = null, storedPage = 1))
        // 普通打开不传显式页，仍沿用 R18 的读到哪里续哪里。
        assertEquals(1, readerStartPage(explicitPage = null, runLanding = null, storedPage = 1))
        // 曲目单落到首/末项时仍优先于显式页，交给装载后夹到实际末页。
        assertEquals(0, readerStartPage(explicitPage = 2, runLanding = ReaderRunLanding.FIRST, storedPage = 1))
        assertEquals(0, readerStartPage(explicitPage = 2, runLanding = ReaderRunLanding.LAST, storedPage = 1))
        assertEquals(0, readerStartPage(explicitPage = -1, runLanding = null, storedPage = 1))
    }

    @Test
    fun preferencesStoreRoundTripThePositionText() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(null, settings.loadReaderPositions())
        val text = encodeReaderPositions(mapOf("mx-1" to 2))
        settings.saveReaderPositions(text)
        assertEquals(text, settings.loadReaderPositions())
        assertEquals(2, readerResumePage(decodeReaderPositions(settings.loadReaderPositions()), "mx-1", 3))
    }
}
