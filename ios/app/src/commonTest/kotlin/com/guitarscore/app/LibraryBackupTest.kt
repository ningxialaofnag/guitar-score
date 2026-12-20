package com.guitarscore.app

import com.guitarscore.app.annotation.AnnotationDocument
import com.guitarscore.app.annotation.AnnotationStore
import com.guitarscore.app.annotation.NormalizedInkPoint
import com.guitarscore.app.annotation.OriginalInkCodec
import com.guitarscore.app.annotation.OriginalInkDocument
import com.guitarscore.app.annotation.OriginalInkStore
import com.guitarscore.app.annotation.OriginalInkStroke
import com.guitarscore.app.metronome.MetronomeSpec
import com.guitarscore.app.metronome.decodeMetronomeSpec
import com.guitarscore.app.metronome.decodeMetronomeScoreSettings
import com.guitarscore.app.metronome.encodeMetronomeSpec
import com.guitarscore.app.metronome.encodeMetronomeScoreSettings
import com.guitarscore.app.tuner.TunerPreferences
import com.guitarscore.app.tuner.decodeTunerPreferences
import com.guitarscore.app.tuner.encodeTunerPreferences
import com.guitarscore.contract.Strictness
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

private class BackupMemoryOriginalInkStore(
    initial: Map<String, OriginalInkDocument> = emptyMap(),
) : OriginalInkStore {
    val docs: MutableMap<String, OriginalInkDocument> = initial.toMutableMap()

    override fun listIds(): List<String> = docs.keys.sorted()
    override fun load(originalId: String): OriginalInkDocument? = docs[originalId]
    override fun save(doc: OriginalInkDocument): Boolean {
        docs[doc.originalId] = doc
        return true
    }
    override fun clear(originalId: String): Boolean {
        docs.remove(originalId)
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

    private fun withScoreId(bytes: ByteArray, id: String): ByteArray =
        bytes.decodeToString().replace(
            "</encoding>",
            "</encoding><miscellaneous>" +
                "<miscellaneous-field name=\"guitarscore.score_id\">$id</miscellaneous-field>" +
                "</miscellaneous>",
        ).encodeToByteArray()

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
            proofreadingPages = listOf(
                BackupProofreadingPage("orig-1", 0, byteArrayOf(4, 5, 6)),
                BackupProofreadingPage("orig-1", 12, "edited page".encodeToByteArray()),
            ),
            links = mapOf("orig 1" to "mx-1", "orig 1#2" to "mx-2"),
            annotations = listOf(
                BackupAnnotation("mx-1", "MSA1\nscore mx-1\n"),
            ),
            settings = BackupSettings(
                annotationLevelWire = "full",
                showTabRhythm = false,
                keepScreenAwake = true,
                appearanceWire = "dark",
                translationModeWire = "bilingual",
                defaultSpeed = 0.75,
                loopPlayback = true,
                loopModeWire = "page",
            ),
            bookmarks = mapOf("mx-1" to setOf(0, 2)),
            positions = mapOf("mx-1" to 3, "含 空格" to 0),
            readerZooms = mapOf(
                "mx-1" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.5625f),
                "含 空格" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE),
                "mx-actual" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
            ),
            originalPositions = mapOf("orig 1" to 2, "含 空格" to 0),
            originalScrolls = mapOf(
                "orig 1" to mapOf(2 to OriginalViewerScroll(120, 340)),
                "含 空格" to mapOf(0 to OriginalViewerScroll(7, 0)),
            ),
            readerScrolls = mapOf(
                "mx-1" to mapOf(1 to ReaderPageScroll(45, 678)),
                "含 空格" to mapOf(0 to ReaderPageScroll(0, 91)),
            ),
            fingeringEdits = mapOf(
                "mx-1" to encodeFingeringEditLog(
                    listOf(
                        FingeringEditOp.Apply("note-1", 3, 4, 1),
                        FingeringEditOp.Lock("note-1"),
                    ),
                ),
                "含 空格" to encodeFingeringEditLog(listOf(FingeringEditOp.Unlock("note-2"))),
            ),
            metadata = mapOf(
                "mx-1" to ScoreMetadataOverride(title = "月光练习曲", composer = ""),
                "mx-2" to ScoreMetadataOverride(title = null, composer = " anonymous "),
            ),
            setlists = listOf(
                Setlist(
                    "setlist-1",
                    "晚间 练习",
                    listOf("mx-2", setlistOriginalMemberId("orig 1"), "含 空格"),
                ),
                Setlist("setlist-2", "空单"),
            ),
        )
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(bundle)))

        assertEquals(listOf("mx-1", "mx-2"), decoded.scores.map { it.id })
        assertTrue(decoded.scores[0].bytes.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals("binary", decoded.scores[1].bytes.decodeToString())
        assertEquals("扫描 谱 (1).png", decoded.originals.single().name)
        assertEquals("orig 1", decoded.originals.single().id)
        assertTrue(decoded.originals.single().bytes.contentEquals(byteArrayOf(9, 8, 7)))
        assertEquals(listOf(0, 12), decoded.proofreadingPages.map { it.pageIndex })
        assertEquals("orig-1", decoded.proofreadingPages.first().originalId)
        assertTrue(decoded.proofreadingPages.first().bytes.contentEquals(byteArrayOf(4, 5, 6)))
        assertEquals("edited page", decoded.proofreadingPages.last().bytes.decodeToString())
        assertEquals(mapOf("orig 1" to "mx-1", "orig 1#2" to "mx-2"), decoded.links)
        assertEquals("MSA1\nscore mx-1\n", decoded.annotations.single().text)
        assertEquals("full", decoded.settings.annotationLevelWire)
        assertEquals(false, decoded.settings.showTabRhythm)
        assertEquals(true, decoded.settings.keepScreenAwake)
        assertEquals("dark", decoded.settings.appearanceWire)
        assertEquals("bilingual", decoded.settings.translationModeWire)
        assertEquals(0.75, decoded.settings.defaultSpeed)
        assertEquals(true, decoded.settings.loopPlayback)
        assertEquals("page", decoded.settings.loopModeWire)
        assertEquals(mapOf("mx-1" to setOf(0, 2)), decoded.bookmarks)
        assertEquals(mapOf("mx-1" to 3, "含 空格" to 0), decoded.positions)
        assertEquals(
            mapOf(
                "mx-1" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.5625f),
                "含 空格" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE),
                "mx-actual" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
            ),
            decoded.readerZooms,
        )
        assertEquals(mapOf("orig 1" to 2, "含 空格" to 0), decoded.originalPositions)
        assertEquals(
            mapOf(
                "orig 1" to mapOf(2 to OriginalViewerScroll(120, 340)),
                "含 空格" to mapOf(0 to OriginalViewerScroll(7, 0)),
            ),
            decoded.originalScrolls,
        )
        assertEquals(
            mapOf(
                "mx-1" to mapOf(1 to ReaderPageScroll(45, 678)),
                "含 空格" to mapOf(0 to ReaderPageScroll(0, 91)),
            ),
            decoded.readerScrolls,
        )
        assertEquals(
            mapOf(
                "mx-1" to encodeFingeringEditLog(
                    listOf(
                        FingeringEditOp.Apply("note-1", 3, 4, 1),
                        FingeringEditOp.Lock("note-1"),
                    ),
                ),
                "含 空格" to encodeFingeringEditLog(listOf(FingeringEditOp.Unlock("note-2"))),
            ),
            decoded.fingeringEdits,
        )
        assertEquals(
            mapOf(
                "mx-1" to ScoreMetadataOverride(title = "月光练习曲", composer = ""),
                "mx-2" to ScoreMetadataOverride(title = null, composer = " anonymous "),
            ),
            decoded.metadata,
        )
        assertEquals(
            listOf(
                Setlist(
                    "setlist-1",
                    "晚间 练习",
                    listOf("mx-2", setlistOriginalMemberId("orig 1"), "含 空格"),
                ),
                Setlist("setlist-2", "空单"),
            ),
            decoded.setlists,
        )
    }

    @Test
    fun decodeRejectsBadMagicTruncatedAndUnknownRecords() {
        assertNull(LibraryBackup.decode("NOPE\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSCORE YQ==\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSCORE !!! !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nUNKNOWN x\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nBOOKMARK !!! 1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nBOOKMARK YQ== -1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPOSITION !!! 1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPOSITION YQ== -1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPOSITION YQ== 1 extra\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGPOSITION !!! 1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGPOSITION YQ== -1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGPOSITION YQ== 1 extra\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGSCROLL !!! 0 1 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGSCROLL YQ== -1 1 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGSCROLL YQ== 0 -1 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGSCROLL YQ== 0 1 0 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGSCROLL YQ== 0 1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nORIGSCROLL YQ== 0 0 0\n".encodeToByteArray()))
        assertNull(
            LibraryBackup.decode(
                "GSBK1\nORIGSCROLL YQ== 0 1 2\nORIGSCROLL YQ== 0 3 4\n".encodeToByteArray(),
            ),
        )
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL !!! 0 1 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL YQ== -1 1 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL YQ== 0 -1 2\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL YQ== 0 -1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL YQ== 0 1 2 3\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL YQ== 0 0 0\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nREADSCROLL YQ== -2 0 1\n".encodeToByteArray()))
        assertNull(
            LibraryBackup.decode(
                "GSBK1\nREADSCROLL YQ== 0 1 2\nREADSCROLL YQ== 0 3 4\n".encodeToByteArray(),
            ),
        )
        assertNull(LibraryBackup.decode("GSBK1\nZOOM !!! actual\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nZOOM YQ== fit\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nZOOM YQ== huge\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nZOOM YQ== custom\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nZOOM YQ== custom 0.1\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nZOOM YQ== actual extra\n".encodeToByteArray()))
        assertNull(
            LibraryBackup.decode("GSBK1\nZOOM YQ== actual\nZOOM YQ== whole\n".encodeToByteArray()),
        )
        assertNull(LibraryBackup.decode("GSBK1\nMETADATA WFla\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nMETADATA !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSETLIST YQ== YQ== !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSETLIST YQ== YQ== - extra\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSETLIST YQ== 5LiJ -\nSETLIST YQ== 5Zub -\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nAUDIO YQ== YQ== 1:x AQ==\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nAUDIO YQ== YQ== - !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nAUDIO YQ== YQ== - AQ== extra\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nFINGERING YQ== !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nFINGERING YQ== YQ== extra\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nFINGERING YQ== YQ==\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE b3JpZw== -1 AQ==\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE b3JpZw== x AQ==\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE b3JpZw== 0\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE b3JpZw== 0 !!!\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE b3JpZw== 0 AQ== extra\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE b3JpZw== 0 \n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nPROOFREADPAGE YmFkIGlk 0 AQ==\n".encodeToByteArray()))
        assertNull(
            LibraryBackup.decode(
                ("GSBK1\nPROOFREADPAGE b3JpZw== 0 AQ==\n" +
                    "PROOFREADPAGE b3JpZw== 0 Ag==\n").encodeToByteArray(),
            ),
        )
        assertNull(
            LibraryBackup.decode(
                "GSBK1\nAUDIO YQ== YQ== - AQ==\nAUDIO YQ== YQ== - Ag==\n".encodeToByteArray(),
            ),
        )
        assertTrue(LibraryBackup.decode("GSBK1\n".encodeToByteArray()) != null)
    }

    @Test
    fun audioTrackBytesDisplayNameAndTurnPointsRoundTrip() {
        val bundle = BackupBundle(
            audioTracks = listOf(
                BackupAudioTrack(
                    scoreId = "mx-audio-1",
                    displayName = "晚间 伴奏（吉他版）.wav",
                    turnPoints = listOf(AudioTurnPoint(1, 3_250), AudioTurnPoint(2, 7_000)),
                    bytes = byteArrayOf(1, 0, 2, 0, 3),
                ),
            ),
        )
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(bundle)))
        val audio = decoded.audioTracks.single()
        assertEquals("mx-audio-1", audio.scoreId)
        assertEquals("晚间 伴奏（吉他版）.wav", audio.displayName)
        assertEquals(listOf(AudioTurnPoint(1, 3_250), AudioTurnPoint(2, 7_000)), audio.turnPoints)
        assertTrue(audio.bytes.contentEquals(byteArrayOf(1, 0, 2, 0, 3)))
        // 旧备份没有 AUDIO 记录，仍然可读；不能把没有伴奏变成无效文件。
        assertTrue(decoded.audioTracks.isNotEmpty())
        assertTrue(assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray())).audioTracks.isEmpty())
    }

    @Test
    fun restoreWritesAudioTurnsAndFollowsMigratedScoreId() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#伴奏"
        val library = UserLibrary(BackupMemoryUserStore())
        val settings = InMemoryScoreAnnotationSettings()
        val written = LinkedHashMap<String, ByteArray>()
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                audioTracks = listOf(
                    BackupAudioTrack(
                        scoreId = legacyId,
                        displayName = "随谱伴奏.wav",
                        turnPoints = listOf(AudioTurnPoint(1, 4_100)),
                        bytes = byteArrayOf(9, 8, 7, 6),
                    ),
                ),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
            writeAudioBytes = { id, bytes ->
                written[id] = bytes.copyOf()
                true
            },
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.audioTracks)
        val imported = library.entries().single()
        assertTrue(imported.id.startsWith("legacy-"))
        assertTrue(written[imported.id]!!.contentEquals(byteArrayOf(9, 8, 7, 6)))
        assertEquals(
            mapOf(
                imported.id to ScoreAudioTrack(
                    "随谱伴奏.wav",
                    listOf(AudioTurnPoint(1, 4_100)),
                ),
            ),
            decodeScoreAudioTracks(settings.loadScoreAudioTracks()),
        )
    }

    @Test
    fun restoreAudioWriteFailureKeepsExistingAssociationAndReportsOneError() {
        val settings = InMemoryScoreAnnotationSettings(
            initialScoreAudioTracks = encodeScoreAudioTracks(
                mapOf("mx-1" to ScoreAudioTrack("本机原伴奏.mp3", listOf(AudioTurnPoint(1, 2_000)))),
            ),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                audioTracks = listOf(
                    BackupAudioTrack("mx-1", "新伴奏.wav", emptyList(), byteArrayOf(4, 5, 6)),
                ),
            ),
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
            writeAudioBytes = { _, _ -> false },
        )
        assertEquals(0, report.audioTracks)
        assertEquals(1, report.errors.size)
        assertEquals(
            mapOf("mx-1" to ScoreAudioTrack("本机原伴奏.mp3", listOf(AudioTurnPoint(1, 2_000)))),
            decodeScoreAudioTracks(settings.loadScoreAudioTracks()),
        )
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
        assertNull(decoded.settings.appearanceWire)
        assertNull(decoded.settings.translationModeWire)
        assertNull(decoded.settings.defaultSpeed)
        assertNull(decoded.settings.loopPlayback)
        assertNull(decoded.settings.annotationInkWire)
        assertNull(decoded.settings.annotationPenWidthWire)
        assertNull(decoded.settings.practiceStrictnessWire)
        assertNull(decoded.settings.librarySortWire)
        assertNull(decoded.settings.libraryViewWire)
        assertNull(decoded.settings.halfPageTurns)
        assertNull(decoded.settings.metronomeWire)
        assertNull(decoded.settings.tunerWire)
        assertTrue(decoded.halfPageSplits.isEmpty())
    }

    @Test
    fun restoreReturnsThemeSpeedLoopAndTranslationToUserPreferences() {
        val settings = InMemoryScoreAnnotationSettings(
            initial = AnnotationLevel.FULL,
            initialTabRhythm = true,
            initialAnnotationInk = AnnotationInk.BLUE,
            initialAnnotationPenWidth = AnnotationPenWidth.BOLD,
            initialKeepAwake = false,
            initialTranslationMode = MetadataTranslationMode.TRANSLATED,
            initialDefaultSpeed = 1.0,
            initialLoopPlayback = false,
            initialAppearance = AppAppearance.LIGHT,
            initialLibrarySort = LibrarySort.RECENT.wire,
            initialLibraryView = LibraryView.LIST.wire,
            initialHalfPageTurns = true,
            initialMetronomeSpec = encodeMetronomeSpec(MetronomeSpec(bpm = 132)),
            initialTunerPreferences = encodeTunerPreferences(
                TunerPreferences(referenceA4Hz = 442, lockedString = 4),
            ),
            initialPracticeStrictness = Strictness.STRICT.wire,
        )
        val bundle = BackupBundle(
            settings = BackupSettings(
                annotationLevelWire = "performance",
                showTabRhythm = false,
                keepScreenAwake = true,
                appearanceWire = "dark",
                translationModeWire = "bilingual",
                defaultSpeed = 0.5,
                loopPlayback = true,
            ),
        )

        val report = LibraryBackup.restore(
            bundle = bundle,
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )

        assertTrue(report.ok, report.errors.toString())
        assertEquals(7, report.settings)
        assertEquals(AnnotationLevel.PERFORMANCE, settings.load())
        assertEquals(false, settings.loadTabRhythm())
        assertEquals(true, settings.loadKeepAwake())
        assertEquals("dark", settings.loadAppearance())
        assertEquals("bilingual", settings.loadTranslationMode())
        assertEquals(0.5, settings.loadDefaultSpeed())
        assertEquals(true, settings.loadLoopPlayback())
        // 旧备份没有 PREF 行：它没有提到的后续偏好不能被重置成默认。
        assertEquals("blue", settings.loadAnnotationInk())
        assertEquals("bold", settings.loadAnnotationPenWidth())
        assertEquals("strict", settings.loadPracticeStrictness())
        assertEquals("recent", settings.loadLibrarySort())
        assertEquals("list", settings.loadLibraryView())
        assertEquals(true, settings.loadHalfPageTurns())
        assertEquals(132, decodeMetronomeSpec(settings.loadMetronomeSpec())?.bpm)
        assertEquals(442, decodeTunerPreferences(settings.loadTunerPreferences())?.referenceA4Hz)
    }

    @Test
    fun settingsWithUnknownAppearanceOrSpeedAreRejectedWithoutPartialDecode() {
        assertNull(LibraryBackup.decode("GSBK1\nSETTINGS full 0 0 maroon original 1.0 0\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSETTINGS full 0 0 system original NaN 0\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSETTINGS full 0 0 system unknown 1.0 0\n".encodeToByteArray()))
        assertNull(LibraryBackup.decode("GSBK1\nSETTINGS full 0 0 system original 1.0 0 bogus\n".encodeToByteArray()))
    }

    @Test
    fun defaultLoopModeRoundTripsAndRestoresWithoutCountingTwice() {
        val settings = InMemoryScoreAnnotationSettings()
        settings.saveDefaultLoopMode(ReaderLoopMode.PAGE)
        val bundle = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
            audioTracks = emptyMap(),
            readAudioBytes = { null },
        )
        assertEquals("page", bundle.settings.loopModeWire)
        assertEquals(true, bundle.settings.loopPlayback)
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(bundle)))
        assertEquals("page", decoded.settings.loopModeWire)

        val restored = InMemoryScoreAnnotationSettings()
        val report = LibraryBackup.restore(
            bundle = decoded,
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = restored,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(15, report.settings, "七项旧设置 + 八项新设置；默认循环的新档位仍只算一项")
        assertEquals(ReaderLoopMode.PAGE, restored.loadDefaultLoopMode())
        assertTrue(restored.loadLoopPlayback())
        assertEquals("brown", restored.loadAnnotationInk())
        assertEquals("medium", restored.loadAnnotationPenWidth())
        assertEquals("standard", restored.loadPracticeStrictness())
        assertEquals("title", restored.loadLibrarySort())
        assertEquals("grid", restored.loadLibraryView())
        assertEquals(false, restored.loadHalfPageTurns())
        assertEquals(MetronomeSpec(), decodeMetronomeSpec(restored.loadMetronomeSpec()))
        assertEquals(TunerPreferences(), decodeTunerPreferences(restored.loadTunerPreferences()))
    }

    @Test
    fun legacyLoopPlaybackBooleanStillRestoresAsWholeLoop() {
        val restored = InMemoryScoreAnnotationSettings()
        val report = LibraryBackup.restore(
            bundle = BackupBundle(settings = BackupSettings(loopPlayback = true)),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = restored,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.settings)
        assertEquals(ReaderLoopMode.WHOLE, restored.loadDefaultLoopMode())
    }

    @Test
    fun restoreMergesBookmarksWithoutDroppingLocalOnes() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val scoreId = UserLibrary(BackupMemoryUserStore()).importScore(scoreBytes).id
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(mapOf(scoreId to setOf(3))),
        )
        val bundle = BackupBundle(
            scores = listOf(BackupScore(scoreId, scoreBytes)),
            bookmarks = mapOf(scoreId to setOf(0, 2)),
        )
        val report = LibraryBackup.restore(
            bundle = bundle,
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(2, report.bookmarks)
        assertEquals(
            setOf(0, 2, 3),
            decodeReaderBookmarks(settings.loadReaderBookmarks())[scoreId],
        )
    }

    @Test
    fun restoreOriginalBookmarksFollowsImportedOriginalIdAndKeepsScoresApart() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val oldOriginalId = "旧原谱-id"
        val oldBookmarkKey = originalReaderBookmarkKey(oldOriginalId)
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(
                mapOf(
                    "local-score" to setOf(1),
                    originalReaderBookmarkKey("local-original") to setOf(0),
                ),
            ),
        )

        val report = LibraryBackup.restore(
            BackupBundle(
                originals = listOf(
                    BackupOriginal(oldOriginalId, "练习 手册.pdf", byteArrayOf(5, 6, 7)),
                ),
                bookmarks = mapOf(oldBookmarkKey to setOf(1, 3)),
            ),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )

        assertTrue(report.ok, report.errors.toString())
        assertEquals(2, report.bookmarks, "原谱上恢复的两个页书签也计入回执书签数")
        val importedId = originals.entries().single().id
        val restored = decodeReaderBookmarks(settings.loadReaderBookmarks())
        assertEquals(setOf(1, 3), restored[originalReaderBookmarkKey(importedId)])
        assertTrue(oldBookmarkKey !in restored, "旧的占位原谱 id 不能残留，备份里的书签要跟着实际导入 id")
        assertEquals(setOf(1), restored["local-score"], "本机已有的指法谱书签保留")
        assertEquals(setOf(0), restored[originalReaderBookmarkKey("local-original")])
        assertEquals(null, restored["local-original"], "原谱键不能和同字符集指法谱混用")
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
            links = mapOf("old-original" to "mx-target", "old-original#2" to "mx-target"),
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
        assertEquals(2, report.links)
        assertEquals(1, report.annotations)
        assertEquals(3, report.settings)
        assertEquals(1, library.entries().size)
        val original = originals.entries().single()
        assertEquals("scan (1).png", original.name)
        assertEquals("mx-target", original.linkedScoreId)
        assertEquals("mx-target", original.linkedScoreForPage(2))
        assertEquals("mx-target", annotations.load("mx-target")?.scoreId)
        assertEquals(AnnotationLevel.FULL, settings.load())
        assertEquals(false, settings.loadTabRhythm())
        assertEquals(true, settings.loadKeepAwake())
    }

    @Test
    fun restoreReplacesPositionsFromBackupAndKeepsUnmentionedLocalOnes() {
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderPositions = encodeReaderPositions(mapOf("local-only" to 2, "mx-1" to 1)),
        )
        val bundle = BackupBundle(positions = mapOf("mx-1" to 4))
        val report = LibraryBackup.restore(
            bundle = bundle,
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.positions)
        assertEquals(
            mapOf("local-only" to 2, "mx-1" to 4),
            decodeReaderPositions(settings.loadReaderPositions()),
        )
    }

    @Test
    fun restorePositionsFollowMigratedLegacyScoreId() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#进度"
        val library = UserLibrary(BackupMemoryUserStore())
        val settings = InMemoryScoreAnnotationSettings()
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                positions = mapOf(legacyId to 2),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.migratedScores)
        val imported = library.entries().single()
        assertTrue(imported.id.startsWith("legacy-"), imported.id)
        assertEquals(
            mapOf(imported.id to 2),
            decodeReaderPositions(settings.loadReaderPositions()),
        )
    }

    @Test
    fun restoreOriginalPositionsUsesImportedIdAndKeepsOldBackupCompatible() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("练习 手册.pdf", byteArrayOf(4, 5, 6))
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalPages = mapOf("local-only" to 1),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                originals = listOf(BackupOriginal(imported.id, "练习 手册.pdf", byteArrayOf(4, 5, 6))),
                originalPositions = mapOf(imported.id to 3),
            ),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.positions, "原谱阅读位置也计入回执的阅读位置数")
        assertEquals(3, settings.loadOriginalPage(imported.id))
        assertEquals(1, settings.loadOriginalPage("local-only"), "备份未提到的本机原谱进度保留")

        // 旧备份没有 ORIGPOSITION：照常读取，不把本机已保存的页号改回第 1 页。
        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.originalPositions.isEmpty())
        val legacyReport = LibraryBackup.restore(
            legacy,
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(legacyReport.ok, legacyReport.errors.toString())
        assertEquals(3, settings.loadOriginalPage(imported.id))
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
    fun restoreMigratesLegacyScoreIdAndRemapsLinksAndAnnotations() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        // 不能带空格：旧批注编码 MSA1 按空格分隔 scoreId；这里测的是非白名单 ID 迁移。
        val legacyId = "旧#编号1"
        val legacyBytes = withScoreId(scoreBytes, legacyId)
        val library = UserLibrary(BackupMemoryUserStore())
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val annotations = BackupMemoryAnnotationStore()
        val settings = InMemoryScoreAnnotationSettings()
        val bundle = BackupBundle(
            scores = listOf(BackupScore(legacyId, legacyBytes)),
            originals = listOf(BackupOriginal("old-original", "scan.png", byteArrayOf(5, 6, 7))),
            links = mapOf("old-original" to legacyId),
            annotations = listOf(
                BackupAnnotation(legacyId, com.guitarscore.app.annotation.AnnotationCodec.encode(AnnotationDocument(legacyId))),
            ),
            bookmarks = mapOf(legacyId to setOf(1, 4)),
        )

        val report = LibraryBackup.restore(
            bundle,
            library,
            originals,
            annotations,
            settings,
        )

        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.scores)
        assertEquals(1, report.migratedScores, "R-2：旧备份里的非白名单 score_id 应迁移而不是整首失败")
        val imported = library.entries().single()
        assertTrue(imported.id.startsWith("legacy-"), "迁移后的 id 应是安全的内容绑定 id：${imported.id}")
        assertEquals(imported.id, originals.entries().single().linkedScoreId, "SourceLink 应改指向迁移后的 score_id")
        assertNotNull(annotations.load(imported.id), "批注应跟随迁移后的 score_id")
        assertEquals(setOf(1, 4), decodeReaderBookmarks(settings.loadReaderBookmarks())[imported.id], "书签应跟随迁移后的 score_id")
    }

    @Test
    fun restoreMigratesCaseConflictingScoreIdsInsteadOfOverwriting() {
        val firstBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries[0]))!!
        val secondBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries[1]))!!
        val firstId = "CaseScore-1"
        val secondId = "casescore-1"
        val library = UserLibrary(BackupMemoryUserStore())
        val bundle = BackupBundle(
            scores = listOf(
                BackupScore(firstId, withScoreId(firstBytes, firstId)),
                BackupScore(secondId, withScoreId(secondBytes, secondId)),
            ),
        )
        val report = LibraryBackup.restore(
            bundle,
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            InMemoryScoreAnnotationSettings(),
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(2, report.scores, "两首不同曲目都应保留")
        assertEquals(1, report.migratedScores)
        assertEquals(2, library.entries().size)
        assertTrue(library.entries().any { it.id.startsWith("legacy-") })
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

    @Test
    fun restoreMetadataFollowsMigratedLegacyScoreIdAndDoesNotPileIntoErrors() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#名称"
        val library = UserLibrary(BackupMemoryUserStore())
        val settings = InMemoryScoreAnnotationSettings()
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                metadata = mapOf(
                    legacyId to ScoreMetadataOverride(title = "月光练习曲", composer = "索尔"),
                ),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.metadata)
        val imported = library.entries().single()
        assertEquals(
            mapOf(imported.id to ScoreMetadataOverride(title = "月光练习曲", composer = "索尔")),
            decodeScoreMetadataOverrides(settings.loadScoreMetadataOverrides()),
        )
    }

    @Test
    fun restoreSetlistsMergesByIdRemapsMigratedScoreIdsAndKeepsOtherSetlists() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#曲目"
        val library = UserLibrary(BackupMemoryUserStore())
        val settings = InMemoryScoreAnnotationSettings(
            initialSetlists = listOf(
                Setlist("setlist-1", "旧练习单", listOf("本地谱")),
                Setlist("setlist-3", "保留的另一单", listOf("本地谱")),
            ),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                setlists = listOf(
                    Setlist("setlist-1", "演出曲目", listOf(legacyId, "missing", legacyId)),
                    Setlist("setlist-2", "空单"),
                ),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(2, report.setlists)
        val imported = library.entries().single()
        assertEquals(
            listOf(
                Setlist("setlist-1", "演出曲目", listOf(imported.id, "missing")),
                Setlist("setlist-3", "保留的另一单", listOf("本地谱")),
                Setlist("setlist-2", "空单"),
            ),
            decodeSetlists(settings.loadSetlists()),
        )

        // 同一份备份再恢复，按单 id 合并，不多出一份。
        val again = LibraryBackup.restore(
            BackupBundle(
                setlists = listOf(Setlist("setlist-2", "空单")),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertEquals(1, again.setlists)
        assertEquals(3, decodeSetlists(settings.loadSetlists()).size)
    }

    @Test
    fun restoreSetlistRemapsItsOriginalMemberToTheRestoredOriginalId() {
        val originalStore = BackupMemoryOriginalStore()
        val originalLibrary = OriginalLibrary(originalStore)
        val settings = InMemoryScoreAnnotationSettings()
        val legacyOriginalId = "纸谱-旧-id"
        val report = LibraryBackup.restore(
            BackupBundle(
                originals = listOf(
                    BackupOriginal(
                        legacyOriginalId,
                        "演出用原谱.pdf",
                        byteArrayOf(1, 2, 3, 4),
                    ),
                ),
                setlists = listOf(
                    Setlist(
                        "setlist-1",
                        "演出混合单",
                        listOf(setlistOriginalMemberId(legacyOriginalId), "missing-score"),
                    ),
                ),
            ),
            UserLibrary(BackupMemoryUserStore()),
            originalLibrary,
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.originals)
        assertEquals(1, report.setlists)
        val restoredOriginal = originalLibrary.entries().single()
        assertEquals(
            listOf(setlistOriginalMemberId(restoredOriginal.id), "missing-score"),
            decodeSetlists(settings.loadSetlists()).single().scoreIds,
        )
    }

    @Test
    fun collectBacksUpOnlyValidSavedFingeringEdits() {
        val edited = listOf(
            FingeringEditOp.Apply("note-1", 3, 4, 1),
            FingeringEditOp.Lock("note-1"),
        )
        val other = listOf(FingeringEditOp.Unlock("note-2"))
        val settings = InMemoryScoreAnnotationSettings(
            initialFingeringEditLogs = mapOf(
                "mx-a" to encodeFingeringEditLog(edited),
                " " to encodeFingeringEditLog(other),
                "mx-bad" to "GSF1\nA !!! 1 2 3\n",
                "mx-empty" to "",
            ),
        )
        val bundle = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(setOf("mx-a"), bundle.fingeringEdits.keys)
        assertEquals(edited, decodeFingeringEditLog(bundle.fingeringEdits.getValue("mx-a")))
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(bundle)))
        assertEquals(edited, decodeFingeringEditLog(decoded.fingeringEdits.getValue("mx-a")))
        // 旧备份没有 FINGERING 记录，仍是有效备份；收集时没有记录也不会凭空产生。
        assertTrue(assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray())).fingeringEdits.isEmpty())
        assertTrue(
            LibraryBackup.collect(
                library = UserLibrary(BackupMemoryUserStore()),
                originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
                annotationStore = BackupMemoryAnnotationStore(),
                settings = InMemoryScoreAnnotationSettings(),
            ).fingeringEdits.isEmpty(),
        )
    }

    @Test
    fun collectIncludesOriginalViewerPositions() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("练习 手册.pdf", byteArrayOf(4, 5, 6))
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalPages = mapOf(imported.id to 2),
        )
        val bundle = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(mapOf(imported.id to 2), bundle.originalPositions)
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(bundle)))
        assertEquals(mapOf(imported.id to 2), decoded.originalPositions)
    }

    @Test
    fun restoreFingeringFollowsMigratedScoreIdAndKeepsUnmentionedLocalOnes() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#指法"
        val localLog = encodeFingeringEditLog(listOf(FingeringEditOp.Lock("local-note")))
        val backupLog = encodeFingeringEditLog(
            listOf(
                FingeringEditOp.Apply("legacy-note", 3, 4, 1),
                FingeringEditOp.Lock("legacy-note"),
            ),
        )
        val settings = InMemoryScoreAnnotationSettings(
            initialFingeringEditLogs = mapOf("本地-保留" to localLog),
        )
        val library = UserLibrary(BackupMemoryUserStore())
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                fingeringEdits = mapOf(legacyId to backupLog),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.migratedScores)
        assertEquals(1, report.fingeringEdits)
        val imported = library.entries().single()
        assertTrue(imported.id.startsWith("legacy-"), imported.id)
        assertEquals(backupLog, settings.loadFingeringEditLog(imported.id))
        assertEquals(localLog, settings.loadFingeringEditLog("本地-保留"))
        assertNull(settings.loadFingeringEditLog(legacyId))
    }

    @Test
    fun restoreMalformedFingeringLogIsReportedAndKeepsExistingRecord() {
        val existing = encodeFingeringEditLog(listOf(FingeringEditOp.Apply("note-1", 2, 0, null)))
        val settings = InMemoryScoreAnnotationSettings(
            initialFingeringEditLogs = mapOf("mx-1" to existing),
        )
        val report = LibraryBackup.restore(
            bundle = BackupBundle(fingeringEdits = mapOf("mx-1" to "GSF1\nA !!! 1 2 3\n")),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(1, report.errors.size)
        assertEquals(0, report.fingeringEdits)
        assertEquals(existing, settings.loadFingeringEditLog("mx-1"))
    }

    @Test
    fun r64NewPreferencesAndHalfPageSplitsRoundTripAndRestoreImmediately() {
        val metronome = MetronomeSpec(
            bpm = 96,
            beatsPerBar = 3,
            subdivision = 2,
            accentFirstBeat = false,
        )
        val tuner = TunerPreferences(referenceA4Hz = 442, lockedString = 4, tuningId = "dadgad")
        val bundle = BackupBundle(
            settings = BackupSettings(
                annotationLevelWire = "full",
                showTabRhythm = true,
                keepScreenAwake = false,
                appearanceWire = "light",
                translationModeWire = "original",
                defaultSpeed = 1.0,
                loopPlayback = false,
                loopModeWire = "off",
                annotationInkWire = "blue",
                annotationPenWidthWire = "bold",
                practiceStrictnessWire = "strict",
                librarySortWire = "recent",
                libraryViewWire = "list",
                halfPageTurns = true,
                metronomeWire = encodeMetronomeSpec(metronome),
                tunerWire = encodeTunerPreferences(tuner),
            ),
            halfPageSplits = mapOf("mx-1" to mapOf(0 to 0.6f, 2 to 0.35f)),
        )
        val bytes = LibraryBackup.encode(bundle)
        assertTrue(bytes.decodeToString().contains("PREF ink blue"))
        assertTrue(bytes.decodeToString().contains("HALFSPLIT bXgtMQ== 0 0.6"))
        val decoded = assertNotNull(LibraryBackup.decode(bytes))
        assertEquals("blue", decoded.settings.annotationInkWire)
        assertEquals("bold", decoded.settings.annotationPenWidthWire)
        assertEquals("strict", decoded.settings.practiceStrictnessWire)
        assertEquals("recent", decoded.settings.librarySortWire)
        assertEquals("list", decoded.settings.libraryViewWire)
        assertEquals(true, decoded.settings.halfPageTurns)
        assertEquals(metronome, decodeMetronomeSpec(decoded.settings.metronomeWire))
        assertEquals(tuner, decodeTunerPreferences(decoded.settings.tunerWire))
        assertEquals(mapOf(0 to 0.6f, 2 to 0.35f), decoded.halfPageSplits["mx-1"])

        // 恢复前本机全是另一套值；恢复后当次（无需重启）就要变成备份里的偏好。
        val settings = InMemoryScoreAnnotationSettings(
            initial = AnnotationLevel.MINIMAL,
            initialTabRhythm = false,
            initialAnnotationInk = AnnotationInk.RED,
            initialAnnotationPenWidth = AnnotationPenWidth.FINE,
            initialKeepAwake = true,
            initialTranslationMode = MetadataTranslationMode.TRANSLATED,
            initialDefaultSpeed = 0.5,
            initialLoopPlayback = true,
            initialAppearance = AppAppearance.DARK,
            initialLibrarySort = LibrarySort.TITLE.wire,
            initialLibraryView = LibraryView.GRID.wire,
            initialHalfPageTurns = false,
            initialHalfPageSplits = encodeReaderHalfPageSplits(
                mapOf("local-only" to mapOf(0 to 0.7f)),
            ),
            initialMetronomeSpec = encodeMetronomeSpec(MetronomeSpec(bpm = 144)),
            initialTunerPreferences = encodeTunerPreferences(TunerPreferences(referenceA4Hz = 440)),
            initialPracticeStrictness = Strictness.LENIENT.wire,
        )

        val report = LibraryBackup.restore(
            bundle = decoded,
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )

        assertTrue(report.ok, report.errors.toString())
        assertEquals(15, report.settings)
        assertEquals(2, report.halfPageSplits)
        assertEquals(AnnotationLevel.FULL, settings.load())
        assertEquals(true, settings.loadTabRhythm())
        assertEquals(false, settings.loadKeepAwake())
        assertEquals("light", settings.loadAppearance())
        assertEquals(1.0, settings.loadDefaultSpeed())
        assertEquals(ReaderLoopMode.OFF, settings.loadDefaultLoopMode())
        assertEquals("blue", settings.loadAnnotationInk())
        assertEquals("bold", settings.loadAnnotationPenWidth())
        assertEquals("strict", settings.loadPracticeStrictness())
        assertEquals("recent", settings.loadLibrarySort())
        assertEquals("list", settings.loadLibraryView())
        assertEquals(true, settings.loadHalfPageTurns())
        assertEquals(metronome, decodeMetronomeSpec(settings.loadMetronomeSpec()))
        assertEquals(tuner, decodeTunerPreferences(settings.loadTunerPreferences()))
        assertEquals(
            mapOf(
                "mx-1" to mapOf(0 to 0.6f, 2 to 0.35f),
                "local-only" to mapOf(0 to 0.7f),
            ),
            decodeReaderHalfPageSplits(settings.loadHalfPageSplits()),
        )
    }

    @Test
    fun r64MalformedNewPreferenceOrHalfSplitRecordRejectsWholeBackup() {
        val bad = listOf(
            "PREF ink pink",
            "PREF ink blue\nPREF ink red",
            "PREF inkWidth huge",
            "PREF strictness medium",
            "PREF sort random",
            "PREF view table",
            "PREF halfPage 2",
            "PREF metronome GS-METRO-v1;bpm=10;beats=4;subdivision=1;accent=1",
            "PREF tuner GS-TUNER-v1;a4=999;lock=0",
            "PREF unknown x",
            "PREF ink blue extra",
            "HALFSPLIT YQ== 0 0.1",
            "HALFSPLIT YQ== 0 0.9",
            "HALFSPLIT YQ== -1 0.6",
            "HALFSPLIT YQ== 0 0.6\nHALFSPLIT YQ== 0 0.7",
            "HALFSPLIT !!! 0 0.6",
        )
        for (record in bad) {
            assertNull(
                LibraryBackup.decode("GSBK1\n$record\n".encodeToByteArray()),
                "应拒绝: $record",
            )
        }
    }

    @Test
    fun r64RestoredHalfPageSplitFollowsMigratedScoreId() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#半页分隔"
        val settings = InMemoryScoreAnnotationSettings(
            initialHalfPageSplits = encodeReaderHalfPageSplits(
                mapOf("local-only" to mapOf(1 to 0.25f)),
            ),
        )
        val library = UserLibrary(BackupMemoryUserStore())
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                halfPageSplits = mapOf(legacyId to mapOf(2 to 0.62f)),
            ),
            library = library,
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.migratedScores)
        assertEquals(1, report.halfPageSplits)
        val mappedId = library.entries().single().id
        val restored = decodeReaderHalfPageSplits(settings.loadHalfPageSplits())
        assertTrue(mappedId.startsWith("legacy-"), mappedId)
        assertEquals(setOf(2), restored[mappedId]!!.keys)
        assertEquals(0.62f, restored[mappedId]!![2]!!)
        assertEquals(mapOf(1 to 0.25f), restored["local-only"])
    }

    @Test
    fun r69RestoreReaderZoomsOverridesMappedScoreAndKeepsLocalOnes() {
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderZoomPreferences = encodeReaderZoomPreferences(
                mapOf(
                    "mx-1" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
                    "local-only" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE),
                ),
            ),
        )
        val bundle = BackupBundle(
            readerZooms = mapOf(
                "mx-1" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.75f),
                "mx-2" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
            ),
        )
        val report = LibraryBackup.restore(
            bundle,
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(2, report.readerZooms)
        assertEquals(
            mapOf(
                "mx-1" to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.75f),
                "mx-2" to ReaderZoomPreference(ReaderZoomMode.ACTUAL),
                "local-only" to ReaderZoomPreference(ReaderZoomMode.WHOLE_PAGE),
            ),
            decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()),
        )

        // 旧备份没有 ZOOM：照常恢复其它内容，不把本机记住的缩放清掉。
        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.readerZooms.isEmpty())
        val legacyReport = LibraryBackup.restore(
            legacy,
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(legacyReport.ok, legacyReport.errors.toString())
        assertEquals(0, legacyReport.readerZooms)
        assertEquals(
            ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.75f),
            decodeReaderZoomPreferences(settings.loadReaderZoomPreferences())["mx-1"],
        )
    }

    @Test
    fun r69ReaderZoomRestoreFollowsMigratedLegacyScoreId() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#缩放"
        val library = UserLibrary(BackupMemoryUserStore())
        val settings = InMemoryScoreAnnotationSettings()
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                readerZooms = mapOf(legacyId to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.25f)),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.migratedScores)
        assertEquals(1, report.readerZooms)
        val mappedId = library.entries().single().id
        assertTrue(mappedId.startsWith("legacy-"), mappedId)
        assertEquals(
            mapOf(mappedId to ReaderZoomPreference(ReaderZoomMode.CUSTOM, 1.25f)),
            decodeReaderZoomPreferences(settings.loadReaderZoomPreferences()),
        )
    }

    @Test
    fun r69CollectCarriesOnlyNonDefaultReaderZooms() {
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderZoomPreferences = encodeReaderZoomPreferences(
                mapOf("mx-1" to ReaderZoomPreference(ReaderZoomMode.ACTUAL)),
            ),
        )
        val collected = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(
            mapOf("mx-1" to ReaderZoomPreference(ReaderZoomMode.ACTUAL)),
            collected.readerZooms,
        )
    }
    @Test
    fun r70RestoreOriginalZoomsMapsImportedOriginalAndKeepsLocalOnes() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("练习 手册.pdf", byteArrayOf(4, 5, 6))
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalZoomPreferences = encodeOriginalZoomPreferences(mapOf("local-only" to 2f)),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                originals = listOf(BackupOriginal(imported.id, "练习 手册.pdf", byteArrayOf(4, 5, 6))),
                originalZooms = mapOf(imported.id to 1.5625f),
            ),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.originalZooms)
        assertEquals(1.5625f, originalZoomFor(settings.loadOriginalZoomPreferences(), imported.id))
        assertEquals(2f, originalZoomFor(settings.loadOriginalZoomPreferences(), "local-only"), "未提到的本机原谱倍率保留")

        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.originalZooms.isEmpty(), "旧备份没有 ORIGZOOM 仍可读")
        val legacyReport = LibraryBackup.restore(
            legacy,
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(legacyReport.ok, legacyReport.errors.toString())
        assertEquals(1.5625f, originalZoomFor(settings.loadOriginalZoomPreferences(), imported.id))
    }

    @Test
    fun r70CollectCarriesOnlyStoredOriginalZoomsOfExistingOriginals() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("书.pdf", byteArrayOf(7, 8))
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalZoomPreferences = encodeOriginalZoomPreferences(
                mapOf(imported.id to 1.25f, "deleted-original" to 3f),
            ),
        )
        val collected = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(mapOf(imported.id to 1.25f), collected.originalZooms)
        val encoded = LibraryBackup.encode(collected)
        val decoded = assertNotNull(LibraryBackup.decode(encoded))
        assertEquals(mapOf(imported.id to 1.25f), decoded.originalZooms)
        assertTrue(encoded.decodeToString().contains("ORIGZOOM "))
    }

    @Test
    fun r74RestoreOriginalScrollsMapsImportedOriginalAndKeepsUnmentionedLocalPages() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("练习 手册.pdf", byteArrayOf(4, 5, 6))
        val localId = "local-original"
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalScrollPreferences = encodeOriginalScrollPreferences(
                mapOf(
                    imported.id to mapOf(0 to OriginalViewerScroll(9, 10)),
                    localId to mapOf(1 to OriginalViewerScroll(11, 12)),
                ),
            ),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                originals = listOf(BackupOriginal("old-original", "练习 手册.pdf", byteArrayOf(4, 5, 6))),
                originalScrolls = mapOf(
                    "old-original" to mapOf(
                        2 to OriginalViewerScroll(41, 88),
                        0 to OriginalViewerScroll(7, 9),
                    ),
                ),
            ),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(2, report.originalScrolls)
        assertEquals(OriginalViewerScroll(7, 9), originalScrollFor(settings.loadOriginalScrollPreferences(), imported.id, 0))
        assertEquals(OriginalViewerScroll(41, 88), originalScrollFor(settings.loadOriginalScrollPreferences(), imported.id, 2))
        assertEquals(OriginalViewerScroll(11, 12), originalScrollFor(settings.loadOriginalScrollPreferences(), localId, 1))

        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.originalScrolls.isEmpty(), "旧备份没有 ORIGSCROLL 仍可读")
        val legacyReport = LibraryBackup.restore(
            legacy,
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(legacyReport.ok, legacyReport.errors.toString())
        assertEquals(0, legacyReport.originalScrolls)
        assertEquals(OriginalViewerScroll(41, 88), originalScrollFor(settings.loadOriginalScrollPreferences(), imported.id, 2))
    }

    @Test
    fun r74CollectOriginalScrollsOnlyForExistingOriginalsAndRoundTripsOptionalRecord() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("书.pdf", byteArrayOf(7, 8))
        val settings = InMemoryScoreAnnotationSettings(
            initialOriginalScrollPreferences = encodeOriginalScrollPreferences(
                mapOf(
                    imported.id to mapOf(0 to OriginalViewerScroll(0, 0), 2 to OriginalViewerScroll(31, 62)),
                    "deleted-original" to mapOf(1 to OriginalViewerScroll(99, 100)),
                ),
            ),
        )
        val collected = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(
            mapOf(imported.id to mapOf(2 to OriginalViewerScroll(31, 62))),
            collected.originalScrolls,
        )
        val encoded = LibraryBackup.encode(collected)
        val decoded = assertNotNull(LibraryBackup.decode(encoded))
        assertEquals(collected.originalScrolls, decoded.originalScrolls)
        assertTrue(encoded.decodeToString().contains("ORIGSCROLL "))
    }

    @Test
    fun r93RestoreReaderScrollsMapsMigratedScoreAndKeepsUnmentionedLocalPages() {
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#滚动"
        val library = UserLibrary(BackupMemoryUserStore())
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(
                    "local-only" to mapOf(0 to ReaderPageScroll(7, 8)),
                    "mx-1" to mapOf(1 to ReaderPageScroll(12, 34)),
                ),
            ),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                readerScrolls = mapOf(
                    legacyId to mapOf(
                        0 to ReaderPageScroll(31, 62),
                        2 to ReaderPageScroll(0, 88),
                    ),
                ),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.migratedScores)
        assertEquals(2, report.readerScrolls)
        val mappedId = library.entries().single().id
        assertTrue(mappedId.startsWith("legacy-"), mappedId)
        val restored = decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())
        assertEquals(mapOf(0 to ReaderPageScroll(31, 62), 2 to ReaderPageScroll(0, 88)), restored[mappedId])
        assertEquals(mapOf(0 to ReaderPageScroll(7, 8)), restored["local-only"])
        assertEquals(mapOf(1 to ReaderPageScroll(12, 34)), restored["mx-1"])

        // 旧备份没有 READSCROLL：仍能恢复，不能把本机 GSRS1 里的页内段落清掉。
        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.readerScrolls.isEmpty())
        val legacyReport = LibraryBackup.restore(
            legacy,
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            settings,
        )
        assertTrue(legacyReport.ok, legacyReport.errors.toString())
        assertEquals(0, legacyReport.readerScrolls)
        assertEquals(
            mapOf(0 to ReaderPageScroll(31, 62), 2 to ReaderPageScroll(0, 88)),
            decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())[mappedId],
        )
    }

    @Test
    fun r93CollectReaderScrollsSkipsPageTopAndRoundTripsOptionalRecord() {
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(
                    "mx-1" to mapOf(
                        0 to ReaderPageScroll(0, 0),
                        2 to ReaderPageScroll(31, 62),
                    ),
                    "含 空格" to mapOf(0 to ReaderPageScroll(7, 0)),
                ),
            ),
        )
        val collected = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(
            mapOf(
                "mx-1" to mapOf(2 to ReaderPageScroll(31, 62)),
                "含 空格" to mapOf(0 to ReaderPageScroll(7, 0)),
            ),
            collected.readerScrolls,
        )
        val encoded = LibraryBackup.encode(collected)
        val decoded = assertNotNull(LibraryBackup.decode(encoded))
        assertEquals(collected.readerScrolls, decoded.readerScrolls)
        val text = encoded.decodeToString()
        assertTrue(text.contains("READSCROLL "))
        assertTrue(text.contains("READSCROLL bXgtMQ== 2 31 62"))
        assertFalse(text.contains("READSCROLL bXgtMQ== 0 0 0"))
    }
    @Test
    fun r88OriginalInkCollectsRoundTripsAndRestoresWithImportedOriginalId() {
        val originals = OriginalLibrary(BackupMemoryOriginalStore())
        val imported = originals.import("书.pdf", byteArrayOf(7, 8, 9))
        val doc = OriginalInkDocument(
            originalId = imported.id,
            strokes = listOf(
                OriginalInkStroke(
                    id = 1,
                    pageIndex = 1,
                    points = listOf(NormalizedInkPoint(0.25, 0.5), NormalizedInkPoint(0.5, 0.6)),
                    colorArgb = 0xFF1D5FA8L,
                    widthFraction = 0.003,
                ),
            ),
        )
        val inkStore = BackupMemoryOriginalInkStore(mapOf(imported.id to doc))
        val collected = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = originals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = InMemoryScoreAnnotationSettings(),
            originalInkStore = inkStore,
        )
        assertEquals(1, collected.originalInks.size)
        assertEquals(OriginalInkCodec.encode(doc), collected.originalInks.single().text)
        val encoded = LibraryBackup.encode(collected)
        assertTrue(encoded.decodeToString().contains("ORIGINK "))
        val decoded = assertNotNull(LibraryBackup.decode(encoded))
        assertEquals(collected.originalInks, decoded.originalInks)

        // 恢复时备份里的旧原谱 id 变成导入后的 id；批注文档的 originalId 也重指向。
        val restoredOriginals = OriginalLibrary(BackupMemoryOriginalStore())
        val restoredInk = BackupMemoryOriginalInkStore()
        val oldId = "legacy-ink-original"
        val oldDoc = doc.copy(originalId = oldId)
        val report = LibraryBackup.restore(
            BackupBundle(
                originals = listOf(BackupOriginal(oldId, "书.pdf", byteArrayOf(7, 8, 9))),
                originalInks = listOf(BackupOriginalInk(oldId, OriginalInkCodec.encode(oldDoc))),
            ),
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = restoredOriginals,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = InMemoryScoreAnnotationSettings(),
            originalInkStore = restoredInk,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.annotations, "原谱批注计入恢复回执的批注份数")
        val newId = restoredOriginals.entries().single().id
        assertEquals(oldDoc.copy(originalId = newId), restoredInk.docs[newId])
        assertNull(restoredInk.docs[oldId])

        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.originalInks.isEmpty(), "旧备份没有 ORIGINK 仍可读")
    }

    @Test
    fun r95PerScoreMetronomeSettingsRoundTripRestoreAndMigrateWithLegacyId() {
        val first = MetronomeSpec(bpm = 60, beatsPerBar = 3, subdivision = 1, accentFirstBeat = true)
        val second = MetronomeSpec(bpm = 92, beatsPerBar = 4, subdivision = 2, accentFirstBeat = false)
        val settings = InMemoryScoreAnnotationSettings(
            initialMetronomeSpec = encodeMetronomeSpec(MetronomeSpec(bpm = 100)),
            initialMetronomeScoreSettings = encodeMetronomeScoreSettings(
                mapOf("mx-1" to first, "已删曲谱" to second),
            ),
        )
        val collected = LibraryBackup.collect(
            library = UserLibrary(BackupMemoryUserStore()),
            originalLibrary = OriginalLibrary(BackupMemoryOriginalStore()),
            annotationStore = BackupMemoryAnnotationStore(),
            settings = settings,
        )
        assertEquals(mapOf("mx-1" to first, "已删曲谱" to second), collected.metronomeByScore)
        val encoded = LibraryBackup.encode(collected)
        assertTrue(encoded.decodeToString().contains("METROSCORE "))
        assertTrue(encoded.decodeToString().contains("METROSCORE bXgtMQ== ${encodeMetronomeSpec(first)}"))
        val decoded = assertNotNull(LibraryBackup.decode(encoded))
        assertEquals(collected.metronomeByScore, decoded.metronomeByScore)

        // 旧 score id 经 legacy 迁移后，按新 id 写回；本机别的曲目和未提到的设置保留。
        val scoreBytes = readBundledAsset(BundledLibrary.assetPath(BundledLibrary.entries.first()))!!
        val legacyId = "旧#节拍器"
        val library = UserLibrary(BackupMemoryUserStore())
        val restoreSettings = InMemoryScoreAnnotationSettings(
            initialMetronomeScoreSettings = encodeMetronomeScoreSettings(
                mapOf("local-only" to MetronomeSpec(bpm = 66, beatsPerBar = 3)),
            ),
        )
        val report = LibraryBackup.restore(
            BackupBundle(
                scores = listOf(BackupScore(legacyId, withScoreId(scoreBytes, legacyId))),
                metronomeByScore = mapOf(legacyId to second),
            ),
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            restoreSettings,
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.migratedScores)
        assertEquals(1, report.metronomeScores)
        val mappedId = library.entries().single().id
        assertTrue(mappedId.startsWith("legacy-"), mappedId)
        assertEquals(
            mapOf(
                "local-only" to MetronomeSpec(bpm = 66, beatsPerBar = 3),
                mappedId to second,
            ),
            decodeMetronomeScoreSettings(restoreSettings.loadMetronomeScoreSettings()),
        )

        // 旧备份没有 METROSCORE：照常可读/恢复，不能用空表抹掉本机已有的按曲节拍器。
        val legacy = assertNotNull(LibraryBackup.decode("GSBK1\n".encodeToByteArray()))
        assertTrue(legacy.metronomeByScore.isEmpty())
        val legacyReport = LibraryBackup.restore(
            legacy,
            library,
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            restoreSettings,
        )
        assertTrue(legacyReport.ok, legacyReport.errors.toString())
        assertEquals(0, legacyReport.metronomeScores)
        val afterLegacy = decodeMetronomeScoreSettings(restoreSettings.loadMetronomeScoreSettings())
        assertEquals(second, afterLegacy[mappedId])
        assertEquals(MetronomeSpec(bpm = 66, beatsPerBar = 3), afterLegacy["local-only"])
    }

    @Test
    fun r131ProofreadingPagesAreCollectedRestoredAndCanRebuildTheBook() {
        val sampleBytes = readBundledAsset(
            BundledLibrary.assetPath(BundledLibrary.entries.first()),
        )!!
        val sample = MusicXmlScoreParser().parse(sampleBytes, ScoreFormat.MUSICXML)
        val originalStore = BackupMemoryOriginalStore()
        val originalLibrary = OriginalLibrary(originalStore)
        val original = originalLibrary.import("八首小品合集.pdf", byteArrayOf(1, 2, 3, 4))
        val pageIndex = 0
        val editedPage = sample.copy(
            score_id = recognitionPageScoreId(original.id, pageIndex),
            meta = sample.meta.copy(source_note = "校对保存稿：已改第 5 小节的过拍低音"),
        )
        val sourceStore = BackupMemoryUserStore()
        val library = UserLibrary(sourceStore)
        assertTrue(library.writeRecognitionPage(original.id, pageIndex, editedPage))
        // 没有对应原谱的孤儿页缓存不能混进备份。
        assertTrue(
            library.writeRecognitionPage(
                "ghost-original",
                pageIndex,
                editedPage.copy(score_id = recognitionPageScoreId("ghost-original", pageIndex)),
            ),
        )

        val collected = LibraryBackup.collect(
            library = library,
            originalLibrary = originalLibrary,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = InMemoryScoreAnnotationSettings(),
        )
        assertEquals(1, collected.proofreadingPages.size)
        assertEquals(original.id, collected.proofreadingPages.single().originalId)
        assertEquals(pageIndex, collected.proofreadingPages.single().pageIndex)
        val decoded = assertNotNull(LibraryBackup.decode(LibraryBackup.encode(collected)))
        assertEquals(1, decoded.proofreadingPages.size)
        assertTrue(decoded.proofreadingPages.single().bytes.contentEquals(collected.proofreadingPages.single().bytes))

        val restoredStore = BackupMemoryUserStore()
        val restoredLibrary = UserLibrary(restoredStore)
        val restoredOriginalLibrary = OriginalLibrary(BackupMemoryOriginalStore())
        // 恢复不删除备份未提到的本机页：先放一页第 10 页（索引 9）的本地稿。
        assertTrue(
            restoredLibrary.writeRecognitionPage(
                original.id,
                9,
                editedPage.copy(score_id = recognitionPageScoreId(original.id, 9)),
            ),
        )
        val report = LibraryBackup.restore(
            bundle = decoded,
            library = restoredLibrary,
            originalLibrary = restoredOriginalLibrary,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = InMemoryScoreAnnotationSettings(),
        )
        assertTrue(report.ok, report.errors.toString())
        assertEquals(1, report.proofreadingPages)
        assertEquals(1, report.originals)
        val restoredId = restoredOriginalLibrary.entries().single().id
        assertEquals(original.id, restoredId, "原谱按内容哈希 id 恢复，页缓存仍挂在同一份原谱上")
        assertEquals(
            "校对保存稿：已改第 5 小节的过拍低音",
            assertNotNull(restoredLibrary.readRecognitionPage(restoredId, pageIndex)).meta.source_note,
        )
        assertTrue(
            restoredStore.read(recognitionPageScoreId(restoredId, pageIndex))!!
                .contentEquals(sourceStore.read(recognitionPageScoreId(original.id, pageIndex))!!),
            "恢复后的校对页应与备份时的页面字节一致",
        )
        assertNotNull(
            restoredLibrary.readRecognitionPage(restoredId, 9),
            "备份未提到的本机校对页不能被恢复流程删掉",
        )
        assertEquals(null, restoredLibrary.readRecognitionPage("ghost-original", pageIndex))
        assertTrue(restoredLibrary.hasAllRecognitionPagesFor(restoredId, 1))
        val rebuilt = assertNotNull(
            rebuildRecognitionBookInLibrary(
                library = restoredLibrary,
                originalId = restoredId,
                pageCount = 1,
                title = "八首小品合集",
            ),
        )
        assertEquals("mx-book-$restoredId", rebuilt.id)
    }

    @Test
    fun r131BadProofreadingPageOnRestoreIsReportedWithoutStoppingEverythingElse() {
        val originalStore = BackupMemoryOriginalStore()
        val original = OriginalLibrary(originalStore).import("原谱.pdf", byteArrayOf(7, 8, 9))
        val bundle = BackupBundle(
            originals = listOf(BackupOriginal(original.id, "原谱.pdf", byteArrayOf(7, 8, 9))),
            proofreadingPages = listOf(
                BackupProofreadingPage(original.id, 0, "not musicxml".encodeToByteArray()),
                BackupProofreadingPage(original.id, 1, byteArrayOf()),
            ),
        )
        val report = LibraryBackup.restore(
            bundle,
            UserLibrary(BackupMemoryUserStore()),
            OriginalLibrary(BackupMemoryOriginalStore()),
            BackupMemoryAnnotationStore(),
            InMemoryScoreAnnotationSettings(),
        )
        assertFalse(report.ok)
        assertEquals(0, report.proofreadingPages)
        assertEquals(1, report.originals)
        assertEquals(2, report.errors.size)
        // A-B04：每条坏项都能指回原谱名与页码，UI 不再只显示「N 项」让用户猜哪里没恢复。
        assertTrue(report.errors.any { it.contains("原谱「原谱.pdf」第 1 页") }, report.errors.toString())
        assertTrue(report.errors.any { it.contains("原谱「原谱.pdf」第 2 页") }, report.errors.toString())
        assertTrue(report.errors.all { it.contains("格式损坏或写入失败") }, report.errors.toString())
        assertFalse(original.id.isEmpty())
    }

    @Test
    fun r135MigratedProofreadingPagesFollowTheNewOriginalAndStayDeletable() {
        val originalLibrary = OriginalLibrary(BackupMemoryOriginalStore())
        val newOriginal = originalLibrary.import("整理后.pdf", byteArrayOf(9, 8, 7, 6))
        val oldOriginal = "1111111111111111"
        val library = UserLibrary(BackupMemoryUserStore())
        val sampleBytes = readBundledAsset(
            BundledLibrary.assetPath(BundledLibrary.entries.first()),
        )!!
        val sample = MusicXmlScoreParser().parse(sampleBytes, ScoreFormat.MUSICXML)
        assertTrue(library.writeRecognitionPage(oldOriginal, 0, sample))
        val oldBook = assertNotNull(
            rebuildRecognitionBookInLibrary(
                library,
                oldOriginal,
                1,
                sample.meta.title,
                bookScoreId = "mx-book-$oldOriginal",
            ),
        )
        assertEquals("mx-book-$oldOriginal", oldBook.id)

        val migrated = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal.id,
                oldPageCount = 1,
                newPageCount = newOriginal.pageCount,
                pages = listOf(OriginalPagePlacement(0)),
                existingBookScoreId = oldBook.id,
                title = sample.meta.title,
            ),
        )
        assertTrue(migrated.bookRebuilt)
        assertEquals(oldBook.id, migrated.bookScoreId)
        assertEquals(setOf(newOriginal.id), library.recognitionPageSnapshots().map { it.originalId }.toSet())
        // rewritePages 会同步把链接键迁到新原谱 id，值仍指向原来那份整本曲目。
        assertTrue(originalLibrary.link(newOriginal.id, oldBook.id, 0))

        // 备份按「当前仍存在的原谱 id」筛选；文本若还挂旧 id 就会在这里被当孤儿丢掉。
        val collected = LibraryBackup.collect(
            library = library,
            originalLibrary = originalLibrary,
            annotationStore = BackupMemoryAnnotationStore(),
            settings = InMemoryScoreAnnotationSettings(),
        )
        assertEquals(listOf(newOriginal.id), collected.proofreadingPages.map { it.originalId })
        assertEquals(newOriginal.id, collected.originals.single().id)
        assertTrue(collected.links.any { (key, scoreId) ->
            key.startsWith(newOriginal.id) && scoreId == oldBook.id
        })

        // 删除新原谱时按当前 id 能清干净，旧 id 不再留下会复活的校对稿。
        assertEquals(1, library.clearRecognitionPagesFor(newOriginal.id))
        assertTrue(library.recognitionPageSnapshots().isEmpty())
        assertFalse(library.hasAllRecognitionPagesFor(oldOriginal, 1))
        assertEquals(listOf(oldBook.id), library.entries().map { it.id }, "整本曲目不因原谱删除而消失")
    }

    @Test
    fun r185RestoringAnUnchangedProofreadingPageKeepsTheBackupBytesExact() {
        val originalLibrary = OriginalLibrary(BackupMemoryOriginalStore())
        val original = originalLibrary.import("原谱.pdf", byteArrayOf(4, 3, 2, 1))
        val pageIndex = 0
        val sampleBytes = readBundledAsset(
            BundledLibrary.assetPath(BundledLibrary.entries.first()),
        )!!
        val sample = MusicXmlScoreParser().parse(sampleBytes, ScoreFormat.MUSICXML)
        val pageScore = sample.copy(score_id = recognitionPageScoreId(original.id, pageIndex))
        val written = MusicXmlWriter.write(pageScore).encodeToByteArray()
        // A legal annotation is semantically ignored by the parser, while MusicXmlWriter
        // drops it. Re-serializing this backup page would therefore change the user's file.
        val backupBytes = written.decodeToString()
            .replace("</score-partwise>", "<!-- 用户校对稿原字节 -->\n</score-partwise>")
            .encodeToByteArray()
        assertEquals(pageScore.score_id, MusicXmlScoreParser().parse(backupBytes, ScoreFormat.MUSICXML).score_id)
        assertFalse(
            MusicXmlWriter.write(MusicXmlScoreParser().parse(backupBytes, ScoreFormat.MUSICXML))
                .encodeToByteArray().contentEquals(backupBytes),
            "the fixture must expose writer re-serialization",
        )

        val store = BackupMemoryUserStore()
        val library = UserLibrary(store)
        assertTrue(library.restoreRecognitionPage(original.id, pageIndex, backupBytes))
        assertTrue(
            store.read(recognitionPageScoreId(original.id, pageIndex))!!.contentEquals(backupBytes),
            "restoring an unchanged page must write the backup bytes back, not re-serialize them",
        )
        assertNotNull(library.readRecognitionPage(original.id, pageIndex))
    }

}
