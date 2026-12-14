package com.guitarscore.core.fingering

/**
 * 一个够用的 YAML 子集解析器（T-0202）。
 *
 * ## 为什么自己写，而不是引第三方库
 *
 * `core/` 必须零平台依赖，且 `gradle/libs.versions.toml` 明确要求先登记许可证、再确认
 * 对 iosArm64 发布 klib；为了读一个几十行的权重文件引一个 YAML 库不划算。更现实的是
 * KMP 下没有事实标准、跨三端一致的 YAML 库。
 *
 * ## 支持的子集（严格，不支持就报错，不猜）
 *
 * - 缩进映射：`key: value`、`key:` + 更深缩进的块；
 * - 序列：`- value`、`- key: value` + 同层缩进的后续 key；
 * - 标量：纯文本、单引号、双引号（支持 `\" \\ \n \t \r`）、整数、小数、`true/false/null/~`；
 * - 行内序列：`[1, 3]`（只允许标量，不允许嵌套）；
 * - 注释：`#` 在行首或前面是空白时生效；引号内的 `#` 不算；
 * - 文档标记 `---` / `...` 跳过。
 *
 * ## 明确不支持
 *
 * 锚点/别名（`&` / `*`）、标签（`!`）、块标量（`|` / `>`）、流映射（`{...}`）、
 * 嵌套流序列、多行标量、制表符缩进。遇到这些**直接报错**，由
 * [SoftCostRulesLoader.loadYaml] 转成「回退内置默认 + 原因」，不会把半份配置当成
 * 合法配置悄悄生效。
 *
 * ## 为什么不用正则/手写状态机之外的库
 *
 * 规则文件是**契约数据**：宁可解析失败并回退，也不要「大概读对了」。本解析器只做
 * 结构解析，类型/取值校验在 [SoftCostRulesLoader] 里做。
 */
internal sealed class YamlNode(val line: Int) {

    /** 映射；[entries] 保持文件顺序，重复 key 在解析时即被拒绝。 */
    class Mapping(val entries: List<YamlEntry>, line: Int) : YamlNode(line)

    /** 序列；[items] 保持文件顺序。 */
    class Sequence(val items: List<YamlNode>, line: Int) : YamlNode(line)

    /** 标量；[text] 为 null 表示空值（`key:` 后没有值且没有更深块）。 */
    class Scalar(val text: String?, line: Int) : YamlNode(line)
}

/** 映射里的一项。 */
internal data class YamlEntry(val key: String, val value: YamlNode, val line: Int)

/** YAML 子集语法错误；带行号。 */
internal class YamlSubsetException(message: String) : Exception(message)

/** YAML 子集解析入口。 */
internal object YamlSubsetParser {

    /**
     * 解析整份文档。
     *
     * @throws YamlSubsetException 语法不支持/缩进不一致/重复 key。
     */
    fun parse(text: String): YamlNode {
        val lines = preprocess(text)
        if (lines.isEmpty()) throw YamlSubsetException("YAML 配置为空")
        val state = ParserState(lines)
        return state.parse()
    }

    // ── 预处理 ────────────────────────────────────────────────────────────

    private data class SourceLine(val number: Int, val indent: Int, val content: String)

    private fun preprocess(text: String): List<SourceLine> {
        val result = ArrayList<SourceLine>()
        text.split('\n').forEachIndexed { index, rawWithCr ->
            val number = index + 1
            val raw = rawWithCr.removeSuffix("\r")
            var indent = 0
            while (indent < raw.length && raw[indent] == ' ') indent++
            if (indent < raw.length && raw[indent] == '\t') {
                throw YamlSubsetException("第 $number 行：缩进不能用制表符，请用空格")
            }
            val withoutComment = stripComment(raw.substring(indent), number)
            val content = withoutComment.trimEnd()
            if (content.isBlank()) return@forEachIndexed
            val marker = content.trim()
            if (marker == "---" || marker == "...") return@forEachIndexed
            result += SourceLine(number, indent, content)
        }
        return result
    }

    /**
     * 去掉行尾注释。`#` 只在行首或前面是空白时才是注释；引号内不算。
     */
    private fun stripComment(text: String, line: Int): String {
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && inDouble -> i++ // 跳过被转义的字符
                c == '\'' && !inDouble && (inSingle || isQuoteStart(text, i)) -> {
                    // YAML 单引号里 '' 表示一个单引号；连续两个引号会翻转两次，状态不变。
                    inSingle = !inSingle
                }
                c == '"' && !inSingle && (inDouble || isQuoteStart(text, i)) ->
                    inDouble = !inDouble
                c == '#' && !inSingle && !inDouble && (i == 0 || text[i - 1] == ' ' || text[i - 1] == '\t') ->
                    return text.substring(0, i)
            }
            i++
        }
        if (inSingle || inDouble) {
            throw YamlSubsetException("第 $line 行：引号没有闭合")
        }
        return text
    }

    // ── 递归下降 ──────────────────────────────────────────────────────────

    private class ParserState(private val lines: List<SourceLine>) {

        private var pos = 0
        private var depth = 0

        fun parse(): YamlNode {
            val first = lines.first()
            val node = parseBlock(first.indent)
            if (pos != lines.size) {
                val line = lines[pos]
                throw YamlSubsetException(
                    "第 ${line.number} 行缩进不一致：${line.indent} 个空格，内容「${line.content}」",
                )
            }
            return node
        }

        private fun parseBlock(indent: Int): YamlNode {
            if (depth >= MAX_NESTING_DEPTH) {
                throw YamlSubsetException(
                    "嵌套超过 $MAX_NESTING_DEPTH 层；规则文件不应该这么深，" +
                        "拒绝继续解析以避免栈溢出",
                )
            }
            if (pos >= lines.size) {
                throw YamlSubsetException("期望一个块，但文档已结束")
            }
            val line = lines[pos]
            if (line.indent != indent) {
                throw YamlSubsetException(
                    "第 ${line.number} 行缩进应为 $indent 个空格，实际 ${line.indent}",
                )
            }
            depth++
            try {
                return if (line.content.startsWith("-")) {
                    parseSequence(indent)
                } else {
                    parseMapping(indent)
                }
            } finally {
                depth--
            }
        }

        private fun parseMapping(indent: Int): YamlNode.Mapping {
            val startLine = lines[pos].number
            val entries = ArrayList<YamlEntry>()
            while (pos < lines.size) {
                val line = lines[pos]
                if (line.indent != indent || line.content.startsWith("-")) break
                val split = splitKey(line.content)
                    ?: throw YamlSubsetException(
                        "第 ${line.number} 行不是「key: value」：${line.content}",
                    )
                val key = parseKey(split.first, line.number)
                if (entries.any { it.key == key }) {
                    throw YamlSubsetException("第 ${line.number} 行：重复的 key「$key」")
                }
                pos++
                val value = parseValueAfterKey(split.second, indent, line.number)
                entries += YamlEntry(key, value, line.number)
            }
            return YamlNode.Mapping(entries, startLine)
        }

        private fun parseSequence(indent: Int): YamlNode.Sequence {
            val startLine = lines[pos].number
            val items = ArrayList<YamlNode>()
            while (pos < lines.size) {
                val line = lines[pos]
                if (line.indent != indent || !line.content.startsWith("-")) break
                val afterDash = line.content.substring(1)
                val spaces = afterDash.takeWhile { it == ' ' }.length
                val content = afterDash.substring(spaces).trimEnd()
                val contentIndent = indent + 1 + spaces
                if (content.isEmpty()) {
                    pos++
                    val value = if (pos < lines.size && lines[pos].indent > indent) {
                        parseBlock(lines[pos].indent)
                    } else {
                        YamlNode.Scalar(null, line.number)
                    }
                    items += value
                } else {
                    val split = splitKey(content)
                    if (split != null) {
                        pos++
                        items += parseMappingItem(contentIndent, content, line.number)
                    } else {
                        pos++
                        items += parseInline(content, line.number)
                    }
                }
            }
            return YamlNode.Sequence(items, startLine)
        }

        /**
         * 序列项本身是一个映射：`- name: foo`，后续 key 与 `name` 同列。
         */
        private fun parseMappingItem(
            contentIndent: Int,
            firstContent: String,
            firstLine: Int,
        ): YamlNode.Mapping {
            val entries = ArrayList<YamlEntry>()
            val firstSplit = splitKey(firstContent)
                ?: throw YamlSubsetException("第 $firstLine 行：序列项不是 key: value")
            val firstKey = parseKey(firstSplit.first, firstLine)
            entries += YamlEntry(
                key = firstKey,
                value = parseValueAfterKey(firstSplit.second, contentIndent, firstLine),
                line = firstLine,
            )
            while (pos < lines.size) {
                val line = lines[pos]
                if (line.indent != contentIndent) break
                if (line.content.startsWith("-")) break
                val split = splitKey(line.content)
                    ?: throw YamlSubsetException(
                        "第 ${line.number} 行不是「key: value」：${line.content}",
                    )
                val key = parseKey(split.first, line.number)
                if (entries.any { it.key == key }) {
                    throw YamlSubsetException("第 ${line.number} 行：重复的 key「$key」")
                }
                pos++
                entries += YamlEntry(
                    key = key,
                    value = parseValueAfterKey(split.second, contentIndent, line.number),
                    line = line.number,
                )
            }
            return YamlNode.Mapping(entries, firstLine)
        }

        private fun parseValueAfterKey(
            rest: String,
            parentIndent: Int,
            lineNumber: Int,
        ): YamlNode {
            if (rest.isNotEmpty()) return parseInline(rest, lineNumber)
            return if (pos < lines.size && lines[pos].indent > parentIndent) {
                parseBlock(lines[pos].indent)
            } else {
                YamlNode.Scalar(null, lineNumber)
            }
        }
        private companion object {
            /** 规则文件的合理嵌套深度上限；超过就报错，不让解析器栈溢出。 */
            const val MAX_NESTING_DEPTH: Int = 64
        }
    }

    // ── 行内值 ────────────────────────────────────────────────────────────

    private fun parseInline(text: String, line: Int): YamlNode {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return YamlNode.Scalar(null, line)
        if (trimmed.startsWith("[")) return parseFlowSequence(trimmed, line)
        if (trimmed.startsWith("{")) {
            throw YamlSubsetException("第 $line 行：不支持流映射 {...}，请用缩进映射")
        }
        if (trimmed.startsWith("&") || trimmed.startsWith("*") || trimmed.startsWith("!")) {
            throw YamlSubsetException("第 $line 行：不支持锚点/别名/标签（& * !）")
        }
        if (trimmed.startsWith("|") || trimmed.startsWith(">")) {
            throw YamlSubsetException("第 $line 行：不支持块标量（| / >）")
        }
        if (trimmed == "-" || trimmed.startsWith("- ")) {
            throw YamlSubsetException("第 $line 行：不支持行内嵌套序列")
        }
        if (trimmed.startsWith("'") || trimmed.startsWith("\"")) {
            return YamlNode.Scalar(decodeQuoted(trimmed, line), line)
        }
        if (splitKey(trimmed) != null) {
            throw YamlSubsetException(
                "第 $line 行：标量里出现「: 」，会被误读成映射；请加引号：$trimmed",
            )
        }
        return YamlNode.Scalar(trimmed, line)
    }

    private fun parseFlowSequence(text: String, line: Int): YamlNode.Sequence {
        if (text.length < 2 || !text.endsWith("]")) {
            throw YamlSubsetException("第 $line 行：行内序列没有闭合的 ]：$text")
        }
        val inner = text.substring(1, text.length - 1).trim()
        if (inner.isEmpty()) return YamlNode.Sequence(emptyList(), line)
        if (inner.contains('[') || inner.contains('{') || inner.contains(']') || inner.contains('}')) {
            throw YamlSubsetException("第 $line 行：不支持嵌套的行内集合")
        }
        val parts = splitFlowItems(inner, line)
        if (parts.isEmpty()) return YamlNode.Sequence(emptyList(), line)
        return YamlNode.Sequence(parts.map { parseInline(it.trim(), line) }, line)
    }

    private fun splitFlowItems(text: String, line: Int): List<String> {
        val parts = ArrayList<String>()
        var start = 0
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && inDouble -> i++
                c == '\'' && !inDouble && (inSingle || isQuoteStart(text, i)) ->
                    inSingle = !inSingle
                c == '"' && !inSingle && (inDouble || isQuoteStart(text, i)) ->
                    inDouble = !inDouble
                c == ',' && !inSingle && !inDouble -> {
                    val part = text.substring(start, i).trim()
                    if (part.isEmpty()) {
                        throw YamlSubsetException("第 $line 行：行内序列有空元素：$text")
                    }
                    parts += part
                    start = i + 1
                }
            }
            i++
        }
        if (inSingle || inDouble) throw YamlSubsetException("第 $line 行：引号没有闭合")
        val last = text.substring(start).trim()
        if (last.isEmpty()) {
            throw YamlSubsetException("第 $line 行：行内序列有空元素：$text")
        }
        parts += last
        return parts
    }

    // ── 标量与 key ────────────────────────────────────────────────────────

    /**
     * 找「key: value」的分隔冒号：必须在引号外，且冒号后是空白或行尾。
     *
     * 因此 `C#4`、`http://x`、`12:30` 都不会被误判成 key。
     */
    private fun splitKey(content: String): Pair<String, String>? {
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < content.length) {
            val c = content[i]
            when {
                c == '\\' && inDouble -> i++
                c == '\'' && !inDouble && (inSingle || isQuoteStart(content, i)) ->
                    inSingle = !inSingle
                c == '"' && !inSingle && (inDouble || isQuoteStart(content, i)) ->
                    inDouble = !inDouble
                c == ':' && !inSingle && !inDouble -> {
                    val next = content.getOrNull(i + 1)
                    if (next == null || next == ' ' || next == '\t') {
                        val key = content.substring(0, i).trim()
                        if (key.isEmpty()) return null
                        return key to content.substring(i + 1).trim()
                    }
                }
            }
            i++
        }
        return null
    }

    /**
     * 这个引号是否可能**开启**一个引号字符串。
     *
     * 只在行首、空白后、`:` 后、`[` 后、`,` 后或 `-` 后认引号；单词中间的撇号
     * （例如 `don't`）按普通字符处理。否则一个英文缩写就会被误判成未闭合引号，
     * 让整份配置回退——对规则作者太不友好。
     */
    private fun isQuoteStart(text: String, index: Int): Boolean {
        if (index == 0) return true
        return when (text[index - 1]) {
            ' ', '\t', ':', '[', ',', '-' -> true
            else -> false
        }
    }

    private fun parseKey(raw: String, line: Int): String {
        val key = if (raw.startsWith("'") || raw.startsWith("\"")) {
            decodeQuoted(raw, line)
        } else {
            raw
        }
        if (key.isBlank()) throw YamlSubsetException("第 $line 行：key 不能为空")
        return key
    }

    private fun decodeQuoted(text: String, line: Int): String {
        if (text.length < 2) throw YamlSubsetException("第 $line 行：引号没有闭合：$text")
        val quote = text.first()
        if (quote != '\'' && quote != '"') {
            throw YamlSubsetException("第 $line 行：不是引号字符串：$text")
        }
        if (text.last() != quote) {
            throw YamlSubsetException("第 $line 行：引号没有闭合（引号后还有内容）：$text")
        }
        val body = text.substring(1, text.length - 1)
        if (quote == '\'') {
            return body.replace("''", "'")
        }
        val result = StringBuilder(body.length)
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\') {
                i++
                if (i >= body.length) {
                    throw YamlSubsetException("第 $line 行：反斜杠后没有字符")
                }
                when (val escaped = body[i]) {
                    '"' -> result.append('"')
                    '\\' -> result.append('\\')
                    'n' -> result.append('\n')
                    't' -> result.append('\t')
                    'r' -> result.append('\r')
                    else -> throw YamlSubsetException(
                        "第 $line 行：不支持的转义 \\$escaped（只支持 \\\" \\\\ \\n \\t \\r）",
                    )
                }
            } else {
                result.append(c)
            }
            i++
        }
        return result.toString()
    }
}
