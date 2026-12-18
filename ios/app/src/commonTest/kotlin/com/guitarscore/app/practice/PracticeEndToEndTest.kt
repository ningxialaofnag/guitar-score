package com.guitarscore.app.practice

import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.ConfidenceTier
import com.guitarscore.contract.ErrorType
import com.guitarscore.contract.Event
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.PlaybackMapEntry
import com.guitarscore.contract.Strictness
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CalibratorClock
import com.guitarscore.core.audio.CapturedPcmBlock
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-0508 端到端验收（合成测试集）：**合成拨弦 PCM → 采集管线（降噪/分块）→ 起音 →
 * 音高取窗 → PracticeSession（缓冲/配对/超时）→ 校准器 → 报告**。
 *
 * 测试集是设计文档 §18.4 推荐的「合成测试集」：用合成音源按谱渲染一次正确演奏，
 * 再人为注入 **5 处错音、3 处漏音、2 处多音**（§21.4 的配比）。断言：
 * 错误检出率 ≥ 80%、正确音的误报率 ≤ 15%，并记录「起音 → 判定/光标」的延迟。
 *
 * 这不是真机录音：没有麦克风/声学延迟，只是算法链路在本机 jvm 上的可重复验收。
 * 真机声学延迟与真实尼龙弦录音标定属于 T-0007 / 后续实测（见 docs/handoff/calibration-integration.md）。
 */
class PracticeEndToEndTest {

    private val sampleRate = 44_100
    private val notes = 20
    private val leadSeconds = 0.15
    private val gapSeconds = 0.5
    private val secondsPerTick = 1.0 / 960.0 // 120 BPM @ 480 TPQ

    /** E 小调音阶片段（E3 起），20 个四分音符，4 个一小节。 */
    private val melody = intArrayOf(52, 54, 55, 57, 59, 60, 59, 57, 55, 54, 52, 54, 55, 57, 59, 60, 59, 57, 55, 54)

    /** 注入的 5 处错音（弹高 3 个半音）。 */
    private val wrongIndices = setOf(2, 6, 10, 14, 18)

    /** 注入的 3 处漏音（该处不弹）。 */
    private val missingIndices = setOf(4, 11, 16)

    /** 注入的 2 处多音：在第 7、13 个音之后 0.25 s 多弹一下（半拍内，应判多音）。 */
    private val extraAfter = setOf(7, 13)

    private fun timeline(): LinearTimeline {
        val events = (0 until notes).map { index ->
            Event(
                note_id = "n$index",
                measure_index = index / 4,
                voice_index = 0,
                staff_index = 0,
                onset_tick = index.toLong() * 480L,
                duration_tick = 480L,
                pitch_midi = melody[index],
                pitch_name = null,
                step = null,
                alter = null,
                octave = null,
                accidental_display = null,
                is_rest = false,
                is_grace = false,
                grace_steal_time = null,
                chord_id = null,
                tie = null,
                slur_ids = emptyList(),
                articulations = emptyList(),
                ornaments = emptyList(),
                techniques = null,
                dynamics = null,
                velocity = null,
                stem_direction = null,
                beam_group_id = null,
                string_id = null,
                fret = null,
                left_finger = null,
                right_finger = null,
                fingering_confidence = null,
                fingering_source = null,
                review_status = null,
            )
        }
        val linear = events.mapIndexed { index, event ->
            LinearEvent(
                linear_index = index,
                note_id = event.note_id,
                score_measure_index = event.measure_index,
                voice_index = event.voice_index,
                pass_number = 1,
                jump_reason = JumpReason.NORMAL,
                onset_tick = event.onset_tick,
                duration_tick = event.duration_tick,
                pitch_midi = event.pitch_midi,
                is_rest = event.is_rest,
                source_event = event,
            )
        }
        return LinearTimeline(
            version = CONTRACT_VERSION,
            score_revision = 7L,
            events = linear,
            playback_map = linear.map {
                PlaybackMapEntry(it.linear_index, it.score_measure_index, 1, JumpReason.NORMAL)
            },
            total_ticks = notes.toLong() * 480L,
        )
    }

    private fun midiToHz(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun addPluck(audio: FloatArray, startSeconds: Double, midi: Int, amplitude: Double = 0.55) {
        val start = (startSeconds * sampleRate).toInt()
        // 0.6 s 的拨弦：4 ms 起振 + 指数衰减（快衰减避免上一音拖住下一音的起音置信度）。
        val length = (0.6 * sampleRate).toInt()
        val frequency = midiToHz(midi)
        for (k in 0 until length) {
            val target = start + k
            if (target >= audio.size) break
            val t = k.toDouble() / sampleRate
            val attack = if (t < 0.004) t / 0.004 else 1.0
            val envelope = attack * exp(-10.0 * t)
            audio[target] += (amplitude * envelope * sin(2.0 * PI * frequency * t)).toFloat()
        }
    }

    private class BlockPlatform : PlatformAudioCapture {
        override val platformName: String = "fake-synth"
        override val estimatedLatencyMillis: Double? = null
        private var onBlock: ((CapturedPcmBlock) -> Unit)? = null
        var stopped = false

        override fun start(
            config: AudioCaptureConfig,
            onBlock: (CapturedPcmBlock) -> Unit,
            onError: (String) -> Unit,
        ): Boolean {
            this.onBlock = onBlock
            return true
        }

        override fun stop() {
            stopped = true
            onBlock = null
        }

        fun emit(samples: FloatArray, startSeconds: Double) {
            onBlock?.invoke(
                CapturedPcmBlock(
                    samples = samples,
                    sampleRateHz = 44_100,
                    channelCount = 1,
                    startTimeSeconds = startSeconds,
                ),
            )
        }
    }

    private data class Measurement(
        val report: com.guitarscore.contract.PracticeReport,
        val digest: com.guitarscore.core.audio.PracticeDigest,
        val wrongDetected: Int,
        val missedDetected: Int,
        val extraDetected: Int,
        val correctCount: Int,
        val falsePositives: Int,
        val maxLatencySeconds: Double,
        val meanLatencySeconds: Double,
        val latencySamples: Int,
        val finalCursor: Int?,
        val captureBlocks: Long,
        val maxSnapshotOnsets: Int,
    )

    private fun runOnce(strictness: Strictness): Measurement {
        val melodyTimeline = timeline()
        val duration = leadSeconds + notes * gapSeconds + 1.0
        val audio = FloatArray((duration * sampleRate).toInt())

        var plucks = 0
        for (index in 0 until notes) {
            if (index in missingIndices) continue
            val start = leadSeconds + index * gapSeconds
            val midi = if (index in wrongIndices) melody[index] + 3 else melody[index]
            addPluck(audio, start, midi)
            plucks++
            if (index in extraAfter) {
                // 半拍内多弹一下：与谱面下一音间隔 0.25 s < 0.55×0.5 s，应判多音。
                addPluck(audio, start + 0.25, melody[index] + 5, amplitude = 0.45)
            }
        }
        assertTrue(plucks == notes - missingIndices.size, "合成拨弦数应为 $notes - ${missingIndices.size}")

        val platform = BlockPlatform()
        val controller = PracticeController(
            platform = platform,
            timeline = melodyTimeline,
            secondsPerTickHint = secondsPerTick,
            initialStrictness = strictness,
            clock = CalibratorClock { 1_767_000_000_000L },
        )
        assertTrue(controller.start(), "练习会话应能开始")
        assertTrue(
            controller.snapshot().status != com.guitarscore.app.audio.CaptureStatus.ERROR,
            "采集不应进入 ERROR 状态：${controller.snapshot().message}",
        )

        val chunkSize = 512
        var previousJudged = 0
        var previousOnsets = 0
        var maxLatency = 0.0
        var latencySum = 0.0
        var latencyCount = 0
        var maxOnsets = 0
        var blockStart = 0
        var blockIndex = 0
        while (blockStart < audio.size) {
            val size = minOf(chunkSize, audio.size - blockStart)
            val block = audio.copyOfRange(blockStart, blockStart + size)
            val startSeconds = blockStart.toDouble() / sampleRate
            platform.emit(block, startSeconds)
            val blockEnd = (blockStart + size).toDouble() / sampleRate
            blockStart += size
            blockIndex++
            val live = controller.snapshot().live
            maxOnsets = maxOf(maxOnsets, live.onsets)
            if (live.judged > previousJudged) {
                // 新判定出现：若这次新判定的是被演奏的谱面音，记录「起音 → 判定」的延迟。
                val last = live.lastNote
                if (last != null && (last.judgement == Judgement.CORRECT || last.judgement == Judgement.WRONG)) {
                    val scheduled = leadSeconds + last.linearIndex * gapSeconds
                    val latency = blockEnd - scheduled
                    if (latency >= 0.0) {
                        maxLatency = maxOf(maxLatency, latency)
                        latencySum += latency
                        latencyCount++
                    }
                }
                previousJudged = live.judged
            }
            previousOnsets = live.onsets
            // 静音尾巴还不到 1 s；音频结束后再推进也靠下面的 finish 收尾。
        }
        assertTrue(previousOnsets > 0, "起音检测没有产出任何起音")
        val result = controller.finish() ?: error("finish 应返回结果")
        assertTrue(platform.stopped, "finish 应停掉采集")
        val report = result.report
        val digest = result.digest

        val wrongDetected = wrongIndices.count { index ->
            val judged = report.per_note.firstOrNull { it.linear_index == index }
            judged?.judgement == Judgement.WRONG && judged.error_type == ErrorType.WRONG_PITCH
        }
        val missedDetected = missingIndices.count { index ->
            report.per_note.firstOrNull { it.linear_index == index }?.judgement == Judgement.MISSED
        }
        val extraDetected = report.extra_notes.count { it.tier != ConfidenceTier.UNDETERMINED }
        val correctIndices = (0 until notes).filter { it !in wrongIndices && it !in missingIndices }
        val falsePositives = correctIndices.count { index ->
            val judged = report.per_note.firstOrNull { it.linear_index == index }
            judged?.judgement == Judgement.WRONG || judged?.judgement == Judgement.MISSED
        }
        return Measurement(
            report = report,
            digest = digest,
            wrongDetected = wrongDetected,
            missedDetected = missedDetected,
            extraDetected = extraDetected,
            correctCount = correctIndices.size,
            falsePositives = falsePositives,
            maxLatencySeconds = maxLatency,
            meanLatencySeconds = if (latencyCount == 0) 0.0 else latencySum / latencyCount,
            latencySamples = latencyCount,
            finalCursor = result.snapshot.cursorLinearIndex,
            captureBlocks = blockIndex.toLong(),
            maxSnapshotOnsets = maxOnsets,
        )
    }

    @Test
    fun standard_acceptance_detects_80_percent_of_injected_errors_with_few_false_alarms() {
        val m = runOnce(Strictness.STANDARD)
        val detected = m.wrongDetected + m.missedDetected + m.extraDetected
        val totalErrors = 5 + 3 + 2
        val detectionRate = detected.toDouble() / totalErrors
        val falseAlarmRate = m.falsePositives.toDouble() / m.correctCount
        println(
            "T-0508 E2E STANDARD: total=${m.report.summary.total_notes} judged=${m.report.summary.judged_notes} " +
                "correct=${m.report.summary.correct_notes} wrong=${m.report.summary.wrong_notes} " +
                "missed=${m.report.summary.missed_notes} extra=${m.report.summary.extra_notes} " +
                "undetermined=${m.report.summary.undetermined_notes} accuracy=${m.report.summary.accuracy} " +
                "detected=$detected/$totalErrors wrongDetected=${m.wrongDetected} missedDetected=${m.missedDetected} " +
                "extraDetected=${m.extraDetected} falsePositives=${m.falsePositives}/${m.correctCount} " +
                "maxLatency=${"%.4f".format(m.maxLatencySeconds)}s meanLatency=${"%.4f".format(m.meanLatencySeconds)}s " +
                "latencySamples=${m.latencySamples} blocks=${m.captureBlocks}",
        )
        assertEquals(notes, m.report.summary.total_notes)
        assertEquals(notes, m.report.summary.judged_notes, "所有谱面音都应有判定：${m.report.per_note.map { it.linear_index to it.judgement }}")
        assertTrue(detectionRate >= 0.80, "错误检出率 ${detectionRate * 100}% 低于 80%")
        assertTrue(falseAlarmRate <= 0.15, "误报率 ${falseAlarmRate * 100}% 高于 15%")
        assertEquals(5, m.wrongDetected, "5 处错音应全部判为 WRONG_PITCH")
        assertEquals(3, m.missedDetected, "3 处漏音应全部判为 MISSED")
        assertEquals(2, m.extraDetected, "2 处多音应全部计入 extra_notes")
        assertEquals(0, m.falsePositives, "正确演奏的音不应被误报")
        assertTrue(m.maxLatencySeconds < 0.15, "起音到判定的最大延迟 ${m.maxLatencySeconds}s 超过 150 ms")
        assertTrue(m.maxLatencySeconds < 0.25, "起音到判定的最大延迟 ${m.maxLatencySeconds}s 超过 250 ms")
        assertEquals(notes - 1, m.finalCursor, "曲末光标应停在最后一个音")
        assertTrue(m.digest.measures.size >= 5, "逐小节摘要应覆盖 5 个小节，实际 ${m.digest.measures.size}")
        assertTrue(m.maxSnapshotOnsets >= notes - missingIndices.size, "实时快照应看到所有起音")
    }

    @Test
    fun strict_mode_still_produces_a_report_and_moves_the_cursor() {
        val m = runOnce(Strictness.STRICT)
        println(
            "T-0508 E2E STRICT: accuracy=${m.report.summary.accuracy} judged=${m.report.summary.judged_notes} " +
                "falsePositives=${m.falsePositives}/${m.correctCount} maxLatency=${"%.4f".format(m.maxLatencySeconds)}s",
        )
        assertEquals(notes, m.report.summary.total_notes)
        assertTrue(m.report.summary.judged_notes >= notes - missingIndices.size, "严格档不应吞掉已演奏的音")
        assertTrue(m.report.summary.accuracy != null)
        assertTrue(m.maxLatencySeconds < 0.15)
    }

    @Test
    fun ignore_last_problem_feeds_ignored_error_note_ids_for_ignore_rate() {
        val platform = BlockPlatform()
        val controller = PracticeController(
            platform = platform,
            timeline = timeline(),
            secondsPerTickHint = secondsPerTick,
            clock = CalibratorClock { 1_767_000_000_000L },
        )
        assertTrue(controller.start())
        // 谱面第 1 音是 E3（52），故意弹成 A3（57）→ 应判 WRONG_PITCH（其他音不弹）。
        val audio = FloatArray((0.6 * sampleRate).toInt())
        addPluck(audio, leadSeconds, 57)
        var offset = 0
        while (offset < audio.size && controller.snapshot().live.problems.isEmpty()) {
            val size = minOf(512, audio.size - offset)
            platform.emit(audio.copyOfRange(offset, offset + size), offset.toDouble() / sampleRate)
            offset += size
        }
        val live = controller.snapshot().live
        assertTrue(live.problems.isNotEmpty(), "应至少判出一个错音/漏音")
        assertTrue(controller.ignoreLastProblem(), "有错音时 ignoreLastProblem 应返回 true")
        val result = controller.finish() ?: error("finish 应返回结果")
        assertEquals(1, result.digest.ignored_errors)
        assertEquals(1, result.report.ignored_error_note_ids.size)
        assertTrue(!controller.ignoreLastProblem(), "收尾后不能再改判定")
    }

    @Test
    fun practiceFromSecondPageStartsAtItsFirstNoteAndRebasesContractIndices() {
        val full = timeline()
        val pages = IntArray(full.events.size) { if (it < 10) 0 else 1 }
        val scope = practiceTimelineFromPage(full, pages, 1)
        assertEquals(10, scope.sourceStartIndex, "应定位到第 2 页首音的原谱线性序号")
        assertEquals(1, scope.startPageIndex)
        assertEquals(10, scope.timeline.events.size, "只留下第 2 页起的演奏顺序")
        assertEquals((0 until 10).toList(), scope.timeline.events.map { it.linear_index },
            "切片必须从 0 连续重排，校准器才能开始")
        assertEquals((0 until 10).map { it * 480L }, scope.timeline.events.map { it.onset_tick },
            "第一音归零，其余相对它的 tick 不变")
        assertEquals(full.events[10].note_id, scope.timeline.events.first().note_id)
        assertEquals(10, scope.soundingNoteCount)
        assertEquals(10, scope.timeline.playback_map.size)
        assertTrue(scope.timeline.events.last().onset_tick + scope.timeline.events.last().duration_tick <= scope.timeline.total_ticks)
        assertTrue(scope.timeline.events.first().score_measure_index == full.events[10].score_measure_index)
        assertEquals((0 until 10).toList(), scope.timeline.playback_map.map { it.linear_index })
        assertEquals(full.total_ticks - full.events[10].onset_tick, scope.timeline.total_ticks)
        assertEquals(20, full.events.size, "截取不改原谱时间轴")
        assertEquals(0L, full.events.first().onset_tick)
    }

    @Test
    fun practiceScopeSkipsInitialRestAndFallsBackWhenPageHasNoNotes() {
        val full = timeline()
        val withRest = full.copy(events = full.events.mapIndexed { index, event ->
            if (index == 10) event.copy(is_rest = true, pitch_midi = null) else event
        })
        val pages = IntArray(full.events.size) { if (it < 10) 0 else 1 }
        val scoped = practiceTimelineFromPage(withRest, pages, 1)
        assertEquals(11, scoped.sourceStartIndex, "第 2 页的开头若是休止，应从下一个发声音符起")
        assertEquals(9, scoped.soundingNoteCount)
        assertEquals(withRest.events[11].note_id, scoped.timeline.events.first().note_id)
        assertEquals(0L, scoped.timeline.events.first().onset_tick)

        val noneOnPage = practiceTimelineFromPage(full, pages, 7)
        assertEquals(0, noneOnPage.sourceStartIndex, "本页没有可练的音时退回整首，不造半截空白时间轴")
        assertEquals(0, noneOnPage.startPageIndex)
        assertEquals(20, noneOnPage.timeline.events.size)

        val firstPage = practiceTimelineFromPage(full, pages, 0)
        assertTrue(firstPage.timeline === full, "第 1 页本来就从头开始，直接复用原时间轴")
        val badCursorPages = practiceTimelineFromPage(full, IntArray(3), 1)
        assertEquals(20, badCursorPages.timeline.events.size, "cursorPages 与事件数不符时不猜")
    }

    @Test
    fun practiceControllerReportsRangeAndKeepsDocumentLinearOffset() {
        val full = timeline()
        val pages = IntArray(full.events.size) { if (it < 10) 0 else 1 }
        val scope = practiceTimelineFromPage(full, pages, 1)
        val controller = PracticeController(
            platform = BlockPlatform(),
            timeline = scope.timeline,
            docLinearIndexOffset = scope.sourceStartIndex,
            startPageNumber = scope.startPageIndex + 1,
            secondsPerTickHint = 1.0 / 960.0,
        )
        val before = controller.snapshot()
        assertEquals(2, before.startPageNumber, "进入时在第 2 页，侧栏就写第 2 页")
        assertEquals(10, before.noteCount)
        assertEquals(10, controller.docLinearIndexOffset, "光标回译到原谱时加回这个偏移")
        assertTrue(controller.start())
        val live = controller.snapshot().live
        assertEquals(0, live.cursorLinearIndex, "会话内部从切片第 0 音开始")
        assertEquals(full.events[10].note_id, scope.timeline.events[live.cursorLinearIndex!!].note_id)
        assertTrue(controller.finish() != null)
    }
}


/** T-0508：采集失败/空会话的界面状态，以及「重试」不丢状态。 */
class PracticeControllerFailureTest {
    private class FailingPlatform(private val startResult: Boolean = false) : PlatformAudioCapture {
        override val platformName: String = "fake-fail"
        override val estimatedLatencyMillis: Double? = null
        var startCalls = 0
        override fun start(
            config: AudioCaptureConfig,
            onBlock: (com.guitarscore.core.audio.CapturedPcmBlock) -> Unit,
            onError: (String) -> Unit,
        ): Boolean {
            startCalls++
            return startResult
        }
        override fun stop() = Unit
    }

    private fun oneNoteTimeline(): LinearTimeline {
        val event = Event(
            note_id = "n0",
            measure_index = 0,
            voice_index = 0,
            staff_index = 0,
            onset_tick = 0L,
            duration_tick = 480L,
            pitch_midi = 52,
            pitch_name = null,
            step = null,
            alter = null,
            octave = null,
            accidental_display = null,
            is_rest = false,
            is_grace = false,
            grace_steal_time = null,
            chord_id = null,
            tie = null,
            slur_ids = emptyList(),
            articulations = emptyList(),
            ornaments = emptyList(),
            techniques = null,
            dynamics = null,
            velocity = null,
            stem_direction = null,
            beam_group_id = null,
            string_id = null,
            fret = null,
            left_finger = null,
            right_finger = null,
            fingering_confidence = null,
            fingering_source = null,
            review_status = null,
        )
        val linear = LinearEvent(
            linear_index = 0,
            note_id = event.note_id,
            score_measure_index = 0,
            voice_index = 0,
            pass_number = 1,
            jump_reason = JumpReason.NORMAL,
            onset_tick = 0L,
            duration_tick = 480L,
            pitch_midi = 52,
            is_rest = false,
            source_event = event,
        )
        return LinearTimeline(
            version = CONTRACT_VERSION,
            score_revision = 1L,
            events = listOf(linear),
            playback_map = listOf(PlaybackMapEntry(0, 0, 1, JumpReason.NORMAL)),
            total_ticks = 480L,
        )
    }

    @Test
    fun platform_start_failure_surfaces_as_error_without_throwing() {
        val platform = FailingPlatform()
        val controller = PracticeController(platform, oneNoteTimeline(), secondsPerTickHint = 1.0 / 960.0)
        assertTrue(controller.start())
        val snap = controller.snapshot()
        assertEquals(com.guitarscore.app.audio.CaptureStatus.ERROR, snap.status)
        assertTrue(snap.message?.isNotEmpty() == true, "失败必须带可见原因")
        assertTrue(snap.canStart, "出错后应允许重试")
        val result = controller.finish()
        assertTrue(result != null, "即使采集失败，收尾也应给出空报告而不是崩溃")
        assertEquals(0, result.report.summary.judged_notes)
        assertEquals(1, result.report.summary.total_notes)
        assertEquals(null, result.report.summary.accuracy)
    }

    @Test
    fun finish_before_start_is_null_and_empty_timeline_cannot_start() {
        val fresh = PracticeController(FailingPlatform(), oneNoteTimeline(), secondsPerTickHint = 1.0 / 960.0)
        assertEquals(null, fresh.finish())
        val empty = LinearTimeline(
            version = CONTRACT_VERSION,
            score_revision = 1L,
            events = emptyList(),
            playback_map = emptyList(),
            total_ticks = 0L,
        )
        val controller = PracticeController(FailingPlatform(), empty, secondsPerTickHint = 1.0 / 960.0)
        assertEquals(false, controller.start())
        assertTrue(!controller.canPractice)
        assertEquals(null, controller.finish())
    }

    @Test
    fun strictness_is_frozen_while_a_run_is_active() {
        val platform = FailingPlatform(startResult = true)
        val controller = PracticeController(platform, oneNoteTimeline(), secondsPerTickHint = 1.0 / 960.0)
        assertEquals(Strictness.STANDARD, controller.snapshot().strictness)
        assertEquals(null, controller.snapshot().reportStrictness)
        assertTrue(controller.setStrictness(Strictness.STRICT))
        assertEquals(Strictness.STRICT, controller.snapshot().strictness)
        assertTrue(controller.start())
        // 采集请求已发出（STARTING → 等待首块/权限）：不允许中途换容差。
        assertEquals(com.guitarscore.app.audio.CaptureStatus.STARTING, controller.snapshot().status)
        assertEquals(false, controller.setStrictness(Strictness.LENIENT))
        assertEquals(Strictness.STRICT, controller.snapshot().strictness)
        assertTrue(controller.finish() != null)
        assertEquals(Strictness.STRICT, controller.snapshot().reportStrictness, "报告要记住生成时的严格度")
        assertTrue(controller.setStrictness(Strictness.LENIENT), "上一遍结束后可以改下一遍的档位")
        assertEquals(Strictness.LENIENT, controller.snapshot().strictness)
        assertEquals(Strictness.STRICT, controller.snapshot().reportStrictness, "改档不能改写上一遍的报告口径")
    }

}
