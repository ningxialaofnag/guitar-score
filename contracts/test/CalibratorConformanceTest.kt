@file:Suppress("unused")

package com.guitarscore.contract

object CalibratorConformanceTest {

    /** 增量对齐开销与曲长无关（8 ms/音）。 */
    fun feed_cost_is_independent_of_score_length() {
        TODO(
            """
            1. 两份 timeline：100 音 vs 3000 音；
            2. 每份逐音 feed 同样数量的 OnsetEvent；
            3. 单音平均耗时相差 <= 2 倍（不是 30 倍）；
            4. 单音耗时 <= 8 ms（目标机打表）。
            """.trimIndent()
        )
    }

    /** 10 分钟连续跟随不脱轨。 */
    fun ten_minute_following_does_not_derail() {
        TODO(
            """
            1. 合成 10 分钟演奏（含 ±30% 速度波动与少量错音）；
            2. 断言 cursor.linear_index 单调不减、不跨小节跳跃、不回到已过小节；
            3. 错音不导致光标停住/回退（错误只标记，不打断）。
            """.trimIndent()
        )
    }

    /** F-10：置信度 <0.6 不计入正确率。 */
    fun low_confidence_is_excluded_from_accuracy() {
        TODO(
            """
            1. 构造一条 confidence=0.59 的判定；
            2. 断言 tier=UNDETERMINED，judgement 不参与 accuracy 分母；
            3. summary.accuracy_denominator 不含该音；
            4. 换成 confidence=0.61：tier=SUSPECT，计入分母。
            """.trimIndent()
        )
    }

    /** 三档门限与默认容差。 */
    fun confidence_tiers_match_default_thresholds() {
        TODO(
            """
            1. confidence 0.85/1.0 → CONFIRMED；
            2. 0.60/0.84 → SUSPECT；
            3. 0.0/0.59 → UNDETERMINED；
            4. 默认容差：音高 ±50 音分、节奏 ±120 ms、时值 ±30%。
            """.trimIndent()
        )
    }

    /** finish ≤2 s 且幂等。 */
    fun finish_is_fast_and_idempotent() {
        TODO(
            """
            1. finish() 耗时 <= 2 s；
            2. 同会话重复 finish() 返回等值 PracticeReport，不再推进；
            3. 报告含逐音判定、置信度、三档分级、错误类型、正确率口径。
            """.trimIndent()
        )
    }

    /** 降级必须明示。 */
    fun degradation_is_reported_explicitly() {
        TODO("轮指/泛音段：CursorUpdate.degraded == true，PracticeReport.degradation.mode != none 且 reason 非空；界面不得静默降级。")
    }

    /** 两阶段对齐：禁止跨小节跳跃。 */
    fun alignment_never_jumps_across_measures() {
        TODO("构造第 3 小节强拍错位到第 5 小节的输入，断言对齐结果不会把第 3 小节音匹配到第 5 小节；超界只判漏音/多音。")
    }
}
