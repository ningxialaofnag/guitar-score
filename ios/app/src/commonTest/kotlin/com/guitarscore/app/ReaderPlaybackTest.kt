package com.guitarscore.app

import com.guitarscore.app.playback.PlaybackAudio
import com.guitarscore.app.playback.PlaybackEvent
import com.guitarscore.app.playback.PlaybackPlan
import com.guitarscore.app.playback.PlaybackPlayer
import com.guitarscore.app.playback.PlaybackState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class RecordingPlaybackAudio(private val length: Double) : PlaybackAudio {
    private var loaded = false
    private var paused = true
    private var position = 0.0

    override val isLoaded: Boolean get() = loaded
    override val positionSeconds: Double get() = position
    override val durationSeconds: Double get() = length
    override val isPlaying: Boolean get() = loaded && !paused
    override var rate: Double = 1.0

    override fun loadWav(bytes: ByteArray): Boolean {
        loaded = bytes.isNotEmpty()
        return loaded
    }

    override fun play(): Boolean {
        if (!loaded) return false
        paused = false
        return true
    }

    override fun pause() {
        paused = true
    }

    override fun stop() {
        paused = true
        position = 0.0
    }

    override fun seekTo(seconds: Double) {
        position = seconds.coerceIn(0.0, length)
    }

    override fun release() {
        loaded = false
        paused = true
    }

    fun setPosition(seconds: Double) {
        position = seconds
    }
}

private fun pagePlan(): PlaybackPlan = PlaybackPlan(
    events = listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0).mapIndexed { i, onset ->
        PlaybackEvent(
            linearIndex = i,
            scoreMeasureIndex = i,
            voiceIndex = 0,
            passNumber = 1,
            onsetSeconds = onset,
            durationSeconds = 0.5,
            pitchMidi = 64 + i,
            isRest = false,
        )
    },
    totalSeconds = 6.0,
)

private val TWO_PAGE_CURSORS = intArrayOf(0, 0, 0, 1, 1, 1)

private fun loadedPagePlayer(): Pair<PlaybackPlayer, RecordingPlaybackAudio> {
    val audio = RecordingPlaybackAudio(6.0)
    val player = PlaybackPlayer(pagePlan(), audio)
    assertTrue(player.loadWav(byteArrayOf(1)))
    return player to audio
}

class ReaderPlaybackTest {

    @Test
    fun page_span_is_the_contiguous_time_range_of_that_page() {
        val plan = pagePlan()
        val p0 = assertNotNull(pagePlaybackSpan(plan, TWO_PAGE_CURSORS, 0))
        assertEquals(0.0, p0.startSeconds)
        assertEquals(3.0, p0.endSeconds)
        val p1 = assertNotNull(pagePlaybackSpan(plan, TWO_PAGE_CURSORS, 1))
        assertEquals(3.0, p1.startSeconds)
        assertEquals(6.0, p1.endSeconds, "末页取曲末总时长")
        assertNull(pagePlaybackSpan(plan, TWO_PAGE_CURSORS, 2))
        assertNull(pagePlaybackSpan(PlaybackPlan(emptyList(), 0.0), TWO_PAGE_CURSORS, 0))
        assertNull(pagePlaybackSpan(plan, TWO_PAGE_CURSORS, -1))
    }

    @Test
    fun page_span_keeps_the_trailing_rest_before_the_next_page() {
        val plan = PlaybackPlan(
            events = listOf(0.0, 1.0, 4.0, 5.0).mapIndexed { i, onset ->
                PlaybackEvent(i, i, 0, 1, onset, 0.5, 60, false)
            },
            totalSeconds = 7.0,
        )
        val p0 = assertNotNull(pagePlaybackSpan(plan, intArrayOf(0, 0, 1, 1), 0))
        assertEquals(0.0, p0.startSeconds)
        assertEquals(4.0, p0.endSeconds, "页间空白也要在循环里保留，不能在最后一个音头截断")
        val p1 = assertNotNull(pagePlaybackSpan(plan, intArrayOf(0, 0, 1, 1), 1))
        assertEquals(4.0, p1.startSeconds)
        assertEquals(7.0, p1.endSeconds)
    }

    @Test
    fun repeated_page_uses_its_first_contiguous_performance_run() {
        // 两页各两段，反复后回到第 1 页：页面级循环只取第一次连续出现。
        val plan = PlaybackPlan(
            events = (0 until 8).map { i ->
                PlaybackEvent(i, i % 4, 0, 1, i.toDouble(), 0.5, 60, false)
            },
            totalSeconds = 8.0,
        )
        val cursors = intArrayOf(0, 0, 1, 1, 0, 0, 1, 1)
        val p0 = assertNotNull(pagePlaybackSpan(plan, cursors, 0))
        assertEquals(0.0, p0.startSeconds)
        assertEquals(2.0, p0.endSeconds)
        val p1 = assertNotNull(pagePlaybackSpan(plan, cursors, 1))
        assertEquals(2.0, p1.startSeconds)
        assertEquals(4.0, p1.endSeconds)
    }

    @Test
    fun loop_modes_are_explicit_choices_with_readable_labels() {
        // R39：工具里直接列三项让用户选，不再用 next() 的隐藏轮转。
        assertEquals(listOf("关", "整曲", "本页"), ReaderLoopMode.entries.map { it.label })
    }

    @Test
    fun speed_options_are_three_named_choices_and_the_reader_uses_the_same_steps() {
        assertEquals(listOf(1.0, 0.75, 0.5), READER_SPEED_STEPS)
        assertEquals(listOf("1.0×", "0.75×", "0.5×"), READER_SPEED_OPTIONS.map { it.label })
        assertEquals(listOf("原速", "稍慢", "半速"), READER_SPEED_OPTIONS.map { it.name })
        assertTrue(READER_SPEED_OPTIONS.all { it.detail.isNotBlank() })
        assertEquals("0.8×", readerSpeedLabel(0.8), "循环提速后的小数也要能显示完整")
        assertEquals("1.0×", readerSpeedLabel(1.0))
    }

    @Test
    fun page_loop_is_the_page_range_and_speeds_up_when_looping() {
        val (player, audio) = loadedPagePlayer()
        applyReaderPlaybackSettings(
            player,
            pagePlan(),
            TWO_PAGE_CURSORS,
            pageIndex = 1,
            mode = ReaderLoopMode.PAGE,
            speed = 0.5,
        )
        assertEquals(0.5, player.rate, 1e-9)
        val loop = assertNotNull(player.loop)
        assertEquals(3.0, loop.startSeconds, 1e-9)
        assertEquals(6.0, loop.endSeconds, 1e-9)

        assertTrue(player.start())
        audio.setPosition(6.0)
        assertEquals(3, player.update(), "页循环回到第 2 页第一条事件，不会溜到下一首")
        assertEquals(3.0, audio.positionSeconds, 1e-9)
        assertEquals(1, player.loopCount)
        assertEquals(0.55, player.rate, 1e-9, "每绕一遍加 0.05×，与原循环口径一致")
    }

    @Test
    fun whole_loop_and_off_cover_the_old_behavior() {
        val (player, audio) = loadedPagePlayer()
        applyReaderPlaybackSettings(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.WHOLE, 1.0)
        val whole = assertNotNull(player.loop)
        assertEquals(0.0, whole.startSeconds, 1e-9)
        assertEquals(6.0, whole.endSeconds, 1e-9)
        applyReaderPlaybackSettings(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 0.75)
        assertNull(player.loop)
        assertEquals(0.75, player.rate, 1e-9)
        assertTrue(player.start())
        audio.setPosition(6.0)
        assertEquals(5, player.update())
        assertEquals(PlaybackState.ENDED, player.state, "关循环播到曲末就停")
    }

    @Test
    fun play_on_page_two_starts_at_that_page_not_page_one() {
        val (player, audio) = loadedPagePlayer()
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 1.0))
        assertEquals(PlaybackState.PLAYING, player.state)
        assertEquals(3.0, audio.positionSeconds, 1e-9)
        assertEquals(3, player.cursorLinearIndex(), "第 2 页的第一条事件（线性序号 3）")
    }

    @Test
    fun paused_on_the_same_page_resumes_but_another_page_starts_anew() {
        val (player, audio) = loadedPagePlayer()
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 1.0))
        audio.setPosition(4.25)
        player.pause()
        assertEquals(PlaybackState.PAUSED, player.state)
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 1.0))
        assertEquals(4.25, audio.positionSeconds, 1e-9, "同页暂停应接着播")
        player.pause()
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 0, ReaderLoopMode.OFF, 1.0))
        assertEquals(0.0, audio.positionSeconds, 1e-9, "翻到第 1 页后按播放应从头，而非旧暂停点")
        assertEquals(0, player.cursorLinearIndex())
    }

    @Test
    fun ended_on_last_page_replays_that_page() {
        val (player, audio) = loadedPagePlayer()
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 1.0))
        audio.setPosition(6.0)
        player.update()
        assertEquals(PlaybackState.ENDED, player.state)
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 1.0))
        assertEquals(3.0, audio.positionSeconds, 1e-9)
        assertEquals(PlaybackState.PLAYING, player.state)
    }

    @Test
    fun natural_audio_stop_with_rewound_clock_marks_ended_without_loop() {
        val (player, audio) = loadedPagePlayer()
        assertTrue(startReaderPlayback(player, pagePlan(), TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 0.75))
        assertTrue(audio.isPlaying)
        // iOS AVAudioPlayer 自然播到 WAV 末尾后 isPlaying 变 false，currentTime 可能回卷到 0。
        // 不能因此把「播完了」误判成仍在播放；无循环时必须进入 ENDED，曲目单才能续播。
        audio.pause()
        audio.setPosition(0.0)
        player.update()
        assertEquals(PlaybackState.ENDED, player.state)
        assertFalse(audio.isPlaying)
    }

    @Test
    fun manual_jump_while_playing_seeks_to_the_new_page_and_replaces_page_loop() {
        val plan = pagePlan()
        val (player, audio) = loadedPagePlayer()
        // 第 2 页「本页」循环中，往回跳到第 1 页。
        applyReaderPlaybackSettings(player, plan, TWO_PAGE_CURSORS, 1, ReaderLoopMode.PAGE, 1.0)
        assertTrue(player.start())
        audio.setPosition(4.0)
        assertEquals(1, TWO_PAGE_CURSORS[player.cursorLinearIndex()], "跳页前光标在第 2 页")
        assertTrue(
            seekReaderPlaybackToPage(player, plan, TWO_PAGE_CURSORS, 0, ReaderLoopMode.PAGE, 1.0),
        )
        assertEquals(PlaybackState.PLAYING, player.state, "跳页只定位，不应把正在播的试听停掉")
        assertEquals(0.0, audio.positionSeconds, 1e-9, "跳到第 1 页应回到第 1 页起点")
        assertEquals(0, player.cursorLinearIndex(), "第 1 页起点对应第 1 页第一条事件")
        assertEquals(0.0, assertNotNull(player.loop).startSeconds, 1e-9)
        assertEquals(3.0, assertNotNull(player.loop).endSeconds, 1e-9, "本页循环应立即换成第 1 页")
        assertEquals(0, player.update(), "帧循环读新位置后不会按旧光标弹回第 2 页")

        // 再从第 1 页向前跳到第 2 页，同样要继续播放并从新页开始。
        audio.setPosition(1.0)
        assertTrue(
            seekReaderPlaybackToPage(player, plan, TWO_PAGE_CURSORS, 1, ReaderLoopMode.PAGE, 1.0),
        )
        assertEquals(3.0, audio.positionSeconds, 1e-9)
        assertEquals(3, player.cursorLinearIndex())
        assertEquals(3.0, assertNotNull(player.loop).startSeconds, 1e-9)
        assertEquals(6.0, assertNotNull(player.loop).endSeconds, 1e-9)
        assertEquals(3, player.update())
    }

    @Test
    fun manual_jump_without_a_playable_span_does_not_move_the_clock() {
        val plan = pagePlan()
        val (player, audio) = loadedPagePlayer()
        assertTrue(startReaderPlayback(player, plan, TWO_PAGE_CURSORS, 1, ReaderLoopMode.OFF, 1.0))
        audio.setPosition(4.0)
        assertFalse(
            seekReaderPlaybackToPage(player, plan, TWO_PAGE_CURSORS, 9, ReaderLoopMode.OFF, 1.0),
            "空页不应假装已经定位成功",
        )
        assertEquals(4.0, audio.positionSeconds, 1e-9, "失败时不能改时钟")
        assertEquals(PlaybackState.PLAYING, player.state, "暂停由调用方决定，这里不偷偷改状态")
    }

    @Test
    fun page_without_events_cannot_offer_a_page_span() {
        val plan = pagePlan()
        assertNull(pagePlaybackSpan(plan, TWO_PAGE_CURSORS, 9))
        val (player, audio) = loadedPagePlayer()
        applyReaderPlaybackSettings(player, plan, TWO_PAGE_CURSORS, 9, ReaderLoopMode.PAGE, 1.0)
        assertNull(player.loop)
        assertTrue(startReaderPlayback(player, plan, TWO_PAGE_CURSORS, 9, ReaderLoopMode.PAGE, 1.0))
        assertEquals(0.0, audio.positionSeconds, 1e-9, "没有可播区间的页退回不循环，不改当前位置")
        assertTrue(player.isPlaying)
    }

    @Test
    fun whole_loop_wrap_back_to_first_page_is_not_swallowed_as_start_jitter() {
        val lastPageSpan = PagePlaybackSpan(261.0, 274.0)
        // 末页整曲循环绕回 0 秒：新页是第 1 页，离末页起点 261 秒很远，必须跟去第 1 页。
        assertTrue(
            readerPlaybackShouldFollowPage(0, 10, lastPageSpan, 0.0),
            "整曲循环绕回曲首不能被起播抖动规则吞掉",
        )
        // 正常向后翻页、带反复的向后跳页也都要接受。
        assertTrue(readerPlaybackShouldFollowPage(1, 0, PagePlaybackSpan(0.0, 3.0), 3.01))
        assertTrue(readerPlaybackShouldFollowPage(2, 4, PagePlaybackSpan(71.0, 127.0), 40.2))
        // 起播瞬间 AVAudioPlayer 回报的目标前约 30 ms 仍应忽略。
        assertFalse(readerPlaybackShouldFollowPage(0, 1, PagePlaybackSpan(3.0, 6.0), 2.97))
        assertFalse(readerPlaybackShouldFollowPage(0, 1, PagePlaybackSpan(3.0, 6.0), 3.0 - 0.14))
        // 同页不需要改状态。
        assertFalse(readerPlaybackShouldFollowPage(1, 1, PagePlaybackSpan(3.0, 6.0), 3.5))
    }
}
