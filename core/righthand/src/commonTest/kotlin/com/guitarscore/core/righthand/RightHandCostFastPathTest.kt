package com.guitarscore.core.righthand

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * R122：DP 用无明细的快速总价，最终路径再用同一评估补明细。
 * 这里穷举一个双音和弦接另一个双音和弦的各种手指搭配，确认快路径与完整
 * `cost(...).weighted(weights)` 逐位相同（不是近似），并覆盖轮指相位。
 */
class RightHandCostFastPathTest {

    private fun assignments(noteCount: Int): List<IntArray> {
        val result = ArrayList<IntArray>()
        val current = IntArray(noteCount)
        fun visit(index: Int) {
            if (index == noteCount) {
                result += current.copyOf()
                return
            }
            for (order in 0..3) {
                current[index] = order
                visit(index + 1)
            }
        }
        visit(0)
        return result
    }

    private fun choices(
        stroke: RightHandStroke,
        strokeIndex: Int,
        melodyNoteIndex: Int = RightHandCostModel.NO_MELODY_FINGER,
    ): List<StrokeChoice> = assignments(stroke.notes.size).map { fingers ->
        StrokeChoice(strokeIndex, stroke, fingers, melodyNoteIndex)
    }

    @Test
    fun costTotalMatchesTheExplainedCostBitForBitAcrossTransitions() {
        val previousStroke = Fixtures.chord(0.0, 3 to 0, 1 to 0)
        val currentStroke = Fixtures.chord(500.0, 2 to 1, 1 to 0)
        val previousChoices = choices(previousStroke, strokeIndex = 0)
        val cycle = listOf(RightHandFinger.A, RightHandFinger.M, RightHandFinger.I)

        for (weights in listOf(RightHandWeights.default(), RightHandWeights.affinityOnly())) {
            val model = RightHandCostModel(weights)
            for (previous in listOf<StrokeChoice?>(null) + previousChoices) {
                for (currentStub in choices(currentStroke, strokeIndex = 1)) {
                    for (melodyNoteIndex in listOf(-1, 0, 1)) {
                        val current = StrokeChoice(
                            strokeIndex = 1,
                            stroke = currentStroke,
                            fingers = currentStub.fingers,
                            melodyNoteIndex = melodyNoteIndex,
                        )
                        for (melodyBefore in listOf(-1, 0, 1, 2, 3)) {
                            for (usedCycle in listOf<List<RightHandFinger>?>(null, cycle)) {
                                val explained = model.cost(
                                    previous = previous,
                                    current = current,
                                    melodyFingerBefore = melodyBefore,
                                    cycle = usedCycle,
                                ).weighted(weights)
                                val fast = model.costTotal(
                                    previous = previous,
                                    current = current,
                                    melodyFingerBefore = melodyBefore,
                                    cycle = usedCycle,
                                )
                                assertEquals(
                                    explained,
                                    fast,
                                    "快路径与完整说明路径必须逐位相同：prev=$previous current=$current " +
                                        "melody=$melodyNoteIndex/$melodyBefore cycle=$usedCycle",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
