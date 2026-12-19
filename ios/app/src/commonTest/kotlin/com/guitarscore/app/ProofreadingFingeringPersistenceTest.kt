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
import kotlin.test.assertNotNull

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
