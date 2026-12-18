package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderZoomPreferencesTest {
    @Test
    fun codecRoundTripsNonDefaultModesAndUnicodeScoreIds() {
        val source = mapOf(
            "mx-1" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
            "含 空格 · 谱" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.9511719f),
            "whole" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE),
            "fit-is-default" to ReaderZoomPreference(ReaderZoomMode.FIT_WIDTH),
        )
        val encoded = encodeReaderZoomPreferences(source)
        assertTrue(encoded.startsWith("GSZ1\n"))
        assertEquals(
            mapOf(
                "mx-1" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
                "含 空格 · 谱" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.9511719f),
                "whole" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE),
            ),
            decodeReaderZoomPreferences(encoded),
        )
        assertEquals(emptyMap(), decodeReaderZoomPreferences(null))
        assertEquals(emptyMap(), decodeReaderZoomPreferences(""))
    }

    @Test
    fun putChangesOnlyOneScoreAndChoosingFitClearsItsPreference() {
        val empty = emptyMap<String, ReaderZoomPreference>()
        val actual = putReaderZoomPreference(empty, "mx-1", ReaderZoomMode.ACTUAL)
        assertEquals(mapOf("mx-1" to ReaderZoomPreference(ReaderZoomMode.ACTUAL)), actual)
        val custom = putReaderZoomPreference(actual, "mx-1", ReaderZoomMode.CUSTOM, 1.25f)
        assertEquals(mapOf("mx-1" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.25f)), custom)
        val other = putReaderZoomPreference(custom, "mx-2", ReaderZoomMode.WHOLE_PAGE)
        assertEquals(setOf("mx-1", "mx-2"), other.keys, "别的曲各自的档位必须一起保留")
        assertEquals(custom, putReaderZoomPreference(custom, "mx-1", ReaderZoomMode.CUSTOM, 1.25f))
        assertEquals(
            mapOf("mx-2" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE)),
            putReaderZoomPreference(other, "mx-1", ReaderZoomMode.FIT_WIDTH),
            "明选回默认按宽时去掉这一首的记录，不写无意义的默认值",
        )
        assertEquals(other, putReaderZoomPreference(other, "unknown", ReaderZoomMode.FIT_WIDTH))
        assertEquals(other, putReaderZoomPreference(other, "", ReaderZoomMode.ACTUAL))
        assertEquals(other, putReaderZoomPreference(other, "mx-3", ReaderZoomMode.CUSTOM, null))
        assertEquals(other, putReaderZoomPreference(other, "mx-3", ReaderZoomMode.CUSTOM, Float.NaN))
        assertEquals(
            other + ("mx-2" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, READER_MAX_ZOOM)),
            putReaderZoomPreference(other, "mx-2", ReaderZoomMode.CUSTOM, 99f),
            "手动倍率仍由现有上下限夹取",
        )
    }

    @Test
    fun malformedOrOutOfRangeRecordsFallBackToNoPreferences() {
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ0\nYQ== actual\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\n!!! actual\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\n actual\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== giant\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== custom\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== custom 1.0 extra\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== actual 1.0\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== custom 0.1\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== custom NaN\n"))
        assertEquals(emptyMap(), decodeReaderZoomPreferences("GSZ1\nYQ== actual\nYQ== whole\n"))
        // 坏了一行就整份不采用，避免半截偏好让用户看到的档位跳来跳去。
        assertEquals(
            emptyMap(),
            decodeReaderZoomPreferences("GSZ1\nYQ== actual\nYg== custom bogus\n"),
        )
    }

    @Test
    fun settingsStoreRoundTripsZoomText() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(null, settings.loadReaderZoomPreferences())
        val text = encodeReaderZoomPreferences(
            mapOf("mx-1" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.5625f)),
        )
        settings.saveReaderZoomPreferences(text)
        assertEquals(text, settings.loadReaderZoomPreferences())
        assertEquals(
            ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.5625f),
            decodeReaderZoomPreferences(settings.loadReaderZoomPreferences())["mx-1"],
        )
    }
}
