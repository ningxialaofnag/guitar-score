package com.guitarscore.app.playback

import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.MidiPitch
import com.guitarscore.contract.Score
import com.guitarscore.ui.performance.ScoreTempoRowTiming

/**
 * 播放计划里的一条事件（T-0401）。
 *
 * 时间全部是**展开后的演奏时间**（秒，从乐曲开头算）：带反复的曲子里，同一小节会
 * 出现多遍，每一遍都有各自的 `linearIndex` / `onsetSeconds`；这与排版只印一遍是两件事
 * （印在谱面上的位置由 `LayoutResult.eventX(linearIndex)` 给出）。
 *
 * 这里只有时间、音高与线性序号，**没有任何屏幕坐标**——光标横向位置只能去问
 * `LayoutResult.eventX`（F-04 / 契约 H5）。休止符也保留：光标要走，只是不发声。
 */
data class PlaybackEvent(
    val linearIndex: Int,
    val scoreMeasureIndex: Int,
    val voiceIndex: Int,
    val passNumber: Int,
    val onsetSeconds: Double,
    val durationSeconds: Double,
    val pitchMidi: MidiPitch?,
    val isRest: Boolean,
)

/**
 * 一首曲子的播放时间表：按演奏时间排序的事件列表 + 总时长。
 *
 * 由 [PlaybackPlanBuilder] 从 `Score` 与 `LinearTimeline` 派生，**不落盘**（ADR-006：
 * 派生物一律不保存）。同一个 Score + Timeline 必定得到同一份计划。
 */
class PlaybackPlan(
    val events: List<PlaybackEvent>,
    val totalSeconds: Double,
) {
    init {
        require(totalSeconds.isFinite() && totalSeconds >= 0.0) {
            "播放总时长必须是非负有限值，实际 $totalSeconds"
        }
        var previousOnset = Double.NEGATIVE_INFINITY
        for (event in events) {
            require(event.onsetSeconds.isFinite() && event.onsetSeconds >= 0.0) {
                "事件起点非法：${event.linearIndex} → ${event.onsetSeconds}"
            }
            require(event.durationSeconds.isFinite() && event.durationSeconds >= 0.0) {
                "事件时值非法：${event.linearIndex} → ${event.durationSeconds}"
            }
            require(event.onsetSeconds >= previousOnset) {
                "播放事件必须按起点升序：${event.linearIndex} 的 ${event.onsetSeconds} 早于 $previousOnset"
            }
            previousOnset = event.onsetSeconds
        }
    }

    private val onsetByLinearIndex: Map<Int, Double> =
        events.associate { it.linearIndex to it.onsetSeconds }

    /**
     * 某个音频时钟时刻（秒）对应的光标线性序号。
     *
     * 取「起点 ≤ t 的最后一条事件」的线性序号：同一时刻的和弦有多个事件，取线性序号
     * 最大的一个（它们共用同一个 event_x，视觉上不会抖）。t 早于第一条事件时停在第一条，
     * 曲末停在最后一条。
     */
    fun cursorLinearIndexAt(seconds: Double): Int {
        if (events.isEmpty()) return -1
        var low = 0
        var high = events.lastIndex
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (events[mid].onsetSeconds <= seconds + TIME_EPSILON) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return if (answer < 0) events.first().linearIndex else events[answer].linearIndex
    }

    /** 某一线性序号对应事件的起点（秒）；不存在返回 null。 */
    fun onsetSecondsOf(linearIndex: Int): Double? = onsetByLinearIndex[linearIndex]

    /** 某一线性序号对应的事件；不存在返回 null。 */
    fun eventOf(linearIndex: Int): PlaybackEvent? = events.firstOrNull { it.linearIndex == linearIndex }

    private companion object {
        /** 浮点积分会有 1e-12 级别的误差，边界比较留一点容差。 */
        const val TIME_EPSILON = 1e-9
    }
}

/** `Score` + `LinearTimeline` → [PlaybackPlan]。 */
object PlaybackPlanBuilder {

    /**
     * 时间换算复用 :ui 的 [ScoreTempoRowTiming]（同一套 `tempo_map` 积分，默认 120 BPM），
     * 避免 App 外壳与演奏模式各算一套速度。
     *
     * 带反复时，`LinearTimeline` 的 `onset_tick` 是展开后的绝对 tick，而 `tempo_map`
     * 的小节号指向原谱。这里先按 `onset_tick - source_event.onset_tick` 还原每一遍
     * 小节的起点，再按「这一遍走的是原谱哪个小节」取该小节在原谱里的速度时长，
     * 所以反复段每一遍重新按谱面速度演奏，不会沿用跳转前的小节。
     */
    fun build(
        score: Score,
        timeline: LinearTimeline,
        defaultBpm: Double = ScoreTempoRowTiming.DEFAULT_BPM,
    ): PlaybackPlan {
        if (timeline.events.isEmpty()) return PlaybackPlan(emptyList(), 0.0)

        val timing = ScoreTempoRowTiming(score, defaultBpm)
        val measures = score.measures.associateBy { it.measure_index }

        data class Occurrence(val startTick: Long, val measureIndex: Int, val contentEnd: Long)

        val occurrences = LinkedHashMap<Long, Occurrence>()
        for (event in timeline.events) {
            val startTick = event.onset_tick - event.source_event.onset_tick
            val endTick = event.source_event.onset_tick + event.source_event.duration_tick
            val existing = occurrences[startTick]
            if (existing == null) {
                occurrences[startTick] = Occurrence(startTick, event.score_measure_index, endTick)
            } else {
                occurrences[startTick] = existing.copy(
                    contentEnd = maxOf(existing.contentEnd, endTick),
                )
            }
        }

        val ordered = occurrences.values.sortedBy { it.startTick }
        val occurrenceStartSeconds = HashMap<Long, Double>(ordered.size)
        var elapsed = 0.0
        for (occurrence in ordered) {
            occurrenceStartSeconds[occurrence.startTick] = elapsed
            val measure = measures[occurrence.measureIndex]
            val advanceTicks = if (measure == null) {
                occurrence.contentEnd
            } else {
                maxOf(measure.duration_ticks, occurrence.contentEnd)
            }
            val scoreStart = measure?.start_tick ?: 0L
            elapsed += timing.secondsAt(scoreStart + advanceTicks) - timing.secondsAt(scoreStart)
        }

        val events = ArrayList<PlaybackEvent>(timeline.events.size)
        var maxEnd = 0.0
        for (event in timeline.events) {
            val occurrenceStartTick = event.onset_tick - event.source_event.onset_tick
            val occurrenceStart = occurrenceStartSeconds[occurrenceStartTick] ?: 0.0
            val measure = measures[event.score_measure_index]
            val scoreStart = measure?.start_tick ?: 0L
            val localOnset = event.source_event.onset_tick
            val onset = occurrenceStart + (timing.secondsAt(scoreStart + localOnset) - timing.secondsAt(scoreStart))
            val localEnd = localOnset + event.duration_tick
            val duration = (timing.secondsAt(scoreStart + localEnd) - timing.secondsAt(scoreStart + localOnset))
                .coerceAtLeast(0.0)
            maxEnd = maxOf(maxEnd, onset + duration)
            events.add(
                PlaybackEvent(
                    linearIndex = event.linear_index,
                    scoreMeasureIndex = event.score_measure_index,
                    voiceIndex = event.voice_index,
                    passNumber = event.pass_number,
                    onsetSeconds = onset,
                    durationSeconds = duration,
                    pitchMidi = event.pitch_midi,
                    isRest = event.is_rest,
                ),
            )
        }
        events.sortWith(compareBy({ it.onsetSeconds }, { it.linearIndex }))
        return PlaybackPlan(events, maxOf(elapsed, maxEnd))
    }
}
