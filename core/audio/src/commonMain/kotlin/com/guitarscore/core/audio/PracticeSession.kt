package com.guitarscore.core.audio

import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.NoteId
import com.guitarscore.contract.NoteJudgement
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PracticeReport
import com.guitarscore.contract.PitchResult
import kotlin.concurrent.Volatile
import kotlin.math.abs

/**
 * T-0508：实时练习会话的参数（校准器接线，不属于判定语义）。
 *
 * [pitchWaitSeconds] 是**音高取窗的最长等待**，也是实时链路里光标/判定的额外延迟上限：
 * T-0503 的 `PitchTracker` 在起音后等 30 ms 再取 70 ms 窗，结果约在起音后 100 ms 到达。
 * 在这之前把起音扣住不投给校准器，才能把音高一起喂进去（契约外的 `feed(onsets, pitches)`
 * 要求同一次调用里带音高）；等不到音高（噪声/拨弦被吞）就按超时只投起音，由校准器据实
 * 判 UNDETERMINED。默认 0.12 s 与 [CalibratorConfig.pitchPairingSeconds] 对齐：
 * 正常路径在音高**到达的那一刻**立刻投递（约 0.10–0.11 s），超时路径才吃满 0.12 s。
 *
 * 为什么不在校准器里做这件事：校准器是一次性批处理接口，实时缓冲/配对是屏幕外的事；
 * 混进 [CalibratorImpl] 会让「一次 feed 一个起音」的契约语义变复杂。
 */
data class PracticeSessionConfig(
    val calibrator: CalibratorConfig = CalibratorConfig(),
    /** 起音后等音高结果的最长时间（秒）。0 表示不等音高（全部只能判 UNDETERMINED）。 */
    val pitchWaitSeconds: Double = 0.12,
    /** 最多积压多少个还没等到音高的起音；超出时最旧的按超时投递，保证内存有界。 */
    val maxPendingOnsets: Int = 32,
    /** 实时快照里保留多少个错音/漏音标记（给谱面高亮用；最多 256 已足够）。 */
    val maxProblemMarks: Int = 256,
) {
    init {
        require(pitchWaitSeconds >= 0.0) { "pitchWaitSeconds must be >= 0" }
        require(maxPendingOnsets >= 1) { "maxPendingOnsets must be >= 1" }
        require(maxProblemMarks >= 0) { "maxProblemMarks must be >= 0" }
    }
}

/** 实时快照里的一条问题音（只记录错误/漏音，供谱面累积标记）。 */
data class PracticeMark(
    val linearIndex: Int,
    val judgement: Judgement,
    val measureIndex: Int,
)

/**
 * T-0508：实时练习快照。音频线程每投递一个事件就整体替换这个不可变对象，
 * 界面按帧/轮询读取；不在音频回调里碰 Compose 状态。
 *
 * 所有计数是**当前已投递**的逐音判定（`CursorUpdate.judged` 累计）。注意
 * `finish()` 还会补时值偏差、整声部缺失与人工纠正，最终数字以 [PracticeResult.report]
 * / [PracticeDigest] 为准；[finished] 为 true 后本快照也用最终报告刷新。
 */
data class PracticeLiveSnapshot(
    val active: Boolean = false,
    /** 当前游标（下一个待弹/正在对准的线性序号）；还没有判定时为第一个发声音符。 */
    val cursorLinearIndex: Int? = null,
    val cursorMeasureIndex: Int? = null,
    /** 已收到的起音数（含还没等到音高的）。 */
    val onsets: Int = 0,
    /** 已收到的音高结果数（含没配上起音的）。 */
    val pitches: Int = 0,
    val judged: Int = 0,
    val correct: Int = 0,
    val wrong: Int = 0,
    val missed: Int = 0,
    val undetermined: Int = 0,
    /** 还在等音高的起音数。 */
    val pending: Int = 0,
    /** 最新一条逐音判定（可能是 MISSED / CORRECT 等）。 */
    val lastNote: PracticeMark? = null,
    /** 错音/漏音标记（最多 [PracticeSessionConfig.maxProblemMarks] 条），给谱面高亮。 */
    val problems: List<PracticeMark> = emptyList(),
    /** 对齐置信度（`CursorUpdate.confidence`）。 */
    val confidence: Double = 0.0,
    /** 是否降级为只判起音（轮指/快速分解段）。 */
    val degraded: Boolean = false,
    /** 当前音频时钟（最后一块的结束时刻，秒）；没有音频输入时为 0。 */
    val audioSeconds: Double = 0.0,
    val finished: Boolean = false,
)

/** T-0508：一次实时练习的收尾结果（契约报告 + 可读摘要 + 最终快照）。 */
data class PracticeResult(
    val report: PracticeReport,
    val digest: PracticeDigest,
    val snapshot: PracticeLiveSnapshot,
)

/**
 * T-0508：把「实时起音/音高流」接到 [CalibratorImpl] 的会话编排。
 *
 * ## 为什么需要它
 *
 * T-0504 的校准器是批处理接口：`feed(onsets, pitches)` 一次要拿到起音**和**它的音高。
 * 实时链路上音高比起音晚约 100 ms 才到（取窗等待 + 分析窗），直接投起音就永远没有
 * 音高，所有音都会判 UNDETERMINED。本类在中间做一个有界的小缓冲：
 *
 * 1. 起音先入 `pending`；
 * 2. 对应的音高按时间配对到达 → 立刻 `feed(onset, [pitch])`；
 * 3. 等满 [PracticeSessionConfig.pitchWaitSeconds] 仍没有音高 → 只投起音（判 UNDETERMINED）；
 * 4. [advanceTo] 由采集块时钟推进（每块结束调用一次），负责第 3 步的超时补投；
 * 5. [finish] 把剩余 pending 全部按超时投递，再让校准器收尾。
 *
 * 投递顺序严格按起音时间升序：校准器要求 `time_seconds` 单调不减，且游标不允许倒退。
 *
 * ## 线程
 *
 * `onOnset` / `onPitch` / `advanceTo` / `ignoreErrors` / `correct` / `finish` 必须在
 * **同一个采集线程**上串行调用（与 `AudioCaptureSession` 的回调线程一致）。
 * [snapshot] 可被界面线程随时读取：内部对象整体替换并标了 `@Volatile`。
 */
class PracticeSession(
    timeline: LinearTimeline,
    options: CalibOptions = CalibOptions(),
    private val config: PracticeSessionConfig = PracticeSessionConfig(),
) {
    private val calibrator = CalibratorImpl(config.calibrator)
    private val pending = ArrayDeque<OnsetEvent>()

    @Volatile
    private var live: PracticeLiveSnapshot = PracticeLiveSnapshot(
        active = true,
        cursorLinearIndex = timeline.events.firstOrNull()?.linear_index,
        cursorMeasureIndex = timeline.events.firstOrNull()?.score_measure_index,
    )

    private var finished = false
    private var result: PracticeResult? = null

    init {
        calibrator.begin(timeline, options)
        live = live.copy(cursorLinearIndex = calibrator.cursorIndex() ?: live.cursorLinearIndex)
    }

    /** 界面线程读的最新状态。 */
    fun snapshot(): PracticeLiveSnapshot = live

    /**
     * 收到一条起音节拍（采集线程）：先按它自身的时刻清掉已经超时的旧起音，
     * 再入队；积压超过上限时最旧的按超时投递，避免慢速演奏/没有音高时越积越多。
     */
    fun onOnset(onset: OnsetEvent): PracticeLiveSnapshot {
        if (finished) return live
        flushExpiredBefore(onset.time_seconds)
        pending.addLast(onset)
        live = live.copy(onsets = live.onsets + 1, pending = pending.size)
        while (pending.size > config.maxPendingOnsets) {
            feed(pending.removeFirst(), null)
        }
        return live
    }

    /**
     * 收到一个音高结果（采集线程）：配对最早一个还在等它的起音并立刻投递；
     * 配不上（对应起音已超时投递、或没有起音）的直接丢弃——不伪造第二个判定。
     */
    fun onPitch(pitch: PitchResult): PracticeLiveSnapshot {
        if (finished) return live
        live = live.copy(pitches = live.pitches + 1)
        var matchIndex = -1
        for (index in pending.indices) {
            val onset = pending[index]
            val delta = pitch.time_seconds - onset.time_seconds
            // 音高窗起点在起音后 settle（默认 30 ms），允许略早/略晚；窗口宽度与超时一致。
            if (abs(delta) <= config.pitchWaitSeconds + TIME_EPSILON) {
                matchIndex = index
                break
            }
        }
        if (matchIndex >= 0) {
            val onset = pending.removeAt(matchIndex)
            feed(onset, pitch)
        } else {
            // 配不上：起音已经超时投递（判了 UNDETERMINED），或这条音高没有对应起音。
            // 直接丢弃，不追加第二条判定。
            live = live.copy(pending = pending.size)
        }
        return live
    }

    /**
     * 采集时钟推进（每块结束）：把等待已经超过 [PracticeSessionConfig.pitchWaitSeconds]
     * 的起音按超时投递。返回最新快照。
     */
    fun advanceTo(audioTimeSeconds: Double): PracticeLiveSnapshot {
        if (finished) return live
        flushExpiredBefore(audioTimeSeconds)
        live = live.copy(audioSeconds = maxOf(live.audioSeconds, audioTimeSeconds), pending = pending.size)
        return live
    }

    /** 用户把某些错音标成误报（契约 `ignored_error_note_ids`）。必须在 [finish] 前调用。 */
    fun ignoreErrors(noteIds: Collection<NoteId>) {
        if (finished) return
        calibrator.ignoreErrors(noteIds)
    }

    /** 用户手工纠正某个音的判定（契约 `manual_corrections`）。必须在 [finish] 前调用。 */
    fun correct(noteId: NoteId, judgement: Judgement) {
        if (finished) return
        calibrator.correct(noteId, judgement)
    }

    /**
     * 结束本次练习：剩余 pending 全部按超时投递 → 校准器收尾 → 用最终报告刷新快照。
     * 幂等：重复调用返回同一结果（与校准器的 `finish` 语义一致）。
     */
    fun finish(): PracticeResult {
        result?.let { return it }
        while (pending.isNotEmpty()) {
            feed(pending.removeFirst(), null)
        }
        val report = calibrator.finish()
        val digest = calibrator.digest()
            ?: error("CalibratorImpl.finish() must produce a digest")
        finished = true
        val marks = report.per_note
            .filter { it.judgement == Judgement.WRONG || it.judgement == Judgement.MISSED }
            .map { PracticeMark(it.linear_index, it.judgement, it.measure_index) }
            .let { if (config.maxProblemMarks == 0) emptyList() else it.takeLast(config.maxProblemMarks) }
        val last = report.per_note.lastOrNull()
        val finalSnapshot = live.copy(
            pending = 0,
            judged = report.summary.judged_notes,
            correct = report.summary.correct_notes,
            wrong = report.summary.wrong_notes,
            missed = report.summary.missed_notes,
            undetermined = report.summary.undetermined_notes,
            lastNote = last?.let { PracticeMark(it.linear_index, it.judgement, it.measure_index) },
            problems = marks,
            cursorLinearIndex = last?.linear_index ?: live.cursorLinearIndex,
            cursorMeasureIndex = last?.measure_index ?: live.cursorMeasureIndex,
            finished = true,
        )
        live = finalSnapshot
        return PracticeResult(report, digest, finalSnapshot).also { result = it }
    }

    // ── 内部 ───────────────────────────────────────────────────────────────

    private fun flushExpiredBefore(audioTimeSeconds: Double) {
        while (pending.isNotEmpty() &&
            audioTimeSeconds - pending.first().time_seconds >= config.pitchWaitSeconds - TIME_EPSILON
        ) {
            feed(pending.removeFirst(), null)
        }
    }

    private fun feed(onset: OnsetEvent, pitch: PitchResult?) {
        val update = if (pitch == null) {
            calibrator.feed(listOf(onset))
        } else {
            calibrator.feed(listOf(onset), listOf(pitch))
        }
        var snap = live.copy(
            cursorLinearIndex = update.linear_index,
            cursorMeasureIndex = update.measure_index,
            confidence = update.confidence,
            degraded = update.degraded,
            pending = pending.size,
        )
        if (update.judged.isEmpty()) {
            live = snap
            return
        }
        // 一次 feed 可能补判多个超时漏音 + 当前音；逐条累计，顺序与 calibrator 给的一致。
        var judged = snap.judged
        var correct = snap.correct
        var wrong = snap.wrong
        var missed = snap.missed
        var undetermined = snap.undetermined
        var problems = snap.problems
        var last: PracticeMark? = snap.lastNote
        for (item in update.judged) {
            judged += 1
            when (item.judgement) {
                Judgement.CORRECT -> correct += 1
                Judgement.WRONG -> wrong += 1
                Judgement.MISSED -> missed += 1
                Judgement.UNDETERMINED -> undetermined += 1
                // 多音不挂在谱面音符上，由 PracticeReport.extra_notes 承载；这里不计数。
                Judgement.EXTRA -> Unit
            }
            val mark = PracticeMark(item.linear_index, item.judgement, item.measure_index)
            last = mark
            if ((item.judgement == Judgement.WRONG || item.judgement == Judgement.MISSED) &&
                config.maxProblemMarks > 0
            ) {
                problems = (problems + mark).takeLast(config.maxProblemMarks)
            }
        }
        snap = snap.copy(
            judged = judged,
            correct = correct,
            wrong = wrong,
            missed = missed,
            undetermined = undetermined,
            lastNote = last,
            problems = problems,
        )
        live = snap
    }

    private companion object {
        const val TIME_EPSILON = 1e-9
    }
}
