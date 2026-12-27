package com.guitarscore.ui.performance

import com.guitarscore.contract.MeasureSpan
import com.guitarscore.contract.TempoMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 时间源测试：`Score.tempo_map` → 行时间的积分。
 *
 * 这里不睡、不等：全部是纯函数断言。自动推进的「真的会动」在
 * `PerformanceSessionTest` 里用可拨动的时钟验证。
 */
class PerformanceTimingTest {

    private val exact = 1e-9

    private fun tempo(measure: Int, tickInMeasure: Long, bpm: Double): TempoMark =
        TempoMark(measure_index = measure, tick_in_measure = tickInMeasure, bpm = bpm, text = null)

    @Test
    fun default_tempo_is_used_when_tempo_map_is_empty() {
        val score = simpleScore(4)
        val timing = ScoreTempoRowTiming(score)
        assertEquals(0.0, timing.secondsAt(0), exact)
        assertEquals(2.0, timing.secondsAt(BAR), exact, "120 BPM 4/4：一小节 2 秒")
        assertEquals(8.0, timing.secondsAt(4 * BAR), exact)
    }

    @Test
    fun tempo_changes_are_integrated_per_segment() {
        val score = simpleScore(
            4,
            tempo_map = listOf(tempo(measure = 0, tickInMeasure = 0, bpm = 120.0), tempo(2, 0, 60.0)),
        )
        val timing = ScoreTempoRowTiming(score)
        // m0/m1 @120 = 2 s/小节；m2 起 @60 = 4 s/小节。
        assertEquals(4.0, timing.secondsAt(2 * BAR), exact)
        assertEquals(8.0, timing.secondsAt(3 * BAR), exact)
        assertEquals(12.0, timing.secondsAt(4 * BAR), exact)
    }

    @Test
    fun tempo_mark_inside_a_measure_splits_that_measure() {
        val score = simpleScore(
            3,
            tempo_map = listOf(tempo(measure = 1, tickInMeasure = 960, bpm = 60.0)),
        )
        val timing = ScoreTempoRowTiming(score)
        // m0 @120 = 2 s；m1 前半 @120 = 1 s、后半 @60 = 2 s；m2 @60 = 4 s。
        assertEquals(2.0, timing.secondsAt(BAR), exact)
        assertEquals(3.0, timing.secondsAt(BAR + 960), exact)
        assertEquals(5.0, timing.secondsAt(2 * BAR), exact)
        assertEquals(9.0, timing.secondsAt(3 * BAR), exact)
    }

    @Test
    fun time_before_the_first_tempo_mark_uses_default_bpm() {
        val score = simpleScore(4, tempo_map = listOf(tempo(measure = 2, tickInMeasure = 0, bpm = 60.0)))
        val timing = ScoreTempoRowTiming(score)
        assertEquals(4.0, timing.secondsAt(2 * BAR), exact, "前两小节没有速度记号 → 默认 120")
        assertEquals(8.0, timing.secondsAt(3 * BAR), exact, "m2 起 60 BPM，一小节 4 秒")
    }

    @Test
    fun rows_follow_measure_spans_and_tempo() {
        val score = simpleScore(
            4,
            tempo_map = listOf(tempo(measure = 2, tickInMeasure = 0, bpm = 60.0)),
        )
        val layout = FakeLayoutResult(
            systems = listOf(
                fakeSystem(0, measureFrom = 0, measureTo = 1),
                fakeSystem(1, measureFrom = 2, measureTo = 2),
                fakeSystem(2, measureFrom = 3, measureTo = 3),
            ),
        )
        val rows = ScoreTempoRowTiming(score).rows(layout)
        assertEquals(3, rows.size)
        assertEquals(0.0, rows[0].start_seconds, exact)
        assertEquals(4.0, rows[0].end_seconds, exact)
        assertEquals(4.0, rows[1].start_seconds, exact)
        assertEquals(8.0, rows[1].end_seconds, exact)
        assertEquals(8.0, rows[2].start_seconds, exact)
        assertEquals(12.0, rows[2].end_seconds, exact)
    }

    @Test
    fun out_of_range_measure_spans_are_clamped_not_thrown() {
        val score = simpleScore(4)
        val timing = ScoreTempoRowTiming(score)
        val rows = timing.rowsForSpans(
            listOf(
                MeasureSpan(from = 0, to = 99),
                MeasureSpan(from = -5, to = 0),
            ),
        )
        assertEquals(0.0, rows[0].start_seconds, exact)
        assertEquals(8.0, rows[0].end_seconds, exact, "to=99 夹到末小节")
        assertEquals(0.0, rows[1].start_seconds, exact)
        assertEquals(2.0, rows[1].end_seconds, exact, "from 越界夹回首小节")
    }

    @Test
    fun invalid_tempo_marks_are_ignored() {
        val score = simpleScore(
            2,
            tempo_map = listOf(
                tempo(measure = 0, tickInMeasure = 0, bpm = 0.0),
                tempo(measure = 0, tickInMeasure = 0, bpm = Double.NaN),
                tempo(measure = 99, tickInMeasure = 0, bpm = 30.0),
                tempo(measure = 1, tickInMeasure = 999_999, bpm = 60.0),
            ),
        )
        val timing = ScoreTempoRowTiming(score)
        // m0/m1 仍按默认 120 = 2 s/小节；坏 tick 被夹到 m1 末尾（= m2 起点），
        // 从那里起 60 BPM = 4 s/小节。
        assertEquals(2.0, timing.secondsAt(BAR), exact)
        assertEquals(4.0, timing.secondsAt(2 * BAR), exact)
        assertEquals(8.0, timing.secondsAt(3 * BAR), exact)
    }

    @Test
    fun later_mark_wins_when_two_marks_share_the_same_tick() {
        val score = simpleScore(
            1,
            tempo_map = listOf(
                tempo(measure = 0, tickInMeasure = 0, bpm = 100.0),
                tempo(measure = 0, tickInMeasure = 0, bpm = 200.0),
            ),
        )
        val timing = ScoreTempoRowTiming(score)
        assertEquals(1.2, timing.secondsAt(BAR), exact, "200 BPM：1920 tick = 1.2 s")
    }

    @Test
    fun real_performance_layout_has_one_row_per_system_covering_all_measures() {
        val score = simpleScore(8)
        val layout = performanceLayout(score)
        val rows = ScoreTempoRowTiming(score).rows(layout)
        assertEquals(layout.system_count, rows.size)
        assertEquals(0.0, rows.first().start_seconds, exact)
        assertEquals(16.0, rows.last().end_seconds, exact, "8 小节 @120 BPM = 16 s")
        rows.forEachIndexed { index, row ->
            assertEquals(index, row.system_index)
            assertTrue(row.duration_seconds > 0.0, "第 $index 行时长应为正，实际 ${row.duration_seconds}")
        }
        // 相邻行首尾相接（记谱顺序、无反复）。
        for (index in 1 until rows.size) {
            assertEquals(rows[index - 1].end_seconds, rows[index].start_seconds, exact)
        }
    }

    @Test
    fun empty_score_yields_zero_length_rows_without_crashing() {
        val score = scoreOf(measures = emptyList())
        val layout = FakeLayoutResult(systems = listOf(fakeSystem(0, measureFrom = 0, measureTo = 0)))
        val rows = ScoreTempoRowTiming(score).rows(layout)
        assertEquals(1, rows.size)
        assertEquals(0.0, rows[0].start_seconds, exact)
        assertEquals(0.0, rows[0].end_seconds, exact)
    }
}
