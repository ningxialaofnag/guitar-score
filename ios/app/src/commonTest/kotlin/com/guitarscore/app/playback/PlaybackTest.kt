package com.guitarscore.app.playback

import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.ScoreDocumentBuilder
import com.guitarscore.app.readBundledAsset
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.math.abs
import kotlin.time.TimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 测试用音频桩：位置完全由测试手动推进/定位，不依赖平台音频。 */
private class FakePlaybackAudio : PlaybackAudio {
    var loaded = false
    var paused = true
    var position = 0.0
    var length = 0.0
    var rateValue = 1.0
    var playCalls = 0

    override val isLoaded: Boolean get() = loaded
    override val positionSeconds: Double get() = position
    override val durationSeconds: Double get() = length
    override val isPlaying: Boolean get() = loaded && !paused

    override var rate: Double
        get() = rateValue
        set(value) {
            rateValue = value
        }

    override fun loadWav(bytes: ByteArray): Boolean {
        loaded = bytes.isNotEmpty()
        return loaded
    }

    override fun play(): Boolean {
        if (!loaded) return false
        paused = false
        playCalls += 1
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

    /** 模拟墙上时钟走 [wallSeconds] 秒：音频位置按当前速率前进。 */
    fun advanceWall(wallSeconds: Double) {
        if (paused) return
        position = (position + wallSeconds * rateValue).coerceAtMost(length)
    }
}

private fun planOf(vararg onsets: Double, total: Double = 10.0, duration: Double = 0.4): PlaybackPlan =
    PlaybackPlan(
        events = onsets.mapIndexed { index, onset ->
            PlaybackEvent(
                linearIndex = index,
                scoreMeasureIndex = index,
                voiceIndex = 0,
                passNumber = 1,
                onsetSeconds = onset,
                durationSeconds = duration,
                pitchMidi = 64 + index,
                isRest = false,
            )
        },
        totalSeconds = total,
    )

class PlaybackPlanTest {

    @Test
    fun plan_is_built_from_real_score_with_expanded_timeline() {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)
        val plan = PlaybackPlanBuilder.build(score, timeline)

        assertEquals(timeline.events.size, plan.events.size, "每条时间轴事件都应有播放时间")
        assertEquals(0.0, plan.events.first().onsetSeconds, 1e-9)
        assertEquals((0 until timeline.events.size).toSet(), plan.events.map { it.linearIndex }.toSet(), "线性序号必须一条不少")
        var previous = 0.0
        for (event in plan.events) {
            assertTrue(event.onsetSeconds >= previous, "起点必须单调不减")
            previous = event.onsetSeconds
        }
        assertTrue(plan.totalSeconds > 10.0, "16 小节练习曲不可能短于 10 秒：${plan.totalSeconds}")
        // 黄金集 Sor Op.60 No.1：4/4、76 BPM、16 小节 = 64 拍 = 64*60/76 秒
        val expected = 64.0 * 60.0 / 76.0
        assertTrue(abs(plan.totalSeconds - expected) < 0.2, "速度积分总时长应约 $expected，实际 ${plan.totalSeconds}")
    }

    @Test
    fun cursor_page_and_system_point_at_the_printed_position_for_every_event() {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        val document = ScoreDocumentBuilder.build(entry, bytes)
        assertEquals(document.timelineEventCount, document.playback.events.size)
        assertEquals(document.timelineEventCount, document.cursorPages.size)
        assertEquals(document.timelineEventCount, document.cursorSystems.size)
        for (event in document.playback.events) {
            val page = document.cursorPageOf(event.linearIndex)
            val systemIndex = document.cursorSystemOf(event.linearIndex)
            assertNotNull(page)
            assertNotNull(systemIndex)
            val system = document.layout.system(systemIndex)
            assertTrue(event.scoreMeasureIndex in system.measure_span.from..system.measure_span.to,
                "线性事件 ${event.linearIndex} 来自小节 ${event.scoreMeasureIndex}，却指向了行 ${system.measure_span}")
            assertEquals(page, system.page_index)
            val x = document.layout.eventX(event.linearIndex)
            assertTrue(system.event_x.any { kotlin.math.abs(it - x) < 1e-9 },
                "eventX(${event.linearIndex}) 必须落在该行印出的列里")
        }
    }

    @Test
    fun plan_and_synthesis_fit_background_preparation_budget() {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        val timeline = ScoreSemantics.expand(score)

        repeat(5) { PlaybackPlanBuilder.build(score, timeline) } // 预热
        var planMs = 0.0
        var plan = PlaybackPlan(emptyList(), 0.0)
        repeat(20) {
            val started = TimeSource.Monotonic.markNow()
            plan = PlaybackPlanBuilder.build(score, timeline)
            planMs += started.elapsedNow().inWholeMicroseconds / 1000.0
        }
        planMs /= 20.0

        val synthStart = TimeSource.Monotonic.markNow()
        val wav = PlaybackAudioSynth.synthesizeWav(plan)
        val synthMs = synthStart.elapsedNow().inWholeMicroseconds / 1000.0
        println("PERF playback plan avg=${planMs}ms synth=${synthMs}ms wav=${wav.size}B")

        assertTrue(planMs < 200.0, "播放计划构建应在 200ms 内，实际 $planMs")
        assertTrue(synthMs < 5_000.0, "整首合成应在 5s 内，实际 $synthMs")
    }

    @Test
    fun repeats_produce_multiple_passes_with_their_own_onsets() {
        val score = MusicXmlScoreParser().parse(
            REPEAT_XML.encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val timeline = ScoreSemantics.expand(score)
        val plan = PlaybackPlanBuilder.build(score, timeline)
        // 2 小节各 4/4，整段反复一次、60 BPM → 4 遍 × 4 秒 = 16 秒
        assertEquals(4, plan.events.size, "两个小节各奏两遍")
        assertEquals(16.0, plan.totalSeconds, 1e-6)
        assertEquals(listOf(0.0, 4.0, 8.0, 12.0), plan.events.map { round(it.onsetSeconds) })
        assertEquals(listOf(1, 1, 2, 2), plan.events.map { it.passNumber })
    }

    @Test
    fun cursor_uses_audio_time_and_takes_highest_linear_index_of_chord() {
        val plan = PlaybackPlan(
            events = listOf(
                PlaybackEvent(0, 0, 0, 1, 0.0, 0.5, 60, false),
                PlaybackEvent(1, 0, 0, 1, 0.0, 0.5, 64, false), // 同 onset 的和弦
                PlaybackEvent(2, 1, 0, 1, 1.0, 0.5, 67, false),
                PlaybackEvent(3, 2, 0, 1, 2.5, 0.5, null, true),
            ),
            totalSeconds = 4.0,
        )
        assertEquals(0, plan.cursorLinearIndexAt(-1.0), "第一条之前停在首事件")
        assertEquals(1, plan.cursorLinearIndexAt(0.0))
        assertEquals(1, plan.cursorLinearIndexAt(0.999))
        assertEquals(2, plan.cursorLinearIndexAt(1.0))
        assertEquals(2, plan.cursorLinearIndexAt(2.499))
        assertEquals(3, plan.cursorLinearIndexAt(2.5), "休止也要推进光标")
        assertEquals(3, plan.cursorLinearIndexAt(99.0))
        assertEquals(1.0, plan.onsetSecondsOf(2))
        assertEquals(null, plan.onsetSecondsOf(99))
    }

    @Test
    fun empty_plan_cursor_is_minus_one() {
        val plan = PlaybackPlan(emptyList(), 0.0)
        assertEquals(-1, plan.cursorLinearIndexAt(1.0))
    }

    @Test
    fun cursor_change_is_observed_within_sixteen_ms_of_onset() {
        val plan = planOf(0.0, 1.0, 2.0, total = 3.0)
        val audio = FakePlaybackAudio().apply { length = 3.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        assertTrue(player.start())

        // 16 ms 一帧：0.992 s 时还在第 0 条，1.008 s 时已经到第 1 条。
        audio.position = 0.992
        val before = player.update()
        audio.position = 1.008
        val after = player.update()
        assertEquals(0, before)
        assertEquals(1, after)
        assertEquals(1, player.cursorLinearIndex())

        // 换一个 8 ms 的帧网格同样在 16 ms 内看到切换
        audio.position = 1.0
        assertEquals(1, player.update())
        assertTrue(plan.cursorLinearIndexAt(1.008) == 1)
    }

    private fun round(value: Double): Double = (value * 1_000_000.0).toLong() / 1_000_000.0
}

class PlaybackPlayerTest {

    @Test
    fun pause_holds_cursor_and_resume_continues_from_audio_clock() {
        val plan = planOf(0.0, 1.0, 2.0, total = 4.0)
        val audio = FakePlaybackAudio().apply { length = 4.0 }
        val player = PlaybackPlayer(plan, audio)
        assertFalse(player.start(), "未装音频不能播")
        assertTrue(player.loadWav(byteArrayOf(1, 2, 3)))
        assertEquals(PlaybackState.READY, player.state)
        assertTrue(player.start())
        assertEquals(PlaybackState.PLAYING, player.state)

        audio.advanceWall(1.2)
        assertEquals(1, player.update())
        player.pause()
        assertEquals(PlaybackState.PAUSED, player.state)
        audio.advanceWall(10.0)
        assertEquals(1, player.update(), "暂停时音频时钟不走，光标也不能走")

        assertTrue(player.start())
        assertEquals(PlaybackState.PLAYING, player.state)
        audio.advanceWall(0.8)
        assertEquals(1.2 + 0.8, audio.positionSeconds, 1e-9)
        assertEquals(2, player.update())
    }

    @Test
    fun reach_end_stops_and_restart_begins_from_zero() {
        val plan = planOf(0.0, 1.0, 2.0, total = 3.0)
        val audio = FakePlaybackAudio().apply { length = 3.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        assertTrue(player.start())
        audio.position = 3.0
        assertEquals(2, player.update())
        assertEquals(PlaybackState.ENDED, player.state)
        assertTrue(audio.paused)

        assertTrue(player.start(), "结束后再按播放应从零重播")
        assertEquals(0.0, audio.positionSeconds, 1e-9)
        assertEquals(PlaybackState.PLAYING, player.state)
    }

    @Test
    fun seek_to_linear_index_aligns_audio_and_cursor() {
        val plan = planOf(0.0, 1.0, 2.5, total = 4.0)
        val audio = FakePlaybackAudio().apply { length = 4.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        player.seekToLinearIndex(2)
        assertEquals(2.5, audio.positionSeconds, 1e-9)
        assertEquals(2, player.cursorLinearIndex())
        player.seekTo(99.0)
        assertEquals(4.0, audio.positionSeconds, 1e-9)
        player.seekTo(-1.0)
        assertEquals(0.0, audio.positionSeconds, 1e-9)
    }

    @Test
    fun loop_wraps_and_speeds_up_until_cap() {
        val plan = planOf(0.0, 1.0, 2.0, total = 4.0)
        val audio = FakePlaybackAudio().apply { length = 4.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        player.setLoop(PlaybackLoop(0.0, 2.0), speedUpStep = 0.5, speedUpMaxRate = 1.5)
        player.setRate(0.75)
        assertTrue(player.start())

        audio.position = 2.0
        player.update()
        assertEquals(0.0, audio.positionSeconds, 1e-9, "到循环终点立刻回到起点")
        assertEquals(1, player.loopCount)
        assertEquals(1.25, player.rate, 1e-9)
        assertEquals(1.25, audio.rateValue, 1e-9)

        audio.position = 2.0
        player.update()
        assertEquals(1.5, player.rate, 1e-9)
        audio.position = 2.0
        player.update()
        assertEquals(1.5, player.rate, 1e-9, "封顶后不再加速")
        assertEquals(3, player.loopCount)
    }

    @Test
    fun loop_restarts_the_platform_player_after_it_stops_at_the_wave_end() {
        val plan = planOf(0.0, 1.0, 2.0, total = 4.0)
        val audio = FakePlaybackAudio().apply { length = 4.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        player.setLoop(PlaybackLoop(1.0, 2.0), speedUpStep = 0.25, speedUpMaxRate = 2.0)
        assertTrue(player.start())
        assertEquals(1, audio.playCalls)

        // 模拟真实 AVAudioPlayer / MediaPlayer 到 WAV 末尾：底层自己停了，位置报回 0。
        audio.position = 0.0
        audio.paused = true
        player.update()
        assertEquals(1, player.loopCount, "底层停掉也算绕回")
        assertEquals(1.0, audio.positionSeconds, 1e-9)
        assertFalse(audio.paused, "必须重新 play，不能只 seek")
        assertEquals(2, audio.playCalls)
        assertEquals(PlaybackState.PLAYING, player.state)
        assertEquals(1.25, player.rate, 1e-9)
    }

    @Test
    fun slow_rate_changes_audio_clock_speed_not_cursor_mapping() {
        val plan = planOf(0.0, 1.0, 2.0, total = 4.0)
        val audio = FakePlaybackAudio().apply { length = 4.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        player.setRate(0.5)
        assertTrue(player.start())
        audio.advanceWall(1.0)
        assertEquals(0.5, audio.positionSeconds, 1e-9, "半速 1 秒只走原速 0.5 秒")
        assertEquals(0, player.update(), "光标跟的是音频位置")
        audio.advanceWall(1.0)
        assertEquals(1.0, audio.positionSeconds, 1e-9)
        assertEquals(1, player.update())
    }

    @Test
    fun ten_minutes_of_frame_callbacks_do_not_accumulate_cursor_drift() {
        val plan = PlaybackPlan(
            events = (0 until 600).map { index ->
                PlaybackEvent(
                    linearIndex = index,
                    scoreMeasureIndex = index / 10,
                    voiceIndex = 0,
                    passNumber = 1,
                    onsetSeconds = index * 1.0,
                    durationSeconds = 0.5,
                    pitchMidi = 60 + index % 12,
                    isRest = false,
                )
            },
            totalSeconds = 605.0,
        )
        val audio = FakePlaybackAudio().apply { length = 605.0 }
        val player = PlaybackPlayer(plan, audio)
        assertTrue(player.loadWav(byteArrayOf(1)))
        assertTrue(player.start())
        repeat(600 * 60) {
            audio.advanceWall(1.0 / 60.0)
            player.update()
        }
        val cursor = player.cursorLinearIndex()
        val expected = plan.cursorLinearIndexAt(audio.positionSeconds)
        assertEquals(expected, cursor)
        assertEquals(600 * 60, (audio.positionSeconds * 60.0 + 0.5).toInt())
        assertTrue((0 until 600).any { it * 1.0 <= audio.positionSeconds && audio.positionSeconds < (it + 1) * 1.0 })
    }
}

class PlaybackAudioSynthTest {

    @Test
    fun empty_plan_is_a_valid_empty_wav() {
        val wav = PlaybackAudioSynth.synthesizeWav(PlaybackPlan(emptyList(), 0.0))
        assertEquals(44, wav.size)
        assertEquals("RIFF", ascii(wav, 0, 4))
        assertEquals("WAVE", ascii(wav, 8, 4))
        assertEquals(0, intLe(wav, 40))
    }

    @Test
    fun wav_header_and_payload_size_are_consistent() {
        val plan = planOf(0.0, 0.25, total = 0.5, duration = 0.2)
        val wav = PlaybackAudioSynth.synthesizeWav(plan)
        val samples = PlaybackAudioSynth.secondsToSamples(0.5)
        assertEquals(44 + samples * 2, wav.size)
        assertEquals("RIFF", ascii(wav, 0, 4))
        assertEquals("WAVE", ascii(wav, 8, 4))
        assertEquals("fmt ", ascii(wav, 12, 4))
        assertEquals("data", ascii(wav, 36, 4))
        assertEquals(1, shortLe(wav, 20), "PCM")
        assertEquals(1, shortLe(wav, 22), "单声道")
        assertEquals(PlaybackAudioSynth.SAMPLE_RATE, intLe(wav, 24))
        assertEquals(16, shortLe(wav, 34))
        assertEquals(wav.size - 44, intLe(wav, 40))
        assertEquals(wav.size - 8, intLe(wav, 4))
    }

    @Test
    fun notes_make_sound_rests_are_silent_and_output_is_deterministic() {
        val notes = planOf(0.0, 0.5, total = 1.0, duration = 0.4)
        val wavA = PlaybackAudioSynth.synthesizeWav(notes)
        val wavB = PlaybackAudioSynth.synthesizeWav(notes)
        assertTrue(wavA.contentEquals(wavB), "同输入必须逐字节确定")
        assertTrue(wavA.drop(44).any { it.toInt() != 0 }, "有音符就必须有非零采样")

        val restsOnly = PlaybackPlan(
            events = listOf(
                PlaybackEvent(0, 0, 0, 1, 0.0, 0.5, null, true),
                PlaybackEvent(1, 0, 0, 1, 0.5, 0.5, null, true),
            ),
            totalSeconds = 1.0,
        )
        val silent = PlaybackAudioSynth.synthesizeWav(restsOnly)
        assertTrue(silent.drop(44).all { it.toInt() == 0 }, "只有休止符时必须完全静音")
    }

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String =
        bytes.copyOfRange(offset, offset + length).decodeToString()

    private fun intLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun shortLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}

private val REPEAT_XML = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list>
    <score-part id="P1">
      <part-name>Guitar</part-name>
      <score-instrument id="P1-I1"><instrument-name>classical_guitar</instrument-name></score-instrument>
    </score-part>
  </part-list>
  <part id="P1">
    <measure number="1">
      <attributes>
        <divisions>1</divisions>
        <key><fifths>0</fifths><mode>major</mode></key>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
      <direction placement="above">
        <direction-type>
          <metronome><beat-unit>quarter</beat-unit><per-minute>60</per-minute></metronome>
        </direction-type>
      </direction>
      <barline location="left"><repeat direction="forward"/></barline>
      <note>
        <pitch><step>E</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
    </measure>
    <measure number="2">
      <note>
        <pitch><step>G</step><octave>4</octave></pitch>
        <duration>4</duration>
        <voice>1</voice>
        <type>whole</type>
      </note>
      <barline location="right"><repeat direction="backward"/></barline>
    </measure>
  </part>
</score-partwise>
""".trimIndent()
