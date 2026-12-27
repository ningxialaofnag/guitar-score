package com.guitarscore.core.musicxml

import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException

/**
 * 压缩 MusicXML（`.mxl`）的只读容器。
 *
 * `.mxl` 的第一层可以是任意 ZIP 应用（例如 MuseScore 导出的压缩谱）。这里不把整个 ZIP
 * 解到磁盘，只按 `META-INF/container.xml` 声明的根文件在内存中取出那一份 MusicXML。
 * 所有字节都来自用户挑选的文件，因此每一层都设上界：ZIP 条目数、声明大小、实际
 * inflate 大小、路径形状和 CRC 都要在返回前通过。纯 Kotlin 实现，JVM 与 iOS 共用。
 */
object MusicXmlMxl {
    /** 压缩包本体上限。合法单页 MusicXML 的 `.mxl` 通常只有几到几百 KB。 */
    const val MAX_ARCHIVE_BYTES: Int = 128 * 1024 * 1024

    /** 根 MusicXML 解压后的上限，与 XmlLite 保持同一口径。 */
    const val MAX_XML_BYTES: Int = XmlLite.MAX_BYTES

    const val MAX_ENTRIES: Int = 4096
    private const val MAX_CENTRAL_DIRECTORY_BYTES: Long = 16L * 1024 * 1024
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 256L * 1024 * 1024
    private const val MAX_CONTAINER_BYTES: Int = 1024 * 1024
    private const val MAX_PATH_CHARS: Int = 1024
    private const val CONTAINER_PATH = "META-INF/container.xml"
    private const val EOCD_SIGNATURE = 0x06054b50L
    private const val CENTRAL_SIGNATURE = 0x02014b50L
    private const val LOCAL_SIGNATURE = 0x04034b50L

    /** ZIP 之外的文件原样返回；`.mxl` 返回其中声明的未压缩根 MusicXML。 */
    fun unwrapIfNeeded(bytes: ByteArray): ByteArray =
        if (looksLikeZip(bytes)) unwrap(bytes) else bytes

    /**
     * 从 `.mxl` 取出根 MusicXML。
     *
     * 不接收缺少 `META-INF/container.xml` 的裸 ZIP：没有容器清单就不知道哪份 XML 是用户
     * 要的乐谱；也不接受 TAR、MIDI、HTML 等其它字节。
     */
    fun unwrap(bytes: ByteArray): ByteArray {
        if (!looksLikeZip(bytes)) {
            invalid("文件不是 ZIP 压缩的 MusicXML")
        }
        if (bytes.size > MAX_ARCHIVE_BYTES) {
            throw ParseException(
                ParseErrorCode.TOO_LARGE,
                "压缩乐谱 ${bytes.size} 字节，超过上限 $MAX_ARCHIVE_BYTES",
            )
        }
        val entries = readCentralDirectory(bytes)
        val containerEntry = entries.firstOrNull { it.name == CONTAINER_PATH }
            ?: invalid("压缩乐谱缺少 META-INF/container.xml")
        val containerBytes = extract(bytes, containerEntry, MAX_CONTAINER_BYTES)
        val rootPath = readRootFilePath(containerBytes)
            ?: invalid("压缩乐谱的 META-INF/container.xml 没有声明根乐谱")
        if (!rootPath.endsWith(".musicxml", ignoreCase = true) &&
            !rootPath.endsWith(".xml", ignoreCase = true)
        ) {
            invalid("压缩乐谱声明的根文件不是 MusicXML：$rootPath")
        }
        val rootEntry = entries.firstOrNull { it.name == rootPath }
            ?: invalid("压缩乐谱里找不到声明的根乐谱：$rootPath")
        return extract(bytes, rootEntry, MAX_XML_BYTES)
    }

    private data class ZipEntry(
        val name: String,
        val method: Int,
        val flags: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
    )

    private fun readCentralDirectory(bytes: ByteArray): List<ZipEntry> {
        if (bytes.size < 22) invalid("不是完整的 ZIP 压缩包")
        val eocd = findEndOfCentralDirectory(bytes)
        if (u16(bytes, eocd + 4) != 0 || u16(bytes, eocd + 6) != 0) {
            unsupported("不支持分卷的 ZIP 压缩包")
        }
        val entriesOnDisk = u16(bytes, eocd + 8)
        val totalEntries = u16(bytes, eocd + 10)
        if (entriesOnDisk != totalEntries) invalid("ZIP 条目清单不完整")
        if (totalEntries == 0xFFFF) unsupported("暂不支持 ZIP64 压缩包")
        if (totalEntries > MAX_ENTRIES) {
            tooLarge("ZIP 条目数 $totalEntries 超过上限 $MAX_ENTRIES")
        }
        val directorySize = u32(bytes, eocd + 12)
        val directoryOffset = u32(bytes, eocd + 16)
        if (directorySize == 0xFFFFFFFFL || directoryOffset == 0xFFFFFFFFL) {
            unsupported("暂不支持 ZIP64 压缩包")
        }
        if (directorySize > MAX_CENTRAL_DIRECTORY_BYTES) {
            tooLarge("ZIP 中央目录过大")
        }
        val directoryEnd = directoryOffset + directorySize
        if (directoryOffset < 0 || directoryEnd > bytes.size.toLong() || directoryEnd > eocd) {
            invalid("ZIP 中央目录位置无效")
        }

        val result = ArrayList<ZipEntry>(totalEntries)
        val names = HashSet<String>(totalEntries * 2)
        var totalUncompressed = 0L
        var cursor = directoryOffset.toInt()
        val end = directoryEnd.toInt()
        repeat(totalEntries) {
            if (cursor + 46 > end) invalid("ZIP 中央目录被截断")
            if (u32(bytes, cursor) != CENTRAL_SIGNATURE) invalid("ZIP 中央目录签名无效")
            val flags = u16(bytes, cursor + 8)
            val method = u16(bytes, cursor + 10)
            val crc = u32(bytes, cursor + 16)
            val compressed = u32(bytes, cursor + 20)
            val uncompressed = u32(bytes, cursor + 24)
            val nameLength = u16(bytes, cursor + 28)
            val extraLength = u16(bytes, cursor + 30)
            val commentLength = u16(bytes, cursor + 32)
            val diskStart = u16(bytes, cursor + 34)
            val localOffset = u32(bytes, cursor + 42)
            val recordLength = 46 + nameLength + extraLength + commentLength
            if (nameLength <= 0 || cursor + recordLength > end) {
                invalid("ZIP 中央目录条目不完整")
            }
            if ((flags and 0x0001) != 0) unsupported("不支持加密的 ZIP 压缩包")
            if (diskStart != 0) unsupported("不支持分卷的 ZIP 压缩包")
            if (method != 0 && method != 8) unsupported("ZIP 使用了不支持的压缩方式 $method")
            if (compressed == 0xFFFFFFFFL || uncompressed == 0xFFFFFFFFL ||
                localOffset == 0xFFFFFFFFL
            ) {
                unsupported("暂不支持 ZIP64 压缩包")
            }
            if (uncompressed > MAX_XML_BYTES.toLong()) {
                tooLarge("ZIP 条目解压后超过 $MAX_XML_BYTES 字节")
            }
            totalUncompressed += uncompressed
            if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                tooLarge("压缩乐谱解压后的总大小超过上限")
            }
            val name = bytes.copyOfRange(cursor + 46, cursor + 46 + nameLength).decodeToString()
            if (!isSafeZipPath(name, allowDirectory = true)) {
                invalid("ZIP 里有不安全的条目路径")
            }
            if (!names.add(name)) invalid("ZIP 里有重复的条目：$name")
            if (name.endsWith("/")) {
                // 目录条目本身不承载内容，但仍保留在清单里让条目上限与路径检查覆盖它。
                result += ZipEntry(name, method, flags, crc, 0, 0, localOffset)
            } else {
                result += ZipEntry(name, method, flags, crc, compressed, uncompressed, localOffset)
            }
            cursor += recordLength
        }
        if (cursor > end) invalid("ZIP 中央目录越界")
        return result
    }

    private fun findEndOfCentralDirectory(bytes: ByteArray): Int {
        val earliest = maxOf(0, bytes.size - 22 - 0xFFFF)
        for (index in bytes.size - 22 downTo earliest) {
            if (u32Unchecked(bytes, index) != EOCD_SIGNATURE) continue
            val commentLength = u16Unchecked(bytes, index + 20)
            if (index + 22 + commentLength == bytes.size) return index
        }
        invalid("ZIP 缺少结尾目录")
    }

    private fun readRootFilePath(containerBytes: ByteArray): String? {
        val document = try {
            XmlLite.parse(containerBytes)
        } catch (e: XmlSyntaxException) {
            val code = when (e.kind) {
                XmlErrorKind.TRUNCATED -> ParseErrorCode.TRUNCATED
                XmlErrorKind.ENCODING -> ParseErrorCode.ENCODING
                XmlErrorKind.TOO_LARGE -> ParseErrorCode.TOO_LARGE
                XmlErrorKind.INVALID -> ParseErrorCode.INVALID_FORMAT
            }
            throw ParseException(
                code,
                "压缩乐谱的 META-INF/container.xml 无法解析：${e.message ?: "XML 无效"}",
                null,
                e,
            )
        }
        val root = document.root
        if (root.localName != "container") invalid("META-INF/container.xml 的根元素不是 container")
        val rootfiles = root.childrenOf("rootfiles").firstOrNull()
            ?: invalid("META-INF/container.xml 缺少 rootfiles")
        val rootfile = rootfiles.childrenOf("rootfile").firstOrNull()
            ?: invalid("META-INF/container.xml 缺少 rootfile")
        val path = rootfile.attr("full-path")?.trim().orEmpty()
        if (path.isEmpty()) invalid("rootfile 缺少 full-path")
        if (!isSafeZipPath(path, allowDirectory = false)) {
            invalid("rootfile 的 full-path 不安全：$path")
        }
        return path
    }

    private fun isSafeZipPath(path: String, allowDirectory: Boolean): Boolean {
        if (path.isEmpty() || path.length > MAX_PATH_CHARS) return false
        if (path.startsWith("/") || path.contains('\\') || path.contains('\u0000')) return false
        if (path.length >= 2 && path[1] == ':') return false
        if (path.endsWith("/")) {
            if (!allowDirectory) return false
        }
        val body = path.removeSuffix("/")
        if (body.isEmpty()) return false
        return body.split('/').all { it.isNotEmpty() && it != "." && it != ".." }
    }

    private fun extract(bytes: ByteArray, entry: ZipEntry, limit: Int): ByteArray {
        val local = entry.localHeaderOffset
        if (local < 0 || local + 30 > bytes.size) invalid("ZIP 条目的本地文件头越界")
        val start = local.toInt()
        if (u32(bytes, start) != LOCAL_SIGNATURE) invalid("ZIP 本地文件头签名无效")
        val localFlags = u16(bytes, start + 6)
        val method = u16(bytes, start + 8)
        val nameLength = u16(bytes, start + 26)
        val extraLength = u16(bytes, start + 28)
        if (method != entry.method) invalid("ZIP 本地文件头与中央目录不一致")
        if ((localFlags and 0x0001) != 0) unsupported("不支持加密的 ZIP 压缩包")
        val nameStart = start + 30
        val dataStartLong = nameStart.toLong() + nameLength + extraLength
        val dataEndLong = dataStartLong + entry.compressedSize
        if (dataStartLong < 0 || dataEndLong > bytes.size.toLong()) {
            invalid("ZIP 条目数据越界")
        }
        val localName = bytes.copyOfRange(nameStart, nameStart + nameLength).decodeToString()
        if (localName != entry.name) invalid("ZIP 本地文件头里的文件名不一致")
        val dataStart = dataStartLong.toInt()
        val dataEnd = dataEndLong.toInt()
        val compressed = bytes.copyOfRange(dataStart, dataEnd)
        val result = when (entry.method) {
            0 -> {
                if (entry.compressedSize != entry.uncompressedSize) {
                    invalid("ZIP 未压缩条目的大小不一致")
                }
                compressed
            }
            8 -> {
                val inflated = inflateRaw(compressed, entry.uncompressedSize, limit)
                if (inflated.size.toLong() != entry.uncompressedSize) {
                    invalid("ZIP 条目解压后的大小与目录不一致")
                }
                inflated
            }
            else -> invalid("ZIP 使用了不支持的压缩方式")
        }
        if (result.size > limit) tooLarge("ZIP 条目解压后超过 $limit 字节")
        if (crc32(result) != entry.crc32) invalid("ZIP 条目校验和不匹配：${entry.name}")
        return result
    }

    // ── ZIP 的原始 DEFLATE 解码（RFC 1951） ────────────────────────────────

    private val LENGTH_BASE = intArrayOf(
        3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258,
    )
    private val LENGTH_EXTRA = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
    )
    private val DISTANCE_BASE = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val DISTANCE_EXTRA = intArrayOf(
        0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13,
    )
    private val CODE_LENGTH_ORDER = intArrayOf(
        16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15,
    )

    private class BitReader(private val data: ByteArray) {
        private var position = 0
        private var buffer = 0
        private var bufferedBits = 0

        fun bit(): Int {
            if (bufferedBits == 0) {
                if (position >= data.size) invalid("压缩数据提前结束")
                buffer = data[position++].toInt() and 0xFF
                bufferedBits = 8
            }
            val value = buffer and 1
            buffer = buffer ushr 1
            bufferedBits -= 1
            return value
        }

        fun bits(count: Int): Int {
            var value = 0
            for (index in 0 until count) value = value or (bit() shl index)
            return value
        }

        fun alignToByte() {
            buffer = 0
            bufferedBits = 0
        }

        fun byte(): Int {
            if (position >= data.size) invalid("压缩数据提前结束")
            return data[position++].toInt() and 0xFF
        }
    }

    private class Huffman(lengths: IntArray) {
        private val counts = IntArray(16)
        private val firstCode = IntArray(16)
        private val firstIndex = IntArray(16)
        private val symbols: IntArray
        private val maxLength: Int

        init {
            var longest = 0
            for (length in lengths) {
                if (length !in 0..15) invalid("压缩数据的 Huffman 码长无效")
                if (length > 0) {
                    counts[length] += 1
                    if (length > longest) longest = length
                }
            }
            maxLength = longest
            if (longest > 0) {
                var left = 1
                for (length in 1..15) {
                    left = (left shl 1) - counts[length]
                    if (left < 0) invalid("压缩数据的 Huffman 码过度订阅")
                }
            }
            var code = 0
            var index = 0
            for (length in 1..15) {
                code = (code + counts[length - 1]) shl 1
                firstCode[length] = code
                firstIndex[length] = index
                index += counts[length]
            }
            symbols = IntArray(index)
            val cursor = firstIndex.copyOf()
            for (symbol in lengths.indices) {
                val length = lengths[symbol]
                if (length > 0) symbols[cursor[length]++] = symbol
            }
        }

        fun decode(reader: BitReader): Int {
            if (maxLength == 0) invalid("压缩数据缺少 Huffman 编码表")
            var code = 0
            for (length in 1..maxLength) {
                code = (code shl 1) or reader.bit()
                val count = counts[length]
                if (count > 0) {
                    val offset = code - firstCode[length]
                    if (offset in 0 until count) return symbols[firstIndex[length] + offset]
                }
            }
            invalid("压缩数据的 Huffman 编码无效")
        }
    }

    private class OutputBuffer(private val limit: Int, initialCapacity: Int) {
        var bytes: ByteArray = ByteArray(initialCapacity.coerceIn(1, limit.coerceAtLeast(1)))
            private set
        var size: Int = 0
            private set

        private fun ensure(extra: Int) {
            if (extra < 0 || size.toLong() + extra > limit) {
                tooLarge("压缩数据解压后超过 $limit 字节")
            }
            val needed = size + extra
            if (needed <= bytes.size) return
            var next = bytes.size
            while (next < needed) next = minOf(limit, maxOf(next + 1, next * 2))
            bytes = bytes.copyOf(next)
        }

        fun append(byte: Int) {
            ensure(1)
            bytes[size++] = byte.toByte()
        }

        fun appendSlice(source: ByteArray, length: Int) {
            ensure(length)
            source.copyInto(bytes, destinationOffset = size, startIndex = 0, endIndex = length)
            size += length
        }

        fun copyBack(distance: Int, length: Int) {
            if (distance <= 0 || distance > size) invalid("压缩数据的回溯距离越界")
            ensure(length)
            var source = size - distance
            val end = size + length
            while (size < end) {
                bytes[size++] = bytes[source++]
            }
        }

        fun toByteArray(): ByteArray = bytes.copyOf(size)
    }

    private fun inflateRaw(input: ByteArray, expectedSize: Long, limit: Int): ByteArray {
        val reader = BitReader(input)
        val maxOutput = minOf(limit.toLong(), MAX_XML_BYTES.toLong()).toInt()
        val initial = minOf(maxOutput.toLong(), maxOf(64L, expectedSize)).toInt()
        val output = OutputBuffer(maxOutput, initial)
        do {
            val finalBlock = reader.bit() == 1
            when (reader.bits(2)) {
                0 -> inflateStored(reader, output)
                1 -> inflateFixed(reader, output)
                2 -> inflateDynamic(reader, output)
                else -> invalid("压缩数据使用了保留的块类型")
            }
        } while (!finalBlock)
        return output.toByteArray()
    }

    private fun inflateStored(reader: BitReader, output: OutputBuffer) {
        reader.alignToByte()
        val length = reader.byte() or (reader.byte() shl 8)
        val complement = reader.byte() or (reader.byte() shl 8)
        if (length xor complement != 0xFFFF) invalid("未压缩块的长度校验失败")
        if (length > MAX_XML_BYTES) tooLarge("压缩数据解压后超过 $MAX_XML_BYTES 字节")
        val block = ByteArray(length) { reader.byte().toByte() }
        output.appendSlice(block, length)
    }

    private fun inflateFixed(reader: BitReader, output: OutputBuffer) {
        inflateHuffman(
            reader,
            output,
            Huffman(fixedLiteralLengths()),
            Huffman(fixedDistanceLengths()),
        )
    }

    private fun fixedLiteralLengths(): IntArray = IntArray(288) { symbol ->
        when (symbol) {
            in 0..143 -> 8
            in 144..255 -> 9
            in 256..279 -> 7
            else -> 8
        }
    }

    private fun fixedDistanceLengths(): IntArray = IntArray(32) { 5 }

    private fun inflateDynamic(reader: BitReader, output: OutputBuffer) {
        val literalCount = reader.bits(5) + 257
        val distanceCount = reader.bits(5) + 1
        val codeLengthCount = reader.bits(4) + 4
        if (literalCount > 286 || distanceCount > 32) {
            invalid("压缩数据的动态编码表过大")
        }
        val codeLengths = IntArray(19)
        for (index in 0 until codeLengthCount) {
            codeLengths[CODE_LENGTH_ORDER[index]] = reader.bits(3)
        }
        val codeLengthTree = Huffman(codeLengths)
        val lengths = IntArray(literalCount + distanceCount)
        var index = 0
        while (index < lengths.size) {
            when (val symbol = codeLengthTree.decode(reader)) {
                in 0..15 -> lengths[index++] = symbol
                16 -> {
                    if (index == 0) invalid("压缩数据的重复码长没有前一项")
                    val repeat = 3 + reader.bits(2)
                    val previous = lengths[index - 1]
                    if (index + repeat > lengths.size) invalid("压缩数据的码长表越界")
                    repeat(repeat) { lengths[index++] = previous }
                }
                17 -> {
                    val repeat = 3 + reader.bits(3)
                    if (index + repeat > lengths.size) invalid("压缩数据的码长表越界")
                    repeat(repeat) { lengths[index++] = 0 }
                }
                18 -> {
                    val repeat = 11 + reader.bits(7)
                    if (index + repeat > lengths.size) invalid("压缩数据的码长表越界")
                    repeat(repeat) { lengths[index++] = 0 }
                }
                else -> invalid("压缩数据的码长符号无效")
            }
        }
        if (lengths[256] == 0) invalid("压缩数据缺少块结束符")
        val literalTree = Huffman(lengths.copyOfRange(0, literalCount))
        val distanceTree = Huffman(lengths.copyOfRange(literalCount, lengths.size))
        inflateHuffman(reader, output, literalTree, distanceTree)
    }

    private fun inflateHuffman(
        reader: BitReader,
        output: OutputBuffer,
        literalTree: Huffman,
        distanceTree: Huffman,
    ) {
        while (true) {
            when (val symbol = literalTree.decode(reader)) {
                in 0..255 -> output.append(symbol)
                256 -> return
                in 257..285 -> {
                    val lengthIndex = symbol - 257
                    val length = LENGTH_BASE[lengthIndex] + reader.bits(LENGTH_EXTRA[lengthIndex])
                    val distanceSymbol = distanceTree.decode(reader)
                    if (distanceSymbol !in DISTANCE_BASE.indices) {
                        invalid("压缩数据的距离符号无效")
                    }
                    val distance = DISTANCE_BASE[distanceSymbol] +
                        reader.bits(DISTANCE_EXTRA[distanceSymbol])
                    output.copyBack(distance, length)
                }
                else -> invalid("压缩数据的长度符号无效")
            }
        }
    }

    private val CRC32_TABLE: IntArray = IntArray(256) { value ->
        var crc = value
        repeat(8) {
            crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1
        }
        crc
    }

    private fun crc32(bytes: ByteArray): Long {
        var crc = -1
        for (byte in bytes) {
            crc = CRC32_TABLE[(crc xor (byte.toInt() and 0xFF)) and 0xFF] xor (crc ushr 8)
        }
        return (crc xor -1).toLong() and 0xFFFFFFFFL
    }

    private fun invalid(detail: String): Nothing =
        throw ParseException(ParseErrorCode.INVALID_FORMAT, "压缩乐谱（.mxl）：$detail")

    private fun tooLarge(detail: String): Nothing =
        throw ParseException(ParseErrorCode.TOO_LARGE, "压缩乐谱（.mxl）：$detail")

    private fun unsupported(detail: String): Nothing =
        throw ParseException(ParseErrorCode.UNSUPPORTED_FORMAT, "压缩乐谱（.mxl）：$detail")

    private fun u16(bytes: ByteArray, offset: Int): Int {
        if (offset < 0 || offset + 2 > bytes.size) invalid("ZIP 头被截断")
        return u16Unchecked(bytes, offset)
    }

    private fun u32(bytes: ByteArray, offset: Int): Long {
        if (offset < 0 || offset + 4 > bytes.size) invalid("ZIP 头被截断")
        return u32Unchecked(bytes, offset)
    }

    private fun u16Unchecked(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32Unchecked(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toInt() and 0xFF).toLong() or
            ((bytes[offset + 1].toInt() and 0xFF).toLong() shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF).toLong() shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF).toLong() shl 24)
}
