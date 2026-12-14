package com.guitarscore.core.audio

import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.ConfidenceTier
import com.guitarscore.contract.ErrorTolerance
import com.guitarscore.contract.ErrorType
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.PracticeReport
import com.guitarscore.contract.Strictness
import com.guitarscore.core.audio.CalibFixtures.Performance
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0505：错误分级、置信度门限、逐音报告。
 *
 * 契约侧要守的：三档严格度真的改变判定门限、音分容差真的被消费、
 * 人工纠正落到 `manual_corrections`、逐小节口径与总表一致、无法判定不算错误类型。
 */
class CalibratorReportTest {

    private fun calibrator() = CalibratorImpl(
        CalibratorConfig(
            secondsPerTickHint = CalibFixtures.SECONDS_PER_TICK_120_BPM,
            clock = CalibFixtures.fixedClock(),
        ),
    )

    private fun CalibratorImpl.playAll(
        timeline: LinearTimeline,
        performance: Performance,
        batchSize: Int = 4,
    ): CalibratorImpl {
        var index = 0
        while (index < performance.onsets.size) {
            val end = minOf(index + batchSize, performance.onsets.size)
            feed(performance.onsets.subList(index, end), performance.pitches.subList(index, end))
            index = end
        }
        return this
    }

    private fun session(
        timeline: LinearTimeline,
        performance: Performance,
        options: CalibOptions = CalibOptions(),
    ): Pair<CalibratorImpl, PracticeReport> {
        val calibrator = calibrator()
        calibrator.begin(timeline, options)
        calibrator.playAll(timeline, performance)
        return calibrator to calibrator.finish()
    }

    private fun wrongNotes(report: PracticeReport): List<String> =
        report.per_note.filter { it.judgement == Judgement.WRONG }
            .map { "${it.linear_index}:${it.error_type?.wire}" }

    // ── 档位 → 门限 ────────────────────────────────────────────────────────

    @Test
    fun tolerance_profile_multiplies_the_contract_tolerance_by_preset() {
        val base = CalibOptions()
        val standard = base.toleranceProfile()
        assertEquals(Strictness.STANDARD, standard.strictness)
        assertEquals(120.0, standard.rhythmMs)
        assertEquals(50.0, standard.pitchCents)
        assertEquals(0.30, standard.durationRatio)

        val strict = base.copy(strictness = Strictness.STRICT).toleranceProfile()
        assertEquals(72.0, strict.rhythmMs)
        assertEquals(30.0, strict.pitchCents)

        val lenient = base.copy(strictness = Strictness.LENIENT).toleranceProfile()
        assertEquals(192.0, lenient.rhythmMs)
        assertEquals(80.0, lenient.pitchCents)

        // 显式容差照样被尊重：档位只是在调用方给的值上乘系数，不会静默覆盖。
        val explicit = base.copy(
            strictness = Strictness.STRICT,
            tolerance = ErrorTolerance(pitch_cents = 100.0, rhythm_ms = 200.0, duration_ratio = 0.5),
        ).toleranceProfile()
        assertEquals(120.0, explicit.rhythmMs)
        assertEquals(60.0, explicit.pitchCents)
    }

    /**
     * 同一个「末音晚到」的演奏在三个档位上得到三种结论。
     *
     * 为什么只断言**末音**：把末音推晚会顺带把前一个音的实测时值拉长（它的下一个音来晚了），
     * 于是前一个音可能被判 `duration_long`——那是时值维度的事，与档位的节奏门限无关，
     * 混在一起断言就分不清到底是谁在起作用（第一版就踩了这个坑）。
     */
    @Test
    fun strictness_preset_changes_the_verdict_on_the_same_performance() {
        val timeline = CalibFixtures.scaleTimeline(8)
        fun performance(offsetSeconds: Double): Performance {
            val played = Performance()
            for (index in 0 until 8) {
                played.playEvent(timeline, index, offsetSeconds = if (index == 7) offsetSeconds else 0.0)
            }
            return played
        }
        fun lastNote(report: PracticeReport) = report.per_note.single { it.linear_index == 7 }

        // 晚 150 ms：STANDARD（120）判拖拍，LENIENT（192）放行。
        val (_, standard) = session(timeline, performance(0.150), CalibOptions(strictness = Strictness.STANDARD))
        assertEquals(Judgement.WRONG, lastNote(standard).judgement)
        assertEquals(ErrorType.RHYTHM_LATE, lastNote(standard).error_type)
        val deviationMs = lastNote(standard).deviation?.rhythm_ms ?: 0.0
        assertTrue(abs(deviationMs - 150.0) < 1e-6, "实测偏差应为 150 ms，实际 $deviationMs")

        val (_, lenient) = session(timeline, performance(0.150), CalibOptions(strictness = Strictness.LENIENT))
        assertEquals(Judgement.CORRECT, lastNote(lenient).judgement)

        // 晚 100 ms：STANDARD 放行、STRICT（72）判拖拍——把 STRICT 与 STANDARD 也分开。
        val (_, inBand) = session(timeline, performance(0.100), CalibOptions(strictness = Strictness.STANDARD))
        assertEquals(Judgement.CORRECT, lastNote(inBand).judgement)
        assertEquals(1.0, inBand.summary.accuracy)

        val (_, strict) = session(timeline, performance(0.100), CalibOptions(strictness = Strictness.STRICT))
        assertEquals(Judgement.WRONG, lastNote(strict).judgement)
        assertEquals(ErrorType.RHYTHM_LATE, lastNote(strict).error_type)
    }

    @Test
    fun out_of_tune_note_within_the_same_semitone_is_graded_by_the_cents_tolerance() {
        val timeline = CalibFixtures.scaleTimeline(4)

        // +70 音分：STANDARD（50）判错，LENIENT（80）放行。
        fun performance(cents: Double): Performance {
            val played = Performance()
            for (index in 0 until 4) played.playEvent(timeline, index, cents = if (index == 2) cents else 0.0)
            return played
        }

        val (_, standard) = session(timeline, performance(70.0), CalibOptions())
        val judged = standard.per_note.single { it.linear_index == 2 }
        assertEquals(Judgement.WRONG, judged.judgement)
        assertEquals(ErrorType.WRONG_PITCH, judged.error_type)
        assertEquals(70.0, judged.deviation?.pitch_cents)
        assertContains(judged.suggested_fix ?: "", "偏高")
        // 音高是错的，但节奏没错：两项偏差必须分开报。
        assertEquals(0.0, judged.deviation?.rhythm_ms)

        val (_, lenient) = session(timeline, performance(70.0), CalibOptions(strictness = Strictness.LENIENT))
        assertEquals(Judgement.CORRECT, lenient.per_note.single { it.linear_index == 2 }.judgement)

        // 40 音分在 STANDARD 内：不能因为「有偏差」就判错。
        val (_, inTune) = session(timeline, performance(40.0), CalibOptions())
        assertEquals(Judgement.CORRECT, inTune.per_note.single { it.linear_index == 2 }.judgement)
    }

    @Test
    fun duration_tolerance_follows_the_preset_too() {
        // 两个音，第一个是二分音符（960 tick = 1.0 s @120 BPM），第二个晚 25% 进入。
        val events = listOf(
            CalibFixtures.event("a", 0, 0, durationTick = 960, midi = 60),
            CalibFixtures.event("b", 0, 960, durationTick = 960, midi = 62),
        )
        val timeline = CalibFixtures.timeline(events)
        fun performance(): Performance {
            val played = Performance()
            played.playEvent(timeline, 0)
            played.playEvent(timeline, 1, offsetSeconds = 0.25)
            return played
        }

        val (_, standard) = session(timeline, performance(), CalibOptions())
        assertEquals(Judgement.CORRECT, standard.per_note.single { it.linear_index == 0 }.judgement)
        assertEquals(0.25, standard.per_note.single { it.linear_index == 0 }.deviation?.duration_ratio)

        val (_, strict) = session(timeline, performance(), CalibOptions(strictness = Strictness.STRICT))
        val first = strict.per_note.single { it.linear_index == 0 }
        assertEquals(Judgement.WRONG, first.judgement)
        assertEquals(ErrorType.DURATION_LONG, first.error_type)
        assertContains(first.suggested_fix ?: "", "时值长了")
    }

    // ── 错误分级 ───────────────────────────────────────────────────────────

    @Test
    fun whole_voice_missing_is_told_apart_from_scattered_missed_notes() {
        // 第 0 小节两声部：旋律在 0/480/960/1440，低音在 240/720（错开起音）。
        val events = listOf(
            CalibFixtures.event("m0", 0, 0, midi = 64, voiceIndex = 0),
            CalibFixtures.event("m1", 0, 240, midi = 43, voiceIndex = 1),
            CalibFixtures.event("m2", 0, 480, midi = 65, voiceIndex = 0),
            CalibFixtures.event("m3", 0, 720, midi = 45, voiceIndex = 1),
            CalibFixtures.event("m4", 0, 960, midi = 67, voiceIndex = 0),
            CalibFixtures.event("m5", 0, 1440, midi = 69, voiceIndex = 0),
        )
        val timeline = CalibFixtures.timeline(events)
        val played = Performance()
        // 只弹旋律（0/2/4/5），低音一次都没弹。
        for (index in listOf(0, 2, 4, 5)) played.playEvent(timeline, index)

        val (calibrator, report) = session(timeline, played)
        val bass = report.per_note.filter { it.voice_index == 1 }
        assertEquals(2, bass.size)
        assertEquals(listOf(ErrorType.VOICE_MISSING, ErrorType.VOICE_MISSING), bass.map { it.error_type })
        assertContains(bass.first().suggested_fix ?: "", "第 2 声部")
        // 判定仍是 MISSED（它确实没被弹出来），只是分类更具体。
        assertTrue(bass.all { it.judgement == Judgement.MISSED })

        val digest = assertNotNull(calibrator.digest())
        assertEquals(2, digest.summary.error_counts[ErrorType.VOICE_MISSING.wire])
        assertTrue(digest.tips.any { it.contains("整段没弹") }, "建议里要说清是整声部缺失：${digest.tips}")
    }

    @Test
    fun undetermined_is_not_reported_as_an_error_type() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val played = Performance()
        for (index in 0 until 4) {
            played.playEvent(timeline, index, onsetConfidence = 0.40, pitchConfidence = 0.40)
        }
        val (calibrator, report) = session(timeline, played)
        assertEquals(4, report.summary.undetermined_notes)
        assertNull(report.summary.accuracy)
        // 证据不足仍是一种判定类别（契约 ErrorType 里就有），但不该被当成「要练的错误」。
        assertEquals(mapOf(ErrorType.UNDETERMINED.wire to 4), report.summary.error_counts)
        val digest = assertNotNull(calibrator.digest())
        assertTrue(
            digest.tips.any { it.contains("证据不足") },
            "低信噪场景要提示「证据不足」而不是「错误多」：${digest.tips}",
        )
    }

    // ── 人工纠正 ───────────────────────────────────────────────────────────

    @Test
    fun manual_correction_overrides_the_verdict_and_keeps_the_old_value() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val played = Performance()
        for (index in 0 until 8) {
            // 第 3 个音弹错半音
            played.playEvent(timeline, index, midi = if (index == 3) 64 else null)
        }
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        calibrator.playAll(timeline, played)

        // 演奏者知道自己是按对了的（检测器听错），人工改判为正确。
        calibrator.correct("n3", Judgement.CORRECT)
        val report = calibrator.finish()

        assertEquals(1.0, report.summary.accuracy)
        assertEquals(0, report.summary.wrong_notes)
        assertEquals(8, report.summary.accuracy_denominator)
        assertEquals(1, report.manual_corrections.size)
        val correction = report.manual_corrections.single()
        assertEquals("n3", correction.note_id)
        assertEquals(Judgement.WRONG.wire, correction.old_value)
        assertEquals(Judgement.CORRECT.wire, correction.new_value)
        val judged = report.per_note.single { it.linear_index == 3 }
        assertEquals(Judgement.CORRECT, judged.judgement)
        assertEquals(ConfidenceTier.CONFIRMED, judged.tier)
        assertNull(judged.error_type)

        val digest = assertNotNull(calibrator.digest())
        assertEquals(1, digest.corrected_notes)
        assertEquals(0, digest.measuresWithProblems)

        // 重复纠正同一音：以最后一次为准，不产生两条记录。
        val second = calibrator()
        second.begin(timeline, CalibOptions())
        second.playAll(timeline, Performance().also { p -> for (i in 0 until 8) p.playEvent(timeline, i) })
        second.correct("n3", Judgement.WRONG)
        second.correct("n3", Judgement.CORRECT)
        assertEquals(1, second.finish().manual_corrections.size)
    }

    @Test
    fun correcting_a_note_to_undetermined_removes_it_from_the_accuracy_denominator() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val played = Performance()
        for (index in 0 until 4) played.playEvent(timeline, index)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        calibrator.playAll(timeline, played)
        calibrator.correct("n1", Judgement.UNDETERMINED)
        val report = calibrator.finish()

        assertEquals(3, report.summary.accuracy_denominator)
        assertEquals(1, report.summary.undetermined_notes)
        assertEquals(ConfidenceTier.UNDETERMINED, report.per_note.single { it.linear_index == 1 }.tier)
        assertEquals(1.0, report.summary.accuracy)
    }

    // ── 逐音/逐小节报告 ────────────────────────────────────────────────────

    @Test
    fun measure_digests_match_the_summary_and_rank_the_worst_measure_first() {
        val timeline = CalibFixtures.scaleTimeline(8) // 两个小节，各 4 个音
        val played = Performance()
        for (index in 0 until 8) {
            // 第 5、6、7 个音（第 2 小节）弹错
            played.playEvent(timeline, index, midi = if (index >= 5) 50 + index else null)
        }
        val (calibrator, report) = session(timeline, played)
        val digest = assertNotNull(calibrator.digest())

        assertEquals(2, digest.measures.size)
        assertEquals(listOf(0, 1), digest.measures.map { it.measure_index })
        assertEquals(1, digest.weakest_measures.first().measure_index)
        assertEquals(3, digest.weakest_measures.first().problemNotes)

        // 口径一致：逐小节正确音数之和 == 总表；逐小节正确率与总表同分母定义。
        assertEquals(report.summary.correct_notes, digest.measures.sumOf { it.correct })
        assertEquals(report.summary.wrong_notes, digest.measures.sumOf { it.wrong })
        assertEquals(report.summary.missed_notes, digest.measures.sumOf { it.missed })
        assertEquals(report.summary.undetermined_notes, digest.measures.sumOf { it.undetermined })
        val counted = digest.measures.sumOf { it.total - it.undetermined }
        assertEquals(report.summary.accuracy_denominator, counted)
        for (measure in digest.measures) {
            assertEquals(measure.total, measure.correct + measure.wrong + measure.missed + measure.undetermined)
        }
    }

    @Test
    fun digest_is_only_available_after_finish() {
        val timeline = CalibFixtures.scaleTimeline(2)
        val played = Performance()
        played.playEvent(timeline, 0)
        val calibrator = calibrator()
        calibrator.begin(timeline, CalibOptions())
        calibrator.playAll(timeline, played)
        assertNull(calibrator.digest())
        calibrator.finish()
        assertNotNull(calibrator.digest())
    }

    @Test
    fun rendered_report_contains_the_sections_a_teacher_would_look_for() {
        val timeline = CalibFixtures.scaleTimeline(8)
        val played = Performance()
        for (index in 0 until 8) {
            // 第 2 小节三个音弹错：让「音高错了 N 个」这条建议成立。
            played.playEvent(timeline, index, midi = if (index >= 4) 50 + index else null)
        }
        val (calibrator, report) = session(timeline, played)
        val text = renderPracticeReport(report, assertNotNull(calibrator.digest()))
        // 打印一份真实渲染结果：JUnit XML 的 system-out 会留下它，供文档/证据引用。
        println("----- practice report sample -----")
        println(text)
        println("----- end sample -----")

        assertContains(text, "练习报告 ${report.report_id}")
        assertContains(text, "正确率")
        assertContains(text, "判定：正确")
        assertContains(text, "逐小节")
        assertContains(text, "第 1 小节")
        assertContains(text, "第 2 小节")
        assertContains(text, "逐音（仅错误）")
        assertContains(text, "建议")
        assertContains(text, "音高错了")
        // 报告里不能出现「未定义」这类内部词汇泄漏。
        assertTrue(!text.contains("null"), "报告不应出现 null：\n$text")
    }

    @Test
    fun extras_are_counted_but_never_become_per_note_judgements() {
        val timeline = CalibFixtures.scaleTimeline(4)
        val played = Performance()
        for (index in 0 until 4) played.playEvent(timeline, index)
        // 两个明显多出来的起音（间隔足够大，不会被密度门当成重复触发）
        played.extra(atSeconds = 2.4, midi = 72)
        played.extra(atSeconds = 2.9, midi = 74)

        val (calibrator, report) = session(timeline, played)
        assertEquals(4, report.per_note.size)
        assertEquals(2, report.summary.extra_notes)
        assertEquals(2, report.extra_notes.size)
        assertEquals(1.0, report.summary.accuracy)
        for (extra in report.extra_notes) {
            assertTrue(abs(extra.onset_seconds - 2.4) < 1e-6 || abs(extra.onset_seconds - 2.9) < 1e-6)
        }
        assertNotNull(calibrator.digest())
    }
}
