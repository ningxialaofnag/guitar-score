package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderScrollPreferencesTest {
    @Test
    fun scrollRoundTripsPerScoreAndPageWithStableOrder() {
        val text = encodeReaderScrollPreferences(
            mapOf(
                "score-b" to mapOf(2 to ReaderPageScroll(123, 456)),
                "score-a" to mapOf(
                    0 to ReaderPageScroll(11, 22),
                    4 to ReaderPageScroll(33, 44),
                ),
            ),
        )
        assertTrue(text.startsWith("GSRS1\n"))
        assertEquals(ReaderPageScroll(11, 22), readerScrollFor(text, "score-a", 0))
        assertEquals(ReaderPageScroll(33, 44), readerScrollFor(text, "score-a", 4))
        assertEquals(ReaderPageScroll(123, 456), readerScrollFor(text, "score-b", 2))
        assertEquals(ReaderPageScroll.ZERO, readerScrollFor(text, "score-b", 0))
        assertEquals(ReaderPageScroll.ZERO, readerScrollFor(null, "score-a", 0))
        assertEquals(text, encodeReaderScrollPreferences(decodeReaderScrollPreferences(text)))
    }

    @Test
    fun zeroScrollClearsOnlyThatPageAndLeavesOtherScoresAlone() {
        var text = putReaderScrollPreference(null, "score-a", 1, 90, 120)
        text = putReaderScrollPreference(text, "score-b", 0, 7, 8)
        text = putReaderScrollPreference(text, "score-a", 1, 0, 0)
        assertEquals(ReaderPageScroll.ZERO, readerScrollFor(text, "score-a", 1))
        assertEquals(ReaderPageScroll(7, 8), readerScrollFor(text, "score-b", 0))

        // 无效 id / 负页号不改写；负坐标按页首处理，不能写入负滚动量。
        assertEquals(text, putReaderScrollPreference(text, "", 0, 3, 4))
        assertEquals(text, putReaderScrollPreference(text, "score-a", -1, 3, 4))
        val clamped = putReaderScrollPreference(text, "score-a", 1, -80, 60)
        assertEquals(ReaderPageScroll(0, 60), readerScrollFor(clamped, "score-a", 1))
    }

    @Test
    fun brokenOrDuplicateScrollTextFallsBackToNoRecords() {
        assertTrue(decodeReaderScrollPreferences("GSRS2\n").isEmpty())
        assertTrue(decodeReaderScrollPreferences("GSRS1\nnot-base64 0 1 2\n").isEmpty())
        assertTrue(decodeReaderScrollPreferences("GSRS1\nc2NvcmUtYQ== 0 -1 1\n").isEmpty())
        val good = encodeReaderScrollPreferences(
            mapOf("score-a" to mapOf(3 to ReaderPageScroll(10, 20))),
        )
        val duplicate = good + good.trim().lines().last() + "\n"
        assertTrue(decodeReaderScrollPreferences(duplicate).isEmpty())
    }

    @Test
    fun deletingScoreClearsItsScrollPreferencesButNotOthers() {
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(
                    "target" to mapOf(2 to ReaderPageScroll(10, 20)),
                    "other" to mapOf(0 to ReaderPageScroll(30, 40)),
                ),
            ),
        )
        purgeDeletedScoreTraces("target", settings)
        assertEquals(
            ReaderPageScroll.ZERO,
            readerScrollFor(settings.loadReaderScrollPreferences(), "target", 2),
        )
        assertEquals(
            ReaderPageScroll(30, 40),
            readerScrollFor(settings.loadReaderScrollPreferences(), "other", 0),
        )
    }
}
