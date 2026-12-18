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
 * 行时间由 `PerformanceRowTiming` 按 `LinearTimeline` 的实际演奏顺序算：带反复或
 * 跳转时，同一印刷行会按实际经过的次数重复出现；`rowTimings[i].system_index` 给出
 * 这一次应显示哪一印刷行。没有反复的曲子保持与 `ScoreTempoRowTiming` 相同的结果。
 */
data class PerformanceDocument(
    val layout: LayoutResult,
    val rowTimings: List<RowTiming>,
) {
    /** 实际要依次显示的行次数（含反复回到前面行产生的重复行）。 */
    val rowCount: Int get() = rowTimings.size

    /** 第 i 个演奏行次应显示的印刷行；反复时会出现重复的 system 下标。 */
    val rowSystemIndices: List<Int> get() = rowTimings.map { it.system_index }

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
