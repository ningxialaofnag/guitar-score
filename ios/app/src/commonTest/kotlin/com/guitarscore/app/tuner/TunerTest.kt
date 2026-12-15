package com.guitarscore.app.tuner

import com.guitarscore.contract.PcmWindow
import com.guitarscore.core.audio.NoiseSuppressor
import com.guitarscore.core.audio.PitchDetector
import com.guitarscore.core.audio.PitchDetectorConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 调音器纯逻辑 + 真实链路测试（T-0303 工具，T-0305 同批）。
 *
 * 后半部分是「带噪声/直流/50 Hz 交流声的合成拨弦 → 降噪管线 → 音高检测 → 平滑器」
 * 的端到端检查：这正是用户问的「录进来要过滤，不然不准」的验证口径。
 */
class TunerTest {

    @Test
    fun standard_tuning_open_strings_have_expected_frequencies() {
        val byNumber = StandardTuning.byNumber
        assertEquals(6, byNumber.size)
        assertEquals(82.41, byNumber.getValue(6).frequencyHz, 0.01)
        assertEquals(110.0, byNumber.getValue(5).frequencyHz, 0.01)
        assertEquals(146.83, byNumber.getValue(4).frequencyHz, 0.01)
        assertEquals(196.0, byNumber.getValue(3).frequencyHz, 0.01)
        assertEquals(246.94, byNumber.getValue(2).frequencyHz, 0.01)
        assertEquals(329.63, byNumber.getValue(1).frequencyHz, 0.01)
        // 列表顺序从低到高（6→1）。
        assertEquals(listOf(6, 5, 4, 3, 2, 1), StandardTuning.strings.map { it.number })
    }

    @Test
    fun cents_between_follows_equal_temperament() {
        assertEquals(0.0, centsBetween(440.0, 440.0), 1e-9)
        assertEquals(1200.0, centsBetween(880.0, 440.0), 1e-6)
        assertEquals(100.0, centsBetween(440.0 * 2.0.pow(1.0 / 12.0), 440.0), 1e-6)
        assertEquals(-100.0, centsBetween(440.0 * 2.0.pow(-1.0 / 12.0), 440.0), 1e-6)
    }

    @Test
    fun note_names_cover_sharps_and_octaves() {
        assertEquals("E2", NoteNames.ofMidi(40))
        assertEquals("A2", NoteNames.ofMidi(45))
        assertEquals("C#4", NoteNames.ofMidi(61))
        assertEquals("C4", NoteNames.ofMidi(60))
        assertEquals("B4", NoteNames.ofMidi(71))
        val (midi, cents) = NoteNames.nearest(440.0)
        assertEquals(69, midi)
        assertEquals(0.0, cents, 1e-6)
    }

    @Test
    fun nearest_string_uses_cents_not_hertz() {
        assertEquals(6, nearestGuitarString(82.0).number)
        assertEquals(5, nearestGuitarString(108.0).number)
        assertEquals(4, nearestGuitarString(145.0).number)
        assertEquals(3, nearestGuitarString(197.0).number)
        assertEquals(2, nearestGuitarString(250.0).number)
        assertEquals(1, nearestGuitarString(322.0).number)
    }

    @Test
    fun tuner_core_median_smoothing_ignores_one_outlier_within_jump_window() {
        val core = TunerCore(window = 5)
        // 第 3 帧是一个 +95 音分的离群值（< 250 音分，不触发换弦复位）。
        val frames = listOf(82.41, 82.42, 87.0, 82.40, 82.41)
        var reading: TunerReading? = null
        for (f in frames) reading = core.onPitch(f, 0.9)
        val result = assertNotNull(reading)
        assertEquals("E2", result.noteName)
        assertEquals(6, result.target.number)
        assertEquals(82.41, result.frequencyHz, 0.005) // 中位数不受 87.0 影响
        assertEquals(0.0, result.cents, 0.5)
        assertTrue(result.inTune)
        assertTrue(result.automatic)
        assertEquals(5, result.windowSize)
    }

    @Test
    fun tuner_core_rejects_silence_and_low_confidence() {
        val core = TunerCore()
        assertNull(core.onPitch(null, 0.9))
        assertNull(core.onPitch(82.41, 0.59))
        assertNull(core.onPitch(Double.NaN, 0.9))
        assertNull(core.onPitch(-5.0, 0.9))
    }

    @Test
    fun tuner_core_jump_to_another_string_resets_history() {
        val core = TunerCore()
        repeat(5) { core.onPitch(82.41, 0.9) }
        val second = assertNotNull(core.onPitch(110.0, 0.9))
        // 从 82.41 → 110 约 +500 音分，超过 250 → 清空历史，窗口只剩这一帧。
        assertEquals(1, second.windowSize)
        assertEquals(5, second.target.number)
        assertEquals("A2", second.noteName)
        assertTrue(abs(second.cents) < 2.0)
    }

    @Test
    fun tuner_core_manual_target_never_switches_string() {
        val core = TunerCore()
        val e2 = StandardTuning.byNumber.getValue(6)
        // 拨出来的音已经在 A2 附近，但用户锁定 6 弦：读数按 E2 算，提示偏高很多。
        val reading = assertNotNull(core.onPitch(110.0, 0.9, target = e2))
        assertEquals(6, reading.target.number)
        assertFalse(reading.automatic)
        assertEquals(498.0, reading.cents, 2.0)
        assertFalse(reading.inTune)
        // 偏低 30 音分的 6 弦。
        core.reset()
        val flat = assertNotNull(core.onPitch(82.41 * 2.0.pow(-30.0 / 1200.0), 0.9, target = e2))
        assertEquals(-30.0, flat.cents, 0.5)
        assertEquals(TuneAdvice.FLAT, flat.advice())
    }

    @Test
    fun tuner_core_requires_two_consecutive_in_tune_frames() {
        val core = TunerCore(inTuneFrames = 2)
        val first = assertNotNull(core.onPitch(82.41, 0.9))
        assertFalse(first.inTune) // 一帧巧合不算准
        val second = assertNotNull(core.onPitch(82.41, 0.9))
        assertTrue(second.inTune)
        // 中位数平滑下，单帧偏高 20 音分不会立刻翻转「准了」；连续 3 帧后中位数移到新位置。
        val sharp = 82.41 * 2.0.pow(20.0 / 1200.0)
        var last: TunerReading? = null
        repeat(3) { last = core.onPitch(sharp, 0.9) }
        val final = assertNotNull(last)
        assertFalse(final.inTune)
        assertEquals(TuneAdvice.SHARP, final.advice())
    }

    // ── 端到端：噪声/直流/50 Hz 交流声下的调音精度 ──────────────────────────

    @Test
    fun all_six_open_strings_detected_within_five_cents_after_noise_suppression() {
        for (string in StandardTuning.strings) {
            val result = analyzeNoisyPluck(string.frequencyHz, detuneCents = 0.0)
            assertTrue(result.detected, "${string.label} 未检出")
            assertTrue(result.confidence >= 0.6, "${string.label} 置信度 ${result.confidence}")
            val cents = centsBetween(result.frequencyHz, string.frequencyHz)
            assertTrue(
                abs(cents) <= 5.0,
                "${string.label} 测得 ${result.frequencyHz} Hz（${cents} 音分）",
            )
        }
    }

    @Test
    fun all_six_open_strings_detected_with_ninety_ms_window_at_48k() {
        // T-0303：90 ms 窗在 48 kHz 上是 4320 个样本，超过 PitchDetector 旧的固定 4096 FFT；
        // 修复前谐波校验会整帧返回 0，iPad 若跑在 48 kHz 调音器将完全没读数。
        for (string in StandardTuning.strings) {
            val result = analyzeNoisyPluck(string.frequencyHz, detuneCents = 0.0, sampleRate = 48_000)
            assertTrue(result.detected, "${string.label} 48 kHz 未检出")
            assertTrue(result.confidence >= 0.6, "${string.label} 48 kHz 置信度 ${result.confidence}")
            val cents = centsBetween(result.frequencyHz, string.frequencyHz)
            assertTrue(
                abs(cents) <= 5.0,
                "${string.label} 48 kHz 测得 ${result.frequencyHz} Hz（${cents} 音分）",
            )
        }
    }

    @Test
    fun detuned_string_is_measured_in_cents() {
        val e2 = StandardTuning.byNumber.getValue(6)
        for (offset in listOf(-30.0, -12.0, 20.0, 35.0)) {
            val result = analyzeNoisyPluck(e2.frequencyHz * 2.0.pow(offset / 1200.0), 0.0)
            assertTrue(result.detected)
            val measured = centsBetween(result.frequencyHz, e2.frequencyHz)
            assertEquals(offset, measured, 4.0)
            assertFalse(abs(measured) <= 5.0)
        }
    }

    @Test
    fun noise_and_mains_hum_alone_do_not_produce_a_pitch() {
        val result = analyzeNoiseOnly()
        assertFalse(result.detected, "噪声+50Hz 交流声被误判成音高 ${result.frequencyHz}")
        assertTrue(result.confidence < 0.6)
    }

    @Test
    fun strong_mains_hum_does_not_pull_the_e2_reading() {
        val e2 = StandardTuning.byNumber.getValue(6)
        val result = analyzeNoisyPluck(e2.frequencyHz, 0.0, humAmplitude = 0.45)
        assertTrue(result.detected, "强 50 Hz 交流声下 E2 未检出")
        val cents = centsBetween(result.frequencyHz, e2.frequencyHz)
        assertTrue(abs(cents) <= 5.0, "强交流声下 E2 测得 ${result.frequencyHz} Hz（${cents} 音分）")

        val noise = analyzeNoiseOnly(humAmplitude = 0.45)
        assertFalse(noise.detected, "强交流声本身被误判成音高 ${noise.frequencyHz}")
    }

    private class AnalysisResult(val detected: Boolean, val frequencyHz: Double, val confidence: Double)

    /**
     * 合成拨弦：基频 + 5 个泛音（幅度与衰减随泛音阶数变化，模拟尼龙弦）+ 直流偏移 0.02
     * + 50 Hz 交流声 0.06 + 白噪声 0.012。先让环境噪声走 0.15 s（噪声门学会底噪），
     * 再拨弦；分析窗取拨弦后 60–150 ms。
     */
    private fun analyzeNoisyPluck(
        frequencyHz: Double,
        detuneCents: Double,
        humAmplitude: Double = 0.06,
        sampleRate: Int = 44_100,
    ): AnalysisResult {
        val totalSeconds = 1.3
        val noiseSeconds = 0.15
        val totalSamples = (totalSeconds * sampleRate).toInt()
        val onset = (noiseSeconds * sampleRate).toInt()
        val raw = FloatArray(totalSamples)
        var state = 0x1234567L
        for (i in 0 until totalSamples) {
            state = nextNoise(state)
            val white = ((state ushr 16) and 0xFFFF) / 32768.0 - 1.0
            val t = i.toDouble() / sampleRate
            var v = 0.012 * white + 0.02 + humAmplitude * sin(2.0 * PI * 50.0 * t)
            if (i >= onset) {
                val st = (i - onset).toDouble() / sampleRate
                val amps = doubleArrayOf(1.0, 0.55, 0.35, 0.24, 0.18, 0.12)
                var pluck = 0.0
                for (k in amps.indices) {
                    val h = (k + 1).toDouble()
                    val fk = frequencyHz * h * kotlin.math.sqrt(1.0 + 0.00018 * h * h)
                    val env = (1.0 - exp(-st * 450.0)) * exp(-st * (1.8 + 0.8 * k))
                    pluck += amps[k] * env * sin(2.0 * PI * fk * st)
                }
                v += 0.22 * pluck
            }
            raw[i] = v.toFloat()
        }

        // 真实链路：降噪（直流阻断 + 55 Hz 高通 + 自适应噪声门），512 样本一块。
        val suppressor = NoiseSuppressor(sampleRateHz = sampleRate, highPassHz = 55.0, enabled = true)
        val block = 512
        var position = 0
        while (position < raw.size) {
            val end = minOf(position + block, raw.size)
            val chunk = raw.copyOfRange(position, end)
            suppressor.processInPlace(chunk)
            for (j in chunk.indices) raw[position + j] = chunk[j]
            position = end
        }

        val detector = PitchDetector(
            PitchDetectorConfig(
                analysisSeconds = 0.09,
                minFrequencyHz = 60.0,
                maxFrequencyHz = 1200.0,
            ),
            sampleRate,
        )
        val windowSamples = detector.analysisSamples
        val start = onset + (0.06 * sampleRate).toInt()
        val window = raw.copyOfRange(start, minOf(start + windowSamples, raw.size))
        val pitch = detector.pitch(
            PcmWindow(
                window_id = "test",
                sample_rate_hz = sampleRate,
                samples = window,
                start_time_seconds = start.toDouble() / sampleRate,
            ),
        )
        return AnalysisResult(
            detected = pitch.detected,
            frequencyHz = pitch.frequency_hz ?: 0.0,
            confidence = pitch.confidence,
        )
    }

    private fun analyzeNoiseOnly(humAmplitude: Double = 0.06): AnalysisResult {
        val sampleRate = 44_100
        val totalSamples = (0.8 * sampleRate).toInt()
        val raw = FloatArray(totalSamples)
        var state = 0x7654321L
        for (i in 0 until totalSamples) {
            state = nextNoise(state)
            val white = ((state ushr 16) and 0xFFFF) / 32768.0 - 1.0
            val t = i.toDouble() / sampleRate
            raw[i] = (0.012 * white + 0.02 + humAmplitude * sin(2.0 * PI * 50.0 * t)).toFloat()
        }
        val suppressor = NoiseSuppressor(sampleRateHz = sampleRate, highPassHz = 55.0, enabled = true)
        var position = 0
        while (position < raw.size) {
            val end = minOf(position + 512, raw.size)
            val chunk = raw.copyOfRange(position, end)
            suppressor.processInPlace(chunk)
            for (j in chunk.indices) raw[position + j] = chunk[j]
            position = end
        }
        val detector = PitchDetector(
            PitchDetectorConfig(
                analysisSeconds = 0.09,
                minFrequencyHz = 60.0,
                maxFrequencyHz = 1200.0,
            ),
            sampleRate,
        )
        val windowSamples = detector.analysisSamples
        val start = raw.size - windowSamples
        val window = raw.copyOfRange(start, raw.size)
        val pitch = detector.pitch(
            PcmWindow(
                window_id = "noise",
                sample_rate_hz = sampleRate,
                samples = window,
                start_time_seconds = start.toDouble() / sampleRate,
            ),
        )
        return AnalysisResult(
            detected = pitch.detected,
            frequencyHz = pitch.frequency_hz ?: 0.0,
            confidence = pitch.confidence,
        )
    }

    private fun nextNoise(seed: Long): Long {
        var s = seed
        s = s xor (s shl 13)
        s = s xor (s ushr 7)
        s = s xor (s shl 17)
        return s
    }
}
