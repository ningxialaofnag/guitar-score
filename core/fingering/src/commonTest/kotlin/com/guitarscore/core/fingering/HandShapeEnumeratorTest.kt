package com.guitarscore.core.fingering

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 手型枚举（T-0105）的验收测试。
 *
 * 覆盖任务卡的六条：
 * 1. 标准 C 大调和弦能枚举出来；
 * 2. F 大横按（1 品大横按 + 2/3/4 指）能枚举出来；
 * 3. 部分横按（只按 2–3 根弦）能枚举；
 * 4. 不可行组合确实被排除（同弦两个品位、5 根手指按 5 个不同位置、跨度超限）；
 * 5. 手指冲突被拒（⓵ 既按 1 品又按 3 品）；
 * 6. 组合有上界（性能实测在 jvmTest 的 HandShapeEnumeratorPerformanceTest）。
 *
 * 除了逐例断言，本文件还有一个**独立参照实现**（[referenceSignatures]）：不剪枝、
 * 直接对「每个音选哪个候选 × 每根手指按哪里」做暴力穷举，再按同一套物理规则筛。
 * 枚举器的输出必须和它逐签名相同——这能抓住剪枝漏解/多解，而只测几个固定和弦是抓不到的。
 */
class HandShapeEnumeratorTest {

    private val enumerator = FretCandidateEnumerator()

    private fun c(stringNumber: Int, fret: Int): FretCandidate =
        enumerator.requireCandidate(stringNumber, fret)

    private fun group(vararg positions: Pair<Int, Int>): List<FretCandidate> =
        positions.map { c(it.first, it.second) }

    private fun enumerate(
        groups: List<List<FretCandidate>>,
        constraints: HandShapeConstraints = HandShapeConstraints(),
    ): List<HandShape> = HandShapeEnumerator(constraints).enumerate(groups)

    private fun signatures(shapes: List<HandShape>): Set<String> = shapes.map { it.signature }.toSet()

    private fun cMajorGroups(): List<List<FretCandidate>> = listOf(
        group(5 to 3),
        group(4 to 2),
        group(3 to 0),
        group(2 to 1),
        group(1 to 0),
    )

    private fun fBarreGroups(): List<List<FretCandidate>> = listOf(
        group(6 to 1),
        group(5 to 3),
        group(4 to 3),
        group(3 to 2),
        group(2 to 1),
        group(1 to 1),
    )

    private fun fPartialGroups(): List<List<FretCandidate>> = listOf(
        group(5 to 3),
        group(4 to 3),
        group(3 to 2),
        group(2 to 1),
        group(1 to 1),
    )

    // ── 物理参数本身 ────────────────────────────────────────────────────────

    @Test
    fun constraintsRejectImpossiblePhysicalParametersAndExposeTheReachTable() {
        assertFailsWith<IllegalArgumentException> { HandShapeConstraints(maxFingers = 0) }
        assertFailsWith<IllegalArgumentException> { HandShapeConstraints(maxFingers = 5) }
        assertFailsWith<IllegalArgumentException> { HandShapeConstraints(maxStretch = -1) }

        val standard = HandShapeConstraints()
        assertEquals(6, standard.maxSpanFrets, "按把位表取最宽的一段：9 品以上极限 6 品")
        // 路线 §6.1：1–4 品极限 4、5–8 品极限 5、9 品以上极限 6。
        assertEquals(4, standard.maxSpanFrets(1))
        assertEquals(4, standard.maxSpanFrets(4))
        assertEquals(5, standard.maxSpanFrets(5))
        assertEquals(5, standard.maxSpanFrets(8))
        assertEquals(6, standard.maxSpanFrets(9))
        assertEquals(6, standard.maxSpanFrets(19))
        // 旧的统一 maxStretch 覆盖仍然可用（A/B 与兼容测试）。
        assertEquals(5, HandShapeConstraints(maxStretch = 2).maxSpanFrets)
        assertEquals(4, HandShapeConstraints(maxStretch = 1).maxSpanFrets(19))
        // 默认按把位表：无统一伸展时取最宽的一段（9 品以上多 3 品），
        // 所以 finger 1..4 最多到 把位 +3/+4/+5/+6；具体把位再用 maxReachFretsAt/Frets(position) 查。
        assertEquals(1, standard.extraStretchAt(1))
        assertEquals(2, standard.extraStretchAt(5))
        assertEquals(3, standard.extraStretchAt(9))
        assertEquals(listOf(3, 4, 5, 6), (1..4).map { standard.maxReachFrets(it) })
        assertEquals(listOf(0, 1, 2, 3), (1..4).map { HandShapeConstraints(maxStretch = 0).maxReachFrets(it) })
        assertEquals(3, standard.maxReachFretsAt(5, 2))
        assertEquals(4, standard.maxReachFretsAt(9, 2))
        assertFailsWith<IllegalArgumentException> { standard.maxReachFrets(0) }
        assertFailsWith<IllegalArgumentException> { standard.maxReachFrets(5) }
        assertFailsWith<IllegalArgumentException> { standard.maxSpanFrets(-1) }
        assertFailsWith<IllegalArgumentException> { standard.maxReachFretsAt(20, 1) }
    }

    @Test
    fun positionSpanTableAllowsWiderStretchOnlyInHigherPositions() {
        // 低把位：1–6 = 跨 5 品，超过极限 4。
        assertTrue(
            enumerate(listOf(group(1 to 1), group(2 to 6))).isEmpty(),
            "低把位极限 4：1 到 6 跨 5 品必须不可行",
        )
        // 中把位：5–10 = 跨 5 品，极限 5 允许（⓵+⓸，position=5）。
        val mid = enumerate(listOf(group(1 to 5), group(2 to 10)))
        assertTrue(mid.isNotEmpty(), "中把位极限 5：5 到 10 跨 5 品应可行")
        assertTrue(mid.any { it.position == 5 && it.span.span == 5 })
        // 中把位：5–11 = 跨 6 品，超过极限 5。
        assertTrue(enumerate(listOf(group(1 to 5), group(2 to 11))).isEmpty())
        // 高把位：9–15 = 跨 6 品，极限 6 允许（⓵+⓸，position=9）。
        val high = enumerate(listOf(group(1 to 9), group(2 to 15)))
        assertTrue(high.isNotEmpty(), "高把位极限 6：9 到 15 跨 6 品应可行")
        assertTrue(high.any { it.position == 9 && it.span.span == 6 })
        // 高把位：9–16 = 跨 7 品，超过极限 6。
        assertTrue(enumerate(listOf(group(1 to 9), group(2 to 16))).isEmpty())
    }

    // ── 1. 标准 C 大调 ──────────────────────────────────────────────────────

    @Test
    fun cMajorIsEnumeratedWithTheTextbookFingering() {
        val shapes = enumerate(cMajorGroups())
        assertTrue(shapes.isNotEmpty(), "C 大调必须能枚举出手型")

        // 教材指法：5 弦 3 品⓷、4 弦 2 品⓶、3 弦空弦、2 弦 1 品⓵、1 弦空弦。
        val textbook = shapes.firstOrNull { shape ->
            shape.fingerFor(0) == LeftFinger.RING &&
                shape.fingerFor(1) == LeftFinger.MIDDLE &&
                shape.fingerFor(2) == null &&
                shape.fingerFor(3) == LeftFinger.INDEX &&
                shape.fingerFor(4) == null
        }
        assertNotNull(textbook, "必须能枚举出 ⓷5:3 / ⓶4:2 / 空弦 / ⓵2:1 / 空弦 这个标准按法")
        assertEquals(1, textbook.position)
        assertNull(textbook.barre, "C 大调不需要横按")
        assertEquals(3, textbook.fingerCount)
        assertEquals(2, textbook.span.span)
        assertEquals(1, textbook.span.lowestFrettedFret)
        assertEquals(3, textbook.span.highestFrettedFret)
        assertEquals(2, textbook.span.openStringCount)

        // 同一个按法集合还应该有别的把位解释（⓵ 不参与、把位降到 0）。
        assertTrue(
            shapes.any { it.fingerFor(3) == LeftFinger.MIDDLE && it.position == 0 },
            "C 大调应有「⓶ 按 2 弦 1 品、把位 0」的解释",
        )
        assertEquals(4, shapes.size, "C 大调按法固定，手指分配有 4 种（实测）")
    }

    // ── 2. F 大横按 ────────────────────────────────────────────────────────

    @Test
    fun fMajorFullBarreIsEnumerated() {
        val shapes = enumerate(fBarreGroups())
        assertEquals(1, shapes.size, "F 大调这个按法集合只有一种合法手型：⓵横按 + ⓶⓷⓸")
        val f = shapes.single()

        val barre = assertNotNull(f.barre, "F 大调必须有横按")
        assertEquals(1, barre.fret)
        assertEquals(1..6, barre.stringRange)
        assertEquals(3, barre.stoppedStringCount, "⓵ 实际按响 1/2/6 三根弦")
        assertTrue(barre.isFull)
        assertFalse(barre.isPartial)
        assertEquals(1, f.position)
        assertEquals(4, f.fingerCount)

        assertEquals(LeftFinger.INDEX, f.fingerFor(0), "6 弦 1 品由横按的⓵")
        assertEquals(LeftFinger.RING, f.fingerFor(1), "5 弦 3 品⓷")
        assertEquals(LeftFinger.PINKY, f.fingerFor(2), "4 弦 3 品⓸")
        assertEquals(LeftFinger.MIDDLE, f.fingerFor(3), "3 弦 2 品⓶")
        assertEquals(LeftFinger.INDEX, f.fingerFor(4), "2 弦 1 品由横按的⓵")
        assertEquals(LeftFinger.INDEX, f.fingerFor(5), "1 弦 1 品由横按的⓵")
        assertEquals(2, f.span.span)
        assertEquals(0, f.maxStretch)
    }

    // ── 3. 部分横按 ────────────────────────────────────────────────────────

    @Test
    fun fMajorWithoutSixthStringIsAPartialBarre() {
        val shapes = enumerate(fPartialGroups())
        assertEquals(1, shapes.size, "省略 6 弦的 F 只有「⓵ 小横按 1..2 弦」一种手型")
        val partial = shapes.single()
        val barre = assertNotNull(partial.barre)
        assertEquals(1, barre.fret)
        assertEquals(1..2, barre.stringRange)
        assertEquals(2, barre.stoppedStringCount)
        assertEquals(2, barre.coveredStringCount)
        assertTrue(barre.isPartial)
        assertFalse(barre.isFull)
        assertEquals(4, partial.fingerCount)
    }

    @Test
    fun threeStringsAtOneFretIsStillAPartialBarre() {
        // 1/2/3 弦同按 2 品（小横按的典型形态：只盖 3 根弦）。
        val shapes = enumerate(listOf(group(1 to 2), group(2 to 2), group(3 to 2)))
        val barreShape = shapes.firstOrNull { it.barre != null }
        assertNotNull(barreShape, "三根弦同品应能枚举出小横按")
        val barre = barreShape.barre!!
        assertEquals(2, barre.fret)
        assertEquals(1..3, barre.stringRange)
        assertEquals(3, barre.stoppedStringCount)
        assertEquals(3, barre.coveredStringCount)
        assertTrue(barre.isPartial)
        assertEquals(2, barreShape.position)
        assertEquals(1, barreShape.fingerCount, "一根手指盖三根弦")

        // 分指形态也应存在（3 根手指，C(4,3)=4 种把位解释）。
        assertTrue(shapes.count { it.barre == null } >= 1)
    }

    @Test
    fun sixStringsAtOneFretIsAFullBarreWithOneFinger() {
        val shapes = enumerate((1..6).map { group(it to 2) })
        assertEquals(1, shapes.size, "六根弦同品只能由⓵横按")
        val barre = assertNotNull(shapes.single().barre)
        assertEquals(2, barre.fret)
        assertEquals(1..6, barre.stringRange)
        assertEquals(6, barre.stoppedStringCount)
        assertTrue(barre.isFull)
        assertEquals(1, shapes.single().fingerCount)
        assertEquals(2, shapes.single().position)
    }

    @Test
    fun twoStringsAtOneFretYieldBothBarreAndSeparateFingerings() {
        // 1、2 弦同按 2 品：既可以用⓵小横按（部分横按），也可以两指分开。
        val shapes = enumerate(listOf(group(1 to 2), group(2 to 2)))
        assertEquals(7, shapes.size, "1 个横按分支 + 6 种分指/把位组合（实测）")

        val barres = shapes.filter { it.barre != null }
        assertEquals(1, barres.size, "只有一个模按分支")
        val barre = barres.single().barre!!
        assertEquals(2, barre.fret)
        assertEquals(1..2, barre.stringRange)
        assertTrue(barre.isPartial)
        assertFalse(barres.single().isWideSpan, "同品按法跨度 0，不该标宽跨度")

        // 分指分支里必须有「⓵2:2 + ⓶1:2」这种最普通的按法。
        assertTrue(
            shapes.any {
                it.fingerFor(0) == LeftFinger.MIDDLE && it.fingerFor(1) == LeftFinger.INDEX
            },
            "分指分支应包含 ⓵ 按 2 弦、⓶ 按 1 弦",
        )
        // 同一个物理按法集合可以有不同把位解释：⓸2 弦 + ⓷1 弦 ⇒ 把位 0。
        assertTrue(shapes.any { it.position == 0 }, "应存在把位 0 的解释")
        assertTrue(shapes.any { it.position == 2 }, "应存在把位 2 的解释")
    }

    // ── 4. 不可行组合 ──────────────────────────────────────────────────────

    @Test
    fun sameStringWithTwoDifferentFretsYieldsNoShape() {
        assertTrue(
            enumerate(listOf(group(2 to 1), group(2 to 5))).isEmpty(),
            "同一根弦按两个不同品位，任何手型都不成立",
        )
        // 同一根弦、同一个品位重复占用（T-0104 的 DUPLICATE_POSITION）同样不成立。
        assertTrue(enumerate(listOf(group(2 to 3), group(2 to 3))).isEmpty())
    }

    @Test
    fun fiveDistinctFretsCannotBePlayedByFourFingers() {
        // 5 个音、5 个不同按弦品、跨 4 品：物理上需要 5 根手指。
        val groups = listOf(
            group(1 to 5),
            group(2 to 4),
            group(3 to 3),
            group(4 to 2),
            group(5 to 1),
        )
        assertTrue(enumerate(groups).isEmpty(), "四根手指按不了 5 个不同品位")
    }

    @Test
    fun spanBeyondThePhysicalLimitYieldsNoShape() {
        // 1 品到 6 品 = 跨 5 品，超过默认硬上限 4。
        assertTrue(enumerate(listOf(group(1 to 1), group(2 to 6))).isEmpty())

        // 显式放宽伸展到 2 品后，跨度上限变成 5，同样的输入就能成立（但仍标宽跨度）。
        val relaxed = enumerate(
            listOf(group(1 to 1), group(2 to 6)),
            HandShapeConstraints(maxStretch = 2),
        )
        assertTrue(relaxed.isNotEmpty(), "maxStretch=2 时 5 品跨度应被允许")
        assertTrue(relaxed.all { it.isWideSpan })
    }

    @Test
    fun moreThanSixSimultaneousNotesIsUnsolvable() {
        val seven = (1..6).map { group(it to 0) } + listOf(group(1 to 0))
        assertTrue(enumerate(seven).isEmpty(), "六根弦不可能同时发 7 个音")
    }

    @Test
    fun emptyInputsAreUnsolvableButDoNotThrow() {
        assertTrue(enumerate(emptyList()).isEmpty())
        assertTrue(enumerate(listOf(emptyList())).isEmpty())
        assertTrue(enumerate(listOf(group(1 to 0), emptyList())).isEmpty())
    }

    // ── 5. 手指冲突 ────────────────────────────────────────────────────────

    @Test
    fun oneFingerNeverPressesTwoDifferentFretsInAnyEnumeratedShape() {
        // 遍历一批含密集同品/跨品的输入，逐一检查「一指一品」。
        val inputs = listOf(
            cMajorGroups(),
            fBarreGroups(),
            fPartialGroups(),
            listOf(group(1 to 2), group(2 to 2)),
            listOf(group(1 to 1), group(2 to 3), group(3 to 5)),
            listOf(group(1 to 4), group(2 to 4), group(3 to 4)),
        )
        for (groups in inputs) {
            for (shape in enumerate(groups)) {
                val fretOfFinger = HashMap<LeftFinger, Int>()
                for (stop in shape.stops) {
                    val finger = assertNotNull(stop.finger)
                    val previous = fretOfFinger.put(finger, stop.fret)
                    assertTrue(
                        previous == null || previous == stop.fret,
                        "手指 ${finger.number} 在 ${shape} 里同时按 $previous 品和 ${stop.fret} 品",
                    )
                }
                // 同弦冲突也必须为零。
                val strings = shape.placements.map { it.stringNumber }
                assertEquals(strings.size, strings.distinct().size, "手型重了同一根弦：$shape")
                // T-0104 的事件级硬约束（唯一权威）必须为零违反。
                assertTrue(
                    ChordConstraints.isPlayable(shape.placements.map { it.candidate }),
                    "手型违反了事件级硬约束：$shape",
                )
            }
        }
    }

    // ── 横按的边界行为 ─────────────────────────────────────────────────────

    @Test
    fun barreIsNotGeneratedWhenItWouldDampenAnOpenString() {
        // 1、3 弦按 1 品、2 弦空弦：⓵ 横按会按住 2 弦 ⇒ 只能两指分按。
        val groups = listOf(group(1 to 1), group(3 to 1), group(2 to 0))
        val shapes = enumerate(groups)
        assertTrue(shapes.isNotEmpty(), "分指按法仍然成立")
        assertTrue(shapes.all { it.barre == null }, "覆盖区间含空弦时不得生成横按")
        // 分指按法：⓵ 按低音侧（3 弦），其余手指往高音侧。
        assertTrue(
            shapes.any { it.fingerFor(0) == LeftFinger.MIDDLE && it.fingerFor(1) == LeftFinger.INDEX },
            "应能枚举出 ⓵ 按 3 弦、⓶ 按 1 弦",
        )
    }

    @Test
    fun barreIsNotGeneratedBeyondTheBarreCandidateRange() {
        // T-0104 裁决：横按候选 = 按弦且品位 1..12。13 品只能分指。
        val shapes = enumerate(listOf(group(1 to 13), group(2 to 13)))
        assertTrue(shapes.isNotEmpty())
        assertTrue(shapes.all { it.barre == null }, "13 品不得生成横按")
        assertTrue(shapes.all { it.fingerCount == 2 })
    }

    @Test
    fun barreCandidateFlagIsRespectedAtTheBoundary() {
        // 12 品可以横按，13 品不行。
        assertTrue(enumerate(listOf(group(1 to 12), group(2 to 12))).any { it.barre != null })
        assertTrue(enumerate(listOf(group(1 to 13), group(2 to 13))).none { it.barre != null })
    }

    // ── 把位与伸展 ─────────────────────────────────────────────────────────

    @Test
    fun fingerChoiceShiftsThePositionInterpretation() {
        // 1 弦 1 品 + 2 弦 4 品：⓵ 必须按 1 品（把位 1）；高品那个音只能 ⓷/⓸。
        val shapes = enumerate(listOf(group(1 to 1), group(2 to 4)))
        assertEquals(3, shapes.size)
        assertEquals(setOf(1, 0), shapes.map { it.position }.toSet())
        assertTrue(
            shapes.none { it.fingerFor(1) == LeftFinger.MIDDLE },
            "⓶ 自然只到 把位+1，按不了 4 品（距把位 3 品）",
        )
        assertTrue(shapes.any { it.fingerFor(1) == LeftFinger.RING && it.maxStretch == 1 })
        assertTrue(shapes.any { it.fingerFor(1) == LeftFinger.PINKY && it.maxStretch == 0 })
    }

    @Test
    fun maxStretchControlsHowFarTheHandMayReach() {
        val groups = listOf(group(1 to 1), group(2 to 4))
        // maxStretch = 0：⓵→⓸ 只到 4 品，只有 ⓵+⓸ 成立。
        val tight = enumerate(groups, HandShapeConstraints(maxStretch = 0))
        assertEquals(1, tight.size)
        assertEquals(LeftFinger.PINKY, tight.single().fingerFor(1))
        assertEquals(0, tight.single().maxStretch)

        // maxStretch = 2：⓶ 也能伸到 4 品。
        val loose = enumerate(groups, HandShapeConstraints(maxStretch = 2))
        assertTrue(
            loose.any { it.fingerFor(1) == LeftFinger.MIDDLE },
            "maxStretch=2 时 ⓶ 应能按 4 品",
        )
        assertTrue(loose.size > tight.size)
    }

    @Test
    fun wideSpanIsReportedButStillEnumerated() {
        val shapes = enumerate(listOf(group(1 to 1), group(2 to 5)))
        assertTrue(shapes.isNotEmpty(), "跨 4 品是伸展，不是禁止")
        assertTrue(shapes.all { it.isWideSpan })
        assertEquals(4, shapes.first().span.span)
    }

    @Test
    fun allOpenStringsProduceExactlyOneShape() {
        val shapes = enumerate(listOf(group(1 to 0), group(2 to 0), group(3 to 0)))
        assertEquals(1, shapes.size)
        val shape = shapes.single()
        assertEquals(0, shape.stops.size)
        assertEquals(0, shape.fingerCount)
        assertEquals(0, shape.position)
        assertNull(shape.barre)
    }

    @Test
    fun unisonNotesInDifferentStringsAreDeduplicated() {
        // 同一个音高 E4 可以 1 弦空弦、也可以 2 弦 5 品。两个音都是 E4：
        // 交换两个音的落位得到的是同一个物理手型，只能出现一次。
        val shapes = enumerate(listOf(group(1 to 0, 2 to 5), group(1 to 0, 2 to 5)))
        // 两个音都能落在 (1 弦空弦) 或 (2 弦 5 品)；交换落位后物理手型相同。
        // 停下的那个音有 4 种手指/把位解释，所以去重后是 4 个，而不是 8 个。
        assertEquals(4, shapes.size, "交换同音两个音的落位不应产生重复手型")
        assertTrue(shapes.all { it.placements.size == 2 })
        assertTrue(shapes.all { it.openPlacements.size == 1 })
        assertTrue(shapes.all { it.stops.size == 1 })
        assertTrue(shapes.all { it.stops.single().stringNumber == 2 && it.stops.single().fret == 5 })
    }

    // ── 确定性与顺序 ───────────────────────────────────────────────────────

    @Test
    fun enumerationIsDeterministic() {
        for (groups in listOf(cMajorGroups(), fBarreGroups(), listOf(group(1 to 2), group(2 to 2)))) {
            val first = enumerate(groups)
            val second = enumerate(groups)
            assertEquals(first.map { it.signature }, second.map { it.signature }, "同输入必须同输出")
            // 签名在一个结果里也必须唯一（去重生效）。
            assertEquals(first.size, signatures(first).size)
        }
    }

    // ── 与独立参照实现逐签名对比 ────────────────────────────────────────────

    @Test
    fun enumerationMatchesBruteForceReference() {
        val inputs = listOf(
            cMajorGroups(),
            fBarreGroups(),
            fPartialGroups(),
            listOf(group(1 to 2), group(2 to 2)),
            listOf(group(1 to 1), group(3 to 1), group(2 to 0)),
            listOf(group(1 to 1), group(2 to 4)),
            listOf(group(1 to 5), group(2 to 4), group(3 to 3)),
            listOf(group(1 to 2), group(2 to 3), group(3 to 4)),
            listOf(group(1 to 0), group(2 to 1), group(3 to 2), group(4 to 0)),
        )
        for (constraints in listOf(
            HandShapeConstraints(),
            HandShapeConstraints(maxStretch = 0),
            HandShapeConstraints(maxStretch = 2),
        )) {
            for (groups in inputs) {
                assertEquals(
                    referenceSignatures(groups, constraints),
                    signatures(enumerate(groups, constraints)),
                    "枚举器与参照实现在 constraints=$constraints, groups=$groups 上不一致",
                )
            }
        }
    }

    @Test
    fun enumerationMatchesBruteForceReferenceOnRandomSmallInputs() {
        val random = Random(20260105)
        repeat(40) { trial ->
            val noteCount = 3 + random.nextInt(2) // 3..4 个音
            val groups = (0 until noteCount).map {
                val candidateCount = 1 + random.nextInt(3) // 1..3 个候选
                val strings = (1..6).shuffled(random).take(candidateCount).sorted()
                strings.map { c(it, 1 + random.nextInt(7)) }
            }
            val constraints = HandShapeConstraints(maxStretch = random.nextInt(3))
            assertEquals(
                referenceSignatures(groups, constraints),
                signatures(enumerate(groups, constraints)),
                "第 $trial 组随机输入不一致：constraints=$constraints, groups=" +
                    groups.map { g -> g.map { "${it.stringNumber}:${it.fret}" } },
            )
        }
    }

    /**
     * 独立参照实现：**不剪枝**的暴力穷举。
     *
     * 规则与 [HandShapeEnumerator] 的 KDoc 一一对应，但实现路径完全不同（枚举所有
     * 手指分配，再逐条筛），用来验证枚举器的剪枝既没漏解也没多解。
     */
    private fun referenceSignatures(
        groups: List<List<FretCandidate>>,
        constraints: HandShapeConstraints = HandShapeConstraints(),
    ): Set<String> {
        val result = HashSet<String>()
        val noteCount = groups.size
        if (noteCount == 0 || noteCount > ChordConstraints.MAX_SIMULTANEOUS_NOTES) return result
        if (groups.any { it.isEmpty() }) return result

        val chosen = arrayOfNulls<FretCandidate>(noteCount)
        val fingerOf = IntArray(noteCount)

        fun validate() {
            val candidates = (0 until noteCount).map { chosen[it]!! }
            val strings = candidates.map { it.stringNumber }
            if (strings.distinct().size != strings.size) return

            val stopped = (0 until noteCount).filter { !candidates[it].isOpen }
            val fretOf = LinkedHashMap<Int, Int>()
            for (i in stopped) {
                val finger = fingerOf[i]
                val previous = fretOf[finger]
                if (previous != null && previous != candidates[i].fret) return
                fretOf[finger] = candidates[i].fret
            }
            val used = fretOf.keys.sorted()
            for (k in 1 until used.size) {
                if (fretOf.getValue(used[k - 1]) > fretOf.getValue(used[k])) return
            }

            val lowest = stopped.minOfOrNull { candidates[it].fret } ?: 0
            val position = if (fretOf.containsKey(1)) {
                fretOf.getValue(1)
            } else if (stopped.isEmpty()) {
                0
            } else {
                lowest - (used.first() - 1)
            }
            if (position < 0) return
            if (stopped.isNotEmpty() && fretOf.containsKey(1) && fretOf.getValue(1) != lowest) return

            val extra = constraints.extraStretchAt(position)
            val highest = stopped.maxOfOrNull { candidates[it].fret } ?: 0
            if (stopped.isNotEmpty() && highest - lowest > constraints.maxSpanFrets(position)) return
            for (i in stopped) {
                val finger = fingerOf[i]
                if (candidates[i].fret - position > (finger - 1) + extra) return
            }

            // 一次按多根弦的只能是 ⓵（横按）；其他手指一次一根。
            val stringsPerFinger = stopped.groupBy { fingerOf[it] }
            for ((finger, indices) in stringsPerFinger) {
                if (finger != 1 && indices.size > 1) return
            }

            val byFret = stopped.groupBy { candidates[it].fret }
            for ((_, indices) in byFret) {
                val fingers = indices.map { fingerOf[it] }
                // 同一品要么一根手指全盖住，要么每根弦各用一根手指；不做混合分组。
                if (fingers.distinct().size > 1 && fingers.distinct().size != fingers.size) return
                // 同品内：弦号越大（越粗）用越小的手指号。
                for (a in indices.indices) {
                    for (b in a + 1 until indices.size) {
                        val first = indices[a]
                        val second = indices[b]
                        val firstString = candidates[first].stringNumber
                        val secondString = candidates[second].stringNumber
                        if (firstString == secondString) continue
                        val firstFinger = fingerOf[first]
                        val secondFinger = fingerOf[second]
                        // 同一根手指（横按）盖住的弦之间没有「手指顺序」可言。
                        if (firstFinger == secondFinger) continue
                        if (firstString > secondString) {
                            if (firstFinger >= secondFinger) return
                        } else {
                            if (firstFinger <= secondFinger) return
                        }
                    }
                }
            }

            val placements = (0 until noteCount).map { i ->
                FingerPlacement(
                    noteIndex = i,
                    candidate = candidates[i],
                    finger = if (candidates[i].isOpen) null else LeftFinger.ofNumber(fingerOf[i]),
                )
            }
            try {
                result += HandShape(placements).signature
            } catch (_: IllegalArgumentException) {
                // 横按覆盖空弦 / 横按品位越界：模型不接受，跳过。
            }
        }

        fun assignFingers(k: Int) {
            if (k == noteCount) {
                validate()
                return
            }
            if (chosen[k]!!.isOpen) {
                fingerOf[k] = 0
                assignFingers(k + 1)
            } else {
                for (finger in 1..constraints.maxFingers) {
                    fingerOf[k] = finger
                    assignFingers(k + 1)
                }
                fingerOf[k] = 0
            }
        }

        fun chooseCandidate(k: Int) {
            if (k == noteCount) {
                assignFingers(0)
                return
            }
            for (candidate in groups[k]) {
                chosen[k] = candidate
                chooseCandidate(k + 1)
            }
        }

        chooseCandidate(0)
        return result
    }
}
