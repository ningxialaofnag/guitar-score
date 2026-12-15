package com.guitarscore.core.fingering

import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-0201 性能实测（JVM）：过滤 + 算张力，1000 个手型序列要多久。
 *
 * 任务卡的验收是「过滤 + 算张力，1000 个手型序列的耗时实测」。本测试打印实测值
 * （KDoc/交接里引用的数字必须能在本测试输出里找到），断言只做「别慢到离谱」的
 * 防退化守卫，不拿机器相关的阈值冒充验收。
 *
 * ## 场景
 *
 * - 1000 条序列 × 8 个事件 = 8000 个手型；其中每 5 条有 1 条带延音连接，覆盖
 *   换把 + 延音两条路径；
 * - 事件间隔混合 80/125/150/200/500 ms，包含可行与不可行两类（滤镜不提前退出，
 *   和真实束搜索一样要把所有转移都算出来）；
 * - 每条序列都调用 [HardConstraintFilter.check] 并累加每个手型的
 *   [TensionModel.totalCostOf]。
 *
 * ## 测量方式
 *
 * 预热到 JIT 稳态后取 101 次采样的中位数；预热深度和采样数写在这里，避免「数字好看」。
 * 本测试的耗时只包含滤镜 + 张力，不含序列构造（构造在计时块外）。
 */
class HardConstraintPerformanceTest {

    private val filter = HardConstraintFilter()
    private val tension = TensionModel()

    /** 计时块必须返回一个值，防止 JIT 把不用的计算消掉。 */
    @Volatile
    private var sink: Long = 0

    private fun round3(value: Double): Double = round(value * 1000.0) / 1000.0

    private fun medianNanos(rounds: Int = 101, block: () -> Int): Long {
        repeat(200) { block() }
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

    /**
     * 构造 1000 条 8 事件序列。
     *
     * 每 5 条有 1 条带延音：第 0/1 事件都是 2 弦 1 品 C4，连接 0→1；其余序列没有延音。
     * 这样既覆盖了延音路径，又保证 `FingerSequence` 的「两端同音高」输入契约成立。
     */
    private fun buildSequences(count: Int = 1000): List<FingerSequence> {
        val pool = shapePool()
        val gaps = doubleArrayOf(80.0, 125.0, 150.0, 200.0, 500.0)
        val sequences = ArrayList<FingerSequence>(count)
        for (i in 0 until count) {
            val steps = ArrayList<HandShapeStep>(8)
            for (stepIndex in 0 until 8) {
                val shape = if (i % 5 == 0 && stepIndex == 0) {
                    singleNoteShape(2, 1)
                } else if (i % 5 == 0 && stepIndex == 1) {
                    singleNoteShape(2, 1)
                } else if (i % 10 == 0) {
                    // H-23 之后随机大跳几乎每条序列都必违反；每 10 条留一条全空弦尾段，
                    // 保证批次里仍有可行序列，能同时测到接受与拒绝两条路径。
                    allOpenShape()
                } else {
                    pool[(i * 7 + stepIndex * 3) % pool.size]
                }
                var onset = 0.0
                for (k in 0 until stepIndex) {
                    onset += gaps[(i + k) % gaps.size]
                }
                steps += HandShapeStep(shape, onset, gaps[(i + stepIndex) % gaps.size])
            }
            val ties = if (i % 5 == 0) listOf(TieLink(0, 0, 1, 0)) else emptyList()
            sequences += FingerSequence(steps, ties)
        }
        return sequences
    }

    @Test
    fun filterAndTensionForOneThousandSequences() {
        println(
            "[T-0201 perf] jdk=${System.getProperty("java.version")}" +
                " os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")}",
        )
        val sequences = buildSequences(1000)
        assertEquals(1000, sequences.size)
        assertTrue(sequences.all { it.stepCount == 8 })

        // 先确认批次不是空转：既有可行也有不可行，且延音确实被检查。
        val sample = sequences.map { filter.check(it) }
        val sampleViolations = sample.sumOf { it.violationCount }
        val sampleTies = sample.sumOf { it.ties.size }
        println(
            "[T-0201 perf] 批次概况：${sequences.size} 序列 / " +
                "${sequences.size * 8} 手型，违反 $sampleViolations 条，延音检查 $sampleTies 条",
        )
        assertTrue(sampleViolations > 0, "批次里应有物理不可行的转移，否则测不到拒绝路径")
        assertTrue(sampleTies > 0, "批次里应有延音检查")
        assertTrue(sample.any { it.isFeasible })
        assertTrue(sample.any { !it.isFeasible })

        val sequenceNanos = medianNanos {
            var violations = 0
            var cost = 0.0
            for (sequence in sequences) {
                val check = filter.check(sequence)
                violations += check.violationCount
                for (step in sequence.steps) {
                    cost += tension.totalCostOf(step.shape)
                }
            }
            sink = violations.toLong() + cost.toBits()
            violations + (cost * 1000).toInt()
        }

        val shapes = shapePool()
        val shapeNanos = medianNanos {
            var cost = 0.0
            for (i in 0 until 1000) {
                cost += tension.totalCostOf(shapes[i % shapes.size])
            }
            sink = cost.toBits()
            (cost * 1000).toInt()
        }

        val perSequenceUs = round3(sequenceNanos / 1000.0 / 1000.0)
        val perShapeNs = round3(sequenceNanos / 8000.0)
        println(
            "[T-0201 perf] 1000 序列 × 8 事件（8000 手型）过滤 + 张力：" +
                "总 ${round3(sequenceNanos / 1_000_000.0)} ms，折算 ${perSequenceUs} µs/序列、" +
                "${perShapeNs} ns/手型",
        )
        println(
            "[T-0201 perf] 1000 手型 张力：" +
                "总 ${round3(shapeNanos / 1_000_000.0)} ms，折算 " +
                "${round3(shapeNanos / 1000.0)} ns/手型",
        )
        println(
            "[T-0201 perf] 单页预算 400 ms；1000 序列（8000 手型）占 " +
                "${round3(sequenceNanos / 400_000_000.0 * 100)}%",
        )

        // 防退化守卫：远高于本机实测，只抓「数量级退化」。
        assertTrue(
            sequenceNanos < 500_000_000L,
            "1000 序列 × 8 事件过滤 + 张力 ${sequenceNanos / 1_000_000.0} ms，超过 500 ms 守卫线",
        )
        assertTrue(
            shapeNanos < 50_000_000L,
            "1000 手型张力 ${shapeNanos / 1000.0} µs，超过 50 ms 守卫线",
        )
        assertTrue(sink != 0L, "计时块的结果必须被使用")
    }
}
