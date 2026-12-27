package com.guitarscore.core.audio

import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PcmChunk
import com.guitarscore.contract.StreamCtx
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 起音检测参数。
 *
 * 默认值是按 44.1 kHz / 512 帧采集块定的：内部再以 256 样本（5.8 ms）为 hop 做一次
 * 1024 点 STFT，因此时间分辨率优于采集块本身，T-0504 的 ±8 ms 对齐才有可用的输入。
 * 采样率不是 44.1 kHz 时所有“秒”参数不变，只有样本数按比例换算（hop 以样本数给出）。
 */
data class OnsetDetectorConfig(
    /** STFT 窗长；1024 @ 44.1 kHz = 23.2 ms。 */
    val fftSize: Int = 1024,
    /**
     * 内部分析 hop。故意小于采集块（512），否则起音时刻只能精确到 11.6 ms。
     * 必须是 [fftSize] 的约数，且不大于采集块长度。
     */
    val hopSizeSamples: Int = 256,
    /** 自适应阈值的观察窗（帧数）；16 × 5.8 ms ≈ 93 ms。 */
    val historyFrames: Int = 16,
    /** 阈值 = 中位数 + k × MAD；k 越大越保守。 */
    val madMultiplier: Double = 5.0,
    /** 归一化谱通量的绝对下限，挡住静音/极弱噪声里的数值抖动。 */
    val minFlux: Double = 0.08,
    /** 能量门：当前窗 RMS 必须高于最近若干帧均值的这个倍数。 */
    val energyGateRatio: Double = 1.15,
    /** 能量门的观察帧数。 */
    val energyHistoryFrames: Int = 4,
    /** 低于这个 RMS 一律不算起音（-70 dBFS）；挡住数字静音与极弱底噪。 */
    val minRms: Double = 3e-4,
    /** 最小起音间隔；40 ms 足够分开古典吉他的轮指/颤音，又不会把一次拨弦拆成两条。 */
    val refractorySeconds: Double = 0.04,
) {
    init {
        require(fftSize >= 256 && fftSize and (fftSize - 1) == 0) { "fftSize 必须是 >=256 的 2 的幂" }
        require(hopSizeSamples in 1..fftSize) { "hopSizeSamples 必须在 1..fftSize" }
        require(historyFrames >= 4) { "historyFrames 至少 4" }
        require(energyHistoryFrames >= 2) { "energyHistoryFrames 至少 2" }
        require(madMultiplier >= 0.0) { "madMultiplier 不能为负" }
        require(refractorySeconds >= 0.0) { "refractorySeconds 不能为负" }
    }
}

/**
 * T-0502：谱通量 + 自适应阈值的起音检测。
 *
 * 三个约束决定了实现形态：
 * 1. **实时**：不做“看未来”的峰拾取，也不整段离线分析；每收到一个 hop 就出结果。
 * 2. **块长无关**：平台给 480/512/1024 样本都能接，内部统一按 [OnsetDetectorConfig.hopSizeSamples]
 *    分析，块边界只影响返回列表挂在哪一块上。
 * 3. **静音必须空**：归一化谱通量 + 自适应阈值 + 能量门 + 最小间隔，四道一起用；
 *    单靠“阈值高于噪声均值”在白噪声上会持续误报（实测 19 次/4 s），所以能量门不可省。
 *
 * 谱通量定义：对平滑后的幅度谱做半波整流差分，再除以两帧幅度和——
 * 归一化后与整体音量无关，弱奏的起音和强奏的起音用同一套阈值。
 *
 * 线程：非线程安全；由采集线程独占。确定性：同输入同参数逐字段相同。
 */
class OnsetDetector(
    private val config: OnsetDetectorConfig = OnsetDetectorConfig(),
    private val sampleRateHz: Int,
) {
    init {
        require(sampleRateHz > 0) { "sampleRateHz 必须 > 0" }
    }

    private val fft = FftPlan(config.fftSize)
    private val window = FloatArray(config.fftSize) { i ->
        // 周期 Hann：0.5 - 0.5cos(2πi/N)，比对称 Hann 少一个样本的偏置。
        (0.5 - 0.5 * cos(2.0 * PI * i / config.fftSize)).toFloat()
    }
    private val binCount = config.fftSize / 2 + 1

    private val hop = config.hopSizeSamples
    private val pending = FloatArray(hop)
    private var pendingCount = 0

    /** 最近 fftSize 个样本，右端是最新样本；不足窗长时左端补零。 */
    private val windowBuffer = FloatArray(config.fftSize)
    private val magnitude = FloatArray(binCount)
    private val smoothed = FloatArray(binCount)
    private val previousMagnitude = FloatArray(binCount)

    private val fluxHistory = DoubleArray(config.historyFrames)
    private var fluxHistoryCount = 0
    private var fluxHistoryWrite = 0
    private val fluxScratch = DoubleArray(config.historyFrames)

    private val rmsHistory = DoubleArray(config.energyHistoryFrames)
    private var rmsHistoryCount = 0
    private var rmsHistoryWrite = 0

    private var hasPreviousFrame = false
    private var frameIndex = 0L
    private var sequence = 0L
    private var totalSamples = 0L
    private var streamStartSeconds = Double.NaN
    private var lastOnsetSeconds = Double.NEGATIVE_INFINITY

    val sampleRate: Int get() = sampleRateHz

    /**
     * 送入一块 PCM，返回**在这一块时间范围内**检出的起音，按时间严格升序。
     *
     * 前置：`chunk.sample_rate_hz == sampleRateHz`；`chunk.samples` 非空。
     * 静音块返回空列表。不修改入参。
     */
    fun onset(chunk: PcmChunk, ctx: StreamCtx): List<OnsetEvent> {
        require(chunk.sample_rate_hz == sampleRateHz) {
            "chunk 采样率 ${chunk.sample_rate_hz} 与检测器 $sampleRateHz 不一致"
        }
        require(chunk.samples.isNotEmpty()) { "chunk 不能为空" }
        if (streamStartSeconds.isNaN()) streamStartSeconds = chunk.start_time_seconds

        val events = ArrayList<OnsetEvent>(2)
        val samples = chunk.samples
        var read = 0
        while (read < samples.size) {
            val take = min(hop - pendingCount, samples.size - read)
            samples.copyInto(pending, pendingCount, read, read + take)
            pendingCount += take
            read += take
            if (pendingCount == hop) {
                detectFrame(events, chunk.start_time_seconds, chunk.samples.size)
                pendingCount = 0
            }
        }
        return events
    }

    /** 新会话/重新采集时清空，避免把上一轮的历史带进新时基。 */
    fun reset() {
        pendingCount = 0
        windowBuffer.fill(0f)
        previousMagnitude.fill(0f)
        smoothed.fill(0f)
        magnitude.fill(0f)
        fluxHistory.fill(0.0)
        fluxHistoryCount = 0
        fluxHistoryWrite = 0
        rmsHistory.fill(0.0)
        rmsHistoryCount = 0
        rmsHistoryWrite = 0
        hasPreviousFrame = false
        frameIndex = 0
        sequence = 0
        totalSamples = 0
        streamStartSeconds = Double.NaN
        lastOnsetSeconds = Double.NEGATIVE_INFINITY
    }

    private fun detectFrame(out: MutableList<OnsetEvent>, chunkStartSeconds: Double, chunkSampleCount: Int) {
        // 窗右移 hop：最旧的 hop 个样本丢掉，把刚凑满的 pending 接到右端。
        windowBuffer.copyInto(windowBuffer, 0, hop, config.fftSize)
        pending.copyInto(windowBuffer, config.fftSize - hop)

        fft.magnitude(windowBuffer, window, magnitude)
        smooth3(magnitude, smoothed)

        val hopStartSample = totalSamples
        totalSamples += hop
        val hopStartSeconds = if (streamStartSeconds.isNaN()) {
            chunkStartSeconds
        } else {
            streamStartSeconds + hopStartSample.toDouble() / sampleRateHz
        }

        val rms = rms(windowBuffer)
        val flux = if (hasPreviousFrame) {
            var positive = 0.0
            var total = 1e-9
            for (i in 0 until binCount) {
                val current = smoothed[i].toDouble()
                val previous = previousMagnitude[i].toDouble()
                val difference = current - previous
                if (difference > 0.0) positive += difference
                total += previous + current
            }
            positive / total
        } else {
            0.0
        }

        val threshold = adaptiveThreshold()
        val energyMean = if (rmsHistoryCount == 0) 0.0 else mean(rmsHistory, rmsHistoryCount)
        val energyOk = rms >= config.minRms &&
            (rmsHistoryCount == 0 || rms > config.energyGateRatio * energyMean)

        val refractoryOk = hopStartSeconds - lastOnsetSeconds >= config.refractorySeconds
        // 暖机：至少看过 3 帧历史再开口，避免第一帧把“从静音开始”误判成起音。
        val warmEnough = hasPreviousFrame && frameIndex >= 3

        if (warmEnough && energyOk && refractoryOk && flux >= threshold && flux >= config.minFlux) {
            val ratio = flux / max(threshold, 1e-9)
            val confidence = (ratio / (ratio + 1.0)).coerceIn(0.0, 0.99)
            val offsetSeconds = refineOffsetSeconds(pending)
            val rawTime = hopStartSeconds + offsetSeconds
            // 契约要求时间落在本块覆盖范围内；跨块 pending 的极端情况下夹到块首。
            val chunkEnd = chunkStartSeconds + chunkSampleCount.toDouble() / sampleRateHz
            val eventTime = rawTime.coerceIn(chunkStartSeconds, chunkEnd)
            if (eventTime > lastOnsetSeconds) {
                out += OnsetEvent(
                    onset_id = "onset-${sequence++}",
                    time_seconds = eventTime,
                    confidence = confidence,
                    strength = flux,
                    frame_index = frameIndex,
                )
                lastOnsetSeconds = eventTime
            }
        }

        // 更新历史：当前帧在阈值计算之后才进入，避免自己抬高自己的门限。
        smoothed.copyInto(previousMagnitude)
        hasPreviousFrame = true
        pushFlux(flux)
        pushRms(rms)
        frameIndex++
    }

    private fun adaptiveThreshold(): Double {
        if (fluxHistoryCount < 3) return config.minFlux
        copyHistory(fluxHistory, fluxHistoryWrite, fluxHistoryCount, fluxScratch)
        insertionSort(fluxScratch, fluxHistoryCount)
        val median = medianOfSorted(fluxScratch, fluxHistoryCount)
        for (i in 0 until fluxHistoryCount) {
            fluxScratch[i] = abs(fluxScratch[i] - median)
        }
        insertionSort(fluxScratch, fluxHistoryCount)
        val mad = medianOfSorted(fluxScratch, fluxHistoryCount)
        return max(config.minFlux, median + config.madMultiplier * mad)
    }

    /**
     * 在刚分析的 hop 内用 0.7 ms 的短时 RMS 找上升沿，把起音从 hop 起点细化到样本级。
     * 找不到就退回 hop 起点；不会返回 hop 以外的位置。
     */
    private fun refineOffsetSeconds(samples: FloatArray): Double {
        val windowSize = max(8, sampleRateHz / 1400) // ≈0.7 ms
        var maxRms = 0.0
        var index = 0
        while (index + windowSize <= samples.size) {
            var sum = 0.0
            for (i in index until index + windowSize) {
                val v = samples[i].toDouble()
                sum += v * v
            }
            val value = sqrt(sum / windowSize)
            if (value > maxRms) maxRms = value
            index += windowSize
        }
        if (maxRms < config.minRms) return 0.0
        val gate = maxRms * 0.25
        index = 0
        while (index + windowSize <= samples.size) {
            var sum = 0.0
            for (i in index until index + windowSize) {
                val v = samples[i].toDouble()
                sum += v * v
            }
            if (sqrt(sum / windowSize) >= gate) {
                return (index + windowSize / 2).toDouble() / sampleRateHz
            }
            index += windowSize
        }
        return 0.0
    }

    private fun pushFlux(value: Double) {
        fluxHistory[fluxHistoryWrite] = value
        fluxHistoryWrite = (fluxHistoryWrite + 1) % fluxHistory.size
        if (fluxHistoryCount < fluxHistory.size) fluxHistoryCount++
    }

    private fun pushRms(value: Double) {
        rmsHistory[rmsHistoryWrite] = value
        rmsHistoryWrite = (rmsHistoryWrite + 1) % rmsHistory.size
        if (rmsHistoryCount < rmsHistory.size) rmsHistoryCount++
    }

    private fun mean(values: DoubleArray, count: Int): Double {
        var sum = 0.0
        for (i in 0 until count) sum += values[i]
        return sum / count
    }

    companion object {
        private const val PI = 3.14159265358979323846

        private fun rms(samples: FloatArray): Double {
            var sum = 0.0
            for (sample in samples) {
                val v = sample.toDouble()
                sum += v * v
            }
            return sqrt(sum / samples.size)
        }

        private fun smooth3(input: FloatArray, output: FloatArray) {
            val last = input.size - 1
            for (i in 0..last) {
                val left = input[if (i == 0) 0 else i - 1]
                val right = input[if (i == last) last else i + 1]
                output[i] = (left + input[i] + right) / 3f
            }
        }

        private fun copyHistory(history: DoubleArray, writeIndex: Int, count: Int, out: DoubleArray) {
            // 环缓冲里最旧的在 count == size 时正好是 writeIndex；未满时从 0 开始。
            var index = if (count == history.size) writeIndex else 0
            for (i in 0 until count) {
                out[i] = history[index]
                index++
                if (index == history.size) index = 0
            }
        }

        private fun insertionSort(values: DoubleArray, count: Int) {
            for (i in 1 until count) {
                val value = values[i]
                var j = i - 1
                while (j >= 0 && values[j] > value) {
                    values[j + 1] = values[j]
                    j--
                }
                values[j + 1] = value
            }
        }

        private fun medianOfSorted(values: DoubleArray, count: Int): Double {
            if (count % 2 == 1) return values[count / 2]
            return 0.5 * (values[count / 2 - 1] + values[count / 2])
        }
    }
}

/**
 * 定点规模的迭代基 2 FFT。只保留实输入所需的 rfft 幅度谱。
 *
 * 没有引入第三方 DSP 库：三端（iPad/安卓/鸿蒙）都要编同一份 common 代码，
 * 1024 点、每秒 172 帧的量级用纯 Kotlin 足够（实测见 docs/handoff/onset-detection.md）。
 */
internal class FftPlan(val size: Int) {
    private val cosine = DoubleArray(size / 2)
    private val sine = DoubleArray(size / 2)
    private val reversed = IntArray(size)
    private val real = DoubleArray(size)
    private val imaginary = DoubleArray(size)

    init {
        require(size >= 4 && size and (size - 1) == 0) { "FFT 长度必须是 2 的幂" }
        var bits = 0
        while ((1 shl bits) < size) bits++
        for (i in 0 until size) {
            reversed[i] = reverseBits(i, bits)
        }
        for (k in 0 until size / 2) {
            val angle = 2.0 * kotlin.math.PI * k / size
            cosine[k] = cos(angle)
            sine[k] = sin(angle)
        }
    }

    private fun reverseBits(value: Int, bits: Int): Int {
        var remaining = value
        var result = 0
        repeat(bits) {
            result = (result shl 1) or (remaining and 1)
            remaining = remaining shr 1
        }
        return result
    }

    fun magnitude(input: FloatArray, window: FloatArray, out: FloatArray) {
        require(input.size == size && window.size == size)
        for (i in 0 until size) {
            real[i] = input[i].toDouble() * window[i]
            imaginary[i] = 0.0
        }
        transform()
        val scale = 2.0 / size
        for (i in out.indices) {
            out[i] = (sqrt(real[i] * real[i] + imaginary[i] * imaginary[i]) * scale).toFloat()
        }
    }

    private fun transform() {
        for (i in 0 until size) {
            val j = reversed[i]
            if (i < j) {
                var temp = real[i]
                real[i] = real[j]
                real[j] = temp
                temp = imaginary[i]
                imaginary[i] = imaginary[j]
                imaginary[j] = temp
            }
        }
        var length = 2
        while (length <= size) {
            val half = length / 2
            val step = size / length
            var start = 0
            while (start < size) {
                var k = 0
                for (offset in 0 until half) {
                    val cosValue = cosine[k]
                    val sinValue = sine[k]
                    val evenIndex = start + offset
                    val oddIndex = evenIndex + half
                    val oddReal = real[oddIndex]
                    val oddImaginary = imaginary[oddIndex]
                    val rotatedReal = oddReal * cosValue + oddImaginary * sinValue
                    val rotatedImaginary = -oddReal * sinValue + oddImaginary * cosValue
                    real[oddIndex] = real[evenIndex] - rotatedReal
                    imaginary[oddIndex] = imaginary[evenIndex] - rotatedImaginary
                    real[evenIndex] += rotatedReal
                    imaginary[evenIndex] += rotatedImaginary
                    k += step
                }
                start += length
            }
            length = length shl 1
        }
    }
}
