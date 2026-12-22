package com.guitarscore.tools.recognitioncli.localdetector

/**
 * 本机检测器宿主协议专用的严格 JSON 小模型。
 *
 * 只用于宿主↔检测进程的握手/错误信封；乐谱输出本身仍由 core 的
 * LineResultParser 严格解析，本文件不承担乐谱 schema 的修补。
 * 拒绝重复键、非有限数字、尾随内容；不依赖额外序列化库。
 */
internal sealed interface HJson {
    data class Obj(val fields: Map<String, HJson>) : HJson
    data class Arr(val items: List<HJson>) : HJson
    data class Str(val value: String) : HJson
    data class Num(val value: Double) : HJson
    data class Bool(val value: Boolean) : HJson
    data object Null : HJson
}

internal class HJsonException(message: String) : Exception(message)

internal object HostJson {
    fun parse(text: String, maxChars: Int = 1_000_000, maxDepth: Int = 32): HJson {
        if (text.length > maxChars) throw HJsonException("JSON 超过 $maxChars 字符上限")
        return Parser(text, maxDepth).parseDocument()
    }

    fun obj(vararg fields: Pair<String, HJson>): HJson.Obj = HJson.Obj(linkedMapOf(*fields))
    fun arr(vararg values: HJson): HJson.Arr = HJson.Arr(values.toList())
    fun str(value: String): HJson.Str = HJson.Str(value)
    fun num(value: Double): HJson.Num {
        require(value.isFinite()) { "不能编码非有限数字" }
        return HJson.Num(value)
    }
    fun num(value: Long): HJson.Num = HJson.Num(value.toDouble())
    fun bool(value: Boolean): HJson.Bool = HJson.Bool(value)

    fun stringify(value: HJson): String = buildString { write(value) }

    fun asObj(value: HJson, path: String): HJson.Obj =
        value as? HJson.Obj ?: throw HJsonException("$path 应为对象")

    fun asStr(value: HJson, path: String): String =
        (value as? HJson.Str)?.value ?: throw HJsonException("$path 应为字符串")

    private fun StringBuilder.write(v: HJson) {
        when (v) {
            is HJson.Obj -> {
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
            is HJson.Arr -> {
                append('[')
                v.items.forEachIndexed { i, x ->
                    if (i > 0) append(',')
                    write(x)
                }
                append(']')
            }
            is HJson.Str -> appendQuoted(v.value)
            is HJson.Num -> {
                val d = v.value
                require(d.isFinite()) { "不能序列化非有限数字" }
                if (d == d.toLong().toDouble()) append(d.toLong()) else append(d)
            }
            is HJson.Bool -> append(if (v.value) "true" else "false")
            HJson.Null -> append("null")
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

        fun parseDocument(): HJson {
            skipWs()
            val v = readValue()
            skipWs()
            if (i != text.length) fail("文档结尾有多余内容")
            return v
        }

        private fun readValue(): HJson {
            skipWs()
            if (i >= text.length) fail("已到结尾")
            return when (text[i]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> HJson.Str(readString())
                't' -> literal("true", HJson.Bool(true))
                'f' -> literal("false", HJson.Bool(false))
                'n' -> literal("null", HJson.Null)
                '-', in '0'..'9' -> readNumber()
                else -> fail("非法字符 '${text[i]}'")
            }
        }

        private fun readObject(): HJson.Obj {
            enter(); i++; skipWs()
            val fields = LinkedHashMap<String, HJson>()
            if (peek() == '}') { i++; depth--; return HJson.Obj(fields) }
            while (true) {
                skipWs()
                if (peek() != '"') fail("对象键必须是字符串")
                val k = readString()
                skipWs()
                expect(':')
                val v = readValue()
                if (fields.put(k, v) != null) fail("重复键 '$k'")
                skipWs()
                when (peek()) {
                    ',' -> { i++; continue }
                    '}' -> { i++; depth--; return HJson.Obj(fields) }
                    else -> fail("对象内期待 ',' 或 '}'")
                }
            }
        }

        private fun readArray(): HJson.Arr {
            enter(); i++; skipWs()
            val values = ArrayList<HJson>()
            if (peek() == ']') { i++; depth--; return HJson.Arr(values) }
            while (true) {
                values += readValue()
                skipWs()
                when (peek()) {
                    ',' -> { i++; continue }
                    ']' -> { i++; depth--; return HJson.Arr(values) }
                    else -> fail("数组内期待 ',' 或 ']'")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (i >= text.length) fail("未闭合字符串")
                val ch = text[i++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= text.length) fail("未闭合转义")
                        when (val e = text[i++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > text.length) fail("\\u 转义不完整")
                                var code = 0
                                repeat(4) {
                                    val d = text[i++].digitToIntOrNull(16) ?: fail("\\u 转义含非十六进制字符")
                                    code = code * 16 + d
                                }
                                out.append(code.toChar())
                            }
                            else -> fail("未知转义 \\$e")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) fail("字符串含未转义控制字符")
                        out.append(ch)
                    }
                }
            }
        }

        private fun readNumber(): HJson.Num {
            val start = i
            if (peek() == '-') i++
            if (peek() == '0') i++
            else {
                if (peek() !in '1'..'9') fail("非法数字")
                while (peek() in '0'..'9') i++
            }
            if (peek() == '.') {
                i++
                if (peek() !in '0'..'9') fail("小数点后需数字")
                while (peek() in '0'..'9') i++
            }
            if (peek() == 'e' || peek() == 'E') {
                i++
                if (peek() == '+' || peek() == '-') i++
                if (peek() !in '0'..'9') fail("指数需数字")
                while (peek() in '0'..'9') i++
            }
            val raw = text.substring(start, i)
            val d = raw.toDoubleOrNull() ?: fail("数字不可解析")
            if (!d.isFinite()) fail("数字非有限")
            return HJson.Num(d)
        }

        private fun literal(word: String, value: HJson): HJson {
            if (!text.startsWith(word, i)) fail("非法字面量")
            i += word.length
            return value
        }

        private fun expect(ch: Char) {
            if (peek() != ch) fail("期待 '$ch'")
            i++
        }

        private fun peek(): Char = if (i < text.length) text[i] else '\u0000'

        private fun skipWs() {
            while (i < text.length && text[i] in " \t\r\n") i++
        }

        private fun enter() {
            depth++
            if (depth > maxDepth) fail("嵌套超过 $maxDepth 层")
        }

        private fun fail(message: String): Nothing = throw HJsonException("$message（偏移 $i）")
    }
}
