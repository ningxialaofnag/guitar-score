package com.guitarscore.core.audio

import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.PitchResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PitchTrackerTest {

    private val sampleRate = 44_100
    private val chunkSize = 512
    private val detector = PitchDetector(PitchDetectorConfig(), sampleRate)
    private val trackerConfig = PitchTrackingConfig()

    /**
     * 0.4 s 音频：0.1 s 前静音，之后是 [frequencyHz] 的衰减正弦（模拟一次拨弦）。
     */
    private fun pluck(frequencyHz: Double = 440.0, seconds: Double = 0.4): FloatArray {
        val total = (seconds * sampleRate).toInt()
        val start = (0.1 * sampleRate).toInt()
        return FloatArray(total) { i ->
            if (i < start) {
                0f
            } else {
                val t = (i - start).toDouble() / sampleRate
                (0.5 * kotlin.math.exp(-4.0 * t) * sin(2.0 * PI * frequencyHz * t)).toFloat()
            }
        }
    }

    private fun chunks(audio: FloatArray): List<PcmChunk> {
        val out = ArrayList<PcmChunk>()
        var index = 0
        var startSample = 0
        while (startSample < audio.size) {
            val size = minOf(chunkSize, audio.size - startSample)
            out += PcmChunk(
                chunk_id = "chunk-${index++}",
                sample_rate_hz = sampleRate,
                channel_count = 1,
                samples = audio.copyOfRange(startSample, startSample + size),
                start_time_seconds = startSample.toDouble() / sampleRate,
                sequence_number = index.toLong(),
            )
            startSample += size
        }
        return out
    }

    private fun onsetAt(timeSeconds: Double, id: String = "onset-0") = OnsetEvent(
        onset_id = id,
        time_seconds = timeSeconds,
        confidence = 0.9,
        strength = 0.5,
        frame_index = 0,
    )

    /** 逐块喂，起音在音频跨过 0.1 s 那一刻登记（与采集线程的真实顺序一致）。 */
    private fun runPluck(
        tracker: PitchTracker,
        frequencyHz: Double = 440.0,
    ): List<PitchResult> {
        val results = ArrayList<PitchResult>()
        var registered = false
        for ((index, chunk) in chunks(pluck(frequencyHz)).withIndex()) {
            results += tracker.feed(chunk)
            val chunkEnd = (index + 1) * chunkSize.toDouble() / sampleRate
            if (!registered && chunkEnd >= 0.1) {
                tracker.onOnset(onsetAt(0.1))
                registered = true
            }
        }
        return results
    }

    @Test
    fun `one onset yields exactly one pitch result starting after the settle time`() {
        val tracker = PitchTracker(detector, sampleRate, trackerConfig)
        val results = runPluck(tracker)

        assertEquals(1, results.size, "一条起音只该产生一条音高结果，实际 ${results.size}")
        val result = results.single()
        println(
            "tracker: detected=${result.detected} midi=${result.midi_pitch} " +
                "t=${result.time_seconds} conf=${result.confidence}",
        )
        assertTrue(result.detected)
        assertEquals(69, result.midi_pitch)
        val expectedStart = 0.1 + trackerConfig.settleSeconds
        assertTrue(
            abs(result.time_seconds - expectedStart) <= 1.5 / sampleRate,
            "窗起点 ${result.time_seconds} 应落在 $expectedStart 附近（±1.5 样本）",
        )
        assertEquals(1L, tracker.analysisCount)
        assertTrue(tracker.totalAnalysisNanos > 0L)
        assertEquals(0L, tracker.droppedWindows)
    }

    @Test
    fun `an E2 pluck is reported as midi 40 through the tracker`() {
        val tracker = PitchTracker(detector, sampleRate)
        val results = runPluck(tracker, frequencyHz = 82.41)
        assertEquals(1, results.size)
        println("tracker E2: midi=${results.single().midi_pitch} conf=${results.single().confidence}")
        assertTrue(results.single().detected)
        assertEquals(40, results.single().midi_pitch)
    }

    @Test
    fun `the window is not analysed before enough audio arrived`() {
        val tracker = PitchTracker(detector, sampleRate)
        tracker.onOnset(onsetAt(0.0))
        // 0.03 + 0.07 = 0.1 s；只喂 0.05 s（4 块）。
        repeat(4) { tracker.feed(chunks(FloatArray(chunkSize))[0]) }
        assertEquals(0L, tracker.analysisCount)
        assertEquals(1, tracker.pendingCount)
        assertTrue(tracker.feed(chunks(FloatArray(chunkSize))[0]).isEmpty())
    }

    @Test
    fun `an onset older than the buffer is dropped and counted`() {
        val tracker = PitchTracker(detector, sampleRate, PitchTrackingConfig(bufferSeconds = 0.2))
        // 先灌 0.6 s 静音，缓冲只覆盖最近 0.2 s。
        repeat(52) { tracker.feed(chunks(FloatArray(chunkSize))[0]) }
        tracker.onOnset(onsetAt(0.0))
        tracker.feed(chunks(FloatArray(chunkSize))[0])
        assertEquals(1L, tracker.droppedWindows)
        assertEquals(0L, tracker.analysisCount)
    }

    @Test
    fun `too many pending onsets drop the oldest and are counted`() {
        val tracker = PitchTracker(detector, sampleRate, PitchTrackingConfig(maxPending = 2))
        repeat(5) { tracker.onOnset(onsetAt(it * 0.01, "onset-$it")) }
        assertEquals(2, tracker.pendingCount)
        assertEquals(3L, tracker.droppedWindows)
    }

    @Test
    fun `reset drops pending onsets and timers`() {
        val tracker = PitchTracker(detector, sampleRate)
        tracker.onOnset(onsetAt(0.0))
        tracker.reset()
        assertEquals(0, tracker.pendingCount)
        assertEquals(0L, tracker.analysisCount)
        assertEquals(0L, tracker.droppedWindows)
        assertFalse(tracker.bufferedStartSeconds.isFinite())
    }

    @Test
    fun `a chunk with a different sample rate is rejected`() {
        val tracker = PitchTracker(detector, sampleRate)
        val bad = PcmChunk("c", 48_000, 1, FloatArray(chunkSize), 0.0, 1)
        var thrown = false
        try {
            tracker.feed(bad)
        } catch (e: IllegalArgumentException) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun `analysis window length follows the detector configuration`() {
        val tracker = PitchTracker(detector, sampleRate)
        assertEquals(detector.analysisSamples.toDouble() / sampleRate, tracker.analysisWindowSeconds)
    }
}
