package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable

/**
 * 手型里的「一个音落在哪里、由哪根手指按」。
 *
 * 直接持有 T-0104 的 [FretCandidate]，不复制弦号/品位/音高，避免出现「候选说 3 弦 5 品、
 * 手型说 3 弦 4 品」的两套事实。[finger] 覆盖了候选自带的
 * [FretCandidate.leftFinger] 初判——那只是单音枚举时的自然假设，手型里必须按手型
 * 重排（任务卡的前提 2）。
 *
 * @property noteIndex 这是输入的第几个音（0 基，对应 [HandShapeEnumerator.enumerate]
 *   的候选组下标）。手型的落位按它升序存放。
 * @property candidate 指板表上的候选按法。
 * @property finger 左手手指；空弦为 `null`（契约 `left_finger` 同语义）。
 */
data class FingerPlacement(
    val noteIndex: Int,
    val candidate: FretCandidate,
    val finger: LeftFinger?,
) {

    init {
        require(noteIndex >= 0) { "noteIndex 不能为负：$noteIndex" }
        require(candidate.isOpen == (finger == null)) {
            "空弦没有左手手指、按弦必须有手指：noteIndex=$noteIndex，" +
                "${candidate.stringNumber} 弦 ${candidate.fret} 品，finger=$finger"
        }
    }

    /** 弦号 1..6（1 = 最细弦）。 */
    val stringNumber: Int get() = candidate.stringNumber

    /** 品位 0..19（0 = 空弦）。 */
    val fret: Int get() = candidate.fret

    /** 是否空弦。 */
    val isOpen: Boolean get() = candidate.isOpen

    /** 带八度的升号音名，如 `"E4"`。 */
    val pitchName: String get() = candidate.pitchName

    override fun toString(): String = "$noteIndex:${stringNumber}弦${fret}品" +
        (finger?.let { "(${it.symbol})" } ?: "(空弦)")
}

/**
 * 一次**横按**：⓵（食指）用同一根手指按住同一品上的多根弦。
 *
 * ## 用 [stringRange] 而不是「按住的弦的集合」
 *
 * 食指横按是一根手指**横躺**在指板上，它压在弦上的是一个**连续区间**，不是任意点集。
 * 所以覆盖范围用 `IntRange` 表示，两端都包含，且 `first <= last`（弦号 1 = 最细弦）。
 *
 * 区间内三种弦都合法：
 * - 被 ⓵ 按响（[stoppedStringCount] 计入）；
 * - 被别的手指按在**更高**的品上（F 大调里 4/5 弦 3 品就压在 1 品横按之上）；
 * - 不发声（被横按或手掌闷掉，演奏里很常见）。
 *
 * 区间内**不能有空弦**：空弦是「不被任何手指按住」的状态，横按的手指一定会把它按在
 * 横按品上，那个音就不是空弦音了。这一条由 [HandShape] 校验。
 *
 * ## 大横按 vs 部分横按
 *
 * | 名称 | 判定 | 例 |
 * |---|---|---|
 * | 大横按 full barre | [stringRange] 覆盖全部 6 根弦 | F 大调 1 品：⓵ 按 1/2/6 弦，区间 1..6 |
 * | 部分横按 partial barre | 覆盖区间不足 6 根弦 | 省略 6 弦的 F：⓵ 只压 1..2 弦 |
 *
 * ⚠ 这把「大/部分」按**物理覆盖的弦数**切分，不是按演奏术语切分：只差 6 弦不弹的
 * 5 弦横按，物理上仍是「手指横躺 5 根弦」，本类判为部分横按（`isFull == false`），
 * 而不少教材会直接叫它大横按。这个分歧必须写进交接说明——调代价时如果有影响，
 * 请用 [coveredStringCount] 自己再判一次。
 *
 * @property fret 横按品位 1..19。
 * @property stringRange 覆盖的连续弦号区间（两端含）。
 * @property stoppedStringCount ⓵ 真正按响的弦数，>= 2（只有 1 根就不叫横按，是普通按弦）。
 */
data class Barre(
    val fret: Int,
    val stringRange: IntRange,
    val stoppedStringCount: Int,
) {

    init {
        require(fret in 1..FretboardTable.MAX_FRET) {
            "横按品位必须在 1..${FretboardTable.MAX_FRET}，实际 $fret"
        }
        require(!stringRange.isEmpty()) { "横按覆盖区间不能为空" }
        require(
            stringRange.first in 1..FretboardTable.STRING_COUNT &&
                stringRange.last in 1..FretboardTable.STRING_COUNT
        ) { "横按覆盖区间越界：$stringRange" }
        require(stringRange.first <= stringRange.last) {
            "横按覆盖区间必须升序：$stringRange"
        }
        require(stoppedStringCount in 2..coveredStringCount) {
            "横按至少按响 2 根弦，且不能超过覆盖的 $coveredStringCount 根弦：" +
                "stopped=$stoppedStringCount，range=$stringRange"
        }
    }

    /** 覆盖区间的弦数（2..6）。 */
    val coveredStringCount: Int get() = stringRange.last - stringRange.first + 1

    /** 是否覆盖全部 6 根弦。 */
    val isFull: Boolean get() = coveredStringCount == FretboardTable.STRING_COUNT

    /** 是否是部分横按（覆盖不足 6 根弦）。 */
    val isPartial: Boolean get() = !isFull

    /** 该弦是否在横按覆盖范围内。 */
    fun covers(stringNumber: Int): Boolean = stringNumber in stringRange

    /**
     * 稳定签名，可直接用作契约 `barre_group_id`：同一手型重复枚举两次必须逐字符相同。
     */
    val signature: String
        get() = "barre@$fret[${stringRange.first}..${stringRange.last}]x$stoppedStringCount"

    override fun toString(): String =
        "Barre(${fret}品, ${stringRange.first}..${stringRange.last}弦, 按响 $stoppedStringCount 根)"
}

/**
 * 一个**手型**：同一时刻左手按住的一组弦品 + 横按信息 + 伸展 + 把位。
 *
 * 这是束搜索（T-0203）的**搜索原子**——把一个事件的多个音一起建模，避免逐音组合爆炸
 * （架构文档「指法七步」第 3 步）。
 *
 * ## 它是什么、不是什么
 *
 * 手型只描述「手怎么摆」，不描述一首曲子怎么弹：同一个和弦可以有多个合法手型
 * （C 大调能枚举出 4 种手指分配，见测试）；同一个手型也只对**一个**事件成立。
 *
 * ## 三条硬不变式（构造时校验，违反抛 [IllegalArgumentException]）
 *
 * 1. **一根弦只有一个落位**——同一根弦不会按两个品位，也不会被两个音重复占用。
 * 2. **一根手指只按一个品位**——⓵⓶⓷⓸ 每根手指在手型里只有一个品。把多根弦按在
 *    **同一个**品上的是横按（[barre]），不是「一根手指按两个品」；一个手指跨两个
 *    不同品位的非法手型**无法表示**，构造时直接拒。
 * 3. **手指与品位同序**——编号小的手指不按比编号大的手指更高的品（⓵ 品 ≤ ⓶ 品 ≤ …）。
 *    古典吉他左手手心朝琴颈、四指沿琴颈方向排列，跨指（⓵ 按高品、⓷ 按低品）不是
 *    常规手型。
 *
 * ## 横按与部分横按
 *
 * ⓵ 在同一品按住 **>= 2 根弦** ⇒ [barre] 非空；覆盖区间 = ⓵ 按响的弦号最小值..最大值。
 * 覆盖区间不足 6 根弦即为**部分横按**（见 [Barre] 的 KDoc 与其中的口径说明）。
 * 同一个按法集合可以既枚举出「一根手指横按」，也枚举出「两根手指各按一根弦」——
 * 后者不是横按。哪只手型更划算由 T-0202 的代价决定，本模块不做取舍。
 *
 * ## 把位
 *
 * [position] 按契约 `fingering_assignment.position` 的定义：**食指所在品，0 = 开放把位**。
 * - ⓵ 参与时 `position == ⓵ 的品`（由于不变式 3，它同时等于最低按弦品）；
 * - ⓵ 不参与时（开放和弦常见，例如只用 ⓶⓷ 按 E 小调），按
 *   `最低按弦品 - (最低手指号 - 1)` 反推手的位置；推出来为负的分配不成立。
 *
 * 任务卡写的是「把位由最低按弦品决定」，与契约的「食指所在品」**只有在 ⓵ 不参与时**
 * 才会差 1..3 品。本实现以契约字段为准，最低按弦品另外通过 [HandSpan] 暴露。
 *
 * ## 给 T-0202/T-0203 用的物理指标（不是代价）
 *
 * 本模块**不做代价**（那是 T-0202），只把可解释的物理量算好：
 * - [span]：伸展信息，直接复用 T-0104 的 [ChordConstraints.span]（空弦不参与伸展）；
 * - [maxStretch]：相对「自然指距」多伸了几品。自然指距 = 品 0/1/2/3（⓵..⓸），
 *   所以 `maxStretch == 0` 是标准手型，`== 1` 是伸了一品；
 * - [fingerCount]：实际用了几根手指（1..4）；
 * - [isWideSpan]：跨度是否达到 [WIDE_SPAN_FRETS]，**只是提示高代价，不是禁止**；
 * - [barre]：横按信息，包括部分横按。
 *
 * @property placements 每个发声的音一个落位，按 [FingerPlacement.noteIndex] 升序。
 *   空弦也在里面（`finger == null`），这样「这个音怎么发声」没有第二条数据源。
 */
data class HandShape(
    val placements: List<FingerPlacement>,
) {

    // ── 派生属性：先于 init 求值，init 里做一致性校验 ────────────────────────
    // Kotlin 的属性初始化与 init 块按书写顺序执行；这些派生值本身是「纯计算」，
    // 非法输入由 init 里的 require 统一报错（消息比「除零/越界」之类清楚得多）。

    /** 按弦的落位（品位 > 0），按输入顺序。 */
    val stops: List<FingerPlacement> = placements.filter { !it.isOpen }

    /** 空弦的落位，按输入顺序。 */
    val openPlacements: List<FingerPlacement> = placements.filter { it.isOpen }

    /**
     * 跨度（品），与 T-0104 [HandSpan.span] 同口径。手型枚举时每个合法手型都要构造，
     * 先只算这个整数；需要完整 [HandSpan] 的调用方再经 [span] 按需取，避免给每个
     * 手型常驻一个只读两三个字段就被丢掉的临时 HandSpan 对象。
     */
    val spanFrets: Int = ChordConstraints.spanFretsOfPlacements(placements)

    /** 伸展信息：直接复用 T-0104 的定义（空弦不参与物理伸展）。 */
    val span: HandSpan
        get() = ChordConstraints.spanOfPlacements(placements)

    /** 横按信息；不是横按为 `null`。 */
    val barre: Barre? = deriveBarre(stops)

    /** 把位：食指所在品，0 = 开放把位（契约 `position`）。 */
    val position: Int = derivePosition(stops)

    /** 实际用到的不同手指数（0..4）。 */
    // R124：合法手型每个都会构造一次，这里原来会为手指数分配 mapNotNull/distinct。
    // 四根手指只需一个 4 位掩码，按落位下标循环即可，结果与去重计数相同。
    val fingerCount: Int = deriveFingerCount(stops)

    /** 相对自然指距的最大伸展（品），恒 >= 0。 */
    val maxStretch: Int = deriveMaxStretch(stops, position)

    /** 跨度是否达到 [WIDE_SPAN_FRETS]：高代价提示，不是禁止。 */
    val isWideSpan: Boolean = spanFrets >= WIDE_SPAN_FRETS

    /**
     * 稳定签名：同一手型重复枚举两次逐字符相同，可直接用作契约 `hand_shape_id`。
     *
     * 只描述**物理形态**（横按 + 每根弦的品与手指 + 空弦集合），不含音高/音名/输入顺序，
     * 因此也能给 T-0203 做「手型签名去重」。
     */
    // R128：签名只在首次读取时构造并缓存在这个普通不可变手型值对象里。构造
    // HandShape 的热路径（枚举与延音增强）只看 physicalKey，不需要为每个被丢弃的
    // 候选造一个 StringBuilder/String。缓存是等价的重复计算，不是可观察状态。
    private var signatureCache: String? = null

    val signature: String
        get() {
            signatureCache?.let { return it }
            val built = buildSignature(barre, stops, openPlacements)
            signatureCache = built
            return built
        }

    /**
     * R127：物理签名的无分配等价键。每根弦 8 位：0 没有落位，1 空弦，否则
     * `(品 << 3) | (手指号 - 1)`（合法按弦品 1..19、手指 1..4，最小值 8，不会与
     * 空弦的 1 冲突）。它与 [signature] 等价，但不含音名/音序，也不构造字符串。
     *
     * 只用于本模块内的缓存查找；不是 `hand_shape_id`，不出现在契约里。
     */
    internal val physicalKey: Long = buildPhysicalKey(placements)

    init {
        require(placements.isNotEmpty()) { "手型至少要有一个落位（空事件不产生手型）" }

        // R123：这两条原先用 `map + sorted()` / `distinct()` 校验；每个合法手型在枚举里
        // 都要构建一次，会产生大量数组与装箱临时对象。改为逐对
        // 比较（落位 ≤ 4 个），判定与报错文本不变，也不产生临时列表/集合。
        for (index in 1 until placements.size) {
            require(placements[index - 1].noteIndex <= placements[index].noteIndex) {
                "落位必须按 noteIndex 升序存放：${placements.map { it.noteIndex }}"
            }
        }
        for (index in 1 until placements.size) {
            require(placements[index - 1].noteIndex != placements[index].noteIndex) {
                "同一个音不能出现两次：${placements.map { it.noteIndex }}"
            }
        }

        for (index in placements.indices) {
            for (other in index + 1 until placements.size) {
                require(placements[index].stringNumber != placements[other].stringNumber) {
                    "同一根弦不能有两个落位：${placements.map { it }}"
                }
            }
        }

        // 不变式 2：一根手指只按一个品位。R123：用按手指编号索引的 5 格数组代替
        // LinkedHashMap，不产生每个合法手型一次的 Entry/Node 分配；判定不变。
        val fretOfFinger = IntArray(5) { -1 }
        for (placement in placements) {
            val finger = placement.finger ?: continue
            val previous = fretOfFinger[finger.number]
            require(previous < 0 || previous == placement.fret) {
                "手指 ${finger.number}（${finger.symbol}）在同一手型里按了两个不同品位：" +
                    "${if (previous < 0) "null" else previous.toString()} 品与 ${placement.fret} 品" +
                    "（noteIndex=${placement.noteIndex}）。" +
                    "一个手指跨两个品位的按法不是横按，应被拒绝。"
            }
            fretOfFinger[finger.number] = placement.fret
        }

        // 不变式 3：手指与品位同序。
        var previousNumber = -1
        var previousFret = -1
        for (number in 1..4) {
            val fret = fretOfFinger[number]
            if (fret < 0) continue
            if (previousNumber >= 0) {
                require(previousFret <= fret) {
                    val low = LeftFinger.ofNumber(previousNumber)
                    val high = LeftFinger.ofNumber(number)
                    "手指与品位不同序：${low.symbol} 按 $previousFret 品，" +
                        "${high.symbol} 按 $fret 品；低编号手指不得按更高的品。"
                }
            }
            previousNumber = number
            previousFret = fret
        }

        // 把位与最低按弦品。
        val lowestFret = stops.minOfOrNull { it.fret }
        if (lowestFret == null) {
            require(position == 0) { "没有按弦音时把位必须是 0（开放把位），实际 $position" }
            require(barre == null) { "没有按弦音不可能有横按" }
        } else {
            require(position >= 0) { "把位不能为负：$position" }
            require(position <= lowestFret) {
                "把位 $position 不能高于最低按弦品 $lowestFret"
            }
            val indexFret = fretOfFinger[LeftFinger.INDEX.number]
            if (indexFret >= 0) {
                require(indexFret == lowestFret) {
                    "食指参与时必须按最低的按弦品：食指 $indexFret 品，最低按弦品 $lowestFret"
                }
            }
        }

        // 横按：与手指分配、覆盖区间、空弦冲突一致。
        val barreValue = barre
        if (barreValue != null) {
            val indexStops = stops.filter { it.finger == LeftFinger.INDEX }
            require(indexStops.size >= 2) {
                "横按必须由食指按住至少 2 根弦，实际 ${indexStops.size}"
            }
            require(indexStops.all { it.fret == barreValue.fret }) {
                "横按品位 ${barreValue.fret} 与食指实际品位 " +
                    "${indexStops.map { it.fret }} 不一致"
            }
            val pressed = indexStops.map { it.stringNumber }.sorted()
            require(pressed.first() == barreValue.stringRange.first &&
                pressed.last() == barreValue.stringRange.last) {
                "横按覆盖区间 ${barreValue.stringRange} 必须恰好是食指按住弦号的最小..最大值 $pressed"
            }
            require(indexStops.all { it.candidate.isBarreCandidate }) {
                "横按只能在横按候选品位上成立（T-0104：按弦且品位 1..12）；" +
                    "实际 ${indexStops.map { it.candidate }}"
            }
            val damped = openPlacements.filter { barreValue.covers(it.stringNumber) }
            require(damped.isEmpty()) {
                "横按会按住覆盖区间内的空弦，那些音就不再是空弦：" +
                    damped.joinToString { "${it.stringNumber} 弦" }
            }
        }
    }

    /** 某个音是否落在某根弦上（用于断言与展示）。 */
    fun placementFor(noteIndex: Int): FingerPlacement? {
        var low = 0
        var high = placements.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val placement = placements[mid]
            when {
                placement.noteIndex < noteIndex -> low = mid + 1
                placement.noteIndex > noteIndex -> high = mid - 1
                else -> return placement
            }
        }
        return null
    }

    /** 某个音的左手手指；音不存在或空弦返回 null。 */
    fun fingerFor(noteIndex: Int): LeftFinger? = placementFor(noteIndex)?.finger

    override fun toString(): String = buildString {
        append("HandShape(pos=")
        append(position)
        append(", span=")
        append(spanFrets)
        append(", fingers=")
        append(fingerCount)
        append(", stretch=")
        append(maxStretch)
        barre?.let {
            append(", ")
            append(if (it.isFull) "full-barre" else "partial-barre")
            append("@")
            append(it.fret)
            append("[")
            append(it.stringRange.first)
            append("..")
            append(it.stringRange.last)
            append("]")
        }
        append(": ")
        placements.joinTo(this, " ") { "${it.stringNumber}:${it.fret}${it.finger?.symbol ?: "○"}" }
        append(")")
    }

    companion object {
        /**
         * 「跨度达到几品算宽」的提示阈值。
         *
         * 默认 4：默认物理模型下 ⓵ 自然可及 +0、⓸ 自然 +3，伸一品才到 +4，所以 4 品跨度
         * 恰好意味着「必须伸指」。它**只产生 [isWideSpan] 提示**，不参与接受/拒绝——
         * §20「超阈值代价陡增而非禁止」。
         *
         * 注意：阈值本身不是物理常数（不同手型/琴颈宽度/演奏者差异很大），T-0202 可以
         * 直接读 [span] 的原始值，按自己的规则重判。
         */
        const val WIDE_SPAN_FRETS: Int = 4

        private fun deriveBarre(stops: List<FingerPlacement>): Barre? {
            // R124：每个手型都会算横按；原来两次 filter、两次 map、distinct 与 sorted
            // 在无横按的绝大多数手型上也要分配临时列表。改为一趟扫描。
            var count = 0
            var fret = -1
            var lowestString = Int.MAX_VALUE
            var highestString = Int.MIN_VALUE
            for (index in stops.indices) {
                val stop = stops[index]
                if (stop.finger != LeftFinger.INDEX) continue
                count++
                if (fret < 0) {
                    fret = stop.fret
                } else if (fret != stop.fret) {
                    // 非法（一根手指两个品）由 init 报更准确的错；这里不猜。
                    return null
                }
                val stringNumber = stop.stringNumber
                if (stringNumber < lowestString) lowestString = stringNumber
                if (stringNumber > highestString) highestString = stringNumber
            }
            if (count < 2) return null
            return Barre(
                fret = fret,
                stringRange = lowestString..highestString,
                stoppedStringCount = count,
            )
        }

        private fun derivePosition(stops: List<FingerPlacement>): Int {
            if (stops.isEmpty()) return 0
            // R124：原来是 filter + minWithOrNull(compareBy…)；改为一趟下标扫描，
            // 保留「第一个食指落位优先、否则最低品位且低编号手指优先」的判定。
            var lowestFret = Int.MAX_VALUE
            var lowestFingerKey = Int.MAX_VALUE
            for (index in stops.indices) {
                val stop = stops[index]
                if (stop.finger == LeftFinger.INDEX) return stop.fret
                val fingerKey = stop.finger?.number ?: Int.MAX_VALUE
                if (stop.fret < lowestFret ||
                    (stop.fret == lowestFret && fingerKey < lowestFingerKey)
                ) {
                    lowestFret = stop.fret
                    lowestFingerKey = fingerKey
                }
            }
            return lowestFret - ((if (lowestFingerKey == Int.MAX_VALUE) 1 else lowestFingerKey) - 1)
        }

        private fun deriveFingerCount(stops: List<FingerPlacement>): Int {
            var mask = 0
            for (index in stops.indices) {
                val finger = stops[index].finger ?: continue
                mask = mask or (1 shl finger.number)
            }
            var count = 0
            for (number in 1..4) {
                if ((mask and (1 shl number)) != 0) count++
            }
            return count
        }

        private fun deriveMaxStretch(stops: List<FingerPlacement>, position: Int): Int {
            var max = 0
            // R124：用下标循环，不给每个手型分配一个 ArrayList$Itr。
            for (index in stops.indices) {
                val stop = stops[index]
                val finger = stop.finger ?: continue
                val natural = position + finger.number - 1
                val stretch = stop.fret - natural
                if (stretch > max) max = stretch
            }
            return max
        }

        private fun buildSignature(
            barre: Barre?,
            stops: List<FingerPlacement>,
            openPlacements: List<FingerPlacement>,
        ): String = buildString {
            append(barre?.signature ?: "barre:none")
            // R124：原实现 sortedBy 复制整表并建装箱比较器，后面还 map+sorted 空弦。
            // 弦号只有 1..6；按弦号依次扫原表（稳定）与稳定排序后的输出逐字符相同。
            for (stringNumber in 1..6) {
                for (index in stops.indices) {
                    val stop = stops[index]
                    if (stop.stringNumber != stringNumber) continue
                    append('|')
                    append(stop.stringNumber)
                    append(':')
                    append(stop.fret)
                    append('@')
                    append(stop.finger?.number ?: 0)
                }
            }
            var hasOpen = false
            for (stringNumber in 1..6) {
                for (index in openPlacements.indices) {
                    if (openPlacements[index].stringNumber != stringNumber) continue
                    if (!hasOpen) {
                        append("|open")
                        hasOpen = true
                    }
                    append('.').append(stringNumber)
                }
            }
        }

        private fun buildPhysicalKey(placements: List<FingerPlacement>): Long {
            var key = 0L
            for (index in placements.indices) {
                val placement = placements[index]
                val value = if (placement.isOpen) {
                    1L
                } else {
                    ((placement.fret shl 3) or ((placement.finger?.number ?: 1) - 1)).toLong()
                }
                key = key or (value shl ((placement.stringNumber - 1) * 8))
            }
            return key
        }
    }
}
