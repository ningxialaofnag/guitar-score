package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * T-0202 六项软代价模型：**可解释、可加权、不硬编码**。
 *
 * ## 六个分项怎么算（物理/演奏依据）
 *
 * ### 1. 换把 `shift` → 契约 `move`
 *
 * 分两层，互不重复：
 * - **基础换把位成本**：`base_position_cost × 有效品距`，每次转移**恒定计费**，不依赖
 *   声部匹配。依据：左手整体移动要抬指/挪拇指、会断连奏、有音色断层与落点风险，即使
 *   时间充裕也不是免费的；
 * - **时间项**：直接复用 T-0201 的 [ShiftAssessment.ratio]（`requiredMs / availableMs`）。
 *   ratio 低于规则里的 `free_ratio` 视为时间充裕、时间项为 0；超出部分按 `ratio_exponent`
 *   （默认 1.5，上凸）增长。大跳（T-0201 的 `isLargeJump`，默认 >=7 品）另外按超出的
 *   品数加价：品数本身已经进了基础项，这里加的是「跨两个以上把位需要引导指、音色与
 *   连贯性风险」这一层，不是重复计费。
 *
 * 为什么基础项不能挂在 [VoiceLink] 上：`LinearTimeline` 是单声部（`voice_index` 全 0），
 * 给不出可靠声部匹配；旧模型因此让换把位完全零成本，搜索用频繁小幅换位代替保持手型。
 *
 * ### 2. 伸展 `stretch` → 契约 `stretch`
 *
 * 直接取 T-0201 的 [TensionCost.stretchCost]（超出舒适指距后按**二次**增长），只乘一个
 * 标定缩放。不在本模型里重算手指对张力——那是 T-0201 的唯一职责，重算就是两套事实。
 *
 * ### 3. 空弦偏好 `openString` → 契约 `position`
 *
 * **方向：同音替代上空弦默认严格优于按弦**（T-0202 返工）。三方面都建模：
 * - 弹空弦：`timbre + control + 高音弦 + 旋律 + 长音 − 低音抵扣`，夹到非负；
 *   中性空弦代价（`timbre + control + treble`）严格低于 `stopped_opportunity`；
 * - 该弹空弦却按弦：`stopped_opportunity`（按弦要花左手力气）；**只有旋律长音**为
 *   揉弦/音色而按弦时，乘 `melody_stop_justification` 减免；
 * - 前一个事件空弦、后一个事件把同一根弦按掉：`string_reuse_damping`（必须消音）。
 * - 路线 §6.4 的乐句语境（[OpenStringRouteContext]，2026-12-16）：旋律空弦前后邻是
 *   同弦高把位音 → 加分；是相邻弦按弦音 → 小幅减分；同一乐句内相邻事件都含空弦 →
 *   连续空弦明显减分。特殊项在事件内可正可负，事件合计再夹到非负（契约 `position` ≥ 0）。
 *
 * 依据：空弦省左手、共鸣好、换把少，是古典吉他的常态；只有长音（不能揉弦、衰减快、
 * 无法再塑形）与高音区的音色统一才构成按弦的明确音乐理由。
 *
 * ### 4. 声部连续性 `voiceLeading` → 契约 `melody`
 *
 * 由调用方给出 [VoiceLink]（前事件的哪个音进行到后事件的哪个音）。同一旋律线每换一根
 * 弦计 `per_string_change`。旋律/低音/内声部/未知用不同系数（旋律最受保护，低音让位）。
 *
 * **不再在这里计换把位**：换把是左手整体的动作，与「哪条声部进行到哪个音」无关；把
 * 换把位成本留给第 1 项，声部项只回答「这条线换了几根弦」。音程跳跃本身也不加价——
 * 大跳是音乐，不是指法缺陷。
 *
 * ### 5. 常用指型 `commonPattern` → 契约 `barre`
 *
 * 命中 `rules/` 里登记的标准指型（C/A/G/E/D 开放和弦、Am/Em/Dm、F/Bm/B♭/F♯m 横按）
 * 给很小的固定代价；未命中给明显更高的固定代价。横按的**物理压力**另加 T-0201 的
 * `barreCost`（按把位分段）。
 *
 * 依据：练过的指型是自动化动作，陌生形状要现找手指；横按本身另有力学代价。两者分开，
 * 所以「标准 F 横按」比「同样横按力度的陌生形状」便宜，但仍比开放 C 贵。
 *
 * ### 6. 保留指 `retention` → 契约 `hold`
 *
 * 逐指比较前后两个手型：同指同品同弦 = 保留（0）；同指换品/换弦 = 移动（按品距、弦距
 * 加价）；只在前手型 = 释放；只在后手型 = 新按。
 *
 * **严格序**：保持（0）< 同指移动 < 松开再按（`per_release + per_new_press`）。依据：
 * 手指留在弦上是零动作；同一个手指保持手型框架换弦/换品，比松开一根再让另一根去找新
 * 落点更稳、更不容易断连奏。旧模型 `per_move` 比「释放 + 新按」还贵，模型因此倾向用
 * 手指「走路」而不是保持和弦握把。
 *
 * ## 确定性
 *
 * - 所有求和顺序固定（六项枚举顺序、[details] 稳定排序、序列按 step 顺序累加）；
 * - 标准指型匹配只用 `Map` 查签名，不迭代 Map；
 * - 音/手指遍历按 noteIndex、手指编号升序；
 * - 不读时间、随机数、平台 API。
 *
 * ## 不做什么
 *
 * 不做束搜索（T-0203）、不分配右手（T-0204）、不做局部重算（T-0205）、不改硬约束
 * （T-0201）。软代价只回答「哪个合法指法更值得选」，不回答「是否合法」。
 *
 * ## 权重未经黄金集标定
 *
 * T-0003 黄金集还没有演奏者双人复核；默认权重与系数是按物理/演奏依据选的初始工程值，
 * 只保证方向与相对大小。标定前不要引用「准确率」。
 *
 * @property rules 规则快照（权重 + 参数 + 标准指型库）。算法只读它，不写死数值。
 * @property tensionModel T-0201 的张力模型，伸展与横按物理压力由它提供。
 * @property fretboard 指板表，用来判断某个按弦音是否存在空弦替代位置。
 * @property hardConstraints T-0201 的硬约束滤镜，用来取换把 [ShiftAssessment]。
 */
class SoftCostModel(
    val rules: SoftCostRules = SoftCostRules.builtInDefault(),
    val tensionModel: TensionModel = TensionModel(),
    val fretboard: FretboardTable = FretboardTable.standard,
    val hardConstraints: HardConstraintFilter = HardConstraintFilter(),
) {

    /** 六项权重（镜像 [rules]）。 */
    val weights: FingeringCostWeights get() = rules.weights

    /**
     * R121：束搜索会对同一手型重复做「前手型 → 各目标手型」的转移评估。张力明细
     * （手指配对列表、排序）和按手指聚合的状态只由物理手型决定，每次重算纯属浪费；
     * 这两张表按物理签名复用同一次结果。模型实例由单次求解创建，不在线程间共享。
     *
     * 注意只缓存不依赖音高/泛音标记的量；空弦替代判断涉及 candidate.midi 与谐波，
     * 不放进这里，避免相同弦品签名但不同泛音语义的落位互相污染。
     */
    // R127：键从物理签名字符串换成同值的 48 位 physicalKey；查找不再对每个新字符串
    // 算 hashCode、比较内容或装箱 Long。缓存内容和失效方式与 R125 完全一致。
    private val tensionCostCache = ShapeValueCache<TensionCost>()
    private val fingerStateCache = ShapeValueCache<FingerStates>()
    private val commonPatternTotalCache = ShapeValueCache<Double>()
    private val usedStringsMaskCache = ShapeValueCache<Int>()

    /**
     * R122：束搜索里同一个目标手型会在同一事件/语境下被每个前驱手型反复评估
     * 静态空弦项。此项只依赖「目标手型 + 目标事件语境」，与来源手型无关；按当前
     * 上下文对象分隔缓存（求解器为每个事件保存同一个语境实例，换事件即清空）。
     * 只缓存不带明细的总价路径；完整 [evaluateShape]/[evaluateTransition] 仍逐次
     * 生成明细。语境对象按不可变使用。
     */
    private var openStringContextOwner: SoftCostEventContext? = null
    private val openStringCostCache = ShapeValueCache<Double>()

    private fun tensionOf(shape: HandShape): TensionCost {
        val key = shape.physicalKey
        val cached = tensionCostCache.get(key)
        if (cached != null) return cached
        val computed = tensionModel.costOf(shape)
        tensionCostCache.put(key, computed)
        return computed
    }

    private fun commonPatternCostTotal(shape: HandShape): Double {
        val key = shape.physicalKey
        val cached = commonPatternTotalCache.get(key)
        if (cached != null) return cached
        val computed = commonPatternCost(tensionOf(shape), shape, null)
        commonPatternTotalCache.put(key, computed)
        return computed
    }

    private fun openStringCostTotal(shape: HandShape, context: SoftCostEventContext): Double {
        if (openStringContextOwner !== context) {
            openStringContextOwner = context
            openStringCostCache.clear()
        }
        val key = shape.physicalKey
        val cached = openStringCostCache.get(key)
        if (cached != null) return cached
        val computed = openStringCost(shape, context, null)
        openStringCostCache.put(key, computed)
        return computed
    }

    /**
     * 评估**单个手型**的静态三项（伸展、空弦、常用指型）。
     *
     * 换把/声部/保留指需要前后文，恒为 0，并各给一条「没有前置手型」的明细，保证六项
     * 在展示时都是可解释的。序列的第 0 个事件用本方法。
     *
     * @param shape 一个事件的合法手型。
     * @param context 这个事件的音角色/长音标记；缺省中性。
     */
    fun evaluateShape(
        shape: HandShape,
        context: SoftCostEventContext = SoftCostEventContext.NONE,
    ): SoftCostEvaluation {
        val details = ArrayList<SoftCostDetail>()
        val tension = tensionOf(shape)
        val stretch = stretchCost(tension, shape, details)
        val open = openStringCost(shape, context, details)
        val common = commonPatternCost(tension, shape, details)
        details += SoftCostDetail(
            item = SoftCostItem.SHIFT,
            subKind = "none",
            description = "第 1 个事件没有前置手型，换把不计",
            value = 0.0,
            fromPosition = shape.position,
            toPosition = shape.position,
        )
        details += SoftCostDetail(
            item = SoftCostItem.VOICE_LEADING,
            subKind = "none",
            description = "第 1 个事件没有前置手型，声部连续性不计",
            value = 0.0,
            fromPosition = shape.position,
            toPosition = shape.position,
        )
        details += SoftCostDetail(
            item = SoftCostItem.RETENTION,
            subKind = "none",
            description = "第 1 个事件没有前置手型，保留指不计",
            value = 0.0,
            fromPosition = shape.position,
            toPosition = shape.position,
        )
        return buildEvaluation(
            SoftCostBreakdown(
                shift = 0.0,
                stretch = stretch,
                openString = open,
                voiceLeading = 0.0,
                commonPattern = common,
                retention = 0.0,
                details = sortDetails(details),
            ),
        )
    }

    /**
     * 评估一个**转移**，返回**目标事件**的完整六项代价。
     *
     * 静态三项取 [to] 的手型；换把/声部/保留指取 [from] → [to]。T-0203 在束搜索里
     * 扩展一个节点时调用本方法，正好得到「新增这个事件的增量代价」。
     *
     * @param from 前一个事件。
     * @param to 当前事件；`to.onsetMs` 必须严格大于 `from.onsetMs`。
     * @param voiceLinks 前事件的音 → 当前事件的音的声部对应；空表示不评估声部项。
     * @param fromContext 前事件的音角色/长音。
     * @param toContext 当前事件的音角色/长音。
     * @param trend 目标事件所在乐句的趋势语境（路线 §4.4）；`null` 或平缓时不加趋势代价。
     * @param openStringContext 路线 §6.4 空弦分项的乐句语境（旋律音下标/是否同乐句）；
     *   `null` 时与旧行为一致（不做三类语境规则）。
     * @throws IllegalArgumentException 事件时间不递增、声部连接下标不存在或一端重复。
     */
    fun evaluateTransition(
        from: HandShapeStep,
        to: HandShapeStep,
        voiceLinks: List<VoiceLink> = emptyList(),
        fromContext: SoftCostEventContext = SoftCostEventContext.NONE,
        toContext: SoftCostEventContext = SoftCostEventContext.NONE,
        trend: PhraseTrendContext? = null,
        openStringContext: OpenStringRouteContext? = null,
    ): SoftCostEvaluation {
        val check = hardConstraints.checkTransition(from, to)
        return evaluateTransition(
            from = from,
            to = to,
            assessment = check.shift,
            voiceLinks = voiceLinks,
            fromContext = fromContext,
            toContext = toContext,
            trend = trend,
            openStringContext = openStringContext,
        )
    }

    /**
     * 已经算过 [ShiftAssessment] 的转移；避免束搜索里硬约束滤镜与代价模型重复计算换把。
     *
     * @param assessment 来自 T-0201 的换把评估，必须与 [from]/[to] 的把位一致。
     * @param trend 目标事件所在乐句的趋势语境（路线 §4.4）；`null` 或平缓时不加趋势代价。
     */
    fun evaluateTransition(
        from: HandShapeStep,
        to: HandShapeStep,
        assessment: ShiftAssessment,
        voiceLinks: List<VoiceLink> = emptyList(),
        fromContext: SoftCostEventContext = SoftCostEventContext.NONE,
        toContext: SoftCostEventContext = SoftCostEventContext.NONE,
        trend: PhraseTrendContext? = null,
        openStringContext: OpenStringRouteContext? = null,
    ): SoftCostEvaluation {
        require(to.onsetMs > from.onsetMs) {
            "相邻事件的 onset 必须严格递增：${from.onsetMs} → ${to.onsetMs}"
        }
        require(assessment.fromPosition == from.shape.position) {
            "传入的 ShiftAssessment 源把位 ${assessment.fromPosition} 与手型 " +
                "${from.shape.position} 不一致"
        }
        require(assessment.toPosition == to.shape.position) {
            "传入的 ShiftAssessment 目标把位 ${assessment.toPosition} 与手型 " +
                "${to.shape.position} 不一致"
        }

        val details = ArrayList<SoftCostDetail>()
        val tension = tensionOf(to.shape)
        val stretch = stretchCost(tension, to.shape, details)
        val open = combinedOpenCost(
            from = from.shape,
            to = to.shape,
            toContext = toContext,
            route = openStringContext,
            details = details,
        )
        val common = commonPatternCost(tension, to.shape, details)
        val baseShift = shiftCost(assessment, details)
        val shift = baseShift + trendCost(assessment, baseShift, trend, details)
        val retention = retentionCost(from.shape, to.shape, details)
        val voice = voiceLeadingCost(
            fromShape = from.shape,
            toShape = to.shape,
            links = voiceLinks,
            fromContext = fromContext,
            toContext = toContext,
            details = details,
        )
        return buildEvaluation(
            SoftCostBreakdown(
                shift = shift,
                stretch = stretch,
                openString = open,
                voiceLeading = voice,
                commonPattern = common,
                retention = retention,
                details = sortDetails(details),
            ),
        )
    }

    /**
     * 评估整条手型序列。
     *
     * 第 0 个事件只有静态三项；第 i 个事件 = 静态三项 + 从第 i-1 个事件过来的换把/
     * 声部/保留指。聚合按 step 顺序逐项累加，浮点顺序固定。
     *
     * @param sequence 硬约束已经通过的序列（本模型不重复检查合法性）。
     * @param context 每个事件的音角色与每个转移的声部连接。
     * @throws IllegalArgumentException 语境下标越界或声部连接非法。
     */
    fun evaluate(
        sequence: FingerSequence,
        context: SoftCostSequenceContext = SoftCostSequenceContext.NONE,
        openStringContexts: List<OpenStringRouteContext> = emptyList(),
    ): SoftCostSequence {
        require(context.events.size <= sequence.steps.size) {
            "事件语境 ${context.events.size} 个，多于序列事件 ${sequence.steps.size} 个"
        }
        require(openStringContexts.size <= sequence.steps.size) {
            "空弦乐句语境 ${openStringContexts.size} 个，多于序列事件 ${sequence.steps.size} 个"
        }
        for (transition in context.transitions) {
            require(transition.targetStep in 1 until sequence.steps.size) {
                "声部连接的目标事件 ${transition.targetStep} 越界；" +
                    "合法范围 1..${sequence.steps.size - 1}"
            }
        }

        val steps = ArrayList<SoftCostSequenceStep>(sequence.steps.size)
        steps += SoftCostSequenceStep(
            stepIndex = 0,
            evaluation = evaluateShape(sequence.steps[0].shape, context.eventAt(0)),
        )
        for (index in 1 until sequence.steps.size) {
            steps += SoftCostSequenceStep(
                stepIndex = index,
                evaluation = evaluateTransition(
                    from = sequence.steps[index - 1],
                    to = sequence.steps[index],
                    voiceLinks = context.linksFor(index),
                    fromContext = context.eventAt(index - 1),
                    toContext = context.eventAt(index),
                    openStringContext = openStringContexts.getOrNull(index),
                ),
            )
        }

        return SoftCostSequence(
            steps = steps,
            raw = aggregateRaw(steps),
            weighted = aggregateWeighted(steps),
            rulesVersion = rules.version,
            isFallback = rules.isFallback,
            fallbackReason = rules.fallbackReason,
        )
    }

    // ── 只算总代价的快路径（T-0203 束搜索用） ────────────────────────────────

    /**
     * 与 [evaluateShape] **数值逐位相同**、但不构造任何明细的总代价。
     *
     * 束搜索每个事件要评估几十个手型，若每个都生成 `SoftCostDetail` 与说明字符串，
     * 400 ms 的单页预算会被解释性开销吃光。本方法走同一组公式（同样的换把/伸展/空弦/
     * 指型/保留指函数，只是 `details = null`），因此**不会出现第二套代价事实**。
     *
     * 明细只在最终选中的 1–3 条候选上重新算一次（见 `evaluateShape`），所以用户看到的
     * 解释与排序用的数值完全一致。
     *
     * @param shape 手型。
     * @param context 音角色/长音语境；缺省中性。
     */
    fun evaluateShapeTotal(
        shape: HandShape,
        context: SoftCostEventContext = SoftCostEventContext.NONE,
    ): Double {
        val tension = tensionOf(shape)
        val stretch = weights.stretch * stretchCost(tension, shape, null)
        val open = weights.openString * openStringCostTotal(shape, context)
        val common = weights.commonPattern * commonPatternCostTotal(shape)
        // 求和顺序与 FingeringCostBreakdown.total 一致（move/stretch/hold/melody/righthand/barre/position），
        // 保证与 evaluateShape 的结果逐位相同。
        return 0.0 + stretch + 0.0 + 0.0 + 0.0 + common + open
    }

    /**
     * 与 [evaluateTransition] **数值逐位相同**、但不构造任何明细的转移总代价。
     *
     * 这是束搜索内层循环的唯一代价入口。要求与 [evaluateTransition] 相同：
     * [assessment] 必须来自同一对 `from`/`to` 手型（把位一致），`to.onsetMs > from.onsetMs`。
     *
     * @param from 前一个事件。
     * @param to 当前事件。
     * @param assessment T-0201 的换把评估（已由硬约束滤镜算过，避免重复计算）。
     * @param voiceLinks 声部连接；缺省不评估声部项（本模块拿不到可靠的声部匹配）。
     * @param trend 目标事件所在乐句的趋势语境（路线 §4.4）；必须与
     *   [evaluateTransition] 的明细路径传同一个值，否则排序与展示会不一致。
     * @param openStringContext 路线 §6.4 空弦语境；必须与 [evaluateTransition] 传同一个值。
     */
    fun evaluateTransitionTotal(
        from: HandShapeStep,
        to: HandShapeStep,
        assessment: ShiftAssessment,
        voiceLinks: List<VoiceLink> = emptyList(),
        fromContext: SoftCostEventContext = SoftCostEventContext.NONE,
        toContext: SoftCostEventContext = SoftCostEventContext.NONE,
        trend: PhraseTrendContext? = null,
        openStringContext: OpenStringRouteContext? = null,
    ): Double {
        require(to.onsetMs > from.onsetMs) {
            "相邻事件的 onset 必须严格递增：${from.onsetMs} → ${to.onsetMs}"
        }
        require(assessment.fromPosition == from.shape.position) {
            "传入的 ShiftAssessment 源把位 ${assessment.fromPosition} 与手型 " +
                "${from.shape.position} 不一致"
        }
        require(assessment.toPosition == to.shape.position) {
            "传入的 ShiftAssessment 目标把位 ${assessment.toPosition} 与手型 " +
                "${to.shape.position} 不一致"
        }
        return evaluateTransitionTotalShapes(
            fromShape = from.shape,
            fromOnsetMs = from.onsetMs,
            toShape = to.shape,
            toOnsetMs = to.onsetMs,
            assessment = assessment,
            voiceLinks = voiceLinks,
            fromContext = fromContext,
            toContext = toContext,
            trend = trend,
            openStringContext = openStringContext,
        )
    }

    /**
     * R124：束搜索内层只需要手型与来源 onset（duration 不参与任何软代价，
     * [voiceLeadingCost] 也只读手型）。这个重载省掉逐转移临时构造的
     * [HandShapeStep]；上面的公开入口保留原来的参数校验后转到这里，数值相同。
     */
    internal fun evaluateTransitionTotalShapes(
        fromShape: HandShape,
        fromOnsetMs: Double,
        toShape: HandShape,
        toOnsetMs: Double,
        assessment: ShiftAssessment,
        voiceLinks: List<VoiceLink> = emptyList(),
        fromContext: SoftCostEventContext = SoftCostEventContext.NONE,
        toContext: SoftCostEventContext = SoftCostEventContext.NONE,
        trend: PhraseTrendContext? = null,
        openStringContext: OpenStringRouteContext? = null,
    ): Double {
        require(toOnsetMs > fromOnsetMs) {
            "相邻事件的 onset 必须严格递增：$fromOnsetMs → $toOnsetMs"
        }
        require(assessment.fromPosition == fromShape.position) {
            "传入的 ShiftAssessment 源把位 ${assessment.fromPosition} 与手型 " +
                "${fromShape.position} 不一致"
        }
        require(assessment.toPosition == toShape.position) {
            "传入的 ShiftAssessment 目标把位 ${assessment.toPosition} 与手型 " +
                "${toShape.position} 不一致"
        }
        return transitionTotalCore(
            fromShape = fromShape,
            toShape = toShape,
            shiftDistance = assessment.fretDistance,
            shiftRatio = assessment.ratio,
            shiftIsLargeJump = assessment.isLargeJump,
            shiftLargeJumpFrets = assessment.largeJumpFrets,
            shiftEffectiveFrom = assessment.effectiveFromFret,
            shiftEffectiveTo = assessment.effectiveToFret,
            voiceLinks = voiceLinks,
            fromContext = fromContext,
            toContext = toContext,
            trend = trend,
            openStringContext = openStringContext,
        )
    }

    /**
     * R127：与 [evaluateTransitionTotalShapes] 数值相同，但直接读束搜索复用的
     * [ShiftScout]，不再构造带校验的 [ShiftAssessment]。调用方已持有同一个
     * [HardConstraintFilter] 的配置并用 [HardConstraintFilter.assessTransitionInto]
     * 填好草稿；这里只计算软代价，不再重复要求源/目标把位对齐。
     */
    internal fun evaluateTransitionTotalShapesWithScout(
        fromShape: HandShape,
        toShape: HandShape,
        shift: ShiftScout,
        voiceLinks: List<VoiceLink> = emptyList(),
        fromContext: SoftCostEventContext = SoftCostEventContext.NONE,
        toContext: SoftCostEventContext = SoftCostEventContext.NONE,
        trend: PhraseTrendContext? = null,
        openStringContext: OpenStringRouteContext? = null,
    ): Double = transitionTotalCore(
        fromShape = fromShape,
        toShape = toShape,
        shiftDistance = shift.fretDistance,
        shiftRatio = shift.ratio,
        shiftIsLargeJump = shift.isLargeJump,
        shiftLargeJumpFrets = shift.largeJumpFrets,
        shiftEffectiveFrom = shift.effectiveFromFret,
        shiftEffectiveTo = shift.effectiveToFret,
        voiceLinks = voiceLinks,
        fromContext = fromContext,
        toContext = toContext,
        trend = trend,
        openStringContext = openStringContext,
    )

    private fun transitionTotalCore(
        fromShape: HandShape,
        toShape: HandShape,
        shiftDistance: Int,
        shiftRatio: Double,
        shiftIsLargeJump: Boolean,
        shiftLargeJumpFrets: Int,
        shiftEffectiveFrom: Int,
        shiftEffectiveTo: Int,
        voiceLinks: List<VoiceLink>,
        fromContext: SoftCostEventContext,
        toContext: SoftCostEventContext,
        trend: PhraseTrendContext?,
        openStringContext: OpenStringRouteContext?,
    ): Double {
        val tension = tensionOf(toShape)
        val stretch = weights.stretch * stretchCost(tension, toShape, null)
        val open = weights.openString * combinedOpenCost(
            from = fromShape,
            to = toShape,
            toContext = toContext,
            route = openStringContext,
            details = null,
        )
        val common = weights.commonPattern * commonPatternCostTotal(toShape)
        val baseShift = shiftCostTotal(shiftDistance, shiftRatio, shiftIsLargeJump, shiftLargeJumpFrets)
        val shift = weights.shift * (
            baseShift + trendCostTotal(shiftDistance, shiftEffectiveFrom, shiftEffectiveTo, baseShift, trend)
        )
        val retention = weights.retention * retentionCost(fromShape, toShape, null)
        val voice = weights.voiceLeading * voiceLeadingCost(
            fromShape = fromShape,
            toShape = toShape,
            links = voiceLinks,
            fromContext = fromContext,
            toContext = toContext,
            details = null,
        )
        // 求和顺序与 FingeringCostBreakdown.total 一致。
        return shift + stretch + retention + voice + 0.0 + common + open
    }

    // ── 1. 换把 ───────────────────────────────────────────────────────────

    /**
     * 路线 §4.4 的**乐句趋势代价**（F-03），加在第 1 项换把（契约 `move`）里。
     *
     * 只对真实的把位变化计费（`fretDistance == 0` 时恒 0），按 `baseShift`（基础换把 +
     * 时间项 + 大跳项）的倍数追加：
     *
     * | 趋势 | 换把方向 | 追加倍数 |
     * |---|---|---|
     * | 上行（首末差 ≥ +7） | 向上 | `strength × progress`（越早越省 → 提前换把） |
     * | 上行 | 向下 | `strength × 1`（与趋势相反的移动加价） |
     * | 下行（首末差 ≤ −7） | 向下 | `strength × (1 − progress)`（越晚越省 → 延迟换把） |
     * | 下行 | 向上 | `strength × 1` |
     * | 环绕 | 任意 | `2`（合计 ×3，路线原文「换把惩罚 ×3」） |
     * | 平缓 | 任意 | 0 |
     *
     * `strength` 由幅度定强弱（`min(1, |首末差| / 12)`；环绕恒 1），`progress` 是目标
     * 事件在乐句里的 0..1 进度。方向按**有效品位**（`max(1, position)`）比较，与
     * [ShiftAssessment.fretDistance] 同口径（0 与 1 同属第一把位，不互相算方向变化）。
     *
     * 结果恒非负；`details` 非空时追加一条 `subKind = "phrase_trend"` 的明细，
     * 与 [evaluateTransitionTotal] 用同一公式，保证排序数值与明细逐位一致。
     */
    private fun trendCost(
        assessment: ShiftAssessment,
        baseShift: Double,
        trend: PhraseTrendContext?,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        if (trend == null || !trend.isActive) return 0.0
        if (assessment.fretDistance <= 0 || baseShift <= 0.0) return 0.0
        val movingUp = assessment.effectiveToFret > assessment.effectiveFromFret
        val factor = when (trend.kind) {
            PhraseTrendKind.UP -> if (movingUp) trend.progress else 1.0
            PhraseTrendKind.DOWN -> if (!movingUp) 1.0 - trend.progress else 1.0
            PhraseTrendKind.ARC -> 2.0
            PhraseTrendKind.FLAT -> 0.0
        }
        val extra = baseShift * trend.strength * factor
        if (extra <= 0.0) return 0.0
        if (details != null) {
            val timing = when (trend.kind) {
                PhraseTrendKind.UP ->
                    if (movingUp) "上行乐句提前换把（进度 ${formatCost(trend.progress)}）"
                    else "上行乐句里向下换把（与趋势相反）"
                PhraseTrendKind.DOWN ->
                    if (!movingUp) "下行乐句延迟换把（进度 ${formatCost(trend.progress)}）"
                    else "下行乐句里向上换把（与趋势相反）"
                PhraseTrendKind.ARC -> "环绕型乐句换把惩罚 ×3"
                PhraseTrendKind.FLAT -> "平缓乐句"
            }
            details += SoftCostDetail(
                item = SoftCostItem.SHIFT,
                subKind = "phrase_trend",
                description = "乐句趋势代价：$timing，强度 ${formatCost(trend.strength)}，" +
                    "基础换把成本 ${formatCost(baseShift)} × 倍数 " +
                    "${formatCost(trend.strength * factor)} = ${formatCost(extra)}",
                value = extra,
                fromPosition = assessment.fromPosition,
                toPosition = assessment.toPosition,
            )
        }
        return extra
    }

    /** R127：[trendCost] 的无评估对象快路；数值与公开/明细路径同一公式。 */
    private fun trendCostTotal(
        fretDistance: Int,
        effectiveFromFret: Int,
        effectiveToFret: Int,
        baseShift: Double,
        trend: PhraseTrendContext?,
    ): Double {
        if (trend == null || !trend.isActive) return 0.0
        if (fretDistance <= 0 || baseShift <= 0.0) return 0.0
        val movingUp = effectiveToFret > effectiveFromFret
        val factor = when (trend.kind) {
            PhraseTrendKind.UP -> if (movingUp) trend.progress else 1.0
            PhraseTrendKind.DOWN -> if (!movingUp) 1.0 - trend.progress else 1.0
            PhraseTrendKind.ARC -> 2.0
            PhraseTrendKind.FLAT -> 0.0
        }
        val extra = baseShift * trend.strength * factor
        return if (extra <= 0.0) 0.0 else extra
    }

    private fun shiftCost(
        assessment: ShiftAssessment,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        val parameters = rules.shift
        if (assessment.fretDistance == 0) {
            if (details != null) {
                details += SoftCostDetail(
                    item = SoftCostItem.SHIFT,
                    subKind = "same_position",
                    description = "把位不变（${assessment.fromPosition}→${assessment.toPosition}），" +
                        "不需换把，本项为 0",
                    value = 0.0,
                    fromPosition = assessment.fromPosition,
                    toPosition = assessment.toPosition,
                )
            }
            return 0.0
        }

        // 基础换把位成本：与时间无关，恒定按品距计费。它回答「这次换把本身有多贵」，
        // 时间项回答「这次换把有多赶」；两层相加而不是互相替代。
        val baseCost = parameters.basePositionCost * assessment.fretDistance
        val excess = max(0.0, assessment.ratio - parameters.freeRatio)
        val ratioCost = parameters.ratioScale * excess.pow(parameters.ratioExponent)
        val jumpCost = if (assessment.isLargeJump) {
            parameters.largeJumpExtra *
                (assessment.fretDistance - assessment.largeJumpFrets + 1)
        } else {
            0.0
        }
        val total = baseCost + ratioCost + jumpCost

        if (details != null) {
            details += SoftCostDetail(
                item = SoftCostItem.SHIFT,
                subKind = "base",
                description = "换把 ${assessment.fromPosition}→${assessment.toPosition} 把位" +
                    "（移动 ${assessment.fretDistance} 品）：基础换把成本 " +
                    "${assessment.fretDistance} 品 × " +
                    "${formatCost(parameters.basePositionCost)} = ${formatCost(baseCost)}" +
                    "（左手移动、音色断层与落点风险，与时间余量无关）",
                value = baseCost,
                fromPosition = assessment.fromPosition,
                toPosition = assessment.toPosition,
            )
            details += SoftCostDetail(
                item = SoftCostItem.SHIFT,
                subKind = "time",
                description = "换把 ${assessment.fromPosition}→${assessment.toPosition} 把位" +
                    "（${assessment.fretDistance} 品）：可用 ${formatCost(assessment.availableMs)} ms / " +
                    "需要 ${formatCost(assessment.requiredMs)} ms，ratio=${formatCost(assessment.ratio)}；" +
                    "超出舒适阈值 ${formatCost(parameters.freeRatio)} 的 " +
                    "${formatCost(excess)} 按 ^${formatCost(parameters.ratioExponent)} 计 " +
                    "${formatCost(ratioCost)}",
                value = ratioCost,
                fromPosition = assessment.fromPosition,
                toPosition = assessment.toPosition,
            )
            if (jumpCost > 0.0) {
                details += SoftCostDetail(
                    item = SoftCostItem.SHIFT,
                    subKind = "large_jump",
                    description = "大跳提示：${assessment.fretDistance} 品 >= " +
                        "${assessment.largeJumpFrets} 品，超出 " +
                        "${assessment.fretDistance - assessment.largeJumpFrets + 1} 品 × " +
                        "${formatCost(parameters.largeJumpExtra)} = ${formatCost(jumpCost)}",
                    value = jumpCost,
                    fromPosition = assessment.fromPosition,
                    toPosition = assessment.toPosition,
                )
            }
        }
        return total
    }

    /** R127：[shiftCost] 的无评估对象快路；无明细时的三项相加公式与明细路径相同。 */
    private fun shiftCostTotal(
        fretDistance: Int,
        ratio: Double,
        isLargeJump: Boolean,
        largeJumpFrets: Int,
    ): Double {
        if (fretDistance == 0) return 0.0
        val parameters = rules.shift
        val baseCost = parameters.basePositionCost * fretDistance
        val excess = max(0.0, ratio - parameters.freeRatio)
        val ratioCost = parameters.ratioScale * excess.pow(parameters.ratioExponent)
        val jumpCost = if (isLargeJump) {
            parameters.largeJumpExtra * (fretDistance - largeJumpFrets + 1)
        } else {
            0.0
        }
        return baseCost + ratioCost + jumpCost
    }

    // ── 2. 伸展 ───────────────────────────────────────────────────────────

    private fun stretchCost(
        tension: TensionCost,
        shape: HandShape,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        val cost = tension.stretchCost * rules.stretch.scale
        if (details != null) {
            val description = if (tension.stretchCost == 0.0) {
                "伸展在舒适范围内（T-0201 stretchCost=0）"
            } else {
                val pair = tension.dominantPair
                val pairText = if (pair == null) {
                    "无手指对明细"
                } else {
                    "${pair.lowFinger.symbol}${pair.lowFret}品 → " +
                        "${pair.highFinger.symbol}${pair.highFret}品，跨 ${pair.spanFrets} 品" +
                        "（自然 ${pair.naturalSpanFrets} + 余量 " +
                        "${formatCost(pair.comfortableExtraFrets)}），超出 " +
                        "${formatCost(pair.excessFrets)} 品"
                }
                "伸展 ${formatCost(tension.stretchCost)} 点 × 缩放 " +
                    "${formatCost(rules.stretch.scale)} = ${formatCost(cost)}；$pairText"
            }
            details += SoftCostDetail(
                item = SoftCostItem.STRETCH,
                subKind = "tension",
                description = description,
                value = cost,
                fromPosition = shape.position,
                toPosition = shape.position,
            )
        }
        return cost
    }

    // ── 3. 空弦偏好 ───────────────────────────────────────────────────────

    /**
     * 空弦分项的合计原始代价：事件内静态项 + 同弦消音 + 路线 §6.4 的乐句语境规则。
     *
     * 事件合计夹到非负——契约 `cost_breakdown.position` 必须 ≥ 0，且「加分」只在空弦
     * 分项内部抵消，不能把别的分项抵消掉。明细里每条仍如实保留正负号。
     */
    private fun combinedOpenCost(
        from: HandShape,
        to: HandShape,
        toContext: SoftCostEventContext,
        route: OpenStringRouteContext?,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        val staticOpen = if (details == null) {
            openStringCostTotal(to, toContext)
        } else {
            openStringCost(to, toContext, details)
        }
        val damping = if (details == null) {
            openStringDampingTotal(from, to)
        } else {
            openStringDamping(from, to, details)
        }
        val route = if (details == null) {
            openStringRouteTotal(from, to, route)
        } else {
            openStringRouteCost(from, to, route, details)
        }
        val raw = staticOpen +
            damping +
            route
        return max(0.0, raw)
    }

    /**
     * R125：束搜索的每次转移都要算空弦乐句语境，但不需要明细。原带明细版本用局部函数
     * 修改捕获的 `total`，JVM 上每次调用会分配一个 `Ref$DoubleRef`。这里用普通循环
     * 直接算同一个和；`details` 版本保留，说明文字与排序完全不变。
     */
    private fun openStringRouteTotal(
        from: HandShape,
        to: HandShape,
        context: OpenStringRouteContext?,
    ): Double {
        if (context == null) return 0.0
        val parameters = rules.openString
        val threshold = parameters.highPositionFret
        val fromMelody = context.fromMelodyNoteIndex?.let { from.placementFor(it) }
        val toMelody = context.toMelodyNoteIndex?.let { to.placementFor(it) }
        var total = 0.0
        if (toMelody != null && fromMelody != null) {
            total += openStringNeighbourAmount(toMelody, fromMelody, threshold, parameters)
            total += openStringNeighbourAmount(fromMelody, toMelody, threshold, parameters)
        }
        if (
            context.samePhrase &&
            from.openPlacements.isNotEmpty() &&
            to.openPlacements.isNotEmpty()
        ) {
            val penalty = parameters.consecutiveOpenPenalty
            if (penalty > 0.0) total += penalty
        }
        return total
    }

    /** 单个「旋律空弦 ↔ 邻音」调整量；与 [openStringRouteCost] 的明细版同判定。 */
    private fun openStringNeighbourAmount(
        open: FingerPlacement,
        neighbour: FingerPlacement,
        threshold: Int,
        parameters: OpenStringCostParameters,
    ): Double {
        if (!open.isOpen || neighbour.isOpen) return 0.0
        if (neighbour.stringNumber == open.stringNumber && neighbour.fret >= threshold) {
            val bonus = parameters.sameStringHighNeighborBonus
            return if (bonus > 0.0) -bonus else 0.0
        }
        if (abs(neighbour.stringNumber - open.stringNumber) == 1) {
            val penalty = parameters.adjacentStringPenalty
            return if (penalty > 0.0) penalty else 0.0
        }
        return 0.0
    }

    /**
     * 路线 §6.4 的空弦乐句语境规则（T-0203，2026-12-16）。
     *
     * | 场景 | 方向 | 计入方式 |
     * |---|---|---|
     * | 旋律空弦，相邻旋律音在同弦 `>= highPositionFret` 品 | 加分（−） | 逐邻音 |
     * | 旋律空弦，相邻旋律音在相邻弦的按弦音 | 小幅减分（+） | 逐邻音 |
     * | 同一乐句内相邻事件都含空弦 | 明显减分（+） | 每次转移一次 |
     *
     * 「周围」= 前一个事件与后一个事件的旋律音；前邻在当前转移里算，后邻在下一个转移
     * 里算（即从事件作为 `from` 时补记），因此 `evaluateTransition` 与
     * `buildCandidate` 用同一对 `from`/`to` 得到同一数值。相邻弦规则只看**按弦**的
     * 邻音——两个空弦相邻属于「连续多个空弦」，不重复计。低音空弦的抵扣由角色语境
     * （`bassRelief`）处理，不在这里重复。
     */
    private fun openStringRouteCost(
        from: HandShape,
        to: HandShape,
        context: OpenStringRouteContext?,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        if (context == null) return 0.0
        val parameters = rules.openString
        val threshold = parameters.highPositionFret
        val fromMelody = context.fromMelodyNoteIndex?.let { from.placementFor(it) }
        val toMelody = context.toMelodyNoteIndex?.let { to.placementFor(it) }
        var total = 0.0

        fun neighbourAdjustment(
            open: FingerPlacement,
            neighbour: FingerPlacement,
            openIsTo: Boolean,
        ) {
            if (!open.isOpen || neighbour.isOpen) return
            val bonusSubKind = "open.route64.same_string_high"
            val adjacentSubKind = "open.route64.adjacent_string"
            if (neighbour.stringNumber == open.stringNumber && neighbour.fret >= threshold) {
                val bonus = parameters.sameStringHighNeighborBonus
                if (bonus <= 0.0) return
                total -= bonus
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.OPEN_STRING,
                        subKind = bonusSubKind,
                        description = "路线 §6.4：旋律空弦 ${open.stringNumber} 弦 ${open.pitchName} 的" +
                            "${if (openIsTo) "前" else "后"}邻旋律音是同弦 ${neighbour.fret} 品的高把位音，" +
                            "空弦反而音色更亮：加分 ${formatCost(bonus)}",
                        value = -bonus,
                        fromNoteIndex = if (openIsTo) {
                            context.fromMelodyNoteIndex
                        } else {
                            context.toMelodyNoteIndex
                        },
                        toNoteIndex = if (openIsTo) {
                            context.toMelodyNoteIndex
                        } else {
                            context.fromMelodyNoteIndex
                        },
                    )
                }
            } else if (abs(neighbour.stringNumber - open.stringNumber) == 1) {
                val penalty = parameters.adjacentStringPenalty
                if (penalty <= 0.0) return
                total += penalty
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.OPEN_STRING,
                        subKind = adjacentSubKind,
                        description = "路线 §6.4：旋律空弦 ${open.stringNumber} 弦 ${open.pitchName} 的" +
                            "${if (openIsTo) "前" else "后"}邻旋律音在相邻的 ${neighbour.stringNumber} 弦，" +
                            "音色跳变：小幅减分 ${formatCost(penalty)}",
                        value = penalty,
                        fromNoteIndex = if (openIsTo) {
                            context.fromMelodyNoteIndex
                        } else {
                            context.toMelodyNoteIndex
                        },
                        toNoteIndex = if (openIsTo) {
                            context.toMelodyNoteIndex
                        } else {
                            context.fromMelodyNoteIndex
                        },
                    )
                }
            }
        }

        if (toMelody != null && fromMelody != null) {
            neighbourAdjustment(open = toMelody, neighbour = fromMelody, openIsTo = true)
            neighbourAdjustment(open = fromMelody, neighbour = toMelody, openIsTo = false)
        }

        if (
            context.samePhrase &&
            from.openPlacements.isNotEmpty() &&
            to.openPlacements.isNotEmpty()
        ) {
            val penalty = parameters.consecutiveOpenPenalty
            if (penalty > 0.0) {
                total += penalty
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.OPEN_STRING,
                        subKind = "open.route64.consecutive",
                        description = "路线 §6.4：同一乐句内连续多个空弦（前事件空弦 " +
                            "${from.openPlacements.size} 个、本事件空弦 ${to.openPlacements.size} 个），" +
                            "失去音色控制：明显减分 ${formatCost(penalty)}",
                        value = penalty,
                        fromPosition = from.position,
                        toPosition = to.position,
                    )
                }
            }
        }
        return total
    }

    private fun openStringCost(
        shape: HandShape,
        context: SoftCostEventContext,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        val parameters = rules.openString
        var total = 0.0
        var components = 0

        for (placement in shape.placements) {
            val noteIndex = placement.noteIndex
            val role = context.roleOf(noteIndex)
            if (placement.isOpen) {
                val treble = if (placement.stringNumber <= parameters.trebleMaxString) {
                    parameters.trebleExtra
                } else {
                    0.0
                }
                val melody = if (role == VoiceRole.MELODY) parameters.melodyExtra else 0.0
                val sustained = if (context.isLong(noteIndex)) parameters.sustainedExtra else 0.0
                val relief = if (role == VoiceRole.BASS) parameters.bassRelief else 0.0
                val beforeClamp = parameters.timbrePenalty +
                    parameters.controlPenalty + treble + melody + sustained - relief
                // 路线 §6.4：空弦的特殊项可正可负——低音抵扣可以让单项为负；分项合计
                // 在事件末尾夹到非负（契约 position ≥ 0），明细保留真实符号。
                val contribution = beforeClamp
                total += contribution
                components += 1
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.OPEN_STRING,
                        subKind = "open.s${placement.stringNumber}",
                        description = "空弦 ${placement.stringNumber} 弦 ${placement.pitchName}" +
                            "（${roleName(role)}${if (context.isLong(noteIndex)) "、长音" else ""}）：" +
                            "音色 ${formatCost(parameters.timbrePenalty)} + " +
                            "控制 ${formatCost(parameters.controlPenalty)} + " +
                            "高音弦 ${formatCost(treble)} + " +
                            "旋律 ${formatCost(melody)} + " +
                            "长音 ${formatCost(sustained)} − " +
                            "低音抵扣 ${formatCost(relief)} = ${formatCost(beforeClamp)}，" +
                            "（分项合计夹到非负）",
                        value = contribution,
                        fromNoteIndex = noteIndex,
                    )
                }
            } else if (hasOpenAlternative(shape, placement)) {
                // 只有「旋律长音」才有明确的音乐理由放弃空弦（揉弦、音色对比、保持控制）。
                // 短音上按弦没有理由：空弦省力且共鸣更好，机会成本不打折。
                val justifiedByLongMelody =
                    role == VoiceRole.MELODY && context.isLong(noteIndex)
                val justification = if (justifiedByLongMelody) {
                    parameters.melodyStopJustification
                } else {
                    1.0
                }
                val contribution = parameters.stoppedOpportunity * justification
                total += contribution
                components += 1
                if (details != null) {
                    val why = if (justifiedByLongMelody) {
                        "旋律长音的揉弦/音色理由"
                    } else {
                        "没有音乐理由"
                    }
                    details += SoftCostDetail(
                        item = SoftCostItem.OPEN_STRING,
                        subKind = "stopped.s${placement.stringNumber}",
                        description = "${placement.stringNumber} 弦 ${placement.pitchName} 本来可用" +
                            "空弦替代，现在按在 ${placement.fret} 品" +
                            "（${roleName(role)}，$why，折扣 ${formatCost(justification)}）：" +
                            "机会成本 ${formatCost(parameters.stoppedOpportunity)} × " +
                            "${formatCost(justification)} = ${formatCost(contribution)}",
                        value = contribution,
                        fromNoteIndex = noteIndex,
                    )
                }
            }
        }

        if (components == 0 && details != null) {
            details += SoftCostDetail(
                item = SoftCostItem.OPEN_STRING,
                subKind = "none",
                description = "本手型没有空弦音，也没有可用空弦替代的按弦音" +
                    "（前一事件空弦的消音另计）",
                value = 0.0,
                fromPosition = shape.position,
                toPosition = shape.position,
            )
        }
        return max(0.0, total)
    }

    /**
     * 某个按弦音是否存在**未被占用**的空弦同音位置。
     *
     * 只查 `fretboard.positionsFor(midi)` 里的 0 品位置；如果那根弦已经被本手型的另一个
     * 音占用（同音重复/不同音），就不能「改用空弦」，机会成本不成立。这个检查避免把
     * 一个物理上换不过去的音算成「本来能空弦」。
     */
    private fun hasOpenAlternative(shape: HandShape, placement: FingerPlacement): Boolean {
        // 泛音的实际发声音高不等于按弦位置的音高，不能用「同音高有没有空弦」来算
        // 机会成本；泛音本身也不是可用空弦替代的普通按法。
        if (placement.candidate.harmonicNode != null) return false
        val usedStrings = usedStringsMaskOf(shape)
        val barre = shape.barre
        for (position in fretboard.positionsFor(placement.candidate.midi)) {
            if (
                position.isOpen &&
                position.stringNumber != placement.stringNumber &&
                (usedStrings and (1 shl position.stringNumber)) == 0 &&
                (barre == null || !barre.covers(position.stringNumber))
            ) {
                return true
            }
        }
        return false
    }

    private fun usedStringsMaskOf(shape: HandShape): Int {
        val key = shape.physicalKey
        val cached = usedStringsMaskCache.get(key)
        if (cached != null) return cached
        var mask = 0
        for (index in shape.placements.indices) {
            mask = mask or (1 shl shape.placements[index].stringNumber)
        }
        usedStringsMaskCache.put(key, mask)
        return mask
    }

    /**
     * 前一事件空弦、后一事件把同一根弦按掉：必须消音。
     *
     * 只处理「空弦 → 按弦」这一种明确冲突；「空弦后什么都不弹」可能允许它自然衰减，
     * 没有和声/右手信息时不做猜测。
     */
    private fun openStringDamping(
        from: HandShape,
        to: HandShape,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        if (from.openPlacements.isEmpty() || to.stops.isEmpty()) return 0.0
        val stoppedByString = to.stops.associateBy { it.stringNumber }
        var total = 0.0
        val barre = to.barre
        for (source in from.openPlacements.sortedBy { it.stringNumber }) {
            val target = stoppedByString[source.stringNumber]
            val coveredByBarre = barre?.covers(source.stringNumber) == true
            if (target == null && !coveredByBarre) continue
            val cost = rules.openString.stringReuseDamping
            total += cost
            if (details != null) {
                val targetText = if (target != null) {
                    "本手型按到 ${target.fret} 品"
                } else {
                    "本手型被 ${barre?.fret} 品横按覆盖（该弦没有单独落位）"
                }
                details += SoftCostDetail(
                    item = SoftCostItem.OPEN_STRING,
                    subKind = "damping.s${source.stringNumber}",
                    description = "上一手型 ${source.stringNumber} 弦空弦 ${source.pitchName}，" +
                        "$targetText：必须消音，计 ${formatCost(cost)}",
                    value = cost,
                    fromPosition = from.position,
                    toPosition = to.position,
                    fromNoteIndex = source.noteIndex,
                    toNoteIndex = target?.noteIndex,
                )
            }
        }
        return total
    }

    /**
     * R125：不带明细时不必为每次转移建 `associateBy` 的 Map 和按弦号排序的新表。
     * 每个空弦音命中同一根弦的按弦/横按时加同一个固定代价，合计与带明细版一致。
     */
    private fun openStringDampingTotal(from: HandShape, to: HandShape): Double {
        if (from.openPlacements.isEmpty() || to.stops.isEmpty()) return 0.0
        val cost = rules.openString.stringReuseDamping
        val barre = to.barre
        var total = 0.0
        for (index in from.openPlacements.indices) {
            val source = from.openPlacements[index]
            var stopped = false
            for (stopIndex in to.stops.indices) {
                if (to.stops[stopIndex].stringNumber == source.stringNumber) {
                    stopped = true
                    break
                }
            }
            if (stopped || barre?.covers(source.stringNumber) == true) total += cost
        }
        return total
    }

    // ── 5. 常用指型（含横按物理压力） ─────────────────────────────────────

    private fun commonPatternCost(
        tension: TensionCost,
        shape: HandShape,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        val parameters = rules.commonPattern
        val barre = tension.barreCost * parameters.barreScale
        val signature = handShapePatternSignature(shape)
        val pattern = rules.patternsBySignature[signature]
        val patternCost = if (pattern != null) {
            parameters.knownPatternCost
        } else {
            parameters.unknownPatternCost
        }
        if (details != null) {
            if (pattern != null) {
                details += SoftCostDetail(
                    item = SoftCostItem.COMMON_PATTERN,
                    subKind = "known_pattern",
                    description = "命中标准指型「${pattern.name}」：固定代价 " +
                        "${formatCost(patternCost)}；横按物理压力 " +
                        "${formatCost(tension.barreCost)} × " +
                        "${formatCost(parameters.barreScale)} = ${formatCost(barre)}；合计 " +
                        "${formatCost(patternCost + barre)}",
                    value = patternCost + barre,
                    fromPosition = shape.position,
                    toPosition = shape.position,
                )
            } else {
                details += SoftCostDetail(
                    item = SoftCostItem.COMMON_PATTERN,
                    subKind = "unknown_pattern",
                    description = "未命中标准指型库（签名 $signature）：陌生形状 " +
                        "${formatCost(patternCost)}；横按物理压力 " +
                        "${formatCost(tension.barreCost)} × " +
                        "${formatCost(parameters.barreScale)} = ${formatCost(barre)}；合计 " +
                        "${formatCost(patternCost + barre)}",
                    value = patternCost + barre,
                    fromPosition = shape.position,
                    toPosition = shape.position,
                )
            }
        }
        return patternCost + barre
    }

    // ── 6. 保留指 ─────────────────────────────────────────────────────────

    private fun retentionCost(
        from: HandShape,
        to: HandShape,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        val parameters = rules.retention
        val fromFingers = fingerStates(from)
        val toFingers = fingerStates(to)
        var seenMask = 0
        var total = 0.0

        for (index in fromFingers.fingers.indices) {
            val number = fromFingers.fingers[index]
            seenMask = seenMask or (1 shl number)
            val sourceFret = fromFingers.fretByNumber[number]
            val sourceMask = fromFingers.stringMaskByNumber[number]
            val targetFret = toFingers.fretByNumber[number]
            if (targetFret < 0) {
                total += parameters.perRelease
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.RETENTION,
                        subKind = "release.$number",
                        description = "${LeftFinger.ofNumber(number).symbol} 释放（原 " +
                            "${fingerStringLabel(sourceMask)} 弦 $sourceFret 品），计 " +
                            "${formatCost(parameters.perRelease)}",
                        value = parameters.perRelease,
                        fromNoteIndex = null,
                        fromPosition = from.position,
                        toPosition = to.position,
                    )
                }
            } else if (targetFret == sourceFret &&
                toFingers.stringMaskByNumber[number] == sourceMask
            ) {
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.RETENTION,
                        subKind = "retain.$number",
                        description = "${LeftFinger.ofNumber(number).symbol} 保留（" +
                            "${fingerStringLabel(sourceMask)} 弦 $sourceFret 品不动），本指为 0",
                        value = 0.0,
                        fromPosition = from.position,
                        toPosition = to.position,
                    )
                }
            } else {
                val fretDelta = abs(targetFret - sourceFret)
                val targetMask = toFingers.stringMaskByNumber[number]
                val stringDelta = stringMaskDistance(sourceMask, targetMask)
                val cost = parameters.perMove +
                    parameters.perFretMove * fretDelta +
                    parameters.perStringMove * stringDelta
                total += cost
                if (details != null) {
                    details += SoftCostDetail(
                        item = SoftCostItem.RETENTION,
                        subKind = "move.$number",
                        description = "${LeftFinger.ofNumber(number).symbol} 移动：" +
                            "${fingerStringLabel(sourceMask)} 弦 $sourceFret 品 → " +
                            "${fingerStringLabel(targetMask)} 弦 $targetFret 品；" +
                            "固定 ${formatCost(parameters.perMove)} + 品距 $fretDelta × " +
                            "${formatCost(parameters.perFretMove)} + 弦距 $stringDelta × " +
                            "${formatCost(parameters.perStringMove)} = ${formatCost(cost)}",
                        value = cost,
                        fromPosition = from.position,
                        toPosition = to.position,
                    )
                }
            }
        }

        for (index in toFingers.fingers.indices) {
            val number = toFingers.fingers[index]
            if ((seenMask and (1 shl number)) != 0) continue
            total += parameters.perNewPress
            if (details != null) {
                details += SoftCostDetail(
                    item = SoftCostItem.RETENTION,
                    subKind = "press.$number",
                    description = "${LeftFinger.ofNumber(number).symbol} 新按（" +
                        "${fingerStringLabel(toFingers.stringMaskByNumber[number])} 弦 " +
                        "${toFingers.fretByNumber[number]} 品），计 " +
                        "${formatCost(parameters.perNewPress)}",
                    value = parameters.perNewPress,
                    fromPosition = from.position,
                    toPosition = to.position,
                )
            }
        }

        if (fromFingers.fingers.isEmpty() && toFingers.fingers.isEmpty() && details != null) {
            details += SoftCostDetail(
                item = SoftCostItem.RETENTION,
                subKind = "none",
                description = "两个手型都没有按弦手指（全空弦/无按弦），本项为 0",
                value = 0.0,
                fromPosition = from.position,
                toPosition = to.position,
            )
        }
        return total
    }

    // ── 4. 声部连续性 ─────────────────────────────────────────────────────

    private fun voiceLeadingCost(
        fromShape: HandShape,
        toShape: HandShape,
        links: List<VoiceLink>,
        fromContext: SoftCostEventContext,
        toContext: SoftCostEventContext,
        details: MutableList<SoftCostDetail>?,
    ): Double {
        if (links.isEmpty()) {
            if (details != null) {
                details += SoftCostDetail(
                    item = SoftCostItem.VOICE_LEADING,
                    subKind = "none",
                    description = "没有提供声部连接，本项为 0（T-0203 可按声部填入）",
                    value = 0.0,
                    fromPosition = fromShape.position,
                    toPosition = toShape.position,
                )
            }
            return 0.0
        }

        val sorted = links.sortedBy { it.fromNoteIndex }
        require(sorted.map { it.fromNoteIndex }.distinct().size == sorted.size) {
            "同一个 fromNoteIndex 不能出现两次：${sorted.map { it.fromNoteIndex }}"
        }
        require(sorted.map { it.toNoteIndex }.distinct().size == sorted.size) {
            "同一个 toNoteIndex 不能出现两次（声部合并请拆成独立连接）：" +
                sorted.map { it.toNoteIndex }
        }
        for (link in sorted) {
            require(fromShape.placementFor(link.fromNoteIndex) != null) {
                "声部连接的源音 ${link.fromNoteIndex} 不在前一个手型里"
            }
            require(toShape.placementFor(link.toNoteIndex) != null) {
                "声部连接的目标音 ${link.toNoteIndex} 不在当前手型里"
            }
        }

        val parameters = rules.voiceLeading

        // 换把位成本在 SHIFT 项里按品距恒定计费（不依赖声部匹配），这里只计「声部线换了几
        // 根弦」。旧模型在这里再收一次 per_position_change，既与换把重复，又在单声部
        // 时间轴下永远拿不到成本。
        var total = 0.0
        for (link in sorted) {
            val source = fromShape.placementFor(link.fromNoteIndex)
                ?: error("前面已经校验过的源音又找不到了：${link.fromNoteIndex}")
            val target = toShape.placementFor(link.toNoteIndex)
                ?: error("前面已经校验过的目标音又找不到了：${link.toNoteIndex}")
            val stringDelta = abs(target.stringNumber - source.stringNumber)
            val role = linkRole(link, fromContext, toContext)
            val factor = roleFactor(role)
            val cost = parameters.perStringChange * stringDelta * factor
            total += cost
            if (details != null) {
                details += SoftCostDetail(
                    item = SoftCostItem.VOICE_LEADING,
                    subKind = "voice.${link.fromNoteIndex}",
                    description = "声部 ${link.fromNoteIndex}→${link.toNoteIndex}" +
                        "（${roleName(role)}）：${source.stringNumber} 弦 → " +
                        "${target.stringNumber} 弦，换 $stringDelta 根 × " +
                        "${formatCost(parameters.perStringChange)} × 系数 " +
                        "${formatCost(factor)} = ${formatCost(cost)}",
                    value = cost,
                    fromPosition = fromShape.position,
                    toPosition = toShape.position,
                    fromNoteIndex = link.fromNoteIndex,
                    toNoteIndex = link.toNoteIndex,
                )
            }
        }
        return total
    }

    private fun linkRole(
        link: VoiceLink,
        fromContext: SoftCostEventContext,
        toContext: SoftCostEventContext,
    ): VoiceRole {
        val target = toContext.roleOf(link.toNoteIndex)
        return if (target != VoiceRole.UNKNOWN) target else fromContext.roleOf(link.fromNoteIndex)
    }

    private fun roleFactor(role: VoiceRole): Double = when (role) {
        VoiceRole.MELODY -> rules.voiceLeading.melodyFactor
        VoiceRole.BASS -> rules.voiceLeading.bassFactor
        VoiceRole.INNER -> rules.voiceLeading.innerFactor
        VoiceRole.UNKNOWN -> rules.voiceLeading.unknownFactor
    }

    // ── 聚合 ──────────────────────────────────────────────────────────────

    private fun buildEvaluation(raw: SoftCostBreakdown): SoftCostEvaluation =
        SoftCostEvaluation(raw = raw, weighted = raw.weighted(weights))

    private fun aggregateRaw(steps: List<SoftCostSequenceStep>): SoftCostBreakdown {
        var shift = 0.0
        var stretch = 0.0
        var openString = 0.0
        var voiceLeading = 0.0
        var commonPattern = 0.0
        var retention = 0.0
        val details = ArrayList<SoftCostDetail>()
        for (step in steps) {
            val raw = step.evaluation.raw
            shift += raw.shift
            stretch += raw.stretch
            openString += raw.openString
            voiceLeading += raw.voiceLeading
            commonPattern += raw.commonPattern
            retention += raw.retention
            details += raw.details
        }
        return SoftCostBreakdown(
            shift = shift,
            stretch = stretch,
            openString = openString,
            voiceLeading = voiceLeading,
            commonPattern = commonPattern,
            retention = retention,
            details = details,
        )
    }

    private fun aggregateWeighted(steps: List<SoftCostSequenceStep>): FingeringCostBreakdown {
        var move = 0.0
        var stretch = 0.0
        var hold = 0.0
        var melody = 0.0
        var righthand = 0.0
        var barre = 0.0
        var position = 0.0
        val details = ArrayList<SoftCostDetail>()
        for (step in steps) {
            val weighted = step.evaluation.weighted
            move += weighted.move
            stretch += weighted.stretch
            hold += weighted.hold
            melody += weighted.melody
            righthand += weighted.righthand
            barre += weighted.barre
            position += weighted.position
            details += weighted.details
        }
        return FingeringCostBreakdown(
            move = move,
            stretch = stretch,
            hold = hold,
            melody = melody,
            righthand = righthand,
            barre = barre,
            position = position,
            details = details,
        )
    }

    // ── 手指状态 ──────────────────────────────────────────────────────────

    /**
     * R128：按手型物理键缓存的手指状态。只存 4 个手指的定长数组与弦位掩码，
     * 不再为每个手型建 LinkedHashMap / FingerState / List；
     * 保留指代价逐转移读取这些数组，比较弦集合时只需比较掩码。
     */
    private class FingerStates(
        /** 实际参与按弦的手指编号，升序（1..4）。 */
        val fingers: IntArray,
        /** 下标 1..4，-1 表示该手指未参与。 */
        val fretByNumber: IntArray,
        /** 下标 1..4，bit (stringNumber-1) 表示该手指横按/按住的弦。 */
        val stringMaskByNumber: IntArray,
    )

    private fun fingerStates(shape: HandShape): FingerStates {
        val key = shape.physicalKey
        val cached = fingerStateCache.get(key)
        if (cached != null) return cached
        val fretByNumber = IntArray(5) { -1 }
        val maskByNumber = IntArray(5)
        for (stopIndex in shape.stops.indices) {
            val stop = shape.stops[stopIndex]
            val finger = stop.finger ?: continue
            val number = finger.number
            fretByNumber[number] = stop.fret
            maskByNumber[number] = maskByNumber[number] or (1 shl (stop.stringNumber - 1))
        }
        var count = 0
        for (number in 1..4) if (maskByNumber[number] != 0) count++
        val fingers = IntArray(count)
        var cursor = 0
        for (number in 1..4) {
            if (maskByNumber[number] != 0) {
                fingers[cursor] = number
                cursor++
            }
        }
        val computed = FingerStates(fingers, fretByNumber, maskByNumber)
        fingerStateCache.put(key, computed)
        return computed
    }

    /** 两个弦位掩码之间最近弦距；查 64×64 表，热路径不建 List。 */
    private fun stringMaskDistance(a: Int, b: Int): Int = STRING_MASK_DISTANCE[a][b]

    private fun fingerStringLabel(mask: Int): String {
        val builder = StringBuilder(12)
        for (stringNumber in 1..6) {
            if (mask and (1 shl (stringNumber - 1)) == 0) continue
            if (builder.isNotEmpty()) builder.append('/')
            builder.append(stringNumber)
        }
        return builder.toString()
    }

    // ── 明细排序与展示 ────────────────────────────────────────────────────

    private fun sortDetails(details: List<SoftCostDetail>): List<SoftCostDetail> =
        details.sortedWith(DETAIL_ORDER)

    private fun roleName(role: VoiceRole): String = when (role) {
        VoiceRole.MELODY -> "旋律"
        VoiceRole.BASS -> "低音"
        VoiceRole.INNER -> "内声部"
        VoiceRole.UNKNOWN -> "角色未知"
    }

    companion object {
        /** 掩码 0 不会进入最小距离（调用方只对已参与手指的 mask 调用）。 */
        private val STRING_MASK_DISTANCE: Array<IntArray> = Array(64) { a ->
            IntArray(64) { b ->
                var best = FretboardTable.STRING_COUNT
                for (i in 1..6) {
                    if (a and (1 shl (i - 1)) == 0) continue
                    for (j in 1..6) {
                        if (b and (1 shl (j - 1)) == 0) continue
                        val distance = abs(i - j)
                        if (distance < best) best = distance
                    }
                }
                best
            }
        }

        /**
         * 软代价算法版本，供契约 `algo_version` 与 `rules_version` 一起记录/复现。
         *
         * 只要任一项公式形状变化（不是权重数值变化）就必须升版；权重变化由规则文件
         * 的 `version` 表达，不混进算法版本。
         *
         * 1.1.0：换把加基础换把位成本；声部项不再计换把；空弦按弦折扣只给旋律长音。
         * 1.3.0：空弦新增路线 §6.4 的乐句语境规则（同弦高把位邻音加分 / 相邻弦减分 /
         * 连续空弦减分），通过 [OpenStringRouteContext] 传入旋律下标与乐句归属；
         * 角色/长音语境仍随 `useVoiceContext` 开关，不因本项默认打开。
         */
        const val ALGO_VERSION: String = "fingering-soft-cost/1.3.0"

        /**
         * 明细的稳定排序：六项枚举顺序 → 细分名 → 音下标 → 把位。
         *
         * 用稳定排序；同一 key 的多条明细保持构造顺序。浮点求和顺序由这个顺序固定。
         */
        private val DETAIL_ORDER: Comparator<SoftCostDetail> = compareBy(
            { it.item.ordinal },
            { it.subKind },
            { it.fromNoteIndex ?: -1 },
            { it.toNoteIndex ?: -1 },
            { it.fromPosition ?: -1 },
            { it.toPosition ?: -1 },
        )
    }
}
