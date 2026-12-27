package com.guitarscore.core.righthand

/**
 * 极小的 JSON 读取器（只用于读黄金集标注，**不进生产代码**）。
 *
 * 为什么自己写：`core/righthand` 的依赖被根构建的 `coreModuleDependencies` 锁成
 * `contracts + model`，不引第三方库；黄金集标注又是 JSON。所以这里用递归下降写一个
 * 只支持标准 JSON 子集（对象/数组/字符串/数字/布尔/null）的读取器，够读标注就行。
 *
 * 不支持的东西（读黄金集用不到）：尾随逗号、注释、非标准转义。
 * 用不到就不实现——**测试基础设施不该长成第二个项目**。
 */
internal object MiniJson {

    fun parse(text: String): Any? {
        val reader = Reader(text)
        reader.skipWhitespace()
        val value = reader.readValue()
        reader.skipWhitespace()
        require(reader.atEnd()) { "JSON 末尾有多余内容（偏移 ${reader.offset}）" }
        return value
    }

    private class Reader(private val text: String) {

        var offset: Int = 0
            private set

        fun atEnd(): Boolean = offset >= text.length

        fun skipWhitespace() {
            while (offset < text.length && text[offset].isWhitespace()) offset++
        }

        fun readValue(): Any? {
            skipWhitespace()
            require(!atEnd()) { "JSON 意外结束" }
            return when (val char = text[offset]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> {
                    require(char == '-' || char.isDigit()) { "非法 JSON 字符 '$char'（偏移 $offset）" }
                    readNumber()
                }
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                offset++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                map[key] = readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> offset++
                    '}' -> {
                        offset++
                        return map
                    }
                    else -> throw IllegalArgumentException("对象里期望 ',' 或 '}'（偏移 $offset）")
                }
            }
        }

        private fun readArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                offset++
                return list
            }
            while (true) {
                list += readValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> offset++
                    ']' -> {
                        offset++
                        return list
                    }
                    else -> throw IllegalArgumentException("数组里期望 ',' 或 ']'（偏移 $offset）")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val builder = StringBuilder()
            while (true) {
                require(!atEnd()) { "字符串未闭合" }
                when (val char = text[offset++]) {
                    '"' -> return builder.toString()
                    '\\' -> {
                        require(!atEnd()) { "转义序列未完成" }
                        when (val escape = text[offset++]) {
                            '"', '\\', '/' -> builder.append(escape)
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                require(offset + 4 <= text.length) { "\\u 转义不完整" }
                                builder.append(text.substring(offset, offset + 4).toInt(16).toChar())
                                offset += 4
                            }
                            else -> throw IllegalArgumentException("未知转义 \\$escape")
                        }
                    }
                    else -> builder.append(char)
                }
            }
        }

        private fun readNumber(): Double {
            val start = offset
            if (peek() == '-') offset++
            while (!atEnd() && (text[offset].isDigit() || text[offset] in ".eE+-")) offset++
            return text.substring(start, offset).toDouble()
        }

        private fun readLiteral(literal: String, value: Any?): Any? {
            require(text.startsWith(literal, offset)) { "非法字面量（偏移 $offset）" }
            offset += literal.length
            return value
        }

        private fun peek(): Char {
            require(!atEnd()) { "JSON 意外结束" }
            return text[offset]
        }

        private fun expect(char: Char) {
            require(!atEnd() && text[offset] == char) {
                "期望 '$char'，实际 ${if (atEnd()) "EOF" else "'${text[offset]}'"}（偏移 $offset）"
            }
            offset++
        }
    }

    // ── 便捷取值（读标注用；类型不对直接报错，不静默降级） ──────────────

    @Suppress("UNCHECKED_CAST")
    fun obj(value: Any?, path: String): Map<String, Any?> {
        require(value is Map<*, *>) { "$path 不是对象" }
        return value as Map<String, Any?>
    }

    @Suppress("UNCHECKED_CAST")
    fun array(value: Any?, path: String): List<Any?> {
        require(value is List<*>) { "$path 不是数组" }
        return value as List<Any?>
    }

    fun string(value: Any?, path: String): String {
        require(value is String) { "$path 不是字符串：$value" }
        return value
    }

    fun stringOrNull(value: Any?, path: String): String? = when (value) {
        null -> null
        is String -> value
        else -> throw IllegalArgumentException("$path 不是字符串：$value")
    }

    fun int(value: Any?, path: String): Int {
        require(value is Double) { "$path 不是数字：$value" }
        return value.toInt()
    }

    fun double(value: Any?, path: String): Double {
        require(value is Double) { "$path 不是数字：$value" }
        return value
    }
}
