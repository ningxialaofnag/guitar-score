package com.guitarscore.app.omr

import com.guitarscore.contract.Event
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.fingering.FingeringEditSession
import com.guitarscore.core.semantic.IssueCodes
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 第 48 批（T-0507）校对页直接操作的纯乐谱编辑：上下拖音高、左右拖拍位、时值面板。
 */
class ProofreadingDirectEditsTest {

    private fun parse(body: String, fifths: Int = 0, moreMeasures: String = ""): Score {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <work><work-title>direct edits</work-title></work>
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes>
                    <divisions>1</divisions>
                    <key><fifths>$fifths</fifths></key>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
                  </attributes>
                  $body
                </measure>
                $moreMeasures
              </part>
            </score-partwise>
        """.trimIndent()
        return MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
    }

    private fun note(
        step: String,
        octave: Int,
        duration: Int = 1,
        type: String = "quarter",
        alter: Int? = null,
        chord: Boolean = false,
    ): String = buildString {
        append("<note>")
        if (chord) append("<chord/>")
        append("<pitch><step>$step</step>")
        if (alter != null) append("<alter>$alter</alter>")
        append("<octave>$octave</octave></pitch>")
        append("<duration>$duration</duration><voice>1</voice><type>$type</type>")
        append("</note>")
    }

    private fun allEvents(score: Score): List<Event> =
        score.measures.flatMap { it.voices }.flatMap { it.events }

    @Test
    fun shiftUpOneLineFromNaturalUsesNextDiatonicNote() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val id = allEvents(score).first().note_id
        val before = allEvents(score).first()

        val shifted = ProofreadingEdits.shiftDiatonic(score, id, 1)
        assertNotNull(shifted)
        val after = allEvents(shifted).first { it.note_id == id }
        assertEquals(PitchStep.D, after.step)
        assertEquals(4, after.octave)
        assertEquals(0, after.alter)
        assertEquals("D4", after.pitch_name)
        assertEquals(before.pitch_midi!! + 2, after.pitch_midi)
    }

    @Test
    fun shiftUsesKeySignatureDefaultAlterAtTargetPosition() {
        // G 大调（一个升号）的 E4 向上拖一格到 F，应是 F♯4 而不是 F4。
        val score = parse(note("E", 4), fifths = 1)
        val id = allEvents(score).first().note_id

        val shifted = ProofreadingEdits.shiftDiatonic(score, id, 1)
        assertNotNull(shifted)
        val after = allEvents(shifted).first { it.note_id == id }
        assertEquals(PitchStep.F, after.step)
        assertEquals(1, after.alter)
        assertEquals("F#4", after.pitch_name)
    }

    @Test
    fun shiftDropsOldExplicitAccidentalWhenMovingToAnotherPosition() {
        // C 大调的 C♯4 向上拖一格到 D，落到 D 的调号默认音（D 自然）。
        val score = parse(note("C", 4, alter = 1) + note("D", 4) + note("E", 4) + note("F", 4))
        val id = allEvents(score).first().note_id

        val shifted = ProofreadingEdits.shiftDiatonic(score, id, 1)
        assertNotNull(shifted)
        val after = allEvents(shifted).first { it.note_id == id }
        assertEquals(PitchStep.D, after.step)
        assertEquals(0, after.alter)
        assertEquals("D4", after.pitch_name)
    }

    @Test
    fun shiftAcrossOctaveBoundaryChangesOctave() {
        val score = parse(note("B", 4) + note("C", 4) + note("D", 4) + note("E", 4))
        val id = allEvents(score).first().note_id

        val shifted = ProofreadingEdits.shiftDiatonic(score, id, 1)
        assertNotNull(shifted)
        val after = allEvents(shifted).first { it.note_id == id }
        assertEquals(PitchStep.C, after.step)
        assertEquals(5, after.octave)
        assertEquals("C5", after.pitch_name)
    }

    @Test
    fun shiftZeroStepsIsIdentityAndRestIsNotEditable() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val id = allEvents(score).first().note_id
        assertTrue(ProofreadingEdits.shiftDiatonic(score, id, 0) === score)

        val restScore = parse("<note><rest/><duration>1</duration><voice>1</voice><type>quarter</type></note>" + note("D", 4))
        val restId = allEvents(restScore).first().note_id
        assertNull(ProofreadingEdits.shiftDiatonic(restScore, restId, 1))
    }

    @Test
    fun diatonicTargetReportsSoundingMidiWithOctaveShift() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val id = allEvents(score).first().note_id
        val current = allEvents(score).first()
        val target = ProofreadingEdits.diatonicTarget(score, id, 2)
        assertNotNull(target)
        assertEquals("E4", target.name)
        assertEquals(current.pitch_midi!! + 4, target.soundingMidi)
    }

    @Test
    fun moveOnsetChangesOnlyThatNoteAndKeepsMeasureLength() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val events = allEvents(score)
        val firstId = events[0].note_id
        val before = score.measures.first()
        val q = score.ticks_per_quarter.toLong()

        val moved = ProofreadingEdits.moveNoteOnset(score, firstId, 2 * q)
        assertNotNull(moved)
        val afterEvents = allEvents(moved)
        assertEquals(2 * q, afterEvents.first { it.note_id == firstId }.onset_tick)
        assertEquals(q, afterEvents.first { it.pitch_name == "D4" }.onset_tick)
        assertEquals(2 * q, afterEvents.first { it.pitch_name == "E4" }.onset_tick)
        assertEquals(3 * q, afterEvents.first { it.pitch_name == "F4" }.onset_tick)
        assertEquals(before.duration_ticks, moved.measures.first().duration_ticks)
    }

    @Test
    fun moveOnsetMovesWholeChordGroup() {
        val score = parse(
            note("C", 4) + note("E", 4, chord = true) + note("D", 4) + note("F", 4) + note("G", 4),
        )
        val events = allEvents(score)
        val cId = events.first { it.pitch_name == "C4" }.note_id
        val eId = events.first { it.pitch_name == "E4" }.note_id
        val q = score.ticks_per_quarter.toLong()

        val moved = ProofreadingEdits.moveNoteOnset(score, cId, 2 * q)
        assertNotNull(moved)
        val after = allEvents(moved)
        assertEquals(2 * q, after.first { it.note_id == cId }.onset_tick)
        assertEquals(2 * q, after.first { it.note_id == eId }.onset_tick)
    }

    @Test
    fun moveOnsetRejectsNegativeAndOutOfMeasureTargets() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val id = allEvents(score).first().note_id
        val measureDuration = score.measures.first().duration_ticks
        assertNull(ProofreadingEdits.moveNoteOnset(score, id, -1))
        assertNull(ProofreadingEdits.moveNoteOnset(score, id, measureDuration + 1))
        assertTrue(ProofreadingEdits.moveNoteOnset(score, id, 0) === score)
    }

    @Test
    fun onsetSnapGridIsSixteenthOrTripletMeasureGrid() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val tpq = score.ticks_per_quarter.toLong()
        assertEquals(tpq / 4, ProofreadingEdits.onsetSnapGrid(score, 0))

        // 同样四个音逐个改成 160 tick（tpq=480 的三连音八分）→ 该小节按三连音格吸附。
        var triplet = score
        for (event in allEvents(score)) {
            triplet = requireNotNull(ProofreadingEdits.setNoteDuration(triplet, event.note_id, 160L))
        }
        assertEquals(160L, ProofreadingEdits.onsetSnapGrid(triplet, 0))
        assertEquals(960L, ProofreadingEdits.snapOnsetToGrid(score, 0, 1000.0, 1440L))
        assertEquals(960L, ProofreadingEdits.snapOnsetToGrid(score, 0, 1000.0, 960L))
        assertEquals(480L, ProofreadingEdits.snapOnsetToGrid(triplet, 0, 500.0, 1440L))
        assertEquals(0L, ProofreadingEdits.snapOnsetToGrid(score, 0, -100.0, 1440L))
    }

    @Test
    fun manualStringFretAndFingersOverrideSolverInDirectRender() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val id = allEvents(score).first().note_id
        val edited = requireNotNull(
            ProofreadingEdits.applyManualFingering(score, id, 2, 5, "p", 3),
        )
        val render = buildDirectRender(edited)
        val assignment = directAssignmentsByNote(render.fingering)[id]
        assertNotNull(assignment, "人工改过弦/品后仍需有 assignment")
        assertEquals(5, assignment.string_id)
        assertEquals(3, assignment.fret)
        assertEquals(2, assignment.left_finger)
        assertEquals("p", assignment.right_finger)
    }

    @Test
    fun pitchDragReSolvesOnlyClusterAndNeighboursAndKeepsLockedFingering() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4))
        val ids = allEvents(score).map { it.note_id }
        val dragged = ids[0]
        val lockedAdjacent = ids[1]
        val lockedFar = ids[3]
        val base = buildDirectRender(score)
        val baseAssignments = directAssignmentsByNote(base.fingering)

        // 相邻簇锁定成当前求解值；远簇锁定成另一个物理可行指法，用来证明它没有被全局重排。
        val adjacent = baseAssignments.getValue(lockedAdjacent)
        var withAdjacentLock = requireNotNull(
            ProofreadingEdits.applyManualFingering(
                score, lockedAdjacent, adjacent.left_finger, adjacent.string_id, adjacent.right_finger, adjacent.fret,
            ),
        )
        val adjacentRender = buildDirectRender(withAdjacentLock, base)
        val adjacentTimeline = ScoreSemantics.expand(withAdjacentLock)
        val session = FingeringEditSession(adjacentTimeline, adjacentRender.solverFingering)
        val farCurrent = baseAssignments.getValue(lockedFar)
        val farOption = session.optionsFor(lockedFar).first {
            it.stringNumber != farCurrent.string_id || it.fret != farCurrent.fret
        }
        withAdjacentLock = requireNotNull(
            ProofreadingEdits.applyManualFingering(
                withAdjacentLock,
                lockedFar,
                farOption.leftFinger?.number,
                farOption.stringNumber,
                farCurrent.right_finger,
                farOption.fret,
            ),
        )
        val lockedRender = buildDirectRender(withAdjacentLock, adjacentRender)

        val shifted = requireNotNull(ProofreadingEdits.shiftDiatonic(withAdjacentLock, dragged, 1))
        val after = buildDirectRender(shifted, lockedRender)
        val afterBase = directAssignmentsByNote(after.solverFingering)
        assertEquals(
            farOption.stringNumber,
            afterBase.getValue(lockedFar).string_id,
            "远簇指法不应被全局重排",
        )
        assertEquals(farOption.fret, afterBase.getValue(lockedFar).fret)
        assertEquals(
            farOption.leftFinger?.number,
            afterBase.getValue(lockedFar).left_finger,
        )

        val afterDisplay = directAssignmentsByNote(after.fingering)
        // 目标簇里的相邻锁定指法即使被求解器重算，显示仍以人工字段为准。
        assertEquals(adjacent.string_id, afterDisplay.getValue(lockedAdjacent).string_id)
        assertEquals(adjacent.fret, afterDisplay.getValue(lockedAdjacent).fret)
        assertEquals(adjacent.left_finger, afterDisplay.getValue(lockedAdjacent).left_finger)
        // 被拖音解除人工锁并按新音高拿到新的弦/品。
        val oldDragged = directAssignmentsByNote(base.fingering).getValue(dragged)
        val newDragged = afterDisplay.getValue(dragged)
        assertTrue(
            newDragged.string_id != oldDragged.string_id || newDragged.fret != oldDragged.fret,
            "拖音后必须按新音高重解弦/品：old=$oldDragged new=$newDragged",
        )
        assertNull(allEvents(shifted).first { it.note_id == dragged }.fingering_source)
    }

    @Test
    fun fillMeasureGapAddsRestToReachTimeSignature() {
        // 第一个小节是完整 4/4，第二个小节只有三个四分音符（避免被当成弱起小节）。
        val score = parse(
            note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4),
            moreMeasures = """<measure number="2">${note("G", 4) + note("A", 4) + note("B", 4)}</measure>""",
        )
        assertTrue(
            ScoreSemantics.validate(score).any {
                it.code == IssueCodes.MEASURE_DURATION_MISMATCH && it.measure_index == 1
            },
            "第二个小节的三个四分音符应报时值不足",
        )
        val q = score.ticks_per_quarter.toLong()
        val fixed = requireNotNull(ProofreadingEdits.fillMeasureGapWithRest(score, 1))
        val second = fixed.measures[1]
        val rest = second.voices.flatMap { it.events }.last()
        assertTrue(rest.is_rest, "补出的应是休止符")
        assertEquals(3 * q, rest.onset_tick)
        assertEquals(q, rest.duration_tick)
        assertEquals(4 * q, second.duration_ticks)
        assertEquals(4 * q, rest.onset_tick + rest.duration_tick)
        assertEquals(4 * q, second.start_tick)
        assertTrue(
            ScoreSemantics.validate(fixed).none { it.code == IssueCodes.MEASURE_DURATION_MISMATCH },
            "补休止后时值应正确：${ScoreSemantics.validate(fixed)}",
        )
        assertNull(ProofreadingEdits.fillMeasureGapWithRest(fixed, 1), "已满的小节不再补休止")
    }

    @Test
    fun directRenderBuildsStaffTabAndSignatureGlyphsFromScore() {
        val score = parse(note("C", 4) + note("D", 4) + note("E", 4) + note("F", 4), fifths = 1)
        val render = buildDirectRender(score)
        assertNotNull(render.page)
        assertTrue(render.page.systems.isNotEmpty())
        val kinds = render.glyphs.map { it.kind }.toSet()
        assertTrue("notehead" in kinds, "应有五线谱符头，实际 $kinds")
        assertTrue("fret_number" in kinds, "应生成六线谱品位数字，实际 $kinds")
        assertTrue(render.signatures.isNotEmpty(), "应有调号/拍号字形")
        assertEquals(setOf("key_signature", "time_signature"), render.signatures.map { it.kind }.toSet())
        assertTrue(render.signatures.all { it.measureIndex == 0 }, "第一行的调号/拍号都对应第 0 小节")
    }

    @Test
    fun directRenderHandlesRepeatsWithoutDroppingNotes() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes>
                    <divisions>1</divisions>
                    <key><fifths>0</fifths><mode>major</mode></key>
                    <time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
                  </attributes>
                  <barline location="left"><repeat direction="forward"/></barline>
                  <note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
                </measure>
                <measure number="2">
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice><type>whole</type></note>
                  <barline location="right"><repeat direction="backward"/></barline>
                </measure>
              </part>
            </score-partwise>
        """.trimIndent()
        val score = MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
        val render = buildDirectRender(score)
        assertNotNull(render.page)
        // 反复在时间轴上展开两遍，但谱面仍只印一遍两个音。
        assertTrue(render.notes.size >= 2)
        assertTrue(render.glyphs.map { it.kind }.toSet().contains("fret_number"))
        assertEquals(4, render.timeline.events.size)
    }

    @Test
    fun durationEditStateSeparatesBaseFromDotAndTriplet() {
        val tpq = 480
        assertEquals(
            listOf(1920L, 960L, 480L, 240L, 120L),
            ProofreadingEdits.durationBaseChoices(tpq).map { it.ticks },
        )
        assertEquals("全音符", ProofreadingEdits.durationBaseChoices(tpq).first().label)

        val quarter = ProofreadingEdits.durationEditState(480, tpq)
        assertNotNull(quarter)
        assertEquals(480L, quarter.baseTicks)
        assertTrue(!quarter.dotted && !quarter.triplet)

        val dottedQuarter = ProofreadingEdits.durationEditState(720, tpq)
        assertNotNull(dottedQuarter)
        assertEquals(480L, dottedQuarter.baseTicks)
        assertTrue(dottedQuarter.dotted && !dottedQuarter.triplet)

        val tripletQuarter = ProofreadingEdits.durationEditState(320, tpq)
        assertNotNull(tripletQuarter)
        assertEquals(480L, tripletQuarter.baseTicks)
        assertTrue(!tripletQuarter.dotted && tripletQuarter.triplet)

        assertEquals(240L, ProofreadingEdits.durationEditState(160, tpq)?.baseTicks)
        assertNull(ProofreadingEdits.durationEditState(100, tpq))
    }

    @Test
    fun dotAndTripletTogglesApplyToCurrentBase() {
        val tpq = 480
        assertEquals(720L, ProofreadingEdits.dottedDuration(480, tpq))
        assertEquals(480L, ProofreadingEdits.dottedDuration(720, tpq))
        assertEquals(320L, ProofreadingEdits.tripletDurationOf(480, tpq))
        assertEquals(480L, ProofreadingEdits.tripletDurationOf(320, tpq))
        assertEquals("附点四分", ProofreadingEdits.durationPrettyLabel(720, tpq))
        assertEquals("三连音四分", ProofreadingEdits.durationPrettyLabel(320, tpq))
        assertEquals("四分", ProofreadingEdits.durationPrettyLabel(480, tpq))
        assertEquals("三连音八分", ProofreadingEdits.durationPrettyLabel(160, tpq))
        assertNull(ProofreadingEdits.durationPrettyLabel(100, tpq))
        // 三十二分也能识别，但不在五档底值按钮里。
        assertEquals("三十二分", ProofreadingEdits.durationPrettyLabel(60, tpq))
    }
}
