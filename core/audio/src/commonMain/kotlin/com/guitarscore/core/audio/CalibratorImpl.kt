package com.guitarscore.core.audio

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.ManualCorrection
import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.Calibrator
import com.guitarscore.contract.ConfidenceTier
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.CursorUpdate
import com.guitarscore.contract.Degradation
import com.guitarscore.contract.DegradationMode
import com.guitarscore.contract.ErrorType
import com.guitarscore.contract.ExtraNote
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.NoteDeviation
import com.guitarscore.contract.NoteId
import com.guitarscore.contract.NoteJudgement
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.PracticeReport
import com.guitarscore.contract.PracticeSummary
import com.guitarscore.contract.Strictness
import com.guitarscore.contract.throwIfCancelled
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt

/**
 * T-0504：契约 [Calibrator] 的端上实现 —— 节拍网格 + 窗口增量对齐。
 *
 * ## 为什么是「本地锚点 + 在线速度」，而不是「每音重扫全曲」
 *
 * 契约的硬指标是 **每音 ≤8 ms 且与曲长无关**（N-13）。若每个起音都把整条时间轴
 * 从头扫一遍，3000 音的曲子必然比 100 音慢 30 倍。这里把时间轴预先压成
 * 「攻击组」（同 tick 的音属于同一次拨弦），每个起音只在
 * `[游标, 游标 + lookahead)` 这样一个**常数大小**的窗口里找最优匹配，
 * 代价 O(1)/音。时间模型以**上一次匹配**为锚点做局部线性外推，
 * 所以速度估计的误差不会随曲长累积——锚点在每个音上都会重置。
 *
 * ## 两阶段对齐
 *
 * 1. **粗：节拍网格。** 契约不给 tempo（`LinearTimeline` 只有 tick），于是
 *    「tick → 秒」的比例由演奏本身估计：有 [CalibratorConfig.secondsPerTickHint] 就用
 *    谱面速度起步，没有就从第二个匹配的起音间隔反推（先用「40–208 BPM」的合理区间筛候选）。
 *    之后每个匹配都用间隔比做指数滑动更新，跟住演奏者的速度起伏。
 * 2. **细：双特征窗口匹配。** 候选代价 = 时间代价（按节奏容差归一）+ 音高差代价 +
 *    跳过代价 × 被跳过的音符数。**跳过代价高于错音代价**，所以一个错音会被判成
 *    「错音」而不是拆成「漏音 + 多音」。
 *
 * ## 禁止跨小节跳跃
 *
 * 候选窗口除受 `lookahead_events` 限制，还硬性限制在「当前小节与下一小节」之内；
 * 演奏者跳到更后面时，不是把游标瞬移过去，而是靠 [flushOverdue] **一个音一个音**地
 * 把已超时的音判成漏音再推进。这样 `linear_index` 始终单调、始终连续，
 * 报告里看到的是「漏了第 3、4 小节」，而不是「第 3 小节的音被认成了第 5 小节」。
 *
 * ## 音高从哪来
 *
 * 契约 [Calibrator.feed] 只收 [OnsetEvent]（没有音高字段，这是冻结的）。所以本类
 * 另开一个 `feed(onsets, pitches)`：把 [PitchResult]（T-0503 `PitchTracker` 的产物）
 * 按时间配对到起音上。只走契约那条路时音高维度缺失，逐音判定只能是
 * UNDETERMINED 并排在正确率之外——**不拿节奏正确冒充音高正确**。
 *
 * 线程：非线程安全；同一会话的 `begin/feed/finish` 必须串行（契约允许实现自己串行化，
 * 本实现交给调用方，因为采集线程投递、UI 线程读游标本来就要过一次队列）。
 */
class CalibratorImpl(
    private val config: CalibratorConfig = CalibratorConfig(),
) : Calibrator {

    /** 一次拨弦：同一 tick 的所有发声事件。 */
    private class AttackGroup(
        val tick: Long,
        val measureIndex: Int,
        val firstLinearIndex: Int,
        /** 组内发声事件的下标（不含休止符/装饰音）。 */
        val noteIndices: IntArray,
    )

    // ── 会话状态 ───────────────────────────────────────────────────────────
    private var timeline: LinearTimeline? = null
    private var options: CalibOptions? = null
    private var began = false
    private var finished = false
    private var cachedReport: PracticeReport? = null
    private var cachedDigest: PracticeDigest? = null

    // ── 时间轴预计算（begin 时一次，之后只读） ─────────────────────────────
    private var measureOf: IntArray = IntArray(0)
    private var voiceOf: IntArray = IntArray(0)
    private var pitchOf: IntArray = IntArray(0)
    private var durationOf: LongArray = LongArray(0)
    private var noteIds: List<NoteId> = emptyList()
    /** 每个音判定时的局部「秒/tick」；finish 算时值偏差要用**当时**的速度，不能用全曲末尾的。 */
    private var scaleAtNote: DoubleArray = DoubleArray(0)
    private var groups: List<AttackGroup> = emptyList()
    /** `prefixNotes[g]` = 第 g 组之前共有多少个发声音符（用于 O(1) 算跳过代价）。 */
    private var prefixNotes: IntArray = IntArray(1)

    // ── 对齐状态 ───────────────────────────────────────────────────────────
    private var nextGroup = 0
    private var secondsPerTick = 0.0
    private var scaleKnown = false
    private var anchorTimeSeconds = 0.0
    private var anchorTick = 0L
    private var hasAnchor = false
    private var lastOnsetSeconds = Double.NEGATIVE_INFINITY
    private var lastBatchSeconds = 0.0
    private var alignConfidence = DEFAULT_ALIGN_CONFIDENCE

    // ── 结果累积 ───────────────────────────────────────────────────────────
    private val judgements = ArrayList<NoteJudgement>()
    private val extras = ArrayList<ExtraNote>()
    private val ignoredNoteIds = LinkedHashSet<NoteId>()

    /** 用户手工纠正的判定：note_id → (新判定, 纠正时刻)。finish 时落到 `manual_corrections`。 */
    private val corrections = LinkedHashMap<NoteId, Correction>()
    private class Correction(val judgement: Judgement, val atUtc: String)
    private val manualCorrections = ArrayList<ManualCorrection>()
    private var appliedCorrections = 0

    /** 本次会话的判定门限（契约容差 × 档位）。begin 时算一次。 */
    private var profile: ToleranceProfile = ToleranceProfile(
        strictness = Strictness.STANDARD,
        rhythmMs = 120.0,
        pitchCents = 50.0,
        durationRatio = 0.30,
    )

    // ── 对齐质量采样（报告要能说明判定本身有多可信） ────────────────────────
    private var alignConfidenceSum = 0.0
    private var alignConfidenceCount = 0
    private var alignConfidenceMin = 1.0

    private var consecutiveFastExtras = 0
    private var degradationMode = DegradationMode.NONE
    private var degradationReason: String? = null

    private var startedMillis = 0L
    private var endedMillis = 0L
    private var sessionId = ""

    // ── 契约：begin ────────────────────────────────────────────────────────

    override fun begin(timeline: LinearTimeline, opts: CalibOptions) {
        if (began && !finished) {
            throw ContractPreconditionException(
                "calibrator.begin",
                "previous session is still active; call finish() before begin()",
            )
        }
        if (timeline.events.isEmpty()) {
            throw ContractPreconditionException("calibrator.begin", "timeline has no events")
        }
        timeline.events.forEachIndexed { index, event ->
            if (event.linear_index != index) {
                throw ContractPreconditionException(
                    "calibrator.begin",
                    "events[$index].linear_index=${event.linear_index}, expected $index",
                )
            }
            if (index > 0 && event.onset_tick < timeline.events[index - 1].onset_tick) {
                throw ContractPreconditionException(
                    "calibrator.begin",
                    "onset_tick is not non-decreasing at index $index",
                )
            }
        }

        this.timeline = timeline
        this.options = opts
        began = true
        finished = false
        cachedReport = null
        cachedDigest = null

        precompute(timeline)
        profile = opts.toleranceProfile()

        nextGroup = 0
        anchorTimeSeconds = 0.0
        anchorTick = 0L
        hasAnchor = false
        lastOnsetSeconds = Double.NEGATIVE_INFINITY
        lastBatchSeconds = 0.0
        alignConfidence = DEFAULT_ALIGN_CONFIDENCE
        judgements.clear()
        extras.clear()
        ignoredNoteIds.clear()
        corrections.clear()
        manualCorrections.clear()
        appliedCorrections = 0
        alignConfidenceSum = 0.0
        alignConfidenceCount = 0
        alignConfidenceMin = 1.0
        consecutiveFastExtras = 0
        degradationMode = DegradationMode.NONE
        degradationReason = null

        val hint = config.secondsPerTickHint
        if (hint != null) {
            secondsPerTick = hint
            scaleKnown = true
        } else {
            // 冷启动：先用合理区间的几何中点，第二个匹配就换成实测值。
            secondsPerTick = sqrt(config.fastestSecondsPerTick() * config.slowestSecondsPerTick())
            scaleKnown = false
        }

        startedMillis = config.clock.nowEpochMillis()
        endedMillis = startedMillis
        sessionId = "${config.sessionIdPrefix}-${timeline.score_revision}-" +
            "${timeline.events.size}-${timeline.total_ticks}"
    }

    // ── 契约：feed ─────────────────────────────────────────────────────────

    override fun feed(e: List<OnsetEvent>): CursorUpdate = feed(e, emptyList())

    /**
     * 带音高的投递：起音与音高观测按时间配对后做双特征对齐。
     *
     * 音高缺席时（`pitches` 为空、或某音配不上）该音只能判 UNDETERMINED；
     * 这是刻意的——节奏对不能证明音高对，虚报会污染正确率（F-10）。
     */
    fun feed(e: List<OnsetEvent>, pitches: List<PitchResult>): CursorUpdate {
        val opts = requireSession("calibrator.feed")
        if (finished) {
            throw ContractPreconditionException("calibrator.feed", "session already finished")
        }
        opts.cancellation.throwIfCancelled("calibrator.feed")

        // 前置：起音按时间升序（契约要求；实现不替调用方排序，否则掩盖采集层 bug）。
        var previous = lastOnsetSeconds
        for (onset in e) {
            if (onset.time_seconds < previous - TIME_EPSILON) {
                throw ContractPreconditionException(
                    "calibrator.feed",
                    "onsets must be sorted by time_seconds: ${onset.time_seconds} after $previous",
                )
            }
            previous = onset.time_seconds
        }
        if (e.isEmpty()) return cursorUpdate(emptyList(), lastBatchSeconds)

        val fresh = ArrayList<NoteJudgement>(e.size * 2)
        val usedPitch = BooleanArray(pitches.size)
        for ((index, onset) in e.withIndex()) {
            if (index % 32 == 0) opts.cancellation.throwIfCancelled("calibrator.feed")
            val observed = takePitch(pitches, usedPitch, onset.time_seconds)
            flushOverdue(onset.time_seconds, fresh)
            processOnset(onset, observed, fresh)
            if (onset.time_seconds > lastOnsetSeconds) lastOnsetSeconds = onset.time_seconds
            lastBatchSeconds = lastOnsetSeconds
        }
        return cursorUpdate(fresh, lastBatchSeconds)
    }

    // ── 契约：finish ───────────────────────────────────────────────────────

    override fun finish(): PracticeReport {
        val opts = requireSession("calibrator.finish")
        opts.cancellation.throwIfCancelled("calibrator.finish")
        cachedReport?.let { return it }

        endedMillis = config.clock.nowEpochMillis()
        // 分级顺序是有讲究的：先补时值（要用相邻音），再判「整声部缺失」（要看一小节的全貌），
        // 最后叠人工纠正（人的判断优先级最高，且要覆盖前两步的结论）。
        val graded = classifyMissingVoices(applyDurationDeviations(judgements))
        val perNote = applyCorrections(graded)
        val summary = summarise(perNote)
        val digest = buildDigest(perNote, summary)

        val report = PracticeReport(
            version = CONTRACT_VERSION,
            report_id = "report-$sessionId",
            session_id = sessionId,
            timeline_revision = timeline?.score_revision ?: 0L,
            started_at_utc = isoUtcOf(startedMillis),
            ended_at_utc = isoUtcOf(endedMillis),
            duration_seconds = (endedMillis - startedMillis).coerceAtLeast(0L) / 1000.0,
            audio_ref = config.audioRef,
            summary = summary,
            per_note = perNote,
            extra_notes = extras.toList(),
            ignored_error_note_ids = ignoredNoteIds.toList(),
            manual_corrections = manualCorrections.toList(),
            thresholds = opts.thresholds,
            degradation = Degradation(mode = degradationMode, reason = degradationReason),
        )
        cachedReport = report
        cachedDigest = digest
        finished = true
        return report
    }

    /**
     * 报告的可读层（逐小节汇总 + 建议）。
     *
     * 只在 [finish] 之后有值：逐小节正确率、时值偏差、人工纠正都要等收尾才算得出来，
     * 提前给一个「半成品摘要」反而会被界面当成最终数字显示。
     */
    fun digest(): PracticeDigest? = cachedDigest

    // ── 供外壳使用的扩展（不在契约里，但报告/界面要用） ────────────────────

    /**
     * 用户把某些「错音」标成误报。契约要求它们从正确率里排除、但保留可追溯；
     * 报告里落在 `ignored_error_note_ids`。必须在 [finish] 之前调用。
     */
    fun ignoreErrors(noteIds: Collection<NoteId>) {
        requireSession("calibrator.ignoreErrors")
        if (finished) {
            throw ContractPreconditionException("calibrator.ignoreErrors", "session already finished")
        }
        ignoredNoteIds.addAll(noteIds)
    }

    /**
     * 用户手工纠正某一音的判定（契约 `manual_corrections`）。
     *
     * 语义：人的判断优先于算法。被纠正的音在报告里按新判定计入正确率、`tier` 记
     * CONFIRMED（人手确认过就是确定的），旧值保留在 `manual_corrections` 里可追溯。
     * 纠正成 UNDETERMINED 时该音退出正确率分母（与低置信度同口径）。
     *
     * 必须在 [finish] 之前调用；重复纠正同一音以最后一次为准。
     */
    fun correct(noteId: NoteId, judgement: Judgement) {
        requireSession("calibrator.correct")
        if (finished) {
            throw ContractPreconditionException("calibrator.correct", "session already finished")
        }
        corrections[noteId] = Correction(judgement, isoUtcOf(config.clock.nowEpochMillis()))
    }

    /** 当前游标所在攻击组的首线性序号；未开始或空谱为 null。 */
    fun cursorIndex(): Int? =
        if (!began || groups.isEmpty()) null else groups[nextGroup.coerceAtMost(groups.size - 1)].firstLinearIndex

    /** 已断定的「秒/tick」；冷启动还没学到时为 null。 */
    fun secondsPerTick(): Double? = if (scaleKnown) secondsPerTick else null

    // ── 对齐核心 ───────────────────────────────────────────────────────────

    private fun processOnset(onset: OnsetEvent, observed: PitchResult?, out: MutableList<NoteJudgement>) {
        if (nextGroup >= groups.size) {
            recordExtra(onset, observed, fast = false)
            return
        }
        val base = groups[nextGroup]

        // 密度保护：第二个起音比谱面下一个音的间隔短太多 → 轮指/快速分解/重复触发，
        // 不是新的谱面音。少了这一条，一个装饰音会把后面所有音整体错位一格。
        if (hasAnchor && scaleKnown) {
            val expectedGap = (base.tick - anchorTick) * secondsPerTick
            if (expectedGap > 0.0 && onset.time_seconds - anchorTimeSeconds < expectedGap * DUPLICATE_GAP_RATIO) {
                recordExtra(onset, observed, fast = true)
                return
            }
        }

        var bestGroup = -1
        var bestCost = Double.MAX_VALUE
        val limit = min(groups.size, nextGroup + maxOf(1, options?.lookahead_events ?: 8))
        for (g in nextGroup until limit) {
            val candidate = groups[g]
            // 硬约束：只在当前小节与下一小节内找；跨两小节以上一律不允许匹配。
            if (candidate.measureIndex > base.measureIndex + 1) break
            val skippedNotes = prefixNotes[g] - prefixNotes[nextGroup]
            val cost = timeCost(onset.time_seconds, candidate) +
                pitchCost(candidate, observed) +
                skippedNotes * SKIP_COST
            if (cost < bestCost) {
                bestCost = cost
                bestGroup = g
            }
        }
        if (bestGroup < 0) {
            recordExtra(onset, observed, fast = false)
            return
        }

        for (g in nextGroup until bestGroup) {
            markMissed(g, out, missConfidence())
        }
        judgeGroup(bestGroup, onset, observed, out)
        nextGroup = bestGroup + 1
        consecutiveFastExtras = 0
    }

    private fun judgeGroup(
        groupIndex: Int,
        onset: OnsetEvent,
        observed: PitchResult?,
        out: MutableList<NoteJudgement>,
    ) {
        val group = groups[groupIndex]
        val opts = options ?: return
        // 判定门限 = 契约容差 × 档位；对齐代价仍走契约基准容差（见 ToleranceProfile 说明）。
        val toleranceMs = profile.rhythmMs
        val pitchTolerance = profile.pitchCents
        val predicted = predictedSeconds(group)
        val localScale = secondsPerTick
        val dtMs = if (predicted == null) null else (onset.time_seconds - predicted) * 1000.0
        val pitchResult = observed?.takeIf { it.detected }
        val observedMidi = pitchResult?.midi_pitch
        val observedCents = pitchResult?.cents_offset
        val singleNote = group.noteIndices.size == 1

        // 同一组里哪一个音被听到了：组内第一个音高相等的音。
        var heardNoteIndex = -1
        if (observedMidi != null) {
            for (noteIndex in group.noteIndices) {
                if (pitchOf[noteIndex] == observedMidi) {
                    heardNoteIndex = noteIndex
                    break
                }
            }
        }

        for (noteIndex in group.noteIndices) {
            val expectedPitch = pitchOf[noteIndex].takeIf { it >= 0 }
            val isHeard = noteIndex == heardNoteIndex
            val pitchEvidenceMissing = !singleNote && !isHeard
            val confidence = noteConfidence(onset, pitchResult, pitchEvidenceMissing, opts)
            val tier = tierOf(confidence, opts)

            var judgement: Judgement
            var errorType: ErrorType? = null
            var suggestion: String? = null
            when {
                pitchEvidenceMissing || tier == ConfidenceTier.UNDETERMINED -> {
                    judgement = Judgement.UNDETERMINED
                    errorType = ErrorType.UNDETERMINED
                    suggestion = if (pitchEvidenceMissing) {
                        "和弦里的这个音没有单独听到，证据不足"
                    } else {
                        "证据不足（起音或音高置信度太低），这一音不计入正确率"
                    }
                }
                expectedPitch != null && observedMidi != null && expectedPitch != observedMidi -> {
                    judgement = Judgement.WRONG
                    errorType = ErrorType.WRONG_PITCH
                    suggestion = "音高差 ${observedMidi - expectedPitch} 个半音：检查按弦位置或空弦/品位"
                }
                // 同一个半音内但明显跑音（音分超档位门限）。吉他没有品丝的滑音是刻意的，
                // 所以只在「音高被检出且偏差明显」时判错，而不是把所有非零偏移都算错。
                observedCents != null && abs(observedCents) > pitchTolerance -> {
                    judgement = Judgement.WRONG
                    errorType = ErrorType.WRONG_PITCH
                    suggestion = if (observedCents > 0) {
                        "偏高 ${observedCents.toInt()} 音分：左手指别按得太靠琴桥"
                    } else {
                        "偏低 ${(-observedCents).toInt()} 音分：按弦没按实或指位太靠琴枕"
                    }
                }
                dtMs != null && abs(dtMs) > toleranceMs -> {
                    judgement = Judgement.WRONG
                    errorType = if (dtMs < 0) ErrorType.RHYTHM_EARLY else ErrorType.RHYTHM_LATE
                    suggestion = if (dtMs < 0) {
                        "提前了 ${(-dtMs).toInt()} ms：先与前一个音对齐拍点"
                    } else {
                        "滞后了 ${dtMs.toInt()} ms：先与前一个音对齐拍点"
                    }
                }
                else -> {
                    judgement = Judgement.CORRECT
                    errorType = null
                    suggestion = null
                }
            }

            val heardPitch = if (isHeard || singleNote) observedMidi else null
            val deviation = NoteDeviation(
                pitch_cents = if (expectedPitch != null && heardPitch != null) {
                    (heardPitch - expectedPitch) * 100.0 + (observedCents ?: 0.0)
                } else {
                    null
                },
                rhythm_ms = dtMs,
                duration_ratio = null,
            )

            val judged = NoteJudgement(
                note_id = noteIds[noteIndex],
                linear_index = noteIndex,
                measure_index = measureOf[noteIndex],
                voice_index = voiceOf[noteIndex],
                judgement = judgement,
                confidence = confidence,
                tier = tier,
                expected_pitch_midi = expectedPitch,
                observed_pitch_midi = heardPitch,
                expected_onset_seconds = predicted,
                observed_onset_seconds = onset.time_seconds,
                deviation = deviation,
                error_type = errorType,
                suggested_fix = suggestion,
            )
            out.add(judged)
            judgements.add(judged)
            scaleAtNote[noteIndex] = localScale
        }

        // 更新速度与锚点：锚点每音重置，所以估计误差不累积。
        if (!hasAnchor) {
            hasAnchor = true
        } else {
            val dtick = group.tick - anchorTick
            val dt = onset.time_seconds - anchorTimeSeconds
            if (dtick > 0 && dt > 0.0) {
                val observedScale = dt / dtick
                if (!scaleKnown) {
                    secondsPerTick = observedScale.coerceIn(lowerScaleBound(), upperScaleBound())
                    scaleKnown = true
                } else if (opts.allow_tempo_tracking &&
                    // 乘法对称的门（0.5×…2.0×）：非对称门会把「偏慢的观测」更多地拒掉，
                    // 于是估计值被棘轮一样推高——10 分钟漂移测试里实测到过 +19% 的系统偏移。
                    observedScale in secondsPerTick * TEMPO_GATE_LOW..secondsPerTick * TEMPO_GATE_HIGH
                ) {
                    secondsPerTick += TEMPO_SMOOTHING * (observedScale - secondsPerTick)
                    secondsPerTick = secondsPerTick.coerceIn(lowerScaleBound(), upperScaleBound())
                }
            }
        }
        anchorTimeSeconds = onset.time_seconds
        anchorTick = group.tick

        val quality = if (dtMs == null) 0.9 else exp(-0.5 * square(dtMs / (2.0 * toleranceMs)))
        alignConfidence = (alignConfidence * 0.8 + quality * 0.2).coerceIn(0.05, 1.0)
        alignConfidenceSum += alignConfidence
        alignConfidenceCount++
        if (alignConfidence < alignConfidenceMin) alignConfidenceMin = alignConfidence
    }

    private fun markMissed(groupIndex: Int, out: MutableList<NoteJudgement>, confidence: Double) {
        val group = groups[groupIndex]
        val opts = options ?: return
        val tier = tierOf(confidence, opts)
        val predicted = predictedSeconds(group)
        for (noteIndex in group.noteIndices) {
            val judged = NoteJudgement(
                note_id = noteIds[noteIndex],
                linear_index = noteIndex,
                measure_index = measureOf[noteIndex],
                voice_index = voiceOf[noteIndex],
                judgement = Judgement.MISSED,
                confidence = confidence,
                tier = tier,
                expected_pitch_midi = pitchOf[noteIndex].takeIf { it >= 0 },
                observed_pitch_midi = null,
                expected_onset_seconds = predicted,
                observed_onset_seconds = null,
                deviation = null,
                error_type = ErrorType.MISSED_NOTE,
                suggested_fix = "漏音：这一段没有听到对应起音",
            )
            out.add(judged)
            judgements.add(judged)
        }
    }

    /**
     * 时间已经明显过去的音判漏音。
     *
     * 这是「禁止跨小节跳跃」的实现方式：游标不是瞬移到演奏位置，而是一个音一个音
     * 地走过被判漏的音；每步都是相邻组内的正常推进，`linear_index` 始终连续。
     * 门槛故意放得很宽（≥0.8 s 或 5 倍节奏容差），正常的速度波动不会触发。
     */
    private fun flushOverdue(now: Double, out: MutableList<NoteJudgement>) {
        if (!hasAnchor || !scaleKnown) return
        val opts = options ?: return
        val overdue = maxOf(0.8, opts.tolerance.rhythm_ms * 5.0 / 1000.0)
        var steps = 0
        while (nextGroup < groups.size && steps < MAX_CATCH_UP_STEPS) {
            val predicted = predictedSeconds(groups[nextGroup]) ?: return
            if (predicted + overdue >= now) return
            markMissed(nextGroup, out, missConfidence())
            nextGroup++
            steps++
        }
    }

    private fun recordExtra(onset: OnsetEvent, observed: PitchResult?, fast: Boolean) {
        val opts = options ?: return
        val pitchConfidence = observed?.takeIf { it.detected }?.confidence ?: 0.0
        val confidence = if (pitchConfidence > 0.0) min(onset.confidence, pitchConfidence) else onset.confidence
        extras.add(
            ExtraNote(
                onset_seconds = onset.time_seconds,
                pitch_midi = observed?.takeIf { it.detected }?.midi_pitch,
                confidence = confidence,
                tier = tierOf(confidence, opts),
            ),
        )
        if (fast) {
            consecutiveFastExtras++
            if (consecutiveFastExtras >= DEGRADE_AFTER_FAST_EXTRAS && degradationMode == DegradationMode.NONE) {
                degradationMode = DegradationMode.ONSET_ONLY
                degradationReason = "tremolo_or_fast_arpeggio"
            }
        }
    }

    // ── 代价与置信度 ───────────────────────────────────────────────────────

    private fun predictedSeconds(group: AttackGroup): Double? =
        if (!hasAnchor || !scaleKnown) null else anchorTimeSeconds + (group.tick - anchorTick) * secondsPerTick

    private fun timeCost(onsetSeconds: Double, group: AttackGroup): Double {
        val opts = options ?: return 0.0
        if (!hasAnchor) return 0.0
        if (!scaleKnown) {
            // 冷启动：还没有速度，只能用「间隔比必须落在 40–208 BPM」筛候选。
            val dtick = group.tick - anchorTick
            val dt = onsetSeconds - anchorTimeSeconds
            if (dtick <= 0 || dt <= 0.0) return 0.0
            val candidateScale = dt / dtick
            return if (candidateScale in lowerScaleBound()..upperScaleBound()) 0.0 else MAX_TIME_COST
        }
        val predicted = predictedSeconds(group) ?: return 0.0
        val toleranceMs = opts.tolerance.rhythm_ms.coerceAtLeast(1.0)
        return min(MAX_TIME_COST, abs(onsetSeconds - predicted) * 1000.0 / toleranceMs)
    }

    private fun pitchCost(group: AttackGroup, observed: PitchResult?): Double {
        val observedMidi = observed?.takeIf { it.detected }?.midi_pitch ?: return PITCH_UNKNOWN_COST
        var nearest = Int.MAX_VALUE
        for (noteIndex in group.noteIndices) {
            val expected = pitchOf[noteIndex]
            if (expected < 0) continue
            if (expected == observedMidi) return 0.0
            val delta = abs(expected - observedMidi)
            if (delta < nearest) nearest = delta
        }
        if (nearest == Int.MAX_VALUE) return 0.0
        return min(MAX_PITCH_COST, WRONG_PITCH_COST + 0.10 * nearest)
    }

    private fun noteConfidence(
        onset: OnsetEvent,
        pitchResult: PitchResult?,
        pitchEvidenceMissing: Boolean,
        opts: CalibOptions,
    ): Double {
        if (degradationMode == DegradationMode.ONSET_ONLY) {
            // 降级段只判起音：音高不参与，置信度只反映起音。
            return (onset.confidence * 0.98).coerceIn(0.0, 1.0)
        }
        if (pitchEvidenceMissing || pitchResult == null) return 0.0
        // 两维取较小值：任一维不可靠就整体不可靠，宁可判「无法判定」也不虚报。
        return min(onset.confidence, pitchResult.confidence).coerceIn(0.0, 1.0)
    }

    private fun tierOf(confidence: Double, opts: CalibOptions): ConfidenceTier = when {
        confidence >= opts.thresholds.confirmed -> ConfidenceTier.CONFIRMED
        confidence >= opts.thresholds.suspect -> ConfidenceTier.SUSPECT
        else -> ConfidenceTier.UNDETERMINED
    }

    private fun missConfidence(): Double = min(0.95, alignConfidence).coerceAtLeast(0.0)

    // ── 收尾：时值偏差、汇总 ───────────────────────────────────────────────

    /**
     * 时值偏差只能在**后一个音**到来后算，所以放在 finish。
     *
     * 影响：`feed` 的 `judged` 里 `duration_ratio` 为 null，`finish` 的报告才有；
     * 若时值超容差且原本判对，会改判成 `duration_short/long`。契约要求报告含逐音
     * 判定与偏差，不要求 feed 与 report 逐字段相同；这一条写在 docs/handoff 里。
     */
    private fun applyDurationDeviations(source: List<NoteJudgement>): List<NoteJudgement> {
        val opts = options ?: return source
        if (!scaleKnown) return source
        val byVoice = HashMap<Int, MutableList<Int>>()
        source.forEachIndexed { index, judged ->
            byVoice.getOrPut(judged.voice_index) { ArrayList() }.add(index)
        }
        val result = source.toMutableList()
        for (indices in byVoice.values) {
            for (k in 0 until indices.size - 1) {
                val current = result[indices[k]]
                val next = result[indices[k + 1]]
                val start = current.observed_onset_seconds ?: continue
                val end = next.observed_onset_seconds ?: continue
                if (next.linear_index <= current.linear_index) continue
                val localScale = scaleAtNote.getOrNull(current.linear_index) ?: 0.0
                val expectedSeconds = durationOf[current.linear_index] *
                    (if (localScale > 0.0) localScale else secondsPerTick)
                if (expectedSeconds <= 0.0) continue
                val observedSeconds = end - start
                if (observedSeconds <= 0.0) continue
                val ratio = observedSeconds / expectedSeconds - 1.0
                val deviation = current.deviation?.copy(duration_ratio = ratio)
                    ?: NoteDeviation(pitch_cents = null, rhythm_ms = null, duration_ratio = ratio)
                var judgement = current.judgement
                var errorType = current.error_type
                var suggestion = current.suggested_fix
                if (judgement == Judgement.CORRECT && abs(ratio) > profile.durationRatio) {
                    judgement = Judgement.WRONG
                    errorType = if (ratio < 0) ErrorType.DURATION_SHORT else ErrorType.DURATION_LONG
                    suggestion = if (ratio < 0) {
                        "时值短了 ${(-ratio * 100).toInt()}%：让音持续到谱面时值再换音"
                    } else {
                        "时值长了 ${(ratio * 100).toInt()}%：注意下一个音的进入点"
                    }
                }
                result[indices[k]] = current.copy(
                    judgement = judgement,
                    error_type = errorType,
                    suggested_fix = suggestion,
                    deviation = deviation,
                )
            }
        }
        return result
    }

    /**
     * 把「整个声部都没弹」从普通漏音里分出来（[ErrorType.VOICE_MISSING]）。
     *
     * 判据要求三件事同时成立，任一条不满足就保持 `MISSED_NOTE`：
     * 1. 该 (小节, 声部) 的音数 ≥ [MIN_VOICE_RUN]；
     * 2. 这一组**全部**漏；
     * 3. 同一小节里**另一个声部确实出声了**（有 CORRECT 或 WRONG）。
     *
     * 为什么需要第 3 条：只弹旋律不弹伴奏，与「这一段整体没弹」在逐音层面完全一样，
     * 区别在于「同一小节里别的声部有没有被弹出来」。没有这条判据，一次整体停顿
     * 会被误标成「声部缺失」，练习建议就会指错方向。
     */
    private fun classifyMissingVoices(source: List<NoteJudgement>): List<NoteJudgement> {
        if (source.size < MIN_VOICE_RUN) return source
        val buckets = LinkedHashMap<Pair<Int, Int>, MutableList<Int>>()
        source.forEachIndexed { index, judged ->
            buckets.getOrPut(judged.measure_index to judged.voice_index) { ArrayList() }.add(index)
        }
        if (buckets.size < 2) return source

        val played = HashSet<Pair<Int, Int>>()
        for ((key, indices) in buckets) {
            if (indices.any {
                    val judgement = source[it].judgement
                    judgement == Judgement.CORRECT || judgement == Judgement.WRONG
                }
            ) {
                played.add(key)
            }
        }

        var changed = 0
        val result = source.toMutableList()
        for ((key, indices) in buckets) {
            if (indices.size < MIN_VOICE_RUN) continue
            if (indices.any { source[it].judgement != Judgement.MISSED }) continue
            val otherVoicePlayed = played.any { it.first == key.first && it.second != key.second }
            if (!otherVoicePlayed) continue
            for (index in indices) {
                result[index] = result[index].copy(
                    error_type = ErrorType.VOICE_MISSING,
                    suggested_fix = "第 ${key.first + 1} 小节的第 ${key.second + 1} 声部整段没有弹：" +
                        "先拆开两个声部各弹一遍再合",
                )
                changed++
            }
        }
        return if (changed == 0) source else result
    }

    /** 叠加人工纠正，并按线性序生成 `manual_corrections`。 */
    private fun applyCorrections(source: List<NoteJudgement>): List<NoteJudgement> {
        if (corrections.isEmpty()) return source
        val result = ArrayList<NoteJudgement>(source.size)
        for (judged in source) {
            val correction = corrections[judged.note_id]
            if (correction == null) {
                result.add(judged)
                continue
            }
            val newJudgement = correction.judgement
            manualCorrections.add(
                ManualCorrection(
                    note_id = judged.note_id,
                    old_value = judged.judgement.wire,
                    new_value = newJudgement.wire,
                    corrected_at_utc = correction.atUtc,
                ),
            )
            appliedCorrections++
            val errorType = when (newJudgement) {
                Judgement.CORRECT -> null
                Judgement.MISSED -> ErrorType.MISSED_NOTE
                Judgement.UNDETERMINED -> ErrorType.UNDETERMINED
                Judgement.EXTRA -> ErrorType.EXTRA_NOTE
                Judgement.WRONG -> judged.error_type?.takeIf {
                    it != ErrorType.MISSED_NOTE && it != ErrorType.VOICE_MISSING
                } ?: ErrorType.WRONG_PITCH
            }
            result.add(
                judged.copy(
                    judgement = newJudgement,
                    tier = if (newJudgement == Judgement.UNDETERMINED) {
                        ConfidenceTier.UNDETERMINED
                    } else {
                        ConfidenceTier.CONFIRMED
                    },
                    confidence = if (newJudgement == Judgement.UNDETERMINED) 0.0 else 1.0,
                    error_type = errorType,
                    suggested_fix = if (newJudgement == Judgement.CORRECT) {
                        "已人工纠正为正确"
                    } else {
                        "已人工纠正为 ${newJudgement.wire}"
                    },
                ),
            )
        }
        return result
    }

    private fun buildDigest(perNote: List<NoteJudgement>, summary: PracticeSummary): PracticeDigest {
        val measures = measureDigests(perNote)
        val weakest = weakestMeasures(measures)
        val mean = if (alignConfidenceCount == 0) {
            alignConfidence
        } else {
            alignConfidenceSum / alignConfidenceCount
        }
        val alignment = AlignmentQuality(
            final_confidence = alignConfidence,
            mean_confidence = mean,
            min_confidence = if (alignConfidenceCount == 0) alignConfidence else alignConfidenceMin,
            seconds_per_tick = if (scaleKnown) secondsPerTick else null,
            degraded = degradationMode != DegradationMode.NONE,
        )
        return PracticeDigest(
            summary = summary,
            measures = measures,
            weakest_measures = weakest,
            alignment = alignment,
            tips = practiceTips(
                summary = summary,
                weakest = weakest,
                perNote = perNote,
                alignment = alignment,
                degradationReason = degradationReason,
                ignoredErrors = ignoredNoteIds.size,
            ),
            ignored_errors = ignoredNoteIds.size,
            corrected_notes = appliedCorrections,
        )
    }

    private fun summarise(perNote: List<NoteJudgement>): PracticeSummary {
        var correct = 0
        var wrong = 0
        var missed = 0
        var undetermined = 0
        val errorCounts = LinkedHashMap<String, Int>()
        for (judged in perNote) {
            when (judged.judgement) {
                Judgement.CORRECT -> correct++
                Judgement.WRONG -> wrong++
                Judgement.MISSED -> missed++
                Judgement.UNDETERMINED, Judgement.EXTRA -> Unit
            }
            if (judged.tier == ConfidenceTier.UNDETERMINED) undetermined++
            // 注意：UNDETERMINED 也计入 error_counts（它是契约 ErrorType 的一员）。
            // 「证据不足」不参与正确率，但它仍然是这一类判定，报告要能看出有多少。
            judged.error_type?.let { errorCounts[it.wire] = (errorCounts[it.wire] ?: 0) + 1 }
        }
        val counted = perNote.filter {
            it.tier != ConfidenceTier.UNDETERMINED && it.note_id !in ignoredNoteIds
        }
        val countedCorrect = counted.count { it.judgement == Judgement.CORRECT }
        val denominator = counted.size
        val accuracy = if (denominator == 0) null else countedCorrect.toDouble() / denominator
        return PracticeSummary(
            total_notes = if (prefixNotes.isEmpty()) 0 else prefixNotes[prefixNotes.size - 1],
            judged_notes = perNote.size,
            correct_notes = correct,
            wrong_notes = wrong,
            missed_notes = missed,
            extra_notes = extras.size,
            undetermined_notes = undetermined,
            accuracy = accuracy,
            accuracy_denominator = denominator,
            error_counts = errorCounts,
        )
    }

    // ── 预计算与工具 ───────────────────────────────────────────────────────

    private fun precompute(timeline: LinearTimeline) {
        val events = timeline.events
        val n = events.size
        measureOf = IntArray(n) { events[it].score_measure_index }
        voiceOf = IntArray(n) { events[it].voice_index }
        pitchOf = IntArray(n) { events[it].pitch_midi ?: -1 }
        durationOf = LongArray(n) { events[it].duration_tick }
        noteIds = events.map { it.note_id }
        scaleAtNote = DoubleArray(n)

        val built = ArrayList<AttackGroup>()
        var i = 0
        while (i < n) {
            val tick = events[i].onset_tick
            var j = i
            val notes = ArrayList<Int>()
            while (j < n && events[j].onset_tick == tick) {
                val event = events[j]
                if (!event.is_rest && !event.source_event.is_grace && event.pitch_midi != null) {
                    notes.add(j)
                }
                j++
            }
            if (notes.isNotEmpty()) {
                built.add(
                    AttackGroup(
                        tick = tick,
                        measureIndex = measureOf[notes[0]],
                        firstLinearIndex = notes[0],
                        noteIndices = notes.toIntArray(),
                    ),
                )
            }
            i = j
        }
        groups = built
        prefixNotes = IntArray(groups.size + 1)
        for (g in groups.indices) {
            prefixNotes[g + 1] = prefixNotes[g] + groups[g].noteIndices.size
        }
    }

    private fun takePitch(pitches: List<PitchResult>, used: BooleanArray, atSeconds: Double): PitchResult? {
        var best = -1
        var bestDistance = config.pitchPairingSeconds
        for (k in pitches.indices) {
            if (used[k]) continue
            val distance = abs(pitches[k].time_seconds - atSeconds)
            if (distance <= bestDistance) {
                bestDistance = distance
                best = k
            }
        }
        if (best < 0) return null
        used[best] = true
        return pitches[best]
    }

    private fun cursorUpdate(fresh: List<NoteJudgement>, atSeconds: Double): CursorUpdate {
        val opts = options
            ?: return CursorUpdate(0, 0, 0.0, ConfidenceTier.UNDETERMINED, fresh, false, atSeconds)
        val group = if (groups.isEmpty()) null else groups[nextGroup.coerceAtMost(groups.size - 1)]
        return CursorUpdate(
            linear_index = group?.firstLinearIndex ?: 0,
            measure_index = group?.measureIndex ?: 0,
            confidence = alignConfidence,
            tier = tierOf(alignConfidence, opts),
            judged = fresh,
            degraded = degradationMode != DegradationMode.NONE,
            at_seconds = atSeconds,
        )
    }

    private fun requireSession(contract: String): CalibOptions {
        if (!began) throw ContractPreconditionException(contract, "begin() was not called")
        return options ?: throw ContractPreconditionException(contract, "begin() was not called")
    }

    private fun lowerScaleBound(): Double {
        val hint = config.secondsPerTickHint ?: return config.fastestSecondsPerTick()
        return hint / 4.0
    }

    private fun upperScaleBound(): Double {
        val hint = config.secondsPerTickHint ?: return config.slowestSecondsPerTick()
        return hint * 4.0
    }

    private fun square(x: Double): Double = x * x

    private companion object {
        const val TIME_EPSILON = 1e-9

        /** 漏一个音的代价；必须高于「错音」的代价（0.5–1.2），否则错音会被拆成漏音+多音。 */
        const val SKIP_COST = 2.5

        /** 音高观测缺席时的中性代价：不影响时间维度的选择。 */
        const val PITCH_UNKNOWN_COST = 0.15
        const val WRONG_PITCH_COST = 0.50
        const val MAX_PITCH_COST = 1.2

        /** 时间代价上限（以节奏容差为单位）；防止一个离谱的候选吃掉整个窗口。 */
        const val MAX_TIME_COST = 6.0

        /** 起音间隔小于「谱面下一个音间隔」的这个比例 → 视为重复触发/装饰音。 */
        const val DUPLICATE_GAP_RATIO = 0.55

        /** 连续这么多个「过密」起音 → 判为轮指/快速分解段，降级为只判起音。 */
        const val DEGRADE_AFTER_FAST_EXTRAS = 3

        /** 一次 feed 内最多补判多少个超时音，保证单次耗时与曲长无关。 */
        const val MAX_CATCH_UP_STEPS = 64

        /** 在线速度的滑动系数。 */
        const val TEMPO_SMOOTHING = 0.25

        /** 速度观测的接受门（乘法对称）：0.5×…2.0×。 */
        const val TEMPO_GATE_LOW = 0.5
        const val TEMPO_GATE_HIGH = 2.0

        const val DEFAULT_ALIGN_CONFIDENCE = 0.90

        /** 判定「整声部缺失」最少要连续多少音都没弹。 */
        const val MIN_VOICE_RUN = 2
    }
}
