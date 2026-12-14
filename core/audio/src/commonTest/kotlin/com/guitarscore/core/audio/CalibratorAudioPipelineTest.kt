package com.guitarscore.core.audio

import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.StreamCtx
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-0504 端到端：**真实起音检测 + 真实音高检测 → 校准器**。
 *
 * 与 [CalibratorTest] 的分工：那边用手写的起音/音高，验证对齐策略本身；
 * 这边把合成拨弦送进 T-0502/T-0503 的检测器，验证「检测器的输出喂给校准器」这条链
 * 在时间上对得上（起音时刻、取窗偏移、音高配对容差）。少了这条，两卡各自绿、
 * 拼起来却对不上时间轴的风险没人守。
 */
class CalibratorAudioPipelineTest {

    private val sampleRate = 44_100
    private val chunkSize = 512

    /** 六根空弦（E2 A2 D3 G3 B3 E4）。 */
    private val openStrings = listOf(82.407 to 40, 110.0 to 45, 146.832 to 50, 196.0 to 55, 246.942 to 59, 329.628 to 64)

    /** 每音 0.5 s；每次拨弦 0.05 s 起振后指数衰减。 */
    private fun synthPerformance(secondsPerNote: Double = 0.5, tail: Double = 0.4): FloatArray {
        // 前面垫 0.15 s 静音：起音检测要先用几帧估噪声底，凭空从第 0 个样本起振会被它当噪声。
        val lead = (0.15 * sampleRate).toInt()
        val total = (lead + (openStrings.size * secondsPerNote + tail) * sampleRate).toInt()
        val audio = FloatArray(total)
        openStrings.forEachIndexed { index, (frequency, _) ->
            val start = lead + (index * secondsPerNote * sampleRate).toInt()
            val length = minOf((secondsPerNote * 1.6 * sampleRate).toInt(), total - start)
            for (k in 0 until length) {
                val t = k.toDouble() / sampleRate
                val attack = if (t < 0.005) t / 0.005 else 1.0
                val envelope = attack * exp(-4.0 * t)
                audio[start + k] += (0.45 * envelope * sin(2.0 * PI * frequency * t)).toFloat()
            }
        }
        return audio
    }

    private fun chunks(audio: FloatArray): List<PcmChunk> {
        val out = ArrayList<PcmChunk>()
        var start = 0
        var index = 0
        while (start < audio.size) {
            val size = minOf(chunkSize, audio.size - start)
            out += PcmChunk(
                chunk_id = "chunk-$index",
                sample_rate_hz = sampleRate,
                channel_count = 1,
                samples = audio.copyOfRange(start, start + size),
                start_time_seconds = start.toDouble() / sampleRate,
                sequence_number = index.toLong(),
            )
            start += size
            index++
        }
        return out
    }

    @Test
    fun detected_onsets_and_pitches_align_to_the_score() {
        val timeline = CalibFixtures.timeline(
            openStrings.mapIndexed { index, (_, midi) ->
                CalibFixtures.event(
                    noteId = "s$index",
                    measureIndex = index / 4,
                    onsetTick = index.toLong() * CalibFixtures.TPQ,
                    midi = midi,
                )
            },
        )
        val audio = synthPerformance()
        val analyzer = GuitarAudioAnalyzer(sampleRate)
        val tracker = analyzer.createTracker()
        val ctx = StreamCtx("calib-e2e", 0.0, sampleRate, chunkSize)

        val onsets = ArrayList<com.guitarscore.contract.OnsetEvent>()
        val pitches = ArrayList<PitchResult>()
        for (chunk in chunks(audio)) {
            pitches += tracker.feed(chunk)
            for (onset in analyzer.onset(chunk, ctx)) {
                onsets.add(onset)
                tracker.onOnset(onset)
            }
        }

        // 检测器必须真的听到六个音；否则下面的对齐断言没有意义。
        assertTrue(onsets.size >= openStrings.size, "只检测到 ${onsets.size} 个起音")
        assertTrue(pitches.count { it.detected } >= openStrings.size, "只检测到 ${pitches.size} 个音高")

        val calibrator = CalibratorImpl(
            CalibratorConfig(
                secondsPerTickHint = CalibFixtures.SECONDS_PER_TICK_120_BPM,
                clock = CalibFixtures.fixedClock(),
            ),
        )
        calibrator.begin(timeline, CalibOptions())
        calibrator.feed(onsets, pitches)
        val report = calibrator.finish()

        assertEquals(6, report.per_note.size)
        // 前一个音还在响时拨下一个音，起音检测的置信度会掉到 0.50–0.54；校准器据实把它判成
        // UNDETERMINED 并排除在正确率之外（F-10），而不是拿「节奏对」冒充「这个音是对的」。
        // 这就是本测试要守的边界：链路里没有任何一处把低置信度悄悄升格。
        assertEquals(
            emptyList(),
            report.per_note.filter { it.judgement == Judgement.WRONG || it.judgement == Judgement.MISSED }
                .map { "#${it.linear_index} ${it.judgement}/${it.error_type}" },
        )
        val counted = report.per_note.count { it.tier != com.guitarscore.contract.ConfidenceTier.UNDETERMINED }
        assertEquals(counted, report.summary.accuracy_denominator)
        assertTrue(counted >= 4, "至少四个音的置信度应过门限，实际 $counted")
        assertEquals(1.0, report.summary.accuracy)
        // 实测起音与谱面时刻的偏差（含检测器自身延迟）应在节奏容差内。
        for (judged in report.per_note) {
            val deviation = judged.deviation?.rhythm_ms ?: 0.0
            assertTrue(kotlin.math.abs(deviation) < 120.0, "#${judged.linear_index} 偏差 ${deviation}ms")
        }
    }
}
