package com.guitarscore.core.recognition.evidence

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.FingerRightObservation
import com.guitarscore.core.recognition.contracts.GlissandoObservation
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
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.contracts.TupletGroupObservation
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.contracts.VoltaObservation
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.verify.S4RedPointReviewer
import com.guitarscore.core.recognition.verify.S4ReviewRequest
import com.guitarscore.core.recognition.verify.S4ReviewResult

/**
 * 识别缓存键的完整材料。键由程序把这些字段全部按长度前缀规范化后做 SHA-256，
 * 不含时间戳/轮次之外的随机值；任何一项不同都是不同键。
 */
data class RecognitionCacheKeyMaterial(
    /** 行原裁图或红点证据裁图的最终 PNG 字节 SHA-256。 */
    val imageSha256: String,
    val preprocessVersion: String,
    val promptVersion: String,
    val promptHash: String,
    val modelId: String,
    val modelVersion: String?,
    val paramsHash: String,
    /** 实际发送的推理强度；低档结果绝不能拿最高档名义复用。 */
    val reasoningEffort: String,
    /** 可选的阶段/系统等上下文（如 s4_review:r1）。 */
    val stage: String = "",
    val systemId: String = "",
    /** 可选的工作稿/红点等上下文指纹。 */
    val contextSha256: String = "",
) {
    init {
        require(HEX64.matches(imageSha256)) { "imageSha256 应为 64 位小写 hex" }
        require(HEX64.matches(promptHash)) { "promptHash 应为 64 位小写 hex" }
        require(HEX64.matches(paramsHash)) { "paramsHash 应为 64 位小写 hex" }
        require(contextSha256.isEmpty() || HEX64.matches(contextSha256)) { "contextSha256 应空或为 64 位小写 hex" }
        require(preprocessVersion.isNotBlank()) { "preprocessVersion 不能为空" }
        require(promptVersion.isNotBlank()) { "promptVersion 不能为空" }
        require(modelId.isNotBlank()) { "modelId 不能为空" }
        require(reasoningEffort.isNotBlank()) { "reasoningEffort 不能为空" }
    }

    fun keyHex(): String = Sha256.hex(canonicalMaterial().encodeToByteArray())

    internal fun canonicalMaterial(): String = buildString {
        append("recognition-cache-key/1\n")
        field("image_sha256", imageSha256)
        field("preprocess_version", preprocessVersion)
        field("prompt_version", promptVersion)
        field("prompt_hash", promptHash)
        field("model_id", modelId)
        field("model_version", modelVersion ?: "<null>")
        field("params_hash", paramsHash)
        field("reasoning_effort", reasoningEffort)
        field("stage", stage)
        field("system_id", systemId)
        field("context_sha256", contextSha256)
    }

    private fun StringBuilder.field(name: String, value: String) {
        append(name).append('=').append(value.length).append(':').append(value).append('\n')
    }

    private companion object {
        val HEX64 = Regex("^[0-9a-f]{64}$")
    }
}

/** S4 校核/终审请求的缓存键：包含全部 8 个必备维度，另含角色/轮次/红点/当前工作稿指纹。 */
object S4ReviewCacheKeys {
    fun materialFor(request: S4ReviewRequest): RecognitionCacheKeyMaterial {
        val context = buildString {
            append("stage=").append(request.stage.wire).append('\n')
            append("round=").append(request.round).append('\n')
            append("red_point=").append(request.redPoint.id).append('\n')
            append("red_point_measure=").append(request.redPoint.measure ?: "null").append('\n')
            append("red_point_event=").append(request.redPoint.eventId ?: "null").append('\n')
            append("line=").append(lineResultFingerprint(request.line)).append('\n')
        }
        return RecognitionCacheKeyMaterial(
            imageSha256 = request.crop.pngSha256,
            preprocessVersion = request.preprocessVersion,
            promptVersion = request.model.promptVersion,
            promptHash = request.model.promptHash,
            modelId = request.model.modelId,
            modelVersion = request.model.modelVersion,
            paramsHash = request.model.paramsHash,
            reasoningEffort = request.model.reasoningEffort,
            stage = "${request.stage.wire}:r${request.round}",
            systemId = request.line.systemId,
            contextSha256 = Sha256.hex(context.encodeToByteArray()),
        )
    }

    fun keyFor(request: S4ReviewRequest): String = materialFor(request).keyHex()
}

/** 进程内/宿主可替换的 S4 结果缓存。结果的模型档位随条目保存，取用前再次核对。 */
data class CachedS4Review(
    val key: String,
    val modelId: String,
    val reasoningEffort: String,
    val result: S4ReviewResult,
)

interface S4ReviewCacheStore {
    fun get(key: String): CachedS4Review?
    fun put(entry: CachedS4Review)
}

class InMemoryS4ReviewCacheStore : S4ReviewCacheStore {
    private val entries = LinkedHashMap<String, CachedS4Review>()
    override fun get(key: String): CachedS4Review? = entries[key]?.let { it.copy(result = it.result) }
    override fun put(entry: CachedS4Review) {
        entries[entry.key] = entry
    }

    val size: Int get() = entries.size
}

/**
 * V21-403 S4 缓存包装器：
 * - 同键（含图、预处理、提示词、模型、参数、真实推理强度、角色轮次与工作稿上下文）命中不再调用下层模型；
 * - 命中时返回的账目 token=0/cost=0/latency=0 且 `cacheHit=true`，原始响应哈希保持原值；
 * - 不同推理强度/模型/参数/图/预处理/提示词一定不同键，低档结果不能被最高档冒用；
 * - 只有无错、理由非空、证据哈希与本次请求一致的响应才入缓存；失败不缓存。
 */
class CachingS4RedPointReviewer(
    private val delegate: S4RedPointReviewer,
    private val store: S4ReviewCacheStore,
    private val clock: () -> String,
) : S4RedPointReviewer {
    override suspend fun review(request: S4ReviewRequest): S4ReviewResult {
        val key = S4ReviewCacheKeys.keyFor(request)
        val hit = store.get(key)
        if (hit != null &&
            hit.modelId == request.model.modelId &&
            hit.reasoningEffort == request.model.reasoningEffort &&
            hit.result.evidenceCropSha256 == request.crop.pngSha256 &&
            hit.result.usage.error == null
        ) {
            return hit.result.copy(
                usage = hit.result.usage.copy(
                    startedAt = clock(),
                    latencyMs = 0,
                    tokenIn = 0,
                    tokenOut = 0,
                    costUsd = 0.0,
                    stopReason = "cache_hit",
                    error = null,
                    cacheHit = true,
                ),
            )
        }
        val result = delegate.review(request)
        if (result.usage.error == null &&
            !result.usage.cacheHit &&
            result.reason.isNotBlank() &&
            result.evidenceCropSha256 == request.crop.pngSha256
        ) {
            store.put(
                CachedS4Review(
                    key = key,
                    modelId = request.model.modelId,
                    reasoningEffort = request.model.reasoningEffort,
                    result = result,
                ),
            )
        }
        return result
    }
}

/**
 * 对 LineResult 全部 DTO 字段做确定性的长度前缀规范化后取 SHA-256。
 * 不是给模型看的文本，只用于缓存上下文/证据校验；任何音符或不确定项变化都会变指纹。
 */
fun lineResultFingerprint(line: LineResult): String = Sha256.hex(canonicalLine(line).encodeToByteArray())

private fun canonicalLine(line: LineResult): String = buildString {
    f("schema", line.schemaVersion)
    f("system", line.systemId)
    f("crop_sha256", line.cropSha256)
    f("model", line.modelId)
    o("model_version", line.modelVersion)
    f("prompt", line.promptVersion)
    f("coord", line.coordinateSpace)
    f("clef", "${line.clef.sign}/${line.clef.line}/${line.clef.octaveChange}")
    f("key", "${line.key.fifths}/${line.key.mode ?: ""}")
    f("time", "${line.time.beats}/${line.time.beatType}")
    f("measure_count", line.measures.size.toString())
    for (m in line.measures) canonicalMeasure(m)
    f("uncertainty_count", line.uncertainties.size.toString())
    for (u in line.uncertainties) canonicalUncertainty(u)
    if (line.observations.isNotEmpty() || line.schemaVersion != RecognitionSchemaVersions.LINE_RESULT) {
        f("observation_count", line.observations.size.toString())
        for (o in line.observations) canonicalObservation(o)
    }
    // RFC-2026-019: only fold hairpins into the fingerprint when present so
    // every pre-hairpin 1.1 payload keeps its existing fingerprint.
    if (line.hairpins.isNotEmpty()) {
        f("hairpin_count", line.hairpins.size.toString())
        for (h in line.hairpins) canonicalHairpin(h)
    }
    // RFC-2026-023: only fold technique texts into the fingerprint when present
    // so every pre-technique-text 1.1 payload keeps its existing fingerprint.
    if (line.techniqueTexts.isNotEmpty()) {
        f("technique_text_count", line.techniqueTexts.size.toString())
        for (t in line.techniqueTexts) canonicalTechniqueText(t)
    }
}

private fun StringBuilder.canonicalTechniqueText(
    t: com.guitarscore.core.recognition.contracts.RecognitionTechniqueText,
) {
    f("technique_text", "begin")
    f("id", t.id)
    f("text", t.text)
    n("from_measure_index", t.fromMeasureIndex)
    n("to_measure_index", t.toMeasureIndex)
    n("from_x", t.fromX)
    n("to_x", t.toX)
    box("bbox", t.bbox)
    n("confidence", t.confidence)
    f("technique_text", "end")
}

private fun StringBuilder.canonicalHairpin(h: com.guitarscore.core.recognition.contracts.RecognitionHairpin) {
    f("hp", "begin")
    f("id", h.id)
    f("kind", h.kind)
    n("from_measure_index", h.fromMeasureIndex)
    n("to_measure_index", h.toMeasureIndex)
    n("from_x", h.fromX)
    n("to_x", h.toX)
    box("bbox", h.bbox)
    n("confidence", h.confidence)
    f("hp", "end")
}

private fun StringBuilder.f(name: String, value: String) {
    append(name).append('=').append(value.length).append(':').append(value).append('\n')
}

private fun StringBuilder.o(name: String, value: String?) {
    if (value == null) append(name).append("=null\n") else {
        append(name).append("=str:").append(value.length).append(':').append(value).append('\n')
    }
}

private fun StringBuilder.b(name: String, value: Boolean) = f(name, if (value) "1" else "0")
private fun StringBuilder.n(name: String, value: Int) = f(name, value.toString())
private fun StringBuilder.n(name: String, value: Double) = f(name, value.toString())
private fun StringBuilder.box(name: String, b: BBox) = f(name, "${b.x0},${b.y0},${b.x1},${b.y1}")

private fun StringBuilder.canonicalMeasure(m: RecognitionMeasure) {
    f("m", "begin")
    n("number", m.number)
    f("barline", m.barlineEnd)
    val a = m.attributes
    if (a == null) f("attributes", "null") else canonicalAttributes(a)
    n("events", m.events.size)
    for (e in m.events) canonicalEvent(e)
    n("texts", m.texts.size)
    for (t in m.texts) canonicalText(t)
    m.tempo?.let { t ->
        f("t", "tempo-begin")
        f("id", t.id)
        n("bpm", t.bpm)
        f("beat_unit", t.beatUnit)
        o("qualifier", t.qualifier)
        box("bbox", t.bbox)
        n("confidence", t.confidence)
        f("t", "tempo-end")
    }
    n("unknown", m.unknownSymbols.size)
    for (u in m.unknownSymbols) canonicalUnknown(u)
    n("warnings", m.warnings.size)
    for (w in m.warnings) f("warning", w)
    f("m", "end")
}

private fun StringBuilder.canonicalAttributes(a: LineAttributes) {
    f("attrs", "clef=${a.clef.sign}/${a.clef.line}/${a.clef.octaveChange};key=${a.key.fifths}/${a.key.mode ?: ""};time=${a.time.beats}/${a.time.beatType}")
}

private fun StringBuilder.canonicalEvent(e: RecognitionEvent) {
    f("e", "begin")
    f("id", e.id)
    f("kind", e.kind)
    o("step", e.step)
    if (e.alter == null) f("alter", "null") else n("alter", e.alter)
    if (e.octave == null) f("octave", "null") else n("octave", e.octave)
    o("duration", e.duration)
    o("type", e.type)
    n("dots", e.dots)
    b("rest", e.rest)
    b("grace", e.grace)
    e.graceSlash?.let { b("grace_slash", it) }
    e.dynamic?.let { f("dynamic", it) }
    e.articulations?.let { values ->
        n("articulations", values.size)
        for (value in values) f("articulation", value)
    }
    f("voice", e.voice)
    n("staff", e.staff)
    o("onset", e.onset)
    e.tie?.let { canonicalTie(it) } ?: f("tie", "null")
    e.slur?.let { canonicalSlur(it) } ?: f("slur", "null")
    e.tuplet?.let { canonicalTuplet(it) } ?: f("tuplet", "null")
    o("notehead", e.notehead)
    o("finger_left", e.fingerLeft)
    o("finger_right", e.fingerRight)
    o("tech", e.tech)
    box("bbox", e.bbox)
    n("confidence", e.confidence)
    f("e", "end")
}

private fun StringBuilder.canonicalTie(t: Tie) {
    f("tie", "${t.start}/${t.stop}" + (t.direction?.let { "/$it" } ?: ""))
}
private fun StringBuilder.canonicalSlur(s: Slur) { f("slur", "${s.start}/${s.stop}/${s.kind ?: ""}/${s.direction ?: ""}") }
private fun StringBuilder.canonicalTuplet(t: Tuplet) {
    f("tuplet", "${t.actual}/${t.normal}" + (t.bracket?.let { "/$it" } ?: ""))
}

private fun StringBuilder.canonicalText(t: RecognitionText) {
    f("t", "begin")
    f("id", t.id)
    f("kind", t.kind)
    f("text", t.text)
    box("bbox", t.bbox)
    n("confidence", t.confidence)
    f("t", "end")
}

private fun StringBuilder.canonicalUnknown(u: UnknownSymbol) {
    f("u", "begin")
    f("id", u.id)
    box("bbox", u.bbox)
    o("description", u.description)
    n("confidence", u.confidence)
    f("u", "end")
}

private fun StringBuilder.canonicalUncertainty(u: Uncertainty) {
    f("unc", "begin")
    f("id", u.id)
    if (u.measure == null) f("measure", "null") else n("measure", u.measure)
    o("event_id", u.eventId)
    u.bbox?.let { box("bbox", it) } ?: f("bbox", "null")
    f("reason", u.reason)
    f("kind", u.kind)
    f("unc", "end")
}

private fun StringBuilder.canonicalObservation(o: LineObservation) {
    f("obs", "begin")
    f("id", o.id)
    f("kind", o.kind)
    box("bbox", o.bbox)
    n("confidence", o.confidence)
    n("event_ids", o.eventIds.size)
    for (eventId in o.eventIds) f("event_id", eventId)
    when (o) {
        is AccidentalObservation -> f("glyph", o.glyph)
        is StemObservation -> f("direction", o.direction)
        is FingerLeftObservation -> f("finger_value", o.value)
        is FingerRightObservation -> f("finger_value", o.value)
        is BarreObservation -> {
            optionalInt("fret", o.fret)
            optionalInt("from_string", o.fromString)
            optionalInt("to_string", o.toStringValue)
            o("position_label", o.positionLabel)
        }
        is VoltaObservation -> n("ending_number", o.endingNumber)
        is TupletGroupObservation -> {
            n("actual", o.actual)
            n("normal", o.normal)
        }
        is OctaveShiftObservation -> {
            f("octave_direction", o.direction)
            n("octaves", o.octaves)
        }
        is GlissandoObservation -> {
            f("glissando_direction", o.direction)
            f("glissando_attachment", o.attachment)
            n("glissando_slope", o.slope)
        }
    }
    f("obs", "end")
}

private fun StringBuilder.optionalInt(name: String, value: Int?) {
    if (value == null) f(name, "null") else n(name, value)
}
