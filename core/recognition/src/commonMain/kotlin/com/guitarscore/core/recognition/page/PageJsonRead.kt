package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.identify.JsonSyntaxException
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson

/** 页层严格 JSON 读取工具：拒绝重复键（StrictJson）、缺失/多余字段、非整数、非有限数。 */
internal object PageJsonRead {
    const val MAX_CHARS = 4_000_000

    fun parse(text: String): RJson = try {
        StrictJson.parse(text, maxChars = MAX_CHARS)
    } catch (e: JsonSyntaxException) {
        throw PageContractException("$: ${e.message ?: "JSON 语法错误"}")
    }

    fun fail(path: String, message: String): Nothing = throw PageContractException("$path: $message")

    fun obj(v: RJson, path: String, keys: Set<String>): Map<String, RJson> {
        val o = v as? RJson.Obj ?: fail(path, "期待对象")
        val extra = o.fields.keys - keys
        if (extra.isNotEmpty()) fail(path, "多出字段 ${extra.sorted().joinToString()}")
        val missing = keys - o.fields.keys
        if (missing.isNotEmpty()) fail(path, "缺少必填字段 ${missing.sorted().joinToString()}")
        return o.fields
    }

    fun array(v: RJson, path: String): List<RJson> = (v as? RJson.Arr)?.items ?: fail(path, "期待数组")

    fun string(v: RJson, path: String, nonEmpty: Boolean = false): String {
        val s = (v as? RJson.Str)?.value ?: fail(path, "期待字符串")
        try { PageCanonical.validateUnicode(s) } catch (e: PageContractException) { fail(path, e.message ?: "非法字符串") }
        if (nonEmpty && s.isEmpty()) fail(path, "不能为空字符串")
        return s
    }

    fun stringField(m: Map<String, RJson>, key: String, path: String, nonEmpty: Boolean = false): String =
        string(m.getValue(key), "$path.$key", nonEmpty)

    fun nullableString(v: RJson, path: String): String? = when (v) {
        RJson.Null -> null
        is RJson.Str -> string(v, path)
        else -> fail(path, "期待字符串或 null")
    }

    fun nullableStringField(m: Map<String, RJson>, key: String, path: String): String? =
        nullableString(m.getValue(key), "$path.$key")

    fun bool(v: RJson, path: String): Boolean = (v as? RJson.Bool)?.value ?: fail(path, "期待布尔")
    fun boolField(m: Map<String, RJson>, key: String, path: String): Boolean = bool(m.getValue(key), "$path.$key")

    fun number(v: RJson, path: String): Double {
        val d = (v as? RJson.Num)?.value ?: fail(path, "期待数字")
        if (!d.isFinite()) fail(path, "数字必须有限")
        return d
    }

    fun numberField(m: Map<String, RJson>, key: String, path: String): Double = number(m.getValue(key), "$path.$key")

    fun nullableNumber(v: RJson, path: String): Double? = when (v) {
        RJson.Null -> null
        is RJson.Num -> number(v, path)
        else -> fail(path, "期待数字或 null")
    }

    fun nullableNumberField(m: Map<String, RJson>, key: String, path: String): Double? =
        nullableNumber(m.getValue(key), "$path.$key")

    fun integer(v: RJson, path: String, min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Int {
        val d = number(v, path)
        if (d != kotlin.math.floor(d) || d < min.toDouble() || d > max.toDouble()) {
            fail(path, "期待范围 $min..$max 的整数")
        }
        return d.toInt()
    }

    fun integerField(m: Map<String, RJson>, key: String, path: String, min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Int =
        integer(m.getValue(key), "$path.$key", min, max)

    fun nullableInteger(v: RJson, path: String, min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Int? = when (v) {
        RJson.Null -> null
        else -> integer(v, path, min, max)
    }

    fun nullableIntegerField(m: Map<String, RJson>, key: String, path: String, min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Int? =
        nullableInteger(m.getValue(key), "$path.$key", min, max)

    fun long(v: RJson, path: String, min: Long = Long.MIN_VALUE, max: Long = Long.MAX_VALUE): Long {
        val d = number(v, path)
        if (d != kotlin.math.floor(d) || d < min.toDouble() || d > max.toDouble()) {
            fail(path, "期待范围 $min..$max 的整数")
        }
        // JSON 数字由 Double 承载：超出 2^53 的整数不能无歧义恢复，页层不接收。
        if (d < -9_007_199_254_740_992.0 || d > 9_007_199_254_740_992.0) fail(path, "整数超出精确可表示范围")
        return d.toLong()
    }

    fun longField(m: Map<String, RJson>, key: String, path: String, min: Long = Long.MIN_VALUE, max: Long = Long.MAX_VALUE): Long =
        long(m.getValue(key), "$path.$key", min, max)

    fun nullableLong(v: RJson, path: String, min: Long = Long.MIN_VALUE, max: Long = Long.MAX_VALUE): Long? = when (v) {
        RJson.Null -> null
        else -> long(v, path, min, max)
    }

    fun nullableLongField(m: Map<String, RJson>, key: String, path: String, min: Long = Long.MIN_VALUE, max: Long = Long.MAX_VALUE): Long? =
        nullableLong(m.getValue(key), "$path.$key", min, max)

    fun box(v: RJson, path: String): BBox {
        val items = array(v, path)
        if (items.size != 4) fail(path, "bbox 必须恰有 4 个数")
        val values = items.mapIndexed { i, x -> number(x, "$path[$i]") }
        if (values[2] < values[0] || values[3] < values[1]) fail(path, "bbox 要求 x1>=x0 且 y1>=y0")
        return BBox(values[0], values[1], values[2], values[3])
    }

    fun nullableBox(v: RJson, path: String): BBox? = when (v) {
        RJson.Null -> null
        else -> box(v, path)
    }

    fun nullableBoxField(m: Map<String, RJson>, key: String, path: String): BBox? =
        nullableBox(m.getValue(key), "$path.$key")

    fun stringList(v: RJson, path: String): List<String> =
        array(v, path).mapIndexed { i, x -> string(x, "$path[$i]") }

    fun stringListField(m: Map<String, RJson>, key: String, path: String): List<String> =
        stringList(m.getValue(key), "$path.$key")

    fun hex64(v: RJson, path: String): String {
        val s = string(v, path)
        if (!PageCanonical.isHex64(s)) fail(path, "应为 64 位小写 hex")
        return s
    }

    fun hex64Field(m: Map<String, RJson>, key: String, path: String): String = hex64(m.getValue(key), "$path.$key")

    fun nullableHex64(v: RJson, path: String): String? = when (v) {
        RJson.Null -> null
        else -> hex64(v, path)
    }

    fun nullableHex64Field(m: Map<String, RJson>, key: String, path: String): String? =
        nullableHex64(m.getValue(key), "$path.$key")

    fun enumField(m: Map<String, RJson>, key: String, path: String, allowed: Set<String>): String {
        val s = stringField(m, key, path)
        if (s !in allowed) fail("$path.$key", "非法值 '$s'")
        return s
    }
}
