package com.guitarscore.core.audio

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.Event
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.OnsetEvent
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchResult
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TieState
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.Voice
import com.guitarscore.contract.ReviewStatus
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.core.model.Pitch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/*
 * T-0506 转谱出口（单声部）：一次演奏 → 可编辑 [Score]。
 *
 * 输入是「听到的音」而不是 PCM：起音 + 音高由 T-0502/T-0503 产出，本文件只做
 * 「把时间轴上的散点整理成乐谱」这一段——量化、时值、跨小节拆延音线、固定拍号/调号。
 * 因此它可以完全离线、确定性地测试，不依赖麦克风。
 *
 * ## 为什么输出单声部
 *
 * 产品口径（docs/product.md 阶段 4）是「单声部可用；复调需显式提示需校对」。
 * 同一时刻的多个音写成和弦（仍是一个声部），并让 [TranscriptionReport.needsReview]
 * 为 true——不假装复调已经解决。
 */

/** 输入：一次演奏里听到的一个音。时间用绝对秒（与 [OnsetEvent.time_seconds] 同一时基）。 */
data class HeardNote(
    val timeSeconds: Double,
    val midiPitch: Int,
    val confidence: Double = 1.0,
) {
    init {
        require(midiPitch in 0..127) { "MIDI 音高必须在 0..127，实际 $midiPitch" }
        require(confidence in 0.0..1.0) { "置信度必须在 0..1，实际 $confidence" }
    }
}

/** 被丢弃的音及原因。丢音必须能被看见，不静默。 */
enum class DroppedReason(val note: String) {
    /** 置信度低于 [TranscriptionConfig.minConfidence]，判不出音高。 */
    LOW_CONFIDENCE("置信度过低（判不出音高）"),

    /** 时间戳为负（采集时间轴异常）。 */
    NEGATIVE_TIME("时间戳为负"),

    /** 同一和弦里重复出现的同一个音高（同一次拨弦的重复检测）。 */
    DUPLICATE_PITCH("同一时刻的重复同音"),
}

data class DroppedNote(val index: Int, val reason: DroppedReason, val note: HeardNote)

/** 拍速从哪里来。 */
enum class TempoSource(val note: String) {
    /** 调用方给的（对齐练习时谱面自带速度）。 */
    PROVIDED("调用方给定"),

    /** 从音与音的间隔中位数估的（「一拍一个音」读法）。 */
    ESTIMATED("按起音间隔中位数估算"),

    /** 音太少估不了，退回默认拍速。 */
    FALLBACK("音太少，用默认拍速"),
}

data class TranscriptionConfig(
    val ticksPerQuarter: Int = 480,
    val beatsPerMeasure: Int = 4,
    val beatType: Int = 4,
    /**
     * 量化网格：把一个四分音符分成几份（4 = 十六分音符）。
     * 网格越细越不容易丢节奏，但也会把颤音/揉弦的抖动写成十六、三十二分音符。
     */
    val gridDivision: Int = 4,
    /** 相邻两个音之间最少间隔几个网格（防止两个音被压到同一 tick）。 */
    val minGridSteps: Int = 1,
    /** 结尾音没有「下一个音」可参照时用几拍。 */
    val tailBeats: Double = 1.0,
    /** 低于这个置信度的音直接丢掉并记入 [TranscriptionReport.dropped]。 */
    val minConfidence: Double = 0.30,
    /** 指定拍速；null 表示从起音间隔估。 */
    val bpm: Double? = null,
    /** 估不出拍速时的兜底值。 */
    val fallbackBpm: Double = 100.0,
    val title: String? = null,
    val scoreId: String = "transcription",
) {
    init {
        require(ticksPerQuarter > 0) { "ticksPerQuarter 必须 > 0" }
        require(ticksPerQuarter % gridDivision == 0) {
            "gridDivision 必须整除 ticksPerQuarter（$gridDivision 不整除 $ticksPerQuarter）"
        }
        require(gridDivision in 1..64) { "gridDivision 必须在 1..64，实际 $gridDivision" }
        require(minGridSteps >= 1) { "minGridSteps 至少 1" }
        require(beatsPerMeasure in 1..32 && beatType in 1..32) { "拍号不合法" }
        require(tailBeats > 0.0) { "tailBeats 必须 > 0" }
        require(bpm == null || bpm in 20.0..400.0) { "bpm 必须在 20..400，实际 $bpm" }
    }
}

/** 逐音统计。全部是「实际算出来的」，不是估计。 */
data class TranscriptionReport(
    val acceptedNotes: Int,
    val dropped: List<DroppedNote>,
    /** 同一网格位置上有多个音的次数（和弦/复调）。 */
    val chordOnsets: Int,
    val bpm: Double,
    val tempoSource: TempoSource,
    /** 每个音被吸附到网格的平均/最大偏差（毫秒）；0 表示完全落在网格上。 */
    val meanSnapErrorMs: Double,
    val maxSnapErrorMs: Double,
    /** 写进谱面的事件数（跨小节拆开的延音段分开计）。 */
    val writtenEvents: Int,
    val measures: Int,
    /** 是否需要人工校对；[reviewReasons] 说明为什么。 */
    val needsReview: Boolean,
    val reviewReasons: List<String>,
)

data class TranscriptionResult(val score: Score, val report: TranscriptionReport)

/**
 * 演奏 → 单声部可编辑谱面。
 *
 * 步骤：丢低置信度音 → 估拍速 → 起音吸附到网格 → 时值取到下一个起音的间隔
 * → 跨小节拆延音线 → 拼 [Score]。
 *
 * 刻意不做的事（都在 `docs/handoff/transcription.md` 里写了缺口）：
 * - 不检测断音：时值一律「到下一个起音」，所以消音/休止不会出现在谱面上；
 * - 不猜调号：一律 C 大调 + 升号拼写（`fifths = 0`），升降号靠临时记号；
 * - 不求解指法：`string_id/fret/left_finger/right_finger` 全为 null，指法交给 A1 求解器；
 * - 不写符尾分组/力度/演奏法。
 */
object ScoreTranscriber {

    /** 网格偏差超过网格长度这个比例就提示「节奏没落在网格上」。 */
    private const val SNAP_WARN_RATIO: Double = 0.12

    fun transcribe(
        notes: List<HeardNote>,
        config: TranscriptionConfig = TranscriptionConfig(),
    ): TranscriptionResult {
        require(notes.isNotEmpty()) { "没有听到任何音，无法转谱" }

        val dropped = mutableListOf<DroppedNote>()
        val accepted = mutableListOf<Pair<Int, HeardNote>>()
        notes.forEachIndexed { index, note ->
            when {
                note.timeSeconds < 0.0 -> dropped += DroppedNote(index, DroppedReason.NEGATIVE_TIME, note)
                note.confidence < config.minConfidence ->
                    dropped += DroppedNote(index, DroppedReason.LOW_CONFIDENCE, note)
                else -> accepted += index to note
            }
        }
        require(accepted.isNotEmpty()) {
            "全部 ${notes.size} 个音都低于置信度门限或时间戳异常，无法转谱"
        }

        val orderedWithIndex = accepted.sortedWith(
            compareBy({ it.second.timeSeconds }, { it.second.midiPitch }),
        )
        val ordered = orderedWithIndex.map { it.second }
        val origin = ordered.first().timeSeconds

        val (bpm, tempoSource) = resolveTempo(ordered, config)
        val gridTicks = config.ticksPerQuarter / config.gridDivision
        val gridSeconds = 60.0 / bpm / config.gridDivision
        val measureTicks = measureTicks(config)

        // ── 吸附到网格，并按网格位置分组（同组 = 和弦） ────────────────────
        val rawSteps = LongArray(ordered.size) { index ->
            ((ordered[index].timeSeconds - origin) / gridSeconds).roundToLong().coerceAtLeast(0L)
        }
        var meanError = 0.0
        var maxError = 0.0
        ordered.forEachIndexed { index, note ->
            val snapped = rawSteps[index] * gridSeconds
            val errorMs = abs(snapped - (note.timeSeconds - origin)) * 1000.0
            meanError += errorMs
            if (errorMs > maxError) maxError = errorMs
        }
        meanError /= ordered.size

        // rawSteps 已按时间排序 → 非降序；同一步长的音是一组（和弦）。
        // 同一步长上重复出现的同一个音高是重复检测（一次拨弦被算成两个音），只留一个。
        val groups = mutableListOf<MutableList<Int>>()
        for (index in ordered.indices) {
            val last = groups.lastOrNull()
            if (last != null && rawSteps[index] == rawSteps[last.first()]) {
                if (last.any { ordered[it].midiPitch == ordered[index].midiPitch }) {
                    dropped += DroppedNote(
                        orderedWithIndex[index].first,
                        DroppedReason.DUPLICATE_PITCH,
                        ordered[index],
                    )
                    continue
                }
                last += index
            } else {
                groups += mutableListOf(index)
            }
        }

        // 组与组之间至少隔 minGridSteps：短于网格的相邻音不能被写成同一 tick。
        val slotSteps = LongArray(groups.size)
        var previous = -config.minGridSteps.toLong()
        groups.forEachIndexed { slot, members ->
            var step = rawSteps[members.first()]
            if (step < previous + config.minGridSteps) step = previous + config.minGridSteps
            slotSteps[slot] = step
            previous = step
        }

        // ── 时值：到下一个起音的间隔（最后一组参照前面时值的中位数）──
        val slotDurations = LongArray(groups.size)
        for (slot in groups.indices) {
            slotDurations[slot] = if (slot + 1 < groups.size) {
                slotSteps[slot + 1] - slotSteps[slot]
            } else {
                val earlier = slotDurations.take(slot).filter { it > 0 }
                val fallback = medianOf(earlier) ?: (config.tailBeats * config.gridDivision).roundToLong()
                max(config.minGridSteps.toLong(), fallback)
            }
        }

        // ── 拼事件：跨小节拆延音线，同组写成和弦 ─────────────────────────
        val eventsByMeasure = HashMap<Int, MutableList<Event>>()
        var written = 0
        groups.forEachIndexed { slot, members ->
            val startTick = slotSteps[slot] * gridTicks
            val endTick = startTick + slotDurations[slot] * gridTicks
            val segments = splitByBarline(startTick, endTick, measureTicks)
            // 同一时刻出现多个音才算和弦；单音不设 chord_id（导出器把它当普通音符）。
            val group = members.map { ordered[it] }
            val perSegmentChordFirst = HashMap<Int, String>()
            segments.forEachIndexed { segmentIndex, segment ->
                val isFirstSegment = segmentIndex == 0
                val isLastSegment = segmentIndex == segments.lastIndex
                val tied = segments.size > 1
                val tie = if (!tied) {
                    null
                } else {
                    TieState(
                        is_tie_start = !isLastSegment,
                        is_tie_stop = !isFirstSegment,
                        tie_group_id = "tie-$slot",
                    )
                }
                group.forEachIndexed { memberIndex, note ->
                    val noteId = "n1-${segment.measureIndex}-${eventsByMeasure[segment.measureIndex].orEmpty().size + 1}"
                    val chordFirst = perSegmentChordFirst.getOrPut(segment.measureIndex) { noteId }
                    val chordId = if (memberIndex == 0) null else chordFirst
                    val pitch = Pitch(note.midiPitch)
                    val isSharp = SHARP_PITCH_CLASSES.contains(pitch.pitchClass)
                    val event = Event(
                        note_id = noteId,
                        measure_index = segment.measureIndex,
                        voice_index = 0,
                        staff_index = 0,
                        onset_tick = segment.onsetTick - segment.measureIndex.toLong() * measureTicks,
                        duration_tick = segment.durationTick,
                        pitch_midi = note.midiPitch,
                        pitch_name = pitch.fullName,
                        step = PitchStep.valueOf(pitch.letter),
                        alter = if (isSharp) 1 else 0,
                        octave = pitch.octave,
                        // 转谱统一用升号拼写；同小节里同一个变化音可能重复显示，
                        // 这是刻意的取舍：宁多写一次记号，也不把音写错（校对时删掉多余记号）。
                        accidental_display = if (isSharp) AccidentalDisplay.SHARP else null,
                        is_rest = false,
                        is_grace = false,
                        grace_steal_time = null,
                        chord_id = chordId,
                        tie = tie,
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
                        review_status = ReviewStatus.PENDING,
                    )
                    eventsByMeasure.getOrPut(segment.measureIndex) { mutableListOf() } += event
                    written++
                }
            }
        }

        val measureCount = (eventsByMeasure.keys.maxOrNull() ?: 0) + 1
        val measures = (0 until measureCount).map { index ->
            Measure(
                measure_index = index,
                number = (index + 1).toString(),
                start_tick = index.toLong() * measureTicks,
                duration_ticks = measureTicks,
                voices = listOf(
                    Voice(
                        voice_index = 0,
                        part_id = PART_ID,
                        staff_index = 0,
                        events = eventsByMeasure[index].orEmpty().sortedWith(
                            compareBy({ it.onset_tick }, { it.chord_id ?: it.note_id }, { it.note_id }),
                        ),
                    ),
                ),
            )
        }

        val chordOnsets = groups.count { it.size > 1 }
        val reviewReasons = buildReviewReasons(
            chordOnsets = chordOnsets,
            maxSnapErrorMs = maxError,
            gridMs = gridSeconds * 1000.0,
            tempoSource = tempoSource,
            dropped = dropped,
        )
        val report = TranscriptionReport(
            acceptedNotes = ordered.size,
            dropped = dropped,
            chordOnsets = chordOnsets,
            bpm = bpm,
            tempoSource = tempoSource,
            meanSnapErrorMs = meanError,
            maxSnapErrorMs = maxError,
            writtenEvents = written,
            measures = measures.size,
            needsReview = reviewReasons.isNotEmpty(),
            reviewReasons = reviewReasons,
        )
        return TranscriptionResult(
            score = buildScore(measures, config, bpm, tempoSource),
            report = report,
        )
    }

    /**
     * 把检测器的输出配成 [HeardNote]：起音时刻 + 它之后那个分析窗的音高。
     *
     * 不配对（没检出音高）的起音不产出音符——「听到有声音但判不出音高」不能猜成某个音，
     * 它会在报告里体现为「事件数少于起音数」，而不是一个错音。
     *
     * @param maxOffsetSeconds 音高窗与起音的允许最大时间差；T-0503 的取窗是起音后 30 ms。
     */
    fun pairDetections(
        onsets: List<OnsetEvent>,
        pitches: List<PitchResult>,
        maxOffsetSeconds: Double = 0.25,
    ): List<HeardNote> {
        val used = BooleanArray(pitches.size)
        val result = mutableListOf<HeardNote>()
        for (onset in onsets.sortedBy { it.time_seconds }) {
            var bestIndex = -1
            var bestDelta = Double.MAX_VALUE
            pitches.forEachIndexed { index, pitch ->
                if (used[index] || !pitch.detected || pitch.midi_pitch == null) return@forEachIndexed
                val delta = abs(pitch.time_seconds - onset.time_seconds)
                if (delta <= maxOffsetSeconds && delta < bestDelta) {
                    bestDelta = delta
                    bestIndex = index
                }
            }
            if (bestIndex >= 0) {
                used[bestIndex] = true
                result += HeardNote(
                    timeSeconds = onset.time_seconds,
                    midiPitch = pitches[bestIndex].midi_pitch!!,
                    // 起音与音高各有一个置信度：取小的，一个环节不确定就算不确定。
                    confidence = minOf(onset.confidence, pitches[bestIndex].confidence),
                )
            }
        }
        return result
    }

    // ── 内部 ────────────────────────────────────────────────────────────────

    private fun resolveTempo(
        ordered: List<HeardNote>,
        config: TranscriptionConfig,
    ): Pair<Double, TempoSource> {
        config.bpm?.let { return it to TempoSource.PROVIDED }
        val intervals = ordered.zipWithNext { a, b -> b.timeSeconds - a.timeSeconds }
            .filter { it > 1e-3 }
        val median = medianOf(intervals) ?: return config.fallbackBpm to TempoSource.FALLBACK
        if (median <= 0.0) return config.fallbackBpm to TempoSource.FALLBACK
        var bpm = 60.0 / median
        // 折返到 60..160：单声部无重音演奏分不出「一拍一个音」和「一拍两个音」，
        // 折返只改变音符时值的记法（四分 vs 八分），不改变网格上的相对位置。
        while (bpm < 60.0) bpm *= 2.0
        while (bpm >= 160.0) bpm /= 2.0
        return bpm to TempoSource.ESTIMATED
    }

    private fun measureTicks(config: TranscriptionConfig): Long =
        config.beatsPerMeasure.toLong() * (4L * config.ticksPerQuarter / config.beatType)

    private data class Segment(val measureIndex: Int, val onsetTick: Long, val durationTick: Long)

    private fun splitByBarline(startTick: Long, endTick: Long, measureTicks: Long): List<Segment> {
        val segments = mutableListOf<Segment>()
        var tick = startTick
        while (tick < endTick) {
            val measureIndex = (tick / measureTicks).toInt()
            val measureEnd = (measureIndex + 1).toLong() * measureTicks
            val segmentEnd = minOf(endTick, measureEnd)
            segments += Segment(measureIndex, tick, segmentEnd - tick)
            tick = segmentEnd
        }
        return segments
    }

    private fun buildReviewReasons(
        chordOnsets: Int,
        maxSnapErrorMs: Double,
        gridMs: Double,
        tempoSource: TempoSource,
        dropped: List<DroppedNote>,
    ): List<String> = buildList {
        if (chordOnsets > 0) add("有 $chordOnsets 处同时发声：按单声部写成了和弦，需人工校对各声部走向")
        if (gridMs > 0 && maxSnapErrorMs > gridMs * SNAP_WARN_RATIO) {
            add("有音没有落在网格上（最大偏差 ${formatMs(maxSnapErrorMs)}，网格 ${formatMs(gridMs)}）：抽查节奏")
        }
        if (tempoSource != TempoSource.PROVIDED) add("拍速是按起音间隔估的（${tempoSource.note}），刻度可能成倍偏差")
        if (dropped.isNotEmpty()) add("有 ${dropped.size} 个音被丢弃（置信度/时间戳），谱面可能缺音")
    }

    private fun formatMs(ms: Double): String {
        val rounded = (ms * 10).roundToLong() / 10.0
        return "$rounded ms"
    }

    private fun medianOf(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        }
    }

    private fun medianOf(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    private fun buildScore(
        measures: List<Measure>,
        config: TranscriptionConfig,
        bpm: Double,
        tempoSource: TempoSource,
    ): Score = Score(
        version = CONTRACT_VERSION,
        score_id = config.scoreId,
        score_revision = 1L,
        meta = ScoreMeta(
            title = config.title ?: "转谱草稿",
            composer = null,
            arranger = null,
            copyright = null,
            source_note = "录音转谱（单声部，拍速${tempoSource.note}）",
        ),
        // 契约的 SourceProvenance 没有「录音转谱」这一档（见 docs/handoff/transcription.md 缺口 N-15）：
        // 这里如实取 MANUAL（非文件来源的人为输入），不借用 OMR/IMPORT 去冒充别的来源。
        source = ScoreSource(
            provenance = SourceProvenance.MANUAL,
            type = SourceType.MANUAL,
            source_file_ref = null,
            musicxml_version = null,
            raw_assets = emptyList(),
        ),
        tuning = standardTuning(),
        capo = 0,
        ticks_per_quarter = config.ticksPerQuarter,
        parts = listOf(
            Part(part_id = PART_ID, name = "Guitar", instrument = "classical_guitar", staff_count = 1),
        ),
        measures = measures,
        playback_map = PlaybackStructure(repeats = emptyList(), voltas = emptyList(), jumps = emptyList()),
        slurs = emptyList(),
        tempo_map = listOf(TempoMark(measure_index = 0, tick_in_measure = 0L, bpm = bpm, text = null)),
        key_signatures = listOf(KeySignature(measure_index = 0, fifths = 0, mode = KeyMode.MAJOR)),
        time_signatures = listOf(
            TimeSignature(measure_index = 0, beats = config.beatsPerMeasure, beat_type = config.beatType),
        ),
        rehearsal_marks = emptyList(),
        revision_history = emptyList(),
        unparsed_nodes = emptyList(),
    )

    private fun standardTuning(): Tuning {
        val model = com.guitarscore.core.model.Tuning.Standard
        // core/model 的 Tuning 是「低→高」；契约按 1..6 弦（细→粗）排列，所以反过来编号。
        val strings = model.pitches.reversed().mapIndexed { index, pitch ->
            val stringId = index + 1
            StringTuning(
                string_id = stringId,
                open_pitch_midi = pitch.midi,
                open_pitch_name = pitch.fullName,
                open_string_label = "$stringId 弦 ${pitch.name}",
            )
        }
        return Tuning(version = CONTRACT_VERSION, tuning_id = "standard", name = "Standard", strings = strings)
    }

    private const val PART_ID = "P1"

    private val SHARP_PITCH_CLASSES = setOf(1, 3, 6, 8, 10)
}
