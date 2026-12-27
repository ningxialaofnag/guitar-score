package com.guitarscore.app.metronome

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 节拍器规格（T-0303 工具）。
 *
 * 范围取法（调研结论，见 docs/handoff/tuner-metronome.md）：20–300 BPM（py-metronome
 * 的范围）、每小节 1–16 拍（py-metronome 为 1–16）、细分 1/2/3/4（四分/八分/三连/十六分）。
 */
data class MetronomeSpec(
    val bpm: Int = 100,
    val beatsPerBar: Int = 4,
    val subdivision: Int = 1,
    val accentFirstBeat: Boolean = true,
) {
    init {
        require(bpm in MIN_BPM..MAX_BPM) { "bpm 必须在 $MIN_BPM..$MAX_BPM：$bpm" }
        require(beatsPerBar in 1..MAX_BEATS_PER_BAR) { "beatsPerBar 必须在 1..$MAX_BEATS_PER_BAR：$beatsPerBar" }
        require(subdivision in 1..MAX_SUBDIVISION) { "subdivision 必须在 1..$MAX_SUBDIVISION：$subdivision" }
    }

    /** 一拍多少秒。 */
    val beatSeconds: Double get() = 60.0 / bpm

    /** 一个细分（两次点击之间）多少秒。 */
    val subdivisionSeconds: Double get() = beatSeconds / subdivision

    /** 一个循环（一小节）多少秒。 */
    val barSeconds: Double get() = beatSeconds * beatsPerBar

    /** 一小节的点击次数（含细分）。 */
    val clicksPerBar: Int get() = beatsPerBar * subdivision

    companion object {
        const val MIN_BPM: Int = 20
        const val MAX_BPM: Int = 300
        const val MAX_BEATS_PER_BAR: Int = 16
        const val MAX_SUBDIVISION: Int = 4
    }
}

/** 一拍在循环里的位置与进度（界面高亮/摆动用）。 */
data class MetronomeBeat(
    /** 0 起拍号（小节内第几拍）。 */
    val beatIndex: Int,
    /** 0 = 正拍；1.. 细分。 */
    val subdivisionIndex: Int,
    /** 这一次点击是不是重音（首拍 + accentFirstBeat）。 */
    val accent: Boolean,
    /** 当前这一次点击区间内的进度 0..1。 */
    val progress: Double,
    /** 0 起点击序号（小节内，含细分）。 */
    val cycleIndex: Int,
)

/**
 * 给定音频时钟在循环内的位置（秒），算当前拍。
 * 位置先按一小节取模（循环播放时音频时钟可能持续增长），进不了负数区间。
 */
fun metronomeBeatAt(spec: MetronomeSpec, positionSeconds: Double): MetronomeBeat {
    val bar = spec.barSeconds
    var position = positionSeconds % bar
    if (position < 0.0) position += bar
    val cycle = spec.subdivisionSeconds
    val rawIndex = position / cycle
    val cycleIndex = rawIndex.toInt().coerceIn(0, spec.clicksPerBar - 1)
    val progress = (rawIndex - cycleIndex).coerceIn(0.0, 1.0)
    val beatIndex = cycleIndex / spec.subdivision
    val subIndex = cycleIndex % spec.subdivision
    val accent = subIndex == 0 && beatIndex == 0 && spec.accentFirstBeat
    return MetronomeBeat(
        beatIndex = beatIndex,
        subdivisionIndex = subIndex,
        accent = accent,
        progress = progress,
        cycleIndex = cycleIndex,
    )
}

/** 一次点击在循环 PCM 里的位置与类型。 */
data class ClickSample(
    val offsetSamples: Int,
    val accent: Boolean,
    val isSubdivision: Boolean,
    val beatIndex: Int,
)

/**
 * 点击音合成：一个小节生成一段可无缝循环的 PCM16 单声道音频（[synthesizePcm16] / [wav]）。
 *
 * 为什么生成「一小节的循环音频」再交给平台循环播放，而不是用普通定时器每隔 N 毫秒
 * 播一次短音：定时器会被系统调度推迟（尤其锁屏/各种后台），拍与拍之间的间隔会抖；
 * 循环音频把点击**放在等间隔的精确采样点**上（py-metronome 的结论：click 放在送往
 * 扬声器的声音里的精确采样位置，tempo 才不会漂）。iOS 用 AVAudioPlayer 循环、
 * 安卓用 AudioTrack 静态模式 + setLoopPoints，都是采样级无缝循环。
 *
 * 点击是衰减正弦（1 kHz 正拍 / 1.5 kHz 重音，幅度 1.5 倍，与开源实现一致）：
 * 正拍 1000 Hz，重音 1500 Hz 且更响，细分更轻；包络 = 0.8 ms 线性起音 × 指数衰减。
 */
object ClickTrack {
    const val SAMPLE_RATE: Int = 44_100
    private const val CLICK_SECONDS: Double = 0.04
    private const val NORMAL_HZ: Double = 1000.0
    private const val ACCENT_HZ: Double = 1500.0
    private const val NORMAL_AMP: Double = 0.55
    private const val ACCENT_AMP: Double = 0.85
    private const val SUB_AMP: Double = 0.24
    private const val DECAY_PER_SECOND: Double = 70.0
    private const val ATTACK_SECONDS: Double = 0.0008

    /** 一小节里各次点击的采样位置（四舍五入到样本，间隔绝不累计漂移）。 */
    fun clickSamples(spec: MetronomeSpec, sampleRate: Int = SAMPLE_RATE): List<ClickSample> {
        require(sampleRate > 0) { "sampleRate 必须 > 0" }
        val result = ArrayList<ClickSample>(spec.clicksPerBar)
        val interval = spec.subdivisionSeconds * sampleRate
        for (i in 0 until spec.clicksPerBar) {
            val beatIndex = i / spec.subdivision
            val subIndex = i % spec.subdivision
            val onBeat = subIndex == 0
            result += ClickSample(
                offsetSamples = (i * interval).roundToInt(),
                accent = onBeat && beatIndex == 0 && spec.accentFirstBeat,
                isSubdivision = !onBeat,
                beatIndex = beatIndex,
            )
        }
        return result
    }

    /** 一小节循环的 PCM16（单声道）；循环长度 = round(barSeconds × sampleRate) 个样本。 */
    fun synthesizePcm16(spec: MetronomeSpec, sampleRate: Int = SAMPLE_RATE): ShortArray {
        require(sampleRate > 0) { "sampleRate 必须 > 0" }
        val total = (spec.barSeconds * sampleRate).roundToInt().coerceAtLeast(1)
        val out = ShortArray(total)
        val click = clickSamples(spec, sampleRate)
        val clickLength = (CLICK_SECONDS * sampleRate).roundToInt().coerceAtLeast(1)
        for (c in click) {
            val frequency = if (c.accent) ACCENT_HZ else NORMAL_HZ
            val amplitude = when {
                c.accent -> ACCENT_AMP
                c.isSubdivision -> SUB_AMP
                else -> NORMAL_AMP
            }
            // 细分点用更快的衰减，避免连续细分音糊在一起。
            val decay = if (c.isSubdivision) DECAY_PER_SECOND * 1.8 else DECAY_PER_SECOND
            for (j in 0 until clickLength) {
                val index = c.offsetSamples + j
                if (index >= total) break
                val t = j.toDouble() / sampleRate
                val attack = (t / ATTACK_SECONDS).coerceIn(0.0, 1.0)
                val envelope = attack * exp(-decay * t)
                val value = amplitude * envelope * sin(2.0 * PI * frequency * t)
                val added = (value * 32767.0).roundToInt()
                val mixed = (out[index].toInt() + added).coerceIn(-32768, 32767)
                out[index] = mixed.toShort()
            }
        }
        return out
    }

    /** 一小节循环的 WAV（RIFF/WAVE PCM16 单声道），交给平台循环播放。 */
    fun wav(spec: MetronomeSpec, sampleRate: Int = SAMPLE_RATE): ByteArray =
        encodeWavPcm16(synthesizePcm16(spec, sampleRate), sampleRate)
}

/** 最小 WAV 编码（PCM16 单声道），与播放链路里合成的 WAV 同一格式，平台无需另解。 */
fun encodeWavPcm16(pcm: ShortArray, sampleRate: Int): ByteArray {
    val dataBytes = pcm.size * 2
    val out = ByteArray(44 + dataBytes)
    fun ascii(offset: Int, text: String) {
        for (i in text.indices) out[offset + i] = text[i].code.toByte()
    }
    fun intLe(offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        out[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        out[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
    fun shortLe(offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }
    ascii(0, "RIFF")
    intLe(4, 36 + dataBytes)
    ascii(8, "WAVE")
    ascii(12, "fmt ")
    intLe(16, 16) // fmt chunk size
    shortLe(20, 1) // PCM
    shortLe(22, 1) // mono
    intLe(24, sampleRate)
    intLe(28, sampleRate * 2) // byte rate
    shortLe(32, 2) // block align
    shortLe(34, 16) // bits per sample
    ascii(36, "data")
    intLe(40, dataBytes)
    var offset = 44
    for (s in pcm) {
        out[offset] = (s.toInt() and 0xFF).toByte()
        out[offset + 1] = ((s.toInt() ushr 8) and 0xFF).toByte()
        offset += 2
    }
    return out
}

/**
 * Tap tempo：连续点几下估算 BPM。
 *
 * 取最近 [maxIntervals] 个间隔的**中位数**（一个不均匀的 tap 不会把速度带偏）；
 * 两次 tap 相隔超过 [maxGapSeconds] 视为新一轮（清空重来）；按下时刻由调用方给。
 */
class TapTempo(
    private val maxGapSeconds: Double = 2.0,
    private val maxIntervals: Int = 8,
) {
    private val taps = ArrayDeque<Double>()

    fun reset() {
        taps.clear()
    }

    /** 记一次 tap，返回估算 BPM；间隔不足时返回 null。 */
    fun tap(nowSeconds: Double): Int? {
        require(nowSeconds.isFinite()) { "tap 时间必须有限" }
        if (taps.isNotEmpty()) {
            val gap = nowSeconds - taps.last()
            if (gap <= 0.0) return null // 同一时刻/时钟回退，忽略
            if (gap > maxGapSeconds) taps.clear()
        }
        taps.addLast(nowSeconds)
        while (taps.size > maxIntervals + 1) taps.removeFirst()
        if (taps.size < 2) return null
        val intervals = ArrayList<Double>(taps.size - 1)
        var previous = taps.first()
        for (i in 1 until taps.size) {
            val t = taps[i]
            intervals += t - previous
            previous = t
        }
        val sorted = intervals.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2]
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        return (60.0 / median).roundToInt().coerceIn(MetronomeSpec.MIN_BPM, MetronomeSpec.MAX_BPM)
    }
}
