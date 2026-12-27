package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.BBox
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
import com.guitarscore.core.recognition.identify.LineResultParseException
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.preprocess.Sha256

/**
 * C1 `recognition.page_result/1.0` 的严格 decoder 与唯一规范 encoder（Q-02-G3）。
 *
 * 规范字节固定为：根字段序 schema_version,page_index,page_id,source_hash,preprocess_version,
 * manifest_sha256,lines；行内字段序见 [PageLineCanonicalJson]。紧凑 UTF-8，无 BOM/空白/尾随换行。
 * 解码先做严格 JSON + 逐字段/范围校验（LineResult 复用已冻结的 `LineResultParser`），
 * [decodeCanonical] 额外要求重编码字节与输入完全一致。
 */
object RecognitionPageResultJson {
    private val ROOT = setOf(
        "schema_version", "page_index", "page_id", "source_hash", "preprocess_version", "manifest_sha256", "lines",
    )

    fun encode(page: RecognitionPageResult): String = buildString {
        append('{')
        PageCanonical.appendField(this, "schema_version", page.schemaVersion)
        append(','); PageCanonical.appendField(this, "page_index", page.pageIndex)
        append(','); PageCanonical.appendField(this, "page_id", page.pageId)
        append(','); PageCanonical.appendField(this, "source_hash", page.sourceHash)
        append(','); PageCanonical.appendField(this, "preprocess_version", page.preprocessVersion)
        append(','); PageCanonical.appendField(this, "manifest_sha256", page.manifestSha256)
        append(','); PageCanonical.appendString(this, "lines"); append(':')
        append('[')
        page.lines.forEachIndexed { i, line ->
            if (i > 0) append(',')
            PageLineCanonicalJson.write(this, line)
        }
        append("]}")
    }

    fun sha256(page: RecognitionPageResult): String = Sha256.hex(encode(page).encodeToByteArray())

    fun sha256Utf8(json: String): String = Sha256.hex(json.encodeToByteArray())

    fun decode(text: String): RecognitionPageResult {
        val root = PageJsonRead.obj(PageJsonRead.parse(text), "$", ROOT)
        val version = PageJsonRead.stringField(root, "schema_version", "$")
        if (version != RecognitionPageVersions.PAGE_RESULT) {
            PageJsonRead.fail("$.schema_version", "不支持的值 '$version'")
        }
        val pageIndex = PageJsonRead.integerField(root, "page_index", "$", 0)
        val pageId = PageJsonRead.stringField(root, "page_id", "$")
        if (!PageCanonical.PAGE_ID.matches(pageId)) PageJsonRead.fail("$.page_id", "应为 pNNN")
        val sourceHash = PageJsonRead.hex64Field(root, "source_hash", "$")
        val preprocessVersion = PageJsonRead.stringField(root, "preprocess_version", "$", nonEmpty = true)
        val manifestSha = PageJsonRead.hex64Field(root, "manifest_sha256", "$")
        val rawLines = PageJsonRead.array(root.getValue("lines"), "$.lines")
        if (rawLines.isEmpty()) PageJsonRead.fail("$.lines", "至少需要一行")
        val lines = rawLines.mapIndexed { i, raw ->
            try {
                LineResultParser.decode(raw)
            } catch (e: LineResultParseException) {
                throw PageContractException("$.lines[$i]${e.path.removePrefix("$")}: ${e.message?.substringAfter(": ") ?: "非法 LineResult"}")
            }
        }
        val seen = mutableSetOf<String>()
        for (line in lines) {
            if (!seen.add(line.systemId)) PageJsonRead.fail("$.lines", "重复 system_id '${line.systemId}'")
        }
        return RecognitionPageResult(pageIndex, pageId, sourceHash, preprocessVersion, manifestSha, lines, version)
    }

    /** 严格解码且要求输入就是规范字节；任何空白、BOM、尾随换行、非最短数字拼写都拒绝。 */
    fun decodeCanonical(text: String): RecognitionPageResult {
        val parsed = decode(text)
        if (encode(parsed) != text) PageJsonRead.fail("$", "页结果不是规范字节（空白/BOM/转义/字段顺序/数字拼写不符）")
        return parsed
    }
}

/** LineResult 1.0/1.1 的规范行编码。字段序固定；1.0 不输出 observations，1.1 必须输出。 */
internal object PageLineCanonicalJson {
    fun write(out: StringBuilder, line: LineResult) {
        val is11 = when (line.schemaVersion) {
            RecognitionSchemaVersions.LINE_RESULT -> false
            RecognitionSchemaVersions.LINE_RESULT_1_1 -> true
            else -> throw PageContractException("不支持的 line schema_version '${line.schemaVersion}'")
        }
        out.append('{')
        PageCanonical.appendField(out, "schema_version", line.schemaVersion)
        out.append(','); PageCanonical.appendField(out, "system_id", line.systemId)
        out.append(','); PageCanonical.appendField(out, "crop_sha256", line.cropSha256)
        out.append(','); PageCanonical.appendField(out, "model_id", line.modelId)
        out.append(','); PageCanonical.appendNullableStringField(out, "model_version", line.modelVersion)
        out.append(','); PageCanonical.appendField(out, "prompt_version", line.promptVersion)
        out.append(','); PageCanonical.appendField(out, "coordinate_space", line.coordinateSpace)
        out.append(','); PageCanonical.appendString(out, "clef"); out.append(':'); writeClef(out, line.clef)
        out.append(','); PageCanonical.appendString(out, "key"); out.append(':'); writeKey(out, line.key)
        out.append(','); PageCanonical.appendString(out, "time"); out.append(':'); writeTime(out, line.time)
        out.append(','); PageCanonical.appendString(out, "measures"); out.append(':'); out.append('[')
        line.measures.forEachIndexed { i, m -> if (i > 0) out.append(','); writeMeasure(out, m) }
        out.append(']')
        out.append(','); PageCanonical.appendString(out, "uncertainties"); out.append(':'); out.append('[')
        line.uncertainties.forEachIndexed { i, u -> if (i > 0) out.append(','); writeUncertainty(out, u) }
        out.append(']')
        if (is11) {
            out.append(','); PageCanonical.appendString(out, "observations"); out.append(':'); out.append('[')
            line.observations.forEachIndexed { i, o -> if (i > 0) out.append(','); writeObservation(out, o) }
            out.append(']')
            // RFC-2026-019: additive optional printed hairpins; omitted when absent.
            if (line.hairpins.isNotEmpty()) {
                out.append(','); PageCanonical.appendString(out, "hairpins"); out.append(':'); out.append('[')
                line.hairpins.forEachIndexed { i, h ->
                    if (i > 0) out.append(',')
                    writeHairpin(out, h)
                }
                out.append(']')
            }
            // RFC-2026-023: additive optional printed technique texts; omitted when absent.
            if (line.techniqueTexts.isNotEmpty()) {
                out.append(','); PageCanonical.appendString(out, "technique_texts"); out.append(':'); out.append('[')
                line.techniqueTexts.forEachIndexed { i, t ->
                    if (i > 0) out.append(',')
                    writeTechniqueText(out, t)
                }
                out.append(']')
            }
        }
        out.append('}')
    }

    private fun writeTechniqueText(out: StringBuilder, t: RecognitionTechniqueText) {
        out.append('{')
        PageCanonical.appendField(out, "id", t.id)
        out.append(','); PageCanonical.appendField(out, "text", t.text)
        out.append(','); PageCanonical.appendField(out, "from_measure_index", t.fromMeasureIndex)
        out.append(','); PageCanonical.appendField(out, "to_measure_index", t.toMeasureIndex)
        out.append(','); PageCanonical.appendString(out, "from_x"); out.append(':')
        PageCanonical.appendNumber(out, t.fromX)
        out.append(','); PageCanonical.appendString(out, "to_x"); out.append(':')
        PageCanonical.appendNumber(out, t.toX)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':')
        writeBox(out, t.bbox)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':')
        PageCanonical.appendNumber(out, t.confidence)
        out.append('}')
    }

    private fun writeHairpin(out: StringBuilder, h: RecognitionHairpin) {
        out.append('{')
        PageCanonical.appendField(out, "id", h.id)
        out.append(','); PageCanonical.appendField(out, "kind", h.kind)
        out.append(','); PageCanonical.appendField(out, "from_measure_index", h.fromMeasureIndex)
        out.append(','); PageCanonical.appendField(out, "to_measure_index", h.toMeasureIndex)
        out.append(','); PageCanonical.appendString(out, "from_x"); out.append(':')
        PageCanonical.appendNumber(out, h.fromX)
        out.append(','); PageCanonical.appendString(out, "to_x"); out.append(':')
        PageCanonical.appendNumber(out, h.toX)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':')
        writeBox(out, h.bbox)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':')
        PageCanonical.appendNumber(out, h.confidence)
        out.append('}')
    }

    private fun writeClef(out: StringBuilder, clef: Clef) {
        out.append('{')
        PageCanonical.appendField(out, "sign", clef.sign)
        out.append(','); PageCanonical.appendField(out, "line", clef.line)
        out.append(','); PageCanonical.appendField(out, "octave_change", clef.octaveChange)
        out.append('}')
    }

    private fun writeKey(out: StringBuilder, key: KeySignature) {
        out.append('{')
        PageCanonical.appendField(out, "fifths", key.fifths)
        out.append(','); PageCanonical.appendNullableStringField(out, "mode", key.mode)
        out.append('}')
    }

    private fun writeTime(out: StringBuilder, time: TimeSignature) {
        out.append('{')
        PageCanonical.appendField(out, "beats", time.beats)
        out.append(','); PageCanonical.appendField(out, "beat_type", time.beatType)
        out.append('}')
    }

    private fun writeAttributes(out: StringBuilder, a: LineAttributes) {
        out.append('{')
        PageCanonical.appendString(out, "clef"); out.append(':'); writeClef(out, a.clef)
        out.append(','); PageCanonical.appendString(out, "key"); out.append(':'); writeKey(out, a.key)
        out.append(','); PageCanonical.appendString(out, "time"); out.append(':'); writeTime(out, a.time)
        out.append('}')
    }

    private fun writeMeasure(out: StringBuilder, m: RecognitionMeasure) {
        out.append('{')
        PageCanonical.appendField(out, "number", m.number)
        out.append(','); PageCanonical.appendField(out, "barline_end", m.barlineEnd)
        out.append(','); PageCanonical.appendString(out, "attributes"); out.append(':')
        if (m.attributes == null) out.append("null") else writeAttributes(out, m.attributes)
        out.append(','); PageCanonical.appendString(out, "events"); out.append(':'); out.append('[')
        m.events.forEachIndexed { i, e -> if (i > 0) out.append(','); writeEvent(out, e) }
        out.append("],")
        PageCanonical.appendString(out, "texts"); out.append(':'); out.append('[')
        m.texts.forEachIndexed { i, t -> if (i > 0) out.append(','); writeText(out, t) }
        out.append("],")
        PageCanonical.appendString(out, "unknown_symbols"); out.append(':'); out.append('[')
        m.unknownSymbols.forEachIndexed { i, u -> if (i > 0) out.append(','); writeUnknown(out, u) }
        out.append("],")
        PageCanonical.appendString(out, "warnings"); out.append(':'); out.append('[')
        m.warnings.forEachIndexed { i, w -> if (i > 0) out.append(','); PageCanonical.appendString(out, w) }
        out.append(']')
        // RFC-2026-018: additive optional printed metronome mark; omitted when absent.
        m.tempo?.let { t ->
            out.append(','); PageCanonical.appendString(out, "tempo"); out.append(':'); writeTempo(out, t)
        }
        out.append('}')
    }

    private fun writeTempo(out: StringBuilder, t: RecognitionTempo) {
        out.append('{')
        PageCanonical.appendField(out, "id", t.id)
        out.append(','); PageCanonical.appendString(out, "bpm"); out.append(':'); PageCanonical.appendNumber(out, t.bpm)
        out.append(','); PageCanonical.appendField(out, "beat_unit", t.beatUnit)
        out.append(','); PageCanonical.appendNullableStringField(out, "qualifier", t.qualifier)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':'); writeBox(out, t.bbox)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':')
        PageCanonical.appendNumber(out, t.confidence)
        out.append('}')
    }

    private fun writeBox(out: StringBuilder, b: BBox) {
        out.append('[')
        PageCanonical.appendNumber(out, b.x0); out.append(',')
        PageCanonical.appendNumber(out, b.y0); out.append(',')
        PageCanonical.appendNumber(out, b.x1); out.append(',')
        PageCanonical.appendNumber(out, b.y1); out.append(']')
    }

    private fun writeEvent(out: StringBuilder, e: RecognitionEvent) {
        out.append('{')
        PageCanonical.appendField(out, "id", e.id)
        out.append(','); PageCanonical.appendField(out, "kind", e.kind)
        out.append(','); PageCanonical.appendNullableStringField(out, "step", e.step)
        out.append(','); PageCanonical.appendNullableIntField(out, "alter", e.alter)
        out.append(','); PageCanonical.appendNullableIntField(out, "octave", e.octave)
        out.append(','); PageCanonical.appendNullableStringField(out, "duration", e.duration)
        out.append(','); PageCanonical.appendNullableStringField(out, "type", e.type)
        out.append(','); PageCanonical.appendField(out, "dots", e.dots)
        out.append(','); PageCanonical.appendField(out, "rest", e.rest)
        out.append(','); PageCanonical.appendField(out, "grace", e.grace)
        e.graceSlash?.let {
            out.append(','); PageCanonical.appendField(out, "grace_slash", it)
        }
        e.dynamic?.let {
            out.append(','); PageCanonical.appendField(out, "dynamic", it)
        }
        e.articulations?.let { values ->
            out.append(','); PageCanonical.appendString(out, "articulations"); out.append(':'); out.append('[')
            values.forEachIndexed { index, value ->
                if (index > 0) out.append(',')
                PageCanonical.appendString(out, value)
            }
            out.append(']')
        }
        out.append(','); PageCanonical.appendField(out, "voice", e.voice)
        out.append(','); PageCanonical.appendField(out, "staff", e.staff)
        out.append(','); PageCanonical.appendNullableStringField(out, "onset", e.onset)
        out.append(','); PageCanonical.appendString(out, "tie"); out.append(':')
        if (e.tie == null) out.append("null") else writeTie(out, e.tie)
        out.append(','); PageCanonical.appendString(out, "slur"); out.append(':')
        if (e.slur == null) out.append("null") else writeSlur(out, e.slur)
        out.append(','); PageCanonical.appendString(out, "tuplet"); out.append(':')
        if (e.tuplet == null) out.append("null") else writeTuplet(out, e.tuplet)
        out.append(','); PageCanonical.appendNullableStringField(out, "notehead", e.notehead)
        out.append(','); PageCanonical.appendNullableStringField(out, "finger_left", e.fingerLeft)
        out.append(','); PageCanonical.appendNullableStringField(out, "finger_right", e.fingerRight)
        out.append(','); PageCanonical.appendNullableStringField(out, "tech", e.tech)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':'); writeBox(out, e.bbox)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':'); PageCanonical.appendNumber(out, e.confidence)
        out.append('}')
    }

    private fun writeTie(out: StringBuilder, t: Tie) {
        out.append('{')
        PageCanonical.appendField(out, "start", t.start)
        out.append(','); PageCanonical.appendField(out, "stop", t.stop)
        t.direction?.let {
            out.append(','); PageCanonical.appendField(out, "direction", it)
        }
        out.append('}')
    }

    private fun writeSlur(out: StringBuilder, s: Slur) {
        out.append('{')
        PageCanonical.appendField(out, "start", s.start)
        out.append(','); PageCanonical.appendField(out, "stop", s.stop)
        out.append(','); PageCanonical.appendNullableStringField(out, "kind", s.kind)
        s.direction?.let {
            out.append(','); PageCanonical.appendField(out, "direction", it)
        }
        out.append('}')
    }

    private fun writeTuplet(out: StringBuilder, t: Tuplet) {
        out.append('{')
        PageCanonical.appendField(out, "actual", t.actual)
        out.append(','); PageCanonical.appendField(out, "normal", t.normal)
        t.bracket?.let {
            out.append(','); PageCanonical.appendField(out, "bracket", it)
        }
        out.append('}')
    }

    private fun writeText(out: StringBuilder, t: RecognitionText) {
        out.append('{')
        PageCanonical.appendField(out, "id", t.id)
        out.append(','); PageCanonical.appendField(out, "kind", t.kind)
        out.append(','); PageCanonical.appendField(out, "text", t.text)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':'); writeBox(out, t.bbox)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':'); PageCanonical.appendNumber(out, t.confidence)
        out.append('}')
    }

    private fun writeUnknown(out: StringBuilder, u: UnknownSymbol) {
        out.append('{')
        PageCanonical.appendField(out, "id", u.id)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':'); writeBox(out, u.bbox)
        out.append(','); PageCanonical.appendNullableStringField(out, "description", u.description)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':'); PageCanonical.appendNumber(out, u.confidence)
        out.append('}')
    }

    private fun writeUncertainty(out: StringBuilder, u: Uncertainty) {
        out.append('{')
        PageCanonical.appendField(out, "id", u.id)
        out.append(','); PageCanonical.appendNullableIntField(out, "measure", u.measure)
        out.append(','); PageCanonical.appendNullableStringField(out, "event_id", u.eventId)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':')
        if (u.bbox == null) out.append("null") else writeBox(out, u.bbox)
        out.append(','); PageCanonical.appendField(out, "reason", u.reason)
        out.append(','); PageCanonical.appendField(out, "kind", u.kind)
        out.append('}')
    }

    private fun writeObservation(out: StringBuilder, o: LineObservation) {
        out.append('{')
        PageCanonical.appendField(out, "id", o.id)
        out.append(','); PageCanonical.appendField(out, "kind", o.kind)
        out.append(','); PageCanonical.appendString(out, "bbox"); out.append(':'); writeBox(out, o.bbox)
        out.append(','); PageCanonical.appendString(out, "confidence"); out.append(':'); PageCanonical.appendNumber(out, o.confidence)
        out.append(','); PageCanonical.appendString(out, "event_ids"); out.append(':'); out.append('[')
        o.eventIds.forEachIndexed { i, id -> if (i > 0) out.append(','); PageCanonical.appendString(out, id) }
        out.append(']')
        when (o) {
            is AccidentalObservation -> { out.append(','); PageCanonical.appendField(out, "glyph", o.glyph) }
            is StemObservation -> { out.append(','); PageCanonical.appendField(out, "direction", o.direction) }
            is FingerLeftObservation -> { out.append(','); PageCanonical.appendField(out, "value", o.value) }
            is FingerRightObservation -> { out.append(','); PageCanonical.appendField(out, "value", o.value) }
            is BarreObservation -> {
                out.append(','); PageCanonical.appendNullableIntField(out, "fret", o.fret)
                out.append(','); PageCanonical.appendNullableIntField(out, "from_string", o.fromString)
                out.append(','); PageCanonical.appendNullableIntField(out, "to_string", o.toStringValue)
                out.append(','); PageCanonical.appendNullableStringField(out, "position_label", o.positionLabel)
            }
            is VoltaObservation -> { out.append(','); PageCanonical.appendField(out, "ending_number", o.endingNumber) }
            is TupletGroupObservation -> {
                out.append(','); PageCanonical.appendField(out, "actual", o.actual)
                out.append(','); PageCanonical.appendField(out, "normal", o.normal)
            }
            is OctaveShiftObservation -> {
                out.append(','); PageCanonical.appendField(out, "direction", o.direction)
                out.append(','); PageCanonical.appendField(out, "octaves", o.octaves)
            }
            is GlissandoObservation -> {
                out.append(','); PageCanonical.appendField(out, "direction", o.direction)
                out.append(','); PageCanonical.appendField(out, "attachment", o.attachment)
                out.append(','); PageCanonical.appendString(out, "slope"); out.append(':')
                PageCanonical.appendNumber(out, o.slope)
            }
        }
        out.append('}')
    }
}
