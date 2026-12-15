package com.guitarscore.core.fingering

import kotlin.math.abs

/**
 * 路线 §4.2 阶段 B 的**旋律线来源**。
 *
 * 判定顺序（命中即用）：
 * 1. 乐谱带声部信息（`staff_index`/`voice_index`）：按惯例顺序（低谱表、低 voice 在前）
 *    取第一个声部当旋律声部；同一事件里该声部有多个音时取最高音。
 * 2. 只有一个声部（或没有声部信息）：取**每个事件簇的最高音**构成旋律线。
 * 3. 声部数超过 2 且音高交叉频繁：退化为每事件最高音，诊断标不确定。
 */
enum class MelodySource(val label: String) {
    /** 有多个声部，按 `(staff_index, voice_index)` 惯例顺序选旋律声部。 */
    VOICE_ORDER("声部顺序"),

    /** 单声部 / 没有声部标记：每事件簇最高音。 */
    EVENT_HIGHEST("每事件最高音"),

    /** 声部数 > 2 且音高交叉频繁，退化为每事件最高音（诊断记不确定）。 */
    DEGRADED_EVENT_HIGHEST("退化：每事件最高音"),
}

/**
 * 一个旋律音事件的一个候选落位（弦、品）。
 *
 * @property stringNumber 弦号 1..6。
 * @property fret 品位 0..19。
 * @property rank 本事件候选按连贯性排序的名次（0 起；同代价再按弦号/品位）。
 * @property pathCost 经过本落位的最优旋律路径代价（前一乐句终止状态 + 本句前后向）；
 *   不可达时为 [Double.POSITIVE_INFINITY]。
 * @property deviation 路线 §4.3 4b 的「对旋律流向破坏分」：与**本事件首选档**
 *   （`pathCost` 最小的一档，可能不止一个）相比，流向是否与乐句趋势相反（0/2）+
 *   品距（每品 0.25，物理距离的品距换算代理）+ 是否换弦（0/1）。
 *   首选档恒为 0；非首选档 > 0。
 */
data class MelodyPlacement(
    val stringNumber: Int,
    val fret: Int,
    val rank: Int,
    val pathCost: Double,
    val deviation: Double,
) {

    init {
        require(stringNumber in 1..6) { "旋律候选弦号必须在 1..6：$stringNumber" }
        require(fret in 0..19) { "旋律候选品位必须在 0..19：$fret" }
        require(rank >= 0) { "旋律候选名次不能为负：$rank" }
        require(!pathCost.isNaN()) { "旋律路径代价不能是 NaN" }
        require(deviation.isFinite() && deviation >= 0.0) {
            "旋律破坏分必须是非负有限数：$deviation"
        }
    }

    /** 是否属于旋律线首选档（不需要 4b 放宽）。 */
    val isPreferred: Boolean get() = deviation == 0.0
}

/**
 * 某一事件上的旋律音：是哪一个音、候选集合与排序。
 *
 * @property step 事件下标。
 * @property melodyNoteIndex 旋律音在该事件 `notes` 里的下标（该事件 `rolesByStep`
 *   把同一位置标为 [VoiceRole.MELODY]）。
 * @property noteId 旋律音的 `note_id`。
 * @property midi 旋律音的实际 MIDI 音高。
 * @property candidates 本事件旋律音的全部可落位，按连贯性排序；音不可达时为空。
 * @property trendKind 本事件所在乐句的趋势（用于 4b 的流向一致性评分，与 F-03 同口径）。
 */
data class MelodyStep(
    val step: Int,
    val melodyNoteIndex: Int,
    val noteId: String,
    val midi: Int,
    val candidates: List<MelodyPlacement>,
    val trendKind: PhraseTrendKind,
) {

    init {
        require(step >= 0) { "事件下标不能为负：$step" }
        require(melodyNoteIndex >= 0) { "旋律音下标不能为负：$melodyNoteIndex" }
        require(noteId.isNotBlank()) { "旋律音 noteId 不能为空" }
        require(midi in 0..127) { "旋律音 MIDI 必须在 0..127：$midi" }
        require(candidates.map { it.rank } == candidates.indices.toList()) {
            "旋律候选必须按名次 0..n-1 排列：${candidates.map { it.rank }}"
        }
    }

    /** 首选档的第一个候选（确定性排序）；没有候选时为 null。 */
    val preferred: MelodyPlacement? get() = candidates.firstOrNull { it.isPreferred } ?: candidates.firstOrNull()

    /** 指定弦/品是不是本事件的候选之一；不是则 null。 */
    fun candidateAt(stringNumber: Int, fret: Int): MelodyPlacement? =
        candidates.firstOrNull { it.stringNumber == stringNumber && it.fret == fret }

    /** 指定弦/品的破坏分；不是候选则 null。 */
    fun deviationAt(stringNumber: Int, fret: Int): Double? =
        candidateAt(stringNumber, fret)?.deviation
}

/**
 * 路线 §4.2 阶段 B 的输出：整首曲子的**旋律线**（每事件一个旋律音 + 候选集合 +
 * 声部角色重建）。
 *
 * ## 为什么是一份独立结果
 *
 * 阶段 B 是「旋律线独立求解」，不是把旋律塞进手型束搜索。这里只做单声部路径：
 * 只考虑旋律音，把每个落位（弦/品）作为状态，用**连贯性**（换弦、同把位移动、
 * 跨把位移动、空弦使用）排序；输出是每个旋律事件的候选弦品集合，不是单个值。
 * 阶段 C（[BeamFingeringSolver]）再拿它当锚点做和声填充与 4a/4b/4c 冲突裁决。
 *
 * @property source 旋律声部的判定方式（诊断用）。
 * @property uncertain 是否退化为「每事件最高音」并且不再可信（诊断用）。
 * @property voiceGroupCount 识别到的 `(staff, voice)` 组合数；0 = 没有声部信息。
 * @property steps 每事件的旋律音与候选（按事件下标顺序，长度 = 事件数）。
 * @property rolesByStep 每事件的声部角色重建（与 `chords[step].notes` 平行）：
 *   旋律音 = MELODY；其余音里最低者 = BASS，剩下 = INNER。
 */
data class MelodyLine(
    val source: MelodySource,
    val uncertain: Boolean,
    val voiceGroupCount: Int,
    val steps: List<MelodyStep>,
    val rolesByStep: List<List<VoiceRole>>,
) {

    init {
        require(voiceGroupCount >= 0) { "声部组数不能为负：$voiceGroupCount" }
        require(steps.size == rolesByStep.size) {
            "旋律步骤 ${steps.size} 与声部角色 ${rolesByStep.size} 长度不一致"
        }
        for (step in steps) {
            val roles = rolesByStep[step.step]
            require(roles.size > step.melodyNoteIndex) {
                "事件 ${step.step} 的声部角色不足以覆盖旋律音下标 ${step.melodyNoteIndex}"
            }
            require(roles[step.melodyNoteIndex] == VoiceRole.MELODY) {
                "事件 ${step.step} 的旋律音角色必须是 MELODY，实际 ${roles[step.melodyNoteIndex]}"
            }
        }
    }

    /** 事件数。 */
    val stepCount: Int get() = steps.size

    /** 某事件的旋律音下标。 */
    fun melodyNoteIndex(step: Int): Int = steps[step].melodyNoteIndex

    /** 某事件的旋律候选集合。 */
    fun candidatesAt(step: Int): List<MelodyPlacement> = steps[step].candidates

    /**
     * 某事件给定落位的破坏分；不是候选返回 null。阶段 C 用它给手型记「旋律代价」。
     *
     * @throws IndexOutOfBoundsException 事件下标越界。
     */
    fun deviationAt(step: Int, stringNumber: Int, fret: Int): Double? =
        steps[step].deviationAt(stringNumber, fret)
}

/**
 * 路线 §4.2 阶段 B 的**旋律线独立求解器**。
 *
 * ## 输出候选集合的算法
 *
 * 对每个乐句：把旋律音的每个（弦、品）落位当状态，用前向/后向动态规划算
 * 「经过该落位的整条旋律路径代价」；同一乐句**跨句传递**上一句的最优终止落位
 * （路线 §4.1「跨乐句只传终止状态」），使下一句的起点不是无条件的。每事件按
 * `(路径代价, 弦号, 品位)` 排序，名次 0 是最好的；`pathCost` 等于乐句内最小值的
 * 所有落位同属**首选档**（`deviation = 0`），阶段 C 优先用它们；其余落位的
 * `deviation` 是 §4.3 的 4b 破坏分。
 *
 * ## 连贯性代价（不是总代价）
 *
 * 优先级按路线原文从高到低：
 * 1. **换弦**：[STRING_CHANGE_BASE] + 每多跨一根弦 [STRING_CHANGE_PER_EXTRA_STRING]；
 * 2. **跨把位移动**：[CROSS_POSITION_PER_POSITION] × 把位差 + [SAME_POSITION_PER_FRET] × 品距；
 * 3. **同把位移动**：[SAME_POSITION_PER_FRET] × 品距；
 * 4. **空弦使用**：单个空弦 [OPEN_STRING_BONUS]（负值 = 加分）；连续两个事件都空弦再
 *    [CONSECUTIVE_OPEN_PENALTY]；长音（≥2 拍）空弦 [LONG_OPEN_PENALTY]（无法揉弦、
 *    衰减快）。
 *
 * 单音的「把位」用 T-0104 的自然手指反推：品 0 = 开放；品 1..4 = 第一把位（1）；
 * 品 ≥5 = 该品（食指在品上）。阶段 C 的手型把位可能因和声而不同，这里只需要一个
 * 可复现的旋律侧口径。
 *
 * **局限**：这是「最连贯」的初始口径，不是标定过的权重；跨把位时间窗、延音/连音
 * 的旋律侧约束都不在阶段 B 里，由阶段 C 的硬约束保证可行性。
 */
class MelodyLinePlanner(
    val candidateEnumerator: FretCandidateEnumerator = FretCandidateEnumerator(),
) {

    /**
     * 计算 [problem] 的旋律线。
     *
     * @param problem 分组后的事件。
     * @param phrases 路线 §4.1 的乐句；必须连续覆盖全部事件（默认用 [PhraseSegmenter]）。
     * @throws IllegalArgumentException 乐句没有覆盖全部事件或产生重叠。
     */
    fun plan(
        problem: FingeringProblem,
        phrases: List<FingeringPhrase> = PhraseSegmenter().segment(problem),
    ): MelodyLine {
        val chords = problem.chords
        val stepCount = chords.size
        val selection = selectMelody(problem)
        val trendKinds = trendKindsOf(problem, phrases, stepCount)
        val candidatesByStep = chords.mapIndexed { step, chord ->
            candidatesFor(problem, chord.notes[selection.noteIndexByStep[step]])
        }
        val pathCosts = solvePaths(problem, phrases, candidatesByStep)

        val steps = ArrayList<MelodyStep>(stepCount)
        for (step in 0 until stepCount) {
            val chord = chords[step]
            val noteIndex = selection.noteIndexByStep[step]
            val candidates = candidatesByStep[step]
            val costs = pathCosts[step]
            val order = candidates.indices.sortedWith(
                compareBy<Int>(
                    { costs[it] },
                    { candidates[it].stringNumber },
                    { candidates[it].fret },
                ),
            )
            val minimum = costs.minOrNull() ?: Double.POSITIVE_INFINITY
            val reference = order.firstOrNull()?.let { candidates[it] }
            val placements = order.mapIndexed { rank, index ->
                val candidate = candidates[index]
                val cost = costs[index]
                val topTier = cost == minimum ||
                    (cost.isFinite() && minimum.isFinite() && abs(cost - minimum) <= COST_EPSILON)
                val deviation = if (reference == null || candidate === reference || topTier) {
                    0.0
                } else {
                    deviationOf(reference, candidate, trendKinds[step])
                }
                MelodyPlacement(
                    stringNumber = candidate.stringNumber,
                    fret = candidate.fret,
                    rank = rank,
                    pathCost = cost,
                    deviation = deviation,
                )
            }
            steps += MelodyStep(
                step = step,
                melodyNoteIndex = noteIndex,
                noteId = chord.notes[noteIndex].noteId,
                midi = chord.notes[noteIndex].midi,
                candidates = placements,
                trendKind = trendKinds[step],
            )
        }

        val rolesByStep = chords.mapIndexed { step, chord ->
            val roles = MutableList(chord.notes.size) { VoiceRole.INNER }
            val melodyIndex = selection.noteIndexByStep[step]
            roles[melodyIndex] = VoiceRole.MELODY
            if (chord.notes.size > 1) {
                var lowest = -1
                for (index in chord.notes.indices) {
                    if (index == melodyIndex) continue
                    if (lowest < 0 || chord.notes[index].midi < chord.notes[lowest].midi) {
                        lowest = index
                    }
                }
                if (lowest >= 0) roles[lowest] = VoiceRole.BASS
            }
            roles.toList()
        }

        return MelodyLine(
            source = selection.source,
            uncertain = selection.uncertain,
            voiceGroupCount = selection.voiceGroupCount,
            steps = steps,
            rolesByStep = rolesByStep,
        )
    }

    // ── 旋律声部判定 ──────────────────────────────────────────────────────

    private class Selection(
        val noteIndexByStep: IntArray,
        val source: MelodySource,
        val uncertain: Boolean,
        val voiceGroupCount: Int,
    )

    private data class VoiceGroupKey(val staffIndex: Int?, val voiceIndex: Int?)

    private fun groupKey(note: FingeringNote): VoiceGroupKey? {
        if (note.staffIndex == null && note.voiceIndex == null) return null
        return VoiceGroupKey(note.staffIndex, note.voiceIndex)
    }

    private fun selectMelody(problem: FingeringProblem): Selection {
        val chords = problem.chords
        val highestByStep = IntArray(chords.size) { step ->
            val notes = chords[step].notes
            var best = 0
            for (index in 1 until notes.size) {
                if (notes[index].midi > notes[best].midi) best = index
            }
            best
        }
        val keys = chords.flatMap { it.notes }.mapNotNull { groupKey(it) }.distinct()
        if (keys.isEmpty()) {
            return Selection(
                noteIndexByStep = highestByStep,
                source = MelodySource.EVENT_HIGHEST,
                // 没有声部信息又要从和弦里猜旋律：如实标不确定。
                uncertain = chords.any { it.notes.size > 1 },
                voiceGroupCount = 0,
            )
        }
        if (keys.size == 1) {
            return Selection(
                noteIndexByStep = highestByStep,
                source = MelodySource.EVENT_HIGHEST,
                uncertain = false,
                voiceGroupCount = 1,
            )
        }
        val ordered = keys.sortedWith(
            compareBy<VoiceGroupKey>(
                { it.staffIndex ?: Int.MAX_VALUE },
                { it.voiceIndex ?: Int.MAX_VALUE },
            ),
        )
        val melodyGroup = ordered.first()
        val chosen = IntArray(chords.size)
        var multiGroupEvents = 0
        var crossingEvents = 0
        for (step in chords.indices) {
            val notes = chords[step].notes
            var best = -1
            for (index in notes.indices) {
                if (groupKey(notes[index]) != melodyGroup) continue
                if (best < 0 || notes[index].midi > notes[best].midi) best = index
            }
            chosen[step] = if (best >= 0) best else highestByStep[step]
            val groups = notes.mapNotNull { groupKey(it) }.distinct().size
            if (groups > 1) {
                multiGroupEvents++
                if (notes[chosen[step]].midi < notes[highestByStep[step]].midi) crossingEvents++
            }
        }
        val crossingRatio = if (multiGroupEvents == 0) {
            0.0
        } else {
            crossingEvents.toDouble() / multiGroupEvents
        }
        if (keys.size > MAX_VOICES_FOR_VOICE_ORDER && crossingRatio > CROSSING_RATIO_THRESHOLD) {
            return Selection(
                noteIndexByStep = highestByStep,
                source = MelodySource.DEGRADED_EVENT_HIGHEST,
                uncertain = true,
                voiceGroupCount = keys.size,
            )
        }
        return Selection(
            noteIndexByStep = chosen,
            source = MelodySource.VOICE_ORDER,
            uncertain = false,
            voiceGroupCount = keys.size,
        )
    }

    // ── 候选与路径 ────────────────────────────────────────────────────────

    private fun candidatesFor(problem: FingeringProblem, note: FingeringNote): List<FretCandidate> {
        val all = candidateEnumerator.enumerate(note.midi)
        // 与搜索共享同一物理事实（H-15）：需要揉弦的音不能把空弦当作旋律首选档。
        val playable = if (note.vibrato) all.filterNot { it.isOpen } else all
        val forced = problem.forcedPlacements[note.noteId] ?: return playable
        return playable.filter {
            it.stringNumber == forced.stringNumber && it.fret == forced.fret
        }
    }

    private fun trendKindsOf(
        problem: FingeringProblem,
        phrases: List<FingeringPhrase>,
        stepCount: Int,
    ): Array<PhraseTrendKind> {
        val result = Array(stepCount) { PhraseTrendKind.FLAT }
        val covered = BooleanArray(stepCount)
        for (phrase in phrases) {
            require(phrase.firstStep in 0 until stepCount && phrase.lastStep in 0 until stepCount) {
                "乐句 ${phrase.index} 的事件区间 ${phrase.firstStep}..${phrase.lastStep} 超出 0..${stepCount - 1}"
            }
            for (step in phrase.firstStep..phrase.lastStep) {
                require(!covered[step]) { "乐句 ${phrase.index} 与前面的乐句在事件 $step 重叠" }
                covered[step] = true
            }
            val kind = PhraseTrendPlanner.trend(problem, phrase).kind
            for (step in phrase.firstStep..phrase.lastStep) result[step] = kind
        }
        require(covered.all { it }) { "乐句必须连续覆盖全部事件；未覆盖：${covered.indices.filter { !covered[it] }}" }
        return result
    }

    /**
     * 每个事件的旋律落位路径代价。返回 `pathCosts[step][candidateIndex]`。
     *
     * 乐句内前向/后向 DP；跨乐句时下一句的首事件从上一句的最优终止落位出发
     * （「只传终止状态」）。
     */
    private fun solvePaths(
        problem: FingeringProblem,
        phrases: List<FingeringPhrase>,
        candidatesByStep: List<List<FretCandidate>>,
    ): Array<DoubleArray> {
        val chords = problem.chords
        val result = Array(chords.size) { step ->
            DoubleArray(candidatesByStep[step].size) { Double.POSITIVE_INFINITY }
        }
        var previousEnd: FretCandidate? = null
        for (phrase in phrases) {
            val first = phrase.firstStep
            val last = phrase.lastStep
            val forward = HashMap<Int, DoubleArray>()
            val backward = HashMap<Int, DoubleArray>()
            for (step in first..last) {
                forward[step] = DoubleArray(candidatesByStep[step].size) { Double.POSITIVE_INFINITY }
                backward[step] = DoubleArray(candidatesByStep[step].size) { Double.POSITIVE_INFINITY }
            }
            val firstCandidates = candidatesByStep[first]
            val firstForward = forward.getValue(first)
            for (index in firstCandidates.indices) {
                firstForward[index] = previousEnd?.let {
                    transitionCost(it, firstCandidates[index], chords[first].durationMs, problem.quarterMs)
                } ?: openStringCost(firstCandidates[index], chords[first].durationMs, problem.quarterMs)
            }
            for (step in first + 1..last) {
                val previous = candidatesByStep[step - 1]
                val previousForward = forward.getValue(step - 1)
                val current = candidatesByStep[step]
                val currentForward = forward.getValue(step)
                for (target in current.indices) {
                    var best = Double.POSITIVE_INFINITY
                    for (source in previous.indices) {
                        val prefix = previousForward[source]
                        if (!prefix.isFinite()) continue
                        val cost = prefix + transitionCost(
                            previous[source],
                            current[target],
                            chords[step].durationMs,
                            problem.quarterMs,
                        )
                        if (cost < best) best = cost
                    }
                    currentForward[target] = best
                }
            }
            // 后向：从本句末事件到句内任意事件的最优后缀。
            val lastCandidates = candidatesByStep[last]
            val lastBackward = backward.getValue(last)
            for (index in lastCandidates.indices) lastBackward[index] = 0.0
            for (step in last - 1 downTo first) {
                val current = candidatesByStep[step]
                val next = candidatesByStep[step + 1]
                val nextBackward = backward.getValue(step + 1)
                val currentBackward = backward.getValue(step)
                for (source in current.indices) {
                    var best = Double.POSITIVE_INFINITY
                    for (target in next.indices) {
                        val suffix = nextBackward[target]
                        if (!suffix.isFinite()) continue
                        val cost = transitionCost(
                            current[source],
                            next[target],
                            chords[step + 1].durationMs,
                            problem.quarterMs,
                        ) + suffix
                        if (cost < best) best = cost
                    }
                    currentBackward[source] = best
                }
            }
            for (step in first..last) {
                val forwardRow = forward.getValue(step)
                val backwardRow = backward.getValue(step)
                val row = result[step]
                for (index in row.indices) {
                    row[index] = if (forwardRow[index].isFinite() && backwardRow[index].isFinite()) {
                        forwardRow[index] + backwardRow[index]
                    } else {
                        Double.POSITIVE_INFINITY
                    }
                }
            }
            previousEnd = bestPhraseEnd(lastCandidates, forward.getValue(last))
        }
        return result
    }

    private fun bestPhraseEnd(candidates: List<FretCandidate>, forward: DoubleArray): FretCandidate? {
        var best: FretCandidate? = null
        var bestCost = Double.POSITIVE_INFINITY
        for (index in candidates.indices) {
            val cost = forward[index]
            if (!cost.isFinite()) continue
            val candidate = candidates[index]
            val current = best
            if (cost < bestCost || (cost == bestCost && current != null && placeOrder(candidate, current) < 0)) {
                best = candidate
                bestCost = cost
            }
        }
        return best
    }

    private fun placeOrder(a: FretCandidate, b: FretCandidate): Int {
        val stringDifference = a.stringNumber - b.stringNumber
        return if (stringDifference != 0) stringDifference else a.fret - b.fret
    }

    // ── 连贯性代价与 4b 破坏分 ─────────────────────────────────────────────

    /**
     * 两个旋律落位之间的连贯性代价（不含手型/和声；阶段 C 的硬约束才决定可行性）。
     *
     * @param toDurationMs 目标事件时值，用于长音空弦加价。
     */
    private fun transitionCost(
        from: FretCandidate,
        to: FretCandidate,
        toDurationMs: Double,
        quarterMs: Double,
    ): Double {
        var cost = 0.0
        val stringDelta = abs(to.stringNumber - from.stringNumber)
        if (stringDelta > 0) {
            cost += STRING_CHANGE_BASE + STRING_CHANGE_PER_EXTRA_STRING * (stringDelta - 1)
        }
        val fretDelta = abs(to.fret - from.fret)
        if (from.isOpen || to.isOpen) {
            cost += SAME_POSITION_PER_FRET * fretDelta
        } else {
            val fromPosition = isolatedPosition(from)
            val toPosition = isolatedPosition(to)
            if (fromPosition == toPosition) {
                cost += SAME_POSITION_PER_FRET * fretDelta
            } else {
                cost += CROSS_POSITION_PER_POSITION * abs(toPosition - fromPosition) +
                    SAME_POSITION_PER_FRET * fretDelta
            }
        }
        cost += openStringCost(to, toDurationMs, quarterMs)
        if (from.isOpen && to.isOpen) cost += CONSECUTIVE_OPEN_PENALTY
        return cost
    }

    /**
     * 一个落位作为**当前事件**的空弦代价：单空弦加分（负值）、长音空弦加价。
     * 连续空弦的罚分依赖前一个落位，由 [transitionCost] 另计。
     */
    private fun openStringCost(
        to: FretCandidate,
        toDurationMs: Double,
        quarterMs: Double,
    ): Double {
        if (!to.isOpen) return 0.0
        var cost = OPEN_STRING_BONUS
        if (toDurationMs >= LONG_OPEN_BEATS * quarterMs) cost += LONG_OPEN_PENALTY
        return cost
    }

    /**
     * 路线 §4.3 的 4b 破坏分：把首选落位 [reference] 换成 [alternative] 的代价。
     *
     * - 移动方向与乐句趋势相反记 2 分（一致记 0；平缓/环绕不记方向分）；
     * - 品距按 0.25/品（`|品差|` 是物理距离的品距换算代理）；
     * - 换弦记 1 分。
     */
    private fun deviationOf(
        reference: FretCandidate,
        alternative: FretCandidate,
        trend: PhraseTrendKind,
    ): Double {
        var total = 0.0
        val fretDelta = alternative.fret - reference.fret
        val movingUp = fretDelta > 0
        val movingDown = fretDelta < 0
        if (trend == PhraseTrendKind.UP && movingDown) total += DEV_OPPOSITE_TREND
        if (trend == PhraseTrendKind.DOWN && movingUp) total += DEV_OPPOSITE_TREND
        total += DEVIATION_PER_FRET * abs(fretDelta)
        if (alternative.stringNumber != reference.stringNumber) total += DEV_STRING_CHANGE
        return total
    }

    private fun isolatedPosition(candidate: FretCandidate): Int {
        if (candidate.isOpen) return 0
        val finger = candidate.leftFinger?.number ?: 1
        return maxOf(1, candidate.fret - (finger - 1))
    }

    companion object {
        /** 旋律路径代价的浮点比较容差（首选档判定）。 */
        private const val COST_EPSILON: Double = 1e-9

        /**
         * 声部数超过这个值、且音高交叉事件占比超过 [CROSSING_RATIO_THRESHOLD] 时，
         * 退化到「每事件最高音」并标不确定（路线 §4.2 第三条）。
         */
        const val MAX_VOICES_FOR_VOICE_ORDER: Int = 2

        /** 交叉频繁的阈值（多声部事件里旋律声部不是最高音的比例）。这是工程初值。 */
        const val CROSSING_RATIO_THRESHOLD: Double = 0.25

        /**
         * 换弦基础代价（同弦 0）。初标定：0.03/根，与现行 [SoftCostModel] 的
         * `perStringChange × voiceLeading 权重`（0.30 × 0.12 = 0.036）同量级；
         * 早期 1.0 的权重会让旋律为了不换弦整体爬到高把位（2026-12-16 黄金集
         * top-1 72.1%→56.1%，见 docs/handoff/route-melody.md）。
         */
        const val STRING_CHANGE_BASE: Double = 0.03

        /** 每多跨一根弦的追加代价。初标定 0：相邻与远距同价，只看换了几根弦。 */
        const val STRING_CHANGE_PER_EXTRA_STRING: Double = 0.0

        /** 同把位内每品移动代价（低代价）。 */
        const val SAME_POSITION_PER_FRET: Double = 0.01

        /** 跨一个把位的代价（中代价）。初标定：与换把品的现行模型（0.15 × 0.18）同量级。 */
        const val CROSS_POSITION_PER_POSITION: Double = 0.027

        /** 单个空弦的加分（负代价）。初标定：约等于现行模型空弦与按弦替代的差额。 */
        const val OPEN_STRING_BONUS: Double = -0.06

        /** 连续两个事件都空弦的追加罚分（失去音色控制）。 */
        const val CONSECUTIVE_OPEN_PENALTY: Double = 0.02

        /** 长音空弦（无法揉弦、衰减快）的追加罚分。 */
        const val LONG_OPEN_PENALTY: Double = 0.12

        /** 长音判定拍数（与乐句切分的长音口径一致）。 */
        const val LONG_OPEN_BEATS: Double = 2.0

        /** 4b 破坏分：与乐句趋势相反。 */
        const val DEV_OPPOSITE_TREND: Double = 2.0

        /** 4b 破坏分：每品物理距离（按品距换算的代理）。 */
        const val DEVIATION_PER_FRET: Double = 0.25

        /** 4b 破坏分：换弦（破坏同弦连贯性）。 */
        const val DEV_STRING_CHANGE: Double = 1.0

        /** 阶段 B 旋律线算法的版本（权重/DP/声部判定规则变化时升版）。 */
        const val VERSION: String = "fingering-melody/1.0.0"

        /**
         * 旋律 4b 破坏分进入总代价的初始权重（F-02，2026-12-16 初始校准）。
         * 与 F-03 的趋势缩放一样是工程初值，不是验证过的正确权重。
         */
        const val DEFAULT_DEVIATION_WEIGHT: Double = 0.005
    }
}
