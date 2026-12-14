package com.guitarscore.core.audio

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.JumpReason
import com.guitarscore.contract.LinearEvent
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.PlaybackMapEntry
import kotlin.math.pow

/**
 * T-0504 的测试夹具：手工搭 `LinearTimeline` 与「一次演奏」。
 *
 * 为什么不复用 `core/semantic` 的展开器：`core/audio` 不依赖它（依赖方向由 G0 守），
 * 而且校准器的测试需要**精确控制 tick 与实测秒**，让「一处错音/漏音」是可数的。
 * 全部用 480 tick/四分音符、每小节 4 个四分音符（4/4）。
 */
internal object CalibFixtures {

    const val TPQ = 480

    /** 120 BPM @ 480 TPQ：一个四分音符 0.5 s。 */
    const val SECONDS_PER_TICK_120_BPM: Double = 1.0 / 960.0

    fun event(
        noteId: String,
        measureIndex: Int,
        onsetTick: Long,
        durationTick: Long = TPQ.toLong(),
        midi: Int?,
        voiceIndex: Int = 0,
        isRest: Boolean = false,
        isGrace: Boolean = false,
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
        is_grace = isGrace,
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

    /** 连续 [count] 个四分音符，从 C4 起每音 +1 个半音；每小节 4 个。 */
    fun scaleTimeline(count: Int, startMidi: Int = 60, revision: Long = 7L): LinearTimeline {
        val events = (0 until count).map { index ->
            event(
                noteId = "n$index",
                measureIndex = index / 4,
                onsetTick = index.toLong() * TPQ,
                midi = startMidi + index,
            )
        }
        return timeline(events, revision)
    }

    /**
     * 和弦时间轴：每小节 2 拍，每拍是一个 [chordSizes] 指定的和弦（同 tick 多音）。
     * 用来验证「一次拨弦 = 一组」以及和弦里没听到的音如何判定。
     */
    fun chordTimeline(chordSizes: List<Int>, baseMeasure: Int = 0): LinearTimeline {
        val events = ArrayList<Event>()
        var tick = 0L
        chordSizes.forEachIndexed { index, size ->
            repeat(size) { voice ->
                events.add(
                    event(
                        noteId = "c$index-v$voice",
                        measureIndex = baseMeasure + index / 2,
                        onsetTick = tick,
                        midi = 60 + index * 3 + voice,
                    ),
                )
            }
            tick += TPQ * 2
        }
        return timeline(events)
    }

    fun timeline(events: List<Event>, revision: Long = 7L): LinearTimeline {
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

    fun onset(seconds: Double, id: String = "o-$seconds", confidence: Double = 0.92): OnsetEvent =
        OnsetEvent(
            onset_id = id,
            time_seconds = seconds,
            confidence = confidence,
            strength = 0.8,
            frame_index = (seconds * 100).toLong(),
        )

    fun pitch(
        seconds: Double,
        midi: Int,
        confidence: Double = 0.99,
        cents: Double = 0.0,
        detected: Boolean = true,
    ): PitchResult = PitchResult(
        detected = detected,
        midi_pitch = if (detected) midi else null,
        frequency_hz = if (detected) 440.0 * 2.0.pow((midi - 69) / 12.0) else null,
        cents_offset = if (detected) cents else null,
        confidence = if (detected) confidence else 0.0,
        time_seconds = seconds,
        algorithm = "test/stub",
    )

    /** 逐音脚本：把「哪一拍、什么时候、音高多少」写成可读的一段演奏。 */
    class Performance(val secondsPerTick: Double = SECONDS_PER_TICK_120_BPM) {
        val onsets = ArrayList<OnsetEvent>()
        val pitches = ArrayList<PitchResult>()

        /** 按谱面事件的下标演奏：时间 = tick × 秒/tick + [offsetSeconds]。 */
        fun playEvent(
            timeline: LinearTimeline,
            index: Int,
            midi: Int? = null,
            offsetSeconds: Double = 0.0,
            onsetConfidence: Double = 0.92,
            pitchConfidence: Double = 0.99,
            cents: Double = 0.0,
            detected: Boolean = true,
        ) {
            val event = timeline.events[index]
            val seconds = event.onset_tick * secondsPerTick + offsetSeconds
            onsets.add(onset(seconds, id = "o$index", confidence = onsetConfidence))
            val pitchMidi = midi ?: event.pitch_midi ?: return
            pitches.add(pitch(seconds, pitchMidi, confidence = pitchConfidence, cents = cents, detected = detected))
        }

        fun extra(atSeconds: Double, midi: Int, onsetConfidence: Double = 0.92, pitchConfidence: Double = 0.99) {
            onsets.add(onset(atSeconds, id = "x-${onsets.size}", confidence = onsetConfidence))
            pitches.add(pitch(atSeconds, midi, confidence = pitchConfidence))
        }
    }

    fun fixedClock(startMillis: Long = 1_767_000_000_000L, stepMillis: Long = 1_000L): CalibratorClock {
        var now = startMillis
        return CalibratorClock {
            val value = now
            now += stepMillis
            value
        }
    }
}
