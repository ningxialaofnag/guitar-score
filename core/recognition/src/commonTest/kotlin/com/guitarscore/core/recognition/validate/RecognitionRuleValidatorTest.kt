package com.guitarscore.core.recognition.validate

import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.BarreObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.FingerLeftObservation
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineObservation
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.RecognitionText
import com.guitarscore.core.recognition.contracts.Slur
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Tuplet
import com.guitarscore.core.recognition.contracts.TupletGroupObservation
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val G2 = Clef("G", 2, 0)
private val C_MAJOR = KeySignature(0, "major")
private val FOUR_FOUR = TimeSignature(4, 4)
private val BASE_ATTR = LineAttributes(G2, C_MAJOR, FOUR_FOUR)
private val BOX = BBox(0.10, 0.10, 0.20, 0.20)

private fun event(
    id: String,
    kind: String = "note",
    step: String? = "C",
    alter: Int? = 0,
    octave: Int? = 4,
    duration: String? = "1",
    type: String? = "quarter",
    dots: Int = 0,
    rest: Boolean = false,
    grace: Boolean = false,
    voice: String = "v1",
    staff: Int = 1,
    onset: String? = "0",
    tie: Tie? = null,
    slur: Slur? = null,
    tuplet: Tuplet? = null,
    fingerLeft: String? = null,
    fingerRight: String? = null,
    bbox: BBox = BOX,
    confidence: Double = 0.95,
) = RecognitionEvent(
    id = id, kind = kind, step = step, alter = alter, octave = octave,
    duration = duration, type = type, dots = dots, rest = rest, grace = grace,
    voice = voice, staff = staff, onset = onset, tie = tie, slur = slur, tuplet = tuplet,
    notehead = null, fingerLeft = fingerLeft, fingerRight = fingerRight, tech = null,
    bbox = bbox, confidence = confidence,
)

private fun restEvent(
    id: String,
    duration: String? = "1",
    type: String? = "quarter",
    onset: String? = "0",
    voice: String = "v1",
    fingerLeft: String? = null,
    fingerRight: String? = null,
    tie: Tie? = null,
    slur: Slur? = null,
) = event(
    id = id, kind = "rest", step = null, alter = null, octave = null,
    duration = duration, type = type, rest = true, onset = onset, voice = voice,
    fingerLeft = fingerLeft, fingerRight = fingerRight, tie = tie, slur = slur,
)

private fun measure(
    number: Int,
    events: List<RecognitionEvent>,
    attributes: LineAttributes? = null,
    texts: List<RecognitionText> = emptyList(),
    unknown: List<UnknownSymbol> = emptyList(),
) = RecognitionMeasure(
    number = number, barlineEnd = "single", attributes = attributes, events = events,
    texts = texts, unknownSymbols = unknown, warnings = emptyList(),
)

private fun result(
    measures: List<RecognitionMeasure>,
    clef: Clef = G2,
    key: KeySignature = C_MAJOR,
    time: TimeSignature = FOUR_FOUR,
    uncertainties: List<Uncertainty> = emptyList(),
    systemId: String = "p000-s01",
    observations: List<LineObservation> = emptyList(),
    schemaVersion: String = RecognitionSchemaVersions.LINE_RESULT,
) = LineResult(
    systemId = systemId, cropSha256 = "a".repeat(64), modelId = "test-model", modelVersion = null,
    promptVersion = "test-prompt", clef = clef, key = key, time = time,
    measures = measures, uncertainties = uncertainties, observations = observations,
    schemaVersion = schemaVersion,
)

private fun context(
    initial: LineAttributes = BASE_ATTR,
    previous: LineAttributes? = null,
    expectedStartMeasure: Int = 1,
    pageIndex: Int = 0,
) = ValidationContext(pageIndex, expectedStartMeasure, initial, previous)

private fun fourQuarters(number: Int, voice: String = "v1") = measure(
    number,
    (0..3).map { event("n${number}_$it", onset = "$it", voice = voice) },
)

private fun LineResult.codes(): List<String> =
    RecognitionRuleValidator().validateSystem(this, context()).map { it.code }

class RecognitionRuleValidatorTest {
    private val validator = RecognitionRuleValidator()

    @Test
    fun rationalParsingIsExactAndRejectsDecimal() {
        assertEquals(Rational.of(5, 6), Rational.parse("1/3")!! + Rational.parse("1/2")!!)
        assertEquals(Rational.of(2, 3), Rational.parse("1/3")!! * Rational.of(2, 1))
        assertEquals(Rational.of(1, 1), Rational.parse("2/2"))
        assertEquals(Rational.ZERO, Rational.parse("0/7"))
        assertEquals(null, Rational.parse("0.5"))
        assertEquals(null, Rational.parse("1/0"))
        assertEquals(null, Rational.parse("+1/2"))
    }

    // ---------------------------------------------------------------- R-01

    @Test
    fun r01_fullMeasuresAndTripletsPass() {
        val triplets = (0..11).map {
            event(
                "t$it", duration = "1/3", type = "eighth", dots = 0,
                tuplet = Tuplet(actual = 3, normal = 2), onset = "$it/3",
            )
        }
        val r = result(listOf(fourQuarters(1), measure(2, triplets)))
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-01" })
    }

    @Test
    fun r01_underfullNonPickupMeasureFails() {
        val r = result(listOf(fourQuarters(1), measure(2, listOf(event("short", onset = "0")))))
        val v = validator.validateSystem(r, context()).single { it.code == "R-01" }
        assertEquals(2, v.measure)
        assertEquals("4", v.evidence.expected)
        assertEquals("1", v.evidence.actual)
        assertEquals("error", v.severity)
    }

    @Test
    fun r01_onlyFirstMeasurePickupIsExempt() {
        val pickup = result(
            listOf(measure(0, listOf(event("pick", onset = "0")))),
        )
        assertTrue(validator.validateSystem(pickup, context(expectedStartMeasure = 0)).none { it.code == "R-01" })

        val laterShort = result(listOf(fourQuarters(1), measure(2, listOf(event("short", onset = "0")))))
        assertTrue(validator.validateSystem(laterShort, context()).any { it.code == "R-01" })

        val overfull = result(listOf(measure(1, (0..4).map { event("q$it", onset = "$it") })))
        assertEquals("5", validator.validateSystem(overfull, context()).single { it.code == "R-01" }.evidence.actual)
    }

    @Test
    fun r01_chordsSameOnsetCountOnceAndMissingDurationIsUnknownNotZero() {
        val chordAndQuarters = listOf(
            event("c1", onset = "0"), event("c2", onset = "0", step = "E"),
            event("q1", onset = "1"), event("q2", onset = "2"), event("q3", onset = "3"),
        )
        val r = result(listOf(measure(1, chordAndQuarters)))
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-01" })

        val placeholder = result(
            listOf(measure(0, listOf(event("n1", duration = null, type = null, onset = null)))),
        )
        val codes = validator.validateSystem(placeholder, context(expectedStartMeasure = 0)).map { it.code }
        assertFalse("R-01" in codes)
        assertFalse("R-10" in codes)
    }

    // ---------------------------------------------------------------- R-02

    @Test
    fun r02_consecutiveNumbersAcrossStartContextPass() {
        val r = result(listOf(fourQuarters(5), fourQuarters(6)))
        assertTrue(validator.validateSystem(r, context(expectedStartMeasure = 5)).none { it.code == "R-02" })
    }

    @Test
    fun r02_gapOrWrongStartFails() {
        val r = result(listOf(fourQuarters(5), fourQuarters(7)))
        val v = validator.validateSystem(r, context(expectedStartMeasure = 5)).single { it.code == "R-02" }
        assertEquals("6", v.evidence.expected)
        assertEquals("7", v.evidence.actual)
        assertEquals(7, v.measure)

        val empty = result(emptyList())
        assertTrue(validator.validateSystem(empty, context(expectedStartMeasure = 5)).any { it.code == "R-02" })
    }

    // ---------------------------------------------------------------- R-03

    @Test
    fun r03_topKeyAndFirstMeasureKeyConflictFails() {
        val m = measure(
            1, listOf(event("n1", onset = "0")),
            attributes = LineAttributes(G2, KeySignature(1, "major"), FOUR_FOUR),
        )
        val v = validator.validateSystem(result(listOf(m)), context()).single { it.code == "R-03" }
        assertEquals("fifths=0,mode=major", v.evidence.expected)
        assertEquals("fifths=1,mode=major", v.evidence.actual)
    }

    @Test
    fun r03_explicitLaterMeasureKeyChangeIsAllowed() {
        val r = result(
            listOf(
                measure(1, listOf(event("n1"))),
                measure(2, listOf(event("n2", onset = "0")), attributes = LineAttributes(G2, KeySignature(1, "major"), FOUR_FOUR)),
            ),
        )
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-03" })
    }

    // ---------------------------------------------------------------- R-04

    @Test
    fun r04_samePitchAlterChangeInsideMeasureFails() {
        val r = result(
            listOf(measure(1, listOf(event("c1", step = "C", alter = 1), event("c2", step = "C", alter = 0, onset = "1")))),
        )
        val v = validator.validateSystem(r, context()).single { it.code == "R-04" }
        assertEquals("1", v.evidence.expected)
        assertEquals("0", v.evidence.actual)
        assertTrue(v.evidence.details!!.contains("changed_event=c2"))
    }

    @Test
    fun r04_otherOctaveAndNewMeasureDoNotInherit() {
        val sameMeasureOtherOctave = result(
            listOf(measure(1, listOf(event("c1", step = "C", alter = 1, octave = 5), event("c2", step = "C", alter = 0, octave = 4, onset = "1")))),
        )
        assertTrue(validator.validateSystem(sameMeasureOtherOctave, context()).none { it.code == "R-04" })

        val nextMeasure = result(
            listOf(
                measure(1, listOf(event("c1", step = "C", alter = 1))),
                measure(2, listOf(event("c2", step = "C", alter = 0))),
            ),
        )
        assertTrue(validator.validateSystem(nextMeasure, context()).none { it.code == "R-04" })
    }

    @Test
    fun r04_persistingSameAlterPasses() {
        val r = result(
            listOf(measure(1, listOf(event("c1", alter = 1), event("c2", alter = 1, onset = "1")))),
        )
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-04" })
    }

    @Test
    fun r04_accidentalObservationConsistentWithSingleTargetPassesForAllGlyphs() {
        val cases = listOf(
            "sharp" to 1,
            "flat" to -1,
            "natural" to 0,
            "double_sharp" to 2,
            "double_flat" to -2,
        )
        for ((glyph, alter) in cases) {
            val r = result(
                listOf(measure(1, listOf(event("n1", alter = alter)))),
                schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
                observations = listOf(AccidentalObservation("o1", BOX, 0.99, listOf("n1"), glyph)),
            )
            assertTrue(validator.validateSystem(r, context()).none { it.code == "R-04" }, "glyph=$glyph alter=$alter")
        }
    }

    @Test
    fun r04_accidentalObservationMismatchReportsSingleTargetEvidence() {
        val r = result(
            listOf(measure(1, listOf(event("n1", alter = 1)))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(AccidentalObservation("o1", BOX, 0.99, listOf("n1"), "natural")),
        )
        val v = validator.validateSystem(r, context()).single { it.code == "R-04" }
        assertEquals("error", v.severity)
        assertEquals(1, v.measure)
        assertEquals("0", v.evidence.expected)
        assertEquals("1", v.evidence.actual)
        assertEquals(null, v.bboxInPage)
        val details = v.evidence.details!!
        assertTrue(details.contains("rule=accidental_observation_consistency"))
        assertTrue(details.contains("observation=o1"))
        assertTrue(details.contains("glyph=natural"))
        assertTrue(details.contains("target_event=n1"))
        assertTrue(details.contains("observation_bbox=[0.1, 0.1, 0.2, 0.2]"))
        assertTrue(details.contains("target_bbox=[0.1, 0.1, 0.2, 0.2]"))
        assertTrue(details.contains("line_bbox=[0.1, 0.1, 0.2, 0.2]"))
    }

    @Test
    fun r04_accidentalObservationMismatchIgnoresConfidenceAndChecksAllGlyphValues() {
        val mismatches = listOf(
            "sharp" to 0,
            "flat" to 0,
            "natural" to 1,
            "double_sharp" to 1,
            "double_flat" to -1,
        )
        for ((glyph, alter) in mismatches) {
            val r = result(
                listOf(measure(1, listOf(event("n1", alter = alter)))),
                schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
                observations = listOf(AccidentalObservation("o1", BOX, 0.0, listOf("n1"), glyph)),
            )
            assertTrue(validator.validateSystem(r, context()).any { it.code == "R-04" }, "glyph=$glyph alter=$alter")
        }
        val matchingLowConfidence = result(
            listOf(measure(1, listOf(event("n1", alter = 1)))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(AccidentalObservation("o1", BOX, 0.0, listOf("n1"), "sharp")),
        )
        assertTrue(validator.validateSystem(matchingLowConfidence, context()).none { it.code == "R-04" })
    }

    @Test
    fun r04_accidentalObservationConflictDoesNotRemoveLegacyScopeViolation() {
        val r = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("c1", alter = 1),
                        event("c2", alter = 0, onset = "1"),
                    ),
                ),
            ),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(
                AccidentalObservation("o-sharp", BOX, 0.99, listOf("c1"), "sharp"),
                AccidentalObservation("o-natural", BOX, 0.99, listOf("c1"), "natural"),
            ),
        )
        val r04 = validator.validateSystem(r, context()).filter { it.code == "R-04" }
        assertEquals(2, r04.size)
        assertTrue(r04.any { it.evidence.details?.contains("changed_event=c2") == true })
        assertTrue(r04.any { it.message.contains("o-natural") })
        assertTrue(r04.none { it.message.contains("o-sharp") })
    }

    @Test
    fun r04_exposesStructuredSubcaseIdentityIndependentOfMessageText() {
        val r = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("c1", alter = 1),
                        event("c2", alter = 0, onset = "1"),
                    ),
                ),
            ),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(
                AccidentalObservation("o-natural", BOX, 0.99, listOf("c1"), "natural"),
            ),
        )
        val outcome = validator.validateLine(r, context())
        val r04 = outcome.violations.filter { it.code == "R-04" }
        assertEquals(2, r04.size)
        assertEquals(r04.map { it.id }.toSet(), outcome.r04Subcases.map { it.violationId }.toSet())
        val scope = outcome.r04Subcases.single { it.subcase is R04Subcase.AccidentalScope }
        assertEquals(
            R04Subcase.AccidentalScope(1, "C", 4, "c1", "c2"),
            scope.subcase,
        )
        val observation = outcome.r04Subcases.single {
            it.subcase is R04Subcase.AccidentalObservationConflict
        }
        assertEquals(
            R04Subcase.AccidentalObservationConflict(1, "o-natural", "c1"),
            observation.subcase,
        )

        // 同一输入即使只改文案，身份也不变；消息文本从不进入子例身份。
        val renamed = r.copy(
            measures = listOf(
                r.measures.single().copy(
                    events = r.measures.single().events.map { it.copy(voice = "renamed") },
                ),
            ),
        )
        val renamedOutcome = validator.validateLine(renamed, context())
        assertEquals(
            outcome.r04Subcases.map { it.subcase }.toSet(),
            renamedOutcome.r04Subcases.map { it.subcase }.toSet(),
        )
    }

    @Test
    fun r04_accidentalObservationDefersMultiReferenceAndLeavesInvalidReferencesToR09() {
        val twoNotes = result(
            listOf(measure(1, listOf(event("n1", step = "C", alter = 1), event("n2", step = "D", alter = 0)))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(AccidentalObservation("o-multi", BOX, 0.99, listOf("n1", "n2"), "sharp")),
        )
        assertTrue(validator.validateSystem(twoNotes, context()).none { it.code == "R-04" })

        val rest = restEvent("r1")
        val invalidReferences = result(
            listOf(measure(1, listOf(event("n1", alter = 1), rest))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(
                AccidentalObservation("o-rest", BOX, 0.99, listOf("r1"), "natural"),
                AccidentalObservation("o-missing", BOX, 0.99, listOf("missing"), "natural"),
            ),
        )
        val violations = validator.validateSystem(invalidReferences, context())
        assertTrue(violations.none { it.code == "R-04" })
        assertTrue(violations.count { it.code == "R-09" } >= 2)
    }

    @Test
    fun r04_accidentalObservationPointwiseCheckDoesNotUseKeyOrChangeV10Behaviour() {
        val gMajor = KeySignature(1, "major")
        val cautionary = result(
            listOf(measure(1, listOf(event("f1", step = "F", alter = 1)))),
            key = gMajor,
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(AccidentalObservation("o1", BOX, 0.99, listOf("f1"), "sharp")),
        )
        val gContext = context(initial = LineAttributes(G2, gMajor, FOUR_FOUR))
        assertTrue(validator.validateSystem(cautionary, gContext).none { it.code == "R-04" })

        val v10 = result(
            listOf(measure(1, listOf(event("n1", alter = 1)))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT,
            observations = listOf(AccidentalObservation("o1", BOX, 0.99, listOf("n1"), "natural")),
        )
        val v10Result = validator.validateSystem(v10, context())
        assertTrue(v10Result.none { it.code == "R-04" })
        assertTrue(v10Result.any { it.code == "R-09" && it.message.contains("1.0 不得携带") })
    }

    // ---------------------------------------------------------------- R-05

    @Test
    fun r05_sameVoiceOverlapFails() {
        val r = result(
            listOf(measure(1, listOf(event("a", duration = "2", type = "half", onset = "0"), event("b", onset = "1")))),
        )
        val v = validator.validateSystem(r, context()).single { it.code == "R-05" }
        assertEquals("onset>=2", v.evidence.expected)
        assertEquals("1", v.evidence.actual)
    }

    @Test
    fun r05_chordsAtSameOnsetAndSequentialNotesPass() {
        val chord = listOf(event("a", onset = "0"), event("b", onset = "0", step = "E"), event("c", onset = "1"))
        assertTrue(validator.validateSystem(result(listOf(measure(1, chord))), context()).none { it.code == "R-05" })

        val sequential = listOf(event("a", onset = "0"), event("b", onset = "1"), event("c", onset = "2"))
        assertTrue(validator.validateSystem(result(listOf(measure(1, sequential))), context()).none { it.code == "R-05" })
    }

    @Test
    fun r05_voiceAcrossStaffsAndNegativeOnsetFail() {
        val crossStaff = listOf(event("a", staff = 1), event("b", staff = 2, onset = "1"))
        val staffViolation = validator.validateSystem(result(listOf(measure(1, crossStaff))), context()).single { it.code == "R-05" }
        assertEquals("1", staffViolation.evidence.expected)
        assertEquals("2", staffViolation.evidence.actual)

        val badOnset = result(listOf(measure(1, listOf(event("x", onset = "-1/2")))))
        assertTrue(validator.validateSystem(badOnset, context()).any { it.code == "R-05" })
    }

    // ---------------------------------------------------------------- R-06

    @Test
    fun r06_matchingTieSamePitchPasses() {
        val r = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("a", tie = Tie(start = true, stop = false), onset = "0"),
                        event("b", tie = Tie(start = false, stop = true), onset = "1"),
                    ),
                ),
            ),
        )
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-06" })
    }

    @Test
    fun r06_unmatchedStopWrongPitchAndUnclosedStartFail() {
        val stopOnly = result(listOf(measure(1, listOf(event("a", tie = Tie(false, true))))))
        assertTrue(validator.validateSystem(stopOnly, context()).any { it.code == "R-06" })

        val wrongPitch = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("a", step = "C", tie = Tie(true, false), onset = "0"),
                        event("b", step = "D", tie = Tie(false, true), onset = "1"),
                    ),
                ),
            ),
        )
        val wrong = validator.validateSystem(wrongPitch, context()).first { it.code == "R-06" && it.message.contains("没有同音高") }
        assertTrue(wrong.message.contains("没有同音高的前置 start"))

        val unclosed = result(listOf(measure(1, listOf(event("a", tie = Tie(true, false))))))
        assertTrue(validator.validateSystem(unclosed, context()).any { it.code == "R-06" && it.message.contains("仍未闭合") })
    }

    @Test
    fun r06_tieAcrossLinesUsesCarryWithoutFalseUnclosedError() {
        val line1 = result(listOf(measure(1, listOf(event("a", tie = Tie(true, false))))))
        val out1 = validator.validateLine(line1, context(expectedStartMeasure = 1), RuleCarry(), isFinalLine = false)
        assertTrue(out1.violations.none { it.code == "R-06" })
        assertEquals(1, out1.carry.openTies.size)
        assertEquals("C4", pitchLabelForTest(out1.carry.openTies.single().pitch))

        val line2 = result(
            listOf(measure(2, listOf(event("b", tie = Tie(false, true))))),
            systemId = "p000-s02",
        )
        val out2 = validator.validateLine(line2, context(expectedStartMeasure = 2), out1.carry, isFinalLine = true)
        assertTrue(out2.violations.none { it.code == "R-06" })
        assertTrue(out2.carry.openTies.isEmpty())
    }

    @Test
    fun r06_tieOnRestFails() {
        val r = result(listOf(measure(1, listOf(restEvent("r", tie = Tie(true, false))))))
        assertTrue(validator.validateSystem(r, context()).any { it.code == "R-06" })
    }

    // ---------------------------------------------------------------- R-07

    @Test
    fun r07_startStopOnNotesPassAndOneNoteSlurPasses() {
        val r = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("a", slur = Slur(start = true, stop = false, kind = null), onset = "0"),
                        event("b", slur = Slur(start = false, stop = true, kind = null), onset = "1"),
                        event("c", slur = Slur(start = true, stop = true, kind = "hammer"), onset = "2"),
                    ),
                ),
            ),
        )
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-07" })
    }

    @Test
    fun r07_unmatchedStopUnclosedStartAndRestEndpointFail() {
        val unmatched = result(
            listOf(measure(1, listOf(event("a", slur = Slur(false, true, null))))),
        )
        assertTrue(validator.validateSystem(unmatched, context()).any { it.code == "R-07" && it.message.contains("没有对应") })

        val unclosed = result(
            listOf(measure(1, listOf(event("a", slur = Slur(true, false, null))))),
        )
        assertTrue(validator.validateSystem(unclosed, context()).any { it.code == "R-07" && it.message.contains("未闭合") })

        val rest = result(
            listOf(measure(1, listOf(restEvent("r", slur = Slur(true, true, null))))),
        )
        assertTrue(validator.validateSystem(rest, context()).any { it.code == "R-07" && it.message.contains("不是音符") })
    }

    @Test
    fun r07_crossLineCarryClosesSlur() {
        val line1 = result(
            listOf(measure(1, listOf(event("a", slur = Slur(start = true, stop = false, kind = null))))),
        )
        val out1 = validator.validateLine(line1, context(expectedStartMeasure = 1), RuleCarry(), isFinalLine = false)
        assertTrue(out1.violations.none { it.code == "R-07" })
        assertEquals(1, out1.carry.openSlurs)

        val line2 = result(
            listOf(measure(2, listOf(event("b", slur = Slur(start = false, stop = true, kind = null))))),
            systemId = "p000-s02",
        )
        val out2 = validator.validateLine(line2, context(expectedStartMeasure = 2), out1.carry, isFinalLine = true)
        assertTrue(out2.violations.none { it.code == "R-07" })
        assertEquals(0, out2.carry.openSlurs)
    }

    // ---------------------------------------------------------------- R-08

    @Test
    fun r08_validLeftRightFingersPass() {
        val r = result(listOf(measure(1, listOf(event("a", fingerLeft = "3", fingerRight = "i")))))
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-08" })
    }

    @Test
    fun r08_fingeringOnRestAndIllegalValueFail() {
        val onRest = result(listOf(measure(1, listOf(restEvent("r", fingerLeft = "1")))))
        assertTrue(validator.validateSystem(onRest, context()).any { it.code == "R-08" })

        val badRight = result(listOf(measure(1, listOf(event("a", fingerRight = "x")))))
        assertTrue(validator.validateSystem(badRight, context()).any { it.code == "R-08" })

        val badLeft = result(listOf(measure(1, listOf(event("a", fingerLeft = "5")))))
        assertTrue(validator.validateSystem(badLeft, context()).any { it.code == "R-08" })
    }

    // ---------------------------------------------------------------- R-09

    @Test
    fun r09_completeNormalizedLinePasses() {
        val r = result(listOf(fourQuarters(1)))
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-09" })
    }

    @Test
    fun r09_missingPitchZeroWidthBoxAndDuplicateIdFail() {
        val missingPitch = result(listOf(measure(1, listOf(event("a", step = null)))))
        assertTrue(validator.validateSystem(missingPitch, context()).any { it.code == "R-09" && it.message.contains("缺少 step") })

        val zeroWidth = result(listOf(measure(1, listOf(event("a", bbox = BBox(0.1, 0.1, 0.1, 0.2))))))
        assertTrue(validator.validateSystem(zeroWidth, context()).any { it.code == "R-09" && it.message.contains("bbox") })

        val duplicate = result(listOf(measure(1, listOf(event("same", onset = "0"), event("same", onset = "1")))))
        assertTrue(validator.validateSystem(duplicate, context()).any { it.code == "R-09" && it.message.contains("重复") })
    }

    @Test
    fun r09_danglingUncertaintyAndWrongPageIdFail() {
        val dangling = result(
            listOf(fourQuarters(1)),
            uncertainties = listOf(Uncertainty("u1", 1, "missing-event", null, "reason", "ambiguous")),
        )
        assertTrue(validator.validateSystem(dangling, context()).any { it.code == "R-09" && it.message.contains("不存在的事件") })

        val wrongPage = result(listOf(fourQuarters(1)), systemId = "p001-s01")
        assertTrue(validator.validateSystem(wrongPage, context(pageIndex = 0)).any { it.code == "R-09" && it.message.contains("pageIndex") })
    }

    @Test
    fun r09_acceptsValidV11ObservationsAndRejectsDanglingOrWrongSubject() {
        val note = event("a")
        val rest = restEvent("r")
        val good = result(
            listOf(measure(1, listOf(note, rest))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(
                AccidentalObservation("o1", BOX, 0.9, listOf("a"), "sharp"),
                FingerLeftObservation("o2", BOX, 0.9, listOf("a"), "2"),
                BarreObservation("o3", BOX, 0.9, emptyList(), null, null, null, null),
                TupletGroupObservation("o4", BOX, 0.9, listOf("r"), 3, 2),
            ),
        )
        assertTrue(validator.validateSystem(good, context()).none { it.code == "R-09" })

        val dangling = good.copy(observations = listOf(AccidentalObservation("o", BOX, 0.9, listOf("missing"), "sharp")))
        assertTrue(validator.validateSystem(dangling, context()).any { it.code == "R-09" && it.message.contains("不存在的事件") })

        val wrongKind = good.copy(observations = listOf(AccidentalObservation("o", BOX, 0.9, listOf("r"), "sharp")))
        assertTrue(validator.validateSystem(wrongKind, context()).any { it.code == "R-09" && it.message.contains("只能引用 note") })
    }

    @Test
    fun r09_rejectsDuplicateObservationAndV10WithObservations() {
        val line = result(
            listOf(measure(1, listOf(event("a")))),
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(
                AccidentalObservation("dup", BOX, 0.9, listOf("a"), "sharp"),
                AccidentalObservation("dup", BOX, 0.9, listOf("a"), "natural"),
            ),
        )
        assertTrue(validator.validateSystem(line, context()).any { it.code == "R-09" && it.message.contains("重复") })

        val v10 = result(
            listOf(measure(1, listOf(event("a")))),
            observations = listOf(AccidentalObservation("o", BOX, 0.9, listOf("a"), "sharp")),
        )
        assertTrue(validator.validateSystem(v10, context()).any { it.code == "R-09" && it.message.contains("1.0 不得携带") })
    }

    // ---------------------------------------------------------------- R-10

    @Test
    fun r10_plainDottedDoubleDottedAndTripletDurationsPass() {
        val r = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("plain", type = "quarter", dots = 0, duration = "1", onset = "0"),
                        event("dotted", type = "quarter", dots = 1, duration = "3/2", onset = "1"),
                        event("double", type = "quarter", dots = 2, duration = "7/4", onset = "5/2"),
                        event("triplet", type = "eighth", dots = 0, duration = "1/3", tuplet = Tuplet(3, 2), onset = "0", voice = "v2"),
                    ),
                ),
            ),
        )
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-10" })
    }

    @Test
    fun r10_wrongValueMissingDurationAndInvalidTypeDotsFail() {
        val wrong = result(listOf(measure(1, listOf(event("a", type = "quarter", duration = "3/2")))))
        assertTrue(validator.validateSystem(wrong, context()).any { it.code == "R-10" && it.evidence.expected == "1" })

        val missingDuration = result(listOf(measure(1, listOf(event("a", type = "quarter", duration = null)))))
        assertTrue(validator.validateSystem(missingDuration, context()).any { it.code == "R-10" && it.evidence.actual == "null" })

        val badType = result(listOf(measure(1, listOf(event("a", type = "128th")))))
        assertTrue(validator.validateSystem(badType, context()).any { it.code == "R-10" && it.message.contains("合法时值集合") })

        val badDots = result(listOf(measure(1, listOf(event("a", dots = 4)))))
        assertTrue(validator.validateSystem(badDots, context()).any { it.code == "R-10" && it.message.contains("附点数") })
    }

    @Test
    fun r10_invalidRationalZeroDurationAndBadTupletFail() {
        val badRational = result(listOf(measure(1, listOf(event("a", duration = "1/0")))))
        assertTrue(validator.validateSystem(badRational, context()).any { it.code == "R-10" && it.message.contains("有理数") })

        val zero = result(listOf(measure(1, listOf(event("a", duration = "0")))))
        assertTrue(validator.validateSystem(zero, context()).any { it.code == "R-10" && it.message.contains("必须为正") })

        val badTuplet = result(listOf(measure(1, listOf(event("a", type = "eighth", duration = "1/2", tuplet = Tuplet(0, 2))))))
        assertTrue(validator.validateSystem(badTuplet, context()).any { it.code == "R-10" && it.message.contains("tuplet") })
    }

    // ---------------------------------------------------------------- R-11

    @Test
    fun r11_overlappingTextRegionsAreWarnings() {
        val t1 = RecognitionText("t1", "instruction", "a", BOX, 0.9)
        val t2 = RecognitionText("t2", "instruction", "b", BBox(0.10, 0.10, 0.20, 0.20), 0.9)
        val r = result(listOf(measure(1, listOf(event("a")), texts = listOf(t1, t2))))
        val v = validator.validateSystem(r, context()).single { it.code == "R-11" }
        assertEquals("warning", v.severity)
        assertTrue((v.evidence.actual as Double) > 0.99)
    }

    @Test
    fun r11_disjointTextAndUnknownPass() {
        val t = RecognitionText("t1", "instruction", "a", BBox(0.1, 0.1, 0.2, 0.2), 0.9)
        val u = UnknownSymbol("u1", BBox(0.5, 0.5, 0.6, 0.6), "x", 0.8)
        val r = result(listOf(measure(1, listOf(event("a")), texts = listOf(t), unknown = listOf(u))))
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-11" })
    }

    // ---------------------------------------------------------------- R-12

    @Test
    fun r12_unknownSymbolIsPerItemWarningWithLocalBbox() {
        val u = UnknownSymbol("u1", BBox(0.3, 0.4, 0.35, 0.45), "振音记号？", 0.5)
        val r = result(listOf(measure(1, listOf(event("a")), unknown = listOf(u))))
        val v = validator.validateSystem(r, context()).single { it.code == "R-12" }
        assertEquals("warning", v.severity)
        val details = v.evidence.details!!
        assertTrue(details.contains("u1"))
        assertTrue(details.contains("bbox=[0.3, 0.4, 0.35, 0.45]"))
        assertTrue(validator.validateSystem(result(listOf(measure(1, listOf(event("a"))))), context()).none { it.code == "R-12" })
    }

    // ---------------------------------------------------------------- R-13

    @Test
    fun r13_matchingExpectedStartPasses() {
        val r = result(listOf(fourQuarters(1)))
        assertTrue(validator.validateSystem(r, context()).none { it.code == "R-13" })
    }

    @Test
    fun r13_clefOrKeyOrTimeMismatchFails() {
        val r = result(listOf(fourQuarters(1)), key = KeySignature(1, "major"))
        val v = validator.validateSystem(r, context()).single { it.code == "R-13" }
        assertTrue(v.message.contains("key:"))
        assertTrue((v.evidence.details ?: "").contains("callerMarkedLineStartChange=false"))

        val timeMismatch = result(listOf(fourQuarters(1)), time = TimeSignature(3, 4))
        assertTrue(validator.validateSystem(timeMismatch, context()).any { it.code == "R-13" && it.message.contains("time:") })

        val clef = Clef("C", 3, 0)
        val clefMismatch = result(listOf(fourQuarters(1)), clef = clef)
        assertTrue(validator.validateSystem(clefMismatch, context()).any { it.code == "R-13" && it.message.contains("clef:") })
    }

    @Test
    fun r13_callerMarkedStartChangeAndInternalAttributeChangeAreAllowed() {
        val newAttr = LineAttributes(G2, KeySignature(1, "major"), FOUR_FOUR)
        val changedAtLineStart = result(listOf(fourQuarters(1)), key = newAttr.key)
        assertTrue(
            validator.validateSystem(changedAtLineStart, context(initial = newAttr, previous = BASE_ATTR)).none { it.code == "R-13" },
        )

        val internalChange = result(
            listOf(
                measure(1, (0..3).map { event("a$it", onset = "$it") }),
                measure(2, (0..2).map { event("b$it", onset = "$it") }, attributes = LineAttributes(G2, C_MAJOR, TimeSignature(3, 4))),
            ),
        )
        assertTrue(validator.validateSystem(internalChange, context()).none { it.code == "R-13" })
    }

    // ---------------------------------------------------------------- contract boundary

    @Test
    fun validatorIsReadOnlyDeterministicAndAllViolationIdsAreUnique() {
        val r = result(
            listOf(
                measure(
                    1,
                    listOf(
                        event("a", duration = "3/2", tie = Tie(false, true), fingerLeft = "9", bbox = BBox(0.0, 0.0, 0.0, 0.1)),
                        event("b", step = "C", alter = 1, voice = "v1", onset = "0"),
                    ),
                    unknown = listOf(UnknownSymbol("u1", BOX, "?", 0.5)),
                ),
            ),
            uncertainties = listOf(Uncertainty("un", 1, "missing", null, "r", "ambiguous")),
        )
        val before = r.copy()
        val a = validator.validateSystem(r, context())
        val b = validator.validateSystem(r, context())
        assertEquals(r, before)
        assertEquals(a, b)
        assertEquals(a.size, a.map { it.id }.toSet().size)
        assertTrue(a.map { it.code }.containsAll(listOf("R-04", "R-06", "R-08", "R-09", "R-10", "R-12")))
        assertTrue(a.all { it.systemId == "p000-s01" && it.pageIndex == 0 && it.bboxInPage == null })
    }
}

private fun pitchLabelForTest(p: TiePitch): String = buildString {
    append(p.step)
    when {
        p.alter > 0 -> repeat(p.alter) { append('#') }
        p.alter < 0 -> repeat(-p.alter) { append('b') }
    }
    append(p.octave)
}
