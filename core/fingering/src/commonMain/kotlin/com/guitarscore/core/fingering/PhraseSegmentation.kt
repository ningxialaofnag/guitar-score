package com.guitarscore.core.fingering

import kotlin.math.abs
import kotlin.math.min

/**
 * 路线 §4.1 的**乐句切分**（F-01）与 §4.4 的**乐句趋势**（F-03）的引擎层。
 *
 * ## 为什么需要这一层
 *
 * 束搜索（T-0203）此前把整首曲子的 `problem.chords` 从第一个事件扫到最后一个事件：
 * 换把的连贯性只靠相邻转移代价，既没有乐句边界，也没有「这句话整体在往上走还是往下走」
 * 的语境（`docs/handoff/route-diff.md` F-01/F-03）。这一层只做两件事：
 *
 * 1. [PhraseSegmenter]：按路线 §4.1 把事件切成乐句——
 *    - **休止后**（事件结束到下一个 onset 的空白 ≥ [PhraseSegmentationConfig.restGapBeats] 拍）；
 *    - **长音后**（该事件时值 ≥ [PhraseSegmentationConfig.longNoteBeats] 拍）；
 *    - **织体变化**（单音事件 ↔ 多音事件）；
 *    - **长度上限**（每句不超过 [PhraseSegmentationConfig.maxMeasures] 小节，
 *      且除休止外不在不足 [PhraseSegmentationConfig.minMeasures] 小节时切）。
 *    延音/连音可以跨句：它们本来就在搜索状态里（`activeTies`/`pendingSlurs`），
 *    切句只传终止状态，不需要把它们强行留在同一句。
 * 2. [PhraseTrendPlanner]：按路线 §4.4 用**乐句首末音**（取每个事件最高音作旋律代理）
 *    的差定方向、幅度定强弱：
 *    - 上行 ≥ [PhraseTrendPlanner.DIRECTION_THRESHOLD_SEMITONES] 半音 → 提前换把；
 *    - 下行 ≥ 同一阈值 → 延迟换把；
 *    - 首末差不足但句内音域 ≥ [PhraseTrendPlanner.ARC_SPAN_SEMITONES] 且首末都在句内
 *      音域中部（两端都向首末之外伸展）→ 环绕型，换把惩罚 ×3；
 *    - 其余为平缓，不产生趋势代价。
 *
 * ## 边界与取舍
 *
 * - **不猜速度**：[FingeringProblem.quarterMs] 由调用方给（默认 500 ms = 120 BPM）。
 * - **不猜旋律声部**：与 `route-metrics` 的旋律换弦率同口径，取每个事件的最高音当旋律
 *   代理；这不是多声部乐理分析，路线也没有要求在这一层做声部分离。
 * - **不做手型/代价判断**：本层只给注释性的乐句与趋势描述，代价怎么算由
 *   [SoftCostModel] 决定（见 `trendCost`），搜索怎么用由 [BeamFingeringSolver] 决定。
 * - **切句不改硬约束**：休止/长音/织体/长度只是软语境；跨句的延音、连音、换把时间
 *   可行性仍由 T-0201 的硬约束滤镜逐转移判定。
 *
 * @property minMeasures 软切点（长音/织体）至少要积到的小节数；休止与长度上限不受它限制。
 * @property maxMeasures 一个乐句最多跨多少小节（以 `measureIndex` 计）。
 * @property restGapBeats 事件结束到下一个 onset 的空白达到多少拍算「休止后」。
 * @property longNoteBeats 事件时值达到多少拍算「长音」。
 * @property textureChangeCuts 是否在单音/多音织体切换处切句。
 */
data class PhraseSegmentationConfig(
    val minMeasures: Int = 2,
    val maxMeasures: Int = 8,
    val restGapBeats: Double = 1.0,
    val longNoteBeats: Double = 2.0,
    val textureChangeCuts: Boolean = true,
) {

    init {
        require(minMeasures >= 1) { "最少小节数必须 ≥ 1：$minMeasures" }
        require(maxMeasures >= minMeasures) {
            "最多小节数 $maxMeasures 不能小于最少小节数 $minMeasures"
        }
        require(restGapBeats.isFinite() && restGapBeats >= 0.0) {
            "休止拍数必须是非负有限数：$restGapBeats"
        }
        require(longNoteBeats.isFinite() && longNoteBeats > 0.0) {
            "长音拍数必须是正有限数：$longNoteBeats"
        }
    }
}

/** 一个乐句**之后**的切分理由（`END` 表示曲终）。 */
enum class PhraseBoundaryReason(val label: String) {
    REST("休止后"),
    LONG_NOTE("长音后"),
    TEXTURE_CHANGE("织体变化"),
    MEASURE_LIMIT("长度上限"),
    /** 反复回跳：展开后的下一事件回到更早的小节，乐句必须在这里结束，不能跨遍比较小节号。 */
    REPEAT_BACK("反复回头"),
    END("曲终"),
}

/**
 * 一段乐句：事件下标区间（两端含）与它结束的印刷小节。
 *
 * @property index 乐句序号（0 起）。
 * @property firstStep 首事件下标。
 * @property lastStep 末事件下标。
 * @property startMeasure 首事件的小节下标（`FingeringChord.measureIndex`）。
 * @property endMeasure 末事件的小节下标。
 * @property boundaryAfter 本句结束后为什么切（最后一句为 [PhraseBoundaryReason.END]）。
 */
data class FingeringPhrase(
    val index: Int,
    val firstStep: Int,
    val lastStep: Int,
    val startMeasure: Int,
    val endMeasure: Int,
    val boundaryAfter: PhraseBoundaryReason,
) {

    init {
        require(index >= 0) { "乐句序号不能为负：$index" }
        require(firstStep >= 0) { "首事件下标不能为负：$firstStep" }
        require(lastStep >= firstStep) { "末事件下标不能小于首事件：$firstStep..$lastStep" }
        require(startMeasure >= 0) { "起始小节不能为负：$startMeasure" }
        require(endMeasure >= startMeasure) {
            "结束小节 $endMeasure 不能小于起始小节 $startMeasure"
        }
    }

    /** 事件数。 */
    val stepCount: Int get() = lastStep - firstStep + 1

    /** 按 `measureIndex` 数的小节数（首末同小节为 1）。 */
    val measureCount: Int get() = endMeasure - startMeasure + 1
}

/**
 * 路线 §4.1 的乐句切分器。
 *
 * 规则按优先级：休止后 → 长度上限 → （已达最少小节数时）长音后 → 织体变化。
 * 也就是说，一条短句到了长度上限一定会切；休止是音乐上的强制停顿，即使不足
 * [PhraseSegmentationConfig.minMeasures] 小节也切（宁可短句，不把休止两侧拼成一句）。
 */
class PhraseSegmenter(
    val config: PhraseSegmentationConfig = PhraseSegmentationConfig(),
) {

    /**
     * 把整个 [problem] 切成乐句。
     *
     * 返回非空、事件下标连续且覆盖全部事件；末句的 `boundaryAfter` 恒为
     * [PhraseBoundaryReason.END]。
     */
    fun segment(problem: FingeringProblem): List<FingeringPhrase> {
        val chords = problem.chords
        val beatMs = problem.quarterMs
        val result = ArrayList<FingeringPhrase>()
        var start = 0

        for (index in chords.indices) {
            val chord = chords[index]
            val startMeasure = chords[start].measureIndex
            val measuresSoFar = chord.measureIndex - startMeasure + 1
            val reason: PhraseBoundaryReason?
            if (index == chords.lastIndex) {
                reason = PhraseBoundaryReason.END
            } else {
                val next = chords[index + 1]
                val gapMs = next.onsetMs - (chord.onsetMs + chord.durationMs)
                val restCut = gapMs >= config.restGapBeats * beatMs
                // R110：展开后的时间轴在反复处回到更早的小节（如 24→3），小节号会回落。
                // 乐句不能跨过这个边界：先切句，本句的 endMeasure 才仍 ≥ startMeasure；
                // 否则 FingeringPhrase 的构造 require 会直接抛异常，整首谱无法打开。
                val repeatBack = next.measureIndex < chord.measureIndex
                val lengthCut = !repeatBack && next.measureIndex - startMeasure >= config.maxMeasures
                val longCut = chord.durationMs >= config.longNoteBeats * beatMs
                val textureCut = config.textureChangeCuts &&
                    ((chord.notes.size == 1) != (next.notes.size == 1))
                val softAllowed = measuresSoFar >= config.minMeasures
                reason = when {
                    repeatBack -> PhraseBoundaryReason.REPEAT_BACK
                    restCut -> PhraseBoundaryReason.REST
                    lengthCut -> PhraseBoundaryReason.MEASURE_LIMIT
                    softAllowed && longCut -> PhraseBoundaryReason.LONG_NOTE
                    softAllowed && textureCut -> PhraseBoundaryReason.TEXTURE_CHANGE
                    else -> null
                }
            }

            if (reason != null) {
                result += FingeringPhrase(
                    index = result.size,
                    firstStep = start,
                    lastStep = index,
                    startMeasure = startMeasure,
                    endMeasure = chord.measureIndex,
                    boundaryAfter = reason,
                )
                start = index + 1
            }
        }
        return result
    }
}

/** 乐句趋势的方向（路线 §4.4）。 */
enum class PhraseTrendKind(val label: String) {
    /** 上行 ≥7 半音：提前换把。 */
    UP("上行"),

    /** 下行 ≥7 半音：延迟换把。 */
    DOWN("下行"),

    /** 首末差不足但句内往返伸展：环绕型，换把惩罚 ×3。 */
    ARC("环绕"),

    /** 平缓：不加趋势代价。 */
    FLAT("平缓"),
}

/**
 * 一条乐句的趋势描述。
 *
 * @property kind 方向/形态。
 * @property firstPitch 首事件最高音（旋律代理）。
 * @property lastPitch 末事件最高音。
 * @property minPitch 句内最低音（含伴奏音）。
 * @property maxPitch 句内最高音。
 * @property strength 0..1 的强弱系数（幅度定强弱）；[PhraseTrendKind.FLAT] 恒 0，
 *   [PhraseTrendKind.ARC] 恒 1（路线原文的固定 ×3 惩罚）。
 */
data class PhraseTrend(
    val kind: PhraseTrendKind,
    val firstPitch: Int,
    val lastPitch: Int,
    val minPitch: Int,
    val maxPitch: Int,
    val strength: Double,
) {

    init {
        require(firstPitch in 0..127) { "首音必须在 0..127：$firstPitch" }
        require(lastPitch in 0..127) { "末音必须在 0..127：$lastPitch" }
        require(minPitch in 0..127) { "最低音必须在 0..127：$minPitch" }
        require(maxPitch in 0..127) { "最高音必须在 0..127：$maxPitch" }
        require(minPitch <= maxPitch) { "最低音 $minPitch 高于最高音 $maxPitch" }
        require(strength.isFinite() && strength in 0.0..1.0) {
            "趋势强度必须在 0..1：$strength"
        }
    }

    /** 首末音差（正 = 上行）。 */
    val semitones: Int get() = lastPitch - firstPitch

    /** 句内音域（最高 − 最低）。 */
    val pitchSpan: Int get() = maxPitch - minPitch

    /**
     * 在 [step] 处求趋势语境：进度 `progress` 按乐句首末事件线性归一化（0 = 首事件，
     * 1 = 末事件；单事件乐句为 0）。[scale] 是求解器侧对**方向趋势**的强度缩放
     * （0 即关闭趋势代价）；环绕型固定 ×3，不随 scale 缩放。
     */
    fun contextAt(step: Int, firstStep: Int, lastStep: Int, scale: Double = 1.0): PhraseTrendContext {
        require(firstStep <= step && step <= lastStep) {
            "事件 $step 不在乐句 $firstStep..$lastStep 内"
        }
        require(scale.isFinite() && scale >= 0.0) { "趋势强度缩放必须是非负有限数：$scale" }
        val progress = if (lastStep == firstStep) {
            0.0
        } else {
            (step - firstStep).toDouble() / (lastStep - firstStep).toDouble()
        }
        // 环绕型是路线原文的固定 ×3 惩罚，不随方向强弱缩放；上行/下行才按 scale 调强弱。
        val effectiveStrength = if (kind == PhraseTrendKind.ARC) {
            strength
        } else {
            (strength * scale).coerceIn(0.0, 1.0)
        }
        return PhraseTrendContext(
            kind = kind,
            strength = effectiveStrength,
            progress = progress,
        )
    }
}

/**
 * 某个事件上的趋势语境，交给 [SoftCostModel] 计趋势代价。
 *
 * @property kind 趋势方向/形态。
 * @property strength 0..1 的最终强度（已乘求解器缩放）。
 * @property progress 0..1 的事件进度（0 = 乐句首事件，1 = 末事件）。
 */
data class PhraseTrendContext(
    val kind: PhraseTrendKind,
    val strength: Double,
    val progress: Double,
) {

    init {
        require(strength.isFinite() && strength in 0.0..1.0) {
            "趋势强度必须在 0..1：$strength"
        }
        require(progress.isFinite() && progress in 0.0..1.0) {
            "趋势进度必须在 0..1：$progress"
        }
    }

    /** 是否真的会改变代价（平缓或强度为 0 时否）。 */
    val isActive: Boolean get() = kind != PhraseTrendKind.FLAT && strength > 0.0
}

/** 路线 §4.4 的趋势计算：首末音差定方向、幅度定强弱。 */
object PhraseTrendPlanner {

    /** 方向阈值：差 ≥ 7 半音算上行/下行（纯四度）。 */
    const val DIRECTION_THRESHOLD_SEMITONES: Int = 7

    /** 环绕型的最低句内音域（八度）。 */
    const val ARC_SPAN_SEMITONES: Int = 12

    /** 强度达到 1.0 的幅度（八度）：`amplitude / 12`，夹到 0..1。 */
    const val FULL_STRENGTH_SEMITONES: Double = 12.0

    /**
     * 计算 [phrase] 的趋势。
     *
     * 首末音取该事件**最高音**（旋律代理，与 `route-metrics` 的旋律换弦率同口径）。
     * 环绕型：`|首末差| < 7`、句内音域 ≥ 12、且句内最低音低于首末两音、最高音高于
     * 首末两音——即乐句从两端向上下方伸展后又回到原处，而不是单纯的上行/下行。
     */
    fun trend(problem: FingeringProblem, phrase: FingeringPhrase): PhraseTrend {
        val chords = problem.chords
        require(phrase.lastStep <= chords.lastIndex) {
            "乐句末事件 ${phrase.lastStep} 超出问题事件数 ${chords.size}"
        }
        var minimum = Int.MAX_VALUE
        var maximum = Int.MIN_VALUE
        for (step in phrase.firstStep..phrase.lastStep) {
            for (note in chords[step].notes) {
                if (note.midi < minimum) minimum = note.midi
                if (note.midi > maximum) maximum = note.midi
            }
        }
        val firstPitch = chords[phrase.firstStep].notes.maxOf { it.midi }
        val lastPitch = chords[phrase.lastStep].notes.maxOf { it.midi }
        val difference = lastPitch - firstPitch
        val span = maximum - minimum
        val lower = min(firstPitch, lastPitch)
        val upper = maxOf(firstPitch, lastPitch)

        val kind = when {
            difference >= DIRECTION_THRESHOLD_SEMITONES -> PhraseTrendKind.UP
            difference <= -DIRECTION_THRESHOLD_SEMITONES -> PhraseTrendKind.DOWN
            span >= ARC_SPAN_SEMITONES && minimum < lower && maximum > upper -> PhraseTrendKind.ARC
            else -> PhraseTrendKind.FLAT
        }
        val strength = when (kind) {
            PhraseTrendKind.UP, PhraseTrendKind.DOWN ->
                min(1.0, abs(difference) / FULL_STRENGTH_SEMITONES)
            // 环绕型按路线原文固定 ×3（= strength 1.0 时 trendCost 追加 2 倍），幅度不参与缩放。
            PhraseTrendKind.ARC -> 1.0
            PhraseTrendKind.FLAT -> 0.0
        }
        return PhraseTrend(
            kind = kind,
            firstPitch = firstPitch,
            lastPitch = lastPitch,
            minPitch = minimum,
            maxPitch = maximum,
            strength = strength,
        )
    }

    /** 给整个 [problem] 的每个事件算趋势语境；平缓乐句也给出（`FLAT`）以保持下标完整。 */
    fun contexts(
        problem: FingeringProblem,
        phrases: List<FingeringPhrase> = PhraseSegmenter().segment(problem),
        scale: Double = 1.0,
    ): Map<Int, PhraseTrendContext> {
        require(scale.isFinite() && scale >= 0.0) { "趋势强度缩放必须是非负有限数：$scale" }
        val result = HashMap<Int, PhraseTrendContext>(problem.stepCount)
        for (phrase in phrases) {
            val trend = trend(problem, phrase)
            for (step in phrase.firstStep..phrase.lastStep) {
                result[step] = trend.contextAt(step, phrase.firstStep, phrase.lastStep, scale)
            }
        }
        return result
    }
}
