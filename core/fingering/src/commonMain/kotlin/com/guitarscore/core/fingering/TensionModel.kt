package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable
import kotlin.math.abs
import kotlin.math.max

/**
 * 把位段：张力模型的**分段单位**，不是「手的大致位置」。
 *
 * ## 为什么必须分段
 *
 * 详细方案 §7.6 的原文：
 *
 * > 伸展阈值必须按把位分段，不能使用绝对品距。原因很直接：品距按十二平均律随品位递减，
 * > 第 12 品的物理品距约为第 1 品的一半，同样「跨 4 品」在第 12 品几乎不费劲，而在低把位
 * > 是硬功夫。用绝对品距会导致低把位过度宽松（判为可行但实际弹不了）、高把位过度限制
 * > （把大量正常指法判死）。
 *
 * 所以本模型的默认方向是：**把位越高，同样的「品数跨度」越省力**。这一点和任务卡里
 * 「低把位张得开、高把位张不开」的措辞相反；任务卡与详细方案冲突，本实现以详细方案为准，
 * 理由与实测见 [TensionModel] 的 KDoc。这个判断被明确标为「拿不准」，没有假装权威。
 *
 * ## 四段与任务卡三段的关系
 *
 * 详细方案 §7.6 的 `maxSpanBase` 表按 `0..2 / 3..5 / 6..9 / 10+` 分四段。任务卡写的是
 * 「低把位 1–4 / 中把位 5–9 / 高把位 10–19」三段。本实现取详细方案的四段，因为：
 *
 * - 验收要对比「5 品处跨 4 品」与「9 品处跨 4 品」；5 品落在 3–5 段、9 品落在 6–9 段，
 *   四段能回答这个对比，三段会把两者并进同一段；
 * - 详细方案的表格与换把时间公式是同一份算法设计，分段口径应一致。
 *
 * 粗粒度的「低/中/高」可以直接看 [label]：`0–2` 与 `3–5` 都属于低把位范畴，`6–9` 是中把位，
 * `10–19` 是高把位。
 *
 * ## 每段的默认系数从哪来（不是拍脑袋）
 *
 * 古典吉他有效弦长按 **650 mm** 算（常见 650/660 mm 里的保守值；弦长越短，同样的品数
 * 物理距离越小，用 650 不会把高把位算得过难）。第 n 品到琴枕的距离：
 *
 * ```
 * d(n) = 650 × (1 − 2^(−n/12))  mm
 * ```
 *
 * ⓵ 到 ⓸ 的自然指距是 3 品（把手位 p 定义为⓵所在品，则⓸在 p+3）：
 *
 * | 把位 p | ⓵–⓸ 三品自然距离 | 说明 |
 * |---|---|---|
 * | 1 | 97.6 mm | 低把位，接近多数成人手指弯曲按弦时的张开极限 |
 * | 3 | 87.0 mm | 低把位中段 |
 * | 5 | 77.5 mm | 中把位起点 |
 * | 6 | 73.1 mm | 中把位 |
 * | 9 | 61.5 mm | 中把位末端 |
 * | 10 | 58.0 mm | 高把位 |
 * | 12 | 51.7 mm | 约为低把位的一半，与详细方案的说法一致 |
 *
 * 把「舒适指距」粗略取 **95 mm**（成人、四指弯曲按在琴颈上时 ⓵–⓸ 的张开距离；这是
 * 工程估计，不是人群统计值，见 [TensionModel] 的「不确定清单」）。段内再按「一段 = 0.5 品」
 * 取整，得到 [defaultComfortableExtraFrets]：
 *
 * | 段 | 品位 | 额外舒适品数 | 反推 |
 * |---|---|---|---|
 * | [OPEN] | 0–2 | 0.0 | p=1 时 3 品自然距离已 97.6 mm > 95 mm，再伸就超舒适区 |
 * | [LOW] | 3–5 | 0.5 | p=3 时 (95−87.0)/25.8 ≈ 0.31；p=5 时 (95−77.5)/23.0 ≈ 0.76，取 0.5 |
 * | [MID] | 6–9 | 1.0 | p=6 时 (95−73.1)/21.7 ≈ 1.01，取 1.0 |
 * | [HIGH] | 10–19 | 1.5 | p=10 时 (95−58.0)/17.2 ≈ 2.15，**向下**取 1.5（明显保守，留给琴体/手腕约束） |
 *
 * 这些是**初始工程值**，和详细方案自己的 `maxSpanBase` 表一样必须用黄金集校准；
 * 但方向和量级有弦长几何作依据，不是随手写的系数。
 *
 * @property fretRange 该段覆盖的品位（含两端）。
 * @property label 展示名，含品位范围。
 * @property defaultComfortableExtraFrets 在该段内，一个「自然指距」之外还允许几品而不计张力。
 * @property defaultBarrePositionFactor 横按在该段的压力系数；低把位最大，高把位最小。
 */
enum class PositionBand(
    val fretRange: IntRange,
    val label: String,
    val defaultComfortableExtraFrets: Double,
    val defaultBarrePositionFactor: Double,
) {
    /** 开放把位 0–2 品：手在 1 品附近，琴枕端弦最「硬」。 */
    OPEN(0..2, "开放把位 0–2 品", 0.0, 1.0),

    /** 低把位 3–5 品。 */
    LOW(3..5, "低把位 3–5 品", 0.5, 1.0),

    /** 中把位 6–9 品。 */
    MID(6..9, "中把位 6–9 品", 1.0, 0.8),

    /** 高把位 10–19 品。 */
    HIGH(10..19, "高把位 10–19 品", 1.5, 0.65),
    ;

    /** 该段是否覆盖 [position]。 */
    fun contains(position: Int): Boolean = position in fretRange

    companion object {
        /**
         * 按契约 `position`（⓵所在品，0 = 开放把位）取段。
         *
         * @throws IllegalArgumentException 品位不在 0..[FretboardTable.MAX_FRET]。
         */
        fun of(position: Int): PositionBand {
            require(position in 0..FretboardTable.MAX_FRET) {
                "把位必须在 0..${FretboardTable.MAX_FRET}，实际 $position"
            }
            return entries.first { position in it.fretRange }
        }
    }
}

/** 默认的手指力量/独立度权重；见 [TensionModel] 的说明。 */
private val DEFAULT_FINGER_WEIGHTS: Map<LeftFinger, Double> = mapOf(
    LeftFinger.INDEX to 1.0,
    LeftFinger.MIDDLE to 1.0,
    LeftFinger.RING to 1.1,
    LeftFinger.PINKY to 1.25,
)

/**
 * 张力模型的全部可调系数。
 *
 * 默认值来自 [PositionBand] 与详细方案 §7.6，**不是最终标定**。黄金集到位后应只改这里，
 * 不改 [TensionModel] 的公式；公式的形状（二次、按段取余量、按弦距/手指加权）是设计，
 * 系数是标定。
 *
 * @property comfortableExtraFrets 每个把位段允许的额外品数，必须覆盖全部四段。
 * @property gapFactorAdjacent 两指在相邻弦上（弦距 1）的系数，详细方案给 1.0。
 * @property gapFactorOneStringApart 两指隔一根弦（弦距 2）的系数，详细方案给 1.25。
 * @property gapFactorFarApart 两指隔两根及以上弦（弦距 >= 3）的系数，详细方案给 1.6。
 * @property fingerWeights 每根手指的力量/独立度权重；取一对指里较大的那个（较弱的手指）。
 * @property barreBase 满横按（按响 6 根弦、低把位）的物理压力基准。
 * @property barrePositionFactors 每个把位段的横按压力系数，必须覆盖全部四段。
 */
data class TensionCalibration(
    val comfortableExtraFrets: Map<PositionBand, Double> =
        PositionBand.entries.associateWith { it.defaultComfortableExtraFrets },
    val gapFactorAdjacent: Double = 1.0,
    val gapFactorOneStringApart: Double = 1.25,
    val gapFactorFarApart: Double = 1.6,
    val fingerWeights: Map<LeftFinger, Double> = DEFAULT_FINGER_WEIGHTS,
    val barreBase: Double = 1.5,
    val barrePositionFactors: Map<PositionBand, Double> =
        PositionBand.entries.associateWith { it.defaultBarrePositionFactor },
) {

    init {
        require(comfortableExtraFrets.keys == PositionBand.entries.toSet()) {
            "舒适余量必须覆盖全部把位段 ${PositionBand.entries.map { it.name }}，" +
                "实际 ${comfortableExtraFrets.keys.map { it.name }}"
        }
        require(comfortableExtraFrets.values.all { it.isFinite() && it >= 0.0 }) {
            "舒适余量必须是非负有限数：$comfortableExtraFrets"
        }
        require(gapFactorAdjacent.isFinite() && gapFactorAdjacent >= 0.0) {
            "相邻弦系数必须是非负有限数：$gapFactorAdjacent"
        }
        require(gapFactorOneStringApart.isFinite() && gapFactorOneStringApart >= 0.0) {
            "隔一弦系数必须是非负有限数：$gapFactorOneStringApart"
        }
        require(gapFactorFarApart.isFinite() && gapFactorFarApart >= 0.0) {
            "隔两弦系数必须是非负有限数：$gapFactorFarApart"
        }
        require(fingerWeights.keys == LeftFinger.entries.toSet()) {
            "手指权重必须覆盖 ⓵⓶⓷⓸，实际 ${fingerWeights.keys.map { it.symbol }}"
        }
        require(fingerWeights.values.all { it.isFinite() && it >= 0.0 }) {
            "手指权重必须是非负有限数：$fingerWeights"
        }
        require(barreBase.isFinite() && barreBase >= 0.0) {
            "横按基准必须是非负有限数：$barreBase"
        }
        require(barrePositionFactors.keys == PositionBand.entries.toSet()) {
            "横按把位系数必须覆盖全部把位段，实际 ${barrePositionFactors.keys.map { it.name }}"
        }
        require(barrePositionFactors.values.all { it.isFinite() && it >= 0.0 }) {
            "横按把位系数必须是非负有限数：$barrePositionFactors"
        }
    }

    /** 某段的额外舒适品数。 */
    fun extraFrets(band: PositionBand): Double = comfortableExtraFrets.getValue(band)

    /** 弦距（两指所在弦的弦号差）对应的系数。 */
    fun gapFactor(stringGap: Int): Double = when {
        stringGap <= 1 -> gapFactorAdjacent
        stringGap == 2 -> gapFactorOneStringApart
        else -> gapFactorFarApart
    }

    /** 手指权重；取一对指里较大的那个。 */
    fun fingerWeight(finger: LeftFinger): Double = fingerWeights.getValue(finger)

    /** 某段的横按压力系数。 */
    fun barrePositionFactor(band: PositionBand): Double =
        barrePositionFactors.getValue(band)
}

/**
 * 一对手指之间的伸展张力明细（可解释分项的最小单位）。
 *
 * 坐标约定：`lowFinger` 是**编号较小**的手指（⓵ 在 ⓸ 前），`highFinger` 是编号较大的。
 * 由于 [HandShape] 的不变式 3（手指与品位同序），`lowFinger` 的品一定不高于
 * `highFinger` 的品，所以 `span = highFret - lowFret` 恒 >= 0。
 *
 * @property lowFinger 编号较小的手指。
 * @property highFinger 编号较大的手指。
 * @property lowFingerStrings 低编号手指按住的弦号（升序；横按时可能多根）。
 * @property highFingerStrings 高编号手指按住的弦号（升序）。
 * @property lowFret 低编号手指的品。
 * @property highFret 高编号手指的品。
 * @property spanFrets 两指的品距（`highFret - lowFret`）。
 * @property naturalSpanFrets 两指的自然品距（手指编号之差，例如 ⓵–⓸ = 3）。
 * @property comfortableExtraFrets 本把位段允许的额外品数。
 * @property baseSpanFrets `naturalSpanFrets + comfortableExtraFrets`，超过它才算张力。
 * @property excessFrets 实际超出基准的品数，`max(0, spanFrets - baseSpanFrets)`。
 * @property stringGap 两指所按弦的最小弦号差（1..5）。
 * @property stringGapFactor 跨弦系数（详细方案：1.0 / 1.25 / 1.6）。
 * @property fingerWeight 较弱那根手指的权重。
 * @property cost 该对指的张力代价；`excessFrets² × stringGapFactor × fingerWeight`。
 */
data class FingerPairTension(
    val lowFinger: LeftFinger,
    val highFinger: LeftFinger,
    val lowFingerStrings: List<Int>,
    val highFingerStrings: List<Int>,
    val lowFret: Int,
    val highFret: Int,
    val spanFrets: Int,
    val naturalSpanFrets: Int,
    val comfortableExtraFrets: Double,
    val baseSpanFrets: Double,
    val excessFrets: Double,
    val stringGap: Int,
    val stringGapFactor: Double,
    val fingerWeight: Double,
    val cost: Double,
) {

    init {
        require(lowFinger.number < highFinger.number) {
            "手指对必须按编号升序：$lowFinger / $highFinger"
        }
        require(lowFingerStrings.isNotEmpty() && highFingerStrings.isNotEmpty()) {
            "手指对的两端都必须至少按一根弦"
        }
        require(lowFret in 1..FretboardTable.MAX_FRET && highFret in 1..FretboardTable.MAX_FRET) {
            "手指对的品位必须在 1..${FretboardTable.MAX_FRET}：$lowFret..$highFret"
        }
        require(lowFret <= highFret) { "低编号手指不得按更高的品：$lowFret..$highFret" }
        require(spanFrets == highFret - lowFret) {
            "品距与品位不一致：span=$spanFrets，期望 ${highFret - lowFret}"
        }
        require(naturalSpanFrets == highFinger.number - lowFinger.number) {
            "自然品距必须等于手指编号差：$naturalSpanFrets"
        }
        require(comfortableExtraFrets.isFinite() && comfortableExtraFrets >= 0.0) {
            "额外舒适品数必须是非负有限数：$comfortableExtraFrets"
        }
        require(baseSpanFrets.isFinite() && baseSpanFrets >= 0.0) {
            "基准跨度必须是非负有限数：$baseSpanFrets"
        }
        require(excessFrets.isFinite() && excessFrets >= 0.0) {
            "超出品数必须是非负有限数：$excessFrets"
        }
        require(stringGap in 1..(FretboardTable.STRING_COUNT - 1)) {
            "弦距必须在 1..${FretboardTable.STRING_COUNT - 1}，实际 $stringGap"
        }
        require(stringGapFactor.isFinite() && stringGapFactor >= 0.0) {
            "跨弦系数必须是非负有限数：$stringGapFactor"
        }
        require(fingerWeight.isFinite() && fingerWeight >= 0.0) {
            "手指权重必须是非负有限数：$fingerWeight"
        }
        require(cost.isFinite() && cost >= 0.0) {
            "张力代价必须是非负有限数：$cost"
        }
    }

    /** 该对指是否还在本把位段的舒适范围内（没有超出基准）。 */
    val isComfortable: Boolean get() = excessFrets == 0.0

    override fun toString(): String =
        "${lowFinger.symbol}${lowFret}品(${lowFingerStrings.joinToString("/")}弦) → " +
            "${highFinger.symbol}${highFret}品(${highFingerStrings.joinToString("/")}弦)，" +
            "跨 $spanFrets 品（自然 $naturalSpanFrets + 余量 $comfortableExtraFrets），" +
            "超出 $excessFrets 品，弦距 $stringGap ×$stringGapFactor，指重 ×$fingerWeight，" +
            "代价 $cost"
}

/**
 * 横按的物理压力明细。
 *
 * 为什么按「按响的弦数」而不是「覆盖的弦数」：横按的力主要花在**真正要被食指压响**的弦上；
 * F 大调里 3/4/5 弦由 ⓶⓷⓸ 按在更高的品，食指不需要在那几根弦上用力，但它仍然横躺过
 * 整个指板（覆盖 6 根），这影响的是手型而不是按弦力。所以 [stoppedStringCount] 计压力，
 * [coveredStringCount] 只作展示。这个取舍和 [Barre] 对「大/部分横按」的物理口径一致。
 *
 * @property fret 横按品位。
 * @property coveredStringCount 食指横躺覆盖的弦数（2..6）。
 * @property stoppedStringCount 食指真正按响的弦数（2..6）。
 * @property positionBand 所在把位段。
 * @property positionFactor 该段的压力系数。
 * @property cost 横按压力代价。
 */
data class BarreTension(
    val fret: Int,
    val coveredStringCount: Int,
    val stoppedStringCount: Int,
    val positionBand: PositionBand,
    val positionFactor: Double,
    val cost: Double,
) {

    init {
        require(fret in 1..FretboardTable.MAX_FRET) {
            "横按品位必须在 1..${FretboardTable.MAX_FRET}，实际 $fret"
        }
        require(coveredStringCount in 2..FretboardTable.STRING_COUNT) {
            "横按覆盖弦数必须在 2..${FretboardTable.STRING_COUNT}，实际 $coveredStringCount"
        }
        require(stoppedStringCount in 2..coveredStringCount) {
            "横按按响弦数必须在 2..$coveredStringCount，实际 $stoppedStringCount"
        }
        require(positionFactor.isFinite() && positionFactor >= 0.0) {
            "横按把位系数必须是非负有限数：$positionFactor"
        }
        require(cost.isFinite() && cost >= 0.0) {
            "横按压力必须是非负有限数：$cost"
        }
    }

    override fun toString(): String =
        "横按 ${fret}品（覆盖 $coveredStringCount 弦 / 按响 $stoppedStringCount 弦，" +
            "${positionBand.label} ×$positionFactor，代价 $cost）"
}

/**
 * 一个手型的物理张力代价 + 可解释分项。
 *
 * ## 单位与用途
 *
 * `totalCost` 的量纲是「张力点」：**超出舒适伸展 1 品、相邻弦、1.0 权重的手指对 = 1.0 点**。
 * 它不是契约 `cost_breakdown` 里那一项最终加权代价——T-0202 负责把 [stretchCost] 乘权重
 * 填进 `stretch`、把 [barreCost] 乘权重填进 `barre`。T-0201 只保证这个物理量：
 *
 * - 0 = 这个手型在自然/舒适范围内；
 * - 越大越难受，且超过舒适区后按**二次**增长（见 [TensionModel]）；
 * - 每一项都能追到具体的手指对/横按，不是一个黑盒分数。
 *
 * @property position 手型把位（⓵所在品，0 = 开放把位）。
 * @property positionBand 把位段。
 * @property shapeMaxStretch T-0105 的 `maxStretch`（相对自然指距的最大伸展，品）。
 * @property stretchCost 伸展张力（所有手指对里的最大值）。
 * @property barreCost 横按物理压力；没有横按为 0。
 * @property totalCost `stretchCost + barreCost`。
 * @property maxComfortableExcessFrets 所有手指对里最大的「超出舒适余量」品数。
 * @property fingerPairs 全部手指对的明细，按（低编号手指、高编号手指）升序。
 * @property barre 横按明细；没有横按为 null。
 */
data class TensionCost(
    val position: Int,
    val positionBand: PositionBand,
    val shapeMaxStretch: Int,
    val stretchCost: Double,
    val barreCost: Double,
    val totalCost: Double,
    val maxComfortableExcessFrets: Double,
    val fingerPairs: List<FingerPairTension>,
    val barre: BarreTension?,
) {

    init {
        require(position in 0..FretboardTable.MAX_FRET) {
            "把位必须在 0..${FretboardTable.MAX_FRET}，实际 $position"
        }
        require(position in positionBand.fretRange) {
            "把位 $position 不在 ${positionBand.label} 里"
        }
        require(shapeMaxStretch >= 0) { "最大伸展不能为负：$shapeMaxStretch" }
        require(stretchCost.isFinite() && stretchCost >= 0.0) {
            "伸展张力必须是非负有限数：$stretchCost"
        }
        require(barreCost.isFinite() && barreCost >= 0.0) {
            "横按压力必须是非负有限数：$barreCost"
        }
        require(totalCost.isFinite() && totalCost >= 0.0) {
            "总张力必须是非负有限数：$totalCost"
        }
        require(totalCost == stretchCost + barreCost) {
            "总张力必须等于分项之和：$totalCost != $stretchCost + $barreCost"
        }
        require(maxComfortableExcessFrets.isFinite() && maxComfortableExcessFrets >= 0.0) {
            "最大超出品数必须是非负有限数：$maxComfortableExcessFrets"
        }
        require(fingerPairs.all { it.cost <= stretchCost }) {
            "伸展张力必须是所有手指对的最大值"
        }
        if (barre == null) {
            require(barreCost == 0.0) { "没有横按时横按代价必须为 0，实际 $barreCost" }
        } else {
            require(barreCost == barre.cost) {
                "横按代价与明细不一致：$barreCost != ${barre.cost}"
            }
        }
    }

    /** 契约/任务卡里的 `tension_cost` 同义字段。 */
    val tensionCost: Double get() = totalCost

    /** 代价最大的手指对；没有手指对（全空弦/单指）时为 null。并列取排序后的第一对。 */
    val dominantPair: FingerPairTension?
        get() = fingerPairs.maxByOrNull { it.cost }

    /** 是否完全在自然/舒适范围内。 */
    val isNatural: Boolean get() = totalCost == 0.0

    override fun toString(): String = buildString {
        append("TensionCost(total=")
        append(totalCost)
        append(", stretch=")
        append(stretchCost)
        append(", barre=")
        append(barreCost)
        append(", pos=")
        append(position)
        append("/")
        append(positionBand.label)
        append(", maxStretch=")
        append(shapeMaxStretch)
        append(", 超出舒适=")
        append(maxComfortableExcessFrets)
        append("品")
        if (stretchCost > 0.0) {
            dominantPair?.let {
                append("，主因：")
                append(it)
            }
        } else {
            append("，伸展在舒适范围内")
        }
        barre?.let {
            append("，")
            append(it)
        }
        append(")")
    }
}

/**
 * 按把位分段的物理张力模型（T-0201）。
 *
 * ## 公式
 *
 * 设手型把位为 `p`、所在段为 `b`。对每一对用到的不同手指 `(f, g)`（`f` 编号小）：
 *
 * ```
 * natural   = g.number - f.number                 // 自然指距（品）
 * base      = natural + extra[b]                  // 本段舒适上限（品）
 * excess    = max(0, fret(g) - fret(f) - base)    // 超出多少品
 * gap       = 两指所按弦号的最小差（1..5）
 * gapFactor = 1.0 (gap=1) / 1.25 (gap=2) / 1.6 (gap>=3)
 * fingerW   = max(weight[f], weight[g])           // 取较弱那根
 * pairCost  = excess² × gapFactor × fingerW
 * ```
 *
 * `stretchCost = max(pairCost)`：一个手型里最难受的那一对决定整体伸展张力，
 * 不做求和——同一根手指会出现在多个手指对里，求和会重复计费。
 *
 * 横按单独一项：
 *
 * ```
 * barreCost = barreBase × (stoppedStringCount / 6) × barrePositionFactor[b]
 * total     = stretchCost + barreCost
 * ```
 *
 * ## 为什么超过舒适区是二次，不是指数
 *
 * 详细方案 §7.6 明确写「代价平方陡增」：
 *
 * - **二次在阈值处一阶导为 0**：刚超过舒适区时不会突然从 0 跳到很大，避免模型在
 *   「舒适/不舒适」边界上抖动（黄金集里同一条乐句的两种指法不会因为 0.1 品的差异
 *   排名翻转）；
 * - **二次足够陡**：超出 1/2/3 品是 1/4/9 倍，3 品时已经是相邻弦 9 个张力点，
 *   搜索会强烈避开极限伸展；
 * - **不是无限大**：个别乐句确实需要极限伸展（详细方案原文），指数会把它们直接判死，
 *   等于把「软代价」偷偷变成硬禁止。二次保留了一个有限但很高的价格，交给 T-0202 的
 *   权重去和换把/保留音权衡。
 *
 * 注意 `excess` 是**连续**的（段余量 0.5 品），不是整数阶跃；黄金集校准后仍然连续。
 *
 * ## 和详细方案 `maxSpanBase` 初始表的差异（必读）
 *
 * 详细方案 §7.6 还给了一张按手指对的 `maxSpanBase` 初始表，例如 `0..2` 段 ⓵–⓸ 的基准是
 * 4 品、`6..9` 段是 6 品、`10+` 段是 7 品。若按同节的跨度口径（最高品 − 最低品）原样使用，
 * **「跨 4 品」在所有段都落在基准内、代价恒为 0**；这与同一节的正文「同样的跨 4 品在低把位
 * 是硬功夫」矛盾，也无法回答验收里
 * 「5 品处跨 4 品 / 9 品处跨 4 品」的对比。因此本实现没有照抄那张表的数值，而是用
 * 「自然指距 + 段余量」的等价形式：
 *
 * - 自然指距由手指编号决定（⓵–⓸ = 3 品），这是人体工学的硬边界；
 * - 段余量由弦长几何反推（见 [PositionBand] 的表），保证「低把位 4 品是伸展、高把位
 *   4 品接近舒适」；
 * - 详细方案的表保留为校准参考：如果黄金集证明某段应该更宽松，只改
 *   [TensionCalibration.comfortableExtraFrets]，公式不变。
 *
 * ## 横按为什么单独一项
 *
 * 伸展模型只看「手指之间张多开」，F 大横按的四根手指都在自然指距内，伸展代价是 0；
 * 但横按的难受来自食指要同时压多根弦，是另一个物理轴。T-0202 的六项软代价里有 `barre`
 * 一项，本模型把**物理压力**（不是偏好权重）单独算出来，让 F 大横按在验收里有非零、
 * 可解释的张力，而不是 0。T-0202 可以选择只取 [TensionCost.stretchCost] 或把
 * [TensionCost.barreCost] 并入 `barre` 项。
 *
 * ## 不确定清单（不要假装权威）
 *
 * 1. **95 mm 舒适指距**是工程估计，不是人群测量。它决定段余量的绝对值；黄金集校准前，
 *    只能保证方向与相对大小。
 * 2. **任务卡说「低把位张得开、高把位张不开」，详细方案 §7.6 说反了**（高把位品距小、
 *    更省力）。本实现按详细方案与弦长几何；如果产品坚持任务卡口径，把
 *    [TensionCalibration.comfortableExtraFrets] 反向配置即可，但那是产品决策，不是物理。
 * 3. **手指权重 1.0/1.0/1.1/1.25** 只表达「小指最弱、无名指次之」的序关系，不是测力数据。
 * 4. **横按把位系数 1.0/1.0/0.8/0.65** 取自「低把位横按更费劲」的演奏常识与琴枕端弦长
 *    更短的力学解释；不同琴的弦距/张力差异很大，属于可校准项。
 * 5. **横按基准 1.5** 是为了让 F 大横按（按响 3 弦 → 0.75）和 5 品跨 4 品（0.31）、
 *    低把位 4 品跨（1.25）落在同一量级而选的**工程值**，不是测力数据；T-0202 可以整体
 *    缩放它，只要保持与 stretch 的相对关系。
 * 6. 不建模：左手拇指、手腕角度、琴颈宽度/指板弧度、弦高、琴弦张力、手的大小差异、
 *    右手、消音、滑音/击勾弦。这些要么属于 T-0202/T-0203，要么需要平台/用户数据。
 */
class TensionModel(
    val calibration: TensionCalibration = TensionCalibration(),
) {

    /**
     * 计算一个手型的张力代价与分项。
     *
     * 纯函数：同输入同输出，不修改 [shape]，可并发调用。
     *
     * @throws IllegalArgumentException 手型的 `position` 不在 0..19（正常构造的
     *   [HandShape] 不会发生，属于调用方缺陷）。
     */
    fun costOf(shape: HandShape): TensionCost {
        val band = PositionBand.of(shape.position)
        val extra = calibration.extraFrets(band)

        val fingers = fingersOf(shape)
        val pairs = ArrayList<FingerPairTension>(fingers.size * (fingers.size - 1) / 2)
        for (i in fingers.indices) {
            for (j in i + 1 until fingers.size) {
                pairs += pairTension(fingers[i], fingers[j], extra)
            }
        }
        pairs.sortWith(compareBy({ it.lowFinger.number }, { it.highFinger.number }))

        var stretchCost = 0.0
        var maxExcess = 0.0
        for (pair in pairs) {
            if (pair.cost > stretchCost) stretchCost = pair.cost
            if (pair.excessFrets > maxExcess) maxExcess = pair.excessFrets
        }

        val barreTension = shape.barre?.let { barre ->
            val factor = calibration.barrePositionFactor(band)
            BarreTension(
                fret = barre.fret,
                coveredStringCount = barre.coveredStringCount,
                stoppedStringCount = barre.stoppedStringCount,
                positionBand = band,
                positionFactor = factor,
                cost = calibration.barreBase *
                    (barre.stoppedStringCount.toDouble() / FretboardTable.STRING_COUNT) *
                    factor,
            )
        }
        val barreCost = barreTension?.cost ?: 0.0

        return TensionCost(
            position = shape.position,
            positionBand = band,
            shapeMaxStretch = shape.maxStretch,
            stretchCost = stretchCost,
            barreCost = barreCost,
            totalCost = stretchCost + barreCost,
            maxComfortableExcessFrets = maxExcess,
            fingerPairs = pairs,
            barre = barreTension,
        )
    }

    /** [costOf] 的 `totalCost` 快捷方式；需要分项时用 [costOf]。 */
    fun totalCostOf(shape: HandShape): Double = costOf(shape).totalCost

    /** 一个序列里每个手型的张力；顺序与输入一致。 */
    fun costsOf(sequence: FingerSequence): List<TensionCost> =
        sequence.steps.map { costOf(it.shape) }

    // ── 手指聚合 ──────────────────────────────────────────────────────────

    /**
     * 把「同一根手指按多根弦」（横按/同指多弦）聚合成一个手指状态。
     *
     * [HandShape] 的不变式 2 保证一根手指只按一个品，所以这里不需要处理「同指异品」；
     * 不变式 3 保证按手指编号升序就是按品位升序。
     */
    private fun fingersOf(shape: HandShape): List<FingerState> {
        // R125：手型最多只有 1..4 四根手指，按指号开定长数组即可。此函数按物理签名
        // 缓存后仍要为大量新形状各算一次；原先每形状建两张 Map + 每个指号一条 List，
        // 分配/扩容占了这个热路径的大头。仍按指号升序产出，弦号后排序。
        val counts = IntArray(5)
        val frets = IntArray(5) { -1 }
        for (stop in shape.stops) {
            val finger = stop.finger ?: continue
            counts[finger.number]++
            frets[finger.number] = stop.fret
        }
        val stringsByFinger = arrayOfNulls<IntArray>(5)
        for (number in 1..4) {
            if (counts[number] > 0) stringsByFinger[number] = IntArray(counts[number])
        }
        val used = IntArray(5)
        for (stop in shape.stops) {
            val finger = stop.finger ?: continue
            val number = finger.number
            val bucket = stringsByFinger[number]!!
            bucket[used[number]++] = stop.stringNumber
        }
        val result = ArrayList<FingerState>(4)
        for (number in 1..4) {
            val strings = stringsByFinger[number] ?: continue
            strings.sort()
            result += FingerState(
                finger = LeftFinger.ofNumber(number),
                fret = frets[number],
                // `IntArray.asList()` 保留原始 int 数组，不在每个张弦落位上装箱。
                // 只读取内容，外层也不修改这个数组（已在上方排好序）。
                strings = strings.asList(),
            )
        }
        return result
    }

    private fun pairTension(
        low: FingerState,
        high: FingerState,
        comfortableExtraFrets: Double,
    ): FingerPairTension {
        val span = high.fret - low.fret
        val natural = high.finger.number - low.finger.number
        val base = natural + comfortableExtraFrets
        val excess = max(0.0, span - base)
        val gap = minStringGap(low.strings, high.strings)
        val gapFactor = calibration.gapFactor(gap)
        val weight = max(
            calibration.fingerWeight(low.finger),
            calibration.fingerWeight(high.finger),
        )
        return FingerPairTension(
            lowFinger = low.finger,
            highFinger = high.finger,
            lowFingerStrings = low.strings,
            highFingerStrings = high.strings,
            lowFret = low.fret,
            highFret = high.fret,
            spanFrets = span,
            naturalSpanFrets = natural,
            comfortableExtraFrets = comfortableExtraFrets,
            baseSpanFrets = base,
            excessFrets = excess,
            stringGap = gap,
            stringGapFactor = gapFactor,
            fingerWeight = weight,
            cost = excess * excess * gapFactor * weight,
        )
    }

    private fun minStringGap(a: List<Int>, b: List<Int>): Int {
        var min = FretboardTable.STRING_COUNT
        for (x in a) {
            for (y in b) {
                val d = abs(x - y)
                if (d < min) min = d
            }
        }
        return min
    }

    private data class FingerState(
        val finger: LeftFinger,
        val fret: Int,
        val strings: List<Int>,
    )

    companion object {
        /**
         * 张力模型的算法版本，供契约 `algo_version` 记录/复现。
         *
         * 只要「分段、余量、二次形式、手指/弦距权重、横按压力」任一定义变化，就必须升版。
         */
        const val ALGO_VERSION: String = "fingering-tension/1.0.0"
    }
}
