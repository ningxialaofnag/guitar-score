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

    @Test
    fun foregroundPausesAutoTurnAndReturningMakesItEligibleAgain() {
        fun eligible(seconds: Int? = 15, foreground: Boolean = true) = readerAutoTurnEligible(
            seconds = seconds,
            appForeground = foreground,
            documentReady = true,
            loading = false,
            playing = false,
            audioTrackPlaying = false,
            audioTrackRecording = false,
            performanceMode = false,
            pureReading = true,
        )
        assertEquals(true, eligible())
        assertEquals(false, eligible(foreground = false), "在后台/锁屏时不能继续走表")
        assertEquals(true, eligible(foreground = true), "回到前台后重新符合走表条件")
        assertEquals(false, eligible(seconds = null), "没选间隔就不走表")
    }

    @Test
    fun autoTurnNeedsReadyPureReadingAndNoPlaybackOrPractice() {
        fun eligible(
            documentReady: Boolean = true,
            loading: Boolean = false,
            playing: Boolean = false,
            audioTrackPlaying: Boolean = false,
            audioTrackRecording: Boolean = false,
            performanceMode: Boolean = false,
            pureReading: Boolean = true,
        ) = readerAutoTurnEligible(
            seconds = 15,
            appForeground = true,
            documentReady = documentReady,
            loading = loading,
            playing = playing,
            audioTrackPlaying = audioTrackPlaying,
            audioTrackRecording = audioTrackRecording,
            performanceMode = performanceMode,
            pureReading = pureReading,
        )
        assertEquals(false, eligible(documentReady = false), "谱面没就绪不能翻页")
        assertEquals(false, eligible(loading = true), "正在加载不能翻页")
        assertEquals(false, eligible(playing = true), "指法谱播放由音频时钟跟页")
        assertEquals(false, eligible(audioTrackPlaying = true), "伴奏播放时不能抢着翻")
        assertEquals(false, eligible(audioTrackRecording = true), "伴奏录音时不能翻")
        assertEquals(false, eligible(performanceMode = true), "演奏模式由它自己的流程管")
        assertEquals(false, eligible(pureReading = false), "工具/显示选项等面板打开时暂停")
        assertEquals(true, eligible(), "全部空闲时照常走表")
    }

    @Test
    fun everyRootOverlayBlocksReadingAutoTurnAndPedalInput() {
        fun blocked(
            queue: Boolean = false,
            original: Boolean = false,
            tuner: Boolean = false,
            metronome: Boolean = false,
        ) = readerBlockingOverlayVisible(queue, original, tuner, metronome)

        assertEquals(false, blocked(), "没有浮层时读谱不被打断")
        assertEquals(true, blocked(queue = true), "识别队列盖在谱上")
        assertEquals(true, blocked(original = true), "原谱查看器盖在谱上")
        assertEquals(true, blocked(tuner = true), "调音器盖在谱上时计时器不能继续走")
        assertEquals(true, blocked(metronome = true), "节拍器盖在谱上时计时器不能继续走")
        assertEquals(true, blocked(tuner = true, metronome = true), "两个浮层同时开着也一样")
    }
}
