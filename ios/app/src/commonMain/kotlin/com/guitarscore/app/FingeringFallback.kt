package com.guitarscore.app

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.KbHandle
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.SolveOptions
import com.guitarscore.core.fingering.FingeringSolverImpl

/**
 * R113/R114：整本 OMR 的「一个坏和弦让全曲六线谱空白」兜底。
 *
 * 指法求解器的契约是整曲全有或全无：只要有一个同时发声组按不出来，就返回
 * `candidates = emptyList()` 和 `unsolvable = [...]`。OMR 把过密/越界的和弦认错很常见，
 * 结果其余本可有解的八分音符也一条指法都没有，六线谱只剩六根空线。
 *
 * 这里**不修改 Score，也不伪造弦品**：只让求解器略过自己判定为不可达 / 接不上的音，
 * 在原来时间轴上直接给出其余音的 assignment。解不出来的音就是没有六线谱数字（仍照常
 * 画在五线谱上），并由 [FingeringFallbackResult.skippedLinearIndices] 明说，交给校对页修。
 *
 * R114 起不再反复「删坏音→整曲重解」：那种做法在《八首小品合集》真实 OMR 谱上
 * 要重跑 14 遍（JVM 16.6 秒，release 模拟器首开 59–128 秒）。现在 `FingeringSolverImpl`
 * 的 `solveSkippingUnreachable` 在一次束搜索里遇到坏点就只略过该事件并保留上一步的束，
 * 仍返回完全一样的 3 个候选、4323 个 assignment、74 个 skipped。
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
    collectCostDetails: Boolean = true,
): FingeringFallbackResult {
    // Kotlin/Native 的模拟器 debug 比 JVM 慢数倍；预算超时只放宽上限（最多 4 倍、仍有限），
    // 不把整本书变成加载失败。正常曲不会触发；预算不是耗时，成功时不会多等。
    var budgetMs = options.time_budget_ms
    while (true) {
        try {
            val partial = solver.solveSkippingUnreachable(
                timeline = timeline,
                kb = kb,
                opts = options.copy(time_budget_ms = budgetMs),
                collectCostDetails = collectCostDetails,
            )
            if (partial.result.candidates.isNotEmpty()) {
                return FingeringFallbackResult(
                    fingering = partial.result,
                    skippedLinearIndices = partial.skippedLinearIndices,
                    attempts = 1,
                )
            }
            // 连一个音都解不出：仍走契约 solve 保留 unsolvable 解释给上层，不冒充部分结果。
            break
        } catch (e: BudgetExceededException) {
            val next = (budgetMs * 2).coerceAtMost(options.time_budget_ms * 4)
            if (next <= budgetMs) throw e
            budgetMs = next
        }
    }
    val strict = solver.solve(timeline, kb, options.copy(time_budget_ms = budgetMs))
    return FingeringFallbackResult(strict, emptySet(), 1)
}
