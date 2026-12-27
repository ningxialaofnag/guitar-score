package com.guitarscore.core.fingering

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringWeights
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.KbHandle
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.MidiPitch
import com.guitarscore.contract.PlaybackMapEntry
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.TieState
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.WeightTable

/**
 * 契约层测试夹具：手工搭 `LinearTimeline`（不依赖 `core/semantic`，A1 模块不能依赖它）。
 *
 * 所有 onset/duration 用 tick；默认 `ticks_per_quarter = 480`，时间轴对象本身**不带**
 * 这个信息（契约缺口），由 `FingeringSolverSettings.defaultTicksPerQuarter` 给默认值。
 */
internal object ContractTimelineFixture {

    const val TPQ: Int = 480

    /** 标准定弦的 6 根弦空弦 MIDI（1..6，细→粗）。 */
    val OPEN_MIDI: Map<Int, Int> = mapOf(1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40)

    fun standardTuning(): Tuning = Tuning(
        version = CONTRACT_VERSION,
        tuning_id = "standard",
        name = "Standard E",
        strings = (1..6).map { stringId ->
            StringTuning(
                string_id = stringId,
                open_pitch_midi = OPEN_MIDI.getValue(stringId),
                open_pitch_name = "s$stringId",
                open_string_label = "$stringId 弦",
            )
        },
    )

    /**
     * 一个音符事件。
     *
     * @param tieStart/tieStop 延音状态；两者都 false 表示没有延音。
     * @param slurIds 连音线引用（同一条线共享 id）。
     * @param existingFingering 已有指法（用于测锁定）。
     * @param existingRightFinger 导入谱里已有的右手手指（T-0204 测 H4 的右手锁）。
     * @param techniques 演奏法；需要揉弦（H-15）的测试传 `Techniques(vibrato = …)`。
     */
    fun note(
        noteId: String,
        measureIndex: Int,
        onsetTick: Long,
        durationTick: Long,
        midi: Int?,
        voiceIndex: Int = 0,
        isRest: Boolean = false,
        tieStart: Boolean = false,
        tieStop: Boolean = false,
        slurIds: List<String> = emptyList(),
        existingFingering: Triple<Int, Int, Int?>? = null,
        existingRightFinger: String? = null,
        techniques: Techniques? = null,
    ): Event = Event(
        note_id = noteId,
        measure_index = measureIndex,
        voice_index = voiceIndex,
        staff_index = 0,
        onset_tick = onsetTick,
        duration_tick = durationTick,
        pitch_midi = midi,
        pitch_name = null,
        step = null,
        alter = null,
        octave = null,
        accidental_display = null,
        is_rest = isRest,
        is_grace = false,
        grace_steal_time = null,
        chord_id = null,
        tie = if (tieStart || tieStop) {
            TieState(
                is_tie_start = tieStart,
                is_tie_stop = tieStop,
                tie_group_id = "tie-$noteId",
            )
        } else {
            null
        },
        slur_ids = slurIds,
        articulations = emptyList(),
        ornaments = emptyList(),
        techniques = techniques,
        dynamics = null,
        velocity = null,
        stem_direction = null,
        beam_group_id = null,
        string_id = existingFingering?.first,
        fret = existingFingering?.second,
        left_finger = existingFingering?.third,
        right_finger = existingRightFinger,
        fingering_confidence = null,
        fingering_source = null,
        review_status = null,
    )

    /**
     * 把一组事件按顺序展开成时间轴（`linear_index == 下标`）。
     *
     * @param slurKinds 起点事件的 `slur_id → 种类`，键是 note_id。终点不给。
     *   不传就等于旧时间轴（`slur_kinds` 全空），求解器按 LEGATO 回退。
     */
    fun timeline(
        events: List<Event>,
        revision: Long = 1L,
        slurKinds: Map<String, Map<String, SlurKind>> = emptyMap(),
    ): LinearTimeline {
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
                slur_kinds = slurKinds[event.note_id] ?: emptyMap(),
            )
        }
        val playback = linear.map { event ->
            PlaybackMapEntry(
                linear_index = event.linear_index,
                score_measure_index = event.score_measure_index,
                pass_number = 1,
                jump_reason = JumpReason.NORMAL,
            )
        }
        val totalTicks = linear.maxOfOrNull { it.onset_tick + it.duration_tick } ?: 0L
        return LinearTimeline(
            version = CONTRACT_VERSION,
            score_revision = revision,
            events = linear,
            playback_map = playback,
            total_ticks = totalTicks,
        )
    }

    /**
     * 造一首「每小节 4 个四分音符、共 [measures] 小节」的分解和弦练习：
     * 5 弦 3 品（C3）、3 弦 0 品（G3）、2 弦 1 品（C4）、1 弦 0 品（E4）。
     */
    fun arpeggioTimeline(
        measures: Int,
        revision: Long = 1L,
        existingFingering: Map<String, Triple<Int, Int, Int?>> = emptyMap(),
    ): LinearTimeline {
        val midis = intArrayOf(48, 55, 60, 64)
        val events = ArrayList<Event>(measures * 4)
        var index = 0
        for (measure in 0 until measures) {
            for (beat in 0 until 4) {
                val noteId = "n1-$measure-${beat + 1}"
                events += note(
                    noteId = noteId,
                    measureIndex = measure,
                    onsetTick = measure * 4L * TPQ + beat * TPQ,
                    durationTick = TPQ.toLong(),
                    midi = midis[(measure + beat) % midis.size],
                    existingFingering = existingFingering[noteId],
                )
                index++
            }
        }
        check(index == measures * 4)
        return timeline(events, revision)
    }
}

/** 契约 `KbHandle` 的测试实现：标准定弦 + 内置默认权重。 */
internal class FakeKbHandle(
    private val weightsOverride: FingeringWeights? = null,
) : KbHandle {

    override val requested_version: String = ""
    override val effective_version: String = "1.0.0"
    override val is_fallback: Boolean = false
    override val fallback_reason: String? = null

    override fun tuning(id: String): Tuning = ContractTimelineFixture.standardTuning()

    override fun fretPitch(stringId: Int, fret: Int): MidiPitch =
        ContractTimelineFixture.OPEN_MIDI.getValue(stringId) + fret

    override fun weights(version: String): WeightTable = WeightTable(
        version = "1.0.0",
        min_engine_version = "1.0.0",
        weights = weightsOverride ?: FingeringWeights(
            move = 0.18,
            stretch = 0.28,
            hold = 0.12,
            melody = 0.12,
            righthand = 0.0,
            barre = 0.18,
            position = 0.12,
        ),
        is_fallback = false,
        fallback_reason = null,
    )
}
