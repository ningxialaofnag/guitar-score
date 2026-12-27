@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L4 指法求解：候选枚举、手型、硬约束、束搜索、右手分配、局部重算。
 *
 * 线程：必须后台线程；UI 线程只收结果回调。
 * 可取消：收到 [SolveOptions.cancellation] 后 50 ms 内返回/抛
 *         [ContractCancelledException]。检查点至少在每个事件边界。
 * 幂等：同 timeline、同 kb、同 opts（含 random_seed）→ 逐字段相等；
 *       候选顺序稳定（rank 升序，同 rank 按 note_id/linear_index）。
 * 平台：零平台依赖；不得读文件/网络/时间做随机源。
 * 硬预算：`solve` 单页 ≤400 ms（N-07），`resolveLocal` ≤120 ms（N-08）。
 *         超预算抛 [BudgetExceededException]，不返回半成品。
 *
 * **隐性条款 H4（锁定优先）**：`resolveLocal` 必须尊重锁定。以下两类音任何情况下
 * 不得改变弦、品、左手、右手：
 * 1. `prev.locked_note_ids` 中的 note_id；
 * 2. `prev` 中 `user_modified == true` 的 assignment（隐式锁定）。
 * 违反即契约缺陷，不是“可以接受的近似”。
 */
interface FingeringSolver {

    /**
     * 整曲/整页求解。
     *
     * 前置：`timeline.events[i].linear_index == i`；`timeline.score_revision` 与 Score 一致。
     * 后置：
     * - 每条候选为每个“需要发声”的线性事件给出恰好一条 [FingeringAssignment]；
     *   休止符与纯延音终点不产生新 assignment（延音终点右手为空，由源音 assignment 承担保持）；
     * - 所有硬约束违反数 = 0；`rule_violations` 中不得有 severity=ERROR；
     * - `candidate_count == candidates.size`，1..`opts.max_candidates`；
     * - `selected_candidate_rank` 指向存在的候选；
     * - 锁定音在每条候选里都保持原值；若无法保持则整体失败并说明原因；
     * - `locked_note_ids`、`algo_version`、`timeline_revision` 必须回填。
     * 失败：物理无解 → `unsolvable` 非空且 candidates 可为空（不是异常）；
     *       超预算 → [BudgetExceededException]；取消 → [ContractCancelledException]。
     * 性能：单页 400 ms；整曲分段求解时每段必须可取消。
     */
    fun solve(timeline: LinearTimeline, kb: KbHandle, opts: SolveOptions): FingeringResult

    /**
     * 局部重算：只重算 `dirty` 前后各两小节，调用方 ≤120 ms 可感知。
     *
     * 前置：`prev.timeline_revision == timeline.score_revision`；
     *       `dirty` 非空、去重、每个 linear_index 合法。
     * 后置：
     * - 锁定音（见 H4）逐字段不变；非 dirty 窗口内的 assignment 也逐字段不变；
     * - 重算窗口 = dirty 的最小/最大线性事件所在小节 ±2 小节（按谱面小节，不是线性序号）；
     * - 输出的 `locked_note_ids` 必须包含 `prev.locked_note_ids` 与所有 user_modified 的 note_id；
     * - `candidate_count`、候选顺序与 `solve` 的约定一致。
     * 空输入：`dirty` 为空时返回与 `prev` 等值的结果（可返回同一实例），不得重算。
     * 失败：超预算 → [BudgetExceededException]；取消 → [ContractCancelledException]。
     */
    fun resolveLocal(
        timeline: LinearTimeline,
        prev: FingeringResult,
        dirty: List<LinearIndex>,
    ): FingeringResult
}
