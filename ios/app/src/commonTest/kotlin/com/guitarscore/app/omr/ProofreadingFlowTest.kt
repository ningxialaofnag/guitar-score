package com.guitarscore.app.omr

import com.guitarscore.app.UserLibrary
import com.guitarscore.app.UserScoreStore
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemoryStore : UserScoreStore {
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

private fun slurSamePitchXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
    <score-partwise version="4.0">
      <work><work-title>slur test</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><slur type="start" number="1"/></notations>
          </note>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <notations><slur type="stop" number="1"/></notations>
          </note>
          <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

class ProofreadingFlowTest {
    @Test
    fun samePitchSlurIsReportedAndCanBeConvertedToTieThenSavedAndReopened() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val issues = ScoreSemantics.validate(score)
        val slurIssue = issues.firstOrNull { it.code == IssueCodes.SLUR_PITCH_SAME }
        assertNotNull(slurIssue, "parser must keep the same-pitch slur for the analyzer: $issues")
        assertEquals(IssueSeverity.ERROR, slurIssue.severity)
        assertTrue(canFixSlurAsTie(slurIssue))

        val fixed = ProofreadingEdits.applySlurAsTie(score, slurIssue.note_id!!)
        assertNotNull(fixed)
        assertTrue(ScoreSemantics.validate(fixed).none { it.code == IssueCodes.SLUR_PITCH_SAME })
        assertTrue(fixed.slurs.isEmpty())

        val sounding = fixed.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
        assertEquals(2, sounding.size)
        val first = sounding.first { it.tie?.is_tie_start == true }
        val second = sounding.first { it.tie?.is_tie_stop == true }
        assertTrue(first.tie!!.is_tie_start && !first.tie!!.is_tie_stop)
        assertTrue(second.tie!!.is_tie_stop && !second.tie!!.is_tie_start)
        assertEquals(first.tie!!.tie_group_id, second.tie!!.tie_group_id)

        // Save path: writer -> parser -> score keeps the tie and notes, and the library stores it.
        val xml = MusicXmlWriter.write(fixed)
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val reparsedSounding = reparsed.measures.flatMap { it.voices }.flatMap { it.events }.filter { !it.is_rest }
        assertEquals(2, reparsedSounding.size)
        assertTrue(reparsedSounding.any { it.tie?.is_tie_start == true })
        assertTrue(reparsedSounding.any { it.tie?.is_tie_stop == true })
        assertTrue(ScoreSemantics.validate(reparsed).none { it.code == IssueCodes.SLUR_PITCH_SAME })

        val store = MemoryStore()
        val library = UserLibrary(store)
        val entry = library.importScore(xml.encodeToByteArray())
        assertEquals(listOf(entry.id), library.entries().map { it.id })
        assertTrue(store.files.getValue(entry.id).isNotEmpty())
        assertNotNull(library.readBytes(entry))
    }

    @Test
    fun nonSamePitchSlurIsNotConverted() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first()
        // Changing one pitch makes the slur a real legato slur; apply must refuse and change nothing.
        val changed = score.copy(
            measures = score.measures.map { m ->
                m.copy(voices = m.voices.map { v ->
                    v.copy(events = v.events.map { e ->
                        if (e.note_id == first.note_id) e.copy(pitch_midi = 62, pitch_name = "D3") else e
                    })
                })
            },
        )
        assertNull(ProofreadingEdits.applySlurAsTie(changed, first.note_id))
        assertEquals(score.slurs, changed.slurs)
    }

    @Test
    fun issueKeysAreStableAndDistinct() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val issues = ScoreSemantics.validate(score)
        assertEquals(issues.size, issues.map(::issueKey).toSet().size)
    }
}
