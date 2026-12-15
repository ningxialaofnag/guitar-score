package com.guitarscore.app.omr

import com.guitarscore.app.UserLibrary
import com.guitarscore.app.UserScoreStore
import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

private fun chromaticPairXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <score-partwise version="4.0">
      <work><work-title>chromatic pair</work-title></work>
      <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
      <part id="P1">
        <measure number="1">
          <attributes>
            <divisions>1</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time>
            <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
          </attributes>
          <note>
            <pitch><step>C</step><alter>1</alter><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <accidental>sharp</accidental>
          </note>
          <note>
            <pitch><step>C</step><octave>4</octave></pitch>
            <duration>1</duration><voice>1</voice><type>quarter</type>
            <accidental>natural</accidental>
          </note>
          <note><rest/><duration>2</duration><voice>1</voice><type>half</type></note>
        </measure>
      </part>
    </score-partwise>
""".trimIndent()

/** 两个 9/8 小节（每小节 9 个八分音符），但拍号被写成 4/4：用于拍号修正测试。 */
private fun nineEightMeasuresXml(): String = buildString {
    append(
        """<?xml version="1.0" encoding="UTF-8"?>
<score-partwise version="4.0">
  <work><work-title>9/8 misread as 4/4</work-title></work>
  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
  <part id="P1">
""",
    )
    for (measure in 1..2) {
        append("    <measure number=\"$measure\">\n")
        if (measure == 1) {
            append(
                """      <attributes>
        <divisions>2</divisions>
        <time><beats>4</beats><beat-type>4</beat-type></time>
        <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
      </attributes>
""",
            )
        }
        repeat(9) {
            append(
                """      <note>
        <pitch><step>C</step><octave>4</octave></pitch>
        <duration>1</duration>
        <voice>1</voice>
        <type>eighth</type>
      </note>
""",
            )
        }
        append("    </measure>\n")
    }
    append("</part>\n</score-partwise>\n")
}

class ProofreadingFlowTest {
    @Test
    fun rightHandCandidateIsAdoptedOntoItsNoteWithOriginalPrintSource() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        assertNull(note.right_finger)
        assertNull(note.fingering_source)

        val adopted = ProofreadingEdits.applyRightHandFingering(score, note.note_id, "m")
        assertNotNull(adopted)
        assertEquals(score.score_revision + 1, adopted.score_revision)
        val adoptedNote = adopted.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals("m", adoptedNote.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, adoptedNote.fingering_source)
        // Only the target event's right-hand fields change; other events stay untouched.
        assertEquals(
            events.filter { it.note_id != note.note_id },
            adopted.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id },
        )
        assertTrue(
            ScoreSemantics.validate(adopted).none { it.severity == IssueSeverity.ERROR },
            "adopting a right-hand fingering must not introduce analyzer errors",
        )
        // Export must carry the user-confirmed fingering as MusicXML <pluck>.
        val xml = MusicXmlWriter.write(adopted)
        assertTrue(xml.contains("<pluck>m</pluck>"), "export must write the adopted right-hand fingering")
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            "m",
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.right_finger,
        )

        // Invalid letters, unknown notes and rests are rejected without producing a score.
        assertNull(ProofreadingEdits.applyRightHandFingering(score, note.note_id, "q"))
        assertNull(ProofreadingEdits.applyRightHandFingering(score, note.note_id, "P"))
        assertNull(ProofreadingEdits.applyRightHandFingering(score, "nope", "m"))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyRightHandFingering(score, rest.note_id, "m"))
    }

    @Test
    fun uncircledLeftHandDigitAdoptsAsLeftFingerButOpenStringZeroIsNotWritten() {
        // 第 29 批：未圈 1–4 采用为 left_finger（来源 ORIGINAL_PRINT），0=空弦不写入
        // （契约用 left_finger=null 表示空弦，MusicXML 也只会写 1–4 的 <fingering>）。
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        assertNull(note.left_finger)

        val adopted = ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 1)
        assertNotNull(adopted)
        val adoptedNote = adopted.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(1, adoptedNote.left_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, adoptedNote.fingering_source)
        assertNull(adoptedNote.string_id)
        assertNull(adoptedNote.right_finger)
        assertEquals(
            events.filter { it.note_id != note.note_id },
            adopted.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id },
        )
        assertTrue(
            ScoreSemantics.validate(adopted).none { it.severity == IssueSeverity.ERROR },
            "adopting an uncircled finger must not introduce analyzer errors",
        )
        val xml = MusicXmlWriter.write(adopted)
        assertTrue(xml.contains("<fingering>1</fingering>"), "export must write the adopted uncircled finger")
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            1,
            reparsed.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.left_finger,
        )

        // 0（空弦）不是可写入的 left_finger；校对页只显示提示，不提供写入按钮。
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 0))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, rest.note_id, 1))
    }

    @Test
    fun circledCandidateCanBeAdoptedAsStringNumberOrLeftFinger() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.flatMap { it.voices }.flatMap { it.events }
        val note = events.first { !it.is_rest }
        assertNull(note.string_id)
        assertNull(note.left_finger)
        val others = { s: com.guitarscore.contract.Score ->
            s.measures.flatMap { it.voices }.flatMap { it.events }.filter { it.note_id != note.note_id }
        }

        // Adopt as string number: only string_id + source change; export/reparse keeps it.
        val asString = ProofreadingEdits.applyStringNumber(score, note.note_id, 3)
        assertNotNull(asString)
        assertEquals(score.score_revision + 1, asString.score_revision)
        val stringNote = asString.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(3, stringNote.string_id)
        assertNull(stringNote.left_finger)
        assertNull(stringNote.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, stringNote.fingering_source)
        assertEquals(others(score), others(asString))
        assertTrue(
            ScoreSemantics.validate(asString).none { it.severity == IssueSeverity.ERROR },
            "adopting a string number must not introduce analyzer errors",
        )
        val stringXml = MusicXmlWriter.write(asString)
        assertTrue(stringXml.contains("<string>3</string>"), "export must write the adopted string number")
        val reparsedString = MusicXmlScoreParser().parse(stringXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            3,
            reparsedString.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.string_id,
        )

        // Adopt as left-hand finger on the original score.
        val asFinger = ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 2)
        assertNotNull(asFinger)
        assertEquals(score.score_revision + 1, asFinger.score_revision)
        val fingerNote = asFinger.measures.flatMap { it.voices }.flatMap { it.events }
            .single { it.note_id == note.note_id }
        assertEquals(2, fingerNote.left_finger)
        assertNull(fingerNote.string_id)
        assertNull(fingerNote.right_finger)
        assertEquals(FingeringSource.ORIGINAL_PRINT, fingerNote.fingering_source)
        assertEquals(others(score), others(asFinger))
        assertTrue(
            ScoreSemantics.validate(asFinger).none { it.severity == IssueSeverity.ERROR },
            "adopting a left-hand finger must not introduce analyzer errors",
        )
        val fingerXml = MusicXmlWriter.write(asFinger)
        assertTrue(fingerXml.contains("<fingering>2</fingering>"), "export must write the adopted left finger")
        val reparsedFinger = MusicXmlScoreParser().parse(fingerXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            2,
            reparsedFinger.measures.flatMap { it.voices }.flatMap { it.events }
                .single { it.note_id == note.note_id }.left_finger,
        )

        // Out-of-range digits, unknown notes and rests produce no score.
        assertNull(ProofreadingEdits.applyStringNumber(score, note.note_id, 0))
        assertNull(ProofreadingEdits.applyStringNumber(score, note.note_id, 7))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 0))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, note.note_id, 5))
        assertNull(ProofreadingEdits.applyStringNumber(score, "nope", 3))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, "nope", 2))
        val rest = events.first { it.is_rest }
        assertNull(ProofreadingEdits.applyStringNumber(score, rest.note_id, 3))
        assertNull(ProofreadingEdits.applyLeftHandFinger(score, rest.note_id, 2))
    }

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

    @Test
    fun perNotePitchEditKeepsOctaveShiftAndRoundTripsThroughMusicXml() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals(48, first.pitch_midi, "written C4 under an 8vb clef sounds C3")
        assertEquals("C4", first.pitch_name)

        val edited = ProofreadingEdits.transposeNote(score, first.note_id, 1)
        assertNotNull(edited)
        val transposed = edited.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals(49, transposed.pitch_midi)
        assertEquals("C#4", transposed.pitch_name)
        assertEquals(PitchStep.C, transposed.step)
        assertEquals(1, transposed.alter)
        assertEquals(4, transposed.octave)
        // 显式写临时记号，导出再导入不必依赖调号猜测。
        assertEquals(AccidentalDisplay.SHARP, transposed.accidental_display)
        assertEquals(score.score_revision + 1, edited.score_revision)

        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val again = reparsed.measures.first().voices.first().events.first { !it.is_rest }
        assertEquals(49, again.pitch_midi)
        assertEquals("C#4", again.pitch_name)
        assertEquals(1, again.alter)

        assertNull(ProofreadingEdits.transposeNote(score, first.note_id, 100), "out-of-range MIDI is rejected")
        val rest = score.measures.first().voices.first().events.first { it.is_rest }
        assertNull(ProofreadingEdits.transposeNote(score, rest.note_id, 1), "rests have no pitch")
        assertNull(ProofreadingEdits.transposeNote(score, "missing-note", 1))
    }

    @Test
    fun perNotePitchEditUsesFlatsInFlatKeysAndDottedDurationChoicesStayExact() {
        val flatXml = slurSamePitchXml().replace(
            "<time><beats>4</beats>",
            "<key><fifths>-2</fifths></key><time><beats>4</beats>",
        )
        val score = MusicXmlScoreParser().parse(flatXml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val first = score.measures.first().voices.first().events.first { !it.is_rest }
        val edited = ProofreadingEdits.transposeNote(score, first.note_id, 1)
        assertNotNull(edited)
        val transposed = edited.measures.first().voices.first().events.first { it.note_id == first.note_id }
        assertEquals("Db4", transposed.pitch_name)
        assertEquals(PitchStep.D, transposed.step)
        assertEquals(-1, transposed.alter)
        assertEquals(AccidentalDisplay.FLAT, transposed.accidental_display)

        val choices = ProofreadingEdits.durationChoices(480)
        assertTrue(choices.any { it.ticks == 480L && it.label == "1/4" })
        assertTrue(choices.any { it.ticks == 720L && it.label == "附点1/4" })
        assertTrue(choices.zipWithNext().all { (a, b) -> a.ticks < b.ticks })
        assertEquals(360L, ProofreadingEdits.adjacentDuration(480, 480, -1))
        assertEquals(720L, ProofreadingEdits.adjacentDuration(480, 480, 1))
        assertNull(ProofreadingEdits.adjacentDuration(1, 480, -1))
    }

    @Test
    fun perNoteDurationEditRipplesFollowingEventsUpdatesMeasureAndStartTicks() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val measure = score.measures.first()
        val first = measure.voices.first().events.first { !it.is_rest }
        assertEquals(480L, first.duration_tick)

        // First note: quarter -> half. Everything later in the same voice moves one quarter.
        val edited = ProofreadingEdits.setNoteDuration(score, first.note_id, 960)
        assertNotNull(edited)
        val events = edited.measures.first().voices.first().events
        assertEquals(960L, events[0].duration_tick)
        assertEquals(960L, events[1].onset_tick)
        assertEquals(1440L, events[2].onset_tick)
        assertEquals(2400L, edited.measures.first().duration_ticks, "measure length follows content end")
        assertEquals(
            1,
            ScoreSemantics.validate(edited).count { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "5 quarters in 4/4 must be reported",
        )

        // A second measure shifts its start tick to the new end of measure 1.
        val second = measure.copy(
            measure_index = 1,
            number = "2",
            start_tick = measure.duration_ticks,
            voices = measure.voices.map { voice ->
                voice.copy(events = voice.events.map { it.copy(measure_index = 1) })
            },
        )
        val twoMeasures = edited.copy(measures = edited.measures + second)
        val withSecond = ProofreadingEdits.setNoteDuration(twoMeasures, first.note_id, 480)
        assertNotNull(withSecond)
        assertEquals(1920L, withSecond.measures[0].duration_ticks)
        assertEquals(1920L, withSecond.measures[1].start_tick)
        assertTrue(
            ScoreSemantics.validate(withSecond).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "shrinking the measure back to 4/4 clears the duration error",
        )

        // Saving writes forward/backup so re-import keeps the edited durations and onsets.
        val reparsed = MusicXmlScoreParser().parse(
            MusicXmlWriter.write(edited).encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        val again = reparsed.measures.first().voices.first().events
        assertEquals(listOf(0L, 960L, 1440L), again.map { it.onset_tick })
        assertEquals(listOf(960L, 480L, 960L), again.map { it.duration_tick })

        assertNull(ProofreadingEdits.setNoteDuration(score, first.note_id, 0))
        assertNull(ProofreadingEdits.setNoteDuration(score, first.note_id, -480))
        val graceScore = score.copy(
            measures = score.measures.map { m ->
                m.copy(voices = m.voices.map { v ->
                    v.copy(events = v.events.map { e ->
                        if (e.note_id == first.note_id) e.copy(is_grace = true, duration_tick = 0) else e
                    })
                })
            },
        )
        assertNull(ProofreadingEdits.setNoteDuration(graceScore, first.note_id, 240))
    }

    @Test
    fun chordMembersShareDurationWhenOneMemberIsEdited() {
        val score = MusicXmlScoreParser().parse(slurSamePitchXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val chord = score.copy(
            measures = score.measures.map { m ->
                m.copy(voices = m.voices.map { v ->
                    val events = v.events.mapIndexed { index, e ->
                        if (index == 0 && !e.is_rest) e.copy(chord_id = e.note_id, pitch_midi = 48)
                        else if (index == 1 && !e.is_rest) e.copy(
                            onset_tick = 0,
                            chord_id = v.events.first { !it.is_rest }.note_id,
                            pitch_midi = 52,
                        )
                        else e
                    }
                    v.copy(events = events)
                })
            },
        )
        val first = chord.measures.first().voices.first().events.first { !it.is_rest }
        val second = chord.measures.first().voices.first().events.first { it.note_id != first.note_id && !it.is_rest }
        val edited = ProofreadingEdits.setNoteDuration(chord, first.note_id, 360)
        assertNotNull(edited)
        val members = edited.measures.first().voices.first().events
            .filter { it.note_id == first.note_id || it.note_id == second.note_id }
        assertEquals(2, members.size)
        assertTrue(members.all { it.duration_tick == 360L }, "both chord members must take the new duration")
    }

    @Test
    fun pitchEditRenormalizesAccidentalsInTheMeasure() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val events = score.measures.first().voices.first().events
        val first = events.first { !it.is_rest }
        assertEquals(AccidentalDisplay.SHARP, first.accidental_display)
        assertEquals(AccidentalDisplay.NATURAL, events.first { it.note_id != first.note_id && !it.is_rest }.accidental_display)

        // C# down a semitone becomes C natural; the later courtesy natural is now redundant.
        val edited = ProofreadingEdits.transposeNote(score, first.note_id, -1)
        assertNotNull(edited)
        val after = edited.measures.first().voices.first().events
        val editedNote = after.first { it.note_id == first.note_id }
        assertEquals(48, editedNote.pitch_midi)
        assertEquals("C4", editedNote.pitch_name)
        assertNull(editedNote.accidental_display)
        val naturalAfter = after.first { it.note_id != first.note_id && !it.is_rest }
        assertNull(naturalAfter.accidental_display, "the now-redundant courtesy natural is removed")

        val resolution = ScoreSemantics.resolveAccidentals(edited)
        assertTrue(resolution.alterations.all { it.resolved_alter == 0 })
        assertTrue(
            resolution.issues.none {
                it.code == IssueCodes.ACCIDENTAL_REDUNDANT || it.code == IssueCodes.ACCIDENTAL_REQUIRED
            },
        )
        assertTrue(ScoreSemantics.validate(edited).none { it.severity == IssueSeverity.ERROR })
    }

    @Test
    fun timeSignatureEditFixesNineEightMisreadWithoutTouchingNotes() {
        val score = MusicXmlScoreParser().parse(
            nineEightMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )
        assertEquals(2, score.measures.size)
        assertEquals(
            2,
            ScoreSemantics.validate(score).count { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "4/4 拍号与每小节 9 个八分音符不符，两个小节都应报错",
        )
        assertEquals(
            "4/4",
            ProofreadingEdits.effectiveTimeSignature(score, 0)?.let { "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            ProofreadingEdits.effectiveTimeSignature(score, 0),
            ProofreadingEdits.effectiveTimeSignature(score, 1),
            "后续小节继承第 1 小节的拍号",
        )

        val eventsBefore = score.measures.flatMap { it.voices }.flatMap { it.events }
        val edited = ProofreadingEdits.setTimeSignature(score, 0, 9, 8)
        assertNotNull(edited)
        assertEquals(score.score_revision + 1, edited.score_revision)
        assertEquals(
            listOf(0 to "9/8"),
            edited.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            eventsBefore,
            edited.measures.flatMap { it.voices }.flatMap { it.events },
            "改拍号不改音符",
        )
        assertEquals(score.measures.map { it.start_tick }, edited.measures.map { it.start_tick })
        assertEquals(score.measures.map { it.duration_ticks }, edited.measures.map { it.duration_ticks })
        assertTrue(
            ScoreSemantics.validate(edited).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "改成 9/8 后小节长度匹配",
        )

        // 生效拍号已是目标值：不产生新修订号。
        assertEquals(edited, ProofreadingEdits.setTimeSignature(edited, 0, 9, 8))

        // 导出/再导入保留拍号，小节长度仍匹配。
        val xml = MusicXmlWriter.write(edited)
        assertTrue(xml.contains("<beats>9</beats>") && xml.contains("<beat-type>8</beat-type>"))
        val reparsed = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        assertEquals(
            listOf(0 to "9/8"),
            reparsed.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(2, reparsed.measures.size)
        assertTrue(
            ScoreSemantics.validate(reparsed).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
        )
    }

    @Test
    fun timeSignatureEditStartsAtChosenMeasureAndRejectsInvalidInput() {
        val score = MusicXmlScoreParser().parse(
            nineEightMeasuresXml().encodeToByteArray(),
            ScoreFormat.MUSICXML,
        )

        // 只在第 2 小节改成 9/8：第 2 小节错误消失，第 1 小节仍报。
        val edited = ProofreadingEdits.setTimeSignature(score, 1, 9, 8)
        assertNotNull(edited)
        assertEquals(
            listOf(0 to "4/4", 1 to "9/8"),
            edited.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )
        assertEquals(
            listOf(0),
            ScoreSemantics.validate(edited)
                .filter { it.code == IssueCodes.MEASURE_DURATION_MISMATCH }
                .map { it.measure_index },
        )

        // 同一小节已有声明时替换而不是追加。
        val replaced = ProofreadingEdits.setTimeSignature(score, 0, 3, 4)
        assertNotNull(replaced)
        assertEquals(
            listOf(0 to "3/4"),
            replaced.time_signatures.map { it.measure_index to "${it.beats}/${it.beat_type}" },
        )

        val choices = ProofreadingEdits.timeSignatureChoices()
        assertTrue(choices.contains(ProofreadingEdits.TimeSignatureChoice(9, 8, "9/8")))
        assertEquals(choices.size, choices.distinctBy { it.beats to it.beatType }.size)

        assertNull(ProofreadingEdits.setTimeSignature(score, -1, 4, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 2, 4, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 0, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 33, 4))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 4, 3))
        assertNull(ProofreadingEdits.setTimeSignature(score, 0, 4, 64))
    }
    @Test
    fun editHistoryUndoesRedoesAndNewEditClearsRedo() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        val note = score.measures.flatMap { it.voices }.flatMap { it.events }.first { !it.is_rest }
        val edited = ProofreadingEdits.transposeNote(score, note.note_id, 1)
        assertNotNull(edited)
        var history = ProofreadingHistory()
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertNull(history.undo(edited))

        // 修改后入栈：撤销恢复旧谱，重做恢复新谱，两步都只动状态不动乐谱对象本身。
        history = history.record(score)
        assertTrue(history.canUndo)
        val undone = history.undo(edited)
        assertNotNull(undone)
        assertEquals(score, undone.second)
        val afterUndo = undone.first
        assertFalse(afterUndo.canUndo)
        assertTrue(afterUndo.canRedo)

        val redone = afterUndo.redo(score)
        assertNotNull(redone)
        assertEquals(edited, redone.second)
        assertTrue(redone.first.canUndo)
        assertFalse(redone.first.canRedo)

        // 从撤销后的状态再改一次（这里改拍号）应清空重做栈。
        val newer = ProofreadingEdits.setTimeSignature(score, 0, 3, 4)
        assertNotNull(newer)
        val afterNewEdit = afterUndo.record(score)
        assertFalse(afterNewEdit.canRedo)
        assertEquals(score, afterNewEdit.undo(newer)?.second)
        assertNull(afterNewEdit.redo(newer))
    }

    @Test
    fun editHistoryKeepsOnlyTheMostRecentUndoSteps() {
        val score = MusicXmlScoreParser().parse(chromaticPairXml().encodeToByteArray(), ScoreFormat.MUSICXML)
        var history = ProofreadingHistory()
        for (revision in 1..(MAX_PROOFREADING_UNDO + 5)) {
            history = history.record(score.copy(score_revision = revision.toLong()))
        }
        assertEquals(MAX_PROOFREADING_UNDO, history.undoStack.size)
        assertEquals(6L, history.undoStack.first().score_revision)
        assertEquals((MAX_PROOFREADING_UNDO + 5).toLong(), history.undoStack.last().score_revision)
    }

    @Test
    fun unsavedChangesDependOnHavingASavedScoreId() {
        assertTrue(omrHasUnsavedChanges(savedScoreId = null))
        assertFalse(omrHasUnsavedChanges(savedScoreId = "mx-saved"))
    }

}
