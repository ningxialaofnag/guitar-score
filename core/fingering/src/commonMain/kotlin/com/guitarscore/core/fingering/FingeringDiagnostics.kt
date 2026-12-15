package com.guitarscore.core.fingering

import com.guitarscore.contract.CostBreakdown

/**
 * 路线 §9.3 的**诊断输出**（F-06）——引擎侧的吸收层。
 *
 * ## 为什么不进冻结契约
 *
 * 契约 `FingeringResult` 已经冻结（`contracts/idl` + `schemas/fingering-result.schema.json`），
 * 路线 §9.3 要求「必须输出诊断：乐句数、无解簇、硬约束违反、束宽耗尽乐句、声部重建、
 * 代价占比、耗时」。本批按 `docs/handoff/route-diff.md` F-06 的建议：**先加引擎侧/工具侧
 * 可选诊断，不扩契约字段**；需要跨端可见时再走契约 PATCH 流程。
 *
 * 诊断是**只读观察**，不参与搜索、排序或代价计算；换任何字段都不改变指法结果。
 * 因此诊断的实现变化不需要升 `ALGO_VERSION`。
 *
 * ## 各项口径
 *
 * | 路线 §9.3 的项 | 本类的字段 |
 * |---|---|
 * | 乐句数 | [phrases]（每条含切分理由、趋势、占用的束宽截断步数） |
 * | 无解簇 | [unsolvableClusters]（按事件聚合原因与音） |
 * | 硬约束违反 | 引擎在转移时全部剪掉（违反 = 0 由构造保证）；**实际复检数由工具侧**（`score-lint`）用 `HardConstraintVerifier` / `SlurSemanticsVerifier` 给出 |
 * | 束宽耗尽乐句 | [beamTruncatedPhrases] / [beamTruncatedSteps] |
 * | 声部重建 | [voiceRoles]（F-06 要求可输出；当前 [FingeringProblem] 不带声部角色，如实全记 unknown） |
 * | 代价占比 | [costTotals]（主候选逐事件代价求和，七项占比由使用方算） |
 * | 耗时 | [elapsedMs]（= [FingeringSearchResult.elapsedMs]） |
 *
 * @property rangeFirstStep 本次求解的事件下标范围（整段求解为 0）。
 * @property rangeLastStep 本次求解的最后事件下标（整段求解为 `stepCount - 1`）。
 * @property steps 本次求解的事件数。
 * @property notes 本次求解范围内的发声音数。
 * @property phrases 范围内的乐句诊断（按事件下标升序）。
 * @property unsolvableClusters 无解簇；按事件聚合，无解为空。
 * @property beamWidth 最终一次尝试使用的束宽（F-09 默认 64；启用 F-04 自动加宽后可能是
 *   加宽后的值，初始值见 [beamWidthInitial]）。
 * @property beamTruncatedSteps 最终一次尝试中曾经把某个目标的束截断到 `beamWidth` 的事件
 *   下标（升序、去重）。加宽重跑成功不再截断时这里会是空表，加宽历史见 [beamWidthsTried]。
 * @property beamTruncatedPhrases 至少有一个截断步的乐句数。
 * @property shapesEnumerated 预处理阶段手型枚举的总数（含被 `maxShapesPerEvent` 截掉的）。
 * @property shapesCappedEvents 手型数超过 `maxShapesPerEvent` 而被截断的事件数。
 * @property voiceRoles 声部角色覆盖计数；当前恒为全 `unknown`。
 * @property costTotals 主候选的代价七项合计；无解时为 null。
 * @property elapsedMs 求解耗时（毫秒），与结果上的同一字段一致。
 * @property melodySource 路线 §4.2 阶段 B 的旋律声部判定方式；没有旋律线（旧数据/
 *   测试手工构造）时为 null。
 * @property melodyUncertain 旋律线是否退化为「每事件最高音」并标不确定。
 * @property melodyEvents 本次求解范围内的旋律事件数（每事件一个旋律音）。
 * @property melodyRelaxedSteps 主候选实际用了**非首选档**旋律落位的事件（路线 §4.3 4b）。
 * @property melodyDeviationTotal 主候选旋律落位的 4b 破坏分合计。
 * @property beamWidthInitial 本次求解最初的束宽（[BeamSearchSettings.beamWidth]）；
 *   没有加宽时等于 [beamWidth]。
 * @property beamWidthsTried 实际尝试过的束宽（严格递增）；第一个是 [beamWidthInitial]，
 *   最后一个是 [beamWidth]。大于 1 项即发生过 F-04 自动加倍重跑。
 */
data class FingeringDiagnostics(
    val rangeFirstStep: Int,
    val rangeLastStep: Int,
    val steps: Int,
    val notes: Int,
    val phrases: List<PhraseDiagnostic>,
    val unsolvableClusters: List<UnsolvableCluster>,
    val beamWidth: Int,
    val beamTruncatedSteps: List<Int>,
    val beamTruncatedPhrases: Int,
    val shapesEnumerated: Int,
    val shapesCappedEvents: Int,
    val voiceRoles: VoiceRoleCounts,
    val costTotals: CostTotals?,
    val elapsedMs: Long,
    val melodySource: MelodySource? = null,
    val melodyUncertain: Boolean = false,
    val melodyEvents: Int = 0,
    val melodyRelaxedSteps: List<Int> = emptyList(),
    val melodyDeviationTotal: Double = 0.0,
    val beamWidthInitial: Int = beamWidth,
    val beamWidthsTried: List<Int> = listOf(beamWidth),
) {

    init {
        require(rangeFirstStep >= 0) { "范围起点不能为负：$rangeFirstStep" }
        require(rangeLastStep >= rangeFirstStep) {
            "范围终点 $rangeLastStep 不能小于起点 $rangeFirstStep"
        }
        require(steps >= 0) { "steps 不能为负：$steps" }
        require(notes >= 0) { "notes 不能为负：$notes" }
        require(beamWidth > 0) { "束宽必须 > 0：$beamWidth" }
        require(beamTruncatedSteps == beamTruncatedSteps.sorted()) {
            "截断步必须按升序：$beamTruncatedSteps"
        }
        require(beamTruncatedSteps.distinct().size == beamTruncatedSteps.size) {
            "截断步不能重复：$beamTruncatedSteps"
        }
        require(beamTruncatedSteps.all { it in rangeFirstStep..rangeLastStep }) {
            "截断步超出求解范围：$beamTruncatedSteps"
        }
        require(beamTruncatedPhrases in 0..phrases.size) {
            "截断乐句数 $beamTruncatedPhrases 超出乐句数 ${phrases.size}"
        }
        require(shapesEnumerated >= 0) { "shapesEnumerated 不能为负：$shapesEnumerated" }
        require(shapesCappedEvents >= 0) { "shapesCappedEvents 不能为负：$shapesCappedEvents" }
        require(elapsedMs >= 0) { "elapsedMs 不能为负：$elapsedMs" }
        require(melodyEvents >= 0) { "旋律事件数不能为负：$melodyEvents" }
        require(melodyRelaxedSteps == melodyRelaxedSteps.sorted()) {
            "旋律放宽事件必须按升序：$melodyRelaxedSteps"
        }
        require(melodyRelaxedSteps.distinct().size == melodyRelaxedSteps.size) {
            "旋律放宽事件不能重复：$melodyRelaxedSteps"
        }
        require(melodyRelaxedSteps.all { it in rangeFirstStep..rangeLastStep }) {
            "旋律放宽事件超出求解范围：$melodyRelaxedSteps"
        }
        require(melodyDeviationTotal.isFinite() && melodyDeviationTotal >= 0.0) {
            "旋律破坏分合计必须是非负有限数：$melodyDeviationTotal"
        }
        require(beamWidthInitial > 0) { "初始束宽必须 > 0：$beamWidthInitial" }
        require(beamWidthsTried.isNotEmpty()) { "尝试过的束宽不能为空" }
        require(beamWidthsTried.all { it > 0 }) { "尝试过的束宽必须 > 0：$beamWidthsTried" }
        require(beamWidthsTried.first() == beamWidthInitial) {
            "第一个尝试束宽 ${beamWidthsTried.first()} 必须等于初始束宽 $beamWidthInitial"
        }
        require(beamWidthsTried.last() == beamWidth) {
            "最后一个尝试束宽 ${beamWidthsTried.last()} 必须等于最终束宽 $beamWidth"
        }
        require(beamWidthsTried.zipWithNext().all { (a, b) -> b > a }) {
            "尝试过的束宽必须严格递增：$beamWidthsTried"
        }
    }

    /** 乐句数（路线 §9.3 的第一项）。 */
    val phraseCount: Int get() = phrases.size

    /** 是否出现束宽截断（= 束宽耗尽乐句）。 */
    val beamExhausted: Boolean get() = beamTruncatedSteps.isNotEmpty()

    /** 是否发生过 F-04 自动加倍重跑。 */
    val beamWidened: Boolean get() = beamWidthsTried.size > 1

    /** 自动加倍重跑的次数（0 = 只跑了初始束宽）。 */
    val beamWideningAttempts: Int get() = beamWidthsTried.size - 1
}

/**
 * 一条乐句的诊断。
 *
 * @property index 乐句序号（全问题的序号，`FingeringPhrase.index`）。
 * @property firstStep 本次求解范围内该句的首事件。
 * @property lastStep 本次求解范围内该句的末事件。
 * @property startMeasure 首事件的谱面小节。
 * @property endMeasure 末事件的谱面小节。
 * @property stepCount 事件数。
 * @property noteCount 音数。
 * @property boundaryAfter 该句结束的切分理由（末句为 `END`）。
 * @property trendKind 路线 §4.4 的趋势方向/形态。
 * @property trendStrength 趋势原始强度 0..1（`PhraseTrendPlanner` 的输出，未乘缩放）。
 * @property trendEffectiveStrength 实际进入代价的强度（已乘 `trendCostScale`；环绕型固定不缩放）。
 * @property truncatedSteps 该句内发生束宽截断的事件数。
 */
data class PhraseDiagnostic(
    val index: Int,
    val firstStep: Int,
    val lastStep: Int,
    val startMeasure: Int,
    val endMeasure: Int,
    val stepCount: Int,
    val noteCount: Int,
    val boundaryAfter: PhraseBoundaryReason,
    val trendKind: PhraseTrendKind,
    val trendStrength: Double,
    val trendEffectiveStrength: Double,
    val truncatedSteps: Int,
) {

    init {
        require(index >= 0) { "乐句序号不能为负：$index" }
        require(firstStep >= 0) { "首事件下标不能为负：$firstStep" }
        require(lastStep >= firstStep) { "末事件 $lastStep 不能小于首事件 $firstStep" }
        require(startMeasure >= 0) { "起始小节不能为负：$startMeasure" }
        require(endMeasure >= startMeasure) {
            "结束小节 $endMeasure 不能小于起始小节 $startMeasure"
        }
        require(stepCount == lastStep - firstStep + 1) {
            "stepCount 必须等于事件区间长度：$stepCount vs ${lastStep - firstStep + 1}"
        }
        require(noteCount >= 0) { "noteCount 不能为负：$noteCount" }
        require(trendStrength.isFinite() && trendStrength in 0.0..1.0) {
            "趋势强度必须在 0..1：$trendStrength"
        }
        require(trendEffectiveStrength.isFinite() && trendEffectiveStrength in 0.0..1.0) {
            "有效趋势强度必须在 0..1：$trendEffectiveStrength"
        }
        require(truncatedSteps in 0..stepCount) {
            "截断步数 $truncatedSteps 超出乐句事件数 $stepCount"
        }
    }
}

/**
 * 一个无解簇：某个事件上的音全部不可解（`NO_COMBINATION` 或 `NO_FEASIBLE_TRANSITION`）。
 *
 * 「簇」按**事件**聚合：同一个 onset 的多个音共享同一个原因，合成一条；不把它们拆成
 * 逐音的无解条目，便于工具和后续界面按「哪一小节/哪个和弦」呈现。
 *
 * @property step 事件下标。
 * @property measureIndex 谱面小节。
 * @property reason 稳定原因码（与 [UnsolvableNote.reason] 相同）。
 * @property noteCount 该事件的无解音数。
 * @property noteIds 该事件的 `note_id`（按事件内顺序）。
 */
data class UnsolvableCluster(
    val step: Int,
    val measureIndex: Int,
    val reason: String,
    val noteCount: Int,
    val noteIds: List<String>,
) {

    init {
        require(step >= 0) { "事件下标不能为负：$step" }
        require(measureIndex >= 0) { "小节下标不能为负：$measureIndex" }
        require(reason.isNotBlank()) { "无解原因不能为空" }
        require(noteCount == noteIds.size) {
            "noteCount $noteCount 与 noteIds 数量 ${noteIds.size} 不一致"
        }
        require(noteCount > 0) { "无解簇至少要有一个音" }
        require(noteIds.all { it.isNotBlank() }) { "无解簇的 noteId 不能为空" }
    }
}

/**
 * 声部角色覆盖计数（路线 §9.3 的「声部重建」诊断）。
 *
 * 当前 [FingeringProblem] 不携带声部角色、`FingeringSolverImpl` 也不构造
 * [SoftCostEventContext]，所以软代价里的角色恒为 [VoiceRole.UNKNOWN]；这里**如实**
 * 报告覆盖情况（`unknown == 音数`），而不是假装做过声部分离。等 F-02 的旋律线求解
 * 落地后，这张表会开始出现非零的旋律/低音/内声部计数。
 *
 * @property melody 旋律声部音数。
 * @property bass 低音声部音数。
 * @property inner 内声部音数。
 * @property unknown 未知角色音数。
 */
data class VoiceRoleCounts(
    val melody: Int,
    val bass: Int,
    val inner: Int,
    val unknown: Int,
) {

    init {
        require(melody >= 0 && bass >= 0 && inner >= 0 && unknown >= 0) {
            "声部计数不能为负：旋律 $melody 低音 $bass 内声部 $inner 未知 $unknown"
        }
    }

    /** 总音数。 */
    val total: Int get() = melody + bass + inner + unknown
}

/**
 * 主候选的代价七项合计（路线 §9.3 的「代价占比」）。
 *
 * 与契约 `CostBreakdown` 的字段一一对应；`total` 是七项之和。占比 = 单项 / total
 * （total = 0 时所有占比记 0，避免除零）。
 *
 * @property move 换把（含趋势加价）。
 * @property stretch 伸展。
 * @property hold 保留音/延音。
 * @property melody 声部连续性。
 * @property righthand 右手（束搜索里恒 0，右手是后置 pass）。
 * @property barre 横按/常用模式。
 * @property position 把位/空弦。
 */
data class CostTotals(
    val move: Double,
    val stretch: Double,
    val hold: Double,
    val melody: Double,
    val righthand: Double,
    val barre: Double,
    val position: Double,
) {

    init {
        val values = listOf(move, stretch, hold, melody, righthand, barre, position)
        require(values.all { it.isFinite() && it >= 0.0 }) {
            "代价合计必须是非负有限数：$values"
        }
    }

    /** 七项之和。 */
    val total: Double get() = move + stretch + hold + melody + righthand + barre + position

    /** 某项占总代价的比例；总代价为 0 时返回 0。 */
    fun share(value: Double): Double = if (total > 0.0) value / total else 0.0

    companion object {
        /** 空合计（无解时也可安全使用）。 */
        val ZERO: CostTotals = CostTotals(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)

        /** 把逐事件代价求和；顺序固定，与 [FingeringCandidate.totalCost] 同口径。 */
        fun of(steps: List<CostBreakdown>): CostTotals {
            var move = 0.0
            var stretch = 0.0
            var hold = 0.0
            var melody = 0.0
            var righthand = 0.0
            var barre = 0.0
            var position = 0.0
            for (cost in steps) {
                move += cost.move
                stretch += cost.stretch
                hold += cost.hold
                melody += cost.melody
                righthand += cost.righthand
                barre += cost.barre
                position += cost.position
            }
            return CostTotals(move, stretch, hold, melody, righthand, barre, position)
        }
    }
}
