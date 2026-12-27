package com.guitarscore.core.layout

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.CandidateLabel
import com.guitarscore.contract.CostBreakdown
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackMapEntry
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TieState
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.Voice
import com.guitarscore.contract.Viewport
import com.guitarscore.contract.bridge.toContractTuning
import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning as ModelTuning

/*
 * T-0207 测试夹具：手工拼 contracts 的 Score / FingeringResult。
 *
 * 为什么不用解析器：MusicXML 导入（T-0103）还没做，排版也不许自己解析（A2 的活）。
 * 夹具只构造「排版的输入形态」，不验证乐理语义。
 *
 * 默认 4/4、每四分音符 480 tick；小节 i 的 start_tick = i × 1920。
 */

internal const val TPQ: Int = 480
internal const val QUARTER: Long = 480L
internal const val WHOLE_BAR: Long = 1920L
internal const val PART_ID: String = "P1"
internal const val TEST_SCORE_REVISION: Long = 7L

/** iPad Pro 13" 竖屏逻辑分辨率（spike §2.2：设备像素 2064×2752，scale 2.0）。 */
internal const val IPAD13_PORTRAIT_WIDTH: Double = 1032.0
internal const val IPAD13_PORTRAIT_HEIGHT: Double = 1376.0

private val STANDARD_TUNING: Tuning = ModelTuning.Standard.toContractTuning(tuningId = "standard")

private val PITCH_STEPS: List<PitchStep> = listOf(
    PitchStep.C, PitchStep.C, PitchStep.D, PitchStep.D, PitchStep.E, PitchStep.F,
    PitchStep.F, PitchStep.G, PitchStep.G, PitchStep.A, PitchStep.A, PitchStep.B,
)

private val SHARP_PITCH_CLASSES: Set<Int> = setOf(1, 3, 6, 8, 10)

internal fun portraitViewport(
    width: Double = IPAD13_PORTRAIT_WIDTH,
    height: Double = IPAD13_PORTRAIT_HEIGHT,
    scale: Double = 1.0,
): Viewport = Viewport(
    width_px = width,
    height_px = height,
    orientation = Orientation.PORTRAIT,
    scale = scale,
)

internal fun landscapeViewport(
    width: Double = IPAD13_PORTRAIT_HEIGHT,
    height: Double = IPAD13_PORTRAIT_WIDTH,
    scale: Double = 1.0,
): Viewport = Viewport(
    width_px = width,
    height_px = height,
    orientation = Orientation.LANDSCAPE,
    scale = scale,
)

/** 构造一个自洽的事件：pitch_name/step/alter/octave 从 [midi] 推导。 */
@Suppress("LongParameterList")
internal fun event(
    noteId: String,
    measureIndex: Int,
    voiceIndex: Int = 0,
    staffIndex: Int = 0,
    onset: Long = 0L,
    duration: Long = QUARTER,
    midi: Int = 64,
    rest: Boolean = false,
    grace: Boolean = false,
    chordId: String? = null,
    tie: TieState? = null,
    slurIds: List<String> = emptyList(),
    stringId: Int? = null,
    fret: Int? = null,
    leftFinger: Int? = null,
    rightFinger: String? = null,
): Event {
    val sounding = !rest
    val pitchClass = ((midi % 12) + 12) % 12
    return Event(
        note_id = noteId,
        measure_index = measureIndex,
        voice_index = voiceIndex,
        staff_index = staffIndex,
        onset_tick = onset,
        duration_tick = if (grace) 0L else duration,
        pitch_midi = if (sounding) midi else null,
        pitch_name = if (sounding) Pitch(midi).fullName else null,
        step = if (sounding) PITCH_STEPS[pitchClass] else null,
        alter = if (!sounding) null else if (pitchClass in SHARP_PITCH_CLASSES) 1 else 0,
        octave = if (sounding) midi / 12 - 1 else null,
        accidental_display = null,
        is_rest = rest,
        is_grace = grace,
        grace_steal_time = null,
        chord_id = chordId,
        tie = tie,
        slur_ids = slurIds,
        articulations = emptyList(),
        ornaments = emptyList(),
        techniques = null,
        dynamics = null,
        velocity = null,
        stem_direction = null,
        beam_group_id = null,
        string_id = if (sounding) stringId else null,
        fret = if (sounding) fret else null,
        left_finger = if (sounding) leftFinger else null,
        right_finger = if (sounding) rightFinger else null,
        fingering_confidence = null,
        fingering_source = null,
        review_status = null,
    )
}

internal fun tie(isStart: Boolean, isStop: Boolean, groupId: String): TieState =
    TieState(is_tie_start = isStart, is_tie_stop = isStop, tie_group_id = groupId)

/** 多声部小节；[voices] 的下标就是 voice_index。 */
internal fun measureOf(
    index: Int,
    voices: List<List<Event>>,
    duration: Long = WHOLE_BAR,
): Measure = Measure(
    measure_index = index,
    number = (index + 1).toString(),
    start_tick = index * duration,
    duration_ticks = duration,
    voices = voices.mapIndexed { voiceIndex, events ->
        Voice(voice_index = voiceIndex, part_id = PART_ID, staff_index = 0, events = events)
    },
)

internal fun monophonicMeasure(
    index: Int,
    vararg events: Event,
    duration: Long = WHOLE_BAR,
): Measure = measureOf(index, listOf(events.toList()), duration)

@Suppress("LongParameterList")
internal fun scoreOf(
    measures: List<Measure>,
    scoreRevision: Long = TEST_SCORE_REVISION,
    scoreId: String = "test-score",
    ticksPerQuarter: Int = TPQ,
): Score = Score(
    version = CONTRACT_VERSION,
    score_id = scoreId,
    score_revision = scoreRevision,
    meta = ScoreMeta(title = "test", composer = null, arranger = null, copyright = null, source_note = null),
    source = ScoreSource(
        provenance = SourceProvenance.MANUAL,
        type = SourceType.MANUAL,
        source_file_ref = null,
        musicxml_version = null,
        raw_assets = emptyList(),
    ),
    tuning = STANDARD_TUNING,
    capo = 0,
    ticks_per_quarter = ticksPerQuarter,
    parts = listOf(Part(part_id = PART_ID, name = "Guitar", instrument = "classical_guitar", staff_count = 1)),
    measures = measures,
    playback_map = PlaybackStructure(repeats = emptyList(), voltas = emptyList(), jumps = emptyList()),
    slurs = emptyList(),
    tempo_map = emptyList(),
    key_signatures = emptyList(),
    time_signatures = listOf(TimeSignature(measure_index = 0, beats = 4, beat_type = 4)),
    rehearsal_marks = emptyList(),
    revision_history = emptyList(),
    unparsed_nodes = emptyList(),
)

/**
 * 单声部 4/4 谱面：每小节 4 个四分音符，指法固定（2 弦 0..4 品）。
 * 事件数 = measureCount × 4，供结构/断行/性能测试使用。
 */
internal fun simpleScore(
    measureCount: Int,
    eventsPerMeasure: Int = 4,
    scoreRevision: Long = TEST_SCORE_REVISION,
): Score {
    val eventsPerBar = eventsPerMeasure.coerceAtLeast(1)
    val step = WHOLE_BAR / eventsPerBar
    val measures = (0 until measureCount).map { measureIndex ->
        val events = (0 until eventsPerBar).map { eventIndex ->
            val absoluteIndex = measureIndex * eventsPerBar + eventIndex
            event(
                noteId = "m${measureIndex}e$eventIndex",
                measureIndex = measureIndex,
                onset = eventIndex * step,
                duration = step,
                midi = 64 + absoluteIndex % 5,
                stringId = 2,
                fret = absoluteIndex % 5,
                leftFinger = absoluteIndex % 4 + 1,
                rightFinger = RIGHT_FINGERS[absoluteIndex % RIGHT_FINGERS.size],
            )
        }
        monophonicMeasure(measureIndex, *events.toTypedArray())
    }
    return scoreOf(measures = measures, scoreRevision = scoreRevision)
}

private val RIGHT_FINGERS = listOf("p", "i", "m", "a")

/**
 * 手工拼一条 [LinearTimeline]：把 [playback] 里的小节依次「奏响」，事件按 A2 写死的
 * 口径排序（`onset_tick`, `voice_index`, `note_id`），绝对 onset 按小节时值累加。
 *
 * 为什么不直接调 `core/semantic` 的 `PlaybackExpander`：依赖方向不允许
 * （`core:layout` 只能吃 `contracts` + `core:model`，见根 build.gradle.kts 的
 * `coreModuleDependencies`）。所以这里是「按 A2 的规则手写的时间轴」：
 * 线性序号 0 起连续、绝对 onset 非降序、`playback_map` 与 events 同序。
 *
 * [playback] 缺省 = 谱面顺序奏一遍（无反复），此时它与旧实现自行编号的结果逐项一致，
 * 因此既有断言的行为不变。传 `listOf(0,1,2,3, 0,1,2,3)` 就是「4 小节来两遍」。
 *
 * `pass_number` 按「该小节第几次奏响」给（1 起）；`jump_reason` 只在回跳到更靠前的小节
 * 时给 `REPEAT_START`，其余 `NORMAL`——与 `PlaybackExpander` 的「到达原因只作用于
 * 跳转落点那一小节」一致。
 */
internal fun timelineOf(
    score: Score,
    playback: List<Int>? = null,
    scoreRevision: Long = score.score_revision,
): LinearTimeline {
    val order = playback ?: score.measures.indices.toList()
    val events = ArrayList<LinearEvent>()
    val playbackMap = ArrayList<PlaybackMapEntry>()
    val playCount = IntArray(score.measures.size)

    var cursor = 0L
    var totalTicks = 0L
    var previousMeasure = Int.MIN_VALUE

    for (measureIndex in order) {
        val measure = score.measures.firstOrNull { it.measure_index == measureIndex }
            ?: throw AssertionError("timelineOf: 谱面里没有小节 $measureIndex")
        val pass = playCount[measureIndex] + 1
        playCount[measureIndex] = pass
        // 回跳到更靠前的小节（反复）才算一次 REPEAT_START；顺序前进就是 NORMAL。
        val jumpReason = if (measureIndex <= previousMeasure) JumpReason.REPEAT_START else JumpReason.NORMAL
        previousMeasure = measureIndex

        val scheduled = measure.voices.flatMap { it.events }.sortedWith(
            compareBy({ it.onset_tick }, { it.voice_index }, { it.note_id }),
        )
        var contentEnd = 0L
        for (event in scheduled) {
            val linearIndex = events.size
            events.add(
                LinearEvent(
                    linear_index = linearIndex,
                    note_id = event.note_id,
                    score_measure_index = measureIndex,
                    voice_index = event.voice_index,
                    pass_number = pass,
                    jump_reason = jumpReason,
                    onset_tick = cursor + event.onset_tick,
                    duration_tick = event.duration_tick,
                    pitch_midi = event.pitch_midi,
                    is_rest = event.is_rest,
                    source_event = event,
                ),
            )
            playbackMap.add(
                PlaybackMapEntry(
                    linear_index = linearIndex,
                    score_measure_index = measureIndex,
                    pass_number = pass,
                    jump_reason = jumpReason,
                ),
            )
            contentEnd = maxOf(contentEnd, event.onset_tick + event.duration_tick)
        }
        cursor += maxOf(measure.duration_ticks, contentEnd)
        totalTicks = maxOf(totalTicks, cursor)
    }

    return LinearTimeline(
        version = CONTRACT_VERSION,
        score_revision = scoreRevision,
        events = events,
        playback_map = playbackMap,
        total_ticks = totalTicks,
    )
}

/** 指法未就绪：空候选。契约要求这种输入也必须出谱骨架，不许拒绝。 */
internal fun emptyFingering(scoreRevision: Long = TEST_SCORE_REVISION): FingeringResult = FingeringResult(
    version = CONTRACT_VERSION,
    timeline_revision = scoreRevision,
    algo_version = "test/empty",
    locked_note_ids = emptySet(),
    candidate_count = 0,
    selected_candidate_rank = 0,
    candidates = emptyList(),
    unsolvable = emptyList(),
)

/** 构造一条「指法与 Event 字段不同」的结果，用来验证指法的权威来源。 */
internal fun fingeringWithSingleAssignment(
    scoreRevision: Long,
    assignment: FingeringAssignment,
): FingeringResult = fingeringWithAssignments(scoreRevision, listOf(assignment))

/** 一条指法结果里放多条 assignment：反复谱面里同一 note_id 会有多条（靠 linear_index 分辨）。 */
internal fun fingeringWithAssignments(
    scoreRevision: Long,
    assignments: List<FingeringAssignment>,
): FingeringResult {
    val solution = FingeringSolution(
        candidate_rank = 1,
        label = CandidateLabel.LEAST_EFFORT,
        total_cost = 0.0,
        move_count = 0,
        max_span = 0,
        barre_count = 0,
        hold_break_count = 0,
        assignments = assignments,
    )
    return FingeringResult(
        version = CONTRACT_VERSION,
        timeline_revision = scoreRevision,
        algo_version = "test/one",
        locked_note_ids = emptySet(),
        candidate_count = 1,
        selected_candidate_rank = 1,
        candidates = listOf(solution),
        unsolvable = emptyList(),
    )
}

internal fun fingeringAssignment(
    noteId: String,
    linearIndex: Int,
    stringId: Int,
    fret: Int,
    leftFinger: Int?,
    rightFinger: String?,
    position: Int = 1,
    barreGroupId: String? = null,
    isHold: Boolean = false,
): FingeringAssignment = FingeringAssignment(
    note_id = noteId,
    linear_index = linearIndex,
    chord_id = null,
    string_id = stringId,
    fret = fret,
    left_finger = leftFinger,
    right_finger = rightFinger,
    barre_group_id = barreGroupId,
    hand_shape_id = null,
    position = position,
    is_hold = isHold,
    is_slide = false,
    candidate_rank = 1,
    total_cost = 0.0,
    cost_breakdown = CostBreakdown(
        move = 0.0,
        stretch = 0.0,
        hold = 0.0,
        melody = 0.0,
        righthand = 0.0,
        barre = 0.0,
        position = 0.0,
        details = emptyList(),
    ),
    rule_violations = emptyList(),
    user_modified = false,
    algo_version = "test/one",
)

/** 建一个 layout：夹具与断言里反复用到，参数顺序固定。 */
@Suppress("LongParameterList")
internal fun buildLayout(
    score: Score,
    timeline: LinearTimeline = timelineOf(score),
    fingering: FingeringResult = emptyFingering(score.score_revision),
    viewport: Viewport = portraitViewport(),
    mode: LayoutMode = LayoutMode.PAGE,
    rules: LayoutRules = LayoutRules(),
    annotation: AnnotationLevel = AnnotationLevel.FULL,
    opts: LayoutOptions = LayoutOptions(),
): ScoreLayoutResult =
    ScoreLayoutEngine(rules, annotation).build(
        score, timeline, fingering, viewport, mode, opts,
    ) as ScoreLayoutResult
