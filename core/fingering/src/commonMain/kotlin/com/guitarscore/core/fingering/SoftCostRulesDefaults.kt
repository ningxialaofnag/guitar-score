package com.guitarscore.core.fingering

/**
 * 内置默认规则（回退用）。**不是第二套算法，只是 `rules/` 的镜像。**
 *
 * ## 为什么代码里必须有这一份
 *
 * 契约 H1：配置缺失/语法错/schema 不合法时必须回退内置默认，且**不许抛异常**。所以
 * 回退值必须编译进二进制，不能依赖 `rules/` 文件存在。
 *
 * ## 与 YAML 的关系
 *
 * `rules/v1.0.0/fingering-weights.yaml` 是**唯一可编辑的数值来源**；本文件是它的
 * 逐字段镜像，只用于回退。改 YAML 时必须同步改这里，否则
 * `core/fingering/src/jvmTest/.../SoftCostRulesFileTest` 会红——这是刻意的，防止
 * 「线上回退值」和「仓库里的规则」悄悄分叉。
 *
 * ## 这些数字没有经过黄金集标定
 *
 * T-0003 的黄金集还没有演奏者双人复核。以下权重/系数是**按物理与演奏依据选的初始
 * 工程值**，只保证方向与相对大小，不能宣称准确率。标定流程见 ADR-007（待落定）。
 *
 * 物理依据速查：
 * - 换把：**基础换把位成本按品距恒定计费**（左手整体移动本身有成本，与时间无关），
 *   再叠加 T-0201 的 `required/available` 时间项（0.6 是「时间充裕」段）；
 * - 伸展：直接采用 T-0201 的张力点（超出舒适区二次增长）；
 * - 空弦：**同音替代上默认严格优于按弦**（省左手、共鸣好、换把少）；低音空弦再抵扣，
 *   高音/旋律/长音空弦有音色与控制损失，长音是唯一能让按弦反超的明确音乐理由；
 * - 声部：旋律最受保护，低音与内声部让位；只计换弦，不计换把；
 * - 常用指型：命中标准形状给很小的固定代价，未命中明显更贵；
 * - 保留指：严格序「保持 < 同指移动 < 松开再按」，按「释放 / 移动 / 新按」逐指计价。
 */
internal object SoftCostRulesDefaults {

    /** 回退用的完整规则快照。 */
    fun builtInDefault(): SoftCostRules = SoftCostRules(
        version = SoftCostRules.CURRENT_VERSION,
        minEngineVersion = SoftCostRules.CURRENT_VERSION,
        weights = FingeringCostWeights(
            shift = 0.18,
            stretch = 0.28,
            openString = 0.12,
            voiceLeading = 0.12,
            commonPattern = 0.18,
            retention = 0.12,
            righthand = 0.00,
        ),
        shift = ShiftCostParameters(
            freeRatio = 0.6,
            ratioExponent = 1.5,
            ratioScale = 1.0,
            largeJumpExtra = 0.12,
            basePositionCost = 0.15,
        ),
        stretch = StretchCostParameters(scale = 1.0),
        openString = OpenStringCostParameters(
            timbrePenalty = 0.06,
            controlPenalty = 0.04,
            melodyExtra = 0.10,
            sustainedExtra = 0.30,
            bassRelief = 0.15,
            trebleExtra = 0.02,
            trebleMaxString = 3,
            stoppedOpportunity = 0.30,
            melodyStopJustification = 0.6,
            stringReuseDamping = 0.10,
            sameStringHighNeighborBonus = 0.12,
            adjacentStringPenalty = 0.06,
            consecutiveOpenPenalty = 0.25,
            highPositionFret = 5,
        ),
        commonPattern = CommonPatternCostParameters(
            barreScale = 1.0,
            knownPatternCost = 0.02,
            unknownPatternCost = 0.65,
        ),
        retention = RetentionCostParameters(
            perRelease = 0.12,
            perMove = 0.10,
            perFretMove = 0.05,
            perStringMove = 0.10,
            perNewPress = 0.16,
        ),
        voiceLeading = VoiceLeadingCostParameters(
            perStringChange = 0.30,
            perPositionChange = 0.15,
            melodyFactor = 1.0,
            bassFactor = 0.5,
            innerFactor = 0.7,
            unknownFactor = 0.8,
        ),
        patterns = listOf(
            pattern(
                name = "C 大调开放和弦",
                open = listOf(1, 3),
                stops = listOf(5 to 3, 4 to 2, 2 to 1),
            ),
            pattern(
                name = "A 大调开放和弦",
                open = listOf(1, 5),
                stops = listOf(4 to 2, 3 to 2, 2 to 2),
            ),
            pattern(
                name = "G 大调开放和弦",
                open = listOf(2, 3, 4),
                stops = listOf(6 to 3, 5 to 2, 1 to 3),
            ),
            pattern(
                name = "E 大调开放和弦",
                open = listOf(1, 2, 6),
                stops = listOf(5 to 2, 4 to 2, 3 to 1),
            ),
            pattern(
                name = "D 大调开放和弦",
                open = listOf(4),
                stops = listOf(3 to 2, 2 to 3, 1 to 2),
            ),
            pattern(
                name = "A 小调开放和弦",
                open = listOf(1, 5),
                stops = listOf(4 to 2, 3 to 2, 2 to 1),
            ),
            pattern(
                name = "E 小调开放和弦",
                open = listOf(1, 2, 3, 6),
                stops = listOf(5 to 2, 4 to 2),
            ),
            pattern(
                name = "D 小调开放和弦",
                open = listOf(4),
                stops = listOf(3 to 2, 2 to 3, 1 to 1),
            ),
            pattern(
                name = "F 大调横按（1 品）",
                open = emptyList(),
                stops = listOf(6 to 1, 5 to 3, 4 to 3, 3 to 2, 2 to 1, 1 to 1),
            ),
            pattern(
                name = "B 小调横按（2 品）",
                open = emptyList(),
                stops = listOf(5 to 2, 4 to 4, 3 to 4, 2 to 3, 1 to 2),
            ),
            pattern(
                name = "B♭ 大调横按（1 品）",
                open = emptyList(),
                stops = listOf(5 to 1, 4 to 3, 3 to 3, 2 to 3, 1 to 1),
            ),
            pattern(
                name = "F♯ 小调横按（2 品）",
                open = emptyList(),
                stops = listOf(6 to 2, 5 to 4, 4 to 4, 3 to 2, 2 to 2, 1 to 2),
            ),
        ),
    )

    private fun pattern(
        name: String,
        open: List<Int>,
        stops: List<Pair<Int, Int>>,
    ): FingeringPattern = FingeringPattern(
        name = name,
        stops = stops.map { PatternStop(it.first, it.second) },
        openStrings = open,
    )
}
