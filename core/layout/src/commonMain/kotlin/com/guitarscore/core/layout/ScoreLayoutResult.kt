package com.guitarscore.core.layout

import com.guitarscore.contract.BuiltFrom
import com.guitarscore.contract.InvalidateReason
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearIndex
import com.guitarscore.contract.PageLayout
import com.guitarscore.contract.Px
import com.guitarscore.contract.SystemLayout
import com.guitarscore.contract.Viewport
import kotlin.concurrent.Volatile

/**
 * [LayoutResult] 的不可变实现。
 *
 * 契约里唯一允许变化的状态是失效原因集合（`invalidate` 只置标记，不重建）。
 * 其余成员在 [ScoreLayoutEngine.build] 里一次算完，之后只读。
 *
 * 线程：`build` 在后台线程；结果可以在主线程读。`invalidate` 允许从任何线程调用，
 * 实现用 copy-on-write 的不可变集合 + `@Volatile` 字段，避免出现「读到半个集合」。
 * 这不是强一致的多写者模型（两个线程同时 invalidate 不同原因可能丢一个），
 * 契约也只要求「UI 线程标失效 → 后台重建」这一条单写者路径，故不引入锁。
 *
 * # 线性序号 → 坐标的映射（RFC-2026-003）
 *
 * 排版按记谱顺序、反复段落只印一遍，所以同一个谱面位置可能对应多个线性序号
 * （同一 `note_id` 的每一遍一个），而一行的 `event_x` 只按**印出来的事件**逐项排列。
 * 因此 `event_x` 不能用 `linearIndex - span.from` 当下标：
 * - 无反复时线性序号在行内连续，两者恰好一致；
 * - 有反复时 `linear_index_span` 是非连续区间（契约允许），中间那些序号印在别的行。
 *
 * 实现保留两份映射表（长度 = `event_count`），[eventX] 直接查表：
 * `linear_index → (system 下标, 该事件在本行 event_x 里的下标)`。
 * 这是契约要求的「线性序号 → 谱面位置」映射的可执行形式。
 */
internal class ScoreLayoutResult(
    override val version: String,
    override val layout_id: String,
    override val score_revision: Long,
    override val viewport: Viewport,
    override val mode: LayoutMode,
    override val pages: List<PageLayout>,
    override val built_from: BuiltFrom,
    private val systems: List<SystemLayout>,
    override val event_count: Int,
    /** `linear_index → systems 下标`；每项都必须被填上（构建时保证）。 */
    private val systemByLinearIndex: IntArray,
    /** `linear_index → 该谱面事件在本行 event_x 里的下标`。 */
    private val offsetByLinearIndex: IntArray,
    /** `linear_index → 全局列下标`（诊断用，见 [columnIndexOf]）。 */
    private val columnByLinearIndex: IntArray,
    /**
     * 本次 `build` 实测耗时（纳秒），仅用于诊断与性能断言，**不是契约字段**。
     * 预算判定用的是同一份测量值（超 [com.guitarscore.contract.LayoutOptions.time_budget_ms]
     * 时 `build` 抛 [com.guitarscore.contract.BudgetExceededException]）。
     */
    val build_elapsed_nanos: Long,
    /**
     * 纵向避让的记账（**不是契约字段**，诊断用）：放置了多少标记、丢了哪些（含原因与优先级）、
     * 最大位移、避让本身耗时。极端拥挤时「丢了什么」在这里可查，渲染层与测试都读它。
     */
    val avoidance: AvoidanceReport,
) : LayoutResult {

    override val system_count: Int get() = systems.size

    @Volatile
    private var invalidation_reasons_backing: Set<InvalidateReason> = emptySet()

    @Volatile
    private var invalidated_systems_backing: Set<Int> = emptySet()

    override val invalidation_reasons: Set<InvalidateReason>
        get() = invalidation_reasons_backing

    /**
     * **实现扩展（契约只有结果级失效，没有 system 级标记）**：已失效的 system 下标。
     *
     * 为什么需要它：spike 实测「重录一个 system 的图层 0.51 ms，整页 7.04 ms」，
     * 局部重绘必须是按行的粒度。契约的 `invalidate(reason)` 只带原因、不带 system，
     * 所以这里额外记录一份按行的脏集：
     * - 调契约方法 [invalidate] 时，因为没有行号 → 全部 system 都标脏；
     * - 已知脏行时调扩展方法 [invalidateSystems]，只标那几行。
     *
     * 消费方拿到的静态类型是 `LayoutResult`，看不到本字段；要用按行重绘必须先
     * **走 RFC 把 `invalidate` 扩成带 system 集合的重载**（这是 T-0207 交接单里
     * 明列的契约缺口之一）。在此之前渲染层只能整页重建，或把它当实现细节用。
     */
    val invalidated_system_indices: Set<Int>
        get() = invalidated_systems_backing

    /** 扩展方法：只把选中的 system 标脏（局部重绘用）。越界抛 [IndexOutOfBoundsException]。 */
    fun invalidateSystems(reason: InvalidateReason, systemIndices: Iterable<Int>) {
        val selected = systemIndices.toList()
        for (index in selected) {
            if (index < 0 || index >= systems.size) {
                throw IndexOutOfBoundsException(
                    "system index $index out of bounds: 0 until ${systems.size}",
                )
            }
        }
        markReason(reason)
        invalidated_systems_backing = invalidated_systems_backing + selected
    }

    /** 某个 system 是否已标脏。 */
    fun isSystemInvalidated(index: Int): Boolean = index in invalidated_systems_backing

    override fun system(index: Int): SystemLayout {
        if (index < 0 || index >= systems.size) {
            throw IndexOutOfBoundsException(
                "system index $index out of bounds: 0 until ${systems.size}",
            )
        }
        return systems[index]
    }

    override fun eventX(linearIndex: LinearIndex): Px {
        if (linearIndex < 0 || linearIndex >= event_count) {
            throw IndexOutOfBoundsException(
                "linear index $linearIndex out of bounds: 0 until $event_count",
            )
        }
        val systemIndex = systemByLinearIndex[linearIndex]
        val offset = offsetByLinearIndex[linearIndex]
        check(systemIndex >= 0 && offset >= 0) {
            "linear index $linearIndex 没有映射到任何谱面位置（build 应当已拒绝这种输入）"
        }
        return systems[systemIndex].event_x[offset]
    }

    /**
     * **诊断用**：该线性序号落在哪个 system。
     *
     * 有反复时 `linear_index_span` 非连续，不能用「序号在 span 里」反推行号；
     * 契约没给这个入口（`eventX` 只给 x），测试与调试需要它，所以留在实现里。
     * 越界抛 [IndexOutOfBoundsException]。
     */
    internal fun systemIndexOf(linearIndex: LinearIndex): Int {
        if (linearIndex < 0 || linearIndex >= event_count) {
            throw IndexOutOfBoundsException(
                "linear index $linearIndex out of bounds: 0 until $event_count",
            )
        }
        return systemByLinearIndex[linearIndex]
    }

    /**
     * **诊断用**：该线性序号落在哪个**列**（全局列下标，按记谱顺序编号）。
     *
     * 「同一 `note_id` 的多遍共享一个谱面位置」在这里表现为「多个线性序号映射到同一列」。
     * 越界抛 [IndexOutOfBoundsException]。
     */
    internal fun columnIndexOf(linearIndex: LinearIndex): Int {
        if (linearIndex < 0 || linearIndex >= event_count) {
            throw IndexOutOfBoundsException(
                "linear index $linearIndex out of bounds: 0 until $event_count",
            )
        }
        return columnByLinearIndex[linearIndex]
    }

    override fun invalidate(reason: InvalidateReason) {
        markReason(reason)
        // 契约方法不知道是哪一行坏了 → 保守地全部标脏。
        if (systems.isNotEmpty()) {
            invalidated_systems_backing = systems.indices.toSet()
        }
    }

    private fun markReason(reason: InvalidateReason) {
        val current = invalidation_reasons_backing
        if (reason !in current) {
            invalidation_reasons_backing = current + reason
        }
    }

    /** 诊断用：所有 system 的 `event_x` 总长度（= 印出来的事件数）。 */
    internal fun totalEventXSize(): Int = systems.sumOf { it.event_x.size }
}
