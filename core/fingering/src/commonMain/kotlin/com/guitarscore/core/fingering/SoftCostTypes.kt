package com.guitarscore.core.fingering

import kotlin.math.round

/**
 * T-0202「六项软代价」的稳定标识，以及它到契约 `cost_breakdown` 七键的映射。
 *
 * ## 六项 → 七键（字段名冻结，见 `contracts/schema/fingering-result.schema.json`）
 *
 * | 本模块六项 | 契约字段 | 物理含义 |
 * |---|---|---|
 * | [SHIFT] | `move` | 换把：距离 × 时间余量 |
 * | [STRETCH] | `stretch` | 伸展：T-0201 的手指对张力 |
 * | [OPEN_STRING] | `position` | 空弦偏好：开放把位 vs 按弦的取舍 |
 * | [VOICE_LEADING] | `melody` | 声部连续性：同弦/同把位优先 |
 * | [COMMON_PATTERN] | `barre` | 常用指型 + 横按物理压力 |
 * | [RETENTION] | `hold` | 保留指：少换手型 |
 *
 * 契约第七项 `righthand` 由 T-0204 右手分配负责，本模块恒为 0.0；权重表仍保留该键，
 * 保证与 `WeightTable` 的七项形状一致。
 *
 * `position` 是本映射里最容易被质疑的一项：契约把它描述为「偏离常用把位」，而空弦
 * 偏好本质上就是「要不要留在开放把位」。本模块把空弦的**省力**与**音色/控制力损失**
 * 都算进 [OPEN_STRING]，见 [SoftCostModel] 的 KDoc；不把「高把位偏好」另立一项，
 * 因为那会与 [SHIFT] 重复计费。
 *
 * @property wireName 规则文件/明细里的稳定小写名（`shift`、`open_string` …）。
 * @property contractField 契约 `cost_breakdown` 的字段名（`move`、`position` …）。
 */
enum class SoftCostItem(val wireName: String, val contractField: String) {
    /** 换把。 */
    SHIFT("shift", "move"),

    /** 伸展。 */
    STRETCH("stretch", "stretch"),

    /** 空弦偏好（含音色/控制力损失与按弦机会成本）。 */
    OPEN_STRING("open_string", "position"),

    /** 声部连续性。 */
    VOICE_LEADING("voice_leading", "melody"),

    /** 常用指型（含横按物理压力）。 */
    COMMON_PATTERN("common_pattern", "barre"),

    /** 保留指。 */
    RETENTION("retention", "hold"),
}

/**
 * 一个音在软代价语境里的声部角色。
 *
 * 角色不影响硬约束，只影响软代价的相对权重：旋律声部在换把/伸展与空弦音色上更受
 * 保护，低音与内声部让位（`docs/architecture.md`「声部优先级」）。
 *
 * T-0203 从 `core/semantic` 的声部信息填入；拿不到时用 [UNKNOWN]，代价退化为中性。
 */
enum class VoiceRole {
    /** 旋律声部。 */
    MELODY,

    /** 低音声部。 */
    BASS,

    /** 内声部。 */
    INNER,

    /** 未知（默认）：按中性系数处理。 */
    UNKNOWN,
}

/**
 * 一个事件的软代价语境：每个音的角色与「是否长音」。
 *
 * [roles] 用 `noteIndex` 下标索引；长度可以短于音数，缺省为 [VoiceRole.UNKNOWN]。
 * [longNotes] 里的 noteIndex 视为长音/需要保持的音：空弦在这种音上更容易暴露
 * 「不能揉弦、衰减快、音色不统一」的缺陷。
 *
 * 这两个字段都不参与硬约束；填错只会让代价排序变化，不会让合法指法变成非法。
 *
 * @property roles 按 noteIndex 排列的声部角色。
 * @property longNotes 长音/保持音的 noteIndex 集合。
 */
data class SoftCostEventContext(
    val roles: List<VoiceRole> = emptyList(),
    val longNotes: Set<Int> = emptySet(),
) {

    init {
        require(longNotes.all { it >= 0 }) { "长音 noteIndex 不能为负：$longNotes" }
    }

    /** 某个音的角色；越界或未填返回 [VoiceRole.UNKNOWN]。 */
    fun roleOf(noteIndex: Int): VoiceRole =
        roles.getOrNull(noteIndex) ?: VoiceRole.UNKNOWN

    /** 某个音是否被标记为长音。 */
    fun isLong(noteIndex: Int): Boolean = noteIndex in longNotes

    companion object {
        /** 空语境：所有音 UNKNOWN、都不是长音。 */
        val NONE: SoftCostEventContext = SoftCostEventContext()
    }
}

/**
 * 一条声部连接：前一个事件的 [fromNoteIndex] 号音延续/进行到后一个事件的 [toNoteIndex] 号音。
 *
 * 与 T-0201 的 [TieHold] 不同：这里表达的是**旋律线的对应关系**，不要求同音高，
 * 也不要求物理保持（延音是否成立由硬约束检查）。同一个转移里 `fromNoteIndex` 与
 * `toNoteIndex` 都必须唯一——声部拆分/合并请拆成多条独立连接，不要重复一端。
 *
 * @property fromNoteIndex 源事件的 noteIndex。
 * @property toNoteIndex 目标事件的 noteIndex。
 */
data class VoiceLink(val fromNoteIndex: Int, val toNoteIndex: Int) {

    init {
        require(fromNoteIndex >= 0) { "fromNoteIndex 不能为负：$fromNoteIndex" }
        require(toNoteIndex >= 0) { "toNoteIndex 不能为负：$toNoteIndex" }
    }
}

/** 一个转移的声部连接集合；[targetStep] 是目标事件下标（1 基于序列的第 2 个事件）。 */
data class SoftCostTransitionContext(
    val targetStep: Int,
    val voiceLinks: List<VoiceLink> = emptyList(),
) {

    init {
        require(targetStep >= 1) { "targetStep 必须是第 2 个事件及以后：$targetStep" }
    }
}

/**
 * 整条序列的软代价语境。
 *
 * [events] 与 [FingerSequence.steps] 平行（可以短，缺省空语境）；[transitions] 用
 * `targetStep` 指定每个转移的声部连接。两者都只影响代价，不改变合法性。
 *
 * @property events 每个事件的音角色/长音标记。
 * @property transitions 每个转移的声部连接。
 */
data class SoftCostSequenceContext(
    val events: List<SoftCostEventContext> = emptyList(),
    val transitions: List<SoftCostTransitionContext> = emptyList(),
) {

    init {
        val targets = transitions.map { it.targetStep }
        require(targets.distinct().size == targets.size) {
            "同一个转移不能给两份声部连接：$targets"
        }
    }

    /** 第 [index] 个事件的语境；越界返回 [SoftCostEventContext.NONE]。 */
    fun eventAt(index: Int): SoftCostEventContext =
        events.getOrNull(index) ?: SoftCostEventContext.NONE

    /** 目标事件为 [targetStep] 的声部连接；没有则空。 */
    fun linksFor(targetStep: Int): List<VoiceLink> =
        transitions.firstOrNull { it.targetStep == targetStep }?.voiceLinks.orEmpty()

    companion object {
        /** 空语境。 */
        val NONE: SoftCostSequenceContext = SoftCostSequenceContext()
    }
}

/**
 * 路线 §6.4 空弦软代价的**乐句语境**（T-0203，2026-12-16）：一对相邻事件的旋律音
 * 下标以及是否同属一个乐句。
 *
 * 与 [SoftCostEventContext] 的分工：那份语境描述**单个事件**的角色/长音，只在
 * `useVoiceContext` 打开时进入声部类软代价；本语境只服务于空弦分项，因此独立成一个
 * 可选入口——不改变其它分项在 `useVoiceContext=false` 时的默认行为。
 *
 * 三类规则（路线 §6.4 的表）：
 * 1. 旋律空弦周围（前/后一个事件的旋律音）是同弦高把位音 → 加分；
 * 2. 旋律空弦周围是相邻弦的按弦音 → 小幅减分；
 * 3. 同一乐句内相邻事件都含空弦 → 连续空弦明显减分（[samePhrase] 控制是否计入）。
 *
 * 低音空弦抵扣（`bassRelief`）、旋律与长音的音色/控制加权（`melodyExtra`、
 * `sustainedExtra`）仍由 [SoftCostEventContext] 提供、随 `useVoiceContext` 开关，
 * 不在本语境里重复实现，也不因本语境而默认打开。
 *
 * @property fromMelodyNoteIndex 前一个事件的旋律音下标（`notes` 下标）；未知为 null。
 * @property toMelodyNoteIndex 当前事件的旋律音下标；未知为 null。
 * @property samePhrase 两个事件是否同属一个乐句（连续空弦只在乐句内累计）。
 */
data class OpenStringRouteContext(
    val fromMelodyNoteIndex: Int? = null,
    val toMelodyNoteIndex: Int? = null,
    val samePhrase: Boolean = true,
) {

    init {
        require(fromMelodyNoteIndex == null || fromMelodyNoteIndex >= 0) {
            "fromMelodyNoteIndex 不能为负：$fromMelodyNoteIndex"
        }
        require(toMelodyNoteIndex == null || toMelodyNoteIndex >= 0) {
            "toMelodyNoteIndex 不能为负：$toMelodyNoteIndex"
        }
    }
}

/**
 * 一条可解释的代价明细。
 *
 * [contractKind] 直接给出契约 `cost_breakdown.details[].kind` 的七键之一；[subKind] 是
 * 本模块内部的细分（`time`、`large_jump`、`open.s1`、`retain.2` …），用来让「为什么是
 * 这个分」可以逐条追。`details` 里各项**不一定**能简单相加等于分项：低音空弦的
 * `-bass_relief` 是抵扣项，分项会被 `max(0, …)` 夹到非负。
 *
 * 坐标字段与契约 `cost_detail` 同语义：`from_position`/`to_position` 用契约把位
 * （0 = 开放把位），`from_note_index`/`to_note_index` 是事件内的音下标；T-0203 组装
 * 契约 `CostDetail` 时把 noteIndex 换成 `note_id` 即可。
 *
 * @property item 六项之一。
 * @property subKind 稳定细分名；同一次评估里排序用。
 * @property description 人话说明。
 * @property value 该条明细的代价贡献；可以是负数（例如低音空弦抵扣）。
 * @property fromPosition 源把位（契约 `position` 语义）。
 * @property toPosition 目标把位。
 * @property fromNoteIndex 源音下标。
 * @property toNoteIndex 目标音下标。
 */
data class SoftCostDetail(
    val item: SoftCostItem,
    val subKind: String,
    val description: String,
    val value: Double,
    val fromPosition: Int? = null,
    val toPosition: Int? = null,
    val fromNoteIndex: Int? = null,
    val toNoteIndex: Int? = null,
) {

    init {
        require(subKind.isNotBlank()) { "明细 subKind 不能为空" }
        require(description.isNotBlank()) { "明细说明不能为空" }
        require(value.isFinite()) { "明细值必须是有限数，实际 $value" }
        require(fromPosition == null || fromPosition in 0..19) {
            "fromPosition 必须在 0..19，实际 $fromPosition"
        }
        require(toPosition == null || toPosition in 0..19) {
            "toPosition 必须在 0..19，实际 $toPosition"
        }
        require(fromNoteIndex == null || fromNoteIndex >= 0) {
            "fromNoteIndex 必须为非负数或 null，实际 $fromNoteIndex"
        }
        require(toNoteIndex == null || toNoteIndex >= 0) {
            "toNoteIndex 必须为非负数或 null，实际 $toNoteIndex"
        }
    }

    /** 契约 `cost_detail.kind` 的取值。 */
    val contractKind: String get() = item.contractField

    override fun toString(): String = buildString {
        append('[')
        append(item.wireName)
        append('/')
        append(subKind)
        append("] ")
        append(description)
        append(" = ")
        append(formatCost(value))
    }
}

/**
 * 六项**原始**代价（未乘权重），每项非负、有限。
 *
 * 单位是「代价点」：伸展项沿用 T-0201 的张力点（超出舒适 1 品、相邻弦、1.0 权重的手指对
 * = 1.0 点），其余五项都在同一量级附近。乘权重前的绝对值没有绝对物理意义，**相对大小**
 * 才有；权重表与 `rules/` 一起定义最终排序。
 *
 * `details` 按 [SoftCostItem] 顺序、`subKind`、音下标稳定排序；浮点累加也按这个固定
 * 顺序，保证同输入同输出。
 *
 * @property shift 换把代价。
 * @property stretch 伸展代价。
 * @property openString 空弦偏好代价。
 * @property voiceLeading 声部连续性代价。
 * @property commonPattern 常用指型代价（含横按物理压力）。
 * @property retention 保留指代价。
 * @property details 可解释明细。
 */
data class SoftCostBreakdown(
    val shift: Double = 0.0,
    val stretch: Double = 0.0,
    val openString: Double = 0.0,
    val voiceLeading: Double = 0.0,
    val commonPattern: Double = 0.0,
    val retention: Double = 0.0,
    val details: List<SoftCostDetail> = emptyList(),
) {

    init {
        require(shift.isFinite() && shift >= 0.0) { "换把代价必须是非负有限数：$shift" }
        require(stretch.isFinite() && stretch >= 0.0) { "伸展代价必须是非负有限数：$stretch" }
        require(openString.isFinite() && openString >= 0.0) {
            "空弦偏好代价必须是非负有限数：$openString"
        }
        require(voiceLeading.isFinite() && voiceLeading >= 0.0) {
            "声部连续性代价必须是非负有限数：$voiceLeading"
        }
        require(commonPattern.isFinite() && commonPattern >= 0.0) {
            "常用指型代价必须是非负有限数：$commonPattern"
        }
        require(retention.isFinite() && retention >= 0.0) {
            "保留指代价必须是非负有限数：$retention"
        }
    }

    /** 按六项取原始值。 */
    operator fun get(item: SoftCostItem): Double = when (item) {
        SoftCostItem.SHIFT -> shift
        SoftCostItem.STRETCH -> stretch
        SoftCostItem.OPEN_STRING -> openString
        SoftCostItem.VOICE_LEADING -> voiceLeading
        SoftCostItem.COMMON_PATTERN -> commonPattern
        SoftCostItem.RETENTION -> retention
    }

    /** 六项原始值之和；只用于展示/自检，**不是**最终 `total_cost`。 */
    val rawTotal: Double
        get() = shift + stretch + openString + voiceLeading + commonPattern + retention

    /**
     * 乘权重，投影成契约 `cost_breakdown` 的七键形状。
     *
     * 求和顺序固定为 `move + stretch + hold + melody + righthand + barre + position`，
     * 与契约字段的书写顺序一致。
     */
    fun weighted(weights: FingeringCostWeights): FingeringCostBreakdown =
        FingeringCostBreakdown(
            move = weights.shift * shift,
            stretch = weights.stretch * stretch,
            hold = weights.retention * retention,
            melody = weights.voiceLeading * voiceLeading,
            righthand = 0.0,
            barre = weights.commonPattern * commonPattern,
            position = weights.openString * openString,
            details = details,
        )

    override fun toString(): String =
        "SoftCost(shift=${formatCost(shift)}, stretch=${formatCost(stretch)}, " +
            "open=${formatCost(openString)}, voice=${formatCost(voiceLeading)}, " +
            "pattern=${formatCost(commonPattern)}, retention=${formatCost(retention)})"
}

/**
 * 加权后的六项，字段名与契约 `cost_breakdown` **逐字对齐**：
 * `move / stretch / hold / melody / righthand / barre / position`，外加 `details`。
 *
 * 不直接复用 `contracts/` 的 `CostBreakdown`，是因为契约 DTO 的 `details` 用 `note_id`
 * 字符串，而本模块只有事件内 `noteIndex`；T-0203 组装最终结果时再做一次
 * `noteIndex → note_id` 投影，避免在算法层伪造 id。
 *
 * [righthand] 恒为 0.0：右手分配是 T-0204，本模块不猜。
 *
 * @property move 契约 `move`：换把。
 * @property stretch 契约 `stretch`：伸展。
 * @property hold 契约 `hold`：保留指。
 * @property melody 契约 `melody`：声部连续性。
 * @property righthand 契约 `righthand`：恒 0（留给 T-0204）。
 * @property barre 契约 `barre`：常用指型 + 横按。
 * @property position 契约 `position`：空弦/开放把位偏好。
 * @property details 可解释明细。
 */
data class FingeringCostBreakdown(
    val move: Double,
    val stretch: Double,
    val hold: Double,
    val melody: Double,
    val righthand: Double,
    val barre: Double,
    val position: Double,
    val details: List<SoftCostDetail> = emptyList(),
) {

    init {
        require(move.isFinite() && move >= 0.0) { "move 必须是非负有限数：$move" }
        require(stretch.isFinite() && stretch >= 0.0) { "stretch 必须是非负有限数：$stretch" }
        require(hold.isFinite() && hold >= 0.0) { "hold 必须是非负有限数：$hold" }
        require(melody.isFinite() && melody >= 0.0) { "melody 必须是非负有限数：$melody" }
        require(righthand.isFinite() && righthand >= 0.0) {
            "righthand 必须是非负有限数：$righthand"
        }
        require(barre.isFinite() && barre >= 0.0) { "barre 必须是非负有限数：$barre" }
        require(position.isFinite() && position >= 0.0) {
            "position 必须是非负有限数：$position"
        }
        require(total.isFinite()) { "total 必须是有限数：$total" }
    }

    /** 七项之和；求和顺序固定，保证浮点结果可复现。 */
    val total: Double
        get() = move + stretch + hold + melody + righthand + barre + position

    override fun toString(): String =
        "FingeringCost(move=${formatCost(move)}, stretch=${formatCost(stretch)}, " +
            "hold=${formatCost(hold)}, melody=${formatCost(melody)}, " +
            "righthand=${formatCost(righthand)}, barre=${formatCost(barre)}, " +
            "position=${formatCost(position)}, total=${formatCost(total)})"
}

/**
 * 一次评估的「原始 + 加权」结果。
 *
 * T-0203 做束搜索排序时用 [weighted] 的 [FingeringCostBreakdown.total]；展示「为什么」
 * 时用 [raw] 的六项与 [details]。
 */
data class SoftCostEvaluation(
    val raw: SoftCostBreakdown,
    val weighted: FingeringCostBreakdown,
) {
    init {
        require(raw.details === weighted.details || raw.details == weighted.details) {
            "原始与加权明细必须一致"
        }
    }

    /** 加权总分；排序用。 */
    val total: Double get() = weighted.total
}

/** 序列里第 [stepIndex] 个事件的评估结果（转移项归到目标事件）。 */
data class SoftCostSequenceStep(
    val stepIndex: Int,
    val evaluation: SoftCostEvaluation,
) {
    init {
        require(stepIndex >= 0) { "stepIndex 不能为负：$stepIndex" }
    }
}

/**
 * 整条手型序列的软代价。
 *
 * [steps] 的第 0 项只含静态三项；第 i 项含静态三项 + 从第 i-1 项到第 i 项的
 * 换把/声部/保留指。聚合时按 [steps] 顺序逐项累加，累加顺序固定。
 *
 * @property steps 每个事件的评估。
 * @property raw 六项原始值之和。
 * @property weighted 七键加权值之和。
 * @property rulesVersion 规则文件版本，供 `algo_version` 复现。
 * @property isFallback 是否因为配置缺失/非法而用了内置默认。
 * @property fallbackReason 回退原因；[isFallback] 为 false 时为 null。
 */
data class SoftCostSequence(
    val steps: List<SoftCostSequenceStep>,
    val raw: SoftCostBreakdown,
    val weighted: FingeringCostBreakdown,
    val rulesVersion: String,
    val isFallback: Boolean,
    val fallbackReason: String?,
) {
    init {
        require(steps.isNotEmpty()) { "序列软代价至少要有一个事件" }
        require(steps.map { it.stepIndex } == steps.indices.toList()) {
            "步骤下标必须是从 0 开始的连续序列：${steps.map { it.stepIndex }}"
        }
        require(rulesVersion.isNotBlank()) { "规则版本不能为空" }
        require(isFallback == (fallbackReason != null)) {
            "isFallback 与 fallbackReason 必须一致"
        }
    }

    /** 加权总分。 */
    val total: Double get() = weighted.total
}

// ── 展示用的确定性数字格式 ────────────────────────────────────────────────

/**
 * 把代价数字按千分位截断展示（不是计算的一部分）。
 *
 * 不用 `String.format`：它是 JVM 专属，KMP commonMain 没有。`round` 来自
 * `kotlin.math`，各平台一致。
 */
internal fun formatCost(value: Double): String {
    val rounded = round(value * 1000.0) / 1000.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        rounded.toString()
    }
}
