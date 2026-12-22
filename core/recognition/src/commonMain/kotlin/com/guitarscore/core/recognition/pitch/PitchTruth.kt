package com.guitarscore.core.recognition.pitch

import com.guitarscore.core.recognition.identify.JsonSyntaxException
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson

/** 固定逐行真值：只含系统编号、页内顺序和印刷音高 token。 */
data class PitchTruthSystem(
    val systemId: String,
    val pageNumber: Int,
    val orderInPage: Int,
    val pitches: List<PrintedPitch>,
)

data class PitchTruthDocument(
    val schema: String,
    val scope: String,
    val referenceSha256: String,
    val systems: List<PitchTruthSystem>,
)

class PitchTruthException(message: String) : Exception(message)

/**
 * 解析固定真值文件 `recognition-pitch-truth/1.0`。真值只用于离线/回放评测，
 * 不进入模型请求，也不改变任何产品结果。
 */
object PitchTruthParser {
    const val SCHEMA = "recognition-pitch-truth/1.0"
    const val SCOPE = "printed_pitched_notehead_sequence_only"

    fun parse(text: String, maxChars: Int = 2_000_000): PitchTruthDocument {
        val root = try {
            StrictJson.parse(text, maxChars = maxChars)
        } catch (e: JsonSyntaxException) {
            throw PitchTruthException("真值 JSON 语法错误：${e.message}")
        }
        val obj = root as? RJson.Obj ?: throw PitchTruthException("真值根必须是对象")
        val schema = obj.string("schema")
        if (schema != SCHEMA) throw PitchTruthException("不支持的真值 schema=$schema")
        val scope = obj.string("scope")
        if (scope != SCOPE) throw PitchTruthException("不支持的真值口径 scope=$scope")
        val sha = obj.string("reference_sha256")
        if (!Regex("^[0-9a-f]{64}$").matches(sha)) throw PitchTruthException("reference_sha256 必须是 64 位小写十六进制")
        val arr = obj.fields["systems"] as? RJson.Arr ?: throw PitchTruthException("systems 必须是数组")
        if (arr.items.isEmpty()) throw PitchTruthException("systems 不能为空")
        val systems = arr.items.mapIndexed { index, item ->
            val path = "$.systems[$index]"
            val o = item as? RJson.Obj ?: throw PitchTruthException("$path 必须是对象")
            val sid = o.string("system_id", path)
            if (!Regex("^p[0-9]{3}-s[0-9]{2}$").matches(sid)) throw PitchTruthException("$path.system_id 非法：$sid")
            val page = o.int("page_number", path)
            val order = o.int("order_in_page", path)
            if (page < 1) throw PitchTruthException("$path.page_number 必须 >=1")
            if (order < 1) throw PitchTruthException("$path.order_in_page 必须 >=1")
            val notes = (o.fields["notes"] as? RJson.Arr ?: throw PitchTruthException("$path.notes 必须是数组"))
                .items.mapIndexed { ni, token ->
                    val s = (token as? RJson.Str)?.value ?: throw PitchTruthException("$path.notes[$ni] 必须是字符串")
                    PrintedPitch.parseToken(s) ?: throw PitchTruthException("$path.notes[$ni] 不是合法音高：$s")
                }
            if (notes.isEmpty()) throw PitchTruthException("$path.notes 不能为空（空行不应进入固定真值）")
            PitchTruthSystem(sid, page, order, notes)
        }
        val ids = systems.map { it.systemId }
        if (ids.size != ids.toSet().size) throw PitchTruthException("systems 中 system_id 重复")
        return PitchTruthDocument(schema, scope, sha, systems)
    }

    private fun RJson.Obj.string(key: String, path: String = "$"): String =
        (fields[key] as? RJson.Str)?.value ?: throw PitchTruthException("$path.$key 必须是字符串")

    private fun RJson.Obj.int(key: String, path: String): Int {
        val d = (fields[key] as? RJson.Num)?.value ?: throw PitchTruthException("$path.$key 必须是整数")
        if (!d.isFinite() || d % 1.0 != 0.0 || d < 0 || d > Int.MAX_VALUE) {
            throw PitchTruthException("$path.$key 必须是非负整数")
        }
        return d.toInt()
    }
}
