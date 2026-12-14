package com.guitarscore.core.audio

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioPipelineTest {

    @Test
    fun `interleaved stereo is downmixed and chunked on the stream clock`() {
        val config = AudioCaptureConfig(frameSizeSamples = 4, noiseSuppression = false)
        val pipeline = AudioPipeline(config, sampleRateHz = 1000)
        val stereo = FloatArray(16) { index ->
            if (index % 2 == 0) 0.2f else 0.0f
        }
        val block = CapturedPcmBlock(
            samples = stereo,
            sampleRateHz = 1000,
            channelCount = 2,
            startTimeSeconds = 2.0,
        )
        val output = pipeline.accept(block)
        assertEquals(2, output.chunks.size)
        assertEquals(2.0, output.chunks[0].start_time_seconds, 1e-12)
        assertEquals(2.0 + 4.0 / 1000.0, output.chunks[1].start_time_seconds, 1e-12)
        assertEquals(1000, output.chunks[0].sample_rate_hz)
        assertEquals(1, output.chunks[0].channel_count)
        assertTrue(output.chunks[0].samples.all { it == 0.1f })
        assertTrue(output.dspNanos > 0)
    }

    @Test
    fun `denoising changes a noise block but leaves silence silent`() {
        val config = AudioCaptureConfig(frameSizeSamples = 512)
        val pipeline = AudioPipeline(config, sampleRateHz = 44_100)
        val noise = FloatArray(512) { if (it % 2 == 0) 0.01f else -0.01f }
        val output = pipeline.accept(
            CapturedPcmBlock(noise, 44_100, 1, 0.0),
        )
        assertEquals(1, output.chunks.size)
        val blockRms = kotlin.math.sqrt(output.chunks[0].samples.sumOf { (it * it).toDouble() } / 512)
        assertTrue(blockRms < 0.01, "首个噪声块应已被门压掉一部分，实际 RMS=$blockRms")
        val silent = pipeline.accept(
            CapturedPcmBlock(FloatArray(512), 44_100, 1, 512.0 / 44_100),
        )
        val silentRms = kotlin.math.sqrt(silent.chunks[0].samples.sumOf { (it * it).toDouble() } / 512)
        assertTrue(silentRms < 1e-3, "静音块只允许滤波器残响，实际 RMS=$silentRms")
    }

    @Test
    fun `chunk timestamps follow sample count not wall clock`() {
        val pipeline = AudioPipeline(AudioCaptureConfig(frameSizeSamples = 256), sampleRateHz = 48_000)
        val sine = FloatArray(256) {
            (0.2 * sin(2.0 * PI * 220.0 * it / 48_000.0)).toFloat()
        }
        val first = pipeline.accept(CapturedPcmBlock(sine, 48_000, 1, 0.0))
        val second = pipeline.accept(CapturedPcmBlock(sine, 48_000, 1, 0.111))
        assertEquals(0.0, first.chunks[0].start_time_seconds, 1e-12)
        assertEquals(256.0 / 48_000.0, second.chunks[0].start_time_seconds, 1e-12)
    }
}

class AudioPipelineBudgetTest {

    @Test
    fun `dsp stays far inside the 20 ms capture budget`() {
        val pipeline = AudioPipeline(AudioCaptureConfig(), sampleRateHz = 44_100)
        val block = FloatArray(512) {
            (0.2 * kotlin.math.sin(2.0 * kotlin.math.PI * 196.0 * it / 44_100.0)).toFloat()
        }
        repeat(200) { index ->
            pipeline.accept(
                com.guitarscore.core.audio.CapturedPcmBlock(
                    block, 44_100, 1, index * 512.0 / 44_100.0,
                ),
            )
        }
        val mark = kotlin.time.TimeSource.Monotonic.markNow()
        repeat(2_000) { index ->
            pipeline.accept(
                com.guitarscore.core.audio.CapturedPcmBlock(
                    block, 44_100, 1, (200 + index) * 512.0 / 44_100.0,
                ),
            )
        }
        val averageMillis = mark.elapsedNow().inWholeMicroseconds / 1_000.0 / 2_000.0
        println("AudioPipeline 512 帧平均 ${averageMillis} ms/块")
        assertTrue(averageMillis < 20.0, "512 帧处理应在 20 ms 采集预算内，实际 $averageMillis ms")
    }
}
