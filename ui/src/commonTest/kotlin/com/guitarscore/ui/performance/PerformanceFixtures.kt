package com.guitarscore.ui.performance

import com.guitarscore.contract.BuiltFrom
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.InvalidateReason
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearSpan
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Measure
import com.guitarscore.contract.MeasureSpan
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.PageLayout
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackMapEntry
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.Px
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.SystemLayout
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.Viewport
import com.guitarscore.contract.Voice
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine

/*
 * 演奏模式测试夹具。
 *
 * 为什么手工拼 `Score`：`:ui` 的产品依赖里没有 `:core:musicxml`（渲染层拿不到解析器），
 * 测试也不应该靠一份外部 MusicXML 才能跑。这里只构造排版/时间源需要的形态，
 * 不验证乐理语义；真实链路由 `:ui:preview` 与黄金集覆盖。
 */

internal const val TPQ: Int = 480
internal const val QUARTER: Long = 480L
internal const val BAR: Long = 1920L
internal const val REVISION: Long = 7L
internal const val PART_ID: String = "P1"

/** 竖屏 iPad Pro 13" 逻辑分辨率（与 `core/layout` 测试和预览一致）。 */
internal const val PORTRAIT_WIDTH: Double = 1032.0
internal const val PORTRAIT_HEIGHT: Double = 1376.0

private val STANDARD_TUNING: Tuning = Tuning(
    version = CONTRACT_VERSION,
    tuning_id = "standard",
    name = "Standard",
    strings = listOf(
        StringTuning(string_id = 1, open_pitch_midi = 64, open_pitch_name = "E4", open_string_label = "1 弦 E"),
        StringTuning(string_id = 2, open_pitch_midi = 59, open_pitch_name = "B3", open_string_label = "2 弦 B"),
        StringTuning(string_id = 3, open_pitch_midi = 55, open_pitch_name = "G3", open_string_label = "3 弦 G"),
        StringTuning(string_id = 4, open_pitch_midi = 50, open_pitch_name = "D3", open_string_label = "4 弦 D"),
        StringTuning(string_id = 5, open_pitch_midi = 45, open_pitch_name = "A2", open_string_label = "5 弦 A"),
        StringTuning(string_id = 6, open_pitch_midi = 40, open_pitch_name = "E2", open_string_label = "6 弦 E"),
    ),
)

private val PITCH_STEPS: List<PitchStep> = listOf(
    PitchStep.C, PitchStep.C, PitchStep.D, PitchStep.D, PitchStep.E, PitchStep.F,
    PitchStep.F, PitchStep.G, PitchStep.G, PitchStep.A, PitchStep.A, PitchStep.B,
)

private val SHARP_PITCH_CLASSES: Set<Int> = setOf(1, 3, 6, 8, 10)

internal fun portraitViewport(
    width: Double = PORTRAIT_WIDTH,
    height: Double = PORTRAIT_HEIGHT,
): Viewport = Viewport(
    width_px = width,
    height_px = height,
    orientation = Orientation.PORTRAIT,
    scale = 1.0,
)

/** 自洽的谱面事件：书写音高从 midi 推导（只用于纵向定位，不验证乐理）。 */
@Suppress("LongParameterList")
internal fun eventOf(
    noteId: String,
    measureIndex: Int,
    onset: Long = 0L,
    duration: Long = QUARTER,
    midi: Int = 64,
    stringId: Int? = 2,
    fret: Int? = 5,
    leftFinger: Int? = 1,
    rightFinger: String? = "i",
): Event {
    val pitchClass = ((midi % 12) + 12) % 12
    val step = PITCH_STEPS[pitchClass]
    val octave = midi / 12 - 1
    val alter = if (pitchClass in SHARP_PITCH_CLASSES) 1 else 0
    return Event(
        note_id = noteId,
        measure_index = measureIndex,
        voice_index = 0,
        staff_index = 0,
        onset_tick = onset,
        duration_tick = duration,
        pitch_midi = midi,
        pitch_name = "${step.wire}$octave",
        step = step,
        alter = alter,
        octave = octave,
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
        string_id = stringId,
        fret = fret,
        left_finger = leftFinger,
        right_finger = rightFinger,
        fingering_confidence = null,
        fingering_source = null,
        review_status = null,
    )
}

internal fun measureOf(
    index: Int,
    events: List<Event>,
    duration: Long = BAR,
): Measure = Measure(
    measure_index = index,
    number = (index + 1).toString(),
    start_tick = index * duration,
    duration_ticks = duration,
    voices = listOf(Voice(voice_index = 0, part_id = PART_ID, staff_index = 0, events = events)),
)

@Suppress("LongParameterList")
internal fun scoreOf(
    measures: List<Measure>,
    tempo_map: List<TempoMark> = emptyList(),
    scoreRevision: Long = REVISION,
    scoreId: String = "performance-test-score",
): Score = Score(
    version = CONTRACT_VERSION,
    score_id = scoreId,
    score_revision = scoreRevision,
    meta = ScoreMeta(title = "performance", composer = null, arranger = null, copyright = null, source_note = null),
    source = ScoreSource(
        provenance = SourceProvenance.MANUAL,
        type = SourceType.MANUAL,
        source_file_ref = null,
        musicxml_version = null,
        raw_assets = emptyList(),
    ),
    tuning = STANDARD_TUNING,
    capo = 0,
    ticks_per_quarter = TPQ,
    parts = listOf(Part(part_id = PART_ID, name = "Guitar", instrument = "classical_guitar", staff_count = 1)),
    measures = measures,
    playback_map = PlaybackStructure(repeats = emptyList(), voltas = emptyList(), jumps = emptyList()),
    slurs = emptyList(),
    tempo_map = tempo_map,
    key_signatures = emptyList(),
    time_signatures = listOf(TimeSignature(measure_index = 0, beats = 4, beat_type = 4)),
    rehearsal_marks = emptyList(),
    revision_history = emptyList(),
    unparsed_nodes = emptyList(),
)

/**
 * 单声部 4/4：每小节 [eventsPerMeasure] 个四分音符，指法固定（2 弦 0..4 品）。
 * 事件数 = measureCount × eventsPerMeasure。
 */
internal fun simpleScore(
    measureCount: Int,
    eventsPerMeasure: Int = 4,
    tempo_map: List<TempoMark> = emptyList(),
): Score {
    val perBar = eventsPerMeasure.coerceAtLeast(1)
    val step = BAR / perBar
    val measures = (0 until measureCount).map { measureIndex ->
        val events = (0 until perBar).map { eventIndex ->
            val absolute = measureIndex * perBar + eventIndex
            eventOf(
                noteId = "m${measureIndex}e$eventIndex",
                measureIndex = measureIndex,
                onset = eventIndex * step,
                duration = step,
                midi = 64 + absolute % 5,
                stringId = 2,
                fret = absolute % 5,
                leftFinger = absolute % 4 + 1,
                rightFinger = listOf("p", "i", "m", "a")[absolute % 4],
            )
        }
        measureOf(measureIndex, events)
    }
    return scoreOf(measures = measures, tempo_map = tempo_map)
}

/** 无反复的时间轴：按谱面顺序奏一遍，绝对 onset 连续累加。 */
internal fun timelineOf(score: Score): LinearTimeline {
    val events = ArrayList<LinearEvent>()
    val playbackMap = ArrayList<PlaybackMapEntry>()
    var cursor = 0L
    for (measure in score.measures) {
        val scheduled = measure.voices
            .flatMap { it.events }
            .sortedWith(compareBy({ it.onset_tick }, { it.voice_index }, { it.note_id }))
        var contentEnd = 0L
        for (event in scheduled) {
            val linearIndex = events.size
            events.add(
                LinearEvent(
                    linear_index = linearIndex,
                    note_id = event.note_id,
                    score_measure_index = measure.measure_index,
                    voice_index = event.voice_index,
                    pass_number = 1,
                    jump_reason = JumpReason.NORMAL,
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
                    score_measure_index = measure.measure_index,
                    pass_number = 1,
                    jump_reason = JumpReason.NORMAL,
                ),
            )
            contentEnd = maxOf(contentEnd, event.onset_tick + event.duration_tick)
        }
        cursor += maxOf(measure.duration_ticks, contentEnd)
    }
    return LinearTimeline(
        version = CONTRACT_VERSION,
        score_revision = score.score_revision,
        events = events,
        playback_map = playbackMap,
        total_ticks = cursor,
    )
}

internal fun emptyFingering(score: Score): FingeringResult = FingeringResult(
    version = CONTRACT_VERSION,
    timeline_revision = score.score_revision,
    algo_version = "performance-test/empty",
    locked_note_ids = emptySet(),
    candidate_count = 0,
    selected_candidate_rank = 0,
    candidates = emptyList(),
    unsolvable = emptyList(),
)

/** 真实排版：演奏模式 = `LayoutRules.PERFORMANCE` + `LayoutMode.PERFORMANCE`。 */
internal fun performanceLayout(
    score: Score = simpleScore(8),
    timeline: LinearTimeline = timelineOf(score),
    rules: LayoutRules = LayoutRules.PERFORMANCE,
    mode: LayoutMode = LayoutMode.PERFORMANCE,
    viewport: Viewport = portraitViewport(),
): LayoutResult = ScoreLayoutEngine(rules).build(
    score = score,
    timeline = timeline,
    fingering = emptyFingering(score),
    vp = viewport,
    mode = mode,
)

/** 测试用 LayoutResult：只提供 system 列表与视口，不跑排版。 */
internal class FakeLayoutResult(
    override val viewport: Viewport = portraitViewport(),
    private val systems: List<SystemLayout>,
) : LayoutResult {

    override val version: String = CONTRACT_VERSION
    override val layout_id: String = "fake-layout"
    override val score_revision: Long = REVISION
    override val mode: LayoutMode = LayoutMode.PERFORMANCE
    override val pages: List<PageLayout> = listOf(PageLayout(0, systems, emptyList()))
    override val built_from: BuiltFrom = BuiltFrom("fake/0", "fake/0", "fake/0")
    override val invalidation_reasons: Set<InvalidateReason> = emptySet()
    override val event_count: Int = 0
    override val system_count: Int = systems.size

    override fun system(index: Int): SystemLayout = systems[index]

    override fun eventX(linearIndex: Int): Px =
        throw IndexOutOfBoundsException("fake layout 没有线性事件")

    override fun invalidate(reason: InvalidateReason) = Unit
}

/** 只有小节区间/纵向范围的 system；时间源测试不需要字形。 */
internal fun fakeSystem(
    index: Int,
    measureFrom: Int = index,
    measureTo: Int = index,
    yTop: Double = 100.0,
    yBottom: Double = 280.0,
    glyphs: List<Glyph> = emptyList(),
): SystemLayout = SystemLayout(
    system_index = index,
    page_index = index,
    measure_span = MeasureSpan(from = measureFrom, to = measureTo),
    linear_index_span = LinearSpan(from = 0, to = 0),
    y_top = yTop,
    y_bottom = yBottom,
    event_x = emptyList(),
    glyphs = glyphs,
)
