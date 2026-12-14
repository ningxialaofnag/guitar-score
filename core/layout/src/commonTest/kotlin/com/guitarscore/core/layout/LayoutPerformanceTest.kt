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

        println(
            "[T-0207 排版实测] 200 小节 / ${page.event_count} 事件：" +
                " 线距 1.50mm = $pageMs ms（${page.system_count} system / ${page.pages.size} 页）" +
                " | 切到 2.88mm = $reflowMs ms（${reflow.system_count} system / ${reflow.pages.size} 页）" +
                " | 2.88mm 演奏模式 = $performanceMs ms（${performance.system_count} system / ${performance.pages.size} 页）" +
                " | 预算 200 ms",
        )

        // 契约 N-06：缩放重排 ≤200 ms。两次都在预算内（超预算时 build 自己会抛）。
        assertTrue(pageMs < 200.0, "1.50mm 重排超预算：$pageMs ms")
        assertTrue(reflowMs < 200.0, "2.88mm 重排超预算：$reflowMs ms")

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

    // ── 工具：中位数 + 可控小数位的毫秒格式 ────────────────────────────────

    private fun medianMillis(nanos: List<Long>): Double {
        val sorted = nanos.sorted()
        return sorted[sorted.size / 2].toDouble() / 1_000_000.0
    }

    private companion object {
        const val WARMUP_ROUNDS: Int = 3
        const val SAMPLE_ROUNDS: Int = 7
    }
}
