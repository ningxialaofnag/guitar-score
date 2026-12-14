package com.guitarscore.core.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 一阶直流阻断。吉他的拾音链与 USB 声卡经常带几十毫伏的直流偏置，
 * 直流本身听不见，却会把噪声门的 RMS 抬高，让门一直半开。
 */
internal class DcBlocker(private val sampleRateHz: Int, cutoffHz: Double = 10.0) {
    private val r: Double = run {
        val rc = 1.0 / (2.0 * PI * cutoffHz.coerceAtLeast(1.0))
        val dt = 1.0 / sampleRateHz.coerceAtLeast(1)
        rc / (rc + dt)
    }
    private var lastInput = 0.0
    private var lastOutput = 0.0

    fun process(x: Double): Double {
        val y = x - lastInput + r * lastOutput
        lastInput = x
        lastOutput = y
        return y
    }

    fun reset() {
        lastInput = 0.0
        lastOutput = 0.0
    }
}

/**
 * RBJ 二阶 Butterworth 高通（Q=0.707）。
 *
 * 为什么不是谱减法：T-0501 的降噪必须**零算法延迟**地接到起音检测前面。
 * 512/1024 点 STFT 的帧移哪怕只有 5.8 ms，加上重叠相加的固有延迟也会吃掉
 * N-14 的 20 ms 采集预算；而谱减的预振铃会把拨弦瞬态抹圆。这里只做
 * 「直流 + 低频隆隆声」去除，宽带噪声交给零延迟的自适应扩展器（见 NoiseSuppressor）。
 */
internal class BiquadHighPass(private val sampleRateHz: Int, cutoffHz: Double) {
    private val b0: Double
    private val b1: Double
    private val b2: Double
    private val a1: Double
    private val a2: Double

    private var z1 = 0.0
    private var z2 = 0.0

    init {
        val nyquist = sampleRateHz / 2.0
        val fc = cutoffHz.coerceIn(1.0, nyquist * 0.9)
        val w0 = 2.0 * PI * fc / sampleRateHz
        val cosW = cos(w0)
        val alpha = sin(w0) / (2.0 * 0.7071067811865476)
        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosW) / 2.0) / a0
        b1 = (-(1.0 + cosW)) / a0
        b2 = b0
        a1 = (-2.0 * cosW) / a0
        a2 = (1.0 - alpha) / a0
    }

    /** 转置直接 II 型，状态为 double，输出仍落在 Float 的动态范围内。 */
    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }
}
