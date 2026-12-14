package com.guitarscore.tools.scorelint

/**
 * 最小 JSON 解析器（只用标准库）。
 *
 * 只为读 `core-test/golden/scores/` 下的 `*.annotation.json` 里评分的几个字段；
 * 不追求 RFC 8259 全覆盖，但要求：
 * - 拒绝语法错误（带字符偏移，报错能定位到文件位置）；
 * - 保留对象键的顺序（不依赖，但对齐标注文件便于排查）；
 * - 数字统一按 Double 存，整数值按需取 Int；
 * - 字符串支持 `\" \\ \/ \b \f \n \r \t \uXXXX`。
 *
 * 这里**不是**在重写解析器：MusicXML 一律走 `core/musicxml`；JSON 只是黄金集的
 * 外围标注（契约没有提供读取标注 JSON 的 API），属于工具侧的薄读取层。
 */
internal sealed interface Json {
    data class Obj(val fields: Map<String, Json>) : Json
    data class Arr(val items: List<Json>) : Json
    data class Str(val value: String) : Json
    data class Num(val value: Double) : Json
    data class Bool(val value: Boolean) : Json
    data object Null : Json
}

internal class JsonParseException(message: String) : Exception(message)

internal object JsonParser {

    fun parse(text: String): Json = Reader(text).parseDocument()

    private class Reader(private val text: String) {
        private var index = 0

        fun parseDocument(): Json {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (index != text.length) fail("文档结尾还有多余内容")
            return value
        }

        private fun parseValue(): Json {
            skipWhitespace()
            if (index >= text.length) fail("期待一个值，但已到文件结尾")
            return when (val ch = text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> Json.Str(parseString())
                't' -> parseLiteral("true", Json.Bool(true))
                'f' -> parseLiteral("false", Json.Bool(false))
                'n' -> parseLiteral("null", Json.Null)
                '-', in '0'..'9' -> parseNumber()
                else -> fail("非法字符 '$ch'")
            }
        }

        private fun parseObject(): Json.Obj {
            expect('{')
            skipWhitespace()
            val fields = LinkedHashMap<String, Json>()
            if (peek() == '}') {
                index++
                return Json.Obj(fields)
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                if (fields.put(key, value) != null) fail("对象里重复的键 \"$key\"")
                skipWhitespace()
                when (peek()) {
                    ',' -> index++
                    '}' -> {
                        index++
                        return Json.Obj(fields)
                    }
                    else -> fail("对象里期待 ',' 或 '}'")
                }
            }
        }

        private fun parseArray(): Json.Arr {
            expect('[')
            skipWhitespace()
            val items = ArrayList<Json>()
            if (peek() == ']') {
                index++
                return Json.Arr(items)
            }
            while (true) {
                items += parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> index++
                    ']' -> {
                        index++
                        return Json.Arr(items)
                    }
                    else -> fail("数组里期待 ',' 或 ']'")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val builder = StringBuilder()
            while (true) {
                if (index >= text.length) fail("字符串没有闭合")
                when (val ch = text[index++]) {
                    '"' -> return builder.toString()
                    '\\' -> {
                        if (index >= text.length) fail("转义符后没有内容")
                        when (val escaped = text[index++]) {
                            '"', '\\', '/' -> builder.append(escaped)
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) fail("\\u 转义不足 4 位")
                                val hex = text.substring(index, index + 4)
                                val code = hex.toIntOrNull(16) ?: fail("非法 \\u 转义：$hex")
                                builder.append(code.toChar())
                                index += 4
                            }
                            else -> fail("不支持的转义 \\$escaped")
                        }
                    }
                    else -> builder.append(ch)
                }
            }
        }

        private fun parseNumber(): Json.Num {
            val start = index
            if (peek() == '-') index++
            while (index < text.length && (text[index].isDigit() || text[index] in ".eE+-")) index++
            val literal = text.substring(start, index)
            val value = literal.toDoubleOrNull() ?: fail("非法数字：$literal")
            return Json.Num(value)
        }

        private fun parseLiteral(literal: String, value: Json): Json {
            if (!text.startsWith(literal, index)) fail("期待 $literal")
            index += literal.length
            return value
        }

        private fun expect(ch: Char) {
            if (peek() != ch) fail("期待 '$ch'")
            index++
        }

        private fun peek(): Char {
            if (index >= text.length) fail("期待 '$' 但已到文件结尾")
            return text[index]
        }

        private fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        private fun fail(message: String): Nothing {
            val line = text.take(index).count { it == '\n' } + 1
            val column = index - text.lastIndexOf('\n', (index - 1).coerceAtLeast(0))
            throw JsonParseException("$message（第 $line 行第 $column 列，偏移 $index）")
        }
    }
}

/**
 * 带路径的 JSON 视图：读错字段时能直接指出是哪个文件的哪个键。
 *
 * 这不是「宽容读取」：缺字段、类型不符都抛 [JsonParseException]，
 * 因为黄金集标注缺字段本身就是数据错误，不该被静默当成 0。
 */
internal class JsonView(private val value: Json, val path: String) {

    fun obj(key: String): JsonView {
        val field = field(key)
        if (field !is Json.Obj) throw JsonParseException("$path.$key 期待对象")
        return JsonView(field, "$path.$key")
    }

    fun objOrNull(key: String): JsonView? {
        val field = (value as? Json.Obj)?.fields?.get(key) ?: return null
        if (field is Json.Null) return null
        if (field !is Json.Obj) throw JsonParseException("$path.$key 期待对象或 null")
        return JsonView(field, "$path.$key")
    }

    fun array(key: String): List<JsonView> {
        val field = field(key)
        if (field !is Json.Arr) throw JsonParseException("$path.$key 期待数组")
        return field.items.mapIndexed { index, item -> JsonView(item, "$path.$key[$index]") }
    }

    fun string(key: String): String {
        val field = field(key)
        if (field !is Json.Str) throw JsonParseException("$path.$key 期待字符串")
        return field.value
    }

    fun stringOrNull(key: String): String? {
        val field = (value as? Json.Obj)?.fields?.get(key) ?: return null
        return when (field) {
            is Json.Str -> field.value
            Json.Null -> null
            else -> throw JsonParseException("$path.$key 期待字符串或 null")
        }
    }

    fun int(key: String): Int {
        val field = field(key)
        if (field !is Json.Num) throw JsonParseException("$path.$key 期待数字")
        return field.value.toInt()
    }

    fun intOrNull(key: String): Int? {
        val field = (value as? Json.Obj)?.fields?.get(key) ?: return null
        return when (field) {
            is Json.Num -> field.value.toInt()
            Json.Null -> null
            else -> throw JsonParseException("$path.$key 期待数字或 null")
        }
    }

    fun double(key: String): Double {
        val field = field(key)
        if (field !is Json.Num) throw JsonParseException("$path.$key 期待数字")
        return field.value
    }

    fun doubleOrNull(key: String): Double? {
        val field = (value as? Json.Obj)?.fields?.get(key) ?: return null
        return when (field) {
            is Json.Num -> field.value
            Json.Null -> null
            else -> throw JsonParseException("$path.$key 期待数字或 null")
        }
    }

    private fun field(key: String): Json {
        val obj = value as? Json.Obj ?: throw JsonParseException("$path 期待对象，才能读键 $key")
        return obj.fields[key] ?: throw JsonParseException("$path 缺少字段 $key")
    }
}
