package com.guitarscore.app.audio

import com.guitarscore.contract.PcmChunk
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlin.test.Test
import kotlin.test.assertEquals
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

    private class FakePlatform(
        private val startResult: Boolean = true,
    ) : PlatformAudioCapture {
        override val platformName: String = "fake"
        override val estimatedLatencyMillis: Double? = 12.0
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

        fun emit(samples: FloatArray, channels: Int = 1, dropped: Long = 0) {
            onBlock?.invoke(
                CapturedPcmBlock(
                    samples = samples,
                    sampleRateHz = 44_100,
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
