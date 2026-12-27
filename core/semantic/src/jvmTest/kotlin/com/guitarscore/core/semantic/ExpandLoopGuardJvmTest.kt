package com.guitarscore.core.semantic

import com.guitarscore.contract.ExpandLoopException
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.Repeat
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs

/**
 * H3 的“不得挂死”必须在真实的线程上验证：kotlin.test 的断言只能证明抛了异常，
 * 证明不了“2 秒内返回”。commonTest 是跨平台的，没有线程 API；这条放 jvmTest。
 */
class ExpandLoopGuardJvmTest {

    @Test
    fun selfReferencingDalSegnoThrowsWithinTwoSecondsInsteadOfHanging() {
        val score = scoreOf(
            measures = listOf(monophonicMeasure(0, event("m0", measureIndex = 0))),
            repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 0, times = 2)),
            jumps = listOf(jump(JumpKind.DS, from = 0, target = 0)),
        )

        var failure: Throwable? = null
        val worker = Thread {
            try {
                ScoreSemantics.expand(score)
            } catch (throwable: Throwable) {
                failure = throwable
            }
        }
        worker.isDaemon = true
        worker.start()
        worker.join(2_000)

        assertFalse(worker.isAlive, "expand 在 2 秒内没有返回：死循环防护失效，发生挂死")
        assertIs<ExpandLoopException>(failure)
    }
}
