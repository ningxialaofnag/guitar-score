package com.guitarscore.core.audio

import com.guitarscore.contract.PcmWindow
import com.guitarscore.contract.PitchResult
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 音高检测参数。默认值按古典吉他（E2 82.4 Hz … 20 品 C6 1046.5 Hz）与 44.1 kHz 定；
 * 采样率变化时只有样本数按比例换算，「秒」语义不变。
 *
 * 为什么分析窗是 70 ms 而不是更短：YIN 的差函数需要至少 3 个周期才稳。E2 的周期
 * 12.1 ms，3 个周期 36 ms；再加差分积分长度要扣掉最大延迟（588 样本 = 13.3 ms），
 * 70 ms 留出 4.2 个周期，低音区才有判断力。70 ms 窗 + 计算 5 ms 远低于 120 ms 预算。
 */
data class PitchDetectorConfig(
    /** 分析窗长（秒）。长于它的窗口只分析**前**段，见 [PitchDetector.pitch]。 */
    val analysisSeconds: Double = 0.07,
    /** 搜索下限：比最低空弦 E2（82.4 Hz）再低一点，留出弦不准/降弦的余量。 */
    val minFrequencyHz: Double = 75.0,
    /** 搜索上限：20 品 C6 是 1046.5 Hz，留到 1200 Hz 覆盖泛音误判的排查。 */
    val maxFrequencyHz: Double = 1200.0,
    /** 低于这个 RMS 一律不算音（-70 dBFS）；与起音检测同一门槛，避免两边不一致。 */
    val minRms: Double = 3e-4,
    /** YIN 的绝对阈值，用来圈定「明显周期性」的候选。 */
    val yinThreshold: Double = 0.15,
    /** 归一化差函数超过这个值就认为没有音高（噪声/复音/极弱音）。 */
    val maxAperiodicity: Double = 0.45,
    /** 候选滞后与全局最小的允许差；只收「接近最周期性」的局部极小。 */
    val candidateMargin: Double = 0.06,
    /** 概率分布的峰宽：差函数值差到这个量级，两个候选就该分摊概率质量。 */
    val peakWidth: Double = 0.05,
    /** 音高先验的中心（Hz）：古典吉他音域 82…1047 Hz 的几何中点 ≈ 293 Hz。 */
    val priorCenterHz: Double = 293.0,
    /** 先验的八度宽度：越大越少用先验纠偏，越小越偏向中音区。 */
    val priorOctaveWidth: Double = 1.5,
    /** 谐波倍数的相对容差（3% ≈ 半个半音），用于合并谐波等价的候选。 */
    val harmonicTolerance: Double = 0.03,
    /** YIN 可靠的周期数；不足按比例下调置信度，不虚报。 */
    val minReliablePeriods: Double = 3.0,
    /** 低于这个置信度就不判「检出」，与 F-10 的 0.6 门限一致。 */
    val minConfidence: Double = 0.6,
    /**
     * 谐波能量占比低于这个值就认为「检出的基频没有频谱支撑」，置信度归零。
     * 这一道专门挡「两个相差几十赫兹的音被当成中间那个音」这类 pYIN 盲区，见类注释。
     *
     * 数值按默认 70 ms 窗标定：单个纯音的「峰值能量 / 全窗能量」上限约 **0.50**
     * （Hann 主瓣的能量有一半落在峰值 bin 之外），实测真实拨弦在 0.45–0.50，
     * 500+530 的双音只有 0.22。所以区间取 0.25…0.40，而不是想当然的 0.3…0.6。
     */
    val minHarmonicRatio: Double = 0.25,
    /** 谐波能量占比达到这个值就认为频谱支撑充分，不再打折。 */
    val referenceHarmonicRatio: Double = 0.40,
    /** 谐波校验最多检查到第几次谐波。 */
    val maxHarmonicsForCheck: Int = 10,
) {
    init {
        require(analysisSeconds > 0.0) { "analysisSeconds 必须 > 0" }
        require(minFrequencyHz > 0.0 && maxFrequencyHz > minFrequencyHz) {
            "频率范围必须满足 0 < minFrequencyHz < maxFrequencyHz"
        }
        require(minRms >= 0.0) { "minRms 不能为负" }
        require(yinThreshold in 0.0..1.0) { "yinThreshold 必须在 0..1" }
        require(maxAperiodicity in 0.0..1.0) { "maxAperiodicity 必须在 0..1" }
        require(candidateMargin >= 0.0) { "candidateMargin 不能为负" }
        require(peakWidth > 0.0) { "peakWidth 必须 > 0" }
        require(priorCenterHz > 0.0) { "priorCenterHz 必须 > 0" }
        require(priorOctaveWidth > 0.0) { "priorOctaveWidth 必须 > 0" }
        require(harmonicTolerance >= 0.0) { "harmonicTolerance 不能为负" }
        require(minReliablePeriods > 0.0) { "minReliablePeriods 必须 > 0" }
        require(minConfidence in 0.0..1.0) { "minConfidence 必须在 0..1" }
        require(minHarmonicRatio in 0.0..1.0) { "minHarmonicRatio 必须在 0..1" }
        require(referenceHarmonicRatio > minHarmonicRatio) {
            "referenceHarmonicRatio 必须大于 minHarmonicRatio"
        }
        require(maxHarmonicsForCheck >= 1) { "maxHarmonicsForCheck 至少 1" }
    }
}

/**
 * T-0503：概率 YIN 音高检测（单声部）。
 *
 * ## 算法四步
 * 1. **累积均值归一化差函数（CMNDF）**：`d'(τ) = d(τ) / ((1/τ)Σ_{k≤τ} d(k))`，
 *    `d(τ)=Σ_j (x[j]-x[j+τ])²`。归一化让 `d'` 与音量无关，静音/弱奏与强奏共用一套门限。
 * 2. **谐波等价的候选合并**：纯周期信号在每个周期倍数上都有几乎同样深的谷，
 *    如果全都保留，概率会被摊薄到「一个音也不像」。所以从最小滞后开始扫，
 *    只要有一个更小的滞后 τ₀ = τ/k 的谷不比它浅（+容差），就丢掉 τ——
 *    这正是 YIN「取第一个过阈谷」的规则，但用相对比较而不是绝对阈值来实现。
 * 3. **后验分布**：剩下的候选按差函数值的高斯权重 × 音高的对数正态先验，
 *    归一化成概率；最大后验即结果，后验质量就是「单义程度」。
 * 4. **抛物线插值**：在最佳滞后附近用三点插值拿到亚样本精度，否则 A4 的 1 个滞后
 *    步长就是 17 音分，达不到 ±5 音分的验收口径。
 *
 * ## 置信度由四项相乘
 * `置信度 = 后验质量 × 周期性清晰度 × 周期数可靠性因子 × 谐波能量占比折扣`
 * - 后验质量：存在另一个势均力敌的候选（半音歧义/复音）时自然下降；
 * - 清晰度 `(maxAperiodicity - d'min)/maxAperiodicity`：噪声/复音直接归零；
 * - 周期数因子 `min(1, W/τ / minReliablePeriods)`：窗口太短时如实降级；
 * - **谐波能量占比**（见下）：时域周期性成立但频谱没有支撑时归零。
 * 契约要求 `detected == false` 时 `confidence < 0.6`，所以未检出时会把置信度夹到 0.59。
 *
 * ## 为什么还要一道频域校验
 * 两个相差 Δf 的音（例如 500 Hz + 530 Hz）在时域上是「载波 f̄ 被 30 Hz 包络调制」，
 * 一个载波周期（≈1.9 ms）内波形几乎复现，YIN 的差函数因此很小 —— 实测它会给出
 * 516 Hz、置信度 0.95 的**虚报**。纯 pYIN 靠 HMM 的时间约束来兜，单窗口没有这个信息，
 * 所以在同一窗上再做一次 4096 点 FFT：只有落在 `k·f0` 附近的能量占比够高，
 * 才承认这个基频。实测这一道把 500+530 从 0.95 压到 0.1 以下，而真实拨弦几乎不受影响
 * （谐波能量占比 0.9 以上），代价是每窗多 0.2 ms FFT。
 *
 * ## 不做什么
 * pYIN 原文的 HMM/Viterbi 平滑需要「时间上连续的多帧」，单窗口检测没有这个上下文；
 * 时间连续性由 T-0504 的增量对齐负责。因此**孤立的八度误判仍有可能**：一个真正
 * 低八度、且缺失基频的信号，可能被判高一个八度——这一点写进了交付说明，不假装解决。
 *
 * 线程：非线程安全（内部有可复用缓冲）；确定性：同输入同参数逐字段相同。
 */
class PitchDetector(
    private val config: PitchDetectorConfig = PitchDetectorConfig(),
    private val sampleRateHz: Int,
) {
    init {
        require(sampleRateHz > 0) { "sampleRateHz 必须 > 0" }
        require(config.maxFrequencyHz < sampleRateHz / 4.0) {
            "maxFrequencyHz ${config.maxFrequencyHz} 太高：奈奎斯特要求它 < ${sampleRateHz / 4.0}"
        }
    }

    /** 契约里回报的算法标识。 */
    val algorithm: String = "probabilistic_yin/1.0"

    /** 每次分析实际会吃进的样本数；[PitchTracker] 用它切窗。 */
    val analysisSamples: Int = max(MIN_SAMPLES, (config.analysisSeconds * sampleRateHz).roundToInt())

    /** 与采样率无关的窗口时长，供上层打印/断言。 */
    val analysisSeconds: Double = analysisSamples.toDouble() / sampleRateHz

    private val lagMin: Int = max(2, floor(sampleRateHz / config.maxFrequencyHz).toInt())
    private val lagMaxByFrequency: Int = floor(sampleRateHz / config.minFrequencyHz).toInt()

    /** 差函数按最大滞后定长度，`d(0)` 占位不用。 */
    private val difference = DoubleArray(lagMaxByFrequency + 1)

    /** 归一化差函数（CMNDF）。 */
    private val normalized = DoubleArray(lagMaxByFrequency + 1)

    /** 候选滞后（升序）与权重。 */
    private val candidateLags = IntArray(lagMaxByFrequency + 1)
    private val candidateWeights = DoubleArray(lagMaxByFrequency + 1)

    // ── 频域谐波校验用的缓冲 ──────────────────────────────────────────
    /**
     * 谐波校验最多看前 [FFT_SIZE] 个样本（FFT 长度固定 4096）。调音器的 90 ms 窗在
     * 48 kHz 设备上是 4320 个样本，旧代码的 `length > FFT_SIZE` 守卫直接把整帧判成
     * 「没有频谱支撑」，音高永远检不出（T-0303 真录音回放发现）。现在谐波校验只取
     * 前 4096 个样本（85 ms）做谱检查，YIN 仍用整个分析窗；44.1 kHz × 90 ms（3969）
     * 的窗口与基线逐值不变。
     */
    private val fftSamples: Int = minOf(analysisSamples, FFT_SIZE)
    private val fft = FftPlan(FFT_SIZE)
    private val fftInput = FloatArray(FFT_SIZE)

    /** 周期 Hann，覆盖 [fftSamples] 个样本，其余补零到 [FFT_SIZE]。 */
    private val fftWindow = FloatArray(FFT_SIZE) { i ->
        if (i >= fftSamples) {
            0f
        } else {
            (0.5 - 0.5 * kotlin.math.cos(2.0 * kotlin.math.PI * i / fftSamples)).toFloat()
        }
    }
    private val spectrum = FloatArray(FFT_SIZE / 2 + 1)
    private val binHz = sampleRateHz.toDouble() / FFT_SIZE

    val sampleRate: Int get() = sampleRateHz

    /**
     * 在一个分析窗口上估计音高。
     *
     * 前置：`window.samples` 非空、`window.sample_rate_hz == sampleRateHz`。
     * 窗口长于 [analysisSamples] 时**只分析前段**：`time_seconds` 按契约原样回显窗口起始时间，
     * 只分析尾段会让回显的时间与所分析的音频对不上，而调时基是调用方的责任。
     *
     * 后置：`detected == false` 时 `midi_pitch/frequency_hz/cents_offset` 全为 null 且
     * `confidence < 0.6`；`detected == true` 时三者非空、`midi_pitch in 0..127`。
     * 不修改入参。
     */
    fun pitch(window: PcmWindow): PitchResult {
        require(window.sample_rate_hz == sampleRateHz) {
            "window 采样率 ${window.sample_rate_hz} 与检测器 $sampleRateHz 不一致"
        }
        val start = window.start_time_seconds
        val samples = window.samples
        if (samples.isEmpty()) return notDetected(start, 0.0)

        val length = min(samples.size, analysisSamples)
        if (length < MIN_SAMPLES) return notDetected(start, 0.0)

        val rms = rms(samples, length)
        if (rms < config.minRms) return notDetected(start, 0.0)

        // 搜索范围要同时受「频率范围」和「窗长」约束：积分长度 W = N - τmax 必须为正。
        val lagMax = min(lagMaxByFrequency, length / 2)
        if (lagMax <= lagMin) return notDetected(start, 0.0)
        val integrationLength = length - lagMax

        computeDifference(samples, integrationLength, lagMax)
        normalizeDifference(lagMax)

        val globalLag = globalMinimumLag(lagMax)
        val globalValue = normalized[globalLag]
        val clarity = ((config.maxAperiodicity - globalValue) / config.maxAperiodicity)
            .coerceIn(0.0, 1.0)

        if (globalValue > config.maxAperiodicity) {
            // 没有周期性：噪声、复音或极弱音。如实返回「没检出」，置信度按清晰度给 0。
            return notDetected(start, clarity * 0.5)
        }

        val candidateCount = collectCandidates(globalValue, lagMax)
        if (candidateCount == 0) return notDetected(start, 0.0)

        val bestIndex = argMaxPosterior(candidateCount, globalValue)
        val bestLag = candidateLags[bestIndex]
        val bestPosterior = candidateWeights[bestIndex]

        val refinedLag = refineLag(bestLag, lagMax)
        val frequency = sampleRateHz / refinedLag
        if (frequency !in config.minFrequencyHz..config.maxFrequencyHz) {
            return notDetected(start, 0.0)
        }

        val periods = integrationLength / refinedLag
        val reliability = if (periods >= config.minReliablePeriods) {
            1.0
        } else {
            (periods / config.minReliablePeriods).coerceIn(0.0, 1.0)
        }
        val harmonicFactor = harmonicSupport(samples, length, frequency)
        val rawConfidence = (bestPosterior * clarity * reliability * harmonicFactor)
            .coerceIn(0.0, 1.0)

        val midiFloat = 69.0 + 12.0 * log2(frequency / 440.0)
        val midiPitch = midiFloat.roundToInt()
        val aperiodicityOk = globalValue <= config.maxAperiodicity
        val detected = aperiodicityOk && rawConfidence >= config.minConfidence && midiPitch in 0..127
        if (!detected) {
            // 契约的硬约束：未检出的置信度必须 < 0.6，不能让上层误当「确定」。
            return notDetected(start, min(rawConfidence, NOT_DETECTED_CONFIDENCE_CAP))
        }
        val centsOffset = (midiFloat - midiPitch) * 100.0
        return PitchResult(
            detected = true,
            midi_pitch = midiPitch,
            frequency_hz = frequency,
            cents_offset = centsOffset,
            confidence = rawConfidence,
            time_seconds = start,
            algorithm = algorithm,
        )
    }

    // ── 差函数与归一化 ────────────────────────────────────────────────

    /**
     * 填 [difference][1..lagMax]。
     *
     * 积分长度固定为 `W = N - τmax`：所有滞后都吃同样的样本数，比较才公平；
     * 若按 `N - τ` 逐滞后缩短，大滞后会因为样本更少而偏乐观。
     */
    private fun computeDifference(samples: FloatArray, integrationLength: Int, lagMax: Int) {
        difference[0] = 0.0
        for (lag in 1..lagMax) {
            var sum = 0.0
            var i = 0
            while (i < integrationLength) {
                val delta = samples[i].toDouble() - samples[i + lag].toDouble()
                sum += delta * delta
                i++
            }
            difference[lag] = sum
        }
    }

    /** CMNDF：`d'(0)=1`，`d'(τ)=d(τ)·τ/Σ_{k=1..τ}d(k)`。 */
    private fun normalizeDifference(lagMax: Int) {
        normalized[0] = 1.0
        var runningSum = 0.0
        for (lag in 1..lagMax) {
            runningSum += difference[lag]
            normalized[lag] = if (runningSum <= 0.0) 1.0 else difference[lag] * lag / runningSum
        }
    }

    private fun globalMinimumLag(lagMax: Int): Int {
        var bestLag = lagMin
        var bestValue = Double.MAX_VALUE
        for (lag in lagMin..lagMax) {
            val value = normalized[lag]
            if (value < bestValue) {
                bestValue = value
                bestLag = lag
            }
        }
        return bestLag
    }

    /**
     * 收集候选：局部极小、够周期、且与全局最小差得不多；再合并谐波等价项。
     * 结果写进 [candidateLags]，顺序保持升序，返回数量。
     */
    private fun collectCandidates(globalValue: Double, lagMax: Int): Int {
        val accept = min(config.maxAperiodicity, globalValue + config.candidateMargin)
        var count = 0
        for (lag in lagMin..lagMax) {
            val value = normalized[lag]
            if (value > accept) continue
            val left = if (lag == 0) Double.MAX_VALUE else normalized[lag - 1]
            val right = if (lag == lagMax) Double.MAX_VALUE else normalized[lag + 1]
            if (!(value <= left && value <= right)) continue
            // 谐波等价合并：更小的滞后（更高的音）不比自己差 → 丢弃自己。
            var redundant = false
            var k = 2
            while (k <= MAX_HARMONIC && lag / k >= lagMin) {
                val sub = (lag.toDouble() / k).roundToInt()
                if (sub >= lagMin && abs(lag.toDouble() / k - sub) <= config.harmonicTolerance * sub) {
                    if (normalized[sub] <= value + config.candidateMargin / 2.0) {
                        redundant = true
                        break
                    }
                }
                k++
            }
            if (redundant) continue
            candidateLags[count] = lag
            count++
        }
        return count
    }

    /** 权重 = 差函数高斯 × 音高对数正态先验；归一化后写回 [candidateWeights]。 */
    private fun argMaxPosterior(count: Int, globalValue: Double): Int {
        var total = 0.0
        for (index in 0 until count) {
            val lag = candidateLags[index]
            val delta = normalized[lag] - globalValue
            val peak = exp(-(delta * delta) / (2.0 * config.peakWidth * config.peakWidth))
            val frequency = sampleRateHz.toDouble() / lag
            val octaves = ln(frequency / config.priorCenterHz) / LN2
            val prior = exp(
                -(octaves * octaves) /
                    (2.0 * config.priorOctaveWidth * config.priorOctaveWidth),
            )
            val weight = peak * prior
            candidateWeights[index] = weight
            total += weight
        }
        if (total <= 0.0) {
            // 理论上到不了（权重是两次 exp，不会同时下溢到 0）；真到了就退回等概率。
            val uniform = 1.0 / count
            for (index in 0 until count) candidateWeights[index] = uniform
            return 0
        }
        var bestIndex = 0
        var bestWeight = -1.0
        for (index in 0 until count) {
            candidateWeights[index] /= total
            if (candidateWeights[index] > bestWeight) {
                bestWeight = candidateWeights[index]
                bestIndex = index
            }
        }
        return bestIndex
    }

    /**
     * 频谱对基频的支撑度：落在 `k·f0` 附近（±1 bin）的能量占全窗能量的比例，
     * 映射到 0..1 的折扣因子。
     *
     * 用**能量（幅度平方）**而不是幅度和：幅度和会被宽带底噪淹掉（-40 dB 底噪就能把
     * 8 个谐波的幅度占比压到 0.3 以下），能量占比对平摊在 2000 个 bin 上的底噪免疫。
     * 归一化到 [minHarmonicRatio, referenceHarmonicRatio] 而不是直接当概率用，
     * 是因为真实录音里弦与箱体的噪声也会占掉一部分能量。
     */
    private fun harmonicSupport(samples: FloatArray, length: Int, frequencyHz: Double): Double {
        val usable = min(length, FFT_SIZE)
        fftInput.fill(0f)
        samples.copyInto(fftInput, 0, 0, usable)
        fft.magnitude(fftInput, fftWindow, spectrum)

        var total = 0.0
        for (bin in 1 until spectrum.size) {
            val value = spectrum[bin].toDouble()
            total += value * value
        }
        if (total <= 0.0) return 0.0

        var harmonic = 0.0
        var index = 1
        val nyquist = sampleRateHz / 2.0
        while (index <= config.maxHarmonicsForCheck) {
            val hz = frequencyHz * index
            if (hz >= nyquist) break
            val center = (hz / binHz).roundToInt()
            if (center in 1 until spectrum.size) {
                // ±1 bin：容忍 Hann 主瓣泄漏与弦的非谐性（高次谐波会偏锐几个音分）。
                var peak = 0.0
                val from = max(1, center - 1)
                val to = min(spectrum.size - 1, center + 1)
                for (bin in from..to) {
                    val value = spectrum[bin].toDouble()
                    val energy = value * value
                    if (energy > peak) peak = energy
                }
                harmonic += peak
            }
            index++
        }
        val ratio = harmonic / total
        if (ratio <= config.minHarmonicRatio) return 0.0
        if (ratio >= config.referenceHarmonicRatio) return 1.0
        return (ratio - config.minHarmonicRatio) /
            (config.referenceHarmonicRatio - config.minHarmonicRatio)
    }

    /** 三点抛物线插值，把滞后细化到亚样本；`Δ` 夹在 ±0.5 内保证不越过相邻谷。 */    private fun refineLag(lag: Int, lagMax: Int): Double {
        if (lag <= lagMin || lag >= lagMax) return lag.toDouble()
        val left = normalized[lag - 1]
        val center = normalized[lag]
        val right = normalized[lag + 1]
        val denominator = left - 2.0 * center + right
        if (denominator == 0.0) return lag.toDouble()
        val delta = 0.5 * (left - right) / denominator
        return lag + delta.coerceIn(-0.5, 0.5)
    }

    private fun notDetected(timeSeconds: Double, confidence: Double): PitchResult = PitchResult(
        detected = false,
        midi_pitch = null,
        frequency_hz = null,
        cents_offset = null,
        confidence = confidence.coerceIn(0.0, NOT_DETECTED_CONFIDENCE_CAP),
        time_seconds = timeSeconds,
        algorithm = algorithm,
    )

    companion object {
        /** 低于这个样本数没法做任何判断（连最高的音的 2 个周期都没有）。 */
        const val MIN_SAMPLES: Int = 256

        /** 谐波等价合并最多检查到第几倍周期。 */
        const val MAX_HARMONIC: Int = 8

        /** 频域校验的 FFT 点数（4096）；长于这的分析窗只取前 4096 样本做谐波校验。 */
        const val FFT_SIZE: Int = 4096

        /** 契约要求未检出的置信度 < 0.6；夹到这个值而不是 0.6，避免浮点边界。 */
        const val NOT_DETECTED_CONFIDENCE_CAP: Double = 0.59

        private const val LN2 = 0.6931471805599453

        private fun rms(samples: FloatArray, length: Int): Double {
            var sum = 0.0
            for (i in 0 until length) {
                val v = samples[i].toDouble()
                sum += v * v
            }
            return sqrt(sum / length)
        }
    }
}
