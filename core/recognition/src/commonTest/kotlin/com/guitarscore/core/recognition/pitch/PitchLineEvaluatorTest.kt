package com.guitarscore.core.recognition.pitch

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Uncertainty
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PitchLineEvaluatorTest {
    private val sid = "p000-s01"

    private fun p(token: String): PrintedPitch = PrintedPitch.parseToken(token) ?: error("bad token $token")

    private fun event(id: String, token: String?, confidence: Double = 0.99): RecognitionEvent {
        val pitch = token?.let { p(it) }
        return RecognitionEvent(
            id = id, kind = "note",
            step = pitch?.step, alter = pitch?.alter, octave = pitch?.octave,
            duration = null, type = null, dots = 0, rest = false, grace = false,
            voice = "unspecified", staff = 1, onset = null, tie = null, slur = null,
            tuplet = null, notehead = null, fingerLeft = null, fingerRight = null,
            tech = null, bbox = BBox(0.1, 0.1, 0.2, 0.2), confidence = confidence,
        )
    }

    private fun result(events: List<RecognitionEvent>, uncertainties: List<Uncertainty> = emptyList()): LineResult =
        LineResult(
            systemId = sid, cropSha256 = "b".repeat(64),
            modelId = "fake", modelVersion = null, promptVersion = "v21-s2-pitch-1.0.0",
            clef = Clef("G", 2, 0), key = KeySignature(0, "major"), time = TimeSignature(4, 4),
            measures = listOf(
                RecognitionMeasure(
                    number = 0, barlineEnd = "unknown", attributes = null,
                    events = events, texts = emptyList(), unknownSymbols = emptyList(),
                    warnings = listOf("milestone_pitch_only"),
                ),
            ),
            uncertainties = uncertainties,
        )

    private fun evaluate(ref: List<String>, res: LineResult): PitchLineEvaluation =
        PitchLineEvaluator.evaluate(sid, ref.map(::p), res)

    @Test fun exactSequenceMatchesAll() {
        val ev = evaluate(listOf("A3", "D#4", "Bb5"), result(listOf(event("n1", "A3"), event("n2", "D#4", .7), event("n3", "Bb5"))))
        assertEquals(3, ev.matched)
        assertEquals(0, ev.missing)
        assertEquals(0, ev.extra)
        assertEquals(0, ev.wrong)
        assertEquals(0, ev.uncertain)
        assertTrue(ev.exactDefiniteSequence)
        assertEquals(2, ev.highConfidenceEvents)
        assertEquals(1, ev.mediumConfidenceEvents)
        assertEquals(0, ev.lowConfidenceEvents)
    }

    @Test fun missingReferenceNoteIsSeparate() {
        val ev = evaluate(listOf("A3", "C4", "D4"), result(listOf(event("n1", "A3"), event("n2", "D4"))))
        assertEquals(2, ev.matched)
        assertEquals(1, ev.missing)
        assertEquals(0, ev.extra)
        assertEquals(0, ev.wrong)
        val miss = ev.diffs.single { it.status == PitchDiffStatus.MISSING }
        assertEquals(2, miss.referenceIndex)
        assertEquals(p("C4"), miss.expected)
        assertNull(miss.actual)
        assertFalse(ev.exactDefiniteSequence)
    }

    @Test fun extraCandidateIsSeparate() {
        val ev = evaluate(listOf("A3", "C4"), result(listOf(event("n1", "A3"), event("n2", "C4"), event("n3", "E4"))))
        assertEquals(2, ev.matched)
        assertEquals(0, ev.missing)
        assertEquals(1, ev.extra)
        assertEquals(0, ev.wrong)
        val extra = ev.diffs.single { it.status == PitchDiffStatus.EXTRA }
        assertEquals("n3", extra.eventId)
        assertEquals(p("E4"), extra.actual)
    }

    @Test fun wrongSpellingIsWrongNotCorrect() {
        val ev = evaluate(listOf("A3", "C4", "D4"), result(listOf(event("n1", "A3"), event("n2", "C#4"), event("n3", "D4"))))
        assertEquals(2, ev.matched)
        assertEquals(1, ev.wrong)
        assertEquals(0, ev.missing)
        assertEquals(0, ev.extra)
        val w = ev.diffs.single { it.status == PitchDiffStatus.WRONG }
        assertEquals(p("C4"), w.expected)
        assertEquals(p("C#4"), w.actual)
    }

    @Test fun adjacentSwapIsTwoWrongNotMissingPlusExtra() {
        val ev = evaluate(listOf("A3", "C4"), result(listOf(event("n1", "C4"), event("n2", "A3"))))
        assertEquals(0, ev.matched)
        assertEquals(2, ev.wrong)
        assertEquals(0, ev.missing)
        assertEquals(0, ev.extra)
        assertTrue(ev.diffs.all { it.status == PitchDiffStatus.WRONG })
    }

    @Test fun lowConfidenceOrReportedUncertaintyIsSingleUncertainColumn() {
        val uncertain = Uncertainty("u1", 0, "n3", BBox(0.1, 0.1, 0.2, 0.2), "线条粘连", "ambiguous")
        val ev = evaluate(
            listOf("A3", "C4", "D4"),
            result(
                listOf(event("n1", "A3"), event("n2", "C4", 0.59), event("n3", "B3", 0.99)),
                listOf(uncertain),
            ),
        )
        assertEquals(1, ev.matched)
        assertEquals(0, ev.wrong)
        assertEquals(0, ev.extra)
        assertEquals(2, ev.uncertain)
        assertEquals(1, ev.lowConfidenceEvents)
        assertEquals(0, ev.missing)
        val u = ev.diffs.filter { it.status == PitchDiffStatus.UNCERTAIN }
        assertEquals(listOf("n2", "n3"), u.map { it.eventId })
        assertEquals(listOf("u1"), u.last().uncertaintyIds)
        assertFalse(ev.exactDefiniteSequence)
    }

    @Test fun pitchlessNoteIsInvalidNotSilentlyZeroAlter() {
        val broken = event("n2", "C4").copy(alter = null)
        val ev = evaluate(listOf("A3", "C4"), result(listOf(event("n1", "A3"), broken)))
        assertEquals(1, ev.matched)
        assertEquals(0, ev.wrong)
        assertEquals(0, ev.extra)
        // 缺少 pitch 字段的事件不冒充自然音参与比对，所以真值里的 C4 仍没有被覆盖。
        assertEquals(1, ev.missing)
        assertEquals(1, ev.invalidPitchedEvents)
        assertEquals(1, ev.candidatePitchedEvents)
        assertFalse(ev.exactDefiniteSequence)
    }

    @Test fun lineLevelAndUnknownEventUncertaintiesStayVisible() {
        val ev = evaluate(
            listOf("A3"),
            result(
                listOf(event("n1", "A3")),
                listOf(
                    Uncertainty("u-line", null, null, null, "整行偏糊", "illegible"),
                    Uncertainty("u-gone", 0, "n404", null, "引用了不存在的 id", "model_reported"),
                ),
            ),
        )
        assertEquals(1, ev.matched)
        assertEquals(listOf("u-line"), ev.lineLevelUncertaintyIds)
        assertEquals(listOf("n404"), ev.unknownEventUncertaintyIds)
    }

    @Test fun tokenParserKeepsSpellingAndRejectsJunk() {
        assertEquals("D#4", p("D#4").token())
        assertEquals("Bb5", p("Bb5").token())
        assertNull(PrintedPitch.parseToken("H4"))
        assertNull(PrintedPitch.parseToken("C"))
        assertNull(PrintedPitch.parseToken("C4x"))
        assertNull(PrintedPitch.parseToken("C###4"))
    }

    @Test fun wrongLineIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            PitchLineEvaluator.evaluate("p000-s02", listOf(p("A3")), result(listOf(event("n1", "A3"))))
        }
    }
}
