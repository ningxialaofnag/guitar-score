package com.guitarscore.core.llmomr

/**
 * 零依赖 JSON：模型只允许输出本模块定义的结构化 JSON。解析失败必须让当前调用失败并重试，
 * 不能猜字段或接受 Markdown 包着的任意内容。
 */
sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val value: Double) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

class JsonParseException(message: String) : Exception(message)

object Json {
    fun parse(text: String): JsonValue = Reader(text.trim()).parseDocument()

    fun stringify(value: JsonValue): String = buildString { write(value) }

    private fun StringBuilder.write(v: JsonValue) {
        when (v) {
            is JsonValue.Obj -> {
                append('{')
                var first = true
                for ((k, x) in v.fields) {
                    if (!first) append(',')
                    first = false
                    appendQuoted(k); append(':'); write(x)
                }
                append('}')
            }
            is JsonValue.Arr -> {
                append('[')
                v.items.forEachIndexed { i, x -> if (i > 0) append(','); write(x) }
                append(']')
            }
            is JsonValue.Str -> appendQuoted(v.value)
            is JsonValue.Num -> {
                val d = v.value
                if (d.isFinite() && d == d.toLong().toDouble()) append(d.toLong()) else append(d)
            }
            is JsonValue.Bool -> append(v.value)
            JsonValue.Null -> append("null")
        }
    }

    private fun StringBuilder.appendQuoted(s: String) {
        append('"')
        for (ch in s) when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) append("\\u").append(ch.code.toString(16).padStart(4, '0')) else append(ch)
        }
        append('"')
    }

    private class Reader(private val text: String) {
        private var i = 0
        fun parseDocument(): JsonValue {
            skip(); val v = value(); skip()
            if (i != text.length) fail("文档结尾有多余内容")
            return v
        }
        private fun value(): JsonValue {
            skip(); if (i >= text.length) fail("已到结尾")
            return when (text[i]) {
                '{' -> obj(); '[' -> arr(); '"' -> JsonValue.Str(str())
                't' -> literal("true", JsonValue.Bool(true))
                'f' -> literal("false", JsonValue.Bool(false))
                'n' -> literal("null", JsonValue.Null)
                '-', in '0'..'9' -> num()
                else -> fail("非法字符 '${text[i]}'")
            }
        }
        private fun obj(): JsonValue.Obj {
            i++; skip(); val out = LinkedHashMap<String, JsonValue>()
            if (peek() == '}') { i++; return JsonValue.Obj(out) }
            while (true) {
                skip(); val k = str(); skip(); expect(':')
                if (out.put(k, value()) != null) fail("重复键 '$k'")
                skip(); when (peek()) {
                    ',' -> i++; '}' -> { i++; return JsonValue.Obj(out) }
                    else -> fail("对象中期待 , 或 }")
                }
            }
        }
        private fun arr(): JsonValue.Arr {
            i++; skip(); val out = ArrayList<JsonValue>()
            if (peek() == ']') { i++; return JsonValue.Arr(out) }
            while (true) {
                out += value(); skip(); when (peek()) {
                    ',' -> i++; ']' -> { i++; return JsonValue.Arr(out) }
                    else -> fail("数组中期待 , 或 ]")
                }
            }
        }
        private fun str(): String {
            expect('"'); val b = StringBuilder()
            while (true) {
                if (i >= text.length) fail("字符串未闭合")
                when (val c = text[i++]) {
                    '"' -> return b.toString()
                    '\\' -> {
                        if (i >= text.length) fail("转义符后无内容")
                        when (val e = text[i++]) {
                            '"', '\\', '/' -> b.append(e)
                            'b' -> b.append('\b'); 'f' -> b.append('\u000C')
                            'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                            'u' -> {
                                if (i + 4 > text.length) fail("\\u 转义不足 4 位")
                                val hex = text.substring(i, i + 4)
                                val code = hex.toIntOrNull(16) ?: fail("非法 \\u 转义 $hex")
                                b.append(code.toChar()); i += 4
                            }
                            else -> fail("不支持的转义 \\$e")
                        }
                    }
                    else -> b.append(c)
                }
            }
        }
        private fun num(): JsonValue.Num {
            val s = i
            if (peek() == '-') i++
            while (i < text.length && (text[i].isDigit() || text[i] in ".eE+-")) i++
            val lit = text.substring(s, i)
            return JsonValue.Num(lit.toDoubleOrNull() ?: fail("非法数字 $lit"))
        }
        private fun literal(lit: String, v: JsonValue): JsonValue {
            if (!text.startsWith(lit, i)) fail("期待 $lit"); i += lit.length; return v
        }
        private fun expect(c: Char) { if (peek() != c) fail("期待 '$c'"); i++ }
        private fun peek(): Char { if (i >= text.length) fail("已到结尾"); return text[i] }
        private fun skip() { while (i < text.length && text[i].isWhitespace()) i++ }
        private fun fail(m: String): Nothing = throw JsonParseException("$m（偏移 $i）")
    }
}

/** 严格视图：字段名、类型缺失直接抛异常，错误带路径。 */
class JsonObj(private val map: Map<String, JsonValue>, private val path: String = "$") {
    companion object {
        fun of(v: JsonValue, path: String = "$"): JsonObj = when (v) {
            is JsonValue.Obj -> JsonObj(v.fields, path)
            else -> throw JsonParseException("$path 期待对象")
        }
    }
    fun has(k: String): Boolean = map[k] != null && map[k] != JsonValue.Null
    fun raw(k: String): JsonValue? = map[k]
    fun obj(k: String): JsonObj = of(map[k] ?: throw JsonParseException("$path.$k 缺失"), "$path.$k")
    fun objOrNull(k: String): JsonObj? = when (val v = map[k]) {
        null, JsonValue.Null -> null
        is JsonValue.Obj -> JsonObj(v.fields, "$path.$k")
        else -> throw JsonParseException("$path.$k 期待对象或 null")
    }
    fun arr(k: String): List<JsonValue> = when (val v = map[k]) {
        is JsonValue.Arr -> v.items
        else -> throw JsonParseException("$path.$k 期待数组")
    }
    fun str(k: String): String = when (val v = map[k]) {
        is JsonValue.Str -> v.value
        else -> throw JsonParseException("$path.$k 期待字符串")
    }
    fun strOrNull(k: String): String? = when (val v = map[k]) {
        null, JsonValue.Null -> null
        is JsonValue.Str -> v.value
        else -> throw JsonParseException("$path.$k 期待字符串或 null")
    }
    fun int(k: String): Int = when (val v = map[k]) {
        is JsonValue.Num -> v.value.toInt()
        else -> throw JsonParseException("$path.$k 期待整数")
    }
    fun intOrNull(k: String): Int? = when (val v = map[k]) {
        null, JsonValue.Null -> null
        is JsonValue.Num -> v.value.toInt()
        else -> throw JsonParseException("$path.$k 期待整数或 null")
    }
    fun bool(k: String, default: Boolean = false): Boolean = when (val v = map[k]) {
        null, JsonValue.Null -> default
        is JsonValue.Bool -> v.value
        else -> throw JsonParseException("$path.$k 期待布尔值")
    }
    fun keys(): Set<String> = map.keys
}
