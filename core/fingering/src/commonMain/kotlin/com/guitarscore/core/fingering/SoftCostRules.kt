package com.guitarscore.core.fingering

import kotlin.math.abs

/**
 * 六项软代价的权重（非负、总和 1.0）。
 *
 * ## 为什么字段名是六个物理项而不是契约七键
 *
 * 任务要求「六项」权重可标定；契约 `WeightTable` 是七项（多一个右手）。本类用六个
 * 物理项命名，再由 [SoftCostBreakdown.weighted] 投影成契约七键：
 *
 * ```
 * move     = shift
 * stretch  = stretch
 * hold     = retention
 * melody   = voiceLeading
 * barre    = commonPattern
 * position = openString
 * righthand = 0.0（T-0204 负责）
 * ```
 *
 * 这样规则文件里读到的是「换把 0.18」而不是「move 0.18」，评审能直接对上物理含义；
 * 契约投影在唯一的 [SoftCostBreakdown.weighted] 里完成，不会出现两套权重。
 *
 * ## 和不为 1.0 为什么整表回退
 *
 * 契约 `KnowledgeBase.md` 规定「七项权重非负、默认和为 1.0；任一项缺失时整表回退，
 * 不做部分默认 + 部分新值」。本类照此执行：**改一项权重必须同时调另一项保持总和
 * 1.0**，否则加载器回退内置默认并给出原因。这不是刁难，是防止「只改一个数就以为
 * 标定过了」。
 *
 * @property shift 换把权重。
 * @property stretch 伸展权重。
 * @property openString 空弦偏好权重（投影到契约 `position`）。
 * @property voiceLeading 声部连续性权重（投影到契约 `melody`）。
 * @property commonPattern 常用指型权重（投影到契约 `barre`）。
 * @property retention 保留指权重（投影到契约 `hold`）。
 * @property righthand 右手权重，预留给 T-0204；本版规则要求 0.0。
 */
data class FingeringCostWeights(
    val shift: Double,
    val stretch: Double,
    val openString: Double,
    val voiceLeading: Double,
    val commonPattern: Double,
    val retention: Double,
    val righthand: Double,
) {

    init {
        require(shift.isFinite() && shift >= 0.0) { "换把权重必须是非负有限数：$shift" }
        require(stretch.isFinite() && stretch >= 0.0) { "伸展权重必须是非负有限数：$stretch" }
        require(openString.isFinite() && openString >= 0.0) {
            "空弦偏好权重必须是非负有限数：$openString"
        }
        require(voiceLeading.isFinite() && voiceLeading >= 0.0) {
            "声部连续性权重必须是非负有限数：$voiceLeading"
        }
        require(commonPattern.isFinite() && commonPattern >= 0.0) {
            "常用指型权重必须是非负有限数：$commonPattern"
        }
        require(retention.isFinite() && retention >= 0.0) {
            "保留指权重必须是非负有限数：$retention"
        }
        require(righthand.isFinite() && righthand >= 0.0) {
            "右手权重必须是非负有限数：$righthand"
        }
        require(abs(sum - REQUIRED_SUM) <= SUM_TOLERANCE) {
            "七项权重之和必须是 1.0（±$SUM_TOLERANCE），实际 $sum；" +
                "改一项权重时必须同时调整另一项，否则整表回退内置默认。"
        }
    }

    /** 七项之和。 */
    val sum: Double
        get() = shift + stretch + openString + voiceLeading + commonPattern + retention + righthand

    /** 按六项取权重。 */
    fun weightOf(item: SoftCostItem): Double = when (item) {
        SoftCostItem.SHIFT -> shift
        SoftCostItem.STRETCH -> stretch
        SoftCostItem.OPEN_STRING -> openString
        SoftCostItem.VOICE_LEADING -> voiceLeading
        SoftCostItem.COMMON_PATTERN -> commonPattern
        SoftCostItem.RETENTION -> retention
    }

    companion object {
        /** 契约要求的权重和。 */
        const val REQUIRED_SUM: Double = 1.0

        /** 浮点比较容差（契约说 1e-9；十进制解析后通常精确落到 1.0）。 */
        const val SUM_TOLERANCE: Double = 1e-9

        /**
         * 规则文件里的七键名，用于加载器做「缺一项就整表回退」的检查。
         *
         * 顺序与契约 `FingeringWeights` 一致；加载器只按名字取值，不依赖顺序。
         */
        val WIRE_KEYS: List<String> = listOf(
            "shift",
            "stretch",
            "open_string",
            "voice_leading",
            "common_pattern",
            "retention",
            "righthand",
        )
    }
}

/**
 * 换把代价参数。
 *
 * ## 两层彼此独立（T-0202 返工）
 *
 * - [basePositionCost]：**换把位本身的基础成本**，按 T-0201 的有效品距线性计费，每次转移
 *   恒定生效，**不依赖声部匹配（`VoiceLink`）**。
 *   演奏依据：左手整体移动要抬指、挪拇指、重新落点，会带来音色断层与失误风险——即使时间
 *   充裕，换把也不是免费的。旧模型只在调用方提供 `VoiceLink` 时才计换把位成本，而
 *   `LinearTimeline` 是单声部（`voice_index` 全 0），给不出可靠声部匹配，结果换把零成本，
 *   搜索用大量小幅换位代替保持手型。
 * - [freeRatio]/[ratioExponent]/[ratioScale]：T-0201 的 `requiredMs / availableMs` 时间项，
 *   只在 `ratio > freeRatio` 时增长。它衡量「这次换把来不来得及」，不衡量「值不值得换」。
 * - [largeJumpExtra]：T-0201 标为大跳（默认 >= 7 品）时按超出品数再加一笔，衡量跨两个
 *   以上把位时的引导指/落点风险。
 *
 * 所以一次换把的总代价 = 基础项（自身有多贵）+ 时间项（这次有多赶）+ 大跳项。
 *
 * @property basePositionCost 每移动一品的基础换把代价。
 */
data class ShiftCostParameters(
    /** ratio 低于它视为「时间充裕」，时间项不计。 */
    val freeRatio: Double,
    /** ratio 超出部分的上凸指数；1.5 让临界区平滑、大紧张区陡增。 */
    val ratioExponent: Double,
    /** ratio 项的缩放。 */
    val ratioScale: Double,
    /** 大跳每超出一品的额外代价。 */
    val largeJumpExtra: Double,
    /** 每移动一品的基础换把代价（不依赖 VoiceLink，恒定计费）。 */
    val basePositionCost: Double,
) {

    init {
        require(freeRatio.isFinite() && freeRatio >= 0.0) {
            "free_ratio 必须是非负有限数：$freeRatio"
        }
        require(ratioExponent.isFinite() && ratioExponent > 0.0) {
            "ratio_exponent 必须是正有限数：$ratioExponent"
        }
        require(ratioScale.isFinite() && ratioScale >= 0.0) {
            "ratio_scale 必须是非负有限数：$ratioScale"
        }
        require(largeJumpExtra.isFinite() && largeJumpExtra >= 0.0) {
            "large_jump_extra 必须是非负有限数：$largeJumpExtra"
        }
        require(basePositionCost.isFinite() && basePositionCost >= 0.0) {
            "base_position_cost 必须是非负有限数：$basePositionCost"
        }
    }
}

/** 伸展代价参数。 */
data class StretchCostParameters(
    /** 直接乘在 T-0201 `TensionModel.stretchCost` 上的缩放。 */
    val scale: Double,
) {

    init {
        require(scale.isFinite() && scale >= 0.0) { "stretch.scale 必须是非负有限数：$scale" }
    }
}

/**
 * 空弦偏好参数。
 *
 * ## 方向：同音替代上空弦**默认严格优于按弦**（T-0202 返工）
 *
 * 古典吉他里空弦是常态：不占左手、共鸣好、换把少，分解和弦/琶音里更明显。旧模型把空弦
 * 的「音色 + 控制力」罚分（0.23~0.29）压得比「该用空弦却按弦」的机会成本（0.20）还高，
 * 于是系统性倾向「能按就不空」——方向反了。
 *
 * 新模型保证**中性的空弦代价严格低于按弦机会成本**：
 * `timbre + control + treble <= stopped_opportunity`，短旋律音也一样（再加上 `melody_extra`
 * 仍低于机会成本）。只有明确的音乐理由才允许按弦反超：
 * - **需要揉弦/保持的旋律长音**：`sustained_extra` 把空弦代价抬到机会成本之上，同时
 *   `melody_stop_justification` 给这种按弦打折；
 * - **高音区/长音的音色统一**：`treble_extra` 与 `melody_extra` 抬高空弦代价。
 *
 * ## 三个方向的分项
 *
 * - 弹空弦：`timbre + control + 高音弦 + 旋律 + 长音 − 低音抵扣`，事件合计夹到非负
 *   （路线 §6.4 的乐句语境加分/减分另计，见 `OpenStringRouteContext`）；
 * - 该弹空弦却按弦：`stopped_opportunity`（旋律**长音**上为音色/揉弦而按弦时乘
 *   `melody_stop_justification` 减免）；
 * - 前一个事件空弦、后一个事件把同一根弦按掉：`string_reuse_damping`（必须消音）。
 */
data class OpenStringCostParameters(
    /** 空弦音色与按弦不统一的固定代价（空弦更薄、更「钟声」，少一点厚度）。 */
    val timbrePenalty: Double,
    /** 空弦不能揉弦/控制力弱的固定代价（短音上几乎可忽略）。 */
    val controlPenalty: Double,
    /** 旋律声部用空弦的额外音色代价（乐句音色统一的轻微损失）。 */
    val melodyExtra: Double,
    /** 长音用空弦的额外代价（不能揉弦、衰减快、无法再塑形）。 */
    val sustainedExtra: Double,
    /** 低音声部用空弦的抵扣（空弦低音是古典吉他常用共鸣，长低音尤其好）。 */
    val bassRelief: Double,
    /** 高音弦（1..[trebleMaxString]）空弦的额外音色代价（高音空弦偏亮偏薄）。 */
    val trebleExtra: Double,
    /** 「高音弦」的最高弦号；3 表示 1/2/3 弦。 */
    val trebleMaxString: Int,
    /**
     * 该弹空弦却按弦的机会成本。
     *
     * 必须严格大于**中性**空弦代价（`timbre + control + treble`），否则模型又会「能按就不空」。
     */
    val stoppedOpportunity: Double,
    /** 旋律**长音**为揉弦/音色而按弦时，机会成本的折扣（0..1；1 = 不打折）。 */
    val melodyStopJustification: Double,
    /** 前事件空弦、后事件按掉同弦时的消音代价。 */
    val stringReuseDamping: Double,
    /**
     * 路线 §6.4：旋律空弦周围是同弦高把位音时的**加分**（从空弦代价里减去）。
     *
     * 「周围」= 前或后一个事件的旋律音（阶段 B 重建），同弦且按在
     * `>= [highPositionFret]` 品：换到空弦反而音色更亮。默认 0 = 关闭（旧行为）。
     */
    val sameStringHighNeighborBonus: Double = 0.0,
    /** 路线 §6.4：旋律空弦周围是相邻弦按弦音时的小幅减分（音色跳变）。 */
    val adjacentStringPenalty: Double = 0.0,
    /** 路线 §6.4：同一乐句内相邻事件都含空弦时的明显减分（失去音色控制）。 */
    val consecutiveOpenPenalty: Double = 0.0,
    /** 路线 §6.4：「高把位」的起始品；同弦邻居从这一品起才触发加分。 */
    val highPositionFret: Int = 5,
) {

    init {
        require(timbrePenalty.isFinite() && timbrePenalty >= 0.0) {
            "timbre_penalty 必须是非负有限数：$timbrePenalty"
        }
        require(controlPenalty.isFinite() && controlPenalty >= 0.0) {
            "control_penalty 必须是非负有限数：$controlPenalty"
        }
        require(melodyExtra.isFinite() && melodyExtra >= 0.0) {
            "melody_extra 必须是非负有限数：$melodyExtra"
        }
        require(sustainedExtra.isFinite() && sustainedExtra >= 0.0) {
            "sustained_extra 必须是非负有限数：$sustainedExtra"
        }
        require(bassRelief.isFinite() && bassRelief >= 0.0) {
            "bass_relief 必须是非负有限数：$bassRelief"
        }
        require(trebleExtra.isFinite() && trebleExtra >= 0.0) {
            "treble_extra 必须是非负有限数：$trebleExtra"
        }
        require(trebleMaxString in 1..6) { "treble_max_string 必须在 1..6：$trebleMaxString" }
        require(stoppedOpportunity.isFinite() && stoppedOpportunity >= 0.0) {
            "stopped_opportunity 必须是非负有限数：$stoppedOpportunity"
        }
        require(
            melodyStopJustification.isFinite() &&
                melodyStopJustification in 0.0..1.0
        ) { "melody_stop_justification 必须在 0..1：$melodyStopJustification" }
        require(stringReuseDamping.isFinite() && stringReuseDamping >= 0.0) {
            "string_reuse_damping 必须是非负有限数：$stringReuseDamping"
        }
        require(
            sameStringHighNeighborBonus.isFinite() && sameStringHighNeighborBonus >= 0.0,
        ) { "same_string_high_neighbor_bonus 必须是非负有限数：$sameStringHighNeighborBonus" }
        require(adjacentStringPenalty.isFinite() && adjacentStringPenalty >= 0.0) {
            "adjacent_string_penalty 必须是非负有限数：$adjacentStringPenalty"
        }
        require(consecutiveOpenPenalty.isFinite() && consecutiveOpenPenalty >= 0.0) {
            "consecutive_open_penalty 必须是非负有限数：$consecutiveOpenPenalty"
        }
        require(highPositionFret in 1..19) {
            "high_position_fret 必须在 1..19：$highPositionFret"
        }
    }
}

/** 常用指型参数。 */
data class CommonPatternCostParameters(
    /** 横按物理压力（T-0201 `barreCost`）的缩放。 */
    val barreScale: Double,
    /** 命中标准指型的固定代价（通常很小，表示「仍然要摆一次手」）。 */
    val knownPatternCost: Double,
    /** 未命中标准指型的代价；必须 >= [knownPatternCost]。 */
    val unknownPatternCost: Double,
) {

    init {
        require(barreScale.isFinite() && barreScale >= 0.0) {
            "barre_scale 必须是非负有限数：$barreScale"
        }
        require(knownPatternCost.isFinite() && knownPatternCost >= 0.0) {
            "known_pattern_cost 必须是非负有限数：$knownPatternCost"
        }
        require(unknownPatternCost.isFinite() && unknownPatternCost >= 0.0) {
            "unknown_pattern_cost 必须是非负有限数：$unknownPatternCost"
        }
        require(knownPatternCost <= unknownPatternCost) {
            "known_pattern_cost（$knownPatternCost）不得大于 unknown_pattern_cost" +
                "（$unknownPatternCost）：常用指型必须更便宜，否则这条规则自相矛盾。"
        }
    }
}

/**
 * 保留指参数。
 *
 * ## 严格序：保持 < 同指移动 < 松开再按（T-0202 返工）
 *
 * 演奏依据：手指留在弦上是零动作；同一个手指在原地换弦/换品仍然保持手型框架，比
 * 「松开一根、再让另一根手指去找新落点」更稳、更不容易断连奏。旧模型里
 * `per_move(0.20) > per_release + per_new_press(0.20)`，于是「换一根手指」比「同指移动」
 * 便宜，模型学会用手指「走路」，而不是保持和弦握把。
 *
 * 要求同时满足：
 * - `per_move > 0`，因此保持（0）严格便宜于移动；
 * - **同一把位内的局部移动**严格便宜于 `per_release + per_new_press`：
 *   相邻弦 + 1 品 = `per_move + per_fret_move + per_string_move`；
 *   同弦 + 3 品 = `per_move + 3 × per_fret_move`；
 * - 跨两根以上弦、或跨 4 品以上的同指移动可以比换手指更贵：那不是局部动作，而是
 *   换手位/够弦，手型已经变了，换一根手指反而更自然（「除非有物理理由」）。
 */
data class RetentionCostParameters(
    /** 一根手指从手型里撤掉的代价。 */
    val perRelease: Double,
    /** 一根手指在两手型里都用到、但必须移动的固定代价。 */
    val perMove: Double,
    /** 移动时每多跨一品的额外代价。 */
    val perFretMove: Double,
    /** 移动时每多跨一根弦的额外代价（跨弦比顺弦移动更容易碰到邻弦）。 */
    val perStringMove: Double,
    /** 新手型里新按下一根手指的代价（找新落点、重新配平手型）。 */
    val perNewPress: Double,
) {

    init {
        require(perRelease.isFinite() && perRelease >= 0.0) {
            "per_release 必须是非负有限数：$perRelease"
        }
        require(perMove.isFinite() && perMove >= 0.0) {
            "per_move 必须是非负有限数：$perMove"
        }
        require(perFretMove.isFinite() && perFretMove >= 0.0) {
            "per_fret_move 必须是非负有限数：$perFretMove"
        }
        require(perStringMove.isFinite() && perStringMove >= 0.0) {
            "per_string_move 必须是非负有限数：$perStringMove"
        }
        require(perNewPress.isFinite() && perNewPress >= 0.0) {
            "per_new_press 必须是非负有限数：$perNewPress"
        }
    }
}

/**
 * 声部连续性参数。**只管声部线本身的连续，不再计换把位成本**（T-0202 返工）。
 *
 * 依据：换把是左手整体的动作，成本来自距离与落点风险，跟「这条旋律从哪个音进行到哪个音」
 * 无关；把它挂在 `VoiceLink` 上会让单声部时间轴（`LinearTimeline` 的 `voice_index` 全 0）
 * 完全拿不到这项成本。换把位成本已移到 [ShiftCostParameters.basePositionCost] 恒定计费。
 *
 * [perPositionChange] 是旧字段：v1.0.0 的规则文件仍会解析它，但**不再参与任何代价计算**，
 * 只为兼容旧配置而保留；下一版规则删除。
 */
data class VoiceLeadingCostParameters(
    /** 同一旋律线每换一根弦的代价。 */
    val perStringChange: Double,
    /**
     * 已停用：旧模型里「转移时换一品的代价」。
     *
     * T-0202 返工后换把位成本由 [ShiftCostParameters.basePositionCost] 无条件计费，
     * 本字段不再被读取。保留只是为了继续解析 v1.0.0 规则文件。
     */
    @Suppress("unused")
    val perPositionChange: Double,
    /** 旋律声部的系数（最受保护）。 */
    val melodyFactor: Double,
    /** 低音声部的系数（让位）。 */
    val bassFactor: Double,
    /** 内声部系数。 */
    val innerFactor: Double,
    /** 角色未知时的中性系数。 */
    val unknownFactor: Double,
) {

    init {
        require(perStringChange.isFinite() && perStringChange >= 0.0) {
            "per_string_change 必须是非负有限数：$perStringChange"
        }
        require(perPositionChange.isFinite() && perPositionChange >= 0.0) {
            "per_position_change 必须是非负有限数：$perPositionChange"
        }
        require(melodyFactor.isFinite() && melodyFactor >= 0.0) {
            "melody_factor 必须是非负有限数：$melodyFactor"
        }
        require(bassFactor.isFinite() && bassFactor >= 0.0) {
            "bass_factor 必须是非负有限数：$bassFactor"
        }
        require(innerFactor.isFinite() && innerFactor >= 0.0) {
            "inner_factor 必须是非负有限数：$innerFactor"
        }
        require(unknownFactor.isFinite() && unknownFactor >= 0.0) {
            "unknown_factor 必须是非负有限数：$unknownFactor"
        }
    }
}

/**
 * 一个标准指型：一组按弦位置 + 一组必须发声的空弦。
 *
 * ## 为什么用「弦 × 品」的精确集合
 *
 * 常用指型是**物理形状**，不是和弦名：C 大调开放和弦可以是 `x32010`，也可以是省略
 * 5 弦的变体；本版只登记最常见的完整形状，其它变体算「未命中」，代价更高而不是
 * 假装认识。这样规则文件可以逐条审阅，不会出现「和弦名对上了但指法不一样」的误判。
 *
 * ## 不比较手指编号
 *
 * 同一个 C 大三和弦，有人用 3-2-0-1-0，有人用 4-3-0-2-0；两者都是常用指型。匹配只
 * 看「哪根弦按在哪个品、哪些弦空弦」，手指编号由 T-0105 的枚举决定，不参与匹配。
 *
 * @property name 人话名称，例如「C 大调开放和弦」。
 * @property stops 按弦位置；构造时按弦号升序规范化。
 * @property openStrings 必须发声的空弦弦号，升序、去重。
 */
data class FingeringPattern(
    val name: String,
    val stops: List<PatternStop>,
    val openStrings: List<Int>,
) {

    init {
        require(name.isNotBlank()) { "标准指型必须有名字" }
        require(stops.isNotEmpty() || openStrings.isNotEmpty()) {
            "标准指型至少要有一个音：$name"
        }
        val stopStrings = stops.map { it.stringNumber }
        require(stopStrings.distinct().size == stopStrings.size) {
            "标准指型的按弦弦号不能重复：$name $stopStrings"
        }
        require(openStrings.distinct().size == openStrings.size) {
            "标准指型的空弦不能重复：$name $openStrings"
        }
        require(openStrings.all { it in 1..6 }) {
            "标准指型的空弦弦号必须在 1..6：$name $openStrings"
        }
        require(openStrings == openStrings.sorted()) {
            "标准指型的空弦必须升序：$name $openStrings"
        }
        require(stopStrings.none { it in openStrings }) {
            "同一根弦不能既按弦又空弦：$name"
        }
    }

    /** 稳定签名；同一形状重复登记两次会得到同一个签名。 */
    val signature: String = patternSignature(
        stops = stops.map { it.stringNumber to it.fret },
        openStrings = openStrings,
    )

    /** 这个形状用到几个音。 */
    val noteCount: Int get() = stops.size + openStrings.size

    override fun toString(): String =
        "FingeringPattern($name: 按 " +
            stops.joinToString(" ") { "${it.stringNumber}:${it.fret}" } +
            (if (openStrings.isEmpty()) "" else "，空弦 ${openStrings.joinToString("/")}") +
            ")"
}

/** 标准指型里的一个按弦位置：弦号 1..6、品位 1..19。 */
data class PatternStop(val stringNumber: Int, val fret: Int) {

    init {
        require(stringNumber in 1..6) { "按弦弦号必须在 1..6：$stringNumber" }
        require(fret in 1..19) { "按弦品位必须在 1..19（0 品是空弦，应写进 open_strings）：$fret" }
    }
}

/**
 * 计算标准指型签名的唯一实现。
 *
 * 输入按「弦号、品」和「空弦弦号」规范化，因此 [FingeringPattern] 与真实
 * [HandShape] 用同一套签名；两边任何一方改格式都会同时失效，不会出现「规则里登记了
 * 但永远匹配不上」的静默错误。
 */
internal fun patternSignature(
    stops: List<Pair<Int, Int>>,
    openStrings: List<Int>,
): String {
    val normalizedStops = stops.sortedWith(compareBy({ it.first }, { it.second }))
    val normalizedOpen = openStrings.sorted()
    return buildString {
        append("stops=")
        append(normalizedStops.joinToString(",") { "${it.first}:${it.second}" })
        append("|open=")
        append(normalizedOpen.joinToString(","))
    }
}

/** 当前指板上的一个手型对应的标准指型签名。 */
internal fun handShapePatternSignature(shape: HandShape): String = patternSignature(
    stops = shape.stops.map { it.stringNumber to it.fret },
    openStrings = shape.openPlacements.map { it.stringNumber },
)

/**
 * 一整套软代价规则。**这是算法函数唯一的数值来源。**
 *
 * ## 数值都不在算法里
 *
 * [SoftCostModel] 的每个公式只引用本类的字段，不写权重/阈值/系数。改规则文件即可改
 * 代价排序，Kotlin 代码不动；评审看到算法函数里出现字面量权重可以直接打回。
 *
 * ## 版本与回退
 *
 * - [version] 是本规则文件的版本，会被写进 [SoftCostSequence.rulesVersion]；
 *   **改任何权重/参数/指型都必须升这个版本**，否则下游缓存与回归报告无法区分两套
 *   数值；
 * - [minEngineVersion] 是引擎最低版本，加载器不满足就整表回退；
 * - [isFallback] 为 true 表示加载失败、当前用的是内置默认，[fallbackReason] 说明原因。
 *
 * 内置默认是 [builtInDefault]，与 `rules/v1.0.0/fingering-weights.yaml` 必须逐字段
 * 相等（`SoftCostRulesFileTest` 会把关）；它只用于「配置坏了不许崩」的回退路径。
 *
 * @property version 规则版本，例如 `"1.0.0"`。
 * @property minEngineVersion 引擎最低版本。
 * @property weights 六项权重 + 右手预留。
 * @property shift 换把参数。
 * @property stretch 伸展参数。
 * @property openString 空弦偏好参数。
 * @property commonPattern 常用指型参数。
 * @property retention 保留指参数。
 * @property voiceLeading 声部连续性参数。
 * @property patterns 标准指型库；顺序影响「同名冲突」检查，不影响匹配（签名唯一）。
 * @property isFallback 是否回退到内置默认。
 * @property fallbackReason 回退原因。
 */
data class SoftCostRules(
    val version: String,
    val minEngineVersion: String,
    val weights: FingeringCostWeights,
    val shift: ShiftCostParameters,
    val stretch: StretchCostParameters,
    val openString: OpenStringCostParameters,
    val commonPattern: CommonPatternCostParameters,
    val retention: RetentionCostParameters,
    val voiceLeading: VoiceLeadingCostParameters,
    val patterns: List<FingeringPattern>,
    val isFallback: Boolean = false,
    val fallbackReason: String? = null,
) {

    init {
        require(version.isNotBlank()) { "规则版本不能为空" }
        require(minEngineVersion.isNotBlank()) { "min_engine_version 不能为空" }
        require(isFallback == (fallbackReason != null)) {
            "isFallback 与 fallbackReason 必须一致"
        }
        val names = patterns.map { it.name }
        require(names.distinct().size == names.size) {
            "标准指型名字不能重复：$names"
        }
        val signatures = patterns.map { it.signature }
        require(signatures.distinct().size == signatures.size) {
            val duplicate = signatures.groupBy { it }.filterValues { it.size > 1 }.keys
            "标准指型形状不能重复登记（签名冲突）：$duplicate"
        }
    }

    /** 按签名索引的标准指型；只在构造后读，不参与任何迭代顺序。 */
    val patternsBySignature: Map<String, FingeringPattern> =
        patterns.associateBy { it.signature }

    /** 返回一个「加载失败」副本，保留规则内容、标记回退原因。 */
    fun asFallback(reason: String): SoftCostRules {
        require(reason.isNotBlank()) { "回退原因不能为空" }
        return copy(isFallback = true, fallbackReason = reason)
    }

    companion object {
        /** 当前实现对应的规则主版本。 */
        const val CURRENT_VERSION: String = "1.0.0"

        /**
         * 内置默认规则；配置加载失败时回退到它（契约 H1：不许崩）。
         *
         * 与 `rules/v1.0.0/fingering-weights.yaml` 逐字段一致，由
         * `SoftCostRulesFileTest` 把关。
         */
        fun builtInDefault(): SoftCostRules = SoftCostRulesDefaults.builtInDefault()
    }
}

/** 规则加载失败（语法或语义）。加载器的 [SoftCostRulesLoader.loadYaml] 会把它变成回退。 */
class SoftCostRulesException(message: String, cause: Throwable? = null) :
    Exception(message, cause)
