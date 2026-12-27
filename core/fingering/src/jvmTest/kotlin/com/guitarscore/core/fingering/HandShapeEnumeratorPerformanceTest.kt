package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * T-0105 性能实测（JVM）：枚举一个和弦的全部合法手型要多久。
 *
 * 任务卡的验收是「穷举一个和弦的所有合法手型，实测耗时（目标 <= 1 ms）」。
 * 本测试打印实测值（KDoc 里引用的数字必须能在本测试输出里找到），断言只做
 * 「别慢到离谱」的防退化守卫，不拿机器相关的阈值冒充验收。
 *
 * ## 场景
 *
 * | 场景 | 说明 |
 * |---|---|---|
 * | C 大调 | 5 个音、每音 1 个候选（教材按法固定） |
 * | F 大横按 | 6 个音、每音 1 个候选（含 1 品大横按） |
 * | 6 音 × 4 候选（最坏） | 合成输入：每个音 4 个候选、弦循环、品位压在 1..4，剪枝尽量不起作用 |
 * | 6 音 × 6 候选（上界） | 合成输入：每个音把 6 根弦全占满，用来量枚举器的时间上界 |
 *
 * 「6 音 × 4 候选」是最坏形状的合成输入：一个**真实**和弦不可能让每个音都落在 4 根弦上且
 * 品位挤在 4 个品里（相邻弦的定弦差 4~5 品，音高固定时不同弦的品会拉开——跨度剪枝立刻
 * 生效）；合成它是为了把「没有音乐含义、但物理检查全部通过」的情况也压到枚举器上。
 * 这组配置不是手挑的：用固定种子对 3000 组随机 6×4 输入做过一次搜索，取手型数最多者。
 */
class HandShapeEnumeratorPerformanceTest {

    private val enumerator = FretCandidateEnumerator()
    private val hand = HandShapeEnumerator()

    private fun c(stringNumber: Int, fret: Int): FretCandidate =
        enumerator.requireCandidate(stringNumber, fret)

    private fun groups(vararg perNote: String): List<List<FretCandidate>> = perNote.map { note ->
        note.split(',').map { token ->
            val (stringNumber, fret) = token.split(':')
            c(stringNumber.toInt(), fret.toInt())
        }
    }

    private fun medianNanos(rounds: Int = 201, block: () -> Int): Long {
        // 预热到 JIT 稳态。实测这台机器上 100 次预热还是解释执行/浅层编译（≈450 µs），
        // 1000 次以后才落到 ≈150 µs；报告取稳态值，并把预热深度写清楚，避免「数字好看」。
        repeat(3000) { block() }
        val samples = LongArray(rounds) {
            val start = System.nanoTime()
            block()
            System.nanoTime() - start
        }
        samples.sort()
        return samples[rounds / 2]
    }

    private fun report(name: String, shapeCount: Int, candidateProduct: Int, nanos: Long) {
        println(
            "[T-0105 perf] $name：候选组合 $candidateProduct 种 → 手型 $shapeCount 个，" +
                "枚举中位 ${nanos / 1_000.0} µs（${nanos} ns）",
        )
    }

    @Test
    fun enumerateChordShapesWithinBudget() {
        println(
            "[T-0105 perf] jdk=${System.getProperty("java.version")}" +
                " os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")}",
        )

        val cMajor = groups("5:3", "4:2", "3:0", "2:1", "1:0")
        val fBarre = groups("6:1", "5:3", "4:3", "3:2", "2:1", "1:1")

        val cMajorShapes = hand.enumerate(cMajor)
        val cMajorNanos = medianNanos { hand.enumerate(cMajor).size }
        report("C 大调（5 音 × 1 候选）", cMajorShapes.size, 1, cMajorNanos)
        assertTrue(cMajorShapes.isNotEmpty())

        val fShapes = hand.enumerate(fBarre)
        val fNanos = medianNanos { hand.enumerate(fBarre).size }
        report("F 大横按（6 音 × 1 候选）", fShapes.size, 1, fNanos)
        assertTrue(fShapes.isNotEmpty())

        // 最坏 6 音 × 4 候选：原始组合 4^6 = 4096。
        val worst6x4 = groups(
            "5:1,1:1,3:4,6:1",
            "2:1,4:1,3:1,6:4",
            "2:3,4:4,5:1,3:1",
            "2:1,4:2,5:3,6:1",
            "3:1,5:2,4:3,6:3",
            "1:1,2:1,5:4,3:1",
        )
        val worstShapes = hand.enumerate(worst6x4)
        val worstNanos = medianNanos { hand.enumerate(worst6x4).size }
        report("6 音 × 4 候选（最坏）", worstShapes.size, 4096, worstNanos)
        assertTrue(worstShapes.size >= 50, "最坏场景应真的枚举出大量手型，实际 ${worstShapes.size}")

        // 上界：6 音 × 6 候选（6^6 = 46656 种原始组合）。
        val worst6x6 = groups(
            "5:3,3:2,4:3,6:4,1:1,2:2",
            "2:1,1:2,6:1,4:1,3:1,5:4",
            "2:3,6:3,4:4,5:4,3:1,1:1",
            "6:1,4:1,1:3,2:2,5:1,3:1",
            "3:4,4:2,2:1,1:1,6:2,5:2",
            "1:1,4:2,2:2,5:3,6:1,3:3",
        )
        val upperShapes = hand.enumerate(worst6x6)
        val upperNanos = medianNanos { hand.enumerate(worst6x6).size }
        report("6 音 × 6 候选（上界）", upperShapes.size, 46656, upperNanos)

        println(
            "[T-0105 perf] 单页预算 400 ms；C 大调占 ${cMajorNanos / 400_000_000.0 * 100}%，" +
                "F 横按占 ${fNanos / 400_000_000.0 * 100}%，" +
                "最坏 6×4 占 ${worstNanos / 400_000_000.0 * 100}%",
        )

        // 防退化守卫：远高于本机实测（≈0.15 ms），只用来抓「数量级退化」。
        assertTrue(worstNanos < 5_000_000L, "最坏 6×4 枚举 ${worstNanos / 1_000.0} µs，超过 5 ms 守卫线")
        assertTrue(upperNanos < 20_000_000L, "6×6 枚举 ${upperNanos / 1_000.0} µs，超过 20 ms 守卫线")
    }

    @Test
    fun combinatorialExplosionIsBoundedByPhysicalPruning() {
        // 6 音 × 4 候选 → 朴素组合 4096；物理剪枝后真正构造出来的手型必须远小于它。
        val groups = (0 until 6).map { i ->
            (0 until 4).map { k -> c(((i + k) % 6) + 1, 1 + ((i + k) % 4)) }
        }
        val shapes = hand.enumerate(groups)
        val product = groups.fold(1) { acc, note -> acc * note.size }
        println("[T-0105 perf] 合成 6×4：朴素组合 $product 种 → 合法手型 ${shapes.size} 个")
        assertTrue(product == 4096, "测试输入要真的是 6 音 × 4 候选，实际 $product")
        assertTrue(shapes.size in 1..200, "合法手型数应被物理约束压到很小，实际 ${shapes.size}")

        // 注意：这里的「候选选择路径」最多 6! = 720 条（6 个音必须落在 6 根不同的弦上），
        // 与每个音的候选数无关——这是枚举不会组合爆炸的根本原因，不是靠截断。
        assertTrue(shapes.size < 720, "手型数（含手指分配）应远小于 6! 的上界")
    }
}
