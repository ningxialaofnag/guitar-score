package com.guitarscore.core.fingering

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

/**
 * 序列里的一个**时间事件**：一个手型 + 它在毫秒时间轴上的位置。
 *
 * 为什么用毫秒而不是 tick：`core/fingering` 不持有速度表/时间轴（那是
 * `core/semantic` + T-0203 的输入）；换把可行性只依赖「两个 onset 之间隔了多久」，
 * 所以由调用方把 tick 换算成毫秒后传进来。T-0203 用
 * `(nextOnsetTick − curOnsetTick) / ticksPerQuarter × 60000 / bpm` 换算即可。
 *
 * [durationMs] 目前不参与硬约束（换把用 onset 间隔；保留音用 [TieLink]），但它是事件的
 * 完整事实，留给 T-0202 的换把/保留音代价与 UI 说明使用。
 *
 * @property shape 该事件的手型；必须包含**该事件期间左手仍要按住的所有音**，包括延音
 *   延续过来的音。只传「新起音」会让延音检查误报断裂——这是本滤镜最重要的输入约定。
 * @property onsetMs 从乐曲开头算的毫秒数，>= 0。
 * @property durationMs 时值毫秒，>= 0（装饰音可为 0）。
 */
data class HandShapeStep(
    val shape: HandShape,
    val onsetMs: Double,
    val durationMs: Double,
) {

    init {
        require(onsetMs.isFinite() && onsetMs >= 0.0) {
            "onsetMs 必须是非负有限数，实际 $onsetMs"
        }
        require(durationMs.isFinite() && durationMs >= 0.0) {
            "durationMs 必须是非负有限数，实际 $durationMs"
        }
    }

    /** 该事件结束的毫秒数（onset + duration）。 */
    val endMs: Double get() = onsetMs + durationMs
}

/**
 * 相邻两个手型之间的一条**延音/保持连接**：前一个事件里的 [fromNoteIndex] 号音，
 * 延续到后一个事件里的 [toNoteIndex] 号音。
 *
 * [toNoteIndex] 可以为 null：表示后一个事件的手型里没有为这个音单独放一个落位
 * （例如它由横按覆盖，或者它是不需要左手按的空弦）。null 本身不是违反，是否真的保持
 * 由 [HardConstraintFilter.checkTransition] 按弦/品/横按判断。
 *
 * 这是**相邻**两事件的便捷形式；跨多个事件的延音链用 [TieLink]。
 */
data class TieHold(
    val fromNoteIndex: Int,
    val toNoteIndex: Int?,
) {

    init {
        require(fromNoteIndex >= 0) { "fromNoteIndex 不能为负：$fromNoteIndex" }
        require(toNoteIndex == null || toNoteIndex >= 0) {
            "toNoteIndex 必须为非负数或 null，实际 $toNoteIndex"
        }
    }
}

/**
 * 序列里的一条延音/保持连接，可以跨多个事件。
 *
 * 约定：
 *
 * - 延音的两端必须同音高（[FingerSequence] 的构造会校验）；「同音不同弦」是物理违反，
 *   不是输入错误，由滤镜报 `HARD_TIE_STRING_CHANGED`。
 * - 如果连接跨过中间事件，中间每个事件的 [HandShapeStep.shape] 都必须继续按住源弦源品
 *   （或由横按覆盖）；否则在第一个断裂的事件上报违反。这样可以只给一条「起点 → 终点」
 *   的连接，不必手工拆成每对相邻事件。
 * - 空弦延音特殊：空弦不需要左手按，目标事件只要**没有把该弦按到别的品**，空弦就继续响；
 *   不要求目标手型里出现这个空弦落位。
 *
 * @property fromStep 源事件下标（0 基）。
 * @property fromNoteIndex 源事件里该音的 noteIndex。
 * @property toStep 目标事件下标（0 基），必须大于 [fromStep]。
 * @property toNoteIndex 目标事件里该音的 noteIndex；null 表示目标手型没有为它单独落位。
 */
data class TieLink(
    val fromStep: Int,
    val fromNoteIndex: Int,
    val toStep: Int,
    val toNoteIndex: Int? = null,
) {

    init {
        require(fromStep >= 0) { "fromStep 不能为负：$fromStep" }
        require(fromNoteIndex >= 0) { "fromNoteIndex 不能为负：$fromNoteIndex" }
        require(toStep > fromStep) { "延音目标必须晚于源事件：$fromStep → $toStep" }
        require(toNoteIndex == null || toNoteIndex >= 0) {
            "toNoteIndex 必须为非负数或 null，实际 $toNoteIndex"
        }
    }
}

/**
 * 一条按时间排序的手型序列 + 它的延音连接，是 T-0201 硬约束滤镜的输入。
 *
 * ## 结构不变式（构造时校验，违反抛 [IllegalArgumentException]）
 *
 * 1. 至少一个事件；
 * 2. `onsetMs` **严格递增**——同一时刻发声的音必须合并成一个手型（事件级约束已经在
 *    T-0104/T-0105 处理，不允许把同一时刻拆成两个 step）；
 * 3. 每条 [TieLink] 的下标合法、`fromStep < toStep`、源落位存在；给了 `toNoteIndex`
 *    时目标落位也存在，且两端 MIDI 相同；
 * 4. 同一条源音到同一个目标事件只能有一条连接（不允许重复连接）。
 *
 * ## 为什么延音端点要同音高
 *
 * 延音线（tie）按定义连接同一个音高。如果两端 MIDI 不同，那是输入/乐谱语义错误，
 * 不是「指法不可行」，所以构造时直接拒绝，而不是把它混进硬约束违反里。
 * 「同音不同弦」两端 MIDI 相同，是合法输入，由滤镜判为物理违反。
 */
data class FingerSequence(
    val steps: List<HandShapeStep>,
    val ties: List<TieLink> = emptyList(),
) {

    init {
        require(steps.isNotEmpty()) { "手型序列至少要有一个事件" }
        for (i in 1 until steps.size) {
            require(steps[i].onsetMs > steps[i - 1].onsetMs) {
                "事件必须按 onsetMs 严格递增；第 ${i} 与第 ${i + 1} 个事件的 onset " +
                    "分别是 ${steps[i - 1].onsetMs} / ${steps[i].onsetMs}。“同时发声”应合并成一个手型。"
            }
        }
        val seen = HashSet<Triple<Int, Int, Int>>()
        for (tie in ties) {
            require(tie.fromStep in steps.indices) {
                "延音源事件下标越界：${tie.fromStep}，序列长度 ${steps.size}"
            }
            require(tie.toStep in steps.indices) {
                "延音目标事件下标越界：${tie.toStep}，序列长度 ${steps.size}"
            }
            val source = steps[tie.fromStep].shape.placementFor(tie.fromNoteIndex)
                ?: throw IllegalArgumentException(
                    "延音源落位不存在：第 ${tie.fromStep + 1} 个事件的 " +
                        "${tie.fromNoteIndex} 号音",
                )
            if (tie.toNoteIndex != null) {
                val target = steps[tie.toStep].shape.placementFor(tie.toNoteIndex)
                    ?: throw IllegalArgumentException(
                        "延音目标落位不存在：第 ${tie.toStep + 1} 个事件的 " +
                            "${tie.toNoteIndex} 号音",
                    )
                require(source.candidate.soundingMidi == target.candidate.soundingMidi) {
                    "延音连接两端必须同音高：第 ${tie.fromStep + 1} 个事件的 " +
                        "${source.pitchName} 接到第 ${tie.toStep + 1} 个事件的 " +
                        "${target.pitchName}"
                }
            }
            require(seen.add(Triple(tie.fromStep, tie.fromNoteIndex, tie.toStep))) {
                "同一条延音在同一对事件间重复：${tie.fromStep} → ${tie.toStep}，音 " +
                    "${tie.fromNoteIndex}"
            }
        }
    }

    /** 事件数。 */
    val stepCount: Int get() = steps.size

    /** 是否是单事件序列（没有换把、没有延音）。 */
    val isSingleStep: Boolean get() = steps.size == 1
}

/**
 * 序列级硬约束的种类；[ruleId] 可直接映射到契约 `rule_violation.rule_id`。
 *
 * 这些全部是 `severity=error` 的硬约束：违反数必须为 0（DoD 第 1 条）。
 * 注意 7 品本身不违反 H-23，仍由 [ShiftAssessment.isLargeJump] 交给软代价提示；真正
 * 硬违反的是超过单次上限、中间又没有可落脚事件簇的 [LARGE_JUMP_NOT_SPLIT]。
 */
enum class HardConstraintKind(val ruleId: String) {
    /** 相邻手型的换把时间不够（required > 1.4 × available）。 */
    SHIFT_NOT_ENOUGH_TIME("HARD_SHIFT_NOT_ENOUGH_TIME"),

    /** 延音/保持音在目标事件里没有被继续按住（含空弦被按掉）。 */
    TIE_NOT_HELD("HARD_TIE_NOT_HELD"),

    /** 延音两端同音但换了弦（例如 3 弦 5 品 → 4 弦 10 品），物理上必须换弦。 */
    TIE_STRING_CHANGED("HARD_TIE_STRING_CHANGED"),

    /** 延音在同一根弦上换了品，原音消失。 */
    TIE_FRET_CHANGED("HARD_TIE_FRET_CHANGED"),

    /** H-23：单次换把有效品距超过上限，中间没有可落脚的事件簇可拆成两次。 */
    LARGE_JUMP_NOT_SPLIT("HARD_LARGE_JUMP_NOT_SPLIT"),
    ;
}

/**
 * 一条序列级硬约束违反。
 *
 * 下标都是 0 基；[message] 里用 1 基的「第 N 个事件」给用户看。约定：
 * - 换把违反：[stepIndex] 是目标事件，[fromStepIndex] 是源事件，[noteIndex] 为 null；
 * - 延音违反：[stepIndex] 是检测到断裂的事件（可能是中间事件），[fromStepIndex] 是延音
 *   源事件，[noteIndex] 是源音的 noteIndex。
 *
 * @property kind 违反种类（同时给出稳定 [ruleId]）。
 * @property stepIndex 检测到违反的事件（0 基）。
 * @property fromStepIndex 换把/延音的源事件；与具体事件无关时为 null。
 * @property noteIndex 涉及的源音 noteIndex；换把时为 null。
 * @property message 可解释的中文说明。
 */
data class HardConstraintViolation(
    val kind: HardConstraintKind,
    val stepIndex: Int,
    val fromStepIndex: Int? = null,
    val noteIndex: Int? = null,
    val message: String,
) {

    init {
        require(stepIndex >= 0) { "stepIndex 不能为负：$stepIndex" }
        require(fromStepIndex == null || fromStepIndex >= 0) {
            "fromStepIndex 必须为非负数或 null，实际 $fromStepIndex"
        }
        require(noteIndex == null || noteIndex >= 0) {
            "noteIndex 必须为非负数或 null，实际 $noteIndex"
        }
        require(message.isNotBlank()) { "违反说明不能为空" }
    }

    /** 契约 `rule_violation.rule_id` 的稳定码。 */
    val ruleId: String get() = kind.ruleId

    override fun toString(): String =
        "HardConstraintViolation(${kind.ruleId}, step=${stepIndex + 1}, " +
            "from=${fromStepIndex?.plus(1) ?: "-"}, note=${noteIndex ?: "-"}: $message)"
}

/**
 * 一次相邻换把的评估：时间够不够、是不是大跳。
 *
 * 时间模型来自详细方案 §7.7：
 *
 * ```
 * requiredMoveTimeMs = (90 + 22 × 移动品数) × (横按 ? 1.4 : 1.0)
 * availableMs        = nextOnset − curOnset
 * ratio              = required / available
 * ratio > 1.4        → 硬违反（物理上来不及）
 * ```
 *
 * 为什么用 onset 间隔而不是「前一个音结束到下一个音开始」的空隙：真实演奏在换把时
 * 会提前离开前一个音，让它在换把中自然衰减/被消音；用严格空隙会把所有连奏都判死。
 * 保留音会不会断由 [TieLink] 单独检查，两件事不混在一起。
 *
 * **把位 0 的归一化**：契约 `position=0` 是「开放把位」，手在 1 品附近、不是物理上的
 * 0 品。计算距离时用 `max(1, position)`，否则「开放把位 → 第 5 把位」会被算成 5 品，
 * 实际只有 4 品（1 → 5）。这是本实现相对详细方案公式的一个明确修正。
 *
 * **H-23：同一次换把不得跨越超过 [HardConstraintConfig.largeJumpFrets] 品（默认 7）**。
 * 一次转移对应相邻两个事件簇之间的一次换把；有效品距超过阈值时，中间没有可落脚的事件簇，
 * 无法拆成两次，因此是硬违反 [HardConstraintKind.LARGE_JUMP_NOT_SPLIT]。有中间事件簇时，
 * 求解器逐事件推进，每一段转移单独受这条约束检查。恰好 7 品不违反，但仍由 [isLargeJump]
 * 交给 T-0202 的换把代价加价。
 *
 * **全空弦手型不设锚点**：换把的前提是手停在某个按弦位置；源或目标手型没有任何按弦音
 * （`stops` 为空）时，左手不固定在琴颈上，没有「一次换把」可谈，H-23 不适用。否则
 * Lágrima 第 1 小节「空弦 B/E 和弦 → 第一弦 12 品旋律 E」这种正常写法会因中间没有
 * 事件簇而整曲无解（ADR-040 记录了这个反例与裁决）。
 *
 * @property fromStep 源事件（0 基）。
 * @property toStep 目标事件（0 基）。
 * @property fromPosition 源手型把位（契约定义，0 = 开放）。
 * @property toPosition 目标手型把位。
 * @property effectiveFromFret 距离计算用的有效品位（开放把位记为 1）。
 * @property effectiveToFret 目标有效品位。
 * @property fretDistance 有效品距。
 * @property availableMs 可用的 onset 间隔毫秒。
 * @property requiredMs 需要的最少换把毫秒（含横按系数）。
 * @property ratio `requiredMs / availableMs`。
 * @property maxAllowedRatio 硬违反阈值（默认 1.4）。
 * @property barreInvolved 源/目标任一手型有横按（换把乘 1.4）。
 * @property isFeasible `ratio <= maxAllowedRatio` 且未超出 H-23 品距上限。
 * @property isLargeJump `fretDistance >= largeJumpFrets`；软代价加价提示（7 品也标）。
 * @property exceedsMaxJump 有效品距 > largeJumpFrets，且源/目标手型都有按弦音
 *   （全空弦手型不设把手锚点，H-23 不适用）；H-23 硬违反。
 * @property largeJumpFrets 单次换把最大品距 / 大跳提示阈值（默认 7）。
 * @property handAnchored 源、目标手型是否都有按弦音（左手有把手锚点）；全空弦手型为
 *   false，此时 H-23 不适用。
 */
data class ShiftAssessment(
    val fromStep: Int,
    val toStep: Int,
    val fromPosition: Int,
    val toPosition: Int,
    val effectiveFromFret: Int,
    val effectiveToFret: Int,
    val fretDistance: Int,
    val availableMs: Double,
    val requiredMs: Double,
    val ratio: Double,
    val maxAllowedRatio: Double,
    val barreInvolved: Boolean,
    val isFeasible: Boolean,
    val isLargeJump: Boolean,
    val largeJumpFrets: Int,
    val exceedsMaxJump: Boolean,
    val handAnchored: Boolean,
) {

    init {
        require(fromStep >= 0) { "fromStep 不能为负：$fromStep" }
        require(toStep > fromStep) { "toStep 必须晚于 fromStep：$fromStep → $toStep" }
        require(fromPosition in 0..19) { "源把位必须在 0..19，实际 $fromPosition" }
        require(toPosition in 0..19) { "目标把位必须在 0..19，实际 $toPosition" }
        require(effectiveFromFret == max(1, fromPosition)) {
            "有效源品位必须是 max(1, position)：$effectiveFromFret"
        }
        require(effectiveToFret == max(1, toPosition)) {
            "有效目标品位必须是 max(1, position)：$effectiveToFret"
        }
        require(fretDistance == abs(effectiveToFret - effectiveFromFret)) {
            "品距与有效品位不一致：$fretDistance"
        }
        require(availableMs.isFinite() && availableMs > 0.0) {
            "可用时间必须是正有限数，实际 $availableMs"
        }
        require(requiredMs.isFinite() && requiredMs >= 0.0) {
            "需要时间必须是非负有限数，实际 $requiredMs"
        }
        require(ratio.isFinite() && ratio >= 0.0) {
            "时间比值必须是非负有限数，实际 $ratio"
        }
        require(maxAllowedRatio.isFinite() && maxAllowedRatio > 0.0) {
            "硬违反阈值必须是正有限数，实际 $maxAllowedRatio"
        }
        require(isFeasible == (ratio <= maxAllowedRatio && !exceedsMaxJump)) {
            "isFeasible 必须与 ratio/maxAllowedRatio 及 H-23 品距上限一致"
        }
        require(isLargeJump == (fretDistance >= largeJumpFrets)) {
            "isLargeJump 必须与品距/阈值一致"
        }
        require(exceedsMaxJump == (handAnchored && fretDistance > largeJumpFrets)) {
            "exceedsMaxJump 必须与 H-23 品距上限及手型锚点一致"
        }
        require(largeJumpFrets in 1..19) { "大跳阈值必须在 1..19，实际 $largeJumpFrets" }
    }

    /** 时间是否有明显余量（ratio <= 0.6，详细方案 §7.7 的「时间充裕」段）。 */
    val hasComfortableTime: Boolean get() = ratio <= 0.6

    override fun toString(): String =
        "ShiftAssessment($fromPosition → $toPosition，距 $fretDistance 品，" +
            "可用 ${formatNumber(availableMs)} ms / 需要 ${formatNumber(requiredMs)} ms，" +
            "ratio=${formatNumber(ratio)}，" +
            (if (isFeasible) "可行" else "不可行") +
            (if (barreInvolved) "，含横按" else "") +
            (if (exceedsMaxJump) "，H-23 超出单次换把上限" else "") +
            (if (isLargeJump) "，大跳提示" else "") + ")"
}

/**
 * R127：束搜索内层重复使用的换把评估草稿。
 *
 * [ShiftAssessment] 是带 17 项构造校验的公开 data class，硬书一次求解要评估约
 * 136 万次转移。那些转移是顺序执行的，不需要每次新分配一个不可变对象；这里用调用方
 * 自己的草稿接收同样的数值。只给 [HardConstraintFilter.assessTransitionInto] /
 * [SoftCostModel] 的束搜索快路使用，公开入口仍返回完整的 [ShiftAssessment]。
 */
internal class ShiftScout {
    var fromPosition: Int = 0
    var toPosition: Int = 0
    var effectiveFromFret: Int = 0
    var effectiveToFret: Int = 0
    var fretDistance: Int = 0
    var availableMs: Double = 0.0
    var requiredMs: Double = 0.0
    var ratio: Double = 0.0
    var maxAllowedRatio: Double = 0.0
    var barreInvolved: Boolean = false
    var isFeasible: Boolean = false
    var isLargeJump: Boolean = false
    var largeJumpFrets: Int = 0
    var exceedsMaxJump: Boolean = false
    var handAnchored: Boolean = false
}

/**
 * 一条延音的检查结果（可解释分项）。
 *
 * @property fromStep 源事件（0 基）。
 * @property fromNoteIndex 源音的 noteIndex。
 * @property toStep 目标事件（0 基）。
 * @property toNoteIndex 目标音的 noteIndex；null 表示目标手型没有单独落位。
 * @property held 是否保持住（如果跨多个事件，要求每个中间事件都保持）。
 * @property fingerChanged 同一弦品换了手指（手指替换）。**不是硬违反**：弦一直按着，
 *   音可以保持；但它是校对时值得提示的风险，交给软代价/UI。
 * @property detail 可解释说明。
 */
data class TieAssessment(
    val fromStep: Int,
    val fromNoteIndex: Int,
    val toStep: Int,
    val toNoteIndex: Int?,
    val held: Boolean,
    val fingerChanged: Boolean,
    val detail: String,
) {

    init {
        require(fromStep >= 0) { "fromStep 不能为负：$fromStep" }
        require(fromNoteIndex >= 0) { "fromNoteIndex 不能为负：$fromNoteIndex" }
        require(toStep > fromStep) { "toStep 必须晚于 fromStep：$fromStep → $toStep" }
        require(toNoteIndex == null || toNoteIndex >= 0) {
            "toNoteIndex 必须为非负数或 null，实际 $toNoteIndex"
        }
        require(detail.isNotBlank()) { "延音说明不能为空" }
        require(!fingerChanged || held) { "只有保持住时才能谈手指替换" }
    }

    override fun toString(): String =
        "TieAssessment(${fromStep + 1}→${toStep + 1}, note=${fromNoteIndex}, " +
            "held=$held, fingerChanged=$fingerChanged: $detail)"
}

/** 相邻两个事件（[checkTransition]）的硬约束检查结果。 */
data class TransitionCheck(
    val shift: ShiftAssessment,
    val ties: List<TieAssessment>,
    val violations: List<HardConstraintViolation>,
) {

    /** 全部硬约束满足。 */
    val isFeasible: Boolean get() = violations.isEmpty()

    /** 硬约束违反数；契约要求为 0。 */
    val violationCount: Int get() = violations.size
}

/**
 * 一条序列的硬约束检查结果。
 *
 * @property shifts 相邻事件的换把评估；单事件序列为空。
 * @property ties 每条 [TieLink] 的检查结果；没有延音为空。
 * @property violations 全部硬约束违反，按（目标事件、种类、源事件、源音）稳定排序。
 */
data class SequenceCheck(
    val shifts: List<ShiftAssessment>,
    val ties: List<TieAssessment>,
    val violations: List<HardConstraintViolation>,
) {

    /** 全部硬约束满足。 */
    val isFeasible: Boolean get() = violations.isEmpty()

    /** 硬约束违反数；契约要求为 0。 */
    val violationCount: Int get() = violations.size

    /** 大跳提示数（单次换把有效品距 >= largeJumpFrets，交给 T-0202 软代价加价；不是违反）。 */
    val largeJumpCount: Int get() = shifts.count { it.isLargeJump }

    override fun toString(): String =
        "SequenceCheck(shifts=${shifts.size}, ties=${ties.size}, " +
            "violations=$violationCount)"
}

/**
 * 序列级硬约束的参数。
 *
 * 默认值来自详细方案 §7.7（换把时间模型）。这些是初始工程值，必须用真实演奏数据/黄金集
 * 校准——详细方案自己也写明「90 毫秒基础、每品 22 毫秒是初始工程值」。
 *
 * @property shiftBaseMs 换把的固定准备时间（毫秒）。
 * @property shiftPerFretMs 每移动一品的额外时间（毫秒）。
 * @property barreShiftMultiplier 源/目标手型有横按时的时间乘数。
 * @property maxShiftRatio 硬违反阈值：`required / available > maxShiftRatio` 即物理上来不及。
 * @property largeJumpFrets 单次换把最大品距（H-23）；超过即硬违反
 *   [HardConstraintKind.LARGE_JUMP_NOT_SPLIT]，同时是软代价「大跳」提示阈值（默认 7）。
 */
data class HardConstraintConfig(
    val shiftBaseMs: Double = 90.0,
    val shiftPerFretMs: Double = 22.0,
    val barreShiftMultiplier: Double = 1.4,
    val maxShiftRatio: Double = 1.4,
    val largeJumpFrets: Int = 7,
) {

    init {
        require(shiftBaseMs.isFinite() && shiftBaseMs >= 0.0) {
            "换把基础时间必须是非负有限数：$shiftBaseMs"
        }
        require(shiftPerFretMs.isFinite() && shiftPerFretMs >= 0.0) {
            "每品时间必须是非负有限数：$shiftPerFretMs"
        }
        require(barreShiftMultiplier.isFinite() && barreShiftMultiplier >= 1.0) {
            "横按换把乘数必须是 >= 1 的有限数：$barreShiftMultiplier"
        }
        require(maxShiftRatio.isFinite() && maxShiftRatio > 0.0) {
            "硬违反阈值必须是正有限数：$maxShiftRatio"
        }
        require(largeJumpFrets in 1..19) { "大跳阈值必须在 1..19：$largeJumpFrets" }
    }
}

/** [HardConstraintFilter.filter] 中一条被拒绝的序列 + 它的检查结果。 */
data class RejectedSequence(
    val sequence: FingerSequence,
    val check: SequenceCheck,
)

/**
 * 批量过滤结果：通过 / 被拒，保持输入顺序。
 *
 * @property accepted 硬约束违反 = 0 的序列。
 * @property rejected 至少有一条硬约束违反的序列，附带可解释的 [SequenceCheck]。
 */
data class HardConstraintFilterResult(
    val accepted: List<FingerSequence>,
    val rejected: List<RejectedSequence>,
) {

    /** 输入总数。 */
    val totalCount: Int get() = accepted.size + rejected.size

    /** 通过数。 */
    val acceptedCount: Int get() = accepted.size

    /** 被拒数。 */
    val rejectedCount: Int get() = rejected.size

    /** 被拒序列里的违反总数。 */
    val totalViolationCount: Int get() = rejected.sumOf { it.check.violationCount }

    override fun toString(): String =
        "HardConstraintFilterResult(accepted=$acceptedCount, rejected=$rejectedCount, " +
            "violations=$totalViolationCount)"
}

/**
 * 序列级硬约束滤镜（T-0201）。
 *
 * ## 范围
 *
 * 单音与单个手型内的约束（音域、同弦冲突、手指数、跨度硬上限、横按一致性）已经由
 * T-0104 的 [ChordConstraints] 与 T-0105 的 [HandShape] 构造器守住；本类只做
 * **跨手型**的四条，并把它作为 T-0203 束搜索的转移剪枝。
 *
 * ## 四条硬约束
 *
 * ### 1. 换把可行性
 *
 * 相邻手型的有效把位差 + 两个 onset 的时间间隔，代入详细方案 §7.7 的换把时间模型：
 * `required = 90 + 22 × 品距`（有横按再 ×1.4），`ratio = required / available`。
 * `ratio > 1.4` 即硬违反——不是「代价高」，而是物理上来不及（例：120 BPM 的 16 分音符
 * 只有 125 ms，换 5 品需要 200 ms，ratio 1.6）。`ratio <= 1.4` 的紧张程度留给 T-0202。
 *
 * ### 2. 保留音 / 延音
 *
 * 延音线（以及任何「必须继续发声」的保持）用 [TieLink] 表示。源音是**按弦音**时，
 * 目标事件必须在同一根弦、同一品继续按住（显式落位或横按覆盖），否则延音断：
 * - 目标完全没有这个落位 → `HARD_TIE_NOT_HELD`；
 * - 同一根弦换了品 → `HARD_TIE_FRET_CHANGED`；
 * - 同音换到另一根弦 → `HARD_TIE_STRING_CHANGED`（见第 3 条）。
 *
 * 源音是**空弦**时，空弦不需要左手按：目标事件只要没有把该弦按到品位上，它就继续响；
 * 目标手型里可以没有这个空弦落位。把该弦按到任何品（包括横按）都会按掉空弦 → 违反。
 *
 * **同一弦品换手指**（例如 ⓵ 换 ⓶ 按住同一位置）不算硬违反：弦一直按着，音可以保持，
 * 这是真实的手指替换技术；但 [TieAssessment.fingerChanged] 会标出来，提示校对/软代价
 * 关注。硬性要求「同一根手指」会误杀这种合法手法。
 *
 * ### 3. 同一音的重复按法
 *
 * 延音两端同音高但不同弦（任务卡的例子：3 弦 5 品 C4 vs 4 弦 10 品 C4），物理上必须
 * 换弦/松弦再按，延音一定断 → `HARD_TIE_STRING_CHANGED`。同一根弦不同品同音（标准
 * 定弦下不可能）归到 `HARD_TIE_FRET_CHANGED`。
 *
 * ### 4. 大跳把位：H-23 硬违反
 *
 * 路线 H-23：「同一次换把不得跨越超过 7 个品；超过必须拆成两次，且中间要有可落脚的
 * 事件簇。」任务卡曾问「超过阈值标为硬性不可行还是高代价」，旧实现选了高代价；按路线
 * （技术分叉走 ADR-040）改为硬约束：
 *
 * - 一次转移 = 相邻两个事件簇之间的一次换把，没有中间事件簇可落脚；
 * - 有效品距超过 [HardConstraintConfig.largeJumpFrets]（默认 7）→
 *   [HardConstraintKind.LARGE_JUMP_NOT_SPLIT]；搜索直接剪掉这条转移，整条序列不可行；
 * - 有中间事件簇时，求解器逐事件推进，每一段转移都单独受这条约束检查，等价于「拆成
 *   两次」；中间落脚点就是那个真实的事件簇，不引入虚拟手位或契约新字段；
 * - 源或目标手型全部是空弦时，左手没有按弦锚点，H-23 不适用（见 [ShiftAssessment]）；
 * - 恰好 7 品合法，`isLargeJump` 仍交给 T-0202 的软代价加价；
 * - 7 品是演奏惯例（一个把位通常覆盖 4–5 品，跨 7 品至少跨两个把位），可通过
 *   [HardConstraintConfig.largeJumpFrets] 调整。
 *
 * ## 不做什么
 *
 * - 不检查右手（T-0204）、不做束搜索（T-0203）、不算最终加权代价（T-0202）；
 * - 不建模消音/断音/滑音/击勾弦：这些需要 `is_slide`/`slur` 语义，属于 T-0203/契约层；
 * - 不检查同一时刻的结构约束（已在 T-0104/T-0105）；
 * - 不把 `durationMs` 当成「必须按住到结束」——只有显式 [TieLink] 才要求保持。
 *
 * ## 确定性与并发
 *
 * 类无状态、纯函数；输出与输入顺序/延音链接顺序无关（内部按稳定键排序）。
 * 同输入同输出，可并发调用。
 */
class HardConstraintFilter(
    val config: HardConstraintConfig = HardConstraintConfig(),
) {

    /**
     * 检查一整条序列。
     *
     * @throws IllegalArgumentException 序列结构非法（由 [FingerSequence] 构造器保证不会
     *   发生；这里只做防御性复核）。
     */
    fun check(sequence: FingerSequence): SequenceCheck {
        val steps = sequence.steps
        val shifts = ArrayList<ShiftAssessment>(max(0, steps.size - 1))
        val shiftViolations = ArrayList<HardConstraintViolation>(max(0, steps.size - 1))
        for (i in 1 until steps.size) {
            val assessment = assessShift(steps, i - 1, i)
            shifts += assessment
            if (!assessment.isFeasible) shiftViolations += shiftViolation(assessment)
        }

        val tieViolations = ArrayList<HardConstraintViolation>(sequence.ties.size)
        val tieAssessments = ArrayList<TieAssessment>(sequence.ties.size)
        for (tie in sortedTies(sequence.ties)) {
            val result = assessTie(
                steps = steps,
                fromStep = tie.fromStep,
                fromNoteIndex = tie.fromNoteIndex,
                toStep = tie.toStep,
                toNoteIndex = tie.toNoteIndex,
            )
            tieAssessments += result.assessment
            result.violation?.let { tieViolations += it }
        }

        val violations = ArrayList<HardConstraintViolation>(
            shiftViolations.size + tieViolations.size,
        )
        violations += shiftViolations
        violations += tieViolations
        return SequenceCheck(
            shifts = shifts,
            ties = tieAssessments,
            violations = sortViolations(violations),
        )
    }

    /**
     * 检查**相邻**两个事件的转移；T-0203 在束搜索里逐转移调用它。
     *
     * 事件下标在结果里固定为 0（源）和 1（目标）。
     *
     * @throws IllegalArgumentException `to.onsetMs <= from.onsetMs`，或延音下标/音高不合法。
     */
    fun checkTransition(
        from: HandShapeStep,
        to: HandShapeStep,
        ties: List<TieHold> = emptyList(),
    ): TransitionCheck {
        require(to.onsetMs > from.onsetMs) {
            "相邻事件的 onset 必须严格递增：${from.onsetMs} → ${to.onsetMs}；" +
                "同时发声应合并成一个手型。"
        }
        val shift = assessShift(from, to, 0, 1)
        val shiftViolations = if (shift.isFeasible) emptyList() else listOf(shiftViolation(shift))
        // 束搜索里的相邻转移绝大多数没有延音：原来仍会为 `ties.sortedWith(compareBy(...))`
        // 构造比较器数组，再建 HashSet 与两个空列表；分配采样里它是最大的一项。空 ties
        // 直接返回，不改变任何字段；有延音的检查仍走下面的原路径。
        if (ties.isEmpty()) {
            return TransitionCheck(
                shift = shift,
                ties = emptyList(),
                violations = shiftViolations,
            )
        }
        val steps = listOf(from, to)

        val seenTies = HashSet<Pair<Int, Int?>>()
        for (tie in ties) {
            require(seenTies.add(tie.fromNoteIndex to tie.toNoteIndex)) {
                "同一条延音在同一个转移里重复：fromNoteIndex=${tie.fromNoteIndex}, " +
                    "toNoteIndex=${tie.toNoteIndex}"
            }
        }
        val sortedTies = ties.sortedWith(
            compareBy<TieHold>({ it.fromNoteIndex }, { it.toNoteIndex ?: -1 }),
        )
        val tieAssessments = ArrayList<TieAssessment>(sortedTies.size)
        val tieViolations = ArrayList<HardConstraintViolation>(sortedTies.size)
        for (tie in sortedTies) {
            val result = assessTie(
                steps = steps,
                fromStep = 0,
                fromNoteIndex = tie.fromNoteIndex,
                toStep = 1,
                toNoteIndex = tie.toNoteIndex,
            )
            tieAssessments += result.assessment
            result.violation?.let { tieViolations += it }
        }
        return TransitionCheck(
            shift = shift,
            ties = tieAssessments,
            violations = sortViolations(shiftViolations + tieViolations),
        )
    }

    /**
     * R124：束搜索内层每个候选转移都要建两个 HandShapeStep，仅为了让这里读
     * shape/onset。这里直接返回 [ShiftAssessment]，绕开包装对象和只用于检查的
     * [TransitionCheck]/两个空列表——束搜索只消费换把是否可行与同一份评估，
     * 不检查延音。判定与 [checkTransition] 的 `shift` 完全相同；
     * durationMs 不参与换把硬约束（见 [HandShapeStep] 的 KDoc）。
     */
    internal fun assessTransition(
        fromShape: HandShape,
        fromOnsetMs: Double,
        toShape: HandShape,
        toOnsetMs: Double,
    ): ShiftAssessment = assessShiftRaw(
        fromShape, fromOnsetMs, toShape, toOnsetMs, fromStep = 0, toStep = 1,
    )

    /**
     * R127：与 [assessTransition] 数值完全相同，但把结果写进调用方复用的 [ShiftScout]，
     * 不分配 [ShiftAssessment]、不跑它的 17 条构造校验。只用于顺序执行的束搜索内层。
     */
    internal fun assessTransitionInto(
        fromShape: HandShape,
        fromOnsetMs: Double,
        toShape: HandShape,
        toOnsetMs: Double,
        out: ShiftScout,
    ) {
        assessShiftInto(fromShape, fromOnsetMs, toShape, toOnsetMs, out)
    }

    /**
     * 批量过滤：保留硬约束违反 = 0 的序列，拒绝其余，保持输入顺序。
     *
     * 这是验收里「过滤后没有一条违反硬约束」的入口；T-0203 也可以在搜索节点上直接用
     * [checkTransition]。
     */
    fun filter(sequences: List<FingerSequence>): HardConstraintFilterResult {
        val accepted = ArrayList<FingerSequence>(sequences.size)
        val rejected = ArrayList<RejectedSequence>()
        for (sequence in sequences) {
            val result = check(sequence)
            if (result.isFeasible) {
                accepted += sequence
            } else {
                rejected += RejectedSequence(sequence, result)
            }
        }
        return HardConstraintFilterResult(accepted = accepted, rejected = rejected)
    }

    // ── 换把 ──────────────────────────────────────────────────────────────

    private fun assessShift(
        steps: List<HandShapeStep>,
        fromStep: Int,
        toStep: Int,
    ): ShiftAssessment = assessShift(steps[fromStep], steps[toStep], fromStep, toStep)

    private fun assessShift(
        from: HandShapeStep,
        to: HandShapeStep,
        fromStep: Int,
        toStep: Int,
    ): ShiftAssessment = assessShiftRaw(
        from.shape, from.onsetMs, to.shape, to.onsetMs, fromStep, toStep,
    )

    private fun assessShiftRaw(
        fromShape: HandShape,
        fromOnsetMs: Double,
        toShape: HandShape,
        toOnsetMs: Double,
        fromStep: Int,
        toStep: Int,
    ): ShiftAssessment {
        val scout = ShiftScout()
        assessShiftInto(fromShape, fromOnsetMs, toShape, toOnsetMs, scout)
        return ShiftAssessment(
            fromStep = fromStep,
            toStep = toStep,
            fromPosition = scout.fromPosition,
            toPosition = scout.toPosition,
            effectiveFromFret = scout.effectiveFromFret,
            effectiveToFret = scout.effectiveToFret,
            fretDistance = scout.fretDistance,
            availableMs = scout.availableMs,
            requiredMs = scout.requiredMs,
            ratio = scout.ratio,
            maxAllowedRatio = scout.maxAllowedRatio,
            barreInvolved = scout.barreInvolved,
            isFeasible = scout.isFeasible,
            isLargeJump = scout.isLargeJump,
            largeJumpFrets = scout.largeJumpFrets,
            exceedsMaxJump = scout.exceedsMaxJump,
            handAnchored = scout.handAnchored,
        )
    }

    private fun assessShiftInto(
        fromShape: HandShape,
        fromOnsetMs: Double,
        toShape: HandShape,
        toOnsetMs: Double,
        out: ShiftScout,
    ) {
        val available = toOnsetMs - fromOnsetMs
        require(available > 0.0) {
            "相邻事件的 onset 必须严格递增：$fromOnsetMs → $toOnsetMs"
        }
        val fromPosition = fromShape.position
        val toPosition = toShape.position
        val effectiveFrom = max(1, fromPosition)
        val effectiveTo = max(1, toPosition)
        val distance = abs(effectiveTo - effectiveFrom)
        val barreInvolved = fromShape.barre != null || toShape.barre != null
        val required = if (distance == 0) {
            0.0
        } else {
            (config.shiftBaseMs + config.shiftPerFretMs * distance) *
                (if (barreInvolved) config.barreShiftMultiplier else 1.0)
        }
        val ratio = required / available
        val anchored = fromShape.stops.isNotEmpty() && toShape.stops.isNotEmpty()
        val exceedsMaxJump = anchored && distance > config.largeJumpFrets
        out.fromPosition = fromPosition
        out.toPosition = toPosition
        out.effectiveFromFret = effectiveFrom
        out.effectiveToFret = effectiveTo
        out.fretDistance = distance
        out.availableMs = available
        out.requiredMs = required
        out.ratio = ratio
        out.maxAllowedRatio = config.maxShiftRatio
        out.barreInvolved = barreInvolved
        out.isFeasible = ratio <= config.maxShiftRatio && !exceedsMaxJump
        out.isLargeJump = distance >= config.largeJumpFrets
        out.largeJumpFrets = config.largeJumpFrets
        out.exceedsMaxJump = exceedsMaxJump
        out.handAnchored = anchored
    }

    private fun shiftViolation(shift: ShiftAssessment): HardConstraintViolation {
        val direction = if (shift.toPosition >= shift.fromPosition) "上行" else "下行"
        if (shift.exceedsMaxJump) {
            val openNote = if (shift.fromPosition == 0 || shift.toPosition == 0) {
                "（开放把位按 1 品算）"
            } else {
                ""
            }
            val message = "第 ${shift.toStep + 1} 个事件：${direction}换把 " +
                "${shift.fromPosition} → ${shift.toPosition}" +
                "$openNote，有效移动 ${shift.fretDistance} 品，超过 H-23 单次换把上限 " +
                "${shift.largeJumpFrets} 品，且中间没有可落脚的事件簇，必须拆成两次换把。"
            return HardConstraintViolation(
                kind = HardConstraintKind.LARGE_JUMP_NOT_SPLIT,
                stepIndex = shift.toStep,
                fromStepIndex = shift.fromStep,
                message = message,
            )
        }
        val barreNote = if (shift.barreInvolved) {
            "（含横按 ×${formatNumber(config.barreShiftMultiplier)}）"
        } else {
            ""
        }
        val openNote = if (shift.fromPosition == 0 || shift.toPosition == 0) {
            "（开放把位按 1 品算）"
        } else {
            ""
        }
        val message = "第 ${shift.toStep + 1} 个事件：${direction}换把 " +
            "${shift.fromPosition} → ${shift.toPosition}" +
            "$openNote，有效移动 ${shift.fretDistance} 品，" +
            "可用 ${formatNumber(shift.availableMs)} ms，需要 ${formatNumber(shift.requiredMs)} ms" +
            barreNote +
            "，比值 ${formatNumber(shift.ratio)} > ${formatNumber(shift.maxAllowedRatio)}，" +
            "时间不够，物理上来不及换把。"
        return HardConstraintViolation(
            kind = HardConstraintKind.SHIFT_NOT_ENOUGH_TIME,
            stepIndex = shift.toStep,
            fromStepIndex = shift.fromStep,
            message = message,
        )
    }

    // ── 延音 ──────────────────────────────────────────────────────────────

    /**
     * 检查一条延音连接。
     *
     * 源音是空弦时，「保持」的定义是「目标没有把该弦按掉」；源音是按弦音时，
     * 「保持」的定义是「同一根弦、同一品仍然被按着」（显式落位或横按覆盖）。
     */
    private fun assessTie(
        steps: List<HandShapeStep>,
        fromStep: Int,
        fromNoteIndex: Int,
        toStep: Int,
        toNoteIndex: Int?,
    ): TieCheckResult {
        require(fromStep in steps.indices) { "延音源事件下标越界：$fromStep" }
        require(toStep in steps.indices) { "延音目标事件下标越界：$toStep" }
        require(toStep > fromStep) { "延音目标必须晚于源事件：$fromStep → $toStep" }
        val source = steps[fromStep].shape.placementFor(fromNoteIndex)
            ?: throw IllegalArgumentException(
                "延音源落位不存在：第 ${fromStep + 1} 个事件的 $fromNoteIndex 号音",
            )
        if (toNoteIndex != null) {
            val target = steps[toStep].shape.placementFor(toNoteIndex)
                ?: throw IllegalArgumentException(
                    "延音目标落位不存在：第 ${toStep + 1} 个事件的 $toNoteIndex 号音",
                )
            require(source.candidate.soundingMidi == target.candidate.soundingMidi) {
                "延音连接两端必须同音高：${source.pitchName} vs ${target.pitchName}"
            }
        }

        var fingerChanged = false
        var changedTo: LeftFinger? = null
        for (stepIndex in fromStep + 1..toStep) {
            val step = steps[stepIndex]
            val state = holdState(step, source.stringNumber, source.fret)
            if (!isHeld(state, source.fret)) {
                val kind = tieBreakKind(step, source, state)
                val violation = tieViolation(
                    kind = kind,
                    stepIndex = stepIndex,
                    fromStep = fromStep,
                    fromNoteIndex = fromNoteIndex,
                    source = source,
                    step = step,
                )
                return TieCheckResult(
                    assessment = TieAssessment(
                        fromStep = fromStep,
                        fromNoteIndex = fromNoteIndex,
                        toStep = toStep,
                        toNoteIndex = toNoteIndex,
                        held = false,
                        fingerChanged = false,
                        detail = violation.message,
                    ),
                    violation = violation,
                )
            }
            if (source.fret > 0) {
                val holder = holdingFinger(step, source.stringNumber, source.fret)
                val original = source.finger
                if (holder != null && original != null && holder != original) {
                    if (!fingerChanged) {
                        fingerChanged = true
                        changedTo = holder
                    }
                }
            }
        }

        val detail = buildString {
            append("延音 ${fromNoteIndex + 1} 号音 ${source.pitchName}")
            append("（${source.stringNumber} 弦 ${source.fret} 品")
            source.finger?.let { append("，${it.symbol}") }
            append("）从第 ${fromStep + 1} 个事件保持到第 ${toStep + 1} 个事件。")
            if (fingerChanged) {
                append("同一弦品由 ")
                append(source.finger?.symbol ?: "空弦")
                append(" 换成 ")
                append(changedTo?.symbol ?: "另一根手指")
                append("：弦一直按着，音可以保持，这是手指替换，不算硬违反；校对时值得提示。")
            }
        }
        return TieCheckResult(
            assessment = TieAssessment(
                fromStep = fromStep,
                fromNoteIndex = fromNoteIndex,
                toStep = toStep,
                toNoteIndex = toNoteIndex,
                held = true,
                fingerChanged = fingerChanged,
                detail = detail,
            ),
            violation = null,
        )
    }

    /** 目标事件在 [stringNumber] 弦上的保持状态。 */
    private fun holdState(
        step: HandShapeStep,
        stringNumber: Int,
        fret: Int,
    ): HoldState {
        val placement = step.shape.placements.firstOrNull { it.stringNumber == stringNumber }
        if (placement != null) {
            return when {
                placement.isOpen -> if (fret == 0) HoldState.HELD_OPEN else HoldState.WRONG_FRET
                placement.fret == fret -> HoldState.HELD
                else -> HoldState.WRONG_FRET
            }
        }
        val barre = step.shape.barre
        if (barre != null && barre.covers(stringNumber)) {
            return if (barre.fret == fret) HoldState.HELD else HoldState.WRONG_FRET
        }
        return HoldState.ABSENT
    }

    /**
     * 「保持」的判定：空弦源只要求目标没有把该弦按掉；按弦源要求同一弦品仍被按着。
     */
    private fun isHeld(state: HoldState, sourceFret: Int): Boolean =
        if (sourceFret == 0) {
            state == HoldState.HELD_OPEN || state == HoldState.ABSENT
        } else {
            state == HoldState.HELD
        }

    /**
     * 保持失败时归类：
     * - 空弦被按掉 → NOT_HELD；
     * - 同弦换品/横按换品 → FRET_CHANGED；
     * - 同弦没按、但同音换到另一根弦 → STRING_CHANGED；
     * - 其余 → NOT_HELD。
     */
    private fun tieBreakKind(
        step: HandShapeStep,
        source: FingerPlacement,
        state: HoldState,
    ): HardConstraintKind = when {
        source.fret == 0 -> HardConstraintKind.TIE_NOT_HELD
        state == HoldState.WRONG_FRET -> HardConstraintKind.TIE_FRET_CHANGED
        samePitchOnOtherString(step, source) != null -> HardConstraintKind.TIE_STRING_CHANGED
        else -> HardConstraintKind.TIE_NOT_HELD
    }

    /** 目标手型里是否有一个同音高、不同弦的落位（任务卡的「同音不同弦」）。 */
    private fun samePitchOnOtherString(
        step: HandShapeStep,
        source: FingerPlacement,
    ): FingerPlacement? = step.shape.placements.firstOrNull {
        it.stringNumber != source.stringNumber &&
            it.candidate.soundingMidi == source.candidate.soundingMidi
    }

    /** 目标事件上实际按住 [stringNumber] 弦 [fret] 品的手指；没有则为 null。 */
    private fun holdingFinger(
        step: HandShapeStep,
        stringNumber: Int,
        fret: Int,
    ): LeftFinger? {
        val placement = step.shape.placements.firstOrNull { it.stringNumber == stringNumber }
        if (placement != null && !placement.isOpen && placement.fret == fret) {
            return placement.finger
        }
        val barre = step.shape.barre
        if (barre != null && barre.fret == fret && barre.covers(stringNumber)) {
            return LeftFinger.INDEX
        }
        return null
    }

    private fun tieViolation(
        kind: HardConstraintKind,
        stepIndex: Int,
        fromStep: Int,
        fromNoteIndex: Int,
        source: FingerPlacement,
        step: HandShapeStep,
    ): HardConstraintViolation {
        val where = "第 ${stepIndex + 1} 个事件"
        val message = when (kind) {
            HardConstraintKind.TIE_STRING_CHANGED -> {
                val target = samePitchOnOtherString(step, source)
                val targetText = target?.let {
                    "${it.stringNumber} 弦 ${it.fret} 品"
                } ?: "另一根弦"
                "延音 ${fromNoteIndex + 1} 号音 ${source.pitchName}：$where 把它从 " +
                    "${source.stringNumber} 弦 ${source.fret} 品换到 $targetText；" +
                    "同音不同弦，物理上必须换弦，延音会断。"
            }

            HardConstraintKind.TIE_FRET_CHANGED -> {
                val newFret = step.shape.placements
                    .firstOrNull { it.stringNumber == source.stringNumber }
                    ?.fret
                    ?: step.shape.barre
                        ?.takeIf { it.covers(source.stringNumber) }
                        ?.fret
                "延音 ${fromNoteIndex + 1} 号音 ${source.pitchName}：$where 在 " +
                    "${source.stringNumber} 弦上从 ${source.fret} 品移到 ${newFret ?: "?"} 品；" +
                    "原音消失，延音会断。"
            }

            HardConstraintKind.TIE_NOT_HELD -> {
                if (source.fret == 0) {
                    val stoppedFret = step.shape.placements
                        .firstOrNull { it.stringNumber == source.stringNumber }
                        ?.fret
                        ?: step.shape.barre
                            ?.takeIf { it.covers(source.stringNumber) }
                            ?.fret
                    if (stoppedFret != null) {
                        "延音 ${fromNoteIndex + 1} 号音 ${source.pitchName} 是 " +
                            "${source.stringNumber} 弦空弦；$where 把该弦按在 $stoppedFret 品，" +
                            "空弦被按掉，延音会断。"
                    } else {
                        "延音 ${fromNoteIndex + 1} 号音 ${source.pitchName} 是 " +
                            "${source.stringNumber} 弦空弦；$where 没有保留它，延音会断。"
                    }
                } else {
                    "延音 ${fromNoteIndex + 1} 号音 ${source.pitchName}：$where 没有继续按住 " +
                        "${source.stringNumber} 弦 ${source.fret} 品，延音会断。"
                }
            }

            else -> "延音 ${fromNoteIndex + 1} 号音 ${source.pitchName} 在 $where 断裂。"
        }
        return HardConstraintViolation(
            kind = kind,
            stepIndex = stepIndex,
            fromStepIndex = fromStep,
            noteIndex = fromNoteIndex,
            message = message,
        )
    }

    // ── 排序 / 工具 ───────────────────────────────────────────────────────

    private fun sortedTies(ties: List<TieLink>): List<TieLink> = ties.sortedWith(
        compareBy<TieLink>(
            { it.fromStep },
            { it.fromNoteIndex },
            { it.toStep },
            { it.toNoteIndex ?: -1 },
        ),
    )

    private fun sortViolations(
        violations: List<HardConstraintViolation>,
    ): List<HardConstraintViolation> = violations.sortedWith(
        compareBy<HardConstraintViolation>(
            { it.stepIndex },
            { it.kind.ordinal },
            { it.fromStepIndex ?: -1 },
            { it.noteIndex ?: -1 },
            { it.message },
        ),
    )

    private data class TieCheckResult(
        val assessment: TieAssessment,
        val violation: HardConstraintViolation?,
    )

    private enum class HoldState {
        /** 同一弦品被显式落位按住。 */
        HELD,

        /** 同一弦是空弦（只对空弦源有意义）。 */
        HELD_OPEN,

        /** 同一根弦被按到别的品（含横按在别的品）。 */
        WRONG_FRET,

        /** 目标手型没有在这根弦上放落位，也没有横按覆盖它。 */
        ABSENT,
    }

    companion object {
        /**
         * 硬约束滤镜的算法版本，供契约 `algo_version` 记录/复现。
         *
         * 只要「换把时间模型、延音保持判定、大跳阈值、输出顺序」任一定义变化，就必须升版。
         */
        const val ALGO_VERSION: String = "fingering-hard-constraints/1.0.0"
    }
}

/** 数值格式化：给用户/日志看，最多两位小数，去掉无意义的 .0。 */
private fun formatNumber(value: Double): String {
    if (!value.isFinite()) return value.toString()
    val rounded = round(value * 100.0) / 100.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        rounded.toString()
    }
}
