package com.guitarscore.app

import com.guitarscore.app.omr.ProofreadingEdits
import com.guitarscore.app.omr.buildDirectRender
import com.guitarscore.app.omr.directAssignmentsByNote
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R132：校对改好的按法写进页缓存 / 整本 XML 后，重新从曲库打开仍必须是那个按法。
 *
 * 这里故意不只断言 XML 字段，而是再走一遍产品读取路径
 * [ScoreDocumentBuilder.buildEditHost]：求解器给出的自动按法不能把已保存的校对盖掉。
 */
class ProofreadingFingeringPersistenceTest {

    private val testEntry = LibraryEntry(
        id = "mx-book-abcdef0123456789",
        title = "两页校对夹具",
        composer = "",
        summary = "",
        source = LibrarySource.USER,
    )

    private fun parseScore(bytes: ByteArray): Score =
        MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)

    private fun notePage(step: String, octave: Int): ByteArray = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes>
                <divisions>1</divisions>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
              </attributes>
              <note><pitch><step>$step</step><octave>$octave</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent().encodeToByteArray()

    @Test
    fun manualFingeringSurvivesSaveToPageCacheAndReopen() {
        val originalBytes = notePage("E", 4)
        val original = parseScore(originalBytes)
        val before = ScoreDocumentBuilder.buildEditHost(testEntry, originalBytes)
        val row = before.rows().single()
        val alternative = before.optionsFor(row.noteId).firstOrNull {
            it.stringNumber != row.stringNumber || it.fret != row.fret
        }
        assertNotNull(alternative, "E4 应至少有一个与自动首选不同的按法，夹具才有效")
        val edited = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = original,
                noteId = row.noteId,
                leftFinger = alternative.leftFinger,
                stringNumber = alternative.stringNumber,
                rightLetter = "a",
                fret = alternative.fret,
            ),
            "人工写指法应被接受",
        )

        val saved = MusicXmlWriter.write(edited).encodeToByteArray()
        val reparsed = parseScore(saved)
        val reparsedNote = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == row.noteId }
        assertEquals(FingeringSource.USER, reparsedNote.fingering_source, "写读 MusicXML 后校对来源不能丢")
        assertEquals(alternative.stringNumber, reparsedNote.string_id)
        assertEquals(alternative.fret, reparsedNote.fret)
        assertEquals(alternative.leftFinger, reparsedNote.left_finger)
        assertEquals("a", reparsedNote.right_finger)

        // 再次回到校对工作台，排版读到的也必须是保存的按法（不是求解器的自动首选）。
        val directRender = buildDirectRender(reparsed)
        val directAssignment = assertNotNull(
            directAssignmentsByNote(directRender.fingering)[row.noteId],
        )
        assertEquals(alternative.stringNumber, directAssignment.string_id)
        assertEquals(alternative.fret, directAssignment.fret)
        assertEquals(alternative.leftFinger, directAssignment.left_finger)
        assertEquals("a", directAssignment.right_finger)

        val reopened = ScoreDocumentBuilder.buildEditHost(testEntry, saved)
        val reopenedRow = reopened.rows().single { it.noteId == row.noteId }
        assertEquals(alternative.stringNumber, reopenedRow.stringNumber, "重开曲库不能换回自动弦号")
        assertEquals(alternative.fret, reopenedRow.fret, "重开曲库不能换回自动品位")
        assertEquals(alternative.leftFinger, reopenedRow.leftFinger)
        assertEquals("a", reopenedRow.rightFinger)
    }

    @Test
    fun legacySavedFingeringWithoutSourceMarkerStillWinsOverAutoSolve() {
        val originalBytes = notePage("E", 4)
        val original = parseScore(originalBytes)
        val before = ScoreDocumentBuilder.buildEditHost(testEntry, originalBytes)
        val row = before.rows().single()
        val alternative = before.optionsFor(row.noteId).firstOrNull {
            it.stringNumber != row.stringNumber || it.fret != row.fret
        }
        assertNotNull(alternative, "E4 应至少有一个与自动首选不同的按法，夹具才有效")
        val edited = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = original,
                noteId = row.noteId,
                leftFinger = alternative.leftFinger,
                stringNumber = alternative.stringNumber,
                rightLetter = "i",
                fret = alternative.fret,
            ),
        )
        // R118–R131 的旧保存稿没有来源元数据。升级后打开旧数据也必须先认弦品。
        val legacyXml = MusicXmlWriter.write(edited)
            .lineSequence()
            .filterNot { it.contains("guitarscore.fingering_source.") }
            .joinToString("\n")
        val legacy = parseScore(legacyXml.encodeToByteArray())
        val legacyNote = legacy.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == row.noteId }
        kotlin.test.assertNull(legacyNote.fingering_source, "旧保存稿本来就没有来源标记")

        val reopened = ScoreDocumentBuilder.buildEditHost(testEntry, legacyXml.encodeToByteArray())
        val reopenedRow = reopened.rows().single { it.noteId == row.noteId }
        assertEquals(alternative.stringNumber, reopenedRow.stringNumber, "旧保存稿的弦号也不能被自动解换掉")
        assertEquals(alternative.fret, reopenedRow.fret, "旧保存稿的品位也不能被自动解换掉")
        assertEquals(alternative.leftFinger, reopenedRow.leftFinger)
        assertEquals("i", reopenedRow.rightFinger)
    }

    @Test
    fun proofreadingSaveDropsOnlyEditedNotesOldEditorOperations() {
        val ops = listOf(
            FingeringEditOp.Apply("n1-317-3", 2, 5, 2),
            FingeringEditOp.RightFinger("n1-317-3", "i"),
            FingeringEditOp.Lock("n1-317-3"),
            FingeringEditOp.Apply("n1-318-1", 3, 4, 1),
            FingeringEditOp.Apply("n1-317-4", 2, 5, 2),
            FingeringEditOp.Lock("n1-318-2"),
        )

        val kept = pruneFingeringEditOpsForProofreading(ops, setOf("n1-317-3"))

        // 被改的音：旧的改弦品、右手、固定都失效；同页别的音与其它小节不能误删。
        assertEquals(
            listOf(ops[3], ops[4], ops[5]),
            kept,
            "只清本次校对改过的整本 note id，不能误删相邻音或其它小节",
        )
        assertEquals(ops, pruneFingeringEditOpsForProofreading(ops, emptySet()), "没改指法不应动日志")
    }

    @Test
    fun mergedProofreadingSaveFindsRenumberedBookNoteIdForStaleLogPrune() {
        val page1 = parseScore(notePage("A", 4))
        val page2 = parseScore(notePage("E", 4))
        val oldBook = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(page1, page2), "两页校对夹具"))
        val oldParsed = parseScore(MusicXmlWriter.write(oldBook).encodeToByteArray())
        val localTarget = page2.measures.single().voices.single().events.single().note_id
        val editedPage2 = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = page2,
                noteId = localTarget,
                leftFinger = 2,
                stringNumber = 2,
                rightLetter = "m",
                fret = 5,
            ),
        )
        val newBook = assertNotNull(OmrBookMerger.merge("abcdef0123456789", listOf(page1, editedPage2), "两页校对夹具"))
        val newParsed = parseScore(MusicXmlWriter.write(newBook).encodeToByteArray())
        val target = newParsed.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.measure_index == 1 && !it.is_rest }

        val changed = changedFingeringNoteIds(oldParsed, newParsed)
        assertEquals(setOf(target.note_id), changed, "合并写读会重新编号，必须用解析后的整本 id")
        assertTrue(!target.note_id.startsWith("pg2-"), "实际整本 id 不是页缓存局部 id 加前缀")
        assertEquals(
            setOf(target.note_id),
            bookNoteIdsForPageUserFingerings(editedPage2, newParsed, page1.measures.size),
            "即使这次只是重存旧稿，也要把页内 USER 指法映到整本 note id，清掉旧日志",
        )
        val oldOps = listOf(
            FingeringEditOp.Apply(target.note_id, 4, 15, 1),
            FingeringEditOp.Apply("n1-318-1", 3, 4, 1),
        )
        assertEquals(
            listOf(oldOps[1]),
            pruneFingeringEditOpsForProofreading(oldOps, changed),
            "旧编辑日志中改过该音的记录必须被去除，别的音保留",
        )
    }

    @Test
    fun changedFingeringNoteIdsOnlyReportsFingeringChanges() {
        val original = parseScore(notePage("E", 4))
        val before = ScoreDocumentBuilder.buildEditHost(testEntry, notePage("E", 4))
        val row = before.rows().single()
        val alternative = assertNotNull(before.optionsFor(row.noteId).firstOrNull {
            it.stringNumber != row.stringNumber || it.fret != row.fret
        })
        val edited = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = original,
                noteId = row.noteId,
                leftFinger = alternative.leftFinger,
                stringNumber = alternative.stringNumber,
                rightLetter = "a",
                fret = alternative.fret,
            ),
        )

        assertEquals(emptySet(), changedFingeringNoteIds(original, original), "原样保存不应清日志")
        assertEquals(setOf(row.noteId), changedFingeringNoteIds(original, edited))
        assertEquals(emptySet(), changedFingeringNoteIds(edited, edited.copy(score_id = "renamed-only")))
    }

    @Test
    fun proofreadingUserFingeringStaysPinnedButALaterMainEditorEditStillWins() {
        val original = parseScore(notePage("E", 4))
        val autoHost = ScoreDocumentBuilder.buildEditHost(testEntry, notePage("E", 4))
        val autoRow = autoHost.rows().single()
        val proofreadAlternative = assertNotNull(autoHost.optionsFor(autoRow.noteId).firstOrNull {
            it.stringNumber != autoRow.stringNumber || it.fret != autoRow.fret
        })
        val edited = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = original,
                noteId = autoRow.noteId,
                leftFinger = proofreadAlternative.leftFinger,
                stringNumber = proofreadAlternative.stringNumber,
                rightLetter = "a",
                fret = proofreadAlternative.fret,
            ),
        )
        val savedXml = MusicXmlWriter.write(edited).encodeToByteArray()

        val reopened = ScoreDocumentBuilder.buildEditHost(testEntry, savedXml)
        val pinnedRow = reopened.rows().single()
        assertEquals(proofreadAlternative.stringNumber, pinnedRow.stringNumber)
        assertEquals(proofreadAlternative.fret, pinnedRow.fret)
        assertTrue(reopened.isLocked(autoRow.noteId), "校对保存的 USER 指法应进锁集，不能当普通自动值重算")

        // R133 前：没加锁，reSolveAll 会把刚校对的另一按法重新解回自动首选。
        reopened.reSolveAll()
        val afterResolve = reopened.rows().single()
        assertEquals(proofreadAlternative.stringNumber, afterResolve.stringNumber)
        assertEquals(proofreadAlternative.fret, afterResolve.fret)
        assertEquals(proofreadAlternative.leftFinger, afterResolve.leftFinger)

        // 校对之后再从主编辑页明确改了同一个音：新的操作仍应能覆盖，并保存重开生效。
        val laterAlternative = assertNotNull(reopened.optionsFor(autoRow.noteId).firstOrNull {
            it.stringNumber != proofreadAlternative.stringNumber || it.fret != proofreadAlternative.fret
        })
        assertIs<FingeringEditResult.Applied>(
            reopened.applyFingering(
                noteId = autoRow.noteId,
                stringNumber = laterAlternative.stringNumber,
                fret = laterAlternative.fret,
                leftFinger = laterAlternative.leftFinger,
            ),
        )
        val laterOps = reopened.editLog()
        assertEquals(1, laterOps.size)
        val reloaded = ScoreDocumentBuilder.buildEditHost(testEntry, savedXml)
        assertEquals(1, reloaded.restoreFingeringEditLog(laterOps))
        val finalRow = reloaded.rows().single()
        assertEquals(laterAlternative.stringNumber, finalRow.stringNumber)
        assertEquals(laterAlternative.fret, finalRow.fret)
        assertEquals(laterAlternative.leftFinger, finalRow.leftFinger)
    }

    @Test
    fun manualFingeringOnSecondPageSurvivesMergeSaveAndReopen() {
        val page1 = parseScore(notePage("A", 4))
        val page2 = parseScore(notePage("E", 4))
        val editedPage2 = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = page2,
                noteId = page2.measures.single().voices.single().events.single().note_id,
                leftFinger = 2,
                stringNumber = 2,
                rightLetter = "m",
                fret = 5,
            ),
            "E4 的第 2 弦 5 品应被接受",
        )
        val merged = assertNotNull(
            OmrBookMerger.merge("abcdef0123456789", listOf(page1, editedPage2), "两页校对夹具"),
        )
        val saved = MusicXmlWriter.write(merged).encodeToByteArray()
        val reparsed = parseScore(saved)
        val target = reparsed.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.measure_index == 1 && !it.is_rest }
        assertEquals(FingeringSource.USER, target.fingering_source, "整本合并写盘后第 2 页校对来源不能丢")
        assertEquals(2, target.string_id)
        assertEquals(5, target.fret)
        assertEquals(2, target.left_finger)
        assertEquals("m", target.right_finger)

        val reopened = ScoreDocumentBuilder.buildEditHost(testEntry, saved)
        val reopenedRows = reopened.rows()
        val reopenedRow = reopenedRows.singleOrNull { it.measureLabel == "2" }
            ?: error("找不到第 2 页的行：$reopenedRows")
        assertEquals(2, reopenedRow.stringNumber, "整本重开第 2 页仍应为校对时选的第 2 弦")
        assertEquals(5, reopenedRow.fret, "整本重开第 2 页仍应为校对时选的 5 品")
        assertEquals(2, reopenedRow.leftFinger)
        assertEquals("m", reopenedRow.rightFinger)
    }
}

private class ResetProofreadingMemoryStore : UserScoreStore {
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

class ProofreadingUserFingeringResetTest {

    private val entry = LibraryEntry(
        id = "mx-book-abcdef0123456789",
        title = "两页校对夹具",
        composer = "",
        summary = "",
        source = LibrarySource.USER,
    )

    private fun parse(bytes: ByteArray): Score =
        MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)

    private fun notePage(step: String, octave: Int): ByteArray = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes>
                <divisions>1</divisions>
                <time><beats>4</beats><beat-type>4</beat-type></time>
                <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
              </attributes>
              <note><pitch><step>$step</step><octave>$octave</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent().encodeToByteArray()

    @Test
    fun clearingUserFingeringsDropsOnlyUserMarkedValuesAndKeepsPrintedFingering() {
        val original = parse(notePage("E", 4))
        val host = ScoreDocumentBuilder.buildEditHost(entry, notePage("E", 4))
        val row = host.rows().single()
        val alternative = assertNotNull(host.optionsFor(row.noteId).firstOrNull {
            it.stringNumber != row.stringNumber || it.fret != row.fret
        })
        val edited = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = original,
                noteId = row.noteId,
                leftFinger = alternative.leftFinger,
                stringNumber = alternative.stringNumber,
                rightLetter = "a",
                fret = alternative.fret,
            ),
        )
        assertEquals(1, countProofreadingUserFingerings(edited))

        val cleared = assertNotNull(withoutProofreadingUserFingerings(edited))
        val event = cleared.measures.single().voices.single().events.single()
        assertEquals(edited.score_revision + 1, cleared.score_revision, "清洗要升修订号让缓存失效")
        assertNull(event.string_id)
        assertNull(event.fret)
        assertNull(event.left_finger)
        assertNull(event.right_finger)
        assertNull(event.fingering_source)
        assertEquals(0, countProofreadingUserFingerings(cleared))
        assertNull(withoutProofreadingUserFingerings(cleared), "没有 USER 可清时不重写也不升修订号")

        // 印刷圈号不是用户这次校对的选择；重置自动指法不应把原谱的印字一起抹掉。
        val printed = original.copy(
            measures = original.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { it.copy(
                        string_id = 2,
                        fret = 0,
                        left_finger = null,
                        right_finger = "i",
                        fingering_source = FingeringSource.ORIGINAL_PRINT,
                    ) })
                })
            },
        )
        assertNull(withoutProofreadingUserFingerings(printed), "印刷圈号必须原样保留")
        assertNull(printed.measures.single().voices.single().events.single().fingering_source?.let {
            if (it == FingeringSource.USER) "unexpected" else null
        })
    }

    @Test
    fun standaloneSavedProofreadingFingeringIsGoneAfterResetAndNoLongerInXml() {
        val library = UserLibrary(ResetProofreadingMemoryStore())
        val scoreId = "mx-standalone-proofread-reset"
        val original = parse(notePage("E", 4)).copy(score_id = scoreId)
        val autoHost = ScoreDocumentBuilder.buildEditHost(entry, MusicXmlWriter.write(original).encodeToByteArray())
        val autoRow = autoHost.rows().single()
        val alternative = assertNotNull(autoHost.optionsFor(autoRow.noteId).firstOrNull {
            it.stringNumber != autoRow.stringNumber || it.fret != autoRow.fret
        })
        val edited = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = original,
                noteId = autoRow.noteId,
                leftFinger = alternative.leftFinger,
                stringNumber = alternative.stringNumber,
                rightLetter = "m",
                fret = alternative.fret,
            ),
        )
        val savedEntry = library.importScore(MusicXmlWriter.write(edited).encodeToByteArray())
        assertEquals(scoreId, savedEntry.id)
        val loaded = ScoreDocumentBuilder.buildEditHost(savedEntry, assertNotNull(library.readBytes(savedEntry)))
        assertEquals(alternative.stringNumber, loaded.rows().single().stringNumber, "前提：校对保存值确实在曲库文件里")
        assertEquals(1, loaded.proofreadingUserFingeringCount)

        assertEquals(
            true,
            clearProofreadingUserFingeringsInLibrary(library, scoreId, originalId = null, originalPageCount = 0),
        )
        val clearedScore = assertNotNull(library.readScore(scoreId))
        assertEquals(0, countProofreadingUserFingerings(clearedScore))
        val afterBytes = assertNotNull(library.readBytes(savedEntry))
        assertTrue(!afterBytes.decodeToString().contains("guitarscore.fingering_source."), "USER 来源元数据也要随值一起清掉")
        val reopened = ScoreDocumentBuilder.buildEditHost(savedEntry, afterBytes)
        assertEquals(autoHost.rows(), reopened.rows(), "重开必须真的回到求解器最初的自动按法")
        assertEquals(0, reopened.proofreadingUserFingeringCount)
    }

    @Test
    fun twoPageBookResetClearsBookAndPageCachesAndReopensAsAuto() {
        val library = UserLibrary(ResetProofreadingMemoryStore())
        val originalId = "abcdef0123456789"
        val page1 = parse(notePage("A", 4))
        val page2 = parse(notePage("E", 4))
        val editedPage2 = assertNotNull(
            ProofreadingEdits.applyManualFingering(
                score = page2,
                noteId = page2.measures.single().voices.single().events.single().note_id,
                leftFinger = 2,
                stringNumber = 2,
                rightLetter = "m",
                fret = 5,
            ),
        )
        assertTrue(library.writeRecognitionPage(originalId, 0, page1))
        assertTrue(library.writeRecognitionPage(originalId, 1, editedPage2))
        val book = assertNotNull(rebuildRecognitionBookInLibrary(library, originalId, 2, "两页校对夹具"))
        assertEquals("mx-book-$originalId", book.id)
        val bookBefore = assertNotNull(library.readBytes(book))
        val withManual = ScoreDocumentBuilder.buildEditHost(book, bookBefore)
        val manualRow = withManual.rows().single { it.measureLabel == "2" }
        assertEquals(2, manualRow.stringNumber)
        assertEquals(5, manualRow.fret)
        assertEquals(1, withManual.proofreadingUserFingeringCount)

        val autoBook = assertNotNull(OmrBookMerger.merge(originalId, listOf(page1, page2), "两页校对夹具"))
        val autoHost = ScoreDocumentBuilder.buildEditHost(book, MusicXmlWriter.write(autoBook).encodeToByteArray())
        assertEquals(
            true,
            clearProofreadingUserFingeringsInLibrary(library, book.id, originalId, 2, "两页校对夹具"),
            "整本重置要同时改页缓存与当前整本",
        )

        val pageAfter = assertNotNull(library.readRecognitionPage(originalId, 1))
        assertEquals(0, countProofreadingUserFingerings(pageAfter), "原谱第 2 页下次识别/校对不能再读回旧 USER 按法")
        val bookAfter = assertNotNull(library.readScore(book.id))
        assertEquals(0, countProofreadingUserFingerings(bookAfter), "整本 XML 也不能残留旧 USER 按法")
        val reopened = ScoreDocumentBuilder.buildEditHost(book, assertNotNull(library.readBytes(book)))
        assertEquals(autoHost.rows(), reopened.rows(), "整本重开回到纯自动按法，而不是仍显示 2 弦 5 品")
        assertEquals(0, reopened.proofreadingUserFingeringCount)
    }
}
