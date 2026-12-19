package com.guitarscore.app

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.KbHandle
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.SolveOptions
import com.guitarscore.core.fingering.FingeringSolverImpl

/**
 * R113：整本 OMR 的「一个坏和弦让全曲六线谱空白」兜底。
 *
 * 指法求解器的契约是整曲全有或全无：只要有一个同时发声组按不出来，就返回
 * `candidates = emptyList()` 和 `unsolvable = [...]`。OMR 把过密/越界的和弦认错很常见，
 * 结果其余六百多个本来有解的八分音符也一条指法都没有，六线谱只剩六根空线。
 *
 * 这里**不修改 Score，也不伪造弦品**：拿到 unsolvable 后，只把求解输入里那些
 * 求解器明确说物理不可达的音暂时排除，再解一次；成功后把 assignment 的 linear_index
 * 映回原来时间轴。解不出来的音就是没有六线谱数字（仍照常画在五线谱上），并由
 * [SkippedNoteIds] 明说，交给校对页修。只排除有解的坏点，不会拿另一个近似音冒充。
 *
 * 只用于装配层。`FingeringSolverImpl.solve` 本身的「无解 = 无候选」契约保持不变。
 */
internal data class FingeringFallbackResult(
    val fingering: FingeringResult,
    val skippedLinearIndices: Set<Int>,
    val attempts: Int,
)

internal fun solveFingeringWithOutlierFallback(
    timeline: LinearTimeline,
    kb: KbHandle,
    solver: FingeringSolverImpl,
    options: SolveOptions,
    maxAttempts: Int = 32,
): FingeringFallbackResult {
    // Kotlin/Native 的模拟器 debug 比 JVM 慢数倍；整本 1136 个音的可行求解在 JVM
    // 约 0.5–1.3 秒，在 iOS debug 会超过原来的 3.6 秒硬预算。预算超时只放宽一次
    // 上限（最多到 4 倍、仍有限），不把整个可解的书变成加载失败。
    var budgetMs = options.time_budget_ms
    fun solveWithinBudget(value: LinearTimeline): FingeringResult {
        while (true) {
            try {
                return solver.solve(value, kb, options.copy(time_budget_ms = budgetMs))
            } catch (e: BudgetExceededException) {
                val next = (budgetMs * 2).coerceAtMost(options.time_budget_ms * 4)
                if (next <= budgetMs) throw e
                budgetMs = next
            }
        }
    }
    val first = solveWithinBudget(timeline)
    if (first.candidates.isNotEmpty() || first.unsolvable.isEmpty()) {
        return FingeringFallbackResult(first, emptySet(), 1)
    }

    // active[临时时间轴下标] = 原时间轴的 linear_index / 数组下标。
    var active = timeline.events.indices.toList()
    val skipped = LinkedHashSet<Int>()
    var result = first
    var attempts = 1
    while (attempts < maxAttempts && result.candidates.isEmpty() && result.unsolvable.isNotEmpty()) {
        // 这里的 bad.linear_index 是「当前缩减后时间轴」的下标（不是原时间轴的下标）。
        // 必须按 active 的位置删除；只记原下标当过滤条件会在第二轮起错删别的音，
        // 所以《八首小品合集》第一轮 55 个不可达音后始终无解（R113 实测发现）。
        val dropPositions = result.unsolvable
            .map { it.linear_index }
            .filter { it in active.indices }
            .toSet()
        if (dropPositions.isEmpty()) break
        skipped += dropPositions.map { active[it] }
        active = active.filterIndexed { index, _ -> index !in dropPositions }
        if (active.isEmpty()) break

        val events = active.mapIndexed { index, original ->
            timeline.events[original].copy(linear_index = index)
        }
        val reduced = timeline.copy(events = events)
        result = solveWithinBudget(reduced)
        attempts += 1
    }

    if (result.candidates.isEmpty()) {
        // 所有尝试都没有候选：保持原来的「无指法」，不把半份残缺结果冒充结果。
        return FingeringFallbackResult(first, emptySet(), attempts)
    }

    // 成功结果的 linear_index 属于缩减后的时间轴；映回原时间轴供排版按 note_id 挂接。
    val remapped = result.copy(
        timeline_revision = timeline.score_revision,
        candidates = result.candidates.map { solution ->
            solution.copy(
                assignments = solution.assignments.map { assignment ->
                    assignment.copy(
                        linear_index = active.getOrElse(assignment.linear_index) { assignment.linear_index },
                    )
                }.sortedBy { it.linear_index },
            )
        },
        // candidates 非空时按 FingeringResult 契约 unsolvable 必须为空；被跳过的音
        // 由调用方的 skippedLinearIndices / partialFingeringNoteCount 单独说明。
        unsolvable = emptyList(),
    )
    return FingeringFallbackResult(remapped, skipped, attempts)
}
