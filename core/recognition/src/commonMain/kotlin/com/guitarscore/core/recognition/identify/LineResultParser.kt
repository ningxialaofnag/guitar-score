package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.FingerRightObservation
import com.guitarscore.core.recognition.contracts.GlissandoObservation
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineObservation
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.OctaveShiftObservation
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionHairpin
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.RecognitionTempo
import com.guitarscore.core.recognition.contracts.RecognitionTechniqueText
import com.guitarscore.core.recognition.contracts.RecognitionText
import com.guitarscore.core.recognition.contracts.Slur
import com.guitarscore.core.recognition.contracts.StemObservation
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.contracts.TupletGroupObservation
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.contracts.VoltaObservation

/** 严格解析 LineResult 时失败；路径是 JSON 路径（如 `$.measures[0].events[2].bbox`）。 */
class LineResultParseException(val path: String, detail: String) :
    Exception("$path: $detail")

/**
 * 按冻结契约 `contracts/recognition/schema/line-result.schema.json` 解析 S2 模型输出（V21-201）。
 *
 * - 所有字段按 schema 必填（包括可空字段）；缺失与 null 不混同；
 * - 每个对象拒绝 schema 之外的字段；
 * - 枚举、数值范围、整数性、hex、rational、bbox 值域与 x1>x0 / y1>y0 都检查；
 * - 不接受 Markdown 围栏、解释文字或尾随内容；
 * - 不修补字段、不猜缺项，解析失败由调用器按次数上限处理。
 */
object LineResultParser {
    private val SYSTEM_ID = Regex("^p[0-9]{3}-s[0-9]{2}$")
    private val RATIONAL = Regex("^(0|-?[1-9][0-9]*)(/[1-9][0-9]*)?$")
    private val HEX64 = Regex("^[0-9a-f]{64}$")

    private val ROOT_KEYS_1_0 = setOf(
        "schema_version", "system_id", "crop_sha256", "model_id", "model_version", "prompt_version",
        "coordinate_space", "clef", "key", "time", "measures", "uncertainties",
    )
    private val ROOT_KEYS_1_1 = ROOT_KEYS_1_0 + "observations"
    /** RFC-2026-019/023 additive optional top-level properties; old 1.1 payloads omit them. */
    private val ROOT_OPTIONAL_KEYS_1_1 = setOf("hairpins", "technique_texts")
    private val HAIRPIN_KEYS = setOf(
        "id", "kind", "from_measure_index", "to_measure_index", "from_x", "to_x", "bbox", "confidence",
    )
    private val HAIRPIN_KINDS = setOf("crescendo", "diminuendo")
    private val TECHNIQUE_TEXT_KEYS = setOf(
        "id", "text", "from_measure_index", "to_measure_index", "from_x", "to_x", "bbox", "confidence",
    )
    private val OBSERVATION_KEYS = setOf("id", "kind", "bbox", "confidence", "event_ids")
    private val EVENT_KEYS = setOf(
        "id", "kind", "step", "alter", "octave", "duration", "type", "dots", "rest", "grace", "voice",
        "staff", "onset", "tie", "slur", "tuplet", "notehead", "finger_left", "finger_right", "tech",
        "bbox", "confidence",
    )
    private val EVENT_OPTIONAL_KEYS = setOf("grace_slash", "dynamic", "articulations")
    private val MEASURE_KEYS = setOf(
        "number", "barline_end", "attributes", "events", "texts", "unknown_symbols", "warnings",
    )
    /** RFC-2026-018 additive optional measure property; old 1.1 payloads omit it. */
    private val MEASURE_OPTIONAL_KEYS = setOf("tempo")
    private val TEMPO_KEYS = setOf("id", "bpm", "beat_unit", "qualifier", "bbox", "confidence")
    private val TEMPO_BEAT_UNITS = setOf("whole", "half", "quarter", "eighth", "16th", "32nd", "64th")
    private val UNCERTAINTY_KEYS = setOf("id", "measure", "event_id", "bbox", "reason", "kind")

    fun parse(text: String, maxChars: Int = StrictJson.DEFAULT_MAX_CHARS): LineResult {
        val root = try {
            StrictJson.parse(text, maxChars = maxChars)
        } catch (e: JsonSyntaxException) {
            throw LineResultParseException("$", e.message ?: "JSON 语法错误")
        }
        return decode(root)
    }

    internal fun decode(root: RJson): LineResult {
        val rootFields = (root as? RJson.Obj)?.fields ?: fail("$", "期待对象")
        val schemaVersion = string(rootFields, "schema_version", "$", requireNonEmpty = true)
        val is11 = when (schemaVersion) {
            RecognitionSchemaVersions.LINE_RESULT -> false
            RecognitionSchemaVersions.LINE_RESULT_1_1 -> true
            else -> fail(
                "$.schema_version",
                "不支持的值 '$schemaVersion'，应为 '${RecognitionSchemaVersions.LINE_RESULT}' 或 '${RecognitionSchemaVersions.LINE_RESULT_1_1}'",
            )
        }
        val m = exactObject(
            root, "$",
            if (is11) ROOT_KEYS_1_1 else ROOT_KEYS_1_0,
            if (is11) ROOT_OPTIONAL_KEYS_1_1 else emptySet(),
        )
        val systemId = string(m, "system_id", "$", requireNonEmpty = true)
        if (!SYSTEM_ID.matches(systemId)) fail("$.system_id", "不符合 pNNN-sNN：'$systemId'")
        val cropSha256 = string(m, "crop_sha256", "$", requireNonEmpty = true)
        if (!HEX64.matches(cropSha256)) fail("$.crop_sha256", "应为 64 位小写 hex")
        val modelId = string(m, "model_id", "$", requireNonEmpty = true)
        val modelVersion = nullableString(m, "model_version", "$")
        val promptVersion = string(m, "prompt_version", "$", requireNonEmpty = true)
        val coordinateSpace = string(m, "coordinate_space", "$", requireNonEmpty = true)
        if (coordinateSpace != "line_crop_normalized") {
            fail("$.coordinate_space", "只允许 line_crop_normalized，实际 '$coordinateSpace'")
        }
        val clef = decodeClef(m.getValue("clef"), "$.clef")
        val key = decodeKey(m.getValue("key"), "$.key")
        val time = decodeTime(m.getValue("time"), "$.time")
        val measures = array(m, "measures", "$").mapIndexed { i, v ->
            decodeMeasure(v, "$.measures[$i]")
        }
        val uncertainties = array(m, "uncertainties", "$").mapIndexed { i, v ->
            decodeUncertainty(v, "$.uncertainties[$i]")
        }
        val observations = if (is11) decodeObservations(m, measures) else emptyList()
        val hairpins = if (is11) decodeHairpins(m, measures.size) else emptyList()
        val techniqueTexts = if (is11) decodeTechniqueTexts(m, measures.size) else emptyList()
        return LineResult(
            systemId = systemId,
            cropSha256 = cropSha256,
            modelId = modelId,
            modelVersion = modelVersion,
            promptVersion = promptVersion,
            clef = clef,
            key = key,
            time = time,
            measures = measures,
            uncertainties = uncertainties,
            schemaVersion = schemaVersion,
            coordinateSpace = coordinateSpace,
            observations = observations,
            hairpins = hairpins,
            techniqueTexts = techniqueTexts,
        )
    }

    /**
     * RFC-2026-023 printed technique texts.  Absent = empty; a present value
     * must be the exact complete object.  Measure indices must address this
     * line's measures and the printed span must be left-to-right.
     */
    private fun decodeTechniqueTexts(
        m: Map<String, RJson>,
        measureCount: Int,
    ): List<RecognitionTechniqueText> {
        val raw = m["technique_texts"] ?: return emptyList()
        val ids = mutableSetOf<String>()
        return array(m, "technique_texts", "$").mapIndexed { i, v ->
            val path = "$.technique_texts[$i]"
            val o = exactObject(v, path, TECHNIQUE_TEXT_KEYS)
            val id = string(o, "id", path, requireNonEmpty = true)
            if (!ids.add(id)) fail("$path.id", "technique_text id 重复：'$id'")
            val text = string(o, "text", path, requireNonEmpty = true)
            val from = integer(o, "from_measure_index", path, 0, Int.MAX_VALUE)
            val to = integer(o, "to_measure_index", path, 0, Int.MAX_VALUE)
            if (from >= measureCount) fail("$path.from_measure_index", "越界：本行只有 $measureCount 个小节")
            if (to >= measureCount) fail("$path.to_measure_index", "越界：本行只有 $measureCount 个小节")
            if (to < from) fail("$path.to_measure_index", "不能早于 from_measure_index")
            val fromX = number(o, "from_x", path, 0.0, 1.0)
            val toX = number(o, "to_x", path, 0.0, 1.0)
            if (!(fromX < toX)) fail("$path.to_x", "必须大于 from_x（印刷自左向右）")
            RecognitionTechniqueText(
                id = id,
                text = text,
                fromMeasureIndex = from,
                toMeasureIndex = to,
                fromX = fromX,
                toX = toX,
                bbox = strictBox(o.getValue("bbox"), "$path.bbox"),
                confidence = number(o, "confidence", path, 0.0, 1.0),
            )
        }
    }

    /**
     * RFC-2026-019 printed hairpins.  Absent = empty; a present value must be
     * the exact complete object.  Measure indices must address this line's
     * measures and the printed span must be left-to-right (from_x < to_x).
     */
    private fun decodeHairpins(
        m: Map<String, RJson>,
        measureCount: Int,
    ): List<RecognitionHairpin> {
        val raw = m["hairpins"] ?: return emptyList()
        val ids = mutableSetOf<String>()
        return array(m, "hairpins", "$").mapIndexed { i, v ->
            val path = "$.hairpins[$i]"
            val o = exactObject(v, path, HAIRPIN_KEYS)
            val id = string(o, "id", path, requireNonEmpty = true)
            if (!ids.add(id)) fail("$path.id", "hairpin id 重复：'$id'")
            val from = integer(o, "from_measure_index", path, 0, Int.MAX_VALUE)
            val to = integer(o, "to_measure_index", path, 0, Int.MAX_VALUE)
            if (from >= measureCount) fail("$path.from_measure_index", "越界：本行只有 $measureCount 个小节")
            if (to >= measureCount) fail("$path.to_measure_index", "越界：本行只有 $measureCount 个小节")
            if (to < from) fail("$path.to_measure_index", "不能早于 from_measure_index")
            val fromX = number(o, "from_x", path, 0.0, 1.0)
            val toX = number(o, "to_x", path, 0.0, 1.0)
            if (!(fromX < toX)) fail("$path.to_x", "必须大于 from_x（印刷自左向右）")
            RecognitionHairpin(
                id = id,
                kind = enumString(o, "kind", path, HAIRPIN_KINDS),
                fromMeasureIndex = from,
                toMeasureIndex = to,
                fromX = fromX,
                toX = toX,
                bbox = strictBox(o.getValue("bbox"), "$path.bbox"),
                confidence = number(o, "confidence", path, 0.0, 1.0),
            )
        }
    }

    private data class ObservationBase(
        val id: String,
        val bbox: BBox,
        val confidence: Double,
        val eventIds: List<String>,
    )

    private fun decodeObservations(
        m: Map<String, RJson>,
        measures: List<RecognitionMeasure>,
    ): List<LineObservation> {
        val eventKinds = measures.flatMap { it.events }.associate { it.id to it.kind }
        val observationIds = mutableSetOf<String>()
        return array(m, "observations", "$").mapIndexed { i, v ->
            val path = "$.observations[$i]"
            val obs = decodeObservation(v, path)
            if (!observationIds.add(obs.id)) {
                fail("$path.id", "observation id 重复：'${obs.id}'")
            }
            if (obs.requiresEventReference && obs.eventIds.isEmpty()) {
                fail("$path.event_ids", "kind=${obs.kind} 至少需要 1 个事件引用")
            }
            obs.eventIds.forEachIndexed { j, eventId ->
                val targetKind = eventKinds[eventId]
                    ?: fail("$path.event_ids[$j]", "引用了不存在的事件 '$eventId'")
                if (obs.noteSubjectsOnly && targetKind != "note") {
                    fail("$path.event_ids[$j]", "kind=${obs.kind} 只能引用 note 事件，'$eventId' 是 $targetKind")
                }
            }
            obs
        }
    }

    private fun decodeObservation(v: RJson, path: String): LineObservation {
        val fields = (v as? RJson.Obj)?.fields ?: fail(path, "期待对象")
        val kind = string(fields, "kind", path, requireNonEmpty = true)
        val specificKeys = when (kind) {
            "accidental" -> setOf("glyph")
            "stem" -> setOf("direction")
            "octave_shift" -> setOf("direction", "octaves")
            "finger_left", "finger_right" -> setOf("value")
            "barre" -> setOf("fret", "from_string", "to_string", "position_label")
            "volta" -> setOf("ending_number")
            "tuplet_group" -> setOf("actual", "normal")
            "glissando" -> setOf("direction", "attachment", "slope")
            else -> fail("$path.kind", "非法观察项 kind '$kind'")
        }
        val m = exactObject(v, path, OBSERVATION_KEYS + specificKeys)
        val b = decodeObservationBase(m, path)
        return when (kind) {
            "accidental" -> AccidentalObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                glyph = enumString(m, "glyph", path, setOf("sharp", "flat", "natural", "double_sharp", "double_flat")),
            )
            "stem" -> StemObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                direction = enumString(m, "direction", path, setOf("up", "down")),
            )
            "finger_left" -> FingerLeftObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                value = enumString(m, "value", path, setOf("1", "2", "3", "4")),
            )
            "finger_right" -> FingerRightObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                value = enumString(m, "value", path, setOf("p", "i", "m", "a")),
            )
            "barre" -> BarreObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                fret = nullableInteger(m, "fret", path, 0, 20),
                fromString = nullableInteger(m, "from_string", path, 1, 6),
                toStringValue = nullableInteger(m, "to_string", path, 1, 6),
                positionLabel = nullableString(m, "position_label", path),
            )
            "volta" -> VoltaObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                endingNumber = integer(m, "ending_number", path, 1, 64),
            )
            "tuplet_group" -> TupletGroupObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                actual = integer(m, "actual", path, 1, 64),
                normal = integer(m, "normal", path, 1, 64),
            )
            "octave_shift" -> OctaveShiftObservation(
                b.id, b.bbox, b.confidence, b.eventIds,
                direction = enumString(m, "direction", path, setOf("up", "down")),
                octaves = integer(m, "octaves", path, 1, 2),
            )
            "glissando" -> {
                val observation = GlissandoObservation(
                    b.id, b.bbox, b.confidence, b.eventIds,
                    direction = enumString(m, "direction", path, setOf("ascending", "descending")),
                    attachment = enumString(m, "attachment", path, setOf("complete", "start", "stop")),
                    slope = number(m, "slope", path, -4.0, 4.0),
                )
                val eventCount = observation.eventIds.size
                when (observation.attachment) {
                    "complete" -> if (eventCount != 2) {
                        fail("$path.event_ids", "glissando complete 必须引用 2 个端点音符")
                    }
                    "start", "stop" -> if (eventCount != 1) {
                        fail("$path.event_ids", "glissando ${observation.attachment} 必须引用唯一附着音符")
                    }
                }
                if (observation.attachment == "complete" &&
                    observation.eventIds[0] == observation.eventIds[1]
                ) {
                    fail("$path.event_ids", "glissando complete 两端不能是同一事件")
                }
                observation
            }
            else -> fail("$path.kind", "非法观察项 kind '$kind'")
        }
    }

    /**
     * S4 提案只允许替换 accidental observation 时复用完整 observation 严格解码；
     * 其余类型或任何多余/缺少字段立即拒绝，不在这里做投影或补默认。
     */
    internal fun decodeAccidentalObservation(v: RJson, path: String): AccidentalObservation {
        val decoded = decodeObservation(v, path)
        if (decoded !is AccidentalObservation) {
            fail("$path.kind", "只允许 accidental observation，实际 kind=${decoded.kind}")
        }
        return decoded
    }

    private fun decodeObservationBase(m: Map<String, RJson>, path: String): ObservationBase {
        val id = string(m, "id", path, requireNonEmpty = true)
        val bbox = strictBox(m.getValue("bbox"), "$path.bbox")
        val confidence = number(m, "confidence", path, 0.0, 1.0)
        val eventIds = array(m, "event_ids", path).mapIndexed { j, raw ->
            val itemPath = "$path.event_ids[$j]"
            val s = (raw as? RJson.Str)?.value ?: fail(itemPath, "期待字符串")
            if (s.isEmpty()) fail(itemPath, "不能为空字符串")
            s
        }
        if (eventIds.toSet().size != eventIds.size) fail("$path.event_ids", "不能包含重复事件引用")
        return ObservationBase(id, bbox, confidence, eventIds)
    }

    private fun decodeClef(v: RJson, path: String): Clef {
        val m = exactObject(v, path, setOf("sign", "line", "octave_change"))
        return Clef(
            sign = enumString(m, "sign", path, setOf("G", "F", "C")),
            line = integer(m, "line", path, 1, 5),
            octaveChange = integer(m, "octave_change", path, -2, 2),
        )
    }

    private fun decodeKey(v: RJson, path: String): KeySignature {
        val m = exactObject(v, path, setOf("fifths", "mode"))
        val modeRaw = m.getValue("mode")
        val mode = when (modeRaw) {
            RJson.Null -> null
            is RJson.Str -> {
                if (modeRaw.value !in setOf("major", "minor")) fail("$path.mode", "只允许 major / minor / null")
                modeRaw.value
            }
            else -> fail("$path.mode", "期待字符串或 null")
        }
        return KeySignature(fifths = integer(m, "fifths", path, -7, 7), mode = mode)
    }

    private fun decodeTime(v: RJson, path: String): TimeSignature {
        val m = exactObject(v, path, setOf("beats", "beat_type"))
        val beats = integer(m, "beats", path, 1, 64)
        val beatType = integer(m, "beat_type", path, 1, 32)
        if (beatType !in setOf(1, 2, 4, 8, 16, 32)) {
            fail("$path.beat_type", "只允许 1/2/4/8/16/32")
        }
        return TimeSignature(beats = beats, beatType = beatType)
    }

    private fun decodeAttributes(v: RJson, path: String): LineAttributes {
        val m = exactObject(v, path, setOf("clef", "key", "time"))
        return LineAttributes(
            clef = decodeClef(m.getValue("clef"), "$path.clef"),
            key = decodeKey(m.getValue("key"), "$path.key"),
            time = decodeTime(m.getValue("time"), "$path.time"),
        )
    }

    private fun decodeMeasure(v: RJson, path: String): RecognitionMeasure {
        val m = exactObject(v, path, MEASURE_KEYS, MEASURE_OPTIONAL_KEYS)
        val attributesRaw = m.getValue("attributes")
        val attributes = if (attributesRaw == RJson.Null) null else decodeAttributes(attributesRaw, "$path.attributes")
        // tempo is an additive optional property on the published 1.1 measure.
        // Old payloads without it stay strictly accepted; a present value must
        // be a complete, in-range tempo object (no partial guesses).
        val tempo = when (val raw = m["tempo"]) {
            null, RJson.Null -> null
            is RJson.Obj -> decodeTempo(raw, "$path.tempo")
            else -> fail("$path.tempo", "期待对象或 null")
        }
        return RecognitionMeasure(
            number = integer(m, "number", path, 0, Int.MAX_VALUE),
            barlineEnd = enumString(
                m, "barline_end", path,
                setOf("single", "double", "final", "repeat_forward", "repeat_backward", "none", "unknown"),
            ),
            attributes = attributes,
            events = array(m, "events", path).mapIndexed { i, x -> decodeEvent(x, "$path.events[$i]") },
            texts = array(m, "texts", path).mapIndexed { i, x -> decodeText(x, "$path.texts[$i]") },
            unknownSymbols = array(m, "unknown_symbols", path).mapIndexed { i, x ->
                decodeUnknownSymbol(x, "$path.unknown_symbols[$i]")
            },
            warnings = stringArray(m, "warnings", path),
            tempo = tempo,
        )
    }

    private fun decodeTempo(v: RJson.Obj, path: String): RecognitionTempo {
        val m = exactObject(v, path, TEMPO_KEYS)
        val bpm = number(m, "bpm", path, 0.0, 600.0)
        if (bpm <= 0.0) fail("$path.bpm", "必须大于 0")
        val qualifierRaw = m.getValue("qualifier")
        val qualifier = when (qualifierRaw) {
            RJson.Null -> null
            is RJson.Str -> {
                if (qualifierRaw.value.length > 64) fail("$path.qualifier", "最多 64 个字符")
                qualifierRaw.value
            }
            else -> fail("$path.qualifier", "期待字符串或 null")
        }
        return RecognitionTempo(
            id = string(m, "id", path, requireNonEmpty = true),
            bpm = bpm,
            beatUnit = enumString(m, "beat_unit", path, TEMPO_BEAT_UNITS),
            qualifier = qualifier,
            bbox = strictBox(m.getValue("bbox"), "$path.bbox"),
            confidence = number(m, "confidence", path, 0.0, 1.0),
        )
    }

    internal fun decodeEvent(v: RJson, path: String): RecognitionEvent {
        val m = exactObject(v, path, EVENT_KEYS, EVENT_OPTIONAL_KEYS)
        val stepRaw = m.getValue("step")
        val step = if (stepRaw == RJson.Null) null else when (stepRaw) {
            is RJson.Str -> if (stepRaw.value in setOf("A", "B", "C", "D", "E", "F", "G")) stepRaw.value
                else fail("$path.step", "非法音名 '${stepRaw.value}'")
            else -> fail("$path.step", "期待字符串或 null")
        }
        val alter = nullableInteger(m, "alter", path, -2, 2)
        val octave = nullableInteger(m, "octave", path, 0, 9)
        val duration = nullableRational(m, "duration", path)
        val noteTypeRaw = m.getValue("type")
        val noteType = if (noteTypeRaw == RJson.Null) null else when (noteTypeRaw) {
            is RJson.Str -> if (noteTypeRaw.value in NOTE_TYPES) noteTypeRaw.value
                else fail("$path.type", "非法时值类型 '${noteTypeRaw.value}'")
            else -> fail("$path.type", "期待字符串或 null")
        }
        val onset = nullableRational(m, "onset", path)
        val tie = nullableObjectOrNull(m.getValue("tie"), "$path.tie")?.let { decodeTie(it, "$path.tie") }
        val slur = nullableObjectOrNull(m.getValue("slur"), "$path.slur")?.let { decodeSlur(it, "$path.slur") }
        val tuplet = nullableObjectOrNull(m.getValue("tuplet"), "$path.tuplet")?.let { decodeTuplet(it, "$path.tuplet") }
        val noteheadRaw = m.getValue("notehead")
        val notehead = if (noteheadRaw == RJson.Null) null else when (noteheadRaw) {
            is RJson.Str -> if (noteheadRaw.value in NOTEHEADS) noteheadRaw.value
                else fail("$path.notehead", "非法符头类型 '${noteheadRaw.value}'")
            else -> fail("$path.notehead", "期待字符串或 null")
        }
        val fingerLeftRaw = m.getValue("finger_left")
        val fingerLeft = if (fingerLeftRaw == RJson.Null) null else when (fingerLeftRaw) {
            is RJson.Str -> if (fingerLeftRaw.value in setOf("1", "2", "3", "4")) fingerLeftRaw.value
                else fail("$path.finger_left", "只允许 1/2/3/4 或 null")
            else -> fail("$path.finger_left", "期待字符串或 null")
        }
        val fingerRightRaw = m.getValue("finger_right")
        val fingerRight = if (fingerRightRaw == RJson.Null) null else when (fingerRightRaw) {
            is RJson.Str -> if (fingerRightRaw.value in setOf("p", "i", "m", "a")) fingerRightRaw.value
                else fail("$path.finger_right", "只允许 p/i/m/a 或 null")
            else -> fail("$path.finger_right", "期待字符串或 null")
        }
        val tech = nullableString(m, "tech", path)
        val grace = bool(m, "grace", path)
        // grace_slash is an additive optional property on the published 1.1
        // event.  Old 1.1 payloads without it remain strictly accepted;
        // unknown keys, non-boolean values and a non-null slash on a
        // non-grace event still fail closed.
        val graceSlash = when (val raw = m["grace_slash"]) {
            null, RJson.Null -> null
            is RJson.Bool -> {
                if (!grace) fail("$path.grace_slash", "非装饰音的 grace_slash 必须为 null")
                raw.value
            }
            else -> fail("$path.grace_slash", "期待布尔值或 null")
        }
        // dynamic is an additive optional property on the published 1.1
        // event.  Old 1.1 payloads without it remain strictly accepted;
        // unknown symbols and non-string values still fail closed.
        val dynamic = when (val raw = m["dynamic"]) {
            null, RJson.Null -> null
            is RJson.Str -> if (raw.value in DYNAMIC_SYMBOLS) raw.value
                else fail("$path.dynamic", "dynamic 只允许 p/pp/ppp/mp/mf/f/ff/fff 或 null")
            else -> fail("$path.dynamic", "期待字符串或 null")
        }
        // articulations is an additive optional property on the published 1.1
        // event (RFC-2026-016).  Missing/null means "no evidence supplied";
        // non-null must be a duplicate-free list from the fixed MusicXML
        // articulation vocabulary.  Unknown symbols and wrong types fail closed.
        val articulations = when (val raw = m["articulations"]) {
            null, RJson.Null -> null
            is RJson.Arr -> {
                val values = raw.items.mapIndexed { index, item ->
                    val text = (item as? RJson.Str)?.value
                        ?: fail("$path.articulations[$index]", "期待字符串")
                    if (text !in ARTICULATION_SYMBOLS) {
                        fail("$path.articulations[$index]", "非法演奏法 '$text'")
                    }
                    text
                }
                if (values.size > 8) fail("$path.articulations", "演奏法最多 8 项")
                if (values.toSet().size != values.size) fail("$path.articulations", "演奏法不得重复")
                values
            }
            else -> fail("$path.articulations", "期待数组或 null")
        }
        return RecognitionEvent(
            id = string(m, "id", path, requireNonEmpty = true),
            kind = enumString(m, "kind", path, setOf("note", "rest")),
            step = step,
            alter = alter,
            octave = octave,
            duration = duration,
            type = noteType,
            dots = integer(m, "dots", path, 0, 3),
            rest = bool(m, "rest", path),
            grace = grace,
            voice = string(m, "voice", path, requireNonEmpty = true),
            staff = integer(m, "staff", path, 1, 8),
            onset = onset,
            tie = tie,
            slur = slur,
            tuplet = tuplet,
            notehead = notehead,
            fingerLeft = fingerLeft,
            fingerRight = fingerRight,
            tech = tech,
            bbox = strictBox(m.getValue("bbox"), "$path.bbox"),
            confidence = number(m, "confidence", path, 0.0, 1.0),
            graceSlash = graceSlash,
            dynamic = dynamic,
            articulations = articulations,
        )
    }

    private val DYNAMIC_SYMBOLS = setOf("p", "pp", "ppp", "mp", "mf", "f", "ff", "fff")
    private val ARTICULATION_SYMBOLS = setOf(
        "tenuto", "staccato", "accent", "strong-accent", "marcato", "staccatissimo",
    )

    private fun decodeTie(v: RJson, path: String): Tie {
        // direction is an additive optional property on the published 1.1
        // tie object.  Old 1.1 payloads without it remain strictly accepted;
        // unknown keys and invalid direction values still fail closed.
        val o = v as? RJson.Obj ?: fail(path, "期待对象")
        val m = o.fields
        val required = setOf("start", "stop")
        val extra = m.keys - (required + "direction")
        if (extra.isNotEmpty()) fail(path, "多出字段 ${extra.sorted().joinToString()}")
        val missing = required - m.keys
        if (missing.isNotEmpty()) fail(path, "缺少必填字段 ${missing.sorted().joinToString()}")
        val direction = when (val raw = m["direction"]) {
            null -> null
            is RJson.Str -> if (raw.value in setOf("above", "below")) raw.value
                else fail("$path.direction", "只允许 above/below")
            else -> fail("$path.direction", "期待字符串")
        }
        return Tie(
            start = bool(m, "start", path),
            stop = bool(m, "stop", path),
            direction = direction,
        )
    }

    private fun decodeSlur(v: RJson, path: String): Slur {
        // direction is an additive optional property on the published 1.1
        // slur object.  Keep old 1.1 payloads strictly accepted; any unknown
        // key, missing required key, or invalid direction still fails closed.
        val o = v as? RJson.Obj ?: fail(path, "期待对象")
        val m = o.fields
        val required = setOf("start", "stop", "kind")
        val extra = m.keys - (required + "direction")
        if (extra.isNotEmpty()) fail(path, "多出字段 ${extra.sorted().joinToString()}")
        val missing = required - m.keys
        if (missing.isNotEmpty()) fail(path, "缺少必填字段 ${missing.sorted().joinToString()}")
        val direction = when (val raw = m["direction"]) {
            null -> null
            is RJson.Str -> if (raw.value in setOf("above", "below")) raw.value
                else fail("$path.direction", "只允许 above/below")
            else -> fail("$path.direction", "期待字符串")
        }
        return Slur(
            start = bool(m, "start", path),
            stop = bool(m, "stop", path),
            kind = nullableString(m, "kind", path),
            direction = direction,
        )
    }

    private fun decodeTuplet(v: RJson, path: String): Tuplet {
        val obj = v as? RJson.Obj ?: fail(path, "期待对象")
        val m = obj.fields
        val extra = m.keys - setOf("actual", "normal", "bracket")
        if (extra.isNotEmpty()) fail(path, "多出字段 ${extra.sorted().joinToString()}")
        val bracket = when (val raw = m["bracket"]) {
            null -> null
            is RJson.Bool -> raw.value
            else -> fail("$path.bracket", "期待布尔值")
        }
        return Tuplet(
            actual = integer(m, "actual", path, 1, Int.MAX_VALUE),
            normal = integer(m, "normal", path, 1, Int.MAX_VALUE),
            bracket = bracket,
        )
    }

    private fun decodeText(v: RJson, path: String): RecognitionText {
        val m = exactObject(v, path, setOf("id", "kind", "text", "bbox", "confidence"))
        return RecognitionText(
            id = string(m, "id", path, requireNonEmpty = true),
            kind = enumString(
                m, "kind", path,
                setOf("title", "composer", "editor", "publisher", "tempo", "instruction", "section_mark", "page_number", "copyright", "chord", "other"),
            ),
            text = string(m, "text", path, requireNonEmpty = false),
            bbox = strictBox(m.getValue("bbox"), "$path.bbox"),
            confidence = number(m, "confidence", path, 0.0, 1.0),
        )
    }

    private fun decodeUnknownSymbol(v: RJson, path: String): UnknownSymbol {
        val m = exactObject(v, path, setOf("id", "bbox", "description", "confidence"))
        return UnknownSymbol(
            id = string(m, "id", path, requireNonEmpty = true),
            bbox = strictBox(m.getValue("bbox"), "$path.bbox"),
            description = nullableString(m, "description", path),
            confidence = number(m, "confidence", path, 0.0, 1.0),
        )
    }

    private fun decodeUncertainty(v: RJson, path: String): Uncertainty {
        val m = exactObject(v, path, UNCERTAINTY_KEYS)
        val bboxRaw = m.getValue("bbox")
        val bbox = if (bboxRaw == RJson.Null) null else strictBox(bboxRaw, "$path.bbox")
        return Uncertainty(
            id = string(m, "id", path, requireNonEmpty = true),
            measure = nullableInteger(m, "measure", path, 0, Int.MAX_VALUE),
            eventId = nullableString(m, "event_id", path),
            bbox = bbox,
            reason = string(m, "reason", path, requireNonEmpty = true),
            kind = enumString(m, "kind", path, setOf("illegible", "ambiguous", "model_reported", "missing_evidence")),
        )
    }

    private fun exactObject(
        v: RJson,
        path: String,
        keys: Set<String>,
        optionalKeys: Set<String> = emptySet(),
    ): Map<String, RJson> {
        val o = v as? RJson.Obj ?: fail(path, "期待对象")
        val extra = o.fields.keys - (keys + optionalKeys)
        if (extra.isNotEmpty()) fail(path, "多出字段 ${extra.sorted().joinToString()}")
        val missing = keys - o.fields.keys
        if (missing.isNotEmpty()) fail(path, "缺少必填字段 ${missing.sorted().joinToString()}")
        return o.fields
    }

    private fun nullableObjectOrNull(v: RJson, path: String): RJson? = when (v) {
        RJson.Null -> null
        is RJson.Obj -> v
        else -> fail(path, "期待对象或 null")
    }

    private fun string(m: Map<String, RJson>, key: String, parent: String, requireNonEmpty: Boolean): String {
        val path = "$parent.$key"
        val v = m[key] ?: fail(path, "缺少字段")
        val s = (v as? RJson.Str)?.value ?: fail(path, "期待字符串")
        if (requireNonEmpty && s.isEmpty()) fail(path, "不能为空字符串")
        return s
    }

    private fun nullableString(m: Map<String, RJson>, key: String, parent: String): String? {
        val path = "$parent.$key"
        val v = m[key] ?: fail(path, "缺少字段")
        return when (v) {
            RJson.Null -> null
            is RJson.Str -> v.value
            else -> fail(path, "期待字符串或 null")
        }
    }

    private fun nullableRational(m: Map<String, RJson>, key: String, parent: String): String? {
        val path = "$parent.$key"
        return when (val v = m[key] ?: fail(path, "缺少字段")) {
            RJson.Null -> null
            is RJson.Str -> {
                if (!RATIONAL.matches(v.value)) fail(path, "不是合法有理数字符串 '${v.value}'")
                v.value
            }
            else -> fail(path, "期待字符串或 null")
        }
    }

    private fun integer(m: Map<String, RJson>, key: String, parent: String, min: Int, max: Int): Int {
        val path = "$parent.$key"
        return readInteger(m[key] ?: fail(path, "缺少字段"), path, min, max)
    }

    private fun nullableInteger(m: Map<String, RJson>, key: String, parent: String, min: Int, max: Int): Int? {
        val path = "$parent.$key"
        val v = m[key] ?: fail(path, "缺少字段")
        return if (v == RJson.Null) null else readInteger(v, path, min, max)
    }

    private fun readInteger(v: RJson, path: String, min: Int, max: Int): Int {
        val d = (v as? RJson.Num)?.value ?: fail(path, "期待整数")
        if (!d.isFinite() || d % 1.0 != 0.0) fail(path, "期待整数，实际 $d")
        if (d < min.toDouble() || d > max.toDouble()) fail(path, "超出范围 [$min,$max]：$d")
        return d.toInt()
    }

    private fun number(m: Map<String, RJson>, key: String, parent: String, min: Double, max: Double): Double {
        val path = "$parent.$key"
        val d = (m[key] as? RJson.Num)?.value ?: fail(path, "期待数字")
        if (!d.isFinite() || d < min || d > max) fail(path, "超出范围 [$min,$max]：$d")
        return d
    }

    private fun bool(m: Map<String, RJson>, key: String, parent: String): Boolean {
        val path = "$parent.$key"
        return (m[key] as? RJson.Bool)?.value ?: fail(path, "期待布尔值")
    }

    private fun enumString(m: Map<String, RJson>, key: String, parent: String, allowed: Set<String>): String {
        val path = "$parent.$key"
        val v = m[key] ?: fail(path, "缺少字段")
        val s = (v as? RJson.Str)?.value ?: fail(path, "期待字符串")
        if (s !in allowed) fail(path, "非法值 '$s'，允许 ${allowed.sorted().joinToString()}")
        return s
    }

    private fun array(m: Map<String, RJson>, key: String, parent: String): List<RJson> {
        val path = "$parent.$key"
        return (m[key] as? RJson.Arr)?.items ?: fail(path, "期待数组")
    }

    private fun stringArray(m: Map<String, RJson>, key: String, parent: String): List<String> =
        array(m, key, parent).mapIndexed { i, v ->
            (v as? RJson.Str)?.value ?: fail("$parent.$key[$i]", "期待字符串")
        }

    private fun strictBox(v: RJson, path: String): BBox {
        val arr = (v as? RJson.Arr)?.items ?: fail(path, "期待 [x0,y0,x1,y1]")
        if (arr.size != 4) fail(path, "bbox 必须恰有 4 个数")
        val vals = arr.mapIndexed { i, x ->
            val d = (x as? RJson.Num)?.value ?: fail("$path[$i]", "期待数字")
            if (!d.isFinite() || d < 0.0 || d > 1.0) fail("$path[$i]", "必须在 [0,1] 内")
            d
        }
        if (!(vals[2] > vals[0] && vals[3] > vals[1])) {
            fail(path, "要求 x1>x0 且 y1>y0（实际 [$vals]）")
        }
        return BBox(vals[0], vals[1], vals[2], vals[3])
    }

    private fun fail(path: String, detail: String): Nothing = throw LineResultParseException(path, detail)

    private val NOTE_TYPES = setOf("breve", "whole", "half", "quarter", "eighth", "16th", "32nd", "64th")
    private val NOTEHEADS = setOf("normal", "diamond", "harmonic", "triangle", "slash", "x")
}
