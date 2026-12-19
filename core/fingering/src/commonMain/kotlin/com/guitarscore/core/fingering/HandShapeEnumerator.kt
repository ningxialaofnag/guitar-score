package com.guitarscore.core.fingering

import com.guitarscore.core.theory.FretboardTable

/**
 * 手型的物理约束参数（T-0105）。
 *
 * 这些是**物理**参数，不是偏好参数：违反它们的手型在真琴上按不出来。演奏偏好（横按贵不贵、
 * 宽跨度值不值）属于 T-0202 的代价，不在这里。
 *
 * ## 指距模型（四指沿琴颈方向排列）
 *
 * 设把位（食指所在品）为 `p`。第 f 根手指（1..4）的自然可及品为 `p + (f - 1)`：
 *
 * | 手指 | 自然可及 | 伸展 1 品后 |
 * |---|---|---|
 * | ⓵ 食指 | p + 0 | p + 0 |
 * | ⓶ 中指 | p + 1 | p + 2 |
 * | ⓷ 无名指 | p + 2 | p + 3 |
 * | ⓸ 小指 | p + 3 | p + 4 |
 *
 * 依据：第一把位四指自然覆盖 1/2/3/4 品（⓵→⓸ 跨 3 品、含两端 4 个品），这是古典吉他
 * 教材的标准手型；小指再往外够一品就是**伸展**（任务卡「⓵→⓸ 可达 4 品」）。⓵ 的可及恒为
 * 0 不是「食指不能动」，而是把位本来就定义在食指上——食指一动就是换把，不在单件手型里。
 *
 * ## 伸展跨度按把位查表（路线 §6.1 / H-11）
 *
 * 默认（`maxStretch == null`）不再用固定品数，而是按 [PositionSpanBand] 查表：
 * 1–4 品极限 4、5–8 品极限 5、9 品以上极限 6。每个把位段内，各手指相对自然指距
 * 多允许 `极限跨度 - 3` 品，因此表的「跨度」与逐指可及是同一件事的两种表达：
 * 跨度不超过极限，且手指编号顺序（H-10）不变。
 *
 * [maxStretch] 非 null 时保留旧的**统一**固定伸展语义（所有把位都是 `3 + maxStretch`），
 * 只供测试、A/B 和兼容旧调用；产品默认走路线表。超限就是物理上按不到，**不是**高代价；
 * 接近上限的提示仍由 [HandShape.WIDE_SPAN_FRETS] 负责（跨度 >= 4 即标宽，只提示不禁止）。
 *
 * ## 不做什么
 *
 * - 张力/舒适度软代价仍由 T-0201 的 [TensionModel] 负责；本模块只做硬跨度表。
 * - 不建模左手拇指、手腕角度、琴颈宽度、指板弧度。
 *
 * @property maxFingers 可用手指数上限，默认 4（古典吉他左手 ⓵⓶⓷⓸）。
 * @property maxStretch 旧的统一伸展覆盖（品）；`null` = 使用 [PositionSpanBand] 路线表。
 */
data class HandShapeConstraints(
    val maxFingers: Int = 4,
    val maxStretch: Int? = null,
) {

    init {
        require(maxFingers in 1..4) { "可用手指数必须在 1..4，实际 $maxFingers" }
        require(maxStretch == null || maxStretch in 0..FretboardTable.MAX_FRET) {
            "额外伸展必须在 0..${FretboardTable.MAX_FRET}，实际 $maxStretch"
        }
    }

    /**
     * 全部把位中最宽的硬跨度上限（品）。
     *
     * 路线表里 9 品以上允许 6 品；统一的 [maxStretch] 覆盖则是 `3 + maxStretch`。
     * 枚举搜索用它做与把位无关的安全预剪枝，叶子处再按实际把位查表。
     */
    val maxSpanFrets: Int
        get() = 3 + (maxStretch ?: PositionSpanBand.entries.maxOf { it.extraStretchFrets })

    /** 实际把位 [position] 的硬跨度上限（品）。 */
    fun maxSpanFrets(position: Int): Int = 3 + extraStretchAt(position)

    /** 实际把位 [position] 上，每根手指相对自然指距多允许的品数。 */
    fun extraStretchAt(position: Int): Int {
        require(position in 0..FretboardTable.MAX_FRET) {
            "把位必须在 0..${FretboardTable.MAX_FRET}，实际 $position"
        }
        return maxStretch ?: PositionSpanBand.of(position).extraStretchFrets
    }

    /**
     * 第 [fingerNumber] 根手指（1..4）在**最宽把位段**相对把位最多能到的品。
     *
     * 仅供不关心把位的调用方/测试；实际枚举按 [maxReachFretsAt] 查表。
     */
    fun maxReachFrets(fingerNumber: Int): Int {
        require(fingerNumber in 1..LAST_FINGER_NUMBER) {
            "手指编号必须在 1..$LAST_FINGER_NUMBER，实际 $fingerNumber"
        }
        return (fingerNumber - 1) +
            (maxStretch ?: PositionSpanBand.entries.maxOf { it.extraStretchFrets })
    }

    /** 第 [fingerNumber] 根手指（1..4）在实际把位 [position] 上相对把位最多能到的品。 */
    fun maxReachFretsAt(position: Int, fingerNumber: Int): Int {
        require(fingerNumber in 1..LAST_FINGER_NUMBER) {
            "手指编号必须在 1..$LAST_FINGER_NUMBER，实际 $fingerNumber"
        }
        return (fingerNumber - 1) + extraStretchAt(position)
    }

    /** 物理模型里的最后一根手指（小指）。 */
    companion object {
        /** 最后一个手指编号；与 [LeftFinger.PINKY] 一致。 */
        const val LAST_FINGER_NUMBER: Int = 4
    }
}

/**
 * 把「一组同刻发声的候选」组合成**所有合法手型**的枚举器（T-0105）。
 *
 * 输入是每个音的全部候选（T-0104 的 [FretCandidateEnumerator.enumerate] 的输出，
 * 按音分组）；输出是 [HandShape] 列表，是束搜索（T-0203）的搜索原子。
 *
 * ## 枚举的是三重组合
 *
 * 1. **每个音选一个候选**（弦 × 品）——不同音不能落在同一根弦上；
 * 2. **同一品上的多根弦怎么分手指**——⓵ 一根手指横按，或每根弦各用一根手指；
 * 3. **用哪几根手指**——同一组按法可以用 ⓵⓶，也可以退到 ⓶⓷（把位随之低一品），
 *    于是同一个按法集合可能产生多个「把位解释」。
 *
 * 第 2 步是本模块的核心裁决：**只有 ⓵ 能一次按多根弦（横按）**，其余手指一次只按一根弦。
 * 由此得到两个候选分支：
 *
 * - **横按分支**：最低按弦品那一组弦由 ⓵ 一根手指盖住（>= 2 根弦时成立横按，
 *   覆盖区间 = 按响弦号的最小..最大值）；
 * - **分指分支**：每个按弦音各用一根手指。
 *
 * 不做「同一品上一根手指按两根、另一根手指按第三根」的**混合分组**，也不做非食指横按
 * （无名指同时压两根相邻弦在 Bm/F 里很常见）。这两种是真实的演奏手法，但没有建模，
 * 见交接说明里的「拿不准」清单。
 *
 * ## 剪枝（为什么 6 音 × 4 候选不会爆）
 *
 * 朴素组合是 `4^6 = 4096`，但真正要展开的远少：
 *
 * | 剪枝 | 效果 |
 * |---|---|---|
 * | 每根弦只能被一个音占用 | 6 个音只能落在 6 根弦上，路径数被压到**至多 6! = 720** 个（且大多数中途就被砍掉） |
 * | 跨度超出全局安全上限（按把位表取最宽的 6 品） | 一旦当前最高/最低按弦品之差超限，整棵子树直接砍（该条件单调，剪枝是精确的） |
 * | 不同按弦品数超过手指数 | 一个品至少一根手指，第 5 个不同品出现时整棵子树砍掉 |
 * | 手指可达性 | 每个分支还要过「第 f 指最多到 把位+f-1+伸展」的检查 |
 * | 手型签名去重 | 同音重复（uni-son）导致的不同音→同位置映射，只保留第一次出现的形态 |
 *
 * 每个「候选选择」叶子最多再展开 `横按分支 1 种 + 分指分支 C(4, n) <= 6 种` 手指分配，
 * 所以总手型数也被物理约束封顶，不需要人为截断。
 *
 * ## 性能（实测，非估算）
 *
 * 出处：`core/fingering/src/jvmTest/.../HandShapeEnumeratorPerformanceTest.kt`，
 * 本机实测输出（2026-12-14，JDK 21.0.2 / macOS arm64 / Kotlin 2.4.10）。
 * 测量方式：每个场景先跑 3000 次预热到 JIT 稳态，再取 201 次采样的中位数；
 * 连续三次运行的区间：
 *
 * | 场景 | 候选组合 | 合法手型 | 枚举中位 |
 * |---|---|---|---|
 * | C 大调（5 音 × 1 候选） | 1 | 4 | **7.8–9.6 µs** |
 * | F 大横按（6 音 × 1 候选） | 1 | 1 | **4.3–7.8 µs** |
 * | 6 音 × 4 候选（最坏合成） | 4096 | 89 | **143–149 µs** |
 * | 6 音 × 6 候选（上界合成） | 46656 | 348 | **768–868 µs** |
 *
 * 真实和弦的候选远少于 4 个（同一音高在标准定弦上最多 6 个位置，但和弦音高彼此接近时
 * 跨度剪枝会立刻生效），所以常见事件在 **10 µs 量级**：300 个事件一页 ≈ 3 ms，
 * 相对 400 ms 的单页预算可以忽略。
 *
 * 预热深度必须写清：只预热 100 次时最坏 6×4 还要 ≈450 µs（JIT 尚未编译到最优），
 * 1000 次以后稳定在 ≈150 µs。这里引用的是稳态值。
 *
 * ## 未建模的真实演奏手法（已知限制，交接时要一起看）
 *
 * 这些不是 bug，是刻意的范围裁剪；如果 T-0201/T-0202/T-0203 发现候选不够，先在这里对：
 *
 * 1. **非食指横按**：无名指同时压两根相邻弦的按法（Bm、F 的常见变体）不生成。
 *    模型里一次按多根弦的只有 ⓵（任务卡的定义）。
 * 2. **同一品的混合分组**：⓵ 盖住两根弦、另一根手指按第三根弦（同品），不生成。
 *    同一品只有两种分配：一根手指全盖住，或每根弦各用一根手指。
 * 3. **跨指**：低编号手指按比高编号手指更高的品（例如 ⓵ 按 3 品、⓶ 按 2 品）不生成。
 * 4. **同一品上的弦↔指顺序**固定为「弦号越大（越粗）用越小的手指号」，这是四指并排
 *    按同一品时的自然形态（A 大三和弦 1/2/3 指按 4/3/2 弦），反向的弦指映射不生成。
 * 5. **横按覆盖区间内的空弦一律判冲突**：真实演奏可以用弧形/偏转食指让一根空弦漏过去，
 *    这里不建模。
 * 6. **13 品及以上的横按不生成**：沿用 T-0104 的 `isBarreCandidate`（横按候选 = 1..12 品）。
 * 7. **5 弦横按算部分横按**：判定按「覆盖区间是否等于 6 根弦」，不是按演奏术语。
 *
 * ## 复用而不是重写 T-0104
 *
 * - 伸展仍用 [ChordConstraints.span] 计算（空弦不参与物理伸展的前提 4）；
 * - 每个叶子上仍用 [ChordConstraints.violations] 复核「同弦不同品 / 重复位置 / 超 6 音」，
 *   保证事件级硬约束只有一份权威定义。枚举过程中的位掩码只是同一个谓词的快速预筛。
 *
 * ## 顺序与确定性
 *
 * 输出顺序固定：先按深度优先的候选选择顺序（音按输入顺序、候选按输入顺序），同一选择下
 * 先「⓵ 横按最低品」再「每弦一指」，手指组合按升序。同输入同输出，满足契约的幂等要求。
 * 调用方要按代价排序请自己做（T-0202）；本模块不算代价。
 */
class HandShapeEnumerator(
    val constraints: HandShapeConstraints = HandShapeConstraints(),
) {

    /**
     * 枚举这组同刻候选的全部合法手型。
     *
     * 空输入、任一音没有任何候选、同刻音数超过 6（六根弦的物理上限）都返回**空列表**：
     * 那是「这个事件不可解」，不是调用方缺陷，所以不抛异常；调用方把它翻译成契约的
     * `unsolvable`（`NO_STRING_FRET_COMBINATION`）即可。
     *
     * @param noteCandidates 每个音的全部候选，外层顺序 = 音的编号（0 基）。
     * @return 合法手型，顺序见类 KDoc；永不返回含非法手型的列表。
     */
    fun enumerate(noteCandidates: List<List<FretCandidate>>): List<HandShape> {
        val noteCount = noteCandidates.size
        if (noteCount == 0) return emptyList()
        if (noteCount > ChordConstraints.MAX_SIMULTANEOUS_NOTES) return emptyList()
        if (noteCandidates.any { it.isEmpty() }) return emptyList()
        return Search(noteCandidates).run()
    }

    override fun toString(): String =
        "HandShapeEnumerator(maxFingers=${constraints.maxFingers}, " +
            "maxStretch=${constraints.maxStretch ?: "按把位表"})"

    // ── 手指组合：升序的“用哪几根手指” ────────────────────────────────────────
    // 大小固定（maxFingers <= 4），预先算好，避免每个叶子重复生成。
    // 键 = 手指数；值 = 升序手指编号数组（1 基）。

    /** 分指分支：任意 n 根手指。 */
    private val perStringFingerSets: Map<Int, List<IntArray>> =
        (1..constraints.maxFingers).associateWith { size -> increasingFingerSets(1, size) }

    /** 横按分支：必须含 ⓵（横按只能是食指），其余手指按升序跟在后面。 */
    private val barreFingerSets: Map<Int, List<IntArray>> =
        (1..constraints.maxFingers).associateWith { size ->
            increasingFingerSets(1, size).filter { it[0] == LeftFinger.INDEX.number }
        }

    /** 从 [from] 起、大小为 [size] 的升序手指编号组合。 */
    private fun increasingFingerSets(from: Int, size: Int): List<IntArray> {
        val result = ArrayList<IntArray>()
        val buffer = IntArray(size)
        fun walk(next: Int, filled: Int) {
            if (filled == size) {
                result += buffer.copyOf()
                return
            }
            var finger = next
            while (finger <= constraints.maxFingers) {
                if (constraints.maxFingers - finger + 1 < size - filled) break
                buffer[filled] = finger
                walk(finger + 1, filled + 1)
                finger++
            }
        }
        walk(from, 0)
        return result
    }

    /**
     * 一次枚举的搜索状态。
     *
     * 深度优先：每层选一个音的候选，位掩码保证一根弦只被一个音占用。深度最多 6，
     * 所以递归本身不是瓶颈；所有热路径上都不建临时集合，只在叶子构造 [HandShape]。
     */
    private inner class Search(private val groups: List<List<FretCandidate>>) {

        private val noteCount = groups.size
        private val selected = arrayOfNulls<FretCandidate>(noteCount)
        private val shapes = ArrayList<HandShape>()
        private val seenSignatures = HashSet<Long>()
        /** addShape 即刻用完的临时数组；一次 Search 里所有叶子依次复用，不再每个手型分配 [I。 */
        private val fingerOfScratch = IntArray(noteCount)

        fun run(): List<HandShape> {
            walk(noteIndex = 0, usedStrings = 0, lowFret = 0, highFret = 0, fretMask = 0L, fretCount = 0)
            return shapes
        }

        private fun walk(
            noteIndex: Int,
            usedStrings: Int,
            lowFret: Int,
            highFret: Int,
            fretMask: Long,
            fretCount: Int,
        ) {
            if (noteIndex == noteCount) {
                emit()
                return
            }
            val candidates = groups[noteIndex]
            for (candidate in candidates) {
                val stringBit = 1 shl (candidate.stringNumber - 1)
                if (usedStrings and stringBit != 0) continue

                var nextLow = lowFret
                var nextHigh = highFret
                var nextFretMask = fretMask
                var nextFretCount = fretCount
                if (!candidate.isOpen) {
                    nextLow = if (nextLow == 0) candidate.fret else minOf(nextLow, candidate.fret)
                    nextHigh = if (nextHigh == 0) candidate.fret else maxOf(nextHigh, candidate.fret)
                    // 全局安全上限（把位表最宽 6 品）：与实际把位无关的预剪枝；
                    // 精确的按把位跨度上限在 tryAssign 里按 position 查表。
                    if (nextHigh - nextLow > constraints.maxSpanFrets) continue
                    val fretBit = 1L shl candidate.fret
                    if (fretMask and fretBit == 0L) {
                        nextFretMask = fretMask or fretBit
                        nextFretCount = fretCount + 1
                        // 一个不同的按弦品至少需要一根手指。
                        if (nextFretCount > constraints.maxFingers) continue
                    }
                }
                selected[noteIndex] = candidate
                walk(
                    noteIndex = noteIndex + 1,
                    usedStrings = usedStrings or stringBit,
                    lowFret = nextLow,
                    highFret = nextHigh,
                    fretMask = nextFretMask,
                    fretCount = nextFretCount,
                )
                selected[noteIndex] = null
            }
        }

        /** 叶子：某一个候选选择成立，展开手指分配。 */
        private fun emit() {
            // 事件级硬约束的唯一权威：T-0104 的 violations（同弦不同品 / 重复位置 / 超 6 音）。
            // 位掩码已经在搜索时预筛过，这里是复核，不是重复实现规则。
            val chosen = ArrayList<FretCandidate>(noteCount)
            for (i in 0 until noteCount) chosen += selected[i]!!
            if (ChordConstraints.violations(chosen).isNotEmpty()) return

            // 按品分组：品 -> 音编号；品升序，品内弦号降序（粗弦在前，对应低编号手指）。
            val byFret = LinkedHashMap<Int, MutableList<Int>>()
            val openStrings = ArrayList<Int>()
            for (i in 0 until noteCount) {
                val candidate = selected[i]!!
                if (candidate.isOpen) {
                    openStrings += candidate.stringNumber
                } else {
                    byFret.getOrPut(candidate.fret) { mutableListOf() }.add(i)
                }
            }
            if (byFret.isEmpty()) {
                addShape(slots = emptyList(), fingers = IntArray(0))
                return
            }
            val frets = byFret.keys.toList().sorted()
            if (frets.size > constraints.maxFingers) return
            for (fret in frets) {
                byFret.getValue(fret).sortByDescending { selected[it]!!.stringNumber }
            }

            // 分支 A：⓵ 用一根手指盖住最低品那一组弦（>= 2 根弦时就是横按）。
            val lowestGroup = byFret.getValue(frets[0])
            if (lowestGroup.size >= 2 && barreAllowed(lowestGroup, openStrings)) {
                val slots = ArrayList<IntArray>(noteCount)
                slots += lowestGroup.toIntArray()
                for (k in 1 until frets.size) {
                    for (n in byFret.getValue(frets[k])) slots += intArrayOf(n)
                }
                val size = slots.size
                if (size <= constraints.maxFingers) {
                    for (fingers in barreFingerSets.getValue(size)) {
                        tryAssign(slots, fingers)
                    }
                }
            }

            // 分支 B：每个按弦音各用一根手指。
            val slots = ArrayList<IntArray>(noteCount)
            for (k in frets.indices) {
                for (n in byFret.getValue(frets[k])) slots += intArrayOf(n)
            }
            val size = slots.size
            if (size <= constraints.maxFingers) {
                for (fingers in perStringFingerSets.getValue(size)) {
                    tryAssign(slots, fingers)
                }
            }
        }

        /** ⓵ 可以盖住这一组弦吗：全部是横按候选，且覆盖区间内没有空弦会被按住。 */
        private fun barreAllowed(lowestGroup: List<Int>, openStrings: List<Int>): Boolean {
            var first = Int.MAX_VALUE
            var last = Int.MIN_VALUE
            for (noteIndex in lowestGroup) {
                val candidate = selected[noteIndex]!!
                if (!candidate.isBarreCandidate) return false
                first = minOf(first, candidate.stringNumber)
                last = maxOf(last, candidate.stringNumber)
            }
            for (stringNumber in openStrings) {
                if (stringNumber in first..last) return false
            }
            return true
        }

        /** 把手指号分配给槽位，过物理检查后构造手型。 */
        private fun tryAssign(slots: List<IntArray>, fingers: IntArray) {
            val lowestFret = selected[slots[0][0]]!!.fret
            val position = lowestFret - (fingers[0] - 1)
            if (position < 0) return
            // 路线 §6.1/H-11：跨度上限按实际把位查表。手指编号顺序已由
            // byFret/fingerSets 保证；这里再按把位限制每根手指的可及。
            var highestFret = lowestFret
            for (slot in slots) {
                val fret = selected[slot[0]]!!.fret
                if (fret > highestFret) highestFret = fret
            }
            if (highestFret - lowestFret > constraints.maxSpanFrets(position)) return
            for (slot in slots.indices) {
                val finger = fingers[slot]
                val fret = selected[slots[slot][0]]!!.fret
                if (fret < position) return
                if (fret - position > constraints.maxReachFretsAt(position, finger)) return
            }
            addShape(slots, fingers)
        }

        /** 构造并登记手型；同一物理形态（同一签名）只保留第一次出现。 */
        private fun addShape(slots: List<IntArray>, fingers: IntArray) {
            val fingerOf = fingerOfScratch
            for (slot in slots.indices) {
                val finger = fingers[slot]
                for (noteIndex in slots[slot]) fingerOf[noteIndex] = finger
            }

            // 物理形态的紧凑签名：每根弦 8 位（品 5 位 + 手指 3 位），共 48 位。
            // 空弦与「没有落位」都记为 0，因为它们对左手形态没有区别。
            var key = 0L
            for (i in 0 until noteCount) {
                val candidate = selected[i]!!
                if (candidate.isOpen) continue
                val value = ((candidate.fret shl 3) or (fingerOf[i] - 1)).toLong()
                key = key or (value shl ((candidate.stringNumber - 1) * 8))
            }
            if (!seenSignatures.add(key)) return

            val placements = ArrayList<FingerPlacement>(noteCount)
            for (i in 0 until noteCount) {
                val candidate = selected[i]!!
                val finger = if (candidate.isOpen) null else LeftFinger.ofNumber(fingerOf[i])
                placements += FingerPlacement(i, candidate, finger)
            }
            shapes += HandShape(placements)
        }
    }

    companion object {
        /**
         * 手型模型的算法版本，供契约 `algo_version` 记录/复现。
         *
         * 只要「候选如何组合、手指可达模型、横按判定、把位推断、输出顺序」任一定义变化，
         * 就必须升版。
         */
        const val ALGO_VERSION: String = "fingering-hand-shape/1.0.0"
    }
}
