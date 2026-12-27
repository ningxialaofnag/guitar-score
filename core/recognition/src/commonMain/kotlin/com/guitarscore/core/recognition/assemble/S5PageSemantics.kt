package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.PitchStep

/**
 * v63 Phase-B (page → Score semantics) working types. These are S5-internal evidence and result
 * types, not frozen contracts: they neither replace nor extend the frozen `Score`/`Event` DTOs.
 * The assembler stays fail-closed until Phase C constructs and validates a complete Score.
 */

/** Exact duration/onset measured in quarter notes; it is never a floating-point approximation. */
data class S5QuarterDuration(val numerator: Long, val denominator: Long = 1L)

/**
 * A printed fact and its verification state. Missing/unproven facts are not the same as a
 * verified "printed nothing": `null` or [Missing] must block, [VerifiedNone] becomes the
 * contract's null display, and [Present] carries the actual printed value.
 */
sealed interface S5PrintedFact<out T> {
    data object Missing : S5PrintedFact<Nothing>
    data object VerifiedNone : S5PrintedFact<Nothing>
    data class Present<T>(val value: T) : S5PrintedFact<T>
}

/** One voice slot inside a measure. The binding is supplied by verified score evidence. */
data class S5VoiceBinding(
    val partId: String,
    val staffIndex: Int,
    val voiceIndex: Int,
)

/**
 * Verified page/system location and nominal duration of one source measure. The duration is an
 * exact rational in quarter notes, including a short pickup; it is never derived from a time
 * signature, the longest event, or placeholder measures. `number` is display-only and must be
 * explicitly supplied by the verified score; repeated displayed numbers are legal.
 */
data class S5MeasureEvidence(
    val pageIndex: Int = -1,
    val systemIndex: Int = -1,
    val measureInSystem: Int = -1,
    val displayNumber: String? = null,
    val durationQuarters: S5QuarterDuration? = null,
    val voices: List<S5VoiceBinding>? = null,
)

/** A measure address after sequential tick scheduling; not yet a frozen [com.guitarscore.contract.Measure]. */
data class S5MeasureTiming(
    val measureIndex: Int,
    val pageIndex: Int,
    val systemIndex: Int,
    val measureInSystem: Int,
    val number: String,
    val startTick: Long,
    val durationTicks: Long,
    val voices: List<S5VoiceBinding>,
)

data class S5MeasureScheduleResult(
    val admitted: Boolean,
    val measures: List<S5MeasureTiming>,
    val rejections: List<ScoreAssemblyRejection>,
)

/**
 * One event from verified page evidence. `null` means "not supplied"; a present [S5PrintedFact]
 * records whether the printer actually shows a sign. Observations are not accepted here and can
 * never populate `alter` or `accidentalDisplay`.
 *
 * `durationQuarters` is required even for a grace note: a grace note must explicitly carry zero
 * (for example `0/1`), and a missing duration is not silently turned into zero. `localChordId`
 * and `localBeamGroupId` are source-local labels; the resolver namespaces them deterministically.
 */
data class S5EventEvidence(
    val pageIndex: Int = -1,
    val systemIndex: Int = -1,
    val measureInSystem: Int = -1,
    val localEventId: String? = null,
    val voice: S5VoiceBinding? = null,
    val onsetQuarters: S5QuarterDuration? = null,
    val durationQuarters: S5QuarterDuration? = null,
    val isGrace: Boolean = false,
    val isRest: Boolean = false,
    val step: PitchStep? = null,
    val alter: Int? = null,
    val octave: Int? = null,
    val accidentalDisplay: S5PrintedFact<AccidentalDisplay>? = null,
    val localChordId: String? = null,
    val localBeamGroupId: String? = null,
)

/**
 * Resolved event semantics. [soundingMidi] is the contract's future `Event.pitch_midi`;
 * [pitchName] is the written spelling and is never derived from the sounding pitch. [noteId] and
 * the optional group ids are stable S5 identities built from page/system/local identity.
 */
data class S5ResolvedEvent(
    val noteId: String,
    val pageIndex: Int,
    val systemIndex: Int,
    val measureInSystem: Int,
    val measureIndex: Int,
    val partId: String,
    val staffIndex: Int,
    val voiceIndex: Int,
    val localEventId: String,
    val onsetTick: Long,
    val durationTick: Long,
    val writtenMidi: Int?,
    val soundingMidi: Int?,
    val pitchName: String?,
    val step: PitchStep?,
    val alter: Int?,
    val octave: Int?,
    val accidentalDisplay: AccidentalDisplay?,
    val isRest: Boolean,
    val isGrace: Boolean,
    val chordId: String?,
    val beamGroupId: String?,
)

data class S5EventResolutionResult(
    val admitted: Boolean,
    val events: List<S5ResolvedEvent>,
    val rejections: List<ScoreAssemblyRejection>,
)

/** Deterministic, injective-within-namespace ids; they are internal S5 identities, not a contract format. */
object S5StableIds {
    fun noteId(pageIndex: Int, systemIndex: Int, localEventId: String): String =
        "s5:p$pageIndex:s$systemIndex:e:$localEventId"

    fun chordId(pageIndex: Int, systemIndex: Int, localChordId: String): String =
        "s5:p$pageIndex:s$systemIndex:c:$localChordId"

    fun beamGroupId(pageIndex: Int, systemIndex: Int, localGroupId: String): String =
        "s5:p$pageIndex:s$systemIndex:b:$localGroupId"
}

/**
 * Pure phase-B resolvers. They read only the explicit context and verified evidence passed in:
 * no clock, files, network, random ids, OCR text or observation guessing. A failed gate returns
 * no partial objects, so callers cannot accidentally assemble from half-validated semantics.
 */
object S5PageSemantics {
    private val STEP_SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /**
     * Schedule source measures in strictly increasing page → system → measure order. measure_index is
     * assigned 0,1,2,…, start_tick begins at 0 and accumulates the exact duration of preceding
     * measures. The first measure may be shorter than the prevailing meter (pickup); nothing here
     * invents meter or a default full-measure duration.
     */
    fun scheduleMeasures(
        context: S5ScoreAssemblyContext?,
        evidence: List<S5MeasureEvidence>?,
    ): S5MeasureScheduleResult {
        val admission = S5ContextAdmission.check(context)
        if (!admission.admitted) {
            return S5MeasureScheduleResult(false, emptyList(), admission.rejections)
        }
        val tpq = context!!.ticksPerQuarter!!.toLong()
        val rejections = mutableListOf<ScoreAssemblyRejection>()
        fun reject(code: String, field: String, detail: String) {
            rejections += ScoreAssemblyRejection(code, field, detail)
        }

        if (evidence == null) {
            reject("missing_measure_evidence", "measures", "小节证据缺失；空列表也必须显式提供")
            return S5MeasureScheduleResult(false, emptyList(), rejections)
        }
        if (evidence.isEmpty()) {
            reject("measures_required", "measures", "至少要有已核验的来源小节")
            return S5MeasureScheduleResult(false, emptyList(), rejections)
        }

        val parts = context.parts!!.associateBy { it.part_id }
        val timings = mutableListOf<S5MeasureTiming>()
        var nextStart = 0L
        evidence.forEachIndexed { index, measure ->
            val field = "measures[$index]"
            val before = rejections.size

            if (measure.pageIndex < 0 || measure.systemIndex < 0 || measure.measureInSystem < 0) {
                reject("invalid_measure_location", field, "page/system/measureInSystem 必须为非负下标")
            } else if (index == 0) {
                if (measure.pageIndex != 0 || measure.systemIndex != 0 || measure.measureInSystem != 0) {
                    reject("measure_order_gap_or_duplicate", field, "首个来源小节必须是第 0 页/第 0 系统/行内第 0 小节")
                }
            } else {
                val previous = evidence[index - 1]
                val sameSystemNextMeasure =
                    measure.pageIndex == previous.pageIndex &&
                        measure.systemIndex == previous.systemIndex &&
                        measure.measureInSystem.toLong() == previous.measureInSystem.toLong() + 1L
                val nextSystemFirstMeasure =
                    measure.pageIndex == previous.pageIndex &&
                        measure.systemIndex.toLong() == previous.systemIndex.toLong() + 1L &&
                        measure.measureInSystem == 0
                val nextPageFirstMeasure =
                    measure.pageIndex.toLong() == previous.pageIndex.toLong() + 1L &&
                        measure.systemIndex == 0 &&
                        measure.measureInSystem == 0
                if (!sameSystemNextMeasure && !nextSystemFirstMeasure && !nextPageFirstMeasure) {
                    reject(
                        "measure_order_gap_or_duplicate", field,
                        "来源小节必须按页→系统→行内小节连续且不重排；不允许重复、跳页、跳系统或跳小节",
                    )
                }
            }

            val number = measure.displayNumber
            if (number.isNullOrBlank()) {
                reject("missing_measure_number", "$field.number", "显示小节号必须来自已核谱面，不能由 measure_index 反推")
            }

            val durationTicks = exactTicks(measure.durationQuarters, tpq, "$field.duration_quarters", false, ::reject)

            val voices = measure.voices
            if (voices == null) {
                reject("missing_voice_bindings", "$field.voices", "每小节必须显式给出声部↔声部/谱表绑定")
            } else if (voices.isEmpty()) {
                reject("voice_bindings_required", "$field.voices", "每小节至少要有一个已核验声部")
            } else {
                val seen = HashSet<S5VoiceBinding>()
                voices.forEachIndexed { vi, binding ->
                    val vf = "$field.voices[$vi]"
                    val part = parts[binding.partId]
                    when {
                        binding.partId.isBlank() -> reject("invalid_voice_binding", "$vf.partId", "partId 不得为空")
                        part == null -> reject("voice_part_unknown", "$vf.partId", "partId '${binding.partId}' 不在显式 parts 中")
                        binding.staffIndex !in 0 until part.staff_count ->
                            reject("voice_staff_out_of_range", "$vf.staffIndex", "staffIndex 越出该声部 0..${part.staff_count - 1}")
                        binding.voiceIndex < 0 -> reject("invalid_voice_index", "$vf.voiceIndex", "voiceIndex 不得为负")
                        !seen.add(binding) -> reject("duplicate_voice_binding", vf, "同一小节的声部绑定重复")
                    }
                }
            }

            if (durationTicks != null && number != null && !number.isBlank() && rejections.size == before) {
                if (nextStart > Long.MAX_VALUE - durationTicks) {
                    reject("tick_overflow", "$field.start_tick", "累加小节起点超出 Long 范围")
                } else {
                    timings += S5MeasureTiming(
                        measureIndex = timings.size,
                        pageIndex = measure.pageIndex,
                        systemIndex = measure.systemIndex,
                        measureInSystem = measure.measureInSystem,
                        number = number,
                        startTick = nextStart,
                        durationTicks = durationTicks,
                        voices = voices!!,
                    )
                    nextStart += durationTicks
                }
            }
        }

        return if (rejections.isEmpty()) {
            S5MeasureScheduleResult(true, timings, emptyList())
        } else {
            S5MeasureScheduleResult(false, emptyList(), rejections)
        }
    }

    /**
     * Resolve events against a scheduled set of measures. Events are bound to the measure's exact
     * voice binding; grace durations must be explicitly zero; written pitches are converted to
     * sounding pitches with the part's explicit semitone offset plus capo exactly once. Output is
     * sorted per contract order (measure, part, staff, voice, onset, global note id).
     */
    fun resolveEvents(
        context: S5ScoreAssemblyContext?,
        measures: List<S5MeasureEvidence>?,
        evidence: List<S5EventEvidence>?,
    ): S5EventResolutionResult {
        val schedule = scheduleMeasures(context, measures)
        if (!schedule.admitted) {
            return S5EventResolutionResult(false, emptyList(), schedule.rejections)
        }
        if (evidence == null) {
            return S5EventResolutionResult(
                false, emptyList(),
                listOf(ScoreAssemblyRejection("missing_event_evidence", "events", "事件证据缺失；空列表也必须显式提供")),
            )
        }
        val ctx = context!!
        val tpq = ctx.ticksPerQuarter!!.toLong()
        val capo = ctx.capo!!
        val offsets = ctx.writtenToSoundingSemitonesByPart!!
        val byLocation = schedule.measures.associateBy { Triple(it.pageIndex, it.systemIndex, it.measureInSystem) }
        val rejections = mutableListOf<ScoreAssemblyRejection>()
        fun reject(code: String, field: String, detail: String) {
            rejections += ScoreAssemblyRejection(code, field, detail)
        }

        val resolved = mutableListOf<S5ResolvedEvent>()
        val seenLocalIds = HashSet<Triple<Int, Int, String>>()
        evidence.forEachIndexed { index, event ->
            val field = "events[$index]"
            val before = rejections.size
            val measure = byLocation[Triple(event.pageIndex, event.systemIndex, event.measureInSystem)]
            if (measure == null) {
                reject("event_measure_not_found", "$field.measure", "事件引用的页/系统/行内小节不在已排程的已核验小节中")
            }

            val localId = event.localEventId
            if (localId.isNullOrBlank()) {
                reject("missing_local_event_id", "$field.local_event_id", "局部事件标识不得缺失或为空")
            } else if (!seenLocalIds.add(Triple(event.pageIndex, event.systemIndex, localId))) {
                reject("duplicate_local_event_id", "$field.local_event_id", "同一页/系统内局部事件标识重复，无法唯一映射")
            }

            val voice = event.voice
            if (voice == null) {
                reject("missing_voice_binding", "$field.voice", "事件必须绑定到显式声部（part/staff/voice）")
            } else if (measure != null && voice !in measure.voices) {
                reject("unbound_or_unknown_voice", "$field.voice", "事件声部不在所属小节的声部绑定中")
            }

            if (event.isRest && event.isGrace) {
                reject("rest_cannot_be_grace", field, "休止符不能是装饰音")
            }

            val onsetTicks = exactTicks(event.onsetQuarters, tpq, "$field.onset_quarters", true, ::reject)
            val durationTicks: Long? = if (event.isGrace) {
                val d = event.durationQuarters
                when {
                    d == null -> {
                        reject("missing_duration", "$field.duration_quarters", "装饰音也必须显式给出零时值，不能省略")
                        null
                    }
                    d.denominator <= 0L -> {
                        reject("invalid_rational_denominator", "$field.duration_quarters", "分母必须为正")
                        null
                    }
                    d.numerator < 0L -> {
                        reject("negative_duration", "$field.duration_quarters", "时值不能为负")
                        null
                    }
                    d.numerator != 0L -> {
                        reject("grace_duration_not_zero", "$field.duration_quarters", "装饰音时值必须为 0，不能用普通时值换算")
                        null
                    }
                    else -> 0L
                }
            } else {
                exactTicks(event.durationQuarters, tpq, "$field.duration_quarters", false, ::reject)
            }

            if (measure != null && onsetTicks != null && durationTicks != null) {
                if (onsetTicks > measure.durationTicks) {
                    reject("event_onset_outside_measure", "$field.onset_ticks", "事件起点 $onsetTicks 超出小节长度 ${measure.durationTicks}")
                } else if (durationTicks > measure.durationTicks - onsetTicks) {
                    reject("event_exceeds_measure", "$field.duration_ticks", "事件结束超出小节长度 ${measure.durationTicks}")
                }
            }

            var writtenMidi: Int? = null
            var soundingMidi: Int? = null
            var pitchName: String? = null
            val printedDisplay: AccidentalDisplay? = when (val fact = event.accidentalDisplay) {
                null -> {
                    reject("missing_printed_fact", "$field.accidental_display", "缺少已核验的谱面临时记号事实；不能从 alter 反推")
                    null
                }
                S5PrintedFact.Missing -> {
                    reject("unproven_printed_fact", "$field.accidental_display", "谱面临时记号事实未核验")
                    null
                }
                S5PrintedFact.VerifiedNone -> null
                is S5PrintedFact.Present -> fact.value
            }

            if (event.isRest) {
                if (event.step != null || event.alter != null || event.octave != null) {
                    reject("rest_has_spelling", field, "休止符不得带音高拼写")
                }
                if (printedDisplay != null) {
                    reject("rest_has_printed_accidental", "$field.accidental_display", "休止符不应带印刷临时记号")
                }
            } else {
                val step = event.step
                val alter = event.alter
                val octave = event.octave
                if (step == null || alter == null || octave == null) {
                    reject("missing_written_pitch", field, "有声音符必须完整给出书写 step/alter/octave")
                } else if (alter !in -2..2 || octave !in -1..9) {
                    reject("written_pitch_out_of_range", field, "书写 pitch 超出 alter -2..2 / octave -1..9")
                } else {
                    val w = 12 * (octave + 1) + STEP_SEMITONES[step.ordinal] + alter
                    if (w !in 0..127) {
                        reject("written_pitch_out_of_range", field, "书写音高 $w 越出 MIDI 0..127")
                    } else {
                        writtenMidi = w
                        if (voice != null) {
                            val offset = offsets[voice.partId]
                            if (offset == null) {
                                // Admission guarantees offsets cover every declared part; keep fail-closed anyway.
                                reject("missing_part_pitch_policy", "$field.voice", "声部没有显式书写→发声偏移政策")
                            } else {
                                val sounding = w.toLong() + offset.toLong() + capo.toLong()
                                if (sounding !in 0L..127L) {
                                    reject("sounding_pitch_out_of_range", field, "发声音高 $sounding 越出 MIDI 0..127")
                                } else {
                                    soundingMidi = sounding.toInt()
                                }
                            }
                        }
                        pitchName = writtenName(step, alter, octave)
                    }
                }
                if (printedDisplay != null && alter != null && accidentalAlter(printedDisplay) != alter) {
                    reject(
                        "printed_accidental_alter_mismatch", "$field.accidental_display",
                        "印刷记号 ${printedDisplay.wire} 与书写 alter=$alter 不一致；不得自动改写字面或记号",
                    )
                }
            }

            val chordId = event.localChordId?.let { local ->
                if (local.isBlank()) {
                    reject("invalid_local_chord_id", "$field.local_chord_id", "和弦局部标识不得为空串")
                    null
                } else S5StableIds.chordId(event.pageIndex, event.systemIndex, local)
            }
            val beamGroupId = event.localBeamGroupId?.let { local ->
                if (local.isBlank()) {
                    reject("invalid_local_beam_group_id", "$field.local_beam_group_id", "符尾组局部标识不得为空串")
                    null
                } else S5StableIds.beamGroupId(event.pageIndex, event.systemIndex, local)
            }

            if (rejections.size == before && measure != null && localId != null && voice != null && onsetTicks != null && durationTicks != null) {
                resolved += S5ResolvedEvent(
                    noteId = S5StableIds.noteId(event.pageIndex, event.systemIndex, localId),
                    pageIndex = event.pageIndex,
                    systemIndex = event.systemIndex,
                    measureInSystem = event.measureInSystem,
                    measureIndex = measure.measureIndex,
                    partId = voice.partId,
                    staffIndex = voice.staffIndex,
                    voiceIndex = voice.voiceIndex,
                    localEventId = localId,
                    onsetTick = onsetTicks,
                    durationTick = durationTicks,
                    writtenMidi = writtenMidi,
                    soundingMidi = soundingMidi,
                    pitchName = pitchName,
                    step = event.step,
                    alter = event.alter,
                    octave = event.octave,
                    accidentalDisplay = printedDisplay,
                    isRest = event.isRest,
                    isGrace = event.isGrace,
                    chordId = chordId,
                    beamGroupId = beamGroupId,
                )
            }
        }

        if (rejections.isNotEmpty()) {
            return S5EventResolutionResult(false, emptyList(), rejections)
        }
        val ordered = resolved.sortedWith(
            compareBy<S5ResolvedEvent>(
                { it.measureIndex }, { it.partId }, { it.staffIndex }, { it.voiceIndex },
                { it.onsetTick }, { it.noteId },
            ),
        )
        return S5EventResolutionResult(true, ordered, emptyList())
    }

    /**
     * Exact `quarter * ticksPerQuarter` without rounding. Reduce gcd(denominator, tpq) first;
     * after fully reducing the rational, the remaining denominator must be 1, otherwise no tick
     * value can represent it exactly. Only non-negative values are accepted, and a missing value
     * is reported, never defaulted.
     */
    private fun exactTicks(
        value: S5QuarterDuration?,
        tpq: Long,
        field: String,
        allowZero: Boolean,
        reject: (code: String, field: String, detail: String) -> Unit,
    ): Long? {
        if (value == null) {
            reject("missing_rational", field, "缺少显式时值/时刻（quarter=1 的精确有理数）")
            return null
        }
        if (value.denominator <= 0L) {
            reject("invalid_rational_denominator", field, "分母必须为正")
            return null
        }
        if (value.numerator < 0L) {
            reject(if (allowZero) "negative_onset" else "negative_duration", field, "不能为负")
            return null
        }
        if (value.numerator == 0L) {
            if (allowZero) return 0L
            reject("zero_duration", field, "非装饰音时值必须为正")
            return null
        }
        val rationalGcd = gcd(value.numerator, value.denominator)
        val numerator = value.numerator / rationalGcd
        val denominator = value.denominator / rationalGcd
        val tpqGcd = gcd(tpq, denominator)
        val reducedDenominator = denominator / tpqGcd
        val reducedTpq = tpq / tpqGcd
        if (reducedDenominator != 1L) {
            reject(
                "tick_not_integral", field,
                "(${value.numerator}/${value.denominator}) × TPQ $tpq 不能得到整数 tick；不四舍五入、不自动换 TPQ",
            )
            return null
        }
        if (numerator > Long.MAX_VALUE / reducedTpq) {
            reject("tick_overflow", field, "精确 tick 超出 Long 范围")
            return null
        }
        return numerator * reducedTpq
    }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** Mirrors `PitchCodec.writtenName`: written spelling, repeated accidental signs, never sounding pitch. */
    private fun writtenName(step: PitchStep, alter: Int, octave: Int): String = buildString {
        append(step.wire)
        repeat(maxOf(0, alter)) { append('#') }
        repeat(maxOf(0, -alter)) { append('b') }
        append(octave)
    }

    /** Absolute alteration named by the printed sign; `natural` is 0, not "no fact". */
    private fun accidentalAlter(display: AccidentalDisplay): Int = when (display) {
        AccidentalDisplay.NATURAL -> 0
        AccidentalDisplay.SHARP -> 1
        AccidentalDisplay.FLAT -> -1
        AccidentalDisplay.DOUBLE_SHARP -> 2
        AccidentalDisplay.DOUBLE_FLAT -> -2
    }
}
