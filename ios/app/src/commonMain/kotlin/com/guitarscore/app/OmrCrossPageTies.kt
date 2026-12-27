package com.guitarscore.app

import com.guitarscore.contract.Event
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Score
import com.guitarscore.contract.TieState
import com.guitarscore.core.recognition.contracts.LineResult

/**
 * D-053：本地谱面语义只在一个系统内看到一条开口弧。只有在页面最末/最前边界上的
 * 单个、无归属的开口弧端点，才由适配层带出为这一条内部证据；它不是冻结 LineResult
 * 的新字段，也不会单独写成延音线。
 */
enum class BoundaryCurveDirection {
    INCOMING_FROM_LEFT,
    OUTGOING_TO_RIGHT,
}

/** 原始弧框相对所附着符头的位置；仅用于核实跨页时弧是否确实换了印刷侧。 */
enum class BoundaryCurveNoteheadSide {
    ABOVE,
    BELOW,
}

/**
 * 单页开口弧的端点。[noteId] 是适配后的页内 Score note_id（原 LineResult 的事件 id
 * 在各系统内会重名，不能直接当全局身份）；[sourceVoice] 保留检测器给出的声部 token，
 * 不拿 MusicXML 重排后的声部下标跨页比较。
 */
data class BoundaryCurveHint(
    val direction: BoundaryCurveDirection,
    val noteId: String,
    val sourceVoice: String,
    val noteheadSide: BoundaryCurveNoteheadSide? = null,
)

internal data class BoundaryCurveCandidate(
    val lineIndex: Int,
    val eventId: String,
    val direction: BoundaryCurveDirection,
    val sourceVoice: String,
    val noteheadSide: BoundaryCurveNoteheadSide? = null,
)

/**
 * D-053：同一页内相邻两行（系统）之间的开口弧候选。适配层只在本页合并后的
 * Score 内使用；它带检测器原始行序和声部 token，不能混入跨页 hints。
 */
internal data class SystemBoundaryCurveHint(
    val lineIndex: Int,
    val direction: BoundaryCurveDirection,
    val noteId: String,
    val sourceVoice: String,
    val noteheadSide: BoundaryCurveNoteheadSide? = null,
)

/**
 * D-053 第十八段：只在同一本、物理相邻的两页都有唯一反向开口弧证据时补成一条延音线。
 *
 * 不猜关系：两端必须是相邻页上的真实音符、同书写音高、同检测器声部、同一 onset 0 /
 * 小节末时钟，且都没有既有延音/连音关系；每条页边界还只接受各一个开口端点。
 * 证据不满足时原样返回，不修改任何一页。通过后只在两端写互补的 tie，
 * 不改变音高、时值、onset、声部、bbox、score_id 或其它关系。
 */
internal object OmrCrossPageTieResolver {
    const val TIE_GROUP_PREFIX = "xpage-tie-"
    const val SYSTEM_TIE_GROUP_PREFIX = "xsys-tie-"

    /**
     * D-053：语义生产者只在最终身份下给出两种“开口弧”原因。这里只提取其已命名的
     * 端点，不重跑检测、不把 prose 当几何真值：端点仍须是本系统首/末小节中的有音高
     * 非装饰音，且有具体声部；真正是否与相邻页成对由 [resolve] 再验。
     */
    fun collectCandidates(lines: List<LineResult>): List<BoundaryCurveCandidate> {
        val result = ArrayList<BoundaryCurveCandidate>()
        for ((lineIndex, line) in lines.withIndex()) {
            if (line.measures.isEmpty()) continue
            for (uncertainty in line.uncertainties) {
                if (uncertainty.kind != "missing_evidence" ||
                    !uncertainty.id.startsWith("sem-curve-unresolved-") ||
                    "open-ended curve remains unprojected" !in uncertainty.reason
                ) continue
                val direction = when {
                    "leaves the system at the right boundary" in uncertainty.reason ->
                        BoundaryCurveDirection.OUTGOING_TO_RIGHT
                    "enters the first measure from the left" in uncertainty.reason ->
                        BoundaryCurveDirection.INCOMING_FROM_LEFT
                    else -> continue
                }
                val eventId = uncertainty.eventId ?: continue
                val measure = when (direction) {
                    BoundaryCurveDirection.INCOMING_FROM_LEFT -> line.measures.first()
                    BoundaryCurveDirection.OUTGOING_TO_RIGHT -> line.measures.last()
                }
                if (uncertainty.measure != null && uncertainty.measure != measure.number) continue
                val event = measure.events.firstOrNull { it.id == eventId } ?: continue
                if (event.kind != "note" || event.rest || event.grace) continue
                if (event.step == null || event.octave == null) continue
                val voice = event.voice.trim()
                if (voice.isEmpty() || voice == "unspecified" || voice == "unassigned") continue
                val side = when {
                    "immediately below this notehead" in uncertainty.reason ->
                        BoundaryCurveNoteheadSide.BELOW
                    "immediately above this notehead" in uncertainty.reason ->
                        BoundaryCurveNoteheadSide.ABOVE
                    else -> null
                }
                result += BoundaryCurveCandidate(lineIndex, eventId, direction, voice, side)
            }
        }
        return result
    }

    fun resolve(pages: List<Score>, hintsByPage: Map<Int, List<BoundaryCurveHint>>): List<Score> {
        if (pages.size < 2) return pages
        val out = pages.toMutableList()
        for (leftIndex in 0 until out.lastIndex) {
            val leftPage = out[leftIndex]
            val rightPage = out[leftIndex + 1]

            // Rank-3 tie repair: a page split into two workers now carries
            // explicit one-sided tie evidence at its own boundary.  Pair
            // those endpoints before consulting legacy uncertainty hints;
            // require a one-to-one match by written pitch, sounding pitch
            // and page-local voice.  Any ambiguous residue stays untouched
            // (and never falls back to guessing from the hints).
            val leftLast = leftPage.measures.lastOrNull()
            val rightFirst = rightPage.measures.firstOrNull()
            val explicitOutgoing = leftLast?.voices.orEmpty()
                .flatMap { it.events }
                .filter {
                    it.tie?.is_tie_start == true && it.tie?.is_tie_stop == false &&
                        isOutgoingBoundary(it, leftLast!!)
                }
            val explicitIncoming = rightFirst?.voices.orEmpty()
                .flatMap { it.events }
                .filter {
                    it.tie?.is_tie_stop == true && it.tie?.is_tie_start == false &&
                        isIncomingBoundary(it)
                }
            if (explicitOutgoing.isNotEmpty() || explicitIncoming.isNotEmpty()) {
                val pairs = matchExplicitBoundaryTies(explicitOutgoing, explicitIncoming)
                if (pairs != null && pairs.isNotEmpty()) {
                    var newLeft = leftPage
                    var newRight = rightPage
                    val base = TIE_GROUP_PREFIX + "${leftIndex + 1}-${leftIndex + 2}"
                    var applied = true
                    for ((pairIndex, pair) in pairs.withIndex()) {
                        val (leftEvent, rightEvent) = pair
                        val group = if (pairs.size == 1) base
                        else "$base-${pairIndex + 1}"
                        val updatedLeft = replaceEvent(newLeft, leftEvent.note_id) {
                            it.copy(tie = TieState(
                                is_tie_start = true,
                                is_tie_stop = false,
                                tie_group_id = group,
                            ))
                        } ?: run { applied = false; null }
                        if (updatedLeft == null) break
                        val updatedRight = replaceEvent(newRight, rightEvent.note_id) {
                            it.copy(tie = TieState(
                                is_tie_start = false,
                                is_tie_stop = true,
                                tie_group_id = group,
                            ))
                        } ?: run { applied = false; null }
                        if (updatedRight == null) break
                        newLeft = updatedLeft
                        newRight = updatedRight
                    }
                    if (applied) {
                        out[leftIndex] = newLeft
                        out[leftIndex + 1] = newRight
                    }
                }
                continue
            }

            if (hintsByPage.isEmpty()) continue
            val outgoing = hintsByPage[leftIndex].orEmpty()
                .filter { it.direction == BoundaryCurveDirection.OUTGOING_TO_RIGHT }
            val incoming = hintsByPage[leftIndex + 1].orEmpty()
                .filter { it.direction == BoundaryCurveDirection.INCOMING_FROM_LEFT }
            if (outgoing.size != 1 || incoming.size != 1) continue
            val leftHint = outgoing.single()
            val rightHint = incoming.single()
            val sameDetectorVoice = leftHint.sourceVoice == rightHint.sourceVoice
            val oppositePrintedSides = leftHint.noteheadSide == BoundaryCurveNoteheadSide.BELOW &&
                rightHint.noteheadSide == BoundaryCurveNoteheadSide.ABOVE
            if (!sameDetectorVoice && !oppositePrintedSides) continue
            val leftMeasure = leftPage.measures.lastOrNull() ?: continue
            val rightMeasure = rightPage.measures.firstOrNull() ?: continue
            val leftEvent = leftMeasure.voices.flatMap { it.events }
                .firstOrNull { it.note_id == leftHint.noteId } ?: continue
            val rightEvent = rightMeasure.voices.flatMap { it.events }
                .firstOrNull { it.note_id == rightHint.noteId } ?: continue
            if (!sameWrittenPitch(leftEvent, rightEvent)) continue
            if (!isOutgoingBoundary(leftEvent, leftMeasure)) continue
            if (!isIncomingBoundary(rightEvent)) continue
            if (leftEvent.tie != null || rightEvent.tie != null) continue
            if (leftEvent.slur_ids.isNotEmpty() || rightEvent.slur_ids.isNotEmpty()) continue
            val group = TIE_GROUP_PREFIX + "${leftIndex + 1}-${leftIndex + 2}"
            val newLeft = replaceEvent(leftPage, leftHint.noteId) {
                it.copy(tie = TieState(is_tie_start = true, is_tie_stop = false, tie_group_id = group))
            } ?: continue
            val newRight = replaceEvent(rightPage, rightHint.noteId) {
                it.copy(tie = TieState(is_tie_start = false, is_tie_stop = true, tie_group_id = group))
            } ?: continue
            out[leftIndex] = newLeft
            out[leftIndex + 1] = newRight
        }
        return out
    }

    private fun matchExplicitBoundaryTies(
        outgoing: List<Event>,
        incoming: List<Event>,
    ): List<Pair<Event, Event>>? {
        if (outgoing.isEmpty() || incoming.isEmpty()) return null
        fun fullKey(event: Event): Triple<String?, Int?, Int> =
            Triple(event.pitch_name, event.pitch_midi, event.voice_index)
        val leftByKey = outgoing.groupBy(::fullKey)
        val rightByKey = incoming.groupBy(::fullKey)
        if (leftByKey.keys != rightByKey.keys) return null
        if (leftByKey.values.any { it.size != 1 } ||
            rightByKey.values.any { it.size != 1 }
        ) return null
        val pairs = ArrayList<Pair<Event, Event>>()
        for (boundaryKey in leftByKey.keys) {
            val left = leftByKey.getValue(boundaryKey).single()
            val right = rightByKey.getValue(boundaryKey).single()
            if (!sameWrittenPitch(left, right)) return null
            pairs += left to right
        }
        return pairs
    }

    /**
     * D-053 第三十二段：把同一页相邻两系统之间的单个开口弧配对。每页合并后的
     * Score 按原顺序包含所有系统的小节；只接受给定行界上各恰好一个反向 hint，
     * 且两端是各自系统边界上的真实音符、同书写音高/声部/时钟、无既有延音线或
     * 连音线。其它情况原样返回，不修改音符、时值、onset、bbox 或显示小节序号。
     */
    fun resolveWithinPage(
        page: Score,
        lineMeasureCounts: List<Int>,
        hints: List<SystemBoundaryCurveHint>,
    ): Score {
        if (lineMeasureCounts.size < 2 || hints.isEmpty()) return page
        if (lineMeasureCounts.any { it <= 0 } ||
            lineMeasureCounts.sum() != page.measures.size
        ) return page
        var out = page
        var firstMeasure = 0
        for (lineIndex in 0 until lineMeasureCounts.lastIndex) {
            val leftMeasureIndex = firstMeasure + lineMeasureCounts[lineIndex] - 1
            val rightMeasureIndex = leftMeasureIndex + 1
            firstMeasure += lineMeasureCounts[lineIndex]
            val outgoing = hints.filter {
                it.lineIndex == lineIndex &&
                    it.direction == BoundaryCurveDirection.OUTGOING_TO_RIGHT
            }
            val incoming = hints.filter {
                it.lineIndex == lineIndex + 1 &&
                    it.direction == BoundaryCurveDirection.INCOMING_FROM_LEFT
            }
            if (outgoing.size != 1 || incoming.size != 1) continue
            val leftHint = outgoing.single()
            val rightHint = incoming.single()
            if (leftHint.sourceVoice != rightHint.sourceVoice) continue
            val leftMeasure = out.measures[leftMeasureIndex]
            val rightMeasure = out.measures[rightMeasureIndex]
            val leftEvent = leftMeasure.voices.flatMap { it.events }
                .firstOrNull { it.note_id == leftHint.noteId } ?: continue
            val rightEvent = rightMeasure.voices.flatMap { it.events }
                .firstOrNull { it.note_id == rightHint.noteId } ?: continue
            if (!sameWrittenPitch(leftEvent, rightEvent)) continue
            if (!isOutgoingBoundary(leftEvent, leftMeasure)) continue
            if (!isIncomingBoundary(rightEvent)) continue
            if (leftEvent.tie != null || rightEvent.tie != null) continue
            if (leftEvent.slur_ids.isNotEmpty() || rightEvent.slur_ids.isNotEmpty()) continue
            val group = SYSTEM_TIE_GROUP_PREFIX + "${lineIndex + 1}-${lineIndex + 2}"
            val newLeft = replaceEvent(out, leftHint.noteId) {
                it.copy(tie = TieState(is_tie_start = true, is_tie_stop = false, tie_group_id = group))
            } ?: continue
            val newRight = replaceEvent(newLeft, rightHint.noteId) {
                it.copy(tie = TieState(is_tie_start = false, is_tie_stop = true, tie_group_id = group))
            } ?: continue
            out = newRight
        }
        return out
    }

    private fun sameWrittenPitch(left: Event, right: Event): Boolean =
        !left.is_rest && !right.is_rest && !left.is_grace && !right.is_grace &&
            left.step != null && left.step == right.step &&
            left.alter == right.alter && left.octave != null && left.octave == right.octave &&
            left.pitch_midi != null && left.pitch_midi == right.pitch_midi

    private fun isOutgoingBoundary(event: Event, measure: Measure): Boolean =
        event.onset_tick >= 0L && event.duration_tick > 0L &&
            event.onset_tick + event.duration_tick == measure.duration_ticks

    private fun isIncomingBoundary(event: Event): Boolean =
        event.onset_tick == 0L && event.duration_tick > 0L

    private fun replaceEvent(score: Score, noteId: String, transform: (Event) -> Event): Score? {
        var found = false
        val measures = score.measures.map { measure ->
            if (measure.voices.none { voice -> voice.events.any { it.note_id == noteId } }) {
                measure
            } else {
                measure.copy(
                    voices = measure.voices.map { voice ->
                        if (voice.events.none { it.note_id == noteId }) voice
                        else voice.copy(events = voice.events.map { event ->
                            if (event.note_id != noteId) event
                            else {
                                found = true
                                transform(event)
                            }
                        })
                    },
                )
            }
        }
        return if (found) score.copy(measures = measures) else null
    }
}
