package com.guitarscore.core.audio

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 零延迟降噪：直流阻断 + 55 Hz 高通 + 50 Hz 工频陷波 + 自适应扩展器（soft noise gate）。
 *
 * 选择「扩展器」而不是谱减法的三个理由：
 * 1. **延迟**：起音检测（T-0502）的 60 ms 预算里不能再塞 STFT 的重叠相加延迟与预振铃；
 *    本实现逐样本因果处理，算法延迟 0 样本。
 * 2. **瞬态**：拨弦起音是校准最依赖的信息，谱减的 musical noise 与预振铃会把起音抹圆。
 * 3. **可解释**：噪声门只有一个参数（噪声底），界面能直接显示「门限 -38 dBFS」，
 *    谱减的过减因子/平滑窗口对用户是不可见的。
 *
 * 代价必须说清：它只压**间歇**噪声（空调、底噪、手汗），压不掉与琴声同时存在的
 * 宽带噪声。W5 的验收看的是起音/音高，不是录音棚级降噪；需要更强降噪时，
 * 另加「离线报告模式」的谱减，不放在实时链路。
 */
class NoiseSuppressor(
    private val sampleRateHz: Int,
    highPassHz: Double = 55.0,
    private val enabled: Boolean = true,
    notchHz: Double = 50.0,
) {
    private val dc = DcBlocker(sampleRateHz)
    private val highPass = BiquadHighPass(sampleRateHz, highPassHz)
    private val notch = if (notchHz > 0.0) BiquadNotch(sampleRateHz, notchHz) else null

    /** 只把「像底噪」的块放进历史；绝对值 0.04 约 -28 dBFS，再高就当成信号。 */
    private val history = FloatArray(128)
    private var historyCount = 0
    private var historyIndex = 0

    private var noiseFloorRms = INITIAL_FLOOR

    private var gain = 1.0

    private val gainAttack = 1.0 - exp(-1.0 / (0.001 * sampleRateHz))
    private val gainRelease = 1.0 - exp(-1.0 / (0.08 * sampleRateHz))

    private var scratch = FloatArray(0)

    /** 当前噪声底（dBFS），给界面显示；-120 表示还没测到。 */
    val noiseFloorDbfs: Double
        get() = if (noiseFloorRms <= 0.0) -120.0 else 20.0 * log10(noiseFloorRms)

    /** 当前门增益，0.05..1；排障用。 */
    val currentGain: Double get() = gain

    /** 逐样本原地处理；算法延迟 0 样本。 */
    fun processInPlace(samples: FloatArray) {
        if (!enabled || samples.isEmpty()) return
        if (scratch.size < samples.size) scratch = FloatArray(samples.size)

        var sumSquares = 0.0
        for (i in samples.indices) {
            val highPassed = highPass.process(samples[i].toDouble())
            val filtered = notch?.process(highPassed) ?: highPassed
            scratch[i] = filtered.toFloat()
            sumSquares += filtered * filtered
        }

        val frameRms = sqrt(sumSquares / samples.size)
        updateNoiseFloor(frameRms)

        // 门限至少 -54 dBFS：没有校准过的麦克风底噪可能低到 -70 dB，纯按底噪乘 3
        // 会把门限压到数字噪声里，门永远开着。
        val threshold = max(noiseFloorRms * 3.0, MIN_THRESHOLD)
        // 目标增益按整块 RMS 算，而不是逐样本包络：白噪声的峰值包络会把门顶开
        // （实测逐样本包络只能压 10.7 dB，按块 RMS 后约 19 dB）。
        val target = if (frameRms >= threshold) {
            1.0
        } else {
            val ratio = frameRms / threshold
            (ratio * ratio).coerceIn(MIN_GAIN, 1.0)
        }
        for (i in samples.indices) {
            val coeff = if (target > gain) gainAttack else gainRelease
            gain += (target - gain) * coeff
            samples[i] = (scratch[i] * gain).toFloat()
        }
    }

    fun reset() {
        dc.reset()
        highPass.reset()
        notch?.reset()
        historyCount = 0
        historyIndex = 0
        noiseFloorRms = INITIAL_FLOOR
        gain = 1.0
    }

    private fun updateNoiseFloor(frameRms: Double) {
        if (frameRms.isNaN() || frameRms <= 0.0) return
        // 大信号（琴声）不参与底噪统计，否则弹一段长音就能把门永久顶开。
        if (frameRms >= NOISE_ONLY_CEILING) return

        history[historyIndex] = frameRms.toFloat()
        historyIndex = (historyIndex + 1) % history.size
        if (historyCount < history.size) historyCount++

        if (historyCount < MIN_HISTORY) return

        // 取 20 分位而不是最小值：偶发的一个极静块（掉采样/缓冲边界）不该把门限打到底。
        val sorted = FloatArray(historyCount)
        for (i in 0 until historyCount) sorted[i] = history[i]
        sorted.sort()
        val percentile = sorted[(historyCount * 20 / 100).coerceIn(0, historyCount - 1)].toDouble()
        // 上升快、下降慢：房间突然变吵时门限要跟得上；从吵到静则慢慢回落，
        // 避免一个安静缓冲就把门限打到数字噪声里、下一个音被当成噪声压掉。
        val alpha = if (percentile > noiseFloorRms) 0.2 else 0.02
        noiseFloorRms = (noiseFloorRms + (percentile - noiseFloorRms) * alpha)
            .coerceIn(MIN_FLOOR, MAX_FLOOR)
    }

    private companion object {
        const val INITIAL_FLOOR = 0.005
        const val MIN_FLOOR = 0.0002
        const val MAX_FLOOR = 0.03
        const val MIN_THRESHOLD = 0.002
        const val MIN_GAIN = 0.05
        const val MIN_HISTORY = 8
        const val NOISE_ONLY_CEILING = 0.04
    }
}
