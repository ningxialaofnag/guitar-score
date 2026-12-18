package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OriginalScrollPreferencesTest {
    @Test
    fun scrollRoundTripsPerOriginalAndPageWithStableOrder() {
        val text = encodeOriginalScrollPreferences(
            mapOf(
                "book-b" to mapOf(2 to OriginalViewerScroll(123, 456)),
                "book-a" to mapOf(0 to OriginalViewerScroll(11, 22), 4 to OriginalViewerScroll(33, 44)),
            ),
        )
        assertTrue(text.startsWith("GSOS1\n"))
        assertEquals(OriginalViewerScroll(11, 22), originalScrollFor(text, "book-a", 0))
        assertEquals(OriginalViewerScroll(33, 44), originalScrollFor(text, "book-a", 4))
        assertEquals(OriginalViewerScroll(123, 456), originalScrollFor(text, "book-b", 2))
        assertEquals(OriginalViewerScroll.ZERO, originalScrollFor(text, "book-b", 0))
        assertEquals(OriginalViewerScroll.ZERO, originalScrollFor(null, "book-a", 0))
        assertEquals(text, encodeOriginalScrollPreferences(decodeOriginalScrollPreferences(text)))
    }

    @Test
    fun zeroScrollClearsOnlyThatPageAndLeavesOtherOriginalsAlone() {
        var text = putOriginalScrollPreference(null, "book-a", 1, 90, 120)
        text = putOriginalScrollPreference(text, "book-b", 0, 7, 8)
        text = putOriginalScrollPreference(text, "book-a", 1, 0, 0)
        assertEquals(OriginalViewerScroll.ZERO, originalScrollFor(text, "book-a", 1))
        assertEquals(OriginalViewerScroll(7, 8), originalScrollFor(text, "book-b", 0))

        // 无效 id / 负页号不改写；负坐标按页首处理，不能写入负滚动量。
        assertEquals(text, putOriginalScrollPreference(text, "", 0, 3, 4))
        assertEquals(text, putOriginalScrollPreference(text, "book-a", -1, 3, 4))
        val clamped = putOriginalScrollPreference(text, "book-a", 1, -80, 60)
        assertEquals(OriginalViewerScroll(0, 60), originalScrollFor(clamped, "book-a", 1))
    }

    @Test
    fun brokenOrDuplicateScrollTextFallsBackToNoRecords() {
        assertTrue(decodeOriginalScrollPreferences("GSOS2\n").isEmpty())
        assertTrue(decodeOriginalScrollPreferences("GSOS1\nnot-base64 0 1 2\n").isEmpty())
        assertTrue(decodeOriginalScrollPreferences("GSOS1\nYm9vay1hIDAgLTEgMQo=\n").isEmpty())
        val good = encodeOriginalScrollPreferences(
            mapOf("book-a" to mapOf(3 to OriginalViewerScroll(10, 20))),
        )
        val duplicate = good + good.trim().lines().last() + "\n"
        assertTrue(decodeOriginalScrollPreferences(duplicate).isEmpty())
    }

    @Test
    fun deletingOriginalClearsItsScrollPreferencesButNotOthers() {
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalScrollPreferences = encodeOriginalScrollPreferences(
                mapOf(
                    "target" to mapOf(2 to OriginalViewerScroll(10, 20)),
                    "other" to mapOf(0 to OriginalViewerScroll(30, 40)),
                ),
            ),
        )
        purgeDeletedOriginalTraces("target", settings)
        assertEquals(OriginalViewerScroll.ZERO, originalScrollFor(settings.loadOriginalScrollPreferences(), "target", 2))
        assertEquals(OriginalViewerScroll(30, 40), originalScrollFor(settings.loadOriginalScrollPreferences(), "other", 0))
    }
}
