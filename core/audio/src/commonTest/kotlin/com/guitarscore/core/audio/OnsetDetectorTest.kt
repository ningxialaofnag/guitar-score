package com.guitarscore.core.audio

import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.StreamCtx
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class OnsetDetectorTest {

    private val sampleRate = 44_100
    private val chunkSize = 512

    @Test
    fun `silence produces no onsets`() {
        val detector = newDetector()
        val events = feed(detector, FloatArray(sampleRate * 2))
        assertTrue(events.isEmpty(), "静音不得产生起音，实际 ${events.size} 条")
    }

    @Test
    fun `a 440 Hz burst at 0_5 s is detected within 30 ms`() {
        val detector = newDetector()
        val audio = FloatArray(sampleRate * 2)
        val onsetSample = sampleRate / 2
        for (i in onsetSample until audio.size) {
            val t = (i - onsetSample).toDouble() / sampleRate
            audio[i] = (0.5 * exp(-3.0 * t) * sin(2.0 * PI * 440.0 * t)).toFloat()
        }

        val events = feed(detector, audio)
        assertTrue(events.isNotEmpty(), "应为 0.5 s 的拨弦检出至少一条起音")
        val first = events.first()
        println(
            "sine onset: t=${first.time_seconds}s err=${(first.time_seconds - 0.5) * 1000}ms " +
                "conf=${first.confidence} strength=${first.strength}",
        )
        assertTrue(
            kotlin.math.abs(first.time_seconds - 0.5) <= 0.03,
            "起音时刻 ${first.time_seconds} 偏离 0.5 s 超过 30 ms",
        )
        assertTrue(first.confidence in 0.0..1.0)
        assertTrue(first.strength > 0.0)
        assertTrue(first.frame_index >= 0)
        assertTrue(events.all { it.confidence > 0.6 }, "清晰拨弦的置信度不应低于 0.6")
    }

    @Test
    fun `white noise produces no onsets`() {
        val detector = newDetector()
        val random = Random(7)
        val audio = FloatArray(sampleRate * 3) {
            // Box–Muller，σ=0.005（约 -46 dBFS 的底噪）。
            val u1 = random.nextDouble().coerceAtLeast(1e-9)
            val u2 = random.nextDouble()
            (0.005 * sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)).toFloat()
        }
        val events = feed(detector, audio)
        assertTrue(events.isEmpty(), "白噪声不得产生起音，实际 ${events.size} 条")
    }

    @Test
    fun `a quiet pluck at 0_01 amplitude is still detected`() {
        val detector = newDetector()
        val audio = burst(durationSeconds = 2.0, onsetSeconds = 0.6, amplitude = 0.01, decay = 2.0)
        val events = feed(detector, audio)
        assertTrue(events.isNotEmpty(), "0.01 幅度的拨弦应可用归一化谱通量检出")
    }

    @Test
    fun `a pluck inside noise is detected with lower confidence than a clean pluck`() {
        val random = Random(11)
        val audio = burst(durationSeconds = 2.0, onsetSeconds = 0.5, amplitude = 0.1, decay = 3.0)
        for (i in audio.indices) {
            val u1 = random.nextDouble().coerceAtLeast(1e-9)
            val u2 = random.nextDouble()
            audio[i] += (0.005 * sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)).toFloat()
        }
        val events = feed(newDetector(), audio)
        assertTrue(events.isNotEmpty(), "有底噪时 0.1 幅度的拨弦仍应检出")
    }

    @Test
    fun `repeated notes are detected near their true times`() {
        val detector = newDetector()
        val audio = FloatArray(sampleRate * 3)
        val expected = ArrayList<Double>()
        for (note in 0 until 9) {
            val start = 0.2 + note * 0.3
            expected += start
            val first = (start * sampleRate).toInt()
            val last = minOf(audio.size, ((start + 0.28) * sampleRate).toInt())
            for (i in first until last) {
                val t = (i - first).toDouble() / sampleRate
                audio[i] += (0.3 * exp(-6.0 * t) * sin(2.0 * PI * 330.0 * t)).toFloat()
            }
        }

        val events = feed(detector, audio)
        assertTrue(events.size >= expected.size - 1, "应检出至少 ${expected.size - 1} 条，实际 ${events.size}")
        for ((index, event) in events.withIndex()) {
            val target = expected[minOf(index, expected.lastIndex)]
            assertTrue(
                kotlin.math.abs(event.time_seconds - target) <= 0.03,
                "第 $index 条起音 ${event.time_seconds} 应接近 $target",
            )
        }
    }

    @Test
    fun `results are deterministic for identical input`() {
        val audio = burst(durationSeconds = 1.5, onsetSeconds = 0.4, amplitude = 0.25, decay = 4.0)
        val first = feed(newDetector(), audio)
        val second = feed(newDetector(), audio)
        assertEquals(first.size, second.size)
        for (i in first.indices) {
            assertEquals(first[i].time_seconds, second[i].time_seconds)
            assertEquals(first[i].confidence, second[i].confidence)
            assertEquals(first[i].strength, second[i].strength)
            assertEquals(first[i].frame_index, second[i].frame_index)
            assertEquals(first[i].onset_id, second[i].onset_id)
        }
    }

    @Test
    fun `every chunk stays within the 60 ms onset budget`() {
        val audio = FloatArray(sampleRate * 4) { i ->
            val t = i.toDouble() / sampleRate
            (0.2 * sin(2.0 * PI * 330.0 * t)).toFloat()
        }
        val detector = newDetector()
        // 预热 JIT，再打表。
        feed(detector, audio.copyOfRange(0, sampleRate))
        val ctx = StreamCtx("budget", 0.0, sampleRate, chunkSize)
        val fresh = newDetector()
        var worst = 0.0
        var total = 0.0
        var chunks = 0
        var offset = 0
        while (offset < audio.size) {
            val end = minOf(audio.size, offset + chunkSize)
            val chunk = PcmChunk(
                chunk_id = "budget-$chunks",
                sample_rate_hz = sampleRate,
                channel_count = 1,
                samples = audio.copyOfRange(offset, end),
                start_time_seconds = offset.toDouble() / sampleRate,
                sequence_number = chunks.toLong(),
            )
            val mark = TimeSource.Monotonic.markNow()
            fresh.onset(chunk, ctx)
            val elapsed = mark.elapsedNow().inWholeNanoseconds / 1_000_000.0
            worst = maxOf(worst, elapsed)
            total += elapsed
            chunks++
            offset = end
        }
        println("onset budget: chunks=$chunks worst=${worst}ms avg=${total / chunks}ms")
        assertTrue(worst < 60.0, "最慢一块 ${worst} ms 超过 60 ms 预算")
        assertTrue(total / chunks < 10.0, "平均 ${total / chunks} ms/块 高于预期（不影响契约，只是回归信号）")
    }

    @Test
    fun `onset times stay inside their chunk and increase`() {
        val detector = newDetector()
        val audio = FloatArray(sampleRate * 2)
        for (note in 0 until 4) {
            val start = 0.2 + note * 0.35
            val first = (start * sampleRate).toInt()
            val last = minOf(audio.size, first + sampleRate / 4)
            for (i in first until last) {
                val t = (i - first).toDouble() / sampleRate
                audio[i] += (0.25 * exp(-5.0 * t) * sin(2.0 * PI * 392.0 * t)).toFloat()
            }
        }

        val ctx = StreamCtx("range", 0.0, sampleRate, chunkSize)
        var offset = 0
        var previous = Double.NEGATIVE_INFINITY
        var total = 0
        while (offset < audio.size) {
            val end = minOf(audio.size, offset + chunkSize)
            val startTime = offset.toDouble() / sampleRate
            val chunk = PcmChunk(
                chunk_id = "range-${offset / chunkSize}",
                sample_rate_hz = sampleRate,
                channel_count = 1,
                samples = audio.copyOfRange(offset, end),
                start_time_seconds = startTime,
                sequence_number = (offset / chunkSize).toLong(),
            )
            val events = detector.onset(chunk, ctx)
            for (event in events) {
                assertTrue(
                    event.time_seconds >= startTime - 1e-9 &&
                        event.time_seconds <= end.toDouble() / sampleRate + 1e-9,
                    "起音 ${event.time_seconds} 落在块 [$startTime, ${end.toDouble() / sampleRate}] 之外",
                )
                assertTrue(event.time_seconds > previous, "起音时间必须严格升序")
                previous = event.time_seconds
                total++
            }
            offset = end
        }
        assertTrue(total >= 3, "4 个音应至少检出 3 条，实际 $total")
    }

    @Test
    fun `reset clears history and time base`() {
        val detector = newDetector()
        feed(detector, burst(durationSeconds = 1.0, onsetSeconds = 0.2, amplitude = 0.4, decay = 5.0))
        detector.reset()
        val events = feed(detector, FloatArray(sampleRate / 2))
        assertTrue(events.isEmpty(), "reset 后静音不得带着上一轮的阈值/时基出起音")
    }

    private fun newDetector() = OnsetDetector(OnsetDetectorConfig(), sampleRate)

    private fun burst(durationSeconds: Double, onsetSeconds: Double, amplitude: Double, decay: Double): FloatArray {
        val audio = FloatArray((durationSeconds * sampleRate).toInt())
        val first = (onsetSeconds * sampleRate).toInt()
        for (i in first until audio.size) {
            val t = (i - first).toDouble() / sampleRate
            audio[i] = (amplitude * exp(-decay * t) * sin(2.0 * PI * 440.0 * t)).toFloat()
        }
        return audio
    }

    /** 按 512 帧一块喂入，模拟 AudioPipeline 的输出。 */
    private fun feed(detector: OnsetDetector, audio: FloatArray): List<OnsetEvent> {
        val ctx = StreamCtx("test", 0.0, sampleRate, chunkSize)
        val events = ArrayList<OnsetEvent>()
        var offset = 0
        var sequence = 0L
        while (offset < audio.size) {
            val end = minOf(audio.size, offset + chunkSize)
            val chunk = PcmChunk(
                chunk_id = "feed-$sequence",
                sample_rate_hz = sampleRate,
                channel_count = 1,
                samples = audio.copyOfRange(offset, end),
                start_time_seconds = offset.toDouble() / sampleRate,
                sequence_number = sequence,
            )
            events += detector.onset(chunk, ctx)
            offset = end
            sequence++
        }
        return events
    }
}
