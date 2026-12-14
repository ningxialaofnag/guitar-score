package com.guitarscore.core.musicxml

/*
 * 极简 XML DOM —— 只为 MusicXML 导入/导出的往返保真服务。
 *
 * 为什么自己写：`:core:musicxml` 是 KMP commonMain（jvm / iosArm64 / ohosArm64），
 * 必须零平台依赖（F-05），而现有成熟 XML 库要么是 JVM 专属（javax.xml），要么
 * 需要引入第三方 KMP 依赖（未登记）。MusicXML 的语法面很窄，够用的子集是可控的：
 *
 * - 元素 / 属性 / 文本 / CDATA / 注释 / 处理指令 / DOCTYPE 跳过；
 * - 实体：5 个预定义实体 + 十进制/十六进制字符引用；未知命名实体原样保留；
 * - **保留每个元素的原始字符区间**（[XmlElement.start]..[XmlElement.end]），
 *   这是 H2「unparsed_nodes.raw_fragment 必须能还原原始片段」的唯一可靠来源；
 * - 严格 UTF-8 解码：非法字节直接报 ENCODING，不做替换字符式静默降级；
 * - 错误区分「截断」与「语法错」，供 [com.guitarscore.contract.ParseErrorCode] 分支。
 *
 * 不是通用 XML 处理器：不校验 DTD、不展开外部实体、不处理命名空间前缀语义
 * （匹配一律用 localName，前缀只作为 qname 的一部分保留），也不做 schema 校验。
 */

/** XML 层错误分类，映射到契约的 [com.guitarscore.contract.ParseErrorCode]。 */
internal enum class XmlErrorKind {
    /** 语法错：标签不匹配、多根、非法字符等。 */
    INVALID,

    /** 输入在标签/注释/CDATA/属性中途结束。 */
    TRUNCATED,

    /** 字节不是合法 UTF-8，或声明的编码不受支持。 */
    ENCODING,

    /** 超过硬上限（体积/深度/元素数）。 */
    TOO_LARGE,
}

internal class XmlSyntaxException(
    val kind: XmlErrorKind,
    message: String,
    /** 出错的字符下标（0 起）；-1 表示未知。 */
    val charOffset: Int,
) : Exception(message)

/** 一个属性。`qname` 保留前缀，[localName] 去掉前缀后用于匹配。 */
internal data class XmlAttribute(
    val qname: String,
    val value: String,
) {
    val localName: String get() = qname.substringAfterLast(':')
}

/**
 * 一个已解析元素。
 *
 * [start]/[end] 是**字符**下标：`source.substring(start, end)` 就是该元素在源文本中的
 * 原始片段（含首尾标签），不做任何重新格式化。缺失的结束标签会先被报成 TRUNCATED，
 * 因此这里始终是完整的平衡片段。
 */
internal class XmlElement(
    val qname: String,
    val attributes: List<XmlAttribute>,
    val children: List<XmlElement>,
    /** 直接文本内容（已解实体、已拼 CDATA）；没有文本时为 ""。 */
    val text: String,
    val start: Int,
    val end: Int,
) {
    val localName: String get() = qname.substringAfterLast(':')

    fun attr(name: String): String? =
        attributes.firstOrNull { it.localName == name }?.value

    fun child(name: String): XmlElement? =
        children.firstOrNull { it.localName == name }

    fun childrenOf(name: String): List<XmlElement> =
        children.filter { it.localName == name }

    /** 子元素 `localName` 的文本，去首尾空白；缺失返回 null。 */
    fun textOf(name: String): String? = child(name)?.text?.trim()

    /** 自身文本去掉首尾空白后的内容。 */
    val trimmedText: String get() = text.trim()

    /** 原始片段；[source] 必须是解析本文档时的同一个字符串。 */
    fun raw(source: String): String = source.substring(start, end)
}

internal class XmlDocument(
    /** 解码后的完整源文本；[XmlElement.raw] 依赖它。 */
    val source: String,
    val root: XmlElement,
)

internal object XmlLite {

    /** 输入体积硬上限（契约 `too_large`）。200 小节的谱面约 100–300 KB，64 MiB 足够宽松。 */
    const val MAX_BYTES: Int = 64 * 1024 * 1024

    /** 元素嵌套上限；MusicXML 实际最深不到 20 层。 */
    const val MAX_DEPTH: Int = 256

    /** 元素总数上限，防「用几百万个空标签」撑爆内存。 */
    const val MAX_ELEMENTS: Int = 2_000_000

    /**
     * 解析 XML 文档。
     *
     * @throws XmlSyntaxException 语法错 / 截断 / 编码错误 / 超限
     */
    fun parse(bytes: ByteArray): XmlDocument {
        if (bytes.size > MAX_BYTES) {
            throw XmlSyntaxException(
                XmlErrorKind.TOO_LARGE,
                "XML 输入 ${bytes.size} 字节，超过上限 $MAX_BYTES",
                -1,
            )
        }
        val (source, charStart) = decode(bytes)
        val parser = Scanner(source, charStart)
        parser.skipProlog()
        if (parser.atEnd()) {
            throw XmlSyntaxException(XmlErrorKind.INVALID, "文档没有根元素（空输入）", 0)
        }
        if (source[parser.index] != '<') {
            throw XmlSyntaxException(XmlErrorKind.INVALID, "根元素之前出现文本", parser.index)
        }
        val root = parser.readElement(0)
        parser.skipEpilog()
        if (!parser.atEnd()) {
            throw XmlSyntaxException(
                XmlErrorKind.INVALID,
                "根元素之后还有内容（XML 只允许一个根元素）",
                parser.index,
            )
        }
        return XmlDocument(source, root)
    }

    // ── 解码 ────────────────────────────────────────────────────────────────

    private fun decode(bytes: ByteArray): Pair<String, Int> {
        var start = 0
        // UTF-8 BOM
        if (bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            start = 3
        }
        if (bytes.size - start >= 2) {
            val b0 = bytes[start].toInt() and 0xFF
            val b1 = bytes[start + 1].toInt() and 0xFF
            if ((b0 == 0xFF && b1 == 0xFE) || (b0 == 0xFE && b1 == 0xFF)) {
                throw XmlSyntaxException(
                    XmlErrorKind.ENCODING,
                    "输入看起来是 UTF-16（含 BOM）；只支持 UTF-8 / US-ASCII 的 MusicXML",
                    0,
                )
            }
        }
        val text = decodeUtf8(bytes, start)
        checkDeclaredEncoding(text)
        return text to start
    }

    /** 严格 UTF-8 解码：非法序列、过长编码、代理区、越界码点一律报 ENCODING。 */
    private fun decodeUtf8(bytes: ByteArray, start: Int): String {
        val sb = StringBuilder(bytes.size)
        var i = start
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            if (b0 < 0x80) {
                sb.append(b0.toChar())
                i++
                continue
            }
            val extra = when {
                b0 and 0xE0 == 0xC0 -> 1
                b0 and 0xF0 == 0xE0 -> 2
                b0 and 0xF8 == 0xF0 -> 3
                else -> throw XmlSyntaxException(
                    XmlErrorKind.ENCODING,
                    "非法的 UTF-8 起始字节 0x${b0.toString(16)} @字节 $i",
                    -1,
                )
            }
            if (i + extra >= bytes.size) {
                throw XmlSyntaxException(
                    XmlErrorKind.ENCODING,
                    "UTF-8 序列在字节 $i 处被截断",
                    -1,
                )
            }
            var cp = b0 and (0xFF shr (extra + 1))
            for (k in 1..extra) {
                val bk = bytes[i + k].toInt() and 0xFF
                if (bk and 0xC0 != 0x80) {
                    throw XmlSyntaxException(
                        XmlErrorKind.ENCODING,
                        "非法的 UTF-8 续字节 0x${bk.toString(16)} @字节 ${i + k}",
                        -1,
                    )
                }
                cp = (cp shl 6) or (bk and 0x3F)
            }
            // 过长编码 / 代理区 / 越界
            val minCp = when (extra) {
                1 -> 0x80
                2 -> 0x800
                else -> 0x10000
            }
            if (cp < minCp || cp in 0xD800..0xDFFF || cp > 0x10FFFF) {
                throw XmlSyntaxException(
                    XmlErrorKind.ENCODING,
                    "非法的 UTF-8 码点 0x${cp.toString(16)} @字节 $i",
                    -1,
                )
            }
            if (cp < 0x10000) {
                sb.append(cp.toChar())
            } else {
                val v = cp - 0x10000
                sb.append((0xD800 + (v shr 10)).toChar())
                sb.append((0xDC00 + (v and 0x3FF)).toChar())
            }
            i += extra + 1
        }
        return sb.toString()
    }

    /** XML 声明里的 encoding 只接受 UTF-8 / US-ASCII；其他编码不做隐式转码。 */
    private fun checkDeclaredEncoding(source: String) {
        if (!source.startsWith("<?xml")) return
        val end = source.indexOf("?>")
        if (end < 0) {
            throw XmlSyntaxException(XmlErrorKind.TRUNCATED, "XML 声明没有结束", source.length)
        }
        val decl = source.substring(0, end)
        val match = ENCODING_ATTR.find(decl) ?: return
        val encoding = match.groupValues[1].trim().lowercase()
        if (encoding != "utf-8" && encoding != "utf8" && encoding != "us-ascii" && encoding != "ascii") {
            throw XmlSyntaxException(
                XmlErrorKind.ENCODING,
                "XML 声明的编码 \"$encoding\" 不受支持；只支持 UTF-8 / US-ASCII",
                0,
            )
        }
    }

    private val ENCODING_ATTR = Regex("""encoding\s*=\s*["']([^"']*)["']""")

    // ── 扫描器 ──────────────────────────────────────────────────────────────

    private class Scanner(val source: String, val charBase: Int) {
        var index: Int = 0
        private var elementCount: Int = 0

        fun atEnd(): Boolean = index >= source.length

        fun skipProlog() {
            while (!atEnd()) {
                when {
                    source[index] == '<' -> {
                        when {
                            source.startsWith("<?", index) -> skipPi()
                            source.startsWith("<!--", index) -> skipComment()
                            source.startsWith("<!DOCTYPE", index) -> skipDoctype()
                            else -> return
                        }
                    }

                    source[index].isWhitespace() -> index++
                    else -> return
                }
            }
        }

        fun skipEpilog() {
            while (!atEnd()) {
                when {
                    source[index] == '<' -> {
                        when {
                            source.startsWith("<?", index) -> skipPi()
                            source.startsWith("<!--", index) -> skipComment()
                            else -> return
                        }
                    }

                    source[index].isWhitespace() -> index++
                    else -> return
                }
            }
        }

        fun readElement(depth: Int): XmlElement {
            if (depth > MAX_DEPTH) {
                throw XmlSyntaxException(XmlErrorKind.TOO_LARGE, "XML 嵌套超过 $MAX_DEPTH 层", index)
            }
            if (++elementCount > MAX_ELEMENTS) {
                throw XmlSyntaxException(XmlErrorKind.TOO_LARGE, "XML 元素数超过 $MAX_ELEMENTS", index)
            }
            val start = index
            expect('<', "元素开始")
            val name = readName()
            val attrs = ArrayList<XmlAttribute>(4)
            var selfClosing = false
            while (true) {
                skipWhitespace()
                if (atEnd()) throw truncated("元素 <$name> 的属性列表")
                val ch = source[index]
                if (ch == '>') {
                    index++
                    break
                }
                if (ch == '/') {
                    if (index + 1 >= source.length) throw truncated("元素 <$name> 的 />")
                    if (source[index + 1] != '>') {
                        throw XmlSyntaxException(XmlErrorKind.INVALID, "元素 <$name> 里出现意外的 '/'", index)
                    }
                    index += 2
                    selfClosing = true
                    break
                }
                val attrName = readName()
                skipWhitespace()
                expect('=', "属性 $attrName 的等号")
                skipWhitespace()
                val value = readAttributeValue()
                attrs += XmlAttribute(attrName, normalizeAttributeValue(value))
            }
            if (selfClosing) {
                return XmlElement(name, attrs, emptyList(), "", start, index)
            }
            val children = ArrayList<XmlElement>()
            val text = StringBuilder()
            while (true) {
                if (atEnd()) throw truncated("元素 <$name> 的结束标签")
                when {
                    source.startsWith("</", index) -> {
                        index += 2
                        val closeName = readName()
                        skipWhitespace()
                        expect('>', "元素 <$name> 的结束标签")
                        if (closeName != name) {
                            throw XmlSyntaxException(
                                XmlErrorKind.INVALID,
                                "结束标签 </$closeName> 与开始标签 <$name> 不匹配",
                                index,
                            )
                        }
                        return XmlElement(name, attrs, children, text.toString(), start, index)
                    }

                    source.startsWith("<!--", index) -> skipComment()
                    source.startsWith("<![CDATA[", index) -> {
                        val cdataEnd = source.indexOf("]]>", index + 9)
                        if (cdataEnd < 0) throw truncated("CDATA 段")
                        text.append(source, index + 9, cdataEnd)
                        index = cdataEnd + 3
                    }

                    source.startsWith("<?", index) -> skipPi()
                    source[index] == '<' -> children += readElement(depth + 1)
                    else -> {
                        val next = source.indexOf('<', index)
                        val stop = if (next < 0) source.length else next
                        text.append(decodeEntities(source.substring(index, stop), index))
                        index = stop
                    }
                }
            }
        }

        private fun readName(): String {
            val start = index
            while (!atEnd()) {
                val c = source[index]
                val ok = c == ':' || c == '_' || c == '-' || c == '.' ||
                    c.isLetterOrDigit()
                if (!ok) break
                index++
            }
            if (index == start) {
                throw XmlSyntaxException(
                    XmlErrorKind.INVALID,
                    if (atEnd()) "输入在标签名中途结束" else "期望标签名，遇到 '${source[index]}'",
                    index,
                )
            }
            return source.substring(start, index)
        }

        private fun readAttributeValue(): String {
            if (atEnd()) throw truncated("属性值")
            val quote = source[index]
            if (quote != '"' && quote != '\'') {
                throw XmlSyntaxException(XmlErrorKind.INVALID, "属性值缺少引号", index)
            }
            index++
            val start = index
            val end = source.indexOf(quote, index)
            if (end < 0) throw truncated("属性值")
            index = end + 1
            return decodeEntities(source.substring(start, end), start)
        }

        private fun skipWhitespace() {
            while (!atEnd() && source[index].isWhitespace()) index++
        }

        private fun expect(ch: Char, what: String) {
            if (atEnd()) throw truncated(what)
            if (source[index] != ch) {
                throw XmlSyntaxException(XmlErrorKind.INVALID, "期望 '$ch'（$what），遇到 '${source[index]}'", index)
            }
            index++
        }

        private fun skipComment() {
            val end = source.indexOf("-->", index + 4)
            if (end < 0) throw truncated("注释")
            index = end + 3
        }

        private fun skipPi() {
            val end = source.indexOf("?>", index + 2)
            if (end < 0) throw truncated("处理指令")
            index = end + 2
        }

        /** 跳过 DOCTYPE，含内部子集 `[...]` 与引号里的 `>`。 */
        private fun skipDoctype() {
            var i = index + "<!DOCTYPE".length
            var inSubset = false
            var quote: Char? = null
            while (i < source.length) {
                val c = source[i]
                when {
                    quote != null -> if (c == quote) quote = null
                    c == '"' || c == '\'' -> quote = c
                    c == '[' -> inSubset = true
                    c == ']' -> inSubset = false
                    c == '>' && !inSubset -> {
                        index = i + 1
                        return
                    }
                }
                i++
            }
            throw truncated("DOCTYPE")
        }

        private fun truncated(what: String): XmlSyntaxException =
            XmlSyntaxException(XmlErrorKind.TRUNCATED, "$what 在输入结尾处未闭合", source.length)

        private fun normalizeAttributeValue(value: String): String {
            if (value.none { it == '\n' || it == '\r' || it == '\t' }) return value
            return buildString(value.length) {
                for (c in value) {
                    when (c) {
                        '\n', '\r', '\t' -> append(' ')
                        else -> append(c)
                    }
                }
            }
        }
    }

    // ── 实体 ────────────────────────────────────────────────────────────────

    /**
     * 解码 5 个预定义实体与数字字符引用。未知命名实体（`&foo;`）原样保留：
     * MusicXML 的 DTD 实体很少用，保留比报错更接近「不丢信息」。
     */
    internal fun decodeEntities(text: String, offset: Int): String {
        if (text.indexOf('&') < 0) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c != '&') {
                sb.append(c)
                i++
                continue
            }
            val semi = text.indexOf(';', i + 1)
            if (semi < 0 || semi - i > 12) {
                sb.append(c)
                i++
                continue
            }
            val body = text.substring(i + 1, semi)
            val replacement: String? = when {
                body == "amp" -> "&"
                body == "lt" -> "<"
                body == "gt" -> ">"
                body == "quot" -> "\""
                body == "apos" -> "'"
                body.startsWith("#x") || body.startsWith("#X") -> {
                    body.substring(2).toIntOrNull(16)?.let { codePointToString(it) }
                }

                body.startsWith("#") -> {
                    body.substring(1).toIntOrNull()?.let { codePointToString(it) }
                }

                else -> null
            }
            if (replacement == null) {
                sb.append(c)
                i++
            } else {
                sb.append(replacement)
                i = semi + 1
            }
        }
        return sb.toString()
    }

    private fun codePointToString(codePoint: Int): String? {
        if (codePoint < 0 || codePoint > 0x10FFFF) return null
        if (codePoint in 0xD800..0xDFFF) return null
        return if (codePoint < 0x10000) {
            codePoint.toChar().toString()
        } else {
            val v = codePoint - 0x10000
            buildString(2) {
                append((0xD800 + (v shr 10)).toChar())
                append((0xDC00 + (v and 0x3FF)).toChar())
            }
        }
    }
}
