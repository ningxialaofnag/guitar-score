package com.guitarscore.app.performance

import com.guitarscore.contract.LayoutResult
import com.guitarscore.ui.performance.AutoAdvanceRules
import com.guitarscore.ui.performance.MonotonicPerformanceClock
import com.guitarscore.ui.performance.PerformanceClock
import com.guitarscore.ui.performance.PerformanceSession
import com.guitarscore.ui.performance.RowTiming

/**
 * 一首曲子的**演奏模式**派生数据（T-0402）：按行放大的排版 + 每行演奏时间。
 *
 * 与 [com.guitarscore.app.ScoreDocument] 里的整页排版分开：演奏模式用
 * `LayoutRules.PERFORMANCE` + `LayoutMode.PERFORMANCE` 重新排一次（线距 2.88 mm，
 * 一行一页），横向坐标仍由排版层给出——应用外壳不重算任何几何。
 *
 * 行时间由 `ScoreTempoRowTiming` 从 `Score.tempo_map` 积分得到；它按记谱顺序计算、
 * 不展开反复（见 `docs/handoff/performance-mode.md` 的已知缺口）。带反复的曲子里
 * 反复段的第二遍会提前推进，这是 T-0402 仍未解决的事情，已写进交接文档。
 */
data class PerformanceDocument(
    val layout: LayoutResult,
    val rowTimings: List<RowTiming>,
) {
    val rowCount: Int get() = layout.system_count

    /**
     * 新建一次演奏会话。每次进入演奏模式都从当前行重新计时；状态机本身在
     * [PerformanceSession] 里，这里只是装配（时间源已经算好）。
     */
    fun newSession(
        clock: PerformanceClock = MonotonicPerformanceClock,
        autoAdvance: AutoAdvanceRules = AutoAdvanceRules(),
        initialRow: Int = 0,
    ): PerformanceSession = PerformanceSession(
        row_timings = rowTimings,
        auto_advance = autoAdvance,
        clock = clock,
        initial_row = initialRow,
    )
}
