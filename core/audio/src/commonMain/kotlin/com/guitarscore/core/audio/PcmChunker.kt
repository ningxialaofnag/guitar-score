package com.guitarscore.core.audio

import com.guitarscore.contract.PcmChunk

/**
 * 把平台回调里大小不定的 PCM 块，切成契约规定的固定帧长 [PcmChunk]。
 *
 * 平台回调的真实块长由驱动决定（AVAudioEngine 可能给 480/512/1024，安卓 AudioRecord
 * 可能给任意 byte 数），而 T-0502 的谱通量需要固定 hop 才能比较帧间能量。切块只做
 * 缓冲与编号，不做重采样、不做降噪。
 *
 * 时间戳规则：第一块从 [push] 的 `startTimeSeconds` 开始，之后每块按
 * `frameSizeSamples / sampleRateHz` 递增；不按墙钟递增，因为缓冲抖动会让相邻块
 * 的时间戳忽长忽短，起音时刻就不能直接比较。
 */
class PcmChunker(
    private val sampleRateHz: Int,
    private val frameSizeSamples: Int,
) {
    init {
        require(sampleRateHz > 0) { "sampleRateHz 必须 > 0" }
        require(frameSizeSamples > 0) { "frameSizeSamples 必须 > 0" }
    }

    private val buffer = FloatArray(frameSizeSamples)
    private var filled = 0
    private var emittedSamples = 0L
    private var sequence = 0L
    private var streamStartSeconds: Double? = null

    /** 已缓冲但还不够一块的样本数。 */
    val pendingSamples: Int get() = filled

    /**
     * 压入一段单声道浮点 PCM，返回本次凑满的所有块（可能 0 个或多个）。
     * [startTimeSeconds] 只对第一次压入生效；后续块沿用同一时基。
     */
    fun push(samples: FloatArray, startTimeSeconds: Double): List<PcmChunk> {
        if (samples.isEmpty()) return emptyList()
        if (streamStartSeconds == null) streamStartSeconds = startTimeSeconds
        val out = ArrayList<PcmChunk>(samples.size / frameSizeSamples + 1)
        for (sample in samples) {
            buffer[filled++] = sample
            if (filled == frameSizeSamples) {
                val time = (streamStartSeconds ?: 0.0) + emittedSamples.toDouble() / sampleRateHz
                out += PcmChunk(
                    chunk_id = "cap-$sequence",
                    sample_rate_hz = sampleRateHz,
                    channel_count = 1,
                    samples = buffer.copyOf(),
                    start_time_seconds = time,
                    sequence_number = sequence,
                )
                sequence++
                emittedSamples += frameSizeSamples
                filled = 0
            }
        }
        return out
    }

    /** 新会话/重新开始采集时清空；不把上一轮的半块带进新时基。 */
    fun reset(startTimeSeconds: Double = 0.0) {
        filled = 0
        emittedSamples = 0L
        sequence = 0L
        streamStartSeconds = startTimeSeconds
    }
}

/** 输入电平：RMS 与 peak 都换算成 dBFS，0 dBFS = 满幅。 */
object LevelMeter {
    private const val FLOOR = 1e-7 // -140 dBFS，避免 log10(0)

    fun measure(samples: FloatArray): LevelReading {
        if (samples.isEmpty()) return LevelReading(-120.0, -120.0)
        var sumSquares = 0.0
        var peak = 0.0
        for (sample in samples) {
            val v = sample.toDouble()
            sumSquares += v * v
            val abs = kotlin.math.abs(v)
            if (abs > peak) peak = abs
        }
        val rms = kotlin.math.sqrt(sumSquares / samples.size)
        return LevelReading(
            rmsDbfs = dbfs(rms),
            peakDbfs = dbfs(peak),
        )
    }

    fun dbfs(amplitude: Double): Double =
        if (amplitude <= FLOOR) -120.0 else 20.0 * kotlin.math.log10(amplitude)
}
