package com.guitarscore.app.tuner

import com.guitarscore.contract.Tuning
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 调音器的纯逻辑（T-0303 工具）：弦表、音名/音分换算、读数平滑与判稳。
 *
 * 为什么不把调音器直接挂在起音检测后面：调音是「持续拨弦听音」，不是「起音触发取窗」。
 * 而且调音器要的是**稳定**的读数（±5 音分内才算准），不是每个起音一个结果；所以这里
 * 用「固定 hop 连续分析 + 最近 5 帧中位数 + 跳变复位」的独立平滑器。
 *
 * 依据（2026-12-15 调研，见 docs/handoff/tuner-metronome.md）：
 * - 多数开源吉他调音器用 YIN（CMNDF + 抛物线插值）做音高检测——本仓 [PitchDetector]
 *   已实现概率 YIN + 频域谐波校验，直接复用，不另写第二套；
 * - 音分偏差按十二平均律 `cents = 1200 * log2(f / f_ref)`，与 NoteRecognizer 类实现一致；
 * - 自动选弦在弦很松/很紧时可能跳到邻近弦（octave/邻弦误差），所以界面同时提供
 *   「锁定第 N 弦」的手动模式：手动模式下以目标弦为基准，不猜。
 */

/** 一根弦：编号 1..6（1 = 高音 E，6 = 低音 E），[midi] 为泛音列音高（E2=40 … E4=64）。 */
data class GuitarString(
    val number: Int,
    val label: String,
    val midi: Int,
) {
    /** 十二平均律 A4 = 440 Hz 下的空弦频率（Hz）。 */
    val frequencyHz: Double get() = 440.0 * 2.0.pow((midi - 69) / 12.0)

    /** 任意 A4 参考音高下的空弦频率（Hz）；默认仍是 440。 */
    fun frequencyAt(referenceA4Hz: Double): Double =
        referenceA4Hz * 2.0.pow((midi - 69) / 12.0)
}

/** 标准定弦。列表从低到高（界面按 6→1 排），频率 E2 82.41 / A2 110 / D3 146.83 / G3 196 / B3 246.94 / E4 329.63。 */
object StandardTuning {
    val strings: List<GuitarString> = listOf(
        GuitarString(number = 6, label = "E2", midi = 40),
        GuitarString(number = 5, label = "A2", midi = 45),
        GuitarString(number = 4, label = "D3", midi = 50),
        GuitarString(number = 3, label = "G3", midi = 55),
        GuitarString(number = 2, label = "B3", midi = 59),
        GuitarString(number = 1, label = "E4", midi = 64),
    )

    val byNumber: Map<Int, GuitarString> = strings.associateBy { it.number }
}

/**
 * R94：调音时实际要对照的六根空弦。可以是一套常用定弦预设，也可以是某首谱
 * `Score.tuning` 声明的自定义定弦。列表从低音 6 弦到高音 1 弦，和 [StandardTuning.strings]
 * 同序；[byNumber] 是按用户看到的一弦到六弦取目标弦。
 *
 * 音名里的 `#` 保留 ASCII 写法，避免旧字体缺 `♯` 字形；界面另有「降半音」的白话名。
 */
data class TunerTuning(
    val id: String,
    val label: String,
    val strings: List<GuitarString>,
) {
    val byNumber: Map<Int, GuitarString> get() = strings.associateBy { it.number }

    /** 六根空弦的 midi 从低音 6 弦到高音 1 弦拼成唯一键；同音高不同写法的定弦视为同一套。 */
    val midiKey: String get() = strings.sortedByDescending { it.number }.joinToString("-") { it.midi.toString() }

    /** 给界面的一行小字，如「6=D 5=A 4=D 3=G 2=B 1=E」。 */
    val noteSummary: String get() = strings.sortedByDescending { it.number }.joinToString(" ") { string ->
        "${string.number}=${string.label.dropLast(1)}"
    }

    companion object {
        val Standard = TunerTuning("standard", "标准", StandardTuning.strings)

        val DropD = TunerTuning(
            "drop-d",
            "Drop D",
            listOf(
                GuitarString(6, "D2", 38),
                GuitarString(5, "A2", 45),
                GuitarString(4, "D3", 50),
                GuitarString(3, "G3", 55),
                GuitarString(2, "B3", 59),
                GuitarString(1, "E4", 64),
            ),
        )

        val Dadgad = TunerTuning(
            "dadgad",
            "DADGAD",
            listOf(
                GuitarString(6, "D2", 38),
                GuitarString(5, "A2", 45),
                GuitarString(4, "D3", 50),
                GuitarString(3, "G3", 55),
                GuitarString(2, "A3", 57),
                GuitarString(1, "D4", 62),
            ),
        )

        val HalfStepDown = TunerTuning(
            "half-step-down",
            "降半音",
            listOf(
                GuitarString(6, "D#2", 39),
                GuitarString(5, "G#2", 44),
                GuitarString(4, "C#3", 49),
                GuitarString(3, "F#3", 54),
                GuitarString(2, "A#3", 58),
                GuitarString(1, "D#4", 63),
            ),
        )

        /** 调音器里可手动挑选的定弦；顺序即界面顺序。 */
        val presets: List<TunerTuning> = listOf(Standard, DropD, Dadgad, HalfStepDown)

        fun preset(id: String?): TunerTuning? =
            presets.firstOrNull { it.id == id }
    }
}

/**
 * 从乐谱的 `Score.tuning` 得出调音器要对照的空弦。MIDI 与一个预设完全一致时用预设
 * 的白话名（如 Drop D）；否则保留曲谱声明的名字（若只是解析器的占位 `custom` 就
 * 写「本曲定弦」），让用户看得出来现在按的是这份谱，不是默认的标准定弦。
 *
 * 读取不合法（缺少某根弦、midi 越界或重复弦号）时退回标准定弦，不让坏谱拦下调音器。
 */
fun tunerTuningForScore(tuning: Tuning): TunerTuning {
    val byNumber = tuning.strings.associate { it.string_id to it.open_pitch_midi }
    if ((1..6).any { it !in byNumber || byNumber.getValue(it) !in 0..127 }) {
        return TunerTuning.Standard
    }
    val strings = (6 downTo 1).map { number ->
        val midi = byNumber.getValue(number)
        GuitarString(number, NoteNames.ofMidi(midi), midi)
    }
    val key = strings.joinToString("-") { it.midi.toString() }
    TunerTuning.presets.firstOrNull { it.midiKey == key }?.let { return it }
    val declared = tuning.name.trim()
    val label = if (declared.isEmpty() || declared.equals("custom", ignoreCase = true)) {
        "本曲定弦"
    } else {
        declared.take(18)
    }
    return TunerTuning(id = "score:$key", label = label, strings = strings)
}

/** 音分偏差：正值 = 实际频率偏高，负值 = 偏低。 */
fun centsBetween(frequencyHz: Double, referenceHz: Double): Double =
    1200.0 * log2(frequencyHz / referenceHz)

/** 十二平均律的最近音名与八度，如 midi 40 → "E2"、61 → "C#4"；只用于显示最近音。 */
object NoteNames {
    private val names = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun ofMidi(midi: Int): String {
        val pc = ((midi % 12) + 12) % 12
        return names[pc] + (midi / 12 - 1)
    }

    /** 频率 → 最近音高的 midi 与精确音分。 */
    fun nearest(frequencyHz: Double, refA4Hz: Double = 440.0): Pair<Int, Double> {
        val exact = 69.0 + 12.0 * log2(frequencyHz / refA4Hz)
        val midi = exact.roundToInt()
        return midi to (exact - midi) * 100.0
    }
}

/** 自动选弦：在给定定弦里找与频率最近的一根（按音分距离，而不是按 Hz）。 */
fun nearestGuitarString(
    frequencyHz: Double,
    strings: List<GuitarString> = StandardTuning.strings,
    referenceA4Hz: Double = 440.0,
): GuitarString = strings.minByOrNull { abs(centsBetween(frequencyHz, it.frequencyAt(referenceA4Hz))) }
    ?: StandardTuning.strings.first()

/** 调音器的一次读数。 */
data class TunerReading(
    /** 平滑后的频率（Hz），界面显示与音分计算都用它。 */
    val frequencyHz: Double,
    /** 这一帧原始的检测频率（Hz），排障用。 */
    val rawFrequencyHz: Double,
    /** 最近音名 + 八度，如 "E2"。 */
    val noteName: String,
    /** 正在对的弦。 */
    val target: GuitarString,
    /** 相对目标弦的音分偏差；正 = 偏高，负 = 偏低。 */
    val cents: Double,
    /** 当前这帧检测置信度。 */
    val confidence: Double,
    /** true = 自动选弦，false = 用户锁定目标弦。 */
    val automatic: Boolean,
    /** 中位数落在 ±[TunerCore.inTuneCents] 内且连续稳定帧数达到 2 帧。 */
    val inTune: Boolean,
    /** 参与本次平滑的帧数（1..window）。 */
    val windowSize: Int,
    /** 产生这条读数的 A4 参考音高（Hz）；四舍五入展示，音分始终用原始值算。 */
    val referenceA4Hz: Double = 440.0,
)

/**
 * 调音器读数平滑器。
 *
 * - 只在置信度 ≥ [minConfidence] 时收样本；未检出或低置信度直接清空历史（避免拿旧读数冒充当前）；
 * - 跳变 > [jumpResetCents]（例如换弦、换音）清空历史重新平滑，不让旧弦把新弦拖慢；
 * - 用中位数而不是均值，单个离群帧（泛音误判、环境脉冲）不会把指针带偏；
 * - `inTune` 需要连续 [inTuneFrames] 帧都落在 ±[inTuneCents] 内，避免一帧巧合就「准了」。
 */
class TunerCore(
    private val window: Int = 5,
    private val inTuneCents: Double = 5.0,
    private val minConfidence: Double = 0.6,
    private val jumpResetCents: Double = 250.0,
    private val inTuneFrames: Int = 2,
) {
    init {
        require(window >= 1) { "window 至少 1" }
        require(inTuneCents > 0.0) { "inTuneCents 必须 > 0" }
        require(minConfidence in 0.0..1.0) { "minConfidence 必须在 0..1" }
        require(jumpResetCents > 0.0) { "jumpResetCents 必须 > 0" }
        require(inTuneFrames >= 1) { "inTuneFrames 至少 1" }
    }

    private val recent = ArrayDeque<Double>()
    private var inTuneStreak = 0

    /** 清空历史（停止、换弦、换人工/自动模式时调用）。 */
    fun reset() {
        recent.clear()
        inTuneStreak = 0
    }

    /**
     * 喂入一帧检测结果。[target] 为 null 时自动选弦，否则锁定该弦。
     * 未检出/低置信度返回 null 并清空历史。
     */
    fun onPitch(
        frequencyHz: Double?,
        confidence: Double,
        target: GuitarString? = null,
        referenceA4Hz: Double = 440.0,
        strings: List<GuitarString> = StandardTuning.strings,
    ): TunerReading? {
        if (frequencyHz == null || !frequencyHz.isFinite() || frequencyHz <= 0.0 ||
            !confidence.isFinite() || confidence < minConfidence
        ) {
            reset()
            return null
        }
        require(referenceA4Hz.isFinite() && referenceA4Hz > 0.0) { "referenceA4Hz 必须为正数" }
        if (recent.isNotEmpty() &&
            abs(centsBetween(frequencyHz, median(recent))) > jumpResetCents
        ) {
            recent.clear()
            inTuneStreak = 0
        }
        recent.addLast(frequencyHz)
        while (recent.size > window) recent.removeFirst()
        val smoothed = median(recent)
        val chosen = target ?: nearestGuitarString(smoothed, strings, referenceA4Hz)
        val cents = centsBetween(smoothed, chosen.frequencyAt(referenceA4Hz))
        val within = abs(cents) <= inTuneCents
        inTuneStreak = if (within) inTuneStreak + 1 else 0
        val midi = NoteNames.nearest(smoothed, referenceA4Hz).first
        return TunerReading(
            frequencyHz = smoothed,
            rawFrequencyHz = frequencyHz,
            noteName = NoteNames.ofMidi(midi),
            target = chosen,
            cents = cents,
            confidence = confidence,
            automatic = target == null,
            inTune = within && inTuneStreak >= inTuneFrames,
            windowSize = recent.size,
            referenceA4Hz = referenceA4Hz,
        )
    }

    private fun median(values: Collection<Double>): Double {
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    }
}

/** 读数方向的人话描述（界面用）。 */
enum class TuneAdvice { FLAT, SHARP, IN_TUNE }

fun TunerReading.advice(): TuneAdvice = when {
    inTune -> TuneAdvice.IN_TUNE
    cents < 0.0 -> TuneAdvice.FLAT
    else -> TuneAdvice.SHARP
}
