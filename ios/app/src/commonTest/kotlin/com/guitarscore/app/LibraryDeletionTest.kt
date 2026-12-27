package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationStore
import com.guitarscore.app.metronome.MetronomeSpec
import com.guitarscore.app.metronome.decodeMetronomeScoreSettings
import com.guitarscore.app.metronome.encodeMetronomeScoreSettings
import kotlin.test.Test
import kotlin.test.assertEquals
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
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(mapOf(imported.id to setOf(0))),
            initialReaderPositions = encodeReaderPositions(mapOf(imported.id to 1)),
            initialReaderZoomPreferences = encodeReaderZoomPreferences(
                mapOf(imported.id to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.5f)),
            ),
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(imported.id to mapOf(1 to ReaderPageScroll(31, 52))),
            ),
            initialMetronomeScoreSettings = encodeMetronomeScoreSettings(
                mapOf(imported.id to MetronomeSpec(bpm = 72, beatsPerBar = 3)),
            ),
        )

        assertTrue(
            deleteScoreAndDependents(
                scoreId = imported.id,
                library = library,
                originalLibrary = originals,
                annotationStore = annotations,
                settings = settings,
            ),
        )
        assertTrue(library.entries().isEmpty())
        assertNull(annotations.load(imported.id))
        assertNull(originals.entry(original.id)?.linkedScoreId)
        assertNotNull(originals.entry(original.id), "原乐谱归档不随指法谱删除")
        assertTrue(decodeReaderBookmarks(settings.loadReaderBookmarks()).isEmpty())
        assertTrue(decodeReaderPositions(settings.loadReaderPositions()).isEmpty())
        assertTrue(decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()).isEmpty())
        assertTrue(decodeReaderScrollPreferences(settings.loadReaderScrollPreferences()).isEmpty())
        assertTrue(decodeMetronomeScoreSettings(settings.loadMetronomeScoreSettings()).isEmpty())
    }

    @Test
    fun deleteScoreClearsOnlyItsOwnStoredTraces() {
        val target = "r59-target"
        val other = "r59-other"
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(
                mapOf(target to setOf(1, 3), other to setOf(0, 2)),
            ),
            initialReaderPositions = encodeReaderPositions(mapOf(target to 4, other to 1)),
            initialReaderZoomPreferences = encodeReaderZoomPreferences(
                mapOf(
                    target to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.5f),
                    other to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
                ),
            ),
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(
                    target to mapOf(1 to ReaderPageScroll(31, 52)),
                    other to mapOf(0 to ReaderPageScroll(7, 8)),
                ),
            ),
            initialMetronomeScoreSettings = encodeMetronomeScoreSettings(
                mapOf(
                    target to MetronomeSpec(bpm = 66, beatsPerBar = 3),
                    other to MetronomeSpec(bpm = 92, beatsPerBar = 4),
                ),
            ),
            initialScoreMetadataOverrides = encodeScoreMetadataOverrides(
                mapOf(
                    target to ScoreMetadataOverride(title = "旧书名", composer = "旧作曲家"),
                    other to ScoreMetadataOverride(title = "另一首"),
                ),
            ),
            initialHalfPageSplits = encodeReaderHalfPageSplits(
                mapOf(target to mapOf(0 to 0.65f), other to mapOf(2 to 0.30f)),
            ),
            initialRecentlyOpened = encodeRecentlyOpened(
                listOf(
                    recentScoreKey(target),
                    recentScoreKey(other),
                    recentOriginalKey("keep-original"),
                ),
            ),
        )

        purgeDeletedScoreTraces(target, settings)

        assertEquals(mapOf(other to setOf(0, 2)), decodeReaderBookmarks(settings.loadReaderBookmarks()))
        assertEquals(mapOf(other to 1), decodeReaderPositions(settings.loadReaderPositions()))
        assertEquals(
            mapOf(other to ReaderZoomPreference(ReaderZoomMode.ACTUAL)),
            decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()),
        )
        assertEquals(
            mapOf(other to mapOf(0 to ReaderPageScroll(7, 8))),
            decodeReaderScrollPreferences(settings.loadReaderScrollPreferences()),
        )
        assertEquals(
            mapOf(other to MetronomeSpec(bpm = 92, beatsPerBar = 4)),
            decodeMetronomeScoreSettings(settings.loadMetronomeScoreSettings()),
        )
        assertEquals(
            mapOf(other to ScoreMetadataOverride(title = "另一首")),
            decodeScoreMetadataOverrides(settings.loadScoreMetadataOverrides()),
        )
        assertEquals(
            mapOf(other to mapOf(2 to 0.30f)),
            decodeReaderHalfPageSplits(settings.loadHalfPageSplits()),
        )
        assertEquals(
            listOf(recentScoreKey(other), recentOriginalKey("keep-original")),
            decodeRecentlyOpened(settings.loadRecentlyOpened()),
        )
    }

    @Test
    fun deletingFirstScoreRemovesTheOnlyTraceInsteadOfLeavingAnEmptyRecord() {
        val only = "r59-only"
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(mapOf(only to setOf(1))),
            initialReaderPositions = encodeReaderPositions(mapOf(only to 7)),
            initialReaderZoomPreferences = encodeReaderZoomPreferences(
                mapOf(only to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE)),
            ),
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(only to mapOf(0 to ReaderPageScroll(9, 10))),
            ),
            initialMetronomeScoreSettings = encodeMetronomeScoreSettings(
                mapOf(only to MetronomeSpec(bpm = 58, beatsPerBar = 3)),
            ),
            initialScoreMetadataOverrides = encodeScoreMetadataOverrides(
                mapOf(only to ScoreMetadataOverride(title = "仅此一首")),
            ),
            initialHalfPageSplits = encodeReaderHalfPageSplits(mapOf(only to mapOf(3 to 0.40f))),
            initialRecentlyOpened = encodeRecentlyOpened(listOf(recentScoreKey(only))),
        )

        purgeDeletedScoreTraces(only, settings)

        assertTrue(decodeReaderBookmarks(settings.loadReaderBookmarks()).isEmpty())
        assertTrue(decodeReaderPositions(settings.loadReaderPositions()).isEmpty())
        assertTrue(decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()).isEmpty())
        assertTrue(decodeReaderScrollPreferences(settings.loadReaderScrollPreferences()).isEmpty())
        assertTrue(decodeMetronomeScoreSettings(settings.loadMetronomeScoreSettings()).isEmpty())
        assertTrue(decodeScoreMetadataOverrides(settings.loadScoreMetadataOverrides()).isEmpty())
        assertTrue(decodeReaderHalfPageSplits(settings.loadHalfPageSplits()).isEmpty())
        assertTrue(decodeRecentlyOpened(settings.loadRecentlyOpened()).isEmpty())
    }

    @Test
    fun deletingOriginalClearsOnlyItsOwnRecentEntryAndRememberedPage() {
        val target = "r60-original"
        val other = "r60-other-original"
        val settings = InMemoryScoreAnnotationSettings(
            initialRecentlyOpened = encodeRecentlyOpened(
                listOf(
                    recentOriginalKey(other),
                    recentScoreKey("r60-keep-score"),
                    recentOriginalKey(target),
                ),
            ),
            initialOriginalPages = mapOf(target to 3, other to 5),
            initialReaderBookmarks = encodeReaderBookmarks(
                mapOf(
                    originalReaderBookmarkKey(target) to setOf(1, 3),
                    originalReaderBookmarkKey(other) to setOf(0),
                    "r60-keep-score" to setOf(2),
                ),
            ),
        )

        purgeDeletedOriginalTraces(target, settings)

        assertEquals(
            listOf(recentOriginalKey(other), recentScoreKey("r60-keep-score")),
            decodeRecentlyOpened(settings.loadRecentlyOpened()),
        )
        assertEquals(0, settings.loadOriginalPage(target), "删掉原谱后旧页号不该还读得到")
        assertEquals(5, settings.loadOriginalPage(other), "别的原谱的续读页必须保留")
        assertEquals(mapOf(other to 5), settings.originalPagesSnapshot(), "目标页记录应是删除，不是写回 0")
        assertEquals(
            mapOf(
                originalReaderBookmarkKey(other) to setOf(0),
                "r60-keep-score" to setOf(2),
            ),
            decodeReaderBookmarks(settings.loadReaderBookmarks()),
            "原谱书签只清目标这一份；别的原谱和指法谱书签保留",
        )
    }

    @Test
    fun deletingAnOriginalNeverOpenedWritesNoEmptyPreferenceRecord() {
        val settings = InMemoryScoreAnnotationSettings(
            initialRecentlyOpened = encodeRecentlyOpened(listOf(recentOriginalKey("r60-untouched"))),
        )

        purgeDeletedOriginalTraces("r60-never-opened", settings)

        assertEquals(
            listOf(recentOriginalKey("r60-untouched")),
            decodeRecentlyOpened(settings.loadRecentlyOpened()),
        )
        assertTrue(settings.originalPagesSnapshot().isEmpty(), "从没记过页的删除不应凭空建一条记录")
    }
}
