package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OriginalZoomPreferencesTest {
    @Test
    fun originalZoomRoundTripsAndDefaultsToFit() {
        val text = encodeOriginalZoomPreferences(mapOf("book-b" to 1.5625f, "book-a" to 0.8f))
        assertTrue(text.startsWith("GSOZ1\n"))
        assertEquals(1.5625f, originalZoomFor(text, "book-b"))
        assertEquals(0.8f, originalZoomFor(text, "book-a"))
        assertEquals(1f, originalZoomFor(text, "never-set"))
        assertEquals(1f, originalZoomFor(null, "book-a"))
        assertEquals(text, encodeOriginalZoomPreferences(decodeOriginalZoomPreferences(text)), "排序稳定")
    }

    @Test
    fun updatingOneOriginalKeepsOtherAndClampsRange() {
        val first = putOriginalZoomPreference(null, "book-a", 2f)
        val second = putOriginalZoomPreference(first, "book-b", 99f)
        assertEquals(2f, originalZoomFor(second, "book-a"))
        assertEquals(4f, originalZoomFor(second, "book-b"))
        assertEquals(0.5f, originalZoomFor(putOriginalZoomPreference(second, "book-b", 0f), "book-b"))
    }

    @Test
    fun fitClearsOnlyThatOriginalAndInvalidInputDoesNotWrite() {
        val text = encodeOriginalZoomPreferences(mapOf("book-a" to 1.25f, "book-b" to 1.5f))
        val cleared = putOriginalZoomPreference(text, "book-a", 1f)
        assertEquals(1f, originalZoomFor(cleared, "book-a"))
        assertEquals(1.5f, originalZoomFor(cleared, "book-b"))
        assertEquals(cleared, putOriginalZoomPreference(cleared, "", 2f))
        assertEquals(cleared, putOriginalZoomPreference(cleared, "book-c", Float.NaN))
        assertEquals(cleared, putOriginalZoomPreference(cleared, "book-c", Float.POSITIVE_INFINITY))
    }

    @Test
    fun brokenOrDuplicateOriginalZoomTextFallsBackToFit() {
        assertTrue(decodeOriginalZoomPreferences("GSOZ2\n").isEmpty())
        assertTrue(decodeOriginalZoomPreferences("GSOZ1\nnot-base64 1.5\n").isEmpty())
        assertTrue(decodeOriginalZoomPreferences("GSOZ1\nYm9vay1hIDk5Cg==\n").isEmpty(), "越界")

        // 用编码器产出一份合法文本，再复制同一行来验证重复键被拒绝。
        val good = encodeOriginalZoomPreferences(mapOf("book-a" to 1.25f))
        val duplicate = good + good.trim().lines().last() + "\n"
        assertTrue(decodeOriginalZoomPreferences(duplicate).isEmpty())
    }

    @Test
    fun deletingOriginalClearsOnlyItsZoomPreference() {
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalZoomPreferences = encodeOriginalZoomPreferences(
                mapOf("target" to 1.5625f, "other" to 2f),
            ),
        )
        purgeDeletedOriginalTraces("target", settings)
        assertEquals(1f, originalZoomFor(settings.loadOriginalZoomPreferences(), "target"))
        assertEquals(2f, originalZoomFor(settings.loadOriginalZoomPreferences(), "other"))
    }

}
