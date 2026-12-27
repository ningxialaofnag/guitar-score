package com.guitarscore.core.musicxml

import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException
import com.guitarscore.contract.ScoreFormat
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalEncodingApi::class)
class MusicXmlMxlTest {

    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1"><measure number="1">
            <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
            <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
          </measure></part>
        </score-partwise>
    """.trimIndent()

    private fun container(path: String = "scores/study.musicxml") =
        """<?xml version="1.0" encoding="UTF-8"?><container><rootfiles><rootfile full-path="$path" media-type="application/vnd.recordare.musicxml+xml"/></rootfiles></container>"""
            .encodeToByteArray()

    @Test
    fun deflated_mxl_is_unwrapped_and_parses_to_the_same_score_as_its_root_xml() {
        val archive = Base64.decode(REAL_DEFLATED_MXL)
        val rootXml = MusicXmlMxl.unwrap(archive)
        assertTrue(rootXml.decodeToString().contains("<score-partwise"))
        val fromArchive = MusicXmlScoreParser().parse(archive, ScoreFormat.MUSICXML)
        val fromXml = MusicXmlScoreParser().parse(rootXml, ScoreFormat.MUSICXML)
        assertEquals(fromXml.score_id, fromArchive.score_id)
        assertEquals(fromXml.measures.size, fromArchive.measures.size)
        assertEquals(16, fromArchive.measures.size)
        assertTrue(fromArchive.meta.title.orEmpty().isNotBlank())
    }

    @Test
    fun stored_zip_with_nested_root_and_directory_entries_is_accepted() {
        val archive = zipStoredForTest(
            listOf(
                "META-INF/" to ByteArray(0),
                "META-INF/container.xml" to container(),
                "scores/" to ByteArray(0),
                "scores/study.musicxml" to xml.encodeToByteArray(),
            ),
        )
        assertContentEquals(xml.encodeToByteArray(), MusicXmlMxl.unwrap(archive))
        val score = MusicXmlScoreParser().parse(archive, ScoreFormat.MUSICXML)
        assertEquals(1, score.measures.size)
    }

    @Test
    fun plain_xml_passes_through_unchanged() {
        val plain = xml.encodeToByteArray()
        assertContentEquals(plain, MusicXmlMxl.unwrapIfNeeded(plain))
    }

    @Test
    fun archive_without_container_manifest_is_rejected() {
        val archive = zipStoredForTest(listOf("score.musicxml" to xml.encodeToByteArray()))
        val error = assertFailsWith<ParseException> { MusicXmlMxl.unwrap(archive) }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
        assertTrue(error.message.orEmpty().contains("container.xml"))
    }

    @Test
    fun declared_root_must_exist_in_the_archive() {
        val archive = zipStoredForTest(
            listOf(
                "META-INF/container.xml" to container("scores/missing.musicxml"),
                "scores/study.musicxml" to xml.encodeToByteArray(),
            ),
        )
        val error = assertFailsWith<ParseException> { MusicXmlMxl.unwrap(archive) }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
        assertTrue(error.message.orEmpty().contains("找不到声明的根乐谱"))
    }

    @Test
    fun traversal_entry_is_rejected_even_when_it_is_not_the_root() {
        val archive = zipStoredForTest(
            listOf(
                "META-INF/container.xml" to container(),
                "scores/study.musicxml" to xml.encodeToByteArray(),
                "../escape.xml" to "<x/>".encodeToByteArray(),
            ),
        )
        val error = assertFailsWith<ParseException> { MusicXmlMxl.unwrap(archive) }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
        assertTrue(error.message.orEmpty().contains("不安全的条目路径"))
    }

    @Test
    fun manifest_root_path_cannot_escape_or_be_absolute() {
        for (path in listOf("../study.musicxml", "/scores/study.musicxml", "C:/study.musicxml")) {
            val archive = zipStoredForTest(
                listOf(
                    "META-INF/container.xml" to container(path),
                    "scores/study.musicxml" to xml.encodeToByteArray(),
                ),
            )
            val error = assertFailsWith<ParseException>(path) { MusicXmlMxl.unwrap(archive) }
            assertEquals(ParseErrorCode.INVALID_FORMAT, error.code, path)
        }
    }

    @Test
    fun crc_mismatch_is_rejected_instead_of_returning_corrupt_xml() {
        val archive = zipStoredForTest(
            listOf(
                "META-INF/container.xml" to container(),
                "scores/study.musicxml" to xml.encodeToByteArray(),
            ),
        )
        val marker = "<score-partwise".encodeToByteArray()
        val at = indexOfBytes(archive, marker, start = 1)
        assertTrue(at > 0)
        archive[at + 1] = 'X'.code.toByte()
        val error = assertFailsWith<ParseException> { MusicXmlMxl.unwrap(archive) }
        assertEquals(ParseErrorCode.INVALID_FORMAT, error.code)
        assertTrue(error.message.orEmpty().contains("校验和"), error.message)
    }

    @Test
    fun unsupported_zip_compression_method_is_reported_as_unsupported_format() {
        val archive = zipStoredForTest(
            listOf(
                "META-INF/container.xml" to container(),
                "scores/study.musicxml" to xml.encodeToByteArray(),
            ),
        )
        // 中央目录签名前的本地文件头 method 在 +8，中央目录条目的 method 在 +10。
        archive[8] = 12; archive[9] = 0
        val central = indexOfBytes(archive, byteArrayOf(0x50, 0x4b, 0x01, 0x02))
        assertTrue(central > 0)
        archive[central + 10] = 12; archive[central + 11] = 0
        val error = assertFailsWith<ParseException> { MusicXmlMxl.unwrap(archive) }
        assertEquals(ParseErrorCode.UNSUPPORTED_FORMAT, error.code)
    }

    @Test
    fun too_many_zip_entries_are_rejected_before_reading_them() {
        val entries = ArrayList<Pair<String, ByteArray>>(MusicXmlMxl.MAX_ENTRIES + 1)
        entries += "META-INF/container.xml" to container()
        entries += "scores/study.musicxml" to xml.encodeToByteArray()
        while (entries.size <= MusicXmlMxl.MAX_ENTRIES) {
            entries += "extra/${entries.size}.txt" to ByteArray(0)
        }
        val error = assertFailsWith<ParseException> { MusicXmlMxl.unwrap(zipStoredForTest(entries)) }
        assertEquals(ParseErrorCode.TOO_LARGE, error.code)
    }

    // 下面这个夹具是 Python zipfile(ZIP_DEFLATED, level=9) 打出的真实压缩谱：
    // 用来覆盖动态 Huffman、回溯复制以及「container 在子目录」的常见布局。
    private val REAL_DEFLATED_MXL =
        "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"
}

// ── 测试用未压缩 ZIP（只用 STORE，便于从源码构造坏容器） ────────────────

internal fun zipStoredForTest(entries: List<Pair<String, ByteArray>>): ByteArray {
    val out = ArrayList<Byte>()
    fun u16(value: Int) {
        out += (value and 0xFF).toByte()
        out += ((value ushr 8) and 0xFF).toByte()
    }
    fun u32(value: Long) {
        out += (value and 0xFF).toByte()
        out += ((value ushr 8) and 0xFF).toByte()
        out += ((value ushr 16) and 0xFF).toByte()
        out += ((value ushr 24) and 0xFF).toByte()
    }
    data class Record(
        val name: ByteArray,
        val data: ByteArray,
        val crc: Long,
        val offset: Int,
    )
    val records = ArrayList<Record>()
    for ((name, data) in entries) {
        val nameBytes = name.encodeToByteArray()
        val crc = testCrc32(data)
        records += Record(nameBytes, data, crc, out.size)
        u32(0x04034b50L)
        u16(20); u16(0); u16(0); u16(0); u16(0)
        u32(crc); u32(data.size.toLong()); u32(data.size.toLong())
        u16(nameBytes.size); u16(0)
        nameBytes.forEach { out += it }
        data.forEach { out += it }
    }
    val centralOffset = out.size
    for (record in records) {
        u32(0x02014b50L)
        u16(20); u16(20); u16(0); u16(0); u16(0); u16(0)
        u32(record.crc); u32(record.data.size.toLong()); u32(record.data.size.toLong())
        u16(record.name.size); u16(0); u16(0); u16(0); u16(0)
        u32(0); u32(record.offset.toLong())
        record.name.forEach { out += it }
    }
    val centralSize = out.size - centralOffset
    u32(0x06054b50L)
    u16(0); u16(0); u16(records.size); u16(records.size)
    u32(centralSize.toLong()); u32(centralOffset.toLong()); u16(0)
    return out.toByteArray()
}

private fun testCrc32(bytes: ByteArray): Long {
    var crc = -1
    for (byte in bytes) {
        var value = (crc xor (byte.toInt() and 0xFF)) and 0xFF
        repeat(8) {
            value = if ((value and 1) != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1
        }
        crc = (crc ushr 8) xor value
    }
    return (crc xor -1).toLong() and 0xFFFFFFFFL
}

private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int = 0): Int {
    outer@ for (index in start..haystack.size - needle.size) {
        for (offset in needle.indices) {
            if (haystack[index + offset] != needle[offset]) continue@outer
        }
        return index
    }
    return -1
}
