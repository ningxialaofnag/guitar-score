package com.guitarscore.core.recognition.pitch

import com.guitarscore.core.recognition.contracts.LineResult
import kotlin.math.max

/**
 * 当前里程碑的一个印刷音高：音名 + 变音数 + 科学音高八度（中央 C = C4）。
 * 这是五线谱记谱音高，不包含时值、声部、连线和任何演奏标记。
 */
data class PrintedPitch(val step: String, val alter: Int, val octave: Int) {
    init {
        require(step.length == 1 && step[0] in STEPS) { "非法音名 step=$step" }
        require(alter in -2..2) { "非法 alter=$alter" }
        require(octave in 0..9) { "非法 octave=$octave" }
    }

    fun token(): String = buildString {
        append(step)
        when {
            alter > 0 -> repeat(alter) { append('#') }
            alter < 0 -> repeat(-alter) { append('b') }
        }
        append(octave)
    }

    companion object {
        private const val STEPS = "ABCDEFG"

        /** 只接受固定真值口径 `音名[#或b][八度]`，例如 A3、D#4、Bb5；不接受等音替代或花哨写法。 */
        fun parseToken(token: String): PrintedPitch? {
            if (token.length < 2 || token.first() !in STEPS) return null
            var i = 1
            var alter = 0
            while (i < token.length && (token[i] == '#' || token[i] == 'b')) {
                alter += if (token[i] == '#') 1 else -1
                if (alter !in -2..2) return null
                i++
            }
            if (i != token.length - 1) return null
            val digit = token[i]
            if (digit !in '0'..'9') return null
            return PrintedPitch(token.first().toString(), alter, digit - '0')
        }
    }
}

enum class PitchDiffStatus {
    /** 确定事件，与真值在编辑对齐中逐音相同。 */
    MATCHED,
    /** 真值有此音，候选序列没有；属于漏音。 */
    MISSING,
    /** 候选多出的确定音；属于多报。 */
    EXTRA,
    /** 与真值某一位置对齐但音高/拼写不同；顺序互换也会在对齐中落成错音。 */
    WRONG,
    /** 模型自报不确定或 confidence<0.6 的候选事件；不混入确定正确/错误。 */
    UNCERTAIN,
}

/** 对齐后的一个差异/命中项。下标均从 1 起；不存在的一侧为 null。 */
data class PitchDiff(
    val status: PitchDiffStatus,
    val referenceIndex: Int?,
    val candidateIndex: Int?,
    val eventId: String?,
    val expected: PrintedPitch?,
    val actual: PrintedPitch?,
    val confidence: Double?,
    val uncertaintyIds: List<String>,
)

/**
 * V21-202 单行音高里程碑的评估结果。
 *
 * `matched + wrong + extra + uncertain` 恰等于可解析的候选音数；
 * `matched + wrong + missing` 等于被确定候选覆盖到的参考音数，未覆盖的参考音
 * 可能落在 uncertain 项中。任何数字都只描述“印刷有音高椭圆符头 + 顺序”子集，
 * 不是 K1，也不代表时值/声部/反复/表情/指法/文字已识别。
 */
data class PitchLineEvaluation(
    val systemId: String,
    val referenceCount: Int,
    val candidatePitchedEvents: Int,
    val matched: Int,
    val missing: Int,
    val extra: Int,
    val wrong: Int,
    val uncertain: Int,
    val invalidPitchedEvents: Int,
    val highConfidenceEvents: Int,
    val mediumConfidenceEvents: Int,
    val lowConfidenceEvents: Int,
    val lineLevelUncertaintyIds: List<String>,
    val unknownEventUncertaintyIds: List<String>,
    val diffs: List<PitchDiff>,
) {
    /** 没有漏、多、错、不确定、无效项，才可说这一行在该子集上确定全同。 */
    val exactDefiniteSequence: Boolean
        get() = missing == 0 && extra == 0 && wrong == 0 && uncertain == 0 && invalidPitchedEvents == 0
}

object PitchLineEvaluator {
    const val HIGH_CONFIDENCE = 0.85
    const val LOW_CONFIDENCE_BELOW = 0.6

    private data class Candidate(
        val pitch: PrintedPitch,
        val eventId: String,
        val confidence: Double,
        val uncertaintyIds: List<String>,
    )

    fun evaluate(
        systemId: String,
        reference: List<PrintedPitch>,
        result: LineResult,
    ): PitchLineEvaluation {
        require(result.systemId == systemId) {
            "结果属于 ${result.systemId}，不能拿 true 值 $systemId 的行来评分"
        }

        val uncertaintyByEvent = result.uncertainties
            .filter { it.eventId != null }
            .groupBy({ it.eventId!! }, { it.id })
        val lineLevelIds = result.uncertainties.filter { it.eventId == null }.map { it.id }
        val allEventIds = result.measures.flatMap { it.events }.map { it.id }.toSet()
        val unknownRefs = uncertaintyByEvent.keys.filter { it !in allEventIds }.sorted()

        val candidates = mutableListOf<Candidate>()
        var invalidPitched = 0
        for (event in result.measures.flatMap { it.events }) {
            if (event.kind != "note") continue
            val pitch = if (event.step != null && event.alter != null && event.octave != null) {
                PrintedPitch.parseToken(
                    buildString {
                        append(event.step)
                        if (event.alter > 0) repeat(event.alter) { append('#') }
                        if (event.alter < 0) repeat(-event.alter) { append('b') }
                        append(event.octave)
                    },
                )
            } else null
            if (pitch == null) {
                invalidPitched++
                continue
            }
            val ids = uncertaintyByEvent[event.id].orEmpty().sorted()
            candidates += Candidate(pitch, event.id, event.confidence, ids)
        }

        val ops = align(reference, candidates)
        var matched = 0
        var missing = 0
        var extra = 0
        var wrong = 0
        var uncertain = 0
        val diffs = ArrayList<PitchDiff>(ops.size)
        for (op in ops) {
            val ref = op.refIndex?.let(reference::get)
            val cand = op.candIndex?.let(candidates::get)
            when {
                ref == null -> {
                    val isUncertain = cand!!.confidence < LOW_CONFIDENCE_BELOW || cand.uncertaintyIds.isNotEmpty()
                    if (isUncertain) uncertain++ else extra++
                    diffs += PitchDiff(
                        status = if (isUncertain) PitchDiffStatus.UNCERTAIN else PitchDiffStatus.EXTRA,
                        referenceIndex = null,
                        candidateIndex = op.candIndex!! + 1,
                        eventId = cand.eventId,
                        expected = null,
                        actual = cand.pitch,
                        confidence = cand.confidence,
                        uncertaintyIds = cand.uncertaintyIds,
                    )
                }
                cand == null -> {
                    missing++
                    diffs += PitchDiff(
                        status = PitchDiffStatus.MISSING,
                        referenceIndex = op.refIndex!! + 1,
                        candidateIndex = null,
                        eventId = null,
                        expected = ref,
                        actual = null,
                        confidence = null,
                        uncertaintyIds = emptyList(),
                    )
                }
                else -> {
                    val exact = ref == cand.pitch
                    val isUncertain = cand.confidence < LOW_CONFIDENCE_BELOW || cand.uncertaintyIds.isNotEmpty()
                    val status = when {
                        isUncertain -> PitchDiffStatus.UNCERTAIN
                        exact -> PitchDiffStatus.MATCHED
                        else -> PitchDiffStatus.WRONG
                    }
                    when (status) {
                        PitchDiffStatus.UNCERTAIN -> uncertain++
                        PitchDiffStatus.MATCHED -> matched++
                        PitchDiffStatus.WRONG -> wrong++
                        else -> error("unreachable")
                    }
                    diffs += PitchDiff(
                        status = status,
                        referenceIndex = op.refIndex!! + 1,
                        candidateIndex = op.candIndex!! + 1,
                        eventId = cand.eventId,
                        expected = ref,
                        actual = cand.pitch,
                        confidence = cand.confidence,
                        uncertaintyIds = cand.uncertaintyIds,
                    )
                }
            }
        }

        return PitchLineEvaluation(
            systemId = systemId,
            referenceCount = reference.size,
            candidatePitchedEvents = candidates.size,
            matched = matched,
            missing = missing,
            extra = extra,
            wrong = wrong,
            uncertain = uncertain,
            invalidPitchedEvents = invalidPitched,
            highConfidenceEvents = candidates.count { it.confidence >= HIGH_CONFIDENCE && it.confidence >= LOW_CONFIDENCE_BELOW },
            mediumConfidenceEvents = candidates.count { it.confidence >= LOW_CONFIDENCE_BELOW && it.confidence < HIGH_CONFIDENCE },
            lowConfidenceEvents = candidates.count { it.confidence < LOW_CONFIDENCE_BELOW },
            lineLevelUncertaintyIds = lineLevelIds,
            unknownEventUncertaintyIds = unknownRefs,
            diffs = diffs,
        )
    }

    private data class Op(val refIndex: Int?, val candIndex: Int?)

    /**
     * 最小编辑对齐：相同=0、错音=1、漏音=1、多音=1。回溯优先相同，其次错音，
     * 再漏音，最后多音；因此 A,B → B,A 会归为 2 个错音而不是 1 漏 + 1 多。
     * 不相等时只允许“错音”消耗两侧参考/候选，漏/多只消耗一侧。
     */
    private fun align(ref: List<PrintedPitch>, cand: List<Candidate>): List<Op> {
        val n = ref.size
        val m = cand.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 1..n) dp[i][0] = i
        for (j in 1..m) dp[0][j] = j
        for (i in 1..n) {
            for (j in 1..m) {
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + if (ref[i - 1] == cand[j - 1].pitch) 0 else 1,
                )
            }
        }
        val reversed = ArrayList<Op>(max(n, m) + dp[n][m])
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 && ref[i - 1] == cand[j - 1].pitch && dp[i][j] == dp[i - 1][j - 1] -> {
                    reversed += Op(i - 1, j - 1); i--; j--
                }
                i > 0 && j > 0 && dp[i][j] == dp[i - 1][j - 1] + 1 -> {
                    reversed += Op(i - 1, j - 1); i--; j--
                }
                i > 0 && dp[i][j] == dp[i - 1][j] + 1 -> {
                    reversed += Op(i - 1, null); i--
                }
                else -> {
                    reversed += Op(null, j - 1); j--
                }
            }
        }
        reversed.reverse()
        return reversed
    }
}
