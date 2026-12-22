package com.guitarscore.core.recognition.identify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.FingerRightObservation
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineObservation
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.OctaveShiftObservation
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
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
    private val OBSERVATION_KEYS = setOf("id", "kind", "bbox", "confidence", "event_ids")
    private val EVENT_KEYS = setOf(
        "id", "kind", "step", "alter", "octave", "duration", "type", "dots", "rest", "grace", "voice",
        "staff", "onset", "tie", "slur", "tuplet", "notehead", "finger_left", "finger_right", "tech",
        "bbox", "confidence",
    )
    private val MEASURE_KEYS = setOf(
        "number", "barline_end", "attributes", "events", "texts", "unknown_symbols", "warnings",
    )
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
        val m = exactObject(root, "$", if (is11) ROOT_KEYS_1_1 else ROOT_KEYS_1_0)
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
        )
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
        val m = exactObject(v, path, MEASURE_KEYS)
        val attributesRaw = m.getValue("attributes")
        val attributes = if (attributesRaw == RJson.Null) null else decodeAttributes(attributesRaw, "$path.attributes")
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
        )
    }

    internal fun decodeEvent(v: RJson, path: String): RecognitionEvent {
        val m = exactObject(v, path, EVENT_KEYS)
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
            grace = bool(m, "grace", path),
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
        )
    }

    private fun decodeTie(v: RJson, path: String): Tie {
        val m = exactObject(v, path, setOf("start", "stop"))
        return Tie(start = bool(m, "start", path), stop = bool(m, "stop", path))
    }

    private fun decodeSlur(v: RJson, path: String): Slur {
        val m = exactObject(v, path, setOf("start", "stop", "kind"))
        return Slur(
            start = bool(m, "start", path),
            stop = bool(m, "stop", path),
            kind = nullableString(m, "kind", path),
        )
    }

    private fun decodeTuplet(v: RJson, path: String): Tuplet {
        val m = exactObject(v, path, setOf("actual", "normal"))
        return Tuplet(
            actual = integer(m, "actual", path, 1, Int.MAX_VALUE),
            normal = integer(m, "normal", path, 1, Int.MAX_VALUE),
        )
    }

    private fun decodeText(v: RJson, path: String): RecognitionText {
        val m = exactObject(v, path, setOf("id", "kind", "text", "bbox", "confidence"))
        return RecognitionText(
            id = string(m, "id", path, requireNonEmpty = true),
            kind = enumString(
                m, "kind", path,
                setOf("title", "composer", "editor", "publisher", "tempo", "instruction", "page_number", "copyright", "chord", "other"),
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

    private fun exactObject(v: RJson, path: String, keys: Set<String>): Map<String, RJson> {
        val o = v as? RJson.Obj ?: fail(path, "期待对象")
        val extra = o.fields.keys - keys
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
