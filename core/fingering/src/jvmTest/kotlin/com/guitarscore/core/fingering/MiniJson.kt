package com.guitarscore.core.fingering

/**
 * 测试专用的极简 JSON 解析器（只用 Kotlin 标准库，不引第三方依赖）。
 *
 * 为什么要有它：黄金集的标注是 JSON，`core/fingering` 的生产代码不许带 JSON 库，测试
 * 又要读**仓库里的真实标注**（不能抄一份到测试里，那会两边悄悄漂移）。所以这里放一个
 * 只支持 RFC 8259 子集（对象/数组/字符串/数字/true/false/null）的小解析器，够读
 * `*.annotation.json` 就行。
 *
 * 解析结果：`Map<String, Any?>`、`List<Any?>`、`String`、`Double`、`Boolean`、`null`。
 * 数值一律 `Double`（黄金集的整数也都是小整数，Double 精确表示）。
 */
internal object MiniJson {

    fun parse(text: String): Any? {
        val parser = Parser(text)
        parser.skipWhitespace()
        val value = parser.readValue()
        parser.skipWhitespace()
        require(parser.isAtEnd()) { "JSON 末尾还有多余内容（位置 ${parser.position}）" }
        return value
    }

    private class Parser(private val text: String) {

        var position: Int = 0
            private set

        fun isAtEnd(): Boolean = position >= text.length

        fun skipWhitespace() {
            while (position < text.length && text[position].isWhitespace()) position++
        }

        fun readValue(): Any? {
            skipWhitespace()
            require(!isAtEnd()) { "JSON 意外结束" }
            return when (val c = text[position]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> {
                    require(c == '-' || c.isDigit()) { "无法识别的 JSON 值起始字符 '$c'" }
                    readNumber()
                }
            }
        }

        private fun readObject(): Map<String, Any?> {
            require(text[position] == '{')
            position++
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                position++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                require(peek() == ':') { "对象键后缺冒号（位置 $position）" }
                position++
                result[key] = readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return result
                    }

                    else -> error("对象里缺逗号或右花括号（位置 $position）")
                }
            }
        }

        private fun readArray(): List<Any?> {
            require(text[position] == '[')
            position++
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                position++
                return result
            }
            while (true) {
                result += readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return result
                    }

                    else -> error("数组里缺逗号或右方括号（位置 $position）")
                }
            }
        }

        private fun readString(): String {
            require(peek() == '"') { "期望字符串起始引号（位置 $position）" }
            position++
            val builder = StringBuilder()
            while (true) {
                require(!isAtEnd()) { "字符串没有闭合" }
                when (val c = text[position]) {
                    '"' -> {
                        position++
                        return builder.toString()
                    }

                    '\\' -> {
                        position++
                        require(!isAtEnd()) { "转义符没有内容" }
                        when (val escaped = text[position]) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                require(position + 4 < text.length) { "\\u 转义不足 4 位" }
                                val hex = text.substring(position + 1, position + 5)
                                builder.append(hex.toInt(16).toChar())
                                position += 4
                            }

                            else -> error("不支持的转义 \\$escaped")
                        }
                        position++
                    }

                    else -> {
                        builder.append(c)
                        position++
                    }
                }
            }
        }

        private fun readNumber(): Double {
            val start = position
            if (peek() == '-') position++
            while (!isAtEnd() && text[position].isDigit()) position++
            if (!isAtEnd() && text[position] == '.') {
                position++
                while (!isAtEnd() && text[position].isDigit()) position++
            }
            if (!isAtEnd() && (text[position] == 'e' || text[position] == 'E')) {
                position++
                if (!isAtEnd() && (text[position] == '+' || text[position] == '-')) position++
                while (!isAtEnd() && text[position].isDigit()) position++
            }
            val raw = text.substring(start, position)
            return requireNotNull(raw.toDoubleOrNull()) { "非法数字：$raw" }
        }

        private fun <T> readLiteral(literal: String, value: T): T {
            require(text.startsWith(literal, position)) {
                "期望字面量 $literal（位置 $position）"
            }
            position += literal.length
            return value
        }

        private fun peek(): Char {
            require(!isAtEnd()) { "JSON 意外结束" }
            return text[position]
        }
    }
}

/** 把 `Map<String, Any?>` 中的字段按期望类型取出（测试助手，失败信息带路径）。 */
internal fun Any?.asObject(where: String): Map<String, Any?> =
    this as? Map<String, Any?> ?: error("$where 应该是对象，实际 ${this?.let { it::class.simpleName }}")

internal fun Any?.asList(where: String): List<Any?> =
    this as? List<Any?> ?: error("$where 应该是数组，实际 ${this?.let { it::class.simpleName }}")

internal fun Map<String, Any?>.string(key: String, where: String): String =
    this[key] as? String ?: error("$where.$key 应该是字符串")

internal fun Map<String, Any?>.int(key: String, where: String): Int =
    (this[key] as? Double)?.toInt() ?: error("$where.$key 应该是数字")

internal fun Map<String, Any?>.double(key: String, where: String): Double =
    this[key] as? Double ?: error("$where.$key 应该是数字")

internal fun Map<String, Any?>.obj(key: String, where: String): Map<String, Any?> =
    this[key].asObject("$where.$key")

internal fun Map<String, Any?>.list(key: String, where: String): List<Any?> =
    this[key].asList("$where.$key")
