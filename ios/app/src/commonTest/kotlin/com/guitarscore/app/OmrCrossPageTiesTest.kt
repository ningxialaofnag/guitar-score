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

private fun parseOneSidedTiePage(pitch: String, tieType: String) =
    MusicXmlScoreParser().parse(
        tiePage(pitch).replace(
            "<voice>1</voice>",
            "<tie type=\"$tieType\"/><voice>1</voice>",
        ).encodeToByteArray(),
        ScoreFormat.MUSICXML,
    )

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

private fun parseTwoSystemTiePage(secondStep: String = "A"): com.guitarscore.contract.Score {
    val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
              <note><pitch><step>A</step><octave>3</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
            </measure>
            <measure number="2">
              <note><pitch><step>$secondStep</step><octave>3</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()
    return MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
}

class OmrCrossPageTiesTest {
    @Test
    fun explicitOneSidedTieEndpointsPairAcrossPagesWithoutLegacyHints() {
        val store = CrossPageMemoryStore()
        val library = UserLibrary(store)
        val originalId = "abcdef0123456789"
        val left = parseOneSidedTiePage("A", "start")
        val right = parseOneSidedTiePage("A", "stop")
        assertTrue(library.writeRecognitionPage(originalId, 0, left))
        assertTrue(library.writeRecognitionPage(originalId, 1, right))

        val resolved = OmrCrossPageTieResolver.resolve(listOf(left, right), emptyMap())
        val resolvedStart = resolved[0].measures.single().voices.single().events.single()
        val resolvedStop = resolved[1].measures.single().voices.single().events.single()
        assertEquals("xpage-tie-1-2", resolvedStart.tie?.tie_group_id)
        assertEquals("xpage-tie-1-2", resolvedStop.tie?.tie_group_id)

        val built = assertNotNull(
            rebuildRecognitionBookInLibrary(library, originalId, 2, "显式跨页延音"),
        )
        val book = assertNotNull(library.readScore(built.id))
        val events = book.measures.flatMap { it.voices }.flatMap { it.events }
        val start = events.single { it.tie?.is_tie_start == true }
        val stop = events.single { it.tie?.is_tie_stop == true }
        assertEquals(start.tie?.tie_group_id, stop.tie?.tie_group_id)
        assertTrue(events.filter { it.tie != null }.all { it.slur_ids.isEmpty() })
        val xml = MusicXmlWriter.write(book)
        assertTrue(Regex("""<tie\b""").findAll(xml).count() == 2)
        assertTrue(Regex("""<tied\b""").findAll(xml).count() == 2)
        val tieErrors = ScoreSemantics.validate(book).filter {
            it.severity == IssueSeverity.ERROR && it.code.contains("TIE")
        }
        assertTrue(tieErrors.isEmpty(), "显式跨页延音链应无结构性延音错误：$tieErrors")
    }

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

    @Test
    fun oppositeNoteheadSidesAllowCrossPageTieAcrossLocalVoiceTokenFlip() {
        // p005-s04 ends with A5 stem-up and its arc below the notehead; the
        // next page starts with the same A5 stem-down/grouped with A3 and
        // its arc above the notehead.  Detector-local voice tokens are 1 vs
        // 2 there.  Only the matching opposite-side pair may write one tie;
        // missing or same-side arc metadata keeps the old same-voice guard.
        val left = parseTiePage("A")
        val right = parseTiePage("A")
        val leftNote = left.measures.single().voices.single().events.single().note_id
        val rightNote = right.measures.single().voices.single().events.single().note_id
        val leftBelow = BoundaryCurveHint(
            BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftNote, "1",
            BoundaryCurveNoteheadSide.BELOW,
        )
        val rightAbove = BoundaryCurveHint(
            BoundaryCurveDirection.INCOMING_FROM_LEFT, rightNote, "2",
            BoundaryCurveNoteheadSide.ABOVE,
        )
        val resolved = OmrCrossPageTieResolver.resolve(
            listOf(left, right), mapOf(0 to listOf(leftBelow), 1 to listOf(rightAbove)),
        )
        val leftTie = resolved[0].measures.single().voices.single().events.single().tie
        val rightTie = resolved[1].measures.single().voices.single().events.single().tie
        assertEquals(true, leftTie?.is_tie_start)
        assertEquals(false, leftTie?.is_tie_stop)
        assertEquals(false, rightTie?.is_tie_start)
        assertEquals(true, rightTie?.is_tie_stop)
        assertEquals("xpage-tie-1-2", leftTie?.tie_group_id)
        assertEquals(leftTie?.tie_group_id, rightTie?.tie_group_id)

        for (hints in listOf(
            mapOf(0 to listOf(BoundaryCurveHint(
                BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftNote, "1",
            )), 1 to listOf(rightAbove)),
            mapOf(0 to listOf(leftBelow), 1 to listOf(BoundaryCurveHint(
                BoundaryCurveDirection.INCOMING_FROM_LEFT, rightNote, "2",
            ))),
            mapOf(0 to listOf(BoundaryCurveHint(
                BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftNote, "1",
                BoundaryCurveNoteheadSide.ABOVE,
            )), 1 to listOf(rightAbove)),
            mapOf(0 to listOf(leftBelow), 1 to listOf(BoundaryCurveHint(
                BoundaryCurveDirection.INCOMING_FROM_LEFT, rightNote, "2",
                BoundaryCurveNoteheadSide.BELOW,
            ))),
        )) {
            val unchanged = OmrCrossPageTieResolver.resolve(listOf(left, right), hints)
            assertTrue(unchanged[0].measures.single().voices.single().events.single().tie == null)
            assertTrue(unchanged[1].measures.single().voices.single().events.single().tie == null)
        }
    }

    @Test
    fun adjacentSystemsOnOnePagePairOnceOnlyWithUniqueReversedBoundaryEvidence() {
        val page = parseTwoSystemTiePage()
        val leftNote = page.measures[0].voices.single().events.single()
        val rightNote = page.measures[1].voices.single().events.single()
        fun outgoing(voice: String = "1") = SystemBoundaryCurveHint(
            0, BoundaryCurveDirection.OUTGOING_TO_RIGHT, leftNote.note_id, voice,
        )
        fun incoming(voice: String = "1") = SystemBoundaryCurveHint(
            1, BoundaryCurveDirection.INCOMING_FROM_LEFT, rightNote.note_id, voice,
        )
        val resolved = OmrCrossPageTieResolver.resolveWithinPage(
            page, listOf(1, 1), listOf(outgoing(), incoming()),
        )
        val events = resolved.measures.flatMap { it.voices }.flatMap { it.events }
        val starts = events.filter { it.tie?.is_tie_start == true }
        val stops = events.filter { it.tie?.is_tie_stop == true }
        assertEquals(1, starts.size)
        assertEquals(1, stops.size)
        assertEquals("xsys-tie-1-2", starts.single().tie?.tie_group_id)
        assertEquals(starts.single().tie?.tie_group_id, stops.single().tie?.tie_group_id)
        assertEquals(leftNote.note_id, starts.single().note_id)
        assertEquals(rightNote.note_id, stops.single().note_id)
        assertTrue(events.none { it.slur_ids.isNotEmpty() })

        val wrongPitch = parseTwoSystemTiePage(secondStep = "B")
        val wrongLeft = wrongPitch.measures[0].voices.single().events.single()
        val wrongRight = wrongPitch.measures[1].voices.single().events.single()
        val wrongHint = listOf(
            SystemBoundaryCurveHint(
                0, BoundaryCurveDirection.OUTGOING_TO_RIGHT, wrongLeft.note_id, "1",
            ),
            SystemBoundaryCurveHint(
                1, BoundaryCurveDirection.INCOMING_FROM_LEFT, wrongRight.note_id, "1",
            ),
        )
        assertSame(wrongPitch, OmrCrossPageTieResolver.resolveWithinPage(
            wrongPitch, listOf(1, 1), wrongHint,
        ))
        for (hints in listOf(
            listOf(outgoing(), incoming("2")),
            listOf(outgoing(), outgoing(), incoming()),
            listOf(outgoing(), incoming(), incoming()),
        )) {
            assertSame(page, OmrCrossPageTieResolver.resolveWithinPage(
                page, listOf(1, 1), hints,
            ))
        }
        assertSame(page, OmrCrossPageTieResolver.resolveWithinPage(
            page, listOf(1, 2), listOf(outgoing(), incoming()),
        ))
    }
}
