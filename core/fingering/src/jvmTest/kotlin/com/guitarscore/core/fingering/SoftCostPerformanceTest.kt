package com.guitarscore.core.fingering

import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-0202 性能实测（JVM）：1000 个手型的六项软代价耗时。
 *
 * 任务卡要求「1000 个手型算六项代价的耗时」。本测试分两组：
 * 1. **静态**：1000 个手型只算伸展/空弦/常用指型（单事件路径）；
 * 2. **转移**：1000 个转移算六项（`evaluateTransition` 会跑 T-0201 的换把评估、
 *    声部连接与保留指），更接近束搜索里的真实增量。
 *
 * ## 测量方式
 *
 * 预热 100 轮后取 51 次采样的中位数；数字打印出来，交接单引用的耗时必须能在这里
 * 找到。守卫线只防「数量级退化」，不拿机器相关阈值冒充验收。
 *
 * 输出里同时给出 400 ms 单页预算的占比，方便 T-0203 估算：单页远不止 1000 个手型，
 * 所以这里的占比不是「单页耗时」。
 */
class SoftCostPerformanceTest {

    private val model = SoftCostModel()

    @Volatile
    private var sink: Long = 0

    private fun round3(value: Double): Double = round(value * 1000.0) / 1000.0

    private fun medianNanos(
        warmup: Int = 100,
        rounds: Int = 51,
        block: () -> Int,
    ): Long {
        repeat(warmup) { block() }
        val samples = LongArray(rounds) {
            val start = System.nanoTime()
            block()
            System.nanoTime() - start
        }
        samples.sort()
        return samples[rounds / 2]
    }

    private fun shapePool(): List<HandShape> = listOf(
        allOpenShape(),
        cMajorShape(),
        fBarreShape(),
        fPartialShape(),
        fBarreAt(5),
        singleNoteShape(1, 1),
        singleNoteShape(1, 3),
        singleNoteShape(1, 6),
        singleNoteShape(1, 9),
        stretchShape(position = 5, lowFret = 5, highFret = 9),
        stretchShape(position = 9, lowFret = 9, highFret = 13),
        barreHoldingShape(),
    )

    @Test
    fun oneThousandShapesAndOneThousandTransitions() {
        println(
            "[T-0202 perf] jdk=${System.getProperty("java.version")}" +
                " os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")}",
        )
        val pool = shapePool()
        val thousandShapes = List(1000) { pool[it % pool.size] }
        assertEquals(1000, thousandShapes.size)

        val staticNanos = medianNanos {
            var cost = 0.0
            for (shape in thousandShapes) {
                cost += model.evaluateShape(shape).weighted.total
            }
            sink = cost.toBits()
            (cost * 1000.0).toInt()
        }

        val fromSteps = thousandShapes.mapIndexed { index, shape ->
            HandShapeStep(shape, onsetMs = index.toDouble(), durationMs = 400.0)
        }
        val toSteps = thousandShapes.mapIndexed { index, shape ->
            HandShapeStep(shape, onsetMs = index + 500.0, durationMs = 400.0)
        }
        val transitionNanos = medianNanos {
            var cost = 0.0
            for (index in 0 until 1000) {
                cost += model.evaluateTransition(
                    from = fromSteps[index],
                    to = toSteps[index],
                    voiceLinks = listOf(VoiceLink(0, 0)),
                ).weighted.total
            }
            sink = cost.toBits()
            (cost * 1000.0).toInt()
        }

        println(
            "[T-0202 perf] 1000 手型静态（伸展/空弦/指型）：" +
                "总 ${round3(staticNanos / 1_000_000.0)} ms，" +
                "${round3(staticNanos / 1000.0)} ns/手型",
        )
        println(
            "[T-0202 perf] 1000 转移（六项全算，含 T-0201 换把）：" +
                "总 ${round3(transitionNanos / 1_000_000.0)} ms，" +
                "${round3(transitionNanos / 1000.0 / 1000.0)} µs/转移",
        )
        println(
            "[T-0202 perf] 1000 转移占 400 ms 单页预算 " +
                "${round3(transitionNanos / 400_000_000.0 * 100)}%（单页远不止 1000 个手型）",
        )

        assertTrue(sink != 0L, "计时块结果必须被使用")
        assertTrue(
            staticNanos < 100_000_000L,
            "1000 手型静态代价 ${staticNanos / 1_000_000.0} ms，超过 100 ms 守卫线",
        )
        assertTrue(
            transitionNanos < 500_000_000L,
            "1000 转移六项代价 ${transitionNanos / 1_000_000.0} ms，超过 500 ms 守卫线",
        )
    }
}
