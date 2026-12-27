package com.guitarscore.core.semantic

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TieState
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.Voice
import com.guitarscore.contract.Volta
import com.guitarscore.contract.bridge.toContractTuning
import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning as ModelTuning
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * 手工构造最小谱面的测试夹具。
 *
 * MusicXML 导入（T-0103）还没做，所以这里不依赖任何解析器：直接拼 contracts 的
 * Score/Measure/Event。所有小节的 measure_index 连续、事件的外层小节一致，
 * 满足 expand 的前置条件。
 *
 * 默认 4/4、每四分音符 480 tick，因此整小节 = 1920 tick。
 */

/** 每四分音符的 tick 数（与 contracts 建议的 480 一致）。 */
internal const val TPQ: Int = 480

/** 4/4 整小节长度。 */
internal const val WHOLE_BAR: Long = 1920L

/** 四分音符。 */
internal const val QUARTER: Long = 480L

/** 八分音符。 */
internal const val EIGHTH: Long = 240L

internal const val PART_ID: String = "P1"

private val STANDARD_TUNING: Tuning = ModelTuning.Standard.toContractTuning(tuningId = "standard")

private val PITCH_STEPS: List<PitchStep> = listOf(
    PitchStep.C, PitchStep.C, PitchStep.D, PitchStep.D, PitchStep.E, PitchStep.F,
    PitchStep.F, PitchStep.G, PitchStep.G, PitchStep.A, PitchStep.A, PitchStep.B,
)

private val SHARP_PITCH_CLASSES: Set<Int> = setOf(1, 3, 6, 8, 10)

/**
 * 构造一个事件。`pitch_name/step/alter/octave` 从 [midi] 推导，保证内部自洽；
 * 测试不关心拼写时不用管它们。
 */
@Suppress("LongParameterList")
internal fun event(
    noteId: String,
    measureIndex: Int,
    voiceIndex: Int = 0,
    onset: Long = 0L,
    duration: Long = WHOLE_BAR,
    midi: Int = 64,
    rest: Boolean = false,
    grace: Boolean = false,
    tie: TieState? = null,
    slurIds: List<String> = emptyList(),
    stringId: Int? = null,
    fret: Int? = null,
    leftFinger: Int? = null,
    rightFinger: String? = null,
): Event {
    val sounding = !rest
    val pitchClass = ((midi % 12) + 12) % 12
    val alter = if (!sounding) null else if (pitchClass in SHARP_PITCH_CLASSES) 1 else 0
    return Event(
        note_id = noteId,
        measure_index = measureIndex,
        voice_index = voiceIndex,
        staff_index = 0,
        onset_tick = onset,
        duration_tick = if (grace) 0L else duration,
        pitch_midi = if (sounding) midi else null,
        pitch_name = if (sounding) Pitch(midi).fullName else null,
        step = if (sounding) PITCH_STEPS[pitchClass] else null,
        alter = alter,
        octave = if (sounding) midi / 12 - 1 else null,
        // 谱面自洽：有升降就必须写出对应的临时记号，否则 validate 会（正确地）报
        // ACCIDENTAL_REQUIRED。需要“缺记号”的用例请用 spelled() 显式构造。
        accidental_display = when (alter) {
            1 -> AccidentalDisplay.SHARP
            -1 -> AccidentalDisplay.FLAT
            else -> null
        },
        is_rest = rest,
        is_grace = grace,
        grace_steal_time = null,
        chord_id = null,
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

/** 十二个音名到半音数的偏移（C=0）。 */
private val STEP_SEMITONES: Map<PitchStep, Int> = mapOf(
    PitchStep.C to 0,
    PitchStep.D to 2,
    PitchStep.E to 4,
    PitchStep.F to 5,
    PitchStep.G to 7,
    PitchStep.A to 9,
    PitchStep.B to 11,
)

/** 书写音高 → MIDI：`12 * (octave + 1) + step + alter`。 */
internal fun midiOfSpelling(step: PitchStep, alter: Int, octave: Int): Int =
    12 * (octave + 1) + (STEP_SEMITONES[step] ?: 0) + alter

/**
 * 按**书写拼写**构造一个音：`step / alter / octave` 显式给出，`pitch_midi` 由它们推出。
 *
 * 变音作用域用例不能用 [event]（它按 MIDI 反推拼写、且默认没有临时记号），
 * 否则“写的是什么”和“听起来是什么”搅在一起，正好是 R6/R7 要分开的两件事。
 */
@Suppress("LongParameterList")
internal fun spelled(
    noteId: String,
    measureIndex: Int,
    step: PitchStep,
    octave: Int,
    alter: Int = 0,
    onset: Long = 0L,
    duration: Long = WHOLE_BAR,
    voiceIndex: Int = 0,
    staffIndex: Int = 0,
    display: AccidentalDisplay? = null,
    tie: TieState? = null,
    grace: Boolean = false,
    stringId: Int? = null,
    fret: Int? = null,
): Event {
    val midi = midiOfSpelling(step, alter, octave)
    return Event(
        note_id = noteId,
        measure_index = measureIndex,
        voice_index = voiceIndex,
        staff_index = staffIndex,
        onset_tick = onset,
        duration_tick = if (grace) 0L else duration,
        pitch_midi = midi,
        pitch_name = Pitch(midi).fullName,
        step = step,
        alter = alter,
        octave = octave,
        accidental_display = display,
        is_rest = false,
        is_grace = grace,
        grace_steal_time = null,
        chord_id = null,
        tie = tie,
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
        left_finger = null,
        right_finger = null,
        fingering_confidence = null,
        fingering_source = null,
        review_status = null,
    )
}

/** 一条调号声明。 */
internal fun keySignature(measureIndex: Int, fifths: Int, mode: KeyMode = KeyMode.MAJOR): KeySignature =
    KeySignature(measure_index = measureIndex, fifths = fifths, mode = mode)

internal fun tie(isStart: Boolean, isStop: Boolean, groupId: String): TieState =
    TieState(is_tie_start = isStart, is_tie_stop = isStop, tie_group_id = groupId)

internal fun jump(
    kind: JumpKind,
    from: Int,
    target: Int? = null,
    fine: Int? = null,
    coda: Int? = null,
): Jump = Jump(
    kind = kind,
    from_measure_index = from,
    target_measure_index = target,
    fine_measure_index = fine,
    coda_measure_index = coda,
)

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
        Voice(
            voice_index = voiceIndex,
            part_id = PART_ID,
            staff_index = 0,
            events = events,
        )
    },
)

/** 单声部小节。 */
internal fun monophonicMeasure(
    index: Int,
    vararg events: Event,
    duration: Long = WHOLE_BAR,
): Measure = measureOf(index, listOf(events.toList()), duration)

@Suppress("LongParameterList")
internal fun scoreOf(
    measures: List<Measure>,
    repeats: List<Repeat> = emptyList(),
    voltas: List<Volta> = emptyList(),
    jumps: List<Jump> = emptyList(),
    slurs: List<Slur> = emptyList(),
    keySignatures: List<KeySignature> = emptyList(),
    timeSignatures: List<TimeSignature> = listOf(TimeSignature(measure_index = 0, beats = 4, beat_type = 4)),
    ticksPerQuarter: Int = TPQ,
): Score = Score(
    version = CONTRACT_VERSION,
    score_id = "test-score",
    score_revision = 7L,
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
    playback_map = PlaybackStructure(repeats = repeats, voltas = voltas, jumps = jumps),
    slurs = slurs,
    tempo_map = emptyList(),
    key_signatures = keySignatures,
    time_signatures = timeSignatures,
    rehearsal_marks = emptyList(),
    revision_history = emptyList(),
    unparsed_nodes = emptyList(),
)

/** 谱面里的事件总数（H3 的分母）。 */
internal fun scoreEventCount(score: Score): Int =
    score.measures.sumOf { measure -> measure.voices.sumOf { voice -> voice.events.size } }

/**
 * 契约后置条件的公共断言：
 * - `linear_index` 0 起连续、唯一；
 * - `playback_map` 与 events 一一对应且同序；
 * - 绝对 onset 非降序；
 * - `pass_number >= 1`；
 * - `total_ticks >= 最后事件 onset + duration`；
 * - 展开事件数不超过 4× 谱面事件数。
 */
internal fun assertTimelineInvariants(timeline: LinearTimeline, score: Score) {
    assertEquals(score.score_revision, timeline.score_revision)
    assertEquals(timeline.events.size, timeline.playback_map.size, "playback_map 必须与 events 等长")

    timeline.events.forEachIndexed { index, linearEvent ->
        assertEquals(index, linearEvent.linear_index, "linear_index 必须 0 起连续")
        val entry = timeline.playback_map[index]
        assertEquals(index, entry.linear_index, "playback_map[$index].linear_index 必须连续")
        assertEquals(linearEvent.score_measure_index, entry.score_measure_index)
        assertEquals(linearEvent.pass_number, entry.pass_number)
        assertEquals(linearEvent.jump_reason, entry.jump_reason)
        assertEquals(linearEvent.note_id, linearEvent.source_event.note_id)
        assertTrue(linearEvent.pass_number >= 1, "pass_number 必须 >= 1")
        if (index > 0) {
            assertTrue(
                linearEvent.onset_tick >= timeline.events[index - 1].onset_tick,
                "events 必须按绝对 onset 非降序（$index）",
            )
        }
    }

    timeline.events.lastOrNull()?.let { last ->
        assertTrue(
            timeline.total_ticks >= last.onset_tick + last.duration_tick,
            "total_ticks=${timeline.total_ticks} 必须 >= 最后事件结束 ${last.onset_tick + last.duration_tick}",
        )
    }

    assertTrue(
        timeline.events.size <= scoreEventCount(score) * 4,
        "展开事件数 ${timeline.events.size} 不应超过 4×谱面事件数 ${scoreEventCount(score) * 4}",
    )
}

/** 展开后的 (小节, 遍数) 序列，测试里用来和人工计算逐项比对。 */
internal fun measurePassSequence(timeline: LinearTimeline): List<Pair<Int, Int>> =
    timeline.events.map { it.score_measure_index to it.pass_number }.distinct()

internal fun assertHasIssue(issues: List<Issue>, code: String) {
    assertTrue(issues.any { it.code == code }, "缺少 $code；实际 ${issues.map { it.code }}")
}

internal fun issuesWithCode(issues: List<Issue>, code: String): List<Issue> =
    issues.filter { it.code == code }

internal fun assertAllErrors(issues: List<Issue>) {
    issues.forEach { assertEquals(IssueSeverity.ERROR, it.severity, "期望 error：${it.code} ${it.message}") }
}

/** 一个 8 小节、每小节一个全音符的单声部谱（用于反复/跳转用例的骨架）。 */
internal fun eightBarSkeleton(): List<Measure> =
    (0..7).map { index ->
        monophonicMeasure(index, event("m$index", measureIndex = index, midi = 60 + index))
    }

internal fun singleVoiceFourBars(): List<Measure> =
    (0..3).map { index -> monophonicMeasure(index, event("m$index", measureIndex = index)) }
