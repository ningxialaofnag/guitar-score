@file:Suppress("unused")

package com.guitarscore.contract

object FingeringSolverConformanceTest {

    /** 硬约束违反 = 0。 */
    fun hard_constraint_violations_are_zero() {
        TODO(
            """
            对黄金集前 5 首逐音求解：
            1. 每条候选的每个 assignment：rule_violations 中无 severity=ERROR；
            2. 弦 1..6、品 0..19、左手 1..4 或 null、右手 p/i/m/a 或 null；
            3. 同一时刻同弦不出现两个不同品位；
            4. 延音终点右手为空；hammer/pull 目标右手为空且同弦。
            任何一条失败即 G1 不通过。
            """.trimIndent()
        )
    }

    /** H4：锁定音在任何候选中都不被改动。 */
    fun locked_notes_are_never_changed() {
        TODO(
            """
            1. 取一个已知 assignment，加入 opts.locked_note_ids；
            2. solve 后遍历所有候选：该 note_id 的 string_id/fret/left_finger/right_finger/position
               与锁定值逐字段相等；
            3. 无法保持锁时整体失败并给出原因，不得静默解掉锁。
            """.trimIndent()
        )
    }

    /** H4：user_modified 是隐式锁，局部重算不覆盖。 */
    fun resolve_local_preserves_user_modified_assignments() {
        TODO(
            """
            1. 把 prev 中某 assignment.user_modified 设为 true（不加入 locked_note_ids）；
            2. 修改前后各两小节内另一个音，调 resolveLocal；
            3. 该 assignment 逐字段不变；
            4. 窗口外 assignment 也逐字段不变。
            """.trimIndent()
        )
    }

    /** resolveLocal 只重算 dirty ±2 小节。 */
    fun resolve_local_only_recomputes_two_measures_around_dirty() {
        TODO(
            """
            1. 记录 prev 中窗口外的全部 assignment；
            2. dirty 为第 10 小节一个音；
            3. 断言第 8..12 小节之外的 assignment 与 prev 完全相等；
            4. 耗时 <= 120 ms。
            """.trimIndent()
        )
    }

    /** 幂等与确定性。 */
    fun solve_is_deterministic_for_same_seed() {
        TODO("同 timeline/kb/opts（含 random_seed=0）连续 solve 两次，FingeringResult 逐字段相等，候选顺序相同。")
    }

    /** 候选数量、排名、代价明细。 */
    fun candidates_are_bounded_and_cost_breakdown_is_complete() {
        TODO(
            """
            1. candidate_count == candidates.size，且 1..3（无解除外）；
            2. candidate_rank 1 起唯一，按升序；
            3. 每条 assignment 的 cost_breakdown 七项齐全且 >=0；
            4. details 至少能解释一次换把的起止把位；
            5. selected_candidate_rank 指向存在的候选。
            """.trimIndent()
        )
    }

    /** 超预算即失败，不返回半成品。 */
    fun solve_fails_fast_when_budget_is_exceeded() {
        TODO("把 time_budget_ms 设为极小值（如 1），断言抛 BudgetExceededException，而不是返回不完整 FingeringResult。")
    }
}
