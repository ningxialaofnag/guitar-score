package com.guitarscore.core.fingering

import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.FingeringSolver
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.KbHandle
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.RuleViolation
import com.guitarscore.contract.SolveOptions
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.UnsolvableEvent
import com.guitarscore.core.righthand.RightHandFinger
import com.guitarscore.core.righthand.RightHandPass
import com.guitarscore.core.righthand.RightHandPassOptions
import com.guitarscore.core.righthand.TremoloSettings
import com.guitarscore.core.theory.FretboardTable

/**
 * 求解器的运行参数。
 *
 * @property defaultTempoBpm **契约缺口**：`LinearTimeline` 不带速度表、也不带
 *   `ticks_per_quarter`，而 T-0201 的换把硬约束需要毫秒。调用方必须给出换算依据；
 *   默认 120 BPM（四分音符 500 ms）是保守的工程值。**建议 A0 在时间轴/`SolveOptions`
 *   上补 tempo（或直接给事件毫秒）**——否则同一份谱面在不同速度下会得到不同的换把判定，
 *   这是契约层面的事实缺口，不是实现选择。
 * @property defaultTicksPerQuarter 同上：`LinearTimeline.total_ticks` 有总时长但没有
 *   每四分音符分辨率；默认 480（仓库里 MusicXML 与 `check_golden.py` 的口径）。
 * @property localBeamWidth `resolveLocal` 的束宽（同样受 F-09 约束，默认 64）。
 * @property localMaxCandidates `resolveLocal` 输出的候选数。局部重算默认 1 条：
 *   120 ms 预算下把三套目标都跑一遍没有收益，用户改一个音时最需要的是「就近的最优解」。
 * @property localTimeBudgetMs `resolveLocal` 硬预算，契约 N-08 = 120 ms。
 * @property rightHandWeights 右手六项权重（T-0204）。不放进 `rules/`：契约权重表的
 *   `righthand` 键是 0.0 且七项和必须为 1.0，改它要 A0 重新标定，见
 *   `com.guitarscore.core.righthand.RightHandWeights` 的注释。
 * @property rightHandTremolo 轮指识别参数（T-0204）。
 * @property useMelodyFirst 路线 §4.2–4.3 的旋律优先（F-02）；默认开启，false 用于 A/B
 *   对照（与 F-02 之前的束搜索逐位相同）。
 * @property melodyDeviationWeight 旋律 4b 破坏分进入 `melody` 代价的初始校准权重。
 * @property useVoiceContext 是否把 F-02 重建的声部角色/旋律声部连接交给软代价模型；
 *   默认关闭（2026-12-16 对照显示会拉低黄金集 top-1，见 ADR-034）。
 * @property useOpenStringContext 路线 §6.4 的空弦乐句语境（T-0203）：把阶段 B 重建的
 *   旋律音下标与乐句归属交给空弦分项（同弦高把位邻音加分 / 相邻弦邻音减分 / 连续空弦
 *   减分），只影响空弦代价（不启用声部角色/长音与声部连续性语境）。默认开启；
 *   false 用于 A/B 对照。
 * @property useAdaptiveBeamWidth F-04 的可选自动加宽：束宽耗尽时用加倍后的束宽重跑，
 *   默认关闭（F-09 的 64 与 400 ms 预算保持）。打开后整段求解与局部重算都使用同一开关，
 *   且共享各自的硬预算。
 * @property maxAdaptiveBeamWidth 自动加宽上限；默认 256（64 → 128 → 256）。
 */
data class FingeringSolverSettings(
    val defaultTempoBpm: Double = 120.0,
    val defaultTicksPerQuarter: Int = 480,
    val localBeamWidth: Int = 64,
    val localMaxCandidates: Int = 1,
    val localTimeBudgetMs: Int = 120,
    val rightHandWeights: com.guitarscore.core.righthand.RightHandWeights =
        com.guitarscore.core.righthand.RightHandWeights.default(),
    val rightHandTremolo: TremoloSettings = TremoloSettings(),
    val useMelodyFirst: Boolean = true,
    val melodyDeviationWeight: Double = MelodyLinePlanner.DEFAULT_DEVIATION_WEIGHT,
    val useVoiceContext: Boolean = false,
    val useOpenStringContext: Boolean = true,
    val useAdaptiveBeamWidth: Boolean = false,
    val maxAdaptiveBeamWidth: Int = BeamSearchSettings.DEFAULT_MAX_ADAPTIVE_BEAM_WIDTH,
) {

    init {
        require(defaultTempoBpm.isFinite() && defaultTempoBpm > 0.0) {
            "默认速度必须是正有限数：$defaultTempoBpm"
        }
        require(defaultTicksPerQuarter > 0) { "每四分音符 tick 数必须 > 0" }
        require(localBeamWidth > 0) { "局部束宽必须 > 0" }
        require(localMaxCandidates in 1..BeamSearchSettings.MAX_CANDIDATES) {
            "局部候选数必须在 1..3：$localMaxCandidates"
        }
        require(localTimeBudgetMs > 0) { "局部预算必须 > 0" }
        require(melodyDeviationWeight.isFinite() && melodyDeviationWeight >= 0.0) {
            "旋律线破坏分权重必须是非负有限数：$melodyDeviationWeight"
        }
        require(maxAdaptiveBeamWidth > 0) {
            "自适应束宽上限必须 > 0：$maxAdaptiveBeamWidth"
        }
    }
}

/**
 * 一次求解的契约结果 + 引擎侧诊断（F-06）。
 *
 * @property result 契约 `FingeringResult`（与 `solve` 逐字段相同）。
 * @property diagnostics 引擎诊断；空问题的快速路径（整曲休止）为 null。
 * @property engineElapsedMs 引擎计时（与 `diagnostics.elapsedMs` 相同）。
 */
data class FingeringSolveReport(
    val result: FingeringResult,
    val diagnostics: FingeringDiagnostics?,
    val engineElapsedMs: Long,
)

/**
 * `solveSkippingUnreachable` 的结果（引擎侧扩展，不改变 `FingeringSolver.solve` 契约）。
 *
 * @property result 已按原时间轴编号的候选；`unsolvable` 为空（因为部分音被有意略过）。
 * @property skippedLinearIndices 被略过的原始时间轴下标；这些位置的音没有伪造弦品。
 */
data class FingeringSkipResult(
    val result: FingeringResult,
    val skippedLinearIndices: Set<Int>,
)

/**
 * 契约 [`FingeringSolver`] 的实现（T-0203 / T-0205 的接口层）。
 *
 * ## 职责划分
 *
 * | 层 | 输入 | 做什么 |
 * |---|---|---|
 * | 本类 | `LinearTimeline` + `KbHandle` | 分组、延音/连音配对、毫秒换算、权重读取、DTO 投影、局部重算窗口 |
 * | [BeamFingeringSolver] | [FingeringProblem] | 束搜索、去重、前三候选、锁定、代价 |
 *
 * 这一层刻意**不含任何指法判断**：它只把契约数据翻译成引擎的输入，再把引擎输出翻译
 * 回契约 DTO（字段名逐字对齐 `fingering-result.schema.json`）。
 *
 * ## 契约缺口（必须让它可见）
 *
 * 1. `LinearTimeline` 没有 tempo / `ticks_per_quarter`：换把可行性依赖毫秒，只能由
 *    [FingeringSolverSettings] 给默认值。同一份谱面换速度后，硬约束判定会不同。
 * 2. ~~`LinearTimeline` 只带 `slur_ids`，不带 `Score.slurs` 的连音种类~~
 *    **已补**：A2 展开时把起点事件的 `slur_id → 种类` 带进 `LinearEvent.slur_kinds`，
 *    本层据此设置 `FingeringSlur.kind`（hammer_on/pull_off 要求同弦同把位，
 *    slide 两端 `is_slide=true`）；只有空 map（旧时间轴或悬挂引用）才退回 `LEGATO`。
 * 3. `SolveOptions.locked_note_ids` 只说「不许改」，没有携带锁定值：本实现从
 *    `LinearEvent.source_event` 的 `string_id/fret/left_finger` 取原值（导入谱带的
 *    既有指法就是它）；没有原值的锁视为无法保持，整体失败（契约 H4 的「无法保持时
 *    整体失败并说明原因」）。
 * 4. `LinearEvent` 没有「这个音属于哪个和弦组」的字段：`chord_id` 只能按
 *    「同一 onset 的第一个事件」推断（与黄金集校验器口径一致）。
 *
 * ## 右手
 *
 * 右手是**左手的后置 pass**（T-0204，`core/righthand`）：束搜索产出的
 * `FingeredNote.rightFinger` 恒为 null，本类的 [applyRightHand] 在投影成契约 DTO
 * 之后统一分配手指，再回填 `right_finger`。依赖方向固定为
 * `fingering → righthand`（根 `build.gradle.kts` 的 `coreModuleDependencies` 已放开），
 * righthand 只吃 contracts + model，不反向依赖本模块。
 *
 * 为什么不做进束搜索：
 *
 * 1. 右手要在**确定的弦**上分手指，而弦是左手定的；把右手塞进搜索会诱导「为了右手
 *    好弹而换弦」，与左手已标定的代价纠缠，谁也说不清差异来自哪一层。
 * 2. 契约七项代价里的 `righthand` 权重是 **0.0**（七项和必须为 1.0）。让它非零要
 *    A0 重新标定权重表并复核黄金集 72% 的基线，是另一张卡。
 * 3. 后置 pass 不改变左手的任何结论：T-0203 的候选、把位、代价与无右手时逐字段相同。
 *
 * @property settings 运行参数（默认速度、局部重算参数）。
 * @property rules 规则快照；`solve` 会按 `KbHandle` 的权重版本再做一次覆盖。
 * @property hardConstraints T-0201 的硬约束滤镜（与引擎共享同一份配置）。
 */
class FingeringSolverImpl(
    val settings: FingeringSolverSettings = FingeringSolverSettings(),
    val rules: SoftCostRules = SoftCostRules.builtInDefault(),
    val hardConstraints: HardConstraintFilter = HardConstraintFilter(),
) : FingeringSolver {

    /** 全曲/整页求解。签名与语义见 `contracts/idl/FingeringSolver.kt`。 */
    override fun solve(
        timeline: LinearTimeline,
        kb: KbHandle,
        opts: SolveOptions,
    ): FingeringResult = solveWithDiagnostics(timeline, kb, opts).result

    /**
     * 与 [solve] 完全相同的求解，但连同引擎侧诊断（F-06）一起返回。
     *
     * 契约 `FingeringResult` 冻结、不放诊断字段，所以诊断只在引擎侧出口用；工具
     * （`score-lint`）或以后的界面调用这里取诊断。诊断不参与搜索/排序，结果与 [solve]
     * 逐字段相同（同一次搜索的产物）。
     */
    fun solveWithDiagnostics(
        timeline: LinearTimeline,
        kb: KbHandle,
        opts: SolveOptions,
    ): FingeringSolveReport {
        validateTimeline(timeline, "solve")
        if (opts.beam_width <= 0) {
            throw ContractPreconditionException("solve", "beam_width 必须 > 0：${opts.beam_width}")
        }
        if (opts.max_shapes_per_event <= 0) {
            throw ContractPreconditionException(
                "solve",
                "max_shapes_per_event 必须 > 0：${opts.max_shapes_per_event}",
            )
        }
        if (opts.max_candidates < 1) {
            throw ContractPreconditionException(
                "solve",
                "max_candidates 必须 >= 1：${opts.max_candidates}",
            )
        }
        val rulesForCall = rulesFor(kb, opts.weights_version)
        val engine = BeamFingeringSolver(
            costModel = SoftCostModel(
                rules = rulesForCall,
                hardConstraints = hardConstraints,
            ),
            hardConstraints = hardConstraints,
            useMelodyFirst = settings.useMelodyFirst,
            melodyDeviationWeight = settings.melodyDeviationWeight,
            useVoiceContext = settings.useVoiceContext,
            useOpenStringContext = settings.useOpenStringContext,
        )
        val prepared = prepare(
            timeline = timeline,
            forced = forcedPlacementsFromTimeline(timeline, opts.locked_note_ids),
            settings = settings,
        )
        val search = engine.solve(
            problem = prepared.problem,
            settings = BeamSearchSettings(
                beamWidth = opts.beam_width,
                maxCandidates = minOf(opts.max_candidates, BeamSearchSettings.MAX_CANDIDATES),
                maxShapesPerEvent = opts.max_shapes_per_event,
                timeBudgetMs = opts.time_budget_ms,
                useAdaptiveBeamWidth = settings.useAdaptiveBeamWidth,
                maxAdaptiveBeamWidth = settings.maxAdaptiveBeamWidth,
            ),
            contractName = "solve",
            cancellation = opts.cancellation,
        )
        val solved = toContractResult(
            search = search,
            timeline = timeline,
            lockedNoteIds = opts.locked_note_ids,
            rules = rulesForCall,
        )
        // T-0204：右手分配是左手的后置 pass。锁定音的右手保持导入谱里的原值（H4）。
        val result = applyRightHand(
            timeline = timeline,
            result = solved,
            pinned = pinnedRightFingers(timeline, opts.locked_note_ids),
            contractName = "solve",
        )
        return FingeringSolveReport(
            result = result,
            diagnostics = search.diagnostics,
            engineElapsedMs = search.elapsedMs,
        )
    }

    /**
     * 整曲兜底求解：遇到物理不可达或接不上任何存活束的事件时，**只略过该事件**并
     * 保留上一步的束继续向后搜索。与反复「删掉坏音再全曲重解」相比，前者一趟扫完，
     * 不再为后段暴露出的一两个坏音重复计算前面几百小节；后者在《八首小品合集》
     * 真实 OMR 谱上要重跑 14 遍（JVM 16.6 秒，release 模拟器 59–128 秒）。
     *
     * 这不是契约 `solve`：`solve` 仍保持无解返回空候选 + `unsolvable`。调用方必须把
     * [FingeringSkipResult.skippedLinearIndices] 明示给用户，不能把结果当完整指法。
     * 略过不会改 Score 音符，也不会编造弦品。
     */
    fun solveSkippingUnreachable(
        timeline: LinearTimeline,
        kb: KbHandle,
        opts: SolveOptions,
        collectCostDetails: Boolean = true,
    ): FingeringSkipResult {
        validateTimeline(timeline, "solve")
        if (opts.beam_width <= 0) {
            throw ContractPreconditionException("solve", "beam_width 必须 > 0：${opts.beam_width}")
        }
        if (opts.max_shapes_per_event <= 0) {
            throw ContractPreconditionException(
                "solve",
                "max_shapes_per_event 必须 > 0：${opts.max_shapes_per_event}",
            )
        }
        if (opts.max_candidates < 1) {
            throw ContractPreconditionException(
                "solve",
                "max_candidates 必须 >= 1：${opts.max_candidates}",
            )
        }
        val rulesForCall = rulesFor(kb, opts.weights_version)
        val engine = BeamFingeringSolver(
            costModel = SoftCostModel(
                rules = rulesForCall,
                hardConstraints = hardConstraints,
            ),
            hardConstraints = hardConstraints,
            useMelodyFirst = settings.useMelodyFirst,
            melodyDeviationWeight = settings.melodyDeviationWeight,
            useVoiceContext = settings.useVoiceContext,
            useOpenStringContext = settings.useOpenStringContext,
        )
        val prepared = prepare(
            timeline = timeline,
            forced = forcedPlacementsFromTimeline(timeline, opts.locked_note_ids),
            settings = settings,
            tolerateOverfullOnset = true,
        )
        val search = engine.solve(
            problem = prepared.problem,
            settings = BeamSearchSettings(
                beamWidth = opts.beam_width,
                maxCandidates = minOf(opts.max_candidates, BeamSearchSettings.MAX_CANDIDATES),
                maxShapesPerEvent = opts.max_shapes_per_event,
                timeBudgetMs = opts.time_budget_ms,
                useAdaptiveBeamWidth = settings.useAdaptiveBeamWidth,
                maxAdaptiveBeamWidth = settings.maxAdaptiveBeamWidth,
                collectCostDetails = collectCostDetails,
            ),
            contractName = "solve",
            cancellation = opts.cancellation,
            tolerateUnreachable = true,
        )
        val solved = toContractResult(
            search = search,
            timeline = timeline,
            lockedNoteIds = opts.locked_note_ids,
            rules = rulesForCall,
        )
        // 右手后置 pass 对缺 assignment 的发声事件只记 violation（不抛），所以部分解也可用。
        val result = applyRightHand(
            timeline = timeline,
            result = solved,
            pinned = pinnedRightFingers(timeline, opts.locked_note_ids),
            contractName = "solve",
        )
        return FingeringSkipResult(
            result = result,
            skippedLinearIndices = prepared.preSkippedLinearIndices +
                search.skipped.map { it.linearIndex }.toSet(),
        )
    }

    /**
     * 局部重算（契约 N-08 / H4）。
     *
     * ## 窗口
     *
     * 重算窗口 = `dirty` 的最小/最大**谱面小节** ± 2 小节（按 `score_measure_index`，
     * 不是线性序号）。窗口外的事件逐字段沿用 `prev`。
     *
     * ## 锁定与冻结（H4）
     *
     * 锁定集合 = `prev.locked_note_ids` ∪ `{user_modified == true}`。**含锁定音的事件
     * 整小节事件冻结**：只保证「锁定音逐字段不变」并重算同一窗口里的其它事件。这是
     * 比契约要求更保守的策略——契约说「跳过它、重算窗口内其他音」，本实现连它所在的
     * 和弦一起跳过，因为把位/手指是整只手共享的：在同一和弦里换掉其它音的手指，很可能
     * 连带改掉锁定音的 `position` 或手指，那就违反 H4 了。冻结整和弦是唯一能无条件
     * 保证「逐字段不变」的做法。
     *
     * ## 失败回退
     *
     * 如果某个窗口段找不到可行解（例如用户改出来的音与边界换把冲突），该段回退到
     * `prev` 的值——**不抛「无解」**，因为契约的 `resolveLocal` 没有 `unsolvable` 出口，
     * 而把用户已经接受的结果改坏比「这次没优化」更糟。
     */
    override fun resolveLocal(
        timeline: LinearTimeline,
        prev: FingeringResult,
        dirty: List<Int>,
    ): FingeringResult {
        validateTimeline(timeline, "resolveLocal")
        if (prev.timeline_revision != timeline.score_revision) {
            throw ContractPreconditionException(
                "resolveLocal",
                "prev.timeline_revision=${prev.timeline_revision} 与 " +
                    "timeline.score_revision=${timeline.score_revision} 不一致",
            )
        }
        if (dirty.isEmpty()) return prev
        val previousPrimary = prev.candidates.firstOrNull() ?: return prev
        for (index in dirty) {
            if (index !in timeline.events.indices) {
                throw ContractPreconditionException(
                    "resolveLocal",
                    "dirty 下标 $index 越界（事件数 ${timeline.events.size}）",
                )
            }
        }

        // H-32：反复展开后同一 note_id 在每个 linear_index 上各有一条 assignment。
        // 每个出现位置必须按 linear_index 取回自己的那一条，不能再按 note_id 建表
        // （那会把前一遍的 linear_index、累计代价与事件下标覆盖成后一遍的）。
        val previousByLinear = LinkedHashMap<Int, FingeringAssignment>()
        for (assignment in previousPrimary.assignments) {
            if (previousByLinear.put(assignment.linear_index, assignment) != null) {
                throw ContractPreconditionException(
                    "resolveLocal",
                    "prev 里出现重复 linear_index：${assignment.linear_index}",
                )
            }
        }
        val previousByNote = LinkedHashMap<String, FingeringAssignment>()
        for (assignment in previousPrimary.assignments) {
            val first = previousByNote[assignment.note_id]
            if (first == null) {
                previousByNote[assignment.note_id] = assignment
            } else if (
                first.string_id != assignment.string_id ||
                first.fret != assignment.fret ||
                first.left_finger != assignment.left_finger
            ) {
                throw ContractPreconditionException(
                    "resolveLocal",
                    "prev 里 ${assignment.note_id} 的多遍指法不一致（H-32）：" +
                        "linear ${first.linear_index} 是 ${first.string_id} 弦 ${first.fret} 品 / " +
                        "手指 ${first.left_finger}，linear ${assignment.linear_index} 是 " +
                        "${assignment.string_id} 弦 ${assignment.fret} 品 / 手指 ${assignment.left_finger}",
                )
            }
        }
        val locked = LinkedHashSet(prev.locked_note_ids)
        for (candidate in prev.candidates) {
            for (assignment in candidate.assignments) {
                if (assignment.user_modified) locked += assignment.note_id
            }
        }

        var prepared = prepare(
            timeline = timeline,
            forced = forcedPlacementsFromPrevious(locked, previousByNote),
            settings = settings,
        )
        var problem = prepared.problem

        // 窗口小节：dirty 的最小/最大谱面小节 ± 2。
        val dirtyMeasures = dirty.map { timeline.events[it].score_measure_index }
        val windowFrom = dirtyMeasures.min() - LOCAL_MEASURE_MARGIN
        val windowTo = dirtyMeasures.max() + LOCAL_MEASURE_MARGIN

        val frozenSteps = BooleanArray(problem.stepCount)
        for (step in 0 until problem.stepCount) {
            val inWindow = problem.chords[step].measureIndex in windowFrom..windowTo
            val containsLocked = problem.chords[step].notes.any { it.noteId in locked }
            frozenSteps[step] = !inWindow || containsLocked
        }

        // H-32 跨窗口：同一 note_id 的各次出现若不在同一个可重算段里（中间隔着冻结事件，
        // 或自身就是冻结事件），段内搜索看不到它的首次出现，H-32 无法在段内比对。
        // 此时把该 note_id 钉在 prev 的值上，保证局部重算后两遍仍然一致；若把它留在
        // 段内自由求解，前一遍改了、后一遍仍是旧值，就会退回「同一段音乐两套指法」。
        val segmentOfStep = IntArray(problem.stepCount) { -1 }
        var segmentCount = 0
        var scanStep = 0
        while (scanStep < problem.stepCount) {
            if (frozenSteps[scanStep]) {
                scanStep++
                continue
            }
            var scanEnd = scanStep
            while (scanEnd + 1 < problem.stepCount && !frozenSteps[scanEnd + 1]) scanEnd++
            for (index in scanStep..scanEnd) segmentOfStep[index] = segmentCount
            segmentCount++
            scanStep = scanEnd + 1
        }
        val occurrencesByNote = LinkedHashMap<String, MutableList<Int>>()
        for ((stepIndex, chord) in problem.chords.withIndex()) {
            for (note in chord.notes) {
                occurrencesByNote.getOrPut(note.noteId) { mutableListOf() } += stepIndex
            }
        }
        val splitRepeats = LinkedHashMap<String, ForcedPlacement>()
        for ((noteId, steps) in occurrencesByNote) {
            if (steps.size <= 1) continue
            val segments = steps.map { segmentOfStep[it] }.distinct()
            if (segments.size == 1 && segments[0] >= 0) continue
            val previous = previousByNote[noteId]
                ?: throw ContractPreconditionException(
                    "resolveLocal",
                    "反复音 $noteId 在 prev 里没有 assignment，无法保持两遍一致",
                )
            splitRepeats[noteId] = ForcedPlacement(
                stringNumber = previous.string_id,
                fret = previous.fret,
                leftFinger = previous.left_finger?.let { LeftFinger.ofNumber(it) },
            )
        }
        if (splitRepeats.isNotEmpty()) {
            val combinedForced = LinkedHashMap<String, ForcedPlacement>()
            combinedForced.putAll(forcedPlacementsFromPrevious(locked, previousByNote))
            combinedForced.putAll(splitRepeats)
            prepared = prepare(
                timeline = timeline,
                forced = combinedForced,
                settings = settings,
            )
            problem = prepared.problem
        }

        val engine = BeamFingeringSolver(
            costModel = SoftCostModel(rules = rules, hardConstraints = hardConstraints),
            hardConstraints = hardConstraints,
            useMelodyFirst = settings.useMelodyFirst,
            melodyDeviationWeight = settings.melodyDeviationWeight,
            useVoiceContext = settings.useVoiceContext,
            useOpenStringContext = settings.useOpenStringContext,
        )
        val localSettings = BeamSearchSettings(
            beamWidth = settings.localBeamWidth,
            maxCandidates = settings.localMaxCandidates,
            timeBudgetMs = settings.localTimeBudgetMs,
            useAdaptiveBeamWidth = settings.useAdaptiveBeamWidth,
            maxAdaptiveBeamWidth = settings.maxAdaptiveBeamWidth,
        )

        val recomputed = HashMap<Int, FingeredNote>() // linear_index -> 新 assignment
        val segmentCosts = HashMap<Int, CostBreakdown>() // step -> 新事件代价
        var step = 0
        while (step < problem.stepCount) {
            if (frozenSteps[step]) {
                step++
                continue
            }
            var end = step
            while (end + 1 < problem.stepCount && !frozenSteps[end + 1]) end++
            val segment = step..end
            val boundary = buildBoundary(problem, segment, previousByLinear)
            val search = engine.solveRange(
                problem = problem,
                range = segment,
                boundary = boundary,
                settings = localSettings,
                contractName = "resolveLocal",
            )
            val candidate = search.candidates.firstOrNull()
            if (candidate != null) {
                for (note in candidate.notes) recomputed[note.linearIndex] = note
                for ((index, cost) in candidate.stepCosts.withIndex()) {
                    segmentCosts[segment.first + index] = cost
                }
            }
            step = end + 1
        }

        // 合并：按时间轴顺序重建 assignment；窗口外/冻结段沿用 prev（逐字段不变）。
        val stepOfLinear = prepared.stepOfLinear
        val merged = ArrayList<FingeringAssignment>(timeline.events.size)
        var runningCost = 0.0
        var lastStep = -1
        for (event in timeline.events) {
            val assignmentStep = stepOfLinear[event.linear_index]
            if (assignmentStep < 0) continue
            if (assignmentStep != lastStep) {
                lastStep = assignmentStep
                val recomputedCost = segmentCosts[assignmentStep]
                runningCost += if (recomputedCost != null) {
                    costTotal(recomputedCost)
                } else {
                    val firstLinear = problem.chords[assignmentStep].notes.first().linearIndex
                    val previous = previousByLinear[firstLinear]
                        ?: throw ContractPreconditionException(
                            "resolveLocal",
                            "prev 缺少 linear $firstLinear 的 assignment，无法沿用窗口外代价",
                        )
                    costTotal(previous.cost_breakdown)
                }
            }
            val newNote = recomputed[event.linear_index]
            if (newNote != null) {
                merged += toContractAssignment(
                    note = newNote,
                    candidateRank = 1,
                    algoVersion = algoVersion(rules),
                    cumulativeCost = runningCost,
                    userModified = false,
                )
            } else {
                val previous = previousByLinear[event.linear_index]
                    ?: throw ContractPreconditionException(
                        "resolveLocal",
                        "prev 缺少 ${event.note_id}（linear ${event.linear_index}）的 assignment，" +
                            "局部重算不能丢音",
                    )
                merged += previous.copy(candidate_rank = 1)
            }
        }

        // 总代价按**事件**求和，不能按 assignment 求和：同一和弦的多个音共享同一份
        // 事件代价，逐音相加会重复计数。
        var totalCost = 0.0
        for (index in problem.chords.indices) {
            val chord = problem.chords[index]
            val cost = segmentCosts[index]
                ?: previousByLinear[chord.notes.first().linearIndex]?.cost_breakdown
                ?: continue
            totalCost += costTotal(cost)
        }

        val solution = FingeringSolution(
            candidate_rank = 1,
            label = CandidateLabel.LEAST_EFFORT,
            total_cost = totalCost,
            move_count = moveCount(merged, stepOfLinear),
            max_span = maxSpan(merged, stepOfLinear),
            barre_count = merged.mapNotNull { it.barre_group_id }.distinct().size,
            hold_break_count = 0,
            assignments = merged,
        )
        val mergedResult = FingeringResult(
            version = MODEL_VERSION,
            timeline_revision = timeline.score_revision,
            algo_version = algoVersion(rules),
            locked_note_ids = locked.sorted().toSet(),
            candidate_count = 1,
            selected_candidate_rank = 1,
            candidates = listOf(solution),
            unsolvable = emptyList(),
        )
        // T-0204：契约 H4 要求锁定音「弦、品、左手、右手」逐字段不变。窗口外与锁定
        // 事件的右手必须沿用 prev，所以把它们全部 pin 住，只让窗口内重新分配——
        // 否则右手的 DP 会顺着链一路改到窗口外，H4 就破了。
        val windowPins = LinkedHashMap<String, RightHandFinger>()
        for (assignment in merged) {
            if (assignment.linear_index in recomputed) continue
            val finger = RightHandFinger.ofWire(assignment.right_finger) ?: continue
            windowPins[assignment.note_id] = finger
        }
        return applyRightHand(
            timeline = timeline,
            result = mergedResult,
            pinned = windowPins,
            contractName = "resolveLocal",
        )
    }

    // ── 右手后置 pass（T-0204） ────────────────────────────────────────────

    /**
     * 给契约结果补右手手指。
     *
     * 依赖方向是 **fingering → righthand**：左手解完弦品之后右手才在确定的弦上分手指。
     * 右手不参与束搜索，所以左手的代价、候选、把位判定与 T-0203 完全一致；右手只
     * 改写 `right_finger` 与 `algo_version`。
     *
     * 这个 pass 是**幂等**的：对已经填过右手的结果再跑一次，得到逐字段相同的结果
     * （同输入同输出），所以在 `resolveLocal` 里合并之后再整体跑一遍是安全的。
     */
    private fun applyRightHand(
        timeline: LinearTimeline,
        result: FingeringResult,
        pinned: Map<String, RightHandFinger>,
        contractName: String,
    ): FingeringResult {
        if (result.candidates.isEmpty()) return result
        val pass = RightHandPass(
            RightHandPassOptions(
                tempoBpm = settings.defaultTempoBpm,
                ticksPerQuarter = settings.defaultTicksPerQuarter,
                weights = settings.rightHandWeights,
                tremolo = settings.rightHandTremolo,
            ),
        )
        return try {
            pass.apply(timeline, result, pinned).result
        } catch (error: ContractPreconditionException) {
            // 右手是「锦上添花」的一层：它失败不应该让左手已经算出来的指法整体不可用。
            // 这一层失败只可能来自时间轴/结果自相矛盾（缺 assignment、弦号越界），
            // 而那种情况下左手结果本身已经不可信——把原因带出去，不要静默吞。
            throw ContractPreconditionException(
                contractName,
                "右手分配失败（左手结果保持不变）：${error.message}",
            )
        }
    }

    /**
     * `solve` 的右手锁定值：锁定音在导入谱里本来就带着的 `right_finger`。
     *
     * 只有**非空**的原值才构成锁定；null 不构成「保持」（契约 F-03 要求非连音目标
     * 不能为 null，保持一个 null 反而是缺陷）。
     */
    private fun pinnedRightFingers(
        timeline: LinearTimeline,
        lockedNoteIds: Set<String>,
    ): Map<String, RightHandFinger> {
        if (lockedNoteIds.isEmpty()) return emptyMap()
        val pins = LinkedHashMap<String, RightHandFinger>()
        for (event in timeline.events) {
            if (event.note_id !in lockedNoteIds) continue
            val finger = RightHandFinger.ofWire(event.source_event.right_finger) ?: continue
            pins[event.note_id] = finger
        }
        return pins
    }

    // ── 时间轴 → 引擎问题 ─────────────────────────────────────────────────

    private class Prepared(
        val problem: FingeringProblem,
        /** linear_index → 事件（step）下标；非发声事件为 null。 */
        val stepOfLinear: IntArray,
        /**
         * 容忍求解时在分组阶段就确定要略过的音（例如同一 onset 上的装饰音 / 重复音
         * 超过六弦上限）。它们没有对应的搜索步，但仍须出现在 skipped 里，
         * 不能静默丢掉指法。
         */
        val preSkippedLinearIndices: Set<Int> = emptySet(),
    )

    /** 一个连音端点：所在手型与音下标，以及在「它是起点」时从事件上取到的种类。 */
    private data class SlurOccurrence(
        val chordIndex: Int,
        val noteIndex: Int,
        val kind: SlurKind?,
        /** 该出现是连音起点（契约只给起点填 `slur_kinds`）。 */
        val isStart: Boolean = false,
    )

    /**
     * 路线 H-16：把源事件的泛音信息归一成引擎可判定的形态。
     *
     * 契约 `Event.techniques.harmonic` 是权威；MusicXML 的 `<fret>` 等源指法
     * 只在字段缺省时兜底。`FretboardTable.standard` 与 `FingeringSolverImpl` 的
     * 候选枚举器使用同一张标准定弦表（本类没有注入自定义定弦的入口）。
     */
    private fun harmonicOf(event: LinearEvent, midi: Int): HarmonicTechnique? =
        HarmonicCandidates.normalize(
            harmonic = event.source_event.techniques?.harmonic,
            sourceFret = event.source_event.fret,
            sourceString = event.source_event.string_id,
            soundingMidi = midi,
            openMidiOf = { stringNumber ->
                FretboardTable.standard.position(stringNumber, 0).midi
            },
        )

    private fun prepare(
        timeline: LinearTimeline,
        forced: Map<String, ForcedPlacement>,
        settings: FingeringSolverSettings,
        tolerateOverfullOnset: Boolean = false,
    ): Prepared {
        val tickToMs = 60_000.0 / (settings.defaultTempoBpm * settings.defaultTicksPerQuarter)
        val events = timeline.events
        if (events.isEmpty()) {
            throw ContractPreconditionException("solve", "timeline 没有任何事件")
        }

        // 按 onset 分组（同一时刻 = 一个手型）。契约定事件按 onset 非降序。
        val groups = LinkedHashMap<Long, MutableList<LinearEvent>>()
        for (event in events) {
            groups.getOrPut(event.onset_tick) { mutableListOf() } += event
        }

        val chords = ArrayList<FingeringChord>(groups.size)
        val stepOfLinear = IntArray(events.size) { -1 }
        val preSkippedLinearIndices = LinkedHashSet<Int>()
        // H-32：反复展开后同一 note_id 会出现在多个 linear_index 上，延音/连音的配对
        // 必须按 linear_index 定位，不能用 note_id 建表（后一遍会覆盖前一遍的位置）。
        val noteIndexOfLinear = IntArray(events.size) { -1 }
        for ((onsetTick, groupEvents) in groups) {
            val sorted = groupEvents.sortedBy { it.linear_index }
            var sounding = ArrayList<LinearEvent>(sorted.size)
            for (event in sorted) {
                if (event.is_rest) continue
                val tie = event.source_event.tie
                val pureTieStop = tie != null && tie.is_tie_stop && !tie.is_tie_start
                if (pureTieStop) continue
                sounding += event
            }
            // R184 / D-008：真实 OMR 整本里有两种「同一 onset 超过六个音」：
            // 1) 装饰音时值为 0、和主音共用 onset（其中一本一次有 188–205 个装饰音）；
            // 2) OMR 把同一个音误复制成超过六份的普通和弦（《樱花变奏曲》12 个）。
            // 它们都不是六弦能同时按下的手型，构造 FingeringProblem 时的 require 会让
            // 整本书打不开。严格 solve 仍按契约报错；只有「跳过不可达」兜底才可以
            // 在分组阶段跳过这些音：不改原谱，不给它们编弦品，其余音照常求解。
            if (tolerateOverfullOnset && sounding.size > 6) {
                val withoutGrace = sounding.filterNot { it.source_event.is_grace }
                if (withoutGrace.size <= 6) {
                    // 优先只略过装饰音，保留它们后面的实际和弦。
                    preSkippedLinearIndices += sounding
                        .filter { it.source_event.is_grace }
                        .map { it.linear_index }
                    sounding = ArrayList(withoutGrace)
                } else {
                    // 普通音本身也超过六根弦：整组都不生成指法，不裁掉也不伪造音符。
                    preSkippedLinearIndices += sounding.map { it.linear_index }
                    sounding = ArrayList()
                }
            }
            if (sounding.isEmpty()) continue
            val notes = ArrayList<FingeringNote>(sounding.size)
            val stepIndex = chords.size
            for ((noteIndex, event) in sounding.withIndex()) {
                val midi = event.pitch_midi ?: throw ContractPreconditionException(
                    "solve",
                    "发声事件 ${event.note_id} 没有 pitch_midi",
                )
                notes += FingeringNote(
                    noteId = event.note_id,
                    linearIndex = event.linear_index,
                    midi = midi,
                    // 路线 §4.2：旋律声部按 (staff_index, voice_index) 的惯例顺序判定；
                    // 契约里这两个字段都在（voice_index 在 LinearEvent 上，staff_index 在源事件上）。
                    voiceIndex = event.voice_index,
                    staffIndex = event.source_event.staff_index,
                    vibrato = event.source_event.techniques?.vibrato != null,
                    harmonic = harmonicOf(event, midi),
                )
                stepOfLinear[event.linear_index] = stepIndex
                noteIndexOfLinear[event.linear_index] = noteIndex
            }
            val chordId = if (sorted.size > 1) sorted.first().note_id else null
            chords += FingeringChord(
                onsetMs = onsetTick * tickToMs,
                durationMs = sorted.first().duration_tick * tickToMs,
                measureIndex = sorted.first().score_measure_index,
                chordId = chordId,
                notes = notes,
            )
        }
        if (chords.isEmpty()) {
            throw ContractPreconditionException("solve", "timeline 里没有可发声的事件")
        }

        // 延音：同音高配对（起点 → 纯终点），终点给出 endMs。
        val ties = ArrayList<FingeringTie>()
        val openTies = HashMap<Int, ArrayList<Pair<Int, Int>>>()
        // H-15：纯延音终点不进入 chords，但终点上的揉弦标记要求被延音的那个源音
        // 也不能是空弦；配对成功时把旗标补给源音。若源音早已按揉弦过滤则幂等。
        fun markTieSourceVibrato(source: Pair<Int, Int>) {
            val chord = chords[source.first]
            val note = chord.notes[source.second]
            if (note.vibrato) return
            val notes = chord.notes.toMutableList()
            notes[source.second] = note.copy(vibrato = true)
            chords[source.first] = chord.copy(notes = notes)
        }
        // H-16：泛音标记同样可能只写在延音终点上（被延音的音才是要轻触/按弦的音）。
        // 配对成功后把旗标回填给源音，避免「前音普通按法、延音终点泛音」绕过泛音点约束。
        fun markTieSourceHarmonic(source: Pair<Int, Int>, harmonic: HarmonicTechnique?) {
            if (harmonic == null) return
            val chord = chords[source.first]
            val note = chord.notes[source.second]
            if (note.harmonic != null) return
            val notes = chord.notes.toMutableList()
            notes[source.second] = note.copy(harmonic = harmonic)
            chords[source.first] = chord.copy(notes = notes)
        }
        for (event in events) {
            val tie = event.source_event.tie ?: continue
            if (event.is_rest) continue
            val pitch = event.pitch_midi ?: continue
            val eventVibrato = event.source_event.techniques?.vibrato != null
            val eventHarmonic = harmonicOf(event, pitch)
            if (tie.is_tie_start && !tie.is_tie_stop) {
                val stepIndex = stepOfLinear[event.linear_index]
                if (stepIndex < 0) continue
                openTies.getOrPut(pitch) { ArrayList() } +=
                    (stepIndex to noteIndexOfLinear[event.linear_index])
            } else if (tie.is_tie_stop && !tie.is_tie_start) {
                val stack = openTies[pitch]
                if (stack.isNullOrEmpty()) continue
                val source = stack.removeAt(stack.lastIndex)
                if (eventVibrato) markTieSourceVibrato(source)
                markTieSourceHarmonic(source, eventHarmonic)
                ties += FingeringTie(
                    fromChordIndex = source.first,
                    fromNoteIndex = source.second,
                    endMs = (event.onset_tick + event.duration_tick) * tickToMs,
                )
            } else if (tie.is_tie_start && tie.is_tie_stop) {
                // `continue`（既是终点又是起点）：契约首批不支持，按「前一条结束 + 新一条
                // 从这里开始」处理，并在 KDoc 里标明。
                val stack = openTies[pitch]
                if (!stack.isNullOrEmpty()) {
                    val source = stack.removeAt(stack.lastIndex)
                    if (eventVibrato) markTieSourceVibrato(source)
                    markTieSourceHarmonic(source, eventHarmonic)
                    ties += FingeringTie(
                        fromChordIndex = source.first,
                        fromNoteIndex = source.second,
                        endMs = (event.onset_tick + event.duration_tick) * tickToMs,
                    )
                }
                val stepIndex = stepOfLinear[event.linear_index]
                if (stepIndex >= 0) {
                    openTies.getOrPut(pitch) { ArrayList() } +=
                        (stepIndex to noteIndexOfLinear[event.linear_index])
                }
            }
        }

        // 连音：同一个 slur_id 的端点配对。契约保证只有起点事件带 `slur_kinds`，所以
        // 起点 = `slur_kinds` 里含该 id 的出现，配给它的下一个出现；老时间轴（slur_kinds
        // 全空）无法区分起点，退回旧口径「相邻出现两两配对」。反复展开后每个 slur_id 会
        // 出现「起点、终点、起点、终点」，只有按起点配对才不会把前一遍终点配给后一遍起点。
        val slurs = ArrayList<FingeringSlur>()
        val slurOccurrences = LinkedHashMap<String, MutableList<SlurOccurrence>>()
        for (event in events) {
            val stepIndex = stepOfLinear[event.linear_index]
            if (stepIndex < 0) continue
            val noteIndex = noteIndexOfLinear[event.linear_index]
            for (slurId in event.source_event.slur_ids) {
                slurOccurrences.getOrPut(slurId) { mutableListOf() } += SlurOccurrence(
                    chordIndex = stepIndex,
                    noteIndex = noteIndex,
                    kind = event.slur_kinds[slurId],
                    isStart = event.slur_kinds.containsKey(slurId),
                )
            }
        }
        for ((_, occurrences) in slurOccurrences) {
            if (occurrences.size < 2) continue
            fun addSlur(from: SlurOccurrence, to: SlurOccurrence) {
                if (from.chordIndex == to.chordIndex) return
                val ordered = if (from.chordIndex < to.chordIndex) from to to else to to from
                slurs += FingeringSlur(
                    fromChordIndex = ordered.first.chordIndex,
                    fromNoteIndex = ordered.first.noteIndex,
                    toChordIndex = ordered.second.chordIndex,
                    toNoteIndex = ordered.second.noteIndex,
                    // 种类在起点事件上；相邻两遍起点判定按时间轴顺序，不是按 note_id。
                    kind = ordered.first.kind ?: SlurKind.LEGATO,
                )
            }
            val starts = occurrences.indices.filter { occurrences[it].isStart }
            if (starts.isEmpty()) {
                for (index in 1 until occurrences.size) {
                    addSlur(occurrences[index - 1], occurrences[index])
                }
            } else {
                for (startIndex in starts) {
                    val target = occurrences.getOrNull(startIndex + 1) ?: continue
                    addSlur(occurrences[startIndex], target)
                }
            }
        }

        return Prepared(
            problem = FingeringProblem(
                chords = chords,
                ties = ties,
                slurs = slurs,
                forcedPlacements = forced,
                // 路线 §4.1/§4.4：乐句切分与趋势要按拍算。这里的 tickToMs 已由调用方给的
                // 速度与 ticks_per_quarter 换算，四分音符毫秒 = ticks_per_quarter × tickToMs。
                quarterMs = settings.defaultTicksPerQuarter * tickToMs,
            ),
            stepOfLinear = stepOfLinear,
            preSkippedLinearIndices = preSkippedLinearIndices,
        )
    }

    /**
     * `solve` 的锁定值来源：`LinearEvent.source_event` 的既有指法（导入谱里带的
     * `string_id/fret/left_finger`）。没有原值就无法保持 → 契约 H4 的「整体失败并说明原因」。
     */
    private fun forcedPlacementsFromTimeline(
        timeline: LinearTimeline,
        lockedNoteIds: Set<String>,
    ): Map<String, ForcedPlacement> {
        if (lockedNoteIds.isEmpty()) return emptyMap()
        val byId = timeline.events.associateBy { it.note_id }
        val forced = LinkedHashMap<String, ForcedPlacement>()
        for (noteId in lockedNoteIds) {
            val event = byId[noteId]
                ?: throw ContractPreconditionException("solve", "锁定音 $noteId 不在时间轴里")
            val source = event.source_event
            val stringId = source.string_id
            val fret = source.fret
            if (stringId == null || fret == null) {
                throw ContractPreconditionException(
                    "solve",
                    "锁定音 $noteId 没有可保持的原指法（source_event.string_id/fret 为空）；" +
                        "契约 H4 要求无法保持时整体失败，不允许静默解掉锁。",
                )
            }
            forced[noteId] = ForcedPlacement(
                stringNumber = stringId,
                fret = fret,
                leftFinger = source.left_finger?.let { LeftFinger.ofNumber(it) },
            )
        }
        return forced
    }

    /**
     * `resolveLocal` 的锁定值来源：`prev` 的（rank 1）assignment。
     *
     * 局部重算的锁来自「用户已接受的结果」，不是谱面里既有的指法——导入谱可能没有
     * 任何指法，但用户在界面上改过、锁过的音一定有值。
     */
    private fun forcedPlacementsFromPrevious(
        lockedNoteIds: Set<String>,
        previousByNote: Map<String, FingeringAssignment>,
    ): Map<String, ForcedPlacement> {
        if (lockedNoteIds.isEmpty()) return emptyMap()
        val forced = LinkedHashMap<String, ForcedPlacement>()
        for (noteId in lockedNoteIds) {
            val previous = previousByNote[noteId]
                ?: throw ContractPreconditionException(
                    "resolveLocal",
                    "锁定音 $noteId 在 prev 里没有 assignment，无法保持",
                )
            forced[noteId] = ForcedPlacement(
                stringNumber = previous.string_id,
                fret = previous.fret,
                leftFinger = previous.left_finger?.let { LeftFinger.ofNumber(it) },
            )
        }
        return forced
    }

    // ── prev → 边界手型 ───────────────────────────────────────────────────

    private fun buildBoundary(
        problem: FingeringProblem,
        segment: IntRange,
        previousByLinear: Map<Int, FingeringAssignment>,
    ): SearchBoundary {
        val startShape = if (segment.first > 0) {
            shapeOf(problem, segment.first - 1, previousByLinear)
        } else {
            null
        }
        val endShape = if (segment.last + 1 < problem.stepCount) {
            shapeOf(problem, segment.last + 1, previousByLinear)
        } else {
            null
        }
        val startHeldTies = ArrayList<HeldTie>()
        for (tie in problem.ties) {
            if (tie.fromChordIndex >= segment.first) continue
            val chord = problem.chords[segment.first]
            if (tie.endMs <= chord.onsetMs) continue
            val source = problem.chords[tie.fromChordIndex].notes[tie.fromNoteIndex]
            val previous = previousByLinear[source.linearIndex] ?: continue
            startHeldTies += HeldTie(
                noteId = source.noteId,
                stringNumber = previous.string_id,
                fret = previous.fret,
                leftFinger = previous.left_finger?.let { LeftFinger.ofNumber(it) },
                endMs = tie.endMs,
            )
        }
        val startPendingSlurs = ArrayList<PendingSlur>()
        for (slur in problem.slurs) {
            if (slur.fromChordIndex >= segment.first || slur.toChordIndex < segment.first) continue
            val source = problem.chords[slur.fromChordIndex].notes[slur.fromNoteIndex]
            val previous = previousByLinear[source.linearIndex] ?: continue
            startPendingSlurs += PendingSlur(
                toChordIndex = slur.toChordIndex,
                toNoteIndex = slur.toNoteIndex,
                sourceString = previous.string_id,
                sourcePosition = previous.position,
                kind = slur.kind,
            )
        }
        return SearchBoundary(
            startShape = startShape,
            startHeldTies = startHeldTies,
            startPendingSlurs = startPendingSlurs,
            endShape = endShape,
        )
    }

    private fun shapeOf(
        problem: FingeringProblem,
        stepIndex: Int,
        previousByLinear: Map<Int, FingeringAssignment>,
    ): HandShape {
        val chord = problem.chords[stepIndex]
        val placements = ArrayList<FingerPlacement>(chord.notes.size)
        for ((noteIndex, note) in chord.notes.withIndex()) {
            val assignment = previousByLinear[note.linearIndex]
                ?: throw ContractPreconditionException(
                    "resolveLocal",
                    "prev 里缺少 ${note.noteId}（linear ${note.linearIndex}）的 assignment，" +
                        "无法重建固定手型",
                )
            val candidate = enumerator.candidateAt(assignment.string_id, assignment.fret)
                ?: throw ContractPreconditionException(
                    "resolveLocal",
                    "prev 的 ${note.noteId} 指法（${assignment.string_id} 弦 " +
                        "${assignment.fret} 品）超出可枚举范围",
                )
            placements += FingerPlacement(
                noteIndex = noteIndex,
                candidate = candidate,
                finger = assignment.left_finger?.let { LeftFinger.ofNumber(it) },
            )
        }
        val shape = try {
            HandShape(placements)
        } catch (error: IllegalArgumentException) {
            throw ContractPreconditionException(
                "resolveLocal",
                "prev 的固定手型非法（第 ${stepIndex + 1} 个事件）：${error.message}",
            )
        }
        val expectedPosition = previousByLinear[chord.notes.first().linearIndex]?.position
        if (expectedPosition != null && shape.position != expectedPosition) {
            throw ContractPreconditionException(
                "resolveLocal",
                "prev 的固定手型把位 ${shape.position} 与 assignment.position " +
                    "$expectedPosition 不一致（第 ${stepIndex + 1} 个事件）",
            )
        }
        return shape
    }

    private val enumerator = FretCandidateEnumerator()

    // ── 结果投影 ──────────────────────────────────────────────────────────

    private fun toContractResult(
        search: FingeringSearchResult,
        timeline: LinearTimeline,
        lockedNoteIds: Set<String>,
        rules: SoftCostRules,
    ): FingeringResult {
        val candidates = search.candidates.map { candidate ->
            FingeringSolution(
                candidate_rank = candidate.rank,
                label = candidate.label,
                total_cost = candidate.totalCost,
                move_count = candidate.moveCount,
                max_span = candidate.maxSpan,
                barre_count = candidate.barreCount,
                hold_break_count = candidate.holdBreakCount,
                assignments = candidate.notes.map { note ->
                    toContractAssignment(
                        note = note,
                        candidateRank = candidate.rank,
                        algoVersion = algoVersion(rules),
                        cumulativeCost = note.cumulativeCost,
                        userModified = false,
                    )
                }.sortedBy { it.linear_index },
            )
        }
        return FingeringResult(
            version = MODEL_VERSION,
            timeline_revision = timeline.score_revision,
            algo_version = algoVersion(rules),
            locked_note_ids = lockedNoteIds.sorted().toSet(),
            candidate_count = candidates.size,
            selected_candidate_rank = if (candidates.isEmpty()) 0 else 1,
            candidates = candidates,
            unsolvable = search.unsolvable.map {
                UnsolvableEvent(
                    linear_index = it.linearIndex,
                    note_id = it.noteId,
                    reason = it.reason,
                )
            },
        )
    }

    private fun toContractAssignment(
        note: FingeredNote,
        candidateRank: Int,
        algoVersion: String,
        cumulativeCost: Double,
        userModified: Boolean,
    ): FingeringAssignment = FingeringAssignment(
        note_id = note.noteId,
        linear_index = note.linearIndex,
        chord_id = note.chordId,
        string_id = note.stringNumber,
        fret = note.fret,
        left_finger = note.leftFinger?.number,
        right_finger = note.rightFinger,
        barre_group_id = note.barreGroupId,
        hand_shape_id = note.handShapeId,
        position = note.position,
        is_hold = note.isHold,
        is_slide = note.isSlide,
        candidate_rank = candidateRank,
        total_cost = cumulativeCost,
        cost_breakdown = note.cost,
        rule_violations = emptyList<RuleViolation>(),
        user_modified = userModified,
        algo_version = algoVersion,
    )

    /**
     * 换把次数：黄金集 §1.1 口径——只统计「含按弦音」的事件，相邻事件把位不同即 +1。
     * 按事件（`stepOfLinear`）分组，不能用 `hand_shape_id`：同一个物理手型会在不同
     * 时间重复出现，按签名分组会把它们并成一个。
     */
    private fun moveCount(assignments: List<FingeringAssignment>, stepOfLinear: IntArray): Int {
        val frettedByStep = assignments.filter { it.fret > 0 }
            .groupBy { stepOfLinear[it.linear_index] }
        var lastPosition: Int? = null
        var moves = 0
        for (step in frettedByStep.keys.sorted()) {
            val position = frettedByStep.getValue(step).first().position
            if (lastPosition != null && lastPosition != position) moves++
            lastPosition = position
        }
        return moves
    }

    private fun maxSpan(assignments: List<FingeringAssignment>, stepOfLinear: IntArray): Int {
        var max = 0
        val frettedByStep = assignments.filter { it.fret > 0 }
            .groupBy { stepOfLinear[it.linear_index] }
        for (group in frettedByStep.values) {
            val span = group.maxOf { it.fret } - group.minOf { it.fret }
            if (span > max) max = span
        }
        return max
    }

    private fun costTotal(cost: CostBreakdown): Double =
        cost.move + cost.stretch + cost.hold + cost.melody + cost.righthand + cost.barre + cost.position

    // ── 权重与版本 ────────────────────────────────────────────────────────

    private fun rulesFor(kb: KbHandle, weightsVersion: String?): SoftCostRules {
        val table = kb.weights(weightsVersion ?: "")
        val mapped = try {
            FingeringCostWeights(
                shift = table.weights.move,
                stretch = table.weights.stretch,
                openString = table.weights.position,
                voiceLeading = table.weights.melody,
                commonPattern = table.weights.barre,
                retention = table.weights.hold,
                righthand = table.weights.righthand,
            )
        } catch (_: IllegalArgumentException) {
            null
        }
        return if (mapped == null) {
            rules.asFallback(
                "知识库权重表 ${table.version} 不合法（七项和必须为 1.0），回退内置默认",
            )
        } else {
            rules.copy(weights = mapped)
        }
    }

    private fun algoVersion(rules: SoftCostRules): String =
        "$ENGINE_VERSION+$WEIGHTS_VERSION_PREFIX${rules.version}"

    private fun validateTimeline(timeline: LinearTimeline, contract: String) {
        for (index in timeline.events.indices) {
            val event = timeline.events[index]
            if (event.linear_index != index) {
                throw ContractPreconditionException(
                    contract,
                    "timeline.events[$index].linear_index=${event.linear_index}，必须与下标一致",
                )
            }
            if (index > 0 && event.onset_tick < timeline.events[index - 1].onset_tick) {
                throw ContractPreconditionException(
                    contract,
                    "timeline.events 必须按 onset_tick 非降序；第 $index 个事件 " +
                        "${event.onset_tick} 早于前一个 ${timeline.events[index - 1].onset_tick}",
                )
            }
        }
    }

    companion object {
        /** `resolveLocal` 的窗口半径：dirty 所在谱面小节 ± 2 小节。 */
        const val LOCAL_MEASURE_MARGIN: Int = 2

        /** 引擎版本，拼进契约 `algo_version`。 */
        const val ENGINE_VERSION: String = BeamFingeringSolver.ALGO_VERSION

        private const val WEIGHTS_VERSION_PREFIX = "rules/"
    }
}
