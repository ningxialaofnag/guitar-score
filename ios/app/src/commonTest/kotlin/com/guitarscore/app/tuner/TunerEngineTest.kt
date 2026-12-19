package com.guitarscore.app.tuner

import com.guitarscore.app.audio.CaptureStatus
import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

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

    @Test
    fun `manual lock and reference pitch take effect on live engine reads`() {
        val capture = ManualCapture()
        val engine = TunerEngine(platform = capture)
        engine.start()
        capture.feed(48_000, 196.0, 0.9)
        var reading = assertNotNull(engine.snapshot().reading, "自动识别应先找到 G3")
        assertEquals(3, reading.target.number)
        assertTrue(reading.automatic)

        // 不重启麦克风，直接锁到 4 弦：之后的 196 Hz 必须按 D3 判，而不是自动跳回 G3。
        engine.setTarget(4)
        capture.feed(48_000, 196.0, 0.9)
        reading = assertNotNull(engine.snapshot().reading, "锁到 4 弦后仍应有读数")
        assertEquals(4, reading.target.number)
        assertFalse(reading.automatic)
        assertEquals(
            centsBetween(196.0, StandardTuning.byNumber.getValue(4).frequencyHz),
            reading.cents,
            3.0,
        )

        // 参考音高 440 → 442：频率输入没变，音分应与新参考一致，目标仍锁在 4 弦。
        engine.setReferenceA4Hz(442)
        capture.feed(48_000, 196.0, 0.9)
        reading = assertNotNull(engine.snapshot().reading)
        assertEquals(4, reading.target.number)
        assertEquals(442.0, reading.referenceA4Hz)
        assertEquals(
            centsBetween(196.0, StandardTuning.byNumber.getValue(4).frequencyAt(442.0)),
            reading.cents,
            3.0,
        )

        // 改锁 3 弦：442 下的 196 Hz 是 G3，应读成约 -8 音分而不是准了。
        engine.setTarget(3)
        capture.feed(48_000, 196.0, 0.9)
        reading = assertNotNull(engine.snapshot().reading)
        assertEquals(3, reading.target.number)
        assertTrue(abs(reading.cents + 7.85) < 3.0, "应为 −8 音分左右，实际 ${reading.cents}")
        engine.stop()
    }

    @Test
    fun `drop d tuning changes auto targets and keeps locked string number across tuning`() {
        val capture = ManualCapture()
        val engine = TunerEngine(platform = capture)
        engine.start()
        engine.setTuning(TunerTuning.DropD)
        capture.feed(48_000, 73.42, 1.2)
        var reading = assertNotNull(engine.snapshot().reading, "Drop D 的六弦 D2 未检出")
        assertEquals(6, reading.target.number)
        assertEquals("D2", reading.target.label)
        assertTrue(reading.automatic)
        assertEquals(0.0, reading.cents, 3.0)
        assertTrue(reading.inTune, "Drop D 的 D2 应判准，实际 ${reading.cents} 音分")

        // 锁定六弦后换回标准定弦：仍锁六弦，但目标从 D2 换成 E2，不把旧 D2 当准音。
        engine.setTarget(6)
        engine.setTuning(TunerTuning.Standard)
        capture.feed(48_000, 82.41, 1.2)
        reading = assertNotNull(engine.snapshot().reading, "切换标准定弦后 E2 未检出")
        assertEquals(6, reading.target.number)
        assertEquals("E2", reading.target.label)
        assertFalse(reading.automatic)
        assertEquals(0.0, reading.cents, 3.0)
        assertTrue(reading.inTune)
        engine.stop()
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

    /** 可以在 start 之后分次喂 PCM 的测试采集器：模拟用户调音中途改锁弦/参考音高。 */
    private class ManualCapture : PlatformAudioCapture {
        override val platformName: String = "manual"
        override val estimatedLatencyMillis: Double? = null
        private var callback: ((CapturedPcmBlock) -> Unit)? = null

        override fun start(
            config: AudioCaptureConfig,
            onBlock: (CapturedPcmBlock) -> Unit,
            onError: (String) -> Unit,
        ): Boolean {
            callback = onBlock
            return true
        }

        override fun stop() {
            callback = null
        }

        fun feed(sampleRateHz: Int, frequencyHz: Double, seconds: Double) {
            val onBlock = checkNotNull(callback) { "capture 尚未 start" }
            val total = (seconds * sampleRateHz).toInt()
            var produced = 0
            while (produced < total) {
                val count = minOf(512, total - produced)
                val block = FloatArray(count) { i ->
                    val t = (produced + i).toDouble() / sampleRateHz
                    (0.35 * sin(2.0 * PI * frequencyHz * t)).toFloat()
                }
                onBlock(
                    CapturedPcmBlock(
                        samples = block,
                        sampleRateHz = sampleRateHz,
                        channelCount = 1,
                        startTimeSeconds = produced.toDouble() / sampleRateHz,
                    ),
                )
                produced += count
            }
        }
    }
}
