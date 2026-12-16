package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationStore
import com.guitarscore.core.layout.AnnotationLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class BackupMemoryUserStore : UserScoreStore {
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

private class BackupMemoryOriginalStore : OriginalScoreStore {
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

private class BackupMemoryAnnotationStore : AnnotationStore {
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

class LibraryBackupTest {

    @Test
    fun encodeDecodeRoundTripPreservesAllPartsAndUnicode() {
        val bundle = BackupBundle(
            scores = listOf(
                BackupScore("mx-1", byteArrayOf(1, 2, 3)),
                BackupScore("mx-2", "binary".encodeToByteArray()),
            ),
            originals = listOf(
                BackupOriginal("orig 1", "扫描 谱 (1).png", byteArrayOf(9, 8, 7)),
            ),
            links = mapOf("orig 1" to "mx-1"),
            annotations = listOf(
                BackupAnnotation("mx-1", "MSA1\nscore mx-1\n"),
            ),
            settings = BackupSettings(
                annotationLevelWire = "full",
                showTabRhythm = false,
                keepScreenAwake = true,
            ),
        )
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(bundle)))

        assertEquals(listOf("mx-1", "mx-2"), decoded.scores.map { it.id })
        assertTrue(decoded.scores[0].bytes.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals("binary", decoded.scores[1].bytes.decodeToString())
        assertEquals("扫描 谱 (1).png", decoded.originals.single().name)
        assertEquals("orig 1", decoded.originals.single().id)
        assertTrue(decoded.originals.single().bytes.contentEquals(byteArrayOf(9, 8, 7)))
        assertEquals(mapOf("orig 1" to "mx-1"), decoded.links)
        assertEquals("MSA1\nscore mx-1\n", decoded.annotations.single().text)
        assertEquals("full", decoded.settings.annotationLevelWire)
        assertEquals(false, decoded.settings.showTabRhythm)
        assertEquals(true, decoded.settings.keepScreenAwake)
    }

    @Test
    fun decodeRejectsBadMagicTruncatedAndUnknownRecords() {
        assertNull(LibraryBackup.decode("NOPE\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSCORE YQ==\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSCORE !!! !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nUNKNOWN x\n".encodeToByteArray()))
        assertTrue(LibraryBackup.decode("GSBK1\n".encodeToByteArray()) != null)
    }

    @Test
    fun legacyThreeFieldSettingsStillDecodeWithoutKeepAwake() {
        // 2026-12-16 前的 .gsbk：SETTINGS 只有层级与 TAB 节奏两个值。
        val decoded = assertNotNull(
            LibraryBackup.decode("GSBK1\nSETTINGS full 0\n".encodeToByteArray()),
        )
        assertEquals("full", decoded.settings.annotationLevelWire)
        assertEquals(false, decoded.settings.showTabRhythm)
        assertNull(decoded.settings.keepScreenAwake)
    }

    @Test
    fun restoreImportsScoresOriginalsLinksAnnotationsAndSettings() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val library = UserLibrary(BackupMemoryUserStore())
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val annotations = BackupMemoryAnnotationStore()
        val settings = InMemoryScoreAnnotationSettings(
            initial = AnnotationLevel.MINIMAL,
            initialTabRhythm = true,
        )
        val annotationText = com.guitarscore.app.annotation.AnnotationCodec.encode(
            AnnotationDocument("mx-target"),
        )
        val bundle = BackupBundle(
            scores = listOf(BackupScore("whatever", scoreBytes)),
            originals = listOf(
                BackupOriginal("old-original", "scan (1).png", byteArrayOf(5, 6, 7)),
            ),
            links = mapOf("old-original" to "mx-target"),
            annotations = listOf(BackupAnnotation("mx-target", annotationText)),
            settings = BackupSettings(
                annotationLevelWire = "full",
                showTabRhythm = false,
                keepScreenAwake = true,
            ),
        )

        val report = LibraryBackup.restore(bundle, library, originals, annotations, settings)

        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.scores)
        assertEquals(1, report.originals)
        assertEquals(1, report.links)
        assertEquals(1, report.annotations)
        assertEquals(3, report.settings)
        assertEquals(1, library.entries().size)
        val original = originals.entries().single()
        assertEquals("scan (1).png", original.name)
        assertEquals("mx-target", original.linkedScoreId)
        assertEquals("mx-target", annotations.load("mx-target")?.scoreId)
        assertEquals(AnnotationLevel.FULL, settings.load())
        assertEquals(false, settings.loadTabRhythm())
        assertEquals(true, settings.loadKeepAwake())
    }

    @Test
    fun restoreContinuesWhenOneScoreIsInvalid() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val library = UserLibrary(BackupMemoryUserStore())
        val bundle = BackupBundle(
            scores = listOf(
                BackupScore("bad", "not musicxml".encodeToByteArray()),
                BackupScore("good", scoreBytes),
            ),
        )
        val report = LibraryBackup.restore(
            bundle,
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            InMemoryScoreAnnotationSettings(),
        )
        assertEquals(1, report.scores)
        assertEquals(1, report.errors.size)
        assertEquals(1, library.entries().size)
    }

    @Test
    fun restoreRejectsLinkIdsThatWouldCorruptTheLinksFile() {
        val library = UserLibrary(BackupMemoryUserStore())
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val bundle = BackupBundle(
            originals = listOf(
                BackupOriginal("old-original", "scan.png", byteArrayOf(5, 6, 7)),
            ),
            links = mapOf("old-original" to "mx-1\nforged\tvalue"),
        )
        val report = LibraryBackup.restore(
            bundle,
            library,
            originals,
            BackupMemoryAnnotationStore(),
            InMemoryScoreAnnotationSettings(),
        )
        assertEquals(1, report.originals)
        assertEquals(0, report.links)
        assertEquals(1, report.errors.size)
        assertNull(originals.entries().single().linkedScoreId)
    }
}
