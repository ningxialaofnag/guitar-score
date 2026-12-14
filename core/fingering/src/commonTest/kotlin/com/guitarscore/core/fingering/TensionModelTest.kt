package com.guitarscore.core.fingering

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 按把位分段的张力模型（T-0201 B）的验收测试。
 *
 * 重点不是「数字漂亮」，而是：
 * 1. 同一跨度的代价随把位段变化（分段确实生效）；
 * 2. 超过舒适区后按二次增长（陡增形式正确）；
 * 3. 手指对/弦距/小指权重都有可解释的分项；
 * 4. C 大调开放、F 大横按、5 品跨 4 品、9 品跨 4 品这几个典型例子人工核对合理；
 * 5. 系数非法时构造器拒绝，不让错误配置悄悄生效。
 */
class TensionModelTest {

    private val model = TensionModel()

    // ── 把位分段 ──────────────────────────────────────────────────────────

    @Test
    fun positionBandsCoverEveryFretAndFollowTheDetailedPlan() {
        assertEquals(PositionBand.OPEN, PositionBand.of(0))
        assertEquals(PositionBand.OPEN, PositionBand.of(2))
        assertEquals(PositionBand.LOW, PositionBand.of(3))
        assertEquals(PositionBand.LOW, PositionBand.of(5))
        assertEquals(PositionBand.MID, PositionBand.of(6))
        assertEquals(PositionBand.MID, PositionBand.of(9))
        assertEquals(PositionBand.HIGH, PositionBand.of(10))
        assertEquals(PositionBand.HIGH, PositionBand.of(19))

        // 四段首尾相接、覆盖 0..19，没有空洞/重叠。
        val covered = PositionBand.entries.flatMap { it.fretRange.toList() }
        assertEquals((0..19).toList(), covered)

        assertFailsWith<IllegalArgumentException> { PositionBand.of(-1) }
        assertFailsWith<IllegalArgumentException> { PositionBand.of(20) }
    }

    /**
     * 分段系数不是拍脑袋：用 650 mm 有效弦长的十二平均律公式重算一遍，
     * 断言文档里引用的物理距离与反推的「额外舒适品数」对得上。
     *
     * 这不是在测代码（代码里没有 mm 公式），是在测**系数依据**是否可复现；
     * 以后有人改 `defaultComfortableExtraFrets`，这里会提醒他重算。
     */
    @Test
    fun bandAllowancesAreDerivedFrom650mmFretGeometry() {
        fun distanceMm(a: Int, b: Int): Double =
            650.0 * (2.0.pow(-a / 12.0) - 2.0.pow(-b / 12.0))

        // ⓵ 到 ⓸ 的自然三品距离，随把位递减。
        assertEquals(97.6, distanceMm(1, 4), 0.1)
        assertEquals(87.0, distanceMm(3, 6), 0.1)
        assertEquals(73.1, distanceMm(6, 9), 0.1)
        assertEquals(58.0, distanceMm(10, 13), 0.1)
        // 第 12 品附近的单品格宽约为第 1 品的一半（详细方案 §7.6 的说法）。
        assertTrue(distanceMm(11, 12) < distanceMm(0, 1) * 0.55)

        val comfortableMm = 95.0
        val lowExtra = (comfortableMm - distanceMm(3, 6)) /
            (distanceMm(3, 7) - distanceMm(3, 6))
        val midExtra = (comfortableMm - distanceMm(6, 9)) /
            (distanceMm(6, 10) - distanceMm(6, 9))
        val highExtra = (comfortableMm - distanceMm(10, 13)) /
            (distanceMm(10, 14) - distanceMm(10, 13))
        assertEquals(0.31, lowExtra, 0.03, "低把位段首反推约 0.31 品")
        assertEquals(1.01, midExtra, 0.03, "中把位段首反推约 1.01 品")
        assertEquals(2.15, highExtra, 0.05, "高把位段首反推约 2.15 品（默认取 1.5，明显保守）")

        // 默认取整值应落在反推值附近，且单调不减（把位越高、同样品数越省力）。
        val defaults = PositionBand.entries.map { it.defaultComfortableExtraFrets }
        assertEquals(listOf(0.0, 0.5, 1.0, 1.5), defaults)
        assertEquals(defaults.sorted(), defaults)
    }

    @Test
    fun calibrationRejectsPartialOrNegativeValues() {
        assertFailsWith<IllegalArgumentException> {
            TensionCalibration(comfortableExtraFrets = mapOf(PositionBand.OPEN to 0.0))
        }
        assertFailsWith<IllegalArgumentException> {
            TensionCalibration(
                comfortableExtraFrets = PositionBand.entries.associateWith { -0.5 },
            )
        }
        assertFailsWith<IllegalArgumentException> { TensionCalibration(gapFactorAdjacent = -1.0) }
        assertFailsWith<IllegalArgumentException> {
            TensionCalibration(fingerWeights = mapOf(LeftFinger.INDEX to 1.0))
        }
        assertFailsWith<IllegalArgumentException> { TensionCalibration(barreBase = -1.0) }
        assertFailsWith<IllegalArgumentException> {
            TensionCalibration(barrePositionFactors = mapOf(PositionBand.OPEN to 1.0))
        }
    }

    @Test
    fun calibrationIsActuallyUsedByTheModel() {
        // 反证：把 MID 段的舒适余量改成 0，9 品跨 4 品就不再是 0。
        val strict = TensionModel(
            TensionCalibration(
                comfortableExtraFrets = PositionBand.entries.associateWith { 0.0 },
            ),
        )
        val shape = stretchShape(position = 9, lowFret = 9, highFret = 13)
        assertEquals(0.0, model.costOf(shape).stretchCost, 1e-12)
        assertEquals(1.25, strict.costOf(shape).stretchCost, 1e-12)
    }

    // ── 典型例子 ──────────────────────────────────────────────────────────

    @Test
    fun openCMajorIsNaturalAndCostsNothing() {
        val cost = model.costOf(cMajorShape())
        assertEquals(0.0, cost.stretchCost, 1e-12)
        assertEquals(0.0, cost.barreCost, 1e-12)
        assertEquals(0.0, cost.totalCost, 1e-12)
        assertEquals(0, cost.shapeMaxStretch)
        assertEquals(PositionBand.OPEN, cost.positionBand)
        assertEquals(1, cost.position)
        assertNull(cost.barre)
        assertTrue(cost.isNatural)
        // 所有手指对都在自然指距内。
        assertTrue(cost.fingerPairs.isNotEmpty())
        assertTrue(cost.fingerPairs.all { it.isComfortable })
    }

    @Test
    fun fMajorBarreCostComesFromTheBarreNotFromStretch() {
        val shape = fBarreShape()
        val cost = model.costOf(shape)
        assertEquals(0.0, cost.stretchCost, 1e-12, "F 大横按四指都在自然指距内，伸展应为 0")
        assertEquals(0.75, cost.barreCost, 1e-12, "按响 3 根弦、低把位：1.5 × 3/6 × 1.0")
        assertEquals(0.75, cost.totalCost, 1e-12)
        val barre = assertNotNull(cost.barre)
        assertEquals(1, barre.fret)
        assertEquals(6, barre.coveredStringCount)
        assertEquals(3, barre.stoppedStringCount)
        assertEquals(1.0, barre.positionFactor, 1e-12)
        assertEquals(PositionBand.OPEN, cost.positionBand)
    }

    @Test
    fun partialBarreScalesWithStoppedStrings() {
        val cost = model.costOf(fPartialShape())
        assertEquals(0.0, cost.stretchCost, 1e-12)
        assertEquals(0.5, cost.barreCost, 1e-12, "部分横按按响 2 根弦：1.5 × 2/6 × 1.0")
        assertEquals(2, assertNotNull(cost.barre).stoppedStringCount)
        assertEquals(2, assertNotNull(cost.barre).coveredStringCount)
    }

    @Test
    fun fourFretStretchAtFifthPosition() {
        val shape = stretchShape(position = 5, lowFret = 5, highFret = 9)
        val cost = model.costOf(shape)
        assertEquals(1, cost.shapeMaxStretch, "⓸ 自然 8 品，实际 9 品：伸展 1 品")
        assertEquals(PositionBand.LOW, cost.positionBand)
        assertEquals(0.5, cost.maxComfortableExcessFrets, 1e-12)
        val pair = assertNotNull(cost.dominantPair)
        assertEquals(LeftFinger.INDEX, pair.lowFinger)
        assertEquals(LeftFinger.PINKY, pair.highFinger)
        assertEquals(4, pair.spanFrets)
        assertEquals(3, pair.naturalSpanFrets)
        assertEquals(3.5, pair.baseSpanFrets, 1e-12, "自然 3 + 低把位余量 0.5")
        assertEquals(0.5, pair.excessFrets, 1e-12)
        assertEquals(1, pair.stringGap)
        assertEquals(1.25, pair.fingerWeight, 1e-12)
        assertEquals(0.3125, pair.cost, 1e-12, "0.5² × 1.0 × 1.25")
        assertEquals(0.3125, cost.stretchCost, 1e-12)
        assertEquals(0.3125, cost.totalCost, 1e-12)
        assertNull(cost.barre)
        assertFalse(cost.isNatural)
    }

    @Test
    fun fourFretStretchAtNinthPositionIsComfortable() {
        val shape = stretchShape(position = 9, lowFret = 9, highFret = 13)
        val cost = model.costOf(shape)
        assertEquals(1, cost.shapeMaxStretch)
        assertEquals(PositionBand.MID, cost.positionBand)
        assertEquals(0.0, cost.maxComfortableExcessFrets, 1e-12)
        val pair = assertNotNull(cost.dominantPair)
        assertEquals(4, pair.spanFrets)
        assertEquals(4.0, pair.baseSpanFrets, 1e-12, "自然 3 + 中把位余量 1.0")
        assertEquals(0.0, pair.excessFrets, 1e-12)
        assertEquals(0.0, cost.stretchCost, 1e-12)
        assertEquals(0.0, cost.totalCost, 1e-12)
        assertTrue(cost.isNatural)
    }

    @Test
    fun fiveFretStretchCostsMoreAndDropsWithPosition() {
        val atFifth = model.costOf(stretchShape(position = 5, lowFret = 5, highFret = 10))
        val atNinth = model.costOf(stretchShape(position = 9, lowFret = 9, highFret = 14))
        assertEquals(2, atFifth.shapeMaxStretch)
        assertEquals(2.8125, atFifth.stretchCost, 1e-12, "1.5² × 1.0 × 1.25")
        assertEquals(1.25, atNinth.stretchCost, 1e-12, "1.0² × 1.0 × 1.25")
        assertTrue(
            atFifth.stretchCost > atNinth.stretchCost,
            "同一 5 品跨，低把位应比中把位更贵：${atFifth.stretchCost} vs ${atNinth.stretchCost}",
        )
    }

    @Test
    fun costGrowsQuadraticallyBeyondTheComfortableBase() {
        // 0 段（开放把位）余量 0：⓵ 1 品、⓸ 5/6/7 品 ⇒ 超出 1/2/3 品。
        val one = model.costOf(stretchShape(position = 1, lowFret = 1, highFret = 5))
        val two = model.costOf(stretchShape(position = 1, lowFret = 1, highFret = 6))
        val three = model.costOf(stretchShape(position = 1, lowFret = 1, highFret = 7))
        assertEquals(1.25, one.stretchCost, 1e-12)
        assertEquals(5.0, two.stretchCost, 1e-12)
        assertEquals(11.25, three.stretchCost, 1e-12)
        // 二次：1 : 4 : 9（同一个手指权重/弦距系数）。
        assertEquals(4.0, two.stretchCost / one.stretchCost, 1e-9)
        assertEquals(9.0, three.stretchCost / one.stretchCost, 1e-9)
    }

    @Test
    fun stringGapFactorFollowsTheDetailedPlan() {
        val adjacent = model.costOf(
            stretchShape(position = 5, lowFret = 5, highFret = 9, lowString = 2, highString = 1),
        )
        val oneApart = model.costOf(
            stretchShape(position = 5, lowFret = 5, highFret = 9, lowString = 4, highString = 2),
        )
        val farApart = model.costOf(
            stretchShape(position = 5, lowFret = 5, highFret = 9, lowString = 5, highString = 2),
        )
        assertEquals(1, assertNotNull(adjacent.dominantPair).stringGap)
        assertEquals(2, assertNotNull(oneApart.dominantPair).stringGap)
        assertEquals(3, assertNotNull(farApart.dominantPair).stringGap)
        assertEquals(1.0, adjacent.dominantPair!!.stringGapFactor, 1e-12)
        assertEquals(1.25, oneApart.dominantPair!!.stringGapFactor, 1e-12)
        assertEquals(1.6, farApart.dominantPair!!.stringGapFactor, 1e-12)
        assertEquals(0.3125, adjacent.stretchCost, 1e-12)
        assertEquals(0.390625, oneApart.stretchCost, 1e-12)
        assertEquals(0.5, farApart.stretchCost, 1e-12)
    }

    @Test
    fun fingerWeightMakesTheWeakPinkyPairMoreExpensive() {
        // 都是跨 2 品、相邻弦、同一把位；唯一差别是 ⓵⓶ vs ⓷⓸。
        val indexMiddle = model.costOf(indexMiddleShape(indexFret = 1, middleFret = 3))
        val ringPinky = model.costOf(ringPinkyShape(ringFret = 3, pinkyFret = 5))
        assertEquals(1.0, indexMiddle.stretchCost, 1e-12)
        assertEquals(1.25, ringPinky.stretchCost, 1e-12)
        assertTrue(
            ringPinky.stretchCost > indexMiddle.stretchCost,
            "⓷⓸ 的伸展应比 ⓵⓶ 贵（小指最弱）",
        )
    }

    @Test
    fun barreGetsCheaperHigherUpTheNeck() {
        val first = model.costOf(fullBarreAt(1))
        val seventh = model.costOf(fullBarreAt(7))
        val twelfth = model.costOf(fullBarreAt(12))
        assertEquals(1.5, first.barreCost, 1e-12, "满 6 弦、开放把位 1.0：1.5")
        assertEquals(1.2, seventh.barreCost, 1e-12, "中把位 0.8：1.5 × 0.8")
        assertEquals(0.975, twelfth.barreCost, 1e-12, "高把位 0.65：1.5 × 0.65")
        assertTrue(first.barreCost > seventh.barreCost)
        assertTrue(seventh.barreCost > twelfth.barreCost)
        // 满横按只有一根手指在同一品，没有手指对伸展。
        assertEquals(0.0, first.stretchCost, 1e-12)
        assertTrue(first.fingerPairs.isEmpty())
    }

    @Test
    fun allOpenShapeHasNoTensionAndNoFingerPairs() {
        val cost = model.costOf(allOpenShape())
        assertEquals(0, cost.position)
        assertEquals(PositionBand.OPEN, cost.positionBand)
        assertEquals(0.0, cost.totalCost, 1e-12)
        assertTrue(cost.fingerPairs.isEmpty())
        assertNull(cost.barre)
    }

    // ── 枚举出来的真实手型：不崩、不越界、分项自洽 ─────────────────────────

    @Test
    fun everyEnumeratedChordShapeHasFiniteConsistentTension() {
        val enumerator = FretCandidateEnumerator()
        val hand = HandShapeEnumerator()
        fun group(vararg positions: Pair<Int, Int>): List<FretCandidate> =
            positions.map { enumerator.requireCandidate(it.first, it.second) }

        val chords = listOf(
            "C 大调" to listOf(group(5 to 3), group(4 to 2), group(3 to 0), group(2 to 1), group(1 to 0)),
            "F 大横按" to listOf(
                group(6 to 1), group(5 to 3), group(4 to 3), group(3 to 2), group(2 to 1), group(1 to 1),
            ),
            "F 部分横按" to listOf(
                group(5 to 3), group(4 to 3), group(3 to 2), group(2 to 1), group(1 to 1),
            ),
            "E 小调" to listOf(
                group(6 to 0), group(5 to 2), group(4 to 2), group(3 to 0), group(2 to 0), group(1 to 0),
            ),
            "G 大调" to listOf(
                group(6 to 3), group(5 to 2), group(4 to 0), group(3 to 0), group(2 to 0), group(1 to 3),
            ),
        )
        var checked = 0
        for ((name, groups) in chords) {
            val shapes = hand.enumerate(groups)
            assertTrue(shapes.isNotEmpty(), "$name 应能枚举出手型")
            for (shape in shapes) {
                val cost = model.costOf(shape)
                assertTrue(cost.totalCost.isFinite() && cost.totalCost >= 0.0, "$name: $cost")
                assertEquals(cost.stretchCost + cost.barreCost, cost.totalCost, 1e-12, "$name: $cost")
                assertTrue(cost.fingerPairs.all { it.cost <= cost.stretchCost }, "$name: $cost")
                if (shape.barre == null) {
                    assertEquals(0.0, cost.barreCost, 1e-12)
                } else {
                    assertTrue(cost.barreCost > 0.0, "$name 有横按却没有横按压力：$cost")
                }
                checked++
            }
        }
        assertTrue(checked > 10, "应检查到足够多的真实手型，实际 $checked")
    }

    @Test
    fun costIsDeterministic() {
        val shape = stretchShape(position = 5, lowFret = 5, highFret = 9)
        val a = model.costOf(shape)
        val b = model.costOf(shape)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        // 分项顺序固定（按手指编号），不依赖哈希迭代顺序。
        assertEquals(
            a.fingerPairs.map { it.lowFinger to it.highFinger },
            b.fingerPairs.map { it.lowFinger to it.highFinger },
        )
    }

    @Test
    fun versionIsStable() {
        assertEquals(TensionModel.ALGO_VERSION, "fingering-tension/1.0.0")
    }
}
