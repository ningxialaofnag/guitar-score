package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderAudioTrackTest {
    @Test
    fun clockReadsMinutesAndSecondsAndNeverShowsNegativeTime() {
        assertEquals("0:00", audioTrackClock(0))
        assertEquals("0:00", audioTrackClock(-3_000))
        assertEquals("0:59", audioTrackClock(59_999))
        assertEquals("1:00", audioTrackClock(60_000))
        assertEquals("2:07", audioTrackClock(127_800))
        assertEquals("0:02", audioTrackClock(2.6))
    }

    @Test
    fun recordingKeepsOnlyForwardNewPageTimes() {
        val recording = recordAudioTurnPoint(
            points = listOf(AudioTurnPoint(0, 0)),
            pageIndex = 1,
            atMs = 2_300,
            pageCount = 3,
        )
        assertEquals(listOf(AudioTurnPoint(0, 0), AudioTurnPoint(1, 2_300)), recording)

        // Same page, back page and an earlier timestamp do nothing.
        assertEquals(recording, recordAudioTurnPoint(recording, 1, 4_000, 3))
        assertEquals(recording, recordAudioTurnPoint(recording, 0, 5_000, 3))
        assertEquals(recording, recordAudioTurnPoint(recording, 2, 1_000, 3))

        val next = recordAudioTurnPoint(recording, 2, 4_500, 3)
        assertEquals(listOf(0, 1, 2), next.map { it.pageIndex })
        assertEquals(4_500, next.last().atMs)

        // Out-of-range pages and negative times are rejected.
        assertEquals(recording, recordAudioTurnPoint(recording, 3, 5_000, 3))
        assertEquals(recording, recordAudioTurnPoint(recording, -1, 5_000, 3))
        assertEquals(recording, recordAudioTurnPoint(recording, 2, -1, 3))
        assertTrue(recordAudioTurnPoint(emptyList(), 1, 100, 0).isEmpty())
    }

    @Test
    fun replayGoesToLatestPointReachedButNeverTurnsBackwards() {
        val points = listOf(
            AudioTurnPoint(0, 0),
            AudioTurnPoint(1, 2_000),
            AudioTurnPoint(2, 4_500),
        )
        assertNull(audioReplayTarget(points, 1_999, 3, currentPage = 0))
        assertEquals(1, audioReplayTarget(points, 2_000, 3, currentPage = 0))
        assertEquals(1, audioReplayTarget(points, 3_700, 3, currentPage = 0))
        assertEquals(2, audioReplayTarget(points, 4_500, 3, currentPage = 1))
        // Manually reading ahead stays where the reader is; playback never pulls them back.
        assertNull(audioReplayTarget(points, 4_600, 3, currentPage = 2))
        assertEquals(2, audioReplayTarget(points, 9_999, 3, currentPage = 1))
        // The latest crossed point wins if the app missed the first crossing.
        assertEquals(2, audioReplayTarget(points, 9_999, 3, currentPage = 0))
    }

    @Test
    fun replayIgnoresBadPointsAtReadTime() {
        val points = listOf(
            AudioTurnPoint(0, 0),
            AudioTurnPoint(99, 1_000),
            AudioTurnPoint(1, -4),
            AudioTurnPoint(1, 3_000),
        )
        assertEquals(1, audioReplayTarget(points, 4_000, 3, currentPage = 0))
        assertNull(audioReplayTarget(points, 4_000, 0, currentPage = 0))
        assertNull(audioReplayTarget(emptyList(), 4_000, 3, currentPage = 0))
    }

    @Test
    fun seekFractionConvertsToClampedAudioTime() {
        assertEquals(0, audioSeekTargetMs(0f, 36_000))
        assertEquals(18_000, audioSeekTargetMs(0.5f, 36_000))
        assertEquals(36_000, audioSeekTargetMs(1.2f, 36_000))
        assertEquals(0, audioSeekTargetMs(-0.4f, 36_000))
        assertEquals(0, audioSeekTargetMs(Float.NaN, 36_000))
        assertEquals(0, audioSeekTargetMs(0.5f, 0))

        assertEquals(0f, audioSeekFraction(-1, 36_000))
        assertEquals(0.5f, audioSeekFraction(18_000, 36_000))
        assertEquals(1f, audioSeekFraction(40_000, 36_000))
        assertEquals(0f, audioSeekFraction(1_000, 0))
    }

    @Test
    fun seekPutsTheScoreOnThePageForThatAudioTime() {
        val points = listOf(
            AudioTurnPoint(0, 0),
            AudioTurnPoint(1, 3_250),
            AudioTurnPoint(2, 7_000),
        )
        assertEquals(0, audioPageAtSeekTime(points, 0, 3), "第一翻页点之前回第 1 页")
        assertEquals(0, audioPageAtSeekTime(points, 3_249, 3))
        assertEquals(1, audioPageAtSeekTime(points, 3_250, 3), "正好落在翻页点也进该页")
        assertEquals(1, audioPageAtSeekTime(points, 6_999, 3))
        assertEquals(2, audioPageAtSeekTime(points, 7_000, 3))
        assertEquals(2, audioPageAtSeekTime(points, 36_000, 3), "翻页点之后的音频仍在末页")
    }

    @Test
    fun seekLeavesPageAloneWithoutRealCuesAndIgnoresBadEntries() {
        assertNull(audioPageAtSeekTime(emptyList(), 5_000, 3))
        assertNull(audioPageAtSeekTime(listOf(AudioTurnPoint(0, 0)), 5_000, 3))
        assertNull(audioPageAtSeekTime(listOf(AudioTurnPoint(1, 3_000)), 5_000, 0))
        assertNull(audioPageAtSeekTime(listOf(AudioTurnPoint(1, 3_000)), -1, 3))

        val withBad = listOf(
            AudioTurnPoint(99, 500),
            AudioTurnPoint(1, -3),
            AudioTurnPoint(2, 8_000),
        )
        assertEquals(0, audioPageAtSeekTime(withBad, 1_000, 3))
        assertEquals(2, audioPageAtSeekTime(withBad, 8_000, 3))
        // Two cues at the same instant: the higher page is the one reached.
        assertEquals(2, audioPageAtSeekTime(listOf(AudioTurnPoint(1, 4_000), AudioTurnPoint(2, 4_000)), 4_000, 3))
    }

    @Test
    fun manualPageJumpFindsThatPagesEntranceCueAndRewindsTheFirstPage() {
        val points = listOf(
            AudioTurnPoint(0, 0),
            AudioTurnPoint(1, 6_250),
            AudioTurnPoint(2, 13_500),
        )
        assertTrue(audioTrackHasPageCues(points, 3))
        assertEquals(0, audioSeekMsForPage(points, 0, 3, 36_000))
        assertEquals(6_250, audioSeekMsForPage(points, 1, 3, 36_000))
        assertEquals(13_500, audioSeekMsForPage(points, 2, 3, 36_000))
        // 输入顺序是倒的、还带一个同页负时刻坏点时，也应取最早的有效入口。
        assertEquals(
            5_000,
            audioSeekMsForPage(
                listOf(AudioTurnPoint(1, 8_000), AudioTurnPoint(1, -1), AudioTurnPoint(1, 5_000)),
                1,
                2,
                36_000,
            ),
        )
        // 越界时刻按总长夹取，和进度条用同一个时钟。
        assertEquals(10_000, audioSeekMsForPage(points, 2, 3, 10_000))
    }

    @Test
    fun manualPageJumpDoesNotGuessWhenThereAreNoCuesOrThePageHasNone() {
        val noCues = listOf(AudioTurnPoint(0, 0))
        assertTrue(!audioTrackHasPageCues(noCues, 3))
        assertTrue(!audioTrackHasPageCues(emptyList(), 3))
        assertTrue(!audioTrackHasPageCues(listOf(AudioTurnPoint(1, 3_000)), 0))
        assertNull(audioSeekMsForPage(noCues, 0, 3, 36_000), "没记过翻页点的伴奏只翻谱")

        val onlyFirstTwo = listOf(AudioTurnPoint(0, 0), AudioTurnPoint(1, 6_250))
        assertTrue(audioTrackHasPageCues(onlyFirstTwo, 3))
        assertNull(audioSeekMsForPage(onlyFirstTwo, 2, 3, 36_000), "有点但目标页没点：不能猜")
        assertNull(audioSeekMsForPage(onlyFirstTwo, 4, 3, 36_000), "越界页")
        assertNull(audioSeekMsForPage(onlyFirstTwo, 0, 3, 0), "未载入时长")

        // 跳到目标页的入口时刻后，自动跟页不会再把人拉回旧页。
        assertNull(audioReplayTarget(points = onlyFirstTwo, atMs = 6_250, pageCount = 3, currentPage = 1))
        assertNull(audioReplayTarget(points = onlyFirstTwo, atMs = 7_000, pageCount = 3, currentPage = 1))
        assertEquals(1, audioReplayTarget(onlyFirstTwo, 7_000, 3, currentPage = 0))
    }

    @Test
    fun pointsRoundTripWithUnicodeNameAndManyScores() {
        val table = mapOf(
            "sor-op60-no1-c-major" to ScoreAudioTrack(
                displayName = "夜曲 · 练习录音（1）.m4a",
                turnPoints = listOf(AudioTurnPoint(0, 0), AudioTurnPoint(1, 17_250)),
            ),
            "mx-abc123" to ScoreAudioTrack("duet\twith\nodd name.wav"),
        )
        val edited = encodeScoreAudioTracks(table)
        assertTrue(edited.startsWith("GSA1\n"))
        assertEquals(table, decodeScoreAudioTracks(edited))
        assertTrue(decodeScoreAudioTracks(encodeScoreAudioTracks(emptyMap())).isEmpty())
    }

    @Test
    fun badStoredTextFallsBackToNoAssociationsInsteadOfCrashing() {
        assertTrue(decodeScoreAudioTracks(null).isEmpty())
        assertTrue(decodeScoreAudioTracks("").isEmpty())
        assertTrue(decodeScoreAudioTracks("not-a-table").isEmpty())
        assertTrue(decodeScoreAudioTracks("GSA1\n\t\t").isEmpty())
        assertTrue(decodeScoreAudioTracks("GSA1\nbad-base64\tX\t").isEmpty())
        assertTrue(decodeScoreAudioTracks("GSA1\nYQ==\tWA==\t1:2:3").isEmpty())
        assertTrue(decodeScoreAudioTracks("GSA1\nYQ==\tWA==\t-1:0").isEmpty())
        // Duplicate score ids are ambiguous → reject the whole table.
        val line = "YQ==\tWA==\t0:0"
        assertTrue(decodeScoreAudioTracks("GSA1\n$line\n$line").isEmpty())
    }

    @Test
    fun preferenceStoreKeepsAudioAssociationsAcrossReads() {
        val settings = InMemoryScoreAnnotationSettings()
        assertNull(settings.loadScoreAudioTracks())
        val table = mapOf("mx-a" to ScoreAudioTrack("伴随曲.wav", listOf(AudioTurnPoint(0, 0))))
        val encoded = encodeScoreAudioTracks(table)
        settings.saveScoreAudioTracks(encoded)
        assertEquals(table, decodeScoreAudioTracks(settings.loadScoreAudioTracks()))

        val preset = InMemoryScoreAnnotationSettings(initialScoreAudioTracks = encoded)
        assertEquals(table, decodeScoreAudioTracks(preset.loadScoreAudioTracks()))
    }

    @Test
    fun pointLabelUsesOneBasedPageAndClock() {
        assertEquals("第 2 页  1:05", audioTurnPointText(AudioTurnPoint(1, 65_000)))
        assertEquals("第 3 页  0:04", audioTurnPointText(AudioTurnPoint(2, 4_000)))
    }

    @Test
    fun backupTurnPointTextIsStrictAndKeepsOrder() {
        val points = listOf(AudioTurnPoint(1, 3_250), AudioTurnPoint(2, 7_000))
        assertEquals("1:3250,2:7000", encodeAudioTurnPointsForBackup(points))
        assertEquals(points, decodeAudioTurnPointsForBackup("1:3250,2:7000"))
        assertEquals("-", encodeAudioTurnPointsForBackup(emptyList()))
        assertEquals(emptyList(), decodeAudioTurnPointsForBackup("-"))
        assertNull(decodeAudioTurnPointsForBackup(""))
        assertNull(decodeAudioTurnPointsForBackup("1:3250,2:x"))
        assertNull(decodeAudioTurnPointsForBackup("-1:0"))
    }
}
