package com.guitarscore.core.righthand

/**
 * 右手代价的六项（T-0204）。
 *
 * 与左手刻意保持同构：**六项、每项归一到 [0,1]、权重和为 1.0、逐项可解释**。
 * 这样两个手的代价可以放在同一张表里比较，也不会因为某一项量纲大就压死其它项。
 *
 * 为什么六项、为什么是这六项：古典吉他右手的技术难点恰好是这六个，多一项就是
 * 重复计费，少一项就会有「算法做了但说不清为什么」的选择。
 *
 * | 项 | 管什么 | 演奏法依据 |
 * |---|---|---|
 * | [AFFINITY] | 弦 × 指的基础分工 | 低音 6/5/4 用 p，3→i、2→m、1→a |
 * | [REPEAT] | 同一根弦连续两个音用同一根手指 | 「同指连击」是最累最不匀的右手动作 |
 * | [ALTERNATION] | 同一根弦连续两个音换指时的搭配 | i-m 最顺，m-a 其次，i-a 交叉最别扭 |
 * | [TRAVEL] | 同一根手指换到别的弦要走多远 | 手指跨弦是位移，跨得越远越慢 |
 * | [CROSSED] | 同一事件内指序与弦序反向（含拇指跑到自由指上方） | 手指交叉时两指互相挡路 |
 * | [TREMOLO] | 轮指段里是否守住 a-m-i 循环 | 轮指是固定马达程序，不是逐音选择 |
 */
enum class RightHandCostItem(val wire: String) {

    /** 弦 × 指基础分工（软先验，不是硬映射）。 */
    AFFINITY("affinity"),

    /** 同指连击。 */
    REPEAT("repeat"),

    /** 交替自然度。 */
    ALTERNATION("alternation"),

    /** 换弦位移（跨弦成本）。 */
    TRAVEL("travel"),

    /** 指序交叉。 */
    CROSSED("crossed"),

    /** 轮指一致性。 */
    TREMOLO("tremolo"),
}

/**
 * 一条可解释的右手代价明细。
 *
 * @property item 属于六项里的哪一项。
 * @property description 人话解释，直接给 UI 的「为什么」面板用。
 * @property value 该项本次的原始值（未乘权重，0..1）。
 * @property noteId 主要涉及哪个音；跨事件项取**当前**音。
 * @property previousNoteId 跨事件项里上一次的手指落在哪个音上；不涉及为 null。
 */
data class RightHandCostDetail(
    val item: RightHandCostItem,
    val description: String,
    val value: Double,
    val noteId: String? = null,
    val previousNoteId: String? = null,
) {

    init {
        require(value.isFinite()) { "代价明细必须是有限数：$value" }
    }
}

/**
 * 一个事件的六项右手代价（原始值）与加权和。
 *
 * 六项都是 [0,1] 的**平均值/比例**，所以 [total] 也落在 [0,1]：一个事件最多花 1.0，
 * 全曲最多花「事件数」。这一点和左手一致（左手也是逐事件归一后加权）。
 *
 * @property affinity 弦 × 指分工，按事件内音数取平均。
 * @property repeat 同指连击，按「与前一个事件共享的弦数」取平均。
 * @property alternation 换指搭配，同样按共享弦数取平均。
 * @property travel 换弦位移，按事件内音数取平均。
 * @property crossed 指序交叉，按事件内指对数取比例。
 * @property tremolo 轮指一致性，仅轮指段内的旋律音有值，否则 0。
 * @property details 可解释明细，顺序稳定（先事件内项、后跨事件项）。
 */
data class RightHandCost(
    val affinity: Double,
    val repeat: Double,
    val alternation: Double,
    val travel: Double,
    val crossed: Double,
    val tremolo: Double,
    val details: List<RightHandCostDetail> = emptyList(),
) {

    init {
        listOf(affinity, repeat, alternation, travel, crossed, tremolo).forEach {
            require(it.isFinite() && it >= 0.0) { "右手代价项必须是非负有限数：$it" }
        }
    }

    /** 按项取原始值。 */
    operator fun get(item: RightHandCostItem): Double = when (item) {
        RightHandCostItem.AFFINITY -> affinity
        RightHandCostItem.REPEAT -> repeat
        RightHandCostItem.ALTERNATION -> alternation
        RightHandCostItem.TRAVEL -> travel
        RightHandCostItem.CROSSED -> crossed
        RightHandCostItem.TREMOLO -> tremolo
    }

    /** 六项原始值之和，只用于展示/自检，**不是**加权总代价。 */
    val rawTotal: Double
        get() = affinity + repeat + alternation + travel + crossed + tremolo

    /**
     * 乘权重后的总代价。
     *
     * 求和顺序固定为 `affinity + repeat + alternation + travel + crossed + tremolo`，
     * 保证同输入同输出（浮点加法不结合）。
     */
    fun weighted(weights: RightHandWeights): Double =
        weights.affinity * affinity +
            weights.repeat * repeat +
            weights.alternation * alternation +
            weights.travel * travel +
            weights.crossed * crossed +
            weights.tremolo * tremolo

    /** 零代价（第一个事件没有任何「前一个事件」可比较时的初值）。 */
    companion object {
        val ZERO: RightHandCost = RightHandCost(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    }
}

/**
 * 右手六项权重。
 *
 * ## 为什么权重写在代码里，不像左手那样外置到 `rules/`
 *
 * 左手的权重在 `rules/v1.0.0/rules.yaml`，由 A0 版本化，而且有硬不变量「七项和 = 1.0」。
 * 那七项里的 `righthand` 键现在是 **0.0**（T-0202 留的位）。把右手代价塞进那七项，
 * 要么破坏「和 = 1.0」，要么把其它六项等比压小——后者会改变左手已经标定好的
 * 72% 一致率，是另一张卡（要 A0 重新标定 + 黄金集复核）。
 *
 * 所以本卡的右手权重是**本地常量 + 可注入**：算法本身不出现魔法数字（全部走这个
 * 数据类），调参入口是构造参数，测试可以注入反例权重。要进 `rules/` 需要 A0 改契约
 * 权重表，见交付汇报「未达标项」。
 *
 * @property affinity 基础分工先验。
 * @property repeat 同指连击。
 * @property alternation 交替自然度。
 * @property travel 换弦位移。
 * @property crossed 指序交叉。
 * @property tremolo 轮指一致性。这一项必须足够大，否则「同指连击」的代价会压过
 *   「轮指不走 a-m-i」的代价，轮指段就会被分成交替而不是轮指——见
 *   [RightHandWeights.default] 的注释。
 */
data class RightHandWeights(
    val affinity: Double = 0.28,
    val repeat: Double = 0.25,
    val alternation: Double = 0.10,
    val travel: Double = 0.10,
    val crossed: Double = 0.12,
    val tremolo: Double = 0.15,
) {

    init {
        val items = listOf(affinity, repeat, alternation, travel, crossed, tremolo)
        items.forEach { require(it.isFinite() && it >= 0.0) { "右手权重必须是非负有限数：$it" } }
        require(kotlin.math.abs(sum - 1.0) <= SUM_EPSILON) {
            "右手六项权重和必须是 1.0，实际 $sum（差 ${sum - 1.0}）"
        }
    }

    /** 六项之和，构造时已强制为 1.0。 */
    val sum: Double
        get() = affinity + repeat + alternation + travel + crossed + tremolo

    companion object {

        /** 权重和允许的浮点误差（1e-9，与左手 `SoftCostRules` 同口径）。 */
        const val SUM_EPSILON: Double = 1e-9

        /**
         * 默认权重：0.28 / 0.25 / 0.10 / 0.10 / 0.12 / 0.15，和为 1.0。
         *
         * ## 这组数的来源（不是拍脑袋，但也不是标定过的）
         *
         * 逐条用「一个具体局面」反推出来的，每条都能在测试里找到对应用例：
         *
         * - `tremolo = 0.15` 必须**大于** `repeat = 0.25 × 0.35`（同音重复的连击值
         *   0.0875）+ 一段交替收益。反例：若 tremolo 取 0.08，轮指段里「a→a」
         *   （0.0875 + 0.08×0.8 = 0.24）会优于「a→i」（交替 0.055 + 轮指 0.044 +
         *   分工 0.084 = 0.18）——也就是说同一根手指会连拍。取 0.15 后
         *   a→m→i→a 每一步都严格最优，见 `RightHandAssignmentTest` 的轮指用例。
         * - `crossed = 0.12` 要能压过和弦里「换一根更顺的手指」的收益：
         *   `m` 在 2 弦是 0、`i` 在 2 弦是 0.15，差 0.15×0.28 = 0.042 < 0.12，
         *   所以「i 在低音弦、m 在更高的弦」这种指序倒置不会为了省 0.042 就被选中。
         * - `affinity = 0.28` 只占约四分之一：它必须**可被推翻**——单弦快速音阶里
         *   「3 弦该用 i」的先验要被交替收益（0.10 + 0.25）压过去，否则同一根弦上
         *   会一直是 i 连击。
         * - `repeat = 0.25` 是最大的单项之一：连击是右手最实在的疲劳来源，且它在
         *   慢速、快速、任何风格下都成立，不需要标定。
         * - `travel = 0.10` 最小：手指换弦在古典吉他上非常自由（手型是悬空的），
         *   只有跨 3 根弦以上才明显影响速度。
         *
         * **没有黄金集标定**：黄金集的右手标注就是「6/5/4→p、3→i、2→m、1→a」
         * 的固定映射（见交付报告），拿它标定只会把算法拉回那个固定映射。
         */
        fun default(): RightHandWeights = RightHandWeights()

        /** 纯基础分工（六项里只留 affinity）：用来做「规则 vs 代价」的对照实验。 */
        fun affinityOnly(): RightHandWeights = RightHandWeights(
            affinity = 1.0, repeat = 0.0, alternation = 0.0,
            travel = 0.0, crossed = 0.0, tremolo = 0.0,
        )
    }
}
