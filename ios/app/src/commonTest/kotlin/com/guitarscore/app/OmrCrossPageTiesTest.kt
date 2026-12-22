package com.guitarscore.app

import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private class CrossPageMemoryStore : UserScoreStore {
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

private fun tiePage(pitch: String, duration: Int = 4, type: String = "whole"): String = """
<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
    <measure number="1">
      <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
      <note><pitch><step>$pitch</step><octave>3</octave></pitch><duration>$duration</duration><voice>1</voice><type>$type</type></note>
    </measure>
  </part>
</score-partwise>
""".trimIndent()

private fun parseTiePage(pitch: String, duration: Int = 4, type: String = "whole") =
    MusicXmlScoreParser().parse(tiePage(pitch, duration, type).encodeToByteArray(), ScoreFormat.MUSICXML)

private fun parseTwoHalfPage(): com.guitarscore.contract.Score {
    val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1"><measure number="1">
            <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
            <note><pitch><step>A</step><octave>3</octave></pitch><duration>2</duration><voice>1</voice><type>half</type></note>
            <note><pitch><step>A</step><octave>3</octave></pitch><duration>2</duration><voice>1</voice><type>half</type></note>
          </measure></part>
        </score-partwise>
    """.trimIndent()
    return MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
}

class OmrCrossPageTiesTest {
    @Test
    fun adjacentPagesPairOnceAndCompletedTieSurvivesCacheRebuildWithoutHints() {
        val store = CrossPageMemoryStore()
        val library = UserLibrary(store)
        val originalId = "abcdef0123456789"
        val left = parseTiePage("A")
        val right = parseTiePage("A")
        val leftNote = left.measures.single().voices.single().events.single()
        val rightNote = right.measures.single().voices.single().events.single()
        assertTrue(library.writeRecognitionPage(originalId, 0, left))
        assertTrue(library.writeRecognitionPage(originalId, 1, right))
        val hints = mapOf(
            0 to listOf(BoundaryCurveHint(BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftNote.note_id, "1")),
            1 to listOf(BoundaryCurveHint(BoundaryCurveDirection.INCOMING_FROM_LEFT, rightNote.note_id, "1")),
        )

        val built = assertNotNull(
            rebuildRecognitionBookInLibrary(library, originalId, 2, "跨页延音", boundaryCurveHints = hints),
        )
        val book = assertNotNull(library.readScore(built.id))
        val events = book.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(1, events.count { it.tie?.is_tie_start == true })
        assertEquals(1, events.count { it.tie?.is_tie_stop == true })
        val start = events.single { it.tie?.is_tie_start == true }
        val stop = events.single { it.tie?.is_tie_stop == true }
        assertEquals(start.tie?.tie_group_id, stop.tie?.tie_group_id)
        assertTrue(start.tie?.tie_group_id?.isNotBlank() == true)
        assertTrue(events.filter { it.tie != null }.all { it.slur_ids.isEmpty() })
        val tieErrors = ScoreSemantics.validate(book).filter {
            it.severity == IssueSeverity.ERROR && (it.code.contains("TIE"))
        }
        assertTrue(tieErrors.isEmpty(), "跨页延音链应无结构性延音错误：$tieErrors")

        // 页缓存已经写回同一对关系，冷启动重建即使没有内存 hints 也不能丢。
        val rebuilt = assertNotNull(rebuildRecognitionBookInLibrary(library, originalId, 2, "跨页延音"))
        val again = assertNotNull(library.readScore(rebuilt.id))
        val againEvents = again.measures.flatMap { it.voices }.flatMap { it.events }
        assertEquals(1, againEvents.count { it.tie?.is_tie_start == true })
        assertEquals(1, againEvents.count { it.tie?.is_tie_stop == true })
        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(again).encodeToByteArray(), ScoreFormat.MUSICXML,
        )
        assertEquals(
            start.tie?.tie_group_id,
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.tie?.is_tie_start == true }.tie?.tie_group_id,
        )
    }

    @Test
    fun mismatchedPitchVoiceMultiplicityOrBoundaryClockNeverFormsATie() {
        val left = parseTiePage("A")
        val rightSame = parseTiePage("A")
        val rightOther = parseTiePage("B")
        fun note(score: com.guitarscore.contract.Score) =
            score.measures.single().voices.single().events.single().note_id
        fun outgoing(score: com.guitarscore.contract.Score, voice: String = "1") =
            BoundaryCurveHint(BoundaryCurveDirection.OUTGOING_TO_RIGHT, note(score), voice)
        fun incoming(score: com.guitarscore.contract.Score, voice: String = "1") =
            BoundaryCurveHint(BoundaryCurveDirection.INCOMING_FROM_LEFT, note(score), voice)
        val pages = listOf(left, rightSame)
        val pitchResolved = OmrCrossPageTieResolver.resolve(
            listOf(left, rightOther),
            mapOf(0 to listOf(outgoing(left)), 1 to listOf(incoming(rightOther))),
        )
        assertSame(pitchResolved[0], left, "不同音高不能成对")
        assertTrue(pitchResolved[1].measures.single().voices.single().events.single().tie == null)
        val cases = listOf(
            mapOf(0 to listOf(outgoing(left)), 1 to listOf(incoming(rightSame, "2"))),
            mapOf(0 to listOf(outgoing(left), outgoing(left)), 1 to listOf(incoming(rightSame))),
            mapOf(0 to listOf(outgoing(left)), 1 to listOf(incoming(rightSame), incoming(rightSame))),
        )
        for (hints in cases) {
            val resolved = OmrCrossPageTieResolver.resolve(pages, hints)
            assertSame(resolved[0], left, "无配对证据时左页不得变化")
            assertTrue(resolved[1].measures.single().voices.single().events.single().tie == null)
        }
        // 左音后面还有同小节音符，未收于小节末，不能仅凭同音高/同声部硬写 tie。
        val shortLeft = parseTwoHalfPage()
        val shortNote = shortLeft.measures.single().voices.single().events.first().note_id
        val shortPages = listOf(shortLeft, rightSame)
        val resolved = OmrCrossPageTieResolver.resolve(
            shortPages,
            mapOf(
                0 to listOf(BoundaryCurveHint(BoundaryCurveDirection.OUTGOING_TO_RIGHT, shortNote, "1")),
                1 to listOf(incoming(rightSame)),
            ),
        )
        assertSame(resolved[0], shortLeft)
        assertTrue(resolved[1].measures.single().voices.single().events.single().tie == null)
    }
}
