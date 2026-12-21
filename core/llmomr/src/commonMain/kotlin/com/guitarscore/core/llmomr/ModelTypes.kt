package com.guitarscore.core.llmomr

import kotlin.math.abs

enum class ReasoningEffort(val wire: String) { OFF("off"), LOW("low"), HIGH("high"), MAX("max") }

/** 模型配置只从宿主注入；本类不写入日志，也不提供序列化密码字段的方法。 */
data class ModelConfig(
    val endpoint: String,
    val model: String = "deepseek-flash",
    /** 传输协议：anthropic（Messages API）或 openai（OpenAI 兼容 /chat/completions，如 GLM / 豆包）。 */
    val protocol: String = "anthropic",
    val authHeader: String = "x-api-key",
    val authPrefix: String = "",
    val token: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    /** 供应商特有请求字段（如 {"thinking":{"type":"enabled"}}）；合入请求体，不写日志/证据。 */
    val extraBody: JsonValue.Obj? = null,
    /** OpenAI 兼容协议是否自动发送 reasoning_effort；不支持该字段的供应商保持 false，用 extra_body 配其原生参数。 */
    val sendReasoningEffort: Boolean = false,
    val initialEffort: ReasoningEffort = ReasoningEffort.HIGH,
    val reviewEffort: ReasoningEffort = ReasoningEffort.HIGH,
    val finalEffort: ReasoningEffort = ReasoningEffort.MAX,
    val maxTokens: Int = 12_000,
    val temperature: Double = 0.0,
    val requestTimeoutMs: Long = 300_000,
    val maxRepairRounds: Int = 3,
    val maxParseRetries: Int = 1,
)

data class ModelImage(
    val id: String,
    val mediaType: String,
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val detail: String = "",
)

data class ModelRequest(
    val model: String,
    val system: String,
    val userText: String,
    val images: List<ModelImage>,
    val effort: ReasoningEffort,
    val maxTokens: Int,
    val temperature: Double,
)

data class ModelUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val cacheReadTokens: Int = 0,
    val cacheWriteTokens: Int = 0,
    val reasoningTokens: Int = 0,
)

data class ModelResponse(
    val text: String,
    val thinking: String = "",
    val usage: ModelUsage = ModelUsage(),
    val stopReason: String = "",
    val requestId: String = "",
    val latencyMs: Long = 0,
)

/** 平台实际实现：JVM 用 java.net.http，iOS/Android 用各自 HTTP 客户端。 */
interface ModelTransport {
    suspend fun send(config: ModelConfig, request: ModelRequest): ModelResponse
}

class ModelFailure(val code: String, override val message: String, val retryable: Boolean = false) : Exception(message)

/** 始终既约，num 为正负分子，den 恒正。 */
class Rational(rawNum: Long, rawDen: Long = 1) : Comparable<Rational> {
    val num: Long
    val den: Long
    init {
        require(rawDen != 0L) { "分母不能为 0" }
        val g = gcd(abs(rawNum), abs(rawDen)); val d = rawDen / g
        num = if (d < 0) -rawNum / g else rawNum / g
        den = abs(d)
    }
    operator fun plus(o: Rational) = Rational(num * o.den + o.num * den, den * o.den)
    operator fun minus(o: Rational) = Rational(num * o.den - o.num * den, den * o.den)
    operator fun times(o: Rational) = Rational(num * o.num, den * o.den)
    operator fun div(o: Rational) = Rational(num * o.den, den * o.num)
    override fun compareTo(other: Rational): Int = (num * other.den).compareTo(other.num * den)
    fun isInteger(): Boolean = den == 1L
    fun toLongExact(): Long = if (isInteger()) num else error("$this 不是整数")
    override fun toString(): String = if (den == 1L) "$num" else "$num/$den"
    override fun equals(other: Any?): Boolean = other is Rational && num == other.num && den == other.den
    override fun hashCode(): Int = (num * 31 + den).hashCode()

    companion object {
        val ZERO = Rational(0)
        fun parse(s: String): Rational {
            val t = s.trim()
            val slash = t.split('/')
            if (slash.size == 2) return Rational(slash[0].toLong(), slash[1].toLong())
            if (slash.size > 2) error("非法分数：$s")
            if (t.contains('.')) {
                val neg = t.startsWith("-")
                val body = t.removePrefix("-").removePrefix("+")
                val bits = body.split('.')
                if (bits.size != 2 || bits[0].isEmpty() || bits[1].isEmpty() || bits[1].any { !it.isDigit() }) error("非法小数：$s")
                val den = pow10(bits[1].length)
                val num = (bits[0].ifEmpty { "0" } + bits[1]).toLongOrNull() ?: error("非法小数：$s")
                return Rational(if (neg) -num else num, den)
            }
            return Rational(t.toLong(), 1)
        }
        private fun pow10(n: Int): Long {
            var v = 1L
            repeat(n) { v *= 10L }
            return v
        }
        private fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    }
}

data class DraftAttributes(
    val keyFifths: Int,
    val timeBeats: Int,
    val timeBeatType: Int,
    val clefSign: String = "G",
    val clefLine: Int = 2,
    val clefOctaveChange: Int = -1,
) {
    val measureQuarters: Rational get() = Rational(4L * timeBeats, timeBeatType.toLong())
    fun toJson(): JsonValue.Obj = JsonValue.Obj(
        linkedMapOf(
            "key_fifths" to JsonValue.Num(keyFifths.toDouble()),
            "time" to JsonValue.Obj(linkedMapOf(
                "beats" to JsonValue.Num(timeBeats.toDouble()),
                "beat_type" to JsonValue.Num(timeBeatType.toDouble()),
            )),
            "clef" to JsonValue.Obj(linkedMapOf(
                "sign" to JsonValue.Str(clefSign),
                "line" to JsonValue.Num(clefLine.toDouble()),
                "octave_change" to JsonValue.Num(clefOctaveChange.toDouble()),
            )),
        ),
    )
    companion object {
        fun parse(o: JsonObj): DraftAttributes {
            val t = o.obj("time"); val c = o.obj("clef")
            return DraftAttributes(
                keyFifths = o.int("key_fifths"),
                timeBeats = t.int("beats"), timeBeatType = t.int("beat_type"),
                clefSign = c.str("sign").uppercase(), clefLine = c.int("line"),
                clefOctaveChange = c.intOrNull("octave_change") ?: 0,
            )
        }
    }
}

data class DraftEvent(
    val voice: String,
    val staff: Int = 1,
    val onset: Rational,
    val duration: Rational,
    val rest: Boolean = false,
    val step: String? = null,
    val alter: Int = 0,
    val octave: Int? = null,
    val grace: Boolean = false,
    val notehead: String? = null,
    val tieStart: Boolean = false,
    val tieStop: Boolean = false,
    val slurStart: Int? = null,
    val slurStop: Int? = null,
    val tupletActual: Int? = null,
    val tupletNormal: Int? = null,
    val tremoloStrokes: Int? = null,
    val tremoloType: String? = null,
) {
    val end: Rational get() = if (grace) onset else onset + duration
    fun canonical(): String = buildString {
        append("m|v=").append(voice).append("|s=").append(staff)
        append("|on=").append(onset).append("|dur=").append(duration)
        append("|rest=").append(rest).append("|grace=").append(grace)
        append("|p=").append(if (rest) "-" else "${step ?: "?"}${alter}${octave ?: "?"}")
        append("|head=").append(notehead ?: "").append("|tie=").append(if (tieStart) "S" else "").append(if (tieStop) "s" else "")
        append("|slur=").append(slurStart ?: "").append("/").append(slurStop ?: "")
        append("|tup=").append(tupletActual ?: "").append(":").append(tupletNormal ?: "")
        append("|trem=").append(tremoloStrokes ?: "").append(":").append(tremoloType ?: "")
    }
    fun toJson(): JsonValue.Obj {
        val m = linkedMapOf<String, JsonValue>(
            "voice" to JsonValue.Str(voice), "staff" to JsonValue.Num(staff.toDouble()),
            "onset" to JsonValue.Str(onset.toString()), "duration" to JsonValue.Str(duration.toString()),
            "rest" to JsonValue.Bool(rest),
        )
        if (!rest) {
            m["step"] = JsonValue.Str(step ?: error("有音高的音符缺 step"))
            m["alter"] = JsonValue.Num(alter.toDouble())
            m["octave"] = JsonValue.Num((octave ?: error("有音高的音符缺 octave")).toDouble())
        }
        if (grace) m["grace"] = JsonValue.Bool(true)
        notehead?.let { m["notehead"] = JsonValue.Str(it) }
        if (tieStart) m["tie_start"] = JsonValue.Bool(true)
        if (tieStop) m["tie_stop"] = JsonValue.Bool(true)
        slurStart?.let { m["slur_start"] = JsonValue.Num(it.toDouble()) }
        slurStop?.let { m["slur_stop"] = JsonValue.Num(it.toDouble()) }
        if (tupletActual != null || tupletNormal != null) {
            m["tuplet"] = JsonValue.Obj(linkedMapOf(
                "actual" to JsonValue.Num((tupletActual ?: 0).toDouble()),
                "normal" to JsonValue.Num((tupletNormal ?: 0).toDouble()),
            ))
        }
        if (tremoloStrokes != null) {
            m["tremolo"] = JsonValue.Obj(linkedMapOf(
                "strokes" to JsonValue.Num(tremoloStrokes.toDouble()),
                "type" to JsonValue.Str(tremoloType ?: "single"),
            ))
        }
        return JsonValue.Obj(m)
    }
}

data class DraftMeasure(
    val number: Int,
    val attributes: DraftAttributes? = null,
    val events: List<DraftEvent>,
    /** 归一化到本 system 全宽图的 [x0,y0,x1,y1]，仅用于定位/裁图。 */
    val bbox: List<Double>? = null,
) {
    fun toJson(): JsonValue.Obj {
        val m = linkedMapOf<String, JsonValue>(
            "number" to JsonValue.Num(number.toDouble()),
            "events" to JsonValue.Arr(events.map { it.toJson() }),
        )
        attributes?.let { m["attributes"] = it.toJson() }
        bbox?.takeIf { it.size == 4 }?.let { b -> m["bbox"] = JsonValue.Arr(b.map { JsonValue.Num(it) }) }
        return JsonValue.Obj(m)
    }
}

data class DraftUncertainty(
    val measure: Int?,
    val voice: String? = null,
    val onset: String? = null,
    val detail: String,
) {
    fun key(): String = "${measure ?: "?"}|${voice ?: "?"}|${onset ?: "?"}|$detail"
    fun toJson(): JsonValue.Obj {
        val m = linkedMapOf<String, JsonValue>("detail" to JsonValue.Str(detail))
        measure?.let { m["measure"] = JsonValue.Num(it.toDouble()) }
        voice?.let { m["voice"] = JsonValue.Str(it) }
        onset?.let { m["onset"] = JsonValue.Str(it) }
        return JsonValue.Obj(m)
    }
}

data class DraftChange(
    val measure: Int,
    val location: String,
    val before: String,
    val after: String,
    val evidence: String,
    val cropId: String? = null,
) {
    fun toJson(): JsonValue.Obj = JsonValue.Obj(linkedMapOf(
        "measure" to JsonValue.Num(measure.toDouble()), "location" to JsonValue.Str(location),
        "before" to JsonValue.Str(before), "after" to JsonValue.Str(after),
        "evidence" to JsonValue.Str(evidence), "crop_id" to (cropId?.let { JsonValue.Str(it) } ?: JsonValue.Null),
    ))
}

data class SystemDraft(
    val startAttributes: DraftAttributes?,
    val measures: List<DraftMeasure>,
    val uncertainties: List<DraftUncertainty> = emptyList(),
    val changes: List<DraftChange> = emptyList(),
)

object DraftJson {
    fun parseSystem(text: String): SystemDraft {
        val root = JsonObj.of(Json.parse(extractJsonObject(text)), "$")
        val startAttributes = root.objOrNull("start_attributes")?.let { DraftAttributes.parse(it) }
        val measures = root.arr("measures").mapIndexed { idx, v ->
            val m = JsonObj.of(v, "$.measures[$idx]")
            val number = m.int("number")
            val attrs = m.objOrNull("attributes")?.let { DraftAttributes.parse(it) }
            val events = m.arr("events").mapIndexed { j, ev -> parseEvent(JsonObj.of(ev, "$.measures[$idx].events[$j]")) }
            val bbox = (m.raw("bbox") as? JsonValue.Arr)?.items?.map {
                (it as? JsonValue.Num)?.value ?: throw JsonParseException("bbox 必须是 4 个归一化数字")
            }?.also { if (it.size != 4) throw JsonParseException("bbox 必须恰有 4 个数字") }
            DraftMeasure(number, attrs, events, bbox)
        }
        val uncertainties = (root.raw("uncertainties") as? JsonValue.Arr)?.items?.mapIndexed { idx, v ->
            val u = JsonObj.of(v, "$.uncertainties[$idx]")
            DraftUncertainty(u.intOrNull("measure"), u.strOrNull("voice"), u.strOrNull("onset"), u.str("detail"))
        } ?: emptyList()
        val changes = (root.raw("changes") as? JsonValue.Arr)?.items?.mapIndexed { idx, v ->
            val c = JsonObj.of(v, "$.changes[$idx]")
            DraftChange(c.int("measure"), c.str("location"), c.str("before"), c.str("after"), c.str("evidence"), c.strOrNull("crop_id"))
        } ?: emptyList()
        return SystemDraft(startAttributes, measures, uncertainties, changes)
    }

    private fun parseEvent(o: JsonObj): DraftEvent {
        val rest = o.bool("rest", false)
        val tuplet = o.objOrNull("tuplet")
        val trem = o.objOrNull("tremolo")
        val step = o.strOrNull("step")?.uppercase()
        val octave = o.intOrNull("octave")
        if (!rest) {
            if (step !in listOf("A", "B", "C", "D", "E", "F", "G")) throw JsonParseException("step 非法：$step")
            if (octave == null) throw JsonParseException("有音高事件缺 octave")
        }
        val durText = o.strOrNull("duration")
        val grace = o.bool("grace", false)
        val duration = when {
            grace -> Rational.ZERO
            durText == null -> throw JsonParseException("非倚音事件缺 duration")
            else -> Rational.parse(durText)
        }
        if (duration < Rational.ZERO) throw JsonParseException("duration 不能为负")
        return DraftEvent(
            voice = o.str("voice"), staff = o.intOrNull("staff") ?: 1,
            onset = Rational.parse(o.str("onset")), duration = duration,
            rest = rest, step = step, alter = o.intOrNull("alter") ?: 0, octave = octave,
            grace = grace, notehead = o.strOrNull("notehead"),
            tieStart = o.bool("tie_start", false), tieStop = o.bool("tie_stop", false),
            slurStart = o.intOrNull("slur_start"), slurStop = o.intOrNull("slur_stop"),
            tupletActual = tuplet?.intOrNull("actual"), tupletNormal = tuplet?.intOrNull("normal"),
            tremoloStrokes = trem?.intOrNull("strokes"), tremoloType = trem?.strOrNull("type"),
        )
    }

    /**
     * 只剥掉模型有时会包在 JSON 外的 Markdown 代码围栏；绝不从任意叙述里抠 JSON。
     * 若首尾不是围栏且全文不是 JSON，直接解析失败交由重试。
     */
    fun extractJsonObject(text: String): String {
        val t = text.trim()
        if (t.startsWith("{") && t.endsWith("}")) return t
        val fence = Regex("^```(?:json)?\\s*\\n([\\s\\S]*?)\\n```$").matchEntire(t)
        if (fence != null) return fence.groupValues[1].trim()
        throw JsonParseException("模型输出不是单一 JSON 对象（收到 ${t.length} 字符，开头：${t.take(120).replace("\n", " ")}）")
    }

    fun systemToJson(measures: List<DraftMeasure>, uncertainties: List<DraftUncertainty> = emptyList(), attributes: DraftAttributes? = null): String {
        val root = linkedMapOf<String, JsonValue>("measures" to JsonValue.Arr(measures.map { it.toJson() }))
        if (attributes != null) root["start_attributes"] = attributes.toJson()
        if (uncertainties.isNotEmpty()) root["uncertainties"] = JsonValue.Arr(uncertainties.map { it.toJson() })
        return Json.stringify(JsonValue.Obj(root))
    }
}
