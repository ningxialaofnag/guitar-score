package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderHalfPageSplitsTest {
    @Test
    fun splitIsAlwaysAFinitePositionInsideTheReadableRange() {
        assertEquals(0.5f, readerHalfTurnSplit(Float.NaN))
        assertEquals(0.5f, readerHalfTurnSplit(Float.POSITIVE_INFINITY))
        assertEquals(0.5f, readerHalfTurnSplit(Float.NEGATIVE_INFINITY))
        assertEquals(HALF_TURN_MIN_SPLIT, readerHalfTurnSplit(-0.3f))
        assertEquals(HALF_TURN_MAX_SPLIT, readerHalfTurnSplit(1.7f))
        assertEquals(0.37f, readerHalfTurnSplit(0.37f))
    }

    @Test
    fun onlyRealBlankSpaceBetweenSystemsBecomesAGapTarget() {
        val gaps = readerHalfTurnGapTargets(
            listOf(
                100.0 to 300.0,
                400.0 to 600.0,
                700.0 to 900.0,
            ),
            1000.0,
        )
        assertEquals(2, gaps.size)
        assertEquals(0.35f, gaps[0], 0.00001f)
        assertEquals(0.65f, gaps[1], 0.00001f)
        assertTrue(readerHalfTurnGapTargets(emptyList(), 1000.0).isEmpty())
        assertTrue(readerHalfTurnGapTargets(listOf(100.0 to 900.0), 0.0).isEmpty())
        assertTrue(readerHalfTurnGapTargets(listOf(900.0 to 100.0), 1000.0).isEmpty())
    }

    @Test
    fun dividerSnapsToGapsFromCurrentPageOrNextPageAndStillClamps() {
        // 当前页显示的是下半段：行间空白 g 在分隔线位置 1−g。
        val targets = readerHalfTurnSnapTargets(listOf(0.30f), listOf(0.60f))
        assertEquals(listOf(0.60f, 0.70f), targets)
        assertEquals(0.70f, readerHalfTurnSnapSplit(0.688f, targets, 0.02f))
        assertEquals(0.60f, readerHalfTurnSnapSplit(0.613f, targets, 0.02f))
        assertEquals(0.50f, readerHalfTurnSnapSplit(0.50f, targets, 0.02f))
        assertEquals(0.20f, readerHalfTurnSnapSplit(0.01f, emptyList(), 0.02f))
        assertEquals(0.80f, readerHalfTurnSnapSplit(0.99f, emptyList(), 0.02f))
        // 吸附不能把线吸出允许范围。
        val outside = readerHalfTurnSnapTargets(listOf(0.05f), listOf(0.95f))
        assertTrue(outside.isEmpty())
    }

    @Test
    fun rememberedSplitIsPerPageAndDraggingBackToCentreDropsTheRecord() {
        val empty = emptyMap<String, Map<Int, Float>>()
        assertEquals(0.5f, readerHalfPageSplitFor(empty, "a", 0))

        val first = putReaderHalfPageSplit(empty, "a", 0, 0.62f)
        assertEquals(0.62f, readerHalfPageSplitFor(first, "a", 0))
        assertEquals(0.5f, readerHalfPageSplitFor(first, "a", 1), "下一页仍有自己的默认位置")

        val twoPages = putReaderHalfPageSplit(first, "a", 1, 0.31f)
        assertEquals(0.62f, readerHalfPageSplitFor(twoPages, "a", 0), "改第 2 页不能覆盖第 1 页")
        assertEquals(0.31f, readerHalfPageSplitFor(twoPages, "a", 1))

        val reset = putReaderHalfPageSplit(twoPages, "a", 0, 0.50f)
        assertFalse(reset["a"].orEmpty().containsKey(0), "拖回 50% 后不必留一条无意义的记录")
        assertEquals(0.31f, readerHalfPageSplitFor(reset, "a", 1))
        assertTrue(putReaderHalfPageSplit(twoPages, "", 0, 0.7f) == twoPages)
        assertTrue(putReaderHalfPageSplit(twoPages, "a", -1, 0.7f) == twoPages)
        assertEquals(0.8f, readerHalfPageSplitFor(putReaderHalfPageSplit(empty, "b", 0, 9f), "b", 0))
    }

    @Test
    fun codecRoundTripsByScoreAndPageWhileKeepingTheDefaultImplicit() {
        val original = mapOf(
            "包:谱/fr+=" to mapOf(0 to 0.37f, 2 to 0.66f),
            "b" to mapOf(1 to 0.25f),
        )
        val encoded = encodeReaderHalfPageSplits(original)
        assertEquals(original, decodeReaderHalfPageSplits(encoded))

        val withDefaults = mapOf("a" to mapOf(0 to 0.5f, 1 to 0.4f, 2 to 0.5f))
        val text = encodeReaderHalfPageSplits(withDefaults)
        assertEquals(mapOf("a" to mapOf(1 to 0.4f)), decodeReaderHalfPageSplits(text))
    }

    @Test
    fun brokenSplitStorageFallsBackToEmptyInsteadOfThrowing() {
        assertTrue(decodeReaderHalfPageSplits(null).isEmpty())
        assertTrue(decodeReaderHalfPageSplits("").isEmpty())
        assertTrue(decodeReaderHalfPageSplits("nonsense").isEmpty())
        assertTrue(decodeReaderHalfPageSplits("GSH1\nnot-base64 0 0.5\n").isEmpty())
        assertTrue(decodeReaderHalfPageSplits("GSH1\nYQ -1 0.5\n").isEmpty())
        assertTrue(decodeReaderHalfPageSplits("GSH1\nYQ 0 0.99\n").isEmpty())
        assertTrue(decodeReaderHalfPageSplits("GSH1\nYQ 0 not-a-number\n").isEmpty())
    }

    @Test
    fun settingsPersistTheWholeSplitTableLocally() {
        val settings = InMemoryScoreAnnotationSettings()
        assertNull(settings.loadHalfPageSplits())
        val table = mapOf("score" to mapOf(0 to 0.43f))
        val text = encodeReaderHalfPageSplits(table)
        settings.saveHalfPageSplits(text)
        assertEquals(table, decodeReaderHalfPageSplits(settings.loadHalfPageSplits()))
        val preset = InMemoryScoreAnnotationSettings(initialHalfPageSplits = text)
        assertEquals(table, decodeReaderHalfPageSplits(preset.loadHalfPageSplits()))
    }
}
