package com.guitarscore.core.audio

import com.guitarscore.contract.PcmChunk

/**
 * PCM 采集的公共参数。
 *
 * 为什么把参数放在 core/audio 而不是各端：三端（iPad / 安卓 / 鸿蒙）必须用同一套
 * 分块与降噪参数，否则 T-0502 的起音阈值在三端会各调各的，最后没法比较。
 *
 * 44.1 kHz / 512 帧 = 11.6 ms 一块，是「实时链路 20 ms 采集预算」下留出 DSP 与
 * 调度余量的折中；平台若实际采样率不同（例如模拟器给 48 kHz），以平台回报的
 * [CapturedPcmBlock.sampleRateHz] 为准，分块时长不变。
 */
data class AudioCaptureConfig(
    val preferredSampleRateHz: Int = 44_100,
    val frameSizeSamples: Int = 512,
    /** 关掉只用于 A/B 对比与排障；正常练习必须开。 */
    val noiseSuppression: Boolean = true,
    /** 吉他的最低空弦 E2=82.4 Hz，55 Hz 高通只切掉隆隆声与直流，不削基频。 */
    val highPassHz: Double = 55.0,
    /** 工频陷波中心（默认中国 50 Hz；设为 0 关闭）。55 Hz 高通对 50 Hz 只衰减约 1 dB。 */
    val mainsNotchHz: Double = 50.0,
)

/**
 * 平台采集层交给公共管线的**一块原始 PCM**。
 *
 * [samples] 是交错采样（channel_count 个一组）；平台只负责把麦克风缓冲搬出来，
 * 不在这里做降噪、不改变采样率。采样率与声道数以平台实际值为准。
 *
 * [startTimeSeconds] 是本块第一个采样在本次采集会话内的相对时间。平台的实现可以
 * 用「已交付样本数 / 采样率」推算，保证块与块连续；丢块时用 [droppedSamples]
 * 明说，不把时间轴悄悄压缩。
 */
data class CapturedPcmBlock(
    val samples: FloatArray,
    val sampleRateHz: Int,
    val channelCount: Int,
    val startTimeSeconds: Double,
    /** 本块之前平台层丢掉的样本数（不是公共管线的处理错误）。 */
    val droppedSamples: Long = 0,
)

/** 一块 PCM 的电平快照，给界面与排障用；dBFS 用 20*log10，-120 表示数字静音。 */
data class LevelReading(
    val rmsDbfs: Double,
    val peakDbfs: Double,
)

/** 公共管线的输出：分块后的契约事件 + 本块的降噪/电平统计。 */
data class PipelineOutput(
    val chunks: List<PcmChunk>,
    val inputLevel: LevelReading,
    val noiseFloorDbfs: Double,
    val dspNanos: Long,
)

/** 浮点交错 PCM 的规范化：声道下混、NaN/Inf 清理、[-1,1] 限幅。 */
object PcmNormalizer {

    /**
     * 把交错 PCM 下混成单声道。单声道原样返回副本；双声道取平均；多声道取算术平均。
     * 不修改入参，NaN/Inf 记为 0，结果限幅到 [-1,1]。
     */
    fun downmixToMono(interleaved: FloatArray, channelCount: Int): FloatArray {
        if (channelCount <= 1) return sanitize(interleaved)
        if (interleaved.isEmpty()) return FloatArray(0)
        val frames = interleaved.size / channelCount
        val out = FloatArray(frames)
        for (frame in 0 until frames) {
            var sum = 0.0
            for (ch in 0 until channelCount) {
                val v = interleaved[frame * channelCount + ch]
                if (v.isFinite()) sum += v
            }
            out[frame] = (sum / channelCount).toFloat().coerceIn(-1f, 1f)
        }
        return out
    }

    /** 清理 NaN/Inf 并限幅；不改变长度。 */
    fun sanitize(samples: FloatArray): FloatArray {
        val out = FloatArray(samples.size)
        for (i in samples.indices) {
            val v = samples[i]
            out[i] = if (v.isFinite()) v.coerceIn(-1f, 1f) else 0f
        }
        return out
    }

    /**
     * 16-bit 小端交错 PCM → Float。奇数尾字节丢弃，不崩。
     * 这是 JVM/安卓 `AudioRecord`/`TargetDataLine` 与后续 WAV 落盘共用的解码。
     */
    fun decodePcm16Le(bytes: ByteArray, channelCount: Int = 1): FloatArray {
        require(channelCount > 0) { "channelCount 必须 > 0" }
        val frames = bytes.size / (2 * channelCount)
        val out = FloatArray(frames * channelCount)
        var outIndex = 0
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val value = ((hi shl 8) or lo).toShort()
            out[outIndex++] = value / 32768f
            i += 2
        }
        return out
    }
}
