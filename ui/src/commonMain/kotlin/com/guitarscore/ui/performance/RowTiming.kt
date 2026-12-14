package com.guitarscore.ui.performance

import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Measure
import com.guitarscore.contract.MeasureSpan
import com.guitarscore.contract.Score
import com.guitarscore.contract.Tick

/**
 * 一行（一个 system）在**演奏时间**里占据的区间，单位秒。
 *
 * 两个来源，按优先级：
 * 1. [RowTimingSource]（宿主可注入）：真正的演奏顺序时间轴（含反复/跳转）应在这里算；
 * 2. [ScoreTempoRowTiming]（本卡默认）：只读 `Score.tempo_map` + `Score.measures`，
 *    按**记谱顺序**算。它不展开反复——一份带反复的谱面，反复段落只印一遍，
 *    本卡的时间源也就只算一遍（见 `docs/handoff/performance-mode.md` 的「未做」）。
 *
 * `start_seconds` / `end_seconds` 必须是**同一坐标系里的绝对时间**（从乐曲开头算）。
 * 自动推进只关心 `end - start` 与行与行之间的先后关系，不要求第一行从 0 开始。
 */
data class RowTiming(
    /** 对应 `LayoutResult.system(index)` 的 system 下标。 */
    val system_index: Int,
    val start_seconds: Double,
    val end_seconds: Double,
) {

    init {
        require(system_index >= 0) { "system_index 不能为负，实际 $system_index" }
        require(start_seconds.isFinite() && end_seconds.isFinite()) {
            "行时间必须是有限值：start=$start_seconds end=$end_seconds"
        }
        require(end_seconds >= start_seconds) {
            "行结束时间不能早于开始：start=$start_seconds end=$end_seconds（system=$system_index）"
        }
    }

    /** 本行在演奏里持续多少秒（可以为 0：空行/坏数据，自动推进会直接跳过它）。 */
    val duration_seconds: Double get() = end_seconds - start_seconds
}

/**
 * 「每一行持续多久」的提供者。
 *
 * 为什么是一个接口而不是直接读 `Score`：`core/semantic` 的 [com.guitarscore.contract.LinearTimeline]
 * 是演奏顺序的权威，但 `:ui` 按 F-04 不依赖语义层（拿不到时间轴，就无法按时间反推 x）。
 * 宿主（应用外壳）手上同时有 Score 和 Timeline，可以注入一个「按 LinearTimeline 算」的实现；
 * 本卡给出一个只读 Score 的默认实现，覆盖没有反复的练习曲/视奏场景。
 *
 * **顺序要求**：返回的列表必须按演奏顺序排列，且每行的自动切换时刻非降序
 * （`PerformanceSession` 会校验）。带反复的曲子里同一 system 可能被演奏多遍——
 * 那是「行出现多次」的时间表，不是「同一行重复出现在列表里」；本卡默认实现不处理
 * 反复（见类文档），接 LinearTimeline 的时间源由后续卡负责。
 */
fun interface RowTimingSource {
    fun rows(layout: LayoutResult): List<RowTiming>
}

/**
 * 默认时间源：`Score.measures` 的起点/时值 + `Score.tempo_map` 的分段速度。
 *
 * # 算法
 *
 * 1. 把每个 `TempoMark` 换算成绝对 tick：`measure.start_tick + tick_in_measure`
 *    （`tick_in_measure` 会被夹进本小节，避免坏数据把速度记号落到下一个小节）；
 * 2. 按 tick 升序排成速度段；同一 tick 上后出现的记号覆盖前面的（稳定排序，
 *    「最后写的那条生效」）；
 * 3. `secondsAt(tick)` 逐段积分：`秒 = Σ Δtick × 60 / (bpm × ticks_per_quarter)`。
 *    第一个速度记号之前用 [default_bpm]；坏 bpm（≤0/NaN）跳过并落回默认；
 * 4. 每一行取 `measure_span.from` 的起点到 `measure_span.to` 的**书写结束点**
 *    （`start_tick + duration_ticks`，不是下一个小节的起点——弱起小节因此按名义时值算）。
 *
 * # 为什么不用 `LinearTimeline`
 *
 * 它是演奏顺序的权威（反复/跳转/一二房都在里面），但 `:ui` 依赖里没有 `:core:semantic`。
 * 本卡不重复实现展开算法（那是 A2 的权威），只提供接口；宿主注入的时间源可以覆盖它。
 * 这是**已知缺口**，不是「差不多就行」：带反复的曲子用默认时间源会提前推进，文档里明写。
 *
 * @param score 乐谱；只读 `measures` / `tempo_map` / `ticks_per_quarter`。
 * @param default_bpm 第一个速度记号之前的速度；默认 120。
 */
class ScoreTempoRowTiming(
    private val score: Score,
    private val default_bpm: Double = DEFAULT_BPM,
) : RowTimingSource {

    init {
        require(default_bpm.isFinite() && default_bpm > 0.0) {
            "default_bpm 必须是正的有限值，实际 $default_bpm"
        }
    }

    private val ticksPerQuarter: Double = score.ticks_per_quarter.coerceAtLeast(1).toDouble()
    private val measuresByIndex: Map<Int, Measure> = score.measures.associateBy { it.measure_index }
    private val orderedMeasures: List<Measure> = score.measures.sortedBy { it.measure_index }
    private val segments: List<TempoSegment> = buildSegments()

    /** 速度段：从 [start_tick] 起（含）按 [bpm] 演奏。 */
    private data class TempoSegment(val start_tick: Tick, val bpm: Double)

    /**
     * 绝对 tick → 从乐曲开头算的秒数。tick ≤ 0 返回 0；超出末尾按最后一段速度外推。
     * 纯函数、无状态，测试直接拿它钉速度积分。
     */
    fun secondsAt(tick: Tick): Double {
        if (tick <= 0L) return 0.0
        var seconds = 0.0
        var cursor = 0L
        var bpm = default_bpm
        for (segment in segments) {
            if (segment.start_tick <= cursor) {
                bpm = segment.bpm
                continue
            }
            if (tick <= segment.start_tick) break
            seconds += (segment.start_tick - cursor).toDouble() * secondsPerTick(bpm)
            cursor = segment.start_tick
            bpm = segment.bpm
        }
        if (tick > cursor) {
            seconds += (tick - cursor).toDouble() * secondsPerTick(bpm)
        }
        return seconds
    }

    override fun rows(layout: LayoutResult): List<RowTiming> =
        (0 until layout.system_count).map { systemIndex ->
            rowFor(systemIndex, layout.system(systemIndex).measure_span)
        }

    /** 直接按小节区间算（预览/测试可绕过 LayoutResult 造输入）。 */
    fun rowsForSpans(spans: List<MeasureSpan>): List<RowTiming> =
        spans.mapIndexed { index, span -> rowFor(index, span) }

    private fun rowFor(systemIndex: Int, span: MeasureSpan): RowTiming {
        if (orderedMeasures.isEmpty()) return RowTiming(systemIndex, 0.0, 0.0)

        // 越界/空洞都夹到最近的真实小节：宁可把一行算成首/末小节，也不抛异常——
        // 时间源是「展示辅助」，不该让一张谱打不开。
        val from = measureAtOrAfter(minOf(span.from, span.to))
            ?: orderedMeasures.first()
        val to = measureAtOrBefore(maxOf(span.from, span.to))
            ?: orderedMeasures.last()
        val startTick = from.start_tick
        val endTick = maxOf(startTick, to.start_tick + to.duration_ticks)
        val startSeconds = secondsAt(startTick)
        val endSeconds = maxOf(startSeconds, secondsAt(endTick))
        return RowTiming(system_index = systemIndex, start_seconds = startSeconds, end_seconds = endSeconds)
    }

    private fun measureAtOrAfter(index: Int): Measure? =
        orderedMeasures.firstOrNull { it.measure_index >= index } ?: orderedMeasures.lastOrNull()

    private fun measureAtOrBefore(index: Int): Measure? =
        orderedMeasures.lastOrNull { it.measure_index <= index } ?: orderedMeasures.firstOrNull()

    private fun secondsPerTick(bpm: Double): Double = 60.0 / (bpm * ticksPerQuarter)

    /**
     * 速度记号 → 速度段。
     *
     * 坏数据（小节不存在、bpm 非正/NaN）一律跳过；同一个绝对 tick 上的多条记号由
     * **列表里靠后**的那条生效（稳定排序后逐条覆盖）。这样导入器把「先 rit. 后 a tempo」
     * 写在同一 tick 时，行为是确定的。
     */
    private fun buildSegments(): List<TempoSegment> {
        val marks = ArrayList<Pair<Tick, Double>>(score.tempo_map.size)
        for (mark in score.tempo_map) {
            val measure = measuresByIndex[mark.measure_index] ?: continue
            if (!mark.bpm.isFinite() || mark.bpm <= 0.0) continue
            val tickInMeasure = mark.tick_in_measure
                .coerceAtLeast(0L)
                .coerceAtMost(measure.duration_ticks.coerceAtLeast(0L))
            marks.add((measure.start_tick + tickInMeasure) to mark.bpm)
        }
        marks.sortBy { it.first }

        val merged = ArrayList<TempoSegment>(marks.size)
        for ((tick, bpm) in marks) {
            if (merged.isNotEmpty() && merged.last().start_tick == tick) {
                merged[merged.lastIndex] = TempoSegment(tick, bpm)
            } else {
                merged.add(TempoSegment(tick, bpm))
            }
        }
        return merged
    }

    companion object {
        /** 没有速度记号时的默认速度。120 BPM 是 MIDI 的默认值，也最容易心算。 */
        const val DEFAULT_BPM: Double = 120.0
    }
}
