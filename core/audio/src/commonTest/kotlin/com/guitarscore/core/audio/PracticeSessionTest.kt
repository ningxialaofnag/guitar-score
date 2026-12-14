package com.guitarscore.core.audio

import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.Judgement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * T-0508：实时练习会话（[PracticeSession]）的缓冲/配对/超时/收尾。
 *
 * 与 [CalibratorTest] 的分工：校准器的对齐策略由那边测；本类只守「起音先到、音高晚到」
 * 这条实时链路上的接线语义，以及它不能改变校准结果。
 */
class PracticeSessionTest {

    private fun config(wait: Double = 0.12): PracticeSessionConfig = PracticeSessionConfig(
        calibrator = CalibratorConfig(
            secondsPerTickHint = CalibFixtures.SECONDS_PER_TICK_120_BPM,
            clock = CalibFixtures.fixedClock(),
        ),
        pitchWaitSeconds = wait,
    )

    @Test
    fun streaming_onsets_then_pitches_matches_batch_calibration() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = CalibFixtures.Performance()
        for (index in 0 until 8) performance.playEvent(timeline, index)

        // 批处理基准：一次性把所有起音/音高喂给校准器。
        val batch = CalibratorImpl(
            CalibratorConfig(
                secondsPerTickHint = CalibFixtures.SECONDS_PER_TICK_120_BPM,
                clock = CalibFixtures.fixedClock(),
            ),
        )
        batch.begin(timeline, CalibOptions())
        batch.feed(performance.onsets, performance.pitches)
        val batchReport = batch.finish()

        // 实时：按到达时间顺序，起音先到、对应音高 30 ms 后到；采集时钟每 10 ms 推进一次。
        val session = PracticeSession(timeline, CalibOptions(), config())
        data class Arrival(val time: Double, val onset: Int?, val pitch: Int?)
        val arrivals = ArrayList<Arrival>()
        performance.onsets.forEachIndexed { index, onset ->
            arrivals += Arrival(onset.time_seconds, index, null)
            arrivals += Arrival(performance.pitches[index].time_seconds, null, index)
        }
        arrivals.sortBy { it.time }
        var clock = 0.0
        var next = 0
        while (next < arrivals.size || clock < 5.0) {
            clock += 0.01
            while (next < arrivals.size && arrivals[next].time <= clock) {
                val arrival = arrivals[next]
                if (arrival.onset != null) {
                    session.onOnset(performance.onsets[arrival.onset])
                } else if (arrival.pitch != null) {
                    session.onPitch(performance.pitches[arrival.pitch])
                }
                next++
            }
            session.advanceTo(clock)
            if (next >= arrivals.size && clock >= arrivals.last().time + 0.2) break
        }
        val live = session.snapshot()
        assertEquals(8, live.judged, "8 个音都应在音高到达时立刻判定：$live")
        assertEquals(8, live.correct, "逐音应全判对：$live")
        assertEquals(0, live.pending)
        assertEquals(0, live.undetermined)

        val result = session.finish()
        assertEquals(batchReport.per_note.size, result.report.per_note.size)
        for ((streamed, batched) in result.report.per_note.zip(batchReport.per_note)) {
            assertEquals(batched.note_id, streamed.note_id)
            assertEquals(batched.judgement, streamed.judgement, "第 ${streamed.linear_index} 音判定不一致")
            assertEquals(batched.expected_onset_seconds, streamed.expected_onset_seconds)
            assertEquals(batched.observed_onset_seconds, streamed.observed_onset_seconds)
        }
        assertEquals(batchReport.summary, result.report.summary)
        assertTrue(result.snapshot.finished)
        assertEquals(8, result.snapshot.correct)
        assertTrue(result.digest.measures.isNotEmpty())
    }

    @Test
    fun pitch_arriving_after_the_onset_but_before_the_deadline_is_used() {
        val timeline = CalibFixtures.scaleTimeline(1)
        val session = PracticeSession(timeline, CalibOptions(), config())
        session.onOnset(CalibFixtures.onset(0.0, id = "o0"))
        var live = session.advanceTo(0.05)
        assertEquals(0, live.judged, "音高还没到，不能提前下结论")
        assertEquals(1, live.pending)
        live = session.onPitch(CalibFixtures.pitch(0.03, 60))
        assertEquals(1, live.judged)
        assertEquals(1, live.correct)
        assertEquals(Judgement.CORRECT, live.lastNote?.judgement)
        assertEquals(0, live.pending)
        assertEquals(0, live.undetermined)
    }

    @Test
    fun missing_pitch_flushes_as_undetermined_and_late_pitch_is_ignored() {
        val timeline = CalibFixtures.scaleTimeline(2)
        val session = PracticeSession(timeline, CalibOptions(), config())
        session.onOnset(CalibFixtures.onset(0.0, id = "o0"))
        var live = session.advanceTo(0.10)
        assertEquals(0, live.judged, "超时前不补投")
        live = session.advanceTo(0.125)
        assertEquals(1, live.judged, "等满 0.12 s 后按超时投递")
        assertEquals(1, live.undetermined)
        assertEquals(0, live.pending)
        // 起音已经判过：迟到的音高不能再造第二条判定。
        live = session.onPitch(CalibFixtures.pitch(0.03, 60))
        assertEquals(1, live.judged)
        assertEquals(1, live.pitches)
        assertEquals(1, live.undetermined)
        assertEquals(0, live.pending)
        // 第二个音正常带音高到达，仍然可以判对。
        session.onOnset(CalibFixtures.onset(0.5, id = "o1"))
        live = session.onPitch(CalibFixtures.pitch(0.53, 61))
        assertEquals(2, live.judged)
        assertEquals(1, live.correct)
    }

    @Test
    fun finish_flushes_pending_without_pitch_and_is_idempotent() {
        val timeline = CalibFixtures.scaleTimeline(2)
        val session = PracticeSession(timeline, CalibOptions(), config())
        session.onOnset(CalibFixtures.onset(0.0, id = "o0"))
        val first = session.finish()
        assertEquals(1, first.report.per_note.size)
        assertEquals(Judgement.UNDETERMINED, first.report.per_note[0].judgement)
        assertEquals(0, first.snapshot.pending)
        assertTrue(first.snapshot.finished)
        assertEquals(0, first.report.summary.accuracy_denominator)
        assertEquals(null, first.report.summary.accuracy)
        val second = session.finish()
        assertEquals(first.report.report_id, second.report.report_id)
        assertEquals(first.report.summary, second.report.summary)

        // 收尾后的迟到事件不再改变任何计数。
        val late = session.onOnset(CalibFixtures.onset(0.5, id = "late"))
        assertEquals(1, late.onsets)
        assertEquals(0, session.advanceTo(1.0).judged - first.snapshot.judged)
    }

    @Test
    fun manual_corrections_reach_the_final_report() {
        val timeline = CalibFixtures.scaleTimeline(1)
        val session = PracticeSession(timeline, CalibOptions(), config())
        session.onOnset(CalibFixtures.onset(0.0, id = "o0"))
        session.onPitch(CalibFixtures.pitch(0.03, 60))
        session.correct("n0", Judgement.UNDETERMINED)
        val result = session.finish()
        assertEquals(Judgement.UNDETERMINED, result.report.per_note[0].judgement)
        assertEquals(0, result.report.summary.accuracy_denominator)
        assertEquals(null, result.report.summary.accuracy)
        assertEquals(1, result.report.manual_corrections.size)
        assertEquals(1, result.snapshot.undetermined)
        assertEquals(0, result.snapshot.correct)
        assertNotNull(result.digest.alignment.seconds_per_tick)
    }
}
