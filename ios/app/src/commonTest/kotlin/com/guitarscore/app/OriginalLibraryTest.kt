package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemoryOriginalStore : OriginalScoreStore {
    private val files = LinkedHashMap<String, Pair<String, ByteArray>>()
    private var links = emptyMap<String, String>()
    var readCount: Int = 0

    override fun list(): List<OriginalFileRef> =
        files.map { (id, value) -> OriginalFileRef(id, value.first) }

    override fun read(id: String): ByteArray? {
        readCount++
        return files[id]?.second
    }

    override fun write(id: String, name: String, bytes: ByteArray): Boolean {
        files[id] = name to bytes
        return true
    }

    override fun delete(id: String): Boolean {
        files.remove(id)
        return true
    }

    override fun readLinks(): Map<String, String> = links

    override fun writeLinks(links: Map<String, String>): Boolean {
        this.links = links
        return true
    }
}

class OriginalLibraryTest {

    @Test
    fun importNamesStorageAndIsIdempotentByContent() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val bytes = "not-a-real-pdf-but-preview".encodeToByteArray()
        val first = library.import("Scanned Score (1).png", bytes)
        val second = library.import("Scanned Score (1).png", bytes)
        assertEquals(first.id, second.id)
        assertEquals(1, library.entries().size)
        val entry = library.entries().single()
        assertEquals("Scanned Score (1).png", entry.name)
        assertEquals("图片", entry.kind)
        assertEquals(1, entry.pageCount)
        assertEquals("Scanned Score (1).png", originalNameFromStoredName(originalStorageFileName(entry.id, entry.name)))
        assertEquals(entry.id, originalIdFromStoredName(originalStorageFileName(entry.id, entry.name)))
    }

    @Test
    fun pdfNameIsClassifiedAsPdf() {
        val library = OriginalLibrary(MemoryOriginalStore())
        val entry = library.import("book.PDF", byteArrayOf(1, 2, 3))
        assertEquals("PDF", entry.kind)
    }

    @Test
    fun sourceLinkIsListedAndDeletedWithOriginal() {
        val library = OriginalLibrary(MemoryOriginalStore())
        val entry = library.import("scan.jpg", byteArrayOf(9, 8, 7))
        assertNull(entry.linkedScoreId)
        assertTrue(library.link(entry.id, "mx-score-1"))
        assertEquals("mx-score-1", library.entry(entry.id)?.linkedScoreId)
        assertEquals("mx-score-1", library.linkedScore(entry.id))
        assertTrue(library.delete(entry.id))
        assertNull(library.entry(entry.id))
        assertNull(library.linkedScore(entry.id))
        assertNull(library.readBytes(entry.id))
    }

    @Test
    fun sourceLinksAreRecordedPerPageAndDoNotOverwriteEachOther() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val entry = library.import("book.pdf", byteArrayOf(1, 2, 3))

        assertTrue(library.link(entry.id, "mx-first", 0))
        assertTrue(library.link(entry.id, "mx-third", 2))

        val listed = library.entry(entry.id)!!
        assertEquals("mx-first", listed.linkedScoreForPage(0))
        assertEquals("mx-third", listed.linkedScoreForPage(2))
        assertNull(listed.linkedScoreForPage(1))
        assertEquals("mx-first", listed.linkedScoreId, "兼容字段继续指向首个/第 1 页链接")
        assertEquals(0, listed.pageOfScore("mx-first"))
        assertEquals(2, listed.pageOfScore("mx-third"))
        assertEquals(setOf("mx-first", "mx-third"), listed.linkedScoreIds)

        // 链接表仍是同一套 TSV；页 0 用旧键，其余页用 原谱id#页码 复合键。
        assertEquals("mx-first", library.allLinks()[entry.id])
        assertEquals("mx-third", library.allLinks()["${entry.id}#2"])
        assertEquals(entry.id to 2, parseOriginalLinkKey("${entry.id}#2"))
        assertEquals(entry.id to 0, parseOriginalLinkKey(entry.id))
        assertNull(parseOriginalLinkKey("${entry.id}#0"))
        assertNull(parseOriginalLinkKey("../bad#2"))

        assertEquals(1, library.unlinkScore("mx-first"))
        assertNull(library.entry(entry.id)?.linkedScoreForPage(0))
        assertEquals("mx-third", library.entry(entry.id)?.linkedScoreForPage(2))
        assertEquals("mx-third", library.entry(entry.id)?.linkedScoreId)
    }

    @Test
    fun deletingOriginalRemovesAllPageLinks() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val entry = library.import("book.pdf", byteArrayOf(1, 2, 3))
        assertTrue(library.link(entry.id, "mx-first", 0))
        assertTrue(library.link(entry.id, "mx-third", 2))
        assertTrue(library.delete(entry.id))
        assertTrue(store.readLinks().isEmpty(), "删除原谱时应清掉它的全部按页链接")
    }

    @Test
    fun emptyFileIsRejectedAndMissingReadIsNull() {
        val library = OriginalLibrary(MemoryOriginalStore())
        val rejected = runCatching { library.import("empty.png", ByteArray(0)) }
        assertTrue(rejected.isFailure)
        assertNull(library.entry("does-not-exist"))
        assertFalse(library.entries().isNotEmpty())
    }

    @Test
    fun unlinkScoreRemovesEveryLinkToThatScoreOnly() {
        val library = OriginalLibrary(MemoryOriginalStore())
        val first = library.import("first.png", byteArrayOf(1))
        val second = library.import("second.png", byteArrayOf(2))
        val third = library.import("third.png", byteArrayOf(3))
        assertTrue(library.link(first.id, "mx-score-1"))
        assertTrue(library.link(second.id, "mx-score-1"))
        assertTrue(library.link(third.id, "mx-score-2"))

        assertEquals(2, library.unlinkScore("mx-score-1"))
        assertNull(library.entry(first.id)?.linkedScoreId)
        assertNull(library.entry(second.id)?.linkedScoreId)
        assertEquals("mx-score-2", library.entry(third.id)?.linkedScoreId)
        assertEquals(0, library.unlinkScore("mx-score-1"))
    }

    @Test
    fun linkRejectsIdsThatCouldBreakTheTsvFile() {
        val library = OriginalLibrary(MemoryOriginalStore())
        val entry = library.import("scan.jpg", byteArrayOf(1, 2, 3))
        assertFalse(library.link(entry.id, "mx-1\nother\tvalue"))
        assertFalse(library.link(entry.id, "../escaped"))
        assertFalse(library.link("bad\tid", "mx-1"))
        assertNull(library.entry(entry.id)?.linkedScoreId)
    }

    @Test
    fun longChineseFileNameIsTruncatedByUtf8BytesAndKeepsPdfSuffix() {
        val id = "0123456789abcdef"
        val stored = originalStorageFileName(id, "长".repeat(100) + ".pdf")
        assertTrue(stored.encodeToByteArray().size <= 255)
        assertTrue(stored.endsWith(".pdf"))
        assertEquals(id, originalIdFromStoredName(stored))
        assertEquals(stored.substringAfter("__"), originalNameFromStoredName(stored))
    }

    @Test
    fun chinesePunctuationIsKeptButPathAndControlCharactersAreNeutralized() {
        val id = "0123456789abcdef"
        val readable = originalStorageFileName(id, "拉格玛（扫描）《第一版》—校对·终稿.pdf")
        assertEquals("拉格玛（扫描）《第一版》—校对·终稿.pdf", originalNameFromStoredName(readable))

        val unsafe = originalNameFromStoredName(
            originalStorageFileName(id, "../坏/文件\\名:<>?*|\u0007.pdf"),
        )
        assertFalse(unsafe.contains('/'))
        assertFalse(unsafe.contains('\\'))
        assertFalse(unsafe.any { it.code < 0x20 || it in ":<>?*|" })
        assertTrue(unsafe.endsWith(".pdf"))
    }

    @Test
    fun entriesReuseCachedPageCountsWithoutRereadingEveryOriginal() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val entry = library.import("scan.png", byteArrayOf(1, 2, 3, 4))
        assertEquals(1, entry.pageCount)
        val afterImport = store.readCount

        repeat(3) {
            val listed = library.entries().single()
            assertEquals(1, listed.pageCount)
            assertEquals(entry.id, listed.id)
        }
        assertEquals(afterImport, store.readCount, "P2-12：缓存命中后列条目不应再读整份原谱")

        // 删除后同 id+文件名再次导入必须重新预热，不能沿用旧缓存。
        assertTrue(library.delete(entry.id))
        val again = library.import("scan.png", byteArrayOf(1, 2, 3, 4))
        assertEquals(1, again.pageCount)
        assertEquals(entry.id, again.id)
    }

    @Test
    fun renameKeepsIdentityBytesPagesAndLinks() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val originalBytes = byteArrayOf(1, 2, 3, 4, 5)
        val entry = library.import("photo-1712345678000.jpg", originalBytes)
        assertTrue(library.link(entry.id, "mx-score-1", 0))
        assertTrue(library.link(entry.id, "mx-score-1", 2))

        val renamed = library.rename(entry.id, "  夜曲   扫描 ")
        assertNotNull(renamed)
        assertEquals(entry.id, renamed.id)
        assertEquals("夜曲 扫描.jpg", renamed.name)
        assertEquals("图片", renamed.kind)
        assertEquals(entry.pageCount, renamed.pageCount)
        assertTrue(originalBytes.contentEquals(store.read(entry.id)))
        assertEquals("mx-score-1", renamed.linkedScoreForPage(0))
        assertEquals("mx-score-1", renamed.linkedScoreForPage(2))
        assertEquals(listOf("夜曲 扫描.jpg"), library.entries().map { it.name })
        assertEquals("夜曲 扫描", originalDisplayTitle(library.entries().single().name))
    }

    @Test
    fun renameKeepsTheOriginalSuffixAndDoesNotRewriteThePlaceholderUnchanged() {
        assertEquals("新谱.PDF", renamedOriginalFileName("book.PDF", "新谱"))
        assertEquals("新谱.PDF", renamedOriginalFileName("book.PDF", "新谱.pdf"))
        assertEquals("book.v2.pdf", renamedOriginalFileName("book.v2.pdf", "book.v2.pdf"))
        assertEquals("book.v2.pdf", renamedOriginalFileName("book.v2.pdf", "book.v2"))
        assertEquals("photo-123.jpg", renamedOriginalFileName("photo-123.jpg", "相册照片"))
        assertNull(renamedOriginalFileName("scan.jpg", "   "))
        assertNull(renamedOriginalFileName("scan.jpg", ".jpg"))
        assertEquals("无后缀", renamedOriginalFileName("noext", "无后缀"))
    }

    @Test
    fun renameRejectsBlankWithoutChangingTheOriginal() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val entry = library.import("photo-42.png", byteArrayOf(7, 8, 9))
        assertNull(library.rename(entry.id, "   "))
        assertNull(library.rename("missing-id", "新名称"))
        assertEquals("photo-42.png", library.entry(entry.id)?.name)
        assertTrue(store.read(entry.id)!!.contentEquals(byteArrayOf(7, 8, 9)))
    }

    @Test
    fun rewritingPagesReplacesContentMigratesLinksAndKeepsTheName() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val old = library.import("扫描原谱 1.pdf", byteArrayOf(1, 2, 3, 4))
        assertTrue(library.link(old.id, "mx-first", 0))
        val newBytes = byteArrayOf(9, 8, 7, 6, 5)

        val result = library.rewritePages(old.id, newBytes, initialOriginalPagePlacements(1))

        assertTrue(result is OriginalPageRewriteResult.Saved, "重写应返回新原谱")
        val saved = (result as OriginalPageRewriteResult.Saved).entry
        assertTrue(saved.id != old.id, "页面字节改变后内容 id 跟着变")
        assertEquals("扫描原谱 1.pdf", saved.name)
        assertEquals("PDF", saved.kind)
        assertEquals(1, saved.pageCount)
        assertNull(library.entry(old.id), "旧内容不能继续留成重复卡")
        assertTrue(store.read(saved.id)!!.contentEquals(newBytes))
        assertEquals("mx-first", saved.linkedScoreForPage(0))
        assertEquals(mapOf(saved.id to "mx-first"), library.allLinks())
    }

    @Test
    fun rewritingIntoAnExistingOriginalIsRefusedAndLeavesEverythingIntact() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val first = library.import("A.pdf", byteArrayOf(1, 2, 3))
        val second = library.import("B.pdf", byteArrayOf(4, 5, 6))
        assertTrue(library.link(first.id, "mx-first", 0))

        val result = library.rewritePages(first.id, byteArrayOf(4, 5, 6), initialOriginalPagePlacements(1))

        assertTrue(result is OriginalPageRewriteResult.Failed)
        assertTrue(result.message.contains("B.pdf"))
        assertEquals("A.pdf", library.entry(first.id)?.name)
        assertEquals(2, library.entries().size)
        assertEquals("mx-first", library.entry(first.id)?.linkedScoreForPage(0))
        assertTrue(store.read(first.id)!!.contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(store.read(second.id)!!.contentEquals(byteArrayOf(4, 5, 6)))
        assertEquals(mapOf(first.id to "mx-first"), library.allLinks())
    }

    @Test
    fun rewritingWithTheSameBytesIsAQuietNoOp() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val entry = library.import("A.pdf", byteArrayOf(1, 2, 3))
        assertTrue(library.link(entry.id, "mx-first", 0))

        val result = library.rewritePages(entry.id, byteArrayOf(1, 2, 3), initialOriginalPagePlacements(1))

        assertTrue(result is OriginalPageRewriteResult.Unchanged)
        assertEquals(entry.id, library.entry(entry.id)?.id)
        assertEquals(entry.name, library.entry(entry.id)?.name)
        assertEquals("mx-first", library.linkedScore(entry.id))
        assertEquals(1, library.entries().size)
    }

    @Test
    fun rewritingWithAddedPhotoSourcesUsesTheWorkingPageCount() {
        val store = MemoryOriginalStore()
        val library = OriginalLibrary(store)
        val old = library.import("扫描原谱 1.pdf", byteArrayOf(1, 2, 3, 4))
        val pages = listOf(OriginalPagePlacement(0), OriginalPagePlacement(1))

        val rejected = library.rewritePages(old.id, byteArrayOf(9, 8, 7, 6, 5), pages)
        assertTrue(rejected is OriginalPageRewriteResult.Failed, "未给工作页数时，多出来的来源页仍应被拒绝")
        assertTrue(store.read(old.id)!!.contentEquals(byteArrayOf(1, 2, 3, 4)))

        val accepted = library.rewritePages(old.id, byteArrayOf(9, 8, 7, 6, 5), pages, sourcePageCount = 2)
        assertTrue(accepted is OriginalPageRewriteResult.Saved)
        val saved = (accepted as OriginalPageRewriteResult.Saved).entry
        assertEquals("扫描原谱 1.pdf", saved.name)
        assertEquals(1, library.entries().size)
        assertTrue(store.read(saved.id)!!.contentEquals(byteArrayOf(9, 8, 7, 6, 5)))
        assertNull(library.entry(old.id))
    }
}
