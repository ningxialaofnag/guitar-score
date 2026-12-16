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

    override fun list(): List<OriginalFileRef> =
        files.map { (id, value) -> OriginalFileRef(id, value.first) }

    override fun read(id: String): ByteArray? = files[id]?.second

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
    fun emptyFileIsRejectedAndMissingReadIsNull() {
        val library = OriginalLibrary(MemoryOriginalStore())
        val rejected = runCatching { library.import("empty.png", ByteArray(0)) }
        assertTrue(rejected.isFailure)
        assertNull(library.entry("does-not-exist"))
        assertFalse(library.entries().isNotEmpty())
    }
}
