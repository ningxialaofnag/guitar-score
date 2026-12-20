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
