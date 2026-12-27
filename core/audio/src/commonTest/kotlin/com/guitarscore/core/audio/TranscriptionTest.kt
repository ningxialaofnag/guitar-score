package com.guitarscore.core.audio

import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.ReviewStatus
import com.guitarscore.contract.TieState
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0506 转谱出口的用例。
 *
 * 全部用合成的时间戳，不碰麦克风：这一层要保证的是「量化与拆延音线不出错」，
 * 检测精度是 T-0502/T-0503 的事，混在一起测会分不清是谁错。
 */
class TranscriptionTest {

    private fun quarterNotes(count: Int, bpm: Double = 120.0, startMidi: Int = 64): List<HeardNote> {
        val beat = 60.0 / bpm
        return List(count) { index ->
            HeardNote(timeSeconds = index * beat, midiPitch = startMidi + (index % 5))
        }
    }

    private fun notes(
        vararg entries: Triple<Double, Int, Double>,
    ): List<HeardNote> = entries.map { (time, midi, confidence) ->
        HeardNote(timeSeconds = time, midiPitch = midi, confidence = confidence)
    }

    private fun allEvents(score: com.guitarscore.contract.Score): List<com.guitarscore.contract.Event> =
        score.measures.flatMap { it.voices.flatMap { voice -> voice.events } }

    @Test
    fun `四分音符在 120 拍时精确落在网格上`() {
        val result = ScoreTranscriber.transcribe(quarterNotes(4), TranscriptionConfig(bpm = 120.0))
        val events = allEvents(result.score)

        assertEquals(4, events.size)
        assertEquals(listOf(0L, 480L, 960L, 1440L), events.map { it.onset_tick })
        assertEquals(listOf<Long>(480, 480, 480, 480), events.map { it.duration_tick })
        assertEquals(0.0, result.report.maxSnapErrorMs)
        assertEquals(0.0, result.report.meanSnapErrorMs)
        assertEquals(1, result.report.measures)
        assertFalse(result.report.needsReview, "完全落在网格上的四分音符不该要求校对")
        assertEquals(1, result.score.tempo_map.size)
    }

    @Test
    fun `八分音符在 120 拍时是四分之一网格步进`() {
        // 每 0.25 s 一个音 = 120 BPM 的八分音符；估拍速后网格仍是十六分，两格一个音。
        val events = allEvents(
            ScoreTranscriber.transcribe(quarterNotes(4, bpm = 240.0)).score,
        ).map { it.onset_tick }

        assertEquals(listOf(0L, 240L, 480L, 720L), events)
    }

    @Test
    fun `拍速取起音间隔中位数`() {
        // 0.6 s 一个音 → 100 BPM。
        val result = ScoreTranscriber.transcribe(quarterNotes(4, bpm = 100.0))
        assertEquals(TempoSource.ESTIMATED, result.report.tempoSource)
        assertEquals(100.0, result.report.bpm, 1e-9)
        assertEquals(100.0, result.score.tempo_map.single().bpm, 1e-9)
    }

    @Test
    fun `拍速折返到 60 到 160 之间`() {
        // 0.25 s 一个音 = 240 BPM，折一半回来变成 120 BPM 的八分音符。
        val result = ScoreTranscriber.transcribe(quarterNotes(4, bpm = 240.0))
        assertEquals(120.0, result.report.bpm, 1e-9)
    }

    @Test
    fun `单音估不出拍速时用兜底值`() {
        val result = ScoreTranscriber.transcribe(
            listOf(HeardNote(timeSeconds = 3.0, midiPitch = 64)),
            TranscriptionConfig(fallbackBpm = 100.0),
        )
        assertEquals(TempoSource.FALLBACK, result.report.tempoSource)
        assertEquals(100.0, result.score.tempo_map.single().bpm, 1e-9)
        // 结尾音默认一拍；第一个音就落在 0（起音之前的静音不写进谱面）。
        val event = allEvents(result.score).single()
        assertEquals(0L, event.onset_tick)
        assertEquals(480L, event.duration_tick)
    }

    @Test
    fun `同一网格上的两个音写成和弦`() {
        val result = ScoreTranscriber.transcribe(
            notes(Triple(0.0, 64, 0.9), Triple(0.02, 67, 0.9), Triple(0.5, 60, 0.9)),
            TranscriptionConfig(bpm = 120.0),
        )
        val events = allEvents(result.score).sortedBy { it.note_id }
        assertEquals(3, events.size)
        assertEquals(1, result.report.chordOnsets)
        assertTrue(result.report.needsReview)
        assertTrue(result.report.reviewReasons.any { it.contains("同时发声") })

        val first = events[0]
        val second = events[1]
        assertEquals(first.onset_tick, second.onset_tick)
        assertNull(first.chord_id, "和弦第一个音不标记 chord_id")
        assertEquals(first.note_id, second.chord_id, "和弦其余音指向第一个音的 note_id")
    }

    @Test
    fun `跨小节的长音拆成延音线起止两段`() {
        val result = ScoreTranscriber.transcribe(
            notes(
                Triple(0.0, 64, 1.0),
                Triple(2.5, 65, 1.0),
                Triple(2.6, 66, 1.0),
            ),
            TranscriptionConfig(bpm = 120.0),
        )
        val score = result.score
        assertEquals(2, score.measures.size)

        val first = score.measures[0].voices.single().events.single()
        assertEquals(0L, first.onset_tick)
        assertEquals(1920L, first.duration_tick)
        val firstTie = assertNotNull(first.tie)
        assertTrue(firstTie.is_tie_start)
        assertFalse(firstTie.is_tie_stop)

        val secondMeasure = score.measures[1].voices.single().events
        val stop = secondMeasure.first { it.pitch_midi == 64 }
        assertEquals(0L, stop.onset_tick)
        assertEquals(480L, stop.duration_tick)
        val stopTie = assertNotNull(stop.tie)
        assertTrue(stopTie.is_tie_stop)
        assertFalse(stopTie.is_tie_start)
        assertEquals(firstTie.tie_group_id, stopTie.tie_group_id)
        // F-03：延音终点不挂右手手指。
        assertNull(stop.right_finger)
    }

    @Test
    fun `延音线起点与终点各只有一个标记`() {
        val result = ScoreTranscriber.transcribe(
            notes(Triple(0.0, 64, 1.0), Triple(2.5, 65, 1.0), Triple(2.6, 66, 1.0)),
            TranscriptionConfig(bpm = 120.0),
        )
        val ties: List<TieState> = allEvents(result.score).mapNotNull { it.tie }
        assertEquals(2, ties.size)
        assertEquals(1, ties.count { it.is_tie_start && !it.is_tie_stop })
        assertEquals(1, ties.count { it.is_tie_stop && !it.is_tie_start })
    }

    @Test
    fun `单个小节内不写延音线`() {
        val result = ScoreTranscriber.transcribe(quarterNotes(3), TranscriptionConfig(bpm = 120.0))
        assertTrue(allEvents(result.score).all { it.tie == null })
    }

    @Test
    fun `低置信度的音被丢掉并记进报告`() {
        val result = ScoreTranscriber.transcribe(
            notes(Triple(0.0, 64, 0.9), Triple(0.5, 65, 0.1), Triple(1.0, 66, 0.9)),
            TranscriptionConfig(bpm = 120.0),
        )
        assertEquals(2, allEvents(result.score).size)
        assertEquals(1, result.report.dropped.size)
        assertEquals(DroppedReason.LOW_CONFIDENCE, result.report.dropped.single().reason)
        assertEquals(1, result.report.dropped.single().index)
        assertTrue(result.report.needsReview)
    }

    @Test
    fun `时间戳为负的音被丢掉`() {
        val result = ScoreTranscriber.transcribe(
            notes(Triple(-1.0, 64, 0.9), Triple(0.0, 65, 0.9), Triple(0.5, 66, 0.9)),
            TranscriptionConfig(bpm = 120.0),
        )
        assertEquals(2, allEvents(result.score).size)
        assertEquals(DroppedReason.NEGATIVE_TIME, result.report.dropped.single().reason)
    }

    @Test
    fun `同一时刻重复的同一个音高只留一个`() {
        val result = ScoreTranscriber.transcribe(
            notes(Triple(0.0, 64, 0.9), Triple(0.005, 64, 0.9), Triple(0.5, 65, 0.9)),
            TranscriptionConfig(bpm = 120.0),
        )
        assertEquals(2, allEvents(result.score).size)
        assertEquals(DroppedReason.DUPLICATE_PITCH, result.report.dropped.single().reason)
        assertEquals(0, result.report.chordOnsets, "重复同音不算和弦")
    }

    @Test
    fun `升号音写成 C 大调的临时升号`() {
        val result = ScoreTranscriber.transcribe(
            notes(Triple(0.0, 61, 1.0), Triple(0.5, 64, 1.0)),
            TranscriptionConfig(bpm = 120.0),
        )
        val events = allEvents(result.score)
        val cSharp = events.first { it.pitch_midi == 61 }
        assertEquals("C#4", cSharp.pitch_name)
        assertEquals(1, cSharp.alter)
        assertEquals(4, cSharp.octave)
        assertEquals("C", cSharp.step?.wire)
        assertEquals(com.guitarscore.contract.AccidentalDisplay.SHARP, cSharp.accidental_display)

        val e = events.first { it.pitch_midi == 64 }
        assertEquals("E4", e.pitch_name)
        assertEquals(0, e.alter)
        assertNull(e.accidental_display, "自然音不写临时记号")
    }

    @Test
    fun `产出是单声部且指法留空`() {
        val result = ScoreTranscriber.transcribe(quarterNotes(5), TranscriptionConfig(bpm = 120.0))
        val score = result.score
        assertEquals(1, score.parts.size)
        assertEquals("P1", score.parts.single().part_id)
        assertEquals(1, score.parts.single().staff_count)
        val voices = score.measures.flatMap { it.voices }
        assertTrue(voices.all { it.voice_index == 0 && it.staff_index == 0 && it.part_id == "P1" })
        val events = allEvents(score)
        assertTrue(events.all { it.string_id == null && it.fret == null && it.left_finger == null })
        assertTrue(events.all { it.right_finger == null })
        assertTrue(events.all { it.fingering_source == null })
        assertTrue(events.all { !it.is_rest })
        // 算法产出的音一律标「待校对」，别让界面当成作者确认过的谱面。
        assertTrue(events.all { it.review_status == ReviewStatus.PENDING })
    }

    @Test
    fun `小节数按最后一个音决定`() {
        val result = ScoreTranscriber.transcribe(quarterNotes(9), TranscriptionConfig(bpm = 120.0))
        // 9 个四分音符 = 4.5 拍：前两个小节满，第三个只有第一拍。
        assertEquals(3, result.report.measures)
        assertEquals(3, result.score.measures.size)
        assertEquals(listOf(0L, 1920L, 3840L), result.score.measures.map { it.start_tick })
        assertEquals(listOf(0, 1, 2), result.score.measures.map { it.measure_index })
        assertEquals(listOf("1", "2", "3"), result.score.measures.map { it.number })
        assertEquals(9, allEvents(result.score).size)
    }

    @Test
    fun `音高与节奏都不变时输出完全确定`() {
        val config = TranscriptionConfig(bpm = 90.0)
        val first = ScoreTranscriber.transcribe(quarterNotes(6, bpm = 90.0), config)
        val second = ScoreTranscriber.transcribe(quarterNotes(6, bpm = 90.0), config)
        assertEquals(first.score, second.score)
        assertEquals(first.report, second.report)
    }

    @Test
    fun `空输入拒绝转谱`() {
        assertFailsWith<IllegalArgumentException> { ScoreTranscriber.transcribe(emptyList()) }
    }

    @Test
    fun `全部音被丢掉时明确拒绝`() {
        assertFailsWith<IllegalArgumentException> {
            ScoreTranscriber.transcribe(notes(Triple(0.0, 64, 0.01), Triple(0.5, 65, 0.02)))
        }
    }

    @Test
    fun `网格必须整除每拍 tick 数`() {
        assertFailsWith<IllegalArgumentException> {
            TranscriptionConfig(ticksPerQuarter = 480, gridDivision = 7)
        }
    }

    @Test
    fun `检测结果配对成听到的音`() {
        val onsets = listOf(
            onset(0.0, 0.9),
            onset(0.5, 0.8),
            // 这条起音后面没有可用音高：不产出音符，也不猜一个音。
            onset(1.0, 0.9),
        )
        val pitches = listOf(
            pitch(0.03, 64, 0.8),
            pitch(0.53, 65, 0.95),
            PitchResult(
                detected = false,
                midi_pitch = null,
                frequency_hz = null,
                cents_offset = null,
                confidence = 0.1,
                time_seconds = 1.03,
                algorithm = "test",
            ),
        )
        val paired = ScoreTranscriber.pairDetections(onsets, pitches)
        assertEquals(2, paired.size)
        assertEquals(64, paired[0].midiPitch)
        assertEquals(0.8, paired[0].confidence, 1e-9, "起音与音高各有一个置信度，取小的")
        assertEquals(65, paired[1].midiPitch)
        assertEquals(0.8, paired[1].confidence, 1e-9)
        assertTrue(abs(paired[1].timeSeconds - 0.5) < 1e-9)
    }

    private fun onset(time: Double, confidence: Double) = OnsetEvent(
        onset_id = "o$time",
        time_seconds = time,
        confidence = confidence,
        strength = 1.0,
        frame_index = (time * 172).toLong(),
    )

    private fun pitch(time: Double, midi: Int, confidence: Double) = PitchResult(
        detected = true,
        midi_pitch = midi,
        frequency_hz = 440.0 * 2.0.pow((midi - 69) / 12.0),
        cents_offset = 0.0,
        confidence = confidence,
        time_seconds = time,
        algorithm = "test",
    )
}
