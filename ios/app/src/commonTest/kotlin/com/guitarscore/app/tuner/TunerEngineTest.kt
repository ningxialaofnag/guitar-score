package com.guitarscore.app.tuner

import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * 调音器引擎的采样率回归（T-0303）。
 *
 * 48 kHz 是 iPad 真机的实际输入采样率（44.1 kHz 只是 preferred）；90 ms × 48 kHz 为
 * 4320 个样本，曾触发 PitchDetector 固定 4096 FFT 的守卫而完全无读数。这里走完整的
 * TunerEngine 管线（采集块 → AudioPipeline → PitchDetector → TunerCore），不依赖
 * 外部真实录音语料，CI/G0 每次都会跑。
 */
class TunerEngineTest {

    @Test
    fun `detects open G3 at 48 kHz through the engine`() {
        val engine = TunerEngine(platform = SegmentedCapture(listOf(Segment(48_000, 0.8, 196.0))))
        engine.start()
        val snapshot = engine.snapshot()
        engine.stop()

        assertEquals(CaptureStatus.RUNNING, snapshot.status)
        assertEquals(48_000, snapshot.sampleRateHz)
        val reading = assertNotNull(snapshot.reading, "48 kHz 的 G3 未检出")
        assertEquals(3, reading.target.number)
        assertEquals("G3", reading.noteName)
        assertEquals(0.0, centsBetween(reading.frequencyHz, 196.0), 5.0)
    }

    @Test
    fun `rebuilds the analysis chain when the sample rate changes mid-capture`() {
        val engine = TunerEngine(
            platform = SegmentedCapture(
                listOf(
                    Segment(48_000, 0.8, 196.0),
                    Segment(44_100, 0.8, 196.0),
                ),
            ),
        )
        engine.start()
        val snapshot = engine.snapshot()
        engine.stop()

        assertEquals(44_100, snapshot.sampleRateHz)
        val reading = assertNotNull(snapshot.reading, "采样率切换后 44.1 kHz 的 G3 未检出")
        assertEquals(3, reading.target.number)
        assertEquals("G3", reading.noteName)
        assertEquals(0.0, centsBetween(reading.frequencyHz, 196.0), 5.0)
    }

    private data class Segment(val sampleRateHz: Int, val seconds: Double, val frequencyHz: Double)

    /** 同步送出若干段不同采样率的连续正弦波；不需要线程。 */
    private class SegmentedCapture(private val segments: List<Segment>) : PlatformAudioCapture {
        override val platformName: String = "scripted"
        override val estimatedLatencyMillis: Double? = null

        override fun start(
            config: AudioCaptureConfig,
            onBlock: (CapturedPcmBlock) -> Unit,
            onError: (String) -> Unit,
        ): Boolean {
            for (segment in segments) {
                val rate = segment.sampleRateHz
                val total = (segment.seconds * rate).toInt()
                var produced = 0
                while (produced < total) {
                    val count = minOf(512, total - produced)
                    val block = FloatArray(count) { i ->
                        val t = (produced + i).toDouble() / rate
                        (0.35 * sin(2.0 * PI * segment.frequencyHz * t)).toFloat()
                    }
                    onBlock(
                        CapturedPcmBlock(
                            samples = block,
                            sampleRateHz = rate,
                            channelCount = 1,
                            startTimeSeconds = produced.toDouble() / rate,
                        ),
                    )
                    produced += count
                }
            }
            return true
        }

        override fun stop() = Unit
    }
}
