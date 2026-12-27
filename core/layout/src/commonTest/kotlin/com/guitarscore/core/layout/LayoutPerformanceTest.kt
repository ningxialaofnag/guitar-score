package com.guitarscore.core.layout

import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 200 小节的缩放重排实测：线距 1.50 mm → 2.88 mm。
 *
 * 这对应 spike §2.4 的 F 场景（换线距 + 重排），但 spike 那 8.15 ms 里的「重排」
 * 只算了渲染层重建绘制指令，**不含上游布局**；spike 明确指出 200 ms 预算几乎全在
 * 上游。本测试就是那份上游的实测：摊平 → 分列 → 断行 → 两端对齐 → 分页 → 字形。
 *
 * 数字每次跑测试时重新测并打印（不写死），断言只用契约的 200 ms 硬预算。
 */
class LayoutPerformanceTest {

    private val score = simpleScore(200) // 800 事件
    private val timeline = timelineOf(score)
    private val fingering = emptyFingering(score.score_revision)
    private val viewport = portraitViewport()

    @Test
    fun two_hundred_measures_reflow_from_1_50_to_2_88_mm_stays_under_budget() {
        val pageRules = LayoutRules.PAGE // 1.50 mm
        val performanceRules = LayoutRules.PERFORMANCE // 2.88 mm
        val pageEngine = ScoreLayoutEngine(pageRules)
        val performanceEngine = ScoreLayoutEngine(performanceRules)

        // 预热：JIT + 类加载不算进实测值（真实产品是长期运行的进程）。
        repeat(WARMUP_ROUNDS) {
            pageEngine.build(score, timeline, fingering, viewport, LayoutMode.PAGE, LayoutOptions())
            performanceEngine.build(score, timeline, fingering, viewport, LayoutMode.PAGE, LayoutOptions())
        }

        val pageSamples = (0 until SAMPLE_ROUNDS).map {
            pageEngine.build(score, timeline, fingering, viewport, LayoutMode.PAGE, LayoutOptions())
                as ScoreLayoutResult
        }
        val reflowSamples = (0 until SAMPLE_ROUNDS).map {
            performanceEngine.build(score, timeline, fingering, viewport, LayoutMode.PAGE, LayoutOptions())
                as ScoreLayoutResult
        }
        val performanceSamples = (0 until SAMPLE_ROUNDS).map {
            performanceEngine.build(score, timeline, fingering, viewport, LayoutMode.PERFORMANCE, LayoutOptions())
                as ScoreLayoutResult
        }

        val page = pageSamples.first()
        val reflow = reflowSamples.first()
        val performance = performanceSamples.first()
        val pageMs = medianMillis(pageSamples.map { it.build_elapsed_nanos })
        val reflowMs = medianMillis(reflowSamples.map { it.build_elapsed_nanos })
        val performanceMs = medianMillis(performanceSamples.map { it.build_elapsed_nanos })
        // T-0301：纵向避让本身的耗时（只含逐列求解，不含字形发射）。
        val avoidanceMs = medianMillis(pageSamples.map { it.avoidance.elapsed_nanos })
        val reflowAvoidanceMs = medianMillis(reflowSamples.map { it.avoidance.elapsed_nanos })
        val performanceAvoidanceMs = medianMillis(performanceSamples.map { it.avoidance.elapsed_nanos })
        val markerCount = page.avoidance.placed_count + page.avoidance.dropped_count

        println(
            "[T-0207 排版实测] 200 小节 / ${page.event_count} 事件：" +
                " 线距 1.50mm = $pageMs ms（${page.system_count} system / ${page.pages.size} 页）" +
                " | 切到 2.88mm = $reflowMs ms（${reflow.system_count} system / ${reflow.pages.size} 页）" +
                " | 2.88mm 演奏模式 = $performanceMs ms（${performance.system_count} system / ${performance.pages.size} 页）" +
                " | 预算 200 ms",
        )
        println(
            "[T-0301 纵向避让实测] 800 列 / $markerCount 个标记：" +
                " 1.50mm = $avoidanceMs ms" +
                " | 2.88mm = $reflowAvoidanceMs ms" +
                " | 2.88mm 演奏模式 = $performanceAvoidanceMs ms" +
                " | 丢弃 ${page.avoidance.dropped_count} 个 / 最大位移 ${page.avoidance.max_displacement_px} px" +
                " | 预算 5 ms",
        )

        // 契约 N-06：缩放重排 ≤200 ms。两次都在预算内（超预算时 build 自己会抛）。
        assertTrue(pageMs < 200.0, "1.50mm 重排超预算：$pageMs ms")
        assertTrue(reflowMs < 200.0, "2.88mm 重排超预算：$reflowMs ms")

        // T-0301：纵向避让这一段 ≤5 ms（整页 800 列 / 2400 个标记）。三个场景都要在预算内。
        assertTrue(avoidanceMs > 0.0, "避让耗时测得 0：测量代码没跑到（这条断言防止预算断言变成空断言）")
        assertTrue(avoidanceMs < 5.0, "整页避让超预算：$avoidanceMs ms")
        assertTrue(reflowAvoidanceMs < 5.0, "2.88mm 整页避让超预算：$reflowAvoidanceMs ms")
        assertTrue(performanceAvoidanceMs < 5.0, "演奏模式整页避让超预算：$performanceAvoidanceMs ms")

        // 线距变大 → 每行装的小节更少 → system 更多；事件总数不变。
        assertTrue(
            reflow.system_count > page.system_count,
            "线距变大后 system 应变多：${page.system_count} → ${reflow.system_count}",
        )
        assertEquals(page.event_count, reflow.event_count)

        // 演奏模式只改分页，不改断行。
        assertEquals(reflow.system_count, performance.system_count)
        assertEquals(performance.system_count, performance.pages.size)
    }

    /**
     * T-0301：整页避让的稳态耗时。
     *
     * 第一个测试把避让放在「T-0207 那条重排链路」里测，前几轮还在 JIT 编译期（同一份活
     * 0.62 ms vs 0.12 ms 差 5 倍），不适合当「这一段到底多贵」的结论。这里独立预热后取
     * 9 轮中位数，报的是**稳态**值；预算仍是 5 ms。
     */
    @Test
    fun whole_page_vertical_avoidance_stays_under_five_milliseconds() {
        val engine = ScoreLayoutEngine()
        val options = LayoutOptions()
        repeat(AVOIDANCE_WARMUP_ROUNDS) {
            engine.build(score, timeline, fingering, viewport, LayoutMode.PAGE, options)
        }
        val samples = (0 until AVOIDANCE_SAMPLE_ROUNDS).map {
            engine.build(score, timeline, fingering, viewport, LayoutMode.PAGE, options) as ScoreLayoutResult
        }
        val avoidanceMs = medianMillis(samples.map { it.avoidance.elapsed_nanos })
        val report = samples.first().avoidance
        println(
            "[T-0301 纵向避让稳态实测] 200 小节 / ${samples.first().event_count} 事件 / " +
                "${report.placed_count} 个标记：避让 = $avoidanceMs ms（$AVOIDANCE_SAMPLE_ROUNDS 轮中位数，" +
                "预热 $AVOIDANCE_WARMUP_ROUNDS 轮）| 丢弃 ${report.dropped_count} 个 | 预算 5 ms",
        )
        assertTrue(avoidanceMs > 0.0, "避让耗时测得 0：测量代码没跑到（这条断言防止预算断言变成空断言）")
        assertTrue(avoidanceMs < 5.0, "整页避让超预算：$avoidanceMs ms")
    }

    // ── 工具：中位数 + 可控小数位的毫秒格式 ────────────────────────────────

    private fun medianMillis(nanos: List<Long>): Double {
        val sorted = nanos.sorted()
        return sorted[sorted.size / 2].toDouble() / 1_000_000.0
    }

    private companion object {
        const val WARMUP_ROUNDS: Int = 3
        const val SAMPLE_ROUNDS: Int = 7
        const val AVOIDANCE_WARMUP_ROUNDS: Int = 10
        const val AVOIDANCE_SAMPLE_ROUNDS: Int = 9
    }
}
