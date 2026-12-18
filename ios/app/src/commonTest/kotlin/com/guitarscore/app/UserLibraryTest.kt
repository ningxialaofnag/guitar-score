package com.guitarscore.app

import com.guitarscore.contract.ParseException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 内存版存储：语义与 iOS 实现一致（list/read/write/delete/takePendingImports）。 */
private class MemoryStore(
    val files: MutableMap<String, ByteArray> = linkedMapOf(),
    var pending: MutableList<ByteArray> = mutableListOf(),
) : UserScoreStore {
    override fun list(): List<String> = files.keys.sorted()
    override fun read(id: String): ByteArray? = files[id]
    override fun write(id: String, bytes: ByteArray): Boolean {
        files[id] = bytes.copyOf()
        return true
    }
    override fun delete(id: String): Boolean {
        files.remove(id)
        return true
    }
    override fun takePendingImports(): List<ByteArray> {
        val out = pending.toList()
        pending.clear()
        return out
    }
}

class UserLibraryTest {

    private fun bundledBytes(index: Int = 0): ByteArray {
        val entry = BundledLibrary.entries[index]
        return readBundledAsset(BundledLibrary.assetPath(entry))!!
    }

    private fun withScoreId(bytes: ByteArray, id: String): ByteArray =
        bytes.decodeToString().replace(
            "</encoding>",
            "</encoding><miscellaneous>" +
                "<miscellaneous-field name=\"guitarscore.score_id\">$id</miscellaneous-field>" +
                "</miscellaneous>",
        ).encodeToByteArray()

    @Test
    fun import_parses_metadata_from_musicxml_and_lists_it() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        val imported = library.importScore(bundledBytes(0))
        assertTrue(imported.id.startsWith("mx-"), "用户曲目 id 应是内容哈希 score_id：${imported.id}")
        assertEquals(LibrarySource.USER, imported.source)
        assertTrue(imported.title.isNotBlank(), "标题应从 MusicXML 元数据解析出来")
        assertTrue(imported.composer.isNotBlank())
        assertTrue(imported.summary.contains("16 小节"), imported.summary)
        assertEquals(listOf(imported.id), library.entries().map { it.id })
        // 存的是原始字节，逐字节一致（ADR-006：原始 MusicXML 即单曲文件）
        assertTrue(bundledBytes(0).contentEquals(store.files.getValue(imported.id)))
    }

    @Test
    fun photo_filename_title_becomes_readable_default() {
        // 相册选择器给的是 photo-<时间戳>.png；识别把这个文件名写进了曲名，曲库不能这样显示。
        val bytes = bundledBytes(0).decodeToString()
            .replace("Estudio en Do mayor (Op. 60 No. 1)", "photo-1797470843212")
            .encodeToByteArray()
        val imported = UserLibrary(MemoryStore()).importScore(bytes)
        assertEquals("识别乐谱", imported.title)
    }

    @Test
    fun reimporting_same_bytes_is_idempotent() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        val first = library.importScore(bundledBytes(0))
        val second = library.importScore(bundledBytes(0))
        assertEquals(first.id, second.id, "同一文件重复导入必须得到同一 score_id")
        assertEquals(1, store.files.size)
        assertEquals(1, library.entries().size)
    }

    @Test
    fun score_ids_that_differ_only_by_case_are_rejected_before_overwrite() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        val first = library.importScore(withScoreId(bundledBytes(0), "CaseScore-1"))
        assertEquals("CaseScore-1", first.id)
        val rejected = runCatching {
            library.importScore(withScoreId(bundledBytes(1), "casescore-1"))
        }
        assertTrue(rejected.isFailure, "R-2：只差大小写的 score_id 不能在大小写不敏感文件系统上共存")
        assertTrue(rejected.exceptionOrNull()?.message?.contains("大小写") == true)
        assertEquals(setOf("CaseScore-1"), store.files.keys, "被拒绝的导入不能覆盖已有曲目")
        assertEquals(1, library.entries().size)
    }

    @Test
    fun malformed_musicxml_is_rejected_and_does_not_enter_the_library() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        assertFailsWith<ParseException> { library.importScore("这不是 MusicXML".encodeToByteArray()) }
        assertTrue(store.files.isEmpty())
        assertTrue(library.entries().isEmpty())
    }

    @Test
    fun mxl_import_is_unpacked_to_its_root_xml_and_keeps_the_same_score_id() {
        val root = bundledBytes(0)
        val mxl = zipStoredForTest(
            listOf(
                "META-INF/container.xml" to
                    """<?xml version="1.0" encoding="UTF-8"?><container><rootfiles><rootfile full-path="scores/imported.musicxml" media-type="application/vnd.recordare.musicxml+xml"/></rootfiles></container>"""
                        .encodeToByteArray(),
                "scores/imported.musicxml" to root,
            ),
        )
        val store = MemoryStore()
        val fromMxl = UserLibrary(store).importScore(mxl)
        val fromPlain = UserLibrary(MemoryStore()).importScore(root)
        assertEquals(fromPlain.id, fromMxl.id, "压缩与未压缩的同一首应得到同一个内容哈希")
        assertContentEquals(root, store.files.getValue(fromMxl.id), "曲库里应存解包后的标准 MusicXML")
        assertEquals(listOf(fromMxl.id), UserLibrary(store).entries().map { it.id })
    }

    @Test
    fun broken_mxl_is_rejected_before_any_write() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        val archive = zipStoredForTest(listOf("scores/study.musicxml" to bundledBytes(0)))
        assertFailsWith<ParseException> { library.importScore(archive) }
        assertTrue(store.files.isEmpty(), "缺少 container.xml 的压缩包不能留下半成品")
    }

    @Test
    fun score_id_path_traversal_is_rejected_before_any_write() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        val source = bundledBytes(0).decodeToString()
        val evil = source.replace(
            "</encoding>",
            "</encoding><miscellaneous>" +
                "<miscellaneous-field name=\"guitarscore.score_id\">../Library/evil</miscellaneous-field>" +
                "</miscellaneous>",
        )
        assertFailsWith<IllegalArgumentException> {
            library.importScore(evil.encodeToByteArray())
        }
        assertTrue(store.files.isEmpty(), "被拒绝的 score_id 不应写入任何文件")
        assertTrue(library.entries().isEmpty())
    }

    @Test
    fun corrupt_stored_file_is_skipped_not_fatal() {
        val store = MemoryStore()
        val good = UserLibrary(store).importScore(bundledBytes(0))
        store.files["mx-broken"] = "坏了".encodeToByteArray()
        assertEquals(listOf(good.id), UserLibrary(store).entries().map { it.id })
    }

    @Test
    fun delete_removes_user_score_from_storage() {
        val store = MemoryStore()
        val library = UserLibrary(store)
        val imported = library.importScore(bundledBytes(1))
        assertTrue(library.delete(imported.id))
        assertTrue(store.files.isEmpty())
        assertTrue(library.entries().isEmpty())
    }

    @Test
    fun entries_are_rescanned_from_storage_so_a_new_instance_sees_them() {
        val store = MemoryStore()
        UserLibrary(store).importScore(bundledBytes(0))
        val reopened = UserLibrary(store)
        assertEquals(1, reopened.entries().size)
        assertNotNull(reopened.readBytes(reopened.entries().first()))
    }

    @Test
    fun adopt_pending_imports_moves_inbox_files_into_library_and_skips_bad_ones() {
        val store = MemoryStore(pending = mutableListOf(bundledBytes(0), "坏文件".encodeToByteArray()))
        val library = UserLibrary(store)
        assertEquals(1, library.adoptPendingImports())
        assertEquals(1, library.entries().size)
        assertTrue(store.pending.isEmpty(), "暂存区应被取空")
    }

    @Test
    fun read_bytes_dispatches_by_source_and_missing_user_score_is_null() {
        val library = UserLibrary(MemoryStore())
        assertNotNull(library.readBytes(BundledLibrary.entries.first()))
        assertNull(library.readBytes(LibraryEntry("no-such", "x", "y", "z", LibrarySource.USER)))
    }
}
