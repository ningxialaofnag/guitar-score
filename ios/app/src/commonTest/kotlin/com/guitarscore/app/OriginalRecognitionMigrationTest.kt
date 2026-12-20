package com.guitarscore.app

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.FingeringSource
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class RecognitionMigrationStore : UserScoreStore {
    val files = linkedMapOf<String, ByteArray>()
    val pending = linkedMapOf<String, ByteArray>()
    var pendingWritesWork = true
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

    override fun readPendingBookMigration(bookScoreId: String): ByteArray? = pending[bookScoreId]?.copyOf()

    override fun writePendingBookMigration(bookScoreId: String, bytes: ByteArray): Boolean {
        if (!pendingWritesWork) return false
        pending[bookScoreId] = bytes.copyOf()
        return true
    }

    override fun deletePendingBookMigration(bookScoreId: String) {
        pending.remove(bookScoreId)
    }
}

private fun migrationPage(pitch: String) = MusicXmlScoreParser().parse(
    """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
          <note><pitch><step>$pitch</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
        </measure>
      </part>
    </score-partwise>
    """.trimIndent().encodeToByteArray(),
    ScoreFormat.MUSICXML,
)

private fun migrationPitches(library: UserLibrary, id: String) = assertNotNull(library.readScore(id))
    .measures.flatMap { it.voices }.flatMap { it.events }.map { it.pitch_name }

/** 一张长原谱页：32 个整小节，排版后一定自然溢出成多张指法谱页。 */
private fun migrationLongPage(): com.guitarscore.contract.Score = MusicXmlScoreParser().parse(
    buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<score-partwise version=\"4.0\">")
        append("<part-list><score-part id=\"P1\"><part-name>Guitar</part-name></score-part></part-list>")
        append("<part id=\"P1\">")
        for (measure in 0 until 32) {
            append("<measure number=\"${measure + 1}\">")
            if (measure == 0) {
                append("<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>")
            }
            append(
                "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>" +
                    "<voice>1</voice><type>whole</type></note>",
            )
            append("</measure>")
        }
        append("</part></score-partwise>")
    }.encodeToByteArray(),
    ScoreFormat.MUSICXML,
)

/**
 * R179：密集的 96 小节和弦页。真实求解的左手圈号会把每个系统垫高，
 * 空指法预演 5 页、实际阅读 6 页——与原谱整理后 9 页预演 / 11 页阅读同源。
 */
private fun migrationDensePage(): com.guitarscore.contract.Score = MusicXmlScoreParser().parse(
    buildString {
        val chords = listOf(
            listOf("C" to 3, "E" to 4, "G" to 4),
            listOf("A" to 2, "C" to 4, "E" to 4),
            listOf("D" to 3, "F" to 4, "A" to 4),
            listOf("E" to 2, "G" to 3, "B" to 3),
            listOf("F" to 2, "A" to 3, "C" to 4),
            listOf("G" to 2, "B" to 3, "D" to 4),
        )
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<score-partwise version=\"4.0\">")
        append("<part-list><score-part id=\"P1\"><part-name>Guitar</part-name></score-part></part-list>")
        append("<part id=\"P1\">")
        for (measure in 0 until 96) {
            append("<measure number=\"${measure + 1}\">")
            if (measure == 0) {
                append("<attributes><divisions>4</divisions><key><fifths>0</fifths></key>")
                append("<time><beats>4</beats><beat-type>4</beat-type></time></attributes>")
            }
            for (chordInMeasure in 0 until 4) {
                val chord = chords[(measure * 4 + chordInMeasure) % chords.size]
                for ((index, pitch) in chord.withIndex()) {
                    append("<note>")
                    if (index > 0) append("<chord/>")
                    append("<pitch><step>${pitch.first}</step><octave>${pitch.second}</octave></pitch>")
                    append("<duration>4</duration><voice>1</voice><type>quarter</type></note>")
                }
            }
            append("</measure>")
        }
        append("</part></score-partwise>")
    }.encodeToByteArray(),
    ScoreFormat.MUSICXML,
)

/**
 * R135：原谱调序、转正、移除或补页后，原谱 id 会因内容哈希改变；旧 id 下的逐页校对稿
 * 必须跟着页走。已建立整本的 score_id 保持稳定，不能丢书签、进度与指法日志的宿主。
 */
class OriginalRecognitionMigrationTest {
    private val oldOriginal = "aaaaaaaaaaaaaaaa"
    private val newOriginal = "bbbbbbbbbbbbbbbb"
    private val oldBook = "mx-book-$oldOriginal"

    private fun libraryWithOldThreePagesBook(): UserLibrary {
        val library = UserLibrary(RecognitionMigrationStore())
        assertTrue(library.writeRecognitionPage(oldOriginal, 0, migrationPage("E")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 1, migrationPage("A")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 2, migrationPage("D")))
        val book = assertNotNull(
            rebuildRecognitionBookInLibrary(
                library,
                oldOriginal,
                3,
                "三页夹具",
                bookScoreId = oldBook,
            ),
        )
        assertEquals(oldBook, book.id)
        assertEquals(listOf("E4", "A4", "D4"), migrationPitches(library, oldBook))
        return library
    }

    @Test
    fun reorderedOriginalMovesSavedPagesAndKeepsTheExistingBookId() {
        val library = libraryWithOldThreePagesBook()
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 3,
                newPageCount = 3,
                pages = listOf(
                    OriginalPagePlacement(2),
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(1),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        assertEquals(3, moved.migratedPages)
        assertEquals(0, moved.droppedPages)
        assertTrue(moved.allPagesSaved)
        assertTrue(moved.bookRebuilt)
        assertEquals(oldBook, moved.bookScoreId)

        // 旧 id 的页缓存已全部搬空；新 id 按页序保存的是旧 3、旧 1、旧 2 页的原稿。
        val snapshots = library.recognitionPageSnapshots()
        assertEquals(setOf(newOriginal), snapshots.map { it.originalId }.toSet())
        assertEquals(listOf(0, 1, 2), snapshots.map { it.pageIndex })
        assertEquals(
            listOf("D4", "E4", "A4"),
            snapshots.map { snapshot ->
                assertNotNull(library.readRecognitionPage(snapshot.originalId, snapshot.pageIndex))
                    .measures.single().voices.single().events.single().pitch_name
            },
        )

        // 整本还是同一张曲目卡、同一个 id，但内容和原谱新页序一致；没有另生新 id。
        assertEquals(listOf(oldBook), library.entries().map { it.id })
        assertEquals(listOf("D4", "E4", "A4"), migrationPitches(library, oldBook))
        assertEquals(oldBook, assertNotNull(library.readScore(oldBook)).score_id)
        assertFalse(library.contains("mx-book-$newOriginal"))
        assertFalse(library.hasAllRecognitionPagesFor(oldOriginal, 3))

        // 以后清校对 USER 时仍能按同一个整本 id 重合成，不会被写成另一份新曲目。
        val savedPage = assertNotNull(library.readRecognitionPage(newOriginal, 1))
        val editedPage = savedPage.copy(
            score_revision = savedPage.score_revision + 1,
            measures = savedPage.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        event.copy(
                            string_id = 2,
                            fret = 5,
                            left_finger = 1,
                            right_finger = "m",
                            fingering_source = FingeringSource.USER,
                        )
                    })
                })
            },
        )
        assertTrue(library.writeRecognitionPage(newOriginal, 1, editedPage))
        assertEquals(
            true,
            clearProofreadingUserFingeringsInLibrary(library, oldBook, newOriginal, 3, "三页夹具"),
        )
        assertEquals(listOf(oldBook), library.entries().map { it.id })
        assertEquals(listOf("D4", "E4", "A4"), migrationPitches(library, oldBook))
    }

    @Test
    fun removedPageDropsOnlyItsSavedPageAndRebuildsTheRemainingBook() {
        val library = libraryWithOldThreePagesBook()
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 3,
                newPageCount = 2,
                pages = listOf(
                    OriginalPagePlacement(2, quarterTurns = 1),
                    OriginalPagePlacement(0),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        assertEquals(2, moved.migratedPages)
        assertEquals(1, moved.droppedPages)
        assertTrue(moved.bookRebuilt)
        assertTrue(moved.allPagesSaved)
        assertEquals(setOf(0, 1), library.recognitionPageSnapshots().map { it.pageIndex }.toSet())
        assertEquals(listOf("D4", "E4"), migrationPitches(library, oldBook))
        assertEquals(listOf(oldBook), library.entries().map { it.id })
        assertFalse(library.hasAllRecognitionPagesFor(oldOriginal, 3))
    }

    @Test
    fun appendedPageWaitsForItsOwnRecognitionThenReusesTheSameBookId() {
        val library = libraryWithOldThreePagesBook()
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 3,
                newPageCount = 4,
                pages = listOf(
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(1),
                    OriginalPagePlacement(2),
                    OriginalPagePlacement(3),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        assertEquals(3, moved.migratedPages)
        assertEquals(0, moved.droppedPages)
        assertFalse(moved.allPagesSaved, "新补的第 4 页还没有识别结果，不能发布半本")
        assertFalse(moved.bookRebuilt)
        assertEquals(oldBook, moved.bookScoreId)
        assertTrue(library.writeRecognitionPage(newOriginal, 3, migrationPage("G")))

        // 新页完成后再合成：沿用旧整本 id，而不是新造 mx-book-<新原谱id> 让旧书签失联。
        val rebuilt = assertNotNull(
            rebuildRecognitionBookInLibrary(
                library,
                newOriginal,
                4,
                "三页夹具",
                bookScoreId = oldBook,
            ),
        )
        assertEquals(oldBook, rebuilt.id)
        assertEquals(listOf(oldBook), library.entries().map { it.id })
        assertEquals(listOf("E4", "A4", "D4", "G4"), migrationPitches(library, oldBook))
        assertNull(library.readRecognitionPage(oldOriginal, 0), "旧 id 不能留残页")
    }
}

/**
 * R136：整本沿用旧 id 还不够。页序变了以后，按页号记的书签 / 续读 / 滚动 /
 * 半页分隔和按 note id 记的指法修改，都要跟到新页序和新编号上的同一个内容。
 */
class OriginalBookReaderStateMigrationTest {
    private val oldOriginal = "aaaaaaaaaaaaaaaa"
    private val newOriginal = "bbbbbbbbbbbbbbbb"
    private val oldBook = "mx-book-$oldOriginal"
    private val otherBook = "mx-other-book"

    private fun libraryWithOldThreePagesBook(): UserLibrary {
        val library = UserLibrary(RecognitionMigrationStore())
        assertTrue(library.writeRecognitionPage(oldOriginal, 0, migrationPage("E")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 1, migrationPage("A")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 2, migrationPage("D")))
        assertNotNull(
            rebuildRecognitionBookInLibrary(library, oldOriginal, 3, "三页夹具", bookScoreId = oldBook),
        )
        return library
    }

    private fun noteIdByPitch(score: com.guitarscore.contract.Score): Map<String, String> =
        score.measures
            .flatMap { it.voices }
            .flatMap { it.events }
            .associate { it.note_id to (it.pitch_name ?: "rest") }

    private fun opNoteIds(ops: List<FingeringEditOp>): List<String> = ops.map { op ->
        when (op) {
            is FingeringEditOp.Apply -> op.noteId
            is FingeringEditOp.Lock -> op.noteId
            is FingeringEditOp.Unlock -> op.noteId
            is FingeringEditOp.RightFinger -> op.noteId
        }
    }

    @Test
    fun reorderedSpillingPageMigratesBookmarksAndPositionWithTheActualReaderLayout() {
        val library = UserLibrary(RecognitionMigrationStore())
        assertTrue(library.writeRecognitionPage(oldOriginal, 0, migrationDensePage()))
        assertTrue(library.writeRecognitionPage(oldOriginal, 1, migrationPage("E")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 2, migrationPage("D")))
        assertNotNull(
            rebuildRecognitionBookInLibrary(library, oldOriginal, 3, "密集页夹具", bookScoreId = oldBook),
        )
        val oldScore = assertNotNull(library.readScore(oldBook))
        val oldEntry = LibraryEntry(oldBook, "密集页夹具", "", "", LibrarySource.USER)
        val oldReader = ScoreDocumentBuilder.buildEditHost(
            oldEntry,
            assertNotNull(library.readScoreMusicXml(oldBook)).encodeToByteArray(),
        ).document
        val oldStarts = bookPageStartMeasures(oldScore)
        assertEquals(listOf(0, 96, 97), oldStarts)
        val oldLayout = oldReader.layout
        val firstNonDense = oldLayout.pages.indexOfFirst { page ->
            page.systems.any { it.measure_span.to >= oldStarts[1] }
        }
        val lastDensePage = (firstNonDense - 1).coerceAtLeast(0)
        assertTrue(lastDensePage >= 2, "密集长页在实际阅读排版中应溢出多页")
        assertTrue(
            oldReader.pageCount > lastDensePage + 2,
            "指法测量把长页多排了一页；不能沿用空指法预演页数",
        )

        // 在真实阅读页上种书签和续读位置；这两个页号只按实际 11/8 页布局才有意义。
        val seededBookmarks = setOf(lastDensePage - 1, lastDensePage)
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(mapOf(oldBook to seededBookmarks)),
            initialReaderPositions = encodeReaderPositions(mapOf(oldBook to lastDensePage)),
        )
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 3,
                newPageCount = 3,
                pages = listOf(
                    OriginalPagePlacement(2),
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(1),
                ),
                existingBookScoreId = oldBook,
                title = "密集页夹具",
            ),
        )
        val pageMap = assertNotNull(moved.readerPageMap)
        val newScore = assertNotNull(library.readScore(oldBook))
        val newReader = ScoreDocumentBuilder.buildEditHost(
            oldEntry,
            assertNotNull(library.readScoreMusicXml(oldBook)).encodeToByteArray(),
        ).document
        assertEquals(oldReader.pageCount, pageMap.oldLayoutPageCount)
        assertEquals(newReader.pageCount, pageMap.newLayoutPageCount)
        assertTrue(pageMap.oldLayoutPageCount > 1 && pageMap.newLayoutPageCount > 1)

        val newStarts = bookPageStartMeasures(newScore)
        val newDenseIndex = 1
        fun expectedNewPage(oldPage: Int): Int {
            val firstMeasure = oldLayout.pages[oldPage].systems.first().measure_span.from
            val target = firstMeasure - oldStarts[0] + newStarts[newDenseIndex]
            return newReader.layout.pages.indexOfFirst { page ->
                page.systems.any { it.measure_span.from <= target && target <= it.measure_span.to }
            }
        }

        val expectedBookmarks = seededBookmarks.map(::expectedNewPage).toSet()
        assertEquals(expectedNewPage(lastDensePage), pageMap.retained[lastDensePage])
        val report = migrateLinkedBookReaderStateAfterPageEdit(settings, oldBook, pageMap)
        assertTrue(report.bookmarks)
        assertTrue(report.position)
        assertEquals(
            expectedBookmarks,
            decodeReaderBookmarks(settings.loadReaderBookmarks())[oldBook],
        )
        assertEquals(expectedNewPage(lastDensePage), decodeReaderPositions(settings.loadReaderPositions())[oldBook])
    }

    @Test
    fun reorderedBookMovesPageStateAndFingeringOpsToTheSameContent() {
        val library = libraryWithOldThreePagesBook()
        val oldScore = assertNotNull(library.readScore(oldBook))
        val oldPitches = noteIdByPitch(oldScore)
        val note0 = oldPitches.entries.first { it.value == "E4" }.key
        val note1 = oldPitches.entries.first { it.value == "A4" }.key
        val note2 = oldPitches.entries.first { it.value == "D4" }.key
        assertEquals(3, setOf(note0, note1, note2).size)

        val scroll0 = ReaderPageScroll(10, 11)
        val scroll2 = ReaderPageScroll(30, 31)
        val otherScroll = ReaderPageScroll(90, 91)
        val ops = listOf(
            FingeringEditOp.Apply(note0, 3, 2, 1),
            FingeringEditOp.RightFinger(note1, "i"),
            FingeringEditOp.Lock(note2),
            FingeringEditOp.Apply("n1-99-0", 1, 0, null),
        )
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(
                mapOf(
                    oldBook to setOf(0, 2),
                    otherBook to setOf(2),
                    originalReaderBookmarkKey(oldOriginal) to setOf(0, 1),
                ),
            ),
            initialReaderPositions = encodeReaderPositions(mapOf(oldBook to 1, otherBook to 2)),
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(oldBook to mapOf(0 to scroll0, 2 to scroll2), otherBook to mapOf(2 to otherScroll)),
            ),
            initialHalfPageSplits = encodeReaderHalfPageSplits(
                mapOf(oldBook to mapOf(0 to 0.3f, 1 to 0.4f, 2 to 0.7f), otherBook to mapOf(1 to 0.6f)),
            ),
            initialFingeringEditLogs = mapOf(oldBook to encodeFingeringEditLog(ops)),
        )

        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 3,
                newPageCount = 3,
                pages = listOf(
                    OriginalPagePlacement(2),
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(1),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        val pageMap = assertNotNull(moved.readerPageMap, "重合成后应给出阅读态映射")
        assertEquals(mapOf(0 to 1, 1 to 2, 2 to 0), pageMap.retained)
        assertEquals(3, pageMap.oldLayoutPageCount)
        assertEquals(3, pageMap.newLayoutPageCount)
        assertTrue(pageMap.noteIdsComplete)
        assertEquals(3, pageMap.noteIds.size)
        assertEquals("E4", pageMap.noteIds[note0]?.let { noteIdByPitch(assertNotNull(library.readScore(oldBook)))[it] })
        assertEquals("A4", pageMap.noteIds[note1]?.let { noteIdByPitch(assertNotNull(library.readScore(oldBook)))[it] })
        assertEquals("D4", pageMap.noteIds[note2]?.let { noteIdByPitch(assertNotNull(library.readScore(oldBook)))[it] })

        val report = migrateLinkedBookReaderStateAfterPageEdit(settings, oldBook, pageMap)
        assertTrue(report.bookmarks)
        assertTrue(report.position)
        assertTrue(report.scrolls)
        assertTrue(report.halfPageSplits)
        assertTrue(report.fingeringOps)
        assertTrue(report.any)

        val bookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks())
        assertEquals(setOf(0, 1), bookmarks[oldBook])
        assertEquals(setOf(2), bookmarks[otherBook])
        assertEquals(setOf(0, 1), bookmarks[originalReaderBookmarkKey(oldOriginal)])
        assertEquals(2, decodeReaderPositions(settings.loadReaderPositions())[oldBook])
        assertEquals(2, decodeReaderPositions(settings.loadReaderPositions())[otherBook])
        assertEquals(
            mapOf(1 to scroll0, 0 to scroll2),
            decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())[oldBook],
        )
        assertEquals(
            mapOf(2 to otherScroll),
            decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())[otherBook],
        )
        // 旧 0→新 1、旧 1→新 2 仍相邻，旧 0 那条边界保留；旧 1 的下一页不再是旧 2，丢掉。
        assertEquals(
            mapOf(1 to 0.3f),
            decodeReaderHalfPageSplits(settings.loadHalfPageSplits())[oldBook],
        )
        assertEquals(mapOf(1 to 0.6f), decodeReaderHalfPageSplits(settings.loadHalfPageSplits())[otherBook])

        val afterOps = decodeFingeringEditLog(settings.loadFingeringEditLog(oldBook))
        assertEquals(
            listOf(pageMap.noteIds[note0], pageMap.noteIds[note1], pageMap.noteIds[note2]),
            opNoteIds(afterOps),
        )
        assertTrue(afterOps[0] is FingeringEditOp.Apply)
        assertEquals("i", (afterOps[1] as FingeringEditOp.RightFinger).finger)
        assertTrue(afterOps[2] is FingeringEditOp.Lock)
    }

    @Test
    fun removedPageDropsItsStateAndMovesReadingPositionToNearestRemainingPage() {
        val library = libraryWithOldThreePagesBook()
        val oldScore = assertNotNull(library.readScore(oldBook))
        val oldPitches = noteIdByPitch(oldScore)
        val note0 = oldPitches.entries.first { it.value == "E4" }.key
        val note1 = oldPitches.entries.first { it.value == "A4" }.key
        val note2 = oldPitches.entries.first { it.value == "D4" }.key

        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(mapOf(oldBook to setOf(0, 1, 2))),
            initialReaderPositions = encodeReaderPositions(mapOf(oldBook to 1)),
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(oldBook to mapOf(0 to ReaderPageScroll(1, 1), 1 to ReaderPageScroll(2, 2))),
            ),
            initialHalfPageSplits = encodeReaderHalfPageSplits(
                mapOf(oldBook to mapOf(0 to 0.3f, 1 to 0.4f)),
            ),
            initialFingeringEditLogs = mapOf(
                oldBook to encodeFingeringEditLog(
                    listOf(
                        FingeringEditOp.RightFinger(note0, "a"),
                        FingeringEditOp.Lock(note1),
                        FingeringEditOp.Apply(note2, 4, 0, null),
                    ),
                ),
            ),
        )

        // 删掉中间旧第 2 页（A4），剩下 E4、D4，顺序不变。
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 3,
                newPageCount = 2,
                pages = listOf(OriginalPagePlacement(0), OriginalPagePlacement(2)),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        val pageMap = assertNotNull(moved.readerPageMap)
        assertEquals(mapOf(0 to 0, 2 to 1), pageMap.retained)
        assertEquals(0, pageMap.fallback[1], "被移除页的续读位置落到最近的保留页开头")
        assertTrue(pageMap.noteIdsComplete)
        assertEquals(2, pageMap.noteIds.size)
        assertFalse(note1 in pageMap.noteIds, "被移除页的音符不再有映射")

        val report = migrateLinkedBookReaderStateAfterPageEdit(settings, oldBook, pageMap)
        assertTrue(report.position)
        assertTrue(report.fingeringOps)
        assertEquals(setOf(0, 1), decodeReaderBookmarks(settings.loadReaderBookmarks())[oldBook])
        assertEquals(0, decodeReaderPositions(settings.loadReaderPositions())[oldBook])
        assertEquals(
            mapOf(0 to ReaderPageScroll(1, 1)),
            decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())[oldBook],
        )
        assertEquals(emptyMap(), decodeReaderHalfPageSplits(settings.loadHalfPageSplits())[oldBook].orEmpty())

        val afterOps = decodeFingeringEditLog(settings.loadFingeringEditLog(oldBook))
        assertEquals(listOf(pageMap.noteIds[note0], pageMap.noteIds[note2]), opNoteIds(afterOps))
        assertEquals("a", (afterOps[0] as FingeringEditOp.RightFinger).finger)
        assertEquals(4, (afterOps[1] as FingeringEditOp.Apply).stringNumber)
        assertEquals(0, (afterOps[1] as FingeringEditOp.Apply).fret)
    }

    @Test
    fun spilledOriginalPageMapsEachLayoutPageByContentNotByOriginalPageNumber() {
        val library = UserLibrary(RecognitionMigrationStore())
        assertTrue(library.writeRecognitionPage(oldOriginal, 0, migrationLongPage()))
        assertTrue(library.writeRecognitionPage(oldOriginal, 1, migrationPage("E")))
        assertNotNull(
            rebuildRecognitionBookInLibrary(library, oldOriginal, 2, "溢出夹具", bookScoreId = oldBook),
        )
        val oldScore = assertNotNull(library.readScore(oldBook))
        val oldLayout = ScoreDocumentBuilder.pageMappingLayout(oldScore)
        val oldOriginalStarts = bookPageStartMeasures(oldScore)
        assertEquals(listOf(0, 32), oldOriginalStarts)
        assertTrue(oldLayout.pages.size >= 3, "32 个整小节的第 1 张原谱页应溢出到至少 2 张排版页")
        val oldFirstPageLayoutPages = originalPageToLayoutPage(oldScore, oldLayout)[0]
        assertEquals(0, oldFirstPageLayoutPages)
        assertEquals(oldLayout.pages.size - 1, originalPageToLayoutPage(oldScore, oldLayout)[1])
        val secondOriginalOldLayout = oldOriginalStarts[1].let { measureCount ->
            oldLayout.pages.indexOfFirst { page -> page.systems.any { it.measure_span.from >= measureCount } }
        }
        assertEquals(oldLayout.pages.size - 1, secondOriginalOldLayout)

        // 把旧第 2 张原谱（E4，单页）移到第 1 张；旧第 1 张长页整体后移，仍溢成同样多页。
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = newOriginal,
                oldPageCount = 2,
                newPageCount = 2,
                pages = listOf(OriginalPagePlacement(1), OriginalPagePlacement(0)),
                existingBookScoreId = oldBook,
                title = "溢出夹具",
            ),
        )
        val pageMap = assertNotNull(moved.readerPageMap)
        val newScore = assertNotNull(library.readScore(oldBook))
        val newLayout = ScoreDocumentBuilder.pageMappingLayout(newScore)
        assertEquals(oldLayout.pages.size, newLayout.pages.size)
        val spillOldPages = oldFirstPageLayoutPages until secondOriginalOldLayout
        assertEquals(secondOriginalOldLayout - oldFirstPageLayoutPages, spillOldPages.count())
        assertEquals(secondOriginalOldLayout + 1, pageMap.newLayoutPageCount)
        for (oldPage in spillOldPages) {
            assertEquals(oldPage + 1, pageMap.retained[oldPage], "旧长页第 $oldPage 张排版页应整体后移一张")
        }
        assertEquals(0, pageMap.retained[secondOriginalOldLayout], "旧单页 E4 移到第 1 张")
        assertEquals(oldLayout.pages.size, pageMap.retained.size)
        assertTrue(pageMap.noteIdsComplete)
        assertEquals(oldLayout.pages.size, pageMap.newLayoutPageCount)
    }

    @Test
    fun incompleteNoteMappingLeavesFingeringLogUntouchedInsteadOfGuessing() {
        val ops = listOf(
            FingeringEditOp.Apply("n1-0-1", 5, 5, 3),
            FingeringEditOp.Lock("n1-2-1"),
        )
        val uncertain = BookPageReaderMap(
            oldLayoutPageCount = 3,
            newLayoutPageCount = 3,
            retained = emptyMap(),
            fallback = emptyMap(),
            noteIds = emptyMap(),
            noteIdsComplete = false,
        )
        assertEquals(ops, fingeringOpsAfterBookPageEdit(ops, uncertain))
    }
}

/**
 * R137：补入的新原谱页还没识别完时，整本不能重合成；改前整本的随页状态要等到
 * 新页到齐、整本真正写回时，再按最终页序与 note_id 一次搬完。
 */
class DeferredBookReaderMigrationTest {
    private val oldOriginal = "aaaaaaaaaaaaaaaa"
    private val secondOriginal = "bbbbbbbbbbbbbbbb"
    private val thirdOriginal = "cccccccccccccccc"
    private val oldBook = "mx-book-$oldOriginal"

    private fun setup(): Triple<UserLibrary, RecognitionMigrationStore, InMemoryScoreAnnotationSettings> {
        val store = RecognitionMigrationStore()
        val library = UserLibrary(store)
        assertTrue(library.writeRecognitionPage(oldOriginal, 0, migrationPage("E")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 1, migrationPage("A")))
        assertTrue(library.writeRecognitionPage(oldOriginal, 2, migrationPage("D")))
        assertNotNull(
            rebuildRecognitionBookInLibrary(library, oldOriginal, 3, "三页夹具", bookScoreId = oldBook),
        )
        val oldScore = assertNotNull(library.readScore(oldBook))
        val byPitch = oldScore.measures.flatMap { it.voices }.flatMap { it.events }
            .associate { event -> assertNotNull(event.pitch_name) to event.note_id }
        val settings = InMemoryScoreAnnotationSettings(
            initialReaderBookmarks = encodeReaderBookmarks(
                mapOf(oldBook to setOf(0, 2), "mx-other" to setOf(1)),
            ),
            initialReaderPositions = encodeReaderPositions(mapOf(oldBook to 1, "mx-other" to 0)),
            initialReaderScrollPreferences = encodeReaderScrollPreferences(
                mapOf(oldBook to mapOf(0 to ReaderPageScroll(10, 11), 2 to ReaderPageScroll(30, 31))),
            ),
            initialHalfPageSplits = encodeReaderHalfPageSplits(
                mapOf(oldBook to mapOf(0 to 0.3f, 1 to 0.4f), "mx-other" to mapOf(0 to 0.6f)),
            ),
            initialFingeringEditLogs = mapOf(
                oldBook to encodeFingeringEditLog(
                    listOf(
                        FingeringEditOp.Apply(byPitch.getValue("E4"), 5, 5, 3),
                        FingeringEditOp.RightFinger(byPitch.getValue("A4"), "i"),
                        FingeringEditOp.Lock(byPitch.getValue("D4")),
                    ),
                ),
            ),
        )
        return Triple(library, store, settings)
    }

    private fun noteIdsByPitch(library: UserLibrary): Map<String, String> =
        assertNotNull(library.readScore(oldBook)).measures
            .flatMap { it.voices }.flatMap { it.events }
            .associate { assertNotNull(it.pitch_name) to it.note_id }

    private fun opNoteIds(ops: List<FingeringEditOp>): List<String> = ops.map { op ->
        when (op) {
            is FingeringEditOp.Apply -> op.noteId
            is FingeringEditOp.Lock -> op.noteId
            is FingeringEditOp.Unlock -> op.noteId
            is FingeringEditOp.RightFinger -> op.noteId
        }
    }

    @Test
    fun insertedUnrecognizedPageAppliesBaselineReaderStateWhenTheBookFinallyArrives() {
        val (library, store, settings) = setup()

        // 补入的 G4 页插到最前（来源 3），三张旧页依次后移；新页暂无识别稿。
        val first = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = secondOriginal,
                oldPageCount = 3,
                newPageCount = 4,
                pages = listOf(
                    OriginalPagePlacement(3),
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(1),
                    OriginalPagePlacement(2),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        assertFalse(first.allPagesSaved)
        assertFalse(first.bookRebuilt)
        assertNull(first.readerPageMap, "整本还没重合成，不能提前套旧页号")
        assertTrue(first.readerMigrationDeferred)
        assertTrue(first.readerMigrationDeferralSaved)
        assertTrue(store.pending.containsKey(oldBook))
        val pending = assertNotNull(decodePendingBookReaderMigration(store.pending[oldBook]!!.decodeToString()))
        assertEquals(oldBook, pending.bookScoreId)
        assertEquals(3, pending.oldPageCount)
        assertEquals(listOf(null, 0, 1, 2), pending.baselineSourceByCurrentPage)
        assertEquals(listOf("E4", "A4", "D4"), migrationPitches(library, oldBook), "整本仍停在改前内容")

        // 新页识别结果到齐，整本才以同一 id 重合成 [G4,E4,A4,D4]。
        assertTrue(library.writeRecognitionPage(secondOriginal, 0, migrationPage("G")))
        val rebuilt = assertNotNull(
            rebuildRecognitionBookInLibrary(library, secondOriginal, 4, "三页夹具", bookScoreId = oldBook),
        )
        assertEquals(oldBook, rebuilt.id)
        assertEquals(listOf("G4", "E4", "A4", "D4"), migrationPitches(library, oldBook))

        val report = assertNotNull(applyPendingBookReaderMigration(library, settings, oldBook))
        assertTrue(report.any)
        assertTrue(report.bookmarks)
        assertTrue(report.position)
        assertTrue(report.scrolls)
        assertTrue(report.halfPageSplits)
        assertTrue(report.fingeringOps)
        assertNull(store.pending[oldBook], "写下全部迁移后才清待办")
        assertNull(applyPendingBookReaderMigration(library, settings, oldBook), "同一待办只能消费一次")

        val bookmarks = decodeReaderBookmarks(settings.loadReaderBookmarks())
        assertEquals(setOf(1, 3), bookmarks[oldBook], "旧 E4 0→1、旧 D4 2→3")
        assertEquals(setOf(1), bookmarks["mx-other"])
        assertEquals(2, decodeReaderPositions(settings.loadReaderPositions())[oldBook], "旧 A4 1→2")
        assertEquals(
            mapOf(1 to ReaderPageScroll(10, 11), 3 to ReaderPageScroll(30, 31)),
            decodeReaderScrollPreferences(settings.loadReaderScrollPreferences())[oldBook],
        )
        assertEquals(
            mapOf(1 to 0.3f, 2 to 0.4f),
            decodeReaderHalfPageSplits(settings.loadHalfPageSplits())[oldBook],
            "旧 0→1、旧 1→2 仍相邻，两条半页分隔都要跟到新边界",
        )
        assertEquals(mapOf(0 to 0.6f), decodeReaderHalfPageSplits(settings.loadHalfPageSplits())["mx-other"])

        val newByPitch = noteIdsByPitch(library)
        val afterOps = decodeFingeringEditLog(settings.loadFingeringEditLog(oldBook))
        assertEquals(
            listOf(newByPitch.getValue("E4"), newByPitch.getValue("A4"), newByPitch.getValue("D4")),
            opNoteIds(afterOps),
        )
        assertTrue(afterOps[0] is FingeringEditOp.Apply)
        assertEquals("i", (afterOps[1] as FingeringEditOp.RightFinger).finger)
        assertTrue(afterOps[2] is FingeringEditOp.Lock)
    }

    @Test
    fun aSecondEditBeforeRecognitionComposesFromTheOriginalBaseline() {
        val (library, store, settings) = setup()
        assertTrue(
            assertNotNull(
                migrateRecognitionAfterOriginalPageEdit(
                    library = library,
                    oldOriginalId = oldOriginal,
                    newOriginalId = secondOriginal,
                    oldPageCount = 3,
                    newPageCount = 4,
                    pages = listOf(
                        OriginalPagePlacement(3),
                        OriginalPagePlacement(0),
                        OriginalPagePlacement(1),
                        OriginalPagePlacement(2),
                    ),
                    existingBookScoreId = oldBook,
                    title = "三页夹具",
                ),
            ).readerMigrationDeferred,
        )
        // 待办后当前顺序 [G,E,A,D]；再整理成 [E,G,D,A]（仍缺 G 的识别结果）。
        val second = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = secondOriginal,
                newOriginalId = thirdOriginal,
                oldPageCount = 4,
                newPageCount = 4,
                pages = listOf(
                    OriginalPagePlacement(1),
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(3),
                    OriginalPagePlacement(2),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        assertFalse(second.bookRebuilt)
        assertTrue(second.readerMigrationDeferred)
        assertTrue(second.readerMigrationDeferralSaved)
        val afterTwo = assertNotNull(decodePendingBookReaderMigration(store.pending[oldBook]!!.decodeToString()))
        assertEquals(listOf(0, null, 2, 1), afterTwo.baselineSourceByCurrentPage)

        assertTrue(library.writeRecognitionPage(thirdOriginal, 1, migrationPage("G")))
        assertNotNull(rebuildRecognitionBookInLibrary(library, thirdOriginal, 4, "三页夹具", bookScoreId = oldBook))
        assertEquals(listOf("E4", "G4", "D4", "A4"), migrationPitches(library, oldBook))
        val report = assertNotNull(applyPendingBookReaderMigration(library, settings, oldBook))
        assertTrue(report.position)
        assertTrue(report.fingeringOps)
        assertEquals(setOf(0, 2), decodeReaderBookmarks(settings.loadReaderBookmarks())[oldBook])
        assertEquals(3, decodeReaderPositions(settings.loadReaderPositions())[oldBook], "旧 A4 1→3")
        val newByPitch = noteIdsByPitch(library)
        assertEquals(
            listOf(
                newByPitch.getValue("E4"),
                newByPitch.getValue("A4"),
                newByPitch.getValue("D4"),
            ),
            opNoteIds(decodeFingeringEditLog(settings.loadFingeringEditLog(oldBook))),
        )
    }

    @Test
    fun deferralWriteFailureIsReportedAndLeavesNoPendingFile() {
        val (library, store, _) = setup()
        store.pendingWritesWork = false
        val moved = assertNotNull(
            migrateRecognitionAfterOriginalPageEdit(
                library = library,
                oldOriginalId = oldOriginal,
                newOriginalId = secondOriginal,
                oldPageCount = 3,
                newPageCount = 4,
                pages = listOf(
                    OriginalPagePlacement(0),
                    OriginalPagePlacement(1),
                    OriginalPagePlacement(2),
                    OriginalPagePlacement(3),
                ),
                existingBookScoreId = oldBook,
                title = "三页夹具",
            ),
        )
        assertTrue(moved.readerMigrationDeferred)
        assertFalse(moved.readerMigrationDeferralSaved)
        assertFalse(store.pending.containsKey(oldBook))
    }

    @Test
    fun pendingCodecRejectsTruncatedOrContradictoryRecordsAndDeleteCleansIt() {
        val valid = PendingBookReaderMigration(
            bookScoreId = oldBook,
            oldBookXml = "<score-partwise/>",
            oldPageCount = 3,
            baselineSourceByCurrentPage = listOf(null, 0, 2),
        )
        val text = encodePendingBookReaderMigration(valid)
        assertEquals(valid, decodePendingBookReaderMigration(text))
        assertNull(decodePendingBookReaderMigration("GBR2\n" + text.substringAfter('\n')))
        assertNull(decodePendingBookReaderMigration(text.replace("\n3\n-,0,2\n", "\n3\n0,0,2\n")))
        assertNull(decodePendingBookReaderMigration(text.replace("\n3\n-,0,2\n", "\n3\n9,-,2\n")))
        assertNull(decodePendingBookReaderMigration(text.substringBeforeLast('\n') + "\nnot-base64"))

        val store = RecognitionMigrationStore()
        val library = UserLibrary(store)
        assertNotNull(library.writeRecognitionPage(oldOriginal, 0, migrationPage("E")))
        assertNotNull(library.readRecognitionPage(oldOriginal, 0))
        assertTrue(library.writePendingBookMigration(oldBook, text.encodeToByteArray()))
        assertTrue(library.delete(oldBook))
        assertNull(store.pending[oldBook], "删除整本曲目要连它的内部待办一起清")

        // 坏字节不是合法 UTF-8 时也不能让读待办的保存路径抛异常。
        assertTrue(library.writePendingBookMigration(oldBook, byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
        assertNull(readPendingBookReaderMigration(library, oldBook))
    }
}
