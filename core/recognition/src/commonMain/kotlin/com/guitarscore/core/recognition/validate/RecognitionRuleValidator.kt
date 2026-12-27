package com.guitarscore.core.recognition.validate

import com.guitarscore.core.recognition.SystemValidator
import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.contracts.ViolationEvidence
import kotlin.math.max
import kotlin.math.min

/**
 * S3 可配置阈值。阈值全部是确定性的程序参数，不来自模型自报 confidence。
 */
data class RuleConfig(
    /** 行首弱起：仅整首第一行允许首个不完整小节。 */
    val allowPickupOnFirstMeasure: Boolean = true,
    /** 文字/未知符号 bbox 交集占较小框面积达到该比例，判为“叠到离谱”的 warning。 */
    val elementOverlapRatio: Double = 0.90,
) {
    init {
        require(elementOverlapRatio in 0.0..1.0) { "elementOverlapRatio 必须在 0..1" }
    }
}

/** 行内/跨行延音线匹配键：同音名、同变音、同八度。 */
data class TiePitch(val step: String, val alter: Int, val octave: Int)

data class OpenTie(
    val pitch: TiePitch,
    val measure: Int?,
    val eventId: String,
    val bbox: BBox?,
)

/**
 * 行间只传延音线与连音线的未闭合状态，模型不接触。
 * `validateLine` 返回本行处理后的 carry；`validateSystem` 等价于空 carry + 最后一行。
 */
data class RuleCarry(
    val openTies: List<OpenTie> = emptyList(),
    val openSlurs: Int = 0,
) {
    init { require(openSlurs >= 0) { "openSlurs 不能为负" } }
}

data class RuleLineOutcome(
    val violations: List<Violation>,
    val carry: RuleCarry,
    /** 与 `violations` 中 R-04 项一一对应的结构化子例；供 S4 路由/重验精确匹配，不写进冻结 Violation。 */
    val r04Subcases: List<R04ViolationSubcase> = emptyList(),
)

/**
 * V21-301 的 R-01…R-13 确定性规则校验。
 *
 * 边界：
 * - 只读 `LineResult`，不改写音符/时值/音高，不调用模型，不静默修正；所有红点只作为 S4 路由信号。
 * - `Violation.bboxInPage` 在本卡恒为 null：`ValidationContext` 尚无裁图到原页的变换，不能伪造页面坐标；
 *   事件/符号的行内 bbox 放进 evidence.details，V21-401 收到 `ManifestSystem.transform` 后再回投。
 * - 跨行延音线/连音线用 [validateLine] 的 [RuleCarry] 传递；直接实现 [SystemValidator] 的
 *   [validateSystem] 只能检查单行，它把未闭合线视为 error（最后一行语义）。
 * - 1.0 没有“是否实际印了临时记号/符干方向/独立指法标记框”的字段；1.1 的 accidental
 *   observation 也只在单引用时与该 note 的最终 alter 做点对点一致性检查。R-04/R-05/R-08
 *   不能凭音高分布、调号或合成小节猜缺失的语义；详见 `S3-RULES.md`。
 */
class RecognitionRuleValidator(
    private val config: RuleConfig = RuleConfig(),
) : SystemValidator {

    override fun validateSystem(result: LineResult, context: ValidationContext): List<Violation> =
        validateLine(result, context, RuleCarry(), isFinalLine = true).violations

    /**
     * @param carry 上一行留下的未闭合 tie/slur 状态；调用方保证按原谱行顺序逐行传入。
     * @param isFinalLine true 时把本行末尾仍未闭合的 tie/slur 报 error；false 时留给下一行继续配对。
     */
    fun validateLine(
        result: LineResult,
        context: ValidationContext,
        carry: RuleCarry = RuleCarry(),
        isFinalLine: Boolean = true,
    ): RuleLineOutcome {
        val e = Emitter(result.systemId, context.pageIndex)
        checkR01MeasureDuration(result, context, e)
        checkR02MeasureNumbers(result, context, e)
        checkR03KeyChange(result, e)
        checkR04AccidentalScope(result, e)
        checkR05Voice(result, e)
        val nextTies = checkR06Ties(result, carry.openTies, isFinalLine, e)
        val nextSlurs = checkR07Slurs(result, carry.openSlurs, isFinalLine, e)
        checkR08FingeringOwnership(result, e)
        checkR09RequiredFields(result, context, e)
        checkR10Durations(result, e)
        checkR11TextPlacement(result, e)
        checkR12UnknownSymbols(result, e)
        checkR13LineContinuity(result, context, e)
        return RuleLineOutcome(e.violations, RuleCarry(nextTies, nextSlurs), e.r04Subcases)
    }

    // ---------------------------------------------------------------- R-01

    private fun checkR01MeasureDuration(result: LineResult, context: ValidationContext, e: Emitter) {
        var effectiveTime = result.time
        for ((index, measure) in result.measures.withIndex()) {
            measure.attributes?.time?.let { effectiveTime = it }
            val expected = capacity(effectiveTime)
            val byVoice = measure.events.filter { !it.grace }.groupBy { it.voice }
            for ((voice, rawEvents) in byVoice) {
                if (rawEvents.isEmpty()) continue
                val events = rawEvents.map { it to durationOf(it) }
                // 当前里程碑的占位时值（null）或模型未给时值时不算总和，交给 R-10/完整性规则；
                // 不能用“未知”冒充 0 来报一条假的时值错误。
                if (events.any { it.second == null }) continue
                val timed = events.map { it.first to it.second!! }
                if (timed.any { it.first.kind != "note" && it.first.kind != "rest" }) continue
                val allOnsets = timed.all { it.first.onset?.let(::parseRational) != null }
                val actual = if (allOnsets) {
                    var end = Rational.ZERO
                    for ((event, dur) in timed) {
                        val onset = parseRational(event.onset!!)!!
                        val voiceEnd = onset + dur
                        if (voiceEnd > end) end = voiceEnd
                    }
                    end
                } else {
                    var total = Rational.ZERO
                    for ((_, dur) in timed) total += dur
                    total
                }
                val isPickup = config.allowPickupOnFirstMeasure && index == 0 &&
                    (measure.number == 0 || context.expectedStartMeasure <= 1)
                if (actual < expected && isPickup) continue
                if (actual != expected) {
                    e.add(
                        code = "R-01",
                        measure = measure.number,
                        message = "小节 ${measure.number} 声部 $voice 时值总和 $actual，拍号 " +
                            "${effectiveTime.beats}/${effectiveTime.beatType} 要求 $expected（四分音符=1）",
                        expected = expected.toString(),
                        actual = actual.toString(),
                        details = "voice=$voice; onsets=${if (allOnsets) "used" else "missing-sum-fallback"}",
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- R-02

    private fun checkR02MeasureNumbers(result: LineResult, context: ValidationContext, e: Emitter) {
        if (result.measures.isEmpty()) {
            e.add(
                "R-02", null,
                "本行没有任何小节，无法验证从 ${context.expectedStartMeasure} 开始的小节号连续性",
                context.expectedStartMeasure.toString(), "no measures", null,
            )
            return
        }
        for ((index, measure) in result.measures.withIndex()) {
            val expected = context.expectedStartMeasure + index
            if (measure.number != expected) {
                e.add(
                    "R-02", measure.number,
                    "小节号不连续：本行第 ${index + 1} 个物理小节应为 $expected，实际 ${measure.number}",
                    expected.toString(), measure.number.toString(),
                    "page=${context.pageIndex}; expectedStartMeasure=${context.expectedStartMeasure}",
                )
            }
        }
    }

    // ---------------------------------------------------------------- R-03

    private fun checkR03KeyChange(result: LineResult, e: Emitter) {
        val first = result.measures.firstOrNull()
        val firstKey = first?.attributes?.key
        if (firstKey != null && firstKey != result.key) {
            e.add(
                "R-03", first.number,
                "行首顶层调号与首小节 attributes.key 冲突：调号变化只能出现在行首有效属性或明确标注的小节属性处",
                keyLabel(result.key), keyLabel(firstKey), "top-level key vs measures[0].attributes.key",
            )
        }
        // 后续小节 change 以 measure.attributes.key 明确标注，允许出现在小节边界。
        // 冻结 LineResult 没有“突然出现但未列入 attributes 的调号”标记；不能从音高分布猜，
        // 因此本规则不编造那类 violation。
    }

    // ---------------------------------------------------------------- R-04

    private fun checkR04AccidentalScope(result: LineResult, e: Emitter) {
        for (measure in result.measures) {
            // key=(step,octave)。临时记号只作用于本小节内同音名同八度；新小节重新从调号/首音开始。
            val firstAlter = LinkedHashMap<Pair<String, Int>, Int>()
            val firstEvent = LinkedHashMap<Pair<String, Int>, RecognitionEvent>()
            for (event in measure.events) {
                if (event.kind != "note") continue
                val step = event.step ?: continue
                val octave = event.octave ?: continue
                val alter = event.alter ?: continue
                val key = step to octave
                val earlier = firstAlter[key]
                if (earlier == null) {
                    firstAlter[key] = alter
                    firstEvent[key] = event
                } else if (earlier != alter) {
                    val ref = firstEvent[key]
                    e.add(
                        "R-04", measure.number,
                        "小节 ${measure.number} 的 $step$octave 先为 alter=$earlier，后一个事件 " +
                            "${event.id} 改为 alter=$alter；临时记号不能在小节内无依据改变其作用域",
                        earlier.toString(), alter.toString(),
                        "step=$step octave=$octave first_event=${ref?.id} changed_event=${event.id} bbox=${event.bbox.asList()}",
                        event.bbox,
                        subcase = R04Subcase.AccidentalScope(
                            measure = measure.number,
                            step = step,
                            octave = octave,
                            firstEventId = ref?.id ?: "",
                            changedEventId = event.id,
                        ),
                    )
                }
            }
        }
        if (result.schemaVersion == RecognitionSchemaVersions.LINE_RESULT_1_1) {
            checkR04SingleReferenceAccidentalObservations(result, e)
        }
    }

    /**
     * 1.1 accidental observation 的可证最小子例：一个字形只直接指向一个 note 时，
     * glyph 的绝对变化量必须等于该 note 的最终 alter。多引用语义尚未定义（O-07），
     * 不在这里猜；key/作用域需要真实小节边界，也不从占位字段推断。
     */
    private fun checkR04SingleReferenceAccidentalObservations(result: LineResult, e: Emitter) {
        val targets = LinkedHashMap<String, Pair<Int, RecognitionEvent>>()
        for (measure in result.measures) {
            for (event in measure.events) {
                if (!targets.containsKey(event.id)) targets[event.id] = measure.number to event
            }
        }
        for (obs in result.observations) {
            if (obs !is AccidentalObservation || obs.eventIds.size != 1) continue
            val (measureNumber, event) = targets[obs.eventIds.single()] ?: continue
            if (event.kind != "note" || event.step == null || event.octave == null || event.alter == null) continue
            val expectedAlter = when (obs.glyph) {
                "sharp" -> 1
                "flat" -> -1
                "natural" -> 0
                "double_sharp" -> 2
                "double_flat" -> -2
                else -> continue
            }
            if (event.alter == expectedAlter) continue
            e.add(
                "R-04", measureNumber,
                "观察项 ${obs.id} 的印刷 ${obs.glyph} 与所指向音符 ${event.id} 的最终 alter=${event.alter} 不一致：" +
                    "${event.step}${event.octave} 按 ${obs.glyph} 应为 alter=$expectedAlter",
                expectedAlter.toString(), event.alter.toString(),
                "rule=accidental_observation_consistency; observation=${obs.id}; glyph=${obs.glyph}; " +
                    "target_event=${event.id}; step=${event.step}; octave=${event.octave}; " +
                "observation_bbox=${obs.bbox.asList()}; target_bbox=${event.bbox.asList()}",
                event.bbox,
                subcase = R04Subcase.AccidentalObservationConflict(
                    measure = measureNumber,
                    observationId = obs.id,
                    targetEventId = event.id,
                ),
            )
        }
    }

    // ---------------------------------------------------------------- R-05

    private fun checkR05Voice(result: LineResult, e: Emitter) {
        val byVoice = result.measures.flatMap { m -> m.events.map { m to it } }.groupBy { it.second.voice }
        for ((voice, pairs) in byVoice) {
            val staff = pairs.firstOrNull()?.second?.staff
            if (staff != null) {
                for ((measure, event) in pairs) {
                    if (event.staff != staff) {
                        e.add(
                            "R-05", measure.number,
                            "声部 $voice 同时落在 staff=$staff 与 staff=${event.staff} 上，声部归属不一致",
                            staff.toString(), event.staff.toString(),
                            "event=${event.id} bbox=${event.bbox.asList()}",
                            event.bbox,
                        )
                    }
                }
            }
            val timed = pairs.mapNotNull { (measure, event) ->
                if (event.grace) return@mapNotNull null
                val onsetText = event.onset ?: return@mapNotNull null
                val durText = event.duration ?: return@mapNotNull null
                val onset = parseRational(onsetText)
                val dur = parseRational(durText)
                when {
                    onset == null || !onset.isNonNegative -> {
                        e.add(
                            "R-05", measure.number,
                            "事件 ${event.id} 的 onset=\"$onsetText\" 不是非负合法有理数，声部 $voice 的时值无法齐整",
                            "nonnegative rational", onsetText,
                            "event=${event.id} voice=$voice bbox=${event.bbox.asList()}",
                            event.bbox,
                        )
                        null
                    }
                    dur == null || !dur.isPositive -> null // R-10 负责 duration 合法性
                    else -> TimedEvent(measure.number, event, onset, dur)
                }
            }.sortedWith(compareBy<TimedEvent> { it.onset }.thenBy { it.event.id })
            if (timed.size < 2) continue
            // 同 onset 同声部视为和弦列：只取该列最大结束点，不把同时发声的多个音当重叠。
            val groups = timed.groupBy { it.onset }.toList().sortedBy { it.first }
            var previousEnd: Rational? = null
            var previousAtOnset: TimedEvent? = null
            for ((onset, group) in groups) {
                val maxEnd = group.maxOf { it.end }
                val prevEnd = previousEnd
                if (prevEnd != null && onset < prevEnd) {
                    val offending = group.first()
                    e.add(
                        "R-05", offending.measure,
                        "声部 $voice 在 onset=$onset 又与前一音重叠：前音延续到 $prevEnd" +
                            (previousAtOnset?.let { "（事件 ${it.event.id}）" } ?: ""),
                        "onset>=$prevEnd", onset.toString(),
                        "voice=$voice event=${offending.event.id} bbox=${offending.event.bbox.asList()}",
                        offending.event.bbox,
                    )
                }
                if (prevEnd == null || maxEnd > prevEnd) {
                    previousEnd = maxEnd
                    previousAtOnset = group.maxByOrNull { it.end }
                }
            }
        }
    }

    private data class TimedEvent(
        val measure: Int,
        val event: RecognitionEvent,
        val onset: Rational,
        val duration: Rational,
    ) {
        val end: Rational get() = onset + duration
    }

    // ---------------------------------------------------------------- R-06

    private fun checkR06Ties(
        result: LineResult,
        incoming: List<OpenTie>,
        isFinalLine: Boolean,
        e: Emitter,
    ): List<OpenTie> {
        val open = incoming.toMutableList()
        for (measure in result.measures) {
            for (event in measure.events) {
                val tie = event.tie ?: continue
                val pitch = pitchOf(event)
                if (event.kind != "note" || pitch == null) {
                    e.add(
                        "R-06", measure.number,
                        "事件 ${event.id} 带延音线标记但不是音高齐全的 note",
                        "note with step/alter/octave", "kind=${event.kind}",
                        "event=${event.id} bbox=${event.bbox.asList()}", event.bbox,
                    )
                    continue
                }
                if (tie.stop) {
                    val idx = open.indexOfFirst { it.pitch == pitch }
                    if (idx < 0) {
                        e.add(
                            "R-06", measure.number,
                            "延音线 stop 事件 ${event.id}（${pitchLabel(pitch)}）没有同音高的前置 start",
                            pitchLabel(pitch), "no matching open tie",
                            "event=${event.id} bbox=${event.bbox.asList()}", event.bbox,
                        )
                    } else {
                        open.removeAt(idx)
                    }
                }
                if (tie.start) open += OpenTie(pitch, measure.number, event.id, event.bbox)
            }
        }
        if (isFinalLine) {
            for (o in open) {
                e.add(
                    "R-06", o.measure,
                    "延音线 start 事件 ${o.eventId}（${pitchLabel(o.pitch)}）到本行末尾仍未闭合",
                    "matched tie stop", "open tie",
                    "event=${o.eventId} bbox=${o.bbox?.asList()}", o.bbox,
                )
            }
            return emptyList()
        }
        return open
    }

    // ---------------------------------------------------------------- R-07

    private fun checkR07Slurs(result: LineResult, incomingOpen: Int, isFinalLine: Boolean, e: Emitter): Int {
        var open = incomingOpen
        for (measure in result.measures) {
            for (event in measure.events) {
                val slur = event.slur ?: continue
                if (event.kind != "note") {
                    e.add(
                        "R-07", measure.number,
                        "连音线端点事件 ${event.id} 不是音符（kind=${event.kind}）",
                        "note", event.kind,
                        "event=${event.id} bbox=${event.bbox.asList()}", event.bbox,
                    )
                    continue
                }
                val before = open
                if (slur.stop) {
                    if (before > 0) {
                        open = before - 1
                    } else if (!slur.start) {
                        e.add(
                            "R-07", measure.number,
                            "连音线 stop 事件 ${event.id} 没有对应的 start",
                            "open slur", "unmatched stop",
                            "event=${event.id} bbox=${event.bbox.asList()}", event.bbox,
                        )
                    }
                }
                if (slur.start) {
                    // 同一个音同时 start+stop 且此前没有打开的线：合法的一音弧；
                    // 若此前有打开的线，则先闭合旧的再打开新的，open 保持 before。
                    if (!(slur.stop && before == 0)) open += 1
                }
            }
        }
        if (isFinalLine && open > 0) {
            e.add(
                "R-07", null,
                "本行末尾仍有 $open 个连音线 start 未闭合",
                "0", open.toString(), "open_slur_depth=$open",
            )
            return 0
        }
        return open
    }

    // ---------------------------------------------------------------- R-08

    private fun checkR08FingeringOwnership(result: LineResult, e: Emitter) {
        val left = setOf("1", "2", "3", "4")
        val right = setOf("p", "i", "m", "a")
        for (measure in result.measures) {
            for (event in measure.events) {
                if (event.fingerLeft != null) {
                    when {
                        event.kind != "note" -> e.add(
                            "R-08", measure.number,
                            "指法圈号只能归属音符，事件 ${event.id} 是 ${event.kind} 却带 finger_left=${event.fingerLeft}",
                            "note", event.kind, "event=${event.id} finger_left=${event.fingerLeft}", event.bbox,
                        )
                        event.fingerLeft !in left -> e.add(
                            "R-08", measure.number,
                            "事件 ${event.id} 的 finger_left=\"${event.fingerLeft}\" 不是 1..4",
                            "1|2|3|4", event.fingerLeft, "event=${event.id}", event.bbox,
                        )
                    }
                }
                if (event.fingerRight != null) {
                    when {
                        event.kind != "note" -> e.add(
                            "R-08", measure.number,
                            "右手字母只能归属音符，事件 ${event.id} 是 ${event.kind} 却带 finger_right=${event.fingerRight}",
                            "note", event.kind, "event=${event.id} finger_right=${event.fingerRight}", event.bbox,
                        )
                        event.fingerRight !in right -> e.add(
                            "R-08", measure.number,
                            "事件 ${event.id} 的 finger_right=\"${event.fingerRight}\" 不是 p/i/m/a",
                            "p|i|m|a", event.fingerRight, "event=${event.id}", event.bbox,
                        )
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- R-09

    private fun checkR09RequiredFields(result: LineResult, context: ValidationContext, e: Emitter) {
        if (result.schemaVersion !in RecognitionSchemaVersions.SUPPORTED_LINE_RESULTS) {
            e.add(
                "R-09", null, "LineResult.schemaVersion 非法",
                RecognitionSchemaVersions.SUPPORTED_LINE_RESULTS.sorted().joinToString("|"), result.schemaVersion, null,
            )
        }
        if (result.schemaVersion == RecognitionSchemaVersions.LINE_RESULT && result.observations.isNotEmpty()) {
            e.add("R-09", null, "LineResult 1.0 不得携带 observations", "empty observations", "non-empty", null)
        }
        if (result.coordinateSpace != "line_crop_normalized") {
            e.add("R-09", null, "coordinateSpace 必须是 line_crop_normalized", "line_crop_normalized", result.coordinateSpace, null)
        }
        if (!Regex("^p[0-9]{3}-s[0-9]{2}$").matches(result.systemId)) {
            e.add("R-09", null, "systemId 不符合 pNNN-sNN", "pNNN-sNN", result.systemId, null)
        } else {
            val pageNumber = result.systemId.substring(1, 4).toIntOrNull()
            if (pageNumber != context.pageIndex) {
                e.add(
                    "R-09", null,
                    "systemId 的页序号与 ValidationContext.pageIndex 不一致",
                    context.pageIndex.toString(), pageNumber?.toString(),
                    "systemId=${result.systemId}",
                )
            }
        }
        if (!Regex("^[0-9a-f]{64}$").matches(result.cropSha256)) {
            e.add("R-09", null, "cropSha256 不是 64 位小写 hex", "64 lowercase hex", result.cropSha256, null)
        }
        if (result.modelId.isBlank()) e.add("R-09", null, "modelId 不能为空", "nonblank", result.modelId, null)
        if (result.promptVersion.isBlank()) e.add("R-09", null, "promptVersion 不能为空", "nonblank", result.promptVersion, null)
        if (result.clef.sign !in setOf("G", "F", "C") || result.clef.line !in 1..5 || result.clef.octaveChange !in -2..2) {
            e.add("R-09", null, "clef 字段非法", "valid clef", clefLabel(result.clef), null)
        }
        if (result.key.fifths !in -7..7 || result.key.mode !in setOf(null, "major", "minor")) {
            e.add("R-09", null, "key 字段非法", "fifths -7..7, mode major/minor/null", keyLabel(result.key), null)
        }
        if (result.time.beats !in 1..64 || result.time.beatType !in setOf(1, 2, 4, 8, 16, 32)) {
            e.add("R-09", null, "time 字段非法", "valid time", timeLabel(result.time), null)
        }

        val eventIds = mutableSetOf<String>()
        val eventKinds = mutableMapOf<String, String>()
        val measureNumbers = result.measures.map { it.number }.toSet()
        for (measure in result.measures) {
            if (measure.number < 0) {
                e.add("R-09", null, "小节号不能为负", ">=0", measure.number.toString(), null)
            }
            for (event in measure.events) {
                val path = "event=${event.id}"
                eventKinds[event.id] = event.kind
                if (event.id.isBlank()) {
                    e.add("R-09", measure.number, "事件 id 不能为空", "nonblank", event.id, null)
                } else if (!eventIds.add(event.id)) {
                    e.add("R-09", measure.number, "事件 id 在行内重复：${event.id}", "unique event id", event.id, path)
                }
                if (event.kind !in setOf("note", "rest")) {
                    e.add("R-09", measure.number, "事件 ${event.id} 的 kind=${event.kind} 非法", "note|rest", event.kind, path)
                }
                when (event.kind) {
                    "note" -> {
                        if (event.step == null || event.alter == null || event.octave == null) {
                            e.add("R-09", measure.number, "音符 ${event.id} 缺少 step/alter/octave", "all present", "missing", path)
                        } else if (event.step !in setOf("A", "B", "C", "D", "E", "F", "G") ||
                            event.alter !in -2..2 || event.octave !in 0..9
                        ) {
                            e.add("R-09", measure.number, "音符 ${event.id} 的音高字段越界", "valid pitch", pitchOf(event)?.let(::pitchLabel), path)
                        }
                        if (event.rest) {
                            e.add("R-09", measure.number, "kind=note 的事件 ${event.id} 却 rest=true", "rest=false", "true", path)
                        }
                    }
                    "rest" -> {
                        if (!event.rest) {
                            e.add("R-09", measure.number, "kind=rest 的事件 ${event.id} 却 rest=false", "rest=true", "false", path)
                        }
                        if (event.step != null || event.alter != null || event.octave != null) {
                            e.add("R-09", measure.number, "休止事件 ${event.id} 不应携带音高字段", "step/alter/octave=null", "present", path)
                        }
                    }
                }
                if (event.voice.isBlank()) e.add("R-09", measure.number, "事件 ${event.id} voice 为空", "nonblank", event.voice, path)
                if (event.staff !in 1..8) e.add("R-09", measure.number, "事件 ${event.id} staff 越界", "1..8", event.staff.toString(), path)
                if (event.dots !in 0..3) e.add("R-09", measure.number, "事件 ${event.id} dots 越界", "0..3", event.dots.toString(), path)
                if (!event.confidence.isFinite() || event.confidence !in 0.0..1.0) {
                    e.add("R-09", measure.number, "事件 ${event.id} confidence 越界/非有限", "0..1 finite", event.confidence.toString(), path)
                }
                if (!validBox(event.bbox)) {
                    e.add("R-09", measure.number, "事件 ${event.id} 的 bbox 不在 [0,1] 或宽高<=0", "valid normalized bbox", event.bbox.toString(), path)
                }
            }
            val textIds = mutableSetOf<String>()
            for (text in measure.texts) {
                if (text.id.isBlank() || !textIds.add(text.id)) {
                    e.add("R-09", measure.number, "文字 id 为空或重复：\"${text.id}\"", "unique nonblank", text.id, null)
                }
                if (!validBox(text.bbox)) {
                    e.add("R-09", measure.number, "文字 ${text.id} bbox 非法", "valid normalized bbox", text.bbox.toString(), null)
                }
                if (!text.confidence.isFinite() || text.confidence !in 0.0..1.0) {
                    e.add("R-09", measure.number, "文字 ${text.id} confidence 越界/非有限", "0..1 finite", text.confidence.toString(), null)
                }
            }
            val unknownIds = mutableSetOf<String>()
            for (symbol in measure.unknownSymbols) {
                if (symbol.id.isBlank() || !unknownIds.add(symbol.id)) {
                    e.add("R-09", measure.number, "未知符号 id 为空或重复：\"${symbol.id}\"", "unique nonblank", symbol.id, null)
                }
                if (!validBox(symbol.bbox)) {
                    e.add("R-09", measure.number, "未知符号 ${symbol.id} bbox 非法", "valid normalized bbox", symbol.bbox.toString(), null)
                }
                if (!symbol.confidence.isFinite() || symbol.confidence !in 0.0..1.0) {
                    e.add("R-09", measure.number, "未知符号 ${symbol.id} confidence 越界/非有限", "0..1 finite", symbol.confidence.toString(), null)
                }
            }
        }
        val observationIds = mutableSetOf<String>()
        for ((index, obs) in result.observations.withIndex()) {
            val path = "observations[$index](${obs.id})"
            if (obs.id.isBlank() || !observationIds.add(obs.id)) {
                e.add("R-09", null, "观察项 id 为空或重复：\"${obs.id}\"", "unique nonblank", obs.id, path)
            }
            if (!validBox(obs.bbox)) {
                e.add("R-09", null, "观察项 $path bbox 非法", "valid normalized bbox", obs.bbox.toString(), path)
            }
            if (!obs.confidence.isFinite() || obs.confidence !in 0.0..1.0) {
                e.add("R-09", null, "观察项 $path confidence 越界/非有限", "0..1 finite", obs.confidence.toString(), path)
            }
            if (obs.requiresEventReference && obs.eventIds.isEmpty()) {
                e.add("R-09", null, "观察项 $path kind=${obs.kind} 至少需要 1 个事件引用", ">=1 event_id", "empty", path)
            }
            val referenced = mutableSetOf<String>()
            for (eventId in obs.eventIds) {
                if (!referenced.add(eventId)) {
                    e.add("R-09", null, "观察项 $path 重复引用事件 $eventId", "unique event_ids", eventId, path)
                }
                val targetKind = eventKinds[eventId]
                if (targetKind == null) {
                    e.add("R-09", null, "观察项 $path 引用了不存在的事件 $eventId", "existing event id", eventId, path)
                } else if (obs.noteSubjectsOnly && targetKind != "note") {
                    e.add(
                        "R-09", null, "观察项 $path kind=${obs.kind} 只能引用 note 事件，$eventId 是 $targetKind",
                        "note", targetKind, path,
                    )
                }
            }
        }
        val uncertaintyIds = mutableSetOf<String>()
        for (u in result.uncertainties) {
            if (u.id.isBlank() || !uncertaintyIds.add(u.id)) {
                e.add("R-09", u.measure, "不确定项 id 为空或重复：\"${u.id}\"", "unique nonblank", u.id, null)
            }
            if (u.reason.isBlank()) e.add("R-09", u.measure, "不确定项 ${u.id} reason 为空", "nonblank", u.reason, null)
            if (u.kind !in setOf("illegible", "ambiguous", "model_reported", "missing_evidence")) {
                e.add("R-09", u.measure, "不确定项 ${u.id} kind=${u.kind} 非法", "valid uncertainty kind", u.kind, null)
            }
            if (u.eventId != null && u.eventId !in eventIds) {
                e.add("R-09", u.measure, "不确定项 ${u.id} 引用了不存在的事件 ${u.eventId}", "existing event id", u.eventId, null)
            }
            if (u.measure != null && u.measure !in measureNumbers) {
                e.add("R-09", u.measure, "不确定项 ${u.id} 引用了本行不存在的小节 ${u.measure}", "existing measure", u.measure.toString(), null)
            }
            if (u.bbox != null && !validBox(u.bbox)) {
                e.add("R-09", u.measure, "不确定项 ${u.id} bbox 非法", "valid normalized bbox", u.bbox.toString(), null)
            }
        }
    }

    // ---------------------------------------------------------------- R-10

    private fun checkR10Durations(result: LineResult, e: Emitter) {
        for (measure in result.measures) {
            for (event in measure.events) {
                val duration = event.duration
                val parsed = duration?.let(::parseRational)
                if (duration != null && parsed == null) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的 duration=\"$duration\" 不是 schema 合法有理数",
                        "rational", duration, "event=${event.id}", event.bbox,
                    )
                } else if (parsed != null && !parsed.isPositive) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的 duration=$parsed 必须为正",
                        ">0", parsed.toString(), "event=${event.id}", event.bbox,
                    )
                }
                val tuplet = event.tuplet
                if (tuplet != null && (tuplet.actual < 1 || tuplet.normal < 1)) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的 tuplet ${tuplet.actual}:${tuplet.normal} 非法",
                        "actual>=1, normal>=1", "${tuplet.actual}:${tuplet.normal}", "event=${event.id}", event.bbox,
                    )
                }
                val type = event.type
                if (type != null && type !in TYPE_DURATIONS) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的 type=\"$type\" 不在合法时值集合",
                        TYPE_DURATIONS.keys.joinToString("|"), type, "event=${event.id}", event.bbox,
                    )
                }
                if (event.dots !in 0..3) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的附点数 dots=${event.dots} 非法",
                        "0..3", event.dots.toString(), "event=${event.id}", event.bbox,
                    )
                }
                if (event.grace || type == null || type !in TYPE_DURATIONS) continue
                if (event.dots !in 0..3 || tuplet?.let { it.actual < 1 || it.normal < 1 } == true) continue
                val expected = expectedDuration(TYPE_DURATIONS.getValue(type), event.dots, tuplet?.actual ?: 1, tuplet?.normal ?: 1)
                if (duration == null) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的 type=$type 推导时值应为 $expected，但 duration=null",
                        expected.toString(), "null", "event=${event.id}", event.bbox,
                    )
                } else if (parsed != null && parsed.isPositive && parsed != expected) {
                    e.add(
                        "R-10", measure.number,
                        "事件 ${event.id} 的 duration=$parsed 与 type=$type dots=${event.dots} " +
                            "tuplet=${tuplet?.let { "${it.actual}:${it.normal}" } ?: "none"} 推导的 $expected 不等",
                        expected.toString(), parsed.toString(),
                        "event=${event.id} type=$type dots=${event.dots}", event.bbox,
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- R-11

    private fun checkR11TextPlacement(result: LineResult, e: Emitter) {
        data class Region(val id: String, val kind: String, val measure: Int, val bbox: BBox)
        val regions = mutableListOf<Region>()
        for (m in result.measures) {
            for (t in m.texts) if (validBox(t.bbox)) regions += Region(t.id, "text", m.number, t.bbox)
            for (s in m.unknownSymbols) if (validBox(s.bbox)) regions += Region(s.id, "unknown", m.number, s.bbox)
        }
        for (i in regions.indices) {
            for (j in i + 1 until regions.size) {
                val a = regions[i]
                val b = regions[j]
                val iw = min(a.bbox.x1, b.bbox.x1) - max(a.bbox.x0, b.bbox.x0)
                val ih = min(a.bbox.y1, b.bbox.y1) - max(a.bbox.y0, b.bbox.y0)
                if (iw <= 0 || ih <= 0) continue
                val inter = iw * ih
                val minArea = min(a.bbox.width * a.bbox.height, b.bbox.width * b.bbox.height)
                if (minArea <= 0) continue
                val ratio = inter / minArea
                if (ratio >= config.elementOverlapRatio) {
                    e.add(
                        "R-11", max(a.measure, b.measure),
                        "文字/符号 ${a.kind}:${a.id} 与 ${b.kind}:${b.id} 的 bbox 重叠占较小框 " +
                            "${(ratio * 1000).toInt() / 10.0}%（>=${config.elementOverlapRatio * 100}%）",
                        config.elementOverlapRatio, ratio,
                        "bbox_a=${a.bbox.asList()} bbox_b=${b.bbox.asList()}",
                        severity = "warning",
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- R-12

    private fun checkR12UnknownSymbols(result: LineResult, e: Emitter) {
        for (measure in result.measures) {
            for (symbol in measure.unknownSymbols) {
                e.add(
                    "R-12", measure.number,
                    "未识别符号 ${symbol.id}：${symbol.description ?: "（无描述）"}",
                    "unknownSymbols 为空", symbol.description ?: symbol.id,
                    "symbol_id=${symbol.id} bbox=${symbol.bbox.asList()} confidence=${symbol.confidence}",
                    symbol.bbox,
                    severity = "warning",
                )
            }
        }
    }

    // ---------------------------------------------------------------- R-13

    private fun checkR13LineContinuity(result: LineResult, context: ValidationContext, e: Emitter) {
        val expected = context.initialAttributes
        val diffs = mutableListOf<String>()
        if (result.clef != expected.clef) diffs += "clef:${clefLabel(expected.clef)}->${clefLabel(result.clef)}"
        if (result.key != expected.key) diffs += "key:${keyLabel(expected.key)}->${keyLabel(result.key)}"
        if (result.time != expected.time) diffs += "time:${timeLabel(expected.time)}->${timeLabel(result.time)}"
        if (diffs.isNotEmpty()) {
            val prev = context.previousLineEndAttributes
            val changedAtCaller = prev != null && context.initialAttributes != prev
            e.add(
                "R-13", result.measures.firstOrNull()?.number,
                "本行起始谱号/调号/拍号与页间期望不延续：" + diffs.joinToString("; "),
                attributesLabel(expected), attributesLabel(LineAttributes(result.clef, result.key, result.time)),
                "expected=context.initialAttributes; previousLineEnd=${prev?.let(::attributesLabel)}; " +
                    "callerMarkedLineStartChange=$changedAtCaller",
            )
        }
    }

    // ---------------------------------------------------------------- utilities

    private class Emitter(private val systemId: String, private val pageIndex: Int) {
        private val out = mutableListOf<Violation>()
        val r04Subcases = mutableListOf<R04ViolationSubcase>()

        val violations: List<Violation> get() = out

        fun add(
            code: String,
            measure: Int?,
            message: String,
            expected: Any?,
            actual: Any?,
            details: String?,
            localBbox: BBox? = null,
            severity: String = "error",
            subcase: R04Subcase? = null,
        ) {
            val detailsWithBox = if (localBbox == null) details else listOfNotNull(details, "line_bbox=${localBbox.asList()}").joinToString("; ")
            val id = "v-$systemId-${out.size + 1}".let { base -> if (out.any { it.id == base }) "$base-${out.size + 1}" else base }
            out += Violation(
                id = id,
                code = code,
                severity = severity,
                pageIndex = pageIndex,
                systemId = systemId,
                measure = measure,
                bboxInPage = null,
                message = message,
                evidence = ViolationEvidence(expected = expected, actual = actual, details = detailsWithBox),
            )
            if (subcase != null) r04Subcases += R04ViolationSubcase(id, subcase)
        }
    }

    private companion object {
        val TYPE_DURATIONS = mapOf(
            "breve" to Rational.of(8, 1),
            "whole" to Rational.of(4, 1),
            "half" to Rational.of(2, 1),
            "quarter" to Rational.of(1, 1),
            "eighth" to Rational.of(1, 2),
            "16th" to Rational.of(1, 4),
            "32nd" to Rational.of(1, 8),
            "64th" to Rational.of(1, 16),
        )

        fun parseRational(text: String): Rational? = Rational.parse(text)

        fun capacity(time: TimeSignature): Rational =
            Rational.of(time.beats.toLong() * 4L, time.beatType.toLong())

        fun expectedDuration(base: Rational, dots: Int, actual: Int, normal: Int): Rational {
            var factor = Rational.ZERO
            var step = Rational.of(1, 1)
            for (i in 0..dots) {
                factor += step
                step = step * Rational.of(1, 2)
            }
            return base * factor * Rational.of(normal.toLong(), actual.toLong())
        }

        fun durationOf(event: RecognitionEvent): Rational? {
            val dur = event.duration?.let(::parseRational) ?: return null
            return if (dur.isPositive) dur else null
        }

        fun pitchOf(event: RecognitionEvent): TiePitch? {
            val step = event.step ?: return null
            val alter = event.alter ?: return null
            val octave = event.octave ?: return null
            if (step !in setOf("A", "B", "C", "D", "E", "F", "G") || alter !in -2..2 || octave !in 0..9) return null
            return TiePitch(step, alter, octave)
        }

        fun pitchLabel(p: TiePitch): String = buildString {
            append(p.step)
            when {
                p.alter > 0 -> repeat(p.alter) { append('#') }
                p.alter < 0 -> repeat(-p.alter) { append('b') }
            }
            append(p.octave)
        }

        fun validBox(b: BBox): Boolean =
            b.x0.isFinite() && b.y0.isFinite() && b.x1.isFinite() && b.y1.isFinite() &&
                b.x0 in 0.0..1.0 && b.y0 in 0.0..1.0 && b.x1 in 0.0..1.0 && b.y1 in 0.0..1.0 &&
                b.x1 > b.x0 && b.y1 > b.y0

        fun clefLabel(c: Clef) = "${c.sign}/${c.line}/oct=${c.octaveChange}"
        fun keyLabel(k: KeySignature) = "fifths=${k.fifths},mode=${k.mode}"
        fun timeLabel(t: TimeSignature) = "${t.beats}/${t.beatType}"
        fun attributesLabel(a: LineAttributes) =
            "clef=${clefLabel(a.clef)};key=${keyLabel(a.key)};time=${timeLabel(a.time)}"
    }
}
