package com.guitarscore.core.audio

import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.CancellationToken
import com.guitarscore.contract.ConfidenceTier
import com.guitarscore.contract.ContractCancelledException
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.CursorUpdate
import com.guitarscore.contract.DegradationMode
import com.guitarscore.contract.ErrorType
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.PracticeReport
import com.guitarscore.core.audio.CalibFixtures.Performance
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * T-0504 校准器测试。
 *
 * 覆盖契约 [`contracts/test/CalibratorConformanceTest.kt`] 列出的七条：
 * 8 ms/音与曲长无关、10 分钟不脱轨、低置信不计入、三档门限、finish 快且幂等、
 * 降级明示、禁止跨小节跳跃。另加前置条件/取消/和弦/误报忽略。
 */
class CalibratorTest {

    private fun calibrator(hint: Double? = CalibFixtures.SECONDS_PER_TICK_120_BPM): CalibratorImpl =
        CalibratorImpl(
            CalibratorConfig(
                secondsPerTickHint = hint,
                clock = CalibFixtures.fixedClock(),
            ),
        )

    private fun feedAll(
        calibrator: CalibratorImpl,
        performance: Performance,
        batchSize: Int = 4,
    ): List<CursorUpdate> {
        val updates = ArrayList<CursorUpdate>()
        var index = 0
        while (index < performance.onsets.size) {
            val end = minOf(index + batchSize, performance.onsets.size)
            updates.add(
                calibrator.feed(
                    performance.onsets.subList(index, end),
                    performance.pitches.subList(index, end),
                ),
            )
            index = end
        }
        return updates
    }

    // ── 基本对齐 ───────────────────────────────────────────────────────────

    @Test
    fun perfect_performance_is_all_correct_and_cursor_is_monotonic() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance()
        for (index in 0 until 8) performance.playEvent(timeline, index)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())

        val updates = feedAll(calibrator, performance)
        val report = calibrator.finish()

        assertEquals(8, report.per_note.size)
        assertEquals(
            emptyList(),
            report.per_note.filter { it.judgement != Judgement.CORRECT }
                .map { "${it.linear_index}:${it.judgement}:${it.error_type}" },
        )
        assertEquals(1.0, report.summary.accuracy)
        assertEquals(8, report.summary.accuracy_denominator)
        assertEquals(8, report.summary.total_notes)
        assertEquals(0, report.extra_notes.size)
        assertEquals(DegradationMode.NONE, report.degradation.mode)

        var previous = -1
        for (update in updates) {
            assertTrue(update.linear_index >= previous, "游标回退：${update.linear_index} < $previous")
            previous = update.linear_index
        }
        // 逐音判定按 linear_index 升序（schema 要求）。
        assertEquals(
            report.per_note.map { it.linear_index }.sorted(),
            report.per_note.map { it.linear_index },
        )
        // CORRECT 不带错误类型；MISSED 不带实测观测。
        for (judged in report.per_note) {
            if (judged.judgement == Judgement.CORRECT) assertNull(judged.error_type)
            if (judged.judgement == Judgement.MISSED) {
                assertNull(judged.observed_onset_seconds)
                assertNull(judged.observed_pitch_midi)
            }
        }
    }

    @Test
    fun empty_batch_does_not_advance_the_cursor() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val performance = Performance()
        performance.playEvent(timeline, 0)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        calibrator.feed(listOf(performance.onsets[0]), listOf(performance.pitches[0]))
        val before = calibrator.cursorIndex()
        val update = calibrator.feed(emptyList())
        assertEquals(emptyList(), update.judged)
        assertEquals(before, calibrator.cursorIndex())
        assertEquals(before, update.linear_index)
    }

    @Test
    fun wrong_pitch_is_counted_as_wrong_pitch_not_as_missed_plus_extra() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance()
        for (index in 0 until 8) {
            performance.playEvent(
                timeline,
                index,
                midi = if (index == 3) timeline.events[3].pitch_midi!! - 2 else null,
            )
        }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        val judgement = report.per_note[3]
        assertEquals(Judgement.WRONG, judgement.judgement)
        assertEquals(ErrorType.WRONG_PITCH, judgement.error_type)
        assertEquals(ConfidenceTier.CONFIRMED, judgement.tier)
        assertEquals(-200.0, judgement.deviation?.pitch_cents)
        // 跳过代价高于错音代价：不能被拆成「漏音 + 多音」。
        assertEquals(0, report.per_note.count { it.judgement == Judgement.MISSED })
        assertEquals(0, report.extra_notes.size)
        assertEquals(7.0 / 8.0, report.summary.accuracy)
    }

    @Test
    fun skipped_notes_are_missed_and_following_notes_still_line_up() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance()
        for (index in listOf(0, 1, 2, 5, 6, 7)) performance.playEvent(timeline, index)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        assertEquals(Judgement.MISSED, report.per_note[3].judgement)
        assertEquals(ErrorType.MISSED_NOTE, report.per_note[3].error_type)
        assertEquals(Judgement.MISSED, report.per_note[4].judgement)
        for (index in listOf(5, 6, 7)) {
            assertEquals(Judgement.CORRECT, report.per_note[index].judgement, "index=$index 应仍对齐")
        }
        assertEquals(2, report.summary.missed_notes)
        assertEquals(6.0 / 8.0, report.summary.accuracy)
    }

    @Test
    fun rhythm_errors_are_reported_early_or_late() {
        val timeline = CalibFixtures.scaleTimeline(6)
        val performance = Performance()
        for (index in 0 until 6) {
            // ±180 ms：既超过 120 ms 容差，又不至于把相邻音的间隔压到「可疑过密」的 55% 以内
            // （那样会被密度保护判成多音，测的就不是节奏错误了）。
            val offset = when (index) {
                2 -> 0.18
                4 -> -0.18
                else -> 0.0
            }
            performance.playEvent(timeline, index, offsetSeconds = offset)
        }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        assertEquals(ErrorType.RHYTHM_LATE, report.per_note[2].error_type)
        assertEquals(ErrorType.RHYTHM_EARLY, report.per_note[4].error_type)
        assertTrue((report.per_note[2].deviation?.rhythm_ms ?: 0.0) > 120.0)
        assertTrue((report.per_note[4].deviation?.rhythm_ms ?: 0.0) < -120.0)
    }

    // ── 置信度与正确率口径（F-10） ─────────────────────────────────────────

    private fun singleNoteSession(pitchConfidence: Double): PracticeReport {
        val timeline = CalibFixtures.scaleTimeline(1)
        val performance = Performance()
        performance.playEvent(timeline, 0, pitchConfidence = pitchConfidence)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        calibrator.feed(performance.onsets, performance.pitches)
        return calibrator.finish()
    }

    @Test
    fun confidence_tiers_follow_the_default_thresholds() {
        assertEquals(ConfidenceTier.CONFIRMED, singleNoteSession(0.85).per_note.single().tier)
        assertEquals(ConfidenceTier.CONFIRMED, singleNoteSession(1.0).per_note.single().tier)
        assertEquals(ConfidenceTier.SUSPECT, singleNoteSession(0.60).per_note.single().tier)
        assertEquals(ConfidenceTier.SUSPECT, singleNoteSession(0.84).per_note.single().tier)
        assertEquals(ConfidenceTier.UNDETERMINED, singleNoteSession(0.59).per_note.single().tier)
        assertEquals(ConfidenceTier.UNDETERMINED, singleNoteSession(0.0).per_note.single().tier)
    }

    @Test
    fun low_confidence_note_is_undetermined_and_excluded_from_accuracy_denominator() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance()
        for (index in 0 until 8) {
            performance.playEvent(timeline, index, pitchConfidence = if (index == 2) 0.59 else 0.99)
        }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        val undetermined = report.per_note[2]
        assertEquals(ConfidenceTier.UNDETERMINED, undetermined.tier)
        assertEquals(Judgement.UNDETERMINED, undetermined.judgement)
        assertEquals(1, report.summary.undetermined_notes)
        assertEquals(7, report.summary.accuracy_denominator)
        assertEquals(1.0, report.summary.accuracy)
    }

    @Test
    fun without_pitch_evidence_accuracy_is_null_instead_of_faked() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance()
        for (index in 0 until 8) performance.playEvent(timeline, index)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        calibrator.feed(performance.onsets, emptyList())
        val report = calibrator.finish()

        assertEquals(8, report.per_note.size)
        assertEquals(8, report.summary.undetermined_notes)
        assertEquals(0, report.summary.accuracy_denominator)
        assertNull(report.summary.accuracy)
        assertTrue(report.per_note.all { it.judgement == Judgement.UNDETERMINED })
    }

    @Test
    fun ignored_errors_are_excluded_from_accuracy_but_kept_in_the_report() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val performance = Performance()
        for (index in 0 until 4) {
            performance.playEvent(
                timeline,
                index,
                midi = if (index == 1) timeline.events[1].pitch_midi!! + 1 else null,
            )
        }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        calibrator.ignoreErrors(listOf("n1"))
        val report = calibrator.finish()

        assertEquals(listOf("n1"), report.ignored_error_note_ids)
        assertEquals(3, report.summary.accuracy_denominator)
        assertEquals(1.0, report.summary.accuracy)
        // 忽略不等于抹掉：报告里仍然看得见这个错音。
        assertEquals(1, report.summary.wrong_notes)
    }

    // ── 降级明示 ───────────────────────────────────────────────────────────

    @Test
    fun dense_onsets_degrade_to_onset_only_and_say_so() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance()
        performance.playEvent(timeline, 0)
        performance.playEvent(timeline, 1)
        // 谱面下一个音在 1.0 s；这里 0.5 s 之后连打三个 60 ms 间隔的起音（轮指/分解）。
        performance.extra(0.56, timeline.events[1].pitch_midi!!)
        performance.extra(0.62, timeline.events[1].pitch_midi!!)
        performance.extra(0.68, timeline.events[1].pitch_midi!!)

        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        val updates = feedAll(calibrator, performance)
        assertTrue(updates.any { it.degraded }, "降级必须如实反映在 CursorUpdate.degraded")
        val report = calibrator.finish()

        assertEquals(DegradationMode.ONSET_ONLY, report.degradation.mode)
        assertNotNull(report.degradation.reason)
        assertEquals(3, report.extra_notes.size)
    }

    // ── 禁止跨小节跳跃 ─────────────────────────────────────────────────────

    @Test
    fun alignment_never_jumps_across_measures() {
        // 6 小节 × 4 个四分音符；弹完第 1–3 小节后直接跳到第 6 小节。
        val timeline = CalibFixtures.scaleTimeline(24)
        val performance = Performance()
        for (index in 0..11) performance.playEvent(timeline, index)
        performance.playEvent(timeline, 20)

        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        val skippedMeasures = report.per_note.filter { it.linear_index in 12..19 }
        assertEquals(8, skippedMeasures.size)
        assertTrue(
            skippedMeasures.all { it.judgement == Judgement.MISSED },
            "第 4–5 小节只能判漏音，不能被认成第 6 小节：${skippedMeasures.map { "${it.linear_index}:${it.judgement}" }}",
        )
        val jumped = report.per_note.first { it.linear_index == 20 }
        assertEquals(Judgement.CORRECT, jumped.judgement)
        // 没有任何「第 4–5 小节的音」带着第 6 小节的实测时刻。
        val jumpTime = timeline.events[20].onset_tick * CalibFixtures.SECONDS_PER_TICK_120_BPM
        val tainted = report.per_note.filter {
            it.linear_index in 12..19 && abs((it.observed_onset_seconds ?: 0.0) - jumpTime) < 0.3
        }
        assertEquals(emptyList(), tainted.map { it.linear_index })
    }

    // ── 和弦 ───────────────────────────────────────────────────────────────

    @Test
    fun chord_tones_that_were_not_heard_are_undetermined_not_wrong() {
        val timeline = CalibFixtures.chordTimeline(listOf(3, 1))
        val performance = Performance()
        // 第一个和弦只听到最低的那个音（真实的拨弦也常常低音最清楚）。
        val chordStart = timeline.events[0].onset_tick * CalibFixtures.SECONDS_PER_TICK_120_BPM
        val rootPitch = timeline.events[0].pitch_midi!!
        performance.extra(chordStart, rootPitch)
        val secondStart = timeline.events[3].onset_tick * CalibFixtures.SECONDS_PER_TICK_120_BPM
        performance.extra(secondStart, timeline.events[3].pitch_midi!!)

        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        val chord = report.per_note.filter { it.linear_index in 0..2 }
        assertEquals(Judgement.CORRECT, chord.first { it.linear_index == 0 }.judgement)
        assertTrue(chord.filter { it.linear_index != 0 }.all { it.judgement == Judgement.UNDETERMINED })
        assertEquals(Judgement.CORRECT, report.per_note.first { it.linear_index == 3 }.judgement)
    }

    // ── 预算：与曲长无关 ───────────────────────────────────────────────────

    private fun measurePerNoteMillis(count: Int): Double {
        val timeline = CalibFixtures.scaleTimeline(count)
        val performance = Performance()
        for (index in 0 until count) performance.playEvent(timeline, index)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        val mark = TimeSource.Monotonic.markNow()
        var index = 0
        while (index < performance.onsets.size) {
            val end = minOf(index + 8, performance.onsets.size)
            calibrator.feed(
                performance.onsets.subList(index, end),
                performance.pitches.subList(index, end),
            )
            index = end
        }
        calibrator.finish()
        return mark.elapsedNow().inWholeNanoseconds / 1_000_000.0 / count
    }

    @Test
    fun feed_cost_is_independent_of_score_length() {
        // 预热：JIT/分配器稳定之前测出来的比值没有意义。
        measurePerNoteMillis(200)
        val small = (0 until 3).minOf { measurePerNoteMillis(100) }
        val large = (0 until 3).minOf { measurePerNoteMillis(3000) }

        assertTrue(small < 8.0, "100 音时单音 ${small}ms 超预算 8ms")
        assertTrue(large < 8.0, "3000 音时单音 ${large}ms 超预算 8ms")
        // 30 倍的曲长，单音耗时不能跟着涨（契约要求相差 ≤2 倍）。
        assertTrue(
            large <= small * 2.0 + 0.02,
            "单音耗时随曲长增长：100 音 ${small}ms/音，3000 音 ${large}ms/音",
        )
    }

    // ── 10 分钟连续跟随 ────────────────────────────────────────────────────

    @Test
    fun ten_minute_following_does_not_derail() {
        val noteCount = 1200 // 120 BPM 四分音符 ≈ 600 s
        val timeline = CalibFixtures.scaleTimeline(noteCount)
        val performance = Performance()
        var seconds = 0.0
        for (index in 0 until noteCount) {
            performance.playEvent(timeline, index, offsetSeconds = 0.0)
            // 上一步是按 tick 算的时间；按 ±25% 的平滑速度波动重排（周期 30 s）。
            val drift = 1.0 + 0.25 * sin(2.0 * kotlin.math.PI * seconds / 30.0)
            performance.onsets[index] = CalibFixtures.onset(seconds, id = "o$index")
            performance.pitches[index] = CalibFixtures.pitch(
                seconds,
                timeline.events[index].pitch_midi!!,
            )
            seconds += 0.5 * drift
        }

        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        val updates = feedAll(calibrator, performance, batchSize = 8)
        val report = calibrator.finish()

        var previous = -1
        for (update in updates) {
            assertTrue(update.linear_index >= previous, "10 分钟里光标回退：${update.linear_index} < $previous")
            previous = update.linear_index
        }
        assertEquals(noteCount, report.per_note.size)
        assertEquals(0, report.summary.missed_notes, "速度波动不应被判漏音")
        assertEquals(0, report.summary.extra_notes, "速度波动不应产生多音")
        assertTrue(
            (report.summary.accuracy ?: 0.0) >= 0.90,
            "速度波动下正确率 ${report.summary.accuracy}；" +
                report.per_note.filter { it.judgement != Judgement.CORRECT }
                    .take(8)
                    .joinToString("; ") {
                        "#${it.linear_index} ${it.judgement}/${it.error_type} " +
                            "dt=${it.deviation?.rhythm_ms?.toInt()} dur=${it.deviation?.duration_ratio}"
                    } +
                "；error_counts=${report.summary.error_counts}",
        )
    }

    // ── 无 tempo 提示：自估速度 ────────────────────────────────────────────

    @Test
    fun tempo_is_learned_when_no_hint_is_given() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val performance = Performance(secondsPerTick = 1.0 / 800.0) // 100 BPM
        for (index in 0 until 8) performance.playEvent(timeline, index)
        val calibrator = calibrator(hint = null)
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()

        assertNotNull(calibrator.secondsPerTick())
        assertEquals(0, report.summary.missed_notes)
        assertEquals(0, report.extra_notes.size)
        assertEquals(1.0, report.summary.accuracy)
    }

    // ── finish 幂等与前置条件 ──────────────────────────────────────────────

    @Test
    fun finish_is_idempotent_and_reports_the_same_object_values() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val performance = Performance()
        for (index in 0 until 4) performance.playEvent(timeline, index)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val first = calibrator.finish()
        val second = calibrator.finish()
        assertEquals(first, second)
        assertTrue(first.duration_seconds >= 0.0)
        assertTrue(first.started_at_utc.endsWith("Z"), first.started_at_utc)
    }

    @Test
    fun begin_rejects_empty_or_inconsistent_timelines() {
        val calibrator = calibrator()
        val empty = LinearTimeline(
            version = "1.0.0",
            score_revision = 1L,
            events = emptyList(),
            playback_map = emptyList(),
            total_ticks = 0L,
        )
        assertFailsWith<ContractPreconditionException> {
            calibrator.begin(empty, CalibOptions())
        }
        // 非连续 linear_index
        val broken = CalibFixtures.scaleTimeline(2)
        val tampered = broken.copy(
            events = broken.events.map { if (it.linear_index == 1) it.copy(linear_index = 5) else it },
        )
        assertFailsWith<ContractPreconditionException> {
            calibrator.begin(tampered, CalibOptions())
        }
    }

    @Test
    fun session_state_is_enforced() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val performance = Performance()
        for (index in 0 until 4) performance.playEvent(timeline, index)
        val calibrator = calibrator()

        assertFailsWith<ContractPreconditionException> { calibrator.feed(performance.onsets) }
        assertFailsWith<ContractPreconditionException> { calibrator.finish() }

        calibrator.begin(timeline, CalibOptions())
        // 未 finish 就再 begin
        assertFailsWith<ContractPreconditionException> { calibrator.begin(timeline, CalibOptions()) }

        // 乱序起音
        assertFailsWith<ContractPreconditionException> {
            calibrator.feed(
                listOf(
                    CalibFixtures.onset(2.0, id = "a"),
                    CalibFixtures.onset(1.0, id = "b"),
                ),
            )
        }

        feedAll(calibrator, performance)
        calibrator.finish()
        assertFailsWith<ContractPreconditionException> { calibrator.feed(performance.onsets) }
    }

    @Test
    fun cancellation_is_honoured_in_feed_and_finish() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val performance = Performance()
        for (index in 0 until 4) performance.playEvent(timeline, index)
        val cancelled = CancellationToken { true }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions(cancellation = cancelled))
        assertFailsWith<ContractCancelledException> {
            calibrator.feed(performance.onsets, performance.pitches)
        }
        assertFailsWith<ContractCancelledException> { calibrator.finish() }
    }

    // ── 报告口径 ───────────────────────────────────────────────────────────

    @Test
    fun summary_counts_are_consistent_with_per_note_judgements() {
        val timeline = CalibFixtures.scaleTimeline(12)
        val performance = Performance()
        for (index in 0 until 12) {
            when {
                index == 3 -> performance.playEvent(timeline, index, midi = timeline.events[3].pitch_midi!! + 1)
                index == 5 || index == 6 -> Unit // 漏掉
                index == 9 -> performance.playEvent(timeline, index, pitchConfidence = 0.4)
                else -> performance.playEvent(timeline, index)
            }
        }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        feedAll(calibrator, performance)
        val report = calibrator.finish()
        val summary = report.summary

        assertEquals(report.per_note.size, summary.judged_notes)
        assertEquals(12, summary.total_notes)
        assertEquals(
            report.per_note.count { it.judgement == Judgement.CORRECT },
            summary.correct_notes,
        )
        assertEquals(
            report.per_note.count { it.tier == ConfidenceTier.UNDETERMINED },
            summary.undetermined_notes,
        )
        assertEquals(report.extra_notes.size, summary.extra_notes)
        val denominator = report.per_note.count { it.tier != ConfidenceTier.UNDETERMINED }
        assertEquals(denominator, summary.accuracy_denominator)
        if (denominator == 0) {
            assertNull(summary.accuracy)
        } else {
            assertEquals(summary.correct_notes.toDouble() / denominator, summary.accuracy)
        }
        // 错误类型计数与逐音 error_type 一一对应（键是 ErrorType.wire）。
        assertEquals(
            report.per_note.count { it.error_type != null },
            summary.error_counts.values.sum(),
        )
        assertEquals(0.85, report.thresholds.confirmed)
        assertEquals(0.60, report.thresholds.suspect)
    }
}
