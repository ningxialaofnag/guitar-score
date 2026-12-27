package com.guitarscore.core.fingering

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.CancellationToken
import com.guitarscore.contract.ContractCancelledException
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.CostDetail
import com.guitarscore.contract.SlurKind
import kotlin.math.max
import kotlin.time.TimeSource

/**
 * 束搜索（T-0203）的参数。
 *
 * ## 束宽 64 是冻结项 F-09
 *
 * 默认 [beamWidth] = 64，可配置；**不要为了过性能测试调小它**——400 ms 的单页预算就是
 * 按 64 算的。本实现里「同签名只保留最低代价」的状态归并（Viterbi 式）使每步的实际
 * 节点数通常远小于 64（同一时刻的合法手型很少超过 48），所以束宽只在真正爆量的合成输入
 * 上才成为约束。
 *
 * @property beamWidth 初始束宽，F-09 默认 64，必须 > 0。
 * @property maxCandidates 输出候选数 1..3（契约 `candidate_count` 上限）。
 * @property maxShapesPerEvent 单事件手型上限（契约 `SolveOptions.max_shapes_per_event` 默认 48）。
 *   枚举出的手型按「代价 → 手指自然度 → 把位 → 签名」排序后截断。
 * @property timeBudgetMs 硬预算；超时抛 [BudgetExceededException]，不返回半成品。
 * @property useAdaptiveBeamWidth 路线 §6.5 / F-04 的自动加宽研究开关，**默认关闭**：
 *   打开后，若某次尝试的诊断报告束宽截断，就用加倍后的束宽从头重跑，直到不再截断或
 *   达到 [maxAdaptiveBeamWidth]。默认关闭是为了不改变 F-09 的初始 64 与 400 ms 单页
 *   预算；加宽只应在调用方愿意承担更高耗时时启用。判定只看诊断（结构性条件），
 *   不等耗时，因此同输入同种子仍得到同输出（预算耗尽仍是契约错误）。
 * @property maxAdaptiveBeamWidth 自动加宽的上限；只有当 `beamWidth < maxAdaptiveBeamWidth`
 *   时才继续加倍。默认 256（64 → 128 → 256）。
 * @property collectCostDetails 回溯候选时是否重建每个事件的六项代价明细与可读解释。
 *   求解器内部排序始终使用搜索时的真实加权代价；默认 true 保持契约/诊断输出不变。
 *   只读展示调用方可设 false：仍算出同样的候选、弦品、左右手与合计代价，但不再为
 *   每个音生成 `CostBreakdown.details[]` 的解释字符串（应用界面不读取这些明细）。
 */
data class BeamSearchSettings(
    val beamWidth: Int = 64,
    val maxCandidates: Int = 3,
    val maxShapesPerEvent: Int = 48,
    val timeBudgetMs: Int = 400,
    val useAdaptiveBeamWidth: Boolean = false,
    val maxAdaptiveBeamWidth: Int = DEFAULT_MAX_ADAPTIVE_BEAM_WIDTH,
    val collectCostDetails: Boolean = true,
) {

    init {
        require(beamWidth > 0) { "束宽必须 > 0，实际 $beamWidth" }
        require(maxCandidates in 1..MAX_CANDIDATES) {
            "候选数必须在 1..$MAX_CANDIDATES，实际 $maxCandidates"
        }
        require(maxShapesPerEvent > 0) { "单事件手型上限必须 > 0，实际 $maxShapesPerEvent" }
        require(timeBudgetMs > 0) { "时间预算必须 > 0，实际 $timeBudgetMs" }
        require(maxAdaptiveBeamWidth > 0) { "自适应束宽上限必须 > 0，实际 $maxAdaptiveBeamWidth" }
    }

    companion object {
        /** 契约 `candidate_count` 的上限（schema maxItems = 3）。 */
        const val MAX_CANDIDATES: Int = 3

        /** 自适应束宽的默认上限：初始 64 时最多加到 256（两次加倍）。 */
        const val DEFAULT_MAX_ADAPTIVE_BEAM_WIDTH: Int = 256
    }
}

/**
 * 一条候选里一个音的指法（引擎侧，尚未投影成契约 DTO）。
 *
 * `leftFinger` 用 [LeftFinger] 而不是 Int，避免把「空弦 = null」的语义压成
 * 一个魔法数字；投影到契约时再用 [LeftFinger.number]。
 *
 * @property noteId 契约 `note_id`。
 * @property linearIndex 契约 `linear_index`。
 * @property stepIndex 该音所在的事件（束搜索的第几步）。
 * @property stringNumber 弦号 1..6。
 * @property fret 品位 0..19。
 * @property leftFinger 左手手指；空弦为 null。
 * @property rightFinger 右手手指。**束搜索不产出右手**（T-0204 定的依赖方向：
 *   右手是左手的后置 pass），引擎这里恒为 null；真正的手指由
 *   `com.guitarscore.core.righthand.RightHandPass` 在投影前填进契约 DTO。
 * @property barreGroupId 横按组 id（[Barre.signature]）；本音不在横按里为 null。
 * @property handShapeId 手型 id（[HandShape.signature]）；同一事件内的音共享。
 * @property position 契约把位（食指所在品，0 = 开放把位）。
 * @property isHold 是否延音起点（契约 `is_hold`）。
 * @property isSlide 是否滑音端点（契约 `is_slide`）。
 * @property chordId 契约 `chord_id`。
 * @property cost 该事件（不是单个音）的七项代价增量，含可解释明细。
 * @property cumulativeCost 到该事件为止的累计代价；同一事件的音相同。
 */
data class FingeredNote(
    val noteId: String,
    val linearIndex: Int,
    val stepIndex: Int,
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: LeftFinger?,
    val rightFinger: String?,
    val barreGroupId: String?,
    val handShapeId: String,
    val position: Int,
    val isHold: Boolean,
    val isSlide: Boolean,
    val chordId: String?,
    val cost: CostBreakdown,
    val cumulativeCost: Double,
) {

    init {
        require(noteId.isNotBlank()) { "note_id 不能为空" }
        require(linearIndex >= 0) { "linear_index 不能为负：$linearIndex" }
        require(stepIndex >= 0) { "stepIndex 不能为负：$stepIndex" }
        require(stringNumber in 1..6) { "弦号必须在 1..6：$stringNumber" }
        require(fret in 0..19) { "品位必须在 0..19：$fret" }
        require((fret == 0) == (leftFinger == null)) {
            "空弦必须没有左手手指、按弦必须有：$fret 品，finger=$leftFinger"
        }
        require(position in 0..19) { "把位必须在 0..19：$position" }
        require(rightFinger == null || rightFinger in RIGHT_FINGERS) {
            "右手手指必须是 p/i/m/a 或 null：$rightFinger"
        }
        val costTotal = cost.move + cost.stretch + cost.hold + cost.melody +
            cost.righthand + cost.barre + cost.position
        require(costTotal.isFinite() && costTotal >= 0.0) { "事件代价必须是非负有限数：$costTotal" }
        require(cumulativeCost.isFinite() && cumulativeCost >= 0.0) {
            "累计代价必须是非负有限数：$cumulativeCost"
        }
    }

    companion object {
        /** 契约 `right_finger` 的枚举值。 */
        val RIGHT_FINGERS: Set<String> = setOf("p", "i", "m", "a")
    }
}

/**
 * 一条候选：整页（或局部重算时的一个窗口）的一条完整指法。
 *
 * @property rank 1 起，与契约 `candidate_rank` 一致。
 * @property label 候选的优化目标（最省力 / 最少换把 / 最经典把位）。
 * @property totalCost 本条候选的加权总代价（`cost_breakdown` 七项之和）。
 * @property moveCount 换把次数，按黄金集 §1.1 的口径从 assignment 重算：
 *   只统计「含按弦音」的事件，相邻事件把位不同即 +1。
 * @property maxSpan 最大伸展（只统计本事件的按弦音），全曲取最大。
 * @property barreCount 实际用到的不同横按组数。
 * @property holdBreakCount 保留音破坏数；硬约束满足时应为 0（本实现恒 0）。
 * @property notes 逐音 assignment；顺序与事件、事件内的 `linear_index` 一致。
 * @property stepCosts 每个事件的代价增量（与 `notes` 的 `cost` 是同一对象）。
 */
data class FingeringCandidate(
    val rank: Int,
    val label: CandidateLabel,
    val totalCost: Double,
    val moveCount: Int,
    val maxSpan: Int,
    val barreCount: Int,
    val holdBreakCount: Int,
    val notes: List<FingeredNote>,
    val stepCosts: List<CostBreakdown>,
) {

    init {
        require(rank in 1..BeamSearchSettings.MAX_CANDIDATES) { "rank 必须在 1..3：$rank" }
        require(totalCost.isFinite() && totalCost >= 0.0) { "总代价必须是非负有限数：$totalCost" }
        require(moveCount >= 0) { "moveCount 不能为负：$moveCount" }
        require(maxSpan >= 0) { "maxSpan 不能为负：$maxSpan" }
        require(barreCount >= 0) { "barreCount 不能为负：$barreCount" }
        require(holdBreakCount >= 0) { "holdBreakCount 不能为负：$holdBreakCount" }
        require(notes.isNotEmpty()) { "候选至少要有一个音" }
    }

    /** 逐音 (string, fret, finger) 向量；用于判断两条候选是不是同一个解。 */
    fun assignmentSignature(): String = buildString {
        for (note in notes) {
            append(note.noteId)
            append(':')
            append(note.stringNumber)
            append('/')
            append(note.fret)
            append('/')
            append(note.leftFinger?.number ?: 0)
            append(';')
        }
    }
}

/**
 * 一次求解的完整结果（引擎侧）。
 *
 * @property candidates 1..3 条候选，按总代价升序（`rank` 连续递增）；无解时为空。
 *   不足 3 条表示保留的束里已没有更多不同的完整解——不会用重复解凑数
 *   （构造保证见 [BeamFingeringSolver] 的「候选池与排序」）。
 * @property unsolvable 物理无解的音；非空时 [candidates] 为空（契约语义）。
 * @property algorithmVersion 本引擎的算法版本，供契约 `algo_version` 拼接。
 * @property elapsedMs 实测耗时（毫秒）；用于性能报告，不参与任何决策。
 * @property diagnostics 路线 §9.3 的可选诊断（F-06）；不参与搜索/排序/代价，只做观察。
 *   契约 `FingeringResult` 冻结，所以诊断只留在引擎侧，由 `FingeringSolverImpl` 的
 *   `solveWithDiagnostics` 取用；普通 `solve` 投影时丢弃。旧调用方不构造它时为 null。
 */
data class FingeringSearchResult(
    val candidates: List<FingeringCandidate>,
    val unsolvable: List<UnsolvableNote>,
    val algorithmVersion: String,
    val elapsedMs: Long,
    val diagnostics: FingeringDiagnostics? = null,
    /**
     * 仅 `tolerateUnreachable=true` 的装配层兜底搜索会填：为让其余音继续求解而略过的音。
     * 普通 `solve` 永远为空；它不是契约 `unsolvable`（后者仍要求候选全空）。
     */
    val skipped: List<UnsolvableNote> = emptyList(),
) {

    init {
        require(candidates.size <= BeamSearchSettings.MAX_CANDIDATES) {
            "候选数不能超过 ${BeamSearchSettings.MAX_CANDIDATES}：${candidates.size}"
        }
        require(candidates.isEmpty() || unsolvable.isEmpty()) {
            "有候选时 unsolvable 必须为空（契约：无解才填 unsolvable）"
        }
        require(algorithmVersion.isNotBlank()) { "算法版本不能为空" }
    }

    /** 契约 `candidate_count`。 */
    val candidateCount: Int get() = candidates.size

    /** 第一条候选（默认应用）；无解为 null。 */
    val primary: FingeringCandidate? get() = candidates.firstOrNull()
}

/**
 * 局部重算的边界条件：`resolveLocal` 只重算窗口内的连续一段，窗口外的事件保持原值。
 *
 * 为什么要显式传边界：换把可行性、延音保持、连音同弦都跨窗口边界。不把「窗口前一个
 * 手型」和「窗口后一个手型」传进来，重算就会在边界处产生一条物理上来不及的换把，或者
 * 悄悄把延音断掉。
 *
 * @property startShape 窗口前一个事件的手型；窗口从第 0 步开始时为 null。
 * @property startHeldTies 进入窗口时仍要按住的延音（源在窗口之前）。
 * @property startPendingSlurs 源在窗口之前、目标在窗口内或之后的连音。
 * @property endShape 窗口后一个事件的手型；窗口到最后一个事件为止时为 null。
 *   只用于校验「窗口最后一个手型 → 固定手型」的换把/延音可行性，不参与代价。
 */
data class SearchBoundary(
    val startShape: HandShape? = null,
    val startHeldTies: List<HeldTie> = emptyList(),
    val startPendingSlurs: List<PendingSlur> = emptyList(),
    val endShape: HandShape? = null,
)

/**
 * 进入重算窗口时仍在保持的延音（源在窗口之前）。
 *
 * @property noteId 源音 `note_id`。
 * @property stringNumber 弦号。
 * @property fret 品位。
 * @property leftFinger 左手手指；空弦为 null。
 * @property endMs 延音结束时间。
 */
data class HeldTie(
    val noteId: String,
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: LeftFinger?,
    val endMs: Double,
) {

    init {
        require(noteId.isNotBlank()) { "note_id 不能为空" }
        require(stringNumber in 1..6) { "弦号必须在 1..6：$stringNumber" }
        require(fret in 0..19) { "品位必须在 0..19：$fret" }
        require((fret == 0) == (leftFinger == null)) { "空弦必须没有左手手指、按弦必须有" }
        require(endMs.isFinite() && endMs >= 0.0) { "endMs 必须是非负有限数：$endMs" }
    }
}

/**
 * 源在窗口之前、目标在窗口内的连音约束。
 *
 * @property toChordIndex 目标事件下标。
 * @property toNoteIndex 目标音下标。
 * @property sourceString 源音的弦号（目标必须同弦）。
 * @property sourcePosition 源事件的把位（击勾弦要求目标同把位）。
 * @property kind 连音种类。
 */
data class PendingSlur(
    val toChordIndex: Int,
    val toNoteIndex: Int,
    val sourceString: Int,
    val sourcePosition: Int,
    val kind: SlurKind,
) {

    init {
        require(toChordIndex >= 0) { "toChordIndex 不能为负：$toChordIndex" }
        require(toNoteIndex >= 0) { "toNoteIndex 不能为负：$toNoteIndex" }
        require(sourceString in 1..6) { "弦号必须在 1..6：$sourceString" }
        require(sourcePosition in 0..19) { "把位必须在 0..19：$sourcePosition" }
    }
}

/**
 * 束搜索指法求解器（T-0203）。
 *
 * ## 组织方式
 *
 * 0. **乐句（路线 §4.1/F-01）**：先由 [PhraseSegmenter] 把问题切成乐句，束搜索按乐句
 *    推进；跨乐句只传**终止状态**（当前手型 + 各目标累计量），历史仅通过父指针保留给
 *    回溯，不进入下一句的代价。因为每步早已按手型签名做 Viterbi 归并，这等价于此前
 *    的逐事件扫描（数值逐位相同），只是把「乐句」显式化成搜索单位，并给路线 §4.4 的
 *    乐句趋势（F-03）提供语境。乐句边界不切断延音/连音：它们由节点的
 *    `activeTies`/`pendingSlurs` 随终止状态跨句传递。
 * 1. **状态** = (当前事件下标, 当前手型, 累计代价)。手型是 T-0105 的 [HandShape]，
 *    一个事件的手型同时决定该事件所有音的弦/品/手指，因此不会把「同时发声的音」拆成
 *    互相矛盾的独立选择。
 * 2. **转移** = 下一个事件的手型。用 T-0201 的 [HardConstraintFilter.checkTransition]
 *    剪枝（换把时间不够的直接丢），转移代价用 T-0202 的
 *    [SoftCostModel.evaluateTransitionTotal]。
 * 3. **去重** = 同一事件上「同一手型签名只保留一条前缀」（任务卡要求）。保留哪条由
 *    当前目标决定：`least_effort` 保留累计代价最低的（这就是任务卡的原话）；`fewest_moves`
 *    保留换把最少的；`classic_positions` 保留把位罚分最低的。三个目标各自维护自己的束，
 *    互不污染。这一步把搜索从「路径数」降到「状态数」：同一手型的历史不再影响未来，
 *    每个目标保留各自最优前缀是精确的（Viterbi 式），所以束宽 64 在真实谱面上几乎不会
 *    成为瓶颈（黄金集五首实测 64 与 256 的 rank-1 代价完全相同）。
 * 4. **回溯** = 每个节点存父指针；结束后从每条目标的最优叶节点回溯出整条路径。
 *
 * ## 候选池与排序（F-05）
 *
 * 三个**不同的优化目标**各跑一遍同一套束搜索，但候选不再「每个目标只取束首」：
 *
 * | 目标 | 目标内依次比较 |
 * |---|---|
 * | `least_effort` | 最小加权总代价（主目标，契约默认应用） |
 * | `fewest_moves` | 最少换把，换把数相同再比总代价 |
 * | `classic_positions` | 食指锚定偏差 → 把位 ≤ [CLASSIC_FREE_POSITION] → 手指数 → 手指编号和 → 总代价 |
 *
 * `classic_positions` 的三项细化口径（N-20，2026-12-16）：
 * - **食指锚定**：把位按契约是食指所在品；「最低按弦品 − 把位」越小越贴近古典指法
 *   （高音旋律/和弦根音由食指在当前位置按住，而不是留在低把位用 ⓷⓸ 去够）；
 * - **手指数**：同一按法能用横按 ⓵ 盖住最低品一侧时，优先于每弦一指（Bm/F 型）；
 * - **手指编号和**：同一个按法集合取编号更小、连续的一组（⓵⓶⓷ 优先于 ⓵⓷⓸）。
 * 这三项只作用于 `classic_positions` 目标，不进代价模型、不影响 rank 1 的
 * `least_effort`。
 *
 * 先从每个目标的束里取一个逐音 `(弦, 品, 手指)` 向量
 * （[FingeringCandidate.assignmentSignature]）不同的代表；若去重后不足
 * `settings.maxCandidates`，再把所有目标束的叶节点汇成候选池，按总代价升序补不同解，
 * 最多 `settings.maxCandidates` 条。`label` 记录这条路径由哪个目标保留，`rank` 只表示
 * **总代价升序**（不是对错）：rank 1 是推荐解，不是正确性判断。权重模型不变，所以
 * rank 1 仍是 `least_effort` 的最低代价解；补位候选可能来自任何目标，标签也可以重复。
 *
 * 候选不足 3 条是明确的事实而不是 padding：只有保留的束里确实没有更多不同的完整解时
 * 才会少给（候选池按路径去重，再按 assignment 签名去重）。候选数不足的说明由界面
 * 直接显示（「仅 N 条」），不会用同一条解伪造补齐。
 *
 * 三个目标都过同一套硬约束（违反 = 0）。
 *
 * ## 代价快路径
 *
 * 内层循环用 [SoftCostModel.evaluateTransitionTotal]（不生成明细）；只有最终选中的
 * 1–3 条候选才用 `evaluateTransition` 重算明细。两者是同一组公式，数值逐位一致，
 * 不会出现「排序用一套、展示用另一套」。
 *
 * ## 锁定
 *
 * [FingeringProblem.forcedPlacements] 里的音在候选枚举阶段就被钉死（弦/品/手指），
 * 任何候选都必须保持；锁不住（例如锁定的品位在该事件的手型里物理不可行）时该事件
 * 无候选，返回 `unsolvable` 而不是悄悄解掉锁。
 *
 * ## 确定性
 *
 * 所有排序都是全序（代价 → 手指自然度 → 把位 → 签名）；同签名去重保留先到者；
 * 浮点累加顺序固定（事件顺序 + 六项固定顺序）。不读时间做随机源（时间只用于预算检查）。
 *
 * @property costModel T-0202 软代价模型（权重来自规则文件）。
 * @property shapeEnumerator T-0105 手型枚举器。
 * @property candidateEnumerator T-0104 候选枚举器。
 * @property hardConstraints T-0201 硬约束滤镜。
 * @property phraseConfig 路线 §4.1 的乐句切分配置（最少/最多小节、休止与长音的拍数门限）。
 * @property trendCostScale 路线 §4.4 趋势代价的强度缩放（默认 0.25，初标定：0.5/1.0 会使
 *   五首与标注一致度下滑 1.6–3.2 点，见 ADR-032；0 等价于关闭趋势代价，用于 A/B 对照）。
 * @property usePhraseTrend 是否启用趋势代价（false 时趋势恒不生效，乐句仍用于搜索单位）。
 * @property useMelodyFirst 是否启用路线 §4.2–4.3 的**旋律优先**（阶段 B 旋律线 →
 *   阶段 C 以旋律为锚点）：开启时每个事件的旋律落位相对阶段 B 首选档的 4b 破坏分
 *   乘 [melodyDeviationWeight] 后计入契约 `melody`（声部连续性）项——首选档 0 分，
 *   非首选档按「逆趋势 2 分 + 品距 0.25/品 + 换弦 1 分」加价；和声侧的弦品选择仍
 *   完全自由（路线 4a 由构造满足）。关闭时与原束搜索逐位相同（A/B 对照）。
 *   默认开启；权重 0 等价于关闭。
 * @property melodyDeviationWeight 旋律 4b 破坏分进入总代价的初始校准权重（2026-12-16；
 *   权重与两组回归集的对照见 docs/handoff/route-melody.md）。
 * @property useVoiceContext 是否把阶段 B 重建的声部角色与旋律声部连接交给
 *   [SoftCostModel]（旋律空弦音色/连续与声部连续性项开始生效）。关闭时为中性语境
 *   （所有角色 unknown、无连接）。**默认关闭**：2026-12-16 对照显示仅开启声部语境就会让
 *   五首 top-1 72.1%→65.3%、换把 0.50→0.68，需标注复核后再标定（见 ADR-034）。
 * @property useOpenStringContext 路线 §6.4 的空弦乐句语境（T-0203）：把阶段 B 重建的
 *   旋律音下标与乐句归属交给 [SoftCostModel] 的空弦分项（同弦高把位邻音加分 / 相邻
 *   弦邻音减分 / 连续空弦减分）。**不**启用 `useVoiceContext` 的声部角色、长音与声部
 *   连续性语境。默认开启；false 用于 A/B 对照（与 §6.4 之前的搜索逐位相同）。
 */
class BeamFingeringSolver(
    val costModel: SoftCostModel = SoftCostModel(),
    val shapeEnumerator: HandShapeEnumerator = HandShapeEnumerator(),
    val candidateEnumerator: FretCandidateEnumerator = FretCandidateEnumerator(),
    val hardConstraints: HardConstraintFilter = HardConstraintFilter(),
    val phraseConfig: PhraseSegmentationConfig = PhraseSegmentationConfig(),
    val trendCostScale: Double = 0.25,
    val usePhraseTrend: Boolean = true,
    val useMelodyFirst: Boolean = true,
    val melodyDeviationWeight: Double = MelodyLinePlanner.DEFAULT_DEVIATION_WEIGHT,
    val useVoiceContext: Boolean = false,
    val useOpenStringContext: Boolean = true,
) {

    init {
        require(trendCostScale.isFinite() && trendCostScale >= 0.0) {
            "趋势代价缩放必须是非负有限数：$trendCostScale"
        }
        require(melodyDeviationWeight.isFinite() && melodyDeviationWeight >= 0.0) {
            "旋律线破坏分权重必须是非负有限数：$melodyDeviationWeight"
        }
    }

    /**
     * 整段求解（契约 `solve` 的引擎入口）。
     *
     * @param problem 分组后的发声事件。
     * @param settings 束宽/候选数/单事件手型上限/预算。
     * @param contractName 预算/取消异常里的契约名（`solve` 或 `resolveLocal`）。
     * @param cancellation 取消令牌；每个事件边界检查一次。
     * @throws BudgetExceededException 超过 [settings] 的 `timeBudgetMs`。
     * @throws ContractCancelledException 收到取消。
     */
    fun solve(
        problem: FingeringProblem,
        settings: BeamSearchSettings = BeamSearchSettings(),
        contractName: String = "solve",
        cancellation: CancellationToken = CancellationToken.NONE,
        tolerateUnreachable: Boolean = false,
    ): FingeringSearchResult = solveAdaptive(
        problem = problem,
        settings = settings,
        range = 0 until problem.stepCount,
        boundary = null,
        contractName = contractName,
        cancellation = cancellation,
        tolerateUnreachable = tolerateUnreachable,
    )

    /**
     * 只求解 [range] 这一段（`resolveLocal` 用）；窗口外的状态由 [boundary] 固定。
     *
     * 返回的候选只包含窗口内的音；调用方负责把窗口外的 assignment 原样拼回去。
     * 边界不可行（窗口第一个手型换把来不及、窗口最后一个手型断了固定手型的延音）时
     * 该候选被剪掉；全部剪掉返回空候选（调用方回退到旧结果）。
     *
     * @param problem 完整问题（索引与整段求解一致）。
     * @param range 要重算的事件下标区间（两端含）。
     * @param boundary 窗口前后的固定手型与跨窗口的延音/连音。
     */
    fun solveRange(
        problem: FingeringProblem,
        range: IntRange,
        boundary: SearchBoundary? = null,
        settings: BeamSearchSettings = BeamSearchSettings(),
        contractName: String = "resolveLocal",
        cancellation: CancellationToken = CancellationToken.NONE,
    ): FingeringSearchResult = solveAdaptive(
        problem = problem,
        settings = settings,
        range = range,
        boundary = boundary,
        contractName = contractName,
        cancellation = cancellation,
    )

    /**
     * F-04 的可选自动加宽：先按 [BeamSearchSettings.beamWidth] 跑；诊断报告「束宽耗尽」
     * 时把束宽加倍再跑，直到不再耗尽或达到 [BeamSearchSettings.maxAdaptiveBeamWidth]。
     *
     * 判定只看结构性的截断诊断，不看耗时，所以结果不随机器速度变化；每次尝试共享同一个
     * 契约预算（[BeamSearchSettings.timeBudgetMs]），超时仍按契约抛
     * [BudgetExceededException]，不会偷偷放宽预算。默认关闭时只跑一次，候选与代价与
     * F-04 之前相同。
     */
    private fun solveAdaptive(
        problem: FingeringProblem,
        settings: BeamSearchSettings,
        range: IntRange,
        boundary: SearchBoundary?,
        contractName: String,
        cancellation: CancellationToken,
        tolerateUnreachable: Boolean = false,
    ): FingeringSearchResult {
        val deadline = Deadline(contractName, settings.timeBudgetMs, cancellation)
        val widthsTried = ArrayList<Int>()
        var width = settings.beamWidth
        var totalSearchMs = 0L
        while (true) {
            deadline.check()
            widthsTried += width
            val attemptSettings = if (width == settings.beamWidth) {
                settings
            } else {
                settings.copy(beamWidth = width)
            }
            val result = Run(
                problem = problem,
                settings = attemptSettings,
                range = range,
                boundary = boundary,
                contractName = contractName,
                cancellation = cancellation,
                sharedDeadline = deadline,
                tolerateUnreachable = tolerateUnreachable,
            ).execute()
            totalSearchMs += result.elapsedMs
            val diagnostics = result.diagnostics
            val shouldWiden = settings.useAdaptiveBeamWidth &&
                diagnostics != null &&
                diagnostics.beamExhausted &&
                width < settings.maxAdaptiveBeamWidth
            if (shouldWiden) {
                width = nextBeamWidth(width, settings.maxAdaptiveBeamWidth)
                continue
            }
            val patchedDiagnostics = diagnostics?.copy(
                beamWidthInitial = settings.beamWidth,
                beamWidthsTried = widthsTried.toList(),
                elapsedMs = totalSearchMs,
            )
            return result.copy(
                elapsedMs = totalSearchMs,
                diagnostics = patchedDiagnostics,
            )
        }
    }

    /** 下一档束宽：加倍，但不超过上限；调用方保证当前宽度 < 上限。 */
    private fun nextBeamWidth(current: Int, max: Int): Int =
        minOf(current.toLong() * 2L, max.toLong()).toInt()

    private inner class Run(
        private val problem: FingeringProblem,
        private val settings: BeamSearchSettings,
        private val range: IntRange,
        private val boundary: SearchBoundary?,
        contractName: String,
        private val cancellation: CancellationToken,
        sharedDeadline: Deadline? = null,
        private val tolerateUnreachable: Boolean = false,
    ) {

        private val deadline: Deadline =
            sharedDeadline ?: Deadline(contractName, settings.timeBudgetMs, cancellation)

        /** 路线 §4.1 的乐句（覆盖整个问题；[range] 取交集后逐句推进）。 */
        private val phrases: List<FingeringPhrase> =
            PhraseSegmenter(phraseConfig).segment(problem)

        /** 每个事件的乐句趋势语境（路线 §4.4）；关闭趋势或缩放为 0 时为空表。 */
        private val trendByStep: Map<Int, PhraseTrendContext> =
            if (usePhraseTrend && trendCostScale > 0.0) {
                PhraseTrendPlanner.contexts(problem, phrases, trendCostScale)
            } else {
                emptyMap()
            }

        /** 路线 §4.2 阶段 B 的旋律线（独立求解；F-02）。 */
        private val melodyLine: MelodyLine =
            MelodyLinePlanner(candidateEnumerator).plan(problem, phrases)

        /**
         * 路线 §4.2 重建的声部语境（F-02）：角色随事件、旋律声部连接随转移。
         * [useVoiceContext] 关闭时为空表 → 代价模型拿不到任何角色（中性）。
         */
        private val eventContexts: List<SoftCostEventContext> =
            if (useVoiceContext) {
                melodyLine.rolesByStep.map { roles -> SoftCostEventContext(roles = roles) }
            } else {
                emptyList()
            }

        /**
         * 进入 [step] 的转移是否跨乐句边界：`true` 表示 `step - 1` 与 `step` 属同一
         * 乐句（连续空弦只在乐句内累计）。乐句覆盖整个问题，边界起点也有定义。
         */
        private val samePhraseInto: BooleanArray = BooleanArray(problem.stepCount).also { flags ->
            for (phrase in phrases) {
                for (step in phrase.firstStep + 1..phrase.lastStep) flags[step] = true
            }
        }

        // R124：nodeComparator 原来每步、每个目标都重新 compareBy(...) 建比较器与
        // 装箱 lambda，排序时产生大量 Double 对象。比较规则不变，每个 Run 只建一次。
        private val leastEffortOrder = Comparator<Node> { left, right ->
            val byCost = left.cost.compareTo(right.cost)
            if (byCost != 0) byCost else left.deviation.compareTo(right.deviation)
        }
        private val fewestMovesOrder = Comparator<Node> { left, right ->
            val byMoves = left.moveCount.compareTo(right.moveCount)
            if (byMoves != 0) return@Comparator byMoves
            val byCost = left.cost.compareTo(right.cost)
            if (byCost != 0) byCost else left.deviation.compareTo(right.deviation)
        }
        private val classicPositionsOrder = Comparator<Node> { left, right ->
            var result = left.gripMisses.compareTo(right.gripMisses)
            if (result != 0) return@Comparator result
            result = left.anchorPenalty.compareTo(right.anchorPenalty)
            if (result != 0) return@Comparator result
            result = left.positionPenalty.compareTo(right.positionPenalty)
            if (result != 0) return@Comparator result
            result = left.fingerPenalty.compareTo(right.fingerPenalty)
            if (result != 0) return@Comparator result
            result = left.fingerSum.compareTo(right.fingerSum)
            if (result != 0) return@Comparator result
            result = left.cost.compareTo(right.cost)
            if (result != 0) result else left.deviation.compareTo(right.deviation)
        }

        /**
         * 路线 §6.4：进入 [stepIndex] 的转移语境（前一个事件 = `stepIndex - 1`）。
         * 关闭时返回 null，与旧搜索逐位相同。
         */
        private fun openStringRouteInto(stepIndex: Int): OpenStringRouteContext? {
            if (!useOpenStringContext) return null
            val fromStep = stepIndex - 1
            if (fromStep < 0 || fromStep >= problem.stepCount) return null
            return OpenStringRouteContext(
                fromMelodyNoteIndex = melodyLine.melodyNoteIndex(fromStep),
                toMelodyNoteIndex = melodyLine.melodyNoteIndex(stepIndex),
                samePhrase = samePhraseInto.getOrElse(stepIndex) { false },
            )
        }

        /**
         * 进入某事件的声部连接（同一声部的前一事件旋律音 → 本事件旋律音）。
         * 只有 `useVoiceContext` 开启且上一个事件存在时才有；跨乐句保留（声部连续不因
         * 乐句边界断开，与路由 §4.1 只传终止状态的口径一致）。
         */
        private val voiceLinksByTarget: Map<Int, List<VoiceLink>> =
            if (useVoiceContext) {
                val links = HashMap<Int, List<VoiceLink>>(problem.stepCount)
                for (step in 1 until problem.stepCount) {
                    links[step] = listOf(
                        VoiceLink(
                            fromNoteIndex = melodyLine.melodyNoteIndex(step - 1),
                            toNoteIndex = melodyLine.melodyNoteIndex(step),
                        ),
                    )
                }
                links
            } else {
                emptyMap()
            }

        private val steps: List<PreparedStep?> = prepare()

        private val tiesFrom: Map<Int, List<ActiveTieSource>> =
            problem.ties.groupBy { it.fromChordIndex }.mapValues { (_, ties) ->
                ties.map { ActiveTieSource(it.fromNoteIndex, it.endMs) }
            }

        private val slursFrom: Map<Int, List<FingeringSlur>> =
            problem.slurs.groupBy { it.fromChordIndex }

        private val slurTargets: Set<Pair<Int, Int>> =
            problem.slurs.map { it.toChordIndex to it.toNoteIndex }.toSet()

        private val slideEndpoints: Set<Pair<Int, Int>> = problem.slurs
            .filter { it.kind == SlurKind.SLIDE }
            .flatMap { listOf(it.fromChordIndex to it.fromNoteIndex, it.toChordIndex to it.toNoteIndex) }
            .toSet()

        private val holdStarts: Set<Pair<Int, Int>> =
            problem.ties.map { it.fromChordIndex to it.fromNoteIndex }.toSet()

        /**
         * 路线 H-32（反复两遍同一小节指法一致）：同一 `note_id` 在时间轴里出现多次时，
         * 后面每一次的 (弦, 品, 左手手指) 都必须与首次出现一致。
         *
         * 键是「当前事件下标」，值是该事件里需要和更早出现对齐的音。首次出现本身
         * 不受限（它只是给后面的出现立规矩）。同 `note_id` 在同一个和弦里重复已被
         * [FingeringChord] 的校验拒绝，所以首次出现一定在更早的事件里。
         */
        private val repeatNeeds: Map<Int, List<RepeatNeed>> = buildRepeatNeeds()

        private val objectives: List<Objective> =
            Objective.entries.take(settings.maxCandidates)

        /** F-06：发生束宽截断的事件下标（升序去重）；只做诊断，不影响搜索。 */
        private val truncatedSteps: MutableSet<Int> = mutableSetOf()

        /** F-06：预处理阶段手型枚举总数（含被 `maxShapesPerEvent` 截掉的）。 */
        private var shapesEnumeratedTotal: Int = 0

        /** F-06：手型数超过 `maxShapesPerEvent` 而被截断的事件数。 */
        private var shapesCappedEvents: Int = 0

        /** R127：单线程束搜索复用的换把草稿，避免每个候选转移分配 ShiftAssessment。 */
        private val shiftScout = ShiftScout()

        fun execute(): FingeringSearchResult {
            val startMark = TimeSource.Monotonic.markNow()
            val unsolvable = mutableListOf<UnsolvableNote>()
            val skipped = mutableListOf<UnsolvableNote>()
            val unsolvableClusters = mutableListOf<UnsolvableCluster>()
            for (stepIndex in range) {
                deadline.check()
                val step = steps[stepIndex] ?: continue
                if (step.shapes.isEmpty()) {
                    val target = if (tolerateUnreachable) skipped else unsolvable
                    for (note in step.chord.notes) {
                        target += UnsolvableNote(note.linearIndex, note.noteId, NO_COMBINATION)
                    }
                    unsolvableClusters += clusterOf(stepIndex, step.chord, NO_COMBINATION)
                }
            }
            if (unsolvable.isNotEmpty()) {
                val elapsed = startMark.elapsedNow().inWholeMilliseconds
                return FingeringSearchResult(
                    candidates = emptyList(),
                    unsolvable = unsolvable,
                    algorithmVersion = ALGO_VERSION,
                    elapsedMs = elapsed,
                    diagnostics = buildDiagnostics(unsolvableClusters, null, elapsed),
                )
            }

            // 容忍模式：形状为空的音已经记为 skipped，起手要落在下一个还能求解的事件上。
            // 普通求解的 startStep 仍是 range.first，行为逐字节不变。
            var startStep = range.first
            if (tolerateUnreachable) {
                while (startStep <= range.last && steps[startStep]?.shapes.isNullOrEmpty()) startStep++
                if (startStep > range.last) {
                    val elapsed = startMark.elapsedNow().inWholeMilliseconds
                    return FingeringSearchResult(
                        candidates = emptyList(), unsolvable = emptyList(),
                        algorithmVersion = ALGO_VERSION, elapsedMs = elapsed,
                        diagnostics = buildDiagnostics(unsolvableClusters, null, elapsed),
                        skipped = skipped.toList(),
                    )
                }
            }
            var beams: List<List<Node>> = initialBeams(startStep)
            val firstToExpand = if (boundary?.startShape == null) startStep + 1 else range.first
            // F-01：按乐句推进；每句结束时保留的束就是传给下一句的终止状态。
            for (phrase in phrases) {
                val phraseFirst = maxOf(phrase.firstStep, firstToExpand)
                val phraseLast = minOf(phrase.lastStep, range.last)
                if (phraseFirst > phraseLast) continue
                for (stepIndex in phraseFirst..phraseLast) {
                    deadline.check()
                    if (tolerateUnreachable && steps[stepIndex]?.shapes.isNullOrEmpty()) continue
                    // 先放临时变量：容忍分支要保留上一步的 beams，不能在失败时把全空束写回。
                    // R114 曾先 `beams = expand(...)` 再 continue，结果从第一个坏和弦之后
                    // 每一步都拿空束，连环跳过 3739 个音（正确是 74 个）。
                    val expanded = expand(stepIndex, beams)
                    if (expanded.all { it.isEmpty() }) {
                        val chord = problem.chords[stepIndex]
                        unsolvableClusters += clusterOf(stepIndex, chord, NO_FEASIBLE_TRANSITION)
                        if (tolerateUnreachable) {
                            // 当前这一步的全部手型都接不上任何存活束：只跳过这一步，保留
                            // 上一步的束继续向后搜索；不重跑整首曲子的前缀。
                            skipped += chord.notes.map {
                                UnsolvableNote(it.linearIndex, it.noteId, NO_FEASIBLE_TRANSITION)
                            }
                            // 与「删掉这个事件再重解」的语义保持一致：指向它的 pending slur
                            // 不再约束，仍在保持的 tie 也随之消失（不能拿已不存在事件的
                            // endMs 继续卡后面的合法音）。
                            beams = beams.map { beam ->
                                beam.map { node ->
                                    node.copy(
                                        activeTies = node.activeTies.filter { it.endMs <= chord.onsetMs },
                                        pendingSlurs = node.pendingSlurs.filter { it.toChordIndex != stepIndex },
                                    )
                                }
                            }
                            continue
                        }
                        val elapsed = startMark.elapsedNow().inWholeMilliseconds
                        return FingeringSearchResult(
                            candidates = emptyList(),
                            unsolvable = chord.notes.map {
                                UnsolvableNote(it.linearIndex, it.noteId, NO_FEASIBLE_TRANSITION)
                            },
                            algorithmVersion = ALGO_VERSION,
                            elapsedMs = elapsed,
                            diagnostics = buildDiagnostics(unsolvableClusters, null, elapsed),
                        )
                    }
                    beams = expanded
                }
            }

            val endBoundary = boundary?.endShape
            // 容忍模式末尾几步可能也被跳过，候选应保留在最后一个真正解出的事件上。
            val lastStep = if (tolerateUnreachable) {
                beams.asSequence().flatten().maxOfOrNull { it.step } ?: startStep
            } else {
                range.last
            }
            if (endBoundary != null) {
                beams = beams.map { beam ->
                    beam.filter { passesEndBoundary(it, endBoundary, lastStep + 1) }
                }
            }

            // F-05：先保留三个目标各自的代表（标签语义与 N-20 的经典把位诊断不变），
            // 若去重后不足 maxCandidates，再从三个目标束的叶候选池里按总代价升序补不同解。
            // 不把束里的全部叶直接拿来排序，是为了不把经典把位代表挤出前三。
            val candidates = ArrayList<FingeringCandidate>()
            val takenSignatures = HashSet<String>()
            val takenPathKeys = HashSet<String>()
            for (objectiveIndex in objectives.indices) {
                if (candidates.size >= settings.maxCandidates) break
                deadline.check()
                val objective = objectives[objectiveIndex]
                val ordered = beams[objectiveIndex].sortedWith(nodeComparator(objective))
                for (node in ordered) {
                    if (node.step != lastStep) continue
                    if (!takenPathKeys.add(pathFingerprint(node))) continue
                    val candidate = buildCandidate(node, candidates.size + 1, objective.label)
                    if (!takenSignatures.add(candidate.assignmentSignature())) continue
                    candidates += candidate
                    break
                }
            }

            if (candidates.size < settings.maxCandidates) {
                val pool = ArrayList<Pair<Node, CandidateLabel>>()
                for (objectiveIndex in objectives.indices) {
                    val label = objectives[objectiveIndex].label
                    for (node in beams[objectiveIndex]) {
                        if (node.step == lastStep) pool += node to label
                    }
                }
                pool.sortWith(compareBy({ it.first.cost }, { it.second.ordinal }))
                for ((node, label) in pool) {
                    if (candidates.size >= settings.maxCandidates) break
                    deadline.check()
                    if (!takenPathKeys.add(pathFingerprint(node))) continue
                    val candidate = buildCandidate(node, candidates.size + 1, label)
                    if (!takenSignatures.add(candidate.assignmentSignature())) continue
                    candidates += candidate
                }
            }

            // F-05：候选位按总代价升序；rank 只是排序，不是正确性判断。label 仍记录
            // 这条路径在哪个目标束里被保留（经典把位/最少换把/最省力），便于解释。
            val rankedCandidates = candidates
                .sortedWith(compareBy({ it.totalCost }, { it.rank }))
                .mapIndexed { index, candidate -> candidate.copy(rank = index + 1) }

            val elapsed = startMark.elapsedNow().inWholeMilliseconds
            return FingeringSearchResult(
                candidates = rankedCandidates,
                unsolvable = emptyList(),
                algorithmVersion = ALGO_VERSION,
                elapsedMs = elapsed,
                diagnostics = buildDiagnostics(unsolvableClusters, rankedCandidates.firstOrNull(), elapsed),
                skipped = skipped.toList(),
            )
        }

        // ── F-06 诊断 ─────────────────────────────────────────────────────

        private fun clusterOf(stepIndex: Int, chord: FingeringChord, reason: String): UnsolvableCluster =
            UnsolvableCluster(
                step = stepIndex,
                measureIndex = chord.measureIndex,
                reason = reason,
                noteCount = chord.notes.size,
                noteIds = chord.notes.map { it.noteId },
            )

        /**
         * 汇总本次求解的诊断。**不参与任何决策**：读的只是已固定的乐句、跟踪到的截断步数
         * 与主候选的逐事件代价。乐句趋势在这里重算一次（与搜索用的 `trendByStep` 同一
         * 函数），只做展示，不参与排序。
         */
        private fun buildDiagnostics(
            clusters: List<UnsolvableCluster>,
            primary: FingeringCandidate?,
            elapsedMs: Long,
        ): FingeringDiagnostics {
            val scale = if (usePhraseTrend) trendCostScale else 0.0
            val inRange = phrases.filter { it.lastStep >= range.first && it.firstStep <= range.last }
            val phraseDiagnostics = inRange.map { phrase ->
                val first = maxOf(phrase.firstStep, range.first)
                val last = minOf(phrase.lastStep, range.last)
                val trend = PhraseTrendPlanner.trend(problem, phrase)
                val effective = if (trend.kind == PhraseTrendKind.ARC) {
                    trend.strength
                } else {
                    (trend.strength * scale).coerceIn(0.0, 1.0)
                }
                PhraseDiagnostic(
                    index = phrase.index,
                    firstStep = first,
                    lastStep = last,
                    startMeasure = problem.chords[first].measureIndex,
                    endMeasure = problem.chords[last].measureIndex,
                    stepCount = last - first + 1,
                    noteCount = (first..last).sumOf { problem.chords[it].noteCount },
                    boundaryAfter = phrase.boundaryAfter,
                    trendKind = trend.kind,
                    trendStrength = trend.strength,
                    trendEffectiveStrength = effective,
                    truncatedSteps = truncatedSteps.count { it in first..last },
                )
            }
            val truncatedInRange = truncatedSteps
                .filter { it in range.first..range.last }
                .sorted()
            val truncatedPhrases = phraseDiagnostics.count { it.truncatedSteps > 0 }
            val stepCount = range.last - range.first + 1
            val noteCount = (range.first..range.last).sumOf { problem.chords[it].noteCount }
            // 路线 §4.2：声部角色来自阶段 B 的重建（旋律/低音/内声部），不再是全 unknown。
            var melodyCount = 0
            var bassCount = 0
            var innerCount = 0
            var unknownCount = 0
            for (step in range) {
                for (role in melodyLine.rolesByStep[step]) {
                    when (role) {
                        VoiceRole.MELODY -> melodyCount++
                        VoiceRole.BASS -> bassCount++
                        VoiceRole.INNER -> innerCount++
                        VoiceRole.UNKNOWN -> unknownCount++
                    }
                }
            }
            // 主候选实际用了非首选档旋律落位的事件（路线 §4.3 4b）与破坏分合计。
            val relaxedSteps = ArrayList<Int>()
            var melodyDeviationTotal = 0.0
            if (primary != null) {
                val assignedByNote = primary.notes.associateBy { it.noteId }
                for (step in range) {
                    val melodyIndex = melodyLine.melodyNoteIndex(step)
                    val note = problem.chords[step].notes[melodyIndex]
                    val assignment = assignedByNote[note.noteId] ?: continue
                    val deviation = melodyLine.deviationAt(
                        step,
                        assignment.stringNumber,
                        assignment.fret,
                    ) ?: continue
                    melodyDeviationTotal += deviation
                    if (deviation > 0.0) relaxedSteps += step
                }
            }
            return FingeringDiagnostics(
                rangeFirstStep = range.first,
                rangeLastStep = range.last,
                steps = stepCount,
                notes = noteCount,
                phrases = phraseDiagnostics,
                unsolvableClusters = clusters.sortedBy { it.step },
                beamWidth = settings.beamWidth,
                beamTruncatedSteps = truncatedInRange,
                beamTruncatedPhrases = truncatedPhrases,
                shapesEnumerated = shapesEnumeratedTotal,
                shapesCappedEvents = shapesCappedEvents,
                voiceRoles = VoiceRoleCounts(
                    melody = melodyCount,
                    bass = bassCount,
                    inner = innerCount,
                    unknown = unknownCount,
                ),
                costTotals = primary?.stepCosts?.let { CostTotals.of(it) },
                elapsedMs = elapsedMs,
                melodySource = melodyLine.source,
                melodyUncertain = melodyLine.uncertain,
                melodyEvents = stepCount,
                melodyRelaxedSteps = relaxedSteps,
                melodyDeviationTotal = melodyDeviationTotal,
            )
        }

        // ── 预处理：候选与手型 ─────────────────────────────────────────────

        /** 某事件的软代价语境；[useVoiceContext] 关闭或下标越界时为中性语境。 */
        private fun contextAt(stepIndex: Int): SoftCostEventContext =
            eventContexts.getOrNull(stepIndex) ?: SoftCostEventContext.NONE

        /** 进入某事件的旋律声部连接；没有前一个事件或关闭声部语境时为空。 */
        private fun voiceLinksInto(stepIndex: Int): List<VoiceLink> =
            voiceLinksByTarget[stepIndex] ?: emptyList()

        /**
         * 某事件手型的**旋律线代价**（路线 §4.2–4.3）：旋律音落位相对阶段 B 首选档的
         * 4b 破坏分 × [melodyDeviationWeight]，首选档为 0；关闭旋律优先或权重为 0 时恒 0。
         *
         * 阶段 B 的候选集合包含该旋律音的全部可落位（锁定音只有锁那个），所以这里
         * 不会「找不到」；找不到（例如手型缺旋律音）时按 0 处理，不额外剪枝——路线 4c
         * 的「无解」仍由物理不行而非旋律候选缺失决定。
         */
        private fun melodyPenaltyOf(stepIndex: Int, shape: HandShape): Double {
            if (!useMelodyFirst || melodyDeviationWeight <= 0.0) return 0.0
            val melodyIndex = melodyLine.melodyNoteIndex(stepIndex)
            val placement = shape.placementFor(melodyIndex) ?: return 0.0
            val deviation = melodyLine.deviationAt(stepIndex, placement.stringNumber, placement.fret)
                ?: return 0.0
            return deviation * melodyDeviationWeight
        }

        private fun prepare(): List<PreparedStep?> {
            val prepared = ArrayList<PreparedStep?>(problem.stepCount)
            for (stepIndex in 0 until problem.stepCount) prepared += null
            for (stepIndex in range) {
                deadline.check()
                val chord = problem.chords[stepIndex]
                val groups = ArrayList<List<FretCandidate>>(chord.notes.size)
                var impossible = false
                for (note in chord.notes) {
                    val candidates = candidatesFor(note)
                    if (candidates.isEmpty()) {
                        impossible = true
                        break
                    }
                    groups += candidates
                }
                if (impossible) {
                    prepared[stepIndex] = PreparedStep(chord, emptyList())
                    continue
                }
                var shapes = shapeEnumerator.enumerate(groups)
                if (shapes.isNotEmpty()) shapes = shapes.filter { matchesForced(it, chord) }
                val preparedShapes = ArrayList<PreparedShape>(shapes.size)
                for (shape in shapes) {
                    val melodyPenalty = melodyPenaltyOf(stepIndex, shape)
                    preparedShapes += PreparedShape(
                        shape = shape,
                        cost = costModel.evaluateShapeTotal(
                            shape,
                            contextAt(stepIndex),
                        ) + melodyPenalty,
                        deviation = naturalFingerDeviation(shape, chord.notes.size),
                        melodyPenalty = melodyPenalty,
                    )
                }
                preparedShapes.sortWith(
                    compareBy<PreparedShape>(
                        { it.cost },
                        { it.deviation },
                        { it.shape.position },
                        { it.shape.signature },
                    ),
                )
                val capped = if (preparedShapes.size > settings.maxShapesPerEvent) {
                    shapesCappedEvents++
                    preparedShapes.subList(0, settings.maxShapesPerEvent).toList()
                } else {
                    preparedShapes
                }
                shapesEnumeratedTotal += preparedShapes.size
                prepared[stepIndex] = PreparedStep(chord, capped)
            }
            // 握把（N-20）：只给 CLASSIC_POSITIONS 目标追加「整段和弦形状」的手型选项。
            // rank 1/2 的手型与排序保持不变（写入的候选仍是逐音 assignment，握把里面的
            // 静默按弦只存在于搜索状态里）。
            val gripBuilder = GripShapeBuilder(shapeEnumerator, candidateEnumerator)
            // 每个握把窗口只指定一个「经典握把」（按 食指锚定 → 低把位 → 伸展 → 手指数 → 指号和
            // → 签名 排序取最优），窗口内每个事件得到它的发声子集 + 静默按弦手型。
            val gripOptions = HashMap<Int, HandShape>()
            for (window in gripBuilder.windows(problem.chords, range, problem.forcedPlacements)) {
                val designated = window.gripShapes.minWithOrNull(
                    compareBy<HandShape>(
                        { anchorPenalty(it) },
                        { classicPenalty(it.position) },
                        { it.fingerCount },
                        { fingerSum(it) },
                        { it.maxStretch },
                        { it.signature },
                    ),
                ) ?: continue
                for (stepIndex in window.firstStep..window.lastStep) {
                    val chord = problem.chords[stepIndex]
                    val eventShape = gripBuilder.eventShape(chord, designated, window.pitches) ?: continue
                    gripOptions[stepIndex] = eventShape
                }
            }
            for (stepIndex in range) {
                val step = prepared[stepIndex] ?: continue
                if (step.shapes.isEmpty()) continue
                val designated = gripOptions[stepIndex] ?: continue
                if (step.shapes.any { it.shape.physicalKey == designated.physicalKey }) continue
                val chord = step.chord
                if (!matchesForced(designated, chord)) continue
                val gripPenalty = melodyPenaltyOf(stepIndex, designated)
                val grip = PreparedShape(
                    shape = designated,
                    cost = costModel.evaluateShapeTotal(
                        designated,
                        contextAt(stepIndex),
                    ) + gripPenalty,
                    deviation = naturalFingerDeviation(designated, chord.notes.size),
                    melodyPenalty = gripPenalty,
                )
                // 契约 max_shapes_per_event：CLASSIC 的手型表同样 ≤ 上限，握把顶掉最后一个
                // （代价最高的）普通发声手型；其它目标的手型表不变。
                val classic = step.shapes.take(maxOf(0, settings.maxShapesPerEvent - 1)) + grip
                prepared[stepIndex] = PreparedStep(chord, step.shapes, classic, designated.physicalKey)
            }
            return prepared
        }

        private fun candidatesFor(note: FingeringNote): List<FretCandidate> {
            // 路线 H-15（揉弦不得空弦）与 H-16（泛音只落在泛音点）都在候选生成阶段
            // 执行；若因此没有任何落位，上层按该事件物理无解报告，不退化成普通按法。
            val playable = HarmonicCandidates.candidatesFor(candidateEnumerator, note)
            val forced = problem.forcedPlacements[note.noteId] ?: return playable
            return playable.filter {
                it.stringNumber == forced.stringNumber && it.fret == forced.fret
            }
        }

        private fun matchesForced(shape: HandShape, chord: FingeringChord): Boolean {
            if (problem.forcedPlacements.isEmpty()) return true
            for (noteIndex in chord.notes.indices) {
                val forced = problem.forcedPlacements[chord.notes[noteIndex].noteId] ?: continue
                val placement = shape.placementFor(noteIndex) ?: return false
                if (placement.stringNumber != forced.stringNumber) return false
                if (placement.fret != forced.fret) return false
                if (placement.finger != forced.leftFinger) return false
            }
            return true
        }

        // ── H-32 反复一致性 ────────────────────────────────────────────────

        /**
         * 扫描整份问题，找出每个 `note_id` 的首次出现；之后的每次出现都在所属事件上
         * 记一条 [RepeatNeed]。
         */
        private fun buildRepeatNeeds(): Map<Int, List<RepeatNeed>> {
            val first = HashMap<String, Pair<Int, Int>>()
            val needs = LinkedHashMap<Int, MutableList<RepeatNeed>>()
            for ((stepIndex, chord) in problem.chords.withIndex()) {
                for ((noteIndex, note) in chord.notes.withIndex()) {
                    val firstOccurrence = first[note.noteId]
                    if (firstOccurrence == null) {
                        first[note.noteId] = stepIndex to noteIndex
                    } else {
                        needs.getOrPut(stepIndex) { mutableListOf() } += RepeatNeed(
                            noteId = note.noteId,
                            noteIndex = noteIndex,
                            firstStep = firstOccurrence.first,
                            firstNoteIndex = firstOccurrence.second,
                        )
                    }
                }
            }
            return needs
        }

        /**
         * 从 [node] 的祖先里取首次出现的落位，得到本事件必须保持的 (弦, 品, 手指)。
         *
         * 首次出现不在当前束链上（`solveRange` 局部重算窗口跨过了反复）时跳过该要求；
         * 这与「整段求解必然执行、局部窗口内尽力执行」的边界一致，窗口外的反复由
         * 下一次整段求解补齐。
         */
        private fun repeatRequirementsFor(
            stepIndex: Int,
            node: Node,
        ): List<RepeatPlacement>? {
            val needs = repeatNeeds[stepIndex] ?: return null
            val required = ArrayList<RepeatPlacement>(needs.size)
            for (need in needs) {
                var cursor: Node? = node
                var found: FingerPlacement? = null
                while (cursor != null) {
                    if (cursor.step == need.firstStep) {
                        found = cursor.shape.placementFor(need.firstNoteIndex)
                        break
                    }
                    if (cursor.step < need.firstStep) break
                    cursor = cursor.parent
                }
                if (found == null) continue
                required += RepeatPlacement(
                    noteIndex = need.noteIndex,
                    stringNumber = found.stringNumber,
                    fret = found.fret,
                    finger = found.finger,
                )
            }
            return required.ifEmpty { null }
        }

        /** 目标手型是否保持首次出现的 (弦, 品, 手指)。手指也算「指法一致」的一部分。 */
        private fun satisfiesRepeat(
            required: List<RepeatPlacement>,
            shape: HandShape,
        ): Boolean {
            for (requirement in required) {
                val placement = shape.placementFor(requirement.noteIndex) ?: return false
                if (placement.stringNumber != requirement.stringNumber) return false
                if (placement.fret != requirement.fret) return false
                if (placement.finger != requirement.finger) return false
            }
            return true
        }

        // ── 初始束 ────────────────────────────────────────────────────────

        private fun initialBeams(startStep: Int): List<List<Node>> {
            val boundaryShape = boundary?.startShape
            if (boundaryShape != null) {
                val startNode = Node(
                    step = startStep - 1,
                    shape = boundaryShape,
                    shapeIndex = -1,
                    noteIds = problem.chords[max(0, startStep - 1)].notes.map { it.noteId },
                    cost = 0.0,
                    moveCount = 0,
                    positionPenalty = 0,
                    anchorPenalty = anchorPenalty(boundaryShape),
                    fingerPenalty = boundaryShape.fingerCount,
                    fingerSum = fingerSum(boundaryShape),
                    deviation = 0,
                    gripMisses = 0,
                    lastStoppedPosition = if (boundaryShape.stops.isEmpty()) {
                        null
                    } else {
                        boundaryShape.position
                    },
                    activeTies = boundary.startHeldTies.mapNotNull { toActiveTie(it) },
                    pendingSlurs = boundary.startPendingSlurs,
                    parent = null,
                )
                boundaryNode = startNode
                return objectives.map { objective ->
                    val sorted = listOf(startNode).sortedWith(nodeComparator(objective))
                    if (sorted.size > settings.beamWidth) sorted.subList(0, settings.beamWidth).toList() else sorted
                }
            }
            val step = steps[startStep] ?: error("range 起点没有准备手型")
            fun nodeFor(prepared: PreparedShape, index: Int): Node {
                val shape = prepared.shape
                return Node(
                    step = startStep,
                    shape = shape,
                    shapeIndex = index,
                    noteIds = step.chord.notes.map { it.noteId },
                    cost = prepared.cost,
                    moveCount = 0,
                    positionPenalty = classicPenalty(shape.position),
                    anchorPenalty = anchorPenalty(shape),
                    fingerPenalty = shape.fingerCount,
                    fingerSum = fingerSum(shape),
                    deviation = prepared.deviation,
                    gripMisses = if (step.gripKey != null && shape.physicalKey != step.gripKey) 1 else 0,
                    lastStoppedPosition = if (shape.stops.isEmpty()) null else shape.position,
                    activeTies = activeTiesStartingAt(startStep, shape),
                    pendingSlurs = pendingSlursStartingAt(startStep, shape),
                    parent = null,
                )
            }
            val baseNodes = step.shapes.mapIndexed { index, prepared -> nodeFor(prepared, index) }
            val classicNodes = if (step.classicShapes === step.shapes) {
                baseNodes
            } else {
                step.classicShapes.mapIndexed { index, prepared -> nodeFor(prepared, index) }
            }
            return objectives.map { objective ->
                val nodes = if (objective == Objective.CLASSIC_POSITIONS) {
                    classicNodes
                } else {
                    baseNodes
                }
                val sorted = nodes.sortedWith(nodeComparator(objective))
                if (sorted.size > settings.beamWidth) {
                    truncatedSteps += startStep
                    sorted.subList(0, settings.beamWidth).toList()
                } else {
                    sorted
                }
            }
        }

        private fun toActiveTie(held: HeldTie): ActiveTie? {
            val candidate = candidateEnumerator.candidateAt(held.stringNumber, held.fret)
                ?: return null
            return ActiveTie(
                noteId = held.noteId,
                candidate = candidate,
                leftFinger = held.leftFinger,
                endMs = held.endMs,
            )
        }

        // ── 一步扩展 ──────────────────────────────────────────────────────

        private fun expand(stepIndex: Int, beams: List<List<Node>>): List<List<Node>> {
            val step = steps[stepIndex] ?: error("扩展了一个未准备的事件 $stepIndex")
            val chord = step.chord
            val chordNoteIds = chord.notes.map { it.noteId }
            // 路线 §4.4 的趋势语境：同一步的所有转移共用同一进度/强度，因此缓存按
            // (目标, 源手型, 目标手型) 建键仍然有效。
            val trend = trendByStep[stepIndex]
            // 路线 §6.4 的空弦乐句语境：同一步的所有转移共用同一对旋律/角色/乐句归属，
            // 缓存键仍然有效。
            val openStringRoute = openStringRouteInto(stepIndex)
            // 这一步所有转移共用同一份声部连接；原先在每个转移里调用 voiceLinksInto，
            // Map<Int, …> 的每次取键都要把 stepIndex 装箱，长谱上累计出大量临时
            // Integer。提前取一次，仍传同一个 List。
            val voiceLinks = voiceLinksInto(stepIndex)
            // R124：这里原来是 HashMap<Long, CachedTransition>，每个首次转移都会
            // 分配键值对象。合法手型下标都在本步 targetShapes 内，两个目标组
            // （经典把位 / 其余）各按实际用到的大小建一张扁平 DoubleArray；NaN = 尚未
            // 计算，负数 = 不可行，非负 = 与原先相同的 stepCost（含旋律罚分）。
            var classicSourceCount = 0
            var otherSourceCount = 0
            for (index in beams.indices) {
                val classic = objectives[index] == Objective.CLASSIC_POSITIONS
                for (node in beams[index]) {
                    if (node.shapeIndex < 0) continue
                    val count = node.shapeIndex + 1
                    if (classic) {
                        if (count > classicSourceCount) classicSourceCount = count
                    } else if (count > otherSourceCount) {
                        otherSourceCount = count
                    }
                }
            }
            val classicCache = DoubleArray(classicSourceCount * step.classicShapes.size) { Double.NaN }
            val otherCache = DoubleArray(otherSourceCount * step.shapes.size) { Double.NaN }
            val newBeams = ArrayList<List<Node>>(beams.size)

            for (objectiveIndex in beams.indices) {
                val objective = objectives[objectiveIndex]
                val transitionCache =
                    if (objective == Objective.CLASSIC_POSITIONS) classicCache else otherCache
                val beam = beams[objectiveIndex]
                if (beam.isEmpty()) {
                    newBeams.add(emptyList())
                    continue
                }
                // 握把（N-20）：只有 CLASSIC_POSITIONS 目标把手型选项扩展到「整段和弦形状」。
                // 其余目标只用本事件的发声手型，rank 1/2 的行为逐位不变。
                val targetShapes = if (objective == Objective.CLASSIC_POSITIONS) {
                    step.classicShapes
                } else {
                    step.shapes
                }
                val slots = Array(targetShapes.size) { Slot() }
                var augmentedSlots: LinkedHashMap<String, Slot>? = null

                for (nodeIndex in beam.indices) {
                    val node = beam[nodeIndex]
                    deadline.check()
                    val repeatRequired = repeatRequirementsFor(stepIndex, node)
                    val parentChord = problem.chords[node.step]
                    val holdsAtTarget = heldTiesAfter(node.activeTies, chord.onsetMs)
                    val keptSlurs = pendingSlursAfter(node.pendingSlurs, stepIndex)
                    val hasPendingSlurs = node.pendingSlurs.isNotEmpty()

                    for (targetIndex in targetShapes.indices) {
                        val prepared = targetShapes[targetIndex]
                        val stepGripMiss = if (
                            objective == Objective.CLASSIC_POSITIONS &&
                            step.gripKey != null &&
                            prepared.shape.physicalKey != step.gripKey
                        ) {
                            1
                        } else {
                            0
                        }
                        var effective = prepared.shape
                        var effectiveIds = chordNoteIds
                        if (holdsAtTarget.isNotEmpty()) {
                            val augmented = augment(effective, holdsAtTarget, chordNoteIds) ?: continue
                            effective = augmented.shape
                            effectiveIds = augmented.noteIds
                        }
                        if (repeatRequired != null && !satisfiesRepeat(repeatRequired, effective)) {
                            continue
                        }
                        if (hasPendingSlurs && !slurTargetsSatisfied(node.pendingSlurs, stepIndex, effective)) {
                            continue
                        }

                        val stepCost: Double
                        val cacheable = holdsAtTarget.isEmpty() && !hasPendingSlurs && node.shapeIndex >= 0
                        if (cacheable) {
                            val cacheIndex = node.shapeIndex * targetShapes.size + targetIndex
                            val cached = transitionCache[cacheIndex]
                            if (!cached.isNaN()) {
                                if (cached < 0.0) continue
                                stepCost = cached
                            } else {
                                val shift = shiftScout
                                hardConstraints.assessTransitionInto(
                                    node.shape, parentChord.onsetMs, effective, chord.onsetMs, shift,
                                )
                                if (!shift.isFeasible) {
                                    transitionCache[cacheIndex] = -1.0
                                    continue
                                }
                                stepCost = costModel.evaluateTransitionTotalShapesWithScout(
                                    fromShape = node.shape,
                                    toShape = effective,
                                    shift = shift,
                                    voiceLinks = voiceLinks,
                                    fromContext = contextAt(node.step),
                                    toContext = contextAt(stepIndex),
                                    trend = trend,
                                    openStringContext = openStringRoute,
                                ) + prepared.melodyPenalty
                                transitionCache[cacheIndex] = stepCost
                            }
                        } else {
                            val shift = shiftScout
                            hardConstraints.assessTransitionInto(
                                node.shape, parentChord.onsetMs, effective, chord.onsetMs, shift,
                            )
                            if (!shift.isFeasible) {
                                continue
                            }
                            stepCost = costModel.evaluateTransitionTotalShapesWithScout(
                                fromShape = node.shape,
                                toShape = effective,
                                shift = shift,
                                voiceLinks = voiceLinks,
                                fromContext = contextAt(node.step),
                                toContext = contextAt(stepIndex),
                                trend = trend,
                                openStringContext = openStringRoute,
                            ) + prepared.melodyPenalty
                        }

                        val newCost = node.cost + stepCost
                        val newMove = node.moveCount + moveIncrement(node, effective)
                        val newPenalty = node.positionPenalty + classicPenalty(effective.position)
                        val newAnchor = node.anchorPenalty + anchorPenalty(effective)
                        val newFinger = node.fingerPenalty + effective.fingerCount
                        val newFingerSum = node.fingerSum + fingerSum(effective)
                        val newDeviation = node.deviation + prepared.deviation
                        val newGripMisses = node.gripMisses + stepGripMiss

                        if (holdsAtTarget.isEmpty()) {
                            val slot = slots[targetIndex]
                            if (!beats(
                                    objective, newCost, newMove, newPenalty,
                                    newAnchor, newFinger, newFingerSum, newDeviation, newGripMisses, slot,
                                )
                            ) continue
                            slot.cost = newCost
                            slot.moveCount = newMove
                            slot.positionPenalty = newPenalty
                            slot.anchorPenalty = newAnchor
                            slot.fingerPenalty = newFinger
                            slot.fingerSum = newFingerSum
                            slot.deviation = newDeviation
                            slot.gripMisses = newGripMisses
                            slot.node = createNode(
                                stepIndex = stepIndex,
                                shape = effective,
                                shapeIndex = targetIndex,
                                noteIds = effectiveIds,
                                cost = newCost,
                                moveCount = newMove,
                                positionPenalty = newPenalty,
                                anchorPenalty = newAnchor,
                                fingerPenalty = newFinger,
                                fingerSum = newFingerSum,
                                deviation = newDeviation,
                                gripMisses = newGripMisses,
                                lastStoppedPosition = if (effective.stops.isEmpty()) {
                                    node.lastStoppedPosition
                                } else {
                                    effective.position
                                },
                                keptTies = holdsAtTarget,
                                keptSlurs = keptSlurs,
                                parent = node,
                            )
                        } else {
                            val holdsKey = buildString {
                                append(effective.physicalKey)
                                for (hold in holdsAtTarget) {
                                    append('|')
                                    // R124：endMs 是 Double，append 会走 DoubleToDecimal
                                    // 生成十进制小数字符串；此键只用于去重，按位长即可。
                                    append(hold.endMs.toRawBits())
                                }
                            }
                            val map = augmentedSlots
                                ?: LinkedHashMap<String, Slot>().also { augmentedSlots = it }
                            val slot = map.getOrPut(holdsKey) { Slot() }
                            if (!beats(
                                    objective, newCost, newMove, newPenalty,
                                    newAnchor, newFinger, newFingerSum, newDeviation, newGripMisses, slot,
                                )
                            ) continue
                            slot.cost = newCost
                            slot.moveCount = newMove
                            slot.positionPenalty = newPenalty
                            slot.anchorPenalty = newAnchor
                            slot.fingerPenalty = newFinger
                            slot.fingerSum = newFingerSum
                            slot.deviation = newDeviation
                            slot.gripMisses = newGripMisses
                            slot.node = createNode(
                                stepIndex = stepIndex,
                                shape = effective,
                                shapeIndex = -1,
                                noteIds = effectiveIds,
                                cost = newCost,
                                moveCount = newMove,
                                positionPenalty = newPenalty,
                                anchorPenalty = newAnchor,
                                fingerPenalty = newFinger,
                                fingerSum = newFingerSum,
                                deviation = newDeviation,
                                gripMisses = newGripMisses,
                                lastStoppedPosition = if (effective.stops.isEmpty()) {
                                    node.lastStoppedPosition
                                } else {
                                    effective.position
                                },
                                keptTies = holdsAtTarget,
                                keptSlurs = keptSlurs,
                                parent = node,
                            )
                        }
                    }
                }

                val collected = ArrayList<Node>(targetShapes.size + 4)
                for (slotIndex in slots.indices) slots[slotIndex].node?.let { collected += it }
                augmentedSlots?.values?.forEach { slot -> slot.node?.let { collected += it } }
                collected.sortWith(nodeComparator(objective))
                val taken = if (collected.size > settings.beamWidth) {
                    truncatedSteps += stepIndex
                    collected.subList(0, settings.beamWidth).toList()
                } else {
                    collected
                }
                newBeams += taken
            }
            return newBeams
        }

        private fun createNode(
            stepIndex: Int,
            shape: HandShape,
            shapeIndex: Int,
            noteIds: List<String>,
            cost: Double,
            moveCount: Int,
            positionPenalty: Int,
            anchorPenalty: Int,
            fingerPenalty: Int,
            fingerSum: Int,
            deviation: Int,
            gripMisses: Int,
            lastStoppedPosition: Int?,
            keptTies: List<ActiveTie>,
            keptSlurs: List<PendingSlur>,
            parent: Node,
        ): Node {
            val startedTies = activeTiesStartingAt(stepIndex, shape)
            val activeTies = if (keptTies.isEmpty()) {
                startedTies
            } else if (startedTies.isEmpty()) {
                keptTies
            } else {
                keptTies + startedTies
            }
            val startedSlurs = pendingSlursStartingAt(stepIndex, shape)
            val pendingSlurs = if (keptSlurs.isEmpty()) {
                startedSlurs
            } else if (startedSlurs.isEmpty()) {
                keptSlurs
            } else {
                keptSlurs + startedSlurs
            }
            return Node(
                step = stepIndex,
                shape = shape,
                shapeIndex = shapeIndex,
                noteIds = noteIds,
                cost = cost,
                moveCount = moveCount,
                positionPenalty = positionPenalty,
                anchorPenalty = anchorPenalty,
                fingerPenalty = fingerPenalty,
                fingerSum = fingerSum,
                deviation = deviation,
                gripMisses = gripMisses,
                lastStoppedPosition = lastStoppedPosition,
                activeTies = activeTies,
                pendingSlurs = pendingSlurs,
                parent = parent,
            )
        }

        private fun moveIncrement(node: Node, shape: HandShape): Int {
            if (shape.stops.isEmpty()) return 0
            val previous = node.lastStoppedPosition ?: return 0
            return if (previous != shape.position) 1 else 0
        }

        private fun activeTiesStartingAt(stepIndex: Int, shape: HandShape): List<ActiveTie> {
            val sources = tiesFrom[stepIndex] ?: return emptyList()
            val result = ArrayList<ActiveTie>(sources.size)
            for (source in sources) {
                val placement = shape.placementFor(source.noteIndex) ?: continue
                result += ActiveTie(
                    noteId = problem.chords[stepIndex].notes[source.noteIndex].noteId,
                    candidate = placement.candidate,
                    leftFinger = placement.finger,
                    endMs = source.endMs,
                )
            }
            return result
        }

        private fun pendingSlursStartingAt(stepIndex: Int, shape: HandShape): List<PendingSlur> {
            val slurs = slursFrom[stepIndex] ?: return emptyList()
            val result = ArrayList<PendingSlur>(slurs.size)
            for (slur in slurs) {
                val placement = shape.placementFor(slur.fromNoteIndex) ?: continue
                result += PendingSlur(
                    toChordIndex = slur.toChordIndex,
                    toNoteIndex = slur.toNoteIndex,
                    sourceString = placement.stringNumber,
                    sourcePosition = shape.position,
                    kind = slur.kind,
                )
            }
            return result
        }

        private fun slurTargetsSatisfied(
            pending: List<PendingSlur>,
            stepIndex: Int,
            shape: HandShape,
        ): Boolean {
            for (index in pending.indices) {
                val constraint = pending[index]
                if (constraint.toChordIndex != stepIndex) continue
                val placement = shape.placementFor(constraint.toNoteIndex) ?: return false
                if (placement.stringNumber != constraint.sourceString) return false
                if (constraint.kind == SlurKind.HAMMER_ON || constraint.kind == SlurKind.PULL_OFF) {
                    if (shape.position != constraint.sourcePosition) return false
                }
            }
            return true
        }

        /**
         * R128：延音/连音约束在没有到期时直接沿用父节点的只读列表，避免每个候选
         * 子节点都 `filter` 出一份新 List。空列表同样返回共享 emptyList。
         */
        private fun heldTiesAfter(ties: List<ActiveTie>, onsetMs: Double): List<ActiveTie> {
            if (ties.isEmpty()) return emptyList()
            var allHeld = true
            for (index in ties.indices) {
                if (ties[index].endMs <= onsetMs) {
                    allHeld = false
                    break
                }
            }
            if (allHeld) return ties
            val kept = ArrayList<ActiveTie>(ties.size)
            for (index in ties.indices) {
                val tie = ties[index]
                if (tie.endMs > onsetMs) kept += tie
            }
            return kept
        }

        private fun pendingSlursAfter(slurs: List<PendingSlur>, stepIndex: Int): List<PendingSlur> {
            if (slurs.isEmpty()) return emptyList()
            var allPending = true
            for (index in slurs.indices) {
                if (slurs[index].toChordIndex <= stepIndex) {
                    allPending = false
                    break
                }
            }
            if (allPending) return slurs
            val kept = ArrayList<PendingSlur>(slurs.size)
            for (index in slurs.indices) {
                val slur = slurs[index]
                if (slur.toChordIndex > stepIndex) kept += slur
            }
            return kept
        }

        private fun passesEndBoundary(node: Node, endShape: HandShape, endStepIndex: Int): Boolean {
            val endChord = problem.chords[endStepIndex]
            val holds = heldTiesAfter(node.activeTies, endChord.onsetMs)
            var shape = endShape
            if (holds.isNotEmpty()) {
                val augmented = augment(
                    raw = endShape,
                    holds = holds,
                    noteIds = List(endShape.placements.size) { "" },
                ) ?: return false
                shape = augmented.shape
            }
            if (node.pendingSlurs.isNotEmpty() &&
                !slurTargetsSatisfied(node.pendingSlurs, endStepIndex, shape)
            ) {
                return false
            }
            val fromStep = HandShapeStep(
                shape = node.shape,
                onsetMs = problem.chords[node.step].onsetMs,
                durationMs = problem.chords[node.step].durationMs,
            )
            val toStep = HandShapeStep(shape, endChord.onsetMs, endChord.durationMs)
            return hardConstraints.checkTransition(fromStep, toStep).isFeasible
        }

        // ── 手型增强（延音保持） ───────────────────────────────────────────

        /**
         * 把「仍在保持的延音」并进目标手型（T-0201 的输入约定：手型必须包含该事件期间
         * 左手仍要按住的所有音）。
         *
         * 返回 null 表示这条延音在目标事件上保持不住，调用方直接剪掉该转移：
         * - 按弦音：目标手型必须在同一根弦、同一品上还有它（补充一个落位后由
         *   [HandShape] 的不变式复核：同弦冲突、一根手指两个品、手指与品位不同序都会失败）；
         * - 空弦音：目标手型不能把这个弦按到任何品，也不能被横按覆盖。**这里必须用
         *   合并后的手型复查**——被保持的按弦音可能让食指形成一条覆盖空弦的横按，
         *   只看原始目标手型会漏掉这种情况。
         */
        private fun augment(
            raw: HandShape,
            holds: List<ActiveTie>,
            noteIds: List<String>,
        ): Augmented? {
            // R128：先不复制落位，逐条核对延音是否已包含在目标手型里。多数持续音
            // 已经按在同一弦同一品，直接复用 raw/noteIds，不必为每个候选复制三份
            // ArrayList 再重建一个等价 HandShape（重建还要重新校验全部不变式）。
            var needsAddedPlacements = false
            var hasOpenHold = false
            for (holdIndex in holds.indices) {
                val hold = holds[holdIndex]
                if (hold.candidate.isOpen) {
                    hasOpenHold = true
                    continue
                }
                var alreadyPresent = false
                for (placementIndex in raw.placements.indices) {
                    val placement = raw.placements[placementIndex]
                    if (placement.stringNumber != hold.candidate.stringNumber) continue
                    if (placement.fret != hold.candidate.fret ||
                        placement.finger != hold.leftFinger
                    ) {
                        return null
                    }
                    alreadyPresent = true
                    break
                }
                if (!alreadyPresent) needsAddedPlacements = true
            }
            if (!needsAddedPlacements) {
                if (hasOpenHold) {
                    for (holdIndex in holds.indices) {
                        val hold = holds[holdIndex]
                        if (!hold.candidate.isOpen) continue
                        val stringNumber = hold.candidate.stringNumber
                        for (stopIndex in raw.stops.indices) {
                            if (raw.stops[stopIndex].stringNumber == stringNumber) return null
                        }
                        if (raw.barre?.covers(stringNumber) == true) return null
                    }
                }
                return Augmented(raw, noteIds)
            }
            val placements = ArrayList<FingerPlacement>(raw.placements.size + holds.size)
            placements.addAll(raw.placements)
            val ids = ArrayList<String>(noteIds.size + holds.size)
            ids.addAll(noteIds)
            val openHolds = ArrayList<ActiveTie>(holds.size)
            var nextIndex = raw.placements.size
            for (holdIndex in holds.indices) {
                val hold = holds[holdIndex]
                if (hold.candidate.isOpen) {
                    openHolds += hold
                    continue
                }
                // 握把（N-20）：目标手型里可能已经有这个延音的静默落位——同一根弦、同一个品、
                // 同一根手指就是「手指还按在那里」，延音自然延续；不同落位/手指则是手型
                // 与延音矛盾，这条转移物理上不成立，直接剪掉。
                var existing: FingerPlacement? = null
                for (placementIndex in placements.indices) {
                    val placement = placements[placementIndex]
                    if (placement.stringNumber == hold.candidate.stringNumber) {
                        existing = placement
                        break
                    }
                }
                if (existing != null) {
                    if (existing.fret != hold.candidate.fret ||
                        existing.finger != hold.leftFinger
                    ) {
                        return null
                    }
                    continue
                }
                placements += FingerPlacement(nextIndex, hold.candidate, hold.leftFinger)
                ids += hold.noteId
                nextIndex++
            }
            // 延音合并常会造出「同指按两品 / 手指跨品 / 同弦重复」的手型；这些在
            // target 组合上是可预期的剪枝，不该靠构造 HandShape 时抛异常来判定——
            // 异常栈的填充在分配采样里占很大一块。先用无分配的逐对检查剪掉
            // 这三类，剩下的少见不变式违例仍由构造器的 require 兜底。
            for (index in placements.indices) {
                val placement = placements[index]
                for (other in index + 1 until placements.size) {
                    val candidate = placements[other]
                    if (placement.stringNumber == candidate.stringNumber) return null
                    val finger = placement.finger ?: continue
                    val otherFinger = candidate.finger ?: continue
                    if (finger.number == otherFinger.number && placement.fret != candidate.fret) return null
                    val lower = if (finger.number < otherFinger.number) placement else candidate
                    val higher = if (finger.number < otherFinger.number) candidate else placement
                    val lowerFinger = lower.finger
                    val higherFinger = higher.finger
                    if (lowerFinger != null && higherFinger != null &&
                        lower.fret > higher.fret
                    ) return null
                }
            }
            val shape = try {
                HandShape(placements)
            } catch (_: IllegalArgumentException) {
                return null
            }
            for (holdIndex in openHolds.indices) {
                val hold = openHolds[holdIndex]
                val stringNumber = hold.candidate.stringNumber
                // 静默的「空弦落位」不按任何品，不算把空弦按掉；只有按弦落位/横按覆盖才冲突。
                for (stopIndex in shape.stops.indices) {
                    if (shape.stops[stopIndex].stringNumber == stringNumber) return null
                }
                if (shape.barre?.covers(stringNumber) == true) return null
            }
            return Augmented(shape, ids)
        }

        // ── 候选组装 ──────────────────────────────────────────────────────

        /**
         * 候选池的廉价去重键：从根到叶的 (事件, 手型签名) 序列。
         *
         * 不直接构造 [FingeringCandidate] 是为了避免多个目标保留同一路径时重复回溯与
         * 重算代价；最终仍用 assignment 签名排除「静默按弦不同但发声相同」的重复解。
         */
        private fun pathFingerprint(root: Node): String = buildString {
            val chain = ArrayList<Node>()
            var cursor: Node? = root
            while (cursor != null && cursor !== boundaryNode) {
                chain += cursor
                cursor = cursor.parent
            }
            for (index in chain.indices.reversed()) {
                val node = chain[index]
                append(node.step)
                append(':')
                append(node.shape.physicalKey)
                append(';')
            }
        }

        private fun buildCandidate(root: Node, rank: Int, label: CandidateLabel): FingeringCandidate {
            val path = ArrayList<Node>()
            var cursor: Node? = root
            while (cursor != null) {
                if (cursor === boundaryNode) break
                path += cursor
                cursor = cursor.parent
            }
            path.reverse()

            var cumulative = 0.0
            val notes = ArrayList<FingeredNote>()
            val stepCosts = ArrayList<CostBreakdown>(path.size)
            var moveCount = 0
            var maxSpan = 0
            var lastStoppedPosition: Int? = null
            val barreIds = LinkedHashSet<String>()

            for (index in path.indices) {
                val node = path[index]
                val chord = problem.chords[node.step]
                val parent = node.parent
                val breakdown: CostBreakdown
                if (settings.collectCostDetails) {
                    // 与 expand 用同一个趋势语境重算明细，保证排序数值与展示明细逐位一致。
                    val trend = trendByStep[node.step]
                    val evaluation: SoftCostEvaluation
                    val fromIds: List<String>
                    if (parent == null || parent === boundaryNode) {
                        if (parent == null) {
                            evaluation = costModel.evaluateShape(node.shape, contextAt(node.step))
                            fromIds = node.noteIds
                        } else {
                            val fromStep = HandShapeStep(
                                parent.shape,
                                problem.chords[parent.step].onsetMs,
                                problem.chords[parent.step].durationMs,
                            )
                            val toStep = HandShapeStep(node.shape, chord.onsetMs, chord.durationMs)
                            val check = hardConstraints.checkTransition(fromStep, toStep)
                            require(check.isFeasible) {
                                "回溯时发现一条不可行的转移，说明搜索与校验口径不一致"
                            }
                            evaluation = costModel.evaluateTransition(
                                from = fromStep,
                                to = toStep,
                                assessment = check.shift,
                                voiceLinks = voiceLinksInto(node.step),
                                fromContext = contextAt(parent.step),
                                toContext = contextAt(node.step),
                                trend = trend,
                                openStringContext = openStringRouteInto(node.step),
                            )
                            fromIds = parent.noteIds
                        }
                    } else {
                        val fromStep = HandShapeStep(
                            parent.shape,
                            problem.chords[parent.step].onsetMs,
                            problem.chords[parent.step].durationMs,
                        )
                        val toStep = HandShapeStep(node.shape, chord.onsetMs, chord.durationMs)
                        val check = hardConstraints.checkTransition(fromStep, toStep)
                        require(check.isFeasible) {
                            "回溯时发现一条不可行的转移，说明搜索与校验口径不一致"
                        }
                        evaluation = costModel.evaluateTransition(
                            from = fromStep,
                            to = toStep,
                            assessment = check.shift,
                            voiceLinks = voiceLinksInto(node.step),
                            fromContext = contextAt(parent.step),
                            toContext = contextAt(node.step),
                            trend = trend,
                            openStringContext = openStringRouteInto(node.step),
                        )
                        fromIds = parent.noteIds
                    }

                    // F-02：旋律落位相对阶段 B 首选档的 4b 破坏分 × 权重，记入契约 `melody`
                    // （声部连续性）——搜索（expand）与明细重算（这里）必须用同一个值。
                    val melodyPenalty = melodyPenaltyOf(node.step, node.shape)
                    cumulative += evaluation.total + melodyPenalty
                    val weighted = evaluation.weighted
                    val details = toCostDetails(weighted.details, fromIds, node.noteIds).toMutableList()
                    if (melodyPenalty > 0.0) {
                        val melodyIndex = melodyLine.melodyNoteIndex(node.step)
                        val melodyNoteId = problem.chords[node.step].notes[melodyIndex].noteId
                        val parentMelody = parent?.let {
                            problem.chords[it.step].notes[melodyLine.melodyNoteIndex(it.step)].noteId
                        }
                        details += CostDetail(
                            kind = "melody",
                            description = "旋律落位偏离阶段 B 首选档：4b 破坏分 × 权重 " +
                                "$melodyDeviationWeight = $melodyPenalty（逆趋势 2、品距 0.25/品、换弦 1）",
                            value = melodyPenalty,
                            from_position = parent?.shape?.position ?: node.shape.position,
                            to_position = node.shape.position,
                            from_note_id = parentMelody,
                            to_note_id = melodyNoteId,
                        )
                    }
                    breakdown = CostBreakdown(
                        move = weighted.move,
                        stretch = weighted.stretch,
                        hold = weighted.hold,
                        melody = weighted.melody + melodyPenalty,
                        righthand = weighted.righthand,
                        barre = weighted.barre,
                        position = weighted.position,
                        details = details,
                    )
                } else {
                    // 只读展示不需要解释字符串：搜索节点已带着每一步的真实累计代价，
                    // 候选仍由同一条路径、同样多的音投影出来；只是不重播放/重排/拼说明。
                    // 合计代价直接取搜索时累加值；逐音累计取对应节点的 cost。
                    cumulative = node.cost
                    breakdown = EMPTY_COST_BREAKDOWN
                }
                stepCosts += breakdown

                val fretted = ArrayList<FingerPlacement>(chord.notes.size)
                for (noteIndex in chord.notes.indices) {
                    val placement = node.shape.placementFor(noteIndex)
                        ?: error("回溯时手型里找不到音 $noteIndex")
                    if (!placement.isOpen) fretted += placement
                }
                if (fretted.isNotEmpty()) {
                    if (lastStoppedPosition != null && lastStoppedPosition != node.shape.position) {
                        moveCount++
                    }
                    lastStoppedPosition = node.shape.position
                    val span = fretted.maxOf { it.fret } - fretted.minOf { it.fret }
                    if (span > maxSpan) maxSpan = span
                }

                val barre = node.shape.barre
                // 握把（N-20）手型里的横按可能只在本事件有 1 根弦发声（其余在静默按弦里）。
                // 契约的 barre_group_id 按 assignment 分组：事件内发声成员不足 2 根时不算
                // 一个横按组（否则独立复检会报「横按组只覆盖 1 根弦」）；有同品不同指的音
                // 落在横按区间里时也不挂（成员手指必须一致）。
                val soundingPlacements = chord.notes.indices.mapNotNull { node.shape.placementFor(it) }
                val barreSoundingMembers = if (barre == null) {
                    emptyList()
                } else {
                    soundingPlacements.filter {
                        !it.isOpen && it.fret == barre.fret &&
                            barre.covers(it.stringNumber) && it.finger == LeftFinger.INDEX
                    }
                }
                val barreSameFretInside = if (barre == null) {
                    emptyList()
                } else {
                    soundingPlacements.filter {
                        !it.isOpen && it.fret == barre.fret && barre.covers(it.stringNumber)
                    }
                }
                val activeBarre = if (
                    barre != null &&
                    barreSoundingMembers.size >= 2 &&
                    barreSameFretInside.size == barreSoundingMembers.size
                ) {
                    barre
                } else {
                    null
                }
                for (noteIndex in chord.notes.indices) {
                    val note = chord.notes[noteIndex]
                    val placement = node.shape.placementFor(noteIndex)
                        ?: error("回溯时手型里找不到音 $noteIndex")
                    val barreId = if (
                        activeBarre != null &&
                        placement.finger == LeftFinger.INDEX &&
                        activeBarre.fret == placement.fret &&
                        activeBarre.covers(placement.stringNumber)
                    ) {
                        activeBarre.signature
                    } else {
                        null
                    }
                    barreId?.let { barreIds += it }
                    val holdKey = node.step to noteIndex
                    notes += FingeredNote(
                        noteId = note.noteId,
                        linearIndex = note.linearIndex,
                        stepIndex = node.step,
                        stringNumber = placement.stringNumber,
                        fret = placement.fret,
                        leftFinger = placement.finger,
                        // 右手手指由 T-0204 的后置 pass（core/righthand）统一分配：
                        // 引擎只决定弦、品、左手手指，不猜右手。这里恒为 null，
                        // 由 `FingeringSolverImpl` 在投影前调用 `RightHandPass` 填。
                        rightFinger = null,
                        barreGroupId = barreId,
                        handShapeId = node.shape.signature,
                        position = node.shape.position,
                        isHold = holdKey in holdStarts,
                        isSlide = holdKey in slideEndpoints,
                        chordId = chord.chordId,
                        cost = breakdown,
                        cumulativeCost = if (settings.collectCostDetails) cumulative else node.cost,
                    )
                }
            }

            return FingeringCandidate(
                rank = rank,
                label = label,
                totalCost = if (settings.collectCostDetails) cumulative else root.cost,
                moveCount = moveCount,
                maxSpan = maxSpan,
                barreCount = barreIds.size,
                holdBreakCount = 0,
                notes = notes,
                stepCosts = stepCosts,
            )
        }

        /**
         * `collectCostDetails=false` 时只保留契约要求的形状；应用只读展示不读这七项，
         * 也不显示 `details`。搜索与排序使用的代价不受影响。
         */
        private val EMPTY_COST_BREAKDOWN = CostBreakdown(
            move = 0.0,
            stretch = 0.0,
            hold = 0.0,
            melody = 0.0,
            righthand = 0.0,
            barre = 0.0,
            position = 0.0,
            details = emptyList(),
        )

        private fun toCostDetails(
            details: List<SoftCostDetail>,
            fromNoteIds: List<String>,
            toNoteIds: List<String>,
        ): List<CostDetail> = details.map { detail ->
            CostDetail(
                kind = detail.contractKind,
                description = detail.description,
                value = detail.value,
                from_position = detail.fromPosition,
                to_position = detail.toPosition,
                from_note_id = detail.fromNoteIndex?.let { fromNoteIds.getOrNull(it) },
                to_note_id = detail.toNoteIndex?.let { toNoteIds.getOrNull(it) },
            )
        }

        /** 窗口前的固定节点（局部重算用）；整段求解时为 null。 */
        private var boundaryNode: Node? = null

        private fun beats(
            objective: Objective,
            cost: Double,
            moveCount: Int,
            positionPenalty: Int,
            anchorPenalty: Int,
            fingerPenalty: Int,
            fingerSum: Int,
            deviation: Int,
            gripMisses: Int,
            slot: Slot,
        ): Boolean {
            return when (objective) {
            Objective.LEAST_EFFORT ->
                cost < slot.cost || (cost == slot.cost && deviation < slot.deviation)

            Objective.FEWEST_MOVES ->
                moveCount < slot.moveCount ||
                    (moveCount == slot.moveCount && (
                        cost < slot.cost || (cost == slot.cost && deviation < slot.deviation)
                        ))

            Objective.CLASSIC_POSITIONS ->
                gripMisses < slot.gripMisses ||
                    (gripMisses == slot.gripMisses && (
                        anchorPenalty < slot.anchorPenalty ||
                            (anchorPenalty == slot.anchorPenalty && (
                                positionPenalty < slot.positionPenalty ||
                                    (positionPenalty == slot.positionPenalty && (
                                        fingerPenalty < slot.fingerPenalty ||
                                            (fingerPenalty == slot.fingerPenalty && (
                                                fingerSum < slot.fingerSum ||
                                                    (fingerSum == slot.fingerSum && (
                                                        cost < slot.cost ||
                                                            (cost == slot.cost && deviation < slot.deviation)
                                                        ))
                                                ))
                                        ))
                                ))
                        ))
            }
        }

        private fun nodeComparator(objective: Objective): Comparator<Node> = when (objective) {
            Objective.LEAST_EFFORT -> leastEffortOrder
            Objective.FEWEST_MOVES -> fewestMovesOrder
            Objective.CLASSIC_POSITIONS -> classicPositionsOrder
        }
    }

    // ── 内部类型 ──────────────────────────────────────────────────────────

    private class PreparedStep(
        val chord: FingeringChord,
        val shapes: List<PreparedShape>,
        /** CLASSIC_POSITIONS 目标专用的手型列表（普通 + 握把，总数仍 ≤ maxShapesPerEvent）。 */
        val classicShapes: List<PreparedShape> = shapes,
        /** 该事件所属握把窗口指定握把的手型物理键；不在握把窗口/无握把为 null。 */
        val gripKey: Long? = null,
    )

    private class PreparedShape(
        val shape: HandShape,
        val cost: Double,
        val deviation: Int,
        /** 旋律 4b 破坏分 × 权重（F-02）；关闭旋律优先/权重 0 时恒 0，已计入 [cost]。 */
        val melodyPenalty: Double,
    )

    /** H-32：本事件里的一个后续出现，必须复用 [firstStep] 首次出现时的落位。 */
    private class RepeatNeed(
        val noteId: String,
        val noteIndex: Int,
        val firstStep: Int,
        val firstNoteIndex: Int,
    )

    /** H-32：从首次出现取到的落位，按本事件的手型音下标比对。 */
    private class RepeatPlacement(
        val noteIndex: Int,
        val stringNumber: Int,
        val fret: Int,
        val finger: LeftFinger?,
    )

    private data class Node(
        val step: Int,
        val shape: HandShape,
        val shapeIndex: Int,
        val noteIds: List<String>,
        val cost: Double,
        val moveCount: Int,
        val positionPenalty: Int,
        val anchorPenalty: Int,
        val fingerPenalty: Int,
        val fingerSum: Int,
        val deviation: Int,
        val gripMisses: Int,
        val lastStoppedPosition: Int?,
        val activeTies: List<ActiveTie>,
        val pendingSlurs: List<PendingSlur>,
        val parent: Node?,
    )

    private class ActiveTie(
        val noteId: String,
        val candidate: FretCandidate,
        val leftFinger: LeftFinger?,
        val endMs: Double,
    )

    private class ActiveTieSource(
        val noteIndex: Int,
        val endMs: Double,
    )

    private class Augmented(
        val shape: HandShape,
        val noteIds: List<String>,
    )

    private class Slot {
        var cost: Double = Double.POSITIVE_INFINITY
        var moveCount: Int = Int.MAX_VALUE
        var positionPenalty: Int = Int.MAX_VALUE
        var anchorPenalty: Int = Int.MAX_VALUE
        var fingerPenalty: Int = Int.MAX_VALUE
        var fingerSum: Int = Int.MAX_VALUE
        var deviation: Int = Int.MAX_VALUE
        var gripMisses: Int = Int.MAX_VALUE
        var node: Node? = null
    }

    private enum class Objective(val label: CandidateLabel) {
        LEAST_EFFORT(CandidateLabel.LEAST_EFFORT),
        FEWEST_MOVES(CandidateLabel.FEWEST_MOVES),
        CLASSIC_POSITIONS(CandidateLabel.CLASSIC_POSITIONS),
    }

    private class Deadline(
        private val contract: String,
        private val budgetMs: Int,
        private val cancellation: CancellationToken,
    ) {
        private val mark = TimeSource.Monotonic.markNow()

        fun check() {
            if (cancellation.isCancelled()) throw ContractCancelledException(contract)
            val elapsed = mark.elapsedNow().inWholeMilliseconds
            if (elapsed > budgetMs) throw BudgetExceededException(contract, budgetMs, elapsed)
        }

        fun elapsedMs(): Long = mark.elapsedNow().inWholeMilliseconds
    }

    companion object {
        /**
         * 束搜索算法版本，供契约 `algo_version` 记录/复现。
         *
         * 搜索组织、去重规则、tie-break、候选目标、代价快路径任一定义变化都必须升版。
         */
        const val ALGO_VERSION: String = "fingering-beam/1.7.0"

        /** 「经典把位」的免费区间上限：把位 ≤ 4 不扣分（S6 教学曲目优先低把位）。 */
        const val CLASSIC_FREE_POSITION: Int = 4

        /** 单事件完全找不到「弦 × 品」组合的原因码。 */
        const val NO_COMBINATION: String = "NO_STRING_FRET_COMBINATION"

        /** 搜索到某事件时所有转移都被硬约束剪掉的原因码。 */
        const val NO_FEASIBLE_TRANSITION: String = "NO_FEASIBLE_TRANSITION"

        private fun classicPenalty(position: Int): Int =
            max(0, position - CLASSIC_FREE_POSITION)

        /**
         * 「食指锚定」偏差（N-20）：当前手型的最低按弦品比把位高几品。
         *
         * 把位按契约是**食指所在品**；食指不参与（或按在更低的品）时，[HandShape.position]
         * 由「最低品 − (最低手指号 − 1)」反推。经典吉他指法里高音旋律或和弦根音通常由
         * 食指在当前位置按住（把位跟随音高），而不是留在低把位用 ⓷⓸ 去够。这个量只给
         * [Objective.CLASSIC_POSITIONS] 用，不进入代价模型，不影响 rank 1 的 least_effort。
         */
        private fun anchorPenalty(shape: HandShape): Int {
            if (shape.stops.isEmpty()) return 0
            var lowest = shape.stops[0].fret
            for (index in 1 until shape.stops.size) {
                val fret = shape.stops[index].fret
                if (fret < lowest) lowest = fret
            }
            return max(0, lowest - shape.position)
        }

        /**
         * 手指编号之和（N-20）：同一个按法集合可以用 ⓵⓶⓷ 或 ⓵⓷⓸，
         * 经典指法取编号更小、连续的那组。只给 [Objective.CLASSIC_POSITIONS] 做细粒度取舍。
         */
        private fun fingerSum(shape: HandShape): Int {
            var sum = 0
            // 每次合法转移都要算，不为了这个整数和新建 stops 的迭代器。
            for (index in shape.stops.indices) sum += shape.stops[index].finger?.number ?: 0
            return sum
        }

        /**
         * 手型相对 T-0104「单音自然手指初判」偏离的手指个数。
         *
         * 这是**同代价时的 tie-break**，不进入代价累加：单音事件（没有和弦上下文）的
         * 四种手指分配在 T-0202 里代价完全相同，若不定一个稳定规则，选哪根手指就由枚举
         * 顺序决定，不可解释。本规则取「尽量保持 T-0104 的自然初判」（品 1..4 → 同号手指，
         * 其余 → 食指），这也正是 `FretCandidate.leftFinger` 的语义。
         */
        private fun naturalFingerDeviation(shape: HandShape, noteCount: Int): Int {
            var deviation = 0
            for (index in 0 until noteCount) {
                val placement = shape.placementFor(index) ?: continue
                if (placement.finger != placement.candidate.leftFinger) deviation++
            }
            return deviation
        }

    }
}
