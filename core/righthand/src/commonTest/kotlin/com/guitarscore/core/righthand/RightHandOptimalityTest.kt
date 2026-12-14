package com.guitarscore.core.righthand

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DP 的最优性证明（T-0204）：用**暴力枚举**算出真正的最小代价，与 DP 对比。
 *
 * 为什么值得写：右手的六项代价都是「相对上一个事件」的，逐音贪心很容易证明是错的
 * （重复音上会一直选同一根手指）。只有对拍才能说明「DP 真的在最小化这个代价函数」，
 * 而不是「碰巧排出一个看起来合理的序列」。
 *
 * 暴力枚举的合法性与分配器**独立实现**（测试自己按 H12 + 拇指规则筛），这样枚举
 * 逻辑写错也会被暴露，而不是两边一起错。
 */
class RightHandOptimalityTest {

    private val model = RightHandCostModel()
    private val weights = RightHandWeights.default()

    @Test
    fun dpMatchesBruteForceOnSingleNotes() {
        val strokes = Fixtures.sequence(
            5 to 3, 4 to 2, 3 to 0, 3 to 2, 2 to 0, 1 to 0,
            stepMs = 400.0,
        )
        assertOptimal(strokes)
    }

    @Test
    fun dpMatchesBruteForceOnRepeatedNotes() {
        val strokes = Fixtures.sequence(1 to 0, 1 to 0, 1 to 0, 1 to 0, stepMs = 250.0)
        assertOptimal(strokes)
    }

    @Test
    fun dpMatchesBruteForceWithChordsAndSingleNotes() {
        val strokes = listOf(
            Fixtures.chord(0.0, 5 to 3, 3 to 0, 2 to 1),
            Fixtures.stroke(500.0, 1, 0),
            Fixtures.chord(1000.0, 6 to 0, 4 to 2, 2 to 1),
            Fixtures.stroke(1500.0, 1, 3),
        )
        assertOptimal(strokes)
    }

    @Test
    fun dpIsBetterThanGreedyOnRepeatedNotes() {
        // 逐音贪心会一直选「在 1 弦最省」的 a，于是同指连击；
        // DP 会先付一次交替成本，把后面每一次连击的代价省下来。
        val strokes = (0 until 8).map { Fixtures.stroke(it * 250.0, 1, 0, durationMs = 200.0) }
        val solution = Fixtures.assigner().assign(Fixtures.input(strokes))
        assertTrue(
            solution.fingers().distinct().size > 1,
            "DP 必须换指，不能一路 a 连击：${solution.fingers()}",
        )
        assertEquals(0, solution.stats.sameFingerRepeatCount)
        assertOptimal(strokes)
    }

    private fun RightHandSolution.fingers(): List<String> = Fixtures.fingerSequence(this)

    // ── 对拍 ──────────────────────────────────────────────────────────────

    private fun assertOptimal(strokes: List<RightHandStroke>) {
        val solution = Fixtures.assigner().assign(Fixtures.input(strokes))
        val bruteForce = bruteForceCost(strokes)
        assertEquals(
            bruteForce,
            solution.totalCost,
            1e-9,
            "DP 必须等于穷举最优；DP=${solution.totalCost} 穷举=$bruteForce",
        )
    }

    private fun bruteForceCost(strokes: List<RightHandStroke>): Double {
        val perStroke = strokes.map { validFingers(it) }
        var best = Double.MAX_VALUE
        val current = ArrayList<IntArray>(strokes.size)
        fun recurse(index: Int, cost: Double) {
            if (cost >= best) return
            if (index == strokes.size) {
                if (cost < best) best = cost
                return
            }
            val stroke = strokes[index]
            val previous = if (index == 0) {
                null
            } else {
                StrokeChoice(index - 1, strokes[index - 1], current[index - 1])
            }
            for (fingers in perStroke[index]) {
                val choice = StrokeChoice(index, stroke, fingers)
                val step = model.cost(previous, choice).weighted(weights)
                current.add(fingers)
                recurse(index + 1, cost + step)
                current.removeAt(current.size - 1)
            }
        }
        recurse(0, 0.0)
        return best
    }

    /**
     * 独立实现的合法性枚举：每根手指至多一次；拇指至多两次，且两根弦必须相邻。
     * 与分配器里的枚举规则相同，但代码是另写的。
     */
    private fun validFingers(stroke: RightHandStroke): List<IntArray> {
        val results = ArrayList<IntArray>()
        val notes = stroke.notes.size
        val buffer = IntArray(notes)
        fun recurse(index: Int, counts: IntArray) {
            if (index == notes) {
                val thumbStrings = notesIndicesOfThumb(stroke, buffer)
                if (thumbStrings.size > 2) return
                if (thumbStrings.size == 2 &&
                    kotlin.math.abs(thumbStrings[0] - thumbStrings[1]) != 1
                ) {
                    return
                }
                results += buffer.copyOf()
                return
            }
            for (finger in 0..3) {
                val max = if (finger == RightHandFinger.P.order) 2 else 1
                if (counts[finger] >= max) continue
                counts[finger]++
                buffer[index] = finger
                recurse(index + 1, counts)
                counts[finger]--
            }
        }
        recurse(0, IntArray(4))
        return results
    }

    private fun notesIndicesOfThumb(stroke: RightHandStroke, fingers: IntArray): List<Int> =
        fingers.indices.filter { fingers[it] == RightHandFinger.P.order }
            .map { stroke.notes[it].stringNumber }
}
