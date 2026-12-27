package com.guitarscore.core.recognition.agent

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.identify.JsonSyntaxException
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.RecognitionImagePart
import com.guitarscore.core.recognition.identify.RecognitionToolCall
import com.guitarscore.core.recognition.identify.RecognitionToolSpec
import com.guitarscore.core.recognition.identify.StrictJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlin.math.ceil
import kotlin.math.floor

/** S2 唯一允许的四个工具名（冻结于开发手册 §5）。 */
object RecognitionToolNames {
    const val CROP_ZOOM = "crop_zoom"
    const val GET_LINE_HINT = "get_line_hint"
    const val SYMBOL_TABLE_LOOKUP = "symbol_table_lookup"
    const val REPORT_UNCERTAIN = "report_uncertain"

    val ALLOWED: Set<String> = setOf(CROP_ZOOM, GET_LINE_HINT, SYMBOL_TABLE_LOOKUP, REPORT_UNCERTAIN)
}

data class RecognitionToolResult(
    /** 严格 JSON 文本，作为 TOOL 消息回给模型。 */
    val contentJson: String,
    val images: List<RecognitionImagePart> = emptyList(),
    /** 仅 report_uncertain 成功时附带；由调用器并入最终 LineResult.uncertainties。 */
    val reportedUncertainty: Uncertainty? = null,
    /** 工具侧拒绝/参数错误时的稳定错误码；成功为 null。 */
    val error: String? = null,
)

/**
 * 程序侧工具执行器。实现不得直接读模型选择的文件路径或写库：
 * 输入只有这一行的已验证裁图和程序提供的提示/符号表；白名单由调用器再次强制。
 */
interface RecognitionToolset {
    val specs: List<RecognitionToolSpec>
    suspend fun execute(call: RecognitionToolCall): RecognitionToolResult
}

/**
 * V21-201 的四个内置程序工具。全部纯 KMP、确定性、只操作这一行已解码的 GrayPage 与注入数据。
 * - crop_zoom：从行裁图按归一化 bbox 程序裁切（可整数倍放大），返回 PNG + 程序计算的像素框/哈希；
 * - get_line_hint：返回上一行末有效谱号/调号/拍号或 null；
 * - symbol_table_lookup：按注入的符号表精确查询，不猜、不联网；
 * - report_uncertain：登记模型自报的不确定项，由调用器并入最终结果。
 */
class ProgramRecognitionTools(
    private val crop: GrayPage,
    private val inherited: LineAttributes?,
    private val symbolTable: Map<String, String> = emptyMap(),
    private val maxArgumentChars: Int = 16_384,
    private val maxOutputPixels: Int = 8_000_000,
) : RecognitionToolset {
    private var nextUncertainty = 1

    override val specs: List<RecognitionToolSpec> = listOf(
        RecognitionToolSpec(
            name = RecognitionToolNames.CROP_ZOOM,
            description = "按归一化 bbox 从本行裁图取局部放大图。bbox=[x0,y0,x1,y1]，坐标相对本行裁图且 0<=x0<x1<=1、0<=y0<y1<=1；zoom 为 1..4 的整数倍。",
            parametersJsonSchema = CROP_ZOOM_SCHEMA,
        ),
        RecognitionToolSpec(
            name = RecognitionToolNames.GET_LINE_HINT,
            description = "读取本行开头可继承的上一行末有效谱号、调号、拍号；首页第一行为 null。",
            parametersJsonSchema = EMPTY_OBJECT_SCHEMA,
        ),
        RecognitionToolSpec(
            name = RecognitionToolNames.SYMBOL_TABLE_LOOKUP,
            description = "用精确符号名查程序提供的符号总表；查不到返回 found=false，不得据此猜读。",
            parametersJsonSchema = SYMBOL_LOOKUP_SCHEMA,
        ),
        RecognitionToolSpec(
            name = RecognitionToolNames.REPORT_UNCERTAIN,
            description = "登记看不清、歧义、缺证据或模型自报的不确定项；reason 必填，bbox 为行内归一化坐标。最终 JSON 的 uncertainties 也须保留。",
            parametersJsonSchema = REPORT_UNCERTAIN_SCHEMA,
        ),
    )

    override suspend fun execute(call: RecognitionToolCall): RecognitionToolResult {
        if (call.name !in RecognitionToolNames.ALLOWED) {
            return errorResult("tool_not_allowed")
        }
        val args = try {
            parseArguments(call.argumentsJson)
        } catch (e: ToolArgumentException) {
            return errorResult("invalid_tool_arguments", e.message ?: "参数不合法")
        } catch (e: JsonSyntaxException) {
            return errorResult("invalid_tool_arguments", "参数不是严格 JSON：${e.message}")
        }
        return try {
            when (call.name) {
                RecognitionToolNames.CROP_ZOOM -> cropZoom(args)
                RecognitionToolNames.GET_LINE_HINT -> getLineHint(args)
                RecognitionToolNames.SYMBOL_TABLE_LOOKUP -> symbolLookup(args)
                RecognitionToolNames.REPORT_UNCERTAIN -> reportUncertain(args)
                else -> errorResult("tool_not_allowed")
            }
        } catch (e: ToolArgumentException) {
            errorResult("invalid_tool_arguments", e.message ?: "参数不合法")
        }
    }

    private fun cropZoom(args: Map<String, RJson>): RecognitionToolResult {
        requireKeys(args, required = setOf("bbox"), optional = setOf("zoom"))
        val box = parseBox(args.getValue("bbox"), "bbox")
        val zoom = when (val z = args["zoom"]) {
            null -> 1
            is RJson.Num -> {
                val d = z.value
                if (!d.isFinite() || d % 1.0 != 0.0 || d < 1.0 || d > 4.0) {
                    throw ToolArgumentException("zoom 必须是 1..4 的整数")
                }
                d.toInt()
            }
            else -> throw ToolArgumentException("zoom 必须是 1..4 的整数")
        }
        val x0 = floor(box.x0 * crop.width).toInt().coerceIn(0, crop.width - 1)
        val y0 = floor(box.y0 * crop.height).toInt().coerceIn(0, crop.height - 1)
        val x1 = ceil(box.x1 * crop.width).toInt().coerceIn(x0 + 1, crop.width)
        val y1 = ceil(box.y1 * crop.height).toInt().coerceIn(y0 + 1, crop.height)
        val cropped = crop.crop(x0, y0, x1, y1)
        val outputPixels = cropped.width.toLong() * cropped.height.toLong() * zoom.toLong() * zoom.toLong()
        if (outputPixels > maxOutputPixels.toLong()) {
            return errorResult("image_too_large", "请求的放大图超过 $maxOutputPixels 像素上限")
        }
        val out = if (zoom == 1) cropped else upscaleNearest(cropped, zoom)
        val png = GrayPng.encode(out)
        val payload = objectJson(
            "ok" to RJson.Bool(true),
            "pixel_bbox" to intArrayJson(listOf(x0, y0, x1, y1)),
            "zoom" to RJson.Num(zoom.toDouble()),
            "width" to RJson.Num(out.width.toDouble()),
            "height" to RJson.Num(out.height.toDouble()),
            "crop_sha256" to RJson.Str(Sha256.hex(png)),
        )
        return RecognitionToolResult(
            contentJson = StrictJson.stringify(payload),
            images = listOf(RecognitionImagePart("image/png", png, out.width, out.height)),
        )
    }

    private fun getLineHint(args: Map<String, RJson>): RecognitionToolResult {
        requireKeys(args, required = emptySet(), optional = emptySet())
        val inheritedJson: RJson = inherited?.let { attributesJson(it) } ?: RJson.Null
        val payload = objectJson(
            "ok" to RJson.Bool(true),
            "inherited" to inheritedJson,
        )
        return RecognitionToolResult(StrictJson.stringify(payload))
    }

    private fun symbolLookup(args: Map<String, RJson>): RecognitionToolResult {
        requireKeys(args, required = setOf("symbol"), optional = emptySet())
        val symbol = (args.getValue("symbol") as? RJson.Str)?.value
            ?: throw ToolArgumentException("symbol 必须是字符串")
        if (symbol.isBlank() || symbol.length > 64) {
            throw ToolArgumentException("symbol 必须非空且不超过 64 字符")
        }
        val description = symbolTable[symbol]
        val payload = if (description == null) {
            objectJson(
                "ok" to RJson.Bool(true),
                "found" to RJson.Bool(false),
                "symbol" to RJson.Str(symbol),
            )
        } else {
            objectJson(
                "ok" to RJson.Bool(true),
                "found" to RJson.Bool(true),
                "symbol" to RJson.Str(symbol),
                "description" to RJson.Str(description),
            )
        }
        return RecognitionToolResult(StrictJson.stringify(payload))
    }

    private fun reportUncertain(args: Map<String, RJson>): RecognitionToolResult {
        requireKeys(
            args,
            required = setOf("reason", "kind"),
            optional = setOf("measure", "event_id", "bbox"),
        )
        val reason = (args.getValue("reason") as? RJson.Str)?.value
            ?: throw ToolArgumentException("reason 必须是字符串")
        if (reason.isBlank() || reason.length > 1_000) {
            throw ToolArgumentException("reason 必须非空且不超过 1000 字符")
        }
        val kind = (args.getValue("kind") as? RJson.Str)?.value
            ?: throw ToolArgumentException("kind 必须是字符串")
        if (kind !in UNCERTAINTY_KINDS) {
            throw ToolArgumentException("kind 必须是 ${UNCERTAINTY_KINDS.joinToString()}")
        }
        val measure = when (val v = args["measure"]) {
            null, RJson.Null -> null
            is RJson.Num -> {
                val d = v.value
                if (!d.isFinite() || d % 1.0 != 0.0 || d < 0.0 || d > Int.MAX_VALUE) {
                    throw ToolArgumentException("measure 必须是非负整数或 null")
                }
                d.toInt()
            }
            else -> throw ToolArgumentException("measure 必须是非负整数或 null")
        }
        val eventId = when (val v = args["event_id"]) {
            null, RJson.Null -> null
            is RJson.Str -> v.value
            else -> throw ToolArgumentException("event_id 必须是字符串或 null")
        }
        val bbox = when (val v = args["bbox"]) {
            null, RJson.Null -> null
            else -> parseBox(v, "bbox")
        }
        val id = "u-tool-${nextUncertainty++}"
        val uncertainty = Uncertainty(
            id = id,
            measure = measure,
            eventId = eventId,
            bbox = bbox,
            reason = reason,
            kind = kind,
        )
        val payload = objectJson(
            "ok" to RJson.Bool(true),
            "recorded" to RJson.Bool(true),
            "id" to RJson.Str(id),
        )
        return RecognitionToolResult(
            contentJson = StrictJson.stringify(payload),
            reportedUncertainty = uncertainty,
        )
    }

    private fun parseArguments(text: String): Map<String, RJson> {
        val root = StrictJson.parse(text, maxChars = maxArgumentChars)
        val obj = root as? RJson.Obj ?: throw ToolArgumentException("参数必须是 JSON 对象")
        return obj.fields
    }

    private fun requireKeys(
        args: Map<String, RJson>,
        required: Set<String>,
        optional: Set<String>,
    ) {
        val allowed = required + optional
        val extra = args.keys - allowed
        if (extra.isNotEmpty()) throw ToolArgumentException("多出参数 ${extra.sorted().joinToString()}")
        val missing = required - args.keys
        if (missing.isNotEmpty()) throw ToolArgumentException("缺少参数 ${missing.sorted().joinToString()}")
    }

    private fun parseBox(v: RJson, name: String): BBox {
        val items = (v as? RJson.Arr)?.items ?: throw ToolArgumentException("$name 必须是四个数的数组")
        if (items.size != 4) throw ToolArgumentException("$name 必须恰有 4 个数")
        val nums = items.map {
            val d = (it as? RJson.Num)?.value ?: throw ToolArgumentException("$name 只能包含数字")
            if (!d.isFinite() || d < 0.0 || d > 1.0) {
                throw ToolArgumentException("$name 每个分量必须在 [0,1] 内")
            }
            d
        }
        if (!(nums[2] > nums[0] && nums[3] > nums[1])) {
            throw ToolArgumentException("$name 必须 x1>x0 且 y1>y0")
        }
        return BBox(nums[0], nums[1], nums[2], nums[3])
    }

    private fun attributesJson(a: LineAttributes): RJson = objectJson(
        "clef" to objectJson(
            "sign" to RJson.Str(a.clef.sign),
            "line" to RJson.Num(a.clef.line.toDouble()),
            "octave_change" to RJson.Num(a.clef.octaveChange.toDouble()),
        ),
        "key" to objectJson(
            "fifths" to RJson.Num(a.key.fifths.toDouble()),
            "mode" to (a.key.mode?.let { RJson.Str(it) } ?: RJson.Null),
        ),
        "time" to objectJson(
            "beats" to RJson.Num(a.time.beats.toDouble()),
            "beat_type" to RJson.Num(a.time.beatType.toDouble()),
        ),
    )

    private fun upscaleNearest(src: GrayPage, zoom: Int): GrayPage {
        val w = src.width * zoom
        val h = src.height * zoom
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val sy = y / zoom
            for (x in 0 until w) {
                out[y * w + x] = src.pixels[sy * src.width + x / zoom]
            }
        }
        return GrayPage(w, h, out)
    }

    private fun errorResult(code: String, message: String? = null): RecognitionToolResult {
        val fields = linkedMapOf<String, RJson>(
            "ok" to RJson.Bool(false),
            "error" to RJson.Str(code),
        )
        if (message != null) fields["message"] = RJson.Str(message.take(300))
        return RecognitionToolResult(StrictJson.stringify(RJson.Obj(fields)), error = code)
    }

    private fun intArrayJson(values: List<Int>): RJson =
        RJson.Arr(values.map { RJson.Num(it.toDouble()) })

    private fun objectJson(vararg pairs: Pair<String, RJson>): RJson.Obj =
        RJson.Obj(linkedMapOf(*pairs))

    private class ToolArgumentException(message: String) : Exception(message)

    companion object {
        private val UNCERTAINTY_KINDS = setOf("illegible", "ambiguous", "model_reported", "missing_evidence")

        private val EMPTY_OBJECT_SCHEMA = """
            {"type":"object","additionalProperties":false,"properties":{}}
        """.trimIndent()

        private val CROP_ZOOM_SCHEMA = """
            {
              "type":"object",
              "additionalProperties":false,
              "required":["bbox"],
              "properties":{
                "bbox":{
                  "type":"array","minItems":4,"maxItems":4,
                  "prefixItems":[
                    {"type":"number","minimum":0,"maximum":1},
                    {"type":"number","minimum":0,"maximum":1},
                    {"type":"number","minimum":0,"maximum":1},
                    {"type":"number","minimum":0,"maximum":1}
                  ]
                },
                "zoom":{"type":"integer","minimum":1,"maximum":4}
              }
            }
        """.trimIndent()

        private val SYMBOL_LOOKUP_SCHEMA = """
            {
              "type":"object",
              "additionalProperties":false,
              "required":["symbol"],
              "properties":{"symbol":{"type":"string","minLength":1,"maxLength":64}}
            }
        """.trimIndent()

        private val REPORT_UNCERTAIN_SCHEMA = """
            {
              "type":"object",
              "additionalProperties":false,
              "required":["reason","kind"],
              "properties":{
                "reason":{"type":"string","minLength":1,"maxLength":1000},
                "kind":{"type":"string","enum":["illegible","ambiguous","model_reported","missing_evidence"]},
                "measure":{"type":["integer","null"],"minimum":0},
                "event_id":{"type":["string","null"]},
                "bbox":{
                  "type":["array","null"],"minItems":4,"maxItems":4,
                  "prefixItems":[
                    {"type":"number","minimum":0,"maximum":1},
                    {"type":"number","minimum":0,"maximum":1},
                    {"type":"number","minimum":0,"maximum":1},
                    {"type":"number","minimum":0,"maximum":1}
                  ]
                }
              }
            }
        """.trimIndent()
    }
}
