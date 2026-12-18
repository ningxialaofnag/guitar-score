package com.guitarscore.app.performance

import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Score
import com.guitarscore.ui.performance.RowTiming
import com.guitarscore.ui.performance.ScoreTempoRowTiming

/**
 * 演奏模式的行时间：按**实际演奏顺序**排，而不是按印刷顺序只算一遍。
 *
 * `ScoreTempoRowTiming` 只认得印刷顺序的 `Score` 与 `Score.measures`。带反复/跳转的
 * 曲子里，同一行会被演奏多遍，反复回到前面行时又会把后面的行重新显示一遍。这里用
 * `LinearTimeline` 的展开结果还原每一遍实际走过哪些小节，再按「同一印刷行连续出现」
 * 合并成一条 [RowTiming]：
 *
 * - 2 小节反复、同在一行：这一行的时间 = 两遍之和（画面一直停在同一行），不是 1 遍；
 * - 反复跨两行 A→B：实际行序是 A、B、A、B，四条 [RowTiming] 的 `system_index`
 *   也按 0、1、0、1 重复，后面的新行不会被提前切走；
 * - 跳回一行中间（比如从第 4 小节回到第 1 小节，同属第 2 行）：从实际落在该行的
 *   第一小节起算，并延续到该次停留的最后一小节。
 *
 * 没有反复/跳转/二房时直接沿用原来的 [ScoreTempoRowTiming]，保持无反复曲目的
 * 逐位结果不变。反复曲若缺失可定位的印刷行（比如整行空小节且时间轴无可映射事件），
 * 也退回旧结果——宁可保持旧行为也不能丢行或算出越界的 `system_index`。
 */
internal object PerformanceRowTiming {

    fun rows(score: Score, timeline: LinearTimeline, layout: LayoutResult): List<RowTiming> {
        val fallback = ScoreTempoRowTiming(score).rows(layout)
        if (layout.system_count == 0 || timeline.events.isEmpty()) return fallback
        val playback = score.playback_map
        if (playback.repeats.isEmpty() && playback.voltas.isEmpty() && playback.jumps.isEmpty()) {
            return fallback
        }

        val systemByMeasure = IntArray(score.measures.size) { -1 }
        for (systemIndex in 0 until layout.system_count) {
            val span = layout.system(systemIndex).measure_span
            val from = maxOf(0, span.from)
            val to = minOf(systemByMeasure.lastIndex, span.to)
            if (from <= to) {
                for (measureIndex in from..to) {
                    if (systemByMeasure[measureIndex] < 0) systemByMeasure[measureIndex] = systemIndex
                }
            }
        }

        data class Visit(
            val measureIndex: Int,
            var contentEndTick: Long,
        )

        // 同一次经过某小节的所有事件共享「绝对 onset − 小节内 onset」这个起点 tick。
        // 与 PlaybackPlanBuilder 同一口径；同一遍多个声部只算一次小节访问。
        val visitsByStart = LinkedHashMap<Long, Visit>()
        for (event in timeline.events) {
            val localStart = event.source_event.onset_tick
            val startTick = event.onset_tick - localStart
            val contentEnd = localStart + event.duration_tick
            val existing = visitsByStart[startTick]
            if (existing == null) {
                visitsByStart[startTick] = Visit(event.score_measure_index, contentEnd)
            } else {
                existing.contentEndTick = maxOf(existing.contentEndTick, contentEnd)
            }
        }

        data class TimedVisit(
            val systemIndex: Int,
            val startSeconds: Double,
            val endSeconds: Double,
        )

        val timing = ScoreTempoRowTiming(score)
        val measures = score.measures.associateBy { it.measure_index }
        val visits = ArrayList<TimedVisit>(visitsByStart.size)
        var elapsed = 0.0
        for (entry in visitsByStart.entries.sortedBy { it.key }) {
            val visit = entry.value
            val measure = measures[visit.measureIndex] ?: return fallback
            val systemIndex = systemByMeasure.getOrNull(visit.measureIndex) ?: return fallback
            if (systemIndex < 0) return fallback
            val advanceTicks = maxOf(measure.duration_ticks, visit.contentEndTick)
            val duration = (
                timing.secondsAt(measure.start_tick + advanceTicks) -
                    timing.secondsAt(measure.start_tick)
                ).coerceAtLeast(0.0)
            visits.add(TimedVisit(systemIndex, elapsed, elapsed + duration))
            elapsed += duration
        }

        // 连续落在同一印刷行的小节（包括同一行内反复回到开头）合起来算一次整行停留；
        // 只有回到另一行、再回来时才多出一条 RowTiming，让渲染层用同一个 system_index
        // 再画一次该行，而不是越界地当作下一行去画不存在的 system。
        val rows = ArrayList<RowTiming>()
        var runSystem = -1
        var runStart = 0.0
        var runEnd = 0.0
        for (visit in visits) {
            if (visit.systemIndex == runSystem) {
                runEnd = maxOf(runEnd, visit.endSeconds)
            } else {
                if (runSystem >= 0) rows.add(RowTiming(runSystem, runStart, runEnd))
                runSystem = visit.systemIndex
                runStart = visit.startSeconds
                runEnd = visit.endSeconds
            }
        }
        if (runSystem >= 0) rows.add(RowTiming(runSystem, runStart, runEnd))

        val covered = rows.map { it.system_index }.toSet()
        val expected = (0 until layout.system_count).toSet()
        if (covered != expected) return fallback
        return rows
    }
}
