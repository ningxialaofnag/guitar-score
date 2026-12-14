package com.guitarscore.core.theory

import com.guitarscore.core.model.Tuning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.time.measureTime

/**
 * T-0002 的构建耗时实测。
 *
 * 这里不建 benchmark 框架：只做一次 JVM 预热后测「构建一张 120 位表」的单次耗时，
 * 并把结果打印到测试输出，供 KDoc 引用。断言只校验表仍然完整，不把机器相关的
 * 时间写死成阈值，避免 CI 抖动造成假红。
 */
class FretboardBuildPerformanceTest {

    @Test
    fun standardTableIsLazilyBuiltOnlyOnce() {
        val first = FretboardTable.standard
        val second = FretboardTable.standard
        assertSame(first, second, "FretboardTable.standard 必须是 lazy 单例")
        assertEquals(120, first.positions.size)
        println("[T-0002 perf] FretboardTable.standard lazy singleton: 120 positions, one instance")
    }

    @Test
    fun buildOnceTimeIsMeasuredAndPrinted() {
        // 预热，让 JIT 把 120 次 data class/Pitch/字符串拼接的路径编译掉。
        repeat(200) { FretboardTable(Tuning.Standard) }

        val single = measureTime { FretboardTable(Tuning.Standard) }
        println(
            "[T-0002 perf] FretboardTable(Tuning.Standard) single build = " +
                "${single.inWholeMicroseconds} us (${single.inWholeNanoseconds} ns) / 120 positions"
        )

        val rounds = 1000
        val average = measureTime {
            repeat(rounds) { FretboardTable(Tuning.Standard) }
        } / rounds
        println("[T-0002 perf] average over $rounds builds = ${average.inWholeNanoseconds} ns/build")

        // 性能数字只打印；这里只断言“构建后仍是完整 120 位”，不做机器相关的时间阈值。
        assertEquals(120, FretboardTable(Tuning.Standard).positions.size)
    }
}
