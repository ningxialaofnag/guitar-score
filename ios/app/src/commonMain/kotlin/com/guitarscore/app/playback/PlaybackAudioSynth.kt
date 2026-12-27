package com.guitarscore.app.playback

import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 播放音频合成（T-0401）：把 [PlaybackPlan] 合成成一段 16-bit 单声道 PCM WAV。
 *
 * 这是**占位音源**，不是最终音色：
 * - 用 Karplus–Strong 拨弦模型逐音合成，听感接近拨弦乐器，不引入任何采样文件、
 *   不增大安装包、没有第三方许可问题（代码纯自研）；
 * - 同一份 plan 逐字节确定（伪随机种子由音高与起点决定），测试可比对字节；
 * - 音频内容与光标时间共用同一份 [PlaybackPlan]，所以「光标对不上音频」在结构上
 *   不可能由两套时间表造成。
 *
 * 已知限制（交接文档里写明）：没有力度/声部音量控制、没有音色库、不是 MIDI 合成；
 * 后续若要真实音色，替换本对象即可，[PlaybackAudio] 只认 WAV 字节。
 */
object PlaybackAudioSynth {

    /** 22050 Hz 单声道 16-bit：16 小节一首流行练习题约 2–4 MB，手机/平板解码无压力。 */
    const val SAMPLE_RATE: Int = 22_050
    const val CHANNELS: Int = 1
    const val BITS_PER_SAMPLE: Int = 16

    /** 单音最长混音时间：再长的音也不会无限叠加。 */
    private const val MAX_NOTE_SECONDS = 4.0

    /** 峰值归一化目标，留一点余量防止削波。 */
    private const val NORMALIZE_PEAK = 0.85f

    /**
     * 合成 WAV。
     *
     * 空计划返回一段 44 字节、数据长度为 0 的合法 WAV 头（不抛异常）。
     */
    fun synthesizeWav(plan: PlaybackPlan, sampleRate: Int = SAMPLE_RATE): ByteArray {
        require(sampleRate > 0) { "sampleRate 必须为正，实际 $sampleRate" }
        val totalSamples = ceil(plan.totalSeconds * sampleRate).toInt().coerceAtLeast(0)
        if (totalSamples == 0) return buildWav(FloatArray(0), sampleRate)
        val mix = FloatArray(totalSamples)

        for (event in plan.events) {
            val midi = event.pitchMidi ?: continue
            if (event.isRest) continue
            val start = (event.onsetSeconds * sampleRate).toInt()
            if (start >= totalSamples) continue
            val ringSeconds = event.durationSeconds.coerceAtLeast(0.35).coerceAtMost(MAX_NOTE_SECONDS)
            val noteSamples = minOf(
                ((ringSeconds + 0.15) * sampleRate).toInt().coerceAtLeast(1),
                totalSamples - start,
            )
            if (noteSamples <= 0) continue
            addPluckedString(
                mix = mix,
                start = start,
                noteSamples = noteSamples,
                frequency = midiToFrequency(midi),
                sampleRate = sampleRate,
                seed = seedFor(midi, event.onsetSeconds),
            )
        }

        return buildWav(mix, sampleRate)
    }

    private fun midiToFrequency(midi: Int): Double =
        440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun seedFor(midi: Int, onsetSeconds: Double): Int {
        val timePart = (onsetSeconds * 1000.0).roundToInt()
        return (midi * 73_856_093) xor (timePart * 19_349_663) or 1
    }

    /**
     * Karplus–Strong：一段确定性噪声作为初始激励，按弦长延迟滤波循环衰减。
     *
     * 噪声缓冲长度 = 采样率 / 基频（一个周期的采样数）；每次输出后把相邻两点平均后
     * 乘阻尼写回，高频先衰减，所以听起来像拨弦而不是纯音。
     */
    private fun addPluckedString(
        mix: FloatArray,
        start: Int,
        noteSamples: Int,
        frequency: Double,
        sampleRate: Int,
        seed: Int,
    ) {
        val period = (sampleRate / frequency).roundToInt().coerceAtLeast(2)
        val delay = FloatArray(period)
        var state = seed
        for (i in 0 until period) {
            state = xorshift32(state)
            // [-0.5, 0.5) 的确定性噪声
            delay[i] = ((state ushr 8).toFloat() / 16_777_216.0f - 0.5f)
        }
        var index = 0
        val damping = 0.995f
        val attackSamples = (sampleRate * 0.002).toInt().coerceAtLeast(1)
        val releaseSamples = (sampleRate * 0.02).toInt().coerceAtLeast(1)
        val amplitude = 0.22f
        for (i in 0 until noteSamples) {
            val current = delay[index]
            val nextIndex = (index + 1) % period
            val filtered = damping * 0.5f * (delay[index] + delay[nextIndex])
            delay[index] = filtered
            index = nextIndex

            var gain = amplitude
            if (i < attackSamples) gain *= i.toFloat() / attackSamples.toFloat()
            val remaining = noteSamples - i
            if (remaining < releaseSamples) gain *= remaining.toFloat() / releaseSamples.toFloat()
            mix[start + i] += current * gain
        }
    }

    private fun xorshift32(input: Int): Int {
        var x = input
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        return x
    }

    private fun buildWav(samples: FloatArray, sampleRate: Int): ByteArray {
        var peak = 0f
        for (sample in samples) {
            val magnitude = if (sample < 0f) -sample else sample
            if (magnitude > peak) peak = magnitude
        }
        val scale = if (peak > 0f) NORMALIZE_PEAK / peak else 0f

        val dataBytes = samples.size * 2
        val out = ByteArray(44 + dataBytes)
        writeAscii(out, 0, "RIFF")
        writeIntLe(out, 4, 36 + dataBytes)
        writeAscii(out, 8, "WAVE")
        writeAscii(out, 12, "fmt ")
        writeIntLe(out, 16, 16)
        writeShortLe(out, 20, 1) // PCM
        writeShortLe(out, 22, CHANNELS)
        writeIntLe(out, 24, sampleRate)
        writeIntLe(out, 28, sampleRate * CHANNELS * BITS_PER_SAMPLE / 8)
        writeShortLe(out, 32, CHANNELS * BITS_PER_SAMPLE / 8)
        writeShortLe(out, 34, BITS_PER_SAMPLE)
        writeAscii(out, 36, "data")
        writeIntLe(out, 40, dataBytes)

        var cursor = 44
        for (sample in samples) {
            val value = (sample * scale * 32_767f).roundToInt().coerceIn(-32_768, 32_767)
            out[cursor] = (value and 0xFF).toByte()
            out[cursor + 1] = ((value shr 8) and 0xFF).toByte()
            cursor += 2
        }
        return out
    }

    private fun writeAscii(out: ByteArray, offset: Int, text: String) {
        for (i in text.indices) out[offset + i] = text[i].code.toByte()
    }

    private fun writeIntLe(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        out[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        out[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLe(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    /** 供测试与文档引用的采样率换算（避免测试自己再抄一遍常量）。 */
    fun secondsToSamples(seconds: Double, sampleRate: Int = SAMPLE_RATE): Int =
        (seconds * sampleRate).roundToInt()
}
