package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationStore
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class DeletionUserStore : UserScoreStore {
    private val files = LinkedHashMap<String, ByteArray>()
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
}

private class DeletionOriginalStore : OriginalScoreStore {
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

private class DeletionAnnotationStore : AnnotationStore {
    private val docs = LinkedHashMap<String, AnnotationDocument>()
    override fun listIds(): List<String> = docs.keys.sorted()
    override fun load(scoreId: String): AnnotationDocument? = docs[scoreId]
    override fun save(doc: AnnotationDocument): Boolean {
        docs[doc.scoreId] = doc
        return true
    }
    override fun clear(scoreId: String): Boolean {
        docs.remove(scoreId)
        return true
    }
}

class LibraryDeletionTest {

    @Test
    fun deleteScoreRemovesAnnotationsAndSourceLinksButKeepsTheOriginal() {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        val library = UserLibrary(DeletionUserStore())
        val imported = library.importScore(bytes)
        val originals = OriginalLibrary(DeletionOriginalStore())
        val original = originals.import("scan.png", byteArrayOf(1, 2, 3))
        assertTrue(originals.link(original.id, imported.id))
        val annotations = DeletionAnnotationStore()
        assertTrue(annotations.save(AnnotationDocument(imported.id)))

        assertTrue(
            deleteScoreAndDependents(
                scoreId = imported.id,
                library = library,
                originalLibrary = originals,
                annotationStore = annotations,
            ),
        )
        assertTrue(library.entries().isEmpty())
        assertNull(annotations.load(imported.id))
        assertNull(originals.entry(original.id)?.linkedScoreId)
        assertNotNull(originals.entry(original.id), "原乐谱归档不随指法谱删除")
    }
}
