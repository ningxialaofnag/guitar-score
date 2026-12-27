package com.guitarscore.core.fingering

import com.guitarscore.core.model.Tuning
import com.guitarscore.core.theory.FretboardTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-0104 性能实测（JVM）。
 *
 * 任务要求「枚举一整页（约 300 个音）的耗时实测，写进 KDoc」。这里是那个实测的出处：
 * 测试把结果打印到 stdout，KDoc 里引用的数字必须能在本测试输出里找到。
 *
 * 方法：
 * - 页面 = 300 个音，MIDI 在 40..83 内按固定步长铺开（不是只测同一个音）；
 * - **冷启动**：新建一张独立指板表 + 枚举器，测「首次 300 次枚举」（含 128 项索引构建）；
 * - **预热后**：丢弃 200 页预热，再跑 50 页，报告最好一页与中位数；
 * - 断言只做「别慢到离谱」的守卫（40 ms/页，远高于预期），避免 CI 抖动造成假红；
 *   真正的节拍数字以打印值为准，不拿机器相关的阈值冒充验收。
 */
class FretCandidateEnumeratorPerformanceTest {

    private val pageSize = 300

    /** 300 个音的一页：固定伪随机步长，覆盖 40..83，不依赖时间/随机源。 */
    private fun page(): List<Int> = List(pageSize) { index -> 40 + (index * 13 + 7) % 44 }

    private fun enumeratePage(enumerator: FretCandidateEnumerator, page: List<Int>): Int {
        var count = 0
        for (midi in page) {
            count += enumerator.enumerate(midi).size
        }
        return count
    }

    private fun timed(block: () -> Unit): Long {
        val start = System.nanoTime()
        block()
        return System.nanoTime() - start
    }

    @Test
    fun enumerate300NotePageWithinBudget() {
        val page = page()
        assertEquals(pageSize, page.size)
        assertEquals(0, page.count { it !in 40..83 })

        println(
            "[T-0104 perf] jdk=${System.getProperty("java.version")}" +
                " os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")}",
        )

        // ── 冷启动：独立表 + 独立枚举器，含建表与索引构建 ──────────────────
        var coldCandidateCount = 0
        val coldNanos = timed {
            val coldTable = FretboardTable(Tuning.Standard)
            val coldEnumerator = FretCandidateEnumerator(coldTable)
            coldCandidateCount = enumeratePage(coldEnumerator, page)
        }
        assertTrue(coldCandidateCount >= pageSize, "每个音至少一个候选，300 个音至少 300 条")

        // ── 预热后：共享标准表，重复枚举同一页 ─────────────────────────────
        val enumerator = FretCandidateEnumerator()
        repeat(200) { enumeratePage(enumerator, page) }

        val rounds = 50
        val samples = LongArray(rounds) { timed { enumeratePage(enumerator, page) } }
        val best = samples.minOrNull()!!
        val median = samples.sorted()[rounds / 2]
        val worst = samples.maxOrNull()!!

        fun perNoteNanos(pageNanos: Long): Double = pageNanos.toDouble() / pageSize
        fun micros(pageNanos: Long): Double = pageNanos / 1_000.0

        println(
            "[T-0104 perf] cold: 300 次枚举（新建表 + 索引）合计 ${micros(coldNanos)} µs，" +
                "冷启动候选中位数 ${perNoteNanos(coldNanos)} ns/音",
        )
        println(
            "[T-0104 perf] warm best: ${micros(best)} µs/页（${perNoteNanos(best)} ns/音）；" +
                "median: ${micros(median)} µs/页（${perNoteNanos(median)} ns/音）；" +
                "worst: ${micros(worst)} µs/页",
        )
        println("[T-0104 perf] 单页预算 400 ms，占 ${median / 400_000_000.0 * 100}%")

        // 守卫：远低于 400 ms 预算，也低于 40 ms；失败说明实现退化，不是机器慢。
        assertTrue(best < 40_000_000L, "300 音一页最好 ${micros(best)} µs，超过 40 ms 守卫线")
    }
}
