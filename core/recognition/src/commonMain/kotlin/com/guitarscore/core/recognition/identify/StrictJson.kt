package com.guitarscore.core.recognition.identify

/**
 * v2.1 识别层的最小严格 JSON 模型（V21-201）。
 * 只接受 RFC 8259 的 JSON；拒绝重复键、非有限数字、未闭合字符串、注释与尾随内容。
 * 纯 KMP，无平台依赖；不依赖序列化库，避免模型输出被宽松解析成“看起来能用”的结果。
 */
internal sealed interface RJson {
    data class Obj(val fields: Map<String, RJson>) : RJson
    data class Arr(val items: List<RJson>) : RJson
    data class Str(val value: String) : RJson
    /**
     * [raw] 保留解析时的原始数字词法，供需要区分 `1` 与 `1.0` 的调用方使用。
     * 程序内构造的节点可省略它；JSON 语法层仍只按 [value] 判有限数。
     */
    data class Num(val value: Double, val raw: String? = null) : RJson
    data class Bool(val value: Boolean) : RJson
    data object Null : RJson
}

internal class JsonSyntaxException(message: String, val offset: Int) :
    Exception("$message（偏移 $offset）")

internal object StrictJson {
    const val DEFAULT_MAX_CHARS = 4_000_000

    fun parse(
        text: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
        maxDepth: Int = 64,
    ): RJson {
        if (text.length > maxChars) {
            throw JsonSyntaxException("JSON 超过 $maxChars 字符上限（实际 ${text.length}）", 0)
        }
        return Parser(text, maxDepth).parseDocument()
    }

    fun stringify(value: RJson): String = buildString { write(value) }

    private fun StringBuilder.write(v: RJson) {
        when (v) {
            is RJson.Obj -> {
                append('{')
                var first = true
                for ((k, x) in v.fields) {
                    if (!first) append(',')
                    first = false
                    appendQuoted(k)
                    append(':')
                    write(x)
                }
                append('}')
            }
            is RJson.Arr -> {
                append('[')
                v.items.forEachIndexed { i, x ->
                    if (i > 0) append(',')
                    write(x)
                }
                append(']')
            }
            is RJson.Str -> appendQuoted(v.value)
            is RJson.Num -> {
                val d = v.value
                require(d.isFinite()) { "不能序列化非有限数字" }
                if (d == d.toLong().toDouble()) append(d.toLong()) else append(d)
            }
            is RJson.Bool -> append(if (v.value) "true" else "false")
            RJson.Null -> append("null")
        }
    }

    private fun StringBuilder.appendQuoted(s: String) {
        append('"')
        for (ch in s) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else append(ch)
                }
            }
        }
        append('"')
    }

    private class Parser(private val text: String, private val maxDepth: Int) {
        private var i = 0
        private var depth = 0

        fun parseDocument(): RJson {
            skipWhitespace()
            val v = readValue()
            skipWhitespace()
            if (i != text.length) fail("文档结尾有多余内容")
            return v
        }

        private fun readValue(): RJson {
            skipWhitespace()
            if (i >= text.length) fail("已到结尾")
            return when (text[i]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> RJson.Str(readString())
                't' -> literal("true", RJson.Bool(true))
                'f' -> literal("false", RJson.Bool(false))
                'n' -> literal("null", RJson.Null)
                '-', in '0'..'9' -> readNumber()
                else -> fail("非法字符 '${text[i]}'")
            }
        }

        private fun readObject(): RJson.Obj {
            enter()
            i++
            skipWhitespace()
            val out = LinkedHashMap<String, RJson>()
            if (peekOrNull() == '}') {
                i++
                depth--
                return RJson.Obj(out)
            }
            while (true) {
                skipWhitespace()
                if (i >= text.length || text[i] != '"') fail("对象键必须是字符串")
                val key = readString()
                skipWhitespace()
                expect(':')
                val value = readValue()
                if (out.containsKey(key)) fail("重复键 '$key'")
                out[key] = value
                skipWhitespace()
                when (peekOrNull()) {
                    ',' -> {
                        i++
                        skipWhitespace()
                        if (peekOrNull() == '}') fail("对象末尾多出逗号")
                    }
                    '}' -> {
                        i++
                        depth--
                        return RJson.Obj(out)
                    }
                    else -> fail("对象中期待 ',' 或 '}'")
                }
            }
        }

        private fun readArray(): RJson.Arr {
            enter()
            i++
            skipWhitespace()
            val out = ArrayList<RJson>()
            if (peekOrNull() == ']') {
                i++
                depth--
                return RJson.Arr(out)
            }
            while (true) {
                out += readValue()
                skipWhitespace()
                when (peekOrNull()) {
                    ',' -> {
                        i++
                        skipWhitespace()
                        if (peekOrNull() == ']') fail("数组末尾多出逗号")
                    }
                    ']' -> {
                        i++
                        depth--
                        return RJson.Arr(out)
                    }
                    else -> fail("数组中期待 ',' 或 ']'")
                }
            }
        }

        private fun enter() {
            depth++
            if (depth > maxDepth) fail("JSON 嵌套超过 $maxDepth 层")
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (i >= text.length) fail("字符串未闭合")
                when (val c = text[i++]) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= text.length) fail("转义符后无内容")
                        when (val e = text[i++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > text.length) fail("\\u 转义不足 4 位")
                                var code = 0
                                repeat(4) {
                                    val digit = text[i++].digitToIntOrNull(16) ?: fail("非法 \\u 转义")
                                    code = (code shl 4) or digit
                                }
                                out.append(code.toChar())
                            }
                            else -> fail("非法转义 \\$e")
                        }
                    }
                    else -> {
                        if (c.code < 0x20) fail("字符串含未转义控制字符")
                        out.append(c)
                    }
                }
            }
        }

        private fun readNumber(): RJson.Num {
            val start = i
            if (peekOrNull() == '-') i++
            if (i >= text.length) fail("数字不完整")
            when (val c = text[i]) {
                '0' -> {
                    i++
                    if (peekOrNull()?.isDigit() == true) fail("数字不能有前导零")
                }
                in '1'..'9' -> {
                    i++
                    while (peekOrNull()?.isDigit() == true) i++
                }
                else -> fail("非法数字开头 '$c'")
            }
            if (peekOrNull() == '.') {
                i++
                if (peekOrNull()?.isDigit() != true) fail("小数点后缺少数字")
                while (peekOrNull()?.isDigit() == true) i++
            }
            if (peekOrNull() == 'e' || peekOrNull() == 'E') {
                i++
                if (peekOrNull() == '+' || peekOrNull() == '-') i++
                if (peekOrNull()?.isDigit() != true) fail("指数部分缺少数字")
                while (peekOrNull()?.isDigit() == true) i++
            }
            val raw = text.substring(start, i)
            val d = raw.toDoubleOrNull() ?: fail("非法数字 '$raw'")
            if (!d.isFinite()) fail("数字超出有限范围 '$raw'")
            return RJson.Num(d, raw)
        }

        private fun literal(lit: String, value: RJson): RJson {
            if (!text.startsWith(lit, i)) fail("期待 $lit")
            i += lit.length
            return value
        }

        private fun expect(c: Char) {
            if (peekOrNull() != c) fail("期待 '$c'")
            i++
        }

        private fun peekOrNull(): Char? = if (i < text.length) text[i] else null

        private fun skipWhitespace() {
            while (i < text.length && text[i] in " \t\r\n") i++
        }

        private fun fail(message: String): Nothing = throw JsonSyntaxException(message, i)
    }
}
