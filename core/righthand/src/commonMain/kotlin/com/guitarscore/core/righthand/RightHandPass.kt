package com.guitarscore.core.righthand

import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline

/**
 * 契约层入口：把 [RightHandAssigner] 接到 `FingeringResult` 上（T-0204）。
 *
 * ## 这是「左手的后置 pass」
 *
 * 依赖方向是 **fingering → righthand**：左手解完弦、品之后，右手才在**确定的弦**上
 * 分手指。反过来（右手先生成约束去影响左手弦品）会产生「左右手各选一根弦」的
 * 经典不一致，也会把右手代价塞进左手已经标定好的束搜索里（`cost_breakdown.righthand`
 * 的权重是 0.0，改它要 A0 重新标定）。所以右手完全不参与 `FingeringProblem`，
 * 只消费它的结果。
 *
 * ## 职责
 *
 * | 谁 | 管什么 |
 * |---|---|
 * | 左手求解器（`core/fingering`） | 弦、品、左手手指、连音/延音配对、把位 |
 * | 本类 | 从 `LinearTimeline` + `FingeringResult` 抽出「同时发声组」，决定哪些音要拨 |
 * | [RightHandAssigner] | 六项代价 + 精确 DP + 轮指 |
 *
 * ## 哪些音「不需要右手拨」（F-03）
 *
 * 两条，全部由**左手侧的事实**决定，不靠猜：
 *
 * 1. **纯延音终点**：`tie.is_tie_stop && !tie.is_tie_start`。契约规定它们不产生
 *    assignment，本类自然也不会给它们手指。
 * 2. **连音目标**：同一个 `slur_id` 的非首个出现（与 `FingeringSolverImpl.prepare`
 *    的配对口径一致）。击弦/勾弦由左手独立完成，右手不拨。
 *
 * 判定只看**连音结构**，不看上游给的 `right_finger` 是不是 null。原因很实在：
 * 接上本 pass 之后，束搜索产出的 `right_finger` 恒为 null（右手不在引擎里），
 * 拿它当「不拨」的信号会让每一个音都被跳过。黄金集校验器（`check_golden.py` §7）
 * 的口径也是「连音目标必须 null、非连音目标不能 null」，与这里逐字一致——
 * 包括**滑音**端点也按连音目标处理（校验器就是这么判的）。
 *
 * ## 契约缺口的处理（与左手侧同一口径）
 *
 * `LinearTimeline` 不带 tempo、也不带 `ticks_per_quarter`。轮指识别必须知道
 * 「一拍几个音」，所以速度只能由调用方给；默认 120 BPM / 480 TPQ 是保守工程值，
 * 与 `FingeringSolverSettings` 的默认一致。**同一个音在不同速度下可能被判成轮指或
 * 交替，这是契约缺口的事实后果，不是实现选择。**
 *
 * @property options 速度、权重、轮指参数、是否处理全部候选。
 */
class RightHandPass(
    val options: RightHandPassOptions = RightHandPassOptions(),
) {

    /**
     * 给 `result` 的每条候选补上右手手指。
     *
     * @param timeline 产生 `result` 的时间轴。
     * @param result 左手求解结果（可以是占位值：本类会覆盖除 `pinnedFingers` 之外的
     *   所有 `right_finger`）。
     * @param pinnedFingers 必须保持的右手手指（契约 H4 的锁定）。只在左手结果里
     *   **有值**的音上生效；null 不构成「保持」。
     * @return 新的 `FingeringResult` 与逐候选的右手分配明细。
     * @throws ContractPreconditionException 时间轴不满足 `linear_index == i` 或非降序。
     */
    fun apply(
        timeline: LinearTimeline,
        result: FingeringResult,
        pinnedFingers: Map<String, RightHandFinger> = emptyMap(),
    ): RightHandPassResult {
        validate(timeline)

        val candidates = ArrayList<FingeringSolution>(result.candidates.size)
        val solutions = ArrayList<RightHandSolution>(result.candidates.size)
        val planViolations = LinkedHashMap<String, RightHandViolation>()
        for (candidate in result.candidates) {
            val byNote = candidate.assignments.associateBy { it.note_id }
            val plan = buildPlan(timeline, candidate, byNote)
            val assigner = RightHandAssigner(
                RightHandOptions(
                    weights = options.weights,
                    tremolo = options.tremolo,
                    pinnedFingers = pinnedFingers,
                ),
            )
            for (violation in plan.violations) {
                planViolations.getOrPut("${violation.code}|${violation.noteId}|${violation.strokeIndex}") {
                    violation
                }
            }
            val solution = assigner.assign(
                RightHandInput(strokes = plan.strokes, tempoBpm = options.tempoBpm),
            )
            solutions += solution
            val fingers = solution.fingerByNoteId
            val updated = candidate.assignments.map { assignment ->
                val finger = fingers[assignment.note_id] ?: return@map assignment
                assignment.copy(right_finger = finger.wire)
            }
            candidates += candidate.copy(assignments = updated)
        }

        val versionSuffix = RightHandSolution.ALGO_VERSION
        val algoVersion = if (result.algo_version.endsWith("+$versionSuffix")) {
            result.algo_version
        } else {
            "${result.algo_version}+$versionSuffix"
        }
        val updatedCandidates = candidates.map { candidate ->
            candidate.copy(
                assignments = candidate.assignments.map { it.copy(algo_version = algoVersion) },
            )
        }
        return RightHandPassResult(
            result = result.copy(algo_version = algoVersion, candidates = updatedCandidates),
            solutions = solutions,
            planViolations = planViolations.values.toList(),
        )
    }

    // ── 时间轴 → 事件序列 ─────────────────────────────────────────────────

    private class Plan(
        val strokes: List<RightHandStroke>,
        val violations: List<RightHandViolation>,
    )

    private fun buildPlan(
        timeline: LinearTimeline,
        candidate: FingeringSolution,
        byNote: Map<String, FingeringAssignment>,
    ): Plan {
        val tickToMs = 60_000.0 / (options.tempoBpm * options.ticksPerQuarter)
        val slurTargets = slurTargets(timeline)
        val violations = ArrayList<RightHandViolation>()

        // 按 onset 分组；组内保持 linear_index 顺序。
        val groups = LinkedHashMap<Long, MutableList<LinearEvent>>()
        for (event in timeline.events) {
            if (event.is_rest) continue
            val tie = event.source_event.tie
            val pureTieStop = tie != null && tie.is_tie_stop && !tie.is_tie_start
            if (pureTieStop) continue
            groups.getOrPut(event.onset_tick) { mutableListOf() } += event
        }

        val strokes = ArrayList<RightHandStroke>(groups.size)
        for ((onsetTick, events) in groups) {
            val notes = ArrayList<RightHandNote>(events.size)
            val usedStrings = HashSet<Int>()
            for (event in events.sortedBy { it.linear_index }) {
                val assignment = byNote[event.note_id]
                if (assignment == null) {
                    // 发声事件没有指法：左手结果不完整，没法凭空造弦品。
                    violations += RightHandViolation(
                        code = RightHandViolation.MISSING_RIGHT_FINGER,
                        message = "${event.note_id} 是发声事件但结果里没有 assignment，" +
                            "右手无法在没有弦品的情况下分配手指",
                        noteId = event.note_id,
                    )
                    continue
                }
                if (event.note_id in slurTargets) continue // 连音目标：右手不拨
                if (assignment.string_id !in 1..6) {
                    throw ContractPreconditionException(
                        "rightHandPass",
                        "${event.note_id} 的 string_id=${assignment.string_id} 不在 1..6",
                    )
                }
                if (!usedStrings.add(assignment.string_id)) {
                    violations += RightHandViolation(
                        code = RightHandViolation.DUPLICATE_STRING_IN_STROKE,
                        message = "同一 onset（tick=$onsetTick）里 ${assignment.string_id} 弦" +
                            "出现两个音；同一根弦不可能同时发两个音，已丢弃后一个",
                        noteId = event.note_id,
                    )
                    continue
                }
                val pitch = event.pitch_midi ?: throw ContractPreconditionException(
                    "rightHandPass",
                    "${event.note_id} 没有 pitch_midi，无法判断声部",
                )
                notes += RightHandNote(
                    noteId = event.note_id,
                    linearIndex = event.linear_index,
                    stringNumber = assignment.string_id,
                    fret = assignment.fret,
                    pitchMidi = pitch,
                    onsetMs = onsetTick * tickToMs,
                    endMs = (onsetTick + event.duration_tick) * tickToMs,
                )
            }
            if (notes.isEmpty()) continue
            strokes += RightHandStroke(
                onsetMs = onsetTick * tickToMs,
                measureIndex = events.first().score_measure_index,
                notes = notes.sortedByDescending { it.stringNumber },
            )
        }
        return Plan(strokes, violations)
    }

    /**
     * 连音目标集合。
     *
     * 口径：同一个 `slur_id` 的所有出现按 `linear_index` 排序，**每个起点之后的下一个
     * 出现**是它的目标。起点用 `LinearEvent.slur_kinds` 判断（契约保证起点才有种类），
     * 这样无论上游是「两端都挂 id」（`MusicXmlParser` 就是这么做的）还是「只有起点挂
     * id」，都能配对；`slur_kinds` 全空时退化成「除第一个之外都是目标」。
     *
     * 击弦/勾弦/滑音的**种类**不改变「目标音不用右手拨」这个事实：目标音由左手完成。
     * 这也正是黄金集校验器的口径（§7：连音目标 `right_finger` 必须为 null）。
     */
    private fun slurTargets(timeline: LinearTimeline): Set<String> {
        val occurrences = LinkedHashMap<String, MutableList<LinearEvent>>()
        for (event in timeline.events) {
            if (event.is_rest) continue
            for (slurId in event.source_event.slur_ids) {
                occurrences.getOrPut(slurId) { mutableListOf() } += event
            }
        }
        val targets = HashSet<String>()
        for ((slurId, events) in occurrences) {
            if (events.size < 2) continue
            val ordered = events.sortedBy { it.linear_index }
            val starts = ordered.indices.filter { ordered[it].slur_kinds.containsKey(slurId) }
            if (starts.isEmpty()) {
                for (index in 1 until ordered.size) targets += ordered[index].note_id
            } else {
                for (start in starts) {
                    val next = ordered.getOrNull(start + 1) ?: continue
                    targets += next.note_id
                }
            }
        }
        return targets
    }

    private fun validate(timeline: LinearTimeline) {
        for (index in timeline.events.indices) {
            val event = timeline.events[index]
            if (event.linear_index != index) {
                throw ContractPreconditionException(
                    "rightHandPass",
                    "timeline.events[$index].linear_index=${event.linear_index}，必须与下标一致",
                )
            }
            if (index > 0 && event.onset_tick < timeline.events[index - 1].onset_tick) {
                throw ContractPreconditionException(
                    "rightHandPass",
                    "timeline.events 必须按 onset_tick 非降序；第 $index 个事件 ${event.onset_tick} " +
                        "早于前一个 ${timeline.events[index - 1].onset_tick}",
                )
            }
        }
    }
}

/**
 * [RightHandPass] 的参数。
 *
 * @property tempoBpm 速度：轮指识别用「一拍几个音」判定，必须给真值。
 * @property ticksPerQuarter 时间轴分辨率（契约缺口，见 `RightHandPass` 类注释）。
 * @property weights 右手六项权重。
 * @property tremolo 轮指识别参数。
 */
data class RightHandPassOptions(
    val tempoBpm: Double = RightHandInput.DEFAULT_TEMPO_BPM,
    val ticksPerQuarter: Int = DEFAULT_TICKS_PER_QUARTER,
    val weights: RightHandWeights = RightHandWeights.default(),
    val tremolo: TremoloSettings = TremoloSettings(),
) {

    init {
        require(tempoBpm.isFinite() && tempoBpm > 0.0) { "速度必须是正有限数：$tempoBpm" }
        require(ticksPerQuarter > 0) { "每四分音符 tick 数必须 > 0：$ticksPerQuarter" }
    }

    companion object {
        /** 与 `FingeringSolverSettings.defaultTicksPerQuarter` 一致（仓库口径 480）。 */
        const val DEFAULT_TICKS_PER_QUARTER: Int = 480
    }
}

/**
 * [RightHandPass] 的结果。
 *
 * @property result 填好右手手指的新指法结果。
 * @property solutions 逐候选的右手分配明细（顺序与 `result.candidates` 一致）。
 * @property planViolations 翻译阶段发现的问题（缺 assignment、同弦重复）。
 */
data class RightHandPassResult(
    val result: FingeringResult,
    val solutions: List<RightHandSolution>,
    val planViolations: List<RightHandViolation>,
) {

    /** 默认应用的那条候选的右手明细。 */
    val selectedSolution: RightHandSolution?
        get() = solutions.getOrNull(result.selected_candidate_rank - 1)

    /** 全部违规（翻译阶段 + 每条候选的）。 */
    val allViolations: List<RightHandViolation>
        get() = planViolations + solutions.flatMap { it.violations }
}
