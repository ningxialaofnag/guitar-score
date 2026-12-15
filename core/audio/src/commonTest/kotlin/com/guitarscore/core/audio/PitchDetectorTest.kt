package com.guitarscore.core.audio

import com.guitarscore.contract.PcmWindow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class PitchDetectorTest {

    private val sampleRate = 44_100

    private fun detector(config: PitchDetectorConfig = PitchDetectorConfig()) =
        PitchDetector(config, sampleRate)

    private fun window(
        samples: FloatArray,
        startSeconds: Double = 1.0,
    ): PcmWindow = PcmWindow("w", sampleRate, samples, startSeconds)

    /** 幅度 [amplitude] 的纯正弦，长度默认 = 分析窗。 */
    private fun sine(
        frequencyHz: Double,
        lengthSamples: Int = 3087,
        amplitude: Double = 0.5,
        phase: Double = 0.0,
    ): FloatArray = FloatArray(lengthSamples) { i ->
        (amplitude * sin(2.0 * PI * frequencyHz * i / sampleRate + phase)).toFloat()
    }

    private fun midiOf(frequencyHz: Double): Double = 69.0 + 12.0 * kotlin.math.log2(frequencyHz / 440.0)

    @Test
    fun `A4 sine is midi 69 within 5 cents`() {
        val result = detector().pitch(window(sine(440.0)))
        println(
            "A4: detected=${result.detected} midi=${result.midi_pitch} " +
                "f=${result.frequency_hz} cents=${result.cents_offset} conf=${result.confidence}",
        )
        assertTrue(result.detected, "440 Hz 纯音必须检出")
        assertEquals(69, result.midi_pitch)
        val cents = assertNotNull(result.cents_offset)
        assertTrue(abs(cents) <= 5.0, "音分偏差 $cents 超过 5")
        val frequency = assertNotNull(result.frequency_hz)
        assertTrue(abs(frequency - 440.0) <= 440.0 * (2.0.pow(5.0 / 1200.0) - 1.0))
        assertTrue(result.confidence in 0.0..1.0)
        assertTrue(result.confidence >= 0.6, "清晰纯音的置信度 ${result.confidence} 应 ≥ 0.6")
        assertEquals(1.0, result.time_seconds, "time_seconds 必须回显窗口起始时间")
        assertEquals("probabilistic_yin/1.0", result.algorithm)
    }

    @Test
    fun `all six open strings of standard tuning are detected`() {
        val expected = listOf(
            82.41 to 40, // E2 6 弦
            110.00 to 45, // A2 5 弦
            146.83 to 50, // D3 4 弦
            196.00 to 55, // G3 3 弦
            246.94 to 59, // B3 2 弦
            329.63 to 64, // E4 1 弦
        )
        val pitchDetector = detector()
        for ((frequency, midi) in expected) {
            val result = pitchDetector.pitch(window(sine(frequency)))
            println("open string $frequency Hz → midi=${result.midi_pitch} cents=${result.cents_offset} conf=${result.confidence}")
            assertTrue(result.detected, "$frequency Hz 必须检出")
            assertEquals(midi, result.midi_pitch, "$frequency Hz 应判为 MIDI $midi")
        }
    }

    @Test
    fun `48 kHz tuner window of 90 ms is detected`() {
        // T-0303：调音器的 90 ms 窗在 48 kHz 设备上是 4320 个样本，超过旧的固定 4096 FFT；
        // 谐波校验曾因此直接返回 0，真实录音里所有音都检不出。
        val rate = 48_000
        val pitchDetector = PitchDetector(
            PitchDetectorConfig(analysisSeconds = 0.09, minFrequencyHz = 60.0, maxFrequencyHz = 1200.0),
            rate,
        )
        assertEquals(4320, pitchDetector.analysisSamples)
        val expected = listOf(82.41 to 40, 110.0 to 45, 146.83 to 50, 196.0 to 55, 246.94 to 59, 329.63 to 64)
        for ((frequency, midi) in expected) {
            val samples = FloatArray(pitchDetector.analysisSamples) { i ->
                var value = 0.0
                for (harmonic in 1..6) {
                    value += 0.30 / harmonic * sin(2.0 * PI * frequency * harmonic * i / rate)
                }
                value.toFloat()
            }
            val result = pitchDetector.pitch(PcmWindow("w", rate, samples, 0.0))
            assertTrue(result.detected, "48 kHz / 90 ms 的 $frequency Hz 未检出")
            assertEquals(midi, result.midi_pitch, "48 kHz / 90 ms 的 $frequency Hz 判成了 ${result.midi_pitch}")
        }
    }

    @Test
    fun `a plucked-string-like decaying harmonic tone keeps the fundamental`() {
        // 基频 E2 + 1..6 次谐波，各自按更高次衰减更快（尼龙弦的典型谱形）。
        val fundamental = 82.41
        val samples = FloatArray(3087) { i ->
            var value = 0.0
            for (harmonic in 1..6) {
                val amplitude = 0.30 / harmonic
                val decay = exp(-harmonic * i.toDouble() / sampleRate * 3.0)
                value += amplitude * decay * sin(2.0 * PI * fundamental * harmonic * i / sampleRate)
            }
            value.toFloat()
        }
        val result = detector().pitch(window(samples))
        println("E2 harmonic tone: midi=${result.midi_pitch} cents=${result.cents_offset} conf=${result.confidence}")
        assertTrue(result.detected)
        assertEquals(40, result.midi_pitch)
    }

    @Test
    fun `octave harmonics collapse so a 220 Hz tone is not reported an octave lower`() {
        // 纯正弦在每个周期倍数上都有同样深的谷；若不合并，概率会被摊到 55 Hz / 27.5 Hz 上。
        val result = detector().pitch(window(sine(220.0)))
        println("220 Hz: midi=${result.midi_pitch} conf=${result.confidence}")
        assertTrue(result.detected)
        assertEquals(57, result.midi_pitch, "220 Hz 应判 A3(57)，不能被谐波谷拉低到 A2(45)")
    }

    @Test
    fun `silence is not detected with null pitch fields`() {
        val result = detector().pitch(window(FloatArray(3087)))
        assertFalse(result.detected)
        assertNull(result.midi_pitch)
        assertNull(result.frequency_hz)
        assertNull(result.cents_offset)
        assertTrue(result.confidence < 0.6, "未检出的置信度 ${result.confidence} 必须 < 0.6")
        assertEquals(1.0, result.time_seconds)
    }

    @Test
    fun `white noise never gets a confident pitch`() {
        val random = Random(11)
        val pitchDetector = detector()
        var confident = 0
        repeat(20) {
            val samples = FloatArray(3087) { ((random.nextDouble() * 2.0 - 1.0) * 0.08).toFloat() }
            val result = pitchDetector.pitch(window(samples))
            if (result.detected && result.confidence >= 0.6) confident++
        }
        assertEquals(0, confident, "白噪声不得给出 ≥0.6 置信度的音高（实际 $confident/20）")
    }

    @Test
    fun `two tones a semitone apart are not collapsed into a ghost pitch`() {
        // 500 Hz + 530 Hz：时域上「载波 516 Hz 被 30 Hz 包络调制」，YIN 的差函数很小，
        // 只看时域会虚报 516 Hz。频域谐波校验必须把它挡下来（契约：复音歧义要低置信度）。
        val random = Random(5)
        val mixed = FloatArray(3087) { i ->
            val t = i.toDouble() / sampleRate
            val value = 0.25 * sin(2.0 * PI * 500.0 * t) + 0.25 * sin(2.0 * PI * 530.0 * t)
            (value + (random.nextDouble() * 2.0 - 1.0) * 0.01).toFloat()
        }
        val result = detector().pitch(window(mixed))
        println("500+530: detected=${result.detected} midi=${result.midi_pitch} conf=${result.confidence}")
        assertFalse(result.detected, "半音碰撞的两个音不得被当成一个确定音高")
        assertTrue(result.confidence < 0.6)
        assertNull(result.midi_pitch)
    }

    @Test
    fun `a non-harmonic dyad does not get a confident single pitch`() {
        // E2(82.41) + F#4(370)：370 / 82.41 = 4.49，不是谐波关系，单音解释不成立。
        val mixed = FloatArray(3087) { i ->
            val t = i.toDouble() / sampleRate
            (0.3 * sin(2.0 * PI * 82.41 * t) + 0.3 * sin(2.0 * PI * 370.0 * t)).toFloat()
        }
        val result = detector().pitch(window(mixed))
        println("E2+F#4: detected=${result.detected} midi=${result.midi_pitch} conf=${result.confidence}")
        assertTrue(
            !result.detected || result.confidence < 0.6,
            "非谐波双音不得给出 ≥0.6 置信度的单音（实际 conf=${result.confidence}）",
        )
    }

    @Test
    fun `analysis is deterministic`() {
        val samples = sine(196.0, amplitude = 0.4)
        val first = detector().pitch(window(samples))
        val second = detector().pitch(window(samples))
        assertEquals(first.detected, second.detected)
        assertEquals(first.midi_pitch, second.midi_pitch)
        assertEquals(first.frequency_hz, second.frequency_hz)
        assertEquals(first.cents_offset, second.cents_offset)
        assertEquals(first.confidence, second.confidence)
    }

    @Test
    fun `a window longer than the analysis span only uses its head`() {
        // 前 70 ms 是 440 Hz，后面全是静音：只分析窗头 → 应判 A4，且 time_seconds 仍是窗口起点。
        val samples = FloatArray(3087 * 3)
        for (i in 0 until 3087) {
            samples[i] = (0.5 * sin(2.0 * PI * 440.0 * i / sampleRate)).toFloat()
        }
        val result = detector().pitch(window(samples, startSeconds = 2.5))
        assertTrue(result.detected)
        assertEquals(69, result.midi_pitch)
        assertEquals(2.5, result.time_seconds)
    }

    @Test
    fun `too short a window is refused instead of guessed`() {
        val result = detector().pitch(window(sine(440.0, lengthSamples = 200)))
        assertFalse(result.detected)
        assertTrue(result.confidence < 0.6)
    }

    @Test
    fun `empty window is refused`() {
        val result = detector().pitch(window(FloatArray(0)))
        assertFalse(result.detected)
        assertNull(result.frequency_hz)
    }

    @Test
    fun `pitch stays within the 120 ms budget`() {
        val pitchDetector = detector()
        val samples = sine(82.41, amplitude = 0.4) // 最长滞后 = 最贵的一档
        // 预热一次，避免把 JIT 编译时间算进预算。
        pitchDetector.pitch(window(samples))
        var slowest = 0L
        repeat(20) {
            val mark = TimeSource.Monotonic.markNow()
            pitchDetector.pitch(window(samples))
            val nanos = mark.elapsedNow().inWholeNanoseconds
            if (nanos > slowest) slowest = nanos
        }
        val slowestMillis = slowest / 1_000_000.0
        println("pitch 最慢 $slowestMillis ms / 窗（预算 120 ms）")
        assertTrue(slowestMillis <= 120.0, "音高检测最慢 $slowestMillis ms 超过 120 ms 预算")
    }

    @Test
    fun `low notes get lower confidence when the window is too short for three periods`() {
        // 0.03 s = 1323 样本：E2 只有 2.5 个周期，可靠性因子应把置信度压到门限以下。
        val short = detector().pitch(window(sine(82.41, lengthSamples = 1323)))
        val full = detector().pitch(window(sine(82.41)))
        println("short window: detected=${short.detected} conf=${short.confidence}; full conf=${full.confidence}")
        assertTrue(full.detected)
        assertTrue(
            short.confidence < full.confidence,
            "短窗置信度 ${short.confidence} 应低于整窗 ${full.confidence}",
        )
    }

    @Test
    fun `sample rate mismatch is rejected`() {
        val bad = PcmWindow("w", 48_000, sine(440.0), 0.0)
        var thrown = false
        try {
            detector().pitch(bad)
        } catch (e: IllegalArgumentException) {
            thrown = true
        }
        assertTrue(thrown, "采样率不一致必须抛 IllegalArgumentException")
    }
}
