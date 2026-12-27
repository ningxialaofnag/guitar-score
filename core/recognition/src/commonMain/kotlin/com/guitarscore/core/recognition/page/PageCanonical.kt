package com.guitarscore.core.recognition.page

/**
 * Q-02-G3 页结果/页证据的新规范 JSON 规则（只用于新增页层；旧单行 encoder 原样保留）。
 *
 * - 对象字段由各 encoder 固定顺序；多态 `before/after/expected/actual` 对象的键按 Unicode
 *   码点（Kotlin String 自然顺序）升序输出，避免相等 DTO 因 Map 插入顺序不同产生不同字节。
 * - 数组保持输入顺序。
 * - 整数直接十进制；有限浮点若为 [Long] 可精确往返的整数值则写整数，否则写 Kotlin
 *   `Double.toString()` 的最短往返十进制（`-0.0` 规范为 `0`）。非有限数/非字符串 Map 键拒绝。
 * - 字符串只做必要转义，保留合法 Unicode 标量与合法代理对；拒绝孤立代理项，避免 UTF-8 有损替换。
 * - 紧凑输出：无空白、BOM、尾随换行。
 */
internal object PageCanonical {
    private val HEX64 = Regex("^[0-9a-f]{64}$")
    val SYSTEM_ID = Regex("^p[0-9]{3}-s[0-9]{2}$")
    val PAGE_ID = Regex("^p[0-9]{3}$")

    fun isHex64(value: String): Boolean = HEX64.matches(value)

    fun number(d: Double): String {
        if (!d.isFinite()) throw PageContractException("JSON 不能写非有限数字")
        if (d == 0.0) return "0"
        if (d >= -9_007_199_254_740_992.0 && d <= 9_007_199_254_740_992.0 && d == d.toLong().toDouble()) {
            return d.toLong().toString()
        }
        return d.toString()
    }

    fun appendString(out: StringBuilder, s: String) {
        validateUnicode(s)
        out.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> if (ch.code < 0x20) {
                    out.append("\\u")
                    val hex = ch.code.toString(16)
                    repeat(4 - hex.length) { out.append('0') }
                    out.append(hex)
                } else out.append(ch)
            }
        }
        out.append('"')
    }

    fun appendNullableString(out: StringBuilder, s: String?) {
        if (s == null) out.append("null") else appendString(out, s)
    }

    fun appendNumber(out: StringBuilder, d: Double) { out.append(number(d)) }

    fun appendNullableNumber(out: StringBuilder, d: Double?) {
        if (d == null) out.append("null") else appendNumber(out, d)
    }

    fun appendField(out: StringBuilder, name: String, value: String) {
        appendString(out, name); out.append(':'); appendString(out, value)
    }

    fun appendNullableStringField(out: StringBuilder, name: String, value: String?) {
        appendString(out, name); out.append(':'); appendNullableString(out, value)
    }

    fun appendField(out: StringBuilder, name: String, value: Int) {
        appendString(out, name); out.append(':'); out.append(value)
    }

    fun appendField(out: StringBuilder, name: String, value: Long) {
        appendString(out, name); out.append(':'); out.append(value)
    }

    fun appendField(out: StringBuilder, name: String, value: Boolean) {
        appendString(out, name); out.append(':'); out.append(if (value) "true" else "false")
    }

    fun appendNullableIntField(out: StringBuilder, name: String, value: Int?) {
        appendString(out, name); out.append(':')
        if (value == null) out.append("null") else out.append(value)
    }

    fun appendNullableLongField(out: StringBuilder, name: String, value: Long?) {
        appendString(out, name); out.append(':')
        if (value == null) out.append("null") else out.append(value)
    }

    fun appendNullableNumberField(out: StringBuilder, name: String, value: Double?) {
        appendString(out, name); out.append(':'); appendNullableNumber(out, value)
    }

    /**
     * 把任意校核字段归一成可无损重读的稳定表示：
     * null/Boolean/String 不变；整数类型→Long；Float/Double→有限 Double；
     * Map 键必须为 String 且按键排序；Iterable→List；其它类型拒绝。
     */
    fun normalizeAny(value: Any?): Any? = when (value) {
        null -> null
        is String -> { validateUnicode(value); value }
        is Boolean -> value
        is Byte -> value.toLong()
        is Short -> value.toLong()
        is Int -> value.toLong()
        is Long -> value
        is Float -> {
            val d = value.toDouble()
            if (!d.isFinite()) throw PageContractException("非有限数字")
            canonicalNumberValue(d)
        }
        is Double -> {
            if (!value.isFinite()) throw PageContractException("非有限数字")
            canonicalNumberValue(value)
        }
        is Map<*, *> -> {
            val keys = value.keys.map { it as? String ?: throw PageContractException("JSON 对象键必须是字符串") }
            val sorted = LinkedHashMap<String, Any?>()
            for (key in keys.sorted()) {
                validateUnicode(key)
                sorted[key] = normalizeAny(value[key])
            }
            sorted
        }
        is Iterable<*> -> value.map { normalizeAny(it) }
        else -> throw PageContractException("不支持的 JSON 值类型：${value::class.simpleName}")
    }

    /** 任意 JSON 数值的规范表示类型：精确整数→Long，否则 Double；-0.0 归一为 Long 0。 */
    private fun canonicalNumberValue(d: Double): Any {
        if (d == 0.0) return 0L
        if (d >= -9_007_199_254_740_992.0 && d <= 9_007_199_254_740_992.0 && d == d.toLong().toDouble()) return d.toLong()
        return d
    }

    fun appendAny(out: StringBuilder, value: Any?) {
        when (value) {
            null -> out.append("null")
            is String -> appendString(out, value)
            is Boolean -> out.append(if (value) "true" else "false")
            is Long -> out.append(value)
            is Int -> out.append(value)
            is Short -> out.append(value)
            is Byte -> out.append(value)
            is Float -> appendNumber(out, value.toDouble())
            is Double -> appendNumber(out, value)
            is Map<*, *> -> {
                val entries = value.entries.map { entry ->
                    val k = entry.key as? String ?: throw PageContractException("JSON 对象键必须是字符串")
                    validateUnicode(k)
                    k to entry.value
                }.sortedBy { it.first }
                out.append('{')
                entries.forEachIndexed { i, (k, item) ->
                    if (i > 0) out.append(',')
                    appendString(out, k); out.append(':'); appendAny(out, item)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                var first = true
                for (item in value) {
                    if (!first) out.append(',')
                    first = false
                    appendAny(out, item)
                }
                out.append(']')
            }
            else -> throw PageContractException("不支持的 JSON 值类型：${value::class.simpleName}")
        }
    }

    fun validateUnicode(s: String) {
        var i = 0
        while (i < s.length) {
            val c = s[i].code
            if (c in 0xD800..0xDBFF) {
                if (i + 1 >= s.length) throw PageContractException("字符串含孤立高代理项")
                val low = s[i + 1].code
                if (low !in 0xDC00..0xDFFF) throw PageContractException("字符串含孤立高代理项")
                i += 2
            } else if (c in 0xDC00..0xDFFF) {
                throw PageContractException("字符串含孤立低代理项")
            } else i++
        }
    }
}
