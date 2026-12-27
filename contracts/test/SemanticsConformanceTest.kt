@file:Suppress("unused")

package com.guitarscore.contract

object SemanticsConformanceTest {

    /** 展开后事件总数与人工计算一致。 */
    fun expand_event_count_matches_manual_count() {
        TODO(
            """
            样本：含简单反复、一二房、D.C. al Fine 的 4 小节谱。
            人工计算每个 pass 的事件数，断言：
            1. timeline.events.size == 人工总数；
            2. 每个线性事件带 pass_number（>=1）与 jump_reason；
            3. score_measure_index 在反复处重复出现，但 measure_index 不重复。
            """.trimIndent()
        )
    }

    /** 线性序号连续且唯一（F-02）。 */
    fun linear_indices_are_contiguous_and_unique() {
        TODO("对 i in events.indices 断言 events[i].linear_index == i；playback_map[i].linear_index == i；无洞无重复。")
    }

    /** H3：死循环样本必须抛错，不能挂死/截断。 */
    fun expand_loop_guard_throws_at_four_times_score_length() {
        TODO(
            """
            样本：Repeat(from=0,to=0,times=2) + D.S. 指向自身。
            断言：
            1. 在 2 秒超时内抛 ExpandLoopException（不是超时/挂死/返回部分结果）；
            2. 异常 limit == 4 * score 的事件总数（按事件数，不按小节数）；
            3. 正常谱展开数 < limit 时不误报。
            """.trimIndent()
        )
    }

    /** validate 不抛异常，返回稳定顺序的问题列表。 */
    fun validate_returns_issues_without_throwing() {
        TODO(
            """
            1. 合法谱：返回 List<Issue>（可为空），不抛；
            2. 故意造延音两端音高不同：返回 severity=ERROR、code 含 TIE 的 Issue；
            3. 故意造连音 hammer 目标右手非空：返回 ERROR；
            4. 同一输入两次 validate 顺序一致（measure_index→note_id→code）。
            """.trimIndent()
        )
    }

    /** F-03：延音终点右手为空；hammer/pull 目标右手为空且同弦。 */
    fun tie_and_slur_assertions_are_enforced() {
        TODO(
            """
            1. 延音终点：tie.is_tie_stop == true → right_finger == null；
            2. 连音 hammer_on/pull_off 目标：right_finger == null 且 string_id == 源音 string_id；
            3. slide：两端 string_id 相同、fret 不同；
            违反任一条 → validate 返回 ERROR，且求解器不得输出该 assignment。
            """.trimIndent()
        )
    }

    /** 变音作用域 R1–R7。 */
    fun accidental_scope_rules_are_covered() {
        TODO("为 R1–R7 各准备一个最小用例，断言 validate 的 Issue code 与位置；R5（tie 跨小节）必须不重置。")
    }
}
