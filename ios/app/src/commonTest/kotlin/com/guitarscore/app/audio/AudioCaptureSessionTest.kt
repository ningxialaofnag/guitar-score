package com.guitarscore.app.audio

import com.guitarscore.contract.PcmChunk
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioCaptureSessionTest {

    @Test
    fun `starts in STARTING and becomes RUNNING after the first block`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        assertEquals(CaptureStatus.IDLE, session.snapshot().status)

        session.start()
        assertEquals(CaptureStatus.STARTING, session.snapshot().status)
        assertTrue(platform.started)

        platform.emit(FloatArray(512) { 0.1f })
        val snap = session.snapshot()
        assertEquals(CaptureStatus.RUNNING, snap.status)
        assertEquals(44_100, snap.sampleRateHz)
        assertEquals(512, snap.frameSizeSamples)
        assertEquals(1L, snap.blocks)
        assertEquals(1L, snap.chunks)
        assertEquals(512L, snap.samplesReceived)
        assertNull(snap.message)
    }

    @Test
    fun `measured capture latency is copied into the snapshot`() {
        val platform = FakePlatform()
        val latency = MeasuredCaptureLatency(
            lastMillis = 12.5,
            avgMillis = 11.0,
            minMillis = 9.0,
            maxMillis = 13.0,
            samples = 8,
        )
        platform.measured = latency
        val session = AudioCaptureSession(platform)
        session.start()
        platform.emit(FloatArray(512) { 0.1f })

        assertEquals(latency, session.snapshot().measuredLatency)
    }

    @Test
    fun `stereo block counts frames not floats and emits a mono chunk`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform, AudioCaptureConfig(noiseSuppression = false))
        val chunks = mutableListOf<PcmChunk>()
        session.setChunkListener { chunks += it }
        session.start()
        platform.emit(FloatArray(1024) { 0.2f }, channels = 2)

        val snap = session.snapshot()
        assertEquals(512L, snap.samplesReceived)
        assertEquals(1, chunks.size)
        assertEquals(1, chunks[0].channel_count)
        assertEquals(0.2f, chunks[0].samples[0])
    }

    @Test
    fun `actual platform block frames are reported separately from configured frame size`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        session.start()
        platform.emit(FloatArray(4800) { 0.05f })
        platform.emit(FloatArray(512) { 0.05f })
        platform.emit(FloatArray(512) { 0.05f })

        val snap = session.snapshot()
        // 内部重分块配置仍是 512，但平台实际交付 4800 帧的块时如实记录，不拿配置值充数。
        assertEquals(512, snap.frameSizeSamples)
        assertEquals(512, snap.lastBlockFrames)
        assertEquals(512, snap.minBlockFrames)
        assertEquals(4800, snap.maxBlockFrames)
        assertEquals(3L, snap.blocks)
        assertEquals(5824L, snap.samplesReceived)
    }

    @Test
    fun `platform errors surface without throwing`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        session.start()
        platform.fail("麦克风权限被拒绝")
        assertEquals(CaptureStatus.ERROR, session.snapshot().status)
        assertEquals("麦克风权限被拒绝", session.snapshot().message)
    }

    @Test
    fun `start returning false is an error state`() {
        val platform = FakePlatform(startResult = false)
        val session = AudioCaptureSession(platform)
        session.start()
        assertEquals(CaptureStatus.ERROR, session.snapshot().status)
        assertTrue(session.snapshot().message.orEmpty().isNotEmpty())
    }

    @Test
    fun `stop returns to IDLE and clears the pipeline`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        session.start()
        platform.emit(FloatArray(512))
        session.stop()
        assertEquals(CaptureStatus.IDLE, session.snapshot().status)
        assertTrue(platform.stopped)
    }

    @Test
    fun `empty or invalid blocks are ignored`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        session.start()
        platform.emit(FloatArray(0))
        assertEquals(CaptureStatus.STARTING, session.snapshot().status)
        session.stop()
    }

    @Test
    fun `dropped samples are reported separately`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        session.start()
        platform.emit(FloatArray(512), dropped = 128)
        assertEquals(128L, session.snapshot().droppedSamples)
    }

    @Test
    fun `onset detector runs on chunks and publishes a snapshot`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform, AudioCaptureConfig(noiseSuppression = false))
        session.start()

        // 10 块静音让自适应阈值暖机，再给 20 块 440 Hz 正弦（相位连续）。
        repeat(10) { platform.emit(FloatArray(512)) }
        var sample = 0L
        repeat(20) {
            val block = FloatArray(512) { i ->
                val t = (sample + i).toDouble() / 44_100.0
                (0.5 * sin(2.0 * PI * 440.0 * t)).toFloat()
            }
            sample += 512
            platform.emit(block)
        }

        val snap = session.snapshot()
        assertEquals(CaptureStatus.RUNNING, snap.status)
        assertTrue(snap.onsets >= 1, "应在正弦开始时检出至少一条起音，实际 ${snap.onsets}")
        val at = assertNotNull(snap.lastOnsetSeconds)
        assertTrue(at in 0.1..0.2, "起音时刻 $at 应落在 0.116 s 附近")
        assertTrue(assertNotNull(snap.lastOnsetConfidence) > 0.6)
        assertTrue(assertNotNull(snap.lastOnsetStrength) > 0.0)
        assertTrue(snap.onsetDspAvgMillis >= 0.0)
    }

    @Test
    fun `pitch is analysed after each onset and published in the snapshot`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform, AudioCaptureConfig(noiseSuppression = false))
        session.start()

        // 10 块静音暖机 + 40 块 440 Hz（相位连续，共 0.46 s），让起音后的取窗凑满。
        repeat(10) { platform.emit(FloatArray(512)) }
        var sample = 0L
        repeat(40) {
            val block = FloatArray(512) { i ->
                val t = (sample + i).toDouble() / 44_100.0
                (0.5 * sin(2.0 * PI * 440.0 * t)).toFloat()
            }
            sample += 512
            platform.emit(block)
        }

        val snap = session.snapshot()
        assertEquals(CaptureStatus.RUNNING, snap.status)
        assertTrue(snap.onsets >= 1, "应有起音，实际 ${snap.onsets}")
        assertTrue(snap.pitches >= 1, "起音后应完成至少一次音高分析，实际 ${snap.pitches}")
        assertEquals(69, snap.lastPitchMidi, "440 Hz 应判 A4(MIDI 69)")
        val at = assertNotNull(snap.lastPitchTimeSeconds)
        // 起音 ≈0.116 s + 30 ms settle ⇒ 窗起点 ≈0.146 s。
        assertTrue(at in 0.13..0.18, "取窗起点 $at 应落在起音后 30 ms 附近")
        assertTrue(assertNotNull(snap.lastPitchFrequencyHz) in 430.0..450.0)
        assertTrue(kotlin.math.abs(assertNotNull(snap.lastPitchCents)) <= 5.0)
        assertTrue(assertNotNull(snap.lastPitchConfidence) > 0.6)
        assertEquals("probabilistic_yin/1.0", snap.lastPitchAlgorithm)
        assertEquals(0L, snap.droppedPitchWindows)
        assertTrue(snap.pitchDspAvgMillis >= 0.0)
        assertTrue(snap.pitchDspMaxMillis >= snap.pitchDspAvgMillis)
    }

    @Test
    fun `silence never publishes a pitch`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform)
        session.start()
        repeat(30) { platform.emit(FloatArray(512)) }
        val snap = session.snapshot()
        assertEquals(0L, snap.onsets)
        assertEquals(0L, snap.pitches)
        assertNull(snap.lastPitchMidi)
    }

    @Test
    fun `sample rate change mid-session rebuilds chunking and pitch analysis`() {
        val platform = FakePlatform()
        val session = AudioCaptureSession(platform, AudioCaptureConfig(noiseSuppression = false))
        val chunkRates = mutableListOf<Int>()
        session.setChunkListener { chunkRates += it.sample_rate_hz }
        session.start()

        emitTone(platform, 44_100)
        assertEquals(44_100, session.snapshot().sampleRateHz)
        assertEquals(69, session.snapshot().lastPitchMidi, "44.1 kHz 的 440 Hz 应判 A4")

        // 中途切到 48 kHz：旧采样率下的分块、起音与音高状态必须一起重建。
        chunkRates.clear()
        emitTone(platform, 48_000)
        val snap = session.snapshot()
        assertEquals(48_000, snap.sampleRateHz)
        assertEquals(69, snap.lastPitchMidi, "采样率切换后 48 kHz 的 440 Hz 仍应判 A4")
        val frequency = assertNotNull(snap.lastPitchFrequencyHz)
        assertTrue(frequency in 430.0..450.0, "采样率切换后测得 ${frequency} Hz，应接近 440 Hz")
        assertEquals(listOf(48_000), chunkRates.distinct(), "切换后分块应按 48 kHz 重建")
    }

    private fun emitTone(platform: FakePlatform, sampleRateHz: Int) {
        // 10 块静音暖机 + 40 块 440 Hz（相位连续，共 0.46 s），让起音后的取窗凑满。
        repeat(10) { platform.emit(FloatArray(512), sampleRateHz = sampleRateHz) }
        var sample = 0L
        repeat(40) {
            val block = FloatArray(512) { i ->
                val t = (sample + i).toDouble() / sampleRateHz
                (0.5 * sin(2.0 * PI * 440.0 * t)).toFloat()
            }
            sample += 512
            platform.emit(block, sampleRateHz = sampleRateHz)
        }
    }

    private class FakePlatform(
        private val startResult: Boolean = true,
    ) : PlatformAudioCapture {
        override val platformName: String = "fake"
        override val estimatedLatencyMillis: Double? = 12.0
        var measured: MeasuredCaptureLatency? = null
        override val measuredCaptureLatency: MeasuredCaptureLatency? get() = measured
        var started = false
        var stopped = false
        private var onBlock: ((CapturedPcmBlock) -> Unit)? = null
        private var onError: ((String) -> Unit)? = null

        override fun start(
            config: AudioCaptureConfig,
            onBlock: (CapturedPcmBlock) -> Unit,
            onError: (String) -> Unit,
        ): Boolean {
            started = true
            this.onBlock = onBlock
            this.onError = onError
            return startResult
        }

        override fun stop() {
            stopped = true
        }

        fun emit(
            samples: FloatArray,
            channels: Int = 1,
            dropped: Long = 0,
            sampleRateHz: Int = 44_100,
        ) {
            onBlock?.invoke(
                CapturedPcmBlock(
                    samples = samples,
                    sampleRateHz = sampleRateHz,
                    channelCount = channels,
                    startTimeSeconds = 0.0,
                    droppedSamples = dropped,
                ),
            )
        }

        fun fail(message: String) {
            onError?.invoke(message)
        }
    }
}
